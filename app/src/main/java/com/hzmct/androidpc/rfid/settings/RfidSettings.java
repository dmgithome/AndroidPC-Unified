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

    private int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}

