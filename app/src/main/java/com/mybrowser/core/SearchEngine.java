package com.mybrowser.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 搜索引擎模型与输入解析（纯 Java）。
 * 模板里的 %s 会被 URL 编码后的关键词替换。
 */
public final class SearchEngine {

    public final String id;
    public final String name;
    public final String template;
    /** 搜索框左侧小圆点里显示的字符 */
    public final String badge;

    public SearchEngine(String id, String name, String template, String badge) {
        this.id = id;
        this.name = name;
        this.template = template;
        this.badge = badge;
    }

    public String searchUrl(String q) {
        String encoded;
        try {
            encoded = URLEncoder.encode(q, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            encoded = q;
        }
        return template.contains("%s") ? template.replace("%s", encoded) : template + encoded;
    }

    public static final SearchEngine GOOGLE =
            new SearchEngine("google", "Google", "https://www.google.com/search?q=%s", "G");
    public static final SearchEngine BING =
            new SearchEngine("bing", "必应", "https://www.bing.com/search?q=%s", "B");
    public static final SearchEngine BAIDU =
            new SearchEngine("baidu", "百度", "https://www.baidu.com/s?wd=%s", "百");
    public static final SearchEngine DUCKDUCKGO =
            new SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s", "D");
    public static final SearchEngine STARTPAGE =
            new SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s", "S");
    public static final SearchEngine YAHOO =
            new SearchEngine("yahoo", "Yahoo", "https://search.yahoo.com/search?p=%s", "Y");

    public static final SearchEngine[] BUILTINS = {
            GOOGLE, BING, BAIDU, DUCKDUCKGO, STARTPAGE, YAHOO
    };

    private static final Pattern SCHEME = Pattern.compile("^[a-z][a-z0-9+.\\-]*:.*");
    private static final Pattern HOST_PORT = Pattern.compile("^[a-z0-9.\\-]+:\\d+(/.*)?$");
    /** 域名 / IP（可带端口与路径），顶级域必须是字母，避免把 "3.14" 当网址 */
    private static final Pattern URL_LIKE = Pattern.compile(
            "^([\\p{L}\\p{N}][\\p{L}\\p{N}\\-]*\\.)+\\p{L}{2,}(:\\d+)?(/.*)?$"
                    + "|^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$");

    /**
     * 把输入解析为最终 URL：
     * - 完整 http(s) 链接原样返回
     * - 形如域名 / IP / localhost(:端口) 的补全协议
     * - 其余视为搜索词交给当前搜索引擎
     * - 危险协议（javascript:、file:、data:、intent: 等）返回 null 表示拦截
     */
    public static String resolve(String raw, SearchEngine engine) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        if (engine == null) engine = GOOGLE;

        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://")) return s;
        if (lower.equals("about:blank")) return "about:blank";

        boolean hasScheme = SCHEME.matcher(lower).matches();
        boolean hostPort = HOST_PORT.matcher(lower).matches();
        if (hasScheme && !hostPort) return null; // 非 http(s) 协议一律拦截

        if (s.indexOf(' ') >= 0 || s.indexOf('\t') >= 0 || s.indexOf('\n') >= 0) {
            return engine.searchUrl(s);
        }
        if (hostPort) {
            return (lower.startsWith("localhost") ? "http://" : "https://") + s;
        }
        if (URL_LIKE.matcher(s).matches()) {
            return (lower.startsWith("localhost") ? "http://" : "https://") + s;
        }
        if (lower.equals("localhost")) return "http://localhost";
        return engine.searchUrl(s);
    }

    /** 判断输入是否会触发导航（供输入框状态使用）。 */
    public static boolean canResolve(String raw) {
        return raw != null && !raw.trim().isEmpty();
    }

    /**
     * 输入是否会被当作“搜索词”处理（用于记录搜索历史）：
     * 完整链接、域名 / IP、localhost、about:blank 都不算搜索词。
     */
    public static boolean isSearchText(String raw) {
        if (raw == null) return false;
        String s = raw.trim();
        if (s.isEmpty()) return false;
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("https://") || lower.startsWith("http://") || lower.equals("about:blank")) return false;
        boolean hasScheme = SCHEME.matcher(lower).matches();
        boolean hostPort = HOST_PORT.matcher(lower).matches();
        if (hasScheme && !hostPort) return false;
        if (s.indexOf(' ') >= 0 || s.indexOf('\t') >= 0 || s.indexOf('\n') >= 0) return true;
        if (hostPort) return false;
        if (URL_LIKE.matcher(s).matches()) return false;
        return !lower.equals("localhost");
    }
}
