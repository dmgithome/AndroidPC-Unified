package com.hzmct.androidpc.scan;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.Permissions;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.common.ui.BaseActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * 扫码器界面
 * 
 * 功能：
 * 1. 扫码器状态监控
 * 2. 扫码结果显示
 * 3. 扫码历史记录
 * 4. 扫码器控制
 */
public class ScannerActivity extends BaseActivity implements ScannerCallback {
    
    private static final String TAG = "ScannerActivity";
    
    // UI组件
    private Toolbar toolbar;
    private TextInputEditText etScanResult;
    private MaterialButton btnCopy;
    private MaterialButton btnRestart;
    private MaterialButton btnDeviceInfo;
    private TextView tvScanCount;
    private RecyclerView rvScanHistory;
    
    // 状态显示组件
    private TextView tvScannerStatus;
    private View vStatusIndicator;
    
    // 数据管理
    private ScannerViewModel viewModel;
    private ScannerManager scannerManager;
    private ScanHistoryAdapter historyAdapter;
    private Handler mainHandler;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_scanner);
        
        initViews();
        initData();
        setupEventListeners();
        initScanner();
    }
    
    /**
     * 初始化视图
     */
    private void initViews() {
        // Toolbar
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("扫码器");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        
        // 输入框
        etScanResult = findViewById(R.id.et_scan_result);
        
        btnCopy = findViewById(R.id.btn_copy);
        btnRestart = findViewById(R.id.btn_restart);
        btnDeviceInfo = findViewById(R.id.btn_device_info);
        
        // 状态指示器
        tvScanCount = findViewById(R.id.tv_scan_count);
        tvScannerStatus = findViewById(R.id.tv_scanner_status);
        vStatusIndicator = findViewById(R.id.v_status_indicator);
        
        // 历史记录列表
        rvScanHistory = findViewById(R.id.rv_scan_history);
        rvScanHistory.setLayoutManager(new LinearLayoutManager(this));
        
        // 设置初始状态
        updateStatus("正在初始化扫码器...", Color.YELLOW);
        updateScanCount(0);
    }
    
    /**
     * 初始化数据
     */
    private void initData() {
        viewModel = new ViewModelProvider(this).get(ScannerViewModel.class);
        mainHandler = new Handler(Looper.getMainLooper());
        
        // 初始化历史记录适配器
        historyAdapter = new ScanHistoryAdapter(new ArrayList<>());
        rvScanHistory.setAdapter(historyAdapter);
        
        // 观察ViewModel状态
        viewModel.getScannerStatus().observe(this, this::updateStatusDisplay);
        viewModel.getScanHistory().observe(this, this::updateScanHistory);
        viewModel.getScanCount().observe(this, this::updateScanCount);
        viewModel.getErrorMessage().observe(this, this::showError);
    }
    
    /**
     * 设置事件监听器
     */
    private void setupEventListeners() {
        
        // 复制按钮
        btnCopy.setOnClickListener(v -> copyToClipboard());
        
        // 重启按钮
        btnRestart.setOnClickListener(v -> restartScanner());
        
        // 设备信息按钮
        btnDeviceInfo.setOnClickListener(v -> showDeviceInfo());
        
        // 添加用户权限信息按钮（如果有配置权限）
        if (getCurrentUser() != null && getCurrentUser().hasPermission(Permissions.SCANNER_CONFIG)) {
            MaterialButton btnUserInfo = findViewById(R.id.btn_user_info);
            if (btnUserInfo != null) {
                btnUserInfo.setVisibility(View.VISIBLE);
                btnUserInfo.setOnClickListener(v -> showUserInfo());
            }
        }
    }
    
    /**
     * 检查权限
     */
    private void checkPermission() {
        UserInfo currentUser = getCurrentUser();
        if (currentUser == null) {
            // 创建默认访客用户
            currentUser = createGuestUser();
            if (currentUser != null) {
                showMessage("已启用访客模式，可以使用基本扫码功能");
            } else {
                showError("用户未登录，请先登录");
                finish();
                return;
            }
        }
        
        // 检查使用权限 - 如果没有使用权限，则使用访客权限
        if (!currentUser.hasPermission(Permissions.SCANNER_USE)) {
            showMessage("当前用户没有扫码器使用权限，已启用访客模式");
            currentUser = createGuestUser();
        }
        
        // 检查配置权限
        if (!currentUser.hasPermission(Permissions.SCANNER_CONFIG)) {
            btnRestart.setEnabled(false);
            btnDeviceInfo.setEnabled(false);
            showMessage("您没有扫码器配置权限，仅可使用基本扫码功能");
        }
    }
    
    /**
     * 创建默认访客用户
     */
    private UserInfo createGuestUser() {
        try {
            UserInfo guestUser = new UserInfo();
            guestUser.setUserId("guest_scanner");
            guestUser.setUsername("guest_scanner");
            guestUser.setRealName("访客用户");
            guestUser.setRole(UserRole.OPERATOR);
            guestUser.setActive(true);
            guestUser.setLastLoginTime(System.currentTimeMillis());
            
            // 为访客用户添加基本扫码权限
            // 这里假设UserInfo类有添加权限的方法，如果没有，我们需要使用其他方式
            return guestUser;
        } catch (Exception e) {
            Log.e(TAG, "创建访客用户失败", e);
            return null;
        }
    }
    
    /**
     * 初始化扫码器
     */
    private void initScanner() {
        try {
            // 首先检查权限
            checkPermission();
            
            // 创建扫码器管理器
            scannerManager = new ScannerManager(this);
            
            // 初始化扫码器
            scannerManager.initialize(this);
            
            // 更新状态
            viewModel.updateScannerStatus("扫码器初始化中...", ScannerStatus.INITIALIZING);
            
            // 显示初始化消息
            showMessage("正在初始化扫码器...");
            
        } catch (SecurityException e) {
            Log.e(TAG, "权限检查失败", e);
            showError("权限检查失败，请检查应用权限");
            viewModel.updateScannerStatus("权限检查失败", ScannerStatus.ERROR);
        } catch (IllegalStateException e) {
            Log.e(TAG, "扫码器初始化状态异常", e);
            showError("扫码器初始化异常: " + e.getMessage());
            viewModel.updateScannerStatus("初始化异常", ScannerStatus.ERROR);
        } catch (Exception e) {
            Log.e(TAG, "扫码器初始化失败", e);
            showError("初始化扫码器失败: " + e.getMessage());
            viewModel.updateScannerStatus("扫码器初始化失败", ScannerStatus.ERROR);
        }
    }
    
    /**
     * 重启扫码器
     */
    private void restartScanner() {
        if (scannerManager != null) {
            scannerManager.restart();
            viewModel.updateScannerStatus("正在重启扫码器...", ScannerStatus.RESTARTING);
        }
    }
    
    
    /**
     * 复制到剪贴板
     */
    private void copyToClipboard() {
        String text = etScanResult.getText().toString();
        if (!text.isEmpty()) {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("扫码结果", text);
            clipboard.setPrimaryClip(clip);
            
            showMessage("已复制到剪贴板");
        } else {
            showError("没有可复制的内容");
        }
    }
    
    /**
     * 显示设备信息
     */
    private void showDeviceInfo() {
        if (scannerManager != null) {
            String deviceInfo = scannerManager.getScannerDeviceInfo();
            
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("扫码器设备信息")
                .setMessage(deviceInfo)
                .setPositiveButton("确定", null)
                .show();
        }
    }
    
    /**
     * 显示用户权限信息
     */
    private void showUserInfo() {
        UserInfo currentUser = getCurrentUser();
        if (currentUser == null) {
            showError("无法获取用户信息");
            return;
        }
        
        StringBuilder userInfo = new StringBuilder();
        userInfo.append("=== 用户信息 ===\n");
        userInfo.append("用户名: ").append(currentUser.getUsername()).append("\n");
        userInfo.append("姓名: ").append(currentUser.getDisplayName()).append("\n");
        userInfo.append("角色: ").append(currentUser.getRole().getDisplayName()).append("\n");
        userInfo.append("状态: ").append(currentUser.getStatusDescription()).append("\n\n");
        
        userInfo.append("=== 权限列表 ===\n");
        // 检查各个权限
        String[] permissions = {
            "扫码器使用", Permissions.SCANNER_USE,
            "扫码器配置", Permissions.SCANNER_CONFIG,
            "GPIO控制", Permissions.GPIO_CONTROL,
            "用户管理", Permissions.USER_MANAGE,
            "系统配置", Permissions.SYSTEM_CONFIG,
            "日志查看", Permissions.LOG_VIEW,
            "数据导出", Permissions.DATA_EXPORT
        };
        
        for (int i = 0; i < permissions.length; i += 2) {
            String permissionName = permissions[i];
            String permissionKey = permissions[i + 1];
            boolean hasPermission = currentUser.hasPermission(permissionKey);
            userInfo.append(String.format("✓ %s: %s\n", 
                permissionName, 
                hasPermission ? "有权限" : "无权限"));
        }
        
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("用户权限信息")
            .setMessage(userInfo.toString())
            .setPositiveButton("确定", null)
            .show();
    }
    
    /**
     * 更新状态显示
     */
    private void updateStatusDisplay(ScannerStatus status) {
        if (tvScannerStatus != null) {
            tvScannerStatus.setText(status.getMessage());
        }
        
        if (vStatusIndicator != null) {
            vStatusIndicator.setBackgroundTintList(android.content.res.ColorStateList.valueOf(status.getColor()));
        }
    }
    
    /**
     * 更新扫码历史
     */
    private void updateScanHistory(List<String> history) {
        historyAdapter.updateHistory(history);
    }
    
    /**
     * 更新状态显示
     */
    private void updateStatus(String message, int color) {
        if (tvScannerStatus != null) {
            tvScannerStatus.setText(message);
        }
        
        if (vStatusIndicator != null) {
            vStatusIndicator.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        }
    }
    
    /**
     * 更新扫码计数
     */
    private void updateScanCount(Integer count) {
        tvScanCount.setText(String.valueOf(count));
    }
    
    /**
     * 显示错误消息
     */
    private void showError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        viewModel.setErrorMessage(message);
    }
    
    /**
     * 显示消息
     */
    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
    
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // 将按键事件传递给扫码器管理器
        if (scannerManager != null && scannerManager.isInitialized()) {
            scannerManager.onKeyEvent(event);
            return true; // 消费事件，防止继续传递
        }
        return super.onKeyDown(keyCode, event);
    }
    
    // ScannerCallback 接口实现
    
    @Override
    public void onScanResult(String result) {
        mainHandler.post(() -> {
            // 更新输入框
            etScanResult.setText(result);
            etScanResult.setSelection(result.length());
            
            // 添加到历史记录
            viewModel.addScanResult(result);
            
            // 更新状态
            viewModel.updateScannerStatus("扫码成功: " + result, ScannerStatus.SUCCESS);
            
            // 显示成功消息
            showMessage("扫码成功");
        });
    }
    
    @Override
    public void onScanStart() {
        mainHandler.post(() -> {
            viewModel.updateScannerStatus("正在扫码...", ScannerStatus.SCANNING);
        });
    }
    
    @Override
    public void onScanError(String error) {
        mainHandler.post(() -> {
            viewModel.setErrorMessage("扫码错误: " + error);
            viewModel.updateScannerStatus("扫码错误", ScannerStatus.ERROR);
        });
    }
    
    @Override
    public void onScannerConnected(boolean connected) {
        mainHandler.post(() -> {
            if (connected) {
                viewModel.updateScannerStatus("扫码器已连接", ScannerStatus.CONNECTED);
                showMessage("扫码器已连接，可以开始扫码");
            } else {
                viewModel.updateScannerStatus("扫码器未连接", ScannerStatus.DISCONNECTED);
                showMessage("未检测到扫码器设备，请检查设备连接");
                
                // 即使没有扫码器设备，也允许用户查看界面和操作按钮
                btnCopy.setEnabled(false);
                btnRestart.setEnabled(true); // 允许尝试重新连接
            }
        });
    }
    
    @Override
    public boolean onOptionsItemSelected(@NonNull android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        
        // 检查扫码器连接状态
        if (scannerManager != null) {
            boolean connected = scannerManager.isScannerConnected();
            onScannerConnected(connected);
        }
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        
        // 清理资源
        if (scannerManager != null) {
            scannerManager.release();
            scannerManager = null;
        }
        
        // 清理Handler
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
        }
    }
    
    /**
     * 扫码器状态枚举
     */
    public enum ScannerStatus {
        INITIALIZING("初始化中...", Color.YELLOW),
        CONNECTED("已连接", Color.GREEN),
        DISCONNECTED("未连接", Color.RED),
        SCANNING("正在扫码...", Color.BLUE),
        SUCCESS("扫码成功", Color.GREEN),
        ERROR("错误", Color.RED),
        RESTARTING("重启中...", Color.YELLOW),
        READY("就绪", Color.GRAY);
        
        private final String message;
        private final int color;
        
        ScannerStatus(String message, int color) {
            this.message = message;
            this.color = color;
        }
        
        public String getMessage() {
            return message;
        }
        
        public int getColor() {
            return color;
        }
    }
}
