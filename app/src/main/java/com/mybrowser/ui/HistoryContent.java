package com.mybrowser.ui;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.MainActivity;
import com.mybrowser.R;
import com.mybrowser.core.HistoryStore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 浏览记录面板：分段切换“访问记录”与“搜索记录”，可点击重新打开 / 重新搜索，也可单条删除或清空。
 * 工具箱里也会直接列出最近浏览的几条，方便一键回到之前的网页。
 */
public final class HistoryContent extends LinearLayout {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int SHOW_LIMIT = 40;

    private final MainActivity act;
    private final LinearLayout list;
    private final GlassTabs tabs;
    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.US);
    private int mode = 0;

    public HistoryContent(MainActivity a) {
        super(a);
        this.act = a;
        setOrientation(VERTICAL);
        int pad = Ui.dp(a, 18);
        setPadding(pad, Ui.dp(a, 14), pad, Ui.dp(a, 18));

        addView(Sheets.header(a, "浏览记录"));

        tabs = Sheets.segmented(a, new String[]{"访问记录", "搜索记录"}, mode, slot -> {
            if (mode == slot) return;
            mode = slot;
            rebuild();
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 50));
        tlp.topMargin = Ui.dp(a, 8);
        addView(tabs, tlp);

        list = Ui.col(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = Ui.dp(a, 6);
        addView(list, lp);
        rebuild();
    }

    private void rebuild() {
        list.removeAllViews();
        HistoryStore hs = act.history();
        if (mode == 0) buildVisits(hs);
        else buildSearches(hs);
    }

    private void buildVisits(final HistoryStore hs) {
        List<HistoryStore.Visit> items = hs.visits();
        if (items.isEmpty()) {
            list.addView(emptyView("暂无访问记录\n\n打开网页后，访问过的网站会自动记录在这里"));
            return;
        }
        int n = Math.min(items.size(), SHOW_LIMIT);
        for (int i = 0; i < n; i++) {
            final HistoryStore.Visit it = items.get(i);
            LinearLayout line = Ui.row(act);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
            llp.topMargin = Ui.dp(act, 8);
            line.setLayoutParams(llp);

            LinearLayout texts = Ui.col(act);
            TextView title = Ui.text(act, it.title == null || it.title.isEmpty() ? HistoryStore.hostOf(it.url) : it.title,
                    14, Ui.ROLE_TEXT);
            Ui.medium(title);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);
            TextView sub = Ui.text(act, it.url + " · " + fmt.format(new Date(it.time)), 11, Ui.ROLE_MUTED);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            texts.addView(sub);

            GlassButton open = GlassKit.rowButton(act, texts, "打开 " + it.url);
            open.setOnClickListener(v -> {
                act.dismissSheet();
                act.openUrl(it.url);
            });
            line.addView(open, new LinearLayout.LayoutParams(0, WRAP, 1f));

            GlassButton del = GlassKit.button(act, R.drawable.ic_delete, 40, "删除这条访问记录", Ui.ROLE_MUTED);
            del.setOnClickListener(v -> {
                hs.removeVisit(it.url);
                rebuild();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 44), Ui.dp(act, 44));
            dlp.leftMargin = Ui.dp(act, 8);
            line.addView(del, dlp);
            list.addView(line);
        }
        if (items.size() > SHOW_LIMIT) {
            list.addView(Ui.text(act, "仅显示最近 " + SHOW_LIMIT + " 条，共 " + items.size() + " 条", 11, Ui.ROLE_MUTED));
        }
        GlassButton clear = GlassKit.textButton(act, "清空访问记录", Ui.ROLE_MUTED);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, Ui.dp(act, 46));
        clp.topMargin = Ui.dp(act, 12);
        clear.setOnClickListener(v -> {
            hs.clearVisits();
            rebuild();
        });
        list.addView(clear, clp);
    }

    private void buildSearches(final HistoryStore hs) {
        List<HistoryStore.Search> items = hs.searches();
        if (items.isEmpty()) {
            list.addView(emptyView("暂无搜索记录\n\n在首页或地址栏搜索内容后，搜索词会自动记录在这里"));
            return;
        }
        int n = Math.min(items.size(), SHOW_LIMIT);
        for (int i = 0; i < n; i++) {
            final HistoryStore.Search it = items.get(i);
            LinearLayout line = Ui.row(act);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(MATCH, WRAP);
            llp.topMargin = Ui.dp(act, 8);
            line.setLayoutParams(llp);

            LinearLayout texts = Ui.col(act);
            TextView q = Ui.text(act, it.query, 14, Ui.ROLE_TEXT);
            Ui.medium(q);
            q.setSingleLine(true);
            q.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(q);
            texts.addView(Ui.text(act, fmt.format(new Date(it.time)), 11, Ui.ROLE_MUTED));

            GlassButton open = GlassKit.rowButton(act, texts, "搜索 " + it.query);
            open.setOnClickListener(v -> {
                act.dismissSheet();
                act.submitInput(it.query);
            });
            line.addView(open, new LinearLayout.LayoutParams(0, WRAP, 1f));

            GlassButton del = GlassKit.button(act, R.drawable.ic_delete, 40, "删除这条搜索记录", Ui.ROLE_MUTED);
            del.setOnClickListener(v -> {
                hs.removeSearch(it.query);
                rebuild();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 44), Ui.dp(act, 44));
            dlp.leftMargin = Ui.dp(act, 8);
            line.addView(del, dlp);
            list.addView(line);
        }
        if (items.size() > SHOW_LIMIT) {
            list.addView(Ui.text(act, "仅显示最近 " + SHOW_LIMIT + " 条，共 " + items.size() + " 条", 11, Ui.ROLE_MUTED));
        }
        GlassButton clear = GlassKit.textButton(act, "清空搜索记录", Ui.ROLE_MUTED);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, Ui.dp(act, 46));
        clp.topMargin = Ui.dp(act, 12);
        clear.setOnClickListener(v -> {
            hs.clearSearches();
            rebuild();
        });
        list.addView(clear, clp);
    }

    private View emptyView(String text) {
        TextView empty = Ui.text(act, text, 14, Ui.ROLE_MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = Ui.dp(act, 36);
        lp.bottomMargin = Ui.dp(act, 36);
        empty.setLayoutParams(lp);
        return empty;
    }
}
