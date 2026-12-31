package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;

/** 新建网络连接：SSH / Telnet。填好后回调一个填好参数的 Session，由主窗口起链路。 */
public class NetConnectDialog extends Sheet {

    /** 连接回调：传出填好的档案（type 为 ssh / telnet）。 */
    public interface OnConnect {
        void connect(Session session);
    }

    private static final String ROOT_LABEL = "（根目录）";

    private final SessionStore store;
    private final OnConnect onConnect;
    private final Drop<String> typeDrop;
    private final Drop<String> folderDrop;
    private final Field nameField;
    private final Field hostField;
    private final Field portField;
    private final Field userField;
    private final PassField passField;
    private final Field keyField;
    private final PassField keyPassField;
    private JPanel sshRows;

    public NetConnectDialog(Window owner, SessionStore store, OnConnect onConnect) {
        super(owner, "新建网络连接", "SSH 或 Telnet，连入后在终端里操作设备", 520, 620);
        this.store = store;
        this.onConnect = onConnect;

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(0, 0, 4, 0));

        form.add(full(sectionLabel("类型")));
        typeDrop = new Drop<>("SSH");
        typeDrop.setItems(java.util.Arrays.asList("SSH", "Telnet"));
        typeDrop.height(36);
        typeDrop.width(460);
        typeDrop.onChange(v -> sshRows.setVisible("SSH".equals(v)));
        form.add(full(typeDrop));
        form.add(Box.createVerticalStrut(12));

        form.add(full(sectionLabel("名称（可选）")));
        nameField = new Field("留空用 主机:端口", Ui.sans(13), 36);
        form.add(full(nameField));
        form.add(Box.createVerticalStrut(12));

        // 文件夹：标题行右侧可就地新建，下拉单独占整行
        JLabel folderLabel = new JLabel("文件夹");
        folderLabel.setFont(Ui.sansBold(11));
        folderLabel.setForeground(Ui.FAINT);
        JPanel folderHead = new JPanel();
        folderHead.setLayout(new BoxLayout(folderHead, BoxLayout.X_AXIS));
        folderHead.setOpaque(false);
        folderHead.setAlignmentX(Component.LEFT_ALIGNMENT);
        folderHead.add(folderLabel);
        folderHead.add(Box.createHorizontalGlue());
        Btn addFolder = new Btn("新建", Icons.Kind.PLUS, Btn.Variant.GHOST).height(28).padX(10);
        addFolder.setToolTipText("新建文件夹");
        addFolder.addActionListener(e -> newFolder());
        folderHead.add(addFolder);
        form.add(full(folderHead));
        folderDrop = new Drop<>(ROOT_LABEL);
        folderDrop.height(36);
        reloadFolders("");
        form.add(full(folderDrop));
        form.add(Box.createVerticalStrut(12));

        form.add(full(sectionLabel("主机")));
        hostField = new Field("例如 192.168.1.10", Ui.mono(13), 36);
        form.add(full(hostField));
        form.add(Box.createVerticalStrut(12));

        form.add(full(sectionLabel("端口")));
        portField = new Field("22", Ui.sans(13), 36);
        form.add(full(portField));
        form.add(Box.createVerticalStrut(12));

        sshRows = new JPanel();
        sshRows.setOpaque(false);
        sshRows.setLayout(new BoxLayout(sshRows, BoxLayout.Y_AXIS));

        sshRows.add(full(sectionLabel("认证（SSH）")));
        sshRows.add(full(row("用户名", userField = new Field("登录用户名", Ui.sans(13), 36))));
        sshRows.add(Box.createVerticalStrut(10));
        sshRows.add(full(row("密码", passField = new PassField("密码（可留空，用私钥）", Ui.sans(13), 36))));
        sshRows.add(Box.createVerticalStrut(10));

        JPanel keyRow = new JPanel(new BorderLayout(8, 0));
        keyRow.setOpaque(false);
        keyField = new Field("私钥文件（可选）", Ui.mono(13), 36);
        keyRow.add(keyField, BorderLayout.CENTER);
        Btn browse = new Btn("选择…", Icons.Kind.FOLDER, Btn.Variant.GHOST).height(36).padX(12);
        browse.addActionListener(e -> chooseKey());
        keyRow.add(browse, BorderLayout.EAST);
        sshRows.add(full(keyRow));
        sshRows.add(Box.createVerticalStrut(10));
        sshRows.add(full(row("私钥口令", keyPassField = new PassField("私钥加密口令（可选）", Ui.sans(13), 36))));

        form.add(full(sshRows));

        JScrollPane sp = new JScrollPane(form);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Ui.slimScroll(sp, Ui.CARD);
        setBody(sp);

        JPanel f = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> dispose());
        Btn ok = new Btn("连接", Icons.Kind.POWER, Btn.Variant.PRIMARY).height(34).padX(20).bold();
        ok.addActionListener(e -> connect());
        f.add(cancel);
        f.add(ok);

        typeDrop.setSelected("SSH");
    }

    /** 让子组件铺满表单宽度、左对齐。 */
    private static JComponent full(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    private JPanel row(String label, JComponent comp) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.SUB);
        l.setPreferredSize(new Dimension(80, 36));
        p.add(l, BorderLayout.WEST);
        p.add(comp, BorderLayout.CENTER);
        return p;
    }

    private void chooseKey() {
        File f = FilePickerDialog.open(this);
        if (f != null) keyField.setText(f.getPath());
    }

    private static String labelOf(String folder) { return folder == null || folder.isEmpty() ? ROOT_LABEL : folder; }
    private static String folderOf(String label) { return ROOT_LABEL.equals(label) ? "" : label; }

    private void reloadFolders(String selectFolder) {
        java.util.List<String> labels = new java.util.ArrayList<>();
        labels.add(ROOT_LABEL);
        labels.addAll(store.folders());
        folderDrop.setItems(labels);
        folderDrop.setSelected(labelOf(selectFolder));
    }

    private void newFolder() {
        String name = PromptDialog.show(this, "新建文件夹", "文件夹名称", "");
        if (name == null) return;
        name = name.trim();
        if (name.isEmpty()) return;
        if (!store.folders().contains(name)) store.addFolder(name);
        reloadFolders(name);
    }

    private void connect() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            Toast.show(this, "先填主机地址");
            return;
        }
        boolean ssh = "SSH".equals(typeDrop.getSelected());
        Session s = new Session(ssh ? Session.SSH : Session.TELNET);
        s.name = nameField.getText().trim();
        s.folder = folderOf(folderDrop.getSelected());
        s.host = host;
        s.netPort = portField.getText().trim().isEmpty() ? (ssh ? "22" : "23") : portField.getText().trim();
        if (ssh) {
            s.user = userField.getText().trim();
            s.pass = new String(passField.getPassword());
            s.keyPath = keyField.getText().trim();
            s.keyPass = new String(keyPassField.getPassword());
        }
        onConnect.connect(s);
        dispose();
    }
}
