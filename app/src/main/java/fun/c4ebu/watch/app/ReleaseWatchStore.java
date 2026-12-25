package fun.c4ebu.watch.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Watchlist for awaited torrent releases ("Жду релиз").
 * Checks active trackers/Kodik on app resume and fires a local Android notification
 * when a watched title becomes available.
 */
public final class ReleaseWatchStore {

    private static final String PREF = "c4ebuwatch_waitlist";
    private static final String KEY = "items";
    private static final String CHANNEL_ID = "c4ebuwatch_releases";

    public static class WaitItem {
        public String id = "";
        public String title = "";
        public String origTitle = "";
        public int year = 0;
        public String kpId = "";
        public boolean notified = false;
    }

    public static List<WaitItem> getAll(Context ctx) {
        List<WaitItem> out = new ArrayList<WaitItem>();
        if (ctx == null) return out;
        try {
            String raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                WaitItem w = new WaitItem();
                w.id = o.optString("id", "");
                w.title = o.optString("title", "");
                w.origTitle = o.optString("origTitle", "");
                w.year = o.optInt("year", 0);
                w.kpId = o.optString("kpId", "");
                w.notified = o.optBoolean("notified", false);
                if (!w.id.isEmpty()) out.add(w);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean isWatching(Context ctx, String id) {
        for (WaitItem w : getAll(ctx)) {
            if (w.id.equals(id)) return true;
        }
        return false;
    }

    public static void remove(Context ctx, String id) {
        if (ctx == null || id == null || id.isEmpty()) return;
        List<WaitItem> list = getAll(ctx);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        persist(ctx, list);
    }

    public static boolean toggle(Context ctx, TitleItem item) {
        if (ctx == null || item == null) return false;
        String id = item.getUniqueKey();
        List<WaitItem> list = getAll(ctx);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                persist(ctx, list);
                return false;
            }
        }
        WaitItem w = new WaitItem();
        w.id = id;
        w.title = item.title;
        w.origTitle = item.origTitle;
        w.year = item.year;
        w.kpId = item.kpId;
        w.notified = false;
        list.add(w);
        persist(ctx, list);
        return true;
    }

    /** Checks awaited releases and sends a notification if torrents/seeds appear. Call on a background thread. */
    public static void checkPendingReleases(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        long lastCheck = sp.getLong("last_check_ts", 0L);
        if (System.currentTimeMillis() - lastCheck < 30L * 60L * 1000L) return;
        sp.edit().putLong("last_check_ts", System.currentTimeMillis()).apply();

        List<WaitItem> list = getAll(ctx);
        boolean changed = false;
        boolean vpnOn = !VpnHelper.checkIpRegion(ctx, false).isRussian;
        for (WaitItem w : list) {
            if (w.notified) continue;
            List<JacRedClient.TorrentItem> found = vpnOn
                ? DirectTrackerClient.searchAll(w.title, w.origTitle, w.year, Config.isAllow4kHevc(ctx))
                : JacRedClient.search(w.title, w.origTitle, w.year, false, Config.isAllow4kHevc(ctx));
            if (found != null && !found.isEmpty() && found.get(0).seeds >= 3) {
                w.notified = true;
                changed = true;
                sendNotification(ctx, w, found.get(0).seeds);
            }
        }
        if (changed) persist(ctx, list);
    }

    private static void sendNotification(Context ctx, WaitItem w, int seeds) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Новые торрент-релизы", NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
            }
            Intent intent = new Intent(ctx, MainActivity.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(ctx, w.id.hashCode(), intent, flags);

            Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx);
            b.setSmallIcon(R.drawable.ic_bell)
                .setContentTitle("Появился релиз: " + w.title)
                .setContentText("Найдена раздача (сидов: " + seeds + "). Открой c4ebuwatch!")
                .setAutoCancel(true)
                .setContentIntent(pi);

            nm.notify(w.id.hashCode(), b.build());
        } catch (Throwable ignored) {}
    }

    private static void persist(Context ctx, List<WaitItem> list) {
        try {
            JSONArray arr = new JSONArray();
            for (WaitItem w : list) {
                JSONObject o = new JSONObject();
                o.put("id", w.id);
                o.put("title", w.title);
                o.put("origTitle", w.origTitle);
                o.put("year", w.year);
                o.put("kpId", w.kpId);
                o.put("notified", w.notified);
                arr.put(o);
            }
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }
}
