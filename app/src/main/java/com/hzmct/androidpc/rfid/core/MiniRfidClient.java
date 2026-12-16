package com.hzmct.androidpc.rfid.core;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.gg.reader.api.dal.GClient;
import com.gg.reader.api.dal.HandlerTagEpcLog;
import com.gg.reader.api.dal.HandlerTagEpcOver;
import com.gg.reader.api.dal.HandlerTcpDisconnected;
import com.gg.reader.api.protocol.gx.EnumG;
import com.gg.reader.api.protocol.gx.LogBaseEpcInfo;
import com.gg.reader.api.protocol.gx.LogBaseEpcOver;
import com.gg.reader.api.protocol.gx.MsgAppGetGpiState;
import com.gg.reader.api.protocol.gx.MsgAppSetGpo;
import com.gg.reader.api.protocol.gx.MsgBaseInventoryEpc;
import com.gg.reader.api.protocol.gx.MsgBaseStop;

import java.util.HashMap;

/**
 * MiniRfidClient
 * 对 SK-RIFD 的 reader.jar 进行轻量封装，提供：
 * - 连接/断开
 * - EPC 标签读取与批次结束（OnTagEpcOver）
 * - 基本 GPIO 控制（GPO）
 */
public class MiniRfidClient {
    private static final String TAG = "MiniRfidClient";

    private final GClient client;
    private final Handler mainHandler;
    private final Object synLock = new Object();

    private volatile boolean isConnected = false;
    private volatile boolean isReading = false;

    private ConnectCallback connectCallback;
    private TagReadCallback tagReadCallback;
    private BatchOverCallback batchOverCallback;

    public MiniRfidClient() {
        this.client = new GClient();
        this.mainHandler = new Handler(Looper.getMainLooper());
        initEventHandlers();
    }

    private void initEventHandlers() {
        // EPC 标签上报
        client.onTagEpcLog = new HandlerTagEpcLog() {
            @Override
            public void log(String readerName, LogBaseEpcInfo info) {
                if (info != null && info.getResult() == 0) {
                    String epc = info.getEpc();
                    String tid = info.getTid();
                    int rssi = info.getRssi();
                    int antenna = 1; // 若 SDK 未提供天线字段，则默认 1

                    TagInfo tag = new TagInfo(epc, tid, rssi, antenna);
                    if (tagReadCallback != null) {
                        mainHandler.post(() -> tagReadCallback.onTagRead(tag));
                    }
                    Log.d(TAG, "EPC: " + epc + ", TID: " + (tid == null ? "" : tid));
                }
            }
        };

        // EPC 批次结束上报
        client.onTagEpcOver = new HandlerTagEpcOver() {
            @Override
            public void log(String readerName, LogBaseEpcOver info) {
                if (info != null && batchOverCallback != null) {
                    mainHandler.post(batchOverCallback::onBatchOver);
                }
                Log.i(TAG, "EPC batch over from " + readerName);
            }
        };

        // TCP 断开
        client.onDisconnected = new HandlerTcpDisconnected() {
            @Override
            public void log(String readerName) {
                isConnected = false;
                isReading = false;
                if (connectCallback != null) {
                    mainHandler.post(() -> connectCallback.onDisconnected("设备连接已断开"));
                }
                Log.w(TAG, "Disconnected: " + readerName);
            }
        };
    }

    // 连接管理
    public void connect(String ip, int port, ConnectCallback callback) {
        this.connectCallback = callback;
        new Thread(() -> {
            try {
                // 连接超时时间适当放宽到 5s，避免跨网段/设备唤醒较慢导致的误判
                int timeoutMs = 5000;
                Log.i(TAG, "openTcp to " + ip + ":" + port + ", timeoutMs=" + timeoutMs);
                boolean ok = client.openTcp(ip + ":" + port, timeoutMs);
                isConnected = ok;
                if (ok) {
                    if (callback != null) mainHandler.post(() -> callback.onConnected("连接成功"));
                } else {
                    if (callback != null) mainHandler.post(() -> callback.onConnectFailed("连接失败"));
                }
            } catch (Exception e) {
                isConnected = false;
                if (callback != null) mainHandler.post(() -> callback.onConnectFailed("连接异常: " + e.getMessage()));
                Log.e(TAG, "connect exception", e);
            }
        }).start();
    }

    public void disconnect() {
        new Thread(() -> {
            try {
                if (isReading) {
                    MsgBaseStop stop = new MsgBaseStop();
                    synchronized (synLock) {
                        client.sendSynMsg(stop);
                    }
                    isReading = false;
                }
                client.close();
                isConnected = false;
                if (connectCallback != null) mainHandler.post(() -> connectCallback.onDisconnected("已断开连接"));
            } catch (Exception e) {
                Log.e(TAG, "disconnect exception", e);
            }
        }).start();
    }

    public boolean isConnected() { return isConnected; }
    public boolean isReading() { return isReading; }

    // 读取控制
    public void setTagReadCallback(TagReadCallback cb) { this.tagReadCallback = cb; }
    public void setBatchOverCallback(BatchOverCallback cb) { this.batchOverCallback = cb; }

