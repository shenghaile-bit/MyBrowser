package com.mybrowser.core;

import android.content.Context;
import android.content.SharedPreferences;

/** SharedPreferences 的薄封装，按命名空间划分（theme / glass / privacy / bookmarks / downloads / search）。 */
public final class Prefs {

    private final SharedPreferences sp;

    public Prefs(Context c, String name) {
        this.sp = c.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    public String str(String k, String def) {
        return sp.getString(k, def);
    }

    public void put(String k, String v) {
        sp.edit().putString(k, v).apply();
    }

    public boolean bool(String k, boolean def) {
        return sp.getBoolean(k, def);
    }

    public void put(String k, boolean v) {
        sp.edit().putBoolean(k, v).apply();
    }

    public int intValue(String k, int def) {
        return sp.getInt(k, def);
    }

    public void put(String k, int v) {
        sp.edit().putInt(k, v).apply();
    }

    public long longValue(String k, long def) {
        return sp.getLong(k, def);
    }

    public void put(String k, long v) {
        sp.edit().putLong(k, v).apply();
    }

    public boolean has(String k) {
        return sp.contains(k);
    }

    public void remove(String k) {
        sp.edit().remove(k).apply();
    }

    public SharedPreferences raw() {
        return sp;
    }
}
