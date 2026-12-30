package com.doubao.bleterm.ble;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.doubao.bleterm.core.Link;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

/**
 * BLE 串口链路。优先按 Nordic UART（6E400001…）找收发通道，
 * 找不到就让用户手动指定，覆盖各种非标适配器。
 */
public class BleLink extends BluetoothGattCallback implements Link {

    public static final UUID NUS_SERVICE = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID NUS_WRITE = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID NUS_NOTIFY = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E");
    public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");

    private final Context ctx;
    private final BluetoothDevice device;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<byte[]> queue = new ArrayDeque<byte[]>();

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private BluetoothGattCharacteristic notifyChar;
    private UUID wantService, wantWrite, wantNotify;

    private volatile boolean connected;
    private volatile boolean closed;
    private boolean writing;
    private boolean ready;
    private int mtu = 23;
    private int retry = 0;

    public BleLink(Context ctx, BluetoothDevice device, Listener l) {
        this.ctx = ctx.getApplicationContext();
        this.device = device;
        this.listener = l;
    }

    public void useChannels(UUID service, UUID write, UUID notify) {
        this.wantService = service;
        this.wantWrite = write;
        this.wantNotify = notify;
        this.retry = 0;
        closeGatt();
        connect();
    }

    public BluetoothDevice device() {
        return device;
    }

