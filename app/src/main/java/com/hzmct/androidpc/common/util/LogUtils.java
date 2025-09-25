package com.hzmct.androidpc.common.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 日志工具类
 */
public class LogUtils {
    private static final String TAG = "LogUtils";
    private static final String LOG_DIR = "AndroidPC";
    private static final String LOG_FILE_NAME = "androidpc.log";
    private static final int MAX_LOG_SIZE = 10 * 1024 * 1024; // 10MB
    
    // 日志级别
    public static final int V = Log.VERBOSE;
    public static final int D = Log.DEBUG;
    public static final int I = Log.INFO;
    public static final int W = Log.WARN;
    public static final int E = Log.ERROR;
    
    private static int mLogLevel = Log.VERBOSE;
    private static boolean mLogToFile = false;
    private static File mLogFile;
    private static ExecutorService mExecutorService;
    private static Context mContext;
    
    static {
        mExecutorService = Executors.newSingleThreadExecutor();
    }
    
    /**
     * 初始化LogUtils
     */
    public static void init(Context context) {
        mContext = context.getApplicationContext();
        // 默认启用文件日志
        enableFileLog(true);
    }
    
    /**
     * 设置日志级别
     */
    public static void setLogLevel(int level) {
        mLogLevel = level;
    }
    
    /**
     * 设置日志过滤器
     */
    public static void setLogFilter(int level) {
        setLogLevel(level);
    }
    
    /**
     * 启用文件日志
     */
    public static void enableFileLog(boolean enable) {
        mLogToFile = enable;
        if (enable) {
            initLogFile();
        }
    }
    
    /**
     * 初始化日志文件
     */
    private static void initLogFile() {
        if (mContext == null) {
            Log.w(TAG, "Context未初始化，无法创建日志文件");
            return;
        }
        
        // 检查存储权限
        if (!hasStoragePermission()) {
            Log.w(TAG, "没有存储权限，无法创建日志文件");
            return;
        }
        
        // 检查存储是否可用
        if (!StorageManager.isStorageAvailable(mContext)) {
            Log.w(TAG, "存储不可用，无法创建日志文件");
            return;
        }
        
        // 使用StorageManager获取日志文件
        mLogFile = StorageManager.getLogFile(mContext);
        if (mLogFile == null) {
            Log.e(TAG, "无法获取日志文件路径");
            return;
        }
        
        // 检查文件大小，超过限制则删除
        if (mLogFile.exists() && mLogFile.length() > MAX_LOG_SIZE) {
            boolean deleted = mLogFile.delete();
            if (!deleted) {
                Log.e(TAG, "无法删除过大的日志文件");
            }
        }
        
        Log.d(TAG, "日志文件路径: " + mLogFile.getAbsolutePath());
    }
    
    /**
     * Verbose日志
     */
    public static void v(String tag, String msg) {
        if (mLogLevel <= V) {
            Log.v(tag, msg);
            writeToFile("V", tag, msg);
        }
    }
    
    /**
     * Verbose日志
     */
    public static void v(String tag, String msg, Throwable tr) {
        if (mLogLevel <= V) {
            Log.v(tag, msg, tr);
            writeToFile("V", tag, msg + "\n" + Log.getStackTraceString(tr));
        }
    }
    
    /**
     * Debug日志
     */
    public static void d(String tag, String msg) {
        if (mLogLevel <= D) {
            Log.d(tag, msg);
            writeToFile("D", tag, msg);
        }
    }
    
    /**
     * Debug日志
     */
    public static void d(String tag, String msg, Throwable tr) {
        if (mLogLevel <= D) {
            Log.d(tag, msg, tr);
            writeToFile("D", tag, msg + "\n" + Log.getStackTraceString(tr));
        }
    }
    
    /**
     * Info日志
     */
    public static void i(String tag, String msg) {
        if (mLogLevel <= I) {
            Log.i(tag, msg);
            writeToFile("I", tag, msg);
        }
    }
    
    /**
     * Info日志
     */
    public static void i(String tag, String msg, Throwable tr) {
        if (mLogLevel <= I) {
            Log.i(tag, msg, tr);
            writeToFile("I", tag, msg + "\n" + Log.getStackTraceString(tr));
        }
    }
    
    /**
     * Warn日志
     */
    public static void w(String tag, String msg) {
        if (mLogLevel <= W) {
            Log.w(tag, msg);
            writeToFile("W", tag, msg);
        }
    }
    
    /**
     * Warn日志
     */
    public static void w(String tag, String msg, Throwable tr) {
        if (mLogLevel <= W) {
            Log.w(tag, msg, tr);
            writeToFile("W", tag, msg + "\n" + Log.getStackTraceString(tr));
        }
    }
    
    /**
     * Warn日志
     */
    public static void w(String tag, Throwable tr) {
        if (mLogLevel <= W) {
            Log.w(tag, tr);
            writeToFile("W", tag, Log.getStackTraceString(tr));
        }
    }
    
    /**
     * Error日志
     */
    public static void e(String tag, String msg) {
        if (mLogLevel <= E) {
            Log.e(tag, msg);
            writeToFile("E", tag, msg);
        }
    }
    
    /**
     * Error日志
     */
    public static void e(String tag, String msg, Throwable tr) {
        if (mLogLevel <= E) {
            Log.e(tag, msg, tr);
            writeToFile("E", tag, msg + "\n" + Log.getStackTraceString(tr));
        }
    }
    
