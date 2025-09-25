package com.hzmct.androidpc.rfid.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.hzmct.androidpc.rfid.settings.RfidSettings;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "RfidBootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) ||
            "com.hzmct.androidpc.action.START_RFID_MONITOR".equals(action)) {
            RfidSettings settings = new RfidSettings(context);
            if (settings.isAutostartOnBoot() && settings.isMonitorEnabled()) {
                Log.i(TAG, "Boot completed: starting RfidMonitorService");
                Intent svc = new Intent(context, RfidMonitorService.class);
                try {
                    // Android 15(API 35)+ 限制更严格：避免在开机广播中直接启动前台服务
                    if (android.os.Build.VERSION.SDK_INT >= 35) {
                        Log.w(TAG, "API>=35: Skip FGS start on BOOT; will start when app enters foreground.");
                    } else {
                        context.startForegroundService(svc);
                    }
                } catch (IllegalStateException e) {
                    try { context.startService(svc); } catch (Exception ignored) {}
                }
            } else {
                Log.i(TAG, "Boot completed: autostart disabled");
            }

            // 无论RFID设置如何，均启动智能锁网关守护（需求：MQTT需常驻）
            try {
                Intent gw = new Intent(context, com.hzmct.androidpc.smartlock.service.SmartLockGatewayService.class);
                try {
                    if (android.os.Build.VERSION.SDK_INT >= 35) {
                        Log.w(TAG, "API>=35: Skip FGS start (gateway) on BOOT; will start in foreground.");
                    } else {
                        context.startForegroundService(gw);
                    }
                } catch (IllegalStateException e) {
                    try { context.startService(gw); } catch (Exception ignored) {}
                }
                Log.i(TAG, "Boot completed: starting SmartLockGatewayService");
            } catch (Throwable t) {
                Log.w(TAG, "Failed to start SmartLockGatewayService on boot", t);
            }
        }
    }
}
