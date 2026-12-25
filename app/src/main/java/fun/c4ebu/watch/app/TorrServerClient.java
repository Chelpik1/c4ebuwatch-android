package fun.c4ebu.watch.app;

import android.content.Context;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Optional TorrServer client ported from c4ebuwatch-torrserver-vps/services/torrServerService.js.
 * Used when the user configures a TorrServer URL in Settings (works even through VPN / CGNAT).
 */
public final class TorrServerClient {

    public static boolean isConfigured(Context ctx) {
        String u = Config.getTorrServerUrl(ctx);
        return u != null && (u.startsWith("http://") || u.startsWith("https://"));
    }

    public static LocalTorrentEngine.PrepareResult prepareOnServer(
            Context ctx, String magnet, String title, String poster) {
        LocalTorrentEngine.PrepareResult res = new LocalTorrentEngine.PrepareResult();
        String baseUrl = Config.getTorrServerUrl(ctx);
        String auth = Config.getTorrServerAuth(ctx);
        if (baseUrl.isEmpty()) {
            res.error = "TorrServer URL не задан";
            return res;
        }
        try {
            JSONObject addReq = new JSONObject();
            addReq.put("action", "add");
            addReq.put("link", magnet);
            addReq.put("title", title == null ? "" : title);
            addReq.put("poster", poster == null ? "" : poster);
            addReq.put("save_to_db", false);

            JSONObject addResp = postJson(baseUrl + "/torrents", auth, addReq.toString(), 15000);
            String hash = addResp.optString("hash", addResp.optString("Hash", "")).trim();
            if (hash.isEmpty()) {
                res.error = "TorrServer не вернул hash раздачи";
                return res;
            }

            // Poll TorrServer for metadata up to ~15s (same logic as torrServerService.js)
            List<LocalTorrentEngine.TorrentFileEntry> files = new ArrayList<LocalTorrentEngine.TorrentFileEntry>();
            for (int i = 0; i < 12; i++) {
                JSONObject getReq = new JSONObject();
                getReq.put("action", "get");
                getReq.put("hash", hash);
                JSONObject info = postJson(baseUrl + "/torrents", auth, getReq.toString(), 10000);
                files = extractVideoFiles(info, baseUrl, hash);
                if (!files.isEmpty()) break;
                Thread.sleep(1200);
            }

            if (files.isEmpty()) {
                res.error = "TorrServer не получил список файлов (таймаут 15с)";
                return res;
            }
            res.ok = true;
            res.key = ""; // remote stream, no local libtorrent handle
            res.files = files;
        } catch (Throwable t) {
            res.error = "Ошибка TorrServer: " + (t.getMessage() != null ? t.getMessage() : "нет связи");
        }
        return res;
    }

    private static List<LocalTorrentEngine.TorrentFileEntry> extractVideoFiles(
            JSONObject info, String baseUrl, String hash) {
        List<LocalTorrentEngine.TorrentFileEntry> out = new ArrayList<LocalTorrentEngine.TorrentFileEntry>();
        if (info == null) return out;
        JSONArray stats = info.optJSONArray("file_stats");
        if (stats == null) {
            String dataStr = info.optString("data", "");
            if (dataStr.startsWith("{")) {
                try {
                    JSONObject parsed = new JSONObject(dataStr);
                    JSONObject ts = parsed.optJSONObject("TorrServer");
                    if (ts != null) stats = ts.optJSONArray("Files");
                } catch (Throwable ignored) {}
            }
        }
        if (stats == null) return out;

        for (int i = 0; i < stats.length(); i++) {
            JSONObject f = stats.optJSONObject(i);
            if (f == null) continue;
            String path = f.optString("path", "");
            String low = path.toLowerCase(Locale.US);
            if (low.endsWith(".mkv") || low.endsWith(".mp4") || low.endsWith(".avi")
                    || low.endsWith(".ts") || low.endsWith(".m2ts") || low.endsWith(".mov") || low.endsWith(".webm")) {
                LocalTorrentEngine.TorrentFileEntry fe = new LocalTorrentEngine.TorrentFileEntry();
                fe.index = f.optInt("id", i + 1);
                fe.path = path;
                int sl = path.lastIndexOf('/');
                fe.name = sl >= 0 ? path.substring(sl + 1) : path;
                fe.length = f.optLong("length", 0L);
                fe.streamUrl = baseUrl + "/stream?link=" + HttpUtil.enc(hash) + "&index=" + fe.index + "&play";
                out.add(fe);
            }
        }
        Collections.sort(out, new Comparator<LocalTorrentEngine.TorrentFileEntry>() {
            @Override public int compare(LocalTorrentEngine.TorrentFileEntry a, LocalTorrentEngine.TorrentFileEntry b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    private static JSONObject postJson(String urlStr, String auth, String body, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        c.setRequestProperty("Accept", "application/json");
        if (auth != null && !auth.isEmpty()) {
            String b64 = Base64.encodeToString(auth.getBytes(Charset.forName("UTF-8")), Base64.NO_WRAP);
            c.setRequestProperty("Authorization", "Basic " + b64);
        }
        byte[] data = body.getBytes(Charset.forName("UTF-8"));
        c.setRequestProperty("Content-Length", String.valueOf(data.length));
        OutputStream os = c.getOutputStream();
        os.write(data);
        os.flush();
        os.close();

        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            InputStream is = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            is.close();
            String txt = bos.toString("UTF-8").trim();
            return txt.startsWith("{") ? new JSONObject(txt) : new JSONObject();
        } finally {
            c.disconnect();
        }
    }
}
