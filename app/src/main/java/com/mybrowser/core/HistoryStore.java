package com.mybrowser.core;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 访问记录与搜索记录：按账号作用域分别存放在 SharedPreferences 中（游客用默认命名空间）。
 * 记录按时间倒序、按内容去重；访问记录最多 300 条、搜索记录最多 200 条。
 */
public final class HistoryStore {

    public static final class Visit {
        public String title;
        public String url;
        public long time;
    }

    public static final class Search {
        public String query;
        public long time;
    }

    private static final int MAX_VISITS = 300;
    private static final int MAX_SEARCHES = 200;

    private final Context ctx;
    private String scope = "";
    private Prefs prefs;
    private final List<Visit> visits = new ArrayList<>();
    private final List<Search> searches = new ArrayList<>();

    public HistoryStore(Context c) {
        this(c, "");
    }

    public HistoryStore(Context c, String scope) {
        this.ctx = c.getApplicationContext();
        switchScope(scope);
    }

    /** 切换账号作用域并重新载入记录（游客传空字符串）。 */
    public void switchScope(String scope) {
        this.scope = scope == null ? "" : scope;
        prefs = new Prefs(ctx, scope.isEmpty() ? "history" : "history_" + scope);
        load();
    }

    public String scope() {
        return scope;
    }

    private void load() {
        visits.clear();
        searches.clear();
        try {
            JSONArray va = new JSONArray(prefs.str("visits", "[]"));
            for (int i = 0; i < va.length(); i++) {
                JSONObject o = va.optJSONObject(i);
                if (o == null) continue;
                Visit v = new Visit();
                v.title = o.optString("title", "");
                v.url = o.optString("url", "");
                v.time = o.optLong("time", 0);
                if (!v.url.isEmpty()) visits.add(v);
            }
        } catch (Exception ignored) {
        }
        try {
            JSONArray sa = new JSONArray(prefs.str("searches", "[]"));
            for (int i = 0; i < sa.length(); i++) {
                JSONObject o = sa.optJSONObject(i);
                if (o == null) continue;
                Search s = new Search();
                s.query = o.optString("query", "");
                s.time = o.optLong("time", 0);
                if (!s.query.isEmpty()) searches.add(s);
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            prefs.put("visits", visitsJson().toString());
            prefs.put("searches", searchesJson().toString());
        } catch (Exception ignored) {
        }
    }

    private JSONArray visitsJson() {
        JSONArray arr = new JSONArray();
        for (Visit v : visits) {
            try {
                JSONObject o = new JSONObject();
                o.put("title", v.title == null ? "" : v.title);
                o.put("url", v.url);
                o.put("time", v.time);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr;
    }

    private JSONArray searchesJson() {
        JSONArray arr = new JSONArray();
        for (Search s : searches) {
            try {
                JSONObject o = new JSONObject();
                o.put("query", s.query);
                o.put("time", s.time);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr;
    }

    /** 记录一次网页访问：同一网址去重并移到最前。忽略 about:blank 与非 http(s)。 */
    public void recordVisit(String title, String url) {
        if (url == null) return;
        String u = url.trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) return;
        String t = title == null ? "" : title.trim();
        if (t.isEmpty()) t = hostOf(u);
        visits.removeIf(v -> u.equals(v.url));
        Visit v = new Visit();
        v.title = t;
        v.url = u;
        v.time = System.currentTimeMillis();
        visits.add(0, v);
        while (visits.size() > MAX_VISITS) visits.remove(visits.size() - 1);
        save();
    }

    /** 记录一次搜索词：去重并移到最前。 */
    public void recordSearch(String query) {
        if (query == null) return;
        String q = query.trim();
        if (q.isEmpty()) return;
        searches.removeIf(s -> q.equalsIgnoreCase(s.query));
        Search s = new Search();
        s.query = q;
        s.time = System.currentTimeMillis();
        searches.add(0, s);
        while (searches.size() > MAX_SEARCHES) searches.remove(searches.size() - 1);
        save();
    }

    public List<Visit> visits() {
        return new ArrayList<>(visits);
    }

    public List<Search> searches() {
        return new ArrayList<>(searches);
    }

    public int visitCount() {
        return visits.size();
    }

    public int searchCount() {
        return searches.size();
    }

    /** 最近的搜索词（最多 limit 条）。 */
    public List<String> recentSearches(int limit) {
        List<String> out = new ArrayList<>();
        for (Search s : searches) {
            if (out.size() >= limit) break;
            out.add(s.query);
        }
        return out;
    }

    public void removeVisit(String url) {
        if (visits.removeIf(v -> v.url.equals(url))) save();
    }

    public void removeSearch(String query) {
        if (searches.removeIf(s -> s.query.equals(query))) save();
    }

    public void clearVisits() {
        visits.clear();
        save();
    }

    public void clearSearches() {
        searches.clear();
        save();
    }

    public void clearAll() {
        visits.clear();
        searches.clear();
        save();
    }

    /** 导出为 JSON（用于账号同步 / 合并）。 */
    public String exportJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("visits", visitsJson());
            o.put("searches", searchesJson());
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** 把另一份 JSON（例如游客记录或云端快照）合并进来：已有内容去重，按时间倒序截断。 */
    public void mergeJson(String json) {
        if (json == null || json.trim().isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            JSONArray va = o.optJSONArray("visits");
            if (va != null) {
                for (int i = 0; i < va.length(); i++) {
                    JSONObject v = va.optJSONObject(i);
                    if (v == null) continue;
                    String url = v.optString("url", "");
                    if (url.isEmpty()) continue;
                    if (containsVisit(url)) continue;
                    Visit n = new Visit();
                    n.url = url;
                    n.title = v.optString("title", hostOf(url));
                    n.time = v.optLong("time", 0);
                    visits.add(n);
                }
                visits.sort((a, b) -> Long.compare(b.time, a.time));
                while (visits.size() > MAX_VISITS) visits.remove(visits.size() - 1);
            }
            JSONArray sa = o.optJSONArray("searches");
            if (sa != null) {
                for (int i = 0; i < sa.length(); i++) {
                    JSONObject s = sa.optJSONObject(i);
                    if (s == null) continue;
                    String q = s.optString("query", "");
                    if (q.isEmpty() || containsSearch(q)) continue;
                    Search n = new Search();
                    n.query = q;
                    n.time = s.optLong("time", 0);
                    searches.add(n);
                }
                searches.sort((a, b) -> Long.compare(b.time, a.time));
                while (searches.size() > MAX_SEARCHES) searches.remove(searches.size() - 1);
            }
            save();
        } catch (Exception ignored) {
        }
    }

    private boolean containsVisit(String url) {
        for (Visit v : visits) if (v.url.equals(url)) return true;
        return false;
    }

    private boolean containsSearch(String q) {
        for (Search s : searches) if (s.query.equalsIgnoreCase(q)) return true;
        return false;
    }

    public static String hostOf(String url) {
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            if (u.getHost() != null && !u.getHost().isEmpty()) return u.getHost();
        } catch (Exception ignored) {
        }
        return url == null ? "" : url;
    }
}
