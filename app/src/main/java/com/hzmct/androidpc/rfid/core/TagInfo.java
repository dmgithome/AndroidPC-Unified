package com.hzmct.androidpc.rfid.core;

/**
 * 简化的标签信息对象
 */
public class TagInfo {
    private final String epc;
    private final String tid;
    private final int rssi;
    private final int antenna;

    public TagInfo(String epc, String tid, int rssi, int antenna) {
        this.epc = epc;
        this.tid = tid;
        this.rssi = rssi;
        this.antenna = antenna;
    }

    public String getEpc() {
        return epc;
    }

    public String getTid() {
        return tid;
    }

    public int getRssi() {
        return rssi;
    }

    public int getAntenna() {
        return antenna;
    }
}

