package com.mybrowser.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import com.mybrowser.core.ThemeManager;

/**
 * 底部弹起的玻璃面板宿主：负责遮罩、滑入滑出、高度限制与滚动时的 backdrop 重绘。
 * 内容由 Sheets 里的各构建方法提供。
 */
public final class SheetHost {

    private final Activity act;
    private final FrameLayout overlay;
    private final View source;
    private View scrim;
    private GlassSurface panel;
    private MaxScroll scroll;
    private boolean showing;
    private Runnable onDismiss;
    private int topInset, bottomInset;
    /** 面板形变的来源按钮（关闭时收回这里）；为空表示使用原来的滑入滑出。 */
    private View panelSource;
    /** 面板内部滚动停止后解除玻璃冻结（面板固定在屏上，滚动时无需重采样背景）。 */
    private final Runnable unfreezeBackdrop = () -> {
        if (panel != null) panel.setBackdropFrozen(false);
    };

    /**
     * 高度自适应但有上限的滚动容器：内容少时包住内容，内容多时到上限后内部滚动。
     *
     * <p>圆角裁剪改用 {@code clipToOutline}（ViewOutlineProvider）而不是自己在 dispatchDraw 里
     * {@code clipPath}——后者在滚动时会把滚出视口的文字 / 图标错误裁掉，导致“下滑后图标显示不全”。
     */
    private static final class MaxScroll extends ScrollView {
        int maxHeight;
        int radiusPx;

