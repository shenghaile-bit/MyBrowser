package com.mybrowser.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** 图片工具：解码缩放、EXIF 方向校正、柔焦与莫奈种子色提取。 */
public final class ImageUtils {

    private ImageUtils() {
    }

    /** 把图片缩放到最长边不超过 maxDim，返回等比缩放后的位图（可能直接返回原图）。 */
    public static Bitmap limit(Bitmap src, int maxDim) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        int m = Math.max(w, h);
        if (m <= maxDim) return src;
        float scale = maxDim / (float) m;
        int nw = Math.max(1, Math.round(w * scale));
        int nh = Math.max(1, Math.round(h * scale));
        Bitmap out = Bitmap.createScaledBitmap(src, nw, nh, true);
        if (out != src) src.recycle();
        return out;
    }

    /** 从 Uri 解码并缩放，最长边不超过 maxDim。失败返回 null。 */
    public static Bitmap decodeUri(Context c, Uri uri, int maxDim) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxSide / (sample * 2) >= maxDim) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return null;
            bmp = applyExifOrientation(c, uri, bmp);
            return limit(bmp, maxDim);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 读取相册图片的 EXIF 旋转标记并校正方向（BitmapFactory 本身不会应用 EXIF 旋转）。 */
    private static Bitmap applyExifOrientation(Context c, Uri uri, Bitmap bmp) {
        if (bmp == null) return null;
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                ExifInterface exif = new ExifInterface(in);
                orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        }
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.postRotate(90);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.postRotate(180);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.postRotate(270);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.postScale(1f, -1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.postRotate(90);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.postRotate(270);
                m.postScale(-1f, 1f);
                break;
            default:
                return bmp;
        }
        try {
            Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (out != bmp) bmp.recycle();
            return out;
        } catch (Throwable t) {
            return bmp;
        }
    }

    /** 从文件解码；文件不存在或损坏返回 null。 */
    public static Bitmap decodeFile(File f, int maxDim) {
        if (f == null || !f.exists()) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (b == null) return null;
        return limit(b, maxDim);
    }

    /**
     * 柔焦：多级降采样再放大，得到接近高斯模糊的柔和背景。
     * 注意：照片底页已改为按原图直接显示，不再调用本方法（仅保留作工具方法）。
     */
    public static Bitmap soften(Bitmap src) {
        if (src == null) return null;
        try {
            int w = src.getWidth(), h = src.getHeight();
            int sw = Math.max(1, w / 14), sh = Math.max(1, h / 14);
            Bitmap small = Bitmap.createScaledBitmap(src, sw, sh, true);
            int mw = Math.max(1, w / 4), mh = Math.max(1, h / 4);
            Bitmap mid = Bitmap.createScaledBitmap(small, mw, mh, true);
            Bitmap out = Bitmap.createScaledBitmap(mid, w, h, true);
            if (small != out && small != src) small.recycle();
            if (mid != out && mid != src) mid.recycle();
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /** 提取莫奈种子色（把图缩到 48x48 后投票）。 */
    public static int seed(Bitmap src) {
        if (src == null) return MonetEngine.DEFAULT_SEED;
        try {
            Bitmap small = Bitmap.createScaledBitmap(src, 48, 48, true);
            int[] px = new int[48 * 48];
            small.getPixels(px, 0, 48, 0, 0, 48, 48);
            if (small != src) small.recycle();
            return MonetEngine.seedFromPixels(px);
        } catch (Throwable t) {
            return MonetEngine.DEFAULT_SEED;
        }
    }

    /** 保存位图为 JPEG 文件。 */
    public static boolean saveJpeg(Bitmap bmp, File out, int quality) {
        if (bmp == null || out == null) return false;
        File tmp = new File(out.getAbsolutePath() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos)) return false;
            fos.getFD().sync();
            if (out.exists()) //noinspection ResultOfMethodCallIgnored
                out.delete();
            return tmp.renameTo(out);
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
    }
}
