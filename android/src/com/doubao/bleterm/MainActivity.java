package com.doubao.bleterm;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.doubao.bleterm.core.IconView;
import com.doubao.bleterm.core.LogSheet;
import com.doubao.bleterm.core.LogView;
import com.doubao.bleterm.core.Palette;
import com.doubao.bleterm.core.SwitchView;
import com.doubao.bleterm.core.Ui;
import com.doubao.bleterm.ota.OtaManager;
import com.doubao.bleterm.usb.UsbSerialLink;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int REQ_PERM = 1001;
    private static final int REQ_ENABLE = 1002;

    private Palette p;
    private final Map<String, ScanResult> found = new LinkedHashMap<String, ScanResult>();
    private DeviceAdapter adapter;
    private TextView status;
    private View statusDot;
    private TextView filterLabel;
    private IconView filterIcon;
    private LinearLayout filterChip;
    private ListView listView;
    private TextView scanBtn;
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private boolean onlySerial = true;      // 默认只看疑似串口模块
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ValueAnimator pulse;
    private UsbManager usbMgr;
    private String pendingUsbKey;
    private boolean usbDirty;
    private static final String ACTION_USB_PERM = "com.doubao.bleterm.USB_PERM";
    private final BroadcastReceiver usbRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (ACTION_USB_PERM.equals(a)) {
                UsbDevice d = (UsbDevice) i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                boolean ok = i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                String key = pendingUsbKey;
                pendingUsbKey = null;
                if (d == null && key != null) d = UsbSerialLink.find(usbMgr, key);
                if (d == null) return;
                if (!ok) {
                    toastThis("没有拿到 USB 权限，插拔一次再试");
                    return;
                }
                launchUsb(d, UsbSerialLink.chipName(d));
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(a)
                    || UsbManager.ACTION_USB_DEVICE_DETACHED.equals(a)) {
                usbDirty = true;            // 插拔后回首页时刷新 USB 区块
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Palette.of(this);
        paintSystemBars();
        usbMgr = (UsbManager) getSystemService(Context.USB_SERVICE);
        setContentView(build());
        registerUsb();
        askPermissions();
        handleAttach(getIntent());
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoCheckUpdate();
            }
        }, 2600);
    }

    @Override
    protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleAttach(i);
    }

    /**
     * 系统因为我们声明了 USB 串口接管（device_filter）而把设备交过来：
     * 这种情况权限已经自动授予，不用再弹「允许访问 USB 设备」，直接进终端。
     */
    private void handleAttach(android.content.Intent it) {
        if (it == null || !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(it.getAction())) return;
        it.setAction("com.doubao.bleterm.ATTACH_HANDLED");   // 免得界面重建时又跳一次
        if (usbMgr == null) usbMgr = (UsbManager) getSystemService(Context.USB_SERVICE);
        UsbDevice d = null;
        try {
            d = (UsbDevice) it.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        } catch (Throwable ignore) {
        }
        if (d == null || UsbSerialLink.kindOf(d) == UsbSerialLink.KIND_NONE) {
            d = null;
            for (UsbDevice x : UsbSerialLink.devices(this)) {
                d = x;
                break;
            }
        }
        if (d == null) return;
        if (!usbMgr.hasPermission(d)) {
            openUsb(UsbSerialLink.keyOf(d), UsbSerialLink.chipName(d));
            return;
        }
        launchUsb(d, UsbSerialLink.chipName(d));
    }

    private void paintSystemBars() {
        getWindow().setStatusBarColor(p.bg);
        getWindow().setNavigationBarColor(p.bg);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (Palette.isLight(this)) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private TextView label(String s, float size, int color, boolean bold) {
        return Ui.text(this, s, size, color, bold);
    }

    private FrameLayout roundBtn(String icon, int tint) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.tap(this, p, p.card, 20, p.line));
        IconView iv = new IconView(this, icon, tint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(19), dp(19));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setClickable(true);
        return f;
    }

    private void stat(String s, int color) {
        if (status == null) return;
        status.setText(s);
        status.setTextColor(color);
        if (statusDot != null) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color);
            statusDot.setBackground(d);
        }
    }

    private FrameLayout host;
    private View settingsView;

    private View build() {
        host = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));

        // ---- 标题 ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = label("USBT Console", 24, p.text, true);
        t1.setLetterSpacing(0.01f);
        titles.addView(t1);
        TextView sub = label("手机直连串口 · 不插线也能敲命令", 11.5f, p.sub, false);
        sub.setPadding(0, dp(5), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout theme = roundBtn(Palette.isLight(this) ? "moon" : "sun", p.sub);
        theme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Palette.setLight(MainActivity.this, !Palette.isLight(MainActivity.this));
                recreate();
            }
        });
        head.addView(theme, new LinearLayout.LayoutParams(dp(40), dp(40)));

        FrameLayout logBtn = roundBtn("doc", p.sub);
        logBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLogs();
            }
        });
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lbp.leftMargin = dp(8);
        head.addView(logBtn, lbp);

        FrameLayout gear = roundBtn("gear", p.sub);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(40), dp(40));
        glp.leftMargin = dp(8);
        head.addView(gear, glp);

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(14);
        root.addView(head, hlp);

        // ---- 扫描卡 ----
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, p.card, 20, p.line));
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(dp(2));
        card.setPadding(dp(16), dp(15), dp(16), dp(14));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        statusDot = Ui.dot(this, p.sub, 7);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.rightMargin = dp(8);
        row.addView(statusDot, dlp);

        status = label("准备就绪", 12, p.sub, false);
        status.setSingleLine(false);
        row.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        scanBtn = new TextView(this);
        scanBtn.setText("开始扫描");
        scanBtn.setTextSize(13);
        scanBtn.setTextColor(p.onAccent);
        scanBtn.setTypeface(Typeface.DEFAULT_BOLD);
        scanBtn.setGravity(Gravity.CENTER);
        scanBtn.setBackground(Ui.tap(this, p, p.accent, 13));
        scanBtn.setPadding(dp(18), 0, dp(18), 0);
        scanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (scanning) stopScan();
                else startScan();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        slp.leftMargin = dp(10);
        row.addView(scanBtn, slp);
        card.addView(row);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(0, dp(14), 0, 0);

        filterChip = new LinearLayout(this);
        filterChip.setOrientation(LinearLayout.HORIZONTAL);
        filterChip.setGravity(Gravity.CENTER);
        filterChip.setPadding(dp(10), 0, dp(12), 0);
        filterChip.setClickable(true);
        filterIcon = new IconView(this, "check", p.accent);
        LinearLayout.LayoutParams filp = new LinearLayout.LayoutParams(dp(12), dp(12));
        filp.rightMargin = dp(5);
        filterChip.addView(filterIcon, filp);
        filterLabel = label("只看疑似串口", 11, p.accent, true);
        filterChip.addView(filterLabel);
        filterChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onlySerial = !onlySerial;
                refreshFilterChip();
                adapter.notifyDataSetChanged();
            }
        });
        tools.addView(filterChip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        LinearLayout help = new LinearLayout(this);
        help.setOrientation(LinearLayout.HORIZONTAL);
        help.setGravity(Gravity.CENTER);
        help.setPadding(dp(10), 0, dp(8), 0);
        help.setBackground(Ui.tap(this, p, p.field, 15));
        help.setClickable(true);
        IconView hi = new IconView(this, "info", p.sub);
        LinearLayout.LayoutParams hilp = new LinearLayout.LayoutParams(dp(12), dp(12));
        hilp.rightMargin = dp(5);
        help.addView(hi, hilp);
        help.addView(label("扫不到？", 11, p.sub, false));
        IconView hc = new IconView(this, "chev", p.hint);
        LinearLayout.LayoutParams hclp = new LinearLayout.LayoutParams(dp(11), dp(11));
        hclp.leftMargin = dp(4);
        help.addView(hc, hclp);
        help.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHelp();
            }
        });
        LinearLayout.LayoutParams hlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        hlp2.leftMargin = dp(8);
        tools.addView(help, hlp2);
        card.addView(tools);

        buildUsb(card);
        buildHistory(card);


        root.addView(card);

        LinearLayout.LayoutParams dbgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dbgLp.topMargin = dp(12);
        root.addView(buildDebugCard(), dbgLp);

        // ---- 设备列表 ----
        adapter = new DeviceAdapter();
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(8));
        listView.setPadding(0, dp(12), 0, 0);
        listView.setClipToPadding(false);
        listView.setSelector(new android.graphics.drawable.ColorDrawable(0));
        listView.setVerticalScrollBarEnabled(false);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                ScanResult r = adapter.item(pos);
                if (r == null) return;
                String n = nameOf(r);
                if (n.isEmpty()) n = r.getDevice().getAddress();
                open(r.getDevice().getAddress(), n);
            }
        });

        // 扫到的设备一律进弹窗看，首页不再铺列表、也不再挂空态提示和底部说明
        FrameLayout listHost = new FrameLayout(this);
        listHost.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(listHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        refreshFilterChip();
        host.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return host;
    }

    private static final int HIST_MAX = 8;
    /** 最近连接一屏最多露几条，多的在区块内滑动 */
    private static final int HIST_VISIBLE = 4;
    /** 有线那段一屏最多露几条 */
    private static final int HIST_VISIBLE_USB = 3;
    private String histShown = "";

    /** 最近连接：addr\u0001name\u0001ts，一行一台，最新的在前 */
    private java.util.List<String[]> histList() {
        java.util.List<String[]> out = new ArrayList<String[]>();
        String all = getSharedPreferences("bleterm", MODE_PRIVATE).getString("hist", "");
        if (all == null || all.length() == 0) return out;
        for (String line : all.split("\n")) {
            if (line.length() == 0) continue;
            String[] f = line.split("\u0001");
            if (f.length < 2 || f[0].length() == 0) continue;
            out.add(f);
        }
        return out;
    }

    private void rememberDevice(String addr, String name) {
        if (addr == null || addr.length() == 0) return;
        String nm = (name == null || name.length() == 0) ? addr : name;
        StringBuilder sb = new StringBuilder();
        sb.append(addr).append('\u0001').append(nm).append('\u0001')
                .append(System.currentTimeMillis());
        int n = 1;
        for (String[] e : histList()) {
            if (n >= HIST_MAX) break;
            if (e[0].equals(addr)) continue;
            sb.append('\n').append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : "0");
            n++;
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putString("hist", sb.toString()).apply();
    }

    private void forgetDevice(String addr) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : histList()) {
            if (e[0].equals(addr)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : "0");
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putString("hist", sb.toString()).apply();
        recreate();
    }

    /** 长按「最近连接」：先问一句再删，免得手滑把常连的设备删掉 */
    private void confirmForget(final String addr, final String nm) {
        final boolean wired = addr != null && addr.startsWith("usb:");
        LinearLayout list = sheet("移除最近连接", false, null);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(Ui.box(this, p.field, 14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        clp.rightMargin = dp(8);
        clp.topMargin = dp(4);
        list.addView(card, clp);

        TextView t = label("「" + nm + "」", 13.5f, p.text, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(t);
        TextView m = label((wired ? "这是一条有线的 USB 串口记录。" : "这是一台蓝牙设备。")
                + "移除后它不会从系统配对里消失，只是不再出现在这里的快捷入口，"
                + "下次要连得重新" + (wired ? "插上适配器再连" : "扫描"), 11.5f, p.sub, false);
        m.setLineSpacing(dp(3), 1f);
        m.setPadding(0, dp(5), 0, 0);
        card.addView(m);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        blp.leftMargin = dp(8);
        blp.rightMargin = dp(8);
        blp.topMargin = dp(12);
        list.addView(btns, blp);

        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextSize(13.5f);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setTextColor(p.text);
        cancel.setBackground(Ui.tap(this, p, p.field, 13));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSettings();
            }
        });
        btns.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView ok = new TextView(this);
        ok.setText("移除");
        ok.setTextSize(13.5f);
        ok.setTypeface(Typeface.DEFAULT_BOLD);
        ok.setGravity(Gravity.CENTER);
        ok.setTextColor(0xFFFFFFFF);
        ok.setBackground(Ui.tap(this, p, p.danger, 13));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSettings();
                forgetDevice(addr);
                toastThis("已从最近连接里移除 " + nm);
            }
        });
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        okp.leftMargin = dp(10);
        btns.addView(ok, okp);
    }

    /** 扫描卡里的「最近连接」：无线（蓝牙）和有线（USB 串口）分成两段，点一下直接连 */
    private void buildHistory(LinearLayout card) {
        final java.util.List<String[]> hist = histList();
        histShown = getSharedPreferences("bleterm", MODE_PRIVATE).getString("hist", "");
        if (hist.isEmpty()) return;

        ArrayList<String[]> ble = new ArrayList<String[]>();
        ArrayList<String[]> usb = new ArrayList<String[]>();
        for (String[] e : hist) {
            // 有线的是 usb:VID:PID 这种内部键，蓝牙的是 MAC 地址
            if (e[0] != null && e[0].startsWith("usb:")) usb.add(e);
            else ble.add(e);
        }

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(2), dp(14), dp(2), dp(2));
        TextView sec = label("最近连接", 10, p.hint, true);
        sec.setLetterSpacing(0.06f);
        head.addView(sec, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(label("点一下直接连 · 共 " + hist.size() + " 台", 10, p.hint, false));
        card.addView(head);

        if (!ble.isEmpty()) {
            histSection(card, "无线 · 蓝牙", p.accent, "bluetooth", ble, HIST_VISIBLE);
        }
        if (!usb.isEmpty()) {
            histSection(card, "有线 · USB", p.ok, "usb", usb, HIST_VISIBLE_USB);
        }
    }

    /** 一小段历史：标题 + 行；超过可见条数就在这一段里自己滑 */
    private void histSection(LinearLayout card, String title, int color, String icon,
                            ArrayList<String[]> items, int visible) {
        LinearLayout sh = new LinearLayout(this);
        sh.setOrientation(LinearLayout.HORIZONTAL);
        sh.setGravity(Gravity.CENTER_VERTICAL);
        sh.setPadding(dp(4), dp(12), dp(4), dp(2));
        TextView t = label(title, 9.5f, color, true);
        t.setLetterSpacing(0.05f);
        sh.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sh.addView(label(items.size() + " 台", 9.5f, p.hint, false));
        card.addView(sh);

        LinearLayout rowsBox = new LinearLayout(this);
        rowsBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.size(); i++) {
            final String addr = items.get(i)[0];
            final String nm = items.get(i)[1];
            final long ts = items.get(i).length > 2 ? parseLong(items.get(i)[2]) : 0;
            rowsBox.addView(histRow(addr, nm, ts, icon, color), histRowLp(i == 0));
        }

        int rowH = dp(46);
        int gap = dp(6);
        int total = items.size() * rowH + (items.size() - 1) * gap;
        int maxH = visible * rowH + (visible - 1) * gap;
        if (total > maxH) {
            ScrollView hs = new ScrollView(this);
            hs.setVerticalScrollBarEnabled(false);
            hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hs.addView(rowsBox);
            card.addView(hs, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        } else {
            card.addView(rowsBox);
        }
    }

    private LinearLayout.LayoutParams histRowLp(boolean first) {
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        rlp.topMargin = first ? 0 : dp(6);
        return rlp;
    }

    private LinearLayout histRow(final String addr, final String nm, final long ts,
                                 String icon, int kindColor) {
        boolean wired = addr != null && addr.startsWith("usb:");

        LinearLayout rowv = new LinearLayout(this);
        rowv.setOrientation(LinearLayout.HORIZONTAL);
        rowv.setGravity(Gravity.CENTER_VERTICAL);
        rowv.setPadding(dp(10), 0, dp(10), 0);
        rowv.setBackground(Ui.tap(this, p, p.field, 13));
        rowv.setClickable(true);

        LinearLayout icWrap = new LinearLayout(this);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(this, softColor(kindColor), 9));
        icWrap.addView(new IconView(this, icon, kindColor),
                new LinearLayout.LayoutParams(dp(14), dp(14)));
        rowv.addView(icWrap, new LinearLayout.LayoutParams(dp(28), dp(28)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(10);
        TextView nmv = label(nm, 12.5f, p.text, true);
        nmv.setSingleLine(true);
        nmv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nmv);
        // 有线只显示是哪种串口 + 时间，VID:PID 这种内部键对人没意义
        String meta = wired ? ("USB 串口" + (ts > 0 ? " · " + agoText(ts) : ""))
                : (addr + (ts > 0 ? " · " + agoText(ts) : ""));
        TextView av = label(meta, 9.5f, p.hint, false);
        av.setSingleLine(true);
        av.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(av);
        rowv.addView(col, clp);

        rowv.addView(new IconView(this, "chev", p.hint),
                new LinearLayout.LayoutParams(dp(12), dp(12)));
        rowv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(addr, nm);
            }
        });
        rowv.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                confirmForget(addr, nm);
                return true;
            }
        });
        return rowv;
    }

    private void registerUsb() {
        IntentFilter f = new IntentFilter(ACTION_USB_PERM);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbRx, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(usbRx, f);
        }
    }

    private int usbBaud() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getInt("usbBaud", 115200);
    }

    private void setUsbBaud(int b) {
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putInt("usbBaud", b).apply();
        recreate();
    }

    /** 首页扫描卡里的「USB 串口」区块：插着的适配器直接列出来 */
    private void buildUsb(LinearLayout card) {
        List<UsbDevice> devs = UsbSerialLink.devices(this);
        if (devs.isEmpty()) return;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(2), dp(14), dp(2), dp(6));
        TextView sec = label("USB 串口", 10, p.hint, true);
        sec.setLetterSpacing(0.06f);
        head.addView(sec, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(label(usbBaud() + " 波特率", 10, p.hint, false));
        card.addView(head);

        for (int i = 0; i < devs.size(); i++) {
            final UsbDevice d = devs.get(i);
            final String key = UsbSerialLink.keyOf(d);
            final String nm = UsbSerialLink.chipName(d);

            LinearLayout rowv = new LinearLayout(this);
            rowv.setOrientation(LinearLayout.HORIZONTAL);
            rowv.setGravity(Gravity.CENTER_VERTICAL);
            rowv.setPadding(dp(10), 0, dp(10), 0);
            rowv.setBackground(Ui.tap(this, p, p.accentSoft, 13));
            rowv.setClickable(true);

            LinearLayout icWrap = new LinearLayout(this);
            icWrap.setGravity(Gravity.CENTER);
            icWrap.setBackground(Ui.box(this, p.accentSoft, 9));
            icWrap.addView(new IconView(this, "usb", p.accent),
                    new LinearLayout.LayoutParams(dp(14), dp(14)));
            rowv.addView(icWrap, new LinearLayout.LayoutParams(dp(28), dp(28)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(10);
            TextView nmv = label(nm + " · " + baudText(usbBaud()), 12.5f, p.text, true);
            nmv.setSingleLine(true);
            col.addView(nmv);
            String id = String.format(Locale.US, "USB %04X:%04X", d.getVendorId(), d.getProductId());
            TextView av = label(id + (usbMgr != null && usbMgr.hasPermission(d) ? "" : " · 点一下授权"),
                    9.5f, p.hint, false);
            av.setSingleLine(true);
            av.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(av);
            rowv.addView(col, clp);

            rowv.addView(new IconView(this, "chev", p.accent),
                    new LinearLayout.LayoutParams(dp(12), dp(12)));
            rowv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openUsb(key, nm);
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            rlp.topMargin = i == 0 ? 0 : dp(6);
            card.addView(rowv, rlp);
        }
    }

    /** 波特率就照实写 9600 / 115200，不压成 9k 这种猜不准的写法 */
    private String baudText(int b) {
        return String.valueOf(b);
    }

    /** 调试模式卡：不接硬件，直接进内置的华为 / 华三虚拟设备 */
    private LinearLayout buildDebugCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.box(this, p.card, 20, p.line));
        if (Build.VERSION.SDK_INT >= 21) box.setElevation(dp(2));
        box.setPadding(dp(16), dp(13), dp(16), dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        IconView ic = new IconView(this, "terminal", p.accent);
        LinearLayout.LayoutParams iclp = new LinearLayout.LayoutParams(dp(15), dp(15));
        iclp.rightMargin = dp(8);
        head.addView(ic, iclp);
        head.addView(label("调试模式", 13, p.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tag = label("无需硬件", 10, p.accent, true);
        tag.setBackground(Ui.box(this, softColor(p.accent), 9));
        tag.setPadding(dp(8), dp(3), dp(8), dp(3));
        head.addView(tag);
        box.addView(head);

        TextView sub = label("内置华为 VRP 和华三 Comware 的 Console 输出，"
                + "用来验回显、退格、翻页和编码。", 11, p.hint, false);
        sub.setLineSpacing(dp(2), 1f);
        sub.setPadding(0, dp(5), 0, 0);
        box.addView(sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(11), 0, 0);
        row.addView(simBtn("华为", "huawei", "S5720-28X-SI",
                new LinearLayout.LayoutParams(0, dp(38), 1f), 0));
        row.addView(simBtn("华三", "h3c", "S5130S-28P-EI",
                new LinearLayout.LayoutParams(0, dp(38), 1f), dp(8)));
        box.addView(row);

        TextView keys = label("display version · display interface brief · system-view · save", 10, p.hint, false);
        keys.setPadding(0, dp(9), 0, 0);
        keys.setSingleLine(true);
        keys.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(keys);
        return box;
    }

    private TextView simBtn(String text, final String vendor, final String model,
                            LinearLayout.LayoutParams lp, int leftMargin) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(p.accent);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.tap(this, p, p.field, 12, p.line));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSim(vendor, model);
            }
        });
        lp.leftMargin = leftMargin;
        b.setLayoutParams(lp);
        return b;
    }

    /** 进终端，链路换成内置虚拟设备（extras 里的 sim=1 会被 TerminalActivity 认出来） */
    private void openSim(String vendor, String model) {
        Intent i = new Intent(this, TerminalActivity.class);
        i.putExtra("sim", 1);
        i.putExtra("simVendor", vendor);
        i.putExtra("simModel", model);
        i.putExtra("addr", "sim://" + vendor);
        i.putExtra("name", ("h3c".equalsIgnoreCase(vendor) ? "华三 " : "华为 ") + model);
        startActivity(i);
        overridePendingTransition(R.anim.push_in, R.anim.push_out);
    }

    private void openUsb(String key, String name) {
        if (usbMgr == null) usbMgr = (UsbManager) getSystemService(Context.USB_SERVICE);
        UsbDevice d = UsbSerialLink.find(usbMgr, key);
        if (d == null) {
            toastThis("这个 USB 串口没插着，先插上适配器");
            return;
        }
        if (usbMgr.hasPermission(d)) {
            launchUsb(d, name);
            return;
        }
        pendingUsbKey = key;
        Intent pi = new Intent(ACTION_USB_PERM).setPackage(getPackageName());
        int flags = Build.VERSION.SDK_INT >= 23
                ? android.app.PendingIntent.FLAG_IMMUTABLE : 0;
        android.app.PendingIntent pIntent = android.app.PendingIntent.getBroadcast(this, 0, pi, flags);
        usbMgr.requestPermission(d, pIntent);
        toastThis("请在弹窗里允许访问 USB 设备");
    }

    private void launchUsb(UsbDevice d, String name) {
        String key = UsbSerialLink.keyOf(d);
        rememberDevice(key, name);
        Intent i = new Intent(this, TerminalActivity.class);
        i.putExtra("addr", key);
        i.putExtra("name", name);
        i.putExtra("usb", 1);
        i.putExtra("vid", d.getVendorId());
        i.putExtra("pid", d.getProductId());
        i.putExtra("devId", d.getDeviceId());
        i.putExtra("baud", usbBaud());
        startActivity(i);
        overridePendingTransition(R.anim.push_in, R.anim.push_out);
    }

    private long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (Throwable e) {
            return 0;
        }
    }

    /** 把强调色兑成一层很淡的底色（12% 左右），给标签、图标底板用 */
    private static int softColor(int c) {
        return (c & 0x00FFFFFF) | 0x22000000;
    }

    private String agoText(long ts) {
        long d = System.currentTimeMillis() - ts;
        if (d < 60000) return "刚刚";
        if (d < 3600000) return (d / 60000) + " 分钟前";
        if (d < 86400000L) return (d / 3600000) + " 小时前";
        if (d < 86400000L * 30) return (d / 86400000L) + " 天前";
        return new java.text.SimpleDateFormat("M月d日", Locale.CHINA).format(new java.util.Date(ts));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从终端回来 / 插拔 USB 后刷新「最近连接」和 USB 区块
        String now = getSharedPreferences("bleterm", MODE_PRIVATE).getString("hist", "");
        if (host != null && (usbDirty || !now.equals(histShown))) {
            usbDirty = false;
            recreate();
        }
    }

    private void toastThis(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ---------- 首页设置面板 ----------
    private void showSettings() {
        LinearLayout panel = sheet("设置", false, null);
        final SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);

        LinearLayout g = group(panel, "显示");
        row(g, "moon", "外观", Palette.isLight(this) ? "浅色" : "深色", true, new Runnable() {
            @Override
            public void run() {
                Palette.setLight(MainActivity.this, !Palette.isLight(MainActivity.this));
                recreate();
            }
        });
        fontRow(g);
        divider(g);

        g = group(panel, "终端");
        row(g, "terminal", "编码", sp.getInt("enc", 0) == 1 ? "GBK" : "UTF-8", true,
                new Runnable() {
                    @Override
                    public void run() {
                        sp.edit().putInt("enc", sp.getInt("enc", 0) == 1 ? 0 : 1).apply();
                        reopenSettings();
                    }
                });
        row(g, "usb", "USB 串口波特率", baudText(usbBaud()), true, new Runnable() {
            @Override
            public void run() {
                showBaudSheet();
            }
        });
        switchRow(g, "enter", "打字立刻上屏",
                "本机先把字画在屏幕上，不等设备回显。打字要等一会儿才冒出来、或者字符老是漏一个的时候打开；开着要是提示符重复出现，就关掉。",
                sp.getBoolean("own", true), false, -1, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                sp.edit().putBoolean("own", on).apply();
            }
        });

        g = group(panel, "记录");
        row(g, "doc", "日志记录", logIndex().size() + " 条", true, new Runnable() {
            @Override
            public void run() {
                showLogs(true);
            }
        });

        g = group(panel, "关于");
        row(g, "info", "版本", appVersion(), true, null);
        row(g, "refresh", "检查更新", OtaManager.isDownloading()
                        ? ("下载中 " + OtaManager.progressPercent() + "%") : null, true,
                new Runnable() {
                    @Override
                    public void run() {
                        checkUpdate(true);
                    }
                });
        row(g, "copy", "更新记录", ota().readRecords().size() + " 条", false,
                new Runnable() {
                    @Override
                    public void run() {
                        showOtaRecords();
                    }
                });

        tail(panel);
    }

    private void showBaudSheet() {
        LinearLayout list = sheet("USB 串口波特率", true, new Runnable() {
            @Override
            public void run() {
                showSettings();
            }
        });
        final int cur = usbBaud();
        LinearLayout g = group(list, "选一个波特率");
        for (int i = 0; i < UsbSerialLink.BAUDS.length; i++) {
            final int b = UsbSerialLink.BAUDS[i];
            row(g, "hash", b + "", b == cur ? "使用中" : null, true, new Runnable() {
                @Override
                public void run() {
                    setUsbBaud(b);
                    toastThis("USB 波特率已设为 " + b);
                }
            });
        }
        tail(list);
    }

    private void reopenSettings() {
        dismissSettings();
        showSettings();
    }

    private View fontRow(LinearLayout card) {
        final SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(12), 0);

        IconView ic = new IconView(this, "terminal", p.accent);
        row.addView(ic, new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        row.addView(label("终端字号", 13, p.text, false), tlp);

        final TextView fv = label(String.valueOf(sp.getInt("font", 13)), 12, p.sub, true);
        fv.setGravity(Gravity.CENTER);

        final Runnable minusAct = new Runnable() {
            @Override
            public void run() {
                int v = Math.max(8, sp.getInt("font", 13) - 1);
                sp.edit().putInt("font", v).apply();
                fv.setText(String.valueOf(v));
            }
        };
        final Runnable plusAct = new Runnable() {
            @Override
            public void run() {
                int v = Math.min(40, sp.getInt("font", 13) + 1);
                sp.edit().putInt("font", v).apply();
                fv.setText(String.valueOf(v));
            }
        };

        FrameLayout minus = new FrameLayout(this);
        minus.setBackground(Ui.tap(this, p, p.field, 11));
        IconView mi = new IconView(this, "minus", p.text);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(12), dp(12));
        mlp.gravity = Gravity.CENTER;
        minus.addView(mi, mlp);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                minusAct.run();
            }
        });
        row.addView(minus, new LinearLayout.LayoutParams(dp(28), dp(28)));
        row.addView(fv, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout plus = new FrameLayout(this);
        plus.setBackground(Ui.tap(this, p, p.field, 11));
        IconView pi = new IconView(this, "plus", p.text);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(12), dp(12));
        plp.gravity = Gravity.CENTER;
        plus.addView(pi, plp);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                plusAct.run();
            }
        });
        row.addView(plus, new LinearLayout.LayoutParams(dp(28), dp(28)));

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        return row;
    }

    // ---------- 日志记录 ----------
    private File logsDir() {
        File d = new File(getFilesDir(), "logs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private List<String[]> logIndex() {
        List<String[]> out = new ArrayList<String[]>();
        String raw = getSharedPreferences("bleterm", MODE_PRIVATE).getString("logidx", "");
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

    private String readLog(String file) {
        try {
            File f = new File(logsDir(), file);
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
            return new String(buf, 0, off, "UTF-8");
        } catch (Throwable e) {
            return "";
        }
    }

    private String sizeText(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", n / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", n / 1048576f);
    }

    /** 日志页的滚动容器：删一条时原地重填，不再关掉整页重开（那样会闪一下） */
    /** 扫描结果弹窗：列表容器 + 顶部状态 + 底部按钮 */
    private LinearLayout scanRows;
    private TextView scanHead;
    private TextView scanFootBtn;
    private boolean scanSheetOpen;
    private LinearLayout logsList;
    /** 日志列表的字号倍数（双指缩放调，默认 1 倍） */
    private float logScale = 1f;

    /** 面板本身：加在它末尾的视图固定在底部，不跟内容一起滚 */
    private LinearLayout sheetPanel;
    /** 当前层级："" = 分组首页（自动 / 手动），"a" / "m" = 对应列表 */
    private String logScope = "";
    /** 今天之前的日志是否已经点开（终端里和首页两个入口共用同一套规则） */
    private boolean logOlderOpen;
    /** 日志面板的共用实现（与终端里的日志页是同一个类） */
    private LogSheet logSheet;
    /** 多选模式 + 已选条目（存时间戳） */
    private boolean logPickMode;
    private final java.util.LinkedHashSet<String> logPicked = new java.util.LinkedHashSet<String>();

    /** 日志页是从谁那儿进来的：首页顶栏那个图标 → 直接关；设置面板里的行 → 退回设置 */
    private boolean logsFromSettings;

    private void showLogs() {
        showLogs(false);
    }

    private void showLogs(final boolean fromSettings) {
        logsFromSettings = fromSettings;
        adoptOrphanAutoLogs();
        logScope = "";
        logOlderOpen = false;
        logPickMode = false;
        logPicked.clear();
        LinearLayout panel = sheet("日志记录", fromSettings, fromSettings ? new Runnable() {
            @Override
            public void run() {
                dismissSettings();
                showSettings();
            }
        } : null);
        logsList = panel;
        logScale = logListScale();
        View par = (View) panel.getParent();
        logSheet = new LogSheet(this, p, panel,
                settingsView instanceof FrameLayout ? (FrameLayout) settingsView : null,
                par instanceof ScrollView ? (ScrollView) par : null,
                new LogSheet.Host() {
            @Override
            public void preview(String ts, String fileName, String title) {
                showLogPreview(fileName, title);
            }

            @Override
            public void afterRender() {
                if (logsList == null) return;
                tail(logsList);
                clampLogs();
            }
        });
        logSheet.reset();
        logSheet.render();
    }

    private void fillLogs() {
        if (logSheet != null) logSheet.render();
    }

    private void fillLogsUnused() {
        if (logsList == null) return;
    }

    private float logListScale() {
        float v = getSharedPreferences("bleterm", MODE_PRIVATE).getFloat("logListScale", 1f);
        return (v < 0.85f || v > 1.6f) ? 1f : v;
    }

    /** 跟着日志列表字号一起缩放的 dp（行高、留白都按比例走） */
    private int ldp(int dp) {
        return dp((int) Math.round(dp * logScale));
    }

    private float lsp(float sp) {
        return sp * logScale;
    }

    /** 双指缩放日志列表：松手后按新倍数重排，记进偏好 */
    private void attachLogPinch(View target) {
        final android.view.ScaleGestureDetector det = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector d) {
                        float next = logScale * d.getScaleFactor();
                        if (next < 0.85f) next = 0.85f;
                        if (next > 1.6f) next = 1.6f;
                        logScale = next;
                        return true;
                    }

                    @Override
                    public void onScaleEnd(android.view.ScaleGestureDetector d) {
                        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                                .putFloat("logListScale", logScale).apply();
                        fillLogs();
                    }
                });
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                det.onTouchEvent(e);
                return false;   // 不吞事件，正常滚动照旧
            }
        });
    }

    /** 第一层：只摆两个分组入口，点进去才看具体日志 */
    private void buildLogGroups(ArrayList<String[]> autos, ArrayList<String[]> mans) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(2), dp(8), dp(8));
        TextView hint = label("先选一类，进去才能多选分享", 10.5f, p.hint, false);
        bar.addView(hint, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView purge = label("全部删除", 11f, p.danger, true);
        purge.setPadding(dp(10), dp(6), dp(10), dp(6));
        purge.setBackground(Ui.tap(this, p, p.field, 12));
        purge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPurge();
            }
        });
        bar.addView(purge);
        logsList.addView(bar);

        logsList.addView(logGroupRow("a", "自动记录", autos.size(),
                "每次连上设备自动存一份", "clock"), logGroupLp());
        logsList.addView(logGroupRow("m", "手动保存", mans.size(),
                "点「保存日志」才有", "doc"), logGroupLp());
    }

    private LinearLayout.LayoutParams logGroupLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ldp(62));
        rl.leftMargin = dp(10);
        rl.rightMargin = dp(10);
        rl.topMargin = dp(8);
        return rl;
    }

    private LinearLayout logGroupRow(final String scope, String name, final int count,
                                     String sub, String icon) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackground(Ui.tap(this, p, p.field, 15));

        LinearLayout icWrap = new LinearLayout(this);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(this, "a".equals(scope) ? p.press : p.accentSoft, 12));
        icWrap.addView(new IconView(this, icon, "a".equals(scope) ? p.sub : p.accent),
                new LinearLayout.LayoutParams(dp(17), dp(17)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout texts = new LinearLayout(this);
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
                logScope = scope;
                logOlderOpen = false;   // 每次进来只先看今天的
                logPickMode = false;
                logPicked.clear();
                fillLogs();
            }
        });
        return row;
    }

    /** 第二层：某一类的日志列表，可多选打包分享 */
    private void buildLogList(List<String[]> rows) {
        // 选过的条目如果已经被删掉，先从选中集合里摘出去
        for (java.util.Iterator<String> it = logPicked.iterator(); it.hasNext(); ) {
            String ts = it.next();
            boolean alive = false;
            for (String[] e : rows) {
                if (e[0].equals(ts)) { alive = true; break; }
            }
            if (!alive) it.remove();
        }

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(2), dp(8), dp(6));

        FrameLayout back = miniIcon("back", p.text);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logScope = "";
                logPickMode = false;
                logPicked.clear();
                fillLogs();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(dp(32), dp(32)));

        String title = logPickMode
                ? ("已选 " + logPicked.size() + " / " + rows.size() + " 条")
                : (("a".equals(logScope) ? "自动记录" : "手动保存") + " · " + rows.size() + " 条");
        TextView t = label(title, 12.5f, p.text, true);
        t.setPadding(dp(4), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pick = label(logPickMode ? "取消" : "多选", 11.5f, p.accent, true);
        pick.setPadding(dp(10), dp(6), dp(10), dp(6));
        pick.setBackground(Ui.tap(this, p, p.field, 12));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logPickMode = !logPickMode;
                logPicked.clear();
                fillLogs();
            }
        });
        head.addView(pick);
        logsList.addView(head);

        if (logPickMode) {
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setPadding(dp(10), 0, dp(10), dp(4));

            final List<String[]> all = rows;
            boolean allOn = logPicked.size() > 0 && logPicked.size() >= rows.size();
            TextView sel = new TextView(this);
            sel.setText(allOn ? "取消全选" : "全选");
            sel.setTextSize(12);
            sel.setTypeface(Typeface.DEFAULT_BOLD);
            sel.setGravity(Gravity.CENTER);
            sel.setTextColor(p.text);
            sel.setBackground(Ui.tap(this, p, p.field, 12));
            sel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean everything = logPicked.size() >= all.size();
                    logPicked.clear();
                    if (!everything) for (String[] e : all) logPicked.add(e[0]);
                    fillLogs();
                }
            });
            acts.addView(sel, new LinearLayout.LayoutParams(0, dp(40), 1f));

            TextView zip = new TextView(this);
            final int n = logPicked.size();
            zip.setText(n == 0 ? "分享所选" : (n == 1 ? "分享所选 1 条" : "分享所选 " + n + " 条（zip）"));
            zip.setTextSize(12.5f);
            zip.setTypeface(Typeface.DEFAULT_BOLD);
            zip.setGravity(Gravity.CENTER);
            zip.setTextColor(n == 0 ? p.hint : p.onAccent);
            zip.setBackground(Ui.tap(this, p, n == 0 ? p.field : p.accent, 12));
            zip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (logPicked.isEmpty()) {
                        Toast.makeText(MainActivity.this, "先选几条日志", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    sharePickedLogs(all);
                }
            });
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, dp(40), 1.6f);
            zlp.leftMargin = dp(8);
            acts.addView(zip, zlp);
            logsList.addView(acts);
        }

        if (rows.isEmpty()) {
            TextView none = label("这一类还没有日志", 11.5f, p.hint, false);
            none.setPadding(dp(16), dp(14), dp(16), dp(6));
            logsList.addView(none);
            return;
        }
        boolean auto = "a".equals(logScope);
        // 自动记录和手动保存都按天折叠：默认只铺今天的，今天之前的收在一颗胶囊下面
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
            logsList.addView(none);
        }
        for (String[] e : today) logsList.addView(logRow(e, auto), logRowLp());
        if (!older.isEmpty()) {
            final String openTxt = auto ? "收起更早的记录（" + older.size() + " 条）"
                    : "收起今天之前的（" + older.size() + " 条）";
            final String shutTxt = auto ? "更早的记录 · " + older.size() + " 条 · 点开看全部"
                    : "今天之前的 · " + older.size() + " 条 · 点开看全部";
            TextView fold = label(logOlderOpen ? openTxt : shutTxt, lsp(11.5f), p.accent, true);
            fold.setGravity(Gravity.CENTER);
            fold.setBackground(Ui.tap(this, p, p.accentSoft, 12));
            fold.setPadding(dp(10), ldp(9), dp(10), ldp(9));
            fold.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    logOlderOpen = !logOlderOpen;
                    fillLogs();
                }
            });
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.leftMargin = dp(8);
            flp.rightMargin = dp(8);
            flp.topMargin = dp(6);
            flp.bottomMargin = dp(2);
            logsList.addView(fold, flp);
            if (logOlderOpen) {
                for (String[] e : older) logsList.addView(logRow(e, auto), logRowLp());
            }
        }
    }

    /** 今天零点的时间戳，用来把日志分成「今天 / 今天之前」 */
    private long dayStartTs() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private long tsOf(String s) {
        try {
            return Long.parseLong(s);
        } catch (Throwable e) {
            return 0L;
        }
    }

    /** 通用二次确认卡：盖在日志面板上面 */
    private void askConfirm(String msg, String okText, final Runnable ok) {
        if (!(settingsView instanceof FrameLayout)) return;
        final FrameLayout wrap = (FrameLayout) settingsView;
        final FrameLayout layer = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 21) layer.setElevation(dp(30));
        View scrim = new View(this);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, p.card, 20, p.line));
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

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(14);
        card.addView(btns, blp);
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        okp.leftMargin = dp(10);
        btns.addView(flatBtn(okText, 0xFFFFFFFF, p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
                ok.run();
            }
        }), okp);

        confirmLayer = layer;
        wrap.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 系统返回键：先收确认卡 → 再退日志子页 → 再关面板，都没有才回桌面 */
    @Override
    public void onBackPressed() {
        if (settingsView != null) {
            if (confirmLayer != null && confirmLayer.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) confirmLayer.getParent()).removeView(confirmLayer);
                confirmLayer = null;
                return;
            }
            if (logSheet != null && !logSheet.atRoot()) {
                logSheet.back();
                return;
            }
            if (sheetBack != null) {
                sheetBack.run();
                return;
            }
            dismissSettings();
            return;
        }
        super.onBackPressed();
    }

    /** 选中的日志：一条直接分享 txt，多条打包成一个 zip 再分享 */
    private void sharePickedLogs(List<String[]> rows) {
        final ArrayList<String[]> picked = new ArrayList<String[]>();
        for (String[] e : rows) {
            if (logPicked.contains(e[0])) picked.add(e);
        }
        if (picked.isEmpty()) return;
        if (picked.size() == 1) {
            shareLog(picked.get(0)[2], picked.get(0)[1]);
            return;
        }
        ArrayList<String> names = new ArrayList<String>();
        ArrayList<String> texts = new ArrayList<String>();
        java.util.HashSet<String> used = new java.util.HashSet<String>();
        for (String[] e : picked) {
            String body = readLog(e[2]);
            if (body.length() == 0) continue;
            String base = com.doubao.bleterm.core.Exports.safeName(e[1]);
            String fn = base;
            int dup = 2;
            // 同名才补 (2)(3)，正常情况就是「标题.txt」，不带序号
            while (!used.add(fn.toLowerCase(Locale.CHINA))) {
                fn = base.substring(0, base.length() - 4) + "(" + (dup++) + ").txt";
            }
            names.add(fn);
            texts.add(body);
        }
        if (texts.isEmpty()) {
            Toast.makeText(this, "日志内容为空", Toast.LENGTH_SHORT).show();
            return;
        }
        String zipName = "USBT日志_"
                + new java.text.SimpleDateFormat("yyMMdd_HHmm", Locale.CHINA)
                .format(new java.util.Date()) + "_" + texts.size() + "条.zip";
        android.net.Uri uri = com.doubao.bleterm.core.Exports.saveZip(this, zipName, names, texts);
        if (uri == null) {
            Toast.makeText(this, "打包失败：系统版本过低或写入被拒", Toast.LENGTH_LONG).show();
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/zip");
        send.putExtra(Intent.EXTRA_SUBJECT, zipName);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(send, "分享 " + texts.size() + " 条日志（zip）"));
            Toast.makeText(this, "已打包：" + com.doubao.bleterm.core.Exports.where(zipName),
                    Toast.LENGTH_LONG).show();
        } catch (Throwable ex) {
            Toast.makeText(this, "没有可分享的应用", Toast.LENGTH_SHORT).show();
        }
    }

    /** 行数变了，弹层高度跟着收放；在绘制前改好，别让用户看到一次跳动 */
    private void clampLogs() {
        if (logsList == null) return;
        final View parent = (View) logsList.getParent();
        if (!(parent instanceof ScrollView)) return;
        final ScrollView sv = (ScrollView) parent;
        ViewGroup.LayoutParams lp = sv.getLayoutParams();
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        sv.setLayoutParams(lp);
        final int maxH = logsMaxH();
        logsList.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        android.view.ViewTreeObserver vto = logsList.getViewTreeObserver();
                        if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                        int h = logsList.getHeight();
                        if (h > 0) {
                            ViewGroup.LayoutParams l = sv.getLayoutParams();
                            l.height = Math.min(h, maxH);
                            sv.setLayoutParams(l);
                        }
                        return true;
                    }
                });
    }

    private int logsMaxH() {
        int avail = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
        return Math.max(dp(140), (int) ((avail - dp(96)) * 0.78f));
    }

    private void refreshLogs() {
        if (logsList == null || logsList.getParent() == null) {
            showLogs(logsFromSettings);
            return;
        }
        adoptOrphanAutoLogs();
        fillLogs();
    }

    private TextView logSectionLabel(String t) {
        TextView v = label(t, 10, p.hint, true);
        v.setLetterSpacing(0.05f);
        v.setPadding(dp(16), dp(12), dp(16), dp(2));
        return v;
    }

    private LinearLayout.LayoutParams logRowLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ldp(56));
        rl.leftMargin = dp(8);
        rl.rightMargin = dp(8);
        rl.topMargin = dp(6);
        return rl;
    }

    private LinearLayout logRow(final String[] e, boolean auto) {
        if (logPickMode) return logPickRow(e, auto);
        final String ts = e[0];
        final String title = e[1];
        final String fn = e[2];
        File f = new File(logsDir(), fn);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(4), 0);
        row.setBackground(Ui.tap(this, p, p.field, 15));

        LinearLayout icWrap = new LinearLayout(this);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(this, auto ? p.press : p.accentSoft, 11));
        icWrap.addView(new IconView(this, auto ? "clock" : "doc", auto ? p.sub : p.accent),
                new LinearLayout.LayoutParams(dp(15), dp(15)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(32), dp(32)));

        LinearLayout texts = new LinearLayout(this);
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
                shareLog(fn, title);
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
                                File df = new File(logsDir(), fn);
                                if (df.exists()) df.delete();
                                List<String[]> cur = logIndex();
                                for (int k = 0; k < cur.size(); k++) {
                                    if (cur.get(k)[0].equals(ts)) {
                                        cur.remove(k);
                                        break;
                                    }
                                }
                                writeLogIndex(cur);
                                Toast.makeText(MainActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                                refreshLogs();
                            }
                        });
            }
        });
        row.addView(del, new LinearLayout.LayoutParams(dp(32), dp(32)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLogPreview(fn, title);
            }
        });
        return row;
    }

    /** 多选模式下的一行：点一下勾选/取消，不再摆分享和垃圾桶 */
    private LinearLayout logPickRow(final String[] e, boolean auto) {
        final boolean on = logPicked.contains(e[0]);
        File f = new File(logsDir(), e[2]);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(Ui.tap(this, p, on ? p.accentSoft : p.field, 15, on ? p.accent : p.stroke));

        LinearLayout icWrap = new LinearLayout(this);
        icWrap.setGravity(Gravity.CENTER);
        icWrap.setBackground(Ui.box(this, on ? p.accent : (auto ? p.press : p.accentSoft), 11));
        icWrap.addView(new IconView(this, on ? "check" : (auto ? "clock" : "doc"),
                on ? p.onAccent : (auto ? p.sub : p.accent)),
                new LinearLayout.LayoutParams(dp(15), dp(15)));
        row.addView(icWrap, new LinearLayout.LayoutParams(dp(32), dp(32)));

        LinearLayout texts = new LinearLayout(this);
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

        TextView mark = label(on ? "已选" : "", 10.5f, p.accent, true);
        row.addView(mark);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!logPicked.remove(e[0])) logPicked.add(e[0]);
                fillLogs();
            }
        });
        return row;
    }

    // ---------- 全部删除 ----------

    /** 各组的条数：0 = 自动记录，1 = 手动保存 */
    private int[] logCounts() {
        int a = 0, m = 0;
        for (String[] e : logIndex()) {
            if (e.length > 3 && "a".equals(e[3])) a++;
            else m++;
        }
        return new int[]{a, m};
    }

    private void showPurge() {
        if (!(settingsView instanceof FrameLayout)) return;
        final FrameLayout wrap = (FrameLayout) settingsView;
        final FrameLayout layer = new FrameLayout(this);
        // 日志面板本身带 elevation，光靠后加进来压不住它，得把这一层的 elevation 提上去
        if (Build.VERSION.SDK_INT >= 21) layer.setElevation(dp(30));
        View scrim = new View(this);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, p.card, 22, p.line));
        card.setPadding(dp(16), dp(16), dp(16), dp(12));
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(dp(14));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        clp.leftMargin = dp(18);
        clp.rightMargin = dp(18);
        layer.addView(card, clp);
        wrap.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        purgeChoose(card, wrap, layer);
    }

    /** 第一步：选范围 */
    private void purgeChoose(final LinearLayout card, final FrameLayout wrap, final FrameLayout layer) {
        card.removeAllViews();
        int[] n = logCounts();

        TextView t = label("删除日志", 15f, p.text, true);
        card.addView(t);
        TextView sub = label("先选一类。删掉就找不回来了。", 11.5f, p.sub, false);
        sub.setPadding(0, dp(5), 0, dp(10));
        card.addView(sub);

        card.addView(purgeRow("自动记录的日志", n[0] + " 条", p.text, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, wrap, layer, "a");
            }
        }));
        card.addView(purgeRow("手动保存的日志", n[1] + " 条", p.text, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, wrap, layer, "m");
            }
        }));
        card.addView(purgeRow("全部日志", (n[0] + n[1]) + " 条", p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeConfirm(card, wrap, layer, "all");
            }
        }));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        blp.topMargin = dp(12);
        card.addView(btns, blp);
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 第二步：确认 */
    private void purgeConfirm(final LinearLayout card, final FrameLayout wrap, final FrameLayout layer,
                              final String scope) {
        card.removeAllViews();
        int[] n = logCounts();
        final int count = "a".equals(scope) ? n[0] : ("m".equals(scope) ? n[1] : n[0] + n[1]);
        String what = "a".equals(scope) ? "自动记录的日志"
                : ("m".equals(scope) ? "手动保存的日志" : "全部日志");

        TextView t = label("确定删除？", 15f, p.text, true);
        card.addView(t);
        TextView sub = label("将删除 " + count + " 条" + what + "，删掉后无法恢复。", 11.5f, p.sub, false);
        sub.setLineSpacing(dp(3), 1f);
        sub.setPadding(0, dp(6), 0, dp(12));
        card.addView(sub);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        card.addView(btns, blp);
        btns.addView(flatBtn("取消", p.text, p.field, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                purgeChoose(card, wrap, layer);
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        okp.leftMargin = dp(10);
        btns.addView(flatBtn("删除", 0xFFFFFFFF, p.danger, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int gone = purgeByScope(scope);
                wrap.removeView(layer);
                refreshLogs();
                Toast.makeText(MainActivity.this, "已删除 " + gone + " 条日志",
                        Toast.LENGTH_SHORT).show();
            }
        }), okp);
    }

    private LinearLayout purgeRow(String name, String count, int color, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setBackground(Ui.tap(this, p, p.field, 14));
        row.setOnClickListener(l);
        TextView nm = label(name, 13f, color, true);
        row.addView(nm, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView c = label(count, 11.5f, p.hint, false);
        row.addView(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView flatBtn(String text, int color, int bg, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(13.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(color);
        b.setBackground(Ui.tap(this, p, bg, 13));
        b.setOnClickListener(l);
        return b;
    }

    /** 按范围删文件 + 收拾索引，返回删掉的条数 */
    private int purgeByScope(String scope) {
        List<String[]> idx = logIndex();
        List<String[]> keep = new ArrayList<String[]>();
        int gone = 0;
        for (String[] e : idx) {
            boolean auto = e.length > 3 && "a".equals(e[3]);
            boolean hit = "all".equals(scope) || (auto ? "a".equals(scope) : "m".equals(scope));
            if (hit) {
                try {
                    File f = new File(logsDir(), e[2]);
                    if (f.exists()) f.delete();
                } catch (Throwable ignore) {
                }
                gone++;
            } else {
                keep.add(e);
            }
        }
        writeLogIndex(keep);
        return gone;
    }

    private void writeLogIndex(List<String[]> idx) {
        StringBuilder b = new StringBuilder();
        for (String[] c : idx) {
            if (b.length() > 0) b.append('\n');
            b.append(c[0]).append('\u0001').append(c[1]).append('\u0001').append(c[2])
                    .append('\u0001').append(c.length > 3 ? c[3] : "");
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("logidx", b.toString()).apply();
    }

    /** 给首页补上终端那边才有的「孤儿自动日志」收养，免得两边看到的条数不一样 */
    private void adoptOrphanAutoLogs() {
        File[] fs = logsDir().listFiles();
        if (fs == null || fs.length == 0) return;
        List<String[]> idx = logIndex();
        boolean changed = false;
        for (File f : fs) {
            String fn = f.getName();
            if (!fn.startsWith("auto_") || !fn.endsWith(".txt")) continue;
            if (f.length() < 24) continue;
            boolean has = false;
            for (String[] e : idx) {
                if (e.length > 2 && fn.equals(e[2])) {
                    has = true;
                    break;
                }
            }
            if (has) continue;
            long ts = f.lastModified();
            String[] item = new String[]{String.valueOf(ts), "上次会话 · " + logTimeText(ts),
                    fn, "a"};
            int at = idx.size();
            for (int i = 0; i < idx.size(); i++) {
                long t;
                try {
                    t = Long.parseLong(idx.get(i)[0]);
                } catch (Throwable ex) {
                    t = 0;
                }
                if (ts > t) {
                    at = i;
                    break;
                }
            }
            idx.add(at, item);
            changed = true;
        }
        if (changed) writeLogIndex(idx);
    }

    private String logTimeText(long ms) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                .format(new java.util.Date(ms));
    }

    private FrameLayout miniIcon(String icon, int tint) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.tap(this, p, 0, 16));
        IconView iv = new IconView(this, icon, tint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(15), dp(15));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setClickable(true);
        return f;
    }

    private void showLogPreview(final String file, String title) {
        String all = readLog(file);
        LinearLayout panel = sheet("日志内容", true, new Runnable() {
            @Override
            public void run() {
                dismissSettings();
                showLogs(logsFromSettings);
            }
        });

        TextView head = label(title + " · " + sizeText(all.getBytes().length), 10.5f, p.hint, false);
        head.setPadding(dp(14), dp(2), dp(14), dp(8));
        panel.addView(head);

        // 不分页：整份日志一段连续文本，滚到底自己往下接，顶部只留「开头 / 末尾」跳转
        // 面板本身在 ScrollView 里，findScroll 往里找永远是空，得往上找，否则跳转按钮点了没反应
        View listing = (View) panel.getParent();
        final ScrollView svFixed = listing instanceof ScrollView
                ? (ScrollView) listing : findScroll(panel);
        int hostH0 = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
        int areaH = Math.max(dp(140), hostH0 - dp(252));   // 正文卡片高度：把标题、跳转条、底部按钮都让出来
        LogView lv = new LogView(this, p, all, svFixed, sheetPanel, areaH);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(8);
        blp.rightMargin = dp(8);
        panel.addView(lv, blp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView share = new TextView(this);
        share.setText("分享");
        share.setTextSize(13);
        share.setTextColor(p.onAccent);
        share.setTypeface(Typeface.DEFAULT_BOLD);
        share.setGravity(Gravity.CENTER);
        share.setBackground(Ui.tap(this, p, p.accent, 13));
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareLog(file, file);
            }
        });
        btns.addView(share, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.leftMargin = dp(8);
        blp2.rightMargin = dp(8);
        blp2.topMargin = dp(8);
        blp2.bottomMargin = dp(2);
        // 按钮钉在面板底部，正文滚到哪它都在
        final ScrollView sv = svFixed;
        if (sheetPanel != null && sv != null) {
            sheetPanel.addView(btns, blp2);
            int hostH = host != null && host.getHeight() > 0
                    ? host.getHeight()
                    : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
            // 正文卡片高度已经定死，这里让滚动区按内容收（不要再给它一个上限去切），
            // 否则卡片底边被滚动区裁掉，底部两个圆角就变成直角
            ViewGroup.LayoutParams lp0 = sv.getLayoutParams();
            lp0.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            sv.setLayoutParams(lp0);

            // 底部圆角会被裁成直角，是因为两件事叠在一起：
            // ① 通用弹层在首帧会把滚动区高度压成「内容上限」，卡片底边因此被切；
            // ② 面板整体比屏幕高时，超出的那截也把底边切掉。
            // 这里连续几帧收敛：滚动区先跟着内容走，再把多出来的高度从正文卡片里扣掉。
            final LogView lvFixed = lv;
            final int hostHx = hostH;
            final ScrollView svFix = sv;
            final LinearLayout listFix = panel;
            final int[] pass = {0};
            sheetPanel.getViewTreeObserver().addOnPreDrawListener(
                    new android.view.ViewTreeObserver.OnPreDrawListener() {
                        @Override
                        public boolean onPreDraw() {
                            pass[0]++;
                            ViewGroup.LayoutParams slp = svFix.getLayoutParams();
                            int content = listFix.getHeight();
                            if (content > 0 && slp.height != content) {
                                slp.height = content;      // 滚动区不许再比内容矮
                                svFix.setLayoutParams(slp);
                            }
                            int over = sheetPanel.getHeight() + dp(8) - hostHx;
                            if (over > dp(2) && pass[0] < 6) {
                                int next = lvFixed.areaHeight() - over - dp(2);
                                lvFixed.setAreaHeight(next);
                            } else {
                                android.view.ViewTreeObserver vto = sheetPanel.getViewTreeObserver();
                                if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                            }
                            return true;
                        }
                    });
        } else {
            panel.addView(btns, blp2);
        }
    }

    private static ScrollView findScroll(View v) {
        if (v == null) return null;
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ScrollView r = findScroll(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private void shareLog(String file, String title) {
        String text = readLog(file);
        if (text.length() == 0) {
            Toast.makeText(this, "日志不存在", Toast.LENGTH_SHORT).show();
            return;
        }
        // 默认导出成 txt 文件：先落进「下载/USBT Console/」，再把文件本身分享出去
        String name = com.doubao.bleterm.core.Exports.safeName(title);
        android.net.Uri uri = com.doubao.bleterm.core.Exports.saveTxt(this, name, text);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, name);
        if (uri != null) {
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            String send = text.length() > 60000 ? text.substring(text.length() - 60000) : text;
            i.putExtra(Intent.EXTRA_TEXT, send);
        }
        try {
            startActivity(Intent.createChooser(i, uri != null ? "导出 txt 文件" : "分享日志"));
            if (uri != null) {
                Toast.makeText(this, "已导出：" + com.doubao.bleterm.core.Exports.where(name),
                        Toast.LENGTH_LONG).show();
            }
        } catch (Throwable e) {
            Toast.makeText(this, "没有可分享的应用", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 浮层的公共件 ----------
    private LinearLayout sheet(String title, boolean back, final Runnable onBack) {
        return sheet(title, back, onBack, 0);
    }

    /** fixedH > 0 时列表区高度写死（不按内容收窄），用于"设备列表"这种要一次看很多条的弹窗 */
    private LinearLayout sheet(String title, boolean back, final Runnable onBack, final int fixedH) {
        dismissSettings();
        sheetBack = back ? onBack : null;
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final View scrim = new View(this);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSettings();
            }
        });
        wrap.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        panel.setBackground(Ui.box(this, p.card, 22, p.line));
        if (Build.VERSION.SDK_INT >= 21) panel.setElevation(dp(14));
        panel.setPadding(0, 0, 0, dp(10));

        View grip = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(p.stroke);
        gd.setCornerRadius(dp(2));
        grip.setBackground(gd);
        LinearLayout.LayoutParams gpl = new LinearLayout.LayoutParams(dp(36), dp(4));
        gpl.gravity = Gravity.CENTER_HORIZONTAL;
        gpl.topMargin = dp(9);
        panel.addView(grip, gpl);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(back ? 8 : 18), dp(8), dp(10), dp(4));
        if (back) {
            FrameLayout bk = miniIcon("back", p.sub);
            bk.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onBack.run();
                }
            });
            head.addView(bk, new LinearLayout.LayoutParams(dp(34), dp(34)));
        }
        LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (back) ttlp.leftMargin = dp(6);
        TextView titleView = label(title, 15.5f, p.text, true);
        head.addView(titleView, ttlp);

        FrameLayout close = miniIcon("close", p.sub);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSettings();
            }
        });
        head.addView(close, new LinearLayout.LayoutParams(dp(34), dp(34)));
        panel.addView(head);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(6), 0, dp(6), dp(6));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        sheetPanel = panel;
        int avail = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
        final int maxList = Math.max(dp(140), (int) ((avail - dp(96)) * 0.78f));
        // 先按上限给高度，等条目填完再按内容收窄：内容少的弹层不该拖一大片空白
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, fixedH > 0 ? fixedH : maxList));
        final ScrollView svRef = sv;
        if (fixedH <= 0) list.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        android.view.ViewTreeObserver vto = list.getViewTreeObserver();
                        if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                        int h = list.getHeight();
                        if (h > 0) {
                            ViewGroup.LayoutParams lp = svRef.getLayoutParams();
                            lp.height = Math.min(h, maxList);
                            svRef.setLayoutParams(lp);
                        }
                        return true;
                    }
                });

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.TOP;
        plp.leftMargin = dp(10);
        plp.rightMargin = dp(10);
        plp.topMargin = dp(8);
        wrap.addView(panel, plp);

        host.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        settingsView = wrap;

        final float[] startY = new float[1];
        View.OnTouchListener drag = new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    startY[0] = e.getRawY();
                    return true;
                }
                if (a == MotionEvent.ACTION_MOVE) {
                    panel.setTranslationY(Math.max(0, e.getRawY() - startY[0]));
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dy = e.getRawY() - startY[0];
                    if (dy > dp(84)) {
                        panel.animate().translationY(-dp(40)).alpha(0f).setDuration(150)
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        dismissSettings();
                                    }
                                }).start();
                    } else {
                        panel.animate().translationY(0f).setDuration(140).start();
                    }
                    return true;
                }
                return false;
            }
        };
        grip.setOnTouchListener(drag);
        titleView.setOnTouchListener(drag);

        panel.setAlpha(0f);
        panel.setTranslationY(-dp(12));
        panel.animate().alpha(1f).translationY(0f).setDuration(160).start();
        return list;
    }

    /** 分组：小标题 + 一张浅底卡片 */
    private LinearLayout group(LinearLayout parent, String title) {
        if (title != null && title.length() > 0) {
            TextView t = label(title, 10, p.hint, true);
            t.setLetterSpacing(0.06f);
            t.setPadding(dp(16), dp(12), dp(16), dp(6));
            parent.addView(t);
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, p.field, 15));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        clp.rightMargin = dp(8);
        parent.addView(card, clp);
        return card;
    }

    private void divider(LinearLayout card) {
        View v = new View(this);
        v.setBackgroundColor(p.line);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(42);
        card.addView(v, lp);
    }

    private LinearLayout row(LinearLayout card, String icon, String title, String value,
                             boolean next, final Runnable act) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        if (act != null) {
            row.setBackground(Ui.tap(this, p, 0, 12));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.run();
                }
            });
        }
        row.addView(new IconView(this, icon, p.accent),
                new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        row.addView(label(title, 13, p.text, false), tlp);
        if (card != null) {
            card.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
            if (next) divider(card);
        }
        if (value != null) row.addView(label(value, 11.5f, p.sub, false));
        return row;
    }

    private void switchRow(LinearLayout card, String icon, String title, boolean on,
                           boolean next, int unused, SwitchView.OnChange cb) {
        switchRow(card, icon, title, null, on, next, unused, cb);
    }

    /** 带副标题的开关行：一行说不清的时候，下面补一句人话 */
    private void switchRow(LinearLayout card, String icon, String title, String sub, boolean on,
                           boolean next, int unused, SwitchView.OnChange cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setBackground(Ui.tap(this, p, 0, 12));
        row.setClickable(true);

        row.addView(new IconView(this, icon, p.accent),
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        tlp.rightMargin = dp(6);
        texts.addView(label(title, 13, p.text, false));
        if (sub != null && sub.length() > 0) {
            TextView st = label(sub, 10.5f, p.hint, false);
            st.setLineSpacing(dp(2), 1f);
            st.setPadding(0, dp(3), 0, 0);
            texts.addView(st);
        }
        row.addView(texts, tlp);

        final SwitchView sw = new SwitchView(this, p);
        sw.setOn(on, false);
        sw.setOnChange(cb);
        sw.setClickable(false);
        row.addView(sw, new LinearLayout.LayoutParams(dp(40), dp(24)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.toggle();
            }
        });

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sub == null || sub.length() == 0 ? dp(46) : dp(66)));
        if (next) divider(card);
    }

    private void tail(LinearLayout list) {
        View v = new View(this);
        list.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));
    }

    private LinearLayout emptyState(String icon, String title, String hint) {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(20), dp(26), dp(20), dp(18));
        empty.addView(new IconView(this, icon, p.hint),
                new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView l1 = label(title, 13, p.text, false);
        l1.setPadding(0, dp(10), 0, 0);
        empty.addView(l1);
        TextView l2 = label(hint, 11, p.hint, false);
        l2.setGravity(Gravity.CENTER);
        l2.setLineSpacing(dp(3), 1f);
        l2.setPadding(0, dp(7), 0, 0);
        empty.addView(l2);
        return empty;
    }

    /** 面板标题栏那颗 ‹ 的动作，系统返回键跟它走 */
    private Runnable sheetBack;
    /** 当前盖在面板上的确认卡，返回键先把它撤掉 */
    private View confirmLayer;

    private void dismissSettings() {
        sheetBack = null;
        logSheet = null;
        confirmLayer = null;
        logsList = null;
        scanSheetOpen = false;
        scanRows = null;
        scanHead = null;
        scanFootBtn = null;
        if (settingsView != null && host != null) {
            host.removeView(settingsView);
            settingsView = null;
        }
    }

    // ---------- 在线更新（照防火墙翻译那套：验签清单 + 多源下载 + sha256 校验 + 下载记录） ----------

    private OtaManager ota;

    private OtaManager ota() {
        if (ota == null) ota = new OtaManager(this);
        return ota;
    }

    /** 一天最多自动查一次；查到也只是弹个面板，不打断 */
    private void autoCheckUpdate() {
        long at = getSharedPreferences("bleterm", MODE_PRIVATE).getLong("otaAt", 0);
        if (System.currentTimeMillis() - at < 12L * 3600 * 1000) return;
        checkUpdate(false);
    }

    private void checkUpdate(final boolean manual) {
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putLong("otaAt", System.currentTimeMillis()).apply();
        if (manual) toast("正在检查更新…");
        ota().checkUpdate(manual, new OtaManager.Listener() {
            @Override
            public void onNewVersion(OtaManager.Info info) {
                showOtaSheet(info);
            }

            @Override
            public void onUpToDate(String current) {
                toast("已经是最新版本 " + current);
            }

            @Override
            public void onFail(String why) {
                toast("检查更新失败：" + why);
            }

            @Override
            public void onProgress(int pct, long done, long total) {
            }

            @Override
            public void onDone(boolean ok, String why) {
            }
        });
    }

    /** 下载中的进度显示（面板关掉就不再刷） */
    private TextView otaProgText;

    private void startOtaTick() {
        if (otaProgText == null) return;
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (otaProgText == null) return;
                if (!OtaManager.isDownloading()) {
                    otaProgText.setText("下载结束");
                    return;
                }
                int pct = OtaManager.progressPercent();
                otaProgText.setText("正在下载 v" + OtaManager.downloadingVersion()
                        + "… " + pct + "%");
                ui.postDelayed(this, 400);
            }
        });
    }

    private void showOtaSheet(final OtaManager.Info info) {
        final boolean fromSettings = settingsView != null;
        LinearLayout panel = sheet("发现新版本", fromSettings, new Runnable() {
            @Override
            public void run() {
                dismissSettings();
                showSettings();
            }
        });

        LinearLayout vers = new LinearLayout(this);
        vers.setOrientation(LinearLayout.HORIZONTAL);
        vers.setGravity(Gravity.CENTER_VERTICAL);
        vers.setPadding(dp(16), dp(4), dp(16), dp(2));
        vers.addView(label("v" + info.name, 20, p.accent, true));
        TextView ov = label("现在 " + appVersion(), 11.5f, p.hint, false);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        olp.leftMargin = dp(10);
        ov.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        vers.addView(ov, olp);
        panel.addView(vers);

        String notes = info.notes == null || info.notes.trim().length() == 0
                ? "这次更新没写说明。" : info.notes.trim();
        TextView n = label(notes, 12, p.text, false);
        n.setLineSpacing(dp(3), 1f);
        n.setPadding(dp(16), dp(8), dp(16), dp(6));
        panel.addView(n);

        LinearLayout progRow = new LinearLayout(this);
        progRow.setOrientation(LinearLayout.HORIZONTAL);
        progRow.setGravity(Gravity.CENTER_VERTICAL);
        progRow.setPadding(dp(16), dp(2), dp(16), dp(2));
        otaProgText = label("", 11, p.hint, false);
        progRow.addView(otaProgText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView cancelBtn = label("取消", 11.5f, p.danger, true);
        cancelBtn.setPadding(dp(8), dp(4), dp(2), dp(4));
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ota().cancel();
                toast("已取消下载");
            }
        });
        progRow.addView(cancelBtn);
        progRow.setVisibility(View.GONE);
        final LinearLayout progRowRef = progRow;
        panel.addView(progRow);

        final TextView[] btnRef = new TextView[1];
        final TextView btn = flatBtn("下载并安装", 0xFFFFFFFF, p.accent, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!ota().canInstall()) {
                    askConfirm("安装更新要先允许「本应用安装未知应用」。点「去设置」把开关打开，回来再点一次「下载并安装」。",
                            "去设置", new Runnable() {
                                @Override
                                public void run() {
                                    ota().askInstallPermission();
                                }
                            });
                    return;
                }
                if (OtaManager.isDownloading()) {
                    toast("已经在下载了");
                    return;
                }
                if (btnRef[0] != null) {
                    btnRef[0].setEnabled(false);
                    btnRef[0].setText("正在下载…");
                }
                progRowRef.setVisibility(View.VISIBLE);
                otaProgText.setText("正在下载… 0%");
                startOtaTick();
                ota().download(info.apkUrl, info.name, info.sha256,
                        new OtaManager.Listener() {
                            @Override
                            public void onNewVersion(OtaManager.Info i) {
                            }

                            @Override
                            public void onUpToDate(String current) {
                            }

                            @Override
                            public void onFail(String why) {
                            }

                            @Override
                            public void onProgress(int pct, long done, long total) {
                            }

                            @Override
                            public void onDone(boolean ok, String why) {
                                if (otaProgText != null) {
                                    otaProgText.setText(why);
                                }
                                if (!ok && btnRef[0] != null) {
                                    btnRef[0].setEnabled(true);
                                    btnRef[0].setText("重新下载");
                                }
                            }
                        });
            }
        });
        btnRef[0] = btn;
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        blp.leftMargin = dp(16);
        blp.rightMargin = dp(16);
        blp.topMargin = dp(8);
        panel.addView(btn, blp);

        TextView tip = label("下完自动核对 sha256，对不上不会装。安装界面点「更新」即可覆盖，同签名数据不丢。",
                10.5f, p.hint, false);
        tip.setLineSpacing(dp(2), 1f);
        tip.setPadding(dp(16), dp(8), dp(16), dp(4));
        panel.addView(tip);

        if (OtaManager.isDownloading()) {
            progRow.setVisibility(View.VISIBLE);
            btn.setEnabled(false);
            btn.setText("正在下载…");
            startOtaTick();
        }
    }

    /** 下载记录：装过的包可以直接再装，也能删掉省空间 */
    private void showOtaRecords() {
        final OtaManager m = ota();
        final List<String[]> recs = m.readRecords();
        final LinearLayout panel = sheet("更新记录", true, new Runnable() {
            @Override
            public void run() {
                dismissSettings();
                showSettings();
            }
        });

        if (recs.isEmpty()) {
            TextView e = label("还没有下载记录。检查更新并下载后，这里会留下一条。", 11.5f, p.hint, false);
            e.setLineSpacing(dp(2), 1f);
            e.setPadding(dp(16), dp(10), dp(16), dp(10));
            panel.addView(e);
        }

        final List<String[]> shown = new ArrayList<String[]>(recs);
        for (final String[] r : shown) {
            final File apk = m.apkOfVersion(r[1]);
            LinearLayout rowBox = new LinearLayout(this);
            rowBox.setOrientation(LinearLayout.HORIZONTAL);
            rowBox.setGravity(Gravity.CENTER_VERTICAL);
            rowBox.setPadding(dp(14), dp(8), dp(10), dp(8));
            rowBox.setBackground(Ui.tap(this, p, p.field, 12));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = label("v" + r[1] + " · " + r[0], 12.5f, p.text, false);
            texts.addView(t1);
            String size = "0".equals(r[2]) ? "" : " · " + sizeText(Long.parseLong(r[2]));
            TextView t2 = label(r[3] + size + (apk.exists() ? "" : " · 文件已删"), 10, p.hint, false);
            t2.setPadding(0, dp(3), 0, 0);
            texts.addView(t2);
            rowBox.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView act = label(apk.exists() ? "安装" : "—", 11.5f,
                    apk.exists() ? p.accent : p.hint, true);
            act.setPadding(dp(8), dp(4), dp(6), dp(4));
            if (apk.exists()) {
                act.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!m.canInstall()) {
                            askConfirm("安装要先允许「本应用安装未知应用」，去设置里打开再回来点一次。",
                                    "去设置", new Runnable() {
                                        @Override
                                        public void run() {
                                            m.askInstallPermission();
                                        }
                                    });
                            return;
                        }
                        if (!m.install(apk)) toast("打不开系统安装器");
                    }
                });
            }
            rowBox.addView(act);

            FrameLayout del = miniIcon("trash", p.hint);
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askConfirm("删掉 v" + r[1] + " 这条记录和它的安装包？", "删除", new Runnable() {
                        @Override
                        public void run() {
                            apk.delete();
                            List<String[]> keep = new ArrayList<String[]>();
                            for (String[] x : m.readRecords()) {
                                if (!(x[1].equals(r[1]) && x[0].equals(r[0]))) keep.add(x);
                            }
                            m.rewriteRecords(keep);
                            dismissSettings();
                            showOtaRecords();
                        }
                    });
                }
            });
            rowBox.addView(del, new LinearLayout.LayoutParams(dp(30), dp(30)));
            panel.addView(rowBox);
        }

        final int apks = m.apkCount();
        final long bytes = m.apkBytes();
        TextView clean = flatBtn("清空记录并删除安装包", p.danger, 0xFFFDEDEC,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askConfirm("将删除 " + shown.size() + " 条记录"
                                + (apks > 0 ? "和 " + apks + " 个安装包（约 " + sizeText(bytes) + "）" : "")
                                + "。删了不能恢复，需要的话重新检查更新下载。", "确认清空", new Runnable() {
                            @Override
                            public void run() {
                                m.clearAll();
                                dismissSettings();
                                showOtaRecords();
                            }
                        });
                    }
                });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        clp.leftMargin = dp(12);
        clp.rightMargin = dp(12);
        clp.topMargin = dp(10);
        panel.addView(clean, clp);
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    private void refreshFilterChip() {
        if (filterLabel == null) return;
        filterLabel.setTextColor(onlySerial ? p.accent : p.sub);
        filterIcon.color(onlySerial ? p.accent : p.hint);
        filterChip.setBackground(onlySerial
                ? Ui.tap(this, p, p.accentSoft, 15)
                : Ui.tap(this, p, p.field, 15));
    }

    private void refreshEmpty() {
        // 扫描结果一律进弹窗看，首页这块不再显示空态提示
        if (listView != null) listView.setVisibility(View.GONE);
    }

    private void askPermissions() {
        List<String> need = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_PERM) {
            boolean ok = res.length > 0;
            for (int r : res) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
            stat(ok ? "权限就绪，点「开始扫描」" : "缺少蓝牙权限，无法扫描", ok ? p.ok : p.warn);
        }
    }

    private BluetoothAdapter adapter() {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        return bm == null ? null : bm.getAdapter();
    }

    private void startScan() {
        BluetoothAdapter ba = adapter();
        if (ba == null) {
            toast("这台设备不支持蓝牙");
            return;
        }
        if (!ba.isEnabled()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE);
            return;
        }
        scanner = ba.getBluetoothLeScanner();
        if (scanner == null) {
            toast("蓝牙未就绪");
            return;
        }
        found.clear();
        adapter.notifyDataSetChanged();
        ScanSettings st = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();
        try {
            scanner.startScan(null, st, cb);
        } catch (Throwable e) {
            toast("扫描失败：" + e.getMessage());
            return;
        }
        scanning = true;
        scanBtn.setText("停止扫描");
        scanBtn.setBackground(Ui.tap(this, p, p.warn, 13));
        stat("正在扫描附近的 BLE 设备…", p.accent);
        startPulse();
        if (!scanSheetOpen) openScanSheet();
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (scanning) stopScan();
            }
        }, 20000);
    }

    private void startPulse() {
        stopPulse();
        if (statusDot == null) return;
        pulse = ValueAnimator.ofFloat(1f, 0.25f);
        pulse.setDuration(620);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                if (statusDot != null) statusDot.setAlpha((Float) a.getAnimatedValue());
            }
        });
        pulse.start();
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.cancel();
            pulse = null;
        }
        if (statusDot != null) statusDot.setAlpha(1f);
    }

    private void stopScan() {
        scanning = false;
        scanBtn.setText("开始扫描");
        scanBtn.setBackground(Ui.tap(this, p, p.accent, 13));
        stopPulse();
        try {
            if (scanner != null) scanner.stopScan(cb);
        } catch (Throwable ignored) {
        }
        int serial = 0;
        for (ScanResult r : found.values()) if (serialScore(r) >= 40) serial++;
        if (found.isEmpty()) {
            stat("没扫到任何 BLE 设备，确认蓝牙与定位已开启", p.warn);
        } else if (serial == 0) {
            stat("共 " + found.size() + " 台，没有疑似串口模块：可能未广播，或是经典蓝牙", p.warn);
        } else {
            stat("共 " + found.size() + " 台，疑似串口 " + serial + " 台，已排在最上", p.ok);
        }
        fillScanSheet();
    }

    private final ScanCallback cb = new ScanCallback() {
        @Override
        public void onScanResult(int type, ScanResult r) {
            if (r == null || r.getDevice() == null) return;
            String a = r.getDevice().getAddress();
            found.put(a, better(found.get(a), r));
            ui.removeCallbacks(refresh);
            ui.postDelayed(refresh, 350);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult r : results) onScanResult(0, r);
        }

        @Override
        public void onScanFailed(int code) {
            stat("扫描失败 code=" + code, p.warn);
            scanning = false;
            scanBtn.setText("开始扫描");
            scanBtn.setBackground(Ui.tap(MainActivity.this, p, p.accent, 13));
            stopPulse();
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            adapter.notifyDataSetChanged();
            fillScanSheet();
            if (scanning) {
                int serial = 0;
                for (ScanResult r : found.values()) if (serialScore(r) >= 40) serial++;
                stat("已发现 " + found.size() + " 台 · 疑似串口 " + serial + " 台", p.accent);
            }
        }
    };

    /** 扫描结果弹窗：设备一台一台列在里面，实时刷新 */
    private void openScanSheet() {
        int avail = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.86f);
        // 列表区写死成屏幕的 6 成上下，一次能看七八台，多了就在里面滚
        final int listH = Math.max(dp(200), (int) (avail * 0.60f));
        LinearLayout panel = sheet("附近的设备", true, new Runnable() {
            @Override
            public void run() {
                dismissSettings();   // 首页走 recreate，这里只管把面板关掉
            }
        }, listH);
        scanSheetOpen = true;

        // 状态行和「只看疑似串口」钉在列表上方，滚动时不动
        scanHead = label("正在扫描…", 10.5f, p.hint, false);
        scanHead.setPadding(dp(14), dp(4), dp(14), dp(6));
        if (sheetPanel != null) sheetPanel.addView(scanHead, 2); else panel.addView(scanHead);

        // 「只看疑似串口」的小胶囊，跟首页那颗联动
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(dp(12), 0, dp(12), dp(6));
        final LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(10), 0, dp(12), 0);
        chip.setClickable(true);
        final IconView ci = new IconView(this, "check", onlySerial ? p.accent : p.hint);
        LinearLayout.LayoutParams cilp = new LinearLayout.LayoutParams(dp(12), dp(12));
        cilp.rightMargin = dp(5);
        chip.addView(ci, cilp);
        final TextView cl = label("只看疑似串口", 11, onlySerial ? p.accent : p.sub, true);
        chip.addView(cl);
        chip.setBackground(onlySerial ? Ui.tap(this, p, p.accentSoft, 15) : Ui.tap(this, p, p.field, 15));
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onlySerial = !onlySerial;
                refreshFilterChip();
                ci.color(onlySerial ? p.accent : p.hint);
                cl.setTextColor(onlySerial ? p.accent : p.sub);
                chip.setBackground(onlySerial ? Ui.tap(MainActivity.this, p, p.accentSoft, 15)
                        : Ui.tap(MainActivity.this, p, p.field, 15));
                adapter.notifyDataSetChanged();
                fillScanSheet();
            }
        });
        tools.addView(chip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        if (sheetPanel != null) sheetPanel.addView(tools, 3); else panel.addView(tools);

        scanRows = new LinearLayout(this);
        scanRows.setOrientation(LinearLayout.VERTICAL);
        panel.addView(scanRows);

        TextView foot = flatBtn("停止扫描", 0xFFFFFFFF, p.warn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (scanning) {
                    stopScan();
                } else {
                    startScan();
                }
            }
        });
        scanFootBtn = foot;
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        flp.leftMargin = dp(12);
        flp.rightMargin = dp(12);
        flp.topMargin = dp(8);
        if (sheetPanel != null) sheetPanel.addView(foot, flp);
        else panel.addView(foot, flp);

        fillScanSheet();
    }

    /** 把 found 里的设备铺进弹窗 */
    private void fillScanSheet() {
        if (!scanSheetOpen || scanRows == null) return;
        int serial = 0;
        for (ScanResult r : found.values()) if (serialScore(r) >= 40) serial++;
        if (scanHead != null) {
            scanHead.setText(scanning
                    ? "正在扫描附近… 已发现 " + found.size() + " 台 · 疑似串口 " + serial + " 台（20 秒后自动停）"
                    : "扫描结束：共 " + found.size() + " 台 · 疑似串口 " + serial + " 台");
        }
        if (scanFootBtn != null) {
            scanFootBtn.setText(scanning ? "停止扫描" : "再扫一次");
            scanFootBtn.setBackground(Ui.tap(this, p, scanning ? p.warn : p.accent, 13));
        }

        scanRows.removeAllViews();
        List<ScanResult> items = new ArrayList<ScanResult>();
        for (ScanResult r : found.values()) {
            if (onlySerial && serialScore(r) < 40) continue;
            items.add(r);
        }
        java.util.Collections.sort(items, new java.util.Comparator<ScanResult>() {
            @Override
            public int compare(ScanResult a, ScanResult b) {
                int sa = serialScore(a), sb = serialScore(b);
                if (sa != sb) return sb - sa;
                return b.getRssi() - a.getRssi();
            }
        });
        if (items.isEmpty()) {
            TextView none = label(scanning ? "还没扫到设备，把适配器贴近手机试试"
                    : (onlySerial ? "没扫到疑似串口的设备，可以关掉「只看疑似串口」再看看" : "没扫到任何设备"), 
                    11f, p.hint, false);
            none.setGravity(Gravity.CENTER);
            none.setPadding(dp(16), dp(18), dp(16), dp(18));
            scanRows.addView(none);
            return;
        }
        for (final ScanResult r : items) {
            scanRows.addView(scanRow(r), scanRowLp());
        }
    }

    private LinearLayout.LayoutParams scanRowLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        rl.leftMargin = dp(10);
        rl.rightMargin = dp(10);
        rl.topMargin = dp(6);
        return rl;
    }

    private LinearLayout scanRow(final ScanResult r) {
        final boolean serial = serialScore(r) >= 40;
        final String name = nameOf(r);
        int db = r.getRssi();
        int strength = db >= -60 ? p.ok : (db >= -80 ? p.warn : p.sub);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(Ui.tap(this, p, p.field, 15));

        FrameLayout av = new FrameLayout(this);
        av.setBackground(Ui.box(this, serial ? p.accentSoft : p.field, 12));
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(18), dp(18));
        ip.gravity = Gravity.CENTER;
        av.addView(new IconView(this, "signal", strength), ip);
        row.addView(av, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        tlp.rightMargin = dp(6);
        TextView nm = label(name.length() == 0 ? "未命名设备" : name, 13.5f,
                serial ? p.accent : p.text, true);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(nm);
        String mac = r.getDevice().getAddress();
        TextView d = label(mac + (randomAddr(mac) ? "  随机地址" : ""), 10, p.sub, false);
        d.setTypeface(Typeface.MONOSPACE);
        d.setPadding(0, dp(2), 0, 0);
        texts.addView(d);
        List<String> us = uuidsOf(r);
        String svc;
        if (us.isEmpty()) svc = serial ? "服务：广播里没带，连上再试" : "没有服务广播";
        else {
            StringBuilder b = new StringBuilder("服务 ");
            for (int i = 0; i < us.size() && i < 3; i++) {
                String u = us.get(i);
                if (i > 0) b.append(" · ");
                b.append(u.startsWith("0000") && u.length() > 8 ? u.substring(4, 8)
                        : u.substring(0, Math.min(8, u.length())));
            }
            svc = b.toString();
        }
        TextView t = label(svc, 10, p.hint, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, dp(2), 0, 0);
        texts.addView(t);
        row.addView(texts, tlp);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView rssi = label(Math.abs(db) + " dBm", 11, strength, true);
        right.addView(rssi);
        if (serial) {
            TextView tag = label("串口", 9, p.accent, true);
            tag.setGravity(Gravity.CENTER);
            tag.setBackground(Ui.box(this, p.accentSoft, 8));
            tag.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = dp(4);
            right.addView(tag, tp);
        }
        row.addView(right);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (scanning) stopScan();
                dismissSettings();
                open(r.getDevice().getAddress(),
                        name.length() == 0 ? r.getDevice().getAddress() : name);
            }
        });
        return row;
    }

    private void open(String addr, String name) {
        if (addr != null && addr.startsWith("usb:")) {
            openUsb(addr, name);
            return;
        }
        SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        sp.edit().putString("last_addr", addr).putString("last_name", name).apply();
        rememberDevice(addr, name);
        Intent i = new Intent(this, TerminalActivity.class);
        i.putExtra("addr", addr);
        i.putExtra("name", name);
        startActivity(i);
        overridePendingTransition(R.anim.push_in, R.anim.push_out);
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(usbRx);
        } catch (Throwable ignore) {
        }
        super.onDestroy();
        stopPulse();
        if (scanning) stopScan();
    }

    static String nameOf(ScanResult r) {
        String n = null;
        try {
            if (r.getScanRecord() != null) n = r.getScanRecord().getDeviceName();
        } catch (Throwable ignored) {
        }
        if (n == null || n.trim().isEmpty()) {
            try {
                n = r.getDevice().getName();
            } catch (Throwable ignored) {
            }
        }
        return n == null ? "" : n.trim();
    }

    static List<String> uuidsOf(ScanResult r) {
        List<String> out = new ArrayList<String>();
        try {
            if (r.getScanRecord() == null || r.getScanRecord().getServiceUuids() == null) return out;
            for (android.os.ParcelUuid u : r.getScanRecord().getServiceUuids()) {
                out.add(u.toString().toUpperCase());
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static int serialScore(ScanResult r) {
        int score = 0;
        for (String u : uuidsOf(r)) {
            String s = u.replace("-", "");
            if (s.startsWith("6E400001") || s.contains("FFE0") || s.contains("FFE1")
                    || s.contains("FFE5") || s.contains("FFE9") || s.startsWith("49535343")) {
                score += 100;
            }
        }
        String n = nameOf(r).toUpperCase();
        if (n.contains("BT") || n.contains("BLE") || n.contains("UART") || n.contains("SERIAL")
                || n.contains("CONSOLE") || n.contains("HM-") || n.contains("JDY")
                || n.contains("AT-")) {
            score += 40;
        }
        if (!n.isEmpty()) score += 5;
        return score;
    }

    static boolean randomAddr(String a) {
        if (a == null || a.length() < 2) return false;
        char c = Character.toUpperCase(a.charAt(0));
        return c == '2' || c == '4' || c == '6' || c == '8' || c == 'A' || c == 'C' || c == 'E';
    }

    static ScanResult better(ScanResult a, ScanResult b) {
        if (a == null) return b;
        if (b == null) return a;
        int sa = serialScore(a) + (nameOf(a).isEmpty() ? 0 : 3);
        int sb = serialScore(b) + (nameOf(b).isEmpty() ? 0 : 3);
        if (sb > sa) return b;
        if (sb < sa) return a;
        return b.getRssi() >= a.getRssi() ? b : a;
    }

    private void showHelp() {
        LinearLayout panel = sheet("扫不到适配器？", true, new Runnable() {
            @Override
            public void run() {
                dismissSettings();
                showSettings();
            }
        });
        String[][] items = {
                {"是经典蓝牙模块吗？", "HC-05 / HC-06 / JDY-31 这类不广播 BLE，本 App 和 BTerm 都扫不到"},
                {"是不是已经被连上了？", "BLE 一旦被连接就停止广播，先把 BTerm 或别的手机断开"},
                {"模块上电了吗？", "有的模块要拨到 BLE 档，或短按按键才进入广播"},
                {"手机定位开了吗？", "Android 11 及以下扫描 BLE 需要定位权限，且系统定位开关要打开"},
                {"列表里「未命名设备」可能是它", "关掉「只看疑似串口」，逐个点进去试"},
        };
        for (int i = 0; i < items.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(Ui.box(this, p.field, 14));

            TextView idx = label(String.valueOf(i + 1), 11, p.accent, true);
            idx.setGravity(Gravity.CENTER);
            idx.setBackground(Ui.box(this, p.accentSoft, 11));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(22), dp(22));
            row.addView(idx, ilp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = dp(10);
            col.addView(label(items[i][0], 12.5f, p.text, true));
            TextView d = label(items[i][1], 11, p.hint, false);
            d.setLineSpacing(dp(2), 1f);
            d.setPadding(0, dp(3), 0, 0);
            col.addView(d);
            row.addView(col, clp);

            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.leftMargin = dp(8);
            rl.rightMargin = dp(8);
            rl.topMargin = dp(6);
            panel.addView(row, rl);
        }
        tail(panel);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private class DeviceAdapter extends BaseAdapter {
        private final List<ScanResult> items = new ArrayList<ScanResult>();

        ScanResult item(int pos) {
            return pos >= 0 && pos < items.size() ? items.get(pos) : null;
        }

        @Override
        public void notifyDataSetChanged() {
            items.clear();
            for (ScanResult r : found.values()) {
                if (onlySerial && serialScore(r) < 40) continue;
                items.add(r);
            }
            java.util.Collections.sort(items, new java.util.Comparator<ScanResult>() {
                @Override
                public int compare(ScanResult a, ScanResult b) {
                    int sa = serialScore(a), sb = serialScore(b);
                    if (sa != sb) return sb - sa;
                    return b.getRssi() - a.getRssi();
                }
            });
            super.notifyDataSetChanged();
            refreshEmpty();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View cv, ViewGroup parent) {
            LinearLayout v;
            if (cv instanceof LinearLayout) {
                v = (LinearLayout) cv;
            } else {
                v = new LinearLayout(MainActivity.this);
                v.setOrientation(LinearLayout.HORIZONTAL);
                v.setGravity(Gravity.CENTER_VERTICAL);
                v.setBackground(Ui.tap(MainActivity.this, p, p.card, 18, p.line));
                if (Build.VERSION.SDK_INT >= 21) v.setElevation(dp(1));
                v.setPadding(dp(12), dp(10), dp(12), dp(10));

                FrameLayout avatar = new FrameLayout(MainActivity.this);
                avatar.setId(7);
                avatar.setBackground(Ui.box(MainActivity.this, p.field, 13));
                IconView sig = new IconView(MainActivity.this, "signal", p.sub);
                sig.setId(6);
                FrameLayout.LayoutParams siglp = new FrameLayout.LayoutParams(dp(20), dp(20));
                siglp.gravity = Gravity.CENTER;
                avatar.addView(sig, siglp);
                v.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));

                LinearLayout left = new LinearLayout(MainActivity.this);
                left.setOrientation(LinearLayout.VERTICAL);
                left.setId(10);
                TextView n = label("", 14.5f, p.text, true);
                n.setId(1);
                n.setSingleLine(true);
                n.setEllipsize(TextUtils.TruncateAt.END);
                TextView d = label("", 10.5f, p.sub, false);
                d.setId(2);
                d.setTypeface(Typeface.MONOSPACE);
                d.setPadding(0, dp(3), 0, 0);
                TextView t = label("", 10, p.hint, false);
                t.setId(3);
                t.setPadding(0, dp(3), 0, 0);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                left.addView(n);
                left.addView(d);
                left.addView(t);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                llp.leftMargin = dp(11);
                v.addView(left, llp);

                LinearLayout right = new LinearLayout(MainActivity.this);
                right.setOrientation(LinearLayout.VERTICAL);
                right.setGravity(Gravity.END);
                TextView rssi = label("", 11, p.sub, true);
                rssi.setId(4);
                TextView tag = label("", 9, p.accent, true);
                tag.setId(5);
                tag.setGravity(Gravity.CENTER);
                tag.setBackground(Ui.box(MainActivity.this, p.accentSoft, 8));
                tag.setPadding(dp(6), dp(2), dp(6), dp(2));
                right.addView(rssi);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tp.topMargin = dp(4);
                right.addView(tag, tp);
                v.addView(right, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            ScanResult r = items.get(position);
            TextView n = (TextView) v.findViewById(1);
            TextView d = (TextView) v.findViewById(2);
            TextView t = (TextView) v.findViewById(3);
            TextView rssi = (TextView) v.findViewById(4);
            TextView tag = (TextView) v.findViewById(5);
            IconView sig = (IconView) v.findViewById(6);
            FrameLayout avatar = (FrameLayout) v.findViewById(7);

            String name = nameOf(r);
            boolean serial = serialScore(r) >= 40;
            n.setText(name.isEmpty() ? "未命名设备" : name);
            n.setTextColor(serial ? p.accent : p.text);

            StringBuilder line = new StringBuilder();
            line.append(r.getDevice().getAddress());
            if (randomAddr(r.getDevice().getAddress())) line.append("  随机地址");
            d.setText(line.toString());

            List<String> us = uuidsOf(r);
            if (us.isEmpty()) {
                t.setText(serial ? "服务：广播里没带，连上再试" : "没有服务广播");
            } else {
                StringBuilder b = new StringBuilder("服务 ");
                for (int i = 0; i < us.size() && i < 3; i++) {
                    String u = us.get(i);
                    if (i > 0) b.append(" · ");
                    b.append(u.startsWith("0000") && u.length() > 8
                            ? u.substring(4, 8) : u.substring(0, Math.min(8, u.length())));
                }
                t.setText(b.toString());
            }

            int db = r.getRssi();
            rssi.setText(Math.abs(db) + " dBm");
            int strength = db >= -60 ? p.ok : (db >= -80 ? p.warn : p.sub);
            rssi.setTextColor(strength);
            sig.color(strength);
            avatar.setBackground(Ui.box(MainActivity.this, serial ? p.accentSoft : p.field, 13));
            tag.setText("串口");
            tag.setVisibility(serial ? View.VISIBLE : View.GONE);
            return v;
        }
    }
}
