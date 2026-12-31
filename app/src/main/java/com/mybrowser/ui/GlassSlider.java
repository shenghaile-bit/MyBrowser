package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 液态玻璃滑块：整块是玻璃胶囊，内部自绘轨道、已选进度与可拖动滑块。
 */
public class GlassSlider extends GlassSurface {

    public interface Listener {
        void onChange(float value);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float min, max, step, value;
    private Listener listener;

    public GlassSlider(Context c) {
        super(c);
        setClickable(true);
        setForceEmbedded(true);
    }

    public void setRange(float min, float max, float step) {
        this.min = min;
        this.max = max;
        this.step = step > 0 ? step : 0.01f;
        this.value = clamp(value);
    }

    public void setValue(float v) {
        value = clamp(v);
        invalidate();
    }

    public float value() {
        return value;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    private float clamp(float v) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    private float fraction() {
        if (max <= min) return 0f;
        return (value - min) / (max - min);
    }

    private float padPx() {
        return Ui.dp(getContext(), 18);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        ThemeManager tm = ThemeManager.get(getContext());
        MonetPalette p = tm.palette();
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = padPx();
        float trackH = Ui.dp(getContext(), 5);
        float cy = h / 2f;

        // 轨道
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MonetEngine.withAlpha(p.onSurfaceVariant, p.dark ? 0.26f : 0.22f));
        rect.set(pad, cy - trackH / 2f, w - pad, cy + trackH / 2f);
        canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint);

        // 进度
        float k = fraction();
        float tx = pad + (w - 2 * pad) * k;
        paint.setColor(p.primary);
        rect.set(pad, cy - trackH / 2f, Math.max(pad + trackH, tx), cy + trackH / 2f);
        canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint);

        // 滑块
        float r = Ui.dp(getContext(), 10);
        paint.setColor(MonetEngine.withAlpha(p.primary, 0.28f));
        canvas.drawCircle(tx, cy, r + Ui.dp(getContext(), 4), paint);
        paint.setColor(p.surface);
        canvas.drawCircle(tx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(getContext(), 2));
        paint.setColor(p.primary);
        canvas.drawCircle(tx, cy, r - Ui.dp(getContext(), 1), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                updateFromX(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                updateFromX(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            default:
                return true;
        }
    }

    private void updateFromX(float x) {
        float pad = padPx();
        float usable = Math.max(1f, getWidth() - 2 * pad);
        float k = Math.max(0f, Math.min(1f, (x - pad) / usable));
        float raw = min + k * (max - min);
        float snapped = min + Math.round((raw - min) / step) * step;
        snapped = clamp(snapped);
        if (snapped != value) {
            value = snapped;
            invalidate();
            if (listener != null) listener.onChange(value);
        }
    }
}
