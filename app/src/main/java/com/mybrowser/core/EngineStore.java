package com.mybrowser.core;

import java.util.ArrayList;
import java.util.List;

/** 搜索引擎的持久化与当前选择。 */
public final class EngineStore {

    public static final String ID_CUSTOM = "custom";

    private final Prefs prefs;

    public EngineStore(Prefs prefs) {
        this.prefs = prefs;
    }

    public SearchEngine custom() {
        String name = prefs.str("custom_name", "");
        String url = prefs.str("custom_url", "");
        if (name.isEmpty() || !url.contains("%s")) return null;
        return new SearchEngine(ID_CUSTOM, name, url, "自");
    }

    public List<SearchEngine> all() {
        List<SearchEngine> list = new ArrayList<>();
        for (SearchEngine e : SearchEngine.BUILTINS) list.add(e);
        SearchEngine c = custom();
        if (c != null) list.add(c);
        return list;
    }

    public SearchEngine current() {
        String id = prefs.str("engine_id", SearchEngine.GOOGLE.id);
        if (ID_CUSTOM.equals(id)) {
            SearchEngine c = custom();
            if (c != null) return c;
            return SearchEngine.GOOGLE;
        }
        for (SearchEngine e : SearchEngine.BUILTINS) {
            if (e.id.equals(id)) return e;
        }
        return SearchEngine.GOOGLE;
    }

    public void select(SearchEngine e) {
        prefs.put("engine_id", e.id);
    }

    /** 保存自定义引擎并设为当前。URL 模板必须包含 %s，返回 false 表示无效。 */
    public boolean saveCustom(String name, String url) {
        String n = name == null ? "" : name.trim();
        String u = url == null ? "" : url.trim();
        if (n.isEmpty() || u.isEmpty()) return false;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        if (!u.contains("%s")) {
            // 补上查询参数
            u = u + (u.contains("?") ? "&" : "?") + "q=%s";
        }
        prefs.put("custom_name", n);
        prefs.put("custom_url", u);
        prefs.put("engine_id", ID_CUSTOM);
        return true;
    }

    public boolean hasCustom() {
        return custom() != null;
    }
}
