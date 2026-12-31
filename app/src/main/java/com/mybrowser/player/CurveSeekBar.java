package com.mybrowser.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 曲线形播放进度条：与浏览器的「地址胶囊加载进度曲线」（{@code ProgressCurve}）同一套视觉语言——
 * 一条柔和的波浪曲线贴在底部进度胶囊里，未播放部分为极淡的底轨，已播放部分为渐变的主题色曲线，
 * 末端带一个跟随曲线起伏的圆形滑块，拖动时滑块外圈泛起柔光；缓冲进度以稍粗一点的半透明曲线显示。
 *
 * <p>进度增长时波浪相位随之前移，播放中像一条流动的水线；可点击 / 拖动任意位置跳转。
 */
public class CurveSeekBar extends View {

    public interface Listener {
        /** 开始拖动（暂停自动刷新进度）。 */
        void onScrubStart();

        /** 拖动中，fraction 0..1。 */
        void onScrub(float fraction);

        /** 松手：fraction 0..1。 */
        void onScrubEnd(float fraction);
    }

    /** 整条曲线上的波峰数（与 ProgressCurve 一致）。 */
    private static final float WAVES = 2.4f;
    /** 进度变化时相位流动的系数（与 ProgressCurve 一致）。 */
    private static final float FLOW = 2.2f;
    private static final int STEPS = 64;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bufferPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private float progress;
    private float buffered;
    private boolean dragging;
    private Listener listener;

    public CurveSeekBar(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeJoin(Paint.Join.ROUND);
        bufferPaint.setStyle(Paint.Style.STROKE);
        bufferPaint.setStrokeCap(Paint.Cap.ROUND);
        bufferPaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.STROKE);
        fillPaint.setStrokeCap(Paint.Cap.ROUND);
        fillPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setProgress(float p) {
        if (dragging) return;
        progress = clamp01(p);
        invalidate();
    }

    public float progress() {
        return progress;
    }

    public void setBuffered(float b) {
        buffered = clamp01(b);
        invalidate();
    }

    public boolean isDragging() {
        return dragging;
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sidePad() {
        return dp(12f);
    }

    private float fractionAt(float x) {
        float pad = sidePad();
        float left = pad, right = getWidth() - pad;
        if (right <= left) return 0f;
        return clamp01((x - left) / (right - left));
    }

    /** 曲线上某一点的纵坐标：t 为 0..1 的横向位置。 */
    private float curveY(float t, float midY, float amp, float phase) {
        return midY + (float) Math.sin(t * (float) Math.PI * 2f * WAVES + phase) * amp;
    }

    private void buildCurve(float left, float span, float midY, float amp, float phase) {
        path.rewind();
        for (int i = 0; i <= STEPS; i++) {
            float t = i / (float) STEPS;
            float x = left + span * t;
            float y = curveY(t, midY, amp, phase);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        MonetPalette p = ThemeManager.get(getContext()).palette();
        float pad = sidePad();
        float left = pad, right = w - pad;
        float span = right - left;
        if (span <= 4f) return;
        float midY = h / 2f;
        float amp = Math.min(h * 0.26f, dp(3.4f));
        float phase = progress * (float) Math.PI * 2f * FLOW;

        float trackW = Math.max(dp(1.4f), dp(1.4f));
        float bufferW = dp(2.6f);
        float fillW = dp(3.6f);
        trackPaint.setStrokeWidth(trackW);
        bufferPaint.setStrokeWidth(bufferW);
        fillPaint.setStrokeWidth(fillW);

        // 底轨：整条极淡的波浪曲线
        trackPaint.setColor(MonetEngine.withAlpha(p.onSurface, p.dark ? 0.24f : 0.16f));
        buildCurve(left, span, midY, amp, phase);
        canvas.drawPath(path, trackPaint);

        // 缓冲进度：稍粗的半透明曲线，按 x 裁剪
        if (buffered > 0.001f) {
            float bEnd = left + span * buffered;
            bufferPaint.setColor(MonetEngine.withAlpha(p.onSurface, p.dark ? 0.30f : 0.24f));
            int save = canvas.save();
            canvas.clipRect(0f, 0f, bEnd, (float) h);
            buildCurve(left, span, midY, amp, phase);
            canvas.drawPath(path, bufferPaint);
            canvas.restoreToCount(save);
        }

        // 已播放进度：渐变主题色曲线
        float endX = left + span * progress;
        float endY = curveY(progress, midY, amp, phase);
        if (progress > 0.001f) {
            int save = canvas.save();
            canvas.clipRect(0f, 0f, Math.max(endX, left + 0.5f), (float) h);
            fillPaint.setShader(new LinearGradient(left, 0f, Math.max(endX, left + 1f), 0f,
                    new int[]{p.primary, p.tertiary}, null, Shader.TileMode.CLAMP));
            buildCurve(left, span, midY, amp, phase);
            canvas.drawPath(path, fillPaint);
            fillPaint.setShader(null);
            canvas.restoreToCount(save);
        }

        // 末端滑块：拖动时外圈柔光 + 稍大的白色圆点，中心为主题色
        float tr = dragging ? dp(7.4f) : dp(5.6f);
        if (dragging) {
            glowPaint.setShader(new RadialGradient(endX, endY, tr * 3.0f,
                    new int[]{MonetEngine.withAlpha(p.primary, 0.55f), MonetEngine.withAlpha(p.primary, 0f)},
                    null, Shader.TileMode.CLAMP));
            canvas.drawCircle(endX, endY, tr * 3.0f, glowPaint);
            glowPaint.setShader(null);
        }
        thumbPaint.setColor(0xFFFFFFFF);
        canvas.drawCircle(endX, endY, tr, thumbPaint);
        thumbCorePaint.setColor(p.primary);
        canvas.drawCircle(endX, endY, tr * 0.52f, thumbCorePaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (listener != null) listener.onScrubStart();
                progress = fractionAt(e.getX());
                invalidate();
                if (listener != null) listener.onScrub(progress);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                float f = fractionAt(e.getX());
                if (f != progress) {
                    progress = f;
                    invalidate();
                    if (listener != null) listener.onScrub(progress);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!dragging) return true;
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                float f = fractionAt(e.getX());
                progress = f;
                invalidate();
                if (listener != null) listener.onScrubEnd(progress);
                if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            }
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
