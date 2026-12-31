package com.doubao.usbt;

import java.util.ArrayList;
import java.util.List;

/** 会话档案持久化：存在 prefs 的 sessions 键，每行一条，字段以 \u0001 分隔。 */
public final class SessionStore {

    private static final String KEY = "sessions";
    private static final String SEP = "\u0001";

    public List<Session> list() {
        List<Session> out = new ArrayList<Session>();
        String raw = Prefs.getString(KEY, "");
        for (String line : raw.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] f = line.split(SEP, -1);
            if (f.length < 11) continue;
            Session s = new Session();
            s.id = f[0]; s.type = f[1]; s.name = f[2];
            s.port = f[3]; s.baud = f[4];
            s.host = f[5]; s.netPort = f[6];
            s.user = f[7]; s.pass = f[8];
            s.keyPath = f[9]; s.keyPass = f[10];
            out.add(s);
        }
        return out;
    }

    public Session get(String id) {
        for (Session s : list()) if (s.id.equals(id)) return s;
        return null;
    }

    public void upsert(Session s) {
        List<Session> all = list();
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(s.id)) { all.set(i, s); found = true; break; }
        }
        if (!found) all.add(s);
        save(all);
    }

    public void delete(String id) {
        List<Session> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) { all.remove(i); break; }
        }
        save(all);
    }

    private void save(List<Session> all) {
        StringBuilder b = new StringBuilder();
        for (Session s : all) {
            if (b.length() > 0) b.append('\n');
            b.append(s.id).append(SEP).append(s.type).append(SEP).append(s.name).append(SEP)
             .append(s.port).append(SEP).append(s.baud).append(SEP)
             .append(s.host).append(SEP).append(s.netPort).append(SEP)
             .append(s.user).append(SEP).append(s.pass).append(SEP)
             .append(s.keyPath).append(SEP).append(s.keyPass);
        }
        Prefs.set(KEY, b.toString());
    }
}