    /**
     * 文件日志
     */
    public static void file(String tag, String msg) {
        file(tag, msg, null);
    }
    
    /**
     * 文件日志
     */
    public static void file(String tag, String msg, Throwable tr) {
        writeToFile("F", tag, msg + (tr != null ? "\n" + Log.getStackTraceString(tr) : ""));
    }
    
    /**
     * JSON格式日志
     */
    public static void json(String tag, String json) {
        if (TextUtils.isEmpty(json)) {
            d(tag, "Empty JSON");
            return;
        }
        
        try {
            json = json.trim();
            if (json.startsWith("{")) {
                d(tag, "JSON Object:\n" + formatJson(json));
            } else if (json.startsWith("[")) {
                d(tag, "JSON Array:\n" + formatJson(json));
            } else {
                d(tag, "JSON: " + json);
            }
        } catch (Exception e) {
            e(tag, "Invalid JSON: " + json, e);
        }
    }
    
    /**
     * 格式化JSON字符串
     */
    private static String formatJson(String json) {
        int indent = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            switch (c) {
                case '{':
                case '[':
                    sb.append(c).append('\n').append(getIndentString(++indent));
                    break;
                case '}':
                case ']':
                    sb.append('\n').append(getIndentString(--indent)).append(c);
                    break;
                case ',':
                    sb.append(c).append('\n').append(getIndentString(indent));
                    break;
                default:
                    sb.append(c);
                    break;
            }
        }
        return sb.toString();
    }
    
    /**
     * 获取缩进字符串
     */
    private static String getIndentString(int indent) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < indent; i++) {
            sb.append("  ");
        }
        return sb.toString();
    }
    
    /**
     * 写入日志到文件
     */
    private static void writeToFile(final String level, final String tag, final String msg) {
        if (!mLogToFile || mLogFile == null) {
            return;
        }
        
        mExecutorService.execute(new Runnable() {
            @Override
            public void run() {
                FileWriter writer = null;
                try {
                    // 再次检查权限和文件状态
                    if (!hasStoragePermission()) {
                        Log.w(TAG, "没有存储权限，跳过文件写入");
                        return;
                    }
                    
                    if (!mLogFile.exists()) {
                        Log.w(TAG, "日志文件不存在，尝试重新初始化");
                        initLogFile();
                        if (mLogFile == null || !mLogFile.exists()) {
                            return;
                        }
                    }
                    
                    String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
                            .format(new Date());
                    String logMessage = String.format("%s %s/%s: %s\n", timestamp, level, tag, msg);
                    
                    writer = new FileWriter(mLogFile, true);
                    writer.append(logMessage);
                    writer.flush();
                    
                } catch (IOException e) {
                    Log.e(TAG, "写入日志文件失败: " + e.getMessage(), e);
                    // 尝试重新初始化日志文件
                    if (e.getMessage() != null && e.getMessage().contains("No such file or directory")) {
                        Log.w(TAG, "日志文件不存在，尝试重新创建");
                        initLogFile();
                    }
                } catch (Exception e) {
                    Log.e(TAG, "写入日志文件时发生未知错误: " + e.getMessage(), e);
                } finally {
                    if (writer != null) {
                        try {
                            writer.close();
                        } catch (IOException e) {
                            Log.e(TAG, "关闭文件写入流失败", e);
                        }
                    }
                }
            }
        });
    }
    
    /**
     * 获取异常堆栈字符串
     */
    public static String getStackTraceString(Throwable tr) {
        if (tr == null) {
            return "";
        }
        
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        tr.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }
    
    /**
     * 刷新日志缓冲区
     */
    public static void flush() {
        if (mExecutorService != null) {
            mExecutorService.shutdown();
            mExecutorService = Executors.newSingleThreadExecutor();
        }
    }
    
    /**
     * 关闭日志系统
     */
    public static void close() {
        if (mExecutorService != null) {
            mExecutorService.shutdown();
            mExecutorService = null;
        }
    }
    
    /**
     * 获取日志文件路径
     */
    public static String getLogFilePath() {
        if (mLogFile != null && mLogFile.exists()) {
            return mLogFile.getAbsolutePath();
        }
        return null;
    }
    
    /**
     * 删除日志文件
     */
    public static void deleteLogFile() {
        if (mLogFile != null && mLogFile.exists()) {
            mLogFile.delete();
        }
    }
    
    /**
     * 检查是否有存储权限
     */
    private static boolean hasStoragePermission() {
        if (mContext == null) return false;
        // Android 10+ 使用应用专属目录，无需传统存储权限
        if (Build.VERSION.SDK_INT >= 29) {
            return true;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        boolean hasReadPermission = ContextCompat.checkSelfPermission(mContext, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        boolean hasWritePermission = ContextCompat.checkSelfPermission(mContext, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        return hasReadPermission && hasWritePermission;
    }
    
    /**
     * 重新初始化日志文件（权限变化后调用）
     */
    public static void reinitLogFile() {
        if (mLogToFile) {
            initLogFile();
        }
    }
    
    /**
     * 设置上下文
     */
    public static void setContext(Context context) {
        if (mContext == null && context != null) {
            mContext = context.getApplicationContext();
            // 如果之前已经启用文件日志，重新初始化
            if (mLogToFile) {
                initLogFile();
            }
        }
    }
    
    /**
     * 获取日志文件大小
     */
    public static long getLogFileSize() {
        if (mLogFile != null && mLogFile.exists()) {
            return mLogFile.length();
        }
        return 0;
    }
}
