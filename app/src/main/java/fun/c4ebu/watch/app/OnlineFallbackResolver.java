package fun.c4ebu.watch.app;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class OnlineFallbackResolver {

    public static class OnlineSource {
        public String label = "";
        public String url = "";
        public String referer = "https://kinobox.tv/";
    }

    public static List<OnlineSource> resolve(TitleItem item, int episode) {
        List<OnlineSource> out = new ArrayList<OnlineSource>();
        if (item == null) return out;

        // 1. Direct Kinobox API (Alloha, Collaps, Lumex, Vibix, Turbo, Kodik)
        try {
            String q = "";
            if (!item.kpId.isEmpty()) q = "kinopoisk=" + HttpUtil.enc(item.kpId);
            else if (!item.imdbId.isEmpty()) q = "imdb=" + HttpUtil.enc(item.imdbId);
            else if (!item.title.isEmpty()) q = "title=" + HttpUtil.enc(item.title);
            if (!q.isEmpty()) {
                HttpUtil.Response r = HttpUtil.get("https://kinobox.tv/api/players?" + q, null, 9000);
                if (r.code >= 200 && r.code < 300 && r.body != null) {
                    String b = r.body.trim();
                    JSONArray arr = b.startsWith("[") ? new JSONArray(b) : new JSONObject(b).optJSONArray("data");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            String iframe = o.optString("iframeUrl", "");
                            if (iframe.isEmpty()) continue;
                            OnlineSource s = new OnlineSource();
                            s.label = o.optString("type", "Балансер");
                            s.url = iframe.startsWith("//") ? "https:" + iframe : iframe;
                            out.add(s);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. EN fallback (VidLink)
        if (!item.tmdbId.isEmpty()) {
            OnlineSource v = new OnlineSource();
            v.label = "VidLink (EN)";
            v.url = item.isSeriesLike()
                ? ("https://vidlink.pro/tv/" + item.tmdbId + "/1/" + Math.max(1, episode))
                : ("https://vidlink.pro/movie/" + item.tmdbId);
            out.add(v);
        }
        return out;
    }
}
