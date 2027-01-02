package com.doubao.bleterm.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 「日志记录」面板的唯一实现：终端里的日志页和首页的日志页都用这一个类，
 * 以后改日志界面只改这里，两边一起变。
 *
 * <p>用法：宿主（Activity）自己搭好弹层外壳（标题栏、滚动区、底部提示），
 * 把内容容器 list、遮罩层的父容器 overlay、滚动区 scroll 交给本类，
 * 然后调 {@link #render()} 即可；预览界面仍由宿主提供，通过 {@link Host#preview} 回调。</p>
 */
public class LogSheet {

    /** 宿主必须提供的能力：打开预览、渲染完收尾（夹高度 / 加底部留白） */
    public interface Host {
        void preview(String ts, String fileName, String title);

        void afterRender();
    }

    private static final String PREF = "bleterm";
    private static final String LOG_INDEX = "logidx";
    private static final String AUTO_TAG = "a";
    private static final String SCALE_KEY = "logListScale";

    private final Activity act;
    private final Palette p;
    private final LinearLayout list;
    private final FrameLayout overlay;
    private final ScrollView scroll;
    private final Host host;

    private float scale = 1f;
    /** "" = 分组首页；"a" = 自动记录；"m" = 手动保存 */
    private String scope = "";
    private boolean olderOpen;
    private boolean pickMode;
    private final LinkedHashSet<String> picked = new LinkedHashSet<String>();

    public LogSheet(Activity act, Palette p, LinearLayout list, FrameLayout overlay,
                    ScrollView scroll, Host host) {
        this.act = act;
        this.p = p;
        this.list = list;
        this.overlay = overlay;
        this.scroll = scroll;
        this.host = host;
        float s = act.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat(SCALE_KEY, 1f);
        this.scale = (s < 0.85f || s > 1.6f) ? 1f : s;
        if (scroll != null) attachPinch(scroll);
    }

    /** 回到分组首页（每次打开日志面板时调） */
    public void reset() {
        scope = "";
        olderOpen = false;
        pickMode = false;
        picked.clear();
    }

    public boolean atRoot() {
        return scope.length() == 0;
    }

    /** 从某一类退到分组首页（宿主标题栏的返回键用） */
    public void back() {
        scope = "";
        pickMode = false;
        picked.clear();
        render();
    }

    // ───────────────────────── 数据层（两个入口共用） ─────────────────────────

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "logs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static List<String[]> index(Context c) {
        List<String[]> out = new ArrayList<String[]>();
        String raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(LOG_INDEX, "");
        for (String line : raw.split("\n")) {
            if (line.trim().length() == 0) continue;
            String[] parts = line.split("\u0001");
            if (parts.length < 2) continue;
            String file = parts.length >= 3 && parts[2].length() > 0 ? parts[2] : parts[0] + ".txt";
            String kind = parts.length >= 4 ? parts[3] : "";
            out.add(new String[]{parts[0], parts[1], file, kind});
        }
        return out;
    }

    public static void writeIndex(Context c, List<String[]> rows) {
        StringBuilder b = new StringBuilder();
        for (String[] e : rows) {
            if (b.length() > 0) b.append('\n');
            b.append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : e[0] + ".txt")
                    .append('\u0001').append(e.length > 3 ? e[3] : "");
        }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(LOG_INDEX, b.toString()).apply();
    }

    public static boolean isAuto(String[] e) {
        return e != null && e.length > 3 && AUTO_TAG.equals(e[3]);
    }

    public static String read(Context c, String fileName) {
        if (fileName == null || fileName.length() == 0) return "";
        File f = new File(dir(c), fileName);
        if (!f.exists()) return "";
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int n = 0;
            while (n < buf.length) {
                int r = in.read(buf, n, buf.length - n);
                if (r <= 0) break;
                n += r;
            }
            in.close();
            return new String(buf, 0, n, "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    private long dayStartTs() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private long tsOf(String s) {
        try {
            return Long.parseLong(s);
        } catch (Throwable e) {
            return 0L;
        }
    }

    // ───────────────────────── 渲染 ─────────────────────────

    public void render() {
        if (list == null) return;
        list.removeAllViews();
        List<String[]> idx = index(act);
        if (idx.isEmpty()) {
            list.addView(emptyState());
            if (host != null) host.afterRender();
            return;
        }
        // 选过但已经被删掉的条目先摘出去
        for (java.util.Iterator<String> it = picked.iterator(); it.hasNext(); ) {
            String ts = it.next();
            boolean alive = false;
            for (String[] e : idx) {
                if (e[0].equals(ts)) { alive = true; break; }
            }
            if (!alive) it.remove();
        }

        List<String[]> autos = new ArrayList<String[]>();
        List<String[]> mans = new ArrayList<String[]>();
        for (String[] e : idx) {
            if (isAuto(e)) autos.add(e);
            else mans.add(e);
        }

        if (scope.length() == 0) {
            pickMode = false;
            picked.clear();
            buildGroups(autos, mans);
        } else {
            buildRows("a".equals(scope) ? autos : mans);
        }
        if (host != null) host.afterRender();
    }

    private View emptyState() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(28), dp(34), dp(28), dp(20));
        FrameLayout ic = new FrameLayout(act);
        ic.setBackground(Ui.box(act, p.accentSoft, 16));
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(26), dp(26));
        ip.gravity = Gravity.CENTER;
        ic.addView(new IconView(act, "doc", p.accent), ip);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(52), dp(52));
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(ic, blp);
        TextView t = label("还没有日志", 13.5f, p.text, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(10), 0, 0);
        box.addView(t);
        TextView sub = label("连上设备后这里会自动记一份；\n也可以在设置里点「保存日志」存当前屏幕",
                10.5f, p.hint, false);
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(dp(3), 1f);
        sub.setPadding(0, dp(6), 0, 0);
        box.addView(sub);
        return box;
    }

    /** 第一层：两个分组入口 */
    private void buildGroups(List<String[]> autos, List<String[]> mans) {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(2), dp(6), dp(8));
        TextView hint = label("先选一类，进去才能多选分享", 10.5f, p.hint, false);
        bar.addView(hint, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView purge = label("全部删除", 11f, p.danger, true);
        purge.setPadding(dp(10), dp(6), dp(10), dp(6));
        purge.setBackground(Ui.tap(act, p, p.field, 12));
        purge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPurge();
            }
        });
        bar.addView(purge);
        list.addView(bar);

        list.addView(groupRow("a", "自动记录", autos.size(),
                "每次连上设备自动存一份", "clock"), groupLp());
        list.addView(groupRow("m", "手动保存", mans.size(),
                "点「保存日志」才有", "doc"), groupLp());
    }

    private LinearLayout.LayoutParams groupLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ldp(62));
        rl.leftMargin = dp(10);
        rl.rightMargin = dp(10);
        rl.topMargin = dp(8);
        return rl;
    }

    private LinearLayout groupRow(final String sc, String name, final int count,
                                  String sub, String icon) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackground(Ui.tap(act, p, p.field, 15));

        LinearLayout icWrap = new LinearLayout(act);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(act, "a".equals(sc) ? p.press : p.accentSoft, 12));
        icWrap.addView(new IconView(act, icon, "a".equals(sc) ? p.sub : p.accent),
                new LinearLayout.LayoutParams(dp(17), dp(17)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(12);
        TextView nm = label(name, lsp(13.5f), p.text, true);
        texts.addView(nm);
        TextView st = label(sub, lsp(10f), p.hint, false);
        st.setPadding(0, dp(2), 0, 0);
        texts.addView(st);
        row.addView(texts, tlp);

        row.addView(label(count + " 条", lsp(11f), count > 0 ? p.sub : p.hint, true));
        TextView arrow = label("›", 20, p.hint, false);
        arrow.setPadding(dp(8), 0, 0, 0);
        row.addView(arrow);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scope = sc;
                olderOpen = false;      // 每次进来只先看今天的
                pickMode = false;
                picked.clear();
                render();
            }
        });
        return row;
    }

    /** 第二层：某一类的日志列表 */
    private void buildRows(List<String[]> rows) {
        boolean auto = "a".equals(scope);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), dp(2), dp(8), dp(6));

        FrameLayout back = miniIcon("back", p.text);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                back();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(dp(32), dp(32)));

        String title = pickMode
                ? ("已选 " + picked.size() + " / " + rows.size() + " 条")
                : ((auto ? "自动记录" : "手动保存") + " · " + rows.size() + " 条");
        TextView t = label(title, 12.5f, p.text, true);
        t.setPadding(dp(4), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pick = label(pickMode ? "取消" : "多选", 11.5f, p.accent, true);
        pick.setPadding(dp(10), dp(6), dp(10), dp(6));
        pick.setBackground(Ui.tap(act, p, p.field, 12));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickMode = !pickMode;
                picked.clear();
                render();
            }
        });
        head.addView(pick);
        list.addView(head);

        if (pickMode) {
            LinearLayout acts = new LinearLayout(act);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setPadding(dp(10), 0, dp(10), dp(4));

            final List<String[]> all = rows;
            boolean allOn = picked.size() > 0 && picked.size() >= rows.size();
            acts.addView(flatBtn(allOn ? "取消全选" : "全选", p.text, p.field,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            boolean everything = picked.size() >= all.size();
                            picked.clear();
                            if (!everything) for (String[] e : all) picked.add(e[0]);
                            render();
                        }
                    }), new LinearLayout.LayoutParams(0, dp(40), 1f));

            final int n = picked.size();
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, dp(40), 1.6f);
            zlp.leftMargin = dp(8);
            acts.addView(flatBtn(n == 0 ? "分享所选"
                            : (n == 1 ? "分享所选 1 条" : "分享所选 " + n + " 条（zip）"),
                    n == 0 ? p.hint : p.onAccent, n == 0 ? p.field : p.accent,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (picked.isEmpty()) {
                                toast("先选几条日志");
                                return;
                            }
                            sharePicked(all);
                        }
                    }), zlp);
            list.addView(acts);
        }

        if (rows.isEmpty()) {
            TextView none = label("这一类还没有日志", 11.5f, p.hint, false);
            none.setPadding(dp(16), dp(14), dp(16), dp(6));
            list.addView(none);
            return;
        }

        // 按天折叠：只先铺今天的，今天之前的收在一颗胶囊下面
        List<String[]> today = new ArrayList<String[]>();
        List<String[]> older = new ArrayList<String[]>();
        long from = dayStartTs();
        for (String[] e : rows) {
            if (tsOf(e[0]) >= from) today.add(e);
            else older.add(e);
        }

        if (today.isEmpty()) {
            TextView none = label(auto ? "今天还没有记录" : "今天还没有保存的日志", 11f, p.hint, false);
            none.setPadding(dp(16), dp(10), dp(16), dp(2));
            list.addView(none);
        }
        for (String[] e : today) list.addView(logRow(e, auto), rowLp());
        if (!older.isEmpty()) {
            final String openTxt = auto ? "收起更早的记录（" + older.size() + " 条）"
                    : "收起今天之前的（" + older.size() + " 条）";
            final String shutTxt = auto ? "更早的记录 · " + older.size() + " 条 · 点开看全部"
                    : "今天之前的 · " + older.size() + " 条 · 点开看全部";
            TextView fold = label(olderOpen ? openTxt : shutTxt, lsp(11.5f), p.accent, true);
            fold.setGravity(Gravity.CENTER);
            fold.setBackground(Ui.tap(act, p, p.accentSoft, 12));
            fold.setPadding(dp(10), ldp(9), dp(10), ldp(9));
            fold.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    olderOpen = !olderOpen;
                    render();
                }
            });
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.leftMargin = dp(8);
            flp.rightMargin = dp(8);
            flp.topMargin = dp(6);
            flp.bottomMargin = dp(2);
            list.addView(fold, flp);
            if (olderOpen) {
                for (String[] e : older) list.addView(logRow(e, auto), rowLp());
            }
        }
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ldp(56));
        rl.leftMargin = dp(8);
        rl.rightMargin = dp(8);
        rl.topMargin = dp(6);
        return rl;
    }

    private LinearLayout logRow(final String[] e, boolean auto) {
        if (pickMode) return pickRow(e, auto);
        final String ts = e[0];
        final String fn = e[2];
        final String title = e[1];
        File f = new File(dir(act), fn);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(4), 0);
        row.setBackground(Ui.tap(act, p, p.field, 15));

        LinearLayout icWrap = new LinearLayout(act);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(act, auto ? p.press : p.accentSoft, 11));
        icWrap.addView(new IconView(act, auto ? "clock" : "doc", auto ? p.sub : p.accent),
                new LinearLayout.LayoutParams(dp(15), dp(15)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(32), dp(32)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        tlp.rightMargin = dp(4);
        TextView nm = label(title, lsp(12.5f), p.text, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nm);
        TextView sub = label((auto ? "自动记录 · " : "") + fn + " · " + sizeText(size),
                lsp(10f), p.hint, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, tlp);

        FrameLayout share = miniIcon("share", p.accent);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareOne(fn, title);
            }
        });
        row.addView(share, new LinearLayout.LayoutParams(dp(32), dp(32)));

        FrameLayout del = miniIcon("trash", p.hint);
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askConfirm("删除这条日志「" + title + "」？日志文件会一起从本机删掉，删了找不回来。",
                        "删除", new Runnable() {
                            @Override
                            public void run() {
                                File df = new File(dir(act), fn);
                                if (df.exists()) df.delete();
                                List<String[]> cur = index(act);
                                for (int k = 0; k < cur.size(); k++) {
                                    if (cur.get(k)[0].equals(ts)) {
                                        cur.remove(k);
                                        break;
                                    }
                                }
                                writeIndex(act, cur);
                                toast("已删除");
                                render();
                            }
                        });
            }
        });
        row.addView(del, new LinearLayout.LayoutParams(dp(32), dp(32)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (host != null) host.preview(ts, fn, title);
            }
        });
        return row;
    }

    /** 多选模式下的一行 */
    private LinearLayout pickRow(final String[] e, boolean auto) {
        final boolean on = picked.contains(e[0]);
        File f = new File(dir(act), e[2]);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(Ui.tap(act, p, on ? p.accentSoft : p.field, 15, on ? p.accent : p.stroke));

        LinearLayout icWrap = new LinearLayout(act);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(act, on ? p.accent : (auto ? p.press : p.accentSoft), 11));
        icWrap.addView(new IconView(act, on ? "check" : (auto ? "clock" : "doc"),
                on ? p.onAccent : (auto ? p.sub : p.accent)),
                new LinearLayout.LayoutParams(dp(15), dp(15)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(32), dp(32)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        tlp.rightMargin = dp(4);
        TextView nm = label(e[1], lsp(12.5f), p.text, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nm);
        TextView sub = label((auto ? "自动记录 · " : "") + e[2] + " · " + sizeText(size),
                lsp(10f), p.hint, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, tlp);

        row.addView(label(on ? "已选" : "", 10.5f, p.accent, true));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!picked.remove(e[0])) picked.add(e[0]);
                render();
            }
        });
        return row;
    }

    // ───────────────────────── 分享 ─────────────────────────

    private void shareOne(String fn, String title) {
        String body = read(act, fn);
        if (body.length() == 0) {
            toast("日志内容为空");
            return;
        }
        String name = Exports.safeName(title.length() == 0 ? "日志" : title) + ".txt";
        Uri uri = Exports.saveTxt(act, name, body);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, name);
        if (uri != null) {
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.putExtra(Intent.EXTRA_TEXT, body);
        }
        try {
            act.startActivity(Intent.createChooser(i, "分享日志"));
            if (uri != null) toast("已导出：" + Exports.where(name));
        } catch (Throwable e) {
            toast("没有可分享的应用");
        }
    }

    private void sharePicked(List<String[]> rows) {
        final ArrayList<String[]> sel = new ArrayList<String[]>();
        for (String[] e : rows) {
            if (picked.contains(e[0])) sel.add(e);
        }
        if (sel.isEmpty()) return;
        if (sel.size() == 1) {
            shareOne(sel.get(0)[2], sel.get(0)[1]);
            return;
        }
        ArrayList<String> names = new ArrayList<String>();
        ArrayList<String> texts = new ArrayList<String>();
        HashSet<String> used = new HashSet<String>();
        for (String[] e : sel) {
            String body = read(act, e[2]);
            if (body.length() == 0) continue;
            String base = Exports.safeName(e[1]) + ".txt";
            String n = base;
            int dup = 2;
            while (!used.add(n.toLowerCase(Locale.CHINA))) {
                n = base.substring(0, base.length() - 4) + "(" + (dup++) + ").txt";
            }
            names.add(n);
            texts.add(body);
        }
        if (texts.isEmpty()) {
            toast("日志内容为空");
            return;
        }
        String zipName = "USBT日志_"
                + new SimpleDateFormat("yyMMdd_HHmm", Locale.CHINA).format(new java.util.Date())
                + "_" + texts.size() + "条.zip";
        Uri uri = Exports.saveZip(act, zipName, names, texts);
        if (uri == null) {
            toast("打包失败：系统版本过低或写入被拒");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/zip");
        send.putExtra(Intent.EXTRA_SUBJECT, zipName);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            act.startActivity(Intent.createChooser(send, "分享 " + texts.size() + " 条日志（zip）"));
            toast("已打包：" + Exports.where(zipName));
        } catch (Throwable e) {
            toast("没有可分享的应用");
        }
    }

    // ───────────────────────── 全部删除（两级确认） ─────────────────────────

    private void showPurge() {
        if (overlay == null) return;
        final FrameLayout layer = new FrameLayout(act);
        if (Build.VERSION.SDK_INT >= 21) layer.setElevation(dp(30));
        View scrim = new View(act);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlay.removeView(layer);
            }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(act, p.card, 22, p.line));
        card.setPadding(dp(16), dp(16), dp(16), dp(12));
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(dp(14));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        clp.leftMargin = dp(18);
        clp.rightMargin = dp(18);
        layer.addView(card, clp);
        overlay.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        purgeChoose(card, layer);
    }

    private void purgeChoose(final LinearLayout card, final FrameLayout layer) {
        card.removeAllViews();
        final int[] n = counts();
        card.addView(label("删除日志", 15f, p.text, true));
        TextView sub = label("先选一类。删掉就找不回来了。", 11.5f, p.sub, false);
        sub.setPadding(0, dp(5), 0, dp(10));
        card.addView(sub);
        card.addView(purgeRow("自动记录的日志", n[0] + " 条", p.text, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, layer, "a");
            }
        }));
        card.addView(purgeRow("手动保存的日志", n[1] + " 条", p.text, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, layer, "m");
            }
        }));
        card.addView(purgeRow("全部日志", (n[0] + n[1]) + " 条", p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, layer, "all");
            }
        }));

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(12);
        card.addView(btns, blp);
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlay.removeView(layer);
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void purgeConfirm(final LinearLayout card, final FrameLayout layer, final String sc) {
        card.removeAllViews();
        final int[] n = counts();
        final int count = "a".equals(sc) ? n[0] : ("m".equals(sc) ? n[1] : n[0] + n[1]);
        String what = "a".equals(sc) ? "自动记录的日志"
                : ("m".equals(sc) ? "手动保存的日志" : "全部日志");
        card.addView(label("确定删除？", 15f, p.text, true));
        TextView sub = label("将删除 " + count + " 条" + what + "，删掉后无法恢复。", 11.5f, p.sub, false);
        sub.setLineSpacing(dp(3), 1f);
        sub.setPadding(0, dp(6), 0, dp(12));
        card.addView(sub);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(btns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeChoose(card, layer);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        okp.leftMargin = dp(10);
        btns.addView(flatBtn("删除", 0xFFFFFFFF, p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int gone = purgeByScope(sc);
                overlay.removeView(layer);
                toast("已删除 " + gone + " 条日志");
                render();
            }
        }), okp);
    }

    private LinearLayout purgeRow(String name, String count, int color, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setBackground(Ui.tap(act, p, p.field, 14));
        row.setOnClickListener(l);
        row.addView(label(name, 13f, color, true), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label(count, 11.5f, p.hint, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private int[] counts() {
        int a = 0, m = 0;
        for (String[] e : index(act)) {
            if (isAuto(e)) a++;
            else m++;
        }
        return new int[]{a, m};
    }

    private int purgeByScope(String sc) {
        List<String[]> idx = index(act);
        List<String[]> keep = new ArrayList<String[]>();
        int gone = 0;
        for (String[] e : idx) {
            boolean auto = isAuto(e);
            boolean hit = "all".equals(sc) || (auto ? "a".equals(sc) : "m".equals(sc));
            if (hit) {
                try {
                    File f = new File(dir(act), e[2]);
                    if (f.exists()) f.delete();
                } catch (Throwable ignore) {
                }
                gone++;
            } else {
                keep.add(e);
            }
        }
        writeIndex(act, keep);
        return gone;
    }

    /** 通用二次确认卡：盖在日志面板上面 */
    private void askConfirm(String msg, String okText, final Runnable ok) {
        if (overlay == null) return;
        final FrameLayout layer = new FrameLayout(act);
        if (Build.VERSION.SDK_INT >= 21) layer.setElevation(dp(30));
        View scrim = new View(act);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlay.removeView(layer);
            }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(act, p.card, 20, p.line));
        card.setPadding(dp(16), dp(16), dp(16), dp(12));
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(dp(14));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        clp.leftMargin = dp(18);
        clp.rightMargin = dp(18);
        layer.addView(card, clp);

        TextView t = label(msg, 12.5f, p.text, false);
        t.setLineSpacing(dp(3), 1f);
        card.addView(t);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(14);
        card.addView(btns, blp);
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlay.removeView(layer);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        okp.leftMargin = dp(10);
        btns.addView(flatBtn(okText, 0xFFFFFFFF, p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                overlay.removeView(layer);
                ok.run();
            }
        }), okp);

        overlay.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ───────────────────────── 小工具 ─────────────────────────

    /** 双指缩放日志列表：松手后按新倍数重排，记进偏好 */
    private void attachPinch(View target) {
        final android.view.ScaleGestureDetector det =
                new android.view.ScaleGestureDetector(act,
                        new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            @Override
                            public boolean onScale(android.view.ScaleGestureDetector d) {
                                float next = scale * d.getScaleFactor();
                                if (next < 0.85f) next = 0.85f;
                                if (next > 1.6f) next = 1.6f;
                                scale = next;
                                return true;
                            }

                            @Override
                            public void onScaleEnd(android.view.ScaleGestureDetector d) {
                                act.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                                        .putFloat(SCALE_KEY, scale).apply();
                                render();
                            }
                        });
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                det.onTouchEvent(e);
                return false;
            }
        });
    }

    private TextView label(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(act);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView flatBtn(String text, int color, int bg, View.OnClickListener l) {
        TextView b = label(text, 13f, color, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setBackground(Ui.tap(act, p, bg, 12));
        b.setOnClickListener(l);
        return b;
    }

    private FrameLayout miniIcon(String key, int color) {
        FrameLayout f = new FrameLayout(act);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(16), dp(16));
        ip.gravity = Gravity.CENTER;
        f.addView(new IconView(act, key, color), ip);
        return f;
    }

    private String sizeText(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", n / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", n / 1048576f);
    }

    private int dp(int v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }

    private int ldp(int v) {
        return Math.round(dp(v) * scale);
    }

    private float lsp(float sp) {
        return sp * scale;
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }
}
