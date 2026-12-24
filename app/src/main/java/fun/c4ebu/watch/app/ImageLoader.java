package fun.c4ebu.watch.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ImageLoader {
    private static final int MAX_KB = (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L);
    private static final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(Math.max(4096, MAX_KB)) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount() / 1024; }
    };
    private static final ExecutorService pool = Executors.newFixedThreadPool(4);
    private static final Handler ui = new Handler(Looper.getMainLooper());

    public static void load(final ImageView iv, final View fallback, final String url, final int maxW) {
        if (iv == null) return;
        iv.setTag(url);
        if (url == null || url.isEmpty()) {
            iv.setImageDrawable(null);
            if (fallback != null) fallback.setVisibility(View.VISIBLE);
            return;
        }
        Bitmap cached = mem.get(url);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            iv.setAlpha(1f);
            if (fallback != null) fallback.setVisibility(View.GONE);
            return;
        }
        iv.setImageDrawable(null);
        if (fallback != null) fallback.setVisibility(View.VISIBLE);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = fetch(url, maxW);
                if (bmp != null) mem.put(url, bmp);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!url.equals(iv.getTag())) return;
                        if (bmp != null) {
                            iv.setAlpha(0f);
                            iv.setImageBitmap(bmp);
                            iv.animate().alpha(1f).setDuration(240).start();
                            if (fallback != null) fallback.setVisibility(View.GONE);
                        }
                    }
                });
            }
        });
    }

    private static Bitmap fetch(String url, int maxW) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", Config.USER_AGENT);
            InputStream is = c.getInputStream();
            BitmapFactory.Options opts = new BitmapFactory.Options();
            Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
            is.close();
            if (raw != null && maxW > 0 && raw.getWidth() > maxW) {
                int h = Math.round(raw.getHeight() * (maxW / (float) raw.getWidth()));
                Bitmap scaled = Bitmap.createScaledBitmap(raw, maxW, h, true);
                if (scaled != raw) raw.recycle();
                return scaled;
            }
            return raw;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
