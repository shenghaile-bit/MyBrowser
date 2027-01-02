package com.mybrowser.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Outline;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * 共享元素「形变」动画：面板 / 对话框不再只是从底部弹出或淡入，
 * 而是从被点击的那个胶囊按钮所在的位置与形状（胶囊圆角、按钮大小）连续展开成最终面板；
 * 关闭时再收回到按钮的位置与形状。
 *
 * <p>2.5 起采用仿 iOS 的「水滴 Q 弹」过渡：展开时形状先像水珠一样保持圆润（圆 / 胶囊，
 * 圆角接近短边的一半）快速铺开，中段鼓起、尾声轻微回弹后再落定；关闭时反向，面板先圆润地
 * 缩成一滴水珠再吸回按钮。整页切换（首页 ↔ 浏览页、标签切换）也用同一条欠阻尼弹簧曲线，
 * 带轻微的横向舒展 / 纵向压缩水感形变。
 *
 * <p>实现方式：给目标视图安装一个可动画的 {@link ViewOutlineProvider}，配合
 * {@code clipToOutline} 绘制出从源按钮矩形到目标面板矩形的中间形状（含圆角半径插值）。
 * 全程只改轮廓 rect / radius 与轻微缩放，不触发布局，因此每一帧都很轻。
 * 如果找不到来源按钮（例如没有触摸来源的权限弹窗），调用方回退到普通的淡入动画。
 */
public final class Morph {

    /** 水滴鼓起时的最大额外缩放（1.8%）：末尾归零，像水珠落下后的轻微回弹。 */
    private static final float SWELL = 0.018f;
    /** 水滴尾声的二次余震幅度：先鼓后收，落定时轻轻“Q 弹”一下。 */
    private static final float WOBBLE = 0.014f;
    /** 水滴保持圆润形状的进度段：此前圆角贴近短边的一半；此后才开始收向目标圆角。 */
    private static final float ROUND_HOLD = 0.58f;

    /** 最近一次被点击的玻璃按钮，供随后打开的面板 / 对话框 / 二级页面读取做形变起点。 */
    private static WeakReference<View> sLastSource = new WeakReference<>(null);
    private static long sLastSourceAt;

    private static final WeakHashMap<View, ValueAnimator> RUNNING = new WeakHashMap<>();

    private Morph() {
    }

    /** 记录一次按钮点击的来源视图（由 GlassSurface 在触摸按下时调用）。 */
    public static void remember(View source) {
        if (source == null) return;
        sLastSource = new WeakReference<>(source);
        sLastSourceAt = SystemClock.uptimeMillis();
    }

    public static void forget() {
        sLastSource = new WeakReference<>(null);
        sLastSourceAt = 0;
    }

