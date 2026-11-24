package com.hzmct.androidpc.common;

import android.app.Activity;
import android.app.Application;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.hzmct.androidpc.rfid.service.RfidMonitorService;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import com.hzmct.androidpc.smartlock.service.SmartLockGatewayService;

/** 正常启动和系统恢复任务时都从首个可见界面启动核心服务。 */
public final class ServiceStarter implements Application.ActivityLifecycleCallbacks {
    private boolean gatewayStarted;
    private boolean rfidStarted;

    void startCoreServices(Context context) {
        if (!gatewayStarted) gatewayStarted = start(context, SmartLockGatewayService.class);
        if (!rfidStarted && new RfidSettings(context).isMonitorEnabled()) {
            rfidStarted = start(context, RfidMonitorService.class);
        }
    }

    private boolean start(Context context, Class<? extends Service> service) {
        try {
            return context.startForegroundService(new Intent(context, service)) != null;
        } catch (RuntimeException e) {
            Log.w("ServiceStarter", "启动服务失败 " + service.getSimpleName(), e);
            return false;
        }
    }

    @Override public void onActivityResumed(Activity activity) {
        startCoreServices(activity);
        android.view.Window window = activity.getWindow();
        if (!(window.getCallback() instanceof UserInputCallback)) {
            window.setCallback(new UserInputCallback(window.getCallback(), activity));
        }
    }

    @android.annotation.SuppressLint("RestrictedApi")
    private static class UserInputCallback extends androidx.appcompat.view.WindowCallbackWrapper {
        private final com.hzmct.androidpc.common.manager.SessionManager sessions;
        UserInputCallback(android.view.Window.Callback delegate, Context context) {
            super(delegate);
            sessions = com.hzmct.androidpc.common.manager.SessionManager.getInstance(context);
        }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) sessions.updateActivity();
            return super.dispatchTouchEvent(event);
        }
        @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) sessions.updateActivity();
            return super.dispatchKeyEvent(event);
        }
    }
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