        MaxScroll(Activity a) {
            super(a);
            setClipToOutline(true);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    int w = view.getWidth();
                    int h = view.getHeight();
                    if (w <= 0 || h <= 0) return;
                    int r = Math.max(0, Math.min(radiusPx, Math.min(w, h) / 2));
                    outline.setRoundRect(0, 0, w, h, r);
                }
            });
        }

        void setRadius(int px) {
            radiusPx = px;
            invalidateOutline();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int h = MeasureSpec.makeMeasureSpec(Math.max(1, maxHeight), MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, h);
        }
    }

    /**
     * @param source 面板玻璃的背景采样源：只包含底层内容（背景 + 首页/网页）的容器，
     *               不能是包含 overlay 自身的祖先，否则面板内的玻璃按钮会采到自己而发黑
     */
    public SheetHost(Activity act, FrameLayout overlay, View source) {
        this.act = act;
        this.overlay = overlay;
        this.source = source != null ? source : overlay;
    }

    /** 当前面板视图（用于可预见性返回手势动画）。 */
    public View panelView() {
        return panel;
    }

    public void setInsets(int top, int bottom) {
        if (top == topInset && bottom == bottomInset) return;
        this.topInset = top;
        this.bottomInset = bottom;
        // 面板已显示时（例如软键盘弹起）同步抬高底部间距
        if (panel != null && showing && panel.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
            lp.bottomMargin = bottom + Ui.dp(act, 12);
            panel.setLayoutParams(lp);
        }
    }

    public boolean isShowing() {
        return showing;
    }

    /** 显示一个底部玻璃面板；内容超高时自动滚动。onDismiss 在真正的关闭时回调一次。 */
    public void show(View content, Runnable onDismiss) {
        show(content, onDismiss, source, Morph.recentSource(overlay, 1400));
    }

    public void show(View content, Runnable onDismiss, View backdropSource) {
        show(content, onDismiss, backdropSource, Morph.recentSource(overlay, 1400));
    }

    /**
     * @param backdropSource 本次面板玻璃的背景采样源。在浏览页上应传纯背景层（不含 WebView），
     *                       因为 WebView 开了硬件层，捕获时会画成黑块导致面板整体发黑/闪烁
     * @param morphSource    面板展开 / 收回的形变来源（被点击的胶囊按钮）；为空则回退到滑入滑出
     */
    public void show(View content, Runnable onDismiss, View backdropSource, View morphSource) {
        clearNow();
        this.onDismiss = onDismiss;
        int w = act.getResources().getDisplayMetrics().widthPixels;
        int h = act.getResources().getDisplayMetrics().heightPixels;
        ThemeManager tm = ThemeManager.get(act);
        // 刚创建的面板内容按当前主题着色（输入框等带 role 标记的控件否则会停留在默认白字）
        Ui.tintTree(content, tm.palette());

        scrim = new View(act);
        scrim.setBackgroundColor(tm.palette().scrim);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> dismiss());
        overlay.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        panel = GlassKit.card(act);
        panel.setClickable(true);
        panel.setClipToPadding(false);
        GlassKit.bindBackdrop(panel, backdropSource != null ? backdropSource : source);

        int panelW = w - Ui.dp(act, 20);
        int screenMaxH = h - topInset - bottomInset - Ui.dp(act, 96);
        // 玻璃折射的采样位图上限为 2MP（面板按宽高各留 1.06 倍余量 + 32dp 边距），
        // 面板过高会退回无折射的平涂外观，因此把最大高度限制在可折射范围内。
        // 但下限提高到 470dp：高分辨率屏（1440px、density 4）按公式只算出 ~230dp，
        // 面板会矮到必须滚动、只露出两行工具，体验很差；470dp 可完整容纳三行工具、
        // 最近浏览、底栏提示与液态玻璃开关，常见屏幕一屏显示完无需下滑。
        float density = act.getResources().getDisplayMetrics().density;
        int pad = (int) Math.ceil(32 * density);
        int pw = (int) Math.ceil(panelW * 1.06f) + 2 * pad;
        int fitH = (int) Math.floor((2097152f / Math.max(1, pw) - 2 * pad) / 1.06f);
        int maxH = Math.min(screenMaxH, Math.max(Ui.dp(act, 470), fitH));
        maxH = Math.max(maxH, Math.min(screenMaxH, Ui.dp(act, 220)));

        scroll = new MaxScroll(act);
        scroll.maxHeight = maxH;
        scroll.setRadius(Ui.dp(act, tm.glass().radius));
        // 面板内容超出高度时，滚动时短暂显示细滚动条作为“还能继续下滑”的提示
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        // 面板固定在屏幕上，内部列表滚动时它背后的底层内容没有变化：
        // 滚动期间冻结面板玻璃的重采样（库的 ViewTreeObserver 滚动监听仍会触发 invalidate，
        // 不冻结的话每个滚动事件都会重新抓背景 + 模糊整块面板），停止后补一次刷新。
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (panel != null) panel.setBackdropFrozen(true);
            scroll.removeCallbacks(unfreezeBackdrop);
            scroll.postDelayed(unfreezeBackdrop, 70);
        });
        scroll.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = bottomInset + Ui.dp(act, 12);
        overlay.addView(panel, lp);
        showing = true;

        // 面板玻璃固定在屏幕上，内部列表滚动时它背后的内容并没有变化，
        // 因此不再在每个滚动事件里重采样整块面板（那是面板滑动卡顿 / 掉帧的主要来源）。

        final GlassSurface p = panel;
        View src = morphSource;
        if (src != null && (src.getWindowToken() == null || src.getVisibility() == View.GONE
                || src.getWidth() <= 0 || src.getHeight() <= 0)) {
            src = null;
        }
        panelSource = src;
        p.setAlpha(1f);
        p.setTranslationY(0f);
        boolean morph = Morph.reveal(p, src, 360, null);
        if (!morph) {
            // 没有可用的形变来源：保留原来的底部滑入 + 淡入
            p.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    p.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (p != panel || !showing) return true;
                    p.setTranslationY(p.getHeight() + bottomInset + Ui.dp(act, 12));
                    p.animate().translationY(0f).setDuration(340)
                            .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                    return true;
                }
            });
            p.setAlpha(0.01f);
            p.post(() -> {
                if (p == panel) p.animate().alpha(1f).setDuration(180).start();
            });
        }
        if (scrim != null) scrim.animate().alpha(1f).setDuration(240).start();
    }

    public void dismiss() {
        // 面板里的网址输入框可能正持有焦点与软键盘：关闭面板（尤其是点了“前往”跳转网页）时一并收起
        Ui.hideKeyboard(act.getWindow().getDecorView());
        if (!showing) return;
        showing = false;
        final GlassSurface p = panel;
        final View s = scrim;
        final View src = panelSource;
        panel = null;
        scrim = null;
        scroll = null;
        panelSource = null;

        if (p != null) {
            p.animate().cancel();
            p.setBackdropFrozen(false);
            Morph.cancel(p);
            final Runnable remove = () -> {
                if (p.getParent() != null) overlay.removeView(p);
            };
            // 有来源按钮时把面板收回成按钮的形状；否则保留原来的下滑淡出
            boolean concealed = Morph.conceal(p, src, 220, remove);
            if (!concealed) {
                p.animate().translationY(p.getHeight() + Ui.dp(act, 40)).alpha(0f).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator()).withEndAction(remove).start();
            }
        }
        if (s != null) {
            s.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                if (s.getParent() != null) overlay.removeView(s);
            }).start();
        }
        if (onDismiss != null) {
            Runnable r = onDismiss;
            onDismiss = null;
            r.run();
        }
    }

    private void clearNow() {
        if (scroll != null) scroll.removeCallbacks(unfreezeBackdrop);
        if (scrim != null && scrim.getParent() == overlay) overlay.removeView(scrim);
        if (panel != null) {
            panel.animate().cancel();
            panel.setBackdropFrozen(false);
            Morph.cancel(panel);
            if (panel.getParent() == overlay) {
                overlay.removeView(panel);
            }
        }
        scrim = null;
        panel = null;
        scroll = null;
        panelSource = null;
        if (showing) {
            showing = false;
            if (onDismiss != null) {
                Runnable r = onDismiss;
                onDismiss = null;
                r.run();
            }
        }
    }
}
