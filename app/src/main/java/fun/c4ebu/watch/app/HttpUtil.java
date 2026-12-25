package fun.c4ebu.watch.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public final class HttpUtil {

    private static final Pattern CHARSET_PAT = Pattern.compile("charset=([a-zA-Z0-9._-]+)", Pattern.CASE_INSENSITIVE);

    public static class Response {
        public int code;
        public String body = "";
        public String finalUrl = "";
    }

    public static String enc(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    /** URL path segment encoding: uses %20 instead of + (required by Rutor /search/.../query). */
    public static String encPath(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    /** Windows-1251 query encoding (required by NNMClub and RuTracker). */
    public static String encWin1251(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s, "windows-1251"); } catch (Exception e) { return enc(s); }
    }

    public static Response get(String urlStr, Map<String, String> headers, int timeoutMs) throws Exception {
        return get(urlStr, headers, timeoutMs, null);
    }

    public static Response get(String urlStr, Map<String, String> headers, int timeoutMs, String forcedCharset) throws Exception {
        String currentUrl = urlStr;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection c = (HttpURLConnection) new URL(currentUrl).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            // Handle redirects manually so http <-> https cross-protocol redirects work on Android
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", Config.USER_AGENT);
            c.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7");
            c.setRequestProperty("Accept-Encoding", "gzip");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        c.setRequestProperty(e.getKey(), e.getValue());
                    }
                }
            }

            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.trim().isEmpty()) {
                    Response r = new Response();
                    r.code = code;
                    r.finalUrl = currentUrl;
                    return r;
                }
                currentUrl = new URL(new URL(currentUrl), loc.trim()).toString();
                continue;
            }
            return read(c, code, forcedCharset);
        }
        Response r = new Response();
        r.code = 310;
        r.finalUrl = currentUrl;
        return r;
    }

    public static Response postForm(String urlStr, String formBody, Map<String, String> headers, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setDoOutput(true);
        c.setRequestProperty("User-Agent", Config.USER_AGENT);
        c.setRequestProperty("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8");
        c.setRequestProperty("Accept-Encoding", "gzip");
        byte[] data = formBody.getBytes("UTF-8");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        c.setRequestProperty("Content-Length", String.valueOf(data.length));
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        OutputStream os = c.getOutputStream();
        os.write(data);
        os.flush();
        os.close();
        int code = c.getResponseCode();
        return read(c, code, null);
    }

    private static Response read(HttpURLConnection c, int code, String forcedCharset) throws Exception {
        Response r = new Response();
        try {
            r.code = code;
            r.finalUrl = c.getURL() != null ? c.getURL().toString() : "";
            InputStream raw = (r.code >= 200 && r.code < 400) ? c.getInputStream() : c.getErrorStream();
            if (raw != null) {
                String enc = c.getContentEncoding();
                InputStream is = (enc != null && enc.toLowerCase(Locale.US).contains("gzip"))
                    ? new GZIPInputStream(raw)
                    : raw;
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                is.close();
                byte[] bytes = bos.toByteArray();

                String cs = forcedCharset;
                if (cs == null || cs.isEmpty()) {
                    cs = detectCharset(c.getContentType(), bytes);
                }
                try {
                    r.body = new String(bytes, Charset.forName(cs));
                } catch (Throwable ignored) {
                    r.body = new String(bytes, Charset.forName("UTF-8"));
                }
            }
        } finally {
            c.disconnect();
        }
        return r;
    }

    private static String detectCharset(String contentType, byte[] bytes) {
        if (contentType != null) {
            Matcher m = CHARSET_PAT.matcher(contentType);
            if (m.find()) return m.group(1).trim();
        }
        try {
            int headLen = Math.min(bytes.length, 2048);
            String head = new String(bytes, 0, headLen, Charset.forName("ISO-8859-1"));
            Matcher m = CHARSET_PAT.matcher(head);
            if (m.find()) return m.group(1).trim();
        } catch (Throwable ignored) {}
        return "UTF-8";
    }
}
