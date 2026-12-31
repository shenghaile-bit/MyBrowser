package com.mybrowser.ui;

import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.mybrowser.App;
import com.mybrowser.R;
import com.mybrowser.core.GlassSettings;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;
import com.example.liquidglass.BlurMethod;
import com.example.liquidglass.GlassMaterial;
import com.example.liquidglass.LiquidGlassView;

/**
 * 液态玻璃组件工厂：基于 LiquidGlassView（github.com/QWEA0/Liquid-Glass-Android），
 * 把设置里的玻璃参数（模糊、折射、厚度、通透度、圆角、反光、高光）映射为库属性。
 * 每个玻璃控件在自身保存 {@link Spec}，主题或参数变化时 {@link #refreshTree} 就地刷新。
 */
public final class GlassKit {

    public static final int KIND_BUTTON = 0;
    public static final int KIND_PILL = 1;
    public static final int KIND_CARD = 2;
    public static final int KIND_TABS = 3;
    public static final int KIND_BAR = 4;

    /** 单个玻璃控件的规格：类型、圆角（dp；0 = 用全局圆角；999 = 胶囊/圆形）与材质偏移。 */
    public static final class Spec {
        public final int kind;
        public final float radiusDp;
        public final float materialOffset;

        public Spec(int kind, float radiusDp, float materialOffset) {
            this.kind = kind;
            this.radiusDp = radiusDp;
            this.materialOffset = materialOffset;
        }
    }

    private static BlurMethod sBlurOverride;
    private static Boolean sNativeOk;

    private GlassKit() {
    }

    /** 原生模糊库是否可用（只打包了 arm64-v8a / armeabi-v7a；x86 模拟器等自动退回纯 Java 管线）。 */
    private static boolean nativeAvailable() {
        if (sNativeOk == null) {
            boolean ok;
            try {
                System.loadLibrary("nativegauss");
                ok = true;
            } catch (Throwable t) {
                ok = false;
            }
            sNativeOk = ok;
        }
        return sNativeOk;
    }

    /** 在不支持原生库的设备上，改用纯 Java 的模糊/色差实现，避免 UnsatisfiedLinkError。 */
    /**
     * 内嵌 / 纯色玻璃控件都是自绘的简单圆角片，不需要库默认给每个玻璃控件开的独立硬件层。
     * 二级设置页里几十个开关 / 滑块 / 分段各占一张 GPU 纹理，滚动时既占显存又容易掉帧、
     * 纹理被回收时还会出现内容不显示；这里统一改成直接画进父容器的显示列表。
     */
    private static void ensureLayer(GlassSurface v, int layerType) {
        try {
            if (v.getLayerType() != layerType) v.setLayerType(layerType, null);
        } catch (Throwable ignored) {
        }
    }

    private static void applyPortableFallback(GlassSurface v) {
        v.setBlurMethod(BlurMethod.BOX_BLUR);
        v.setChromaticAberrationMode(com.example.liquidglass.ChromaticAberrationEffect.PerformanceMode.KOTLIN);
        v.setEnableChromaticDispersion(false);
    }

    /** 单元测试（Robolectric/JVM）中用纯 Java 模糊算法，避免加载真机 .so。 */
    public static void setBlurOverrideForTesting(BlurMethod method) {
        sBlurOverride = method;
    }

    static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /**
     * 内嵌玻璃（面板 / 对话框 / 地址胶囊里的按钮、开关、滑块、分段）用的轻量样式：
     * 只保留圆角与按压弹性，不上背景采样、模糊、折射（由 GlassSurface 自绘半透明玻璃片）。
     * 这样既不会采到空内容发黑，也不会触发嵌套采样或在真机上反复捕获 WebView。
     */
    static void styleEmbedded(GlassSurface v, Spec spec) {
        ThemeManager tm = ThemeManager.get(v.getContext());
        GlassSettings gs = tm.glass();
        float density = v.getContext().getResources().getDisplayMetrics().density;
        float radiusDp = spec.kind == KIND_CARD ? gs.radius
                : (spec.radiusDp > 0 ? spec.radiusDp : gs.radius);
        v.setCornerRadius(radiusDp * density);
        v.setEnableBackdropBlur(false);
        v.setUseShaderPipeline(false);
        v.setEnableChromaticAberration(false);
        v.setEnableChromaticDispersion(false);
        v.setEnableSensorHighlight(false);
        v.setEnableShadow(false);
        v.setEnableEdgeHighlight(false);
        boolean on = tm.glassEnabled();
        // 按压形变改由 GlassSurface 自己做（纵向压扁 + 回弹），关闭库内等比缩放避免叠加
        v.setEnablePressEffect(false);
        v.setPressScale(1f);
        v.setElasticity(0.03f + clamp01(gs.elasticity) * 0.28f);
        v.setEnableDynamicBackground(false);
        ensureLayer(v, View.LAYER_TYPE_NONE);
        if (!on) styleFlatCommon(v, spec);
    }

