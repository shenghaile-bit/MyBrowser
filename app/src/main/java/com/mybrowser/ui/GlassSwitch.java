package com.mybrowser.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;

import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 液态玻璃开关：胶囊轨道 + 带高光的圆形滑块，切换时滑块回弹滑动。
 */
public class GlassSwitch extends GlassSurface {

    public interface Listener {
        void onChanged(boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean checked;
    private float knob; // 0 = 关，1 = 开
    private ValueAnimator anim;
    private Listener listener;

    public GlassSwitch(Context c) {
        super(c);
        setClickable(true);
        setForceEmbedded(true);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean v) {
        checked = v;
        if (anim != null) anim.cancel();
        knob = v ? 1f : 0f;
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return super.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            performClick();
            toggle();
            return true;
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void toggle() {
        checked = !checked;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(knob, checked ? 1f : 0f);
        anim.setDuration(280);
        anim.setInterpolator(new android.view.animation.OvershootInterpolator(1.35f));
        anim.addUpdateListener(a -> {
            knob = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
        if (listener != null) listener.onChanged(checked);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        MonetPalette p = ThemeManager.get(getContext()).palette();
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float trackH = Ui.dp(getContext(), 28);
        float trackW = Ui.dp(getContext(), 48);
        float left = (w - trackW) / 2f;
        float top = (h - trackH) / 2f;
        rect.set(left, top, left + trackW, top + trackH);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MonetEngine.withAlpha(p.onSurfaceVariant, p.dark ? 0.30f : 0.24f));
        canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint);
        float k = Math.max(0f, Math.min(1f, knob));
        if (k > 0.01f) {
            paint.setColor(MonetEngine.withAlpha(p.primary, k));
            canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint);
        }

        float r = Ui.dp(getContext(), 11);
        float cx = left + trackH / 2f + (trackW - trackH) * knob;
        // 弹性回弹时滑块稍微扁平一点，像被挤压的软胶
        float sq = 1f - Math.min(0.10f, Math.abs(knob - k) * 0.5f);
        paint.setColor(0x33000000);
        canvas.drawOval(new RectF(cx - r, top + trackH / 2f + Ui.dp(getContext(), 1) - r * sq,
                cx + r, top + trackH / 2f + Ui.dp(getContext(), 1) + r * sq), paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawOval(new RectF(cx - r, top + trackH / 2f - r * sq, cx + r, top + trackH / 2f + r * sq), paint);
    }
}
