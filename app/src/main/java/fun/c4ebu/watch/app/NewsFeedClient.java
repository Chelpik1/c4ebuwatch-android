package fun.c4ebu.watch.app;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Fetches upcoming announcements & news feed from Kinopoisk Unofficial API and Shikimori news.
 */
public final class NewsFeedClient {

    public static class NewsItem {
        public String badge = "АНОНС";
        public String title = "";
        public String subtitle = "";
        public String date = "";
        public String kpId = "";
        public String poster = "";
    }

    public static List<NewsItem> fetchAll() {
        List<NewsItem> out = new ArrayList<NewsItem>();
        out.addAll(fetchKinopoiskPremieres());
        out.addAll(fetchShikimoriNews());
        return out;
    }

    private static List<NewsItem> fetchKinopoiskPremieres() {
        List<NewsItem> out = new ArrayList<NewsItem>();
        try {
            Calendar cal = Calendar.getInstance();
            int year = cal.get(Calendar.YEAR);
            String[] months = new String[] {
                "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
                "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER"
            };
            String month = months[cal.get(Calendar.MONTH)];
            String url = "https://kinopoiskapiunofficial.tech/api/v2.2/films/premieres?year=" + year + "&month=" + month;
            Map<String, String> h = new HashMap<String, String>();
            h.put("X-API-KEY", Config.KP_API_KEY);
            h.put("Accept", "application/json");
            HttpUtil.Response r = HttpUtil.get(url, h, 8000);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;

            JSONObject json = new JSONObject(r.body);
            JSONArray items = json.optJSONArray("items");
            if (items == null) return out;
            int max = Math.min(items.length(), 16);
            for (int i = 0; i < max; i++) {
                JSONObject o = items.optJSONObject(i);
                if (o == null) continue;
                NewsItem n = new NewsItem();
                n.badge = "ПРЕМЬЕРА КП";
                n.title = o.optString("nameRu", o.optString("nameEn", ""));
                n.date = o.optString("premiereRu", "");
                n.kpId = String.valueOf(o.optInt("kinopoiskId", 0));
                if ("0".equals(n.kpId)) n.kpId = "";
                n.poster = o.optString("posterUrlPreview", "");
                JSONArray genres = o.optJSONArray("genres");
                if (genres != null && genres.length() > 0) {
                    StringBuilder gsb = new StringBuilder();
                    for (int g = 0; g < Math.min(2, genres.length()); g++) {
                        JSONObject go = genres.optJSONObject(g);
                        if (go != null) {
                            if (gsb.length() > 0) gsb.append(" • ");
                            gsb.append(go.optString("genre", ""));
                        }
                    }
                    n.subtitle = gsb.toString();
                }
                if (!n.title.isEmpty()) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static List<NewsItem> fetchShikimoriNews() {
        List<NewsItem> out = new ArrayList<NewsItem>();
        try {
            String url = "https://shikimori.one/api/topics?type=News&limit=10";
            Map<String, String> h = new HashMap<String, String>();
            h.put("Accept", "application/json");
            HttpUtil.Response r = HttpUtil.get(url, h, 7000);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;
            JSONArray arr = new JSONArray(r.body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                NewsItem n = new NewsItem();
                n.badge = "АНИМЕ НОВОСТЬ";
                n.title = o.optString("topic_title", "");
                String body = o.optString("body", "").replaceAll("\\[[^\\]]+\\]", "").trim();
                n.subtitle = body.length() > 110 ? (body.substring(0, 110) + "...") : body;
                String created = o.optString("created_at", "");
                n.date = created.length() >= 10 ? created.substring(0, 10) : "";
                if (!n.title.isEmpty()) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static TitleItem toTitleItem(NewsItem n) {
        TitleItem t = new TitleItem();
        t.title = n.title;
        t.kpId = n.kpId;
        t.poster = n.poster;
        t.description = n.subtitle;
        t.kind = "movie";
        if (n.date != null && n.date.length() >= 4) {
            try { t.year = Integer.parseInt(n.date.substring(0, 4)); } catch (Throwable ignored) {}
        }
        return t;
    }
}
