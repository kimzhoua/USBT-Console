package com.doubao.usbt;

import javax.swing.*;
import java.awt.*;

/** 配色与通用小控件。 */
public final class Ui {

    public static final Color BG = new Color(0x0F172A);
    public static final Color CARD = new Color(0x1E293B);
    public static final Color CARD2 = new Color(0x334155);
    public static final Color ACCENT = new Color(0x3B82F6);
    public static final Color ACCENT_SOFT = new Color(0x1E3A5F);
    public static final Color TEXT = new Color(0xE2E8F0);
    public static final Color SUB = new Color(0x94A3B8);
    public static final Color TERM_BG = new Color(0x0B1220);
    public static final Color TERM_FG = new Color(0xE2E8F0);
    public static final Color DANGER = new Color(0xEF4444);

    private Ui() {}

    public static Font mono(int size) {
        String[] names = {"Menlo", "SF Mono", "Monaco", "Consolas", "Courier New"};
        for (String n : names) {
            if (n != null && GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames().length > 0) {
                return new Font(n, Font.PLAIN, size);
            }
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    public static Font sans(int size) {
        return new Font(Font.SANS_SERIF, Font.PLAIN, size);
    }

    public static JButton button(String text, Color fg) {
        JButton b = new JButton(text);
        b.setFont(sans(13));
        b.setForeground(fg);
        b.setBackground(CARD2);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setOpaque(true);
        return b;
    }

    public static JButton accentButton(String text) {
        JButton b = button(text, Color.WHITE);
        b.setBackground(ACCENT);
        return b;
    }

    public static JLabel label(String text, int size, Color fg) {
        JLabel l = new JLabel(text);
        l.setFont(sans(size));
        l.setForeground(fg);
        return l;
    }

    public static JTextField field(String text, int size) {
        JTextField f = new JTextField(text);
        f.setFont(mono(size));
        f.setForeground(TEXT);
        f.setBackground(TERM_BG);
        f.setCaretColor(TEXT);
        f.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return f;
    }

    public static void styleDialog(JDialog d) {
        d.getContentPane().setBackground(BG);
        d.getRootPane().setBackground(BG);
    }
}
