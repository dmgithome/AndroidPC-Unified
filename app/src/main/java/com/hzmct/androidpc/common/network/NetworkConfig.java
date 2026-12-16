package com.hzmct.androidpc.common.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import com.hzmct.androidpc.BuildConfig;

/**
 * 网络配置类
 * 用于管理API服务器地址等网络配置
 */
public class NetworkConfig {
    private static final String TAG = "NetworkConfig";
    private static final String PREFS_NAME = "network_prefs";
    private static final String KEY_API_BASE_URL = "api_base_url";
    private static final String DEFAULT_API_BASE_URL = "http://your-api-server.com";
    
    private final Context context;
    private final SharedPreferences prefs;
    
    // 单例模式
    private static NetworkConfig instance;
    
    public static NetworkConfig getInstance(Context context) {
        if (instance == null) {
            instance = new NetworkConfig(context.getApplicationContext());
        }
        return instance;
    }
    
    private NetworkConfig(Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        // Only provision a new store. Never replace an operator's address or endpoint overrides.
        if (!BuildConfig.INITIAL_API_URL.isEmpty() && !prefs.contains("initial_api_checked")) {
            SharedPreferences.Editor initial = prefs.edit().putBoolean("initial_api_checked", true);
            if (!prefs.contains(KEY_API_BASE_URL)) initial.putString(KEY_API_BASE_URL, BuildConfig.INITIAL_API_URL);
            initial.apply();
        }
    }
    
    /**
     * 获取API基础URL
     * @return API基础URL
     */
    public String getApiBaseUrl() {
        return prefs.getString(KEY_API_BASE_URL, DEFAULT_API_BASE_URL);
    }
    
    /**
     * 设置API基础URL
     * @param baseUrl API基础URL
     */
    public void setApiBaseUrl(String baseUrl) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_API_BASE_URL, baseUrl);
        editor.apply();
        
        Log.d(TAG, "API基础URL已设置为: " + baseUrl);
    }
    
    /**
     * 重置为默认配置
     */
    public void resetToDefault() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove(KEY_API_BASE_URL);
        editor.apply();
        
        Log.d(TAG, "网络配置已重置为默认值");
    }
    
    /**
     * 获取完整的API URL
     * @param endpoint API端点
     * @return 完整的API URL
     */
    public String getFullApiUrl(String endpoint) {
        String baseUrl = getApiBaseUrl();
        
        // 确保baseUrl不以/结尾，endpoint不以/开头
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        
        if (endpoint.startsWith("/")) {
            endpoint = endpoint.substring(1);
        }
        
        return baseUrl + "/" + endpoint;
    }
    
    /**
     * 检查网络配置是否有效
     * @return 是否有效
     */
    public boolean isValidConfig() {
        String baseUrl = getApiBaseUrl();
        return baseUrl != null && !baseUrl.trim().isEmpty() && 
               !baseUrl.equals(DEFAULT_API_BASE_URL);
    }
    
    /**
     * 获取配置状态描述
     * @return 状态描述
     */
    public String getConfigStatus() {
        if (isValidConfig()) {
            return "已配置: " + getApiBaseUrl();
        } else {
            return "未配置 (使用默认地址)";
        }
    }
}