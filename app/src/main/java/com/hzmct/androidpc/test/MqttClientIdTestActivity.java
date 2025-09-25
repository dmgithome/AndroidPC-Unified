package com.hzmct.androidpc.test;

import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;

/**
 * MQTT Client ID测试Activity
 */
public class MqttClientIdTestActivity extends AppCompatActivity {
    
    private static final String TAG = "MqttClientIdTest";
    private TextView textViewResult;
    private SimpleMqttClientManager mqttClientManager;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mqtt_client_id_test);
        
        textViewResult = findViewById(R.id.text_view_result);
        Button buttonTest = findViewById(R.id.button_test);
        Button buttonConnect = findViewById(R.id.button_connect);
        
        buttonTest.setOnClickListener(v -> testClientIdGeneration());
        buttonConnect.setOnClickListener(v -> testMqttConnection());
    }
    
    private void testClientIdGeneration() {
        Log.i(TAG, "开始测试Client ID生成");
        
        StringBuilder result = new StringBuilder();
        result.append("=== Client ID生成测试 ===\n\n");
        
        // 测试多次生成
        for (int i = 0; i < 3; i++) {
            String clientId = generateTestClientId();
            result.append("测试 ").append(i + 1).append(": ").append(clientId);
            result.append(" (长度: ").append(clientId.length()).append(")");
            
            if (validateClientIdFormat(clientId)) {
                result.append(" ✅\n");
            } else {
                result.append(" ❌\n");
            }
        }
        
        // 对比格式
        result.append("\n=== 格式对比 ===\n");
        String oldFormat = "android_client_" + System.currentTimeMillis();
        String newFormat = generateTestClientId();
        
        result.append("旧格式: ").append(oldFormat).append(" (长度: ").append(oldFormat.length()).append(")\n");
        result.append("新格式: ").append(newFormat).append(" (长度: ").append(newFormat.length()).append(")\n");
        result.append("节省: ").append(oldFormat.length() - newFormat.length()).append(" 字符\n");
        
        textViewResult.setText(result.toString());
    }
    
    private void testMqttConnection() {
        Log.i(TAG, "开始测试MQTT连接");
        
        textViewResult.setText("正在测试MQTT连接...\n");
        
        try {
            // 创建MQTT客户端管理器
            mqttClientManager = new SimpleMqttClientManager(new SimpleMqttClientManager.MqttCallback() {
                @Override
                public void onMessageReceived(String topic, String message) {
                    Log.i(TAG, "收到消息: " + topic + " - " + message);
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "收到消息: " + message + "\n");
                    });
                }
                
                @Override
                public void onConnected() {
                    Log.i(TAG, "MQTT连接成功");
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "✅ MQTT连接成功！\n");
                    });
                }
                
                @Override
                public void onDisconnected() {
                    Log.i(TAG, "MQTT连接断开");
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "❌ MQTT连接断开\n");
                    });
                }
                
                @Override
                public void onError(String error) {
                    Log.e(TAG, "MQTT连接错误: " + error);
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "❌ 错误: " + error + "\n");
                    });
                }
                
                @Override
                public void onSubscribeSuccess(String topic, int qos) {
                    Log.i(TAG, "订阅成功: " + topic);
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "✅ 订阅成功: " + topic + "\n");
                    });
                }
                
                @Override
                public void onUnsubscribeSuccess(String topic) {
                    Log.i(TAG, "取消订阅成功: " + topic);
                    runOnUiThread(() -> {
                        String currentText = textViewResult.getText().toString();
                        textViewResult.setText(currentText + "✅ 取消订阅成功: " + topic + "\n");
                    });
                }
            });
            
            // 尝试连接
            mqttClientManager.connectToBroker();
            
        } catch (Exception e) {
            Log.e(TAG, "测试失败", e);
            textViewResult.setText("测试失败: " + e.getMessage());
        }
    }
    
    private String generateTestClientId() {
        long timestamp = System.currentTimeMillis() / 1000;
        String shortId = "android_" + String.valueOf(timestamp).substring(6);
        
        if (shortId.length() > 23) {
            shortId = shortId.substring(0, 23);
        }
        
        return shortId;
    }
    
    private boolean validateClientIdFormat(String clientId) {
        if (clientId == null || clientId.isEmpty()) {
            return false;
        }
        
        if (clientId.length() > 23) {
            return false;
        }
        
        return clientId.matches("^[a-zA-Z0-9]+$");
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mqttClientManager != null) {
            mqttClientManager.disconnect();
        }
    }
}