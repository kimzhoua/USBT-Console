package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 自绘按钮：完全绕开 LAF 的原生绘制，Mac / Linux 上长相一致。
 * 变体：PRIMARY 主按钮（实心蓝）、GHOST 描边、SOFT 浅底、DANGER 危险、QUIET 纯文字。
 */
public class Btn extends JComponent {

    public enum Variant { PRIMARY, GHOST, SOFT, DANGER, QUIET }

    private String text;
    private Icons.Kind icon;
    private Variant variant;
    protected int height = 34;
    protected int radius = 9;
    protected int padX = 14;
    // 子类（如 KeyCap）需要按状态自绘，故用 protected
    protected boolean hover, pressed, active;
    private boolean bold, monoFont;
    private final List<ActionListener> listeners = new ArrayList<>();

    public Btn(String text, Icons.Kind icon, Variant variant) {
        this.text = text;
        this.icon = icon;
        this.variant = variant;
        setOpaque(false);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; pressed = false; repaint(); }
            @Override public void mousePressed(MouseEvent e) { if (isEnabled()) { pressed = true; repaint(); } }
            @Override public void mouseReleased(MouseEvent e) {
                boolean fire = pressed && contains(e.getPoint()) && isEnabled();
                pressed = false;
                repaint();
                if (fire) fire();
            }
        });
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("SPACE"), "fire");
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "fire");
        getActionMap().put("fire", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isEnabled()) fire();
            }
        });
    }

    public Btn(String text, Variant variant) {
        this(text, null, variant);
    }

    public Btn(String text, Icons.Kind icon) {
        this(text, icon, Variant.GHOST);
    }

    public Btn height(int h) { this.height = h; return this; }

    public Btn radius(int r) { this.radius = r; return this; }

    public Btn padX(int p) { this.padX = p; return this; }

    public Btn bold() { this.bold = true; return this; }

    public Btn mono() { this.monoFont = true; return this; }

    /** 保持按下的视觉状态（例如 Ctrl 键锁定）。 */
    public Btn active(boolean on) {
        this.active = on;
        repaint();
        return this;
    }

    public void setText(String t) {
        this.text = t;
        revalidate();
        repaint();
    }

    public String getText() {
        return text;
    }

    public void setIcon(Icons.Kind k) {
        this.icon = k;
        repaint();
    }

    public void setVariant(Variant v) {
        this.variant = v;
        repaint();
    }

    public void addActionListener(ActionListener l) {
        listeners.add(l);
    }

    private void fire() {
        ActionEvent e = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, text == null ? "" : text);
        for (ActionListener l : new ArrayList<>(listeners)) l.actionPerformed(e);
    }

    @Override
    public Dimension getPreferredSize() {
        Font f = font();
        FontMetrics fm = getFontMetrics(f);
        int w = 0;
        if (icon != null) w += 16 + (text == null || text.isEmpty() ? 0 : 7);
        if (text != null && !text.isEmpty()) w += fm.stringWidth(text);
        w += padX * 2;
        return new Dimension(Math.max(w, height), height);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    private Font font() {
        int size = Math.max(11, height / 3 + 2);
        if (monoFont) return Ui.mono(size);
        return bold ? Ui.sansBold(size) : Ui.sans(size);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        double r = radius;
        boolean on = isEnabled();
        Color fill, border = null, fg;

        switch (variant) {
            case PRIMARY:
                fill = active ? Ui.ACCENT_DEEP : (pressed ? Ui.ACCENT_DEEP : (hover ? Ui.ACCENT_HOVER : Ui.ACCENT));
                fg = Color.WHITE;
                break;
            case DANGER:
                if (Ui.isLight() || Ui.isGlass()) {
                    // 浅色/玻璃主题下用淡红底深红字，别把整块压成深红
                    fill = pressed ? new Color(0xF7C0C4) : (hover ? new Color(0xFBD3D6) : new Color(0xFCE4E5));
                    border = new Color(0xF0A6AC);
                    fg = new Color(0xB0242F);
                } else {
                    fill = pressed ? new Color(0x8E2A33) : (hover ? new Color(0x7A2530) : new Color(0x5E1D26));
                    border = new Color(0x8C313B);
                    fg = new Color(0xFFC9CD);
                }
                break;
            case SOFT:
                fill = active ? Ui.ACCENT_SOFT : (hover ? Ui.CARD3 : Ui.CARD2);
                border = active ? Ui.ACCENT : Ui.LINE;
                fg = active ? Ui.ACCENT : Ui.TEXT;
                break;
            case QUIET:
                fill = hover ? Ui.CARD2 : new Color(0, 0, 0, 0);
                fg = hover ? Ui.TEXT : Ui.SUB;
                break;
            case GHOST:
            default:
                fill = active ? Ui.ACCENT_SOFT : (hover ? Ui.CARD3 : Ui.CARD2);
                border = active ? Ui.ACCENT : Ui.LINE;
                fg = active ? Ui.ACCENT : Ui.TEXT;
                break;
        }

        if (!on) {
            fill = new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), 90);
            fg = Ui.FAINT;
        }

        // 轻微下沉：按下时整体下移 1px
        double oy = pressed ? 1 : 0;
        if (fill.getAlpha() > 0) {
            if (variant == Variant.PRIMARY) {
                Ui.fillGradient(g, 0, oy, w, h, r, fill.brighter(), fill, true);
            } else {
                Ui.fill(g, 0, oy, w, h, r, fill);
            }
        }
        if (border != null) {
            Ui.stroke(g, 0, oy, w, h, r, on ? border : new Color(border.getRed(), border.getGreen(), border.getBlue(), 110), 1f);
        }
        if (hasFocus() && on) {
            Ui.stroke(g, 0, oy, w, h, r, Ui.ACCENT_HOVER, 1.6f);
        }

        // 内容
        Font f = font();
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        int tw = (text == null || text.isEmpty()) ? 0 : fm.stringWidth(text);
        int iw = icon == null ? 0 : 16;
        int gap = (iw > 0 && tw > 0) ? 7 : 0;
        int total = iw + gap + tw;
        double x = (w - total) / 2.0;
        double cy = h / 2.0 + oy;

        if (icon != null) {
            Icons.draw(g, icon, x, cy - 8, 16, fg);
            x += iw + gap;
        }
        if (tw > 0) {
            g.setColor(fg);
            g.drawString(text, (float) x, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
        g.dispose();
    }
}
