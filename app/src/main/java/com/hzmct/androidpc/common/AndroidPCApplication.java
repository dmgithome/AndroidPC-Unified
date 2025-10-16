package com.hzmct.androidpc.common;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import com.hzmct.androidpc.common.log.AppLog;

import com.hzmct.androidpc.common.util.LogUtils;
import com.hzmct.androidpc.common.util.SecurePrefs;
import com.hzmct.androidpc.common.util.Utils;
import com.hzmct.androidpc.nfc.NFCLoginManager;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;


/**
 * AndroidPC应用程序入口类
 * 
 * 功能：
 * 1. 初始化全局配置
 * 2. 管理应用生命周期
 * 3. 提供全局上下文
 * 4. 初始化工具库
 */
public class AndroidPCApplication extends Application {
    
    private static final String TAG = "AndroidPCApplication";
    private static AndroidPCApplication instance;
    
    private NFCLoginManager nfcLoginManager;
    private SimpleMqttClientManager mqttClientManager;
    
    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;

        // Debug构建：开启StrictMode，尽早暴露主线程I/O与内存泄漏问题
        try {
            if (com.hzmct.androidpc.BuildConfig.DEBUG) {
                android.os.StrictMode.setThreadPolicy(
                        new android.os.StrictMode.ThreadPolicy.Builder()
                                .detectAll()
                                .penaltyLog()
                                .build()
                );
                android.os.StrictMode.setVmPolicy(
                        new android.os.StrictMode.VmPolicy.Builder()
                                .detectLeakedClosableObjects()
                                .detectActivityLeaks()
                                .penaltyLog()
                                .build()
                );
                AppLog.i(TAG, "StrictMode enabled for debug build");
            }
        } catch (Throwable t) {
            AppLog.w(TAG, "Enable StrictMode failed", t);
        }

        // 初始化工具库
        initializeUtils();
        
        // 初始化日志系统
        initializeLogging();
        
        // 语音系统已移除
        
        // 初始化全局配置
        initializeGlobalConfig();
        
        // 初始化NFC登录服务
        initializeNFCService();

        // 网关模拟模块已移除
        
        // 初始化全局MQTT并自动连接（CleanSession=TRUE）
        initializeMqttAutoConnect();

        // Android 12+ 禁止后台直接启动前台服务；改为在首个可见界面再启动。
        // 为兼容旧设备，API<31 仍在此启动；否则仅记录日志，实际由 Activity 触发。
        if (android.os.Build.VERSION.SDK_INT < 31) {
            try {
                android.content.Intent gw = new android.content.Intent(this, com.hzmct.androidpc.smartlock.service.SmartLockGatewayService.class);
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(gw);
                } else {
                    startService(gw);
                }
            } catch (Throwable t) {
                AppLog.w(TAG, "Start SmartLockGatewayService failed", t);
            }

