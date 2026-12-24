package fun.c4ebu.watch.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WatchHistoryStore {

    private static final String PREF = "c4ebuwatch_hist";
    private static final String KEY = "items_v1";

    public static class Entry implements Serializable {
        public String id = "";
        public String title = "";
        public String poster = "";
        public String type = "movie";
        public String magnet = "";
        public int fileIdx = 0;
        public String episodeTitle = "";
        public String voice = "";
        public int audioTrackIndex = -1;
        public long currentTime = 0;
        public long duration = 0;
        public long updatedAt = 0;
        public String kpId = "";
        public String imdbId = "";
        public String tmdbId = "";
        public int year = 0;
        public String sourceType = "torrent";
        public String kodikLink = "";

        public int getPercent() {
            if (duration <= 0) return 0;
            return (int) Math.min(100, Math.max(0, (currentTime * 100L) / duration));
        }

        public String getRemaining() {
            if (duration <= 0) return fmtSec(currentTime);
            long rem = Math.max(0, duration - currentTime) / 60L;
            if (rem >= 60) return "ост. " + (rem / 60) + "ч " + (rem % 60) + "м";
            return "ост. " + Math.max(1, rem) + " мин";
        }
    }

    public static String fmtSec(long s) {
        long sec = Math.max(0, s);
        long h = sec / 3600, m = (sec % 3600) / 60, r = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, r);
        return String.format(Locale.US, "%02d:%02d", m, r);
    }

    public static synchronized List<Entry> getAll(Context ctx) {
        List<Entry> out = new ArrayList<Entry>();
        try {
            JSONArray arr = new JSONArray(ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.id = o.optString("id", "");
                e.title = o.optString("title", "");
                e.poster = o.optString("poster", "");
                e.type = o.optString("type", "movie");
                e.magnet = o.optString("magnet", "");
                e.fileIdx = o.optInt("fileIdx", 0);
                e.episodeTitle = o.optString("episodeTitle", "");
                e.voice = o.optString("voice", "");
                e.audioTrackIndex = o.optInt("audioTrackIndex", -1);
                e.currentTime = o.optLong("currentTime", 0);
                e.duration = o.optLong("duration", 0);
                e.updatedAt = o.optLong("updatedAt", 0);
                e.kpId = o.optString("kpId", "");
                e.imdbId = o.optString("imdbId", "");
                e.tmdbId = o.optString("tmdbId", "");
                e.year = o.optInt("year", 0);
                e.sourceType = o.optString("sourceType", "torrent");
                e.kodikLink = o.optString("kodikLink", "");
                if (!e.id.isEmpty()) out.add(e);
            }
        } catch (Throwable ignored) {}
        Collections.sort(out, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) { return Long.compare(b.updatedAt, a.updatedAt); }
        });
        return out;
    }

    public static synchronized Entry find(Context ctx, String id) {
        for (Entry e : getAll(ctx)) if (e.id.equals(id)) return e;
        return null;
    }

    public static synchronized void save(Context ctx, Entry item) {
        if (item == null || item.id.isEmpty()) return;
        List<Entry> list = getAll(ctx);
        for (int i = list.size() - 1; i >= 0; i--) if (item.id.equals(list.get(i).id)) list.remove(i);
        if (item.duration > 60 && (item.currentTime * 100L / item.duration) >= 95) {
            persist(ctx, list);
            return;
        }
        if (item.currentTime >= 5) {
            item.updatedAt = System.currentTimeMillis();
            list.add(0, item);
        }
        if (list.size() > 30) list = new ArrayList<Entry>(list.subList(0, 30));
        persist(ctx, list);
    }

    public static synchronized void remove(Context ctx, String id) {
        List<Entry> list = getAll(ctx);
        for (int i = list.size() - 1; i >= 0; i--) if (id.equals(list.get(i).id)) list.remove(i);
        persist(ctx, list);
    }

    private static void persist(Context ctx, List<Entry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("id", e.id); o.put("title", e.title); o.put("poster", e.poster);
                o.put("type", e.type); o.put("magnet", e.magnet); o.put("fileIdx", e.fileIdx);
                o.put("episodeTitle", e.episodeTitle); o.put("voice", e.voice);
                o.put("audioTrackIndex", e.audioTrackIndex);
                o.put("currentTime", e.currentTime); o.put("duration", e.duration);
                o.put("updatedAt", e.updatedAt); o.put("kpId", e.kpId);
                o.put("imdbId", e.imdbId); o.put("tmdbId", e.tmdbId); o.put("year", e.year);
                o.put("sourceType", e.sourceType); o.put("kodikLink", e.kodikLink);
                arr.put(o);
            }
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }
}
