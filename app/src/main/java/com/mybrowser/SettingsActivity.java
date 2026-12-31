package com.mybrowser;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mybrowser.core.EngineStore;
import com.mybrowser.core.BarSettings;
import com.mybrowser.core.GlassSettings;
import com.mybrowser.core.HomeSettings;
import com.mybrowser.core.ImageUtils;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.Prefs;
import com.mybrowser.core.SearchEngine;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.ui.BackgroundLayer;
import com.mybrowser.ui.GlassButton;
import com.mybrowser.ui.GlassDialog;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.ui.GlassSurface;
import com.mybrowser.ui.GlassTabs;
import com.mybrowser.ui.Morph;
import com.mybrowser.ui.Sheets;
import com.mybrowser.ui.Ui;
import com.mybrowser.ui.WebPageView;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 独立的“设置”二级界面：不再挤在底部面板里，整页可滚动、随时可退。
 * 包含：外观与莫奈取色（重构版）、液态玻璃参数、地址栏、搜索引擎、隐私与安全、关于。
 */
public class SettingsActivity extends Activity implements ThemeManager.Listener, ThemeManager.GlassListener {

    private static final int REQ_PICK_IMAGE = 2001;
    private static final int REQ_PICK_PHOTO = 2002;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private ThemeManager tm;
    private EngineStore engines;
    private HomeSettings homeSettings;

    /** 供测试 / 其它组件获取当前主题管理器。 */
    public ThemeManager theme() {
        return tm;
    }

    /** 设置页滚动容器（测试截图定位用）。 */
    public ScrollView scrollView() {
        return scroll;
    }
    private PrivacyPolicy privacy;

    private FrameLayout root, under, overlay;
    private BackgroundLayer bg;
    private LinearLayout topBar, content;
    private ScrollView scroll;
    private TextView titleView;

    private int topInset, bottomInset;
    private MonetPalette lastPalette;
    private boolean lastDark;
    private boolean rebuildPosted;
    private int savedScrollY;
    /** 设置页里的液态玻璃预览（非内嵌玻璃，滚动时节流重绘）。 */
    private GlassSurface previewGlass;
    private final Runnable endPreviewScroll = () -> {
        if (previewGlass != null) previewGlass.setScrollThrottled(false);
    };
    private final Runnable rebuildTask = () -> {
        rebuildPosted = false;
        if (isFinishing() || isDestroyed()) return;
        rebuildAll();
    };

    // ================================================================ 生命周期

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tm = ThemeManager.get(this);
        tm.addListener(this);
        tm.addGlassListener(this);
        engines = new EngineStore(new Prefs(this, "search"));
        homeSettings = new HomeSettings(this);
        privacy = new PrivacyPolicy(this);

