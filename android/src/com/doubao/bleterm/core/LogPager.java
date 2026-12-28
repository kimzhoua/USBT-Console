package com.doubao.bleterm.core;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 日志分页器：把整份日志按行切成若干页，默认停在第 1 页——从会话最开始的那一行看起。
 * 一页大约 6000 字符，翻页按钮常驻在正文上方，末尾 / 开头一键跳转。
 */
public final class LogPager extends LinearLayout {

    private static final int PAGE_CHARS = 2000;

    private final TextView body;
    private final String text;
    private final int[] starts;
    private final TextView prev;
    private final TextView next;
    private final TextView jump;
    private final TextView pos;
    private int page;
    private Runnable onPageChanged;
    private ScrollView scroll;

    public LogPager(Context c, Palette p, String text, TextView body) {
        super(c);
        this.body = body;
        this.text = text == null ? "" : text;
        this.starts = pageStarts(this.text, PAGE_CHARS);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);

        prev = Ui.chip(c, p, "‹", p.sub, p.field, 32, 13);
        next = Ui.chip(c, p, "›", p.sub, p.field, 32, 13);
        jump = Ui.chip(c, p, "末尾", p.accent, p.accentSoft, 32, 10.5f);
        pos = Ui.text(c, "", 10.5f, p.hint, false);
        pos.setGravity(Gravity.CENTER);

        addView(prev, new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 32)));
        LinearLayout.LayoutParams mid = new LinearLayout.LayoutParams(0, Ui.dp(c, 32), 1f);
        mid.leftMargin = Ui.dp(c, 8);
        mid.rightMargin = Ui.dp(c, 8);
        addView(pos, mid);
        addView(next, new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 32)));
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, Ui.dp(c, 32));
        jl.leftMargin = Ui.dp(c, 6);
        addView(jump, jl);

        if (starts.length <= 1) setVisibility(GONE);

        prev.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page > 0) {
                    page--;
                    render();
                    fireChanged(false);
                }
            }
        });
        next.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page < starts.length - 1) {
                    page++;
                    render();
                    fireChanged(page >= starts.length - 1);
                }
            }
        });
        jump.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                page = page >= starts.length - 1 ? 0 : starts.length - 1;
                render();
                fireChanged(page >= starts.length - 1 ? false : true);
            }
        });

        render();
    }

    /** 绑定外层的滚动区：翻页时自动把视野放到该页的开头，跳到末页时直接落到最后一行 */
    public void attachScroll(ScrollView sv) {
        this.scroll = sv;
    }

    /** 翻页后回调 */
    public void setOnPageChanged(Runnable r) {
        this.onPageChanged = r;
    }

    private void fireChanged(final boolean toEnd) {
        if (scroll != null) {
            final Runnable jump = new Runnable() {
                @Override
                public void run() {
                    if (toEnd) scroll.fullScroll(View.FOCUS_DOWN);
                    else scroll.scrollTo(0, 0);
                }
            };
            // 弹层高度是按内容后算的，布局完再校正一次，免得跳到末尾时还差半屏
            scroll.post(jump);
            scroll.postDelayed(jump, 80);
        }
        if (onPageChanged != null) onPageChanged.run();
    }

    /** 按行边界切页：先按字符预算取一段，再退回最近的换行处，避免一行被劈成两半。 */
    private static int[] pageStarts(String s, int budget) {
        if (s == null || s.length() == 0) return new int[]{0};
        java.util.ArrayList<Integer> out = new java.util.ArrayList<Integer>();
        int at = 0;
        out.add(0);
        while (at < s.length()) {
            int end = Math.min(s.length(), at + budget);
            if (end < s.length()) {
                int nl = s.lastIndexOf('\n', end - 1);
                if (nl > at + budget / 3) end = nl + 1;
            }
            if (end <= at) end = Math.min(s.length(), at + budget);
            if (end >= s.length()) break;
            at = end;
            out.add(at);
        }
        int[] arr = new int[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        return arr;
    }

    private void render() {
        int start = starts[page];
        int end = page + 1 < starts.length ? starts[page + 1] : text.length();
        if (start > text.length()) start = text.length();
        if (end > text.length()) end = text.length();
        body.setText(text.substring(start, end));
        if (text.length() == 0) {
            pos.setText("空日志");
            return;
        }
        pos.setText("第 " + (page + 1) + " / " + starts.length + " 页 · "
                + (start + 1) + "–" + end + " 字符");
        prev.setAlpha(page > 0 ? 1f : 0.35f);
        next.setAlpha(page < starts.length - 1 ? 1f : 0.35f);
        jump.setText(page >= starts.length - 1 ? "开头" : "末尾");
        jump.setAlpha(starts.length > 1 ? 1f : 0.35f);
    }
}
