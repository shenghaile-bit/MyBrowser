package com.mybrowser.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.mybrowser.R;
import com.mybrowser.core.MonetEngine;
import com.mybrowser.core.MonetPalette;
import com.mybrowser.core.ThemeManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 液态玻璃分段选择：整条是玻璃胶囊，选中项下方有一枚滑动的玻璃指示片（带轻微回弹）。
 */
public class GlassTabs extends GlassSurface {

    public interface Listener {
        void onSelect(int index);
    }

    private final List<TextView> tabs = new ArrayList<>();
    private final LinearLayout row;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int selected;
    private float pos;
    /** 切换过程中指示片的横向拉伸量（0~1），滑动时像液体被拉长再回弹。 */
    private float stretch;
    private ValueAnimator anim;
    private Listener listener;

    public GlassTabs(Context c) {
        super(c);
        setClickable(true);
        setForceEmbedded(true);
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void addTab(TextView tv) {
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        tabs.add(tv);
        row.addView(tv);
    }

    public void setSelectedIndex(int index) {
        if (tabs.isEmpty()) return;
        selected = Math.max(0, Math.min(tabs.size() - 1, index));
        if (anim != null) anim.cancel();
        pos = selected;
        stretch = 0f;
        refreshTextColors();
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return super.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP && !tabs.isEmpty()) {
            performClick();
            float seg = getWidth() / (float) tabs.size();
            int idx = Math.max(0, Math.min(tabs.size() - 1, (int) (e.getX() / Math.max(1f, seg))));
            select(idx);
            return true;
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void select(int idx) {
        if (idx == selected) return;
        selected = idx;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, selected);
        anim.setDuration(340);
        anim.setInterpolator(new DecelerateInterpolator(1.4f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            float f = a.getAnimatedFraction();
            stretch = (float) Math.sin(Math.PI * Math.max(0f, Math.min(1f, f))) * 0.12f;
            invalidate();
        });
        anim.start();
        refreshTextColors();
        if (listener != null) listener.onSelect(selected);
    }

    private void refreshTextColors() {
        MonetPalette p = ThemeManager.get(getContext()).palette();
        for (int i = 0; i < tabs.size(); i++) {
            TextView tv = tabs.get(i);
            boolean sel = i == selected;
            int role = sel ? Ui.ROLE_ACCENT : Ui.ROLE_MUTED;
            tv.setTag(R.id.tag_role, role);
            tv.setTextColor(Ui.colorFor(role, p));
            tv.getPaint().setFakeBoldText(sel);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        }
    }

    @Override
    protected void onThemeApplied() {
        refreshTextColors();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (tabs.isEmpty() || getWidth() <= 0) return;
        MonetPalette p = ThemeManager.get(getContext()).palette();
        float pad = Ui.dp(getContext(), 4);
        float seg = (getWidth() - 2 * pad) / tabs.size();
        float x = pad + pos * seg;
        float inset = Ui.dp(getContext(), 3);
        float grow = stretch * seg; // 滑动途中两头被拉长，到达后回弹收拢
        float l = Math.max(pad, x + inset - grow / 2f);
        float r = Math.min(getWidth() - pad, x + seg - inset + grow / 2f);
        if (r - l < 2f) r = l + 2f;
        rect.set(l, inset, r, getHeight() - inset);
        float rr = rect.height() / 2f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MonetEngine.withAlpha(p.primary, p.dark ? 0.30f : 0.20f));
        canvas.drawRoundRect(rect, rr, rr, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(getContext(), 1f));
        paint.setColor(MonetEngine.withAlpha(p.primary, 0.55f));
        canvas.drawRoundRect(rect, rr, rr, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
