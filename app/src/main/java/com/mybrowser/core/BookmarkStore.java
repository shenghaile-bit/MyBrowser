package com.mybrowser.core;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 收藏网站：JSON 持久化在 SharedPreferences，新的排在前面。
 * 支持账号作用域：游客使用 "bookmarks"，登录账号使用 "bookmarks_u_xxx"。
 */
public final class BookmarkStore {

    public static final class Item {
        public String title;
        public String url;
        public long addedAt;
    }

    private static final int MAX_ITEMS = 500;

    private final Context ctx;
    private String scope = "";
    private Prefs prefs;
    private final List<Item> items = new ArrayList<>();

    public BookmarkStore(Context c) {
        this(c, "");
    }

    public BookmarkStore(Context c, String scope) {
        this.ctx = c.getApplicationContext();
        switchScope(scope);
    }

    /** 切换账号作用域并重新载入收藏。 */
    public void switchScope(String scope) {
        this.scope = scope == null ? "" : scope;
        prefs = new Prefs(ctx, scope.isEmpty() ? "bookmarks" : "bookmarks_" + scope);
        load();
    }

    public String scope() {
        return scope;
    }

    private void load() {
        items.clear();
        try {
            JSONArray arr = new JSONArray(prefs.str("items", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.title = o.optString("title", "");
                it.url = o.optString("url", "");
                it.addedAt = o.optLong("addedAt", 0);
                if (!it.url.isEmpty()) items.add(it);
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            prefs.put("items", itemsJson().toString());
        } catch (Exception ignored) {
        }
    }

    private JSONArray itemsJson() {
        JSONArray arr = new JSONArray();
        for (Item it : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("title", it.title);
                o.put("url", it.url);
                o.put("addedAt", it.addedAt);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr;
    }

    public List<Item> all() {
        return new ArrayList<>(items);
    }

    public int size() {
        return items.size();
    }

    public boolean contains(String url) {
        if (url == null) return false;
        for (Item it : items) if (it.url.equals(url)) return true;
        return false;
    }

    public void add(String title, String url) {
        if (url == null || url.isEmpty() || contains(url)) return;
        Item it = new Item();
        it.title = title == null || title.trim().isEmpty() ? url : title.trim();
        it.url = url;
        it.addedAt = System.currentTimeMillis();
        items.add(0, it);
        while (items.size() > MAX_ITEMS) items.remove(items.size() - 1);
        save();
    }

    public boolean remove(String url) {
        if (url == null) return false;
        boolean removed = items.removeIf(it -> it.url.equals(url));
        if (removed) save();
        return removed;
    }

    /** 返回 true 表示现在已收藏。 */
    public boolean toggle(String title, String url) {
        if (contains(url)) {
            remove(url);
            return false;
        }
        add(title, url);
        return true;
    }

    public void clear() {
        items.clear();
        save();
    }

    public String exportJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("items", itemsJson());
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** 把另一份收藏 JSON（游客或云端快照）合并进来，去重后按时间倒序。 */
    public void mergeJson(String json) {
        if (json == null || json.trim().isEmpty()) return;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("items");
            if (arr == null) return;
            boolean changed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String url = o.optString("url", "");
                if (url.isEmpty() || contains(url)) continue;
                Item it = new Item();
                it.url = url;
                it.title = o.optString("title", url);
                it.addedAt = o.optLong("addedAt", 0);
                items.add(it);
                changed = true;
            }
            if (changed) {
                items.sort((a, b) -> Long.compare(b.addedAt, a.addedAt));
                while (items.size() > MAX_ITEMS) items.remove(items.size() - 1);
                save();
            }
        } catch (Exception ignored) {
        }
    }
}
