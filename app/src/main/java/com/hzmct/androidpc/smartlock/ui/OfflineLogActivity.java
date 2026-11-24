package com.hzmct.androidpc.smartlock.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.status.StatusRepository;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 离线日志聚合页：四个卡片（网关/锁/MQTT/RFID），展示近3天关键统计，点击进入明细。
 */
public class OfflineLogActivity extends AppCompatActivity implements View.OnClickListener {
    private CardView cardGateway, cardLock, cardMqtt, cardRfid;
    private TextView tvGateway, tvLock, tvMqtt, tvRfid;
    private TextView tvGatewayStatus, tvLockStatus, tvMqttStatus, tvRfidStatus;
    private TextView tvGatewayOfflineCount, tvLockOfflineCount, tvMqttOfflineCount, tvRfidOfflineCount;
    // settings
    private android.widget.CompoundButton swSound, swContinuous, swBanner;
    private android.widget.SeekBar sbVolume; private TextView tvVolume;
    private android.widget.EditText etDays, etGwSec, etLockQueryMin, etLockGraceSec, etAlertDelaySec, etRfidHeartbeatSec;

    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline_log);
        cardGateway = findViewById(R.id.card_gateway);
        cardLock = findViewById(R.id.card_lock);
        cardMqtt = findViewById(R.id.card_mqtt);
        cardRfid = findViewById(R.id.card_rfid);
        tvGateway = findViewById(R.id.tv_gateway_summary);
        tvLock = findViewById(R.id.tv_lock_summary);
        tvMqtt = findViewById(R.id.tv_mqtt_summary);
        tvRfid = findViewById(R.id.tv_rfid_summary);
        tvGatewayStatus = findViewById(R.id.tv_gateway_status);
        tvLockStatus = findViewById(R.id.tv_lock_status);
        tvMqttStatus = findViewById(R.id.tv_mqtt_status);
        tvRfidStatus = findViewById(R.id.tv_rfid_status);
        tvGatewayOfflineCount = findViewById(R.id.tv_gateway_offline_count);
        tvLockOfflineCount = findViewById(R.id.tv_lock_offline_count);
        tvMqttOfflineCount = findViewById(R.id.tv_mqtt_offline_count);
        tvRfidOfflineCount = findViewById(R.id.tv_rfid_offline_count);
        cardGateway.setOnClickListener(this);
        cardLock.setOnClickListener(this);
        cardMqtt.setOnClickListener(this);
        cardRfid.setOnClickListener(this);
        // settings binding
        swSound = findViewById(R.id.sw_sound);
        swContinuous = findViewById(R.id.sw_continuous);
        swBanner = findViewById(R.id.sw_banner);
        sbVolume = findViewById(R.id.sb_volume); tvVolume = findViewById(R.id.tv_volume);
        etDays = findViewById(R.id.et_days); etGwSec = findViewById(R.id.et_gw_offline_sec);
        etLockQueryMin = findViewById(R.id.et_lock_query_min); etLockGraceSec = findViewById(R.id.et_lock_grace_sec);
        etAlertDelaySec = findViewById(R.id.et_alert_delay_sec);
        etRfidHeartbeatSec = findViewById(R.id.et_rfid_heartbeat_sec);
        initSettingsUI();
        StatusRepository.get(this).status().observe(this, status ->
                status.rfidStatus.render(tvRfidStatus, R.string.device_status_format));
        refreshSummary();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshSummary();
    }

    private void refreshSummary() {
        Summary gw = calcSummary("gateway");
        Summary lk = calcSummary("lock");
        Summary mq = calcSummary("mqtt");
        Summary rf = calcSummary("rfid");
        tvGateway.setText(format(gw));
        tvLock.setText(format(lk));
        tvMqtt.setText(format(mq));
        tvRfid.setText(format(rf));
        // 当前在线状态取自 OnlineStatePrefs
        android.content.SharedPreferences sp = getSharedPreferences("OnlineStatePrefs", MODE_PRIVATE);
        setStatus(tvGatewayStatus, sp.getBoolean("gateway_online", false));
        setStatus(tvLockStatus, sp.getBoolean("lock_online", false));
        setStatus(tvMqttStatus, sp.getBoolean("mqtt_online", false));
        // 离线次数从 summary.down
        tvGatewayOfflineCount.setText("离线次数：" + gw.down);
        tvLockOfflineCount.setText("离线次数：" + lk.down);
        tvMqttOfflineCount.setText("离线次数：" + mq.down);
        tvRfidOfflineCount.setText("离线次数：" + rf.down);
    }

    private void setStatus(TextView tv, boolean online) {
        tv.setText("状态：" + (online ? "在线" : "离线"));
        tv.setTextColor(getResources().getColor(online ? android.R.color.holo_green_dark : android.R.color.holo_red_dark));
    }

    private String format(Summary s) {
        if (s == null) return "--";
        return "上线:" + s.up + "  离线:" + s.down + (s.lastOnline != null ? ("  最近:" + s.lastOnline) : "");
    }

    private static class Summary { int up; int down; String lastOnline; }

    private Summary calcSummary(String type) {
        try {
            File dir = new File(getFilesDir(), "smartlock_logs");
            File[] files = dir.listFiles((d, name) -> name != null && name.startsWith("online_") && name.endsWith(".log"));
            if (files == null || files.length == 0) return new Summary();
            // 简单按名字排序
            java.util.Arrays.sort(files, (a,b) -> a.getName().compareTo(b.getName()));
            Summary s = new Summary();
            for (File f : files) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.contains("\"type\":\"" + type + "\"")) continue;
                        boolean online = line.contains("\"online\":true");
                        if (online) s.up++; else s.down++;
                        if (online) {
                            // 提取最近一次上线时间（简易展示）
                            int i = line.indexOf("\"ts\":");
                            if (i >= 0) {
                                int j = line.indexOf(',', i);
                                String ts = (j>i) ? line.substring(i+5, j) : null;
                                if (ts != null) s.lastOnline = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.ROOT)
                                        .format(new java.util.Date(Long.parseLong(ts.trim())));
                            }
                        }
                    }
                }
            }
            return s;
        } catch (Throwable ignore) { return new Summary(); }
    }

    @Override public void onClick(View v) {
        String type = null;
        int id = v.getId();
        if (id == R.id.card_gateway) type = "gateway";
        else if (id == R.id.card_lock) type = "lock";
        else if (id == R.id.card_mqtt) type = "mqtt";
        else if (id == R.id.card_rfid) type = "rfid";
        if (type != null) {
            android.content.Intent i = new android.content.Intent(this, OfflineLogDetailActivity.class);
            i.putExtra("type", type);
            startActivity(i);
        }
    }

    private void initSettingsUI() {
        com.hzmct.androidpc.settings.AlertSettings as = new com.hzmct.androidpc.settings.AlertSettings(this);
        swSound.setChecked(as.isSoundEnabled());
        swContinuous.setChecked(as.isContinuousSound());
        swBanner.setChecked(as.isBannerEnabled());
        int vol = as.getSoundVolumePercent(); sbVolume.setProgress(vol); tvVolume.setText(vol + "%");
        etDays.setText(String.valueOf(as.getRetentionDays()));
        etGwSec.setText(String.valueOf(as.getGatewayHeartbeatOfflineMs()/1000));
        etLockQueryMin.setText(String.valueOf(as.getLockQueryIntervalMinutes()));
        etLockGraceSec.setText(String.valueOf(as.getLockOfflineGraceMs()/1000));
        if (etAlertDelaySec != null) etAlertDelaySec.setText(String.valueOf(as.getOfflineAlertDelaySec()));
        if (etRfidHeartbeatSec != null) etRfidHeartbeatSec.setText(String.valueOf(as.getRfidHeartbeatIntervalSec()));
        sbVolume.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) { tvVolume.setText(progress + "%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
        });
        findViewById(R.id.btn_save_alert).setOnClickListener(v -> {
            try {
                as.setSoundEnabled(swSound.isChecked());
                as.setContinuousSound(swContinuous.isChecked());
                as.setBannerEnabled(swBanner.isChecked());
                as.setSoundVolumePercent(sbVolume.getProgress());
                as.setRetentionDays(parseInt(etDays, 3));
                as.setGatewayHeartbeatOfflineMs(parseInt(etGwSec, 60) * 1000L);
                as.setLockQueryIntervalMinutes(parseInt(etLockQueryMin, 10));
                as.setLockOfflineGraceMs(parseInt(etLockGraceSec, 10) * 1000L);
                as.setOfflineAlertDelaySec(parseInt(etAlertDelaySec, 10));
                as.setRfidHeartbeatIntervalSec(parseInt(etRfidHeartbeatSec, 60));
                // 广播通知服务刷新间隔/策略
                android.content.Intent i = new android.content.Intent("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED").setPackage(getPackageName());
                sendBroadcast(i);
                // 刷新一次报警器状态
                try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
                android.widget.Toast.makeText(this, "已保存", android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                android.widget.Toast.makeText(this, "保存失败:" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_unmute_alert).setOnClickListener(v -> {
            try {
                android.content.SharedPreferences sp = getSharedPreferences("OnlineStatePrefs", MODE_PRIVATE);
                long seq = sp.getLong("offline_event_seq", 0L);
                // 允许当前离线事件再次提醒：将静音序号设置为 seq-1
                long newMuted = Math.max(0L, seq - 1L);
                sp.edit().putLong("muted_event_seq", newMuted).apply();
                com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(getApplicationContext()).refreshAlert();
                android.widget.Toast.makeText(this, "已恢复提醒", android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                android.widget.Toast.makeText(this, "操作失败:" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int parseInt(android.widget.EditText et, int def) {
        try { String s = et.getText()==null?null:et.getText().toString().trim(); return s==null||s.isEmpty()?def:Integer.parseInt(s); } catch (Throwable t) { return def; }
    }
}
