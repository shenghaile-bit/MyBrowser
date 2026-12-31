package com.mybrowser.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import com.mybrowser.ui.GlassSurface;

/**
 * 播放器液态玻璃的实时背景采样：玻璃控件底下就是视频画面，所以玻璃的背景不再是普通 View 树，
 * 而是当前视频帧。每一帧都会按控件在屏幕上的位置，从缓存的画面里裁出对应区域交给玻璃库，
 * 模糊与折射的正是视频本身的内容（暂停时采样最后一帧，播放时随画面实时刷新）。
 */
public final class PlayerBackdrop {

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint demoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    private final Bitmap placeholder;
    private final Bitmap demoFrame;

    private Bitmap frame;
    private final FrameLayer frameLayer;
    private boolean demo;
    private int viewW = 1080, viewH = 1920;
    private int videoW = 16, videoH = 9;
    private int scaleMode = 0;
    private int demoW = 640, demoH = 360;

    public PlayerBackdrop(Context c) {
        placeholder = makePlaceholder(360, 200);
        demoFrame = makeDemoFrame(demoW, demoH);
        frameLayer = new FrameLayer(c);
    }

    /**
     * 把隐藏的视频帧图层挂到播放器根布局（必须位于所有玻璃控件之前）。
     * 玻璃库把该图层当作 backdropSource：在 GPU 路径（API 33+）里只会把这张整屏
     * 位图图层的显示列表录进 RenderNode，再由 AGSL 在 GPU 上完成模糊与折射；
     * 不再需要为每个玻璃控件单独执行一次 CPU 位图裁剪 + 软件模糊。
     */
    public View attach(FrameLayout root) {
        if (root != null && frameLayer.getParent() == null) {
            root.addView(frameLayer, 0, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        return frameLayer;
    }

    public View layer() {
        return frameLayer;
    }

    /** 隐藏的整屏视频帧图层：只在玻璃采样时被 draw，不参与正常屏幕显示。 */
    private final class FrameLayer extends View {
        FrameLayer(Context c) {
            super(c);
            setWillNotDraw(false);
            setClickable(false);
            setFocusable(false);
            // INVISIBLE：仍参与布局（保留全屏坐标与尺寸），但父布局不会把它画到屏幕上
            setVisibility(View.INVISIBLE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            setViewSize(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawColor(0xFF0A0E14);
            Bitmap src = demo ? demoFrame
                    : (frame != null && !frame.isRecycled() ? frame : placeholder);
            if (src == null || src.isRecycled()) return;
            RectF dr = demo
                    ? displayRect(viewW, viewH, demoW, demoH, scaleMode)
                    : displayRect();
            if (dr.width() <= 0f || dr.height() <= 0f) return;
            try {
                c.drawBitmap(src, null, dr, demo ? demoPaint : paint);
            } catch (Throwable ignored) {
            }
        }
    }

    public void setDemo(boolean on) {
        demo = on;
    }

    public boolean isDemo() {
        return demo;
    }

    public void setViewSize(int w, int h) {
        if (w > 0 && h > 0) {
            viewW = w;
            viewH = h;
        }
    }

    public void setVideoSize(int w, int h) {
        if (w > 0 && h > 0) {
            videoW = w;
            videoH = h;
        }
    }

    public void setScaleMode(int mode) {
        scaleMode = Math.max(0, Math.min(3, mode));
    }

    public int scaleMode() {
        return scaleMode;
    }

    /** 当前画面在视图里的显示矩形（视图本地坐标）。 */
    public RectF displayRect() {
        return displayRect(viewW, viewH, videoW, videoH, scaleMode);
    }

    public static RectF displayRect(int w, int h, int vw, int vh, int mode) {
        if (w <= 0 || h <= 0) return new RectF(0, 0, 1, 1);
        if (vw <= 0 || vh <= 0) {
            vw = 16;
            vh = 9;
        }
        float aw = vw, ah = vh;
        if (mode == 2) {
            aw = 16;
            ah = 9;
        } else if (mode == 3) {
            aw = 4;
            ah = 3;
        }
        float s;
        if (mode == 1) {
            s = Math.max(w / aw, h / ah);
        } else {
            s = Math.min(w / aw, h / ah);
        }
        float dw = aw * s, dh = ah * s;
        float dx = (w - dw) / 2f, dy = (h - dh) / 2f;
        return new RectF(dx, dy, dx + dw, dy + dh);
    }

    /** 把视频画面按显示矩形缩放 / 裁切到 TextureView（适应 / 铺满 / 16:9 / 4:3）。 */
    public void applyTransform(TextureView tv) {
        if (tv == null) return;
        RectF dr = displayRect();
        Matrix m = new Matrix();
        m.setScale(dr.width() / Math.max(1, viewW), dr.height() / Math.max(1, viewH));
        m.postTranslate(dr.left, dr.top);
        try {
            tv.setTransform(m);
        } catch (Throwable ignored) {
        }
    }

    /** 从 TextureView 抓取最新一帧作为玻璃采样源（需在主线程调用）。 */
    public boolean grab(TextureView tv) {
        if (demo || tv == null || !tv.isAvailable()) return false;
        int w = tv.getWidth(), h = tv.getHeight();
        if (w <= 0 || h <= 0) return false;
        try {
            // 玻璃只做模糊/折射，采样帧不需要高分辨率：降到约 1/4 宽（最长边 288px），
            // 读取回 CPU 的数据量降至原来的 1/4 以下，30~60fps 跟随播放时不卡主线程。
            int cw = Math.min(288, Math.max(144, w / 4));
            int ch = Math.max(1, Math.round(cw * (float) h / w));
            Bitmap b = tv.getBitmap(cw, ch);
            if (b == null) return false;
            Bitmap old = frame;
            frame = b;
            if (old != null && old != placeholder && old != demoFrame && !old.isRecycled()) {
                old.recycle();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public Bitmap demoFrame() {
        return demoFrame;
    }

    /** 释放缓存帧（Activity 销毁时调用）。 */
    public void release() {
        if (frame != null && frame != placeholder && frame != demoFrame && !frame.isRecycled()) {
            frame.recycle();
        }
        frame = null;
    }

    /**
     * 把一个玻璃控件的背景采样接到隐藏的视频帧图层上。
     * 不再使用 customBackdropCapture：那个回调每帧给每个玻璃控件新建一张位图并强制走
     * CPU 采样 + 软件模糊，既慢又制造大量 GC；改成标准 backdropSource 后可以直接走
     * 库的 GPU 渲染管线，低版本则回退到按 0.5 降采样的软件管线。
     */
    public void bind(GlassSurface glass) {
        if (glass == null) return;
        glass.setBackdropSource(frameLayer);
    }

    /** 视频还没出画时的占位采样：深色蓝紫渐变，保证玻璃不发灰发黑。 */
    private static Bitmap makePlaceholder(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xFF0B1E3A, 0xFF16345C, 0xFF2A2140}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.7f, h * 0.35f, w * 0.5f,
                new int[]{0x66FFB673, 0x00FFB673}, null, Shader.TileMode.CLAMP));
        c.drawCircle(w * 0.7f, h * 0.35f, w * 0.5f, p);
        return b;
    }

    /** 演示 / 截图用的电影感画面：暮色天空、落日、远山与水面的倒影。 */
    public static Bitmap makeDemoFrame(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 天空
        p.setShader(new LinearGradient(0, 0, 0, h * 0.66f,
                new int[]{0xFF101B3C, 0xFF2B3F72, 0xFF8E6E8F, 0xFFF2A65A, 0xFFF8CE8B},
                new float[]{0f, 0.38f, 0.66f, 0.9f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.66f, p);

        // 落日与光晕
        float sunX = w * 0.63f, sunY = h * 0.55f, sunR = h * 0.085f;
        p.setShader(new RadialGradient(sunX, sunY, h * 0.36f,
                new int[]{0x88FFE0A8, 0x33FFB673, 0x00FFB673}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(sunX, sunY, h * 0.36f, p);
        p.setShader(null);
        p.setColor(0xFFFFE7B8);
        c.drawCircle(sunX, sunY, sunR, p);

        // 远山两层
        Path far = new Path();
        far.moveTo(0, h * 0.66f);
        far.lineTo(w * 0.10f, h * 0.55f);
        far.lineTo(w * 0.24f, h * 0.62f);
        far.lineTo(w * 0.38f, h * 0.50f);
        far.lineTo(w * 0.52f, h * 0.61f);
        far.lineTo(w * 0.68f, h * 0.53f);
        far.lineTo(w * 0.84f, h * 0.62f);
        far.lineTo(w, h * 0.56f);
        far.lineTo(w, h * 0.68f);
        far.close();
        p.setColor(0xFF2A3358);
        c.drawPath(far, p);

        Path near = new Path();
        near.moveTo(0, h * 0.68f);
        near.lineTo(w * 0.14f, h * 0.61f);
        near.lineTo(w * 0.30f, h * 0.67f);
        near.lineTo(w * 0.44f, h * 0.59f);
        near.lineTo(w * 0.58f, h * 0.66f);
        near.lineTo(w * 0.76f, h * 0.60f);
        near.lineTo(w * 0.92f, h * 0.67f);
        near.lineTo(w, h * 0.64f);
        near.lineTo(w, h * 0.70f);
        near.lineTo(0, h * 0.70f);
        near.close();
        p.setColor(0xFF141C36);
        c.drawPath(near, p);

        // 水面
        p.setShader(new LinearGradient(0, h * 0.66f, 0, h,
                new int[]{0xFF3A4C7E, 0xFF1D2A4D, 0xFF0C1428}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.66f, w, h, p);
        p.setShader(null);

        // 水面上的落日光带
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 7; i++) {
            float yy = h * (0.67f + i * 0.042f);
            float half = w * (0.055f + i * 0.016f);
            glow.setColor(0xFFF8CE8B);
            glow.setAlpha(Math.max(10, 120 - i * 16));
            c.drawRoundRect(sunX - half, yy, sunX + half, yy + h * 0.014f, h * 0.01f, h * 0.01f, glow);
        }

        // 前景剪影：一叶小舟与几星灯火
        Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        dark.setColor(0xFF08101F);
        c.drawRoundRect(w * 0.14f, h * 0.77f, w * 0.34f, h * 0.805f, h * 0.02f, h * 0.02f, dark);
        c.drawRect(w * 0.225f, h * 0.72f, w * 0.235f, h * 0.78f, dark);
        c.drawRoundRect(w * 0.20f, h * 0.735f, w * 0.26f, h * 0.765f, h * 0.015f, h * 0.015f, dark);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(0xFFFFD58A);
        c.drawCircle(w * 0.24f, h * 0.70f, h * 0.008f, dot);
        dot.setColor(0xB3FFFFFF);
        for (int i = 0; i < 18; i++) {
            float sx = (i * 97 % 100) / 100f * w;
            float sy = (i * 37 % 45) / 100f * h * 0.9f;
            c.drawCircle(sx, sy, h * 0.0022f, dot);
        }
        return b;
    }
}
