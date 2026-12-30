package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 圆角密码输入框，观感与 {@link Field} 一致。 */
public class PassField extends JPasswordField {

    private String placeholder;
    private final int radius = 9;

    public PassField(String placeholder, Font font, int height) {
        this.placeholder = placeholder;
        setFont(font);
        setForeground(Ui.TEXT);
        setCaretColor(Ui.ACCENT);
        setSelectionColor(Ui.SELECTION);
        setSelectedTextColor(Color.WHITE);
        setOpaque(false);
        setPreferredSize(new Dimension(120, height));
        int fh = getFontMetrics(font).getHeight();
        setBorder(new EmptyBorder(Math.max(3, (height - fh) / 2), 12, 0, 12));
    }

    /** 明文 / 密文切换：on 时直接显示输入内容。 */
    public void setReveal(boolean on) {
        setEchoChar(on ? (char) 0 : '\u2022');
        repaint();
    }

    public boolean isRevealed() {
        return getEchoChar() == 0;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        boolean focus = hasFocus();
        Ui.fill(g, 0.5, 0.5, w - 1, h - 1, radius, focus ? Ui.CARD2 : Ui.FIELD_BG);
        Ui.stroke(g, 0.5, 0.5, w - 1, h - 1, radius, focus ? Ui.ACCENT : Ui.LINE, 1f);
        g.dispose();

        super.paintComponent(g0);

        if (getPassword().length == 0 && placeholder != null) {
            Graphics2D p = Ui.quality(g0);
            p.setFont(getFont());
            p.setColor(Ui.FAINT);
            Insets in = getInsets();
            p.drawString(placeholder, in.left, in.top + p.getFontMetrics().getAscent());
            p.dispose();
        }
    }
}
