package com.mybrowser.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;

import com.example.liquidglass.LiquidGlassView;
import com.mybrowser.core.GlassSettings;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 所有玻璃控件的基类：基于 LiquidGlassView（QWEA0/Liquid-Glass-Android），
 * 在原生折射/模糊之上叠加一层“点触光感”——按下时在触点处泛起柔和的径向高光，
 * 松开后缓慢消散；光晕由设置里的「高光光晕」开关控制。
 *
 * <p>当玻璃控件嵌在另一块玻璃（面板 / 对话框 / 地址胶囊）内部时，会自动切换为
 * “内嵌玻璃片”：不再单独采样背景（既不折射也不依赖父容器，避免采到空内容发黑、
 * 嵌套重入或让 WebView 被重复渲染），而是自绘一层带主题色的半透明磨砂片 + 高光边，
 * 视觉上与底下的面板玻璃融为一体。
 */
public class GlassSurface extends LiquidGlassView {

    GlassKit.Spec spec;

    /** 是否嵌在另一块玻璃内部（attach 或主题刷新时自动判定）。 */
    private boolean embedded;
    /** 强制走“内嵌玻璃片”自绘（滑块/开关/分段等自绘控件始终使用，不参与背景采样）。 */
    private boolean forceEmbedded;

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float glowX, glowY, glowAlpha;
    private ValueAnimator glowAnim;
    private final Path glowClip = new Path();
    private RadialGradient glowShader;
    private float glowShaderX = Float.NaN, glowShaderY = Float.NaN, glowShaderR = -1f;
    private float glowClipW = -1f, glowClipH = -1f, glowClipR = -1f;

    private final Paint slabPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint slabEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF slabRect = new RectF();
    /** 顶部柔光渐变按高度与深浅缓存，滚动时避免每个玻璃控件每帧都新建 Shader。 */
    private LinearGradient plateSheen;
    private int plateSheenH = -1;
    private boolean plateSheenDark;

    /** 滚动期间按帧合并 invalidate（仅采样背景的大玻璃使用，例如设置页的液态玻璃预览）。 */
    private boolean scrollThrottled;
    private boolean throttlePending;
    /** 面板内部列表滚动时临时冻结玻璃重采样：面板固定在屏上，背后内容并未变化。 */
    private boolean backdropFrozen;

    /** 按钮按压时的变形回弹（代替库自带的等比缩放，纵向压扁、松手回弹更像软体）。 */
    private boolean morphPress = true;
    private ValueAnimator pressAnim;

    public GlassSurface(Context c) {
        super(c);
        // 屏蔽点击时系统默认的焦点高亮白框，保持玻璃观感纯净
        if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        boolean was = isEmbedded();
        embedded = hasGlassAncestor();
        if (was != isEmbedded()) {
            if (spec != null) applyTheme();
            else invalidate();
        }
    }

    /** 强制使用内嵌自绘样式（不采样背景），用于滑块、开关、分段选择等自绘控件。 */
    public void setForceEmbedded(boolean v) {
        if (forceEmbedded == v) return;
        forceEmbedded = v;
        if (spec != null) applyTheme();
        else invalidate();
    }

    public boolean isForceEmbedded() {
        return forceEmbedded;
    }

    private boolean hasGlassAncestor() {
        ViewParent p = getParent();
        while (p instanceof View) {
            if (p instanceof LiquidGlassView) return true;
            p = p.getParent();
        }
        return false;
    }

    public boolean isEmbedded() {
        return forceEmbedded || embedded;
    }

    void applyTheme() {
        if (spec != null) {
            embedded = hasGlassAncestor();
            if (isEmbedded()) {
                GlassKit.styleEmbedded(this, spec);
            } else {
                GlassKit.style(this, spec);
            }
            onThemeApplied();
            invalidate();
        }
    }

    /** 子类在主题/参数变化后同步自身的绘制颜色。 */
    protected void onThemeApplied() {
    }

    /** 当前玻璃形状的圆角半径（px）：与绘制时使用的半径保持一致。 */
    public float cornerRadiusPx() {
        return glassRadiusPx();
    }

    /** 关闭这个控件的按压形变（例如需要自己控制缩放动画的按钮）。 */
    public void setMorphPressEnabled(boolean v) {
        morphPress = v;
    }

    /**
     * 滚动期间按帧合并重绘：非内嵌玻璃每次绘制都要抓取背景并模糊，滚动时每个滚动事件都
     * 重采样会明显掉帧。开启后同一帧内的多次 invalidate 只保留一次，在下一帧（VSYNC）重绘，
     * 最高可跟随 60fps，而不是固定 150ms 才画一帧；停止滚动后调用
     * setScrollThrottled(false) 会立即刷新一次最终画面。
     */
    public void setScrollThrottled(boolean on) {
        if (scrollThrottled == on) return;
        scrollThrottled = on;
        if (!on) {
            throttlePending = false;
            removeCallbacks(throttleFlush);
            super.invalidate();
        }
    }

    private final Runnable throttleFlush = () -> {
        throttlePending = false;
        if (scrollThrottled) super.invalidate();
    };

