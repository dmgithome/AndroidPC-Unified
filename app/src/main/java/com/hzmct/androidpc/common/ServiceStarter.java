package com.hzmct.androidpc.common;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * 核心服务启动器：仅在应用前台可见后调用，避免 Android 12+ 后台启动前台服务限制。
 */
public class ServiceStarter {
    private static final String TAG = "ServiceStarter";
    private static volatile boolean started = false;

    /**
     * 在首个可见 Activity 中调用一次即可。
     */
    public static synchronized void startCoreServices(Context ctx) {
        if (started) {
            Log.d(TAG, "Core services already started");
            return;
        }
        try {
            Intent gw = new Intent(ctx, com.hzmct.androidpc.smartlock.service.SmartLockGatewayService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(gw); else ctx.startService(gw);
        } catch (Throwable t) {
            Log.w(TAG, "Start SmartLockGatewayService deferred-start failed", t);
        }
        try {
            Intent rf = new Intent(ctx, com.hzmct.androidpc.rfid.service.RfidMonitorService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(rf); else ctx.startService(rf);
        } catch (Throwable t) {
            Log.w(TAG, "Start RfidMonitorService deferred-start failed", t);
        }
        started = true;
    }
}

