package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * 主题化确认 / 选择 / 提示弹窗：替代 Swing 默认 JOptionPane（Metal 外观、系统灰底、原生按钮）。
 * 与主窗口同一套配色、圆角卡片与主/次按钮；阻塞到关闭。
 */
public class ConfirmDialog extends Sheet {

    private boolean result;
    private int choice = -1;
    private final JComponent body;

    private ConfirmDialog(Window owner, String title, String subtitle, int width, int height) {
        super(owner, title, subtitle, width, height, true);
        body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
    }

    /** 是 / 否 确认：点「确定」返回 true，取消 / 关闭返回 false。danger=true 时主按钮用红色。 */
    public static boolean confirm(Window owner, String title, String message, String okText, boolean danger) {
        ConfirmDialog d = new ConfirmDialog(owner, title, null, 460, 250);

        JTextArea msg = message(message);
        d.body.add(msg);
        d.body.add(Box.createVerticalGlue());
        d.setBody(d.body);

        JPanel f = d.footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> { d.result = false; d.dispose(); });
        Btn ok = new Btn(okText, danger ? Btn.Variant.DANGER : Btn.Variant.PRIMARY).height(34).padX(20).bold();
        ok.addActionListener(e -> { d.result = true; d.dispose(); });
        f.add(cancel);
        f.add(ok);

        d.setVisible(true);
        return d.result;
    }

    /** 纯提示：只有一个「知道了」，用于报错 / 说明。 */
    public static void alert(Window owner, String title, String message) {
        ConfirmDialog d = new ConfirmDialog(owner, title, null, 460, 250);
        d.body.add(message(message));
        d.body.add(Box.createVerticalGlue());
        d.setBody(d.body);
        JPanel f = d.footer();
        Btn ok = new Btn("知道了", Btn.Variant.PRIMARY).height(34).padX(22).bold();
        ok.addActionListener(e -> d.dispose());
        f.add(ok);
        d.setVisible(true);
    }

    /** 多选项选择：纵向列出选项按钮；点取消返回 -1。 */
    public static int choose(Window owner, String title, String message, String[] options, int cancelIndex) {
        ConfirmDialog d = new ConfirmDialog(owner, title, null, 480, 360);
        if (message != null && !message.isEmpty()) {
            d.body.add(message(message));
            d.body.add(Box.createVerticalStrut(14));
        }
        for (int i = 0; i < options.length; i++) {
            if (i == cancelIndex) continue;       // 末项「取消」由底部取消按钮承担
            int idx = i;
            Btn b = new Btn(options[i], Btn.Variant.SOFT).height(40).padX(16);
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.addActionListener(e -> { d.choice = idx; d.dispose(); });
            d.body.add(b);
            d.body.add(Box.createVerticalStrut(10));
        }
        JPanel cancelRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        cancelRow.setOpaque(false);
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> { d.choice = -1; d.dispose(); });
        cancelRow.add(cancel);
        d.body.add(Box.createVerticalGlue());
        d.body.add(cancelRow);
        d.setBody(d.body);
        d.footer();
        d.setVisible(true);
        return d.choice;
    }

    private static JTextArea message(String text) {
        JTextArea a = new JTextArea(text == null ? "" : text);
        a.setFont(Ui.sans(13));
        a.setForeground(Ui.TEXT);
        a.setOpaque(false);
        a.setEditable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setBorder(new EmptyBorder(0, 0, 0, 0));
        a.setAlignmentX(Component.LEFT_ALIGNMENT);
        a.setMaximumSize(new Dimension(420, Integer.MAX_VALUE));
        return a;
    }
}
