package com.doubao.usbt;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.List;

/** 日志面板：自动记录与手动保存分组，可查看、另存、删除。 */
public class LogsDialog extends JDialog {

    private final Main main;
    private final Logs logs;
    private JList<String[]> autoList;
    private JList<String[]> manList;
    private DefaultListModel<String[]> autoModel;
    private DefaultListModel<String[]> manModel;

    public LogsDialog(Main main) {
        super(main, "日志", false);
        this.main = main;
        this.logs = main.logs;
        setSize(680, 540);
        setLocationRelativeTo(main);
        Ui.styleDialog(this);
        build();
        refresh();
    }

    private void build() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(Ui.BG);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        autoModel = new DefaultListModel<>();
        manModel = new DefaultListModel<>();
        autoList = new JList<>(autoModel);
        manList = new JList<>(manModel);
        styleList(autoList);
        styleList(manList);
        autoList.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) preview(autoList);
            }
        });
        manList.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) preview(manList);
            }
        });

        JPanel left = new JPanel(new BorderLayout(6, 6));
        left.setBackground(Ui.BG);
        left.add(Ui.label("自动记录", 14, Ui.TEXT), BorderLayout.NORTH);
        left.add(new JScrollPane(autoList), BorderLayout.CENTER);

        JPanel right = new JPanel(new BorderLayout(6, 6));
        right.setBackground(Ui.BG);
        right.add(Ui.label("手动保存", 14, Ui.TEXT), BorderLayout.NORTH);
        right.add(new JScrollPane(manList), BorderLayout.CENTER);

        JPanel lists = new JPanel(new GridLayout(1, 2, 10, 0));
        lists.setBackground(Ui.BG);
        lists.add(left);
        lists.add(right);
        root.add(lists, BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        btns.setBackground(Ui.BG);
        JButton view = Ui.accentButton("查看");
        view.addActionListener(e -> preview(activeList()));
        JButton export = Ui.button("另存", Ui.ACCENT);
        export.addActionListener(e -> exportSelected());
        JButton del = Ui.button("删除", Ui.DANGER);
        del.addActionListener(e -> deleteSelected());
        JButton saveNow = Ui.button("保存当前屏幕", Ui.TEXT);
        saveNow.addActionListener(e -> saveNow());
        btns.add(view);
        btns.add(export);
        btns.add(del);
        btns.add(saveNow);
        root.add(btns, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private void styleList(JList<String[]> l) {
        l.setBackground(Ui.CARD);
        l.setForeground(Ui.TEXT);
        l.setSelectionBackground(Ui.ACCENT_SOFT);
        l.setSelectionForeground(Ui.TEXT);
        l.setCellRenderer(new Renderer());
    }

    private void refresh() {
        autoModel.clear();
        manModel.clear();
        logs.adoptOrphans();
        for (String[] e : logs.index()) {
            if (logs.isAuto(e)) autoModel.addElement(e);
            else manModel.addElement(e);
        }
    }

    private JList<String[]> activeList() {
        return autoList.getSelectedIndex() >= 0 ? autoList : manList;
    }

    private String[] selected() {
        JList<String[]> l = activeList();
        return l.getSelectedValue();
    }

    private void preview(JList<String[]> l) {
        String[] e = l.getSelectedValue();
        if (e == null) return;
        String text = logs.read(e[2]);
        JTextArea area = new JTextArea(text);
        area.setFont(Ui.mono(13));
        area.setEditable(false);
        area.setBackground(Ui.TERM_BG);
        area.setForeground(Ui.TERM_FG);
        JScrollPane sp = new JScrollPane(area);
        sp.setPreferredSize(new Dimension(620, 420));
        JOptionPane.showMessageDialog(this, sp, e[1], JOptionPane.PLAIN_MESSAGE);
    }

    private void exportSelected() {
        String[] e = selected();
        if (e == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(e[1].replaceAll("[\\\\/:*?\"<>|]", "_") + ".txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.write(fc.getSelectedFile().toPath(),
                    logs.read(e[2]).getBytes(Charset.forName("UTF-8")));
            JOptionPane.showMessageDialog(this, "已另存到：" + fc.getSelectedFile().getAbsolutePath(),
                    "完成", JOptionPane.INFORMATION_MESSAGE);
        } catch (Throwable t) {
            JOptionPane.showMessageDialog(this, "保存失败：" + t.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void deleteSelected() {
        String[] e = selected();
        if (e == null) return;
        if (JOptionPane.showConfirmDialog(this, "删除日志「" + e[1] + "」？", "确认",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            logs.delete(e[0], e[2]);
            refresh();
        }
    }

    private void saveNow() {
        String text = main.terminalText();
        if (text.trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "当前屏幕还没有内容", "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String name = JOptionPane.showInputDialog(this, "保存为（可留空用设备名）");
        String title = logs.saveManual(name, main.deviceName(), text);
        if (title != null) JOptionPane.showMessageDialog(this, "已保存：" + title, "完成", JOptionPane.INFORMATION_MESSAGE);
        refresh();
    }

    private static class Renderer extends JLabel implements ListCellRenderer<String[]> {
        Renderer() {
            setOpaque(true);
            setBorder(new EmptyBorder(6, 8, 6, 8));
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String[]> list, String[] e,
                                                      int index, boolean sel, boolean focus) {
            setText(e[1]);
            setForeground(sel ? Ui.TEXT : Ui.TEXT);
            setBackground(sel ? Ui.ACCENT_SOFT : Ui.CARD);
            setToolTipText(e[2]);
            return this;
        }
    }
}
