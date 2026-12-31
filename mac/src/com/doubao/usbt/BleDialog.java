package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import org.simplejavable.Adapter;
import org.simplejavable.Peripheral;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** BLE 设备：最近连接、只看疑似串口、扫描周边设备，选中后接入主窗口链路。 */
public class BleDialog extends Sheet {

    /** 最近连接最多记几条 */
    private static final int HIST_MAX = 4;
    /** 点历史记录后等它广播的上限 */
    private static final long WAIT_MS = 25000;

    private final Main main;
    private Adapter adapter;
    private final DefaultListModel<Peripheral> model = new DefaultListModel<Peripheral>();
    private JList<Peripheral> list;
    private JLabel status;
    private Btn scanBtn;
    private Btn onlyBtn;
    private JLabel emptyLabel;
    private JPanel histBox;
    private JComponent histCard;
    private final Set<String> seen = new HashSet<String>();

    private boolean onlySerial = Prefs.getBoolean("bleOnlySerial", true);
    private String waitKey, waitName;
    private long waitAt;

    /** 直连模式：从会话列表点了已保存的 BLE 档案，只显示「正在连接」面板，不铺开扫描 UI。 */
    private final String directName;
    private JPanel cards;
    private JComponent topArea;
    private JLabel waitTitle;
    private JLabel waitHint;

    public BleDialog(Main main) {
        this(main, null);
    }

    /** target 不为空：双击已保存的 BLE 档案时，扫描到该地址后自动直连，不要求手选。 */
    public BleDialog(Main main, Session target) {
        super(main, "BLE 设备",
                target != null ? "直连已保存的设备，不用再手选" : "扫描附近低功耗蓝牙设备，双击直接连接",
                target != null ? 520 : 680,
                target != null ? 300 : 660);
        this.main = main;
        boolean direct = target != null && target.port != null && !target.port.isEmpty();
        this.directName = direct
                ? (target.name == null || target.name.isEmpty() ? target.port : target.name)
                : null;
        setBody(body());
        JPanel f = footer();
        footerLeft().add(hint(direct
                ? "设备在广播时自动连上 · 连不上可点「手动选择设备」"
                : "通道优先按 Nordic UART 识别 · 断开后等 1–3 秒，别的手机才连得上"));
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(20);
        close.addActionListener(e -> dispose());
        f.add(close);
        rebuildHistory();
        initAdapter();
        if (direct) {
            ((CardLayout) cards.getLayout()).show(cards, "wait");
            topArea.setVisible(false);
            waitTitle.setText("正在连接「" + directName + "」");
            connectHistory(target.port, directName);
        }
    }

    private JLabel hint(String s) {
        JLabel l = new JLabel(s);
        l.setFont(Ui.sans(11));
        l.setForeground(Ui.FAINT);
        l.setBorder(new EmptyBorder(8, 2, 0, 0));
        return l;
    }

