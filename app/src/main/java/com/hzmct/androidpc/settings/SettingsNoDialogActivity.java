package com.hzmct.androidpc.settings;

import android.os.Bundle;
import android.text.InputType;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.hzmct.androidpc.R;

/**
 * 无弹窗设置页：将原先 EditTextPreference 的弹窗改为页面内表单。
 * 覆盖：系统显示名、报警保留天数/延时、智能锁离线阈值/查询/宽限、RFID 心跳、MQTT 配置。
 */
public class SettingsNoDialogActivity extends AppCompatActivity {
    private TextInputEditText etSystemName,
            etGatewayId, etLockId,
            etRetentionDays, etOfflineDelaySec,
            etGwOfflineSec, etLockQueryMin, etLockGraceSec,
            etRfidHeartbeatSec,
            etMqttBroker, etMqttUser, etMqttPass, etMqttClientId;

    @Override protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings_nodialog);
        bindViews();
        loadValues();
        findViewById(R.id.btn_save).setOnClickListener(v -> saveAll());
        findViewById(R.id.btn_cancel).setOnClickListener(v -> finish());
    }

    private void bindViews() {
        etSystemName = findViewById(R.id.et_system_name);
        etGatewayId = findViewById(R.id.et_gateway_id);
        etLockId = findViewById(R.id.et_lock_id);
        etRetentionDays = findViewById(R.id.et_retention_days);
        etOfflineDelaySec = findViewById(R.id.et_offline_delay_sec);
        etGwOfflineSec = findViewById(R.id.et_gw_offline_sec);
        etLockQueryMin = findViewById(R.id.et_lock_query_min);
        etLockGraceSec = findViewById(R.id.et_lock_grace_sec);
        etRfidHeartbeatSec = findViewById(R.id.et_rfid_heartbeat_sec);
        etMqttBroker = findViewById(R.id.et_mqtt_broker);
        etMqttUser = findViewById(R.id.et_mqtt_user);
        etMqttPass = findViewById(R.id.et_mqtt_pass);
        etMqttClientId = findViewById(R.id.et_mqtt_client_id);

        // 输入类型与限制
        etRetentionDays.setInputType(InputType.TYPE_CLASS_NUMBER);
        etOfflineDelaySec.setInputType(InputType.TYPE_CLASS_NUMBER);
        etGwOfflineSec.setInputType(InputType.TYPE_CLASS_NUMBER);
        etLockQueryMin.setInputType(InputType.TYPE_CLASS_NUMBER);
        etLockGraceSec.setInputType(InputType.TYPE_CLASS_NUMBER);
        etRfidHeartbeatSec.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMqttBroker.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        etMqttUser.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etMqttPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etMqttClientId.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    }

    private void loadValues() {
        try {
            // 系统显示名
            String sysName = getSharedPreferences("SystemSettingsPrefs", MODE_PRIVATE).getString("system_display_name", "");
            etSystemName.setText(sysName);

            // 报警设置
            AlertSettings as = new AlertSettings(this);
            etRetentionDays.setText(String.valueOf(as.getRetentionDays()));
            etOfflineDelaySec.setText(String.valueOf(as.getOfflineAlertDelaySec()));

            // 智能锁
            android.content.SharedPreferences sl = getSharedPreferences("SmartLockPrefs", MODE_PRIVATE);
            etGatewayId.setText(sl.getString("gateway_id", ""));
            etLockId.setText(sl.getString("lock_id", ""));
            etGwOfflineSec.setText(String.valueOf(as.getGatewayHeartbeatOfflineMs() / 1000));
            etLockQueryMin.setText(String.valueOf(as.getLockQueryIntervalMinutes()));
            etLockGraceSec.setText(String.valueOf(as.getLockOfflineGraceMs() / 1000));

            // RFID
            etRfidHeartbeatSec.setText(String.valueOf(as.getRfidHeartbeatIntervalSec()));

            // MQTT
            android.content.SharedPreferences sp = getSharedPreferences("MqttClientPrefs", MODE_PRIVATE);
            etMqttBroker.setText(sp.getString("broker_url", ""));
            etMqttUser.setText(sp.getString("username", ""));
            etMqttPass.setText(sp.getString("password", ""));
            etMqttClientId.setText(sp.getString("client_id", ""));
        } catch (Throwable t) {
            Toast.makeText(this, "加载设置失败:" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveAll() {
        try {
            // 系统显示名
            getSharedPreferences("SystemSettingsPrefs", MODE_PRIVATE)
                    .edit().putString("system_display_name", str(etSystemName)).apply();

            // 报警设置
            AlertSettings as = new AlertSettings(this);
            as.setRetentionDays(i(etRetentionDays, 3));
            as.setOfflineAlertDelaySec(i(etOfflineDelaySec, 10));
            as.setGatewayHeartbeatOfflineMs(i(etGwOfflineSec, 60) * 1000L);
            as.setLockQueryIntervalMinutes(i(etLockQueryMin, 10));
            as.setLockOfflineGraceMs(i(etLockGraceSec, 10) * 1000L);
            as.setRfidHeartbeatIntervalSec(i(etRfidHeartbeatSec, 60));

            // SmartLock IDs
            getSharedPreferences("SmartLockPrefs", MODE_PRIVATE)
                .edit()
                .putString("gateway_id", str(etGatewayId))
                .putString("lock_id", str(etLockId))
                .apply();

            // MQTT & 立即重连
            android.content.SharedPreferences sp = getSharedPreferences("MqttClientPrefs", MODE_PRIVATE);
            sp.edit()
                    .putString("broker_url", str(etMqttBroker))
                    .putString("username", str(etMqttUser))
                    .putString("password", str(etMqttPass))
                    .putString("client_id", str(etMqttClientId))
                    .apply();
            try {
                com.hzmct.androidpc.common.AndroidPCApplication app = (com.hzmct.androidpc.common.AndroidPCApplication) getApplication();
                com.hzmct.androidpc.lock.util.SimpleMqttClientManager mgr = app.getMqttClientManager();
                mgr.setBrokerUrl(str(etMqttBroker));
                mgr.setAuth(str(etMqttUser), str(etMqttPass));
                String cid = str(etMqttClientId);
                if (!cid.isEmpty()) mgr.setClientId(cid);
                try { mgr.disconnect(); } catch (Throwable ignore) {}
                mgr.connectToBroker();
            } catch (Throwable ignore) {}

            // 广播设置变更（报警器刷新）
            try { sendBroadcast(new android.content.Intent("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED").setPackage(getPackageName())); } catch (Throwable ignore) {}

            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            finish();
        } catch (Throwable t) {
            Toast.makeText(this, "保存失败:" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String str(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }
    private static int i(TextInputEditText et, int def) {
        try { String s = str(et); return s.isEmpty()?def:Integer.parseInt(s); } catch (Throwable t) { return def; }
    }
}
