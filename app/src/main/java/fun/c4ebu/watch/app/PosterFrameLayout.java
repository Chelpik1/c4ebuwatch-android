package fun.c4ebu.watch.app;

import android.content.Context;
import android.util.AttributeSet;

public class PosterFrameLayout extends RoundedFrameLayout {
    public PosterFrameLayout(Context ctx) { super(ctx); setCornerRadiusDp(11f); }
    public PosterFrameLayout(Context ctx, AttributeSet attrs) { super(ctx, attrs); setCornerRadiusDp(11f); }
    public PosterFrameLayout(Context ctx, AttributeSet attrs, int def) { super(ctx, attrs, def); setCornerRadiusDp(11f); }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.round(w * 1.5f); // true 2:3 portrait poster
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }
}
