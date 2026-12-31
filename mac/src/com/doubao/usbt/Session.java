package com.doubao.usbt;

import java.util.UUID;

/**
 * 一条可保存的连接档案（串口 / BLE / SSH / Telnet）。
 * 右侧会话列表里展示的就是这些档案；点「连接」时按参数起一条链路。
 */
public final class Session {

    public static final String SERIAL = "serial";
    public static final String BLE = "ble";
    public static final String SSH = "ssh";
    public static final String TELNET = "telnet";

    public String id = UUID.randomUUID().toString();
    public String type = SERIAL;
    public String name = "";

    /** 所属文件夹名；空串表示根目录（未归类）。 */
    public String folder = "";

    /** 串口设备名；BLE 地址 */
    public String port = "";
    /** 串口波特率 */
    public String baud = "115200";

    /** SSH / Telnet 主机与端口 */
    public String host = "";
    public String netPort = "23";

    /** SSH 用户名 / 密码 / 私钥路径 / 私钥口令 */
    public String user = "";
    public String pass = "";
    public String keyPath = "";
    public String keyPass = "";

    public Session() {}

    public Session(String type) {
        this.type = type;
    }

    /** 列表 / 标签上显示的描述行。 */
    public String describe() {
        switch (type) {
            case SERIAL:
                return (port.isEmpty() ? "未选串口" : port) + " · " + baud;
            case BLE:
                return port.isEmpty() ? "BLE 设备" : port;
            case SSH:
                return (user.isEmpty() ? "" : user + "@") + host + ":" + netPort;
            case TELNET:
                return host + ":" + netPort;
            default:
                return name;
        }
    }

    /** 标题：优先用户命名，否则用描述。 */
    public String title() {
        return name == null || name.trim().isEmpty() ? describe() : name.trim();
    }

    public String typeLabel() {
        switch (type) {
            case SERIAL: return "串口";
            case BLE: return "BLE";
            case SSH: return "SSH";
            case TELNET: return "Telnet";
            default: return type;
        }
    }

    public Session copy() {
        Session s = new Session();
        s.id = id; s.type = type; s.name = name; s.folder = folder;
        s.port = port; s.baud = baud;
        s.host = host; s.netPort = netPort;
        s.user = user; s.pass = pass; s.keyPath = keyPath; s.keyPass = keyPass;
        return s;
    }

    /** 复制一份，分配新 id（用于粘贴为新会话）。 */
    public Session dup() {
        Session s = copy();
        s.id = UUID.randomUUID().toString();
        return s;
    }
}
