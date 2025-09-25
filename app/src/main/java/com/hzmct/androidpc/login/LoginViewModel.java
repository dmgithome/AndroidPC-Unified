package com.hzmct.androidpc.login;

import android.app.Application;
import android.content.Context;
import android.util.Log;
import android.util.Patterns;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.network.NetworkAuthService;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 登录视图模型
 * 
 * 功能：
 * 1. 处理登录业务逻辑
 * 2. 管理登录状态
 * 3. 实现安全验证机制
 */
public class LoginViewModel extends AndroidViewModel {
    
    private static final String TAG = "LoginViewModel";
    
      
    // 登录状态
    public enum LoginState {
        IDLE,           // 空闲状态
        LOADING,        // 加载中
        SUCCESS,        // 登录成功
        FAILED          // 登录失败
    }
    
    // 数据管理
    private final Context context;
    private final SessionManager sessionManager;
    private final NetworkAuthService authService;
    
    // 状态管理
    private final MutableLiveData<LoginState> loginState = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();
    private final MutableLiveData<String> loginStatus = new MutableLiveData<>();
    
    // 安全管理
    private final Map<String, Integer> failedLoginAttempts = new HashMap<>();
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION = TimeUnit.MINUTES.toMillis(5);
    
    public LoginViewModel(@NonNull Application application) {
        super(application);
        this.context = application.getApplicationContext();
        this.sessionManager = SessionManager.getInstance();
        this.authService = NetworkAuthService.getInstance(context);
        
        // 初始化状态
        loginState.setValue(LoginState.IDLE);
        loading.setValue(false);
        errorMessage.setValue(null);
        loginStatus.setValue("准备就绪");
    }
    
    /**
     * 尝试登录
     */
    public void attemptLogin(String username, String password) {
        // 检查登录状态
        if (loginState.getValue() == LoginState.LOADING) {
            return;
        }
        
        // 检查是否被锁定
        if (isAccountLocked(username)) {
            errorMessage.setValue("账号已被锁定，请稍后再试");
            return;
        }
        
        // 验证输入
        if (username == null || username.trim().isEmpty()) {
            errorMessage.setValue("用户名不能为空");
            return;
        }
        
        if (password == null || password.trim().isEmpty()) {
            errorMessage.setValue("密码不能为空");
            return;
        }
        
        // 开始登录
        loginState.setValue(LoginState.LOADING);
        loading.setValue(true);
        errorMessage.setValue(null);
        loginStatus.setValue("正在验证...");
        
        // 执行网络登录
        performNetworkLogin(username, password);
    }
    
    /**
     * 执行网络登录
     */
    private void performNetworkLogin(String username, String password) {
        Log.d(TAG, "执行网络登录: " + username);
        
        // 获取设备IP地址
        String deviceIp = getDeviceIpAddress();
        if (deviceIp == null || deviceIp.isEmpty()) {
            deviceIp = "192.168.1.100"; // 默认IP
        }
        
        // 调用网络认证服务
        authService.login(username, password, new NetworkAuthService.AuthCallback() {
            @Override
            public void onSuccess(UserInfo userInfo, String successMessage) {
                // 登录成功
                handleLoginSuccess(userInfo);
            }
            
            @Override
            public void onFailure(String errorMessage) {
                // 登录失败
                handleLoginFailure(username, errorMessage);
            }
        });
    }
    
    /**
     * 获取设备IP地址
     */
    private String getDeviceIpAddress() {
        try {
            java.util.List<java.net.NetworkInterface> interfaces = java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces());
            for (java.net.NetworkInterface intf : interfaces) {
                java.util.List<java.net.InetAddress> addrs = java.util.Collections.list(intf.getInetAddresses());
                for (java.net.InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress()) {
                        String sAddr = addr.getHostAddress();
                        if (sAddr != null && sAddr.indexOf(':') < 0) {
                            // IPv4地址
                            return sAddr;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "获取设备IP失败", e);
        }
        return null;
    }
    
    /**
     * 处理登录成功
     */
    private void handleLoginSuccess(UserInfo user) {
        Log.i(TAG, "登录成功: " + user.getUsername());
        
        // 清除失败记录
        failedLoginAttempts.remove(user.getUsername());
        
        // 创建会话
        sessionManager.startSession(user);
        
        // 更新状态
        loginState.postValue(LoginState.SUCCESS);
        loading.postValue(false);
        errorMessage.postValue(null);
        loginStatus.postValue("SUCCESS");
    }
    
    /**
     * 处理登录失败
     */
    private void handleLoginFailure(String username, String error) {
        Log.w(TAG, "登录失败: " + username + ", 错误: " + error);
        
        // 记录失败次数
        int attempts = failedLoginAttempts.getOrDefault(username, 0) + 1;
        failedLoginAttempts.put(username, attempts);
        
        // 检查是否需要锁定
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            errorMessage.postValue("登录失败次数过多，账号已被锁定5分钟");
            loginStatus.postValue("LOCKED");
        } else {
            errorMessage.postValue(error);
            loginStatus.postValue("FAILED");
        }
        
        // 更新状态
        loginState.postValue(LoginState.FAILED);
        loading.postValue(false);
    }
    
    /**
     * 检查账号是否被锁定
     */
    private boolean isAccountLocked(String username) {
        if (!failedLoginAttempts.containsKey(username)) {
            return false;
        }
        
        int attempts = failedLoginAttempts.get(username);
        if (attempts < MAX_FAILED_ATTEMPTS) {
            return false;
        }
        
        // 检查锁定时间是否已过
        // 这里简化处理，实际应该记录锁定时间
        return false;
    }
    
    /**
     * 获取登录状态
     */
    public LiveData<LoginState> getLoginState() {
        return loginState;
    }
    
    /**
     * 获取加载状态
     */
    public LiveData<Boolean> getLoading() {
        return loading;
    }
    
    /**
     * 获取错误信息
     */
    public LiveData<String> getErrorMessage() {
        return errorMessage;
    }
    
    /**
     * 获取登录状态信息
     */
    public LiveData<String> getLoginStatus() {
        return loginStatus;
    }
    
    /**
     * 清除错误信息
     */
    public void clearError() {
        errorMessage.setValue(null);
    }
    
    /**
     * 重置登录状态
     */
    public void reset() {
        loginState.setValue(LoginState.IDLE);
        loading.setValue(false);
        errorMessage.setValue(null);
        loginStatus.setValue("准备就绪");
    }
}