package com.hzmct.androidpc.common.manager;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.util.SecurePrefs;
import com.hzmct.androidpc.common.model.UserRole;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 会话管理器
 * 基于PDA项目实现，负责管理用户会话生命周期，实现自动登出功能
 * 
 * 功能：
 * 1. 管理用户会话生命周期
 * 2. 提供会话状态检查
 * 3. 自动会话超时处理
 * 4. 会话数据持久化
 * 5. 用户操作记录
 */
public class SessionManager {
    private static final String TAG = "SessionManager";
    private static SessionManager instance;
    
    private SharedPreferences preferences;
    private Context context;
    private Handler timeoutHandler;
    private Runnable timeoutRunnable;
    
    // 会话状态
    private boolean isActive = false;
    private UserInfo currentUser;
    private long lastActivityTime;
    private long timeoutDuration = 15 * 60 * 1000; // 默认15分钟
    private String deviceId;
    private SimpleDateFormat dateFormat;
    
    // SharedPreferences keys
    private static final String PREF_NAME = "session_prefs";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_SESSION_TOKEN = "session_token";
    private static final String KEY_API_TOKEN = "api_token";
    private static final String KEY_SESSION_ID = "session_id";
    private static final String KEY_ROLE = "user_role";
    private static final String KEY_REAL_NAME = "real_name";
    private static final String KEY_DEPARTMENT = "department";
    private static final String KEY_NFC_CARD = "nfc_card";
    private static final String KEY_LOCAL_ACCOUNT = "local_account";
    private static final String KEY_SESSION_START_TIME = "session_start_time";
    private static final String KEY_LAST_ACTIVITY_TIME = "last_activity_time";
    private static final String KEY_IS_SESSION_ACTIVE = "is_session_active";
    
    // 回调接口
    public interface SessionListener {
        void onSessionTimeout();
        void onSessionWarning(long remainingTime);
        void onSessionDestroyed();
    }
    
    private SessionListener listener;
    
    private SessionManager(Context context) {
        this.context = context.getApplicationContext();
        // 使用加密SharedPreferences存储会话令牌等敏感数据
        this.preferences = SecurePrefs.get(this.context, PREF_NAME);
        this.timeoutHandler = new Handler(Looper.getMainLooper());
        this.deviceId = generateDeviceId();
        this.dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        loadSettings();
        loadSessionFromPrefs();
    }
    
    public static SessionManager getInstance() {
        return getInstance(AndroidPCApplication.getContext());
    }

    public static SessionManager getInstance(Context context) {
        if (instance == null) {
            synchronized (SessionManager.class) {
                if (instance == null) {
                    instance = new SessionManager(context);
                }
            }
        }
        return instance;
    }
    
    /**
     * 加载设置
     */
    private void loadSettings() {
        // 从 settings_prefs 中读取设置
        SharedPreferences settingsPrefs = context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE);
        timeoutDuration = settingsPrefs.getLong("session_timeout_ms", 15 * 60 * 1000);
        
