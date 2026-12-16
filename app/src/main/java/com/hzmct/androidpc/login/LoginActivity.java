package com.hzmct.androidpc.login;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.BuildConfig;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.common.ui.BaseActivity;
import com.hzmct.androidpc.main.MainActivity;

/**
 * 登录界面
 * 
 * 功能：
 * 1. 提供账号密码登录方式
 * 2. 实现登录验证和安全检查
 * 3. 提供用户友好的交互体验
 */
public class LoginActivity extends BaseActivity {
    
    private static final String TAG = "LoginActivity";
    
    // UI组件
    private Toolbar toolbar;
    private TabLayout tabLoginType;
    
    // 账号密码登录组件
    private TextInputLayout tilUsername;
    private TextInputLayout tilPassword;
    private TextInputEditText etUsername;
    private TextInputEditText etPassword;
    private MaterialButton btnLogin;
    private TextView tvErrorMessage;
    
    // 数据管理
    private LoginViewModel viewModel;
    private SessionManager sessionManager;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        com.hzmct.androidpc.common.update.UpdatePanel.bind(this, this, findViewById(R.id.app_update_entry));
        
        initViews();
        initData();
        setupEventListeners();
        
        // 语音系统已移除，无需检查
    }
    
    
    
    /**
     * 初始化视图
     */
    private void initViews() {
        toolbar = findViewById(R.id.toolbar);
        tabLoginType = findViewById(R.id.tab_login_type);
        
        // 账号密码登录组件
        tilUsername = findViewById(R.id.til_username);
        tilPassword = findViewById(R.id.til_password);
        etUsername = findViewById(R.id.et_username);
        etPassword = findViewById(R.id.et_password);
        btnLogin = findViewById(R.id.btn_login);
        tvErrorMessage = findViewById(R.id.tv_error_message);
        
        setSupportActionBar(toolbar);
        
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.login_title);
        }
    }
    
    /**
     * 初始化数据
     */
    private void initData() {
        viewModel = new ViewModelProvider(this).get(LoginViewModel.class);
        sessionManager = SessionManager.getInstance();
        
        // 如果已有活跃会话，直接跳转到主界面
        if (sessionManager.isSessionActive()) {
            // 语音提示已移除
            navigateToMainActivity();
            finish();
        }
    }
    
    /**
     * 设置事件监听器
     */
    private void setupEventListeners() {
        // 登录方式切换
        tabLoginType.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                // 目前只有账号密码登录
            }
            
            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
                // Do nothing
            }
            
            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                // Do nothing
            }
        });
        
        // 输入框文本变化监听
        etUsername.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // Do nothing
            }
            
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearError();
            }
            
            @Override
            public void afterTextChanged(Editable s) {
                // Do nothing
            }
        });
        
        etPassword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // Do nothing
            }
            
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearError();
            }
            
            @Override
            public void afterTextChanged(Editable s) {
                // Do nothing
            }
        });
        
        // 登录按钮点击事件
        btnLogin.setOnClickListener(v -> attemptLogin());
        
        // 观察登录状态变化
        viewModel.getLoginStatus().observe(this, this::handleLoginStatusChanged);
        
        // 观察加载状态变化
        viewModel.getLoading().observe(this, this::handleLoadingChanged);
        
        // 观察错误信息变化
        viewModel.getErrorMessage().observe(this, this::handleErrorChanged);
    }
    
    /**
     * 尝试登录
     */
    private void attemptLogin() {
        String username = etUsername.getText().toString().trim();
        String password = etPassword.getText().toString().trim();
        
        // 验证输入
        if (TextUtils.isEmpty(username)) {
            tilUsername.setError(getString(R.string.login_username_required));
            return;
        }
        
        if (TextUtils.isEmpty(password)) {
            tilPassword.setError(getString(R.string.login_password_required));
            return;
        }
        
        // 清除错误信息
        clearError();
        
        // 首先尝试本地管理员账户登录
        if (attemptLocalLogin(username, password)) {
            return;
        }
        
        // 如果本地登录失败，尝试API登录
        viewModel.attemptLogin(username, password);
    }
    
    /**
     * 尝试本地管理员账户登录
     */
    private boolean attemptLocalLogin(String username, String password) {
        // Release 构建禁用本地管理员分支
        if (!BuildConfig.ENABLE_LOCAL_ADMIN) return false;

        try {
            // 仅在 Debug 构建存在的调试类，通过反射避免在 Release 中产生强引用
            Class<?> cls = Class.forName("com.hzmct.androidpc.login.LocalAdmin");
            java.lang.reflect.Method match = cls.getMethod("match", String.class, String.class);
            Boolean ok = (Boolean) match.invoke(null, username, password);
            if (ok != null && ok) {
                java.lang.reflect.Method create = cls.getMethod("createUser", String.class);
                Object obj = create.invoke(null, username);
                if (obj instanceof UserInfo) {
                    UserInfo localAdmin = (UserInfo) obj;
                    sessionManager.startLocalSession(localAdmin);
                } else {
                    // 兜底：本地构造用户对象
                    UserInfo localAdmin = new UserInfo();
                    localAdmin.setUserId("local_admin_001");
                    localAdmin.setUsername(username);
                    localAdmin.setRealName("系统管理员");
                    localAdmin.setRole(UserRole.ADMIN);
                    localAdmin.setDepartment("系统管理");
                    localAdmin.setIsLocalAccount(true);
                    sessionManager.startLocalSession(localAdmin);
                }

                Log.i(TAG, "本地管理员登录成功: " + username);
                Toast.makeText(this, "本地管理员登录成功", Toast.LENGTH_SHORT).show();
                navigateToMainActivity();
                finish();
                return true;
            }
        } catch (Throwable ignore) {
            // 反射失败等情况一律视为不可用
        }
        return false;
    }
    
    /**
     * 处理登录状态变化
     */
    private void handleLoginStatusChanged(String status) {
        Log.i(TAG, "登录状态: " + status);
        
        switch (status) {
            case "LOADING":
                // 登录中
                break;
            case "SUCCESS":
                // 登录成功，延迟获取用户信息并跳转
                handleLoginSuccessWithRetry();
                break;
            case "FAILED":
                handleLoginFailure("登录失败");
                break;
            case "LOCKED":
                handleLoginFailure("账号已被锁定，请稍后再试");
                break;
        }
    }
    
    /**
     * 处理登录成功（带重试机制）
     */
    private void handleLoginSuccessWithRetry() {
        Log.i(TAG, "开始处理登录成功流程");
        
        // 使用Handler延迟执行，确保会话数据完全保存
        new android.os.Handler().postDelayed(() -> {
            try {
                // 首先检查会话状态
                if (!sessionManager.isSessionActive()) {
                    Log.e(TAG, "会话状态异常：会话未活跃");
                    handleLoginFailure("会话状态异常，请重新登录");
                    return;
                }
                
                // 验证会话数据完整性
                if (!validateSessionData()) {
                    Log.e(TAG, "会话数据验证失败");
                    handleLoginFailure("会话数据验证失败，请重新登录");
                    return;
                }
                
                // 尝试带重试机制获取用户
                UserInfo currentUser = sessionManager.getCurrentUserWithRetry();
                
                if (currentUser != null) {
                    Log.i(TAG, "成功获取用户信息: " + currentUser.getUsername());
                    
                    // 最终验证用户数据
                    if (validateUserData(currentUser)) {
                        handleLoginSuccess(currentUser);
                    } else {
                        Log.e(TAG, "用户数据验证失败");
                        handleLoginFailure("用户数据验证失败，请重新登录");
                    }
                } else {
                    Log.w(TAG, "重试后仍无法获取用户信息");
                    
                    // 最后一次诊断检查
                    performSessionDiagnostics();
                }
            } catch (Exception e) {
                Log.e(TAG, "处理登录成功时发生异常", e);
                handleLoginFailure("登录处理异常: " + e.getMessage());
            }
        }, 200); // 延迟200ms执行
    }
    
    /**
     * 验证会话数据完整性
     */
    private boolean validateSessionData() {
        // 使用SessionManager的内置验证
        return sessionManager.isSessionActive();
    }
    
    /**
     * 验证用户数据完整性
     */
    private boolean validateUserData(UserInfo user) {
        if (user == null) {
            Log.e(TAG, "用户对象为null");
            return false;
        }
        
        if (user.getUserId() == null || user.getUserId().trim().isEmpty()) {
            Log.e(TAG, "用户ID为空");
            return false;
        }
        
        if (user.getUsername() == null || user.getUsername().trim().isEmpty()) {
            Log.e(TAG, "用户名为空");
            return false;
        }
        
        if (user.getRole() == null) {
            Log.e(TAG, "用户角色为null");
            return false;
        }
        
        Log.i(TAG, "用户数据验证通过: " + user.getUsername());
        return true;
    }
    
    /**
     * 执行会话诊断检查
     */
    private void performSessionDiagnostics() {
        Log.w(TAG, "开始执行会话诊断检查");
        
        try {
            // 检查会话是否活跃
            boolean isActive = sessionManager.isSessionActive();
            Log.w(TAG, "诊断结果 - 会话活跃状态: " + isActive);
            
            if (isActive) {
                // 尝试重新加载会话
                Log.w(TAG, "尝试重新加载会话数据");
                // SessionManager内置了会话恢复逻辑，无需手动调用
                
                // 再次尝试获取用户
                UserInfo currentUser = sessionManager.getCurrentUser();
                if (currentUser != null) {
                    Log.i(TAG, "重新加载后成功获取用户信息");
                    handleLoginSuccess(currentUser);
                    return;
                }
            }
            
            // 如果仍然失败，清理会话并提示用户
            Log.e(TAG, "诊断失败，清理会话数据");
            sessionManager.endSession();
            handleLoginFailure("会话数据异常，请重新登录");
            
        } catch (Exception e) {
            Log.e(TAG, "执行会话诊断时发生异常", e);
            handleLoginFailure("系统异常，请重新启动应用");
        }
    }
    
    /**
     * 处理加载状态变化
     */
    private void handleLoadingChanged(Boolean loading) {
        btnLogin.setEnabled(!loading);
    }
    
    /**
     * 处理错误信息变化
     */
    private void handleErrorChanged(String errorMessage) {
        if (errorMessage != null && !errorMessage.isEmpty()) {
            // 明确以 Toast 告知错误原因（同时保留页面内错误区域）
            android.widget.Toast.makeText(this, errorMessage, android.widget.Toast.LENGTH_SHORT).show();
            showError(errorMessage);
        }
    }
    
    /**
     * 处理登录成功
     */
    private void handleLoginSuccess(UserInfo user) {
        Log.i(TAG, "登录成功: " + user.getUsername());
        
        // 显示成功消息
        Toast.makeText(this, getString(R.string.common_success), Toast.LENGTH_SHORT).show();
        
        // 语音提示已移除
        
        // 跳转到主界面
        navigateToMainActivity();
        finish();
    }
    
    /**
     * 处理登录失败
     */
    private void handleLoginFailure(String error) {
        Log.e(TAG, "登录失败: " + error);
        
        // 详细的错误日志记录
        if (sessionManager != null) {
            Log.e(TAG, "会话状态 - 活跃: " + sessionManager.isSessionActive());
            UserInfo currentUser = sessionManager.getCurrentUser();
            Log.e(TAG, "当前用户: " + (currentUser != null ? currentUser.getUsername() : "null"));
        } else {
            Log.e(TAG, "SessionManager 为 null");
        }
        
        showError(error);
        
        // 重置登录状态
        if (viewModel != null) {
            viewModel.reset();
        }
        
        // 语音提示已移除
    }
    
    /**
     * 显示错误信息
     */
    private void showError(String message) {
        tvErrorMessage.setVisibility(View.VISIBLE);
        tvErrorMessage.setText(message);
    }
    
    /**
     * 清除错误信息
     */
    private void clearError() {
        tvErrorMessage.setVisibility(View.GONE);
        tilUsername.setError(null);
        tilPassword.setError(null);
    }
    
    /**
     * 跳转到主界面
     */
    private void navigateToMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }
    
    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 清理资源
    }
}
