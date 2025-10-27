package com.hzmct.androidpc.smartlock.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.smartlock.util.FingerCountManager;

import org.json.JSONObject;

/**
 * 智能锁指令发送封装（本地用户管理复用）
 */
public class SmartLockCommandSender {
    private final SimpleMqttClientManager mqtt;
    private final SharedPreferences sp;
    private final FingerCountManager fingerCountManager;

    private static final String PREFS_NAME = "SmartLockPrefs";
    private static final String KEY_GATEWAY_ID = "gateway_id";
    private static final String KEY_LOCK_ID = "lock_id";

    public static class Result {
        public final boolean ok;
        public final String message;
        public Result(boolean ok, String message) { this.ok = ok; this.message = message; }
        public static Result ok(String m) { return new Result(true, m); }
        public static Result fail(String m) { return new Result(false, m); }
    }

    public SmartLockCommandSender(Context ctx) {
        AndroidPCApplication app = (AndroidPCApplication) ctx.getApplicationContext();
        this.mqtt = app.getMqttClientManager();
        this.sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.fingerCountManager = new FingerCountManager(ctx);
    }

    public String getGatewayId() { return sp.getString(KEY_GATEWAY_ID, ""); }
    public String getLockId() { return sp.getString(KEY_LOCK_ID, ""); }
    public boolean isConnected() { return mqtt != null && mqtt.isConnected(); }

    private String newMsgId() {
        String s = String.valueOf(System.currentTimeMillis());
        return s.length() <= 20 ? s : s.substring(s.length() - 20);
    }

    private String ensureTopicDown(String gw) { return "smartHouse/" + gw; }
    private String ensureTopicUp(String gw) { return "device/" + gw; }

    private void ensureSubscribed(String upTopic) {
        try {
            java.util.Map<String, Integer> subs = mqtt.getSubscriptions();
            Integer q = subs.get(upTopic);
            if (q == null || q != 1) mqtt.subscribeToTopic(upTopic, 1);
        } catch (Throwable ignored) {}
    }

    // 组帧卡授权：01/00 + 16HEX + FF + FFFFFFFFFF + FFFFFFFFFF
    private String buildCardcodesHex(boolean add, String card8Hex) {
        StringBuilder sb = new StringBuilder();
        sb.append(add ? "01" : "00");
        String id16 = "00000000" + card8Hex.toUpperCase();
        sb.append(id16);
        sb.append("FF");
        sb.append("FFFFFFFFFF");
        sb.append("FFFFFFFFFF");
        return sb.toString();
    }

    public Result authorizeNfc(String card8Hex, boolean add) {
        try {
            if (!isConnected()) return Result.fail("请先连接到网关");
            String gw = getGatewayId(); if (TextUtils.isEmpty(gw)) return Result.fail("请先设置网关ID");
            String lock = getLockId(); if (TextUtils.isEmpty(lock)) return Result.fail("请先填写锁ID");
            if (TextUtils.isEmpty(card8Hex) || !card8Hex.matches("[0-9A-Fa-f]{8}")) return Result.fail("NFC需8位HEX");
            JSONObject obj = new JSONObject();
            obj.put("cmd", "authCard");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("cardcodes", buildCardcodesHex(add, card8Hex));
            obj.put("id", newMsgId());
            String topic = ensureTopicDown(gw);
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            ensureSubscribed(ensureTopicUp(gw));
            return ok ? Result.ok(add ? "已下发NFC授权" : "已下发NFC删除") : Result.fail("发布失败");
        } catch (Throwable t) { return Result.fail("异常:" + t.getMessage()); }
    }

    public Result clearAllNfc() {
        try {
            if (!isConnected()) return Result.fail("请先连接到网关");
            String gw = getGatewayId(); if (TextUtils.isEmpty(gw)) return Result.fail("请先设置网关ID");
            String lock = getLockId(); if (TextUtils.isEmpty(lock)) return Result.fail("请先填写锁ID");
            JSONObject obj = new JSONObject();
            obj.put("cmd", "clearAuth");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("authType", "card");
            obj.put("id", newMsgId());
            boolean ok = mqtt.publishMessage(ensureTopicDown(gw), obj.toString(), 1);
            ensureSubscribed(ensureTopicUp(gw));
            return ok ? Result.ok("已下发清空NFC授权") : Result.fail("发布失败");
        } catch (Throwable t) { return Result.fail("异常:" + t.getMessage()); }
    }

