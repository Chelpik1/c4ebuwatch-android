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
 * Direct client-side multi-tracker parser (zero JacRed API token usage when VPN is active).
 * Mirrors: rutor.info, rutor.media, rutor.is, nnmclub.to, rutracker.org.
 * Aggregates results, deduplicates by infoHash, detects likely baked-in ads/CAMRip,
 * and sorts by clean status -> seeders -> peers.
 */
public final class DirectTrackerClient {

    public static final String[] RUTOR_MIRRORS = new String[] {
        "https://rutor.info",
        "https://rutor.media",
        "https://rutor.is"
    };
    public static final String NNM_MIRROR = "https://nnmclub.to";
    public static final String RUTRACKER_MIRROR = "https://rutracker.org";

    private static final Pattern BTIH_PAT = Pattern.compile("btih:([a-fA-F0-9]{32,40})", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOICE_PAT = Pattern.compile(
        "(Дубляж|Лицензия|Red Head Sound|RHS|LostFilm|HDRezka|NewStudio|AlexFilm|Kubik|Кубик в Кубе|"
            + "Jaskier|TVShows|AniLIBRIA|AniDUB|StudioBand|Студийная Банда|JAM|Пифагор|Мосфильм|"
            + "Многоголосый|MVO|DVO|Субтитры)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public static List<JacRedClient.TorrentItem> searchAll(
            final String title, final String origTitle, final int year, final boolean allow4kHevc) {

        final List<String> queries = new ArrayList<String>();
        String t = title == null ? "" : title.trim();
        String o = origTitle == null ? "" : origTitle.trim();
        if (!t.isEmpty() && year > 0) queries.add(t + " " + year);
        if (!t.isEmpty()) queries.add(t);
        if (!o.isEmpty() && !o.equalsIgnoreCase(t)) queries.add(o);
        if (queries.isEmpty()) return new ArrayList<JacRedClient.TorrentItem>();

        final String primaryQ = queries.get(0);
        final String fallbackQ = queries.size() > 1 ? queries.get(1) : primaryQ;

        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<JacRedClient.TorrentItem> combined = new ArrayList<JacRedClient.TorrentItem>();
        try {
            List<Callable<List<JacRedClient.TorrentItem>>> tasks = new ArrayList<Callable<List<JacRedClient.TorrentItem>>>();
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    List<JacRedClient.TorrentItem> r = searchRutor(primaryQ);
                    if (r.isEmpty() && !fallbackQ.equals(primaryQ)) r = searchRutor(fallbackQ);
                    return r;
                }
            });
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    List<JacRedClient.TorrentItem> r = searchNnmClub(primaryQ);
                    if (r.isEmpty() && !fallbackQ.equals(primaryQ)) r = searchNnmClub(fallbackQ);
                    return r;
                }
            });
            tasks.add(new Callable<List<JacRedClient.TorrentItem>>() {
                @Override public List<JacRedClient.TorrentItem> call() {
                    return searchRuTracker(primaryQ);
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

        return dedupAndSort(combined, allow4kHevc);
    }

    /** Quick mirror availability check returning human-readable ping summary. */
    public static String pingMirrors() {
        String[] hosts = new String[] {
            "https://rutor.info",
            "https://rutor.media",
            "https://rutor.is",
            NNM_MIRROR,
            RUTRACKER_MIRROR
        };
        StringBuilder sb = new StringBuilder();
        for (String h : hosts) {
            long t0 = System.currentTimeMillis();
            boolean ok = false;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(h).openConnection();
                c.setRequestMethod("HEAD");
                c.setConnectTimeout(3500);
                c.setReadTimeout(3500);
                c.setRequestProperty("User-Agent", Config.USER_AGENT);
                int code = c.getResponseCode();
                ok = code >= 200 && code < 500;
                c.disconnect();
            } catch (Throwable ignored) {}
            long ms = System.currentTimeMillis() - t0;
            String shortName = h.replace("https://", "");
            sb.append(shortName).append(": ").append(ok ? (ms + " мс (OK)") : "недоступно").append("\n");
        }
        return sb.toString().trim();
    }

    private static List<JacRedClient.TorrentItem> searchRutor(String query) {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Accept", "text/html,application/xhtml+xml");
        String encoded = HttpUtil.enc(query);

        for (String mirror : RUTOR_MIRRORS) {
            try {
                String url = mirror + "/search/0/0/000/2/" + encoded;
                HttpUtil.Response r = HttpUtil.get(url, headers, 7000);
                if (r.code < 200 || r.code >= 300 || r.body == null || r.body.isEmpty()) continue;
                List<JacRedClient.TorrentItem> parsed = parseRutorHtml(r.body, mirror.replace("https://", ""));
                if (!parsed.isEmpty()) return parsed;
            } catch (Throwable ignored) {}
        }
        return new ArrayList<JacRedClient.TorrentItem>();
    }

    private static List<JacRedClient.TorrentItem> parseRutorHtml(String html, String trackerName) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        Pattern rowPat = Pattern.compile("<tr[^>]*class=\"(?:gai|tum)\"[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Pattern magnetPat = Pattern.compile("href=\"(magnet:\\?[^\"]+)\"", Pattern.CASE_INSENSITIVE);
        Pattern titlePat = Pattern.compile("href=\"/torrent/\\d+[^\"]*\"[^>]*>([^<]+)</a>", Pattern.CASE_INSENSITIVE);
        Pattern sizePat = Pattern.compile("(\\d+(?:[.,]\\d+)?\\s*(?:GB|MB|KB|ГБ|МБ))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        Pattern greenPat = Pattern.compile("class=\"green\"[^>]*>.*?(\\d+)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
        Pattern redPat = Pattern.compile("class=\"red\"[^>]*>.*?(\\d+)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

        Matcher rm = rowPat.matcher(html);
        while (rm.find() && out.size() < 40) {
            String row = rm.group(1);
            Matcher mm = magnetPat.matcher(row);
            if (!mm.find()) continue;
            String magnet = htmlUnescape(mm.group(1));

            Matcher tm = titlePat.matcher(row);
            if (!tm.find()) continue;
            String title = htmlUnescape(tm.group(1)).trim();

            String sizeStr = "—";
            long sizeBytes = 0L;
            Matcher sm = sizePat.matcher(row);
            if (sm.find()) {
                sizeStr = sm.group(1).replace("ГБ", "GB").replace("МБ", "MB");
                sizeBytes = parseSizeBytes(sizeStr);
            }

            int seeds = 0, peers = 0;
            Matcher gm = greenPat.matcher(row);
            if (gm.find()) seeds = safeInt(gm.group(1));
            Matcher pm = redPat.matcher(row);
            if (pm.find()) peers = safeInt(pm.group(1));

            JacRedClient.TorrentItem ti = buildItem(title, magnet, sizeStr, sizeBytes, seeds, peers, trackerName);
            out.add(ti);
        }
        return out;
    }

    private static List<JacRedClient.TorrentItem> searchNnmClub(String query) {
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        try {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Accept", "text/html,application/xhtml+xml");
            String url = NNM_MIRROR + "/forum/tracker.php?nm=" + HttpUtil.enc(query);
            HttpUtil.Response r = HttpUtil.get(url, headers, 7500);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;

            Pattern rowPat = Pattern.compile("<tr[^>]*class=\"prow\\d\"[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern titlePat = Pattern.compile("class=\"genmed\"[^>]*href=\"(viewtopic\\.php\\?t=\\d+)\"[^>]*><b>([^<]+)</b>", Pattern.CASE_INSENSITIVE);
            Pattern magnetPat = Pattern.compile("href=\"(magnet:\\?[^\"]+)\"", Pattern.CASE_INSENSITIVE);
            Pattern seedPat = Pattern.compile("class=\"seedmed\"[^>]*><b>(\\d+)</b>", Pattern.CASE_INSENSITIVE);
            Pattern leechPat = Pattern.compile("class=\"leechmed\"[^>]*><b>(\\d+)</b>", Pattern.CASE_INSENSITIVE);
            Pattern sizePat = Pattern.compile("(\\d+(?:[.,]\\d+)?\\s*(?:GB|MB|ГБ|МБ))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

            Matcher rm = rowPat.matcher(r.body);
            while (rm.find() && out.size() < 25) {
                String row = rm.group(1);
                Matcher mm = magnetPat.matcher(row);
                if (!mm.find()) continue;
                String magnet = htmlUnescape(mm.group(1));

                Matcher tm = titlePat.matcher(row);
                if (!tm.find()) continue;
                String title = htmlUnescape(tm.group(2)).trim();

                int seeds = 0, peers = 0;
                Matcher sdm = seedPat.matcher(row);
                if (sdm.find()) seeds = safeInt(sdm.group(1));
                Matcher lm = leechPat.matcher(row);
                if (lm.find()) peers = safeInt(lm.group(1));

                String sizeStr = "—";
                long sizeBytes = 0L;
                Matcher szm = sizePat.matcher(row);
                if (szm.find()) {
                    sizeStr = szm.group(1).replace("ГБ", "GB").replace("МБ", "MB");
                    sizeBytes = parseSizeBytes(sizeStr);
                }

                out.add(buildItem(title, magnet, sizeStr, sizeBytes, seeds, peers, "nnmclub.to"));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static List<JacRedClient.TorrentItem> searchRuTracker(String query) {
        // RuTracker search page typically requires auth; still attempt public tracker listing gracefully.
        List<JacRedClient.TorrentItem> out = new ArrayList<JacRedClient.TorrentItem>();
        try {
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Accept", "text/html,application/xhtml+xml");
            String url = RUTRACKER_MIRROR + "/forum/tracker.php?nm=" + HttpUtil.enc(query);
            HttpUtil.Response r = HttpUtil.get(url, headers, 6500);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;
            if (!r.body.contains("magnet:")) return out;

            Pattern rowPat = Pattern.compile("<tr[^>]*class=\"tCenter[^\"]*\"[^>]*>(.*?)</tr>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern magnetPat = Pattern.compile("href=\"(magnet:\\?[^\"]+)\"", Pattern.CASE_INSENSITIVE);
            Pattern titlePat = Pattern.compile("class=\"med tLink[^\"]*\"[^>]*>([^<]+)</a>", Pattern.CASE_INSENSITIVE);
            Pattern seedPat = Pattern.compile("class=\"seedmed\"[^>]*>(\\d+)<", Pattern.CASE_INSENSITIVE);
            Pattern leechPat = Pattern.compile("class=\"leechmed\"[^>]*>(\\d+)<", Pattern.CASE_INSENSITIVE);
            Pattern sizePat = Pattern.compile("(\\d+(?:[.,]\\d+)?\\s*(?:GB|MB|ГБ|МБ))", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

            Matcher rm = rowPat.matcher(r.body);
            while (rm.find() && out.size() < 20) {
                String row = rm.group(1);
                Matcher mm = magnetPat.matcher(row);
                if (!mm.find()) continue;
                String magnet = htmlUnescape(mm.group(1));
                Matcher tm = titlePat.matcher(row);
                if (!tm.find()) continue;
                String title = htmlUnescape(tm.group(1)).trim();
                int seeds = 0, peers = 0;
                Matcher sdm = seedPat.matcher(row);
                if (sdm.find()) seeds = safeInt(sdm.group(1));
                Matcher lm = leechPat.matcher(row);
                if (lm.find()) peers = safeInt(lm.group(1));
                String sizeStr = "—";
                long sizeBytes = 0L;
                Matcher szm = sizePat.matcher(row);
                if (szm.find()) {
                    sizeStr = szm.group(1).replace("ГБ", "GB").replace("МБ", "MB");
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

        String adWarn = AdSkipStore.detectAdInTitle(title);
        ti.adWarning = adWarn;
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
                // Prioritize clean releases over likely ad/CAMRip releases
                boolean aAd = a.adWarning != null && !a.adWarning.isEmpty();
                boolean bAd = b.adWarning != null && !b.adWarning.isEmpty();
                if (aAd != bAd) return aAd ? 1 : -1;
                // Then sort by seeders DESC, then peers DESC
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
            if (low.contains("gb")) return (long) (v * 1024 * 1024 * 1024);
            if (low.contains("mb")) return (long) (v * 1024 * 1024);
            if (low.contains("kb")) return (long) (v * 1024);
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static int safeInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { return 0; }
    }

    private static String htmlUnescape(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ");
    }
}
