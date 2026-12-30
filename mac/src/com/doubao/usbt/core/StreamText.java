package com.doubao.usbt.core;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.util.Arrays;

/**
 * 串口字节流解码：串口按包读，多字节编码（GBK / UTF-8）的汉字常被拆在两个包里，
 * 逐包 new String() 会把它解码成乱码，这里把没凑齐的尾巴留到下一包一起解。
 */
public final class StreamText {

    private CharsetDecoder dec;
    private byte[] carry = new byte[0];

    public StreamText(Charset charset) {
        reset(charset);
    }

    public void reset(Charset charset) {
        dec = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        carry = new byte[0];
    }

    /** 喂一段字节，返回这次能解出来的字符串（可能为空）。 */
    public String feed(byte[] data) {
        if (data == null || data.length == 0) return "";
        byte[] all = new byte[carry.length + data.length];
        System.arraycopy(carry, 0, all, 0, carry.length);
        System.arraycopy(data, 0, all, carry.length, data.length);

        ByteBuffer in = ByteBuffer.wrap(all);
        CharBuffer out = CharBuffer.allocate(all.length + 8);
        CoderResult r = dec.decode(in, out, false);
        if (r.isError()) {
            // 极少数坏字节：丢掉这一包，别把界面卡住
            carry = new byte[0];
            out.flip();
            return out.toString();
        }
        // 剩下的就是没凑齐的半个字，留到下一包；留太多说明流有问题，直接放弃
        int left = in.remaining();
        if (left > 0 && left <= 8) {
            byte[] rest = new byte[left];
            in.get(rest);
            carry = rest;
        } else if (left > 8) {
            carry = new byte[0];
        } else {
            carry = new byte[0];
        }
        out.flip();
        return out.toString();
    }

    /** 换连接时把残留字节清掉。 */
    public void clearCarry() {
        carry = new byte[0];
    }

    public int carryLength() {
        return carry.length;
    }

    public String capacity() {
        return Arrays.toString(carry);
    }
}
