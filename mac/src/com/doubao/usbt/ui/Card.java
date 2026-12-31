package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;

/** 圆角卡片容器：填充 + 1px 描边 + 顶部一道极细的高光，做出“浮起”的层次。 */
public class Card extends JPanel {

    private Color fill = Ui.CARD;
    private Color border = Ui.LINE;
    private int radius = 12;
    private boolean highlight = true;

    public Card() {
        this(new BorderLayout());
    }

    public Card(LayoutManager lm) {
        super(lm);
        setOpaque(false);
    }

    public Card fill(Color c) {
        this.fill = c;
        return this;
    }

    public Card border(Color c) {
        this.border = c;
        return this;
    }

    public Card radius(int r) {
        this.radius = r;
        return this;
    }

    public Card highlight(boolean on) {
        this.highlight = on;
        return this;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        if (Ui.isGlass()) {
            paintGlass(g, w, h);
            g.dispose();
            return;
        }
        if (fill != null && fill.getAlpha() > 0) {
            Ui.fillGradient(g, 0, 0, w, h, radius,
                    blend(fill, Color.WHITE, 0.028), fill, true);
            if (highlight && h > 2) {
                Graphics2D g2 = Ui.quality(g);
                g2.setColor(new Color(255, 255, 255, 16));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new java.awt.geom.Line2D.Double(radius * 0.7, 0.5, w - radius * 0.7, 0.5));
                g2.dispose();
            }
        }
        if (border != null) {
            Ui.stroke(g, 0, 0, w, h, radius, border, 1f);
        }
        g.dispose();
    }

    /** 玻璃卡片：半透明白主体 + 左上斜向高光 + 双线描边（外亮内暗）+ 底部内阴影，模拟毛玻璃的厚度与反光。 */
    private void paintGlass(Graphics2D g, int w, int h) {
        if (w <= 1 || h <= 1) return;
        double r = radius;
        java.awt.Shape body = Ui.round(0.5, 0.5, w - 1, h - 1, r);

        // 主体：比背景稍亮的半透明白，透出窗口底的彩色柔光
        g.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 232), 0, h, new Color(255, 255, 255, 198)));
        g.fill(body);

        // 左上到右下的斜向高光
        g.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 130),
                (float) (w * 0.62), (float) (h * 0.68), new Color(255, 255, 255, 0)));
        g.fill(body);

        // 顶部一道更亮的反射（玻璃边缘的菲涅耳感）
        if (h > 4) {
            g.setColor(new Color(255, 255, 255, 190));
            g.setStroke(new BasicStroke(1f));
            g.draw(new java.awt.geom.Line2D.Double(r * 0.8, 1.6, w - r * 0.8, 1.6));
        }

        // 描边：外圈偏白（受光边），内圈偏冷蓝（漫反射）
        Ui.stroke(g, 0, 0, w, h, r, new Color(255, 255, 255, 236), 1.1f);
        Ui.stroke(g, 1.2, 1.2, w - 2.4, h - 2.4, Math.max(2, r - 1), new Color(148, 180, 220, 46), 1f);

        // 底部内阴影，压出厚度
        g.setPaint(new GradientPaint(0, (float) (h * 0.62), new Color(24, 46, 82, 0),
                0, h, new Color(24, 46, 82, 26)));
        g.fill(body);
    }

    private static Color blend(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
