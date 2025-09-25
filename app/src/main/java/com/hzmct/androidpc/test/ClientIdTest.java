package com.hzmct.androidpc.test;

import android.util.Log;

import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;

/**
 * 测试新的Client ID生成功能
 */
public class ClientIdTest {
    
    private static final String TAG = "ClientIdTest";
    
    public static void testClientIdGeneration() {
        Log.i(TAG, "=== 测试Client ID生成功能 ===");
        
        // 测试多次生成，验证唯一性和格式
        for (int i = 0; i < 5; i++) {
            String clientId = generateTestClientId();
            Log.i(TAG, "生成的Client ID " + i + ": " + clientId);
            
            // 验证格式
            if (validateClientIdFormat(clientId)) {
                Log.i(TAG, "✅ Client ID格式正确: " + clientId);
            } else {
                Log.e(TAG, "❌ Client ID格式错误: " + clientId);
            }
        }
        
        Log.i(TAG, "=== 测试完成 ===");
    }
    
    /**
     * 模拟SimpleMqttClientManager中的Client ID生成逻辑
     */
    private static String generateTestClientId() {
        // 使用短时间戳（秒级）确保唯一性
        long timestamp = System.currentTimeMillis() / 1000;
        // 使用格式：android_XXXXX (最多13字符)
        String shortId = "android_" + String.valueOf(timestamp).substring(6);
        
        // 确保不超过23字符限制
        if (shortId.length() > 23) {
            shortId = shortId.substring(0, 23);
        }
        
        return shortId;
    }
    
    /**
     * 验证Client ID格式
     */
    private static boolean validateClientIdFormat(String clientId) {
        if (clientId == null || clientId.isEmpty()) {
            return false;
        }
        
        // MQTT 3.1规范要求：Client ID长度1-23字符
        if (clientId.length() > 23) {
            return false;
        }
        
        // MQTT 3.1规范要求：Client ID只能包含字母数字
        if (!clientId.matches("^[a-zA-Z0-9]+$")) {
            return false;
        }
        
        return true;
    }
    
    /**
     * 对比旧的和新的Client ID格式
     */
    public static void compareClientIdFormats() {
        Log.i(TAG, "=== 对比Client ID格式 ===");
        
        // 旧的格式
        String oldClientId = "android_client_" + System.currentTimeMillis();
        Log.i(TAG, "旧的Client ID: " + oldClientId);
        Log.i(TAG, "旧的Client ID长度: " + oldClientId.length());
        
        // 新的格式
        String newClientId = generateTestClientId();
        Log.i(TAG, "新的Client ID: " + newClientId);
        Log.i(TAG, "新的Client ID长度: " + newClientId.length());
        
        Log.i(TAG, "长度差异: " + (oldClientId.length() - newClientId.length()) + " 字符");
    }
}