package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 地址胶囊内部的加载进度曲线：贴在胶囊内部上沿，已加载部分是一条柔和的波浪曲线，
 * 未加载部分保留很淡的底轨；进度增长时波浪相位随之前移，末端带一个跟随曲线的小亮点。
 *
 * <p>颜色在绘制时实时读取当前主题调色板，主题切换后自动跟随，无需外部刷新。
 */
public class ProgressCurve extends View {

    /** 整条曲线上的波峰数。 */
    private static final float WAVES = 2.4f;
    /** 进度变化时相位流动的系数，让波浪随加载推进。 */
    private static final float FLOW = 2.2f;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private float progress;
    private boolean shown;

    public ProgressCurve(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(Ui.dp(c, 2f));
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeJoin(Paint.Join.ROUND);
        track.setStrokeWidth(Ui.dp(c, 1.2f));
        dot.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** 设置加载进度（0~100）：<=0 或 >=100 时隐藏曲线。 */
    public void setProgress(int p) {
        float next = Math.max(0f, Math.min(1f, p / 100f));
        boolean nextShown = p > 0 && p < 100;
        if (shown == nextShown && Math.abs(progress - next) < 0.0005f) return;
        progress = next;
        shown = nextShown;
        invalidate();
    }

    /** 当前进度（0~1，测试用）。 */
    public float progress() {
        return progress;
    }

    /** 曲线当前是否可见（测试用）。 */
    public boolean isCurveShown() {
        return shown;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!shown) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        MonetPalette palette = ThemeManager.get(c).palette();
        int accent = Ui.colorFor(Ui.ROLE_ACCENT, palette);

        float inset = line.getStrokeWidth() * 0.5f + Ui.dp(c, 1f);
        float span = w - inset * 2f;
        if (span <= 1f) return;
        float midY = h * 0.52f;
        float amp = Math.min(h * 0.3f, Ui.dp(c, 2.2f));
        float phase = progress * (float) Math.PI * 2f * FLOW;

        // 底轨：极淡的完整曲线，暗示总进度长度
        buildPath(inset, span, midY, amp, phase);
        track.setColor(withAlpha(accent, 0.16f));
        canvas.drawPath(path, track);

        // 已加载部分：按进度裁剪
        float endX = inset + span * progress;
        canvas.save();
        canvas.clipRect(0f, 0f, endX, (float) h);
        buildPath(inset, span, midY, amp, phase);
        line.setColor(accent);
        canvas.drawPath(path, line);
        canvas.restore();

        // 末端亮点：沿曲线当前高度落点，外圈柔光 + 实心点
        float endY = midY + (float) Math.sin(((endX - inset) / span) * Math.PI * 2f * WAVES + phase) * amp;
        dot.setColor(withAlpha(accent, 0.22f));
        canvas.drawCircle(endX, endY, line.getStrokeWidth() * 2.3f, dot);
        dot.setColor(accent);
        canvas.drawCircle(endX, endY, line.getStrokeWidth() * 0.85f, dot);
    }

    private void buildPath(float x0, float span, float midY, float amp, float phase) {
        path.rewind();
        int steps = 48;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float x = x0 + span * t;
            float y = midY + (float) Math.sin(t * Math.PI * 2f * WAVES + phase) * amp;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
    }

    private static int withAlpha(int color, float a) {
        int alpha = Math.round(Math.max(0f, Math.min(1f, a)) * 255f);
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
