package fun.c4ebu.watch.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * One-time first-launch check for bundled fonts, theme palette index, and critical resources.
 * Ensures clean fallbacks if any asset failed to bundle during APK build.
 */
public final class ResourceIntegrityChecker {

    private static final String PREFS = "c4ebuwatch_res_check";
    private static final String[] REQUIRED_FONTS = new String[] {
        "fonts/Unbounded-ExtraBold.ttf",
        "fonts/Unbounded-Bold.ttf",
        "fonts/Inter-Regular.ttf",
        "fonts/Inter-Bold.ttf",
        "fonts/JetBrainsMono-Medium.ttf"
    };

    public static class CheckReport {
        public boolean ran = false;
        public boolean ok = true;
        public final List<String> repaired = new ArrayList<String>();
    }

    public static CheckReport runOnceIfNeeded(Context ctx) {
        CheckReport report = new CheckReport();
        if (ctx == null) return report;

        int versionCode = 1;
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            versionCode = pi.versionCode;
        } catch (Throwable ignored) {}

        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int checkedVer = sp.getInt("checked_version", -1);
        if (checkedVer == versionCode) {
            return report;
        }

        report.ran = true;

        // 1. Validate theme index and reset if corrupted/out of bounds
        try {
            int idx = ThemeManager.getIndex(ctx);
            if (idx < 0 || idx >= ThemeManager.THEMES.length || ThemeManager.current(ctx) == null) {
                ThemeManager.setIndex(ctx, 0);
                report.repaired.add("Тема сброшена к Indigo Black");
                report.ok = false;
            }
        } catch (Throwable t) {
            ThemeManager.setIndex(ctx, 0);
            report.repaired.add("Тема восстановлена");
            report.ok = false;
        }

        // 2. Verify all bundled static TTF fonts exist and load
        int missingFonts = 0;
        for (String path : REQUIRED_FONTS) {
            if (!verifyFontAsset(ctx, path)) {
                missingFonts++;
            }
        }
        if (missingFonts > 0) {
            report.ok = false;
            report.repaired.add("Шрифты (" + missingFonts + "): подключён системный фолбэк");
        }

        // Re-initialize FontHelper with guaranteed safe fallbacks
        FontHelper.init(ctx);

        // 3. Verify launcher icon drawable resolves
        try {
            if (ctx.getResources().getDrawable(R.drawable.ic_launcher) == null) {
                report.ok = false;
                report.repaired.add("Иконка недоступна");
            }
        } catch (Throwable ignored) {
            report.ok = false;
            report.repaired.add("Ошибка проверки drawable");
        }

        sp.edit()
            .putInt("checked_version", versionCode)
            .putBoolean("last_ok", report.ok)
            .putLong("checked_at", System.currentTimeMillis())
            .apply();

        return report;
    }

    private static boolean verifyFontAsset(Context ctx, String assetPath) {
        InputStream is = null;
        try {
            is = ctx.getAssets().open(assetPath);
            if (is.read() == -1) return false;
            Typeface tf = Typeface.createFromAsset(ctx.getAssets(), assetPath);
            return tf != null;
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { if (is != null) is.close(); } catch (Throwable ignored) {}
        }
    }
}
