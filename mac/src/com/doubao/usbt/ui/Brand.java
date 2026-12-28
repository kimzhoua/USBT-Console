package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;

/** 应用标识：圆角渐变方块 + 终端提示符，右侧标题与副标题。 */
public class Brand extends JComponent {

    private final String title;
    private final String subtitle;

    public Brand(String title, String subtitle) {
        this.title = title;
        this.subtitle = subtitle;
        setOpaque(false);
        setPreferredSize(new Dimension(220, 40));
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics tf = getFontMetrics(Ui.sansBold(15));
        FontMetrics sf = getFontMetrics(Ui.sans(11));
        int w = 34 + 10 + Math.max(tf.stringWidth(title), sf.stringWidth(subtitle));
        return new Dimension(w, 38);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int h = getHeight();

        // logo
        double s = 30;
        double x = 0, y = (h - s) / 2.0;
        Graphics2D lg = Ui.quality(g);
        lg.setPaint(new GradientPaint((float) x, (float) y, new Color(0x5B9BFF),
                (float) (x + s), (float) (y + s), new Color(0x2E5BE0)));
        lg.fill(Ui.round(x, y, s, s, 9));
        lg.dispose();
        Ui.stroke(g, x, y, s, s, 9, new Color(255, 255, 255, 40), 1f);
        // 提示符 ›_
        Font mf = Ui.monoBold(15);
        g.setFont(mf);
        g.setColor(Color.WHITE);
        FontMetrics fm = g.getFontMetrics();
        g.drawString("›", (float) (x + 7), (float) (y + s / 2 + fm.getAscent() / 2.0 - 1));
        g.setColor(new Color(255, 255, 255, 190));
        g.fill(new java.awt.geom.Rectangle2D.Double(x + 15, y + s / 2 + 4, 8, 2));

        // 标题 / 副标题
        g.setFont(Ui.sansBold(15));
        FontMetrics t = g.getFontMetrics();
        g.setColor(Ui.TEXT);
        g.drawString(title, (float) (x + s + 10), (float) (h / 2.0 - 1));
        g.setFont(Ui.sans(11));
        g.setColor(Ui.FAINT);
        g.drawString(subtitle, (float) (x + s + 10), (float) (h / 2.0 + t.getAscent() - 4));
        g.dispose();
    }
}
