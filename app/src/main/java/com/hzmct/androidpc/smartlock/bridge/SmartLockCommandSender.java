package com.hzmct.androidpc.smartlock.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.smartlock.util.FingerCountManager;

import org.json.JSONObject;

/**
 * 智能锁指令发送封装（本地用户管理复用）
 */
public class SmartLockCommandSender {
    private static final String TAG = "SmartLockCommandSender";
    private final Context context;
    private final SimpleMqttClientManager mqtt;
    private final SharedPreferences sp;
    private final FingerCountManager fingerCountManager;

    private static final String PREFS_NAME = "SmartLockPrefs";
    private static final String KEY_GATEWAY_ID = "gateway_id";
    private static final String KEY_LOCK_ID = "lock_id";
    private static final String KEY_NFC_AUTH_PREFIX = "nfc_auth_ok_"; // 已成功下发的NFC卡号前缀

    /**
     * 异步命令回调接口
     */
    public interface AsyncCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    public static class Result {
        public final boolean ok;
        public final String message;
        public Result(boolean ok, String message) { this.ok = ok; this.message = message; }
        public static Result ok(String m) { return new Result(true, m); }
        public static Result fail(String m) { return new Result(false, m); }
    }

    public SmartLockCommandSender(Context ctx) {
        this.context = ctx.getApplicationContext();
        AndroidPCApplication app = (AndroidPCApplication) this.context;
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

    /**
     * 将十进制卡号转换为8位HEX字符串（字节序反转）
     * 示例：2283092262 -> 0x88153926 -> 字节反转 -> 26391588
     * @param decimalCardId 十进制卡号字符串
     * @return 8位HEX字符串（大写），转换失败返回null
     */
    public static String decimalToHex8Reversed(String decimalCardId) {
        if (TextUtils.isEmpty(decimalCardId)) return null;
        try {
            long cardNum = Long.parseLong(decimalCardId.trim());
            // 转为4字节十六进制（大端序）
            String hex = String.format("%08X", cardNum & 0xFFFFFFFFL);
            // 字节序反转：88153926 -> 26391588
            if (hex.length() != 8) return null;
            StringBuilder reversed = new StringBuilder();
            reversed.append(hex.substring(6, 8)); // 最后一字节移到最前
            reversed.append(hex.substring(4, 6));
            reversed.append(hex.substring(2, 4));
            reversed.append(hex.substring(0, 2)); // 第一字节移到最后
            return reversed.toString();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 使用十进制卡号进行NFC授权（自动转换为8位HEX并字节反转）
     * @param decimalCardId 十进制卡号（如"2283092262"）
     * @param add true=授权，false=删除
     * @return 操作结果
     */
    public Result authorizeNfcByDecimal(String decimalCardId, boolean add) {
        String card8Hex = decimalToHex8Reversed(decimalCardId);
        if (card8Hex == null) {
            return Result.fail("卡号转换失败：" + decimalCardId);
        }
        return authorizeNfc(card8Hex, add);
    }

    /**
     * 使用十进制卡号进行NFC授权（带重复检查，仅用于自动下发场景）
     * @param decimalCardId 十进制卡号（如"2283092262"）
     * @param add true=授权，false=删除
     * @param skipIfAlreadyDone 如果为true且已成功下发过，则跳过
     * @return 操作结果
     */
    public Result authorizeNfcByDecimalWithCheck(String decimalCardId, boolean add, boolean skipIfAlreadyDone) {
        Log.i(TAG, "authorizeNfcByDecimalWithCheck: 开始处理 decimalCardId=" + decimalCardId + ", add=" + add);

        String card8Hex = decimalToHex8Reversed(decimalCardId);
        if (card8Hex == null) {
            Log.e(TAG, "authorizeNfcByDecimalWithCheck: 卡号转换失败 decimalCardId=" + decimalCardId);
            return Result.fail("卡号转换失败：" + decimalCardId);
        }
        Log.i(TAG, "authorizeNfcByDecimalWithCheck: 转换成功 " + decimalCardId + " -> " + card8Hex);

        String gw = getGatewayId();
        String lock = getLockId();
        Log.i(TAG, "authorizeNfcByDecimalWithCheck: gw=" + gw + ", lock=" + lock);

        // 检查是否已成功下发过（仅授权时检查）
        if (add && skipIfAlreadyDone && isNfcAlreadyAuthorized(gw, lock, card8Hex)) {
            Log.i(TAG, "authorizeNfcByDecimalWithCheck: 卡号已授权过，跳过");
            return Result.ok("卡号已授权，跳过重复下发");
        }

        Log.i(TAG, "authorizeNfcByDecimalWithCheck: 调用 authorizeNfc");
        Result result = authorizeNfc(card8Hex, add);
        Log.i(TAG, "authorizeNfcByDecimalWithCheck: authorizeNfc结果 ok=" + result.ok + ", message=" + result.message);

        // 下发成功后记录
        if (result.ok && add) {
            markNfcAuthorized(gw, lock, card8Hex, true);
            Log.i(TAG, "authorizeNfcByDecimalWithCheck: 已记录授权成功");
        } else if (result.ok && !add) {
            // 删除成功后清除记录
            markNfcAuthorized(gw, lock, card8Hex, false);
            Log.i(TAG, "authorizeNfcByDecimalWithCheck: 已清除授权记录");
        }

        return result;
    }

    /**
     * 检查NFC卡号是否已成功下发到指定锁
     */
    public boolean isNfcAlreadyAuthorized(String gatewayId, String lockId, String card8Hex) {
        if (TextUtils.isEmpty(gatewayId) || TextUtils.isEmpty(lockId) || TextUtils.isEmpty(card8Hex)) {
            return false;
        }
        String key = KEY_NFC_AUTH_PREFIX + gatewayId + "_" + lockId + "_" + card8Hex.toUpperCase();
        return sp.getBoolean(key, false);
    }

    /**
     * 记录NFC卡号下发状态
     */
    public void markNfcAuthorized(String gatewayId, String lockId, String card8Hex, boolean authorized) {
        if (TextUtils.isEmpty(gatewayId) || TextUtils.isEmpty(lockId) || TextUtils.isEmpty(card8Hex)) {
            return;
        }
        String key = KEY_NFC_AUTH_PREFIX + gatewayId + "_" + lockId + "_" + card8Hex.toUpperCase();
        sp.edit().putBoolean(key, authorized).apply();
    }

    /**
     * 清除所有NFC授权记录（用于测试/重置）
     * @return 清除的记录数
     */
    public int clearAllNfcAuthRecords() {
        int count = 0;
        SharedPreferences.Editor editor = sp.edit();
        for (String key : sp.getAll().keySet()) {
            if (key.startsWith(KEY_NFC_AUTH_PREFIX)) {
                editor.remove(key);
                count++;
            }
        }
        editor.apply();
        Log.i(TAG, "clearAllNfcAuthRecords: 清除了 " + count + " 条NFC授权记录");
        return count;
    }

    /**
     * 清除指定卡号的授权记录（用于测试/重置）
     * @param decimalCardId 十进制卡号
     * @return 是否成功清除
     */
    public boolean clearNfcAuthRecord(String decimalCardId) {
        String card8Hex = decimalToHex8Reversed(decimalCardId);
        if (card8Hex == null) return false;
        String gw = getGatewayId();
        String lock = getLockId();
        if (TextUtils.isEmpty(gw) || TextUtils.isEmpty(lock)) return false;
        String key = KEY_NFC_AUTH_PREFIX + gw + "_" + lock + "_" + card8Hex.toUpperCase();
        boolean existed = sp.contains(key);
        sp.edit().remove(key).apply();
        Log.i(TAG, "clearNfcAuthRecord: " + decimalCardId + " -> " + card8Hex + ", existed=" + existed);
        return existed;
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

    // ==================== 异步命令接口（使用串行队列，等待上行响应） ====================

    /**
     * 获取命令队列实例
     */
    private SmartLockCommandQueue getCommandQueue() {
        return SmartLockCommandQueue.getInstance(context);
    }

    /**
     * 异步开门指令（串行队列，等待上行响应确认结果）
     */
    public void openDoorAsync(AsyncCallback callback) {
        try {
            if (!isConnected()) {
                if (callback != null) callback.onFailure("MQTT未连接");
                return;
            }
            String gw = getGatewayId();
            if (TextUtils.isEmpty(gw)) {
                if (callback != null) callback.onFailure("缺少网关ID");
                return;
            }
            String lock = getLockId();
            if (TextUtils.isEmpty(lock)) {
                if (callback != null) callback.onFailure("缺少锁ID");
                return;
            }

            String msgId = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "configLock");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("action", "open");
            obj.put("id", msgId);

            String topic = ensureTopicDown(gw);
            ensureSubscribed(ensureTopicUp(gw));

            Log.i(TAG, "openDoorAsync: 提交命令 msgId=" + msgId);
            getCommandQueue().submitCommand("configLock", msgId, topic, obj.toString(),
                new SmartLockCommandQueue.CommandCallback() {
                    @Override
                    public void onSuccess(String message, JSONObject response) {
                        Log.i(TAG, "openDoorAsync: 成功 - " + message);
                        if (callback != null) callback.onSuccess("开门成功");
                    }

                    @Override
                    public void onFailure(String errorMessage, int errorCode) {
                        Log.w(TAG, "openDoorAsync: 失败 - " + errorMessage + ", code=" + errorCode);
                        if (callback != null) callback.onFailure(errorMessage);
                    }
                });

        } catch (Throwable t) {
            Log.e(TAG, "openDoorAsync异常", t);
            if (callback != null) callback.onFailure("异常:" + t.getMessage());
        }
    }

    /**
     * 异步NFC授权指令（串行队列，等待上行响应确认结果）
     * 只有确认成功后才记录授权状态
     *
     * @param decimalCardId 十进制卡号
     * @param add true=授权，false=删除
     * @param skipIfAlreadyDone 如果已授权过则跳过
     * @param callback 回调
     */
    public void authorizeNfcAsync(String decimalCardId, boolean add, boolean skipIfAlreadyDone, AsyncCallback callback) {
        try {
            String card8Hex = decimalToHex8Reversed(decimalCardId);
            if (card8Hex == null) {
                if (callback != null) callback.onFailure("卡号转换失败：" + decimalCardId);
                return;
            }

            if (!isConnected()) {
                if (callback != null) callback.onFailure("MQTT未连接");
                return;
            }

            String gw = getGatewayId();
            if (TextUtils.isEmpty(gw)) {
                if (callback != null) callback.onFailure("缺少网关ID");
                return;
            }
            String lock = getLockId();
            if (TextUtils.isEmpty(lock)) {
                if (callback != null) callback.onFailure("缺少锁ID");
                return;
            }

            // 检查是否已授权过
            if (add && skipIfAlreadyDone && isNfcAlreadyAuthorized(gw, lock, card8Hex)) {
                Log.i(TAG, "authorizeNfcAsync: 卡号已授权过，跳过 " + decimalCardId + " -> " + card8Hex);
                if (callback != null) callback.onSuccess("卡号已授权，跳过重复下发");
                return;
            }

            String msgId = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "authCard");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("cardcodes", buildCardcodesHex(add, card8Hex));
            obj.put("id", msgId);

            String topic = ensureTopicDown(gw);
            ensureSubscribed(ensureTopicUp(gw));

            Log.i(TAG, "authorizeNfcAsync: 提交命令 decimalCardId=" + decimalCardId + " -> " + card8Hex + ", msgId=" + msgId);
            final String finalCard8Hex = card8Hex;

            getCommandQueue().submitCommand("authCard", msgId, topic, obj.toString(),
                new SmartLockCommandQueue.CommandCallback() {
                    @Override
                    public void onSuccess(String message, JSONObject response) {
                        Log.i(TAG, "authorizeNfcAsync: 成功 - " + message);
                        // 只有确认成功才记录授权状态
                        if (add) {
                            markNfcAuthorized(gw, lock, finalCard8Hex, true);
                            Log.i(TAG, "authorizeNfcAsync: 已记录授权成功 " + finalCard8Hex);
                        } else {
                            markNfcAuthorized(gw, lock, finalCard8Hex, false);
                            Log.i(TAG, "authorizeNfcAsync: 已清除授权记录 " + finalCard8Hex);
                        }
                        if (callback != null) callback.onSuccess(add ? "NFC授权成功" : "NFC删除成功");
                    }

                    @Override
                    public void onFailure(String errorMessage, int errorCode) {
                        Log.w(TAG, "authorizeNfcAsync: 失败 - " + errorMessage + ", code=" + errorCode);
                        // 失败不记录授权状态
                        if (callback != null) callback.onFailure(errorMessage);
                    }
                });

        } catch (Throwable t) {
            Log.e(TAG, "authorizeNfcAsync异常", t);
            if (callback != null) callback.onFailure("异常:" + t.getMessage());
        }
    }
}
