package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** 状态胶囊：一个呼吸的小圆点 + 文字，未连接时灰、已连接时绿、异常时红。 */
public class Pill extends JComponent {

    private String text = "未连接";
    private Color color = Ui.FAINT;
    private boolean live;
    private float phase;
    private Runnable onClick;

    public Pill(String text) {
        this.text = text;
        setOpaque(false);
    }

    /** 点击回调：已连接状态下点胶囊即可触发（如断开连接）。 */
    public void setOnClick(Runnable r) {
        onClick = r;
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (onClick != null && SwingUtilities.isLeftMouseButton(e)) onClick.run();
            }
            @Override public void mouseEntered(MouseEvent e) {
                setCursor(onClick != null && live ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            }
            @Override public void mouseExited(MouseEvent e) {
                setCursor(Cursor.getDefaultCursor());
            }
        });
    }

    public void set(String text, Color color, boolean live) {
        this.text = text;
        this.color = color;
        this.live = live;
        if (live) startPulse();
        else stopPulse();
        if (onClick != null) setCursor(live ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
        revalidate();
        repaint();
    }

    private Timer pulse;

    private void startPulse() {
        if (pulse != null) return;
        pulse = new Timer(40, e -> {
            phase += 0.12f;
            if (phase > 6.28f) phase -= 6.28f;
            repaint();
        });
        pulse.start();
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.stop();
            pulse = null;
        }
        phase = 0;
    }

    @Override
    public Dimension getPreferredSize() {
        Font f = Ui.sans(12);
        int w = getFontMetrics(f).stringWidth(text) + 30;
        return new Dimension(w, 26);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        Ui.fill(g, 0, 0, w, h, h, new Color(color.getRed(), color.getGreen(), color.getBlue(), 26));
        Ui.stroke(g, 0, 0, w, h, h, new Color(color.getRed(), color.getGreen(), color.getBlue(), 70), 1f);

        double cy = h / 2.0;
        if (live) {
            float a = (float) ((Math.sin(phase) + 1) / 2);
            int alpha = (int) (40 + 70 * a);
            Graphics2D gg = Ui.quality(g);
            gg.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha));
            double d = 12 + 4 * a;
            gg.fill(new java.awt.geom.Ellipse2D.Double(11 - d / 2, cy - d / 2, d, d));
            gg.dispose();
        }
        g.setColor(color);
        g.fill(new java.awt.geom.Ellipse2D.Double(9, cy - 3, 6, 6));

        Font f = Ui.sans(12);
        g.setFont(f);
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, 21, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        g.dispose();
    }
}
