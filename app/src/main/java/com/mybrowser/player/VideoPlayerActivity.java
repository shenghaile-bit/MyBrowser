package com.mybrowser.player;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import com.mybrowser.R;
import com.mybrowser.core.AccountManager;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.DownloadStore;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.PlayerSettings;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.ui.GlassButton;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.ui.GlassSurface;
import com.mybrowser.ui.GlassTabs;
import com.mybrowser.ui.Morph;
import com.mybrowser.ui.Sheets;
import com.mybrowser.ui.Ui;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MyBrowser 自有视频播放器（2.5 起界面仿地址栏式极简布局）。
 *
 * <p>全屏播放网页视频或直接打开的视频链接，玻璃控件与浏览器组件库保持一致：
 * 左上角是圆形液态玻璃退出按钮，顶部居中是与地址胶囊同款的「当前播放内容」胶囊；
 * 底部是一条进度胶囊（内含快退 10 秒 / 播放暂停 / 快进 10 秒三个纯图标按钮、时间文字与
 * 曲线形进度条，触摸拖动即可跳转），其右侧是圆形液态玻璃设置按钮。
 * 下载、收藏、转发、倍速、循环、进度记忆、自动横屏、画面比例、液态玻璃开关等都收进设置面板，
 * 不再在画面上堆叠一排胶囊玻璃，整体观感与浏览器的网址栏一致。
 * 玻璃的背景采样直接取自当前视频帧（{@link PlayerBackdrop}），因此控件会实时折射、模糊画面本身。
 *
 * <p>主要功能：播放 / 暂停、±10 秒快进快退、曲线进度拖动、倍速（0.5x~2x）、循环、记住播放进度、
 * 下载（接入浏览器下载管理）、收藏（与浏览器书签同步）、转发分享、画面比例、双击快进快退、长按 2 倍速。
 * 液态玻璃开关与浏览器「设置 › 液态玻璃」共用同一份 {@link ThemeManager} 配置，任一处修改全局同步。
 */
public class VideoPlayerActivity extends Activity implements ThemeManager.Listener, ThemeManager.GlassListener, TextureView.SurfaceTextureListener {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_REFERER = "referer";
    public static final String EXTRA_POSITION = "position";
    /** 提示的 MIME（嗅探到的真实流地址会带上，帮助选择 HLS / DASH 播放源）。 */
    public static final String EXTRA_MIME = "mime";
    /** 仅供截图 / 自动化测试：不加载网络视频，使用内置演示画面。 */
    public static final String EXTRA_DEMO = "demo";

    public static final long SEEK_STEP_MS = 10000L;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
    private static final String[] SPEED_LABELS = {"0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "2.0x"};
    private static final int AUTO_HIDE_MS = 3600;
    private static final long DEMO_DURATION = 12 * 60 * 1000L + 34 * 1000L;
    private static final long DEMO_START = 3 * 60 * 1000L + 18 * 1000L;

    private ThemeManager theme;
    private PlayerSettings settings;
    private PrivacyPolicy privacy;
    private BookmarkStore bookmarkStore;
    private ExoPlayer exo;
    private int sourceKind = VideoUrls.KIND_PROGRESSIVE;
    private final java.util.HashSet<Integer> triedKinds = new java.util.HashSet<>();
    private PlayerBackdrop backdrop;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint demoPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private String url = "";
    private String title = "";
    private String referer = "";
    private String mime = "";
    private boolean demo;
    private long pendingSeek;
    private long duration;
    private long position;
    private float speed = 1f;
    private boolean prepared;
    private boolean playing;
    private boolean completed;
    private boolean errorState;
    private boolean controlsVisible = true;
    private boolean sheetShowing;
    private boolean tempSpeed;
    private boolean autoLandscapeDone;

    private FrameLayout root;
    private FrameLayout chrome;
    private FrameLayout controls;
    private FrameLayout topBar;
    private LinearLayout bottomBar;
    private FrameLayout sheetOverlay;
    private GlassSurface sheetPanel;
    private View settingsSource;
    private MaxScroll sheetScroll;
    private final Runnable unfreezeSheet = () -> {
        if (sheetPanel != null) sheetPanel.setBackdropFrozen(false);
    };
    private TextureView texture;
    private DemoView demoView;
    private View touchLayer;

    private GlassSurface statusPill, hintPill, progressPill, titlePill;
    private TextView statusText, hintText, titleText, timeText;
    private CurveSeekBar seekBar;

    /** 左上角退出圆钮；底部进度胶囊右侧的设置圆钮（与地址栏胶囊配套的圆形液态玻璃）。 */
    private GlassButton exitButton, settingsButton;
    /** 集成在底部进度胶囊里的快退 / 播放暂停 / 快进：纯图标，与网址栏的刷新 / 标签图标风格一致，不再各自套胶囊。 */
    private ImageView rewindButton, playButton, forwardButton;
    /** 设置面板里的操作按钮（下载 / 收藏 / 转发）；收藏的图标与文字引用用于切换状态。 */
    private GlassButton downloadButton, bookmarkButton, shareButton;
    private ImageView bookmarkButtonIcon;
    private TextView bookmarkButtonText;
    private FrameLayout.LayoutParams hintLp;

    private int topInset = -1, bottomInset = -1, leftInset = -1, rightInset = -1;
    private GestureDetector detector;

    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private final AudioManager.OnAudioFocusChangeListener focusListener = focus -> {
        if (focus == AudioManager.AUDIOFOCUS_LOSS || focus == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (playing) pauseInternal();
        }
    };

    // ================================================================ 生命周期

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        theme = ThemeManager.get(this);
        theme.addListener(this);
        theme.addGlassListener(this);
        settings = new PlayerSettings(this);
        privacy = new PrivacyPolicy(this);
        bookmarkStore = new BookmarkStore(this, new AccountManager(this).scope());

        Intent it = getIntent();
        url = it.getStringExtra(EXTRA_URL);
        if (url == null) url = "";
        referer = it.getStringExtra(EXTRA_REFERER);
        if (referer == null) referer = "";
        mime = it.getStringExtra(EXTRA_MIME);
        if (mime == null) mime = "";
        title = VideoUrls.displayTitle(it.getStringExtra(EXTRA_TITLE), url, null);
        demo = it.getBooleanExtra(EXTRA_DEMO, false);
        pendingSeek = it.getLongExtra(EXTRA_POSITION, 0);
        speed = settings.speed();
        if (!demo && pendingSeek <= 0 && settings.resume()) {
            pendingSeek = settings.position(url);
        }

        backdrop = new PlayerBackdrop(this);
        backdrop.setDemo(demo);
        backdrop.setScaleMode(settings.scaleMode());

        setupWindow();
        buildUi();
        setupGestures();
        updateTitle();
        updateAll();
        Ui.disableFocusHighlight(root);

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }

