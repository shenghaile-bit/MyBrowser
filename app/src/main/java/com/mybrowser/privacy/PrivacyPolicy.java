package com.mybrowser.privacy;

import android.content.Context;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.webkit.WebViewDatabase;
import android.webkit.WebStorage;

import com.mybrowser.core.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 隐私策略：
 * - 所有网页权限（摄像头 / 麦克风 / 定位）都先询问用户，可随时“空白授权”（一律拒绝，并记住该站点）
 * - 屏蔽 WebRTC 防止真实 IP 泄露；通用 UA 隐藏设备型号；发送 DNT
 * - 默认禁止 Cookie；退出时清除全部浏览数据
 * 说明：本应用没有服务器 / 代理，无法隐藏公网 IP，这里只做浏览器能力内的最大程度加固。
 */
public final class PrivacyPolicy {

    public static final String TYPE_CAMERA = "camera";
    public static final String TYPE_MIC = "microphone";
    public static final String TYPE_MEDIA = "protected_media";
    public static final String TYPE_LOCATION = "location";

    public static final String DECISION_BLANK = "blank";   // 空白授权
    public static final String DECISION_ONCE = "once";     // 仅本次允许

    public boolean ephemeral = true;     // 退出时清除数据
    public boolean blockWebRtc = true;   // 屏蔽 WebRTC
    public boolean genericUa = true;     // 通用 UA
    public boolean dnt = true;           // Do Not Track
    public boolean allowCookie = false;  // 允许 Cookie（默认关闭，第三方 Cookie 永久禁止）
    public boolean javascript = true;

    public static final class Entry {
        public String origin;
        public String type;
        public String label;
        public String decision;
        public long time;
    }

    private final Prefs prefs;

    public PrivacyPolicy(Context c) {
        prefs = new Prefs(c, "privacy");
        load();
    }

    /** 重新从偏好加载（设置页修改隐私开关后，主界面回到前台时同步）。 */
    public void reload() {
        load();
    }

    private void load() {
        ephemeral = prefs.bool("ephemeral", ephemeral);
        blockWebRtc = prefs.bool("webrtc", blockWebRtc);
        genericUa = prefs.bool("generic_ua", genericUa);
        dnt = prefs.bool("dnt", dnt);
        allowCookie = prefs.bool("cookie", allowCookie);
        javascript = prefs.bool("js", javascript);
    }

    private void save() {
        prefs.put("ephemeral", ephemeral);
        prefs.put("webrtc", blockWebRtc);
        prefs.put("generic_ua", genericUa);
        prefs.put("dnt", dnt);
        prefs.put("cookie", allowCookie);
        prefs.put("js", javascript);
    }

    public void setEphemeral(boolean v) {
        ephemeral = v;
        save();
    }

    public void setBlockWebRtc(boolean v) {
        blockWebRtc = v;
        save();
    }

    public void setGenericUa(boolean v) {
        genericUa = v;
        save();
    }

    public void setDnt(boolean v) {
        dnt = v;
        save();
    }

    public void setAllowCookie(boolean v) {
        allowCookie = v;
        save();
    }

    public void setJavascript(boolean v) {
        javascript = v;
        save();
    }

    // ------------------------------------------------------------------ 授权记录

    public List<Entry> entries() {
        List<Entry> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.str("entries", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.origin = o.optString("origin", "");
                e.type = o.optString("type", "");
                e.label = o.optString("label", "");
                e.decision = o.optString("decision", DECISION_BLANK);
                e.time = o.optLong("time", 0);
                if (!e.origin.isEmpty()) list.add(e);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void saveEntries(List<Entry> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                JSONObject o = new JSONObject();
                o.put("origin", e.origin);
                o.put("type", e.type);
                o.put("label", e.label);
                o.put("decision", e.decision);
                o.put("time", e.time);
                arr.put(o);
            }
            prefs.put("entries", arr.toString());
        } catch (Exception ignored) {
        }
    }

    /** 该站点该权限是否已被“空白授权”（永久拒绝）。 */
    public boolean isBlank(String origin, String type) {
        for (Entry e : entries()) {
            if (e.origin.equals(origin) && e.type.equals(type) && DECISION_BLANK.equals(e.decision)) return true;
        }
        return false;
    }

