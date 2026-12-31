package com.mybrowser.ui;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.MainActivity;
import com.mybrowser.R;
import com.mybrowser.core.DownloadStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 下载管理面板内容：每秒向 DownloadManager 查询一次进度，只在状态变化时重建列表行，
 * 进度文字则原地更新，避免整页闪烁。
 */
public final class DownloadsContent extends LinearLayout {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity act;
    private final LinearLayout list;
    private final LinearLayout root;
    private final List<Row> rows = new ArrayList<>();
    private long lastSig = Long.MIN_VALUE;
    private boolean ticking;

    private static final class Row {
        long id;
        DownloadStore.Item item;
        TextView status;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!ticking) return;
            DownloadStore store = act.downloads();
            store.refresh();
            render();
            postDelayed(this, 1000);
        }
    };

    public DownloadsContent(MainActivity a) {
        super(a);
        this.act = a;
        setOrientation(VERTICAL);
        int pad = Ui.dp(a, 18);
        setPadding(pad, Ui.dp(a, 14), pad, Ui.dp(a, 18));

        // 抓手 + 标题
        addView(Sheets.header(a, "下载管理"));
        list = Ui.col(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = Ui.dp(a, 6);
        addView(list, lp);
        root = this;
    }

    public void start() {
        if (ticking) return;
        ticking = true;
        lastSig = Long.MIN_VALUE;
        act.downloads().refresh();
        render();
        postDelayed(tick, 1000);
    }

    public void stop() {
        ticking = false;
        removeCallbacks(tick);
    }

    private void render() {
        List<DownloadStore.Item> items = act.downloads().all();
        long sig = items.size();
        for (DownloadStore.Item it : items) {
            sig = sig * 31 + it.id;
            sig = sig * 31 + it.status.hashCode();
        }
        if (sig != lastSig) {
            lastSig = sig;
            rebuild(items);
            return;
        }
        for (Row r : rows) r.status.setText(statusLine(r.item));
    }

    private void rebuild(List<DownloadStore.Item> items) {
        list.removeAllViews();
        rows.clear();
        if (items.isEmpty()) {
            TextView empty = Ui.text(act, "暂无下载任务\n\n在网页中长按链接或点击下载链接\n文件会出现在这里", 14, Ui.ROLE_MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(0f, 1.25f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.topMargin = Ui.dp(act, 36);
            lp.bottomMargin = Ui.dp(act, 36);
            list.addView(empty, lp);
            return;
        }
        for (DownloadStore.Item it : items) list.addView(rowView(it));

        boolean hasFinished = false;
        for (DownloadStore.Item it : items) if (!it.isActive()) hasFinished = true;
        if (hasFinished) {
            GlassButton clear = GlassKit.textButton(act, "清空已完成", Ui.ROLE_MUTED);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, Ui.dp(act, 46));
            lp.topMargin = Ui.dp(act, 10);
            clear.setOnClickListener(v -> {
                act.downloads().clearFinished();
                lastSig = Long.MIN_VALUE;
                render();
            });
            list.addView(clear, lp);
        }
    }

    private View rowView(final DownloadStore.Item it) {
        LinearLayout row = Ui.row(act);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        rlp.topMargin = Ui.dp(act, 8);
        row.setLayoutParams(rlp);
        row.setBackground(Ui.roundRect(Ui.groupFill(act.theme().palette()), Ui.dp(act, 20)));
        row.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));

        LinearLayout texts = Ui.col(act);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        TextView name = Ui.text(act, it.name, 14, Ui.ROLE_TEXT);
        Ui.medium(name);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        TextView status = Ui.text(act, statusLine(it), 12, Ui.ROLE_MUTED);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = Ui.dp(act, 2);
        texts.addView(status, slp);
        row.addView(texts, tlp);

        Row holder = new Row();
        holder.id = it.id;
        holder.item = it;
        holder.status = status;
        rows.add(holder);

        if (it.isActive()) {
            GlassButton cancel = GlassKit.button(act, R.drawable.ic_close, 40, "取消下载", Ui.ROLE_TEXT);
            cancel.setOnClickListener(v -> {
                act.downloads().cancel(it);
                lastSig = Long.MIN_VALUE;
                render();
            });
            row.addView(cancel, sideLp());
        } else if (DownloadStore.ST_SUCCESS.equals(it.status)) {
            // 整行可点：点击已完成的项目直接弹出“打开 / 安装”跳转窗口
            row.setClickable(true);
            row.setOnClickListener(v -> act.openDownload(it));
            GlassButton open = GlassKit.button(act, R.drawable.ic_chevron_right, 40, "打开文件", Ui.ROLE_ACCENT);
            open.setOnClickListener(v -> act.openDownload(it));
            row.addView(open, sideLp());
        }

        GlassButton del = GlassKit.button(act, R.drawable.ic_delete, 40, "删除记录", Ui.ROLE_MUTED);
        del.setOnClickListener(v -> {
            act.downloads().remove(it);
            lastSig = Long.MIN_VALUE;
            render();
        });
        row.addView(del, sideLp());
        return row;
    }

    private LinearLayout.LayoutParams sideLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 40));
        lp.leftMargin = Ui.dp(act, 6);
        return lp;
    }

    private static String statusLine(DownloadStore.Item it) {
        String size = "";
        if (it.total > 0) {
            if (it.done > 0 && it.done < it.total) {
                size = String.format(Locale.ROOT, " · %d%% · %s / %s", Math.round(it.done * 100f / it.total),
                        DownloadStore.prettySize(it.done), DownloadStore.prettySize(it.total));
            } else {
                size = " · " + DownloadStore.prettySize(it.total);
            }
        } else if (it.done > 0) {
            size = " · " + DownloadStore.prettySize(it.done);
        }
        switch (it.status) {
            case DownloadStore.ST_SUCCESS:
                return "已完成" + size;
            case DownloadStore.ST_RUNNING:
                return "下载中" + size;
            case DownloadStore.ST_PENDING:
                return "等待中" + size;
            case DownloadStore.ST_PAUSED:
                return "已暂停" + size;
            case DownloadStore.ST_CANCELED:
                return "已取消";
            default:
                return "下载失败";
        }
    }
}
