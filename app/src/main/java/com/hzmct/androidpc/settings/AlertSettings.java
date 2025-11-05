package com.hzmct.androidpc.settings;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.TimeUnit;

public class AlertSettings {
    private static final String PREFS = "AlertPrefs";
    private static final String KEY_LOCK_QUERY_INTERVAL_MIN = "lock_query_interval_min";
    private static final String LEGACY_LOCK_QUERY_INTERVAL_MS = "lock_query_interval_ms";
    private static final int DEFAULT_LOCK_QUERY_INTERVAL_MIN = 10;
    private final SharedPreferences sp;

    public AlertSettings(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public int getRetentionDays() { return sp.getInt("retention_days", 3); }
    public void setRetentionDays(int days) { sp.edit().putInt("retention_days", days).apply(); }

    public long getGatewayHeartbeatOfflineMs() { return sp.getLong("gw_offline_ms", 60_000L); }
    public void setGatewayHeartbeatOfflineMs(long ms) { sp.edit().putLong("gw_offline_ms", ms).apply(); }

    public int getLockQueryIntervalMinutes() {
        if (sp.contains(LEGACY_LOCK_QUERY_INTERVAL_MS)) {
            long legacyMs = sp.getLong(LEGACY_LOCK_QUERY_INTERVAL_MS, TimeUnit.MINUTES.toMillis(DEFAULT_LOCK_QUERY_INTERVAL_MIN));
            int migrated = (int) Math.max(1, TimeUnit.MILLISECONDS.toMinutes(Math.max(0L, legacyMs)));
            sp.edit()
                    .remove(LEGACY_LOCK_QUERY_INTERVAL_MS)
                    .putInt(KEY_LOCK_QUERY_INTERVAL_MIN, migrated)
                    .apply();
        }
        int stored = sp.getInt(KEY_LOCK_QUERY_INTERVAL_MIN, DEFAULT_LOCK_QUERY_INTERVAL_MIN);
        return Math.max(1, stored);
    }

    public void setLockQueryIntervalMinutes(int minutes) {
        int sanitized = Math.max(1, minutes);
        sp.edit()
                .putInt(KEY_LOCK_QUERY_INTERVAL_MIN, sanitized)
                .remove(LEGACY_LOCK_QUERY_INTERVAL_MS)
                .apply();
    }

    public long getLockOfflineGraceMs() { return sp.getLong("lock_offline_grace_ms", 10_000L); }
    public void setLockOfflineGraceMs(long ms) { sp.edit().putLong("lock_offline_grace_ms", ms).apply(); }

    public boolean isSoundEnabled() { return sp.getBoolean("sound_enabled", true); }
    public void setSoundEnabled(boolean on) { sp.edit().putBoolean("sound_enabled", on).apply(); }

    public int getSoundVolumePercent() { return sp.getInt("sound_volume", 80); } // 0~100
    public void setSoundVolumePercent(int p) { sp.edit().putInt("sound_volume", Math.max(0, Math.min(100, p))).apply(); }

    public boolean isBannerEnabled() { return sp.getBoolean("banner_enabled", true); }
    public void setBannerEnabled(boolean on) { sp.edit().putBoolean("banner_enabled", on).apply(); }

    public boolean isContinuousSound() { return sp.getBoolean("continuous_sound", true); }
    public void setContinuousSound(boolean on) { sp.edit().putBoolean("continuous_sound", on).apply(); }

    // 统一报警延时（秒）
    public int getOfflineAlertDelaySec() { return sp.getInt("offline_alert_delay_sec", 10); }
    public void setOfflineAlertDelaySec(int sec) { sp.edit().putInt("offline_alert_delay_sec", Math.max(0, sec)).apply(); }

    // RFID 心跳轮询间隔（秒），独立于门锁查询间隔，默认60s
    public int getRfidHeartbeatIntervalSec() { return sp.getInt("rfid_heartbeat_interval_sec", 60); }
    public void setRfidHeartbeatIntervalSec(int sec) { sp.edit().putInt("rfid_heartbeat_interval_sec", Math.max(5, sec)).apply(); }
}
