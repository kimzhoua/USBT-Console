package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;

/** 轻量提示：在父窗口下方浮出一小块，1.6 秒后自动消失（不打断操作）。 */
public final class Toast {

    private Toast() {}

    public static void show(Window owner, String msg) {
        if (owner == null) return;
        JWindow w = new JWindow(owner);
        w.setBackground(new Color(0, 0, 0, 0));
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                int wd = getWidth(), ht = getHeight();
                Ui.fill(g, 0, 0, wd, ht, 10, new Color(0x1B2534));
                Ui.stroke(g, 0, 0, wd, ht, 10, Ui.LINE, 1f);
                Font f = Ui.sans(12);
                g.setFont(f);
                g.setColor(Ui.TEXT);
                FontMetrics fm = g.getFontMetrics();
                g.drawString(msg, 14, (float) (ht / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));
                g.dispose();
            }
        };
        c.setOpaque(false);
        int tw = c.getFontMetrics(Ui.sans(12)).stringWidth(msg) + 28;
        w.setSize(tw, 36);
        Point p = owner.getLocationOnScreen();
        w.setLocation(p.x + (owner.getWidth() - tw) / 2, p.y + owner.getHeight() - 70);
        w.setContentPane(c);
        w.setVisible(true);
        w.setAlwaysOnTop(true);
        Timer t = new Timer(1600, e -> w.dispose());
        t.setRepeats(false);
        t.start();
    }
}
