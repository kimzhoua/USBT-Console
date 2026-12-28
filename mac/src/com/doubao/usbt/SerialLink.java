package com.doubao.usbt;

import com.fazecast.jSerialComm.SerialPort;

import java.io.InputStream;
import java.io.OutputStream;

/** USB 串口链路（jSerialComm，macOS arm64 native 库随包）。 */
public class SerialLink implements Link {

    private final SerialPort port;
    private final Listener listener;
    private Thread reader;
    private volatile boolean open;

    public SerialLink(String device, int baud, int parity, Listener listener) {
        this.listener = listener;
        port = SerialPort.getCommPort(device);
        int dataBits = 8;
        int stopBits = SerialPort.ONE_STOP_BIT;
        int parityCode = parity == 1 ? SerialPort.EVEN_PARITY : parity == 2 ? SerialPort.ODD_PARITY : SerialPort.NO_PARITY;
        if (!port.openPort()) {
            throw new IllegalStateException("打不开串口：" + device);
        }
        port.setComPortParameters(baud, dataBits, stopBits, parityCode);
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 0, 0);
        port.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        open = true;
        reader = new Thread(new Reader(), "serial-rx");
        reader.start();
    }

    @Override
    public boolean isConnected() {
        return open && port.isOpen();
    }

    @Override
    public void send(byte[] data) {
        if (!isConnected()) return;
        try {
            OutputStream out = port.getOutputStream();
            out.write(data);
            out.flush();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void close() {
        open = false;
        try {
            if (reader != null) reader.interrupt();
        } catch (Throwable ignored) {
        }
        try {
            if (port.isOpen()) port.closePort();
        } catch (Throwable ignored) {
        }
        reader = null;
    }

    private class Reader implements Runnable {
        @Override
        public void run() {
            InputStream in = port.getInputStream();
            byte[] buf = new byte[1024];
            int errs = 0;
            while (open) {
                try {
                    int n = in.read(buf);
                    errs = 0;
                    if (n > 0) {
                        byte[] copy = new byte[n];
                        System.arraycopy(buf, 0, copy, 0, n);
                        listener.onData(copy);
                    } else if (n < 0) {
                        break;
                    }
                } catch (Throwable e) {
                    if (!open) break;
                    // 偶发读异常不该直接判死：重试几次，真断了再报
                    if (++errs > 200) {
                        listener.onState("error", e.getMessage());
                        break;
                    }
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException ie) {
                        break;
                    }
                }
            }
            open = false;
            listener.onState("disconnected", "串口已断开");
        }
    }

    public static String[] listPorts() {
        SerialPort[] ports = SerialPort.getCommPorts();
        String[] out = new String[ports.length];
        for (int i = 0; i < ports.length; i++) out[i] = ports[i].getSystemPortName();
        return out;
    }
}
