package com.hzmct.androidpc.scan;

import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

// 语音提示已移除

import java.util.ArrayList;
import java.util.List;

public class ScannerEventReceiver implements InputManager.InputDeviceListener {
    private static final String SCANNER_DEVICE_NAME = "Newland Auto-ID NLS-N1";
    private static final int SCANNER_DEVICE_ID = 1;
    
    private InputManager inputManager;
    private Handler mainHandler;
    private ScannerCallback callback;
    private StringBuilder scanBuffer;
    private boolean isScanning;
    private String currentDeviceId;
    
    public ScannerEventReceiver(InputManager inputManager, ScannerCallback callback) {
        this.inputManager = inputManager;
        this.callback = callback;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.scanBuffer = new StringBuilder();
        this.isScanning = false;
        this.currentDeviceId = "";
        
        inputManager.registerInputDeviceListener(this, mainHandler);
    }
    
    /**
     * 检查是否为支持的扫码器设备
     */
    private boolean isSupportedScanner(InputDevice device) {
        if (device == null || device.getName() == null) {
            return false;
        }
        return device.getName().contains(SCANNER_DEVICE_NAME);
    }
    
    public void onKeyEvent(KeyEvent event) {
        InputDevice device = event.getDevice();
        if (device == null || device.getName() == null || 
            !isSupportedScanner(device)) {
            return;
        }
        
        int keyCode = event.getKeyCode();
        int action = event.getAction();
        
        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                if (isScanning && scanBuffer.length() > 0) {
                    String result = scanBuffer.toString();
                    scanBuffer.setLength(0);
                    isScanning = false;
                    
                    mainHandler.post(() -> {
                        if (callback != null) {
                            callback.onScanResult(result);
                            
                            // 语音提示已移除
                        }
                    });
                }
            } else if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                char digit = (char) ('0' + (keyCode - KeyEvent.KEYCODE_0));
                scanBuffer.append(digit);
                if (!isScanning) {
                    isScanning = true;
                    mainHandler.post(() -> {
                        if (callback != null) {
                            callback.onScanStart();
                        }
                    });
                }
            } else if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
                char letter = (char) ('A' + (keyCode - KeyEvent.KEYCODE_A));
                scanBuffer.append(letter);
                if (!isScanning) {
                    isScanning = true;
                    mainHandler.post(() -> {
                        if (callback != null) {
                            callback.onScanStart();
                        }
                    });
                }
            } else if (keyCode == KeyEvent.KEYCODE_MINUS) {
                scanBuffer.append('-');
                if (!isScanning) {
                    isScanning = true;
                    mainHandler.post(() -> {
                        if (callback != null) {
                            callback.onScanStart();
                        }
                    });
                }
            }
        }
    }
    
    public List<InputDevice> getScannerDevices() {
        List<InputDevice> scannerDevices = new ArrayList<>();
        int[] deviceIds = InputDevice.getDeviceIds();
        
        for (int deviceId : deviceIds) {
            InputDevice device = InputDevice.getDevice(deviceId);
            if (device != null && device.getName() != null && 
                device.getName().contains(SCANNER_DEVICE_NAME)) {
                scannerDevices.add(device);
            }
        }
        
        return scannerDevices;
    }
    
    public boolean isScannerConnected() {
        return !getScannerDevices().isEmpty();
    }
    
    @Override
    public void onInputDeviceAdded(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        if (device != null && device.getName() != null && 
            device.getName().contains(SCANNER_DEVICE_NAME)) {
            currentDeviceId = String.valueOf(deviceId);
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onScannerConnected(true);
                    
                    // 语音提示已移除
                }
            });
        }
    }
    
    @Override
    public void onInputDeviceRemoved(int deviceId) {
        if (String.valueOf(deviceId).equals(currentDeviceId)) {
            currentDeviceId = "";
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onScannerConnected(false);
                    callback.onScanError("扫码器已断开连接");
                    
                    // 语音提示已移除
                }
            });
        }
    }
    
    @Override
    public void onInputDeviceChanged(int deviceId) {
    }
    
    public void release() {
        inputManager.unregisterInputDeviceListener(this);
        scanBuffer.setLength(0);
        isScanning = false;
    }
    
    /**
     * 获取当前扫码器设备信息
     */
    public String getCurrentScannerInfo() {
        List<InputDevice> devices = getScannerDevices();
        if (devices.isEmpty()) {
            return "未检测到扫码器设备";
        }
        
        StringBuilder info = new StringBuilder();
        info.append("=== 扫码器设备信息 ===\n");
        
        for (InputDevice device : devices) {
            info.append("设备名称: ").append(device.getName()).append("\n");
            info.append("设备ID: ").append(device.getId()).append("\n");
            info.append("产品ID: ").append(device.getProductId()).append("\n");
            info.append("供应商ID: ").append(device.getVendorId()).append("\n");
            info.append("设备类型: ").append(getDeviceTypeName(device)).append("\n");
            info.append("输入源: ").append(String.format("0x%08X", device.getSources())).append("\n");
            info.append("键盘类型: ").append(device.getKeyboardType()).append("\n");
            info.append("---\n");
        }
        
        return info.toString();
    }
    
    /**
     * 获取设备类型描述
     */
    private String getDeviceTypeName(InputDevice device) {
        StringBuilder typeName = new StringBuilder();
        
        if ((device.getSources() & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD) {
            typeName.append("键盘设备 ");
        }
        if ((device.getSources() & InputDevice.SOURCE_CLASS_POINTER) == InputDevice.SOURCE_CLASS_POINTER) {
            typeName.append("指针设备 ");
        }
        if ((device.getSources() & InputDevice.SOURCE_CLASS_TRACKBALL) == InputDevice.SOURCE_CLASS_TRACKBALL) {
            typeName.append("轨迹球设备 ");
        }
        
        return typeName.toString().trim();
    }
}
