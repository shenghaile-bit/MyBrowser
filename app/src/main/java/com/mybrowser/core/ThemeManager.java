package com.mybrowser.core;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 全局主题（重构版）：
 * <ul>
 *   <li>配色来源：蓝白默认 / 系统壁纸 / 照片底页 / 自定义图片 / 手动调色板 / 网站图标；</li>
 *   <li>深浅色模式（跟随系统 / 浅色 / 深色）；</li>
 *   <li>照片底页（自定义背景）；</li>
 *   <li>液态玻璃参数（模糊 / 折射 / 厚度 / 通透度 / 圆角 / 弹性 / 反光 / 高光）。</li>
 * </ul>
 * 任何变化都会通知监听者（Activity），由它统一刷新界面与背景。
 */
public final class ThemeManager {

    public interface Listener {
        void onThemeChanged();
    }

    /**
     * 仅玻璃参数变化（模糊 / 折射 / 通透度 / 圆角等）时的监听。
     * 与 {@link Listener} 分开：配色没有变，不需要重建页面、重算首页或给所有文字重新着色，
     * 只需刷新玻璃控件；并且通知会按帧合并，拖动设置里的滑块时不会每个事件都把整棵树刷一遍。
     */
    public interface GlassListener {
        void onGlassChanged();
    }

    /** 取色来源：默认蓝白 */
    public static final int SOURCE_DEFAULT = 0;
    /** 取色来源：系统壁纸 */
    public static final int SOURCE_WALLPAPER = 1;
    /** 取色来源：照片底页 */
    public static final int SOURCE_PHOTO = 2;
    /** 取色来源：自定义图片 */
    public static final int SOURCE_IMAGE = 3;
    /** 取色来源：手动调色板 */
    public static final int SOURCE_MANUAL = 4;

    private static final String[] SOURCE_KEYS = {"default", "wallpaper", "photo", "image", "manual"};
    private static final int MAX_PHOTO_DIM = 3840;
    private static volatile ThemeManager sInstance;

    private final Context ctx;
    private final Prefs prefs;
    private final Prefs glassPrefs;
    private final java.util.List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final java.util.List<GlassListener> glassListeners = new CopyOnWriteArrayList<>();
    private Handler main = new Handler(Looper.getMainLooper());

    /**
     * 取当前主线程的 Handler。正常运行时主 Looper 不会变；测试框架会在每个用例间重置主 Looper，
     * 这时旧 Handler 已失效，重新创建，避免通知 / 写盘被投递到废弃的队列里。
     */
    private Handler main() {
        Looper lp = Looper.getMainLooper();
        if (main.getLooper() != lp) {
            main = new Handler(lp);
        }
        return main;
    }

    private long lastGlassNotifyAt;
    private final Runnable glassNotifyRun = () -> {
        lastGlassNotifyAt = android.os.SystemClock.uptimeMillis();
        for (GlassListener l : glassListeners) {
            try {
                l.onGlassChanged();
            } catch (Throwable ignored) {
            }
        }
    };
    private final Runnable glassSaveTask = () -> flushGlass();
    private final File photoFile;

    private final GlassSettings glass = new GlassSettings();
    private MonetPalette palette;

    private boolean monet = true;         // 莫奈取色总开关：关闭时固定为蓝白默认配色
    private int themeMode = 0;            // 0 跟随系统 / 1 浅色 / 2 深色
    private int source = SOURCE_DEFAULT;  // 当前取色来源
    private Integer manualSeed = null;    // 手动调色板颜色（优先级最高）
    private Integer wallSeed = null;      // 系统壁纸取色结果
    private Integer photoSeed = null;     // 照片底页取色结果
    private Integer imageSeed = null;     // 自定义图片取色结果
    private Integer siteSeed = null;      // 当前网页图标取色（不持久化）
    private boolean siteColor = true;     // 是否随网站取色
    /** 网页工具箱面板是否跟随背景底片（默认关闭：使用独立的磨砂玻璃材质，不透出照片底片） */
    private boolean sheetFollowBackdrop = false;
    /** 液态玻璃总开关：关闭后所有玻璃组件退化为纯色半透明圆角，不再采样/模糊/折射（低性能模式）。 */
    private boolean glassEnabled = true;
    /** 文字阴影开关：关闭后界面文字不再绘制投影（纯平样式）。 */
    private boolean textShadow = true;
    private boolean dark;
    private Bitmap photo;                 // 柔焦后的背景照片

