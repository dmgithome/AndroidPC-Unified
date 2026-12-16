package com.hzmct.androidpc.rfid.core;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.util.Log;

import com.hzmct.androidpc.settings.AlertSettings;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 门禁本机轻量提示音播放（使用原生 ToneGenerator，无需外部音频文件）。
 * 受 AlertSettings 声音开关与音量控制；静默记录模式开启时由上层直接跳过调用。
 */
public class LocalAudioPlayer {
    public enum AlertType { TAKE, RETURN }

    private static final String TAG = "LocalAudioPlayer";
    private final AlertSettings alertSettings;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public LocalAudioPlayer(Context context) {
        this.alertSettings = new AlertSettings(context.getApplicationContext());
    }

    public void play(AlertType type) {
        if (type == null || !alertSettings.isSoundEnabled()) {
            return;
        }
        final int vol = Math.max(0, Math.min(100, alertSettings.getSoundVolumePercent()));
        if (vol == 0 || executor.isShutdown()) {
            return;
        }
        try {
            executor.execute(() -> playToneSync(type, vol));
        } catch (java.util.concurrent.RejectedExecutionException ignore) {}
    }

    private void playToneSync(AlertType type, int vol) {
        ToneGenerator tone = null;
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, vol);
            if (type == AlertType.TAKE) {
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 260);
                Thread.sleep(320);
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 260);
                Thread.sleep(300);
            } else {
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 160);
                Thread.sleep(200);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            Log.w(TAG, "play alert failed: " + type, t);
        } finally {
            if (tone != null) {
                try { tone.release(); } catch (Throwable ignore) {}
            }
        }
    }

    public void release() {
        executor.shutdownNow();
    }
}
