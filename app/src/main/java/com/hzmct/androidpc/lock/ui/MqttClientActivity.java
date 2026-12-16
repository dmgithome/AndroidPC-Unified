package com.hzmct.androidpc.lock.ui;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.AdapterView;
import android.widget.AutoCompleteTextView;

import androidx.annotation.Nullable;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.ui.BaseActivity;
import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.common.util.SecurePrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * MQTT客户端统一界面
 * 集成连接配置、主题订阅、消息发布和接收功能
 */
public class MqttClientActivity extends BaseActivity implements SimpleMqttClientManager.MqttCallback {
    
    private static final String TAG = "MqttClientActivity";
    private static final String PREFS_NAME = "MqttClientPrefs";
    
    // 连接配置控件
    private EditText editBrokerUrl;
    private EditText editUsername;
    private EditText editPassword;
    private EditText editClientId;
    private Spinner spinnerQos;
    private Button btnConnect;
    private Button btnDisconnect;
    private TextView tvConnectionStatus;
    
    // 订阅管理控件
    private EditText editSubscribeTopic;
    private Spinner spinnerSubscribeQos;
    private Button btnSubscribe;
    private ListView listViewTopics;
    private TextView tvEmptyTopics;
    
    private SimpleMqttClientManager mqttClientManager;
    private Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences sharedPreferences;
    
