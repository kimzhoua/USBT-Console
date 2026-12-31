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
import java.nio.charset.Charset;
import java.util.Arrays;
import org.simplejavable.Peripheral;

/** USBT Console 桌面端主窗口：USB 串口 + BLE 终端。 */
public class Main extends JFrame {

    private static final String[] BAUDS = {"9600", "19200", "38400", "57600", "115200", "230400", "460800", "921600"};
    private static final int MAX_TERM = 60_000;

    final QuickCommands qc = new QuickCommands();
    final Accounts accounts = new Accounts();
    final Logs logs = new Logs();
    final ServerManager servers = new ServerManager();
    final SessionStore sessions = new SessionStore();

    /** 直连失败过的 BLE 地址（本次运行内），下次点它改走扫描面板。 */
    private final java.util.Set<String> bleDirectFailed = new java.util.HashSet<String>();

    /** 拆标签期间的暂停标志：避免 tabs.remove 触发的切换回调按已摘视图重算头部状态。 */
    private boolean tearingDown;

    /** 终端区就是个卡片盒：没有会话时显示空占位页，有会话才切到标签条。 */
    private JPanel termHost;
    private CardLayout termCards;
    private boolean emptyMode = true;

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
    private TerminalView termView;
    /** 中心区标签页：一个在线会话一个标签。 */
    private JTabbedPane tabs;
    /** 无在线会话时的占位终端页。 */
    private TerminalView homeView;
    private boolean globalKeys;
    private SessionSidebar sidebar;
    private Chip encChip, eolChip, crcChip, byteChip;
    private JPanel hintPanel;

