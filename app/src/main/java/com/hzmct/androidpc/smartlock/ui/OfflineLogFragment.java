package com.hzmct.androidpc.smartlock.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.cardview.widget.CardView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.status.StatusRepository;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

public class OfflineLogFragment extends Fragment implements View.OnClickListener {
    private CardView cardGateway, cardLock, cardMqtt, cardRfid;
    private TextView tvGateway, tvLock, tvMqtt, tvRfid;
    private TextView tvGatewayStatus, tvLockStatus, tvMqttStatus, tvRfidStatus;
    private TextView tvGatewayOfflineCount, tvLockOfflineCount, tvMqttOfflineCount, tvRfidOfflineCount;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.activity_offline_log, container, false);
        cardGateway = root.findViewById(R.id.card_gateway);
        cardLock = root.findViewById(R.id.card_lock);
        cardMqtt = root.findViewById(R.id.card_mqtt);
        cardRfid = root.findViewById(R.id.card_rfid);
        tvGateway = root.findViewById(R.id.tv_gateway_summary);
        tvLock = root.findViewById(R.id.tv_lock_summary);
        tvMqtt = root.findViewById(R.id.tv_mqtt_summary);
        tvRfid = root.findViewById(R.id.tv_rfid_summary);
        tvGatewayStatus = root.findViewById(R.id.tv_gateway_status);
        tvLockStatus = root.findViewById(R.id.tv_lock_status);
        tvMqttStatus = root.findViewById(R.id.tv_mqtt_status);
        tvRfidStatus = root.findViewById(R.id.tv_rfid_status);
        tvGatewayOfflineCount = root.findViewById(R.id.tv_gateway_offline_count);
        tvLockOfflineCount = root.findViewById(R.id.tv_lock_offline_count);
        tvMqttOfflineCount = root.findViewById(R.id.tv_mqtt_offline_count);
        tvRfidOfflineCount = root.findViewById(R.id.tv_rfid_offline_count);
        if (cardGateway != null) cardGateway.setOnClickListener(this);
        if (cardLock != null) cardLock.setOnClickListener(this);
        if (cardMqtt != null) cardMqtt.setOnClickListener(this);
        if (cardRfid != null) cardRfid.setOnClickListener(this);

        // 设置区域仍保留（与集中设置重复），如需剥离可后续精简
        initSettingsUI(root);
        refreshSummary(root);
        return root;
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        StatusRepository.get(requireContext()).status().observe(getViewLifecycleOwner(), status ->
                status.rfidStatus.render(tvRfidStatus, R.string.device_status_format));
    }

    @Override public void onResume() { super.onResume(); View v=getView(); if (v!=null) refreshSummary(v); }

    private void refreshSummary(@NonNull View root) {
        Summary gw = calcSummary(root, "gateway");
        Summary lk = calcSummary(root, "lock");
        Summary mq = calcSummary(root, "mqtt");
        Summary rf = calcSummary(root, "rfid");
        tvGateway.setText(format(gw));
        tvLock.setText(format(lk));
        tvMqtt.setText(format(mq));
        tvRfid.setText(format(rf));
        // 当前在线状态取自 OnlineStatePrefs
        android.content.SharedPreferences sp = requireContext().getSharedPreferences("OnlineStatePrefs", android.content.Context.MODE_PRIVATE);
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

    private Summary calcSummary(@NonNull View root, String type) {
        try {
            File dir = new File(requireContext().getFilesDir(), "smartlock_logs");
            File[] files = dir.listFiles((d, name) -> name != null && name.startsWith("online_") && name.endsWith(".log"));
            if (files == null || files.length == 0) return new Summary();
            java.util.Arrays.sort(files, (a,b)->a.getName().compareTo(b.getName()));
            Summary s = new Summary();
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault());
            for (int i = files.length-1; i >= 0; i--) {
                File f = files[i];
                BufferedReader br = new BufferedReader(new FileReader(f));
                try {
                    String line;
                    while ((line = br.readLine()) != null) {
                        try {
                            org.json.JSONObject o = new org.json.JSONObject(line);
                            if (!type.equals(o.optString("type",""))) continue;
                            boolean online = o.optBoolean("online", false);
                            if (online) { s.up++; s.lastOnline = sdf.format(new java.util.Date(o.optLong("ts",0))); }
                            else s.down++;
                        } catch (Throwable ignore) {}
                    }
                } finally { try { br.close(); } catch (Throwable ignore) {} }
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
            android.content.Intent i = new android.content.Intent(requireContext(), OfflineLogDetailActivity.class);
            i.putExtra("type", type);
            startActivity(i);
        }
    }

    private void initSettingsUI(@NonNull View root) {
        com.hzmct.androidpc.settings.AlertSettings as = new com.hzmct.androidpc.settings.AlertSettings(requireContext());
        MaterialSwitch swSound = root.findViewById(R.id.sw_sound);
        MaterialSwitch swContinuous = root.findViewById(R.id.sw_continuous);
        MaterialSwitch swBanner = root.findViewById(R.id.sw_banner);
        android.widget.SeekBar sbVolume = root.findViewById(R.id.sb_volume);
        TextView tvVolume = root.findViewById(R.id.tv_volume);
        android.widget.EditText etDays = root.findViewById(R.id.et_days);
        android.widget.EditText etGwSec = root.findViewById(R.id.et_gw_offline_sec);
        android.widget.EditText etLockQueryMin = root.findViewById(R.id.et_lock_query_min);
        android.widget.EditText etLockGraceSec = root.findViewById(R.id.et_lock_grace_sec);
        android.widget.EditText etAlertDelaySec = root.findViewById(R.id.et_alert_delay_sec);
        android.widget.EditText etRfidHeartbeatSec = root.findViewById(R.id.et_rfid_heartbeat_sec);
        if (swSound!=null) swSound.setChecked(as.isSoundEnabled());
        if (swContinuous!=null) swContinuous.setChecked(as.isContinuousSound());
        if (swBanner!=null) swBanner.setChecked(as.isBannerEnabled());
        if (sbVolume!=null) { int vol = as.getSoundVolumePercent(); sbVolume.setProgress(vol); if (tvVolume!=null) tvVolume.setText(vol+"%"); }
        if (etDays!=null) etDays.setText(String.valueOf(as.getRetentionDays()));
        if (etGwSec!=null) etGwSec.setText(String.valueOf(as.getGatewayHeartbeatOfflineMs()/1000));
        if (etLockQueryMin!=null) etLockQueryMin.setText(String.valueOf(as.getLockQueryIntervalMinutes()));
        if (etLockGraceSec!=null) etLockGraceSec.setText(String.valueOf(as.getLockOfflineGraceMs()/1000));
        if (etAlertDelaySec!=null) etAlertDelaySec.setText(String.valueOf(as.getOfflineAlertDelaySec()));
        if (etRfidHeartbeatSec!=null) etRfidHeartbeatSec.setText(String.valueOf(as.getRfidHeartbeatIntervalSec()));
        if (sbVolume!=null) sbVolume.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) { if (tvVolume!=null) tvVolume.setText(progress+"%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
        });
        View btnSave = root.findViewById(R.id.btn_save_alert);
        if (btnSave!=null) btnSave.setOnClickListener(v -> {
            try {
                if (swSound!=null) as.setSoundEnabled(swSound.isChecked());
                if (swContinuous!=null) as.setContinuousSound(swContinuous.isChecked());
                if (swBanner!=null) as.setBannerEnabled(swBanner.isChecked());
                if (sbVolume!=null) as.setSoundVolumePercent(sbVolume.getProgress());
                if (etDays!=null) as.setRetentionDays(parseInt(etDays, 3));
                if (etGwSec!=null) as.setGatewayHeartbeatOfflineMs(parseInt(etGwSec, 60) * 1000L);
                if (etLockQueryMin!=null) as.setLockQueryIntervalMinutes(parseInt(etLockQueryMin, 10));
                if (etLockGraceSec!=null) as.setLockOfflineGraceMs(parseInt(etLockGraceSec, 10) * 1000L);
                if (etAlertDelaySec!=null) as.setOfflineAlertDelaySec(parseInt(etAlertDelaySec, 10));
                if (etRfidHeartbeatSec!=null) as.setRfidHeartbeatIntervalSec(parseInt(etRfidHeartbeatSec, 60));
                requireContext().sendBroadcast(new android.content.Intent("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED").setPackage(requireContext().getPackageName()));
                try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(requireContext().getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
                android.widget.Toast.makeText(requireContext(), "已保存", android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                android.widget.Toast.makeText(requireContext(), "保存失败:" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        View btnUnmute = root.findViewById(R.id.btn_unmute_alert);
        if (btnUnmute!=null) btnUnmute.setOnClickListener(v -> {
            try {
                android.content.SharedPreferences sp = requireContext().getSharedPreferences("OnlineStatePrefs", android.content.Context.MODE_PRIVATE);
                long seq = sp.getLong("offline_event_seq", 0L);
                long newMuted = Math.max(0L, seq - 1L);
                sp.edit().putLong("muted_event_seq", newMuted).apply();
                com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(requireContext().getApplicationContext()).refreshAlert();
                android.widget.Toast.makeText(requireContext(), "已恢复提醒", android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                android.widget.Toast.makeText(requireContext(), "操作失败:" + t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int parseInt(android.widget.EditText et, int def) {
        try { String s = et.getText()==null?null:et.getText().toString().trim(); return s==null||s.isEmpty()?def:Integer.parseInt(s); } catch (Throwable t) { return def; }
    }
}