    private ThemeManager(Context c) {
        this.ctx = c.getApplicationContext();
        this.prefs = new Prefs(ctx, "theme");
        this.glassPrefs = new Prefs(ctx, "glass");
        this.photoFile = new File(ctx.getFilesDir(), "background.jpg");
        load();
    }

    public static ThemeManager get(Context c) {
        ThemeManager t = sInstance;
        if (t != null) return t;
        synchronized (ThemeManager.class) {
            if (sInstance == null) sInstance = new ThemeManager(c);
            return sInstance;
        }
    }

    // ------------------------------------------------------------------ 读取

    public MonetPalette palette() {
        return palette;
    }

    public boolean isDark() {
        return dark;
    }

    public boolean monetEnabled() {
        return monet;
    }

    public int themeMode() {
        return themeMode;
    }

    public GlassSettings glass() {
        return glass;
    }

    public Bitmap photo() {
        return photo;
    }

    public boolean hasPhoto() {
        return photo != null;
    }

    public boolean siteColorEnabled() {
        return siteColor;
    }

    public boolean sheetFollowBackdrop() {
        return sheetFollowBackdrop;
    }

    /** 液态玻璃是否启用（关闭后进入低性能模式，界面改用纯色半透明圆角）。 */
    public boolean glassEnabled() {
        return glassEnabled;
    }

    /** 开关液态玻璃：关闭后不再模糊、折射与实时采样，适合低性能设备。 */
    public void setGlassEnabled(boolean on) {
        if (glassEnabled == on) return;
        glassEnabled = on;
        prefs.put("glass_enabled", on);
        notifyListeners();
    }

    /** 文字阴影是否开启（关闭后文字不绘制投影）。 */
    public boolean textShadowEnabled() {
        return textShadow;
    }

    /** 开关文字阴影：立即保存并通知界面刷新所有文字投影。 */
    public void setTextShadow(boolean on) {
        if (textShadow == on) return;
        textShadow = on;
        prefs.put("text_shadow", on);
        notifyListeners();
    }

    /** 是否让网页工具箱玻璃跟随当前背景底片（照片底页 / 主题底色）。 */
    public void setSheetFollowBackdrop(boolean on) {
        if (sheetFollowBackdrop == on) return;
        sheetFollowBackdrop = on;
        prefs.put("sheet_follow_backdrop", on);
        notifyListeners();
    }

    public int colorSource() {
        return source;
    }

    public Integer manualSeed() {
        return manualSeed;
    }

    public Integer wallSeed() {
        return wallSeed;
    }

    public Integer photoSeed() {
        return photoSeed;
    }

    public Integer imageSeed() {
        return imageSeed;
    }

    public Integer siteSeed() {
        return siteSeed;
    }

    /** 当前最终使用的种子色。 */
    public int effectiveSeed() {
        if (manualSeed != null) return manualSeed;
        if (!monet) return MonetEngine.DEFAULT_SEED;
        if (siteColor && siteSeed != null) return siteSeed;
        switch (source) {
            case SOURCE_WALLPAPER:
                if (wallSeed != null) return wallSeed;
                break;
            case SOURCE_PHOTO:
                if (photoSeed != null && photoSeed != 0) return photoSeed;
                break;
            case SOURCE_IMAGE:
                if (imageSeed != null) return imageSeed;
                break;
            default:
                break;
        }
        return MonetEngine.DEFAULT_SEED;
    }

    /** 当前颜色的来源说明（用于设置页展示）。 */
    public String seedSourceLabel() {
        if (manualSeed != null) return "手动调色板";
        if (!monet) return "蓝白（默认）";
        if (siteColor && siteSeed != null) return "网站图标";
        switch (source) {
            case SOURCE_WALLPAPER:
                if (wallSeed != null) return "系统壁纸";
                break;
            case SOURCE_PHOTO:
                if (photoSeed != null && photoSeed != 0) return "照片底页";
                break;
            case SOURCE_IMAGE:
                if (imageSeed != null) return "自定义图片";
                break;
            case SOURCE_MANUAL:
                break;
            default:
                break;
        }
        return "蓝白（默认）";
    }

    // ------------------------------------------------------------------ 监听

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void addGlassListener(GlassListener l) {
        if (l != null && !glassListeners.contains(l)) glassListeners.add(l);
    }

    public void removeGlassListener(GlassListener l) {
        glassListeners.remove(l);
    }

