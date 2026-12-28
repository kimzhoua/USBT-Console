package com.doubao.usbt.ui;

import com.doubao.usbt.Ui;

/** 功能键帽：等宽字体、小圆角，像真的键盘按键。 */
public class KeyCap extends Btn {

    public KeyCap(String text) {
        super(text, Variant.SOFT);
        height(28).radius(7).padX(11).mono();
        setToolTipText(tip(text));
    }

    private static String tip(String k) {
        switch (k) {
            case "Tab": return "发送 Tab (0x09)";
            case "Esc": return "发送 Esc (0x1B)";
            case "Ctrl": return "点按后按下一个字母即发控制字符（也可直接在输入框按 Ctrl+字母）";
            case "↑": return "发送 ↑ (ESC[A)";
            case "↓": return "发送 ↓ (ESC[B)";
            case "←": return "发送 ← (ESC[D)";
            case "→": return "发送 → (ESC[C)";
            case "⏎": return "发送当前结尾符";
            case "⌫": return "发送退格 (0x08)";
            default: return null;
        }
    }

    @Override
    public java.awt.Dimension getPreferredSize() {
        java.awt.FontMetrics fm = getFontMetrics(Ui.mono(12));
        String t = getText() == null ? "" : getText();
        int w = fm.stringWidth(t) + 22;
        return new java.awt.Dimension(Math.max(w, 34), 28);
    }
}
