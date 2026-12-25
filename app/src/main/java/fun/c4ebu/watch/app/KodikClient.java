package fun.c4ebu.watch.app;

import android.util.Base64;
import java.io.Serializable;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Strict Kodik API search + direct ad-free HLS/MP4 stream extractor.
 * Matches original c4ebuwatch film.js strictly:
 * 1. Search by kinopoisk_id with exact kinopoisk_id verification.
 * 2. Search by imdb_id with exact imdb_id verification.
 * 3. Search by title with strict=true + exact normalized title & year (+/-1) filter
 *    anchored to a single kinopoisk_id (never mixes random unrelated movies/dramas!).
 */
public final class KodikClient {

    private static final int[] COMMON_SHIFTS = new int[] { 18, 13, 11, 14, 7, 5, 20 };
    private static final String KODIK_MOVIE_TYPES = "foreign-movie,russian-movie,soviet-cartoon,foreign-cartoon,russian-cartoon,anime";
    private static final String KODIK_SERIAL_TYPES = "foreign-serial,russian-serial,multi-part-film,cartoon-serial,anime-serial";
    private static final String KODIK_ALL_TYPES = KODIK_MOVIE_TYPES + "," + KODIK_SERIAL_TYPES;

    public static class KodikTranslation implements Serializable {
        public String translationId = "";
        public String voiceTitle = "Оригинал";
        public String link = "";
        public String quality = "";
        public int episodesCount = 1;
        public String type = "";
        public List<String> episodes = new ArrayList<String>();
        public Map<String, String> episodeLinks = new LinkedHashMap<String, String>();
    }

    public static class ExtractResult {
        public boolean ok = false;
        public String streamUrl = "";
        public String referer = "https://kodikplayer.com/";
        public Map<String, String> qualities = new LinkedHashMap<String, String>();
        public List<AdSkipStore.SkipSegment> skipSegments = new ArrayList<AdSkipStore.SkipSegment>();
        public String error = "";
    }

