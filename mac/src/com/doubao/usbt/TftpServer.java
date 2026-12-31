package com.doubao.usbt;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.Arrays;

/**
 * 极简 TFTP 服务器（RFC 1350），匿名、共享一个本机目录。
 * 设备 RRQ 从目录下载，WRQ 上传到目录；块大小 512，最后一包不足 512 结束。
 */
public class TftpServer {

    private static final int OP_RRQ = 1, OP_WRQ = 2, OP_DATA = 3, OP_ACK = 4, OP_ERROR = 5;
    private static final int BLOCK = 512;
    private static final int BLKSIZE = 512;

    private final File root;
    private final int port;
    private DatagramSocket socket;
    private volatile boolean running;
    private Thread mainThread;

    public TftpServer(File root, int port) {
        this.root = root;
        this.port = port;
    }

    public boolean isRunning() { return running; }

    public String status() {
        return running ? ("TFTP 已监听 : " + port) : "TFTP 未启动";
    }

    public void start() throws SocketException {
        if (running) return;
        root.mkdirs();
        socket = new DatagramSocket(port);
        running = true;
        mainThread = new Thread(this::acceptLoop, "tftp-main");
        mainThread.start();
    }

    public void stop() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Throwable ignored) {}
        try { if (mainThread != null) mainThread.interrupt(); } catch (Throwable ignored) {}
        socket = null;
    }

    private void acceptLoop() {
        byte[] buf = new byte[1500];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                byte[] req = Arrays.copyOfRange(p.getData(), 0, p.getLength());
                InetSocketAddress client = (InetSocketAddress) p.getSocketAddress();
                new Thread(() -> handle(req, client), "tftp-transfer").start();
            } catch (Throwable t) {
                if (running) break;
            }
        }
    }

    private void handle(byte[] req, InetSocketAddress client) {
        if (req.length < 2) return;
        int op = ((req[0] & 0xFF) << 8) | (req[1] & 0xFF);
        if (op != OP_RRQ && op != OP_WRQ) return;
        String[] parts = splitCString(req, 2);
        if (parts.length < 2) return;
        String fname = parts[0];
        File file = safeFile(fname);
        if (file == null) {
            sendError(client, 1, "非法文件名");
            return;
        }
        try {
            if (op == OP_RRQ) sendFile(client, file);
            else receiveFile(client, file);
        } catch (Throwable t) {
            sendError(client, 0, String.valueOf(t.getMessage()));
        }
    }

    private File safeFile(String name) {
        if (name == null || name.isEmpty()) return null;
        String norm = name.replace('\\', '/');
        if (norm.startsWith("/") || norm.contains("..")) return null;
        File f = new File(root, norm);
        try {
            String rp = f.getCanonicalPath();
            String rpRoot = root.getCanonicalPath();
            if (!rp.startsWith(rpRoot)) return null;
        } catch (Throwable t) {
            return null;
        }
        return f;
    }

    private String[] splitCString(byte[] req, int off) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        int start = off;
        for (int i = off; i < req.length; i++) {
            if (req[i] == 0) {
                out.add(new String(req, start, i - start, java.nio.charset.StandardCharsets.UTF_8));
                start = i + 1;
            }
        }
        if (start < req.length) out.add(new String(req, start, req.length - start, java.nio.charset.StandardCharsets.UTF_8));
        return out.toArray(new String[0]);
    }

    // ---------- RRQ: 把目录里的文件发给设备 ----------

    private void sendFile(InetSocketAddress client, File file) throws Exception {
        if (!file.exists() || !file.isFile()) { sendError(client, 1, "文件不存在"); return; }
        DatagramSocket ds = new DatagramSocket();
        ds.setSoTimeout(5000);
        InetAddress addr = client.getAddress();
        int cport = client.getPort();
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] block = new byte[BLOCK];
            int blockNo = 1;
            int n;
            boolean last = false;
            while (!last && (n = in.read(block)) >= 0) {
                byte[] data = Arrays.copyOf(block, n);
                send(ds, addr, cport, dataPacket(blockNo, data));
                if (!waitAck(ds, blockNo)) break;
                if (n < BLOCK) last = true;
                blockNo++;
                if (blockNo > 65535) blockNo = 1;
            }
        } finally {
            ds.close();
        }
    }

    private boolean waitAck(DatagramSocket ds, int blockNo) throws Exception {
        byte[] buf = new byte[512];
        for (int attempt = 0; attempt < 5; attempt++) {
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            ds.receive(p);
            byte[] ack = Arrays.copyOfRange(p.getData(), 0, p.getLength());
            if (ack.length >= 4) {
                int op = ((ack[0] & 0xFF) << 8) | (ack[1] & 0xFF);
                int blk = ((ack[2] & 0xFF) << 8) | (ack[3] & 0xFF);
                if (op == OP_ACK && blk == blockNo) return true;
            }
        }
        return false;
    }

    private byte[] dataPacket(int blockNo, byte[] data) {
        byte[] pkt = new byte[4 + data.length];
        pkt[0] = 0; pkt[1] = (byte) OP_DATA;
        pkt[2] = (byte) (blockNo >> 8); pkt[3] = (byte) blockNo;
        System.arraycopy(data, 0, pkt, 4, data.length);
        return pkt;
    }

    // ---------- WRQ: 收设备上传的文件 ----------

    private void receiveFile(InetSocketAddress client, File file) throws Exception {
        DatagramSocket ds = new DatagramSocket();
        ds.setSoTimeout(5000);
        InetAddress addr = client.getAddress();
        int cport = client.getPort();
        try (FileOutputStream out = new FileOutputStream(file)) {
            send(ds, addr, cport, ackPacket(0));
            int blockNo = 1;
            byte[] buf = new byte[BLKSIZE + 4];
            while (true) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                ds.receive(p);
                byte[] d = Arrays.copyOfRange(p.getData(), 0, p.getLength());
                if (d.length < 4) continue;
                int op = ((d[0] & 0xFF) << 8) | (d[1] & 0xFF);
                int blk = ((d[2] & 0xFF) << 8) | (d[3] & 0xFF);
                if (op == OP_DATA && blk == blockNo) {
                    out.write(d, 4, d.length - 4);
                    send(ds, addr, cport, ackPacket(blockNo));
                    blockNo++;
                    if (blockNo > 65535) blockNo = 1;
                    if (d.length - 4 < BLOCK) break;
                }
            }
        } finally {
            ds.close();
        }
    }

    private byte[] ackPacket(int blockNo) {
        return new byte[]{0, (byte) OP_ACK, (byte) (blockNo >> 8), (byte) blockNo};
    }

    private void send(DatagramSocket ds, InetAddress addr, int port, byte[] pkt) throws Exception {
        ds.send(new DatagramPacket(pkt, pkt.length, addr, port));
    }

    private void sendError(InetSocketAddress client, int code, String msg) {
        try (DatagramSocket ds = new DatagramSocket()) {
            byte[] m = msg.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] pkt = new byte[4 + m.length + 1];
            pkt[0] = 0; pkt[1] = (byte) OP_ERROR;
            pkt[2] = (byte) (code >> 8); pkt[3] = (byte) code;
            System.arraycopy(m, 0, pkt, 4, m.length);
            pkt[pkt.length - 1] = 0;
            ds.send(new DatagramPacket(pkt, pkt.length, client.getAddress(), client.getPort()));
        } catch (Throwable ignored) {
        }
    }
}
