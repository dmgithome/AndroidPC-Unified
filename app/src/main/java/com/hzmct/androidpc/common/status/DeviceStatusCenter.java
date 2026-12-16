package com.hzmct.androidpc.common.status;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import com.hzmct.androidpc.rfid.service.RfidStatus;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;

/**
 * DeviceStatusCenter
 * 统一聚合设备在线状态（MQTT/网关/锁/RFID）与关键细节（电量/锁状态/门磁）。
 * 聚合本次 RFID 检测结果、设备事件记录和网关广播。
 */
public class DeviceStatusCenter {
    public static class DeviceStatus {
        public boolean mqttOnline;
        public boolean gatewayConfigured;
        public boolean gatewayOnline;
        public boolean lockOnline;
        public RfidStatus rfidStatus;
        public boolean alertActive;
        public int battery;       // -1 未知
        public int lockState;     // Integer.MIN_VALUE 未知
        public int openState;     // Integer.MIN_VALUE 未知
        public long lastLockUpdateMs; // 0 未知
    }

    public interface Listener { void onStatus(DeviceStatus status); }

    private final Context app;
    private final SharedPreferences sp;
    private final SharedPreferences lockSettings;
    private final SharedPreferences.OnSharedPreferenceChangeListener spListener = (sharedPreferences, key) -> notifyChanged();
    private final BroadcastReceiver br = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { notifyChanged(); }
    };

    private final java.util.Set<Listener> listeners = new java.util.concurrent.CopyOnWriteArraySet<>();

    private static volatile DeviceStatusCenter instance;
    public static DeviceStatusCenter get(Context ctx) {
        if (instance == null) {
            synchronized (DeviceStatusCenter.class) {
                if (instance == null) instance = new DeviceStatusCenter(ctx.getApplicationContext());
            }
        }
        return instance;
    }

    private DeviceStatusCenter(Context app) {
        this.app = app;
        this.sp = app.getSharedPreferences("OnlineStatePrefs", Context.MODE_PRIVATE);
        lockSettings = app.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
        lockSettings.registerOnSharedPreferenceChangeListener(spListener);
        // 监听 SP 变更
        try { sp.registerOnSharedPreferenceChangeListener(spListener); } catch (Throwable ignore) {}
        // 监听服务广播（网关在线/锁在线/细节）
        try {
            IntentFilter f = new IntentFilter("com.hzmct.androidpc.smartlock.STATUS_UPDATE");
            f.addAction(OnlineEventLogger.ACTION_RFID_STATUS_CHANGED);
            f.addAction(OnlineEventLogger.ACTION_MQTT_STATUS_CHANGED);
            androidx.core.content.ContextCompat.registerReceiver(app, br, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Throwable ignore) {}
    }

    public void register(Listener l) {
        if (l == null) return;
        listeners.add(l);
        // 首次立即向新监听器派发一次快照
        try { l.onStatus(snapshot()); } catch (Throwable ignore) {}
    }

    public void unregister(Listener l) {
        if (l != null) listeners.remove(l);
    }

    private void notifyChanged() {
        if (listeners.isEmpty()) return;
        DeviceStatus current = snapshot();
        for (Listener l : listeners) {
            try { l.onStatus(current); } catch (Throwable ignore) {}
        }
    }

    public DeviceStatus snapshot() {
        DeviceStatus s = new DeviceStatus();
        s.mqttOnline = OnlineEventLogger.get(app).isMqttOnline();
        s.gatewayConfigured = !lockSettings.getString("gateway_id", "").trim().isEmpty();
        s.gatewayOnline = sp.getBoolean("gateway_online", false);
        s.lockOnline = sp.getBoolean("lock_online", false);
        s.rfidStatus = OnlineEventLogger.get(app).getRfidStatus();
        s.alertActive = sp.getBoolean("alert_active", false);
        s.battery = sp.getInt("lock_battery", -1);
        s.lockState = sp.getInt("lock_state", Integer.MIN_VALUE);
        s.openState = sp.getInt("door_state", Integer.MIN_VALUE);
        s.lastLockUpdateMs = sp.getLong("lock_last_update_ms", 0L);
        return s;
    }

    public void destroy() {
        lockSettings.unregisterOnSharedPreferenceChangeListener(spListener);
        try { sp.unregisterOnSharedPreferenceChangeListener(spListener); } catch (Throwable ignore) {}
        try { app.unregisterReceiver(br); } catch (Throwable ignore) {}
    }
}

