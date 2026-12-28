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
        area.setSelectionColor(new Color(0x2C4B80));
        area.setSelectedTextColor(Color.WHITE);
        area.setEditable(false);
        area.setBorder(new EmptyBorder(14, 16, 14, 16));
        area.setCaretPosition(0);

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
        copy.addActionListener(e -> {
            java.awt.datatransfer.StringSelection sel =
                    new java.awt.datatransfer.StringSelection(area.getText());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
            Toast.show(this, "已复制 " + area.getText().length() + " 个字符");
        });
        f.add(copy);
        f.add(close);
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
