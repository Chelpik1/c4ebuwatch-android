package fun.c4ebu.watch.app;

import android.content.Context;

public final class Config {
    public static final String JACRED_URL = "https://jacred.stream";
    public static final String JACRED_API_KEY = "jr_live_zQc91lz0MHrSibVmz7uFqvWwMSNsf5Vz";
    public static final String[] KODIK_TOKENS = new String[] {
        "56a768d08f43091901c44b54fe970049",
        "41dd95f84c21719b09d6c71182237a25",
        "77b567ec164db6ca9162d2f3dc4948c3"
    };
    public static final String KP_API_KEY = "633d30bd-b99a-43aa-b2e2-8ecf0a114b27";
    public static final String TMDB_API_KEY = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiIzNWE2M2MwNGVjMGYxZjYzOTM2MWExY2E2ZDQ3NmNjYiIsIm5iZiI6MTc5Nzk3NDQ4MC40NjIwMDAxLCJzY29wZXMiOlsiYXBpX3JlYWQiXSwidmVyc2lvbiI6MX0.vOQioTsVvmvCMZuo6t8lFgmXXVgZAUz10tR1Tyhez7A";
    public static final String TMDB_LANG = "ru-RU";
    public static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private static final String PREFS = "c4ebuwatch_app_cfg";

    public static boolean isAllow4kHevc(Context ctx) {
        if (ctx == null) return true;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("allow_4k", true);
    }

    public static void setAllow4kHevc(Context ctx, boolean val) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("allow_4k", val).apply();
    }

    public static String getTorrServerUrl(Context ctx) {
        if (ctx == null) return "";
        String u = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("torrserver_url", "");
        if (u == null) return "";
        u = u.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static void setTorrServerUrl(Context ctx, String url) {
        if (ctx == null) return;
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("torrserver_url", u).apply();
    }

    public static String getTorrServerAuth(Context ctx) {
        if (ctx == null) return "";
        String a = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("torrserver_auth", "");
        return a == null ? "" : a.trim();
    }

    public static void setTorrServerAuth(Context ctx, String auth) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("torrserver_auth", auth == null ? "" : auth.trim()).apply();
    }
}
