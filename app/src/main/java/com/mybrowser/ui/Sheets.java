package com.mybrowser.ui;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.MainActivity;
import com.mybrowser.R;
import com.mybrowser.core.BookmarkStore;
import com.mybrowser.core.DownloadStore;
import com.mybrowser.core.EngineStore;
import com.mybrowser.core.HistoryStore;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.SearchEngine;
import com.mybrowser.core.ThemeManager;
import com.mybrowser.core.VideoUrls;
import com.mybrowser.player.VideoPlayerActivity;
import com.mybrowser.privacy.PrivacyPolicy;
import com.mybrowser.web.SecureWebView;

import java.util.List;

/**
 * 各个底部玻璃面板的内容构建：地址与工具栏、设置、收藏网站、搜索引擎选择。
 * 所有交互组件都来自液态玻璃组件库（GlassButton / GlassTabs / GlassSlider / GlassSwitch）。
 */
public final class Sheets {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Sheets() {
    }

    public interface Fmt {
        String format(float v);
    }

    public interface SliderApply {
        void on(float v);
    }

    // ================================================================ 通用部件

    static LinearLayout header(final MainActivity a, String titleText) {
        LinearLayout wrap = Ui.col(a);
        View handle = new View(a);
        handle.setBackground(Ui.roundRect(
                MonetEngine.withAlpha(a.theme().palette().onSurfaceVariant, 0.38f), Ui.dp(a, 2)));
        FrameLayout handleBox = new FrameLayout(a);
        handleBox.addView(handle, new FrameLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 5), Gravity.CENTER));
        wrap.addView(handleBox, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 12)));

        LinearLayout head = Ui.row(a);
        TextView title = Ui.text(a, titleText, 19, Ui.ROLE_TEXT);
        Ui.bold(title);
        head.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));
        GlassButton close = GlassKit.button(a, R.drawable.ic_close, 38, "关闭", Ui.ROLE_TEXT);
        close.setOnClickListener(v -> a.dismissSheet());
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 38)));
        wrap.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return wrap;
    }

    public static TextView section(Context c, String text) {
        TextView tv = Ui.text(c, text, 12, Ui.ROLE_MUTED);
        Ui.medium(tv);
        tv.setLetterSpacing(0.06f);
        tv.setPadding(Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 6));
        return tv;
    }

    public static LinearLayout group(Context c) {
        LinearLayout g = Ui.col(c);
        com.mybrowser.core.MonetPalette p = ThemeManager.get(c).palette();
        g.setBackground(Ui.roundRect(Ui.groupFill(p), Ui.dp(c, 20),
                MonetEngine.withAlpha(p.primary, p.dark ? 0.24f : 0.10f), Math.max(1f, Ui.dp(c, 0.8f))));
        int px = Ui.dp(c, 14);
        g.setPadding(px, Ui.dp(c, 6), px, Ui.dp(c, 6));
        return g;
    }

    public static View rowPad(Context c, View v) {
        v.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return v;
    }

    public static void addGroup(LinearLayout root, Context c, View g) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = Ui.dp(c, 6);
        root.addView(g, lp);
    }

    public static View switchRow(Context c, String title, String subtitle, boolean checked, GlassSwitch.Listener onChange) {
        LinearLayout row = Ui.row(c);
        LinearLayout col = Ui.col(c);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        col.addView(Ui.text(c, title, 15, Ui.ROLE_TEXT));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = Ui.text(c, subtitle, 12, Ui.ROLE_MUTED);
            st.setLineSpacing(0f, 1.1f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
            slp.topMargin = Ui.dp(c, 1);
            col.addView(st, slp);
        }
        row.addView(col);
        GlassSwitch sw = GlassKit.toggle(c, title);
        sw.setChecked(checked);
        if (onChange != null) sw.setListener(onChange);
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(Ui.dp(c, 60), Ui.dp(c, 48));
        swlp.leftMargin = Ui.dp(c, 10);
        row.addView(sw, swlp);
        return rowPad(c, row);
    }

    public static GlassTabs segmented(Context c, String[] labels, int selected, GlassTabs.Listener onSelect) {
        GlassTabs tabs = GlassKit.tabs(c);
        for (String s : labels) {
            TextView tv = Ui.text(c, s, 13, Ui.ROLE_TEXT);
            tv.setGravity(Gravity.CENTER);
            tabs.addTab(tv);
        }
        tabs.setSelectedIndex(selected);
        tabs.setListener(onSelect);
        return tabs;
    }

    public static View sliderRow(Context c, String title, float min, float max, float step, float value,
                                 final Fmt fmt, final SliderApply apply) {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.addView(Ui.text(c, title, 15, Ui.ROLE_TEXT), new LinearLayout.LayoutParams(0, WRAP, 1f));
        final TextView val = Ui.text(c, fmt.format(value), 13, Ui.ROLE_MUTED);
        Ui.medium(val);
        top.addView(val);
        col.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));
        GlassSlider slider = GlassKit.slider(c, min, max, step, title);
        slider.setValue(value);
        slider.setListener(new GlassSlider.Listener() {
            @Override
            public void onChange(float v) {
                val.setText(fmt.format(v));
                apply.on(v);
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 48));
        slp.topMargin = Ui.dp(c, 2);
        col.addView(slider, slp);
        return rowPad(c, col);
    }

    public static EditText roundedInput(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setTypeface(Fonts.regular(c));
        e.setBackground(Ui.roundRect(Ui.inputFill(ThemeManager.get(c).palette()), Ui.dp(c, 14)));
        e.setTextSize(14);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setSingleLine(true);
        e.setTag(R.id.tag_role, Ui.ROLE_TEXT);
        e.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        Ui.noAutofill(e);
        Ui.applyTextShadow(e);
        return e;
    }

    private static String safeUrl(String url) {
        return url == null ? "" : url;
    }

    // ================================================================ 地址与工具栏

    public static View address(final MainActivity a) {
        Context c = a;
        final SecureWebView web = a.web();
        final boolean hasWeb = web != null;
        final String url = hasWeb ? safeUrl(web.getUrl()) : "";

        LinearLayout root = Ui.col(c);
        root.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 10));
        root.addView(header(a, "地址与工具"));

        // 网址输入行
        LinearLayout inputWrap = Ui.row(c);
        inputWrap.setBackground(Ui.roundRect(Ui.inputFill(a.theme().palette()), Ui.dp(c, 22)));
        inputWrap.setPadding(Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        final EditText input = new EditText(c);
        input.setBackground(null);
        input.setTypeface(Fonts.regular(c));
        input.setText(url);
        input.setHint("输入网址或搜索内容");
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setTag(R.id.tag_role, Ui.ROLE_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 8), 0);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setSelectAllOnFocus(true);
        Ui.noAutofill(input);
        inputWrap.addView(input, new LinearLayout.LayoutParams(0, Ui.dp(c, 42), 1f));

        final Runnable submit = () -> {
            String s = input.getText() == null ? "" : input.getText().toString().trim();
            if (s.isEmpty()) return;
            a.dismissSheet();
            a.submitInput(s);
        };
        // 前往箭头只保留图标，不再套圆形玻璃框
        ImageView go = Ui.icon(c, R.drawable.ic_arrow_right, Ui.ROLE_ACCENT);
        go.setPadding(Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9));
        go.setClickable(true);
        go.setFocusable(true);
        go.setContentDescription("前往");
        go.setOnClickListener(v -> submit.run());
        inputWrap.addView(go, new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams iwlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        iwlp.topMargin = Ui.dp(c, 8);
        root.addView(inputWrap, iwlp);

        // 最近浏览：直接集成在工具箱里（单行紧凑排列），点一条即可回到该页面；无痕模式下不显示历史
        List<HistoryStore.Visit> recentVisits = a.isPrivateMode() || a.history() == null
                ? null : a.history().visits();
        if (recentVisits != null && !recentVisits.isEmpty()) {
            LinearLayout recentLine = Ui.row(c);
            recentLine.setGravity(Gravity.CENTER_VERTICAL);
            TextView rl = Ui.text(c, "最近浏览", 11, Ui.ROLE_MUTED);
            Ui.medium(rl);
            rl.setSingleLine(true);
            recentLine.addView(rl, new LinearLayout.LayoutParams(WRAP, WRAP));

            HorizontalScrollView hsv = new HorizontalScrollView(c);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout chips = Ui.row(c);
            chips.setGravity(Gravity.CENTER_VERTICAL);
            int count = Math.min(recentVisits.size(), 4);
            for (int i = 0; i < count; i++) {
                final HistoryStore.Visit it = recentVisits.get(i);
                String name = it.title == null || it.title.trim().isEmpty()
                        ? HistoryStore.hostOf(it.url) : it.title.trim();
                TextView chip = Ui.text(c, name, 11, Ui.ROLE_TEXT);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMaxWidth(Ui.dp(c, 96));
                chip.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
                chip.setBackground(Ui.roundRect(Ui.groupFill(a.theme().palette()), Ui.dp(c, 11),
                        MonetEngine.withAlpha(a.theme().palette().primary,
                                a.theme().palette().dark ? 0.22f : 0.10f), Math.max(1f, Ui.dp(c, 0.7f))));
                chip.setClickable(true);
                chip.setContentDescription("浏览记录：" + name);
                chip.setOnClickListener(v -> {
                    a.dismissSheet();
                    a.openUrl(it.url);
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(WRAP, WRAP);
                clp.leftMargin = Ui.dp(c, 6);
                chips.addView(chip, clp);
            }
            hsv.addView(chips, new HorizontalScrollView.LayoutParams(WRAP, WRAP));
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, WRAP, 1f);
            hl.leftMargin = Ui.dp(c, 8);
            recentLine.addView(hsv, hl);

            TextView all = Ui.text(c, "全部", 11, Ui.ROLE_ACCENT);
            all.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2));
            all.setClickable(true);
            all.setContentDescription("全部浏览记录");
            all.setOnClickListener(v -> a.openHistory());
            recentLine.addView(all, new LinearLayout.LayoutParams(WRAP, WRAP));

            LinearLayout.LayoutParams rllp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rllp.topMargin = Ui.dp(c, 6);
            root.addView(recentLine, rllp);
        }

        // 工具网格
        final boolean bookmarked = hasWeb && !url.isEmpty() && a.bookmarks().contains(url);
        LinearLayout grid = Ui.col(c);

        LinearLayout row1 = Ui.row(c);
        row1.addView(tool(a, R.drawable.ic_back, "返回", hasWeb && web.canGoBack(), () -> {
            a.dismissSheet();
            a.goBack();
        }));
        row1.addView(tool(a, R.drawable.ic_forward, "前进", hasWeb && web.canGoForward(), () -> {
            a.dismissSheet();
            a.goForward();
        }));
        row1.addView(tool(a, R.drawable.ic_refresh, "刷新", hasWeb, () -> {
            a.dismissSheet();
            a.reload();
        }));
        row1.addView(tool(a, R.drawable.ic_home, "主页", true, () -> {
            a.dismissSheet();
            a.goHome();
        }));
        grid.addView(row1);

        LinearLayout row2 = Ui.row(c);
        row2.addView(tool(a, bookmarked ? R.drawable.ic_star_fill : R.drawable.ic_star,
                bookmarked ? "已收藏" : "收藏", hasWeb, () -> {
                    a.toggleBookmark();
                    a.reopenAddressSheet();
                }));
        row2.addView(tool(a, R.drawable.ic_tabs, "标签页", true, () -> a.openTabs()));
        row2.addView(tool(a, R.drawable.ic_plus, "新标签", true,
                () -> a.newTabAndOpenSheet()));
        row2.addView(tool(a, R.drawable.ic_history, "浏览记录", true, () -> a.openHistory()));
        grid.addView(row2);

        LinearLayout row3 = Ui.row(c);
        row3.addView(tool(a, R.drawable.ic_incognito, a.isPrivateMode() ? "退出无痕" : "无痕", true, () -> {
            a.dismissSheet();
            a.togglePrivateMode();
        }));
        row3.addView(tool(a, R.drawable.ic_video, "视频", hasWeb, () -> {
            a.dismissSheet();
            a.openVideoPlayer();
        }));
        row3.addView(tool(a, R.drawable.ic_download, "下载", true, () -> a.openDownloads()));
        row3.addView(tool(a, R.drawable.ic_share, "分享", hasWeb, () -> {
            a.shareCurrent();
            a.dismissSheet();
        }));
        row3.addView(tool(a, R.drawable.ic_settings, "设置", true, () -> {
            a.dismissSheet();
            a.openSettings();
        }));
        row3.addView(tool(a, R.drawable.ic_account, "账户", true, () -> {
            a.dismissSheet();
            a.openAccount();
        }));
        grid.addView(row3);

        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(MATCH, WRAP);
        glp.topMargin = Ui.dp(c, 2);
        root.addView(grid, glp);

        // 底部：提示文案 + 一键关闭 / 开启液态玻璃（同一行，不额外占高度）
        LinearLayout foot = Ui.row(c);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView tip = Ui.text(c, a.isPrivateMode()
                        ? "无痕模式 · 不记录历史 · 退出时清除数据"
                        : "多标签并行 · 无痕浏览 · WebRTC 已屏蔽",
                11, Ui.ROLE_MUTED);
        tip.setSingleLine(true);
        tip.setEllipsize(TextUtils.TruncateAt.END);
        foot.addView(tip, new LinearLayout.LayoutParams(0, WRAP, 1f));

        final boolean glassOn = a.theme().glassEnabled();
        String toggleLabel = glassOn ? "关闭液态玻璃" : "开启液态玻璃";
        TextView glassToggle = Ui.text(c, toggleLabel, 11, Ui.ROLE_ACCENT);
        glassToggle.setSingleLine(true);
        glassToggle.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 2), Ui.dp(c, 3));
        glassToggle.setClickable(true);
        glassToggle.setFocusable(true);
        glassToggle.setContentDescription(toggleLabel);
        glassToggle.setOnClickListener(v -> {
            a.theme().setGlassEnabled(!a.theme().glassEnabled());
            a.reopenAddressSheet();
        });
        foot.addView(glassToggle, new LinearLayout.LayoutParams(WRAP, WRAP));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = Ui.dp(c, 4);
        root.addView(foot, tlp);
        return root;
    }

    public static View tool(MainActivity a, int icon, String label, boolean enabled, final Runnable action) {
        LinearLayout col = Ui.col(a);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        col.setLayoutParams(lp);

        GlassButton b = GlassKit.button(a, icon, 44, label, Ui.ROLE_TEXT);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.32f);
        b.setOnClickListener(v -> {
            if (enabled) action.run();
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44));
        blp.topMargin = Ui.dp(a, 3);
        col.addView(b, blp);

        TextView tv = Ui.text(a, label, 11, Ui.ROLE_MUTED);
        tv.setGravity(Gravity.CENTER);
        tv.setAlpha(enabled ? 1f : 0.5f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = Ui.dp(a, 2);
        col.addView(tv, tlp);
        return col;
    }

    // ================================================================ 收藏网站

    public static View bookmarks(final MainActivity a) {
        Context c = a;
        LinearLayout root = Ui.col(c);
        root.setPadding(Ui.dp(c, 18), Ui.dp(c, 14), Ui.dp(c, 18), Ui.dp(c, 18));
        root.addView(header(a, "收藏网站"));

        List<BookmarkStore.Item> items = a.bookmarks().all();
        if (items.isEmpty()) {
            TextView empty = Ui.text(c, "还没有收藏的网站\n\n打开网页后点击底部地址栏 → 收藏\n常用网站就会出现在这里", 14, Ui.ROLE_MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(0f, 1.28f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.topMargin = Ui.dp(c, 36);
            lp.bottomMargin = Ui.dp(c, 36);
            root.addView(empty, lp);
            return root;
        }

        for (final BookmarkStore.Item it : items) {
            LinearLayout line = Ui.row(c);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
            llp.topMargin = Ui.dp(c, 8);
            line.setLayoutParams(llp);

            LinearLayout texts = Ui.col(c);
            TextView title = Ui.text(c, it.title, 14, Ui.ROLE_TEXT);
            Ui.medium(title);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);
            String host = it.url;
            try {
                android.net.Uri u = android.net.Uri.parse(it.url);
                if (u.getHost() != null) host = u.getHost();
            } catch (Exception ignored) {
            }
            TextView sub = Ui.text(c, host, 11, Ui.ROLE_MUTED);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            texts.addView(sub);

            GlassButton open = GlassKit.rowButton(c, texts, "打开 " + it.title);
            open.setOnClickListener(v -> {
                a.dismissSheet();
                a.openUrl(it.url);
            });
            line.addView(open, new LinearLayout.LayoutParams(0, WRAP, 1f));

            GlassButton del = GlassKit.button(c, R.drawable.ic_delete, 40, "删除收藏", Ui.ROLE_MUTED);
            del.setOnClickListener(v -> {
                a.bookmarks().remove(it.url);
                a.reopenBookmarks();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44));
            dlp.leftMargin = Ui.dp(c, 8);
            line.addView(del, dlp);
            root.addView(line);
        }
        return root;
    }

    // ================================================================ 网页标签页

    public static View tabs(final MainActivity a) {
        Context c = a;
        LinearLayout root = Ui.col(c);
        root.setPadding(Ui.dp(c, 18), Ui.dp(c, 14), Ui.dp(c, 18), Ui.dp(c, 18));
        root.addView(header(a, "网页标签"));

        TextView sub = Ui.text(c, "可同时保留多个网页（最多 8 个），在后台的页面会保留状态，随时切换。",
                12, Ui.ROLE_MUTED);
        sub.setLineSpacing(0f, 1.15f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = Ui.dp(c, 6);
        slp.bottomMargin = Ui.dp(c, 4);
        root.addView(sub, slp);

        int count = a.tabCount();
        int active = a.activeTabIndex();
        for (int i = 0; i < count; i++) {
            final int idx = i;
            final String title = (a.tabIsPrivate(i) ? "无痕 · " : "") + a.tabTitle(i);
            String url = a.tabUrl(i);
            boolean current = i == active;

            LinearLayout line = Ui.row(c);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
            llp.topMargin = Ui.dp(c, 8);
            line.setLayoutParams(llp);

            LinearLayout texts = Ui.col(c);
            TextView t = Ui.text(c, (current ? "● " : "") + title, 14,
                    current ? Ui.ROLE_ACCENT : Ui.ROLE_TEXT);
            Ui.medium(t);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(t);
            TextView u = Ui.text(c, current ? "当前页面 · " + url : url, 11, Ui.ROLE_MUTED);
            u.setSingleLine(true);
            u.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            texts.addView(u);

            GlassButton open = GlassKit.rowButton(c, texts, "切换到 " + title);
            open.setOnClickListener(v -> {
                a.dismissSheet();
                a.switchTab(idx);
            });
            line.addView(open, new LinearLayout.LayoutParams(0, WRAP, 1f));

            GlassButton close = GlassKit.button(c, R.drawable.ic_close, 40, "关闭标签 " + title, Ui.ROLE_MUTED);
            close.setOnClickListener(v -> {
                a.closeTab(idx);
                if (a.tabCount() > 0) a.reopenTabs();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44));
            clp.leftMargin = Ui.dp(c, 8);
            line.addView(close, clp);
            root.addView(line);
        }

        GlassButton newTab = GlassKit.flatButton(c, "＋ 新建标签页", Ui.ROLE_ACCENT);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 46));
        nlp.topMargin = Ui.dp(c, 12);
        newTab.setOnClickListener(v -> {
            a.dismissSheet();
            a.newTabAndOpenSheet();
        });
        root.addView(newTab, nlp);

        GlassButton privateTab = GlassKit.flatButton(c,
                a.isPrivateMode() ? "退出无痕浏览（清除记录）" : "私密浏览（无痕）",
                Ui.ROLE_ACCENT);
        privateTab.setContentDescription("私密浏览");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(MATCH, Ui.dp(c, 46));
        plp.topMargin = Ui.dp(c, 8);
        privateTab.setOnClickListener(v -> {
            a.dismissSheet();
            a.togglePrivateMode();
        });
        root.addView(privateTab, plp);
        return root;
    }

    // ================================================================ 搜索引擎

    public static View engines(final MainActivity a) {
        Context c = a;
        LinearLayout root = Ui.col(c);
        root.setPadding(Ui.dp(c, 18), Ui.dp(c, 14), Ui.dp(c, 18), Ui.dp(c, 18));
        root.addView(header(a, "搜索引擎"));

        TextView sub = Ui.text(c, "选择搜索框默认使用的搜索引擎。自定义引擎可在「设置 → 搜索」里添加。", 12, Ui.ROLE_MUTED);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = Ui.dp(c, 6);
        slp.bottomMargin = Ui.dp(c, 4);
        sub.setLineSpacing(0f, 1.15f);
        root.addView(sub, slp);

        EngineStore store = a.engines();
        for (final SearchEngine e : store.all()) {
            boolean current = e.id.equals(a.engine().id);
            LinearLayout content = Ui.row(c);
            TextView badge = Ui.text(c, e.badge, 14, Ui.ROLE_ACCENT);
            Ui.medium(badge);
            badge.setGravity(Gravity.CENTER);
            content.addView(badge, new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28)));
            TextView name = Ui.text(c, e.name, 15, Ui.ROLE_TEXT);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            nlp.leftMargin = Ui.dp(c, 12);
            content.addView(name, nlp);
            if (current) {
                ImageView ck = Ui.icon(c, R.drawable.ic_check, Ui.ROLE_ACCENT);
                content.addView(ck, new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
            }
            GlassButton row = GlassKit.rowButton(c, content, e.name + (current ? "（当前）" : ""));
            row.setOnClickListener(v -> {
                a.selectEngine(e);
                a.dismissSheet();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rlp.topMargin = Ui.dp(c, 8);
            root.addView(row, rlp);
        }
        return root;
    }

    // ================================================================ 页面视频列表

    /** 当前页面检测到多个视频时，列出可播放的视频供选择，点击后用自有播放器打开。 */
    public static View videoList(final MainActivity a, final List<VideoUrls.Video> videos, final String referer) {
        Context c = a;
        LinearLayout root = Ui.col(c);
        root.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 14));
        root.addView(header(a, "页面视频"));

        TextView tip = Ui.text(c, "检测到 " + videos.size() + " 个可播放视频，选择一个用浏览器播放器打开", 12, Ui.ROLE_MUTED);
        tip.setPadding(Ui.dp(c, 6), Ui.dp(c, 2), Ui.dp(c, 6), Ui.dp(c, 8));
        root.addView(tip, new LinearLayout.LayoutParams(MATCH, WRAP));

        for (int i = 0; i < videos.size(); i++) {
            final VideoUrls.Video v = videos.get(i);
            LinearLayout row = Ui.row(c);
            row.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
            ImageView icon = Ui.icon(c, R.drawable.ic_video, Ui.ROLE_ACCENT);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22)));

            LinearLayout col = Ui.col(c);
            String name = v.sniffed ? VideoUrls.displayTitle(null, v.src, null)
                    : VideoUrls.displayTitle(v.title, v.src, null);
            TextView t = Ui.text(c, name, 14, Ui.ROLE_TEXT);
            Ui.medium(t);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));

            StringBuilder sub = new StringBuilder();
            if (v.sniffed) sub.append("嗅探到的流 · ");
            if (v.durationMs > 0) sub.append(VideoPlayerActivity.fmt(v.durationMs)).append(" · ");
            if (v.width > 0 && v.height > 0) sub.append(v.width).append("×").append(v.height).append(" · ");
            String host = VideoUrls.hostOf(v.src);
            sub.append(host.isEmpty() ? "视频链接" : host);
            TextView st = Ui.text(c, sub.toString(), 11, Ui.ROLE_MUTED);
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(st, new LinearLayout.LayoutParams(MATCH, WRAP));

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            clp.leftMargin = Ui.dp(c, 10);
            row.addView(col, clp);
            ImageView chev = Ui.icon(c, R.drawable.ic_chevron_right, Ui.ROLE_MUTED);
            row.addView(chev, new LinearLayout.LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18)));

            GlassButton btn = GlassKit.rowButton(a, row, name);
            btn.setOnClickListener(x -> {
                a.dismissSheet();
                a.openVideo(v.src, v.title, null, referer, v.currentMs, v.mime);
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, WRAP);
            blp.topMargin = Ui.dp(c, 2);
            root.addView(btn, blp);
        }
        return root;
    }

}
