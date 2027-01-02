package com.mybrowser;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import com.mybrowser.ui.GlassDialog;
import com.mybrowser.ui.HomeView;
import com.mybrowser.ui.Ui;
import com.mybrowser.ui.WebPageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

/**
 * 本地渲染截图（Robolectric Native Graphics，无需模拟器）：
 * 运行方式：./gradlew testDebugUnitTest --tests "com.mybrowser.ScreenshotTest"
 * 输出目录：app/build/screenshots
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenshotTest {

    private ActivityController<MainActivity> controller;
    private MainActivity act;
    private File outDir;

    private void start() {
        com.mybrowser.ui.GlassKit.setBlurOverrideForTesting(com.example.liquidglass.BlurMethod.BOX_BLUR);
        outDir = new File("build/screenshots");
        //noinspection ResultOfMethodCallIgnored
        outDir.mkdirs();
        controller = Robolectric.buildActivity(MainActivity.class);
        act = controller.setup().get();
        settle(act);
    }

    private static View root(Activity a) {
        ViewGroup content = a.findViewById(android.R.id.content);
        return content.getChildAt(0);
    }

    private void settle(Activity a) {
        View root = root(a);
        int w = a.getResources().getDisplayMetrics().widthPixels;
        int h = a.getResources().getDisplayMetrics().heightPixels;
        for (int i = 0; i < 3; i++) {
            int ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY);
            int hs = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY);
            root.measure(ws, hs);
            root.layout(0, 0, w, h);
            root.getViewTreeObserver().dispatchOnPreDraw();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
    }

    private void shot(Activity a, String name) {
        try {
            settle(a);
            View root = root(a);
            Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            root.draw(canvas);
            File f = new File(outDir, name + ".png");
            try (FileOutputStream fos = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            System.out.println("SHOT_SAVED " + f.getAbsolutePath() + " " + bmp.getWidth() + "x" + bmp.getHeight());
            bmp.recycle();
        } catch (Throwable t) {
            System.out.println("SHOT_FAILED " + name + " : " + t);
            t.printStackTrace(System.out);
        }
    }

    @Test
    public void capture_all() {
        start();
        act.theme().setThemeMode(1);
        settle(act);
        shot(act, "01_home_light");

        // 私密（无痕）浏览：首页无痕徽标与无痕工具箱
        act.enterPrivateMode();
        settle(act);
        shot(act, "01b_home_private");
        act.openAddressSheet();
        settle(act);
        shot(act, "01c_private_sheet");
        act.dismissSheet();
        settle(act);
        act.exitPrivateMode();
        settle(act);

        // ---- 独立的设置二级界面 ----
        ActivityController<SettingsActivity> sc = Robolectric.buildActivity(SettingsActivity.class);
        SettingsActivity settings = sc.setup().get();
        settle(settings);
        shot(settings, "02_settings");
        settings.scrollView().scrollTo(0, Ui.dp(settings, 780));
        settle(settings);
        shot(settings, "02b_settings_glass");
        settings.scrollView().scrollTo(0, Ui.dp(settings, 1750));
        settle(settings);
        shot(settings, "02c_settings_more");
        settings.scrollView().scrollTo(0, Ui.dp(settings, 2750));
        settle(settings);
        shot(settings, "02d_settings_search");
        settings.scrollView().scrollTo(0, 0);
        settle(settings);
        settings.theme().setThemeMode(2);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        shot(settings, "04_settings_dark");
        settings.theme().setThemeMode(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        settle(settings);
        shot(settings, "03_settings_light");
        settings.finish();

        // ---- 首页深色 / 手动调色板 ----
        act.theme().setThemeMode(2);
        settle(act);
        shot(act, "05_home_dark");
        act.theme().setThemeMode(1);
        settle(act);
        act.theme().setManualSeed(0xFF9B7BFF);
        settle(act);
        shot(act, "06_home_purple");
        act.theme().setManualSeed(null);
        settle(act);

        act.openEngines();
        shot(act, "07_engines");
        act.dismissSheet();
        settle(act);

        act.openDownloads();
        shot(act, "08_downloads");
        act.dismissSheet();
        settle(act);

        act.bookmarks().add("示例网站 Example", "https://example.com");
        act.bookmarks().add("百度百科", "https://baike.baidu.com");
        act.goHome();
        settle(act);
        shot(act, "09_home_bookmarks");

        act.openBookmarks();
        shot(act, "10_bookmarks");
        act.dismissSheet();
        settle(act);

        // ---- 浏览页：更小、更高的地址胶囊；刷新只有图标；双击吸附成小圆 ----
        act.submitInput("example.com");
        settle(act);
        shot(act, "11_webpage");
        WebPageView page = findViewById(act, WebPageView.class);
        if (page != null) {
            page.setProgress(60);
            settle(act);
            shot(act, "11a_webpage_loading");
            page.setProgress(100);
            settle(act);
            page.setDocked(true);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            settle(act);
            shot(act, "11b_webpage_docked");
            page.setDocked(false);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            settle(act);
        }

        // 工具箱里的“最近浏览”集成：先记两条访问，截图里可直接看到
        act.history().recordVisit("GitHub", "https://github.com");
        act.history().recordVisit("百度百科", "https://baike.baidu.com");
        act.openAddressSheet();
        shot(act, "12_address_sheet");
        act.dismissSheet();
        settle(act);

        act.goHome();
        settle(act);

        act.confirmWipe();
        shot(act, "13_dialog");
        GlassDialog.handleBack();
        settle(act);

        // ---- 2.0：最近搜索 / 历史记录 / 多标签 / 账户 / 自定义设置 ----
        act.history().recordSearch("液态玻璃设计");
        act.history().recordSearch("安卓 WebView 性能");
        act.history().recordVisit("GitHub", "https://github.com");
        act.history().recordVisit("百度百科", "https://baike.baidu.com");
        act.refreshHome();
        settle(act);
        HomeView home = findViewById(act, HomeView.class);
        if (home != null) {
            home.searchInput().requestFocus();
            settle(act);
        }
        shot(act, "14_home_recent");
        if (home != null) {
            home.hideSuggest();
            settle(act);
        }

        act.openHistory();
        shot(act, "15_history");
        act.dismissSheet();
        settle(act);

        act.openUrl("https://example.com");
        settle(act);
        act.openUrlInNewTab("https://baike.baidu.com");
        settle(act);
        act.openTabs();
        shot(act, "16_tabs");
        act.dismissSheet();
        settle(act);
        act.goHome();
        settle(act);

        ActivityController<AccountActivity> ac1 = Robolectric.buildActivity(AccountActivity.class);
        AccountActivity accLogin = ac1.setup().get();
        settle(accLogin);
        shot(accLogin, "17_account_login");
        accLogin.finish();

        accLogin.account().register("demo", "123456", "演示用户");
        ActivityController<AccountActivity> ac2 = Robolectric.buildActivity(AccountActivity.class);
        AccountActivity accUser = ac2.setup().get();
        settle(accUser);
        shot(accUser, "18_account_logged");
        accUser.finish();
        act.account().logout();

        ActivityController<SettingsActivity> sc2 = Robolectric.buildActivity(SettingsActivity.class);
        SettingsActivity s2 = sc2.setup().get();
        settle(s2);
        scrollToText(s2, s2.scrollView(), "自定义网址栏");
        shot(s2, "19_settings_bar");
        scrollToText(s2, s2.scrollView(), "自定义首页");
        shot(s2, "20_settings_home");
        s2.finish();
    }

    /** 将 SettingsActivity 滚动到指定分区标题。 */
    private void scrollToText(Activity a, android.widget.ScrollView sv, String text) {
        if (sv.getChildCount() == 0) return;
        View content = sv.getChildAt(0);
        android.widget.TextView tv = findText(content, text);
        if (tv == null) return;
        int y = 0;
        View v = tv;
        while (v != null && v != content) {
            y += v.getTop();
            v = (v.getParent() instanceof View) ? (View) v.getParent() : null;
        }
        sv.scrollTo(0, Math.max(0, y - Ui.dp(a, 14)));
        settle(a);
    }

    private static android.widget.TextView findText(View root, String text) {
        if (root instanceof android.widget.TextView) {
            CharSequence cs = ((android.widget.TextView) root).getText();
            if (cs != null && text.contentEquals(cs)) return (android.widget.TextView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.widget.TextView r = findText(g.getChildAt(i), text);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static <T extends View> T findViewById(Activity a, Class<T> type) {
        return find(root(a), type);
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
}