    public void remember(String origin, String type, String label, String decision) {
        final String o = origin == null ? "" : origin;
        List<Entry> list = entries();
        list.removeIf(e -> e.origin.equals(o) && e.type.equals(type));
        Entry e = new Entry();
        e.origin = o;
        e.type = type;
        e.label = label;
        e.decision = decision;
        e.time = System.currentTimeMillis();
        list.add(0, e);
        while (list.size() > 100) list.remove(list.size() - 1);
        saveEntries(list);
    }

    public void clearEntries() {
        prefs.remove("entries");
    }

    /** 清除某站点（按 host 匹配 origin）的全部授权记录。 */
    public void forgetHost(String host) {
        if (host == null || host.isEmpty()) return;
        List<Entry> list = entries();
        boolean changed = list.removeIf(e -> e.origin.contains(host));
        if (changed) saveEntries(list);
    }

    public String hostOf(String origin) {
        if (origin == null) return "";
        String o = origin;
        int idx = o.indexOf("://");
        if (idx >= 0) o = o.substring(idx + 3);
        int slash = o.indexOf('/');
        if (slash >= 0) o = o.substring(0, slash);
        return o;
    }

    // ------------------------------------------------------------------ 数据清理

    /** 清除 WebView 的 Cookie、本地存储、表单、缓存与历史。 */
    public static void wipeWebData(Context ctx, WebView web) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Throwable ignored) {
        }
        try {
            WebStorage.getInstance().deleteAllData();
        } catch (Throwable ignored) {
        }
        try {
            WebViewDatabase db = WebViewDatabase.getInstance(ctx);
            db.clearHttpAuthUsernamePassword();
            db.clearFormData();
            db.clearUsernamePassword();
        } catch (Throwable ignored) {
        }
        if (web != null) {
            try {
                web.clearCache(true);
            } catch (Throwable ignored) {
            }
            try {
                web.clearHistory();
            } catch (Throwable ignored) {
            }
            try {
                web.clearFormData();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 把系统默认 UA 里的机型与 Android 版本替换为通用值，减少设备指纹。 */
    public static String genericUserAgent(String ua) {
        final String fallback = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
        if (ua == null || ua.isEmpty()) return fallback;
        String out = ua.replaceAll("\\(Linux; Android [^)]*\\)", "(Linux; Android 10; K)");
        if (!out.contains("Android 10; K")) out = fallback;
        return out;
    }

    public static String typeLabel(String type) {
        switch (type) {
            case TYPE_CAMERA:
                return "摄像头";
            case TYPE_MIC:
                return "麦克风";
            case TYPE_MEDIA:
                return "受保护媒体";
            case TYPE_LOCATION:
                return "地理位置";
            default:
                return type;
        }
    }

    /** 把 WebKit 权限资源名映射为内部类型。 */
    public static String typeOfWebResource(String res) {
        if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) return TYPE_CAMERA;
        if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) return TYPE_MIC;
        if (android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) return TYPE_MEDIA;
        return "media";
    }

    /** 把 WebKit 权限资源名映射为中文名，用于授权对话框。 */
    public static String labelOfWebResource(String res) {
        if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) return "摄像头";
        if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) return "麦克风";
        if (android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(res)) return "受保护媒体";
        if (android.webkit.PermissionRequest.RESOURCE_MIDI_SYSEX.equals(res)) return "MIDI 设备";
        return "未知权限";
    }

    public static String decisionLabel(String decision) {
        return DECISION_BLANK.equals(decision) ? "空白授权" : "仅本次允许";
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append("无痕模式：").append("已启用\n");
        sb.append("第三方 Cookie：已禁止\n");
        sb.append("Cookie：").append(allowCookie ? "允许（退出时清除）" : "已禁止").append("\n");
        sb.append("WebRTC：").append(blockWebRtc ? "已屏蔽（防 IP 泄露）" : "未屏蔽").append("\n");
        sb.append("地理位置：").append("每次询问，可空白授权").append("\n");
        sb.append("User-Agent：").append(genericUa ? "通用（隐藏设备型号）" : "默认").append("\n");
        sb.append("Do Not Track：").append(dnt ? "已发送" : "未发送").append("\n");
        sb.append("退出清除数据：").append(ephemeral ? "开启" : "关闭");
        return sb.toString();
    }

    public static String fmtTime(long t) {
        if (t <= 0) return "";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        return f.format(new java.util.Date(t));
    }
}
