package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 主题化文件选择 / 保存对话框：替换原生 JFileChooser，和应用深浅主题统一。
 * 保存：可进入目录、填文件名；打开：选一个文件。返回选中的 File，取消返回 null。
 */
public class FilePickerDialog extends Sheet {

    private final boolean save;
    private final boolean dirMode;
    private File currentDir;
    private File result;

    private final DefaultListModel<File> model = new DefaultListModel<>();
    private final JList<File> list;
    private final Field nameField;
    private final JLabel pathLabel;

    private FilePickerDialog(Window owner, boolean save, boolean dirMode, String defaultName, String startDirName) {
        super(owner, save ? "保存" : (dirMode ? "选择文件夹" : "打开"),
                save ? "选择保存位置和文件名" : (dirMode ? "选择一个文件夹作为共享目录" : "选择要打开的文件"),
                640, 520, true);
        this.save = save;
        this.dirMode = dirMode;
        this.currentDir = startDir(startDirName);

        list = new JList<>(model);
        Ui.styleList(list);
        list.setFixedCellHeight(42);
        list.setCellRenderer(new FileRenderer());
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                File sel = list.getSelectedValue();
                if (sel == null) return;
                if (sel.isDirectory()) {
                    if (e.getClickCount() == 2) {
                        if (dirMode) openPick();
                        else navigate(sel);
                    }
                } else {
                    nameField.setText(sel.getName());
                    if (e.getClickCount() == 2) {
                        if (save) confirm();
                        else openPick();
                    }
                }
            }
        });

        nameField = new Field("", Ui.sans(13), 36);
        nameField.setText(defaultName == null ? "" : defaultName);
        pathLabel = new JLabel("");
        pathLabel.setFont(Ui.mono(11));
        pathLabel.setForeground(Ui.FAINT);

        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);

        JPanel nav = new JPanel(new BorderLayout(10, 0));
        nav.setOpaque(false);
        JPanel navLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        navLeft.setOpaque(false);
        Btn up = new Btn("上一级", Icons.Kind.CHEVRON_UP, Btn.Variant.GHOST).height(32).padX(12);
        up.addActionListener(e -> goUp());
        Btn home = new Btn("主目录", Icons.Kind.HIST, Btn.Variant.GHOST).height(32).padX(12);
        home.addActionListener(e -> navigate(new File(System.getProperty("user.home"))));
        navLeft.add(up);
        navLeft.add(home);
        nav.add(navLeft, BorderLayout.WEST);
        nav.add(pathLabel, BorderLayout.CENTER);
        body.add(nav, BorderLayout.NORTH);

        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        Ui.slimScroll(sp, Ui.CARD);
        Card card = new Card(new BorderLayout()).radius(11);
        card.add(sp, BorderLayout.CENTER);
        body.add(card, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        JLabel cap = new JLabel(save ? "文件名" : "选中文件");
        cap.setFont(Ui.sans(12));
        cap.setForeground(Ui.SUB);
        bottom.add(cap, BorderLayout.NORTH);
        bottom.add(nameField, BorderLayout.CENTER);
        body.add(bottom, BorderLayout.SOUTH);

        setBody(body);

        JPanel f = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> dispose());
        String okLabel = save ? "保存" : (dirMode ? "选择文件夹" : "打开");
        Btn ok = new Btn(okLabel, Btn.Variant.PRIMARY).height(34).padX(20).bold();
        ok.addActionListener(e -> {
            if (save) confirm();
            else openPick();
        });
        f.add(cancel);
        f.add(ok);

        load();
        SwingUtilities.invokeLater(() -> nameField.requestFocusInWindow());
    }

    /** 保存文件到当前目录 + 文件名。 */
    public static File save(Window owner, String defaultName) {
        FilePickerDialog d = new FilePickerDialog(owner, true, false, defaultName, "Downloads");
        d.setVisible(true);
        return d.result;
    }

    /** 打开一个文件。 */
    public static File open(Window owner) {
        FilePickerDialog d = new FilePickerDialog(owner, false, false, "", "Downloads");
        d.setVisible(true);
        return d.result;
    }

    /** 选择一个文件夹。 */
    public static File openDir(Window owner) {
        FilePickerDialog d = new FilePickerDialog(owner, false, true, "", "Downloads");
        d.setVisible(true);
        return d.result;
    }

    private static File startDir(String dirName) {
        File base = dirName == null ? null : new File(System.getProperty("user.home"), dirName);
        if (base != null && base.isDirectory()) return base;
        return new File(System.getProperty("user.home"));
    }

    private void load() {
        model.clear();
        List<File> dirs = new ArrayList<>();
        List<File> files = new ArrayList<>();
        File[] kids = currentDir == null ? new File[0] : currentDir.listFiles();
        if (kids != null) {
            for (File f : kids) {
                if (f.getName().startsWith(".")) continue;
                if (f.isDirectory()) dirs.add(f);
                else files.add(f);
            }
        }
        dirs.sort((a, b) -> a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT)));
        files.sort((a, b) -> a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT)));
        for (File f : dirs) model.addElement(f);
        if (!dirMode) for (File f : files) model.addElement(f);
        pathLabel.setText(currentDir == null ? "" : currentDir.getAbsolutePath());
    }

    private void navigate(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        currentDir = dir;
        load();
    }

    private void goUp() {
        if (currentDir == null) return;
        File p = currentDir.getParentFile();
        if (p != null) navigate(p);
    }

    private void confirm() {
        String n = nameField.getText().trim();
        if (n.isEmpty()) {
            Toast.show(this, "先填文件名");
            return;
        }
        result = new File(currentDir, n);
        dispose();
    }

    private void openPick() {
        File sel = list.getSelectedValue();
        if (dirMode) {
            if (sel == null || !sel.isDirectory()) {
                Toast.show(this, "先选择一个文件夹");
                return;
            }
            result = sel;
            dispose();
            return;
        }
        if (sel == null || sel.isDirectory()) {
            Toast.show(this, "先选择一个文件");
            return;
        }
        result = sel;
        dispose();
    }

    /** 列表行：文件夹 / 文件图标 + 名称 + 右侧类型。 */
    private static class FileRenderer extends JComponent implements ListCellRenderer<File> {
        private File entry;
        private boolean selected;

        @Override
        public Component getListCellRendererComponent(JList<? extends File> l, File value,
                                                      int index, boolean sel, boolean focus) {
            this.entry = value;
            this.selected = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(220, 42);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (selected) Ui.fill(g, 4, 3, w - 8, h - 6, 8, Ui.ACCENT_SOFT);
            boolean dir = entry.isDirectory();
            Icons.draw(g, dir ? Icons.Kind.FOLDER : Icons.Kind.DOC, 14, h / 2.0 - 9, 18,
                    selected ? Ui.ACCENT : Ui.SUB);

            g.setFont(Ui.sans(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(selected ? Ui.TEXT : Ui.TEXT);
            g.drawString(Ui.ellipsize(entry.getName(), fm, w - 150), 44,
                    (float) (h / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));

            g.setFont(Ui.sans(11));
            g.setColor(Ui.FAINT);
            String tag = dir ? "文件夹" : sizeLabel(entry.length());
            FontMetrics tm = g.getFontMetrics();
            g.drawString(tag, w - tm.stringWidth(tag) - 16,
                    (float) (h / 2.0 + (tm.getAscent() - tm.getDescent()) / 2.0));
            g.dispose();
        }

        private static String sizeLabel(long bytes) {
            if (bytes < 1024) return bytes + " B";
            if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
            return String.format("%.1f MB", bytes / (1024.0 * 1024));
        }
    }
}
