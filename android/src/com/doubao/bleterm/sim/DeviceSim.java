package com.doubao.bleterm.sim;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 虚拟 Console 设备：一个不依赖 Android 的纯 Java 状态机，模拟华为 VRP / 华三 Comware 的
 * 命令行回显与输出，用来在没有真机的时候验证终端行为（回显、退格、分页、ANSI、错误提示）。
 *
 * 覆盖的“真机毛病”：逐字回显、\b 退格、`---- More ----` 分页（空格翻页 / q 退出）、
 * Ctrl+C 打断、Tab 补全、`?` 帮助、箭头调历史、Y/N 二次确认、未知命令的 ^ 定位报错。
 */
public final class DeviceSim {

    /** 输出出口：一行（或一段）UTF-8 字节。 */
    public interface Sink {
        void write(byte[] data);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String ESC = "\u001b";

    private static final class Ctx {
        final String kind;   // user / system / interface / vlan / aaa / ui / acl
        final String arg;    // 接口名、vlan 号等

        Ctx(String kind, String arg) {
            this.kind = kind;
            this.arg = arg == null ? "" : arg;
        }
    }

    private final boolean huawei;
    private final String model;
    private String host;
    private final List<Ctx> stack = new ArrayList<Ctx>();
    private final StringBuilder line = new StringBuilder();
    private final ArrayDeque<String> history = new ArrayDeque<String>();
    private int histIdx;

    private int screenLen = 24;
    /** 等待翻页的输出行 */
    private final List<String> pending = new ArrayList<String>();
    private int pendingAt;
    private boolean paging;
    /** 0 无、1 save、2 reset、3 reboot */
    private int confirm;

    private Sink sink;

    /** 当前配置里被改过的东西，display current-configuration 会带出来 */
    private final Map<String, String> ifIp = new LinkedHashMap<String, String>();
    private final Map<String, String> vlanDesc = new LinkedHashMap<String, String>();
    private final Map<String, String> vlanIfIp = new LinkedHashMap<String, String>();
    private boolean telnetEnabled;

    public DeviceSim(String vendor, String model) {
        this.huawei = !"h3c".equalsIgnoreCase(vendor);
        this.model = model == null ? (huawei ? "S5720-28X-SI" : "S5130S-28P-EI") : model;
        this.host = huawei ? "HUAWEI" : "H3C";
        stack.add(new Ctx("user", ""));
    }

    public boolean isHuawei() {
        return huawei;
    }

    public String title() {
        return (huawei ? "华为 " : "华三 ") + model + "（虚拟）";
    }

    /** 接上出口并打印第一次的脚本 banner（真机插上 Console 会打一堆启动信息）。 */
    public void attach(Sink s) {
        this.sink = s;
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("\r\n");
            b.append("Info: The max number of VTY users is 10, and the number\r\n");
            b.append("      of current VTY users on line is 1.\r\n");
            b.append("      The current login time is ").append(stamp()).append(".\r\n");
        } else {
            b.append("\r\n");
            b.append("Press ENTER to get started.\r\n");
        }
        b.append(prompt());
        out(b.toString());
    }

    public void reset() {
        stack.clear();
        stack.add(new Ctx("user", ""));
        host = huawei ? "HUAWEI" : "H3C";
        line.setLength(0);
        paging = false;
        confirm = 0;
        pending.clear();
        ifIp.clear();
        vlanDesc.clear();
        vlanIfIp.clear();
    }

    // ================= 输入 =================

    public void feed(byte[] in) {
        if (in == null) return;
        for (byte raw : in) {
            int c = raw & 0xFF;
            if (c >= 0x80) continue;              // 命令行都是 ASCII
            if (c == 0x1B) {                      // ESC 序列（箭头）
                esc = 0;
                escBuf.setLength(0);
                escState = 1;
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
                if (c == 0x0A && lastWasCr) {     // CRLF 只当一次回车
                    lastWasCr = false;
                    continue;
                }
                lastWasCr = c == 0x0D;
                onEnter();
                continue;
            }
            lastWasCr = false;
            if (c == 0x08 || c == 0x7F) {
                onBackspace();
            } else if (c == 0x03) {
                onCtrlC();
            } else if (c == 0x09) {
                onTab();
            } else if (c == '?') {
                onQuestion();
            } else if (c == ' ') {
                if (paging) {
                    page(true);
                } else {
                    onChar(' ');
                }
            } else if (c >= 0x20 && c < 0x7F) {
                if (paging) {
                    if (c == 'q' || c == 'Q') abortPage();
                    continue;                     // 翻页时其它键忽略，跟真机一样
                }
                onChar((char) c);
            }
        }
    }

    private boolean lastWasCr;
    private int escState;
    private int esc;
    private final StringBuilder escBuf = new StringBuilder();

    private void onChar(char c) {
        if (confirm > 0) {
            out(String.valueOf(c));
            if (c == 'y' || c == 'Y') {
                out("\r\n");
                doConfirm(true);
            } else if (c == 'n' || c == 'N') {
                out("\r\n");
                doConfirm(false);
            } else {
                out("\r\n" + (huawei ? "Error: Wrong parameter found at '^' position.\r\n"
                        : "% Wrong parameter found at '^' position.\r\n"));
                confirm = 0;
                outPrompt();
            }
            return;
        }
        line.append(c);
        out(String.valueOf(c));                    // 真机逐字回显
    }

    private void onBackspace() {
        if (confirm > 0) return;
        if (line.length() == 0) return;
        line.setLength(line.length() - 1);
        out("\b \b");                              // 真机的退格回显
    }

    private void onCtrlC() {
        confirm = 0;
        paging = false;
        pending.clear();
        line.setLength(0);
        out("^C\r\n");
        outPrompt();
    }

