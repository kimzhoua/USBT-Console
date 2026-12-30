package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;

/** 已存账号：选择、填写，发送用户名 / 密码 / 整套，可保存、重命名、删除。 */
public class AccountDialog extends Sheet {

    private final Main main;
    private final Accounts accounts;
    private JList<String> list;
    private DefaultListModel<String> model;
    private Field userField;
    private PassField passField;
    private JLabel emptyLabel;

    public AccountDialog(Main main) {
        super(main, "账号密码", "本机保存常用登录名，点按直接发送到设备", 800, 560);
        this.main = main;
        this.accounts = main.accounts;
        setBody(body());
        JPanel f = footer();
        footerLeft().add(hint("密码仅存放在本机配置文件里"));
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(20);
        close.addActionListener(e -> dispose());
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
        JPanel body = new JPanel(new BorderLayout(12, 0));
        body.setOpaque(false);

        // 左：账号列表
        Card left = new Card(new BorderLayout()).radius(11);
        left.setPreferredSize(new Dimension(220, 0));
        JLabel title = new JLabel("已保存账号");
        title.setFont(Ui.sansBold(12));
        title.setForeground(Ui.SUB);
        title.setBorder(new EmptyBorder(12, 14, 6, 12));
        left.add(title, BorderLayout.NORTH);

        model = new DefaultListModel<>();
        list = new JList<>(model);
        Ui.styleList(list);
        list.setFixedCellHeight(46);
        list.setCellRenderer(new AccountRenderer());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) fillFromSelection();
        });
        JScrollPane lp = new JScrollPane(list);
        lp.setBorder(BorderFactory.createEmptyBorder());
        lp.setOpaque(false);
        lp.getViewport().setOpaque(false);
        Ui.slimScroll(lp, Ui.CARD);
        left.add(lp, BorderLayout.CENTER);

        emptyLabel = new JLabel("还没有账号，右侧填写后点「保存」");
        emptyLabel.setFont(Ui.sans(11));
        emptyLabel.setForeground(Ui.FAINT);
        emptyLabel.setBorder(new EmptyBorder(4, 14, 10, 12));
        left.add(emptyLabel, BorderLayout.SOUTH);
        body.add(left, BorderLayout.WEST);

        // 右：表单
        Card right = new Card(new BorderLayout()).radius(11);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(new EmptyBorder(16, 16, 16, 16));

        userField = new Field("用户名", Ui.mono(14), 40);
        passField = new PassField("密码（本机保存，不会上传）", Ui.mono(14), 40);

        JPanel sendRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        sendRow.setOpaque(false);
        sendRow.setBorder(new EmptyBorder(0, 12, 0, 0));
        Btn sendUser = new Btn("发送用户名", Icons.Kind.SEND, Btn.Variant.PRIMARY).height(36).padX(14);
        sendUser.addActionListener(e -> main.sendCommand(userField.getText(), true));
        Btn sendPass = new Btn("发送密码", Btn.Variant.SOFT).height(36).padX(14);
        sendPass.addActionListener(e -> main.sendCommand(new String(passField.getPassword()), true));
        Btn sendBoth = new Btn("整套发送", Btn.Variant.GHOST).height(36).padX(14);
        sendBoth.addActionListener(e -> sendBoth());
        sendRow.add(sendUser);
        sendRow.add(sendPass);
        sendRow.add(sendBoth);

        JPanel manageRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        manageRow.setOpaque(false);
        manageRow.setBorder(new EmptyBorder(0, 12, 0, 0));
        Btn save = new Btn("保存当前", Icons.Kind.CHECK, Btn.Variant.SOFT).height(34).padX(12);
        save.addActionListener(e -> saveCurrent());
        Btn rename = new Btn("重命名", Btn.Variant.GHOST).height(34).padX(12);
        rename.addActionListener(e -> renameSelected());
        Btn del = new Btn("删除", Icons.Kind.TRASH, Btn.Variant.DANGER).height(34).padX(12);
        del.addActionListener(e -> deleteSelected());
        manageRow.add(save);
        manageRow.add(rename);
        manageRow.add(del);

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.weightx = 1;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        int y = 0;

        gc.gridy = y++; gc.insets = new Insets(0, 0, 6, 0);
        form.add(caption("用户名"), gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 16, 0);
        form.add(userField, gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 6, 0);
        form.add(passCaption(), gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 18, 0);
        form.add(passField, gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 20, 0);
        form.add(sendRow, gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 10, 0);
        form.add(sectionLine("管理"), gc);
        gc.gridy = y++; gc.insets = new Insets(0, 0, 0, 0);
        form.add(manageRow, gc);
        gc.gridy = y; gc.weighty = 1; gc.fill = GridBagConstraints.BOTH;
        JPanel filler = new JPanel();
        filler.setOpaque(false);
        form.add(filler, gc);

        right.add(form, BorderLayout.CENTER);
        body.add(right, BorderLayout.CENTER);
        return body;
    }

    private JComponent sectionLine(String text) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(0, 12, 0, 0));
        JLabel l = new JLabel(text);
        l.setFont(Ui.sans(11));
        l.setForeground(Ui.FAINT);
        JComponent line = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Ui.quality(g);
                g2.setColor(Ui.CARD3);
                g2.fillRect(0, getHeight() / 2, getWidth(), 1);
                g2.dispose();
            }
        };
        p.add(l, BorderLayout.WEST);
        p.add(line, BorderLayout.CENTER);
        return p;
    }

    /** 密码标签 + 右侧「显示密码」开关。 */
    private JComponent passCaption() {
        JPanel p = new JPanel(new BorderLayout(0, 0));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(0, 16, 0, 0));
        JLabel l = new JLabel("密码");
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.SUB);
        p.add(l, BorderLayout.WEST);

        Btn eye = new Btn("显示密码", Icons.Kind.EYE, Btn.Variant.GHOST).height(26).padX(10);
        eye.setToolTipText("临时把密码显示成明文，关闭面板后恢复");
        eye.addActionListener(e -> {
            boolean show = !passField.isRevealed();
            passField.setReveal(show);
            eye.setText(show ? "隐藏密码" : "显示密码");
            eye.setIcon(show ? Icons.Kind.EYE_OFF : Icons.Kind.EYE);
        });
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        right.setOpaque(false);
        right.add(eye);
        p.add(right, BorderLayout.EAST);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        return p;
    }

    private JComponent caption(String t) {
        JLabel l = new JLabel(t);
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.SUB);
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(0, 16, 0, 0));
        p.add(l, BorderLayout.WEST);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        return p;
    }

    private void refresh() {
        model.clear();
        String sel = accounts.selected();
        int selIdx = -1;
        List<String[]> ls = accounts.list();
        for (int i = 0; i < ls.size(); i++) {
            model.addElement(ls.get(i)[0]);
            if (ls.get(i)[0].equals(sel)) selIdx = i;
        }
        emptyLabel.setVisible(ls.isEmpty());
        if (selIdx >= 0) list.setSelectedIndex(selIdx);
        else if (!ls.isEmpty()) list.setSelectedIndex(0);
        if (list.getSelectedIndex() < 0) {
            userField.setText(Prefs.getString("qp_user", ""));
            passField.setText(Prefs.getString("qp_pass", ""));
        }
    }

    private String[] currentSlot() {
        int i = list.getSelectedIndex();
        List<String[]> ls = accounts.list();
        return i >= 0 && i < ls.size() ? ls.get(i) : null;
    }

    private void fillFromSelection() {
        String[] e = currentSlot();
        if (e == null) return;
        userField.setText(e[1]);
        passField.setText(e[2]);
        accounts.select(e[0], e[1], e[2]);
    }

    private void sendBoth() {
        String u = userField.getText();
        String p = new String(passField.getPassword());
        main.sendCommand(u, true);
        new Thread(() -> {
            try {
                Thread.sleep(400);
            } catch (InterruptedException ignored) {
            }
            main.sendCommand(p, true);
        }, "send-both").start();
    }

    private void saveCurrent() {
        String u = userField.getText().trim();
        String p = new String(passField.getPassword());
        String name = accounts.persist(u, p);
        refresh();
        Toast.show(this, "已保存为「" + name + "」");
    }

    private void renameSelected() {
        String[] e = currentSlot();
        if (e == null) {
            Toast.show(this, "先选择左边一个账号");
            return;
        }
        String n = InputDialog.show(this, "重命名账号", "只是改个备注名，不影响下发的内容", "备注名",
                "例如 管理员账号", e[0], "改名");
        if (n == null || n.trim().isEmpty()) return;
        accounts.rename(e[0], n.trim());
        refresh();
    }

    private void deleteSelected() {
        String[] e = currentSlot();
        if (e == null) return;
        if (JOptionPane.showConfirmDialog(this, "删除账号「" + e[0] + "」？", "确认",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            accounts.delete(e[0]);
            refresh();
        }
    }

    /** 账号行：圆角选中块 + 名字 + 用户名小字。 */
    private class AccountRenderer extends JComponent implements ListCellRenderer<String> {
        private String name;
        private boolean selected;

        AccountRenderer() {
            setOpaque(false);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String> l, String value,
                                                      int index, boolean sel, boolean focus) {
            this.name = value;
            this.selected = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(180, 46);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (selected) Ui.fill(g, 4, 4, w - 8, h - 8, 8, Ui.ACCENT_SOFT);
            g.setFont(Ui.sans(13));
            g.setColor(selected ? Ui.TEXT : Ui.SUB);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(Ui.ellipsize(name == null ? "" : name, fm, w - 40), 14,
                    (float) (h / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0 - 1));
            if (selected) {
                g.setColor(Ui.ACCENT);
                g.fill(new java.awt.geom.Ellipse2D.Double(w - 18, h / 2.0 - 3, 6, 6));
            }
            g.dispose();
        }
    }
}
