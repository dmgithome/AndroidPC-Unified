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
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.ui.BaseActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * 扫码器Fragment
 * 
 * 功能：
 * 1. 扫码器状态监控
 * 2. 扫码结果显示
 * 3. 扫码历史记录
 * 4. 扫码器控制
 */
public class ScannerFragment extends Fragment implements ScannerCallback {
    
    private static final String TAG = "ScannerFragment";
    
    // UI组件
    private TextInputEditText etScanResult;
    private MaterialButton btnCopy;
    private MaterialButton btnRestart;
    private MaterialButton btnDeviceInfo;
    private TextView tvScanCount;
    
    // 状态显示组件
    private TextView tvScannerStatus;
    private View vStatusIndicator;
    
    // 数据管理
    private ScannerManager scannerManager;
    private ScanHistoryAdapter historyAdapter;
    private Handler mainHandler;
    
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_scanner, container, false);
        
        initViews(view);
        initData();
        setupEventListeners();
        initScanner();
        
        return view;
    }
    
    /**
     * 初始化视图
     */
    private void initViews(View view) {
        // 输入框
        etScanResult = view.findViewById(R.id.et_scan_result);
        
        btnCopy = view.findViewById(R.id.btn_copy);
        btnRestart = view.findViewById(R.id.btn_restart);
        btnDeviceInfo = view.findViewById(R.id.btn_device_info);
        
        // 状态指示器
        tvScanCount = view.findViewById(R.id.tv_scan_count);
        tvScannerStatus = view.findViewById(R.id.tv_scanner_status);
        vStatusIndicator = view.findViewById(R.id.v_status_indicator);
        
        // 设置初始状态
        updateStatus("正在初始化扫码器...", Color.YELLOW);
        updateScanCount(0);
    }
    
    /**
     * 初始化数据
     */
    private void initData() {
        mainHandler = new Handler(Looper.getMainLooper());
        
        // 初始化历史记录适配器
        historyAdapter = new ScanHistoryAdapter(new ArrayList<>());
        // TODO: 设置RecyclerView适配器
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
    }
    
    /**
     * 初始化扫码器
     */
    private void initScanner() {
        try {
            // 创建扫码器管理器
            scannerManager = new ScannerManager(requireContext());
            
            // 初始化扫码器
            scannerManager.initialize(this);
            
            // 更新状态
            updateStatus("扫码器初始化中...", Color.YELLOW);
            
            // 显示初始化消息
            showMessage("正在初始化扫码器...");
            
        } catch (Exception e) {
            Log.e(TAG, "扫码器初始化失败", e);
            showError("初始化扫码器失败: " + e.getMessage());
            updateStatus("扫码器初始化失败", Color.RED);
        }
    }
    
    /**
     * 重启扫码器
     */
    private void restartScanner() {
        if (scannerManager != null) {
            scannerManager.restart();
            updateStatus("正在重启扫码器...", Color.YELLOW);
        }
    }
    
    /**
     * 复制到剪贴板
     */
    private void copyToClipboard() {
        String text = etScanResult.getText().toString();
        if (!text.isEmpty()) {
            ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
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
            
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("扫码器设备信息")
                .setMessage(deviceInfo)
                .setPositiveButton("确定", null)
                .show();
        }
    }
    
    /**
     * 更新状态显示
     */
    private void updateStatus(String message, int color) {
        if (tvScannerStatus != null) {
            tvScannerStatus.setText(message);
        }
        
        if (vStatusIndicator != null) {
            vStatusIndicator.setBackgroundColor(color);
        }
    }
    
    /**
     * 更新扫码计数
     */
    private void updateScanCount(int count) {
        if (tvScanCount != null) {
            tvScanCount.setText(String.format("扫码次数: %d", count));
        }
    }
    
    /**
     * 显示错误消息
     */
    private void showError(String message) {
        if (isAdded() && getActivity() != null) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
        }
    }
    
    /**
     * 显示消息
     */
    private void showMessage(String message) {
        if (isAdded() && getActivity() != null) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
        }
    }
    
    /**
     * 处理按键事件
     */
    public boolean handleKeyEvent(KeyEvent event) {
        // 将按键事件传递给扫码器管理器
        if (scannerManager != null && scannerManager.isInitialized()) {
            scannerManager.onKeyEvent(event);
            return true; // 消费事件，防止继续传递
        }
        return false;
    }
    
    // ScannerCallback 接口实现
    
    @Override
    public void onScanResult(String result) {
        mainHandler.post(() -> {
            // 检查Fragment状态，避免在Fragment销毁后执行UI操作
            if (!isAdded() || getActivity() == null) {
                return;
            }
            
            // 更新输入框
            etScanResult.setText(result);
            etScanResult.setSelection(result.length());
            
            // 更新状态
            updateStatus("扫码成功: " + result, Color.GREEN);
            
            // 显示成功消息
            showMessage("扫码成功");
        });
    }
    
    @Override
    public void onScanStart() {
        mainHandler.post(() -> {
            // 检查Fragment状态，避免在Fragment销毁后执行UI操作
            if (!isAdded() || getActivity() == null) {
                return;
            }
            
            updateStatus("正在扫码...", Color.BLUE);
        });
    }
    
    @Override
    public void onScanError(String error) {
        mainHandler.post(() -> {
            // 检查Fragment状态，避免在Fragment销毁后执行UI操作
            if (!isAdded() || getActivity() == null) {
                return;
            }
            
            showError("扫码错误: " + error);
            updateStatus("扫码错误", Color.RED);
        });
    }
    
    @Override
    public void onScannerConnected(boolean connected) {
        mainHandler.post(() -> {
            // 检查Fragment状态，避免在Fragment销毁后执行UI操作
            if (!isAdded() || getActivity() == null) {
                return;
            }
            
            if (connected) {
                updateStatus("扫码器已连接", Color.GREEN);
                showMessage("扫码器已连接，可以开始扫码");
            } else {
                updateStatus("扫码器未连接", Color.RED);
                showMessage("未检测到扫码器设备，请检查设备连接");
                
                // 即使没有扫码器设备，也允许用户查看界面和操作按钮
                btnCopy.setEnabled(false);
                btnRestart.setEnabled(true); // 允许尝试重新连接
            }
        });
    }
    
    @Override
    public void onResume() {
        super.onResume();
        
        // 检查扫码器连接状态
        if (scannerManager != null) {
            boolean connected = scannerManager.isScannerConnected();
            onScannerConnected(connected);
        }
    }
    
    @Override
    public void onDestroy() {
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
}