    /**
     * 全局记录触摸来源：在各 Activity 的 dispatchTouchEvent 里调用。
     * 任何可点击的普通控件（设置页的分组行、网站条目、文字链接等）被按下时也会成为
     * 后续面板 / 对话框 / 二级页面的形变起点，让「水滴过渡」对新动画对所有入口都生效；
     * 同时给这些非玻璃的普通可点击控件补上按压形变反馈。
     */
    public static void trackTouch(Activity act, MotionEvent ev) {
        if (act == null || ev == null) return;
        if (ev.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        try {
            View decor = act.getWindow().getDecorView();
            if (decor == null) return;
            int dw = decor.getWidth(), dh = decor.getHeight();
            if (dw <= 0 || dh <= 0) return;
            int[] loc = new int[2];
            decor.getLocationOnScreen(loc);
            float x = ev.getRawX() - loc[0];
            float y = ev.getRawY() - loc[1];
            View hit = findClickableAt(decor, x, y, dw * (float) dh * 0.35f, 0);
            if (hit == null) return;
            remember(hit);
            if (!(hit instanceof GlassSurface) && !isPressUnfriendly(hit)) {
                press(hit);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 递归命中测试：坐标在进入子视图时换算成子视图本地坐标，
     * 不再对每个节点调用 getLocationOnScreen + 分配 int[2]，按下瞬间的开销更小。
     */
    private static View findClickableAt(View v, float x, float y, float maxArea, int depth) {
        if (v == null || depth > 40 || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return null;
        if (v instanceof android.webkit.WebView) return null;
        int w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return null;
        if (x < 0 || y < 0 || x >= w || y >= h) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            float px = x + g.getScrollX();
            float py = y + g.getScrollY();
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View child = g.getChildAt(i);
                View hit = findClickableAt(child, px - child.getLeft(), py - child.getTop(), maxArea, depth + 1);
                if (hit != null) return hit;
            }
        }
        if (!v.isClickable() || !v.isEnabled()) return null;
        // 整页大小的可点击容器不适合作水滴来源
        if ((float) w * h > maxArea) return null;
        return v;
    }

    private static boolean isPressUnfriendly(View v) {
        return v instanceof EditText || v instanceof ScrollView || v instanceof HorizontalScrollView
                || v instanceof AbsListView || v instanceof android.webkit.WebView;
    }

    /**
     * 取最近点击的来源按钮（限定时间窗口内、同一窗口、仍然 attached）。
     * 不可见（INVISIBLE）但已经布局的按钮也允许，因为打开面板前底部胶囊可能被临时隐藏。
     */
    public static View recentSource(View scope, long maxAgeMs) {
        View v = sLastSource.get();
        if (v == null) return null;
        long age = SystemClock.uptimeMillis() - sLastSourceAt;
        if (age < 0 || age > maxAgeMs) return null;
        try {
            if (!v.isAttachedToWindow()) return null;
            if (scope != null && v.getWindowToken() != scope.getWindowToken()) return null;
            if (v.getWidth() <= 0 || v.getHeight() <= 0) return null;
            if (v.getVisibility() == View.GONE) return null;
        } catch (Throwable ignored) {
            return null;
        }
        return v;
    }

    /** 源视图在目标视图坐标系里的矩形；不可用返回 null。 */
    public static RectF sourceRectIn(View source, View target) {
        if (source == null || target == null) return null;
        try {
            if (source.getWidth() <= 0 || source.getHeight() <= 0) return null;
            int[] a = new int[2], b = new int[2];
            source.getLocationInWindow(a);
            target.getLocationInWindow(b);
            float l = a[0] - b[0], t = a[1] - b[1];
            RectF r = new RectF(l, t, l + source.getWidth(), t + source.getHeight());
            int tw = target.getWidth(), th = target.getHeight();
            // 完全不在目标范围内（例如已经滚出屏幕）就不做形变
            if (tw > 0 && th > 0) {
                if (r.right < 0 || r.bottom < 0 || r.left > tw || r.top > th) return null;
            }
            return r;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 从来源按钮形变展开到目标视图。
     *
     * @return true 表示动画已启动（或已排队等待首次布局）；false 表示无法形变，调用方应使用兜底动画
     */
    public static boolean reveal(final View target, final View source, final long durationMs, final Runnable endAction) {
        return animate(target, source, true, durationMs, endAction);
    }

    /** 从当前完整形状收回成来源按钮的大小与圆角，动画结束后执行 endAction（用于移除视图）。 */
    public static boolean conceal(final View target, final View source, final long durationMs, final Runnable endAction) {
        return animate(target, source, false, durationMs, endAction);
    }

    private static boolean animate(final View target, final View source, final boolean opening,
                                   final long durationMs, final Runnable endAction) {
        if (target == null) {
            if (endAction != null) endAction.run();
            return false;
        }
        // 先取消该目标上仍未完成的形变
        cancel(target);

        final Runnable start = () -> {
            final int w = target.getWidth(), h = target.getHeight();
            if (w <= 0 || h <= 0) {
                if (endAction != null) endAction.run();
                return;
            }
            // 位置必须在目标完成布局后再计算（刚 addView 的视图坐标为 0）
            final RectF origin = sourceRectIn(source, target);
            if (origin == null) {
                if (endAction != null) endAction.run();
                return;
            }
            final float originRadius = Math.min(origin.width(), origin.height()) / 2f;
            final float targetRadius = targetRadiusPx(target);
            final RectF full = new RectF(0f, 0f, w, h);

            final ViewOutlineProvider savedProvider = target.getOutlineProvider();
            final ShapeOutline outline = new ShapeOutline();
            target.setOutlineProvider(outline);
            target.setClipToOutline(true);

            final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(Math.max(120, durationMs));
            // 曲线自己算（水滴缓动），这里用线性进度
            anim.setInterpolator(new android.view.animation.LinearInterpolator());
            anim.addUpdateListener(a -> {
                float raw = (float) a.getAnimatedValue();
                float t = dropletShape(raw, opening);
                // 位置与圆角同步插值：动画前段形状接近按钮，后段逐渐铺开成面板
                float l = opening ? lerp(origin.left, full.left, t) : lerp(full.left, origin.left, t);
                float top = opening ? lerp(origin.top, full.top, t) : lerp(full.top, origin.top, t);
                float r = opening ? lerp(origin.right, full.right, t) : lerp(full.right, origin.right, t);
                float b = opening ? lerp(origin.bottom, full.bottom, t) : lerp(full.bottom, origin.bottom, t);
                // 水滴轮廓：展开中段保持圆润（圆角 = 短边一半），后段才收成目标圆角
                float rad = dropletRadiusAt(originRadius, targetRadius, r - l, b - top, t);
                outline.set(l, top, r, b, rad);
                // 轻微鼓胀：水珠被挤出时略微膨胀，结束前回到原尺寸
                float swell = 1f + dropletSwell(raw);
                target.setScaleX(swell);
                target.setScaleY(swell);
                try {
                    target.invalidateOutline();
                } catch (Throwable ignored) {
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                private boolean done;

                private void finish() {
                    if (done) return;
                    done = true;
                    RUNNING.remove(target);
                    try {
                        target.setScaleX(1f);
                        target.setScaleY(1f);
                        target.setClipToOutline(false);
                        target.setOutlineProvider(savedProvider);
                        target.invalidateOutline();
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    boolean wasDone = done;
                    finish();
                    if (!wasDone && endAction != null) endAction.run();
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    finish();
                }
            });
            RUNNING.put(target, anim);
            anim.start();
        };

        if (target.getWidth() > 0 && target.getHeight() > 0) {
            target.post(start);
        } else {
            // 目标刚加入父容器，等第一次布局完成后再取最终宽高
            final boolean[] fired = {false};
            target.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    if (fired[0] || r - l <= 0 || b - t <= 0) return;
                    fired[0] = true;
                    v.removeOnLayoutChangeListener(this);
                    start.run();
                }
            });
            // 某些场景（测试环境）布局不会再次变化：下一帧若已就绪则直接启动
            target.post(() -> {
                if (fired[0] || target.getWidth() <= 0 || target.getHeight() <= 0) return;
                fired[0] = true;
                start.run();
            });
        }
        return true;
    }

    /**
     * 仿 iOS 水滴的欠阻尼弹簧进度：0 → 1 的过程中先快速到位，约在 30% 处过冲到 1.06 左右，
     * 再回落到 0.995 附近，最后稳稳停住——给切换 / 弹出添加「Q 弹」的手感。
     * 返回值仅在接近 1 的位置略大于 1（最大约 1.068），其余单调性良好。
     */
    public static float spring(float t) {
        t = clamp01(t);
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        // 欠阻尼弹簧解析解：ω ≈ 10.5，衰减系数 ≈ 9.0（约 6.8% 过冲，尾声一次轻微回弹）
        double decay = Math.exp(-9.0 * t);
        return (float) (1.0 - decay * (Math.cos(10.5 * t) + (9.0 / 10.5) * Math.sin(10.5 * t)));
    }

    /** 水滴切换时的轻微挤压 / 回弹：横向舒展、纵向压缩，随后交替衰减到 0。 */
    static float dropletWobble(float raw) {
        float t = clamp01(raw);
        if (t <= 0f || t >= 1f) return 0f;
        return (float) (Math.sin(Math.PI * 2.0 * t) * Math.pow(1.0 - t, 1.25) * 0.03);
    }

    /**
     * 全局统一的 Q 弹水滴进入：从略小的尺寸弹簧式放大回原尺寸并淡入，
     * 过程中带一点横向舒展 / 纵向压缩的水感形变。
     * 用于首页 / 浏览页 / 切换标签等整页切换，与面板的水滴形变保持同一种节奏。
     */
    public static void enter(final View target, final float fromScale, final long durationMs) {
        enterFrom(target, fromScale, 0f, durationMs);
    }

    /**
     * 带水平位移的 Q 弹进入：用于标签左右切换，新页面从相邻方向轻轻滑入并回弹。
     *
     * @param fromDx 起始水平位移（px），0 表示纯缩放淡入
     */
    public static void enterFrom(final View target, final float fromScale, final float fromDx, final long durationMs) {
        if (target == null) return;
        cancel(target);
        target.animate().cancel();
        target.setVisibility(View.VISIBLE);
        target.setAlpha(0f);
        target.setScaleX(fromScale);
        target.setScaleY(fromScale);
        target.setTranslationX(fromDx);
        final long dur = Math.max(140, durationMs);
        final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(dur);
        anim.setInterpolator(new android.view.animation.LinearInterpolator());
        anim.addUpdateListener(a -> {
            float raw = (float) a.getAnimatedValue();
            float s = spring(raw);
            float scale = fromScale + (1f - fromScale) * s;
            float wob = dropletWobble(raw);
            target.setScaleX(scale * (1f + wob));
            target.setScaleY(scale * (1f - wob * 0.75f));
            target.setAlpha(clamp01(raw * 2.4f));
            if (fromDx != 0f) target.setTranslationX(fromDx * (1f - s));
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean done;

            private void finish() {
                if (done) return;
                done = true;
                RUNNING.remove(target);
                try {
                    target.setScaleX(1f);
                    target.setScaleY(1f);
                    target.setTranslationX(0f);
                    target.setAlpha(1f);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                finish();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }
        });
        RUNNING.put(target, anim);
        anim.start();
    }

    /** 全局统一的 Q 弹水滴退出：先微微鼓起再缩回并淡出，可选结束后执行动作。 */
    public static void exit(final View target, final float toScale, final long durationMs, final Runnable endAction) {
        if (target == null) {
            if (endAction != null) endAction.run();
            return;
        }
        cancel(target);
        target.animate().cancel();
        final long dur = Math.max(120, durationMs);
        final ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(dur);
        anim.setInterpolator(new android.view.animation.LinearInterpolator());
        anim.addUpdateListener(a -> {
            float raw = (float) a.getAnimatedValue();
            float s = spring(raw);
            float scale = 1f + (toScale - 1f) * s;
            float wob = dropletWobble(raw);
            target.setScaleX(scale * (1f + wob * 0.7f));
            target.setScaleY(scale * (1f - wob * 0.5f));
            target.setAlpha(clamp01(1f - raw * raw * 1.15f));
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean done;

            private void finish() {
                if (done) return;
                done = true;
                RUNNING.remove(target);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                boolean wasDone = done;
                finish();
                try {
                    target.setScaleX(toScale);
                    target.setScaleY(toScale);
                    target.setAlpha(0f);
                } catch (Throwable ignored) {
                }
                if (!wasDone && endAction != null) endAction.run();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                finish();
            }
        });
        RUNNING.put(target, anim);
        anim.start();
    }

    /** 取消目标上正在进行的形变动画并恢复裁剪状态。 */
    public static void cancel(View target) {
        if (target == null) return;
        ValueAnimator a = RUNNING.remove(target);
        if (a != null) {
            try {
                a.cancel();
            } catch (Throwable ignored) {
            }
        }
    }

    private static float targetRadiusPx(View target) {
        if (target instanceof GlassSurface) {
            return ((GlassSurface) target).cornerRadiusPx();
        }
        return Ui.dp(target.getContext(), 24f);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float smooth(float t) {
        t = clamp01(t);
        return t * t * (3f - 2f * t);
    }

    /**
     * 水滴形状进度：展开时前段快速铺开、后段缓缓落定（easeOutCubic）；
     * 关闭时先缓后急再稳稳收住（smoothstep），像水滴被吸回去。
     */
    static float dropletShape(float raw, boolean opening) {
        float t = clamp01(raw);
        if (!opening) return t * t * (3f - 2f * t);
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    /**
     * 展开 / 收回过程中的轻微鼓胀量（0 起、中段最大、结束时归零），
     * 叠加一个反向的尾声余震，让水滴落定时有“Q 弹”的二次起伏。
     */
    static float dropletSwell(float raw) {
        float t = clamp01(raw);
        return (float) (Math.sin(Math.PI * t) * SWELL
                + Math.sin(3.0 * Math.PI * t) * (1.0 - t) * WOBBLE);
    }

    /**
     * 水滴轮廓的圆角：t 从 0（来源按钮）到 1（完整目标）的过程中，
     * 先在很短时间内把圆角拉到当前短边的一半（圆 / 胶囊，像水滴的表面张力），
     * 一直保持到 {@link #ROUND_HOLD}，之后才平滑收敛到面板自身的圆角。
     *
     * @param width  当前轮廓宽度
     * @param height 当前轮廓高度
     */
    public static float dropletRadiusAt(float originRadius, float targetRadius,
                                        float width, float height, float t) {
        t = clamp01(t);
        float drop = Math.max(0f, Math.min(width, height) / 2f);
        float start = lerp(originRadius, drop, smooth(clamp01(t / 0.30f)));
        float toTarget = smooth(clamp01((t - ROUND_HOLD) / (1f - ROUND_HOLD)));
        return lerp(start, targetRadius, toTarget);
    }

    /** 可每帧修改矩形与圆角的轮廓。 */
    private static final class ShapeOutline extends ViewOutlineProvider {
        private float l, t, r, b, radius;

        void set(float l, float t, float r, float b, float radius) {
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
            this.radius = radius;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            int il = Math.round(l), it = Math.round(t), ir = Math.round(r), ib = Math.round(b);
            if (ir - il < 1 || ib - it < 1) {
                outline.setEmpty();
                return;
            }
            outline.setRoundRect(il, it, ir, ib, Math.max(0f, radius));
        }
    }

    /**
     * 让最近点击的按钮 / 任意视图做一次「按压形变」：按下时横向微缩、纵向压扁，
     * 松手时以轻微回弹恢复。用于非玻璃按钮的普通可点击控件。
     */
    public static void press(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.animate().scaleX(0.93f).scaleY(0.88f).setDuration(90)
                .setInterpolator(new DecelerateInterpolator(1.4f))
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(330)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start())
                .start();
    }
}
