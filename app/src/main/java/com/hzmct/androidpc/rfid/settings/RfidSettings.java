package com.hzmct.androidpc.rfid.settings;

import android.content.Context;
import android.content.SharedPreferences;

public class RfidSettings {
    private static final String PREFS = "rfid_settings_prefs";

    private static final String KEY_IP = "rfid_device_ip";
    private static final String KEY_PORT = "rfid_device_port";
    private static final String KEY_ANTENNA_MASK = "rfid_antenna_mask";
    private static final String KEY_GPO1_MS = "rfid_gpo1_pulse_ms";
    private static final String KEY_GPO2_MS = "rfid_gpo2_pulse_ms";
    private static final String KEY_AUTOSTART = "rfid_autostart_on_boot";
    private static final String KEY_MONITOR_ENABLED = "rfid_monitor_enabled";
    private static final String KEY_SILENT_RECORD_ONLY = "rfid_silent_record_only";
    private static final String KEY_ALERT_COOLDOWN_SEC = "rfid_alert_cooldown_sec";
    private static final String KEY_GATE_DEVICE_ID = "rfid_gate_device_id";
    public static final int DEFAULT_ALERT_COOLDOWN_SEC = 30;

    private final SharedPreferences sp;

    public RfidSettings(Context context) {
        this.sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getDeviceIp() { return sp.getString(KEY_IP, ""); }
    public void setDeviceIp(String ip) { sp.edit().putString(KEY_IP, ip == null ? "" : ip).apply(); }

    public int getDevicePort() { return sp.getInt(KEY_PORT, 8160); }
    public void setDevicePort(int port) { sp.edit().putInt(KEY_PORT, port).apply(); }

    /** 当前配置的读写器地址，空串表示尚未配置有效的地址和端口。 */
    public String getReaderAddress() {
        String host = getDeviceIp().trim();
        int port = getDevicePort();
        return host.isEmpty() || port < 1 || port > 65535 ? "" : host + ":" + port;
    }

    public void registerConnectionListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        sp.registerOnSharedPreferenceChangeListener(listener);
    }

    public static boolean isConnectionSetting(String key) {
        return key == null || KEY_IP.equals(key) || KEY_PORT.equals(key) || KEY_MONITOR_ENABLED.equals(key);
    }

    public int getAntennaMask() { return sp.getInt(KEY_ANTENNA_MASK, 1); }
    public void setAntennaMask(int mask) { sp.edit().putInt(KEY_ANTENNA_MASK, mask).apply(); }

    public int getGpo1PulseMs() { return sp.getInt(KEY_GPO1_MS, 800); }
    public void setGpo1PulseMs(int ms) { sp.edit().putInt(KEY_GPO1_MS, clamp(ms, 50, 5000)).apply(); }

    public int getGpo2PulseMs() { return sp.getInt(KEY_GPO2_MS, 800); }
    public void setGpo2PulseMs(int ms) { sp.edit().putInt(KEY_GPO2_MS, clamp(ms, 50, 5000)).apply(); }

    public boolean isAutostartOnBoot() { return sp.getBoolean(KEY_AUTOSTART, true); }
    public void setAutostartOnBoot(boolean on) { sp.edit().putBoolean(KEY_AUTOSTART, on).apply(); }

    public boolean isMonitorEnabled() { return sp.getBoolean(KEY_MONITOR_ENABLED, true); }
    public void setMonitorEnabled(boolean on) { sp.edit().putBoolean(KEY_MONITOR_ENABLED, on).apply(); }

    /** 静默记录模式：为 true 时照常记录未取用异常，但不触发 GPO1/GPO2 脉冲与本机报警提示音。 */
    public boolean isSilentRecordOnly() { return sp.getBoolean(KEY_SILENT_RECORD_ONLY, false); }
    public void setSilentRecordOnly(boolean on) { sp.edit().putBoolean(KEY_SILENT_RECORD_ONLY, on).apply(); }

    /** 同一院内码未取用重复报警冷却秒数（0 表示关闭冷却，默认 30 秒）。 */
    public int getAlertCooldownSec() {
        return clamp(sp.getInt(KEY_ALERT_COOLDOWN_SEC, DEFAULT_ALERT_COOLDOWN_SEC), 0, 3600);
    }
    public void setAlertCooldownSec(int sec) {
        sp.edit().putInt(KEY_ALERT_COOLDOWN_SEC, clamp(sec, 0, 3600)).apply();
    }

    public String getGateDeviceId() { return sp.getString(KEY_GATE_DEVICE_ID, ""); }
    public void setGateDeviceId(String id) { sp.edit().putString(KEY_GATE_DEVICE_ID, id == null ? "" : id.trim()).apply(); }

    /** 优先使用手动配置的通道门标识，未配置时回退为系统 ANDROID_ID（与 PDA device_id 口径一致）。 */
    public String resolveGateDeviceId(Context context) {
        String configured = getGateDeviceId().trim();
        if (!configured.isEmpty()) return configured;
        String androidId = android.provider.Settings.Secure.getString(
                context.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.trim().isEmpty()) {
            throw new IllegalStateException("通道门设备标识为空，请在 RFID 设置中填写通道门标识");
        }
        return "gate-" + androidId.trim();
    }

    private int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}

