package fun.c4ebu.watch.app;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Dedicated feeds for Bottom Navigation:
 * - Announcements tab: Kinopoisk upcoming premieres (current + next month) with posters & KP IDs.
 * - News tab: Cinema news RSS (Film.ru / KinoNews) + Shikimori anime news.
 */
public final class NewsFeedClient {

    public static class NewsItem {
        public String badge = "АНОНС";
        public String title = "";
        public String subtitle = "";
        public String date = "";
        public String kpId = "";
        public String poster = "";
        public String link = "";
    }

    public static List<NewsItem> fetchAnnouncements() {
        List<NewsItem> out = new ArrayList<NewsItem>();
        String[] months = new String[] {
            "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
            "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER"
        };
        Calendar cal = Calendar.getInstance();
        for (int offset = 0; offset < 2; offset++) {
            Calendar c = (Calendar) cal.clone();
            c.add(Calendar.MONTH, offset);
            int year = c.get(Calendar.YEAR);
            String month = months[c.get(Calendar.MONTH)];
            out.addAll(fetchKinopoiskPremieresMonth(year, month, 18));
        }
        return out;
    }

    public static List<NewsItem> fetchNews() {
        List<NewsItem> out = new ArrayList<NewsItem>();
        out.addAll(fetchRssNews("https://www.film.ru/export/rss.xml", "КИНО НОВОСТЬ", 14));
        if (out.size() < 6) {
            out.addAll(fetchRssNews("https://www.kinonews.ru/rss/", "КИНО НОВОСТЬ", 12));
        }
        out.addAll(fetchShikimoriNews(10));
        return out;
    }

    private static List<NewsItem> fetchKinopoiskPremieresMonth(int year, String month, int limit) {
        List<NewsItem> out = new ArrayList<NewsItem>();
        try {
            String url = "https://kinopoiskapiunofficial.tech/api/v2.2/films/premieres?year=" + year + "&month=" + month;
            Map<String, String> h = new HashMap<String, String>();
            h.put("X-API-KEY", Config.KP_API_KEY);
            h.put("Accept", "application/json");
            HttpUtil.Response r = HttpUtil.get(url, h, 8000);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;

            JSONObject json = new JSONObject(r.body);
            JSONArray items = json.optJSONArray("items");
            if (items == null) return out;
            int max = Math.min(items.length(), limit);
            for (int i = 0; i < max; i++) {
                JSONObject o = items.optJSONObject(i);
                if (o == null) continue;
                NewsItem n = new NewsItem();
                n.badge = "ПРЕМЬЕРА";
                n.title = o.optString("nameRu", o.optString("nameEn", ""));
                n.date = o.optString("premiereRu", "");
                int kid = o.optInt("kinopoiskId", 0);
                n.kpId = kid > 0 ? String.valueOf(kid) : "";
                n.poster = o.optString("posterUrlPreview", o.optString("posterUrl", ""));

                StringBuilder sub = new StringBuilder();
                JSONArray genres = o.optJSONArray("genres");
                if (genres != null) {
                    for (int g = 0; g < Math.min(3, genres.length()); g++) {
                        JSONObject go = genres.optJSONObject(g);
                        if (go != null) {
                            if (sub.length() > 0) sub.append(" · ");
                            sub.append(go.optString("genre", ""));
                        }
                    }
                }
                JSONArray countries = o.optJSONArray("countries");
                if (countries != null && countries.length() > 0) {
                    JSONObject co = countries.optJSONObject(0);
                    if (co != null) {
                        if (sub.length() > 0) sub.append(" · ");
                        sub.append(co.optString("country", ""));
                    }
                }
                n.subtitle = sub.toString();
                if (!n.title.isEmpty()) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static List<NewsItem> fetchRssNews(String rssUrl, String badge, int limit) {
        List<NewsItem> out = new ArrayList<NewsItem>();
        try {
            Map<String, String> h = new HashMap<String, String>();
            h.put("Accept", "application/rss+xml, application/xml, text/xml");
            HttpUtil.Response r = HttpUtil.get(rssUrl, h, 7000);
            if (r.code < 200 || r.code >= 300 || r.body == null) return out;

            Pattern itemPat = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Matcher m = itemPat.matcher(r.body);
            while (m.find() && out.size() < limit) {
                String block = m.group(1);
                String title = cleanXml(extractTag(block, "title"));
                String desc = cleanXml(extractTag(block, "description"));
                String date = cleanXml(extractTag(block, "pubDate"));
                String link = cleanXml(extractTag(block, "link"));
                String img = "";
                Matcher enc = Pattern.compile("enclosure[^>]*url=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(block);
                if (enc.find()) img = enc.group(1);

                if (title.isEmpty()) continue;
                NewsItem n = new NewsItem();
                n.badge = badge;
                n.title = title;
                n.subtitle = desc.length() > 140 ? (desc.substring(0, 140) + "...") : desc;
                n.date = date.length() > 16 ? date.substring(0, 16) : date;
                n.poster = img;
                n.link = link;
                out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static List<NewsItem> fetchShikimoriNews(int limit) {
        List<NewsItem> out = new ArrayList<NewsItem>();
        try {
            String url = "https://shikimori.one/api/topics?type=News&limit=" + limit;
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
                n.subtitle = body.length() > 140 ? (body.substring(0, 140) + "...") : body;
                String created = o.optString("created_at", "");
                n.date = created.length() >= 10 ? created.substring(0, 10) : "";
                if (!n.title.isEmpty()) out.add(n);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String extractTag(String xml, String tag) {
        Matcher m = Pattern.compile("<" + tag + "[^>]*>(.*?)</" + tag + ">", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(xml);
        return m.find() ? m.group(1) : "";
    }

    private static String cleanXml(String s) {
        if (s == null) return "";
        return s.replace("<![CDATA[", "")
            .replace("]]>", "")
            .replaceAll("<[^>]+>", " ")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replaceAll("\\s+", " ")
            .trim();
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
