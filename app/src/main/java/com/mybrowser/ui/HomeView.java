package com.mybrowser.ui;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.R;
import com.mybrowser.core.HomeSettings;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.SearchEngine;
import com.mybrowser.core.ThemeManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 首页（2.0）：
 * 上方是应用图标（可在「自定义首页」填写标题），下面是搜索框；
 * 左上角账户入口与右上角设置按钮左右对称；
 * 底部是“常用网站”玻璃框；最近搜索不再单独占一块，而是收起在搜索框里——
 * 聚焦搜索框且输入为空时，在搜索框下方展开最近搜索建议，点击即可再次搜索。
 * 默认配色为白为主、蓝为辅，纯色背景。
 */
public class HomeView extends FrameLayout {

    public interface Listener {
        void onSearch(String text);

        void onOpenSettings();

        void onOpenAccount();

        /** 点击底部常用网站 */
        void onOpenBookmark(String url);

        /** 点击最近搜索词 */
        void onOpenRecentSearch(String query);

        /** 清空最近搜索记录 */
        void onClearRecentSearch();

        /** 首页工具箱按钮 */
        void onOpenToolbox();

        /** 进入 / 退出私密（无痕）浏览 */
        void onOpenPrivate();
    }

    /** 常用网站条目（自定义快捷网站与收藏合并后的展示模型）。 */
    public static final class Site {
        public final String title;
        public final String url;

