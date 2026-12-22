package com.doubao.bleterm.core;

/** 一条数据链路：BLE 或 TCP。终端只认这个接口。 */
public interface Link {

    interface Listener {
        void onData(byte[] data);

        /** state: connecting / connected / disconnected / error */
        void onState(String state, String detail);
    }

    String title();

    boolean isConnected();

    /** 异步发送，内部自己分片/排队 */
    void send(byte[] data);

    void close();
}
