package fun.c4ebu.watch.app;

import android.content.Context;
import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.libtorrent4j.FileStorage;
import org.libtorrent4j.Priority;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.TorrentStatus;

public final class LocalTorrentEngine {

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

    /** Fetches torrent metadata DIRECTLY on phone/tablet via libtorrent4j P2P (ZERO VPS server usage!) */
    public static PrepareResult prepareMagnet(Context ctx, String magnet, String title, boolean keepPermanent) {
        PrepareResult res = new PrepareResult();
        try {
            ensureStarted();
            File saveDir = getStorageDir(ctx, keepPermanent);
            byte[] data = session.fetchMagnet(magnet, 28, saveDir);
            if (data == null || data.length == 0) {
                res.error = "Не удалось получить метаданные от пиров (таймаут 28с). Попробуй другую раздачу.";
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
            ? ("Пауза • " + de.progress + "%")
            : (de.progress >= 100 ? "Готово • можно смотреть офлайн" : (de.progress + "% • " + rate + " • пиров: " + de.peers));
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
            String path = parts.length > 1 ? parts[1] : "";
            // /stream/{hash}/{fileIdx}
            String[] segs = path.split("/");
            if (segs.length < 4) { client.close(); return; }
            String key = segs[2];
            int fileIdx = Integer.parseInt(segs[3]);

            DownloadEntry de = entries.get(key);
            if (de == null || de.handle == null || !de.handle.isValid()) { client.close(); return; }
            TorrentInfo ti = de.handle.torrentFile();
            if (ti == null) { client.close(); return; }

            FileStorage fs = ti.files();
            long fileLen = fs.fileSize(fileIdx);
            long fileOffset = fs.fileOffset(fileIdx);
            int pieceLen = ti.pieceLength();
            File localFile = new File(de.savePath, fs.filePath(fileIdx));

            long start = 0;
            long end = fileLen - 1;
            boolean partial = false;
            if (rangeHdr != null && rangeHdr.startsWith("bytes=")) {
                partial = true;
                String rv = rangeHdr.substring(6);
                int dash = rv.indexOf('-');
                String s1 = dash >= 0 ? rv.substring(0, dash).trim() : rv.trim();
                String s2 = dash >= 0 ? rv.substring(dash + 1).trim() : "";
                if (!s1.isEmpty()) start = Long.parseLong(s1);
                if (!s2.isEmpty()) end = Math.min(fileLen - 1, Long.parseLong(s2));
            }
            if (start >= fileLen) start = 0;
            long contentLen = end - start + 1;

            String fn = fs.filePath(fileIdx).toLowerCase(Locale.US);
            String mime = fn.endsWith(".mp4") ? "video/mp4" : (fn.endsWith(".avi") ? "video/x-msvideo" : "video/x-matroska");

            OutputStream os = client.getOutputStream();
            StringBuilder hdr = new StringBuilder();
            hdr.append("HTTP/1.1 ").append(partial ? "206 Partial Content\r\n" : "200 OK\r\n");
            hdr.append("Content-Type: ").append(mime).append("\r\n");
            hdr.append("Accept-Ranges: bytes\r\n");
            if (partial) hdr.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(fileLen).append("\r\n");
            hdr.append("Content-Length: ").append(contentLen).append("\r\n");
            hdr.append("Connection: close\r\n\r\n");
            os.write(hdr.toString().getBytes("US-ASCII"));

            // Wait for file to be created on disk
            for (int w = 0; w < 60 && !localFile.exists(); w++) Thread.sleep(250);
            if (!localFile.exists()) { client.close(); return; }

            raf = new RandomAccessFile(localFile, "r");
            raf.seek(start);
            byte[] buf = new byte[32768];
            long pos = start;

            while (pos <= end && de.handle.isValid()) {
                int piece = (int) ((fileOffset + pos) / pieceLen);
                // Prioritize the exact piece ExoPlayer is asking for!
                if (!de.handle.havePiece(piece)) {
                    de.handle.setPieceDeadline(piece, 0);
                    if (piece + 1 < ti.numPieces()) de.handle.setPieceDeadline(piece + 1, 500);
                    int tries = 0;
                    while (!de.handle.havePiece(piece) && tries < 80 && de.handle.isValid()) {
                        Thread.sleep(250);
                        tries++;
                    }
                    if (!de.handle.havePiece(piece)) break;
                }
                int toRead = (int) Math.min(buf.length, end - pos + 1);
                int n = raf.read(buf, 0, toRead);
                if (n <= 0) { Thread.sleep(150); continue; }
                os.write(buf, 0, n);
                pos += n;
            }
            os.flush();
        } catch (Throwable ignored) {
        } finally {
            try { if (raf != null) raf.close(); } catch (Throwable ignored) {}
            try { client.close(); } catch (Throwable ignored) {}
        }
    }
}
