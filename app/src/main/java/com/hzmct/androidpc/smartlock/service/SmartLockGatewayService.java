package com.hzmct.androidpc.smartlock.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.text.TextUtils;
import com.hzmct.androidpc.common.log.AppLog;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.settings.AlertSettings;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;

import org.json.JSONObject;

import java.util.Map;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 智能锁网关守护服务：
 * - 常驻前台，维持进程与MQTT在线
 * - 订阅 device/{gatewayId} 并自动心跳应答
 * - 定时查询锁信息，依据MQTT返回更新时间与在线状态
 */
public class SmartLockGatewayService extends Service implements SimpleMqttClientManager.MqttCallback {
    private static final String TAG = "SmartLockGwService";
    private static final String CHANNEL_ID = "smartlock_gateway";
    private static final int NOTIFY_ID = 0x5170; // 任意

    // 状态存储（沿用 SmartLockPrefs 以减少新依赖）
    private static final String PREFS_NAME = "SmartLockPrefs";
    private static final String KEY_GATEWAY_ID = "gateway_id";
    private static final String KEY_LOCK_ID = "lock_id";
    private static final String KEY_GATEWAY_LAST_HEARTBEAT_MS = "gateway_last_heartbeat_ms";
    private static final String KEY_GATEWAY_ONLINE = "gateway_online";
    private static final String KEY_LOCK_LAST_SEEN_MS = "lock_last_seen_ms";
    private static final String KEY_LOCK_ONLINE = "lock_online";
    // 事件记录用：上一次已记录的在线状态（用于检测状态翻转）
    private static final String KEY_GATEWAY_LAST_EVENT = "gateway_last_event_online";
    private static final String KEY_LOCK_LAST_EVENT = "lock_last_event_online";

    // 广播：状态变更
    public static final String ACTION_STATUS_UPDATE = "com.hzmct.androidpc.smartlock.STATUS_UPDATE";

    private SimpleMqttClientManager mqtt;
    private ScheduledExecutorService scheduler;
    private java.util.concurrent.ScheduledFuture<?> queryTask;
    private SharedPreferences.OnSharedPreferenceChangeListener prefListener;
    private String lastGatewayId;
    private final Object logLock = new Object();

    // 周期（可按需调整）
    private static final long STATUS_FLUSH_INTERVAL_MS = 10_000; // 每10s刷新状态（广播/写SP）
    private AlertSettings alertSettings;

    @Override
    public void onCreate() {
        super.onCreate();
        createForeground();

        mqtt = ((AndroidPCApplication) getApplication()).getMqttClientManager();
        alertSettings = new AlertSettings(this);
        // 作为额外监听器注册，不抢占UI回调
        mqtt.addCallbackListener(this);

        scheduler = Executors.newScheduledThreadPool(1);

        // 周期任务：查询锁在线、刷新状态（使用可配间隔）
        rescheduleQuery();
        scheduler.scheduleAtFixedRate(this::tickFlushStatus, 5_000, STATUS_FLUSH_INTERVAL_MS, TimeUnit.MILLISECONDS);
        // 监听 SmartLockPrefs 变更：gateway_id/lock_id
        lastGatewayId = getGatewayId();
        prefListener = (sp, key) -> {
            try {
                if (KEY_GATEWAY_ID.equals(key)) {
                    String gw = getGatewayId();
                    AppLog.i(TAG, "GatewayId changed: " + lastGatewayId + " -> " + gw);
                    resubscribeGatewayTopic(lastGatewayId, gw);
                    lastGatewayId = gw;
                } else if (KEY_LOCK_ID.equals(key)) {
                    AppLog.i(TAG, "LockId changed: " + getLockId());
                    scheduler.execute(this::tickQueryLock);
                }
            } catch (Throwable t) { AppLog.w(TAG, "prefListener error", t); }
        };
        sp().registerOnSharedPreferenceChangeListener(prefListener);
        // 监听报警设置变更广播
        android.content.IntentFilter ff = new android.content.IntentFilter("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED");
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(settingsReceiver, ff, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(settingsReceiver, ff);
            }
        } catch (Throwable t) { AppLog.w(TAG, "registerReceiver(settingsReceiver) failed", t); }

        // 立即尝试连接并订阅一次
        scheduler.execute(this::ensureMqttConnectedAndSubscribed);

        // 定期执行日志清理（每6小时清一次）
        scheduler.scheduleAtFixedRate(() -> OnlineEventLogger.get(this).cleanupOldLogs(), 10_000, 6 * 60 * 60 * 1000L, TimeUnit.MILLISECONDS);

