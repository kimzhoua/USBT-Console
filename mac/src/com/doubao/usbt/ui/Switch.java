package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** iOS 风格开关：带 90ms 缓动，点按整块可切换。 */
public class Switch extends JComponent {

    private boolean selected;
    private boolean hover;
    private float anim;
    private Timer timer;
    private final List<Consumer<Boolean>> listeners = new ArrayList<>();

    public Switch(boolean initial) {
        this.selected = initial;
        this.anim = initial ? 1f : 0f;
        setOpaque(false);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(44, 24));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) toggle();
            }
        });
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("SPACE"), "toggle");
        getActionMap().put("toggle", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { toggle(); }
        });
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean v) {
        if (selected == v) return;
        selected = v;
        animate();
        repaint();
    }

    public void onChange(Consumer<Boolean> c) {
        listeners.add(c);
    }

    private void toggle() {
        selected = !selected;
        animate();
        for (Consumer<Boolean> c : listeners) c.accept(selected);
        repaint();
    }

    private void animate() {
        if (timer != null && timer.isRunning()) timer.stop();
        final float target = selected ? 1f : 0f;
        timer = new Timer(12, null);
        timer.addActionListener(e -> {
            float d = target - anim;
            if (Math.abs(d) < 0.06f) {
                anim = target;
                timer.stop();
            } else {
                anim += d * 0.28f;
            }
            repaint();
        });
        timer.start();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(44, 24);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int h = getHeight(), w = getWidth();
        int trackH = 22, trackW = 40;
        double y = (h - trackH) / 2.0;
        double x = w - trackW;

        Color off = hover ? new Color(0x39465C) : new Color(0x303C50);
        Color on1 = Ui.ACCENT.brighter(), on2 = Ui.ACCENT_DEEP;
        Color track = blend(off, on2, anim);
        Ui.fill(g, x, y, trackW, trackH, trackH, track);
        if (anim > 0.02f) {
            Graphics2D gg = Ui.quality(g);
            gg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, anim)));
            gg.setPaint(new GradientPaint((float) x, (float) y, on1, (float) x, (float) (y + trackH), on2));
            gg.fill(Ui.round(x, y, trackW, trackH, trackH));
            gg.dispose();
        }
        // 描边
        Ui.stroke(g, x, y, trackW, trackH, trackH, new Color(0, 0, 0, 60), 1f);

        // 小球
        double knob = trackH - 4;
        double kx = x + 2 + anim * (trackW - knob - 4);
        Graphics2D kg = Ui.quality(g);
        kg.setColor(new Color(0, 0, 0, 55));
        kg.fill(new Ellipse2D.Double(kx, y + 3, knob, knob));
        kg.setColor(Color.WHITE);
        kg.fill(new Ellipse2D.Double(kx, y + 2, knob, knob));
        kg.dispose();

        if (hasFocus()) {
            Ui.stroke(g, x - 1, y - 1, trackW + 2, trackH + 2, trackH, new Color(0x4C8DFF), 1.2f);
        }
        g.dispose();
    }

    private static Color blend(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
