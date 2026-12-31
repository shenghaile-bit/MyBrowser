package com.mybrowser.core;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * 自建的最小文件内容提供器（替代 androidx FileProvider）：
 * 把应用下载目录里的文件以 content://com.mybrowser.files/downloads/&lt;文件名&gt; 暴露给安装器 / 其它应用，
 * 避免 Android 7+ 直接使用 file:// 触发 FileUriExposedException 导致下载完成后无法跳转。
 */
public final class DownloadProvider extends ContentProvider {

    public static final String AUTHORITY = "com.mybrowser.files";
    public static final String MIME_APK = "application/vnd.android.package-archive";

    public static Uri uriFor(String fileName) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath("downloads").appendPath(fileName).build();
    }

    public static File downloadsDir(Context c) {
        return c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
    }

    private File fileFor(Uri uri) {
        if (uri == null) return null;
        if (!AUTHORITY.equals(uri.getAuthority())) return null;
        java.util.List<String> seg = uri.getPathSegments();
        if (seg == null || seg.size() < 2 || !"downloads".equals(seg.get(0))) return null;
        String name = seg.get(1);
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")
                || name.equals("..") || name.equals(".")) return null;
        File dir = downloadsDir(getContext());
        if (dir == null) return null;
        return new File(dir, name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = fileFor(uri);
        if (f == null || !f.exists()) return null;
        if (projection == null) {
            projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        }
        MatrixCursor cursor = new MatrixCursor(projection, 1);
        Object[] row = new Object[projection.length];
        for (int i = 0; i < projection.length; i++) {
            String col = projection[i];
            if (OpenableColumns.DISPLAY_NAME.equals(col)) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(col)) row[i] = f.length();
            else row[i] = null;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        File f = fileFor(uri);
        if (f == null) return null;
        String name = f.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".apk")) return MIME_APK;
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = fileFor(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("file not found: " + uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