    /**
     * 发送“开门”指令
     * 说明：
     * - 复用业务侧在控制页的下行格式：cmd=configLock + action=open。
     * - 最小字段集合，避免无意覆盖其他配置。
     * - 仅发布，不做UI提示，由调用方决定后续处理；内部仅确保订阅设备上行主题。
     */
    public Result openDoor() {
        try {
            if (!isConnected()) return Result.fail("MQTT未连接，开门指令未发送");
            String gw = getGatewayId(); if (TextUtils.isEmpty(gw)) return Result.fail("缺少网关ID");
            String lock = getLockId(); if (TextUtils.isEmpty(lock)) return Result.fail("缺少锁ID");

            JSONObject obj = new JSONObject();
            obj.put("cmd", "configLock");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("action", "open");
            obj.put("id", newMsgId());

            boolean ok = mqtt.publishMessage(ensureTopicDown(gw), obj.toString(), 1);
            ensureSubscribed(ensureTopicUp(gw));
            return ok ? Result.ok("已下发开门指令") : Result.fail("发布失败");
        } catch (Throwable t) {
            return Result.fail("异常:" + t.getMessage());
        }
    }

    public Result authorizeFinger(String user8Hex, String featureHex) {
        try {
            if (!isConnected()) return Result.fail("请先连接到网关");
            String gw = getGatewayId(); if (TextUtils.isEmpty(gw)) return Result.fail("请先设置网关ID");
            String lock = getLockId(); if (TextUtils.isEmpty(lock)) return Result.fail("请先填写锁ID");
            if (TextUtils.isEmpty(user8Hex) || !user8Hex.matches("[0-9A-Fa-f]{8}")) return Result.fail("指纹ID需8位HEX");
            if (TextUtils.isEmpty(featureHex)) return Result.fail("缺少指纹特征HEX");
            if (!fingerCountManager.canAdd(gw, lock)) return Result.fail("指纹授权达到上限(100)");
            String authInfo = "0000000000" + user8Hex.toUpperCase() + "FF" + "FFFFFFFFFF" + "FFFFFFFFFF";
            JSONObject obj = new JSONObject();
            obj.put("cmd", "authFinger");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("authInfo", authInfo);
            obj.put("feature", featureHex);
            obj.put("id", newMsgId());
            boolean ok = mqtt.publishMessage(ensureTopicDown(gw), obj.toString(), 1);
            ensureSubscribed(ensureTopicUp(gw));
            return ok ? Result.ok("已下发指纹授权") : Result.fail("发布失败");
        } catch (Throwable t) { return Result.fail("异常:" + t.getMessage()); }
    }

    public Result deleteFinger(String user8Hex) {
        try {
            if (!isConnected()) return Result.fail("请先连接到网关");
            String gw = getGatewayId(); if (TextUtils.isEmpty(gw)) return Result.fail("请先设置网关ID");
            String lock = getLockId(); if (TextUtils.isEmpty(lock)) return Result.fail("请先填写锁ID");
            if (TextUtils.isEmpty(user8Hex) || !user8Hex.matches("[0-9A-Fa-f]{8}")) return Result.fail("指纹ID需8位HEX");
            JSONObject obj = new JSONObject();
            obj.put("cmd", "delFinger");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("user", user8Hex.toUpperCase());
            obj.put("id", newMsgId());
            boolean ok = mqtt.publishMessage(ensureTopicDown(gw), obj.toString(), 1);
            ensureSubscribed(ensureTopicUp(gw));
            return ok ? Result.ok("已下发删除指纹") : Result.fail("发布失败");
        } catch (Throwable t) { return Result.fail("异常:" + t.getMessage()); }
    }
}
