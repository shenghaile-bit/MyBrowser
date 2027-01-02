package com.mybrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mybrowser.core.AccountManager;
import com.mybrowser.core.BarSettings;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.DownloadProvider;
import com.mybrowser.core.DownloadStore;
import com.mybrowser.core.EngineStore;
import com.mybrowser.core.HistoryStore;
import com.mybrowser.core.HomeSettings;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.Prefs;
import com.mybrowser.core.SearchEngine;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.core.ThemedContext;
import com.example.liquidglass.BlurMethod;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.ui.BackgroundLayer;
import com.mybrowser.ui.GlassButton;
import com.mybrowser.ui.GlassDialog;
import com.mybrowser.ui.GlassSurface;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.ui.HomeView;
import com.mybrowser.ui.Sheets;
import com.mybrowser.ui.ProgressCurve;
import com.mybrowser.ui.Ui;
import com.mybrowser.ui.WebPageView;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.player.VideoPlayerActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.robolectric.Shadows.shadowOf;

/**
 * Robolectric 冒烟测试：在没有模拟器的情况下真实启动 Activity、构建首页 / 面板 / 主题切换，
 * 主要用来发现布局参数、空指针一类会导致启动即崩溃的问题。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SmokeTest {

    private ActivityController<MainActivity> controller;
    private MainActivity act;

    @Before
    public void setUp() {
        GlassKit.setBlurOverrideForTesting(BlurMethod.BOX_BLUR);
        controller = Robolectric.buildActivity(MainActivity.class);
        act = controller.setup().get();
        idle();
        layout();
    }

    private void idle() {
        ShadowLooper.idleMainLooper();
    }

    private void layout() {
        View decor = act.getWindow().getDecorView();
        int ws = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
        int hs = View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY);
        decor.measure(ws, hs);
        decor.layout(0, 0, 1080, 2340);
        idle();
    }

    private static <T extends View> T find(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                T r = find(g.getChildAt(i), type);
                if (r != null) return r;
            }
        }
        return null;
    }

    private View overlay() {
        // root 的最后一个子节点是 overlay（底层 under 容器之上一层）
        ViewGroup content = (ViewGroup) act.findViewById(android.R.id.content);
        ViewGroup root = (ViewGroup) content.getChildAt(0);
        return root.getChildAt(root.getChildCount() - 1);
    }

    private int overlayChildren() {
        return ((ViewGroup) overlay()).getChildCount();
    }

    @Test
    public void home_isBuiltAndThemeApplied() {
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull("首页应已创建", home);
        assertEquals(View.VISIBLE, home.getVisibility());
        BackgroundLayer bg = find(act.getWindow().getDecorView(), BackgroundLayer.class);
        assertNotNull("背景层应已创建", bg);
        assertNotNull(act.theme().palette());
    }

    @Test
    public void search_opensWebPage_thenHomeAgain() {
        act.submitInput("example.com");
        idle();
        layout();
        assertNotNull("WebPageView 应已创建", act.web());
        WebPageView page = find(act.getWindow().getDecorView(), WebPageView.class);
        assertNotNull(page);
        assertEquals(View.VISIBLE, page.getVisibility());
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertEquals(View.GONE, home.getVisibility());

        act.shareCurrent(); // 不应抛异常
        act.toggleBookmark();
        assertTrue("收藏后应有记录", act.bookmarks().size() >= 1);

        act.openAddressSheet();
        idle();
        layout();
        assertTrue("地址面板应显示", overlayChildren() >= 2);
        act.dismissSheet();
        idle();

        act.goBack();
        act.reload();
        act.goHome();
        idle();
        ShadowLooper.idleMainLooper(600, java.util.concurrent.TimeUnit.MILLISECONDS);
        layout();
        assertEquals(View.VISIBLE, home.getVisibility());
        assertEquals(View.GONE, page.getVisibility());
    }

    @Test
    public void navigatingToPage_hidesSoftKeyboardAndClearsInputFocus() {
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        EditText input = home.searchInput();
        InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        input.requestFocus();
        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        idle();
        assertTrue("测试前提：软键盘应处于弹出状态", shadowOf(imm).isSoftInputVisible());

        input.setText("example.com");
        act.submitInput("example.com");
        idle();
        assertFalse("跳转网页后软键盘应自动收起", shadowOf(imm).isSoftInputVisible());
        assertFalse("跳转后首页输入框不应继续持有焦点", input.isFocused());
        assertFalse("最近搜索建议应一并收起", home.isSuggestShowing());
        assertNotNull("应已打开网页", act.web());
    }

    @Test
    public void dismissingAddressSheet_hidesSoftKeyboard() {
        act.openAddressSheet();
        idle();
        layout();
        EditText sheetInput = find(overlay(), EditText.class);
        assertNotNull("地址面板里应有网址输入框", sheetInput);
        InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        sheetInput.requestFocus();
        imm.showSoftInput(sheetInput, InputMethodManager.SHOW_IMPLICIT);
        idle();
        assertTrue(shadowOf(imm).isSoftInputVisible());

        act.dismissSheet();
        idle();
        assertFalse("关闭工具箱 / 跳转网页后软键盘应自动收起", shadowOf(imm).isSoftInputVisible());
        assertFalse("面板输入框不应继续持有焦点", sheetInput.isFocused());
        assertEquals("面板应已关闭", 0, overlayChildren());
    }

    @Test
    public void sheets_openAndCloseWithoutCrash() {
        // 设置已改为独立二级界面：点击设置应启动 SettingsActivity，而不是弹底部面板
        act.openSettings();
        idle();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertNotNull("点击设置应启动独立的设置界面", started);
        assertEquals(SettingsActivity.class.getName(), started.getComponent().getClassName());

        act.openBookmarks();
        idle();
        layout();
        act.dismissSheet();
        idle();

        act.openDownloads();
        idle();
        layout();
        act.dismissSheet();
        idle();

        act.openEngines();
        idle();
        layout();
        assertTrue(overlayChildren() >= 2);
        act.dismissSheet();
        idle();
    }

    @Test
    public void theme_switchingAndGlassTuningNoCrash() {
        ThemeManager tm = act.theme();
        tm.setThemeMode(1);
        idle();
        assertFalse(tm.isDark());
        tm.setThemeMode(2);
        idle();
        assertTrue(tm.isDark());
        tm.setThemeMode(0);
        tm.setMonet(false);
        tm.setMonet(true);
        tm.setSiteColor(false);
        tm.setSiteColor(true);
        tm.setSiteSeed(0xFFE23B3B);
        idle();
        assertEquals(0xFFE23B3B, tm.effectiveSeed());
        tm.setSiteSeed(null);
        tm.setManualSeed(0xFF5B9BF7);
        assertEquals(0xFF5B9BF7, tm.effectiveSeed());
        tm.setManualSeed(null);
        tm.setSiteColor(false);
        tm.setSiteColor(true);
        tm.glass().material = 0.8f;
        tm.glass().refraction = 1.3f;
        tm.glass().radius = 34f;
        tm.glassChanged();
        idle();
        assertEquals(0.8f, tm.glass().material, 0.001f);
        tm.resetGlass();
        idle();
        assertEquals(0.45f, tm.glass().material, 0.001f);
    }

    @Test
    public void glassDialog_showsAndBackDismisses() {
        GlassDialog.show(act, (android.widget.FrameLayout) overlay(),
                find(act.getWindow().getDecorView(), BackgroundLayer.class),
                "标题", "内容", new String[]{"确定"}, new int[]{0}, true, 0, idx -> {
                });
        idle();
        layout();
        assertTrue(GlassDialog.isShowing());
        int before = overlayChildren();
        assertTrue("对话框应包含遮罩与卡片", before >= 2);
        assertTrue(GlassDialog.handleBack());
        idle();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertFalse(GlassDialog.isShowing());
    }

    @Test
    public void privacyPolicy_recordsBlankGrants() {
        PrivacyPolicy p = act.privacy();
        String origin = "https://example.com";
        assertFalse(p.isBlank(origin, PrivacyPolicy.TYPE_CAMERA));
        p.remember(origin, PrivacyPolicy.TYPE_CAMERA, "摄像头", PrivacyPolicy.DECISION_BLANK);
        assertTrue(p.isBlank(origin, PrivacyPolicy.TYPE_CAMERA));
        assertEquals(1, p.entries().size());
        assertEquals("example.com", p.hostOf(origin));
        p.forgetHost("example.com");
        assertFalse(p.isBlank(origin, PrivacyPolicy.TYPE_CAMERA));
        p.clearEntries();
        assertTrue(p.entries().isEmpty());
        assertTrue(p.summary().contains("WebRTC"));
        assertEquals(PrivacyPolicy.TYPE_CAMERA,
                PrivacyPolicy.typeOfWebResource(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE));
        assertEquals(PrivacyPolicy.TYPE_MIC,
                PrivacyPolicy.typeOfWebResource(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE));
        String ua = PrivacyPolicy.genericUserAgent(
                "Mozilla/5.0 (Linux; Android 14; SM-S918B Build/UP1A) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36");
        assertTrue(ua.contains("Android 10; K"));
        assertFalse(ua.contains("SM-S918B"));
    }

    @Test
    public void stores_work() {
        BookmarkStore b = act.bookmarks();
        b.clear();
        assertTrue(b.toggle("示例", "https://example.com"));
        assertTrue(b.contains("https://example.com"));
        assertFalse(b.toggle("示例", "https://example.com"));
        assertFalse(b.contains("https://example.com"));

        EngineStore es = act.engines();
        es.saveCustom("我的搜索", "search.example.org/q=%s");
        assertTrue(es.hasCustom());
        assertNotNull(es.custom());
        assertEquals("https://search.example.org/q=%s", es.custom().template);
        es.select(es.custom());
        assertEquals("custom", es.current().id);
        // 复原
        es.select(com.mybrowser.core.SearchEngine.GOOGLE);

        DownloadStore ds = act.downloads();
        assertNotNull(ds.all());
        assertEquals("1.0 MB", DownloadStore.prettySize(1024 * 1024));
        assertNull(ds.open(null));
    }

    @Test
    public void glassInsidePanels_isEmbedded() {
        act.openEngines();
        idle();
        layout();
        ViewGroup ov = (ViewGroup) overlay();
        GlassSurface panel = null;
        for (int i = 0; i < ov.getChildCount(); i++) {
            if (ov.getChildAt(i) instanceof GlassSurface) {
                panel = (GlassSurface) ov.getChildAt(i);
                break;
            }
        }
        assertNotNull("设置面板应已显示", panel);
        assertFalse("面板本身应使用真实玻璃采样", panel.isEmbedded());
        GlassButton inner = find(panel, GlassButton.class);
        assertNotNull("面板内应有玻璃按钮", inner);
        assertTrue("面板内的玻璃控件应走内嵌自绘，避免采样空背景发黑", inner.isEmbedded());
        act.dismissSheet();
        idle();
    }

    private static TextView findText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView r = findText(g.getChildAt(i), text);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static TextView findTextContaining(View root, String part) {
        if (root instanceof TextView) {
            CharSequence cs = ((TextView) root).getText();
            if (cs != null && cs.toString().contains(part)) return (TextView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView r = findTextContaining(g.getChildAt(i), part);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static int brightness(int c) {
        return ((c >> 16) & 0xFF) * 3 + ((c >> 8) & 0xFF) * 6 + (c & 0xFF);
    }

    @Test
    public void home_showsAppIcon_noTextLogo_andWebsiteShelf() {
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull(home);
        assertNull("2.0 首页不再显示 MB 文字标志", findText(home, "MB"));
        assertNull("不显示完整 MyBrowser 文字标题", findText(home, "MyBrowser"));
        assertNotNull("2.0 首页应使用应用图标（ImageView）", find(home, android.widget.ImageView.class));
        assertNull("搜索框前不再显示搜索引擎徽标", findText(home, "G"));
        assertNull("搜索框前不再显示搜索引擎徽标", findText(home, "百"));
        assertNotNull("底部应有常用网站框", findText(home, "常用网站"));
        // 左上角账户按钮与右上角设置按钮对称存在
        GlassButton accountBtn = findByDesc(home, "账户（未登录）");
        assertNotNull("左上角应有账户入口", accountBtn);
        GlassButton settingsBtn = findByDesc(home, "设置");
        assertNotNull("右上角应有设置入口", settingsBtn);
    }

    private static GlassButton findByDesc(View root, String desc) {
        if (root instanceof GlassButton && desc.contentEquals(String.valueOf(root.getContentDescription()))) {
            return (GlassButton) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                GlassButton r = findByDesc(g.getChildAt(i), desc);
                if (r != null) return r;
            }
        }
        return null;
    }

    @Test
    public void defaultTheme_isWhiteWithBlueAccent() {
        ThemeManager tm = act.theme();
        tm.setMonet(true);
        tm.setColorSource(ThemeManager.SOURCE_DEFAULT);
        tm.setManualSeed(null);
        tm.setSiteSeed(null);
        tm.setThemeMode(1);
        idle();
        MonetPalette light = tm.palette();
        float[] ph = MonetEngine.toHsl(light.primary);
        assertTrue("默认主色应为蓝色，hue=" + ph[0], ph[0] > 195 && ph[0] < 250);
        assertTrue("浅色表面应接近白色", brightness(light.surface) > 2000);
        int bg = BackgroundLayer.solidColor(MonetEngine.DEFAULT_SEED, false);
        float[] bh = MonetEngine.toHsl(bg);
        assertTrue("浅色背景应以白为主", brightness(bg) > 2000);
        assertTrue("背景应带一点蓝色调", bh[0] > 195 && bh[0] < 250 && bh[1] < 0.32f);
        int darkBg = BackgroundLayer.solidColor(MonetEngine.DEFAULT_SEED, true);
        assertTrue("深色背景应为深色", brightness(darkBg) < 250);
        tm.setThemeMode(0);
        idle();
    }

    @Test
    public void colorSources_workAndCanReset() {
        ThemeManager tm = act.theme();
        tm.setThemeMode(1);
        tm.setManualSeed(0xFF8A6BFF);
        assertEquals(Integer.valueOf(0xFF8A6BFF), tm.manualSeed());
        assertEquals(0xFF8A6BFF, tm.effectiveSeed());
        assertEquals("手动调色板", tm.seedSourceLabel());
        tm.setImageSeed(0xFF22B8B0);
        assertNull(tm.manualSeed());
        assertEquals(0xFF22B8B0, tm.effectiveSeed());
        assertEquals("自定义图片", tm.seedSourceLabel());
        assertTrue(tm.setColorSource(ThemeManager.SOURCE_DEFAULT));
        assertNull(tm.manualSeed());
        assertEquals(MonetEngine.DEFAULT_SEED, tm.effectiveSeed());
        assertEquals("蓝白（默认）", tm.seedSourceLabel());
        tm.setThemeMode(0);
        idle();
    }

    @Test
    public void webpage_barIsCompact_andDockableToSmallDot() {
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView page = find(act.getWindow().getDecorView(), WebPageView.class);
        assertNotNull(page);
        int density = (int) Math.max(1f, act.getResources().getDisplayMetrics().density);
        int w = page.addressPill().getWidth();
        int h = page.addressPill().getHeight();
        assertTrue("地址胶囊应比屏幕窄，w=" + w, w < act.getResources().getDisplayMetrics().widthPixels);
        assertTrue("地址胶囊应更矮，h=" + h, h <= Ui.dp(act, 44));
        assertTrue("胶囊应保持横向长于纵向", w > h * 3);
        page.setDocked(true);
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertTrue("双击后应吸附收起", page.isDocked());
        assertEquals(View.INVISIBLE, page.addressPill().getVisibility());
        page.setDocked(false);
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertFalse(page.isDocked());
        assertEquals(View.VISIBLE, page.addressPill().getVisibility());
        act.goHome();
        idle();
    }

    @Test
    public void canOpenAnotherSiteAfterReturningHome_withoutKillingOldTab() {
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView page = act.webPage();
        assertNotNull(page);
        assertEquals(1, act.tabCount());

        act.goHome();
        idle();
        // 返回首页后立刻点另一个网站：旧的回首页动画不能把新页面隐藏，
        // 同时不能再复用旧标签把原来的页面顶掉，应新开一个标签保留原页面
        act.openUrl("https://example.org");
        idle();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertEquals("首页应已隐藏", View.GONE, home.getVisibility());
        assertEquals("从首页打开新网址应新增标签，不覆盖原标签", 2, act.tabCount());
        WebPageView second = act.webPage();
        assertNotNull(second);
        assertTrue("应是新的网页标签", second != page);
        assertEquals("新页面应保持可见", View.VISIBLE, second.getVisibility());
        assertEquals("原标签仍保留在后台", View.GONE, page.getVisibility());
        assertEquals("https://example.org", shadowOf(second.web()).getLastLoadedUrl());

        // 再次回首页后通过常用网站打开收藏：同样新增标签，不杀掉之前的标签
        act.toggleBookmark();
        act.goHome();
        idle();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertEquals(View.VISIBLE, home.getVisibility());
        assertEquals(View.GONE, second.getVisibility());
        act.onOpenBookmark("https://example.org/book");
        idle();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertEquals("首页点收藏也应新开标签", 3, act.tabCount());
        WebPageView third = act.webPage();
        assertEquals("点收藏网站应显示新的浏览页", View.VISIBLE, third.getVisibility());
        assertEquals("https://example.org/book", shadowOf(third.web()).getLastLoadedUrl());
        assertEquals("之前的标签仍然保留", View.GONE, page.getVisibility());
        assertEquals(View.GONE, second.getVisibility());
    }

    @Test
    public void dockedDot_clickExpandsPill_withoutCrash() throws Exception {
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView page = find(act.getWindow().getDecorView(), WebPageView.class);
        assertNotNull(page);
        page.setDocked(true);
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertTrue(page.isDocked());
        java.lang.reflect.Field f = WebPageView.class.getDeclaredField("miniDot");
        f.setAccessible(true);
        View dot = (View) f.get(page);
        assertEquals(View.VISIBLE, dot.getVisibility());
        // 连点两下（双击圆球）应展开胶囊且不崩溃
        dot.performClick();
        idle();
        dot.performClick();
        idle();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertFalse(page.isDocked());
        assertEquals(View.VISIBLE, page.addressPill().getVisibility());
        assertEquals(View.INVISIBLE, dot.getVisibility());
    }

    private GlassSurface currentSheetPanel() throws Exception {
        java.lang.reflect.Field f = MainActivity.class.getDeclaredField("sheetHost");
        f.setAccessible(true);
        com.mybrowser.ui.SheetHost host = (com.mybrowser.ui.SheetHost) f.get(act);
        return host == null ? null : (GlassSurface) host.panelView();
    }

    @Test
    public void toolbox_samplesWebPageForRealGlass_byDefault_andCanFollowBackdrop() throws Exception {
        ThemeManager tm = act.theme();
        tm.setSheetFollowBackdrop(false);
        assertFalse("默认工具箱不跟随底片", tm.sheetFollowBackdrop());

        act.submitInput("example.com");
        idle();
        layout();

        act.openAddressSheet();
        idle();
        layout();
        GlassSurface panel = currentSheetPanel();
        assertNotNull("工具箱面板应显示", panel);
        assertNotNull("面板应绑定背景采样源", panel.getBackdropSource());
        assertTrue("默认应采样当前网页，呈现真实液态玻璃效果",
                panel.getBackdropSource() instanceof WebPageView);
        assertTrue("采样源应为当前活动标签", panel.getBackdropSource() == act.webPage());
        act.dismissSheet();
        idle();

        // 打开开关后，工具箱改为跟随底片（采样背景层）
        tm.setSheetFollowBackdrop(true);
        assertTrue(tm.sheetFollowBackdrop());
        act.openAddressSheet();
        idle();
        layout();
        GlassSurface panel2 = currentSheetPanel();
        assertNotNull(panel2);
        assertTrue("开启后应采样背景底片层",
                panel2.getBackdropSource() instanceof BackgroundLayer);

        act.dismissSheet();
        idle();
        java.lang.reflect.Field sf = MainActivity.class.getDeclaredField("sheetBackdrop");
        sf.setAccessible(true);
        View sb = (View) sf.get(act);
        assertEquals("独立玻璃兜底层不应显示", View.GONE, sb.getVisibility());

        tm.setSheetFollowBackdrop(false);
        act.goHome();
        idle();
    }

    @Test
    public void newTab_opensHomeInsteadOfBlankPage() {
        act.submitInput("example.com");
        idle();
        layout();
        assertEquals(1, act.tabCount());

        act.newTabAndOpenSheet();
        idle();
        layout();

        assertEquals("新建标签页应新增一个标签", 2, act.tabCount());
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull(home);
        assertEquals("新建标签页后应直接显示首页，而不是空白页", View.VISIBLE, home.getVisibility());
        WebPageView page = act.webPage();
        assertNotNull(page);
        assertEquals("新标签页的空白网页视图应隐藏", View.GONE, page.getVisibility());
        assertTrue("新建标签页应打开地址工具箱", overlayChildren() >= 2);
        act.dismissSheet();
        idle();
    }

    @Test
    public void multiTab_openSwitchClose_andCapsuleSwitchVisible() {
        act.submitInput("example.com");
        idle();
        layout();
        assertEquals(1, act.tabCount());
        WebPageView first = act.webPage();
        assertNotNull(first);
        assertFalse("只有一个标签时不显示胶囊切换按钮", first.isTabSwitchVisible());

        act.openUrlInNewTab("https://example.org");
        idle();
        layout();
        assertEquals(2, act.tabCount());
        WebPageView second = act.webPage();
        assertNotNull(second);
        assertTrue(second != first);
        assertEquals("https://example.org", shadowOf(second.web()).getLastLoadedUrl());
        assertEquals(View.VISIBLE, second.getVisibility());
        assertEquals("后台标签应隐藏但保留", View.GONE, first.getVisibility());
        assertTrue("多标签时胶囊显示切换按钮", second.isTabSwitchVisible());
        assertTrue(first.isTabSwitchVisible());

        // 胶囊切换按钮：切到下一个标签
        act.switchToNextTab();
        idle();
        layout();
        assertEquals(0, act.activeTabIndex());
        assertTrue(act.webPage() == first);
        assertEquals(View.VISIBLE, first.getVisibility());
        assertEquals(View.GONE, second.getVisibility());

        // 标签面板切换回第二个标签
        act.openTabs();
        idle();
        layout();
        act.dismissSheet();
        act.switchTab(1);
        idle();
        assertTrue(act.webPage() == second);

        // 关闭后台的第一个标签
        act.closeTab(0);
        idle();
        assertEquals(1, act.tabCount());
        assertFalse("只剩一个标签时隐藏切换按钮", second.isTabSwitchVisible());
        assertTrue(act.webPage() == second);

        // 关闭最后一个标签回到首页
        act.closeTab(0);
        idle();
        assertEquals(0, act.tabCount());
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertEquals(View.VISIBLE, home.getVisibility());
    }

    @Test
    public void switchingTabs_keepsBackgroundWebViewAlive() {
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView first = act.webPage();
        assertNotNull(first);

        act.openUrlInNewTab("https://example.org");
        idle();
        layout();
        WebPageView second = act.webPage();
        assertNotNull(second);
        assertTrue(second != first);
        assertFalse("新开标签时不应暂停旧标签的 WebView",
                shadowOf(first.web()).wasOnPauseCalled());

        // 切回旧标签：新标签保持运行，旧标签恢复并重绘（不重新加载）
        act.switchTab(0);
        idle();
        layout();
        assertTrue(act.webPage() == first);
        assertFalse("切换标签不应暂停新标签", shadowOf(second.web()).wasOnPauseCalled());
        assertTrue("切回旧标签时应恢复 WebView", shadowOf(first.web()).wasOnResumeCalled());
        assertEquals("https://example.com", shadowOf(first.web()).getLastLoadedUrl());

        // 回首页也不再暂停 WebView，保留后台进程与页面状态
        act.goHome();
        idle();
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS);
        layout();
        assertFalse("回首页不应暂停 WebView", shadowOf(first.web()).wasOnPauseCalled());
        assertFalse(shadowOf(second.web()).wasOnPauseCalled());
        assertEquals(2, act.tabCount());
    }

    @Test
    public void progressCurve_livesInsideAddressPill_andTracksLoading() {
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView page = act.webPage();
        assertNotNull(page);

        // 网页根层不应再有贴在顶部的 2dp 进度横条
        for (int i = 0; i < page.getChildCount(); i++) {
            View ch = page.getChildAt(i);
            if (!(ch.getLayoutParams() instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) ch.getLayoutParams();
            boolean topStrip = lp.gravity == (Gravity.TOP | Gravity.START)
                    && lp.height > 0 && lp.height <= Ui.dp(act, 3);
            assertFalse("网页顶部不应再有横向进度条", topStrip);
        }

        // 进度曲线位于地址胶囊内部
        ProgressCurve curve = find(page.addressPill(), ProgressCurve.class);
        assertNotNull("进度曲线应集成在地址胶囊内部", curve);
        page.setProgress(0);
        idle();
        assertFalse("进度为 0 时不显示曲线", curve.isCurveShown());

        page.setProgress(40);
        idle();
        assertTrue("加载中显示曲线", curve.isCurveShown());
        assertEquals(0.4f, curve.progress(), 0.01f);

        page.setProgress(75);
        idle();
        assertEquals(0.75f, curve.progress(), 0.01f);

        page.setProgress(100);
        idle();
        assertFalse("加载完成后隐藏曲线", curve.isCurveShown());

        page.setProgress(0);
        idle();
        assertFalse(curve.isCurveShown());
    }

    @Test
    public void recentSearch_integratedIntoSearchBox_expandsOnFocusAndHidesOnInput() {
        HistoryStore hs = act.history();
        hs.clearAll();
        hs.recordSearch("液态玻璃");
        hs.recordSearch("安卓浏览器");
        act.submitInput("安卓浏览器");
        // 上面的 submitInput 会直接打开网页；先回首页看搜索框内的最近搜索
        act.goHome();
        idle();
        layout();

        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull(home);
        assertFalse("刚回首页时最近搜索不应自动展开", home.isSuggestShowing());

        // 聚焦搜索框：最近搜索在搜索框下方展开
        home.searchInput().requestFocus();
        idle();
        layout();
        assertTrue("聚焦空输入框后应展开最近搜索", home.isSuggestShowing());
        assertNotNull("应显示最近搜索建议标题", findText(home, "最近搜索"));
        assertNotNull("应显示最近搜索词条", findText(home, "液态玻璃"));

        // 输入文字后建议收起
        home.searchInput().setText("abc");
        idle();
        assertFalse("有输入内容时收起最近搜索建议", home.isSuggestShowing());
        home.searchInput().setText("");
        idle();
        home.searchInput().requestFocus();
        idle();
        assertTrue("清空输入后再次展开", home.isSuggestShowing());

        // 点击“清空”会清空搜索记录并收起建议
        TextView clear = findText(home, "清空");
        assertNotNull(clear);
        clear.performClick();
        idle();
        assertEquals(0, hs.searchCount());
        assertFalse("清空后无最近搜索可显示", home.isSuggestShowing());
    }

    @Test
    public void addressSheet_isCompactAndScrollableWithOutlineClip() {
        act.submitInput("example.com");
        idle();
        layout();
        act.openAddressSheet();
        idle();
        layout();

        ScrollView sv = find(act.getWindow().getDecorView(), ScrollView.class);
        assertNotNull("工具箱应在滚动容器内", sv);
        assertTrue("面板圆角裁剪应用轮廓裁剪（避免滚动时内容被裁缺）", sv.getClipToOutline());
        View content = sv.getChildAt(0);
        System.out.println("SHEET scroll h=" + sv.getHeight() + " content h=" + content.getHeight());
        if (content.getHeight() > sv.getHeight()) {
            int range = content.getHeight() - sv.getHeight();
            sv.scrollTo(0, range);
            idle();
            assertEquals("内容超高时应能下滑到底", range, sv.getScrollY());
        }
        // 三行工具与底部提示都在内容范围内（不会被布局裁掉）
        assertNotNull(findText(content, "下载"));
        assertNotNull(findText(content, "账户"));
        assertNotNull(findText(content, "多标签并行 · 无痕浏览 · WebRTC 已屏蔽"));
        // 第三行标签底边不超过内容高度
        TextView accountLabel = findText(content, "账户");
        int y = accountLabel.getTop();
        View p = (View) accountLabel.getParent();
        while (p != null && p != content) {
            y += p.getTop();
            p = (p.getParent() instanceof View) ? (View) p.getParent() : null;
        }
        assertTrue("第三行工具标签不应超出内容区域", y + accountLabel.getHeight() <= content.getHeight());
    }

    private static View findByDescView(View root, String desc) {
        if (desc.contentEquals(String.valueOf(root.getContentDescription()))) return root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByDescView(g.getChildAt(i), desc);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static GlassSurface findGlassByDesc(View root, String desc) {
        if (root instanceof GlassSurface && desc.contentEquals(String.valueOf(root.getContentDescription()))) {
            return (GlassSurface) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                GlassSurface r = findGlassByDesc(g.getChildAt(i), desc);
                if (r != null) return r;
            }
        }
        return null;
    }

    @Test
    public void home_hasToolboxButton_andToolboxIntegratesRecentVisits() {
        HistoryStore hs = act.history();
        hs.clearAll();
        hs.recordVisit("GitHub", "https://github.com");
        hs.recordVisit("百度百科", "https://baike.baidu.com");
        act.refreshHome();
        idle();
        layout();

        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull(home);
        View tools = findByDescView(home, "工具箱");
        assertNotNull("首页应有调用工具箱的按钮", tools);
        assertTrue("工具箱按钮应可点击", tools.isClickable());
        tools.performClick();
        idle();
        layout();
        assertTrue("点击后应弹出工具箱面板", overlayChildren() >= 2);
        assertNotNull(findText(act.getWindow().getDecorView(), "地址与工具"));
        assertNotNull("工具箱里应集成最近浏览", findText(act.getWindow().getDecorView(), "最近浏览"));
        assertNotNull("应列出最近访问的网页", findText(act.getWindow().getDecorView(), "GitHub"));
        assertNotNull("应列出最近访问的网页", findText(act.getWindow().getDecorView(), "百度百科"));
        assertNotNull("工具网格应有浏览记录入口", findText(act.getWindow().getDecorView(), "浏览记录"));
        act.dismissSheet();
        idle();
    }

    @Test
    public void homeSearchArrow_isPlainIconWithoutRoundGlassFrame() {
        HomeView home = find(act.getWindow().getDecorView(), HomeView.class);
        assertNotNull(home);
        View arrow = findByDescView(home, "搜索或访问");
        assertNotNull("搜索框旁应有前往箭头", arrow);
        assertTrue("箭头应直接是 ImageView", arrow instanceof ImageView);
        assertFalse("箭头不应再套圆形玻璃框", arrow instanceof GlassSurface);
    }

    @Test
    public void touchGlow_isClippedToRoundedShape_andCanBeTurnedOff() {
        layout();
        View decor = act.getWindow().getDecorView();
        GlassSurface search = findGlassByDesc(decor, "搜索框");
        assertNotNull("应能找到首页搜索胶囊", search);
        int w = search.getWidth(), h = search.getHeight();
        assertTrue("胶囊应已完成布局", w > 0 && h > 0);
        assertTrue("胶囊中心应命中玻璃轮廓", search.isPointInGlassShape(w / 2f, h / 2f));
        assertFalse("胶囊大圆角外的左上角不应触发点触光感", search.isPointInGlassShape(1f, 1f));
        assertTrue("默认开启点触光感", search.isTouchGlowEnabled());

        ThemeManager tm = act.theme();
        boolean old = tm.glass().glint;
        try {
            tm.glass().glint = false;
            tm.glassChanged();
            idle();
            assertFalse("关闭点触光感后不再触发", search.isTouchGlowEnabled());
        } finally {
            tm.glass().glint = old;
            tm.glassChanged();
            idle();
        }
    }

    @Test
    public void glassCanBeDisabledForLowEndDevices() {
        ThemeManager tm = act.theme();
        try {
            tm.setGlassEnabled(false);
            idle();
            assertFalse("液态玻璃可关闭", tm.glassEnabled());
            layout();
            GlassSurface search = findGlassByDesc(act.getWindow().getDecorView(), "搜索框");
            assertNotNull(search);
            assertFalse("关闭液态玻璃后点触光感也一并关闭", search.isTouchGlowEnabled());
        } finally {
            tm.setGlassEnabled(true);
            idle();
        }
        assertTrue(tm.glassEnabled());
    }

    @Test
    public void siteColor_neverFlipsGlobalLightDarkMode() {
        ThemeManager tm = act.theme();
        int oldMode = tm.themeMode();
        Integer oldSite = tm.siteSeed();
        try {
            tm.setThemeMode(1);
            tm.setSiteSeed(0xFF101014);
            assertFalse("浅色模式下网站取色不应把全局变成深色", tm.isDark());
            assertFalse("调色板也保持浅色", tm.palette().dark);
            tm.setSiteSeed(0xFFFFFFFF);
            assertFalse("浅色模式保持浅色", tm.isDark());
            tm.setThemeMode(2);
            assertTrue("深色模式应为深色", tm.isDark());
            tm.setSiteSeed(0xFFF5F5F5);
            assertTrue("深色模式不因网站取色变浅", tm.isDark());
            assertTrue(tm.palette().dark);
        } finally {
            tm.setThemeMode(oldMode);
            tm.setSiteSeed(oldSite);
            idle();
        }
    }

    @Test
    public void themedWebContext_followsBrowserLightDarkSetting() {
        ThemeManager tm = act.theme();
        int oldMode = tm.themeMode();
        int mask = Configuration.UI_MODE_NIGHT_MASK;
        try {
            tm.setThemeMode(1);
            Context light = ThemedContext.wrap(act);
            assertEquals("浅色模式下 WebView 应拿到日间配置",
                    Configuration.UI_MODE_NIGHT_NO, light.getResources().getConfiguration().uiMode & mask);
            tm.setThemeMode(2);
            Context dark = ThemedContext.wrap(act);
            assertEquals("深色模式下 WebView 应拿到夜间配置",
                    Configuration.UI_MODE_NIGHT_YES, dark.getResources().getConfiguration().uiMode & mask);
        } finally {
            tm.setThemeMode(oldMode);
            idle();
        }
    }

    @Test
    public void settings_exposesTouchGlowAndDisableGlassSwitches() {
        ActivityController<SettingsActivity> pc = Robolectric.buildActivity(SettingsActivity.class);
        SettingsActivity sa = pc.setup().get();
        idle();
        View decor = sa.getWindow().getDecorView();
        assertNotNull(findText(decor, "开启液态玻璃"));
        assertNotNull(findText(decor, "点触光感"));
        pc.pause().stop().destroy();
    }

    @Test
    public void history_recordsSearchAndVisits() {
        HistoryStore hs = act.history();
        hs.clearAll();
        act.submitInput("hello world");
        idle();
        assertEquals("搜索词应记入搜索记录", 1, hs.searchCount());
        assertEquals("hello world", hs.searches().get(0).query);
        act.goHome();
        idle();

        hs.recordVisit("Example 网站", "https://example.com");
        hs.recordVisit("Example 网站", "https://example.com"); // 去重
        hs.recordVisit("百度", "https://www.baidu.com");
        assertEquals(2, hs.visitCount());
        assertEquals("最新访问排在最前", "https://www.baidu.com", hs.visits().get(0).url);
        hs.removeVisit("https://example.com");
        assertEquals(1, hs.visitCount());
        hs.recordSearch("hello world"); // 去重
        assertEquals(1, hs.searchCount());
        assertTrue(SearchEngine.isSearchText("hello world"));
        assertFalse(SearchEngine.isSearchText("example.com"));
        assertFalse(SearchEngine.isSearchText("https://example.com/a"));
        hs.clearAll();
    }

    @Test
    public void downloads_openIntentUsesContentProvider_andClickShowsJumpDialog() throws Exception {
        java.io.File dir = DownloadProvider.downloadsDir(act);
        assertNotNull(dir);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        java.io.File apk = new java.io.File(dir, "demo-2.0.apk");
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(apk)) {
            fos.write(new byte[]{0x50, 0x4b, 0x03, 0x04});
        }
        DownloadStore.Item it = new DownloadStore.Item();
        it.id = 12345;
        it.name = "demo-2.0.apk";
        it.status = DownloadStore.ST_SUCCESS;
        it.mime = "application/vnd.android.package-archive";
        it.total = apk.length();
        it.done = apk.length();
        DownloadStore store = act.downloads();
        assertTrue(store.isApk(it));
        android.content.Intent i = store.openIntent(it);
        assertNotNull(i);
        assertEquals(android.content.Intent.ACTION_VIEW, i.getAction());
        assertEquals("content", i.getData().getScheme());
        assertEquals(DownloadProvider.AUTHORITY, i.getData().getAuthority());
        assertEquals(DownloadProvider.MIME_APK, i.getType());
        assertTrue((i.getFlags() & android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        // 自建提供器能查询到文件信息
        android.database.Cursor cur = act.getContentResolver().query(i.getData(),
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
        assertNotNull(cur);
        assertTrue(cur.moveToFirst());
        assertEquals("demo-2.0.apk", cur.getString(0));
        cur.close();

        // 点击已完成下载项应弹出跳转窗口
        act.openDownload(it);
        idle();
        layout();
        assertTrue("应弹出打开 / 安装跳转窗口", GlassDialog.isShowing());
        GlassDialog.handleBack();
        idle();
        //noinspection ResultOfMethodCallIgnored
        apk.delete();
    }

    @Test
    public void account_registerLogin_scopesAndSync() {
        AccountManager am = new AccountManager(act);
        String user = "tester" + (System.currentTimeMillis() % 10000);
        assertNotNull(AccountManager.validateRegister("a", "1234"));
        assertNotNull(AccountManager.validateRegister("validname", "12"));
        assertNull(AccountManager.validateRegister(user, "1234"));
        assertTrue(am.register(user, "1234", "测试用户"));
        assertTrue(am.isLoggedIn());
        assertEquals(user, am.currentUser());
        assertEquals("测试用户", am.displayName());
        String scope = am.scope();
        assertTrue(scope.startsWith("u_"));
        am.logout();
        assertFalse(am.isLoggedIn());
        assertEquals("", am.scope());
        assertFalse("错误密码不能登录", am.login(user, "0000"));
        assertTrue(am.login(user, "1234"));
        assertTrue(am.currentUser().equals(user));

        // 账号作用域独立存储 + 同步
        BookmarkStore bs = new BookmarkStore(act, scope);
        HistoryStore hs = new HistoryStore(act, scope);
        bs.add("账号收藏", "https://account-only.example");
        hs.recordVisit("账号访问", "https://account-only.example");
        hs.recordSearch("账号搜索词");
        assertTrue(am.syncNow(bs, hs));
        assertTrue("同步后应记录时间", am.lastSyncAt() > 0);

        // 游客作用域不受影响
        BookmarkStore guest = new BookmarkStore(act, "");
        assertFalse(guest.contains("https://account-only.example"));

        // 另一份账号存储能拉取到云端快照
        BookmarkStore bs2 = new BookmarkStore(act, "u_pulltest");
        HistoryStore hs2 = new HistoryStore(act, "u_pulltest");
        assertTrue(am.pullCloud(bs2, hs2));
        assertTrue(bs2.contains("https://account-only.example"));
        assertEquals(1, hs2.searchCount());
        am.logout();
    }

    @Test
    public void homeSettings_andBarSettings_persist() {
        HomeSettings hs = new HomeSettings(act);
        hs.setShowSearch(false);
        hs.setShowSites(false);
        hs.setShowRecent(false);
        hs.setTitle("我的主页");
        hs.setHomeUrl("example.org");
        assertEquals("example.org", "example.org");
        assertEquals("https://example.org", hs.homeUrl());
        assertTrue(hs.addSite("示例", "https://example.com"));
        assertFalse("重复网址不重复添加", hs.addSite("示例2", "example.com"));
        assertTrue(hs.removeSite("https://example.com"));

        HomeSettings hs2 = new HomeSettings(act);
        assertFalse(hs2.showSearch());
        assertFalse(hs2.showSites());
        assertFalse(hs2.showRecent());
        assertEquals("我的主页", hs2.title());
        assertEquals("https://example.org", hs2.homeUrl());
        // 恢复默认，避免影响其它测试
        hs2.setShowSearch(true);
        hs2.setShowSites(true);
        hs2.setShowRecent(true);
        hs2.setTitle("");
        hs2.setHomeUrl("");

        BarSettings.setWidthPct(act, 75);
        BarSettings.setHeightDp(act, 52);
        BarSettings.setShowRefresh(act, false);
        assertEquals(75, BarSettings.widthPct(act));
        assertEquals(52, BarSettings.heightDp(act));
        assertFalse(BarSettings.showRefresh(act));
        // 应用到地址胶囊
        act.submitInput("example.com");
        idle();
        layout();
        WebPageView page = act.webPage();
        assertEquals(Ui.dp(act, 52), page.addressPill().getLayoutParams().height);
        // 恢复默认
        BarSettings.setWidthPct(act, BarSettings.DEFAULT_WIDTH_PCT);
        BarSettings.setHeightDp(act, BarSettings.DEFAULT_HEIGHT_DP);
        BarSettings.setShowRefresh(act, true);
        act.goHome();
        idle();
    }

    @Test
    public void accountEntry_launchesAccountActivity_andSettingsHasCustomSections() {
        act.openAccount();
        idle();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertNotNull("点击账户入口应启动账户界面", started);
        assertEquals(AccountActivity.class.getName(), started.getComponent().getClassName());

        ActivityController<AccountActivity> ac = Robolectric.buildActivity(AccountActivity.class);
        AccountActivity acc = ac.setup().get();
        idle();
        assertNotNull(acc.account());
        assertNotNull(findText(acc.getWindow().getDecorView(), "注册新账号"));
        assertNotNull(findText(acc.getWindow().getDecorView(), "登录"));
        ac.pause().stop().destroy();

        ActivityController<SettingsActivity> sc = Robolectric.buildActivity(SettingsActivity.class);
        SettingsActivity settings = sc.setup().get();
        idle();
        assertNotNull("设置页应有自定义网址栏分区",
                findText(settings.getWindow().getDecorView(), "自定义网址栏"));
        assertNotNull("设置页应有自定义首页分区",
                findText(settings.getWindow().getDecorView(), "自定义首页"));
        assertNotNull("设置页应有液态玻璃总开关",
                findText(settings.getWindow().getDecorView(), "开启液态玻璃"));
        assertNotNull("设置页应有点触光感开关",
                findText(settings.getWindow().getDecorView(), "点触光感"));
        sc.pause().stop().destroy();
    }

    @Test
    public void photoSeedPipeline_noCrashOnNullUri() {
        // 仅验证种子提取在真实 Bitmap 上可用
        Bitmap bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(0xFF2673D9);
        int seed = com.mybrowser.core.ImageUtils.seed(bmp);
        float[] hsl = MonetEngine.toHsl(seed);
        assertTrue("蓝色图的种子应偏蓝，实际 hue=" + hsl[0], hsl[0] > 190 && hsl[0] < 250);
        assertNotNull(com.mybrowser.core.ImageUtils.soften(bmp));
    }

    @Test
    public void videoLinks_andToolboxVideo_openOwnPlayer() {
        // 工具箱里应新增「视频」入口
        act.submitInput("example.com");
        idle();
        layout();
        act.openAddressSheet();
        idle();
        layout();
        assertNotNull("工具箱应有视频播放器入口", findText(overlay(), "视频"));
        act.dismissSheet();
        idle();
        layout();
        act.goHome();
        idle();
        layout();

        // 直接打开视频链接 → 交给自有播放器，而不是在 WebView 里展示
        act.openUrl("https://media.example.com/clip.mp4?token=1");
        idle();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertNotNull("打开视频链接应启动播放器", started);
        assertNotNull(started.getComponent());
        assertEquals(VideoPlayerActivity.class.getName(), started.getComponent().getClassName());
        assertEquals("https://media.example.com/clip.mp4?token=1",
                started.getStringExtra(VideoPlayerActivity.EXTRA_URL));
        assertTrue(started.getStringExtra(VideoPlayerActivity.EXTRA_TITLE).contains("clip.mp4"));
    }

    @Test
    public void videoList_listsDetectedVideos_andOpensSelected() {
        List<VideoUrls.Video> list = new ArrayList<>();
        VideoUrls.Video v1 = new VideoUrls.Video();
        v1.src = "https://x.com/a.mp4";
        v1.title = "片段 A";
        v1.durationMs = 65000;
        v1.width = 1920;
        v1.height = 1080;
        VideoUrls.Video v2 = new VideoUrls.Video();
        v2.src = "https://x.com/b.webm";
        v2.title = "片段 B";
        list.add(v1);
        list.add(v2);

        View content = Sheets.videoList(act, list, "https://x.com/page");
        int ws = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
        int hs = View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.AT_MOST);
        content.measure(ws, hs);
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        assertNotNull(findText(content, "页面视频"));
        assertNotNull(findText(content, "片段 A"));
        assertNotNull(findText(content, "片段 B"));
        assertNotNull("应展示时长 / 分辨率 / 来源", findTextContaining(content, "01:05"));
        assertNotNull(findTextContaining(content, "1920×1080"));
        View rowB = findByDescView(content, "片段 B");
        assertNotNull("每条视频应可点击", rowB);
        rowB.performClick();
        idle();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(VideoPlayerActivity.class.getName(), started.getComponent().getClassName());
        assertEquals("https://x.com/b.webm", started.getStringExtra(VideoPlayerActivity.EXTRA_URL));
        assertEquals("https://x.com/page", started.getStringExtra(VideoPlayerActivity.EXTRA_REFERER));
    }

    @Test
    public void openVideo_helper_launchesPlayerWithTitleAndPosition() {
        act.openVideo("https://x.com/live.m3u8", "", "直播标题", "https://x.com/", 8000);
        idle();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(VideoPlayerActivity.class.getName(), started.getComponent().getClassName());
        assertEquals("https://x.com/live.m3u8", started.getStringExtra(VideoPlayerActivity.EXTRA_URL));
        assertEquals("直播标题", started.getStringExtra(VideoPlayerActivity.EXTRA_TITLE));
        assertEquals(8000, started.getLongExtra(VideoPlayerActivity.EXTRA_POSITION, 0));

        // 内嵌流（blob:）不启动播放器
        act.openVideo("blob:https://x.com/123", "流", null, null, 0);
        idle();
        assertNull(shadowOf(act).getNextStartedActivity());
    }


    @Test
    public void privateMode_opensPrivateTab_skipsHistory_andCleansOnExit() {
        act.history().clearAll();
        act.history().recordVisit("普通历史", "https://normal.example");
        act.refreshHome();
        idle();
        layout();

        View entry = findByDescView(act.getWindow().getDecorView(), "进入无痕浏览");
        assertNotNull("首页应提供私密（无痕）浏览入口", entry);
        entry.performClick();
        idle();
        layout();

        assertTrue("点击入口应进入无痕浏览", act.isPrivateMode());
        assertNotNull("进入无痕浏览应准备好一个无痕标签", act.webPage());
        assertTrue("当前标签应是无痕标签", act.webPage().isPrivate());
        View badge = findByDescView(act.getWindow().getDecorView(), "无痕浏览中，点击退出");
        assertNotNull("首页顶部应显示无痕徽标", badge);
        assertEquals(View.VISIBLE, badge.getVisibility());

        act.submitInput("私密关键词");
        idle();
        layout();
        assertEquals("无痕模式搜索不应记入搜索记录", 0, act.history().searches().size());
        assertTrue("首页搜索应打开在当前无痕标签里", act.webPage().isPrivate());

        act.openUrlInNewTab("https://private.example");
        idle();
        layout();
        assertTrue("无痕会话中新开的标签应保持无痕", act.webPage().isPrivate());
        assertTrue(act.tabIsPrivate(act.activeTabIndex()));

        act.openAddressSheet();
        idle();
        layout();
        View decor = act.getWindow().getDecorView();
        assertNull("无痕模式的工具箱不应显示最近浏览", findText(decor, "最近浏览"));
        assertNotNull("无痕模式工具箱应显示无痕提示", findTextContaining(decor, "无痕模式"));
        assertNotNull("工具网格应提供退出无痕入口", findText(decor, "退出无痕"));
        act.dismissSheet();
        idle();

        act.exitPrivateMode();
        idle();
        layout();
        assertFalse("退出后应结束无痕会话", act.isPrivateMode());
        assertEquals("退出无痕后不应残留无痕标签", 0, act.tabCount());
        assertEquals("原有正常历史应保留", 1, act.history().visits().size());
        assertEquals("搜索记录仍应为空", 0, act.history().searches().size());
        View hiddenBadge = findByDescView(act.getWindow().getDecorView(), "无痕浏览中，点击退出");
        assertTrue("退出无痕后首页徽标应隐藏",
                hiddenBadge == null || hiddenBadge.getVisibility() != View.VISIBLE);
    }

    @Test
    public void closingLastPrivateTab_exitsPrivateModeAutomatically() {
        act.enterPrivateMode();
        idle();
        layout();
        assertTrue("测试前提：应已进入无痕模式", act.isPrivateMode());
        assertEquals(1, act.tabCount());
        assertTrue(act.tabIsPrivate(0));

        act.closeTab(0);
        idle();
        layout();
        assertFalse("关闭最后一个无痕标签应自动退出无痕模式", act.isPrivateMode());
        assertEquals(0, act.tabCount());
        View badge = findByDescView(act.getWindow().getDecorView(), "无痕浏览中，点击退出");
        assertTrue("退出后首页无痕徽标应隐藏",
                badge == null || badge.getVisibility() != View.VISIBLE);
    }
}
