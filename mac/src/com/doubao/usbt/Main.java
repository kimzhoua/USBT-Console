package com.doubao.usbt;

import com.doubao.usbt.core.Crc16;
import com.doubao.usbt.core.Hex;
import com.doubao.usbt.ui.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.nio.charset.Charset;
import java.util.Arrays;

/** USBT Console 桌面端主窗口：USB 串口 + BLE 终端。 */
public class Main extends JFrame {

    private static final String[] BAUDS = {"9600", "19200", "38400", "57600", "115200", "230400", "460800", "921600"};
    private static final int MAX_TERM = 60_000;

    final QuickCommands qc = new QuickCommands();
    final Accounts accounts = new Accounts();
    final Logs logs = new Logs();
    final ServerManager servers = new ServerManager();
    final SessionStore sessions = new SessionStore();

    private volatile Link link;
    /** 在线会话表；Stage 2 起一个标签页对应一个 LiveSession，可并行。 */
    private final java.util.List<LiveSession> live = new java.util.ArrayList<>();
    private LiveSession active;
    private boolean ctrlHeld;

    private Drop<String> portDrop;
    private Btn histBtn;
    /** 串口历史每行：端口 \u0001 时间戳 */
    private static final String USB_HIST_SEP = "\u0001";
    private Drop<String> baudDrop;
    private Btn connectBtn;
    /** 顶部连接工具栏（端口 / 速率 / 连接 / BLE），可在设置里隐藏。 */
    private Card connBar;
    private Btn ctrlBtn;
    private Pill pill;
    private JLabel deviceLabel;
    private Dot statusDot;

    private JTextArea term;
    private boolean globalKeys;
    private SessionSidebar sidebar;
    private Chip encChip, eolChip, crcChip, byteChip;
    private JPanel hintPanel;

    private long rxBytes, txBytes;

    /** 串口字节流解码器：多字节字符被拆包时不会解成乱码 */
    private final com.doubao.usbt.core.StreamText rxText =
            new com.doubao.usbt.core.StreamText(java.nio.charset.StandardCharsets.UTF_8);
    /** 收字节先攒着，50ms 一次批量上屏，免得每包都全量重排文本 */
    private final StringBuilder pendingOut = new StringBuilder();
    private javax.swing.Timer flushTimer;
    /** 时间戳模式下用：当前是否处在行首 */
    private boolean lineStart = true;
    /** 是否跟随最底部：滚到下面才自动跟随新输出，用户往上翻就停住不动 */
    private boolean followTail = true;
    private JScrollPane termScroll;
    /** 自己把滚动条拉到底时先挂个标记，别让监听器把它当成用户在往上翻 */
    private boolean scrollingProgrammatically;
    /** 串口热插拔轮询 */
    private javax.swing.Timer portTimer;
    /** 上一次建界面时底部工具栏是否隐藏，用来判断设置改完要不要重建。 */
    private boolean lastKeysHidden;

