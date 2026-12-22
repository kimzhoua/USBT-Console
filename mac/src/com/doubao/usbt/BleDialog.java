package com.doubao.usbt;

import org.simplejavable.Adapter;
import org.simplejavable.Peripheral;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** BLE 设备面板：扫描周边设备，选择后接入主窗口链路。 */
public class BleDialog extends JDialog {

    private final Main main;
    private Adapter adapter;
    private final DefaultListModel<Peripheral> model = new DefaultListModel<Peripheral>();
    private JList<Peripheral> list;
    private JLabel status;
    private JButton scanBtn;
    private final Set<String> seen = new HashSet<String>();

    public BleDialog(Main main) {
        super(main, "BLE 设备", false);
        this.main = main;
        setSize(620, 500);
        setLocationRelativeTo(main);
        Ui.styleDialog(this);
        build();
        initAdapter();
    }

    private void build() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(Ui.BG);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        top.setBackground(Ui.BG);
        scanBtn = Ui.accentButton("开始扫描");
        scanBtn.addActionListener(e -> toggleScan());
        JButton connect = Ui.button("连接", Ui.ACCENT);
        connect.addActionListener(e -> connectSelected());
        status = Ui.label("准备中…", 13, Ui.SUB);
        top.add(scanBtn);
        top.add(connect);
        top.add(status);
        root.add(top, BorderLayout.NORTH);

        list = new JList<>(model);
        list.setBackground(Ui.CARD);
        list.setForeground(Ui.TEXT);
        list.setSelectionBackground(Ui.ACCENT_SOFT);
        list.setSelectionForeground(Ui.TEXT);
        list.setCellRenderer(new Renderer());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) connectSelected();
            }
        });
        root.add(new JScrollPane(list), BorderLayout.CENTER);

        JLabel hint = Ui.label("双击设备直接连接；通道优先按 Nordic UART 识别", 11, Ui.SUB);
        root.add(hint, BorderLayout.SOUTH);
        setContentPane(root);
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
        status.setText("扫描中… 共 " + model.getSize() + " 台");
    }

    private void connectSelected() {
        Peripheral p = list.getSelectedValue();
        if (p == null) {
            JOptionPane.showMessageDialog(this, "先选择一台设备", "提示", JOptionPane.INFORMATION_MESSAGE);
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

    private static class Renderer extends JLabel implements ListCellRenderer<Peripheral> {
        Renderer() {
            setOpaque(true);
            setBorder(new EmptyBorder(6, 10, 6, 10));
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Peripheral> l, Peripheral p,
                                                      int index, boolean sel, boolean focus) {
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            String id = p.getIdentifier();
            String name = (id != null && !id.isEmpty() && !id.equals(addr)) ? id : addr;
            setText(name + "   [" + addr + "]   RSSI " + p.getRssi());
            setForeground(sel ? Ui.TEXT : Ui.TEXT);
            setBackground(sel ? Ui.ACCENT_SOFT : Ui.CARD);
            return this;
        }
    }
}
