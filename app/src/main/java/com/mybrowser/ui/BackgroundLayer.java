package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;

/**
 * 全屏背景层：莫奈取色得到的纯色底（不设渐变），或用户自定义的照片底页。
 * 它也是所有玻璃组件默认的背景采样源。
 */
public final class BackgroundLayer extends View {

    private Bitmap cache;
    private int cacheW, cacheH;
    private MonetPalette palette;
    private Bitmap photo;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BackgroundLayer(Context c) {
        super(c);
    }

    public void setPalette(MonetPalette p) {
        if (this.palette == p) return;
        this.palette = p;
        cache = null;
        invalidate();
    }

    public void setPhoto(Bitmap b) {
        if (this.photo == b) return;
        this.photo = b;
        cache = null;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cache = null;
    }

    @Override
    protected void onDraw(Canvas c) {
        drawBackdrop(c);
    }

    /** 把整张背景画到 canvas 的 (0,0)-(w,h)。调用方负责把画布平移到本 View 的原点。 */
    public void drawBackdrop(Canvas c) {
        if (palette == null) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (cache == null || cacheW != w || cacheH != h || cache.isRecycled()) {
            build(w, h);
        }
        if (cache != null) c.drawBitmap(cache, 0f, 0f, null);
    }

    private void build(int w, int h) {
        try {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            if (photo != null && !photo.isRecycled()) renderPhoto(c, w, h);
            else renderSolid(c, w, h);
            cache = bmp;
            cacheW = w;
            cacheH = h;
        } catch (Throwable t) {
            cache = null;
        }
    }

    /** 莫奈纯色底：由种子色推导出同一色相的柔和纯色（不使用渐变）。 */
    private void renderSolid(Canvas c, int w, int h) {
        fill.setColor(solidColor(palette.seed, palette.dark));
        c.drawRect(0, 0, w, h, fill);
    }

    public static int solidColor(int seed, boolean dark) {
        float[] hsl = MonetEngine.toHsl(seed);
        if (dark) {
            // 深色：偏蓝的深墨色
            float s = Math.min(0.38f, Math.max(0.20f, hsl[1] * 0.38f));
            return MonetEngine.hsl(hsl[0], s, 0.10f);
        }
        // 浅色：以白色为主，只保留一层很淡的同色相（默认蓝 → 近白的淡蓝）
        float s = Math.min(0.28f, Math.max(0.10f, hsl[1] * 0.30f));
        return MonetEngine.hsl(hsl[0], s, 0.955f);
    }

    /** 照片底页：cover 裁剪 + 很薄的一层主题色罩，尽量保留原照片的细节与色彩。 */
    private void renderPhoto(Canvas c, int w, int h) {
        Bitmap p = photo;
        float scale = Math.max(w / (float) p.getWidth(), h / (float) p.getHeight());
        float dw = p.getWidth() * scale, dh = p.getHeight() * scale;
        float left = (w - dw) / 2f, top = (h - dh) / 2f;
        c.drawBitmap(p, null, new RectF(left, top, left + dw, top + dh), paint);
        c.drawColor(palette.dark ? 0x1F000000 : 0x0AFFFFFF);
        c.drawColor(MonetEngine.withAlpha(palette.primary, palette.dark ? 0.07f : 0.03f));
    }
}