    /** 关闭液态玻璃后的轻量样式：只保留圆角，不采样、不模糊、不折射、不做动态背景。 */
    static void styleFlat(GlassSurface v, Spec spec) {
        ThemeManager tm = ThemeManager.get(v.getContext());
        GlassSettings gs = tm.glass();
        MonetPalette p = tm.palette();
        float density = v.getContext().getResources().getDisplayMetrics().density;
        float radiusDp = spec.kind == KIND_CARD ? gs.radius
                : (spec.radiusDp > 0 ? spec.radiusDp : gs.radius);
        v.setCornerRadius(radiusDp * density);
        v.setEnableBackdropBlur(false);
        v.setUseShaderPipeline(false);
        v.setEnableChromaticAberration(false);
        v.setEnableChromaticDispersion(false);
        v.setEnableSensorHighlight(false);
        v.setEnableShadow(false);
        v.setEnableEdgeHighlight(false);
        v.setEnablePressEffect(false);
        v.setEnableDynamicBackground(false);
        int tint = p.dark ? mix(p.surface, p.primary, 0.12f) : mix(p.surface, p.primary, 0.04f);
        v.setGlassTint(tint, 0.88f);
        v.setEnableAdaptiveTint(false);
        ensureLayer(v, View.LAYER_TYPE_NONE);
    }

    private static void styleFlatCommon(GlassSurface v, Spec spec) {
        // 嵌入在面板 / 对话框内的控件在关闭玻璃时同样退化为平涂，由 GlassSurface 自绘
        v.setEnableBackdropBlur(false);
        v.setUseShaderPipeline(false);
        v.setEnableChromaticAberration(false);
        v.setEnableChromaticDispersion(false);
        v.setEnableSensorHighlight(false);
        v.setEnableShadow(false);
        v.setEnableEdgeHighlight(false);
        v.setEnablePressEffect(false);
        v.setEnableDynamicBackground(false);
        ensureLayer(v, View.LAYER_TYPE_NONE);
    }

