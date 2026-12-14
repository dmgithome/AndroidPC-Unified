package com.hzmct.androidpc.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.preference.EditTextPreference;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SeekBarPreference;
import androidx.preference.SwitchPreferenceCompat;

import com.hzmct.androidpc.R;

public class SettingsFragment extends PreferenceFragmentCompat {
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.prefs_main, rootKey);

        Context ctx = requireContext();
        AlertSettings alert = new AlertSettings(ctx);
        SharedPreferences onlineSp = ctx.getSharedPreferences("OnlineStatePrefs", Context.MODE_PRIVATE);

        // 打开无弹窗设置页（系统）
        Preference openSystem = findPreference("open_system_settings");
        if (openSystem != null) openSystem.setOnPreferenceClickListener(p -> { startActivity(new android.content.Intent(requireContext(), SettingsNoDialogActivity.class)); return true; });

        // 版本展示与内网自更新
        com.hzmct.androidpc.common.update.AppUpdateManager updateMgr =
                com.hzmct.androidpc.common.update.AppUpdateManager.getInstance(ctx);
        Preference checkUpdate = findPreference("check_app_update");
        if (checkUpdate != null) {
            String lastResult = updateMgr.getLastInstallResult();
            checkUpdate.setSummary("当前版本 v" + updateMgr.getCurrentVersionName()
                    + " (code " + updateMgr.getCurrentVersionCode() + ") · 点击检查内网更新"
                    + (lastResult.isEmpty() ? "" : "\n" + lastResult));
            checkUpdate.setOnPreferenceClickListener(p -> {
                triggerManualUpdateCheck(updateMgr, checkUpdate);
                return true;
            });
        }
        SwitchPreferenceCompat silentSwitch = findPreference("auto_silent_update");
        if (silentSwitch != null) {
            silentSwitch.setChecked(updateMgr.isAutoSilentEnabled());
            silentSwitch.setOnPreferenceChangeListener((p, v) -> {
                updateMgr.setAutoSilentEnabled(Boolean.TRUE.equals(v));
                return true;
            });
        }

        // 报警类
        SwitchPreferenceCompat sound = findPreference("sound_enabled");
        if (sound != null) sound.setOnPreferenceChangeListener((p, v) -> { alert.setSoundEnabled((Boolean) v); broadcastSettingsChanged(); return true; });
        SwitchPreferenceCompat cont = findPreference("continuous_sound");
        if (cont != null) cont.setOnPreferenceChangeListener((p, v) -> { alert.setContinuousSound((Boolean) v); broadcastSettingsChanged(); return true; });
        SwitchPreferenceCompat banner = findPreference("banner_enabled");
        if (banner != null) banner.setOnPreferenceChangeListener((p, v) -> { alert.setBannerEnabled((Boolean) v); broadcastSettingsChanged(); return true; });

        SeekBarPreference vol = findPreference("sound_volume");
        if (vol != null) {
            vol.setMin(0); vol.setMax(100); vol.setValue(alert.getSoundVolumePercent());
            vol.setOnPreferenceChangeListener((p, v) -> { alert.setSoundVolumePercent((Integer) v); broadcastSettingsChanged(); return true; });
        }

        // 打开无弹窗设置页（报警阈值）
        Preference openAlert = findPreference("open_alert_thresholds");
        if (openAlert != null) openAlert.setOnPreferenceClickListener(p -> { startActivity(new android.content.Intent(requireContext(), SettingsNoDialogActivity.class)); return true; });
        // 打开无弹窗设置页（智能锁/ RFID 阈值）
        Preference openSl = findPreference("open_smartlock_thresholds");
        if (openSl != null) openSl.setOnPreferenceClickListener(p -> { startActivity(new android.content.Intent(requireContext(), SettingsNoDialogActivity.class)); return true; });
        // 刷卡登录后自动开门（默认关闭）：写入 SmartLockPrefs，便于各模块统一读取
        SwitchPreferenceCompat autoOpen = findPreference("auto_open_after_nfc_login");
        if (autoOpen != null) {
            // 初始化时同步默认值到 SmartLockPrefs（仅首次缺省时）
            try {
                boolean def = false;
                android.content.SharedPreferences sl = getSmartLockSp();
                if (!sl.contains("auto_open_after_nfc_login")) {
                    sl.edit().putBoolean("auto_open_after_nfc_login", def).apply();
                }
            } catch (Throwable ignore) {}
            autoOpen.setOnPreferenceChangeListener((p, v) -> {
                boolean enabled = (Boolean) v;
                getSmartLockSp().edit().putBoolean("auto_open_after_nfc_login", enabled).apply();
                return true;
            });
        }

        // 刷卡验证通过后开门（默认关闭）：写入 SmartLockPrefs
        SwitchPreferenceCompat openOnVerify = findPreference("open_on_card_verify_success");
        if (openOnVerify != null) {
            try {
                boolean def = false;
                android.content.SharedPreferences sl = getSmartLockSp();
                if (!sl.contains("open_on_card_verify_success")) {
                    sl.edit().putBoolean("open_on_card_verify_success", def).apply();
                }
            } catch (Throwable ignore) {}
            openOnVerify.setOnPreferenceChangeListener((p, v) -> {
                boolean enabled = (Boolean) v;
                getSmartLockSp().edit().putBoolean("open_on_card_verify_success", enabled).apply();
                return true;
            });
        }
        Preference openRfidThres = findPreference("open_rfid_thresholds");
        if (openRfidThres != null) openRfidThres.setOnPreferenceClickListener(p -> { startActivity(new android.content.Intent(requireContext(), SettingsNoDialogActivity.class)); return true; });

        Preference unmute = findPreference("unmute_current_event");
        if (unmute != null) {
            unmute.setOnPreferenceClickListener(p -> {
                long seq = onlineSp.getLong("offline_event_seq", 0L);
                long newMuted = Math.max(0L, seq - 1L);
                onlineSp.edit().putLong("muted_event_seq", newMuted).apply();
                try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(ctx.getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
                android.widget.Toast.makeText(ctx, "已恢复提醒", android.widget.Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        // SmartLock IDs
        EditTextPreference gwId = findPreference("gateway_id");
        EditTextPreference lockId = findPreference("lock_id");
        if (gwId != null) gwId.setOnPreferenceChangeListener((p, v) -> { getSmartLockSp().edit().putString("gateway_id", String.valueOf(v)).apply(); broadcastSettingsChanged(); return true; });
        if (lockId != null) lockId.setOnPreferenceChangeListener((p, v) -> { getSmartLockSp().edit().putString("lock_id", String.valueOf(v)).apply(); broadcastSettingsChanged(); return true; });

        // 打开无弹窗设置页（MQTT）
        Preference openMqtt = findPreference("open_mqtt_settings_nodialog");
        if (openMqtt != null) openMqtt.setOnPreferenceClickListener(p -> { startActivity(new android.content.Intent(requireContext(), SettingsNoDialogActivity.class)); return true; });

        Preference openRfid = findPreference("open_rfid_settings");
        if (openRfid != null) {
            openRfid.setOnPreferenceClickListener(p -> {
                try {
                    startActivity(new android.content.Intent(requireContext(), com.hzmct.androidpc.rfid.settings.RfidSettingsActivity.class));
                } catch (Throwable ignore) {}
                return true;
            });
        }

        // 打开网络设置
        Preference openNetwork = findPreference("open_network_settings");
        if (openNetwork != null) {
            openNetwork.setOnPreferenceClickListener(p -> {
                try {
                    startActivity(new android.content.Intent(requireContext(), com.hzmct.androidpc.settings.NetworkSettingsActivity.class));
                } catch (Throwable ignore) {}
                return true;
            });
            // 订阅集中状态：在设置页展示简要在线状态（作为示例）
            try {
                com.hzmct.androidpc.common.status.StatusViewModel vm =
                        new ViewModelProvider(requireActivity()).get(com.hzmct.androidpc.common.status.StatusViewModel.class);
                vm.getStatus().observe(this, s -> {
                    String summary = (s.gatewayOnline ? "网关在线" : "网关离线") + " / " + (s.lockOnline ? "锁在线" : "锁离线");
                    openNetwork.setSummary(summary);
                });
            } catch (Throwable ignore) {}
        }
    }

    private void triggerManualUpdateCheck(
            com.hzmct.androidpc.common.update.AppUpdateManager updateMgr,
            Preference checkUpdatePref
    ) {
        if (!isAdded()) return;
        Context ctx = requireContext();
        checkUpdatePref.setSummary("正在检查内网更新...");
        updateMgr.checkForUpdate(new com.hzmct.androidpc.common.update.AppUpdateManager.CheckCallback() {
            @Override
            public void onUpdateAvailable(com.hzmct.androidpc.common.update.AppUpdateManager.UpdateManifest manifest) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("发现新版本 v" + manifest.versionName + " (code " + manifest.versionCode + ")");
                StringBuilder msg = new StringBuilder();
                msg.append("当前版本: v").append(updateMgr.getCurrentVersionName())
                        .append(" (").append(updateMgr.getCurrentVersionCode()).append(")\n");
                msg.append("最新版本: v").append(manifest.versionName)
                        .append(" (").append(manifest.versionCode).append(")");
                if (manifest.notes != null && !manifest.notes.trim().isEmpty()) {
                    msg.append("\n\n更新说明:\n").append(manifest.notes.trim());
                }
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("发现新版本")
                        .setMessage(msg.toString())
                        .setPositiveButton("立即更新", (d, w) -> startDownloadAndInstall(updateMgr, checkUpdatePref, manifest))
                        .setNegativeButton("稍后", null)
                        .show();
            }

            @Override
            public void onUpToDate(String currentVersionName, long currentVersionCode) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("当前已是最新版本 v" + currentVersionName + " (code " + currentVersionCode + ")");
                android.widget.Toast.makeText(ctx, "当前已是最新版本", android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("当前版本 v" + updateMgr.getCurrentVersionName()
                        + " (code " + updateMgr.getCurrentVersionCode() + ") · 检查失败");
                android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }

    private void startDownloadAndInstall(
            com.hzmct.androidpc.common.update.AppUpdateManager updateMgr,
            Preference checkUpdatePref,
            com.hzmct.androidpc.common.update.AppUpdateManager.UpdateManifest manifest
    ) {
        if (!isAdded()) return;
        Context ctx = requireContext();
        checkUpdatePref.setSummary("正在下载 v" + manifest.versionName + " (0%)...");
        updateMgr.downloadAndInstall(manifest, true, new com.hzmct.androidpc.common.update.AppUpdateManager.DownloadInstallCallback() {
            @Override
            public void onProgress(int percent, long downloadedBytes, long totalBytes) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("正在下载 v" + manifest.versionName + " (" + percent + "%)...");
            }

            @Override
            public void onSilentInstallConfirmed() {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("已确认安装新版本");
                android.widget.Toast.makeText(ctx, "已确认安装新版本", android.widget.Toast.LENGTH_LONG).show();
            }

            @Override
            public void onPromptInstall(java.io.File apkFile, boolean needsPermissionSetting) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("新版本已下载完成，等待安装确认");
                if (needsPermissionSetting) {
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                            .setTitle("需要开启安装权限")
                            .setMessage("首次应用内升级需要开启「允许安装未知应用」权限，开启后返回再次点击安装即可。")
                            .setPositiveButton("去开启", (d, w) -> updateMgr.launchSystemInstaller(requireContext(), apkFile))
                            .setNegativeButton("取消", null)
                            .show();
                } else {
                    updateMgr.launchSystemInstaller(requireContext(), apkFile);
                }
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                checkUpdatePref.setSummary("更新失败: " + message);
                android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }

    private int parseInt(Object v, int def) {
        try { return Integer.parseInt(String.valueOf(v)); } catch (Throwable t) { return def; }
    }

    private void broadcastSettingsChanged() {
        try { requireContext().sendBroadcast(new android.content.Intent("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED").setPackage(requireContext().getPackageName())); } catch (Throwable ignore) {}
        try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(requireContext().getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
    }

    private SharedPreferences getSmartLockSp() {
        return requireContext().getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
    }

    private SharedPreferences getMqttSp() {
        return requireContext().getSharedPreferences("MqttClientPrefs", Context.MODE_PRIVATE);
    }

    private void applyAndReconnectMqtt() {
        try {
            com.hzmct.androidpc.common.AndroidPCApplication app = (com.hzmct.androidpc.common.AndroidPCApplication) requireActivity().getApplication();
            com.hzmct.androidpc.lock.util.SimpleMqttClientManager mgr = app.getMqttClientManager();
            SharedPreferences sp = getMqttSp();
            String brokerUrl = sp.getString("broker_url", "");
            String username = sp.getString("username", "");
            String password = sp.getString("password", "");
            String clientId = sp.getString("client_id", "");
            if (brokerUrl != null && !brokerUrl.isEmpty()) mgr.setBrokerUrl(brokerUrl);
            mgr.setAuth(username == null ? "" : username, password == null ? "" : password);
            if (clientId != null && !clientId.isEmpty()) mgr.setClientId(clientId);
            try { mgr.disconnect(); } catch (Throwable ignore) {}
            mgr.connectToBroker();
        } catch (Throwable ignore) {}
    }
}
