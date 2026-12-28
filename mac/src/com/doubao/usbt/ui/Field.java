package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** 圆角输入框：自绘背景与描边，带占位文字；内边距与高度由构造参数决定。 */
public class Field extends JTextField {

    private String placeholder;
    private int radius = 9;
    private boolean hover;

    public Field(String placeholder, Font font, int height) {
        this.placeholder = placeholder;
        setFont(font);
        setForeground(Ui.TEXT);
        setCaretColor(Ui.ACCENT);
        setSelectionColor(new Color(0x2C4B80));
        setSelectedTextColor(Color.WHITE);
        setOpaque(false);
        setPreferredSize(new Dimension(120, height));
        setBorder(new EmptyBorder(vpad(height), 12, 0, 12));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
        });
    }

    private int vpad(int height) {
        int fh = getFontMetrics(getFont()).getHeight();
        return Math.max(3, (height - fh) / 2);
    }

    public void setPlaceholder(String p) {
        this.placeholder = p;
        repaint();
    }

    public void setRadius(int r) {
        this.radius = r;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        boolean focus = hasFocus();
        Color fill = focus ? Ui.CARD2 : (hover ? Ui.CARD2 : new Color(0x121A26));
        Ui.fill(g, 0.5, 0.5, w - 1, h - 1, radius, fill);
        Ui.stroke(g, 0.5, 0.5, w - 1, h - 1, radius,
                focus ? new Color(0x4C8DFF) : (hover ? Ui.LINE.brighter() : Ui.LINE), 1f);
        g.dispose();

        super.paintComponent(g0);

        if (getText().isEmpty() && placeholder != null) {
            Graphics2D p = Ui.quality(g0);
            p.setFont(getFont());
            p.setColor(Ui.FAINT);
            Insets in = getInsets();
            FontMetrics fm = p.getFontMetrics();
            p.drawString(placeholder, in.left, in.top + fm.getAscent());
            p.dispose();
        }
    }
}
