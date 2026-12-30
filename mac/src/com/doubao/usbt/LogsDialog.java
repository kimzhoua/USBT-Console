package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 日志：自动记录与手动保存分开管理，可查看、另存、删除。 */
public class LogsDialog extends Sheet {

    private final Main main;
    private final Logs logs;
    private JList<String[]> autoList;
    private JList<String[]> manList;
    private DefaultListModel<String[]> autoModel;
    private DefaultListModel<String[]> manModel;
    private JLabel autoCount;
    private JLabel emptyAuto;
    private JLabel emptyMan;
    private JLabel manCount;

    public LogsDialog(Main main) {
        super(main, "会话日志", "连接后自动记录，断开归档；双击条目可预览", 860, 580);
        this.main = main;
        this.logs = main.logs;
        setBody(body());
        JPanel f = footer();
        footerLeft().add(hint("自动记录完整保存整段会话，不受终端 6 万字符上限影响；各保留最近 100 份"));
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(20);
        close.addActionListener(e -> dispose());
        Btn purge = new Btn("全部删除", Icons.Kind.TRASH, Btn.Variant.DANGER).height(34).padX(14);
        purge.addActionListener(e -> purgeAll());
        Btn saveNow = new Btn("保存当前屏幕", Icons.Kind.DOC, Btn.Variant.PRIMARY).height(34).padX(14);
        saveNow.addActionListener(e -> saveNow());
        f.add(saveNow);
        f.add(purge);
        f.add(close);
        refresh();
    }

