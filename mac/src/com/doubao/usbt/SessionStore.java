package com.doubao.usbt;

import java.util.ArrayList;
import java.util.List;

/** 会话档案持久化：存在 prefs 的 sessions 键，每行一条，字段以 \u0001 分隔。 */
public final class SessionStore {

    private static final String KEY = "sessions";
    private static final String FKEY = "folders";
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
            s.folder = f.length > 11 ? f[11] : "";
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

    /** 按「类型 + 连接标识」去重保存：同一设备重复连接不会新增条目，保留原 id 与命名。 */
    public void upsertByIdentity(Session s) {
        List<Session> all = list();
        String key = identity(s);
        for (int i = 0; i < all.size(); i++) {
            Session e = all.get(i);
            if (identity(e).equals(key)) {
                s.id = e.id;
                if (s.name == null || s.name.trim().isEmpty()) s.name = e.name;
                // 按身份去重时保留原归属文件夹，避免重新连接后档案被挪回根目录
                s.folder = e.folder;
                all.set(i, s);
                save(all);
                return;
            }
        }
        all.add(s);
        save(all);
    }

    /** 重排：把 s 移到目标文件夹；anchorId 为空时插到该文件夹末尾，否则插到锚点会话之前/之后。 */
    public void moveTo(Session s, String folder, String anchorId, boolean before) {
        if (s == null) return;
        if (folder == null) folder = "";
        List<Session> all = list();
        all.removeIf(x -> x.id.equals(s.id));
        s.folder = folder;
        if (anchorId != null) {
            int ai = -1;
            for (int i = 0; i < all.size(); i++) if (anchorId.equals(all.get(i).id)) { ai = i; break; }
            if (ai >= 0) {
                all.add(before ? ai : ai + 1, s);
                save(all);
                return;
            }
        }
        int last = -1;
        for (int i = 0; i < all.size(); i++) if (folder.equals(all.get(i).folder)) last = i;
        if (last < 0) all.add(s); else all.add(last + 1, s);
        save(all);
    }

    private static String identity(Session s) {
        switch (s.type) {
            case Session.SERIAL: return "serial|" + s.port;
            case Session.BLE:    return "ble|" + s.port;
            case Session.SSH:
            case Session.TELNET: return s.type + "|" + s.host + ":" + s.netPort;
            default:             return s.type + "|" + s.port;
        }
    }

    public void delete(String id) {
        List<Session> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) { all.remove(i); break; }
        }
        save(all);
    }

    // ---------------- 文件夹 ----------------

    /** 已保存的文件夹名（不含根目录），按创建顺序。 */
    public List<String> folders() {
        List<String> out = new ArrayList<String>();
        String raw = Prefs.getString(FKEY, "");
        for (String f : raw.split(SEP)) {
            if (!f.isEmpty() && !out.contains(f)) out.add(f);
        }
        return out;
    }

    public void addFolder(String name) {
        if (name == null || name.trim().isEmpty()) return;
        List<String> f = folders();
        if (!f.contains(name)) { f.add(name); saveFolders(f); }
    }

    /** 重命名文件夹：文件夹列表改名，归属该夹的会话一并改到新名。 */
    public void renameFolder(String oldName, String newName) {
        if (oldName == null || newName == null || newName.isEmpty()) return;
        List<String> f = folders();
        for (int i = 0; i < f.size(); i++) if (f.get(i).equals(oldName)) f.set(i, newName);
        saveFolders(f);
        List<Session> all = list();
        for (Session s : all) {
            if (oldName.equals(s.folder)) { s.folder = newName; upsert(s); }
        }
    }

    /** 删除文件夹：里面的会话移回根目录。 */
    public void removeFolder(String name) {
        List<String> f = folders();
        f.remove(name);
        saveFolders(f);
        List<Session> all = list();
        for (Session s : all) {
            if (name.equals(s.folder)) { s.folder = ""; upsert(s); }
        }
    }

    private void saveFolders(List<String> f) {
        StringBuilder b = new StringBuilder();
        for (String n : f) { if (b.length() > 0) b.append(SEP); b.append(n); }
        Prefs.set(FKEY, b.toString());
    }

    private void save(List<Session> all) {
        StringBuilder b = new StringBuilder();
        for (Session s : all) {
            if (b.length() > 0) b.append('\n');
            b.append(s.id).append(SEP).append(s.type).append(SEP).append(s.name).append(SEP)
             .append(s.port).append(SEP).append(s.baud).append(SEP)
             .append(s.host).append(SEP).append(s.netPort).append(SEP)
             .append(s.user).append(SEP).append(s.pass).append(SEP)
             .append(s.keyPath).append(SEP).append(s.keyPass).append(SEP)
             .append(s.folder == null ? "" : s.folder);
        }
        Prefs.set(KEY, b.toString());
    }
}