    private void notifyListeners() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            for (Listener l : listeners) l.onThemeChanged();
        } else {
            main().post(() -> {
                for (Listener l : listeners) l.onThemeChanged();
            });
        }
    }

    /**
     * 玻璃参数变化的通知：合并到下一帧执行，最多约 60Hz。
     * 拖动滑块时每个触摸事件都会触发参数变化，这里只保留最后一次，避免主线程被反复刷新整页拖死。
     */
    private void notifyGlassListeners() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main().post(this::notifyGlassListeners);
            return;
        }
        Handler h = main();
        long now = android.os.SystemClock.uptimeMillis();
        long elapsed = now - lastGlassNotifyAt;
        // 时钟回拨 / 测试重置时不要算出超长延迟，最多等到下一个 16ms 窗口
        long wait = (elapsed >= 0 && elapsed < 16) ? 16 - elapsed : 0;
        // 用 removeCallbacks + 重新投递来合并：不依赖可能被环境清空的挂起布尔标记，
        // 连续变化时只执行最后一次通知。
        h.removeCallbacks(glassNotifyRun);
        if (wait > 0) h.postDelayed(glassNotifyRun, wait);
        else h.post(glassNotifyRun);
    }

    // ------------------------------------------------------------------ 修改

    public void setThemeMode(int mode) {
        themeMode = Math.max(0, Math.min(2, mode));
        prefs.put("mode", themeMode);
        reload();
    }

    public void setMonet(boolean on) {
        monet = on;
        prefs.put("monet", on);
        reload();
    }

    public void setSiteColor(boolean on) {
        siteColor = on;
        prefs.put("site_color", on);
        reload();
    }

    /**
     * 手动固定颜色（手动调色板）；传 null 表示回到蓝白默认。
     * 选色时会自动启用莫奈取色。
     */
    public void setManualSeed(Integer seed) {
        manualSeed = seed;
        if (seed == null) {
            prefs.remove("manual_seed");
            if (source == SOURCE_MANUAL) source = SOURCE_DEFAULT;
        } else {
            prefs.put("manual_seed", seed.intValue());
            source = SOURCE_MANUAL;
            monet = true;
            prefs.put("monet", true);
        }
        saveSource();
        reload();
    }

    /**
     * 切换取色来源。
     *
     * @return 是否切换成功（壁纸 / 照片 / 图片尚未准备好时返回 false，界面保持原样）
     */
    public boolean setColorSource(int src) {
        switch (src) {
            case SOURCE_WALLPAPER:
                return updateFromWallpaper();
            case SOURCE_PHOTO:
                if (photo == null || photoSeed == null || photoSeed == 0) return false;
                source = SOURCE_PHOTO;
                manualSeed = null;
                prefs.remove("manual_seed");
                monet = true;
                prefs.put("monet", true);
                saveSource();
                reload();
                return true;
            case SOURCE_IMAGE:
                if (imageSeed == null) return false;
                source = SOURCE_IMAGE;
                manualSeed = null;
                prefs.remove("manual_seed");
                monet = true;
                prefs.put("monet", true);
                saveSource();
                reload();
                return true;
            case SOURCE_DEFAULT:
            default:
                source = SOURCE_DEFAULT;
                manualSeed = null;
                prefs.remove("manual_seed");
                saveSource();
                reload();
                return true;
        }
    }

    /** 使用从自定义图片提取到的种子色。 */
    public void setImageSeed(int seed) {
        imageSeed = seed;
        prefs.put("image_seed", seed);
        manualSeed = null;
        prefs.remove("manual_seed");
        source = SOURCE_IMAGE;
        monet = true;
        prefs.put("monet", true);
        saveSource();
        reload();
    }

    /** 网页图标取色：null 清除。此操作只改内存，不持久化。 */
    public void setSiteSeed(Integer seed) {
        if (Objects.equals(siteSeed, seed)) return;
        siteSeed = seed;
        recompute();
        notifyListeners();
    }

    /** 重新计算调色板并通知界面刷新。 */
    public void reload() {
        recompute();
        notifyListeners();
    }

    /** 仅玻璃参数变化：保存并通知界面刷新（只通知玻璃监听者，不重算调色板、不重着色文字）。 */
    public void glassChanged() {
        scheduleSaveGlass();
        notifyGlassListeners();
    }

    public void resetGlass() {
        glass.reset();
        flushGlass();
        notifyListeners();
    }

    /** 系统深浅色变化时调用。 */
    public void onConfigurationChanged() {
        if (themeMode == 0) {
            recompute();
            notifyListeners();
        }
    }

    // ------------------------------------------------------------------ 壁纸取色

    /** 从系统壁纸取主色（Android 8.1+），成功返回 true。 */
    public boolean updateFromWallpaper() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return false;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(ctx);
            android.app.WallpaperColors wc = null;
            try {
                wc = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
            } catch (Throwable ignored) {
            }
            if (wc == null) {
                try {
                    wc = wm.getWallpaperColors(WallpaperManager.FLAG_LOCK);
                } catch (Throwable ignored) {
                }
            }
            if (wc == null) {
                try {
                    wc = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                } catch (Throwable ignored) {
                }
            }
            if (wc == null) {
                // 部分系统 / 厂商 ROM 不提供 WallpaperColors：退回读取壁纸图像直接取色
                int seed = seedFromWallpaperDrawable(wm);
                if (seed == 0) return false;
                applyWallpaperSeed(seed);
                return true;
            }

            int primary = 0;
            Color pc = wc.getPrimaryColor();
            if (pc != null) primary = pc.toArgb();
            primary |= 0xFF000000;
            int best = primary;
            float bestSat = MonetEngine.toHsl(primary)[1];
            Color second = wc.getSecondaryColor();
            Color third = wc.getTertiaryColor();
            int[] cands = new int[]{
                    second == null ? primary : second.toArgb() | 0xFF000000,
                    third == null ? primary : third.toArgb() | 0xFF000000
            };
            for (int c : cands) {
                float sat = MonetEngine.toHsl(c)[1];
                if (sat > bestSat) {
                    bestSat = sat;
                    best = c;
                }
            }
            applyWallpaperSeed(best);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void applyWallpaperSeed(int seed) {
        wallSeed = seed;
        prefs.put("wall_seed", seed);
        manualSeed = null;
        prefs.remove("manual_seed");
        source = SOURCE_WALLPAPER;
        monet = true;
        prefs.put("monet", true);
        saveSource();
        reload();
    }

    /** 把系统壁纸 Drawable 缩成小位图取种子色；失败返回 0。 */
    private static int seedFromWallpaperDrawable(WallpaperManager wm) {
        try {
            android.graphics.drawable.Drawable d = null;
            try {
                d = wm.getDrawable();
            } catch (Throwable ignored) {
            }
            if (d == null) {
                try {
                    d = wm.peekDrawable();
                } catch (Throwable ignored) {
                }
            }
            if (d == null) return 0;
            int w = d.getIntrinsicWidth();
            int h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) {
                w = 256;
                h = 256;
            }
            float scale = Math.min(1f, 256f / Math.max(w, h));
            int bw = Math.max(1, Math.round(w * scale));
            int bh = Math.max(1, Math.round(h * scale));
            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
            d.setBounds(0, 0, bw, bh);
            d.draw(cv);
            int seed = ImageUtils.seed(bmp);
            bmp.recycle();
            return seed;
        } catch (Throwable t) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ 照片底页

    /**
     * 异步载入照片：保存原图、取色，完成后在主线程回调 onDone。
     * 照片底页按原图清晰度显示，不再做柔焦 / 马赛克式降采样。
     */
    public void setPhotoAsync(Uri uri, Runnable onDone) {
        Thread t = new Thread(() -> {
            Bitmap raw = ImageUtils.decodeUri(ctx, uri, MAX_PHOTO_DIM);
            if (raw == null) {
                main().post(() -> {
                    if (onDone != null) onDone.run();
                });
                return;
            }
            int seed = ImageUtils.seed(raw);
            boolean saved = ImageUtils.saveJpeg(raw, photoFile, 96);
            main().post(() -> {
                if (saved) {
                    photo = raw;
                    photoSeed = seed;
                    prefs.put("has_photo", true);
                    prefs.put("photo_seed", seed);
                    manualSeed = null;
                    prefs.remove("manual_seed");
                    source = SOURCE_PHOTO;
                    monet = true;
                    prefs.put("monet", true);
                    saveSource();
                    reload();
                } else if (!raw.isRecycled()) {
                    raw.recycle();
                }
                if (onDone != null) onDone.run();
            });
        }, "mybrowser-photo");
        t.start();
    }

    public void clearPhoto() {
        photo = null;
        photoSeed = null;
        prefs.put("has_photo", false);
        prefs.remove("photo_seed");
        if (source == SOURCE_PHOTO) source = SOURCE_DEFAULT;
        saveSource();
        //noinspection ResultOfMethodCallIgnored
        if (photoFile.exists()) photoFile.delete();
        reload();
    }

    // ------------------------------------------------------------------ 内部

    private void load() {
        monet = prefs.bool("monet", true);
        themeMode = prefs.intValue("mode", 0);
        siteColor = prefs.bool("site_color", true);
        sheetFollowBackdrop = prefs.bool("sheet_follow_backdrop", false);
        glassEnabled = prefs.bool("glass_enabled", true);
        textShadow = prefs.bool("text_shadow", true);
        source = sourceOf(prefs.str("seed_source", "default"));
        if (prefs.has("manual_seed")) manualSeed = prefs.intValue("manual_seed", 0);
        if (prefs.has("wall_seed")) wallSeed = prefs.intValue("wall_seed", 0);
        if (prefs.has("photo_seed")) photoSeed = prefs.intValue("photo_seed", 0);
        if (prefs.has("image_seed")) imageSeed = prefs.intValue("image_seed", 0);
        if (manualSeed != null) source = SOURCE_MANUAL;
        loadGlass();
        loadPhoto();
        recompute();
    }

    private void loadPhoto() {
        if (!prefs.bool("has_photo", false) || !photoFile.exists()) return;
        Bitmap b = ImageUtils.decodeFile(photoFile, MAX_PHOTO_DIM);
        if (b == null) return;
        if (photoSeed == null || photoSeed == 0) photoSeed = ImageUtils.seed(b);
        // 直接使用解码后的原图，保持原始清晰度与细节
        photo = b;
    }

    private void loadGlass() {
        glass.material = pf("material", glass.material);
        glass.refraction = pf("refraction", glass.refraction);
        glass.thickness = pf("thickness", glass.thickness);
        glass.clarity = pf("clarity", glass.clarity);
        glass.radius = pf("radius", glass.radius);
        glass.elasticity = pf("elasticity", glass.elasticity);
        glass.reflection = glassPrefs.str("reflection", glass.reflection);
        glass.glint = glassPrefs.bool("glint", glass.glint);
        glass.highlight = glassPrefs.bool("highlight", glass.highlight);
    }

    private float pf(String key, float def) {
        try {
            return Float.parseFloat(glassPrefs.str(key, String.valueOf(def)));
        } catch (Exception e) {
            return def;
        }
    }

    private void saveGlass() {
        glassPrefs.put("material", String.valueOf(glass.material));
        glassPrefs.put("refraction", String.valueOf(glass.refraction));
        glassPrefs.put("thickness", String.valueOf(glass.thickness));
        glassPrefs.put("clarity", String.valueOf(glass.clarity));
        glassPrefs.put("radius", String.valueOf(glass.radius));
        glassPrefs.put("elasticity", String.valueOf(glass.elasticity));
        glassPrefs.put("reflection", glass.reflection);
        glassPrefs.put("glint", glass.glint);
        glassPrefs.put("highlight", glass.highlight);
    }

    /** 合并高频保存：拖动玻璃滑块时每个触摸事件只记脏，落盘合并到 180ms 后的一次批量写入。 */
    private void scheduleSaveGlass() {
        Handler h = main();
        h.removeCallbacks(glassSaveTask);
        h.postDelayed(glassSaveTask, 180);
    }

    /** 立即把当前玻璃参数一次性写入 SharedPreferences（单次 edit/apply）。 */
    private void flushGlass() {
        main().removeCallbacks(glassSaveTask);
        try {
            glassPrefs.raw().edit()
                    .putString("material", String.valueOf(glass.material))
                    .putString("refraction", String.valueOf(glass.refraction))
                    .putString("thickness", String.valueOf(glass.thickness))
                    .putString("clarity", String.valueOf(glass.clarity))
                    .putString("radius", String.valueOf(glass.radius))
                    .putString("elasticity", String.valueOf(glass.elasticity))
                    .putString("reflection", glass.reflection)
                    .putBoolean("glint", glass.glint)
                    .putBoolean("highlight", glass.highlight)
                    .apply();
        } catch (Throwable ignored) {
            saveGlass();
        }
    }

    private void saveSource() {
        int i = Math.max(0, Math.min(SOURCE_KEYS.length - 1, source));
        prefs.put("seed_source", SOURCE_KEYS[i]);
    }

    private static int sourceOf(String key) {
        if (key != null) {
            for (int i = 0; i < SOURCE_KEYS.length; i++) {
                if (SOURCE_KEYS[i].equals(key)) return i;
            }
        }
        return SOURCE_DEFAULT;
    }

    private boolean systemNight() {
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private void recompute() {
        dark = themeMode == 2 || (themeMode == 0 && systemNight());
        palette = MonetEngine.palette(effectiveSeed(), dark);
    }
}