    /** 把主题与玻璃参数写入一个 LiquidGlassView。 */
    static void style(GlassSurface v, Spec spec) {
        ThemeManager tm = ThemeManager.get(v.getContext());
        if (!tm.glassEnabled()) {
            styleFlat(v, spec);
            return;
        }
        GlassSettings gs = tm.glass();
        MonetPalette p = tm.palette();
        Context c = v.getContext();
        float density = c.getResources().getDisplayMetrics().density;
        boolean card = spec.kind == KIND_CARD;

        float radiusDp = card ? gs.radius : (spec.radiusDp > 0 ? spec.radiusDp : gs.radius);
        v.setCornerRadius(radiusDp * density);

        float material = clamp01(gs.material + spec.materialOffset);

        // 背景模糊与饱和度
        v.setEnableBackdropBlur(true);
        v.setBlurAmount(0.012f + 0.105f * material);
        v.setHighQualityBlur(card);
        if (sBlurOverride != null) {
            // Robolectric 下使用纯 Java 管线：不加载真机 .so
            v.setBlurMethod(sBlurOverride);
            applyPortableFallback(v);
        } else if (!nativeAvailable()) {
            applyPortableFallback(v);
        }
        v.setSaturation(p.dark ? 135f : 150f);

        // 折射与镜片
        v.setUseShaderPipeline(true);
        v.setAdaptiveLensScale(true);
        v.setMaterial(GlassMaterial.REGULAR);
        v.setRefractionHeight(clamp(150f * gs.refraction, 0f, 300f));
        v.setBevelWidth(clamp(46f * gs.thickness, 2f, 200f));
        v.setDisplacementScale(clamp(70f * gs.refraction, 0f, 120f));

        // 反光风格 → 色散 / 色差
        String reflection = gs.reflection == null ? "SOFT" : gs.reflection;
        float dispersion;
        boolean aberr;
        float aberration;
        if ("CRYSTAL".equals(reflection)) {
            dispersion = 0.16f;
            aberr = true;
            aberration = 2.4f;
        } else if ("SUBTLE".equals(reflection)) {
            dispersion = 0.03f;
            aberr = false;
            aberration = 0.6f;
        } else {
            dispersion = 0.08f;
            aberr = true;
            aberration = 1.4f;
        }
        v.setEnableChromaticAberration(aberr);
        v.setAberrationIntensity(aberration);
        v.setEnableChromaticDispersion("CRYSTAL".equals(reflection));
        v.setDispersionStrength(dispersion);
        v.setRefractionFalloff(2f);

        // 玻璃本体着色：白净的 surface 里掺入少量主题色（莫奈色），形成带蓝调的磨砂片，
        // 而不是一层灰；通透度越高着色越淡。胶囊 / 按钮整体再调淡一些，让通透感更明显。
        int tintColor = p.dark ? mix(p.surface, p.primary, 0.20f) : mix(p.surface, p.primary, 0.10f);
        float base = card ? 0.60f : (spec.kind == KIND_BUTTON ? 0.25f : 0.26f);
        float tintAlpha = clamp(base * (1f - 0.62f * gs.clarity) + spec.materialOffset * 0.30f, 0.04f, 0.86f);
        v.setGlassTint(tintColor, tintAlpha);
        v.setEnableAdaptiveTint(false);

        // 高光 / 阴影 / 按压手感
        v.setEnableEdgeHighlight(gs.highlight);
        v.setEdgeHighlightBorderWidth(Math.max(1f, 1.4f * density));
        v.setEdgeHighlightOpacity(120f);
        // 库的“传感器光源高光”会持续监听传感器并重绘玻璃；叠加在 WebView 上会导致网页闪屏，统一关闭，
        // 点触光感由 GlassSurface 自己绘制
        v.setEnableSensorHighlight(false);
        v.setEnableShadow(false);
        v.setEnablePressEffect(false);
        v.setPressScale(1f);
        v.setElasticity(0.03f + clamp01(gs.elasticity) * 0.28f);
        // 稳定性：关闭库的“动态背景”无限重绘。开启时库会在每次 draw 结束再次 invalidate 自身，
        // 页面里每个玻璃控件都会形成 60fps 无限重绘并持续抓取背景（含 WebView）做模糊，
        // 控件一多就占满主线程、发热甚至卡死。现在由各页面按帧驱动（滚动 / 播放 / 动画）。
        v.setEnableDynamicBackground(false);
        // 帧率与流畅度：
        // 1) API 33+ 走库的 AGSL 镜头渲染（RenderNode + GPU），把抓取、模糊、折射都放到 GPU，
        //    不再在主线程做软件位图采样；低版本或自定义采样时再回退到软件管线。
        // 2) 软件回退时捕获与模糊按 0.5 比例降采样，像素量降到 1/4，模糊结果放大后视觉差异很小。
        // 3) 关闭高质量模糊，SMART 模糊在普通模式下已足够，避免每帧多做一轮高质量卷积。
        // 4) 不再给每个玻璃控件单独开硬件层（LAYER_TYPE_HARDWARE）：有层的容器只要有子控件
        //    滚动 / 进度变化就会重绘整层，导致玻璃背景每帧都被重新采样；直接用父显示列表
        //    可以复用玻璃的绘制缓存，滚动和拖动进度条时只重绘发生变化的子控件。
        v.setUseHardwareBlurWhenPossible(Build.VERSION.SDK_INT >= 33);
        v.setGlobalDownsampleFactor(0.5f);
        v.setHighQualityBlur(false);
        ensureLayer(v, View.LAYER_TYPE_NONE);
    }

    static void apply(GlassSurface v, Spec spec) {
        v.spec = spec;
        if (v.isForceEmbedded()) styleEmbedded(v, spec);
        else style(v, spec);
    }

    /** 圆形图标玻璃按钮（尺寸由调用方设置 LayoutParams）。 */
    public static GlassButton button(Context c, int iconRes, int sizeDp, String desc, int role) {
        GlassButton b = new GlassButton(c);
        apply(b, new Spec(KIND_BUTTON, 999f, -0.04f));
        int iconPx = Ui.dp(c, sizeDp * 0.44f);
        ImageView iv = Ui.icon(c, iconRes, role);
        b.addView(iv, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        b.setContentDescription(desc);
        b.setClickable(true);
        return b;
    }

    /** 以任意内容（文字、色点等）为中心的玻璃按钮。 */
    public static GlassButton wrapButton(Context c, View content, String desc, float materialOffset) {
        GlassButton b = new GlassButton(c);
        apply(b, new Spec(KIND_BUTTON, 999f, materialOffset));
        ViewGroup.LayoutParams lp = content.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        }
        b.addView(content, lp);
        b.setContentDescription(desc);
        b.setClickable(true);
        return b;
    }

    /** 整行的胶囊玻璃按钮：内容左对齐，随高度自适应（用于列表行）。 */
    public static GlassButton rowButton(Context c, View content, String desc) {
        GlassButton b = new GlassButton(c);
        apply(b, new Spec(KIND_PILL, 999f, -0.04f));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        lp.leftMargin = Ui.dp(c, 16);
        lp.rightMargin = Ui.dp(c, 16);
        lp.topMargin = Ui.dp(c, 12);
        lp.bottomMargin = Ui.dp(c, 12);
        b.addView(content, lp);
        b.setContentDescription(desc);
        b.setClickable(true);
        return b;
    }

