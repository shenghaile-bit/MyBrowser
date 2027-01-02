package com.mybrowser.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.mybrowser.R;
import com.mybrowser.core.BarSettings;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.web.SecureWebView;

/**
 * 浏览页：网页铺满整屏（含底部导航栏区域），底部网址胶囊悬浮在网页之上、透过玻璃采样网页内容，
 * 像 Safari 一样“融”在页面里。
 *
 * <p>地址胶囊比一屏窄、高度更小并略微上移，尽量不挡住网页；向下滚动时进一步缩小（或隐藏），
 * 向上滚动恢复；双击胶囊会吸附到底边收起成一个小圆按钮，点小圆重新展开。
 */
public class WebPageView extends FrameLayout {

    public interface Listener {
        void onOpenAddressSheet();

        void onRefresh();

        /** 点击胶囊上的标签切换按钮（仅在打开多个标签页时显示）。 */
        void onSwitchTab();
    }

    /** 地址栏自动收起方式：0 滚动时缩小，1 滚动时隐藏，2 关闭 */
    public static final int BAR_SHRINK = 0;
    public static final int BAR_HIDE = 1;
    public static final int BAR_OFF = 2;
    private static final String UI_PREFS = "browser_ui";
    private static final String KEY_BAR_MODE = "bar_mode";

    private static final int MATCH = LayoutParams.MATCH_PARENT;

    private final SecureWebView web;
    private final FrameLayout webBox;
    private final GlassSurface pill;
    private final GlassButton miniDot;
    private final TextView addr;
    private final ImageView stateIcon;
    private final ImageView refreshIcon;
    private final ImageView tabSwitchIcon;
    private final ProgressCurve progressCurve;
    private final FrameLayout.LayoutParams pillLp, miniDotLp, addrLp;
    private int topInset, bottomInset;
    private boolean tabsVisible;

    private boolean collapsed;
    private boolean chromeHidden;
    private boolean docked;
    private float scrolledDown, scrolledUp;
    private int lastScrollY;
    private boolean pillGlassPending;
    private int pillGlassFrame;
    /** 无痕标签：地址胶囊显示无痕图标，不写入历史 / 搜索记录，退出无痕会话时统一清理。 */
    private boolean privateTab;
    private String lastAddrDisplay;
    private boolean lastAddrHttps;
    private boolean lastAddrPrivate;
    private MonetPalette lastAddrPalette;