            try {
                android.content.Intent rf = new android.content.Intent(this, com.hzmct.androidpc.rfid.service.RfidMonitorService.class);
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(rf);
                } else {
                    startService(rf);
                }
            } catch (Throwable t) {
                AppLog.w(TAG, "Start RfidMonitorService failed", t);
            }
        } else {
            AppLog.i(TAG, "Skip starting FGS in Application on API>=31; will start from first visible Activity.");
        }
        
        AppLog.i(TAG, "AndroidPC Application initialized");
    }
    
    /**
     * 初始化工具库
     */
    private void initializeUtils() {
        try {
            Utils.init(this);
            AppLog.i(TAG, "Utils library initialized");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to initialize utils library", e);
        }
    }
    
    /**
     * 初始化日志系统
     */
    private void initializeLogging() {
        try {
            LogUtils.init(this); // 初始化LogUtils
            LogUtils.setLogLevel(LogUtils.V); // 日志过滤级别
            LogUtils.enableFileLog(true); // 启用文件日志
            AppLog.i(TAG, "Logging system initialized");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to initialize logging system", e);
        }
    }
    
    
    
    /**
     * 初始化NFC登录服务
     */
    private void initializeNFCService() {
        try {
            nfcLoginManager = NFCLoginManager.getInstance(this);
            nfcLoginManager.start();
            AppLog.i(TAG, "NFC login service initialized");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to initialize NFC service", e);
        }
    }
    
    /**
     * 初始化全局配置
     */
    private void initializeGlobalConfig() {
        try {
            // 设置未捕获异常处理器（记录并交由系统处理，不主动退出）
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread thread, Throwable ex) {
                    AppLog.e(TAG, "Uncaught exception in thread: " + thread.getName(), ex);
                    // 记录崩溃日志
                    AppLog.file(TAG, "CRASH: " + ex.getMessage(), ex);
                    // 交由系统默认处理器处理，保持崩溃可被系统/崩溃收集工具捕获
                    if (prev != null) prev.uncaughtException(thread, ex);
                }
            });
            
            AppLog.i(TAG, "Global configuration initialized");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to initialize global configuration", e);
        }
    }
    
    /**
     * 获取应用实例
     */
    public static AndroidPCApplication getInstance() {
        return instance;
    }
    
    /**
     * 获取应用上下文
     */
    public static Context getContext() {
        return instance.getApplicationContext();
    }

    /**
     * 全局唯一的 MQTT 客户端管理器
     */
    public synchronized SimpleMqttClientManager getMqttClientManager() {
        if (mqttClientManager == null) {
            mqttClientManager = new SimpleMqttClientManager(null);
        }
        return mqttClientManager;
    }

    /**
     * 从全局首选项加载 MQTT 配置并自动连接。
     * - 复用 MqttClientActivity 的首选项键：MqttClientPrefs
     * - 默认 CleanSession = true（重连清空会话，由业务自行订阅所需主题）
     */
    private void initializeMqttAutoConnect() {
        try {
            SimpleMqttClientManager mgr = getMqttClientManager();

            // 优先从加密SP读取并迁移旧值
            SharedPreferences sp = SecurePrefs.get(this, "MqttClientPrefs");
            String brokerUrl = sp.getString("broker_url", "tcp://broker.emqx.io:1883");
            String username = sp.getString("username", "");
            String password = sp.getString("password", "");
            String clientId = sp.getString("client_id", "");

            if (brokerUrl != null && !brokerUrl.isEmpty()) {
                mgr.setBrokerUrl(brokerUrl);
            }
            mgr.setAuth(username == null ? "" : username, password == null ? "" : password);
            if (clientId != null && !clientId.isEmpty()) {
                mgr.setClientId(clientId);
            }

            // 按需清空会话
            mgr.setCleanSessionOverride(true);

            // 后台自动连接（无UI回调，失败会写日志并自动重连）
            mgr.connectToBroker();
            AppLog.i(TAG, "MQTT auto-connect initiated (cleanSession=true)");
        } catch (Throwable t) {
            AppLog.e(TAG, "initializeMqttAutoConnect failed", t);
        }
    }

    // 网关模拟相关代码已删除
    
    /**
     * 获取应用版本名称
     */
    public String getVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to get version name", e);
            return "1.0.0";
        }
    }
    
    /**
     * 获取应用版本代码
     */
    public int getVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to get version code", e);
            return 1;
        }
    }
    
    /**
     * 获取应用包名
     */
    public String getPackageName() {
        return super.getPackageName();
    }
    
    /**
     * 清理应用资源
     */
    public void cleanup() {
        try {
            // 清理NFC服务
            cleanupNFCService();
            
            // 语音系统已移除
            
            // 清理日志
            LogUtils.flush();
            
            // 清理缓存
            clearCache();
            
            AppLog.i(TAG, "Application resources cleaned up");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to cleanup application resources", e);
        }
    }
    
    /**
     * 清理NFC服务
     */
    private void cleanupNFCService() {
        try {
            if (nfcLoginManager != null) {
                nfcLoginManager.destroy();
                nfcLoginManager = null;
            }
            AppLog.i(TAG, "NFC service cleaned up");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to cleanup NFC service", e);
        }
    }
    
    
    
    /**
     * 清理应用缓存
     */
    private void clearCache() {
        try {
            // 清理内存缓存
            System.gc();
            
            // 清理文件缓存
            // 这里可以添加具体的缓存清理逻辑
            
            AppLog.i(TAG, "Application cache cleared");
        } catch (Exception e) {
            AppLog.e(TAG, "Failed to clear application cache", e);
        }
    }
    
    @Override
    public void onTerminate() {
        super.onTerminate();
        cleanup();
        AppLog.i(TAG, "AndroidPC Application terminated");
    }
    
    @Override
    public void onLowMemory() {
        super.onLowMemory();
        AppLog.w(TAG, "Low memory warning");
        clearCache();
    }
    
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        AppLog.w(TAG, "Trim memory level: " + level);
        if (level >= TRIM_MEMORY_MODERATE) {
            clearCache();
        }
    }
}
