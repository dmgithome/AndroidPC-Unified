package com.hzmct.androidpc.rfid.data;

public class AbnormalRecord {
    public enum ErrorType { NETWORK_TIMEOUT, TAKELIST_EVENT, QUERY_FAILED }
    public enum ActionGuess { TAKE, RETURN, UNKNOWN }

    public String id;
    public long batchId; // 新增：按次聚合用
    public long timestamp;
    public String rfid;
    public ActionGuess action;
    public String title;
    public String detailJson;
    public ErrorType errorType;
    public boolean unread = true;
}
