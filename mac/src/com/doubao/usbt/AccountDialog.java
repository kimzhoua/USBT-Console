package com.doubao.usbt;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;

/** 已存账号面板：选择、填写、发送用户名 / 密码 / 整套，可保存与删除。 */
public class AccountDialog extends JDialog {

    private final Main main;
    private final Accounts accounts;
    private JList<String> list;
    private DefaultListModel<String> model;
    private JTextField userField;
    private JPasswordField passField;

    public AccountDialog(Main main) {
        super(main, "账号密码", false);
        this.main = main;
        this.accounts = main.accounts;
        setSize(640, 480);
        setLocationRelativeTo(main);
        Ui.styleDialog(this);
        build();
        refresh();
    }

    private void build() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(Ui.BG);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        model = new DefaultListModel<>();
        list = new JList<>(model);
        list.setBackground(Ui.CARD);
        list.setForeground(Ui.TEXT);
        list.setSelectionBackground(Ui.ACCENT_SOFT);
        list.setSelectionForeground(Ui.TEXT);
        list.setPreferredSize(new Dimension(220, 0));
        list.addListSelectionListener(e -> fillFromSelection());
        JScrollPane lp = new JScrollPane(list);
        root.add(lp, BorderLayout.WEST);

        JPanel right = new JPanel(new GridBagLayout());
        right.setBackground(Ui.BG);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 6, 6, 6);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;

        userField = Ui.field("", 13);
        passField = new JPasswordField();
        passField.setFont(Ui.mono(13));
        passField.setForeground(Ui.TEXT);
        passField.setBackground(Ui.TERM_BG);
        passField.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

        c.gridy = 0;
        right.add(Ui.label("用户名", 13, Ui.TEXT), c);
        c.gridy = 1;
        right.add(userField, c);
        c.gridy = 2;
        right.add(Ui.label("密码", 13, Ui.TEXT), c);
        c.gridy = 3;
        right.add(passField, c);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        btns.setBackground(Ui.BG);
        JButton sendUser = Ui.accentButton("发送用户名");
        sendUser.addActionListener(e -> main.sendCommand(userField.getText(), true));
        JButton sendPass = Ui.accentButton("发送密码");
        sendPass.addActionListener(e -> main.sendCommand(new String(passField.getPassword()), true));
        JButton sendBoth = Ui.button("发送整套", Ui.TEXT);
        sendBoth.addActionListener(e -> sendBoth());
        JButton save = Ui.button("保存当前", Ui.ACCENT);
        save.addActionListener(e -> saveCurrent());
        JButton rename = Ui.button("重命名", Ui.SUB);
        rename.addActionListener(e -> renameSelected());
        JButton del = Ui.button("删除", Ui.DANGER);
        del.addActionListener(e -> deleteSelected());
        btns.add(sendUser);
        btns.add(sendPass);
        btns.add(sendBoth);
        btns.add(save);
        btns.add(rename);
        btns.add(del);
        c.gridy = 4;
        right.add(btns, c);

        root.add(right, BorderLayout.CENTER);
        setContentPane(root);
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
            try { Thread.sleep(400); } catch (InterruptedException ignored) {}
            main.sendCommand(p, true);
        }, "send-both").start();
    }

    private void saveCurrent() {
        String u = userField.getText().trim();
        String p = new String(passField.getPassword());
        String name = accounts.persist(u, p);
        JOptionPane.showMessageDialog(this, "已保存为「" + name + "」", "保存", JOptionPane.INFORMATION_MESSAGE);
        refresh();
    }

    private void renameSelected() {
        String[] e = currentSlot();
        if (e == null) return;
        String n = JOptionPane.showInputDialog(this, "新名字", e[0]);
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
}
