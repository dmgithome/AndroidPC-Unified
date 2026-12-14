package com.hzmct.androidpc.common.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.hzmct.androidpc.login.SplashLoginActivity;
import com.hzmct.androidpc.rfid.service.RfidMonitorService;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import com.hzmct.androidpc.smartlock.service.SmartLockGatewayService;

/**
 * 接收 ACTION_MY_PACKAGE_REPLACED 广播：
 * 在应用自身通过静默安装或系统安装器覆盖升级完成后，自动恢复 RFID / 智能锁守护服务并拉起界面。
 */
public class UpdateCompletedReceiver extends BroadcastReceiver {

    private static final String TAG = "UpdateCompletedReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }
        Log.i(TAG, "Package replaced detected, restoring core services and launching UI");

        if (Build.VERSION.SDK_INT < 35) {
            try {
                RfidSettings settings = new RfidSettings(context);
                if (settings.isMonitorEnabled()) {
                    Intent rfid = new Intent(context, RfidMonitorService.class);
                    try {
                        context.startForegroundService(rfid);
                    } catch (IllegalStateException e) {
                        try { context.startService(rfid); } catch (Exception ignored) {}
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed to restart RfidMonitorService after update", t);
            }

            try {
                Intent gw = new Intent(context, SmartLockGatewayService.class);
                try {
                    context.startForegroundService(gw);
                } catch (IllegalStateException e) {
                    try { context.startService(gw); } catch (Exception ignored) {}
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed to restart SmartLockGatewayService after update", t);
            }
        }

        try {
            Intent launch = new Intent(context, SplashLoginActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(launch);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch SplashLoginActivity after update", t);
        }
    }
}
