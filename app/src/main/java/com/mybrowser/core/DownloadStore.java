package com.mybrowser.core;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 下载管理：用系统 DownloadManager 真正下载，另外保存一份自己的记录用于“下载管理”面板展示。
 * 文件保存到应用外部私有目录 Android/data/com.mybrowser/files/Download，不需要存储权限。
 */
public final class DownloadStore {

    public static final String ST_PENDING = "等待中";
    public static final String ST_RUNNING = "下载中";
    public static final String ST_PAUSED = "已暂停";
    public static final String ST_SUCCESS = "已完成";
    public static final String ST_FAILED = "下载失败";
    public static final String ST_CANCELED = "已取消";

    public static final class Item {
        public long id;
        public String url;
        public String name;
        public String mime;
        public String status = ST_RUNNING;
        public String localUri;
        public long total;
        public long done;
        public long time;

        public boolean isActive() {
            return ST_RUNNING.equals(status) || ST_PENDING.equals(status) || ST_PAUSED.equals(status);
        }
    }

    public interface Listener {
        void onDownloadsChanged();
    }

    private final Context ctx;
    private final DownloadManager dm;
    private final Prefs prefs;
    private final List<Item> items = new ArrayList<>();
    private Listener listener;

    public DownloadStore(Context c) {
        this.ctx = c.getApplicationContext();
        this.dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
        this.prefs = new Prefs(ctx, "downloads");
        load();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    private void notifyChanged() {
        if (listener != null) listener.onDownloadsChanged();
    }

    private void load() {
        items.clear();
        try {
            JSONArray arr = new JSONArray(prefs.str("items", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.id = o.optLong("id", -1);
                it.url = o.optString("url", "");
                it.name = o.optString("name", "");
                it.mime = o.optString("mime", "");
                it.status = o.optString("status", ST_FAILED);
                it.localUri = o.optString("localUri", "");
                it.total = o.optLong("total", 0);
                it.done = o.optLong("done", 0);
                it.time = o.optLong("time", 0);
                if (it.id > 0) items.add(it);
            }
        } catch (Exception ignored) {
        }
    }

    private void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("url", it.url);
                o.put("name", it.name);
                o.put("mime", it.mime);
                o.put("status", it.status);
                o.put("localUri", it.localUri == null ? "" : it.localUri);
                o.put("total", it.total);
                o.put("done", it.done);
                o.put("time", it.time);
                arr.put(o);
            }
            prefs.put("items", arr.toString());
        } catch (Exception ignored) {
        }
    }

    public List<Item> all() {
        return new ArrayList<>(items);
    }

    public int activeCount() {
        int n = 0;
        for (Item it : items) if (it.isActive()) n++;
        return n;
    }

    private static String safeName(String raw) {
        if (raw == null) return "";
        String n = raw.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.length() > 120) {
            String ext = "";
            int dot = n.lastIndexOf('.');
            if (dot > 0) ext = n.substring(dot);
            n = n.substring(0, Math.max(1, 120 - ext.length())) + ext;
        }
        return n;
    }

    /** 加入下载队列，返回新记录；失败返回 null。 */
    public Item enqueue(String url, String suggestedName, String mime, String userAgent, String cookie) {
        if (url == null || url.isEmpty() || dm == null) return null;
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) return null;
        String name = safeName(suggestedName);
        if (name.isEmpty()) name = "download_" + System.currentTimeMillis() + ".bin";

        try {
            DownloadManager.Request req = new DownloadManager.Request(uri);
            req.setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, name);
            req.setTitle(name);
            req.setDescription("MyBrowser 下载");
            if (mime != null && !mime.isEmpty() && !"application/octet-stream".equalsIgnoreCase(mime)) {
                req.setMimeType(mime);
            }
            if (userAgent != null && !userAgent.isEmpty()) req.addRequestHeader("User-Agent", userAgent);
            if (cookie != null && !cookie.isEmpty()) req.addRequestHeader("Cookie", cookie);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);

            long id = dm.enqueue(req);
            Item it = new Item();
            it.id = id;
            it.url = url;
            it.name = name;
            it.mime = mime == null ? "" : mime;
            it.status = ST_RUNNING;
            it.time = System.currentTimeMillis();
            items.add(0, it);
            save();
            notifyChanged();
            return it;
        } catch (Exception e) {
            return null;
        }
    }

    /** 向系统查询进度并更新状态，返回是否有变化。 */
    public boolean refresh() {
        if (items.isEmpty() || dm == null) return false;
        long[] ids = new long[items.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = items.get(i).id;
        boolean changed = false;
        Cursor cur = null;
        try {
            cur = dm.query(new DownloadManager.Query().setFilterById(ids));
            if (cur != null) {
                while (cur.moveToNext()) {
                    long id = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_ID));
                    int st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long done = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    String local = null;
                    int li = cur.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI);
                    if (li >= 0 && !cur.isNull(li)) local = cur.getString(li);
                    for (Item it : items) {
                        if (it.id != id) continue;
                        String next = it.status;
                        if (st == DownloadManager.STATUS_PENDING) next = ST_PENDING;
                        else if (st == DownloadManager.STATUS_RUNNING) next = ST_RUNNING;
                        else if (st == DownloadManager.STATUS_PAUSED) next = ST_PAUSED;
                        else if (st == DownloadManager.STATUS_SUCCESSFUL) next = ST_SUCCESS;
                        else if (st == DownloadManager.STATUS_FAILED) next = ST_FAILED;
                        if (!next.equals(it.status) || done != it.done || total != it.total
                                || (local != null && !local.equals(it.localUri))) {
                            it.status = next;
                            it.done = Math.max(0, done);
                            it.total = Math.max(0, total);
                            if (local != null) it.localUri = local;
                            changed = true;
                        }
                        if (ST_SUCCESS.equals(it.status) && it.total <= 0 && local != null) {
                            try {
                                File f = new File(Uri.parse(local).getPath());
                                if (f.exists()) {
                                    it.total = f.length();
                                    it.done = it.total;
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) try {
                cur.close();
            } catch (Exception ignored) {
            }
        }
        if (changed) {
            save();
            notifyChanged();
        }
        return changed;
    }

    public void cancel(Item it) {
        if (it == null) return;
        try {
            if (dm != null) dm.remove(it.id);
        } catch (Exception ignored) {
        }
        it.status = ST_CANCELED;
        save();
        notifyChanged();
    }

    public void remove(Item it) {
        if (it == null) return;
        if (it.isActive()) {
            try {
                if (dm != null) dm.remove(it.id);
            } catch (Exception ignored) {
            }
        }
        items.remove(it);
        save();
        notifyChanged();
    }

    public void clearFinished() {
        items.removeIf(it -> !it.isActive());
        save();
        notifyChanged();
    }

    /** 已完成项目的本地文件；优先按下载目录 + 文件名定位，其次解析 DownloadManager 返回的本地路径。 */
    public File localFile(Item it) {
        if (it == null) return null;
        try {
            File dir = DownloadProvider.downloadsDir(ctx);
            if (dir != null && it.name != null && !it.name.isEmpty()) {
                File f = new File(dir, it.name);
                if (f.exists()) return f;
            }
            if (it.localUri != null && !it.localUri.isEmpty()) {
                Uri u = Uri.parse(it.localUri);
                if ("file".equalsIgnoreCase(u.getScheme()) && u.getPath() != null) {
                    File f = new File(u.getPath());
                    if (f.exists()) return f;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public boolean isApk(Item it) {
        if (it == null) return false;
        String n = it.name == null ? "" : it.name.toLowerCase();
        return n.endsWith(".apk") || DownloadProvider.MIME_APK.equalsIgnoreCase(it.mime)
                || "application/vnd.android.package-archive".equalsIgnoreCase(it.mime);
    }

    public String mimeOf(Item it) {
        if (isApk(it)) return DownloadProvider.MIME_APK;
        if (it != null && it.mime != null && !it.mime.isEmpty()
                && !"application/octet-stream".equalsIgnoreCase(it.mime)) {
            return it.mime;
        }
        if (it != null && it.name != null) {
            int dot = it.name.lastIndexOf('.');
            if (dot >= 0) {
                String ext = it.name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
                String m = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                if (m != null) return m;
            }
        }
        return "*/*";
    }

    /**
     * 为已完成的项目构造“打开 / 安装”Intent：
     * 本地文件通过自建 {@link DownloadProvider} 授予临时读权限（content://），
     * 不再使用会在 Android 7+ 抛 FileUriExposedException 的 file:// URI。
     */
    public Intent openIntent(Item it) {
        if (it == null) return null;
        Uri uri = null;
        String mime = mimeOf(it);
        File file = localFile(it);
        if (file != null) {
            uri = DownloadProvider.uriFor(file.getName());
        } else {
            try {
                uri = dm == null ? null : dm.getUriForDownloadedFile(it.id);
            } catch (Exception ignored) {
            }
            if (uri == null && it.localUri != null && !it.localUri.isEmpty()) {
                try {
                    Uri lu = Uri.parse(it.localUri);
                    if ("content".equalsIgnoreCase(lu.getScheme())) uri = lu;
                } catch (Exception ignored) {
                }
            }
        }
        if (uri == null) return null;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, mime);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            i.setClipData(android.content.ClipData.newUri(ctx.getContentResolver(), it.name, uri));
        } catch (Exception ignored) {
        }
        return i;
    }

    /** 兼容旧调用。 */
    public Intent open(Item it) {
        return openIntent(it);
    }

    /** APK 的应用名称与版本（解析失败返回 null）。 */
    public String apkLabel(Item it) {
        try {
            File f = localFile(it);
            if (f == null) return null;
            android.content.pm.PackageInfo info = ctx.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), 0);
            if (info == null) return null;
            String label = info.applicationInfo == null ? null
                    : String.valueOf(ctx.getPackageManager().getApplicationLabel(info.applicationInfo));
            return label + "  " + info.versionName;
        } catch (Throwable t) {
            return null;
        }
    }

    public static String prettySize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(java.util.Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(java.util.Locale.US, "%.1f MB", mb);
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0);
    }
}
