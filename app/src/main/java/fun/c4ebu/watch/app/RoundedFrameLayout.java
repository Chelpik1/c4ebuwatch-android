package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.FrameLayout;

public class RoundedFrameLayout extends FrameLayout {
    private float radiusPx;
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public RoundedFrameLayout(Context ctx) { super(ctx); init(ctx); }
    public RoundedFrameLayout(Context ctx, AttributeSet attrs) { super(ctx, attrs); init(ctx); }
    public RoundedFrameLayout(Context ctx, AttributeSet attrs, int def) { super(ctx, attrs, def); init(ctx); }

    private void init(Context ctx) {
        radiusPx = ThemeManager.dp(ctx, 12f);
        setWillNotDraw(false);
    }

    public void setCornerRadiusDp(float dp) {
        radiusPx = ThemeManager.dp(getContext(), dp);
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        rect.set(0, 0, getWidth(), getHeight());
        path.reset();
        path.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(path);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }
}