        public Site(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    private static final int MATCH = LayoutParams.MATCH_PARENT;
    private static final int WRAP = LayoutParams.WRAP_CONTENT;

    private final Listener listener;
    private final ImageView logoIcon;
    private final TextView homeTitle;
    private final EditText input;
    private final GlassSurface searchBar;
    private final GlassSurface shelf;
    /** 最近搜索建议：贴在搜索框下方，聚焦搜索框且输入为空时展开。 */
    private final GlassSurface suggest;
    private final LinearLayout suggestBox;
    private final LinearLayout shelfRow;
    private final ImageView goBtn;
    private final GlassButton settingsBtn, accountBtn, toolboxBtn, privateBtn;
    private final GlassSurface privateBadge;
    private final ImageView accountIcon;
    private final FrameLayout.LayoutParams logoLp, titleLp, searchLp, suggestLp, settingsLp, accountLp, bottomLp, privateBadgeLp;
    private final LinearLayout bottomBox;
    private boolean introPlayed;
    private boolean suggestShowing;
    private String engineName = "Google";
    private boolean showSearch = true;
    private boolean showSites = true;
    private boolean showRecent = true;
    private boolean privateMode;
    private String lastSitesKey;
    private String lastRecentKey;
    private List<String> recentQueries = new ArrayList<>();

    public HomeView(Context c, Listener l) {
        super(c);
        listener = l;
        setClipChildren(false);
        setClipToPadding(false);

        // 应用图标（沿用上一版的 ic_launcher 图标）
        logoIcon = new ImageView(c);
        logoIcon.setImageResource(R.drawable.ic_launcher);
        logoIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logoIcon.setContentDescription("MyBrowser 应用图标");
        logoLp = new FrameLayout.LayoutParams(Ui.dp(c, 96), Ui.dp(c, 96), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        addView(logoIcon, logoLp);

        homeTitle = Ui.text(c, "", 16, Ui.ROLE_MUTED);
        Ui.medium(homeTitle);
        homeTitle.setGravity(Gravity.CENTER);
        homeTitle.setSingleLine(true);
        homeTitle.setVisibility(GONE);
        titleLp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        addView(homeTitle, titleLp);

        // 集成搜索的网址框
        searchBar = GlassKit.pill(c);
        searchBar.setContentDescription("搜索框");
        // 让搜索胶囊自身拿到初始焦点，避免一进首页输入框就出现光标 / 弹出键盘
        searchBar.setFocusable(true);
        searchBar.setFocusableInTouchMode(true);
        searchBar.setClickable(true);
        searchLp = new FrameLayout.LayoutParams(MATCH, Ui.dp(c, 62), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        searchLp.leftMargin = Ui.dp(c, 20);
        searchLp.rightMargin = Ui.dp(c, 20);
        addView(searchBar, searchLp);

        input = new EditText(c);
        input.setBackground(null);
        input.setTypeface(Fonts.regular(c));
        input.setTextSize(17);
        input.setHint("搜索或输入网址");
        input.setTag(R.id.tag_role, Ui.ROLE_TEXT);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setPadding(0, 0, 0, 0);
        input.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        Ui.applyTextShadow(input);
        Ui.noAutofill(input);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(MATCH, MATCH);
        ilp.leftMargin = Ui.dp(c, 24);
        ilp.rightMargin = Ui.dp(c, 64);
        ilp.topMargin = Ui.dp(c, 2);
        ilp.bottomMargin = Ui.dp(c, 2);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEND) {
                submit();
                return true;
            }
            return false;
        });
        searchBar.addView(input, ilp);
        input.setOnFocusChangeListener((v, hasFocus) -> updateSuggestVisibility());
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                updateSuggestVisibility();
            }
        });
        searchBar.setOnClickListener(v -> {
            input.requestFocus();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });

        // 搜索箭头：只保留图标本身，不再套一圈圆形玻璃框
        goBtn = Ui.icon(c, R.drawable.ic_arrow_right, Ui.ROLE_ACCENT);
        goBtn.setPadding(Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9));
        goBtn.setClickable(true);
        goBtn.setFocusable(true);
        goBtn.setContentDescription("搜索或访问");
        goBtn.setOnClickListener(v -> submit());
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(Ui.dp(c, 42), Ui.dp(c, 42),
                Gravity.END | Gravity.CENTER_VERTICAL);
        glp.rightMargin = Ui.dp(c, 10);
        searchBar.addView(goBtn, glp);

        // 右上角设置
        settingsBtn = GlassKit.button(c, R.drawable.ic_settings, 48, "设置", Ui.ROLE_TEXT);
        settingsLp = new FrameLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), Gravity.TOP | Gravity.END);
        settingsBtn.setOnClickListener(v -> {
            input.clearFocus();
            listener.onOpenSettings();
        });
        addView(settingsBtn, settingsLp);

        // 左上角账户入口（与设置按钮左右对称）
        accountBtn = GlassKit.button(c, R.drawable.ic_account, 48, "账户", Ui.ROLE_TEXT);
        accountIcon = (ImageView) accountBtn.getChildAt(0);
        accountLp = new FrameLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), Gravity.TOP | Gravity.START);
        accountBtn.setOnClickListener(v -> {
            input.clearFocus();
            listener.onOpenAccount();
        });
        addView(accountBtn, accountLp);

        // 无痕浏览顶部徽标（仅无痕模式下显示，点击可退出）：让当前处于私密浏览一眼可见
        privateBadge = GlassKit.pill(c);
        privateBadge.setClickable(true);
        privateBadge.setContentDescription("无痕浏览中，点击退出");
        privateBadge.setOnClickListener(v -> {
            input.clearFocus();
            listener.onOpenPrivate();
        });
        LinearLayout badgeRow = Ui.row(c);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeRow.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 14), 0);
        ImageView badgeIcon = Ui.icon(c, R.drawable.ic_incognito, Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams bilp = new LinearLayout.LayoutParams(Ui.dp(c, 15), Ui.dp(c, 15));
        bilp.rightMargin = Ui.dp(c, 6);
        bilp.gravity = Gravity.CENTER_VERTICAL;
        badgeRow.addView(badgeIcon, bilp);
        TextView badgeText = Ui.text(c, "无痕浏览中", 12, Ui.ROLE_TEXT);
        Ui.medium(badgeText);
        badgeRow.addView(badgeText, new LinearLayout.LayoutParams(WRAP, WRAP));
        privateBadge.addView(badgeRow, new FrameLayout.LayoutParams(WRAP, MATCH));
        privateBadgeLp = new FrameLayout.LayoutParams(WRAP, Ui.dp(c, 34), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        privateBadge.setVisibility(GONE);
        addView(privateBadge, privateBadgeLp);

        // 最近搜索建议卡：贴在搜索框下方（不再作为首页底部的独立玻璃框）
        suggest = GlassKit.shelf(c);
        suggest.setContentDescription("最近搜索");
        suggest.setVisibility(GONE);
        suggestBox = Ui.col(c);
        suggestBox.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        suggest.addView(suggestBox, new FrameLayout.LayoutParams(MATCH, WRAP));
        suggestLp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        suggestLp.leftMargin = Ui.dp(c, 20);
        suggestLp.rightMargin = Ui.dp(c, 20);
        addView(suggest, suggestLp);

        // 底部常用网站容器
        bottomBox = new LinearLayout(c);
        bottomBox.setOrientation(LinearLayout.VERTICAL);
        bottomLp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bottomLp.leftMargin = Ui.dp(c, 20);
        bottomLp.rightMargin = Ui.dp(c, 20);
        addView(bottomBox, bottomLp);

        // 常用网站玻璃框
        shelf = GlassKit.shelf(c);
        shelf.setContentDescription("常用网站");
        LinearLayout shelfBox = Ui.col(c);
        shelfBox.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
        TextView shelfTitle = Ui.text(c, "常用网站", 12, Ui.ROLE_MUTED);
        Ui.medium(shelfTitle);
        shelfTitle.setLetterSpacing(0.08f);
        shelfBox.addView(shelfTitle);
        HorizontalScrollView hsv = new HorizontalScrollView(c);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        shelfRow = Ui.row(c);
        hsv.addView(shelfRow, new HorizontalScrollView.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        rowLp.topMargin = Ui.dp(c, 8);
        shelfBox.addView(hsv, rowLp);
        shelf.addView(shelfBox, new FrameLayout.LayoutParams(MATCH, WRAP));
        // 悬浮在常用网站框上方的工具箱按钮（首页可直接唤出地址与工具面板）
        LinearLayout actionRow = Ui.row(c);
        actionRow.setGravity(Gravity.END);
        privateBtn = GlassKit.button(c, R.drawable.ic_incognito, 46, "进入无痕浏览", Ui.ROLE_TEXT);
        privateBtn.setOnClickListener(v -> {
            input.clearFocus();
            listener.onOpenPrivate();
        });
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 46));
        pblp.rightMargin = Ui.dp(c, 8);
        actionRow.addView(privateBtn, pblp);
        toolboxBtn = GlassKit.button(c, R.drawable.ic_toolbox, 46, "工具箱", Ui.ROLE_TEXT);
        toolboxBtn.setOnClickListener(v -> {
            input.clearFocus();
            listener.onOpenToolbox();
        });
        actionRow.addView(toolboxBtn, new LinearLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 46)));
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        arlp.bottomMargin = Ui.dp(c, 10);
        bottomBox.addView(actionRow, arlp);
        bottomBox.addView(shelf, new LinearLayout.LayoutParams(MATCH, WRAP));

        refreshSites(null);
        refreshRecent(null);
        bringChildToFront(suggest);
        setInsets(0, 0);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(() -> {
            if (!input.hasFocus()) searchBar.requestFocus();
        });
    }

    /** 首页玻璃指向全屏背景层。 */
    public void bindBackdrop(BackgroundLayer bg) {
        GlassKit.bindBackdrop(searchBar, bg);
        GlassKit.bindBackdrop(settingsBtn, bg);
        GlassKit.bindBackdrop(accountBtn, bg);
        GlassKit.bindBackdrop(toolboxBtn, bg);
        GlassKit.bindBackdrop(privateBtn, bg);
        GlassKit.bindBackdrop(privateBadge, bg);
        GlassKit.bindBackdrop(shelf, bg);
        GlassKit.bindBackdrop(suggest, bg);
    }

    /** 切换无痕浏览的首页指示（顶部徽标 + 按钮描述）。 */
    public void setPrivateMode(boolean on) {
        privateMode = on;
        privateBadge.setVisibility(on ? VISIBLE : GONE);
        privateBadge.setAlpha(1f);
        privateBtn.setContentDescription(on ? "退出无痕浏览" : "进入无痕浏览");
        privateBtn.setAlpha(1f);
    }

    public boolean isPrivateMode() {
        return privateMode;
    }

    /** 应用自定义首页设置：模块显隐、首页标题。 */
    public void applySettings(HomeSettings hs) {
        if (hs == null) return;
        showSearch = hs.showSearch();
        showSites = hs.showSites();
        showRecent = hs.showRecent();
        searchBar.setVisibility(showSearch ? VISIBLE : GONE);
        shelf.setVisibility(showSites ? VISIBLE : GONE);
        String title = hs.title();
        homeTitle.setText(title);
        homeTitle.setVisibility(title.isEmpty() ? GONE : VISIBLE);
        updateSuggestVisibility();
        requestLayout();
    }

    public void setAccountState(boolean loggedIn) {
        int role = loggedIn ? Ui.ROLE_ACCENT : Ui.ROLE_TEXT;
        accountIcon.setTag(R.id.tag_role, role);
        accountIcon.setColorFilter(Ui.colorFor(role, ThemeManager.get(getContext()).palette()));
        accountBtn.setContentDescription(loggedIn ? "账户（已登录）" : "账户（未登录）");
    }

    /** 刷新底部“常用网站”框（自定义快捷网站 + 收藏；为空时显示引导文案）。 */
    public void refreshSites(List<Site> items) {
        Context c = getContext();
        MonetPalette p = ThemeManager.get(c).palette();
        // 收藏 / 快捷网站未变化时跳过整排重建：从设置页返回、页面完成都会触发 refreshHome，
        // 每次都 removeAllViews 重建几十个控件会造成可见的掉帧
        StringBuilder kb = new StringBuilder().append(System.identityHashCode(p)).append('|');
        if (items != null) {
            for (Site it : items) kb.append(it.title).append('\u0001').append(it.url).append('\u0002');
        }
        String key = kb.toString();
        if (key.equals(lastSitesKey)) return;
        lastSitesKey = key;
        shelfRow.removeAllViews();
        if (items == null || items.isEmpty()) {
            TextView empty = Ui.text(c, "打开网页后，点底部地址栏 → 收藏\n也可以到「设置 → 自定义首页」添加快捷网站", 12, Ui.ROLE_MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(0f, 1.15f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.topMargin = Ui.dp(c, 6);
            lp.bottomMargin = Ui.dp(c, 6);
            shelfRow.addView(empty, lp);
            return;
        }
        int n = Math.min(items.size(), 8);
        for (int i = 0; i < n; i++) {
            final Site it = items.get(i);
            LinearLayout chip = Ui.col(c);
            chip.setGravity(Gravity.CENTER_HORIZONTAL);
            chip.setPadding(Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 6));
            chip.setClickable(true);

            TextView glyph = Ui.text(c, initial(it.title, it.url), 15, Ui.ROLE_ACCENT);
            Ui.bold(glyph);
            glyph.setGravity(Gravity.CENTER);
            glyph.setBackground(Ui.circle(MonetEngine.withAlpha(p.primary, p.dark ? 0.22f : 0.12f)));
            chip.addView(glyph, new LinearLayout.LayoutParams(Ui.dp(c, 38), Ui.dp(c, 38)));

            String name = it.title == null || it.title.trim().isEmpty() ? hostOf(it.url) : it.title.trim();
            TextView tv = Ui.text(c, name, 11, Ui.ROLE_TEXT);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.dp(c, 64), WRAP);
            nlp.topMargin = Ui.dp(c, 5);
            chip.addView(tv, nlp);

            chip.setOnClickListener(v -> {
                Morph.press(chip);
                listener.onOpenBookmark(it.url);
            });
            shelfRow.addView(chip, new LinearLayout.LayoutParams(Ui.dp(c, 72), WRAP));
        }
    }

    /**
     * 刷新搜索框里的“最近搜索”建议（最多 5 条）。
     * 不再常驻首页；搜索框获得焦点且输入为空时才在搜索框下方展开，点击词条即再次搜索。
     */
    public void refreshRecent(List<String> queries) {
        Context c = getContext();
        recentQueries = queries == null ? new ArrayList<>() : new ArrayList<>(queries);
        StringBuilder kb = new StringBuilder().append(System.identityHashCode(ThemeManager.get(c).palette())).append('|');
        for (String q : recentQueries) kb.append(q).append('\u0001');
        String key = kb.toString();
        if (key.equals(lastRecentKey)) {
            updateSuggestVisibility();
            return;
        }
        lastRecentKey = key;
        suggestBox.removeAllViews();
        int n = Math.min(recentQueries.size(), 5);
        if (n > 0) {
            MonetPalette p = ThemeManager.get(c).palette();
            // 标题行：最近搜索 + 清空
            LinearLayout head = Ui.row(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(c, "最近搜索", 12, Ui.ROLE_MUTED);
            Ui.medium(title);
            title.setLetterSpacing(0.08f);
            head.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView clear = Ui.text(c, "清空", 12, Ui.ROLE_ACCENT);
            clear.setPadding(Ui.dp(c, 10), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2));
            clear.setClickable(true);
            clear.setContentDescription("清空最近搜索");
            clear.setOnClickListener(v -> listener.onClearRecentSearch());
            head.addView(clear, new LinearLayout.LayoutParams(WRAP, WRAP));
            suggestBox.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

            for (int i = 0; i < n; i++) {
                final String q = recentQueries.get(i);
                LinearLayout line = Ui.row(c);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(Ui.dp(c, 2), Ui.dp(c, 9), Ui.dp(c, 4), Ui.dp(c, 9));
                line.setBackground(Ui.roundRect(0x00000000, Ui.dp(c, 10)));
                line.setClickable(true);
                line.setFocusable(true);
                line.setContentDescription("搜索：" + q);

                ImageView ic = Ui.icon(c, R.drawable.ic_history, Ui.ROLE_MUTED);
                LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16));
                iclp.rightMargin = Ui.dp(c, 10);
                line.addView(ic, iclp);

                TextView label = Ui.text(c, q, 14, Ui.ROLE_TEXT);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                line.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1f));

                ImageView go = Ui.icon(c, R.drawable.ic_chevron_right, Ui.ROLE_MUTED);
                go.setAlpha(0.7f);
                line.addView(go, new LinearLayout.LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16)));

                line.setOnClickListener(v -> {
                    Morph.press(line);
                    input.setText("");
                    input.clearFocus();
                    listener.onOpenRecentSearch(q);
                });
                // 行背景按下时泛蓝，提示可点击
                line.setBackground(Ui.roundRect(MonetEngine.withAlpha(p.primary, p.dark ? 0.12f : 0.05f),
                        Ui.dp(c, 10)));
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
                llp.topMargin = Ui.dp(c, 2);
                suggestBox.addView(line, llp);
            }
        }
        updateSuggestVisibility();
    }

    /** 搜索框聚焦且输入为空、并且开启“显示最近搜索”时，在搜索框下方展开最近搜索。 */
    private void updateSuggestVisibility() {
        if (suggest == null || input == null) return;
        boolean empty = input.getText() == null || input.getText().length() == 0;
        boolean show = showRecent && showSearch && !recentQueries.isEmpty()
                && input.hasFocus() && empty;
        if (show == suggestShowing) return;
        suggestShowing = show;
        suggest.animate().cancel();
        if (show) {
            // 从搜索框下沿向下「展开」：以顶部为轴纵向拉伸（0.35 → 1）+ 淡入，而不是整块弹出
            suggest.setVisibility(VISIBLE);
            suggest.setPivotX(suggest.getWidth() > 0 ? suggest.getWidth() / 2f : getWidth() / 2f);
            suggest.setPivotY(0f);
            suggest.setScaleY(0.35f);
            suggest.setAlpha(0f);
            suggest.animate().alpha(1f).scaleY(1f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
            GlassKit.invalidateGlassTree(suggest);
        } else {
            // 收回：纵向压扁并淡出后再隐藏
            suggest.animate().alpha(0f).scaleY(0.5f).setDuration(140)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (!suggestShowing) suggest.setVisibility(GONE);
                    }).start();
        }
    }

    /** 是否正在展开最近搜索建议（测试与无障碍用）。 */
    public boolean isSuggestShowing() {
        return suggestShowing;
    }

    /** 收起搜索建议（搜索框失焦）。 */
    public void hideSuggest() {
        if (input != null) input.clearFocus();
        updateSuggestVisibility();
    }

    public EditText searchInput() {
        return input;
    }

    private static String initial(String title, String url) {
        String s = title != null && !title.trim().isEmpty() ? title.trim() : hostOf(url);
        if (s.isEmpty()) return "?";
        return s.substring(0, 1).toUpperCase();
    }

    private static String hostOf(String url) {
        if (url == null) return "";
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            if (u.getHost() != null) return u.getHost();
        } catch (Exception ignored) {
        }
        return url;
    }

    /** 每次回到首页时的入场动画：图标、搜索框、底部网站框依次上浮淡入。 */
    public void playIntro() {
        if (introPlayed) {
            logoIcon.setAlpha(1f);
            searchBar.setAlpha(1f);
            shelf.setAlpha(1f);
            settingsBtn.setAlpha(1f);
            accountBtn.setAlpha(1f);
            toolboxBtn.setAlpha(1f);
            privateBtn.setAlpha(1f);
            homeTitle.setAlpha(1f);
            return;
        }
        introPlayed = true;
        logoIcon.setAlpha(0f);
        logoIcon.setTranslationY(Ui.dp(getContext(), 18));
        homeTitle.setAlpha(0f);
        searchBar.setAlpha(0f);
        searchBar.setTranslationY(Ui.dp(getContext(), 26));
        shelf.setAlpha(0f);
        shelf.setTranslationY(Ui.dp(getContext(), 22));
        settingsBtn.setAlpha(0f);
        accountBtn.setAlpha(0f);
        toolboxBtn.setAlpha(0f);
        privateBtn.setAlpha(0f);
        logoIcon.animate().alpha(1f).translationY(0f).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        homeTitle.animate().alpha(1f).setDuration(420).start();
        searchBar.animate().alpha(1f).translationY(0f).setDuration(460).setStartDelay(70)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        shelf.animate().alpha(1f).translationY(0f).setDuration(460).setStartDelay(120)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        settingsBtn.animate().alpha(1f).setDuration(380).setStartDelay(140).start();
        accountBtn.animate().alpha(1f).setDuration(380).setStartDelay(140).start();
        toolboxBtn.animate().alpha(1f).setDuration(380).setStartDelay(160).start();
        privateBtn.animate().alpha(1f).setDuration(380).setStartDelay(160).start();
    }

    public void setInsets(int top, int bottom) {
        int screenH = getResources().getDisplayMetrics().heightPixels;
        // 应用图标靠上，与搜索框之间留出间距
        logoLp.topMargin = top + (int) (screenH * 0.115f);
        titleLp.topMargin = logoLp.topMargin + Ui.dp(getContext(), 102);
        searchLp.topMargin = logoLp.topMargin + Ui.dp(getContext(), 150);
        suggestLp.topMargin = searchLp.topMargin + Ui.dp(getContext(), 62 + 8);
        settingsLp.topMargin = top + Ui.dp(getContext(), 10);
        settingsLp.rightMargin = Ui.dp(getContext(), 16);
        accountLp.topMargin = top + Ui.dp(getContext(), 10);
        accountLp.leftMargin = Ui.dp(getContext(), 16);
        privateBadgeLp.topMargin = top + Ui.dp(getContext(), 16);
        bottomLp.bottomMargin = bottom + Ui.dp(getContext(), 26);
        requestLayout();
    }

    /** 记录当前搜索引擎名称（搜索框不显示徽标，仅在无障碍描述里保留）。 */
    public void setEngine(SearchEngine e) {
        if (e == null) return;
        engineName = e.name;
        input.setContentDescription("搜索或输入网址（当前搜索引擎：" + engineName + "）");
    }

    public String engineName() {
        return engineName;
    }

    private void submit() {
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        if (text.isEmpty()) return;
        hideKeyboard();
        input.setText("");
        listener.onSearch(text);
    }

    public void hideKeyboard() {
        Ui.hideKeyboard(this);
        input.clearFocus();
        updateSuggestVisibility();
    }

    public void clearInput() {
        input.setText("");
    }

    public void refreshColors() {
        Ui.tintTree(this, ThemeManager.get(getContext()).palette());
    }
}
