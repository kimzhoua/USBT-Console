package com.doubao.bleterm.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 命令目录：把华为 VRP / 华三 Comware 的常用命令按视图注册进 {@link DeviceSim} 的命令表，
 * 并负责输出格式。长文本放 {@link SimText}，这里只拼真机上会随配置变化的部分。
 */
final class SimCatalog {

    private final DeviceSim d;
    private final boolean hw;

    private SimCatalog(DeviceSim d) {
        this.d = d;
        this.hw = d.isHuawei();
    }

    static void fill(DeviceSim d) {
        new SimCatalog(d).build();
    }

    // ================== 格式化小工具 ==================

    private static String pad(String s, int w) {
        StringBuilder b = new StringBuilder(s == null ? "" : s);
        while (b.length() < w) b.append(' ');
        return b.toString();
    }

    private static String rpad(String s, int w) {
        StringBuilder b = new StringBuilder();
        int n = w - (s == null ? 0 : s.length());
        for (int i = 0; i < n; i++) b.append(' ');
        b.append(s == null ? "" : s);
        return b.toString();
    }

    private String nl() {
        return DeviceSim.RN;
    }

    /** 参数写错时的 ^ 定位：col 是相对命令开头的位置 */
    private String bad(String cmd, int col) {
        return d.caret(cmd, col)
                + (hw ? "Error: Wrong parameter found at '^' position."
                : "% Wrong parameter found at '^' position.") + nl();
    }

    private String badToken(String cmd, String token) {
        int i = cmd.indexOf(token);
        return bad(cmd, i < 0 ? cmd.length() : i);
    }

    // ================== 构建 ==================

    private void build() {
        userCmds();
        sysCmds();
        ifCmds();
        vlanCmds();
        aclCmds();
        aaaCmds();
        uiCmds();
        dispCmds();
    }

    // ================== 用户视图 ==================

    private void userCmds() {
        Map<String, DeviceSim.Cmd> t = d.userTbl;

        d.reg(t, "system-view", a -> {
            d.push("system", "");
            return hw ? "" : "System View: return to User View with Ctrl+Z." + nl();
        });

        d.reg(t, "quit", a -> {
            return "The session is closed." + nl() + nl()
                    + (hw ? "Press ENTER to get started." + nl() : "");
        });

        d.reg(t, "ping", a -> {
            if (a.length < 1) return d.needMore("ping");
            String ip = a[0];
            StringBuilder b = new StringBuilder();
            b.append("  PING " + ip + ": 56  data bytes, press CTRL_C to break" + nl());
            for (int i = 0; i < 5; i++) {
                b.append("    Reply from " + ip + ": bytes=56 Sequence=" + (i + 1)
                        + " ttl=255 time=" + (2 + i) + " ms" + nl());
            }
            b.append(nl() + "  --- " + ip + " ping statistics ---" + nl());
            b.append("    5 packet(s) transmitted" + nl());
            b.append("    5 packet(s) received" + nl());
            b.append("    0.00% packet loss" + nl());
            b.append("    round-trip min/avg/max = 2/3/6 ms" + nl());
            return b.toString();
        });

        d.reg(t, "tracert", a -> {
            if (a.length < 1) return d.needMore("tracert");
            String ip = a[0];
            StringBuilder b = new StringBuilder();
            b.append(" traceroute to " + ip + "(" + ip + "), max hops: 30 ,packet length: 40, press CTRL_C to break" + nl());
            for (int i = 1; i <= 3; i++) {
                b.append(" " + i + " 192.168.1.254 " + (3 + i) + " ms  " + (2 + i) + " ms  " + (4 + i) + " ms" + nl());
            }
            b.append(" " + ip + " " + (1) + " ms  " + (1) + " ms  " + (2) + " ms" + nl());
            return b.toString();
        });

        d.reg(t, "telnet", a -> {
            if (a.length < 1) return d.needMore("telnet");
            return "Info: Trying " + a[0] + " ..." + nl()
                    + "Error: Failed to connect to the remote host." + nl();
        });

        d.reg(t, "ssh", a -> {
            if (a.length < 1) return d.needMore("ssh");
            return "Info: Trying " + a[0] + " ..." + nl()
                    + "Error: Failed to connect to the remote host." + nl();
        });

        d.reg(t, "save", a -> {
            d.askConfirm(1);
            d.say(hw ? "The current configuration will be written to the device." + nl()
                    + "Are you sure to continue? (y/n)[n]:"
                    : "The current configuration will be written to the device." + nl()
                    + "Are you sure? [Y/N]:");
            return null;
        });

        d.reg(t, "reset saved-configuration", a -> {
            d.askConfirm(2);
            d.say(hw ? "The saved configuration file will be erased. Are you sure? (y/n)[n]:"
                    : "The saved configuration to be deleted is: flash:/startup.cfg" + nl()
                    + "Are you sure to delete it? [Y/N]:");
            return null;
        });

        d.reg(t, "reboot", a -> {
            d.askConfirm(3);
            d.say(hw ? "Info: The system is comparing the configuration, please wait." + nl()
                    + "Warning: All the configuration will be saved to the configuration file for the next startup:," + nl()
                    + "Continue? [Y/N]:"
                    : "Start to check configuration with next startup configuration file, please wait........." + nl()
                    + "This command will reboot the device. Continue? [Y/N]:");
            return null;
        });

        d.reg(t, "screen-length", a -> {
            if (a.length < 1) return d.needMore("screen-length");
            String f0 = a[0].toLowerCase();
            boolean off = "disable".startsWith(f0) || "0".equals(f0) || "temporary".startsWith(f0);
            if (off) {
                d.screenLen = 0;
                if (hw) return "Info: The configuration takes effect on the current user terminal interface only." + nl();
                return "";
            }
            try {
                int n = Integer.parseInt(a[0]);
                if (n < 0 || n > 512) return badToken("screen-length " + a[0], a[0]);
                d.screenLen = n;
            } catch (Throwable ignore) {
                return badToken("screen-length " + a[0], a[0]);
            }
            return hw ? "Info: The configuration takes effect on the current user terminal interface only." + nl()
                    : "Current terminal screen length is " + d.screenLen + "." + nl();
        });
        d.undo(t, "screen-length", a -> {
            d.screenLen = 24;
            return "";
        });

        d.reg(t, "dir", a -> {
            StringBuilder b = new StringBuilder();
            b.append("Directory of flash:" + nl() + nl());
            b.append("  Idx  Attr     Size(Byte)  Date        Time       FileName" + nl());
            b.append("    0  -rw-          502  Jan 01 2027 09:12:33   private-data.txt" + nl());
            b.append("    1  -rw-      1,234,567  Jan 01 2027 09:12:33   " + (hw
                    ? "s5720-v200r019c10spc500.cc" : "s5130s_ei-cmw710-system-r6126p02.bin") + nl());
            b.append("    2  -rw-        2,345  Jan 01 2027 09:20:41   vrpcfg.zip" + nl());
            b.append(nl() + "1,024,000 KB total (512,000 KB free)" + nl());
            return b.toString();
        });

        d.reg(t, "clock", a -> {
            if (a.length < 3) return d.needMore("clock");
            return "Info: The system clock is set." + nl();
        });
    }

    // ================== 系统视图 ==================

