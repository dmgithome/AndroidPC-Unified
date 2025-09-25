package com.hzmct.androidpc.scan;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.ArrayList;
import java.util.List;

/**
 * 扫码器视图模型
 * 
 * 功能：
 * 1. 管理扫码器状态
 * 2. 处理扫码历史记录
 * 3. 提供状态观察接口
 */
public class ScannerViewModel extends ViewModel {
    
    // 扫码器状态
    private final MutableLiveData<ScannerActivity.ScannerStatus> scannerStatus = new MutableLiveData<>();
    private final MutableLiveData<List<String>> scanHistory = new MutableLiveData<>();
    private final MutableLiveData<Integer> scanCount = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();
    
    // 最大历史记录数量
    private static final int MAX_HISTORY_SIZE = 100;
    
    public ScannerViewModel() {
        // 初始化状态
        scannerStatus.setValue(ScannerActivity.ScannerStatus.INITIALIZING);
        scanHistory.setValue(new ArrayList<>());
        scanCount.setValue(0);
        errorMessage.setValue("");
    }
    
    /**
     * 更新扫码器状态
     */
    public void updateScannerStatus(String message, ScannerActivity.ScannerStatus status) {
        scannerStatus.setValue(status);
    }
    
    /**
     * 添加扫码结果到历史记录
     */
    public void addScanResult(String result) {
        List<String> currentHistory = scanHistory.getValue();
        if (currentHistory == null) {
            currentHistory = new ArrayList<>();
        }
        
        // 添加到开头
        currentHistory.add(0, result);
        
        // 限制历史记录数量
        if (currentHistory.size() > MAX_HISTORY_SIZE) {
            currentHistory.remove(currentHistory.size() - 1);
        }
        
        scanHistory.setValue(currentHistory);
        
        // 更新计数
        Integer currentCount = scanCount.getValue();
        scanCount.setValue(currentCount != null ? currentCount + 1 : 1);
    }
    
    /**
     * 清除历史记录
     */
    public void clearHistory() {
        scanHistory.setValue(new ArrayList<>());
        scanCount.setValue(0);
    }
    
    /**
     * 设置错误消息
     */
    public void setErrorMessage(String message) {
        errorMessage.setValue(message);
    }
    
    /**
     * 清除错误消息
     */
    public void clearError() {
        errorMessage.setValue("");
    }
    
    // LiveData Getters
    public LiveData<ScannerActivity.ScannerStatus> getScannerStatus() {
        return scannerStatus;
    }
    
    public LiveData<List<String>> getScanHistory() {
        return scanHistory;
    }
    
    public LiveData<Integer> getScanCount() {
        return scanCount;
    }
    
    public LiveData<String> getErrorMessage() {
        return errorMessage;
    }
}