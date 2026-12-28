package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;

/** 小标签胶囊：用于显示编码 / 结尾符 / 校验等状态。 */
public class Chip extends JComponent {

    private String text;
    private Color fg;
    private Color bg;
    private Color stroke;
    private int height = 22;

    public Chip(String text) {
        this(text, Ui.SUB, new Color(0x18202E), Ui.LINE);
    }

    public Chip(String text, Color fg, Color bg, Color stroke) {
        this.text = text;
        this.fg = fg;
        this.bg = bg;
        this.stroke = stroke;
        setOpaque(false);
    }

    public Chip height(int h) {
        this.height = h;
        return this;
    }

    public void setText(String t) {
        this.text = t;
        revalidate();
        repaint();
    }

    public void tint(Color fg, Color bg, Color stroke) {
        this.fg = fg;
        this.bg = bg;
        this.stroke = stroke;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        Font f = Ui.sans(11);
        int w = getFontMetrics(f).stringWidth(text == null ? "" : text) + 18;
        return new Dimension(Math.max(24, w), height);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        Ui.fill(g, 0, 0, w, h, h, bg);
        if (stroke != null) Ui.stroke(g, 0, 0, w, h, h, stroke, 1f);
        Font f = Ui.sans(11);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(fg);
        g.drawString(text == null ? "" : text, (float) ((w - fm.stringWidth(text == null ? "" : text)) / 2.0),
                (float) (h / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));
        g.dispose();
    }
}