    private void onArrow(String seq) {
        if (line.length() == 0 && history.isEmpty()) return;
        if ("[A".equals(seq) || "OA".equals(seq)) {          // 上
            if (history.isEmpty()) return;
            histIdx = Math.max(0, Math.min(history.size() - 1, histIdx + 1));
            redraw(historyAt(histIdx));
        } else if ("[B".equals(seq) || "OB".equals(seq)) {   // 下
            histIdx = Math.max(0, histIdx - 1);
            redraw(histIdx == 0 ? "" : historyAt(histIdx));
        }
    }

    private String historyAt(int idx) {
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
        out("\r" + ESC + "[K" + prompt() + cmd);
    }

    private void onTab() {
        if (confirm > 0) return;
        String cur = line.toString();
        int sp = cur.lastIndexOf(' ');
        String head = sp < 0 ? "" : cur.substring(0, sp + 1);
        String frag = sp < 0 ? cur : cur.substring(sp + 1);
        List<String> hits = complete(frag);
        if (hits.isEmpty()) {
            return;                                // 真机：没有补全就不动
        }
        if (hits.size() == 1) {
            String full = hits.get(0);
            String add = full.substring(Math.min(full.length(), frag.length()));
            line.append(add).append(' ');
            out(add + " ");
            return;
        }
        StringBuilder b = new StringBuilder("\r\n");
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) b.append(i % 3 == 0 ? "\r\n" : "  ");
            b.append(hits.get(i));
        }
        b.append("\r\n").append(prompt()).append(line);
        out(b.toString());
    }

    private void onQuestion() {
        if (confirm > 0) return;
        String cur = line.toString();
        int sp = cur.lastIndexOf(' ');
        String frag = sp < 0 ? cur : cur.substring(sp + 1);
        List<String> hits = complete(frag);
        StringBuilder b = new StringBuilder("\r\n");
        if (hits.isEmpty()) {
            b.append(huawei ? "Error: Unrecognized command found at '^' position."
                    : "% Unrecognized command found at '^' position.").append("\r\n");
        } else {
            for (String h : hits) b.append("  ").append(h).append("\r\n");
        }
        b.append(prompt()).append(line);
        out(b.toString());
    }

    private void onEnter() {
        if (paging) {
            page(false);
            return;
        }
        if (confirm > 0) {
            out("\r\n");
            doConfirm(false);
            return;
        }
        String cmd = line.toString().trim();
        line.setLength(0);
        out("\r\n");
        if (!cmd.isEmpty()) {
            if (history.isEmpty() || !history.peekFirst().equals(cmd)) {
                history.addFirst(cmd);
                if (history.size() > 40) history.removeLast();
            }
        }
        histIdx = 0;
        execute(cmd);
    }

    /** 直接灌一整行（供自动化测试/脚本用，等价于敲完再回车）。 */
    public void submit(String cmd) {
        for (char c : cmd.toCharArray()) onChar(c);
        onEnter();
    }

    // ================= 输出与分页 =================

    private void out(String s) {
        if (sink != null) sink.write(s.getBytes(UTF8));
    }

    /** 输出后回到提示符；如果正卡在 ---- More ---- 上就等翻完再打，别提前把提示符插进输出里 */
    private void outPrompt() {
        if (!paging) out(prompt());
    }

    /** 整段结果：按 screen-length 切页，超了就吐 ---- More ---- */
    private void stdout(String text) {
        String[] lines = text.split("\r\n", -1);
        int i = 0;
        StringBuilder b = new StringBuilder();
        if (screenLen <= 0) {
            out(text);
            return;
        }
        int used = 0;
        while (i < lines.length) {
            if (used >= screenLen - 2 && i < lines.length - 1) {
                pending.clear();
                for (int k = i; k < lines.length; k++) pending.add(lines[k]);
                pendingAt = 0;
                b.append("\r\n  ---- More ----");
                // 华为 VRP 用光标左移把 More 擦掉，这里照样发，专门用来验终端的 ANSI 处理
                if (huawei) b.append(ESC).append("[42D");
                out(b.toString());
                paging = true;
                return;
            }
            b.append(lines[i]);
            if (i < lines.length - 1) b.append("\r\n");
            used++;
            i++;
        }
        out(b.toString());
    }

    private void abortPage() {
        paging = false;
        pending.clear();
        out("\r" + ESC + "[K" + prompt());
    }

    private void page(boolean full) {
        StringBuilder b = new StringBuilder();
        b.append("\r").append(ESC).append("[K");
        int left = pending.size() - pendingAt;
        int step = full ? Math.max(1, screenLen - 2) : 1;
        if (step > left) step = left;
        for (int k = 0; k < step; k++) {
            b.append(pending.get(pendingAt++));
            b.append("\r\n");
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

    private void doConfirm(boolean yes) {
        int what = confirm;
        confirm = 0;
        if (!yes) {
            out(huawei ? "Info: The operation is being cancelled.\r\n" : "Abort.\r\n");
            outPrompt();
            return;
        }
        if (what == 1) {
            if (huawei) {
                out("Now saving the current configuration to the slot 0.\r\n"
                        + "Info: Save the configuration successfully.\r\n");
            } else {
                out("Validating file. Please wait...\r\n"
                        + "Saved the current configuration to mainboard device successfully.\r\n");
            }
        } else if (what == 2) {
            out(huawei ? "Info: Reset the configuration successfully.\r\n"
                    : "Configuration file has been cleared.\r\n");
        } else if (what == 3) {
            out(huawei ? "Info: The system is now resetting...\r\n" : "Please wait...\r\n");
            paging = false;
            confirm = 0;
            return;
        }
        outPrompt();
    }

    // ================= 提示符 =================

    private Ctx top() {
        return stack.get(stack.size() - 1);
    }

    private String prompt() {
        Ctx c = top();
        if ("user".equals(c.kind)) return "<" + host + ">";
        if ("system".equals(c.kind)) return "[" + host + "]";
        if ("interface".equals(c.kind)) return "[" + host + "-" + c.arg + "]";
        if ("vlan".equals(c.kind)) return "[" + host + "-vlan" + c.arg + "]";
        if ("aaa".equals(c.kind)) return "[" + host + "-aaa]";
        if ("ui".equals(c.kind)) return "[" + host + "-" + (huawei ? "ui-vty0-4]" : "line-vty0-4]");
        if ("acl".equals(c.kind)) return "[" + host + "-acl-basic-" + c.arg + "]";
        return "[" + host + "]";
    }

    // ================= 命令表 =================

    /** 当前视图可补全的关键字（Tab / ? 用） */
    private List<String> complete(String frag) {
        List<String> all = new ArrayList<String>();
        String view = top().kind;
        if (confirm > 0) return all;
        if ("user".equals(view)) {
            all.add("display");
            all.add("system-view");
            all.add("screen-length");
            all.add("ping");
            all.add("save");
            all.add("reset");
            all.add("reboot");
            all.add("quit");
            all.add("telnet");
            all.add("ssh");
        } else {
            all.add("display");
            all.add("interface");
            all.add("vlan");
            all.add("aaa");
            all.add("acl");
            all.add(huawei ? "user-interface" : "line");
            all.add("sysname");
            all.add("quit");
            all.add("return");
            all.add("save");
            all.add("stp");
            all.add("lldp");
            all.add("undo");
        }
        if ("interface".equals(view)) {
            all.add("description");
            all.add("ip");
            all.add("port");
            all.add("shutdown");
            all.add("undo");
            all.add("quit");
        }
        List<String> hits = new ArrayList<String>();
        String f = frag == null ? "" : frag;
        for (String s : all) {
            if (s.startsWith(f)) hits.add(s);
        }
        return hits;
    }

    // ================= 执行 =================

    private void execute(String cmd) {
        if (cmd.isEmpty()) {
            outPrompt();
            return;
        }
        String[] w = cmd.split("\\s+");
        String k0 = w[0];
        String view = top().kind;

        if ("user".equals(view)) {
            if ("display".equals(k0) || "dis".equals(k0)) { userDisplay(cmd, w); return; }
            if ("system-view".equals(k0) || "sys".equals(k0) || "system".equals(k0)) {
                stack.add(new Ctx("system", ""));
                outPrompt();
                return;
            }
            if ("screen-length".equals(k0)) {
                if (w.length >= 2) {
                    try {
                        screenLen = Integer.parseInt(w[1]);
                    } catch (Throwable ignore) {
                    }
                }
                out(huawei ? "Info: The configuration takes effect on the current user terminal interface only.\r\n"
                        : "Current terminal screen length is " + Math.max(screenLen, 0) + ".\r\n");
                outPrompt();
                return;
            }
            if ("ping".equals(k0)) { ping(w.length > 1 ? w[1] : ""); return; }
            if ("save".equals(k0)) {
                confirm = 1;
                out(huawei ? "The current configuration will be written to the device.\r\n"
                        + "Are you sure to continue? (y/n)[n]:" :
                        "The current configuration will be written to the device.\r\n"
                                + "Are you sure? [Y/N]:");
                return;
            }
            if ("reset".equals(k0)) {
                confirm = 2;
                out(huawei ? "The saved configuration file will be erased. Are you sure? (y/n)[n]:"
                        : "Clear current configuration? [Y/N]:");
                return;
            }
            if ("reboot".equals(k0)) {
                confirm = 3;
                out(huawei ? "Info: The system is comparing the configuration, please wait.\r\n"
                        + "Warning: All the configuration will be saved to the configuration file for the next startup:,\r\n"
                        + "Continue? [Y/N]:" :
                        "Start to check configuration with next startup configuration file, please wait.........\r\n"
                                + "This command will reboot the device. Continue? [Y/N]:");
                return;
            }
            if ("quit".equals(k0) || "exit".equals(k0)) {
                out("The session is closed.\r\n\r\nPress ENTER to get started.\r\n");
                reset();
                return;
            }
            if ("telnet".equals(k0) || "ssh".equals(k0)) {
                if (w.length < 2) {
                    error(cmd, "at_end");
                    return;
                }
                out("Info: Trying " + w[1] + " ...\r\nError: Failed to connect to the remote host.\r\n");
                outPrompt();
                return;
            }
            if ("undo".equals(k0)) {
                out(huawei ? "Info: Succeeded in executing the undo command.\r\n" : "Undo succeeded.\r\n");
                outPrompt();
                return;
            }
            error(cmd, unknownToken(cmd, new String[]{"display", "system-view", "screen-length", "ping",
                    "save", "reset", "reboot", "quit", "telnet", "ssh", "undo"}));
            return;
        }

        // ---- 系统视图 / 子视图 ----
        if ("display".equals(k0) || "dis".equals(k0)) { systemDisplay(cmd, w); return; }
        if ("sysname".equals(k0)) {
            if (w.length < 2) { error(cmd, "at_end"); return; }
            host = w[1];
            outPrompt();
            return;
        }
        if ("interface".equals(k0) || "int".equals(k0)) {
            if (w.length < 2) { error(cmd, "at_end"); return; }
            stack.add(new Ctx("interface", normalizeIf(w[1])));
            outPrompt();
            return;
        }
        if ("vlan".equals(k0)) {
            String id = w.length > 1 ? w[1] : "";
            stack.add(new Ctx("vlan", id));
            outPrompt();
            return;
        }
        if ("aaa".equals(k0)) {
            stack.add(new Ctx("aaa", ""));
            outPrompt();
            return;
        }
        if ("acl".equals(k0)) {
            stack.add(new Ctx("acl", w.length > 1 ? w[1] : "2000"));
            outPrompt();
            return;
        }
        if ((huawei ? "user-interface" : "line").equals(k0)) {
            if (w.length < 3) { error(cmd, "at_end"); return; }
            stack.add(new Ctx("ui", ""));
            outPrompt();
            return;
        }
        if ("quit".equals(k0) || "exit".equals(k0)) {
            if (stack.size() > 1) stack.remove(stack.size() - 1);
            outPrompt();
            return;
        }
        if ("return".equals(k0)) {
            while (stack.size() > 1) stack.remove(stack.size() - 1);
            outPrompt();
            return;
        }
        if ("save".equals(k0)) {
            confirm = 1;
            out(huawei ? "The current configuration will be written to the device.\r\n"
                    + "Are you sure to continue? (y/n)[n]:" :
                    "The current configuration will be written to the device.\r\nAre you sure? [Y/N]:");
            return;
        }
        if ("undo".equals(k0)) {
            if (w.length > 1 && "shutdown".equals(w[1])) {
                out("Info: Interface state changed to UP.\r\n");
            } else {
                out("Info: Succeeded in executing the undo command.\r\n");
            }
            outPrompt();
            return;
        }

        // 子视图命令
        if ("interface".equals(view)) {
            String dev = top().arg;
            if ("ip".equals(k0) && w.length >= 3 && "address".equals(w[1])) {
                String ip = w[2] + (w.length > 3 ? " " + w[3] : "");
                ifIp.put(dev, ip);
                outPrompt();
                return;
            }
            if ("description".equals(k0)) {
                outPrompt();
                return;
            }
            if ("shutdown".equals(k0)) {
                out(huawei ? "Info: Interface " + dev + " is shut down.\r\n"
                        : "Interface " + dev + " is administratively down.\r\n");
                outPrompt();
                return;
            }
            if ("port".equals(k0)) {
                outPrompt();
                return;
            }
        }
        if ("vlan".equals(view)) {
            if ("description".equals(k0)) {
                vlanDesc.put(top().arg, cmd.substring(cmd.indexOf(' ') + 1));
                outPrompt();
                return;
            }
        }
        if ("aaa".equals(view)) {
            if ("local-user".equals(k0)) {
                outPrompt();
                return;
            }
        }
        if ("ui".equals(view)) {
            if ("authentication-mode".equals(k0) || "protocol".equals(k0) || "user-role".equals(k0)) {
                outPrompt();
                return;
            }
        }
        if ("acl".equals(view)) {
            if ("rule".equals(k0)) {
                outPrompt();
                return;
            }
        }
        if ("stp".equals(k0) || "lldp".equals(k0)) {
            outPrompt();
            return;
        }
        error(cmd, unknownToken(cmd, new String[]{"display", "sysname", "interface", "vlan", "aaa",
                "acl", huawei ? "user-interface" : "line", "quit", "return", "save", "undo", "stp", "lldp"}));
    }

    private static String maskToPrefix(String m) {
        if (m == null) return "24";
        if (m.indexOf('.') < 0) return m;
        int bits = 0;
        long v = 0;
        try {
            String[] p = m.split("\\.");
            for (String s : p) v = (v << 8) | Integer.parseInt(s);
        } catch (Throwable ignore) {
        }
        long x = v;
        while ((x & 0x80000000L) != 0) {
            bits++;
            x = (x << 1) & 0xFFFFFFFFL;
        }
        return String.valueOf(bits);
    }

    private String normalizeIf(String name) {
        String n = name;
        String lower = n.toLowerCase();
        if (lower.startsWith("ge") || lower.startsWith("gi")) {
            String rest = n.substring(2).replaceFirst("^[^0-9]*", "");
            if (rest.isEmpty()) rest = huawei ? "0/0/1" : "1/0/1";
            // 已经带槽位（0/0/24 这种）就直接用，别再补前缀
            if (rest.indexOf('/') < 0) rest = (huawei ? "0/0/" : "1/0/") + rest;
            return "GigabitEthernet" + rest;
        }
        if (lower.startsWith("gigabitethernet")) {
            String rest = n.substring("gigabitethernet".length()).replaceFirst("^[^0-9]*", "");
            if (rest.indexOf('/') < 0) return (huawei ? "GigabitEthernet0/0/" : "GigabitEthernet1/0/") + rest;
            return n;
        }
        if (lower.startsWith("vlan")) return "Vlanif" + n.replaceFirst("(?i)^vlanif?[^0-9]*", "");
        return n;
    }

    // ================= 报错（带 ^ 定位） =================

    private void error(String cmd, String badToken) {
        int col = 0;
        if (badToken == null) {
            col = cmd.length();
        } else if ("at_end".equals(badToken)) {
            col = cmd.length();
        } else {
            int idx = cmd.indexOf(badToken);
            col = idx < 0 ? cmd.length() : idx;
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < prompt().length() + col; i++) b.append(' ');
        b.append("^\r\n");
        String kind = "at_end".equals(badToken) || badToken == null ? "Incomplete" : "Unrecognized";
        b.append(huawei ? "Error: " + kind + " command found at '^' position."
                : "% " + kind + " command found at '^' position.");
        b.append("\r\n").append(prompt());
        out(b.toString());
    }

    private static String unknownToken(String cmd, String[] known) {
        String[] w = cmd.split("\\s+");
        for (String t : w) {
            boolean ok = false;
            for (String k : known) {
                if (k.equalsIgnoreCase(t) || k.startsWith(t) || t.startsWith(k)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) return t;
        }
        return null;
    }

    // ================= 具体输出 =================

    private String stamp() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return f.format(new java.util.Date());
    }

    private void ping(String target) {
        StringBuilder b = new StringBuilder();
        if (target.isEmpty()) {
            error("ping", "at_end");
            return;
        }
        b.append("  PING ").append(target).append(": 56  data bytes, press CTRL_C to break\r\n");
        for (int i = 0; i < 5; i++) {
            b.append("    Reply from ").append(target).append(": bytes=56 Sequence=").append(i + 1)
                    .append(" ttl=255 time=").append(2 + i).append(" ms\r\n");
        }
        b.append("\r\n  --- ").append(target).append(" ping statistics ---\r\n");
        b.append("    5 packet(s) transmitted\r\n    5 packet(s) received\r\n");
        b.append("    0.00% packet loss\r\n");
        b.append("    round-trip min/avg/max = 2/3/6 ms\r\n");
        stdout(b.toString());
        outPrompt();
    }

    private String versionText() {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Huawei Versatile Routing Platform Software\r\n");
            b.append("VRP (R) software, Version 5.170 (S5720 V200R019C10SPC500)\r\n");
            b.append("Copyright (C) 2000-2019 HUAWEI TECH CO., LTD\r\n");
            b.append("HUAWEI S5720-28X-SI Routing Switch uptime is 12 weeks, 3 days, 4 hours, 9 minutes\r\n");
            b.append("\r\n");
            b.append("S5720-28X-SI(Master) 1 : uptime is 12 weeks, 3 days, 4 hours, 8 minutes\r\n");
            b.append("        StartupTime 2026/10/08   09:12:33\r\n");
            b.append("        Memory Size    : 512 M bytes\r\n");
            b.append("        Flash Memory   : 512 M bytes\r\n");
            b.append("        DDR Memory     : 512 M bytes\r\n");
            b.append("        Pcb           Version : GLH1S5720SXSI01\r\n");
            b.append("        BootROM       Version : 020a.0007\r\n");
            b.append("        BootLoad      Version : 020a.0007\r\n");
            b.append("        CPLD          Version : 020a.0007\r\n");
            b.append("        Software      Version : V200R019C10SPC500\r\n");
        } else {
            b.append("H3C Comware Software, Version 7.1.070, Release 6126P02\r\n");
            b.append("Copyright (c) 2004-2021 New H3C Technologies Co., Ltd. All rights reserved.\r\n");
            b.append("H3C S5130S-28P-EI uptime is 3 weeks, 1 day, 2 hours, 18 minutes\r\n");
            b.append("Last reboot reason : User reboot\r\n");
            b.append("\r\n");
            b.append("Boot image: flash:/s5130s_ei-cmw710-boot-r6126p02.bin\r\n");
            b.append("Boot image version: 7.1.070, Release 6126P02\r\n");
            b.append("  Compiled Sep 18 2021 11:00:00\r\n");
            b.append("System image: flash:/s5130s_ei-cmw710-system-r6126p02.bin\r\n");
            b.append("System image version: 7.1.070, Release 6126P02\r\n");
            b.append("  Compiled Sep 18 2021 11:00:00\r\n");
            b.append("\r\n");
            b.append("CPU type: MIPS64  Memory Size: 512M bytes  Flash Size: 256M bytes\r\n");
            b.append("PCB 1 Version: Ver.B  CPLD 1 Version: 001  Bootrom Version: 149\r\n");
        }
        return b.toString();
    }

    private String briefText() {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("PHY: Physical\r\n*down: administratively down\r\n(l): loopback\r\n");
            b.append("(s): spoofing\r\n(b): BFD down\r\n(e): ETHOAM down\r\n(d): Dampening Suppressed\r\n");
            b.append("Interface                   PHY     Protocol InUti OutUti   inErrors  outErrors\r\n");
            b.append("GigabitEthernet0/0/1        up      up          1%     1%          0          0\r\n");
            b.append("GigabitEthernet0/0/2        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/3        up      up          3%     2%          0          0\r\n");
            b.append("GigabitEthernet0/0/4        up      up         12%     9%          0          0\r\n");
            b.append("GigabitEthernet0/0/5        *down   down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/6        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/7        up      up          0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/8        up      up          0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/9        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/10       down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/11       up      up          2%     2%          0          0\r\n");
            b.append("GigabitEthernet0/0/12       down    down        0%     0%          0          0\r\n");
            b.append("Vlanif1                     up      up          --     --          0          0\r\n");
            b.append("Vlanif10                    up      up          --     --          0          0\r\n");
            b.append("NULL0                       up      up(s)       0%     0%          0          0\r\n");
        } else {
            b.append("Brief information on interfaces in route mode:\r\n");
            b.append("Link: ADM - administratively down; Stby - standby\r\n");
            b.append("Protocol: (s) - spoofing\r\n");
            b.append("Interface            Link Protocol Primary IP      Description\r\n");
            b.append("GE1/0/1              UP   UP       192.168.56.11     uplink-to-core\r\n");
            b.append("GE1/0/2              DOWN DOWN     --                --\r\n");
            b.append("GE1/0/3              UP   UP       --                office-pc-01\r\n");
            b.append("GE1/0/4              UP   UP       --                office-pc-02\r\n");
            b.append("GE1/0/5              UP   UP       --                printer\r\n");
            b.append("GE1/0/6              DOWN DOWN     --                --\r\n");
            b.append("GE1/0/7              UP   UP       --                ap-3f\r\n");
            b.append("GE1/0/8              DOWN DOWN     --                --\r\n");
            b.append("GE1/0/9              UP   UP       --                camera-gate\r\n");
            b.append("GE1/0/10             DOWN DOWN     --                --\r\n");
            b.append("GE1/0/11             UP   UP       --                ap-4f\r\n");
            b.append("GE1/0/12             UP   UP       --                nas\r\n");
            b.append("Vlan-int1            UP   UP       192.168.1.1       --\r\n");
            b.append("Vlan-int10           UP   UP       10.10.10.1        mgmt\r\n");
        }
        return b.toString();
    }

    private String configText() {
        StringBuilder b = new StringBuilder();
        b.append("#\r\n");
        b.append(" sysname ").append(host).append("\r\n");
        b.append("#\r\n");
        if (huawei) {
            b.append(" vlan batch 10 20 30\r\n");
            b.append("#\r\n");
            b.append(" stp mode rstp\r\n");
            b.append(" stp enable\r\n");
            b.append("#\r\n");
            b.append(" aaa\r\n");
            b.append("  local-user admin password irreversible-cipher ********\r\n");
            b.append("  local-user admin privilege level 15\r\n");
            b.append("  local-user admin service-type telnet ssh\r\n");
            b.append("#\r\n");
            b.append(" interface Vlanif1\r\n");
            b.append("  ip address 192.168.1.1 255.255.255.0\r\n");
            b.append("#\r\n");
            b.append(" interface Vlanif10\r\n");
            b.append("  ip address 10.10.10.1 255.255.255.0\r\n");
            b.append("#\r\n");
            b.append(" interface GigabitEthernet0/0/1\r\n");
            b.append("  port link-type trunk\r\n");
            b.append("  port trunk allow-pass vlan 10 20\r\n");
            b.append("#\r\n");
            b.append(" interface GigabitEthernet0/0/2\r\n");
            b.append("  port link-type access\r\n");
            b.append("  port default vlan 10\r\n");
            b.append("#\r\n");
            for (Map.Entry<String, String> e : ifIp.entrySet()) {
                b.append(" interface ").append(e.getKey()).append("\r\n");
                b.append("  ip address ").append(e.getValue()).append("\r\n");
                b.append("#\r\n");
            }
            for (Map.Entry<String, String> e : vlanDesc.entrySet()) {
                b.append(" vlan ").append(e.getKey()).append("\r\n");
                b.append("  description ").append(e.getValue()).append("\r\n");
                b.append("#\r\n");
            }
            b.append(" user-interface con 0\r\n");
            b.append(" authentication-mode password\r\n");
            b.append(" user-interface vty 0 4\r\n");
            b.append(" authentication-mode aaa\r\n");
            b.append(" protocol inbound ssh\r\n");
            b.append("#\r\n");
            b.append(" return\r\n");
        } else {
            b.append(" vlan 1\r\n");
            b.append("#\r\n");
            b.append(" vlan 10\r\n");
            b.append("  description mgmt\r\n");
            b.append("#\r\n");
            b.append(" vlan 20\r\n");
            b.append("#\r\n");
            b.append(" stp global enable\r\n");
            b.append("#\r\n");
            b.append(" interface Vlan-interface1\r\n");
            b.append("  ip address 192.168.1.1 255.255.255.0\r\n");
            b.append("#\r\n");
            b.append(" interface Vlan-interface10\r\n");
            b.append("  ip address 10.10.10.1 255.255.255.0\r\n");
            b.append("#\r\n");
            b.append(" interface GigabitEthernet1/0/1\r\n");
            b.append("  port link-mode bridge\r\n");
            b.append("  port link-type trunk\r\n");
            b.append("  port trunk permit vlan 1 10 20\r\n");
            b.append("#\r\n");
            b.append(" interface GigabitEthernet1/0/2\r\n");
            b.append("  port link-type access\r\n");
            b.append("  port access vlan 10\r\n");
            b.append("#\r\n");
            for (Map.Entry<String, String> e : ifIp.entrySet()) {
                b.append(" interface ").append(e.getKey()).append("\r\n");
                b.append("  ip address ").append(e.getValue()).append("\r\n");
                b.append("#\r\n");
            }
            b.append(" line class aux\r\n");
            b.append("  user-role network-admin\r\n");
            b.append(" line class vty\r\n");
            b.append("  user-role network-admin\r\n");
            b.append("#\r\n");
            b.append("  ssh server enable\r\n");
            b.append("  telnet server ").append(telnetEnabled ? "enable" : "disable").append("\r\n");
            b.append("#\r\n");
            b.append("return\r\n");
        }
        return b.toString();
    }

    private void userDisplay(String cmd, String[] w) {
        String what = w.length > 1 ? w[1] : "";
        String rest = cmd;
        if ("version".equals(what)) { stdout(versionText()); outPrompt(); return; }
        if ("current-configuration".equals(what) || "cur".equals(what)) {
            stdout(configText());
            outPrompt();
            return;
        }
        if ("interface".equals(what)) {
            if (w.length > 2 && "brief".equals(w[2])) {
                stdout(briefText());
            } else if (w.length > 2) {
                stdout(ifDetail(normalizeIf(w[2])));
            } else {
                stdout(briefText());
            }
            outPrompt();
            return;
        }
        if ("ip".equals(what) && w.length > 2 && "routing-table".equals(w[2])) {
            stdout(routeText());
            outPrompt();
            return;
        }
        if ("mac-address".equals(what)) { stdout(macText()); outPrompt(); return; }
        if ("device".equals(what)) { stdout(deviceText()); outPrompt(); return; }
        if ("cpu-usage".equals(what) || "cpu".equals(what)) { stdout(cpuText()); outPrompt(); return; }
        if ("memory-usage".equals(what) || "memory".equals(what)) { stdout(memText()); outPrompt(); return; }
        if ("clock".equals(what)) {
            stdout("  " + stamp() + "\r\n  Time Zone(China-Standard-Time) : UTC+08:00\r\n");
            outPrompt();
            return;
        }
        if ("users".equals(what)) { stdout(usersText()); outPrompt(); return; }
        if ("logbuffer".equals(what) || "log".equals(what)) { stdout(logText()); outPrompt(); return; }
        if ("this".equals(what)) {
            out(cmd.startsWith("display") ? configText() : configText());
            outPrompt();
            return;
        }
        if ("saved-configuration".equals(what)) { stdout(configText()); outPrompt(); return; }
        if (what.isEmpty()) {
            error(cmd, "at_end");
            return;
        }
        error(cmd, unknownToken(what, new String[]{
                "version", "current-configuration", "interface", "ip", "mac-address",
                "device", "cpu-usage", "memory-usage", "clock", "users", "logbuffer", "this",
                "saved-configuration", "brief", "routing-table"}));
    }

    private void systemDisplay(String cmd, String[] w) {
        String what = w.length > 1 ? w[1] : "";
        if ("current-configuration".equals(what) || "cur".equals(what)) {
            stdout(configText());
            outPrompt();
            return;
        }
        if ("this".equals(what)) {
            Ctx c = top();
            StringBuilder b = new StringBuilder("#\r\n");
            if ("interface".equals(c.kind)) {
                b.append("interface ").append(c.arg).append("\r\n");
                String ip = ifIp.get(c.arg);
                if (ip != null) b.append(" ip address ").append(ip).append("\r\n");
                b.append("#\r\nreturn\r\n");
            } else if ("vlan".equals(c.kind)) {
                b.append("vlan ").append(c.arg).append("\r\n");
                String d = vlanDesc.get(c.arg);
                if (d != null) b.append(" description ").append(d).append("\r\n");
                b.append("#\r\nreturn\r\n");
            } else {
                b.append(" sysname ").append(host).append("\r\n");
                b.append(" return\r\n");
            }
            out(b.toString());
            outPrompt();
            return;
        }
        if ("version".equals(what)) { stdout(versionText()); outPrompt(); return; }
        if ("interface".equals(what)) {
            if (w.length > 2 && "brief".equals(w[2])) stdout(briefText());
            else if (w.length > 2) stdout(ifDetail(normalizeIf(w[2])));
            else stdout(briefText());
            outPrompt();
            return;
        }
        error(cmd, unknownToken("display " + what, new String[]{
                "display", "this", "current-configuration", "version", "interface", "brief"}));
    }

    private String ifDetail(String dev) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append(dev).append(" current state : UP\r\n");
            b.append("Line protocol state : UP\r\n");
            b.append("Description : ").append(dev.contains("0/0/1") ? "uplink-to-core" : "to-access-switch").append("\r\n");
            b.append("Switch Port Mode: trunk\r\n");
            b.append("Maximum Transmit Unit : 1500\r\n");
            b.append("Speed : 1000 Mbps\r\n");
            b.append("Loopback: NONE\r\n");
            b.append("Duplex: FULL\r\n");
            b.append("Negotiation: ENABLE\r\n");
            b.append("Last physical up time   : 2026-12-20 09:31:12\r\n");
            b.append("Last physical down time : 2026-12-19 22:04:55\r\n");
            b.append("Current system time: ").append(stamp()).append("\r\n");
            b.append("Statistics last cleared: 2026-12-20 09:31:12\r\n");
            b.append("\r\n");
            b.append("Last 300 seconds input rate: 1024 bits/sec, 2 packets/sec\r\n");
            b.append("Last 300 seconds output rate: 2048 bits/sec, 3 packets/sec\r\n");
            b.append("Input: 12876 packets, 1843123 bytes\r\n");
            b.append("  Unicast: 12000, Multicast: 876\r\n");
            b.append("  Broadcast: 0, Jumbo: 0, Discard: 0, Total Error: 0\r\n");
            b.append("Output: 15022 packets, 2214356 bytes\r\n");
            b.append("  Unicast: 14000, Multicast: 1022\r\n");
        } else {
            b.append(dev).append("\r\n");
            b.append("Current state: UP (ifindex: 2)\r\n");
            b.append("Line protocol state: UP\r\n");
            b.append("IP packet frame type: PKTFMT_ETHNT_2, hardware address: 00e0-fc12-3456\r\n");
            b.append("Description: ").append(dev.contains("1/0/1") ? "uplink-to-core" : "to-access-switch").append("\r\n");
            b.append("Bandwidth: 1000000 kbps\r\n");
            b.append("Media type: Copper, Duplex: Full\r\n");
            b.append("Port link-type: trunk\r\n");
            b.append("  VLAN permitted: 1, 10, 20\r\n");
            b.append("  Trunk port encapsulation: IEEE 802.1q\r\n");
            b.append("Port priority: 0\r\n");
            b.append("Last link flapping: 11 days 3 hours 12 minutes ago\r\n");
            b.append("Last clearing of counters: 17:41:22 2026/12/20\r\n");
            b.append("Peak input rate: 4096 bytes/sec, at 2026-12-28 10:22:31\r\n");
            b.append("Peak output rate: 8192 bytes/sec, at 2026-12-28 10:22:31\r\n");
            b.append("Input: 12876 packets, 1843123 bytes\r\n");
            b.append("  Broadcast: 12, Jumbo: 0, Multicast: 876\r\n");
            b.append("Output: 15022 packets, 2214356 bytes\r\n");
        }
        return b.toString();
    }

    private String routeText() {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Route Flags: R - relay, D - download to fib\r\n");
            b.append("------------------------------------------------------------------------------\r\n");
            b.append("Routing Tables: Public\r\n");
            b.append("         Destinations : 6        Routes : 6\r\n");
            b.append("\r\n");
            b.append("Destination/Mask    Proto   Pre  Cost      Flags NextHop         Interface\r\n");
            b.append("\r\n");
            b.append("        0.0.0.0/0   Static  60   0          RD   192.168.1.254   Vlanif1\r\n");
            b.append("      10.10.10.0/24 Direct  0    0           D   10.10.10.1      Vlanif10\r\n");
            b.append("      10.10.10.1/32 Direct  0    0           D   127.0.0.1       Vlanif10\r\n");
            b.append("    192.168.1.0/24 Direct  0    0           D   192.168.1.1     Vlanif1\r\n");
            b.append("    192.168.1.1/32 Direct  0    0           D   127.0.0.1       Vlanif1\r\n");
            b.append("  192.168.1.255/32 Direct  0    0           D   127.0.0.1       Vlanif1\r\n");
        } else {
            b.append("Destinations : 6    Routes : 6\r\n");
            b.append("\r\n");
            b.append("Destination/NextHop     Protocol Pre Cost  Interface\r\n");
            b.append("0.0.0.0/0                Static   60  0     Vlan-interface1\r\n");
            b.append("                         nexthop 192.168.1.254\r\n");
            b.append("10.10.10.0/24            Direct   0   0     Vlan-interface10\r\n");
            b.append("                         nexthop 10.10.10.1\r\n");
            b.append("10.10.10.1/32            Direct   0   0     Vlan-interface10\r\n");
            b.append("192.168.1.0/24           Direct   0   0     Vlan-interface1\r\n");
            b.append("192.168.1.1/32           Direct   0   0     Vlan-interface1\r\n");
            b.append("192.168.1.255/32         Direct   0   0     Vlan-interface1\r\n");
        }
        return b.toString();
    }

    private String macText() {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("MAC Address Table of slot 0:\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("MAC Address    VLAN/       PEVLAN CEVLAN Port            Type      LSP/LSR-ID\r\n");
            b.append("               VSI/SI                                              MAC-Tunnel\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("00e0-fc12-3456 10          -      -      GE0/0/3         dynamic   0/-\r\n");
            b.append("00e0-fc12-3457 10          -      -      GE0/0/4         dynamic   0/-\r\n");
            b.append("00e0-fc12-3458 20          -      -      GE0/0/7         dynamic   0/-\r\n");
            b.append("00e0-fc12-3459 10          -      -      GE0/0/9         dynamic   0/-\r\n");
            b.append("5489-98ab-cd01 20          -      -      GE0/0/11        dynamic   0/-\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("Total matching items on slot 0 displayed = 5\r\n");
        } else {
            b.append("MAC Address       VLAN ID   State          Port/Nickname      Aging\r\n");
            b.append("00e0-fc12-3456    10        Learned        GE1/0/3            Y\r\n");
            b.append("00e0-fc12-3457    10        Learned        GE1/0/4            Y\r\n");
            b.append("00e0-fc12-3458    20        Learned        GE1/0/7            Y\r\n");
            b.append("5489-98ab-cd01    20        Learned        GE1/0/11           Y\r\n");
            b.append("\r\nTotal number of MAC addresses: 4\r\n");
        }
        return b.toString();
    }

    private String deviceText() {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Slot  Type                Online    Status          SubType\r\n");
            b.append("0     S5720-28X-SI        Present   Normal          - \r\n");
            b.append("\r\nSystem Configuration:\r\n");
            b.append("  Device Name    : ").append(host).append("\r\n");
            b.append("  Device Type    : S5720-28X-SI\r\n");
            b.append("  System Time    : ").append(stamp()).append("\r\n");
            b.append("  CPLD Version   : 020a.0007\r\n");
        } else {
            b.append("Slot 1: S5130S-28P-EI\r\n");
            b.append("  Status           : Normal\r\n");
            b.append("  System Mode      : Standard\r\n");
            b.append("  Current BootWare : 149\r\n");
            b.append("  Software Version : 7.1.070, Release 6126P02\r\n");
            b.append("  Device Name      : ").append(host).append("\r\n");
            b.append("  System Time      : ").append(stamp()).append("\r\n");
        }
        return b.toString();
    }

    private String cpuText() {
        return huawei
                ? "CPU Usage Stat. Cycle: 60 (Second)\r\nCPU Usage            : 7%  Max: 34%\r\n"
                + "CPU Usage Stat. Time : " + stamp() + "\r\n\r\n"
                + "CPU utilization for five seconds: 7%/1%; one minute: 6%; five minutes: 6%\r\n"
                : "Slot 1 CPU usage:\r\n  5 sec  : 6%\r\n  1 min  : 5%\r\n  5 min  : 5%\r\n";
    }

    private String memText() {
        return huawei
                ? "Memory utilization on slot 0:\r\n"
                + "  Total    : 512 MB\r\n  Used     : 231 MB\r\n  Free     : 281 MB\r\n"
                + "  Usage    : 45%\r\n"
                : "Memory usage:\r\n  Total : 512 MB\r\n  Used  : 208 MB\r\n  Free  : 304 MB\r\n"
                + "  Ratio : 41%\r\n";
    }

    private String usersText() {
        return huawei
                ? "  UserIndex   Line          UserName        HostName        Time        Type\r\n"
                + "  1           con 0         admin           192.168.1.10    17:41:02    Console\r\n"
                + "  2           vty 0         admin           10.10.10.22     18:02:11    SSH\r\n"
                : "  UserIndex   Line          UserName        HostName        Time        Type\r\n"
                        + "  1           con 0         admin           192.168.1.10    17:41:02    Console\r\n"
                        + "  2           vty 0         admin           10.10.10.22     18:02:11    SSH\r\n";
    }

    private String logText() {
        return huawei
                ? "%Dec 31 18:02:11 2026 USBT %%01SHELL/5/LOGIN(l): Failed to login through SSH.\r\n"
                + "%Dec 31 18:02:30 2026 USBT %%01SHELL/5/LOGIN(l): User admin login from 10.10.10.22.\r\n"
                + "%Dec 31 18:05:02 2026 USBT %%01IFNET/4/LINK_STATE(l)[12]: GigabitEthernet0/0/3 turned into UP.\r\n"
                + "%Dec 31 18:11:48 2026 USBT %%01IFNET/4/LINK_STATE(l)[13]: GigabitEthernet0/0/6 turned into DOWN.\r\n"
                : "%Dec 31 18:02:11 2026 H3C SHELL/5/SHELL_LOGIN: Failed to login through SSH.\r\n"
                        + "%Dec 31 18:02:30 2026 H3C SHELL/5/SHELL_LOGIN: admin logged in from 10.10.10.22.\r\n"
                        + "%Dec 31 18:05:02 2026 H3C IFNET/3/PHY_UPDOWN: Physical state on GE1/0/3 changed to UP.\r\n"
                        + "%Dec 31 18:11:48 2026 H3C IFNET/3/PHY_UPDOWN: Physical state on GE1/0/6 changed to DOWN.\r\n";
    }
}
