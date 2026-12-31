package com.doubao.usbt;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 极简 FTP 服务器（匿名、被动模式），共享一个本机目录。
 * 只做设备备份/升级常用的：LIST / RETR / STOR / CWD / PWD / CDUP / TYPE / PASV / SIZE。
 */
public class FtpServer {

    private final File root;
    private final int port;
    private final String user;
    private final String pass;
    private ServerSocket server;
    private volatile boolean running;
    private Thread mainThread;

    public FtpServer(File root, int port) {
        this(root, port, "", "");
    }

    public FtpServer(File root, int port, String user, String pass) {
        this.root = root;
        this.port = port;
        this.user = user == null ? "" : user;
        this.pass = pass == null ? "" : pass;
    }

    /** 配了用户名就开启账号密码认证；留空则仍是匿名。 */
    private boolean authEnabled() { return !user.isEmpty(); }

    public boolean isRunning() { return running; }

    public String status() {
        return running ? ("FTP 已监听 : " + port) : "FTP 未启动";
    }

    public void start() throws Exception {
        if (running) return;
        root.mkdirs();
        server = new ServerSocket(port);
        running = true;
        mainThread = new Thread(this::acceptLoop, "ftp-main");
        mainThread.start();
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Throwable ignored) {}
        try { if (mainThread != null) mainThread.interrupt(); } catch (Throwable ignored) {}
        server = null;
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket c = server.accept();
                new Thread(new Control(c), "ftp-ctrl").start();
            } catch (Throwable t) {
                if (running) break;
            }
        }
    }

    /** 单条控制连接。 */
    private final class Control implements Runnable {
        private final Socket sock;
        private PrintWriter out;
        private BufferedReader in;
        private String cwd = "";
        private ServerSocket passive;
        private boolean binary = true;
        private boolean loggedIn;
        private String pendingUser;

        Control(Socket s) { this.sock = s; }

        @Override public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.ISO_8859_1));
                out = new PrintWriter(sock.getOutputStream(), true);
                loggedIn = !authEnabled();
                reply(220, "USBT Console FTP 服务器" + (authEnabled() ? "" : "（匿名）"));
                String line;
                while (running && (line = in.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    int sp = line.indexOf(' ');
                    String cmd = (sp < 0 ? line : line.substring(0, sp)).toUpperCase(Locale.ROOT);
                    String arg = sp < 0 ? "" : line.substring(sp + 1);
                    handle(cmd, arg);
                    if ("QUIT".equals(cmd)) break;
                }
            } catch (Throwable ignored) {
            } finally {
                closePassive();
                try { sock.close(); } catch (Throwable ignored) {}
            }
        }

        private void reply(int code, String msg) {
            out.println(code + " " + msg);
        }

        private File cwdFile() {
            String rel = cwd.isEmpty() ? "" : cwd;
            File f = new File(root, rel);
            try {
                if (!f.getCanonicalPath().startsWith(root.getCanonicalPath())) return root;
            } catch (Throwable t) {
                return root;
            }
            return f;
        }

        private File safeFile(String name) {
            if (name == null || name.isEmpty()) return cwdFile();
            String rel = (cwd.isEmpty() ? "" : cwd + "/") + name;
            String norm = rel.replace('\\', '/');
            if (norm.startsWith("/") || norm.contains("..")) return null;
            File f = new File(root, norm);
            try {
                if (!f.getCanonicalPath().startsWith(root.getCanonicalPath())) return null;
            } catch (Throwable t) {
                return null;
            }
            return f;
        }

        private void handle(String cmd, String arg) throws Exception {
            // 登录前后都允许的控制命令：处理完直接返回，不再进入业务分发
            switch (cmd) {
                case "USER":
                    if (!authEnabled()) reply(331, "用户名可任意，匿名登录");
                    else { pendingUser = arg; reply(331, "请输入密码"); }
                    return;
                case "PASS":
                    if (!authEnabled()) { loggedIn = true; reply(230, "已登录"); }
                    else if (pendingUser != null && pendingUser.equals(user)
                            && pass.equals(arg == null ? "" : arg)) {
                        loggedIn = true; reply(230, "登录成功");
                    } else {
                        loggedIn = false; reply(530, "用户名或密码错误");
                    }
                    return;
                case "SYST": reply(215, "UNIX"); return;
                case "FEAT": reply(211, "Features"); return;
                case "NOOP": reply(200, "OK"); return;
                case "OPTS": reply(200, "OK"); return;
                case "QUIT": reply(221, "再见"); return;
            }
            // 其余业务命令必须先登录
            if (authEnabled() && !loggedIn) { reply(530, "请先登录"); return; }
            switch (cmd) {
                case "PWD": reply(257, "\"/" + cwd + "\" is current directory"); break;
                case "CWD": {
                    File f = safeFile(arg);
                    if (f != null && f.isDirectory()) { cwd = relRoot(f); reply(200, "目录切换到 /" + cwd); }
                    else reply(550, "目录不存在");
                    break;
                }
                case "CDUP": {
                    int i = cwd.lastIndexOf('/');
                    cwd = i < 0 ? "" : cwd.substring(0, i);
                    reply(200, "回到上级目录");
                    break;
                }
                case "TYPE": binary = !"A".equalsIgnoreCase(arg.trim()); reply(200, "类型 " + arg); break;
                case "PASV": openPassive(); break;
                case "LIST": doList(); break;
                case "RETR": doRetr(arg); break;
                case "STOR": doStor(arg); break;
                case "SIZE": {
                    File f = safeFile(arg);
                    if (f != null && f.isFile()) reply(213, String.valueOf(f.length()));
                    else reply(550, "文件不存在");
                    break;
                }
                case "PORT": reply(200, "被动模式即可"); break;
                default: reply(202, "未实现的命令 " + cmd);
            }
        }

        private String relRoot(File f) {
            try {
                String r = root.getCanonicalPath();
                String p = f.getCanonicalPath();
                if (p.equals(r)) return "";
                return p.substring(r.length() + 1);
            } catch (Throwable t) {
                return "";
            }
        }

        private void openPassive() throws Exception {
            closePassive();
            passive = new ServerSocket(0);
            InetAddress addr = sock.getLocalAddress();
            if (addr.isLoopbackAddress()) addr = firstNonLoopback();
            byte[] h = addr.getAddress();
            int p = passive.getLocalPort();
            reply(227, "Entering Passive Mode (" + (h[0] & 0xFF) + "," + (h[1] & 0xFF) + ","
                    + (h[2] & 0xFF) + "," + (h[3] & 0xFF) + "," + (p >> 8) + "," + (p & 0xFF) + ")");
        }

        private Socket dataConn() throws Exception {
            if (passive == null) { reply(425, "先用 PASV"); return null; }
            Socket d = passive.accept();
            return d;
        }

        private void closePassive() {
            try { if (passive != null) passive.close(); } catch (Throwable ignored) {}
            passive = null;
        }

        private void doList() throws Exception {
            Socket d = dataConn();
            if (d == null) return;
            reply(150, "Opening data connection for LIST");
            SimpleDateFormat df = new SimpleDateFormat("MMM dd HH:mm", Locale.ENGLISH);
            try (OutputStream ds = d.getOutputStream()) {
                File[] files = cwdFile().listFiles();
                StringBuilder line = new StringBuilder();
                if (files != null) {
                    for (File f : files) {
                        line.setLength(0);
                        line.append(f.isDirectory() ? "d" : "-").append("rwxrwxrwx 1 owner group ")
                            .append(f.length()).append(' ').append(df.format(new Date(f.lastModified())))
                            .append(' ').append(f.getName()).append("\r\n");
                        ds.write(line.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                ds.flush();
            }
            d.close();
            reply(226, "传输完成");
        }

        private void doRetr(String arg) throws Exception {
            File f = safeFile(arg);
            if (f == null || !f.isFile()) { reply(550, "文件不存在"); return; }
            Socket d = dataConn();
            if (d == null) return;
            reply(150, "Opening data connection for RETR");
            try (FileInputStream fin = new FileInputStream(f); OutputStream ds = d.getOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = fin.read(buf)) > 0) ds.write(buf, 0, n);
                ds.flush();
            }
            d.close();
            reply(226, "传输完成");
        }

        private void doStor(String arg) throws Exception {
            File f = safeFile(arg);
            if (f == null) { reply(550, "非法文件名"); return; }
            File parent = f.getParentFile();
            if (parent != null) parent.mkdirs();
            Socket d = dataConn();
            if (d == null) return;
            reply(150, "Opening data connection for STOR");
            try (FileOutputStream fout = new FileOutputStream(f)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = d.getInputStream().read(buf)) > 0) fout.write(buf, 0, n);
            }
            d.close();
            reply(226, "保存完成");
        }
    }

    private static InetAddress firstNonLoopback() {
        try {
            java.net.NetworkInterface nif = java.net.NetworkInterface.getByInetAddress(
                    InetAddress.getLocalHost());
            if (nif != null) {
                for (InetAddress a : java.util.Collections.list(nif.getInetAddresses())) {
                    if (!a.isLoopbackAddress() && !a.isLinkLocalAddress()) return a;
                }
            }
        } catch (Throwable ignored) {
        }
        return InetAddress.getLoopbackAddress();
    }
}
