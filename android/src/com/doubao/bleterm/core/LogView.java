package com.doubao.bleterm.core;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Gravity;
import android.view.View;
import android.view.View.OnTouchListener;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 不分页的日志阅读区：整份日志在一段连续文本里往下滚就能读完。
 * 内容太多时按 5 万字一段静默续载（滚到底自动接上），顶部只留「开头 / 末尾」两个跳转，
 * 不会出现翻页，也不会一次把几十万字塞进一个 TextView。
 *
 * 正文自己带一个固定高度的圆角滚动卡片：卡片本身不动、文字在卡片里滚，
 * 所以滚到中间时四角仍是圆角（以前正文跟外层面板共用滚动区，一滚圆角就被滚出可视区，
 * 露出来的直边看着就是四个直角）。
 */
public final class LogView extends LinearLayout {

    private static final int FIRST_CHUNK = 100000;   // 首屏先载这么多，绝大多数日志一次就载完了
    private static final int STEP = 50000;           // 后面每次续载的步长

    private final TextView body;
    private final String text;
    private final TextView info;
    private final TextView footer;
    private final ScrollView scroll;
    private int loaded;
    /** 正文当前字号（sp）：双指缩放改它，记在偏好里下次沿用 */
    private float sp;

    /**
     * @param outerScroll 面板自己的滚动区（只用来定位固定条的插入位置，可以为空）
     * @param pinHost     不为空时，顶部「开头 / 末尾」那一排会插到它里面、滚动区之上，正文滚到哪都不动
     * @param areaH       正文卡片的高度（像素）；<=0 时按屏幕高度的六成估一个
     */
    public LogView(Context c, Palette p, String text, ScrollView outerScroll,
                   LinearLayout pinHost, int areaH) {
        super(c);
        this.text = text == null ? "" : text;
        setOrientation(VERTICAL);

        // —— 顶部跳转条 ——
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        final TextView first = Ui.chip(c, p, "开头", p.accent, p.accentSoft, 32, 10.5f);
        final TextView last = Ui.chip(c, p, "末尾", p.accent, p.accentSoft, 32, 10.5f);
        info = Ui.text(c, "", 10.5f, p.hint, false);
        info.setGravity(Gravity.CENTER);

        head.addView(first, new LayoutParams(Ui.dp(c, 48), Ui.dp(c, 32)));
        LinearLayout.LayoutParams mid = new LinearLayout.LayoutParams(0, Ui.dp(c, 32), 1f);
        mid.leftMargin = Ui.dp(c, 8);
        mid.rightMargin = Ui.dp(c, 8);
        head.addView(info, mid);
        head.addView(last, new LayoutParams(Ui.dp(c, 48), Ui.dp(c, 32)));

        // 钉到滚动区外面：正文怎么滚这排都不动
        boolean pinned = false;
        if (pinHost != null && outerScroll != null && outerScroll.getParent() == pinHost) {
            int at = pinHost.indexOfChild(outerScroll);
            if (at >= 0) {
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, Ui.dp(c, 32));
                plp.leftMargin = Ui.dp(c, 12);
                plp.rightMargin = Ui.dp(c, 12);
                plp.bottomMargin = Ui.dp(c, 8);
                pinHost.addView(head, at, plp);
                pinned = true;
            }
        }
        if (!pinned) {
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, Ui.dp(c, 32));
            hlp.bottomMargin = Ui.dp(c, 8);
            addView(head, hlp);
        }

        // —— 正文：一整段可滚的文本，装在一张固定的圆角卡片里 ——
        body = new TextView(c);
        sp = c.getSharedPreferences("bleterm", Context.MODE_PRIVATE).getFloat("logSp", 11f);
        if (sp < 7f || sp > 22f) sp = 11f;
        body.setTextSize(sp);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextColor(p.termFg);
        body.setTextIsSelectable(true);
        body.setLineSpacing(Ui.dp(c, 2), 1f);
        body.setPadding(Ui.dp(c, 13), Ui.dp(c, 12), Ui.dp(c, 13), Ui.dp(c, 12));

        scroll = new ScrollView(c);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(Ui.box(c, p.termBg, 14));
        scroll.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT));
        // 卡片连同里面的内容一起按圆角裁，滚到中间时上下边也是弧的
        final int radius = Ui.dp(c, 14);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            scroll.setClipToOutline(true);
            scroll.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                }
            });
        }

        int h = areaH > 0 ? areaH : (int) (c.getResources().getDisplayMetrics().heightPixels * 0.6f);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, h));

        // —— 末尾的续载提示（载完了就收起）——
        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(HORIZONTAL);
        foot.setGravity(Gravity.CENTER);
        footer = Ui.chip(c, p, "继续加载", p.accent, p.accentSoft, 34, 11);
        foot.addView(footer, new LayoutParams(LayoutParams.WRAP_CONTENT, Ui.dp(c, 34)));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        flp.topMargin = Ui.dp(c, 8);
        addView(foot, flp);
        footHolder = foot;

        first.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                scrollToTop();
            }
        });
        last.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                appendTo(text.length(), true);
            }
        });
        footer.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                appendTo(Math.min(text.length(), loaded + FIRST_CHUNK), false);
            }
        });

        // 双指缩放调字号：手指落在正文区就行，滚动和选字都不受影响
        final Context ctx = c;
        final ScaleGestureDetector pinch = new ScaleGestureDetector(c,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        float next = sp * d.getScaleFactor();
                        if (next < 7f) next = 7f;
                        if (next > 22f) next = 22f;
                        if (Math.abs(next - sp) > 0.05f) {
                            sp = next;
                            body.setTextSize(sp);
                        }
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        ctx.getSharedPreferences("bleterm", Context.MODE_PRIVATE).edit()
                                .putFloat("logSp", sp).apply();
                    }
                });
        scroll.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                pinch.onTouchEvent(e);
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    // 这张卡片在面板自己的 ScrollView 里；外层默认会把竖向拖动抢过去，
                    // 外层又没内容可滚，结果就是两边都不动。按下时先告诉所有外层别拦截。
                    android.view.ViewParent vp = v.getParent();
                    if (vp != null) vp.requestDisallowInterceptTouchEvent(true);
                }
                return false;      // 不吞事件：正常滚动、长按选字照旧
            }
        });

        // 滚到接近底部就自己接下一段，不让用户去点按钮
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int sx, int sy, int ox, int oy) {
                if (sy <= oy) return;
                if (loaded >= text.length()) return;
                View child = scroll.getChildAt(0);
                if (child == null) return;
                if (sy + scroll.getHeight() >= child.getHeight() - Ui.dp(getContext(), 240)) {
                    appendTo(Math.min(text.length(), loaded + FIRST_CHUNK), false);
                }
            }
        });

        appendTo(Math.min(text.length(), FIRST_CHUNK), false);
        if (text.length() == 0) {
            body.setText("");
            updateInfo();
        }
    }

    private LinearLayout footHolder;

    @Override
    protected void onDetachedFromWindow() {
        if (scroll != null) scroll.setOnScrollChangeListener(null);
        super.onDetachedFromWindow();
    }

    /** 一段一段往下接，直到 until；每段之间让出一次主线程，长日志也不会卡住界面 */
    private void appendTo(final int until, final boolean thenBottom) {
        int target = Math.max(loaded, Math.min(until, text.length()));
        if (loaded >= target && !thenBottom) return;
        if (loaded >= target) {
            updateInfo();
            if (thenBottom) scrollToBottom();
            return;
        }
        int next = Math.min(target, loaded + (loaded == 0 ? FIRST_CHUNK : STEP));
        next = lineBoundary(next);
        if (next <= loaded) next = target;
        body.append(text.substring(loaded, next));
        loaded = next;
        updateInfo();
        if (loaded < target) {
            post(new Runnable() {
                @Override
                public void run() {
                    appendTo(until, thenBottom);
                }
            });
        } else if (thenBottom) {
            scrollToBottom();
        }
    }

    /** 尽量落在换行处，别把一行劈成两半 */
    private int lineBoundary(int at) {
        if (at >= text.length()) return text.length();
        int nl = text.indexOf('\n', at);
        if (nl < 0) return text.length();
        return nl + 1;
    }

    private void updateInfo() {
        int total = text.length();
        if (total == 0) {
            info.setText("空日志");
        } else if (loaded >= total) {
            info.setText("共 " + fmt(total) + " 字符 · 已到末尾");
        } else {
            info.setText("已载入 " + fmt(loaded) + " / " + fmt(total) + " 字符");
        }
        footHolder.setVisibility(loaded >= total ? GONE : VISIBLE);
        footer.setText(loaded >= total ? "" : "继续加载 " + fmt(Math.min(FIRST_CHUNK, total - loaded)) + " 字符");
    }

    private static String fmt(int n) {
        if (n < 1000) return String.valueOf(n);
        return String.format("%,d", n);
    }

    private void scrollToTop() {
        if (scroll == null) return;
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.scrollTo(0, 0);
            }
        });
    }

    private void scrollToBottom() {
        if (scroll == null) return;
        final Runnable jump = new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        };
        scroll.post(jump);
        scroll.postDelayed(jump, 80);
    }
}
