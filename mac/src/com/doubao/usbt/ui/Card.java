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

    private static Color blend(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
