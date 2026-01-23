package com.hzmct.androidpc.nfc;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.widget.Toast;

import com.blankj.utilcode.util.LogUtils;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.network.NetworkAuthService;
import com.hzmct.androidpc.smartlock.bridge.SmartLockCommandSender;
import com.hzmct.androidpc.main.MainActivity;

import java.net.NetworkInterface;
import java.net.InetAddress;
import java.util.Collections;
import java.util.List;

/**
 * NFC登录管理器 - 全局单例，负责NFC自动登录功能
 */
public class NFCLoginManager {
    private static final String TAG = "NFCLoginManager";
    
    private static NFCLoginManager instance;
    private final Context context;
    private final Handler mainHandler;
    
    private SimpleNFCReader nfcReader;
    private boolean isRunning = false;
    private long lastCardTime = 0;
    private static final long CARD_COOLDOWN = 3000; // 3秒防重复
    
    // 网络认证服务
    private NetworkAuthService networkAuthService;
    
    // 用户反馈机制
    private Vibrator vibrator;

    // 自动开门防抖：限制极短时间内重复触发（不等同于冷却时间）
    private final java.util.concurrent.atomic.AtomicLong lastAutoOpenAtMs = new java.util.concurrent.atomic.AtomicLong(0L);
    private static final long AUTO_OPEN_DEBOUNCE_MS = 1000L; // 1秒内只允许一次下发
    
    private NFCLoginManager(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.networkAuthService = NetworkAuthService.getInstance(context);
        this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        // 语音功能已移除
        initializeNFC();
    }
    
    /**
     * 获取单例实例
     */
    public static synchronized NFCLoginManager getInstance(Context context) {
        if (instance == null) {
            instance = new NFCLoginManager(context);
        }
        return instance;
    }
    
    /**
     * 初始化NFC读取器
     */
    private void initializeNFC() {
        try {
            nfcReader = new SimpleNFCReader();
            nfcReader.setOnCardReceivedListener(new SimpleNFCReader.OnCardReceivedListener() {
                @Override
                public void onCardReceived(String cardId) {
                    handleCardReceived(cardId);
                }
                
                @Override
                public void onError(String error) {
                    LogUtils.e(TAG, "NFC错误: " + error);
                }
                
                @Override
                public void onStatusChanged(boolean isOpened) {
                    LogUtils.i(TAG, "NFC状态: " + (isOpened ? "开启" : "关闭"));
                    isRunning = isOpened;
                }
            });
            
            LogUtils.i(TAG, "NFC登录管理器初始化完成");
            
        } catch (Exception e) {
            LogUtils.e(TAG, "初始化NFC失败: " + e.getMessage());
        }
    }
    
    /**
     * 启动NFC登录服务
     */
    public void start() {
        if (isRunning) {
            LogUtils.w(TAG, "NFC服务已在运行中");
            return;
        }
        
        try {
            if (nfcReader != null && nfcReader.open()) {
                isRunning = true;
                LogUtils.i(TAG, "NFC登录服务已启动");
            } else {
                LogUtils.e(TAG, "启动NFC服务失败");
            }
        } catch (Exception e) {
            LogUtils.e(TAG, "启动NFC服务异常: " + e.getMessage());
        }
    }
    
    /**
     * 停止NFC登录服务
     */
    public void stop() {
        if (!isRunning) {
            return;
        }
        
        try {
            if (nfcReader != null) {
                nfcReader.close();
            }
            isRunning = false;
            LogUtils.i(TAG, "NFC登录服务已停止");
        } catch (Exception e) {
            LogUtils.e(TAG, "停止NFC服务异常: " + e.getMessage());
        }
    }
    
    /**
     * 处理卡片接收事件
     */
    private void handleCardReceived(final String cardId) {
        // 防重复处理
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastCardTime < CARD_COOLDOWN) {
            return;
        }
        lastCardTime = currentTime;
        
        LogUtils.i(TAG, "收到NFC卡片: " + cardId);
        
        // 立即提供用户反馈
        provideCardDetectedFeedback();
        
