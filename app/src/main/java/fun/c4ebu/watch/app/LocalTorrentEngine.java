package fun.c4ebu.watch.app;

import android.content.Context;
import android.os.Environment;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.libtorrent4j.FileStorage;
import org.libtorrent4j.Priority;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.TorrentStatus;

public final class LocalTorrentEngine {

    private static final Pattern BTIH_HEX = Pattern.compile("btih:([a-fA-F0-9]{40})", Pattern.CASE_INSENSITIVE);

    /** Proven HTTP & UDP public retrackers (HTTP trackers also work when VPN/carrier throttles UDP). */
    private static final String[] RETRACKERS = new String[] {
        "http://retracker.local/announce",
        "http://bt.t-ru.org/ann",
        "http://bt2.t-ru.org/ann",
        "http://bt3.t-ru.org/ann",
        "http://tracker.gbitt.info:80/announce",
        "http://open.acgnxtracker.com:80/announce",
        "http://tracker.opentrackr.org:1337/announce",
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://tracker.tiny-vps.com:6969/announce",
        "udp://open.demonii.com:1337/announce"
    };

    public static class TorrentFileEntry {
        public int index;
        public String name;
        public String path;
        public long length;
        public String streamUrl;
    }

    public static class DownloadEntry {
        public String key = "";
        public String title = "";
        public String magnet = "";
        public String savePath = "";
        public boolean keepAfterPlay = true;
        public boolean paused = false;
        public TorrentHandle handle;
        public int selectedFileIdx = 0;
        public int progress = 0;
        public int downloadRateBps = 0;
        public int peers = 0;
        public String status = "Подключение к пирам...";
        public long totalBytes = 0;
    }

    private static SessionManager session;
    private static ServerSocket httpServer;
    private static int httpPort = 0;
    private static final ExecutorService pool = Executors.newCachedThreadPool();
    private static final Map<String, DownloadEntry> entries = new ConcurrentHashMap<String, DownloadEntry>();
    private static Runnable uiListener;

    public static void setListener(Runnable r) { uiListener = r; }
    private static void notifyUi() { if (uiListener != null) uiListener.run(); }

    public static List<DownloadEntry> getAllDownloads() {
        return new ArrayList<DownloadEntry>(entries.values());
    }

    public static DownloadEntry getEntry(String key) {
        return key == null ? null : entries.get(key);
    }

    public static String getStreamUrl(String key, int fileIdx) {
        if (key == null || key.isEmpty() || httpPort <= 0) return "";
        return "http://127.0.0.1:" + httpPort + "/stream/" + key + "/" + fileIdx;
    }

