package com.mybrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.example.liquidglass.BlurMethod;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.DownloadStore;
import com.mybrowser.core.PlayerSettings;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.player.CurveSeekBar;
import com.mybrowser.player.PlayerBackdrop;
import com.mybrowser.player.VideoPlayerActivity;
import com.mybrowser.ui.GlassButton;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.ui.GlassSlider;
import com.mybrowser.ui.GlassSurface;
import com.mybrowser.ui.GlassSwitch;
import com.mybrowser.ui.GlassTabs;
import com.mybrowser.ui.Morph;
import com.mybrowser.ui.Ui;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 自有视频播放器：地址识别、胶囊控件、快进、倍速、下载 / 收藏 / 转发、玻璃开关统一。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VideoPlayerTest {

    private static final String VIDEO_URL = "https://media.example.com/clips/demo.mp4?token=abc";

    @Before
    public void setUp() {
        GlassKit.setBlurOverrideForTesting(BlurMethod.BOX_BLUR);
    }

    private VideoPlayerActivity startDemo(String url, String title) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.putExtra(VideoPlayerActivity.EXTRA_DEMO, true);
        i.putExtra(VideoPlayerActivity.EXTRA_URL, url);
        i.putExtra(VideoPlayerActivity.EXTRA_TITLE, title);
        ActivityController<VideoPlayerActivity> c = Robolectric.buildActivity(VideoPlayerActivity.class, i).setup();
        VideoPlayerActivity a = c.get();
        layout(a);
        return a;
    }

    private static void idle() {
        ShadowLooper.idleMainLooper();
    }

    private static void idle(long ms) {
        ShadowLooper.idleMainLooper();
        if (ms > 0) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static View root(Activity a) {
        ViewGroup content = a.findViewById(android.R.id.content);
        return content.getChildAt(0);
    }

    private static void layout(Activity a) {
        View root = root(a);
        int w = 1080, h = 2340;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static List<View> findByDescAll(View root, String desc) {
        List<View> out = new ArrayList<>();
        collectByDesc(root, desc, out);
        return out;
    }

    private static void collectByDesc(View root, String desc, List<View> out) {
        CharSequence cd = root.getContentDescription();
        if (cd != null && desc.contentEquals(cd)) out.add(root);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) collectByDesc(g.getChildAt(i), desc, out);
        }
    }

    private static View findByDesc(View root, String desc) {
        List<View> all = findByDescAll(root, desc);
        return all.isEmpty() ? null : all.get(0);
    }

    private static TextView findText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = findText(g.getChildAt(i), text);
                if (t != null) return t;
            }
        }
        return null;
    }

    /** 进度胶囊里唯一的 TextView：只在拖动进度条时显示的“当前时间 / 总时长”。 */
    private static TextView findTimeView(View root) {
        if (root instanceof TextView) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                TextView r = findTimeView(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private static TextView findScrubTime(VideoPlayerActivity a) {
        return findTimeView(a.progressPill());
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

    private static View switchNear(TextView tv) {
        View p = tv;
        for (int i = 0; i < 4 && p != null; i++) {
            p = (View) p.getParent();
            if (p != null) {
                GlassSwitch sw = find(p, GlassSwitch.class);
                if (sw != null) return sw;
            }
        }
        return null;
    }

    private static void tapSwitch(GlassSwitch sw) {
        long t = SystemClock.uptimeMillis();
        float x = sw.getWidth() / 2f, y = sw.getHeight() / 2f;
        sw.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        sw.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
    }

    // ================================================================ 地址识别

    @Test
    public void videoUrls_detectPlayableLinksAndEmbeddedStreams() {
        assertTrue(VideoUrls.looksLikeVideo("https://example.com/a.mp4?token=1"));
        assertTrue(VideoUrls.looksLikeVideo("https://example.com/live/index.m3u8"));
        assertTrue(VideoUrls.looksLikeVideo("https://example.com/v/clip.webm#t=10"));
        assertFalse(VideoUrls.looksLikeVideo("https://example.com/page.html"));
        assertFalse(VideoUrls.looksLikeVideo("https://example.com/watch?v=mp4"));

        assertTrue(VideoUrls.isPlayable("https://example.com/a.mp4"));
        assertTrue(VideoUrls.isPlayable("file:///sdcard/a.mp4"));
        assertFalse(VideoUrls.isPlayable("blob:https://example.com/1234"));
        assertFalse(VideoUrls.isPlayable(""));
        assertTrue(VideoUrls.isEmbeddedStream("blob:https://example.com/1"));
        assertTrue(VideoUrls.isEmbeddedStream("mediasource:abc"));

        assertEquals("demo.mp4", VideoUrls.downloadName(VIDEO_URL, "演示", "video/mp4"));
        assertEquals("stream.mp4", VideoUrls.downloadName("https://example.com/stream?id=1", "演示", "video/mp4"));
        assertEquals("演示.mp4", VideoUrls.downloadName("https://example.com/", "演示", "video/mp4"));
        assertEquals("live.m3u8", VideoUrls.downloadName("https://example.com/live.m3u8", "直播", "application/vnd.apple.mpegurl"));
        assertEquals("video/webm", VideoUrls.mimeOf("https://example.com/x.webm"));
        assertEquals("1:02:03", VideoPlayerActivity.fmt(3723000));
        assertEquals("02:03", VideoPlayerActivity.fmt(123000));
        assertEquals("1.0x", VideoPlayerActivity.fmtSpeed(1f));
        assertEquals("0.75x", VideoPlayerActivity.fmtSpeed(0.75f));
        assertEquals("1.25x", VideoPlayerActivity.fmtSpeed(1.25f));
    }

    @Test
    public void videoScanJson_isParsedFromEncodedResult() throws Exception {
        String arr = "[{\"src\":\"https://x.com/a.mp4\",\"title\":\"A\",\"duration\":12000,\"current\":500,\"paused\":false,\"width\":1920,\"height\":1080},"
                + "{\"src\":\"blob:https://x.com/1\",\"title\":\"B\"},{\"src\":\"\"}]";
        String encoded = JSONObject.quote(arr);
        List<VideoUrls.Video> list = VideoUrls.parseScan(encoded);
        assertEquals(2, list.size());
        assertEquals("https://x.com/a.mp4", list.get(0).src);
        assertEquals("A", list.get(0).title);
        assertEquals(12000, list.get(0).durationMs);
        assertEquals(500, list.get(0).currentMs);
        assertEquals(1920, list.get(0).width);
        assertTrue(list.get(0).playable());
        assertFalse(list.get(1).playable());
        // 直接返回 JSON 数组也要兼容
        assertEquals(2, VideoUrls.parseScan(arr).size());

        String single = JSONObject.quote("{\"src\":\"https://x.com/b.mp4\",\"title\":\"B\",\"current\":4200}");
        VideoUrls.Video v = VideoUrls.parseSingle(single);
        assertNotNull(v);
        assertEquals("https://x.com/b.mp4", v.src);
        assertEquals(4200, v.currentMs);
        assertNull(VideoUrls.parseSingle("\"\""));
        // 扫描 / 全屏脚本都应包含关键逻辑
        assertTrue(VideoUrls.JS_SCAN.contains("getElementsByTagName('video')"));
        assertTrue(VideoUrls.JS_ACTIVE.contains("v.pause()"));
    }

    // ================================================================ 界面与交互

    @Test
    public void player_hasMinimalAddressBarLikeControls() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示视频");
        View r = root(a);
        assertTrue("演示模式应进入可播放状态", a.isPrepared());
        assertTrue(a.isPlaying());
        assertEquals(754000, a.durationMs());

        float d = a.getResources().getDisplayMetrics().density;

        // 左上角：圆形液态玻璃退出按钮
        View exit = findByDesc(r, "退出");
        assertNotNull("缺少左上角的退出按钮", exit);
        assertTrue("退出按钮应为液态玻璃圆钮", exit instanceof GlassButton);
        assertTrue("退出按钮应为圆形", Math.abs(exit.getWidth() - exit.getHeight()) <= 2);

        // 顶部：与地址栏同款的「当前播放内容」胶囊
        View nowPill = findByDesc(r, "正在播放：演示视频");
        assertNotNull("顶部应有显示当前播放内容的胶囊", nowPill);
        assertTrue(nowPill instanceof GlassSurface);
        assertNotNull(findText(nowPill, "演示视频"));

        // 底部进度胶囊：快退 / 播放暂停 / 快进 三个纯图标 + 曲线进度条 + 时间
        GlassSurface progress = a.progressPill();
        assertNotNull(progress);
        assertNotNull("进度条应为曲线形（CurveSeekBar）", find(progress, CurveSeekBar.class));
        assertNotNull(findByDesc(progress, "播放进度"));
        assertNotNull("快退应集成在进度胶囊里", findByDesc(progress, "快退 10 秒"));
        assertNotNull("快进应集成在进度胶囊里", findByDesc(progress, "快进 10 秒"));
        assertNotNull("播放 / 暂停应集成在进度胶囊里", findByDesc(progress, "暂停"));
        // 平时不显示播放时长：时间文本存在但隐藏，只在拖动进度条时临时显示
        assertNotNull("进度胶囊应保留拖动时才显示的时长文本", findTimeView(progress));
        assertTrue("非拖动状态不应显示播放时长，实际 visibility=" + findTimeView(progress).getVisibility(),
                findTimeView(progress).getVisibility() != View.VISIBLE);
        assertTrue("进度胶囊高度不超过 62dp",
                progress.getHeight() <= Math.round(62 * d));

        // 快退 / 播放暂停 / 快进 应整体居中于胶囊，而不是靠在左侧
        View rewindV = findByDesc(progress, "快退 10 秒");
        View playV = findByDesc(progress, "暂停");
        View forwardV = findByDesc(progress, "快进 10 秒");
        int[] pLoc = new int[2], rwLoc = new int[2], plLoc = new int[2], fwLoc = new int[2];
        progress.getLocationInWindow(pLoc);
        rewindV.getLocationInWindow(rwLoc);
        playV.getLocationInWindow(plLoc);
        forwardV.getLocationInWindow(fwLoc);
        float pillCenter = pLoc[0] + progress.getWidth() / 2f;
        float playCenter = plLoc[0] + playV.getWidth() / 2f;
        float groupCenter = (rwLoc[0] + (fwLoc[0] + forwardV.getWidth())) / 2f;
        assertTrue("播放按钮应居中于进度胶囊，偏移 " + Math.abs(playCenter - pillCenter) + "px",
                Math.abs(playCenter - pillCenter) <= d * 3);
        assertTrue("按钮组应整体居中于进度胶囊，偏移 " + Math.abs(groupCenter - pillCenter) + "px",
                Math.abs(groupCenter - pillCenter) <= d * 3);
        assertTrue("快退应在播放左侧、快进在播放右侧",
                rwLoc[0] + rewindV.getWidth() <= plLoc[0] && plLoc[0] + playV.getWidth() <= fwLoc[0]);
        assertEquals("快退与快进到播放按钮的距离应对称",
                playCenter - (rwLoc[0] + rewindV.getWidth() / 2f),
                (fwLoc[0] + forwardV.getWidth() / 2f) - playCenter, d * 2);

        // 主界面不再堆叠倍速 / 下载 / 收藏 / 转发等胶囊按钮
        for (String gone : new String[]{"下载", "收藏", "转发", "1.0x", "10秒"}) {
            assertNull("主界面不应再有 " + gone + " 胶囊", findByDesc(r, gone));
        }

        // 设置：位于进度胶囊旁边的圆形液态玻璃按钮
        View settings = findByDesc(r, "设置");
        assertNotNull("应有设置按钮", settings);
        assertTrue(settings instanceof GlassButton);
        assertTrue("设置按钮应为圆形", Math.abs(settings.getWidth() - settings.getHeight()) <= 2);
        int[] pr = new int[2], st = new int[2];
        progress.getLocationInWindow(pr);
        settings.getLocationInWindow(st);
        assertTrue("设置应位于进度胶囊右侧", st[0] >= pr[0] + progress.getWidth());
        assertTrue("设置与进度胶囊应在同一底栏",
                Math.abs((st[1] + settings.getHeight() / 2) - (pr[1] + progress.getHeight() / 2)) <= d * 8);

        // 退出按钮在左上角、标题胶囊在其右侧
        int[] ex = new int[2], np = new int[2];
        exit.getLocationInWindow(ex);
        nowPill.getLocationInWindow(np);
        assertTrue("退出按钮应在左上角", ex[0] < a.getResources().getDisplayMetrics().widthPixels / 4
                && ex[1] < a.getResources().getDisplayMetrics().heightPixels / 6);
        assertTrue("标题胶囊应在退出按钮右侧", np[0] >= ex[0] + exit.getWidth());

        // 打开设置面板：其余功能都集成进设置
        settings.performClick();
        idle(50);
        layout(a);
        assertTrue(a.isSettingsShowing());
        assertNotNull(a.sheetPanel());
        assertNotNull(findText(a.sheetPanel(), "播放器设置"));
        assertNotNull(findText(a.sheetPanel(), "开启液态玻璃"));
        assertNotNull(findText(a.sheetPanel(), "循环播放"));
        assertNotNull("设置面板应有下载按钮", findByDesc(a.sheetPanel(), "下载"));
        assertNotNull("设置面板应有收藏按钮", findByDesc(a.sheetPanel(), "收藏"));
        assertNotNull("设置面板应有转发按钮", findByDesc(a.sheetPanel(), "转发"));
        // 返回键先关设置面板
        a.onBackPressed();
        idle(500);
        assertFalse(a.isSettingsShowing());
    }

    @Test
    public void player_playPause_fastForward_rewind_andSpeedInSettings() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示视频");
        View r = root(a);

        View forward = findByDesc(r, "快进 10 秒");
        View rewind = findByDesc(r, "快退 10 秒");
        assertNotNull(forward);
        assertNotNull(rewind);
        long before = a.currentPositionMs();
        forward.performClick();  // 快进 10 秒
        idle();
        long afterFwd = a.currentPositionMs();
        assertTrue("快进应前进约 10 秒，实际 " + (afterFwd - before), afterFwd - before >= 10000 && afterFwd - before <= 10750);
        assertNotNull("快进后应有轻提示", findText(r, "快进 10 秒  " + VideoPlayerActivity.fmt(afterFwd)));
        before = a.currentPositionMs();
        rewind.performClick();  // 快退 10 秒
        idle();
        long afterBack = a.currentPositionMs();
        long backDelta = before - afterBack;
        assertTrue("快退应后退约 10 秒，实际 " + backDelta, backDelta >= 9750 && backDelta <= 10750);

        // 播放 / 暂停
        View play = findByDesc(r, "暂停");
        assertNotNull("播放中应显示暂停按钮", play);
        play.performClick();
        idle();
        assertFalse(a.isPlaying());
        assertNotNull(findByDesc(r, "播放"));
        findByDesc(r, "播放").performClick();
        idle();
        assertTrue(a.isPlaying());

        // 倍速移到了设置面板的分段选择里
        findByDesc(r, "设置").performClick();
        idle(50);
        layout(a);
        GlassTabs speedTabs = find(a.sheetPanel(), GlassTabs.class);
        assertNotNull("设置面板应有倍速分段", speedTabs);
        int w = speedTabs.getWidth();
        assertTrue(w > 0);
        float x = w * (4.5f / 6f);  // 第 5 段：1.5x
        float y = speedTabs.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        speedTabs.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        speedTabs.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
        idle();
        assertEquals(1.5f, a.currentSpeed(), 0.001f);
        assertEquals(1.5f, new PlayerSettings(a).speed(), 0.001f);

        // 拖动曲线进度条到中间
        CurveSeekBar sb = a.seekBar();
        assertTrue(sb.getWidth() > 0);
        int sw = sb.getWidth(), sh = sb.getHeight();
        float sx = sw * 0.5f;
        long t0 = SystemClock.uptimeMillis();
        TextView scrubTime = findScrubTime(a);
        assertNotNull("进度胶囊应存在拖动时长提示", scrubTime);
        assertTrue("拖动前不应显示时长", scrubTime.getVisibility() != View.VISIBLE);
        sb.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, sx, sh / 2f, 0));
        sb.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 20, MotionEvent.ACTION_MOVE, sx, sh / 2f, 0));
        idle();
        assertEquals("拖动进度条时应显示时长提示", View.VISIBLE, scrubTime.getVisibility());
        assertTrue("拖动时应显示 当前时间 / 总时长，实际 " + scrubTime.getText(),
                scrubTime.getText().toString().contains(" / "));
        sb.dispatchTouchEvent(MotionEvent.obtain(t0, t0 + 40, MotionEvent.ACTION_UP, sx, sh / 2f, 0));
        idle();
        float pad = 12 * a.getResources().getDisplayMetrics().density;
        float expect = (sx - pad) / (sw - 2 * pad);
        long want = Math.round(expect * a.durationMs());
        assertTrue("拖动曲线进度条应定位到对应位置", Math.abs(a.currentPositionMs() - want) < 3000);
    }

    @Test
    public void player_downloadBookmarkAndShare() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示视频");
        View r = root(a);
        findByDesc(r, "设置").performClick();
        idle(50);
        layout(a);
        View panel = a.sheetPanel();
        assertNotNull(panel);

        // 收藏 / 取消收藏（与浏览器书签存储同步）
        assertFalse(new BookmarkStore(a).contains(VIDEO_URL));
        findByDesc(panel, "收藏").performClick();
        idle();
        assertTrue("点击收藏应写入浏览器书签", new BookmarkStore(a).contains(VIDEO_URL));
        assertNotNull("收藏按钮应切换为已收藏", findByDesc(panel, "已收藏"));
        assertNotNull("应有收藏成功提示", findText(r, "已收藏到浏览器书签"));
        findByDesc(panel, "已收藏").performClick();
        idle();
        assertFalse("再次点击应取消收藏", new BookmarkStore(a).contains(VIDEO_URL));
        assertNotNull(findByDesc(panel, "收藏"));

        // 转发：拉起系统分享面板，内容包含标题与视频地址
        findByDesc(panel, "转发").performClick();
        idle();
        Intent chooser = shadowOf(a).getNextStartedActivity();
        assertNotNull("应拉起系统转发 / 分享", chooser);
        assertEquals(Intent.ACTION_CHOOSER, chooser.getAction());
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertNotNull(send);
        assertEquals(Intent.ACTION_SEND, send.getAction());
        assertEquals("text/plain", send.getType());
        String text = send.getStringExtra(Intent.EXTRA_TEXT);
        assertNotNull(text);
        assertTrue(text.contains(VIDEO_URL));
        assertTrue(text.contains("演示视频"));

        // 下载：通过系统下载管理器加入下载队列
        View dl = findByDesc(panel, "下载");
        assertNotNull(dl);
        android.app.DownloadManager dm = (android.app.DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        int beforeReq = shadowOf(dm).getRequestCount();
        dl.performClick();
        idle();
        assertNotNull("点击下载应有加入下载队列的提示", findText(r, "已加入下载：demo.mp4"));
        assertEquals("应向系统下载管理器提交一个下载请求", beforeReq + 1, shadowOf(dm).getRequestCount());

        // 内嵌流不可下载
        VideoPlayerActivity blob = startDemo("blob:https://example.com/abc", "流媒体");
        findByDesc(root(blob), "设置").performClick();
        idle(50);
        layout(blob);
        findByDesc(blob.sheetPanel(), "下载").performClick();
        idle();
        assertNotNull(findText(root(blob), "该视频不支持下载"));
    }

    @Test
    public void player_glassToggle_isUnifiedWithBrowserSettings() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示视频");
        ThemeManager tm = ThemeManager.get(a);
        assertTrue(tm.glassEnabled());

        findByDesc(root(a), "设置").performClick();
        idle(50);
        layout(a);
        TextView label = findText(a.sheetPanel(), "开启液态玻璃");
        assertNotNull(label);
        View sw = switchNear(label);
        assertTrue("玻璃开关应为 GlassSwitch", sw instanceof GlassSwitch);
        assertTrue("播放器开关初始应与浏览器设置一致（开启）", ((GlassSwitch) sw).isChecked());

        // 在播放器里关闭液态玻璃 → 写入浏览器同一份设置
        tapSwitch((GlassSwitch) sw);
        idle();
        assertFalse("关闭后浏览器设置也应同步为关闭", tm.glassEnabled());
        assertFalse("新读取的 ThemeManager 也应为关闭", ThemeManager.get(a).glassEnabled());

        // 浏览器设置重新打开 → 播放器再次打开设置面板时开关同步为开启
        tm.setGlassEnabled(true);
        idle();
        assertTrue(tm.glassEnabled());
        a.onBackPressed();
        idle(300);
        findByDesc(root(a), "设置").performClick();
        idle(50);
        layout(a);
        View sw2 = switchNear(findText(a.sheetPanel(), "开启液态玻璃"));
        assertTrue(sw2 instanceof GlassSwitch);
        assertTrue(((GlassSwitch) sw2).isChecked());
    }

    @Test
    public void player_tapTogglesControls_andDoubleTapSeeks() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示视频");
        View layer = a.touchLayer();
        assertTrue(a.controlsVisible());

        // 单击空白处 → 隐藏控件
        long t = SystemClock.uptimeMillis();
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 100, 800, 0));
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 100, 800, 0));
        idle(450);
        assertFalse("单击画面应隐藏控件", a.controlsVisible());

        // 再次单击 → 重新显示
        t = SystemClock.uptimeMillis();
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 100, 800, 0));
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, 100, 800, 0));
        idle(450);
        assertTrue("再次单击应显示控件", a.controlsVisible());

        // 双击右侧 → 快进 10 秒
        long p0 = a.currentPositionMs();
        t = SystemClock.uptimeMillis();
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 900, 800, 0));
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, 900, 800, 0));
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, MotionEvent.ACTION_DOWN, 900, 800, 0));
        layer.dispatchTouchEvent(MotionEvent.obtain(t, t + 150, MotionEvent.ACTION_UP, 900, 800, 0));
        idle(100);
        long delta = a.currentPositionMs() - p0;
        assertTrue("双击右侧应快进约 10 秒，实际 " + delta, delta >= 10000 && delta <= 11000);
    }

    @Test
    public void playerSettings_persistAcrossInstances() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerSettings s = new PlayerSettings(c);
        s.setSpeed(1.5f);
        s.setLoop(true);
        s.setAutoLandscape(false);
        s.setResume(true);
        s.setDoubleTapSeek(false);
        s.setLongPressSpeed(false);
        s.setScaleMode(2);
        s.savePosition("https://x.com/a.mp4", 42000);

        PlayerSettings again = new PlayerSettings(c);
        assertEquals(1.5f, again.speed(), 0.001f);
        assertTrue(again.loop());
        assertFalse(again.autoLandscape());
        assertTrue(again.resume());
        assertFalse(again.doubleTapSeek());
        assertFalse(again.longPressSpeed());
        assertEquals(2, again.scaleMode());
        assertEquals(42000, again.position("https://x.com/a.mp4"));
        again.clearPosition("https://x.com/a.mp4");
        assertEquals(0, again.position("https://x.com/a.mp4"));
    }

    @Test
    public void videoUrls_detectStreamKindsAndSniffableAddresses() {
        assertEquals(VideoUrls.KIND_HLS, VideoUrls.sourceKindFor("https://x.com/live/index.m3u8", ""));
        assertEquals("查询参数里的 m3u8 也要识别为 HLS",
                VideoUrls.KIND_HLS, VideoUrls.sourceKindFor("https://x.com/play?id=1&format=m3u8", ""));
        assertEquals("MIME 提示优先于扩展名",
                VideoUrls.KIND_HLS, VideoUrls.sourceKindFor("https://x.com/stream", "application/vnd.apple.mpegurl"));
        assertEquals(VideoUrls.KIND_DASH, VideoUrls.sourceKindFor("https://x.com/video.mpd", ""));
        assertEquals(VideoUrls.KIND_DASH, VideoUrls.sourceKindFor("https://x.com/stream", "application/dash+xml"));
        assertEquals(VideoUrls.KIND_PROGRESSIVE, VideoUrls.sourceKindFor("https://x.com/a.mp4", "video/mp4"));

        assertTrue(VideoUrls.looksLikeVideo("https://x.com/a.mpd"));
        assertTrue(VideoUrls.sniffable("https://x.com/a.m3u8?token=1"));
        assertTrue(VideoUrls.sniffable("https://x.com/a.mpd"));
        assertTrue(VideoUrls.sniffable("https://x.com/a.mp4"));
        assertFalse("HLS 的 .ts 分片不应进入嗅探列表", VideoUrls.sniffable("https://x.com/seg-1.ts"));
        assertFalse(VideoUrls.sniffable("blob:https://x.com/abc"));
        assertFalse(VideoUrls.sniffable("ftp://x.com/a.mp4"));
    }

    @Test
    public void videoUrls_mergeAddsSniffedStreamsWithoutDuplicates() {
        VideoUrls.Video blob = new VideoUrls.Video();
        blob.src = "blob:https://x.com/1";
        VideoUrls.Video direct = new VideoUrls.Video();
        direct.src = "https://x.com/a.mp4";
        direct.title = "直链";

        List<VideoUrls.Video> merged = VideoUrls.merge(Arrays.asList(blob, direct),
                Arrays.asList("https://x.com/a.mp4", "https://cdn.x.com/live.m3u8",
                        "blob:https://x.com/2", "ftp://invalid"), "某页面");

        assertEquals("重复地址只保留一次，非 http 嗅探项忽略", 3, merged.size());
        assertEquals("blob:https://x.com/1", merged.get(0).src);
        assertFalse(merged.get(0).playable());
        assertEquals("直链", merged.get(1).title);
        assertFalse(merged.get(1).sniffed);

        VideoUrls.Video sniffed = merged.get(2);
        assertTrue(sniffed.sniffed);
        assertEquals("https://cdn.x.com/live.m3u8", sniffed.src);
        assertEquals("application/vnd.apple.mpegurl", sniffed.mime);
        assertEquals(VideoUrls.KIND_HLS, VideoUrls.sourceKindFor(sniffed.src, sniffed.mime));
        assertTrue(sniffed.playable());
    }

    @Test
    public void playerIntent_carriesMimeHint() {
        Context c = RuntimeEnvironment.getApplication();
        Intent i = VideoPlayerActivity.intent(c, "https://x.com/live.m3u8", "直播", "https://x.com", 5000,
                "application/vnd.apple.mpegurl");
        assertEquals("application/vnd.apple.mpegurl", i.getStringExtra(VideoPlayerActivity.EXTRA_MIME));
        assertEquals(5000L, i.getLongExtra(VideoPlayerActivity.EXTRA_POSITION, -1));

        Intent old = VideoPlayerActivity.intent(c, "https://x.com/a.mp4", "视频", null, 0);
        assertEquals("旧调用方式 MIME 为空，按扩展名推断", "", old.getStringExtra(VideoPlayerActivity.EXTRA_MIME));
    }

    @Test
    public void textViews_haveFontShadow() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示标题");
        TextView title = findText(root(a), "演示标题");
        assertNotNull("标题文字应存在", title);
        assertTrue("标题应带字体阴影半径，实际 " + title.getShadowRadius(), title.getShadowRadius() > 0f);
        assertTrue("阴影应有向下的偏移，实际 " + title.getShadowDy(), title.getShadowDy() > 0f);
        assertTrue("阴影颜色应可见，实际 " + Integer.toHexString(title.getShadowColor()),
                (title.getShadowColor() >>> 24) > 0);
    }

    @Test
    public void textShadow_canBeSwitchedOffAndOn() {
        ThemeManager tm = ThemeManager.get(RuntimeEnvironment.getApplication());
        boolean old = tm.textShadowEnabled();
        try {
            tm.setTextShadow(true);
            TextView tv = Ui.text(RuntimeEnvironment.getApplication(), "阴影开关测试", 16, Ui.ROLE_TEXT);
            assertTrue("默认应开启文字阴影", tm.textShadowEnabled());
            assertTrue("开启时文字应有阴影半径", tv.getShadowRadius() > 0f);

            tm.setTextShadow(false);
            assertFalse("关闭后开关状态应为 false", tm.textShadowEnabled());
            Ui.applyTextShadow(tv);
            assertEquals("关闭后文字不应再有阴影", 0f, tv.getShadowRadius(), 0f);

            // 重新开启并经过整树刷新（设置页 / 主界面收到主题通知时走的路径）
            tm.setTextShadow(true);
            Ui.applyTextShadow(tv);
            assertTrue("重新开启后文字应恢复阴影", tv.getShadowRadius() > 0f);
            assertTrue("重新开启后阴影偏移应恢复", tv.getShadowDy() > 0f);
        } finally {
            tm.setTextShadow(old);
        }
    }

    @Test
    public void glass_doesNotContinuouslyInvalidate() {
        GlassSurface pill = GlassKit.pill(RuntimeEnvironment.getApplication());
        assertFalse("玻璃不应开启动态背景无限重绘", pill.getEnableDynamicBackground());
    }

    @Test
    public void morph_dropletKeepsRoundShapeBeforeSettling() {
        // 水滴过渡：展开中段（t<0.58）轮廓圆角保持在短边一半，像水珠 / 胶囊一样圆润
        float mid = Morph.dropletRadiusAt(24f, 16f, 600f, 400f, 0.4f);
        assertEquals("水滴中段圆角应为短边的一半", 200f, mid, 0.5f);
        // 起点保持来源按钮的圆角，终点收成面板自身圆角
        assertEquals(24f, Morph.dropletRadiusAt(24f, 16f, 48f, 48f, 0f), 0.01f);
        assertEquals(16f, Morph.dropletRadiusAt(24f, 16f, 600f, 400f, 1f), 0.01f);
        // 后段圆角平滑收敛
        float late = Morph.dropletRadiusAt(24f, 16f, 600f, 400f, 0.8f);
        assertTrue("后段圆角应收敛到水滴与目标之间，实际 " + late, late < 200f && late > 16f);
        // 圆角在任何进度下都不超过轮廓短边的一半
        for (int i = 0; i <= 10; i++) {
            float t = i / 10f;
            float r = Morph.dropletRadiusAt(24f, 8f, 600f, 400f, t);
            assertTrue("圆角不应超过短边一半：t=" + t + " r=" + r, r <= 200f + 0.01f);
            assertTrue("圆角不应小于目标圆角：t=" + t, r >= 8f - 0.01f);
        }
    }

    @Test
    public void morph_remembersRecentSourceForComponentTransition() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
        View root = root(a);
        View btn = a.playButton();
        assertNotNull(btn);

        Morph.remember(btn);
        assertSame("最近点击的按钮应能被面板读取为形变起点", btn, Morph.recentSource(root, 5000));
        Morph.forget();
        assertNull("忘记来源后不应再返回", Morph.recentSource(root, 5000));

        // 来源存在时打开设置面板走形变路径，面板仍应正常出现
        View settings = findByDesc(root, "设置");
        assertNotNull(settings);
        Morph.remember(settings);
        settings.performClick();
        idle(400);
        assertTrue(a.isSettingsShowing());
        assertNotNull(a.sheetPanel());
        a.onBackPressed();
        idle(300);
        assertFalse("返回键应先关闭设置面板", a.isSettingsShowing());
    }

    @Test
    public void glassChanges_useDedicatedCoalescedChannel() {
        ThemeManager tm = ThemeManager.get(RuntimeEnvironment.getApplication());
        idle(80);
        final int[] themeCalls = {0};
        final int[] glassCalls = {0};
        ThemeManager.Listener l = () -> themeCalls[0]++;
        ThemeManager.GlassListener gl = () -> glassCalls[0]++;
        tm.addListener(l);
        tm.addGlassListener(gl);
        try {
            tm.glassChanged();
            tm.glassChanged();
            tm.glassChanged();
            idle(80);
            assertEquals("玻璃参数变化不应触发全量主题刷新（重建首页 / 重新着色文字）", 0, themeCalls[0]);
            assertTrue("连续多次玻璃参数变化应被合并通知而不是逐个刷新，实际=" + glassCalls[0],
                    glassCalls[0] >= 1 && glassCalls[0] <= 2);
        } finally {
            tm.removeListener(l);
            tm.removeGlassListener(gl);
        }
    }

    @Test
    public void embeddedGlassControls_avoidPerViewHardwareLayers() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
        findByDesc(root(a), "设置").performClick();
        idle(60);
        layout(a);
        View panel = a.sheetPanel();
        assertNotNull(panel);
        GlassTabs tabs = find(panel, GlassTabs.class);
        assertNotNull("设置面板应有分段选择", tabs);
        assertTrue("面板内控件应为内嵌自绘玻璃", tabs.isEmbedded());
        assertEquals("内嵌自绘玻璃不应各自占用一张硬件层纹理", View.LAYER_TYPE_NONE, tabs.getLayerType());
        GlassSwitch sw = find(panel, GlassSwitch.class);
        if (sw != null) {
            assertEquals("开关同样应直接画入父显示列表", View.LAYER_TYPE_NONE, sw.getLayerType());
        }
    }

    @Test
    public void morph_trackTouch_recordsPlainClickableAsSource() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
        View r = root(a);
        TextView plain = new TextView(a);
        plain.setClickable(true);
        plain.setText("普通按钮");
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(a, 140), Ui.dp(a, 48));
        lp.leftMargin = Ui.dp(a, 24);
        lp.topMargin = Ui.dp(a, 320);
        ((FrameLayout) r).addView(plain, lp);
        layout(a);
        int[] loc = new int[2];
        plain.getLocationOnScreen(loc);
        MotionEvent ev = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(),
                MotionEvent.ACTION_DOWN, loc[0] + 12, loc[1] + 12, 0);
        Morph.trackTouch(a, ev);
        ev.recycle();
        assertSame("普通可点击控件按下时也应被记录为水滴形变来源",
                plain, Morph.recentSource(a.getWindow().getDecorView(), 5000));
        Morph.forget();
    }

    @Test
    public void glassSurfaces_preferGpuPipelineAndCheapFallbackWithoutOwnLayer() {
        GlassSurface card = GlassKit.card(RuntimeEnvironment.getApplication());
        assertEquals("普通玻璃不再各自占用一张独立硬件层纹理", View.LAYER_TYPE_NONE, card.getLayerType());
        assertEquals("软件回退路径按 0.5 降采样（像素量降到 1/4）", 0.5f,
                card.getGlobalDownsampleFactor(), 0.001f);
        assertFalse("关闭高质量模糊，优先保证帧率", card.getHighQualityBlur());
        assertTrue("API 33+ 打开库的 GPU 渲染管线（AGSL 镜头 / 硬件模糊）",
                card.getUseHardwareBlurWhenPossible());
        assertFalse("关闭库自带的动态背景自循环重绘", card.getEnableDynamicBackground());
    }

    @Test
    public void playerGlass_samplesHiddenVideoLayerInsteadOfPerGlassBitmaps() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
        ViewGroup r = (ViewGroup) root(a);
        assertTrue("播放器根布局至少应有视频帧图层与视频视图", r.getChildCount() >= 2);
        View frameLayer = r.getChildAt(0);
        assertEquals("视频帧图层应位于最底层且不直接显示到屏幕", View.INVISIBLE, frameLayer.getVisibility());

        GlassSurface pill = a.progressPill();
        assertNotNull(pill);
        assertSame("玻璃背景源应为隐藏的整屏视频帧图层，而不是逐控件 CPU 位图",
                frameLayer, pill.getBackdropSource());
        assertEquals("播放器玻璃也不各自占用独立硬件层", View.LAYER_TYPE_NONE, pill.getLayerType());
        assertEquals(0.5f, pill.getGlobalDownsampleFactor(), 0.001f);

        View settingsBtn = a.settingsButton();
        assertTrue(settingsBtn instanceof GlassSurface);
        assertSame("圆形设置按钮同样采样整屏视频帧图层",
                frameLayer, ((GlassSurface) settingsBtn).getBackdropSource());
    }

    @Test
    public void backdrop_attachKeepsSingleHiddenLayerAtBottom() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerBackdrop backdrop = new PlayerBackdrop(c);
        FrameLayout root = new FrameLayout(c);
        View other = new View(c);
        root.addView(other);
        backdrop.attach(root);
        backdrop.attach(root);
        assertEquals("重复挂载不应增加同名图层", 2, root.getChildCount());
        assertSame("视频帧图层应被放到最底层", backdrop.layer(), root.getChildAt(0));
        assertEquals(View.INVISIBLE, backdrop.layer().getVisibility());
    }

    @Test
    public void settingsPanel_freezesBackdropWhileInnerListScrolls() {
        VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
        findByDesc(root(a), "设置").performClick();
        idle(60);
        layout(a);
        GlassSurface panel = a.sheetPanel();
        assertNotNull(panel);
        ScrollView sv = find(panel, ScrollView.class);
        assertNotNull("设置面板内应有可滚动列表", sv);
        assertFalse("未滚动时面板玻璃正常重采样", panel.isBackdropFrozen());

        int range = Math.max(0, sv.getChildAt(0).getHeight() - sv.getHeight());
        sv.scrollTo(0, Math.max(80, range / 2));
        assertTrue("面板内部滚动时应冻结玻璃重采样，避免滚一下重采一次整块面板",
                panel.isBackdropFrozen());

        idle(120);
        assertFalse("停止滚动约 70ms 后应解冻并补一次绘制", panel.isBackdropFrozen());
    }

    @Test
    public void playerUiScale_isPersistedAndClamped() {
        Context c = RuntimeEnvironment.getApplication();
        PlayerSettings ps = new PlayerSettings(c);
        try {
            ps.setUiScale(1.3f);
            assertEquals(1.3f, new PlayerSettings(c).uiScale(), 0.001f);
            ps.setUiScale(5f);
            assertEquals("超过上限应夹到 140%", 1.4f, new PlayerSettings(c).uiScale(), 0.001f);
            ps.setUiScale(0.1f);
            assertEquals("低于下限应夹到 80%", 0.8f, new PlayerSettings(c).uiScale(), 0.001f);
        } finally {
            ps.setUiScale(1f);
        }
    }

    @Test
    public void playerSettings_sliderResizesChromeAndKeepsPanelOpen() {
        Context c = RuntimeEnvironment.getApplication();
        new PlayerSettings(c).setUiScale(1f);
        try {
            VideoPlayerActivity a = startDemo(VIDEO_URL, "演示");
            layout(a);
            assertEquals("默认组件大小：退出圆钮 44dp",
                    Math.round(Ui.dp(a, 44)), a.exitButton().getLayoutParams().height);

            findByDesc(root(a), "设置").performClick();
            idle(60);
            layout(a);
            View sliderView = findByDesc(root(a), "组件大小");
            assertTrue("播放器设置应提供组件大小滑块", sliderView instanceof GlassSlider);
            GlassSlider slider = (GlassSlider) sliderView;
            long t = SystemClock.uptimeMillis();
            float x = slider.getWidth() - 1f, y = slider.getHeight() / 2f;
            MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
            slider.dispatchTouchEvent(down);
            down.recycle();
            MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
            slider.dispatchTouchEvent(up);
            up.recycle();

            idle(200);
            layout(a);
            float scale = new PlayerSettings(c).uiScale();
            assertEquals("拖到最右应保存为 140%", 1.4f, scale, 0.06f);
            assertEquals("顶部退出圆钮应随组件大小放大",
                    Math.round(Ui.dp(a, 44) * scale), a.exitButton().getLayoutParams().height, 1);
            assertEquals("底部进度胶囊应随组件大小放大",
                    Math.round(Ui.dp(a, 58) * scale), a.progressPill().getLayoutParams().height, 1);
            assertTrue("重建控件不应关闭正在拖动的设置面板", a.isSettingsShowing());
            assertNotNull(a.sheetPanel());
        } finally {
            new PlayerSettings(c).setUiScale(1f);
        }
    }

    @Test
    public void morph_springCurveHasBoundedOvershootAndSettles() {
        assertEquals("弹簧起点应为 0", 0f, Morph.spring(0f), 0.0005f);
        assertEquals("弹簧终点应稳定在 1", 1f, Morph.spring(1f), 0.0005f);
        float max = 0f;
        float min = 1f;
        for (int i = 1; i <= 100; i++) {
            float v = Morph.spring(i / 100f);
            assertTrue("弹簧进度不应为负：t=" + i, v >= 0f);
            max = Math.max(max, v);
            if (i > 50) min = Math.min(min, v);
        }
        assertTrue("Q 弹曲线应有明显过冲，实际最大 " + max, max > 1.03f && max < 1.10f);
        assertTrue("过冲后应轻微回落收敛，实际最小 " + min, min < 1.001f && min > 0.97f);
        assertTrue("前段应快速到位，t=0.3 时实际 " + Morph.spring(0.3f),
                Morph.spring(0.3f) > 0.95f);
    }
}
