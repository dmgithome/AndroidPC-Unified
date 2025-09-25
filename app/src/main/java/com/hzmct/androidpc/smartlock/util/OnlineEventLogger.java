package com.hzmct.androidpc.smartlock.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.hzmct.androidpc.settings.AlertSettings;

import java.io.File;

/** 统一的在线事件日志记录工具（保留最近N天）。 */
public class OnlineEventLogger {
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
    private final Object lock = new Object();
    private final SharedPreferences stateSp;
    private final HeartbeatAlertManager alert;

    private OnlineEventLogger(Context app) {
        this.app = app;
        this.settings = new AlertSettings(app);
        this.stateSp = app.getSharedPreferences(PREFS_STATE, Context.MODE_PRIVATE);
        this.alert = new HeartbeatAlertManager(app);
    }

    public void logGateway(boolean online, String cause, String gatewayId, String lockId) { write("gateway", online, cause, gatewayId, lockId); setBool("gateway_online", online); refreshAlert(); }
    public void logLock(boolean online, String cause, String gatewayId, String lockId) { write("lock", online, cause, gatewayId, lockId); setBool("lock_online", online); refreshAlert(); }
    public void logMqtt(boolean online, String cause) { write("mqtt", online, cause, null, null); setBool("mqtt_online", online); refreshAlert(); }
    public void logRfid(boolean online, String cause) { write("rfid", online, cause, null, null); setBool("rfid_online", online); refreshAlert(); }

    public boolean isAnyOffline() {
        return !(stateSp.getBoolean("gateway_online", false)
                && stateSp.getBoolean("lock_online", false)
                && stateSp.getBoolean("mqtt_online", false)
                && stateSp.getBoolean("rfid_online", false));
    }

    public void refreshAlert() {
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
        if (anyOff) {
            if (since == 0L) {
                since = now;
                stateSp.edit().putLong("offline_since_ms", since).apply();
            }
            active = notMuted && (now - since) >= (delaySec * 1000L);
        } else {
            if (since != 0L) stateSp.edit().putLong("offline_since_ms", 0L).apply();
            active = false;
        }

        // 将激活态写入，供横幅与其他组件读取
        stateSp.edit().putBoolean("alert_active", active).apply();
        // 蜂鸣仅由激活态+声音配置决定（与横幅显示无关）
        alert.updateAlertState(active);
    }

    private void setBool(String k, boolean v) { stateSp.edit().putBoolean(k, v).apply(); }

    private void write(String type, boolean online, String cause, String gatewayId, String lockId) {
        try {
            // 去重：仅在状态变化时写入
            String key = "last_" + type + "_online";
            boolean last = stateSp.getBoolean(key, !online);
            if (last == online) return;
            stateSp.edit().putBoolean(key, online).apply();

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
            // 离线事件：递增事件序号，用于按事件静音
            if (!online) {
                long seq = stateSp.getLong("offline_event_seq", 0L) + 1L;
                stateSp.edit().putLong("offline_event_seq", seq).apply();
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
