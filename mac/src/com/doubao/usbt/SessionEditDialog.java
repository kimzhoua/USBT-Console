package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;
import java.util.Arrays;

/** 会话属性编辑：新增 / 修改一条串口、SSH、Telnet 档案。确定后回传编辑后的 Session。 */
public class SessionEditDialog extends Sheet {

    private static final String[] TYPES = {"串口", "SSH", "Telnet"};
    private static final String[] BAUDS = {"9600", "19200", "38400", "57600", "115200", "230400", "460800", "921600"};

    private static final String ROOT_LABEL = "（根目录）";

    private final SessionStore store;
    private Session result;

    private final Field nameField;
    private final Drop<String> folderDrop;
    private final Drop<String> typeDrop;
    private final JPanel serialRows;
    private final JPanel netRows;

    private final Drop<String> portDrop;
    private final Drop<String> baudDrop;
    private final Field hostField;
    private final Field netPortField;
    private final Field userField;
    private final PassField passField;
    private final Field keyField;
    private final PassField keyPassField;

    private SessionEditDialog(Window owner, SessionStore store, Session src) {
        super(owner, src.id.isEmpty() ? "新建会话" : "会话属性", "保存后出现在左侧会话列表，双击即可连接", 520, 660, true);
        this.store = store;
        Session s = src == null ? new Session(Session.SERIAL) : src.copy();
        this.result = s;

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(0, 0, 4, 0));

        form.add(full(sectionLabel("名称")));
        nameField = new Field("留空用 主机/端口 描述", Ui.sans(13), 36);
        nameField.setText(s.name);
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
        reloadFolders(s.folder);
        form.add(full(folderDrop));
        form.add(Box.createVerticalStrut(12));

        form.add(full(sectionLabel("类型")));
        typeDrop = new Drop<>("串口");
        typeDrop.setItems(Arrays.asList(TYPES));
        typeDrop.height(36);
        typeDrop.width(460);
        typeDrop.setSelected(typeLabel(s.type));
        typeDrop.onChange(v -> refreshRows());
        form.add(full(typeDrop));
        form.add(Box.createVerticalStrut(12));

        // 串口行
        serialRows = new JPanel();
        serialRows.setOpaque(false);
        serialRows.setLayout(new BoxLayout(serialRows, BoxLayout.Y_AXIS));
        java.util.List<String> ports = new java.util.ArrayList<>(java.util.Arrays.asList(SerialLink.listPorts()));
        if (!s.port.isEmpty() && !ports.contains(s.port)) ports.add(0, s.port);
        portDrop = new Drop<>("选择串口");
        portDrop.setItems(ports);
        portDrop.height(36);
        portDrop.width(460);
        portDrop.setSelected(s.port);
        serialRows.add(full(row("端口", portDrop)));
        serialRows.add(Box.createVerticalStrut(10));
        JPanel baudRow = new JPanel(new BorderLayout(10, 0));
        baudRow.setOpaque(false);
        JLabel bl = new JLabel("波特率");
        bl.setFont(Ui.sans(12)); bl.setForeground(Ui.SUB); bl.setPreferredSize(new Dimension(80, 36));
        baudRow.add(bl, BorderLayout.WEST);
        baudDrop = new Drop<>("9600");
        baudDrop.setItems(Arrays.asList(BAUDS));
        baudDrop.height(36);
        baudDrop.setSelected(s.baud);
        baudRow.add(baudDrop, BorderLayout.CENTER);
        serialRows.add(full(baudRow));
        form.add(full(serialRows));

