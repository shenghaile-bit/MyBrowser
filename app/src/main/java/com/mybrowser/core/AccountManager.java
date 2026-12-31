package com.mybrowser.core;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * 本机账户系统（2.0）：不强制注册，注册/登录后按账号隔离保存收藏、最近搜索与访问记录，
 * 并可通过 {@link CloudService} 向云端（当前为本机模拟云）同步。
 *
 * <p>数据布局：
 * <ul>
 *   <li>账户信息保存在 SharedPreferences("accounts")：用户列表（含盐与密码哈希）与当前登录用户名；</li>
 *   <li>每个账号的数据使用独立作用域 {@link #scope()}（如 "u_1a2b3c"），
 *       {@link BookmarkStore} / {@link HistoryStore} 按作用域切换命名空间；</li>
 *   <li>游客作用域为空字符串，使用原始默认存储。</li>
 * </ul>
 */
public final class AccountManager {

    private static final String PREFS = "accounts";
    private static final String KEY_USERS = "users";
    private static final String KEY_CURRENT = "current";

    private final Context ctx;
    private final Prefs prefs;
    private final CloudService cloud;
    private final List<User> users = new ArrayList<>();
    private String current = null;

    private static final class User {
        String username;
        String displayName;
        String salt;
        String hash;
        long createdAt;
        long lastSync;
    }

    public AccountManager(Context c) {
        this.ctx = c.getApplicationContext();
        this.prefs = new Prefs(ctx, PREFS);
        this.cloud = new CloudService.LocalCloudService(ctx);
        load();
    }

    private void load() {
        users.clear();
        try {
            JSONArray arr = new JSONArray(prefs.str(KEY_USERS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                User u = new User();
                u.username = o.optString("username", "");
                u.displayName = o.optString("displayName", u.username);
                u.salt = o.optString("salt", "");
                u.hash = o.optString("hash", "");
                u.createdAt = o.optLong("createdAt", 0);
                u.lastSync = o.optLong("lastSync", 0);
                if (!u.username.isEmpty()) users.add(u);
            }
        } catch (Exception ignored) {
        }
        String cur = prefs.str(KEY_CURRENT, "");
        current = find(cur) != null ? cur : null;
        if (current == null && !cur.isEmpty()) prefs.remove(KEY_CURRENT);
    }

    private void saveUsers() {
        try {
            JSONArray arr = new JSONArray();
            for (User u : users) {
                JSONObject o = new JSONObject();
                o.put("username", u.username);
                o.put("displayName", u.displayName);
                o.put("salt", u.salt);
                o.put("hash", u.hash);
                o.put("createdAt", u.createdAt);
                o.put("lastSync", u.lastSync);
                arr.put(o);
            }
            prefs.put(KEY_USERS, arr.toString());
        } catch (Exception ignored) {
        }
    }

    private User find(String username) {
        if (username == null) return null;
        for (User u : users) if (u.username.equals(username)) return u;
        return null;
    }

    // ------------------------------------------------------------------ 状态

    public boolean isLoggedIn() {
        return current != null;
    }

    public String currentUser() {
        return current;
    }

    public String displayName() {
        User u = find(current);
        return u == null ? "" : u.displayName;
    }

    public long lastSyncAt() {
        User u = find(current);
        return u == null ? 0 : u.lastSync;
    }

    /** 账号数据作用域：游客为空字符串，登录用户为 "u_" + 用户名哈希。 */
    public String scope() {
        if (current == null) return "";
        return scopeFor(current);
    }

    public static String scopeFor(String username) {
        if (username == null || username.isEmpty()) return "";
        return "u_" + Integer.toHexString(username.hashCode());
    }

    public boolean userExists(String username) {
        return find(username == null ? null : username.trim()) != null;
    }

    // ------------------------------------------------------------------ 注册 / 登录

    /** 校验注册输入；返回 null 表示有效，否则为提示文案。 */
    public static String validateRegister(String username, String password) {
        String u = username == null ? "" : username.trim();
        if (u.length() < 2 || u.length() > 24) return "用户名需为 2 ~ 24 个字符";
        if (u.matches(".*\\s+.*")) return "用户名不能包含空格";
        if (password == null || password.length() < 4) return "密码至少 4 位";
        if (password.length() > 64) return "密码过长";
        return null;
    }

    public boolean register(String username, String password, String nickname) {
        if (validateRegister(username, password) != null) return false;
        String name = username.trim();
        if (find(name) != null) return false;
        User u = new User();
        u.username = name;
        u.displayName = nickname == null || nickname.trim().isEmpty() ? name : nickname.trim();
        if (u.displayName.length() > 24) u.displayName = u.displayName.substring(0, 24);
        u.salt = randomSalt();
        u.hash = hashPassword(name, password, u.salt);
        u.createdAt = System.currentTimeMillis();
        u.lastSync = 0;
        users.add(u);
        saveUsers();
        current = name;
        prefs.put(KEY_CURRENT, current);
        return true;
    }

    public boolean login(String username, String password) {
        String name = username == null ? "" : username.trim();
        User u = find(name);
        if (u == null || password == null) return false;
        String h = hashPassword(name, password, u.salt);
        if (!constantTimeEquals(h, u.hash)) return false;
        current = name;
        prefs.put(KEY_CURRENT, current);
        return true;
    }

    public void logout() {
        current = null;
        prefs.remove(KEY_CURRENT);
    }

    // ------------------------------------------------------------------ 同步

    /**
     * 立即同步：把当前账号作用域的收藏与历史打包推送到 {@link CloudService}，并记录同步时间。
     * 只在已登录时有效。
     */
    public boolean syncNow(BookmarkStore bookmarks, HistoryStore history) {
        if (current == null || bookmarks == null || history == null) return false;
        try {
            JSONObject payload = new JSONObject();
            payload.put("username", current);
            payload.put("updatedAt", System.currentTimeMillis());
            payload.put("bookmarks", new JSONObject(bookmarks.exportJson()));
            payload.put("history", new JSONObject(history.exportJson()));
            if (!cloud.push(scope(), payload.toString())) return false;
            User u = find(current);
            if (u != null) {
                u.lastSync = System.currentTimeMillis();
                saveUsers();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 拉取云端最近一次快照并合并到给定的账号存储中（返回是否恢复到了数据）。 */
    public boolean pullCloud(BookmarkStore bookmarks, HistoryStore history) {
        if (current == null || bookmarks == null || history == null) return false;
        String raw = cloud.pull(scope());
        if (raw == null || raw.isEmpty()) return false;
        try {
            JSONObject payload = new JSONObject(raw);
            JSONObject b = payload.optJSONObject("bookmarks");
            JSONObject h = payload.optJSONObject("history");
            if (b != null) bookmarks.mergeJson(b.toString());
            if (h != null) history.mergeJson(h.toString());
            return b != null || h != null;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 工具

    private static String randomSalt() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return hex(b);
    }

    private static String hashPassword(String username, String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((salt + ":" + username + ":" + password).getBytes(StandardCharsets.UTF_8));
            return hex(md.digest());
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }
}
