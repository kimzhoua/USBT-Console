package com.doubao.bleterm.usb;

import android.content.Context;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.doubao.bleterm.core.Link;

/**
 * USB 转串口：手机直接插 USB-TTL 适配器（OTG）。
 * 支持常用的四类芯片：
 * CDC-ACM（标准类，ESP32/STM32 等自带 USB 口）、CH340/CH341、CP210x、FT232。
 */
public class UsbSerialLink implements Link {

    public static final int KIND_NONE = 0;
    public static final int KIND_CDC = 1;
    public static final int KIND_CH34X = 2;
    public static final int KIND_CP210X = 3;
    public static final int KIND_FTDI = 4;

    public static final int[] BAUDS = {9600, 19200, 38400, 57600, 115200, 230400, 460800, 921600};

    private final Context ctx;
    private final UsbDevice dev;
    private final int baud;
    private final Listener listener;

    private UsbDeviceConnection conn;
    private UsbEndpoint epIn;
    private UsbEndpoint epOut;
    private int kind = KIND_NONE;
    private int iface;                  // 用作 vendor 请求的 index
    private final java.util.List<UsbInterface> claimed = new java.util.ArrayList<UsbInterface>();

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean connected;
    private volatile boolean closed;
    private Thread reader;
    /** 发送串行化用；读取绝不能等这把锁，否则芯片 32 字节缓冲会溢出丢字节 */
    private final Object outLock = new Object();

    public UsbSerialLink(Context c, UsbDevice d, int baud, Listener l) {
        this.ctx = c.getApplicationContext();
        this.dev = d;
        this.baud = baud;
        this.listener = l;
        this.kind = kindOf(d);
        this.iface = 0;
    }

    // ---------------- 芯片识别 ----------------