    public void startReadingEpc(int antennaEnable, ReadCallback callback) {
        if (!isConnected) {
            if (callback != null) callback.onReadFailed("设备未连接");
            return;
        }
        if (isReading) {
            if (callback != null) callback.onReadFailed("正在读取中");
            return;
        }
        new Thread(() -> {
            try {
                MsgBaseInventoryEpc msg = new MsgBaseInventoryEpc();
                msg.setAntennaEnable((long) antennaEnable);
                msg.setInventoryMode(EnumG.InventoryMode_Inventory);
                synchronized (synLock) {
                    client.sendSynMsg(msg);
                }
                boolean ok = msg.getRtCode() == 0;
                isReading = ok;
                if (callback != null) {
                    mainHandler.post(() -> {
                        if (ok) callback.onReadSuccess("开始读取EPC标签");
                        else callback.onReadFailed("读取失败: " + (msg.getRtMsg() == null ? "未知错误" : msg.getRtMsg()));
                    });
                }
            } catch (Exception e) {
                if (callback != null) mainHandler.post(() -> callback.onReadFailed("读取异常: " + e.getMessage()));
                Log.e(TAG, "startReading exception", e);
            }
        }).start();
    }

    public void stopReading(ReadCallback callback) {
        if (!isConnected) {
            if (callback != null) callback.onReadFailed("设备未连接");
            return;
        }
        if (!isReading) {
            if (callback != null) callback.onReadFailed("未在读取状态");
            return;
        }
        new Thread(() -> {
            try {
                MsgBaseStop msg = new MsgBaseStop();
                synchronized (synLock) {
                    client.sendSynMsg(msg);
                }
                boolean ok = msg.getRtCode() == 0;
                isReading = !ok;
                if (callback != null) {
                    mainHandler.post(() -> {
                        if (ok) callback.onReadSuccess("已停止读取");
                        else callback.onReadFailed("停止失败: " + (msg.getRtMsg() == null ? "未知错误" : msg.getRtMsg()));
                    });
                }
            } catch (Exception e) {
                if (callback != null) mainHandler.post(() -> callback.onReadFailed("停止异常: " + e.getMessage()));
                Log.e(TAG, "stopReading exception", e);
            }
        }).start();
    }

    /**
     * 心跳/探活：通过一次轻量协议查询验证连接可用性。
     */
    public boolean ping() {
        if (!isConnected) return false;
        try {
            MsgAppGetGpiState msg = new MsgAppGetGpiState();
            synchronized (synLock) {
                client.sendSynMsg(msg);
            }
            return msg.getRtCode() == 0;
        } catch (Exception e) {
            Log.w(TAG, "ping failed", e);
            return false;
        }
    }

    // GPIO - GPO 设置
    public void setGpoStatus(int gpoPort, int state, GpoCallback callback) {
        if (!isConnected) {
            if (callback != null) callback.onGpoFailed("设备未连接");
            return;
        }
        if (gpoPort < 1 || gpoPort > 4) {
            if (callback != null) callback.onGpoFailed("GPO端口范围错误 (1-4)");
            return;
        }
        if (state != 0 && state != 1) {
            if (callback != null) callback.onGpoFailed("GPO状态错误 (0/1)");
            return;
        }
        new Thread(() -> {
            try {
                MsgAppSetGpo msg = new MsgAppSetGpo();
                switch (gpoPort) {
                    case 1: msg.setGpo1(state); break;
                    case 2: msg.setGpo2(state); break;
                    case 3: msg.setGpo3(state); break;
                    case 4: msg.setGpo4(state); break;
                }
                synchronized (synLock) {
                    client.sendSynMsg(msg);
                }
                boolean ok = msg.getRtCode() == 0;
                if (callback != null) {
                    mainHandler.post(() -> {
                        if (ok) callback.onGpoSuccess(gpoPort, state);
                        else callback.onGpoFailed("GPO设置失败: " + (msg.getRtMsg() == null ? "未知错误" : msg.getRtMsg()));
                    });
                }
            } catch (Exception e) {
                if (callback != null) mainHandler.post(() -> callback.onGpoFailed("GPO设置异常: " + e.getMessage()));
                Log.e(TAG, "setGpoStatus exception", e);
            }
        }).start();
    }

    // GPI 查询（可按需扩展）
    public void queryGpiStatus(GpiCallback callback) {
        if (!isConnected) {
            if (callback != null) callback.onGpiFailed("设备未连接");
            return;
        }
        new Thread(() -> {
            try {
                MsgAppGetGpiState msg = new MsgAppGetGpiState();
                synchronized (synLock) {
                    client.sendSynMsg(msg);
                }
                boolean ok = msg.getRtCode() == 0;
                if (callback != null) {
                    mainHandler.post(() -> {
                        if (ok) {
                            HashMap<Integer, Integer> map = new HashMap<>();
                            // SDK 未提供便捷 getter；此处可后续按需要解析 msg 返回填充 map
                            callback.onGpiSuccess(map);
                        } else {
                            callback.onGpiFailed("GPI查询失败: " + (msg.getRtMsg() == null ? "未知错误" : msg.getRtMsg()));
                        }
                    });
                }
            } catch (Exception e) {
                if (callback != null) mainHandler.post(() -> callback.onGpiFailed("GPI查询异常: " + e.getMessage()));
                Log.e(TAG, "queryGpiStatus exception", e);
            }
        }).start();
    }

    // 回调接口定义
    public interface ConnectCallback {
        void onConnected(String message);
        void onConnectFailed(String error);
        void onDisconnected(String message);
    }
    public interface TagReadCallback { void onTagRead(TagInfo tagInfo); }
    public interface BatchOverCallback { void onBatchOver(); }
    public interface ReadCallback { void onReadSuccess(String message); void onReadFailed(String error); }
    public interface GpoCallback { void onGpoSuccess(int gpoPort, int state); void onGpoFailed(String error); }
    public interface GpiCallback { void onGpiSuccess(HashMap<Integer, Integer> gpiStates); void onGpiFailed(String error); }
}
