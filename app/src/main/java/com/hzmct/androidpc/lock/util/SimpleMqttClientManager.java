package com.hzmct.androidpc.lock.util;

import android.util.Log;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Iterator;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.common.util.SecurePrefs;

/**
 * MQTT客户端管理器
 * 用于连接外部MQTT Broker并管理客户端连接
 */
public class SimpleMqttClientManager {
    
    private static final String TAG = "MqttClientManager";
    private static final int DEFAULT_KEEP_ALIVE_INTERVAL = 30;
    private static final int DEFAULT_CONNECTION_TIMEOUT = 10;
    private static final int DEFAULT_RECONNECT_DELAY = 5;
    
    private String brokerUrl;
    private String username;
    private String password;
    private boolean useAuth;
    private int keepAliveInterval;
    private int connectionTimeout;
    private int reconnectDelay;
    
    private String clientId;
    private MqttClient mqttClient;
    private MqttCallback mqttCallback;
    // 确保同一时间只有一个MQTT客户端实例与一次连接过程
    private final Object clientLock = new Object();
    private final java.util.concurrent.atomic.AtomicBoolean connecting = new java.util.concurrent.atomic.AtomicBoolean(false);
    // 额外监听器：支持多个模块并发监听（例如智能锁具模块与UI）
    private final java.util.concurrent.CopyOnWriteArrayList<MqttCallback> extraListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private boolean isConnected = false;
    private ScheduledExecutorService scheduler;
    // 允许调用方覆写cleanSession（仅用于控制页，不影响默认配置）
    private Boolean cleanSessionOverride = null;
    // 记录最近一次连接时使用的 cleanSession 值，用于自动重连后的行为（如重订阅、状态更新）
    private volatile boolean lastCleanSessionUsed = false;
    
    // 订阅主题与QoS映射，持久存储用于自动重订阅
    private final Map<String, Integer> subscriptions = new LinkedHashMap<>();
    
    public interface MqttCallback {
        void onMessageReceived(String topic, String message);
        void onConnected();
        void onDisconnected();
        void onError(String error);
        void onSubscribeSuccess(String topic, int qos);
        void onUnsubscribeSuccess(String topic);
    }
    
    public SimpleMqttClientManager(MqttCallback callback) {
        this.mqttCallback = callback;
        this.scheduler = Executors.newScheduledThreadPool(1);
        this.clientId = generateValidClientId();
        
        // 设置默认配置
        this.brokerUrl = "tcp://broker.emqx.io:1883";
        this.username = "";
        this.password = "";
        this.useAuth = false;
        this.keepAliveInterval = DEFAULT_KEEP_ALIVE_INTERVAL;
        this.connectionTimeout = DEFAULT_CONNECTION_TIMEOUT;
        this.reconnectDelay = DEFAULT_RECONNECT_DELAY;
        
        Log.i(TAG, "Generated Client ID: " + clientId);
    }
    
    /**
     * 设置连接配置
     */
    public void setConnectionConfig(String brokerUrl, String username, String password, 
                                   boolean useAuth, int keepAliveInterval, int connectionTimeout) {
        this.brokerUrl = brokerUrl;
        this.username = username;
        this.password = password;
        this.useAuth = useAuth;
        this.keepAliveInterval = keepAliveInterval;
        this.connectionTimeout = connectionTimeout;
        
        Log.i(TAG, "Connection config updated - Broker: " + brokerUrl + ", Auth: " + useAuth);
    }
    
    /**
     * 设置Broker URL
     */
    public void setBrokerUrl(String brokerUrl) {
        this.brokerUrl = brokerUrl;
        Log.i(TAG, "Broker URL set to: " + brokerUrl);
    }
    
    /**
     * 设置认证信息
     */
    public void setAuth(String username, String password) {
        this.username = username;
        this.password = password;
        this.useAuth = !username.isEmpty() || !password.isEmpty();
        Log.i(TAG, "Auth set - Username: " + username + ", Use Auth: " + useAuth);
    }
    
