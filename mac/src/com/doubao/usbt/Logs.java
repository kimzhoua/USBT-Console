package com.doubao.usbt;

import java.io.File;
import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 日志：自动记录的会话与手动保存分开存，索引在 prefs，文件在本机 logs 目录。 */
public final class Logs {

    public static final String AUTO_TAG = "a";
    private static final int AUTO_KEEP = 100;
    private static final int MAN_KEEP = 100;

    private final SimpleDateFormat stamp = new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.CHINA);
    private final SimpleDateFormat clock = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);

    /** 每条在线会话一个自动记录器，键为其 LiveSession。 */
    private final Map<Object, AutoRec> autos = new HashMap<>();
    /** 定时统一落盘所有记录器，进程被杀时也不会丢掉开头那几屏。 */
    private javax.swing.Timer autoTimer;

    /** 单条会话的自动记录：文件、缓冲、回删边界都自己持有。 */
    private final class AutoRec {
        final Object key;
        final File file;
        final long ts;
        final String dev;
        final StringBuilder buf = new StringBuilder();
        /** 本次会话是否已写进过真实内容（只有文件头就丢弃，不留空记录）。 */
        boolean hasData;
        /** 文件头写完时的字节数，回删不能啃到文件头。 */
        long bodyStart;

        AutoRec(Object key, String dev) {
            this.key = key;
            this.ts = System.currentTimeMillis();
            this.dev = dev == null ? "" : dev.trim();
            String fn = "auto_" + stamp.format(new Date(ts)) + ".txt";
            this.file = new File(dir(), fn);
            buf.append("# USBT Console 会话记录\n# 开始 ").append(time(ts)).append('\n');
            if (dev.length() > 0) buf.append("# 设备 ").append(dev).append('\n');
            buf.append('\n');
            flush();
            bodyStart = file.length();
        }

        void append(String s) {
            buf.append(s);
            hasData = true;
            if (buf.length() > 32000) flush();
        }

        void flush() {
            if (buf.length() == 0) return;
            writeFile(file.getName(), buf.toString());
            buf.setLength(0);
        }

        /** 屏幕上回删了 n 个字符（退格 / 方向键删除 / 抹掉分页提示），日志里也退掉，跟屏幕一致。 */
        void trimTail(int n) {
            if (n <= 0) return;
            int need = n;
            while (need > 0) {
                int bl = buf.length();
                if (bl > 0) {
                    if (buf.charAt(bl - 1) == '\n') break;   // 不跨行删
                    buf.setLength(bl - 1);
                    need--;
                } else if (trimFileChars()) {
                    need--;
                } else {
                    break;
                }
            }
        }

        /** 从已落盘的文件末尾退掉一个字符（UTF-8 按字符边界退），不跨行。 */
        private boolean trimFileChars() {
            if (!file.exists()) return false;
            RandomAccessFile raf = null;
            try {
                raf = new RandomAccessFile(file, "rw");
                long len = raf.length();
                if (len <= bodyStart) return false;
                int take = (int) Math.min(len, 8);
                byte[] tail = new byte[take];
                raf.seek(len - take);
                raf.readFully(tail);
                if (tail[take - 1] == '\n') return false;
                int k = take - 1;
                while (k > 0 && (tail[k] & 0xC0) == 0x80) k--;      // 跳到这个字符的起始字节
                raf.setLength(len - (take - k));
                return true;
            } catch (Throwable t) {
                return false;
            } finally {
                try { if (raf != null) raf.close(); } catch (Throwable ignored) { }
            }
        }

        void stop() {
            flush();
            File f = file;
            boolean hd = hasData;
            if (!hd || !f.exists()) {
                if (f.exists()) f.delete();
                return;
            }
            List<String[]> idx = index();
            String title = dev.length() > 0 ? dev + " · " + time(ts) : time(ts);
            idx.add(0, new String[]{String.valueOf(ts), title, f.getName(), AUTO_TAG});
            trimIndex(idx);
            writeIndex(idx);
        }
    }

    private void ensureTimer() {
        if (autoTimer != null) return;
        autoTimer = new javax.swing.Timer(1200, e -> {
            for (AutoRec r : autos.values()) r.flush();
        });
        autoTimer.setCoalesce(true);
        autoTimer.start();
    }

    public File dir() {
        File d = new File(Prefs.dataDir(), "logs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public String time(long ts) {
        return clock.format(new Date(ts));
    }

    // ---------- 索引 ----------

    public List<String[]> index() {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : Prefs.getString("logidx", "").split("\n")) {
            if (line.trim().length() == 0) continue;
            String[] p = line.split("\u0001", -1);
            if (p.length < 2) continue;
            String file = p.length >= 3 && p[2].length() > 0 ? p[2] : p[0] + ".txt";
            String kind = p.length >= 4 ? p[3] : "";
            out.add(new String[]{p[0], p[1], file, kind});
        }
        return out;
    }

    private void writeIndex(List<String[]> idx) {
        StringBuilder b = new StringBuilder();
        for (String[] e : idx) {
            if (b.length() > 0) b.append('\n');
            b.append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : e[0] + ".txt")
                    .append('\u0001').append(e.length > 3 ? e[3] : "");
        }
        Prefs.set("logidx", b.toString());
    }

    public boolean isAuto(String[] e) {
        return e != null && e.length > 3 && AUTO_TAG.equals(e[3]);
    }

    private void trimIndex(List<String[]> idx) {
        List<String[]> keep = new ArrayList<String[]>();
        int autoN = 0, manN = 0;
        for (int i = idx.size() - 1; i >= 0; i--) {
            String[] e = idx.get(i);
            boolean auto = isAuto(e);
            if (auto) {
                if (++autoN > AUTO_KEEP) { dropFile(e); continue; }
            } else {
                if (++manN > MAN_KEEP) { dropFile(e); continue; }
            }
            keep.add(0, e);
        }
        idx.clear();
        idx.addAll(keep);
    }

    private void dropFile(String[] e) {
        String fn = e.length > 2 && e[2].length() > 0 ? e[2] : e[0] + ".txt";
        File f = new File(dir(), fn);
        if (f.exists()) f.delete();
    }

    /** 文件名主干：只留中英文、数字、下划线、连字符，点、「·」、空格等一律换成下划线 */
    public static String stem(String s) {
        if (s == null) return "";
        String t = s.trim().replaceAll("[^0-9A-Za-z\\u4e00-\\u9fff_-]+", "_");
        t = t.replaceAll("_+", "_");
        while (t.startsWith("_")) t = t.substring(1);
        while (t.endsWith("_")) t = t.substring(0, t.length() - 1);
        if (t.length() > 60) t = t.substring(0, 60);
        return t;
    }

    // ---------- 手动保存 ----------

    public String saveManual(String custom, String dev, String text) {
        if (text == null || text.trim().length() == 0) return null;
        long ts = System.currentTimeMillis();
        String fn;
        String title;
        String want = custom == null ? "" : custom.trim();
        if (want.length() > 0) {
            String base = stem(want);
            if (base.isEmpty()) base = "log";
            if (base.length() > 40) base = base.substring(0, 40);
            String t = stamp.format(new Date(ts));
            base = base + "_" + t;
            fn = base + ".txt";
            int k = 2;
            while (new File(dir(), fn).exists()) { fn = base + "_" + k + ".txt"; k++; }
            title = want + " · " + time(ts);
        } else {
            String who = dev == null ? "" : dev.trim();
            String base = (who.length() > 0 ? stem(who) + "_" : "")
                    + stamp.format(new Date(ts));
            fn = base + ".txt";
            int k = 2;
            while (new File(dir(), fn).exists()) { fn = base + "_" + k + ".txt"; k++; }
            title = who.length() > 0 ? who + " · " + time(ts) : time(ts);
        }
        writeFile(fn, text);
        List<String[]> idx = index();
        idx.add(0, new String[]{String.valueOf(ts), title, fn, ""});
        trimIndex(idx);
        writeIndex(idx);
        return title;
    }

    // ---------- 自动记录 ----------

    /** 为某条会话开一个独立自动记录文件；重复调用不重开。 */
    public void startAuto(Object key, String dev) {
        if (key == null || autos.containsKey(key)) return;
        autos.put(key, new AutoRec(key, dev));
        ensureTimer();
    }

    public void appendIn(Object key, String s) {
        AutoRec r = key == null ? null : autos.get(key);
        if (r != null && s != null && s.length() > 0) r.append(s);
    }

    /** 屏幕上回删了 n 个字符（退格 / 方向键删除 / 抹掉分页提示），对应会话日志里也退掉。 */
    public void trimTail(Object key, int n) {
        AutoRec r = key == null ? null : autos.get(key);
        if (r != null) r.trimTail(n);
    }

    /** 结束某条会话的自动记录并落盘登记；其它在线会话不受影响。 */
    public void stopAuto(Object key) {
        if (key == null) return;
        AutoRec r = autos.remove(key);
        if (r != null) r.stop();
    }

    /** 退出时统一落盘并登记所有仍在进行的自动记录。 */
    public void stopAllAuto() {
        for (AutoRec r : new ArrayList<>(autos.values())) r.stop();
        autos.clear();
    }

    /** App 被杀掉没登记的自动日志，打开列表时补进来 */
    public void adoptOrphans() {
        File[] fs = dir().listFiles();
        if (fs == null || fs.length == 0) return;
        List<String[]> idx = index();
        boolean changed = false;
        for (File f : fs) {
            String fn = f.getName();
            if (!fn.startsWith("auto_") || !fn.endsWith(".txt")) continue;
            if (f.length() < 24) continue;
            boolean has = false;
            for (String[] e : idx) {
                if (e.length > 2 && fn.equals(e[2])) { has = true; break; }
            }
            if (has) continue;
            long ts = f.lastModified();
            String title = "上次会话 · " + time(ts);
            String[] item = new String[]{String.valueOf(ts), title, fn, AUTO_TAG};
            int at = idx.size();
            for (int i = 0; i < idx.size(); i++) {
                long t;
                try { t = Long.parseLong(idx.get(i)[0]); } catch (Throwable ex) { t = 0; }
                if (ts > t) { at = i; break; }
            }
            idx.add(at, item);
            changed = true;
        }
        if (changed) { trimIndex(idx); writeIndex(idx); }
    }

    // ---------- 读写 / 删除 ----------

    private void writeFile(String fn, String text) {
        try {
            FileOutputStream fo = new FileOutputStream(new File(dir(), fn), true);
            fo.write(text.getBytes(Charset.forName("UTF-8")));
            fo.close();
        } catch (Throwable ignored) {
        }
    }

    public String read(String fn) {
        try {
            File f = new File(dir(), fn);
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r <= 0) break;
                off += r;
            }
            in.close();
            return new String(buf, 0, off, Charset.forName("UTF-8"));
        } catch (Throwable e) {
            return "";
        }
    }

    public long size(String fn) {
        File f = new File(dir(), fn);
        return f.exists() ? f.length() : 0;
    }

    public void delete(String ts, String fn) {
        File f = new File(dir(), fn);
        if (f.exists()) f.delete();
        List<String[]> idx = index();
        for (int k = 0; k < idx.size(); k++) {
            if (idx.get(k)[0].equals(ts)) { idx.remove(k); break; }
        }
        writeIndex(idx);
    }

    /** 按范围删日志：a=自动、m=手动、all=全部；返回删掉的条数 */
    public int purge(String scope) {
        List<String[]> idx = index();
        List<String[]> keep = new ArrayList<String[]>();
        int gone = 0;
        for (String[] e : idx) {
            boolean auto = isAuto(e);
            boolean hit = "all".equals(scope) || (auto ? "a".equals(scope) : "m".equals(scope));
            if (hit) {
                dropFile(e);
                gone++;
            } else {
                keep.add(e);
            }
        }
        writeIndex(keep);
        return gone;
    }

    public int[] counts() {
        int a = 0, m = 0;
        for (String[] e : index()) {
            if (isAuto(e)) a++;
            else m++;
        }
        return new int[]{a, m};
    }

    public String sizeText(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", n / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", n / 1048576f);
    }
}
