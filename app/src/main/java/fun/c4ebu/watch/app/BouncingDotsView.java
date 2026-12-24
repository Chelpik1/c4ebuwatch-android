package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

public class BouncingDotsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean animating = true;
    private long startTs = System.currentTimeMillis();

    public BouncingDotsView(Context ctx) { super(ctx); init(); }
    public BouncingDotsView(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(); }
    private void init() { paint.setColor(0xFF818CF8); }
    public void setDotColor(int c) { paint.setColor(c); invalidate(); }
    public void setAnimating(boolean a) { animating = a; if (a) postInvalidate(); }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        float r = Math.min(w / 11f, h / 4.2f);
        float cy = h / 2f;
        float gap = r * 3.1f;
        float startX = w / 2f - gap;
        long t = System.currentTimeMillis() - startTs;
        for (int i = 0; i < 3; i++) {
            double phase = (t - i * 140L) / 220.0;
            float dy = animating ? (float) (-Math.abs(Math.sin(phase)) * (h * 0.24f)) : 0f;
            canvas.drawCircle(startX + i * gap, cy + dy + r * 0.4f, r, paint);
        }
        if (animating) postInvalidateDelayed(32);
    }
}