    public Main() {
        super("USBT Console");
        // 兜底：任何没被接住的异常都落到 crash.log，别只剩一个闪退
        Thread.setDefaultUncaughtExceptionHandler((th, t) -> {
            logCrash("线程 " + th.getName(), t);
            System.err.println("未捕获异常：" + t);
        });
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1040, 660));
        setSize(new Dimension(1180, 780));
        setLocationRelativeTo(null);
        setContentPane(buildRoot());
        setJMenuBar(buildMenuBar());

        logs.adoptOrphans();
        if (Boolean.getBoolean("usbt.demo")) seedDemoSessions();
        refreshPorts();
        startPortWatch();
        // 关窗口直接退出时，先把 BLE 连接真正交还系统，否则 macOS 可能留着挂起连接
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                Link l = link;
                if (l instanceof BleLink) ((BleLink) l).closeBlocking(900);
                else if (l != null) l.close();
                servers.shutdown();
            } catch (Throwable ignored) {
            }
        }, "usbt-shutdown"));
        refreshMeta();
        updateHint();

        // 打开就能直接敲：焦点默认落在终端上，窗口重新激活时也抢回来
        SwingUtilities.invokeLater(() -> {
            if (term != null) term.requestFocusInWindow();
        });
        addWindowFocusListener(new WindowAdapter() {
            @Override public void windowGainedFocus(WindowEvent e) {
                SwingUtilities.invokeLater(() -> {
                    if (term != null && !term.isFocusOwner()) term.requestFocusInWindow();
                });
            }
        });

        if (Boolean.getBoolean("usbt.demo")) SwingUtilities.invokeLater(this::demoFill);
        String demoDialog = System.getProperty("usbt.dialog");
        if (demoDialog != null) {
            SwingUtilities.invokeLater(() -> {
                switch (demoDialog) {
                    case "settings": openSettings(); break;
                    case "quick": openQuick(); break;
                    case "account": openAccounts(); break;
                    case "logs": openLogs(); break;
                    case "ble": openBle(); break;
                    case "net": openNet(); break;
                    case "servers": openServers(); break;
                    case "edit": {
                        Session es = sessions.list().isEmpty() ? new Session(Session.SERIAL) : sessions.list().get(0);
                        editSession(es);
                        break;
                    }
                    default: break;
                }
            });
        }
    }

    // ================= 界面骨架 =================

    private JComponent buildRoot() {
        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.quality(g0);
                int w = getWidth(), h = getHeight();
                g.setPaint(new GradientPaint(0, 0, Ui.BG_TOP, 0, Math.max(1, h), Ui.BG));
                g.fillRect(0, 0, w, h);
                Graphics2D glow = Ui.quality(g);
                glow.setPaint(new RadialGradientPaint(
                        new Point((int) (w * 0.22), (int) (-h * 0.18)), (float) (w * 0.85f),
                        new float[]{0f, 1f},
                        new Color[]{new Color(76, 141, 255, 40), new Color(76, 141, 255, 0)}));
                glow.fillRect(0, 0, w, h);
                glow.dispose();
                g.dispose();
            }
        };
        root.setOpaque(false);
        root.add(buildHeader(), BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(12, 16, 0, 16));
        sidebar = new SessionSidebar(this, sessions);
        int sideW = Math.max(170, Prefs.getInt("sidebarW", 220));
        sidebar.setPreferredSize(new Dimension(sideW, 100));
        sidebar.setMinimumSize(new Dimension(170, 100));
        JComponent terminal = buildTerminalCard();
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar, terminal);
        split.setBorder(null);
        split.setOpaque(false);
        split.setDividerSize(5);
        split.setResizeWeight(0);
        split.setOneTouchExpandable(false);
        split.setContinuousLayout(true);
        split.setDividerLocation(sideW);
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            int w = split.getDividerLocation();
            if (w > 170) Prefs.setInt("sidebarW", w);
        });
        center.add(split, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);

        lastKeysHidden = keysHidden();
        if (!lastKeysHidden) {
            JPanel south = new JPanel(new BorderLayout());
            south.setOpaque(false);
            south.setBorder(new EmptyBorder(10, 16, 14, 16));
            south.add(buildComposer(), BorderLayout.CENTER);
            root.add(south, BorderLayout.SOUTH);
        }
        return root;
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(14, 16, 0, 16));

        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(new Brand("USBT Console", "串口 · 蓝牙终端"), BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        pill = new Pill("未连接");
        pill.setOnClick(this::pillDisconnect);
        pill.setToolTipText("点击断开当前连接");
        right.add(pill);
        right.add(vspace(6));
        right.add(toolButton("网络", Icons.Kind.TERM, this::openNet));
        right.add(toolButton("服务器", Icons.Kind.SERVER, this::openServers));
        right.add(toolButton("快捷命令", Icons.Kind.BOLT, this::openQuick));
        right.add(toolButton("账号", Icons.Kind.USER, this::openAccounts));
        right.add(toolButton("日志", Icons.Kind.DOC, this::openLogs));
        right.add(toolButton("设置", Icons.Kind.SLIDERS, this::openSettings));
        right.add(toolButton(Ui.isLight() ? "深色" : "浅色", Icons.Kind.SUN, this::toggleTheme));
        row.add(right, BorderLayout.EAST);
        header.add(row, BorderLayout.NORTH);

        connBar = new Card(new GridBagLayout()).radius(11);
        connBar.setBorder(new EmptyBorder(8, 12, 8, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.insets = new Insets(0, 0, 0, 8);
        c.anchor = GridBagConstraints.WEST;

        connBar.add(caption("端口"), c);
        portDrop = new Drop<String>("没有发现串口");
        portDrop.height(34);
        portDrop.width(300);
        portDrop.onChange(v -> Prefs.set("usbPort", v == null ? "" : v));
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 0;
        connBar.add(portDrop, c);

        c.fill = GridBagConstraints.NONE;
        connBar.add(caption("速率"), c);
        baudDrop = new Drop<String>("9600").height(34);
        baudDrop.setPreferredSize(new Dimension(112, 34));
        baudDrop.setItems(Arrays.asList(BAUDS));
        baudDrop.setSelected(Prefs.getString("usbBaud", "9600"));
        baudDrop.onChange(v -> Prefs.set("usbBaud", v));
        connBar.add(baudDrop, c);

        Btn refresh = new Btn("", Icons.Kind.REFRESH, Btn.Variant.GHOST).height(34);
        refresh.padX(9);
        refresh.setToolTipText("刷新串口列表");
        refresh.addActionListener(e -> refreshPorts());
        connBar.add(refresh, c);

        histBtn = new Btn("", Icons.Kind.HIST, Btn.Variant.GHOST).height(34);
        histBtn.padX(9);
        histBtn.setToolTipText("串口连接历史");
        histBtn.addActionListener(e -> showUsbHistory());
        connBar.add(histBtn, c);

        connectBtn = new Btn("连接", Icons.Kind.POWER, Btn.Variant.PRIMARY).height(34).bold();
        connectBtn.padX(16);
        connectBtn.addActionListener(e -> onConnectToggle());
        connBar.add(connectBtn, c);

        // USB 那三样（速率 / 刷新 / 连接）跟着端口走，右边只留 BLE 设备
        JPanel glue = new JPanel();
        glue.setOpaque(false);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        connBar.add(glue, c);
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;

        Btn ble = new Btn("BLE 设备", Icons.Kind.BT, Btn.Variant.GHOST).height(34);
        ble.addActionListener(e -> openBle());
        connBar.add(ble, c);

        header.add(connBar, BorderLayout.CENTER);
        connBar.setVisible(showConnBar());
        return header;
    }

    private JComponent vspace(int w) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setPreferredSize(new Dimension(w, 1));
        return p;
    }

    private JLabel caption(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.sans(12));
        l.setForeground(Ui.SUB);
        return l;
    }

    private Btn toolButton(String text, Icons.Kind icon, Runnable action) {
        Btn b = new Btn(text, icon, Btn.Variant.QUIET).height(30).padX(10);
        b.addActionListener(e -> action.run());
        return b;
    }

    private JComponent buildTerminalCard() {
        Card card = new Card(new BorderLayout()).radius(13);

        JPanel strip = new JPanel(new BorderLayout());
        strip.setOpaque(false);
        strip.setBorder(new EmptyBorder(10, 14, 6, 12));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        statusDot = new Dot(Ui.FAINT);
        left.add(statusDot);
        deviceLabel = new JLabel("未选择设备");
        deviceLabel.setFont(Ui.sans(12));
        deviceLabel.setForeground(Ui.SUB);
        left.add(deviceLabel);
        strip.add(left, BorderLayout.WEST);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        chips.setOpaque(false);
        encChip = new Chip("UTF-8");
        eolChip = new Chip("LF");
        crcChip = new Chip("无校验");
        byteChip = new Chip("RX 0 B  ·  TX 0 B");
        byteChip.height(20);
        chips.add(encChip);
        chips.add(eolChip);
        chips.add(crcChip);
        chips.add(byteChip);
        strip.add(chips, BorderLayout.EAST);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(strip, BorderLayout.CENTER);
        head.add(Ui.hairline(), BorderLayout.SOUTH);
        card.add(head, BorderLayout.NORTH);

        term = new JTextArea();
        term.setFont(Ui.mono(fontSize()));
        term.setForeground(Ui.TERM_FG);
        term.setCaretColor(Ui.TERM_FG);
        term.setSelectionColor(Ui.SELECTION);
        term.setSelectedTextColor(Ui.TEXT);
        term.setOpaque(false);
        term.setEditable(false);
        term.setLineWrap(true);
        term.setWrapStyleWord(false);
        term.setBorder(new EmptyBorder(4, 12, 12, 10));
        // 键盘焦点默认会把 Tab 当「跳到下一个控件」，第一次按 Tab 只会把焦点跳走、根本不进终端，
        // 结果要按第二次才补全命令；关掉遍历键，Tab 才能老老实实变成 0x09 发给设备
        term.setFocusTraversalKeysEnabled(false);
        installTermInput();

        // JTextArea 默认的 caret 会在插入时偷偷把光标挪到末尾、再异步滚到底，
        // 用户正往上翻历史时页面会被拽走；这里换一个只跟「是否在底部」联动、
        // 且插入不动光标的 caret，滚动全部由 scrollToTail / restoreScroll 控制。
        javax.swing.text.DefaultCaret dc = new javax.swing.text.DefaultCaret() {
            @Override
            protected void adjustVisibility(Rectangle nloc) {
                if (allowCaretScroll) super.adjustVisibility(nloc);
            }
            // 终端是只读的，DefaultCaret 默认只在「可编辑」时才让光标可见；
            // 这里改成只要拿到焦点就显示，不然屏幕上那根竖线就没了
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                setVisible(true);
                setSelectionVisible(true);
            }
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                setVisible(false);
            }
        };
        dc.setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        dc.setBlinkRate(500);
        term.setCaret(dc);
        // 换 caret 时如果终端已经拿到焦点，新的 caret 收不到 focusGained 事件，
        // 会一直停在 active=false 状态，屏幕上就看不到那根闪烁的光标
        if (term.isFocusOwner()) dc.setVisible(true);
        JScrollPane sp = new JScrollPane(term);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(new EmptyBorder(0, 2, 8, 2));
        termScroll = sp;
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Ui.slimScroll(sp, new Color(0, 0, 0, 0));

        hintPanel = buildHint();

        JPanel stack = new JPanel(new GridBagLayout());
        stack.setOpaque(false);
        GridBagConstraints fill = new GridBagConstraints();
        fill.gridx = 0; fill.gridy = 0; fill.gridwidth = 1; fill.gridheight = 1;
        fill.weightx = 1; fill.weighty = 1; fill.fill = GridBagConstraints.BOTH;
        stack.add(sp, fill);
        GridBagConstraints center = new GridBagConstraints();
        center.gridx = 0; center.gridy = 0;
        center.anchor = GridBagConstraints.CENTER;
        center.insets = new Insets(0, 0, 18, 0);
        stack.add(hintPanel, center);
        card.add(stack, BorderLayout.CENTER);

        return card;
    }

    private JPanel buildHint() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(0, 0, 40, 0));

        JComponent glyph = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = Ui.quality(g);
                int w = getWidth(), h = getHeight();
                double s = 44;
                double x = (w - s) / 2.0, y = (h - s) / 2.0;
                g2.setColor(Ui.CARD2);
                g2.fill(new RoundRectangle2D.Double(x, y, s, s, 16, 16));
                Ui.stroke(g2, x, y, s, s, 16, Ui.CARD3, 1f);
                Icons.drawCenter(g2, Icons.Kind.TERM, w / 2, h / 2, 22, Ui.FAINT);
                g2.dispose();
            }
        };
        glyph.setOpaque(false);
        glyph.setPreferredSize(new Dimension(56, 56));
        glyph.setMinimumSize(new Dimension(56, 56));
        glyph.setMaximumSize(new Dimension(56, 56));
        glyph.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel t = new JLabel("还没有连接设备");
        t.setFont(Ui.sansBold(14));
        t.setForeground(Ui.SUB);
        t.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel s = new JLabel("在上方选择串口后点「连接」，或通过「BLE 设备」接入");
        s.setFont(Ui.sans(12));
        s.setForeground(Ui.FAINT);
        s.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel k = new JLabel("提示：点一下终端即可直接打字，Ctrl + 字母 发控制字符");
        k.setFont(Ui.sans(11));
        k.setForeground(Ui.FAINT);
        k.setAlignmentX(Component.CENTER_ALIGNMENT);

        p.add(glyph);
        p.add(Box.createVerticalStrut(12));
        p.add(t);
        p.add(Box.createVerticalStrut(6));
        p.add(s);
        p.add(Box.createVerticalStrut(14));
        p.add(k);
        return p;
    }

    private JComponent buildComposer() {
        Card card = new Card(new BorderLayout(0, 6)).radius(13);

        JPanel keys = new JPanel(new BorderLayout());
        keys.setOpaque(false);
        keys.setBorder(new EmptyBorder(9, 10, 9, 12));

        JPanel caps = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        caps.setOpaque(false);
        String[] labels = {"Tab", "Esc", "Ctrl", "↑", "↓", "←", "→", "⏎", "⌫"};
        for (String k : labels) {
            KeyCap b = new KeyCap(k);
            // 软按键不抢焦点，点完焦点仍留在终端上，键盘可以继续敲
            b.setFocusable(false);
            b.addActionListener(e -> {
                onKey(k);
                if (term != null) term.requestFocusInWindow();
            });
            if ("Ctrl".equals(k)) ctrlBtn = b;
            caps.add(b);
        }
        keys.add(caps, BorderLayout.WEST);

        JLabel hint = new JLabel("点终端直接打字 · Ctrl + 字母 直发控制字符");
        hint.setFont(Ui.sans(11));
        hint.setForeground(Ui.FAINT);
        keys.add(hint, BorderLayout.EAST);
        card.add(keys, BorderLayout.CENTER);

        card.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (term != null) term.requestFocusInWindow();
            }
        });
        return card;
    }

    /** 状态小圆点。 */
    private static class Dot extends JComponent {
        private Color color;

        Dot(Color c) {
            this.color = c;
            setOpaque(false);
        }

        void set(Color c) {
            this.color = c;
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(10, 10);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Ui.quality(g);
            double d = 7;
            double x = (getWidth() - d) / 2.0, y = (getHeight() - d) / 2.0;
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 55));
            g2.fill(new Ellipse2D.Double(x - 3, y - 3, d + 6, d + 6));
            g2.setColor(color);
            g2.fill(new Ellipse2D.Double(x, y, d, d));
            g2.dispose();
        }
    }

    // ================= 连接 =================

    /** 记一条串口连接历史（按端口去重，最多 8 条，新的在前）。 */
    private void usbHistAdd(String port) {
        if (port == null || port.trim().isEmpty()) return;
        java.util.List<String> keep = new java.util.ArrayList<>();
        String raw = Prefs.getString("usbHist", "");
        for (String line : raw.split("\n")) {
            if (line.trim().isEmpty()) continue;
            if (line.split(USB_HIST_SEP)[0].equals(port)) continue;
            keep.add(line);
        }
        keep.add(0, port + USB_HIST_SEP + System.currentTimeMillis());
        while (keep.size() > 8) keep.remove(keep.size() - 1);
        Prefs.set("usbHist", String.join("\n", keep));
    }

    /** 读串口历史：每项 {端口, 时间戳}。 */
    private java.util.List<String[]> usbHist() {
        java.util.List<String[]> list = new java.util.ArrayList<>();
        for (String line : Prefs.getString("usbHist", "").split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] f = line.split(USB_HIST_SEP);
            if (f.length < 2) continue;
            list.add(new String[]{f[0], f[1]});
        }
        return list;
    }

    private static String histTime(String ts) {
        long t;
        try {
            t = Long.parseLong(ts);
        } catch (Throwable e) {
            return "";
        }
        return new java.text.SimpleDateFormat("MM-dd HH:mm").format(new java.util.Date(t));
    }

    /** 端口旁边那个时钟按钮：列出以前连过、点一下直接连回去。 */
    private void showUsbHistory() {
        java.util.List<String[]> list = usbHist();
        StyledMenu menu = new StyledMenu();
        if (list.isEmpty()) {
            menu.add(new StyledMenu.Item("还没有连接记录", Icons.Kind.HIST, "", () -> {}));
        } else {
            for (String[] e : list) {
                menu.add(new StyledMenu.Item(e[0] + "  ·  " + histTime(e[1]), Icons.Kind.HIST,
                        "", () -> useHistPort(e[0])));
            }
            menu.separatorAfter();
            menu.add(new StyledMenu.Item("清除历史", Icons.Kind.TRASH, "", true, () -> {
                Prefs.set("usbHist", "");
                Toast.show(this, "已清除串口历史");
            }));
        }
        menu.build().show(histBtn, 0, histBtn.getHeight() + 4);
    }

    /** 从历史里挑一个端口：现在插着就直接连，拔了就给个提示。 */
    private void useHistPort(String port) {
        if (link != null && link.isConnected()) detachLink();
        refreshPorts();
        java.util.List<String> ports = java.util.Arrays.asList(SerialLink.listPorts());
        if (!ports.contains(port)) {
            Toast.show(this, "这个串口现在没接入：" + port);
            return;
        }
        portDrop.setSelected(port);
        Prefs.set("usbPort", port);
        onConnectToggle();
    }

    private void refreshPorts() {
        String sel = portDrop.getSelected();
        if (sel == null || sel.isEmpty()) sel = Prefs.getString("usbPort", "");
        java.util.List<String> ports = java.util.Arrays.asList(SerialLink.listPorts());
        portDrop.setItems(ports);
        if (sel != null && ports.contains(sel)) portDrop.setSelected(sel);
        portDrop.setEnabled(!ports.isEmpty());
    }

    /** 插拔适配器不用手动点刷新：没连接时每 2 秒看一眼列表。 */
    private void startPortWatch() {
        if (portTimer != null) return;
        portTimer = new javax.swing.Timer(2000, e -> {
            if (!connected() && portDrop != null) refreshPorts();
        });
        portTimer.start();
    }

    /** 点顶部状态胶囊断开连接，先二次确认。 */
    private void pillDisconnect() {
        if (link == null || !link.isConnected()) return;
        if (!ConfirmDialog.confirm(this, "断开连接", "确定要断开当前连接吗？", "断开", true)) return;
        detachLink();
    }

    private void onConnectToggle() {
        if (link != null && link.isConnected()) {
            detachLink();
            return;
        }
        String port = portDrop.getSelected();
        if (port == null || port.isEmpty()) {
            warnNoConn();
            return;
        }
        int baud;
        try {
            baud = Integer.parseInt(String.valueOf(baudDrop.getSelected()));
        } catch (Throwable t) {
            baud = 9600;
        }
        setStatus("连接中…", Ui.WARN, true);
        try {
            Session ss = new Session(Session.SERIAL);
            ss.port = port;
            ss.baud = String.valueOf(baud);
            SerialLink sl = new SerialLink(port, baud, 0, linkListener());
            attachLink(sl, port + " @" + baud, ss, false);
            persistActive(ss);
            usbHistAdd(port);
        } catch (Throwable t) {
            link = null;
            setStatus("连接失败", Ui.DANGER, false);
            ConfirmDialog.alert(this, "串口打开失败", String.valueOf(t.getMessage()));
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

    /** 后台起一条 SSH / Telnet 链路，连上后挂到当前终端。 */
    private void connectNet(Session s) {
        persistActive(s);
        new Thread(() -> {
            try {
                final Link netLink;
                final String name;
                if (Session.SSH.equals(s.type)) {
                    int p = parseInt(s.netPort, 22);
                    SshLink l = new SshLink(s.host, p, s.user, s.pass, s.keyPath, s.keyPass, linkListener());
                    l.connect(8000);
                    netLink = l;
                    name = l.describe();
                } else {
                    int p = parseInt(s.netPort, 23);
                    TelnetLink l = new TelnetLink(s.host, p, linkListener());
                    l.connect();
                    netLink = l;
                    name = l.describe();
                }
                SwingUtilities.invokeLater(() -> attachPending(netLink, name, s));
            } catch (Throwable t) {
                logCrash("网络连接 " + s.describe(), t);
                SwingUtilities.invokeLater(() ->
                        ConfirmDialog.alert(Main.this, "连接失败", String.valueOf(t.getMessage())));
            }
        }, "net-connect").start();
    }

    private static int parseInt(String v, int def) {
        try { return Integer.parseInt(v.trim()); } catch (Throwable t) { return def; }
    }

    private void openNet() {
        new NetConnectDialog(this, sessions, this::connectNet).setVisible(true);
    }

    private void openServers() {
        new ServerDialog(this, servers).setVisible(true);
    }

    // ================= 会话档案（左侧列表） =================

    /** 双击 / 右键「连接」：按档案类型起对应链路。 */
    public void connectProfile(Session s) {
        if (s == null) return;
        if (Session.SERIAL.equals(s.type)) {
            if (portDrop != null) {
                portDrop.setSelected(s.port);
                Prefs.set("usbPort", s.port);
            }
            if (baudDrop != null) {
                baudDrop.setSelected(s.baud);
                Prefs.set("usbBaud", s.baud);
            }
            onConnectToggle();
        } else if (Session.BLE.equals(s.type)) {
            openBle();
        } else {
            connectNet(s);
        }
    }

    /** 右键「属性」：编辑档案，保存后写回列表。 */
    public void editSession(Session s) {
        Session edited = SessionEditDialog.show(this, sessions, s);
        if (edited != null) {
            sessions.upsert(edited);
            if (sidebar != null) sidebar.refresh();
        }
    }

    public void deleteSession(Session s) {
        boolean ok = ConfirmDialog.confirm(this, "删除会话", "删除「" + s.title() + "」？", "删除", true);
        if (ok) {
            sessions.delete(s.id);
            if (sidebar != null) sidebar.refresh();
        }
    }

    /** 把刚连接的会话按身份去重写进左侧列表（串口 / BLE / SSH / Telnet 通用）。 */
    public void persistActive(Session s) {
        if (s == null) return;
        sessions.upsertByIdentity(s);
        if (sidebar != null) sidebar.refresh();
    }

    /** 侧栏「+」：选择要新建的连接类型。 */
    public void openNewSessionMenu(Btn anchor) {
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("串口", Icons.Kind.REFRESH, "", this::newSerialProfile));
        m.add(new StyledMenu.Item("SSH / Telnet", Icons.Kind.TERM, "", this::openNet));
        m.add(new StyledMenu.Item("BLE 设备", Icons.Kind.BT, "", this::openBle));
        m.build().show(anchor, 0, anchor.getHeight() + 4);
    }

    private void newSerialProfile() {
        Session s = SessionEditDialog.show(this, sessions, new Session(Session.SERIAL));
        if (s != null) {
            sessions.upsert(s);
            if (sidebar != null) sidebar.refresh();
        }
    }

    /** 演示模式：塞几条样例会话，方便截图核对侧栏观感。 */
    private void seedDemoSessions() {
        if (!sessions.list().isEmpty()) return;
        Session a = new Session(Session.SERIAL);
        a.name = "核心交换机"; a.port = "/dev/cu.debug-console"; a.baud = "9600";
        Session b = new Session(Session.SSH);
        b.name = "防火墙"; b.host = "192.168.1.1"; b.netPort = "22"; b.user = "admin";
        Session c = new Session(Session.TELNET);
        c.host = "192.168.1.2"; c.netPort = "23";
        sessions.upsert(a); sessions.upsert(b); sessions.upsert(c);
        if (sidebar != null) sidebar.refresh();
    }

    /** 接入一条链路（串口 / BLE 通用），替换现有链路并开始自动记录。 */
    public void attachLink(Link l, String name) {
        attachLink(l, name, false);
    }

    /** 接入一条还在握手的链路（BLE）：先按「连接中…」占位，等设备就绪后再翻成已连接。 */
    public void attachPending(Link l, String name) {
        attachLink(l, name, true);
    }

    public void attachPending(Link l, String name, Session profile) {
        attachLink(l, name, profile, true);
    }

    private void attachLink(Link l, String name, boolean pending) {
        attachLink(l, name, null, pending);
    }

    private void attachLink(Link l, String name, Session profile, boolean pending) {
        detachLink();
        rxText.reset(charset());
        pendingOut.setLength(0);
        lineStart = true;
        LiveSession ls = new LiveSession(profile == null ? new Session(guessType(l)) : profile.copy());
        ls.link = l;
        ls.displayName = name == null ? "" : name;
        ls.connecting = pending;
        live.add(ls);
        active = ls;
        link = l;
        String detail = ls.displayName;
        if (pending) {
            setStatus("连接中…", Ui.WARN, true);
        } else {
            setStatus("已连接", Ui.OK, true);
        }
        deviceLabel.setText(detail.isEmpty() ? "连接中…" : detail);
        deviceLabel.setForeground(Ui.TEXT);
        connectBtn.setText("断开");
        connectBtn.setVariant(Btn.Variant.SOFT);
        if (autoLog()) logs.startAuto(detail);
        updateHint();
        // 连上后把焦点交回终端，直接可以敲命令
        if (term != null) term.requestFocusInWindow();
    }

    private static String guessType(Link l) {
        if (l instanceof BleLink) return Session.BLE;
        if (l instanceof SshLink) return Session.SSH;
        if (l instanceof TelnetLink) return Session.TELNET;
        return Session.SERIAL;
    }

    public void detachLink() {
        boolean ble = false;
        if (active != null) {
            live.remove(active);
            active = null;
        }
        if (link != null) {
            ble = link instanceof BleLink;
            link.close();
            link = null;
        }
        logs.stopAuto();
        stopRecording(true);
        setStatus(ble ? "断开中…" : "未连接", ble ? Ui.WARN : Ui.FAINT, false);
        deviceLabel.setText("未选择设备");
        deviceLabel.setForeground(Ui.SUB);
        connectBtn.setText("连接");
        connectBtn.setVariant(Btn.Variant.PRIMARY);
        updateHint();
    }

    void onLinkState(String state, String detail) {
        SwingUtilities.invokeLater(() -> {
            if ("connected".equals(state)) {
                setStatus("已连接", Ui.OK, true);
                deviceLabel.setText(detail == null || detail.isEmpty() ? "已连接" : detail);
                deviceLabel.setForeground(Ui.TEXT);
                connectBtn.setText("断开");
                connectBtn.setVariant(Btn.Variant.SOFT);
            } else if ("connecting".equals(state)) {
                // BLE 还在握手：终端页保持「连接中…」，不把链路判成已连接
                setStatus("连接中…", Ui.WARN, true);
                if (detail != null && !detail.isEmpty()) deviceLabel.setText(detail);
                deviceLabel.setForeground(Ui.TEXT);
                connectBtn.setText("断开");
                connectBtn.setVariant(Btn.Variant.SOFT);
            } else if ("released".equals(state)) {
                setStatus("未连接", Ui.FAINT, false);
                deviceLabel.setText("未选择设备");
                deviceLabel.setForeground(Ui.SUB);
                connectBtn.setText("连接");
                connectBtn.setVariant(Btn.Variant.PRIMARY);
                link = null;
                logs.stopAuto();
                stopRecording(true);
                if (detail != null && !detail.isEmpty()) {
                    Toast.show(Main.this, detail);
                }
            } else if ("error".equals(state)) {
                setStatus("连接失败", Ui.DANGER, false);
                deviceLabel.setText(detail == null || detail.isEmpty() ? "未选择设备" : detail);
                deviceLabel.setForeground(Ui.DANGER);
                connectBtn.setText("连接");
                connectBtn.setVariant(Btn.Variant.PRIMARY);
                link = null;
                logs.stopAuto();
                stopRecording(true);
            } else {
                setStatus("未连接", Ui.FAINT, false);
                deviceLabel.setText("未选择设备");
                deviceLabel.setForeground(Ui.SUB);
                connectBtn.setText("连接");
                connectBtn.setVariant(Btn.Variant.PRIMARY);
                link = null;
                logs.stopAuto();
                stopRecording(true);
            }
            updateHint();
        });
    }

    private void setStatus(String text, Color color, boolean live) {
        pill.set(text, color, live);
        if (statusDot != null) statusDot.set(color);
    }

    private void updateHint() {
        if (hintPanel == null || term == null) return;
        hintPanel.setVisible(!connected() && term.getText().isEmpty());
    }

    /** 应用设置后刷新状态条与字号。 */
    public void applySettings() {
        rxText.reset(charset());
        term.setForeground(Ui.TERM_FG);
        if (connBar != null) {
            connBar.setVisible(showConnBar());
            connBar.getParent().revalidate();
        }
        if (keysHidden() != lastKeysHidden) {
            rebuildUi();
            return;
        }
        term.setFont(Ui.mono(fontSize()));
        refreshMeta();
    }

    private void refreshMeta() {
        encChip.setText(enc() == 1 ? "GBK" : "UTF-8");
        switch (termMode()) {
            case 1: eolChip.setText("CR"); break;
            case 2: eolChip.setText("LF"); break;
            case 3: eolChip.setText("CRLF"); break;
            default: eolChip.setText("无结尾符"); break;
        }
        switch (crcMode()) {
            case 1: crcChip.setText("CRC16 Modbus"); break;
            case 2: crcChip.setText("CRC16 CCITT"); break;
            default: crcChip.setText("无校验"); break;
        }
        updateByteChip();
    }

    private void updateByteChip() {
        byteChip.setText("RX " + bytes(rxBytes) + "  ·  TX " + bytes(txBytes));
    }

    private static String bytes(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format("%.1f KB", n / 1024.0);
        return String.format("%.1f MB", n / (1024.0 * 1024.0));
    }

    // ================= 收发 =================

    void onRx(byte[] data) {
        rxBytes += data.length;
        String text;
        if (hexView()) {
            text = Hex.toHex(data) + "\n";
        } else {
            try {
                text = rxText.feed(data);
            } catch (Throwable t) {
                text = Hex.clean(data);
            }
        }
        final String out = text;
        SwingUtilities.invokeLater(() -> {
            appendRx(out);
            updateByteChip();
        });
    }

    public void sendRaw(byte[] data) {
        if (link == null || !link.isConnected()) {
            warnNoConn();
            return;
        }
        link.send(data);
        txBytes += data.length;
        SwingUtilities.invokeLater(this::updateByteChip);
    }

    public boolean connected() {
        return link != null && link.isConnected();
    }

    /** 终端直接接管键盘：点一下终端就能打字，字符即时下发到串口/BLE，不再走底部输入框。 */
    private void installTermInput() {
        term.setFocusable(true);
        term.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
        term.addMouseWheelListener(e -> {
            if (e.getWheelRotation() <= 0) return;        // 往上翻，交给默认滚动
            SwingUtilities.invokeLater(() -> {
                if (termScroll == null) return;
                JScrollBar b = termScroll.getVerticalScrollBar();
                int row = term.getFontMetrics(term.getFont()).getHeight();
                // 离底只差三行以内就当作「想回到最新」，直接贴底，恢复跟随
                if (b.getValue() + b.getVisibleAmount() >= b.getMaximum() - Math.max(16, row * 3)) {
                    scrollingProgrammatically = true;
                    try {
                        b.setValue(b.getMaximum());
                    } finally {
                        scrollingProgrammatically = false;
                    }
                }
            });
        });
        term.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    term.requestFocusInWindow();
                    dragging = true;
                }
                if (e.isPopupTrigger()) showTermMenu(e);
            }

            @Override public void mouseReleased(MouseEvent e) {
                dragging = false;
                if (e.isPopupTrigger()) showTermMenu(e);
            }
        });
        // 非编辑态 textarea 依旧会吃掉 Tab/方向键做焦点或光标移动，这里先 consume 掉，改成发控制字符
        term.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.isConsumed()) return;
                if (handleKeyPressed(e)) e.consume();
            }

            @Override public void keyTyped(KeyEvent e) {
                if (e.isConsumed()) return;
                if (handleKeyTyped(e)) e.consume();
            }
        });

        // 兜底：焦点万一跑到标题栏、按钮、空白区上，只要主窗口在前台，按键照样送进终端
        if (globalKeys) return;
        globalKeys = true;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (!isActive() || e.isMetaDown()) return false;
            Component fo = e.getComponent();
            if (fo instanceof JTextComponent) return false;              // 终端自己/其它输入框已经处理
            if (fo != null && !SwingUtilities.isDescendingFrom(fo, getContentPane())) return false; // 弹层、对话框
            if (e.getID() == KeyEvent.KEY_PRESSED) return handleKeyPressed(e);
            if (e.getID() == KeyEvent.KEY_TYPED) return handleKeyTyped(e);
            return false;
        });
    }

    /** 单个按键（不含 Cmd 组合）。返回 true 表示已处理并要吃掉事件。 */
    private boolean handleKeyPressed(KeyEvent e) {
        if (!isActive()) return false;
        if (e.isMetaDown()) {
            switch (e.getKeyCode()) {
                case KeyEvent.VK_C: copySelection(); return true;
                case KeyEvent.VK_V: pasteClipboard(); return true;
                case KeyEvent.VK_A: term.selectAll(); return true;
                case KeyEvent.VK_F: findInTerminal(); return true;
                case KeyEvent.VK_G: findNext(); return true;
                case KeyEvent.VK_K: clearTerminal(); return true;
                case KeyEvent.VK_S: saveScreen(); return true;
                case KeyEvent.VK_EQUALS:
                case KeyEvent.VK_PLUS: fontStep(1); return true;
                case KeyEvent.VK_MINUS: fontStep(-1); return true;
                case KeyEvent.VK_0: fontStep(0); return true;
                default: return false;
            }
        }
        boolean ctrl = e.isControlDown() || ctrlHeld;
        if (ctrl) {
            byte b = controlFromEvent(e);
            if (b >= 0) {
                sendRaw(new byte[]{b});
                if (ctrlHeld && !e.isControlDown()) {
                    ctrlHeld = false;
                    refreshCtrlButton();
                }
                return true;
            }
        }
        switch (e.getKeyCode()) {
            case KeyEvent.VK_ENTER:      termEnter(); return true;
            case KeyEvent.VK_TAB:        sendRaw(new byte[]{'\t'}); return true;
            case KeyEvent.VK_ESCAPE:     sendRaw(new byte[]{0x1B}); return true;
            case KeyEvent.VK_BACK_SPACE: termBackspace(); return true;
            case KeyEvent.VK_UP:         onKey("↑"); return true;
            case KeyEvent.VK_DOWN:       onKey("↓"); return true;
            case KeyEvent.VK_LEFT:       onKey("←"); return true;
            case KeyEvent.VK_RIGHT:      onKey("→"); return true;
            default: return false;
        }
    }

    /** 可见字符。返回 true 表示已下发。 */
    private boolean handleKeyTyped(KeyEvent e) {
        if (e.isControlDown() || e.isMetaDown() || e.isAltDown()) return false;
        char ch = e.getKeyChar();
        if (ch == KeyEvent.CHAR_UNDEFINED || ch < 32 || ch == 127) return false;
        typeChar(ch);
        return true;
    }

    /** 敲一个可见字符：直接发给设备，本机先上屏，并登记等待设备回显抵消。 */
    private void typeChar(char ch) {
        if (!connected()) { warnNoConn(); return; }
        caretBack = 0;
        sendRaw(String.valueOf(ch).getBytes(charset()));
        if (ch == ' ' && cleanMore()) {              // 空格翻页：屏幕上的 More 提示收掉，不留空格
            if (dropShownMore()) {
                echoAhead(" ");
                return;
            }
            armMoreWait();                           // 提示还没上屏，等它到了再抹
        }
        if (!own()) return;
        appendTextNow(String.valueOf(ch));
        echoAhead(String.valueOf(ch));
    }

    private void termEnter() {
        if (!connected()) { warnNoConn(); return; }
        caretBack = 0;
        String cmd = currentInputLine();
        sendRaw(endingBytes());
        if (recArmed) beginRec(cmd);
        echoPending.setLength(0);               // 回车后不再等字符回显
        if (own()) appendTextNow("\n");
    }

    private void termBackspace() {
        if (!connected()) { warnNoConn(); return; }
        sendRaw(new byte[]{0x08});
        caretBack = 0;
        echoPending.setLength(0);
        // 本机回显时已经自己删了一格，设备回的 ESC[1D 只用来抵消，别再删第二格；
        // 本机回显关掉时靠设备回显来删，所以这里不能登记抵消，否则屏幕上永远删不掉
        bsEcho = own() ? 1 : 0;
        if (!own()) return;
        int len = term.getDocument().getLength();
        if (len <= 0) return;
        try {
            if (term.getText().charAt(len - 1) != '\n') {
                term.getDocument().remove(len - 1, 1);
                logs.trimTail(1);
            }
        } catch (Exception ignored) {
        }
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
                if (recArmed) beginRec(line);
                final String shown = line + (enter ? endingPreview() : "");
                SwingUtilities.invokeLater(() -> {
                    if (own()) {
                        appendTx(shown);
                        echoAhead(line);          // 设备会把这行回声回来，登记好等着抵消
                    }
                });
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
            case "←":
                arrowPending++;
                arrowAt = System.currentTimeMillis();
                sendRaw(new byte[]{0x1B, '[', 'D'});
                break;
            case "→":
                arrowPending++;
                arrowAt = System.currentTimeMillis();
                sendRaw(new byte[]{0x1B, '[', 'C'});
                break;
            case "⏎": sendRaw(endingBytes()); break;
            case "⌫": sendRaw(new byte[]{'\b'}); break;
        }
    }

    private void refreshCtrlButton() {
        if (ctrlBtn == null) return;
        ctrlBtn.active(ctrlHeld);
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

    /** 待抵消的本地回显：设备把刚发出去的命令回显回来时逐字吃掉，免得屏幕上出现两遍 */
    private final StringBuilder echoPending = new StringBuilder();
    private long echoPendingAt;

    // ---------- 手动记录（从下条命令开始） ----------
    /** 已挂起，等下一条命令发出后真正开记 */
    private boolean recArmed;
    /** 正在记录中 */
    private boolean recActive;
    private String recPendingName = "";
    private boolean recWantTs;
    private final StringBuilder recBuf = new StringBuilder();

    /** 设备回显里 ANSI 控制序列的解析状态：0 正常 / 1 已收 ESC / 2 CSI 参数 / 3 OSC 串 */
    private int ansiState;
    private final StringBuilder csi = new StringBuilder();
    /** 本地已删掉一个字符、等设备回显的 CSI D 来抵消，避免一次退格删两格 */
    private int bsEcho;
    /** 分页提示后面设备会补一串空格清屏，这些空格要跨包跳过 */
    private boolean moreSkipSpaces;
    /** 设备光标相对输入行末尾的偏移（按 ← 变大、按 → 变小），0 表示在行尾 */
    private int caretBack;
    /** 鼠标正在拖选文字，这时别抢滚动位置；只是有选区不算 */
    private boolean dragging;
    /** 按过空格翻页、但提示还没上屏的时刻；0 表示没在等 */
    private long moreWait;
    private javax.swing.Timer moreTimer;
    /** 只有我们主动摆光标时才允许 caret 顺手滚动，选区变化不要动视口 */
    private boolean allowCaretScroll;
    /** 刚发出去的方向键个数：设备回的 ESC[C / ESC[D 只是挪光标，不能当成退格去删字 */
    private int arrowPending;
    private long arrowAt;

    private void echoAhead(String s) {
        if (s == null || s.isEmpty()) return;
        echoPending.setLength(0);
        echoPending.append(s);
        echoPendingAt = System.currentTimeMillis();
    }

    void appendRx(String text) {
        if (text == null || text.isEmpty()) return;
        if (echoPending.length() > 0 && System.currentTimeMillis() - echoPendingAt > 2500) {
            echoPending.setLength(0);            // 设备压根不回显，作废，别去吃后面的真输出
        }
        int i = 0;
        while (i < text.length() && echoPending.length() > 0
                && text.charAt(i) == echoPending.charAt(0)) {
            echoPending.deleteCharAt(0);
            i++;
        }
        if (echoPending.length() > 0 && i < text.length()) echoPending.setLength(0);
        String rest = text.substring(i);
        if (!rest.isEmpty()) feedRx(rest);
    }

    void appendTx(String text) {
        appendTextNow("\u2039 " + text);
        recIn("\u2039 " + text + "\n");
    }

    /** 设备输出走这里：先进缓冲，50ms 落地一次。 */
    private void appendText(String text) {
        enqueueOut(text, false);
    }

    /** 本机回显（自己敲的字、发的命令）要立刻可见，不等批量。 */
    private void appendTextNow(String text) {
        enqueueOut(text, true);
    }

    private void enqueueOut(String text, boolean immediate) {
        if (text == null || text.isEmpty()) return;
        text = stripControls(text);
        if (text.isEmpty()) return;
        pendingOut.append(text);
        if (immediate) flushOut();
        else scheduleFlush();
    }

    private void scheduleFlush() {
        if (flushTimer == null) {
            flushTimer = new javax.swing.Timer(50, e -> flushOut());
            flushTimer.setRepeats(false);
        }
        if (!flushTimer.isRunning()) flushTimer.start();
    }

    /**
     * 把缓冲一次性插到文档末尾。滚动位置分两种：停在底部就跟住新内容，
     * 往上翻看历史就一动不动（JTextArea 插入时若光标恰在末尾会自作主张滚到底，
     * 所以这里先记下滚动条位置，插完再按用户意图还回去）。
     */
    private void flushOut() {
        if (flushTimer != null && flushTimer.isRunning()) flushTimer.stop();
        if (pendingOut.length() == 0 || term == null) return;
        String s = pendingOut.toString();
        pendingOut.setLength(0);

        javax.swing.text.Document doc = term.getDocument();
        int len = doc.getLength();
        int over = len + s.length() - MAX_TERM;
        if (over > 0) {
            try {
                doc.remove(0, Math.min(len, Math.max(8000, over)));
            } catch (Throwable ignored) {
            }
        }
        if (timestamps()) s = stamp(s);
        // 抹掉分页提示时常会在行尾留下一串空格，换行前先清干净
        if (s.startsWith("\n") && doc.getLength() > 0) {
            try {
                int end = doc.getLength();
                while (end > 0) {
                    char ch = doc.getText(end - 1, 1).charAt(0);
                    if (ch == ' ' || ch == '\t') end--;
                    else break;
                }
                if (end < doc.getLength()) doc.remove(end, doc.getLength() - end);
            } catch (Throwable ignored) {
            }
        }

        JScrollBar bar = termScroll == null ? null : termScroll.getVerticalScrollBar();
        int keepPos = bar == null ? 0 : bar.getValue();
        // 每次落地前现算：滚动条是不是已经贴底（用户往上翻就不贴底了，不要再拽回来）
        boolean atBottom = atTail();
        followTail = atBottom;
        int selStart = term.getSelectionStart();
        int selEnd = term.getSelectionEnd();
        boolean selecting = dragging;
        try {
            doc.insertString(doc.getLength(), s, null);
            logs.appendIn(s);                        // 自动记录 = 屏幕上真正出现了什么
            recIn(s);                                // 手动记录（从下条命令开始）同样收一份
        } catch (Throwable ignored) {
        }
        if (atBottom && !selecting) scrollToTail();
        else if (bar != null) restoreScroll(bar, keepPos);
        if (selEnd > selStart && term.getSelectionStart() == term.getSelectionEnd()) {
            try {                                    // 输出落地把选区冲掉了，按原范围重新选中
                term.setCaretPosition(selEnd);
                term.moveCaretPosition(selStart);
            } catch (Throwable ignored) {
            }
        }
        updateHint();
    }

    /** 把滚动条放回原处，且不让监听器误判成「用户往上翻」。 */
    private void restoreScroll(JScrollBar bar, int pos) {
        scrollingProgrammatically = true;
        try {
            bar.setValue(pos);
        } catch (Throwable ignored) {
        } finally {
            scrollingProgrammatically = false;
        }
    }

    /** 光标相对行尾的偏移，不能跨过换行符，也不能小于 0。 */
    private int caretOffsetLimit() {
        if (term == null) return 0;
        String text = term.getText();
        int nl = text.lastIndexOf('\n');
        return text.length() - (nl + 1);
    }

    /** 按设备光标的位置摆屏幕光标：行尾往左 caretBack 个字符。 */
    private void placeCaret(boolean scroll) {
        if (term == null) return;
        int limit = caretOffsetLimit();
        if (caretBack > limit) caretBack = limit;
        if (caretBack < 0) caretBack = 0;
        int pos = term.getDocument().getLength() - caretBack;
        scrollingProgrammatically = true;
        allowCaretScroll = true;
        try {
            term.setCaretPosition(Math.max(0, pos));
        } catch (Throwable ignored) {
        } finally {
            allowCaretScroll = false;
            scrollingProgrammatically = false;
        }
    }

    /** 设备回报光标左移/右移：只挪屏幕光标，不删字。 */
    private void moveCaretBy(int delta) {
        if (term == null) return;
        caretBack -= delta;                      // delta<0 是左移，往行尾退得更远
        placeCaret(false);
    }

    /** 滚动条是不是（差不多）贴底：留两行余量，滚轮一格不会刚好停在 max-60。 */
    private boolean atTail() {
        if (termScroll == null) return true;
        JScrollBar b = termScroll.getVerticalScrollBar();
        if (b.getMaximum() <= b.getVisibleAmount()) return true;
        int row = term == null ? 20 : term.getFontMetrics(term.getFont()).getHeight();
        int slack = Math.max(10, row * 2);
        return b.getValue() + b.getVisibleAmount() >= b.getMaximum() - slack;
    }

    /** 把光标和滚动条一起送到末尾；插入后布局尺寸要下一拍才准，所以再补一次。 */
    private void scrollToTail() {
        if (term == null) return;
        scrollingProgrammatically = true;
        allowCaretScroll = true;
        try {
            if (caretBack > 0) placeCaret(false);
            else term.setCaretPosition(term.getDocument().getLength());
            if (termScroll != null) {
                JScrollBar b = termScroll.getVerticalScrollBar();
                b.setValue(b.getMaximum());
            }
        } catch (Throwable ignored) {
        } finally {
            allowCaretScroll = false;
            scrollingProgrammatically = false;
        }
        // 布局尺寸和滚动条上限要等重排完才准，连校正两拍再钉到最底
        for (int pass = 0; pass < 2; pass++) {
            SwingUtilities.invokeLater(() -> {
                if (!followTail || termScroll == null || term == null) return;
                scrollingProgrammatically = true;
                try {
                    JScrollBar b = termScroll.getVerticalScrollBar();
                    Rectangle caret = term.modelToView(term.getDocument().getLength());
                    if (caret != null) term.scrollRectToVisible(caret);
                    b.setValue(b.getMaximum());
                } catch (Throwable ignored) {
                } finally {
                    scrollingProgrammatically = false;
                }
            });
        }
    }

    /** 每行开头补 [HH:mm:ss]，抓设备日志时用来对时序。 */
    private String stamp(String s) {
        StringBuilder b = new StringBuilder(s.length() + 32);
        String prefix = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (lineStart && c != '\n' && c != '\r') {
                if (prefix == null) {
                    prefix = "[" + new java.text.SimpleDateFormat("HH:mm:ss")
                            .format(new java.util.Date()) + "] ";
                }
                b.append(prefix);
                lineStart = false;
            }
            b.append(c);
            if (c == '\n') {
                lineStart = true;
                prefix = null;
            }
        }
        return b.toString();
    }

    /**
     * 设备分页时「---- More ----」是就地打印的提示：留着，让用户知道要按空格；
     * 按空格翻页时才把它从屏幕上抹掉（连同清屏空格），下一个提示同样先留着。
     */
    private boolean dropShownMore() {
        if (term == null) return false;
        flushOut();                                  // 提示可能还压在缓冲里，先落地
        return dropMoreNow();
    }

    /** 按过空格但提示当时还没到屏幕：接下来 3 秒里盯着，提示一露头就抹掉。 */
    private void armMoreWait() {
        moreWait = System.currentTimeMillis();
        if (moreTimer == null) {
            moreTimer = new javax.swing.Timer(150, e -> {
                if (moreWait <= 0) { moreTimer.stop(); return; }
                if (System.currentTimeMillis() - moreWait > 1500
                        || !connected()) {
                    moreWait = 0;
                    moreTimer.stop();
                    return;
                }
                flushOut();
                if (dropMoreNow()) {
                    moreWait = 0;
                    moreTimer.stop();
                }
            });
            moreTimer.setRepeats(true);
        }
        if (!moreTimer.isRunning()) moreTimer.start();
    }

    private boolean dropMoreNow() {
        if (term == null) return false;
        javax.swing.text.Document doc = term.getDocument();
        int len = doc.getLength();
        if (len <= 0) return false;
        int from = Math.max(0, len - 800);
        String tail;
        try {
            tail = doc.getText(from, len - from);
        } catch (Throwable t) {
            return false;
        }
        int[] hit = lastMore(tail);
        if (hit == null) return false;
        // 只有「提示正好在屏幕末尾」才算设备在等翻页；后面还有内容的是历史里留下的旧提示，
        // 那种绝不能在按空格时去删，否则会啃掉旧内容、还把当前这一行断成两行
        if (!tail.substring(hit[1]).trim().isEmpty()) return false;
        int start = from + hit[0];
        int end = from + hit[1];
        int cut = start;
        try {
            // 提示单独占一整行（行首可能带时间戳）时，连这一行一起收掉，别留一条空行
            int lb = start;
            while (lb > 0 && doc.getText(lb - 1, 1).charAt(0) != '\n') lb--;
            String pre = doc.getText(lb, start - lb);
            if (pre.trim().matches("(\\[[0-9]{2}:[0-9]{2}:[0-9]{2}\\])?")) {
                cut = lb > 0 ? lb - 1 : lb;
            }
        } catch (Throwable ignored) {
        }
        try {
            doc.remove(cut, end - cut);
            logs.trimTail(end - cut);                 // 屏幕上抹掉的提示，日志里也抹掉
        } catch (Throwable t) {
            return false;
        }
        moreSkipSpaces = true;                       // 后面那串清屏空格别留在行首
        appendTextNow("\n");                          // 翻页后的内容从新一行接
        return true;
    }

    /** 尾部最后一个分页提示的位置（含两侧空格），没有就返回 null。 */
    private int[] lastMore(String s) {
        int[] best = null;
        int i = 0;
        while (true) {
            int[] hit = findMore(s, i);
            if (hit == null) break;
            best = hit;
            i = hit[1];
        }
        if (best == null) return null;
        int st = best[0];
        while (st > 0 && (s.charAt(st - 1) == ' ' || s.charAt(st - 1) == '\t')) st--;
        int en = best[1];
        while (en < s.length() && (s.charAt(en) == ' ' || s.charAt(en) == '\t')) en++;
        return new int[]{st, en};
    }

    /** 找下一个分页提示，返回 {起点, 终点}；找不到返回 null。 */
    private int[] findMore(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) != '-') continue;
            int j = i;
            while (j < s.length() && s.charAt(j) == '-') j++;
            if (j - i < 2) continue;
            int k = j;
            while (k < s.length() && s.charAt(k) == ' ') k++;
            if (k + 4 <= s.length() && s.regionMatches(true, k, "More", 0, 4)) {
                int p = k + 4;
                while (p < s.length() && s.charAt(p) == ' ') p++;
                int q = p;
                while (q < s.length() && s.charAt(q) == '-') q++;
                if (q - p >= 2) return new int[]{i, q};
                if (q == s.length()) return null;    // 尾部破折号还没到齐，等下一包
                return new int[]{i, p};              // 后面不是破折号（如 (q)uit）
            }
        }
        return null;
    }

    /**
     * 设备回显逐字节过一遍：整条 ANSI 序列直接吃掉（ESC 与其后的字节常被拆成两个数据包，
     * 以前只丢 ESC 会把剩下的 “[1D” 当文字贴到屏幕上），退格类序列改成真的回删一个字。
     */
    private void feedRx(String s) {
        // 有些转接器会把 ESC 吃掉，只剩 “[1D” 这类残尾，仍按退格回显处理
        if (bsEcho > 0 && ansiState == 0) {
            for (String pat : new String[]{"[1D]", "[1D", "[D]", "[D"}) {
                if (s.startsWith(pat)) {
                    bsEcho--;
                    s = s.substring(pat.length());
                    break;
                }
            }
            if (s.isEmpty()) return;
        }
        if (arrowPending > 0 && ansiState == 0) {      // 方向键回声里 ESC 被吃掉，只剩 [D / [C
            for (String pat : new String[]{"[1D]", "[1D", "[D]", "[D", "[C]", "[C"}) {
                if (s.startsWith(pat)) {
                    arrowPending--;
                    s = s.substring(pat.length());
                    break;
                }
            }
            if (s.isEmpty()) return;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (ansiState == 1) {                       // ESC 后面那个字节
                if (c == '[') { ansiState = 2; csi.setLength(0); }
                else if (c == ']') ansiState = 3;
                else ansiState = 0;                     // 两字节转义，整条丢掉
                continue;
            }
            if (ansiState == 2) {                       // CSI：收到 0x40~0x7E 结束
                if (c >= 0x40 && c <= 0x7E) {
                    ansiState = 0;
                    if (c == 'D' || c == 'C') {          // 光标左/右移：可能是退格回应，也可能是方向键回声
                        int n = 1;
                        try {
                            n = csi.length() == 0 ? 1 : Integer.parseInt(csi.toString());
                        } catch (Throwable ignored) {
                        }
                        if (bsEcho > 0) {
                            bsEcho--;                    // 自己已经删过，抵消掉
                        } else if (arrowPending > 0) {
                            arrowPending--;              // 按过方向键还没配上回声，这就是它，纯挪光标不删字
                            moveCaretBy(c == 'D' ? -n : n);
                        } else if (c == 'D' && !own()) {
                            backChars(n);                // 本机回显关掉时才靠设备这条删屏
                        }
                    }
                    csi.setLength(0);
                } else {
                    csi.append(c);
                }
                continue;
            }
            if (ansiState == 3) {                       // OSC 串，到 BEL 结束
                if (c == 0x07) ansiState = 0;
                continue;
            }
            if (c == 0x1B) { ansiState = 1; continue; }
            if (c == '\b' || c == 0x7F) {              // 设备用退格回显
                if (bsEcho > 0) bsEcho--;
                else if (!own()) backChars(1);           // 本机回显时自己已经删过，别删第二遍
                continue;
            }
            if (c == '\r') continue;                   // CR 后面跟 LF，别多出一行
            if (c == '\n' || c == '\t') { out.append(c); continue; }
            if (c < 32) continue;
            out.append(c);
        }
        if (out.length() > 0) {
            arrowPending = 0;                        // 有新文字说明光标对话结束了，台账作废
            String text = out.toString();
            if (moreSkipSpaces) {                    // 翻页后设备补的清屏空格，跳过
                int k = 0;
                while (k < text.length() && (text.charAt(k) == ' ' || text.charAt(k) == '\r')) k++;
                if (k >= text.length()) text = "";
                else {
                    text = text.substring(k);
                    moreSkipSpaces = false;
                }
            }
            if (!text.isEmpty()) appendText(text);
        }
    }

    /** 屏幕回删 n 个字符，不跨行。 */
    private void backChars(int n) {
        if (term == null) return;
        boolean changed = false;
        int gone = 0;
        for (int k = 0; k < n; k++) {
            int len = term.getDocument().getLength();
            if (len <= 0) break;
            try {
                if (term.getText().charAt(len - 1) == '\n') break;
                term.getDocument().remove(len - 1, 1);
                changed = true;
                gone++;
            } catch (Exception ignored) {
                break;
            }
        }
        if (gone > 0) logs.trimTail(gone);
        if (changed) term.setCaretPosition(term.getDocument().getLength());
    }

    /** 终端右键菜单：复制 / 粘贴 / 全选 / 清屏。 */

    private void showTermMenu(MouseEvent e) {
        StyledMenu m = new StyledMenu();
        m.add(new StyledMenu.Item("复制", Icons.Kind.COPY, "⌘C", this::copySelection));
        m.add(new StyledMenu.Item("粘贴", Icons.Kind.PASTE, "⌘V", this::pasteClipboard));
        m.separatorAfter();
        m.add(new StyledMenu.Item("全选", Icons.Kind.SELECT, "⌘A", () -> term.selectAll()));
        m.add(new StyledMenu.Item("查找…", Icons.Kind.SEARCH, "⌘F", this::findInTerminal));
        m.add(new StyledMenu.Item("保存屏幕为文本…", Icons.Kind.DOC, "⌘S", this::saveScreen));
        m.separatorAfter();
        m.add(new StyledMenu.Item("发送十六进制…", Icons.Kind.SEND, "", this::openHexSend));
        m.add(new StyledMenu.Item("清屏", Icons.Kind.CLEAR, "⌘K", true, this::clearTerminal));
        m.build().show(term, e.getX(), e.getY());
    }

    // ================= 终端小工具：查找 / 清屏 / 存屏 / 字号 / 十六进制 =================

    private String lastFind = "";

    /** ⌘F：弹出输入框，从当前光标往后找，到底再绕回开头。 */
    void findInTerminal() {
        if (term == null) return;
        String q = InputDialog.show(this, "查找", "⌘G 继续找下一个", "内容",
                "输入要查找的文字", lastFind, "查找");
        if (q == null || q.isEmpty()) {
            term.requestFocusInWindow();
            return;
        }
        lastFind = q;
        findNext();
    }

    /** ⌘G：继续找。 */
    void findNext() {
        if (term == null) return;
        if (lastFind.isEmpty()) {
            findInTerminal();
            return;
        }
        String text = term.getText();
        int from = Math.min(term.getSelectionEnd(), text.length());
        int i = text.indexOf(lastFind, from);
        if (i < 0) i = text.indexOf(lastFind);          // 到末尾了，从头再来
        if (i < 0) {
            Toast.show(this, "没找到「" + lastFind + "」");
            return;
        }
        term.requestFocusInWindow();
        term.setCaretPosition(i);
        term.moveCaretPosition(i + lastFind.length());
    }

    /** ⌘K：清屏（不动连接、不清日志）。 */
    void clearTerminal() {
        pendingOut.setLength(0);
        lineStart = true;
        followTail = true;
        echoPending.setLength(0);
        if (term != null) term.setText("");
        updateHint();
    }

    /** ⌘+ / ⌘- / ⌘0：调终端字号。 */
    void fontStep(int dir) {
        int n = dir == 0 ? 13 : Math.max(10, Math.min(22, fontSize() + dir));
        Prefs.setInt("font", n);
        if (term != null) term.setFont(Ui.mono(n));
        Toast.show(this, "字号 " + n);
    }

    /** ⌘S：把当前屏幕存成 txt。 */
    void saveScreen() {
        if (term == null || term.getText().isEmpty()) {
            Toast.show(this, "屏幕还是空的");
            return;
        }
        String def = "terminal-"
                + new java.text.SimpleDateFormat("MMdd-HHmm").format(new java.util.Date()) + ".txt";
        java.io.File out = FilePickerDialog.save(this, def);
        if (out == null) return;
        try {
            writeScreen(out);
            Toast.show(this, "已保存：" + out.getName());
        } catch (Throwable t) {
            Toast.show(this, "保存失败：" + t.getMessage());
        }
    }

    /** 把屏幕内容写成 UTF-8 文本（⌘S 与面板共用）。 */
    void writeScreen(java.io.File f) throws Exception {
        java.io.PrintWriter w = new java.io.PrintWriter(
                new java.io.OutputStreamWriter(new java.io.FileOutputStream(f),
                        java.nio.charset.StandardCharsets.UTF_8));
        w.print(term == null ? "" : term.getText());
        w.close();
    }

    /** 右键「发送十六进制」：把 48 65 6C 这样的字节串原样发下去。 */
    void openHexSend() {
        if (!connected()) {
            warnNoConn();
            return;
        }
        new HexSendSheet().setVisible(true);
    }

    private class HexSendSheet extends Sheet {
        private final Field field;

        HexSendSheet() {
            super(Main.this, "发送十六进制", "空格、逗号、0x 前缀都能认，例：48 65 6C 6C 6F", 520, 300);
            field = new Field("48 65 6C", Ui.mono(14), 38);

            JPanel v = new JPanel(new BorderLayout(0, 10));
            v.setOpaque(false);
            v.add(field, BorderLayout.NORTH);
            JLabel tip = new JLabel("按字节原样发出，不追加结尾符、不加校验");
            tip.setFont(Ui.sans(11));
            tip.setForeground(Ui.FAINT);
            tip.setBorder(new EmptyBorder(6, 2, 0, 0));
            v.add(tip, BorderLayout.CENTER);
            setBody(v);

            JPanel f = footer();
            Btn cancel = new Btn("取消", Btn.Variant.GHOST).height(34).padX(18);
            cancel.addActionListener(e -> dispose());
            Btn send = new Btn("发送", Icons.Kind.SEND, Btn.Variant.PRIMARY).height(34).padX(20).bold();
            send.addActionListener(e -> sendNow());
            f.add(cancel);
            f.add(send);
        }

        private void sendNow() {
            byte[] bytes = Hex.parse(field.getText());
            if (bytes == null || bytes.length == 0) {
                Toast.show(this, "格式不对，例：48 65 6C");
                return;
            }
            sendRaw(bytes);
            appendTextNow("\u203a " + Hex.toHex(bytes) + "\n");
            dispose();
        }
    }

    /** 复制选中的终端文字。 */
    private void copySelection() {
        String sel = term == null ? null : term.getSelectedText();
        if (sel == null || sel.isEmpty()) {
            Toast.show(this, "先选中要复制的文字");
            return;
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(sel), null);
            Toast.show(this, "已复制 " + sel.length() + " 个字符");
        } catch (Throwable t) {
            Toast.show(this, "复制失败");
        }
    }

    /** 把剪贴板内容当键盘输入发下去，多行按当前结尾符换行。 */
    private void pasteClipboard() {
        String text = null;
        try {
            Transferable tr = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (tr != null && tr.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                text = (String) tr.getTransferData(DataFlavor.stringFlavor);
            }
        } catch (Throwable ignored) {
        }
        if (text == null || text.isEmpty()) return;
        if (!connected()) {
            warnNoConn();
            return;
        }
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        byte[] nl = endingBytes();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') out.write(nl, 0, nl.length);
            else {
                byte[] one = String.valueOf(c).getBytes(charset());
                out.write(one, 0, one.length);
            }
        }
        sendRaw(out.toByteArray());
        echoPending.setLength(0);
        if (own()) appendText(text);
        Toast.show(this, "已粘贴 " + out.size() + " 字节");
    }

    /** 设备回显里的回车退格等控制符不往屏幕上贴，只留换行和制表。 */
    private static String stripControls(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean keep = c >= 32 || c == '\n' || c == '\t';
            if (!keep && b == null) {
                b = new StringBuilder(s.length());
                b.append(s, 0, i);
            } else if (b != null && keep) {
                b.append(c);
            }
        }
        return b == null ? s : b.toString();
    }

    public String terminalText() {
        return term.getText();
    }

    public String deviceName() {
        String p = portDrop == null ? null : portDrop.getSelected();
        String b = String.valueOf(baudDrop.getSelected());
        return (p == null ? "未选择" : p) + " @" + b;
    }

    private void warnNoConn() {
        if (!promptNoConn()) return;
        ConfirmDialog.alert(this, "提示", "当前未连接设备");
    }

    // ================= 设置读取 =================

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
    public boolean own() { return Prefs.getBoolean("own", false); }

    /** 按空格翻页时要不要把屏幕上的 ---- More ---- 抹掉（设置里可关）。 */
    public boolean cleanMore() { return Prefs.getBoolean("moreClean", true); }
    public boolean qcEnter() { return Prefs.getBoolean("qcEnter", true); }
    public boolean autoLog() { return Prefs.getBoolean("autolog", true); }
    public boolean promptNoConn() { return Prefs.getBoolean("promptNoConn", true); }

    /** 设置里关掉「显示底部工具栏」后，那排软按键就不建出来。 */
    public boolean keysHidden() { return Prefs.getBoolean("hideKeys", false); }
    /** 设置里关掉「显示连接工具栏」后，顶部端口 / 速率 / 连接 / BLE 那排隐藏。 */
    public boolean showConnBar() { return Prefs.getBoolean("showConnBar", true); }
    public int fontSize() { return Prefs.getInt("font", 13); }

    /** 每行前面加 [HH:mm:ss] */
    public boolean timestamps() { return Prefs.getBoolean("ts", false); }

    // ================= 手动记录（从下条命令开始） =================

    public boolean recordingActive() { return recActive; }
    public boolean recordingArmed() { return recArmed; }

    /** 挂上：等下一条命令发出后开始记；wantTs 记录内容是否带行首时间戳。 */
    public void armRecording(String name, boolean wantTs) {
        if (!connected()) {
            Toast.show(this, "先连接设备再开始记录");
            return;
        }
        recActive = false;
        recArmed = true;
        recPendingName = name == null ? "" : name.trim();
        recWantTs = wantTs;
        recBuf.setLength(0);
        Toast.show(this, "下条命令发出后开始记录");
    }

    /** 结束记录并落盘成一份手动日志；quiet 用于断开连接时不弹提示。 */
    public void stopRecording(boolean quiet) {
        if (recArmed) {
            recArmed = false;
            recPendingName = "";
            if (!quiet) Toast.show(this, "已取消待开始的记录");
            return;
        }
        if (!recActive) return;
        recActive = false;
        String text = recBuf.toString();
        recBuf.setLength(0);
        String title = logs.saveManual(recPendingName, deviceName(), text);
        recPendingName = "";
        if (!quiet && title != null) Toast.show(this, "已保存：" + title);
    }

    /** 下一条命令真正下发时开记。 */
    private void beginRec(String cmd) {
        recArmed = false;
        recActive = true;
        recBuf.setLength(0);
        String now = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                .format(new java.util.Date());
        recBuf.append("# USBT Console 手动记录\n");
        recBuf.append("# 开始 ").append(now).append('\n');
        String dev = deviceName();
        if (dev != null && !dev.isEmpty()) recBuf.append("# 设备 ").append(dev).append('\n');
        recBuf.append("# 起点 下一条命令\n\n");
        if (cmd != null && !cmd.isEmpty()) recBuf.append("\u2039 ").append(cmd).append('\n');
    }

    /** 收进手动记录缓冲；wantTs 时每行补当前时间戳。 */
    private void recIn(String s) {
        if (!recActive || s == null || s.isEmpty()) return;
        String clean = stripControls(s);
        if (clean.isEmpty()) return;
        if (recWantTs) clean = stampLive(clean);
        recBuf.append(clean);
    }

    /** 实时记录用的逐行时间戳：不依赖屏幕的行首状态，每行一个当前时间。 */
    private static String stampLive(String s) {
        StringBuilder b = new StringBuilder(s.length() + 32);
        boolean atLineStart = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (atLineStart && c != '\n' && c != '\r') {
                b.append("[").append(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                        .format(new java.util.Date())).append("] ");
                atLineStart = false;
            }
            b.append(c);
            if (c == '\n') atLineStart = true;
        }
        return b.toString();
    }

    /** 去掉屏幕文本里行首已有的 [HH:mm:ss] 时间戳前缀（保存时选择不带时间戳用）。 */
    public static String stripLineTimestamps(String s) {
        if (s == null) return "";
        return s.replaceAll("(?m)^\\[\\d{2}:\\d{2}:\\d{2}] ", "");
    }

    /** 取当前输入行（回车前屏幕最后一行），用于记录首条命令标注。 */
    private String currentInputLine() {
        if (term == null) return "";
        String t = term.getText();
        int nl = t.lastIndexOf('\n');
        return (nl >= 0 ? t.substring(nl + 1) : t).trim();
    }

    /** 收的数据按十六进制显示 */
    public boolean hexView() { return Prefs.getInt("hexView", 0) == 1; }

    // ================= 面板入口 =================

    /** 切换深浅主题：换调色板 → 重建界面 → 复原终端内容与连接状态。 */
    private void toggleTheme() {
        boolean toLight = !Ui.isLight();
        Prefs.setInt("theme", toLight ? 1 : 0);
        Ui.setLight(toLight);
        Ui.resetTheme();
        Ui.installTheme();
        rebuildUi();
    }

    /** 重建整个界面（换主题、切底部工具栏都走这里），终端内容与连接状态原样搬回来。 */
    private void rebuildUi() {
        flushOut();
        boolean wasTail = followTail;
        String keep = term == null ? "" : term.getText();
        int caret = term == null ? 0 : term.getCaretPosition();
        long rx = rxBytes, tx = txBytes;
        boolean conn = connected();
        String dev = deviceLabel == null ? null : deviceLabel.getText();

        setContentPane(buildRoot());
        term.setText(keep);
        try {
            term.setCaretPosition(wasTail ? term.getText().length() : Math.min(caret, term.getText().length()));
        } catch (Throwable ignored) {
        }
        followTail = wasTail;
        if (wasTail) {                       // 原来停在底部，重建后也要停回底部
            scrollToTail();
            SwingUtilities.invokeLater(this::scrollToTail);
        }
        rxBytes = rx;
        txBytes = tx;
        refreshMeta();
        if (conn) {
            setStatus("已连接", Ui.OK, true);
            if (dev != null) deviceLabel.setText(dev);
            deviceLabel.setForeground(Ui.TEXT);
            connectBtn.setText("断开");
            connectBtn.setVariant(Btn.Variant.SOFT);
        } else {
            setStatus("未连接", Ui.FAINT, false);
        }
        updateHint();
        revalidate();
        repaint();
        if (term != null) term.requestFocusInWindow();
    }

    /** 顶部菜单栏（macOS 上显示在系统菜单栏）：设置、各面板、视图与退出。 */
    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();

        JMenu app = new JMenu("USBT Console");
        app.add(menuItem("设置…", "meta COMMA", this::openSettings));
        app.addSeparator();
        app.add(menuItem("退出 USBT Console", "meta Q", () -> System.exit(0)));
        bar.add(app);

        JMenu win = new JMenu("窗口");
        win.add(menuItem("网络连接（SSH / Telnet）", "meta N", this::openNet));
        win.add(menuItem("文件服务器（FTP / TFTP）", "meta R", this::openServers));
        win.addSeparator();
        win.add(menuItem("快捷命令", "meta 1", this::openQuick));
        win.add(menuItem("账号", "meta 2", this::openAccounts));
        win.add(menuItem("日志", "meta 3", this::openLogs));
        win.addSeparator();
        win.add(menuItem("BLE 设备", "meta B", this::openBle));
        bar.add(win);

        JMenu view = new JMenu("视图");
        view.add(menuItem(Ui.isLight() ? "切换到深色" : "切换到浅色", "meta T", this::toggleTheme));
        view.addSeparator();
        view.add(menuItem("放大字号", "meta PLUS", () -> fontStep(1)));
        view.add(menuItem("缩小字号", "meta MINUS", () -> fontStep(-1)));
        view.add(menuItem("恢复默认字号", "meta 0", () -> fontStep(0)));
        bar.add(view);
        return bar;
    }

    private static JMenuItem menuItem(String text, String accel, Runnable action) {
        JMenuItem mi = new JMenuItem(text);
        if (accel != null && !accel.isEmpty()) mi.setAccelerator(KeyStroke.getKeyStroke(accel));
        mi.addActionListener(e -> action.run());
        return mi;
    }

    private void openBle() {
        try {
            new BleDialog(this).setVisible(true);
        } catch (Throwable t) {
            // 蓝牙初始化牵扯系统权限，出问题别让窗口直接没：把原因弹出来，同时记一份日志
            logCrash("打开 BLE 设备面板", t);
            String msg = String.valueOf(t);
            ConfirmDialog.alert(this, "BLE 设备",
                    "蓝牙不可用：\n" + msg
                            + "\n\n如果是首次使用，请到「系统设置 → 隐私与安全性 → 蓝牙」里给 USBT Console 授权后重开。");
        }
    }

    /** 意外异常写进 ~/Library/Application Support/USBT Console/crash.log，方便回查 */
    public static void logCrash(String where, Throwable t) {
        try {
            java.io.File dir = Prefs.dataDir();
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "crash.log");
            java.io.PrintWriter w = new java.io.PrintWriter(
                    new java.io.FileWriter(f, true));
            w.println("=== " + new java.util.Date() + "  " + where);
            t.printStackTrace(w);
            w.close();
        } catch (Throwable ignored) {
        }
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

    // ================= 演示数据（仅 -Dusbt.demo 时用于截图） =================

    private void demoFill() {
        setStatus("已连接", Ui.OK, true);
        deviceLabel.setText("/dev/cu.usbserial-1420 · 9600");
        deviceLabel.setForeground(Ui.TEXT);
        connectBtn.setText("断开");
        connectBtn.setVariant(Btn.Variant.SOFT);
        String s =
                "<HUAWEI>S5735-L48T4X-A1\r\n" +
                "<HUAWEI>display version\r\n" +
                "Huawei Versatile Routing Platform Software\r\n" +
                "VRP (R) software, Version 5.170 (S5735 V200R019C10SPC500)\r\n" +
                "Copyright (C) 2012-2021 Huawei Technologies Co., Ltd.\r\n" +
                "HUAWEI S5735-L48T4X-A1 uptime is 128 days, 6 hours, 3 minutes\r\n" +
                "Patch Package: V200R019SPH032\r\n" +
                "\r\n" +
                "<HUAWEI>display interface brief\r\n" +
                "PHY: Physical\r\n" +
                "*down: Administratively down\r\n" +
                "^down: standby\r\n" +
                "Interface              PHY   Protocol  InUti OutUti   inErrors  outErrors\r\n" +
                "GigabitEthernet0/0/1    up    up           1%     1%          0          0\r\n" +
                "GigabitEthernet0/0/2    up    up           3%     2%          0          0\r\n" +
                "GigabitEthernet0/0/3    down  down         0%     0%          0          0\r\n" +
                "XGigabitEthernet0/0/1   up    up          12%     8%          0          0\r\n" +
                "\r\n" +
                "<HUAWEI>";
        appendText(s);
        rxBytes = 6142;
        txBytes = 73;
        refreshMeta();
        updateHint();
    }


    public static void main(String[] args) {
        // 把 JMenuBar 挂到 macOS 顶部系统菜单栏（紧挨 Apple 图标），而不是窗口里那条工具条
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", "USBT Console");
        boolean light = Prefs.getInt("theme", 0) == 1;
        System.setProperty("apple.awt.application.appearance",
                light ? "NSAppearanceNameAqua" : "NSAppearanceNameDarkAqua");
        Ui.setLight(light);
        Ui.installTheme();
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }
}
