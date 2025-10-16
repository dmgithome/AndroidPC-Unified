package com.hzmct.androidpc.common.status;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

public class StatusViewModel extends AndroidViewModel {
    private final StatusRepository repo;
    public StatusViewModel(@NonNull Application app) {
        super(app);
        this.repo = StatusRepository.get(app);
    }
    public LiveData<DeviceStatusCenter.DeviceStatus> getStatus() { return repo.status(); }
}