    private JLabel hint(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.sans(11));
        l.setForeground(Ui.FAINT);
        l.setBorder(new EmptyBorder(8, 2, 0, 0));
        return l;
    }

    private JComponent body() {
        autoModel = new DefaultListModel<>();
        manModel = new DefaultListModel<>();
        autoList = new JList<>(autoModel);
        manList = new JList<>(manModel);
        for (JList<String[]> l : new JList[]{autoList, manList}) {
            Ui.styleList(l);
            l.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            l.setFixedCellHeight(44);
            l.setCellRenderer(new LogRenderer());
            l.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2) preview(l);
                }
            });
        }

        autoCount = countLabel("");
        manCount = countLabel("");
        emptyAuto = emptyLabel("还没有自动记录，连接设备后自动开始");
        emptyMan = emptyLabel("没有手动保存，点下方「保存当前屏幕」");

        JPanel cols = new JPanel(new GridLayout(1, 2, 12, 0));
        cols.setOpaque(false);
        cols.add(column("自动记录", autoCount, autoList, true));
        cols.add(column("手动保存", manCount, manList, false));
        return cols;
    }

    private JLabel emptyLabel(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.FAINT);
        return l;
    }

    private JLabel countLabel(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.sans(11));
        l.setForeground(Ui.FAINT);
        return l;
    }

    private JComponent column(String title, JLabel count, JList<String[]> list, boolean auto) {
        Card card = new Card(new BorderLayout()).radius(11);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(10, 14, 8, 10));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        JLabel t = new JLabel(title);
        t.setFont(Ui.sansBold(13));
        t.setForeground(Ui.TEXT);
        left.add(t);
        left.add(count);
        head.add(left, BorderLayout.WEST);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        tools.setOpaque(false);
        Btn view = iconBtn(Icons.Kind.SEARCH, "查看");
        view.addActionListener(e -> preview(list));
        Btn export = iconBtn(Icons.Kind.COPY, "另存为文本");
        export.addActionListener(e -> exportSelected(list));
        Btn zip = iconBtn(Icons.Kind.DOC, "多选后打包成 zip");
        zip.addActionListener(e -> exportPicked(list));
        Btn del = iconBtn(Icons.Kind.TRASH, "删除");
        del.addActionListener(e -> deleteSelected(list));
        tools.add(view);
        tools.add(export);
        tools.add(zip);
        tools.add(del);
        head.add(tools, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        Ui.slimScroll(sp, Ui.CARD);

        JLabel empty = auto ? emptyAuto : emptyMan;
        empty.setHorizontalAlignment(SwingConstants.LEFT);
        empty.setBorder(new EmptyBorder(6, 14, 12, 12));
        card.add(sp, BorderLayout.CENTER);
        card.add(empty, BorderLayout.SOUTH);
        return card;
    }

    private Btn iconBtn(Icons.Kind icon, String tip) {
        Btn b = new Btn("", icon, Btn.Variant.QUIET).height(28).padX(8);
        b.setToolTipText(tip);
        return b;
    }

    private void refresh() {
        autoModel.clear();
        manModel.clear();
        logs.adoptOrphans();
        for (String[] e : logs.index()) {
            if (logs.isAuto(e)) autoModel.addElement(e);
            else manModel.addElement(e);
        }
        updateCounts();
    }

    private void updateCounts() {
        autoCount.setText("· " + autoModel.size());
        manCount.setText("· " + manModel.size());
        emptyAuto.setVisible(autoModel.isEmpty());
        emptyMan.setVisible(manModel.isEmpty());
    }

    /** 全部删除：先选范围，再确认一次 */
    private void purgeAll() {
        int[] n = logs.counts();
        if (n[0] + n[1] == 0) {
            Toast.show(this, "没有日志可删");
            return;
        }
        String[] opts = {
                "自动记录的日志 · " + n[0] + " 条",
                "手动保存的日志 · " + n[1] + " 条",
                "全部日志 · " + (n[0] + n[1]) + " 条",
                "取消"};
        int pick = ConfirmDialog.choose(this, "删除日志", "先选一类。删掉就找不回来了。", opts, 3);
        if (pick < 0 || pick == 3) return;
        String scope = pick == 0 ? "a" : (pick == 1 ? "m" : "all");
        int count = pick == 0 ? n[0] : (pick == 1 ? n[1] : n[0] + n[1]);
        String what = pick == 0 ? "自动记录的日志" : (pick == 1 ? "手动保存的日志" : "全部日志");
        boolean ok = ConfirmDialog.confirm(this, "确定删除？",
                "将删除 " + count + " 条" + what + "，删掉后无法恢复。", "删除", true);
        if (!ok) return;
        int gone = logs.purge(scope);
        refresh();
        Toast.show(this, "已删除 " + gone + " 条日志");
    }

    private String[] selected(JList<String[]> l) {
        return l.getSelectedValue();
    }

    private void preview(JList<String[]> l) {
        String[] e = selected(l);
        if (e == null) {
            Toast.show(this, "先选择一个条目");
            return;
        }
        new TextViewer(this, e[1], e[2], logs.read(e[2])).setVisible(true);
    }

    private void exportSelected(JList<String[]> l) {
        String[] e = selected(l);
        if (e == null) {
            Toast.show(this, "先选择一个条目");
            return;
        }
        JFileChooser fc = new JFileChooser();
        File dl = new File(System.getProperty("user.home"), "Downloads");
        if (dl.isDirectory()) fc.setCurrentDirectory(dl);
        String base = Logs.stem(e[1]);
        fc.setSelectedFile(new File(base + (base.toLowerCase().endsWith(".txt") ? "" : ".txt")));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.write(fc.getSelectedFile().toPath(),
                    logs.read(e[2]).getBytes(Charset.forName("UTF-8")));
            Toast.show(this, "已另存到 " + fc.getSelectedFile().getName());
        } catch (Throwable t) {
            ConfirmDialog.alert(this, "保存失败", String.valueOf(t.getMessage()));
        }
    }

    /** 多选导出：一条存成 txt，多条打包成一个 zip */
    private void exportPicked(JList<String[]> l) {
        List<String[]> picked = l.getSelectedValuesList();
        if (picked == null || picked.isEmpty()) {
            Toast.show(this, "先选一条或多条日志");
            return;
        }
        if (picked.size() == 1) {
            exportSelected(l);
            return;
        }
        JFileChooser fc = new JFileChooser();
        File dl = new File(System.getProperty("user.home"), "Downloads");
        if (dl.isDirectory()) fc.setCurrentDirectory(dl);
        String stamp = new java.text.SimpleDateFormat("yyMMdd_HHmm").format(new java.util.Date());
        fc.setSelectedFile(new File("USBT日志_" + stamp + "_" + picked.size() + "条.zip"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File out = fc.getSelectedFile();
        if (!out.getName().toLowerCase().endsWith(".zip")) out = new File(out.getPath() + ".zip");
        try {
            int n = 0;
            java.util.HashSet<String> used = new java.util.HashSet<>();
            ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(out.toPath()));
            for (String[] e : picked) {
                String body = logs.read(e[2]);
                if (body == null || body.isEmpty()) continue;
                n++;
                String base = Logs.stem(e[1]);
                // 就用标题当文件名，不带序号；只有重名才补 (2)(3)
                if (base.isEmpty()) base = "log";
                String entryName = base + ".txt";
                int dup = 2;
                while (!used.add(entryName.toLowerCase())) entryName = base + "(" + (dup++) + ").txt";
                z.putNextEntry(new ZipEntry(entryName));
                z.write(body.getBytes(Charset.forName("UTF-8")));
                z.closeEntry();
            }
            z.finish();
            z.close();
            Toast.show(this, "已打包 " + n + " 条到 " + out.getName());
        } catch (Throwable t) {
            ConfirmDialog.alert(this, "打包失败", String.valueOf(t.getMessage()));
        }
    }

    private void deleteSelected(JList<String[]> l) {
        String[] e = selected(l);
        if (e == null) {
            Toast.show(this, "先选择一个条目");
            return;
        }
        if (ConfirmDialog.confirm(this, "确认", "删除日志「" + e[1] + "」？", "删除", true)) {
            logs.delete(e[0], e[2]);
            // 只把这一行摘掉：整页重建会丢滚动位置，看起来就是闪一下
            if (l == autoList) autoModel.removeElement(e);
            else manModel.removeElement(e);
            updateCounts();
        }
    }

    private void saveNow() {
        new SaveSheet().setVisible(true);
    }

    /** 保存面板：选文件名、要不要带时间戳；可存当前屏幕，或从下条命令开始记录。 */
    private class SaveSheet extends Sheet {
        private final Field nameField;
        private final Switch tsSw;

        SaveSheet() {
            super(LogsDialog.this, main.recordingActive() ? "结束记录并保存" : "保存日志",
                    main.recordingActive() ? "正在记录中，结束后存成一份手动日志" :
                            "存当前屏幕内容，或从下条命令开始记录后续收发", 500, 380, true);
            nameField = new Field("例如 核心交换机", Ui.sans(13), 36);
            nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            tsSw = new Switch(main.timestamps());

            JPanel body = new JPanel(new BorderLayout());
            body.setOpaque(false);
            JPanel inner = new JPanel();
            inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
            inner.setOpaque(false);

            JLabel cap = new JLabel("文件名（可留空，留空用设备名）");
            cap.setFont(Ui.sans(12));
            cap.setForeground(Ui.SUB);
            cap.setAlignmentX(Component.LEFT_ALIGNMENT);
            inner.add(cap);
            inner.add(Box.createVerticalStrut(10));
            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.setAlignmentX(Component.LEFT_ALIGNMENT);
            holder.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            holder.add(nameField, BorderLayout.CENTER);
            inner.add(holder);
            inner.add(Box.createVerticalStrut(16));

            JPanel tsRow = new JPanel(new BorderLayout(14, 0));
            tsRow.setOpaque(false);
            tsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            tsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
            JPanel tsLeft = new JPanel();
            tsLeft.setOpaque(false);
            tsLeft.setLayout(new BoxLayout(tsLeft, BoxLayout.Y_AXIS));
            JLabel tsTitle = new JLabel("保存内容带时间戳");
            tsTitle.setFont(Ui.sans(13));
            tsTitle.setForeground(Ui.TEXT);
            JLabel tsDesc = new JLabel("关掉就去掉行首已有的 [时:分:秒] 前缀");
            tsDesc.setFont(Ui.sans(11));
            tsDesc.setForeground(Ui.FAINT);
            tsLeft.add(tsTitle);
            tsLeft.add(Box.createVerticalStrut(3));
            tsLeft.add(tsDesc);
            tsRow.add(tsLeft, BorderLayout.CENTER);
            JPanel tsHolder = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            tsHolder.setOpaque(false);
            tsHolder.add(tsSw);
            tsRow.add(tsHolder, BorderLayout.EAST);
            inner.add(tsRow);
            inner.add(Box.createVerticalStrut(16));

            JLabel note1 = new JLabel("「从下条命令开始记录」记下一条命令之后的收发");
            note1.setFont(Ui.sans(11));
            note1.setForeground(Ui.FAINT);
            note1.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel note2 = new JLabel("直到点「结束记录并保存」或断开连接");
            note2.setFont(Ui.sans(11));
            note2.setForeground(Ui.FAINT);
            note2.setAlignmentX(Component.LEFT_ALIGNMENT);
            inner.add(note1);
            inner.add(Box.createVerticalStrut(3));
            inner.add(note2);
            body.add(inner, BorderLayout.NORTH);
            setBody(body);

            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(e -> dispose());
            if (main.recordingActive()) {
                Btn stop = new Btn("结束记录并保存", Btn.Variant.PRIMARY).height(34).padX(22).bold();
                stop.addActionListener(e -> { main.stopRecording(false); dispose(); refresh(); });
                f.add(cancel);
                f.add(stop);
            } else {
                Btn save = new Btn("保存当前屏幕", Btn.Variant.PRIMARY).height(34).padX(18).bold();
                save.addActionListener(e -> saveCurrent());
                Btn rec = new Btn("从下条命令开始记录", Btn.Variant.SOFT).height(34).padX(16);
                rec.addActionListener(e -> {
                    main.armRecording(nameField.getText().trim(), tsSw.isSelected());
                    dispose();
                    refresh();
                });
                f.add(cancel);
                f.add(rec);
                f.add(save);
            }
            SwingUtilities.invokeLater(() -> nameField.requestFocusInWindow());
        }

        private void saveCurrent() {
            String text = main.terminalText();
            if (text.trim().isEmpty()) {
                Toast.show(LogsDialog.this, "当前屏幕还没有内容");
                dispose();
                return;
            }
            if (!tsSw.isSelected()) text = Main.stripLineTimestamps(text);
            String title = logs.saveManual(nameField.getText().trim(), main.deviceName(), text);
            dispose();
            refresh();
            if (title != null) Toast.show(LogsDialog.this, "已保存：" + title);
        }
    }

    /** 日志行：文档图标 + 标题 + 序号说明。 */
    private static class LogRenderer extends JComponent implements ListCellRenderer<String[]> {
        private String[] entry;
        private boolean selected;

        LogRenderer() {
            setFont(null);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String[]> list, String[] value,
                                                      int index, boolean sel, boolean focus) {
            this.entry = value;
            this.selected = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(220, 44);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (selected) Ui.fill(g, 4, 3, w - 8, h - 6, 8, Ui.ACCENT_SOFT);
            Icons.draw(g, Icons.Kind.DOC, 12, h / 2.0 - 8, 16, selected ? Ui.ACCENT : Ui.FAINT);
            g.setFont(Ui.sans(12));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(selected ? Ui.TEXT : Ui.SUB);
            g.drawString(Ui.ellipsize(entry[1], fm, w - 46), 36,
                    (float) (h / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));
            g.dispose();
        }
    }
}
