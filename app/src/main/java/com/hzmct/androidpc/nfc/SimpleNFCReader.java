package com.hzmct.androidpc.nfc;

import android_serialport_api.Device;
import android_serialport_api.SerialPortManager;
import com.blankj.utilcode.util.LogUtils;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 简化版NFC读取器 - 专注于卡号接收和解析
 */
public class SimpleNFCReader {
    private static final String TAG = "SimpleNFCReader";
    private static final String NFC_PORT = "/dev/ttyS8";
    private static final int NFC_BAUDRATE = 9600;
    
    private SerialPortManager serialPortManager;
    private NFCDataManager dataManager;
    private OnCardReceivedListener listener;
    private boolean isOpen = false;
    private java.util.concurrent.ScheduledExecutorService executor;
    private ScheduledFuture receiveFuture;
    private byte[] buffer = new byte[256];
    
    /**
     * 卡号接收回调接口
     */
    public interface OnCardReceivedListener {
        void onCardReceived(String cardId);
        void onError(String error);
        void onStatusChanged(boolean isOpened);
    }
    
    public SimpleNFCReader() {
        dataManager = new NFCDataManager();
    }
    
    /**
     * 打开NFC串口
     */
    public boolean open() {
        if (isOpen) {
            return true;
        }
        
        try {
            // 检查设备是否存在
            LogUtils.i(TAG, "检查NFC设备: " + NFC_PORT);
            if (!checkDeviceExists(NFC_PORT)) {
                String error = "NFC设备不存在: " + NFC_PORT;
                LogUtils.e(TAG, error);
                notifyError(error);
                return false;
            }
            LogUtils.i(TAG, "NFC设备存在，尝试打开串口");
            
            // 创建设备配置
            Device device = new Device();
            device.path = NFC_PORT;
            device.speed = NFC_BAUDRATE;
            device.dataBits = 8;
            device.stopBits = 1;
            device.parity = 'N'; // 无校验
            device.block = false;
            
            LogUtils.i(TAG, "设备配置: path=" + device.path + ", speed=" + device.speed + ", dataBits=" + device.dataBits + ", stopBits=" + device.stopBits + ", parity=" + device.parity);
            
            // 打开串口
            LogUtils.i(TAG, "正在创建SerialPortManager...");
            serialPortManager = new SerialPortManager(device);
            isOpen = true;
            
            // 开始数据接收
            LogUtils.i(TAG, "启动数据接收...");
            startDataReceiving();
            
            LogUtils.i(TAG, "NFC串口打开成功: " + NFC_PORT);
            notifyStatusChanged(true);
            return true;
            
        } catch (Exception e) {
            String error = "打开NFC串口失败: " + e.getMessage();
            LogUtils.e(TAG, error);
            notifyError(error);
            return false;
        }
    }
    
    /**
     * 关闭NFC串口
     */
    public void close() {
        if (!isOpen) {
            return;
        }
        
        try {
            // 停止数据接收
            stopDataReceiving();
            
            // 关闭串口
            if (serialPortManager != null) {
                serialPortManager.closeSerialPort();
                serialPortManager = null;
            }
            
            isOpen = false;
            LogUtils.i(TAG, "NFC串口已关闭");
            notifyStatusChanged(false);
            
        } catch (Exception e) {
            String error = "关闭NFC串口时出错: " + e.getMessage();
            LogUtils.e(TAG, error);
            notifyError(error);
        }
    }
    
    /**
     * 查询串口状态
     */
    public boolean isOpened() {
        return isOpen;
    }
    
    /**
     * 设置卡号接收监听器
     */
    public void setOnCardReceivedListener(OnCardReceivedListener listener) {
        this.listener = listener;
    }
    
    /**
     * 开始数据接收
     */
    private void startDataReceiving() {
        if (receiveFuture != null) {
            try { receiveFuture.cancel(true); } catch (Throwable ignore) {}
        }
        if (executor == null || executor.isShutdown()) {
            executor = Executors.newSingleThreadScheduledExecutor();
        }
        receiveFuture = executor.scheduleAtFixedRate(() -> receiveData(), 0, 100, TimeUnit.MILLISECONDS);
        LogUtils.i(TAG, "开始数据接收");
    }
    
    /**
     * 停止数据接收
     */
    private void stopDataReceiving() {
        if (receiveFuture != null) {
            try { receiveFuture.cancel(true); } catch (Throwable ignore) {}
            receiveFuture = null;
        }
        if (executor != null) {
            try { executor.shutdownNow(); } catch (Throwable ignore) {}
            executor = null;
        }
        LogUtils.i(TAG, "停止数据接收");
    }
    
    /**
     * 接收数据
     */
    private void receiveData() {
        if (!isOpen || serialPortManager == null) {
            return;
        }
        
        try {
            serialPortManager.readPacket(buffer, new SerialPortManager.OnPacketListener() {
                @Override
                public void onReceive(byte[] recvBytes, int length) {
                    if (length > 0) {
                        // 记录原始数据用于调试
                        String hexData = bytesToHexString(recvBytes, length);
                        LogUtils.i(TAG, "收到数据: " + hexData);
                        
                        // 解析卡号
                        String cardId = dataManager.parseCardNumber(recvBytes, length);
                        if (cardId != null && !cardId.isEmpty()) {
                            LogUtils.i(TAG, "解析到卡号: " + cardId);
                            notifyCardReceived(cardId);
                        }
                    }
                }
            });
        } catch (Exception e) {
            String error = "接收数据失败: " + e.getMessage();
            LogUtils.e(TAG, error);
            notifyError(error);
        }
    }
    
    /**
     * 检查设备是否存在
     */
    private boolean checkDeviceExists(String devicePath) {
        try {
            java.io.File device = new java.io.File(devicePath);
            return device.exists() && device.canRead() && device.canWrite();
        } catch (Exception e) {
            LogUtils.e(TAG, "检查设备失败: " + e.getMessage());
            return false;
        }
    }
    
    /**
     * 字节数组转十六进制字符串
     */
    private String bytesToHexString(byte[] src, int size) {
        String ret = "";
        if (src == null || size <= 0) {
            return ret;
        }
        for (int i = 0; i < size; i++) {
            String hex = Integer.toHexString(src[i] & 0xFF);
            if (hex.length() < 2) {
                hex = "0" + hex;
            }
            ret += hex + " ";
        }
        return ret.toUpperCase().trim();
    }
    
    /**
     * 通知卡号接收
     */
    private void notifyCardReceived(String cardId) {
        if (listener != null) {
            listener.onCardReceived(cardId);
        }
    }
    
    /**
     * 通知错误
     */
    private void notifyError(String error) {
        if (listener != null) {
            listener.onError(error);
        }
    }
    
    /**
     * 通知状态变化
     */
    private void notifyStatusChanged(boolean isOpened) {
        if (listener != null) {
            listener.onStatusChanged(isOpened);
        }
    }
    
    // finalize() 已弃用，不再依赖 GC 清理；资源在 close() 与 stopDataReceiving() 明确释放
}