        Log.d(TAG, "加载会话超时设置: " + (timeoutDuration / 1000 / 60) + "分钟");
    }
    
    /**
     * 从SharedPreferences加载会话数据
     */
    private void loadSessionFromPrefs() {
        try {
            boolean isActive = preferences.getBoolean(KEY_IS_SESSION_ACTIVE, false);
            Log.d(TAG, "Loading session from prefs, isActive: " + isActive);
            
            if (isActive) {
                String userId = preferences.getString(KEY_USER_ID, "");
                String username = preferences.getString(KEY_USERNAME, "");
                String apiToken = preferences.getString(KEY_API_TOKEN, "");
                String sessionId = preferences.getString(KEY_SESSION_ID, "");
                long lastActivityTime = preferences.getLong(KEY_LAST_ACTIVITY_TIME, 0);
                
                Log.d(TAG, "Session data - userId: " + userId + ", username: " + username + ", lastActivity: " + lastActivityTime);
                
                String role = preferences.getString(KEY_ROLE, null);
                // 检查必要的数据是否存在
                if (role == null || userId == null || userId.trim().isEmpty() ||
                    username == null || username.trim().isEmpty() ||
                    apiToken == null || apiToken.trim().isEmpty() ||
                    sessionId == null || sessionId.trim().isEmpty()) {
                    Log.w(TAG, "Session data incomplete, clearing session");
                    clearSession();
                    return;
                }
                
                // 检查会话是否过期
                if (System.currentTimeMillis() - lastActivityTime > timeoutDuration) {
                    // 会话已过期，清理数据
                    clearSession();
                    Log.i(TAG, "Session expired, cleared session data");
                } else {
                    // 会话有效，创建用户对象
                    currentUser = new UserInfo();
                    currentUser.setUserId(userId);
                    currentUser.setUsername(username);
                    currentUser.setRealName(preferences.getString(KEY_REAL_NAME, null));
                    currentUser.setRole(UserRole.valueOf(role));
                    currentUser.setDepartment(preferences.getString(KEY_DEPARTMENT, null));
                    currentUser.setNfcCardId(preferences.getString(KEY_NFC_CARD, null));
                    currentUser.setIsLocalAccount(preferences.getBoolean(KEY_LOCAL_ACCOUNT, false));
                    currentUser.setLastLoginTime(lastActivityTime);
                    currentUser.setActive(true); // 激活用户
                    currentUser.setToken(apiToken); // 设置API令牌
                    currentUser.setSessionId(sessionId); // 设置会话ID
                    
                    this.isActive = true;
                    this.lastActivityTime = lastActivityTime;
                    
                    // 启动超时检测
                    startTimeoutTimer();
                    
                    Log.i(TAG, "Session loaded successfully for user: " + username);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load session from preferences", e);
            clearSession();
        }
    }
    
    /**
     * 开始会话
     * @param user 用户信息
     */
    public void startSession(UserInfo user) {
        Log.d(TAG, "开始会话: " + user.getUsername());
        
        if (user == null) {
            Log.e(TAG, "Cannot start session with null user");
            return;
        }
        
        if (user.getUserId() == null || user.getUserId().trim().isEmpty()) {
            Log.e(TAG, "Cannot start session with null user ID");
            return;
        }
        
        try {
            this.currentUser = user;
            this.isActive = true;
            this.lastActivityTime = System.currentTimeMillis();
            
            // 保存会话信息
            saveSessionInfo();
            
            // 启动超时检测
            startTimeoutTimer();
            
            // 记录用户登录日志
            recordUserLogin(user.getUserId(), "session_start");
            
            Log.i(TAG, "Session started successfully for user: " + user.getUsername());
            Log.d(TAG, "User ID: " + user.getUserId() + ", Role: " + user.getRole());
            
        } catch (Exception e) {
            Log.e(TAG, "Failed to start session", e);
            // 发生异常时清理状态
            this.currentUser = null;
            this.isActive = false;
            clearSessionInfo();
        }
    }
    
    /**
     * 开始本地会话（用于本地账户登录）
     * @param user 用户信息
     */
    public void startLocalSession(UserInfo user) {
        if (user == null) {
            Log.e(TAG, "Cannot start local session with null user");
            return;
        }
        
        if (user.getUserId() == null || user.getUserId().trim().isEmpty()) {
            Log.e(TAG, "Cannot start local session with null user ID");
            return;
        }
        
        try {
            // 标记为本地账户
            user.setIsLocalAccount(true);
            
            // 为本地账户设置必要的token和sessionId
            user.setToken(generateSessionToken());
            user.setSessionId(generateSessionId());
            
            this.currentUser = user;
            this.isActive = true;
            this.lastActivityTime = System.currentTimeMillis();
            
            // 保存会话信息（本地账户也保存到SharedPreferences）
            saveSessionInfo();
            
            // 启动超时检测
            startTimeoutTimer();
            
            // 记录用户登录日志
            recordUserLogin(user.getUserId(), "local_session_start");
            
            Log.i(TAG, "本地会话启动成功: " + user.getUsername());
            Log.d(TAG, "用户ID: " + user.getUserId() + ", 角色: " + user.getRole() + ", 本地账户: " + user.isLocalAccount());
            
        } catch (Exception e) {
            Log.e(TAG, "启动本地会话失败", e);
            // 发生异常时清理状态
            this.currentUser = null;
            this.isActive = false;
            clearSessionInfo();
        }
    }
    
    /**
     * 更新用户活动时间
     */
    public void updateActivity() {
        if (isActive) {
            if (getRemainingTime() == 0) {
                endSession("会话超时");
                if (listener != null) listener.onSessionTimeout();
                return;
            }
            lastActivityTime = System.currentTimeMillis();
            preferences.edit().putLong(KEY_LAST_ACTIVITY_TIME, lastActivityTime).apply();
            Log.d(TAG, "更新用户活动时间");
            
            // 重启超时检测
            startTimeoutTimer();
        }
    }
    
    /**
     * 结束会话
     * @param reason 结束原因
     */
    public void endSession(String reason) {
        Log.d(TAG, "结束会话: " + reason);
        
        if (currentUser != null) {
            // 记录用户登出日志
            recordUserLogout(currentUser.getUserId(), reason);
        }
        
        this.isActive = false;
        this.currentUser = null;
        
        // 停止超时检测
        stopTimeoutTimer();
        
        // 清除会话信息
        clearSessionInfo();
        
        // 通知监听器
        if (listener != null) {
            listener.onSessionDestroyed();
        }
    }
    
    /**
     * 结束用户会话（兼容旧方法）
     */
    public void endSession() {
        endSession("用户主动登出");
    }
    
    /**
     * 清理会话数据
     */
    private void clearSession() {
        currentUser = null;
        preferences.edit().clear().apply();
    }
    
    /**
     * 检查会话是否活跃
     * @return 是否活跃
     */
    public boolean isSessionActive() {
        return isActive && currentUser != null && getRemainingTime() > 0;
    }
    
    /**
     * 获取当前用户
     * @return 当前用户信息
     */
    public UserInfo getCurrentUser() {
        return currentUser;
    }
    
    /**
     * 获取当前用户（带重试机制）
     */
    public UserInfo getCurrentUserWithRetry() {
        // 非阻塞：直接返回当前用户，避免主线程休眠
        return getCurrentUser();
    }
    
    /**
     * 获取会话超时时间
     * @return 超时时间（毫秒）
     */
    public long getTimeoutDuration() {
        return timeoutDuration;
    }
    
    /**
     * 设置会话超时时间
     * @param duration 超时时间（毫秒）
     */
    public void setTimeoutDuration(long duration) {
        this.timeoutDuration = duration;
        
        // 保存到 settings_prefs
        SharedPreferences settingsPrefs = context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE);
        SharedPreferences.Editor settingsEditor = settingsPrefs.edit();
        settingsEditor.putLong("session_timeout_ms", duration);
        settingsEditor.putInt("session_timeout_minutes", (int) (duration / (60 * 1000)));
        settingsEditor.apply();
        
        Log.d(TAG, "设置会话超时时间: " + (duration / 1000 / 60) + "分钟");
        
        // 重启超时检测
        if (isActive) {
            startTimeoutTimer();
        }
    }
    
    /**
     * 获取剩余时间
     * @return 剩余时间（毫秒）
     */
    public long getRemainingTime() {
        if (!isActive) {
            return 0;
        }
        // 每次检查时重新加载设置，确保设置是最新的
        loadSettings();
        long elapsed = System.currentTimeMillis() - lastActivityTime;
        return Math.max(0, timeoutDuration - elapsed);
    }
    
    /**
     * 获取会话剩余时间（兼容旧方法）
     */
    public long getSessionRemainingTime() {
        return getRemainingTime();
    }
    
    /**
     * 启动超时检测
     */
    private void startTimeoutTimer() {
        stopTimeoutTimer();
        
        timeoutRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isActive) {
                    return;
                }
                
                long remainingTime = getRemainingTime();
                
                if (remainingTime <= 0) {
                    // 会话超时
                    Log.d(TAG, "会话超时，自动登出");
                    endSession("会话超时");
                    if (listener != null) {
                        listener.onSessionTimeout();
                    }
                } else {
                    // 检查是否需要发出警告
                    if (remainingTime < TimeUnit.MINUTES.toMillis(1) && listener != null) {
                        listener.onSessionWarning(remainingTime);
                    }
                    
                    // 继续检测，60秒后再次检查
                    timeoutHandler.postDelayed(this, Math.min(60_000L, remainingTime));
                }
            }
        };
        
        timeoutHandler.postDelayed(timeoutRunnable, Math.min(60_000L, getRemainingTime()));
        Log.d(TAG, "启动会话超时检测");
    }
    
    /**
     * 停止超时检测
     */
    private void stopTimeoutTimer() {
        if (timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
            timeoutRunnable = null;
        }
    }
    
    /**
     * 保存会话信息
     */
    private void saveSessionInfo() {
        if (currentUser != null) {
            SharedPreferences.Editor editor = preferences.edit();
            editor.putBoolean(KEY_IS_SESSION_ACTIVE, true);
            editor.putString(KEY_USER_ID, currentUser.getUserId());
            editor.putString(KEY_USERNAME, currentUser.getUsername());
            editor.putString(KEY_ROLE, currentUser.getRole().name());
            editor.putString(KEY_REAL_NAME, currentUser.getRealName());
            editor.putString(KEY_DEPARTMENT, currentUser.getDepartment());
            editor.putString(KEY_NFC_CARD, currentUser.getNfcCardId());
            editor.putBoolean(KEY_LOCAL_ACCOUNT, currentUser.isLocalAccount());
            editor.putString(KEY_SESSION_TOKEN, generateSessionToken());
            editor.putString(KEY_API_TOKEN, currentUser.getToken());
            editor.putString(KEY_SESSION_ID, currentUser.getSessionId());
            editor.putLong(KEY_SESSION_START_TIME, System.currentTimeMillis());
            editor.putLong(KEY_LAST_ACTIVITY_TIME, lastActivityTime);
            editor.apply();
        }
    }
    
    /**
     * 清除会话信息
     */
    private void clearSessionInfo() {
        SharedPreferences.Editor editor = preferences.edit();
        editor.remove(KEY_IS_SESSION_ACTIVE);
        editor.remove(KEY_USER_ID);
        editor.remove(KEY_USERNAME);
        editor.remove(KEY_ROLE);
        editor.remove(KEY_REAL_NAME);
        editor.remove(KEY_DEPARTMENT);
        editor.remove(KEY_NFC_CARD);
        editor.remove(KEY_LOCAL_ACCOUNT);
        editor.remove(KEY_SESSION_TOKEN);
        editor.remove(KEY_API_TOKEN);
        editor.remove(KEY_SESSION_ID);
        editor.remove(KEY_SESSION_START_TIME);
        editor.remove(KEY_LAST_ACTIVITY_TIME);
        editor.apply();
    }
    
      
    /**
     * 生成会话令牌
     */
    private String generateSessionToken() {
        return "session_" + System.currentTimeMillis() + "_" + Math.random();
    }
    
    /**
     * 生成会话ID
     */
    private String generateSessionId() {
        return "sess_" + System.currentTimeMillis() + "_" + Math.abs((int)(Math.random() * 1000000));
    }
    
    /**
     * 生成设备ID
     */
    private String generateDeviceId() {
        return "androidpc_" + System.currentTimeMillis() + "_" + 
               Math.abs(android.provider.Settings.Secure.getString(context.getContentResolver(), 
                       android.provider.Settings.Secure.ANDROID_ID).hashCode());
    }
    
    /**
     * 设置会话监听器
     * @param listener 监听器
     */
    public void setSessionListener(SessionListener listener) {
        this.listener = listener;
    }
    
    /**
     * 获取设备ID
     * @return 设备ID
     */
    public String getDeviceId() {
        return deviceId;
    }
    
    /**
     * 强制结束会话（用于安全检测）
     * @param reason 结束原因
     */
    public void forceEndSession(String reason) {
        Log.d(TAG, "强制结束会话: " + reason);
        endSession(reason);
    }
    
    /**
     * 记录用户登录操作
     * @param userId 用户ID
     * @param loginType 登录类型
     */
    private void recordUserLogin(String userId, String loginType) {
        try {
            String logMessage = String.format("用户登录: %s, 类型: %s, 时间: %s, 设备: %s", 
                userId, loginType, dateFormat.format(new Date()), deviceId);
            
            // 记录到Android日志
            android.util.Log.i(TAG, logMessage);
            
            Log.d(TAG, "已记录用户登录: " + userId + ", 类型: " + loginType);
        } catch (Exception e) {
            Log.e(TAG, "记录用户登录失败", e);
        }
    }
    
    /**
     * 记录用户登出操作
     * @param userId 用户ID
     * @param logoutReason 登出原因
     */
    private void recordUserLogout(String userId, String logoutReason) {
        try {
            String logMessage = String.format("用户登出: %s, 原因: %s, 时间: %s, 设备: %s", 
                userId, logoutReason, dateFormat.format(new Date()), deviceId);
            
            // 记录到Android日志
            android.util.Log.i(TAG, logMessage);
            
            Log.d(TAG, "已记录用户登出: " + userId + ", 原因: " + logoutReason);
        } catch (Exception e) {
            Log.e(TAG, "记录用户登出失败", e);
        }
    }
    
    /**
     * 记录用户功能使用
     * @param operationType 操作类型
     * @param moduleName 功能模块名称
     * @param operationDetails 操作详情
     */
    public void recordFunctionUsage(String operationType, String moduleName, String operationDetails) {
        if (currentUser == null || !isActive) {
            return;
        }

        try {
            String logMessage = String.format("功能使用: %s, 模块: %s, 用户: %s, 详情: %s, 时间: %s", 
                operationType, moduleName, currentUser.getUsername(), operationDetails, dateFormat.format(new Date()));
            
            // 记录到Android日志
            android.util.Log.i(TAG, logMessage);
            
            Log.d(TAG, "已记录功能使用: " + moduleName + ", 操作: " + operationType);
        } catch (Exception e) {
            Log.e(TAG, "记录功能使用失败", e);
        }
    }
    
    /**
     * 记录用户简单操作
     * @param operationType 操作类型
     * @param operationDetails 操作详情
     */
    public void recordSimpleOperation(String operationType, String operationDetails) {
        if (currentUser == null || !isActive) {
            return;
        }

        try {
            String logMessage = String.format("简单操作: %s, 用户: %s, 详情: %s, 时间: %s", 
                operationType, currentUser.getUsername(), operationDetails, dateFormat.format(new Date()));
            
            // 记录到Android日志
            android.util.Log.i(TAG, logMessage);
            
            Log.d(TAG, "已记录简单操作: " + operationType + ", 详情: " + operationDetails);
        } catch (Exception e) {
            Log.e(TAG, "记录简单操作失败", e);
        }
    }
    
    /**
     * 延长会话时间（兼容旧方法）
     */
    public void extendSession() {
        updateActivity();
        Log.i(TAG, "Session extended");
    }
    
    /**
     * 检查会话是否即将超时（剩余时间小于1分钟）
     */
    public boolean isSessionAboutToTimeout() {
        long remainingTime = getRemainingTime();
        return remainingTime > 0 && remainingTime < TimeUnit.MINUTES.toMillis(1);
    }
}
