package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

public final class FontHelper {
    private static Typeface brand, display, body, bold, mono;

    public static void init(Context ctx) {
        if (brand != null) return;
        brand = load(ctx, "fonts/Unbounded-ExtraBold.ttf", Typeface.DEFAULT_BOLD);
        display = load(ctx, "fonts/Unbounded-Bold.ttf", brand);
        body = load(ctx, "fonts/Inter-Regular.ttf", Typeface.SANS_SERIF);
        bold = load(ctx, "fonts/Inter-Bold.ttf", Typeface.DEFAULT_BOLD);
        mono = load(ctx, "fonts/JetBrainsMono-Medium.ttf", Typeface.MONOSPACE);
    }

    private static Typeface load(Context ctx, String path, Typeface fb) {
        try { return Typeface.createFromAsset(ctx.getAssets(), path); }
        catch (Throwable ignored) { return fb; }
    }

    public static void brand(TextView tv) { if (tv != null && brand != null) tv.setTypeface(brand); }
    public static void display(TextView tv) { if (tv != null && display != null) tv.setTypeface(display); }
    public static void body(TextView tv) { if (tv != null && body != null) tv.setTypeface(body); }
    public static void bold(TextView tv) { if (tv != null && bold != null) tv.setTypeface(bold); }
    public static void mono(TextView tv) { if (tv != null && mono != null) tv.setTypeface(mono); }
}
