package fun.c4ebu.watch.app;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

public final class JacRedClient {

    public static class TorrentItem implements Serializable {
        public String title = "";
        public String magnet = "";
        public String torrentUrl = "";
        public String size = "—";
        public long sizeBytes = 0;
        public int seeds = 0;
        public int peers = 0;
        public String quality = "HD";
        public String codec = "H.264";
        public boolean isHevc = false;
        public String voice = "";
        public String tracker = "JacRed";
        public String adWarning = "";
    }

    private static final String[] JACRED_HOSTS = new String[] {
        Config.JACRED_URL,
        "https://jacred.xyz",
        "https://jr.maxvol.pro",
        "https://jac.red"
    };

    private static final long CACHE_TTL_MS = 12L * 60L * 1000L;
    private static final Map<String, CacheEntry> cache = new LinkedHashMap<String, CacheEntry>();
    private static long lastReqTs = 0L;

    private static class CacheEntry {
        long exp;
        List<TorrentItem> items;
    }

    public static List<TorrentItem> search(String title, String origTitle, int year, boolean isSeries, boolean allow4kHevc) {
        String key = (title + "|" + origTitle + "|" + year + "|" + allow4kHevc).toLowerCase(Locale.ROOT);
        synchronized (cache) {
            CacheEntry ce = cache.get(key);
            if (ce != null && System.currentTimeMillis() < ce.exp) return new ArrayList<TorrentItem>(ce.items);
        }

        List<String> queries = new ArrayList<String>();
        String t = cleanQuery(title);
        String o = cleanQuery(origTitle);
        if (!t.isEmpty() && year > 0) queries.add(t + " " + year);
        if (!t.isEmpty() && !queries.contains(t)) queries.add(t);
        if (!o.isEmpty() && year > 0 && !o.equalsIgnoreCase(t)) queries.add(o + " " + year);
        if (!o.isEmpty() && !o.equalsIgnoreCase(t) && !queries.contains(o)) queries.add(o);

        List<TorrentItem> res = new ArrayList<TorrentItem>();
        for (String q : queries) {
            JSONArray raw = fetchRaw(q);
            res = normalize(raw, isSeries, allow4kHevc);
            if (!res.isEmpty()) break;
        }

        if (!res.isEmpty()) {
            synchronized (cache) {
                if (cache.size() > 120) cache.clear();
                CacheEntry ce = new CacheEntry();
                ce.exp = System.currentTimeMillis() + CACHE_TTL_MS;
                ce.items = new ArrayList<TorrentItem>(res);
                cache.put(key, ce);
            }
        }
        return res;
    }

    private static String cleanQuery(String s) {
        if (s == null) return "";
        return s.replaceAll("[/:?!\"'«»()\\[\\].,;—–]", " ").replaceAll("\\s+", " ").trim();
    }

