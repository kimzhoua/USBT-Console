package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.File;

/** 内置 FTP / TFTP 服务器控制面板：选共享目录、起停服务、看本机地址端口。 */
public class ServerDialog extends Sheet {

    private final ServerManager servers;
    private final Field dirField;
    private final Field ftpPortField;
    private final Field ftpUserField;
    private final PassField ftpPassField;
    private final Field tftpPortField;
    private final JLabel ftpStatus;
    private final JLabel tftpStatus;
    private final Btn ftpToggle;
    private final Btn tftpToggle;
    private final JLabel ipLabel;

    public ServerDialog(Window owner, ServerManager servers) {
        super(owner, "文件服务器", "给局域网内的交换机 / 路由器上传下载配置、固件（FTP 可选账号密码）", 580, 510);
        this.servers = servers;

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(new EmptyBorder(0, 0, 4, 0));

        // 共享目录
        body.add(sectionLabel("共享目录"));
        JPanel dirRow = new JPanel(new BorderLayout(8, 0));
        dirRow.setOpaque(false);
        dirField = new Field("选择本机文件夹", Ui.mono(13), 36);
        dirField.setText(servers.root().getPath());
        dirRow.add(dirField, BorderLayout.CENTER);
        Btn browse = new Btn("浏览…", Icons.Kind.FOLDER, Btn.Variant.GHOST).height(36).padX(14);
        browse.addActionListener(e -> chooseDir());
        dirRow.add(browse, BorderLayout.EAST);
        body.add(dirRow);
        body.add(Box.createVerticalStrut(16));

        // FTP 卡片
        body.add(sectionLabel("FTP 服务器"));
        ftpPortField = new Field("21", Ui.sans(13), 36);
        ftpUserField = new Field("留空则匿名", Ui.sans(13), 36);
        ftpPassField = new PassField("密码", Ui.sans(13), 36);
        ftpPassField.setReveal(false);
        ftpStatus = new JLabel();
        ftpToggle = new Btn("启动", Btn.Variant.PRIMARY);
        body.add(buildFtpCard());
        body.add(Box.createVerticalStrut(14));

        // TFTP 卡片
        body.add(sectionLabel("TFTP 服务器"));
        body.add(serverCard("TFTP", tftpPortField = new Field("69", Ui.sans(13), 36),
                tftpStatus = new JLabel(), tftpToggle = new Btn("启动", Btn.Variant.PRIMARY),
                false));
        body.add(Box.createVerticalStrut(16));

        ipLabel = new JLabel();
        ipLabel.setFont(Ui.sans(12));
        ipLabel.setForeground(Ui.SUB);
        body.add(ipLabel);

        setBody(body);

        ftpToggle.addActionListener(e -> toggleFtp());
        tftpToggle.addActionListener(e -> toggleTftp());
        refresh();
    }

    private JPanel buildFtpCard() {
        Card card = new Card(new BorderLayout(10, 8)).radius(11);
        card.setBorder(new EmptyBorder(12, 14, 12, 14));

        // 上行：名称 + 端口 ｜ 状态 + 开关
        JPanel top = new JPanel(new BorderLayout(10, 0));
        top.setOpaque(false);
        JPanel left = new JPanel(new BorderLayout(10, 0));
        left.setOpaque(false);
        JLabel name = new JLabel("FTP");
        name.setFont(Ui.sansBold(14));
        name.setForeground(Ui.TEXT);
        left.add(name, BorderLayout.WEST);
        JPanel portBox = new JPanel(new BorderLayout(6, 0));
        portBox.setOpaque(false);
        JLabel cap = new JLabel("端口");
        cap.setFont(Ui.sans(12));
        cap.setForeground(Ui.SUB);
        portBox.add(cap, BorderLayout.WEST);
        ftpPortField.setPreferredSize(new Dimension(90, 36));
        portBox.add(ftpPortField, BorderLayout.CENTER);
        left.add(portBox, BorderLayout.CENTER);
        top.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(10, 0));
        right.setOpaque(false);
        ftpStatus.setFont(Ui.sans(12));
        ftpStatus.setForeground(Ui.FAINT);
        right.add(ftpStatus, BorderLayout.CENTER);
        ftpToggle.height(36).padX(18);
        right.add(ftpToggle, BorderLayout.EAST);
        top.add(right, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);

        // 下行：账号 / 密码（留空用户名即匿名）
        JPanel auth = new JPanel(new BorderLayout(8, 0));
        auth.setOpaque(false);
        JPanel userBox = new JPanel(new BorderLayout(6, 0));
        userBox.setOpaque(false);
        JLabel uCap = new JLabel("用户名");
        uCap.setFont(Ui.sans(12));
        uCap.setForeground(Ui.SUB);
        userBox.add(uCap, BorderLayout.WEST);
        ftpUserField.setPreferredSize(new Dimension(150, 36));
        userBox.add(ftpUserField, BorderLayout.CENTER);
        auth.add(userBox, BorderLayout.WEST);

