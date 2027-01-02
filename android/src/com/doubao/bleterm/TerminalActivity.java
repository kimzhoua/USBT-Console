package com.doubao.bleterm;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import com.doubao.bleterm.usb.UsbSerialLink;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.doubao.bleterm.ble.BleLink;
import com.doubao.bleterm.core.Crc16;
import com.doubao.bleterm.core.Hex;
import com.doubao.bleterm.core.IconView;
import com.doubao.bleterm.core.Link;
import com.doubao.bleterm.core.LogSheet;
import com.doubao.bleterm.core.LogView;
import com.doubao.bleterm.core.Palette;
import com.doubao.bleterm.core.SwitchView;
import com.doubao.bleterm.core.Ui;
import com.doubao.bleterm.net.TcpLink;
import com.doubao.bleterm.sim.SimLink;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 终端页：点屏幕直接打字，字符实时下发；Tab 补全交给设备；支持浅色/深色。 */
public class TerminalActivity extends Activity {

    private Palette p;
    private BleLink ble;
    private UsbSerialLink usb;
    private boolean usbMode;
    private int usbVid, usbPid, usbDevId, usbBaud = 115200;
    /** 调试模式：不接硬件，跟内置的华为/华三模拟设备对话 */
    private SimLink sim;
    private boolean simMode;
    private String simVendor, simModel;
    private UsbManager usbMgr;
    private TcpLink bridge;
    private String addr;
    private String name;

    private TermOutput output;
    private ScrollView scroll;
    private RawEdit capture;
    /** Ctrl 挂起状态：点一下 Ctrl 亮起来，接着按键盘字母就发 Ctrl+字母 */
    private boolean ctrlLatch;
    private long ctrlLatchAt;
    private FrameLayout ctrlKeyView;
    private TextView status;
    private View statusDot;
    private TextView tip;
    private LinearLayout keysRow;

    private final StringBuilder screen = new StringBuilder();
    private final StringBuilder raw = new StringBuilder();
    private final StringBuilder lineBuf = new StringBuilder();
    private final List<String> history = new ArrayList<String>();
    /** 本地回显已经先上屏、等设备回声的字符：设备真回显时别再画一遍，避免一个键出两个字符 */
    private final StringBuilder echoAhead = new StringBuilder();
    private final StringBuilder streamPending = new StringBuilder();
    private int caretPos;
    /** 本行里「用户自己打的字」的起点；-1 表示这一行还没打过字（比如刚回来的 H3C 提示符） */
    private int ownStart = -1;
    private boolean lineLocked;    // 这一行是我们自己画的，设备回声整行丢掉，避免重复
    private long echoAheadAt;      // 记下待抵消字符的时刻：设备不及时回声就作废，别拿去吃真输出
    private long lineLockedAt;     // 锁上的时刻：万一设备没回换行，超时自己解开，别把真输出吃掉
    private boolean renderPosted;  // 已经排队重绘：一帧最多刷一次，速度快时不跟设备抢主线程
    private boolean eraseSpacePending;   // 刚吞掉一条退格回声，它后面那个空格也要一起吞
    private long swallowUntil;     // 这段时间内设备回的「退格/空格」不算数，本地已经删过了
    /** 设备用 ESC[D + ESC[K 这种 ANSI 方式回的擦除回声，数量要单独记账，
     *  否则本地删一格、回声又删一格，屏幕一次退两格（设备只退一格） */
    private int pendErase;
    /** 同理：← / → 的 ANSI 回声，不发出去也不重放，光标就只挪一次 */
    private int pendArrowL, pendArrowR;
    private long pendAt;
    private boolean eraseEchoK;    // 刚吃掉一条 ESC[D，紧跟着的 ESC[K 属于同一条擦除回声
    private int rxCount;           // 收包计数
    private boolean caretOn = true;
    private final Runnable caretBlink = new Runnable() {
        @Override
        public void run() {
            caretOn = screen.length() > 30000 || !caretOn;   // 内容太长就别闪了，省得每半秒重排
            renderScreen();
            ui.postDelayed(this, 520);
        }
    };
    private boolean caretRunning;
    private long lastCommitAt;
    private String lastCommitText = "";

    private boolean hexView;
    private boolean localEcho;
    private int fontSize = 13;
    private int term = 1;
    private int crcMode = 0;
    private int encoding = 0;      // 0=UTF-8 1=GBK
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Palette.of(this);
        addr = getIntent().getStringExtra("addr");
        name = getIntent().getStringExtra("name");
        if (name == null) name = addr;
        usbMode = getIntent().getIntExtra("usb", 0) == 1;
        if (usbMode) {
            usbVid = getIntent().getIntExtra("vid", 0);
            usbPid = getIntent().getIntExtra("pid", 0);
            usbDevId = getIntent().getIntExtra("devId", -1);
            usbBaud = getIntent().getIntExtra("baud", 115200);
            usbMgr = (UsbManager) getSystemService(Context.USB_SERVICE);
            if (name != null) name = name + " · " + usbBaud;
        }
        simMode = getIntent().getIntExtra("sim", 0) == 1;
        if (simMode) {
            simVendor = getIntent().getStringExtra("simVendor");
            simModel = getIntent().getStringExtra("simModel");
            String t = "h3c".equalsIgnoreCase(simVendor) ? "华三 " : "华为 ";
            name = t + (simModel == null ? "虚拟交换机" : simModel) + " · 虚拟设备";
            if (addr == null) addr = "sim://" + (simVendor == null ? "huawei" : simVendor);
        }
        getWindow().setStatusBarColor(p.bg);
        getWindow().setNavigationBarColor(p.bg);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (Palette.isLight(this)) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        fontSize = getSharedPreferences("bleterm", MODE_PRIVATE).getInt("font", 13);
        term = getSharedPreferences("bleterm", MODE_PRIVATE).getInt("term", 1);
        localEcho = getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean("own", true);
        encoding = getSharedPreferences("bleterm", MODE_PRIVATE).getInt("enc", 0);

