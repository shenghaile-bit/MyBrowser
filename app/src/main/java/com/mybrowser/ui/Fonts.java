package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Typeface;

/**
 * 全局字体：应用内所有文字统一使用微软雅黑（Microsoft YaHei）。
 *
 * <p>字体来源的优先顺序：
 * <ol>
 *   <li>打包在 {@code assets/fonts/} 里的微软雅黑字体文件（{@code msyh.ttf} / {@code msyhbd.ttf}，
 *       或 {@code msyh.ttc} / {@code msyhbd.ttc}），存在即内嵌使用；</li>
 *   <li>系统字体列表中的 "Microsoft YaHei"（设备本身装有微软雅黑时命中）；</li>
 *   <li>都没有时只能退回系统默认字体（Android 系统默认不带微软雅黑）。</li>
 * </ol>
 */
public final class Fonts {

    /** 微软雅黑的字体族名。 */
    public static final String FAMILY = "Microsoft YaHei";

    private static Typeface sRegular, sMedium, sBold;
    private static boolean sReady;

    private Fonts() {
    }

    private static synchronized void load(Context c) {
        if (sReady) return;
        sReady = true;
        Context app = c.getApplicationContext();
        Typeface reg = fromAsset(app, "msyh.ttf", "msyh.ttc", "MicrosoftYaHei.ttf", "Microsoft YaHei.ttf");
        Typeface bd = fromAsset(app, "msyhbd.ttf", "msyhbd.ttc", "MicrosoftYaHei-Bold.ttf", "Microsoft YaHei Bold.ttf");
        if (reg != null) {
            sRegular = reg;
            sBold = bd != null ? bd : Typeface.create(reg, Typeface.BOLD);
            sMedium = bd != null ? bd : reg;
        } else {
            sRegular = Typeface.create(FAMILY, Typeface.NORMAL);
            sMedium = Typeface.create(FAMILY, Typeface.BOLD);
            sBold = sMedium;
        }
    }

    private static Typeface fromAsset(Context app, String... names) {
        try {
            String[] files = app.getAssets().list("fonts");
            if (files == null || files.length == 0) return null;
            for (String want : names) {
                for (String f : files) {
                    if (want.equalsIgnoreCase(f)) {
                        return Typeface.createFromAsset(app.getAssets(), "fonts/" + f);
                    }
                }
            }
        } catch (Throwable ignored) {
            // assets 目录不存在或字体文件损坏：继续走系统字体
        }
        return null;
    }

    public static Typeface regular(Context c) {
        load(c);
        return sRegular;
    }

    public static Typeface medium(Context c) {
        load(c);
        return sMedium;
    }

    public static Typeface bold(Context c) {
        load(c);
        return sBold;
    }
}
