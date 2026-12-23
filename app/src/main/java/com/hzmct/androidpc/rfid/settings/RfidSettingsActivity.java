package com.hzmct.androidpc.rfid.settings;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.service.RfidMonitorService;

public class RfidSettingsActivity extends AppCompatActivity {
    private RfidSettings settings;
    private com.hzmct.androidpc.rfid.data.LastBatchRepository lastBatchRepo;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rfid_settings);
        settings = new RfidSettings(this);
        lastBatchRepo = new com.hzmct.androidpc.rfid.data.LastBatchRepository(this);

        EditText etIp = findViewById(R.id.et_ip);
        EditText etPort = findViewById(R.id.et_port);
        EditText etAnt = findViewById(R.id.et_antenna);
        EditText etG1 = findViewById(R.id.et_gpo1);
        EditText etG2 = findViewById(R.id.et_gpo2);
        EditText etCooldown = findViewById(R.id.et_alert_cooldown);
        EditText etGateDeviceId = findViewById(R.id.et_gate_device_id);
        CompoundButton swBoot = findViewById(R.id.sw_autoboot);
        CompoundButton swEnable = findViewById(R.id.sw_enable);
        CompoundButton swSilent = findViewById(R.id.sw_silent_record);
        Button btnSave = findViewById(R.id.btn_save);
        Button btnStart = findViewById(R.id.btn_start);
        Button btnStop = findViewById(R.id.btn_stop);
        Button btnGpo1 = findViewById(R.id.btn_test_gpo1);
        Button btnGpo2 = findViewById(R.id.btn_test_gpo2);
        Button btnRefresh = findViewById(R.id.btn_refresh_batch);
        TextView tvTime = findViewById(R.id.tv_last_time);
        TextView tvTake = findViewById(R.id.tv_take);
        TextView tvReturn = findViewById(R.id.tv_return);
        TextView tvNot = findViewById(R.id.tv_notinstock);
        TextView tvError = findViewById(R.id.tv_error);
        TextView tvRaw = findViewById(R.id.tv_raw);

        etIp.setText(settings.getDeviceIp());
        etPort.setText(String.valueOf(settings.getDevicePort()));
        etAnt.setText(String.valueOf(settings.getAntennaMask()));
        etG1.setText(String.valueOf(settings.getGpo1PulseMs()));
        etG2.setText(String.valueOf(settings.getGpo2PulseMs()));
        etCooldown.setText(String.valueOf(settings.getAlertCooldownSec()));
        etGateDeviceId.setText(settings.getGateDeviceId());
        swBoot.setChecked(settings.isAutostartOnBoot());
        swEnable.setChecked(settings.isMonitorEnabled());
        swSilent.setChecked(settings.isSilentRecordOnly());
        swSilent.setOnCheckedChangeListener((buttonView, isChecked) -> {
            settings.setSilentRecordOnly(isChecked);
            Toast.makeText(this, isChecked ? "已开启静默记录模式（仅记录，不响报警）" : "已关闭静默记录模式（恢复声光报警）", Toast.LENGTH_SHORT).show();
        });

        btnSave.setOnClickListener(v -> {
            settings.setDeviceIp(etIp.getText().toString().trim());
            try { settings.setDevicePort(Integer.parseInt(etPort.getText().toString().trim())); } catch (Exception ignored) {}
            try { settings.setAntennaMask(Integer.parseInt(etAnt.getText().toString().trim())); } catch (Exception ignored) {}
            try { settings.setGpo1PulseMs(Integer.parseInt(etG1.getText().toString().trim())); } catch (Exception ignored) {}
            try { settings.setGpo2PulseMs(Integer.parseInt(etG2.getText().toString().trim())); } catch (Exception ignored) {}
            try { settings.setAlertCooldownSec(Integer.parseInt(etCooldown.getText().toString().trim())); } catch (Exception ignored) {}
            etCooldown.setText(String.valueOf(settings.getAlertCooldownSec()));
            settings.setGateDeviceId(etGateDeviceId.getText().toString().trim());
            settings.setAutostartOnBoot(swBoot.isChecked());
            settings.setMonitorEnabled(swEnable.isChecked());
            settings.setSilentRecordOnly(swSilent.isChecked());
            Intent service = new Intent(this, RfidMonitorService.class);
            if (swEnable.isChecked()) startForegroundService(service);
            else stopService(service);
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
        });

        btnStart.setOnClickListener(v -> {
            swEnable.setChecked(true);
            settings.setMonitorEnabled(true);
            startForegroundService(new Intent(this, RfidMonitorService.class));
        });
        btnStop.setOnClickListener(v -> {
            swEnable.setChecked(false);
            settings.setMonitorEnabled(false);
            stopService(new Intent(this, RfidMonitorService.class));
        });

        btnGpo1.setOnClickListener(v -> {
            // 启动服务以确保有连接
            if (!settings.isMonitorEnabled()) {
                Toast.makeText(this, "请先启动读卡器监控再测试输出", Toast.LENGTH_SHORT).show();
                return;
            }
            startForegroundService(new Intent(this, RfidMonitorService.class));
            Intent cmd = new Intent(RfidMonitorService.ACTION_GPO_PULSE);
            cmd.setPackage(getPackageName());
            cmd.putExtra(RfidMonitorService.EXTRA_GPO_PORT, 1);
            cmd.putExtra(RfidMonitorService.EXTRA_DURATION_MS, settings.getGpo1PulseMs());
            sendBroadcast(cmd);
        });
        btnGpo2.setOnClickListener(v -> {
            if (!settings.isMonitorEnabled()) {
                Toast.makeText(this, "请先启动读卡器监控再测试输出", Toast.LENGTH_SHORT).show();
                return;
            }
            startForegroundService(new Intent(this, RfidMonitorService.class));
            Intent cmd = new Intent(RfidMonitorService.ACTION_GPO_PULSE);
            cmd.setPackage(getPackageName());
            cmd.putExtra(RfidMonitorService.EXTRA_GPO_PORT, 2);
            cmd.putExtra(RfidMonitorService.EXTRA_DURATION_MS, settings.getGpo2PulseMs());
            sendBroadcast(cmd);
        });

        Runnable refresh = () -> {
            com.hzmct.androidpc.rfid.data.LastBatchRepository.LastBatch lb = lastBatchRepo.load();
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault());
            String ts = lb.timestamp > 0 ? sdf.format(new java.util.Date(lb.timestamp)) : "-";
            tvTime.setText("时间: " + ts);
            tvTake.setText("未取用/在库(inStockList): " + join(lb.inStock));
            tvReturn.setText("已取用(takenList): " + join(lb.taken));
            tvNot.setText("未入库(notInStockList): " + join(lb.notInStock));
            tvError.setText("已消耗/退回(consumed/usedReturn): " + join(lb.error));
            tvRaw.setText("原始返回: " + (lb.raw == null ? "" : lb.raw));
        };

        btnRefresh.setOnClickListener(v -> refresh.run());
        refresh.run();
    }

    private String join(java.util.List<String> list) {
        if (list == null || list.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
