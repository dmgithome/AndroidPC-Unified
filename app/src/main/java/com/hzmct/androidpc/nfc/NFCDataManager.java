package com.hzmct.androidpc.nfc;

import com.blankj.utilcode.util.LogUtils;

import java.util.Arrays;

/**
 * NFC数据管理器 - 负责数据解析和卡号提取
 */
public class NFCDataManager {
    private static final String TAG = "NFCDataManager";
    
    /**
     * 解析卡号 - 简化版本，固定提取UID并转为十进制
     * @param data 接收到的数据
     * @param length 数据长度
     * @return 十进制卡号字符串，如果解析失败返回null
     */
    public String parseCardNumber(byte[] data, int length) {
        if (data == null || length <= 0) {
            LogUtils.w(TAG, "数据为空");
            return null;
        }
        
        try {
            // 记录原始数据用于调试
            String hexData = bytesToHex(data, length);
            LogUtils.d(TAG, "解析数据: " + hexData);
            
            // 简化解析：固定提取第5-12字节（索引4-11，共8字节）作为UID
            String cardId = parseFixedPositionUID(data, length);
            if (cardId != null) {
                LogUtils.i(TAG, "固定位置解析成功: " + cardId);
                return cardId;
            }
            
            // 如果固定位置解析失败，尝试兼容模式
            String fallbackCardId = parseFallbackMode(data, length);
            if (fallbackCardId != null) {
                LogUtils.i(TAG, "兼容模式解析成功: " + fallbackCardId);
                return fallbackCardId;
            }
            
            LogUtils.w(TAG, "解析失败");
            return null;
            
        } catch (Exception e) {
            LogUtils.e(TAG, "解析卡号失败: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * 固定位置解析：提取第4-7字节（索引3-6）作为UID并转为十进制
     * 示例：02 09 10 AC BC B7 14 AA 03 -> 提取AC BC B7 14 -> 转为2898048788
     */
    private String parseFixedPositionUID(byte[] data, int length) {
        try {
            // 检查数据长度是否足够（至少7字节）
            if (length < 7) {
                LogUtils.w(TAG, "数据长度不足，需要至少7字节，当前: " + length);
                return null;
            }
            
            // 提取第4-7字节（索引3-6，共4个字节）：AC BC B7 14
            // 根据用户需求：从020910ACBCB714AA03提取ACBCB714
            byte[] uidBytes = new byte[4];
            System.arraycopy(data, 3, uidBytes, 0, 4);
            
            // 转换为十六进制字符串
            String hexUid = bytesToHex(uidBytes);
            LogUtils.d(TAG, "提取UID: " + hexUid);
            
            // 转换为十进制
            long decimalUid = hexToDecimal(hexUid);
            LogUtils.d(TAG, "十进制UID: " + decimalUid);
            
            return String.valueOf(decimalUid);
            
        } catch (Exception e) {
            LogUtils.e(TAG, "固定位置解析失败: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * 兼容模式：当固定位置解析失败时的备选方案
     */
    private String parseFallbackMode(byte[] data, int length) {
        try {
            // 尝试从数据中查找可能的UID（4-8字节的十六进制数据）
            String hexData = bytesToHex(data, length);
            
            // 移除所有空格
            hexData = hexData.replaceAll("\\s+", "");
            
            // 尝试不同长度的UID提取
            int[] uidLengths = {8, 7, 6, 4}; // 8字节、7字节、6字节、4字节
            
            for (int uidLength : uidLengths) {
                int hexLength = uidLength * 2; // 十六进制字符长度
                
                if (hexData.length() >= hexLength) {
                    // 尝试从不同位置提取
                    for (int startPos = 0; startPos <= hexData.length() - hexLength; startPos += 2) {
                        String possibleUid = hexData.substring(startPos, startPos + hexLength);
                        
                        // 验证是否为有效的十六进制
                        if (possibleUid.matches("^[0-9A-Fa-f]+$")) {
                            try {
                                long decimalUid = hexToDecimal(possibleUid);
                                LogUtils.d(TAG, "兼容模式提取UID: " + possibleUid + " -> " + decimalUid);
                                return String.valueOf(decimalUid);
                            } catch (Exception e) {
                                // 继续尝试下一个
                            }
                        }
                    }
                }
            }
            
            return null;
            
        } catch (Exception e) {
            LogUtils.e(TAG, "兼容模式解析失败: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * 十六进制字符串转十进制数字
     */
    private long hexToDecimal(String hexString) {
        if (hexString == null || hexString.isEmpty()) {
            return 0;
        }
        
        // 移除空格并转大写
        hexString = hexString.replaceAll("\\s+", "").toUpperCase();
        
        // 使用Long.parseLong进行转换
        return Long.parseLong(hexString, 16);
    }
    
    /**
     * 字节数组转十六进制字符串
     */
    private String bytesToHex(byte[] bytes) {
        return bytesToHex(bytes, bytes.length);
    }
    
    /**
     * 字节数组转十六进制字符串
     */
    private String bytesToHex(byte[] bytes, int length) {
        if (bytes == null || length <= 0) {
            return "";
        }
        
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length && i < bytes.length; i++) {
            sb.append(String.format("%02X", bytes[i]));
        }
        return sb.toString();
    }
    
    /**
     * 设置解析模式 (用于调试和优化)
     */
    public void setDebugMode(boolean debug) {
        if (debug) {
            LogUtils.getConfig().setLogSwitch(true);
            LogUtils.i(TAG, "调试模式已开启");
        }
    }
}