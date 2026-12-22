package com.doubao.bleterm.core;

/** CRC16：Modbus 与 CCITT-FALSE 两种常见校验。 */
public final class Crc16 {

    private Crc16() {}

    /** CRC16/MODBUS，多项式 0xA001，初值 0xFFFF，低字节在前 */
    public static int modbus(byte[] d) {
        int crc = 0xFFFF;
        for (byte x : d) {
            crc ^= (x & 0xFF);
            for (int i = 0; i < 8; i++) {
                if ((crc & 1) != 0) crc = (crc >> 1) ^ 0xA001;
                else crc >>= 1;
            }
        }
        return crc & 0xFFFF;
    }

    /** CRC16/CCITT-FALSE，多项式 0x1021，初值 0xFFFF，高字节在前 */
    public static int ccitt(byte[] d) {
        int crc = 0xFFFF;
        for (byte x : d) {
            crc ^= ((x & 0xFF) << 8);
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                else crc = (crc << 1) & 0xFFFF;
            }
        }
        return crc & 0xFFFF;
    }

    /** 追加校验：mode 0=不加 1=Modbus(小端) 2=CCITT(大端) */
    public static byte[] append(byte[] data, int mode) {
        if (mode == 0) return data;
        byte[] out = new byte[data.length + 2];
        System.arraycopy(data, 0, out, 0, data.length);
        if (mode == 1) {
            int c = modbus(data);
            out[data.length] = (byte) (c & 0xFF);
            out[data.length + 1] = (byte) ((c >> 8) & 0xFF);
        } else {
            int c = ccitt(data);
            out[data.length] = (byte) ((c >> 8) & 0xFF);
            out[data.length + 1] = (byte) (c & 0xFF);
        }
        return out;
    }
}
