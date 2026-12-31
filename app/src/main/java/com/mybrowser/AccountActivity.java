package com.mybrowser;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mybrowser.core.AccountManager;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.HistoryStore;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.ui.BackgroundLayer;
import com.mybrowser.ui.GlassButton;
import com.mybrowser.ui.GlassKit;
import com.mybrowser.ui.GlassSurface;
import com.mybrowser.ui.Morph;
import com.mybrowser.ui.Sheets;
import com.mybrowser.ui.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 账户二级界面（2.0）：不强制注册；可注册 / 登录 / 退出，
 * 登录后账号隔离保存收藏网址、最近搜索与访问记录，并提供云同步（当前为本机模拟云，预留云服务接口）。
 */
public class AccountActivity extends Activity implements ThemeManager.Listener, ThemeManager.GlassListener {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private AccountManager account;
    private ThemeManager tm;
    private FrameLayout root, under, overlay;
    private BackgroundLayer bg;
    private LinearLayout topBar, content;
    private ScrollView scroll;
    private int topInset, bottomInset;
    private MonetPalette lastPalette;
    private boolean lastDark;
    private boolean rebuildPosted;
    private final Runnable rebuildTask = () -> {
        rebuildPosted = false;
        if (isFinishing() || isDestroyed()) return;
        rebuildAll();
    };

    public AccountManager account() {
        return account;
    }

    public ScrollView scrollView() {
        return scroll;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tm = ThemeManager.get(this);
        tm.addListener(this);
        tm.addGlassListener(this);
        account = new AccountManager(this);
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (account == null) account = new AccountManager(this);
    }

    @Override
    protected void onDestroy() {
        tm.removeListener(this);
        tm.removeGlassListener(this);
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
    public void onGlassChanged() {
        if (isFinishing() || isDestroyed() || root == null) return;
        GlassKit.refreshGlassParams(root);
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
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
    }

    private void buildRoot() {
        root = new FrameLayout(this);
        root.setClipChildren(false);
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
        // 自绘内嵌玻璃：不参与背景采样，页面滚动时不会反复重采样
        back.setForceEmbedded(true);
        topBar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        TextView title = Ui.text(this, "账户", 22, Ui.ROLE_TEXT);
        Ui.bold(title);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tlp.leftMargin = Ui.dp(this, 12);
        topBar.addView(title, tlp);
        column.addView(topBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 40));
        scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        column.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        overlay = new FrameLayout(this);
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

    @Override
    public void onThemeChanged() {
        if (isFinishing() || isDestroyed()) return;
        MonetPalette np = tm.palette();
        if (!samePalette(np, lastPalette) || tm.isDark() != lastDark) {
            requestRebuild();
        } else {
            GlassKit.refreshTheme(root);
        }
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
        content.removeAllViews();
        buildContent();
        Ui.disableFocusHighlight(root);
        updateBarAppearance();
    }

    private void toast(String msg) {
        if (msg == null || isFinishing()) return;
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    private void buildContent() {
        final MonetPalette p = tm.palette();

        // 顶部说明（两态共用）
        TextView intro = Ui.text(this, "不登录也可以正常使用 MyBrowser。\n登录后：收藏网址、最近搜索与访问记录会保存在账号中，并支持云同步（当前为本机模拟云，已预留云服务接口）。",
                12, Ui.ROLE_MUTED);
        intro.setLineSpacing(0f, 1.2f);
        intro.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10));
        content.addView(intro, new LinearLayout.LayoutParams(MATCH, WRAP));

        if (account.isLoggedIn()) buildProfile(p);
        else buildLogin(p);
    }

    private void buildLogin(final MonetPalette p) {
        content.addView(Sheets.section(this, "登录 / 注册"));
        LinearLayout g = Sheets.group(this);

        final EditText user = Sheets.roundedInput(this, "用户名（2 ~ 24 个字符）", "");
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ulp.topMargin = Ui.dp(this, 10);
        g.addView(user, ulp);

        final EditText pass = Sheets.roundedInput(this, "密码（至少 4 位）", "");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, WRAP);
        plp.topMargin = Ui.dp(this, 8);
        g.addView(pass, plp);

        final EditText nick = Sheets.roundedInput(this, "昵称（可选，仅注册时使用）", "");
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        nlp.topMargin = Ui.dp(this, 8);
        g.addView(nick, nlp);