    public static int kindOf(UsbDevice d) {
        if (d == null) return KIND_NONE;
        int vid = d.getVendorId();
        if (vid == 0x1A86) return KIND_CH34X;      // CH340 / CH341
        if (vid == 0x10C4) return KIND_CP210X;     // CP2102 / CP2104 / CP2105
        if (vid == 0x0403) return KIND_FTDI;       // FT232 / FT230X
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface it = d.getInterface(i);
            if (it.getInterfaceClass() == UsbConstants.USB_CLASS_COMM) return KIND_CDC;
            if (it.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) return KIND_CDC;
        }
        return KIND_NONE;
    }

    public static String chipName(UsbDevice d) {
        switch (kindOf(d)) {
            case KIND_CH34X:
                return d.getProductId() == 0x5523 ? "CH341" : "CH340";
            case KIND_CP210X:
                return "CP210x";
            case KIND_FTDI:
                return "FT232";
            case KIND_CDC:
                return "CDC-ACM";
            default:
                return "USB 串口";
        }
    }

    public static String keyOf(UsbDevice d) {
        if (d == null) return "";
        return "usb:" + d.getVendorId() + ":" + d.getProductId();
    }

    public static UsbDevice find(UsbManager m, String key) {
        if (m == null || key == null) return null;
        for (UsbDevice d : m.getDeviceList().values()) {
            if (key.equals(keyOf(d))) return d;
        }
        return null;
    }

    // ---------------- Link ----------------

    @Override
    public String title() {
        return chipName(dev);
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public int baud() {
        return baud;
    }

    public void connect() {
        postState("connecting", "正在打开 " + chipName(dev) + " · " + baud + " …");
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    open();
                } catch (Throwable e) {
                    close();
                    postState("error", "打开失败：" + msg(e));
                }
            }
        }, "usb-serial-open");
        t.setDaemon(true);
        t.start();
    }

    private String msg(Throwable e) {
        String s = e.getMessage();
        return s == null || s.length() == 0 ? e.getClass().getSimpleName() : s;
    }

    private void open() throws Exception {
        UsbManager um = (UsbManager) ctx.getSystemService(Context.USB_SERVICE);
        if (um == null) throw new Exception("系统没有 USB 服务");
        if (!um.hasPermission(dev)) throw new Exception("没有 USB 访问权限");
        conn = um.openDevice(dev);
        if (conn == null) throw new Exception("打不开设备（可能被系统占用）");

        switch (kind) {
            case KIND_CH34X:
                openCh34x();
                break;
            case KIND_CP210X:
                openCp210x();
                break;
            case KIND_FTDI:
                openFtdi();
                break;
            default:
                openCdc();
                break;
        }
        connected = true;
        postState("connected", chipName(dev) + " 已连接 · " + baud);
        startReader();
    }

    private void postData(final byte[] d) {
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onData(d);
            }
        });
    }

    private void postState(final String s, final String detail) {
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onState(s, detail);
            }
        });
    }

    private void claim(UsbInterface it) throws Exception {
        if (it == null) return;
        if (!conn.claimInterface(it, true)) throw new Exception("占用接口失败 #" + it.getId());
        claimed.add(it);
    }

    private static UsbEndpoint pick(UsbInterface it, boolean in) {
        for (int i = 0; i < it.getEndpointCount(); i++) {
            UsbEndpoint e = it.getEndpoint(i);
            if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK
                    && e.getDirection() == (in ? UsbConstants.USB_DIR_IN : UsbConstants.USB_DIR_OUT)) {
                return e;
            }
        }
        return null;
    }

    // ---- CDC-ACM ----
    private void openCdc() throws Exception {
        UsbInterface ctrl = null;
        UsbInterface data = null;
        for (int i = 0; i < dev.getInterfaceCount(); i++) {
            UsbInterface it = dev.getInterface(i);
            if (ctrl == null && it.getInterfaceClass() == UsbConstants.USB_CLASS_COMM
                    && it.getInterfaceSubclass() == 2) {
                ctrl = it;
            }
            if (data == null && it.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) {
                data = it;
            }
        }
        if (data == null) {                       // 单接口的精简 ACM
            data = dev.getInterface(0);
            ctrl = null;
        }
        if (ctrl != null) {
            claim(ctrl);
            iface = ctrl.getId();
        }
        claim(data);
        epIn = pick(data, true);
        epOut = pick(data, false);
        if (epIn == null || epOut == null) throw new Exception("这个设备没有串口端点");
        if (ctrl == null) iface = data.getId();

        byte[] line = new byte[]{
                (byte) (baud & 0xff), (byte) ((baud >> 8) & 0xff),
                (byte) ((baud >> 16) & 0xff), (byte) ((baud >> 24) & 0xff),
                0, 0, 8};
        if (conn.controlTransfer(0x21, 0x20, 0, iface, line, line.length, 3000) < 0) {
            throw new Exception("设置波特率失败");
        }
        conn.controlTransfer(0x21, 0x22, 0x03, iface, null, 0, 3000);   // DTR + RTS
    }

    // ---- CH340 / CH341 ----
    private void openCh34x() throws Exception {
        for (int i = 0; i < dev.getInterfaceCount(); i++) claim(dev.getInterface(i));
        UsbInterface data = dev.getInterface(dev.getInterfaceCount() - 1);
        epIn = pick(data, true);
        epOut = pick(data, false);
        if (epIn == null || epOut == null) throw new Exception("这个设备没有串口端点");

        chInit();
        chBaud(baud);
        chBaud(baud);
        chLines(true, true);
    }

    private int chOut(int req, int val, int idx) {
        return conn.controlTransfer(UsbConstants.USB_TYPE_VENDOR | UsbConstants.USB_DIR_OUT,
                req, val, idx, null, 0, 3000);
    }

    private int chIn(int req, int val, int idx, byte[] buf) {
        return conn.controlTransfer(UsbConstants.USB_TYPE_VENDOR | UsbConstants.USB_DIR_IN,
                req, val, idx, buf, buf.length, 3000);
    }

    private void chCheck(String what, int req, int val) throws Exception {
        byte[] b = new byte[2];
        int n = chIn(req, val, 0, b);
        if (n < 0) throw new Exception("CH34x 初始化失败（" + what + "）");
    }

    private void chInit() throws Exception {
        chCheck("init1", 0x5f, 0);
        chOut(0xa1, 0, 0);
        chBaud(9600);
        chCheck("init4", 0x95, 0x2518);
        chOut(0x9a, 0x2518, 0xC3);         // 8 数据位 + 收 + 发
        chCheck("init6", 0x95, 0x0706);
        chOut(0xa1, 0x501f, 0xd90a);
        chBaud(9600);
        chLines(true, true);
        chCheck("init10", 0x95, 0x0706);
    }

    private void chBaud(int rate) throws Exception {
        long factor;
        long divisor;
        if (rate == 921600) {
            divisor = 7;
            factor = 0xf300;
        } else if (rate == 307200) {
            divisor = 7;
            factor = 0xd900;
        } else {
            factor = 1532620800L / rate;
            divisor = 3;
            while (factor > 0xfff0 && divisor > 0) {
                factor >>= 3;
                divisor--;
            }
            if (factor > 0xfff0) throw new Exception("CH34x 不支持 " + rate);
            factor = 0x10000 - factor;
        }
        divisor |= 0x0080;
        int v1 = (int) ((factor & 0xff00) | divisor);
        int v2 = (int) (factor & 0xff);
        if (chOut(0x9a, 0x1312, v1) < 0) throw new Exception("设置波特率失败");
        if (chOut(0x9a, 0x0f2c, v2) < 0) throw new Exception("设置波特率失败");
    }

    private void chLines(boolean dtr, boolean rts) {
        int mask = (dtr ? 0x20 : 0) | (rts ? 0x40 : 0);
        chOut(0xa4, ~mask, 0);
    }

    // ---- CP210x ----
    private void openCp210x() throws Exception {
        UsbInterface data = dev.getInterface(0);
        claim(data);
        iface = data.getId();
        epIn = pick(data, true);
        epOut = pick(data, false);
        if (epIn == null || epOut == null) throw new Exception("这个设备没有串口端点");

        cpOut(0x00, 0x0001);                       // 打开 UART
        cpOut(0x07, 0x0303);                       // DTR + RTS
        byte[] b = new byte[]{(byte) (baud & 0xff), (byte) ((baud >> 8) & 0xff),
                (byte) ((baud >> 16) & 0xff), (byte) ((baud >> 24) & 0xff)};
        int r = conn.controlTransfer(0x41, 0x1E, 0, iface, b, 4, 3000);
        if (r < 0) throw new Exception("设置波特率失败");
        cpOut(0x03, 0x0800);                       // 8 数据位、无校验、1 停止位
    }

    private void cpOut(int req, int val) {
        conn.controlTransfer(0x41, req, val, iface, null, 0, 3000);
    }

    // ---- FTDI ----
    private boolean ftdiWithPort;

    private void openFtdi() throws Exception {
        UsbInterface data = dev.getInterface(0);
        claim(data);
        if (data.getEndpointCount() < 2) throw new Exception("这个设备没有串口端点");
        epIn = data.getEndpoint(0);
        epOut = data.getEndpoint(1);
        iface = data.getId() + 1;

        conn.controlTransfer(0x40, 0, 0, iface, null, 0, 3000);      // 复位
        conn.controlTransfer(0x40, 1, 0x0303, iface, null, 0, 3000); // DTR + RTS

        if (Build.VERSION.SDK_INT >= 21) {
            byte[] desc = conn.getRawDescriptors();
            if (desc != null && desc.length > 13) {
                int type = desc[13] & 0xff;
                ftdiWithPort = type >= 7 || type == 5 || dev.getInterfaceCount() > 1;
            }
        }
        ftdiBaud(baud);
        conn.controlTransfer(0x40, 4, 0x0008, iface, null, 0, 3000);  // 8 数据位 + 1 停止位
    }

    private void ftdiBaud(int rate) throws Exception {
        int divisor, sub, value, index = 0, effective;
        if (rate > 3500000) throw new Exception("FT232 波特率过高");
        if (rate >= 2500000) {
            divisor = 0;
            sub = 0;
            effective = 3000000;
        } else if (rate >= 1750000) {
            divisor = 1;
            sub = 0;
            effective = 2000000;
        } else {
            divisor = (24000000 << 1) / rate;
            divisor = (divisor + 1) >> 1;
            sub = divisor & 0x07;
            divisor >>= 3;
            if (divisor > 0x3fff) throw new Exception("FT232 波特率过低");
            effective = (24000000 << 1) / ((divisor << 3) + sub);
            effective = (effective + 1) >> 1;
        }
        if (Math.abs(1.0 - (effective / (double) rate)) >= 0.031) {
            throw new Exception("FT232 无法精确输出 " + rate);
        }
        value = divisor;
        switch (sub) {
            case 0: break;
            case 4: value |= 0x4000; break;
            case 2: value |= 0x8000; break;
            case 1: value |= 0xc000; break;
            case 3: value |= 0x0000; index |= 1; break;
            case 5: value |= 0x4000; index |= 1; break;
            case 6: value |= 0x8000; index |= 1; break;
            default: value |= 0xc000; index |= 1; break;
        }
        if (ftdiWithPort) {
            index <<= 8;
            index |= (iface & 0xff);
        }
        int r = conn.controlTransfer(0x40, 3, value, index, null, 0, 3000);
        if (r != 0) throw new Exception("设置波特率失败");
    }

    // ---------------- 收发 ----------------

    private void startReader() {
        reader = new Thread(new Runnable() {
            @Override
            public void run() {
                int pkt = epIn.getMaxPacketSize();
                if (pkt <= 0) pkt = 32;
                // 一次只申请一包的量（CH340 是 32 字节）。
                // 以前一次要 8192 字节：9600 波特下要 8 秒才凑满，超时（URB 被取消）时
                // 内核里已经收到的半截数据会被整段丢弃 —— 屏幕和日志同时缺那一段字就是这么来的。
                final int rd = pkt > 64 ? 64 : pkt;
                byte[] buf = new byte[rd];
                java.io.ByteArrayOutputStream acc = new java.io.ByteArrayOutputStream(2048);
                long lastPost = 0;
                int errs = 0;
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
                } catch (Throwable ignore) {
                }
                while (!closed) {
                    int n;
                    try {
                        n = conn.bulkTransfer(epIn, buf, rd, 250);
                        errs = 0;
                    } catch (Throwable e) {
                        if (closed) break;
                        errs++;
                        if (errs == 1) postState("error", "USB 读取异常，正在重试：" + msg(e));
                        if (errs > 200) break;
                        try {
                            Thread.sleep(20);
                        } catch (InterruptedException ie) {
                            break;
                        }
                        continue;
                    }
                    if (n > 0) {
                        if (kind == KIND_FTDI && n > 2) n = ftdiFilter(buf, n, pkt);
                        if (n > 0) acc.write(buf, 0, n);
                    }
                    // 攒一小把再交给界面，减少主线程重绘次数
                    long now = SystemClock.uptimeMillis();
                    int size = acc.size();
                    if (size > 0 && (n <= 0 || size >= 512 || now - lastPost >= 15)) {
                        byte[] outd = acc.toByteArray();
                        acc.reset();
                        lastPost = now;
                        postData(outd);
                    }
                }
                if (acc.size() > 0) postData(acc.toByteArray());
                if (!closed) {
                    connected = false;
                    postState("disconnected", "USB 连接已断开");
                }
            }
        }, "usb-serial-read");
        reader.setDaemon(true);
        reader.start();
    }

    /** FTDI 每个 64 字节包前面带 2 字节状态头，去掉它 */
    private int ftdiFilter(byte[] b, int total, int pkt) {
        if (pkt <= 2) return total;
        int dst = 0;
        for (int src = 0; src < total; src += pkt) {
            int len = Math.min(src + pkt, total) - (src + 2);
            if (len <= 0) break;
            System.arraycopy(b, src + 2, b, dst, len);
            dst += len;
        }
        return dst;
    }

    @Override
    public boolean send(byte[] data) {
        if (!connected || conn == null || epOut == null || data == null || data.length == 0) return false;
        int pkt = Math.max(16, epOut.getMaxPacketSize());
        int off = 0;
        while (off < data.length && !closed) {
            int len = Math.min(pkt, data.length - off);
            byte[] part = new byte[len];
            System.arraycopy(data, off, part, 0, len);
            int n = 0;
            // bulkTransfer 偶尔会莫名 -1（超时/USB 忙），原来一次失败这一包就永久丢了，
            // 屏幕上却已经删过字；这里重试几次，实在发不出去再报错让上层别假删
            for (int attempt = 0; attempt < 3; attempt++) {
                synchronized (outLock) {
                    n = conn.bulkTransfer(epOut, part, len, 800);
                }
                if (n > 0) break;
                try { Thread.sleep(20); } catch (InterruptedException ignored) { }
                if (closed) return false;
            }
            if (n <= 0) {
                postState("error", "USB 发送失败，请检查线缆");
                return false;
            }
            off += len;
        }
        return true;
    }

    @Override
    public void close() {
        closed = true;
        connected = false;
        // 先把读线程停干净，再关连接：两个读线程同时读同一个设备会互相抢包，抢不到的包就没了
        Thread t = reader;
        reader = null;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(400);
            } catch (Throwable ignore) {
            }
        }
        try {
            if (conn != null) {
                for (UsbInterface it : claimed) {
                    try {
                        conn.releaseInterface(it);
                    } catch (Throwable ignore) {
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        try {
            if (conn != null) conn.close();
        } catch (Throwable ignore) {
        }
        conn = null;
        claimed.clear();
    }

    /** 列出当前插着的、认识的串口设备 */
    public static java.util.List<UsbDevice> devices(Context c) {
        java.util.List<UsbDevice> out = new java.util.ArrayList<UsbDevice>();
        UsbManager um = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        if (um == null) return out;
        for (UsbDevice d : um.getDeviceList().values()) {
            if (kindOf(d) != KIND_NONE) out.add(d);
        }
        return out;
    }
}