    public static File getStorageDir(Context ctx, boolean keepPermanent) {
        if (keepPermanent) {
            File ext = ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            File d = new File(ext != null ? ext : ctx.getFilesDir(), "c4ebuwatch");
            if (!d.exists()) d.mkdirs();
            return d;
        }
        File d = new File(ctx.getCacheDir(), "torrents_stream");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static synchronized void ensureStarted() {
        if (session == null) {
            session = new SessionManager();
            session.start();
        }
        if (httpServer == null || httpServer.isClosed()) {
            try {
                httpServer = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
                httpPort = httpServer.getLocalPort();
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        while (!httpServer.isClosed()) {
                            try {
                                final Socket s = httpServer.accept();
                                pool.execute(new Runnable() {
                                    @Override public void run() { serveHttp(s); }
                                });
                            } catch (Throwable ignored) { break; }
                        }
                    }
                });
            } catch (Throwable ignored) {}
        }
    }

    public static class PrepareResult {
        public boolean ok = false;
        public String key = "";
        public String error = "";
        public List<TorrentFileEntry> files = new ArrayList<TorrentFileEntry>();
    }

    public static PrepareResult prepareMagnet(Context ctx, String magnet, String title, boolean keepPermanent) {
        return prepareMagnet(ctx, magnet, "", title, keepPermanent);
    }

    /**
     * Fetches torrent metadata fast:
     * 1) Tries direct .torrent URL + public HTTPS torrent caches (itorrents / torrage / btcache) in parallel (~1s, works even with VPN ON!).
     * 2) Falls back to retracker-enriched libtorrent4j P2P fetchMagnet(25s).
     */
    public static PrepareResult prepareMagnet(Context ctx, String magnet, String torrentUrl, String title, boolean keepPermanent) {
        return prepareMagnet(ctx, magnet, torrentUrl, null, title, keepPermanent);
    }

    public static PrepareResult prepareMagnet(Context ctx, String magnet, String torrentUrl, byte[] prefetchedData, String title, boolean keepPermanent) {
        PrepareResult res = new PrepareResult();
        try {
            ensureStarted();
            File saveDir = getStorageDir(ctx, keepPermanent);

            // Step 1: Use prefetched .torrent bytes or fetch over HTTPS
            byte[] data = (prefetchedData != null && prefetchedData.length > 200)
                ? prefetchedData
                : fetchTorrentBytesOverHttps(magnet, torrentUrl);

            // Step 2: Fallback to P2P magnet metadata with injected HTTP+UDP retrackers
            if (data == null || data.length == 0) {
                String enriched = enrichMagnetWithTrackers(magnet);
                data = session.fetchMagnet(enriched, 25, saveDir);
            }

            if (data == null || data.length == 0) {
                boolean vpnOn = VpnHelper.isSystemVpnTransportActive(ctx);
                res.error = vpnOn
                    ? "Не удалось получить метаданные: VPN может блокировать P2P. Отключи VPN или настрой TorrServer в Настройках."
                    : "Не удалось получить метаданные от пиров. Попробуй другую раздачу или настрой TorrServer.";
                return res;
            }

            TorrentInfo ti = TorrentInfo.bdecode(data);
            String key = ti.infoHash().toHex();

            session.download(ti, saveDir);
            TorrentHandle th = session.find(ti.infoHash());
            if (th == null) {
                res.error = "Не удалось запустить торрент-сессию";
                return res;
            }
            th.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD);

            FileStorage fs = ti.files();
            int nFiles = fs.numFiles();
            Priority[] prio = new Priority[nFiles];
            for (int i = 0; i < nFiles; i++) prio[i] = Priority.IGNORE;

            List<TorrentFileEntry> videoFiles = new ArrayList<TorrentFileEntry>();
            for (int i = 0; i < nFiles; i++) {
                String p = fs.filePath(i);
                String low = p.toLowerCase(Locale.US);
                if (low.endsWith(".mkv") || low.endsWith(".mp4") || low.endsWith(".avi")
                        || low.endsWith(".ts") || low.endsWith(".m2ts") || low.endsWith(".mov")) {
                    TorrentFileEntry fe = new TorrentFileEntry();
                    fe.index = i;
                    fe.path = p;
                    int sl = p.lastIndexOf('/');
                    fe.name = sl >= 0 ? p.substring(sl + 1) : p;
                    fe.length = fs.fileSize(i);
                    fe.streamUrl = "http://127.0.0.1:" + httpPort + "/stream/" + key + "/" + i;
                    videoFiles.add(fe);
                }
            }
            Collections.sort(videoFiles, new Comparator<TorrentFileEntry>() {
                @Override public int compare(TorrentFileEntry a, TorrentFileEntry b) { return a.name.compareToIgnoreCase(b.name); }
            });
            th.prioritizeFiles(prio);

            DownloadEntry de = new DownloadEntry();
            de.key = key;
            de.title = title;
            de.magnet = magnet;
            de.savePath = saveDir.getAbsolutePath();
            de.keepAfterPlay = keepPermanent;
            de.handle = th;
            de.totalBytes = ti.totalSize();
            entries.put(key, de);

            res.ok = !videoFiles.isEmpty();
            res.key = key;
            res.files = videoFiles;
            if (!res.ok) res.error = "В этой раздаче нет видеофайлов";
            notifyUi();
        } catch (Throwable t) {
            res.error = "Ошибка P2P: " + t.getMessage();
        }
        return res;
    }

    private static String enrichMagnetWithTrackers(String magnet) {
        if (magnet == null) return "";
        StringBuilder sb = new StringBuilder(magnet);
        for (String tr : RETRACKERS) {
            if (!magnet.contains(tr)) {
                sb.append("&tr=").append(HttpUtil.enc(tr));
            }
        }
        return sb.toString();
    }

    public static byte[] fetchTorrentBytesOverHttps(String magnet, String directTorrentUrl) {
        List<String> urls = new ArrayList<String>();
        if (directTorrentUrl != null && !directTorrentUrl.isEmpty()) {
            urls.add(directTorrentUrl);
        }
        if (magnet != null) {
            Matcher m = BTIH_HEX.matcher(magnet);
            if (m.find()) {
                String hashUpper = m.group(1).toUpperCase(Locale.US);
                urls.add("https://itorrents.org/torrent/" + hashUpper + ".torrent");
                urls.add("https://torrage.info/torrent.php?h=" + hashUpper);
                urls.add("https://btcache.me/torrent/" + hashUpper);
            }
        }
        if (urls.isEmpty()) return null;

        ExecutorService tp = Executors.newFixedThreadPool(Math.min(4, urls.size()));
        try {
            List<Callable<byte[]>> tasks = new ArrayList<Callable<byte[]>>();
            for (final String u : urls) {
                tasks.add(new Callable<byte[]>() {
                    @Override public byte[] call() {
                        return downloadValidTorrent(u);
                    }
                });
            }
            List<Future<byte[]>> futs = tp.invokeAll(tasks, 6, TimeUnit.SECONDS);
            for (Future<byte[]> f : futs) {
                if (f.isDone() && !f.isCancelled()) {
                    try {
                        byte[] b = f.get();
                        if (b != null && b.length > 200) return b;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        } finally {
            tp.shutdownNow();
        }
        return null;
    }

    private static byte[] downloadValidTorrent(String urlStr) {
        try {
            String cur = urlStr;
            for (int hop = 0; hop < 4; hop++) {
                HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
                c.setRequestMethod("GET");
                c.setConnectTimeout(4500);
                c.setReadTimeout(4500);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", Config.USER_AGENT);
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null || loc.isEmpty()) return null;
                    cur = new URL(new URL(cur), loc.trim()).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    c.disconnect();
                    return null;
                }
                InputStream is = c.getInputStream();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                    total += n;
                    if (total > 8 * 1024 * 1024) break;
                }
                is.close();
                c.disconnect();
                byte[] bytes = bos.toByteArray();
                // Valid bencoded .torrent always starts with 'd' and decodes cleanly
                if (bytes.length > 200 && bytes[0] == 'd') {
                    TorrentInfo test = TorrentInfo.bdecode(bytes);
                    if (test != null && test.files().numFiles() > 0) return bytes;
                }
                return null;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void activateFile(String key, int fileIdx) {
        DownloadEntry de = entries.get(key);
        if (de == null || de.handle == null || !de.handle.isValid()) return;
        TorrentInfo ti = de.handle.torrentFile();
        if (ti == null) return;
        int n = ti.files().numFiles();
        Priority[] prio = new Priority[n];
        for (int i = 0; i < n; i++) prio[i] = (i == fileIdx) ? Priority.TOP_PRIORITY : Priority.IGNORE;
        de.handle.prioritizeFiles(prio);
        de.selectedFileIdx = fileIdx;
        de.handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD);
        de.handle.resume();
        de.paused = false;
        notifyUi();
    }

    public static void togglePause(String key) {
        DownloadEntry de = entries.get(key);
        if (de == null || de.handle == null || !de.handle.isValid()) return;
        if (de.paused) { de.handle.resume(); de.paused = false; }
        else { de.handle.pause(); de.paused = true; }
        notifyUi();
    }

    public static void removeDownload(String key, boolean deleteFiles) {
        DownloadEntry de = entries.remove(key);
        if (de != null && de.handle != null && de.handle.isValid() && session != null) {
            try {
                if (deleteFiles) session.remove(de.handle, org.libtorrent4j.swig.session_handle.delete_files);
                else session.remove(de.handle);
            } catch (Throwable ignored) {}
        }
        notifyUi();
    }

    public static void refreshStats(String key) {
        DownloadEntry de = entries.get(key);
        if (de == null || de.handle == null || !de.handle.isValid()) return;
        TorrentStatus st = de.handle.status();
        de.progress = (int) (st.progress() * 100f);
        de.downloadRateBps = st.downloadRate();
        de.peers = st.numPeers();
        String rate = JacRedClient.formatBytes(de.downloadRateBps) + "/с";
        de.status = de.paused
            ? ("Пауза · " + de.progress + "%")
            : (de.progress >= 100 ? "Готово · можно смотреть офлайн" : (de.progress + "% · " + rate + " · пиров: " + de.peers));
    }

    public static String getStatsText(String key) {
        DownloadEntry de = entries.get(key);
        if (de == null) return "";
        refreshStats(key);
        return de.status;
    }

    /** Local HTTP 127.0.0.1 server with Range support feeding ExoPlayer live bytes while downloading! */
    private static void serveHttp(Socket client) {
        RandomAccessFile raf = null;
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(client.getInputStream()));
            String reqLine = br.readLine();
            if (reqLine == null) { client.close(); return; }
            String rangeHdr = null;
            String line;
            while ((line = br.readLine()) != null && !line.isEmpty()) {
                if (line.toLowerCase(Locale.US).startsWith("range:")) {
                    rangeHdr = line.substring(6).trim();
                }
            }
            String[] parts = reqLine.split(" ");
            if (parts.length < 2) { client.close(); return; }
            String[] segs = parts[1].split("/");
            if (segs.length < 4 || !"stream".equals(segs[1])) { client.close(); return; }
            String key = segs[2];
            int fileIdx = Integer.parseInt(segs[3]);

            DownloadEntry de = entries.get(key);
            if (de == null || de.handle == null || !de.handle.isValid()) { client.close(); return; }
            TorrentInfo ti = de.handle.torrentFile();
            if (ti == null) { client.close(); return; }

            String relPath = ti.files().filePath(fileIdx);
            long fileLen = ti.files().fileSize(fileIdx);
            File file = new File(de.savePath, relPath);

            long start = 0;
            long end = fileLen - 1;
            boolean partial = false;
            if (rangeHdr != null && rangeHdr.startsWith("bytes=")) {
                partial = true;
                String[] rp = rangeHdr.substring(6).split("-");
                if (rp.length > 0 && !rp[0].isEmpty()) start = Long.parseLong(rp[0]);
                if (rp.length > 1 && !rp[1].isEmpty()) end = Long.parseLong(rp[1]);
                if (end >= fileLen) end = fileLen - 1;
            }
            long contentLen = Math.max(0, end - start + 1);

            OutputStream os = client.getOutputStream();
            StringBuilder hdr = new StringBuilder();
            hdr.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            hdr.append("Content-Type: video/mp4\r\n");
            hdr.append("Accept-Ranges: bytes\r\n");
            if (partial) hdr.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(fileLen).append("\r\n");
            hdr.append("Content-Length: ").append(contentLen).append("\r\n");
            hdr.append("Connection: close\r\n\r\n");
            os.write(hdr.toString().getBytes("US-ASCII"));
            os.flush();

            long fileOffset = ti.files().fileOffset(fileIdx);
            int pieceLen = ti.pieceLength();

            int waitCount = 0;
            while (!file.exists() && waitCount < 200) { Thread.sleep(150); waitCount++; }
            if (!file.exists()) { client.close(); return; }

            raf = new RandomAccessFile(file, "r");
            byte[] buf = new byte[65536];
            long pos = start;
            while (pos <= end && !client.isClosed()) {
                int pieceIdx = (int) ((fileOffset + pos) / pieceLen);
                int pieceWait = 0;
                while (de.handle.isValid() && !de.handle.havePiece(pieceIdx) && pieceWait < 300) {
                    try { de.handle.piecePriority(pieceIdx, Priority.TOP_PRIORITY); } catch (Throwable ignored) {}
                    if (pieceIdx + 1 < ti.numPieces()) {
                        try { de.handle.piecePriority(pieceIdx + 1, Priority.TOP_PRIORITY); } catch (Throwable ignored) {}
                    }
                    Thread.sleep(150);
                    pieceWait++;
                }
                if (!de.handle.isValid()) break;
                raf.seek(pos);
                int toRead = (int) Math.min(buf.length, end - pos + 1);
                int read = raf.read(buf, 0, toRead);
                if (read <= 0) { Thread.sleep(120); continue; }
                os.write(buf, 0, read);
                pos += read;
            }
            os.flush();
        } catch (Throwable ignored) {
        } finally {
            try { if (raf != null) raf.close(); } catch (Throwable ignored) {}
            try { client.close(); } catch (Throwable ignored) {}
        }
    }
}
