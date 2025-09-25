package com.hzmct.androidpc.scan;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;

// 语音提示已移除

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 扫码器管理器
 * 
 * 功能：
 * 1. 初始化和管理扫码器
 * 2. 处理按键事件
 * 3. 提供扫码器状态信息
 */
public class ScannerManager {
    private static final String TAG = "ScannerManager";
    private static final long MONITOR_INTERVAL = 5000; // 5秒监控一次
    
    private Context context;
    private InputManager inputManager;
    private ScannerEventReceiver eventReceiver;
    private Handler mainHandler;
    private ScheduledExecutorService monitorExecutor;
    private ScannerCallback callback;
    private boolean isInitialized;
    private boolean lastConnectionState;
    
    public ScannerManager(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.monitorExecutor = Executors.newSingleThreadScheduledExecutor();
        this.lastConnectionState = false;
    }
    
    /**
     * 初始化扫码器
     */
    public void initialize(ScannerCallback callback) {
        if (isInitialized) {
            return;
        }
        
        this.callback = callback;
        
        try {
            inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
            if (inputManager == null) {
                throw new IllegalStateException("无法获取InputManager服务");
            }
            
            eventReceiver = new ScannerEventReceiver(inputManager, callback);
            isInitialized = true;
            
            Log.d(TAG, "扫码器管理器初始化成功");
            
            // 启动状态监控
            startConnectionMonitoring();
            
            mainHandler.post(() -> {
                if (callback != null) {
                    boolean connected = isScannerConnected();
                    callback.onScannerConnected(connected);
                    lastConnectionState = connected;
                    
                    // 语音提示已移除
                }
            });
            
        } catch (Exception e) {
            Log.e(TAG, "扫码器管理器初始化失败", e);
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onScanError("初始化失败: " + e.getMessage());
                }
            });
        }
    }
    
    private void startConnectionMonitoring() {
        monitorExecutor.scheduleAtFixedRate(() -> {
            if (!isInitialized) {
                return;
            }
            
            boolean currentState = isScannerConnected();
            if (currentState != lastConnectionState) {
                lastConnectionState = currentState;
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onScannerConnected(currentState);
                        if (!currentState) {
                            callback.onScanError("扫码器连接已断开");
                        }
                        
                        // 语音提示已移除
                    }
                });
            }
        }, MONITOR_INTERVAL, MONITOR_INTERVAL, TimeUnit.MILLISECONDS);
    }
    
    /**
     * 处理按键事件
     */
    public void onKeyEvent(KeyEvent event) {
        if (!isInitialized || eventReceiver == null) {
            return;
        }
        
        try {
            eventReceiver.onKeyEvent(event);
        } catch (Exception e) {
            Log.e(TAG, "处理按键事件时发生错误", e);
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onScanError("按键事件处理失败: " + e.getMessage());
                }
            });
        }
    }
    
    public boolean isScannerConnected() {
        if (!isInitialized || eventReceiver == null) {
            return false;
        }
        return eventReceiver.isScannerConnected();
    }
    
    public List<android.view.InputDevice> getScannerDevices() {
        if (!isInitialized || eventReceiver == null) {
            return java.util.Collections.emptyList();
        }
        return eventReceiver.getScannerDevices();
    }
    
    /**
     * 重启扫码器
     */
    public void restart() {
        Log.d(TAG, "重新启动扫码器管理器");
        release();
        // 重新初始化线程池
        this.monitorExecutor = Executors.newSingleThreadScheduledExecutor();
        if (callback != null) {
            initialize(callback);
        }
    }
    
    /**
     * 获取扫码器设备信息
     */
    public String getScannerDeviceInfo() {
        if (!isInitialized || eventReceiver == null) {
            return "扫码器未初始化";
        }
        
        return eventReceiver.getCurrentScannerInfo();
    }
    
    /**
     * 检查是否已初始化
     */
    public boolean isInitialized() {
        return isInitialized;
    }
    
    /**
     * 释放资源
     */
    public void release() {
        // 关闭线程池
        if (monitorExecutor != null) {
            monitorExecutor.shutdownNow();
            monitorExecutor = null;
        }
        
        // 释放事件接收器
        if (eventReceiver != null) {
            eventReceiver.release();
            eventReceiver = null;
        }
        
        // 重置状态
        isInitialized = false;
        lastConnectionState = false;
        
        Log.d(TAG, "扫码器管理器已释放");
    }
}
