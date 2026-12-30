package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * 主题化右键菜单：自绘行高、左侧矢量图标、右侧快捷键、圆角悬停，跟随深浅主题。
 * 替代默认 JMenuItem 菜单（手动空格对齐快捷键、金属灰分隔线）。
 */
public class StyledMenu extends JPopupMenu {

    public static final class Item {
        public final String label;
        public final Icons.Kind icon;
        public final String accel;
        public final boolean danger;
        public final Runnable action;

        public Item(String label, Icons.Kind icon, String accel, Runnable action) {
            this(label, icon, accel, false, action);
        }

        public Item(String label, Icons.Kind icon, String accel, boolean danger, Runnable action) {
            this.label = label;
            this.icon = icon;
            this.accel = accel;
            this.danger = danger;
            this.action = action;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private final List<Boolean> sepAfter = new ArrayList<>();

    public void add(Item it) {
        items.add(it);
        sepAfter.add(false);
    }

    /** 在刚加入的这一项后面加一条分隔线。 */
    public void separatorAfter() {
        sepAfter.set(sepAfter.size() - 1, true);
    }

    public StyledMenu() {
        setBackground(new Color(0, 0, 0, 0));
        setBorder(new EmptyBorder(0, 0, 0, 0));
    }

    /** 组装好菜单面板后调用，返回可直接 show 的弹层。 */
    public JPopupMenu build() {
        Card card = new Card();
        card.radius(12);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(6, 6, 6, 6));
        card.setOpaque(false);
        Runnable close = () -> setVisible(false);
        for (int i = 0; i < items.size(); i++) {
            card.add(new Row(items.get(i), close));
            if (sepAfter.get(i)) card.add(separator());
        }
        add(card);
        return this;
    }

    private JComponent separator() {
        JComponent line = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                g.setColor(Ui.LINE_SOFT);
                g.fillRect(12, 0, getWidth() - 24, 1);
                g.dispose();
            }
        };
        line.setPreferredSize(new Dimension(220, 9));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 9));
        return line;
    }

    /** 一行菜单项。 */
    private static class Row extends JComponent {
        private final Item item;
        private final Runnable close;
        private boolean hover;

        Row(Item it, Runnable close) {
            this.item = it;
            this.close = close;
            setPreferredSize(new Dimension(220, 34));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger() || !contains(e.getPoint())) return;
                    item.action.run();
                    close.run();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (hover) Ui.fill(g, 4, 3, w - 8, h - 6, 8, Ui.ACCENT_SOFT);

            // 图标
            int cy = h / 2;
            if (item.icon != null) {
                Icons.draw(g, item.icon, 14, cy - 8, 16, item.danger ? Ui.DANGER : Ui.SUB);
            }

            // 文字
            g.setFont(Ui.sans(13));
            g.setColor(item.danger ? Ui.DANGER : Ui.TEXT);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(item.label, 40, cy + (fm.getAscent() - fm.getDescent()) / 2.0f);

            // 快捷键（右对齐，灰字）
            if (item.accel != null && !item.accel.isEmpty()) {
                g.setFont(Ui.mono(12));
                FontMetrics am = g.getFontMetrics();
                g.setColor(Ui.FAINT);
                g.drawString(item.accel, w - 14 - am.stringWidth(item.accel),
                        cy + (am.getAscent() - am.getDescent()) / 2.0f);
            }
            g.dispose();
        }
    }
}
