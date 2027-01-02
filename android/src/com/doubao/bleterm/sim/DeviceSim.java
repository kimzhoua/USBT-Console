package com.doubao.bleterm.sim;

import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 虚拟 Console 设备（华为 VRP / 华三 Comware 7）。
 *
 * 纯 Java、不依赖 Android。命令按“视图 + 命令表”注册，支持词缩写、Tab 补全、? 帮助、
 * Incomplete / Unrecognized 报错并带 ^ 定位、`---- More ----` 分页、Ctrl+C、Y/N 确认、
 * 上下键历史，以及 `| include / exclude / begin` 过滤。
 *
 * 命令实现放在 {@link SimCatalog}，长文本素材放在 {@link SimText}。
 */
public final class DeviceSim {

    public interface Sink {
        void write(byte[] data);
    }

    static final Charset UTF8 = Charset.forName("UTF-8");
    static final String ESC = "\u001b";
    static final String RN = "\r\n";

    // ======================= 状态模型 =======================

    static final class Ifc {
        String name;
        String desc = "";
        String ip = "";
        String mask = "255.255.255.0";
        boolean phys;
        boolean adminUp = true;
        boolean linkUp = true;
        String mode = "access";
        int pvid = 1;
        String trunk = "1";
        String speed = "AUTO";
        String duplex = "AUTO";
        int inUti;
        int outUti;
    }

    static final class Vlan {
        int id;
        String desc = "";
    }

    static final class Community {
        String name;
        String access;
        String acl = "";
        String alias = "";
    }

    static final class TrapHost {
        String ip;
        String port = "162";
        String sec = "";
        String ver = "v2c";
        String src = "-";
    }

    static final class LocalUser {
        String name;
        String priv = "3";
        String service = "telnet ssh";
    }

    static final class Acl {
        int id;
        String kind = "Basic";
        List<String> rules = new ArrayList<String>();
    }

    static final class Ctx {
        String kind;
        String arg;

        Ctx(String k, String a) {
            kind = k;
            arg = a == null ? "" : a;
        }
    }

    // ======================= 字段 =======================

    private final boolean huawei;
    private final String model;
    private String host;
    private final List<Ctx> stack = new ArrayList<Ctx>();
    private final StringBuilder line = new StringBuilder();
    /** 光标在本行里的位置（行尾 = line.length()），←/→/退格都按它来，跟真机的行编辑一样 */
    private int cursor;
    private final ArrayDeque<String> history = new ArrayDeque<String>();
    private int histIdx;
    int screenLen = 24;
    private Sink sink;
    private boolean paging;
    private final List<String> pending = new ArrayList<String>();
    private int pendingAt;
    private int confirm;
    /** 刚用字母回答过 Y/N，紧跟着的那个回车不要再走一遍提交流程 */
    private boolean ateEnter;
    private boolean lastWasCr;
    private int escState;
    private final StringBuilder escBuf = new StringBuilder();

    final Map<String, Ifc> ifs = new LinkedHashMap<String, Ifc>();
    final Map<Integer, Vlan> vlans = new LinkedHashMap<Integer, Vlan>();
    final Map<String, Community> comms = new LinkedHashMap<String, Community>();
    final List<TrapHost> traps = new ArrayList<TrapHost>();
    final Map<String, LocalUser> users = new LinkedHashMap<String, LocalUser>();
    final Map<Integer, Acl> acls = new LinkedHashMap<Integer, Acl>();
    final List<String> staticRoutes = new ArrayList<String>();

    boolean snmpOn;
    String snmpVer = "v1 v2c v3";
    String snmpContact = "";
    String snmpLocation = "";
    String engineId = "800007DB0300E0FC1234";
    boolean trapOn;
    /** 已建的 SNMPv3 用户（usm-user），target-host 引用它之前必须先存在 */
    final List<String> usm = new ArrayList<String>();
    String trapSource = "";
    boolean ntpOn;
    String ntpServer = "";
    boolean telnetOn = true;
    boolean sshOn;
    boolean stpOn = true;
    boolean lldpOn = true;
    boolean infoCenterOn = true;
    boolean dhcpOn;

    // ======================= 命令表 =======================

    interface H {
        String run(String[] a);
    }

    static final class Cmd {
        String key;
        String[] kt;
        H h;
        H undo;
    }

