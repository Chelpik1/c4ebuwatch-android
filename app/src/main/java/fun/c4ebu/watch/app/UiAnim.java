package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Reusable smooth animations and vector icon helpers (zero emojis).
 */
public final class UiAnim {

    public static void attachPressScale(final View v) {
        if (v == null) return;
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    view.animate().cancel();
                    view.animate().scaleX(0.955f).scaleY(0.955f).alpha(0.88f)
                        .setDuration(110)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(200)
                        .setInterpolator(new OvershootInterpolator(1.6f))
                        .start();
                }
                return false;
            }
        });
    }

    public static void fadeSlideIn(View v, int delayMs) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setTranslationY(ThemeManager.dp(v.getContext(), 14));
        v.animate().alpha(1f).translationY(0f)
            .setStartDelay(Math.max(0, delayMs))
            .setDuration(260)
            .setInterpolator(new DecelerateInterpolator(1.4f))
            .start();
    }

    public static void crossfadeShow(final View target, View... others) {
        if (others != null) {
            for (View o : others) {
                if (o != null && o != target) {
                    o.animate().cancel();
                    o.setVisibility(View.GONE);
                }
            }
        }
        if (target == null) return;
        target.animate().cancel();
        target.setVisibility(View.VISIBLE);
        target.setAlpha(0f);
        target.setTranslationY(ThemeManager.dp(target.getContext(), 10));
        target.animate().alpha(1f).translationY(0f)
            .setDuration(220)
            .setInterpolator(new DecelerateInterpolator(1.3f))
            .start();
    }

    public static Drawable tintedIcon(Context ctx, int resId, int color, int sizeDp) {
        try {
            Drawable d = ctx.getResources().getDrawable(resId);
            if (d == null) return null;
            d = d.mutate();
            d.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            int px = (int) ThemeManager.dp(ctx, sizeDp);
            d.setBounds(0, 0, px, px);
            return d;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void setLeftIcon(TextView tv, int resId, int color, int sizeDp, int padDp) {
        if (tv == null) return;
        Drawable d = tintedIcon(tv.getContext(), resId, color, sizeDp);
        tv.setCompoundDrawables(d, null, null, null);
        tv.setCompoundDrawablePadding((int) ThemeManager.dp(tv.getContext(), padDp));
    }

    public static void setIconOnly(ImageView iv, int resId, int color) {
        if (iv == null) return;
        iv.setImageResource(resId);
        iv.setColorFilter(color, PorterDuff.Mode.SRC_IN);
    }
}