    private JScrollPane termScroll;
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
                for (LiveSession x : live) {
                    Link l = x.link;
                    if (l instanceof BleLink) ((BleLink) l).closeBlocking(900);
                    else if (l != null) l.close();
                }
                if (link != null && !(link instanceof BleLink)) link.close();
                servers.shutdown();
                logs.stopAllAuto();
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
                Ui.paintBackdrop(g, getWidth(), getHeight());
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
        // 玻璃主题下侧栏也包一层玻璃卡片，否则透明侧栏会直接露出底色，像一块蓝板
        JComponent sideCol = sidebar;
        if (Ui.isGlass()) {
            Card shell = new Card(new BorderLayout()).radius(13);
            shell.add(sidebar, BorderLayout.CENTER);
            sideCol = shell;
        }
        sideCol.setPreferredSize(new Dimension(sideW, 100));
        sideCol.setMinimumSize(new Dimension(170, 100));
        JComponent terminal = buildTerminalCard();
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sideCol, terminal);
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
        // 自绘分割条：只留可拖拽的热区，不画系统那条竖线
        split.setUI(new javax.swing.plaf.basic.BasicSplitPaneUI() {
            @Override public javax.swing.plaf.basic.BasicSplitPaneDivider createDefaultDivider() {
                return new javax.swing.plaf.basic.BasicSplitPaneDivider(this) {
                    @Override public void paint(java.awt.Graphics g) {
                        // 什么都不画：侧栏和终端各自有卡片边界，中间不需要分隔线
                    }
                };
            }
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
        right.add(toolButton(nextThemeName(), Icons.Kind.SUN, this::toggleTheme));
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

        tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setOpaque(false);
        tabs.setBorder(null);
        tabs.setUI(new PillTabUI());
        tabs.setFocusable(false);
        if (homeView == null) {
            homeView = new TerminalView(fontSize());
            installTermInput(homeView);
        }
        bindView(homeView);
        tabs.addChangeListener(e -> onTabSelected());

        // 空状态不再占一个「主终端」标签：没会话时直接显示占位页，有会话才把标签条露出来
        termCards = new CardLayout();
        termHost = new JPanel(termCards);
        termHost.setOpaque(false);
        termHost.add(homeView, "empty");
        termHost.add(tabs, "tabs");
        emptyMode = true;
        termCards.show(termHost, "empty");
        card.add(termHost, BorderLayout.CENTER);

        return card;
    }

    /** 切到标签条：有任何在线会话时用。 */
    private void showTabsView() {
        emptyMode = false;
        if (termCards != null) termCards.show(termHost, "tabs");
    }

    /** 切到空占位页：全部断开后回到这里，不再挂一个多余的「主终端」标签。 */
    private void showEmptyView() {
        emptyMode = true;
        active = null;
        link = null;
        bindView(homeView);
        if (termCards != null) termCards.show(termHost, "empty");
    }

    /** 把活动别名（termView / term / termScroll / hintPanel）绑到指定会话视图。 */
    private void bindView(TerminalView v) {
        termView = v;
        term = v == null ? null : v.term;
        termScroll = v == null ? null : v.scroll;
        hintPanel = v == null ? null : v.hint;
    }

    /** 切换标签：按视图找回所属在线会话，重绑活动链路 / 终端别名。 */
    private void onTabSelected() {
        if (tabs == null || tearingDown) return;
        if (emptyMode) {
            // 正显示空占位页：没有活动会话可言，别把标签里残留的视图当成当前会话
            active = null;
            link = null;
            bindView(homeView);
            if (sidebar != null) sidebar.selectById(null);
            syncHeader();
            refreshMeta();
            updateHint();
            return;
        }
        Component c = tabs.getSelectedComponent();
        TerminalView v = (c instanceof TerminalView) ? (TerminalView) c : null;
        LiveSession ls = null;
        if (v != null) {
            for (LiveSession x : live) if (x.view == v) { ls = x; break; }
        }
        active = ls;
        link = ls == null ? null : ls.link;
        bindView(v);
        if (sidebar != null) {
            sidebar.selectById(ls != null && ls.profile != null ? ls.profile.id : null);
        }
        syncHeader();
        refreshMeta();
        updateHint();
    }

    /** 软键盘分组之间的一条竖发丝线。 */
    private JComponent capDivider() {
        JComponent d = new JComponent() {
            @Override
            protected void paintComponent(java.awt.Graphics g0) {
                java.awt.Graphics2D g = Ui.quality(g0);
                g.setColor(Ui.LINE);
                int x = getWidth() / 2;
                g.fillRect(x, 2, 1, Math.max(1, getHeight() - 4));
                g.dispose();
            }
        };
        d.setOpaque(false);
        d.setPreferredSize(new Dimension(1, 16));
        return d;
    }

    private JComponent buildComposer() {
        Card card = new Card(new BorderLayout(0, 6)).radius(13);

        JPanel keys = new JPanel(new BorderLayout());
        keys.setOpaque(false);
        keys.setBorder(new EmptyBorder(9, 10, 9, 12));

        // 软键盘分三组：Tab/Esc/Ctrl ｜ 十字方向键 ｜ 回车/退格，组间一道发丝线
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.CENTER;
        gc.insets = new Insets(0, 0, 0, 8);

        JPanel caps = new JPanel(new GridBagLayout());
        caps.setOpaque(false);

        JPanel mods = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        mods.setOpaque(false);
        for (String k : new String[]{"Tab", "Esc", "Ctrl"}) {
            KeyCap b = new KeyCap(k);
            // 软按键不抢焦点，点完焦点仍留在终端上，键盘可以继续敲
            b.setFocusable(false);
            b.addActionListener(e -> {
                onKey(k);
                if (term != null) term.requestFocusInWindow();
            });
            if ("Ctrl".equals(k)) ctrlBtn = b;
            mods.add(b);
        }
        caps.add(mods, gc);
        caps.add(capDivider(), gc);

        // 方向键拼成十字：↑ 在上排中间，← ↓ → 在下排
        JPanel pad = new JPanel(new GridBagLayout());
        pad.setOpaque(false);
        String[][] cross = {{null, "↑", null}, {"←", "↓", "→"}};
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 3; c++) {
                GridBagConstraints g2 = new GridBagConstraints();
                g2.gridx = c;
                g2.gridy = r;
                g2.insets = new Insets(1, 1, 1, 1);
                String k = cross[r][c];
                if (k == null) {
                    pad.add(Box.createRigidArea(new Dimension(24, 22)), g2);
                    continue;
                }
                KeyCap b = new KeyCap(k, true);
                b.setFocusable(false);
                b.addActionListener(e -> {
                    onKey(k);
                    if (term != null) term.requestFocusInWindow();
                });
                pad.add(b, g2);
            }
        }
        caps.add(pad, gc);
        caps.add(capDivider(), gc);

        JPanel edits = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        edits.setOpaque(false);
        for (String k : new String[]{"⏎", "⌫"}) {
            KeyCap b = new KeyCap(k);
            b.setFocusable(false);
            b.addActionListener(e -> {
                onKey(k);
                if (term != null) term.requestFocusInWindow();
            });
            edits.add(b);
        }
        caps.add(edits, gc);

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

    /** 插拔适配器不用手动点刷新：没连接时每 2 秒看一眼列表；同时兜底校正活动会话的残留状态。 */
    private void startPortWatch() {
        if (portTimer != null) return;
        portTimer = new javax.swing.Timer(2000, e -> {
            // 兜底：活动会话已不在在线表（链路已关、状态事件没接到）时，强制复位胶囊，避免一直显示已连接
            if (active != null && !live.contains(active)) {
                active = null;
                link = null;
                resetHeader(false);
            } else if (active != null && !active.isConnected() && !active.connecting) {
                syncHeader();
            }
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
        Session ss = new Session(Session.SERIAL);
        ss.port = portDrop.getSelected();
        ss.baud = String.valueOf(baudDrop.getSelected());
        openSerial(ss);
    }

    /** 按档案起一条串口链路并挂到新标签（不踢掉已有会话）。 */
    private void openSerial(Session ss) {
        String port = ss.port;
        if (port == null || port.isEmpty()) {
            warnNoConn();
            return;
        }
        int baud;
        try {
            baud = Integer.parseInt(String.valueOf(ss.baud));
        } catch (Throwable t) {
            baud = 9600;
        }
        setStatus("连接中…", Ui.WARN, true);
        try {
            LiveSession ls = new LiveSession(ss);
            SerialLink sl = new SerialLink(port, baud, 0, linkListener(ls));
            attachLink(ls, sl, port + " @" + baud, false);
            persistActive(ss);
            usbHistAdd(port);
        } catch (Throwable t) {
            setStatus("连接失败", Ui.DANGER, false);
            ConfirmDialog.alert(this, "串口打开失败", String.valueOf(t.getMessage()));
        }
    }

    public LiveSession newLiveSession(Session s) {
        LiveSession ls = new LiveSession(s);
        // 链路握手前先建好终端视图，避免登录横幅等早期字节无处可落
        ls.view = new TerminalView(fontSize());
        installTermInput(ls.view);
        ls.view.rxText.reset(charset());
        return ls;
    }

    public Link.Listener linkListener(LiveSession ls) {
        return new Link.Listener() {
            @Override
            public void onData(byte[] data) {
                Main.this.onRx(ls, data);
            }

            @Override
            public void onState(String state, String detail) {
                Main.this.onLinkState(ls, state, detail);
            }
        };
    }

    /** 后台起一条 SSH / Telnet 链路，连上后挂到对应标签。 */
    private void connectNet(Session s) {
        persistActive(s);
        LiveSession ls = newLiveSession(s);
        new Thread(() -> {
            try {
                final Link netLink;
                final String name;
                if (Session.SSH.equals(s.type)) {
                    int p = parseInt(s.netPort, 22);
                    SshLink l = new SshLink(s.host, p, s.user, s.pass, s.keyPath, s.keyPass, linkListener(ls));
                    l.connect(8000);
                    netLink = l;
                    name = l.describe();
                } else {
                    int p = parseInt(s.netPort, 23);
                    TelnetLink l = new TelnetLink(s.host, p, linkListener(ls));
                    l.connect();
                    netLink = l;
                    name = l.describe();
                }
                SwingUtilities.invokeLater(() -> attachPending(ls, netLink, name, s));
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

    /** 双击 / 右键「连接」：按档案类型起对应链路；已在线则切到它的标签。 */
    public void connectProfile(Session s) {
        if (s == null) return;
        LiveSession old = findLive(s);
        if (old != null) {
            tabs.setSelectedComponent(old.view);
            return;
        }
        if (Session.SERIAL.equals(s.type)) {
            if (portDrop != null) {
                portDrop.setSelected(s.port);
                Prefs.set("usbPort", s.port);
            }
            if (baudDrop != null) {
                baudDrop.setSelected(s.baud);
                Prefs.set("usbBaud", s.baud);
            }
            openSerial(s);
        } else if (Session.BLE.equals(s.type)) {
            openBle(s);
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
        m.add(new StyledMenu.Item("串口", Icons.Kind.SERIAL, "", this::newSerialProfile));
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

    /** 网络链路：复用已带监听器的会话对象，握手占位。 */
    public void attachPending(LiveSession ls, Link l, String name, Session profile) {
        attachLink(ls, l, name, true);
    }

    private void attachLink(Link l, String name, boolean pending) {
        LiveSession ls = new LiveSession(new Session(guessType(l)));
        attachLink(ls, l, name, pending);
    }

    private void attachLink(Link l, String name, Session profile, boolean pending) {
        LiveSession ls = new LiveSession(profile == null ? new Session(guessType(l)) : profile.copy());
        attachLink(ls, l, name, pending);
    }

    /** 把一条在线会话挂到标签页：建独立终端视图、加标签、切到它；已有会话保持在线。 */
    private void attachLink(LiveSession ls, Link l, String name, boolean pending) {
        ls.link = l;
        ls.displayName = name == null ? "" : name;
        ls.connecting = pending;
        if (ls.view == null) {
            ls.view = new TerminalView(fontSize());
            installTermInput(ls.view);
            ls.view.rxText.reset(charset());
        }
        ls.view.pendingOut.setLength(0);
        ls.view.lineStart = true;
        live.add(ls);
        showTabsView();          // 先切出标签条，挂标签时触发的切换回调才有正确上下文
        addSessionTab(ls);

        active = ls;
        link = l;
        bindView(ls.view);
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
        ls.view.autoKey = ls;
        if (autoLog()) logs.startAuto(ls, detail);
        updateHint();
        if (term != null) term.requestFocusInWindow();
    }

    /** 在线表里按身份找已有会话；找不到返回 null。 */
    private LiveSession findLive(Session s) {
        if (s == null) return null;
        for (LiveSession x : live) if (sameIdentity(x.profile, s)) return x;
        return null;
    }

    /** 侧栏单击：若该档案已在线则切到对应标签，不重复开链路。 */
    public void activateProfile(Session s) {
        LiveSession ls = findLive(s);
        if (ls != null && ls.view != null) tabs.setSelectedComponent(ls.view);
    }

    private static boolean sameIdentity(Session a, Session b) {
        if (a == null || b == null) return false;
        if (!a.type.equals(b.type)) return false;
        switch (a.type) {
            case Session.SERIAL: return eq(a.port, b.port);
            case Session.BLE:    return eq(a.port, b.port);
            case Session.SSH:
            case Session.TELNET: return eq(a.host, b.host) && eq(a.netPort, b.netPort);
            default: return false;
        }
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private void addSessionTab(LiveSession ls) {
        String title = ls.displayName == null || ls.displayName.isEmpty() ? ls.profile.title() : ls.displayName;
        tabs.addTab(title, ls.view);
        int idx = tabs.getTabCount() - 1;
        tabs.setTabComponentAt(idx, tabComponent(ls));
        tabs.setSelectedComponent(ls.view);
    }

    /** 标签标题 + 关闭按钮：点关闭即断开该会话并摘标签。 */
    private JComponent tabComponent(LiveSession ls) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        String title = ls.displayName == null || ls.displayName.isEmpty() ? ls.profile.title() : ls.displayName;
        JLabel label = new JLabel(title);
        label.setFont(Ui.sans(12));
        label.setForeground(Ui.TEXT);
        p.add(label, BorderLayout.WEST);
        Btn close = new Btn("", Icons.Kind.X, Btn.Variant.QUIET).height(22).padX(6);
        close.setToolTipText("断开并关闭标签");
        close.addActionListener(e -> detachSession(ls));
        p.add(close, BorderLayout.EAST);
        return p;
    }

    private void removeSessionTab(LiveSession ls) {
        if (ls.view != null) tabs.remove(ls.view);
    }

    /** 空状态不再占标签：所有位置都改成直接显示占位页。 */
    private void showHomeTab() {
        showEmptyView();
    }

    private static String guessType(Link l) {
        if (l instanceof BleLink) return Session.BLE;
        if (l instanceof SshLink) return Session.SSH;
        if (l instanceof TelnetLink) return Session.TELNET;
        return Session.SERIAL;
    }

    public void detachLink() {
        if (active != null) detachSession(active);
        else resetHeader();
    }

    /** 断开指定在线会话：关链路、摘标签、从在线表移除；若它是活动会话则切到下一个或占位页。 */
    private void detachSession(LiveSession ls) {
        if (ls == null) return;
        boolean wasActive = ls == active;
        live.remove(ls);
        if (ls.link != null) {
            ls.link.close();
            ls.link = null;
        }
        if (ls.view != null) {
            if (ls.view.flushTimer != null) ls.view.flushTimer.stop();
            if (ls.view.moreTimer != null) ls.view.moreTimer.stop();
        }
        // 摘标签会触发切换回调，此时视图已摘掉、状态不该按它算：先按下暂停键，收尾统一重绑
        boolean guard = tearingDown;
        tearingDown = true;
        try {
            removeSessionTab(ls);
        } finally {
            tearingDown = guard;
        }
        if (wasActive) {
            active = null;
            link = null;
            LiveSession next = live.isEmpty() ? null : live.get(live.size() - 1);
            if (next != null && next.view != null) tabs.setSelectedComponent(next.view);
            else showHomeTab();
        }
        onTabSelected();
        logs.stopAuto(ls);
        stopRecording(true);
        if (live.isEmpty()) {
            active = null;
            link = null;
            resetHeader(false);
        } else {
            syncHeader();
        }
        updateHint();
    }

    private void resetHeader() {
        resetHeader(false);
    }

    /** 顶部状态胶囊 / 设备名 / 断开按钮一律按当前活动会话实时重算，避免链路已关而胶囊残留「已连接」。 */
    private void syncHeader() {
        if (active != null) {
            boolean ok = active.isConnected();
            String name = active.displayName == null || active.displayName.isEmpty()
                    ? (ok ? "已连接" : "连接中…") : active.displayName;
            setStatus(ok ? "已连接" : "连接中…", ok ? Ui.OK : Ui.WARN, ok);
            deviceLabel.setText(name);
            deviceLabel.setForeground(Ui.TEXT);
            connectBtn.setText("断开");
            connectBtn.setVariant(Btn.Variant.SOFT);
        } else {
            resetHeader(false);
        }
    }

    private void resetHeader(boolean ble) {
        stopRecording(true);
        setStatus(ble ? "断开中…" : "未连接", ble ? Ui.WARN : Ui.FAINT, false);
        deviceLabel.setText("未选择设备");
        deviceLabel.setForeground(Ui.SUB);
        connectBtn.setText("连接");
        connectBtn.setVariant(Btn.Variant.PRIMARY);
        updateHint();
    }

    void onLinkState(LiveSession ls, String state, String detail) {
        SwingUtilities.invokeLater(() -> {
            if (ls == null) return;
            boolean isActive = ls == active;
            if ("connected".equals(state)) {
                ls.connecting = false;
                if (isActive) {
                    setStatus("已连接", Ui.OK, true);
                    deviceLabel.setText(detail == null || detail.isEmpty() ? "已连接" : detail);
                    deviceLabel.setForeground(Ui.TEXT);
                    connectBtn.setText("断开");
                    connectBtn.setVariant(Btn.Variant.SOFT);
                } else {
                    updateTabTitle(ls);
                }
            } else if ("connecting".equals(state)) {
                ls.connecting = true;
                if (isActive) {
                    // BLE 还在握手：终端页保持「连接中…」，不把链路判成已连接
                    setStatus("连接中…", Ui.WARN, true);
                    if (detail != null && !detail.isEmpty()) deviceLabel.setText(detail);
                    deviceLabel.setForeground(Ui.TEXT);
                    connectBtn.setText("断开");
                    connectBtn.setVariant(Btn.Variant.SOFT);
                }
            } else if ("released".equals(state)) {
                detachSession(ls);
                if (detail != null && !detail.isEmpty()) Toast.show(Main.this, detail);
                return;
            } else if ("error".equals(state)) {
                // 直连失败的 BLE 地址记一笔：下次点它改走扫描面板，不会一直闷声失败
                if (ls.profile != null && Session.BLE.equals(ls.profile.type)
                        && ls.profile.port != null) {
                    bleDirectFailed.add(ls.profile.port);
                }
                detachSession(ls);
                if (isActive) {
                    setStatus("连接失败", Ui.DANGER, false);
                    deviceLabel.setText(detail == null || detail.isEmpty() ? "未选择设备" : detail);
                    deviceLabel.setForeground(Ui.DANGER);
                } else if (detail != null && !detail.isEmpty()) {
                    Toast.show(Main.this, detail);
                }
                return;
            } else {
                detachSession(ls);
                return;
            }
            updateHint();
        });
    }

    /** 标签标题跟随会话描述更新。 */
    private void updateTabTitle(LiveSession ls) {
        int idx = tabs.indexOfComponent(ls.view);
        if (idx >= 0) tabs.setTabComponentAt(idx, tabComponent(ls));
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
        for (LiveSession x : live) {
            if (x.view != null) x.view.rxText.reset(charset());
        }
        if (homeView != null) homeView.rxText.reset(charset());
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
        long rx = termView == null ? 0 : termView.rxBytes;
        long tx = termView == null ? 0 : termView.txBytes;
        byteChip.setText("RX " + bytes(rx) + "  ·  TX " + bytes(tx));
    }

    private static String bytes(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format("%.1f KB", n / 1024.0);
        return String.format("%.1f MB", n / (1024.0 * 1024.0));
    }

    // ================= 收发 =================

    void onRx(LiveSession ls, byte[] data) {
        TerminalView v = ls == null ? termView : ls.view;
        if (v == null) return;
        v.rxBytes += data.length;
        String text;
        if (hexView()) {
            text = Hex.toHex(data) + "\n";
        } else {
            try {
                text = v.rxText.feed(data);
            } catch (Throwable t) {
                text = Hex.clean(data);
            }
        }
        final String out = text;
        final boolean isActive = ls == active;
        SwingUtilities.invokeLater(() -> {
            TerminalView saved = termView;
            bindView(v);
            try {
                appendRx(out);
            } finally {
                bindView(saved);
            }
            if (isActive) updateByteChip();
        });
    }

    public void sendRaw(byte[] data) {
        if (link == null || !link.isConnected()) {
            warnNoConn();
            return;
        }
        link.send(data);
        if (termView != null) termView.txBytes += data.length;
        SwingUtilities.invokeLater(this::updateByteChip);
    }

    public boolean connected() {
        return link != null && link.isConnected();
    }

    /** 判定某个视图所属会话是否仍在线；后台会话的定时器回调不能读活动链路。 */
    private boolean viewConnected(TerminalView v) {
        if (v != null && v.autoKey instanceof LiveSession ls) {
            return ls.link != null && ls.link.isConnected();
        }
        return connected();
    }

    /** 终端直接接管键盘：点一下终端就能打字，字符即时下发到串口/BLE，不再走底部输入框。 */
    private void installTermInput(TerminalView v) {
        JTextArea t = v.term;
        JScrollPane sc = v.scroll;
        t.setFocusable(true);
        t.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
        t.addMouseWheelListener(e -> {
            if (e.getWheelRotation() <= 0) return;        // 往上翻，交给默认滚动
            SwingUtilities.invokeLater(() -> {
                if (sc == null) return;
                JScrollBar b = sc.getVerticalScrollBar();
                int row = t.getFontMetrics(t.getFont()).getHeight();
                // 离底只差三行以内就当作「想回到最新」，直接贴底，恢复跟随
                if (b.getValue() + b.getVisibleAmount() >= b.getMaximum() - Math.max(16, row * 3)) {
                    v.scrollingProgrammatically = true;
                    try {
                        b.setValue(b.getMaximum());
                    } finally {
                        v.scrollingProgrammatically = false;
                    }
                }
            });
        });
        t.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    t.requestFocusInWindow();
                    v.dragging = true;
                }
                if (e.isPopupTrigger()) showTermMenu(e);
            }

            @Override public void mouseReleased(MouseEvent e) {
                v.dragging = false;
                if (e.isPopupTrigger()) showTermMenu(e);
            }
        });
        // 非编辑态 textarea 依旧会吃掉 Tab/方向键做焦点或光标移动，这里先 consume 掉，改成发控制字符
        t.addKeyListener(new KeyAdapter() {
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
        termView.caretBack = 0;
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
        termView.caretBack = 0;
        String cmd = currentInputLine();
        sendRaw(endingBytes());
        if (termView.recArmed) beginRec(cmd);
        termView.echoPending.setLength(0);               // 回车后不再等字符回显
        if (own()) appendTextNow("\n");
    }

    private void termBackspace() {
        if (!connected()) { warnNoConn(); return; }
        sendRaw(new byte[]{0x08});
        termView.caretBack = 0;
        termView.echoPending.setLength(0);
        // 本机回显时已经自己删了一格，设备回的 ESC[1D 只用来抵消，别再删第二格；
        // 本机回显关掉时靠设备回显来删，所以这里不能登记抵消，否则屏幕上永远删不掉
        termView.bsEcho = own() ? 1 : 0;
        if (!own()) return;
        int len = term.getDocument().getLength();
        if (len <= 0) return;
        try {
            if (term.getText().charAt(len - 1) != '\n') {
                term.getDocument().remove(len - 1, 1);
                logs.trimTail(termView == null ? null : termView.autoKey, 1);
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
                if (termView.recArmed) beginRec(line);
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
                termView.arrowPending++;
                termView.arrowAt = System.currentTimeMillis();
                sendRaw(new byte[]{0x1B, '[', 'D'});
                break;
            case "→":
                termView.arrowPending++;
                termView.arrowAt = System.currentTimeMillis();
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

    private void echoAhead(String s) {
        if (s == null || s.isEmpty()) return;
        termView.echoPending.setLength(0);
        termView.echoPending.append(s);
        termView.echoPendingAt = System.currentTimeMillis();
    }

    void appendRx(String text) {
        if (text == null || text.isEmpty()) return;
        if (termView.echoPending.length() > 0 && System.currentTimeMillis() - termView.echoPendingAt > 2500) {
            termView.echoPending.setLength(0);            // 设备压根不回显，作废，别去吃后面的真输出
        }
        int i = 0;
        while (i < text.length() && termView.echoPending.length() > 0
                && text.charAt(i) == termView.echoPending.charAt(0)) {
            termView.echoPending.deleteCharAt(0);
            i++;
        }
        if (termView.echoPending.length() > 0 && i < text.length()) termView.echoPending.setLength(0);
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
        termView.pendingOut.append(text);
        if (immediate) flushOut();
        else scheduleFlush();
    }

    private void scheduleFlush() {
        TerminalView v = termView;
        if (v.flushTimer == null) {
            v.flushTimer = new javax.swing.Timer(50, e -> {
                TerminalView saved = termView;
                bindView(v);
                try {
                    flushOut();
                } finally {
                    bindView(saved);
                }
            });
            v.flushTimer.setRepeats(false);
        }
        if (!v.flushTimer.isRunning()) v.flushTimer.start();
    }

    /**
     * 把缓冲一次性插到文档末尾。滚动位置分两种：停在底部就跟住新内容，
     * 往上翻看历史就一动不动（JTextArea 插入时若光标恰在末尾会自作主张滚到底，
     * 所以这里先记下滚动条位置，插完再按用户意图还回去）。
     */
    private void flushOut() {
        if (termView.flushTimer != null && termView.flushTimer.isRunning()) termView.flushTimer.stop();
        if (termView.pendingOut.length() == 0 || term == null) return;
        String s = termView.pendingOut.toString();
        termView.pendingOut.setLength(0);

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
        termView.followTail = atBottom;
        int selStart = term.getSelectionStart();
        int selEnd = term.getSelectionEnd();
        boolean selecting = termView.dragging;
        try {
            doc.insertString(doc.getLength(), s, null);
            logs.appendIn(termView == null ? null : termView.autoKey, s);                        // 自动记录 = 屏幕上真正出现了什么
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
        termView.scrollingProgrammatically = true;
        try {
            bar.setValue(pos);
        } catch (Throwable ignored) {
        } finally {
            termView.scrollingProgrammatically = false;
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
        if (termView.caretBack > limit) termView.caretBack = limit;
        if (termView.caretBack < 0) termView.caretBack = 0;
        int pos = term.getDocument().getLength() - termView.caretBack;
        termView.scrollingProgrammatically = true;
        if (termView != null) termView.allowCaretScroll = true;
        try {
            term.setCaretPosition(Math.max(0, pos));
        } catch (Throwable ignored) {
        } finally {
            if (termView != null) termView.allowCaretScroll = false;
            termView.scrollingProgrammatically = false;
        }
    }

    /** 设备回报光标左移/右移：只挪屏幕光标，不删字。 */
    private void moveCaretBy(int delta) {
        if (term == null) return;
        termView.caretBack -= delta;                      // delta<0 是左移，往行尾退得更远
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
        termView.scrollingProgrammatically = true;
        if (termView != null) termView.allowCaretScroll = true;
        try {
            if (termView.caretBack > 0) placeCaret(false);
            else term.setCaretPosition(term.getDocument().getLength());
            if (termScroll != null) {
                JScrollBar b = termScroll.getVerticalScrollBar();
                b.setValue(b.getMaximum());
            }
        } catch (Throwable ignored) {
        } finally {
            if (termView != null) termView.allowCaretScroll = false;
            termView.scrollingProgrammatically = false;
        }
        // 布局尺寸和滚动条上限要等重排完才准，连校正两拍再钉到最底
        for (int pass = 0; pass < 2; pass++) {
            SwingUtilities.invokeLater(() -> {
                if (!termView.followTail || termScroll == null || term == null) return;
                termView.scrollingProgrammatically = true;
                try {
                    JScrollBar b = termScroll.getVerticalScrollBar();
                    Rectangle caret = term.modelToView(term.getDocument().getLength());
                    if (caret != null) term.scrollRectToVisible(caret);
                    b.setValue(b.getMaximum());
                } catch (Throwable ignored) {
                } finally {
                    termView.scrollingProgrammatically = false;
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
            if (termView.lineStart && c != '\n' && c != '\r') {
                if (prefix == null) {
                    prefix = "[" + new java.text.SimpleDateFormat("HH:mm:ss")
                            .format(new java.util.Date()) + "] ";
                }
                b.append(prefix);
                termView.lineStart = false;
            }
            b.append(c);
            if (c == '\n') {
                termView.lineStart = true;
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
        TerminalView v = termView;
        v.moreWait = System.currentTimeMillis();
        if (v.moreTimer == null) {
            v.moreTimer = new javax.swing.Timer(150, e -> {
                TerminalView saved = termView;
                bindView(v);
                try {
                    if (v.moreWait <= 0) { v.moreTimer.stop(); return; }
                    if (System.currentTimeMillis() - v.moreWait > 1500 || !viewConnected(v)) {
                        v.moreWait = 0;
                        v.moreTimer.stop();
                        return;
                    }
                    flushOut();
                    if (dropMoreNow()) {
                        v.moreWait = 0;
                        v.moreTimer.stop();
                    }
                } finally {
                    bindView(saved);
                }
            });
            v.moreTimer.setRepeats(true);
        }
        if (!v.moreTimer.isRunning()) v.moreTimer.start();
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
            logs.trimTail(termView == null ? null : termView.autoKey, end - cut);                 // 屏幕上抹掉的提示，日志里也抹掉
        } catch (Throwable t) {
            return false;
        }
        termView.moreSkipSpaces = true;                       // 后面那串清屏空格别留在行首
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
        if (termView.bsEcho > 0 && termView.ansiState == 0) {
            for (String pat : new String[]{"[1D]", "[1D", "[D]", "[D"}) {
                if (s.startsWith(pat)) {
                    termView.bsEcho--;
                    s = s.substring(pat.length());
                    break;
                }
            }
            if (s.isEmpty()) return;
        }
        if (termView.arrowPending > 0 && termView.ansiState == 0) {      // 方向键回声里 ESC 被吃掉，只剩 [D / [C
            for (String pat : new String[]{"[1D]", "[1D", "[D]", "[D", "[C]", "[C"}) {
                if (s.startsWith(pat)) {
                    termView.arrowPending--;
                    s = s.substring(pat.length());
                    break;
                }
            }
            if (s.isEmpty()) return;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (termView.ansiState == 1) {                       // ESC 后面那个字节
                if (c == '[') { termView.ansiState = 2; termView.csi.setLength(0); }
                else if (c == ']') termView.ansiState = 3;
                else termView.ansiState = 0;                     // 两字节转义，整条丢掉
                continue;
            }
            if (termView.ansiState == 2) {                       // CSI：收到 0x40~0x7E 结束
                if (c >= 0x40 && c <= 0x7E) {
                    termView.ansiState = 0;
                    if (c == 'D' || c == 'C') {          // 光标左/右移：可能是退格回应，也可能是方向键回声
                        int n = 1;
                        try {
                            n = termView.csi.length() == 0 ? 1 : Integer.parseInt(termView.csi.toString());
                        } catch (Throwable ignored) {
                        }
                        if (termView.bsEcho > 0) {
                            termView.bsEcho--;                    // 自己已经删过，抵消掉
                        } else if (termView.arrowPending > 0) {
                            termView.arrowPending--;              // 按过方向键还没配上回声，这就是它，纯挪光标不删字
                            moveCaretBy(c == 'D' ? -n : n);
                        } else if (c == 'D' && !own()) {
                            backChars(n);                // 本机回显关掉时才靠设备这条删屏
                        }
                    }
                    termView.csi.setLength(0);
                } else {
                    termView.csi.append(c);
                }
                continue;
            }
            if (termView.ansiState == 3) {                       // OSC 串，到 BEL 结束
                if (c == 0x07) termView.ansiState = 0;
                continue;
            }
            if (c == 0x1B) { termView.ansiState = 1; continue; }
            if (c == '\b' || c == 0x7F) {              // 设备用退格回显
                if (termView.bsEcho > 0) termView.bsEcho--;
                else if (!own()) backChars(1);           // 本机回显时自己已经删过，别删第二遍
                continue;
            }
            if (c == '\r') continue;                   // CR 后面跟 LF，别多出一行
            if (c == '\n' || c == '\t') { out.append(c); continue; }
            if (c < 32) continue;
            out.append(c);
        }
        if (out.length() > 0) {
            termView.arrowPending = 0;                        // 有新文字说明光标对话结束了，台账作废
            String text = out.toString();
            if (termView.moreSkipSpaces) {                    // 翻页后设备补的清屏空格，跳过
                int k = 0;
                while (k < text.length() && (text.charAt(k) == ' ' || text.charAt(k) == '\r')) k++;
                if (k >= text.length()) text = "";
                else {
                    text = text.substring(k);
                    termView.moreSkipSpaces = false;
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
        if (gone > 0) logs.trimTail(termView == null ? null : termView.autoKey, gone);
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

    /** ⌘F：弹出输入框，从当前光标往后找，到底再绕回开头。 */
    void findInTerminal() {
        if (term == null) return;
        String q = InputDialog.show(this, "查找", "⌘G 继续找下一个", "内容",
                "输入要查找的文字", termView.lastFind, "查找");
        if (q == null || q.isEmpty()) {
            term.requestFocusInWindow();
            return;
        }
        termView.lastFind = q;
        findNext();
    }

    /** ⌘G：继续找。 */
    void findNext() {
        if (term == null) return;
        if (termView.lastFind.isEmpty()) {
            findInTerminal();
            return;
        }
        String text = term.getText();
        int from = Math.min(term.getSelectionEnd(), text.length());
        int i = text.indexOf(termView.lastFind, from);
        if (i < 0) i = text.indexOf(termView.lastFind);          // 到末尾了，从头再来
        if (i < 0) {
            Toast.show(this, "没找到「" + termView.lastFind + "」");
            return;
        }
        term.requestFocusInWindow();
        term.setCaretPosition(i);
        term.moveCaretPosition(i + termView.lastFind.length());
    }

    /** ⌘K：清屏（不动连接、不清日志）。 */
    void clearTerminal() {
        if (termView != null) {
            termView.pendingOut.setLength(0);
            termView.lineStart = true;
            termView.followTail = true;
        }
        termView.echoPending.setLength(0);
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
        termView.echoPending.setLength(0);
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

    public boolean recordingActive() { return termView.recActive; }
    public boolean recordingArmed() { return termView.recArmed; }

    /** 挂上：等下一条命令发出后开始记；wantTs 记录内容是否带行首时间戳。 */
    public void armRecording(String name, boolean wantTs) {
        if (!connected()) {
            Toast.show(this, "先连接设备再开始记录");
            return;
        }
        termView.recActive = false;
        termView.recArmed = true;
        termView.recPendingName = name == null ? "" : name.trim();
        termView.recWantTs = wantTs;
        termView.recBuf.setLength(0);
        Toast.show(this, "下条命令发出后开始记录");
    }

    /** 结束记录并落盘成一份手动日志；quiet 用于断开连接时不弹提示。 */
    public void stopRecording(boolean quiet) {
        if (termView == null) return;   // 关标签时活动视图已摘掉，这里不能当成错误
        if (termView.recArmed) {
            termView.recArmed = false;
            termView.recPendingName = "";
            if (!quiet) Toast.show(this, "已取消待开始的记录");
            return;
        }
        if (!termView.recActive) return;
        termView.recActive = false;
        String text = termView.recBuf.toString();
        termView.recBuf.setLength(0);
        String title = logs.saveManual(termView.recPendingName, deviceName(), text);
        termView.recPendingName = "";
        if (!quiet && title != null) Toast.show(this, "已保存：" + title);
    }

    /** 下一条命令真正下发时开记。 */
    private void beginRec(String cmd) {
        termView.recArmed = false;
        termView.recActive = true;
        termView.recBuf.setLength(0);
        String now = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                .format(new java.util.Date());
        termView.recBuf.append("# USBT Console 手动记录\n");
        termView.recBuf.append("# 开始 ").append(now).append('\n');
        String dev = deviceName();
        if (dev != null && !dev.isEmpty()) termView.recBuf.append("# 设备 ").append(dev).append('\n');
        termView.recBuf.append("# 起点 下一条命令\n\n");
        if (cmd != null && !cmd.isEmpty()) termView.recBuf.append("\u2039 ").append(cmd).append('\n');
    }

    /** 收进手动记录缓冲；wantTs 时每行补当前时间戳。 */
    private void recIn(String s) {
        if (!termView.recActive || s == null || s.isEmpty()) return;
        String clean = stripControls(s);
        if (clean.isEmpty()) return;
        if (termView.recWantTs) clean = stampLive(clean);
        termView.recBuf.append(clean);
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

    /** 三档主题名：0 深色 / 1 浅色 / 2 玻璃。 */
    private static String themeName(int mode) {
        return mode == 2 ? "玻璃" : mode == 1 ? "浅色" : "深色";
    }

    /** 下一个主题名（工具栏按钮显示「点一下会变成什么」）。 */
    private static String nextThemeName() {
        return themeName((Ui.themeMode() + 1) % 3);
    }

    /** 切换主题（深色 → 浅色 → 玻璃 循环）：换调色板 → 重建界面 → 复原终端内容与连接状态。 */
    private void toggleTheme() {
        setThemeMode((Ui.themeMode() + 1) % 3);
    }

    private void setThemeMode(int mode) {
        if (mode == Ui.themeMode()) return;
        Prefs.setInt("theme", mode);
        Ui.setTheme(mode);
        Ui.resetTheme();
        Ui.installTheme();
        rebuildUi();
    }

    /** 重建整个界面（换主题、切底部工具栏都走这里）；既有在线会话的视图与链路原样保留并重新挂回。 */
    private void rebuildUi() {
        flushOut();
        LiveSession oldActive = active;

        setContentPane(buildRoot());

        // 既有在线会话的视图仍然存活，重新挂回新标签页
        for (LiveSession ls : live) {
            if (ls.view != null && tabs.indexOfComponent(ls.view) < 0) addSessionTab(ls);
        }

        if (oldActive != null && oldActive.view != null && tabs.indexOfComponent(oldActive.view) >= 0) {
            showTabsView();
            tabs.setSelectedComponent(oldActive.view);
        } else {
            showEmptyView();
        }
        refreshMeta();
        syncHeader();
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
        view.add(menuItem("循环切换主题（当前" + themeName(Ui.themeMode()) + "，⌘T）", "meta T", this::toggleTheme));
        view.add(menuItem(mark(Ui.themeMode() == 0) + "深色", null, () -> setThemeMode(0)));
        view.add(menuItem(mark(Ui.themeMode() == 1) + "浅色", null, () -> setThemeMode(1)));
        view.add(menuItem(mark(Ui.themeMode() == 2) + "玻璃（iOS 27 透明玻璃）", null, () -> setThemeMode(2)));
        view.addSeparator();
        view.add(menuItem("放大字号", "meta PLUS", () -> fontStep(1)));
        view.add(menuItem("缩小字号", "meta MINUS", () -> fontStep(-1)));
        view.add(menuItem("恢复默认字号", "meta 0", () -> fontStep(0)));
        bar.add(view);
        return bar;
    }

    /** 当前主题在菜单里打勾。 */
    private static String mark(boolean on) {
        return on ? "✓ " : "    ";
    }

    private static JMenuItem menuItem(String text, String accel, Runnable action) {
        JMenuItem mi = new JMenuItem(text);
        if (accel != null && !accel.isEmpty()) mi.setAccelerator(KeyStroke.getKeyStroke(accel));
        mi.addActionListener(e -> action.run());
        return mi;
    }

    private void openBle() {
        openBle(null);
    }

    private void openBle(Session target) {
        // 点的是已保存的 BLE 档案：先试着按地址直连，连上就不弹扫描面板
        if (target != null && target.port != null && !target.port.isEmpty() && directBle(target)) return;
        try {
            new BleDialog(this, target).setVisible(true);
        } catch (Throwable t) {
            // 蓝牙初始化牵扯系统权限，出问题别让窗口直接没：把原因弹出来，同时记一份日志
            logCrash("打开 BLE 设备面板", t);
            String msg = String.valueOf(t);
            ConfirmDialog.alert(this, "BLE 设备",
                    "蓝牙不可用：\n" + msg
                            + "\n\n如果是首次使用，请到「系统设置 → 隐私与安全性 → 蓝牙」里给 USBT Console 授权后重开。");
        }
    }

    /** 已保存的 BLE 档案直接连：系统里按地址 / 标识能认出这台设备，就不弹扫描面板。 */
    private boolean directBle(Session s) {
        if (bleDirectFailed.contains(s.port)) return false;   // 上次直连没过，交给扫描面板
        Peripheral hit = null;
        try {
            java.util.List<org.simplejavable.Adapter> ads = org.simplejavable.Adapter.getAdapters();
            if (ads == null || ads.isEmpty()) return false;
            org.simplejavable.Adapter ad = ads.get(0);
            java.util.List<Peripheral> known = new java.util.ArrayList<Peripheral>();
            try {
                java.util.List<Peripheral> pa = ad.getPairedPeripherals();
                if (pa != null) known.addAll(pa);
            } catch (Throwable ignored) {
            }
            try {
                java.util.List<Peripheral> cn = ad.getConnectedPeripherals();
                if (cn != null) known.addAll(cn);
            } catch (Throwable ignored) {
            }
            for (Peripheral p : known) {
                if (bleMatches(p, s.port)) { hit = p; break; }
            }
        } catch (Throwable t) {
            return false;   // 蓝牙没就绪之类：交给扫描面板去处理并给出提示
        }
        if (hit == null) return false;

        try {
            if (connected()) detachLink();
            Session bs = new Session(Session.BLE);
            bs.port = s.port;
            bs.name = s.name;
            bs.folder = s.folder;          // 连上后仍留在原文件夹里
            LiveSession ls = newLiveSession(bs);
            Link.Listener listener = linkListener(ls);
            BleLink bl = new BleLink(hit, listener);
            bl.connect();
            sessions.upsertByIdentity(bs);
            if (sidebar != null) sidebar.refresh();
            attachPending(ls, bl, bl.name(), bs);
            return true;
        } catch (Throwable t) {
            logCrash("直连 BLE 档案", t);
            return false;
        }
    }

    private static boolean bleMatches(Peripheral p, String key) {
        try {
            String id = p.getIdentifier();
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            return (id != null && id.equalsIgnoreCase(key)) || addr.equalsIgnoreCase(key);
        } catch (Throwable t) {
            return false;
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
        if (termView != null) { termView.rxBytes = 6142; termView.txBytes = 73; }
        refreshMeta();
        updateHint();
    }


    public static void main(String[] args) {
        // 把 JMenuBar 挂到 macOS 顶部系统菜单栏（紧挨 Apple 图标），而不是窗口里那条工具条
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", "USBT Console");
        int theme = Prefs.getInt("theme", 0);
        if (theme < 0 || theme > 2) theme = 0;
        System.setProperty("apple.awt.application.appearance",
                theme == 0 ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua");
        Ui.setTheme(theme);
        Ui.installTheme();
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }
}
