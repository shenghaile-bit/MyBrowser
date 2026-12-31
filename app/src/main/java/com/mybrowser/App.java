package com.mybrowser;

import android.app.Application;
import android.content.Context;

import com.mybrowser.core.ThemeManager;

/** 应用入口：只做轻量初始化，所有状态由各 Store / ThemeManager 自己持久化。 */
public final class App extends Application {

    private static App instance;

    public static App get() {
        return instance;
    }

    public static Context ctx() {
        return instance.getApplicationContext();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        // 预热主题（读取照片、莫奈种子、玻璃参数）
        ThemeManager.get(this);
    }
}
