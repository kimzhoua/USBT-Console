package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/** 自绘下拉：外观与输入框同族，展开为深色菜单。 */
public class Drop<T> extends JComponent {

    private final List<T> items = new ArrayList<>();
    private int index = -1;
    private Function<T, String> labeler = String::valueOf;
    private Consumer<T> onChange;
    private String placeholder = "未选择";
    private Icons.Kind leading;
    private int height = 34;
    private final int radius = 9;
    private boolean hover;

    public Drop(String placeholder) {
        this.placeholder = placeholder;
        setOpaque(false);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
            @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && isEnabled()) open();
            }
        });
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("SPACE"), "open");
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "open");
        getActionMap().put("open", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { open(); }
        });
    }

    public Drop<T> height(int h) {
        this.height = h;
        setPreferredSize(new Dimension(getPreferredSize().width, h));
        return this;
    }

    public Drop<T> leading(Icons.Kind k) {
        this.leading = k;
        return this;
    }

    public Drop<T> labeler(Function<T, String> f) {
        this.labeler = f;
        return this;
    }

    public Drop<T> onChange(Consumer<T> c) {
        this.onChange = c;
        return this;
    }

    public void setItems(List<T> list) {
        T old = getSelected();
        items.clear();
        items.addAll(list);
        index = -1;
        if (old != null) {
            for (int i = 0; i < items.size(); i++) {
                if (Objects.equals(items.get(i), old)) {
                    index = i;
                    break;
                }
            }
        }
        if (index < 0 && !items.isEmpty()) index = 0;
        repaint();
    }

    public T getSelected() {
        return index >= 0 && index < items.size() ? items.get(index) : null;
    }

    public int getSelectedIndex() {
        return index;
    }

    public void setSelectedIndex(int i) {
        if (i < 0 || i >= items.size()) return;
        index = i;
        repaint();
        if (onChange != null) onChange.accept(items.get(i));
    }

    public void setSelected(T item) {
        for (int i = 0; i < items.size(); i++) {
            if (Objects.equals(items.get(i), item)) {
                index = i;
                repaint();
                return;
            }
        }
    }

    private void open() {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(Ui.CARD2);
        menu.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.LINE, 1),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)));
        if (items.isEmpty()) {
            JMenuItem none = new JMenuItem("（没有可选内容）");
            style(none, false);
            none.setEnabled(false);
            menu.add(none);
        } else {
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                JMenuItem it = new JMenuItem(labeler.apply(items.get(i)));
                style(it, idx == index);
                it.addActionListener(e -> setSelectedIndex(idx));
                menu.add(it);
            }
        }
        menu.setPopupSize(Math.max(160, getWidth()), menu.getComponentCount() * 30 + 9);
        menu.show(this, 0, height + 3);
    }

    private void style(JMenuItem it, boolean selected) {
        it.setFont(Ui.sans(13));
        it.setForeground(selected ? Ui.ACCENT : Ui.TEXT);
        it.setBackground(Ui.CARD2);
        it.setOpaque(true);
        it.setBorder(new EmptyBorder(6, 10, 6, 10));
    }

    /** 固定宽度（不设则用默认 140）。 */
    private int prefWidth = 140;

    public Drop<T> width(int w) {
        this.prefWidth = w;
        revalidate();
        return this;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(prefWidth, height);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(44, height);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.quality(g0);
        int w = getWidth(), h = getHeight();
        Ui.fill(g, 0.5, 0.5, w - 1, h - 1, radius, hover && isEnabled() ? Ui.CARD3 : Ui.CARD2);
        Ui.stroke(g, 0.5, 0.5, w - 1, h - 1, radius, hover && isEnabled() ? Ui.LINE.brighter() : Ui.LINE, 1f);

        double x = 12;
        if (leading != null) {
            Icons.draw(g, leading, x, h / 2.0 - 8, 16, Ui.SUB);
            x += 22;
        }
        T sel = getSelected();
        String txt = sel == null ? placeholder : labeler.apply(sel);
        Font f = Ui.sans(13);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        int max = w - (int) x - 30;
        String shown = Ui.ellipsize(txt, fm, Math.max(10, max));
        g.setColor(sel == null ? Ui.FAINT : Ui.TEXT);
        g.drawString(shown, (float) x, (float) (h / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));
        Icons.draw(g, Icons.Kind.CHEVRON, w - 26, h / 2.0 - 8, 16, Ui.SUB);
        g.dispose();
    }
}
