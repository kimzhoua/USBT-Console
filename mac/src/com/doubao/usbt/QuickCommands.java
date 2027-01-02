package com.doubao.usbt;

import java.util.ArrayList;
import java.util.List;

/** 快捷命令：厂商分组 + 名称 + 命令体，与 Android 版同一份存储格式。 */
public final class QuickCommands {

    public static final char VER = '\u0002';   // 厂商 / 名称+命令 分隔
    public static final char SEP = '\u0001';   // 名称 / 命令 分隔
    public static final char MULTI = '\u0003';  // 一条命令内多行分隔

    private static final int SEED_VER = 2;

    private static final String[] VENDORS = {"华为", "华三", "思科", "山石", "飞塔", "PA"};

    private static final String[][] SEED = {
            {"华为", "查看版本", "display version"},
            {"华为", "设备型号", "display device"},
            {"华为", "接口状态", "display interface brief"},
            {"华为", "路由表", "display ip routing-table"},
            {"华为", "CPU 占用", "display cpu-usage"},
            {"华为", "内存占用", "display memory-usage"},
            {"华为", "当前配置", "display current-configuration"},
            {"华为", "日志", "display logbuffer"},
            {"华为", "温度", "display temperature all"},
            {"华为", "风扇状态", "display fan"},

            {"华三", "查看版本", "display version"},
            {"华三", "设备信息", "display device"},
            {"华三", "接口状态", "display interface brief"},
            {"华三", "路由表", "display ip routing-table"},
            {"华三", "CPU 占用", "display cpu-usage"},
            {"华三", "内存占用", "display memory"},
            {"华三", "当前配置", "display current-configuration"},
            {"华三", "日志", "display logbuffer"},
            {"华三", "风扇状态", "display fan"},
            {"华三", "电源状态", "display power"},

            {"思科", "查看版本", "show version"},
            {"思科", "接口状态", "show ip interface brief"},
            {"思科", "路由表", "show ip route"},
            {"思科", "CPU 占用", "show processes cpu sorted"},
            {"思科", "内存占用", "show processes memory sorted"},
            {"思科", "运行配置", "show running-config"},
            {"思科", "日志", "show logging"},
            {"思科", "邻居设备", "show cdp neighbors detail"},
            {"思科", "环境温度", "show environment all"},

            {"山石", "查看版本", "show version"},
            {"山石", "接口状态", "show interface"},
            {"山石", "路由表", "show ip route"},
            {"山石", "会话列表", "show session all"},
            {"山石", "会话统计", "show session statistics"},
            {"山石", "当前配置", "show configuration"},
            {"山石", "日志", "show log"},

            {"飞塔", "查看版本", "get system status"},
            {"飞塔", "运行状况", "get system performance status"},
            {"飞塔", "接口状态", "get system interface"},
            {"飞塔", "路由表", "get router info routing-table all"},
            {"飞塔", "会话统计", "diagnose sys session stat"},
            {"飞塔", "全部配置", "show full-configuration"},
            {"飞塔", "HA 状态", "get system ha status"},

            {"PA", "查看版本", "show system info"},
            {"PA", "资源占用", "show system resources"},
            {"PA", "接口状态", "show interface all"},
            {"PA", "路由表", "show routing route"},
            {"PA", "会话列表", "show session all"},
            {"PA", "运行配置", "show config running"},
            {"PA", "系统日志", "show log system"},
            {"PA", "HA 状态", "show high-availability state"},
    };

    private static final String[][] PAGING = {
            {"华为", "screen-length 0 temporary"},
            {"华三", "screen-length disable"},
            {"思科", "terminal length 0"},
            {"山石", "terminal length 0"},
            {"飞塔", "config system console" + MULTI + "set output standard" + MULTI + "end"},
            {"PA", "set cli pager off"},
    };

    private final List<String[]> cmds = new ArrayList<String[]>();

    public QuickCommands() {
        load();
        seed();
    }

    public List<String[]> list() {
        return cmds;
    }

