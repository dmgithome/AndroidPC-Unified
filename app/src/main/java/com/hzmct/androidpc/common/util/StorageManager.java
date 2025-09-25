package com.hzmct.androidpc.common.util;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import java.io.File;

/**
 * 存储管理工具类
 * 处理Android 11及以上版本的存储兼容性问题
 */
public class StorageManager {
    private static final String TAG = "StorageManager";
    private static final String APP_DIR = "AndroidPC";
    
    /**
     * 获取应用专属存储目录
     */
    public static File getAppStorageDir(Context context) {
        if (context == null) {
            return null;
        }
        
        File storageDir = null;
        
        // Android 11及以上使用应用专属外部存储
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // 优先使用外部存储的应用专属目录
            File externalDir = context.getExternalFilesDir(null);
            if (externalDir != null) {
                storageDir = new File(externalDir, APP_DIR);
            }
        } else {
            // Android 10及以下使用传统方式
            if (Environment.getExternalStorageState().equals(Environment.MEDIA_MOUNTED)) {
                storageDir = new File(Environment.getExternalStorageDirectory(), APP_DIR);
            }
        }
        
        // 如果外部存储不可用，使用内部存储
        if (storageDir == null) {
            storageDir = new File(context.getFilesDir(), APP_DIR);
        }
        
        // 创建目录
        if (!storageDir.exists()) {
            boolean created = storageDir.mkdirs();
            if (!created) {
                Log.e(TAG, "无法创建存储目录: " + storageDir.getAbsolutePath());
                return null;
            }
        }
        
        Log.d(TAG, "使用存储目录: " + storageDir.getAbsolutePath());
        return storageDir;
    }
    
    /**
     * 获取日志文件路径
     */
    public static File getLogFile(Context context) {
        File storageDir = getAppStorageDir(context);
        if (storageDir == null) {
            return null;
        }
        
        return new File(storageDir, "androidpc.log");
    }
    
    /**
     * 获取缓存目录
     */
    public static File getCacheDir(Context context) {
        if (context == null) {
            return null;
        }
        
        // 优先使用外部缓存目录
        File externalCacheDir = context.getExternalCacheDir();
        if (externalCacheDir != null) {
            File appCacheDir = new File(externalCacheDir, APP_DIR);
            if (!appCacheDir.exists()) {
                appCacheDir.mkdirs();
            }
            return appCacheDir;
        }
        
        // 使用内部缓存目录
        File internalCacheDir = new File(context.getCacheDir(), APP_DIR);
        if (!internalCacheDir.exists()) {
            internalCacheDir.mkdirs();
        }
        return internalCacheDir;
    }
    
    /**
     * 获取数据目录
     */
    public static File getDataDir(Context context) {
        if (context == null) {
            return null;
        }
        
        File storageDir = getAppStorageDir(context);
        if (storageDir == null) {
            return null;
        }
        
        File dataDir = new File(storageDir, "data");
        if (!dataDir.exists()) {
            dataDir.mkdirs();
        }
        return dataDir;
    }
    
    /**
     * 检查存储是否可用
     */
    public static boolean isStorageAvailable(Context context) {
        if (context == null) {
            return false;
        }
        
        // 检查外部存储状态
        if (Environment.getExternalStorageState().equals(Environment.MEDIA_MOUNTED)) {
            return true;
        }
        
        // 检查内部存储
        File internalDir = context.getFilesDir();
        return internalDir != null && internalDir.exists() && internalDir.canWrite();
    }
    
    /**
     * 检查是否有足够的存储空间
     */
    public static boolean hasEnoughSpace(Context context, long requiredBytes) {
        if (context == null) {
            return false;
        }
        
        File storageDir = getAppStorageDir(context);
        if (storageDir == null) {
            return false;
        }
        
        long freeSpace = storageDir.getFreeSpace();
        return freeSpace >= requiredBytes;
    }
    
    /**
     * 清理缓存
     */
    public static boolean clearCache(Context context) {
        if (context == null) {
            return false;
        }
        
        File cacheDir = getCacheDir(context);
        if (cacheDir == null || !cacheDir.exists()) {
            return false;
        }
        
        return deleteDirectory(cacheDir);
    }
    
    /**
     * 删除目录及其所有内容
     */
    private static boolean deleteDirectory(File directory) {
        if (directory == null || !directory.exists()) {
            return false;
        }
        
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    deleteDirectory(file);
                } else {
                    file.delete();
                }
            }
        }
        
        return directory.delete();
    }
    
    /**
     * 获取存储空间信息
     */
    public static StorageInfo getStorageInfo(Context context) {
        StorageInfo info = new StorageInfo();
        
        if (context == null) {
            return info;
        }
        
        File storageDir = getAppStorageDir(context);
        if (storageDir != null) {
            info.totalSpace = storageDir.getTotalSpace();
            info.freeSpace = storageDir.getFreeSpace();
            info.usableSpace = storageDir.getUsableSpace();
        }
        
        return info;
    }
    
    /**
     * 存储空间信息类
     */
    public static class StorageInfo {
        public long totalSpace = 0;
        public long freeSpace = 0;
        public long usableSpace = 0;
        
        public String getFormattedTotalSpace() {
            return formatFileSize(totalSpace);
        }
        
        public String getFormattedFreeSpace() {
            return formatFileSize(freeSpace);
        }
        
        public String getFormattedUsableSpace() {
            return formatFileSize(usableSpace);
        }
        
        private String formatFileSize(long bytes) {
            if (bytes <= 0) return "0 B";
            
            final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
            int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024));
            
            return String.format("%.1f %s", bytes / Math.pow(1024, digitGroups), units[digitGroups]);
        }
    }
}