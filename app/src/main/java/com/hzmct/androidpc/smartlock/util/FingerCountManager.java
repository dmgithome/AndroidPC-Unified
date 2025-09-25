package com.hzmct.androidpc.smartlock.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 指纹授权数量（本地计数）：按 gatewayId:lockId 计数，成功下发+1，成功删除-1，上限100
 */
public class FingerCountManager {
    private static final String PREFS = "SmartLockEnrollPrefs";
    private static final int CAP = 100;

    private final SharedPreferences sp;

    public FingerCountManager(Context ctx) {
        this.sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private String key(String gw, String lock) {
        return "finger_count:" + (gw == null ? "" : gw) + ":" + (lock == null ? "" : lock);
    }

    public int getCount(String gw, String lock) {
        return Math.max(0, sp.getInt(key(gw, lock), 0));
    }

    public void setCount(String gw, String lock, int v) {
        if (v < 0) v = 0;
        if (v > CAP) v = CAP;
        sp.edit().putInt(key(gw, lock), v).apply();
    }

    public boolean canAdd(String gw, String lock) {
        return getCount(gw, lock) < CAP;
    }

    public void incOnSuccess(String gw, String lock) {
        int v = getCount(gw, lock);
        if (v < CAP) setCount(gw, lock, v + 1);
    }

    public void decOnSuccess(String gw, String lock) {
        int v = getCount(gw, lock);
        if (v > 0) setCount(gw, lock, v - 1);
    }

    public int getCap() { return CAP; }
}