        // 网络行
        netRows = new JPanel();
        netRows.setOpaque(false);
        netRows.setLayout(new BoxLayout(netRows, BoxLayout.Y_AXIS));
        netRows.add(full(row("主机", hostField = new Field("例如 192.168.1.10", Ui.mono(13), 36))));
        hostField.setText(s.host);
        netRows.add(Box.createVerticalStrut(10));
        netRows.add(full(row("端口", netPortField = new Field("22", Ui.sans(13), 36))));
        netPortField.setText(s.netPort);
        netRows.add(Box.createVerticalStrut(10));
        netRows.add(full(row("用户名", userField = new Field("登录用户名", Ui.sans(13), 36))));
        userField.setText(s.user);
        netRows.add(Box.createVerticalStrut(10));
        netRows.add(full(row("密码", passField = new PassField("密码（可留空，用私钥）", Ui.sans(13), 36))));
        passField.setText(s.pass);
        netRows.add(Box.createVerticalStrut(10));

        JPanel keyRow = new JPanel(new BorderLayout(8, 0));
        keyRow.setOpaque(false);
        keyField = new Field("私钥文件（可选）", Ui.mono(13), 36);
        keyField.setText(s.keyPath);
        keyRow.add(keyField, BorderLayout.CENTER);
        Btn browse = new Btn("选择…", Icons.Kind.FOLDER, Btn.Variant.GHOST).height(36).padX(12);
        browse.addActionListener(e -> chooseKey());
        keyRow.add(browse, BorderLayout.EAST);
        netRows.add(full(keyRow));
        netRows.add(Box.createVerticalStrut(10));
        netRows.add(full(row("私钥口令", keyPassField = new PassField("私钥加密口令（可选）", Ui.sans(13), 36))));
        keyPassField.setText(s.keyPass);

        form.add(full(netRows));

        JScrollPane sp = new JScrollPane(form);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Ui.slimScroll(sp, Ui.CARD);
        setBody(sp);

        JPanel f = footer();
        Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
        cancel.addActionListener(e -> { result = null; dispose(); });
        Btn ok = new Btn("保存", Icons.Kind.CHECK, Btn.Variant.PRIMARY).height(34).padX(20).bold();
        ok.addActionListener(e -> save());
        f.add(cancel);
        f.add(ok);

        refreshRows();
    }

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

    private void refreshRows() {
        String t = typeDrop.getSelected();
        boolean serial = "串口".equals(t);
        serialRows.setVisible(serial);
        netRows.setVisible(!serial);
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

    private void save() {
        String t = typeDrop.getSelected();
        if ("串口".equals(t)) {
            result.type = Session.SERIAL;
            String p = portDrop.getSelected();
            result.port = p == null ? "" : p.trim();
            result.baud = baudDrop.getSelected() == null ? "9600" : baudDrop.getSelected();
            if (result.port.isEmpty()) { Toast.show(this, "先选择串口端口"); return; }
        } else if ("SSH".equals(t)) {
            result.type = Session.SSH;
            result.host = hostField.getText().trim();
            result.netPort = netPortField.getText().trim().isEmpty() ? "22" : netPortField.getText().trim();
            result.user = userField.getText().trim();
            result.pass = new String(passField.getPassword());
            result.keyPath = keyField.getText().trim();
            result.keyPass = new String(keyPassField.getPassword());
            if (result.host.isEmpty()) { Toast.show(this, "先填主机地址"); return; }
        } else {
            result.type = Session.TELNET;
            result.host = hostField.getText().trim();
            result.netPort = netPortField.getText().trim().isEmpty() ? "23" : netPortField.getText().trim();
            if (result.host.isEmpty()) { Toast.show(this, "先填主机地址"); return; }
        }
        result.name = nameField.getText().trim();
        result.folder = folderOf(folderDrop.getSelected());
        dispose();
    }

    private static String typeLabel(String type) {
        if (Session.SSH.equals(type)) return "SSH";
        if (Session.TELNET.equals(type)) return "Telnet";
        return "串口";
    }

    /** 打开编辑框；保存返回编辑后的档案，取消返回 null。 */
    public static Session show(Window owner, SessionStore store, Session src) {
        SessionEditDialog d = new SessionEditDialog(owner, store, src);
        d.setVisible(true);
        return d.result;
    }
}