        setContentView(build());
        seedQuick();          // 首次进来补上运维查看类的预置命令
        connect();
        // 进入终端就弹输入法，直接开始敲命令
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        capture.postDelayed(new Runnable() {
            @Override
            public void run() {
                focusInput();
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (im != null && capture != null) {
                            im.showSoftInput(capture, InputMethodManager.SHOW_IMPLICIT);
                        }
                    }
                }, 200);
            }
        }, 260);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable box(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

        /** 顶栏/面板里的图标按钮 */
    private FrameLayout iconBtn(String icon, int tint, int sizeDp, int iconDp) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.tap(this, p, p.card, sizeDp / 2f, p.line));
        IconView iv = new IconView(this, icon, tint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setClickable(true);
        return f;
    }

    private FrameLayout host;
    private View topBar;
    /** 面板标题右侧的附加控件（比如「带回车」开关） */
    private View sheetHeadExtra;
    private boolean imeShown;
    private boolean selecting;
    private float termDownX, termDownY;
    private final Runnable termLongPress = new Runnable() {
        @Override
        public void run() {
            if (selecting || sheetView != null) return;
            showTermMenu();
        }
    };
    private boolean selHadIme;
    private java.io.ByteArrayOutputStream holdBytes = new java.io.ByteArrayOutputStream();
    private TextView composeTip;
    private IconView kbIcon;

    private View build() {
        host = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        rootView = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        root.setPadding(dp(12), dp(8), dp(12), 0);

        // ---- 顶栏：返回 + 标题/状态 + 快捷命令 + 设置 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout back = iconBtn("back", p.sub, 38, 20);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSelf();
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(11), 0, dp(8), 0);
        TextView title = label(name, 16.5f, p.text, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(title);

        LinearLayout srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        srow.setGravity(Gravity.CENTER_VERTICAL);
        srow.setPadding(0, dp(4), 0, 0);
        statusDot = Ui.dot(this, p.warn, 6);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dlp.rightMargin = dp(6);
        srow.addView(statusDot, dlp);
        status = label("正在连接…", 11, p.warn, false);
        status.setSingleLine(true);
        srow.addView(status);
        titles.addView(srow);
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout logs = iconBtn("doc", p.sub, 38, 18);
        logs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLogMenu();
            }
        });
        LinearLayout.LayoutParams lglp = new LinearLayout.LayoutParams(dp(38), dp(38));
        lglp.rightMargin = dp(8);
        bar.addView(logs, lglp);

        FrameLayout quick = iconBtn("bolt", p.accent, 38, 19);
        quick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openQuick();
            }
        });
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(38), dp(38));
        qlp.rightMargin = dp(8);
        bar.addView(quick, qlp);

        FrameLayout menu = iconBtn("gear", p.sub, 38, 19);
        menu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSheet();
            }
        });
        bar.addView(menu, new LinearLayout.LayoutParams(dp(38), dp(38)));
        root.addView(bar);
        topBar = bar;   // 面板盖住屏幕时，顶栏这一条要留给手指点

        // ---- 终端卡片 ----
        FrameLayout termWrap = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setBackground(Ui.box(this, p.termBg, 18));
        if (Build.VERSION.SDK_INT >= 21) scroll.setElevation(dp(4));
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        output = new TermOutput(this);
        output.setTextSize(fontSize);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextColor(p.termFg);
        output.setLineSpacing(dp(3), 1.12f);
        output.setPadding(dp(14), dp(14), dp(14), dp(14));
        output.setTextIsSelectable(false);
        scroll.addView(output, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View.OnClickListener focus = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                focusInput();
            }
        };
        scroll.setOnClickListener(focus);
        output.setOnClickListener(focus);
        output.setLongClickable(false);

        // 双指捏合改字号
        final ScaleGestureDetector pinch = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    private float base;
                    private float acc;

                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        base = fontSize;
                        acc = 1f;
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        acc *= d.getScaleFactor();
                        int ns = Math.round(base * acc);
                        ns = Math.max(8, Math.min(40, ns));
                        if (ns != fontSize) {
                            fontSize = ns;
                            output.setTextSize(fontSize);
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        save("font", fontSize);
                        toast("字号 " + fontSize);
                    }
                });
        View.OnTouchListener pinchTouch = new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                // 按住不动 460ms 就弹出「粘贴 / 复制 / 选择 / 清屏」的小卡片
                int act0 = e.getActionMasked();
                if (!selecting) {
                    if (act0 == MotionEvent.ACTION_DOWN && e.getPointerCount() == 1) {
                        termDownX = e.getRawX();
                        termDownY = e.getRawY();
                        ui.removeCallbacks(termLongPress);
                        ui.postDelayed(termLongPress, 460);
                    } else if (act0 == MotionEvent.ACTION_MOVE) {
                        if (Math.abs(e.getRawX() - termDownX) > dp(8)
                                || Math.abs(e.getRawY() - termDownY) > dp(8)) {
                            ui.removeCallbacks(termLongPress);
                        }
                    } else {
                        ui.removeCallbacks(termLongPress);
                    }
                }
                if (v == output) {
                    lastTouchX = e.getX();
                    lastTouchY = e.getY();
                    int act = e.getActionMasked();
                    if (selecting) {
                        // 选择中：整个手势自己处理——按住直接拖范围，点一下把另一端挪过来
                        if (act == MotionEvent.ACTION_DOWN) {
                            selDownY = e.getY();
                            selMoved = false;
                            // 拖手柄时页面别跟着滚：直接给滚动容器上锁（它自己是 ViewGroup，
                            // 这样攻自己的拦截标志才会被置上；只给它的父级设没用）
                            if (scroll != null) scroll.requestDisallowInterceptTouchEvent(true);
                            int off = offsetInOutput(e.getX(), e.getY());
                            int a = Selection.getSelectionStart(output.getText());
                            int b = Selection.getSelectionEnd(output.getText());
                            if (a >= 0 && b >= 0) {
                                int lo = Math.min(a, b), hi = Math.max(a, b);
                                selFixed = (Math.abs(off - lo) <= Math.abs(off - hi)) ? hi : lo;
                            }
                        } else if (act == MotionEvent.ACTION_MOVE) {
                            if (Math.abs(e.getY() - selDownY) > dp(4)) selMoved = true;
                            if (selMoved) {
                                selExtend(offsetInOutput(e.getX(), e.getY()));
                                autoScrollSel(e.getY(), v.getHeight());
                            }
                        } else if (act == MotionEvent.ACTION_UP) {
                            if (!selMoved) selRestart(offsetInOutput(e.getX(), e.getY()));
                        }
                        return true;
                    }
                }
                pinch.onTouchEvent(e);
                if (e.getPointerCount() > 1) {
                    scroll.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            }
        };
        scroll.setOnTouchListener(pinchTouch);
        output.setOnTouchListener(pinchTouch);

        termWrap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 往上翻之后，右下角出现「回到底部」
        jumpBtn = new FrameLayout(this);
        jumpBtn.setBackground(Ui.box(this, 0x33000000 | (p.termFg & 0x00FFFFFF), 15));
        jumpBtn.setClickable(true);
        jumpBtn.setAlpha(0f);
        jumpBtn.setVisibility(View.GONE);
        IconView jd = new IconView(this, "down", p.termFg);
        FrameLayout.LayoutParams jdlp = new FrameLayout.LayoutParams(dp(15), dp(15));
        jdlp.gravity = Gravity.CENTER;
        jumpBtn.addView(jd, jdlp);
        jumpBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scrollToBottom();
            }
        });
        FrameLayout.LayoutParams jlp = new FrameLayout.LayoutParams(dp(32), dp(32));
        jlp.gravity = Gravity.BOTTOM | Gravity.END;
        jlp.rightMargin = dp(10);
        jlp.bottomMargin = dp(10);
        termWrap.addView(jumpBtn, jlp);

        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int sx, int sy, int osx, int osy) {
                if (output == null) return;
                int gap = output.getBottom() - (scroll.getHeight() + sy);
                boolean show = gap > dp(28);
                if (show && jumpBtn.getVisibility() != View.VISIBLE) {
                    jumpBtn.setVisibility(View.VISIBLE);
                    jumpBtn.animate().alpha(1f).setDuration(140).start();
                } else if (!show && jumpBtn.getVisibility() == View.VISIBLE) {
                    jumpBtn.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            if (jumpBtn != null) jumpBtn.setVisibility(View.GONE);
                        }
                    }).start();
                }
            }
        });

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = dp(8);
        root.addView(termWrap, slp);

        // ---- 提示行 ----
        LinearLayout hintRow = new LinearLayout(this);
        hintRow.setOrientation(LinearLayout.HORIZONTAL);
        hintRow.setGravity(Gravity.CENTER_VERTICAL);
        hintRow.setPadding(dp(4), 0, 0, 0);
        tip = label("点屏幕打字 · TAB 补全 · 双指缩放", 10, p.hint, false);
        tip.setSingleLine(true);
        tip.setEllipsize(TextUtils.TruncateAt.END);
        hintRow.addView(tip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 输入法正在拼的字先在这里预览，免得以为没敲进去
        composeTip = label("", 10, p.accent, true);
        composeTip.setSingleLine(true);
        composeTip.setVisibility(View.GONE);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.rightMargin = dp(6);
        hintRow.addView(composeTip, ctlp);

        FrameLayout kb = new FrameLayout(this);
        kb.setBackground(Ui.tap(this, p, 0, 13));
        IconView kbi = new IconView(this, "keyboard", p.sub);
        kbIcon = kbi;
        FrameLayout.LayoutParams kblp = new FrameLayout.LayoutParams(dp(15), dp(15));
        kblp.gravity = Gravity.CENTER;
        kb.addView(kbi, kblp);
        kb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleIme();
            }
        });
        hintRow.addView(kb, new LinearLayout.LayoutParams(dp(30), dp(24)));
        root.addView(hintRow);

        // 键盘捕获用的隐藏输入框
        capture = new RawEdit(this);
        root.addView(capture, new LinearLayout.LayoutParams(1, 1));

        // ---- 功能键 ----
        selStrip = new LinearLayout(this);
        selStrip.setOrientation(LinearLayout.HORIZONTAL);
        selStrip.setGravity(Gravity.CENTER_VERTICAL);
        selStrip.setBackground(Ui.box(this, p.card, 14, p.line));
        selStrip.setVisibility(View.GONE);
        selStrip.setPadding(dp(5), dp(4), dp(5), dp(4));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        stripLp.leftMargin = dp(12);
        stripLp.rightMargin = dp(12);
        stripLp.bottomMargin = dp(6);
        root.addView(selStrip, stripLp);

        keysRow = new LinearLayout(this);
        keysRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        klp.topMargin = 0;
        root.addView(keysRow, klp);
        buildKeys();

        host.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 键盘收起/弹出会改变宿主高度，正开着的面板跟着变长变短
        host.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                if (b - t != ob - ot) relayoutSheet();
            }
        });
        watchIme();
        return host;
    }

    private FrameLayout jumpBtn;

    private void closeSelf() {
        finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    @Override
    public void onBackPressed() {
        if (sheetView != null) {
            // 有确认卡先撤确认卡
            if (confirmLayer != null && confirmLayer.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) confirmLayer.getParent()).removeView(confirmLayer);
                return;
            }
            // 日志钻进了某一类，先退回日志分组首页
            if (logSheet != null && !logSheet.atRoot()) {
                logSheet.back();
                return;
            }
            // 面板是从上一层开进来的，返回键当它的 ‹ 用，逐级往回收
            if (sheetBack != null) {
                sheetBack.run();
                return;
            }
            dismissSheet();
            return;
        }
        if (padView != null) {
            exitPickMode();
            return;
        }
        if (selBar != null) {
            exitSelectMode();
            return;
        }
        closeSelf();
    }

    /** 键盘开关：开着就收，关着就弹；图标随键盘状态变色 */
    private boolean imeEnglish() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean("imeEn", true);
    }

    /** 英文模式用 URI 变体，绝大部分输入法会直接给英文键盘；关掉就是普通文本 */
    private int imeInputType() {
        int base = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        return imeEnglish() ? base | InputType.TYPE_TEXT_VARIATION_URI : base;
    }

    private void applyImeType() {
        if (capture == null) return;
        capture.setInputType(imeInputType());
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.restartInput(capture);
    }

    private void toggleIme() {
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im == null || capture == null) return;
        if (imeShown) {
            im.hideSoftInputFromWindow(capture.getWindowToken(), 0);
            imeShown = false;
            applyImeIcon();
        } else {
            focusInput();
        }
    }

    private void setComposingTip(String s) {
        if (composeTip == null) return;
        if (s == null || s.length() == 0) {
            composeTip.setText("");
            composeTip.setVisibility(View.GONE);
        } else {
            composeTip.setText(s);
            composeTip.setVisibility(View.VISIBLE);
        }
    }

    private void applyImeIcon() {
        if (kbIcon != null) kbIcon.color(imeShown ? p.accent : p.sub);
    }

    /** 用窗口可视区高度判断键盘到底在不在，系统 back 收键盘时图标也会跟着变 */
    private void watchIme() {
        if (host == null) return;
        host.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                Rect r = new Rect();
                host.getWindowVisibleDisplayFrame(r);
                int rootH = host.getRootView().getHeight();
                boolean shown = rootH - r.bottom > dp(110);
                if (shown && sheetView == null) {
                    int h = rootH - r.bottom;
                    if (h > dp(120) && h < rootH * 0.75f) kbH = h;
                }
                if (shown != imeShown) {
                    imeShown = shown;
                    applyImeIcon();
                }
            }
        });
    }

    /** 工具栏里的 9 个功能键：文字、图标、宽度权重（顺序可在「工具栏」里改） */
    private static final String[] KEY_TEXT =
            {"Tab", "Esc", "Ctrl", null, null, null, null, null, null};
    private static final String[] KEY_ICON =
            {null, null, null, "up", "down", "left", "right", "enter", "backspace"};
    private static final String[] KEY_NAME =
            {"Tab 补全", "Esc", "Ctrl 控制字符", "↑ 上一条", "↓ 下一条", "← 左移", "→ 右移",
                    "回车", "退格"};
    private static final float[] KEY_WEIGHT =
            {1.08f, 1.08f, 1.2f, 0.82f, 0.82f, 0.82f, 0.82f, 1.0f, 1.08f};

    private void buildKeys() {
        keysRow.removeAllViews();
        List<Integer> order = toolOrder();
        Set<Integer> off = toolOff();
        int shown = 0;
        for (int i = 0; i < order.size(); i++) {
            int idx = order.get(i).intValue();
            if (off.contains(Integer.valueOf(idx))) continue;
            addKey(idx, KEY_TEXT[idx], KEY_ICON[idx], KEY_WEIGHT[idx]);
            shown++;
        }
        if (shown == 0) addKey(0, KEY_TEXT[0], null, KEY_WEIGHT[0]);   // 全关了也要留一个
    }

    /** 顺序：逗号分隔的键号，缺的自动补在后面 */
    private List<Integer> toolOrder() {
        String raw = getSharedPreferences("bleterm", MODE_PRIVATE).getString("toolOrder", "");
        List<Integer> out = new ArrayList<Integer>();
        for (String t : raw.split(",")) {
            try {
                int i = Integer.parseInt(t.trim());
                if (i >= 0 && i < KEY_TEXT.length && !out.contains(Integer.valueOf(i))) {
                    out.add(Integer.valueOf(i));
                }
            } catch (Throwable ignored) {
            }
        }
        for (int i = 0; i < KEY_TEXT.length; i++) {
            if (!out.contains(Integer.valueOf(i))) out.add(Integer.valueOf(i));
        }
        return out;
    }

    private void saveToolOrder(List<Integer> order) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (b.length() > 0) b.append(',');
            b.append(order.get(i).intValue());
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("toolOrder", b.toString()).apply();
    }

    private Set<Integer> toolOff() {
        String raw = getSharedPreferences("bleterm", MODE_PRIVATE).getString("toolOff", "");
        Set<Integer> out = new HashSet<Integer>();
        for (String t : raw.split(",")) {
            try {
                int i = Integer.parseInt(t.trim());
                if (i >= 0 && i < KEY_TEXT.length) out.add(Integer.valueOf(i));
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private void saveToolOff(Set<Integer> off) {
        StringBuilder b = new StringBuilder();
        for (Integer i : off) {
            if (b.length() > 0) b.append(',');
            b.append(i.intValue());
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("toolOff", b.toString()).apply();
    }

    private LinearLayout toolRowsBox;

    /** 工具栏设置：哪些键显示、按什么顺序排 */
    private void showToolbarSheet() {
        sheetGlass = false;
        sheetMax = 0.84f;
        LinearLayout list = openSheet("工具栏", new Runnable() {
            @Override
            public void run() {
                showSheet();
            }
        });
        TextView h = label("开着的键才会出现在终端下面那一排；两边的箭头调左右顺序。"
                + "长按 Tab / Esc / Ctrl / 回车 也能再次打开这里。", 10.5f, p.hint, false);
        h.setPadding(dp(16), dp(2), dp(16), dp(10));
        list.addView(h);

        toolRowsBox = new LinearLayout(this);
        toolRowsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(8);
        blp.rightMargin = dp(8);
        list.addView(toolRowsBox, blp);
        fillToolRows(toolRowsBox);
        tail(list);
    }

    private void fillToolRows(LinearLayout box) {
        if (box == null) return;
        box.removeAllViews();
        final List<Integer> order = toolOrder();
        final Set<Integer> off = toolOff();
        for (int i = 0; i < order.size(); i++) {
            final int idx = order.get(i).intValue();
            final int pos = i;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), 0, dp(8), 0);
            row.setBackground(Ui.box(this, fieldBg(), 13));
            row.setClickable(true);

            if (KEY_ICON[idx] != null) {
                row.addView(new IconView(this, KEY_ICON[idx], p.text),
                        new LinearLayout.LayoutParams(dp(16), dp(16)));
            } else {
                TextView kt = label(KEY_TEXT[idx], 10.5f, p.text, true);
                kt.setGravity(Gravity.CENTER);
                kt.setMinWidth(dp(34));
                row.addView(kt);
            }

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = dp(10);
            row.addView(label(KEY_NAME[idx], 12.5f, p.text, false), tlp);

            FrameLayout left = miniBtn("left", pos == 0 ? p.hint : p.sub, 28);
            left.setAlpha(pos == 0 ? 0.3f : 1f);
            left.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveToolKey(pos, -1);
                }
            });
            row.addView(left, new LinearLayout.LayoutParams(dp(28), dp(28)));

            FrameLayout right = miniBtn("right", pos >= order.size() - 1 ? p.hint : p.sub, 28);
            right.setAlpha(pos >= order.size() - 1 ? 0.3f : 1f);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(28), dp(28));
            rlp.leftMargin = dp(2);
            rlp.rightMargin = dp(4);
            right.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveToolKey(pos, 1);
                }
            });
            row.addView(right, rlp);

            SwitchView sw = new SwitchView(this, p);
            sw.setOn(!off.contains(Integer.valueOf(idx)), false);
            sw.setClickable(false);
            sw.setOnChange(new SwitchView.OnChange() {
                @Override
                public void onChange(boolean on) {
                    setToolVisible(idx, on);
                }
            });
            row.addView(sw, new LinearLayout.LayoutParams(dp(40), dp(24)));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sw.toggle();
                }
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            rowLp.topMargin = i == 0 ? 0 : dp(6);
            box.addView(row, rowLp);
        }
    }

    private void moveToolKey(int pos, int dir) {
        List<Integer> order = toolOrder();
        int to = pos + dir;
        if (to < 0 || to >= order.size()) return;
        Integer a = order.get(pos);
        order.set(pos, order.get(to));
        order.set(to, a);
        saveToolOrder(order);
        buildKeys();
        fillToolRows(toolRowsBox);
    }

    private void setToolVisible(int idx, boolean on) {
        Set<Integer> off = toolOff();
        if (on) {
            off.remove(Integer.valueOf(idx));
        } else {
            int visible = KEY_TEXT.length - off.size();
            if (visible <= 1 && !off.contains(Integer.valueOf(idx))) {
                toast("至少留一个键");
                fillToolRows(toolRowsBox);      // 把开关拨回去
                return;
            }
            off.add(Integer.valueOf(idx));
        }
        saveToolOff(off);
        buildKeys();
        fillToolRows(toolRowsBox);
    }

    /** 一个功能键：文字键或图标键，外观完全一致；方向键/退格支持长按连发 */
    private void addKey(final int idx, String text, String icon, float weight) {
        FrameLayout k = new FrameLayout(this);
        k.setBackground(Ui.tap(this, p, p.card, 12, p.line));
        k.setClickable(true);

        if (icon != null) {
            IconView iv = new IconView(this, icon, p.text);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(17), dp(17));
            ilp.gravity = Gravity.CENTER;
            k.addView(iv, ilp);
        } else {
            TextView t = label(text, 10.5f, p.text, true);
            t.setLetterSpacing(0.04f);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            k.addView(t, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                onKey(idx);
            }
        });

        if (!(idx == 3 || idx == 4 || idx == 5 || idx == 6 || idx == 8)) {
            // 不连发的键（Tab / Esc / Ctrl / 回车）长按就进工具栏设置；
            // 方向键和退格的长按要留给连发，所以那几个不挂这个菜单
            k.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    showToolbarSheet();
                    return true;
                }
            });
        }

        if (idx == 3 || idx == 4 || idx == 5 || idx == 6 || idx == 8) {
            final Runnable[] rep = new Runnable[1];
            rep[0] = new Runnable() {
                @Override
                public void run() {
                    onKey(idx);
                    ui.postDelayed(rep[0], 85);
                }
            };
            k.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    ui.postDelayed(rep[0], 240);
                    return true;
                }
            });
            k.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        ui.removeCallbacks(rep[0]);
                    }
                    return false;
                }
            });
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.rightMargin = dp(6);
        keysRow.addView(k, lp);
        if (idx == 2) {
            ctrlKeyView = k;
            paintCtrlKey();
        }
    }

    /** Ctrl 挂起：亮起来、键盘留着，等键盘上的字母 */
    private void toggleCtrlLatch() {
        if (ctrlLatch) {
            clearCtrlLatch();      // 取消也只用键上的高亮示意，不再弹提示挡住键盘
            return;
        }
        ctrlLatch = true;
        ctrlLatchAt = SystemClock.uptimeMillis();
        paintCtrlKey();
        focusInput();                  // 键盘不收起，直接接着按字母；只在键上亮起，不弹提示
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                // 挂着忘了按：8 秒自动解除，免得下一次打字莫名变成控制字符
                if (ctrlLatch && SystemClock.uptimeMillis() - ctrlLatchAt > 8000) {
                    clearCtrlLatch();
                }
            }
        }, 8300);
    }

    private void clearCtrlLatch() {
        if (!ctrlLatch) return;
        ctrlLatch = false;
        paintCtrlKey();
    }

    private void paintCtrlKey() {
        if (ctrlKeyView == null) return;
        ctrlKeyView.setBackground(Ui.tap(this, p, ctrlLatch ? p.accentSoft : p.card, 12,
                ctrlLatch ? p.accent : p.line));
        for (int i = 0; i < ctrlKeyView.getChildCount(); i++) {
            View ch = ctrlKeyView.getChildAt(i);
            if (ch instanceof TextView) {
                ((TextView) ch).setTextColor(ctrlLatch ? p.accent : p.text);
            }
        }
    }

    /** 字母 -> 控制字符码；不是能配 Ctrl 的键返回 -1 */
    private int ctrlCode(char raw) {
        char c = Character.toUpperCase(raw);
        if (c >= 'A' && c <= 'Z') return c - 'A' + 1;
        switch (c) {
            case '[': return 0x1B;
            case '\\': return 0x1C;
            case ']': return 0x1D;
            case '^': return 0x1E;
            case '_': return 0x1F;
            case '@': return 0x00;
            case ' ': return 0x00;
            default: return -1;
        }
    }

    private void focusInput() {
        if (capture == null) return;
        // 只要面板还开着，就不要弹输入法，免得把面板顶上去
        if (sheetView != null) return;
        exitSelectMode();          // 点一下屏幕就退出选择状态，键盘照常回来
        capture.requestFocus();
        capture.setFocusableInTouchMode(true);
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(capture, InputMethodManager.SHOW_IMPLICIT);
    }

    private void onKey(int idx) {
        if (ctrlLatch && idx != 2) clearCtrlLatch();   // 按了别的键，Ctrl 就不再挂着
        switch (idx) {
            case 0:
                sendRaw(new byte[]{0x09});
                break;
            case 1:
                sendRaw(new byte[]{0x1B});
                break;
            case 2:
                toggleCtrlLatch();
                break;
            case 3:
                caretToEnd();          // ↑ 是调历史命令，整行会被设备重画
                sendRaw(new byte[]{0x1B, '[', 'A'});
                break;
            case 4:
                caretToEnd();
                sendRaw(new byte[]{0x1B, '[', 'B'});
                break;
            case 5:
                if (sendRaw(new byte[]{0x1B, '[', 'D'})) {   // 发得出去：等设备回声
                    pendArrowL++;
                    pendAt = SystemClock.uptimeMillis();
                    caretLeft();
                } else {
                    caretLeft();                            // 没连设备：本地挪光标
                }
                break;
            case 6:
                if (sendRaw(new byte[]{0x1B, '[', 'C'})) {
                    pendArrowR++;
                    pendAt = SystemClock.uptimeMillis();
                    caretRight();
                } else {
                    caretRight();
                }
                break;
            case 7:
                doEnter();
                break;
            default:
                backspace();
                break;
        }
    }

    /** 小图标按钮（面板里的关闭、返回、行尾操作） */
    private FrameLayout miniBtn(String icon, int tint, int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.tap(this, p, 0, sizeDp / 2f));
        IconView iv = new IconView(this, icon, tint);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(16), dp(16));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        f.setClickable(true);
        return f;
    }

    /** 界内浮层：贴在内容区上方弹出，不碰输入法窗口，键盘不会被挤掉 */
    private LinearLayout openSheet(String title) {
        return openSheet(title, null);
    }

    private LinearLayout openSheet(String title, final Runnable back) {
        final boolean bottomEarly = sheetBottom;   // 贴底面板要留着顶栏能点
        final int capIn = sheetCapPx;               // dismissSheet 会把它清掉，先存下来
        sheetDismissTo = null;   // 主动开新面板时不继承上一个的“关闭去向”
        dismissSheet();
        sheetCapPx = capIn;
        sheetBack = back;        // 返回键 = 标题栏 ‹

        final FrameLayout wrap = new FrameLayout(this);
        wrap.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final View scrim = new View(this);
        scrim.setBackgroundColor(p.scrim);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
            }
        });
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // 贴底面板不盖顶栏：返回 / 日志 / 快捷命令 / 设置 这些按钮照常能点
        int barH = topBar != null ? topBar.getBottom() : 0;
        if (bottomEarly && barH > 0) scrimLp.topMargin = barH;
        // 功能键那一条（Tab/Esc/Ctrl/方向/回车/退格）也别盖住，面板开着时照样能按
        if (bottomEarly && keysRow != null && host != null) {
            int[] kLoc = new int[2];
            int[] hLoc = new int[2];
            keysRow.getLocationInWindow(kLoc);
            host.getLocationInWindow(hLoc);
            int kTop = kLoc[1] - hLoc[1];
            int band = kbH > 0 ? kbH : (int) (getResources().getDisplayMetrics().heightPixels * 0.44f);
            int after = kTop - band;          // 面板占掉键盘那条后，功能键会被顶上来
            if (kTop > 0 && after > barH) {
                scrimLp.bottomMargin = Math.max(0, host.getHeight() - after);
            }
        }
        wrap.addView(scrim, scrimLp);

        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        panel.setBackground(Ui.box(this, sheetGlass ? glassCard() : p.card, 22, p.line));
        if (Build.VERSION.SDK_INT >= 21) panel.setElevation(dp(14));
        panel.setPadding(0, 0, 0, dp(8));

        View grip = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(p.stroke);
        gd.setCornerRadius(dp(2));
        grip.setBackground(gd);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(36), dp(4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.topMargin = dp(9);
        panel.addView(grip, glp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(back == null ? 18 : 8), dp(6), dp(10), dp(2));
        if (back != null) {
            FrameLayout bk = miniBtn("back", p.sub, 34);
            bk.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    back.run();
                }
            });
            head.addView(bk, new LinearLayout.LayoutParams(dp(34), dp(34)));
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (back != null) tlp.leftMargin = dp(6);
        TextView titleView = label(title, 15.5f, p.text, true);
        head.addView(titleView, tlp);

        if (sheetHeadExtra != null) {
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
            elp.rightMargin = dp(6);
            head.addView(sheetHeadExtra, elp);
            sheetHeadExtra = null;
        }
        FrameLayout close = miniBtn("close", p.sub, 34);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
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
        sheetScroll = sv;
        sheetList = list;
        sheetPanel = panel;

        int avail = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
        sheetCur = sheetMax;
        sheetMax = 1f;
        final boolean bottom = sheetBottom;
        final boolean center = sheetCenter;
        final boolean fit = sheetFit;
        final boolean keepIme = sheetKeepIme;
        sheetBottom = false;
        sheetCenter = false;
        sheetFit = false;
        sheetKeepIme = false;
        sheetFixedH = bottom;
        // 快捷面板：把键盘收起来，面板整块盖住键盘原来占的那条，关掉后再把键盘还回去
        if (bottom && !keepIme) {
            hideKeyboard();
            sheetKbHidden = true;
            freezeForSheet();
        } else if (!bottom) {
            hideKeyboard();     // 居中的输入类卡片开着时也不要挂着输入法
        }
        // 贴底的（快捷命令）：高度直接取键盘高度，铺满键盘原来那条，不再往上顶
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int kbBand = kbH > 0 ? kbH : (int) (screenH * 0.44f);
        kbBand = Math.min(kbBand, screenH - dp(150));
        int capNow = sheetCapPx;
        int centerH = Math.max(dp(120), (int) (avail * 0.62f));
        if (capNow > 0) centerH = Math.min(centerH, Math.max(dp(160), capNow));
        final int maxList = bottom
                ? Math.max(dp(120), kbBand - dp(62))
                : center
                ? centerH
                : Math.max(dp(120), (int) ((avail - dp(44)) * sheetCur));
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxList));
        final ScrollView svRef = sv;
        if (!bottom || fit) {
            list.getViewTreeObserver().addOnPreDrawListener(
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
        }

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = bottom ? Gravity.BOTTOM : (center ? Gravity.CENTER : Gravity.TOP);
        plp.leftMargin = dp(center ? 18 : 10);
        plp.rightMargin = dp(center ? 18 : 10);
        if (bottom) plp.bottomMargin = 0;
        else if (!center) plp.topMargin = dp(8);
        wrap.addView(panel, plp);

        host.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sheetView = wrap;
        // 面板开着的时候，窗口策略也标成「别自动弹输入法」，切回前台/重进时不会跳出来
        setImePolicy(true);

        // 按住顶部横条或标题往下拖，就能把面板收掉
        final float[] startY = new float[1];
        View.OnTouchListener drag = new View.OnTouchListener() {
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    startY[0] = e.getRawY();
                    moved = false;
                    return true;
                }
                if (a == MotionEvent.ACTION_MOVE) {
                    float dy = e.getRawY() - startY[0];
                    if (dy > dp(4)) moved = true;
                    panel.setTranslationY(Math.max(0, dy));
                    return true;
                }
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    float dy = e.getRawY() - startY[0];
                    if (dy > dp(84)) {
                        panel.animate().translationY(-dp(40)).alpha(0f).setDuration(150)
                                .withEndAction(new Runnable() {
                                    @Override
                                    public void run() {
                                        dismissSheet();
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
        panel.setTranslationY(bottom ? dp(16) : -dp(12));
        panel.animate().alpha(1f).translationY(0f).setDuration(160).start();
        return list;
    }

    // ---------- 触摸板取词（复制/粘贴） ----------
    private View padView;
    private int selAnchor = -1;
    private int selEnd = -1;

    /** 鼠标指针式光标层 */
    private class CursorView extends View {
        private final Paint pt = new Paint();
        private float cx = -1, cy = -1;

        CursorView(Context c) {
            super(c);
            pt.setAntiAlias(true);
        }

        void setPoint(float x, float y) {
            cx = x;
            cy = y;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            if (cx < 0) return;
            pt.setColor(0x552E6BE6);
            pt.setStrokeWidth(dp(1));
            cv.drawLine(0, cy, getWidth(), cy, pt);
            cv.drawLine(cx, 0, cx, getHeight(), pt);
            pt.setStyle(Paint.Style.STROKE);
            pt.setStrokeWidth(dp(2));
            pt.setColor(0xFF2E6BE6);
            cv.drawCircle(cx, cy, dp(9), pt);
            pt.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx, cy, dp(3) * 0.8f, pt);
        }
    }

    /** 触摸板 → 终端文字的字符偏移 */
    private int offsetAt(float x, float y) {
        Layout l = output.getLayout();
        if (l == null) return 0;
        int[] o = new int[2];
        int[] p = new int[2];
        output.getLocationInWindow(o);
        if (padView != null) padView.getLocationInWindow(p);
        float ox = x + p[0] - o[0] - output.getPaddingLeft();
        float oy = y + p[1] - o[1] - output.getPaddingTop();
        if (ox < 0) ox = 0;
        if (ox > l.getWidth()) ox = l.getWidth();
        if (oy < 0) oy = 0;
        if (oy > l.getHeight()) oy = l.getHeight();
        int line = l.getLineForVertical((int) oy);
        return l.getOffsetForHorizontal(line, ox);
    }

    private int[] wordAt(int off) {
        CharSequence cs = output.getText();
        int n = cs.length();
        if (n == 0) return new int[]{0, 0};
        off = Math.max(0, Math.min(off, n - 1));
        int a = off, b = off;
        while (a > 0 && !Character.isWhitespace(cs.charAt(a - 1))) a--;
        while (b < n && !Character.isWhitespace(cs.charAt(b))) b++;
        if (b <= a) {
            a = off;
            b = Math.min(n, off + 1);
        }
        return new int[]{a, b};
    }

    private void enterPickMode() {
        if (screen.length() == 0) {
            toast("还没有内容");
            return;
        }
        exitPickMode();
        CharSequence cur = output.getText();
        output.setText(new SpannableString(cur == null ? "" : cur.toString()));
        output.setTextIsSelectable(true);
        output.setFocusableInTouchMode(true);
        output.requestFocus();

        final CursorView cv = new CursorView(this);
        FrameLayout pad = new FrameLayout(this);
        pad.setBackgroundColor(0x14000000);
        pad.addView(cv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final GestureDetector gd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        int off = offsetAt(e.getX(), e.getY());
                        int[] w = wordAt(off);
                        selAnchor = w[0];
                        selEnd = w[1];
                        setSel(selAnchor, selEnd);
                        String sel = output.getText().subSequence(selAnchor, selEnd).toString();
                        if (sel.length() > 18) sel = sel.substring(0, 18) + "…";
                        toast("选中「" + sel + "」，拖动可调范围");
                        return true;
                    }
                });
        pad.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                gd.onTouchEvent(e);
                cv.setPoint(e.getX(), e.getY());
                if (selAnchor >= 0 && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    selEnd = offsetAt(e.getX(), e.getY());
                    setSel(Math.min(selAnchor, selEnd), Math.max(selAnchor, selEnd));
                }
                return true;
            }
        });

        host.addView(pad, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        padView = pad;
        showPickBar();
    }

    private void showPickBar() {
        dismissSelBar();
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.box(this, p.card, 18, p.line));
        if (Build.VERSION.SDK_INT >= 21) bar.setElevation(dp(12));
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));

        bar.addView(selBtn("copy", "复制", true, new Runnable() {
            @Override
            public void run() {
                int a = Selection.getSelectionStart(output.getText());
                int b = Selection.getSelectionEnd(output.getText());
                if (a < 0 || b < 0 || a == b) {
                    toast("先双击选中文字");
                    return;
                }
                int lo = Math.min(a, b);
                int hi = Math.max(a, b);
                copyToClip(output.getText().subSequence(lo, hi).toString());
                exitPickMode();
            }
        }));
        bar.addView(selBtn("check", "全选", false, new Runnable() {
            @Override
            public void run() {
                selAnchor = 0;
                selEnd = output.getText().length();
                setSel(0, selEnd);
            }
        }));
        bar.addView(selBtn("paste", "粘贴", false, new Runnable() {
            @Override
            public void run() {
                String clip = clipText();
                if (clip.length() == 0) {
                    toast("剪贴板是空的");
                    return;
                }
                exitPickMode();
                typeText(clip);
                focusInput();
                toast("已粘贴并发送");
            }
        }));
        bar.addView(selBtn("close", "完成", false, new Runnable() {
            @Override
            public void run() {
                exitPickMode();
            }
        }));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(10);
        host.addView(bar, lp);
        selBar = bar;
        toast("单指移动指针，双击选中这个词，拖动调整范围");
    }

    private void exitPickMode() {
        dismissSelBar();
        if (padView != null && host != null) {
            host.removeView(padView);
            padView = null;
        }
        selAnchor = -1;
        selEnd = -1;
        try {
            output.setTextIsSelectable(false);
        } catch (Throwable ignore) {
        }
        renderScreen();
    }

    private LinearLayout selBar;
    private LinearLayout selStrip;   // 常驻在功能键行上方的选择条
    private int selFixed = -1;      // 选择时固定不动的那一端
    private float selDownY;         // 按下位置（判断是拖还是点）
    private boolean selMoved;

    private boolean selHandlePass;

    /** 终端输出：自己把选择手柄画出来（程序设选区时系统手柄不出现） */
    private final class TermOutput extends TextView {
        boolean handlesOn;
        int hA = -1;
        int hB = -1;
        private final android.graphics.Paint hp =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        TermOutput(android.content.Context c) {
            super(c);
        }

        void setHandles(int a, int b) {
            hA = a;
            hB = b;
            invalidate();
        }

        void showHandles(boolean on) {
            handlesOn = on;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            if (!handlesOn || hA < 0 || hB < 0) return;
            Layout l = getLayout();
            if (l == null) return;
            int a = Math.min(hA, hB);
            int b = Math.max(hA, hB);
            if (a == b) return;
            drawHandle(cv, l, a);
            drawHandle(cv, l, b);
        }

        private void drawHandle(android.graphics.Canvas cv, Layout l, int off) {
            if (off < 0 || off > getText().length() || l.getLineCount() == 0) return;
            float x = getPaddingLeft() + l.getPrimaryHorizontal(off);
            int line = l.getLineForOffset(off);
            float y = getPaddingTop() + l.getLineBottom(line);
            float r = dp(9);
            // 一条竖杆 + 一个圆点，和系统手柄长得一样，手指按上去就能拖
            hp.setStyle(android.graphics.Paint.Style.FILL);
            hp.setColor(p.accent);
            cv.drawRect(x - dp(1), y, x + dp(1), y + dp(3), hp);
            cv.drawCircle(x, y + dp(3) + r, r, hp);
            hp.setStyle(android.graphics.Paint.Style.STROKE);
            hp.setStrokeWidth(dp(2));
            hp.setColor(p.termBg);
            cv.drawCircle(x, y + dp(3) + r, r - dp(2), hp);
        }
    }

    /** 手指是否落在选择手柄上（手柄在选区两端、行的下方） */
    private boolean nearSelHandle(float x, float y) {
        Layout l = output.getLayout();
        if (l == null) return false;
        int a = Selection.getSelectionStart(output.getText());
        int b = Selection.getSelectionEnd(output.getText());
        if (a < 0 || b < 0) return false;
        return nearHandleAt(l, Math.min(a, b), x, y) || nearHandleAt(l, Math.max(a, b), x, y);
    }

    private boolean nearHandleAt(Layout l, int off, float x, float y) {
        try {
            off = Math.max(0, Math.min(output.getText().length(), off));
            float hx = output.getPaddingLeft() + l.getPrimaryHorizontal(off);
            int line = l.getLineForOffset(off);
            float hy = output.getPaddingTop() + l.getLineBottom(line);
            return Math.abs(x - hx) <= dp(30) && Math.abs(y - hy) <= dp(36);
        } catch (Throwable e) {
            return false;
        }
    }

    /** 长按进入文字选择：出现系统手柄，可拖两端选任意内容 */
    private void enterSelectMode() {
        enterSelectMode(-1);
    }

    private void enterSelectMode(int off) {
        if (screen.length() == 0) {
            toast("还没有内容");
            return;
        }
        boolean first = !selecting;
        final int keepY = scroll.getScrollY();
        selecting = true;
        if (first) {
            holdBytes.reset();
            selHadIme = imeShown;
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && capture != null) {
                imm.hideSoftInputFromWindow(capture.getWindowToken(), 0);   // 先把键盘收掉，给选字腾地方
            }
        }
        // 带颜色的副本：换 Spannable 只为了让系统选择手柄有个能写的载体
        CharSequence cur = output.getText();
        output.setText(cur instanceof Spannable ? new SpannableStringBuilder(cur)
                : new SpannableString(cur == null ? "" : cur.toString()));
        // 选中底色要半透明的强调色：用浅色底会把白字糊掉，整块发白看不清
        output.setHighlightColor((p.accent & 0x00FFFFFF) | 0x55000000);
        output.setTextIsSelectable(true);
        output.setFocusableInTouchMode(true);
        output.requestFocus();          // 选择手柄需要 TextView 持有焦点
        restoreScroll(keepY);           // requestFocus 会把 ScrollView 拉到顶部，这里拉回来
        // 系统自带那条"复制/全选"气泡不弹，界面里只用我们自己的工具条
        output.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback() {
            @Override public boolean onCreateActionMode(android.view.ActionMode m, android.view.Menu menu) { return false; }
            @Override public boolean onPrepareActionMode(android.view.ActionMode m, android.view.Menu menu) { return false; }
            @Override public boolean onActionItemClicked(android.view.ActionMode m, android.view.MenuItem it) { return false; }
            @Override public void onDestroyActionMode(android.view.ActionMode m) { }
        });

        Layout l = output.getLayout();
        String text = output.getText().toString();
        int len = text.length();
        int a = 0, b = 0;
        int[] w = (off >= 0 && off <= len) ? wordAt(off, text) : null;
        if (w != null && w[1] > w[0]) {
            a = w[0];
            b = w[1];
        } else if (l != null && len > 0) {
            // 默认选中最下面那一行，往上拖／点上面任意位置就能扩
            int last = l.getLineCount() - 1;
            a = l.getLineStart(last);
            b = Math.min(len, l.getLineEnd(last));
            while (b > a && (text.charAt(b - 1) == '\n' || text.charAt(b - 1) == '\r')) b--;
        } else if (len > 0) {
            a = Math.max(0, len - 1);
            b = len;
        }
        selFixed = a;
        output.showHandles(true);
        setSel(a, b);
        restoreScroll(keepY);
        output.invalidate();
        showSelBar();
        if (first) toast("拖手柄调范围（或按住拖动），点「复制」");
    }

    /** 取 off 所在的那个「词」：终端里就是不含空白的连续一段 */
    private int[] wordAt(int off, String s) {
        int n = s.length();
        if (n == 0) return new int[]{0, 0};
        off = Math.max(0, Math.min(n - 1, off));
        int a = off, b = off;
        while (a > 0 && isWordChar(s.charAt(a - 1))) a--;
        while (b < n && isWordChar(s.charAt(b))) b++;
        if (a == b) {                     // 落在空白上：至少选一个字符，好让手柄出现
            a = off;
            b = Math.min(n, off + 1);
            while (b < n && !isWordChar(s.charAt(b)) && b - a < 2) b++;
        }
        return new int[]{a, b};
    }

    private boolean isWordChar(char c) {
        return c != ' ' && c != '\t' && c != '\n' && c != '\r';
    }

    /** output 自己的触摸坐标 → 字符偏移（选择拖动用） */
    private int offsetInOutput(float x, float y) {
        Layout l = output.getLayout();
        if (l == null) return 0;
        float ox = x - output.getPaddingLeft();
        float oy = y - output.getPaddingTop() + output.getScrollY();
        if (ox < 0) ox = 0;
        if (ox > l.getWidth()) ox = l.getWidth();
        if (oy < 0) oy = 0;
        if (oy > l.getHeight()) oy = l.getHeight();
        int line = l.getLineForVertical((int) oy);
        return l.getOffsetForHorizontal(line, ox);
    }

    /** 把选区从固定端拉到 off */
    private void selExtend(int off) {
        CharSequence cs = output.getText();
        int n = cs.length();
        if (n == 0) return;
        off = Math.max(0, Math.min(n, off));
        int fixed = (selFixed < 0 || selFixed > n) ? n : selFixed;
        int lo = Math.min(fixed, off), hi = Math.max(fixed, off);
        if (lo == hi) {
            if (hi < n) hi++;
            else if (lo > 0) lo--;
        }
        setSel(lo, hi);
        selMoved = true;
    }

    /** 重新起一个选择框：从点击处开始（抬手后再点别处就换起点） */
    private void selRestart(int off) {
        CharSequence cs = output.getText();
        int n = cs.length();
        if (n == 0) return;
        off = Math.max(0, Math.min(n, off));
        int lo = off, hi = off + 1;
        if (hi > n) {
            hi = n;
            lo = Math.max(0, n - 1);
        }
        selFixed = off;
        setSel(lo, hi);
        selMoved = true;
    }

    private long autoScrollAt;
    private int autoScrollDir;

    /** 拖到终端上下边缘时慢慢自动滚：只在真正贴边时启动，而且限速，免得整页一下蹦走 */
    private void autoScrollSel(float y, int h) {
        int dir = 0;
        if (y < dp(14)) dir = -1;
        else if (y > h - dp(14)) dir = 1;
        if (dir == 0) {
            autoScrollDir = 0;
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - autoScrollAt < 60) return;      // 最多每秒十几下，滚得均匀
        autoScrollAt = now;
        autoScrollDir = dir;
        scroll.scrollBy(0, dir * dp(4));
    }

    /** 下一帧把终端滚动位置还原（避免焦点/换字导致跳顶） */
    private void restoreScroll(final int y) {
        if (scroll == null) return;
        scroll.post(new Runnable() {
            @Override
            public void run() {
                if (scroll != null) scroll.scrollTo(0, y);
            }
        });
    }

    private boolean isAtBottom() {
        if (scroll == null || output == null) return true;
        return output.getHeight() - (scroll.getScrollY() + scroll.getHeight()) <= dp(24);
    }

    private void setSel(int a, int b) {
        try {
            CharSequence cs = output.getText();
            if (cs instanceof Spannable) Selection.setSelection((Spannable) cs, a, b);
        } catch (Throwable ignore) {
        }
        if (output != null) output.setHandles(a, b);
    }

    private void showSelBar() {
        if (selStrip == null) return;
        LinearLayout bar = selStrip;
        bar.removeAllViews();

        bar.addView(selBtn("copy", "复制", true, new Runnable() {
            @Override
            public void run() {
                int a = Selection.getSelectionStart(output.getText());
                int b = Selection.getSelectionEnd(output.getText());
                if (a < 0 || b < 0 || a == b) {
                    toast("先拖手柄选中内容");
                    return;
                }
                int lo = Math.min(a, b);
                int hi = Math.max(a, b);
                copyToClip(output.getText().subSequence(lo, hi).toString());
            }
        }));
        bar.addView(selBtn("list", "整行", false, new Runnable() {
            @Override
            public void run() {
                Layout l = output.getLayout();
                int a = Selection.getSelectionStart(output.getText());
                int b = Selection.getSelectionEnd(output.getText());
                if (l == null || a < 0 || b < 0) return;
                int lo = Math.min(a, b), hi = Math.max(a, b);
                int lo2 = l.getLineStart(l.getLineForOffset(lo));
                int hi2 = l.getLineEnd(l.getLineForOffset(Math.max(lo, hi - 1)));
                selFixed = lo2;
                setSel(lo2, Math.min(hi2, output.getText().length()));
                toast("已按整行选中");
            }
        }));
        bar.addView(selBtn("check", "全选", false, new Runnable() {
            @Override
            public void run() {
                selFixed = 0;
                setSel(0, output.getText().length());
            }
        }));
        bar.addView(selBtn("close", "完成", false, new Runnable() {
            @Override
            public void run() {
                exitSelectMode();
            }
        }));

        bar.setVisibility(View.VISIBLE);
        selBar = bar;
    }

    private LinearLayout selBtn(String icon, String txt, boolean primary, final Runnable act) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER);
        v.setBackground(Ui.tap(this, p, primary ? p.accent : p.field, 13));
        v.setPadding(dp(4), 0, dp(4), 0);
        v.setClickable(true);
        v.addView(new IconView(this, icon, primary ? p.onAccent : p.sub),
                new LinearLayout.LayoutParams(dp(14), dp(14)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        v.addView(label(txt, 12, primary ? p.onAccent : p.text, true), tlp);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                act.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(38), 1f);
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        v.setLayoutParams(lp);
        return v;
    }

    private void dismissSelBar() {
        if (selBar != null) {
            selBar.removeAllViews();
            selBar.setVisibility(View.GONE);
            selBar = null;
        }
    }

    private void exitSelectMode() {
        dismissSelBar();
        boolean was = selecting;
        selecting = false;
        try {
            output.setTextIsSelectable(false);
        } catch (Throwable ignore) {
        }
        output.showHandles(false);
        final int keepY = scroll.getScrollY();
        final boolean atBottom = isAtBottom();
        int back = holdBytes.size();
        if (was && back > 0) {
            byte[] held = holdBytes.toByteArray();
            holdBytes.reset();
            feed(held);                 // 选择期间设备说的话，一次补回来
        } else {
            renderScreen();             // 恢复带颜色的正常显示
        }
        if (atBottom) scrollToBottom(); // 本来就在底部才跟着走，否则停在原处
        else restoreScroll(keepY);
        if (was && selHadIme && capture != null) {   // 刚才有键盘才把键盘还回来
            capture.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(capture, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private float lastTouchX, lastTouchY;

    /** 长按位置所在的行号，取不到就返回 -1 */
    private int longPressLine() {
        Layout l = output.getLayout();
        if (l == null) return -1;
        int y = (int) (lastTouchY + output.getScrollY());
        int top = l.getLineForVertical(Math.max(0, Math.min(y, l.getHeight())));
        if (lastTouchX < 0 || lastTouchX > l.getWidth()) return top;
        int off = l.getOffsetForHorizontal(top, lastTouchX);
        return l.getLineForOffset(off);
    }

    private String lineText(int line) {
        Layout l = output.getLayout();
        if (l == null || line < 0 || line >= l.getLineCount()) return "";
        CharSequence cs = output.getText();
        int a = l.getLineStart(line);
        int b = l.getLineEnd(line);
        if (a < 0) a = 0;
        if (b > cs.length()) b = cs.length();
        if (b < a) b = a;
        return cs.subSequence(a, b).toString().replace("\n", "");
    }

    private void copyToClip(String s) {
        if (s == null || s.length() == 0) {
            toast("没有可复制的内容");
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("terminal", s));
            toast("已复制 " + s.length() + " 字");
        } catch (Throwable e) {
            toast("复制失败");
        }
    }

    private String clipText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null) return "";
            ClipData.Item it = cm.getPrimaryClip().getItemAt(0);
            CharSequence cs = it == null ? null : it.coerceToText(this);
            if (cs == null) return "";
            return cs.toString().replace("\r\n", "\n").replace('\r', '\n');
        } catch (Throwable e) {
            return "";
        }
    }

    private void showTextMenu() {
        final int line = longPressLine();
        final String one = lineText(line);
        String show = one.length() > 60 ? one.substring(0, 60) + "…" : one;

        sheetGlass = false;
        LinearLayout list = openSheet("终端操作");
        TextView h = label(show.length() == 0 ? "长按位置没有文字，可以复制整屏" : "「" + show + "」",
                10.5f, p.hint, false);
        h.setMaxLines(2);
        h.setPadding(dp(16), dp(2), dp(16), dp(10));
        list.addView(h);

        final String clip = clipText();

        LinearLayout g = sheetGroup(list, "");
        sheetRow(g, "copy", "复制这一行", null, true, new Runnable() {
            @Override
            public void run() {
                copyToClip(one);
            }
        });
        sheetRow(g, "list", "复制最近 50 行", null, true, new Runnable() {
            @Override
            public void run() {
                String all = screen.toString();
                int n = 0;
                int i = all.length();
                while (i > 0 && n < 50) {
                    i--;
                    if (all.charAt(i) == '\n') n++;
                }
                copyToClip(all.substring(Math.min(all.length(), i + 1)));
            }
        });
        sheetRow(g, "screen", "复制整屏", null, true, new Runnable() {
            @Override
            public void run() {
                copyToClip(screen.toString());
            }
        });
        sheetRow(g, "paste", clip.length() == 0 ? "粘贴（剪贴板是空的）"
                        : "粘贴并发送：" + (clip.length() > 18 ? clip.substring(0, 18) + "…" : clip),
                null, false, new Runnable() {
                    @Override
                    public void run() {
                        if (clip.length() == 0) {
                            toast("剪贴板是空的");
                            return;
                        }
                        dismissSheet();
                        typeText(clip);
                        focusInput();
                        toast("已粘贴并发送");
                    }
                });
        tail(list);
    }

    /** 长按终端弹出的快捷菜单 */
    private void showTermMenu() {
        sheetGlass = false;
        sheetCenter = true;
        final String clip = clipText();
        LinearLayout list = openSheet("终端");
        TextView h = label("长按屏幕调出，点一下就执行", 10.5f, p.hint, false);
        h.setPadding(dp(16), dp(2), dp(16), dp(8));
        list.addView(h);

        LinearLayout g = sheetGroup(list, "");
        sheetRow(g, "paste", clip.length() == 0 ? "粘贴（剪贴板是空的）"
                        : "粘贴并发送：" + (clip.length() > 16 ? clip.substring(0, 16) + "…" : clip),
                null, true, new Runnable() {
                    @Override
                    public void run() {
                        if (clip.length() == 0) {
                            toast("剪贴板是空的");
                            return;
                        }
                        dismissSheet();
                        typeText(clip);
                        focusInput();
                        toast("已粘贴并发送");
                    }
                });
        sheetRow(g, "copy", "复制整屏", null, true, new Runnable() {
            @Override
            public void run() {
                copyToClip(screen.toString());
            }
        });
        sheetRow(g, "pencil", "选择文字", null, true, new Runnable() {
            @Override
            public void run() {
                dismissSheet();
                enterSelectMode(offsetInOutput(lastTouchX, lastTouchY));
            }
        });
        sheetRow(g, "screen", "清屏", null, false, new Runnable() {
            @Override
            public void run() {
                dismissSheet();
                screen.setLength(0);
                ownStart = -1;
                caretPos = 0;
                echoAhead.setLength(0);
                renderScreen();
            }
        });
        tail(list);
    }

    private void showCtrlDialog() {
        sheetGlass = false;
        sheetCenter = true;   // 控制字符小卡片：居中显示
        final char[] keys = {'C', 'Z', 'D', 'A', 'G', 'L', 'X', ']'};
        LinearLayout list = openSheet("控制字符");

        TextView hint = label("点一下就把这个控制字符发给设备", 10.5f, p.hint, false);
        hint.setPadding(dp(14), dp(2), dp(14), dp(6));
        list.addView(hint);

        LinearLayout row = null;
        for (int i = 0; i < keys.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
                rl.topMargin = dp(6);
                rl.leftMargin = dp(10);
                rl.rightMargin = dp(10);
                list.addView(row, rl);
            }
            final int code = keys[i] == ']' ? 0x1D : (keys[i] - 'A' + 1);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(Ui.tap(this, p, fieldBg(), 14, p.stroke));
            cell.setClickable(true);

            TextView k = label("^" + keys[i], 15, p.text, true);
            k.setGravity(Gravity.CENTER);
            TextView h = label("0x" + String.format("%02X", code), 9, p.hint, false);
            h.setGravity(Gravity.CENTER);
            h.setPadding(0, dp(3), 0, 0);
            cell.addView(k);
            cell.addView(h);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    dismissSheet();
                    sendRaw(new byte[]{(byte) code});
                    // 控制字符发完、卡片收起后，把输入法再叫回来，直接接着敲命令
                    ui.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (sheetView == null) focusInput();
                        }
                    }, 180);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i % 4 != 3) clp.rightMargin = dp(8);
            row.addView(cell, clp);
        }
        TextView note = label("^C 中断 · ^Z 退回用户视图 · ^D 结束会话 · ^G 响铃 · ^L 清行", 10, p.hint, false);
        note.setPadding(dp(14), dp(12), dp(14), dp(2));
        list.addView(note);
        tail(list);
    }

    // ---------- 快捷命令 ----------
    private static final String QC_SEP = "\u0001";
    private final List<String[]> quickCmds = new ArrayList<String[]>();

    /** 出厂自带的厂商分组；用户可以在界面上加、删、改名，实际列表存在 pref「qcv」里 */
    private static final String[] QC_VENDORS = {"华为", "华三", "思科", "山石", "飞塔", "PA"};

    /** 出厂预置的运维查看类命令：{厂商, 名称, 命令}；只补缺，不覆盖用户改过的 */
    private static final String[][] QC_SEED = {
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
    /** 预置命令的版本号：以后再加新命令时改大这个数，老用户也会补上 */
    private static final int QC_SEED_VER = 2;
    /** 多行命令的分隔符（飞塔要连打三条），发送时按行依次下发 */
    private static final char QC_MULTI = '\u0003';
    /** 各厂商关闭回显分屏 / 分页的命令（只对当前连接有效） */
    private static final String[][] QC_PAGING = {
            {"华为", "screen-length 0 temporary"},
            {"华三", "screen-length disable"},
            {"思科", "terminal length 0"},
            {"山石", "terminal length 0"},
            {"飞塔", "config system console" + QC_MULTI + "set output standard" + QC_MULTI + "end"},
            {"PA", "set cli pager off"},
    };
    private static final char QC_VER = '\u0002';
    private String qcVendor = "通用";

    /** 用户自己的厂商分组（不含固定的「通用」） */
    private List<String> qcVendors() {
        List<String> out = new ArrayList<String>();
        String raw = getSharedPreferences("bleterm", MODE_PRIVATE).getString("qcv", null);
        if (raw == null) {
            for (int i = 0; i < QC_VENDORS.length; i++) out.add(QC_VENDORS[i]);
        } else {
            for (String line : raw.split("\n")) {
                String v = line.trim();
                if (v.length() > 0 && !out.contains(v)) out.add(v);
            }
        }
        // 命令里出现、但列表里没有的厂商（老工程 / 导进来的）也算一个分组，
        // 否则那些命令在界面上就找不到了
        for (String[] e : quickCmds)
            if (e[0] != null && e[0].length() > 0 && !"通用".equals(e[0]) && !out.contains(e[0]))
                out.add(e[0]);
        return out;
    }

    private void saveQcVendors(List<String> vs) {
        StringBuilder b = new StringBuilder();
        for (String v : vs) {
            if (v == null || v.trim().length() == 0 || "通用".equals(v.trim())) continue;
            if (b.length() > 0) b.append('\n');
            b.append(v.trim());
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putString("qcv", b.toString()).apply();
    }

    /** 厂商分组 + 固定排最后的「通用」 */
    private List<String> qcVendorsAll() {
        List<String> out = new ArrayList<String>(qcVendors());
        out.add("通用");
        return out;
    }

    /** 首页拖动厂商后：按新顺序存起来；「通用」始终压最后 */
    private void commitVendorOrder(String[][] order) {
        List<String> shown = new ArrayList<String>();
        for (String[] e : order) {
            if (e == null || e.length == 0) continue;
            if (!shown.contains(e[0])) shown.add(e[0]);
        }
        List<String> want = new ArrayList<String>(shown);
        want.remove("通用");
        saveQcVendors(want);
        List<String> after = qcVendorsAll();
        if (!after.equals(shown)) {
            showQuickSheet();          // 「通用」被拖到中间了：重排回最后，其它顺序照旧
            return;
        }
        toast("厂商顺序已调整");
    }

    private int qcCount(String vendor) {
        int n = 0;
        for (String[] e : quickCmds) if (e[0].equals(vendor)) n++;
        return n;
    }

    private void loadQuick() {
        quickCmds.clear();
        SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        String raw = sp.getString("qc", "");
        for (String line : raw.split("\n")) {
            if (line.trim().length() == 0) continue;
            String vendor = "通用";
            String rest = line;
            int v = line.indexOf(QC_VER);
            if (v >= 0) {
                vendor = line.substring(0, v);
                rest = line.substring(v + 1);
            }
            int k = rest.indexOf(QC_SEP);
            if (k < 0) {
                quickCmds.add(new String[]{vendor, "", rest, "0"});
            } else {
                String nm = rest.substring(0, k);
                String body = rest.substring(k + 1);
                String ask = "0";
                int k2 = body.lastIndexOf(QC_SEP);
                if (k2 >= 0) {
                    String tailFlag = body.substring(k2 + 1).trim();
                    if ("0".equals(tailFlag) || "1".equals(tailFlag)) {
                        ask = tailFlag;
                        body = body.substring(0, k2);
                    }
                }
                quickCmds.add(new String[]{vendor, nm, body, ask});
            }
        }
    }

    /** 补齐出厂预置的运维命令：已有同名/同命令的跳过，用户删掉的厂商也不再硬塞 */
    private void seedQuick() {
        SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        if (sp.getInt("qcSeedVer", 0) >= QC_SEED_VER) return;
        loadQuick();
        List<String> vs = qcVendors();
        boolean added = false;
        // 关闭回显分屏：每个厂商一条；老的「关闭回显分屏」直接替换成正确命令，不重复加
        for (String[] d : QC_PAGING) {
            if (!vs.contains(d[0])) continue;
            boolean hit = false;
            for (String[] e : quickCmds) {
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
                quickCmds.add(0, new String[]{d[0], "关闭回显分屏", d[1], "0"});
                added = true;
            }
        }
        for (String[] d : QC_SEED) {
            if (!vs.contains(d[0])) continue;
            boolean has = false;
            for (String[] e : quickCmds) {
                if (e[0].equals(d[0]) && (e[1].equals(d[1]) || e[2].trim().equals(d[2]))) {
                    has = true;
                    break;
                }
            }
            if (!has) {
                quickCmds.add(new String[]{d[0], d[1], d[2], "0"});
                added = true;
            }
        }
        if (added) saveQuick();
        sp.edit().putInt("qcSeedVer", QC_SEED_VER).apply();
    }

    private void saveQuick() {
        StringBuilder b = new StringBuilder();
        for (String[] e : quickCmds) {
            if (b.length() > 0) b.append("\n");
            e[2] = joinQuickLines(e[2]);   // 记录是按行存的，命令里不能留裸换行
            e[1] = e[1] == null ? "" : e[1].replace("\n", " ").replace("\r", " ");
            b.append(e[0]).append(QC_VER).append(e[1]).append(QC_SEP).append(e[2])
                    .append(QC_SEP).append(e.length > 3 && "1".equals(e[3]) ? "1" : "0");
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putString("qc", b.toString()).apply();
    }

    private TextView sheetHint(LinearLayout list, String text) {
        TextView t = label(text, 10.5f, p.hint, false);
        t.setPadding(dp(16), dp(2), dp(16), dp(8));
        list.addView(t);
        return t;
    }

    private LinearLayout quickTile(String icon, String title, View.OnClickListener act) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(Ui.tap(this, p, p.accentSoft, 13));
        tile.setClickable(true);
        tile.setOnClickListener(act);
        tile.addView(new IconView(this, icon, p.accent),
                new LinearLayout.LayoutParams(dp(16), dp(16)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(8);
        tile.addView(label(title, 12.5f, p.accent, true), tlp);
        return tile;
    }

    /** 点闪电：上次停在哪个厂商就直接进哪儿，没记录（或被删了）才给厂商面板 */
    /** 需要临时收起输入法时用（快捷命令面板已经改成不改键盘，不再调用） */
    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null && capture != null) {
                im.hideSoftInputFromWindow(capture.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
        }
    }

    private void openQuick() {
        // 从工具栏进来（不是面板内部跳转）：清掉上一轮「已发送」的蓝色标记
        qcSent.clear();
        String last = getSharedPreferences("bleterm", MODE_PRIVATE).getString("qcLast", "");
        if (last != null && last.length() > 0 && qcVendorsAll().contains(last)) {
            showQuickList(last);
            return;
        }
        showQuickSheet();
    }

    private void showQuickSheet() {
        // 面板本来没开着，说明是这次重新打开：清掉上一轮「已发送」的标记
        if (sheetView == null) qcSent.clear();
        qcPickMode = false;      // 回到首页就别再挂着多选
        qcPick.clear();
        sheetGlass = false;
        sheetBottom = true;
        loadQuick();
        // 标题右边：这两个才是全局的——导出的包含全部厂商，导入的也落到各自厂商下面
        LinearLayout headOps = new LinearLayout(this);
        headOps.setOrientation(LinearLayout.HORIZONTAL);
        headOps.setGravity(Gravity.CENTER_VERTICAL);

        TextView headImport = qcPill("导入", false);
        headImport.setPadding(dp(10), 0, dp(10), 0);
        headImport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQuickImport(null);
            }
        });
        headOps.addView(headImport, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        TextView headExport = qcPill("导出全部", true);
        headExport.setPadding(dp(10), 0, dp(10), 0);
        headExport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQuickExport(null, null, null);
            }
        });
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        hlp.leftMargin = dp(6);
        headOps.addView(headExport, hlp);
        sheetHeadExtra = headOps;
        LinearLayout list = openSheet("快捷命令");

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout copyTile = quickTile("copy", "复制文字", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        enterSelectMode();
                    }
                }, 120);
            }
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        c1.rightMargin = dp(8);
        acts.addView(copyTile, c1);

        LinearLayout pasteTile = quickTile("paste", "粘贴发送", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 不关面板：粘完还留在这里，方便接着点别的命令
                pasteSendHere();
            }
        });
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        c2.rightMargin = dp(8);
        acts.addView(pasteTile, c2);

        LinearLayout loginTile = quickTile("tag", "账号密码", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLoginQuick();
            }
        });
        acts.addView(loginTile, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        alp.leftMargin = dp(10);
        alp.rightMargin = dp(10);
        alp.topMargin = dp(4);
        list.addView(acts, alp);

        TextView sec = label("按厂商分组", 10, p.hint, true);
        sec.setLetterSpacing(0.06f);
        sec.setPadding(dp(16), dp(14), dp(16), dp(6));
        list.addView(sec);

        List<String> vendors = qcVendorsAll();
        // 厂商格子和命令格子用同一套网格：点=进去、双击=菜单、长按=拖动换顺序
        final QcGrid vgrid = new QcGrid(this);
        for (String v : vendors) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(Ui.tap(this, p, fieldBg(), 12, p.stroke));
            cell.setTag(new String[]{v});

            TextView nm = label(v, 11, p.text, true);
            nm.setGravity(Gravity.CENTER);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            nm.setPadding(dp(4), 0, dp(4), 0);
            cell.addView(nm, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            int c = qcCount(v);
            TextView cnt = label(c == 0 ? "空" : c + " 条", 8.5f, c == 0 ? p.hint : p.sub, false);
            cnt.setGravity(Gravity.CENTER);
            cnt.setPadding(0, dp(2), 0, 0);
            cell.addView(cnt, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            vgrid.addView(cell);
        }

        LinearLayout add = new LinearLayout(this);
        add.setOrientation(LinearLayout.VERTICAL);
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.tap(this, p, p.accentSoft, 12));
        TextView ap = label("＋", 13, p.accent, true);
        ap.setGravity(Gravity.CENTER);
        add.addView(ap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView at = label("添加厂商", 8.5f, p.accent, false);
        at.setGravity(Gravity.CENTER);
        at.setPadding(0, dp(2), 0, 0);
        add.addView(at, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        add.setTag(null);          // 这一格不能拖
        vgrid.addView(add);

        vgrid.cb = new QcGridListener() {
            @Override
            public void onTap(String[] e) {
                if (e == null) {
                    showVendorEdit(true, null);
                    return;
                }
                showQuickList(e[0]);
            }

            @Override
            public void onDouble(String[] e) {
                if (e == null) return;
                showVendorMenu(e[0]);
            }

            @Override
            public void onDropped(String[][] order) {
                commitVendorOrder(order);
            }
        };
        LinearLayout.LayoutParams vgp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vgp.leftMargin = dp(10);
        vgp.rightMargin = dp(10);
        vgp.topMargin = dp(6);
        list.addView(vgrid, vgp);

        sheetHint(list, "点一下进厂商挑命令；双击厂商可改名 / 删除，长按拖动换顺序");
        tail(list);
    }

    /** 快捷命令里的「账号密码」：存一对用户名/密码，登录设备时一键发出去 */
    // ───────────────────────── 账号密码（可存多套） ─────────────────────────
    private List<String[]> loadLogins() {
        SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        List<String[]> out = new ArrayList<String[]>();
        for (String line : sp.getString("qpl", "").split("\n")) {
            if (line.length() == 0) continue;
            String[] f = line.split("\u0001", -1);
            if (f.length < 2) continue;
            out.add(new String[]{f[0], f[1], f.length > 2 ? f[2] : ""});
        }
        if (out.isEmpty()) {
            String u = sp.getString("qp_user", "");
            String w = sp.getString("qp_pass", "");
            if (u.length() > 0 || w.length() > 0) {
                out.add(new String[]{u.length() > 0 ? u : "默认", u, w});
            }
        }
        return out;
    }

    private void saveLogins(List<String[]> ls) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : ls) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\u0001').append(e[1]).append('\u0001').append(e[2]);
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putString("qpl", sb.toString()).apply();
    }

    private String selLogin() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getString("qpsel", "");
    }

    private void selLogin(String name) {
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("qpsel", name == null ? "" : name).apply();
    }

    private boolean nameTaken(List<String[]> ls, String n, String except) {
        for (String[] e : ls) {
            if (e[0].equals(n) && !e[0].equals(except)) return true;
        }
        return false;
    }

    /** 把输入框里的这套存下来：有当前选中就更新它，否则新建一条 */
    private String persistLogin(String u, String w) {
        List<String[]> ls = loadLogins();
        int hit = -1;
        String now = selLogin();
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
        saveLogins(ls);
        selLogin(ls.get(hit)[0]);
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("qp_user", u).putString("qp_pass", w).apply();
        return ls.get(hit)[0];
    }

    private void loginRowInto(LinearLayout box, final String[] e, final boolean cur,
                              final EditText user, final EditText pass, final Runnable[] render) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackground(Ui.tap(this, p, cur ? p.accentSoft : 0, 12));

        row.addView(new IconView(this, cur ? "check" : "tag", cur ? p.accent : p.sub),
                new LinearLayout.LayoutParams(dp(17), dp(17)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(4), 0, dp(4));
        col.addView(label(e[0], 13, p.text, cur));
        String sub2 = (e[1].length() > 0 ? e[1] : "未填用户名")
                + (e[2].length() > 0 ? " · 已存密码" : " · 无密码");
        col.addView(label(sub2, 10.5f, cur ? p.accent : p.hint, false));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(10);
        row.addView(col, clp);

        if (cur) {
            TextView pill = label("当前", 10, p.accent, true);
            pill.setPadding(dp(8), dp(3), dp(8), dp(3));
            pill.setBackground(Ui.box(this, p.card, 9, p.stroke));
            row.addView(pill);
        }

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                user.setText(e[1]);
                pass.setText(e[2]);
                user.setSelection(user.getText().length());
                selLogin(e[0]);
                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                        .putString("qp_user", e[1]).putString("qp_pass", e[2]).apply();
                render[0].run();
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showLoginSlotMenu(e[0]);
                return true;
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        rlp.topMargin = dp(2);
        box.addView(row, rlp);
    }

    private void showLoginQuick() {
        sheetGlass = false;
        sheetBottom = true;
        sheetFit = true;      // 高度按内容来，最多撑到键盘那条
        final SharedPreferences sp = getSharedPreferences("bleterm", MODE_PRIVATE);
        LinearLayout list = openSheet("账号密码");
        // 叉掉 / 点遮罩：回到快捷命令面板，而不是直接把面板关掉
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showQuickSheet();
            }
        };
        sheetHint(list, "点一下切换 · 长按改名或删除 · 只存本机");

        String now = selLogin();
        String iu = "", iw = "";
        List<String[]> all = loadLogins();
        for (String[] e : all) {
            if (e[0].equals(now)) { iu = e[1]; iw = e[2]; }
        }
        if (iu.length() == 0 && iw.length() == 0) {
            iu = sp.getString("qp_user", "");
            iw = sp.getString("qp_pass", "");
        }

        final EditText user = field("用户名", iu);
        final EditText pass = field("密码", iw);
        // 串口这边密码最后也是明文发出去的，默认就显示出来，方便对着设备核对
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        user.setPadding(dp(12), dp(8), dp(12), dp(8));
        pass.setPadding(dp(12), dp(8), dp(12), dp(8));

        // 已存账号：一行 4 个方块，最后一个是「存新的一份」
        final LinearLayout gridHost = new LinearLayout(this);
        gridHost.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override
            public void run() {
                gridHost.removeAllViews();
                String cur = selLogin();
                List<String[]> ls = new ArrayList<String[]>(loadLogins());
                ls.add(null);   // 末尾的「存新的一份」
                LinearLayout row = null;
                for (int i = 0; i < ls.size(); i++) {
                    final String[] e = ls.get(i);
                    if (i % 4 == 0) {
                        row = new LinearLayout(TerminalActivity.this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
                        rlp.leftMargin = dp(12);
                        rlp.rightMargin = dp(12);
                        rlp.topMargin = dp(6);
                        gridHost.addView(row, rlp);
                    }
                    View cell;
                    if (e == null) {
                        LinearLayout add = new LinearLayout(TerminalActivity.this);
                        add.setOrientation(LinearLayout.VERTICAL);
                        add.setGravity(Gravity.CENTER);
                        add.setBackground(Ui.tap(TerminalActivity.this, p, p.accentSoft, 12));
                        add.setClickable(true);
                        add.addView(new IconView(TerminalActivity.this, "plus", p.accent),
                                new LinearLayout.LayoutParams(dp(13), dp(13)));
                        TextView at = label("存新的一份", 8.5f, p.accent, true);
                        at.setGravity(Gravity.CENTER);
                        at.setPadding(0, dp(3), 0, 0);
                        add.addView(at, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                        add.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                showLoginSlotEdit(true, null, user.getText().toString().trim(),
                                        pass.getText().toString());
                            }
                        });
                        cell = add;
                    } else {
                        final boolean on = e[0].equals(cur);
                        LinearLayout box = new LinearLayout(TerminalActivity.this);
                        box.setOrientation(LinearLayout.VERTICAL);
                        box.setGravity(Gravity.CENTER);
                        box.setPadding(dp(4), 0, dp(4), 0);
                        box.setBackground(Ui.tap(TerminalActivity.this, p,
                                on ? p.accentSoft : fieldBg(), 12, p.stroke));
                        TextView nm = label(e[0], 11, on ? p.accent : p.text, true);
                        nm.setGravity(Gravity.CENTER);
                        nm.setSingleLine(true);
                        nm.setEllipsize(TextUtils.TruncateAt.END);
                        box.addView(nm, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                        TextView sb = label(e[1].length() > 0 ? e[1] : "未填用户名", 8.5f, p.hint, false);
                        sb.setGravity(Gravity.CENTER);
                        sb.setSingleLine(true);
                        sb.setEllipsize(TextUtils.TruncateAt.END);
                        sb.setPadding(0, dp(2), 0, 0);
                        box.addView(sb, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                        box.setClickable(true);
                        box.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                user.setText(e[1]);
                                pass.setText(e[2]);
                                user.setSelection(user.getText().length());
                                selLogin(e[0]);
                                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                                        .putString("qp_user", e[1]).putString("qp_pass", e[2]).apply();
                                render[0].run();
                            }
                        });
                        box.setOnLongClickListener(new View.OnLongClickListener() {
                            @Override
                            public boolean onLongClick(View v) {
                                showLoginSlotMenu(e[0]);
                                return true;
                            }
                        });
                        cell = box;
                    }
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (i % 4 != 3) clp.rightMargin = dp(6);
                    row.addView(cell, clp);
                }
                // 最后一行补空位，保证每格一样宽
                if (row != null && ls.size() % 4 != 0) {
                    for (int k = ls.size() % 4; k < 4; k++) {
                        View gap = new View(TerminalActivity.this);
                        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                        if (k != 3) glp.rightMargin = dp(6);
                        row.addView(gap, glp);
                    }
                }
            }
        };
        render[0].run();
        LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp2.bottomMargin = dp(2);
        list.addView(gridHost, glp2);

        // 用户名 / 密码：并排两列，一屏放得下
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.leftMargin = dp(12);
        flp.rightMargin = dp(12);
        flp.topMargin = dp(8);
        list.addView(fields, flp);

        fields.addView(user, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        plp.leftMargin = dp(8);
        fields.addView(pass, plp);

        // 显示 / 隐藏密码（默认显示，点一下遮蔽）
        final boolean[] shown = {true};
        final TextView eye = label("隐藏密码", 10.5f, p.accent, true);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = dp(16);
        elp.topMargin = dp(8);
        list.addView(eye, elp);
        eye.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shown[0] = !shown[0];
                pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | (shown[0] ? android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                                    : android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD));
                pass.setSelection(pass.getText().length());
                eye.setText(shown[0] ? "隐藏密码" : "显示密码");
            }
        });

        // 三个按钮挤在一行
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        rlp.leftMargin = dp(12);
        rlp.rightMargin = dp(12);
        rlp.topMargin = dp(8);
        list.addView(row, rlp);

        TextView onlyUser = new TextView(this);
        onlyUser.setText("只发账号");
        onlyUser.setTextSize(12.5f);
        onlyUser.setTypeface(Typeface.DEFAULT_BOLD);
        onlyUser.setGravity(Gravity.CENTER);
        onlyUser.setTextColor(p.text);
        onlyUser.setBackground(Ui.tap(this, p, p.field, 12));
        onlyUser.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String u = user.getText().toString().trim();
                if (u.length() == 0) {
                    toast("先填用户名");
                    return;
                }
                persistLogin(u, pass.getText().toString());
                dismissSheet();
                typeText(u);
                doEnter();
                focusInput();
            }
        });
        row.addView(onlyUser, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView onlyPass = new TextView(this);
        onlyPass.setText("只发密码");
        onlyPass.setTextSize(12.5f);
        onlyPass.setTypeface(Typeface.DEFAULT_BOLD);
        onlyPass.setGravity(Gravity.CENTER);
        onlyPass.setTextColor(p.text);
        onlyPass.setBackground(Ui.tap(this, p, p.field, 12));
        onlyPass.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String w = pass.getText().toString();
                if (w.length() == 0) {
                    toast("先填密码");
                    return;
                }
                persistLogin(user.getText().toString().trim(), w);
                dismissSheet();
                typeText(w);
                doEnter();
                focusInput();
            }
        });
        LinearLayout.LayoutParams opp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        opp.leftMargin = dp(8);
        row.addView(onlyPass, opp);

        TextView both = new TextView(this);
        both.setText("一起发");
        both.setTextSize(12.5f);
        both.setTextColor(p.onAccent);
        both.setTypeface(Typeface.DEFAULT_BOLD);
        both.setGravity(Gravity.CENTER);
        both.setBackground(Ui.tap(this, p, p.accent, 12));
        both.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String u = user.getText().toString().trim();
                final String w = pass.getText().toString();
                if (u.length() == 0 || w.length() == 0) {
                    toast("用户名和密码都要填");
                    return;
                }
                persistLogin(u, w);
                dismissSheet();
                typeText(u);
                doEnter();
                // 设备要先把账号吃掉才弹 Password:，隔一会儿再发密码
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        typeText(w);
                        doEnter();
                        focusInput();
                    }
                }, 600);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1.35f);
        blp.leftMargin = dp(8);
        row.addView(both, blp);

        tail(list);
    }

    /** 长按已存账号：切换 / 改名 / 删除 */
    private void showLoginSlotMenu(final String name) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        LinearLayout list = openSheet(name);
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showLoginQuick();
            }
        };
        final int n = loadLogins().size();
        sheetHint(list, "这套账号存在本机，总共 " + n + " 套，随时可以切回来用");
        sheetRow(list, "check", "切到这一套", null, true, new Runnable() {
            @Override
            public void run() {
                List<String[]> ls = loadLogins();
                for (String[] e : ls) {
                    if (!e[0].equals(name)) continue;
                    selLogin(name);
                    getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                            .putString("qp_user", e[1]).putString("qp_pass", e[2]).apply();
                    break;
                }
                showLoginQuick();
            }
        });
        sheetRow(list, "pencil", "重命名这一套", null, true, new Runnable() {
            @Override
            public void run() {
                showLoginSlotEdit(false, name, null, null);
            }
        });
        sheetRow(list, "trash", "删除这一套", null, false, new Runnable() {
            @Override
            public void run() {
                showLoginSlotDelete(name);
            }
        });
        tail(list);
    }

    /** 新建一份 / 重命名 */
    private void showLoginSlotEdit(final boolean isNew, final String older,
                                   final String u, final String w) {
        sheetGlass = false;
        sheetBottom = true;   // 和账号面板一样贴近底部、占键盘那块
        sheetFit = true;
        LinearLayout list = openSheet(isNew ? "存为新的一份" : "重命名账号");
        // 叉掉 / 点遮罩：回到账号密码面板
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showLoginQuick();
            }
        };
        sheetHint(list, isNew ? "起个名字好认，比如「核心交换机」「办公区 AP」；用户名和密码取上面填的内容"
                : "只改名字，用户名和密码不变");

        final EditText name = field("名称", isNew ? (u != null && u.length() > 0 ? u : "") : older);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(12);
        nlp.rightMargin = dp(12);
        list.addView(name, nlp);

        if (isNew && u != null && u.length() > 0) {
            TextView preview = label("用户名：" + u + "　密码：" + (w != null && w.length() > 0 ? "已填" : "空"),
                    10.5f, p.hint, false);
            preview.setPadding(dp(16), dp(8), dp(16), 0);
            list.addView(preview);
        }

        TextView save = new TextView(this);
        save.setText(isNew ? "存下来" : "保存");
        save.setTextSize(13.5f);
        save.setTextColor(p.onAccent);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.tap(this, p, p.accent, 13));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = name.getText().toString().trim().replace("\n", " ");
                if (n.length() == 0) {
                    toast("名称不能为空");
                    return;
                }
                if (n.length() > 16) n = n.substring(0, 16);
                List<String[]> ls = loadLogins();
                if (nameTaken(ls, n, isNew ? null : older)) {
                    toast("已经有「" + n + "」了");
                    return;
                }
                if (isNew) {
                    ls.add(new String[]{n, u == null ? "" : u, w == null ? "" : w});
                    saveLogins(ls);
                    selLogin(n);
                    sheetDismissTo = null;
                    dismissSheet();
                    showLoginQuick();
                    toast("已存为「" + n + "」");
                } else {
                    for (String[] e : ls) if (e[0].equals(older)) e[0] = n;
                    saveLogins(ls);
                    if (older.equals(selLogin())) selLogin(n);
                    sheetDismissTo = null;
                    dismissSheet();
                    showLoginQuick();
                    toast("已改名为「" + n + "」");
                }
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        slp.leftMargin = dp(12);
        slp.rightMargin = dp(12);
        slp.topMargin = dp(12);
        list.addView(save, slp);
        tail(list);
    }

    private void showLoginSlotDelete(final String name) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        LinearLayout list = openSheet("删除账号");
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showLoginQuick();
            }
        };
        sheetHint(list, "「" + name + "」这套用户名和密码会从本机删掉，其他几套不受影响；"
                + "删掉后终端里已经发出去的内容不会变");
        TextView del = new TextView(this);
        del.setText("删除「" + name + "」");
        del.setTextSize(13);
        del.setTypeface(Typeface.DEFAULT_BOLD);
        del.setGravity(Gravity.CENTER);
        del.setTextColor(0xFFFFFFFF);
        del.setBackground(Ui.tap(this, p, p.danger, 13));
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<String[]> ls = loadLogins();
                List<String[]> keep = new ArrayList<String[]>();
                for (String[] e : ls) if (!e[0].equals(name)) keep.add(e);
                saveLogins(keep);
                if (name.equals(selLogin())) selLogin(keep.isEmpty() ? "" : keep.get(0)[0]);
                sheetDismissTo = null;
                dismissSheet();
                showLoginQuick();
                toast("已删除「" + name + "」");
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        dlp.leftMargin = dp(12);
        dlp.rightMargin = dp(12);
        dlp.topMargin = dp(10);
        list.addView(del, dlp);
        tail(list);
    }

    private void pasteSend() {
        String clip = clipText();
        if (clip.length() == 0) {
            toast("剪贴板是空的");
            return;
        }
        typeText(clip);
        focusInput();
        toast("已粘贴并发送");
    }

    /** 快捷面板里的「粘贴发送」：发完面板原地不动，不弹回键盘 */
    private void pasteSendHere() {
        String clip = clipText();
        if (clip.length() == 0) {
            toast("剪贴板是空的");
            return;
        }
        typeText(clip);
        toast("已粘贴并发送");
    }

    /** 某厂商下的命令列表 */
    /** 点命令时是否自动补一个回车 */
    private boolean qcSendEnter() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean("qcEnter", true);
    }

    /** 标题右边的小胶囊：带不带回车，点一下就切 */
    private View qcEnterChip() {
        final TextView chip = new TextView(this);
        chip.setGravity(Gravity.CENTER);
        chip.setTextSize(9.5f);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setSingleLine(true);
        chip.setPadding(dp(9), 0, dp(9), 0);
        chip.setClickable(true);
        final Runnable paint = new Runnable() {
            @Override
            public void run() {
                boolean on = qcSendEnter();
                chip.setText(on ? "发送命令后自动回车" : "发送命令后不回车");
                chip.setTextColor(on ? p.accent : p.sub);
                chip.setBackground(Ui.tap(TerminalActivity.this, p,
                        on ? p.accentSoft : p.field, 15, p.line));
            }
        };
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !qcSendEnter();
                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                        .putBoolean("qcEnter", next).apply();
                paint.run();
                toast(next ? "点命令后会自动回车" : "点命令只发命令本身，不自动回车");
            }
        });
        paint.run();
        return chip;
    }

    private void showQuickList(final String vendor) {
        sheetGlass = false;
        sheetBottom = true;
        loadQuick();
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString("qcLast", vendor == null ? "" : vendor).apply();
        sheetHeadExtra = qcEnterChip();   // 标题右边：点命令带不带回车
        LinearLayout list = openSheet(vendor, new Runnable() {
            @Override
            public void run() {
                showQuickSheet();
            }
        });

        // 搜索栏去掉，新建按钮挪到网格最后一个格子
        if (qcPickMode) {
            TextView tip = label("多选合并：点命令选中 / 再点取消，选两条以上点下面「合并」", 10, p.accent, false);
            tip.setPadding(dp(16), dp(8), dp(16), 0);
            list.addView(tip);
        } else if (qcCount(vendor) >= 2) {
            TextView tip = label("点一下发送 · 长按拖动排序 · 双击改名", 10, p.hint, false);
            tip.setPadding(dp(16), dp(8), dp(16), 0);
            list.addView(tip);
        }

        final LinearLayout rowsHost = new LinearLayout(this);
        rowsHost.setOrientation(LinearLayout.VERTICAL);
        list.addView(rowsHost);

        renderQuickRows(rowsHost, vendor, "");

        if (qcPickMode) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            TextView cancel = qcPill("取消", false);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    exitPickMode(vendor);
                }
            });
            qcMergeBtn = qcPill("合并", true);
            qcMergeBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mergePicked(vendor);
                }
            });
            bar.addView(cancel, new LinearLayout.LayoutParams(0, dp(40), 1f));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            mlp.leftMargin = dp(8);
            bar.addView(qcMergeBtn, mlp);
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp2.leftMargin = dp(12);
            blp2.rightMargin = dp(12);
            blp2.topMargin = dp(10);
            if (sheetPanel != null) sheetPanel.addView(bar, blp2);
            else list.addView(bar, blp2);
            updatePickBar();
            tail(list);
            return;
        }

        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        // 这里是「本厂商」的范围，全部命令要去上一层的快捷命令首页导出
        TextView expAll = qcPill("导出本厂商", true);
        expAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQuickExport(null, vendor, vendor);
            }
        });
        TextView imp = qcPill("导入命令", false);
        imp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQuickImport(vendor);
            }
        });
        TextView pick = qcPill("多选合并", false);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (qcCount(vendor) < 2) {
                    toast("这个厂商下至少要有两条命令才能合并");
                    return;
                }
                qcPickMode = true;
                qcPick.clear();
                showQuickList(vendor);
            }
        });
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        plp2.rightMargin = dp(8);
        ops.addView(pick, plp2);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        olp.rightMargin = dp(8);
        ops.addView(expAll, olp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        ops.addView(imp, ilp);
        LinearLayout.LayoutParams opslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opslp.leftMargin = dp(12);
        opslp.rightMargin = dp(12);
        opslp.topMargin = dp(10);
        list.addView(ops, opslp);

        tail(list);
    }

    /** 「导出/导入」用的小胶囊按钮 */
    private TextView qcPill(String text, boolean accent) {
        TextView t = label(text, 11.5f, accent ? p.accent : p.sub, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.tap(this, p, accent ? p.accentSoft : p.field, 11));
        return t;
    }

    private void renderQuickRows(LinearLayout host, String vendor, String query) {
        host.removeAllViews();
        QcGrid grid = new QcGrid(this);
        int shown = 0;
        for (int i = 0; i < quickCmds.size(); i++) {
            final String[] e = quickCmds.get(i);
            if (!e[0].equals(vendor)) continue;
            String title = e[1].length() == 0 ? qcFirstLine(e[2]) : e[1];
            if (query.length() > 0
                    && !title.toLowerCase().contains(query)
                    && !e[2].toLowerCase().contains(query)) continue;
            grid.addView(qcCell(e));
            shown++;
        }
        if (shown == 0) {
            boolean searching = query.length() > 0;
            host.addView(emptyState("bolt",
                    searching ? "没搜到匹配的命令" : vendor + " 还没有命令",
                    searching ? "换个关键词试试" : "下面直接建一条，或长按厂商名也能添加"));
            if (!searching && !qcPickMode) {
                TextView mk = new TextView(this);
                mk.setText("＋ 新建一条命令");
                mk.setTextSize(12.5f);
                mk.setTypeface(Typeface.DEFAULT_BOLD);
                mk.setGravity(Gravity.CENTER);
                mk.setTextColor(p.onAccent);
                mk.setBackground(Ui.tap(this, p, p.accent, 12));
                mk.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        qcVendor = vendor;
                        editQuick(-1);
                    }
                });
                LinearLayout.LayoutParams mkp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
                mkp.leftMargin = dp(16);
                mkp.rightMargin = dp(16);
                mkp.topMargin = dp(2);
                host.addView(mk, mkp);
            }
            return;
        }
        // 最后一个格子：新建命令
        LinearLayout addCell = new LinearLayout(this);
        addCell.setOrientation(LinearLayout.VERTICAL);
        addCell.setGravity(Gravity.CENTER);
        addCell.setBackground(Ui.tap(this, p, p.accentSoft, 12));
        IconView ai = new IconView(this, "plus", p.accent);
        addCell.addView(ai, new LinearLayout.LayoutParams(dp(14), dp(14)));
        TextView at = label("新建", 9f, p.accent, true);
        at.setGravity(Gravity.CENTER);
        at.setPadding(0, dp(3), 0, 0);
        addCell.addView(at, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addCell.setTag(null);
        grid.addView(addCell);

        grid.pickMode = qcPickMode;
        grid.cb = new QcGridListener() {
            @Override
            public void onTap(String[] e) {
                if (qcPickMode) {
                    if (e == null) {
                        toast("「新建」这格不参与合并");
                        return;
                    }
                    if (qcPicked(e)) qcPick.remove(e);
                    else qcPick.add(e);
                    renderQuickRows(host, vendor, "");
                    updatePickBar();
                    return;
                }
                if (e == null) {
                    qcVendor = vendor;
                    editQuick(-1);
                    return;
                }
                if (quickNeedsConfirm(e)) {
                    qcConfirmSend(e, vendor);
                    return;
                }
                sendQuick(e[2]);
                qcSent.add(qcKey(e));
                renderQuickRows(host, vendor, "");
                toast("已发送：" + (e[1].length() == 0 ? qcFirstLine(e[2]) : e[1]));
            }

            @Override
            public void onDouble(String[] e) {
                if (qcPickMode) return;
                if (e == null) {
                    qcVendor = vendor;
                    editQuick(-1);
                    return;
                }
                int idx = quickIndexOf(e);
                if (idx >= 0) qcMenu(idx, vendor);
            }

            @Override
            public void onDropped(String[][] order) {
                commitQuickOrder(gridRef, vendor);
            }
        };
        gridRef = grid;
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.leftMargin = dp(10);
        gp.rightMargin = dp(10);
        gp.topMargin = dp(6);
        host.addView(grid, gp);
    }

    private QcGrid gridRef;

    /** 厂商页的「多选合并」：选中了哪几条（按对象记，重画也不会丢） */
    private final java.util.Set<String[]> qcPick = java.util.Collections
            .newSetFromMap(new java.util.IdentityHashMap<String[], Boolean>());
    private boolean qcPickMode;
    private TextView qcMergeBtn;

    private boolean qcPicked(String[] e) {
        return e != null && qcPick.contains(e);
    }

    private void exitPickMode(String vendor) {
        qcPickMode = false;
        qcPick.clear();
        showQuickList(vendor);
    }

    /** 底部「合并（N）」按钮上的数字跟着选中数走 */
    private void updatePickBar() {
        if (qcMergeBtn == null) return;
        int n = qcPick.size();
        qcMergeBtn.setText(n > 0 ? "合并（" + n + "）" : "合并");
        qcMergeBtn.setTextColor(n >= 2 ? p.accent : p.hint);   // 选够两条才是可以点的样子
    }

    /**
     * 把选中的几条并成一条新命令：命令按列表顺序一条条接起来（相邻重复的行只留一次），
     * 名称取第一条加上「＋N条」，新命令排在最后，原来的几条原样保留。
     */
    private void mergePicked(final String vendor) {
        final List<String[]> picked = new ArrayList<String[]>();
        for (int i = 0; i < quickCmds.size(); i++) {
            String[] e = quickCmds.get(i);
            if (qcPicked(e)) picked.add(e);
        }
        if (picked.size() < 2) {
            toast("至少选两条再合并");
            return;
        }
        sheetConfirm("把选中的 " + picked.size() + " 条合并成一条新命令？命令内容按顺序接起来，"
                + "原来那 " + picked.size() + " 条都保留，新命令排在列表最后。",
                "合并", new Runnable() {
                    @Override
                    public void run() {
                        doMerge(picked, vendor);
                    }
                });
    }

    private void doMerge(List<String[]> picked, String vendor) {
        StringBuilder body = new StringBuilder();
        String last = "";
        boolean anyAsk = false;
        for (String[] e : picked) {
            if (e.length > 3 && "1".equals(e[3])) anyAsk = true;
            for (String line : e[2].split(String.valueOf(QC_MULTI))) {
                String t = line.trim();
                if (t.length() == 0) continue;
                if (t.equals(last)) continue;      // 相邻重复的行（比如都先 system-view）只留一次
                if (body.length() > 0) body.append(QC_MULTI);
                body.append(t);
                last = t;
            }
        }
        if (body.length() == 0) {
            toast("选中的命令都是空的");
            return;
        }
        String bodyText = body.toString();
        String name = picked.get(0)[1].trim();
        if (name.length() > 0) {
            String head = name.length() > 8 ? name.substring(0, 8) : name;
            name = head + "＋" + (picked.size() - 1) + "条";
        }
        // 有一条要确认就整体要确认；都不要的话再按内容猜一遍
        String flag = anyAsk ? "1" : qcSuggestConfirm(bodyText);
        quickCmds.add(quickCmds.size(), new String[]{vendor, name, bodyText, flag});   // 只新增，原来的都留着
        saveQuick();
        qcPickMode = false;
        qcPick.clear();
        showQuickList(vendor);
        toast("已合并成一条新命令，原来的 " + picked.size() + " 条都还在");
    }

    /** 本次打开面板里发过的命令（按 厂商+命令内容 记），关掉面板就清空 */
    private final java.util.Set<String> qcSent = new java.util.HashSet<String>();

    private String qcKey(String[] e) {
        return e == null ? "" : e[0] + QC_VER + e[2];
    }

    private int quickIndexOf(String[] e) {
        for (int i = 0; i < quickCmds.size(); i++) {
            if (quickCmds.get(i) == e) return i;
        }
        for (int i = 0; i < quickCmds.size(); i++) {
            if (java.util.Arrays.equals(quickCmds.get(i), e)) return i;
        }
        return -1;
    }

    /** 网格里的一个方框：一行 4 个；点=发送、长按=拖动排序、双击=菜单（手势由 QcGrid 统一处理） */
    private View qcCell(final String[] e) {
        String titleText = e[1].length() == 0 ? qcFirstLine(e[2]) : e[1];
        boolean same = e[2].trim().equalsIgnoreCase(titleText.trim());

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(2), dp(3), dp(2), dp(3));
        cell.setBackground(Ui.tap(this, p, fieldBg(), 12));
        cell.setTag(e);

        boolean sent = qcSent.contains(qcKey(e));
        boolean picked = qcPickMode && qcPicked(e);
        if (picked) {
            cell.setBackground(Ui.box(this, p.accentSoft, 12, p.accent));
            titleText = "\u2713 " + titleText;
        }
        final String shownText = titleText;
        final TextView name = label(shownText, 10.5f,
                (picked || sent) ? p.accent : p.text, true);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        cell.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // 不换行：先缩字号，再放不下就省略号
        cell.post(new Runnable() {
            @Override
            public void run() {
                int avail = cell.getWidth() - dp(8);
                if (avail <= 0) return;
                float[] sizes = {11f, 10.5f, 10f, 9.5f, 9f, 8.5f, 8f};
                Paint pt = name.getPaint();
                float chosen = sizes[sizes.length - 1];
                for (float sz : sizes) {
                    pt.setTextSize(sz * getResources().getDisplayMetrics().scaledDensity);
                    if (pt.measureText(shownText) <= avail) { chosen = sz; break; }
                }
                name.setTextSize(chosen);
                name.setEllipsize(TextUtils.TruncateAt.END);
            }
        });

        if (!same) {
            TextView cmd = label(e[2].replace(QC_MULTI, '\u23ce').replace('\n', '\u23ce'), 7.5f, p.hint, false);
            cmd.setTypeface(Typeface.MONOSPACE);
            cmd.setGravity(Gravity.CENTER);
            cmd.setSingleLine(true);
            cmd.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(2);
            cell.addView(cmd, clp);
        }

        cell.setClickable(false);
        return cell;
    }

    /** 同一厂商内往前/往后挪一位（网格没有手柄，靠菜单调顺序） */
    private void moveQuick(int idx, int delta) {
        if (idx < 0 || idx >= quickCmds.size()) return;
        String vendor = quickCmds.get(idx)[0];
        List<Integer> slots = new ArrayList<Integer>();
        for (int i = 0; i < quickCmds.size(); i++) {
            if (quickCmds.get(i)[0].equals(vendor)) slots.add(i);
        }
        int p = slots.indexOf(Integer.valueOf(idx));
        int q = p + delta;
        if (p < 0 || q < 0 || q >= slots.size()) {
            toast(delta < 0 ? "已经在最前面了" : "已经在最后面了");
            return;
        }
        int a = slots.get(p), b = slots.get(q);
        String[] tmp = quickCmds.get(a);
        quickCmds.set(a, quickCmds.get(b));
        quickCmds.set(b, tmp);
        saveQuick();
        showQuickList(vendor);
    }

    // ---------- 快捷命令网格（一行 4 个，可长按拖动排序、双击出菜单） ----------
    private interface QcGridListener {
        void onTap(String[] e);

        void onDouble(String[] e);

        void onDropped(String[][] order);
    }

    private class QcGrid extends ViewGroup {
        private static final int COLS = 4;   // 一行 4 个方框，名字放得下不缩字

        QcGridListener cb;
        /** 多选合并模式：长按不拖、双击不弹菜单，点一下就是选中 / 取消 */
        boolean pickMode;
        private final int gap = dp(6);
        private final int cellH = dp(52);
        private final Handler hd = new Handler(Looper.getMainLooper());
        private final java.util.IdentityHashMap<View, float[]> snap =
                new java.util.IdentityHashMap<View, float[]>();
        private final int[] loc = new int[2];

        private int cellW;
        private View dragChild;
        private boolean dragging;
        private float downX, downY, curX, curY;
        private int slotX0, slotY0;
        private int dragFrom = -1, hover = -1;
        private View dropView;
        private float[] dropVis;

        // 双击判定
        private View lastTapView;
        private long lastTapTime;
        private Runnable pendingTap;

        private final Runnable longPress = new Runnable() {
            @Override
            public void run() {
                if (pickMode) return;   // 多选时别把方框拖走
                beginDrag();
            }
        };

        QcGrid(Context c) {
            super(c);
            setClipChildren(false);
        }

        private final OnTouchListener cellTouch = new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        dragChild = v;
                        dragging = false;
                        downX = curX = ev.getRawX();
                        downY = curY = ev.getRawY();
                        slotX0 = v.getLeft();
                        slotY0 = v.getTop();
                        hd.removeCallbacks(longPress);
                        hd.postDelayed(longPress, 400);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        curX = ev.getRawX();
                        curY = ev.getRawY();
                        if (!dragging) {
                            if (Math.abs(curX - downX) > dp(8) || Math.abs(curY - downY) > dp(8)) {
                                hd.removeCallbacks(longPress);   // 在滑列表，不当成长按
                                v.setPressed(false);
                            }
                        } else {
                            moveDrag();
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        hd.removeCallbacks(longPress);
                        v.setPressed(false);
                        if (dragging) endDrag();
                        else tap(v);
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        hd.removeCallbacks(longPress);
                        v.setPressed(false);
                        if (dragging) endDrag();
                        break;
                    default:
                        break;
                }
                return true;
            }
        };

        @Override
        public void addView(View child) {
            super.addView(child);
            child.setOnTouchListener(cellTouch);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            cellW = (w - gap * (COLS - 1)) / COLS;
            int n = getChildCount();
            int rows = Math.max(1, (n + COLS - 1) / COLS);
            int h = rows * cellH + (rows - 1) * gap;
            for (int i = 0; i < n; i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int n = getChildCount();
            for (int i = 0; i < n; i++) {
                View c = getChildAt(i);
                int x = slotX(i), y = slotY(i);
                c.layout(x, y, x + cellW, y + cellH);
                if (dragging && c == dragChild) continue;
                if (c == dropView && dropVis != null) {
                    // 松手后从手指位置平滑滑回它自己的格子
                    c.setTranslationX(dropVis[0] - x);
                    c.setTranslationY(dropVis[1] - y);
                    c.animate().translationX(0f).translationY(0f).setDuration(180).start();
                    dropView = null;
                    dropVis = null;
                    continue;
                }
                float[] old = snap.get(c);
                if (old != null) {
                    float dx = old[0] - x, dy = old[1] - y;
                    if (dx != 0f || dy != 0f) {
                        c.setTranslationX(dx);
                        c.setTranslationY(dy);
                        c.animate().translationX(0f).translationY(0f)
                                .setDuration(190).start();
                    }
                } else if (c.getTranslationX() != 0f || c.getTranslationY() != 0f) {
                    // 拖动中让位的那几个：新槽位正好等于旧槽位+之前的位移，直接归零不会跳
                    c.setTranslationX(0f);
                    c.setTranslationY(0f);
                }
            }
            snap.clear();
        }

        private int slotX(int i) {
            return (i % COLS) * (cellW + gap);
        }

        private int slotY(int i) {
            return (i / COLS) * (cellH + gap);
        }

        private void snapshot() {
            snap.clear();
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                snap.put(c, new float[]{c.getLeft() + c.getTranslationX(),
                        c.getTop() + c.getTranslationY()});
            }
        }

        private void tap(View v) {
            if (pickMode) {          // 多选：一下就是选中，不用等双击判定
                if (cb != null) cb.onTap((String[]) v.getTag());
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (pendingTap != null && lastTapView == v && now - lastTapTime < 320) {
                hd.removeCallbacks(pendingTap);
                pendingTap = null;
                lastTapView = null;
                if (cb != null) cb.onDouble((String[]) v.getTag());
                return;
            }
            lastTapView = v;
            lastTapTime = now;
            pendingTap = new Runnable() {
                @Override
                public void run() {
                    pendingTap = null;
                    lastTapView = null;
                    if (cb != null) cb.onTap((String[]) v.getTag());
                }
            };
            hd.postDelayed(pendingTap, 260);
        }

        private void beginDrag() {
            if (dragChild == null || dragging) return;
            if (dragChild.getTag() == null) return;   // 「新建」格子不能拖
            dragging = true;
            View v = dragChild;
            v.setPressed(false);
            v.setScaleX(1.06f);
            v.setScaleY(1.06f);
            v.setAlpha(0.96f);
            if (Build.VERSION.SDK_INT >= 21) v.setTranslationZ(dp(12));
            dragFrom = indexOfChild(v);
            hover = dragFrom;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            requestDisallowInterceptTouchEvent(true);
            getLocationOnScreen(loc);
        }

        private void moveDrag() {
            if (dragChild == null) return;
            View v = dragChild;
            float dx = curX - downX, dy = curY - downY;
            int target = indexAt(slotX0 + dx + cellW / 2f, slotY0 + dy + cellH / 2f);
            if (target >= 0 && target != hover) {
                hover = target;
                shiftAround();     // 其他方框立刻让位，跟手
            }
            v.setTranslationX(dx);
            v.setTranslationY(dy);
        }

        /** 被拖的方框停在 hover 位置，中间的方框整体挪一格，实时跟手 */
        private void shiftAround() {
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c == dragChild || dragFrom < 0) continue;
                int pos = i;
                if (dragFrom < hover && i > dragFrom && i <= hover) pos = i - 1;
                else if (dragFrom > hover && i >= hover && i < dragFrom) pos = i + 1;
                float tx = slotX(pos) - slotX(i);
                float ty = slotY(pos) - slotY(i);
                c.animate().translationX(tx).translationY(ty).setDuration(130).start();
            }
        }

        private int indexAt(float x, float y) {
            if (cellW <= 0) return -1;
            int col = (int) Math.floor(x / (cellW + gap));
            int row = (int) Math.floor(y / (cellH + gap));
            if (col < 0) col = 0;
            if (col > COLS - 1) col = COLS - 1;
            if (row < 0) row = 0;
            int idx = row * COLS + col;
            int n = getChildCount() - 1;
            if (idx > n) idx = Math.max(0, n);
            while (idx > 0 && getChildAt(idx).getTag() == null) idx--;
            return idx;
        }

        private void endDrag() {
            View v = dragChild;
            int from = dragFrom, to = hover;
            dragging = false;
            dragChild = null;
            dragFrom = -1;
            hover = -1;
            requestDisallowInterceptTouchEvent(false);
            if (v != null) {
                if (Build.VERSION.SDK_INT >= 21) v.setTranslationZ(0f);
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).start();
                dropView = v;
                dropVis = new float[]{v.getLeft() + v.getTranslationX(),
                        v.getTop() + v.getTranslationY()};
                v.setTranslationX(0f);
                v.setTranslationY(0f);
                snap.clear();
                if (from >= 0 && to >= 0 && from != to) {
                    removeViewAt(from);
                    addView(v, to);
                }
                requestLayout();
            }
            if (cb != null) {
                java.util.List<String[]> ord = new java.util.ArrayList<String[]>();
                for (int i = 0; i < getChildCount(); i++) {
                    Object tag = getChildAt(i).getTag();
                    if (tag instanceof String[]) ord.add((String[]) tag);
                }
                cb.onDropped(ord.toArray(new String[ord.size()][]));
            }
        }
    }

    // ---------- 快捷命令拖动排序 ----------
    private View qcDragRow;

    private void startQuickDrag(View row) {
        qcDragRow = row;
        row.setAlpha(0.4f);
        try {
            row.startDragAndDrop(ClipData.newPlainText("qc", "qc"),
                    new View.DragShadowBuilder(row), null, 0);
        } catch (Throwable e) {
            row.setAlpha(1f);
            qcDragRow = null;
        }
    }

    /** 手指落在哪一行上（按行中线判断，避免来回抖） */
    private int quickDropIndex(LinearLayout host, float y) {
        for (int i = 0; i < host.getChildCount(); i++) {
            View c = host.getChildAt(i);
            if (y < c.getTop() + c.getHeight() / 2) return i;
        }
        return Math.max(0, host.getChildCount() - 1);
    }

    /** 把界面上的新顺序写回 quickCmds：只动这个厂商占的那几个位置，别的厂商不受影响 */
    private void commitQuickOrder(ViewGroup host, String vendor) {
        List<String[]> ordered = new ArrayList<String[]>();
        for (int i = 0; i < host.getChildCount(); i++) {
            Object tag = host.getChildAt(i).getTag();
            if (tag instanceof String[]) ordered.add((String[]) tag);
        }
        List<Integer> slots = new ArrayList<Integer>();
        for (int i = 0; i < quickCmds.size(); i++) {
            if (quickCmds.get(i)[0].equals(vendor)) slots.add(i);
        }
        if (slots.size() != ordered.size()) return;   // 搜索过滤时顺序对不上，别写
        boolean moved = false;
        for (int k = 0; k < slots.size(); k++) {
            String[] now = quickCmds.get(slots.get(k));
            String[] want = ordered.get(k);
            if (now != want) moved = true;
            quickCmds.set(slots.get(k), want);
        }
        if (moved) saveQuick();
    }

    /** 单条命令的更多操作 */
    private void qcMenu(final int idx, final String vendor) {
        sheetGlass = false;
        sheetCenter = true;
        if (idx < 0 || idx >= quickCmds.size()) return;
        final String[] e = quickCmds.get(idx);
        LinearLayout list = openSheet("这条命令", new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        });
        // 叉掉 / 点遮罩：回到快捷命令面板，而不是直接回终端
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        };
        sheetHint(list, (e[1].length() == 0 ? qcFirstLine(e[2]) : e[1]));

        LinearLayout g = sheetGroup(list, "");
        sheetRow(g, "bolt", "立即发送", null, true, new Runnable() {
            @Override
            public void run() {
                if (quickNeedsConfirm(e)) {
                    qcConfirmSend(e, vendor);
                } else {
                    sendQuick(e[2]);
                    qcSent.add(qcKey(e));
                    showQuickList(vendor);
                }
            }
        });
        sheetRow(g, "pencil", "编辑名称与命令", null, true, new Runnable() {
            @Override
            public void run() {
                editQuick(idx);
            }
        });
        final String title = e[1].length() == 0 ? qcFirstLine(e[2]) : e[1];
        sheetRow(g, "copy", "复制这条命令（放到最后）", null, true, new Runnable() {
            @Override
            public void run() {
                sheetConfirm("复制「" + title + "」这条命令，新的一条会排在本厂商列表的最后？原来的命令不会有任何改动。",
                        "复制", new Runnable() {
                            @Override
                            public void run() {
                                doCopyQuick(e, vendor);
                            }
                        });
            }
        });
        sheetRow(g, "pencil", "临时改参数发送", null, true, new Runnable() {
            @Override
            public void run() {
                showTempSend(idx, vendor);
            }
        });
        sheetRow(g, "swap", "移动到其他厂商", null, true, new Runnable() {
            @Override
            public void run() {
                showMoveSheet(idx, vendor);
            }
        });
        sheetRow(g, "share", "导出这条命令", null, true, new Runnable() {
            @Override
            public void run() {
                showQuickExport(e, null, vendor);
            }
        });
        sheetRow(g, "trash", "删除这条命令", null, false, new Runnable() {
            @Override
            public void run() {
                sheetConfirm("删除「" + title + "」这条命令？删掉以后只能靠导入备份找回来。",
                        "删除", new Runnable() {
                            @Override
                            public void run() {
                                int at = quickIndexOf(e);
                                if (at >= 0 && at < quickCmds.size()) quickCmds.remove(at);
                                saveQuick();
                                toast("已删除");
                                showQuickList(vendor);
                            }
                        });
            }
        });
        tail(list);
    }

    /** 复制一条命令到本厂商列表最后（原件不动） */
    private void doCopyQuick(String[] e, String vendor) {
        String nm = e[1].trim();
        String name = nm.length() == 0 ? "" : (nm.endsWith("副本") ? nm : nm + " 副本");
        String flag = e.length > 3 ? e[3] : "0";
        quickCmds.add(quickCmds.size(), new String[]{vendor, name, e[2], flag});
        saveQuick();
        showQuickList(vendor);
        toast("已复制一条，放到列表最后");
    }

    // ================= 快捷命令导出 / 导入 =================

    /** 把快捷命令导成 JSON：only 指定单条（null=不限），scopeVendor 限定厂商（null=全部厂商） */
    private String exportQuickJson(String[] only, String scopeVendor) {
        try {
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("app", "USBT Console");
            root.put("type", "quick-commands");
            root.put("version", 1);
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String[] e : quickCmds) {
                if (only != null && e != only) continue;
                if (scopeVendor != null && !e[0].equals(scopeVendor)) continue;
                org.json.JSONObject c = new org.json.JSONObject();
                c.put("vendor", e[0]);
                c.put("name", e[1]);
                org.json.JSONArray lines = new org.json.JSONArray();
                for (String line : e[2].split(String.valueOf(QC_MULTI))) {
                    String t = line.trim();
                    if (t.length() > 0) lines.put(t);
                }
                c.put("lines", lines);
                if (e.length > 3 && "1".equals(e[3])) c.put("confirm", true);
                arr.put(c);
            }
            root.put("commands", arr);
            return root.toString(2);
        } catch (Throwable e) {
            return "";
        }
    }

    /** 导入 JSON，返回新增条数；-1 表示格式不对 */
    private int importQuickJson(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() == 0) return -1;
        try {
            int a0 = t.indexOf('{');
            int b0 = t.lastIndexOf('}');
            if (a0 < 0 || b0 <= a0) return -1;
            org.json.JSONObject root = new org.json.JSONObject(t.substring(a0, b0 + 1));
            org.json.JSONArray arr;
            if (root.has("commands")) {
                arr = root.getJSONArray("commands");
            } else {
                arr = new org.json.JSONArray();
                arr.put(root);
            }
            int added = 0;
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject c = arr.optJSONObject(i);
                if (c == null) continue;
                String vendor = c.optString("vendor", "通用").trim();
                if (vendor.length() == 0) vendor = "通用";
                String name = c.optString("name", "").replace("\n", " ").trim();
                StringBuilder cmd = new StringBuilder();
                org.json.JSONArray ls = c.optJSONArray("lines");
                if (ls != null) {
                    for (int k = 0; k < ls.length(); k++) {
                        String line = ls.optString(k, "").trim();
                        if (line.length() == 0) continue;
                        if (cmd.length() > 0) cmd.append(QC_MULTI);
                        cmd.append(line);
                    }
                } else {
                    for (String line : c.optString("cmd", "").split("[\\r\\n]+")) {
                        String w = line.trim();
                        if (w.length() == 0) continue;
                        if (cmd.length() > 0) cmd.append(QC_MULTI);
                        cmd.append(w);
                    }
                }
                String body = cmd.toString();
                if (body.length() == 0) continue;
                boolean dup = false;
                for (String[] e : quickCmds) {
                    if (e[0].equals(vendor) && e[2].equals(body)) {
                        dup = true;
                        break;
                    }
                }
                if (dup) continue;
                String askImp = c.optBoolean("confirm", false) ? "1" : "0";
                quickCmds.add(new String[]{vendor, name, body, askImp});
                added++;
            }
            return added;
        } catch (Throwable e) {
            return -1;
        }
    }

    private void showQuickExport(final String[] only, final String scopeVendor, final String backVendor) {
        sheetGlass = false;
        sheetCenter = true;
        final String json = exportQuickJson(only, scopeVendor);
        final int count = json.length() == 0 ? 0 : json.split("\"vendor\"").length - 1;
        if (json.length() == 0 || (only == null && count == 0)) {
            toast(only != null ? "没有可导出的命令"
                    : (scopeVendor == null ? "还没有任何快捷命令"
                    : "「" + scopeVendor + "」下还没有命令"));
            return;
        }
        final String title = only != null ? "导出这条命令"
                : (scopeVendor == null ? "导出全部命令" : "导出「" + scopeVendor + "」的命令");
        Runnable back = new Runnable() {
            @Override
            public void run() {
                if (backVendor == null) showQuickSheet();
                else showQuickList(backVendor);
            }
        };
        LinearLayout list = openSheet(title, back);
        sheetDismissTo = back;
        sheetHint(list, "JSON 文本，共 " + count + " 条；复制或导出文件后，在另一台手机 / Mac 上「导入命令」即可");

        TextView body = new TextView(this);
        body.setText(json);
        body.setTextSize(9.5f);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(p.text);
        body.setTextIsSelectable(true);
        body.setBackground(Ui.box(this, p.field, 12, p.stroke));
        body.setPadding(dp(12), dp(10), dp(12), dp(10));

        ScrollView box = new ScrollView(this);
        box.setVerticalScrollBarEnabled(false);
        box.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(210));
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.topMargin = dp(6);
        list.addView(box, blp);

        final String plain = only == null ? "" : only[2].replace(QC_MULTI, '\n');
        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        TextView copy = qcPill("复制 JSON", !(only != null));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClip(json);
            }
        });
        TextView file = qcPill("导出文件 / 分享", false);
        file.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareQuickJson(json, only != null ? "快捷命令-单条"
                        : (scopeVendor == null ? "快捷命令-全部" : "快捷命令-" + scopeVendor));
            }
        });
        ops.addView(copy, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        flp.leftMargin = dp(8);
        ops.addView(file, flp);
        LinearLayout.LayoutParams opslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opslp.leftMargin = dp(12);
        opslp.rightMargin = dp(12);
        opslp.topMargin = dp(10);

        if (only == null) {
            list.addView(ops, opslp);
        } else {
            // 单条：最上面多一颗「只复制命令」，出来的是纯命令，一行一条，没有 JSON 那些字段
            TextView raw = new TextView(this);
            raw.setText("只复制命令");
            raw.setTextSize(12.5f);
            raw.setTypeface(Typeface.DEFAULT_BOLD);
            raw.setGravity(Gravity.CENTER);
            raw.setTextColor(p.onAccent);
            raw.setBackground(Ui.tap(this, p, p.accent, 12));
            raw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    copyToClip(plain);
                    toast(plain.length() == 0 ? "这条命令是空的" : "已复制 " + plain.split("\n").length + " 行命令");
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
            rlp.leftMargin = dp(12);
            rlp.rightMargin = dp(12);
            rlp.topMargin = dp(10);
            list.addView(raw, rlp);

            LinearLayout.LayoutParams opslp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            opslp2.leftMargin = dp(12);
            opslp2.rightMargin = dp(12);
            opslp2.topMargin = dp(8);
            list.addView(ops, opslp2);

            TextView note = label("「只复制命令」出来就是纯命令、一行一条，可以直接贴到聊天框或别的设备里；要连厂商 / 名称一起带走就用 JSON。",
                    9.5f, p.hint, false);
            note.setPadding(dp(14), dp(8), dp(14), 0);
            list.addView(note);
        }
        tail(list);
    }

    /** 落成 .json 文件再分享出去，对方存下来也能读 */
    private void shareQuickJson(String json, String title) {
        String name = com.doubao.bleterm.core.Exports.safeName(title) + "-" + json.length() + ".json";
        android.net.Uri uri = com.doubao.bleterm.core.Exports.saveTxt(this, name, json);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, name);
        if (uri != null) {
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.putExtra(Intent.EXTRA_TEXT, json);
        }
        try {
            startActivity(Intent.createChooser(i, uri != null ? "导出快捷命令" : "分享快捷命令"));
            if (uri != null) toast("已导出：" + com.doubao.bleterm.core.Exports.where(name));
        } catch (Throwable e) {
            toast("没有可分享的应用");
        }
    }

    private void showQuickImport(final String vendor) {
        sheetGlass = false;
        sheetCenter = true;
        Runnable back = new Runnable() {
            @Override
            public void run() {
                if (vendor == null) showQuickSheet();
                else showQuickList(vendor);
            }
        };
        LinearLayout list = openSheet("导入命令", back);
        sheetDismissTo = back;
        sheetHint(list, vendor == null
                ? "把别的手机 / Mac 导出的 JSON 粘进来，或直接选那个 .json 文件；按厂商字段归位，重复的自动跳过"
                : "把导出的 JSON 粘进来；同厂商同命令会自动跳过，不会重复");

        String clip = clipText();
        String seed = clip.indexOf("commands") >= 0 || clip.indexOf("\"lines\"") >= 0 ? clip : "";
        final EditText body = field("粘贴 JSON，例如 {\"commands\":[…]}", seed);
        body.setSingleLine(false);
        body.setMinLines(4);
        body.setMaxLines(10);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.topMargin = dp(6);
        list.addView(body, blp);

        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        TextView fromClip = qcPill("从剪贴板粘贴", false);
        fromClip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String c = clipText();
                if (c.length() == 0) {
                    toast("剪贴板是空的");
                    return;
                }
                body.setText(c);
            }
        });
        TextView go = qcPill("导入", true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = importQuickJson(body.getText().toString());
                if (n < 0) {
                    toast("格式不对：需要导出的 JSON 文本");
                    return;
                }
                if (n == 0) {
                    toast("没有新增（内容重复或为空）");
                    return;
                }
                saveQuick();
                toast("已导入 " + n + " 条");
                showQuickList(vendor);
            }
        });
        TextView fromFile = qcPill("选文件导入", false);
        fromFile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickQuickJsonFile(vendor);
            }
        });
        ops.addView(fromClip, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        flp2.leftMargin = dp(8);
        ops.addView(fromFile, flp2);
        LinearLayout.LayoutParams opslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opslp.leftMargin = dp(12);
        opslp.rightMargin = dp(12);
        opslp.topMargin = dp(10);
        list.addView(ops, opslp);

        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        glp.leftMargin = dp(12);
        glp.rightMargin = dp(12);
        glp.topMargin = dp(8);
        list.addView(go, glp);
        tail(list);
    }

    /** 从文件管理器里挑一个 .json（也能挑 .txt，是老格式的导出）导进来 */
    /** 记一下这次是从哪个厂商页进去选文件的，导完回原处 */
    private String pickImportVendor;

    private void pickQuickJsonFile(String vendor) {
        pickImportVendor = vendor;
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, 1002);
        } catch (Throwable e) {
            toast("这台机器没有文件选择器：" + e.getMessage());
        }
    }

    /** 读一个 content:// 的文本（UTF-8，失败再试 GBK，个别电脑导出的文件是 GBK） */
    private String readUriText(android.net.Uri uri) {
        InputStream in = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            byte[] raw = bo.toByteArray();
            String s = new String(raw, "UTF-8");
            if (s.indexOf('\uFFFD') >= 0) {
                try {
                    String gbk = new String(raw, "GBK");
                    if (gbk.indexOf('\uFFFD') < 0) return gbk;
                } catch (Throwable ignored) { }
            }
            return s;
        } catch (Throwable e) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    /** 临时改参数发送：改一份副本立刻发出去，不写回已保存的命令 */
    private void showTempSend(final int idx, final String vendor) {
        sheetGlass = false;
        sheetCenter = true;
        if (idx < 0 || idx >= quickCmds.size()) return;
        final String[] e = quickCmds.get(idx);
        LinearLayout list = openSheet("临时改参数发送", new Runnable() {
            @Override
            public void run() {
                qcMenu(idx, vendor);
            }
        });
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        };
        sheetHint(list, "改的是这一次发出去的副本，不会动到已保存的「"
                + (e[1].length() == 0 ? qcFirstLine(e[2]) : e[1]) + "」");

        final EditText body = field("改成这次要发的命令",
                e[2].replace(QC_MULTI, '\n'));
        body.setSingleLine(false);
        body.setMinLines(3);
        body.setMaxLines(8);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.topMargin = dp(4);
        list.addView(body, blp);

        TextView note = label("换行就是多条命令，按顺序一条条发，每条后面自动补结尾符", 10, p.hint, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(16), dp(8), dp(16), 0);
        list.addView(note);

        TextView send = new TextView(this);
        send.setText("发送");
        send.setTextSize(13.5f);
        send.setTextColor(p.onAccent);
        send.setTypeface(Typeface.DEFAULT_BOLD);
        send.setGravity(Gravity.CENTER);
        send.setBackground(Ui.tap(this, p, p.accent, 13));
        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String t = joinQuickLines(body.getText().toString());
                if (t.length() == 0) {
                    toast("命令内容不能为空");
                    return;
                }
                sheetDismissTo = null;
                dismissSheet();
                sendQuick(t);
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        slp.leftMargin = dp(12);
        slp.rightMargin = dp(12);
        slp.topMargin = dp(12);
        list.addView(send, slp);

        body.setFocusableInTouchMode(true);
        body.requestFocus();
        if (body.getText().length() > 0) body.setSelection(body.getText().length());
        tail(list);
    }

    /** 长按厂商：新建命令 / 重命名 / 删除 */
    private void showVendorMenu(final String vendor) {
        sheetGlass = false;
        sheetCenter = true;
        LinearLayout list = openSheet(vendor);
        // 叉掉 / 点遮罩：回到快捷命令面板
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showQuickSheet();
            }
        };
        final boolean fixed = "通用".equals(vendor);
        sheetHint(list, "「" + vendor + "」下有 " + qcCount(vendor) + " 条命令"
                + (fixed ? "；「通用」是固定分组，不能改名或删除" : ""));
        sheetRow(list, "plus", "在这个厂商下新建命令", null, true, new Runnable() {
            @Override
            public void run() {
                qcVendor = vendor;
                editQuick(-1);
            }
        });
        if (!fixed) {
            sheetRow(list, "pencil", "重命名这个厂商", null, true, new Runnable() {
                @Override
                public void run() {
                    showVendorEdit(false, vendor);
                }
            });
            sheetRow(list, "trash", "删除这个厂商", null, false, new Runnable() {
                @Override
                public void run() {
                    showVendorDelete(vendor);
                }
            });
        }
        tail(list);
    }

    /** 新建 / 重命名厂商分组 */
    private void showVendorEdit(final boolean isNew, final String older) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        LinearLayout list = openSheet(isNew ? "添加厂商" : "重命名厂商");
        sheetHint(list, isNew ? "起个名字，比如「锐捷」「华为云」；它只是一个分组标签，命令照旧保存"
                : "改名后，「" + older + "」下的命令会一起挪到新名字下");

        final EditText name = field("厂商名称", isNew ? "" : older);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(12);
        nlp.rightMargin = dp(12);
        list.addView(name, nlp);

        TextView save = new TextView(this);
        save.setText(isNew ? "添加" : "保存");
        save.setTextSize(13.5f);
        save.setTextColor(p.onAccent);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.tap(this, p, p.accent, 13));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = name.getText().toString().trim().replace("\n", " ");
                if (n.length() == 0) {
                    toast("厂商名称不能为空");
                    return;
                }
                if (n.length() > 14) n = n.substring(0, 14);
                if ("通用".equals(n)) {
                    toast("「通用」是固定分组，换个名字吧");
                    return;
                }
                List<String> vs = qcVendors();
                for (String vv : vs) {
                    if (vv.equals(n) && (isNew || !vv.equals(older))) {
                        toast("已经有「" + n + "」这个厂商了");
                        return;
                    }
                }
                if (isNew) {
                    vs.add(n);
                    saveQcVendors(vs);
                    loadQuick();
                    dismissSheet();
                    showQuickSheet();
                    toast("已添加厂商「" + n + "」");
                } else {
                    List<String> nv = new ArrayList<String>();
                    boolean hit = false;
                    for (String vv : vs) {
                        if (vv.equals(older)) { nv.add(n); hit = true; }
                        else nv.add(vv);
                    }
                    if (!hit) nv.add(n);
                    saveQcVendors(nv);
                    // 命令跟着改名，不用一条条挪
                    int moved = 0;
                    for (String[] e : quickCmds) {
                        if (older.equals(e[0])) { e[0] = n; moved++; }
                    }
                    saveQuick();
                    if (older.equals(qcVendor)) qcVendor = n;
                    dismissSheet();
                    showQuickSheet();
                    toast(moved == 0 ? "已改名为「" + n + "」"
                            : "已改名为「" + n + "」，" + moved + " 条命令一起挪过去了");
                }
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        slp.leftMargin = dp(12);
        slp.rightMargin = dp(12);
        slp.topMargin = dp(14);
        list.addView(save, slp);
        tail(list);

        name.setFocusableInTouchMode(true);
        name.requestFocus();
        if (name.getText().length() > 0) name.setSelection(name.getText().length());
    }

    /** 删除厂商分组：里面的命令挪到「通用」，不跟着一起没 */
    private void showVendorDelete(final String vendor) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        final int n = qcCount(vendor);
        LinearLayout list = openSheet("删除厂商");
        sheetHint(list, "「" + vendor + "」下还有 " + n + " 条命令。"
                + (n == 0 ? "删掉这个分组不影响别的。" : "删除后这些命令会挪到「通用」，不会丢。"));

        TextView del = new TextView(this);
        del.setText("删除「" + vendor + "」");
        del.setTextSize(13);
        del.setTypeface(Typeface.DEFAULT_BOLD);
        del.setGravity(Gravity.CENTER);
        del.setTextColor(0xFFFFFFFF);
        del.setBackground(Ui.tap(this, p, p.danger, 13));
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<String> vs = qcVendors();
                List<String> nv = new ArrayList<String>();
                for (String vv : vs) if (!vv.equals(vendor)) nv.add(vv);
                saveQcVendors(nv);
                if (n > 0) {
                    for (String[] e : quickCmds) if (vendor.equals(e[0])) e[0] = "通用";
                    saveQuick();
                }
                if (vendor.equals(qcVendor)) qcVendor = "通用";
                dismissSheet();
                showQuickSheet();
                toast(n == 0 ? "已删除厂商「" + vendor + "」"
                        : "已删除厂商「" + vendor + "」，" + n + " 条命令挪到了「通用」");
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        dlp.leftMargin = dp(12);
        dlp.rightMargin = dp(12);
        dlp.topMargin = dp(10);
        list.addView(del, dlp);
        tail(list);
    }

    private void showMoveSheet(final int idx, final String from) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        if (idx < 0 || idx >= quickCmds.size()) return;
        final String[] e = quickCmds.get(idx);
        LinearLayout list = openSheet("移动到厂商", new Runnable() {
            @Override
            public void run() {
                showQuickList(from);
            }
        });

        sheetHint(list, "「" + (e[1].length() == 0 ? e[2] : e[1]) + "」移到哪个厂商？");

        List<String> vendors = qcVendorsAll();

        LinearLayout row = null;
        for (int i = 0; i < vendors.size(); i++) {
            final String v = vendors.get(i);
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(66));
                rl.topMargin = dp(8);
                rl.leftMargin = dp(10);
                rl.rightMargin = dp(10);
                list.addView(row, rl);
            }
            boolean here = v.equals(e[0]);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(Ui.tap(this, p, here ? p.accentSoft : fieldBg(), 16, p.stroke));
            cell.setClickable(true);

            TextView nm = label(v, 14, here ? p.accent : p.text, true);
            nm.setGravity(Gravity.CENTER);
            cell.addView(nm, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView st = label(here ? "当前" : "移到这", 10, here ? p.accent : p.hint, false);
            st.setGravity(Gravity.CENTER);
            st.setPadding(0, dp(4), 0, 0);
            cell.addView(st, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    if (v.equals(e[0])) {
                        dismissSheet();
                        showQuickList(v);
                        return;
                    }
                    quickCmds.set(idx, new String[]{v, e[1], e[2], e.length > 3 ? e[3] : "0"});
                    saveQuick();
                    dismissSheet();
                    toast("已移到「" + v + "」");
                    showQuickList(v);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i % 3 != 2) clp.rightMargin = dp(8);
            row.addView(cell, clp);
        }
        if (row != null && vendors.size() % 3 != 0) {
            for (int k = vendors.size() % 3; k < 3; k++) {
                View gap = new View(this);
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (k != 2) glp.rightMargin = dp(8);
                row.addView(gap, glp);
            }
        }
        tail(list);
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(p.hint);
        e.setTextColor(p.text);
        e.setTextSize(13);
        e.setText(value == null ? "" : value);
        e.setSingleLine(true);
        e.setBackground(Ui.box(this, p.field, 12, p.stroke));
        e.setPadding(dp(12), dp(11), dp(12), dp(11));
        return e;
    }

    private void editQuick(final int idx) {
        sheetGlass = false;
        sheetCenter = true;   // 小卡片一律居中
        // 命令多了不准把整屏占满：最多到屏幕的 66%，剩下的在中间滚
        sheetCapPx = (int) (getResources().getDisplayMetrics().heightPixels * 0.66f);
        final boolean isNew = idx < 0;
        if (!isNew && (idx >= quickCmds.size())) return;
        cmdAskSync = null;   // 上一次编辑弹窗的回调作废
        final String vendor = isNew ? qcVendor : quickCmds.get(idx)[0];
        LinearLayout list = openSheet(isNew ? "新建命令" : "编辑命令", new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        });

        // 顶行：左边厂商标签，右边「发送前确认」小开关
        // 默认值不写死，按命令内容猜：查看类关、改配置的开；用户点一下就以用户的为准
        final String[] ask = {isNew ? "0" : (quickCmds.get(idx).length > 3 ? quickCmds.get(idx)[3] : "0")};
        final boolean[] autoAsk = {true};
        if (!isNew) {
            // 存着的值和「按内容猜的值」一样 → 说明还是自动的，继续跟着内容走；
            // 不一样 → 用户自己改过，不要再覆盖他
            autoAsk[0] = qcSuggestConfirm(quickCmds.get(idx)[2]).equals(ask[0]);
        }
        final TextView askBtn = new TextView(this);
        askBtn.setTextSize(10.5f);
        askBtn.setTypeface(Typeface.DEFAULT_BOLD);
        askBtn.setGravity(Gravity.CENTER);
        askBtn.setPadding(dp(6), 0, dp(6), 0);
        askBtn.setSingleLine(true);
        askBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                autoAsk[0] = false;          // 用户自己点过了，就别再自动改回去
                ask[0] = "1".equals(ask[0]) ? "0" : "1";
                styleAskBtn(askBtn, ask[0]);
            }
        });
        styleAskBtn(askBtn, ask[0]);

        // 命令内容一变，自动挡就跟着重新判断
        cmdAskSync = new Runnable() {
            @Override
            public void run() {
                if (!autoAsk[0]) return;
                String want = qcSuggestConfirm(joinQuickLines(cmdFieldsText()));
                if (want.equals(ask[0])) return;
                ask[0] = want;
                styleAskBtn(askBtn, ask[0]);
            }
        };
        if (isNew) {
            ask[0] = "0";
            styleAskBtn(askBtn, ask[0]);
        }

        TextView tag = label("厂商 · " + vendor, 10.5f, p.accent, true);
        tag.setBackground(Ui.box(this, p.accentSoft, 9));
        tag.setPadding(dp(6), 0, dp(6), 0);
        tag.setGravity(Gravity.CENTER);
        tag.setSingleLine(true);

        // 「整理」开关：默认关，滑动绝不会挪命令；打开了才允许长按拖动换顺序
        final boolean[] tidy = {isNew};          // 新建命令默认就要能打字/加框
        final TextView tidyBtn = new TextView(this);
        tidyBtn.setTextSize(10.5f);
        tidyBtn.setTypeface(Typeface.DEFAULT_BOLD);
        tidyBtn.setGravity(Gravity.CENTER);
        tidyBtn.setPadding(dp(6), 0, dp(6), 0);
        tidyBtn.setSingleLine(true);
        tidyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tidy[0] = !tidy[0];
                styleTidyBtn(tidyBtn, tidy[0]);
                if (cmdBox != null) cmdBox.dragOn = tidy[0];
                applyTidyEnabled(tidy[0]);
                toast(tidy[0] ? "整理已开：可以改命令、长按拖动换顺序"
                        : "整理已关：命令只读，只能上下滑动查看");
            }
        });
        styleTidyBtn(tidyBtn, tidy[0]);

        LinearLayout tagRow = new LinearLayout(this);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        tagRow.setGravity(Gravity.CENTER_VERTICAL);
        // 右边「整理」「发送前确认」两个胶囊对齐成一样大；厂商胶囊按文字自然宽度
        int pairW = Math.max(dp(78), Math.min(dp(150),
                Math.max(pillWidth(tidyBtn), pillWidth(askBtn))));
        int tagW = Math.max(dp(92), Math.min(dp(140), pillWidth(tag)));
        tagRow.addView(tag, new LinearLayout.LayoutParams(tagW, dp(30)));
        tagRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(pairW, dp(30));
        tlp2.rightMargin = dp(6);
        tagRow.addView(tidyBtn, tlp2);
        tagRow.addView(askBtn, new LinearLayout.LayoutParams(pairW, dp(30)));
        LinearLayout.LayoutParams taglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        taglp.leftMargin = dp(14);
        taglp.rightMargin = dp(14);
        taglp.topMargin = dp(2);
        taglp.bottomMargin = dp(8);
        list.addView(tagRow, taglp);

        final EditText name = field("名称，可空（不填就用命令本身）",
                isNew ? "" : quickCmds.get(idx)[1]);
        cmdNameField = name;
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(12);
        nlp.rightMargin = dp(12);
        list.addView(name, nlp);

        // 粘一大段进来，点一下自动拆成一行一条
        addBulkPaste(list);

        // 一条命令一个框，按下「＋ 再加一条命令」可以继续加框
        buildCmdFields(list, isNew ? "" : quickCmds.get(idx)[2].replace(QC_MULTI, '\n'), 8);
        // 编辑已有的命令：一进来是「整理 关」，只读，只能滑着看；新建命令则直接可写
        applyTidyEnabled(isNew);
        if (cmdBox != null) cmdBox.dragOn = isNew;

        TextView note = label("一条命令一个框，按顺序一条条发（间隔约 0.45 秒）；结尾符（"
                + termName() + "）每条后面自动补；「整理 关」时命令只读，只能上下滑动看，要改内容或拖顺序点开「整理」\n"
                + "「display / show / get」这类只看不改的命令默认不用确认，会改配置的默认要确认，点右上角随时可改", 10, p.hint, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(16), dp(8), dp(16), 0);
        list.addView(note);

        TextView save = new TextView(this);
        save.setText(isNew ? "保存命令" : "保存修改");
        save.setTextSize(13.5f);
        save.setTextColor(p.onAccent);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.tap(this, p, p.accent, 13));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String t = joinQuickLines(cmdFieldsText());
                if (t.length() == 0) {
                    toast("命令内容不能为空");
                    return;
                }
                String n = name.getText().toString().trim();
                String flag = autoAsk[0] ? qcSuggestConfirm(t) : ask[0];
                if (isNew) quickCmds.add(new String[]{vendor, n, t, flag});
                else quickCmds.set(idx, new String[]{vendor, n, t, flag});
                saveQuick();
                dismissSheet();
                showQuickList(vendor);
            }
        });
        // 底部一行钉住：左边删除、右边保存，命令再多也不用往下翻才点得到
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);

        if (!isNew) {
            TextView del = new TextView(this);
            del.setText("删除");
            del.setTextSize(13.5f);
            del.setTextColor(p.danger);
            del.setTypeface(Typeface.DEFAULT_BOLD);
            del.setGravity(Gravity.CENTER);
            del.setBackground(Ui.tap(this, p, p.card, 13, p.line));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String nm2 = name.getText().toString().trim();
                    if (nm2.length() == 0) {
                        String body = joinQuickLines(cmdFieldsText());
                        int nl = body.indexOf(QC_MULTI);
                        nm2 = nl > 0 ? body.substring(0, nl) : body;
                        if (nm2.length() == 0) nm2 = "这条命令";
                    }
                    final String titleDel = nm2;
                    sheetConfirm("删除「" + titleDel + "」这条命令？删掉以后只能靠导入备份找回来。",
                            "删除", new Runnable() {
                                @Override
                                public void run() {
                                    if (idx >= 0 && idx < quickCmds.size()) quickCmds.remove(idx);
                                    saveQuick();
                                    toast("已删除");
                                    dismissSheet();
                                    showQuickList(vendor);
                                }
                            });
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(46), 1f);
            dlp.rightMargin = dp(8);
            foot.addView(del, dlp);
            foot.addView(save, new LinearLayout.LayoutParams(0, dp(46), 1f));   // 两个按钮一样宽
        } else {
            foot.addView(save, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        }
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.leftMargin = dp(12);
        flp.rightMargin = dp(12);
        flp.topMargin = dp(10);
        if (sheetPanel != null) sheetPanel.addView(foot, flp);
        else list.addView(foot, flp);
        tail(list);

        focusCmdField(cmdFields.size() > 0 ? cmdFields.get(cmdFields.size() - 1) : null, false);
    }

    // ===== 批量粘贴识别 =====

    /** 把一大段文本按行拆成命令，顺手丢掉空行和配置里的 # / ! 注释行 */
    private List<String> splitCmdLines(String raw) {
        List<String> r = new ArrayList<String>();
        if (raw == null) return r;
        for (String line : raw.split("[\\r\\n]+")) {
            String t = line.trim();
            if (t.length() == 0) continue;
            if (t.startsWith("#") || t.startsWith("!")) continue;
            if (r.size() >= 60) break;
            r.add(t);
        }
        return r;
    }

    /** 用一组命令重建下面那排框（识别后整体替换，最省事也最不容易错） */
    private void fillCmdFields(List<String> lines) {
        if (cmdBox == null) return;
        cmdBox.removeAllViews();
        cmdFields.clear();
        if (lines != null) {
            for (String line : lines) addCmdField(line);
        }
        if (cmdFields.isEmpty()) addCmdField("");
    }

    /** 下方已有的命令和这次识别出来的完全一样吗（一样就不用弹覆盖提醒） */
    private boolean cmdFieldsSame(List<String> lines) {
        List<String> now = new ArrayList<String>();
        for (EditText e : cmdFields) {
            String t = e.getText().toString().trim();
            if (t.length() > 0) now.add(t);
        }
        return now.equals(lines);
    }

    /** 在现有弹层上盖一张小确认卡，不把原来的弹层换掉 */
    private void sheetConfirm(String message, String okText, final Runnable onOk) {
        if (!(sheetView instanceof FrameLayout)) {
            onOk.run();
            return;
        }
        final FrameLayout wrap = (FrameLayout) sheetView;
        final FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(p.scrim);
        layer.setClickable(true);
        // 面板本身 elevation 14dp，不抬高的话这张确认卡会被面板压住看不见
        if (Build.VERSION.SDK_INT >= 21) {
            layer.setElevation(dp(30));
            layer.setTranslationZ(dp(30));
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, p.card, 18, p.line));
        card.setPadding(dp(16), dp(16), dp(16), dp(12));

        TextView msg = label(message, 12.5f, p.text, false);
        msg.setLineSpacing(dp(3), 1f);
        card.addView(msg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = qcPill("取消", false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        });
        TextView ok = qcPill(okText, true);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
                onOk.run();
            }
        });
        ops.addView(cancel, new LinearLayout.LayoutParams(0, dp(38), 1f));
        LinearLayout.LayoutParams okp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        okp.leftMargin = dp(8);
        ops.addView(ok, okp);
        LinearLayout.LayoutParams opslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opslp.topMargin = dp(12);
        card.addView(ops, opslp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        clp.leftMargin = dp(24);
        clp.rightMargin = dp(24);
        layer.addView(card, clp);
        confirmLayer = layer;
        wrap.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 编辑弹窗里的「批量粘贴」：展开后粘一段，点识别即拆成一行一条 */
    private void addBulkPaste(LinearLayout list) {
        final TextView toggle = label("批量粘贴多条命令 · 展开", 11.5f, p.accent, true);
        toggle.setGravity(Gravity.CENTER);
        toggle.setBackground(Ui.tap(this, p, p.accentSoft, 11));
        toggle.setPadding(0, dp(9), 0, dp(9));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(12);
        tlp.rightMargin = dp(12);
        tlp.topMargin = dp(8);
        list.addView(toggle, tlp);

        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);

        final EditText bulk = field("把整段命令粘到这里，一条一行", "");
        bulk.setSingleLine(false);
        bulk.setMinLines(3);
        bulk.setMaxLines(8);
        bulk.setGravity(Gravity.TOP | Gravity.START);
        bulk.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        panel.addView(bulk, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView go = label("识别并拆成一行一条", 12, p.onAccent, true);
        go.setGravity(Gravity.CENTER);
        go.setBackground(Ui.tap(this, p, p.accent, 11));
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final List<String> lines = splitCmdLines(bulk.getText().toString());
                if (lines.isEmpty()) {
                    toast("没识别到命令内容");
                    return;
                }
                Runnable apply = new Runnable() {
                    @Override
                    public void run() {
                        fillCmdFields(lines);
                        toast("识别到 " + lines.size() + " 条，已按行排好");
                        focusCmdField(cmdFields.get(cmdFields.size() - 1), true);
                    }
                };
                int had = 0;
                for (EditText e : cmdFields) {
                    if (e.getText().toString().trim().length() > 0) had++;
                }
                if (had > 0 && !cmdFieldsSame(lines)) {
                    sheetConfirm("识别会拆成 " + lines.size() + " 条命令，把下方已有的 "
                            + had + " 条全部替换掉（没保存的修改也会丢）。继续吗？",
                            "覆盖并识别", apply);
                    return;
                }
                apply.run();
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        glp.topMargin = dp(8);
        panel.addView(go, glp);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = dp(12);
        plp.rightMargin = dp(12);
        plp.topMargin = dp(8);
        list.addView(panel, plp);

        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean open = panel.getVisibility() != View.VISIBLE;
                panel.setVisibility(open ? View.VISIBLE : View.GONE);
                toggle.setText(open ? "批量粘贴多条命令 · 收起" : "批量粘贴多条命令 · 展开");
                if (open) {
                    if (bulk.getText().length() == 0) {
                        String c = clipText();
                        if (c.indexOf('\n') > 0) bulk.setText(c);   // 剪贴板里本来就是多行，直接填好
                    }
                    bulk.requestFocus();
                    bulk.setSelection(bulk.getText().length());
                }
            }
        });
    }

    // ===== 命令编辑：一条命令一个框 =====

    /** 建一列「一条命令一个框」的编辑器，末尾带「＋ 再加一条命令」 */
    private void buildCmdFields(LinearLayout list, String initial, int topMargin) {
        cmdAddBtn = null;
        cmdFields.clear();
        cmdBox = new CmdBox(this);
        cmdBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.topMargin = dp(topMargin);
        list.addView(cmdBox, blp);

        int n = 0;
        if (initial != null) {
            for (String line : initial.split("[\\r\\n]+")) {
                String t = line.trim();
                if (t.length() == 0) continue;
                addCmdField(t);
                n++;
            }
        }
        if (n == 0) addCmdField("");

        TextView add = label("＋ 再加一条命令", 12, p.accent, true);
        cmdAddBtn = add;
        add.setGravity(Gravity.CENTER);
        add.setBackground(Ui.tap(this, p, p.accentSoft, 11));
        add.setPadding(0, dp(10), 0, dp(10));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                focusCmdField(addCmdField(""), true);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(12);
        alp.rightMargin = dp(12);
        alp.topMargin = dp(8);
        list.addView(add, alp);
    }

    /** 追加一个单行命令框（右侧带 × 删除） */
    private EditText addCmdField(String text) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final EditText e = field("一条命令，例如 display version", text);
        e.setSingleLine(true);
        e.setTextSize(12.5f);
        e.setPadding(dp(10), dp(5), dp(10), dp(5));   // 行高收紧：上下内边距 11dp → 5dp
        e.setLongClickable(false);   // 长按交给外面做拖动排序
        e.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (cmdAskSync != null) cmdAskSync.run();
            }
        });
        row.addView(e, new LinearLayout.LayoutParams(0, dp(38), 1f));

        final TextView del = label("×", 16, p.hint, false);
        del.setGravity(Gravity.CENTER);
        del.setBackground(Ui.tap(this, p, p.press, 12));
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cmdFields.size() <= 1) {
                    cmdFields.get(0).setText("");
                    return;
                }
                cmdBox.removeView(row);
                cmdFields.remove(e);
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(34), dp(38));
        dlp.leftMargin = dp(8);
        row.addView(del, dlp);

        // 只读时输入框是禁用的，触摸落到整行上：点一下把超长命令展开看全，再点收回
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cmdBox != null && cmdBox.dragOn) return;   // 整理开着是在改内容，别折叠
                toggleCmdExpand(e);
            }
        });
        row.setClickable(false);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        cmdBox.addView(row, rlp);
        cmdFields.add(e);
        return e;
    }

    /** 命令框容器：长按某一行后上下拖动换顺序 */
    private class CmdBox extends LinearLayout {
        /** 只有顶栏「整理」打开时才允许长按拖动换顺序；平时滑动绝不挪动命令 */
        boolean dragOn;
        /** 正在拖的那一行下标；-1 表示没在拖 */
        private int dragIdx = -1;
        /** 拖动过程中“将来会落到的位置” */
        private int curIdx = -1;
        private View dragRow;
        private float downY;
        private float downX;
        private float downRawY;
        private float center0;
        private int spanH;
        private Runnable arm;

        CmdBox(Context c) {
            super(c);
        }

        private int gapPx() {
            return dp(6);
        }

        /** 一行占的高度（行高 + 行距） */
        private int span() {
            if (spanH > 0) return spanH;
            View f = getChildAt(0);
            int h = (f != null && f.getHeight() > 0) ? f.getHeight() : dp(38);
            spanH = h + gapPx();
            return spanH;
        }

        private float rowH() {
            View f = getChildAt(0);
            int h = (f != null && f.getHeight() > 0) ? f.getHeight() : dp(38);
            return h;
        }

        /** 行中心落在第几个位置 */
        private int indexForCenter(float center) {
            int n = getChildCount();
            if (n <= 1) return 0;
            View f = getChildAt(0);
            if (f == null) return 0;
            int idx = Math.round((center - f.getTop() - rowH() / 2f) / (float) span());
            if (idx < 0) idx = 0;
            if (idx > n - 1) idx = n - 1;
            return idx;
        }

        /** 落点在哪个行（把行间距也算进去，别在缝里就摸不到） */
        private int rowAt(float y) {
            int n = getChildCount();
            if (n == 0) return -1;
            if (y < getChildAt(0).getTop()) return 0;
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                int bottom = (i + 1 < n) ? getChildAt(i + 1).getTop() : v.getBottom() + dp(12);
                if (y >= v.getTop() && y < bottom) return i;
            }
            return n - 1;
        }

        private void cancelArm() {
            if (arm != null) {
                removeCallbacks(arm);
                arm = null;
            }
        }

        /** 从手柄（或者长按）开始拖：记下起点，不再动布局，只算位移 */
        private void beginDrag(View row, float y, float rawY) {
            cancelArm();
            if (row == null) return;
            spanH = 0;
            dragRow = row;
            dragIdx = indexOfChild(row);
            curIdx = dragIdx;
            downY = y;
            downRawY = rawY;
            center0 = row.getTop() + row.getHeight() / 2f;
            row.setAlpha(0.94f);
            if (Build.VERSION.SDK_INT >= 21) {
                row.setElevation(dp(8));
                row.setScaleX(1.01f);
                row.setScaleY(1.01f);
            }
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ViewParent par = getParent();
            while (par != null) {
                par.requestDisallowInterceptTouchEvent(true);
                par = par.getParent();
            }
        }

        /** 手指移动：被拖的行跟着手走，被挤开的行平滑让位 */
        private void moveDrag(float y) {
            if (dragRow == null) return;
            int n = getChildCount();
            float dy = y - downY;
            float lo = -dragIdx * span();
            float hi = (n - 1 - dragIdx) * span();
            if (dy < lo) dy = lo;
            if (dy > hi) dy = hi;
            dragRow.setTranslationY(dy);
            // 连续位置（以第 0 行的中心为 0），换位要越过 0.8 行高才算数，
            // 这样手指抖一小下、滑动惯性带一点，都不会把顺序改了
            View f0 = getChildAt(0);
            if (f0 == null) return;
            float firstCenter = f0.getTop() + rowH() / 2f;
            float pos = (center0 + dy - firstCenter) / (float) span();
            int to = curIdx;
            while (to < n - 1 && pos > to + 0.8f) to++;
            while (to > 0 && pos < to - 0.8f) to--;
            if (to != curIdx) {
                curIdx = to;
                applyShifts();
            }
        }

        /** 其他行按“插到哪”往相反方向平移一格 */
        private void applyShifts() {
            int n = getChildCount();
            float step = span();
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                if (v == dragRow) continue;
                float ty = 0f;
                if (dragIdx < curIdx && i > dragIdx && i <= curIdx) ty = -step;
                else if (curIdx < dragIdx && i >= curIdx && i < dragIdx) ty = step;
                if (v.getTranslationY() != ty) {
                    v.animate().translationY(ty).setDuration(130).start();
                }
            }
        }

        /** 松手：按拖动结果真正换顺序，再把所有位移清零 */
        private void endDragAt() {
            if (dragRow == null) return;
            final View row = dragRow;
            int from = dragIdx;
            int to = curIdx < 0 ? from : curIdx;
            dragRow = null;
            dragIdx = -1;
            curIdx = -1;
            if (from != to && to >= 0 && to < getChildCount()) {
                EditText e = cmdFields.remove(from);
                removeViewAt(from);
                addView(row, to);
                cmdFields.add(to, e);
            }
            row.setAlpha(1f);
            row.setTranslationY(0f);
            row.setScaleX(1f);
            row.setScaleY(1f);
            if (Build.VERSION.SDK_INT >= 21) row.setElevation(0f);
            int n = getChildCount();
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i);
                v.animate().cancel();
                v.setTranslationY(0f);
            }
            ViewParent par = getParent();
            while (par != null) {
                par.requestDisallowInterceptTouchEvent(false);
                par = par.getParent();
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    if (!dragOn) return false;      // 整理没开：整个不管，交给列表正常滑动
                    downY = ev.getY();
                    downX = ev.getX();
                    downRawY = ev.getRawY();
                    cancelArm();
                    if (dragRow != null) return true;
                    final int idx = rowAt(downY);
                    if (idx < 0) return false;
                    final View row = getChildAt(idx);
                    if (row == null) return false;
                    // × 那一段留给它自己的点击，别在这里起拖
                    if (downX >= row.getWidth() - dp(42)) return false;
                    final float y0 = downY;
                    final float ry0 = downRawY;
                    arm = new Runnable() {
                        @Override
                        public void run() {
                            arm = null;
                            beginDrag(row, y0, ry0);
                        }
                    };
                    postDelayed(arm, 650);   // 长按更久一点，滑列表时别误判成拖
                    return false;
                }
                case MotionEvent.ACTION_MOVE:
                    if (dragRow != null) return true;         // 已经开始拖，事件归我
                    if (arm != null) {
                        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (Math.abs(ev.getY() - downY) > slop
                                || Math.abs(ev.getX() - downX) > slop) {
                            cancelArm();                      // 手指动了就是在滑列表，不算长按
                        }
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    cancelArm();
                    if (dragRow != null) {
                        endDragAt();
                        return true;
                    }
                    return false;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (dragRow == null) return super.onTouchEvent(ev);
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return true;
                case MotionEvent.ACTION_MOVE:
                    ViewParent p1 = getParent();
                    if (p1 != null) p1.requestDisallowInterceptTouchEvent(true);
                    moveDrag(ev.getY());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    endDragAt();
                    return true;
            }
            return true;
        }
    }

    /** 把各框内容按顺序拼成多行文本（空框丢掉） */
    private String cmdFieldsText() {
        StringBuilder b = new StringBuilder();
        for (EditText e : cmdFields) {
            String s = e.getText().toString().trim();
            if (s.length() == 0) continue;
            if (b.length() > 0) b.append('\n');
            b.append(s);
        }
        return b.toString();
    }

    /** 聚焦某个命令框，scroll=true 时顺带把新加的框滚到眼前 */
    private void focusCmdField(final EditText e, final boolean scroll) {
        if (e == null) return;
        e.setFocusableInTouchMode(true);
        e.requestFocus();
        e.setSelection(e.getText().length());
        if (scroll && sheetScroll != null) {
            final View row = (View) e.getParent();
            row.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (sheetScroll == null || cmdBox == null) return;
                    sheetScroll.smoothScrollTo(0, cmdBox.getTop() + row.getTop());
                }
            }, 80);
        }
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 220);
    }

    /** 把编辑框里的多行折成「\u0003 分隔」的单串，空行丢掉 */
    private static String joinQuickLines(String raw) {
        StringBuilder b = new StringBuilder();
        for (String line : String.valueOf(raw).split("[\\r\\n]+")) {
            String l = line.trim();
            if (l.length() == 0) continue;
            if (b.length() > 0) b.append(QC_MULTI);
            b.append(l);
        }
        return b.toString();
    }

    /** 多行命令在列表里只显示第一条，别把整串都摊出来 */
    private static String qcFirstLine(String cmd) {
        if (cmd == null) return "";
        int a = cmd.indexOf(QC_MULTI);
        int b = cmd.indexOf('\n');
        int k = a < 0 ? b : (b < 0 ? a : Math.min(a, b));
        return k < 0 ? cmd : cmd.substring(0, k);
    }

    /** 快捷命令批量发送时：没连上只提示一次，别一条弹一次 */
    private boolean quietNoConn;

    /** 量一个胶囊按钮要占多宽（文本宽 + 左右内边距），用来把两个胶囊对齐 */
    private int pillWidth(TextView t) {
        t.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return t.getMeasuredWidth();
    }

    /** 只看不改的命令开头：这些默认不用弹确认 */
    private static final String[] QC_READ_VERBS = {
            "display", "show", "disp", "dis", "sh", "get", "diagnose", "ping",
            "tracert", "traceroute", "more", "dir", "pwd", "ls", "cat", "help", "?"};

    /** 只是调显示、切视图，不动配置，也不当危险操作 */
    private static final String[] QC_SAFE_VERBS = {
            "screen-length", "terminal length", "terminal monitor", "undo terminal",
            "no terminal", "set cli", "set output", "config system console",
            "logging console", "end", "quit", "exit", "return"};

    /** 这一行是不是「看一眼就完事」的命令 */
    private static boolean qcLineSafe(String line) {
        String t = line.trim().toLowerCase(Locale.ROOT);
        if (t.length() == 0) return true;
        for (String p : QC_READ_VERBS) if (t.equals(p) || t.startsWith(p + " ")) return true;
        for (String p : QC_SAFE_VERBS) if (t.equals(p) || t.startsWith(p + " ")) return true;
        return false;
    }

    /**
     * 按命令内容猜「要不要发送前确认」：
     * 全是 display / show / get 这类查看命令 → 关；只要有一行会改东西（undo、snmp-agent、
     * interface、write、save…）或者认不出来 → 开。用户在弹窗里随时可以自己改。
     */
    private static String qcSuggestConfirm(String body) {
        if (body == null) return "0";
        for (String line : body.split("[\r\n" + QC_MULTI + "]+")) {
            String t = line.trim();
            if (t.length() == 0) continue;
            if (!qcLineSafe(t)) return "1";
        }
        return "0";
    }

    /** 这条命令要不要先确认一下 */
    private boolean quickNeedsConfirm(String[] e) {
        return e != null && e.length > 3 && "1".equals(e[3]);
    }

    /** 顶栏的「整理」开关：开了才允许长按拖动换顺序 */
    private void styleTidyBtn(TextView t, boolean on) {
        t.setText(on ? "整理 开" : "整理 关");
        t.setBackground(Ui.tap(this, p, on ? p.accent : p.field, 11));
        t.setTextColor(on ? p.onAccent : p.sub);
    }

    private void styleAskBtn(TextView t, String state) {
        boolean on = "1".equals(state);
        t.setText(on ? "发送前确认 开" : "发送前确认 关");
        t.setBackground(Ui.tap(this, p, on ? p.accent : p.accentSoft, 11));
        t.setTextColor(on ? p.onAccent : p.accent);
    }

    /** 开了「发送前确认」的命令：点下去先弹一层，确认才真正发 */
    private void qcConfirmSend(final String[] e, final String vendor) {
        sheetGlass = false;
        sheetCenter = true;
        LinearLayout list = openSheet("发送前确认", new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        });
        sheetDismissTo = new Runnable() {
            @Override
            public void run() {
                showQuickList(vendor);
            }
        };
        String title = e[1] == null || e[1].length() == 0 ? qcFirstLine(e[2]) : e[1];
        sheetHint(list, "即将发送「" + title + "」，共 " + e[2].split(String.valueOf(QC_MULTI)).length + " 条命令");

        TextView body = new TextView(this);
        // 每条命令前面标个序号，序号用主题蓝
        String[] lines = e[2].split(String.valueOf(QC_MULTI));
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0) continue;
            int st = ssb.length();
            ssb.append(String.format("%2d  ", i + 1));
            ssb.setSpan(new android.text.style.ForegroundColorSpan(p.accent), st, ssb.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.append(line);
            if (i < lines.length - 1) ssb.append("\n");
        }
        body.setText(ssb);
        body.setTextSize(10);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(p.text);
        body.setBackground(Ui.box(this, p.field, 12, p.stroke));
        body.setPadding(dp(12), dp(10), dp(12), dp(10));
        ScrollView box = new ScrollView(this);
        box.setVerticalScrollBarEnabled(false);
        box.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(160));
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.topMargin = dp(4);
        list.addView(box, blp);

        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = qcPill("取消", false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQuickList(vendor);
            }
        });
        TextView go = qcPill("确认发送", true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendQuick(e[2]);
                qcSent.add(qcKey(e));
                toast("已发送：" + (e[1] == null || e[1].length() == 0 ? qcFirstLine(e[2]) : e[1]));
                showQuickList(vendor);
            }
        });
        ops.addView(cancel, new LinearLayout.LayoutParams(0, dp(40), 1f));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        glp.leftMargin = dp(8);
        ops.addView(go, glp);
        LinearLayout.LayoutParams opslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        opslp.leftMargin = dp(12);
        opslp.rightMargin = dp(12);
        opslp.topMargin = dp(12);
        list.addView(ops, opslp);
        tail(list);
    }

    private void sendQuick(String text) {
        caretToEnd();
        Link pre = curLink();
        if ((pre == null || !pre.isConnected()) && promptNoConn()) {
            toast("还没连上：命令先按行回显在屏幕上，方便核对");
        }
        quietNoConn = true;
        // 分隔符可能是 QC_MULTI，也可能是存盘时漏掉的换行，两种都按「一条一条」发
        final List<String> parts = new ArrayList<String>();
        for (String p : String.valueOf(text).split("[\\r\\n\u0003]+")) {
            String t = p.trim();
            if (t.length() > 0) parts.add(t);
        }
        if (parts.size() <= 1) {
            if (!parts.isEmpty()) sendQuickOne(parts.get(0));
            quietNoConn = false;
            return;
        }
        ui.postDelayed(new Runnable() {
            private int i = 0;

            @Override
            public void run() {
                if (i >= parts.size()) {
                    quietNoConn = false;
                    return;
                }
                sendQuickOne(parts.get(i));
                i++;
                if (i < parts.size()) ui.postDelayed(this, 450);
                else quietNoConn = false;
            }
        }, 0);
    }

    private void sendQuickOne(String text) {
        boolean enter = qcSendEnter();
        // 和手敲一样上屏并登记到「待抵消」队列：设备把这条命令回声回来时逐字吃掉，
        // 否则我们自己画一遍、设备再回一遍，就是两条一样的命令
        echoText(text);
        byte[] body = text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        byte[] tail = enter ? termBytes() : new byte[0];
        byte[] all = new byte[body.length + tail.length];
        System.arraycopy(body, 0, all, 0, body.length);
        System.arraycopy(tail, 0, all, body.length, tail.length);
        sendRaw(Crc16.append(all, crcMode));
        String cmd = text.trim();
        if (cmd.length() > 0) {
            history.add(0, cmd);
            if (history.size() > 40) history.remove(history.size() - 1);
        }
        Link live = curLink();
        if (enter && (live == null || !live.isConnected())) localNewline();
    }

    private byte[] termBytes() {
        if (term == 0) return new byte[0];
        if (term == 1) return new byte[]{0x0D};
        if (term == 2) return new byte[]{0x0A};
        return new byte[]{0x0D, 0x0A};
    }

    private void doEnter() {
        String cmdNow = lineBuf.toString().trim();
        boolean live = curLink() != null && curLink().isConnected();
        if (live && recArmed) {
            beginRec(cmdNow);                      // 下一条命令：从这里开始记
        } else if (recFile != null && cmdNow.length() > 0) {
            recLine("‹ " + cmdNow);                // 记录中：把后面每条命令也标出来
        }
        byte[] t = termBytes();
        if (!sendRaw(Crc16.append(t, crcMode))) {
            // 没连设备：回车照样要有反应——把这一行断开、记进历史、清掉行里内容。
            // 行里没字时也空一行，跟连着设备时按回车的观感一样。
            String cmdOff = lineBuf.toString().trim();
            if (!cmdOff.isEmpty()) {
                history.add(0, cmdOff);
                if (history.size() > 40) history.remove(history.size() - 1);
            }
            lineBuf.setLength(0);
            echoAhead.setLength(0);
            caretToEnd();
            mirrorClear();
            localNewline();
            return;
        }
        if (lineBuf.length() > 0) {
            String cmd = lineBuf.toString().trim();
            if (!cmd.isEmpty()) {
                history.add(0, cmd);
                if (history.size() > 40) history.remove(history.size() - 1);
            }
            lineBuf.setLength(0);
        }

        echoAhead.setLength(0);   // 回车后设备要重新输出提示符，别再拿旧字符去抵消
        caretToEnd();
        mirrorClear();
    }

    private void connect() {
        if (simMode) {
            connectSim();
            return;
        }
        if (usbMode) {
            connectUsb();
            return;
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter ba = bm == null ? null : bm.getAdapter();
        if (ba == null) {
            setStatus("这台设备没有蓝牙", p.warn);
            return;
        }
        try {
            BluetoothDevice dev = ba.getRemoteDevice(addr);
            ble = new BleLink(this, dev, bleListener);
            ble.connect();
        } catch (Throwable e) {
            setStatus("连接失败：" + e.getMessage(), p.warn);
        }
    }

    private void connectUsb() {
        if (usbMgr == null) usbMgr = (UsbManager) getSystemService(Context.USB_SERVICE);
        UsbDevice dev = null;
        if (usbMgr != null) {
            for (UsbDevice d : usbMgr.getDeviceList().values()) {
                if (d.getDeviceId() == usbDevId) {
                    dev = d;
                    break;
                }
                if (dev == null && d.getVendorId() == usbVid && d.getProductId() == usbPid) dev = d;
            }
        }
        if (dev == null) {
            setStatus("USB 适配器没插着", p.warn);
            return;
        }
        if (!usbMgr.hasPermission(dev)) {
            setStatus("没有 USB 访问权限，回首页重新点一次", p.warn);
            return;
        }
        if (usb != null) usb.close();
        usb = new UsbSerialLink(this, dev, usbBaud, linkListener);
        usb.connect();
    }

    /** 建立/重建虚拟设备链路（调试模式） */
    private void connectSim() {
        if (sim != null) sim.close();
        sim = new SimLink(simVendor, simModel, bleListener);
        sim.connect();
    }

    /** 当前正在用的链路（虚拟设备 / BLE / USB） */
    private Link curLink() {
        if (simMode) return sim;
        return usbMode ? usb : ble;
    }

    private final Link.Listener bleListener = new Link.Listener() {
        @Override
        public void onData(byte[] data) {
            if (bridge != null) bridge.send(data);
            feed(data);
        }

        @Override
        public void onState(String state, String detail) {
            if ("connected".equals(state)) {
                setStatus(detail, p.ok);
                startAutoLog();
            } else {
                if ("disconnected".equals(state) || "error".equals(state)) {
                    stopAutoLog();
                    stopRec(true);
                }
                setStatus(detail, p.warn);
            }
        }
    };

    private final Link.Listener linkListener = bleListener;

    private void feed(byte[] data) {
        if (data == null) return;
        if (selecting) {                     // 正在选字：先存着，退出选择再补上，别把选择打散
            holdBytes.write(data, 0, data.length);
            return;
        }
        String decoded = new String(data,
                java.nio.charset.Charset.forName(encoding == 1 ? "GBK" : "UTF-8"));
        raw.append(decoded);
        autoLogIn(decoded);
        recIn(decoded);
        if (raw.length() > 500000) raw.delete(0, raw.length() - 300000);
        if (hexView) {
            appendLocal(Hex.dump(data));
            return;
        }
        rxCount++;
        String s = decoded;
        if (streamPending.length() > 0) {
            s = streamPending.toString() + s;
            streamPending.setLength(0);
        }
        int used = processStream(s);
        if (used < s.length()) streamPending.append(s.substring(used));
        scheduleRender();
    }

    /**
     * 按真终端的规矩逐字落到屏幕上：可打印字符写在光标处（有字就盖掉、没字才插入），
     * 退格是「光标左移一格」、回车是「回到行首」，这样设备无论是回单个字符、
     * 重画后半行、还是整行重画，屏幕都只会显示一遍，不会叠。
     */
    private int processStream(String s) {
        // 设备没按套路回换行时，回声抑制别一直挂着把后面的真输出当回声吃掉
        if (lineLocked && SystemClock.uptimeMillis() - lineLockedAt > 1500) lineLocked = false;
        if (echoAhead.length() > 0 && SystemClock.uptimeMillis() - echoAheadAt > 1500) {
            echoAhead.setLength(0);      // 设备没回声（关了本地回显）：待抵消的字符作废，别拿去吃后面的真输出
        }
        if ((pendErase > 0 || pendArrowL > 0 || pendArrowR > 0)
                && SystemClock.uptimeMillis() - pendAt > 2000) {
            pendErase = 0;               // 设备压根不回擦除回声，台账作废，别去吞后面的真输出
            pendArrowL = 0;
            pendArrowR = 0;
            eraseEchoK = false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (SystemClock.uptimeMillis() < swallowUntil && (c == '\b' || c == 0x7F)) {
                if (pendErase > 0) pendErase--;   // 这条就是那格的擦除回声
                eraseSpacePending = true;         // 紧跟的那个空格一起吞：\b 空格 \b 是个三连
                continue;                         // 我们已经删过，别再让屏幕删第二次
            }
            if (SystemClock.uptimeMillis() < swallowUntil && c == ' ' && eraseSpacePending) {
                eraseSpacePending = false;
                continue;
            }
            eraseSpacePending = false;
            if (c == 0x1B) {
                int k = skipEscapeAt(s, i);
                if (k < 0) return i;                       // 转义序列被拆包，等下一包补全
                applyEscape(s, i, k);
                i = k;
                continue;
            }
            if (c == '\b' || c == 0x7F) {
                if (lineLocked) continue;        // 我们自己画的这一行，设备挪光标也别管
                int ls = lineStartPos();
                caretPos = Math.max(ownFloor(ls), caretPos - 1);
                continue;
            }
            if (lineLocked && c >= 0x20) {
                // 只吃掉"我们自己回显过的那几个字"，别一锁就把整行设备输出吞了
                if (echoAhead.length() > 0 && echoAhead.charAt(0) == c) {
                    echoAhead.deleteCharAt(0);
                    continue;
                }
                if (echoAhead.length() > 0) echoAhead.setLength(0);
                lineLocked = false;                  // 对不上了，后面的都是设备真实输出
            }
            if (c == '\r') {
                lineLocked = false;
                if (i + 1 >= s.length()) return i;         // 先别急，看下一包是不是 \r\n
                if (s.charAt(i + 1) == '\n') {
                    i++;
                    lineBreak();
                } else {
                    caretPos = lineStartPos();             // 单独一个 \r：回到行首重画
                    ownStart = -1;                         // 整行由设备重画，本地边界作废
                }
                continue;
            }
            if (c == '\n') {
                lineLocked = false;
                lineBreak();
                continue;
            }
            if (c == 0x07 || c == 0x00) continue;
            if (c == '\t') {
                int col = caretPos - lineStartPos();
                int n = 8 - (col % 8);
                for (int j = 0; j < n; j++) putChar(' ');
                continue;
            }
            eraseEchoK = false;      // 来了普通字符，说明擦除回声已经结束
            // 本地回显先显示过、设备又回了一遍的同一个字符，吃掉
            if (echoAhead.length() > 0 && echoAhead.charAt(0) == c) {
                echoAhead.deleteCharAt(0);
                continue;
            }
            if (echoAhead.length() > 0) echoAhead.setLength(0);
            putChar(c);
        }
        return s.length();
    }

    /** 在光标处写一个字：本行有字就覆盖，没有就插入 */
    private void putChar(char c) {
        if (caretPos < 0) caretPos = 0;
        if (caretPos > screen.length()) caretPos = screen.length();
        if (caretPos < screen.length() && screen.charAt(caretPos) != '\n') {
            screen.setCharAt(caretPos, c);
            caretPos++;
        } else {
            screen.insert(caretPos, c);
            caretPos++;
        }
        trimScreen();
    }

    /** 换行：光标先到行尾，再落到下一行行首 */
    private void lineBreak() {
        ownStart = -1;                        // 新的一行，先都是设备内容
        int le = lineEndPos();
        if (caretPos < le) caretPos = le;
        if (caretPos < screen.length() && screen.charAt(caretPos) == '\n') {
            caretPos++;
        } else {
            screen.insert(caretPos, '\n');
            caretPos++;
        }
        trimScreen();
    }

    /** ESC[K：把光标所在行后面的内容擦掉 */
    private void eraseToLineEnd() {
        int le = lineEndPos();
        if (le > caretPos) screen.delete(caretPos, le);
    }

    private int lineStartPos() {
        int k = screen.lastIndexOf("\n", Math.max(0, caretPos - 1));
        return k + 1;
    }

    private int lineEndPos() {
        int k = screen.indexOf("\n", Math.max(0, caretPos));
        return k < 0 ? screen.length() : k;
    }

    private void scheduleRender() {
        if (renderPosted) return;
        renderPosted = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                renderPosted = false;
                renderScreen();
                scrollToBottom();
            }
        }, 16);
    }

    private void trimScreen() {
        if (screen.length() <= 200000) return;
        int cut = screen.length() - 120000;
        int nl = screen.indexOf("\n", cut);          // 从整行下刀，别把一行劈开
        if (nl > 0) cut = nl + 1;
        if (cut <= 0) return;
        screen.delete(0, cut);
        caretPos = Math.max(0, caretPos - cut);
        ownStart = ownStart < 0 ? -1 : Math.max(0, ownStart - cut);
    }

    /** 不完整 ANSI 序列返回 -1，等下一包补全 */
    /**
     * 处理 CSI 序列：设备重画一行时常用「光标左移 / 上移 + 重写」，只顾着写字不跟着挪光标，
     * 回显就会一行行往下叠（按 ↑ 调历史命令最明显）。
     */
    private void applyEscape(String s, int i, int k) {
        if (s.charAt(i + 1) != '[') return;
        char fin = s.charAt(k);
        String body = s.substring(i + 2, k);
        int n = 0;                        // 没有参数就是 0：ESC[K 默认擦到行尾，不能当成 1
        int semi = body.indexOf(';');
        String p0 = semi >= 0 ? body.substring(0, semi) : body;
        try {
            if (p0.trim().length() > 0) n = Integer.parseInt(p0.trim());
        } catch (Throwable ignore) {
        }
        int step = Math.max(1, n);
        switch (fin) {
            case 'A':               // 上移
                moveCaretLine(-step);
                break;
            case 'B':               // 下移
                moveCaretLine(step);
                break;
            case 'C': {             // 右移
                if (pendArrowR > 0) {          // 是我们按 → 的回声，本地已经挪过
                    pendArrowR--;
                    pendAt = SystemClock.uptimeMillis();
                    eraseEchoK = false;
                    break;
                }
                int end = lineEndOf(caretPos);
                caretPos = Math.min(end, caretPos + step);
                break;
            }
            case 'D': {             // 左移（回声重画全靠它回到行首）
                if (pendErase > 0) {           // 我们删过一格，这条是擦除回声的左移，屏幕别跟着再挪
                    pendErase--;
                    pendAt = SystemClock.uptimeMillis();
                    eraseEchoK = true;
                    break;
                }
                if (pendArrowL > 0) {
                    pendArrowL--;
                    pendAt = SystemClock.uptimeMillis();
                    eraseEchoK = false;
                    break;
                }
                int start = lineStartOf(caretPos);
                caretPos = Math.max(ownFloor(start), caretPos - step);
                break;
            }
            case 'E':               // 到下面第 n 行行首
                moveCaretLine(step);
                caretPos = lineStartOf(caretPos);
                break;
            case 'F':               // 到上面第 n 行行首
                moveCaretLine(-step);
                caretPos = lineStartOf(caretPos);
                break;
            case 'G':               // 定位到本行第 n 列
                caretPos = Math.min(lineEndOf(caretPos), lineStartOf(caretPos) + step - 1);
                break;
            case 'K':               // 擦行：0/缺省 擦到行尾，1 擦到行首，2 整行
                if (eraseEchoK) {              // 擦除回声的后半截：本地已经删过
                    eraseEchoK = false;
                    break;
                }
                if (pendErase > 0) {           // 没配 ESC[D 的擦除回声，同样本地已经删过
                    pendErase--;
                    pendAt = SystemClock.uptimeMillis();
                    break;
                }
                eraseLine(n >= 2 ? 2 : (n == 1 ? 1 : 0));
                break;
            case 'J':               // 擦屏
                eraseDisplay(n >= 2 ? 2 : (n == 1 ? 1 : 0));
                break;
            default:
                break;              // H/f 这种绝对定位在带滚动的缓冲里没有意义，忽略
        }
    }

    private int lineStartOf(int pos) {
        int k = screen.lastIndexOf("\n", Math.max(0, pos - 1));
        return k + 1;
    }

    private int lineEndOf(int pos) {
        int k = screen.indexOf("\n", Math.max(0, pos));
        return k < 0 ? screen.length() : k;
    }

    /** 光标上下挪 n 行，尽量保持原来的列 */
    private void moveCaretLine(int delta) {
        int col = caretPos - lineStartOf(caretPos);
        int p = caretPos;
        if (delta < 0) {
            for (int t = 0; t < -delta; t++) {
                int start = lineStartOf(p);
                if (start <= 0) break;
                p = lineStartOf(start - 1);
            }
        } else {
            for (int t = 0; t < delta; t++) {
                int end = lineEndOf(p);
                if (end >= screen.length()) break;
                p = end + 1;
            }
        }
        int start = lineStartOf(p);
        caretPos = Math.min(lineEndOf(p), start + col);
    }

    /** ESC[K：0 擦到行尾，1 擦到行首（补空格），2 整行清掉 */
    private void eraseLine(int mode) {
        int ls = lineStartOf(caretPos);
        int start = ownFloor(ls);        // 提示符是设备画的，本地接管时不许擦掉它
        int end = lineEndOf(caretPos);
        if (mode == 2) {
            screen.delete(start, end);
            caretPos = start;
        } else if (mode == 1) {
            for (int p = start; p < caretPos && p < screen.length(); p++) {
                if (screen.charAt(p) != '\n') screen.setCharAt(p, ' ');
            }
        } else {
            if (end > caretPos) screen.delete(caretPos, end);
        }
    }

    /**
     * 本地接管本行时，这一行「设备自己画的」部分（提示符等）不归我们擦：
     * 返回可以删的最小位置。设备晚到的 \b / ESC[D / ESC[K 都不会再啃掉 <H3C> 这类提示符。
     */
    private int ownFloor(int lineStart) {
        if (!localEcho || ownStart < 0) return lineStart;
        if (lineStartOf(ownStart) != lineStart) return lineStart;   // 不在同一行，别乱套
        return Math.max(lineStart, Math.min(ownStart, lineEndOf(lineStart)));
    }

    /** ESC[J：0 从光标擦到屏幕末尾，1 从开头擦到光标，2 全部清空 */
    private void eraseDisplay(int mode) {
        if (mode == 2) {
            screen.setLength(0);
            caretPos = 0;
            ownStart = -1;
        } else if (mode == 1) {
            for (int p = 0; p < caretPos && p < screen.length(); p++) {
                if (screen.charAt(p) != '\n') screen.setCharAt(p, ' ');
            }
        } else if (caretPos < screen.length()) {
            screen.delete(caretPos, screen.length());
        }
        trimScreen();
    }

    private int skipEscapeAt(String s, int i) {
        if (i + 1 >= s.length()) return -1;
        char n = s.charAt(i + 1);
        if (n == '[') {
            int k = i + 2;
            while (k < s.length()) {
                char c = s.charAt(k);
                if (c >= 0x40 && c <= 0x7E) return k;
                k++;
            }
            return -1;
        }
        if (n == ']') {
            int k = i + 2;
            while (k < s.length()) {
                char c = s.charAt(k);
                if (c == 0x07) return k;
                if (c == 0x1B && k + 1 < s.length() && s.charAt(k + 1) == '\\') return k + 1;
                k++;
            }
            return -1;
        }
        return i + 1;
    }

    private void caretToEnd() {
        caretPos = screen.length();
        renderScreen();
    }

    private void caretLeft() {
        if (caretPos > 0) caretPos--;
        renderScreen();
    }

    private void caretRight() {
        if (caretPos < screen.length()) caretPos++;
        renderScreen();
    }

    private void scrollToBottom() {
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /** 上屏：光标处那一格涂个底色，不插字符，所以字不会跟着错位 */
    private void renderScreen() {
        if (output == null || selecting) return;
        if (hexView) {
            output.setText(screen.toString());
            return;
        }
        if (caretPos < 0) caretPos = 0;
        if (caretPos > screen.length()) caretPos = screen.length();
        SpannableStringBuilder sb = new SpannableStringBuilder(screen);
        if (caretPos >= sb.length()) sb.append(' ');
        if (caretOn) {
            sb.setSpan(new BackgroundColorSpan(0x664F8CFF), caretPos, caretPos + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        output.setText(sb);
    }

    private void startCaret() {
        if (caretRunning) return;
        caretRunning = true;
        caretOn = true;
        ui.postDelayed(caretBlink, 520);
    }

    private void stopCaret() {
        caretRunning = false;
        ui.removeCallbacks(caretBlink);
    }

    /** 终端页是否保持常亮：默认开，可在设置里关掉 */
    private boolean keepAwake() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean("keepAwake", true);
    }

    /** FLAG_KEEP_SCREEN_ON 只挡住「自动熄屏 → 自动锁屏」，按电源键主动锁屏是系统行为，拦不了 */
    private void applyKeepAwake() {
        try {
            if (keepAwake()) {
                getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        } catch (Throwable ignore) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyKeepAwake();
        startCaret();
        // 面板还开着就回前台：把系统自动拉起来的输入法再收回去，别把界面整体顶上去
        if (sheetView != null) {
            setImePolicy(true);
            hideKeyboard();
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (sheetView != null) hideKeyboard();
                }
            }, 220);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopCaret();
    }

    /** 整段追加（hex 显示、日志回显这类，不需要终端语义） */
    private void appendLocal(String s) {
        if (s == null || s.length() == 0) return;
        if (caretPos > screen.length()) caretPos = screen.length();
        if (caretPos < 0) caretPos = 0;
        screen.insert(caretPos, s);
        caretPos += s.length();
        trimScreen();
        renderScreen();
        scrollToBottom();
    }

    /** 没连设备时也要把行断开：不然一串快捷命令全堆在一行，看不出哪条敲错了 */
    private void localNewline() {
        if (caretPos < 0) caretPos = 0;
        if (caretPos > screen.length()) caretPos = screen.length();
        screen.insert(caretPos, "\n");
        caretPos += 1;
        lineLocked = false;
        Link l = curLink();
        if (l == null || !l.isConnected()) echoAhead.setLength(0);
        trimScreen();
        renderScreen();
        scrollToBottom();
    }

    /** 本地回显打字：自己画一份，并记下来等设备回声时抵消 */
    private void echoText(String s) {
        lineLocked = true;                    // 这一行由我们画，设备的回声整个丢掉
        lineLockedAt = SystemClock.uptimeMillis();
        if (caretPos < 0) caretPos = 0;
        if (caretPos > screen.length()) caretPos = screen.length();
        if (ownStart < 0) ownStart = caretPos;   // 每行第一次打字时定下边界，之后不再往左挪
        for (int i = 0; i < s.length(); i++) {
            if (caretPos < 0) caretPos = 0;
            if (caretPos > screen.length()) caretPos = screen.length();
            screen.insert(caretPos, s.charAt(i));   // 打字是插入，不是覆盖
            caretPos++;
        }
        trimScreen();
        echoAhead.append(s);
        echoAheadAt = SystemClock.uptimeMillis();
        if (echoAhead.length() > 400) echoAhead.delete(0, echoAhead.length() - 200);
        renderScreen();
        scrollToBottom();
    }

    /** 本地回显退格：自己删掉光标前一个字 */
    private void echoErase(int n) {
        boolean changed = false;
        for (int i = 0; i < n; i++) {
            if (echoAhead.length() > 0) echoAhead.deleteCharAt(echoAhead.length() - 1);
            if (caretPos <= 0) break;
            if (ownStart >= 0 && caretPos <= ownStart) break;   // 提示符是设备画的，删不掉
            if (screen.charAt(caretPos - 1) == '\n') break;
            screen.deleteCharAt(caretPos - 1);
            caretPos--;
            changed = true;
        }
        if (changed) {
            renderScreen();
            scrollToBottom();
        }
    }

    private void setStatus(String s, int color) {
        status.setText(s);
        status.setTextColor(color);
        if (statusDot != null) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color);
            statusDot.setBackground(d);
        }
    }

    /** 文本 -> 字节：换行转 CR，然后追加结尾符与校验 */
    private void typeText(String s) {
        if (TextUtils.isEmpty(s)) return;
        // 多行文本（粘贴进来的命令）必须「发一行 → 补回车 → 再发下一行」，
        // 以前是先把所有回车发掉、最后才发文字，结果几条命令在设备那儿串成了一条
        if (s.indexOf('\n') < 0 && s.indexOf('\r') < 0) {
            sendTextSeg(s);          // 没有换行（手敲、硬件键盘）：立刻发，不加延迟
            return;
        }
        final List<String> segs = new ArrayList<String>();
        StringBuilder seg = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') i++;
                if (seg.length() > 0) {
                    segs.add(seg.toString());
                    seg.setLength(0);
                }
                segs.add("\n");
                continue;
            }
            seg.append(c);
        }
        if (seg.length() > 0) segs.add(seg.toString());
        stepType(segs, 0);
    }

    /** 一段一段往下发，中间留 60ms，给设备留出执行和回提示符的时间 */
    private void stepType(final List<String> segs, final int at) {
        if (at >= segs.size()) return;
        String seg = segs.get(at);
        if ("\n".equals(seg)) doEnter();
        else if (seg.length() > 0) sendTextSeg(seg);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                stepType(segs, at + 1);
            }
        }, 60);
    }

    private void sendTextSeg(String t) {
        byte[] body = t.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        if (!sendRaw(Crc16.append(body, crcMode))) return;
        lineBuf.append(t);
        if (localEcho) echoText(t);
    }

    /** 退格：一处收口，输入法删除键、功能键、硬件退格都走这里 */
    private void backspace() {
        // 先发再改屏幕：发不出去就一个字都不动，免得「屏幕删了、设备没删」
        // 用 0x08（BS）而不是 0x7F（DEL）：H3C/华为这类命令行认退格键是 BS，
        // Mac 版一直发 BS 在用同一台交换机上是好的，安卓这边跟着一致
        if (!sendRaw(new byte[]{0x08})) return;
        // 只有本地已经画了这一行，才需要把设备的擦除回声吞掉；
        // 关了「打字立刻上屏」时这一行是设备画的，它的 \b 必须照单全收，否则屏幕删不掉
        if (localEcho) {
            pendErase++;
            pendAt = SystemClock.uptimeMillis();
            swallowUntil = SystemClock.uptimeMillis() + 700;
        }
        if (lineBuf.length() > 0) lineBuf.deleteCharAt(lineBuf.length() - 1);
        mirrorDel();
        if (!localEcho) return;                 // 没接管本行：设备自己回显、自己处理退格，本地不动
        if (ownStart < 0) return;              // 本行还没打过字：提示符是设备画的，退格不能删它
        if (caretPos <= ownStart) return;       // 光标已经压在提示符边上了
        echoErase(1);
    }

    /** 输入框里保持一份镜像文本，输入法才知道「有内容可删」，退格键才会真的发事件 */
    private void mirrorAppend(String s) {
        if (capture == null || s == null || s.length() == 0) return;
        try {
            android.text.Editable e = capture.getText();
            e.append(s);
            if (e.length() > 240) e.delete(0, e.length() - 240);
            capture.setSelection(e.length());
        } catch (Throwable ignore) {
        }
    }

    private void mirrorDel() {
        if (capture == null) return;
        try {
            android.text.Editable e = capture.getText();
            if (e.length() > 0) e.delete(e.length() - 1, e.length());
            capture.setSelection(e.length());
        } catch (Throwable ignore) {
        }
    }

    private void mirrorClear() {
        if (capture == null) return;
        try {
            capture.setText("");
        } catch (Throwable ignore) {
        }
    }

    /** 未连接时要不要弹「还没连上」的提示（设置里可关） */
    private boolean promptNoConn() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean("promptNoConn", true);
    }

    /** 发字节；返回 false 表示这次没送出去（没连上 / 链路拒收），调用方别再本地假动 */
    private boolean sendRaw(byte[] data) {
        if (data == null || data.length == 0) return false;
        final Link l = curLink();
        if (l == null || !l.isConnected()) {
            if (promptNoConn() && !quietNoConn) toast("还没连上，等状态变成「通道就绪」再输入");
            return false;
        }
        boolean ok = l.send(data);
        if (ok && bridge != null) bridge.send(data);
        return ok;
    }

    private void sendBytesDirect(byte[] data) {
        if (data == null || data.length == 0) return;
        sendRaw(data);
    }

    /** 底部设置面板：紧凑分组，跟着主题配色 */
    private void showMenu(View anchor) {
        showSheet();
    }

    private boolean sheetGlass;
    /** 下一个弹层贴底（快捷命令这种要一边看终端一边连点的） */
    private boolean sheetBottom;
    /** 最近一次量到的软键盘高度（px），快捷面板直接按这个高度铺满键盘那块 */
    private int kbH;
    /** 本次弹层临时收起了键盘，关掉时要还回去 */
    private boolean sheetKbHidden;
    /** 当前弹层高度固定（快捷面板），不跟着内容收窄 */
    private boolean sheetFixedH;
    /** 这一次弹层的最大高度（px），0 表示按原来的比例算 */
    private int sheetCapPx;
    /** 小菜单（命令操作、厂商操作）居中显示，不贴顶也不贴底 */
    private boolean sheetCenter;
    /** 贴底但高度按内容收（账号密码面板），内容少就不占满键盘那条 */
    private boolean sheetFit;
    /** 贴底但保留键盘（比如带输入框的小面板，要边输入边看） */
    private boolean sheetKeepIme;
    /** 关闭当前面板后回到哪个面板（命令操作菜单关掉就回快捷命令列表） */
    private Runnable sheetDismissTo;
    /** 面板盖住键盘那条时，把主界面底部垫起来，让底下的布局一点都不动 */
    private LinearLayout rootView;
    private int rootPadBottom = -1;
    private float sheetMax = 1f;         // 面板最多占可用高度的比例
    private float sheetCur = 1f;          // 当前面板是否半透明风格

    private int glassCard() {
        return Palette.isLight(this) ? 0xD9FFFFFF : 0xD9121A28;
    }

    private int glassField() {
        return Palette.isLight(this) ? 0x8CFFFFFF : 0x33FFFFFF;
    }

    private int fieldBg() {
        return sheetGlass ? glassField() : p.field;
    }

    private View sheetView;
    private ScrollView sheetScroll;

    // 命令编辑：一条命令一个输入框
    private CmdBox cmdBox;
    private EditText cmdNameField;
    private TextView cmdAddBtn;

    /** 只读时点一下被省略号截断的命令：整条展开看全；再点一下收回去 */
    private void toggleCmdExpand(EditText e) {
        boolean expanded = !e.isSingleLine();
        if (!expanded) {
            CharSequence txt = e.getText();
            if (txt == null || txt.length() == 0) return;
            float need = android.text.Layout.getDesiredWidth(txt, e.getPaint());
            int avail = e.getWidth() - e.getPaddingLeft() - e.getPaddingRight();
            if (avail <= 0 || need <= avail) return;   // 本来就放得下，点一下不用变化
        }
        ViewGroup.LayoutParams lp = e.getLayoutParams();
        if (expanded) {
            e.setSingleLine(true);
            e.setEllipsize(TextUtils.TruncateAt.END);
            e.setPadding(dp(10), dp(5), dp(10), dp(5));
            lp.height = dp(38);
        } else {
            e.setSingleLine(false);
            e.setEllipsize(null);
            e.setMaxLines(1000);
            e.setPadding(dp(10), dp(6), dp(10), dp(6));
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        e.setLayoutParams(lp);
    }

    /** 整理关：命令只读，只能上下滑动看；整理开：能改内容、能拖顺序 */
    private void setEditable(EditText e, boolean on) {
        e.setEnabled(on);                // 只读时禁用：触摸不再被输入框吃掉，交给整行
        e.setFocusable(on);
        e.setFocusableInTouchMode(on);
        e.setClickable(on);
        e.setLongClickable(false);
        e.setCursorVisible(on);
        if (on) {
            // 整理打开：能编辑了，先把展开的行收回去
            ViewGroup.LayoutParams lp = e.getLayoutParams();
            if (lp != null && !e.isSingleLine()) {
                e.setSingleLine(true);
                e.setEllipsize(TextUtils.TruncateAt.END);
                e.setPadding(dp(10), dp(5), dp(10), dp(5));
                lp.height = dp(38);
                e.setLayoutParams(lp);
            }
        }
    }

    private void applyTidyEnabled(boolean on) {
        if (cmdNameField != null) setEditable(cmdNameField, on);
        if (cmdAddBtn != null) {
            cmdAddBtn.setEnabled(on);
            cmdAddBtn.setAlpha(on ? 1f : 0.4f);
        }
        if (cmdBox != null) {
            for (int i = 0; i < cmdBox.getChildCount(); i++) {
                View row = cmdBox.getChildAt(i);
                if (!(row instanceof LinearLayout)) continue;
                LinearLayout r = (LinearLayout) row;
                r.setClickable(!on);
                for (int j = 0; j < r.getChildCount(); j++) {
                    View c = r.getChildAt(j);
                    if (c instanceof EditText) {
                        setEditable((EditText) c, on);
                    } else {
                        c.setEnabled(on);                 // × 也一起关掉
                        c.setAlpha(on ? 1f : 0.4f);
                    }
                }
            }
        }
        if (!on) {
            hideKeyboard();
            if (cmdBox != null) cmdBox.clearFocus();
            if (cmdNameField != null) cmdNameField.clearFocus();
        }
    }
    private final List<EditText> cmdFields = new ArrayList<EditText>();
    /** 命令框内容变了要回调（编辑弹窗里用来重算「发送前确认」默认值）；别处为 null */
    private Runnable cmdAskSync;
    private LinearLayout sheetList;
    /** 面板本身（竖向 LinearLayout）：加在它末尾的东西固定在底部，不跟内容滚 */
    private LinearLayout sheetPanel;

    /** 宿主高度变了：按新可用高度重新给面板定高 */
    /** 面板要原地盖住键盘那条：键盘收起后主界面会变高，这里补上同高的底边距把它钉住 */
    private void freezeForSheet() {
        if (rootView == null) return;
        int band = kbH > 0 ? kbH : (int) (getResources().getDisplayMetrics().heightPixels * 0.44f);
        if (rootPadBottom < 0) rootPadBottom = rootView.getPaddingBottom();
        rootView.setPadding(rootView.getPaddingLeft(), rootView.getPaddingTop(),
                rootView.getPaddingRight(), rootPadBottom + band);
    }

    private void unfreezeSheet() {
        if (rootView == null || rootPadBottom < 0) return;
        rootView.setPadding(rootView.getPaddingLeft(), rootView.getPaddingTop(),
                rootView.getPaddingRight(), rootPadBottom);
        rootPadBottom = -1;
    }

    private void relayoutSheet() {
        if (sheetFixedH) return;   // 快捷面板高度按键盘那条固定，不随内容/键盘变化
        if (sheetScroll == null || sheetList == null || host == null) return;
        int avail = host.getHeight();
        if (avail <= 0) return;
        int content = sheetList.getHeight();
        if (content <= 0) return;
        int max = Math.max(dp(120), (int) ((avail - dp(44)) * sheetCur));
        if (sheetCapPx > 0 && max > sheetCapPx) max = Math.max(dp(160), sheetCapPx);
        ViewGroup.LayoutParams lp = sheetScroll.getLayoutParams();
        int h = Math.min(content, max);
        if (h != lp.height) {
            lp.height = h;
            sheetScroll.setLayoutParams(lp);
        }
    }

    /** 面板开着时窗口别自动弹输入法；关掉后恢复成「进来就能敲」 */
    private void setImePolicy(boolean hidden) {
        int base = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        getWindow().setSoftInputMode(base | (hidden
                ? android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                : android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE));
    }

    /** 面板标题栏那颗 ‹ 的动作，系统返回键跟它走（能逐级退回，不是一刀关掉） */
    private Runnable sheetBack;
    /** 当前盖在面板上的确认卡，返回键先把它撤掉 */
    private View confirmLayer;

    private void dismissSheet() {
        Runnable back = sheetDismissTo;
        sheetDismissTo = null;
        sheetBack = null;
        logSheet = null;
        boolean onlyRemove = back != null;
        if (sheetView != null && host != null) {
            host.removeView(sheetView);
            sheetView = null;
        }
        sheetScroll = null;
        sheetList = null;
        sheetPanel = null;
        toolRowsBox = null;
        sheetFixedH = false;
        sheetCapPx = 0;
        if (onlyRemove) {
            back.run();
            return;
        }
        // 面板盖着的时候键盘是收着的，但要等确认真的关了才还回去：
        // 面板里点「返回上一级」也是先 dismiss 再开新面板，那会儿不能把键盘叫出来
        if (sheetKbHidden) {
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (sheetView != null) return;   // 还开着别的面板，键盘继续收着
                    unfreezeSheet();
                    sheetKbHidden = false;
                    setImePolicy(false);
                    focusInput();
                }
            }, 180);
        } else {
            unfreezeSheet();
            setImePolicy(false);
        }
    }

    private interface Str {
        String get();
    }

    private void showSheet() {
        sheetGlass = false;
        sheetMax = 0.72f;
        loadQuick();
        LinearLayout list = openSheet("设置");
        LinearLayout g;

        g = sheetGroup(list, "显示");
        sheetRow(g, Palette.isLight(this) ? "sun" : "moon", "外观",
                new Str() {
                    @Override
                    public String get() {
                        return Palette.isLight(TerminalActivity.this) ? "浅色" : "深色";
                    }
                }, true, new Runnable() {
                    @Override
                    public void run() {
                        Palette.setLight(TerminalActivity.this, !Palette.isLight(TerminalActivity.this));
                        recreate();
                    }
                });
        sheetFontRow(g);
        sheetRow(g, "grid", "工具栏", null, true, new Runnable() {
            @Override
            public void run() {
                showToolbarSheet();
            }
        });
        sheetRow(g, "hash", "编码", new Str() {
            @Override
            public String get() {
                return encoding == 1 ? "GBK" : "UTF-8";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                encoding = encoding == 1 ? 0 : 1;
                save("enc", encoding);
                toast("编码：" + (encoding == 1 ? "GBK" : "UTF-8"));
            }
        });
        if (usbMode) {
            sheetRow(g, "usb", "波特率", new Str() {
                @Override
                public String get() {
                    return String.valueOf(usbBaud);
                }
            }, true, new Runnable() {
                @Override
                public void run() {
                    showBaudPick();
                }
            });
        }
        if (simMode) {
            sheetRow(g, "chip", "虚拟设备", new Str() {
                @Override
                public String get() {
                    return ("h3c".equalsIgnoreCase(simVendor) ? "华三 " : "华为 ")
                            + (simModel == null ? "Comware" : simModel);
                }
            }, false, new Runnable() {
                @Override
                public void run() {
                    toast("调试模式：输出由 App 内置引擎生成，不发往任何硬件");
                }
            });
        }
        sheetSwitch(g, "enter", "打字立刻上屏",
                "本机先把字画在屏幕上，不等设备回显。打字要等一会儿才冒出来、或者字符老是漏一个的时候打开；开着要是提示符重复出现，就关掉。",
                localEcho, false, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                localEcho = on;
                lineLocked = false;
                getSharedPreferences("bleterm", MODE_PRIVATE).edit().putBoolean("own", on).apply();
            }
        });

        sheetSwitch(g, "keyboard", "输入法默认英文", imeEnglish(), false, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                getSharedPreferences("bleterm", MODE_PRIVATE).edit().putBoolean("imeEn", on).apply();
                applyImeType();
            }
        });

        sheetSwitch(g, "screen", "屏幕常亮（终端页不熄屏）", keepAwake(), false, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                        .putBoolean("keepAwake", on).apply();
                applyKeepAwake();
                toast(on ? "终端页保持常亮，不会自动熄屏" : "已恢复系统熄屏");
            }
        });

        g = sheetGroup(list, "接收");
        sheetSwitch(g, "grid", "Hex 显示", hexView, false, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                hexView = on;
                renderScreen();
                updateTip();
            }
        });

        g = sheetGroup(list, "发送");
        sheetRow(g, "hash", "发送 Hex…", null, true, new Runnable() {
            @Override
            public void run() {
                showHexSheet();
            }
        });
        sheetRow(g, "enter", "结尾符", new Str() {
            @Override
            public String get() {
                return termName();
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                term = (term + 1) % 4;
                save("term", term);
            }
        });
        sheetRow(g, "check", "校验", new Str() {
            @Override
            public String get() {
                return crcName();
            }
        }, false, new Runnable() {
            @Override
            public void run() {
                crcMode = (crcMode + 1) % 3;
            }
        });
        sheetSwitch(g, "info", "未连接时弹出提示", promptNoConn(), false, new SwitchView.OnChange() {
            @Override
            public void onChange(boolean on) {
                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                        .putBoolean("promptNoConn", on).apply();
            }
        });

        g = sheetGroup(list, "会话");
        sheetRow(g, "bolt", "快捷命令", new Str() {
            @Override
            public String get() {
                return quickCmds.size() + " 条";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                showQuickSheet();
            }
        });
        sheetRow(g, "clock", "历史命令", new Str() {
            @Override
            public String get() {
                return history.size() + " 条";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                showHistory();
            }
        });
        sheetRow(g, "screen", "清屏", null, true, new Runnable() {
            @Override
            public void run() {
                screen.setLength(0);
                ownStart = -1;
                caretPos = 0;
                echoAhead.setLength(0);
                renderScreen();
            }
        });
        sheetRow(g, "doc", "保存日志", null, true, new Runnable() {
            @Override
            public void run() {
                showSaveLogSheet();
            }
        });
        if (recFile != null) {
            String nm = recTitle.length() > 18 ? recTitle.substring(0, 18) + "…" : recTitle;
            sheetRow(g, "clock", "结束记录并保存：" + nm, null, false, new Runnable() {
                @Override
                public void run() {
                    stopRec(false);
                    dismissSheet();
                    showSheet();
                }
            });
        } else if (recArmed) {
            sheetRow(g, "clock", "等待下条命令开始记录（点一下取消）", null, false, new Runnable() {
                @Override
                public void run() {
                    cancelRecArm();
                    dismissSheet();
                    showSheet();
                }
            });
        }
        sheetRow(g, "list", "日志记录", new Str() {
            @Override
            public String get() {
                return logIndex().size() + " 条";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                showLogsSheet();
            }
        });
        sheetRow(g, "share", "局域网共享", new Str() {
            @Override
            public String get() {
                return bridge == null ? "关" : "开";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                toggleBridge();
            }
        });
        if (!usbMode && !simMode) {
            sheetRow(g, "swap", "收发通道", null, true, new Runnable() {
                @Override
                public void run() {
                    pickChannels();
                }
            });
        }
        sheetRow(g, "refresh", "重新连接", null, false, new Runnable() {
            @Override
            public void run() {
                setStatus("正在重连…", p.warn);
                if (simMode) {
                    connectSim();
                } else if (usbMode) {
                    connectUsb();
                } else if (ble != null) {
                    ble.connect();
                }
            }
        });

        tail(list);
    }

    private void showBaudPick() {
        LinearLayout list = openSheet("USB 波特率", new Runnable() {
            @Override
            public void run() {
                showSheet();
            }
        });
        LinearLayout g = sheetGroup(list, "改完立即重连");
        for (int i = 0; i < UsbSerialLink.BAUDS.length; i++) {
            final int b = UsbSerialLink.BAUDS[i];
            sheetRow(g, b == usbBaud ? "check" : "hash", b + "",
                    null, false, new Runnable() {
                        @Override
                        public void run() {
                            usbBaud = b;
                            save("usbBaud", b);
                            dismissSheet();
                            toast("波特率 " + b + "，正在重连");
                            if (b != 0) {
                                ui.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        connectUsb();
                                    }
                                }, 160);
                            }
                        }
                    });
        }
        tail(list);
    }

    private void updateTip() {
        if (tip == null) return;
        tip.setText(hexView ? "Hex 显示：接收按 16 字节一行展示" : "点屏幕打字 · TAB 补全 · 双指缩放");
    }

    private void tail(LinearLayout list) {
        View v = new View(this);
        list.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));
    }

    /** 分组：小标题 + 一张浅底卡片 */
    private LinearLayout sheetGroup(LinearLayout parent, String title) {
        if (title != null && title.length() > 0) {
            TextView t = label(title, 10, p.hint, true);
            t.setLetterSpacing(0.06f);
            t.setPadding(dp(16), dp(12), dp(16), dp(6));
            parent.addView(t);
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, fieldBg(), 15));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        clp.rightMargin = dp(8);
        parent.addView(card, clp);
        return card;
    }

    private void sheetDivider(LinearLayout card) {
        View v = new View(this);
        v.setBackgroundColor(p.line);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(42);
        card.addView(v, lp);
    }

    /** 菜单行：图标 + 名称 + 右侧值；点一下执行，执行完值会自动刷新 */
    private void sheetRow(LinearLayout card, String icon, String title,
                          final Str value, boolean next, final Runnable act) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setBackground(Ui.tap(this, p, 0, 12));

        row.addView(new IconView(this, icon, p.accent),
                new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        row.addView(label(title, 13, p.text, false), tlp);

        final TextView val;
        if (value != null) {
            val = label(value.get(), 11.5f, act == null ? p.sub : p.accent, act != null);
            row.addView(val);
        } else {
            val = null;
        }
        if (act != null && value == null) {
            FrameLayout chev = miniBtn("chev", p.hint, 22);
            chev.setClickable(false);
            LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(dp(22), dp(22));
            chlp.leftMargin = dp(2);
            row.addView(chev, chlp);
        }
        if (act != null) {
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    act.run();
                    if (val != null) val.setText(value.get());
                }
            });
        }
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        if (next) sheetDivider(card);
    }

    /** 开关行：右侧是滑动的开关 */
    private void sheetSwitch(LinearLayout card, String icon, String title, boolean on,
                             boolean next, final SwitchView.OnChange cb) {
        sheetSwitch(card, icon, title, null, on, next, cb);
    }

    /** 带副标题的开关行：一行说不清的时候，下面补一句人话 */
    private void sheetSwitch(LinearLayout card, String icon, String title, String sub, boolean on,
                             boolean next, final SwitchView.OnChange cb) {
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        if (next) sheetDivider(card);
    }

    /** 字号行：图标 + 名称 + − n ＋ */
    private void sheetFontRow(LinearLayout card) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(10), 0);

        row.addView(new IconView(this, "font", p.accent),
                new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(10);
        row.addView(label("字号", 13, p.text, false), tlp);

        final TextView val = label(String.valueOf(fontSize), 11.5f, p.sub, true);
        val.setGravity(Gravity.CENTER);

        FrameLayout minus = new FrameLayout(this);
        minus.setBackground(Ui.tap(this, p, p.card, 13, p.stroke));
        IconView mi = new IconView(this, "minus", p.text);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(12), dp(12));
        mlp.gravity = Gravity.CENTER;
        minus.addView(mi, mlp);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fontSize = Math.max(8, fontSize - 1);
                output.setTextSize(fontSize);
                save("font", fontSize);
                val.setText(String.valueOf(fontSize));
            }
        });

        FrameLayout plus = new FrameLayout(this);
        plus.setBackground(Ui.tap(this, p, p.card, 13, p.stroke));
        IconView pi = new IconView(this, "plus", p.text);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(12), dp(12));
        plp.gravity = Gravity.CENTER;
        plus.addView(pi, plp);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fontSize = Math.min(40, fontSize + 1);
                output.setTextSize(fontSize);
                save("font", fontSize);
                val.setText(String.valueOf(fontSize));
            }
        });

        row.addView(minus, new LinearLayout.LayoutParams(dp(28), dp(28)));
        row.addView(val, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(plus, new LinearLayout.LayoutParams(dp(28), dp(28)));

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        sheetDivider(card);
    }

    private void showHexSheet() {
        sheetGlass = false;
        LinearLayout list = openSheet("发送 Hex");
        sheetHint(list, "字节用空格或逗号分隔，例如 48 65 6C 6C 6F");

        final EditText et = new EditText(this);
        et.setHint("48 65 6C 6C 6F");
        et.setHintTextColor(p.hint);
        et.setTextColor(p.text);
        et.setTextSize(14);
        et.setTypeface(Typeface.MONOSPACE);
        et.setBackground(Ui.box(this, p.field, 12, p.stroke));
        et.setPadding(dp(12), dp(11), dp(12), dp(11));
        et.setSingleLine(true);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = dp(12);
        elp.rightMargin = dp(12);
        list.addView(et, elp);

        TextView note = label("结尾符（" + termName() + "）与校验会按当前设置自动追加", 10, p.hint, false);
        note.setPadding(dp(16), dp(8), dp(16), 0);
        list.addView(note);

        TextView send = new TextView(this);
        send.setText("发送");
        send.setTextSize(13.5f);
        send.setTextColor(p.onAccent);
        send.setTypeface(Typeface.DEFAULT_BOLD);
        send.setGravity(Gravity.CENTER);
        send.setBackground(Ui.tap(this, p, p.accent, 13));
        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                byte[] b = Hex.parse(et.getText().toString());
                if (b == null) {
                    toast("Hex 格式不对，字节数需为偶数");
                    return;
                }
                sendBytesDirect(Crc16.append(b, crcMode));
                dismissSheet();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        slp.leftMargin = dp(12);
        slp.rightMargin = dp(12);
        slp.topMargin = dp(14);
        list.addView(send, slp);
        tail(list);

        et.requestFocus();
    }

    private void save(String k, int v) {
        getSharedPreferences("bleterm", MODE_PRIVATE).edit().putInt(k, v).apply();
    }

    private String termName() {
        return term == 0 ? "无" : term == 1 ? "CR" : term == 2 ? "LF" : "CRLF";
    }

    private String crcName() {
        return crcMode == 0 ? "关" : crcMode == 1 ? "CRC16-Modbus" : "CRC16-CCITT";
    }

    private LinearLayout emptyState(String icon, String title, String hint) {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(dp(20), dp(26), dp(20), dp(18));
        empty.addView(new IconView(this, icon, p.hint),
                new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView l1 = label(title, 12.5f, p.text, false);
        l1.setGravity(Gravity.CENTER);
        l1.setPadding(0, dp(10), 0, 0);
        empty.addView(l1);
        TextView l2 = label(hint, 10.5f, p.hint, false);
        l2.setGravity(Gravity.CENTER);
        l2.setLineSpacing(dp(3), 1f);
        l2.setPadding(0, dp(6), 0, 0);
        empty.addView(l2);
        return empty;
    }

    private void showHistory() {
        sheetGlass = false;
        LinearLayout list = openSheet("历史命令");
        if (history.isEmpty()) {
            list.addView(emptyState("clock", "还没有发过命令", "在终端里敲一条并回车，就会记在这里"));
            return;
        }
        sheetHint(list, "点一条直接发出去 · 长按可以复制");

        LinearLayout g = sheetGroup(list, "");
        for (int i = 0; i < history.size(); i++) {
            final String cmd = history.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), 0, dp(12), 0);
            row.setBackground(Ui.tap(this, p, 0, 12));

            TextView t = label(cmd, 12, p.text, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(t, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            FrameLayout chev = miniBtn("enter", p.hint, 24);
            chev.setClickable(false);
            row.addView(chev, new LinearLayout.LayoutParams(dp(24), dp(24)));

            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissSheet();
                    typeText(cmd);
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    copyToClip(cmd);
                    return true;
                }
            });

            g.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
            if (i < history.size() - 1) sheetDivider(g);
        }

        TextView clear = label("清空历史", 12, p.danger, true);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(14), 0, dp(4));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                history.clear();
                dismissSheet();
                toast("历史已清空");
            }
        });
        list.addView(clear);
        tail(list);
    }

    private void toggleBridge() {
        if (bridge != null) {
            bridge.close();
            bridge = null;
            toast("已停止局域网共享");
            return;
        }
        final int port = 8888;
        bridge = TcpLink.server(port, new Link.Listener() {
            @Override
            public void onData(byte[] data) {
                final Link l = curLink();
                if (l != null && l.isConnected()) l.send(data);
                appendLocal("\n远程> " + Hex.clean(data));
            }

            @Override
            public void onState(String state, String detail) {
                if (tip != null) tip.setText("共享：" + detail);
            }
        });
        bridge.start();

        sheetGlass = false;
        LinearLayout list = openSheet("局域网共享");
        sheetHint(list, "同事在电脑上用 TCP 客户端连这台手机，就能一起看、一起敲");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.box(this, fieldBg(), 14));
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(14), dp(16), dp(14), dp(16));

        TextView ip = label(firstIp() + " : " + port, 18, p.accent, true);
        ip.setTypeface(Typeface.MONOSPACE);
        ip.setGravity(Gravity.CENTER);
        card.addView(ip);

        TextView cmd = label("nc " + firstIp() + " " + port, 10.5f, p.hint, false);
        cmd.setTypeface(Typeface.MONOSPACE);
        cmd.setGravity(Gravity.CENTER);
        cmd.setPadding(0, dp(8), 0, 0);
        card.addView(cmd);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(10);
        clp.rightMargin = dp(10);
        list.addView(card, clp);

        TextView copyIp = new TextView(this);
        copyIp.setText("复制连接命令");
        copyIp.setTextSize(13);
        copyIp.setTextColor(p.onAccent);
        copyIp.setTypeface(Typeface.DEFAULT_BOLD);
        copyIp.setGravity(Gravity.CENTER);
        copyIp.setBackground(Ui.tap(this, p, p.accent, 13));
        copyIp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClip("nc " + firstIp() + " " + port);
            }
        });
        LinearLayout.LayoutParams bplp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        bplp.leftMargin = dp(10);
        bplp.rightMargin = dp(10);
        bplp.topMargin = dp(10);
        list.addView(copyIp, bplp);

        TextView stop = label("停止共享", 12, p.danger, true);
        stop.setGravity(Gravity.CENTER);
        stop.setPadding(0, dp(14), 0, dp(6));
        stop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bridge != null) {
                    bridge.close();
                    bridge = null;
                }
                dismissSheet();
                toast("已停止局域网共享");
            }
        });
        list.addView(stop);
        tail(list);
    }

    private String firstIp() {
        String s = TcpLink.localIps();
        int i = s.indexOf(" 或 ");
        return i > 0 ? s.substring(0, i) : s;
    }

    private void pickChannels() {
        if (ble == null) {
            toast("先连接设备");
            return;
        }
        final BluetoothGattService[] services = ble.services();
        if (services.length == 0) {
            toast("服务还没发现完，稍后再试");
            return;
        }
        final List<BluetoothGattCharacteristic> chars = new ArrayList<BluetoothGattCharacteristic>();
        final List<String> roles = new ArrayList<String>();
        final List<String> ids = new ArrayList<String>();
        final List<String> subs = new ArrayList<String>();
        for (BluetoothGattService sv : services) {
            for (BluetoothGattCharacteristic c : sv.getCharacteristics()) {
                int pr = c.getProperties();
                boolean w = (pr & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                        || (pr & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
                boolean n = (pr & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        || (pr & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
                if (!w && !n) continue;
                chars.add(c);
                roles.add((w ? "可写" : "") + (w && n ? " · " : "") + (n ? "可收" : ""));
                ids.add(shortUuid(c.getUuid()));
                subs.add("服务 " + shortUuid(sv.getUuid()));
            }
        }
        if (chars.isEmpty()) {
            toast("这个设备没有可写或可通知的特征值");
            return;
        }
        showChannelStep(chars, roles, ids, subs, null);
    }

    private void showChannelStep(final List<BluetoothGattCharacteristic> chars,
                                 final List<String> roles, final List<String> ids,
                                 final List<String> subs,
                                 final BluetoothGattCharacteristic chosenWrite) {
        sheetGlass = false;
        final boolean first = chosenWrite == null;
        final LinearLayout list = openSheet(first ? "选择写入特征值" : "选择通知特征值");
        sheetHint(list, first ? "发出去的字符走这个特征值，一般选带 WRITE 的那个"
                : "收到的数据从这个特征值来，一般选带 NOTIFY 的那个");

        LinearLayout g = sheetGroup(list, "");
        for (int i = 0; i < chars.size(); i++) {
            final int k = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), 0, dp(12), 0);
            row.setBackground(Ui.tap(this, p, 0, 12));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            col.addView(label(ids.get(i), 13, p.text, true));
            TextView sub = label(subs.get(i) + " · " + roles.get(i), 10, p.hint, false);
            sub.setPadding(0, dp(2), 0, 0);
            col.addView(sub);
            row.addView(col, clp);

            FrameLayout chev = miniBtn("chev", p.hint, 22);
            chev.setClickable(false);
            row.addView(chev, new LinearLayout.LayoutParams(dp(22), dp(22)));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (first) {
                        showChannelStep(chars, roles, ids, subs, chars.get(k));
                    } else {
                        ble.useChannels(null, chosenWrite.getUuid(), chars.get(k).getUuid());
                        dismissSheet();
                        toast("已按手动通道重连");
                    }
                }
            });

            g.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
            if (i < chars.size() - 1) sheetDivider(g);
        }
        tail(list);
    }

    private String shortUuid(UUID u) {
        String s = u.toString().toUpperCase();
        return s.startsWith("0000") ? s.substring(4, 8) : s;
    }

    // ---------- 日志记录（存应用内，可预览/分享/删除） ----------
    private static final String LOG_INDEX = "logidx";

    private File logDir() {
        File d = new File(getFilesDir(), "logs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private List<String[]> logIndex() {
        List<String[]> out = new ArrayList<String[]>();
        String raw = getSharedPreferences("bleterm", MODE_PRIVATE).getString(LOG_INDEX, "");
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

    private void writeLogIndex(List<String[]> list) {
        StringBuilder b = new StringBuilder();
        for (String[] e : list) {
            if (b.length() > 0) b.append('\n');
            b.append(e[0]).append('\u0001').append(e[1]).append('\u0001')
                    .append(e.length > 2 ? e[2] : e[0] + ".txt")
                    .append('\u0001').append(e.length > 3 ? e[3] : "");
        }
        getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                .putString(LOG_INDEX, b.toString()).apply();
    }

    private String logTime(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
    }

    /** 从屏幕上最后十几行提示符里认设备主机名 */
    private String deviceHostname() {
        String text = screen.length() > 0 ? screen.toString() : raw.toString();
        if (text.length() == 0) return "";
        String[] lines = text.split("\n");
        int from = Math.max(0, lines.length - 8);
        for (int i = lines.length - 1; i >= from; i--) {
            String h = hostFromLine(lines[i]);
            if (h.length() > 0) return h;
        }
        return "";
    }

    /** 一行里认提示符：<HUAWEI>、[H3C]、CoreSW#、FW1 #、admin@PA-220> */
    private String hostFromLine(String rawLine) {
        String ln = rawLine == null ? "" : rawLine.trim();
        if (ln.length() < 2 || ln.length() > 90) return "";
        java.util.regex.Matcher m;
        // 华为 / 华三：<HUAWEI> 或 [H3C]
        if (ln.charAt(0) == '<') {
            int e = ln.indexOf('>');
            if (e > 1) return cleanHost(ln.substring(1, e));
            return "";
        }
        if (ln.charAt(0) == '[') {
            int e = ln.indexOf(']');
            if (e > 1) {
                String in = ln.substring(1, e);
                if (in.startsWith("~")) in = in.substring(1);
                return cleanHost(in);
            }
            return "";
        }
        // PA：admin@PA-220>
        m = java.util.regex.Pattern.compile("^[^@\\s]{1,40}@([A-Za-z0-9_.\\-]{1,40})>").matcher(ln);
        if (m.find()) return cleanHost(m.group(1));
        // 思科 / 山石 / 飞塔：CoreSW#、FW1>、FortiGate-60F #
        m = java.util.regex.Pattern
                .compile("^([A-Za-z0-9_.\\-]{1,40})(?:\\([^)]*\\))?\\s?[#>]").matcher(ln);
        if (m.find()) return cleanHost(m.group(1));
        return "";
    }

    private String cleanHost(String h) {
        if (h == null) return "";
        String v = h.trim();
        if (v.length() > 32) v = v.substring(0, 32);
        // 带空格、带控制符的（比如一屏告警）不当主机名
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < 0x21) return "";
        }
        if (v.equalsIgnoreCase("More") || v.startsWith("----")) return "";
        return v;
    }

    private String logFile(long ts) {
        String who = deviceHostname();
        // 认不出主机名就退回设备名 / 地址
        if (who.length() == 0) {
            who = name != null && name.length() > 0 ? name : (addr == null ? "" : addr);
        }
        // 文件名只留中英文、数字、下划线、连字符：点、「·」等一律换成下划线
        who = com.doubao.bleterm.core.Exports.stem(who);
        if (who.length() > 18) who = who.substring(0, 18);
        String t = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.CHINA).format(new Date(ts));
        return (who.length() > 0 ? who + "_" : "") + t + ".txt";
    }

    private String logTitle(long ts) {
        String who = deviceHostname();
        if (who.length() == 0) {
            who = name != null && name.length() > 0 ? name : (addr == null ? "" : addr);
        }
        return who.length() > 0 ? who + " · " + logTime(ts) : logTime(ts);
    }

    // ---------- 自动记录日志 ----------
    /** 日志类型：a = 连上设备后自动记的会话日志，空 = 手动保存的 */
    private static final String AUTO_TAG = "a";
    private static final String PREF_AUTOLOG = "autolog";
    private static final int AUTO_KEEP = 100;     // 自动日志最多留这么多份
    private static final int MAN_KEEP = 100;      // 手动日志最多留这么多份

    // 「从下条命令开始记录」：独立的会话记录，命名由用户定
    private File recFile;
    private final StringBuilder recBuf = new StringBuilder();
    private boolean recArmed;
    private boolean recFlushPosted;
    private String recPendingName = "";
    private String recTitle = "";
    private long recTs;

    private File autoLogFile;
    private long autoLogTs;
    private String autoLogDev = "";
    private final StringBuilder autoLogBuf = new StringBuilder();
    private boolean autoLogFlushPosted;

    private boolean isAutoEntry(String[] e) {
        return e != null && e.length > 3 && AUTO_TAG.equals(e[3]);
    }

    private boolean autoLogEnabled() {
        return getSharedPreferences("bleterm", MODE_PRIVATE).getBoolean(PREF_AUTOLOG, true);
    }

    private String autoDevName() {
        if (name != null && name.trim().length() > 0) return name.trim();
        return addr == null ? "" : addr.trim();
    }

    /** 通道就绪：开一份新的自动日志 */
    private void startAutoLog() {
        if (autoLogFile != null) return;
        if (!autoLogEnabled()) return;
        autoLogTs = System.currentTimeMillis();
        autoLogDev = autoDevName();
        String fn = "auto_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.CHINA)
                .format(new Date(autoLogTs)) + ".txt";
        autoLogFile = new File(logDir(), fn);
        autoLogBuf.setLength(0);
        autoLogBuf.append("# USBT Console 会话记录\n# 开始 ")
                .append(logTime(autoLogTs)).append('\n');
        if (autoLogDev.length() > 0) autoLogBuf.append("# 设备 ").append(autoLogDev).append('\n');
        autoLogBuf.append('\n');
        flushAutoLog();
        // 立刻登记一份，正在跑的会话也能在日志列表里看到并从头翻到当前最后一行
        List<String[]> idx = logIndex();
        idx.add(0, new String[]{String.valueOf(autoLogTs), "本次会话 · " + logTime(autoLogTs),
                fn, AUTO_TAG});
        trimLogIndex(idx);
        writeLogIndex(idx);
    }

    /** 断开：把这次会话收进日志记录（类型=自动） */
    private void stopAutoLog() {
        if (autoLogFile == null) return;
        flushAutoLog();
        File f = autoLogFile;
        long ts = autoLogTs;
        String dev = autoLogDev;
        autoLogFile = null;
        autoLogDev = "";
        List<String[]> idx = logIndex();
        if (!f.exists() || f.length() < 24) {
            if (f.exists()) f.delete();
            for (int i = idx.size() - 1; i >= 0; i--) {
                if (idx.get(i).length > 2 && f.getName().equals(idx.get(i)[2])) idx.remove(i);
            }
            writeLogIndex(idx);
            return;
        }
        // 名字跟手动保存一样：认出来的设备主机名优先，认不出来才退回设备名 / 地址
        String who = deviceHostname();
        if (who.length() == 0) who = com.doubao.bleterm.core.Exports.stem(dev);
        String title = who.length() > 0 ? who + " · " + logTime(ts) : logTime(ts);
        String[] item = new String[]{String.valueOf(ts), title, f.getName(), AUTO_TAG};
        int at = -1;
        for (int i = 0; i < idx.size(); i++) {
            if (idx.get(i).length > 2 && f.getName().equals(idx.get(i)[2])) {
                at = i;
                break;
            }
        }
        if (at >= 0) idx.set(at, item);
        else idx.add(0, item);
        trimLogIndex(idx);
        writeLogIndex(idx);
    }

    // ---------- 从下条命令开始记录 ----------
    /** 先挂上，等用户敲回车发出下一条命令时真正开写；custom 为空就按设备名+时间命名 */
    private void armRec(String custom) {
        if (recFile != null) {
            toast("已经在记录：" + recTitle);
            return;
        }
        recArmed = true;
        recPendingName = custom == null ? "" : custom.trim();
        toast(recPendingName.length() > 0
                ? "下条命令发出后开始记录：" + recPendingName
                : "下条命令发出后开始记录");
    }

    private void cancelRecArm() {
        recArmed = false;
        recPendingName = "";
    }

    private void beginRec(String cmd) {
        recArmed = false;
        long ts = System.currentTimeMillis();
        String want = recPendingName == null ? "" : recPendingName.trim();
        String base;
        String title;
        if (want.length() > 0) {
            String b = com.doubao.bleterm.core.Exports.stem(want);
            if (b.length() == 0) b = "log";
            if (b.length() > 40) b = b.substring(0, 40);
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.CHINA)
                    .format(new Date(ts));
            base = b + "_" + stamp;
            title = want + " · " + logTime(ts);
        } else {
            String lf = logFile(ts);
            base = lf.endsWith(".txt") ? lf.substring(0, lf.length() - 4) : lf;
            title = logTitle(ts);
        }
        String fn = base + ".txt";
        int k = 2;
        while (new File(logDir(), fn).exists()) {
            fn = base + "_" + k + ".txt";
            k++;
        }
        recFile = new File(logDir(), fn);
        recTs = ts;
        recTitle = title;
        recBuf.setLength(0);
        recBuf.append("# USBT Console 会话记录\n# 开始 ").append(logTime(ts)).append('\n');
        String dev = autoDevName();
        if (dev.length() > 0) recBuf.append("# 设备 ").append(dev).append('\n');
        recBuf.append("# 记录起点 下一条命令\n");
        if (cmd.length() > 0) recBuf.append("# 首条命令 ").append(cmd).append('\n');
        recBuf.append('\n');
        flushRec();
        List<String[]> idx = logIndex();
        idx.add(0, new String[]{String.valueOf(ts), title, fn, ""});
        trimLogIndex(idx);
        writeLogIndex(idx);
        recPendingName = "";
        toast("开始记录：" + title);
        if (cmd.length() > 0) recLine("‹ " + cmd);
    }

    /** 记录里单独插一行（自己敲的命令用 ‹ 标出来） */
    private void recLine(String s) {
        if (recFile == null || s == null || s.length() == 0) return;
        recBuf.append(s).append('\n');
        flushRec();
    }

    private void recIn(String s) {
        if (recFile == null || s == null || s.length() == 0) return;
        recBuf.append(autoLogClean(s));
        if (recBuf.length() > 32000) flushRec();
        else scheduleRecFlush();
    }

    private void scheduleRecFlush() {
        if (recFlushPosted || ui == null) return;
        recFlushPosted = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                recFlushPosted = false;
                flushRec();
            }
        }, 800);
    }

    private void flushRec() {
        if (recFile == null || recBuf.length() == 0) return;
        String chunk = recBuf.toString();
        recBuf.setLength(0);
        try {
            FileOutputStream fo = new FileOutputStream(recFile, true);
            fo.write(chunk.getBytes("UTF-8"));
            fo.close();
        } catch (Throwable e) {
            // 写不进去就算了
        }
    }

    private void stopRec(boolean quiet) {
        if (recFile == null) return;
        flushRec();
        File f = recFile;
        String title = recTitle;
        long ts = recTs;
        recFile = null;
        recTitle = "";
        recPendingName = "";
        if (!f.exists() || f.length() < 24) {
            if (f.exists()) f.delete();
            List<String[]> cur = logIndex();
            for (int i = cur.size() - 1; i >= 0; i--) {
                if (cur.get(i).length > 2 && f.getName().equals(cur.get(i)[2])) cur.remove(i);
            }
            writeLogIndex(cur);
            return;
        }
        if (!quiet) toast("已保存：" + title + "（" + sizeText(f.length()) + "）");
    }

    /** 屏幕收到的东西顺手写进自动日志（去掉 ANSI 转义，只留能读的文字） */
    private void autoLogIn(String s) {
        if (autoLogFile == null || s == null || s.length() == 0) return;
        autoLogBuf.append(autoLogClean(s));
        if (autoLogBuf.length() > 32000) flushAutoLog();
        else scheduleAutoFlush();
    }

    private void scheduleAutoFlush() {
        if (autoLogFlushPosted || ui == null) return;
        autoLogFlushPosted = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoLogFlushPosted = false;
                flushAutoLog();
            }
        }, 800);
    }

    private void flushAutoLog() {
        if (autoLogFile == null || autoLogBuf.length() == 0) return;
        String chunk = autoLogBuf.toString();
        autoLogBuf.setLength(0);
        try {
            FileOutputStream fo = new FileOutputStream(autoLogFile, true);
            fo.write(chunk.getBytes("UTF-8"));
            fo.close();
        } catch (Throwable e) {
            // 写不进去就算了，别影响终端
        }
    }

    /** 把一包原始输出整理成可读文字：去掉 ESC 序列、回车、退格 */
    private String autoLogClean(String s) {
        StringBuilder o = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0x1B) {
                int j = i + 1;
                if (j < s.length() && s.charAt(j) == '[') {
                    j++;
                    while (j < s.length()) {
                        char d = s.charAt(j);
                        if (d >= 0x40 && d <= 0x7E) break;
                        j++;
                    }
                } else if (j < s.length()) {
                    j++;
                }
                i = j;
                continue;
            }
            if (c == '\b' || c == 0x7F) {
                int len = o.length();
                if (len > 0 && o.charAt(len - 1) != '\n') o.deleteCharAt(len - 1);
                continue;
            }
            if (c == '\r') continue;
            if (c == 0x07 || c == 0x00) continue;
            o.append(c);
        }
        return o.toString();
    }

    /** 分别按上限裁剪：自动 100 份、手动 100 份 */
    private void trimLogIndex(List<String[]> idx) {
        List<String[]> keep = new ArrayList<String[]>();
        int autoN = 0, manN = 0;
        for (int i = idx.size() - 1; i >= 0; i--) {
            String[] e = idx.get(i);
            boolean auto = isAutoEntry(e);
            if (auto) {
                if (++autoN > AUTO_KEEP) {
                    deleteLogFile(e);
                    continue;
                }
            } else {
                if (++manN > MAN_KEEP) {
                    deleteLogFile(e);
                    continue;
                }
            }
            keep.add(0, e);
        }
        idx.clear();
        idx.addAll(keep);
    }

    private void deleteLogFile(String[] e) {
        String fn = e.length > 2 && e[2].length() > 0 ? e[2] : e[0] + ".txt";
        File f = new File(logDir(), fn);
        if (f.exists()) f.delete();
    }

    /** App 被杀掉时没来得及登记的自动日志，打开列表时补进来 */
    private void adoptOrphanAutoLogs() {
        File[] fs = logDir().listFiles();
        if (fs == null || fs.length == 0) return;
        List<String[]> idx = logIndex();
        boolean changed = false;
        for (File f : fs) {
            String fn = f.getName();
            if (!fn.startsWith("auto_") || !fn.endsWith(".txt")) continue;
            if (autoLogFile != null && fn.equals(autoLogFile.getName())) continue;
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
            String title = "上次会话 · " + logTime(ts);
            // 按时间从新到旧插进去
            String[] item = new String[]{String.valueOf(ts), title, fn, AUTO_TAG};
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
        if (!changed) return;
        trimLogIndex(idx);
        writeLogIndex(idx);
    }

    private String sizeText(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", n / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", n / 1048576f);
    }

    private String readLog(String ts) {
        try {
            File f = new File(logDir(), logFileName(ts));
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

    private String logFileName(String ts) {
        for (String[] e : logIndex()) {
            if (e[0].equals(ts) && e.length > 2) return e[2];
        }
        return ts + ".txt";
    }

    private void saveLog() {
        saveLog(null);
    }

    /** 保存日志：给了名字就用名字，没给就按 日期_时间_设备名 */
    private void saveLog(String custom) {
        String text = screen.length() > 0 ? screen.toString() : raw.toString();
        if (text.trim().length() == 0) {
            toast("没有内容可保存");
            return;
        }
        try {
            long ts = System.currentTimeMillis();
            String fn;
            String title;
            String want = custom == null ? "" : custom.trim();
            if (want.length() > 0) {
                String base = com.doubao.bleterm.core.Exports.stem(want);
                if (base.length() == 0) base = "log";
                if (base.length() > 40) base = base.substring(0, 40);
                // 自己起的名字也带上日期时间，同名的几次保存才不会挤在一起、看列表也分得清
                String stamp = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.CHINA)
                        .format(new Date(ts));
                base = base + "_" + stamp;
                fn = base + ".txt";
                int k = 2;
                while (new File(logDir(), fn).exists()) {
                    fn = base + "_" + k + ".txt";
                    k++;
                }
                title = want + " · " + logTime(ts);
            } else {
                String base = logFile(ts).substring(0, logFile(ts).length() - 4);
                fn = base + ".txt";
                int k = 2;
                while (new File(logDir(), fn).exists()) {
                    fn = base + "_" + k + ".txt";
                    k++;
                }
                title = logTitle(ts);
            }
            File f = new File(logDir(), fn);
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(text.getBytes("UTF-8"));
            fo.close();
            List<String[]> idx = logIndex();
            idx.add(0, new String[]{String.valueOf(ts), title, fn, ""});
            trimLogIndex(idx);
            writeLogIndex(idx);
            toast("已保存：" + title);
        } catch (Throwable e) {
            toast("保存失败：" + e.getMessage());
        }
    }

    private String logTitleOf(String ts) {
        for (String[] e : logIndex()) {
            if (e[0].equals(ts) && e.length > 1) return e[1];
        }
        try {
            return logTitle(Long.parseLong(ts));
        } catch (Throwable e) {
            return ts;
        }
    }

    /** 日志页的上一层（从设置进来的回设置，从日志菜单进来的回菜单） */
    private Runnable logReturn;

    /** 顶栏的日志入口：存当前屏幕，或翻以前的记录 */
    private void showLogsSheet() {
        showLogsSheet(null);
    }

    private void showLogsSheet(Runnable back) {
        final Runnable bk = back != null ? back : new Runnable() {
            @Override
            public void run() {
                showSheet();
            }
        };
        logReturn = bk;
        sheetGlass = false;
        adoptOrphanAutoLogs();
        logScope = "";
        logOlderOpen = false;
        logPickMode = false;
        logPicked.clear();
        openSheet("日志记录", bk);
        logsListMax = sheetScroll != null ? sheetScroll.getLayoutParams().height : 0;
        logScale = logListScale();
        logSheet = new LogSheet(this, p, sheetList,
                sheetView instanceof FrameLayout ? (FrameLayout) sheetView : null,
                sheetScroll, new LogSheet.Host() {
            @Override
            public void preview(String ts, String fn, String title) {
                showLogPreview(ts);
            }

            @Override
            public void afterRender() {
                if (sheetList == null) return;
                tail(sheetList);
                clampLogSheet();
            }
        });
        logSheet.reset();
        logSheet.render();
    }

    private void showLogMenu() {
        sheetGlass = false;
        final int n = logIndex().size();
        LinearLayout list = openSheet("日志");
        sheetHint(list, "日志只留在本机；自动记录会在每次连上设备后开始写，断开时收进「日志记录」");
        sheetRow(list, "doc", "保存当前屏幕", null, true, new Runnable() {
            @Override
            public void run() {
                showSaveLogSheet();
            }
        });
        sheetRow(list, "clock", "自动记录日志", new Str() {
            @Override
            public String get() {
                return autoLogEnabled() ? "已开启" : "已关闭";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                final boolean on = !autoLogEnabled();
                // 动手前先问一句：自动化的事别一键就切
                sheetConfirm(on
                                ? "打开后，每次连上设备都会自动开始记录终端输出，断开时收进「日志记录」。确定打开？"
                                : "关闭后不再自动记录；已经保存下来的日志不受影响。确定关闭？",
                        on ? "打开" : "关闭", new Runnable() {
                            @Override
                            public void run() {
                                getSharedPreferences("bleterm", MODE_PRIVATE).edit()
                                        .putBoolean(PREF_AUTOLOG, on).apply();
                                if (!on) stopAutoLog();
                                else if (curLink() != null && curLink().isConnected()) startAutoLog();
                                toast(on ? "已开启自动记录" : "已关闭自动记录");
                                showLogMenu();
                            }
                        });
            }
        });
        sheetRow(list, "list", "查看日志记录", new Str() {
            @Override
            public String get() {
                return n + " 条";
            }
        }, true, new Runnable() {
            @Override
            public void run() {
                showLogsSheet(new Runnable() {
                    @Override
                    public void run() {
                        showLogMenu();
                    }
                });
            }
        });
        tail(list);
    }

    /** 只算不存：跟 saveLog 用同一套「名字 + 时间戳」规则，用于实时预览文件名 */
    private String previewLogName(String custom) {
        long ts = System.currentTimeMillis();
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.CHINA).format(new Date(ts));
        String want = custom == null ? "" : custom.trim();
        if (want.length() == 0) return logFile(ts);
        String base = com.doubao.bleterm.core.Exports.stem(want);
        if (base.length() == 0) base = "log";
        if (base.length() > 40) base = base.substring(0, 40);
        return base + "_" + stamp + ".txt";
    }

    /** 保存前问一句名字，留空就走默认命名 */
    private void showSaveLogSheet() {
        sheetGlass = false;
        LinearLayout list = openSheet("保存日志", new Runnable() {
            @Override
            public void run() {
                showSheet();
            }
        });

        final TextView hint = label("", 10.5f, p.hint, false);
        hint.setPadding(dp(16), dp(2), dp(16), dp(8));
        list.addView(hint);

        // 名字框留空；不填就用识别到的主机名（识别不到就是设备名），填了以用户为准
        final String host = deviceHostname();
        final EditText nameF = field(host.length() > 0 ? "留空默认用 " + host : "日志名字，例如 现场调试-三楼", "");
        // 名字后面一定会补上当前日期时间（精确到分），这里实时把最终文件名写出来
        nameF.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
                hint.setText("会存成：" + previewLogName(cs.toString()));
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
            }
        });
        hint.setText("会存成：" + previewLogName(""));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(12);
        nlp.rightMargin = dp(12);
        list.addView(nameF, nlp);

        TextView note = label(host.length() > 0
                ? "不填就用设备主机名「" + host + "」；填了以你写的为准，后面都会跟日期时间"
                : "留空就是「设备名_日期_时间」；填了以你写的为准，后面都会跟日期时间", 10, p.hint, false);
        note.setPadding(dp(16), dp(8), dp(16), 0);
        list.addView(note);

        TextView note2 = label("「从下条命令开始记录」只记你发出下一条命令之后的收发，"
                + "直到在这里点「结束记录」或断开连接；名字用上面这个框", 10, p.hint, false);
        note2.setPadding(dp(16), dp(6), dp(16), 0);
        list.addView(note2);

        TextView save = new TextView(this);
        save.setText("保存");
        save.setTextSize(13.5f);
        save.setTextColor(p.onAccent);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.tap(this, p, p.accent, 13));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                saveLog(nameF.getText().toString().trim());
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        slp.leftMargin = dp(12);
        slp.rightMargin = dp(12);
        slp.topMargin = dp(10);
        list.addView(save, slp);

        final boolean recording = recFile != null;
        TextView recBtn = new TextView(this);
        recBtn.setText(recording ? "结束记录并保存" : "从下条命令开始记录");
        recBtn.setTextSize(13.5f);
        recBtn.setTextColor(p.accent);
        recBtn.setTypeface(Typeface.DEFAULT_BOLD);
        recBtn.setGravity(Gravity.CENTER);
        recBtn.setBackground(Ui.tap(this, p, p.accentSoft, 13));
        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                if (recording) {
                    stopRec(false);
                    return;
                }
                armRec(nameF.getText().toString().trim());
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        rlp.leftMargin = dp(12);
        rlp.rightMargin = dp(12);
        rlp.topMargin = dp(8);
        list.addView(recBtn, rlp);
        tail(list);
    }

    /** 日志列表的字号倍数（双指缩放调，默认 1 倍） */
    private float logScale = 1f;

    /** 日志页能占的最大高度：删完变短时要按它收窄，不能一直挂着原来的高度 */
    private int logsListMax;
    /** 日志页层级："" = 分组首页（自动 / 手动），"a" / "m" = 对应列表 */
    private String logScope = "";
    /** 多选模式 + 已选条目（存时间戳） */
    private boolean logPickMode;
    private final java.util.LinkedHashSet<String> logPicked = new java.util.LinkedHashSet<String>();

    /** 自动记录里“今天之前的”是否已经点开 */
    private boolean logOlderOpen;
    /** 日志面板的共用实现（与首页那个日志页是同一个类） */
    private LogSheet logSheet;

    /** 今天零点的时间戳，用来把日志分成“今天 / 更早” */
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

    private float logListScale() {
        float v = getSharedPreferences("bleterm", MODE_PRIVATE).getFloat("logListScale", 1f);
        return (v < 0.85f || v > 1.6f) ? 1f : v;
    }

    /** 跟着日志列表字号一起缩放的 dp */
    private int ldp(int dpv) {
        return dp((int) Math.round(dpv * logScale));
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
                        fillLogSheet();
                    }
                });
        target.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                det.onTouchEvent(e);
                return false;
            }
        });
    }

    private void fillLogSheet() {
        // 具体渲染全在 core/LogSheet.java 里，终端和首页两个日志页共用一份实现
        if (logSheet != null) logSheet.render();
    }

    private void fillLogSheetUnused() {
        if (sheetList == null) return;
        sheetList.removeAllViews();
        List<String[]> idx = logIndex();
        if (idx.isEmpty()) {
            sheetList.addView(emptyState("doc", "还没有日志",
                    "连上设备后这里会自动记一份；\n也可以在设置里点「保存日志」存当前屏幕"));
            tail(sheetList);
            clampLogSheet();
            return;
        }
        List<String[]> autos = new ArrayList<String[]>();
        List<String[]> mans = new ArrayList<String[]>();
        for (String[] e : idx) {
            if (isAutoEntry(e)) autos.add(e);
            else mans.add(e);
        }

        if (logScope.length() == 0) {
            logPickMode = false;
            logPicked.clear();
            buildLogGroups(autos, mans);
        } else {
            buildLogList("a".equals(logScope) ? autos : mans);
        }
        tail(sheetList);
        clampLogSheet();
    }

    /** 第一层：只摆两个分组入口，点进去才看具体日志 */
    private void buildLogGroups(List<String[]> autos, List<String[]> mans) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(2), dp(6), dp(8));
        TextView hint = label("先选一类，进去才能多选分享", 10.5f, p.hint, false);
        bar.addView(hint, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView purge = label("全部删除", 11f, p.danger, true);
        purge.setPadding(dp(10), dp(6), dp(10), dp(6));
        purge.setBackground(Ui.tap(this, p, fieldBg(), 12));
        purge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPurgeSheet();
            }
        });
        bar.addView(purge);
        sheetList.addView(bar);

        sheetList.addView(logGroupRow("a", "自动记录", autos.size(),
                "每次连上设备自动存一份", "clock"), logGroupLp());
        sheetList.addView(logGroupRow("m", "手动保存", mans.size(),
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
        row.setBackground(Ui.tap(this, p, fieldBg(), 15));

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
                logOlderOpen = false;      // 每次进“自动记录”只先看今天的
                logPickMode = false;
                logPicked.clear();
                fillLogSheet();
            }
        });
        return row;
    }

    /** 第二层：某一类的日志列表，可多选打包分享 */
    private void buildLogList(List<String[]> rows) {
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
        head.setPadding(dp(6), dp(2), dp(8), dp(6));

        FrameLayout back = miniBtn("back", p.text, 32);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logScope = "";
                logPickMode = false;
                logPicked.clear();
                fillLogSheet();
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
        pick.setBackground(Ui.tap(this, p, fieldBg(), 12));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logPickMode = !logPickMode;
                logPicked.clear();
                fillLogSheet();
            }
        });
        head.addView(pick);
        sheetList.addView(head);

        if (logPickMode) {
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setPadding(dp(10), 0, dp(10), dp(4));

            final List<String[]> all = rows;
            boolean allOn = logPicked.size() > 0 && logPicked.size() >= rows.size();
            TextView sel = flatBtn(allOn ? "取消全选" : "全选", p.text, fieldBg(),
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            boolean everything = logPicked.size() >= all.size();
                            logPicked.clear();
                            if (!everything) for (String[] e : all) logPicked.add(e[0]);
                            fillLogSheet();
                        }
                    });
            acts.addView(sel, new LinearLayout.LayoutParams(0, dp(40), 1f));

            final int n = logPicked.size();
            TextView zip = flatBtn(n == 0 ? "分享所选"
                            : (n == 1 ? "分享所选 1 条" : "分享所选 " + n + " 条（zip）"),
                    n == 0 ? p.hint : p.onAccent, n == 0 ? fieldBg() : p.accent,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (logPicked.isEmpty()) {
                                toast("先选几条日志");
                                return;
                            }
                            sharePickedLogs(all);
                        }
                    });
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, dp(40), 1.6f);
            zlp.leftMargin = dp(8);
            acts.addView(zip, zlp);
            sheetList.addView(acts);
        }

        if (rows.isEmpty()) {
            TextView none = label("这一类还没有日志", 11.5f, p.hint, false);
            none.setPadding(dp(16), dp(14), dp(16), dp(6));
            sheetList.addView(none);
            return;
        }

        boolean auto = "a".equals(logScope);
        // 自动记录和手动保存都按天折叠：默认只铺今天的，之前的收在一颗胶囊下面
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
            sheetList.addView(none);
        }
        for (String[] e : today) {
            sheetList.addView(logRow(e[0], e[1], e[2], auto), logRowLp());
        }
        if (!older.isEmpty()) {
            // 今天之前的先折叠：点一下才全部铺开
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
                    fillLogSheet();
                }
            });
            LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp2.leftMargin = dp(6);
            flp2.rightMargin = dp(6);
            flp2.topMargin = dp(6);
            flp2.bottomMargin = dp(2);
            sheetList.addView(fold, flp2);
            if (logOlderOpen) {
                for (String[] e : older) {
                    sheetList.addView(logRow(e[0], e[1], e[2], auto), logRowLp());
                }
            }
        }
    }

    /** 选中的日志：一条直接分享 txt，多条打包成一个 zip 再分享 */
    private void sharePickedLogs(List<String[]> rows) {
        final ArrayList<String[]> picked = new ArrayList<String[]>();
        for (String[] e : rows) {
            if (logPicked.contains(e[0])) picked.add(e);
        }
        if (picked.isEmpty()) return;
        if (picked.size() == 1) {
            shareLogText(picked.get(0)[0]);
            return;
        }
        ArrayList<String> names = new ArrayList<String>();
        ArrayList<String> texts = new ArrayList<String>();
        java.util.HashSet<String> used = new java.util.HashSet<String>();
        for (String[] e : picked) {
            String body = readLog(e[0]);
            if (body.length() == 0) continue;
            String base = com.doubao.bleterm.core.Exports.safeName(e[1]);
            String fn = base;
            int dup = 2;
            while (!used.add(fn.toLowerCase(java.util.Locale.CHINA))) {
                fn = base.substring(0, base.length() - 4) + "(" + (dup++) + ").txt";
            }
            names.add(fn);
            texts.add(body);
        }
        if (texts.isEmpty()) {
            toast("日志内容为空");
            return;
        }
        String zipName = "USBT日志_"
                + new java.text.SimpleDateFormat("yyMMdd_HHmm", java.util.Locale.CHINA)
                .format(new java.util.Date()) + "_" + texts.size() + "条.zip";
        android.net.Uri uri = com.doubao.bleterm.core.Exports.saveZip(this, zipName, names, texts);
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
            startActivity(Intent.createChooser(send, "分享 " + texts.size() + " 条日志（zip）"));
            toast("已打包：" + com.doubao.bleterm.core.Exports.where(zipName));
        } catch (Throwable ex) {
            toast("没有可分享的应用");
        }
    }

    /** 删一条就地重填，别把整张面板拆了重建（拆建之间会闪一帧空白） */
    private void refreshLogSheet() {
        if (sheetList == null || sheetView == null) {
            showLogsSheet(logReturn);
            return;
        }
        adoptOrphanAutoLogs();
        fillLogSheet();
    }

    private void clampLogSheet() {
        if (sheetScroll == null || sheetList == null) return;
        final int maxH = logsListMax > 0 ? logsListMax
                : Math.max(dp(120), sheetScroll.getLayoutParams().height);
        ViewGroup.LayoutParams lp = sheetScroll.getLayoutParams();
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        sheetScroll.setLayoutParams(lp);
        sheetList.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        android.view.ViewTreeObserver vto = sheetList.getViewTreeObserver();
                        if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                        int h = sheetList.getHeight();
                        if (h > 0) {
                            ViewGroup.LayoutParams l = sheetScroll.getLayoutParams();
                            l.height = Math.min(h, maxH);
                            sheetScroll.setLayoutParams(l);
                        }
                        return true;
                    }
                });
    }

    private TextView sectionLabel(String t) {
        TextView v = label(t, 10, p.hint, true);
        v.setLetterSpacing(0.05f);
        v.setPadding(dp(16), dp(12), dp(16), dp(2));
        return v;
    }

    // ---------- 全部删除 ----------

    private int[] logCounts() {
        int a = 0, m = 0;
        for (String[] e : logIndex()) {
            if (isAutoEntry(e)) a++;
            else m++;
        }
        return new int[]{a, m};
    }

    private void showPurgeSheet() {
        if (!(sheetView instanceof FrameLayout)) return;
        final FrameLayout wrap = (FrameLayout) sheetView;
        final FrameLayout layer = new FrameLayout(this);
        // 面板自带 elevation 14，遮罩层必须压过它，否则确认卡片会被盖住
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
        btns.addView(flatBtn("取消", p.text, fieldBg(), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wrap.removeView(layer);
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void purgeConfirm(final LinearLayout card, final FrameLayout wrap, final FrameLayout layer,
                              final String scope) {
        card.removeAllViews();
        int[] n = logCounts();
        final int count = "a".equals(scope) ? n[0] : ("m".equals(scope) ? n[1] : n[0] + n[1]);
        String what = "a".equals(scope) ? "自动记录的日志"
                : ("m".equals(scope) ? "手动保存的日志" : "全部日志");
        card.addView(label("确定删除？", 15f, p.text, true));
        TextView sub = label("将删除 " + count + " 条" + what + "，删掉后无法恢复。", 11.5f, p.sub, false);
        sub.setLineSpacing(dp(3), 1f);
        sub.setPadding(0, dp(6), 0, dp(12));
        card.addView(sub);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(btns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        btns.addView(flatBtn("取消", p.text, fieldBg(), new View.OnClickListener() {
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
                refreshLogSheet();
                toast("已删除 " + gone + " 条日志");
            }
        }), okp);
    }

    private LinearLayout purgeRow(String name, String count, int color, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setBackground(Ui.tap(this, p, fieldBg(), 14));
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

    private int purgeByScope(String scope) {
        List<String[]> idx = logIndex();
        List<String[]> keep = new ArrayList<String[]>();
        int gone = 0;
        for (String[] e : idx) {
            boolean auto = isAutoEntry(e);
            boolean hit = "all".equals(scope) || (auto ? "a".equals(scope) : "m".equals(scope));
            if (hit) {
                try {
                    File f = new File(logDir(), e.length > 2 ? e[2] : logFileName(e[0]));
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

    private LinearLayout.LayoutParams logRowLp() {
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ldp(56));
        rl.leftMargin = dp(8);
        rl.rightMargin = dp(8);
        rl.topMargin = dp(6);
        return rl;
    }

    /** 一行日志：自动记录用时钟图标、副标题前面标「自动记录」 */
    private LinearLayout logRow(final String ts, String title, final String fn, boolean auto) {
        if (logPickMode) return logPickRow(ts, title, fn, auto);
        final String ttl = title;
        File f = new File(logDir(), fn);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(4), 0);
        row.setBackground(Ui.tap(this, p, fieldBg(), 15));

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
        TextView name = label(title, lsp(12.5f), p.text, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView sub = label((auto ? "自动记录 · " : "") + fn + " · " + sizeText(size),
                lsp(10f), p.hint, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, tlp);

        FrameLayout share = miniBtn("share", p.accent, 32);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareLogText(ts);
            }
        });
        row.addView(share, new LinearLayout.LayoutParams(dp(32), dp(32)));

        FrameLayout del = miniBtn("trash", p.sub, 32);
        del.setBackground(Ui.tap(this, p, p.press, 12));
        del.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheetConfirm("删除这条日志「" + ttl + "」？日志文件会一起从本机删掉，删了找不回来。",
                        "删除", new Runnable() {
                            @Override
                            public void run() {
                                File f2 = new File(logDir(), logFileName(ts));
                                if (f2.exists()) f2.delete();
                                List<String[]> cur = logIndex();
                                for (int k = 0; k < cur.size(); k++) {
                                    if (cur.get(k)[0].equals(ts)) {
                                        cur.remove(k);
                                        break;
                                    }
                                }
                                writeLogIndex(cur);
                                toast("已删除");
                                refreshLogSheet();
                            }
                        });
            }
        });
        row.addView(del, new LinearLayout.LayoutParams(dp(32), dp(32)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLogPreview(ts);
            }
        });
        return row;
    }

    /** 多选模式下的一行：点一下勾选/取消，不再摆分享和垃圾桶 */
    private LinearLayout logPickRow(final String ts, String title, String fn, boolean auto) {
        final boolean on = logPicked.contains(ts);
        File f = new File(logDir(), fn);
        long size = f.exists() ? f.length() : 0;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setBackground(Ui.tap(this, p, on ? p.accentSoft : fieldBg(), 15,
                on ? p.accent : p.stroke));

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
        TextView name = label(title, lsp(12.5f), p.text, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView sub = label((auto ? "自动记录 · " : "") + fn + " · " + sizeText(size),
                10, p.hint, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, tlp);

        row.addView(label(on ? "已选" : "", 10.5f, p.accent, true));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!logPicked.remove(ts)) logPicked.add(ts);
                fillLogSheet();
            }
        });
        return row;
    }

    private void showLogPreview(final String ts) {
        sheetGlass = false;
        flushAutoLog();          // 正在跑的会话：把缓在内存里的最后一段先落盘，别让结尾缺一截
        String all = readLog(ts);
        final String title = logTitleOf(ts);
        LinearLayout list = openSheet("日志内容", new Runnable() {
            @Override
            public void run() {
                showLogsSheet(logReturn);
            }
        });

        TextView head = label(title + " · " + sizeText(all.getBytes().length), 10.5f, p.hint, false);
        head.setPadding(dp(16), dp(2), dp(16), dp(8));
        list.addView(head);

        // 不分页：整份日志一段连续文本，滚到底自己往下接，顶部只留「开头 / 末尾」跳转
        int hostH0 = host != null && host.getHeight() > 0
                ? host.getHeight()
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
        int areaH = Math.max(dp(140), hostH0 - dp(252));   // 正文卡片高度：把标题、跳转条、底部按钮都让出来
        LogView lv = new LogView(this, p, all, sheetScroll, sheetPanel, areaH);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(10);
        blp.rightMargin = dp(10);
        list.addView(lv, blp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);

        TextView copy = new TextView(this);
        copy.setText("复制");
        copy.setTextSize(12.5f);
        copy.setTextColor(p.accent);
        copy.setTypeface(Typeface.DEFAULT_BOLD);
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Ui.tap(this, p, p.accentSoft, 13));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClip(readLog(ts));
            }
        });
        LinearLayout.LayoutParams cplp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        cplp.rightMargin = dp(8);
        btns.addView(copy, cplp);

        TextView export = new TextView(this);
        export.setText("导出 txt");
        export.setTextSize(12.5f);
        export.setTextColor(p.accent);
        export.setTypeface(Typeface.DEFAULT_BOLD);
        export.setGravity(Gravity.CENTER);
        export.setBackground(Ui.tap(this, p, p.accentSoft, 13));
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportLog(ts);
            }
        });
        btns.addView(export, new LinearLayout.LayoutParams(0, dp(44), 1f));

        TextView share = new TextView(this);
        share.setText("分享");
        share.setTextSize(12.5f);
        share.setTextColor(p.onAccent);
        share.setTypeface(Typeface.DEFAULT_BOLD);
        share.setGravity(Gravity.CENTER);
        share.setBackground(Ui.tap(this, p, p.accent, 13));
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareLogText(ts);
            }
        });
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        shlp.leftMargin = dp(8);
        btns.addView(share, shlp);

        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.leftMargin = dp(10);
        blp2.rightMargin = dp(10);
        blp2.topMargin = dp(8);
        blp2.bottomMargin = dp(2);
        // 三个按钮钉在面板底部：正文怎么滚都在，不用拖到最后
        if (sheetPanel != null && sheetScroll != null) {
            sheetPanel.addView(btns, blp2);
            // 面板整体不许超出屏幕：把手 + 标题栏 + 这排按钮 + 上下边距大概占 170dp，
            // 正文那块滚动区按剩下的高度收，按钮就不会被屏幕底边切掉
            int hostH = host != null && host.getHeight() > 0
                    ? host.getHeight()
                    : (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
            // 和首页一样：滚动区不再压矮内容，面板比屏幕高多少就从正文卡片里扣多少。
            // 顺带把 sheetFixedH 立起来，免得键盘高度变化时的 relayoutSheet 又把它压回去。
            sheetFixedH = true;
            final LogView lvFixed = lv;
            final int hostHx = hostH;
            final int[] pass = {0};
            sheetPanel.getViewTreeObserver().addOnPreDrawListener(
                    new android.view.ViewTreeObserver.OnPreDrawListener() {
                        @Override
                        public boolean onPreDraw() {
                            pass[0]++;
                            ViewGroup.LayoutParams slp = sheetScroll.getLayoutParams();
                            int content = sheetList.getHeight();
                            if (content > 0 && slp.height != content) {
                                slp.height = content;
                                sheetScroll.setLayoutParams(slp);
                            }
                            int over = sheetPanel.getHeight() + dp(8) - hostHx;
                            if (over > dp(2) && pass[0] < 6) {
                                lvFixed.setAreaHeight(lvFixed.areaHeight() - over - dp(2));
                            } else {
                                android.view.ViewTreeObserver vto =
                                        sheetPanel.getViewTreeObserver();
                                if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                            }
                            return true;
                        }
                    });
        } else {
            list.addView(btns, blp2);
        }

        tail(list);
    }

    private void exportLog(String ts) {
        String text = readLog(ts);
        if (text.length() == 0) {
            toast("日志不存在");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, logFileName(ts));
            pendingExport = text;
            startActivityForResult(i, 1001);
        } catch (Throwable e) {
            toast("无法导出：" + e.getMessage());
        }
    }

    private String pendingExport;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 1001 && res == RESULT_OK && data != null && data.getData() != null && pendingExport != null) {
            try {
                java.io.OutputStream os = getContentResolver().openOutputStream(data.getData());
                if (os != null) {
                    os.write(pendingExport.getBytes("UTF-8"));
                    os.close();
                    toast("已导出 txt 文件");
                }
            } catch (Throwable e) {
                toast("导出失败：" + e.getMessage());
            }
        }
        if (req == 1001) pendingExport = null;
        if (req == 1002 && res == RESULT_OK && data != null && data.getData() != null) {
            String text = readUriText(data.getData());
            if (text.trim().length() == 0) {
                toast("这个文件读不出内容");
                return;
            }
            int n = importQuickJson(text);
            if (n < 0) {
                toast("这个文件不是导出的快捷命令 JSON");
                return;
            }
            if (n == 0) {
                toast("没有新增（内容重复或为空）");
                return;
            }
            saveQuick();
            dismissSheet();
            if (pickImportVendor == null) showQuickSheet();
            else showQuickList(pickImportVendor);
            toast("已导入 " + n + " 条");
        }
    }

    private void shareLogText(String ts) {
        String text = readLog(ts);
        if (text.length() == 0) {
            toast("日志不存在");
            return;
        }
        // 默认导出成 txt 文件：先落进「下载/USBT Console/」，再把文件本身分享出去
        String name = com.doubao.bleterm.core.Exports.safeName(logTitleOf(ts));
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
            if (uri != null) toast("已导出：" + com.doubao.bleterm.core.Exports.where(name));
        } catch (Throwable e) {
            toast("没有可分享的应用");
        }
    }

    @Override
    protected void onDestroy() {
        stopAutoLog();
        stopRec(true);
        super.onDestroy();
        stopCaret();
        if (ble != null) ble.close();
        if (usb != null) usb.close();
        if (bridge != null) bridge.close();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /**
     * 隐形输入框：软键盘的输入不落到本地文本，而是逐字符下发给设备。
     * 这样交换机自己回显、自己处理 Tab 补全与退格，效果和真实终端一致。
     */
    private class RawEdit extends EditText {
        RawEdit(Context c) {
            super(c);
            setBackgroundColor(0x00000000);
            setAlpha(0.01f);
            setTextSize(1);
            setCursorVisible(false);
            setSingleLine(true);
            // 用普通文本输入类型：密码类输入会被华为等 ROM 强制换成「安全键盘」，
            // 第三方输入法（搜狗/百度/讯飞）就再也弹不出来了
            setInputType(imeInputType());
            setImeOptions(EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        }

        @Override
        public boolean onCheckIsTextEditor() {
            return true;
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo out) {
            out.inputType = imeInputType();
            if (Build.VERSION.SDK_INT >= 33) {
                // 系统级语言提示：支持的输入法（Gboard 等）会直接切英文
                if (imeEnglish()) {
                    out.hintLocales = android.os.LocaleList.forLanguageTags("en-US");
                }
            }
            out.imeOptions = EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    | EditorInfo.IME_FLAG_NO_FULLSCREEN;
            out.initialSelStart = 0;
            out.initialSelEnd = 0;
            return new RawInput(this);
        }
    }

    private class RawInput extends BaseInputConnection {
        RawInput(View target) {
            super(target, false);
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            if (text != null && text.length() > 0) {
                String ins = text.toString();
                setComposingTip("");
                if (ctrlLatch) {
                    // Ctrl 挂着：这次敲的字母当控制字符发，不上屏、不留字
                    int code = ins.length() == 1 ? ctrlCode(ins.charAt(0)) : -1;
                    clearCtrlLatch();
                    if (code >= 0) {
                        lastCommitText = "";
                        sendRaw(new byte[]{(byte) code});
                        return true;
                    }
                    // 不是能配 Ctrl 的键：解掉挂起，照常输入
                }
                lastCommitText = ins;
                lastCommitAt = System.currentTimeMillis();
                typeText(ins);
                mirrorAppend(ins);
            }
            return true;
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            // 拼音阶段不上屏，只在提示行右侧预览，选词后走 commitText
            setComposingTip(text == null ? "" : text.toString());
            return true;
        }

        @Override
        public boolean setComposingRegion(int start, int end) {
            return true;
        }

        @Override
        public boolean finishComposingText() {
            setComposingTip("");
            return true;
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            for (int i = 0; i < Math.max(0, beforeLength); i++) backspace();
            return true;
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
            for (int i = 0; i < Math.max(0, beforeLength); i++) backspace();
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            int k = event.getKeyCode();
            if (k == KeyEvent.KEYCODE_DEL || k == KeyEvent.KEYCODE_FORWARD_DEL) {
                backspace();
            } else if (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                doEnter();
            } else if (k == KeyEvent.KEYCODE_TAB) {
                sendRaw(new byte[]{0x09});
            } else if (k == KeyEvent.KEYCODE_ESCAPE) {
                sendRaw(new byte[]{0x1B});
            } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                sendRaw(new byte[]{0x1B, '[', 'A'});
            } else if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                sendRaw(new byte[]{0x1B, '[', 'B'});
            } else if (k == KeyEvent.KEYCODE_DPAD_LEFT) {
                sendRaw(new byte[]{0x1B, '[', 'D'});
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                sendRaw(new byte[]{0x1B, '[', 'C'});
            } else {
                char c = (char) event.getUnicodeChar();
                if (ctrlLatch && c != 0) {
                    int code = ctrlCode(c);
                    clearCtrlLatch();
                    if (code >= 0) {
                        sendRaw(new byte[]{(byte) code});
                        return true;
                    }
                }
                if (c != 0 && !Character.isISOControl(c)) {
                    // 有些输入法一个字既提交文本又发按键事件，这里去重，免得打一个出来两个
                    if (System.currentTimeMillis() - lastCommitAt < 200
                            && lastCommitText.length() > 0
                            && lastCommitText.charAt(lastCommitText.length() - 1) == c) {
                        return true;
                    }
                    typeText(String.valueOf(c));
                    mirrorAppend(String.valueOf(c));
                }
            }
            return true;
        }
    }
}
