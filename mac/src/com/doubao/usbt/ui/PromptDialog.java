package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** 单行文本输入弹窗：用于新建 / 重命名文件夹等；确定返回文本，取消返回 null。 */
public class PromptDialog extends Sheet {

    private String result;

    private PromptDialog(Window owner, String title, String placeholder, String initial) {
        super(owner, title, null, 460, 250, true);

        Field f = new Field(placeholder, Ui.sans(13), 36);
        if (initial != null && !initial.isEmpty()) f.setText(initial);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(f);
        body.add(Box.createVerticalGlue());
        setBody(body);

        JPanel ft = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> { result = null; dispose(); });
        Btn ok = new Btn("确定", Icons.Kind.CHECK, Btn.Variant.PRIMARY).height(34).padX(20).bold();
        ok.addActionListener(e -> { result = f.getText().trim(); dispose(); });
        ft.add(cancel);
        ft.add(ok);

        f.addAncestorListener(new javax.swing.event.AncestorListener() {
            public void ancestorAdded(javax.swing.event.AncestorEvent e) { f.requestFocusInWindow(); }
            public void ancestorMoved(javax.swing.event.AncestorEvent e) {}
            public void ancestorRemoved(javax.swing.event.AncestorEvent e) {}
        });
    }

    public static String show(Window owner, String title, String placeholder, String initial) {
        PromptDialog d = new PromptDialog(owner, title, placeholder, initial);
        d.setVisible(true);
        return d.result == null || d.result.isEmpty() ? null : d.result;
    }
}
