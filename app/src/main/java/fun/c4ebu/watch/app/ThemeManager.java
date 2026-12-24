package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

public final class ThemeManager {

    public static class Palette {
        public final String name;
        public final boolean isLight;
        public final int bg, headerBg, surface, surfaceFocus, cardBg, border;
        public final int text, textSecondary, muted, accent, accentText;
        public final int primaryBtnBg, primaryBtnText;
        public final int heroStart, heroMid, heroEnd;
        public final int badgeBg, badgeText, okColor, errColor;

        public Palette(String name, boolean isLight,
                       int bg, int headerBg, int surface, int surfaceFocus, int cardBg, int border,
                       int text, int textSecondary, int muted, int accent, int accentText,
                       int primaryBtnBg, int primaryBtnText,
                       int heroStart, int heroMid, int heroEnd,
                       int badgeBg, int badgeText, int okColor, int errColor) {
            this.name = name; this.isLight = isLight;
            this.bg = bg; this.headerBg = headerBg; this.surface = surface; this.surfaceFocus = surfaceFocus;
            this.cardBg = cardBg; this.border = border;
            this.text = text; this.textSecondary = textSecondary; this.muted = muted;
            this.accent = accent; this.accentText = accentText;
            this.primaryBtnBg = primaryBtnBg; this.primaryBtnText = primaryBtnText;
            this.heroStart = heroStart; this.heroMid = heroMid; this.heroEnd = heroEnd;
            this.badgeBg = badgeBg; this.badgeText = badgeText;
            this.okColor = okColor; this.errColor = errColor;
        }
    }

    public static final Palette[] THEMES = new Palette[] {
        new Palette("Indigo Black", false,
            0xFF09090B, 0xFF0B0B10, 0xFF13131A, 0xFF1D1D29, 0xFF111118, 0xFF272736,
            0xFFF4F4F5, 0xFFD4D4D8, 0xFF8B8B9E, 0xFF818CF8, 0xFF0B0B12,
            0xFFF4F4F5, 0xFF09090B,
            0xF009090B, 0xCC09090B, 0x3309090B,
            0xCC111118, 0xFFF4F4F5, 0xFF34D399, 0xFFF87171),
        new Palette("Obsidian Mono", false,
            0xFF000000, 0xFF0A0A0A, 0xFF141414, 0xFF222222, 0xFF111111, 0xFF2E2E2E,
            0xFFFFFFFF, 0xFFD4D4D4, 0xFF8A8A8A, 0xFFFFFFFF, 0xFF000000,
            0xFFFFFFFF, 0xFF000000,
            0xEE000000, 0xC8000000, 0x33000000,
            0xCC141414, 0xFFFFFFFF, 0xFF4ADE80, 0xFFFB7185),
        new Palette("Emerald Carbon", false,
            0xFF070C0B, 0xFF09110F, 0xFF101B18, 0xFF182A25, 0xFF0D1714, 0xFF203831,
            0xFFECFDF5, 0xFFC5E8DA, 0xFF7CA495, 0xFF34D399, 0xFF062017,
            0xFF34D399, 0xFF062017,
            0xF0070C0B, 0xCC070C0B, 0x33070C0B,
            0xCC0D1714, 0xFFECFDF5, 0xFF34D399, 0xFFF87171),
        new Palette("Alabaster Clean", true,
            0xFFF4F5F8, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFECEFF6, 0xFFFFFFFF, 0xFFD8DCE6,
            0xFF0F172A, 0xFF334155, 0xFF64748B, 0xFF4F46E5, 0xFFFFFFFF,
            0xFF0F172A, 0xFFFFFFFF,
            0xF5FFFFFF, 0xDCFFFFFF, 0x44FFFFFF,
            0xEEFFFFFF, 0xFF0F172A, 0xFF059669, 0xFFDC2626),
        new Palette("Paper Warm", true,
            0xFFF5F1EA, 0xFFFBF9F5, 0xFFFFFFFF, 0xFFEDE6DA, 0xFFFBF9F5, 0xFFD8CFC0,
            0xFF1F1B16, 0xFF4A4238, 0xFF7A7063, 0xFFB45309, 0xFFFFFFFF,
            0xFF1F1B16, 0xFFFBF9F5,
            0xF5F5F1EA, 0xDCF5F1EA, 0x44F5F1EA,
            0xEEFBF9F5, 0xFF1F1B16, 0xFF15803D, 0xFFB91C1C)
    };

    private static final String PREF = "c4ebuwatch_theme";

    public static float dp(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    public static int getIndex(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("idx", 0) % THEMES.length;
    }

    public static void setIndex(Context ctx, int idx) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("idx", Math.abs(idx) % THEMES.length).apply();
    }

    public static Palette current(Context ctx) {
        return THEMES[getIndex(ctx)];
    }

    public static CharSequence makeBrandSpannable(Context ctx) {
        Palette p = current(ctx);
        SpannableString ss = new SpannableString("c4ebuwatch");
        ss.setSpan(new ForegroundColorSpan(p.text), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new ForegroundColorSpan(p.accent), 5, 10, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    public static Drawable makePill(Context ctx, boolean selected) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 20));
        gd.setColor(selected ? p.accent : p.surface);
        gd.setStroke((int) dp(ctx, 1), selected ? p.accent : p.border);
        return gd;
    }

    public static Drawable makeButton(Context ctx, boolean primary) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 14));
        gd.setColor(primary ? p.primaryBtnBg : p.surfaceFocus);
        if (!primary) gd.setStroke((int) dp(ctx, 1), p.border);
        return gd;
    }

    public static Drawable makeCard(Context ctx) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 14));
        gd.setColor(p.cardBg);
        gd.setStroke((int) dp(ctx, 1), p.border);
        return gd;
    }

    public static Drawable makeInput(Context ctx) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 14));
        gd.setColor(p.surface);
        gd.setStroke((int) dp(ctx, 1), p.border);
        return gd;
    }

    public static Drawable makeBadge(Context ctx, boolean accent) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 7));
        gd.setColor(accent ? p.accent : p.badgeBg);
        return gd;
    }

    public static Drawable makeModalBg(Context ctx) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 20));
        gd.setColor(p.surface);
        gd.setStroke((int) dp(ctx, 1), p.border);
        return gd;
    }

    public static Drawable makeHeroScrim(Context ctx) {
        Palette p = current(ctx);
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[] { p.heroStart, p.heroMid, p.heroEnd });
    }

    public static Drawable makeDetailScrim(Context ctx) {
        Palette p = current(ctx);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { Color.argb(110, Color.red(p.bg), Color.green(p.bg), Color.blue(p.bg)), p.bg, p.bg });
    }

    public static Drawable makeHudBtn(Context ctx, boolean primary) {
        Palette p = current(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 12));
        gd.setColor(primary ? p.accent : 0x66000000);
        if (!primary) gd.setStroke((int) dp(ctx, 1), 0x44FFFFFF);
        return gd;
    }
}
