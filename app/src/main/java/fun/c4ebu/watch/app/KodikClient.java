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
 * Kodik API search + direct ad-free HLS/MP4 stream extractor.
 * Ported directly from KomboKowatch (server.ts):
 * - Searches kodik-api.com by kinopoisk_id / imdb_id / title.
 * - Extracts signed urlParams, videoId/videoHash/videoType, and skipButton segments.
 * - POSTs to /ftor (fallback /gvi on 404).
 * - Decodes Caesar-shifted Base64 stream URLs.
 */
public final class KodikClient {

    private static final int[] COMMON_SHIFTS = new int[] { 18, 13, 11, 14, 7, 5, 20 };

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

    public static List<KodikTranslation> search(TitleItem item) {
        List<KodikTranslation> out = new ArrayList<KodikTranslation>();
        if (item == null) return out;

        for (String token : Config.KODIK_TOKENS) {
            try {
                StringBuilder url = new StringBuilder("https://kodik-api.com/search?token=");
                url.append(HttpUtil.enc(token));
                url.append("&with_episodes=true&with_material_data=true&limit=100");
                if (!item.kpId.isEmpty()) {
                    url.append("&kinopoisk_id=").append(HttpUtil.enc(item.kpId));
                } else if (!item.imdbId.isEmpty()) {
                    url.append("&imdb_id=").append(HttpUtil.enc(item.imdbId));
                } else if (!item.title.isEmpty()) {
                    url.append("&title=").append(HttpUtil.enc(item.title));
                } else {
                    return out;
                }

                Map<String, String> h = new HashMap<String, String>();
                h.put("Accept", "application/json");
                HttpUtil.Response r = HttpUtil.get(url.toString(), h, 9000);
                if (r.code < 200 || r.code >= 300 || r.body == null || r.body.trim().isEmpty()) {
                    continue;
                }
                JSONObject json = new JSONObject(r.body);
                JSONArray results = json.optJSONArray("results");
                if (results == null || results.length() == 0) {
                    // Fallback by title if kpId/imdbId returned empty
                    if (!item.kpId.isEmpty() || !item.imdbId.isEmpty()) {
                        String tUrl = "https://kodik-api.com/search?token=" + HttpUtil.enc(token)
                            + "&with_episodes=true&with_material_data=true&limit=50&title="
                            + HttpUtil.enc(item.title);
                        HttpUtil.Response r2 = HttpUtil.get(tUrl, h, 8000);
                        if (r2.code >= 200 && r2.code < 300 && r2.body != null) {
                            results = new JSONObject(r2.body).optJSONArray("results");
                        }
                    }
                }
                if (results == null) continue;

                Map<String, KodikTranslation> dedup = new LinkedHashMap<String, KodikTranslation>();
                for (int i = 0; i < results.length(); i++) {
                    JSONObject o = results.optJSONObject(i);
                    if (o == null) continue;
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
                if (!out.isEmpty()) return out;
            } catch (Throwable ignored) {}
        }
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

            // 1. urlParams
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

            // 2. Episode & ID / Hash / Type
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

            // 3. Skip segments (opening / ending)
            res.skipSegments.addAll(parseSkipSegments(html));

            // 4. POST to /ftor (fallback /gvi on 404)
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
