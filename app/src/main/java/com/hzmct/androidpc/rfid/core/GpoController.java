package com.hzmct.androidpc.rfid.core;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 简单的GPO脉冲控制：置高 -> 延时 -> 置低。
 */
public class GpoController {
    private static final String TAG = "GpoController";
    private final MiniRfidClient client;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;

    public GpoController(MiniRfidClient client) {
        this.client = client;
    }

    public void pulse(int port, int durationMs) {
        if (durationMs < 10) durationMs = 10;
        if (busy) {
            Log.w(TAG, "pulse ignored due to busy");
            // 放弃并发触发，确保互斥
            return;
        }
        busy = true;
        final int d = durationMs;
        client.setGpoStatus(port, 1, new MiniRfidClient.GpoCallback() {
            @Override
            public void onGpoSuccess(int gpoPort, int state) {
                handler.postDelayed(() -> client.setGpoStatus(port, 0, new MiniRfidClient.GpoCallback() {
                    @Override public void onGpoSuccess(int gpoPort, int state) { Log.i(TAG, "GPO"+port+" pulsed " + d + "ms"); busy = false; }
                    @Override public void onGpoFailed(String error) { Log.e(TAG, "GPO pulse end failed: " + error); busy = false; }
                }), d);
            }
            @Override
            public void onGpoFailed(String error) {
                Log.e(TAG, "GPO pulse start failed: " + error);
                busy = false;
            }
        });
    }

    // 同时脉冲两路，使用相同的时长（联合时长）
    public void pulseBoth(int portA, int portB, int durationMs) {
        if (durationMs < 10) durationMs = 10;
        if (busy) {
            Log.w(TAG, "pulseBoth ignored due to busy");
            return;
        }
        busy = true;
        final int d = durationMs;
        // 先同时置高
        client.setGpoStatus(portA, 1, new MiniRfidClient.GpoCallback() {
            @Override public void onGpoSuccess(int gpoPort, int state) {
                client.setGpoStatus(portB, 1, new MiniRfidClient.GpoCallback() {
                    @Override public void onGpoSuccess(int gpoPort2, int state2) {
                        handler.postDelayed(() -> {
                            // 同时置低
                            client.setGpoStatus(portA, 0, new MiniRfidClient.GpoCallback() {
                                @Override public void onGpoSuccess(int gpoPort, int state) {
                                    client.setGpoStatus(portB, 0, new MiniRfidClient.GpoCallback() {
                                        @Override public void onGpoSuccess(int gpoPort, int state) { Log.i(TAG, "GPO"+portA+" & GPO"+portB+" pulsed " + d + "ms"); busy = false; }
                                        @Override public void onGpoFailed(String error) { Log.e(TAG, "GPOB end failed: " + error); busy = false; }
                                    });
                                }
                                @Override public void onGpoFailed(String error) { Log.e(TAG, "GPOA end failed: " + error); busy = false; }
                            });
                        }, d);
                    }
                    @Override public void onGpoFailed(String error) { Log.e(TAG, "GPOB start failed: " + error); busy = false; }
                });
            }
            @Override public void onGpoFailed(String error) { Log.e(TAG, "GPOA start failed: " + error); busy = false; }
        });
    }
}