    private void sysCmds() {
        Map<String, DeviceSim.Cmd> t = d.sysTbl;

        d.reg(t, "sysname", a -> {
            if (a.length < 1) return d.needMore("sysname");
            d.setHost(a[0]);
            return "";
        });
        d.undo(t, "sysname", a -> {
            return "Warning: The sysname will revert to the default value, continue? [Y/N]:";
        });

        d.reg(t, "interface", a -> {
            if (a.length < 1) return d.needMore("interface");
            if (!d.isIfName(a[0])) {
                int col = "interface ".length();
                return bad("interface " + a[0], col);
            }
            DeviceSim.Ifc f = d.findIf(a[0]);
            if (f == null) {
                String l = a[0].toLowerCase();
                if (l.startsWith("vlan")) {
                    // Vlanif 允许现建
                    DeviceSim.Ifc n = new DeviceSim.Ifc();
                    n.name = d.normIf(a[0]);
                    n.desc = "";
                    n.ip = "";
                    n.mask = "255.255.255.0";
                    n.phys = false;
                    n.adminUp = true;
                    n.linkUp = true;
                    d.ifs.put(n.name.toLowerCase(), n);
                    f = n;
                } else {
                    return bad("interface " + a[0], "interface ".length());
                }
            }
            d.push("interface", f.name);
            return "";
        });

        d.reg(t, "vlan", a -> {
            if (a.length < 1) return d.needMore("vlan");
            String id = a[0].replaceAll("[^0-9]", "");
            if (id.isEmpty()) return badToken("vlan " + a[0], a[0]);
            int vid = Integer.parseInt(id);
            if (!d.vlans.containsKey(vid)) {
                DeviceSim.Vlan v = new DeviceSim.Vlan();
                v.id = vid;
                v.desc = "";
                d.vlans.put(vid, v);
            }
            d.push("vlan", String.valueOf(vid));
            return hw ? "" : "";
        });

        d.reg(t, "vlan batch", a -> {
            if (a.length < 1) return d.needMore("vlan batch");
            for (String s : a) {
                String id = s.replaceAll("[^0-9]", "");
                if (!id.isEmpty()) {
                    int vid = Integer.parseInt(id);
                    if (!d.vlans.containsKey(vid)) {
                        DeviceSim.Vlan v = new DeviceSim.Vlan();
                        v.id = vid;
                        v.desc = "";
                        d.vlans.put(vid, v);
                    }
                }
            }
            return "";
        });

        d.reg(t, "acl", a -> {
            if (a.length < 1) return d.needMore("acl");
            String id = "";
            int vid = 0;
            for (String s : a) {
                if (s.matches("\\d+")) {
                    id = s;
                    break;
                }
            }
            if (id.isEmpty()) return bad("acl", 4);
            vid = Integer.parseInt(id);
            if (!d.acls.containsKey(vid)) {
                DeviceSim.Acl c = new DeviceSim.Acl();
                c.id = vid;
                c.kind = vid >= 3000 && vid <= 3999 ? "Advanced" : "Basic";
                d.acls.put(vid, c);
            }
            d.push("acl", String.valueOf(vid));
            return "";
        });

        d.reg(t, "aaa", a -> {
            d.push("aaa", "");
            return "";
        });

        d.reg(t, "user-interface", a -> {
            if (a.length < 2) return d.needMore("user-interface");
            d.push("ui", "");
            return "";
        });

        d.reg(t, "line", a -> {
            if (a.length < 2) return d.needMore("line");
            d.push("ui", "");
            return "";
        });

        d.reg(t, "ip route-static", a -> {
            if (a.length < 3) return d.needMore("ip route-static");
            String dest = a[0];
            String next = a[a.length - 1];
            d.staticRoutes.add(dest + " " + next);
            return "";
        });

        d.undo(t, "ip route-static", a -> {
            if (a.length < 1) return d.needMore("ip route-static");
            String dest = a[0];
            for (int i = d.staticRoutes.size() - 1; i >= 0; i--) {
                if (d.staticRoutes.get(i).startsWith(dest + " ")) d.staticRoutes.remove(i);
            }
            return "";
        });

        // ---- SNMP ----
        d.reg(t, "snmp-agent", a -> {
            d.snmpOn = true;
            return "";
        });
        d.undo(t, "snmp-agent", a -> {
            d.snmpOn = false;
            d.comms.clear();
            d.traps.clear();
            return "";
        });

        d.reg(t, "snmp-agent community", a -> {
            String access = "read";
            int i = 0;
            while (i < a.length && ("read".startsWith(a[i]) || "write".startsWith(a[i]))) {
                if ("write".startsWith(a[i])) access = "write";
                i++;
            }
            String name = null;
            String acl = "";
            while (i < a.length) {
                if ("cipher".startsWith(a[i]) || "simple".startsWith(a[i])) {
                    i++;
                    continue;
                }
                if ("acl".startsWith(a[i])) {
                    i++;
                    if (i < a.length) acl = a[i++];
                    continue;
                }
                if ("alias".startsWith(a[i])) {
                    i++;
                    if (i < a.length) i++;
                    continue;
                }
                if ("mib-view".startsWith(a[i])) {
                    i++;
                    if (i < a.length) i++;
                    continue;
                }
                name = a[i];
                i++;
            }
            if (name == null) return d.needMore("snmp-agent community");
            DeviceSim.Community c = d.comms.get(name);
            if (c == null) {
                c = new DeviceSim.Community();
                c.name = name;
                d.comms.put(name, c);
            }
            c.access = access;
            c.acl = acl;
            d.snmpOn = true;
            return "";
        });
        d.undo(t, "snmp-agent community", a -> {
            if (a.length < 1) {
                d.comms.clear();
                return "";
            }
            String name = a[a.length - 1];
            d.comms.remove(name);
            return "";
        });

        d.reg(t, "snmp-agent sys-info", a -> "");
        d.reg(t, "snmp-agent sys-info version", a -> {
            if (a.length < 1) return d.needMore("snmp-agent sys-info version");
            List<String> v = new ArrayList<String>();
            for (String s : a) {
                String l = s.toLowerCase();
                if (l.startsWith("v1") && !l.startsWith("v2")) v.add("v1");
                else if (l.startsWith("v2") || "all".startsWith(l)) v.add("v2c");
                else if (l.startsWith("v3") || "all".startsWith(l)) v.add("v3");
                else return badToken("snmp-agent sys-info version " + s, s);
            }
            if (v.isEmpty()) {
                v.add("v1");
                v.add("v2c");
                v.add("v3");
            }
            StringBuilder b = new StringBuilder();
            for (String s : v) {
                if (b.length() > 0) b.append(' ');
                b.append(s);
            }
            d.snmpVer = b.toString();
            d.snmpOn = true;
            return "";
        });

        d.reg(t, "snmp-agent sys-info contact", a -> {
            d.snmpContact = join(a);
            d.snmpOn = true;
            return "";
        });
        d.undo(t, "snmp-agent sys-info contact", a -> {
            d.snmpContact = "";
            return "";
        });

        d.reg(t, "snmp-agent sys-info location", a -> {
            d.snmpLocation = join(a);
            d.snmpOn = true;
            return "";
        });
        d.undo(t, "snmp-agent sys-info location", a -> {
            d.snmpLocation = "";
            return "";
        });

        d.reg(t, "snmp-agent target-host", a -> "");
        d.reg(t, "snmp-agent target-host trap", a -> {
            String ip = null;
            String port = "162";
            String sec = "";
            String ver = "v1";
            for (int i = 0; i < a.length; i++) {
                String s = a[i];
                if ("udp-domain".startsWith(s) && i + 1 < a.length) {
                    ip = a[++i];
                } else if ("udp-port".startsWith(s) && i + 1 < a.length) {
                    port = a[++i];
                } else if ("params".startsWith(s) && i + 2 < a.length) {
                    if ("securityname".startsWith(a[i + 1])) {
                        i++;
                        String v = a[++i];
                        if ("cipher".startsWith(v) && i + 1 < a.length) v = a[++i];
                        sec = v;
                    }
                } else if ("v2c".startsWith(s)) {
                    ver = "v2c";
                } else if ("v1".startsWith(s) && !"v".equals(s)) {
                    ver = "v1";
                } else if ("v3".startsWith(s)) {
                    ver = "v3";
                }
            }
            if (ip == null) return d.needMore("snmp-agent target-host trap");
            // 真机上这里会先校验：SNMPv3 的 securityname 必须是已创建的 usm 用户，
            // 否则报错。以前模拟器默默接受，结果把「先配用户、再配目标主机」的顺序搞反了也看不出来。
            if ("v3".equals(ver) && sec.length() > 0 && !d.usm.contains(sec)) {
                return "Error: The user does not exist." + nl();
            }
            DeviceSim.TrapHost h = new DeviceSim.TrapHost();
            h.ip = ip;
            h.port = port;
            h.sec = sec;
            h.ver = ver;
            d.traps.add(h);
            d.snmpOn = true;
            return "";
        });
        d.undo(t, "snmp-agent target-host trap", a -> {
            d.traps.clear();
            return "";
        });

        d.reg(t, "snmp-agent trap enable", a -> {
            d.trapOn = true;
            // 华为会二次确认；华三是直接打开、一声不吭。
            // 以前华三也进了确认态，结果下一条命令的首字母被当成 Y/N 吃掉。
            if (hw) {
                d.askConfirm(4);
                d.say("Info: All switches of SNMP trap/notification will be open." + nl()
                        + "Continue? [Y/N]:");
                return null;
            }
            return "";
        });
        d.undo(t, "snmp-agent trap enable", a -> {
            d.trapOn = false;
            return "";
        });

        d.reg(t, "snmp-agent trap source", a -> {
            if (a.length < 1) return d.needMore("snmp-agent trap source");
            d.trapSource = d.normIf(a[0]);
            return "";
        });

        d.reg(t, "snmp-agent usm-user", a -> {
            // snmp-agent usm-user v3 <用户名> <组名> [simple ...]
            if (a.length < 2) return d.needMore("snmp-agent usm-user");
            if (!d.usm.contains(a[1])) d.usm.add(a[1]);
            return "Info: The user is added successfully." + nl();
        });
        d.reg(t, "snmp-agent group", a -> "");

        d.reg(t, "snmp-agent trap queue-size", a -> "");
        d.reg(t, "snmp-agent trap life", a -> "");

        // ---- NTP ----
        d.reg(t, "ntp-service unicast-server", a -> {
            if (a.length < 1) return d.needMore("ntp-service unicast-server");
            d.ntpServer = a[0];
            d.ntpOn = true;
            return hw ? "" : "";
        });
        d.undo(t, "ntp-service unicast-server", a -> {
            d.ntpOn = false;
            d.ntpServer = "";
            return "";
        });

        // ---- SSH / Telnet ----
        d.reg(t, "stelnet server enable", a -> {
            d.sshOn = true;
            return hw ? "Info: The Stelnet server is enabled." + nl() : "";
        });
        d.undo(t, "stelnet server enable", a -> {
            d.sshOn = false;
            return "";
        });
        d.reg(t, "ssh server enable", a -> {
            d.sshOn = true;
            return "Info: The SSH server is enabled." + nl();
        });
        d.undo(t, "ssh server enable", a -> {
            d.sshOn = false;
            return "";
        });
        d.reg(t, "ssh user", a -> "");
        d.reg(t, "telnet server enable", a -> {
            d.telnetOn = true;
            return hw ? "Info: TELNET server is enabled." + nl() : "Info: TELNET server is enabled." + nl();
        });
        d.undo(t, "telnet server enable", a -> {
            d.telnetOn = false;
            return "";
        });

        // ---- STP / LLDP / 其他 ----
        d.reg(t, "stp enable", a -> {
            d.stpOn = true;
            return "";
        });
        d.undo(t, "stp enable", a -> {
            d.stpOn = false;
            return "";
        });
        d.reg(t, "stp global enable", a -> {
            d.stpOn = true;
            return "";
        });
        d.undo(t, "stp global enable", a -> {
            d.stpOn = false;
            return "";
        });
        d.reg(t, "stp mode", a -> "");
        d.reg(t, "stp region-configuration", a -> "");

        d.reg(t, "lldp enable", a -> {
            d.lldpOn = true;
            return "";
        });
        d.undo(t, "lldp enable", a -> {
            d.lldpOn = false;
            return "";
        });
        d.reg(t, "lldp global enable", a -> {
            d.lldpOn = true;
            return "";
        });

        d.reg(t, "info-center enable", a -> {
            d.infoCenterOn = true;
            return "";
        });
        d.undo(t, "info-center enable", a -> {
            d.infoCenterOn = false;
            return "";
        });

        d.reg(t, "dhcp enable", a -> {
            d.dhcpOn = true;
            return "";
        });

        d.reg(t, "header login", a -> "");
        if (!hw) d.reg(t, "local-user", a -> localUserCmd(a));
        d.reg(t, "snmp-agent mib-view", a -> "");

        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
        d.reg(t, "save", a -> {
            d.askConfirm(1);
            d.say(hw ? "The current configuration will be written to the device." + nl()
                    + "Are you sure to continue? (y/n)[n]:"
                    : "The current configuration will be written to the device." + nl()
                    + "Are you sure? [Y/N]:");
            return null;
        });
    }

