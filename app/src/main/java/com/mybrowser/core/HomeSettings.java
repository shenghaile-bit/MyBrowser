package com.mybrowser.core;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 自定义首页设置：模块显示开关、首页标题、自定义主页网址与自定义快捷网站。
 * 所有修改立即持久化到 SharedPreferences("home_settings")。
 */
public final class HomeSettings {

    public static final class Site {
        public String title;
        public String url;

        public Site(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    private static final String PREFS = "home_settings";
    private static final int MAX_SITES = 12;

    private final Prefs prefs;
    private boolean showSearch = true;
    private boolean showSites = true;
    private boolean showRecent = true;
    private String title = "";
    private String homeUrl = "";
    private final List<Site> sites = new ArrayList<>();

    public HomeSettings(Context c) {
        prefs = new Prefs(c, PREFS);
        load();
    }

    public void load() {
        showSearch = prefs.bool("show_search", true);
        showSites = prefs.bool("show_sites", true);
        showRecent = prefs.bool("show_recent", true);
        title = prefs.str("title", "");
        homeUrl = prefs.str("home_url", "");
        sites.clear();
        try {
            JSONArray arr = new JSONArray(prefs.str("sites", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String u = o.optString("url", "");
                if (u.isEmpty()) continue;
                sites.add(new Site(o.optString("title", u), u));
            }
        } catch (Exception ignored) {
        }
    }

    private void saveSites() {
        try {
            JSONArray arr = new JSONArray();
            for (Site s : sites) {
                JSONObject o = new JSONObject();
                o.put("title", s.title);
                o.put("url", s.url);
                arr.put(o);
            }
            prefs.put("sites", arr.toString());
        } catch (Exception ignored) {
        }
    }

    public boolean showSearch() {
        return showSearch;
    }

    public void setShowSearch(boolean on) {
        showSearch = on;
        prefs.put("show_search", on);
    }

    public boolean showSites() {
        return showSites;
    }

    public void setShowSites(boolean on) {
        showSites = on;
        prefs.put("show_sites", on);
    }

    public boolean showRecent() {
        return showRecent;
    }

    public void setShowRecent(boolean on) {
        showRecent = on;
        prefs.put("show_recent", on);
    }

    public String title() {
        return title == null ? "" : title;
    }

    public void setTitle(String t) {
        title = t == null ? "" : t.trim();
        prefs.put("title", title);
    }

    /** 自定义主页网址；空字符串表示使用内置首页。 */
    public String homeUrl() {
        return homeUrl == null ? "" : homeUrl;
    }

    public void setHomeUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (!u.isEmpty() && !u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        homeUrl = u;
        prefs.put("home_url", homeUrl);
    }

    public List<Site> sites() {
        return new ArrayList<>(sites);
    }

    /** 添加自定义快捷网站；返回 false 表示网址为空或已存在。 */
    public boolean addSite(String name, String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) return false;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        for (Site s : sites) if (s.url.equals(u)) return false;
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            try {
                android.net.Uri uri = android.net.Uri.parse(u);
                n = uri.getHost() != null ? uri.getHost() : u;
            } catch (Exception e) {
                n = u;
            }
        }
        sites.add(new Site(n, u));
        while (sites.size() > MAX_SITES) sites.remove(sites.size() - 1);
        saveSites();
        return true;
    }

    public boolean removeSite(String url) {
        boolean removed = sites.removeIf(s -> s.url.equals(url));
        if (removed) saveSites();
        return removed;
    }

    public boolean hasCustomHome() {
        return !homeUrl().isEmpty();
    }
}