        // 在主线程处理登录逻辑
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                processNFCLogin(cardId);
            }
        });
    }
    
    /**
     * 处理NFC登录逻辑
     */
    private void processNFCLogin(String cardId) {
        try {
            SessionManager sessionManager = SessionManager.getInstance();
            // 1) 获取设备IP（两条分支都需要）
            String deviceIp = getDeviceIpAddress();
            if (deviceIp == null || deviceIp.isEmpty()) {
                LogUtils.w(TAG, "无法获取设备IP地址");
                showErrorMessage("网络配置错误");
                return;
            }

            // 2) 若已登录，则先按开关执行“验证即开门”，随后仍进行登录切换
            if (sessionManager.isSessionActive()) {
                if (isOpenOnCardVerifyEnabled()) {
                    verifyOnlyAndMaybeOpen(cardId, deviceIp);
                }
            }

            // 3) 无论是否已登录，都发起NFC登录并切换为刷卡用户
            performNFCLogin(cardId, deviceIp);
        } catch (Exception e) {
            LogUtils.e(TAG, "处理NFC登录失败: " + e.getMessage());
            showErrorMessage("登录处理异常");
        }
    }

    /**
     * 已登录场景：仅进行NFC卡验证，成功后按开关尝试开门（不改动会话、不跳转、不提示）。
     */
    private void verifyOnlyAndMaybeOpen(String cardId, String deviceIp) {
        LogUtils.i(TAG, "开始NFC卡验证(已登录)：" + cardId + ", IP: " + deviceIp);
        networkAuthService.loginByNFC(cardId, deviceIp, new NetworkAuthService.AuthCallback() {
            @Override
            public void onSuccess(UserInfo userInfo, String successMessage) {
                // 不修改本地会话，仅作为验证通过的信号
                LogUtils.i(TAG, "NFC卡验证通过(已登录)：" + userInfo.getUsername());
                maybeOpenAfterCardVerifySuccess();
            }

            @Override
            public void onFailure(String errorMessage) {
                LogUtils.w(TAG, "NFC卡验证失败(已登录)：" + errorMessage);
            }
        });
    }

    /**
     * 刷卡验证成功后的自动开门尝试（遵循设置与防抖）。
     * - 读取 SmartLockPrefs.open_on_card_verify_success。
     * - 1秒防抖，与登录开门共用同一时间戳，避免短时间重复。
     * - 仅记日志，不做UI提示。
     */
    private void maybeOpenAfterCardVerifySuccess() {
        try {
            android.content.SharedPreferences sl = context.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
            boolean enabled = sl.getBoolean("open_on_card_verify_success", false);
            if (!enabled) {
                LogUtils.i(TAG, "验证即开门：设置未开启，跳过");
                return;
            }

            long now = System.currentTimeMillis();
            long last = lastAutoOpenAtMs.get();
            if (now - last < AUTO_OPEN_DEBOUNCE_MS) {
                LogUtils.w(TAG, "验证即开门：防抖生效，忽略本次触发");
                return;
            }
            lastAutoOpenAtMs.set(now);

            new Thread(() -> {
                try {
                    SmartLockCommandSender sender = new SmartLockCommandSender(context);
                    SmartLockCommandSender.Result r = sender.openDoor();
                    if (r.ok) {
                        LogUtils.i(TAG, "验证即开门：指令已下发");
                    } else {
                        LogUtils.w(TAG, "验证即开门失败：" + r.message);
                    }
                } catch (Throwable t) {
                    LogUtils.e(TAG, "验证即开门异常: " + t.getMessage());
                }
            }, "verify-open-door").start();
        } catch (Throwable t) {
            LogUtils.e(TAG, "验证即开门流程异常", t);
        }
    }

    private boolean isOpenOnCardVerifyEnabled() {
        try {
            android.content.SharedPreferences sl = context.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
            return sl.getBoolean("open_on_card_verify_success", false);
        } catch (Throwable t) {
            return false;
        }
    }
    
    /**
     * 执行NFC登录（调用API）
     */
    private void performNFCLogin(String cardId, String deviceIp) {
        LogUtils.i(TAG, "开始NFC API登录: " + cardId + ", IP: " + deviceIp);
        
        // 调用网络认证服务
        networkAuthService.loginByNFC(cardId, deviceIp, new NetworkAuthService.AuthCallback() {
            @Override
            public void onSuccess(UserInfo userInfo, String successMessage) {
                mainHandler.post(() -> {
                    try {
                        LogUtils.i(TAG, "NFC API登录成功: " + userInfo.getUsername());
                        
                        // 设置NFC卡ID
                        userInfo.setNfcCardId(cardId);
                        
                        // 切换会话：若已存在，则先结束旧会话再启动新会话
                        SessionManager sessionManager = SessionManager.getInstance();
                        if (sessionManager.isSessionActive()) {
                            sessionManager.endSession("NFC刷卡用户切换");
                        }
                        sessionManager.startSession(userInfo);
                        
                        LogUtils.i(TAG, "NFC自动登录/切换成功: " + userInfo.getUsername());

                        // 提供成功反馈
                        provideLoginSuccessFeedback(userInfo.getUsername());

                        // 如开启"刷卡登录后自动开门"，尝试下发开门指令和NFC卡号授权（无UI提示，失败仅记日志）
                        maybeAutoOpenAfterNfcSuccess(cardId);

                        // 跳转到主界面
                        navigateToMainActivity();
                        
                    } catch (Exception e) {
                        LogUtils.e(TAG, "处理登录成功结果失败: " + e.getMessage());
                        provideLoginFailureFeedback("登录成功但处理失败");
                        showErrorMessage("登录成功但处理失败");
                    }
                });
            }
            
            @Override
            public void onFailure(String errorMessage) {
                mainHandler.post(() -> {
                    LogUtils.w(TAG, "NFC API登录失败: " + errorMessage);
                    provideLoginFailureFeedback(errorMessage);
                    showErrorMessage("NFC登录失败: " + errorMessage);
                });
            }
        });
    }

    // 已登录仅验证流程与“验证即开门”已移除：刷卡统一触发登录与会话切换

    /**
     * NFC登录成功后的自动开门和NFC卡号授权（使用串行命令队列，等待上行响应确认）
     *
     * 说明：
     * - 默认关闭；仅当 SmartLockPrefs.auto_open_after_nfc_login==true 时触发。
     * - 使用SmartLockCommandQueue串行执行命令，避免并发导致智能锁繁忙。
     * - 等待上行响应确认成功后才记录NFC授权状态。
     * - 仅记录日志，不做任何UI提示。
     *
     * @param decimalCardId 十进制NFC卡号
     */
    private void maybeAutoOpenAfterNfcSuccess(String decimalCardId) {
        try {
            android.content.SharedPreferences sl = context.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
            boolean enabled = sl.getBoolean("auto_open_after_nfc_login", false);
            if (!enabled) {
                LogUtils.i(TAG, "自动开门/授权：设置未开启，跳过");
                return;
            }

            long now = System.currentTimeMillis();
            long last = lastAutoOpenAtMs.get();
            if (now - last < AUTO_OPEN_DEBOUNCE_MS) {
                LogUtils.w(TAG, "自动开门/授权：防抖生效，忽略本次触发");
                return;
            }
            lastAutoOpenAtMs.set(now);

            SmartLockCommandSender sender = new SmartLockCommandSender(context);
            String hex8 = SmartLockCommandSender.decimalToHex8Reversed(decimalCardId);
            LogUtils.i(TAG, "自动开门/授权：开始执行 卡号=" + decimalCardId + " -> HEX=" + hex8);

            // 使用异步接口，命令队列会自动串行执行
            // 1. 提交开门命令
            sender.openDoorAsync(new SmartLockCommandSender.AsyncCallback() {
                @Override
                public void onSuccess(String message) {
                    LogUtils.i(TAG, "自动开门：成功 - " + message);
                }

                @Override
                public void onFailure(String errorMessage) {
                    LogUtils.w(TAG, "自动开门：失败 - " + errorMessage);
                }
            });

            // 2. 提交NFC授权命令（队列会串行执行，自动等待开门完成）
            if (decimalCardId != null && !decimalCardId.isEmpty()) {
                sender.authorizeNfcAsync(decimalCardId, true, true, new SmartLockCommandSender.AsyncCallback() {
                    @Override
                    public void onSuccess(String message) {
                        LogUtils.i(TAG, "自动NFC授权：成功 - " + message + " (卡号=" + decimalCardId + " -> " + hex8 + ")");
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        LogUtils.w(TAG, "自动NFC授权：失败 - " + errorMessage + " (卡号=" + decimalCardId + " -> " + hex8 + ")");
                    }
                });
            } else {
                LogUtils.w(TAG, "自动NFC授权：卡号为空，跳过");
            }

        } catch (Throwable t) {
            LogUtils.e(TAG, "自动开门/授权流程异常", t);
        }
    }
    
    /**
     * 获取设备IP地址
     * @return 设备IP地址，如果获取失败返回默认值
     */
    private String getDeviceIpAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress()) {
                        String sAddr = addr.getHostAddress();
                        if (sAddr != null && sAddr.indexOf(':') < 0) {
                            // IPv4地址
                            LogUtils.i(TAG, "获取到设备IP: " + sAddr);
                            return sAddr;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LogUtils.e(TAG, "获取设备IP失败", e);
        }
        // 返回默认IP
        String defaultIp = "192.168.1.100";
        LogUtils.i(TAG, "使用默认IP: " + defaultIp);
        return defaultIp;
    }
    
    /**
     * 跳转到主界面
     */
    private void navigateToMainActivity() {
        try {
            Intent intent = new Intent(context, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);
            
            // 如果当前有Activity，将其结束
            if (context instanceof Activity) {
                ((Activity) context).finish();
            }
            
        } catch (Exception e) {
            LogUtils.e(TAG, "跳转主界面异常: " + e.getMessage());
        }
    }
    
    /**
     * 显示错误消息
     */
    private void showErrorMessage(final String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                // 这里可以使用Toast或其他方式显示错误信息
                LogUtils.w(TAG, "显示错误消息: " + message);
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }
        });
    }
    
    /**
     * 获取NFC服务状态
     */
    public boolean isRunning() {
        return isRunning;
    }
    
    /**
     * 添加测试卡号映射
     * @deprecated 此方法已弃用，现在使用API进行身份验证
     */
    @Deprecated
    public void addTestCardMapping(String cardId, String username, String password) {
        LogUtils.i(TAG, "测试卡号映射已弃用，现在使用API进行身份验证: " + cardId + " -> " + username);
        // 此方法已弃用，现在使用API进行身份验证
    }
    
    /**
     * 资源清理
     */
    public void destroy() {
        stop();
        if (nfcReader != null) {
            nfcReader = null;
        }
        LogUtils.i(TAG, "NFC登录管理器已销毁");
    }
    
    /**
     * 提供卡片检测反馈
     */
    private void provideCardDetectedFeedback() {
        try {
            // 震动反馈
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(200); // 震动200ms
            }
            
            // 语音反馈已移除
            
            LogUtils.d(TAG, "提供卡片检测反馈");
        } catch (Exception e) {
            LogUtils.e(TAG, "提供卡片检测反馈失败", e);
        }
    }
    
    /**
     * 提供登录成功反馈
     */
    private void provideLoginSuccessFeedback(String username) {
        try {
            // 震动反馈（成功模式：两次短震动）
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = {0, 100, 100, 100}; // 立即震动100ms，停100ms，再震动100ms
                vibrator.vibrate(pattern, -1);
            }
            
            // 语音反馈已移除
            
            // Toast提示
            Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show();
            
            LogUtils.d(TAG, "提供登录成功反馈");
        } catch (Exception e) {
            LogUtils.e(TAG, "提供登录成功反馈失败", e);
        }
    }
    
    /**
     * 提供登录失败反馈
     */
    private void provideLoginFailureFeedback(String errorMessage) {
        try {
            // 震动反馈（失败模式：一次长震动）
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(500); // 震动500ms
            }
            
            // 语音反馈已移除
            
            LogUtils.d(TAG, "提供登录失败反馈: " + errorMessage);
        } catch (Exception e) {
            LogUtils.e(TAG, "提供登录失败反馈失败", e);
        }
    }
}
