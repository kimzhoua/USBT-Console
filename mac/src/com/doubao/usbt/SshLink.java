package com.doubao.usbt;

import com.jcraft.jsch.ChannelShell;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;

import java.io.InputStream;
import java.io.OutputStream;

/** SSH 链路（JSch，shell 通道）：支持密码或私钥登录。 */
public class SshLink implements Link {

    private final String host;
    private final int port;
    private final String user;
    private final String pass;
    private final String keyPath;
    private final String keyPass;
    private final Listener listener;

    private Session session;
    private ChannelShell channel;
    private OutputStream out;
    private volatile boolean open;
    private Thread reader;

    public SshLink(String host, int port, String user, String pass,
                   String keyPath, String keyPass, Listener listener) {
        this.host = host;
        this.port = port;
        this.user = user;
        this.pass = pass;
        this.keyPath = keyPath;
        this.keyPass = keyPass;
        this.listener = listener;
    }

    public void connect(int timeoutMs) throws Exception {
        JSch jsch = new JSch();
        if (keyPath != null && !keyPath.isEmpty()) {
            jsch.addIdentity(keyPath, keyPass == null ? "" : keyPass);
        }
        session = jsch.getSession(user, host, port);
        if (pass != null && !pass.isEmpty()) session.setPassword(pass);
        session.setConfig("StrictHostKeyChecking", "no");
        session.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password");
        session.setTimeout(timeoutMs);
        session.connect(timeoutMs);

        channel = (ChannelShell) session.openChannel("shell");
        channel.setPtyType("xterm");
        channel.connect();
        out = channel.getOutputStream();
        open = true;

        reader = new Thread(this::readLoop, "ssh-rx");
        reader.start();
        listener.onState("connected", describe());
    }

    public String describe() {
        return (user == null || user.isEmpty() ? "" : user + "@") + host + ":" + port;
    }

    private void readLoop() {
        try {
            InputStream in = channel.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while (open && (n = in.read(buf)) > 0) {
                byte[] data = new byte[n];
                System.arraycopy(buf, 0, data, 0, n);
                listener.onData(data);
            }
        } catch (Throwable t) {
            if (open) listener.onState("error", String.valueOf(t.getMessage()));
        } finally {
            open = false;
            listener.onState("released", describe() + " 已断开");
        }
    }

    @Override public boolean isConnected() {
        return open && channel != null && channel.isConnected();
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
        try { if (channel != null) channel.disconnect(); } catch (Throwable ignored) {}
        try { if (session != null) session.disconnect(); } catch (Throwable ignored) {}
        reader = null;
    }
}
