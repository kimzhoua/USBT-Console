package com.doubao.bleterm.core;

import android.content.Context;
import android.content.SharedPreferences;

/** 两套配色：默认浅色，可切深色。 */
public final class Palette {

    public final int bg;
    public final int card;
    public final int stroke;
    public final int text;
    public final int sub;
    public final int accent;
    public final int onAccent;
    public final int ok;
    public final int warn;
    public final int termBg;
    public final int termFg;
    public final int field;
    public final int hint;
    /** 强调色的淡底，用来做选中态的小胶囊 */
    public final int accentSoft;
    /** 按下时的底色 */
    public final int press;
    /** 极浅的分隔线 */
    public final int line;
    /** 危险操作（删除） */
    public final int danger;
    /** 终端里次要文字（地址、时间这类） */
    public final int termDim;
    /** 水波纹颜色 */
    public final int ripple;
    /** 遮罩 */
    public final int scrim;
    /** 比 card 深一点的面，用于分组块 */
    public final int sunken;

    private Palette(int bg, int card, int stroke, int text, int sub, int accent, int onAccent,
                    int ok, int warn, int termBg, int termFg, int field, int hint,
                    int accentSoft, int press, int line, int danger, int termDim,
                    int ripple, int scrim, int sunken) {
        this.bg = bg;
        this.card = card;
        this.stroke = stroke;
        this.text = text;
        this.sub = sub;
        this.accent = accent;
        this.onAccent = onAccent;
        this.ok = ok;
        this.warn = warn;
        this.termBg = termBg;
        this.termFg = termFg;
        this.field = field;
        this.hint = hint;
        this.accentSoft = accentSoft;
        this.press = press;
        this.line = line;
        this.danger = danger;
        this.termDim = termDim;
        this.ripple = ripple;
        this.scrim = scrim;
        this.sunken = sunken;
    }

    public static Palette light() {
        return new Palette(0xFFF6F7FB, 0xFFFFFFFF, 0xFFE4E8F1, 0xFF111827, 0xFF68738A,
                0xFF2E6BE6, 0xFFFFFFFF, 0xFF12B76A, 0xFFF79009,
                0xFF0E1626, 0xFFDCE7F5, 0xFFF1F4F9, 0xFF98A2B3,
                0xFFE9F0FF, 0xFFEDF1F7, 0xFFEFF2F8, 0xFFE5484D, 0xFF8FA3BC,
                0x242E6BE6, 0x40000000, 0xFFFFFFFF);
    }

    public static Palette dark() {
        return new Palette(0xFF080D16, 0xFF111A28, 0xFF1E2A3C, 0xFFEAF1FA, 0xFF97A7BE,
                0xFF5B93FF, 0xFF06101F, 0xFF35D399, 0xFFF5A524,
                0xFF060B13, 0xFFC9D8EA, 0xFF0F1826, 0xFF6D7E96,
                0xFF17253C, 0xFF1A2436, 0xFF1B2738, 0xFFFF6B6B, 0xFF71839C,
                0x33FFFFFF, 0x66000000, 0xFF0D1521);
    }

    public static boolean isLight(Context c) {
        SharedPreferences sp = c.getSharedPreferences("bleterm", Context.MODE_PRIVATE);
        return sp.getBoolean("light", true);
    }

    public static void setLight(Context c, boolean v) {
        c.getSharedPreferences("bleterm", Context.MODE_PRIVATE).edit().putBoolean("light", v).apply();
    }

    public static Palette of(Context c) {
        return isLight(c) ? light() : dark();
    }
}
