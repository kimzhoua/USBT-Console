package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 纯文本查看器：等宽字体、可选中复制，用于查看日志 / 导出预览。 */
public class TextViewer extends Sheet {

    public TextViewer(Window owner, String title, String subtitle, String text) {
        super(owner, title, subtitle, 760, 620, true);

        JTextArea area = new JTextArea(text);
        area.setFont(Ui.mono(12));
        area.setForeground(Ui.TERM_FG);
        area.setBackground(Ui.TERM_BG);
        area.setCaretColor(Ui.ACCENT);
        area.setSelectionColor(Ui.SELECTION);
        area.setSelectedTextColor(Color.WHITE);
        area.setEditable(false);
        area.setBorder(new EmptyBorder(14, 16, 14, 16));
        area.setCaretPosition(0);

        // 明确绑定复制快捷键：⌘C 与 ⌃C 都认，免得选了字按下去没反应
        bind(area, "meta C", "copy");
        bind(area, "ctrl C", "copy");
        bind(area, "meta A", "select-all");
        bind(area, "ctrl A", "select-all");
        area.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) { maybePopup(e, area); }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) { maybePopup(e, area); }
        });

        JScrollPane sp = new JScrollPane(area);
        sp.setBorder(BorderFactory.createLineBorder(Ui.LINE));
        Ui.slimScroll(sp, Ui.TERM_BG);

        Card card = new Card(new BorderLayout()).radius(11);
        card.add(sp, BorderLayout.CENTER);
        setBody(card);

        JPanel f = footer();
        footerLeft().add(info(text));
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(22);
        close.addActionListener(e -> dispose());
        Btn copy = new Btn("复制全文", Icons.Kind.COPY, Btn.Variant.SOFT).height(34).padX(14);
        copy.addActionListener(e -> copyToClipboard(area, area.getText()));
        Btn copySel = new Btn("复制选中", Btn.Variant.GHOST).height(34).padX(14);
        copySel.addActionListener(e -> {
            String sel = area.getSelectedText();
            if (sel == null || sel.isEmpty()) {
                Toast.show(this, "先在正文里选一段文字");
                return;
            }
            copyToClipboard(area, sel);
        });
        f.add(copySel);
        f.add(copy);
        f.add(close);
    }

    private void bind(JTextArea area, String key, String action) {
        area.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), action);
    }

    /** 右键 / Ctrl 点击：给一张「复制 / 全选」菜单，习惯用鼠标的人也有出路。 */
    private void maybePopup(java.awt.event.MouseEvent e, JTextArea area) {
        if (!e.isPopupTrigger()) return;
        JPopupMenu pop = new JPopupMenu();
        JMenuItem cp = new JMenuItem("复制");
        cp.addActionListener(a -> {
            String sel = area.getSelectedText();
            if (sel == null || sel.isEmpty()) return;
            copyToClipboard(area, sel);
        });
        JMenuItem all = new JMenuItem("全选");
        all.addActionListener(a -> area.selectAll());
        pop.add(cp);
        pop.add(all);
        pop.show(area, e.getX(), e.getY());
    }

    private void copyToClipboard(JTextArea area, String s) {
        if (s == null || s.isEmpty()) return;
        java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(s);
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
        Toast.show(this, "已复制 " + s.length() + " 个字符");
    }

    private JLabel info(String text) {
        int lines = text.isEmpty() ? 0 : text.split("\n", -1).length;
        JLabel l = new JLabel(lines + " 行 · " + text.length() + " 字符");
        l.setFont(Ui.sans(11));
        l.setForeground(Ui.FAINT);
        l.setBorder(new EmptyBorder(8, 2, 0, 0));
        return l;
    }
}