    // 数据适配器
    private ArrayAdapter<String> topicsAdapter;
    private List<String> subscribedTopics = new ArrayList<>();
    private List<String> recentTopics = new ArrayList<>();
    
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mqtt_client_unified);
        
        initViews();
        initListeners();
        loadData();
        setupAdapters();
        
        // 通过全局Application获取唯一的MQTT管理器，并重绑回调
        mqttClientManager = ((AndroidPCApplication) getApplication()).getMqttClientManager();
        mqttClientManager.setCallback(this);

        // 恢复已存在的订阅与连接状态
        restoreMqttStateToUI();
    }

    private void restoreMqttStateToUI() {
        try {
            // 恢复已订阅主题（带QoS显示）
            subscribedTopics.clear();
            for (java.util.Map.Entry<String, Integer> entry : mqttClientManager.getSubscriptions().entrySet()) {
                String topic = entry.getKey();
                int qos = entry.getValue();
                String item = topic + " (QoS:" + qos + ")";
                if (!subscribedTopics.contains(item)) {
                    subscribedTopics.add(item);
                }
            }
            if (topicsAdapter != null) topicsAdapter.notifyDataSetChanged();

            // 连接状态恢复
            updateConnectionUI(mqttClientManager.isConnected());
            updateEmptyViews();
        } catch (Exception e) {
            Log.e(TAG, "Failed to restore MQTT UI state", e);
        }
    }
    
    private void initViews() {
        // 连接配置控件
        editBrokerUrl = findViewById(R.id.edit_broker_url);
        editUsername = findViewById(R.id.edit_username);
        editPassword = findViewById(R.id.edit_password);
        editClientId = findViewById(R.id.edit_client_id);
        spinnerQos = findViewById(R.id.spinner_qos);
        btnConnect = findViewById(R.id.btn_connect);
        btnDisconnect = findViewById(R.id.btn_disconnect);
        tvConnectionStatus = findViewById(R.id.tv_connection_status);
        
        // 订阅管理控件
        editSubscribeTopic = findViewById(R.id.edit_subscribe_topic);
        spinnerSubscribeQos = findViewById(R.id.spinner_subscribe_qos);
        btnSubscribe = findViewById(R.id.btn_subscribe);
        listViewTopics = findViewById(R.id.list_view_topics);
        tvEmptyTopics = findViewById(R.id.tv_empty_topics);
        
        // 设置Qos选项
        ArrayAdapter<String> qosAdapter = new ArrayAdapter<>(this, 
            android.R.layout.simple_spinner_item, new String[]{"0", "1", "2"});
        qosAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        
        spinnerQos.setAdapter(qosAdapter);
        spinnerSubscribeQos.setAdapter(qosAdapter);
        // 发布功能已移除
        spinnerQos.setSelection(1); // 默认QoS 1
        spinnerSubscribeQos.setSelection(1);

        updateConnectionUI(false);
    }
    
    private void initListeners() {
        // 连接控制
        btnConnect.setOnClickListener(v -> connectToBroker());
        btnDisconnect.setOnClickListener(v -> disconnectFromBroker());
        
        // 订阅管理
        btnSubscribe.setOnClickListener(v -> subscribeToTopic());
        // 订阅主题点击：单击查看该主题消息，长按取消订阅
        listViewTopics.setOnItemClickListener((parent, view, position, id) -> {
            String item = topicsAdapter.getItem(position);
            if (item != null) {
                String pureTopic = parseTopicFromItem(item);
                int qos = 1;
                try {
                    String qosStr = item.split(" \\(")[1].replace("QoS:", "").replace(")", "");
                    qos = Integer.parseInt(qosStr);
                } catch (Exception ignored) {}
                TopicMessagesDialogFragment.newInstance(pureTopic, qos)
                        .show(getSupportFragmentManager(), "topic_messages");
            }
        });
        listViewTopics.setOnItemLongClickListener((parent, view, position, id) -> {
            String item = topicsAdapter.getItem(position);
            if (item != null) {
                String pureTopic = parseTopicFromItem(item);
                unsubscribeFromTopic(pureTopic);
                return true;
            }
            return false;
        });
        
    }
    
    private void setupAdapters() {
        // 订阅主题适配器
        topicsAdapter = new ArrayAdapter<>(this, 
            android.R.layout.simple_list_item_1, subscribedTopics);
        listViewTopics.setAdapter(topicsAdapter);
        
        updateEmptyViews();
    }
    
    private void loadData() {
        // 使用加密SP存储 MQTT 凭据
        sharedPreferences = SecurePrefs.get(this, PREFS_NAME);
        
        editBrokerUrl.setText(sharedPreferences.getString("broker_url", SimpleMqttClientManager.defaultBrokerUrl()));
        editUsername.setText(sharedPreferences.getString("username", ""));
        editPassword.setText(sharedPreferences.getString("password", ""));
        editClientId.setText(sharedPreferences.getString("client_id", ""));
    }
    
    private void saveData() {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString("broker_url", editBrokerUrl.getText().toString());
        editor.putString("username", editUsername.getText().toString());
        editor.putString("password", editPassword.getText().toString());
        editor.putString("client_id", editClientId.getText().toString());
        editor.apply();
    }
    
    private void connectToBroker() {
        String brokerUrl = editBrokerUrl.getText().toString().trim();
        String username = editUsername.getText().toString().trim();
        String password = editPassword.getText().toString().trim();
        String clientId = editClientId.getText().toString().trim();
        
        if (brokerUrl.isEmpty()) {
            Toast.makeText(this, "请输入Broker地址", Toast.LENGTH_SHORT).show();
            return;
        }
        
        // 验证Broker URL格式
        if (!brokerUrl.startsWith("tcp://") && !brokerUrl.startsWith("ssl://")) {
            if (brokerUrl.contains("://")) {
                Toast.makeText(this, "Broker地址格式错误，请使用 tcp:// 或 ssl:// 开头", Toast.LENGTH_SHORT).show();
                return;
            }
            brokerUrl = "tcp://" + brokerUrl;
            editBrokerUrl.setText(brokerUrl);
        } else if (brokerUrl.startsWith("tcp://tcp://") || brokerUrl.startsWith("ssl://ssl://")) {
            brokerUrl = brokerUrl.substring(6);
            editBrokerUrl.setText(brokerUrl);
        }
        
        // 设置Client ID
        if (!clientId.isEmpty()) {
            mqttClientManager.setClientId(clientId);
        }
        
        // 设置认证信息
        mqttClientManager.setAuth(username, password);
        
        // 设置Broker URL
        mqttClientManager.setBrokerUrl(brokerUrl);
        
        // 保存配置
        saveData();
        
        // 连接
        mqttClientManager.connectToBroker();
        
        btnConnect.setEnabled(false);
        tvConnectionStatus.setText("正在连接...");
    }
    
    private void disconnectFromBroker() {
        if (mqttClientManager != null) {
            mqttClientManager.disconnect();
        }
    }
    
    private void subscribeToTopic() {
        String topic = editSubscribeTopic.getText().toString().trim();
        String qosStr = spinnerSubscribeQos.getSelectedItem().toString();
        int qos = Integer.parseInt(qosStr);
        
        if (topic.isEmpty()) {
            Toast.makeText(this, "请输入主题名称", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (mqttClientManager != null && mqttClientManager.isConnected()) {
            boolean success = mqttClientManager.subscribeToTopic(topic, qos);
            if (success) {
                Toast.makeText(this, "正在订阅: " + topic, Toast.LENGTH_SHORT).show();
                editSubscribeTopic.setText("");
            } else {
                Toast.makeText(this, "订阅失败: " + topic, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "请先连接到Broker", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void unsubscribeFromTopic(String topic) {
        if (mqttClientManager != null && mqttClientManager.isConnected()) {
            boolean success = mqttClientManager.unsubscribeFromTopic(topic);
            if (success) {
                Toast.makeText(this, "正在取消订阅: " + topic, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "取消订阅失败: " + topic, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "请先连接到Broker", Toast.LENGTH_SHORT).show();
        }
    }
    
    // 发布功能与常驻消息列表已移除
    
    private void updateConnectionUI(boolean connected) {
        runOnUiThread(() -> {
            btnConnect.setEnabled(!connected);
            btnDisconnect.setEnabled(connected);
            tvConnectionStatus.setText(connected ? "已连接" : "未连接");
            tvConnectionStatus.setTextColor(connected ? 
                getResources().getColor(android.R.color.holo_green_dark) : 
                getResources().getColor(android.R.color.holo_red_dark));
        });
    }
    
    private void updateEmptyViews() {
        // 更新订阅主题空视图
        if (subscribedTopics.isEmpty()) {
            listViewTopics.setVisibility(View.GONE);
            tvEmptyTopics.setVisibility(View.VISIBLE);
        } else {
            listViewTopics.setVisibility(View.VISIBLE);
            tvEmptyTopics.setVisibility(View.GONE);
        }
        
    }
    
    private void addSubscribedTopic(String topic, int qos) {
        String topicWithQos = topic + " (QoS:" + qos + ")";
        if (!subscribedTopics.contains(topicWithQos)) {
            subscribedTopics.add(topicWithQos);
            topicsAdapter.notifyDataSetChanged();
            updateEmptyViews();
        }
    }
    
    private void removeSubscribedTopic(String topic) {
        // 移除所有匹配的主题（包含不同QoS的）
        ArrayList<String> toRemove = new ArrayList<>();
        for (String item : subscribedTopics) {
            if (item.startsWith(topic + " (QoS:")) {
                toRemove.add(item);
            }
        }
        subscribedTopics.removeAll(toRemove);
        topicsAdapter.notifyDataSetChanged();
        updateEmptyViews();
    }
    
    @Override
    public void onMessageReceived(String topic, String message) {
        try {
            handler.post(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        // 当前页面不再常驻显示消息，此回调仅用于提示或驱动弹窗更新（弹窗直接监听Store）
                    } else {
                        Log.w(TAG, "Activity is finishing, message ignored");
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error adding message", e);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error in onMessageReceived callback", e);
        }
    }
    
    @Override
    public void onConnected() {
        try {
            handler.post(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        updateConnectionUI(true);
                        Toast.makeText(this, "MQTT连接成功", Toast.LENGTH_SHORT).show();
                        
                        // 由全局MqttClientManager在连接成功后自动重订阅，无需再次手动订阅
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error in onConnected callback", e);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error posting onConnected callback", e);
        }
    }
    
    private void autoResubscribeTopics() {
        if (mqttClientManager != null) {
            for (String topicItem : subscribedTopics) {
                // 从格式 "topic (QoS:1)" 中提取topic和QoS
                String topic = topicItem.split(" \\(QoS:")[0];
                int qos = 1; // 默认QoS
                try {
                    String qosStr = topicItem.split(" \\(QoS:")[1].replace(")", "");
                    qos = Integer.parseInt(qosStr);
                } catch (Exception e) {
                    Log.w(TAG, "Failed to parse QoS from: " + topicItem);
                }
                
                boolean success = mqttClientManager.subscribeToTopic(topic, qos);
                if (success) {
                    Log.i(TAG, "自动重订阅: " + topic);
                } else {
                    Log.e(TAG, "自动重订阅失败: " + topic);
                }
            }
        }
    }
    
    @Override
    public void onDisconnected() {
        try {
            handler.post(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        updateConnectionUI(false);
                        Toast.makeText(this, "MQTT连接断开", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error in onDisconnected callback", e);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error posting onDisconnected callback", e);
        }
    }
    
    @Override
    public void onError(String error) {
        try {
            handler.post(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        updateConnectionUI(false);
                        btnConnect.setEnabled(true);
                        Toast.makeText(this, "MQTT错误: " + error, Toast.LENGTH_LONG).show();
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error in onError callback", e);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "Error posting onError callback", e);
        }
    }
    
    @Override
  public void onSubscribeSuccess(String topic, int qos) {
        handler.post(() -> {
            addSubscribedTopic(topic, qos);
            Toast.makeText(this, "订阅成功: " + topic, Toast.LENGTH_SHORT).show();
        });
    }
    
    @Override
    public void onUnsubscribeSuccess(String topic) {
        handler.post(() -> {
            removeSubscribedTopic(topic);
            Toast.makeText(this, "取消订阅成功: " + topic, Toast.LENGTH_SHORT).show();
            // 若当前筛选主题等于被取消订阅主题，则清空筛选
            // 若当前有弹窗展示该主题，弹窗会自行感知并可继续显示为空
        });
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 先解除回调监听，避免回调对象在管理器中累积
        try {
            if (mqttClientManager != null) {
                mqttClientManager.removeCallbackListener(this);
                if (mqttClientManager.getCurrentCallback() == this) {
                    // 仅当当前主回调为本Activity时才清空
                    mqttClientManager.setCallback(null);
                }
            }
        } catch (Throwable ignored) {}
        // 不在页面销毁时主动断开连接，保持全局 MQTT 持续在线
    }

    // 从列表项文本中解析纯主题（列表项为："topic (QoS:x)"）
    private String parseTopicFromItem(String item) {
        if (item == null) return null;
        int idx = item.indexOf(" (QoS:");
        if (idx > 0) {
            return item.substring(0, idx);
        }
        return item;
    }


}
