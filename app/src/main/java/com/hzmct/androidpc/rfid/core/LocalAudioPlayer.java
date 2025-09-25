package com.hzmct.androidpc.rfid.core;

import android.content.Context;
import android.util.Log;

public class LocalAudioPlayer {
    public enum AlertType { TAKE, RETURN }

    private static final String TAG = "LocalAudioPlayer";
    private final Context context;

    public LocalAudioPlayer(Context context) { this.context = context.getApplicationContext(); }

    public void play(AlertType type) {
        // 预留：后续接入 SoundPool/ExoPlayer
        Log.d(TAG, "play alert: " + type);
    }
}

