package com.hzmct.androidpc.smartlock.ui;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import com.hzmct.androidpc.common.ui.BaseActivity;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.databinding.ActivitySmartLockControlBinding;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;

import org.json.JSONObject;

/**
 * 智能锁具控制页面（最小实现）：
 * - 网关连接（Broker/用户名/密码/ClientId）
 * - 添加门锁（本地模拟平台：向 smartHouse/{clientId} 下发 addLock）
 * - 监听并展示 device/{clientId} 上行应答
 */
public class SmartLockControlActivity extends BaseActivity implements SimpleMqttClientManager.MqttCallback {
    private static final String TAG = "SmartLockControl";

    private ActivitySmartLockControlBinding binding;
    private SimpleMqttClientManager mqtt;
    private SharedPreferences smartLockPrefs;
    private static final String PREFS_NAME = "SmartLockPrefs";
    private static final String KEY_GATEWAY_ID = "gateway_id";
    private static final String KEY_LOCK_ID = "lock_id";
    private final java.util.List<CardItem> cardItems = new java.util.ArrayList<>();
    private final java.util.List<PwdItem> pwdItems = new java.util.ArrayList<>();

    private static class CardItem {
        boolean add; // true=01 add, false=00 delete
        boolean idCard; // true=身份证ID(16HEX), false=NFC(8HEX -> 00000000 + 8HEX)
        String cardHex; // user input (8 or 16 HEX)
        boolean unlimited; // FF
        Integer count; // 1..99
        boolean startImmediate; // FFFFFFFFFF
        String startTs; // 10-digit seconds
        boolean endForever; // FFFFFFFFFF
        String endTs; // 10-digit seconds
    }

    private static class PwdItem {
        boolean add; // true=01, false=00
        String pwd16; // 16 chars (digits/HEX)
        boolean unlimited; // FF
        Integer count; // 1..99
        boolean startImmediate; String startTs;
        boolean endForever; String endTs;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySmartLockControlBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mqtt = ((AndroidPCApplication) getApplication()).getMqttClientManager();
        mqtt.setCallback(this);

        smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedGatewayId = smartLockPrefs.getString(KEY_GATEWAY_ID, "");
        binding.editGatewayId.setText(savedGatewayId);
        String savedLockId = smartLockPrefs.getString(KEY_LOCK_ID, "");
        binding.editLockId.setText(savedLockId);

        binding.btnOpenMqttSettings.setOnClickListener(v -> openMqttSettings());
        binding.btnAddLock.setOnClickListener(v -> sendAddLock());
        binding.btnGatewayInfo.setOnClickListener(v -> sendGatewayInfo());
        binding.btnConfigGateway.setOnClickListener(v -> sendConfigGateway());
        binding.btnLockInfo.setOnClickListener(v -> sendLockInfo());
        binding.btnConfigLock.setOnClickListener(v -> sendConfigLock());
        binding.btnOpenLock.setOnClickListener(v -> sendConfigLockWithAction("open"));
        binding.btnCloseLock.setOnClickListener(v -> sendConfigLockWithAction("close"));
        binding.btnRefreshLockInfo.setOnClickListener(v -> sendLockInfo());

