package com.mybrowser.core;

import android.content.Context;

import java.util.Locale;

/** 视频播放器设置（倍速、循环、记住进度、手势、画面比例），保存在独立偏好文件里。 */
public final class PlayerSettings {

    private final Prefs prefs;

    public PlayerSettings(Context c) {
        this.prefs = new Prefs(c, "player_settings");
    }

    public float speed() {
        float s = Float.parseFloat(prefs.str("speed", "1.0"));
        if (s < 0.25f || s > 3f) s = 1f;
        return s;
    }

    public void setSpeed(float s) {
        prefs.put("speed", String.format(Locale.US, "%.2f", s));
    }

    public boolean loop() {
        return prefs.bool("loop", false);
    }

    public void setLoop(boolean v) {
        prefs.put("loop", v);
    }

    /** 进入播放器时若视频为横屏，是否自动切到横屏。 */
    public boolean autoLandscape() {
        return prefs.bool("auto_landscape", true);
    }

    public void setAutoLandscape(boolean v) {
        prefs.put("auto_landscape", v);
    }

    /** 是否按地址记住播放进度，下次继续播放。 */
    public boolean resume() {
        return prefs.bool("resume", true);
    }

    public void setResume(boolean v) {
        prefs.put("resume", v);
    }

    public boolean doubleTapSeek() {
        return prefs.bool("double_tap_seek", true);
    }

    public void setDoubleTapSeek(boolean v) {
        prefs.put("double_tap_seek", v);
    }

    public boolean longPressSpeed() {
        return prefs.bool("long_press_speed", true);
    }

    public void setLongPressSpeed(boolean v) {
        prefs.put("long_press_speed", v);
    }

    /** 画面比例：0 适应，1 铺满，2 16:9，3 4:3。 */
    public int scaleMode() {
        int m = prefs.intValue("scale_mode", 0);
        return (m < 0 || m > 3) ? 0 : m;
    }

    public void setScaleMode(int m) {
        prefs.put("scale_mode", Math.max(0, Math.min(3, m)));
    }

    /** 播放界面组件大小比例：0.8 ~ 1.4，默认 1.0（播放器设置 › 界面 › 组件大小）。 */
    public float uiScale() {
        try {
            float s = Float.parseFloat(prefs.str("ui_scale", "1.0"));
            if (Float.isNaN(s)) return 1f;
            return Math.max(0.8f, Math.min(1.4f, s));
        } catch (Throwable t) {
            return 1f;
        }
    }

    public void setUiScale(float s) {
        float v = Math.max(0.8f, Math.min(1.4f, s));
        prefs.put("ui_scale", String.format(Locale.US, "%.2f", v));
    }

    private static String posKey(String url) {
        return "pos_" + Integer.toHexString(url == null ? 0 : url.hashCode());
    }

    public long position(String url) {
        if (url == null) return 0;
        return prefs.longValue(posKey(url), 0);
    }

    public void savePosition(String url, long ms) {
        if (url == null) return;
        prefs.put(posKey(url), Math.max(0, ms));
    }

    public void clearPosition(String url) {
        if (url == null) return;
        prefs.remove(posKey(url));
    }
}
