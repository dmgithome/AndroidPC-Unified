package com.hzmct.androidpc.smartlock.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.smartlock.util.FingerCountManager;
import com.hzmct.androidpc.user.data.LocalUserRepository;
import com.hzmct.androidpc.user.model.LocalUser;
import com.hzmct.androidpc.user.model.LocalUser.Grant;
import com.hzmct.androidpc.user.model.LocalUser.Kind;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public final class SmartLockCommandSender {
    public interface AsyncCallback {
        void onSuccess(String message);
        void onFailure(String errorMessage);
    }

    private interface Operation { void start(AsyncCallback done) throws JSONException; }
    private static SmartLockCommandSender instance;
    private final Context context;
    private final SimpleMqttClientManager mqtt;
    private final SharedPreferences prefs;
    private final LocalUserRepository users;
    private final FingerCountManager fingerCount;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> operations = new ArrayDeque<>();

    private SmartLockCommandSender(Context ctx) {
        context = ctx.getApplicationContext();
        mqtt = ((AndroidPCApplication) context).getMqttClientManager();
        prefs = context.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
        users = LocalUserRepository.get(context);
        fingerCount = new FingerCountManager(context);
    }

    public static synchronized SmartLockCommandSender get(Context ctx) {
        if (instance == null) instance = new SmartLockCommandSender(ctx);
        return instance;
    }

    public String getGatewayId() { return prefs.getString("gateway_id", ""); }
    public String getLockId() { return prefs.getString("lock_id", ""); }
    public boolean isConnected() { return mqtt != null && mqtt.isConnected(); }

    // 把确认结果写回后再处理下一项，避免清空或删除与下一次授权交错。
    private void enqueue(Operation operation, AsyncCallback callback) {
        main.post(() -> {
            operations.addLast(() -> {
                AsyncCallback done = new AsyncCallback() {
                    private void next() {
                        operations.removeFirst();
                        if (!operations.isEmpty()) main.post(operations.getFirst());
                    }
                    public void onSuccess(String message) {
                        try { callback.onSuccess(message); } finally { next(); }
                    }
                    public void onFailure(String error) {
                        try { callback.onFailure(error); } finally { next(); }
                    }
                };
                try { operation.start(done); }
                catch (JSONException | IllegalArgumentException | IllegalStateException e) { done.onFailure(e.getMessage()); }
            });
            if (operations.size() == 1) operations.getFirst().run();
        });
    }

    private void send(String gateway, String lock, String cmd, JSONObject fields, AsyncCallback done,
                      Consumer<JSONObject> confirmed, String message) throws JSONException {
        if (TextUtils.isEmpty(gateway) || TextUtils.isEmpty(lock)) throw new IllegalStateException("请先绑定网关和锁");
        if (!isConnected()) throw new IllegalStateException("网关未连接");
        fields.put("cmd", cmd).put("clientId", gateway).put("lockId", lock)
                .put("id", SmartLockCommandQueue.newMessageId());
        SmartLockCommandQueue.getInstance(context).submit(fields, (reply, error) -> {
            if (error != null) { done.onFailure(error); return; }
            try { confirmed.accept(reply); }
            catch (RuntimeException e) { done.onFailure(e.getMessage()); return; }
            done.onSuccess(message);
        });
    }

    public static String decimalToHex8Reversed(String value) {
        if (TextUtils.isEmpty(value)) return null;
        try {
            long card = Long.parseLong(value.trim());
            if (card < 0 || card > 0xFFFFFFFFL) return null;
            return String.format(Locale.ROOT, "%08X", Integer.reverseBytes((int) card));
        } catch (NumberFormatException e) { return null; }
    }

    public void openDoorAsync(AsyncCallback callback) {
        String gateway = getGatewayId(), lock = getLockId();
        try {
            send(gateway, lock, "configLock", new JSONObject().put("action", "open"),
                    callback, reply -> {}, "设备已确认开门指令");
        } catch (JSONException | IllegalStateException e) { callback.onFailure(e.getMessage()); }
    }

    private static String cardCachePrefix(String gateway, String lock) {
        return "confirmed_card:" + JSONObject.quote(gateway) + ":" + JSONObject.quote(lock) + ":";
    }

    private void credential(String userId, Grant grant, String feature, boolean add, boolean skip, AsyncCallback done)
            throws JSONException {
        if (grant.gateway.isEmpty() || grant.lock.isEmpty()) throw new IllegalStateException("请先绑定网关和锁");
        if (!grant.code.matches("[0-9A-F]{8}")) throw new IllegalArgumentException("授权编号必须为8位十六进制");
        LocalUser user = userId == null ? null : users.getUser(userId);
        if (user != null && user.deleting && add) throw new IllegalStateException("该用户正在撤权");
        Grant previous = user == null ? null : user.findGrant(grant);
        String cacheKey = cardCachePrefix(grant.gateway, grant.lock) + grant.code;
        boolean already = user == null ? prefs.getBoolean(cacheKey, false) : previous != null && previous.confirmed;
        if (add && skip && already) { done.onSuccess("此卡已经设备确认授权"); return; }

        JSONObject fields = new JSONObject();
        String cmd;
        if (grant.kind == Kind.CARD) {
            cmd = "authCard";
            fields.put("cardcodes", (add ? "01" : "00") + "00000000" + grant.code + "FF" + "FFFFFFFFFF" + "FFFFFFFFFF");
        } else if (add) {
            if (!validFeature(feature)) throw new IllegalArgumentException("指纹特征长度或格式错误，请重新采集");
            if (!already && !fingerCount.canAdd(grant.gateway, grant.lock)) throw new IllegalStateException("指纹授权达到上限");
            cmd = "authFinger";
            fields.put("authInfo", "0000000000" + grant.code + "FF" + "FFFFFFFFFF" + "FFFFFFFFFF");
            fields.put("feature", feature);
        } else {
            cmd = "delFinger";
            fields.put("user", grant.code);
        }
        if (!isConnected()) throw new IllegalStateException("网关未连接");
        if (add && user != null) users.rememberGrant(user.id, grant);
        send(grant.gateway, grant.lock, cmd, fields, done, reply -> {
            if (user != null) users.confirm(user.id, grant, add);
            if (grant.kind == Kind.CARD) {
                SharedPreferences.Editor editor = prefs.edit();
                if (add && user == null) editor.putBoolean(cacheKey, true);
                else editor.remove(cacheKey);
                editor.apply();
            } else if (add && !already) {
                fingerCount.incOnSuccess(grant.gateway, grant.lock);
            } else if (!add && already) {
                fingerCount.decOnSuccess(grant.gateway, grant.lock);
            }
        }, add ? "设备已确认授权" : "设备已确认撤权");
    }

    public void authorizeNfcAsync(String decimalCard, boolean add, boolean skip, AsyncCallback callback) {
        String card = decimalToHex8Reversed(decimalCard);
        if (card == null) { callback.onFailure("卡号格式错误"); return; }
        Grant grant = new Grant(getGatewayId(), getLockId(), Kind.CARD, card);
        LocalUser owner = users.cardOwner(card);
        enqueue(done -> credential(owner == null ? null : owner.id, grant, null, add, skip, done), callback);
    }

    public void setCredential(LocalUser user, Kind kind, boolean add, AsyncCallback callback) {
        String code = kind == Kind.CARD ? user.nfcCardHex : user.fingerUserHex;
        if (TextUtils.isEmpty(code)) { callback.onFailure("请先填写授权编号"); return; }
        Grant grant = new Grant(getGatewayId(), getLockId(), kind, code);
        enqueue(done -> {
            LocalUser current = users.getUser(user.id);
            if (current.deleting || !code.equals(kind == Kind.CARD ? current.nfcCardHex : current.fingerUserHex))
                throw new IllegalStateException("用户信息已改变，请刷新后重试");
            credential(current.id, grant, current.fingerFeatureHex, add, false, done);
        }, callback);
    }

    private static boolean validFeature(String value) {
        return value != null && value.matches("[0-9a-fA-F]{1024}");
    }

    public void collectFinger(String userId, AsyncCallback callback) {
        String gateway = getGatewayId(), lock = getLockId();
        enqueue(done -> {
            if (users.getUser(userId).deleting) throw new IllegalStateException("该用户正在撤权");
            send(gateway, lock, "collectFinger", new JSONObject(), done, reply -> {
                String feature = reply.optString("feature", "");
                if (!validFeature(feature)) throw new IllegalArgumentException("设备返回的指纹特征无效");
                users.saveCapture(userId, feature);
            }, "指纹已采集并保存");
        }, callback);
    }

    public void clearAllNfc(AsyncCallback callback) {
        String gateway = getGatewayId(), lock = getLockId();
        enqueue(done -> send(gateway, lock, "clearAuth", new JSONObject().put("authType", "card"), done, reply -> {
            users.clearConfirmedCards(gateway, lock);
            String prefix = cardCachePrefix(gateway, lock);
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : prefs.getAll().keySet()) if (key.startsWith(prefix)) edit.remove(key);
            edit.apply();
        }, "设备已确认清空卡片授权"), callback);
    }

    public void deleteUser(String id, AsyncCallback callback) {
        try {
            LocalUser user = users.beginDeletion(id);
            if (user.grants.isEmpty()) { callback.onSuccess("用户已删除"); return; }
        } catch (RuntimeException e) { callback.onFailure(e.getMessage()); return; }
        enqueue(done -> {
            List<LocalUser> rows = users.list();
            for (LocalUser row : rows) {
                if (row.id.equals(id)) { revokeNext(id, new ArrayDeque<>(row.grants), done); return; }
            }
            done.onSuccess("用户已删除");
        }, callback);
    }

    private void revokeNext(String id, ArrayDeque<Grant> remaining, AsyncCallback done) throws JSONException {
        Grant grant = remaining.pollFirst();
        if (grant == null) { done.onSuccess("权限已撤销，用户已删除"); return; }
        credential(id, grant, null, false, false, new AsyncCallback() {
            public void onSuccess(String message) {
                try { revokeNext(id, remaining, done); }
                catch (JSONException | RuntimeException e) { done.onFailure(e.getMessage()); }
            }
            public void onFailure(String error) { done.onFailure("撤权待重试：" + error); }
        });
    }
}
