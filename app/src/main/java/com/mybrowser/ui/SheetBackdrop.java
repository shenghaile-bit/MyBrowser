package com.mybrowser.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import com.mybrowser.core.MonetPalette;

/**
 * 网页工具箱面板的“独立玻璃底”：
 * 当设置里的「工具箱跟随底片」关闭时，工具箱面板不再采样照片底片（或网页），而是采样这一层
 * 由主题色生成的柔和磨砂底，从而在任意背景下都呈现干净的白蓝玻璃质感，而不是直接透出底片。
 * 它铺在背景层之上、页面内容之下，只在工具箱弹层显示期间可见。
 */
public final class SheetBackdrop extends View {

    private MonetPalette palette;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public SheetBackdrop(Context c) {
        super(c);
        setClickable(false);
        setFocusable(false);
        setWillNotDraw(false);
    }

    public void setPalette(MonetPalette p) {
        if (palette == p) return;
        palette = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        MonetPalette p = palette;
        int w = getWidth(), h = getHeight();
        if (p == null || w <= 0 || h <= 0) return;
        rect.set(0, 0, w, h);

        int top, bottom;
        if (p.dark) {
            top = mix(p.surface, p.primary, 0.16f);
            bottom = mix(0xFF0A101C, p.primary, 0.10f);
        } else {
            top = mix(0xFFFFFFFF, p.primary, 0.06f);
            bottom = mix(p.surface, p.primary, 0.16f);
        }
        paint.setShader(new LinearGradient(0, 0, w, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);

        // 右上方一团柔和光斑：给面板玻璃的折射 / 高光提供明暗过渡，避免纯色一片显得像卡片
        int glowCenter = p.dark ? mix(p.primary, 0xFFFFFFFF, 0.35f) : 0xFFFFFFFF;
        float glowAlpha = p.dark ? 0.14f : 0.55f;
        paint.setShader(new RadialGradient(w * 0.78f, h * 0.16f, Math.max(w, h) * 0.58f,
                shade(glowCenter, glowAlpha), shade(glowCenter, 0f), Shader.TileMode.CLAMP));
        c.drawRect(rect, paint);
        paint.setShader(null);
    }

    private static int shade(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(255 * alpha)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