        AppLog.i(TAG, "SmartLock gateway service created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 已在 onCreate 中异步触发一次 ensure；此处不再重复，保持降噪
        return START_STICKY;
    }

    private void ensureMqttConnectedAndSubscribed() {
        try {
            if (mqtt == null) return;
            AppLog.i(TAG, "ensureMqttConnectedAndSubscribed: connected=" + mqtt.isConnected());
            if (!mqtt.isConnected()) { mqtt.connectToBroker(); }
            String gw = getGatewayId();
            AppLog.i(TAG, "ensureMqttConnectedAndSubscribed: gatewayId=" + gw);
            if (!TextUtils.isEmpty(gw)) {
                String upTopic = "device/" + gw;
                Map<String, Integer> subs = mqtt.getSubscriptions();
                Integer qos = subs.get(upTopic);
                if (qos == null) { mqtt.subscribeToTopic(upTopic, 1); }
            }
        } catch (Throwable t) { AppLog.w(TAG, "ensureMqttConnectedAndSubscribed error", t); }
    }

    private void resubscribeGatewayTopic(String oldGw, String newGw) {
        try {
            if (mqtt == null) return;
            if (!TextUtils.isEmpty(oldGw)) {
                String oldTopic = "device/" + oldGw;
                if (mqtt.isConnected()) { mqtt.unsubscribeFromTopic(oldTopic); }
                else { mqtt.removeSubscriptionsByPrefix(oldTopic); }
            }
            if (!TextUtils.isEmpty(newGw)) {
                if (mqtt.isConnected()) { mqtt.subscribeToTopic("device/" + newGw, 1); }
                // 若未连接，连接成功后会按本地表恢复
            }
        } catch (Throwable t) { AppLog.w(TAG, "resubscribeGatewayTopic error", t); }
    }

