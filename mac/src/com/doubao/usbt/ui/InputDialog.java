package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import java.awt.*;

/**
 * 主题化的单行输入弹窗：替代 Swing 默认的 JOptionPane.showInputDialog（默认 Metal 外观、绿色问号图标）。
 * 与主窗口同一套配色、圆角输入框和主/次按钮；确定返回输入文本，取消返回 null。
 */
public class InputDialog extends Sheet {

    private final Field field;
    private String result;

    private InputDialog(Window owner, String title, String subtitle, String label,
                        String placeholder, String def, String okText) {
        super(owner, title, subtitle, 480, 244, true);

        field = new Field(placeholder, Ui.sans(13), 36);
        field.setPreferredSize(new Dimension(420, 36));
        if (def != null && !def.isEmpty()) field.setText(def);

        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(field, BorderLayout.NORTH);
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        JLabel cap = new JLabel(label);
        cap.setFont(Ui.sans(12));
        cap.setForeground(Ui.SUB);
        cap.setAlignmentX(Component.LEFT_ALIGNMENT);
        holder.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(cap);
        body.add(Box.createVerticalStrut(10));
        body.add(holder);
        body.add(Box.createVerticalGlue());
        setBody(body);

        JPanel f = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> { result = null; dispose(); });
        Btn ok = new Btn(okText, Btn.Variant.PRIMARY).height(34).padX(22).bold();
        ok.addActionListener(e -> { result = field.getText().trim(); dispose(); });
        // 回车等同点确定
        field.addActionListener(e -> { result = field.getText().trim(); dispose(); });
        f.add(cancel);
        f.add(ok);

        SwingUtilities.invokeLater(() -> field.requestFocusInWindow());
    }

    /** 弹出输入框，阻塞到关闭；返回 null 表示取消，返回空串表示留空确定。 */
    public static String show(Window owner, String title, String subtitle, String label,
                              String placeholder, String def, String okText) {
        InputDialog d = new InputDialog(owner, title, subtitle, label, placeholder, def, okText);
        d.setVisible(true);
        return d.result;
    }

    public static String show(Window owner, String title, String subtitle, String placeholder, String def) {
        return show(owner, title, subtitle, "内容", placeholder, def, "确定");
    }
}