    private static String normTitle(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT)
            .replace('ё', 'е')
            .replaceAll("[^\\p{L}\\p{N}]+", " ")
            .trim();
    }

    private static JSONArray queryKodik(String params) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Accept", "application/json");
        for (String token : Config.KODIK_TOKENS) {
            try {
                String url = "https://kodik-api.com/search?token=" + HttpUtil.enc(token)
                    + "&with_episodes=true&with_material_data=true&limit=100&" + params;
                HttpUtil.Response r = HttpUtil.get(url, h, 8500);
                if (r.code >= 200 && r.code < 300 && r.body != null && r.body.trim().startsWith("{")) {
                    JSONArray arr = new JSONObject(r.body).optJSONArray("results");
                    if (arr != null) return arr;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public static List<KodikTranslation> search(TitleItem item) {
        List<KodikTranslation> out = new ArrayList<KodikTranslation>();
        if (item == null) return out;

        List<JSONObject> matched = new ArrayList<JSONObject>();

        // 1. Strict search by Kinopoisk ID
        if (item.kpId != null && !item.kpId.trim().isEmpty()) {
            String kp = item.kpId.trim();
            JSONArray arr = queryKodik("kinopoisk_id=" + HttpUtil.enc(kp));
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject r = arr.optJSONObject(i);
                    if (r != null && kp.equals(String.valueOf(r.opt("kinopoisk_id")))) {
                        matched.add(r);
                    }
                }
            }
        }

        // 2. Strict search by IMDB ID
        if (matched.isEmpty() && item.imdbId != null && !item.imdbId.trim().isEmpty()) {
            String imdb = item.imdbId.trim();
            JSONArray arr = queryKodik("imdb_id=" + HttpUtil.enc(imdb));
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject r = arr.optJSONObject(i);
                    if (r != null && imdb.equalsIgnoreCase(r.optString("imdb_id", ""))) {
                        matched.add(r);
                    }
                }
            }
        }

        // 3. Strict search by exact normalized title + year (+/-1), anchored to single release
        if (matched.isEmpty() && item.title != null && !item.title.trim().isEmpty()) {
            String types = item.isSeriesLike() ? KODIK_SERIAL_TYPES : KODIK_MOVIE_TYPES;
            JSONArray arr = queryKodik("title=" + HttpUtil.enc(item.title.trim()) + "&strict=true&types=" + HttpUtil.enc(types));
            if (arr == null || arr.length() == 0) {
                arr = queryKodik("title=" + HttpUtil.enc(item.title.trim()) + "&strict=true&types=" + HttpUtil.enc(KODIK_ALL_TYPES));
            }
            if (arr != null && arr.length() > 0) {
                String tNorm = normTitle(item.title);
                String oNorm = normTitle(item.origTitle);
                List<JSONObject> exact = new ArrayList<JSONObject>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject r = arr.optJSONObject(i);
                    if (r == null) continue;
                    JSONObject md = r.optJSONObject("material_data");
                    String rt = normTitle(r.optString("title", md != null ? md.optString("title", "") : ""));
                    String ro = normTitle(r.optString("title_orig", md != null ? md.optString("title_en", "") : ""));
                    boolean titleOk = (!tNorm.isEmpty() && (rt.equals(tNorm) || ro.equals(tNorm)))
                        || (!oNorm.isEmpty() && (rt.equals(oNorm) || ro.equals(oNorm)));
                    int rYear = r.optInt("year", 0);
                    boolean yearOk = (item.year <= 0 || rYear <= 0 || Math.abs(rYear - item.year) <= 1);
                    if (titleOk && yearOk) {
                        exact.add(r);
                    }
                }
                if (!exact.isEmpty()) {
                    String anchorKp = "";
                    for (JSONObject r : exact) {
                        String kp = r.optString("kinopoisk_id", "");
                        if (!kp.isEmpty() && !"null".equals(kp)) { anchorKp = kp; break; }
                    }
                    if (!anchorKp.isEmpty()) {
                        for (JSONObject r : exact) {
                            if (anchorKp.equals(r.optString("kinopoisk_id", ""))) matched.add(r);
                        }
                    } else {
                        matched.addAll(exact);
                    }
                }
            }
        }

        if (matched.isEmpty()) return out;

        Map<String, KodikTranslation> dedup = new LinkedHashMap<String, KodikTranslation>();
        for (int i = 0; i < matched.size(); i++) {
            JSONObject o = matched.get(i);
            String link = o.optString("link", "");
            if (link.isEmpty()) continue;
            if (link.startsWith("//")) link = "https:" + link;

            JSONObject tr = o.optJSONObject("translation");
            String trId = tr != null ? String.valueOf(tr.opt("id")) : ("t_" + i);
            String voice = tr != null ? tr.optString("title", "Озвучка") : "Озвучка";
            String key = trId + "|" + voice;

            KodikTranslation kt = new KodikTranslation();
            kt.translationId = trId;
            kt.voiceTitle = voice;
            kt.link = link;
            kt.quality = o.optString("quality", "");
            kt.type = o.optString("type", "");
            kt.episodesCount = Math.max(1, o.optInt("episodes_count", 1));

            JSONObject seasons = o.optJSONObject("seasons");
            if (seasons != null) {
                JSONArray sKeys = seasons.names();
                if (sKeys != null) {
                    for (int sIdx = 0; sIdx < sKeys.length(); sIdx++) {
                        String sNum = sKeys.optString(sIdx);
                        JSONObject sObj = seasons.optJSONObject(sNum);
                        if (sObj == null) continue;
                        JSONObject eps = sObj.optJSONObject("episodes");
                        if (eps == null) continue;
                        JSONArray eKeys = eps.names();
                        if (eKeys == null) continue;
                        for (int eIdx = 0; eIdx < eKeys.length(); eIdx++) {
                            String eNum = eKeys.optString(eIdx);
                            String eLink = eps.optString(eNum, "");
                            if (!eLink.isEmpty()) {
                                if (eLink.startsWith("//")) eLink = "https:" + eLink;
                                String label = "S" + sNum + "E" + eNum;
                                kt.episodes.add(label);
                                kt.episodeLinks.put(label, eLink);
                            }
                        }
                    }
                    if (!kt.episodes.isEmpty()) {
                        kt.episodesCount = kt.episodes.size();
                    }
                }
            }

            if (!dedup.containsKey(key) || kt.episodesCount > dedup.get(key).episodesCount) {
                dedup.put(key, kt);
            }
        }
        out.addAll(dedup.values());
        return out;
    }

    public static ExtractResult extractStream(String rawLink, String requestedEpisode) {
        ExtractResult res = new ExtractResult();
        if (rawLink == null || rawLink.trim().isEmpty()) {
            res.error = "Пустая ссылка Kodik";
            return res;
        }
        try {
            String cleanUrl = rawLink.trim();
            if (cleanUrl.startsWith("//")) cleanUrl = "https:" + cleanUrl;
            cleanUrl = cleanUrl
                .replace("kodik.info", "kodikplayer.com")
                .replace("kodikdb.com", "kodikplayer.com")
                .replace("cloud.kodik-storage.com", "kodikplayer.com");

            String domain = "kodikplayer.com";
            Matcher dm = Pattern.compile("https?://([^/]+)").matcher(cleanUrl);
            if (dm.find()) domain = dm.group(1);

            Map<String, String> pageHeaders = new HashMap<String, String>();
            pageHeaders.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            pageHeaders.put("Referer", "https://shikimori.io/");

            HttpUtil.Response pageRes = HttpUtil.get(cleanUrl, pageHeaders, 10000);
            if (pageRes.code < 200 || pageRes.code >= 300 || pageRes.body == null) {
                res.error = "Kodik HTTP " + pageRes.code;
                return res;
            }
            String html = pageRes.body;

            JSONObject urlParams = new JSONObject();
            Matcher upm = Pattern.compile("urlParams\\s*=\\s*['\"]?(\\{[^']+\\})['\"]?").matcher(html);
            if (upm.find()) {
                try { urlParams = new JSONObject(upm.group(1)); } catch (Throwable ignored) {}
            }

            String dVal = optParam(urlParams, "d", findGroup(html, "var\\s+domain\\s*=\\s*[\"']([^\"']+)[\"']"), "shikimori.io");
            String dSignVal = optParam(urlParams, "d_sign", findGroup(html, "var\\s+d_sign\\s*=\\s*[\"']([^\"']+)[\"']"), "");
            String pdVal = optParam(urlParams, "pd", findGroup(html, "var\\s+pd\\s*=\\s*[\"']([^\"']+)[\"']"), domain);
            String pdSignVal = optParam(urlParams, "pd_sign", findGroup(html, "var\\s+pd_sign\\s*=\\s*[\"']([^\"']+)[\"']"), "");
            String refRaw = optParam(urlParams, "ref", findGroup(html, "var\\s+ref\\s*=\\s*[\"']([^\"']+)[\"']"), "https://shikimori.io/");
            String refVal = refRaw;
            try { refVal = URLDecoder.decode(refRaw, "UTF-8"); } catch (Throwable ignored) {}
            String refSignVal = optParam(urlParams, "ref_sign", findGroup(html, "var\\s+ref_sign\\s*=\\s*[\"']([^\"']+)[\"']"), "");

            String epNum = (requestedEpisode != null && !requestedEpisode.isEmpty()) ? requestedEpisode : "1";
            try {
                URL u = new URL(cleanUrl);
                String q = u.getQuery();
                if (q != null) {
                    for (String pair : q.split("&")) {
                        if (pair.startsWith("episode=")) {
                            epNum = pair.substring(8);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            String videoType = "seria";
            String videoId = "";
            String videoHash = "";

            Matcher seriaM = Pattern.compile("/(seria|video)/(\\d+)/([a-f0-9]+)", Pattern.CASE_INSENSITIVE).matcher(cleanUrl);
            if (seriaM.find()) {
                videoType = seriaM.group(1);
                String idInHtml = findGroup(html, "var\\s+videoId\\s*=\\s*[\"']?(\\d+)[\"']?");
                videoId = !idInHtml.isEmpty() ? idInHtml : seriaM.group(2);
                videoHash = seriaM.group(3);
            } else {
                String epPat1 = "<option[^>]*value=[\"']" + Pattern.quote(epNum) + "[\"'][^>]*data-id=[\"']([^\"']+)[\"'][^>]*data-hash=[\"']([^\"']+)[\"']";
                String epPat2 = "<option[^>]*data-id=[\"']([^\"']+)[\"'][^>]*data-hash=[\"']([^\"']+)[\"'][^>]*value=[\"']" + Pattern.quote(epNum) + "[\"']";
                Matcher em1 = Pattern.compile(epPat1, Pattern.CASE_INSENSITIVE).matcher(html);
                Matcher em2 = Pattern.compile(epPat2, Pattern.CASE_INSENSITIVE).matcher(html);
                if (em1.find()) {
                    videoId = em1.group(1);
                    videoHash = em1.group(2);
                } else if (em2.find()) {
                    videoId = em2.group(1);
                    videoHash = em2.group(2);
                } else {
                    Matcher sel = Pattern.compile("<option[^>]*selected[^>]*data-id=[\"']([^\"']+)[\"'][^>]*data-hash=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
                    if (sel.find()) {
                        videoId = sel.group(1);
                        videoHash = sel.group(2);
                    } else {
                        String vidInHtml = findGroup(html, "var\\s+videoId\\s*=\\s*[\"']?(\\d+)[\"']?");
                        String hashInHtml = findGroup(html, "var\\s+videoHash\\s*=\\s*[\"']?([a-f0-9]+)[\"']?");
                        String serialId = findGroup(html, "var\\s+serialId\\s*=\\s*(?:Number\\()?[\"']?(\\d+)[\"']?\\)?");
                        String serialHash = findGroup(html, "var\\s+serialHash\\s*=\\s*[\"']?([a-f0-9]+)[\"']?");
                        String typeMatch = findGroup(html, "videoInfo\\.type\\s*=\\s*[\"']([^\"']+)[\"']");
                        if (!vidInHtml.isEmpty() && !hashInHtml.isEmpty()) {
                            videoId = vidInHtml;
                            videoHash = hashInHtml;
                            videoType = "seria";
                        } else if (!serialId.isEmpty() && !serialHash.isEmpty()) {
                            videoId = serialId;
                            videoHash = serialHash;
                            videoType = !typeMatch.isEmpty() ? typeMatch : "serial";
                        }
                    }
                }
            }

            if (videoId.isEmpty() || videoHash.isEmpty()) {
                res.error = "Не удалось получить ID/hash серии Kodik";
                return res;
            }

            res.skipSegments.addAll(parseSkipSegments(html));

            String form = "d=" + HttpUtil.enc(dVal)
                + "&d_sign=" + HttpUtil.enc(dSignVal)
                + "&pd=" + HttpUtil.enc(pdVal)
                + "&pd_sign=" + HttpUtil.enc(pdSignVal)
                + "&ref=" + HttpUtil.enc(refVal)
                + "&ref_sign=" + HttpUtil.enc(refSignVal)
                + "&bad_user=false"
                + "&type=" + HttpUtil.enc(videoType)
                + "&hash=" + HttpUtil.enc(videoHash)
                + "&id=" + HttpUtil.enc(videoId);

            Map<String, String> ftorHeaders = new HashMap<String, String>();
            ftorHeaders.put("Referer", cleanUrl);
            ftorHeaders.put("X-Requested-With", "XMLHttpRequest");
            ftorHeaders.put("Accept", "application/json, text/javascript, */*; q=0.01");

            HttpUtil.Response ftorRes = HttpUtil.postForm("https://" + domain + "/ftor", form, ftorHeaders, 10000);
            if (ftorRes.code == 404) {
                ftorRes = HttpUtil.postForm("https://" + domain + "/gvi", form, ftorHeaders, 10000);
            }
            if (ftorRes.code < 200 || ftorRes.code >= 300 || ftorRes.body == null) {
                res.error = "Kodik /ftor HTTP " + ftorRes.code;
                return res;
            }

            JSONObject ftorJson = new JSONObject(ftorRes.body);
            JSONObject rawLinks = ftorJson.optJSONObject("links");
            if (rawLinks == null) {
                res.error = "Нет ссылок в ответе Kodik";
                return res;
            }

            Integer detectedShift = null;
            JSONArray qNames = rawLinks.names();
            if (qNames != null) {
                for (int i = 0; i < qNames.length(); i++) {
                    String qKey = qNames.optString(i);
                    JSONArray arr = rawLinks.optJSONArray(qKey);
                    if (arr == null || arr.length() == 0) continue;
                    JSONObject firstObj = arr.optJSONObject(0);
                    String cipherSrc = firstObj != null ? firstObj.optString("src", "") : arr.optString(0, "");
                    if (cipherSrc.isEmpty()) continue;
                    DecodePair dp = decodeKodikBase64(cipherSrc, detectedShift);
                    if (dp != null) {
                        detectedShift = dp.shift;
                        String label = qKey.endsWith("p") ? qKey : (qKey + "p");
                        res.qualities.put(label, dp.url);
                    }
                }
            }

            if (res.qualities.isEmpty()) {
                res.error = "Не удалось расшифровать поток Kodik";
                return res;
            }

            String best = res.qualities.get("720p");
            if (best == null) best = res.qualities.get("480p");
            if (best == null) best = res.qualities.get("360p");
            if (best == null) best = res.qualities.values().iterator().next();

            res.ok = true;
            res.streamUrl = best;
            res.referer = "https://" + domain + "/";
        } catch (Throwable t) {
            res.error = "Ошибка Kodik: " + t.getMessage();
        }
        return res;
    }

    private static class DecodePair {
        final String url;
        final int shift;
        DecodePair(String url, int shift) { this.url = url; this.shift = shift; }
    }

    private static DecodePair decodeKodikBase64(String cipher, Integer knownShift) {
        if (cipher == null || cipher.isEmpty()) return null;
        if (cipher.startsWith("//") || cipher.startsWith("http://") || cipher.startsWith("https://")) {
            return new DecodePair(cipher.startsWith("//") ? "https:" + cipher : cipher, 0);
        }
        if (knownShift != null) {
            String u = tryShift(cipher, knownShift);
            if (u != null) return new DecodePair(u, knownShift);
        }
        for (int s : COMMON_SHIFTS) {
            String u = tryShift(cipher, s);
            if (u != null) return new DecodePair(u, s);
        }
        for (int s = 1; s <= 25; s++) {
            String u = tryShift(cipher, s);
            if (u != null) return new DecodePair(u, s);
        }
        return null;
    }

    private static String tryShift(String cipher, int shift) {
        try {
            String shifted = caesarShift(cipher, shift).replace('-', '+').replace('_', '/');
            while (shifted.length() % 4 != 0) shifted += "=";
            byte[] decodedBytes = Base64.decode(shifted, Base64.DEFAULT);
            String decoded = new String(decodedBytes, "UTF-8");
            if ((decoded.startsWith("//") || decoded.startsWith("http://") || decoded.startsWith("https://"))
                    && (decoded.contains(".m3u8") || decoded.contains(".mp4"))) {
                return decoded.startsWith("//") ? "https:" + decoded : decoded;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String caesarShift(String text, int shift) {
        int norm = ((shift % 26) + 26) % 26;
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                sb.append((char) (((c - 'A' - norm + 26) % 26) + 'A'));
            } else if (c >= 'a' && c <= 'z') {
                sb.append((char) (((c - 'a' - norm + 26) % 26) + 'a'));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static List<AdSkipStore.SkipSegment> parseSkipSegments(String html) {
        List<AdSkipStore.SkipSegment> out = new ArrayList<AdSkipStore.SkipSegment>();
        Matcher m1 = Pattern.compile("parseSkipButton\\s*\\(\\s*[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (m1.find()) {
            String[] chunks = m1.group(1).split(",");
            for (String ch : chunks) {
                String[] bounds = ch.trim().split("-");
                if (bounds.length == 2) {
                    long s = parseTimeToken(bounds[0]);
                    long e = parseTimeToken(bounds[1]);
                    if (s >= 0 && e > s + 10) {
                        String kind = s >= 600 ? "ending" : "opening";
                        out.add(new AdSkipStore.SkipSegment(s, e, kind, "kodik"));
                    }
                }
            }
        }
        Matcher m2 = Pattern.compile("skips\\s*=\\s*(\\[[^\\]]+\\])").matcher(html);
        if (m2.find()) {
            try {
                JSONArray arr = new JSONArray(m2.group(1));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    long s = o.optLong("start", -1);
                    long e = o.optLong("end", -1);
                    if (s >= 0 && e > s + 10) {
                        String t = o.optString("type", o.optString("kind", "")).toLowerCase(Locale.US);
                        String kind = (t.contains("ed") || t.contains("end") || (!t.contains("op") && s >= 600)) ? "ending" : "opening";
                        out.add(new AdSkipStore.SkipSegment(s, e, kind, "kodik"));
                    }
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static long parseTimeToken(String raw) {
        try {
            String[] parts = raw.trim().split(":");
            if (parts.length == 1) return Long.parseLong(parts[0]);
            if (parts.length == 2) return Long.parseLong(parts[0]) * 60L + Long.parseLong(parts[1]);
            if (parts.length == 3) return Long.parseLong(parts[0]) * 3600L + Long.parseLong(parts[1]) * 60L + Long.parseLong(parts[2]);
        } catch (Throwable ignored) {}
        return -1L;
    }

    private static String optParam(JSONObject o, String key, String regexVal, String def) {
        String v = o != null ? o.optString(key, "") : "";
        if (!v.isEmpty()) return v;
        if (regexVal != null && !regexVal.isEmpty()) return regexVal;
        return def;
    }

    private static String findGroup(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : "";
    }
}