    final Map<String, Cmd> userTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> sysTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> ifTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> vlanTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> aclTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> aaaTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> uiTbl = new LinkedHashMap<String, Cmd>();
    final Map<String, Cmd> dispTbl = new LinkedHashMap<String, Cmd>();

    // ======================= 构造 =======================

    public DeviceSim(String vendor, String model) {
        super();
        this.huawei = !"h3c".equalsIgnoreCase(vendor);
        this.model = model == null ? (huawei ? "S5720-28X-SI" : "S5130S-28P-EI") : model;
        this.host = huawei ? "HUAWEI" : "H3C";
        seed();
        stack.add(new Ctx("user", ""));
        SimCatalog.fill(this);
    }

    public boolean isHuawei() {
        return huawei;
    }

    public String title() {
        return (huawei ? "华为 " : "华三 ") + model + "（虚拟）";
    }

    public String name() {
        return host;
    }

    public String modelName() {
        return model;
    }

    String stamp() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date());
    }

    private void seed() {
        int n = 12;
        for (int i = 1; i <= n; i++) {
            Ifc f = new Ifc();
            f.phys = true;
            f.name = huawei ? "GigabitEthernet0/0/" + i : "GigabitEthernet1/0/" + i;
            f.linkUp = !(i == 2 || i == 6 || i == 8 || i == 10);
            f.adminUp = i != 5;
            f.inUti = f.linkUp && f.adminUp ? (i * 3) % 13 : 0;
            f.outUti = f.linkUp && f.adminUp ? (i * 2) % 9 : 0;
            if (i == 1) {
                f.mode = "trunk";
                f.trunk = "10 20";
                f.desc = "uplink-to-core";
            } else if (i == 3) {
                f.pvid = 10;
                f.desc = "office-pc-01";
            } else if (i == 4) {
                f.pvid = 10;
                f.desc = "office-pc-02";
            } else if (i == 5) {
                f.pvid = 10;
                f.desc = "printer";
            } else if (i == 7) {
                f.pvid = 20;
                f.desc = "ap-3f";
            } else if (i == 9) {
                f.pvid = 20;
                f.desc = "camera-gate";
            } else if (i == 11) {
                f.pvid = 20;
                f.desc = "ap-4f";
            } else if (i == 12) {
                f.pvid = 20;
                f.desc = "nas";
            }
            ifs.put(f.name.toLowerCase(), f);
        }
        Ifc v1 = new Ifc();
        v1.name = huawei ? "Vlanif1" : "Vlan-interface1";
        v1.ip = "192.168.1.1";
        ifs.put(v1.name.toLowerCase(), v1);
        Ifc v10 = new Ifc();
        v10.name = huawei ? "Vlanif10" : "Vlan-interface10";
        v10.ip = "10.10.10.1";
        ifs.put(v10.name.toLowerCase(), v10);

        addVlan(1, "VLAN 0001");
        addVlan(10, "mgmt");
        addVlan(20, "office");

        LocalUser u = new LocalUser();
        u.name = "admin";
        u.priv = huawei ? "15" : "network-admin";
        u.service = "telnet ssh";
        users.put(u.name, u);

        Acl a = new Acl();
        a.id = 2000;
        a.kind = "Basic";
        a.rules.add("rule 5 permit source 10.10.10.0 0.0.0.255");
        a.rules.add("rule 10 deny source 192.168.99.0 0.0.0.255");
        acls.put(2000, a);

        staticRoutes.add("0.0.0.0/0 192.168.1.254");
    }

    private void addVlan(int id, String desc) {
        Vlan v = new Vlan();
        v.id = id;
        v.desc = desc;
        vlans.put(id, v);
    }

    // ======================= 输出 / 分页 =======================

    public void attach(Sink s) {
        sink = s;
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append(RN);
            b.append("Info: The max number of VTY users is 10, and the number" + RN);
            b.append("      of current VTY users on line is 1." + RN);
            b.append("      The current login time is " + stamp() + "." + RN);
        } else {
            b.append(RN);
            b.append("Press ENTER to get started." + RN);
        }
        b.append(prompt());
        out(b.toString());
    }

    void out(String s) {
        if (sink != null) sink.write(s.getBytes(UTF8));
    }

    void outPrompt() {
        if (!paging && confirm <= 0) out(prompt());
    }

    void stdout(String text) {
        if (text == null || text.length() == 0) return;
        if (screenLen <= 0) {
            out(text);
            return;
        }
        String[] ls = text.split("\r\n", -1);
        int used = 0;
        int i = 0;
        StringBuilder b = new StringBuilder();
        while (i < ls.length) {
            if (used >= screenLen - 2 && i < ls.length - 1) {
                pending.clear();
                for (int k = i; k < ls.length; k++) pending.add(ls[k]);
                pendingAt = 0;
                b.append("  ---- More ----");
                if (huawei) b.append(ESC).append("[42D");
                out(b.toString());
                paging = true;
                return;
            }
            b.append(ls[i]);
            if (i < ls.length - 1) b.append(RN);
            used++;
            i++;
        }
        out(b.toString());
    }

    private void page(boolean full) {
        StringBuilder b = new StringBuilder();
        b.append("\r").append(ESC).append("[K");
        int left = pending.size() - pendingAt;
        int step = full ? Math.max(1, screenLen - 2) : 1;
        if (step > left) step = left;
        for (int k = 0; k < step; k++) {
            b.append(pending.get(pendingAt++));
            b.append(RN);
        }
        if (pendingAt < pending.size()) {
            b.append("  ---- More ----");
            if (huawei) b.append(ESC).append("[42D");
            out(b.toString());
            return;
        }
        paging = false;
        pending.clear();
        b.append(prompt());
        out(b.toString());
    }

    private void abortPage() {
        paging = false;
        pending.clear();
        out("\r" + ESC + "[K" + prompt());
    }

    public void reset() {
        ifs.clear();
        vlans.clear();
        comms.clear();
        traps.clear();
        users.clear();
        acls.clear();
        staticRoutes.clear();
        snmpOn = false;
        snmpVer = "v1 v2c v3";
        snmpContact = "";
        snmpLocation = "";
        trapOn = false;
        trapSource = "";
        ntpOn = false;
        ntpServer = "";
        telnetOn = true;
        sshOn = false;
        stpOn = true;
        lldpOn = true;
        infoCenterOn = true;
        dhcpOn = false;
        screenLen = 24;
        seed();
        stack.clear();
        stack.add(new Ctx("user", ""));
        host = huawei ? "HUAWEI" : "H3C";
        line.setLength(0);
        cursor = 0;
        paging = false;
        confirm = 0;
        pending.clear();
    }

    // ======================= 输入 =======================

    public void feed(byte[] in) {
        if (in == null) return;
        for (byte raw : in) {
            int c = raw & 0xFF;
            if (c >= 0x80) continue;
            if (c == 0x1B) {
                escState = 1;
                escBuf.setLength(0);
                continue;
            }
            if (escState > 0) {
                escBuf.append((char) c);
                escState++;
                if (escState >= 3) {
                    String seq = escBuf.toString();
                    escState = 0;
                    onArrow(seq);
                }
                continue;
            }
            if (c == 0x0D || c == 0x0A) {
                if (c == 0x0A && lastWasCr) {
                    lastWasCr = false;
                    continue;
                }
                lastWasCr = c == 0x0D;
                onEnter();
                continue;
            }
            lastWasCr = false;
            if (c == 0x08 || c == 0x7F) onBackspace();
            else if (c == 0x03) onCtrlC();
            else if (c == 0x1A) {
                // Ctrl+Z：直接回到用户视图
                popAll();
                out(RN + prompt());
            }
            else if (c == 0x09) onTab();
            else if (c == '?') onQuestion();
            else if (c == ' ') {
                if (paging) page(true);
                else onChar(' ');
            } else if (c >= 0x20 && c < 0x7F) {
                if (paging) {
                    if (c == 'q' || c == 'Q') abortPage();
                    continue;
                }
                onChar((char) c);
            }
        }
    }

    public void submit(String cmd) {
        for (char c : cmd.toCharArray()) onChar(c);
        onEnter();
    }

    private void onChar(char c) {
        if (confirm > 0) {
            out(String.valueOf(c));
            if (c == 'y' || c == 'Y') {
                out(RN);
                ateEnter = true;
                doConfirm(true);
            } else if (c == 'n' || c == 'N') {
                out(RN);
                ateEnter = true;
                doConfirm(false);
            } else {
                out(RN + errWrongParam());
                confirm = 0;
                outPrompt();
            }
            return;
        }
        if (cursor >= line.length()) {
            line.append(c);
            cursor = line.length();
            out(String.valueOf(c));
        } else {
            line.insert(cursor, c);      // 光标在中间：插进去，后半行重画一遍
            cursor++;
            repaintLine();
        }
    }

    /** 从提示符开始整行重画，再把终端光标退回 cursor 那一格（真机打中间也是这么干的） */
    private void repaintLine() {
        StringBuilder b = new StringBuilder("\r");
        b.append(ESC).append("[K").append(prompt()).append(line);
        for (int i = line.length(); i > cursor; i--) b.append(ESC).append("[D");
        out(b.toString());
    }

    private String errWrongParam() {
        return (huawei ? "Error: Wrong parameter found at '^' position."
                : "% Wrong parameter found at '^' position.") + RN;
    }

    private void onBackspace() {
        if (confirm > 0 || line.length() == 0 || cursor <= 0) return;
        line.deleteCharAt(cursor - 1);
        cursor--;
        if (cursor == line.length()) {
            out("\b \b");          // 删的是行尾：三字节擦掉，跟真机一样
        } else {
            repaintLine();           // 删的是中间：整行重画，后面的字跟着收回来
        }
    }

    private void onCtrlC() {
        confirm = 0;
        paging = false;
        pending.clear();
        line.setLength(0);
        cursor = 0;
        out("^C" + RN);
        out(prompt());
    }

    private void onArrow(String seq) {
        if ("[A".equals(seq) || "OA".equals(seq)) {
            if (history.isEmpty()) return;
            histIdx = Math.max(0, Math.min(history.size() - 1, histIdx + 1));
            redraw(histAt(histIdx));
        } else if ("[B".equals(seq) || "OB".equals(seq)) {
            histIdx = Math.max(0, histIdx - 1);
            redraw(histIdx == 0 ? "" : histAt(histIdx));
        } else if ("[C".equals(seq) || "OC".equals(seq)) {
            if (cursor < line.length()) {
                cursor++;
                out(ESC + "[C");         // 真机也是回一个光标右移，屏幕光标本机已经挪过
            }
        } else if ("[D".equals(seq) || "OD".equals(seq)) {
            if (cursor > 0) {
                cursor--;
                out(ESC + "[D");
            }
        }
    }

    private String histAt(int idx) {
        int i = 1;
        for (String s : history) {
            if (i == idx) return s;
            i++;
        }
        return "";
    }

    private void redraw(String cmd) {
        line.setLength(0);
        line.append(cmd);
        cursor = line.length();
        out("\r" + ESC + "[K" + prompt() + cmd);
    }

    private void onTab() {
        if (confirm > 0 || paging) return;
        String cur = line.toString();
        int sp = cur.lastIndexOf(' ');
        String head = sp < 0 ? "" : cur.substring(0, sp + 1);
        String frag = sp < 0 ? cur : cur.substring(sp + 1);
        List<String> hits = completions(cur, frag);
        if (hits.isEmpty()) return;
        if (hits.size() == 1) {
            String full = hits.get(0);
            String add = full.substring(Math.min(full.length(), frag.length()));
            line.setLength(0);
            line.append(head).append(full).append(' ');
            cursor = line.length();
            out(add + " ");
            return;
        }
        StringBuilder b = new StringBuilder(RN);
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) b.append(i % 3 == 0 ? RN : "  ");
            b.append(hits.get(i));
        }
        b.append(RN).append(prompt()).append(line);
        out(b.toString());
    }

    private void onQuestion() {
        if (confirm > 0 || paging) return;
        String cur = line.toString();
        int sp = cur.lastIndexOf(' ');
        String frag = sp < 0 ? cur : cur.substring(sp + 1);
        List<String> hits = completions(cur, frag);
        StringBuilder b = new StringBuilder(RN);
        if (hits.isEmpty()) {
            b.append(caret("", cur.trim().length()));
            b.append(huawei ? "Error: Unrecognized command found at '^' position."
                    : "% Unrecognized command found at '^' position.").append(RN);
        } else {
            for (String h : hits) b.append("  ").append(h).append(RN);
        }
        b.append(prompt()).append(line);
        out(b.toString());
    }

    private List<String> completions(String cur, String frag) {
        List<String> r = new ArrayList<String>();
        String[] t = cur.split(" ", -1);
        Map<String, Cmd> tbl;
        int depth;
        if (t.length <= 1) {
            tbl = tableForView();
            depth = 0;
        } else {
            tbl = tableFor(t[0]);
            depth = t.length - 1;
            if (tbl == dispTbl && t.length >= 2) depth = t.length - 1;
        }
        if (tbl == null) return r;
        if (depth == 0 && "display".startsWith(frag)) r.add("display");
        if (depth == 0 && "undo".startsWith(frag)) r.add("undo");
        for (Cmd c : tbl.values()) {
            if (c.kt.length <= depth) continue;
            boolean ok = true;
            for (int i = 0; i < depth; i++) {
                if (!c.kt[i].startsWith(t[i])) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            String word = c.kt[depth];
            if (word.startsWith(frag) && !r.contains(word)) r.add(word);
        }
        return r;
    }

    private void onEnter() {
        if (ateEnter) {
            ateEnter = false;
            return;
        }
        if (paging) {
            page(false);
            return;
        }
        if (confirm > 0) {
            out(RN);
            doConfirm(false);
            return;
        }
        String cmd = line.toString().trim();
        line.setLength(0);
        cursor = 0;
        out(RN);
        if (!cmd.isEmpty() && (history.isEmpty() || !history.peekFirst().equals(cmd))) {
            history.addFirst(cmd);
            if (history.size() > 40) history.removeLast();
        }
        histIdx = 0;
        execute(cmd);
    }

    // ======================= 视图 / 提示符 =======================

    Ctx top() {
        return stack.get(stack.size() - 1);
    }

    String prompt() {
        Ctx c = top();
        if ("user".equals(c.kind)) return "<" + host + ">";
        if ("system".equals(c.kind)) return "[" + host + "]";
        if ("interface".equals(c.kind)) return "[" + host + "-" + c.arg + "]";
        if ("vlan".equals(c.kind)) return "[" + host + "-vlan" + c.arg + "]";
        if ("aaa".equals(c.kind)) return "[" + host + "-aaa]";
        if ("acl".equals(c.kind)) {
            Acl ac = acls.get(c.arg.matches("\\d+") ? Integer.parseInt(c.arg) : 0);
            boolean adv = ac != null && ac.kind.toLowerCase().startsWith("adv");
            if (huawei) return "[" + host + "-acl-" + (adv ? "adv-" : "basic-") + c.arg + "]";
            return "[" + host + "-acl-ipv4-" + (adv ? "adv-" : "basic-") + c.arg + "]";
        }
        if ("ui".equals(c.kind)) return "[" + host + "-" + (huawei ? "ui-vty0-4]" : "line-vty0-4]");
        return "[" + host + "]";
    }

    private Map<String, Cmd> tableForView() {
        Ctx c = top();
        if ("user".equals(c.kind)) return userTbl;
        if ("interface".equals(c.kind)) return ifTbl;
        if ("vlan".equals(c.kind)) return vlanTbl;
        if ("acl".equals(c.kind)) return aclTbl;
        if ("aaa".equals(c.kind)) return aaaTbl;
        if ("ui".equals(c.kind)) return uiTbl;
        return sysTbl;
    }

    private Map<String, Cmd> tableFor(String word) {
        String w = word.toLowerCase();
        if (!w.isEmpty() && "display".startsWith(w)) return dispTbl;
        if (!w.isEmpty() && "undo".startsWith(w)) return tableForView();
        return tableForView();
    }

    // ======================= 执行 =======================

    private void execute(String raw) {
        if (raw.isEmpty()) {
            outPrompt();
            return;
        }
        String filter = "";
        String cmd = raw;
        int bar = raw.indexOf('|');
        if (bar > 0) {
            cmd = raw.substring(0, bar).trim();
            filter = raw.substring(bar + 1).trim();
        }
        String[] t = cmd.split("\\s+");
        String first = t[0].toLowerCase();

        boolean undo = false;
        int shift = 0;
        if ("undo".startsWith(first) && first.length() >= 2 && !"user-interface".startsWith(first)) {
            undo = true;
            shift = 1;
            if (t.length < 2) {
                out(caret(cmd, cmd.length()) + incomplete());
                outPrompt();
                return;
            }
        }

        Map<String, Cmd> tbl;
        if ("display".startsWith(t[shift].toLowerCase()) && t[shift].length() >= 2) {
            tbl = dispTbl;
        } else {
            tbl = tableForView();
        }

        String[] key = new String[t.length - shift];
        System.arraycopy(t, shift, key, 0, key.length);

        Cmd best = null;
        for (Cmd c : tbl.values()) {
            if (matches(c.kt, key)) {
                if (best == null || c.kt.length > best.kt.length) best = c;
            }
        }
        if (best == null) {
            int idx = firstBad(tbl, key);
            out(caret(cmd, indexOf(cmd, t, idx + shift)) + unrecognized());
            outPrompt();
            return;
        }
        int need = best.kt.length;
        String[] args = new String[key.length - need];
        System.arraycopy(key, need, args, 0, args.length);
        H h = undo ? best.undo : best.h;
        if (h == null) {
            out(huawei ? "Error: The undo form of this command is not supported." + RN
                    : "% The undo form of this command is not supported." + RN);
            outPrompt();
            return;
        }
        String res = h.run(args);
        if (res == null) return;
        if (filter.length() > 0 && res.length() > 0) res = filterText(res, filter);
        if (res.length() > 0) {
            stdout(res);
            outPrompt();
        } else {
            outPrompt();
        }
    }

    private String unrecognized() {
        return (huawei ? "Error: Unrecognized command found at '^' position."
                : "% Unrecognized command found at '^' position.") + RN;
    }

    private String incomplete() {
        return (huawei ? "Error: Incomplete command found at '^' position."
                : "% Incomplete command found at '^' position.") + RN;
    }

    private static boolean matches(String[] kt, String[] in) {
        if (in.length < kt.length) return false;
        for (int i = 0; i < kt.length; i++) {
            if (!kt[i].startsWith(in[i])) return false;
        }
        return true;
    }

    private static int firstBad(Map<String, Cmd> tbl, String[] in) {
        for (int i = 0; i < in.length; i++) {
            boolean any = false;
            for (Cmd c : tbl.values()) {
                if (c.kt.length > i && c.kt[i].startsWith(in[i])) {
                    any = true;
                    break;
                }
            }
            if (!any) return i;
        }
        return 0;
    }

    private static int indexOf(String cmd, String[] t, int tokIdx) {
        int pos = 0;
        for (int i = 0; i < tokIdx && i < t.length; i++) {
            int p = cmd.indexOf(t[i], pos);
            if (p < 0) return cmd.length();
            pos = p + t[i].length();
        }
        int p = cmd.indexOf(t[Math.min(tokIdx, t.length - 1)], pos);
        return p < 0 ? cmd.length() : p;
    }

    String caret(String cmd, int col) {
        StringBuilder b = new StringBuilder(RN);
        int n = prompt().length() + col;
        for (int i = 0; i < n; i++) b.append(' ');
        b.append("^" + RN);
        return b.toString();
    }

    private String filterText(String text, String filter) {
        String f = filter.trim();
        String kw;
        String mode = "include";
        if (f.startsWith("include ")) {
            kw = f.substring(8).trim();
        } else if (f.startsWith("exclude ")) {
            mode = "exclude";
            kw = f.substring(8).trim();
        } else if (f.startsWith("begin ")) {
            mode = "begin";
            kw = f.substring(6).trim();
        } else {
            return text;
        }
        String[] ls = text.split("\r\n", -1);
        StringBuilder b = new StringBuilder();
        boolean started = false;
        for (String l : ls) {
            boolean has = l.toLowerCase().contains(kw.toLowerCase());
            if ("include".equals(mode)) {
                if (!has) continue;
            } else if ("exclude".equals(mode)) {
                if (has) continue;
            } else {
                if (!started && has) started = true;
                if (!started) continue;
            }
            if (b.length() > 0) b.append(RN);
            b.append(l);
        }
        // 过滤后别把结尾的换行吃掉，否则提示符会粘在最后一行命令后面
        if (b.length() > 0 && text.endsWith(RN) && !b.toString().endsWith(RN)) b.append(RN);
        return b.toString();
    }

    void doConfirm(boolean yes) {
        int what = confirm;
        confirm = 0;
        if (!yes) {
            out(huawei ? "Info: The operation is being cancelled." + RN : "Abort." + RN);
            outPrompt();
            return;
        }
        if (what == 1) {
            if (huawei) {
                out("Now saving the current configuration to the slot 0." + RN
                        + "Info: Save the configuration successfully." + RN);
            } else {
                out("Validating file. Please wait..." + RN
                        + "Saved the current configuration to mainboard device successfully." + RN);
            }
        } else if (what == 2) {
            out(huawei ? "Info: Reset the configuration successfully." + RN
                    : "Configuration file has been cleared." + RN);
        } else if (what == 3) {
            out(huawei ? "Info: The system is now resetting..." + RN : "Please wait..." + RN);
            return;
        } else if (what == 4) {
            out(huawei ? "Info: All switches of SNMP trap/notification will be open." + RN
                    : "Info: SNMP trap is enabled." + RN);
        }
        outPrompt();
    }

    // ======================= 供命令实现调用的小工具 =======================

    void say(String s) {
        out(s);
    }

    void askConfirm(int kind) {
        confirm = kind;
    }

    String ok(String s) {
        return huawei ? "Info: " + s + RN : "Info: " + s + RN;
    }

    /** 真机那种“参数都不对”的报错 */
    String errCaret(String cmd, int col) {
        return caret(cmd, col) + (huawei ? "Error: Wrong parameter found at '^' position."
                : "% Wrong parameter found at '^' position.") + RN;
    }

    boolean isIfName(String s) {
        String l = s.toLowerCase();
        return l.startsWith("ge") || l.startsWith("gi") || l.startsWith("vlan")
                || l.startsWith("eth") || l.startsWith("lo") || l.startsWith("null")
                || l.startsWith("xge") || l.startsWith("10ge");
    }

    /** 把 gi0/0/1、GE1/0/3、vlanif10 这类写法统一成设备里的接口名 */
    String normIf(String s) {
        String l = s.toLowerCase();
        if (l.startsWith("vlan")) {
            String d = s.replaceAll("[^0-9]", "");
            return huawei ? "Vlanif" + d : "Vlan-interface" + d;
        }
        if (l.startsWith("null")) return "NULL0";
        if (l.startsWith("lo")) {
            String d = s.replaceAll("[^0-9]", "");
            return "LoopBack" + d;
        }
        String num = s.replaceFirst("(?i)^(ge|gi|gigabitethernet|xge|10ge|eth|ethernet)[^0-9]*", "");
        if (l.startsWith("gigabitethernet")) {
            num = s.substring("gigabitethernet".length()).replaceFirst("^[^0-9]*", "");
        }
        if (num.isEmpty()) num = huawei ? "0/0/1" : "1/0/1";
        if (num.indexOf('/') < 0) num = (huawei ? "0/0/" : "1/0/") + num;
        return "GigabitEthernet" + num;
    }

    Ifc findIf(String name) {
        Ifc f = ifs.get(name.toLowerCase());
        if (f != null) return f;
        f = ifs.get(normIf(name).toLowerCase());
        if (f != null) return f;
        // 兜底：按最后一个编号段匹配，避免 0/0/1 与 1/0/1 这类板卡号写法差异
        String tail = name.replaceAll("[^0-9/]", "");
        if (tail.indexOf('/') >= 0) tail = tail.substring(tail.lastIndexOf('/') + 1);
        if (tail.isEmpty()) return null;
        for (Ifc x : ifs.values()) {
            String t2 = x.name.substring(x.name.lastIndexOf('/') + 1);
            if (t2.equals(tail)) return x;
        }
        return null;
    }

    String shortIf(String name) {
        String n = name;
        if (n.startsWith("GigabitEthernet")) return "GE" + n.substring("GigabitEthernet".length());
        if (n.startsWith("Vlanif")) return n;
        if (n.startsWith("Vlan-interface")) return n;
        return n;
    }

    // ======================= 视图栈操作 =======================

    void push(String kind, String arg) {
        stack.add(new Ctx(kind, arg));
    }

    void pop() {
        if (stack.size() > 1) stack.remove(stack.size() - 1);
    }

    void popAll() {
        while (stack.size() > 1) stack.remove(stack.size() - 1);
    }

    Ctx ctx() {
        return top();
    }

    void setHost(String h) {
        host = h;
    }

    // ======================= 注册入口 =======================

    void reg(Map<String, Cmd> tbl, String key, H h) {
        Cmd c = new Cmd();
        c.key = key;
        c.kt = key.split(" ");
        c.h = h;
        tbl.put(key, c);
    }

    void undo(Map<String, Cmd> tbl, String key, H u) {
        Cmd c = tbl.get(key);
        if (c == null) {
            c = new Cmd();
            c.key = key;
            c.kt = key.split(" ");
            tbl.put(key, c);
        }
        c.undo = u;
    }

    /** 通用“这命令还没写完”的报错 */
    String needMore(String cmdRaw) {
        return caret(cmdRaw, cmdRaw.trim().length()) + incomplete();
    }
}