        GlassButton login = GlassKit.flatButton(this, "登录", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 46));
        llp.topMargin = Ui.dp(this, 14);
        login.setOnClickListener(v -> {
            String u = user.getText().toString().trim();
            String pw = pass.getText().toString();
            if (u.isEmpty() || pw.isEmpty()) {
                toast("请填写用户名和密码");
                return;
            }
            if (account.login(u, pw)) {
                toast("登录成功");
                requestRebuild();
            } else {
                toast("用户名或密码不正确（新用户请先注册）");
            }
        });
        g.addView(login, llp);

        GlassButton register = GlassKit.flatButton(this, "注册新账号", Ui.ROLE_TEXT);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 46));
        rlp.topMargin = Ui.dp(this, 8);
        register.setOnClickListener(v -> {
            String u = user.getText().toString().trim();
            String pw = pass.getText().toString();
            String err = AccountManager.validateRegister(u, pw);
            if (err != null) {
                toast(err);
                return;
            }
            if (account.userExists(u)) {
                toast("该用户名已注册，请直接登录");
                return;
            }
            if (account.register(u, pw, nick.getText().toString())) {
                toast("注册成功，已自动登录");
                requestRebuild();
            } else {
                toast("注册失败，请更换用户名重试");
            }
        });
        g.addView(register, rlp);

        Sheets.addGroup(content, this, g);
    }

    private void buildProfile(final MonetPalette p) {
        content.addView(Sheets.section(this, "我的账号"));
        LinearLayout g = Sheets.group(this);

        // 头像 + 昵称 / 用户名
        LinearLayout head = Ui.row(this);
        head.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        TextView avatar = Ui.text(this, firstChar(account.displayName()), 22, Ui.ROLE_ON_ACCENT);
        Ui.bold(avatar);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.circle(p.primary));
        head.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        LinearLayout names = Ui.col(this);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        nlp.leftMargin = Ui.dp(this, 14);
        TextView name = Ui.text(this, account.displayName(), 18, Ui.ROLE_TEXT);
        Ui.bold(name);
        names.addView(name);
        names.addView(Ui.text(this, "@" + account.currentUser() + " · 已登录", 12, Ui.ROLE_MUTED));
        head.addView(names, nlp);
        g.addView(head);

        BookmarkStore bs = new BookmarkStore(this, account.scope());
        HistoryStore hs = new HistoryStore(this, account.scope());
        LinearLayout stats = Ui.row(this);
        stats.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        stats.addView(statBox("收藏网址", String.valueOf(bs.size()), p), statLp());
        stats.addView(statBox("搜索记录", String.valueOf(hs.searchCount()), p), statLp());
        stats.addView(statBox("访问记录", String.valueOf(hs.visitCount()), p), statLp());
        g.addView(stats);

        long last = account.lastSyncAt();
        String syncText = last <= 0 ? "尚未同步" : "上次同步：" + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(last));
        TextView syncLabel = Ui.text(this, syncText + "\n账号内的收藏、最近搜索与访问记录会随同步写入云服务（当前为本机模拟云）。",
                12, Ui.ROLE_MUTED);
        syncLabel.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = Ui.dp(this, 4);
        g.addView(syncLabel, slp);

        GlassButton sync = GlassKit.flatButton(this, "立即同步到云端", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 46));
        sblp.topMargin = Ui.dp(this, 12);
        sync.setOnClickListener(v -> {
            boolean ok = account.syncNow(bs, hs);
            toast(ok ? "同步完成" : "同步失败，请重试");
            requestRebuild();
        });
        g.addView(sync, sblp);

        GlassButton logout = GlassKit.flatButton(this, "退出登录（保留账号数据）", Ui.ROLE_MUTED);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 46));
        llp.topMargin = Ui.dp(this, 8);
        logout.setOnClickListener(v -> {
            account.logout();
            toast("已退出登录，回到游客模式");
            requestRebuild();
        });
        g.addView(logout, llp);

        Sheets.addGroup(content, this, g);

        TextView note = Ui.text(this, "说明：收藏、搜索记录与访问记录按账号独立存储；登录时会把游客模式下的数据合并进账号。退出登录后回到游客模式，账号数据仍保留在本机。",
                12, Ui.ROLE_MUTED);
        note.setLineSpacing(0f, 1.2f);
        note.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6), 0);
        content.addView(note, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private LinearLayout statBox(String label, String value, MonetPalette p) {
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10));
        box.setBackground(Ui.roundRect(
                MonetEngine.withAlpha(p.primary, p.dark ? 0.16f : 0.08f), Ui.dp(this, 16)));
        TextView v = Ui.text(this, value, 20, Ui.ROLE_ACCENT);
        Ui.bold(v);
        v.setGravity(Gravity.CENTER);
        box.addView(v);
        TextView l = Ui.text(this, label, 11, Ui.ROLE_MUTED);
        l.setGravity(Gravity.CENTER);
        box.addView(l);
        return box;
    }

    private LinearLayout.LayoutParams statLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        lp.leftMargin = Ui.dp(this, 4);
        lp.rightMargin = Ui.dp(this, 4);
        return lp;
    }

    private static String firstChar(String s) {
        if (s == null) return "?";
        String t = s.trim();
        if (t.isEmpty()) return "?";
        return t.substring(0, 1).toUpperCase(Locale.ROOT);
    }
}
