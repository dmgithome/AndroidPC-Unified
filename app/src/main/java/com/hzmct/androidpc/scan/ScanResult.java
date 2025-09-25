package com.hzmct.androidpc.scan;

import java.util.Date;

public class ScanResult {
    private String result;
    private long timestamp;
    private String deviceId;

    public ScanResult(String result, String deviceId) {
        this.result = result;
        this.deviceId = deviceId;
        this.timestamp = System.currentTimeMillis();
    }

    public String getResult() {
        return result;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Date getScanDate() {
        return new Date(timestamp);
    }

    @Override
    public String toString() {
        return "ScanResult{" +
                "result='" + result + '\'' +
                ", timestamp=" + timestamp +
                ", deviceId='" + deviceId + '\'' +
                '}';
    }
}