    public WebPageView(Context c, PrivacyPolicy policy, SecureWebView.Listener webListener, Listener listener) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);

        // 网页容器：铺满整页并单独开硬件层，把 Chromium 的绘制与玻璃的背景捕获隔离开；
        // 地址胶囊的采样源指向它的父级 WebPageView（见下），捕获时只会引用这个硬件层而不会
        // 再次执行 Chromium 的绘制（否则真机上网页会闪屏 / 出现空白帧）
        webBox = new FrameLayout(c);
        webBox.setBackgroundColor(0xFFFFFFFF);
        addView(webBox, new FrameLayout.LayoutParams(MATCH, MATCH));

        web = new SecureWebView(c, policy, webListener);
        webBox.addView(web, new FrameLayout.LayoutParams(MATCH, MATCH));
        applyThemeColors();
        try {
            webBox.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        } catch (Throwable ignored) {
        }

        // 悬浮在网页之上的地址胶囊（不是单独一栏）：更窄、更矮、略高一点，保持胶囊形
        pill = GlassKit.pill(c);
        pillGlassSettle = () -> {
            if (pill != null && pill.getVisibility() == VISIBLE) pill.invalidate();
        };
        pill.setClickable(true);
        pillLp = new FrameLayout.LayoutParams(Ui.dp(c, 240), Ui.dp(c, 44),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(pill, pillLp);
        // 采样源是 webBox 的父级（WebPageView），webBox 开硬件层做隔离：
        // 这是库对盖在 WebView 上的玻璃给出的标准用法，可避免网页被重复渲染而闪屏
        GlassKit.bindBackdrop(pill, this);

        stateIcon = Ui.icon(c, R.drawable.ic_lock, Ui.ROLE_MUTED);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(c, 14), Ui.dp(c, 14),
                Gravity.START | Gravity.CENTER_VERTICAL);
        ilp.leftMargin = Ui.dp(c, 14);
        pill.addView(stateIcon, ilp);

        addr = Ui.text(c, "", 13, Ui.ROLE_TEXT);
        Ui.medium(addr);
        addr.setSingleLine(true);
        addr.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addr.setGravity(Gravity.CENTER);
        addrLp = new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER);
        addrLp.leftMargin = Ui.dp(c, 34);
        addrLp.rightMargin = Ui.dp(c, 40);
        pill.addView(addr, addrLp);

        // 刷新：只保留图标，不再套一个圆形玻璃底
        refreshIcon = Ui.icon(c, R.drawable.ic_refresh, Ui.ROLE_TEXT);
        refreshIcon.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        refreshIcon.setClickable(true);
        refreshIcon.setContentDescription("刷新");
        refreshIcon.setOnClickListener(v -> listener.onRefresh());
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36),
                Gravity.END | Gravity.CENTER_VERTICAL);
        rlp.rightMargin = Ui.dp(c, 4);
        pill.addView(refreshIcon, rlp);

        // 标签切换：仅在打开了多个网页标签时显示在刷新按钮左侧，点一下切换下一个标签
        tabSwitchIcon = Ui.icon(c, R.drawable.ic_tabs, Ui.ROLE_TEXT);
        tabSwitchIcon.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        tabSwitchIcon.setClickable(true);
        tabSwitchIcon.setContentDescription("切换标签页");
        tabSwitchIcon.setVisibility(GONE);
        tabSwitchIcon.setOnClickListener(v -> listener.onSwitchTab());
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36),
                Gravity.END | Gravity.CENTER_VERTICAL);
        tlp.rightMargin = Ui.dp(c, 36);
        pill.addView(tabSwitchIcon, tlp);

        // 加载进度曲线：贴在地址胶囊内部上沿，不再在网页最顶部画横条
        progressCurve = new ProgressCurve(c);
        FrameLayout.LayoutParams curveLp = new FrameLayout.LayoutParams(MATCH, Ui.dp(c, 10),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        curveLp.leftMargin = Ui.dp(c, 14);
        curveLp.rightMargin = Ui.dp(c, 14);
        curveLp.topMargin = Ui.dp(c, 2);
        pill.addView(progressCurve, curveLp);

        // 单击打开工具面板，双击吸附到底边收起成一个小圆
        final GestureDetector detector = new GestureDetector(c,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (!docked) listener.onOpenAddressSheet();
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        setDocked(!docked);
                        return true;
                    }
                });
        // 交给 View 继续处理（返回 false），这样玻璃自身的按压弹性/光感也能生效
        pill.setOnTouchListener((v, e) -> {
            detector.onTouchEvent(e);
            return false;
        });

        // 吸附后仅露在底边的小圆按钮，点击恢复胶囊
        miniDot = GlassKit.button(c, R.drawable.ic_chevron_up, 40, "展开地址栏", Ui.ROLE_ACCENT);
        // 小圆自己有展开/收起的缩放动画，关闭通用按压形变避免两套缩放互相打架
        miniDot.setMorphPressEnabled(false);
        miniDot.setVisibility(INVISIBLE);
        miniDotLp = new FrameLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 46),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(miniDot, miniDotLp);
        GlassKit.bindBackdrop(miniDot, this);
        miniDot.setOnClickListener(v -> setDocked(false));

        // 滚动侦测：向下滚累计到阈值收小/隐藏地址栏，向上滚恢复
        web.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            int dy = scrollY - lastScrollY;
            lastScrollY = scrollY;
            // 网页内容滚动了：节流刷新地址胶囊的玻璃（最多约每帧一次），
            // 避免每个滚动事件都抓取整个 WebView 画面重采样，导致掉帧甚至卡死
            refreshPillGlass();
            onWebScrolled(dy, scrollY);
        });
    }

    /** 停止滚动后补画最后一帧，保证胶囊里的背景画面与最终滚动位置一致。 */
    private final Runnable pillGlassSettle;

    /**
     * 滚动时按帧合并重采样地址胶囊玻璃：同一帧内的多次滚动事件只触发一次，
     * 并每两帧真正重采样一次（约 30fps）——地址胶囊要抓取整个 WebView 画面做模糊，
     * 滚动时每帧采样会明显掉帧；停止滚动 90ms 后再补画一帧最终画面。
     */
    private void refreshPillGlass() {
        if (pill == null || pill.getVisibility() != VISIBLE) return;
        if (!pillGlassPending) {
            pillGlassPending = true;
            pill.postOnAnimation(() -> {
                pillGlassPending = false;
                if (pill == null || pill.getVisibility() != VISIBLE) return;
                pillGlassFrame++;
                if ((pillGlassFrame & 1) == 0) pill.invalidate();
            });
        }
        pill.removeCallbacks(pillGlassSettle);
        pill.postDelayed(pillGlassSettle, 90);
    }

    /** 是否为无痕标签。 */
    public boolean isPrivate() {
        return privateTab;
    }

    /** 设置无痕标签（地址胶囊图标与无障碍描述同步变化）。 */
    public void setPrivate(boolean on) {
        if (privateTab == on) return;
        privateTab = on;
        String u = "";
        try {
            u = web.getUrl();
        } catch (Throwable ignored) {
        }
        updateAddress(u == null ? "" : u);
    }

    public SecureWebView web() {
        return web;
    }

    public FrameLayout webBox() {
        return webBox;
    }

    /** 底部地址胶囊（测试与无障碍使用）。 */
    public GlassSurface addressPill() {
        return pill;
    }

    /** 是否已吸附收起到下边框。 */
    public boolean isDocked() {
        return docked;
    }

    private void onWebScrolled(int dy, int scrollY) {
        if (docked) return;
        int mode = barMode(getContext());
        if (mode == BAR_OFF) return;
        if (scrollY <= 0) {
            scrolledDown = scrolledUp = 0;
            setCollapsed(false);
            return;
        }
        if (dy > 2) {
            scrolledDown += dy;
            scrolledUp = 0;
            if (scrolledDown > Ui.dp(getContext(), 36)) setCollapsed(true);
        } else if (dy < -2) {
            scrolledUp -= dy;
            scrolledDown = 0;
            if (scrolledUp > Ui.dp(getContext(), 20)) setCollapsed(false);
        }
    }

    /**
     * 打开工具面板等弹层时临时隐藏底部胶囊：直接设为 INVISIBLE，
     * 这样面板采样底层内容时不会再画到它（既不干扰面板玻璃，也避免嵌套采样）。
     */
    public void setChromeHidden(boolean hidden) {
        if (chromeHidden == hidden) return;
        chromeHidden = hidden;
        pill.animate().cancel();
        miniDot.animate().cancel();
        if (hidden) {
            pill.setVisibility(INVISIBLE);
            miniDot.setVisibility(INVISIBLE);
        } else if (docked) {
            miniDot.setVisibility(VISIBLE);
            miniDot.setAlpha(0f);
            miniDot.animate().alpha(1f).setDuration(180).start();
            GlassKit.invalidateGlassTree(miniDot);
        } else {
            boolean hide = collapsed && barMode(getContext()) == BAR_HIDE;
            pill.setVisibility(VISIBLE);
            pill.setAlpha(0f);
            pill.animate().alpha(hide ? 0f : 1f).setDuration(180).start();
            GlassKit.invalidateGlassTree(pill);
        }
    }

    /** 页面加载完成 / 地址变化后刷新胶囊玻璃的采样。 */
    public void refreshChrome() {
        if (docked) GlassKit.invalidateGlassTree(miniDot);
        else GlassKit.invalidateGlassTree(pill);
    }

    /** 设置里改变了自动收起方式后立即生效。 */
    public void refreshBarMode() {
        if (barMode(getContext()) == BAR_OFF && collapsed) setCollapsed(false);
    }

    /** 展开地址胶囊（页面开始加载 / 新页面时调用）：退出吸附、恢复完整尺寸。 */
    public void resetBar() {
        lastScrollY = 0;
        scrolledDown = scrolledUp = 0;
        if (docked) {
            docked = false;
            pill.animate().cancel();
            miniDot.animate().cancel();
            miniDot.setVisibility(INVISIBLE);
            miniDot.setAlpha(1f);
            pill.setVisibility(chromeHidden ? INVISIBLE : VISIBLE);
            pill.setAlpha(1f);
            pill.setScaleX(1f);
            pill.setScaleY(1f);
            pill.setTranslationY(0f);
            pill.setClickable(true);
            GlassKit.invalidateGlassTree(pill);
        }
        collapsed = false;
        if (chromeHidden) return;
        pill.setClickable(true);
        pill.animate().scaleX(1f).scaleY(1f).translationY(0f).alpha(1f)
                .setDuration(200).setInterpolator(new DecelerateInterpolator(1.5f)).start();
        GlassKit.invalidateGlassTree(pill);
    }

    /** 当前处于收起状态时强制展开。 */
    public void expandBar() {
        if (docked) return;
        setCollapsed(false);
    }

    /**
     * 吸附 / 展开：双击胶囊后收起到底边，只露出一个小圆按钮；点小圆恢复胶囊。
     */
    public void setDocked(boolean to) {
        if (docked == to) return;
        docked = to;
        pill.animate().cancel();
        miniDot.animate().cancel();
        if (to) {
            collapsed = false;
            pill.setClickable(false);
            // 胶囊不再只是缩小淡出：纵向压扁、横向收窄，像被吸成一个小圆
            pill.animate().alpha(0f).scaleX(0.26f).scaleY(0.62f)
                    .translationY(Ui.dp(getContext(), 22))
                    .setDuration(230).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> {
                        if (docked) pill.setVisibility(INVISIBLE);
                    }).start();
            if (!chromeHidden) {
                miniDot.setVisibility(VISIBLE);
                miniDot.setAlpha(0f);
                miniDot.setScaleX(0.42f);
                miniDot.setScaleY(0.42f);
                miniDot.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300)
                        .setInterpolator(new OvershootInterpolator(1.15f)).start();
                GlassKit.invalidateGlassTree(miniDot);
            }
        } else {
            // 反向：小圆压扁退场，胶囊从扁小的形状回弹展开
            miniDot.animate().alpha(0f).scaleX(0.45f).scaleY(0.45f).setDuration(140)
                    .withEndAction(() -> {
                        if (!docked) miniDot.setVisibility(INVISIBLE);
                    }).start();
            pill.setVisibility(VISIBLE);
            pill.setAlpha(0f);
            pill.setScaleX(0.26f);
            pill.setScaleY(0.62f);
            pill.setTranslationY(Ui.dp(getContext(), 18));
            pill.setClickable(true);
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(300)
                    .setInterpolator(new OvershootInterpolator(1.05f)).start();
            GlassKit.invalidateGlassTree(pill);
        }
    }

    private void setCollapsed(boolean to) {
        if (docked || chromeHidden || collapsed == to) return;
        collapsed = to;
        int mode = barMode(getContext());
        boolean hide = to && mode == BAR_HIDE;
        // 纵向压扁得比横向更多，像软胶囊被滚动「压扁」，而不只是等比缩小
        float scaleX = to ? 0.90f : 1f;
        float scaleY = to ? 0.80f : 1f;
        float transY = hide ? Ui.dp(getContext(), 64) : 0f;
        float alpha = hide ? 0f : 1f;
        pill.setClickable(!hide);
        pill.animate().scaleX(scaleX).scaleY(scaleY).translationY(transY).alpha(alpha)
                .setDuration(to ? 220 : 260)
                .setInterpolator(to ? new DecelerateInterpolator(1.5f) : new OvershootInterpolator(1.05f))
                .start();
    }

    public static int barMode(Context c) {
        SharedPreferences sp = c.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        return sp.getInt(KEY_BAR_MODE, BAR_SHRINK);
    }

    public static void setBarMode(Context c, int mode) {
        c.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_BAR_MODE, mode).apply();
    }

    /** 多标签时显示胶囊上的切换按钮并给地址文字让出空间。 */
    public void setTabSwitchVisible(boolean show) {
        if (tabsVisible == show) return;
        tabsVisible = show;
        tabSwitchIcon.setVisibility(show ? VISIBLE : GONE);
        addrLp.rightMargin = Ui.dp(getContext(), show ? 76 : 40);
        pill.requestLayout();
    }

    public boolean isTabSwitchVisible() {
        return tabsVisible;
    }

    /** 读取自定义网址栏设置（宽度、高度、是否显示刷新按钮）并应用到胶囊。 */
    public void applyBarStyle() {
        Context c = getContext();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int w = Math.round(screenW * BarSettings.widthPct(c) / 100f);
        w = Math.max(Ui.dp(c, 170), Math.min(screenW - Ui.dp(c, 24), w));
        pillLp.width = w;
        pillLp.height = Ui.dp(c, BarSettings.heightDp(c));
        refreshIcon.setVisibility(BarSettings.showRefresh(c) ? VISIBLE : GONE);
        requestLayout();
    }

    public void setInsets(int top, int bottom) {
        topInset = top;
        bottomInset = bottom;
        Context c = getContext();
        // 胶囊宽度、高度来自「自定义网址栏」设置（默认屏宽 62%、高 44dp）
        pillLp.leftMargin = 0;
        pillLp.rightMargin = 0;
        pillLp.bottomMargin = bottom + Ui.dp(c, 30);
        miniDotLp.bottomMargin = bottom + Ui.dp(c, 8);
        applyBarStyle();
    }

    public void setProgress(int p) {
        progressCurve.setProgress(p);
        if (p >= 100) {
            // 加载完成时网页画面已更新，玻璃胶囊重新采样一次
            GlassKit.invalidateGlassTree(pill);
        }
    }

    /** 更新底部网址胶囊显示（域名 + 安全 / 无痕状态图标）；内容未变时跳过，避免无谓重绘。 */
    public void updateAddress(String url) {
        String display = url == null ? "" : url;
        boolean https = false;
        if (url != null) {
            try {
                Uri u = Uri.parse(url);
                String scheme = u.getScheme();
                https = "https".equalsIgnoreCase(scheme);
                if (u.getHost() != null && !u.getHost().isEmpty()) display = u.getHost();
                if ("about:blank".equals(url)) display = "空白页";
            } catch (Exception ignored) {
            }
        }
        MonetPalette p = ThemeManager.get(getContext()).palette();
        if (display.equals(lastAddrDisplay) && https == lastAddrHttps
                && privateTab == lastAddrPrivate && p == lastAddrPalette) {
            return;
        }
        lastAddrDisplay = display;
        lastAddrHttps = https;
        lastAddrPrivate = privateTab;
        lastAddrPalette = p;
        addr.setText(display);
        if (privateTab) {
            stateIcon.setImageResource(R.drawable.ic_incognito);
            stateIcon.setTag(R.id.tag_role, Ui.ROLE_ACCENT);
            stateIcon.setColorFilter(Ui.colorFor(Ui.ROLE_ACCENT, p));
        } else {
            int role = https ? Ui.ROLE_ACCENT : Ui.ROLE_MUTED;
            stateIcon.setImageResource(https ? R.drawable.ic_lock : R.drawable.ic_globe);
            stateIcon.setTag(R.id.tag_role, role);
            stateIcon.setColorFilter(Ui.colorFor(role, p));
        }
        pill.setContentDescription((privateTab ? "无痕地址栏：" : "地址栏：") + display
                + "，单击打开工具栏，双击收起到下边");
    }

    /** 页面底色跟随全局深浅色（浅色纯白、深色用主题表面色），避免深色模式下加载时闪白。 */
    public void applyThemeColors() {
        MonetPalette p = ThemeManager.get(getContext()).palette();
        int color = p == null ? 0xFFFFFFFF : (p.dark ? p.surface : 0xFFFFFFFF);
        try {
            webBox.setBackgroundColor(color);
            web.setBackgroundColor(color);
        } catch (Throwable ignored) {
        }
    }

    /** 从后台标签切回前台时调用：确保画面重新绘制（不重建、不重新加载网页）。 */
    public void onTabShown() {
        try {
            web.onResume();
            web.requestLayout();
            web.invalidate();
        } catch (Throwable ignored) {
        }
        requestLayout();
        invalidate();
        GlassKit.invalidateGlassTree(pill);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pill != null) pill.removeCallbacks(pillGlassSettle);
        try {
            web.stopLoading();
        } catch (Throwable ignored) {
        }
    }
}
