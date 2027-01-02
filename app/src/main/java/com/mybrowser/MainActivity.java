package com.mybrowser;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.WebSettings;
import android.widget.FrameLayout;

import com.mybrowser.core.AccountManager;
import com.mybrowser.core.BarSettings;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.DownloadStore;
import com.mybrowser.core.EngineStore;
import com.mybrowser.core.HistoryStore;
import com.mybrowser.core.HomeSettings;
import com.mybrowser.core.ImageUtils;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.Prefs;
import com.mybrowser.core.SearchEngine;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.player.VideoPlayerActivity;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.ui.BackgroundLayer;
import com.mybrowser.ui.DownloadsContent;
import com.mybrowser.ui.GlassDialog;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.ui.HistoryContent;
import com.mybrowser.ui.HomeView;
import com.mybrowser.ui.Morph;
import com.mybrowser.ui.Sheets;
import com.mybrowser.ui.SheetBackdrop;
import com.mybrowser.ui.SheetHost;
import com.mybrowser.ui.Ui;
import com.mybrowser.ui.WebPageView;
import com.mybrowser.web.SecureWebView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 唯一 Activity：首页 / 浏览页两种状态 + 底部玻璃面板 + 授权对话框。
 * 页面结构：BackgroundLayer（最底）→ contentLayer（HomeView / WebPageView）→ overlay（面板与对话框）。
 */
public class MainActivity extends Activity implements ThemeManager.Listener, ThemeManager.GlassListener, HomeView.Listener, WebPageView.Listener {

    private static final int REQ_PICK_PHOTO = 1001;
    private static final int REQ_PERMS = 1002;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    /** 最多同时保留的网页标签数（每个标签独立 WebView，进程尽量都保留，避免从首页再次搜索时覆盖旧页面）。 */
    private static final int MAX_TABS = 8;

    private ThemeManager theme;
    private BackgroundLayer bg;
    /** 工具箱面板的独立玻璃底（兜底；正常默认采样当前网页呈现液态玻璃） */
    private SheetBackdrop sheetBackdrop;
    private FrameLayout root, under, contentLayer, overlay;
    private HomeView home;
    /** 当前活动的网页标签（兼容原有单页逻辑） */
    private WebPageView webPage;
    /** 所有网页标签：切换时保留各自页面与滚动位置，可同时加载/在后台保留 */
    private final List<WebPageView> tabs = new ArrayList<>();
    private int activeTab = -1;
    private SheetHost sheetHost;

    private EngineStore engines;
    private SearchEngine engine;
    private AccountManager account;
    private HomeSettings homeSettings;
    private HistoryStore history;
    private String storeScope = "";
    private BookmarkStore bookmarks;
    private DownloadStore downloads;
    private PrivacyPolicy privacy;

    /** 上次浏览的网页地址，用于首页底栏“返回上一页” */
    private String lastUrl = null;
    private int topInset, bottomInset, sheetBottomInset;
    private long lastBackAt = 0;
    /** 是否处于前台：设置页里的滑块 / 配色改动时，后台的主界面只记脏标记，回前台再统一刷新。 */
    private boolean resumed;
    /** 私密（无痕）浏览会话：不记录历史 / 搜索，退出会话时清除本次数据。 */
    private boolean privateMode;
    /** 上次应用隐私策略 / 地址栏设置的签名：从设置页返回未改动时跳过遍历所有标签重设 WebSettings。 */
    private String lastPolicySig, lastBarSig;
    private boolean pendingThemeApply;
    private boolean pendingGlassRefresh;

    // 待处理的网页授权
    private PermissionRequest pendingPermission;
    private GeolocationPermissions.Callback pendingGeo;
    private String pendingGeoOrigin;
    private Runnable pendingPermsGrant;
    private Runnable pendingPermsDeny;

    // ================================================================ 生命周期

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        theme = ThemeManager.get(this);
        theme.addListener(this);
        theme.addGlassListener(this);

        privacy = new PrivacyPolicy(this);
        engines = new EngineStore(new Prefs(this, "search"));
        engine = engines.current();
        account = new AccountManager(this);
        homeSettings = new HomeSettings(this);
        bookmarks = new BookmarkStore(this, account.scope());
        history = new HistoryStore(this, account.scope());
        storeScope = account.scope();
        downloads = new DownloadStore(this);

        setupWindow();

        root = new FrameLayout(this);
        root.setClipChildren(false);

        // under：只包含背景与页面内容的底层容器，作为弹层/对话框玻璃的背景采样源
        under = new FrameLayout(this);
        under.setClipChildren(false);
        root.addView(under, new FrameLayout.LayoutParams(MATCH, MATCH));

        bg = new BackgroundLayer(this);
        under.addView(bg, new FrameLayout.LayoutParams(MATCH, MATCH));

        // 独立玻璃底：只在网页工具箱不跟随底片时临时显示，被上层页面内容遮住，不影响首页 / 网页显示
        sheetBackdrop = new SheetBackdrop(this);
        sheetBackdrop.setVisibility(View.GONE);
        under.addView(sheetBackdrop, new FrameLayout.LayoutParams(MATCH, MATCH));

        contentLayer = new FrameLayout(this);
        contentLayer.setClipChildren(false);
        under.addView(contentLayer, new FrameLayout.LayoutParams(MATCH, MATCH));

        home = new HomeView(this, this);
        home.bindBackdrop(bg);
        home.setEngine(engine);
        refreshHome();
        contentLayer.addView(home, new FrameLayout.LayoutParams(MATCH, MATCH));
        home.post(home::playIntro);

        overlay = new FrameLayout(this);
        overlay.setClipChildren(false);
        root.addView(overlay, new FrameLayout.LayoutParams(MATCH, MATCH));
        sheetHost = new SheetHost(this, overlay, under);

