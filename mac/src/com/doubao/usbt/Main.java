package com.doubao.usbt;

import com.doubao.usbt.core.Crc16;
import com.doubao.usbt.core.Hex;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;

/** USBT Console 桌面端主窗口（USB 串口先行，BLE 第二阶段）。 */
public class Main extends JFrame {

    private static final String[] BAUDS = {"9600", "19200", "38400", "57600", "115200", "230400", "460800", "921600"};
    private static final int MAX_TERM = 60_000;

    final QuickCommands qc = new QuickCommands();
    final Accounts accounts = new Accounts();
    final Logs logs = new Logs();

    private Link link;
    private boolean ctrlHeld;

    private JComboBox<String> portCombo;
    private JComboBox<String> baudCombo;
    private JButton connectBtn;
    private JButton ctrlBtn;
    private JLabel statusLabel;
    private JTextArea term;
    private JTextField input;
    private JPanel keyRow;

    public Main() {
        super("USBT Console");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(920, 620));
        setLocationByPlatform(true);
        buildToolbar();
        buildTerminal();
        buildKeyRow();
        buildInput();
        logs.adoptOrphans();
        refreshPorts();
        getRootPane().setBackground(Ui.BG);
        setBackground(Ui.BG);
    }

    // ---------------- 界面搭建 ----------------

    private void buildToolbar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        bar.setBackground(Ui.BG);

        bar.add(Ui.label("串口", 13, Ui.TEXT));
        portCombo = new JComboBox<>();
        portCombo.setPreferredSize(new Dimension(170, 30));
        styleCombo(portCombo);
        bar.add(portCombo);

        JButton refresh = Ui.button("↻", Ui.SUB);
        refresh.setPreferredSize(new Dimension(36, 30));
        refresh.addActionListener(e -> refreshPorts());
        bar.add(refresh);

        bar.add(Ui.label("波特率", 13, Ui.TEXT));
        baudCombo = new JComboBox<>(BAUDS);
        baudCombo.setSelectedItem(Prefs.getString("usbBaud", "115200"));
        baudCombo.setPreferredSize(new Dimension(110, 30));
        styleCombo(baudCombo);
        baudCombo.addActionListener(e -> Prefs.set("usbBaud", (String) baudCombo.getSelectedItem()));
        bar.add(baudCombo);

        connectBtn = Ui.accentButton("连接");
        connectBtn.addActionListener(e -> onConnectToggle());
        bar.add(connectBtn);

        JButton bleBtn = Ui.button("BLE 设备", Ui.ACCENT);
        bleBtn.addActionListener(e -> openBle());
        bar.add(bleBtn);

        statusLabel = Ui.label("未连接", 13, Ui.SUB);
        bar.add(statusLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        right.setBackground(Ui.BG);
        right.add(Ui.button("快捷命令", Ui.ACCENT));
        right.add(Ui.button("账号", Ui.ACCENT));
        right.add(Ui.button("日志", Ui.ACCENT));
        right.add(Ui.button("设置", Ui.ACCENT));
        ((JButton) right.getComponent(0)).addActionListener(e -> openQuick());
        ((JButton) right.getComponent(1)).addActionListener(e -> openAccounts());
        ((JButton) right.getComponent(2)).addActionListener(e -> openLogs());
        ((JButton) right.getComponent(3)).addActionListener(e -> openSettings());

        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Ui.BG);
        top.add(bar, BorderLayout.WEST);
        top.add(right, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
    }

    private void styleCombo(JComboBox<String> c) {
        c.setBackground(Ui.CARD);
        c.setForeground(Ui.TEXT);
        c.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
    }

    private void buildTerminal() {
        term = new JTextArea();
        term.setBackground(Ui.TERM_BG);
        term.setForeground(Ui.TERM_FG);
        term.setCaretColor(Ui.TERM_FG);
        term.setFont(Ui.mono(fontSize()));
        term.setEditable(false);
        term.setLineWrap(true);
        term.setWrapStyleWord(false);
        term.setBorder(new EmptyBorder(10, 12, 10, 12));
        JScrollPane sp = new JScrollPane(term);
        sp.setBackground(Ui.TERM_BG);
        sp.getViewport().setBackground(Ui.TERM_BG);
        sp.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
        add(sp, BorderLayout.CENTER);
    }

    private void buildKeyRow() {
        keyRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        keyRow.setBackground(Ui.BG);
        String[] keys = {"Tab", "Esc", "Ctrl", "↑", "↓", "←", "→", "⏎", "⌫"};
        for (String k : keys) {
            JButton b = Ui.button(k, Ui.TEXT);
            b.setPreferredSize(new Dimension(56, 34));
            b.setFocusPainted(false);
            b.addActionListener(e -> onKey(k));
            if ("Ctrl".equals(k)) ctrlBtn = b;
            keyRow.add(b);
        }
        add(keyRow, BorderLayout.SOUTH);
    }

    private void buildInput() {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setBackground(Ui.BG);
        row.setBorder(new EmptyBorder(6, 8, 8, 8));
        input = Ui.field("", 14);
        input.addActionListener(e -> sendInputLine());
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                boolean ctrlDown = e.isControlDown();
                if (!ctrlDown && !ctrlHeld) return;
                byte b = controlFromEvent(e);
                if (b >= 0) {
                    sendRaw(new byte[]{b});
                    if (ctrlHeld && !ctrlDown) {
                        ctrlHeld = false;
                        refreshCtrlButton();
                    }
                    e.consume();
                }
            }
        });
        // 解除输入框默认的 Ctrl+字母 文本快捷键（全选等），让组合键直接转控制字符
        InputMap im = input.getInputMap();
        for (int code = KeyEvent.VK_A; code <= KeyEvent.VK_Z; code++) {
            im.put(KeyStroke.getKeyStroke(code, InputEvent.CTRL_DOWN_MASK), "none");
        }
        row.add(input, BorderLayout.CENTER);
        JButton send = Ui.accentButton("发送");
        send.addActionListener(e -> sendInputLine());
        row.add(send, BorderLayout.EAST);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Ui.BG);
        wrap.add(keyRow, BorderLayout.NORTH);
        wrap.add(row, BorderLayout.SOUTH);
        add(wrap, BorderLayout.SOUTH);
    }

    // ---------------- 连接 ----------------

    private void refreshPorts() {
        String sel = (String) portCombo.getSelectedItem();
        portCombo.removeAllItems();
        for (String p : SerialLink.listPorts()) portCombo.addItem(p);
        if (sel != null) portCombo.setSelectedItem(sel);
    }

    private void onConnectToggle() {
        if (link != null && link.isConnected()) {
            detachLink();
            return;
        }
        String port = (String) portCombo.getSelectedItem();
        if (port == null || port.isEmpty()) {
            warnNoConn();
            return;
        }
        int baud;
        try {
            baud = Integer.parseInt(String.valueOf(baudCombo.getSelectedItem()));
        } catch (Throwable t) {
            baud = 115200;
        }
        try {
            SerialLink sl = new SerialLink(port, baud, 0, linkListener());
            attachLink(sl, port + " @" + baud);
        } catch (Throwable t) {
            link = null;
            statusLabel.setText("连接失败");
            statusLabel.setForeground(Ui.DANGER);
            JOptionPane.showMessageDialog(this, "串口打开失败：" + t.getMessage(), "连接", JOptionPane.ERROR_MESSAGE);
        }
    }

    private Link.Listener linkListener() {
        return new Link.Listener() {
            @Override
            public void onData(byte[] data) {
                Main.this.onRx(data);
            }

            @Override
            public void onState(String state, String detail) {
                Main.this.onLinkState(state, detail);
            }
        };
    }

    /** 接入一条链路（串口 / BLE 通用），替换现有链路并开始自动记录。 */
    public void attachLink(Link l, String name) {
        detachLink();
        link = l;
        String detail = name == null ? "" : name;
        statusLabel.setText("已连接" + (detail.isEmpty() ? "" : " · " + detail));
        statusLabel.setForeground(Ui.ACCENT);
        connectBtn.setText("断开");
        if (autoLog()) logs.startAuto(detail);
    }

    public void detachLink() {
        if (link != null) {
            link.close();
            link = null;
        }
        logs.stopAuto();
        statusLabel.setText("未连接");
        statusLabel.setForeground(Ui.SUB);
        connectBtn.setText("连接");
    }

    void onLinkState(String state, String detail) {
        SwingUtilities.invokeLater(() -> {
            if ("connected".equals(state)) {
                statusLabel.setText("已连接" + (detail == null || detail.isEmpty() ? "" : " · " + detail));
                statusLabel.setForeground(Ui.ACCENT);
                connectBtn.setText("断开");
            } else if ("error".equals(state)) {
                statusLabel.setText("错误：" + detail);
                statusLabel.setForeground(Ui.DANGER);
                connectBtn.setText("连接");
                link = null;
                logs.stopAuto();
            } else {
                statusLabel.setText("未连接");
                statusLabel.setForeground(Ui.SUB);
                connectBtn.setText("连接");
                link = null;
                logs.stopAuto();
            }
        });
    }

    // ---------------- 收发 ----------------

    void onRx(byte[] data) {
        String text;
        try {
            text = new String(data, charset());
        } catch (Throwable t) {
            text = Hex.clean(data);
        }
        final String out = text;
        SwingUtilities.invokeLater(() -> {
            appendRx(out);
            logs.appendIn(Hex.clean(data));
        });
    }

    public void sendRaw(byte[] data) {
        if (link == null || !link.isConnected()) {
            warnNoConn();
            return;
        }
        link.send(data);
    }

    public boolean connected() {
        return link != null && link.isConnected();
    }

    private void sendInputLine() {
        String text = input.getText();
        if (text.isEmpty()) return;
        sendCommand(text, true);
        input.setText("");
    }

    /** 发一条命令：body 内多段按 MULTI 拆分，依次 450ms 下发；enter 控制是否追加结尾符。 */
    public void sendCommand(String body, boolean enter) {
        if (body == null || body.trim().isEmpty()) return;
        String[] parts = QuickCommands.splitMulti(body);
        new Thread(() -> {
            for (int i = 0; i < parts.length; i++) {
                String line = parts[i];
                byte[] data = termBytes(line, enter);
                sendRaw(data);
                if (own()) SwingUtilities.invokeLater(() -> appendTx(line + (enter ? endingPreview() : "")));
                if (i < parts.length - 1) {
                    try {
                        Thread.sleep(450);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }, "send-cmd").start();
    }

    private byte[] termBytes(String text, boolean enter) {
        byte[] t = text.getBytes(charset());
        byte[] nl = enter ? endingBytes() : new byte[0];
        byte[] out = Arrays.copyOf(t, t.length + nl.length);
        System.arraycopy(nl, 0, out, t.length, nl.length);
        return Crc16.append(out, crcMode());
    }

    private byte[] endingBytes() {
        switch (termMode()) {
            case 1: return new byte[]{'\r'};
            case 2: return new byte[]{'\n'};
            case 3: return new byte[]{'\r', '\n'};
            default: return new byte[0];
        }
    }

    private String endingPreview() {
        switch (termMode()) {
            case 1: return "\r";
            case 2: return "\n";
            case 3: return "\r\n";
            default: return "";
        }
    }

    private void onKey(String k) {
        switch (k) {
            case "Tab": sendRaw(new byte[]{'\t'}); break;
            case "Esc": sendRaw(new byte[]{0x1B}); break;
            case "Ctrl":
                ctrlHeld = !ctrlHeld;
                refreshCtrlButton();
                break;
            case "↑": sendRaw(new byte[]{0x1B, '[', 'A'}); break;
            case "↓": sendRaw(new byte[]{0x1B, '[', 'B'}); break;
            case "←": sendRaw(new byte[]{0x1B, '[', 'D'}); break;
            case "→": sendRaw(new byte[]{0x1B, '[', 'C'}); break;
            case "⏎": sendRaw(endingBytes()); break;
            case "⌫": sendRaw(new byte[]{'\b'}); break;
        }
    }

    private void refreshCtrlButton() {
        if (ctrlBtn == null) return;
        ctrlBtn.setSelected(ctrlHeld);
        ctrlBtn.setBackground(ctrlHeld ? Ui.ACCENT : Ui.CARD2);
        ctrlBtn.setForeground(ctrlHeld ? Color.WHITE : Ui.TEXT);
    }

    /** 把 Ctrl 组合键映射成控制字符：A→0x01 … Z→0x1A，Ctrl+[→ESC，无法识别返回 -1。 */
    private byte controlFromEvent(KeyEvent e) {
        char ch = e.getKeyChar();
        if (ch != KeyEvent.CHAR_UNDEFINED && ch > 0 && ch < 32) return (byte) ch;
        int code = e.getKeyCode();
        if (code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z) {
            return (byte) (code - KeyEvent.VK_A + 1);
        }
        switch (code) {
            case KeyEvent.VK_OPEN_BRACKET: return 0x1B; // Ctrl+[ = ESC
            case KeyEvent.VK_BACK_SLASH: return 0x1C;
            case KeyEvent.VK_CLOSE_BRACKET: return 0x1D;
            default: return -1;
        }
    }

    void appendRx(String text) {
        appendText(text, false);
    }

    void appendTx(String text) {
        appendText(text, true);
    }

    private synchronized void appendText(String text, boolean tx) {
        if (text == null) return;
        if (term.getText().length() > MAX_TERM) {
            term.replaceRange("", 0, Math.min(8000, term.getText().length() - MAX_TERM));
        }
        term.append(text);
        if (!tx) logs.appendIn(Hex.clean(text.getBytes(charset())));
        SwingUtilities.invokeLater(() -> term.setCaretPosition(term.getDocument().getLength()));
    }

    public String terminalText() {
        return term.getText();
    }

    public String deviceName() {
        String p = (String) portCombo.getSelectedItem();
        String b = String.valueOf(baudCombo.getSelectedItem());
        return p + " @" + b;
    }

    private void warnNoConn() {
        if (!promptNoConn()) return;
        JOptionPane.showMessageDialog(this, "当前未连接设备", "提示", JOptionPane.INFORMATION_MESSAGE);
    }

    // ---------------- 设置读取 ----------------

    private Charset charset() {
        try {
            return enc() == 1 ? Charset.forName("GBK") : Charset.forName("UTF-8");
        } catch (Throwable t) {
            return Charset.forName("UTF-8");
        }
    }

    public int enc() { return Prefs.getInt("enc", 0); }
    public int crcMode() { return Prefs.getInt("crc", 0); }
    public int termMode() { return Prefs.getInt("term", 2); }
    public boolean own() { return Prefs.getBoolean("own", true); }
    public boolean qcEnter() { return Prefs.getBoolean("qcEnter", true); }
    public boolean autoLog() { return Prefs.getBoolean("autolog", true); }
    public boolean promptNoConn() { return Prefs.getBoolean("promptNoConn", true); }
    public int fontSize() { return Prefs.getInt("font", 13); }

    // ---------------- 面板入口 ----------------

    private void openBle() {
        new BleDialog(this).setVisible(true);
    }

    private void openQuick() {
        new QuickDialog(this).setVisible(true);
    }

    private void openAccounts() {
        new AccountDialog(this).setVisible(true);
    }

    private void openLogs() {
        new LogsDialog(this).setVisible(true);
    }

    private void openSettings() {
        new SettingsDialog(this).setVisible(true);
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Throwable ignored) {
        }
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }
}