    private static String join(String[] a) {
        StringBuilder b = new StringBuilder();
        for (String s : a) {
            if (b.length() > 0) b.append(' ');
            b.append(s);
        }
        return b.toString();
    }

    // ================== 接口视图 ==================

    private DeviceSim.Ifc curIf() {
        return d.findIf(d.ctx().arg);
    }

    private void ifCmds() {
        Map<String, DeviceSim.Cmd> t = d.ifTbl;

        d.reg(t, "description", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            f.desc = join(a);
            return "";
        });
        d.undo(t, "description", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.desc = "";
            return "";
        });

        d.reg(t, "ip address", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("ip address");
            String mask = a.length > 1 ? a[1] : "24";
            f.ip = a[0];
            f.mask = prefixToMask(mask);
            return "";
        });
        d.undo(t, "ip address", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.ip = "";
            return "";
        });

        d.reg(t, "shutdown", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.adminUp = false;
            return hw ? "Info: Interface " + d.ctx().arg + " is shut down." + nl()
                    : "Interface " + d.shortIf(d.ctx().arg) + " is administratively down." + nl();
        });
        d.undo(t, "shutdown", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.adminUp = true;
            return hw ? "Info: Interface " + d.ctx().arg + " is up." + nl()
                    : "Interface " + d.shortIf(d.ctx().arg) + " is up." + nl();
        });

        d.reg(t, "port link-type", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("port link-type");
            String v = a[0].toLowerCase();
            if (!("access".startsWith(v) || "trunk".startsWith(v) || "hybrid".startsWith(v))) {
                return badToken("port link-type " + a[0], a[0]);
            }
            f.mode = "access".startsWith(v) ? "access" : "trunk".startsWith(v) ? "trunk" : "hybrid";
            return "";
        });

        d.reg(t, "port trunk allow-pass vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("port trunk allow-pass vlan");
            f.trunk = vlanList(a);
            f.mode = "trunk";
            return "";
        });
        d.undo(t, "port trunk allow-pass vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.trunk = "1";
            return "";
        });

        d.reg(t, "port trunk permit vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("port trunk permit vlan");
            f.trunk = vlanList(a);
            f.mode = "trunk";
            return "";
        });
        d.undo(t, "port trunk permit vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f != null) f.trunk = "1";
            return "";
        });

        d.reg(t, "port default vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("port default vlan");
            try {
                f.pvid = Integer.parseInt(a[0].replaceAll("[^0-9]", ""));
            } catch (Throwable e) {
                return badToken("port default vlan " + a[0], a[0]);
            }
            f.mode = "access";
            return "";
        });

        d.reg(t, "port access vlan", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("port access vlan");
            try {
                f.pvid = Integer.parseInt(a[0].replaceAll("[^0-9]", ""));
            } catch (Throwable e) {
                return badToken("port access vlan " + a[0], a[0]);
            }
            f.mode = "access";
            return "";
        });

        d.reg(t, "port link-mode", a -> hw ? "" : "");

        d.reg(t, "speed", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("speed");
            f.speed = a[0].toUpperCase();
            return "";
        });

        d.reg(t, "duplex", a -> {
            DeviceSim.Ifc f = curIf();
            if (f == null) return "";
            if (a.length < 1) return d.needMore("duplex");
            f.duplex = a[0].toUpperCase();
            return "";
        });

        d.reg(t, "stp edged-port", a -> "");
        d.reg(t, "lldp enable", a -> "");
        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
    }

    private String vlanList(String[] a) {
        List<String> v = new ArrayList<String>();
        for (String s : a) {
            String dg = s.replaceAll("[^0-9]", "");
            if (!dg.isEmpty() && !v.contains(dg)) v.add(dg);
        }
        StringBuilder b = new StringBuilder();
        for (String s : v) {
            if (b.length() > 0) b.append(' ');
            b.append(s);
        }
        return b.length() == 0 ? "1" : b.toString();
    }

    private static String prefixToMask(String m) {
        if (m.indexOf('.') >= 0) return m;
        int p;
        try {
            p = Integer.parseInt(m);
        } catch (Throwable e) {
            p = 24;
        }
        int v = p == 0 ? 0 : (0xFFFFFFFF << (32 - p));
        return ((v >>> 24) & 0xFF) + "." + ((v >>> 16) & 0xFF) + "." + ((v >>> 8) & 0xFF) + "." + (v & 0xFF);
    }

    private static String maskToPrefix(String mask) {
        if (mask == null || mask.isEmpty()) return "24";
        if (mask.indexOf('.') < 0) return mask;
        long v = 0;
        try {
            for (String s : mask.split("\\.")) v = (v << 8) | Integer.parseInt(s);
        } catch (Throwable e) {
            return "24";
        }
        int bits = 0;
        long x = v;
        for (int i = 0; i < 32; i++) {
            if ((x & 0x80000000L) != 0) bits++;
            x = (x << 1) & 0xFFFFFFFFL;
        }
        return String.valueOf(bits);
    }

    // ================== VLAN / ACL / AAA / 线路视图 ==================

    private void vlanCmds() {
        Map<String, DeviceSim.Cmd> t = d.vlanTbl;
        d.reg(t, "description", a -> {
            DeviceSim.Vlan v = d.vlans.get(Integer.parseInt(d.ctx().arg));
            if (v != null) v.desc = join(a);
            return "";
        });
        d.undo(t, "description", a -> {
            DeviceSim.Vlan v = d.vlans.get(Integer.parseInt(d.ctx().arg));
            if (v != null) v.desc = "";
            return "";
        });
        d.reg(t, "name", a -> {
            DeviceSim.Vlan v = d.vlans.get(Integer.parseInt(d.ctx().arg));
            if (v != null) v.desc = join(a);
            return "";
        });
        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
    }

    private void aclCmds() {
        Map<String, DeviceSim.Cmd> t = d.aclTbl;
        d.reg(t, "rule", a -> {
            if (a.length < 1) return d.needMore("rule");
            DeviceSim.Acl c = d.acls.get(Integer.parseInt(d.ctx().arg));
            if (c == null) return "";
            String rule = "rule " + join(a);
            if (!c.rules.contains(rule)) c.rules.add(rule);
            return "";
        });
        d.undo(t, "rule", a -> {
            DeviceSim.Acl c = d.acls.get(Integer.parseInt(d.ctx().arg));
            if (c != null && a.length > 0) {
                for (int i = c.rules.size() - 1; i >= 0; i--) {
                    if (c.rules.get(i).startsWith("rule " + a[0] + " ")) c.rules.remove(i);
                }
            }
            return "";
        });
        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
    }

    private void aaaCmds() {
        Map<String, DeviceSim.Cmd> t = d.aaaTbl;
        d.reg(t, "local-user", a -> localUserCmd(a));
        d.undo(t, "local-user", a -> {
            if (a.length > 0) d.users.remove(a[0]);
            return "";
        });
        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
    }

    private void uiCmds() {
        Map<String, DeviceSim.Cmd> t = d.uiTbl;
        d.reg(t, "authentication-mode", a -> "");
        d.reg(t, "protocol inbound", a -> "");
        d.reg(t, "user-role", a -> "");
        d.reg(t, "idle-timeout", a -> "");
        d.reg(t, "screen-length", a -> "");
        d.reg(t, "history-command", a -> "");
        d.reg(t, "quit", a -> {
            d.pop();
            return "";
        });
        d.reg(t, "return", a -> {
            d.popAll();
            return "";
        });
    }

    // ================== display 命令 ==================

    private void dispCmds() {
        Map<String, DeviceSim.Cmd> t = d.dispTbl;

        d.reg(t, "display version", a -> SimText.version(hw, d.name()));
        d.reg(t, "display clock", a -> "  " + d.stamp() + nl()
                + "  Time Zone(China-Standard-Time) : UTC+08:00" + nl());
        d.reg(t, "display users", a -> SimText.users());
        d.reg(t, "display logbuffer", a -> SimText.logbuffer(hw));
        d.reg(t, "display trapbuffer", a -> SimText.logbuffer(hw));
        d.reg(t, "display device", a -> SimText.device(hw, d.name()));
        d.reg(t, "display cpu-usage", a -> SimText.cpu(hw));
        d.reg(t, "display memory-usage", a -> SimText.memory(hw));
        d.reg(t, "display memory", a -> SimText.memory(hw));
        d.reg(t, "display fan", a -> SimText.fan(hw));
        d.reg(t, "display power", a -> SimText.power(hw));
        d.reg(t, "display environment", a -> SimText.environment(hw));
        d.reg(t, "display transceiver interface", a -> SimText.transceiver(hw));
        d.reg(t, "display startup", a -> SimText.startup(hw, d.name()));

        d.reg(t, "display current-configuration", a -> configText());
        d.reg(t, "display saved-configuration", a -> configText());
        d.reg(t, "display this", a -> thisText());

        d.reg(t, "display interface brief", a -> briefText());
        d.reg(t, "display interface description", a -> ifDescText());
        d.reg(t, "display interface", a -> {
            if (a.length < 1) return d.needMore("display interface");
            DeviceSim.Ifc f = d.findIf(a[0]);
            if (f == null) return badToken("display interface " + a[0], a[0]);
            return SimText.interfaceDetail(hw, f.name, f.desc, f.ip.isEmpty() ? "" : f.ip,
                    !f.adminUp || !f.linkUp);
        });

        d.reg(t, "display ip routing-table", a -> routeText());
        d.reg(t, "display ip interface brief", a -> ipBriefText());
        d.reg(t, "display arp", a -> SimText.arp(hw));
        d.reg(t, "display mac-address", a -> SimText.mac(hw));
        d.reg(t, "display vlan", a -> vlanText(a));
        if (hw) d.reg(t, "display port vlan", a -> portVlanText());
        d.reg(t, "display stp brief", a -> stpText());
        d.reg(t, "display stp", a -> stpDetailText());

        if (hw) {
            d.reg(t, "display lldp neighbor brief", a -> lldpText());
            d.reg(t, "display lldp neighbor", a -> lldpText());
            d.reg(t, "display stack", a -> stackText());
            d.reg(t, "display esn", a -> esnText());
            d.reg(t, "display ssh user-information", a -> sshUserText());
        } else {
            d.reg(t, "display lldp neighbor-information", a -> lldpText());
            d.reg(t, "display lldp neighbor-information verbose", a -> lldpText());
            d.reg(t, "display irf", a -> stackText());
            d.reg(t, "display boot-loader", a -> bootLoaderText());
        }

        d.reg(t, "display ssh server status", a -> sshText());
        d.reg(t, "display telnet server status", a -> telnetText());
        d.reg(t, "display ntp-service status", a -> ntpText());
        d.reg(t, "display ntp-service sessions", a -> ntpSessions());

        d.reg(t, "display snmp-agent community", a -> snmpCommunityText());
        d.reg(t, "display snmp-agent sys-info", a -> snmpSysInfoText(a));
        d.reg(t, "display snmp-agent target-host", a -> snmpTargetText());
        d.reg(t, "display snmp-agent group", a -> snmpGroupText());
        d.reg(t, "display snmp-agent usm-user", a -> "");
        d.reg(t, "display snmp-agent statistics", a -> SimText.snmpStatistics(hw));
        d.reg(t, "display snmp-agent trap-list", a -> SimText.snmpTrapList(hw));
        d.reg(t, "display snmp-agent mib-view", a -> SimText.snmpMibView(hw));
        d.reg(t, "display snmp-agent trap queue", a -> SimText.snmpTrapQueue(hw));
        d.reg(t, "display snmp-agent local-engineid", a -> "SNMP local engine ID: " + d.engineId + nl());
        if (!hw) d.reg(t, "display snmp-agent status", a -> SimText.snmpStatus(hw));

        d.reg(t, "display acl", a -> aclText(a));
        d.reg(t, "display local-user", a -> localUserText());
        d.reg(t, "display user-interface", a -> uiText());
    }

    // ================== 配置回显 ==================

    private String thisText() {
        String kind = d.ctx().kind;
        if ("interface".equals(kind)) {
            StringBuilder b = new StringBuilder("#" + nl());
            b.append(ifBlock(d.findIf(d.ctx().arg)));
            return b.append("return" + nl()).toString();
        }
        if ("vlan".equals(kind)) {
            StringBuilder b = new StringBuilder("#" + nl());
            b.append(vlanBlock(d.vlans.get(Integer.parseInt(d.ctx().arg))));
            return b.append("return" + nl()).toString();
        }
        if ("acl".equals(kind)) {
            StringBuilder b = new StringBuilder("#" + nl());
            b.append(aclBlock(d.acls.get(Integer.parseInt(d.ctx().arg))));
            return b.append("return" + nl()).toString();
        }
        if ("aaa".equals(kind)) return aaaBlock() + "return" + nl();
        if ("ui".equals(kind)) return uiBlock() + "return" + nl();
        return configText();
    }

    private String configText() {
        StringBuilder b = new StringBuilder("#" + nl());
        b.append(hw ? " version V200R019C10SPC500" + nl()
                : " version 7.1.070, Release 6126P02" + nl());
        b.append("#" + nl());
        b.append(" sysname " + d.name() + nl());
        b.append("#" + nl());

        if (hw) {
            StringBuilder v = new StringBuilder();
            int vn = 0;
            for (Integer id : d.vlans.keySet()) {
                if (id == 1) continue;
                vn++;
                if (v.length() > 0) v.append(' ');
                v.append(id);
            }
            if (vn == 1) b.append(" vlan " + v.toString() + nl() + "#" + nl());
            else if (vn > 1) b.append(" vlan batch " + v.toString() + nl() + "#" + nl());
            b.append(" stp mode rstp" + nl());
            b.append(d.stpOn ? " stp enable" + nl() : "");
            b.append("#" + nl());
            b.append(d.lldpOn ? " lldp enable" + nl() : "");
            b.append(d.infoCenterOn ? " info-center enable" + nl() : "");
            b.append("#" + nl());

            for (DeviceSim.Acl c : d.acls.values()) {
                if (c.rules.isEmpty()) continue;
                b.append(aclBlock(c));
            }
            b.append(aaaBlock());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                b.append(ifBlock(f));
            }
            // SNMP
            if (d.snmpOn) {
                b.append(" snmp-agent" + nl());
                b.append(" snmp-agent local-engineid " + d.engineId + nl());
                b.append(" snmp-agent sys-info version " + d.snmpVer + nl());
                if (!d.snmpContact.isEmpty()) b.append(" snmp-agent sys-info contact " + d.snmpContact + nl());
                if (!d.snmpLocation.isEmpty()) b.append(" snmp-agent sys-info location " + d.snmpLocation + nl());
                for (DeviceSim.Community c : d.comms.values()) {
                    b.append(" snmp-agent community " + c.access + " cipher %^%#Kp2x9vNq7Rt4Yw1Z%^%# alias "
                            + c.name + nl());
                }
                for (DeviceSim.TrapHost h : d.traps) {
                    b.append(" snmp-agent target-host trap address udp-domain " + h.ip
                            + (hw ? " params securityname cipher %^%#" + h.sec + "%^%#" : " params securityname " + h.sec)
                            + " " + h.ver + nl());
                }
                if (d.trapOn) b.append(" snmp-agent trap enable" + nl());
                if (!d.trapSource.isEmpty()) b.append(" snmp-agent trap source " + d.trapSource + nl());
                b.append("#" + nl());
            }
            if (d.ntpOn) {
                b.append(" ntp-service unicast-server " + d.ntpServer + nl() + "#" + nl());
            }
            if (d.sshOn) b.append(" stelnet server enable" + nl());
            if (!d.telnetOn) b.append(" undo telnet server enable" + nl());
            if (d.dhcpOn) b.append(" dhcp enable" + nl());
            b.append("#" + nl());

            for (String r : d.staticRoutes) {
                String[] p = r.split(" ");
                b.append(" ip route-static " + p[0] + " 0.0.0.0 " + p[1] + nl());
            }
            b.append("#" + nl());
            b.append("user-interface con 0" + nl());
            b.append(" authentication-mode password" + nl());
            b.append("user-interface vty 0 4" + nl());
            b.append(" authentication-mode aaa" + nl());
            b.append(" protocol inbound " + (d.sshOn ? "ssh" : "all") + nl());
        } else {
            for (DeviceSim.Vlan v : d.vlans.values()) {
                if (v.id == 1) continue;
                b.append(vlanBlock(v));
            }
            b.append(" stp global enable" + nl());
            b.append("#" + nl());
            if (d.lldpOn) b.append(" lldp global enable" + nl());
            if (d.infoCenterOn) b.append(" info-center enable" + nl());
            b.append("#" + nl());
            for (DeviceSim.Acl c : d.acls.values()) {
                if (c.rules.isEmpty()) continue;
                b.append(aclBlock(c));
            }
            b.append(aaaBlock());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                b.append(ifBlock(f));
            }
            if (d.snmpOn) {
                b.append("snmp-agent" + nl());
                b.append(" snmp-agent sys-info version " + d.snmpVer.replace(" ", " ") + nl());
                if (!d.snmpContact.isEmpty()) b.append(" snmp-agent sys-info contact " + d.snmpContact + nl());
                if (!d.snmpLocation.isEmpty()) b.append(" snmp-agent sys-info location " + d.snmpLocation + nl());
                for (DeviceSim.Community c : d.comms.values()) {
                    b.append(" snmp-agent community " + c.access + " simple " + c.name + nl());
                }
                for (DeviceSim.TrapHost h : d.traps) {
                    b.append(" snmp-agent target-host trap address udp-domain " + h.ip
                            + " params securityname " + h.sec + " " + h.ver + nl());
                }
                if (d.trapOn) b.append(" snmp-agent trap enable" + nl());
                b.append("#" + nl());
            }
            if (d.ntpOn) b.append("ntp-service unicast-server " + d.ntpServer + nl() + "#" + nl());
            if (d.sshOn) b.append("ssh server enable" + nl());
            if (!d.telnetOn) b.append("undo telnet server enable" + nl());
            if (d.dhcpOn) b.append("dhcp enable" + nl());
            b.append("#" + nl());
            for (String r : d.staticRoutes) {
                String[] p = r.split(" ");
                b.append(" ip route-static " + p[0] + " 0 " + p[1] + nl());
            }
            b.append("#" + nl());
            b.append(uiBlock());
        }
        b.append("#" + nl());
        b.append("return" + nl());
        return b.toString();
    }

    private String ifBlock(DeviceSim.Ifc f) {
        if (f == null) return "";
        StringBuilder b = new StringBuilder();
        b.append("interface " + f.name + nl());
        if (!f.desc.isEmpty()) b.append(" description " + f.desc + nl());
        if (!f.ip.isEmpty()) b.append(" ip address " + f.ip + " " + f.mask + nl());
        if (f.phys) {
            boolean def = "access".equals(f.mode) && f.pvid == 1;
            if (!def) {
                b.append(" port link-type " + f.mode + nl());
                if ("trunk".equals(f.mode)) {
                    b.append(hw ? " port trunk allow-pass vlan " + f.trunk + nl()
                            : " port trunk permit vlan " + f.trunk + nl());
                } else if (f.pvid != 1) {
                    b.append(hw ? " port default vlan " + f.pvid + nl()
                            : " port access vlan " + f.pvid + nl());
                }
            }
            if (!f.adminUp) b.append(" shutdown" + nl());
        }
        b.append("#" + nl());
        return b.toString();
    }

    private String vlanBlock(DeviceSim.Vlan v) {
        if (v == null) return "";
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("vlan " + v.id + nl());
            if (!v.desc.isEmpty() && v.id != 1) b.append(" description " + v.desc + nl());
        } else {
            b.append("vlan " + v.id + nl());
            if (!v.desc.isEmpty() && v.id != 1) b.append(" description " + v.desc + nl());
        }
        b.append("#" + nl());
        return b.toString();
    }

    private String aclBlock(DeviceSim.Acl c) {
        if (c == null) return "";
        StringBuilder b = new StringBuilder();
        boolean adv = c.kind.toLowerCase().startsWith("adv");
        b.append(hw ? "acl number " + c.id + nl()
                : "acl " + (adv ? "advanced " : "basic ") + c.id + nl());
        for (String r : c.rules) b.append(" " + r + nl());
        b.append("#" + nl());
        return b.toString();
    }

    private String aaaBlock() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("aaa" + nl());
            for (DeviceSim.LocalUser u : d.users.values()) {
                b.append("  local-user " + u.name + " password irreversible-cipher ********" + nl());
                b.append("  local-user " + u.name + " privilege level " + u.priv + nl());
                b.append("  local-user " + u.name + " service-type " + u.service + nl());
            }
            b.append("#" + nl());
        } else {
            for (DeviceSim.LocalUser u : d.users.values()) {
                b.append("local-user " + u.name + " class manage" + nl());
                b.append(" password simple ********" + nl());
                b.append(" service-type " + u.service + nl());
                b.append(" authorization-attribute user-role " + u.priv + nl());
                b.append("#" + nl());
            }
        }
        return b.toString();
    }

    private String uiBlock() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("user-interface con 0" + nl());
            b.append(" authentication-mode password" + nl());
            b.append("user-interface vty 0 4" + nl());
            b.append(" authentication-mode aaa" + nl());
        } else {
            b.append("line class console" + nl());
            b.append(" authentication-mode password" + nl());
            b.append("line class vty" + nl());
            b.append(" authentication-mode scheme" + nl());
            b.append(" user-role network-admin" + nl());
        }
        b.append("#" + nl());
        return b.toString();
    }

    // ================== 接口类显示 ==================

    private String briefText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("PHY: Physical" + nl());
            b.append("*down: administratively down" + nl());
            b.append("(l): loopback" + nl());
            b.append("(s): spoofing" + nl());
            b.append("(b): BFD down" + nl());
            b.append("(e): ETHOAM down" + nl());
            b.append("(d): Dampening Suppressed" + nl());
            b.append("Interface                   PHY     Protocol InUti OutUti   inErrors  outErrors" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                String phy = !f.adminUp ? "*down" : (f.linkUp ? "up" : "down");
                String pro = (!f.adminUp || !f.linkUp) ? "down" : "up";
                b.append(pad(shortIfLong(f.name), 28) + pad(phy, 8) + pad(pro, 9)
                        + rpad(f.linkUp ? f.inUti + "%" : "0%", 5)
                        + rpad(f.linkUp ? f.outUti + "%" : "0%", 6)
                        + rpad("0", 10) + rpad("0", 11) + nl());
            }
            b.append(pad("NULL0", 28) + pad("up", 8) + pad("up(s)", 9) + rpad("0%", 5) + rpad("0%", 6)
                    + rpad("0", 10) + rpad("0", 11) + nl());
        } else {
            b.append("Brief information on interfaces in bridge mode:" + nl());
            b.append("Link: ADM - administratively down; Stby - standby" + nl());
            b.append("Speed: (a) - auto" + nl());
            b.append("Duplex: (a)/A - auto; H - half; F - full" + nl());
            b.append("Type: A - access; T - trunk; H - hybrid" + nl());
            b.append("Interface            Link Speed   Duplex Type PVID Description" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                if (!f.phys) continue;
                String link = !f.adminUp ? "ADM" : (f.linkUp ? "UP" : "DOWN");
                boolean on = f.adminUp && f.linkUp;
                String sp = on ? "1G(a)" : "auto";
                String dup = on ? "F(a)" : "A";
                String type = "trunk".equals(f.mode) ? "T" : "hybrid".equals(f.mode) ? "H" : "A";
                b.append(pad(d.shortIf(f.name), 21) + pad(link, 6) + pad(sp, 8) + pad(dup, 7)
                        + pad(type, 5) + pad(String.valueOf(f.pvid), 5)
                        + (f.desc.isEmpty() ? "--" : f.desc) + nl());
            }
        }
        return b.toString();
    }

    private String ifDescText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("Interface                     PHY     Protocol Description" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                String phy = !f.adminUp ? "*down" : (f.linkUp ? "up" : "down");
                b.append(pad(f.name, 30) + pad(phy, 8) + pad((!f.adminUp || !f.linkUp) ? "down" : "up", 9)
                        + (f.desc.isEmpty() ? "--" : f.desc) + nl());
            }
        } else {
            b.append("Interface            Link Speed   Duplex Type PVID Description" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                if (!f.phys) continue;
                String link = !f.adminUp ? "ADM" : (f.linkUp ? "UP" : "DOWN");
                String type = "trunk".equals(f.mode) ? "T" : "A";
                b.append(pad(d.shortIf(f.name), 21) + pad(link, 6) + pad(f.linkUp ? "1G(a)" : "auto", 8)
                        + pad(f.linkUp ? "F(a)" : "A", 7) + pad(type, 5) + pad(String.valueOf(f.pvid), 5)
                        + (f.desc.isEmpty() ? "--" : f.desc) + nl());
            }
        }
        return b.toString();
    }

    private String ipBriefText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("Interface                         IP Address/Mask      Physical   Protocol" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                if (f.ip.isEmpty()) continue;
                b.append(pad(f.name, 34) + pad(f.ip + "/" + maskToPrefix(f.mask), 21)
                        + pad(f.linkUp ? "up" : "down", 11) + (f.linkUp ? "up" : "down") + nl());
            }
        } else {
            b.append("*down: administratively down" + nl());
            b.append("Interface             Physical Protocol IP Address      Description" + nl());
            for (DeviceSim.Ifc f : d.ifs.values()) {
                if (f.ip.isEmpty()) continue;
                b.append(pad(f.name, 22) + pad(f.linkUp ? "up" : "down", 9)
                        + pad(f.linkUp ? "up" : "down", 9)
                        + pad(f.ip + "/" + maskToPrefix(f.mask), 16)
                        + (f.desc.isEmpty() ? "--" : f.desc) + nl());
            }
        }
        return b.toString();
    }

    private String portVlanText() {
        StringBuilder b = new StringBuilder();
        b.append("Port                     Link Type    PVID  Trunk VLAN List" + nl());
        b.append("---------------------------------------------------------------------------" + nl());
        for (DeviceSim.Ifc f : d.ifs.values()) {
            if (!f.phys) continue;
            b.append(pad(shortIfLong(f.name), 25) + pad(f.mode, 13) + pad(String.valueOf(f.pvid), 6)
                    + ("trunk".equals(f.mode) ? f.trunk : "-") + nl());
        }
        return b.toString();
    }

    private String vlanText(String[] a) {
        StringBuilder b = new StringBuilder();
        if (a.length > 0) {
            String id = a[0].replaceAll("[^0-9]", "");
            DeviceSim.Vlan v = id.isEmpty() ? null : d.vlans.get(Integer.parseInt(id));
            if (v == null) return "Error: The VLAN does not exist." + nl();
            if (hw) {
                b.append("---------------------" + nl());
                b.append("VLAN ID : " + v.id + nl());
                b.append("VLAN Type : Common" + nl());
                b.append("Description : " + (v.desc.isEmpty() ? String.format("VLAN %04d", v.id) : v.desc) + nl());
                b.append("Status : Enable" + nl());
                b.append("Property : default" + nl());
                b.append("---------------------" + nl());
                b.append("Untagged Port:  " + vlanPorts(v.id, false) + nl());
                b.append("Tagged Port:    " + vlanPorts(v.id, true) + nl());
            } else {
                b.append("VLAN ID: " + v.id + nl());
                b.append("  VLAN type: " + (v.id == 1 ? "Default VLAN" : "Static") + nl());
                b.append("  Description: " + (v.desc.isEmpty() ? String.format("VLAN %04d", v.id) : v.desc) + nl());
                b.append("  Tagged ports:   " + vlanPorts(v.id, true) + nl());
                b.append("  Untagged ports: " + vlanPorts(v.id, false) + nl());
            }
            return b.toString();
        }
        if (hw) {
            b.append("The total number of VLANs is " + d.vlans.size() + nl() + nl());
            b.append("VID  Status  Property      MAC-LRN  Statistics  Description     VLAN-Type" + nl());
            for (DeviceSim.Vlan v : d.vlans.values()) {
                b.append(pad(String.valueOf(v.id), 5) + pad("enable", 8) + pad("default", 14)
                        + pad("enable", 9) + pad("disable", 12)
                        + pad(v.desc.isEmpty() ? String.format("VLAN %04d", v.id) : v.desc, 16)
                        + "common" + nl());
            }
        } else {
            b.append(" Total number of VLANs: " + d.vlans.size() + nl());
            for (DeviceSim.Vlan v : d.vlans.values()) {
                b.append(nl());
                b.append("VLAN ID: " + v.id + nl());
                b.append("  VLAN type: " + (v.id == 1 ? "Default VLAN" : "Static") + nl());
                b.append("  Description: " + (v.desc.isEmpty() ? String.format("VLAN %04d", v.id) : v.desc) + nl());
                b.append("  Tagged ports:   " + vlanPorts(v.id, true) + nl());
                b.append("  Untagged ports: " + vlanPorts(v.id, false) + nl());
            }
        }
        return b.toString();
    }

    private String vlanPorts(int vid, boolean tagged) {
        StringBuilder b = new StringBuilder();
        for (DeviceSim.Ifc f : d.ifs.values()) {
            if (!f.phys) continue;
            boolean in;
            if (tagged) in = "trunk".equals(f.mode) && (" " + f.trunk + " ").contains(" " + vid + " ");
            else in = !"trunk".equals(f.mode) && f.pvid == vid;
            if (!in) continue;
            if (b.length() > 0) b.append("  ");
            b.append(hw ? shortIfLong(f.name) : d.shortIf(f.name));
        }
        return b.length() == 0 ? "None" : b.toString();
    }

    private String stpText() {
        if (!d.stpOn) {
            return "Protocol Status :disabled" + nl()
                    + "Protocol Std.    :IEEE 802.1s" + nl()
                    + "Version          :3" + nl();
        }
        return SimText.stpBrief(hw);
    }

    private String stpDetailText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("-------[CIST Global Info][Mode RSTP]-------" + nl());
            b.append("CIST Bridge         :32768.00e0-fc12-3456" + nl());
            b.append("Bridge Times        :Hello 2s MaxAge 20s FwDly 15s MaxHop 20" + nl());
            b.append("CIST Root/ERPC      :32768.00e0-fc12-3344 / 20000" + nl());
            b.append("CIST RegRoot/IRPC   :32768.00e0-fc12-3456 / 0" + nl());
            b.append("CIST RootPortId     :128.2" + nl());
            b.append("BPDU-Protection     :Disabled" + nl());
            b.append("TC or TCN received  :12" + nl());
            b.append("Time since last TC  :0 days 1h:12m:33s" + nl());
        } else {
            b.append("-------[CIST Global Info][Mode RSTP]-------" + nl());
            b.append("CIST Bridge         :32768.00e0-fc12-3456" + nl());
            b.append("Config Times        :Hello 2s MaxAge 20s FwDly 15s MaxHop 20" + nl());
            b.append("Active Times        :Hello 2s MaxAge 20s FwDly 15s MaxHop 20" + nl());
            b.append("CIST Root/ERPC      :32768.00e0-fc12-3344 / 20000" + nl());
            b.append("CIST RegRoot/IRPC   :32768.00e0-fc12-3456 / 0" + nl());
            b.append("TC or TCN received  :12" + nl());
        }
        return b.toString();
    }

    private String lldpText() {
        if (!d.lldpOn) return "";
        return SimText.lldp(hw);
    }

    private String stackText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("Stack topology type : Link Stack" + nl());
            b.append("System MAC : 00e0-fc12-3456" + nl());
            b.append("MAC switch delay time: 2 min" + nl());
            b.append("slot#  role    Mac address     Priority  Device type" + nl());
            b.append("------ ------ ---------------- -------- -----------" + nl());
            b.append("0      Master 00e0-fc12-3456   100      S5720-28X-SI" + nl());
            b.append("1      Standby 00e0-fc12-345a  100      S5720-28X-SI" + nl());
        } else {
            b.append("MemberID    Role    Priority  CPU-Mac         Description" + nl());
            b.append("1           Master  1         00e0-fc12-3456  S5130S-28P-EI" + nl());
            b.append("2           Standby 1         00e0-fc12-345a  S5130S-28P-EI" + nl());
            b.append("------------------------------------------------------------------------" + nl());
            b.append("Bridge MAC of the IRF system    : 00e0-fc12-3456" + nl());
        }
        return b.toString();
    }

    private String esnText() {
        return "ESN of slot 0" + nl() + "  ESN     : 2102354025N1000123" + nl()
                + "  BarCode : 2102354025N1000123" + nl();
    }

    private String bootLoaderText() {
        return "Current software images:" + nl()
                + "  flash:/s5130s_ei-cmw710-system-r6126p02.bin" + nl() + nl()
                + "Main startup software images:" + nl()
                + "  flash:/s5130s_ei-cmw710-system-r6126p02.bin" + nl() + nl()
                + "Backup startup software images:" + nl() + "  None" + nl();
    }

    private String sshUserText() {
        StringBuilder b = new StringBuilder();
        b.append("  User Name  Config      Effective   IsPublicKey    Authentication-type" + nl());
        for (DeviceSim.LocalUser u : d.users.values()) {
            b.append("  " + pad(u.name, 11) + pad("RSA", 12) + pad("RSA", 12) + pad("80000-13:1.3", 16)
                    + "password" + nl());
        }
        return b.toString();
    }

    // ================== 服务类显示 ==================

    private String sshText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append(" SSH version                         :1.99" + nl());
            b.append(" SSH authentication-type default     :password" + nl());
            b.append(" SSH session timeout(server)         :60 minutes" + nl());
            b.append(" SSH server key generating interval  :0 hours" + nl());
            b.append(" SSH server max connections          :5" + nl());
            b.append(" SSH server ports                    :22" + nl());
            b.append(" SFTP IPv4 server                    :" + (d.sshOn ? "Enabled" : "Disabled") + nl());
            b.append(" SFTP IPv6 server                    :Disabled" + nl());
            b.append(" STELNET IPv4 server                 :" + (d.sshOn ? "Enabled" : "Disabled") + nl());
            b.append(" STELNET IPv6 server                 :Disabled" + nl());
        } else {
            b.append(" SSH server: " + (d.sshOn ? "Enabled" : "Disabled") + nl());
            b.append(" SSH authentication-timeout: 60 second(s)" + nl());
            b.append(" SSH server key pair:" + nl());
            b.append("   server-key: " + (d.sshOn ? "Present" : "Not configured") + nl());
            b.append(" SSH server versions:" + nl());
            b.append("   v1: Disabled" + nl());
            b.append("   v2: " + (d.sshOn ? "Enabled" : "Disabled") + nl());
        }
        return b.toString();
    }

    private String telnetText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append(" TELNET IPv4 server                       :" + (d.telnetOn ? "Enable" : "Disable") + nl());
            b.append(" TELNET IPv6 server                       :Disable" + nl());
            b.append(" TELNET server port                       :23" + nl());
        } else {
            b.append(" TELNET server: " + (d.telnetOn ? "Enabled" : "Disabled") + nl());
            b.append(" TELNET server port: 23" + nl());
        }
        return b.toString();
    }

    private String ntpText() {
        StringBuilder b = new StringBuilder();
        boolean sync = d.ntpOn;
        if (hw) {
            b.append(" clock status: " + (sync ? "synchronized" : "unsynchronized") + nl());
            b.append(" clock stratum: " + (sync ? "3" : "16") + nl());
            b.append(" reference clock ID: " + (sync ? d.ntpServer : "0.0.0.0") + nl());
            b.append(" nominal frequency: 100.0000 Hz" + nl());
            b.append(" actual frequency: 100.0000 Hz" + nl());
            b.append(" clock precision: 2^18" + nl());
            b.append(" clock offset: " + (sync ? "0.1234 ms" : "0.0000 ms") + nl());
            b.append(" root delay: " + (sync ? "1.83 ms" : "0.00 ms") + nl());
            b.append(" root dispersion: " + (sync ? "12.34 ms" : "0.00 ms") + nl());
            b.append(" peer dispersion: " + (sync ? "8.76 ms" : "0.00 ms") + nl());
            b.append(" reference time: " + (sync
                    ? "09:20:41.000 UTC Jan 1 2027 (DF0A1B2C.00000000)"
                    : "00000000.00000000 00:00:00.000 UTC Jan 1 1900 (00)") + nl());
            b.append(" synchronization state: " + (sync ? "normal" : "clock unsynchronized") + nl());
        } else {
            b.append(" Clock status: " + (sync ? "synchronized" : "unsynchronized") + nl());
            b.append(" Clock stratum: " + (sync ? "3" : "16") + nl());
            b.append(" Reference clock ID: " + (sync ? d.ntpServer : "0.0.0.0") + nl());
            b.append(" Nominal frequency: 100.0000 Hz" + nl());
            b.append(" Actual frequency: 100.0000 Hz" + nl());
            b.append(" Clock precision: 2^18" + nl());
            b.append(" Clock offset: " + (sync ? "0.1234 ms" : "0.0000 ms") + nl());
            b.append(" Root delay: " + (sync ? "1.83 ms" : "0.00 ms") + nl());
            b.append(" Root dispersion: " + (sync ? "12.34 ms" : "0.00 ms") + nl());
            b.append(" Peer dispersion: " + (sync ? "8.76 ms" : "0.00 ms") + nl());
            b.append(" Reference time: " + (sync
                    ? "09:20:41.000 UTC Jan 1 2027 (DF0A1B2C.00000000)"
                    : "00:00:00.000 UTC Jan 1 1900 (00000000.00000000)") + nl());
            b.append(" Synchronization state: " + (sync ? "Clock set by NTP." : "Clock is unsynchronized.") + nl());
        }
        return b.toString();
    }

    private String ntpSessions() {
        StringBuilder b = new StringBuilder();
        if (!d.ntpOn) {
            return hw ? " The number of associations : 0" + nl()
                    : " Total number of associations: 0" + nl();
        }
        if (hw) {
            b.append("  source          reference     stra  reach  poll  now  offset   delay  disper" + nl());
            b.append("  -------------------------------------------------------------------------------" + nl());
            b.append("  " + pad(d.ntpServer, 16) + pad(d.ntpServer, 14) + pad("3", 6) + pad("377", 7)
                    + pad("64", 6) + pad("64", 5) + rpad("0.12", 9) + rpad("1.83", 7) + rpad("8.76", 7) + nl());
        } else {
            b.append("    source          reference      stra  reach  poll  now  offset   delay  disper" + nl());
            b.append("  ---------------------------------------------------------------------------------" + nl());
            b.append("  " + pad(d.ntpServer, 16) + pad(d.ntpServer, 15) + pad("3", 6) + pad("377", 7)
                    + pad("64", 6) + pad("64", 5) + rpad("0.12", 9) + rpad("1.83", 7) + rpad("8.76", 7) + nl());
        }
        return b.toString();
    }

    // ================== SNMP 显示 ==================

    private String snmpCommunityText() {
        StringBuilder b = new StringBuilder();
        if (d.comms.isEmpty()) {
            return hw ? "" : "";
        }
        int i = 0;
        for (DeviceSim.Community c : d.comms.values()) {
            i++;
            if (hw) {
                b.append("Community name: %^%#" + mask(c.name) + "%^%#" + nl());
                b.append("Group name: %^%#" + mask(c.name) + "%^%#" + nl());
                b.append("Alias name:" + c.name + nl());
                if (c.acl != null && !c.acl.isEmpty()) b.append("Acl: " + c.acl + nl());
                b.append("Storage-type: nonVolatile" + nl() + nl());
            } else {
                b.append("Community name: " + c.name + nl());
                b.append("Group name: " + c.name + nl());
                if (c.acl != null && !c.acl.isEmpty()) b.append("ACL:" + c.acl + nl());
                b.append("Storage-type: nonVolatile" + nl() + nl());
            }
        }
        if (hw) b.append("Total number is " + i + nl());
        else b.append("Total number of communities: " + i + nl());
        return b.toString();
    }

    private static String mask(String name) {
        String base = "Kp2x9vNq7Rt4Yw1Z" + name;
        return base.length() > 20 ? base.substring(0, 20) : base;
    }

    private String snmpSysInfoText(String[] a) {
        StringBuilder b = new StringBuilder();
        String what = a.length > 0 ? a[0].toLowerCase() : "";
        boolean all = what.isEmpty() || "all".startsWith(what);
        boolean contact = all || "contact".startsWith(what);
        boolean location = all || "location".startsWith(what);
        boolean version = all || "version".startsWith(what);
        if (contact) {
            b.append("The contact person for this managed node:" + nl());
            b.append(d.snmpContact.isEmpty() ? "" : d.snmpContact + nl());
            if (!location && !version) return b.toString();
        }
        if (location) {
            b.append("The physical location of this node:" + nl());
            b.append(d.snmpLocation.isEmpty() ? "" : d.snmpLocation + nl());
            if (!version) return b.toString();
        }
        if (version) {
            b.append("SNMP version running in the system:" + nl());
            StringBuilder v = new StringBuilder();
            for (String s : d.snmpVer.split(" ")) {
                if (s.trim().isEmpty()) continue;
                if (v.length() > 0) v.append(' ');
                v.append("v2c".equals(s) ? "SNMPv2c" : "v1".equals(s) ? "SNMPv1" : "SNMPv3");
            }
            b.append(v.toString() + nl());
        }
        return b.toString();
    }

    private String snmpTargetText() {
        StringBuilder b = new StringBuilder();
        int i = 0;
        for (DeviceSim.TrapHost h : d.traps) {
            i++;
            if (hw) {
                b.append("Target-host NO. " + i + nl());
                b.append("---------------------------------------------------------------------------" + nl());
                b.append("Host name                        : __target_host_" + i + "_" + (8000 + i) + nl());
                b.append("IP address                       : " + h.ip + nl());
                b.append("Source interface                 : " + (d.trapSource.isEmpty() ? "-" : d.trapSource) + nl());
                b.append("VPN instance                     : -" + nl());
                b.append("Security name                    : %^%#" + mask(h.sec) + "%^%#" + nl());
                b.append("Port                             : " + h.port + nl());
                b.append("Type                             : trap" + nl());
                b.append("Version                          : " + h.ver + nl());
                b.append("Level                            : No auth No priv" + nl());
                b.append("NMS type                         : NMS" + nl());
                b.append("With ext vb                      : No" + nl());
                b.append("Notification filter profile name : -" + nl());
                b.append("Heart beat required              : No" + nl());
            } else {
                b.append("Target host NO: " + i + nl());
                b.append("  Target host address       : " + h.ip + nl());
                b.append("  Target host port          : " + h.port + nl());
                b.append("  Target host security name : " + h.sec + nl());
                b.append("  Target host version       : " + h.ver + nl());
                b.append("  Target host type          : trap" + nl());
                b.append("  Target host source        : " + (d.trapSource.isEmpty() ? "-" : d.trapSource) + nl());
            }
        }
        if (i == 0) return hw ? "Total number of trap target hosts: 0" + nl()
                : "Total number of target hosts: 0" + nl();
        return b.toString();
    }

    private String snmpGroupText() {
        StringBuilder b = new StringBuilder();
        if (d.comms.isEmpty()) return "";
        int i = 0;
        for (DeviceSim.Community c : d.comms.values()) {
            i++;
            String group = c.name;
            if (hw) {
                b.append("Group name: " + group + nl());
                b.append("Security model: v2c noAuthnoPriv" + nl());
                b.append("Readview: ViewDefault" + nl());
                b.append("Writeview: <no specified>" + nl());
                b.append("Notifyview: <no specified>" + nl());
                b.append("Storage-type: nonVolatile" + nl() + nl());
            } else {
                b.append("Group name: " + group + nl());
                b.append("  Security model: v2c noAuthnoPriv" + nl());
                b.append("  Readview: ViewDefault" + nl());
                b.append("  Writeview: <no specified>" + nl());
                b.append("  Notifyview: <no specified>" + nl());
                b.append("  Storage-type: nonVolatile" + nl() + nl());
            }
        }
        if (!hw) b.append("Total number of groups: " + i + nl());
        return b.toString();
    }

    // ================== ACL / 用户 / 线路 ==================

    private String aclText(String[] a) {
        StringBuilder b = new StringBuilder();
        if (a.length < 1) {
            for (DeviceSim.Acl c : d.acls.values()) b.append(aclBody(c));
            return b.toString();
        }
        String id = a[0].replaceAll("[^0-9]", "");
        DeviceSim.Acl c = id.isEmpty() ? null : d.acls.get(Integer.parseInt(id));
        if (c == null) return hw ? "Error: The ACL does not exist." + nl()
                : "% ACL " + a[0] + " does not exist." + nl();
        return aclBody(c);
    }

    private String aclBody(DeviceSim.Acl c) {
        StringBuilder b = new StringBuilder();
        b.append(hw ? c.kind + " ACL " + c.id : (c.kind.toLowerCase().startsWith("adv")
                ? "Advanced IPv4 ACL " : "Basic IPv4 ACL ") + c.id);
        b.append((", " + c.rules.size() + " rule" + (c.rules.size() == 1 ? "" : "s") + nl()));
        b.append("ACL's step is 5" + nl());
        for (String r : c.rules) b.append(" " + r + nl());
        return b.toString();
    }

    private String localUserText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("  User-name                      State  AuthMask  AdminLevel" + nl());
            for (DeviceSim.LocalUser u : d.users.values()) {
                b.append("  " + pad(u.name, 31) + pad("A", 7) + pad("A", 10) + u.priv + nl());
            }
        } else {
            b.append("Total number of local users: " + d.users.size() + nl());
            for (DeviceSim.LocalUser u : d.users.values()) {
                b.append("User name: " + u.name + nl());
                b.append("  State: Active" + nl());
                b.append("  Service type: " + u.service + nl());
                b.append("  User role: " + u.priv + nl());
                b.append("  Password: ******" + nl());
            }
        }
        return b.toString();
    }

    private String uiText() {
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("  Idx  Type     Tx/Rx    Modem Privi ActualPrivi Auth  Int" + nl());
            b.append("  0    CON 0    9600     -     15    15          P     -" + nl());
            b.append("  1    VTY 0              -     15    15          A     -" + nl());
            b.append("  2    VTY 1              -     15    15          A     -" + nl());
            b.append("  3    VTY 2              -     15    15          A     -" + nl());
        } else {
            b.append("  Idx  Type     Tx/Rx    Modem Privi Auth  Int" + nl());
            b.append("  0    CON 0    9600     -     3     N     -" + nl());
            b.append("  1    VTY 0              -     3     A     -" + nl());
            b.append("  2    VTY 1              -     3     A     -" + nl());
        }
        return b.toString();
    }

    private String localUserCmd(String[] a) {
        if (a.length < 1) return d.needMore("local-user");
        DeviceSim.LocalUser u = d.users.get(a[0]);
        if (u == null) {
            u = new DeviceSim.LocalUser();
            u.name = a[0];
            d.users.put(u.name, u);
        }
        for (int i = 1; i < a.length; i++) {
            String w = a[i].toLowerCase();
            if ("privilege".startsWith(w) && i + 2 < a.length) {
                u.priv = a[i + 2];
            } else if ("level".startsWith(w) && i + 1 < a.length) {
                u.priv = a[i + 1];
            } else if ("service-type".startsWith(w)) {
                StringBuilder b = new StringBuilder();
                for (int k = i + 1; k < a.length; k++) {
                    if ("password".startsWith(a[k].toLowerCase())) break;
                    if (b.length() > 0) b.append(' ');
                    b.append(a[k]);
                }
                if (b.length() > 0) u.service = b.toString();
            } else if ("user-role".startsWith(w) && i + 1 < a.length) {
                u.priv = a[i + 1];
            }
        }
        return "";
    }

    private String routeText() {
        List<String> dests = new ArrayList<String>();
        List<String> protos = new ArrayList<String>();
        List<String> pres = new ArrayList<String>();
        List<String> costs = new ArrayList<String>();
        List<String> nexts = new ArrayList<String>();
        List<String> ifs2 = new ArrayList<String>();
        for (DeviceSim.Ifc f : d.ifs.values()) {
            if (f.ip.isEmpty()) continue;
            String mask = f.mask == null ? "" : f.mask;
            int p = Integer.parseInt(maskToPrefix(mask));
            int net = 0;
            String[] o = f.ip.split("\\.");
            for (int i = 0; i < 4 && i < o.length; i++) net = (net << 8) | Integer.parseInt(o[i]);
            int v = p == 0 ? 0 : (0xFFFFFFFF << (32 - p));
            net = net & v;
            String dest = ((net >>> 24) & 0xFF) + "." + ((net >>> 16) & 0xFF) + "." + ((net >>> 8) & 0xFF)
                    + "." + (net & 0xFF) + "/" + p;
            dests.add(dest);
            protos.add("Direct");
            pres.add("0");
            costs.add("0");
            nexts.add("0.0.0.0");
            ifs2.add(f.name);
        }
        for (String r : d.staticRoutes) {
            String[] q = r.split(" ");
            String dest = q[0];
            if (dest.indexOf('/') < 0) dest = dest + "/32";
            dests.add(dest);
            protos.add("Static");
            pres.add("60");
            costs.add("0");
            nexts.add(q.length > 1 ? q[1] : "0.0.0.0");
            ifs2.add(ifs2.isEmpty() ? "-" : ifs2.get(0));
        }
        StringBuilder b = new StringBuilder();
        if (hw) {
            b.append("Route Flags: R - relay, D - download to fib" + nl());
            b.append("------------------------------------------------------------------------------" + nl());
            b.append("Routing Tables: Public" + nl());
            b.append("         Destinations : " + dests.size() + "        Routes : " + dests.size() + nl() + nl());
            b.append("Destination/Mask    Proto   Pre  Cost      Flags NextHop         Interface" + nl() + nl());
            for (int i = 0; i < dests.size(); i++) {
                b.append(rpad(dests.get(i), 20) + pad(protos.get(i), 8) + pad(pres.get(i), 5)
                        + pad(costs.get(i), 10) + pad("Direct".equals(protos.get(i)) ? "D" : "RD", 6)
                        + pad(nexts.get(i), 16) + ifs2.get(i) + nl());
            }
        } else {
            b.append("Routing Tables: Public" + nl());
            b.append("         Destinations : " + dests.size() + "        Routes : " + dests.size() + nl() + nl());
            b.append("Destination/Mask   Proto   Pre  Cost      NextHop         Interface" + nl());
            for (int i = 0; i < dests.size(); i++) {
                b.append(rpad(dests.get(i), 19) + pad(protos.get(i), 8) + pad(pres.get(i), 5)
                        + pad(costs.get(i), 10) + pad(nexts.get(i), 16) + ifs2.get(i) + nl());
            }
        }
        return b.toString();
    }

    /** 华为要求 28 列宽的名字原样输出，华三用短名 */
    private String shortIfLong(String name) {
        return hw ? name : d.shortIf(name);
    }
}
