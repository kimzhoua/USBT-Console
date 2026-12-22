package com.doubao.bleterm.core;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 小开关：滑动的圆钮，比「开/关」两个字直观 */
public class SwitchView extends View {

    public interface OnChange {
        void onChange(boolean on);
    }

    private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Palette p;
    private boolean on;
    private float k;
    private OnChange cb;

    public SwitchView(Context c, Palette p) {
        super(c);
        this.p = p;
    }

    public void setOn(boolean v, boolean animate) {
        on = v;
        if (!animate) {
            k = v ? 1f : 0f;
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(k, v ? 1f : 0f);
        a.setDuration(150);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator an) {
                k = (Float) an.getAnimatedValue();
                invalidate();
            }
        });
        a.start();
    }

    public boolean isOn() {
        return on;
    }

    public void setOnChange(OnChange c) {
        cb = c;
    }

    public void toggle() {
        setOn(!on, true);
        if (cb != null) cb.onChange(on);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;
        rf.set(0, 0, w, h);

        int track = on ? p.accent : p.field;
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(track);
        cv.drawRoundRect(rf, r, r, pt);

        if (!on) {
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeWidth(Math.max(1f, h * 0.045f));
            pt.setColor(p.stroke);
            rf.inset(pt.getStrokeWidth() / 2f, pt.getStrokeWidth() / 2f);
            cv.drawRoundRect(rf, r, r, pt);
        }

        float pad = h * 0.16f;
        float kr = r - pad;
        float cx = (r) + k * (w - 2 * r);
        pt.setStyle(Paint.Style.FILL);
        pt.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, h / 2f, kr, pt);
    }
}
