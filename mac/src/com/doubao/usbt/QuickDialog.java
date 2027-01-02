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

    /** 这一轮面板里已经发出去的命令（看清了就变蓝；面板关掉就没了） */
    private final java.util.Set<String> sent = new java.util.HashSet<String>();

    private static String key(String[] e) {
        return e[0] + QuickCommands.VER + e[2];
    }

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

        Btn manage = new Btn("", Icons.Kind.SLIDERS, Btn.Variant.GHOST).height(34).padX(10);
        manage.setToolTipText("厂商管理：重命名 / 删除 / 导入 / 导出");
        manage.addActionListener(e -> vendorMenu(manage));
        bar.add(manage);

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
                        fire(e);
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
            g.setColor(sent.contains(key(e)) ? Ui.ACCENT : Ui.TEXT);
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

    private String[] e2() {
        return lastClickedIdx >= 0 && lastClickedIdx < qc.list().size()
                ? qc.list().get(lastClickedIdx) : new String[]{"", "", "", "0"};
    }

    /** 点一下卡片：开了「发送前确认」就先弹一张，否则直接发。 */
    private void fire(String[] e) {
        if (QuickCommands.isConfirm(e)) {
            new ConfirmSendSheet(e).setVisible(true);
        } else {
            doSend(e);
        }
    }

    private void doSend(String[] e) {
        sent.add(key(e));
        main.sendCommand(e[2], main.qcEnter());
        refresh();
    }

    /** 发送前确认：一条一行、前面带蓝色序号，确认后才发。 */
    private class ConfirmSendSheet extends Sheet {
        ConfirmSendSheet(String[] e) {
            super(QuickDialog.this, "确认发送",
                    "这条命令设了「发送前确认」，看一眼再发", 620, 420);

            JPanel lines = new JPanel();
            lines.setOpaque(false);
            lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
            String[] parts = QuickCommands.splitMulti(e[2]);
            int pad = String.valueOf(parts.length).length();
            for (int i = 0; i < parts.length; i++) {
                JPanel row = new JPanel(new BorderLayout(10, 0));
                row.setOpaque(false);
                JLabel no = new JLabel(pad(i + 1, pad));
                no.setFont(Ui.monoBold(13));
                no.setForeground(Ui.ACCENT);
                no.setPreferredSize(new Dimension(30, 22));
                no.setHorizontalAlignment(SwingConstants.RIGHT);
                JLabel txt = new JLabel("<html><body style='width:400px'>"
                        + esc(parts[i]) + "</body></html>");
                txt.setFont(Ui.mono(12));
                txt.setForeground(Ui.TEXT);
                row.add(no, BorderLayout.WEST);
                row.add(txt, BorderLayout.CENTER);
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, txt.getPreferredSize().height + 8));
                lines.add(row);
                lines.add(Box.createVerticalStrut(6));
            }

            JLabel head = new JLabel("共 " + parts.length + " 条，按顺序一条条发");
            head.setFont(Ui.sans(11));
            head.setForeground(Ui.FAINT);
            head.setBorder(new EmptyBorder(0, 2, 8, 0));

            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.add(head, BorderLayout.NORTH);
            holder.add(lines, BorderLayout.CENTER);

            Card wrap = new Card(new BorderLayout()).radius(10).fill(Ui.CARD2).highlight(false);
            wrap.setBorder(new EmptyBorder(10, 12, 10, 12));
            wrap.add(holder, BorderLayout.NORTH);

            JPanel scrolled = new JPanel(new BorderLayout()) {
                @Override public Dimension getPreferredSize() {
                    Dimension d = super.getPreferredSize();
                    if (getParent() != null && getParent().getWidth() > 0) {
                        d.width = getParent().getWidth();
                    }
                    return d;
                }
            };
            scrolled.setOpaque(false);
            scrolled.add(wrap, BorderLayout.NORTH);
            JScrollPane sp = new JScrollPane(scrolled);
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.setOpaque(false);
            sp.getViewport().setOpaque(false);
            sp.getVerticalScrollBar().setUnitIncrement(18);
            Ui.slimScroll(sp, new Color(0, 0, 0, 0));
            setBody(sp);

            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(ev -> dispose());
            Btn ok = new Btn("确认发送", Btn.Variant.PRIMARY).height(34).padX(22).bold();
            ok.addActionListener(ev -> {
                dispose();
                doSend(e);
            });
            f.add(cancel);
            f.add(ok);
        }

        private String pad(int n, int w) {
            String t = String.valueOf(n);
            while (t.length() < w) t = " " + t;
            return t;
        }

        private String esc(String t) {
            return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }

    private void menu(MouseEvent ev) {
        Component tile = ev.getComponent();
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("发送", Icons.Kind.SEND, "",
                () -> main.sendCommand(lastClickedBody, main.qcEnter())));
        m.add(new StyledMenu.Item("编辑", Icons.Kind.DOC, "", () -> editCommand(lastClickedIdx)));
        m.add(new StyledMenu.Item("临时改参数发送", Icons.Kind.SLIDERS, "", () -> tempSend(lastClickedIdx)));
        m.add(new StyledMenu.Item(QuickCommands.isConfirm(e2()) ? "本条改为直接发送" : "本条改为发送前确认",
                Icons.Kind.CHECK, "", () -> {
            qc.setConfirm(lastClickedIdx, !QuickCommands.isConfirm(qc.list().get(lastClickedIdx)));
            refresh();
        }));
        m.add(new StyledMenu.Item("上移", Icons.Kind.CHEVRON_UP, "", () -> {
            qc.move(lastClickedIdx, -1);
            refresh();
        }));
        m.add(new StyledMenu.Item("下移", Icons.Kind.CHEVRON, "", () -> {
            qc.move(lastClickedIdx, 1);
            refresh();
        }));
        m.add(new StyledMenu.Item("导出这条命令…", Icons.Kind.DOC, "", () ->
                exportOne(qc.list().get(lastClickedIdx))));
        m.separatorAfter();
        m.add(new StyledMenu.Item("删除", Icons.Kind.TRASH, "", true, () -> {
            if (ConfirmDialog.confirm(this, "确认", "删除这条命令？", "删除", true)) {
                qc.remove(lastClickedIdx);
                refresh();
            }
        }));
        m.build().show(tile, ev.getX(), ev.getY());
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

    /** 厂商管理菜单。 */
    private void vendorMenu(Btn anchor) {
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("新增厂商…", Icons.Kind.PLUS, "", this::addVendor));
        m.add(new StyledMenu.Item("重命名当前厂商…", Icons.Kind.DOC, "", this::renameCurrentVendor));
        m.add(new StyledMenu.Item("删除当前厂商…", Icons.Kind.TRASH, "", true, this::deleteCurrentVendor));
        m.separatorAfter();
        m.add(new StyledMenu.Item("从文件导入…", Icons.Kind.COPY, "", this::importCmds));
        m.add(new StyledMenu.Item("导出到文件…", Icons.Kind.DOC, "", this::exportCmds));
        m.separatorAfter();
        m.add(new StyledMenu.Item("复制全部命令（JSON）", Icons.Kind.COPY, "", this::copyJson));
        m.add(new StyledMenu.Item("从剪贴板导入…", Icons.Kind.PASTE, "", this::pasteJson));
        m.build().show(anchor, 0, anchor.getHeight());
    }

    private void renameCurrentVendor() {
        String cur = currentVendor;
        if (cur == null || "通用".equals(cur)) {
            Toast.show(this, "「通用」不能改名");
            return;
        }
        String n = InputDialog.show(this, "重命名厂商", "改完会同步更新下面的命令分组", "厂商名",
                "例如 锐捷 / 天融信", cur, "改名");
        if (n == null) return;
        if (!qc.renameVendor(cur, n.trim())) {
            Toast.show(this, "改名失败：名字为空或已存在");
            return;
        }
        // 改名后命令的厂商字段也变了，重新载入列表
        qcReload(null);
        currentVendor = n.trim();
        Prefs.set("qcLast", currentVendor);
        vendorDrop.setSelected(currentVendor);
        refresh();
    }

    private void deleteCurrentVendor() {
        String cur = currentVendor;
        if (cur == null || "通用".equals(cur)) {
            Toast.show(this, "「通用」不能删除");
            return;
        }
        int n = qc.byVendor(cur).size();
        boolean ok = ConfirmDialog.confirm(this, "确认",
                "删除厂商「" + cur + "」以及它下面的 " + n + " 条命令？", "删除", true);
        if (!ok) return;
        qc.removeVendor(cur);
        qcReload(null);
        Toast.show(this, "已删除「" + cur + "」");
    }

    /** 重新装载厂商列表，尽量保住当前选择。 */
    private void qcReload(String prefer) {
        List<String> vs = qc.vendorsAll();
        vendorDrop.setItems(vs);
        String want = prefer != null ? prefer : currentVendor;
        if (want != null && vs.contains(want)) {
            currentVendor = want;
            vendorDrop.setSelected(want);
        } else {
            currentVendor = vendorDrop.getSelected();
        }
        refresh();
    }

    /** 导入：JSON（手机、桌面导出的都认）/ 旧的文本格式 / 安卓 Prefs 原始串，谁进来都能吃 */
    private void importCmds() {
        java.io.File f = FilePickerDialog.open(this);
        if (f == null) return;
        try {
            String text = readText(f);
            int[] r;
            if (text.indexOf('{') >= 0 && text.indexOf("commands") >= 0) {
                r = qc.importJson(text);
                if (r[1] < 0) {
                    Toast.show(this, "这个 JSON 没读懂");
                    return;
                }
            } else {
                r = qc.importText(text);
            }
            qcReload(null);
            Toast.show(this, r[1] <= 0 ? "没有新命令（都和已有的重复）"
                    : "导入完成：新增 " + r[0] + " 个厂商、" + r[1] + " 条命令");
        } catch (Throwable t) {
            Toast.show(this, "导入失败：" + t.getMessage());
        }
    }

    /** 导出全部命令：和安卓同一份 JSON，手机能直接导入 */
    private void exportCmds() {
        java.io.File out = FilePickerDialog.save(this, "quick-commands.json");
        if (out == null) return;
        writeJson(out, qc.exportJson(null), "已导出 " + qc.list().size() + " 条命令");
    }

    /** 全部命令复制成 JSON，直接发给手机上的自己 */
    private void copyJson() {
        try {
            java.awt.datatransfer.StringSelection sel =
                    new java.awt.datatransfer.StringSelection(qc.exportJson(null));
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
            Toast.show(this, "已复制 " + qc.list().size() + " 条命令的 JSON");
        } catch (Throwable t) {
            Toast.show(this, "复制失败：" + t.getMessage());
        }
    }

    /** 从剪贴板吃 JSON（或旧的文本格式） */
    private void pasteJson() {
        String text = null;
        try {
            java.awt.datatransfer.Transferable t =
                    Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (t != null && t.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor)) {
                text = (String) t.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor);
            }
        } catch (Throwable ignored) {
        }
        if (text == null || text.trim().isEmpty()) {
            Toast.show(this, "剪贴板里没有文本");
            return;
        }
        int[] r = text.indexOf('{') >= 0 && text.indexOf("commands") >= 0
                ? qc.importJson(text) : qc.importText(text);
        if (r[1] < 0) {
            Toast.show(this, "这段 JSON 没读懂");
            return;
        }
        qcReload(null);
        Toast.show(this, r[1] <= 0 ? "没有新命令（都和已有的重复）"
                : "导入完成：新增 " + r[0] + " 个厂商、" + r[1] + " 条命令");
    }

    /** 只导出这一条 */
    private void exportOne(String[] e) {
        if (e == null) return;
        java.io.File out = FilePickerDialog.save(this, safeName(e[1].isEmpty() ? e[2] : e[1]) + ".json");
        if (out == null) return;
        writeJson(out, qc.exportJson(e), "已导出「" + (e[1].isEmpty() ? "这条命令" : e[1]) + "」");
    }

    private void writeJson(java.io.File out, String json, String okMsg) {
        try {
            java.io.PrintWriter w = new java.io.PrintWriter(
                    new java.io.OutputStreamWriter(new java.io.FileOutputStream(out),
                            java.nio.charset.StandardCharsets.UTF_8));
            w.print(json);
            w.close();
            Toast.show(this, okMsg);
        } catch (Throwable t) {
            Toast.show(this, "导出失败：" + t.getMessage());
        }
    }

    private static String safeName(String s) {
        String t = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (t.length() > 40) t = t.substring(0, 40);
        return t.isEmpty() ? "quick-command" : t;
    }

    /** 读文本：先按 UTF-8，读不通再按 GBK（Windows 上编辑过的文件常是 GBK）。 */
    private static String readText(java.io.File f) throws Exception {
        byte[] raw = java.nio.file.Files.readAllBytes(f.toPath());
        String s = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
        if (s.indexOf('\uFFFD') >= 0) {
            String gbk = new String(raw, java.nio.charset.Charset.forName("GBK"));
            if (gbk.indexOf('\uFFFD') < 0) return gbk;
        }
        return s;
    }

    private void editCommand(int idx) {
        String[] cur = idx >= 0 ? qc.list().get(idx) : new String[]{currentVendor, "", ""};
        EditSheet sheet = new EditSheet(cur, idx >= 0);
        sheet.setVisible(true);
        if (sheet.saved) refresh();
    }

    /** 新增 / 编辑命令的子弹窗：一条命令一个框，可加框、可拖着重排、可批量粘贴识别。 */
    private class EditSheet extends Sheet {
        boolean saved;
        private final Drop<String> vendor;
        private final Field name;
        private final Switch askSw = new Switch(false);
        private final JPanel rows = new RowsPanel();
        private JScrollPane listScroll;
        private final java.util.ArrayList<Row> rowList = new java.util.ArrayList<Row>();
        private Row dragging;

        EditSheet(String[] cur, boolean editing) {
            super(QuickDialog.this, editing ? "编辑命令" : "新增命令",
                    "一条命令一个框；换行不再当多条，多条就多加几个框", 640, 540);
            vendor = new Drop<String>("厂商");
            vendor.setPreferredSize(new Dimension(190, 34));
            vendor.setItems(qc.vendorsAll());
            vendor.setSelected(cur[0]);

            name = new Field("名称（留空则取命令前 12 字）", Ui.sans(13), 34);
            name.setText(cur[1]);
            askSw.setSelected(QuickCommands.isConfirm(cur));
            askSw.onChange(v -> { });

            rows.setOpaque(false);
            rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));

            for (String line : QuickCommands.splitMulti(cur[2])) addRow(line);
            if (rowList.isEmpty()) addRow("");

            JScrollPane sp = new JScrollPane(rows);
            listScroll = sp;
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.setOpaque(false);
            sp.getViewport().setOpaque(false);
            sp.getVerticalScrollBar().setUnitIncrement(18);
            Ui.slimScroll(sp, new Color(0, 0, 0, 0));

            Btn plus = new Btn("再加一条命令", Icons.Kind.PLUS, Btn.Variant.SOFT).height(32).padX(14);
            plus.addActionListener(e -> {
                    addRow("");
                scrollToEnd(sp);
                rowList.get(rowList.size() - 1).field.requestFocusInWindow();
            });
            Btn bulk = new Btn("批量粘贴", Icons.Kind.PASTE, Btn.Variant.GHOST).height(32).padX(12);
            bulk.addActionListener(e -> new BulkSheet().setVisible(true));

            JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
            tools.setOpaque(false);
            tools.add(plus);
            tools.add(bulk);

            tools.setAlignmentX(Component.LEFT_ALIGNMENT);
            JPanel listBox = new JPanel();
            listBox.setOpaque(false);
            listBox.setLayout(new BoxLayout(listBox, BoxLayout.Y_AXIS));
            sp.setAlignmentX(Component.LEFT_ALIGNMENT);
            listBox.add(sp);
            listBox.add(Box.createVerticalStrut(10));
            listBox.add(tools);
            JPanel listTop = new JPanel(new BorderLayout());
            listTop.setOpaque(false);
            listTop.add(listBox, BorderLayout.NORTH);

            JPanel cmdBox = new JPanel(new BorderLayout(0, 6));
            cmdBox.setOpaque(false);
            cmdBox.add(caption("命令"), BorderLayout.NORTH);
            cmdBox.add(listTop, BorderLayout.CENTER);
            syncListHeight();

            JPanel top = new JPanel(new BorderLayout(0, 12));
            top.setOpaque(false);

            JPanel l1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
            l1.setOpaque(false);
            l1.add(caption("厂商"));
            l1.add(vendor);
            JPanel askRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            askRow.setOpaque(false);
            askRow.add(askSw);
            JLabel askLb = new JLabel("发送前确认");
            askLb.setFont(Ui.sans(12));
            askLb.setForeground(Ui.SUB);
            askRow.add(askLb);
            l1.add(Box.createHorizontalStrut(6));
            l1.add(askRow);
            top.add(l1, BorderLayout.NORTH);

            JPanel l2 = new JPanel(new BorderLayout(0, 6));
            l2.setOpaque(false);
            l2.add(caption("名称"), BorderLayout.NORTH);
            l2.add(name, BorderLayout.CENTER);
            top.add(l2, BorderLayout.CENTER);

            JPanel all = new JPanel(new BorderLayout(0, 14));
            all.setOpaque(false);
            all.add(top, BorderLayout.NORTH);
            all.add(cmdBox, BorderLayout.CENTER);
            setBody(all);

            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(e -> dispose());
            Btn ok = new Btn("保存", Btn.Variant.PRIMARY).height(34).padX(22).bold();
            ok.addActionListener(e -> apply(cur));
            f.add(cancel);
            f.add(ok);
        }

        /** 命令区高度跟着框数长，最多 5 个框高，再多就滚动 */
        private void syncListHeight() {
            if (listScroll == null) return;
            int rowsShown = Math.max(1, Math.min(rowList.size(), 5));
            int h = rowsShown * 42 + 2;
            Dimension old = listScroll.getPreferredSize();
            if (old.height == h && old.width > 0) return;
            listScroll.setPreferredSize(new Dimension(Math.max(200, old.width), h));
            listScroll.revalidate();
            if (listScroll.getParent() != null) {
                listScroll.getParent().revalidate();
                listScroll.getParent().repaint();
            }
        }

        private void scrollToEnd(JScrollPane sp) {
            SwingUtilities.invokeLater(() -> {
                JScrollBar b = sp.getVerticalScrollBar();
                b.setValue(b.getMaximum());
            });
        }

        private JLabel caption(String t) {
            JLabel l = new JLabel(t);
            l.setFont(Ui.sans(12));
            l.setForeground(Ui.SUB);
            return l;
        }

        /** 加一个命令框；返回这一行的输入框 */
        private Field addRow(String text) {
            Row row = new Row();
            row.field.setText(text);
            rowList.add(row);
            rows.add(row);
            syncListHeight();
            rows.revalidate();
            rows.repaint();
            return row.field;
        }

        private void removeRow(Row row) {
            if (rowList.size() <= 1) {
                row.field.setText("");
                return;
            }
            rowList.remove(row);
            rows.remove(row);
            rows.revalidate();
            rows.repaint();
            syncListHeight();
        }

        /** 粘贴识别：整体换掉下面的框（已有内容先问一声） */
        private void fillRows(java.util.List<String> lines) {
            for (Row r : new java.util.ArrayList<Row>(rowList)) {
                rowList.remove(r);
                rows.remove(r);
            }
            for (String l : lines) addRow(l);
            if (rowList.isEmpty()) addRow("");
            rows.revalidate();
            rows.repaint();
            syncListHeight();
        }

        private java.util.List<String> currentLines() {
            java.util.List<String> out = new java.util.ArrayList<String>();
            for (Row r : rowList) {
                String t = r.field.getText().trim();
                if (!t.isEmpty()) out.add(t);
            }
            return out;
        }

        private boolean hasContent() {
            for (Row r : rowList) if (!r.field.getText().trim().isEmpty()) return true;
            return false;
        }

        private void apply(String[] cur) {
            String vendorName = vendor.getSelected();
            String n = name.getText().trim();
            java.util.List<String> lines = currentLines();
            if (lines.isEmpty()) {
                Toast.show(this, "命令内容不能为空");
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (String l : lines) {
                if (sb.length() > 0) sb.append(QuickCommands.MULTI);
                sb.append(l);
            }
            String b = sb.toString();
            if (n.isEmpty()) {
                String first = lines.get(0);
                n = first.length() > 12 ? first.substring(0, 12) : first;
            }
            boolean ask = askSw.isSelected();
            int idx = qc.indexOf(cur[0], cur[1], cur[2]);
            if (idx >= 0) qc.update(idx, vendorName, n, b, ask);
            else qc.add(vendorName, n, b, ask);
            saved = true;
            dispose();
        }

        // ---------------- 一行：拖动点 + 输入框 + 删除 ----------------

        private class Row extends JPanel {
            final Field field;
            final Grip grip;

            Row() {
                super(new BorderLayout(8, 0));
                setOpaque(false);
                field = new Field("例如 display current-configuration", Ui.mono(12), 34);
                grip = new Grip();
                JLabel del = new JLabel("×");
                del.setFont(Ui.sans(16));
                del.setForeground(Ui.FAINT);
                del.setHorizontalAlignment(SwingConstants.CENTER);
                del.setPreferredSize(new Dimension(28, 34));
                del.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                del.addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { del.setForeground(Ui.TEXT); }
                    @Override public void mouseExited(MouseEvent e) { del.setForeground(Ui.FAINT); }
                    @Override public void mouseClicked(MouseEvent e) { removeRow(Row.this); }
                });
                add(grip, BorderLayout.WEST);
                add(field, BorderLayout.CENTER);
                add(del, BorderLayout.EAST);
                setBorder(new EmptyBorder(0, 0, 8, 0));
                setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
                setAlignmentX(Component.LEFT_ALIGNMENT);
            }
        }

        /** 左边的小拖动点：按住上下拖，松在哪就插到哪。 */
        private class Grip extends JComponent {
            private boolean hover;
            private boolean on;

            Grip() {
                setOpaque(false);
                setPreferredSize(new Dimension(18, 34));
                setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                    @Override public void mousePressed(MouseEvent e) {
                        dragging = rowOf(Grip.this);
                        on = true;
                        repaint();
                    }
                    @Override public void mouseReleased(MouseEvent e) {
                        dragging = null;
                        on = false;
                        repaint();
                    }
                });
                addMouseMotionListener(new MouseMotionAdapter() {
                    @Override public void mouseDragged(MouseEvent e) {
                        if (dragging == null) return;
                        Point p = SwingUtilities.convertPoint(Grip.this, e.getPoint(), rows);
                        int to = indexForY(p.y);
                        int from = rowList.indexOf(dragging);
                        if (to < 0 || from < 0 || to == from) return;
                        rowList.remove(from);
                        rows.remove(dragging);
                        rowList.add(to, dragging);
                        rows.add(dragging, to);
                        rows.revalidate();
                        rows.repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                int w = getWidth(), h = getHeight();
                g.setColor(on ? Ui.ACCENT : (hover ? Ui.SUB : Ui.FAINT));
                int cx = w / 2;
                for (int r = -1; r <= 1; r++) {
                    for (int c = 0; c < 2; c++) {
                        g.fillOval(cx - 5 + c * 6, h / 2 + r * 6 - 2, 4, 4);
                    }
                }
                g.dispose();
            }
        }

        private Row rowOf(Component c) {
            for (Row r : rowList) if (SwingUtilities.isDescendingFrom(c, r)) return r;
            return null;
        }

        /** 按鼠标 y 算出该插到第几个 */
        private int indexForY(int y) {
            for (int i = 0; i < rowList.size(); i++) {
                Row r = rowList.get(i);
                if (y < r.getY() + r.getHeight() / 2) return i;
            }
            return rowList.size() - 1;
        }

        /** 随视口宽度伸缩的行容器 */
        private class RowsPanel extends JPanel implements Scrollable {
            @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
            @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
            @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
                return Math.max(1, r.height - 40);
            }
            @Override public boolean getScrollableTracksViewportWidth() { return true; }
            @Override public boolean getScrollableTracksViewportHeight() { return false; }
        }

        // ---------------- 批量粘贴 ----------------

        private class BulkSheet extends Sheet {
            private final JTextArea area;

            BulkSheet() {
                super(EditSheet.this, "批量粘贴多条命令",
                        "从聊天记录、文档里粘一堆命令进来，自动拆成一行一条", 620, 460);
                area = new JTextArea();
                area.setFont(Ui.mono(12));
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

                JLabel note = new JLabel("空行会自动跳过；以 # 或 ! 开头的注释行也会跳过（最多 60 条）");
                note.setFont(Ui.sans(11));
                note.setForeground(Ui.FAINT);
                note.setBorder(new EmptyBorder(8, 2, 0, 0));

                JPanel v = new JPanel(new BorderLayout(0, 4));
                v.setOpaque(false);
                v.add(sp, BorderLayout.CENTER);
                v.add(note, BorderLayout.SOUTH);
                setBody(v);

                JPanel f = footer();
                Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
                cancel.addActionListener(e -> dispose());
                Btn ok = new Btn("识别并拆成一行一条", Btn.Variant.PRIMARY).height(34).padX(20).bold();
                ok.addActionListener(e -> split());
                f.add(cancel);
                f.add(ok);
            }

            private void split() {
                java.util.List<String> lines = new java.util.ArrayList<String>();
                for (String raw : area.getText().split("[\r\n]+")) {
                    String t = raw.trim();
                    if (t.isEmpty()) continue;
                    if (t.startsWith("#") || t.startsWith("!")) continue;
                    lines.add(t);
                    if (lines.size() >= 60) break;
                }
                if (lines.isEmpty()) {
                    Toast.show(this, "没识别到命令");
                    return;
                }
                if (hasContent() && ConfirmDialog.confirm(EditSheet.this, "确认",
                        "下面已经有 " + currentLines().size() + " 个命令框，用粘贴的 "
                                + lines.size() + " 条整体替换？", "替换", true) == false) {
                    return;
                }
                dispose();
                fillRows(lines);
            }
        }
    }
}