    /**
     * 设置Client ID
     */
    public void setClientId(String clientId) {
        if (clientId != null && !clientId.isEmpty()) {
            this.clientId = clientId;
            Log.i(TAG, "Client ID set to: " + clientId);
        }
    }
    
    /**
     * 获取当前连接配置
     */
    public ConnectionConfig getConnectionConfig() {
        return new ConnectionConfig(brokerUrl, username, password, useAuth, clientId, isConnected);
    }
    
    /** 获取订阅表（主题->QoS）快照 */
    public Map<String, Integer> getSubscriptions() {
        return new LinkedHashMap<>(subscriptions);
    }

    /**
     * 移除订阅表中以指定前缀开头的主题（仅从内存表移除，用于避免重连时自动重订阅）
     * 不会对Broker执行unsubscribe。
     */
    public synchronized void removeSubscriptionsByPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) return;
        java.util.Iterator<Map.Entry<String, Integer>> it = subscriptions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            if (e.getKey() != null && e.getKey().startsWith(prefix)) {
                it.remove();
            }
        }
        Log.i(TAG, "Removed subscriptions by prefix: " + prefix);
        persistSubscriptions();
    }

    /** 允许在Activity重建时重绑回调 */
    public synchronized void setCallback(MqttCallback callback) {
        // 移除旧主回调，避免监听器累积
        if (this.mqttCallback != null && this.mqttCallback != callback) {
            extraListeners.remove(this.mqttCallback);
        }
        this.mqttCallback = callback;
        // 可选：保持主回调也在监听列表中，但避免重复
        if (callback != null && !extraListeners.contains(callback)) {
            extraListeners.add(callback);
        }
    }

    /** 获取当前主回调（用于上层判断是否需要清理） */
    public synchronized MqttCallback getCurrentCallback() {
        return this.mqttCallback;
    }

    /** 添加额外监听器（不会影响主回调） */
    public void addCallbackListener(MqttCallback listener) {
        if (listener == null) return;
        if (!extraListeners.contains(listener)) {
            extraListeners.add(listener);
        }
    }

    /** 移除额外监听器 */
    public void removeCallbackListener(MqttCallback listener) {
        if (listener == null) return;
        extraListeners.remove(listener);
    }
    
    /**
     * 生成符合MQTT协议规范的Client ID
     */
    private String generateValidClientId() {
        // 生成仅由字母数字组成、长度≤23 的 ClientId，避免与 Broker 校验冲突
        long ts = System.currentTimeMillis() / 1000L;
        String s = String.valueOf(ts);
        // 取后6位时间片，组合 "android" 前缀，确保全字母数字
        String tail = s.substring(Math.max(0, s.length() - 6));
        String id = "android" + tail; // 例如 android123456
        if (id.length() > 23) {
            id = id.substring(0, 23);
        }
        return id;
    }
    
    /**
     * 验证Client ID是否符合MQTT协议规范
     */
    private boolean validateClientId() {
        if (clientId == null || clientId.isEmpty()) {
            Log.e(TAG, "Client ID cannot be null or empty");
            return false;
        }
        
        if (clientId.length() > 23) {
            Log.e(TAG, "Client ID length " + clientId.length() + " exceeds maximum of 23 characters");
            return false;
        }
        
        if (!clientId.matches("^[a-zA-Z0-9]+$")) {
            Log.e(TAG, "Client ID contains invalid characters. Only alphanumeric characters are allowed");
            return false;
        }
        
        Log.i(TAG, "Client ID validation passed: " + clientId);
        return true;
    }
    
    /**
     * 连接到MQTT Broker (异步执行)
     */
    public void connectToBroker() {
        if (isConnected) {
            Log.w(TAG, "Client is already connected");
            return;
        }
        
        if (!validateClientId()) {
            String error = "Client ID '" + clientId + "' 不符合MQTT协议规范";
            Log.e(TAG, error);
            try { if (mqttCallback != null) mqttCallback.onError(error); } catch (Throwable ignore) {}
            for (MqttCallback cb : extraListeners) {
                if (cb == mqttCallback) continue;
                try { cb.onError(error); } catch (Throwable ignore) {}
            }
            return;
        }
        
        // 在串行调度线程中执行连接，避免并发创建多个客户端
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newScheduledThreadPool(1);
        }
        scheduler.execute(() -> {
            try {
                connecting.set(true);
                // 保证替换连接前先关闭旧客户端，避免遗留自动重连线程造成双连接/抢占
                closeExistingClient("pre-connect");

                Log.i(TAG, "Connecting to MQTT Broker: " + brokerUrl);
                Log.i(TAG, "Using Client ID: " + clientId);
                if (useAuth) {
                    Log.i(TAG, "Using authentication: " + username);
                }
                
                MqttClient newClient = new MqttClient(brokerUrl, clientId, new MemoryPersistence());
                
                newClient.setCallback(new org.eclipse.paho.client.mqttv3.MqttCallbackExtended() {
                    @Override
                    public void connectComplete(boolean reconnect, String serverURI) {
                        try {
                            Log.i(TAG, "MQTT connection complete (reconnect=" + reconnect + ") to " + serverURI);
                            if (reconnect) {
                                // 自动重连成功：恢复本地状态并通知上层
                                isConnected = true;
                                // 恢复持久化订阅并重订阅，确保UI期望一致
                                try { restoreSubscriptions(); } catch (Throwable ignore) {}
                                try { resubscribeTopics(); } catch (Throwable t) { Log.w(TAG, "Auto-resubscribe after reconnect failed", t); }

                                try { if (mqttCallback != null) mqttCallback.onConnected(); } catch (Throwable t) { Log.w(TAG, "Primary onConnected (reconnect) error", t); }
                                for (MqttCallback cb : extraListeners) {
                                    if (cb == mqttCallback) continue;
                                    try { cb.onConnected(); } catch (Throwable t) { Log.w(TAG, "Listener onConnected (reconnect) error", t); }
                                }
                            }
                            // 统一记录 MQTT 上线事件
                            try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(com.hzmct.androidpc.common.AndroidPCApplication.getContext()).logMqtt(true, reconnect ? "reconnect" : "connect"); } catch (Throwable ignore) {}
                        } catch (Exception e) {
                            Log.e(TAG, "Error in connectComplete callback", e);
                        }
                    }
                    
                    @Override
                    public void connectionLost(Throwable cause) {
                        try {
                            Log.e(TAG, "MQTT connection lost", cause);
                            isConnected = false;
                            if (mqttCallback != null) {
                                try { mqttCallback.onDisconnected(); } catch (Throwable t) { Log.w(TAG, "Primary onDisconnected error", t); }
                            }
                            for (MqttCallback cb : extraListeners) {
                                if (cb == mqttCallback) continue;
                                try { cb.onDisconnected(); } catch (Throwable t) { Log.w(TAG, "Listener onDisconnected error", t); }
                            }
                            // 自动重连已开启，此处无需手动调度；保留订阅表用于重连后恢复
                            try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(com.hzmct.androidpc.common.AndroidPCApplication.getContext()).logMqtt(false, "connectionLost"); } catch (Throwable ignore) {}
                        } catch (Exception e) {
                            Log.e(TAG, "Error in connectionLost callback", e);
                        }
                    }
                    
                    @Override
                    public void messageArrived(String topic, MqttMessage message) throws Exception {
                        try {
                            String payload = new String(message.getPayload());
                            Log.d(TAG, "Message arrived - Topic: " + topic + ", Message: " + payload);

                            // 写入主题消息存储（最近20条内存队列）
                            try {
                                TopicMessageStore.getInstance().appendReceived(topic, payload, message.getQos());
                            } catch (Throwable t) {
                                Log.w(TAG, "Append to TopicMessageStore failed", t);
                            }

                            // 分发给主回调与所有监听器
                            boolean dispatched = false;
                            if (mqttCallback != null) {
                                try { mqttCallback.onMessageReceived(topic, payload); } catch (Throwable t) { Log.w(TAG, "Primary onMessageReceived error", t); }
                                dispatched = true;
                            }
                            for (MqttCallback cb : extraListeners) {
                                if (cb == mqttCallback) continue;
                                try { cb.onMessageReceived(topic, payload); } catch (Throwable t) { Log.w(TAG, "Listener onMessageReceived error", t); }
                                dispatched = true;
                            }
                            if (!dispatched) {
                                Log.w(TAG, "No MQTT callbacks registered; message ignored");
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "Error processing message arrived callback", e);
                            // 不抛出异常，防止MQTT客户端崩溃
                        }
                    }
                    
                    @Override
                    public void deliveryComplete(IMqttDeliveryToken token) {
                        try {
                            Log.d(TAG, "Message delivery complete");
                        } catch (Exception e) {
                            Log.e(TAG, "Error in deliveryComplete callback", e);
                        }
                    }
                });
                
                MqttConnectOptions connectOptions = new MqttConnectOptions();
                // 允许由上层覆写清理会话
                boolean clean = (cleanSessionOverride != null) ? cleanSessionOverride : false;
                connectOptions.setCleanSession(clean);
                lastCleanSessionUsed = clean;
                connectOptions.setKeepAliveInterval(keepAliveInterval);
                connectOptions.setConnectionTimeout(connectionTimeout);
                // 启用自动重连
                connectOptions.setAutomaticReconnect(true);
                
                if (useAuth) {
                    connectOptions.setUserName(username);
                    connectOptions.setPassword(password.toCharArray());
                }
                
                Log.i(TAG, "Attempting to connect with Client ID: " + clientId);
                newClient.connect(connectOptions);
                // 连接成功后再原子替换为活动客户端
                synchronized (clientLock) {
                    // 二次保险：关闭可能仍存活的旧实例
                    if (mqttClient != null && mqttClient != newClient) {
                        try { mqttClient.disconnect(); } catch (Throwable ignore) {}
                        try { mqttClient.close(); } catch (Throwable ignore) {}
                    }
                    mqttClient = newClient;
                    isConnected = true;
                }
                
                // 初次连接成功：先恢复持久化的订阅表，再统一重订阅（与 clean session 无关）
                try { restoreSubscriptions(); } catch (Throwable ignore) {}
                resubscribeTopics();
                
                Log.i(TAG, "MQTT connection established successfully");
                try { if (mqttCallback != null) mqttCallback.onConnected(); } catch (Throwable t) { Log.w(TAG, "Primary onConnected error", t); }
                for (MqttCallback cb : extraListeners) {
                    if (cb == mqttCallback) continue;
                    try { cb.onConnected(); } catch (Throwable t) { Log.w(TAG, "Listener onConnected error", t); }
                }
                
            } catch (MqttException e) {
                Log.e(TAG, "MQTT connection failed", e);
                String errorMsg = "Connection failed: " + e.getMessage();
                
                switch (e.getReasonCode()) {
                    case MqttException.REASON_CODE_INVALID_CLIENT_ID:
                        errorMsg = "Invalid Client ID: " + clientId + ". " + e.getMessage();
                        break;
                    case MqttException.REASON_CODE_UNEXPECTED_ERROR:
                        errorMsg = "Unexpected error during connection. " + e.getMessage();
                        break;
                    case MqttException.REASON_CODE_CONNECTION_LOST:
                        errorMsg = "Connection lost during handshake. " + e.getMessage();
                        break;
                    case MqttException.REASON_CODE_SERVER_CONNECT_ERROR:
                        errorMsg = "Server connect error: " + e.getMessage();
                        break;
                    case MqttException.REASON_CODE_BROKER_UNAVAILABLE:
                        errorMsg = "Broker unavailable: " + e.getMessage();
                        break;
                    default:
                        errorMsg = "MQTT connection failed (code: " + e.getReasonCode() + "). " + e.getMessage();
                        break;
                }
                
                try { if (mqttCallback != null) mqttCallback.onError(errorMsg); } catch (Throwable ignore) {}
                for (MqttCallback cb : extraListeners) {
                    if (cb == mqttCallback) continue;
                    try { cb.onError(errorMsg); } catch (Throwable ignore) {}
                }
            } finally {
                connecting.set(false);
            }
        });
    }
    
    /**
     * 订阅主题
     */
    public boolean subscribeToTopic(String topic, int qos) {
        if (!isConnected || mqttClient == null) {
            Log.w(TAG, "Cannot subscribe - client not connected");
            return false;
        }
        
        try {
            mqttClient.subscribe(topic, qos);
            subscriptions.put(topic, qos);
            persistSubscriptions();
            Log.i(TAG, "Subscribed to topic: " + topic + " (QoS: " + qos + ")");
            // 通知订阅成功
            try { if (mqttCallback != null) mqttCallback.onSubscribeSuccess(topic, qos); } catch (Throwable ignore) {}
            for (MqttCallback cb : extraListeners) {
                if (cb == mqttCallback) continue;
                try { cb.onSubscribeSuccess(topic, qos); } catch (Throwable ignore) {}
            }
            
            return true;
        } catch (MqttException e) {
            Log.e(TAG, "Failed to subscribe to topic: " + topic, e);
            try { if (mqttCallback != null) mqttCallback.onError("Subscription failed for " + topic + ": " + e.getMessage()); } catch (Throwable ignore) {}
            return false;
        }
    }

    /** 将当前订阅表快照持久化到加密SP（MqttClientPrefs/subscriptions_json）。 */
    private void persistSubscriptions() {
        try {
            JSONObject obj = new JSONObject();
            for (Map.Entry<String, Integer> e : subscriptions.entrySet()) {
                obj.put(e.getKey(), e.getValue());
            }
            SharedPreferences sp = SecurePrefs.get(AndroidPCApplication.getContext(), "MqttClientPrefs");
            sp.edit().putString("subscriptions_json", obj.toString()).apply();
        } catch (Throwable ignore) {
        }
    }

    /** 从加密SP恢复订阅表到内存，并在已连接时补订阅缺失主题。 */
    private void restoreSubscriptions() {
        try {
            SharedPreferences sp = SecurePrefs.get(AndroidPCApplication.getContext(), "MqttClientPrefs");
            String json = sp.getString("subscriptions_json", "");
            if (TextUtils.isEmpty(json)) return;
            JSONObject obj = new JSONObject(json);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String topic = keys.next();
                int qos = obj.optInt(topic, 1);
                Integer existing = subscriptions.get(topic);
                if (existing == null || existing != qos) {
                    subscriptions.put(topic, qos);
                    if (isConnected && mqttClient != null) {
                        try { mqttClient.subscribe(topic, qos); } catch (Throwable ignore) {}
                    }
                }
            }
        } catch (Throwable ignore) {
        }
    }

    /** 设置连接时是否使用 CleanSession（仅对下一次连接生效） */
    public void setCleanSessionOverride(boolean cleanSession) {
        this.cleanSessionOverride = cleanSession;
    }
    
    /**
     * 取消订阅主题
     */
    public boolean unsubscribeFromTopic(String topic) {
        if (!isConnected || mqttClient == null) {
            Log.w(TAG, "Cannot unsubscribe - client not connected");
            return false;
        }
        
        try {
            mqttClient.unsubscribe(topic);
            subscriptions.remove(topic);
            persistSubscriptions();
            Log.i(TAG, "Unsubscribed from topic: " + topic);
            // 通知取消订阅成功
            try { if (mqttCallback != null) mqttCallback.onUnsubscribeSuccess(topic); } catch (Throwable ignore) {}
            for (MqttCallback cb : extraListeners) {
                if (cb == mqttCallback) continue;
                try { cb.onUnsubscribeSuccess(topic); } catch (Throwable ignore) {}
            }
            
            return true;
        } catch (MqttException e) {
            Log.e(TAG, "Failed to unsubscribe from topic: " + topic, e);
            try { if (mqttCallback != null) mqttCallback.onError("Unsubscription failed for " + topic + ": " + e.getMessage()); } catch (Throwable ignore) {}
            return false;
        }
    }
    
    /**
     * 重新订阅之前的主题
     */
    private void resubscribeTopics() {
        if (subscriptions.isEmpty()) {
            return;
        }
        
        Log.i(TAG, "Resubscribing to " + subscriptions.size() + " topics");
        for (Map.Entry<String, Integer> entry : subscriptions.entrySet()) {
            String topic = entry.getKey();
            int qos = entry.getValue();
            try {
                mqttClient.subscribe(topic, qos);
                Log.i(TAG, "Resubscribed to: " + topic);
            } catch (MqttException e) {
                Log.e(TAG, "Failed to resubscribe to: " + topic, e);
            }
        }
    }
    
    /**
     * 发布消息
     */
    public boolean publishMessage(String topic, String message, int qos) {
        // 验证主题不包含通配符
        if (topic.contains("+") || topic.contains("#")) {
            Log.e(TAG, "Publish topic contains wildcard characters: " + topic);
            try { if (mqttCallback != null) mqttCallback.onError("发布主题不能包含通配符(+或#): " + topic); } catch (Throwable ignore) {}
            return false;
        }
        
        if (!isConnected || mqttClient == null) {
            Log.w(TAG, "Cannot publish - client not connected");
            try { if (mqttCallback != null) mqttCallback.onError("Cannot publish - client not connected"); } catch (Throwable ignore) {}
            return false;
        }
        
        try {
            MqttMessage mqttMessage = new MqttMessage(message.getBytes());
            mqttMessage.setQos(qos);
            
            mqttClient.publish(topic, mqttMessage);
            Log.d(TAG, "Message published successfully to topic: " + topic);
            return true;
        } catch (MqttException e) {
            Log.e(TAG, "Failed to publish message", e);
            try { if (mqttCallback != null) mqttCallback.onError("Publish failed: " + e.getMessage()); } catch (Throwable ignore) {}
            return false;
        }
    }
    
    /**
     * 发布消息 (默认QoS=1)
     */
    public boolean publishMessage(String topic, String message) {
        return publishMessage(topic, message, 1);
    }
    
    /**
     * 断开连接
     */
    public void disconnect() {
        // 不关闭调度器，允许后续再次连接
        // 无论连接状态如何，都尝试关闭当前客户端，防止残留自动重连
        closeExistingClient("manual-disconnect");

        // 更新本地连接标记
        isConnected = false;

        // 主动通知上层与所有监听器：已断开（手动断开不会触发 connectionLost 回调）
        try { if (mqttCallback != null) mqttCallback.onDisconnected(); } catch (Throwable t) { Log.w(TAG, "Primary onDisconnected error", t); }
        for (MqttCallback cb : extraListeners) {
            if (cb == mqttCallback) continue;
            try { cb.onDisconnected(); } catch (Throwable t) { Log.w(TAG, "Listener onDisconnected error", t); }
        }
        // 保留订阅表，便于后续重连恢复；不持久化消息
    }
    
    /**
     * 安排重连
     */
    private void scheduleReconnect() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.schedule(() -> {
                Log.i(TAG, "Attempting to reconnect...");
                connectToBroker();
            }, reconnectDelay, TimeUnit.SECONDS);
        }
    }
    
    /**
     * 检查连接状态
     */
    public boolean isConnected() {
        return isConnected;
    }

    /**
     * 关闭并清理现有MQTT客户端，防止遗留的自动重连导致双连接/抢占。
     */
    private void closeExistingClient(String reason) {
        synchronized (clientLock) {
            if (mqttClient != null) {
                try {
                    Log.i(TAG, "Closing previous MQTT client (reason=" + reason + ")");
                    try { mqttClient.disconnect(); } catch (Throwable ignore) {}
                    try { mqttClient.close(); } catch (Throwable ignore) {}
                } finally {
                    mqttClient = null;
                }
            }
        }
    }
    
    /**
     * 连接配置类
     */
    public static class ConnectionConfig {
        public String brokerUrl;
        public String username;
        public String password;
        public boolean useAuth;
        public String clientId;
        public boolean isConnected;
        
        public ConnectionConfig(String brokerUrl, String username, String password, boolean useAuth, 
                              String clientId, boolean isConnected) {
            this.brokerUrl = brokerUrl;
            this.username = username;
            this.password = password;
            this.useAuth = useAuth;
            this.clientId = clientId;
            this.isConnected = isConnected;
        }
    }
}
