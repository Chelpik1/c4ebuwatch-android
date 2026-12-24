package fun.c4ebu.watch.app;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class CatalogApi {

    public static class FilterState {
        public String sort = "new"; // new | popular | rating
        public int genreId = 0;
        public int yearFrom = 0;
        public int yearTo = 0;
        public double minRating = 0.0;
        public String country = "";

        public void reset() {
            sort = "new"; genreId = 0; yearFrom = 0; yearTo = 0; minRating = 0.0; country = "";
        }

        public int activeCount() {
            int c = 0;
            if (!"new".equals(sort)) c++;
            if (genreId > 0) c++;
            if (yearFrom > 0 || yearTo > 0) c++;
            if (minRating > 0.1) c++;
            if (!country.isEmpty()) c++;
            return c;
        }
    }

    private static Map<String, String> tmdbHeaders() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Authorization", "Bearer " + Config.TMDB_API_KEY);
        h.put("Accept", "application/json");
        return h;
    }

    private static Map<String, String> kpHeaders() {
        Map<String, String> h = new HashMap<String, String>();
        h.put("X-API-KEY", Config.KP_API_KEY);
        h.put("Accept", "application/json");
        return h;
    }

    private static boolean hasCyrillic(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0400 && c <= 0x04FF) return true;
        }
        return false;
    }

    public static List<TitleItem> fetchCatalog(String tab, FilterState f, int page) {
        List<TitleItem> out = new ArrayList<TitleItem>();
        if ("all".equals(tab)) {
            out.addAll(discoverTmdb("movie", tab, f, page));
            out.addAll(discoverTmdb("tv", tab, f, page));
        } else if ("movie".equals(tab) || "cartoon".equals(tab)) {
            out.addAll(discoverTmdb("movie", tab, f, page));
        } else {
            out.addAll(discoverTmdb("tv", tab, f, page));
        }
        return out;
    }

    private static List<TitleItem> discoverTmdb(String media, String tab, FilterState f, int page) {
        List<TitleItem> out = new ArrayList<TitleItem>();
        try {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            StringBuilder u = new StringBuilder("https://api.themoviedb.org/3/discover/").append(media)
                .append("?language=").append(Config.TMDB_LANG)
                .append("&page=").append(page)
                .append("&include_adult=false");

            if ("new".equals(f.sort)) {
                u.append("&sort_by=").append("movie".equals(media) ? "primary_release_date.desc" : "first_air_date.desc");
            } else if ("rating".equals(f.sort)) {
                u.append("&sort_by=vote_average.desc");
            } else {
                u.append("&sort_by=popularity.desc");
            }

            if ("movie".equals(media)) u.append("&primary_release_date.lte=").append(today);
            else u.append("&first_air_date.lte=").append(today);

            if (f.yearFrom > 0) u.append("movie".equals(media) ? "&primary_release_date.gte=" : "&first_air_date.gte=").append(f.yearFrom).append("-01-01");
            if (f.yearTo > 0) u.append("movie".equals(media) ? "&primary_release_date.lte=" : "&first_air_date.lte=").append(f.yearTo).append("-12-31");
            if (f.minRating > 0.1) u.append("&vote_average.gte=").append(f.minRating);

            int minVotes = "turkish".equals(tab) ? 10 : ("rating".equals(f.sort) ? 120 : 60);
            u.append("&vote_count.gte=").append(minVotes);

            if ("cartoon".equals(tab)) u.append("&with_genres=16");
            else if ("anime".equals(tab)) u.append("&with_genres=16&with_original_language=ja");
            else if ("turkish".equals(tab)) u.append("&with_original_language=tr&with_genres=18|10749");
            else if (f.genreId > 0) u.append("&with_genres=").append(f.genreId);

            if (!f.country.isEmpty()) u.append("&with_origin_country=").append(f.country);

            HttpUtil.Response r = HttpUtil.get(u.toString(), tmdbHeaders(), 10000);
            if (r.code >= 200 && r.code < 300) {
                JSONArray arr = new JSONObject(r.body).optJSONArray("results");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        TitleItem it = parseTmdb(o, media, tab);
                        if (it != null && hasCyrillic(it.title) && !it.poster.isEmpty()) {
                            out.add(it);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static List<TitleItem> search(String query, int page) {
        List<TitleItem> out = new ArrayList<TitleItem>();
        try {
            String u = "https://api.themoviedb.org/3/search/multi?language=" + Config.TMDB_LANG
                + "&query=" + HttpUtil.enc(query) + "&page=" + page + "&include_adult=false";
            HttpUtil.Response r = HttpUtil.get(u, tmdbHeaders(), 10000);
            if (r.code >= 200 && r.code < 300) {
                JSONArray arr = new JSONObject(r.body).optJSONArray("results");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String mt = o.optString("media_type", "");
                        if (!"movie".equals(mt) && !"tv".equals(mt)) continue;
                        TitleItem it = parseTmdb(o, mt, "all");
                        if (it != null && !it.title.isEmpty()) out.add(it);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static TitleItem parseTmdb(JSONObject o, String media, String tab) {
        TitleItem it = new TitleItem();
        it.tmdbId = String.valueOf(o.optInt("id", 0));
        it.title = o.optString("title", o.optString("name", "")).trim();
        it.origTitle = o.optString("original_title", o.optString("original_name", "")).trim();
        it.description = o.optString("overview", "").trim();
        String date = o.optString("release_date", o.optString("first_air_date", ""));
        if (date.length() >= 4) {
            try { it.year = Integer.parseInt(date.substring(0, 4)); } catch (Throwable ignored) {}
        }
        it.rating = o.optDouble("vote_average", 0.0);
        String p = o.optString("poster_path", "");
        if (!p.isEmpty() && !"null".equals(p)) it.poster = "https://image.tmdb.org/t/p/w500" + p;
        String b = o.optString("backdrop_path", "");
        if (!b.isEmpty() && !"null".equals(b)) it.backdrop = "https://image.tmdb.org/t/p/w780" + b;

        if ("turkish".equals(tab)) it.kind = "turkish";
        else if ("anime".equals(tab)) it.kind = "anime";
        else if ("cartoon".equals(tab)) it.kind = "cartoon";
        else it.kind = "tv".equals(media) ? "serial" : "movie";
        return it;
    }

    public static void enrichDetails(TitleItem it) {
        if (it == null) return;
        try {
            if (!it.tmdbId.isEmpty()) {
                String media = it.isSeriesLike() ? "tv" : "movie";
                String u = "https://api.themoviedb.org/3/" + media + "/" + it.tmdbId
                    + "?language=" + Config.TMDB_LANG + "&append_to_response=external_ids";
                HttpUtil.Response r = HttpUtil.get(u, tmdbHeaders(), 9000);
                if (r.code >= 200 && r.code < 300) {
                    JSONObject o = new JSONObject(r.body);
                    String ov = o.optString("overview", "").trim();
                    if (!ov.isEmpty()) it.description = ov;
                    JSONObject ext = o.optJSONObject("external_ids");
                    if (ext != null && it.imdbId.isEmpty()) it.imdbId = ext.optString("imdb_id", "");
                    if (it.imdbId.isEmpty()) it.imdbId = o.optString("imdb_id", "");
                    JSONArray gs = o.optJSONArray("genres");
                    if (gs != null && gs.length() > 0) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < Math.min(3, gs.length()); i++) {
                            if (i > 0) sb.append(", ");
                            sb.append(gs.optJSONObject(i).optString("name", ""));
                        }
                        it.genres = sb.toString();
                    }
                    int rt = o.optInt("runtime", 0);
                    if (rt > 0) it.duration = rt + " мин";
                    JSONArray pcs = o.optJSONArray("origin_country");
                    if (pcs != null && pcs.length() > 0) it.countries = pcs.optString(0, "");
                }
            }
            if (it.kpId.isEmpty() && !it.title.isEmpty()) {
                String u = "https://kinopoiskapiunofficial.tech/api/v2.1/films/search-by-keyword?keyword=" + HttpUtil.enc(it.title);
                HttpUtil.Response r = HttpUtil.get(u, kpHeaders(), 7000);
                if (r.code >= 200 && r.code < 300) {
                    JSONArray films = new JSONObject(r.body).optJSONArray("films");
                    if (films != null && films.length() > 0) {
                        JSONObject f = films.optJSONObject(0);
                        it.kpId = String.valueOf(f.optInt("filmId", 0));
                        String desc = f.optString("description", "").trim();
                        if (it.description.length() < 40 && !desc.isEmpty()) it.description = desc;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
}
