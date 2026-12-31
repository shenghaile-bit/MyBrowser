package com.mybrowser.core;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.content.res.Resources;

/**
 * 让 WebView 的深浅色跟随浏览器自己的主题设置（而不是系统深色模式）。
 *
 * <p>WebView 在创建与解析网页媒体查询时会读取 Context 的 Configuration.uiMode：
 * 系统处于深色模式、而浏览器被用户设为浅色时，网页会因为 {@code prefers-color-scheme: dark}
 * 自动变深，导致“浏览器是浅色、网页却变深色”的不统一。这里包装一个 Context，
 * 把 uiMode 固定为当前 {@link ThemeManager#isDark()} 对应的值，按模式缓存 Resources，
 * 使 {@code prefers-color-scheme} 与浏览器全局浅 / 深色保持一致。
 */
public final class ThemedContext extends ContextWrapper {

    private final Context base;
    private Resources lightResources;
    private Resources darkResources;

    public ThemedContext(Context base) {
        super(base);
        this.base = base;
    }

    /** 按当前主题深浅创建 WebView 用的 Context。 */
    public static Context wrap(Context c) {
        if (c instanceof ThemedContext) return c;
        return new ThemedContext(c);
    }

    @Override
    public Resources getResources() {
        boolean dark = ThemeManager.get(base).isDark();
        Resources cached = dark ? darkResources : lightResources;
        if (cached != null) return cached;
        Resources res = build(dark);
        if (dark) darkResources = res;
        else lightResources = res;
        return res;
    }

    private Resources build(boolean dark) {
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        int mask = Configuration.UI_MODE_NIGHT_MASK;
        cfg.uiMode = (cfg.uiMode & ~mask) | (dark ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(cfg).getResources();
    }

    @Override
    public Context getApplicationContext() {
        // 不要让 WebView 退回 Application 的 Context（那会丢失这里的深浅模式覆盖）
        return this;
    }
}
