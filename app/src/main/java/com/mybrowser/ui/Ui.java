package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.R;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

/**
 * 轻量 UI 工具：dp/sp 换算、文字与图标构造、着色角色遍历、圆角背景。
 * 文字/图标的颜色不写死，统一用 tag_role 标记角色，主题变化时由 {@link #tintTree} 统一刷新。
 */
public final class Ui {

    /** 主要文字（onSurface） */
    public static final int ROLE_TEXT = 0;
    /** 次要文字（onSurfaceVariant） */
    public static final int ROLE_MUTED = 1;
    /** 强调色文字/图标（primary） */
    public static final int ROLE_ACCENT = 2;
    /** 强调色背景上的文字（onPrimary） */
    public static final int ROLE_ON_ACCENT = 3;
    public static final int ROLE_DANGER = 4;
    public static final int ROLE_FIXED_WHITE = 5;
    /** 纯 View 的强调色背景（如进度条） */
    public static final int ROLE_ACCENT_BG = 6;

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView text(Context c, String s, float sizeSp, int role) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTag(R.id.tag_role, role);
        t.setTextColor(colorFor(role, ThemeManager.get(c).palette()));
        t.setTypeface(Fonts.regular(c));
        applyTextShadow(t);
        return t;
    }

    /**
     * 统一给文字加一层柔和的投影：字重看起来更立体，压在液态玻璃 / 照片底页 / 网页内容上
     * 也更容易看清。阴影半径与偏移随字号等比缩放，深色主题下投影更实一些。
     */
    public static void applyTextShadow(TextView t) {
        if (t == null) return;
        try {
            ThemeManager tm = ThemeManager.get(t.getContext());
            MonetPalette p = tm.palette();
            Object roleTag = t.getTag(R.id.tag_role);
            int role = roleTag instanceof Integer ? (Integer) roleTag : 0;
            float radius = 0f, dy = 0f;
            int color = 0;
            if (tm.textShadowEnabled()) {
                float size = t.getTextSize();
                if (size <= 0f) size = sp(t.getContext(), 14f);
                radius = Math.max(1.2f, size * 0.14f);
                dy = Math.max(0.6f, size * 0.045f);
                boolean lightInk = role == ROLE_ON_ACCENT || role == ROLE_FIXED_WHITE;
                color = lightInk ? 0x80000000 : (p.dark ? 0x99000000 : 0x4D000000);
            }
            // 缓存上次参数：主题刷新遍历整页几百个文字时，没变化的文字直接跳过 setShadowLayer，
            // 避免每次刷新都让整页文字重绘（也是二级页面卡顿的来源之一）
            String key = radius + "|" + dy + "|" + color;
            Object old = t.getTag(R.id.tag_shadow);
            if (key.equals(old)) return;
            t.setTag(R.id.tag_shadow, key);
            t.setShadowLayer(radius, 0f, dy, color);
        } catch (Throwable ignored) {
        }
    }

    public static TextView medium(TextView t) {
        t.setTypeface(Fonts.medium(t.getContext()));
        return t;
    }

    public static TextView bold(TextView t) {
        t.setTypeface(Fonts.bold(t.getContext()));
        return t;
    }

    /** 构造图标 ImageView；尺寸需由调用方 setLayoutParams 指定。 */
    public static ImageView icon(Context c, int res, int role) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setTag(R.id.tag_role, role);
        iv.setColorFilter(colorFor(role, ThemeManager.get(c).palette()));
        return iv;
    }

    /** 固定尺寸图标的快捷方式（LinearLayout 里居中）。 */
    public static ImageView iconView(Context c, int res, int sizeDp, int role) {
        ImageView iv = icon(c, res, role);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        lp.gravity = Gravity.CENTER_VERTICAL;
        iv.setLayoutParams(lp);
        return iv;
    }

    public static View vspace(Context c, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, hDp)));
        return v;
    }

    public static View hspace(Context c, int wDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, wDp), 1));
        return v;
    }

    public static int colorFor(int role, MonetPalette p) {
        switch (role) {
            case ROLE_TEXT:
                return p.onSurface;
            case ROLE_MUTED:
                return p.onSurfaceVariant;
            case ROLE_ACCENT:
                return p.primary;
            case ROLE_ON_ACCENT:
                return p.onPrimary;
            case ROLE_DANGER:
                return p.danger;
            case ROLE_FIXED_WHITE:
                return 0xFFFFFFFF;
            case ROLE_ACCENT_BG:
                return p.primary;
            default:
                return p.onSurface;
        }
    }

    /** 按主题重新着色整棵树的文字、图标与纯色背景。 */
    public static void tintTree(View root, MonetPalette p) {
        Object tag = root.getTag(R.id.tag_role);
        if (tag instanceof Integer) {
            int role = (Integer) tag;
            int color = colorFor(role, p);
            if (root instanceof EditText) {
                EditText e = (EditText) root;
                e.setTextColor(color);
                e.setHintTextColor(p.onSurfaceVariant);
                applyTextShadow(e);
            } else if (root instanceof TextView) {
                ((TextView) root).setTextColor(color);
                applyTextShadow((TextView) root);
            } else if (root instanceof ImageView) {
                ((ImageView) root).setColorFilter(color);
            } else if (role == ROLE_ACCENT_BG) {
                root.setBackgroundColor(color);
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) tintTree(g.getChildAt(i), p);
        }
    }

    public static GradientDrawable roundRect(int fill, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable roundRect(int fill, float radiusPx, int strokeColor, float strokePx) {
        GradientDrawable g = roundRect(fill, radiusPx);
        g.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return g;
    }

    public static GradientDrawable circle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        return g;
    }

    /** 分组的半透明底色（设置页 / 面板内的小卡片，不是交互组件）：以白为主。 */
    public static int groupFill(MonetPalette p) {
        return p.dark ? 0x1FFFFFFF : 0xB8FFFFFF;
    }

    /** 输入框的圆角底色。 */
    public static int inputFill(MonetPalette p) {
        return p.dark ? 0x1FFFFFFF : 0x14000000;
    }

    public static void setMargins(View v, int left, int top, int right, int bottom) {
        if (v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) v.getLayoutParams()).setMargins(left, top, right, bottom);
            v.requestLayout();
        }
    }

    /** 关闭系统自动填充（API 26+ 才有该方法）。 */
    public static void noAutofill(View v) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
    }

    /**
     * 统一收起软键盘：同时走 API 30+ 的 WindowInsetsController 与旧版 IMM，并清除当前焦点。
     * 跳转网页 / 回首页 / 关闭面板时调用，避免输入框所在的视图已隐藏但输入法仍停留在页面上方。
     * 立即收一次，下一帧再补收一次，防止 WebView 获焦或视图切换时部分机型把键盘重新拉起。
     */
    public static void hideKeyboard(View anchor) {
        if (anchor == null) return;
        hideKeyboardNow(anchor);
        try {
            anchor.post(() -> hideKeyboardNow(anchor));
        } catch (Throwable ignored) {
        }
    }

    private static void hideKeyboardNow(View anchor) {
        if (anchor == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController ctl = anchor.getWindowInsetsController();
                if (ctl != null) ctl.hide(WindowInsets.Type.ime());
            }
        } catch (Throwable ignored) {
        }
        try {
            InputMethodManager imm = (InputMethodManager) anchor.getContext()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                IBinder token = anchor.getWindowToken();
                if (token != null) imm.hideSoftInputFromWindow(token, 0);
            }
        } catch (Throwable ignored) {
        }
        try {
            View focused = anchor.findFocus();
            if (focused != null) focused.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 屏蔽点击组件时系统绘制的默认焦点高亮白框（API 26+）。
     * 主题里已设置 defaultFocusHighlightEnabled=false，这里再遍历一次作为双保险（对话框、面板等后加的视图同样生效）。
     */
    public static void disableFocusHighlight(View root) {
        if (root == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            root.setDefaultFocusHighlightEnabled(false);
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) disableFocusHighlight(g.getChildAt(i));
        }
    }
}