        setContentView(root);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, sysBottom, imeBottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                top = bars.top;
                sysBottom = bars.bottom;
                imeBottom = ime.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                sysBottom = insets.getSystemWindowInsetBottom();
                imeBottom = 0;
            }
            applyInsets(top, Math.max(0, sysBottom), Math.max(sysBottom, imeBottom));
            return insets;
        });

        registerBackCallback();

        applyTheme();
        Ui.disableFocusHighlight(root);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            String u = intent.getData().toString();
            if (u.startsWith("http://") || u.startsWith("https://")) {
                openUrl(u);
                return;
            }
        }
        // 自定义首页网址：启动时直接打开
        if (homeSettings != null && homeSettings.hasCustomHome()) openUrl(homeSettings.homeUrl());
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

    private void applyInsets(int top, int sysBottom, int sheetBottom) {
        // 软键盘收起时让搜索框失焦，顺带收起搜索框下方展开的最近搜索建议
        if (sheetBottomInset > bottomInset && sheetBottom <= sysBottom && home != null) {
            home.hideSuggest();
        }
        if (top == topInset && sysBottom == bottomInset && sheetBottom == sheetBottomInset) return;
        topInset = top;
        bottomInset = sysBottom;
        sheetBottomInset = sheetBottom;
        // 首页与浏览页只按系统栏避让，不跟随软键盘上移：
        // 否则首页底部的“常用网站”框会被键盘顶上来、盖住搜索框
        home.setInsets(top, sysBottom);
        if (webPage != null) webPage.setInsets(top, sysBottom);
        // 底部面板里有输入框，需要抬起避开键盘
        sheetHost.setInsets(top, sheetBottom);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        theme.onConfigurationChanged();
        // 屏幕旋转后重新计算与屏幕高度相关的布局
        home.setInsets(topInset, bottomInset);
        if (webPage != null) webPage.setInsets(topInset, bottomInset);
        root.requestApplyInsets();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // 回到前台时恢复所有标签的 WebView（后台标签不重新加载，切回时保持原页面）
        for (WebPageView p : tabs) {
            try {
                p.web().onResume();
            } catch (Throwable ignored) {
            }
        }
        if (webPage != null && webPage.getVisibility() == View.VISIBLE) {
            webPage.onTabShown();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        // 在二级页面里改过主题 / 玻璃参数：回到主界面时再补一次刷新，避免后台空转
        if (pendingThemeApply && root != null) {
            pendingThemeApply = false;
            pendingGlassRefresh = false;
            applyTheme();
        } else if (pendingGlassRefresh && root != null) {
            pendingGlassRefresh = false;
            GlassKit.refreshGlassParams(root);
        }
        // 从设置 / 账户二级界面返回：同步账号作用域、搜索引擎、首页设置、隐私策略与地址栏样式
        syncAccountAndStores();
        if (engines != null && home != null) {
            engine = engines.current();
            home.setEngine(engine);
        }
        refreshHome();
        // 只有隐私策略 / 地址栏设置真的变化时才遍历全部标签重设 WebSettings 并请求重新布局，
        // 普通返回主界面不再做无谓的整树刷新，切换与滚动更顺
        if (privacy != null) privacy.reload();
        String policySig = privacySignature();
        if (!policySig.equals(lastPolicySig)) {
            lastPolicySig = policySig;
            onPolicyChanged();
        }
        String barSig = barSignature();
        if (!barSig.equals(lastBarSig)) {
            lastBarSig = barSig;
            applyBarSettings();
        }
        if (webPage != null) webPage.refreshBarMode();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        for (WebPageView p : tabs) {
            try {
                p.web().onPause();
            } catch (Throwable ignored) {
            }
        }
        // 隐私模式 / 无痕浏览：离开应用即清除 Cookie / 缓存 / 本地存储
        if ((privacy.ephemeral || privateMode) && !isChangingConfigurations()) {
            PrivacyPolicy.wipeWebData(this, webPage == null ? null : webPage.web());
        }
    }

    @Override
    protected void onDestroy() {
        theme.removeListener(this);
        theme.removeGlassListener(this);
        GlassDialog.closeAll();
        if (sheetHost != null && sheetHost.isShowing()) sheetHost.dismiss();
        for (WebPageView p : tabs) {
            try {
                p.web().destroy();
            } catch (Throwable ignored) {
            }
        }
        tabs.clear();
        webPage = null;
        activeTab = -1;
        super.onDestroy();
    }

    // ================================================================ 返回键（含 Android 14+ 可预见性返回动画）

    private View backTarget;
    private boolean backActive;

    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT >= 34) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new android.window.OnBackAnimationCallback() {
                        @Override
                        public void onBackStarted(android.window.BackEvent e) {
                            backTarget = currentBackTarget();
                            backActive = backTarget != null;
                        }

                        @Override
                        public void onBackProgressed(android.window.BackEvent e) {
                            if (!backActive || backTarget == null) return;
                            float p = Math.max(0f, Math.min(1f, e.getProgress()));
                            float s = 1f - 0.10f * p;
                            backTarget.setScaleX(s);
                            backTarget.setScaleY(s);
                            float dx = e.getTouchX() - backTarget.getWidth() / 2f;
                            backTarget.setTranslationX(dx * 0.06f * p);
                            if (isSheetOrDialogTarget(backTarget)) {
                                backTarget.setTranslationY(Ui.dp(MainActivity.this, 26) * p);
                            } else if (backTarget == webPage) {
                                backTarget.setAlpha(1f - 0.28f * p);
                            }
                        }

                        @Override
                        public void onBackCancelled() {
                            cancelPredictiveBack();
                        }

                        @Override
                        public void onBackInvoked() {
                            View t = backTarget;
                            backActive = false;
                            backTarget = null;
                            if (t != null) {
                                t.setScaleX(1f);
                                t.setScaleY(1f);
                                t.setTranslationX(0f);
                                t.setTranslationY(0f);
                                t.setAlpha(1f);
                            }
                            handleBack();
                        }
                    });
        } else if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
    }

    /** 可预见性返回手势作用在当前最上层：对话框卡片 → 底部面板 → 浏览页。 */
    private View currentBackTarget() {
        if (GlassDialog.isShowing()) {
            View c = GlassDialog.cardView();
            if (c != null) return c;
        }
        if (sheetHost != null && sheetHost.isShowing()) {
            View p = sheetHost.panelView();
            if (p != null) return p;
        }
        if (webPage != null && webPage.getVisibility() == View.VISIBLE) return webPage;
        return null;
    }

    private boolean isSheetOrDialogTarget(View v) {
        if (v == null) return false;
        if (v == GlassDialog.cardView()) return true;
        return sheetHost != null && v == sheetHost.panelView();
    }

    private void cancelPredictiveBack() {
        final View t = backTarget;
        backActive = false;
        backTarget = null;
        if (t == null) return;
        t.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).alpha(1f)
                .setDuration(220).setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBack();
    }

    private void handleBack() {
        if (GlassDialog.handleBack()) return;
        if (sheetHost.isShowing()) {
            sheetHost.dismiss();
            return;
        }
        if (webPage != null && webPage.getVisibility() == View.VISIBLE) {
            SecureWebView w = webPage.web();
            if (w.canGoBack()) {
                w.goBack();
                return;
            }
            goHome();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackAt < 2000) {
            super.onBackPressed();
        } else {
            lastBackAt = now;
            toast("再按一次退出 MyBrowser");
        }
    }

    // ================================================================ 主题

    @Override
    public void onThemeChanged() {
        if (isFinishing() || isDestroyed()) return;
        if (!resumed) {
            pendingThemeApply = true;
            return;
        }
        applyTheme();
    }

    /**
     * 仅玻璃参数变化：只刷新玻璃控件，不重算首页、不碰 WebView、不重新着色文字。
     * 主界面在后台（例如正在设置页拖动模糊 / 折射滑块）时直接跳过，回到前台再补刷新。
     */
    @Override
    public void onGlassChanged() {
        if (isFinishing() || isDestroyed() || root == null) return;
        if (!resumed) {
            pendingGlassRefresh = true;
            return;
        }
        GlassKit.refreshGlassParams(root);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        Morph.trackTouch(this, ev);
        return super.dispatchTouchEvent(ev);
    }

    public void applyTheme() {
        MonetPalette p = theme.palette();
        bg.setPalette(p);
        bg.setPhoto(theme.photo());
        if (sheetBackdrop != null) sheetBackdrop.setPalette(p);
        boolean dark = theme.isDark();

        // 状态栏 / 导航栏图标深浅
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

        refreshHome();
        for (WebPageView page : tabs) page.applyThemeColors();
        GlassKit.refreshTheme(root);
        Ui.disableFocusHighlight(root);
        root.invalidate();
    }

    // ================================================================ 账号 / 首页 / 网址栏同步

    /** 登录 / 退出后切换收藏与历史的作用域；登录时把游客数据与云端快照合并进账号。 */
    private void syncAccountAndStores() {
        if (account == null) account = new AccountManager(this);
        String newScope = account.scope();
        if (newScope.equals(storeScope)) return;
        boolean loggingIn = storeScope.isEmpty() && !newScope.isEmpty();
        String guestMarks = null, guestHist = null;
        if (loggingIn) {
            guestMarks = bookmarks.exportJson();
            guestHist = history.exportJson();
        }
        bookmarks.switchScope(newScope);
        history.switchScope(newScope);
        if (loggingIn) {
            if (guestMarks != null) bookmarks.mergeJson(guestMarks);
            if (guestHist != null) history.mergeJson(guestHist);
            account.pullCloud(bookmarks, history);
        }
        storeScope = newScope;
    }

    /** 按自定义首页设置刷新首页模块、常用网站（自定义快捷网站 + 收藏）与最近搜索。 */
    public void refreshHome() {
        if (home == null) return;
        if (homeSettings == null) homeSettings = new HomeSettings(this);
        homeSettings.load();
        home.applySettings(homeSettings);
        home.setPrivateMode(privateMode);
        home.setAccountState(account != null && account.isLoggedIn());
        List<HomeView.Site> sites = new ArrayList<>();
        for (HomeSettings.Site s : homeSettings.sites()) sites.add(new HomeView.Site(s.title, s.url));
        if (bookmarks != null) {
            for (BookmarkStore.Item it : bookmarks.all()) {
                boolean dup = false;
                for (HomeView.Site s : sites) {
                    if (s.url.equals(it.url)) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) sites.add(new HomeView.Site(it.title, it.url));
            }
        }
        home.refreshSites(sites);
        if (history != null) {
            home.refreshRecent(privateMode ? java.util.Collections.emptyList() : history.recentSearches(5));
        }
    }

    private String privacySignature() {
        if (privacy == null) return "";
        return (privacy.ephemeral ? '1' : '0') + "" + (privacy.blockWebRtc ? '1' : '0')
                + (privacy.genericUa ? '1' : '0') + (privacy.dnt ? '1' : '0')
                + (privacy.allowCookie ? '1' : '0') + (privacy.javascript ? '1' : '0');
    }

    private String barSignature() {
        return BarSettings.widthPct(this) + "|" + BarSettings.heightDp(this) + "|"
                + (BarSettings.showRefresh(this) ? '1' : '0') + "|" + WebPageView.barMode(this);
    }

    private void applyBarSettings() {
        for (WebPageView p : tabs) p.applyBarStyle();
    }

    // ================================================================ 公共访问

    public ThemeManager theme() {
        return theme;
    }

    public BookmarkStore bookmarks() {
        return bookmarks;
    }

    public HistoryStore history() {
        return history;
    }

    public AccountManager account() {
        return account;
    }

    public HomeSettings homeSettings() {
        return homeSettings;
    }

    public EngineStore engines() {
        return engines;
    }

    public SearchEngine engine() {
        return engine;
    }

    public DownloadStore downloads() {
        return downloads;
    }

    public PrivacyPolicy privacy() {
        return privacy;
    }

    /** 当前网页的 SecureWebView；还没打开过网页时为 null。 */
    public SecureWebView web() {
        return webPage == null ? null : webPage.web();
    }

    /** 当前活动标签之外的其他标签的 WebView（隐私清理用）。 */
    public List<SecureWebView> allWebViews() {
        List<SecureWebView> out = new ArrayList<>();
        for (WebPageView p : tabs) out.add(p.web());
        return out;
    }

    public void toast(String msg) {
        if (msg == null || isFinishing()) return;
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    public String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.5beta5";
        }
    }

    public String webViewVersion() {
        try {
            String ua = WebSettings.getDefaultUserAgent(this);
            Matcher m = Pattern.compile("Chrome/([\\d.]+)").matcher(ua);
            if (m.find()) return "Chrome " + m.group(1);
            return "系统 WebView";
        } catch (Throwable t) {
            return "系统 WebView";
        }
    }

    // ================================================================ 首页回调

    @Override
    public void onSearch(String text) {
        submitInput(text);
    }

    @Override
    public void onOpenSettings() {
        openSettings();
    }

    @Override
    public void onOpenBookmark(String url) {
        openUrl(url);
    }

    @Override
    public void onOpenAccount() {
        openAccount();
    }

    @Override
    public void onOpenToolbox() {
        openAddressSheet();
    }

    @Override
    public void onOpenPrivate() {
        togglePrivateMode();
    }

    @Override
    public void onOpenRecentSearch(String query) {
        submitInput(query);
    }

    @Override
    public void onClearRecentSearch() {
        if (history != null) history.clearSearches();
        refreshHome();
        toast("已清空最近搜索");
    }

    /** 跳转网页 / 回首页 / 开关面板时收起软键盘并清掉输入焦点，避免键盘停在网页上方。 */
    public void hideKeyboard() {
        Ui.hideKeyboard(getWindow().getDecorView());
        if (home != null) home.hideSuggest();
    }

    /** 把输入解析为网址或搜索词并打开；搜索词会记入搜索记录。 */
    public void submitInput(String text) {
        String url = SearchEngine.resolve(text, engine);
        if (url == null) {
            toast("已拦截不安全的链接");
            return;
        }
        if (!privateMode && SearchEngine.isSearchText(text) && history != null) {
            history.recordSearch(text.trim());
            if (home != null) home.refreshRecent(history.recentSearches(5));
        }
        openUrl(url);
    }

    // ================================================================ 浏览

    public void openUrl(String url) {
        if (url == null) return;
        // 直接输入 / 打开的媒体地址：交给浏览器自有播放器，而不是在 WebView 里显示黑屏
        if (VideoUrls.looksLikeVideo(url) && VideoUrls.isPlayable(url)) {
            openVideo(url, null, null, null, 0);
            return;
        }
        hideKeyboard();
        boolean fromHome = home != null && home.getVisibility() == View.VISIBLE;
        // 从首页再次搜索 / 点网站时，如果已有标签正在显示真实网页，则新建标签保留原页面，
        // 不再复用当前标签的 WebView（否则原标签的进程和页面会被新网址顶掉）。
        if (fromHome && webPage != null && tabs.contains(webPage)) {
            String cur = null;
            try {
                cur = webPage.web().getUrl();
            } catch (Throwable ignored) {
            }
            boolean hasPage = cur != null && !cur.isEmpty() && !"about:blank".equals(cur);
            if (hasPage) {
                openUrlInNewTab(url);
                return;
            }
        }
        ensureWebPage();
        final WebPageView page = webPage;
        theme.setSiteSeed(null);
        boolean wasHome = home.getVisibility() == View.VISIBLE;
        // 递增页面序列号：作废仍在进行的“回首页”动画，避免它在新页面显示后又把网页隐藏
        final int seq = ++pageSeq;
        Morph.cancel(home);
        home.animate().cancel();
        home.setVisibility(View.GONE);
        for (WebPageView p : tabs) {
            if (p != page) p.setVisibility(View.GONE);
        }
        // 浏览页每次显示前取消旧动画并复位变换，再重置显示状态
        Morph.cancel(page);
        page.animate().cancel();
        page.setVisibility(View.VISIBLE);
        page.setAlpha(1f);
        page.setScaleX(1f);
        page.setScaleY(1f);
        page.setTranslationX(0f);
        home.clearInput();
        lastUrl = url;
        page.resetBar();
        page.updateAddress(url);
        page.setProgress(10);
        // 若应用曾退到后台（onStop 会暂停全部 WebView），再次访问前必须恢复，否则不会加载新网址
        try {
            page.web().onResume();
        } catch (Throwable ignored) {
        }
        page.web().load(url);
        updateTabChrome();
        if (wasHome && seq == pageSeq) animatePageEnter();
    }

    /** 首页 → 浏览页：仿 iOS 水滴 Q 弹放大淡入，带轻微横向舒展，衔接更自然。 */
    private void animatePageEnter() {
        if (webPage == null) return;
        Morph.enter(webPage, 0.86f, 340);
    }

    private void ensureWebPage() {
        if (webPage != null && tabs.contains(webPage)) return;
        if (tabs.isEmpty()) {
            WebPageView page = createTab();
            webPage = page;
            activeTab = 0;
        } else {
            activeTab = Math.max(0, Math.min(activeTab < 0 ? 0 : activeTab, tabs.size() - 1));
            webPage = tabs.get(activeTab);
        }
        updateTabChrome();
    }

    /** 创建一个新的网页标签（不立即显示）：每个标签拥有独立的 WebView、地址胶囊与回调。 */
    private WebPageView createTab() {
        return createTab(privateMode);
    }

    private WebPageView createTab(boolean privateTab) {
        final WebPageView[] holder = new WebPageView[1];
        SecureWebView.Listener wl = newWebListener(holder);
        WebPageView.Listener pl = new WebPageView.Listener() {
            @Override
            public void onOpenAddressSheet() {
                if (holder[0] == webPage) openAddressSheet();
            }

            @Override
            public void onRefresh() {
                if (holder[0] == webPage) reload();
            }

            @Override
            public void onSwitchTab() {
                if (holder[0] == webPage) switchToNextTab();
            }
        };
        WebPageView page = new WebPageView(this, privacy, wl, pl);
        page.setPrivate(privateTab);
        holder[0] = page;
        page.setInsets(topInset, bottomInset);
        page.setVisibility(View.GONE);
        tabs.add(page);
        contentLayer.addView(page, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
        updateTabChrome();
        return page;
    }

    /** 双/多线程标签：在新标签页中打开网址，原标签保留在后台可随时切回。 */
    public void openUrlInNewTab(String url) {
        if (url == null) return;
        hideKeyboard();
        ensureWebPage();
        if (tabs.size() >= MAX_TABS) {
            // 达到上限时回收最早的非活动标签
            for (int i = 0; i < tabs.size(); i++) {
                if (tabs.get(i) != webPage) {
                    destroyPage(i);
                    break;
                }
            }
        }
        WebPageView old = webPage;
        if (old != null) {
            Morph.cancel(old);
            old.animate().cancel();
            old.setVisibility(View.GONE);
            // 不调用 onPause()：后台标签继续保留 WebView 运行状态，切回或加载新网址时不会卡住
        }
        WebPageView page = createTab();
        webPage = page;
        activeTab = tabs.indexOf(page);
        final int seq = ++pageSeq;
        boolean wasHome = home.getVisibility() == View.VISIBLE;
        Morph.cancel(home);
        home.animate().cancel();
        home.setVisibility(View.GONE);
        page.setVisibility(View.VISIBLE);
        page.setAlpha(1f);
        page.setScaleX(1f);
        page.setScaleY(1f);
        page.setTranslationX(0f);
        home.clearInput();
        lastUrl = url;
        theme.setSiteSeed(null);
        page.resetBar();
        page.updateAddress(url);
        page.setProgress(10);
        try {
            page.web().onResume();
        } catch (Throwable ignored) {
        }
        page.web().load(url);
        page.onTabShown();
        updateTabChrome();
        if (wasHome && seq == pageSeq) animatePageEnter();
    }

    /** 新建一个标签并立刻打开工具箱，方便输入新网址；新标签页直接显示首页，不停在空白页。 */
    public void newTabAndOpenSheet() {
        hideKeyboard();
        // 配置了自定义主页：新标签直接打开自定义主页
        if (homeSettings != null && homeSettings.hasCustomHome()) {
            openUrlInNewTab(homeSettings.homeUrl());
            openAddressSheet();
            return;
        }
        openUrlInNewTab("about:blank");
        // 不等待空白页淡出，立即切回内置首页并隐藏所有网页视图
        ++pageSeq;
        for (WebPageView p : tabs) {
            Morph.cancel(p);
            p.animate().cancel();
            p.setVisibility(View.GONE);
        }
        Morph.cancel(home);
        home.animate().cancel();
        home.setVisibility(View.VISIBLE);
        home.setAlpha(1f);
        home.setScaleX(1f);
        home.setScaleY(1f);
        home.hideSuggest();
        home.clearInput();
        theme.setSiteSeed(null);
        refreshHome();
        openAddressSheet();
    }

    /** 切换标签后只有活动页显示，其余页面保持 GONE 并在后台保留状态。 */
    public void switchTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        WebPageView target = tabs.get(index);
        if (target == webPage) {
            activeTab = index;
            return;
        }
        WebPageView old = webPage;
        int oldIndex = activeTab;
        if (old != null) {
            Morph.cancel(old);
            old.animate().cancel();
            old.setVisibility(View.GONE);
            // 不暂停旧标签的 WebView：它保留渲染进程与页面状态，随时可以无刷新切回
        }
        webPage = target;
        activeTab = index;
        // 标签左右切换：沿切换方向轻轻滑入 + 弹簧缩放，落定前有一次 Q 弹回弹
        float dir = (oldIndex >= 0 && index < oldIndex) ? -1f : 1f;
        Morph.enterFrom(target, 0.88f, dir * Ui.dp(this, 26), 320);
        // 切回后台标签时恢复并强制重绘，避免“切过去白屏，点刷新才加载”
        target.onTabShown();
        String u = target.web().getUrl();
        if (u != null && !u.isEmpty()) {
            target.updateAddress(u);
            lastUrl = u;
        } else {
            lastUrl = null;
        }
        theme.setSiteSeed(null);
        target.refreshChrome();
        updateTabChrome();
    }

    /** 胶囊上的标签按钮：切到下一个标签。 */
    public void switchToNextTab() {
        if (tabs.size() < 2) return;
        int next = (activeTab + 1) % tabs.size();
        switchTab(next);
    }

    /** 关闭指定标签；若关闭的是当前页则切到相邻标签，全部关闭后回到首页。 */
    public void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        WebPageView page = tabs.get(index);
        boolean wasActive = page == webPage;
        boolean wasPrivate = page.isPrivate();
        destroyPage(index);
        if (wasPrivate && privateMode && !hasPrivateTab()) {
            // 无痕标签全部关闭：自动结束无痕会话并清除本次无痕数据
            exitPrivateMode();
            return;
        }
        if (wasActive) {
            if (tabs.isEmpty()) {
                webPage = null;
                activeTab = -1;
                goHome();
            } else {
                int next = Math.max(0, Math.min(index, tabs.size() - 1));
                activeTab = next;
                webPage = null;
                switchTab(next);
            }
        } else if (activeTab >= tabs.size()) {
            activeTab = tabs.size() - 1;
        }
        updateTabChrome();
    }

    private void destroyPage(int index) {
        if (index < 0 || index >= tabs.size()) return;
        WebPageView page = tabs.remove(index);
        Morph.cancel(page);
        try {
            page.web().stopLoading();
            page.web().destroy();
        } catch (Throwable ignored) {
        }
        if (page.getParent() != null) contentLayer.removeView(page);
        if (page == webPage) {
            webPage = null;
            activeTab = -1;
        } else if (activeTab > index) {
            activeTab--;
        }
        updateTabChrome();
    }

    private void updateTabChrome() {
        boolean multi = tabs.size() > 1;
        for (WebPageView p : tabs) p.setTabSwitchVisible(multi);
    }

    public int tabCount() {
        return tabs.size();
    }

    public int activeTabIndex() {
        return activeTab;
    }

    public String tabTitle(int index) {
        if (index < 0 || index >= tabs.size()) return "";
        WebPageView p = tabs.get(index);
        String t = p.web().getTitle();
        if (t != null && !t.trim().isEmpty()) return t.trim();
        String u = p.web().getUrl();
        if (u == null || u.isEmpty() || "about:blank".equals(u)) return "新标签页";
        return HistoryStore.hostOf(u);
    }

    public String tabUrl(int index) {
        if (index < 0 || index >= tabs.size()) return "";
        String u = tabs.get(index).web().getUrl();
        return u == null ? "" : u;
    }

    // ================================================================ 私密（无痕）浏览

    public boolean isPrivateMode() {
        return privateMode;
    }

    public boolean tabIsPrivate(int index) {
        return index >= 0 && index < tabs.size() && tabs.get(index).isPrivate();
    }

    private boolean hasPrivateTab() {
        for (WebPageView p : tabs) {
            if (p.isPrivate()) return true;
        }
        return false;
    }

    public void togglePrivateMode() {
        if (privateMode) exitPrivateMode();
        else enterPrivateMode();
    }

    /** 进入私密（无痕）浏览：新建一个隐藏的无痕标签并回到首页等待输入。 */
    public void enterPrivateMode() {
        if (privateMode) return;
        privateMode = true;
        hideKeyboard();
        if (sheetHost != null && sheetHost.isShowing()) sheetHost.dismiss();
        ++pageSeq;
        Morph.cancel(home);
        home.animate().cancel();
        for (WebPageView p : tabs) {
            Morph.cancel(p);
            p.animate().cancel();
            p.setVisibility(View.GONE);
        }
        home.setVisibility(View.VISIBLE);
        home.setAlpha(1f);
        home.setScaleX(1f);
        home.setScaleY(1f);
        home.hideSuggest();
        home.clearInput();
        // 预先建好无痕标签：随后从首页搜索 / 输入网址会直接在这个无痕标签里打开，
        // 不会复用普通标签，也不会写入浏览记录与搜索记录。
        WebPageView page = createTab(true);
        webPage = page;
        activeTab = tabs.indexOf(page);
        lastUrl = null;
        theme.setSiteSeed(null);
        home.setPrivateMode(true);
        refreshHome();
        updateTabChrome();
        Morph.enter(home, 0.88f, 300);
        toast("已进入无痕浏览：不保存历史，退出时清除数据");
    }

    /** 退出私密（无痕）浏览：关闭全部无痕标签并清除 Cookie / 缓存 / 本地存储 / 历史。 */
    public void exitPrivateMode() {
        if (!privateMode) return;
        privateMode = false;
        hideKeyboard();
        if (sheetHost != null && sheetHost.isShowing()) sheetHost.dismiss();
        ++pageSeq;
        WebPageView firstPrivate = null;
        for (WebPageView p : tabs) {
            if (p.isPrivate()) {
                firstPrivate = p;
                break;
            }
        }
        PrivacyPolicy.wipeWebData(this, firstPrivate == null ? null : firstPrivate.web());
        for (int i = tabs.size() - 1; i >= 0; i--) {
            if (tabs.get(i).isPrivate()) destroyPage(i);
        }
        lastUrl = null;
        home.setPrivateMode(false);
        if (webPage == null) {
            if (!tabs.isEmpty()) {
                activeTab = 0;
                home.setVisibility(View.GONE);
                switchTab(0);
            } else {
                activeTab = -1;
                goHome();
            }
        }
        refreshHome();
        updateTabChrome();
        toast("已退出无痕浏览，已清除无痕数据");
    }

    /** 页面切换序列号：回首页动画结束时只有序列号未变（期间没有打开新页面）才隐藏浏览页。 */
    private int pageSeq;

    public void goHome() {
        hideKeyboard();
        // 自定义主页网址：主页按钮 / 启动时优先打开自定义网址（当前不在该网址时）
        if (homeSettings != null && homeSettings.hasCustomHome()) {
            String cur = webPage != null && webPage.getVisibility() == View.VISIBLE ? webPage.web().getUrl() : null;
            if (cur == null || !cur.equals(homeSettings.homeUrl())) {
                if (sheetHost.isShowing()) sheetHost.dismiss();
                openUrl(homeSettings.homeUrl());
                return;
            }
        }
        if (sheetHost.isShowing()) sheetHost.dismiss();
        final int seq = ++pageSeq;
        if (webPage != null) {
            final WebPageView leaving = webPage;
            Morph.exit(leaving, 0.90f, 220, () -> {
                if (seq == pageSeq && webPage == leaving
                        && home.getVisibility() == View.VISIBLE) {
                    leaving.setVisibility(View.GONE);
                }
            });
            // 不暂停 WebView：回首页后原标签仍在后台保留，重新切回或继续加载都不会卡住
        }
        boolean wasHome = home.getVisibility() == View.VISIBLE;
        if (!wasHome) {
            // 回首页时不要自动展开最近搜索建议（需要点击搜索框才展开）
            home.hideSuggest();
            Morph.enter(home, 0.86f, 320);
        } else {
            home.setVisibility(View.VISIBLE);
        }
        theme.setSiteSeed(null);
        refreshHome();
    }

    /** 当前浏览页视图（供设置页“地址栏自动收起”即时生效）。 */
    public WebPageView webPage() {
        return webPage;
    }

    public void goBack() {
        if (webPage != null) {
            SecureWebView w = webPage.web();
            if (w.canGoBack()) w.goBack();
        }
    }

    public void goForward() {
        if (webPage != null) {
            SecureWebView w = webPage.web();
            if (w.canGoForward()) w.goForward();
        }
    }

    public void reload() {
        if (webPage != null) webPage.web().reload();
    }

    @Override
    public void onOpenAddressSheet() {
        openAddressSheet();
    }

    @Override
    public void onRefresh() {
        reload();
    }

    @Override
    public void onSwitchTab() {
        switchToNextTab();
    }

    public void toggleBookmark() {
        SecureWebView w = web();
        if (w == null) return;
        String url = w.getUrl();
        if (url == null || url.isEmpty() || "about:blank".equals(url)) {
            toast("当前页面无法收藏");
            return;
        }
        String title = w.getTitle();
        if (title == null || title.trim().isEmpty()) title = url;
        boolean now = bookmarks.toggle(title, url);
        toast(now ? "已收藏：" + title : "已取消收藏");
    }

    public void shareCurrent() {
        SecureWebView w = web();
        if (w == null) return;
        String url = w.getUrl();
        if (url == null || url.isEmpty()) return;
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, w.getTitle());
        send.putExtra(Intent.EXTRA_TEXT, url);
        try {
            startActivity(Intent.createChooser(send, "分享链接"));
        } catch (Throwable t) {
            toast("没有可用的分享应用");
        }
    }

    public void selectEngine(SearchEngine e) {
        if (e == null) return;
        engines.select(e);
        engine = e;
        home.setEngine(e);
        toast("已切换为 " + e.name);
    }

    public void onEngineChanged() {
        engine = engines.current();
        home.setEngine(engine);
    }

    public void onPolicyChanged() {
        for (WebPageView p : tabs) {
            try {
                p.web().applyPolicy();
            } catch (Throwable ignored) {
            }
        }
    }

    public void recreateWebPage() {
        if (webPage != null) recreateWebPage(webPage);
    }

    private void recreateWebPage(WebPageView page) {
        int idx = tabs.indexOf(page);
        if (idx < 0) return;
        boolean wasActive = page == webPage;
        boolean wasPrivate = page.isPrivate();
        String url = page.web().getUrl();
        if (url == null || url.isEmpty()) url = lastUrl;
        try {
            page.web().destroy();
        } catch (Throwable ignored) {
        }
        if (page.getParent() != null) contentLayer.removeView(page);
        tabs.remove(idx);
        if (wasActive) {
            webPage = null;
            activeTab = -1;
        }
        WebPageView np = createTab(wasPrivate);
        tabs.remove(np);
        tabs.add(Math.min(idx, tabs.size()), np);
        if (wasActive) {
            activeTab = tabs.indexOf(np);
            webPage = np;
            if (url != null) {
                openUrl(url);
            } else {
                goHome();
            }
        } else {
            np.setVisibility(View.GONE);
            if (url != null) {
                np.updateAddress(url);
                try {
                    np.web().load(url);
                } catch (Throwable ignored) {
                }
            }
            updateTabChrome();
        }
    }

    // ================================================================ 面板

    private void showSheet(View content, Runnable onDismiss) {
        // 打开面板前收起键盘并清除搜索框焦点，避免光标/输入框透在玻璃面板后面
        hideKeyboard();
        // 访问页上打开工具面板时先隐藏底部胶囊，面板玻璃后面就不会透出它
        final boolean hideChrome = webPage != null && webPage.getVisibility() == View.VISIBLE;
        // 先记住被点击的来源按钮（底部胶囊稍后会被隐藏），面板会从它的位置与形状展开
        View morphSource = Morph.recentSource(overlay, 1400);
        if (hideChrome) webPage.setChromeHidden(true);
        // 工具箱玻璃的采样源：
        //   跟随底片 → 采样背景层（透出照片底片 / 主题底色）；
        //   默认     → 采样当前网页（与地址胶囊同一来源），面板像液态玻璃一样折射 / 模糊网页内容；
        //   没有网页时退回独立主题玻璃底。
        View backdrop = hideChrome ? bg : under;
        if (hideChrome) {
            if (theme.sheetFollowBackdrop()) {
                backdrop = bg;
            } else if (webPage != null) {
                backdrop = webPage;
            } else if (sheetBackdrop != null) {
                sheetBackdrop.setPalette(theme.palette());
                sheetBackdrop.setVisibility(View.VISIBLE);
                backdrop = sheetBackdrop;
            }
        }
        sheetHost.show(content, () -> {
            if (hideChrome && sheetBackdrop != null) sheetBackdrop.setVisibility(View.GONE);
            if (hideChrome && webPage != null) webPage.setChromeHidden(false);
            if (onDismiss != null) onDismiss.run();
        }, backdrop, morphSource);
        Ui.disableFocusHighlight(content);
    }

    public void dismissSheet() {
        hideKeyboard();
        sheetHost.dismiss();
    }

    /** 打开独立的设置二级界面。 */
    public void openSettings() {
        if (sheetHost != null && sheetHost.isShowing()) sheetHost.dismiss();
        startFromSource(new Intent(this, SettingsActivity.class));
    }

    /** 从被点击的按钮位置放大展开二级页面（更接近组件自身变形，而不是整页侧滑弹入）。 */
    private void startFromSource(Intent intent) {
        View src = Morph.recentSource(getWindow().getDecorView(), 1500);
        try {
            if (src != null && src.getWidth() > 0 && src.getHeight() > 0) {
                ActivityOptions opts = ActivityOptions.makeScaleUpAnimation(src, 0, 0,
                        src.getWidth(), src.getHeight());
                startActivity(intent, opts.toBundle());
                overridePendingTransition(0, 0);
            } else {
                startActivity(intent);
                overridePendingTransition(R.anim.droplet_in, R.anim.droplet_fade_out);
            }
        } catch (Throwable t) {
            try {
                startActivity(intent);
            } catch (Throwable ignored) {
            }
        }
    }

    public void reopenSettings() {
        openSettings();
    }

    public void openBookmarks() {
        showSheet(Sheets.bookmarks(this), null);
    }

    public void reopenBookmarks() {
        showSheet(Sheets.bookmarks(this), null);
    }

    public void openEngines() {
        showSheet(Sheets.engines(this), null);
    }

    public void openAddressSheet() {
        showSheet(Sheets.address(this), null);
    }

    public void reopenAddressSheet() {
        showSheet(Sheets.address(this), null);
    }

    /** 标签页列表（切换 / 关闭 / 新建）。 */
    public void openTabs() {
        showSheet(Sheets.tabs(this), null);
    }

    public void reopenTabs() {
        showSheet(Sheets.tabs(this), null);
    }

    /** 访问记录与搜索记录面板。 */
    public void openHistory() {
        showSheet(new HistoryContent(this), null);
    }

    public void reopenHistory() {
        showSheet(new HistoryContent(this), null);
    }

    /** 账户二级界面（登录 / 注册 / 同步）。 */
    public void openAccount() {
        if (sheetHost != null && sheetHost.isShowing()) sheetHost.dismiss();
        startFromSource(new Intent(this, AccountActivity.class));
    }

    public void openDownloads() {
        DownloadsContent dc = new DownloadsContent(this);
        showSheet(dc, dc::stop);
        dc.start();
    }

    // ================================================================ 视频播放器

    /** 工具箱「视频」：扫描当前网页里的视频，交给浏览器自有播放器（多个时先弹出列表选择）。 */
    public void openVideoPlayer() {
        if (webPage == null || web() == null) {
            toast("当前没有打开的网页");
            return;
        }
        final SecureWebView w = web();
        final String pageUrl = w.getUrl() == null ? "" : w.getUrl();
        final String pageTitle = w.getTitle();
        w.scanVideos(value -> {
            if (isFinishing() || isDestroyed()) return;
            List<VideoUrls.Video> dom = VideoUrls.parseScan(value);
            // DOM 里的 currentSrc 是 blob:（MSE）时拿不到真实地址；
            // 合并网页请求嗅探到的 m3u8 / mpd / mp4，这些可以直接交给播放器
            List<VideoUrls.Video> merged = VideoUrls.merge(dom, w.sniffedUrls(), pageTitle);
            if (merged.isEmpty()) {
                toast("当前页面未检测到视频");
                return;
            }
            List<VideoUrls.Video> playable = new ArrayList<>();
            for (VideoUrls.Video v : merged) {
                if (v.playable()) playable.add(v);
            }
            if (playable.isEmpty()) {
                toast("该视频为网页内嵌流媒体（MSE），未嗅探到可播放的流地址");
                return;
            }
            if (playable.size() == 1) {
                VideoUrls.Video v = playable.get(0);
                openVideo(v.src, v.title, pageTitle, pageUrl, v.currentMs, v.mime);
            } else {
                showSheet(Sheets.videoList(this, playable, pageUrl), null);
            }
        });
    }

    /** 用浏览器内置的视频播放器打开地址（支持从指定播放位置继续）。 */
    public void openVideo(String url, String title, String pageTitle, String referer, long startMs) {
        openVideo(url, title, pageTitle, referer, startMs, "");
    }

    /** 带 MIME 提示的打开（嗅探到的流地址可借此直接选择 HLS / DASH 播放源）。 */
    public void openVideo(String url, String title, String pageTitle, String referer, long startMs, String mime) {
        if (url == null || url.isEmpty()) return;
        if (!VideoUrls.isPlayable(url)) {
            toast("该视频暂不支持独立播放器播放");
            return;
        }
        hideKeyboard();
        String t = VideoUrls.displayTitle(title, url, pageTitle);
        try {
            startFromSource(VideoPlayerActivity.intent(this, url, t, referer, startMs, mime));
        } catch (Throwable t2) {
            toast("无法打开视频播放器");
        }
    }

    // ================================================================ 照片与清除数据

    public void pickPhoto() {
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
        if (requestCode == REQ_PICK_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            toast("正在设置照片底页…");
            theme.setPhotoAsync(uri, null);
        }
    }

    public void confirmWipe() {
        GlassDialog.show(this, overlay, bg, "清除全部浏览数据？",
                "将清除 Cookie、本地存储、缓存、历史记录与表单数据。",
                new String[]{"清除", "取消"},
                new int[]{Ui.ROLE_DANGER, Ui.ROLE_TEXT},
                true, 1, idx -> {
                    if (idx == 0) {
                        PrivacyPolicy.wipeWebData(this, web());
                        if (history != null) history.clearAll();
                        refreshHome();
                        toast("已清除全部浏览数据");
                    }
                });
    }

    // ================================================================ 下载

    private void confirmDownload(final String url, final String userAgent,
                                 String contentDisposition, String mime) {
        final String name = URLUtil.guessFileName(url, contentDisposition, mime);
        String host = "";
        try {
            Uri u = Uri.parse(url);
            if (u.getHost() != null) host = u.getHost();
        } catch (Exception ignored) {
        }
        String msg = "文件：" + name + (host.isEmpty() ? "" : "\n来源：" + host) + "\n\n文件会保存到应用的下载目录，可在“下载管理”中查看。";
        GlassDialog.show(this, overlay, bg, "下载文件？", msg,
                new String[]{"下载", "取消"},
                new int[]{Ui.ROLE_ACCENT, Ui.ROLE_TEXT},
                true, 1, idx -> {
                    if (idx == 0) {
                        String cookie = null;
                        if (privacy.allowCookie) {
                            try {
                                cookie = CookieManager.getInstance().getCookie(url);
                            } catch (Throwable ignored) {
                            }
                        }
                        DownloadStore.Item it = downloads.enqueue(url, name, mime, userAgent, cookie);
                        if (it != null) {
                            toast("已开始下载：" + it.name);
                        } else {
                            toast("下载失败：无法加入下载队列");
                        }
                    }
                });
    }

    /**
     * 点击下载完成的文件：先弹出跳转窗口确认，再通过系统打开 / 安装。
     * 以前直接跳转时 file:// 在 Android 7+ 会抛异常，或缺少可处理的 Intent 而毫无反应。
     */
    public void openDownload(final DownloadStore.Item it) {
        if (it == null) return;
        if (!DownloadStore.ST_SUCCESS.equals(it.status)) {
            toast("下载尚未完成");
            return;
        }
        final boolean apk = downloads.isApk(it);
        StringBuilder msg = new StringBuilder();
        msg.append("文件名：").append(it.name);
        if (it.total > 0) msg.append("\n大小：").append(DownloadStore.prettySize(it.total));
        if (apk) {
            String label = downloads.apkLabel(it);
            if (label != null) msg.append("\n应用：").append(label);
            msg.append("\n\n点击“安装”将打开系统安装界面。若系统提示需要允许安装未知应用，按提示开启后返回再试一次。");
        } else {
            String mime = downloads.mimeOf(it);
            if (!"*/*".equals(mime)) msg.append("\n类型：").append(mime);
            msg.append("\n\n点击“打开”将交给系统中的其它应用打开此文件。");
        }
        GlassDialog.show(this, overlay, bg, apk ? "安装下载的应用" : "打开下载的文件", msg.toString(),
                new String[]{apk ? "安装" : "打开", "取消"},
                new int[]{Ui.ROLE_ACCENT, Ui.ROLE_TEXT}, true, 1, idx -> {
                    if (idx == 0) launchDownload(it, apk);
                });
    }

    private void launchDownload(final DownloadStore.Item it, boolean apk) {
        if (apk && Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
                toast("请允许本应用安装未知应用，返回后再点一次安装");
            } catch (Throwable t) {
                toast("请在系统设置中允许安装未知应用");
            }
            return;
        }
        final Intent i = downloads.openIntent(it);
        if (i == null) {
            toast("无法打开：文件可能已被删除");
            return;
        }
        try {
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(Intent.createChooser(i, apk ? "选择安装器" : "选择打开方式"));
            } catch (Throwable t2) {
                toast("没有可打开此类文件的应用");
            }
        }
    }

    // ================================================================ 网页回调

    /** 为每个标签页创建独立的 WebView 回调：只让当前活动标签驱动地址栏 / 主题取色 / 授权弹窗。 */
    private SecureWebView.Listener newWebListener(final WebPageView[] holder) {
        return new SecureWebView.Listener() {
            private WebPageView page() {
                return holder[0];
            }

            private boolean active() {
                return holder[0] != null && holder[0] == webPage;
            }

            @Override
            public void onPageStarted(String url) {
                WebPageView page = page();
                if (page == null) return;
                if (url != null) page.updateAddress(url);
                if (active()) {
                    theme.setSiteSeed(null);
                    if (url != null) lastUrl = url;
                }
            }

            @Override
            public void onPageFinished(String url, String title) {
                WebPageView page = page();
                if (page == null) return;
                if (url != null) page.updateAddress(url);
                page.refreshChrome();
                if (!page.isPrivate() && url != null
                        && (url.startsWith("http://") || url.startsWith("https://")) && history != null) {
                    history.recordVisit(title, url);
                    if (active() && home != null) {
                        // 活跃标签访问完成后，同步刷新首页的最近访问（如果首页正显示）
                        if (home.getVisibility() == View.VISIBLE) refreshHome();
                    }
                }
                if (active()) {
                    if (url != null) lastUrl = url;
                }
            }

            @Override
            public void onTitle(String title) {
                WebPageView page = page();
                if (page == null || title == null || title.trim().isEmpty()) return;
                String u = null;
                try {
                    u = page.web().getUrl();
                } catch (Throwable ignored) {
                }
                // 有些站点标题晚于 onPageFinished 才返回：补记一次（按 URL 去重并更新标题）；无痕标签不记录
                if (!page.isPrivate() && u != null
                        && (u.startsWith("http://") || u.startsWith("https://")) && history != null) {
                    history.recordVisit(title, u);
                }
            }

            @Override
            public void onProgress(int progress) {
                WebPageView page = page();
                if (page != null) page.setProgress(progress);
            }

            @Override
            public void onFavicon(Bitmap icon) {
                if (!active() || icon == null) return;
                if (theme.monetEnabled() && theme.siteColorEnabled()) {
                    int seed = ImageUtils.seed(icon);
                    theme.setSiteSeed(seed);
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (active()) askWebPermission(request);
                else {
                    try {
                        request.deny();
                    } catch (Throwable ignored) {
                    }
                }
            }

            @Override
            public void onGeoRequest(String origin, GeolocationPermissions.Callback callback) {
                if (active()) askGeo(origin, callback);
                else {
                    try {
                        callback.invoke(origin, false, false);
                    } catch (Throwable ignored) {
                    }
                }
            }

            @Override
            public void onDownload(String url, String userAgent, String contentDisposition, String mime, String contentLength) {
                if (active()) confirmDownload(url, userAgent, contentDisposition, mime);
            }

            @Override
            public void onLoadError(String url, String description) {
                WebPageView page = page();
                if (page != null) page.setProgress(100);
                if (active()) {
                    toast("页面加载失败：" + (description == null || description.isEmpty() ? "网络错误" : description));
                }
            }

            @Override
            public void onSslError(String url, String description) {
                if (active()) toast("已阻止不安全的连接：" + description);
            }

            @Override
            public void onBlocked(String detail) {
                if (active()) toast(detail);
            }

            @Override
            public void onRendererGone() {
                WebPageView page = page();
                if (page != null) recreateWebPage(page);
            }

            @Override
            public void onVideoRequest(String url) {
                if (!active()) return;
                String ref = null;
                try {
                    ref = page() == null ? null : page().web().getUrl();
                } catch (Throwable ignored) {
                }
                openVideo(url, null, null, ref, 0);
            }

            @Override
            public void onVideoFullscreen(String url, String title, long positionMs) {
                if (!active()) return;
                if (!VideoUrls.isPlayable(url)) {
                    toast("该视频为网页内嵌流媒体（MSE），暂不支持独立播放器");
                    return;
                }
                String ref = null;
                try {
                    ref = page() == null ? null : page().web().getUrl();
                } catch (Throwable ignored) {
                }
                openVideo(url, title, null, ref, positionMs);
            }
        };
    }

    // ================================================================ 网页授权（含空白授权）

    private void askWebPermission(final PermissionRequest request) {
        if (request == null) return;
        final String origin = request.getOrigin() == null ? "" : request.getOrigin().toString();
        final String host = privacy.hostOf(origin);
        final String[] resources = request.getResources();
        if (resources == null || resources.length == 0) {
            request.deny();
            return;
        }

        final List<String> ask = new ArrayList<>();
        for (String r : resources) {
            if (!privacy.isBlank(origin, PrivacyPolicy.typeOfWebResource(r))) ask.add(r);
        }
        if (ask.isEmpty()) {
            request.deny();
            toast("已按空白授权拒绝 " + host + " 的请求");
            return;
        }

        if (pendingPermission != null) {
            try {
                pendingPermission.deny();
            } catch (Throwable ignored) {
            }
        }
        pendingPermission = request;

        final StringBuilder label = new StringBuilder();
        for (String r : resources) {
            String l = PrivacyPolicy.labelOfWebResource(r);
            if (label.length() > 0) label.append("、");
            label.append(l);
        }
        String msg = "网站 " + (host.isEmpty() ? origin : host) + " 请求使用：" + label
                + "\n\n「仅本次允许」只在这次授权，下次会再次询问；\n「空白授权」将拒绝全部请求，并记住以后自动拒绝该站点。";
        GlassDialog.show(this, overlay, bg, "网页权限请求", msg,
                new String[]{"仅本次允许", "空白授权（推荐）", "关闭并拒绝"},
                new int[]{Ui.ROLE_ACCENT, Ui.ROLE_TEXT, Ui.ROLE_MUTED},
                false, -1, idx -> {
                    PermissionRequest r = pendingPermission;
                    pendingPermission = null;
                    if (r == null) return;
                    if (idx == 0) {
                        grantWebResources(r, origin, resources, ask);
                    } else if (idx == 1) {
                        for (String res : resources) {
                            String type = PrivacyPolicy.typeOfWebResource(res);
                            privacy.remember(origin, type, PrivacyPolicy.typeLabel(type), PrivacyPolicy.DECISION_BLANK);
                        }
                        r.deny();
                        toast("已空白授权：拒绝 " + host + " 的全部请求");
                    } else {
                        r.deny();
                    }
                });
    }

    private void grantWebResources(final PermissionRequest request, final String origin,
                                   final String[] all, final List<String> ask) {
        boolean camera = false, mic = false;
        for (String res : ask) {
            String type = PrivacyPolicy.typeOfWebResource(res);
            if (PrivacyPolicy.TYPE_CAMERA.equals(type)) camera = true;
            if (PrivacyPolicy.TYPE_MIC.equals(type)) mic = true;
        }
        final List<String> needed = new ArrayList<>();
        if (camera && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (mic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        final Runnable doGrant = () -> {
            for (String res : ask) {
                String type = PrivacyPolicy.typeOfWebResource(res);
                privacy.remember(origin, type, PrivacyPolicy.typeLabel(type), PrivacyPolicy.DECISION_ONCE);
            }
            try {
                request.grant(ask.toArray(new String[0]));
            } catch (Throwable t) {
                request.deny();
            }
            toast("已允许本次请求");
        };
        if (needed.isEmpty()) {
            doGrant.run();
            return;
        }
        pendingPermsGrant = doGrant;
        pendingPermsDeny = () -> {
            try {
                request.deny();
            } catch (Throwable ignored) {
            }
            toast("系统未授予权限，已拒绝本次请求");
        };
        requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
    }

    private void askGeo(final String origin, final GeolocationPermissions.Callback callback) {
        if (origin == null) {
            callback.invoke(null, false, false);
            return;
        }
        final String host = privacy.hostOf(origin);
        if (privacy.isBlank(origin, PrivacyPolicy.TYPE_LOCATION)) {
            callback.invoke(origin, false, false);
            toast("已按空白授权拒绝 " + host + " 的定位请求");
            return;
        }
        if (pendingGeo != null) {
            try {
                pendingGeo.invoke(pendingGeoOrigin, false, false);
            } catch (Throwable ignored) {
            }
        }
        pendingGeo = callback;
        pendingGeoOrigin = origin;
        String msg = "网站 " + host + " 想要获取你的当前位置。\n\n「仅本次允许」只在这次授权；\n「空白授权」将拒绝并记住以后自动拒绝该站点。";
        GlassDialog.show(this, overlay, bg, "定位权限请求", msg,
                new String[]{"仅本次允许", "空白授权（推荐）", "关闭并拒绝"},
                new int[]{Ui.ROLE_ACCENT, Ui.ROLE_TEXT, Ui.ROLE_MUTED},
                false, -1, idx -> {
                    GeolocationPermissions.Callback cb = pendingGeo;
                    String o = pendingGeoOrigin;
                    pendingGeo = null;
                    pendingGeoOrigin = null;
                    if (cb == null) return;
                    if (idx == 0) {
                        grantGeo(o, cb);
                    } else if (idx == 1) {
                        privacy.remember(o, PrivacyPolicy.TYPE_LOCATION, "定位", PrivacyPolicy.DECISION_BLANK);
                        cb.invoke(o, false, false);
                        toast("已空白授权：拒绝 " + host + " 的定位请求");
                    } else {
                        cb.invoke(o, false, false);
                    }
                });
    }

    private void grantGeo(final String origin, final GeolocationPermissions.Callback callback) {
        final List<String> needed = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        final Runnable doGrant = () -> {
            privacy.remember(origin, PrivacyPolicy.TYPE_LOCATION, "定位", PrivacyPolicy.DECISION_ONCE);
            callback.invoke(origin, true, false);
            toast("已允许本次定位");
        };
        if (needed.isEmpty()) {
            doGrant.run();
            return;
        }
        pendingPermsGrant = doGrant;
        pendingPermsDeny = () -> {
            callback.invoke(origin, false, false);
            toast("系统未授予定位权限，已拒绝本次请求");
        };
        requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMS) return;
        boolean all = grantResults.length > 0;
        for (int g : grantResults) if (g != PackageManager.PERMISSION_GRANTED) all = false;
        final Runnable ok = pendingPermsGrant;
        final Runnable no = pendingPermsDeny;
        pendingPermsGrant = null;
        pendingPermsDeny = null;
        if (all && ok != null) ok.run();
        else if (no != null) no.run();
    }
}
