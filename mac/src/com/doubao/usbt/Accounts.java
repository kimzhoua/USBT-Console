package com.doubao.usbt;

import java.util.ArrayList;
import java.util.List;

/** 已存账号：名字 / 用户名 / 密码，纯本机保存。 */
public final class Accounts {

    public List<String[]> list() {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : Prefs.getString("qpl", "").split("\n")) {
            if (line.length() == 0) continue;
            String[] f = line.split("\u0001", -1);
            if (f.length < 2) continue;
            out.add(new String[]{f[0], f[1], f.length > 2 ? f[2] : ""});
        }
        if (out.isEmpty()) {
            String u = Prefs.getString("qp_user", "");
            String w = Prefs.getString("qp_pass", "");
            if (u.length() > 0 || w.length() > 0) {
                out.add(new String[]{u.length() > 0 ? u : "默认", u, w});
            }
        }
        return out;
    }

    private void save(List<String[]> ls) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : ls) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\u0001').append(e[1]).append('\u0001').append(e[2]);
        }
        Prefs.set("qpl", sb.toString());
    }

    public String selected() {
        return Prefs.getString("qpsel", "");
    }

    private void select(String name) {
        Prefs.set("qpsel", name == null ? "" : name);
    }

    private boolean nameTaken(List<String[]> ls, String n, String except) {
        for (String[] e : ls) {
            if (e[0].equals(n) && !e[0].equals(except)) return true;
        }
        return false;
    }

    /** 有当前选中就更新它，否则新建一条 */
    public String persist(String u, String w) {
        List<String[]> ls = list();
        int hit = -1;
        String now = selected();
        for (int i = 0; i < ls.size(); i++) if (ls.get(i)[0].equals(now)) hit = i;
        if (hit < 0) {
            for (int i = 0; i < ls.size(); i++) if (ls.get(i)[1].equals(u)) { hit = i; break; }
        }
        if (hit < 0) {
            String base = u.length() > 0 ? u : "账号";
            String n = base;
            int k = 2;
            while (nameTaken(ls, n, null)) { n = base + " " + k; k++; }
            ls.add(new String[]{n, u, w});
            hit = ls.size() - 1;
        } else {
            ls.get(hit)[1] = u;
            ls.get(hit)[2] = w;
        }
        save(ls);
        select(ls.get(hit)[0]);
        Prefs.set("qp_user", u);
        Prefs.set("qp_pass", w);
        return ls.get(hit)[0];
    }

    public void select(String name, String u, String w) {
        select(name);
        Prefs.set("qp_user", u);
        Prefs.set("qp_pass", w);
    }

    public void rename(String older, String n) {
        List<String[]> ls = list();
        for (String[] e : ls) {
            if (e[0].equals(older)) e[0] = n;
        }
        save(ls);
        if (older.equals(selected())) select(n);
    }

    public void delete(String name) {
        List<String[]> keep = new ArrayList<String[]>();
        for (String[] e : list()) if (!e[0].equals(name)) keep.add(e);
        save(keep);
        if (name.equals(selected())) select(keep.isEmpty() ? "" : keep.get(0)[0]);
    }
}
