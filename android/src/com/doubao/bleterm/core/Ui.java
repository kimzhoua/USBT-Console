package com.doubao.bleterm.core;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 界面基础件：圆角、水波纹、文字、图标按钮，两个页面共用一套，保证风格一致 */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable box(Context c, int color, float radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeColor != 0) d.setStroke(Math.max(1, dp(c, 1)), strokeColor);
        return d;
    }

    public static GradientDrawable box(Context c, int color, float radiusDp) {
        return box(c, color, radiusDp, 0);
    }

    /** 圆角 + 水波纹反馈；bg 传 0 就只有波纹 */
    public static Drawable tap(Context c, Palette p, int bg, float radiusDp, int strokeColor) {
        GradientDrawable content = box(c, bg, radiusDp, strokeColor);
        GradientDrawable mask = box(c, 0xFFFFFFFF, radiusDp, 0);
        return new RippleDrawable(ColorStateList.valueOf(p.ripple), content, mask);
    }

    public static Drawable tap(Context c, Palette p, int bg, float radiusDp) {
        return tap(c, p, bg, radiusDp, 0);
    }

    /** 老式的按下变色，用在不能用水波纹的地方（比如自动滚动列表里的行） */
    public static Drawable press(Context c, Palette p, int bg, int pressColor, float radiusDp) {
        StateListDrawable sd = new StateListDrawable();
        GradientDrawable pr = box(c, pressColor, radiusDp, 0);
        GradientDrawable nm = box(c, bg, radiusDp, 0);
        sd.addState(new int[]{android.R.attr.state_pressed}, pr);
        sd.addState(new int[]{}, nm);
        return sd;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView mono(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = text(c, s, sp, color, bold);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    /** 图标按钮：圆形/方形底 + 居中自绘图标 */
    public static FrameLayout iconButton(Context c, Palette p, String icon, int iconColor,
                                         int bg, float sizeDp, float iconDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(tap(c, p, bg, sizeDp));
        IconView iv = new IconView(c, icon, iconColor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(c, iconDp), dp(c, iconDp));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setClickable(true);
        return f;
    }

    /** 小圆点（连接状态） */
    public static View dot(Context c, int color, int sizeDp) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        v.setBackground(d);
        return v;
    }

    /** 胶囊标签 */
    public static TextView chip(Context c, Palette p, String s, int textColor, int bg,
                                float hDp, float textSp) {
        TextView t = text(c, s, textSp, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 10), 0, dp(c, 10), 0);
        t.setBackground(tap(c, p, bg, hDp / 2f));
        t.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, hDp)));
        return t;
    }

    /** 一条极淡的分隔线 */
    public static LinearLayout.LayoutParams dividerParams(Context c) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
    }
}
