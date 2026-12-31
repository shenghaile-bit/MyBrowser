package com.mybrowser.core;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 视频地址识别与网页视频扫描结果解析。
 *
 * <p>浏览器自有播放器（{@code VideoPlayerActivity}）直接读取网页中 {@code <video>} 的地址播放：
 * 普通 http(s) 视频流（mp4 / webm / m3u8 等）可以交给系统 MediaPlayer 播放；
 * 以 {@code blob:} 开头的网页内嵌流（MSE）无法脱离网页独立播放，会明确提示不支持。
 */
public final class VideoUrls {

    /** 网页中扫描到的一个视频。 */
    public static final class Video {
        public String src = "";
        public String title = "";
        public String poster = "";
        public long durationMs;
        public long currentMs;
        public boolean paused = true;
        public int width;
        public int height;
        /** 提示的 MIME（嗅探或网页给出的内容类型，可空）。 */
        public String mime = "";
        /** 是否来自网络请求嗅探（而不是 DOM 里的 currentSrc）。 */
        public boolean sniffed;

        public boolean playable() {
            return isPlayable(src);
        }
    }

    /** 播放源类型：普通渐进式文件 / HLS / DASH。 */
    public static final int KIND_PROGRESSIVE = 0;
    public static final int KIND_HLS = 1;
    public static final int KIND_DASH = 2;

    private static final String[] EXTENSIONS = {
            ".mp4", ".m4v", ".webm", ".mkv", ".mov", ".3gp", ".ogv", ".flv", ".ts", ".m3u8", ".m3u", ".mpd"
    };

    /** 网页请求嗅探时值得记录的真实媒体地址（不含 HLS 的 .ts 分片）。 */
    private static final String[] SNIFF_EXTENSIONS = {
            ".m3u8", ".m3u", ".mpd", ".mp4", ".m4v", ".webm", ".mkv", ".mov", ".flv"
    };

    private VideoUrls() {
    }

