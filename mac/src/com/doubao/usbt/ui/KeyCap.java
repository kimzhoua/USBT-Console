package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import java.awt.*;

/**
 * 底部软键盘上的按键：键帽压在一条露出的底座上，按下去会往下沉一点点。
 * 文字键是横的长圆角，方向键是 22px 的方键，四向拼成一个十字键盘区。
 */
public class KeyCap extends Btn {

    private final boolean square;

    public KeyCap(String text) {
        this(text, false);
    }

    public KeyCap(String text, boolean square) {
        super(text, Variant.SOFT);
        this.square = square;
        height(square ? 22 : 30).radius(square ? 6 : 8).mono();
        setToolTipText(tip(text));
    }

    private static String tip(String k) {
        switch (k) {
            case "Tab": return "发送 Tab (0x09)";
            case "Esc": return "发送 Esc (0x1B)";
            case "Ctrl": return "点按后按下一个字母即发控制字符，也可直接按键盘 Ctrl+字母";
            case "↑": return "发送 ↑ (ESC[A)";
            case "↓": return "发送 ↓ (ESC[B)";
            case "←": return "发送 ← (ESC[D)";
            case "→": return "发送 → (ESC[C)";
            case "⏎": return "发送当前结尾符";
            case "⌫": return "发送退格 (0x08)";
            default: return null;
        }
    }

    /** ↵ / ⌫ 不用字体里的符号（不同机器缺字会变豆腐块），改画矢量图标。 */
    private Icons.Kind glyphIcon() {
        String t = getText() == null ? "" : getText();
        if ("⏎".equals(t)) return Icons.Kind.ENTER;
        if ("⌫".equals(t)) return Icons.Kind.BACK;
        return null;
    }

    private static boolean symbolKey(String t) {
        return "↑".equals(t) || "↓".equals(t) || "←".equals(t) || "→".equals(t)
                || "⏎".equals(t) || "⌫".equals(t);
    }

    private Font keyFont() {
        String t = getText() == null ? "" : getText();
        return symbolKey(t) ? Ui.sans(square ? 13 : 14) : Ui.mono(square ? 11 : 12);
    }

    @Override
    public Dimension getPreferredSize() {
        if (square) return new Dimension(24, 22);
        if (glyphIcon() != null) return new Dimension(36, 30);
        String t = getText() == null ? "" : getText();
        int w = getFontMetrics(keyFont()).stringWidth(t) + 24;
        return new Dimension(Math.max(w, 38), 30);
    }

    private static Color mix(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        boolean lightSurface = Ui.isLight() || Ui.isGlass();
        boolean on = isEnabled();
        double r = Math.min(radius, h / 2.0);

        Color capTop, capBot, seat, edge, fg;
        if (active) {
            capTop = Ui.ACCENT_HOVER;
            capBot = Ui.ACCENT;
            seat = Ui.ACCENT_DEEP;
            edge = Ui.ACCENT_DEEP;
            fg = Color.WHITE;
        } else {
            capTop = lightSurface ? new Color(0xFDFEFF) : mix(Ui.CARD3, Color.WHITE, 0.06);
            capBot = lightSurface ? new Color(0xEEF3FB) : Ui.CARD2;
            seat = lightSurface ? new Color(0xC3D2E6) : new Color(0x0A1018);
            edge = lightSurface ? new Color(0xD6E0EF) : Ui.LINE;
            fg = Ui.TEXT;
            if (hover) {
                capTop = lightSurface ? new Color(0xF6FAFF) : mix(Ui.CARD3, Color.WHITE, 0.16);
                capBot = lightSurface ? new Color(0xE3EEFD) : mix(Ui.CARD2, Color.WHITE, 0.08);
                edge = lightSurface ? new Color(0xAFC6EC) : Ui.ACCENT_DEEP;
            }
        }
        if (!on) fg = Ui.FAINT;

        // 底座：键帽下面露出的一条深色，做出按键的厚度
        double seatH = pressed ? 1.2 : 2.6;
        g.setColor(seat);
        g.fill(Ui.round(0.5, 0.5, w - 1, h - 1, r));

        // 键帽
        double oy = pressed ? seatH * 0.8 : 0;
        double capH = h - 1.5 - seatH;
        g.setPaint(new GradientPaint(0, (float) oy, capTop, 0, (float) (oy + capH), capBot));
        g.fill(Ui.round(0.5, oy + 0.5, w - 1, capH, r));

        // 顶部亮线 + 描边
        if (capH > 6) {
            g.setColor(lightSurface ? new Color(255, 255, 255, 210) : new Color(255, 255, 255, 22));
            g.setStroke(new BasicStroke(1f));
            g.draw(new java.awt.geom.Line2D.Double(r * 0.85, oy + 1.2, w - r * 0.85, oy + 1.2));
        }
        g.setColor(on ? edge : new Color(edge.getRed(), edge.getGreen(), edge.getBlue(), 130));
        g.setStroke(new BasicStroke(1f));
        g.draw(Ui.round(0.5, oy + 0.5, w - 1, capH, r));

        // 字 / 图标
        Icons.Kind gi = glyphIcon();
        if (gi != null) {
            double s = square ? 12 : 15;
            Icons.draw(g, gi, (w - s) / 2.0, oy + (capH - s) / 2.0, s, fg);
            g.dispose();
            return;
        }
        Font f = keyFont();
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        String t = getText() == null ? "" : getText();
        int tw = fm.stringWidth(t);
        g.setColor(fg);
        float ty = (float) (oy + capH / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0);
        g.drawString(t, (float) ((w - tw) / 2.0), ty);
        g.dispose();
    }
}
