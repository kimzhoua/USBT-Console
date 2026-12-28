package com.doubao.usbt;

import com.doubao.usbt.ui.*;

import org.simplejavable.Adapter;
import org.simplejavable.Peripheral;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** BLE 设备：扫描周边设备，选中后接入主窗口链路。 */
public class BleDialog extends Sheet {

    private final Main main;
    private Adapter adapter;
    private final DefaultListModel<Peripheral> model = new DefaultListModel<Peripheral>();
    private JList<Peripheral> list;
    private JLabel status;
    private Btn scanBtn;
    private JLabel emptyLabel;
    private final Set<String> seen = new HashSet<String>();

    public BleDialog(Main main) {
        super(main, "BLE 设备", "扫描附近低功耗蓝牙设备，双击直接连接", 660, 580);
        this.main = main;
        setBody(body());
        JPanel f = footer();
        footerLeft().add(hint("通道优先按 Nordic UART 识别，找不到则自动挑成对的写 / 通知特征值"));
        Btn close = new Btn("关闭", Btn.Variant.GHOST).height(34).padX(20);
        close.addActionListener(e -> dispose());
        f.add(close);
        initAdapter();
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

        Card bar = new Card(new BorderLayout()).radius(11);
        bar.setBorder(new EmptyBorder(8, 12, 8, 12));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        scanBtn = new Btn("开始扫描", Icons.Kind.SEARCH, Btn.Variant.PRIMARY).height(34).padX(14);
        scanBtn.addActionListener(e -> toggleScan());
        Btn connect = new Btn("连接", Icons.Kind.BT, Btn.Variant.SOFT).height(34).padX(14);
        connect.addActionListener(e -> connectSelected());
        left.add(scanBtn);
        left.add(connect);
        bar.add(left, BorderLayout.WEST);

        status = new JLabel("准备中…");
        status.setFont(Ui.sans(12));
        status.setForeground(Ui.SUB);
        status.setHorizontalAlignment(SwingConstants.RIGHT);
        bar.add(status, BorderLayout.EAST);
        body.add(bar, BorderLayout.NORTH);

        Card card = new Card(new BorderLayout()).radius(11);
        list = new JList<>(model);
        Ui.styleList(list);
        list.setFixedCellHeight(54);
        list.setCellRenderer(new DeviceRenderer());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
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
        body.add(card, BorderLayout.CENTER);
        return body;
    }

    private void initAdapter() {
        try {
            List<Adapter> adapters = Adapter.getAdapters();
            if (adapters == null || adapters.isEmpty()) {
                status.setText("本机没有可用的蓝牙适配器");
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

    private void refresh() {
        if (adapter == null) return;
        List<Peripheral> results = adapter.scanGetResults();
        model.clear();
        seen.clear();
        if (results != null) {
            for (Peripheral p : results) {
                String key = p.getIdentifier() + "|" + p.getAddress();
                if (seen.add(key)) model.addElement(p);
            }
        }
        emptyLabel.setVisible(model.isEmpty());
        status.setText("扫描中… 共 " + model.getSize() + " 台");
    }

    private void connectSelected() {
        Peripheral p = list.getSelectedValue();
        if (p == null) {
            Toast.show(this, "先选择一台设备");
            return;
        }
        if (main.connected()) main.detachLink();
        Link.Listener listener = new Link.Listener() {
            @Override
            public void onData(byte[] data) {
                main.onRx(data);
            }

            @Override
            public void onState(String state, String detail) {
                main.onLinkState(state, detail);
            }
        };
        BleLink link = new BleLink(p, listener);
        main.attachLink(link, link.name());
        link.connect();
        dispose();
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

    /** 设备行：名称 + 地址 + 右侧信号强度。 */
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

            g.setFont(Ui.sans(13));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(selected ? Ui.TEXT : Ui.TEXT);
            g.drawString(Ui.ellipsize(name, fm, w - 150), 34, 24);

            g.setFont(Ui.mono(11));
            g.setColor(Ui.FAINT);
            g.drawString(addr, 34, 40);

            Icons.draw(g, Icons.Kind.BT, 14, h / 2.0 - 8, 16, selected ? Ui.ACCENT : new Color(0x51607A));

            int rssi = p.getRssi();
            String txt = rssi + " dBm";
            Color c = rssi > -60 ? Ui.OK : (rssi > -80 ? Ui.WARN : Ui.FAINT);
            g.setFont(Ui.mono(11));
            FontMetrics rm = g.getFontMetrics();
            Ui.fill(g, w - rm.stringWidth(txt) - 26, h / 2.0 - 9, rm.stringWidth(txt) + 16, 18, 9,
                    new Color(c.getRed(), c.getGreen(), c.getBlue(), 28));
            g.setColor(c);
            g.drawString(txt, w - rm.stringWidth(txt) - 18, (float) (h / 2.0 + 4));
            g.dispose();
        }
    }
}
