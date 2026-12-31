package com.doubao.usbt;

import java.io.File;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;

/** 托管本机 FTP / TFTP 服务器：共享目录、端口、运行状态与本机地址。 */
public final class ServerManager {

    private File root;
    private int ftpPort;
    private int tftpPort;
    private FtpServer ftp;
    private TftpServer tftp;

    public ServerManager() {
        root = new File(Prefs.getString("serverDir", defaultRoot().getPath()));
        ftpPort = Prefs.getInt("ftpPort", 21);
        tftpPort = Prefs.getInt("tftpPort", 69);
    }

    private static File defaultRoot() {
        File docs = new File(System.getProperty("user.home"), "Documents");
        File d = new File(docs.exists() ? docs : new File(System.getProperty("user.home")), "USBT 共享");
        d.mkdirs();
        return d;
    }

    public File root() { return root; }
    public int ftpPort() { return ftpPort; }
    public int tftpPort() { return tftpPort; }
    public boolean ftpRunning() { return ftp != null && ftp.isRunning(); }
    public boolean tftpRunning() { return tftp != null && tftp.isRunning(); }

    public void setRoot(File f) {
        root = f;
        Prefs.set("serverDir", f == null ? "" : f.getPath());
    }

    public void setPorts(int ftp, int tftp) {
        ftpPort = ftp;
        tftpPort = tftp;
        Prefs.setInt("ftpPort", ftp);
        Prefs.setInt("tftpPort", tftp);
    }

    public void startFtp() throws Exception {
        if (ftpRunning()) return;
        ftp = new FtpServer(root, ftpPort);
        ftp.start();
    }

    public void stopFtp() {
        if (ftp != null) ftp.stop();
        ftp = null;
    }

    public void startTftp() throws Exception {
        if (tftpRunning()) return;
        tftp = new TftpServer(root, tftpPort);
        tftp.start();
    }

    public void stopTftp() {
        if (tftp != null) tftp.stop();
        tftp = null;
    }

    /** 本机局域网地址（挑一块非回送网卡），取不到就回环。 */
    public String localIp() {
        try {
            Enumeration<NetworkInterface> nifs = NetworkInterface.getNetworkInterfaces();
            String fallback = "127.0.0.1";
            while (nifs != null && nifs.hasMoreElements()) {
                NetworkInterface nif = nifs.nextElement();
                if (nif.isLoopback() || nif.isVirtual()) continue;
                for (InetAddress a : Collections.list(nif.getInetAddresses())) {
                    if (a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isMulticastAddress()) continue;
                    if (a.getAddress().length == 4) return a.getHostAddress();
                    fallback = a.getHostAddress();
                }
            }
            return fallback;
        } catch (Throwable t) {
            return "127.0.0.1";
        }
    }

    public String ftpStatus() { return ftpRunning() ? "FTP 已运行 · " + localIp() + ":" + ftpPort : "FTP 未运行"; }
    public String tftpStatus() { return tftpRunning() ? "TFTP 已运行 · " + localIp() + ":" + tftpPort : "TFTP 未运行"; }

    public void shutdown() {
        stopFtp();
        stopTftp();
    }
}