        if (demo) {
            startDemo();
        } else if (texture != null) {
            texture.setSurfaceTextureListener(this);
        }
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
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        hideSystemBars();
    }

    private void hideSystemBars() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController ctl = getWindow().getInsetsController();
                if (ctl != null) {
                    ctl.hide(WindowInsets.Type.systemBars());
                    ctl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                View decor = getWindow().getDecorView();
                decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        // 回到播放器时同步设置（倍速 / 画面比例可能被修改过）
        float s = settings.speed();
        if (Math.abs(s - speed) > 0.001f) speed = s;
        int mode = settings.scaleMode();
        if (mode != backdrop.scaleMode()) {
            backdrop.setScaleMode(mode);
            if (texture != null) backdrop.applyTransform(texture);
            if (demoView != null) demoView.invalidate();
        }
        updateAll();
        grabFrameAndRefresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (playing) pauseInternal();
        savePositionNow();
    }

    @Override
    protected void onStop() {
        super.onStop();
        savePositionNow();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        tickerOn = false;
        frameLoopOn = false;
        theme.removeListener(this);
        theme.removeGlassListener(this);
        releasePlayer();
        abandonAudioFocus();
        if (backdrop != null) backdrop.release();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (sheetShowing) hideSettings();
        if (root != null) root.requestApplyInsets();
        if (demoView != null) demoView.invalidate();
        if (texture != null) {
            texture.post(() -> {
                if (backdrop != null && texture != null) {
                    backdrop.setViewSize(texture.getWidth(), texture.getHeight());
                    backdrop.applyTransform(texture);
                    grabFrameAndRefresh();
                }
            });
        }
    }

    @Override
    public void onThemeChanged() {
        if (isFinishing() || isDestroyed()) return;
        GlassKit.refreshTheme(root);
        Ui.disableFocusHighlight(root);
        updateAll();
        grabFrameAndRefresh();
    }

    @Override
    public void onGlassChanged() {
        if (isFinishing() || isDestroyed() || root == null) return;
        GlassKit.refreshGlassParams(root);
        grabFrameAndRefresh();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        Morph.trackTouch(this, ev);
        return super.dispatchTouchEvent(ev);
    }

    /** 播放器退出时与二级页面统一：水滴收拢 + 淡出。 */
    @Override
    public void finish() {
        super.finish();
        try {
            overridePendingTransition(android.R.anim.fade_in, R.anim.droplet_out);
        } catch (Throwable ignored) {
        }
    }

    private void handleBack() {
        if (sheetShowing) {
            hideSettings();
            return;
        }
        finishPlayer();
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    private void finishPlayer() {
        if (isFinishing()) return;
        if (sheetShowing) hideSettings();
        savePositionNow();
        finish();
    }

    // ================================================================ 界面

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setClipChildren(false);
        // 隐藏的整屏视频帧图层放在最底层：所有播放器玻璃都把它当作背景采样源，
        // API 33+ 直接由 GPU 渲染模糊 / 折射，避免逐控件 CPU 位图裁剪与软件模糊。
        backdrop.attach(root);

        if (demo) {
            demoView = new DemoView(this);
            root.addView(demoView, new FrameLayout.LayoutParams(MATCH, MATCH));
        } else {
            texture = new TextureView(this);
            root.addView(texture, new FrameLayout.LayoutParams(MATCH, MATCH));
        }

        // 手势层：接收单击 / 双击 / 长按，控件层在其上方
        touchLayer = new View(this);
        touchLayer.setClickable(true);
        root.addView(touchLayer, new FrameLayout.LayoutParams(MATCH, MATCH));

        // 状态胶囊与播放控件放在同一层：修改「组件大小」时可整体重建而不影响设置面板
        chrome = new FrameLayout(this);
        chrome.setClipChildren(false);
        root.addView(chrome, new FrameLayout.LayoutParams(MATCH, MATCH));

        buildStatusPill();
        buildControls();

        // 设置面板层（在控件层之上）
        sheetOverlay = new FrameLayout(this);
        sheetOverlay.setVisibility(View.GONE);
        root.addView(sheetOverlay, new FrameLayout.LayoutParams(MATCH, MATCH));

        buildHintPill();

        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
                left = bars.left;
                right = bars.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            applyInsets(top, bottom, left, right);
            return insets;
        });
        // 部分机型 / 测试环境不会主动派发 insets：先按 0 应用一次默认边距
        applyInsets(0, 0, 0, 0);
    }

    /** 播放器界面组件缩放比例（0.8~1.4，默认 1.0），在播放器设置里自定义。 */
    private float uiScale() {
        return settings == null ? 1f : settings.uiScale();
    }

    /** 按界面缩放比例换算 dp（组件大小自定义）。 */
    private int sdp(int dp) {
        return Math.round(Ui.dp(this, dp) * uiScale());
    }

    /** 按界面缩放比例换算 sp。 */
    private float ssp(float sp) {
        return sp * uiScale();
    }

    private void buildStatusPill() {
        // 状态胶囊：加载中 / 缓冲中 / 播放失败（可点击重试）
        statusPill = GlassKit.pill(this);
        backdrop.bind(statusPill);
        statusText = Ui.text(this, "", ssp(13f), Ui.ROLE_TEXT);
        Ui.medium(statusText);
        statusText.setGravity(Gravity.CENTER);
        statusText.setLineSpacing(0f, 1.15f);
        statusText.setPadding(sdp(20), sdp(11), sdp(20), sdp(11));
        statusPill.addView(statusText, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
        statusPill.setVisibility(View.GONE);
        chrome.addView(statusPill, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
    }

    private void buildControls() {
        float scale = uiScale();
        controls = new FrameLayout(this);
        controls.setClipChildren(false);
        chrome.addView(controls, new FrameLayout.LayoutParams(MATCH, MATCH));

        // ---------- 顶栏：左上角退出圆钮 + 当前播放内容胶囊（仿地址栏胶囊） ----------
        topBar = new FrameLayout(this);
        controls.addView(topBar, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP));

        exitButton = GlassKit.button(this, R.drawable.ic_close, Math.round(44 * scale), "退出", Ui.ROLE_TEXT);
        backdrop.bind(exitButton);
        exitButton.setOnClickListener(v -> {
            userInteracted();
            finishPlayer();
        });
        topBar.addView(exitButton, new FrameLayout.LayoutParams(
                sdp(44), sdp(44), Gravity.START | Gravity.CENTER_VERTICAL));

        titlePill = GlassKit.pill(this);
        backdrop.bind(titlePill);
        LinearLayout titleRow = Ui.row(this);
        titleRow.setGravity(Gravity.CENTER);
        titleRow.setPadding(sdp(12), 0, sdp(14), 0);
        ImageView titleIcon = Ui.icon(this, R.drawable.ic_video, Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams tilp = new LinearLayout.LayoutParams(sdp(15), sdp(15));
        tilp.rightMargin = sdp(7);
        tilp.gravity = Gravity.CENTER_VERTICAL;
        titleRow.addView(titleIcon, tilp);
        titleText = Ui.text(this, "", ssp(13f), Ui.ROLE_TEXT);
        Ui.medium(titleText);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(titleText, new LinearLayout.LayoutParams(WRAP, WRAP));
        titlePill.addView(titleRow, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        FrameLayout.LayoutParams ttlp = new FrameLayout.LayoutParams(MATCH, sdp(44), Gravity.CENTER);
        ttlp.leftMargin = sdp(68);
        ttlp.rightMargin = sdp(68);
        topBar.addView(titlePill, ttlp);

        // ---------- 底部：进度胶囊（快退 / 播放暂停 / 快进 + 曲线进度条） + 右侧设置圆钮 ----------
        bottomBar = Ui.row(this);
        controls.addView(bottomBar, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));

        progressPill = GlassKit.pill(this);
        backdrop.bind(progressPill);
        LinearLayout pillCol = Ui.col(this);
        pillCol.setGravity(Gravity.CENTER_VERTICAL);
        // 左右对称内边距，保证控制按钮组与胶囊中心严格对齐
        pillCol.setPadding(sdp(12), sdp(2), sdp(12), sdp(2));

        // 快退 / 播放暂停 / 快进 三个按钮居中排列；时间显示靠右，不挤压中间按钮
        FrameLayout controlRow = new FrameLayout(this);
        LinearLayout controlGroup = Ui.row(this);
        controlGroup.setGravity(Gravity.CENTER_VERTICAL);

        rewindButton = seekIcon(R.drawable.ic_fast_rewind, "快退 10 秒", () -> seekBy(-SEEK_STEP_MS));
        controlGroup.addView(rewindButton, new LinearLayout.LayoutParams(sdp(34), sdp(32)));

        playButton = Ui.icon(this, R.drawable.ic_play, Ui.ROLE_TEXT);
        int playPad = sdp(4);
        playButton.setPadding(playPad, playPad, playPad, playPad);
        playButton.setClickable(true);
        playButton.setContentDescription("播放");
        playButton.setOnClickListener(v -> {
            userInteracted();
            togglePlay();
        });
        controlGroup.addView(playButton, new LinearLayout.LayoutParams(sdp(38), sdp(32)));

        forwardButton = seekIcon(R.drawable.ic_fast_forward, "快进 10 秒", () -> seekBy(SEEK_STEP_MS));
        controlGroup.addView(forwardButton, new LinearLayout.LayoutParams(sdp(34), sdp(32)));
        controlRow.addView(controlGroup, new FrameLayout.LayoutParams(WRAP, MATCH, Gravity.CENTER));

        timeText = Ui.text(this, "", ssp(11f), Ui.ROLE_TEXT);
        Ui.medium(timeText);
        timeText.setGravity(Gravity.END);
        timeText.setSingleLine(true);
        // 平时不显示时长，只在拖动进度条时临时显示当前时间 / 总时长
        timeText.setVisibility(View.GONE);
        FrameLayout.LayoutParams timeLp = new FrameLayout.LayoutParams(WRAP, MATCH, Gravity.END | Gravity.CENTER_VERTICAL);
        controlRow.addView(timeText, timeLp);
        pillCol.addView(controlRow, new LinearLayout.LayoutParams(MATCH, sdp(32)));

        seekBar = new CurveSeekBar(this);
        seekBar.setContentDescription("播放进度");
        seekBar.setListener(new CurveSeekBar.Listener() {
            @Override
            public void onScrubStart() {
                userInteracted();
                handler.removeCallbacks(hideRunnable);
                showScrubTime(position);
            }

            @Override
            public void onScrub(float fraction) {
                if (duration > 0) showScrubTime((long) (fraction * duration));
            }

            @Override
            public void onScrubEnd(float fraction) {
                if (duration > 0) seekToInternal((long) (fraction * duration));
                hideScrubTime();
                userInteracted();
            }
        });
        pillCol.addView(seekBar, new LinearLayout.LayoutParams(MATCH, sdp(22)));
        progressPill.addView(pillCol, new FrameLayout.LayoutParams(MATCH, MATCH));
        bottomBar.addView(progressPill, new LinearLayout.LayoutParams(0, sdp(58), 1f));

        settingsButton = GlassKit.button(this, R.drawable.ic_settings, Math.round(48 * scale), "设置", Ui.ROLE_TEXT);
        backdrop.bind(settingsButton);
        settingsButton.setOnClickListener(v -> {
            userInteracted();
            showSettings();
        });
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(sdp(48), sdp(48));
        setLp.leftMargin = sdp(10);
        bottomBar.addView(settingsButton, setLp);

        controls.setVisibility(controlsVisible ? View.VISIBLE : View.INVISIBLE);
        controls.setAlpha(controlsVisible ? 1f : 0f);
    }

    private void buildHintPill() {
        // 轻提示胶囊（快进 / 已收藏 / 已加入下载等）：挂在最上层，打开设置面板时也看得到
        hintPill = GlassKit.pill(this);
        backdrop.bind(hintPill);
        hintText = Ui.text(this, "", ssp(12f), Ui.ROLE_TEXT);
        Ui.medium(hintText);
        hintText.setGravity(Gravity.CENTER);
        hintText.setPadding(sdp(16), sdp(8), sdp(16), sdp(8));
        hintPill.addView(hintText, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
        hintPill.setVisibility(View.GONE);
        hintLp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hintLp.topMargin = Math.max(0, topInset) + sdp(70);
        root.addView(hintPill, hintLp);
    }

    /** 组件大小 / 屏幕边距变化后，按当前比例重新应用顶栏、底栏与轻提示的内边距。 */
    private void applyChromeInsets() {
        int top = Math.max(0, topInset), bottom = Math.max(0, bottomInset);
        int left = Math.max(0, leftInset), right = Math.max(0, rightInset);
        if (topBar != null) {
            topBar.setPadding(sdp(14) + left, top + sdp(10), sdp(14) + right, sdp(2));
        }
        if (bottomBar != null) {
            bottomBar.setPadding(sdp(14) + left, 0, sdp(14) + right, bottom + sdp(12));
        }
        if (hintPill != null && hintLp != null) {
            hintLp.topMargin = top + sdp(70);
            hintPill.setLayoutParams(hintLp);
        }
    }

    /**
     * 按新的组件大小重建播放界面控件（顶栏 / 底栏 / 状态与轻提示）。
     * 设置面板是 root 的独立子层，重建控件不会打断面板里的滑块拖动。
     */
    private void rebuildChrome() {
        if (chrome == null || isFinishing() || isDestroyed()) return;
        String statusMsg = null;
        boolean statusErr = errorState;
        if (statusPill != null && statusPill.getVisibility() == View.VISIBLE && statusText != null) {
            statusMsg = statusText.getText().toString();
        }
        String hintMsg = null;
        boolean hintShown = hintPill != null && hintPill.getVisibility() == View.VISIBLE && hintText != null;
        if (hintShown) hintMsg = hintText.getText().toString();

        chrome.removeAllViews();
        buildStatusPill();
        buildControls();
        if (statusMsg != null && !statusMsg.isEmpty()) showStatus(statusMsg, statusErr);

        if (hintPill != null) root.removeView(hintPill);
        buildHintPill();
        if (hintShown && hintMsg != null) {
            hintText.setText(hintMsg);
            hintPill.setVisibility(View.VISIBLE);
            hintPill.setAlpha(1f);
            handler.removeCallbacks(hideHintRunnable);
            handler.postDelayed(hideHintRunnable, 1300);
        }

        applyChromeInsets();
        updateAll();
        if (controlsVisible) {
            grabFrameAndRefresh();
        }
    }

    private final Runnable rebuildChromeRunnable = this::rebuildChrome;

    /** 拖动「组件大小」滑块时合并重建，只按最后一次数值布局一次。 */
    private void scheduleChromeRebuild() {
        handler.removeCallbacks(rebuildChromeRunnable);
        handler.postDelayed(rebuildChromeRunnable, 60);
    }

    /** 进度胶囊里的纯图标按钮（无独立玻璃底，与网址栏里的刷新 / 标签图标一致）。 */
    private ImageView seekIcon(int res, String desc, Runnable action) {
        ImageView iv = Ui.icon(this, res, Ui.ROLE_TEXT);
        int p = sdp(6);
        iv.setPadding(p, p, p, p);
        iv.setClickable(true);
        iv.setContentDescription(desc);
        iv.setOnClickListener(v -> {
            userInteracted();
            action.run();
        });
        return iv;
    }

    /** 设置面板里的操作按钮（内嵌玻璃片 + 图标 + 文字），与其他面板内的按钮风格一致。 */
    private GlassButton actionButton(int iconRes, String text, Runnable action) {
        LinearLayout content = Ui.row(this);
        content.setGravity(Gravity.CENTER);
        content.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        ImageView ic = Ui.icon(this, iconRes, Ui.ROLE_TEXT);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16));
        ilp.gravity = Gravity.CENTER_VERTICAL;
        ilp.rightMargin = Ui.dp(this, 5);
        content.addView(ic, ilp);
        TextView tv = Ui.text(this, text, 13, Ui.ROLE_TEXT);
        Ui.medium(tv);
        tv.setSingleLine(true);
        content.addView(tv, new LinearLayout.LayoutParams(WRAP, WRAP));
        GlassButton b = GlassKit.wrapButton(this, content, text, -0.04f);
        b.setOnClickListener(v -> {
            userInteracted();
            action.run();
        });
        return b;
    }

    /** 当前时间 / 总时长文本，例如 "03:18 / 12:34"。 */
    private String timeLabel(long posMs) {
        long p = Math.max(0, duration > 0 ? Math.min(posMs, duration) : posMs);
        return fmt(p) + " / " + (duration > 0 ? fmt(duration) : "--:--");
    }

    private void applyInsets(int top, int bottom, int left, int right) {
        if (top == topInset && bottom == bottomInset && left == leftInset && right == rightInset) return;
        topInset = top;
        bottomInset = bottom;
        leftInset = left;
        rightInset = right;
        applyChromeInsets();
    }

    private final class DemoView extends View {
        DemoView(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            backdrop.setViewSize(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(0xFF000000);
            Bitmap b = backdrop.demoFrame();
            RectF dr = backdrop.displayRect();
            if (b != null && !b.isRecycled()) canvas.drawBitmap(b, null, dr, demoPaint);
        }
    }

    // ================================================================ 播放内核

    private void startDemo() {
        prepared = true;
        playing = true;
        duration = DEMO_DURATION;
        position = pendingSeek > 0 ? Math.min(pendingSeek, duration - 1000) : DEMO_START;
        pendingSeek = 0;
        backdrop.setVideoSize(1920, 1080);
        hideStatus();
        updateAll();
        startTicker();
        grabFrameAndRefresh();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        backdrop.setViewSize(width, height);
        if (texture != null) backdrop.applyTransform(texture);
        if (!demo) openPlayer();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        backdrop.setViewSize(width, height);
        if (texture != null) backdrop.applyTransform(texture);
        grabFrameAndRefresh();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        releasePlayer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        // 画面更新由 frameRunnable 节流抓帧，这里不处理
    }

    /**
     * 播放内核：Media3 ExoPlayer。
     * 相比系统 MediaPlayer：原生支持 HLS（m3u8，含多码率 / AES-128 / fMP4）与 DASH（mpd），
     * 支持自定义 Referer / Cookie / UA 请求头、跨协议重定向，并能在容器类型识别错误时自动换一种源重试。
     */
    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_BUFFERING) {
                if (!prepared) showStatus("正在加载视频…", false);
                else if (playing && !errorState) showStatus("缓冲中…", false);
            } else if (state == Player.STATE_READY) {
                if (!prepared) onEngineReady();
                else if (!errorState) hideStatus();
            } else if (state == Player.STATE_ENDED) {
                onCompletion();
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlayingNow) {
            if (isPlayingNow && !playing) {
                playing = true;
                completed = false;
                setKeepScreenOn(true);
                updateAll();
                startTicker();
                startFrameLoop();
                userInteracted();
            }
        }

        @Override
        public void onVideoSizeChanged(VideoSize size) {
            int vw = Math.round(size.width * Math.max(0.01f, size.pixelWidthHeightRatio));
            int vh = size.height;
            if (vw > 0 && vh > 0) {
                backdrop.setVideoSize(vw, vh);
                if (texture != null) backdrop.applyTransform(texture);
                grabFrameAndRefresh();
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            onEngineError(error);
        }
    };

    private void openPlayer() {
        releasePlayer();
        if (url.isEmpty() || !VideoUrls.isPlayable(url)) {
            showStatus(VideoUrls.isEmbeddedStream(url)
                    ? "该视频为网页内嵌流媒体（MSE）\n暂不支持直接播放，可在页面视频列表选择嗅探到的流地址"
                    : "视频地址无效", true);
            return;
        }
        triedKinds.clear();
        startEngine(VideoUrls.sourceKindFor(url, mime));
    }

    /** 用指定类型的播放源启动 ExoPlayer（渐进式 / HLS / DASH）。 */
    private void startEngine(int kind) {
        releasePlayer();
        sourceKind = kind;
        triedKinds.add(kind);
        errorState = false;
        showStatus("正在加载视频…", false);
        try {
            Map<String, String> headers = new HashMap<>();
            if (!referer.isEmpty()) headers.put("Referer", referer);
            if (privacy.allowCookie) {
                try {
                    String cookie = CookieManager.getInstance().getCookie(url);
                    if (cookie != null && !cookie.isEmpty()) headers.put("Cookie", cookie);
                } catch (Throwable ignored) {
                }
            }
            String ua = "";
            try {
                ua = WebSettings.getDefaultUserAgent(this);
            } catch (Throwable ignored) {
            }
            DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                    .setUserAgent(ua == null || ua.isEmpty() ? "MyBrowser" : ua)
                    .setDefaultRequestProperties(headers)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15000)
                    .setReadTimeoutMs(20000);
            DefaultDataSource.Factory dataFactory = new DefaultDataSource.Factory(this, httpFactory);

            MediaItem item = new MediaItem.Builder().setUri(Uri.parse(url)).build();
            MediaSource source;
            if (kind == VideoUrls.KIND_HLS) {
                source = new HlsMediaSource.Factory(dataFactory).createMediaSource(item);
            } else if (kind == VideoUrls.KIND_DASH) {
                source = new DashMediaSource.Factory(dataFactory).createMediaSource(item);
            } else {
                source = new ProgressiveMediaSource.Factory(dataFactory).createMediaSource(item);
            }

            exo = new ExoPlayer.Builder(this).build();
            exo.addListener(playerListener);
            exo.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(), false);
            exo.setHandleAudioBecomingNoisy(true);
            if (texture != null) exo.setVideoTextureView(texture);
            exo.setRepeatMode(settings.loop() ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            exo.setPlaybackParameters(new PlaybackParameters(speed, 1f));
            exo.setMediaSource(source);
            exo.setPlayWhenReady(true);
            exo.prepare();
        } catch (Throwable t) {
            releasePlayer();
            showStatus("无法播放该视频\n链接可能已失效，或设备不支持该格式\n点击重试", true);
        }
    }

    /** ExoPlayer 进入可播放状态：读取时长 / 画面尺寸，恢复上次进度并开始播放。 */
    private void onEngineReady() {
        if (exo == null) return;
        prepared = true;
        errorState = false;
        long d = exo.getDuration();
        duration = (d == C.TIME_UNSET || d < 0) ? 0 : d;
        VideoSize vs = exo.getVideoSize();
        int vw = Math.round(vs.width * Math.max(0.01f, vs.pixelWidthHeightRatio));
        int vh = vs.height;
        if (vw > 0 && vh > 0) {
            backdrop.setVideoSize(vw, vh);
            if (texture != null) backdrop.applyTransform(texture);
        }
        // 横屏视频 + 竖屏进入：按设置自动切到横屏
        if (settings.autoLandscape() && !autoLandscapeDone && vw > vh && isPortrait()) {
            autoLandscapeDone = true;
            try {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } catch (Throwable ignored) {
            }
        }
        if (pendingSeek > 0 && (duration <= 0 || pendingSeek < duration - 1500)) {
            try {
                exo.seekTo(Math.max(0, pendingSeek));
            } catch (Throwable ignored) {
            }
            position = pendingSeek;
            if (pendingSeek > 5000) flashHint("已从上次位置继续播放");
        }
        pendingSeek = 0;
        try {
            exo.play();
            playing = true;
            applySpeedInternal();
        } catch (Throwable t) {
            playing = false;
            showStatus("播放失败，点击重试", true);
            updateAll();
            return;
        }
        setKeepScreenOn(true);
        requestAudioFocus();
        hideStatus();
        updateAll();
        startTicker();
        startFrameLoop();
        userInteracted();
        grabFrameAndRefresh();
    }

    /** 当前容器类型解析失败时，按顺序尝试另一种源（无扩展名的 m3u8 / mpd 地址常需要这样）。 */
    private int nextKindToTry() {
        int[] order;
        if (sourceKind == VideoUrls.KIND_HLS) {
            order = new int[]{VideoUrls.KIND_PROGRESSIVE, VideoUrls.KIND_DASH};
        } else if (sourceKind == VideoUrls.KIND_DASH) {
            order = new int[]{VideoUrls.KIND_HLS, VideoUrls.KIND_PROGRESSIVE};
        } else {
            order = new int[]{VideoUrls.KIND_HLS, VideoUrls.KIND_DASH};
        }
        for (int k : order) {
            if (!triedKinds.contains(k)) return k;
        }
        return -1;
    }

    private void onEngineError(PlaybackException error) {
        int code = error == null ? PlaybackException.ERROR_CODE_UNSPECIFIED : error.errorCode;
        boolean containerIssue = code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE;
        // 尚未播起来且是容器识别问题：换一种源类型再试（最多 3 种），提高无扩展名流地址的可播率
        if (!prepared && containerIssue) {
            final int next = nextKindToTry();
            if (next >= 0) {
                if (position > 0) pendingSeek = position;
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    startEngine(next);
                });
                return;
            }
        }
        playing = false;
        prepared = false;
        setKeepScreenOn(false);
        stopTicker();
        stopFrameLoop();
        showStatus(playbackErrorText(error), true);
        updateAll();
        showControls();
        handler.removeCallbacks(hideRunnable);
    }

    private static String playbackErrorText(PlaybackException error) {
        if (error == null) return "无法播放该视频\n点击重试";
        int code = error.errorCode;
        if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                || code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) {
            int status = 0;
            for (Throwable c = error.getCause(); c != null; c = c.getCause()) {
                if (c instanceof HttpDataSource.InvalidResponseCodeException) {
                    status = ((HttpDataSource.InvalidResponseCodeException) c).responseCode;
                    break;
                }
            }
            if (status == 403) return "服务器拒绝访问（HTTP 403）\n链接可能需要登录或已过期\n点击重试";
            if (status == 404) return "视频不存在（HTTP 404）\n点击重试";
            if (status > 0) return "服务器返回错误（HTTP " + status + "）\n点击重试";
            return "无法访问视频地址\n点击重试";
        }
        if (code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return "网络连接失败，请检查网络后重试";
        }
        if (code == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED) {
            return "该视频地址不允许明文 HTTP 访问\n点击重试";
        }
        if (code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || code == PlaybackException.ERROR_CODE_DECODING_FAILED
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES) {
            return "设备解码器不支持该视频编码\n点击重试";
        }
        if (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED) {
            return "视频流格式无法解析\n链接可能已失效、加密或需要登录\n点击重试";
        }
        return "无法播放该视频\n链接可能已失效，或设备不支持该格式\n点击重试";
    }

    private void releasePlayer() {
        if (exo != null) {
            try {
                exo.removeListener(playerListener);
            } catch (Throwable ignored) {
            }
            try {
                exo.release();
            } catch (Throwable ignored) {
            }
            exo = null;
        }
        prepared = false;
        playing = false;
    }

    private void togglePlay() {
        if (!prepared) {
            if (errorState && !demo) {
                pendingSeek = position;
                openPlayer();
            }
            return;
        }
        if (playing) pauseInternal();
        else startInternal();
    }

    private void pauseInternal() {
        if (demo) {
            playing = false;
        } else if (exo != null && prepared) {
            try {
                exo.pause();
            } catch (Throwable ignored) {
            }
            playing = false;
        }
        tempSpeed = false;
        stopTicker();
        stopFrameLoop();
        setKeepScreenOn(false);
        savePositionNow();
        updateAll();
        showControls();
        handler.removeCallbacks(hideRunnable);
    }

    private void startInternal() {
        if (!prepared) return;
        if (completed && duration > 0 && position >= duration - 300) {
            completed = false;
            seekToInternal(0);
        }
        if (demo) {
            playing = true;
        } else {
            if (exo == null) return;
            try {
                exo.play();
                playing = true;
                applySpeedInternal();
            } catch (Throwable t) {
                showStatus("播放失败，点击重试", true);
                return;
            }
        }
        completed = false;
        setKeepScreenOn(true);
        requestAudioFocus();
        updateAll();
        startTicker();
        startFrameLoop();
        userInteracted();
    }

    private void seekToInternal(long ms) {
        if (duration > 0) ms = Math.max(0, Math.min(duration, ms));
        else ms = Math.max(0, ms);
        position = ms;
        completed = false;
        if (!demo && exo != null && prepared) {
            try {
                exo.seekTo(ms);
            } catch (Throwable ignored) {
            }
        }
        updateAll();
        grabFrameAndRefresh();
    }

    private void seekBy(long delta) {
        if (!prepared) return;
        if (duration <= 0) {
            flashHint("当前视频不支持跳转");
            return;
        }
        long target = Math.max(0, Math.min(duration, position + delta));
        seekToInternal(target);
        flashHint((delta >= 0 ? "快进 " : "快退 ") + Math.abs(delta / 1000) + " 秒  " + fmt(target));
        userInteracted();
    }

    private void onCompletion() {
        completed = true;
        if (settings.loop()) {
            if (demo) {
                position = 0;
                playing = true;
                updateAll();
                continueTicker();
                return;
            }
            if (exo != null && prepared) {
                try {
                    exo.seekTo(0);
                    exo.play();
                    playing = true;
                    applySpeedInternal();
                    position = 0;
                    completed = false;
                    updateAll();
                    continueTicker();
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
        playing = false;
        position = duration > 0 ? duration : position;
        stopTicker();
        stopFrameLoop();
        tempSpeed = false;
        setKeepScreenOn(false);
        savePositionNow();
        updateAll();
        showControls();
        handler.removeCallbacks(hideRunnable);
    }

    private void continueTicker() {
        if (!tickerOn) {
            tickerOn = true;
            handler.postDelayed(tickRunnable, 250);
        }
    }

    private float effectiveSpeed() {
        return tempSpeed ? Math.max(2f, speed) : speed;
    }

    private void applySpeedInternal() {
        if (demo || exo == null || !prepared || !playing) return;
        try {
            exo.setPlaybackParameters(new PlaybackParameters(speed, 1f));
        } catch (Throwable ignored) {
        }
    }

    private void applyTempSpeed(float s) {
        if (demo || exo == null || !prepared || !playing) return;
        try {
            exo.setPlaybackParameters(new PlaybackParameters(s, 1f));
        } catch (Throwable ignored) {
        }
    }

    private void setSpeed(float s) {
        speed = s;
        settings.setSpeed(s);
        applySpeedInternal();
        flashHint("播放速度 " + fmtSpeed(s));
        if (demo) userInteracted();
    }

    private void beginTempSpeed() {
        if (!settings.longPressSpeed() || !playing || !prepared || tempSpeed) return;
        tempSpeed = true;
        float s = Math.max(2f, speed);
        applyTempSpeed(s);
        flashHint(fmtSpeed(s) + " 临时加速中");
    }

    private void endTempSpeed() {
        if (!tempSpeed) return;
        tempSpeed = false;
        if (playing) applySpeedInternal();
    }

    private void setScaleMode(int mode) {
        settings.setScaleMode(mode);
        backdrop.setScaleMode(mode);
        if (texture != null) backdrop.applyTransform(texture);
        if (demoView != null) demoView.invalidate();
        grabFrameAndRefresh();
    }

    // ================================================================ 定时器

    private boolean tickerOn;
    private boolean frameLoopOn;
    private long lastFrameNanos;
    /** 玻璃跟随视频帧的最小间隔：约 14ms（60fps 上限；90Hz 屏约 45fps，120Hz 屏按 60fps 隔帧）。 */
    private static final long FRAME_MIN_INTERVAL_NS = 14_000_000L;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!tickerOn) return;
            if (!playing) {
                tickerOn = false;
                return;
            }
            if (demo) {
                long step = Math.max(1, Math.round(250 * effectiveSpeed()));
                position += step;
                if (position >= duration) {
                    position = duration;
                    onCompletion();
                    if (!playing) return;
                }
                updateProgressOnly();
            } else if (exo != null) {
                try {
                    long pos = Math.max(0, exo.getCurrentPosition());
                    if (!seekBar.isDragging()) position = pos;
                    long d = exo.getDuration();
                    if (d != C.TIME_UNSET && d > 0) duration = d;
                    long buffered = exo.getBufferedPosition();
                    if (duration > 0 && buffered >= 0) {
                        seekBar.setBuffered(Math.max(0f, Math.min(1f, buffered / (float) duration)));
                    }
                    updateProgressOnly();
                } catch (Throwable ignored) {
                }
            }
            handler.postDelayed(this, 250);
        }
    };

    /**
     * 玻璃跟随视频帧：挂在 VSYNC 上逐帧刷新（不再固定 120ms 才刷一次，即约 8fps）。
     * 120Hz 等高刷屏按最小间隔隔帧采样，把实际渲染上限控制在约 60fps；
     * 如果某一帧渲染较慢，Choreographer 会自然顺延到下一个 VSYNC。
     */
    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!frameLoopOn) return;
            if (playing && controlsVisible && !demo) {
                if (lastFrameNanos == 0 || frameTimeNanos - lastFrameNanos >= FRAME_MIN_INTERVAL_NS) {
                    lastFrameNanos = frameTimeNanos;
                    grabFrameAndRefresh();
                }
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                frameLoopOn = false;
            }
        }
    };

    private void startTicker() {
        if (tickerOn) return;
        tickerOn = true;
        handler.postDelayed(tickRunnable, 250);
    }

    private void stopTicker() {
        tickerOn = false;
        handler.removeCallbacks(tickRunnable);
    }

    private void startFrameLoop() {
        if (frameLoopOn || demo) return;
        frameLoopOn = true;
        lastFrameNanos = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void stopFrameLoop() {
        frameLoopOn = false;
        try {
            Choreographer.getInstance().removeFrameCallback(frameCallback);
        } catch (Throwable ignored) {
        }
    }

    /** 抓取最新视频帧并让所有玻璃控件重新采样（玻璃里看到的就是视频画面本身）。 */
    private void grabFrameAndRefresh() {
        if (backdrop == null) return;
        if (!demo && texture != null && backdrop.grab(texture)) {
            // 新帧已缓存
        }
        if (demoView != null) demoView.invalidate();
        // 控件隐藏时没有需要采样视频画面的玻璃，省掉整棵树的遍历与重绘
        if (root != null && controlsVisible) GlassKit.invalidateGlassTree(root);
    }

    private final Runnable hideRunnable = () -> {
        if (!demo && !sheetShowing && playing && !seekBar.isDragging()) hideControls();
    };

    private final Runnable hideHintRunnable = new Runnable() {
        @Override
        public void run() {
            if (hintPill == null || hintPill.getVisibility() != View.VISIBLE) return;
            hintPill.animate().cancel();
            hintPill.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                if (hintPill != null && hintPill.getAlpha() < 0.05f) hintPill.setVisibility(View.GONE);
            }).start();
        }
    };

    private void userInteracted() {
        handler.removeCallbacks(hideRunnable);
        if (demo) return;
        if (controlsVisible && playing && !sheetShowing && prepared) {
            handler.postDelayed(hideRunnable, AUTO_HIDE_MS);
        }
    }

    private void showControls() {
        if (controls == null) return;
        controlsVisible = true;
        controls.animate().cancel();
        controls.setVisibility(View.VISIBLE);
        controls.animate().alpha(1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        grabFrameAndRefresh();
        startFrameLoop();
        userInteracted();
    }

    private void hideControls() {
        if (!controlsVisible || sheetShowing || seekBar.isDragging() || !playing) return;
        controlsVisible = false;
        controls.animate().cancel();
        controls.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (!controlsVisible && controls != null) controls.setVisibility(View.INVISIBLE);
        }).start();
        stopFrameLoop();
    }

    // ================================================================ 手势

    private void setupGestures() {
        detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!prepared) return true;
                if (controlsVisible) hideControls();
                else showControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!prepared) return true;
                if (settings.doubleTapSeek() && touchLayer != null && touchLayer.getWidth() > 0) {
                    float x = e.getX();
                    float w = touchLayer.getWidth();
                    if (x < w * 0.35f) {
                        seekBy(-SEEK_STEP_MS);
                        return true;
                    }
                    if (x > w * 0.65f) {
                        seekBy(SEEK_STEP_MS);
                        return true;
                    }
                }
                userInteracted();
                togglePlay();
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                beginTempSpeed();
            }
        });
        touchLayer.setOnTouchListener((v, e) -> {
            detector.onTouchEvent(e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) endTempSpeed();
            return true;
        });
    }

    // ================================================================ 状态胶囊 / 轻提示

    private void showStatus(String msg, boolean error) {
        errorState = error;
        if (statusPill == null) return;
        statusText.setText(msg);
        statusPill.setVisibility(View.VISIBLE);
        statusPill.setAlpha(1f);
        statusPill.setClickable(error);
        statusPill.setContentDescription(error ? msg + "，点击重试" : msg);
        statusPill.setOnClickListener(error ? v -> {
            if (demo) return;
            pendingSeek = position;
            openPlayer();
        } : null);
        statusPill.invalidate();
    }

    private void hideStatus() {
        errorState = false;
        if (statusPill == null) return;
        statusPill.setVisibility(View.GONE);
        statusPill.setOnClickListener(null);
    }

    private void flashHint(String msg) {
        if (hintPill == null || isFinishing()) return;
        hintText.setText(msg);
        hintPill.animate().cancel();
        hintPill.setAlpha(hintPill.getVisibility() == View.VISIBLE ? 1f : 0f);
        hintPill.setVisibility(View.VISIBLE);
        hintPill.animate().alpha(1f).setDuration(140).start();
        hintPill.invalidate();
        handler.removeCallbacks(hideHintRunnable);
        handler.postDelayed(hideHintRunnable, 1300);
    }

    // ================================================================ 下载 / 收藏 / 转发

    private void downloadVideo() {
        if (!VideoUrls.isPlayable(url)) {
            flashHint("该视频不支持下载");
            return;
        }
        String scheme = VideoUrls.schemeOf(url);
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            flashHint("仅支持下载网络视频");
            return;
        }
        try {
            DownloadStore ds = new DownloadStore(this);
            List<DownloadStore.Item> items = ds.all();
            for (DownloadStore.Item it : items) {
                if (url.equals(it.url) && it.isActive()) {
                    flashHint("该视频已在下载队列中");
                    return;
                }
            }
            String mime = VideoUrls.mimeOf(url);
            String name = VideoUrls.downloadName(url, title, mime);
            String cookie = null;
            if (privacy.allowCookie) {
                try {
                    cookie = CookieManager.getInstance().getCookie(url);
                } catch (Throwable ignored) {
                }
            }
            String ua = null;
            try {
                ua = WebSettings.getDefaultUserAgent(this);
            } catch (Throwable ignored) {
            }
            DownloadStore.Item it = ds.enqueue(url, name, mime, ua, cookie);
            if (it != null) flashHint("已加入下载：" + it.name);
            else flashHint("下载失败：无法加入下载队列");
        } catch (Throwable t) {
            flashHint("下载失败");
        }
    }

    private void toggleBookmark() {
        if (url.isEmpty()) return;
        String name = title == null || title.trim().isEmpty()
                ? VideoUrls.displayTitle(null, url, null) : title;
        boolean added = bookmarkStore.toggle(name, url);
        updateBookmarkUi();
        flashHint(added ? "已收藏到浏览器书签" : "已取消收藏");
    }

    private void shareVideo() {
        if (url.isEmpty()) return;
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, title);
        send.putExtra(Intent.EXTRA_TEXT, (title == null || title.isEmpty() ? "" : title + "\n") + url);
        try {
            startActivity(Intent.createChooser(send, "转发视频"));
        } catch (Throwable t) {
            flashHint("没有可用的分享应用");
        }
    }

    // ================================================================ 设置面板

    private void showSettings() {
        if (sheetShowing) return;
        sheetShowing = true;
        // 设置面板打开期间不再逐帧刷新底层视频玻璃，把渲染预算留给面板滚动
        stopFrameLoop();
        handler.removeCallbacks(hideRunnable);
        sheetOverlay.removeAllViews();
        sheetOverlay.setVisibility(View.VISIBLE);

        View scrim = new View(this);
        scrim.setBackgroundColor(0xA6000000);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> hideSettings());
        sheetOverlay.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        sheetPanel = GlassKit.card(this);
        backdrop.bind(sheetPanel);
        sheetPanel.setClickable(true);
        sheetPanel.setClipToPadding(false);
        sheetPanel.setAlpha(1f);

        MaxScroll sv = new MaxScroll(this);
        sv.setClipToOutline(true);
        sv.setRadius(Ui.dp(this, theme.glass().radius));
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int avail = screenH - topInset - bottomInset - Ui.dp(this, 90);
        sv.maxHeight = Math.max(Ui.dp(this, 300), Math.min(avail, Math.round(screenH * 0.74f)));
        sv.setVerticalScrollBarEnabled(true);
        sv.setScrollbarFadingEnabled(true);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        // 面板固定在屏幕上，内部滚动时冻结面板玻璃重采样，停止滚动后再刷新一次
        sv.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (sheetPanel != null) sheetPanel.setBackdropFrozen(true);
            sv.removeCallbacks(unfreezeSheet);
            sv.postDelayed(unfreezeSheet, 70);
        });
        sv.addView(buildSheetContent(), new FrameLayout.LayoutParams(MATCH, WRAP));
        sheetPanel.addView(sv, new FrameLayout.LayoutParams(MATCH, WRAP));
        sheetScroll = sv;

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.leftMargin = Ui.dp(this, 10) + leftInset;
        lp.rightMargin = Ui.dp(this, 10) + rightInset;
        lp.bottomMargin = bottomInset + Ui.dp(this, 10);
        sheetOverlay.addView(sheetPanel, lp);
        Ui.disableFocusHighlight(sheetOverlay);

        final GlassSurface panel = sheetPanel;
        // 从被点击的「设置」圆钮位置与形状展开，而不是整块弹入
        View src = Morph.recentSource(root, 1400);
        settingsSource = src;
        boolean morph = Morph.reveal(panel, src, 380, null);
        if (!morph) {
            panel.post(() -> {
                if (!sheetShowing || sheetPanel != panel) return;
                panel.setAlpha(1f);
                panel.setTranslationY(panel.getHeight() + Ui.dp(this, 40));
                panel.animate().translationY(0f).setDuration(360)
                        .setInterpolator(new DecelerateInterpolator(1.6f)).start();
                GlassKit.invalidateGlassTree(panel);
            });
        }
        scrim.animate().alpha(1f).setDuration(220).start();
    }

    private void hideSettings() {
        if (!sheetShowing) return;
        sheetShowing = false;
        final FrameLayout overlay = sheetOverlay;
        final GlassSurface panel = sheetPanel;
        final View src = settingsSource;
        if (sheetScroll != null) {
            sheetScroll.removeCallbacks(unfreezeSheet);
            sheetScroll = null;
        }
        if (panel != null) panel.setBackdropFrozen(false);
        sheetPanel = null;
        settingsSource = null;
        downloadButton = null;
        bookmarkButton = null;
        shareButton = null;
        bookmarkButtonIcon = null;
        bookmarkButtonText = null;
        if (panel != null) {
            panel.animate().cancel();
            Morph.cancel(panel);
            boolean concealed = Morph.conceal(panel, src, 240, null);
            if (!concealed) {
                panel.animate().translationY(panel.getHeight() + Ui.dp(this, 40)).alpha(0f)
                        .setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
            }
        }
        if (overlay != null) {
            overlay.postDelayed(() -> {
                if (!sheetShowing) {
                    overlay.removeAllViews();
                    overlay.setVisibility(View.GONE);
                }
            }, 280);
        }
        if (playing) {
            updateAll();
            grabFrameAndRefresh();
            if (controlsVisible) startFrameLoop();
            userInteracted();
        }
    }

    private View buildSheetContent() {
        Context c = this;
        LinearLayout content = Ui.col(c);
        content.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 22));

        // 拖动把手
        View handle = new View(c);
        handle.setBackground(Ui.roundRect(
                MonetEngine.withAlpha(theme.palette().onSurfaceVariant, 0.38f), Ui.dp(c, 2)));
        FrameLayout handleBox = new FrameLayout(c);
        handleBox.addView(handle, new FrameLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 5), Gravity.CENTER));
        content.addView(handleBox, new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 14)));

        // 标题 + 关闭
        LinearLayout head = Ui.row(c);
        TextView titleView = Ui.text(c, "播放器设置", 19, Ui.ROLE_TEXT);
        Ui.bold(titleView);
        head.addView(titleView, new LinearLayout.LayoutParams(0, WRAP, 1f));
        GlassButton close = GlassKit.button(c, R.drawable.ic_close, 38, "关闭", Ui.ROLE_TEXT);
        close.setOnClickListener(v -> hideSettings());
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(c, 38), Ui.dp(c, 38)));
        content.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        // ---------------- 播放 ----------------
        content.addView(Sheets.section(c, "播放"));
        LinearLayout g1 = Sheets.group(c);
        g1.addView(Sheets.rowPad(c, Ui.text(c, "播放速度", 15, Ui.ROLE_TEXT)));
        int sel = 2;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < 0.001f) sel = i;
        }
        GlassTabs speedTabs = Sheets.segmented(c, SPEED_LABELS, sel, idx -> setSpeed(SPEEDS[idx]));
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 42));
        stlp.bottomMargin = Ui.dp(c, 8);
        g1.addView(speedTabs, stlp);

        g1.addView(Sheets.switchRow(c, "循环播放", "播放结束后从头重新开始",
                settings.loop(), v -> {
                    settings.setLoop(v);
                    if (exo != null) {
                        try {
                            exo.setRepeatMode(v ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
                        } catch (Throwable ignored) {
                        }
                    }
                    flashHint(v ? "已开启循环播放" : "已关闭循环播放");
                }));
        g1.addView(Sheets.switchRow(c, "记住播放进度", "按视频地址记住上次看到的位置，下次继续播放",
                settings.resume(), v -> {
                    settings.setResume(v);
                    if (!v) {
                        settings.clearPosition(url);
                        flashHint("已关闭并清除播放进度");
                    }
                }));
        g1.addView(Sheets.switchRow(c, "自动横屏", "横屏视频在竖屏进入时自动切换到横屏",
                settings.autoLandscape(), v -> {
                    settings.setAutoLandscape(v);
                    try {
                        if (v && !demo && isPortrait()) {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                        } else if (!v) {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
                        }
                    } catch (Throwable ignored) {
                    }
                }));
        g1.addView(Sheets.switchRow(c, "双击快进 / 快退", "单击画面显示控件，双击左右两侧快退 / 快进 10 秒",
                settings.doubleTapSeek(), v -> settings.setDoubleTapSeek(v)));
        g1.addView(Sheets.switchRow(c, "长按 2 倍速", "按住画面临时两倍速播放，松手恢复",
                settings.longPressSpeed(), v -> settings.setLongPressSpeed(v)));
        Sheets.addGroup(content, c, g1);

        // ---------------- 界面：播放界面组件大小自定义 ----------------
        content.addView(Sheets.section(c, "界面"));
        LinearLayout gUi = Sheets.group(c);
        gUi.addView(Sheets.sliderRow(c, "组件大小", 80, 140, 5, Math.round(settings.uiScale() * 100f),
                v -> Math.round(v) + "%", v -> {
                    settings.setUiScale(v / 100f);
                    scheduleChromeRebuild();
                }));
        TextView uiNote = Ui.text(c, "统一调节顶栏、底部进度胶囊、按钮与文字的大小，立即生效并记住设置。",
                12, Ui.ROLE_MUTED);
        uiNote.setLineSpacing(0f, 1.12f);
        uiNote.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), Ui.dp(c, 10));
        gUi.addView(uiNote, new LinearLayout.LayoutParams(MATCH, WRAP));
        Sheets.addGroup(content, c, gUi);

        // ---------------- 操作：下载 / 收藏 / 转发（2.5 起收进设置面板，主界面不再堆一排胶囊） ----------------
        content.addView(Sheets.section(c, "操作"));
        LinearLayout gAct = Sheets.group(c);
        LinearLayout actions = Ui.row(c);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        downloadButton = actionButton(R.drawable.ic_download, "下载", this::downloadVideo);
        bookmarkButton = actionButton(R.drawable.ic_star, "收藏", this::toggleBookmark);
        View bookmarkContent = bookmarkButton.getChildAt(0);
        if (bookmarkContent instanceof ViewGroup) {
            ViewGroup bc = (ViewGroup) bookmarkContent;
            if (bc.getChildCount() >= 2) {
                bookmarkButtonIcon = (ImageView) bc.getChildAt(0);
                bookmarkButtonText = (TextView) bc.getChildAt(1);
            }
        }
        shareButton = actionButton(R.drawable.ic_share, "转发", this::shareVideo);
        LinearLayout.LayoutParams al1 = new LinearLayout.LayoutParams(0, Ui.dp(c, 42), 1f);
        al1.rightMargin = Ui.dp(c, 3);
        LinearLayout.LayoutParams al2 = new LinearLayout.LayoutParams(0, Ui.dp(c, 42), 1f);
        al2.leftMargin = Ui.dp(c, 3);
        al2.rightMargin = Ui.dp(c, 3);
        LinearLayout.LayoutParams al3 = new LinearLayout.LayoutParams(0, Ui.dp(c, 42), 1f);
        al3.leftMargin = Ui.dp(c, 3);
        actions.addView(downloadButton, al1);
        actions.addView(bookmarkButton, al2);
        actions.addView(shareButton, al3);
        gAct.addView(actions, new LinearLayout.LayoutParams(MATCH, WRAP));
        Sheets.addGroup(content, c, gAct);
        updateBookmarkUi();

        // ---------------- 画面比例 ----------------
        content.addView(Sheets.section(c, "画面比例"));
        LinearLayout g2 = Sheets.group(c);
        String[] ratioLabels = {"适应", "铺满", "16:9", "4:3"};
        GlassTabs ratioTabs = Sheets.segmented(c, ratioLabels, settings.scaleMode(),
                idx -> setScaleMode(idx));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 42));
        rlp.topMargin = Ui.dp(c, 8);
        rlp.bottomMargin = Ui.dp(c, 8);
        g2.addView(ratioTabs, rlp);
        Sheets.addGroup(content, c, g2);

        // ---------------- 液态玻璃（与浏览器设置统一） ----------------
        content.addView(Sheets.section(c, "液态玻璃"));
        LinearLayout g3 = Sheets.group(c);
        g3.addView(Sheets.switchRow(c, "开启液态玻璃",
                "与浏览器「设置 › 液态玻璃」是同一个开关，任一处关闭都会全局同步",
                theme.glassEnabled(), v -> theme.setGlassEnabled(v)));
        TextView note = Ui.text(c, "关闭后播放器与浏览器界面都会切换为纯色半透明，不再模糊与折射，适合低性能设备。",
                12, Ui.ROLE_MUTED);
        note.setLineSpacing(0f, 1.12f);
        note.setPadding(Ui.dp(c, 6), Ui.dp(c, 2), Ui.dp(c, 6), Ui.dp(c, 10));
        g3.addView(note, new LinearLayout.LayoutParams(MATCH, WRAP));
        Sheets.addGroup(content, c, g3);

        // ---------------- 当前视频 ----------------
        content.addView(Sheets.section(c, "当前视频"));
        LinearLayout g4 = Sheets.group(c);
        TextView name = Ui.text(c, title, 14, Ui.ROLE_TEXT);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 2));
        g4.addView(name, new LinearLayout.LayoutParams(MATCH, WRAP));
        String host = VideoUrls.hostOf(url);
        if (host.isEmpty()) host = url;
        TextView hostView = Ui.text(c, host, 12, Ui.ROLE_MUTED);
        hostView.setSingleLine(true);
        hostView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        hostView.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), Ui.dp(c, 8));
        g4.addView(hostView, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (!demo) {
            TextView clear = Ui.text(c, "清除已记住的播放进度", 13, Ui.ROLE_ACCENT);
            clear.setPadding(Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 12));
            clear.setClickable(true);
            clear.setContentDescription("清除已记住的播放进度");
            clear.setOnClickListener(v -> {
                settings.clearPosition(url);
                flashHint("已清除记住的播放进度");
            });
            g4.addView(clear, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        Sheets.addGroup(content, c, g4);
        return content;
    }

    /** 高度受限的滚动容器，圆角裁剪保证面板内容不会溢出玻璃轮廓。 */
    private static final class MaxScroll extends ScrollView {
        int maxHeight;
        int radiusPx;

        MaxScroll(Activity a) {
            super(a);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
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

    // ================================================================ 音频焦点 / 常亮 / 进度保存

    private void requestAudioFocus() {
        try {
            if (audioManager == null) {
                audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            }
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest == null) {
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                    .build())
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                audioManager.requestAudioFocus(focusRequest);
            } else {
                //noinspection deprecation
                audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {
        }
    }

    private void abandonAudioFocus() {
        try {
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
            } else {
                //noinspection deprecation
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {
        }
    }

    private void setKeepScreenOn(boolean on) {
        try {
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Throwable ignored) {
        }
    }

    private void savePositionNow() {
        if (demo || settings == null || url.isEmpty() || !prepared) return;
        if (!settings.resume()) return;
        if (duration > 0 && position >= duration - 2000) {
            settings.clearPosition(url);
        } else if (position > 1000) {
            settings.savePosition(url, position);
        }
    }

    // ================================================================ 状态刷新

    private boolean isPortrait() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    private void updateTitle() {
        if (titleText != null) {
            titleText.setText(title);
            titlePill.setContentDescription("正在播放：" + title);
        }
    }

    private void updateAll() {
        updateTitle();
        updateProgressOnly();
        updatePlayUi();
        updateBookmarkUi();
    }

    private void updateProgressOnly() {
        if (seekBar == null) return;
        if (!seekBar.isDragging()) {
            seekBar.setProgress(duration > 0 ? position / (float) duration : 0f);
        }
    }

    /** 拖动进度条时临时显示「当前时间 / 总时长」，松手后收起。 */
    private void showScrubTime(long posMs) {
        if (timeText == null) return;
        timeText.setText(timeLabel(posMs));
        if (timeText.getVisibility() != View.VISIBLE) {
            timeText.setAlpha(0f);
            timeText.setVisibility(View.VISIBLE);
            timeText.animate().alpha(1f).setDuration(90).start();
        }
    }

    private void hideScrubTime() {
        if (timeText == null || timeText.getVisibility() != View.VISIBLE) return;
        timeText.animate().cancel();
        timeText.setAlpha(1f);
        timeText.setVisibility(View.GONE);
    }

    private void updatePlayUi() {
        if (playButton == null) return;
        playButton.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playButton.setColorFilter(Ui.colorFor(Ui.ROLE_TEXT, theme.palette()));
        playButton.setContentDescription(playing ? "暂停" : "播放");
    }

    private void updateBookmarkUi() {
        boolean on = !url.isEmpty() && bookmarkStore.contains(url);
        if (bookmarkButton != null) {
            bookmarkButton.setContentDescription(on ? "已收藏" : "收藏");
        }
        if (bookmarkButtonIcon != null) {
            bookmarkButtonIcon.setImageResource(on ? R.drawable.ic_star_fill : R.drawable.ic_star);
            bookmarkButtonIcon.setColorFilter(Ui.colorFor(Ui.ROLE_TEXT, theme.palette()));
        }
        if (bookmarkButtonText != null) bookmarkButtonText.setText(on ? "已收藏" : "收藏");
    }

    // ================================================================ 格式化与访问器

    /** 毫秒 → mm:ss 或 h:mm:ss。 */
    public static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long total = ms / 1000;
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    /** 倍速文本：1.0x / 0.75x / 1.25x / 1.5x / 2.0x。 */
    public static String fmtSpeed(float s) {
        if (Math.abs(s - Math.rint(s)) < 0.001f) return String.format(Locale.US, "%.1fx", s);
        if (Math.abs(s * 10 - Math.rint(s * 10)) < 0.001f) return String.format(Locale.US, "%.1fx", s);
        return String.format(Locale.US, "%.2fx", s);
    }

    /** 供浏览器 / 测试启动播放器。 */
    public static Intent intent(Context c, String url, String title, String referer, long startMs) {
        return intent(c, url, title, referer, startMs, "");
    }

    /** 带媒体类型提示的启动（嗅探到的流地址用它指定 HLS / DASH / 普通文件）。 */
    public static Intent intent(Context c, String url, String title, String referer, long startMs, String mime) {
        Intent i = new Intent(c, VideoPlayerActivity.class);
        i.putExtra(EXTRA_URL, url == null ? "" : url);
        i.putExtra(EXTRA_TITLE, title == null ? "" : title);
        i.putExtra(EXTRA_REFERER, referer == null ? "" : referer);
        i.putExtra(EXTRA_POSITION, Math.max(0, startMs));
        i.putExtra(EXTRA_MIME, mime == null ? "" : mime);
        return i;
    }

    public boolean isPlaying() {
        return playing;
    }

    public boolean isPrepared() {
        return prepared;
    }

    public long currentPositionMs() {
        return position;
    }

    public long durationMs() {
        return duration;
    }

    public float currentSpeed() {
        return speed;
    }

    public boolean controlsVisible() {
        return controlsVisible;
    }

    public boolean isSettingsShowing() {
        return sheetShowing;
    }

    public CurveSeekBar seekBar() {
        return seekBar;
    }

    public GlassSurface progressPill() {
        return progressPill;
    }

    public GlassSurface sheetPanel() {
        return sheetPanel;
    }

    public View playButton() {
        return playButton;
    }

    /** 底部进度胶囊右侧的圆形设置按钮。 */
    public View settingsButton() {
        return settingsButton;
    }

    /** 左上角的圆形退出按钮。 */
    public View exitButton() {
        return exitButton;
    }

    public View touchLayer() {
        return touchLayer;
    }
}