        // 延迟时间(1~14s)显示联动
        if (binding.seekDelayTime != null && binding.tvDelayTimeValue != null) {
            binding.seekDelayTime.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                    int v = 1 + progress; // 1~14
                    binding.tvDelayTimeValue.setText("关门延迟：" + v + "s");
                }
                @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) { }
                @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) { }
            });
        }

        // 授权/记录/指纹 按钮绑定
        binding.btnAuthCard.setOnClickListener(v -> sendAuthCard());
        binding.btnAuthPassword.setOnClickListener(v -> sendAuthPassword());
        binding.btnClearAuth.setOnClickListener(v -> sendClearAuth());
        binding.btnReadRecordOnce.setOnClickListener(v -> startReadRecord(false));
        binding.btnReadRecordAll.setOnClickListener(v -> startReadRecord(true));
        binding.btnStopReadRecord.setOnClickListener(v -> stopReadRecord());
        binding.btnCollectFinger.setOnClickListener(v -> sendCollectFinger());
        binding.btnAuthFinger.setOnClickListener(v -> sendAuthFinger());
        binding.btnDelFinger.setOnClickListener(v -> sendDelFinger());
        // 点击 user 字段时弹出已授权指纹ID选择（若有）
        if (binding.etFingerUserHex != null) {
            binding.etFingerUserHex.setOnClickListener(v -> showFingerUserPicker());
        }

        // 构造器：卡授权
        binding.switchStartImmediate.setOnCheckedChangeListener((btn, checked) -> {
            if (binding.etStartTs != null) binding.etStartTs.setEnabled(!checked);
        });
        binding.switchEndForever.setOnCheckedChangeListener((btn, checked) -> {
            if (binding.etEndTs != null) binding.etEndTs.setEnabled(!checked);
        });
        binding.switchPwdStartImmediate.setOnCheckedChangeListener((btn, checked) -> {
            if (binding.etPwdStartTs != null) binding.etPwdStartTs.setEnabled(!checked);
        });
        binding.switchPwdEndForever.setOnCheckedChangeListener((btn, checked) -> {
            if (binding.etPwdEndTs != null) binding.etPwdEndTs.setEnabled(!checked);
        });
        binding.btnAddCardItem.setOnClickListener(v -> addCardItem());
        binding.btnClearCardItems.setOnClickListener(v -> { cardItems.clear(); renderCardItems(); });
        binding.btnAddPwdItem.setOnClickListener(v -> addPwdItem());
        binding.btnClearPwdItems.setOnClickListener(v -> { pwdItems.clear(); renderPwdItems(); });

        // 时间选择器
        binding.btnPickStartTime.setOnClickListener(v -> pickTimestamp(binding.etStartTs, binding.switchStartImmediate));
        binding.btnPickEndTime.setOnClickListener(v -> pickTimestamp(binding.etEndTs, binding.switchEndForever));
        binding.btnPickPwdStartTime.setOnClickListener(v -> pickTimestamp(binding.etPwdStartTs, binding.switchPwdStartImmediate));
        binding.btnPickPwdEndTime.setOnClickListener(v -> pickTimestamp(binding.etPwdEndTs, binding.switchPwdEndForever));

        updateConnectionUI(mqtt.isConnected());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (mqtt != null) {
                mqtt.removeCallbackListener(this);
                if (mqtt.getCurrentCallback() == this) {
                    mqtt.setCallback(null);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void openMqttSettings() {
        try {
            android.content.Intent intent = new android.content.Intent(this, com.hzmct.androidpc.lock.ui.MqttClientActivity.class);
            startActivity(intent);
        } catch (Throwable t) {
            Log.w(TAG, "openMqttSettings failed", t);
        }
    }

    private void sendAddLock() {
        try {
            if (!mqtt.isConnected()) {
                toast("请先连接到网关");
                return;
            }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) {
                toast("请先设置网关ID");
                return;
            }
            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "addLock");
            obj.put("clientId", gatewayId);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 addLock → " + downTopic + "\n" + obj);
            if (!ok) {
                toast("下发失败，请检查连接");
                return;
            }

            // 确保订阅上行应答主题
            String upTopic = "device/" + gatewayId;
            ensureSubscribed(upTopic, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendAddLock error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    private void sendGatewayInfo() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "gatewayInfo");
            obj.put("clientId", gatewayId);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 gatewayInfo → " + downTopic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            ensureSubscribed("device/" + gatewayId, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendGatewayInfo error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    private void sendConfigGateway() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            int reset = binding.switchReset.isChecked() ? 1 : 0;
            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "configGateway");
            obj.put("clientId", gatewayId);
            obj.put("reset", reset);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 configGateway(reset=" + reset + ") → " + downTopic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            ensureSubscribed("device/" + gatewayId, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendConfigGateway error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    private String newMsgId() {
        long ts = System.currentTimeMillis();
        // 生成不超过20字符的简短ID（十进制时间戳后缀）
        String s = String.valueOf(ts);
        return s.length() <= 20 ? s : s.substring(s.length() - 20);
    }

    private void updateConnectionUI(boolean connected) {
        binding.btnAddLock.setEnabled(connected);
        binding.btnGatewayInfo.setEnabled(connected);
        binding.btnConfigGateway.setEnabled(connected);
        binding.btnLockInfo.setEnabled(connected);
        binding.btnConfigLock.setEnabled(connected);
        binding.btnOpenLock.setEnabled(connected);
        binding.btnCloseLock.setEnabled(connected);
        binding.btnAuthCard.setEnabled(connected);
        binding.btnAuthPassword.setEnabled(connected);
        binding.btnClearAuth.setEnabled(connected);
        binding.btnReadRecordOnce.setEnabled(connected);
        binding.btnReadRecordAll.setEnabled(connected);
        binding.btnStopReadRecord.setEnabled(connected);
        binding.btnCollectFinger.setEnabled(connected);
        binding.btnAuthFinger.setEnabled(connected);
        binding.btnDelFinger.setEnabled(connected);
        binding.tvStatus.setText(connected ?
                getString(com.hzmct.androidpc.R.string.mqtt_connected) :
                getString(com.hzmct.androidpc.R.string.mqtt_disconnected));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void logLine(String s) {
        String prev = binding.tvLog.getText().toString();
        String out = (s == null ? "" : s);
        binding.tvLog.setText(out + (TextUtils.isEmpty(prev) ? "" : "\n\n") + prev);
    }

    // MQTT 回调
    @Override
    public void onMessageReceived(String topic, String message) {
        runOnUiThread(() -> {
            try {
                // 仅当是设备上行主题且为心跳时，主动回复一次
                String gatewayId = getGatewayId();
                String deviceTopic = !TextUtils.isEmpty(gatewayId) ? ("device/" + gatewayId) : null;
                if (deviceTopic != null && deviceTopic.equals(topic)) {
                    // 只显示设备上行
                    logLine("↑ 设备上行: " + topic + "\n" + message);
                    org.json.JSONObject obj = new org.json.JSONObject(message == null ? "{}" : message);
                    String cmd = obj.optString("cmd", "");
                    if ("heartbeat".equalsIgnoreCase(cmd)) {
                        // 心跳由前台守护服务统一自动应答；此处仅记录日志
                        logLine("(心跳已由守护服务自动应答)");
                    } else if ("lockInfo".equalsIgnoreCase(cmd)) {
                        updateLockInfoUI(obj);
                    } else if ("configLock".equalsIgnoreCase(cmd)) {
                        // 某些设备可能回显状态字段，若包含则更新UI
                        updateLockInfoUI(obj);
                    } else if ("readRecord".equalsIgnoreCase(cmd)) {
                        handleReadRecordResponse(obj);
                    } else if ("collectFinger".equalsIgnoreCase(cmd)) {
                        handleCollectFingerResponse(obj);
                    } else if ("authFinger".equalsIgnoreCase(cmd)) {
                        handleAuthFingerResponse(obj);
                    } else if ("delFinger".equalsIgnoreCase(cmd)) {
                        handleDelFingerResponse(obj);
                    } else if ("error".equalsIgnoreCase(cmd)) {
                        int code = obj.optInt("code", -1);
                        String human = mapErrorCode(code);
                        logLine("↑ 错误上报: code=" + code + " (" + human + ")\n" + obj.toString());
                        toast("错误:" + human + " (" + code + ")");
                    }
                } else {
                    // 忽略非设备上行主题，避免混淆
                    Log.d(TAG, "Ignore non-device topic: " + topic);
                }
            } catch (Throwable t) {
                Log.w(TAG, "auto heartbeat reply failed", t);
            }
        });
    }

    private String mapErrorCode(int code) {
        switch (code) {
            case 1001: return "参数/JSON错误";
            case 1002: return "未知指令";
            case 1003: return "clientId不匹配";
            case 5001: return "内部异常";
            default: return "未知错误";
        }
    }

    private void handleCollectFingerResponse(JSONObject obj) {
        try {
            String feature = obj.optString("feature", null);
            if (!TextUtils.isEmpty(feature) && binding.etFeatureHex != null) {
                binding.etFeatureHex.setText(feature);
            }
            String result = obj.optString("result", null);
            if (binding.tvFingerStatus != null) {
                if (!TextUtils.isEmpty(result)) {
                    String tip;
                    switch (result.toLowerCase()) {
                        case "ok": tip = "指纹采集：成功"; break;
                        case "wait": tip = "指纹采集：进行中"; break;
                        case "timeout": tip = "指纹采集：超时"; break;
                        case "fail": tip = "指纹采集：失败"; break;
                        default: tip = "指纹采集：" + result; break;
                    }
                    binding.tvFingerStatus.setText(tip);
                }
            }
        } catch (Throwable ignore) {}
    }

    private void handleAuthFingerResponse(JSONObject obj) {
        try {
            String result = obj.optString("result", null);
            if (binding.tvFingerStatus != null && !TextUtils.isEmpty(result)) {
                String tip;
                switch (result.toLowerCase()) {
                    case "ok": tip = "指纹授权：成功"; break;
                    case "wait": tip = "指纹授权：进行中"; break;
                    case "timeout": tip = "指纹授权：超时"; break;
                    case "fail": tip = "指纹授权：失败"; break;
                    default: tip = "指纹授权：" + result; break;
                }
                binding.tvFingerStatus.setText(tip);
            }
            String user = obj.optString("user", null);
            if (!TextUtils.isEmpty(user)) {
                saveFingerUser(getGatewayId(), getLockId(), user);
                if (binding.etFingerUserHex != null) binding.etFingerUserHex.setText(user);
            }
        } catch (Throwable ignore) {}
    }

    private void handleDelFingerResponse(JSONObject obj) {
        try {
            String result = obj.optString("result", null);
            if (binding.tvFingerStatus != null && !TextUtils.isEmpty(result)) {
                String tip;
                switch (result.toLowerCase()) {
                    case "ok": tip = "指纹删除：成功"; break;
                    case "wait": tip = "指纹删除：进行中"; break;
                    case "timeout": tip = "指纹删除：超时"; break;
                    case "fail": tip = "指纹删除：失败"; break;
                    default: tip = "指纹删除：" + result; break;
                }
                binding.tvFingerStatus.setText(tip);
            }
            String user = obj.optString("user", null);
            if (!TextUtils.isEmpty(user)) {
                removeFingerUser(getGatewayId(), getLockId(), user);
            }
        } catch (Throwable ignore) {}
    }

    private void handleReadRecordResponse(JSONObject obj) {
        try {
            int total = obj.optInt("totalnum", -1);
            int thisnum = obj.optInt("thisnum", -1);
            String recordsHex = obj.optString("records", null);

            // 初始化总数
            if (total >= 0) {
                totalRecordsExpected = total;
            }

            int appended = 0;
            if (!TextUtils.isEmpty(recordsHex)) {
                String hex = recordsHex.trim();
                int len = hex.length();
                int byLenCount = (len >= 38) ? (len / 38) : 0;
                int expected = thisnum > 0 ? thisnum : byLenCount;
                int count = Math.min(byLenCount, expected);
                if (count <= 0 && expected > 0) {
                    // 长度异常但上报了thisnum，尽量不崩溃
                    count = Math.max(0, byLenCount);
                }

                for (int i = 0; i < count; i++) {
                    int start = i * 38;
                    if (start + 38 > len) break;
                    String rec = hex.substring(start, start + 38);
                    // 原文 HEX 逐条展示
                    if (binding.tvRecordsHex != null) {
                        String prev = binding.tvRecordsHex.getText() == null ? "" : binding.tvRecordsHex.getText().toString();
                        String line = (TextUtils.isEmpty(prev) ? "" : prev + "\n") + rec;
                        binding.tvRecordsHex.setText(line);
                    }
                    // 结构化映射文本
                    if (binding.tvRecordsMapped != null) {
                        String mapped = mapRecordToText(rec);
                        String prevM = binding.tvRecordsMapped.getText() == null ? "" : binding.tvRecordsMapped.getText().toString();
                        String lineM = (TextUtils.isEmpty(prevM) ? "" : prevM + "\n") + mapped;
                        binding.tvRecordsMapped.setText(lineM);
                    }
                    appended++;
                }

                // 追加告警：长度非整倍数
                if (len % 38 != 0) {
                    Log.w(TAG, "records 长度非38整倍数 len=" + len + ", raw=" + hex);
                }
                if (thisnum > 0 && thisnum != appended) {
                    Log.w(TAG, "thisnum(" + thisnum + ") 与实际记录数(" + appended + ")不一致");
                }
            }

            // 统计与进度
            if (appended > 0) recordsFetched += appended;
            if (totalRecordsExpected >= 0) {
                recordsRemaining = Math.max(0, totalRecordsExpected - recordsFetched);
            }
            if (binding.tvRecordProgress != null) {
                if (totalRecordsExpected >= 0) {
                    binding.tvRecordProgress.setText("进度：" + recordsFetched + "/" + totalRecordsExpected);
                } else {
                    binding.tvRecordProgress.setText("进度：" + recordsFetched + "/?");
                }
            }

            // 连续读取：根据剩余条数触发more
            if (readingAll && recordsRemaining > 0) {
                sendReadRecordMore();
            } else if (readingAll && recordsRemaining == 0 && totalRecordsExpected >= 0) {
                readingAll = false;
                if (binding.tvRecordProgress != null) binding.tvRecordProgress.setText("进度：完成 " + totalRecordsExpected + "/" + totalRecordsExpected);
            }
        } catch (Throwable t) {
            Log.w(TAG, "handleReadRecordResponse failed", t);
        }
    }

    private String mapRecordToText(String rec) {
        try {
            if (rec == null) return "";
            rec = rec.trim();
            if (rec.length() < 38) return "记录格式未知:" + rec;
            String code = rec.substring(0,2);
            String lockId = rec.substring(2,12);
            String tsStr = rec.substring(12,22);
            String reserved = rec.substring(22,30);
            String data = rec.substring(30,38);
            long ts = 0L;
            try { ts = Long.parseLong(tsStr); } catch (Exception ignore) {}
            String time = ts > 0 ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA).format(new java.util.Date(ts*1000L)) : tsStr;
            String event = mapRecordCode(code);
            return "[" + event + "] 时间:" + time + " 锁:" + lockId + " 数据:" + data;
        } catch (Throwable t) { return "记录解析异常:" + rec; }
    }

    private String mapRecordCode(String code) {
        if (code == null) return "未知";
        switch (code.toUpperCase()) {
            case "01": return "有效卡开门成功";
            case "02": return "有效密码开门成功";
            case "03": return "未授权卡开门";
            case "04": return "未授权密码开门";
            case "05": return "门打开";
            case "06": return "门关闭";
            case "07": return "常开模式卡开门";
            case "08": return "常开模式密码开门";
            case "09": return "认证失败刷卡";
            case "0A": return "有效指纹开门成功";
            case "0B": return "常开模式指纹开门";
            case "0C": return "欠压报警/未授权指纹开门";
            case "10": return "有效人脸/远程开门成功";
            case "11": return "常开模式人脸/远程开门";
            case "12": return "欠压报警/未授权人脸/远程开门";
            default: return "未知事件(" + code + ")";
        }
    }

    private void pickTimestamp(android.widget.EditText target, android.widget.CompoundButton toggleImmediate) {
        try {
            final java.util.Calendar nowLocal = java.util.Calendar.getInstance();
            MaterialDatePicker<Long> datePicker = MaterialDatePicker.Builder.datePicker()
                    .setTitleText("选择日期")
                    .build();

            datePicker.addOnPositiveButtonClickListener(selection -> {
                try {
                    java.util.Calendar utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
                    utc.setTimeInMillis(selection != null ? selection : System.currentTimeMillis());
                    int y = utc.get(java.util.Calendar.YEAR);
                    int m = utc.get(java.util.Calendar.MONTH);
                    int d = utc.get(java.util.Calendar.DAY_OF_MONTH);

                    MaterialTimePicker timePicker = new MaterialTimePicker.Builder()
                            .setTitleText("选择时间")
                            .setTimeFormat(TimeFormat.CLOCK_24H)
                            .setHour(nowLocal.get(java.util.Calendar.HOUR_OF_DAY))
                            .setMinute(nowLocal.get(java.util.Calendar.MINUTE))
                            .build();

                    timePicker.addOnPositiveButtonClickListener(v -> {
                        try {
                            java.util.Calendar local = java.util.Calendar.getInstance();
                            local.set(java.util.Calendar.YEAR, y);
                            local.set(java.util.Calendar.MONTH, m);
                            local.set(java.util.Calendar.DAY_OF_MONTH, d);
                            local.set(java.util.Calendar.HOUR_OF_DAY, timePicker.getHour());
                            local.set(java.util.Calendar.MINUTE, timePicker.getMinute());
                            local.set(java.util.Calendar.SECOND, 0);
                            local.set(java.util.Calendar.MILLISECOND, 0);
                            long sec = local.getTimeInMillis() / 1000L;
                            if (target != null) {
                                target.setText(String.valueOf(sec));
                                target.setEnabled(true);
                            }
                            if (toggleImmediate != null) toggleImmediate.setChecked(false);
                        } catch (Throwable t2) {
                            toast("设置时间失败:" + t2.getMessage());
                        }
                    });

                    timePicker.show(getSupportFragmentManager(), "time_picker");
                } catch (Throwable t1) {
                    toast("解析日期失败:" + t1.getMessage());
                }
            });

            datePicker.show(getSupportFragmentManager(), "date_picker");
        } catch (Throwable t) {
            toast("无法选择时间:" + t.getMessage());
        }
    }

    @Override
    public void onConnected() {
        runOnUiThread(() -> {
            updateConnectionUI(true);
            toast("MQTT连接成功");
            try {
                String gatewayId = getGatewayId();
                if (!TextUtils.isEmpty(gatewayId)) {
                    // 仅订阅设备上行；显式取消订阅 smartHouse 防止持久会话残留
                    ensureSubscribed("device/" + gatewayId, 1);
                    mqtt.unsubscribeFromTopic("smartHouse/" + gatewayId);
                }
            } catch (Throwable ignore) {}
        });
    }

    private void ensureSubscribed(String topic, int qos) {
        try {
            java.util.Map<String, Integer> subs = mqtt != null ? mqtt.getSubscriptions() : null;
            Integer existing = (subs != null) ? subs.get(topic) : null;
            if (existing == null || existing != qos) {
                mqtt.subscribeToTopic(topic, qos);
                // 实际订阅结果由 onSubscribeSuccess 回调统一写入日志
            } else {
                // 已存在同QoS订阅，仍给出一次提示，避免用户误解为未订阅
                logLine("已订阅: " + topic + " (QoS:" + qos + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "ensureSubscribed failed for " + topic, t);
        }
    }

    @Override
    public void onDisconnected() {
        runOnUiThread(() -> {
            updateConnectionUI(false);
            toast("MQTT连接断开");
        });
    }

    @Override
    public void onError(String error) {
        runOnUiThread(() -> {
            updateConnectionUI(false);
            toast("MQTT错误: " + error);
        });
    }

    @Override
    public void onSubscribeSuccess(String topic, int qos) {
        runOnUiThread(() -> logLine("已订阅: " + topic + " (QoS:" + qos + ")"));
    }

    @Override
    public void onUnsubscribeSuccess(String topic) { /* 不需要 */ }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            String gw = getGatewayId();
            String lockId = getLockId();
            if (smartLockPrefs == null) smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            smartLockPrefs.edit()
                    .putString(KEY_GATEWAY_ID, gw == null ? "" : gw)
                    .putString(KEY_LOCK_ID, lockId == null ? "" : lockId)
                    .apply();
        } catch (Throwable ignore) {}
    }

    private String getGatewayId() {
        return binding.editGatewayId.getText() == null ? null : binding.editGatewayId.getText().toString().trim();
    }

    private String getLockId() {
        if (binding.editLockId == null || binding.editLockId.getText() == null) return null;
        return binding.editLockId.getText().toString().trim();
    }

    private void sendLockInfo() {
        try {
            if (!mqtt.isConnected()) {
                toast("请先连接到网关");
                return;
            }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) {
                toast("请先设置网关ID");
                return;
            }
            String lockId = getLockId();
            if (TextUtils.isEmpty(lockId)) {
                toast("请先填写锁ID");
                return;
            }

            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "lockInfo");
            obj.put("clientId", gatewayId); // clientId 即网关ID
            obj.put("lockId", lockId);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 lockInfo → " + downTopic + "\n" + obj);
            if (!ok) {
                toast("下发失败，请检查连接");
                return;
            }

            // 确保订阅设备上行应答
            String upTopic = "device/" + gatewayId;
            ensureSubscribed(upTopic, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendLockInfo error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    private void sendConfigLock() {
        try {
            if (!mqtt.isConnected()) {
                toast("请先连接到网关");
                return;
            }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) {
                toast("请先设置网关ID");
                return;
            }
            String lockId = getLockId();
            if (TextUtils.isEmpty(lockId)) {
                toast("请先填写锁ID");
                return;
            }
            String action = (binding.editAction != null && binding.editAction.getText() != null)
                    ? binding.editAction.getText().toString().trim() : null;
            if (TextUtils.isEmpty(action)) {
                toast("请选择动作(action)");
                return;
            }

            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "configLock");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("action", action);
            // 从UI读取配置
            int holdOpen = binding.switchHoldOpen != null && binding.switchHoldOpen.isChecked() ? 1 : 0;
            int refuseCopy = binding.switchRefuseCopy != null && binding.switchRefuseCopy.isChecked() ? 1 : 0;
            int recordPush = binding.switchRecordPush != null && binding.switchRecordPush.isChecked() ? 1 : 0;
            int magneticPush = binding.switchMagneticPush != null && binding.switchMagneticPush.isChecked() ? 1 : 0;
            int invalidPush = binding.switchInvalidPush != null && binding.switchInvalidPush.isChecked() ? 1 : 0;
            int delay = 4;
            if (binding.seekDelayTime != null) {
                delay = 1 + binding.seekDelayTime.getProgress(); // 1~14
            }
            obj.put("holdOpen", holdOpen);
            obj.put("delayTime", delay);
            obj.put("refuseCopy", refuseCopy);
            obj.put("recordPush", recordPush);
            obj.put("magneticPush", magneticPush);
            obj.put("invalidPush", invalidPush);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 configLock → " + downTopic + "\n" + obj);
            if (!ok) {
                toast("下发失败，请检查连接");
                return;
            }

            String upTopic = "device/" + gatewayId;
            ensureSubscribed(upTopic, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendConfigLock error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    private void sendConfigLockWithAction(String action) {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId();
            if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId();
            if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }

            String downTopic = "smartHouse/" + gatewayId;
            String id = newMsgId();
            JSONObject obj = new JSONObject();
            obj.put("cmd", "configLock");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("action", action);
            int holdOpen = binding.switchHoldOpen != null && binding.switchHoldOpen.isChecked() ? 1 : 0;
            int refuseCopy = binding.switchRefuseCopy != null && binding.switchRefuseCopy.isChecked() ? 1 : 0;
            int recordPush = binding.switchRecordPush != null && binding.switchRecordPush.isChecked() ? 1 : 0;
            int magneticPush = binding.switchMagneticPush != null && binding.switchMagneticPush.isChecked() ? 1 : 0;
            int invalidPush = binding.switchInvalidPush != null && binding.switchInvalidPush.isChecked() ? 1 : 0;
            int delay = 4;
            if (binding.seekDelayTime != null) delay = 1 + binding.seekDelayTime.getProgress();
            obj.put("holdOpen", holdOpen);
            obj.put("delayTime", delay);
            obj.put("refuseCopy", refuseCopy);
            obj.put("recordPush", recordPush);
            obj.put("magneticPush", magneticPush);
            obj.put("invalidPush", invalidPush);
            obj.put("id", id);

            boolean ok = mqtt.publishMessage(downTopic, obj.toString(), 1);
            logLine("↓ 下行 configLock(" + action + ") → " + downTopic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            ensureSubscribed("device/" + gatewayId, 1);
        } catch (Throwable t) {
            Log.e(TAG, "sendConfigLockWithAction error", t);
            toast("发送失败:" + t.getMessage());
        }
    }

    // ===== 授权：卡/密码/Clear =====
    private void sendAuthCard() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            boolean clearAll = binding.switchClearAllCard != null && binding.switchClearAllCard.isChecked();
            if (!clearAll && cardItems.isEmpty()) { toast("请先添加卡授权条目或选择清空"); return; }
            String hex = clearAll ? "" : buildCardcodesHex();

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "authCard");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("clearAllCard", clearAll ? 1 : 0);
            if (!clearAll && !TextUtils.isEmpty(hex)) obj.put("cardcodes", hex);
            obj.put("id", newMsgId());

            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 authCard → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发卡授权");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendAuthCard error", t); toast("发送失败:"+t.getMessage()); }
    }

    private void sendAuthPassword() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            boolean clearAll = binding.switchClearAllPassword != null && binding.switchClearAllPassword.isChecked();
            if (!clearAll && pwdItems.isEmpty()) { toast("请先添加密码授权条目或选择清空"); return; }
            String hex = clearAll ? "" : buildPasswordsHex();

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "authPassword");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("clearAllPassword", clearAll ? 1 : 0);
            if (!clearAll && !TextUtils.isEmpty(hex)) obj.put("passwords", hex);
            obj.put("id", newMsgId());

            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 authPassword → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发密码授权");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendAuthPassword error", t); toast("发送失败:"+t.getMessage()); }
    }

    private void addCardItem() {
        try {
            if (cardItems.size() >= 5) { toast("最多添加5条"); return; }
            boolean add = binding.rbCardOpAdd != null && binding.rbCardOpAdd.isChecked();
            boolean isId = binding.rbCardTypeId != null && binding.rbCardTypeId.isChecked();
            String no = binding.etCardNo != null && binding.etCardNo.getText()!=null ? binding.etCardNo.getText().toString().trim() : "";
            if (TextUtils.isEmpty(no)) { toast("请输入卡号"); return; }
            no = no.toUpperCase();
            if (isId) {
                if (!no.matches("[0-9A-Fa-f]{16}")) { toast("身份证ID需16位HEX"); return; }
            } else { // NFC
                if (!no.matches("[0-9A-Fa-f]{8}")) { toast("NFC卡需8位HEX"); return; }
            }
            boolean unlimited = binding.switchCardCountUnlimited != null && binding.switchCardCountUnlimited.isChecked();
            Integer count = null;
            if (!unlimited) {
                String c = binding.etCardCount != null && binding.etCardCount.getText()!=null ? binding.etCardCount.getText().toString().trim() : "";
                if (TextUtils.isEmpty(c)) { toast("请输入次数1-99，或选择无限次"); return; }
                try { int iv = Integer.parseInt(c); if (iv < 1 || iv > 99) { toast("次数范围1-99"); return; } count = iv; } catch (Exception e) { toast("次数需为数字1-99"); return; }
            }
            boolean startImm = binding.switchStartImmediate != null && binding.switchStartImmediate.isChecked();
            String startTs = startImm ? null : (binding.etStartTs!=null && binding.etStartTs.getText()!=null ? binding.etStartTs.getText().toString().trim() : "");
            if (!startImm) { if (!startTs.matches("[0-9]{10}")) { toast("开始时间需10位秒级"); return; } }
            boolean endForever = binding.switchEndForever != null && binding.switchEndForever.isChecked();
            String endTs = endForever ? null : (binding.etEndTs!=null && binding.etEndTs.getText()!=null ? binding.etEndTs.getText().toString().trim() : "");
            if (!endForever) { if (!endTs.matches("[0-9]{10}")) { toast("结束时间需10位秒级"); return; } }

            CardItem it = new CardItem();
            it.add = add; it.idCard = isId; it.cardHex = no; it.unlimited = unlimited; it.count = count; it.startImmediate = startImm; it.startTs = startTs; it.endForever = endForever; it.endTs = endTs;
            cardItems.add(it);
            renderCardItems();
        } catch (Throwable t) { Log.w(TAG, "addCardItem failed", t); toast("添加失败:"+t.getMessage()); }
    }

    private void renderCardItems() {
        if (binding.tvCardItems == null) return;
        if (cardItems.isEmpty()) { binding.tvCardItems.setText(getString(com.hzmct.androidpc.R.string.tv_card_items_empty)); return; }
        StringBuilder sb = new StringBuilder();
        int idx = 1;
        for (CardItem it : cardItems) {
            sb.append(idx++).append(") ");
            sb.append(it.add ? "添加" : "删除").append(" |");
            sb.append(it.idCard ? "身份证" : "NFC").append(":" ).append(it.cardHex).append(" |");
            sb.append("次:").append(it.unlimited?"FF":String.format(java.util.Locale.US, "%02d", it.count)).append(" |");
            sb.append("起:").append(it.startImmediate?"FFFFFFFFFF":it.startTs).append(" |");
            sb.append("止:").append(it.endForever?"FFFFFFFFFF":it.endTs);
            if (idx <= cardItems.size()) sb.append("\n");
        }
        binding.tvCardItems.setText(sb.toString());
        if (binding.etCardcodesHex != null) binding.etCardcodesHex.setText(buildCardcodesHex());
    }

    private String buildCardcodesHex() {
        StringBuilder sb = new StringBuilder();
        for (CardItem it : cardItems) {
            sb.append(it.add ? "01" : "00");
            String id16 = it.idCard ? it.cardHex : ("00000000" + it.cardHex);
            sb.append(id16);
            sb.append(it.unlimited ? "FF" : String.format(java.util.Locale.US, "%02d", it.count));
            sb.append(it.startImmediate ? repeat('F', 10) : it.startTs);
            sb.append(it.endForever ? repeat('F', 10) : it.endTs);
        }
        return sb.toString();
    }

    private void addPwdItem() {
        try {
            if (pwdItems.size() >= 5) { toast("最多添加5条"); return; }
            boolean add = binding.rbPwdOpAdd != null && binding.rbPwdOpAdd.isChecked();
            String pwd = binding.etPwd16 != null && binding.etPwd16.getText()!=null ? binding.etPwd16.getText().toString().trim() : "";
            if (TextUtils.isEmpty(pwd)) { toast("请输入密码(16位)"); return; }
            pwd = pwd.toUpperCase();
            if (!pwd.matches("[0-9A-Fa-f]{16}")) { toast("密码需16位数字/HEX"); return; }
            boolean unlimited = binding.switchPwdCountUnlimited != null && binding.switchPwdCountUnlimited.isChecked();
            Integer count = null;
            if (!unlimited) {
                String c = binding.etPwdCount != null && binding.etPwdCount.getText()!=null ? binding.etPwdCount.getText().toString().trim() : "";
                if (TextUtils.isEmpty(c)) { toast("请输入次数1-99，或选择无限次"); return; }
                try { int iv = Integer.parseInt(c); if (iv < 1 || iv > 99) { toast("次数范围1-99"); return; } count = iv; } catch (Exception e) { toast("次数需为数字1-99"); return; }
            }
            boolean startImm = binding.switchPwdStartImmediate != null && binding.switchPwdStartImmediate.isChecked();
            String startTs = startImm ? null : (binding.etPwdStartTs!=null && binding.etPwdStartTs.getText()!=null ? binding.etPwdStartTs.getText().toString().trim() : "");
            if (!startImm) { if (!startTs.matches("[0-9]{10}")) { toast("开始时间需10位秒级"); return; } }
            boolean endForever = binding.switchPwdEndForever != null && binding.switchPwdEndForever.isChecked();
            String endTs = endForever ? null : (binding.etPwdEndTs!=null && binding.etPwdEndTs.getText()!=null ? binding.etPwdEndTs.getText().toString().trim() : "");
            if (!endForever) { if (!endTs.matches("[0-9]{10}")) { toast("结束时间需10位秒级"); return; } }

            PwdItem it = new PwdItem(); it.add = add; it.pwd16 = pwd; it.unlimited = unlimited; it.count = count; it.startImmediate = startImm; it.startTs = startTs; it.endForever = endForever; it.endTs = endTs;
            pwdItems.add(it);
            renderPwdItems();
        } catch (Throwable t) { Log.w(TAG, "addPwdItem failed", t); toast("添加失败:"+t.getMessage()); }
    }

    private void renderPwdItems() {
        if (binding.tvPwdItems == null) return;
        if (pwdItems.isEmpty()) { binding.tvPwdItems.setText(getString(com.hzmct.androidpc.R.string.tv_pwd_items_empty)); return; }
        StringBuilder sb = new StringBuilder();
        int idx = 1;
        for (PwdItem it : pwdItems) {
            sb.append(idx++).append(") ");
            sb.append(it.add ? "添加" : "删除").append(" |");
            sb.append("PWD:").append(it.pwd16).append(" |");
            sb.append("次:").append(it.unlimited?"FF":String.format(java.util.Locale.US, "%02d", it.count)).append(" |");
            sb.append("起:").append(it.startImmediate?"FFFFFFFFFF":it.startTs).append(" |");
            sb.append("止:").append(it.endForever?"FFFFFFFFFF":it.endTs);
            if (idx <= pwdItems.size()) sb.append("\n");
        }
        binding.tvPwdItems.setText(sb.toString());
        if (binding.etPasswordsHex != null) binding.etPasswordsHex.setText(buildPasswordsHex());
    }

    private String buildPasswordsHex() {
        StringBuilder sb = new StringBuilder();
        for (PwdItem it : pwdItems) {
            sb.append(it.add ? "01" : "00");
            sb.append(it.pwd16);
            sb.append(it.unlimited ? "FF" : String.format(java.util.Locale.US, "%02d", it.count));
            sb.append(it.startImmediate ? repeat('F', 10) : it.startTs);
            sb.append(it.endForever ? repeat('F', 10) : it.endTs);
        }
        return sb.toString();
    }

    private static String repeat(char c, int n) {
        char[] arr = new char[n]; java.util.Arrays.fill(arr, c); return new String(arr);
    }

    private void sendClearAuth() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            String authType = (binding.etAuthType!=null && binding.etAuthType.getText()!=null) ? binding.etAuthType.getText().toString().trim() : null;
            if (TextUtils.isEmpty(authType)) { toast("请填写authType: card/password/finger"); return; }

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "clearAuth");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("authType", authType);
            obj.put("id", newMsgId());

            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 clearAuth → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发清空授权");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendClearAuth error", t); toast("发送失败:"+t.getMessage()); }
    }

    // ===== 读取门锁记录 =====
    private volatile boolean readingAll = false;
    private volatile int recordsRemaining = -1;
    private volatile int recordsFetched = 0;
    private volatile int totalRecordsExpected = -1;
    private volatile String lastReadRecordId = null; // 保持同一批读取使用相同id

    private void startReadRecord(boolean all) {
        readingAll = all;
        recordsRemaining = -1; // 未知，等待首包totalnum
        totalRecordsExpected = -1;
        recordsFetched = 0;
        lastReadRecordId = null;
        if (binding.tvRecordsHex != null) binding.tvRecordsHex.setText("");
        if (binding.tvRecordProgress != null) binding.tvRecordProgress.setText("进度：0/?");
        sendReadRecordOnce();
    }

    private void stopReadRecord() {
        readingAll = false;
        recordsRemaining = -1;
        totalRecordsExpected = -1;
        lastReadRecordId = null;
        if (binding.tvRecordProgress != null) binding.tvRecordProgress.setText("进度：已停止");
    }

    private void sendReadRecordOnce() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "readRecord");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            String id = newMsgId();
            lastReadRecordId = id;
            obj.put("id", id);
            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 readRecord → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发读取记录");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendReadRecordOnce error", t); toast("发送失败:"+t.getMessage()); }
    }

    private void sendReadRecordMore() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            String id = lastReadRecordId != null ? lastReadRecordId : newMsgId();

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "readRecord");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("result", "more"); // 依据协议：继续推送剩余记录
            obj.put("id", id);
            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 readRecord(more) → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendReadRecordMore error", t); toast("发送失败:"+t.getMessage()); }
    }

    // ===== 指纹：采集/授权/删除 =====
    private void sendCollectFinger() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "collectFinger");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("id", newMsgId());
            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 collectFinger → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发采集指纹");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendCollectFinger error", t); toast("发送失败:"+t.getMessage()); }
    }

    private void sendAuthFinger() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            String feature = (binding.etFeatureHex!=null && binding.etFeatureHex.getText()!=null) ? binding.etFeatureHex.getText().toString().trim() : null;
            if (TextUtils.isEmpty(feature)) { toast("请先采集指纹或填写 feature HEX"); return; }
            String authInfo = (binding.etAuthInfoHex!=null && binding.etAuthInfoHex.getText()!=null) ? binding.etAuthInfoHex.getText().toString().trim() : null;
            if (TextUtils.isEmpty(authInfo) || authInfo.length() != 40) {
                // 自动构造 40 字段：10(忽略)+8(指纹ID)+2(次数)+10(开始)+10(结束)
                String userHex = nextFingerUserIdHex(gatewayId, lockId);
                String countHex = "FF"; // 默认不限次数
                String startHex = "FFFFFFFFFF"; // 立即生效
                String endHex = "FFFFFFFFFF";   // 永不过期
                authInfo = "0000000000" + userHex + countHex + startHex + endHex;
                if (binding.etAuthInfoHex != null) binding.etAuthInfoHex.setText(authInfo);
                if (binding.etFingerUserHex != null) binding.etFingerUserHex.setText(userHex);
                // 预存到本地列表，便于删除选择
                saveFingerUser(gatewayId, lockId, userHex);
            }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "authFinger");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("authInfo", authInfo);
            obj.put("feature", feature);
            obj.put("id", newMsgId());
            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 authFinger → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发指纹授权");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendAuthFinger error", t); toast("发送失败:"+t.getMessage()); }
    }

    private void sendDelFinger() {
        try {
            if (!mqtt.isConnected()) { toast("请先连接到网关"); return; }
            String gatewayId = getGatewayId(); if (TextUtils.isEmpty(gatewayId)) { toast("请先设置网关ID"); return; }
            String lockId = getLockId(); if (TextUtils.isEmpty(lockId)) { toast("请先填写锁ID"); return; }
            String user = (binding.etFingerUserHex!=null && binding.etFingerUserHex.getText()!=null) ? binding.etFingerUserHex.getText().toString().trim() : null;
            if (TextUtils.isEmpty(user)) { toast("请填写 user HEX"); return; }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "delFinger");
            obj.put("clientId", gatewayId);
            obj.put("lockId", lockId);
            obj.put("user", user);
            obj.put("id", newMsgId());
            String topic = "smartHouse/" + gatewayId;
            boolean ok = mqtt.publishMessage(topic, obj.toString(), 1);
            logLine("↓ 下行 delFinger → " + topic + "\n" + obj);
            if (!ok) { toast("下发失败，请检查连接"); return; }
            toast("已下发删除指纹");
            ensureSubscribed("device/"+gatewayId, 1);
        } catch (Throwable t) { Log.e(TAG, "sendDelFinger error", t); toast("发送失败:"+t.getMessage()); }
    }

    // ===== 指纹授权辅助：ID 生成/保存/选择 =====
    private String nextFingerUserIdHex(String gatewayId, String lockId) {
        try {
            if (smartLockPrefs == null) smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String key = "finger_next_id:" + (gatewayId==null?"":gatewayId) + ":" + (lockId==null?"":lockId);
            long v = smartLockPrefs.getLong(key, 1L);
            if (v <= 0) v = 1L;
            // 4字节HEX，8位左补0
            String hex = String.format(java.util.Locale.ROOT, "%08X", (v & 0xFFFFFFFFL));
            smartLockPrefs.edit().putLong(key, v + 1L).apply();
            return hex;
        } catch (Throwable t) { return String.format(java.util.Locale.ROOT, "%08X", 1); }
    }

    private java.util.List<String> loadFingerUsers(String gatewayId, String lockId) {
        java.util.List<String> list = new java.util.ArrayList<>();
        try {
            if (smartLockPrefs == null) smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String key = "finger_users:" + (gatewayId==null?"":gatewayId) + ":" + (lockId==null?"":lockId);
            String csv = smartLockPrefs.getString(key, "");
            if (!TextUtils.isEmpty(csv)) {
                for (String s : csv.split(",")) {
                    if (!TextUtils.isEmpty(s)) list.add(s.trim());
                }
            }
        } catch (Throwable ignore) {}
        return list;
    }

    private void saveFingerUser(String gatewayId, String lockId, String userHex) {
        try {
            if (TextUtils.isEmpty(userHex)) return;
            if (smartLockPrefs == null) smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String key = "finger_users:" + (gatewayId==null?"":gatewayId) + ":" + (lockId==null?"":lockId);
            java.util.List<String> list = loadFingerUsers(gatewayId, lockId);
            if (!list.contains(userHex)) list.add(userHex);
            String csv = TextUtils.join(",", list);
            smartLockPrefs.edit().putString(key, csv).apply();
        } catch (Throwable ignore) {}
    }

    private void removeFingerUser(String gatewayId, String lockId, String userHex) {
        try {
            if (TextUtils.isEmpty(userHex)) return;
            if (smartLockPrefs == null) smartLockPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String key = "finger_users:" + (gatewayId==null?"":gatewayId) + ":" + (lockId==null?"":lockId);
            java.util.List<String> list = loadFingerUsers(gatewayId, lockId);
            if (list.remove(userHex)) {
                String csv = TextUtils.join(",", list);
                smartLockPrefs.edit().putString(key, csv).apply();
            }
        } catch (Throwable ignore) {}
    }

    private void showFingerUserPicker() {
        try {
            String gatewayId = getGatewayId();
            String lockId = getLockId();
            java.util.List<String> users = loadFingerUsers(gatewayId, lockId);
            if (users == null || users.isEmpty()) { toast("暂无已授权指纹ID"); return; }
            String[] arr = users.toArray(new String[0]);
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("选择指纹ID")
                    .setItems(arr, (d, which) -> {
                        if (binding.etFingerUserHex != null) binding.etFingerUserHex.setText(arr[which]);
                    })
                    .setNegativeButton("取消", null)
                    .show();
        } catch (Throwable t) {
            Log.w(TAG, "showFingerUserPicker failed", t);
        }
    }

    private void updateLockInfoUI(JSONObject obj) {
        try {
            // battery
            int battery = obj.optInt("battery", -1);
            if (binding.tvBattery != null) {
                if (battery >= 0 && battery <= 100) {
                    binding.tvBattery.setText("电量：" + battery + "%");
                } else {
                    binding.tvBattery.setText("电量：-- (" + battery + ")");
                }
            }
            // lockState & openState
            int lockState = obj.optInt("lockState", Integer.MIN_VALUE);
            int openState = obj.optInt("openState", Integer.MIN_VALUE);
            if (binding.tvLockState != null) {
                binding.tvLockState.setText("锁状态：" + mapLockState(lockState));
            }
            if (binding.tvOpenState != null) {
                binding.tvOpenState.setText("开门状态：" + mapOpenState(openState));
            }
            // switches & delay
            int holdOpen = obj.optInt("holdOpen", -1);
            int delay = obj.optInt("delayTime", -1);
            int refuseCopy = obj.optInt("refuseCopy", -1);
            int recordPush = obj.optInt("recordPush", -1);
            int magneticPush = obj.optInt("magneticPush", -1);
            int invalidPush = obj.optInt("invalidPush", -1);

            if (binding.switchHoldOpen != null && holdOpen >= 0) binding.switchHoldOpen.setChecked(holdOpen > 0);
            if (binding.switchRefuseCopy != null && refuseCopy >= 0) binding.switchRefuseCopy.setChecked(refuseCopy > 0);
            if (binding.switchRecordPush != null && recordPush >= 0) binding.switchRecordPush.setChecked(recordPush > 0);
            if (binding.switchMagneticPush != null && magneticPush >= 0) binding.switchMagneticPush.setChecked(magneticPush > 0);
            if (binding.switchInvalidPush != null && invalidPush >= 0) binding.switchInvalidPush.setChecked(invalidPush > 0);
            if (binding.seekDelayTime != null && delay >= 1 && delay <= 14) {
                binding.seekDelayTime.setProgress(delay - 1);
            }
            if (binding.tvDelayTime != null && delay >= 0) binding.tvDelayTime.setText("关门延迟：" + delay + "s");
            if (binding.tvHoldOpen != null && holdOpen >= 0) binding.tvHoldOpen.setText("常开：" + mapOnOff(holdOpen));
            if (binding.tvRecordPush != null && recordPush >= 0) binding.tvRecordPush.setText("记录上报：" + mapOnOff(recordPush) + suffixRaw(recordPush));
            if (binding.tvMagneticPush != null && magneticPush >= 0) binding.tvMagneticPush.setText("门磁上报：" + mapOnOff(magneticPush) + suffixRaw(magneticPush));
            if (binding.tvInvalidPush != null && invalidPush >= 0) binding.tvInvalidPush.setText("非法上报：" + mapOnOff(invalidPush) + suffixRaw(invalidPush));

            // counts/capacity/info
            if (binding.tvRecordNumber != null) binding.tvRecordNumber.setText("已存记录数：" + valOrDash(obj, "recordNumber"));
            if (binding.tvMaxRecordNumber != null) binding.tvMaxRecordNumber.setText("记录容量上限：" + valOrDash(obj, "maxRecordNumber"));
            if (binding.tvAuthCardCount != null) binding.tvAuthCardCount.setText("卡授权数量：" + valOrDash(obj, "authCard"));
            if (binding.tvAuthPasswordCount != null) binding.tvAuthPasswordCount.setText("密码授权数量：" + valOrDash(obj, "authPassword"));
            if (binding.tvAuthFingerCount != null) binding.tvAuthFingerCount.setText("指纹授权数量：" + valOrDash(obj, "authFinger"));
            if (binding.tvMaxAuthCard != null) binding.tvMaxAuthCard.setText("卡授权容量：" + valOrDash(obj, "maxAuthCard"));
            if (binding.tvMaxAuthPassword != null) binding.tvMaxAuthPassword.setText("密码授权容量：" + valOrDash(obj, "maxAuthPassword"));
            if (binding.tvMaxAuthFinger != null) binding.tvMaxAuthFinger.setText("指纹授权容量：" + valOrDash(obj, "maxAuthFinger"));
            if (binding.tvType != null) binding.tvType.setText("设备类型(type)：" + valOrDash(obj, "type"));
            if (binding.tvHardVer != null) binding.tvHardVer.setText("硬件版本：" + valOrEmpty(obj, "hardVer"));
            if (binding.tvVersion != null) binding.tvVersion.setText("固件版本：" + valOrEmpty(obj, "version"));
            if (binding.tvCustomerId != null) binding.tvCustomerId.setText("客户ID：" + valOrEmpty(obj, "customerId"));
        } catch (Throwable t) {
            Log.w(TAG, "updateLockInfoUI failed", t);
        }
    }

    private String mapOnOff(int v) {
        if (v == 0) return "关";
        if (v == 1) return "开";
        return "未知(" + v + ")";
    }
    private String mapLockState(int v) {
        if (v == Integer.MIN_VALUE) return "--";
        if (v == 0) return "关闭(0)";
        if (v == 1) return "打开(1)";
        return "未知(" + v + ")";
    }
    private String mapOpenState(int v) {
        if (v == Integer.MIN_VALUE) return "--";
        if (v == 0) return "闭合(0)";
        if (v == 1) return "打开(1)";
        return "未知(" + v + ")";
    }
    private String valOrDash(JSONObject obj, String key) {
        if (obj == null || key == null) return "--";
        if (!obj.has(key)) return "--";
        Object o = obj.opt(key);
        return o == null ? "--" : String.valueOf(o);
    }
    private String valOrEmpty(JSONObject obj, String key) {
        if (obj == null || key == null) return "";
        if (!obj.has(key)) return "";
        Object o = obj.opt(key);
        String s = o == null ? "" : String.valueOf(o);
        return TextUtils.isEmpty(s) ? "" : s;
    }
    private String suffixRaw(int v) {
        return " (" + v + ")";
    }
}
