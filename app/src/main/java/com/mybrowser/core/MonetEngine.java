package com.mybrowser.core;

import java.util.Locale;

/**
 * 莫奈取色引擎：从种子色生成整色调色板，以及从图片像素中提取最能代表画面的种子色。
 * 纯 Java 实现（不依赖 android.graphics），可直接在 JVM 上测试。
 */
public final class MonetEngine {

    /** 默认种子：蓝白主题的蓝色（以白色为主、蓝色为辅） */
    public static final int DEFAULT_SEED = 0xFF2F6BFF;

    private MonetEngine() {
    }

    /** 由种子色生成深/浅色两套莫奈调色板（HCT 的 HSL 近似）。 */
    public static MonetPalette palette(int seed, boolean dark) {
        float[] hsl = toHsl(seed);
        float hue = hsl[0];
        float sat = hsl[1];
        // 种子偏灰时补足彩度，避免整套配色发灰
        if (sat < 0.20f) sat = 0.55f;
        sat = clamp(sat, 0.45f, 0.92f);

        MonetPalette p = new MonetPalette();
        p.seed = seed;
        p.dark = dark;

        p.primary = hsl(hue, sat, dark ? 0.72f : 0.42f);
        p.onPrimary = hsl(hue, Math.min(1f, sat * 0.55f), dark ? 0.10f : 0.985f);
        p.primaryContainer = hsl(hue, sat * 0.85f, dark ? 0.27f : 0.90f);
        p.onPrimaryContainer = hsl(hue, sat * 0.66f, dark ? 0.92f : 0.16f);

        p.secondary = hsl(hue + 28f, sat * 0.46f, dark ? 0.74f : 0.44f);
        p.onSecondary = hsl(hue + 28f, sat * 0.3f, dark ? 0.14f : 0.985f);
        p.tertiary = hsl(hue - 46f, sat * 0.60f, dark ? 0.76f : 0.44f);
        p.onTertiary = hsl(hue - 46f, sat * 0.3f, dark ? 0.14f : 0.985f);

        // 表面以白为主，仅带一点同色相的冷调；深色为深蓝墨
        p.surface = hsl(hue, dark ? 0.24f : 0.14f, dark ? 0.075f : 0.985f);
        p.surfaceVariant = hsl(hue, dark ? 0.22f : 0.16f, dark ? 0.135f : 0.95f);
        p.onSurface = hsl(hue, dark ? 0.12f : 0.16f, dark ? 0.935f : 0.11f);
        p.onSurfaceVariant = hsl(hue, dark ? 0.12f : 0.10f, dark ? 0.72f : 0.42f);
        p.outline = hsl(hue, 0.12f, dark ? 0.42f : 0.76f);

        p.danger = hsl(4f, 0.72f, dark ? 0.68f : 0.48f);
        p.scrim = dark ? 0x99000000 : 0x36000000;

        // 莫奈风格壁纸基底
        p.bgTop = hsl(hue, dark ? 0.46f : 0.58f, dark ? 0.080f : 0.955f);
        p.bgMid = hsl(hue + 18f, dark ? 0.42f : 0.55f, dark ? 0.118f : 0.925f);
        p.bgBottom = hsl(hue - 22f, dark ? 0.44f : 0.52f, dark ? 0.058f : 0.95f);

        p.glowA = withAlpha(hsl(hue, 0.80f, dark ? 0.44f : 0.66f), dark ? 0.62f : 0.68f);
        p.glowB = withAlpha(hsl(hue + 58f, 0.72f, dark ? 0.50f : 0.70f), dark ? 0.50f : 0.55f);
        p.glowC = withAlpha(hsl(hue - 62f, 0.68f, dark ? 0.53f : 0.72f), dark ? 0.42f : 0.46f);
        return p;
    }

    /**
     * 从图片像素中提取种子色：按色相分桶，综合饱和度与明度投票，返回最具代表性的颜色。
     * 画面几乎无彩色（黑白照片）时退回 {@link #DEFAULT_SEED}。
     */
    public static int seedFromPixels(int[] pixels) {
        if (pixels == null || pixels.length == 0) return DEFAULT_SEED;
        final int bins = 24;
        double[] weight = new double[bins];
        double[] sumSat = new double[bins];
        double[] sumLight = new double[bins];
        double total = 0;
        for (int px : pixels) {
            if ((px >>> 24) < 128) continue;
            int r = (px >> 16) & 0xFF, g = (px >> 8) & 0xFF, b = px & 0xFF;
            float[] hsl = rgbToHsl(r, g, b);
            float s = hsl[1], l = hsl[2];
            if (s < 0.12f || l < 0.10f || l > 0.95f) continue;
            double w = s * (1.0 - Math.abs(l - 0.55) * 1.15);
            if (w <= 0) continue;
            int bin = ((int) (hsl[0] / (360f / bins))) % bins;
            weight[bin] += w;
            sumSat[bin] += s * w;
            sumLight[bin] += l * w;
            total += w;
        }
        if (total < 0.5) return DEFAULT_SEED;

        // 相邻桶做一次平滑，避免分桶边界抖动
        int best = 0;
        double bestScore = -1;
        for (int i = 0; i < bins; i++) {
            double sc = weight[i] + 0.5 * (weight[(i + bins - 1) % bins] + weight[(i + 1) % bins]);
            if (sc > bestScore) {
                bestScore = sc;
                best = i;
            }
        }
        double w = weight[best];
        if (w <= 0) return DEFAULT_SEED;
        float hue = (best + 0.5f) * (360f / bins);
        float sat = (float) (sumSat[best] / w);
        float light = (float) (sumLight[best] / w);
        return hsl(hue, clamp(sat, 0.50f, 0.9f), clamp(light, 0.44f, 0.62f));
    }

    // ---------------------------------------------------------------- 颜色工具

    public static int hsl(float h, float s, float l) {
        float hue = ((h % 360f) + 360f) % 360f;
        s = clamp(s, 0f, 1f);
        l = clamp(l, 0f, 1f);
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float hp = hue / 60f;
        float x = c * (1f - Math.abs(hp % 2f - 1f));
        float r = 0, g = 0, b = 0;
        if (hp < 1) {
            r = c; g = x;
        } else if (hp < 2) {
            r = x; g = c;
        } else if (hp < 3) {
            g = c; b = x;
        } else if (hp < 4) {
            g = x; b = c;
        } else if (hp < 5) {
            r = x; b = c;
        } else {
            r = c; b = x;
        }
        float m = l - c / 2f;
        int ri = Math.round((r + m) * 255f);
        int gi = Math.round((g + m) * 255f);
        int bi = Math.round((b + m) * 255f);
        return 0xFF000000 | (clampByte(ri) << 16) | (clampByte(gi) << 8) | clampByte(bi);
    }

    public static float[] toHsl(int color) {
        return rgbToHsl((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF);
    }

    public static float[] rgbToHsl(int r, int g, int b) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float l = (max + min) / 2f;
        float h = 0, s = 0;
        float d = max - min;
        if (d > 1e-5f) {
            s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
            if (max == rf) h = (gf - bf) / d + (gf < bf ? 6f : 0f);
            else if (max == gf) h = (bf - rf) / d + 2f;
            else h = (rf - gf) / d + 4f;
            h *= 60f;
        }
        return new float[]{h, s, l};
    }

    public static int withAlpha(int color, float alpha) {
        int a = clampByte(Math.round(clamp(alpha, 0f, 1f) * 255f));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    public static String hex(int color) {
        return String.format(Locale.ROOT, "#%08X", color);
    }
}
