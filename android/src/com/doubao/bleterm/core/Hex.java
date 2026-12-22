package com.doubao.bleterm.core;

import java.util.ArrayList;
import java.util.List;

/** Hex 编解码与终端文本清洗。 */
public final class Hex {

    private static final char[] H = "0123456789ABCDEF".toCharArray();

    private Hex() {}

    public static String toHex(byte[] b) {
        if (b == null) return "";
        StringBuilder s = new StringBuilder(b.length * 3);
        for (int i = 0; i < b.length; i++) {
            s.append(H[(b[i] >> 4) & 0xF]).append(H[b[i] & 0xF]).append(' ');
        }
        return s.toString().trim();
    }

    /** 解析 "48 65 6c" / "48656c" / "0x48,0x65"，非法时返回 null */
    public static byte[] parse(String s) {
        if (s == null) return null;
        String t = s.replaceAll("0[xX]", " ").replaceAll("[^0-9a-fA-F]", "");
        if (t.isEmpty() || t.length() % 2 != 0) return null;
        byte[] out = new byte[t.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(t.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    /** 16 字节一行的 hex dump */
    public static String dump(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i += 16) {
            int n = Math.min(16, b.length - i);
            s.append(String.format("%04X  ", i));
            StringBuilder ascii = new StringBuilder();
            for (int k = 0; k < 16; k++) {
                if (k < n) {
                    s.append(H[(b[i + k] >> 4) & 0xF]).append(H[b[i + k] & 0xF]).append(' ');
                    int c = b[i + k] & 0xFF;
                    ascii.append(c >= 32 && c < 127 ? (char) c : '.');
                } else {
                    s.append("   ");
                }
                if (k == 7) s.append(' ');
            }
            s.append(" |").append(ascii).append("|\n");
        }
        return s.toString();
    }

    /** 去掉 ANSI 转义与退格等控制符，终端里能看清 */
    public static String clean(byte[] data) {
        if (data == null) return "";
        String s = new String(data, java.nio.charset.Charset.forName("UTF-8"));
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0x1B) { // ESC
                i = skipEscape(s, i);
                continue;
            }
            if (c == '\b') {
                if (out.length() > 0) out.setLength(out.length() - 1);
                continue;
            }
            if (c == 0x07 || c == 0x00) continue;
            out.append(c);
        }
        String r = out.toString().replace("\r\n", "\n").replace('\r', '\n');
        return r;
    }

    private static int skipEscape(String s, int i) {
        if (i + 1 >= s.length()) return i;
        char n = s.charAt(i + 1);
        if (n == '[') { // CSI ... final byte @-~
            int k = i + 2;
            while (k < s.length()) {
                char c = s.charAt(k);
                if (c >= 0x40 && c <= 0x7E) return k;
                k++;
            }
            return s.length() - 1;
        }
        if (n == ']') { // OSC ... BEL or ST
            int k = i + 2;
            while (k < s.length()) {
                char c = s.charAt(k);
                if (c == 0x07) return k;
                if (c == 0x1B && k + 1 < s.length() && s.charAt(k + 1) == '\\') return k + 1;
                k++;
            }
            return s.length() - 1;
        }
        return i + 1;
    }

    /** 展示用的可见字符（不可见字符转成转义文本） */
    public static List<String> escapes(byte[] b) {
        List<String> out = new ArrayList<String>();
        for (byte x : b) {
            int c = x & 0xFF;
            if (c == 0x1B) out.add("ESC");
            else if (c == 0x09) out.add("TAB");
            else if (c == 0x0D) out.add("CR");
            else if (c == 0x0A) out.add("LF");
            else if (c < 32 || c == 127) out.add("0x" + String.format("%02X", c));
        }
        return out;
    }
}
