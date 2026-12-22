package com.doubao.bleterm.core;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** 自绘图标：给个名字和颜色就行 */
public class IconView extends View {

    private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String name;

    public IconView(Context c, String name, int color) {
        super(c);
        this.name = name;
        pt.setColor(color);
    }

    public IconView name(String n) {
        this.name = n;
        invalidate();
        return this;
    }

    public IconView color(int c) {
        pt.setColor(c);
        invalidate();
        return this;
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        float s = Math.min(w, h);
        if (s <= 0 || name == null) return;
        cv.save();
        cv.translate((w - s) / 2f, (h - s) / 2f);
        cv.scale(s / 24f, s / 24f);
        Icons.draw(cv, name, pt);
        cv.restore();
    }
}
