package com.hzmct.androidpc.rfid.network.model;

public class StockResult {
    public enum Action { TAKE, RETURN, UNKNOWN }

    private final String rfid;
    private final Action action;
    private final String detailJson;

    public StockResult(String rfid, Action action, String detailJson) {
        this.rfid = rfid;
        this.action = action;
        this.detailJson = detailJson;
    }

    public String getRfid() { return rfid; }
    public Action getAction() { return action; }
    public String getDetailJson() { return detailJson; }
}
