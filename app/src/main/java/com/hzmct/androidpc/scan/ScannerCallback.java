package com.hzmct.androidpc.scan;

import android.view.KeyEvent;

/**
 * 扫码器回调接口
 * 
 * 功能：
 * 1. 处理扫码结果
 * 2. 处理扫码器状态变化
 * 3. 处理扫码错误
 */
public interface ScannerCallback {
    
    /**
     * 扫码结果回调
     * @param result 扫码结果字符串
     */
    void onScanResult(String result);
    
    /**
     * 开始扫码回调
     */
    void onScanStart();
    
    /**
     * 扫码错误回调
     * @param error 错误信息
     */
    void onScanError(String error);
    
    /**
     * 扫码器连接状态回调
     * @param connected 是否已连接
     */
    void onScannerConnected(boolean connected);
    
    /**
     * 按键事件回调（可选）
     * @param event 按键事件
     */
    default void onKeyEvent(KeyEvent event) {
        // 默认空实现
    }
}