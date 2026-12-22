package com.doubao.usbt;

/** 串口 / 蓝牙链路的统一抽象；BLE 第二阶段接同一个接口。 */
public interface Link {

    interface Listener {
        void onData(byte[] data);
        void onState(String state, String detail);
    }

    boolean isConnected();

    void send(byte[] data);

    void close();
}