    private void createForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "智能锁网关守护", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("保持网关心跳与锁状态在线");
            nm.createNotificationChannel(ch);
        }
        Notification notif = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setOngoing(true)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("智能锁网关守护运行中")
                .setContentText("维持MQTT在线、应答心跳并监测锁状态")
                .build();
        startForeground(NOTIFY_ID, notif);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try { if (mqtt != null) mqtt.removeCallbackListener(this); } catch (Throwable ignored) {}
        try { if (queryTask != null) queryTask.cancel(true); } catch (Throwable ignore) {}
        try { if (scheduler != null) scheduler.shutdownNow(); } catch (Throwable ignored) {}
        try { if (prefListener != null) sp().unregisterOnSharedPreferenceChangeListener(prefListener); } catch (Throwable ignored) {}
        try { unregisterReceiver(settingsReceiver); } catch (Throwable ignore) {}
        AppLog.i(TAG, "SmartLock gateway service destroyed");
    }

    private final android.content.BroadcastReceiver settingsReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            if ("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED".equals(intent.getAction())) {
                AppLog.i(TAG, "ALERT_SETTINGS_CHANGED received, reschedule query");
                rescheduleQuery();
            }
        }
    };

    private void rescheduleQuery() {
        try {
            int intervalMinutes = Math.max(1, alertSettings.getLockQueryIntervalMinutes());
            long interval = Math.max(5_000L, TimeUnit.MINUTES.toMillis(intervalMinutes));
            if (queryTask != null) { try { queryTask.cancel(true); } catch (Throwable ignore) {} }
            queryTask = scheduler.scheduleAtFixedRate(this::tickQueryLock, 5_000, interval, TimeUnit.MILLISECONDS);
        } catch (Throwable t) { AppLog.w(TAG, "rescheduleQuery failed", t); }
    }

    // ============ MQTT 回调 ============
    @Override
    public void onMessageReceived(String topic, String message) {
        try {
            String gw = getGatewayId();
            String deviceTopic = TextUtils.isEmpty(gw) ? null : ("device/" + gw);
            if (deviceTopic != null && deviceTopic.equals(topic)) {
                JSONObject obj = new JSONObject(message == null ? "{}" : message);
                String cmd = obj.optString("cmd", "");
                if ("heartbeat".equalsIgnoreCase(cmd)) {
                    // 记录心跳时间并应答
                    setLong(KEY_GATEWAY_LAST_HEARTBEAT_MS, System.currentTimeMillis());
                    setBoolean(KEY_GATEWAY_ONLINE, true);

                    String hbId = obj.optString("id", null);
                    String hbClient = obj.optString("clientId", gw);
                    if (!TextUtils.isEmpty(hbId) && !TextUtils.isEmpty(hbClient) && hbClient.equals(gw)) {
                        JSONObject ack = new JSONObject();
                        ack.put("cmd", "heartbeat");
                        ack.put("clientId", hbClient);
                        ack.put("timestamp", System.currentTimeMillis() / 1000L);
                        ack.put("id", hbId);
                        String down = "smartHouse/" + hbClient;
                        boolean ok = mqtt.publishMessage(down, ack.toString(), 1);
                        AppLog.i(TAG, "Heartbeat ACK -> " + down + ", ok=" + ok);
                        // 心跳到达视为网关在线
                        OnlineEventLogger.get(this).logGateway(true, "heartbeat", hbClient, getLockId());
                    }
                } else if ("lockInfo".equalsIgnoreCase(cmd) || "configLock".equalsIgnoreCase(cmd)) {
                    // 任一锁返回均可视为锁在线（按需求：有MQTT返回就在线）
                    setLong(KEY_LOCK_LAST_SEEN_MS, System.currentTimeMillis());
                    setBoolean(KEY_LOCK_ONLINE, true);
                    OnlineEventLogger.get(this).logLock(true, cmd, getGatewayId(), getLockId());

                    // 解析并集中写入细节状态，供全局展示复用
                    try {
                        int battery = obj.optInt("battery", -1);
                        int lockState = obj.optInt("lockState", Integer.MIN_VALUE);
                        int openState = obj.optInt("openState", Integer.MIN_VALUE);
                        long now = System.currentTimeMillis();
                        SharedPreferences.Editor ed = stateSp().edit();
                        ed.putLong("lock_last_update_ms", now);
                        if (battery >= 0 && battery <= 100) ed.putInt("lock_battery", battery);
                        if (obj.has("lockState")) ed.putInt("lock_state", lockState);
                        if (obj.has("openState")) ed.putInt("door_state", openState);
                        ed.apply();
                    } catch (Throwable ignore) {}
                }
                // 广播一次更新
                broadcastStatus();
            }
        } catch (Throwable t) { AppLog.w(TAG, "onMessageReceived parse error", t); }
    }

    @Override
    public void onConnected() {
        AppLog.i(TAG, "MQTT connected (service)");
        ensureMqttConnectedAndSubscribed();
        // 连接即认为网关可能在线，等待心跳确认
        broadcastStatus();
    }

    @Override
    public void onDisconnected() {
        AppLog.w(TAG, "MQTT disconnected (service)");
        setBoolean(KEY_GATEWAY_ONLINE, false);
        OnlineEventLogger.get(this).logMqtt(false, "disconnect");
        broadcastStatus();
    }

    @Override
    public void onError(String error) { AppLog.w(TAG, "MQTT error: " + error); }

    @Override
    public void onSubscribeSuccess(String topic, int qos) { AppLog.i(TAG, "Subscribed: " + topic + " qos=" + qos); }

    @Override
    public void onUnsubscribeSuccess(String topic) { AppLog.i(TAG, "Unsubscribed: " + topic); }

    // ============ 周期任务 ============
    private void tickQueryLock() {
        try {
            if (mqtt == null || !mqtt.isConnected()) { AppLog.d(TAG, "tickQueryLock skipped: mqtt not connected"); return; }
            String gw = getGatewayId();
            String lockId = getLockId();
            if (TextUtils.isEmpty(gw)) { AppLog.d(TAG, "tickQueryLock skipped: empty gatewayId"); return; }
            if (TextUtils.isEmpty(lockId)) { AppLog.d(TAG, "tickQueryLock skipped: empty lockId"); return; }

            String down = "smartHouse/" + gw;
            JSONObject req = new JSONObject();
            req.put("cmd", "lockInfo");
            req.put("clientId", gw);
            req.put("lockId", lockId);
            req.put("id", String.valueOf(System.currentTimeMillis()));
            boolean ok = mqtt.publishMessage(down, req.toString(), 1);
            AppLog.i(TAG, "Periodic lockInfo -> " + down + " lockId=" + lockId + ", ok=" + ok);
        } catch (Throwable t) { AppLog.w(TAG, "tickQueryLock error", t); }
    }

    private void tickFlushStatus() {
        try {
            long now = System.currentTimeMillis();
            long lastHb = getLong(KEY_GATEWAY_LAST_HEARTBEAT_MS, 0L);
            long gwTimeout = alertSettings.getGatewayHeartbeatOfflineMs();
            boolean gwOnline = lastHb > 0 && (now - lastHb) < gwTimeout;
            boolean prevGwOnline = sp().getBoolean(KEY_GATEWAY_ONLINE, false);
            setBoolean(KEY_GATEWAY_ONLINE, gwOnline);

            long lastLock = getLong(KEY_LOCK_LAST_SEEN_MS, 0L);
            long lockInterval = TimeUnit.MINUTES.toMillis(Math.max(1, alertSettings.getLockQueryIntervalMinutes()));
            long grace = alertSettings.getLockOfflineGraceMs();
            boolean lockOnline = lastLock > 0 && (now - lastLock) < (lockInterval + grace);
            boolean prevLockOnline = sp().getBoolean(KEY_LOCK_ONLINE, false);
            setBoolean(KEY_LOCK_ONLINE, lockOnline);

            // 检测状态翻转并记录日志/声音提示
            detectAndLogStatusChange(prevGwOnline, gwOnline, true,
                    (now - lastHb) >= gwTimeout ? "timeout" : "heartbeat");
            detectAndLogStatusChange(prevLockOnline, lockOnline, false,
                    (now - lastLock) >= (lockInterval + grace) ? "no_response" : "lockInfo");

            // 定期刷新报警激活态（用于统一延迟后自动触发蜂鸣/横幅）
            try { OnlineEventLogger.get(this).refreshAlert(); } catch (Throwable ignore) {}

            broadcastStatus();
        } catch (Throwable t) { AppLog.w(TAG, "tickFlushStatus error", t); }
    }

    private void detectAndLogStatusChange(boolean previous, boolean current, boolean isGateway, String cause) {
        try {
            // 若状态无变化则跳过
            if (previous == current) return;
            boolean lastEvent = sp().getBoolean(isGateway ? KEY_GATEWAY_LAST_EVENT : KEY_LOCK_LAST_EVENT, !current);
            if (lastEvent != current) {
                // 记录事件日志
                if (isGateway) {
                    OnlineEventLogger.get(this).logGateway(current, cause, getGatewayId(), getLockId());
                } else {
                    OnlineEventLogger.get(this).logLock(current, cause, getGatewayId(), getLockId());
                }
                // 更新上次记录的事件状态
                sp().edit().putBoolean(isGateway ? KEY_GATEWAY_LAST_EVENT : KEY_LOCK_LAST_EVENT, current).apply();
                // 若从在线->离线，发出声音提示
                if (!current) {
                    // 声音由 OnlineEventLogger 的心跳提示管理器统一处理
                }
            }
        } catch (Throwable t) { AppLog.w(TAG, "detectAndLogStatusChange error", t); }
    }

    // 移除本地写文件/清理方法，统一移交给 OnlineEventLogger

    // ============ 状态 & SP ============
    private SharedPreferences sp() { return getSharedPreferences(PREFS_NAME, MODE_PRIVATE); }
    // 汇总状态存储（供全局展示与横幅使用）
    private SharedPreferences stateSp() { return getSharedPreferences("OnlineStatePrefs", MODE_PRIVATE); }
    private String getGatewayId() { return sp().getString(KEY_GATEWAY_ID, ""); }
    private String getLockId() { return sp().getString(KEY_LOCK_ID, ""); }
    private void setLong(String k, long v) { sp().edit().putLong(k, v).apply(); }
    private long getLong(String k, long def) { return sp().getLong(k, def); }
    private void setBoolean(String k, boolean v) { sp().edit().putBoolean(k, v).apply(); }

    private void broadcastStatus() {
        try {
            boolean gw = sp().getBoolean(KEY_GATEWAY_ONLINE, false);
            boolean lk = sp().getBoolean(KEY_LOCK_ONLINE, false);
            // 读取集中状态的细节字段（若已写入）
            int battery = stateSp().getInt("lock_battery", -1);
            int lockState = stateSp().getInt("lock_state", Integer.MIN_VALUE);
            int openState = stateSp().getInt("door_state", Integer.MIN_VALUE);
            Intent i = new Intent(ACTION_STATUS_UPDATE);
            i.putExtra("gateway_online", gw);
            i.putExtra("lock_online", lk);
            i.putExtra("battery", battery);
            i.putExtra("lock_state", lockState);
            i.putExtra("open_state", openState);
            sendBroadcast(i);
        } catch (Throwable ignored) {}
    }
}
