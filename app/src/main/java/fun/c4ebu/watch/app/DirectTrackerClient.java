package fun.c4ebu.watch.app;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct client-side multi-tracker parser (zero JacRed API token usage when outside RU / VPN active).
 * - Rutor (rutor.info, rutor.is, rutor.media): parallel mirror racing, %20 path encoding, &nbsp;-safe parsing.
 * - NNMClub (nnmclub.to): windows-1251 query & response decoding + parallel topic magnet extraction.
 * - RuTracker (rutracker.org): windows-1251 best-effort public lookup.
 * Overall timeout capped at 15 seconds.
 */
public final class DirectTrackerClient {

    public static final String[] RUTOR_MIRRORS = new String[] {
        "https://rutor.info",
        "http://rutor.info",
        "https://rutor.is",
        "https://rutor.media",
        "https://new-rutor.org"
    };
    public static final String NNM_MIRROR = "https://nnmclub.to";
    public static final String RUTRACKER_MIRROR = "https://rutracker.org";

    private static volatile String lastWorkingRutor = "";
    private static volatile String lastSummary = "";

    private static final Pattern BTIH_PAT = Pattern.compile("btih:([a-fA-F0-9]{32,40})", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOICE_PAT = Pattern.compile(
        "(Дубляж|Лицензия|Red Head Sound|RHS|LostFilm|HDRezka|NewStudio|AlexFilm|Kubik|Кубик в Кубе|"
            + "Jaskier|TVShows|AniLIBRIA|AniDUB|StudioBand|Студийная Банда|JAM|Пифагор|Мосфильм|"
            + "Многоголосый|MVO|DVO|Субтитры)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public static String getLastSummary() {
        return lastSummary == null ? "" : lastSummary;
    }

    public static List<JacRedClient.TorrentItem> searchAll(
            final String title, final String origTitle, final int year, final boolean allow4kHevc) {

        final List<String> queries = buildQueries(title, origTitle, year);
        if (queries.isEmpty()) return new ArrayList<JacRedClient.TorrentItem>();

        final String primaryQ = queries.get(0);
        final String fallbackQ = queries.size() > 1 ? queries.get(1) : primaryQ;
        final String origQ = queries.size() > 2 ? queries.get(2) : "";

        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<JacRedClient.TorrentItem> combined = new ArrayList<JacRedClient.TorrentItem>();
        final String[] rutorTag = new String[] { "" };
        final int[] counts = new int[] { 0, 0, 0 }; // rutor, nnm, rutracker

        try {
            List<Callable<List<JacRedClient.TorrentItem>>> tasks = new ArrayList<Callable<List<JacRedClient.TorrentItem>>>();
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    List<JacRedClient.TorrentItem> r = searchRutorParallel(primaryQ, rutorTag);
                    if (r.isEmpty() && !fallbackQ.equals(primaryQ)) {
                        r = searchRutorParallel(fallbackQ, rutorTag);
                    }
                    if (r.isEmpty() && !origQ.isEmpty()) {
                        r = searchRutorParallel(origQ, rutorTag);
                    }
                    counts[0] = r.size();
                    return r;
                }
            });
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    List<JacRedClient.TorrentItem> r = searchNnmClub(primaryQ);
                    if (r.isEmpty() && !fallbackQ.equals(primaryQ)) {
                        r = searchNnmClub(fallbackQ);
                    }
                    counts[1] = r.size();
                    return r;
                }
            });
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    List<JacRedClient.TorrentItem> r = searchRuTracker(fallbackQ);
                    counts[2] = r.size();
                    return r;
                }
            });

            List<Future<List<JacRedClient.TorrentItem>>> futures = pool.invokeAll(tasks, 15, TimeUnit.SECONDS);
            for (Future<List<JacRedClient.TorrentItem>> f : futures) {
                if (f.isDone() && !f.isCancelled()) {
                    try {
                        List<JacRedClient.TorrentItem> part = f.get();
                        if (part != null) combined.addAll(part);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        } finally {
            pool.shutdownNow();
        }

        StringBuilder sum = new StringBuilder();
        if (counts[0] > 0) sum.append(rutorTag[0].isEmpty() ? "rutor" : rutorTag[0]).append(": ").append(counts[0]);
        if (counts[1] > 0) {
            if (sum.length() > 0) sum.append(", ");
            sum.append("nnmclub: ").append(counts[1]);
        }
        if (counts[2] > 0) {
            if (sum.length() > 0) sum.append(", ");
            sum.append("rutracker: ").append(counts[2]);
        }
        lastSummary = sum.toString();

        return dedupAndSort(combined, allow4kHevc);
    }

    private static List<String> buildQueries(String title, String origTitle, int year) {
        List<String> out = new ArrayList<String>();
        String t = cleanQuery(title);
        String o = cleanQuery(origTitle);
        if (!t.isEmpty() && year > 0) out.add(t + " " + year);
        if (!t.isEmpty() && !out.contains(t)) out.add(t);
        if (!o.isEmpty() && !o.equalsIgnoreCase(t)) {
            if (year > 0) out.add(o + " " + year);
            else out.add(o);
        }
        return out;
    }

    private static String cleanQuery(String s) {
        if (s == null) return "";
        // Strip punctuation that breaks URL path routing on Rutor (especially / : ? ! « »)
        String c = s.replaceAll("[/:?!\"'«»()\\[\\].,;—–]", " ")
            .replaceAll("\\s+", " ")
            .trim();
        return c;
    }

    /** Quick mirror availability check returning human-readable ping summary. */
    public static String pingMirrors() {
        String[] hosts = new String[] {
            "https://rutor.info",
            "https://rutor.is",
            "https://rutor.media",
            NNM_MIRROR,
            RUTRACKER_MIRROR
        };
        StringBuilder sb = new StringBuilder();
        for (String h : hosts) {
            long t0 = System.currentTimeMillis();
            int code = 0;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(h).openConnection();
                c.setRequestMethod("GET");
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(4000);
                c.setReadTimeout(4000);
                c.setRequestProperty("User-Agent", Config.USER_AGENT);
                code = c.getResponseCode();
                c.disconnect();
            } catch (Throwable ignored) {}
            long ms = System.currentTimeMillis() - t0;
            String shortName = h.replace("https://", "").replace("http://", "");
            if (code >= 200 && code < 400) sb.append(shortName).append(": ").append(ms).append(" мс (HTTP ").append(code).append(")\n");
            else if (code == 403 || code == 503) sb.append(shortName).append(": блок/Cloudflare (HTTP ").append(code).append(")\n");
            else sb.append(shortName).append(": недоступно\n");
        }
        return sb.toString().trim();
    }

    // ==================== RUTOR (PARALLEL MIRRORS + %20 PATH ENCODING) ====================
    private static List<JacRedClient.TorrentItem> searchRutorParallel(final String query, final String[] outMirrorTag) {
        // Fast path: if we already have a working mirror from earlier in this session, try it first (5s)
        String cached = lastWorkingRutor;
        if (cached != null && !cached.isEmpty()) {
            List<JacRedClient.TorrentItem> fast = fetchRutorMirror(cached, query, 5500);
            if (!fast.isEmpty()) {
                outMirrorTag[0] = cached.replace("https://", "");
                return fast;
            }
        }

        // Otherwise race all Rutor mirrors in parallel
        ExecutorService mp = Executors.newFixedThreadPool(RUTOR_MIRRORS.length);
        try {
            List<Callable<List<JacRedClient.TorrentItem>>> calls = new ArrayList<Callable<List<JacRedClient.TorrentItem>>>();
            for (final String mirror : RUTOR_MIRRORS) {
                calls.add(new Callable<List<JacRedClient.TorrentItem>>() {
                    @Override public List<JacRedClient.TorrentItem> call() {
                        List<JacRedClient.TorrentItem> list = fetchRutorMirror(mirror, query, 6500);
                        if (!list.isEmpty()) {
                            lastWorkingRutor = mirror;
                            outMirrorTag[0] = mirror.replace("https://", "");
                        }
                        return list;
                    }
                });
            }
            List<Future<List<JacRedClient.TorrentItem>>> futs = mp.invokeAll(calls, 7, TimeUnit.SECONDS);
            for (Future<List<JacRedClient.TorrentItem>> f : futs) {
                if (f.isDone() && !f.isCancelled()) {
                    try {
                        List<JacRedClient.TorrentItem> r = f.get();
                        if (r != null && !r.isEmpty()) return r;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        } finally {
            mp.shutdownNow();
        }
        return new ArrayList<JacRedClient.TorrentItem>();
    }

    private static List<JacRedClient.TorrentItem> fetchRutorMirror(String mirror, String query, int timeoutMs) {
        try {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            headers.put("Referer", mirror + "/");
            // IMPORTANT: Rutor search uses URL path encoding (%20, NOT +)
            String encoded = HttpUtil.encPath(query);
            String url = mirror + "/search/0/0/000/2/" + encoded;
            HttpUtil.Response r = HttpUtil.get(url, headers, timeoutMs, "UTF-8");
            if (r.code < 200 || r.code >= 300 || r.body == null || r.body.isEmpty()) {
                return new ArrayList<JacRedClient.TorrentItem>();
            }
            return parseRutorHtml(r.body, mirror, mirror.replace("https://", "").replace("http://", ""));
        } catch (Throwable ignored) {
            return new ArrayList<JacRedClient.TorrentItem>();
        }
    }

    private static List<JacRedClient.TorrentItem> parseRutorHtml(String html, String mirrorBase, String trackerName) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        // Match ANY <tr> row containing a magnet link (immune to CSS class renames)
        Pattern rowPat = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Pattern magnetPat = Pattern.compile("href=[\"'](magnet:\\?[^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern dlPat = Pattern.compile("href=[\"']((?:https?:)?(?://[^/\"']+)?/download/\\d+)[\"']", Pattern.CASE_INSENSITIVE);
        // Matches both relative /torrent/123/... and absolute http(s)://rutor.info/torrent/123/...
        Pattern titlePat = Pattern.compile(
            "href=[\"'](?:https?:)?(?://[^/\"']+)?/torrent/\\d+[^\"']*[\"'][^>]*>(.*?)</a>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        // Handles &nbsp; and &#160; between number and GB/MB
        Pattern sizePat = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)(?:\\s|&nbsp;|&#160;)*(TB|GB|MB|KB|ТБ|ГБ|МБ)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        Pattern greenSpanPat = Pattern.compile("<span[^>]*class=[\"']green[\"'][^>]*>(.*?)</span>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Pattern redSpanPat = Pattern.compile("<span[^>]*class=[\"']red[\"'][^>]*>(.*?)</span>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

        Matcher rm = rowPat.matcher(html);
        while (rm.find() && out.size() < 40) {
            String row = rm.group(1);
            if (!row.contains("magnet:")) continue;

            Matcher mm = magnetPat.matcher(row);
            if (!mm.find()) continue;
            String magnet = htmlUnescape(mm.group(1));

            Matcher tm = titlePat.matcher(row);
            String title = "";
            while (tm.find()) {
                String candidate = stripTags(htmlUnescape(tm.group(1))).trim();
                if (!candidate.isEmpty()) {
                    title = candidate;
                    break;
                }
            }
            if (title.isEmpty()) continue;

            String sizeStr = "—";
            long sizeBytes = 0L;
            Matcher sm = sizePat.matcher(row);
            if (sm.find()) {
                String unit = sm.group(2).toUpperCase(Locale.ROOT)
                    .replace("ТБ", "TB").replace("ГБ", "GB").replace("МБ", "MB");
                sizeStr = sm.group(1).replace(',', '.') + " " + unit;
                sizeBytes = parseSizeBytes(sizeStr);
            }

            int seeds = 0, peers = 0;
            Matcher gm = greenSpanPat.matcher(row);
            if (gm.find()) seeds = extractFirstInt(stripTags(htmlUnescape(gm.group(1))));
            Matcher pm = redSpanPat.matcher(row);
            if (pm.find()) peers = extractFirstInt(stripTags(htmlUnescape(pm.group(1))));

            JacRedClient.TorrentItem ti = buildItem(title, magnet, sizeStr, sizeBytes, seeds, peers, trackerName);
            Matcher dlm = dlPat.matcher(row);
            if (dlm.find()) {
                String dl = dlm.group(1);
                if (dl.startsWith("//")) ti.torrentUrl = "https:" + dl;
                else if (dl.startsWith("/")) ti.torrentUrl = mirrorBase + dl;
                else ti.torrentUrl = dl;
            }
            out.add(ti);
        }
        return out;
    }

    // ==================== NNMCLUB (WINDOWS-1251 + PARALLEL MAGNET FETCH) ====================
    private static class NnmCandidate {
        String title;
        String topicUrl;
        String magnet;
        String sizeStr;
        long sizeBytes;
        int seeds;
        int peers;
    }

    private static List<JacRedClient.TorrentItem> searchNnmClub(String query) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        try {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Accept", "text/html,application/xhtml+xml");
            headers.put("Referer", NNM_MIRROR + "/forum/tracker.php");
            // NNMClub expects windows-1251 encoded query; o=10&s=2 sorts by seeders DESC
            String url = NNM_MIRROR + "/forum/tracker.php?nm=" + HttpUtil.encWin1251(query) + "&o=10&s=2";
            HttpUtil.Response r = HttpUtil.get(url, headers, 6500, "windows-1251");
            if (r.code < 200 || r.code >= 300 || r.body == null || r.body.isEmpty()) return out;

            Pattern rowPat = Pattern.compile("<tr[^>]*class=[\"']prow\\d[\"'][^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern topicPat = Pattern.compile(
                "href=[\"'](viewtopic\\.php\\?t=\\d+[^\"']*)[\"'][^>]*>(?:<b>)?(.*?)(?:</b>)?</a>",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern magnetPat = Pattern.compile("href=[\"'](magnet:\\?[^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern dlPat = Pattern.compile("href=[\"']((?:https?:)?(?://[^/\"']+)?/download/\\d+)[\"']", Pattern.CASE_INSENSITIVE);
            Pattern seedPat = Pattern.compile("class=[\"']seedmed[\"'][^>]*>(?:<b>)?(\\d+)", Pattern.CASE_INSENSITIVE);
            Pattern leechPat = Pattern.compile("class=[\"']leechmed[\"'][^>]*>(?:<b>)?(\\d+)", Pattern.CASE_INSENSITIVE);
            Pattern sizePat = Pattern.compile(
                "(\\d+(?:[.,]\\d+)?)(?:\\s|&nbsp;|&#160;)*(TB|GB|MB|KB|ТБ|ГБ|МБ)",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

            List<NnmCandidate> cands = new ArrayList<NnmCandidate>();
            Matcher rm = rowPat.matcher(r.body);
            while (rm.find() && cands.size() < 8) {
                String row = rm.group(1);
                Matcher tm = topicPat.matcher(row);
                String topicRel = "";
                String title = "";
                while (tm.find()) {
                    String cand = stripTags(htmlUnescape(tm.group(2))).trim();
                    if (cand.length() >= 3) {
                        topicRel = htmlUnescape(tm.group(1));
                        title = cand;
                        break;
                    }
                }
                if (title.isEmpty()) continue;

                NnmCandidate c = new NnmCandidate();
                c.title = title;
                c.topicUrl = NNM_MIRROR + "/forum/" + topicRel;

                Matcher mm = magnetPat.matcher(row);
                c.magnet = mm.find() ? htmlUnescape(mm.group(1)) : "";

                Matcher sdm = seedPat.matcher(row);
                if (sdm.find()) c.seeds = safeInt(sdm.group(1));
                Matcher lm = leechPat.matcher(row);
                if (lm.find()) c.peers = safeInt(lm.group(1));

                c.sizeStr = "—";
                c.sizeBytes = 0L;
                Matcher szm = sizePat.matcher(row);
                if (szm.find()) {
                    String unit = szm.group(2).toUpperCase(Locale.ROOT)
                        .replace("ТБ", "TB").replace("ГБ", "GB").replace("МБ", "MB");
                    c.sizeStr = szm.group(1).replace(',', '.') + " " + unit;
                    c.sizeBytes = parseSizeBytes(c.sizeStr);
                }
                cands.add(c);
            }

            if (cands.isEmpty()) return out;

            // Fetch magnet links from public topic pages in parallel (NNMClub doesn't put magnets in tracker.php)
            ExecutorService tp = Executors.newFixedThreadPool(Math.min(4, cands.size()));
            try {
                List<Callable<JacRedClient.TorrentItem>> calls = new ArrayList<Callable<JacRedClient.TorrentItem>>();
                for (final NnmCandidate c : cands) {
                    calls.add(new Callable<JacRedClient.TorrentItem>() {
                        @Override public JacRedClient.TorrentItem call() {
                            String mag = c.magnet;
                            if (mag == null || mag.isEmpty()) {
                                mag = fetchMagnetFromPage(c.topicUrl, "windows-1251");
                            }
                            if (mag == null || mag.isEmpty()) return null;
                            return buildItem(c.title, mag, c.sizeStr, c.sizeBytes, c.seeds, c.peers, "nnmclub.to");
                        }
                    });
                }
                List<Future<JacRedClient.TorrentItem>> futs = tp.invokeAll(calls, 6, TimeUnit.SECONDS);
                for (Future<JacRedClient.TorrentItem> f : futs) {
                    if (f.isDone() && !f.isCancelled()) {
                        try {
                            JacRedClient.TorrentItem ti = f.get();
                            if (ti != null) out.add(ti);
                        } catch (Throwable ignored) {}
                    }
                }
            } finally {
                tp.shutdownNow();
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String fetchMagnetFromPage(String url, String charset) {
        try {
            Map<String, String> h = new HashMap<String, String>();
            h.put("Accept", "text/html,application/xhtml+xml");
            HttpUtil.Response r = HttpUtil.get(url, h, 4500, charset);
            if (r.code < 200 || r.code >= 300 || r.body == null) return "";
            Matcher m = Pattern.compile("href=[\"'](magnet:\\?[^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(r.body);
            if (m.find()) return htmlUnescape(m.group(1));
        } catch (Throwable ignored) {}
        return "";
    }

    // ==================== RUTRACKER (WINDOWS-1251 BEST-EFFORT) ====================
    private static List<JacRedClient.TorrentItem> searchRuTracker(String query) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        try {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Accept", "text/html,application/xhtml+xml");
            String url = RUTRACKER_MIRROR + "/forum/tracker.php?nm=" + HttpUtil.encWin1251(query);
            HttpUtil.Response r = HttpUtil.get(url, headers, 5500, "windows-1251");
            if (r.code < 200 || r.code >= 300 || r.body == null || !r.body.contains("magnet:")) return out;

            Pattern rowPat = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern magnetPat = Pattern.compile("href=[\"'](magnet:\\?[^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
        Pattern dlPat = Pattern.compile("href=[\"']((?:https?:)?(?://[^/\"']+)?/download/\\d+)[\"']", Pattern.CASE_INSENSITIVE);
            Pattern titlePat = Pattern.compile("class=[\"'][^\"']*tLink[^\"']*[\"'][^>]*>(.*?)</a>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern seedPat = Pattern.compile("class=[\"']seedmed[\"'][^>]*>(.*?)<", Pattern.CASE_INSENSITIVE);
            Pattern leechPat = Pattern.compile("class=[\"']leechmed[\"'][^>]*>(.*?)<", Pattern.CASE_INSENSITIVE);
            Pattern sizePat = Pattern.compile(
                "(\\d+(?:[.,]\\d+)?)(?:\\s|&nbsp;|&#160;)*(TB|GB|MB|KB|ТБ|ГБ|МБ)",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

            Matcher rm = rowPat.matcher(r.body);
            while (rm.find() && out.size() < 20) {
                String row = rm.group(1);
                if (!row.contains("magnet:")) continue;
                Matcher mm = magnetPat.matcher(row);
                if (!mm.find()) continue;
                String magnet = htmlUnescape(mm.group(1));
                Matcher tm = titlePat.matcher(row);
                if (!tm.find()) continue;
                String title = stripTags(htmlUnescape(tm.group(1))).trim();
                int seeds = 0, peers = 0;
                Matcher sdm = seedPat.matcher(row);
                if (sdm.find()) seeds = extractFirstInt(sdm.group(1));
                Matcher lm = leechPat.matcher(row);
                if (lm.find()) peers = extractFirstInt(lm.group(1));
                String sizeStr = "—";
                long sizeBytes = 0L;
                Matcher szm = sizePat.matcher(row);
                if (szm.find()) {
                    String unit = szm.group(2).toUpperCase(Locale.ROOT)
                        .replace("ТБ", "TB").replace("ГБ", "GB").replace("МБ", "MB");
                    sizeStr = szm.group(1).replace(',', '.') + " " + unit;
                    sizeBytes = parseSizeBytes(sizeStr);
                }
                out.add(buildItem(title, magnet, sizeStr, sizeBytes, seeds, peers, "rutracker.org"));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static JacRedClient.TorrentItem buildItem(
            String title, String magnet, String sizeStr, long sizeBytes, int seeds, int peers, String tracker) {
        JacRedClient.TorrentItem ti = new JacRedClient.TorrentItem();
        ti.title = title;
        ti.magnet = magnet;
        ti.size = sizeStr;
        ti.sizeBytes = sizeBytes;
        ti.seeds = seeds;
        ti.peers = peers;
        ti.tracker = tracker;

        String low = title.toLowerCase(Locale.ROOT);
        if (low.contains("2160p") || low.contains(" 4k") || low.contains("4k ") || low.contains("uhd")) ti.quality = "4K";
        else if (low.contains("1080p") || low.contains("1080i") || low.contains("bdremux")) ti.quality = "1080p";
        else if (low.contains("720p") || low.contains("hdrip")) ti.quality = "720p";
        else if (low.contains("480p")) ti.quality = "480p";
        else ti.quality = "HD";

        if (low.contains("x265") || low.contains("h265") || low.contains("h.265") || low.contains("hevc") || low.contains("av1")) {
            ti.codec = "HEVC";
            ti.isHevc = true;
        } else {
            ti.codec = "H.264";
            ti.isHevc = false;
        }

        Matcher vm = VOICE_PAT.matcher(title);
        ti.voice = vm.find() ? vm.group(1) : "Оригинал / MVO";
        ti.adWarning = AdSkipStore.detectAdInTitle(title);
        return ti;
    }

    private static List<JacRedClient.TorrentItem> dedupAndSort(List<JacRedClient.TorrentItem> raw, boolean allow4kHevc) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        Set<String> seen = new HashSet<String>();
        for (JacRedClient.TorrentItem ti : raw) {
            if (!allow4kHevc && "4K".equals(ti.quality)) continue;
            String key;
            Matcher m = BTIH_PAT.matcher(ti.magnet);
            if (m.find()) {
                key = m.group(1).toLowerCase(Locale.US);
            } else {
                key = (ti.title + "|" + ti.size).toLowerCase(Locale.ROOT);
            }
            if (seen.add(key)) out.add(ti);
        }

        Collections.sort(out, new Comparator<JacRedClient.TorrentItem>() {
            @Override public int compare(JacRedClient.TorrentItem a, JacRedClient.TorrentItem b) {
                boolean aAd = a.adWarning != null && !a.adWarning.isEmpty();
                boolean bAd = b.adWarning != null && !b.adWarning.isEmpty();
                if (aAd != bAd) return aAd ? 1 : -1;
                if (b.seeds != a.seeds) return b.seeds - a.seeds;
                return b.peers - a.peers;
            }
        });
        return out.size() > 50 ? new ArrayList<JacRedClient.TorrentItem>(out.subList(0, 50)) : out;
    }

    private static long parseSizeBytes(String s) {
        try {
            String low = s.toLowerCase(Locale.ROOT).replace(',', '.');
            Matcher m = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(low);
            if (!m.find()) return 0L;
            double v = Double.parseDouble(m.group(1));
            if (low.contains("tb")) return (long) (v * 1024 * 1024 * 1024 * 1024);
            if (low.contains("gb")) return (long) (v * 1024 * 1024 * 1024);
            if (low.contains("mb")) return (long) (v * 1024 * 1024);
            if (low.contains("kb")) return (long) (v * 1024);
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static int extractFirstInt(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("(\\d+)").matcher(s);
        return m.find() ? safeInt(m.group(1)) : 0;
    }

    private static int safeInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { return 0; }
    }

    private static String stripTags(String s) {
        if (s == null) return "";
        return s.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    private static String htmlUnescape(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&#160;", " ");
    }
}
