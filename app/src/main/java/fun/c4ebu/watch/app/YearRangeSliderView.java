package fun.c4ebu.watch.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Custom dual-thumb range slider for selecting a year span (1900..2027).
 */
public class YearRangeSliderView extends View {

    public interface OnRangeChangeListener {
        void onRangeChanged(int fromYear, int toYear);
    }

    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2027;

    private int fromYear = MIN_YEAR;
    private int toYear = MAX_YEAR;
    private int activeThumb = 0; // 0 = none, 1 = left, 2 = right
    private OnRangeChangeListener listener;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public YearRangeSliderView(Context ctx) {
        super(ctx);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        activePaint.setStrokeCap(Paint.Cap.ROUND);
        thumbStrokePaint.setStyle(Paint.Style.STROKE);
        refreshTheme();
    }

    public void refreshTheme() {
        ThemeManager.Palette p = ThemeManager.current(getContext());
        trackPaint.setColor(p.border);
        trackPaint.setStrokeWidth(ThemeManager.dp(getContext(), 5));
        activePaint.setColor(p.accent);
        activePaint.setStrokeWidth(ThemeManager.dp(getContext(), 5));
        thumbPaint.setColor(p.primaryBtnBg);
        thumbStrokePaint.setColor(p.accent);
        thumbStrokePaint.setStrokeWidth(ThemeManager.dp(getContext(), 2.5f));
        invalidate();
    }

    public void setRange(int from, int to) {
        int f = (from >= MIN_YEAR && from <= MAX_YEAR) ? from : MIN_YEAR;
        int t = (to >= MIN_YEAR && to <= MAX_YEAR) ? to : MAX_YEAR;
        if (f > t) { int tmp = f; f = t; t = tmp; }
        this.fromYear = f;
        this.toYear = t;
        invalidate();
    }

    public int getFromYear() { return fromYear; }
    public int getToYear() { return toYear; }

    public void setOnRangeChangeListener(OnRangeChangeListener l) {
        this.listener = l;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = (int) ThemeManager.dp(getContext(), 44);
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec), h);
    }

    private float getPad() { return ThemeManager.dp(getContext(), 16); }

    private float yearToX(int y) {
        float pad = getPad();
        float usable = Math.max(1f, getWidth() - pad * 2f);
        float frac = (float) (y - MIN_YEAR) / (float) (MAX_YEAR - MIN_YEAR);
        return pad + frac * usable;
    }

    private int xToYear(float x) {
        float pad = getPad();
        float usable = Math.max(1f, getWidth() - pad * 2f);
        float frac = Math.max(0f, Math.min(1f, (x - pad) / usable));
        return MIN_YEAR + Math.round(frac * (MAX_YEAR - MIN_YEAR));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cy = getHeight() / 2f;
        float pad = getPad();
        float x1 = yearToX(fromYear);
        float x2 = yearToX(toYear);
        float r = ThemeManager.dp(getContext(), 10.5f);

        canvas.drawLine(pad, cy, getWidth() - pad, cy, trackPaint);
        canvas.drawLine(x1, cy, x2, cy, activePaint);

        float r1 = activeThumb == 1 ? r * 1.18f : r;
        float r2 = activeThumb == 2 ? r * 1.18f : r;
        canvas.drawCircle(x1, cy, r1, thumbPaint);
        canvas.drawCircle(x1, cy, r1, thumbStrokePaint);
        canvas.drawCircle(x2, cy, r2, thumbPaint);
        canvas.drawCircle(x2, cy, r2, thumbStrokePaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        int act = event.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float x1 = yearToX(fromYear);
            float x2 = yearToX(toYear);
            activeThumb = Math.abs(x - x1) <= Math.abs(x - x2) ? 1 : 2;
            updateThumb(x);
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            updateThumb(x);
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            activeThumb = 0;
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateThumb(float x) {
        int y = xToYear(x);
        if (activeThumb == 1) {
            fromYear = Math.min(y, toYear);
        } else if (activeThumb == 2) {
            toYear = Math.max(y, fromYear);
        }
        invalidate();
        if (listener != null) listener.onRangeChanged(fromYear, toYear);
    }
}
