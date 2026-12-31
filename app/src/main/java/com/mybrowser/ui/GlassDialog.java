package com.mybrowser.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.core.ThemeManager;

/**
 * 居中的液态玻璃对话框。用于网页授权询问（含“空白授权”）、下载确认等必须由用户明确选择的场景。
 * 不可取消的对话框（如权限请求）会忽略返回键，必须点击按钮。
 */
public final class GlassDialog {

    public interface OnChoose {
        void onChoose(int index);
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static GlassDialog sCurrent;

    private final Activity act;
    private final FrameLayout overlay;
    private final BackgroundLayer bg;
    private final OnChoose cb;
    private final boolean cancelable;
    private final int cancelIndex;
    private GlassSurface card;
    private View scrim;
    private View morphSource;
    private boolean finished;

    private GlassDialog(Activity act, FrameLayout overlay, BackgroundLayer bg, OnChoose cb,
                        boolean cancelable, int cancelIndex) {
        this.act = act;
        this.overlay = overlay;
        this.bg = bg;
        this.cb = cb;
        this.cancelable = cancelable;
        this.cancelIndex = cancelIndex;
    }

    /**
     * @param labels      按钮文字，自上而下
     * @param roles       按钮文字颜色角色（见 Ui.ROLE_*），可为 null
     * @param cancelable  点击遮罩 / 返回键能否关闭
     * @param cancelIndex 取消时回调的下标，-1 不回调
     */
    public static void show(Activity act, FrameLayout overlay, BackgroundLayer bg, String title, String message,
                            String[] labels, int[] roles, boolean cancelable, int cancelIndex, OnChoose cb) {
        if (sCurrent != null) sCurrent.closeNow();
        GlassDialog d = new GlassDialog(act, overlay, bg, cb, cancelable, cancelIndex);
        d.build(title, message, labels, roles);
        sCurrent = d;
    }

    /** 返回键处理：有对话框时消费掉。 */
    public static boolean handleBack() {
        if (sCurrent == null) return false;
        sCurrent.onBack();
        return true;
    }

    public static boolean isShowing() {
        return sCurrent != null;
    }

    /** 当前对话框卡片（用于可预见性返回手势动画）。 */
    public static View cardView() {
        return sCurrent == null ? null : sCurrent.card;
    }

    public static void closeAll() {
        if (sCurrent != null) sCurrent.closeNow();
    }

    private void build(String title, String message, String[] labels, int[] roles) {
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        ThemeManager tm = ThemeManager.get(act);

        scrim = new View(act);
        scrim.setBackgroundColor(tm.palette().scrim);
        scrim.setAlpha(0f);
        if (cancelable) scrim.setOnClickListener(v -> dismiss(true));
        overlay.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        card = GlassKit.card(act);
        card.setClickable(true);
        // 采样源只取纯背景层：不能取包含 WebView 容器的父布局（WebView 开了硬件层，
        // 捕获时会画成黑块导致对话框发黑），也不能取包含 overlay 的根布局（会采到对话框自身）
        GlassKit.bindBackdrop(card, bg);
        LinearLayout content = Ui.col(act);
        int pad = Ui.dp(act, 22);
        content.setPadding(pad, Ui.dp(act, 22), pad, Ui.dp(act, 18));

        TextView t = Ui.text(act, title, 19, Ui.ROLE_TEXT);
        Ui.bold(t);
        content.addView(t);

        if (message != null && !message.isEmpty()) {
            TextView m = Ui.text(act, message, 14, Ui.ROLE_MUTED);
            m.setLineSpacing(0f, 1.22f);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            mlp.topMargin = Ui.dp(act, 10);
            content.addView(m, mlp);
        }

        int btnW = Math.min(screenW - Ui.dp(act, 48), Ui.dp(act, 340));
        if (labels != null) {
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                int role = roles != null && i < roles.length ? roles[i] : Ui.ROLE_TEXT;
                GlassButton b = GlassKit.textButton(act, labels[i], role);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, Ui.dp(act, 50));
                blp.topMargin = Ui.dp(act, i == 0 ? 20 : 10);
                b.setOnClickListener(v -> {
                    dismiss(false);
                    if (cb != null) cb.onChoose(idx);
                });
                content.addView(b, blp);
            }
        }

        card.addView(content, new FrameLayout.LayoutParams(MATCH, WRAP));
        int w = Math.min(btnW + Ui.dp(act, 4), screenW - Ui.dp(act, 32));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, WRAP, Gravity.CENTER);
        overlay.addView(card, lp);

        // 有最近点击的按钮时，对话框从按钮的形状与位置展开；没有来源则保留缩放淡入
        morphSource = Morph.recentSource(act.getWindow().getDecorView(), 1100);
        card.setAlpha(1f);
        boolean morph = Morph.reveal(card, morphSource, 280, null);
        if (!morph) {
            card.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            card.post(() -> {
                if (card == null) return;
                card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                        .setDuration(240)
                        .setInterpolator(new DecelerateInterpolator(1.6f)).start();
            });
        }
        if (scrim != null) scrim.animate().alpha(1f).setDuration(200).start();
        card.setContentDescription(title);
    }

    private void onBack() {
        if (cancelable) dismiss(true);
        // 不可取消（例如网页权限询问）时忽略返回键，必须明确选择
    }

    private void dismiss(boolean byUser) {
        if (finished) return;
        finished = true;
        final GlassSurface c = card;
        final View s = scrim;
        if (sCurrent == this) sCurrent = null;

        if (c != null) {
            c.animate().cancel();
            Morph.cancel(c);
            final Runnable remove = () -> {
                if (c.getParent() != null) overlay.removeView(c);
            };
            boolean concealed = Morph.conceal(c, morphSource, 170, remove);
            if (!concealed) {
                c.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(150)
                        .withEndAction(remove).start();
            }
        }
        if (s != null) {
            s.animate().alpha(0f).setDuration(150)
                    .withEndAction(() -> {
                        if (s.getParent() != null) overlay.removeView(s);
                    }).start();
        }
        if (byUser && cancelable && cancelIndex >= 0 && cb != null) cb.onChoose(cancelIndex);
    }

    private void closeNow() {
        finished = true;
        if (sCurrent == this) sCurrent = null;
        if (card != null) {
            card.animate().cancel();
            Morph.cancel(card);
            if (card.getParent() == overlay) overlay.removeView(card);
        }
        if (scrim != null && scrim.getParent() == overlay) overlay.removeView(scrim);
        card = null;
        scrim = null;
    }
}
