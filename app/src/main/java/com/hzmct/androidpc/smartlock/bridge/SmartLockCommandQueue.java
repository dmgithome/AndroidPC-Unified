package com.hzmct.androidpc.smartlock.bridge;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 每条命令等待自己对应的设备回执，结果按提交顺序交给主线程。 */
public final class SmartLockCommandQueue implements SimpleMqttClientManager.MqttCallback {
    public interface Callback {
        void complete(JSONObject response, String error);
    }

    static final class Pending {
        final String command, id, gateway, lock;
        JSONObject response;
        String error;

        Pending(JSONObject request) throws JSONException {
            command = request.getString("cmd");
            id = request.getString("id");
            gateway = request.getString("clientId");
            lock = request.getString("lockId");
        }

        boolean accept(String topic, JSONObject reply) {
            if (finished() || !("device/" + gateway).equals(topic)
                    || !id.equals(reply.opt("id")) || !gateway.equals(reply.opt("clientId"))) return false;
            boolean gatewayError = "error".equals(reply.opt("cmd"));
            if ((!gatewayError || reply.has("lockId")) && !lock.equals(reply.opt("lockId"))) return false;
            if (!gatewayError && !command.equals(reply.opt("cmd"))) return false;
            int code = reply.optInt("code", reply.has("code") ? -1 : 0);
            String result = reply.optString("result", "");
            if (gatewayError || (code != 0 && code != 200)) {
                error = "网关返回错误（" + code + "）";
            } else if ("collectFinger".equals(command) && "wait".equals(result)) {
                return false;
            } else if (!"ok".equals(result)) {
                error = result.isEmpty() ? "设备回执缺少结果" : "设备未确认成功（" + result + "）";
            } else {
                response = reply;
            }
            return true;
        }

        boolean finished() { return response != null || error != null; }
    }

    private static SmartLockCommandQueue instance;
    private final SimpleMqttClientManager mqtt;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Pending current;

    private SmartLockCommandQueue(Context context) {
        mqtt = ((AndroidPCApplication) context.getApplicationContext()).getMqttClientManager();
        mqtt.addCallbackListener(this);
    }

    public static synchronized SmartLockCommandQueue getInstance(Context context) {
        if (instance == null) instance = new SmartLockCommandQueue(context);
        return instance;
    }

    public static String newMessageId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }

    public void submit(JSONObject request, Callback callback) throws JSONException {
        Pending pending = new Pending(request);
        String payload = request.toString();
        worker.execute(() -> execute(pending, payload, callback));
    }

    private void execute(Pending pending, String payload, Callback callback) {
        try {
            if (!mqtt.isConnected() || !mqtt.subscribeToTopic("device/" + pending.gateway, 1)) {
                pending.error = "未能订阅网关回执";
            } else {
                synchronized (this) { current = pending; }
                boolean sent = mqtt.publishMessage("smartHouse/" + pending.gateway, payload, 1);
                long deadline = SystemClock.elapsedRealtime() + ("collectFinger".equals(pending.command) ? 60_000 : 5_000);
                synchronized (this) {
                    if (!sent) pending.error = "命令发布失败";
                    while (!pending.finished()) {
                        long left = deadline - SystemClock.elapsedRealtime();
                        if (left <= 0) {
                            pending.error = "等待设备确认超时";
                            break;
                        }
                        wait(left);
                    }
                    current = null;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            pending.error = "等待设备确认被中断";
        } catch (RuntimeException e) {
            pending.error = "网关通信失败";
        } finally {
            synchronized (this) { current = null; }
            main.post(() -> callback.complete(pending.response, pending.error));
        }
        SystemClock.sleep(300);
    }

    @Override public synchronized void onMessageReceived(String topic, String message) {
        if (current == null) return;
        try {
            if (current.accept(topic, new JSONObject(message))) notifyAll();
        } catch (JSONException ignored) { /* 无法识别的消息不能确认本次命令。 */ }
    }

    @Override public synchronized void onDisconnected() {
        if (current != null && !current.finished()) {
            current.error = "网关连接已断开";
            notifyAll();
        }
    }

    @Override public void onConnected() {}
    @Override public void onError(String error) {}
    @Override public void onSubscribeSuccess(String topic, int qos) {}
    @Override public void onUnsubscribeSuccess(String topic) {}
}
