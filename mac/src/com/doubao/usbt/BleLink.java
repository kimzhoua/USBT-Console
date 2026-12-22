package com.doubao.usbt;

import org.simplejavable.BluetoothUUID;
import org.simplejavable.Characteristic;
import org.simplejavable.Peripheral;
import org.simplejavable.Service;

import java.util.ArrayDeque;
import java.util.List;

/**
 * BLE 串口链路（SimpleJavaBLE / CoreBluetooth）。
 * 通道选择顺序与 Android 版一致：Nordic UART → 同服务内成对写/通知 → 分散各取第一个。
 */
public class BleLink implements Link {

    private static final BluetoothUUID NUS_SERVICE = new BluetoothUUID("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
    private static final BluetoothUUID NUS_WRITE = new BluetoothUUID("6E400002-B5A3-F393-E0A9-E50E24DCCA9E");
    private static final BluetoothUUID NUS_NOTIFY = new BluetoothUUID("6E400003-B5A3-F393-E0A9-E50E24DCCA9E");

    private final Peripheral peripheral;
    private final Listener listener;
    private final String displayName;

    private BluetoothUUID serviceUuid;
    private BluetoothUUID writeUuid;
    private BluetoothUUID notifyUuid;
    private boolean writeCommand;

    private final ArrayDeque<byte[]> queue = new ArrayDeque<byte[]>();
    private final Object queueLock = new Object();
    private Thread sender;
    private volatile boolean connected;
    private volatile boolean closed;
    private int mtu = 23;

    public BleLink(Peripheral peripheral, Listener listener) {
        this.peripheral = peripheral;
        this.listener = listener;
        this.displayName = describe(peripheral);
    }

    public String name() {
        return displayName;
    }

    public void connect() {
        new Thread(() -> {
            try {
                peripheral.connect();
                pickChannels();
                if (writeUuid == null || notifyUuid == null) {
                    state("error", "没找到可用的收发通道");
                    safeDisconnect();
                    return;
                }
                subscribe();
                mtu = peripheral.getMtu();
                if (mtu < 23) mtu = 23;
                startSender();
                state("connected", "通道就绪 · 写 " + shortId(writeUuid) + " / 收 " + shortId(notifyUuid));
            } catch (Throwable t) {
                state("error", "连接失败：" + t.getMessage());
                safeDisconnect();
            }
        }, "ble-connect").start();
    }

    // ---------------- 通道选择 ----------------

    private void pickChannels() {
        List<Service> services;
        try {
            services = peripheral.services();
        } catch (Throwable t) {
            return;
        }
        if (services == null) return;

        // 1) Nordic UART
        for (Service s : services) {
            if (!sameUuid(NUS_SERVICE, s.uuid())) continue;
            for (Characteristic c : s.characteristics()) {
                if (sameUuid(NUS_WRITE, c.uuid()) && (c.canWriteCommand() || c.canWriteRequest())) {
                    serviceUuid = new BluetoothUUID(s.uuid());
                    writeUuid = new BluetoothUUID(c.uuid());
                    writeCommand = c.canWriteCommand();
                }
                if (sameUuid(NUS_NOTIFY, c.uuid()) && (c.canNotify() || c.canIndicate())) {
                    serviceUuid = new BluetoothUUID(s.uuid());
                    notifyUuid = new BluetoothUUID(c.uuid());
                }
            }
        }
        if (writeUuid != null && notifyUuid != null) return;

        serviceUuid = null;
        writeUuid = null;
        notifyUuid = null;

        // 2) 同一条服务里既有写又有通知
        for (Service s : services) {
            Characteristic w = null;
            Characteristic n = null;
            for (Characteristic c : s.characteristics()) {
                if (w == null && (c.canWriteCommand() || c.canWriteRequest())) w = c;
                if (n == null && (c.canNotify() || c.canIndicate())) n = c;
            }
            if (w != null && n != null) {
                serviceUuid = new BluetoothUUID(s.uuid());
                writeUuid = new BluetoothUUID(w.uuid());
                writeCommand = w.canWriteCommand();
                notifyUuid = new BluetoothUUID(n.uuid());
                return;
            }
        }

        // 3) 分散在不同服务里，各取第一个
        for (Service s : services) {
            for (Characteristic c : s.characteristics()) {
                if (writeUuid == null && (c.canWriteCommand() || c.canWriteRequest())) {
                    serviceUuid = new BluetoothUUID(s.uuid());
                    writeUuid = new BluetoothUUID(c.uuid());
                    writeCommand = c.canWriteCommand();
                }
                if (notifyUuid == null && (c.canNotify() || c.canIndicate())) {
                    notifyUuid = new BluetoothUUID(c.uuid());
                }
            }
        }
    }

    private void subscribe() {
        try {
            peripheral.notify(serviceUuid, notifyUuid, data -> deliver(data));
        } catch (Throwable noNotify) {
            try {
                peripheral.indicate(serviceUuid, notifyUuid, data -> deliver(data));
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------- 发送队列 ----------------

    private void startSender() {
        sender = new Thread(() -> {
            while (!closed) {
                byte[] data;
                synchronized (queueLock) {
                    data = queue.poll();
                }
                if (data == null) {
                    sleep(30);
                    continue;
                }
                int chunk = Math.max(20, mtu - 3);
                int off = 0;
                while (off < data.length && !closed) {
                    int len = Math.min(chunk, data.length - off);
                    byte[] part = new byte[len];
                    System.arraycopy(data, off, part, 0, len);
                    writePart(part);
                    off += len;
                    sleep(30);
                }
            }
        }, "ble-sender");
        sender.start();
    }

    private void writePart(byte[] part) {
        try {
            if (writeCommand) peripheral.writeCommand(serviceUuid, writeUuid, part);
            else peripheral.writeRequest(serviceUuid, writeUuid, part);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void send(byte[] data) {
        if (data == null || data.length == 0 || closed) return;
        synchronized (queueLock) {
            queue.add(data);
        }
    }

    @Override
    public boolean isConnected() {
        return connected && !closed;
    }

    @Override
    public void close() {
        closed = true;
        safeDisconnect();
    }

    private void safeDisconnect() {
        try {
            if (writeUuid != null && notifyUuid != null) {
                try {
                    peripheral.unsubscribe(serviceUuid, notifyUuid);
                } catch (Throwable ignored) {
                }
            }
            if (peripheral.isConnected()) peripheral.disconnect();
        } catch (Throwable ignored) {
        }
        connected = false;
    }

    // ---------------- 事件 ----------------

    private void deliver(byte[] v) {
        if (v == null || v.length == 0) return;
        final byte[] copy = v.clone();
        listener.onData(copy);
    }

    private void state(String s, String detail) {
        connected = "connected".equals(s);
        listener.onState(s, detail);
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private static boolean sameUuid(BluetoothUUID a, String b) {
        return a.toString().equalsIgnoreCase(b);
    }

    private static String describe(Peripheral p) {
        try {
            String id = p.getIdentifier();
            String addr = p.getAddress() == null ? "" : p.getAddress().toString();
            if (id != null && !id.isEmpty() && !id.equals(addr)) return id;
            return addr != null && !addr.isEmpty() ? addr : "BLE 设备";
        } catch (Throwable t) {
            return "BLE 设备";
        }
    }

    static String shortId(BluetoothUUID u) {
        String s = u.toString().toUpperCase();
        return s.length() > 8 ? s.substring(4, 8) : s;
    }
}
