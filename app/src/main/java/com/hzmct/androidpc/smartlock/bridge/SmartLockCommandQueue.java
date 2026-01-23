package com.hzmct.androidpc.smartlock.bridge;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.hzmct.androidpc.common.AndroidPCApplication;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;

import org.json.JSONObject;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 智能锁命令队列管理器（单例）
 *
 * 功能：
 * 1. 串行执行命令，避免并发导致智能锁繁忙
 * 2. 等待上行响应确认命令结果
 * 3. 超时机制处理无响应情况
 * 4. 回调通知调用方真实执行结果
 */
public class SmartLockCommandQueue implements SimpleMqttClientManager.MqttCallback {
    private static final String TAG = "SmartLockCommandQueue";

    // 命令执行超时时间（毫秒）
    private static final long COMMAND_TIMEOUT_MS = 5000;
    // 命令间隔时间（毫秒），避免过于密集
    private static final long COMMAND_INTERVAL_MS = 300;

    private static volatile SmartLockCommandQueue instance;

    private final Context context;
    private final SimpleMqttClientManager mqtt;
    private final Handler mainHandler;

    // 命令队列
    private final BlockingQueue<PendingCommand> commandQueue = new LinkedBlockingQueue<>();
    // 工作线程
    private Thread workerThread;
    private final AtomicBoolean running = new AtomicBoolean(false);

    // 当前等待响应的命令
    private volatile PendingCommand currentCommand;
    private final Object responseLock = new Object();

    /**
     * 命令回调接口
     */
    public interface CommandCallback {
        void onSuccess(String message, JSONObject response);
        void onFailure(String errorMessage, int errorCode);
    }

    /**
     * 待执行命令
     */
    public static class PendingCommand {
        public final String cmd;           // 命令类型
        public final String msgId;         // 消息ID，用于匹配响应
        public final String topic;         // 下发主题
        public final String payload;       // 消息内容
        public final CommandCallback callback;
        public final long createTime;

        // 响应数据
        public volatile boolean responded = false;
        public volatile boolean success = false;
        public volatile String responseMessage;
        public volatile JSONObject responseData;
        public volatile int errorCode = 0;

        public PendingCommand(String cmd, String msgId, String topic, String payload, CommandCallback callback) {
            this.cmd = cmd;
            this.msgId = msgId;
            this.topic = topic;
            this.payload = payload;
            this.callback = callback;
            this.createTime = System.currentTimeMillis();
        }
    }

    private SmartLockCommandQueue(Context context) {
        this.context = context.getApplicationContext();
        AndroidPCApplication app = (AndroidPCApplication) this.context;
        this.mqtt = app.getMqttClientManager();
        this.mainHandler = new Handler(Looper.getMainLooper());

        // 注册为MQTT消息监听器
        if (mqtt != null) {
            mqtt.addCallbackListener(this);
        }

        // 启动工作线程
        startWorker();

        Log.i(TAG, "SmartLockCommandQueue 初始化完成");
    }

    public static SmartLockCommandQueue getInstance(Context context) {
        if (instance == null) {
            synchronized (SmartLockCommandQueue.class) {
                if (instance == null) {
                    instance = new SmartLockCommandQueue(context);
                }
            }
        }
        return instance;
    }

    /**
     * 提交命令到队列
     */
    public void submitCommand(String cmd, String msgId, String topic, String payload, CommandCallback callback) {
        PendingCommand command = new PendingCommand(cmd, msgId, topic, payload, callback);
        commandQueue.offer(command);
        Log.i(TAG, "命令已入队: cmd=" + cmd + ", msgId=" + msgId + ", 队列长度=" + commandQueue.size());
    }

    /**
     * 启动工作线程
     */
    private void startWorker() {
        if (running.get()) {
            return;
        }

        running.set(true);
        workerThread = new Thread(() -> {
            Log.i(TAG, "命令队列工作线程启动");

            while (running.get()) {
                try {
                    // 从队列取出命令（阻塞等待）
                    PendingCommand command = commandQueue.poll(1, TimeUnit.SECONDS);
                    if (command == null) {
                        continue;
                    }

                    Log.i(TAG, "开始执行命令: cmd=" + command.cmd + ", msgId=" + command.msgId);

                    // 设置当前命令
                    synchronized (responseLock) {
                        currentCommand = command;
                    }

                    // 发送MQTT消息
                    boolean published = false;
                    if (mqtt != null && mqtt.isConnected()) {
                        published = mqtt.publishMessage(command.topic, command.payload, 1);
                    }

                    if (!published) {
                        // 发布失败
                        Log.e(TAG, "命令发布失败: cmd=" + command.cmd);
                        notifyCallback(command, false, "MQTT发布失败", -1, null);
                        synchronized (responseLock) {
                            currentCommand = null;
                        }
                        continue;
                    }

                    Log.i(TAG, "命令已发布，等待响应: cmd=" + command.cmd + ", msgId=" + command.msgId);

                    // 等待响应
                    long startTime = System.currentTimeMillis();
                    synchronized (responseLock) {
                        while (!command.responded &&
                               (System.currentTimeMillis() - startTime) < COMMAND_TIMEOUT_MS) {
                            try {
                                responseLock.wait(500);
                            } catch (InterruptedException e) {
                                break;
                            }
                        }
                    }

                    // 检查结果
                    if (command.responded) {
                        Log.i(TAG, "收到响应: cmd=" + command.cmd + ", success=" + command.success);
                        notifyCallback(command, command.success, command.responseMessage,
                                      command.errorCode, command.responseData);
                    } else {
                        // 超时
                        Log.w(TAG, "命令超时: cmd=" + command.cmd + ", msgId=" + command.msgId);
                        notifyCallback(command, false, "命令超时，未收到响应", -2, null);
                    }

                    // 清除当前命令
                    synchronized (responseLock) {
                        currentCommand = null;
                    }

                    // 命令间隔，避免过于密集
                    Thread.sleep(COMMAND_INTERVAL_MS);

                } catch (InterruptedException e) {
                    Log.w(TAG, "工作线程被中断");
                    break;
                } catch (Throwable t) {
                    Log.e(TAG, "工作线程异常", t);
                }
            }

            Log.i(TAG, "命令队列工作线程退出");
        }, "SmartLockCommandQueue-Worker");

        workerThread.start();
    }