        JPanel passBox = new JPanel(new BorderLayout(6, 0));
        passBox.setOpaque(false);
        JLabel pCap = new JLabel("密码");
        pCap.setFont(Ui.sans(12));
        pCap.setForeground(Ui.SUB);
        passBox.add(pCap, BorderLayout.WEST);
        ftpPassField.setPreferredSize(new Dimension(160, 36));
        passBox.add(ftpPassField, BorderLayout.CENTER);
        auth.add(passBox, BorderLayout.CENTER);
        card.add(auth, BorderLayout.CENTER);
        return card;
    }

    private JPanel serverCard(String kind, Field portField, JLabel status, Btn toggle, boolean isFtp) {
        Card card = new Card(new BorderLayout(10, 0)).radius(11);
        card.setBorder(new EmptyBorder(12, 14, 12, 14));

        JPanel left = new JPanel(new BorderLayout(10, 0));
        left.setOpaque(false);
        JLabel name = new JLabel(kind);
        name.setFont(Ui.sansBold(14));
        name.setForeground(Ui.TEXT);
        left.add(name, BorderLayout.WEST);
        JPanel portBox = new JPanel(new BorderLayout(6, 0));
        portBox.setOpaque(false);
        JLabel cap = new JLabel("端口");
        cap.setFont(Ui.sans(12));
        cap.setForeground(Ui.SUB);
        portBox.add(cap, BorderLayout.WEST);
        portField.setPreferredSize(new Dimension(90, 36));
        portBox.add(portField, BorderLayout.CENTER);
        left.add(portBox, BorderLayout.CENTER);
        card.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(10, 0));
        right.setOpaque(false);
        status.setFont(Ui.sans(12));
        status.setForeground(Ui.FAINT);
        right.add(status, BorderLayout.CENTER);
        toggle.height(36).padX(18);
        right.add(toggle, BorderLayout.EAST);
        card.add(right, BorderLayout.EAST);
        return card;
    }

    private void chooseDir() {
        File f = FilePickerDialog.openDir(this);
        if (f == null) return;
        servers.setRoot(f);
        dirField.setText(f.getPath());
    }

    private int port(String text, int def) {
        try {
            int p = Integer.parseInt(text.trim());
            if (p >= 1 && p <= 65535) return p;
        } catch (Throwable ignored) {
        }
        return def;
    }

    private void toggleFtp() {
        if (servers.ftpRunning()) {
            servers.stopFtp();
        } else {
            persistPorts();
            servers.setFtpAuth(ftpUserField.getText(), new String(ftpPassField.getPassword()));
            try {
                servers.startFtp();
            } catch (Throwable t) {
                ConfirmDialog.alert(this, "FTP 启动失败", describe(t));
            }
        }
        refresh();
    }

    private void toggleTftp() {
        if (servers.tftpRunning()) {
            servers.stopTftp();
        } else {
            persistPorts();
            try {
                servers.startTftp();
            } catch (Throwable t) {
                ConfirmDialog.alert(this, "TFTP 启动失败", describe(t));
            }
        }
        refresh();
    }

    private void persistPorts() {
        servers.setPorts(port(ftpPortField.getText(), 21), port(tftpPortField.getText(), 69));
    }

    private String describe(Throwable t) {
        String m = String.valueOf(t.getMessage());
        if (m.contains("Bind") || m.contains("权限") || m.contains("Permission")) {
            return m + "\n\n端口小于 1024 在 macOS 上通常需要管理员权限；连不上时可把端口改成 2121 / 6969 这类高端口。";
        }
        return m;
    }

    private void refresh() {
        boolean f = servers.ftpRunning();
        ftpStatus.setText(servers.ftpStatus());
        ftpStatus.setForeground(f ? Ui.OK : Ui.FAINT);
        ftpToggle.setText(f ? "停止" : "启动");
        ftpToggle.setVariant(f ? Btn.Variant.SOFT : Btn.Variant.PRIMARY);
        ftpPortField.setEnabled(!f);
        ftpUserField.setText(servers.ftpUser());
        ftpPassField.setText(servers.ftpPass());
        ftpUserField.setEnabled(!f);
        ftpPassField.setEnabled(!f);

        boolean t = servers.tftpRunning();
        tftpStatus.setText(servers.tftpStatus());
        tftpStatus.setForeground(t ? Ui.OK : Ui.FAINT);
        tftpToggle.setText(t ? "停止" : "启动");
        tftpToggle.setVariant(t ? Btn.Variant.SOFT : Btn.Variant.PRIMARY);
        tftpPortField.setEnabled(!t);

        ipLabel.setText("局域网地址：" + servers.localIp()
                + (f ? "  ·  FTP " + servers.ftpPort() : "")
                + (t ? "  ·  TFTP " + servers.tftpPort() : ""));
    }
}