        setupWindow();
        buildRoot();
        rebuildAll();

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                top = bars.top;
                bottom = Math.max(0, bars.bottom);
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = Math.max(0, insets.getSystemWindowInsetBottom());
            }
            applyInsets(top, bottom);
            return insets;
        });
        root.requestApplyInsets();
        updateBarAppearance();
    }

    @Override
    protected void onDestroy() {
        tm.removeListener(this);
        tm.removeGlassListener(this);
        if (scroll != null) scroll.removeCallbacks(endPreviewScroll);
        GlassDialog.closeAll();
        super.onDestroy();
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        Morph.trackTouch(this, ev);
        return super.dispatchTouchEvent(ev);
    }

    /** 二级页面收起时使用与面板一致的水滴收拢动画。 */
    @Override
    public void finish() {
        super.finish();
        try {
            overridePendingTransition(R.anim.droplet_fade_in, R.anim.droplet_out);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        tm.onConfigurationChanged();
        if (root != null) root.requestApplyInsets();
    }

    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
        }
    }

    private void buildRoot() {
        root = new FrameLayout(this);
        root.setClipChildren(false);

        // under：背景 + 页面内容；overlay 只放对话框，玻璃对话框采样 under，不会采到自己
        under = new FrameLayout(this);
        under.setClipChildren(false);
        root.addView(under, new FrameLayout.LayoutParams(MATCH, MATCH));

        bg = new BackgroundLayer(this);
        under.addView(bg, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        under.addView(column, new FrameLayout.LayoutParams(MATCH, MATCH));

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        GlassButton back = GlassKit.button(this, R.drawable.ic_back, 44, "返回", Ui.ROLE_TEXT);
        back.setOnClickListener(v -> finish());
        // 顶栏按钮固定不动，用自绘内嵌玻璃即可，避免它在页面滚动时被库的滚动监听反复重采样背景
        back.setForceEmbedded(true);
        topBar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        titleView = Ui.text(this, "设置", 22, Ui.ROLE_TEXT);
        Ui.bold(titleView);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tlp.leftMargin = Ui.dp(this, 12);
        topBar.addView(titleView, tlp);
        column.addView(topBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 40));
        scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        // 滚动时把预览玻璃的重绘按帧合并（同一帧只画一次），停止滚动后再完整刷新
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (previewGlass != null) previewGlass.setScrollThrottled(true);
            scroll.removeCallbacks(endPreviewScroll);
            scroll.postDelayed(endPreviewScroll, 60);
        });
        column.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        overlay = new FrameLayout(this);
        overlay.setClipChildren(false);
        root.addView(overlay, new FrameLayout.LayoutParams(MATCH, MATCH));

        setContentView(root);
    }

    private void applyInsets(int top, int bottom) {
        if (top == topInset && bottom == bottomInset) return;
        topInset = top;
        bottomInset = bottom;
        topBar.setPadding(Ui.dp(this, 16), top + Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        content.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), bottom + Ui.dp(this, 40));
    }

    private void updateBarAppearance() {
        boolean dark = tm.isDark();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController ctl = getWindow().getInsetsController();
            if (ctl != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctl.setSystemBarsAppearance(dark ? 0 : light, light);
            }
        } else {
            View decor = getWindow().getDecorView();
            int vis = decor.getSystemUiVisibility();
            int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) lightFlags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            vis &= ~lightFlags;
            if (!dark) vis |= lightFlags;
            decor.setSystemUiVisibility(vis);
        }
    }

    // ================================================================ 主题刷新

    @Override
    public void onThemeChanged() {
        if (isFinishing() || isDestroyed()) return;
        MonetPalette np = tm.palette();
        if (!samePalette(np, lastPalette) || tm.isDark() != lastDark) {
            requestRebuild();
        } else {
            if (bg != null) {
                bg.setPalette(np);
                bg.setPhoto(tm.photo());
            }
            GlassKit.refreshTheme(root);
        }
    }

    /**
     * 玻璃参数变化（拖动模糊 / 折射 / 通透度等滑块）：不重建页面、不重新着色文字，
     * 只让玻璃控件按新参数重绘；通知已由 ThemeManager 合并到每帧一次。
     */
    @Override
    public void onGlassChanged() {
        if (isFinishing() || isDestroyed() || root == null) return;
        GlassKit.refreshGlassParams(root);
        if (previewGlass != null) previewGlass.invalidate();
    }

    private static boolean samePalette(MonetPalette a, MonetPalette b) {
        if (a == null || b == null) return false;
        return a.seed == b.seed && a.dark == b.dark
                && a.primary == b.primary && a.primaryContainer == b.primaryContainer
                && a.secondary == b.secondary && a.tertiary == b.tertiary
                && a.surface == b.surface && a.surfaceVariant == b.surfaceVariant
                && a.onSurface == b.onSurface && a.onSurfaceVariant == b.onSurfaceVariant
                && a.danger == b.danger && a.scrim == b.scrim;
    }

    /** 合并多次整页重建请求到下一帧，避免同一次操作触发两次重建。 */
    private void requestRebuild() {
        if (root == null || isFinishing() || isDestroyed()) return;
        if (!rebuildPosted) {
            rebuildPosted = true;
            root.post(rebuildTask);
        }
    }

    private void rebuildAll() {
        lastPalette = tm.palette();
        lastDark = tm.isDark();
        if (bg != null) {
            bg.setPalette(lastPalette);
            bg.setPhoto(tm.photo());
        }
        if (content == null) return;
        if (homeSettings != null) homeSettings.load();
        savedScrollY = scroll.getScrollY();
        previewGlass = null;
        content.removeAllViews();
        buildContent();
        Ui.disableFocusHighlight(root);
        updateBarAppearance();
        final int sy = savedScrollY;
        scroll.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            int max = Math.max(0, content.getHeight() - scroll.getHeight());
            scroll.scrollTo(0, Math.min(sy, max));
        });
    }

    private void toast(String msg) {
        if (msg == null || isFinishing()) return;
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    // ================================================================ 内容构建

    private void buildContent() {
        final MonetPalette p = tm.palette();

        // ------------------------------------------------ 外观
        content.addView(Sheets.section(this, "外观 · 莫奈取色"));
        LinearLayout g1 = Sheets.group(this);
        g1.addView(Sheets.switchRow(this, "莫奈取色", "默认蓝白配色；可从壁纸、照片、图片提取颜色，或手动选色",
                tm.monetEnabled(), next -> tm.setMonet(next)));

        LinearLayout themeBox = Ui.col(this);
        themeBox.addView(Ui.text(this, "主题", 15, Ui.ROLE_TEXT));
        GlassTabs themeTabs = Sheets.segmented(this, new String[]{"跟随系统", "浅色", "深色"},
                tm.themeMode(), slot -> tm.setThemeMode(slot));
        LinearLayout.LayoutParams ttl = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 52));
        ttl.topMargin = Ui.dp(this, 8);
        themeBox.addView(themeTabs, ttl);
        g1.addView(Sheets.rowPad(this, themeBox));

        g1.addView(Sheets.switchRow(this, "文字阴影",
                "为界面文字添加柔和投影，压在玻璃与照片上更清晰；关闭后文字为纯平样式",
                tm.textShadowEnabled(), next -> tm.setTextShadow(next)));

        // 当前配色预览
        LinearLayout curBox = Ui.col(this);
        curBox.addView(Ui.text(this, "当前配色", 15, Ui.ROLE_TEXT));
        LinearLayout swRow = Ui.row(this);
        addSwatch(swRow, "主色", p.primary);
        addSwatch(swRow, "辅色", p.secondary);
        addSwatch(swRow, "点缀", p.tertiary);
        addSwatch(swRow, "底色", p.surface);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        swlp.topMargin = Ui.dp(this, 8);
        curBox.addView(swRow, swlp);
        TextView src = Ui.text(this, "取色来源：" + tm.seedSourceLabel()
                + " · 种子色 " + MonetEngine.hex(tm.effectiveSeed()), 12, Ui.ROLE_MUTED);
        LinearLayout.LayoutParams srclp = new LinearLayout.LayoutParams(MATCH, WRAP);
        srclp.topMargin = Ui.dp(this, 10);
        curBox.addView(src, srclp);
        g1.addView(Sheets.rowPad(this, curBox));
        Sheets.addGroup(content, this, g1);

        // ------------------------------------------------ 取色方式（重构）
        content.addView(Sheets.section(this, "取色方式"));
        LinearLayout g2 = Sheets.group(this);

        g2.addView(sourceRow(R.drawable.ic_palette, "蓝白（默认）", "白色为主、蓝色为辅的默认主题",
                !tm.monetEnabled() || (tm.colorSource() == ThemeManager.SOURCE_DEFAULT && tm.manualSeed() == null),
                () -> {
                    tm.setColorSource(ThemeManager.SOURCE_DEFAULT);
                    requestRebuild();
                }));

        g2.addView(sourceRow(R.drawable.ic_wallpaper, "从系统壁纸取色",
                tm.wallSeed() != null ? "上次取色 " + MonetEngine.hex(tm.wallSeed()) : "读取系统壁纸的主色",
                tm.monetEnabled() && tm.colorSource() == ThemeManager.SOURCE_WALLPAPER && tm.manualSeed() == null,
                () -> {
                    if (tm.updateFromWallpaper()) {
                        toast("已按系统壁纸取色");
                        requestRebuild();
                    } else {
                        toast("系统未提供壁纸颜色，请改用“从图片取色”");
                    }
                }));

        g2.addView(sourceRow(R.drawable.ic_image, "从图片取色",
                tm.imageSeed() != null ? "上次取色 " + MonetEngine.hex(tm.imageSeed()) : "从相册选一张图片，提取主色作为主题色",
                tm.monetEnabled() && tm.colorSource() == ThemeManager.SOURCE_IMAGE && tm.manualSeed() == null,
                this::pickColorImage));

        g2.addView(sourceRow(R.drawable.ic_image, "照片底页取色",
                tm.photoSeed() != null ? "照片主色 " + MonetEngine.hex(tm.photoSeed()) : "设置照片底页后可用",
                tm.monetEnabled() && tm.colorSource() == ThemeManager.SOURCE_PHOTO && tm.manualSeed() == null,
                () -> {
                    if (tm.setColorSource(ThemeManager.SOURCE_PHOTO)) {
                        toast("已按照片取色");
                        requestRebuild();
                    } else {
                        toast("请先在下方设置照片底页");
                    }
                }));

        // 手动调色板
        LinearLayout manualBox = Ui.col(this);
        manualBox.addView(Ui.text(this, "手动调色板", 15, Ui.ROLE_TEXT));
        manualBox.addView(Ui.text(this, "直接点一个颜色作为主题色", 12, Ui.ROLE_MUTED));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout dots = Ui.row(this);
        final int[] seeds = {0xFF2F6BFF, 0xFF2AA7F5, 0xFF22B8B0, 0xFF34B36B,
                0xFFF0A13A, 0xFFEF5F5F, 0xFFE76FB5, 0xFF8A6BFF};
        final String[] names = {"蓝", "天蓝", "青", "绿", "橙", "红", "粉", "紫"};
        for (int i = 0; i < seeds.length; i++) {
            final int seed = seeds[i];
            LinearLayout cell = Ui.col(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout hit = new FrameLayout(this);
            hit.setClickable(true);
            hit.setContentDescription("调色板：" + names[i]);
            View dot = new View(this);
            boolean sel = tm.manualSeed() != null && tm.manualSeed() == seed;
            dot.setBackground(dotDrawable(seed, sel, p));
            hit.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32), Gravity.CENTER));
            hit.setOnClickListener(v -> {
                tm.setManualSeed(seed);
                requestRebuild();
            });
            cell.addView(hit, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
            TextView nm = Ui.text(this, names[i], 11, sel ? Ui.ROLE_ACCENT : Ui.ROLE_MUTED);
            nm.setGravity(Gravity.CENTER);
            cell.addView(nm, new LinearLayout.LayoutParams(Ui.dp(this, 46), WRAP));
            dots.addView(cell, new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        hsv.addView(dots, new HorizontalScrollView.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams hslp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hslp.topMargin = Ui.dp(this, 8);
        manualBox.addView(hsv, hslp);
        g2.addView(Sheets.rowPad(this, manualBox));

        g2.addView(Sheets.switchRow(this, "随网站图标取色", "网页加载后按网站图标取色，回到首页后恢复",
                tm.siteColorEnabled(), next -> tm.setSiteColor(next)));

        // 照片底页
        LinearLayout photoBox = Ui.col(this);
        photoBox.addView(Ui.text(this, "照片底页", 15, Ui.ROLE_TEXT));
        photoBox.addView(Ui.text(this, tm.hasPhoto() ? "已设置自定义照片，首页与浏览页都会显示"
                : "未设置，背景为蓝白纯色", 12, Ui.ROLE_MUTED));
        LinearLayout photoBtns = Ui.row(this);
        GlassButton pick = GlassKit.flatButton(this, "选择照片", Ui.ROLE_ACCENT);
        pick.setOnClickListener(v -> pickPhoto());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f);
        plp.topMargin = Ui.dp(this, 8);
        plp.rightMargin = Ui.dp(this, 8);
        photoBtns.addView(pick, plp);
        GlassButton remove = GlassKit.flatButton(this, "移除照片",
                tm.hasPhoto() ? Ui.ROLE_DANGER : Ui.ROLE_MUTED);
        remove.setEnabled(tm.hasPhoto());
        remove.setAlpha(tm.hasPhoto() ? 1f : 0.4f);
        remove.setOnClickListener(v -> {
            tm.clearPhoto();
            requestRebuild();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f);
        rlp.topMargin = Ui.dp(this, 8);
        photoBtns.addView(remove, rlp);
        photoBox.addView(photoBtns);
        g2.addView(Sheets.rowPad(this, photoBox));

        Sheets.addGroup(content, this, g2);

        // ------------------------------------------------ 液态玻璃
        content.addView(Sheets.section(this, "液态玻璃（实时生效）"));
        LinearLayout g3 = Sheets.group(this);
        g3.addView(Sheets.switchRow(this, "开启液态玻璃",
                "关闭后进入低性能模式：所有玻璃改用纯色半透明圆角，不再实时模糊、折射与采样，更省电流畅",
                tm.glassEnabled(), next -> tm.setGlassEnabled(next)));
        GlassSurface preview = GlassKit.pill(this);
        preview.setClickable(false);
        preview.setContentDescription("液态玻璃预览");
        GlassKit.bindBackdrop(preview, bg);
        previewGlass = preview;
        TextView pv = Ui.text(this, "液态玻璃预览", 16, Ui.ROLE_TEXT);
        Ui.medium(pv);
        pv.setGravity(Gravity.CENTER);
        preview.addView(pv, new FrameLayout.LayoutParams(MATCH, MATCH));
        LinearLayout.LayoutParams pvlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 64));
        pvlp.topMargin = Ui.dp(this, 10);
        pvlp.bottomMargin = Ui.dp(this, 4);
        g3.addView(preview, pvlp);

        final GlassSettings gs = tm.glass();
        g3.addView(Sheets.sliderRow(this, "模糊强度（清透 ↔ 磨砂）", 0, 100, 1, Math.round(gs.material * 100),
                v -> Math.round(v) + "%", v -> {
                    gs.material = v / 100f;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.sliderRow(this, "折射强度", 0, 150, 1, Math.round(gs.refraction * 100),
                v -> String.format(Locale.US, "%.2f", v / 100f), v -> {
                    gs.refraction = v / 100f;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.sliderRow(this, "镜片边缘厚度", 50, 180, 1, Math.round(gs.thickness * 100),
                v -> String.format(Locale.US, "%.2f", v / 100f), v -> {
                    gs.thickness = v / 100f;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.sliderRow(this, "通透度", 0, 100, 1, Math.round(gs.clarity * 100),
                v -> Math.round(v) + "%", v -> {
                    gs.clarity = v / 100f;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.sliderRow(this, "按压弹性", 0, 100, 1, Math.round(gs.elasticity * 100),
                v -> Math.round(v) + "%", v -> {
                    gs.elasticity = v / 100f;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.sliderRow(this, "面板圆角", 12, 40, 1, Math.round(gs.radius),
                v -> Math.round(v) + " dp", v -> {
                    gs.radius = v;
                    tm.glassChanged();
                }));

        LinearLayout reflBox = Ui.col(this);
        reflBox.addView(Ui.text(this, "反光与色散", 15, Ui.ROLE_TEXT));
        String[] reflIds = {"SOFT", "CRYSTAL", "SUBTLE"};
        int reflIdx = 0;
        for (int i = 0; i < reflIds.length; i++) {
            if (reflIds[i].equals(gs.reflection)) reflIdx = i;
        }
        GlassTabs reflTabs = Sheets.segmented(this, new String[]{"柔和", "水晶", "细微"}, reflIdx, slot -> {
            gs.reflection = reflIds[slot];
            tm.glassChanged();
        });
        LinearLayout.LayoutParams rflp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 52));
        rflp.topMargin = Ui.dp(this, 8);
        reflBox.addView(reflTabs, rflp);
        g3.addView(Sheets.rowPad(this, reflBox));

        g3.addView(Sheets.switchRow(this, "点触光感",
                "点触组件时在触点处泛起的柔和光感；关闭后点触不再出现白色光晕",
                gs.glint, next -> {
                    gs.glint = next;
                    tm.glassChanged();
                }));
        g3.addView(Sheets.switchRow(this, "边缘高光", "玻璃轮廓上的一圈亮边", gs.highlight, next -> {
            gs.highlight = next;
            tm.glassChanged();
        }));
        g3.addView(Sheets.switchRow(this, "工具箱跟随底片",
                "关闭：网页工具箱使用独立的磨砂玻璃材质，不透出照片底片；开启：透出当前背景底片",
                tm.sheetFollowBackdrop(), next -> tm.setSheetFollowBackdrop(next)));

        GlassButton reset = GlassKit.flatButton(this, "恢复默认玻璃参数", Ui.ROLE_ACCENT);
        reset.setOnClickListener(v -> {
            tm.resetGlass();
            requestRebuild();
        });
        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        rslp.topMargin = Ui.dp(this, 4);
        rslp.bottomMargin = Ui.dp(this, 6);
        g3.addView(reset, rslp);
        Sheets.addGroup(content, this, g3);

        // ------------------------------------------------ 自定义网址栏
        content.addView(Sheets.section(this, "自定义网址栏"));
        LinearLayout gBar = Sheets.group(this);
        gBar.addView(Sheets.sliderRow(this, "胶囊宽度（占屏幕比例）", 45, 92, 1,
                BarSettings.widthPct(this), v -> Math.round(v) + "%",
                v -> BarSettings.setWidthPct(this, Math.round(v))));
        gBar.addView(Sheets.sliderRow(this, "胶囊高度", 38, 60, 1,
                BarSettings.heightDp(this), v -> Math.round(v) + " dp",
                v -> BarSettings.setHeightDp(this, Math.round(v))));
        gBar.addView(Sheets.switchRow(this, "显示刷新按钮",
                "关闭后地址胶囊更简洁；仍可在工具箱里刷新网页",
                BarSettings.showRefresh(this), next -> BarSettings.setShowRefresh(this, next)));

        LinearLayout barBox = Ui.col(this);
        barBox.addView(Ui.text(this, "地址栏自动收起", 15, Ui.ROLE_TEXT));
        barBox.addView(Ui.text(this, "向下滚动网页时底部地址胶囊自动缩小或隐藏，向上滚动恢复", 12, Ui.ROLE_MUTED));
        GlassTabs barTabs = Sheets.segmented(this, new String[]{"缩小", "隐藏", "关闭"},
                Math.min(2, WebPageView.barMode(this)), slot -> WebPageView.setBarMode(this, slot));
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 52));
        btlp.topMargin = Ui.dp(this, 8);
        barBox.addView(barTabs, btlp);
        gBar.addView(Sheets.rowPad(this, barBox));

        TextView dockTip = Ui.text(this, "双击网址胶囊：吸附到下边框并只露出一个小圆，点小圆重新展开。宽度 / 高度修改后返回浏览器立即生效。",
                12, Ui.ROLE_MUTED);
        dockTip.setLineSpacing(0f, 1.15f);
        gBar.addView(Sheets.rowPad(this, dockTip));
        Sheets.addGroup(content, this, gBar);

        // ------------------------------------------------ 自定义首页
        content.addView(Sheets.section(this, "自定义首页"));
        LinearLayout gHome = Sheets.group(this);
        final HomeSettings hs = homeSettings;
        gHome.addView(Sheets.switchRow(this, "显示搜索框", "关闭后首页只保留应用图标、常用网站与最近搜索",
                hs.showSearch(), next -> {
                    hs.setShowSearch(next);
                    toast(next ? "已显示搜索框" : "已隐藏搜索框");
                }));
        gHome.addView(Sheets.switchRow(this, "显示常用网站", "底部显示自定义快捷网站与收藏的网站",
                hs.showSites(), next -> {
                    hs.setShowSites(next);
                    toast(next ? "已显示常用网站" : "已隐藏常用网站");
                }));
        gHome.addView(Sheets.switchRow(this, "显示最近搜索", "在常用网站上方显示最近 5 条搜索记录",
                hs.showRecent(), next -> {
                    hs.setShowRecent(next);
                    toast(next ? "已显示最近搜索" : "已隐藏最近搜索");
                }));

        LinearLayout titleBox = Ui.col(this);
        titleBox.addView(Ui.text(this, "首页标题", 15, Ui.ROLE_TEXT));
        titleBox.addView(Ui.text(this, "显示在应用图标下方，留空则只显示应用图标", 12, Ui.ROLE_MUTED));
        final EditText titleInput = Sheets.roundedInput(this, "例如 MyBrowser（留空不显示）", hs.title());
        LinearLayout.LayoutParams tilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tilp.topMargin = Ui.dp(this, 8);
        titleBox.addView(titleInput, tilp);
        GlassButton saveTitle = GlassKit.flatButton(this, "保存首页标题", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        stlp.topMargin = Ui.dp(this, 8);
        saveTitle.setOnClickListener(v -> {
            hs.setTitle(titleInput.getText().toString());
            toast("首页标题已更新");
            requestRebuild();
        });
        titleBox.addView(saveTitle, stlp);
        gHome.addView(Sheets.rowPad(this, titleBox));

        LinearLayout homeUrlBox = Ui.col(this);
        homeUrlBox.addView(Ui.text(this, "自定义主页网址", 15, Ui.ROLE_TEXT));
        homeUrlBox.addView(Ui.text(this, "填写后：启动应用或点击“主页”会直接打开该网址；留空则使用内置首页", 12, Ui.ROLE_MUTED));
        final EditText homeUrlInput = Sheets.roundedInput(this, "例如 https://www.example.com（留空使用内置首页）", hs.homeUrl());
        LinearLayout.LayoutParams hulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hulp.topMargin = Ui.dp(this, 8);
        homeUrlBox.addView(homeUrlInput, hulp);
        GlassButton saveHome = GlassKit.flatButton(this, "保存主页网址", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        shlp.topMargin = Ui.dp(this, 8);
        saveHome.setOnClickListener(v -> {
            String raw = homeUrlInput.getText().toString().trim();
            if (!raw.isEmpty() && !raw.startsWith("http://") && !raw.startsWith("https://")) raw = "https://" + raw;
            hs.setHomeUrl(raw);
            toast(raw.isEmpty() ? "已恢复内置首页" : "自定义主页已保存");
            requestRebuild();
        });
        homeUrlBox.addView(saveHome, shlp);
        gHome.addView(Sheets.rowPad(this, homeUrlBox));

        // 自定义快捷网站
        LinearLayout sitesBox = Ui.col(this);
        sitesBox.addView(Ui.text(this, "自定义快捷网站", 15, Ui.ROLE_TEXT));
        sitesBox.addView(Ui.text(this, "显示在首页的“常用网站”里，优先于收藏；最多 12 个", 12, Ui.ROLE_MUTED));
        List<HomeSettings.Site> customSites = hs.sites();
        for (final HomeSettings.Site site : customSites) {
            LinearLayout srow = Ui.row(this);
            LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            srlp.topMargin = Ui.dp(this, 8);
            srow.setLayoutParams(srlp);
            LinearLayout texts = Ui.col(this);
            TextView tn = Ui.text(this, site.title, 14, Ui.ROLE_TEXT);
            Ui.medium(tn);
            tn.setSingleLine(true);
            tn.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(tn);
            TextView tu = Ui.text(this, site.url, 11, Ui.ROLE_MUTED);
            tu.setSingleLine(true);
            tu.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            texts.addView(tu);
            srow.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
            GlassButton del = GlassKit.flatButton(this, "删除", Ui.ROLE_MUTED);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 38));
            dlp.leftMargin = Ui.dp(this, 8);
            del.setOnClickListener(v -> {
                hs.removeSite(site.url);
                requestRebuild();
            });
            srow.addView(del, dlp);
            sitesBox.addView(srow);
        }
        final EditText siteName = Sheets.roundedInput(this, "网站名称（可选）", "");
        LinearLayout.LayoutParams snlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        snlp.topMargin = Ui.dp(this, 10);
        sitesBox.addView(siteName, snlp);
        final EditText siteUrl = Sheets.roundedInput(this, "网址，例如 example.com", "");
        LinearLayout.LayoutParams sulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        sulp.topMargin = Ui.dp(this, 6);
        sitesBox.addView(siteUrl, sulp);
        GlassButton addSite = GlassKit.flatButton(this, "添加快捷网站", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams aslp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        aslp.topMargin = Ui.dp(this, 8);
        aslp.bottomMargin = Ui.dp(this, 4);
        addSite.setOnClickListener(v -> {
            if (hs.addSite(siteName.getText().toString(), siteUrl.getText().toString())) {
                toast("已添加快捷网站");
                requestRebuild();
            } else {
                toast("请填写有效网址（重复网址不会重复添加）");
            }
        });
        sitesBox.addView(addSite, aslp);
        gHome.addView(Sheets.rowPad(this, sitesBox));

        Sheets.addGroup(content, this, gHome);

        // ------------------------------------------------ 搜索
        content.addView(Sheets.section(this, "搜索"));
        LinearLayout g4 = Sheets.group(this);
        TextView engTitle = Ui.text(this, "默认搜索引擎", 15, Ui.ROLE_TEXT);
        LinearLayout.LayoutParams etlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        etlp.topMargin = Ui.dp(this, 8);
        etlp.bottomMargin = Ui.dp(this, 2);
        g4.addView(engTitle, etlp);
        SearchEngine currentEngine = engines.current();
        for (final SearchEngine e : engines.all()) {
            boolean cur = e.id.equals(currentEngine.id);
            LinearLayout row = Ui.row(this);
            row.setClickable(true);
            row.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            if (cur) {
                row.setBackground(Ui.roundRect(MonetEngine.withAlpha(p.primary, p.dark ? 0.22f : 0.10f),
                        Ui.dp(this, 14)));
            }
            TextView badge = Ui.text(this, e.badge, 13, Ui.ROLE_ACCENT);
            Ui.medium(badge);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.circle(MonetEngine.withAlpha(p.primary, p.dark ? 0.26f : 0.14f)));
            row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
            TextView name = Ui.text(this, e.name + (cur ? "  ·  当前" : ""), 15,
                    cur ? Ui.ROLE_ACCENT : Ui.ROLE_TEXT);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            nlp.leftMargin = Ui.dp(this, 12);
            row.addView(name, nlp);
            if (cur) {
                ImageView ck = Ui.icon(this, R.drawable.ic_check, Ui.ROLE_ACCENT);
                row.addView(ck, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
            }
            row.setContentDescription(e.name + (cur ? "，当前使用" : ""));
            row.setOnClickListener(v -> {
                engines.select(e);
                toast("已设为默认搜索引擎：" + e.name);
                requestRebuild();
            });
            LinearLayout.LayoutParams erlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            erlp.topMargin = Ui.dp(this, 2);
            g4.addView(row, erlp);
        }

        // 自定义搜索引擎
        LinearLayout customBox = Ui.col(this);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(MATCH, WRAP);
        cblp.topMargin = Ui.dp(this, 10);
        customBox.setLayoutParams(cblp);
        customBox.addView(Ui.text(this, "自定义搜索引擎", 15, Ui.ROLE_TEXT));
        TextView csub = Ui.text(this, "搜索地址中用 %s 代表关键词，例如 https://example.com/search?q=%s",
                12, Ui.ROLE_MUTED);
        csub.setLineSpacing(0f, 1.1f);
        customBox.addView(csub);
        SearchEngine existing = engines.custom();
        final EditText cName = Sheets.roundedInput(this, "名称", existing != null ? existing.name : "");
        final EditText cUrl = Sheets.roundedInput(this, "搜索地址（含 %s）", existing != null ? existing.template : "");
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(MATCH, WRAP);
        nl.topMargin = Ui.dp(this, 8);
        customBox.addView(cName, nl);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(MATCH, WRAP);
        ul.topMargin = Ui.dp(this, 6);
        customBox.addView(cUrl, ul);
        GlassButton save = GlassKit.flatButton(this, "保存并设为当前", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        sl.topMargin = Ui.dp(this, 8);
        sl.bottomMargin = Ui.dp(this, 4);
        save.setOnClickListener(v -> {
            if (engines.saveCustom(cName.getText().toString(), cUrl.getText().toString())) {
                toast("已保存自定义搜索引擎");
                requestRebuild();
            } else {
                toast("请填写名称和搜索地址");
            }
        });
        customBox.addView(save, sl);
        g4.addView(customBox);
        Sheets.addGroup(content, this, g4);

        // ------------------------------------------------ 隐私与安全
        content.addView(Sheets.section(this, "隐私与安全"));
        LinearLayout g5 = Sheets.group(this);
        final PrivacyPolicy pol = privacy;
        g5.addView(Sheets.switchRow(this, "退出时自动清除数据", "切到后台或退出时清除 Cookie、缓存与本地存储",
                pol.ephemeral, next -> {
                    pol.setEphemeral(next);
                }));
        g5.addView(Sheets.switchRow(this, "屏蔽 WebRTC", "防止网页通过 WebRTC 探测真实 IP 地址",
                pol.blockWebRtc, next -> {
                    pol.setBlockWebRtc(next);
                }));
        g5.addView(Sheets.switchRow(this, "通用 User-Agent", "隐藏设备型号与系统版本，减少指纹",
                pol.genericUa, next -> {
                    pol.setGenericUa(next);
                }));
        g5.addView(Sheets.switchRow(this, "发送 Do Not Track", "请求网站不要跟踪你的浏览行为",
                pol.dnt, next -> {
                    pol.setDnt(next);
                }));
        g5.addView(Sheets.switchRow(this, "允许 Cookie", "第三方 Cookie 始终禁止；关闭时只用会话内存",
                pol.allowCookie, next -> {
                    pol.setAllowCookie(next);
                }));
        g5.addView(Sheets.switchRow(this, "启用 JavaScript", "关闭后部分网站无法正常显示",
                pol.javascript, next -> {
                    pol.setJavascript(next);
                }));

        LinearLayout logBox = Ui.col(this);
        logBox.addView(Ui.text(this, "空白授权与授权记录", 15, Ui.ROLE_TEXT));
        List<PrivacyPolicy.Entry> entries = pol.entries();
        if (entries.isEmpty()) {
            TextView none = Ui.text(this, "暂无记录。网页申请摄像头、麦克风或定位时会在这里询问，可选择空白授权。",
                    12, Ui.ROLE_MUTED);
            none.setLineSpacing(0f, 1.15f);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            nlp.topMargin = Ui.dp(this, 4);
            logBox.addView(none, nlp);
        } else {
            int show = Math.min(entries.size(), 6);
            for (int i = 0; i < show; i++) {
                PrivacyPolicy.Entry e = entries.get(i);
                TextView line = Ui.text(this, "● " + PrivacyPolicy.decisionLabel(e.decision) + " · "
                        + (e.label.isEmpty() ? PrivacyPolicy.typeLabel(e.type) : e.label) + " · "
                        + pol.hostOf(e.origin) + " · " + PrivacyPolicy.fmtTime(e.time), 12, Ui.ROLE_MUTED);
                line.setSingleLine(true);
                line.setEllipsize(TextUtils.TruncateAt.END);
                logBox.addView(line, new LinearLayout.LayoutParams(MATCH, WRAP));
            }
            if (entries.size() > show) {
                logBox.addView(Ui.text(this, "…等共 " + entries.size() + " 条", 12, Ui.ROLE_MUTED));
            }
            GlassButton clearLog = GlassKit.flatButton(this, "清空授权记录", Ui.ROLE_MUTED);
            LinearLayout.LayoutParams cll = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 40));
            cll.topMargin = Ui.dp(this, 6);
            clearLog.setOnClickListener(v -> {
                pol.clearEntries();
                requestRebuild();
            });
            logBox.addView(clearLog, cll);
        }
        g5.addView(Sheets.rowPad(this, logBox));

        GlassButton wipe = GlassKit.flatButton(this, "清除全部浏览数据", Ui.ROLE_DANGER);
        wipe.setOnClickListener(v -> confirmWipe());
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 44));
        wlp.topMargin = Ui.dp(this, 2);
        wlp.bottomMargin = Ui.dp(this, 6);
        g5.addView(wipe, wlp);
        Sheets.addGroup(content, this, g5);

        TextView privacyNote = Ui.text(this, pol.summary()
                + "\n\n说明：本应用没有服务器与代理，无法隐藏公网 IP；以上措施是在浏览器能力范围内屏蔽可被网页读取的设备信息与真实地址。",
                11, Ui.ROLE_MUTED);
        privacyNote.setLineSpacing(0f, 1.2f);
        privacyNote.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 8));
        content.addView(privacyNote, new LinearLayout.LayoutParams(MATCH, WRAP));

        // ------------------------------------------------ 关于
        content.addView(Sheets.section(this, "关于"));
        TextView about = Ui.text(this, "MyBrowser " + appVersion()
                + "\nChromium 内核 · " + webViewVersion()
                + "\n界面：LiquidGlass for Android（QWEA0，MIT）", 12, Ui.ROLE_MUTED);
        about.setGravity(Gravity.CENTER);
        about.setLineSpacing(0f, 1.25f);
        about.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        content.addView(about, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    // ================================================================ 小组件

    private void addSwatch(LinearLayout row, String label, int color) {
        LinearLayout col = Ui.col(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        View sw = new View(this);
        sw.setBackground(Ui.roundRect(color, Ui.dp(this, 12),
                MonetEngine.withAlpha(0xFF808080, 0.45f), 1f));
        col.addView(sw, new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 30)));
        TextView tv = Ui.text(this, label, 11, Ui.ROLE_MUTED);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = Ui.dp(this, 4);
        col.addView(tv, lp);
        row.addView(col);
    }

    private android.graphics.drawable.GradientDrawable dotDrawable(int color, boolean selected, MonetPalette p) {
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        gd.setColor(color);
        if (selected) {
            gd.setStroke(Ui.dp(this, 3), p.onSurface);
        } else {
            gd.setStroke(Ui.dp(this, 1), MonetEngine.withAlpha(p.onSurfaceVariant, 0.45f));
        }
        return gd;
    }

    private View sourceRow(int iconRes, String title, String sub, boolean selected, Runnable onClick) {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10));
        row.setClickable(true);
        ImageView icon = Ui.icon(this, iconRes, selected ? Ui.ROLE_ACCENT : Ui.ROLE_MUTED);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        LinearLayout col = Ui.col(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = Ui.dp(this, 12);
        col.setLayoutParams(clp);
        col.addView(Ui.text(this, title, 15, Ui.ROLE_TEXT));
        if (sub != null && !sub.isEmpty()) {
            TextView st = Ui.text(this, sub, 12, selected ? Ui.ROLE_ACCENT : Ui.ROLE_MUTED);
            st.setLineSpacing(0f, 1.1f);
            col.addView(st);
        }
        row.addView(col);
        if (selected) {
            ImageView ck = Ui.icon(this, R.drawable.ic_check, Ui.ROLE_ACCENT);
            row.addView(ck, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        }
        row.setContentDescription(title + (selected ? "，当前使用" : ""));
        if (onClick != null) row.setOnClickListener(v -> onClick.run());
        return row;
    }

    // ================================================================ 选图 / 清除数据

    private void pickColorImage() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_IMAGE);
        } catch (Throwable t) {
            toast("无法打开相册");
        }
    }

    private void pickPhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_PHOTO);
        } catch (Throwable t) {
            toast("无法打开相册");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (requestCode == REQ_PICK_IMAGE) {
            toast("正在从图片取色…");
            new Thread(() -> {
                Bitmap bmp = ImageUtils.decodeUri(getApplicationContext(), uri, 512);
                final int seed = bmp == null ? 0 : ImageUtils.seed(bmp);
                if (bmp != null) bmp.recycle();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (seed != 0) {
                        tm.setImageSeed(seed);
                        toast("已从图片取色 " + MonetEngine.hex(seed));
                    } else {
                        toast("图片读取失败");
                    }
                    requestRebuild();
                });
            }, "mybrowser-color-pick").start();
        } else if (requestCode == REQ_PICK_PHOTO) {
            toast("正在设置照片底页…");
            tm.setPhotoAsync(uri, () -> {
                if (isFinishing() || isDestroyed()) return;
                toast("照片底页已更新");
                requestRebuild();
            });
        }
    }

    private void confirmWipe() {
        GlassDialog.show(this, overlay, bg, "清除全部浏览数据？",
                "将清除 Cookie、本地存储、缓存、历史记录与表单数据。",
                new String[]{"清除", "取消"},
                new int[]{Ui.ROLE_DANGER, Ui.ROLE_TEXT},
                true, 1, idx -> {
                    if (idx == 0) {
                        PrivacyPolicy.wipeWebData(this, null);
                        toast("已清除全部浏览数据");
                    }
                });
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.5beta4";
        }
    }

    private String webViewVersion() {
        try {
            String ua = android.webkit.WebSettings.getDefaultUserAgent(this);
            Matcher m = Pattern.compile("Chrome/([\\d.]+)").matcher(ua);
            if (m.find()) return "Chrome " + m.group(1);
            return "系统 WebView";
        } catch (Throwable t) {
            return "系统 WebView";
        }
    }
}
