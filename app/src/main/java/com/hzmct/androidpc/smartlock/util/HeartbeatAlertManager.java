package com.hzmct.androidpc.smartlock.util;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.util.Log;

import com.hzmct.androidpc.settings.AlertSettings;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 简易心跳式提示音管理：离线时每秒短促蜂鸣一次；音量可配；可持续。
 */
public class HeartbeatAlertManager {
    private static final String TAG = "HeartbeatAlert";
    private final Context app;
    private final AlertSettings settings;
    private final ScheduledExecutorService scheduler;
    private ScheduledFuture<?> task;
    private volatile boolean running = false;
    private int activeVolume = -1;
    private ToneGenerator tone;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;

    public HeartbeatAlertManager(Context ctx) {
        this.app = ctx.getApplicationContext();
        this.settings = new com.hzmct.androidpc.settings.AlertSettings(app);
        this.scheduler = Executors.newSingleThreadScheduledExecutor();
        this.audioManager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
    }

    public synchronized void updateAlertState(boolean anyOffline) {
        boolean enable = settings.isSoundEnabled() && settings.isContinuousSound();
        if (anyOffline && enable) {
            int desiredVolume = Math.max(0, Math.min(100, settings.getSoundVolumePercent()));
            if (running && desiredVolume != activeVolume) {
                stop();
            }
            start();
        } else {
            stop();
        }
    }

    public synchronized void start() {
        if (running) return;
        try {
            // 请求音频焦点（短暂占用），避免被系统静音策略吞掉
            try {
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ALARM)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build())
                            .build();
                    if (audioManager != null) audioManager.requestAudioFocus(focusRequest);
                } else {
                    if (audioManager != null) audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
                }
            } catch (Throwable ignore) {}

            int vol = Math.max(0, Math.min(100, settings.getSoundVolumePercent()));
            activeVolume = vol;
            // 改用 MUSIC 流，兼容性更好
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, vol);
        } catch (Throwable t) {
            Log.w(TAG, "Tone init failed", t);
            tone = null;
        }
        task = scheduler.scheduleAtFixedRate(() -> {
            try {
                if (!settings.isSoundEnabled() || !settings.isContinuousSound()) return;
                if (tone != null) {
                    boolean ok = tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
                    if (!ok) Log.d(TAG, "tone start returned false");
                }
            } catch (Throwable ignore) {}
        }, 0, 1000, TimeUnit.MILLISECONDS);
        running = true;
        Log.i(TAG, "Heartbeat alert started");
    }

    public synchronized void stop() {
        if (!running) return;
        try { if (task != null) task.cancel(true); } catch (Throwable ignore) {}
        try { if (tone != null) tone.release(); } catch (Throwable ignore) {}
        try {
            if (audioManager != null) {
                if (android.os.Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                    audioManager.abandonAudioFocusRequest(focusRequest);
                } else {
                    audioManager.abandonAudioFocus(null);
                }
            }
        } catch (Throwable ignore) {}
        task = null; tone = null; running = false; activeVolume = -1;
        Log.i(TAG, "Heartbeat alert stopped");
    }
}
