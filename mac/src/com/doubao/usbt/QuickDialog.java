package com.doubao.usbt;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** 快捷命令面板：按厂商分组，点按下发；右键编辑 / 删除 / 排序。 */
public class QuickDialog extends JDialog {

    private final Main main;
    private final QuickCommands qc;
    private JComboBox<String> vendorCombo;
    private JPanel grid;
    private String currentVendor;

    public QuickDialog(Main main) {
        super(main, "快捷命令", false);
        this.main = main;
        this.qc = main.qc;
        setSize(760, 560);
        setLocationRelativeTo(main);
        Ui.styleDialog(this);
        build();
        refresh();
    }

    private void build() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(Ui.BG);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        top.setBackground(Ui.BG);
        top.add(Ui.label("厂商", 14, Ui.TEXT));
        vendorCombo = new JComboBox<>();
        List<String> vs = qc.vendorsAll();
        for (String v : vs) vendorCombo.addItem(v);
        String last = Prefs.getString("qcLast", "");
        if (last != null && vs.contains(last)) vendorCombo.setSelectedItem(last);
        vendorCombo.setPreferredSize(new Dimension(160, 32));
        vendorCombo.setBackground(Ui.CARD);
        vendorCombo.setForeground(Ui.TEXT);
        vendorCombo.addActionListener(e -> {
            currentVendor = (String) vendorCombo.getSelectedItem();
            Prefs.set("qcLast", currentVendor == null ? "" : currentVendor);
            refresh();
        });
        top.add(vendorCombo);

        JButton add = Ui.accentButton("新增命令");
        add.addActionListener(e -> editCommand(-1));
        top.add(add);

        JCheckBox enter = new JCheckBox("发送命令后自动回车", main.qcEnter());
        enter.setForeground(Ui.TEXT);
        enter.setBackground(Ui.BG);
        enter.setFocusPainted(false);
        enter.addActionListener(e -> Prefs.setBool("qcEnter", enter.isSelected()));
        top.add(enter);

        root.add(top, BorderLayout.NORTH);

        grid = new JPanel(new GridLayout(0, 4, 10, 10));
        grid.setBackground(Ui.BG);
        JScrollPane sp = new JScrollPane(grid);
        sp.setBackground(Ui.BG);
        sp.getViewport().setBackground(Ui.BG);
        sp.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        root.add(sp, BorderLayout.CENTER);

        setContentPane(root);
    }

    private void refresh() {
        currentVendor = (String) vendorCombo.getSelectedItem();
        grid.removeAll();
        List<String[]> rows = qc.byVendor(currentVendor);
        if (rows.isEmpty()) {
            grid.add(Ui.label("该厂商下还没有命令，点右上角「新增命令」", 13, Ui.SUB));
        }
        for (String[] e : rows) {
            int idx = qc.indexOf(e[0], e[1], e[2]);
            JButton b = Ui.button(e[1].length() > 0 ? e[1] : e[2], Ui.TEXT);
            b.setPreferredSize(new Dimension(160, 52));
            b.setHorizontalAlignment(SwingConstants.LEFT);
            b.addActionListener(ev -> main.sendCommand(e[2], main.qcEnter()));
            b.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent ev) {
                    if (ev.isPopupTrigger()) menu(ev, idx, e);
                }

                @Override
                public void mouseReleased(MouseEvent ev) {
                    if (ev.isPopupTrigger()) menu(ev, idx, e);
                }
            });
            b.setToolTipText(e[2]);
            grid.add(b);
        }
        grid.revalidate();
        grid.repaint();
    }

    private void menu(MouseEvent ev, int idx, String[] e) {
        JPopupMenu m = new JPopupMenu();
        JMenuItem send = new JMenuItem("发送");
        send.addActionListener(a -> main.sendCommand(e[2], main.qcEnter()));
        JMenuItem edit = new JMenuItem("编辑");
        edit.addActionListener(a -> editCommand(idx));
        JMenuItem up = new JMenuItem("上移");
        up.addActionListener(a -> { qc.move(idx, -1); refresh(); });
        JMenuItem down = new JMenuItem("下移");
        down.addActionListener(a -> { qc.move(idx, 1); refresh(); });
        JMenuItem del = new JMenuItem("删除");
        del.setForeground(Ui.DANGER);
        del.addActionListener(a -> {
            if (JOptionPane.showConfirmDialog(this, "删除这条命令？", "确认", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                qc.remove(idx);
                refresh();
            }
        });
        m.add(send);
        m.add(edit);
        m.add(up);
        m.add(down);
        m.add(del);
        m.show(ev.getComponent(), ev.getX(), ev.getY());
    }

    private void editCommand(int idx) {
        String[] cur = idx >= 0 ? qc.list().get(idx) : new String[]{currentVendor, "", ""};
        JPanel p = new JPanel(new GridLayout(0, 1, 8, 8));
        p.setBackground(Ui.BG);
        JComboBox<String> v = new JComboBox<>();
        for (String s : qc.vendorsAll()) v.addItem(s);
        v.setSelectedItem(cur[0]);
        JTextField name = Ui.field(cur[1], 13);
        JTextArea body = new JTextArea(cur[2], 5, 20);
        body.setFont(Ui.mono(13));
        body.setForeground(Ui.TEXT);
        body.setBackground(Ui.TERM_BG);
        JScrollPane bp = new JScrollPane(body);
        p.add(Ui.label("厂商", 13, Ui.TEXT));
        p.add(v);
        p.add(Ui.label("名称", 13, Ui.TEXT));
        p.add(name);
        p.add(Ui.label("命令（多行用 \\u0003 分隔，界面换行即可）", 13, Ui.TEXT));
        p.add(bp);

        int ok = JOptionPane.showConfirmDialog(this, p, idx >= 0 ? "编辑命令" : "新增命令",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        String vendor = (String) v.getSelectedItem();
        String n = name.getText().trim();
        String b = body.getText().trim();
        if (b.isEmpty()) return;
        if (n.isEmpty()) n = b.length() > 12 ? b.substring(0, 12) : b;
        if (idx >= 0) qc.update(idx, vendor, n, b);
        else qc.add(vendor, n, b);
        refresh();
    }
}