    private static JSONArray fetchRaw(String q) {
        for (String host : JACRED_HOSTS) {
            if (host == null || host.isEmpty()) continue;
            try {
                synchronized (JacRedClient.class) {
                    long diff = System.currentTimeMillis() - lastReqTs;
                    if (diff < 350) Thread.sleep(350 - diff);
                    lastReqTs = System.currentTimeMillis();
                }
                String url = host + "/api/v1.0/torrents?search=" + HttpUtil.enc(q);
                Map<String, String> h = new HashMap<String, String>();
                if (host.equals(Config.JACRED_URL) && Config.JACRED_API_KEY != null && !Config.JACRED_API_KEY.isEmpty()) {
                    h.put("X-Api-Key", Config.JACRED_API_KEY);
                }
                h.put("Accept", "application/json");

                HttpUtil.Response r = HttpUtil.get(url, h, 8500, "UTF-8");
                if (r.code >= 200 && r.code < 300 && r.body != null) {
                    String b = r.body.trim();
                    if (b.startsWith("[")) {
                        JSONArray arr = new JSONArray(b);
                        if (arr.length() > 0) return arr;
                    } else if (b.startsWith("{")) {
                        JSONArray arr = new JSONObject(b).optJSONArray("Results");
                        if (arr != null && arr.length() > 0) return arr;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return new JSONArray();
    }

    private static List<TorrentItem> normalize(JSONArray arr, boolean isSeries, boolean allow4kHevc) {
        List<TorrentItem> out = new ArrayList<TorrentItem>();
        if (arr == null) return out;
        Set<String> seen = new HashSet<String>();
        Pattern btih = Pattern.compile("btih:([a-fA-F0-9]{32,40})", Pattern.CASE_INSENSITIVE);
        Pattern voicePat = Pattern.compile(
            "(Дубляж|Лицензия|Red Head Sound|RHS|LostFilm|HDRezka|NewStudio|AlexFilm|Kubik|Кубик в Кубе|"
                + "Jaskier|TVShows|AniLIBRIA|AniDUB|StudioBand|Студийная Банда|JAM|Пифагор|Мосфильм|"
                + "Многоголосый|MVO|DVO|Субтитры)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            int seeds = o.optInt("sid", o.optInt("seeders", 0));
            String magnet = o.optString("magnet", o.optString("link", "")).trim();
            if (!magnet.startsWith("magnet:")) continue;

            Matcher m = btih.matcher(magnet);
            String dedup = m.find() ? m.group(1).toLowerCase(Locale.US) : magnet;
            if (!seen.add(dedup)) continue;

            String title = o.optString("title", o.optString("name", "Раздача")).trim();
            String low = (title + " " + o.optString("videotype", "") + " " + o.optString("quality", "")).toLowerCase(Locale.ROOT);
            boolean is4k = low.contains("2160p") || low.contains(" 4k") || low.contains("4k ") || low.contains("uhd");
            if (!allow4kHevc && is4k) continue;

            TorrentItem ti = new TorrentItem();
            ti.title = title;
            ti.magnet = magnet;
            ti.sizeBytes = o.optLong("size", 0L);
            ti.size = formatBytes(ti.sizeBytes);
            ti.seeds = seeds;
            ti.peers = o.optInt("pir", o.optInt("peers", 0));
            ti.tracker = o.optString("tracker", "JacRed");

            if (is4k) ti.quality = "4K";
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

            JSONArray vs = o.optJSONArray("voices");
            if (vs != null && vs.length() > 0) {
                ti.voice = vs.optString(0, "");
                if (vs.length() > 1) ti.voice += ", " + vs.optString(1, "");
            } else {
                Matcher vm = voicePat.matcher(title);
                ti.voice = vm.find() ? vm.group(1) : "Оригинал / MVO";
            }
            ti.adWarning = AdSkipStore.detectAdInTitle(title);
            out.add(ti);
        }

        // If there are seeded releases, hide 0-seed dead entries
        boolean hasSeeded = false;
        for (TorrentItem ti : out) {
            if (ti.seeds > 0) { hasSeeded = true; break; }
        }
        if (hasSeeded) {
            List<TorrentItem> filtered = new ArrayList<TorrentItem>();
            for (TorrentItem ti : out) {
                if (ti.seeds > 0) filtered.add(ti);
            }
            out = filtered;
        }

        Collections.sort(out, new Comparator<TorrentItem>() {
            @Override
            public int compare(TorrentItem a, TorrentItem b) {
                boolean aAd = a.adWarning != null && !a.adWarning.isEmpty();
                boolean bAd = b.adWarning != null && !b.adWarning.isEmpty();
                if (aAd != bAd) return aAd ? 1 : -1;
                if (b.seeds != a.seeds) return b.seeds - a.seeds;
                return b.peers - a.peers;
            }
        });
        return out.size() > 40 ? new ArrayList<TorrentItem>(out.subList(0, 40)) : out;
    }

    public static String formatBytes(long b) {
        if (b <= 0) return "—";
        double gb = b / (1024.0 * 1024.0 * 1024.0);
        if (gb >= 1.0) return String.format(Locale.US, gb >= 10.0 ? "%.1f GB" : "%.2f GB", gb);
        return Math.round(b / (1024.0 * 1024.0)) + " MB";
    }
}
