package com.doubao.bleterm.net;

import com.doubao.bleterm.core.Link;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** 局域网直连：手机当服务端等同事连进来，或主动连另一台设备。 */
public class TcpLink implements Link {

    private final boolean serverMode;
    private final int port;
    private final String host;
    private final Listener listener;

    private volatile ServerSocket server;
    private volatile Socket socket;
    private volatile OutputStream out;
    private volatile boolean connected;
    private volatile boolean closed;

    private TcpLink(boolean serverMode, String host, int port, Listener l) {
        this.serverMode = serverMode;
        this.host = host;
        this.port = port;
        this.listener = l;
    }

    public static TcpLink server(int port, Listener l) {
        return new TcpLink(true, null, port, l);
    }

    public static TcpLink client(String host, int port, Listener l) {
        return new TcpLink(false, host, port, l);
    }

    public void start() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                if (serverMode) runServer();
                else runClient();
            }
        }, "tcp-link");
        t.setDaemon(true);
        t.start();
    }

    private void runServer() {
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(port));
            listener.onState("listening", "等待连接 · " + localIps() + ":" + port);
            while (!closed) {
                Socket s = server.accept();
                s.setTcpNoDelay(true);
                socket = s;
                out = s.getOutputStream();
                connected = true;
                listener.onState("connected", "对方已接入 " + s.getInetAddress().getHostAddress());
                readLoop(s);
                connected = false;
                listener.onState("listening", "对方断开，继续等待 · 端口 " + port);
            }
        } catch (Throwable e) {
            if (!closed) listener.onState("error", "监听失败：" + e.getMessage());
        }
    }

    private void runClient() {
        listener.onState("connecting", "正在连接 " + host + ":" + port);
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 6000);
            s.setTcpNoDelay(true);
            socket = s;
            out = s.getOutputStream();
            connected = true;
            listener.onState("connected", "已连接到 " + host + ":" + port);
            readLoop(s);
        } catch (Throwable e) {
            if (!closed) listener.onState("error", "连接失败：" + e.getMessage());
        }
        connected = false;
        if (!closed) listener.onState("disconnected", "连接已断开");
    }

    private void readLoop(Socket s) {
        byte[] buf = new byte[1024];
        try {
            InputStream in = s.getInputStream();
            int n;
            while (!closed && (n = in.read(buf)) > 0) {
                byte[] d = new byte[n];
                System.arraycopy(buf, 0, d, 0, n);
                listener.onData(d);
            }
            s.close();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public String title() {
        return serverMode ? "TCP 服务端 :" + port : "TCP " + host + ":" + port;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public boolean send(byte[] data) {
        if (data == null || !connected || out == null) return false;
        try {
            out.write(data);
            out.flush();
            return true;
        } catch (Throwable e) {
            listener.onState("error", "发送失败：" + e.getMessage());
            return false;
        }
    }

    @Override
    public void close() {
        closed = true;
        connected = false;
        try {
            if (socket != null) socket.close();
        } catch (Throwable ignored) {
        }
        try {
            if (server != null) server.close();
        } catch (Throwable ignored) {
        }
    }

    /** 本机局域网 IPv4，给用户看连哪个地址 */
    public static String localIps() {
        List<String> ips = new ArrayList<String>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        ips.add(a.getHostAddress());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (ips.isEmpty()) return "未获取到局域网地址";
        StringBuilder b = new StringBuilder();
        for (String s : ips) {
            if (b.length() > 0) b.append(" 或 ");
            b.append(s);
        }
        return b.toString();
    }
}
