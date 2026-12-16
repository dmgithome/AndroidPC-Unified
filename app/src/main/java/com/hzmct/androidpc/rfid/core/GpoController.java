package com.hzmct.androidpc.rfid.core;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 线程安全的 GPO 脉冲控制：置高 -> 延时 -> 置低。
 * - 正在输出脉冲期间收到新请求不再直接丢弃，而是暂存到待执行槽，当前脉冲结束后立即补发。
 * - 端口 1（未取用预警）优先级高于端口 2（归还提示），避免归还提示吞掉未取用报警。
 */
public class GpoController {
    private static final String TAG = "GpoController";
    private final MiniRfidClient client;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();

    private boolean busy = false;
    private boolean cancelled = false;
    private int pendingPort = 0;
    private int pendingDurationMs = 0;

    public GpoController(MiniRfidClient client) {
        this.client = client;
    }

    public void pulse(int port, int durationMs) {
        final int d = Math.max(10, durationMs);
        synchronized (lock) {
            if (cancelled) return;
            if (busy) {
                // GPO1（未取用报警）优先级最高，不被其他端口覆盖
                if (pendingPort == 0 || port == 1 || pendingPort == port) {
                    pendingPort = port;
                    pendingDurationMs = d;
                    Log.i(TAG, "GPO" + port + " queued while busy (duration=" + d + "ms)");
                } else {
                    Log.w(TAG, "GPO" + port + " skipped because higher-priority GPO" + pendingPort + " is queued");
                }
                return;
            }
            busy = true;
        }
        startPulse(port, d);
    }

    private void startPulse(int port, int durationMs) {
        client.setGpoStatus(port, 1, new MiniRfidClient.GpoCallback() {
            @Override
            public void onGpoSuccess(int gpoPort, int state) {
                synchronized (lock) {
                    if (cancelled) {
                        busy = false;
                        return;
                    }
                }
                handler.postDelayed(() -> {
                    synchronized (lock) {
                        if (cancelled) {
                            busy = false;
                            return;
                        }
                    }
                    client.setGpoStatus(port, 0, new MiniRfidClient.GpoCallback() {
                        @Override
                        public void onGpoSuccess(int p, int s) {
                            Log.i(TAG, "GPO" + port + " pulsed " + durationMs + "ms");
                            finishAndDrain();
                        }

                        @Override
                        public void onGpoFailed(String error) {
                            Log.e(TAG, "GPO" + port + " pulse end failed: " + error);
                            finishAndDrain();
                        }
                    });
                }, durationMs);
            }

            @Override
            public void onGpoFailed(String error) {
                Log.e(TAG, "GPO" + port + " pulse start failed: " + error);
                finishAndDrain();
            }
        });
    }

    private void finishAndDrain() {
        int nextPort = 0;
        int nextDuration = 0;
        synchronized (lock) {
            if (cancelled) {
                busy = false;
                pendingPort = 0;
                pendingDurationMs = 0;
                return;
            }
            if (pendingPort != 0) {
                nextPort = pendingPort;
                nextDuration = pendingDurationMs;
                pendingPort = 0;
                pendingDurationMs = 0;
            } else {
                busy = false;
                return;
            }
        }
        startPulse(nextPort, nextDuration);
    }

    /** 断开旧读写器时清理所有挂起的延时置低与排队脉冲。 */
    public void cancel() {
        synchronized (lock) {
            cancelled = true;
            busy = false;
            pendingPort = 0;
            pendingDurationMs = 0;
        }
        handler.removeCallbacksAndMessages(null);
    }

    // 同时脉冲两路，使用相同的时长（联合时长）
    public void pulseBoth(int portA, int portB, int durationMs) {
        final int d = Math.max(10, durationMs);
        synchronized (lock) {
            if (cancelled) return;
            if (busy) {
                Log.w(TAG, "pulseBoth ignored due to busy");
                return;
            }
            busy = true;
        }
        client.setGpoStatus(portA, 1, new MiniRfidClient.GpoCallback() {
            @Override public void onGpoSuccess(int gpoPort, int state) {
                client.setGpoStatus(portB, 1, new MiniRfidClient.GpoCallback() {
                    @Override public void onGpoSuccess(int gpoPort2, int state2) {
                        handler.postDelayed(() -> {
                            synchronized (lock) {
                                if (cancelled) {
                                    busy = false;
                                    return;
                                }
                            }
                            client.setGpoStatus(portA, 0, new MiniRfidClient.GpoCallback() {
                                @Override public void onGpoSuccess(int p, int s) {
                                    client.setGpoStatus(portB, 0, new MiniRfidClient.GpoCallback() {
                                        @Override public void onGpoSuccess(int p2, int s2) {
                                            Log.i(TAG, "GPO" + portA + " & GPO" + portB + " pulsed " + d + "ms");
                                            finishAndDrain();
                                        }
                                        @Override public void onGpoFailed(String error) {
                                            Log.e(TAG, "GPOB end failed: " + error);
                                            finishAndDrain();
                                        }
                                    });
                                }
                                @Override public void onGpoFailed(String error) {
                                    Log.e(TAG, "GPOA end failed: " + error);
                                    finishAndDrain();
                                }
                            });
                        }, d);
                    }
                    @Override public void onGpoFailed(String error) {
                        Log.e(TAG, "GPOB start failed: " + error);
                        // 回滚已置高的 portA，防止常亮
                        client.setGpoStatus(portA, 0, new MiniRfidClient.GpoCallback() {
                            @Override public void onGpoSuccess(int p, int s) { finishAndDrain(); }
                            @Override public void onGpoFailed(String e2) { finishAndDrain(); }
                        });
                    }
                });
            }
            @Override public void onGpoFailed(String error) {
                Log.e(TAG, "GPOA start failed: " + error);
                finishAndDrain();
            }
        });
    }
}