    public void connect() {
        if (closed) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                state("connecting", "正在连接 " + name());
            }
        });
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                gatt = device.connectGatt(ctx, false, this, BluetoothDevice.TRANSPORT_LE);
            } else {
                gatt = device.connectGatt(ctx, false, this);
            }
        } catch (Throwable e) {
            state("error", "连接失败：" + e.getMessage());
        }
    }

    private String name() {
        try {
            String n = device.getName();
            return n == null || n.isEmpty() ? device.getAddress() : n;
        } catch (Throwable e) {
            return device.getAddress();
        }
    }

    @Override
    public String title() {
        return name();
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public boolean send(byte[] data) {
        if (data == null || data.length == 0) return false;
        if (closed) return false;
        // 还没就绪也先收下排队，通道一好就按顺序吐出去
        synchronized (queue) {
            queue.add(data);
        }
        pump();
        return true;
    }

    private void pump() {
        if (!connected) return;
        synchronized (queue) {
            if (writing || queue.isEmpty()) return;
            byte[] d = queue.peek();
            if (d == null || writeChar == null) return;
            writing = true;
            int chunk = Math.max(20, mtu - 3);
            byte[] part = d;
            if (d.length > chunk) {
                part = new byte[chunk];
                System.arraycopy(d, 0, part, 0, chunk);
            }
            try {
                writeChar.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                writeChar.setValue(part);
                boolean ok = gatt != null && gatt.writeCharacteristic(writeChar);
                if (!ok) {
                    writing = false;
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            pump();
                        }
                    }, 60);
                    return;
                }
            } catch (Throwable e) {
                writing = false;
                return;
            }
            byte[] remain = null;
            if (d.length > chunk) {
                remain = new byte[d.length - chunk];
                System.arraycopy(d, chunk, remain, 0, remain.length);
            }
            synchronized (queue) {
                queue.poll();
                if (remain != null) queue.addFirst(remain);
            }
            // 无应答写：靠短延迟节流
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    writing = false;
                    pump();
                }
            }, 30);
        }
    }

    @Override
    public void close() {
        closed = true;
        closeGatt();
    }

    private void closeGatt() {
        connected = false;
        ready = false;
        writeChar = null;
        notifyChar = null;
        try {
            if (gatt != null) gatt.close();
        } catch (Throwable ignored) {
        }
        gatt = null;
    }

    private void state(final String s, final String detail) {
        connected = "connected".equals(s);
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onState(s, detail);
            }
        });
    }

    @Override
    public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
        if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED) {
            retry = 0;
            state("connecting", "已连上，正在发现服务…");
            try {
                g.discoverServices();
            } catch (Throwable e) {
                state("error", "发现服务失败：" + e.getMessage());
            }
        } else {
            closeGatt();
            if (closed) {
                state("disconnected", "已断开");
                return;
            }
            state("disconnected", "连接断开");
            if (retry < 8 && !closed) {
                retry++;
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!closed) connect();
                    }
                }, 1200);
            }
        }
    }

    @Override
    public void onServicesDiscovered(BluetoothGatt g, int status) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            state("error", "服务发现失败 status=" + status);
            return;
        }
        pickChannels(g);
        if (writeChar == null || notifyChar == null) {
            state("error", "没找到可用的收发通道，请在菜单里手动选择特征值");
            return;
        }
        enableNotify(g);
        // CCCD 写完再算就绪；个别模块不回 onDescriptorWrite，800ms 兜底
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                markReady();
            }
        }, 800);
    }

    private void pickChannels(BluetoothGatt g) {
        List<BluetoothGattService> services = g.getServices();
        if (services == null) return;

        if (wantWrite != null && wantNotify != null) {
            for (BluetoothGattService s : services) {
                if (wantService != null && !s.getUuid().equals(wantService)) continue;
                for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                    if (c.getUuid().equals(wantWrite)) writeChar = c;
                    if (c.getUuid().equals(wantNotify)) notifyChar = c;
                }
            }
            if (writeChar != null && notifyChar != null) return;
        }

        // 1) Nordic UART
        BluetoothGattService nus = g.getService(NUS_SERVICE);
        if (nus != null) {
            BluetoothGattCharacteristic w = nus.getCharacteristic(NUS_WRITE);
            BluetoothGattCharacteristic n = nus.getCharacteristic(NUS_NOTIFY);
            if (w != null && n != null) {
                writeChar = w;
                notifyChar = n;
                return;
            }
        }
        // 2) 同一条服务里既能有写又能有通知
        for (BluetoothGattService s : services) {
            BluetoothGattCharacteristic w = null, n = null;
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                if (w == null && ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                        || (p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)) w = c;
                if (n == null && ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        || (p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)) n = c;
            }
            if (w != null && n != null) {
                writeChar = w;
                notifyChar = n;
                return;
            }
        }
        // 3) 分散在不同服务里，各取第一个
        for (BluetoothGattService s : services) {
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                if (writeChar == null && ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                        || (p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)) writeChar = c;
                if (notifyChar == null && ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        || (p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)) notifyChar = c;
            }
        }
    }

    private void enableNotify(BluetoothGatt g) {
        try {
            g.setCharacteristicNotification(notifyChar, true);
            BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
            if (d != null) {
                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                g.writeDescriptor(d);
            }
        } catch (Throwable ignored) {
        }
    }

    private void markReady() {
        if (ready || closed) return;
        if (writeChar == null || notifyChar == null) return;
        ready = true;
        try {
            if (gatt != null) gatt.requestMtu(247);
        } catch (Throwable ignored) {
        }
        state("connected", "通道就绪 · 写 " + shortId(writeChar.getUuid()) + " / 收 " + shortId(notifyChar.getUuid()));
        pump();                                  // 连接期间排进来的字节（比如退格）现在补发
    
    }

    @Override
    public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
        markReady();
    }

    @Override
    public void onMtuChanged(BluetoothGatt g, int m, int status) {
        if (status == BluetoothGatt.GATT_SUCCESS) mtu = m;
    }

    @Override
    public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
        writing = false;
        pump();
    }

    @Override
    public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        byte[] v = c.getValue();
        if (v != null && v.length > 0) deliver(v);
    }

    private void deliver(final byte[] v) {
        final byte[] copy = v.clone();
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onData(copy);
            }
        });
    }

    /** 给界面用：当前可选的收发候选 */
    public BluetoothGattService[] services() {
        if (gatt == null) return new BluetoothGattService[0];
        List<BluetoothGattService> s = gatt.getServices();
        return s == null ? new BluetoothGattService[0] : s.toArray(new BluetoothGattService[0]);
    }

    public static String shortId(UUID u) {
        String s = u.toString().toUpperCase();
        return s.length() > 8 ? s.substring(4, 8) : s;
    }
}
