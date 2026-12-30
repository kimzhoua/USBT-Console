package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.List;

/** 快捷命令面板：按厂商分组，点按下发；右键编辑 / 删除 / 排序。 */
public class QuickDialog extends Sheet {

    private final Main main;
    private final QuickCommands qc;
    private Drop<String> vendorDrop;
    private JPanel grid;
    private String currentVendor;
    private JLabel countLabel;
    private boolean initialized;

    public QuickDialog(Main main) {
        super(main, "快捷命令", "点按下发；右键可编辑、上移下移、删除", 880, 660);
        this.main = main;
        this.qc = main.qc;
        setBody(body());
        JPanel f = footer();
        countLabel = new JLabel("");
        countLabel.setFont(Ui.sans(12));
        countLabel.setForeground(Ui.FAINT);
        footerLeft().add(countLabel);
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(20);
        close.addActionListener(e -> dispose());
        f.add(close);
        refresh();
        if (Boolean.getBoolean("usbt.demo.edit")) {
            SwingUtilities.invokeLater(() -> editCommand(-1));
        }
    }

    private JPanel body() {
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);

        Card bar = new Card(new FlowLayout(FlowLayout.LEFT, 10, 8)).radius(11);
        vendorDrop = new Drop<String>("选择厂商");
        vendorDrop.setPreferredSize(new Dimension(150, 34));
        vendorDrop.onChange(v -> {
            currentVendor = v;
            Prefs.set("qcLast", v == null ? "" : v);
            refresh();
        });
        bar.add(UiCaption("厂商"));
        bar.add(vendorDrop);

        Btn add = new Btn("新增命令", Icons.Kind.PLUS, Btn.Variant.PRIMARY).height(34).padX(14);
        add.addActionListener(e -> editCommand(-1));
        bar.add(add);

        Btn addVendor = new Btn("新增厂商", Icons.Kind.DOC, Btn.Variant.SOFT).height(34).padX(12);
        addVendor.addActionListener(e -> addVendor());
        bar.add(addVendor);

        bar.add(Box.createHorizontalStrut(4));
        Switch enterSw = new Switch(main.qcEnter());
        enterSw.onChange(v -> Prefs.setBool("qcEnter", v));
        bar.add(enterSw);
        JLabel enterLb = new JLabel("发送后自动回车");
        enterLb.setFont(Ui.sans(12));
        enterLb.setForeground(Ui.SUB);
        bar.add(enterLb);
        body.add(bar, BorderLayout.NORTH);

        grid = new JPanel(new GridLayout(0, 3, 10, 10));
        grid.setOpaque(false);
        grid.setBorder(new EmptyBorder(2, 0, 2, 0));

        JPanel holder = new Filler(new BorderLayout());
        holder.setOpaque(false);
        holder.add(grid, BorderLayout.NORTH);

