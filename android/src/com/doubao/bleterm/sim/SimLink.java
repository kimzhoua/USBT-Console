package com.doubao.bleterm.sim;

import android.os.Handler;
import android.os.Looper;

import com.doubao.bleterm.core.Link;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 {@link DeviceSim} 包装成一条普通链路，终端页完全不知道自己在跟假设备说话。
 * 特意加了“慢一点 + 碎片化地吐字节”，跟串口一样一段一段到，翻页和 ANSI 才测得出问题。
 */
public final class SimLink implements Link {

    private final DeviceSim dev;
    private final Link.Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean connected;
    private boolean closed;
    /** 待吐的字节片 */
    private final List<byte[]> queue = new ArrayList<byte[]>();
    private boolean draining;

    public SimLink(String vendor, String model, Link.Listener l) {
        this.dev = new DeviceSim(vendor, model);
        this.listener = l;
    }

    public DeviceSim device() {
        return dev;
    }

    @Override
    public String title() {
        return dev.title();
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public void connect() {
        closed = false;
        if (listener != null) listener.onState("connecting", "正在等虚拟设备上电…");
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (closed) return;
                connected = true;
                if (listener != null) listener.onState("connected", "虚拟设备已就绪");
                dev.attach(new DeviceSim.Sink() {
                    @Override
                    public void write(byte[] data) {
                        enqueue(data);
                    }
                });
            }
        }, 260);
    }

    /** 切碎后按 8~22ms 一片地吐，模拟串口那点延迟 */
    private void enqueue(byte[] data) {
        if (data == null || data.length == 0) return;
        synchronized (queue) {
            int at = 0;
            while (at < data.length) {
                int n = Math.min(data.length - at, 18 + (at * 7) % 60);
                byte[] part = new byte[n];
                System.arraycopy(data, at, part, 0, n);
                queue.add(part);
                at += n;
            }
        }
        drain();
    }

    private void drain() {
        if (draining) return;
        draining = true;
        ui.post(new Runnable() {
            @Override
            public void run() {
                byte[] part = null;
                synchronized (queue) {
                    if (!queue.isEmpty()) part = queue.remove(0);
                }
                if (part == null) {
                    draining = false;
                    return;
                }
                if (connected && listener != null) listener.onData(part);
                boolean more;
                synchronized (queue) {
                    more = !queue.isEmpty();
                }
                if (more) ui.postDelayed(this, 8);
            }
        });
    }

    @Override
    public boolean send(byte[] data) {
        if (!connected || closed || data == null) return false;
        final byte[] copy = data.clone();
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (connected) dev.feed(copy);
            }
        });
        return true;
    }

    @Override
    public void close() {
        closed = true;
        connected = false;
        synchronized (queue) {
            queue.clear();
        }
        if (listener != null) listener.onState("disconnected", "虚拟设备已断开");
    }
}
