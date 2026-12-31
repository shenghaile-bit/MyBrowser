package com.mybrowser.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 自定义网址栏设置：胶囊宽度比例、胶囊高度、是否显示刷新按钮。
 * 存取均为静态方法，由 WebPageView 实时读取，设置页修改后返回主页自动生效。
 */
public final class BarSettings {

    private static final String PREFS = "bar_settings";
    private static final String KEY_WIDTH = "width_pct";
    private static final String KEY_HEIGHT = "height_dp";
    private static final String KEY_REFRESH = "show_refresh";

    public static final int DEFAULT_WIDTH_PCT = 62;
    public static final int DEFAULT_HEIGHT_DP = 44;

    private BarSettings() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 胶囊宽度占屏幕宽度的百分比（45 ~ 92，默认 62）。 */
    public static int widthPct(Context c) {
        int v = sp(c).getInt(KEY_WIDTH, DEFAULT_WIDTH_PCT);
        return Math.max(45, Math.min(92, v));
    }

    public static void setWidthPct(Context c, int v) {
        sp(c).edit().putInt(KEY_WIDTH, Math.max(45, Math.min(92, v))).apply();
    }

    /** 胶囊高度（dp，38 ~ 60，默认 44）。 */
    public static int heightDp(Context c) {
        int v = sp(c).getInt(KEY_HEIGHT, DEFAULT_HEIGHT_DP);
        return Math.max(38, Math.min(60, v));
    }

    public static void setHeightDp(Context c, int v) {
        sp(c).edit().putInt(KEY_HEIGHT, Math.max(38, Math.min(60, v))).apply();
    }

    /** 地址胶囊内是否显示刷新按钮（默认显示）。 */
    public static boolean showRefresh(Context c) {
        return sp(c).getBoolean(KEY_REFRESH, true);
    }

    public static void setShowRefresh(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_REFRESH, on).apply();
    }
}
