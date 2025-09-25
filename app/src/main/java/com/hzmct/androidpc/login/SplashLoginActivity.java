package com.hzmct.androidpc.login;

import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.common.ServiceStarter;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.main.MainActivity;

/**
 * 启动登录界面
 * 
 * 功能：
 * 1. 显示应用Logo和版本信息
 * 2. 检查用户登录状态
 * 3. 自动跳转到相应界面
 */
public class SplashLoginActivity extends AppCompatActivity {
    
    private static final String TAG = "SplashLoginActivity";
    private static final long SPLASH_DELAY = 2000; // 启动页显示时间
    
    private ProgressBar progressBar;
    private TextView tvLoading;
    private TextView tvVersion;
    
    private Handler handler = new Handler(Looper.getMainLooper());
    private SessionManager sessionManager;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash_login);

        initViews();
        initData();
        startInitialization();
    }
    
    /**
     * 初始化视图
     */
    private void initViews() {
        progressBar = findViewById(R.id.progress_bar);
        tvLoading = findViewById(R.id.tv_loading);
        tvVersion = findViewById(R.id.tv_version);
        
        // 设置版本信息
        String versionText = getString(R.string.version_info, 
            AndroidPCApplication.getInstance().getVersionName());
        tvVersion.setText(versionText);
    }
    
    /**
     * 初始化数据
     */
    private void initData() {
        sessionManager = SessionManager.getInstance();
    }
    
    /**
     * 开始初始化流程
     */
    private void startInitialization() {
        // 显示初始化进度
        tvLoading.setText("正在初始化应用...");

        // 模拟初始化过程
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                // 先请求关键运行时权限（通知/蓝牙），再尝试启动前台服务
                try { com.hzmct.androidpc.common.util.PermissionUtils.requestNotificationPermission(SplashLoginActivity.this); } catch (Throwable ignore) {}
                // 本应用不使用蓝牙，不请求蓝牙运行时权限
                // Android 12+：在首个可见界面触发核心前台服务启动
                try { ServiceStarter.startCoreServices(SplashLoginActivity.this); } catch (Throwable ignore) {}
                checkLoginStatus();
            }
        }, 500);
    }
    
    /**
     * 检查登录状态
     */
    private void checkLoginStatus() {
        tvLoading.setText("正在检查登录状态...");
        
        // 检查是否有活跃的会话
        boolean hasActiveSession = sessionManager.isSessionActive();
        
        if (hasActiveSession) {
            // 有活跃会话，直接跳转到主界面
            tvLoading.setText("正在恢复会话...");
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    navigateToMain();
                }
            }, 500);
        } else {
            // 无活跃会话，跳转到登录界面
            tvLoading.setText("正在跳转到登录界面...");
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    navigateToLogin();
                }
            }, 500);
        }
    }
    
    /**
     * 跳转到主界面
     */
    private void navigateToMain() {
        Log.i(TAG, "Navigating to MainActivity");
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
        finish();
    }
    
    /**
     * 跳转到登录界面
     */
    private void navigateToLogin() {
        Log.i(TAG, "Navigating to LoginActivity");
        Intent intent = new Intent(this, LoginActivity.class);
        startActivity(intent);
        finish();
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 清理Handler回调
        handler.removeCallbacksAndMessages(null);
    }
    
    @Override
    public void onBackPressed() {
        // 启动页面不允许返回
        // super.onBackPressed();
    }
}