    /**
     * 冻结 / 恢复玻璃重采样：仅在面板内部滚动等“玻璃背后内容完全不变”的场景使用，
     * 冻结期间的 invalidate 会被丢弃，恢复时补一次完整绘制。
     */
    public void setBackdropFrozen(boolean on) {
        if (backdropFrozen == on) return;
        backdropFrozen = on;
        if (!on) {
            throttlePending = false;
            removeCallbacks(throttleFlush);
            super.invalidate();
        }
    }

    /** 是否处于冻结重采样状态（面板内部滚动期间）。 */
    public boolean isBackdropFrozen() {
        return backdropFrozen;
    }

    @Override
    public void invalidate() {
        if (backdropFrozen) return;
        if (!scrollThrottled) {
            super.invalidate();
            return;
        }
        if (throttlePending) return;
        throttlePending = true;
        postOnAnimation(throttleFlush);
    }

    private boolean isMorphSourceCandidate() {
        if (this instanceof GlassTabs || this instanceof GlassSwitch || this instanceof GlassSlider) {
            return false;
        }
        if (!isClickable() || !isEnabled() || spec == null) return false;
        return spec.kind == GlassKit.KIND_BUTTON || spec.kind == GlassKit.KIND_PILL;
    }

    private void animatePress(boolean down) {
        if (!morphPress || !(this instanceof GlassButton) || !isClickable() || !isEnabled()) return;
        if (pressAnim != null) pressAnim.cancel();
        final float fromX = getScaleX(), fromY = getScaleY();
        final float toX = down ? 0.955f : 1f, toY = down ? 0.90f : 1f;
        pressAnim = ValueAnimator.ofFloat(0f, 1f);
        pressAnim.setDuration(down ? 100 : 280);
        pressAnim.setInterpolator(down ? new DecelerateInterpolator(1.4f)
                : new android.view.animation.OvershootInterpolator(1.7f));
        pressAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            setScaleX(fromX + (toX - fromX) * f);
            setScaleY(fromY + (toY - fromY) * f);
        });
        pressAnim.start();
    }

    /** 当前玻璃形状的圆角半径（px）：与绘制时使用的半径保持一致。 */
    private float glassRadiusPx() {
        ThemeManager tm = ThemeManager.get(getContext());
        GlassSettings gs = tm.glass();
        float density = getResources().getDisplayMetrics().density;
        float radiusDp = 999f;
        if (spec != null) {
            radiusDp = spec.kind == GlassKit.KIND_CARD ? gs.radius
                    : (spec.radiusDp > 0 ? spec.radiusDp : gs.radius);
        }
        return Math.min(radiusDp * density, Math.min(getWidth(), getHeight()) / 2f);
    }

    /**
     * 触点是否落在玻璃的圆角轮廓内。
     * 玻璃控件的外接框是矩形，但大圆角 / 胶囊的四个角是透明区域；
     * 判定一下轮廓可以避免在圆角外误触发点触光感。
     */
    public boolean isPointInGlassShape(float x, float y) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return false;
        if (x < 0 || y < 0 || x > w || y > h) return false;
        float r = glassRadiusPx();
        if (r <= 1f) return true;
        float cx = x < r ? r : (x > w - r ? w - r : x);
        float cy = y < r ? r : (y > h - r ? h - r : y);
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= r * r + 0.5f;
    }

    /** 点触光感是否开启（全局液态玻璃开关关闭时一并关闭）。 */
    public boolean isTouchGlowEnabled() {
        ThemeManager tm = ThemeManager.get(getContext());
        return tm.glassEnabled() && tm.glass().glint;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (isMorphSourceCandidate()) Morph.remember(this);
                if (isTouchGlowEnabled() && isPointInGlassShape(ev.getX(), ev.getY())) {
                    glowX = ev.getX();
                    glowY = ev.getY();
                    glowTo(1f, 150);
                }
                animatePress(true);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                glowTo(0f, 420);
                animatePress(false);
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private void glowTo(float target, long duration) {
        if (glowAnim != null) glowAnim.cancel();
        if (!isTouchGlowEnabled()) {
            glowAlpha = 0f;
            invalidate();
            return;
        }
        glowAnim = ValueAnimator.ofFloat(glowAlpha, target);
        glowAnim.setDuration(duration);
        glowAnim.setInterpolator(new DecelerateInterpolator());
        glowAnim.addUpdateListener(a -> {
            glowAlpha = (float) a.getAnimatedValue();
            invalidate();
        });
        glowAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        ThemeManager tm = ThemeManager.get(getContext());
        boolean glassOn = tm.glassEnabled();
        if (!glassOn) {
            // 低性能模式：不采样、不模糊、不折射，只画一块纯色半透明圆角片
            drawGlassPlate(canvas, true);
            return;
        }
        if (isEmbedded()) {
            drawGlassPlate(canvas, false);
        } else {
            super.onDraw(canvas);
        }
        int w = getWidth(), h = getHeight();
        if (glowAlpha > 0.01f && w > 0 && h > 0 && isTouchGlowEnabled()) {
            // 光感只覆盖触点周围一小片（不再铺满整块矩形），并裁剪到玻璃的圆角轮廓内，
            // 避免大 R 角的玻璃外面多出一圈白色曲面。
            float radius = Math.max(10f, Math.min(w, h) * 0.55f);
            float rr = glassRadiusPx();
            if (glowClipW != w || glowClipH != h || glowClipR != rr) {
                glowClipW = w;
                glowClipH = h;
                glowClipR = rr;
                slabRect.set(0f, 0f, w, h);
                glowClip.reset();
                glowClip.addRoundRect(slabRect, rr, rr, Path.Direction.CW);
            }
            // 光晕位置在一次按压期间固定，缓存 Shader，避免消散动画每一帧都新建对象
            if (glowShader == null || glowShaderX != glowX || glowShaderY != glowY
                    || glowShaderR != radius) {
                glowShaderX = glowX;
                glowShaderY = glowY;
                glowShaderR = radius;
                glowShader = new RadialGradient(glowX, glowY, radius,
                        0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            }
            int save = canvas.save();
            canvas.clipPath(glowClip);
            glowPaint.setShader(glowShader);
            glowPaint.setAlpha(Math.round(235 * Math.min(1f, glowAlpha)));
            canvas.drawCircle(glowX, glowY, radius, glowPaint);
            glowPaint.setShader(null);
            canvas.restoreToCount(save);
        }
    }

    /**
     * 内嵌玻璃片 / 低性能模式的纯色玻璃片：主题色磨砂填充 + 顶部柔光 + 细高光边。
     * 不采样背景、不触发 AGSL 光栅，因此在真机上面板内控件稳定且不会发黑。
     */
    private void drawGlassPlate(Canvas canvas, boolean flatMode) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        ThemeManager tm = ThemeManager.get(getContext());
        MonetPalette p = tm.palette();
        GlassSettings gs = tm.glass();
        float density = getResources().getDisplayMetrics().density;

        float offset = flatMode ? 0f : (spec != null ? spec.materialOffset : 0f);
        float r = glassRadiusPx();

        float material = flatMode ? 0.55f : GlassKit.clamp01(gs.material + offset);
        float clarity = GlassKit.clamp01(gs.clarity);
        // 玻璃片底色：表面色里掺一点主题色（莫奈色），通透度越高越淡
        int tint = p.dark ? GlassKit.mix(p.surface, p.primary, flatMode ? 0.12f : 0.24f)
                : GlassKit.mix(p.surface, p.primary, flatMode ? 0.04f : 0.08f);
        float alpha = flatMode
                ? GlassKit.clamp(0.88f - clarity * 0.16f + material * 0.08f, 0.62f, 0.94f)
                : GlassKit.clamp(0.26f + material * 0.26f - clarity * 0.22f, 0.13f, 0.72f);

        slabRect.set(0f, 0f, w, h);
        slabPaint.setShader(null);
        slabPaint.setStyle(Paint.Style.FILL);
        slabPaint.setColor(MonetEngine.withAlpha(tint, alpha));
        canvas.drawRoundRect(slabRect, r, r, slabPaint);

        // 顶部柔光：模拟玻璃表面的反射（按高度 / 深浅缓存，避免滚动时频繁分配 Shader）
        if (plateSheen == null || plateSheenH != h || plateSheenDark != p.dark) {
            plateSheenH = h;
            plateSheenDark = p.dark;
            plateSheen = new LinearGradient(0f, 0f, 0f, h,
                    p.dark ? 0x26FFFFFF : 0x66FFFFFF,
                    p.dark ? 0x05FFFFFF : 0x0AFFFFFF, Shader.TileMode.CLAMP);
        }
        slabPaint.setShader(plateSheen);
        canvas.drawRoundRect(slabRect, r, r, slabPaint);
        slabPaint.setShader(null);

        // 外轮廓：略深一点的描边，保证在浅色面板上也有清晰边界
        float hair = Math.max(1f, 0.9f * density);
        slabEdge.setStyle(Paint.Style.STROKE);
        slabEdge.setStrokeWidth(hair);
        slabEdge.setColor(MonetEngine.withAlpha(p.onSurfaceVariant, p.dark ? 0.34f : 0.26f));
        slabRect.set(hair / 2f, hair / 2f, w - hair / 2f, h - hair / 2f);
        canvas.drawRoundRect(slabRect, Math.max(0f, r - hair / 2f), Math.max(0f, r - hair / 2f), slabEdge);

        // 内缘高光
        if (gs.highlight) {
            float inset = Math.max(1.2f, 1.2f * density);
            float rr = Math.max(0f, r - inset);
            if (w - 2 * inset > 0 && h - 2 * inset > 0) {
                slabEdge.setStrokeWidth(Math.max(1f, 1.1f * density));
                slabEdge.setColor(p.dark ? 0x40FFFFFF : 0xB0FFFFFF);
                slabRect.set(inset, inset, w - inset, h - inset);
                canvas.drawRoundRect(slabRect, rr, rr, slabEdge);
            }
        }
        slabEdge.setStyle(Paint.Style.STROKE);
    }
}
