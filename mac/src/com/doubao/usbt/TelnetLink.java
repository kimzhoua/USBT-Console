package com.doubao.usbt;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/**
 * Telnet 链路：普通 TCP Socket，按 Link 接口对接终端。
 * 协商项（IAC）本地一律拒绝，不让远端开启回显 / 窗口大小等选项，避免多出乱码。
 */
public class TelnetLink implements Link {

    private static final int IAC = 255, DONT = 254, DO = 253, WONT = 252, WILL = 251, SB = 250, SE = 240;

    private final String host;
    private final int port;
    private final Listener listener;
    private Socket socket;
    private OutputStream out;
    private volatile boolean open;
    private Thread reader;

    public TelnetLink(String host, int port, Listener listener) {
        this.host = host;
        this.port = port;
        this.listener = listener;
    }

    public void connect() throws Exception {
        socket = new Socket(host, port);
        socket.setTcpNoDelay(true);
        out = socket.getOutputStream();
        open = true;
        reader = new Thread(this::readLoop, "telnet-rx");
        reader.start();
        listener.onState("connected", describe());
    }

    public String describe() {
        return host + ":" + port;
    }

    private void readLoop() {
        try {
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while (open && (n = in.read(buf)) > 0) {
                byte[] data = new byte[n];
                System.arraycopy(buf, 0, data, 0, n);
                byte[] clean = negotiate(data);
                if (clean.length > 0) listener.onData(clean);
            }
        } catch (Throwable t) {
            if (open) listener.onState("error", String.valueOf(t.getMessage()));
        } finally {
            open = false;
            listener.onState("released", describe() + " 已断开");
        }
    }

    /** 剥掉 IAC 协商序列，并按规则回一个拒绝应答。返回给终端的纯数据。 */
    private byte[] negotiate(byte[] data) {
        java.io.ByteArrayOutputStream keep = new java.io.ByteArrayOutputStream();
        int i = 0;
        while (i < data.length) {
            int b = data[i] & 0xFF;
            if (b != IAC) { keep.write(b); i++; continue; }
            if (i + 2 >= data.length) break;
            int cmd = data[i + 1] & 0xFF;
            int opt = data[i + 2] & 0xFF;
            if (cmd == SB) {                       // 子选项，跳到 SE
                int j = i + 3;
                while (j + 1 < data.length && !(data[j] == (byte) IAC && (data[j + 1] & 0xFF) == SE)) j++;
                i = Math.min(data.length, j + 2);
                continue;
            }
            replyNegotiation(cmd, opt);
            i += 3;
        }
        return keep.toByteArray();
    }

    private void replyNegotiation(int cmd, int opt) {
        try {
            byte[] reply;
            if (cmd == DO || cmd == DONT) reply = new byte[]{(byte) IAC, (byte) WONT, (byte) opt};
            else reply = new byte[]{(byte) IAC, (byte) DONT, (byte) opt};
            synchronized (this) {
                if (out != null) { out.write(reply); out.flush(); }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override public boolean isConnected() {
        return open && socket != null && socket.isConnected() && !socket.isClosed();
    }

    @Override public void send(byte[] data) {
        if (!isConnected()) return;
        try {
            synchronized (this) {
                out.write(data);
                out.flush();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override public void close() {
        open = false;
        try { if (reader != null) reader.interrupt(); } catch (Throwable ignored) {}
        try { if (socket != null) socket.close(); } catch (Throwable ignored) {}
        reader = null;
    }
}