    /** URL 路径是否是明确的视频文件（用于拦截直接点开的视频链接，交给播放器而不是 WebView）。 */
    public static boolean looksLikeVideo(String url) {
        String path = pathOf(url);
        if (path == null) return false;
        String lower = path.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    /** 地址能否交给系统播放器独立播放。 */
    public static boolean isPlayable(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String u = url.trim();
        String scheme = schemeOf(u);
        if (scheme == null) return false;
        if (scheme.equals("http") || scheme.equals("https") || scheme.equals("file")) return true;
        return false;
    }

    /** 该地址是否值得记入网页嗅探结果（按扩展名，跳过 .ts / .m4s 分片）。 */
    public static boolean sniffable(String url) {
        String path = pathOf(url);
        if (path == null || path.isEmpty()) return false;
        String lower = path.toLowerCase(Locale.ROOT);
        String scheme = schemeOf(url);
        if (!"http".equals(scheme) && !"https".equals(scheme)) return false;
        for (String ext : SNIFF_EXTENSIONS) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    /** 按地址 / MIME 推断播放源类型；不明确时按普通渐进式文件处理。 */
    public static int sourceKindFor(String url, String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT).trim();
        if (m.contains("mpegurl") || m.contains("m3u8")) return KIND_HLS;
        if (m.contains("dash+xml") || m.endsWith("/mpd")) return KIND_DASH;
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        String path = pathOf(u);
        String p = path == null ? u : path;
        if (p.endsWith(".m3u8") || p.endsWith(".m3u")) return KIND_HLS;
        if (p.endsWith(".mpd")) return KIND_DASH;
        // 很多流地址把 m3u8 藏在查询参数里（如 ?url=xxx.m3u8 或 format=m3u8）
        if (u.contains(".m3u8") || u.contains("format=m3u8")) return KIND_HLS;
        if (u.contains(".mpd")) return KIND_DASH;
        return KIND_PROGRESSIVE;
    }

    /** 源类型的可读名称（错误提示里用）。 */
    public static String kindName(int kind) {
        if (kind == KIND_HLS) return "HLS";
        if (kind == KIND_DASH) return "DASH";
        return "MP4";
    }

    /**
     * 合并 DOM 扫描结果与网络嗅探到的真实媒体地址。
     *
     * <p>页面视频是 {@code blob:} 时 DOM 扫描拿不到真实地址，但网页播放器实际会请求 m3u8 / mpd / mp4，
     * 嗅探到的这些地址可以补进列表直接交给播放器；已出现的地址不会重复。
     */
    public static List<Video> merge(List<Video> scanned, List<String> sniffed, String pageTitle) {
        List<Video> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        if (scanned != null) {
            for (Video v : scanned) {
                if (v == null || v.src == null || v.src.isEmpty()) continue;
                if (seen.add(v.src)) out.add(v);
            }
        }
        if (sniffed != null) {
            for (String s : sniffed) {
                if (s == null) continue;
                String u = s.trim();
                if (u.isEmpty() || !isPlayable(u)) continue;
                if (!seen.add(u)) continue;
                Video v = new Video();
                v.src = u;
                v.title = pageTitle == null ? "" : pageTitle;
                v.mime = mimeOf(u);
                v.sniffed = true;
                out.add(v);
            }
        }
        return out;
    }

    /** 是否为网页内嵌流媒体（blob: / data: / MSE），这类地址只能留在网页内播放。 */
    public static boolean isEmbeddedStream(String url) {
        if (url == null) return false;
        String s = url.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("blob:") || s.startsWith("data:") || s.startsWith("mediasource:");
    }

    public static String schemeOf(String url) {
        if (url == null) return null;
        int i = url.indexOf(':');
        if (i <= 0) return null;
        return url.substring(0, i).toLowerCase(Locale.ROOT);
    }

    /** 去掉查询参数与锚点后的路径。 */
    private static String pathOf(String url) {
        if (url == null) return null;
        String u = url.trim();
        int cut = u.length();
        int q = u.indexOf('?');
        int h = u.indexOf('#');
        if (q >= 0) cut = Math.min(cut, q);
        if (h >= 0) cut = Math.min(cut, h);
        return u.substring(0, cut);
    }

    /** 从地址中提取一个适合展示 / 保存的文件名。 */
    public static String fileName(String url) {
        String path = pathOf(url);
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        try {
            name = Uri.decode(name);
        } catch (Throwable ignored) {
        }
        name = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_").trim();
        if (name.length() > 90) name = name.substring(0, 90);
        return name;
    }

    /** 下载文件名：优先取地址里的文件名；缺少扩展名时按 MIME 补上。 */
    public static String downloadName(String url, String title, String mime) {
        String name = fileName(url);
        if (name.isEmpty()) {
            String base = title == null ? "" : title.trim().replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_");
            if (base.length() > 60) base = base.substring(0, 60);
            name = base.isEmpty() ? "video_" + System.currentTimeMillis() : base;
        }
        int dot = name.lastIndexOf('.');
        boolean hasExt = dot > 0 && dot < name.length() - 1 && name.length() - dot <= 6;
        if (!hasExt) {
            String ext = ".mp4";
            if (mime != null) {
                String m = mime.toLowerCase(Locale.ROOT);
                if (m.contains("webm")) ext = ".webm";
                else if (m.contains("mpegurl") || m.contains("m3u8")) ext = ".m3u8";
                else if (m.contains("matroska")) ext = ".mkv";
                else if (m.contains("quicktime")) ext = ".mov";
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".m3u8") || lower.endsWith(".mp4") || lower.endsWith(".webm")) {
                // 已经有可识别的视频扩展名
            } else {
                name = name + ext;
            }
        }
        return name;
    }

