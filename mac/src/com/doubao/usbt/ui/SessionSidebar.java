package com.doubao.usbt.ui;

import com.doubao.usbt.Main;
import com.doubao.usbt.Session;
import com.doubao.usbt.SessionStore;
import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** 左侧会话列表：列出已保存的串口 / SSH / Telnet 档案，双击连接，右键改属性 / 删除。 */
public class SessionSidebar extends JPanel {

    private final Main main;
    private final SessionStore store;
    private final DefaultListModel<Session> model = new DefaultListModel<>();
    private final JList<Session> list;

    public SessionSidebar(Main main, SessionStore store) {
        this.main = main;
        this.store = store;
        setOpaque(false);
        setLayout(new BorderLayout(0, 8));
        setBorder(new EmptyBorder(12, 12, 12, 10));
        setPreferredSize(new Dimension(216, 100));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel title = new JLabel("会话");
        title.setFont(Ui.sansBold(14));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        Btn plus = new Btn("", Icons.Kind.PLUS, Btn.Variant.GHOST).height(30).padX(8);
        plus.setToolTipText("新建连接");
        plus.addActionListener(e -> main.openNewSessionMenu(plus));
        head.add(plus, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);

        list = new JList<>(model);
        Ui.styleList(list);
        list.setFixedCellHeight(52);
        list.setCellRenderer(new RowRenderer());
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                Session s = list.getSelectedValue();
                if (s == null) return;
                if (e.isPopupTrigger()) { showMenu(e, s); return; }
                if (e.getClickCount() == 2) main.connectProfile(s);
            }
            @Override public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) { pick(e); showMenu(e, list.getSelectedValue()); }
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) { pick(e); showMenu(e, list.getSelectedValue()); }
            }
        });

        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        Ui.slimScroll(sp, Ui.CARD);
        add(sp, BorderLayout.CENTER);

        refresh();
    }

    private void pick(MouseEvent e) {
        int i = list.locationToIndex(e.getPoint());
        if (i >= 0) list.setSelectedIndex(i);
    }

    private void showMenu(MouseEvent e, Session s) {
        if (s == null) return;
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("连接", Icons.Kind.POWER, "", () -> main.connectProfile(s)));
        m.add(new StyledMenu.Item("属性…", Icons.Kind.SLIDERS, "", () -> main.editSession(s)));
        m.separatorAfter();
        m.add(new StyledMenu.Item("删除", Icons.Kind.TRASH, "", true, () -> main.deleteSession(s)));
        m.build().show(list, e.getX(), e.getY());
    }

    /** 重新从持久化层加载列表。 */
    public void refresh() {
        List<Session> all = store.list();
        model.clear();
        for (Session s : all) model.addElement(s);
        repaint();
    }

    private static Icons.Kind iconOf(Session s) {
        switch (s.type) {
            case Session.BLE: return Icons.Kind.BT;
            case Session.SSH: return Icons.Kind.TERM;
            case Session.TELNET: return Icons.Kind.SEND;
            default: return Icons.Kind.REFRESH;
        }
    }

    private static class RowRenderer extends JComponent implements ListCellRenderer<Session> {
        private Session entry;
        private boolean selected;

        @Override public Component getListCellRendererComponent(JList<? extends Session> l, Session value,
                                                                int index, boolean sel, boolean focus) {
            this.entry = value;
            this.selected = sel;
            return this;
        }

        @Override public Dimension getPreferredSize() { return new Dimension(180, 52); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (selected) Ui.fill(g, 2, 4, w - 4, h - 8, 10, Ui.ACCENT_SOFT);
            Icons.draw(g, iconOf(entry), 14, h / 2.0 - 10, 20, selected ? Ui.ACCENT : Ui.SUB);

            g.setFont(Ui.sansBold(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            String title = Ui.ellipsize(entry.title(), fm, w - 56);
            g.drawString(title, 46, (float) (h / 2.0 - 2));

            g.setFont(Ui.sans(11));
            FontMetrics sm = g.getFontMetrics();
            g.setColor(Ui.FAINT);
            String sub = Ui.ellipsize(entry.describe(), sm, w - 56);
            g.drawString(sub, 46, (float) (h / 2.0 + 15));
            g.dispose();
        }
    }
}
