package com.hzmct.androidpc.smartlock.util;

import android.content.Context;
import android.content.Intent;
import com.hzmct.androidpc.rfid.service.RfidStatus;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import android.content.SharedPreferences;
import android.util.Log;

import com.hzmct.androidpc.settings.AlertSettings;

import java.io.File;

/** 统一的在线事件日志记录工具（保留最近N天）。 */
public class OnlineEventLogger {
    public static final String ACTION_MQTT_STATUS_CHANGED = "com.hzmct.androidpc.mqtt.STATUS_CHANGED";
    private volatile boolean mqttOnline;
    public static final String ACTION_RFID_STATUS_CHANGED = "com.hzmct.androidpc.rfid.STATUS_CHANGED";
    private static final String TAG = "OnlineEventLogger";
    private static final String PREFS_STATE = "OnlineStatePrefs";

    private static volatile OnlineEventLogger instance;
    public static OnlineEventLogger get(Context ctx) {
        if (instance == null) {
            synchronized (OnlineEventLogger.class) {
                if (instance == null) instance = new OnlineEventLogger(ctx.getApplicationContext());
            }
        }
        return instance;
    }

    private final Context app;
    private final AlertSettings settings;
    private final RfidSettings rfid;
    // 只保留本次监控收到的结果。磁盘中的 rfid_online 只用于判重历史事件。
    private RfidStatus rfidObservation = RfidStatus.CHECKING;
    private String observedReader = "";
    private final SharedPreferences.OnSharedPreferenceChangeListener readerSettingsListener = (prefs, key) -> {
        if (RfidSettings.isConnectionSetting(key)) resetRfidObservation();
    };
    private final Object lock = new Object();
    private final SharedPreferences stateSp;
    private final HeartbeatAlertManager alert;
    private final java.util.concurrent.ScheduledExecutorService alertDelayScheduler =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "offline-alert-delay");
                t.setDaemon(true);
                return t;
            });
    private java.util.concurrent.ScheduledFuture<?> pendingDelayCheck;

    private OnlineEventLogger(Context app) {
        this.app = app;
        this.settings = new AlertSettings(app);
        this.rfid = new RfidSettings(app);
        this.stateSp = app.getSharedPreferences(PREFS_STATE, Context.MODE_PRIVATE);
        this.alert = new HeartbeatAlertManager(app);
        rfid.registerConnectionListener(readerSettingsListener);
    }

    public void logGateway(boolean online, String cause, String gatewayId, String lockId) { write("gateway", online, cause, gatewayId, lockId); }
    public void logLock(boolean online, String cause, String gatewayId, String lockId) { write("lock", online, cause, gatewayId, lockId); }
    public boolean isMqttOnline() { return mqttOnline; }

    public synchronized void logMqtt(boolean online, String cause) {
        boolean changed = mqttOnline != online;
        mqttOnline = online;
        write("mqtt", online, cause, null, null);
        if (changed) {
            refreshAlert();
            app.sendBroadcast(new Intent(ACTION_MQTT_STATUS_CHANGED).setPackage(app.getPackageName()));
        }
    }

    public synchronized RfidStatus getRfidStatus() {
        if (!rfid.isMonitorEnabled()) return RfidStatus.DISABLED;
        String address = rfid.getReaderAddress();
        if (address.isEmpty()) return RfidStatus.UNCONFIGURED;
        return address.equals(observedReader) ? rfidObservation : RfidStatus.CHECKING;
    }

    public synchronized void resetRfidObservation() {
        rfidObservation = RfidStatus.CHECKING;
        observedReader = "";
        refreshAlert();
        notifyRfidChanged();
    }

    public synchronized void logRfid(String address, boolean online, String cause) {
        if (!rfid.isMonitorEnabled() || address.isEmpty() || !address.equals(rfid.getReaderAddress())) return;
        RfidStatus next = online ? RfidStatus.ONLINE : RfidStatus.OFFLINE;
        if (getRfidStatus() == next) return;
        observedReader = address;
        rfidObservation = next;
        write("rfid", online, cause, null, null);
        // 即使与上次运行的最后一条日志相同，也要把本次的首次结果派发给界面。
        notifyRfidChanged();
    }

    private void notifyRfidChanged() {
        app.sendBroadcast(new Intent(ACTION_RFID_STATUS_CHANGED).setPackage(app.getPackageName()));
    }

    public boolean isAnyOffline() {
        return !(stateSp.getBoolean("gateway_online", false)
                && stateSp.getBoolean("lock_online", false)
                && mqttOnline
                && getRfidStatus() != RfidStatus.OFFLINE);
    }

    public synchronized void refreshAlert() {
        boolean anyOff = isAnyOffline();
        long now = System.currentTimeMillis();
        int delaySec = Math.max(0, settings.getOfflineAlertDelaySec());

        long seq = stateSp.getLong("offline_event_seq", 0L);
        if (anyOff && seq == 0L) {
            // 首次进入离线态且尚无事件序号时，补一个序号，便于按事件静音
            seq = 1L;
            stateSp.edit().putLong("offline_event_seq", seq).apply();
        }
        long muted = stateSp.getLong("muted_event_seq", 0L);
        boolean notMuted = seq > muted; // 新的离线事件尚未被静音

        long since = stateSp.getLong("offline_since_ms", 0L);
        boolean active;
        long remainingDelayMs = 0L;
        if (anyOff) {
            if (since == 0L) {
                since = now;
                stateSp.edit().putLong("offline_since_ms", since).apply();
            }
            long delayMs = delaySec * 1000L;
            long elapsed = Math.max(0L, now - since);
            active = notMuted && elapsed >= delayMs;
            if (notMuted && elapsed < delayMs) {
                remainingDelayMs = delayMs - elapsed;
            }
        } else {
            if (since != 0L) stateSp.edit().putLong("offline_since_ms", 0L).apply();
            active = false;
        }

        if (pendingDelayCheck != null) {
            pendingDelayCheck.cancel(false);
            pendingDelayCheck = null;
        }
        if (remainingDelayMs > 0L) {
            pendingDelayCheck = alertDelayScheduler.schedule(
                    this::refreshAlert, remainingDelayMs + 50L, java.util.concurrent.TimeUnit.MILLISECONDS);
        }

        // 将激活态写入，供横幅与其他组件读取
        stateSp.edit().putBoolean("alert_active", active).apply();
        // 蜂鸣仅由激活态+声音配置决定（与横幅显示无关）
        alert.updateAlertState(active);
    }


    private synchronized void write(String type, boolean online, String cause, String gatewayId, String lockId) {
        try {
            String key = type + "_online";
            if (stateSp.contains(key) && stateSp.getBoolean(key, false) == online) {
                if ("rfid".equals(type)) refreshAlert();
                return;
            }
            SharedPreferences.Editor change = stateSp.edit().putBoolean(key, online);
            if (!online) change.putLong("offline_event_seq", stateSp.getLong("offline_event_seq", 0L) + 1);
            change.apply();
            refreshAlert();

            long ts = System.currentTimeMillis();
            String line = toJsonLine(ts, type, gatewayId, lockId, online, cause);
            File f = new File(getLogsDir(), "online_" + dayKey(ts) + ".log");
            synchronized (lock) {
                java.io.FileWriter fw = null;
                try {
                    f.getParentFile().mkdirs();
                    fw = new java.io.FileWriter(f, true);
                    fw.write(line); fw.write("\n");
                } finally { if (fw != null) try { fw.close(); } catch (Exception ignore) {} }
            }
            cleanupOldLogs();
        } catch (Throwable t) { Log.w(TAG, "write error", t); }
    }

    public File getLogsDir() { return new File(app.getFilesDir(), "smartlock_logs"); }

    private static String dayKey(long ts) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT);
        return sdf.format(new java.util.Date(ts));
    }

    private static String toJsonLine(long ts, String type, String gatewayId, String lockId, boolean online, String cause) {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("ts", ts); o.put("type", type); o.put("online", online);
            if (gatewayId != null) o.put("gatewayId", gatewayId);
            if (lockId != null) o.put("lockId", lockId);
            if (cause != null) o.put("cause", cause);
            return o.toString();
        } catch (Throwable ignore) {
            return "{" +
                    "\"ts\":" + ts + "," +
                    "\"type\":\"" + type + "\"," +
                    "\"online\":" + online + "," +
                    "\"gatewayId\":\"" + (gatewayId==null?"":gatewayId) + "\"," +
                    "\"lockId\":\"" + (lockId==null?"":lockId) + "\"," +
                    "\"cause\":\"" + (cause==null?"":cause) + "\"}";
        }
    }

    public void cleanupOldLogs() {
        try {
            File dir = getLogsDir();
            if (!dir.exists()) return;
            int days = Math.max(1, settings.getRetentionDays());
            long keepFrom = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L;
            String minKeep = dayKey(keepFrom);
            File[] files = dir.listFiles((d, name) -> name != null && name.startsWith("online_") && name.endsWith(".log"));
            if (files == null) return;
            for (File f : files) {
                String name = f.getName();
                int us = name.indexOf('_'); int dot = name.indexOf('.');
                if (us >= 0 && dot > us) {
                    String key = name.substring(us + 1, dot);
                    if (key.compareTo(minKeep) < 0) f.delete();
                }
            }
        } catch (Throwable ignore) {}
    }
}