    public static String mimeOf(String url) {
        String path = pathOf(url);
        String lower = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".mov")) return "video/quicktime";
        if (lower.endsWith(".3gp")) return "video/3gpp";
        if (lower.endsWith(".ts")) return "video/mp2t";
        if (lower.endsWith(".m3u8") || lower.endsWith(".m3u")) return "application/vnd.apple.mpegurl";
        if (lower.endsWith(".mpd")) return "application/dash+xml";
        if (lower.endsWith(".flv")) return "video/x-flv";
        if (lower.endsWith(".m4v")) return "video/mp4";
        return "video/mp4";
    }

    /** 适合在播放器标题栏展示的标题。 */
    public static String displayTitle(String title, String url, String pageTitle) {
        if (title != null && !title.trim().isEmpty()) return title.trim();
        if (pageTitle != null && !pageTitle.trim().isEmpty()) return pageTitle.trim();
        String name = fileName(url);
        if (!name.isEmpty()) return name;
        String host = hostOf(url);
        return host.isEmpty() ? "视频播放" : host;
    }

    public static String hostOf(String url) {
        try {
            Uri u = Uri.parse(url);
            return u.getHost() == null ? "" : u.getHost();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 解析 evaluateJavascript 返回的扫描结果（可能是被再次编码的 JSON 字符串）。 */
    public static List<Video> parseScan(String raw) {
        List<Video> out = new ArrayList<>();
        JSONArray arr = arrayFrom(raw);
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Video v = new Video();
            v.src = o.optString("src", "");
            v.title = o.optString("title", "");
            v.poster = o.optString("poster", "");
            v.durationMs = o.optLong("duration", 0);
            v.currentMs = o.optLong("current", 0);
            v.paused = o.optBoolean("paused", true);
            v.width = o.optInt("width", 0);
            v.height = o.optInt("height", 0);
            if (!v.src.isEmpty()) out.add(v);
        }
        return out;
    }

    /** 解析全屏拦截时返回的单个视频信息；无法解析返回 null。 */
    public static Video parseSingle(String raw) {
        JSONObject o = objectFrom(raw);
        if (o == null) return null;
        Video v = new Video();
        v.src = o.optString("src", "");
        v.title = o.optString("title", "");
        v.currentMs = o.optLong("current", 0);
        v.durationMs = o.optLong("duration", 0);
        if (v.src.isEmpty()) return null;
        return v;
    }

    private static JSONArray arrayFrom(String raw) {
        if (raw == null) return null;
        try {
            Object v = new JSONTokener(raw).nextValue();
            if (v instanceof String) v = new JSONTokener((String) v).nextValue();
            if (v instanceof JSONArray) return (JSONArray) v;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static JSONObject objectFrom(String raw) {
        if (raw == null) return null;
        try {
            Object v = new JSONTokener(raw).nextValue();
            if (v instanceof String) v = new JSONTokener((String) v).nextValue();
            if (v instanceof JSONObject) return (JSONObject) v;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 在网页里扫描所有 {@code <video>}：地址、标题、时长、当前进度、尺寸。 */
    public static final String JS_SCAN = "(function(){try{"
            + "var out=[];var vs=document.getElementsByTagName('video');"
            + "for(var i=0;i<vs.length;i++){var v=vs[i];var s=v.currentSrc||v.src||'';"
            + "if(!s){var ss=v.getElementsByTagName('source');for(var j=0;j<ss.length;j++){if(ss[j].src){s=ss[j].src;break;}}}"
            + "if(!s)continue;"
            + "out.push({src:String(s),title:String(document.title||''),poster:String(v.poster||''),"
            + "duration:isFinite(v.duration)?Math.floor(v.duration*1000):0,"
            + "current:Math.floor((v.currentTime||0)*1000),paused:!!v.paused,"
            + "width:v.videoWidth||0,height:v.videoHeight||0});}"
            + "return JSON.stringify(out);}catch(e){return '[]';}})()";

    /** 全屏拦截：找到正在播放（或第一个）视频，暂停网页播放并返回地址与进度。 */
    public static final String JS_ACTIVE = "(function(){try{"
            + "var vs=document.getElementsByTagName('video');var v=null;"
            + "for(var i=0;i<vs.length;i++){if(!vs[i].paused){v=vs[i];break;}}"
            + "if(!v&&vs.length){v=vs[0];}"
            + "if(!v)return '';var s=v.currentSrc||v.src||'';"
            + "if(!s){var ss=v.getElementsByTagName('source');for(var j=0;j<ss.length;j++){if(ss[j].src){s=ss[j].src;break;}}}"
            + "if(!s)return '';try{v.pause();}catch(e){}"
            + "return JSON.stringify({src:String(s),title:String(document.title||''),"
            + "current:Math.floor((v.currentTime||0)*1000),"
            + "duration:isFinite(v.duration)?Math.floor(v.duration*1000):0});"
            + "}catch(e){return '';}})()";
}