    private JComponent body() {
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);

        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);

        Card bar = new Card(new BorderLayout()).radius(11);
        bar.setBorder(new EmptyBorder(8, 12, 8, 12));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        scanBtn = new Btn("开始扫描", Icons.Kind.SEARCH, Btn.Variant.PRIMARY).height(34).padX(14);
        scanBtn.addActionListener(e -> toggleScan());
        Btn connect = new Btn("连接", Icons.Kind.BT, Btn.Variant.SOFT).height(34).padX(14);
        connect.addActionListener(e -> connectSelected());
        onlyBtn = new Btn("只看疑似串口", onlySerial ? Btn.Variant.PRIMARY : Btn.Variant.SOFT)
                .height(34).padX(12);
        onlyBtn.addActionListener(e -> toggleOnly());
        left.add(scanBtn);
        left.add(connect);
        left.add(onlyBtn);
        bar.add(left, BorderLayout.WEST);

        status = new JLabel("准备中…");
        status.setFont(Ui.sans(12));
        status.setForeground(Ui.SUB);
        status.setHorizontalAlignment(SwingConstants.RIGHT);
        bar.add(status, BorderLayout.EAST);
        top.add(bar, BorderLayout.NORTH);

        histCard = buildHistoryCard();
        top.add(histCard, BorderLayout.CENTER);
        topArea = top;
        body.add(top, BorderLayout.NORTH);

        Card card = new Card(new BorderLayout()).radius(11);
        list = new JList<>(model);
        Ui.styleList(list);
        list.setFixedCellHeight(54);
        list.setCellRenderer(new DeviceRenderer());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) connectSelected();
            }
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        Ui.slimScroll(sp, Ui.CARD);
        card.add(sp, BorderLayout.CENTER);

        emptyLabel = new JLabel("附近还没有发现设备，点「开始扫描」", SwingConstants.CENTER);
        emptyLabel.setFont(Ui.sans(12));
        emptyLabel.setForeground(Ui.FAINT);
        emptyLabel.setBorder(new EmptyBorder(10, 0, 14, 0));
        card.add(emptyLabel, BorderLayout.SOUTH);

        cards = new JPanel(new CardLayout());
        cards.setOpaque(false);
        cards.add(card, "list");
        cards.add(buildWaitCard(), "wait");
        body.add(cards, BorderLayout.CENTER);
        return body;
    }

    /** 直连模式的那张卡：只在等设备广播时显示，不给出一整屏扫描列表。 */
    private JComponent buildWaitCard() {
        Card c = new Card(new GridBagLayout()).radius(11);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.insets = new Insets(0, 0, 6, 0);
        waitTitle = new JLabel("正在连接…");
        waitTitle.setFont(Ui.sansBold(15));
        waitTitle.setForeground(Ui.TEXT);
        c.add(waitTitle, gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 14, 0);
        waitHint = new JLabel("正在附近搜索这台设备，出现后自动连上");
        waitHint.setFont(Ui.sans(12));
        waitHint.setForeground(Ui.SUB);
        c.add(waitHint, gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 0, 0);
        Btn manual = new Btn("手动选择设备", Icons.Kind.SEARCH, Btn.Variant.SOFT).height(34).padX(16);
        manual.addActionListener(e -> showBrowse());
        c.add(manual, gc);
        return c;
    }

    /** 直连没等到设备：把对话框切成完整扫描面板，用户可以直接挑设备。 */
    private void showBrowse() {
        if (cards == null) return;
        // 直连时开的是小窗，切回列表要把窗放大到常规尺寸
        if (getWidth() < 680 || getHeight() < 600) {
            setSize(680, 640);
            setLocationRelativeTo(getOwner());
        }
        topArea.setVisible(true);
        ((CardLayout) cards.getLayout()).show(cards, "list");
        if (adapter != null && !adapter.getScanIsActive()) autoScan();
        revalidate();
        repaint();
    }

    // ================= 最近连接 =================

    private JComponent buildHistoryCard() {
        Card card = new Card(new BorderLayout()).radius(11);
        card.setBorder(new EmptyBorder(8, 12, 8, 12));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel t = new JLabel("最近连接");
        t.setFont(Ui.sansBold(12));
        t.setForeground(Ui.SUB);
        head.add(t, BorderLayout.WEST);
        JLabel tip = new JLabel("点一下自动扫描并连上，右键可移除");
        tip.setFont(Ui.sans(11));
        tip.setForeground(Ui.FAINT);
        head.add(tip, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        histBox = new JPanel();
        histBox.setOpaque(false);
        histBox.setLayout(new BoxLayout(histBox, BoxLayout.Y_AXIS));
        histBox.setBorder(new EmptyBorder(6, 0, 0, 0));
        card.add(histBox, BorderLayout.CENTER);
        return card;
    }

    /** 读历史：每行 addr\u0001name\u0001ts，最新的在前。 */
    private List<String[]> history() {
        List<String[]> out = new ArrayList<String[]>();
        String all = Prefs.getString("bleHist", "");
        if (all == null || all.isEmpty()) return out;
        for (String line : all.split("\n")) {
            if (line.isEmpty()) continue;
            String[] f = line.split("\u0001");
            if (f.length < 2 || f[0].isEmpty()) continue;
            out.add(f);
        }
        return out;
    }

    private void remember(String key, String name) {
        if (key == null || key.isEmpty()) return;
        String nm = (name == null || name.isEmpty()) ? key : name;
        StringBuilder sb = new StringBuilder();
        sb.append(key).append('\u0001').append(nm.replace('\n', ' ')).append('\u0001')
                .append(System.currentTimeMillis());
        int n = 1;
        for (String[] e : history()) {
            if (n >= HIST_MAX) break;
            if (e[0].equals(key)) continue;
            sb.append('\n').append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : "0");
            n++;
        }
        Prefs.set("bleHist", sb.toString());
    }

    private void forget(String key) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : history()) {
            if (e[0].equals(key)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : "0");
        }
        Prefs.set("bleHist", sb.toString());
        rebuildHistory();
    }

    private void rebuildHistory() {
        if (histBox == null) return;
        histBox.removeAll();
        List<String[]> hs = history();
        histCard.setVisible(!hs.isEmpty());
        int shown = 0;
        for (String[] e : hs) {
            if (shown >= 3) break;
            histBox.add(new HistRow(e[0], e[1], e.length > 2 ? e[2] : ""));
            shown++;
        }
        histBox.revalidate();
        histBox.repaint();
    }

    /** 点历史记录：确保在扫描，等它出现在结果里再连。 */
    private void connectHistory(String key, String name) {
        if (main.connected()) main.detachLink();
        waitKey = key;
        waitName = name;
        waitAt = System.currentTimeMillis();
        status.setText("等「" + name + "」广播…");
        if (adapter != null && !adapter.getScanIsActive()) autoScan();
        refresh();
    }

    private boolean matchKey(Peripheral p, String key) {
        try {
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            String id = p.getIdentifier() == null ? "" : p.getIdentifier();
            return key.equals(addr) || key.equals(id);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 一条历史：设备名 + 地址 + 去过多久。 */
    private class HistRow extends JComponent {
        private final String key, name, ts;
        private boolean hover;

        HistRow(String key, String name, String ts) {
            this.key = key;
            this.name = name;
            this.ts = ts;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                        popup(e);
                    } else if (SwingUtilities.isLeftMouseButton(e)) {
                        connectHistory(HistRow.this.key, HistRow.this.name);
                    }
                }
                @Override public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) popup(e);
                }
            });
        }

        private void popup(MouseEvent e) {
            StyledMenu m = new StyledMenu();
            m.add(new StyledMenu.Item("连接", Icons.Kind.BT, "", () -> connectHistory(key, name)));
            m.separatorAfter();
            m.add(new StyledMenu.Item("从最近连接里移除", Icons.Kind.TRASH, "", true, () -> forget(key)));
            m.build().show(HistRow.this, e.getX(), e.getY());
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(200, 40);
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 40);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (hover) Ui.fill(g, 0, 2, w, h - 4, 8, Ui.CARD2);
            g.setColor(Ui.ACCENT);
            g.fill(new java.awt.geom.Ellipse2D.Double(10, h / 2.0 - 3, 6, 6));

            g.setFont(Ui.sans(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            g.drawString(Ui.ellipsize(name == null || name.isEmpty() ? key : name, fm, w - 220), 26, h / 2.0f + 4);

            g.setFont(Ui.mono(11));
            g.setColor(Ui.FAINT);
            g.drawString(Ui.ellipsize(key, g.getFontMetrics(), 260), 26, h / 2.0f + 18);

            String ago = ago(ts);
            g.setFont(Ui.sans(11));
            FontMetrics am = g.getFontMetrics();
            g.setColor(Ui.SUB);
            g.drawString(ago, w - am.stringWidth(ago) - 12, h / 2.0f + 4);
            g.dispose();
        }
    }

    private static String ago(String ts) {
        long t;
        try {
            t = Long.parseLong(ts.trim());
        } catch (Throwable e) {
            return "";
        }
        if (t <= 0) return "";
        long d = System.currentTimeMillis() - t;
        if (d < 60_000) return "刚刚";
        if (d < 3600_000) return (d / 60_000) + " 分钟前";
        if (d < 86400_000L) return (d / 3600_000) + " 小时前";
        return (d / 86400_000L) + " 天前";
    }

    // ================= 扫描 =================

    private void initAdapter() {
        try {
            List<Adapter> adapters = Adapter.getAdapters();
            if (adapters == null || adapters.isEmpty()) {
                status.setText("本机没有可用的蓝牙适配器");
                if (waitHint != null) waitHint.setText("本机没有可用的蓝牙适配器");
                return;
            }
            adapter = adapters.get(0);
            adapter.setEventListener(new Adapter.EventListener() {
                @Override
                public void onScanFound(Peripheral p) {
                    SwingUtilities.invokeLater(BleDialog.this::refresh);
                }

                @Override
                public void onScanUpdated(Peripheral p) {
                    SwingUtilities.invokeLater(BleDialog.this::refresh);
                }
            });
            status.setText("适配器就绪");
            autoScan();
        } catch (Throwable t) {
            status.setText("蓝牙初始化失败：" + t.getMessage());
            if (waitHint != null) waitHint.setText("蓝牙初始化失败：" + t.getMessage());
        }
    }

    private void autoScan() {
        if (adapter == null) return;
        try {
            adapter.scanStart();
            scanBtn.setText("停止扫描");
            scanBtn.setVariant(Btn.Variant.SOFT);
            status.setText("扫描中…");
            refresh();
        } catch (Throwable t) {
            status.setText("扫描启动失败：" + t.getMessage());
        }
    }

    private void toggleScan() {
        if (adapter == null) return;
        try {
            if (adapter.getScanIsActive()) {
                adapter.scanStop();
                scanBtn.setText("开始扫描");
                scanBtn.setVariant(Btn.Variant.PRIMARY);
                status.setText("已停止");
            } else {
                autoScan();
            }
        } catch (Throwable t) {
            status.setText("扫描失败：" + t.getMessage());
        }
    }

    private void toggleOnly() {
        onlySerial = !onlySerial;
        Prefs.setBool("bleOnlySerial", onlySerial);
        onlyBtn.setVariant(onlySerial ? Btn.Variant.PRIMARY : Btn.Variant.SOFT);
        refresh();
    }

    /** 名字 + 厂商数据判断是不是串口透传模块（Mac 拿不到广播里的服务 UUID，只能靠这些线索）。 */
    private static int serialScore(Peripheral p, String name, String addr) {
        int s = 0;
        String n = name == null ? "" : name.toUpperCase();
        String[] keys = {"BT", "BLE", "UART", "SERIAL", "CONSOLE", "HM-", "JDY", "AT-", "SPP", "COM", "USBT", "TERM"};
        for (String k : keys) {
            if (n.contains(k)) {
                s += 40;
                break;
            }
        }
        if (!n.isEmpty()) s += 5;
        try {
            if (p.manufacturerData() != null && !p.manufacturerData().isEmpty()) s += 10;
        } catch (Throwable ignored) {
        }
        if (addr != null && (addr.startsWith("cu.") || addr.startsWith("tty."))) s += 60;
        return s;
    }

    private static String nameOf(Peripheral p) {
        try {
            String id = p.getIdentifier();
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            if (id != null && !id.isEmpty() && !id.equals(addr)) return id;
            return "";
        } catch (Throwable t) {
            return "";
        }
    }

    private static String keyOf(Peripheral p) {
        try {
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            if (!addr.isEmpty()) return addr;
            String id = p.getIdentifier();
            return id == null ? "" : id;
        } catch (Throwable t) {
            return "";
        }
    }

    private void refresh() {
        if (adapter == null) return;
        List<Peripheral> results = adapter.scanGetResults();
        List<Peripheral> all = new ArrayList<Peripheral>();
        if (results != null) {
            Set<String> uniq = new HashSet<String>();
            for (Peripheral p : results) {
                if (uniq.add(keyOf(p) + "|" + p.getIdentifier())) all.add(p);
            }
        }
        applyResults(all, adapter.getScanIsActive());
    }

    /** 拿扫描结果刷新列表：先看等没等到目标，再按「只看疑似串口」过滤，最后写状态。 */
    private void applyResults(List<Peripheral> all, boolean scanning) {
        int serialCount = 0;
        for (Peripheral p : all) if (serialScore(p, nameOf(p), keyOf(p)) >= 40) serialCount++;

        // 扫到目标就自动连，绕过“只看疑似串口”的过滤
        if (waitKey != null) {
            if (System.currentTimeMillis() - waitAt > WAIT_MS) {
                waitKey = null;
                status.setText("没等到「" + waitName + "」，可能没在广播或已被别的设备占用");
                if (waitHint != null) waitHint.setText("没等到这台设备，可能没在广播或被别的终端占用");
                // 直连没等到就别留一张死页面：直接摊开扫描列表让人手选
                if (directName != null) showBrowse();
            } else {
                for (Peripheral p : all) {
                    if (matchKey(p, waitKey)) {
                        waitKey = null;
                        status.setText("找到「" + waitName + "」，连接中…");
                        if (waitHint != null) waitHint.setText("找到了，正在握手…");
                        connectPeripheral(p);
                        return;
                    }
                }
                if (waitHint != null) waitHint.setText("正在附近搜索这台设备，出现后自动连上");
            }
        }

        model.clear();
        seen.clear();
        int hidden = 0;
        for (Peripheral p : all) {
            String nm = nameOf(p);
            String key = keyOf(p);
            if (onlySerial && serialScore(p, nm, key) < 40) {
                hidden++;
                continue;
            }
            if (seen.add(key + "|" + p.getIdentifier())) model.addElement(p);
        }
        emptyLabel.setText(hidden > 0 ? "没看到疑似串口模块，试着关掉「只看疑似串口」"
                : "附近还没有发现设备，点「开始扫描」");
        emptyLabel.setVisible(model.isEmpty());

        if (waitKey == null) {
            if (all.isEmpty()) status.setText(scanning ? "扫描中…" : "已停止");
            else if (onlySerial && serialCount == 0)
                status.setText("共 " + all.size() + " 台，没有疑似串口模块");
            else
                status.setText((scanning ? "扫描中… " : "") + "共 " + all.size()
                        + " 台 · 疑似串口 " + serialCount + " 台");
        }
    }

    private void connectSelected() {
        Peripheral p = list.getSelectedValue();
        if (p == null) {
            Toast.show(this, "先选择一台设备");
            return;
        }
        connectPeripheral(p);
    }

    private void connectPeripheral(Peripheral p) {
        try {
            if (main.connected()) main.detachLink();
            // 把这台 BLE 设备也存进左侧会话列表（按地址去重）
            Session bs = new Session(Session.BLE);
            bs.port = keyOf(p);
            bs.name = nameOf(p);
            LiveSession ls = main.newLiveSession(bs);
            Link.Listener listener = main.linkListener(ls);
            BleLink link = new BleLink(p, listener);
            link.connect();
            remember(keyOf(p), nameOf(p).isEmpty() ? keyOf(p) : nameOf(p));
            main.persistActive(bs);
            // 先进终端页继续等连接：链路在后台握手，状态由 onLinkState 翻成就绪 / 失败
            main.attachPending(ls, link, link.name(), bs);
            dispose();
        } catch (Throwable t) {
            main.logCrash("连接 BLE 设备", t);
            status.setText("连接失败：" + t.getMessage());
            Toast.show(this, "连不上这台设备，换个设备或重开扫描试试");
        }
    }

    @Override
    public void dispose() {
        if (adapter != null) {
            try {
                if (adapter.getScanIsActive()) adapter.scanStop();
            } catch (Throwable ignored) {
            }
        }
        super.dispose();
    }

    /** 设备行：名称 + 地址 + 右侧信号强度，疑似串口的挂个小标签。 */
    private static class DeviceRenderer extends JComponent implements ListCellRenderer<Peripheral> {
        private Peripheral p;
        private boolean selected;

        @Override
        public Component getListCellRendererComponent(JList<? extends Peripheral> l, Peripheral value,
                                                      int index, boolean sel, boolean focus) {
            this.p = value;
            this.selected = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(240, 54);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.quality(g0);
            int w = getWidth(), h = getHeight();
            if (selected) Ui.fill(g, 4, 4, w - 8, h - 8, 9, Ui.ACCENT_SOFT);

            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            String id = p.getIdentifier();
            String name = (id != null && !id.isEmpty() && !id.equals(addr)) ? id : "未命名设备";
            boolean serial = serialScore(p, id, addr) >= 40;

            g.setFont(Ui.sans(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            g.drawString(Ui.ellipsize(name, fm, w - (serial ? 200 : 150)), 34, 24);

            g.setFont(Ui.mono(11));
            g.setColor(Ui.FAINT);
            g.drawString(addr, 34, 40);

            Icons.draw(g, Icons.Kind.BT, 14, h / 2.0 - 8, 16, selected ? Ui.ACCENT : Ui.FAINT);

            int rssi = p.getRssi();
            String txt = rssi + " dBm";
            Color c = rssi > -60 ? Ui.OK : (rssi > -80 ? Ui.WARN : Ui.FAINT);
            g.setFont(Ui.mono(11));
            FontMetrics rm = g.getFontMetrics();
            Ui.fill(g, w - rm.stringWidth(txt) - 26, h / 2.0 - 9, rm.stringWidth(txt) + 16, 18, 9,
                    new Color(c.getRed(), c.getGreen(), c.getBlue(), 28));
            g.setColor(c);
            g.drawString(txt, w - rm.stringWidth(txt) - 18, (float) (h / 2.0 + 4));

            if (serial) {
                g.setFont(Ui.sans(10));
                FontMetrics sm = g.getFontMetrics();
                String tag = "疑似串口";
                Ui.fill(g, w - rm.stringWidth(txt) - sm.stringWidth(tag) - 52, h / 2.0 - 9,
                        sm.stringWidth(tag) + 12, 18, 9,
                        new Color(Ui.ACCENT.getRed(), Ui.ACCENT.getGreen(), Ui.ACCENT.getBlue(), 30));
                g.setColor(Ui.ACCENT);
                g.drawString(tag, w - rm.stringWidth(txt) - sm.stringWidth(tag) - 46, (float) (h / 2.0 + 4));
            }
            g.dispose();
        }
    }
}
