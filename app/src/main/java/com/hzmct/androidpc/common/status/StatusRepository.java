package com.hzmct.androidpc.common.status;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/**
 * 状态仓库：将 DeviceStatusCenter 的回调封装为 LiveData，供全局订阅。
 */
public final class StatusRepository {
    private static volatile StatusRepository instance;
    private final MutableLiveData<DeviceStatusCenter.DeviceStatus> live = new MutableLiveData<>();
    private final DeviceStatusCenter center;

    private final DeviceStatusCenter.Listener listener = live::postValue;

    private StatusRepository(Context app) {
        center = DeviceStatusCenter.get(app);
        center.register(listener);
        // 派发当前快照
        live.setValue(center.snapshot());
    }

    public static StatusRepository get(Context ctx) {
        if (instance == null) {
            synchronized (StatusRepository.class) {
                if (instance == null) instance = new StatusRepository(ctx.getApplicationContext());
            }
        }
        return instance;
    }

    public LiveData<DeviceStatusCenter.DeviceStatus> status() { return live; }
}