    public List<String[]> byVendor(String vendor) {
        List<String[]> out = new ArrayList<String[]>();
        for (String[] e : cmds) if (e[0].equals(vendor)) out.add(e);
        return out;
    }

    public List<String> vendorsAll() {
        List<String> out = new ArrayList<String>(vendors());
        out.add("通用");
        return out;
    }

    private List<String> vendors() {
        List<String> out = new ArrayList<String>();
        String raw = Prefs.getString("qcv", "");
        if (raw.isEmpty()) {
            for (String v : VENDORS) out.add(v);
        } else {
            for (String line : raw.split("\n")) {
                String v = line.trim();
                if (v.length() > 0 && !out.contains(v)) out.add(v);
            }
        }
        for (String[] e : cmds) {
            if (e[0] != null && e[0].length() > 0 && !"通用".equals(e[0]) && !out.contains(e[0])) {
                out.add(e[0]);
            }
        }
        return out;
    }

    /** 手工新增一个厂商分组；已存在（或叫「通用」）就不加。 */
    public boolean addVendor(String name) {
        String v = name == null ? "" : name.trim().replace("\n", "").replace("\r", "");
        if (v.isEmpty() || "通用".equals(v)) return false;
        List<String> cur = vendors();
        for (String x : cur) if (x.equalsIgnoreCase(v)) return false;
        StringBuilder sb = new StringBuilder();
        for (String x : cur) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(x);
        }
        if (sb.length() > 0) sb.append('\n');
        sb.append(v);
        Prefs.set("qcv", sb.toString());
        return true;
    }

    /** 厂商改名：分组名和它下面每条命令一起改。 */
    public boolean renameVendor(String from, String to) {
        String n = to == null ? "" : to.trim().replace("\n", "").replace("\r", "");
        if (from == null || n.isEmpty() || from.equals(n) || "通用".equals(n)) return false;
        List<String> cur = vendors();
        if (!cur.contains(from)) return false;
        for (String x : cur) if (x.equalsIgnoreCase(n)) return false;

        for (String[] e : cmds) if (e[0].equals(from)) e[0] = n;
        save();

        StringBuilder sb = new StringBuilder();
        for (String x : cur) {
            if (x.equals(from)) x = n;
            if (sb.length() > 0) sb.append('\n');
            sb.append(x);
        }
        Prefs.set("qcv", sb.toString());
        return true;
    }

    /** 删厂商：连同它下面的命令一起删（调用方负责确认）。 */
    public int removeVendor(String name) {
        if (name == null || "通用".equals(name)) return 0;
        int n = 0;
        for (int i = cmds.size() - 1; i >= 0; i--) {
            if (cmds.get(i)[0].equals(name)) {
                cmds.remove(i);
                n++;
            }
        }
        save();
        StringBuilder sb = new StringBuilder();
        for (String x : vendors()) {
            if (x.equals(name)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(x);
        }
        Prefs.set("qcv", sb.toString());
        return n;
    }

    /**
     * 导出成可读文本：
     * [厂商] 一段列出全部分组，[命令] 一段一行一条（厂商\t名称\t命令，命令里的换行写成 \n）。
     */
    public String exportText() {
        StringBuilder b = new StringBuilder();
        b.append("# USBT Console 快捷命令\n");
        b.append("# 命令一行的格式：厂商<TAB>名称<TAB>命令，命令里换行写成 \\n\n");
        b.append("[厂商]\n");
        for (String v : vendors()) b.append(v).append('\n');
        b.append("\n[命令]\n");
        for (String[] e : cmds) {
            b.append(e[0]).append('\t').append(e[1]).append('\t')
                    .append(e[2].replace(String.valueOf(MULTI), "\\n")).append('\n');
        }
        return b.toString();
    }

    /**
     * 导入：认自己导出的格式，也认安卓那边 Prefs 里 qc 的原始串（\u0002 / \u0001 分隔）。
     * 返回 {新增厂商数, 新增命令数}。
     */
    public int[] importText(String text) {
        int addedV = 0, addedC = 0;
        if (text == null || text.trim().isEmpty()) return new int[]{0, 0};
        List<String> wantVendors = new ArrayList<String>();
        List<String[]> wantCmds = new ArrayList<String[]>();
        boolean vendorSection = false;

        for (String rawLine : text.split("\r?\n")) {
            String line = rawLine;
            if (line.startsWith("#")) continue;
            if (line.trim().equalsIgnoreCase("[厂商]")) { vendorSection = true; continue; }
            if (line.trim().equalsIgnoreCase("[命令]")) { vendorSection = false; continue; }
            if (line.trim().isEmpty()) continue;

            if (line.indexOf(VER) >= 0 || line.indexOf(SEP) >= 0) {
                // 安卓原始串
                String vendor = "通用", rest = line;
                int v = line.indexOf(VER);
                if (v >= 0) {
                    vendor = line.substring(0, v);
                    rest = line.substring(v + 1);
                }
                int k = rest.indexOf(SEP);
                if (k < 0) {
                    wantCmds.add(new String[]{vendor, "", rest, "0"});
                } else {
                    wantCmds.add(new String[]{vendor, rest.substring(0, k),
                            rest.substring(k + 1), "0"});
                }
                continue;
            }
            if (vendorSection) {
                String v = line.trim();
                if (!v.isEmpty() && !wantVendors.contains(v)) wantVendors.add(v);
                continue;
            }
            String[] parts = line.split("\t", 3);
            if (parts.length == 3) {
                String body = parts[2].replace("\\n", String.valueOf(MULTI));
                if (!body.trim().isEmpty()) {
                    wantCmds.add(new String[]{parts[0].trim(), parts[1].trim(), body, "0"});
                }
            } else if (parts.length == 2) {
                wantCmds.add(new String[]{parts[0].trim(), parts[1].trim(), parts[1].trim(), "0"});
            }
        }

        for (String v : wantVendors) if (addVendor(v)) addedV++;
        for (String[] e : wantCmds) {
            boolean has = false;
            for (String[] old : cmds) {
                if (old[0].equals(e[0]) && (old[1].equals(e[1]) || old[2].trim().equals(e[2].trim()))) {
                    has = true;
                    break;
                }
            }
            if (has) continue;
            if (addVendor(e[0])) addedV++;
            cmds.add(e);
            addedC++;
        }
        if (addedC > 0) save();
        return new int[]{addedV, addedC};
    }

    private void load() {
        cmds.clear();
        String raw = Prefs.getString("qc", "");
        for (String line : raw.split("\n")) {
            if (line.trim().length() == 0) continue;
            String vendor = "通用";
            String rest = line;
            int v = line.indexOf(VER);
            if (v >= 0) {
                vendor = line.substring(0, v);
                rest = line.substring(v + 1);
            }
            int k = rest.indexOf(SEP);
            if (k < 0) {
                cmds.add(new String[]{vendor, "", rest, "0"});
            } else {
                String nm = rest.substring(0, k);
                String body = rest.substring(k + 1);
                String ask = "0";
                int k2 = body.lastIndexOf(SEP);
                if (k2 >= 0) {
                    String tail = body.substring(k2 + 1).trim();
                    if ("0".equals(tail) || "1".equals(tail)) {
                        ask = tail;
                        body = body.substring(0, k2);
                    }
                }
                cmds.add(new String[]{vendor, nm, body, ask});
            }
        }
    }

    private void seed() {
        if (Prefs.getInt("qcSeedVer", 0) >= SEED_VER) return;
        List<String> vs = vendors();
        boolean added = false;
        for (String[] d : PAGING) {
            if (!vs.contains(d[0])) continue;
            boolean hit = false;
            for (String[] e : cmds) {
                if (e[0].equals(d[0]) && "关闭回显分屏".equals(e[1])) {
                    if (!e[2].equals(d[1])) {
                        e[2] = d[1];
                        added = true;
                    }
                    hit = true;
                    break;
                }
            }
            if (!hit) {
                cmds.add(0, new String[]{d[0], "关闭回显分屏", d[1], "0"});
                added = true;
            }
        }
        for (String[] d : SEED) {
            if (!vs.contains(d[0])) continue;
            boolean has = false;
            for (String[] e : cmds) {
                if (e[0].equals(d[0]) && (e[1].equals(d[1]) || e[2].trim().equals(d[2]))) {
                    has = true;
                    break;
                }
            }
            if (!has) {
                cmds.add(new String[]{d[0], d[1], d[2], "0"});
                added = true;
            }
        }
        if (added) save();
        Prefs.setInt("qcSeedVer", SEED_VER);
    }

    public void save() {
        StringBuilder b = new StringBuilder();
        for (String[] e : cmds) {
            if (b.length() > 0) b.append('\n');
            b.append(e[0]).append(VER).append(e[1]).append(SEP).append(e[2])
                    .append(SEP).append(isConfirm(e) ? "1" : "0");
        }
        Prefs.set("qc", b.toString());
    }

    public int indexOf(String vendor, String name, String body) {
        for (int i = 0; i < cmds.size(); i++) {
            String[] e = cmds.get(i);
            if (e[0].equals(vendor) && (e[1].equals(name) || e[2].trim().equals(body))) return i;
        }
        return -1;
    }

    public void add(String vendor, String name, String body) {
        add(vendor, name, body, false);
    }

    public void add(String vendor, String name, String body, boolean confirm) {
        cmds.add(new String[]{vendor, name, body, confirm ? "1" : "0"});
        save();
    }

    public void update(int idx, String vendor, String name, String body) {
        update(idx, vendor, name, body, idx >= 0 && idx < cmds.size() && isConfirm(cmds.get(idx)));
    }

    public void update(int idx, String vendor, String name, String body, boolean confirm) {
        if (idx < 0 || idx >= cmds.size()) return;
        cmds.set(idx, new String[]{vendor, name, body, confirm ? "1" : "0"});
        save();
    }

    /** 这条命令发出去之前要不要先确认 */
    public static boolean isConfirm(String[] e) {
        return e != null && e.length > 3 && "1".equals(e[3]);
    }

    public void setConfirm(int idx, boolean on) {
        if (idx < 0 || idx >= cmds.size()) return;
        String[] e = cmds.get(idx);
        if (e.length > 3) e[3] = on ? "1" : "0";
        else cmds.set(idx, new String[]{e[0], e[1], e[2], on ? "1" : "0"});
        save();
    }

    public void remove(int idx) {
        if (idx < 0 || idx >= cmds.size()) return;
        cmds.remove(idx);
        save();
    }

    public void move(int idx, int delta) {
        if (idx < 0 || idx >= cmds.size()) return;
        int to = idx + delta;
        if (to < 0 || to >= cmds.size()) return;
        String[] e = cmds.remove(idx);
        cmds.add(to, e);
        save();
    }

    // ================= JSON 导出 / 导入（和安卓版同一份格式） =================

    public String exportJson(String[] only) {
        StringBuilder b = new StringBuilder();
        b.append("{\n  \"app\": \"USBT Console\",\n  \"type\": \"quick-commands\",\n");
        b.append("  \"version\": 1,\n  \"commands\": [");
        boolean first = true;
        for (String[] e : cmds) {
            if (only != null && e != only) continue;
            if (!first) b.append(",");
            first = false;
            b.append("\n    {");
            b.append("\n      \"vendor\": \"").append(jsonEsc(e[0])).append("\",");
            b.append("\n      \"name\": \"").append(jsonEsc(e[1])).append("\",");
            b.append("\n      \"lines\": [");
            String[] ls = splitMulti(e[2]);
            for (int i = 0; i < ls.length; i++) {
                if (i > 0) b.append(", ");
                b.append('"').append(jsonEsc(ls[i])).append('"');
            }
            b.append("]");
            if (isConfirm(e)) b.append(",\n      \"confirm\": true");
            b.append("\n    }");
        }
        b.append("\n  ]\n}\n");
        return b.toString();
    }

    private static String jsonEsc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.toString();
    }

    /** 导入 JSON（安卓/桌面导出的都认），返回 {新增厂商数, 新增命令数}；-1 表示格式不对。 */
    @SuppressWarnings("unchecked")
    public int[] importJson(String text) {
        Object root;
        try {
            root = new MiniJson(text).parse();
        } catch (Throwable t) {
            return new int[]{0, -1};
        }
        if (!(root instanceof java.util.Map)) return new int[]{0, -1};
        Object arr = ((java.util.Map<String, Object>) root).get("commands");
        List<Object> items = new ArrayList<Object>();
        if (arr instanceof List) items.addAll((List<Object>) arr);
        else items.add(root);

        int addedV = 0, addedC = 0;
        for (Object it : items) {
            if (!(it instanceof java.util.Map)) continue;
            java.util.Map<String, Object> c = (java.util.Map<String, Object>) it;
            String vendor = str(c.get("vendor"));
            if (vendor.isEmpty()) vendor = "通用";
            String name = str(c.get("name")).replace("\n", " ").trim();
            StringBuilder body = new StringBuilder();
            Object lines = c.get("lines");
            if (lines instanceof List) {
                for (Object o : (List<Object>) lines) {
                    String l = str(o).trim();
                    if (l.isEmpty()) continue;
                    if (body.length() > 0) body.append(MULTI);
                    body.append(l);
                }
            } else {
                for (String l : str(c.get("cmd")).split("[\\r\\n]+")) {
                    String w = l.trim();
                    if (w.isEmpty()) continue;
                    if (body.length() > 0) body.append(MULTI);
                    body.append(w);
                }
            }
            String b = body.toString();
            if (b.isEmpty()) continue;
            boolean dup = false;
            for (String[] old : cmds) {
                if (old[0].equals(vendor) && old[2].equals(b)) { dup = true; break; }
            }
            if (dup) continue;
            boolean confirm = Boolean.TRUE.equals(c.get("confirm"));
            if (addVendor(vendor)) addedV++;
            cmds.add(new String[]{vendor, name, b, confirm ? "1" : "0"});
            addedC++;
        }
        if (addedC > 0) save();
        return new int[]{addedV, addedC};
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    /** 只够解析导出格式的小 JSON 解析器（对象 / 数组 / 字符串 / 数字 / true false null）。 */
    private static final class MiniJson {
        private final String s;
        private int i;

        MiniJson(String s) { this.s = s == null ? "" : s; }

        Object parse() {
            skip();
            Object v = value();
            skip();
            return v;
        }

        private void skip() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() {
            skip();
            if (i >= s.length()) throw new IllegalArgumentException("eof");
            char c = s.charAt(i);
            if (c == '{') return obj();
            if (c == '[') return arr();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i;
            while (i < s.length() && "-+.0123456789eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new IllegalArgumentException("bad value");
            return Double.valueOf(s.substring(st, i));
        }

        private java.util.Map<String, Object> obj() {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            i++;                       // {
            skip();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (i < s.length()) {
                skip();
                String k = string();
                skip();
                if (i < s.length() && s.charAt(i) == ':') i++;
                m.put(k, value());
                skip();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; break; }
                break;
            }
            return m;
        }

        private List<Object> arr() {
            List<Object> l = new ArrayList<Object>();
            i++;                       // [
            skip();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (i < s.length()) {
                l.add(value());
                skip();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; break; }
                break;
            }
            return l;
        }

        private String string() {
            if (i >= s.length() || s.charAt(i) != '"') throw new IllegalArgumentException("not string");
            i++;
            StringBuilder b = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') break;
                if (c != '\\') { b.append(c); continue; }
                if (i >= s.length()) break;
                char n = s.charAt(i++);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        if (i + 4 <= s.length()) {
                            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        break;
                    default: b.append(n);
                }
            }
            return b.toString();
        }
    }

    public static String[] splitMulti(String body) {
        return body.split(String.valueOf(MULTI));
    }
}