    /**
     * 通知回调（在主线程）
     */
    private void notifyCallback(PendingCommand command, boolean success, String message,
                                int errorCode, JSONObject response) {
        if (command.callback == null) {
            return;
        }

        mainHandler.post(() -> {
            try {
                if (success) {
                    command.callback.onSuccess(message, response);
                } else {
                    command.callback.onFailure(message, errorCode);
                }
            } catch (Throwable t) {
                Log.e(TAG, "回调执行异常", t);
            }
        });
    }

    // ========== MQTT回调 ==========

    @Override
    public void onMessageReceived(String topic, String message) {
        try {
            JSONObject obj = new JSONObject(message);
            String cmd = obj.optString("cmd", "");
            String msgId = obj.optString("id", "");

            // 检查是否是当前命令的响应
            synchronized (responseLock) {
                if (currentCommand == null) {
                    return;
                }

                // 匹配消息ID
                if (!TextUtils.isEmpty(msgId) && msgId.equals(currentCommand.msgId)) {
                    Log.i(TAG, "匹配到响应: cmd=" + cmd + ", msgId=" + msgId);
                    parseResponse(currentCommand, obj);
                    responseLock.notifyAll();
                } else if (cmd.equalsIgnoreCase(currentCommand.cmd)) {
                    // 某些设备可能不返回完整的id，尝试按cmd匹配
                    Log.i(TAG, "按cmd匹配响应: cmd=" + cmd);
                    parseResponse(currentCommand, obj);
                    responseLock.notifyAll();
                } else if ("error".equalsIgnoreCase(cmd)) {
                    // 错误响应
                    Log.w(TAG, "收到错误响应: " + message);
                    currentCommand.responded = true;
                    currentCommand.success = false;
                    currentCommand.errorCode = obj.optInt("code", -1);
                    currentCommand.responseMessage = mapErrorCode(currentCommand.errorCode);
                    currentCommand.responseData = obj;
                    responseLock.notifyAll();
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "解析上行消息失败", t);
        }
    }

    /**
     * 解析响应数据
     */
    private void parseResponse(PendingCommand command, JSONObject obj) {
        command.responded = true;
        command.responseData = obj;

        // 检查是否有错误码
        int code = obj.optInt("code", 0);
        if (code != 0 && code != 200) {
            command.success = false;
            command.errorCode = code;
            command.responseMessage = mapErrorCode(code);
        } else {
            // 检查result字段
            String result = obj.optString("result", "");
            if ("fail".equalsIgnoreCase(result) || "error".equalsIgnoreCase(result)) {
                command.success = false;
                command.errorCode = obj.optInt("code", -1);
                command.responseMessage = obj.optString("message", "操作失败");
            } else {
                command.success = true;
                command.responseMessage = "操作成功";
            }
        }

        Log.i(TAG, "响应解析完成: success=" + command.success + ", message=" + command.responseMessage);
    }

    /**
     * 错误码映射
     */
    private String mapErrorCode(int code) {
        switch (code) {
            case 1001: return "参数/JSON错误";
            case 1002: return "未知指令";
            case 1003: return "clientId不匹配";
            case 1004: return "设备繁忙";
            case 1005: return "设备离线";
            case 5001: return "内部异常";
            default: return "错误码:" + code;
        }
    }

    @Override
    public void onConnected() {
        Log.i(TAG, "MQTT已连接");
    }

    @Override
    public void onDisconnected() {
        Log.w(TAG, "MQTT已断开");
        // 清空当前等待的命令，标记为失败
        synchronized (responseLock) {
            if (currentCommand != null && !currentCommand.responded) {
                currentCommand.responded = true;
                currentCommand.success = false;
                currentCommand.responseMessage = "MQTT连接断开";
                currentCommand.errorCode = -3;
                responseLock.notifyAll();
            }
        }
    }

    @Override
    public void onError(String error) {
        Log.e(TAG, "MQTT错误: " + error);
    }

    @Override
    public void onSubscribeSuccess(String topic, int qos) {}

    @Override
    public void onUnsubscribeSuccess(String topic) {}

    /**
     * 停止队列
     */
    public void shutdown() {
        running.set(false);
        if (workerThread != null) {
            workerThread.interrupt();
        }
        if (mqtt != null) {
            mqtt.removeCallbackListener(this);
        }
        Log.i(TAG, "SmartLockCommandQueue 已关闭");
    }
}
