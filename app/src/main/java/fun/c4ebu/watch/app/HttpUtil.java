package fun.c4ebu.watch.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

public final class HttpUtil {

    public static class Response {
        public int code;
        public String body = "";
        public String finalUrl = "";
    }

    public static String enc(String s) {
        if (s == null) return "";
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    public static Response get(String urlStr, Map<String, String> headers, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", Config.USER_AGENT);
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) c.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        return read(c);
    }

    public static Response postForm(String urlStr, String formBody, Map<String, String> headers, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setDoOutput(true);
        c.setRequestProperty("User-Agent", Config.USER_AGENT);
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
        return read(c);
    }

    private static Response read(HttpURLConnection c) throws Exception {
        Response r = new Response();
        try {
            r.code = c.getResponseCode();
            r.finalUrl = c.getURL() != null ? c.getURL().toString() : "";
            InputStream is = (r.code >= 200 && r.code < 400) ? c.getInputStream() : c.getErrorStream();
            if (is != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                is.close();
                r.body = bos.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
        return r;
    }
}
