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
        String t = title == null ? "" : title.trim();
        String o = origTitle == null ? "" : origTitle.trim();
        if (!t.isEmpty() && year > 0) queries.add(t + " " + year);
        if (!o.isEmpty() && year > 0 && !o.equalsIgnoreCase(t)) queries.add(o + " " + year);
        if (!t.isEmpty()) queries.add(t);
        if (!o.isEmpty() && !o.equalsIgnoreCase(t)) queries.add(o);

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

    private static JSONArray fetchRaw(String q) {
        try {
            synchronized (JacRedClient.class) {
                long diff = System.currentTimeMillis() - lastReqTs;
                if (diff < 520) Thread.sleep(520 - diff);
                lastReqTs = System.currentTimeMillis();
            }
            String url = Config.JACRED_URL + "/api/v1.0/torrents?search=" + HttpUtil.enc(q);
            Map<String, String> h = new HashMap<String, String>();
            h.put("X-Api-Key", Config.JACRED_API_KEY);
            h.put("User-Agent", Config.USER_AGENT);
            h.put("Accept", "application/json");

            for (int attempt = 1; attempt <= 2; attempt++) {
                HttpUtil.Response r = HttpUtil.get(url, h, 14000);
                if (r.code == 429) {
                    Thread.sleep(1100L * attempt);
                    continue;
                }
                if (r.code >= 200 && r.code < 300 && r.body != null) {
                    String b = r.body.trim();
                    if (b.startsWith("[")) return new JSONArray(b);
                    if (b.startsWith("{")) {
                        JSONArray arr = new JSONObject(b).optJSONArray("Results");
                        if (arr != null) return arr;
                    }
                }
                break;
            }
        } catch (Throwable ignored) {}
        return new JSONArray();
    }

    private static List<TorrentItem> normalize(JSONArray arr, boolean isSeries, boolean allow4kHevc) {
        List<TorrentItem> out = new ArrayList<TorrentItem>();
        if (arr == null) return out;
        Set<String> seen = new HashSet<String>();
        Pattern btih = Pattern.compile("btih:([a-fA-F0-9]{32,40})", Pattern.CASE_INSENSITIVE);
        Pattern voicePat = Pattern.compile("(Дубляж|Лицензия|Red Head Sound|RHS|LostFilm|HDRezka|NewStudio|AlexFilm|Kubik|Кубик в Кубе|Jaskier|TVShows|AniLIBRIA|AniDUB|StudioBand|Студийная Банда|JAM|Пифагор|Мосфильм|Многоголосый|MVO|DVO|Субтитры)", Pattern.CASE_INSENSITIVE);

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            int seeds = o.optInt("sid", o.optInt("seeders", 0));
            if (seeds <= 0) continue;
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

        Collections.sort(out, new Comparator<TorrentItem>() {
            private int qRank(String q) {
                if ("4K".equals(q)) return 4;
                if ("1080p".equals(q)) return 3;
                if ("720p".equals(q)) return 2;
                return 1;
            }
            @Override
            public int compare(TorrentItem a, TorrentItem b) {
                if (a.isHevc != b.isHevc) return a.isHevc ? 1 : -1;
                int qr = qRank(b.quality) - qRank(a.quality);
                if (qr != 0) return qr;
                return b.seeds - a.seeds;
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
