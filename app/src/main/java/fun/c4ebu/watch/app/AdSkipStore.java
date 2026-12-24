package fun.c4ebu.watch.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Ad & intro skipper store for torrents and Kodik streams:
 * 1. Detects likely baked-in ad / CAMRip releases from torrent titles.
 * 2. Stores user-marked ad skip intervals keyed by torrent infoHash/title + fileIdx.
 * 3. Parses skip intervals from text subtitles (.srt/.ass) when keywords/URLs appear.
 */
public final class AdSkipStore {

    private static final String PREF = "c4ebuwatch_ad_skips";

    private static final Pattern AD_TITLE_PATTERN = Pattern.compile(
        "(1xbet|1x\\s*bet|melbet|azino|mostbet|betwinner|linebet|vavada|pin\\s*-?up|joycasino|"
            + "реклам[аыуеой]|вставк[аиу]|букмекер|казино|"
            + "\\b(camrip|hdcam|ts|hdts|telesync|tc|telecine|screener|dvdscr|line)\\b)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern AD_SUB_PATTERN = Pattern.compile(
        "(1xbet|melbet|azino|mostbet|betwinner|linebet|vavada|pin-?up|fonbet|winline|pari\\.?ru|"
            + "букмекер|ставк[аи]|промокод|фрибет|казино|бонус\\s+на\\s+перв|переходи\\s+по\\s+ссылк|"
            + "https?://\\S+|www\\.\\S+|t\\.me/\\S+)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SRT_TIME_PATTERN = Pattern.compile(
        "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})");

    public static class SkipSegment implements Serializable {
        public long startSec;
        public long endSec;
        public String kind = "ad"; // ad | opening | ending
        public String source = "user"; // user | kodik | subtitle

        public SkipSegment(long startSec, long endSec, String kind, String source) {
            this.startSec = Math.max(0, startSec);
            this.endSec = Math.max(this.startSec + 1, endSec);
            this.kind = kind == null ? "ad" : kind;
            this.source = source == null ? "user" : source;
        }

        public String getButtonLabel() {
            if ("opening".equals(kind)) return "ПРОПУСТИТЬ ОПЕНИНГ »";
            if ("ending".equals(kind)) return "ПРОПУСТИТЬ ЭНДИНГ »";
            return "ПРОПУСТИТЬ РЕКЛАМУ »";
        }
    }

    /** Returns a short warning label if a torrent title likely contains baked-in ads or CAM quality, else "". */
    public static String detectAdInTitle(String title) {
        if (title == null || title.isEmpty()) return "";
        Matcher m = AD_TITLE_PATTERN.matcher(title);
        if (!m.find()) return "";
        String tok = m.group(1).toLowerCase(Locale.ROOT);
        if (tok.contains("cam") || tok.equals("ts") || tok.contains("hdts") || tok.contains("tele")
                || tok.equals("tc") || tok.contains("scr") || tok.equals("line")) {
            return "Экранка / возможна реклама";
        }
        return "Возможна реклама";
    }

    public static String buildKey(String mediaKey, int fileIdx) {
        String base = mediaKey == null ? "" : mediaKey.trim().toLowerCase(Locale.US);
        if (base.isEmpty()) return "";
        return "sk_" + base + "_" + Math.max(0, fileIdx);
    }

    public static List<SkipSegment> getSegments(Context ctx, String storageKey) {
        List<SkipSegment> out = new ArrayList<SkipSegment>();
        if (ctx == null || storageKey == null || storageKey.isEmpty()) return out;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            String raw = sp.getString(storageKey, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                long s = o.optLong("start", -1);
                long e = o.optLong("end", -1);
                if (s >= 0 && e > s) {
                    out.add(new SkipSegment(s, e, o.optString("kind", "ad"), o.optString("source", "user")));
                }
            }
        } catch (Throwable ignored) {}
        sortSegments(out);
        return out;
    }

    public static void addSegment(Context ctx, String storageKey, SkipSegment seg) {
        if (ctx == null || storageKey == null || storageKey.isEmpty() || seg == null) return;
        if (seg.endSec <= seg.startSec + 2) return;
        List<SkipSegment> list = getSegments(ctx, storageKey);
        for (SkipSegment existing : list) {
            if (Math.abs(existing.startSec - seg.startSec) < 5 && Math.abs(existing.endSec - seg.endSec) < 5) {
                return;
            }
        }
        list.add(seg);
        sortSegments(list);
        persist(ctx, storageKey, list);
    }

    public static void saveSegments(Context ctx, String storageKey, List<SkipSegment> list) {
        if (ctx == null || storageKey == null || storageKey.isEmpty() || list == null) return;
        sortSegments(list);
        persist(ctx, storageKey, list);
    }

    public static boolean isAutoSkipEnabled(Context ctx) {
        if (ctx == null) return true;
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("auto_skip", false);
    }

    public static void setAutoSkipEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("auto_skip", enabled).apply();
    }

    /** Scans plain SRT subtitle content for betting/spam lines and merges nearby hits into ad skip intervals. */
    public static List<SkipSegment> scanSrtForAds(String srtText) {
        List<SkipSegment> hits = new ArrayList<SkipSegment>();
        if (srtText == null || srtText.isEmpty()) return hits;
        String[] blocks = srtText.split("\\r?\\n\\r?\\n");
        for (String block : blocks) {
            Matcher tm = SRT_TIME_PATTERN.matcher(block);
            if (!tm.find()) continue;
            if (!AD_SUB_PATTERN.matcher(block).find()) continue;
            long start = toSec(tm.group(1), tm.group(2), tm.group(3));
            long end = toSec(tm.group(5), tm.group(6), tm.group(7));
            if (end <= start) end = start + 10;
            if (!hits.isEmpty() && start <= hits.get(hits.size() - 1).endSec + 6) {
                hits.get(hits.size() - 1).endSec = Math.max(hits.get(hits.size() - 1).endSec, end);
            } else {
                hits.add(new SkipSegment(start, end, "ad", "subtitle"));
            }
        }
        return hits;
    }

    private static long toSec(String h, String m, String s) {
        try {
            return Long.parseLong(h) * 3600L + Long.parseLong(m) * 60L + Long.parseLong(s);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static void sortSegments(List<SkipSegment> list) {
        Collections.sort(list, new Comparator<SkipSegment>() {
            @Override public int compare(SkipSegment a, SkipSegment b) {
                return Long.compare(a.startSec, b.startSec);
            }
        });
    }

    private static void persist(Context ctx, String storageKey, List<SkipSegment> list) {
        try {
            JSONArray arr = new JSONArray();
            for (SkipSegment s : list) {
                JSONObject o = new JSONObject();
                o.put("start", s.startSec);
                o.put("end", s.endSec);
                o.put("kind", s.kind);
                o.put("source", s.source);
                arr.put(o);
            }
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(storageKey, arr.toString())
                .apply();
        } catch (Throwable ignored) {}
    }
}