        JScrollPane sp = new JScrollPane(holder);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(18);
        Ui.slimScroll(sp, new Color(0, 0, 0, 0));
        body.add(sp, BorderLayout.CENTER);
        return body;
    }

    private JLabel UiCaption(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.SUB);
        return l;
    }

    private void refresh() {
        if (!initialized) {
            initialized = true;
            List<String> vs = qc.vendorsAll();
            vendorDrop.setItems(vs);
            String last = Prefs.getString("qcLast", "");
            if (last != null && vs.contains(last)) {
                vendorDrop.setSelected(last);
                currentVendor = last;
            } else {
                currentVendor = vendorDrop.getSelected();
            }
        }
        if (currentVendor == null) currentVendor = vendorDrop.getSelected();

        grid.removeAll();
        List<String[]> rows = qc.byVendor(currentVendor);
        if (rows.isEmpty()) {
            JLabel empty = new JLabel("这个厂商下还没有命令，点上方「新增命令」");
            empty.setFont(Ui.sans(12));
            empty.setForeground(Ui.FAINT);
            grid.add(empty);
        }
        for (String[] e : rows) {
            int idx = qc.indexOf(e[0], e[1], e[2]);
            grid.add(new CmdTile(e, idx));
        }
        if (countLabel != null) countLabel.setText("共 " + rows.size() + " 条命令");
        grid.revalidate();
        grid.repaint();
    }

    /** 随视口宽度伸缩的容器，避免三列网格把内容撑出可视区。 */
    private static class Filler extends JPanel implements Scrollable {
        Filler(LayoutManager lm) { super(lm); }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }

        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int dir) { return 18; }

        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int dir) {
            return Math.max(1, visible.height - 40);
        }

        @Override public boolean getScrollableTracksViewportWidth() { return true; }

        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** 单条命令卡片。 */
    private class CmdTile extends JComponent {
        private final String[] e;
        private final int idx;
        private boolean hover;

        CmdTile(String[] e, int idx) {
            this.e = e;
            this.idx = idx;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("<html><body style='width:260px'>"
                    + escape(e[2].replace(QuickCommands.MULTI, '\n')).replace("\n", "<br>")
                    + "</body></html>");
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent ev) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent ev) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent ev) {
                    if (ev.isPopupTrigger()) {
                        lastClickedBody = e[2];
                        lastClickedIdx = idx;
                        menu(ev);
                    }
                }
                @Override public void mouseReleased(MouseEvent ev) {
                    if (ev.isPopupTrigger()) {
                        lastClickedBody = e[2];
                        lastClickedIdx = idx;
                        menu(ev);
                    } else if (SwingUtilities.isLeftMouseButton(ev) && contains(ev.getPoint())) {
                        main.sendCommand(e[2], main.qcEnter());
                    }
                }
            });
        }

        private String escape(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(240, 72);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            Ui.fill(g, 0, 0, w, h, 10, hover ? Ui.CARD3 : Ui.CARD2);
            Ui.stroke(g, 0, 0, w, h, 10, hover ? Ui.ACCENT : Ui.LINE, 1f);

            Font nf = Ui.sansBold(13);
            g.setFont(nf);
            FontMetrics fm = g.getFontMetrics();
            String name = e[1].isEmpty()
                    ? e[2].split(String.valueOf(QuickCommands.MULTI))[0] : e[1];
            g.setColor(Ui.TEXT);
            g.drawString(Ui.ellipsize(name, fm, w - 26), 13, 26);

            Font cf = Ui.mono(11);
            g.setFont(cf);
            FontMetrics cm = g.getFontMetrics();
            g.setColor(Ui.FAINT);
            String cmd = e[2].replace(QuickCommands.MULTI, ';').replace("\n", "  ;  ").replace("\r", "");
            g.drawString(Ui.ellipsize(cmd, cm, w - 26), 13, 47);

            Icons.draw(g, Icons.Kind.SEND, w - 26, h / 2 - 7, 14, hover ? Ui.ACCENT : Ui.FAINT);
            g.dispose();
        }
    }

    private void menu(MouseEvent ev) {
        Component tile = ev.getComponent();
        JPopupMenu m = new JPopupMenu();
        JMenuItem send = item("发送");
        send.addActionListener(a -> main.sendCommand(lastClickedBody, main.qcEnter()));
        JMenuItem edit = item("编辑");
        edit.addActionListener(a -> editCommand(lastClickedIdx));
        JMenuItem del = item("删除");
        del.setForeground(Ui.DANGER);
        del.addActionListener(a -> {
            if (JOptionPane.showConfirmDialog(this, "删除这条命令？", "确认", JOptionPane.YES_NO_OPTION)
                    == JOptionPane.YES_OPTION) {
                qc.remove(lastClickedIdx);
                refresh();
            }
        });
        m.add(send);
        m.addSeparator();
        m.add(edit);
        JMenuItem temp = item("临时改参数发送");
        temp.addActionListener(a -> tempSend(lastClickedIdx));
        m.add(temp);
        m.addSeparator();
        m.add(del);
        m.show(tile, ev.getX(), ev.getY());
    }

    private JMenuItem item(String text) {
        JMenuItem it = new JMenuItem(text);
        it.setFont(Ui.sans(13));
        it.setForeground(Ui.TEXT);
        it.setBorder(new EmptyBorder(6, 12, 6, 18));
        return it;
    }

    private String lastClickedBody = "";
    private int lastClickedIdx = -1;

    /** 临时改一份副本立刻发出去，不写回已保存的命令 */
    private void tempSend(int idx) {
        if (idx < 0 || idx >= qc.list().size()) return;
        String[] cur = qc.list().get(idx);
        new TempSheet(cur).setVisible(true);
    }

    private class TempSheet extends Sheet {
        TempSheet(String[] cur) {
            super(QuickDialog.this, "临时改参数发送",
                    "只影响这一次发送，不会改动已保存的命令", 560, 440);
            JTextArea area = new JTextArea(cur[2].replace(QuickCommands.MULTI, '\n'));
            area.setFont(Ui.mono(13));
            area.setForeground(Ui.TEXT);
            area.setCaretColor(Ui.ACCENT);
            area.setBackground(Ui.CARD2);
            area.setSelectionColor(Ui.SELECTION);
            area.setBorder(new EmptyBorder(10, 10, 10, 10));
            area.setLineWrap(true);

            JScrollPane sp = new JScrollPane(area);
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.setOpaque(false);
            sp.getViewport().setOpaque(false);
            Ui.slimScroll(sp, Ui.CARD2);

            JLabel note = new JLabel("换行就是多条命令，按顺序一条条发，每条后面自动补结尾符");
            note.setFont(Ui.sans(11));
            note.setForeground(Ui.FAINT);
            note.setBorder(new EmptyBorder(8, 2, 0, 0));

            JPanel v = new JPanel(new BorderLayout(0, 4));
            v.setOpaque(false);
            v.add(sp, BorderLayout.CENTER);
            v.add(note, BorderLayout.SOUTH);
            setBody(v);

            Btn send = new Btn("发送", Btn.Variant.PRIMARY).height(36).padX(26);
            send.addActionListener(e -> {
                StringBuilder sb = new StringBuilder();
                for (String line : area.getText().split("[\r\n]+")) {
                    String l = line.trim();
                    if (l.isEmpty()) continue;
                    if (sb.length() > 0) sb.append(QuickCommands.MULTI);
                    sb.append(l);
                }
                if (sb.length() == 0) {
                    Toast.show(this, "命令内容不能为空");
                    return;
                }
                dispose();
                main.sendCommand(sb.toString(), main.qcEnter());
            });
            footer().add(send);
        }
    }

    /** 新增一个厂商分组：填个名字，加完直接切过去。 */
    private void addVendor() {
        new VendorSheet().setVisible(true);
    }

    /** 新增厂商的子弹窗。 */
    private class VendorSheet extends Sheet {
        VendorSheet() {
            super(QuickDialog.this, "新增厂商",
                    "填厂商名，比如「锐捷」「天融信」，加完就能往里放命令", 460, 285);
            setBody(body());
            buildFooter();
        }

        private final Field nameField = new Field("例如 锐捷 / 天融信 / 迈普", Ui.sans(13), 36);

        private JComponent body() {
            JPanel v = new JPanel(new BorderLayout(0, 10));
            v.setOpaque(false);
            JLabel cap = new JLabel("厂商名");
            cap.setFont(Ui.sans(12));
            cap.setForeground(Ui.SUB);
            JPanel head = new JPanel(new BorderLayout(0, 8));
            head.setOpaque(false);
            head.add(cap, BorderLayout.NORTH);
            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.add(nameField, BorderLayout.NORTH);
            head.add(holder, BorderLayout.CENTER);
            v.add(head, BorderLayout.NORTH);
            JLabel tip = new JLabel("已有分组放不下时可以新建一个，命令仍按厂商分组");
            tip.setFont(Ui.sans(11));
            tip.setForeground(Ui.FAINT);
            tip.setBorder(new EmptyBorder(8, 2, 0, 0));
            v.add(tip, BorderLayout.SOUTH);
            return v;
        }

        void buildFooter() {
            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(e -> dispose());
            Btn ok = new Btn("添加", Btn.Variant.PRIMARY).height(34).padX(22).bold();
            ok.addActionListener(e -> apply());
            f.add(cancel);
            f.add(ok);
        }

        private void apply() {
            String n = nameField.getText().trim();
            if (n.isEmpty()) {
                Toast.show(this, "先填个厂商名");
                return;
            }
            if (!qc.addVendor(n)) {
                Toast.show(this, "这个厂商已经有了");
                return;
            }
            dispose();
            vendorDrop.setItems(qc.vendorsAll());
            currentVendor = n;
            vendorDrop.setSelected(n);
            Prefs.set("qcLast", n);
            refresh();
        }
    }

    private void editCommand(int idx) {
        String[] cur = idx >= 0 ? qc.list().get(idx) : new String[]{currentVendor, "", ""};
        EditSheet sheet = new EditSheet(cur, idx >= 0);
        sheet.setVisible(true);
        if (sheet.saved) refresh();
    }

    /** 新增 / 编辑命令的子弹窗。 */
    private class EditSheet extends Sheet {
        boolean saved;
        private final Drop<String> vendor;
        private final Field name;
        private final JTextArea bodyArea;

        EditSheet(String[] cur, boolean editing) {
            super(QuickDialog.this, editing ? "编辑命令" : "新增命令",
                    "一条命令内换行会依次下发，间隔 450ms", 560, 540);
            vendor = new Drop<String>("厂商");
            vendor.setPreferredSize(new Dimension(200, 34));
            vendor.setItems(qc.vendorsAll());
            vendor.setSelected(cur[0]);

            name = new Field("名称（留空则取命令前 12 字）", Ui.sans(13), 34);
            name.setText(cur[1]);

            bodyArea = new JTextArea(cur[2].replace(QuickCommands.MULTI, '\n'));
            bodyArea.setFont(Ui.mono(13));
            bodyArea.setForeground(Ui.TEXT);
            bodyArea.setCaretColor(Ui.ACCENT);
            bodyArea.setBackground(Ui.CARD2);
            bodyArea.setSelectionColor(Ui.SELECTION);
            bodyArea.setBorder(new EmptyBorder(10, 10, 10, 10));
            bodyArea.setLineWrap(true);

            JPanel v = new JPanel(new BorderLayout(0, 14));
            v.setOpaque(false);
            v.add(field("厂商", vendor), BorderLayout.NORTH);
            JPanel mid = new JPanel(new BorderLayout(0, 6));
            mid.setOpaque(false);
            mid.add(caption("名称"), BorderLayout.NORTH);
            mid.add(name, BorderLayout.CENTER);
            v.add(mid, BorderLayout.CENTER);

            JPanel area = new JPanel(new BorderLayout(0, 6));
            area.setOpaque(false);
            area.add(caption("命令"), BorderLayout.NORTH);
            bodyArea.setBackground(Ui.CARD2);
            bodyArea.setBorder(new EmptyBorder(8, 10, 8, 10));
            JScrollPane sp = new JScrollPane(bodyArea);
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.setOpaque(false);
            sp.getViewport().setOpaque(false);
            Ui.slimScroll(sp, Ui.CARD2);

            Card wrap = new Card(new BorderLayout()).radius(9).fill(Ui.CARD2).highlight(false);
            wrap.setBorder(new EmptyBorder(1, 1, 1, 1));
            wrap.add(sp, BorderLayout.CENTER);
            area.add(wrap, BorderLayout.CENTER);

            JPanel all = new JPanel(new BorderLayout(0, 14));
            all.setOpaque(false);
            all.add(v, BorderLayout.NORTH);
            all.add(area, BorderLayout.CENTER);
            setBody(all);

            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(e -> dispose());
            Btn ok = new Btn("保存", Btn.Variant.PRIMARY).height(34).padX(22).bold();
            ok.addActionListener(e -> apply(cur));
            f.add(cancel);
            f.add(ok);
        }

        private JComponent field(String label, JComponent c) {
            JPanel p = new JPanel(new BorderLayout(0, 6));
            p.setOpaque(false);
            p.add(caption(label), BorderLayout.NORTH);
            p.add(c, BorderLayout.CENTER);
            return p;
        }

        private JLabel caption(String t) {
            JLabel l = new JLabel(t);
            l.setFont(Ui.sans(12));
            l.setForeground(Ui.SUB);
            return l;
        }

        private void apply(String[] cur) {
            String vendorName = vendor.getSelected();
            String n = name.getText().trim();
            StringBuilder sb = new StringBuilder();
            for (String line : bodyArea.getText().split("[\r\n]+")) {
                String l = line.trim();
                if (l.isEmpty()) continue;
                if (sb.length() > 0) sb.append(QuickCommands.MULTI);
                sb.append(l);
            }
            String b = sb.toString();
            if (b.isEmpty()) return;
            if (n.isEmpty()) {
                String first = b.split(String.valueOf(QuickCommands.MULTI))[0];
                n = first.length() > 12 ? first.substring(0, 12) : first;
            }
            int idx = qc.indexOf(cur[0], cur[1], cur[2]);
            if (idx >= 0) qc.update(idx, vendorName, n, b);
            else qc.add(vendorName, n, b);
            saved = true;
            dispose();
        }
    }
}