    /** 纯文字玻璃按钮（文字居中）。 */
    public static GlassButton textButton(Context c, String label, int role) {
        TextView tv = Ui.text(c, label, 15, role);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        return wrapButton(c, tv, label, -0.02f);
    }

    /** 次级文字按钮：使用内嵌玻璃片自绘（适合设置页等纯色背景上的操作按钮）。 */
    public static GlassButton flatButton(Context c, String label, int role) {
        GlassButton b = textButton(c, label, role);
        b.setForceEmbedded(true);
        return b;
    }

    public static void setButtonText(GlassButton b, String label) {
        for (int i = 0; i < b.getChildCount(); i++) {
            View v = b.getChildAt(i);
            if (v instanceof TextView) {
                ((TextView) v).setText(label);
                break;
            }
        }
        b.setContentDescription(label);
    }

    public static GlassSurface pill(Context c) {
        GlassSurface s = new GlassSurface(c);
        apply(s, new Spec(KIND_PILL, 999f, 0.0f));
        return s;
    }

    public static GlassSurface bar(Context c) {
        GlassSurface s = new GlassSurface(c);
        apply(s, new Spec(KIND_BAR, 999f, 0.06f));
        return s;
    }

    public static GlassSurface card(Context c) {
        GlassSurface s = new GlassSurface(c);
        apply(s, new Spec(KIND_CARD, 0f, 0.10f));
        return s;
    }

    /** 首页底部的常用网站玻璃框：圆角矩形，比胶囊柔和。 */
    public static GlassSurface shelf(Context c) {
        GlassSurface s = new GlassSurface(c);
        apply(s, new Spec(KIND_BAR, 30f, 0.04f));
        return s;
    }

    public static GlassTabs tabs(Context c) {
        GlassTabs t = new GlassTabs(c);
        apply(t, new Spec(KIND_TABS, 999f, 0.0f));
        t.setContentDescription("分段选择");
        return t;
    }

    public static GlassSlider slider(Context c, float min, float max, float step, String desc) {
        GlassSlider s = new GlassSlider(c);
        s.setRange(min, max, step);
        s.setContentDescription(desc);
        apply(s, new Spec(KIND_BAR, 999f, 0.04f));
        return s;
    }

    public static GlassSwitch toggle(Context c, String desc) {
        GlassSwitch s = new GlassSwitch(c);
        s.setContentDescription(desc);
        apply(s, new Spec(KIND_BAR, 999f, 0.04f));
        return s;
    }

    /**
     * 指定玻璃的背景采样来源（屏幕坐标自动对齐）。
     * 首页指向全屏背景层，访问页的底部地址胶囊指向网页容器，面板/对话框指向根布局。
     */
    public static void bindBackdrop(GlassSurface f, View source) {
        if (f != null && source != null) f.setBackdropSource(source);
    }

    /** 按当前主题与玻璃参数刷新整棵树的玻璃样式。 */
    public static void refreshTree(View root) {
        if (root instanceof GlassSurface) {
            ((GlassSurface) root).applyTheme();
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) refreshTree(g.getChildAt(i));
        }
    }

    /** 刷新玻璃样式 + 文字/图标着色（主题变化的统一入口）。 */
    public static void refreshTheme(View root) {
        refreshTree(root);
        Ui.tintTree(root, ThemeManager.get(App.ctx()).palette());
    }

    /**
     * 只响应玻璃参数变化（不改配色）：内嵌 / 纯色控件是自绘的，参数每帧实时读取，
     * 只需 invalidate 重绘；只有真正采样背景的玻璃才需要重新应用整套样式。
     */
    public static void refreshGlassParams(View root) {
        if (root == null) return;
        if (root instanceof GlassSurface) {
            GlassSurface s = (GlassSurface) root;
            if (s.isEmbedded()) {
                s.invalidate();
            } else {
                s.applyTheme();
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) refreshGlassParams(g.getChildAt(i));
        }
    }

    /**
     * 内容变化时让玻璃重新采样背景。只刷新真正需要采样背景的玻璃：
     * 隐藏（GONE / INVISIBLE）的跳过；内嵌玻璃片是纯自绘，父容器重绘时自然跟随，无需单独采样。
     */
    public static void invalidateGlassTree(View root) {
        if (root == null || root.getVisibility() != View.VISIBLE) return;
        if (root instanceof LiquidGlassView) {
            boolean embedded = root instanceof GlassSurface && ((GlassSurface) root).isEmbedded();
            if (!embedded) root.invalidate();
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) invalidateGlassTree(g.getChildAt(i));
        }
    }
}
