package com.hzmct.androidpc.rfid.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import com.hzmct.androidpc.common.log.AppLog;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.core.MiniRfidClient;
import com.hzmct.androidpc.rfid.core.RfidBatchCollector;
import com.hzmct.androidpc.rfid.core.TagInfo;
import com.hzmct.androidpc.rfid.core.GpoController;
import com.hzmct.androidpc.rfid.core.LocalAudioPlayer;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;
import com.hzmct.androidpc.rfid.network.StockApiClient;
import com.hzmct.androidpc.rfid.network.model.StockResult;
import com.hzmct.androidpc.rfid.data.LastBatchRepository;
import com.hzmct.androidpc.rfid.settings.RfidSettings;

import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 后台前台化服务：常驻监听 RFID，按结束标记处理一批 EPC。
 */
public class RfidMonitorService extends Service {
    private static final String TAG = "RfidMonitorService";
    private static final String CHANNEL_ID = "rfid_monitor";
    private static final int NOTIFY_ID = 0x1019;

    private MiniRfidClient rfidClient;
    private RfidBatchCollector batchCollector;
    private RfidSettings settings;
    private ExecutorService worker;
    private GpoController gpoController;
    private LocalAudioPlayer audio;
    private AbnormalLogRepository logRepo;
    private StockApiClient stockApi;
    private LastBatchRepository lastBatchRepo;
    private java.util.concurrent.ScheduledExecutorService pingScheduler;
    private android.content.BroadcastReceiver settingsReceiver;
    public static final String ACTION_GPO_PULSE = "com.hzmct.androidpc.action.GPO_PULSE";
    public static final String EXTRA_GPO_PORT = "gpo_port";
    public static final String EXTRA_DURATION_MS = "duration_ms";
    private android.content.BroadcastReceiver commandReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        settings = new RfidSettings(this);
        rfidClient = new MiniRfidClient();
        batchCollector = new RfidBatchCollector();
        worker = Executors.newSingleThreadExecutor();
        pingScheduler = Executors.newSingleThreadScheduledExecutor();

        rfidClient.setTagReadCallback(this::onTagRead);
        rfidClient.setBatchOverCallback(this::onBatchOver);
        batchCollector.setBatchListener(this::onBatchCompleted);

        gpoController = new GpoController(rfidClient);
        audio = new LocalAudioPlayer(this);
        logRepo = new AbnormalLogRepository(this);
        stockApi = new StockApiClient(this);
        lastBatchRepo = new LastBatchRepository(this);

        commandReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                if (ACTION_GPO_PULSE.equals(intent.getAction())) {
                    int port = intent.getIntExtra(EXTRA_GPO_PORT, 1);
                    int dur = intent.getIntExtra(EXTRA_DURATION_MS, 800);
                    gpoController.pulse(port, dur);
                }
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(ACTION_GPO_PULSE);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(commandReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(commandReceiver, f);
            }
        } catch (Throwable t) { AppLog.w(TAG, "registerReceiver(commandReceiver) failed", t); }

        // 监听报警设置变更：用于更新心跳轮询间隔
        settingsReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                if ("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED".equals(intent.getAction())) {
                    rescheduleHeartbeat();
                }
            }
        };
        android.content.IntentFilter sf = new android.content.IntentFilter("com.hzmct.androidpc.ALERT_SETTINGS_CHANGED");
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(settingsReceiver, sf, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(settingsReceiver, sf);
            }
        } catch (Throwable t) { AppLog.w(TAG, "registerReceiver(settingsReceiver) failed", t); }

        createForeground();
        AppLog.i(TAG, "Service created");

        // 启动心跳探测：独立心跳间隔（默认60s）
        rescheduleHeartbeat();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 按设置尝试连接并保持监听（不主动下发盘点指令）
        if (settings.isMonitorEnabled()) {
            ensureConnectedAndListening();
        } else {
            AppLog.w(TAG, "Monitor disabled in settings");
        }
        return START_STICKY;
    }

    private void rfidHeartbeatProbe() {
        try {
            // 未配置直接报告离线
            String ip = settings.getDeviceIp();
            int port = settings.getDevicePort();
            if (ip == null || ip.isEmpty() || port <= 0) {
                updateRfidOnlineByWindow("", "not_configured");
                showToast("RFID 未配置或端口无效，请在设置中填写 IP/端口");
                return;
            }
            if (!rfidClient.isConnected()) {
                // 尝试重连，但在线评估按窗口规则
                ensureConnectedAndListening();
                updateRfidOnlineByWindow("", "not_connected");
                showToast("RFID 未连接，正在尝试重连…");
                return;
            }
            boolean ok = rfidClient.ping();
            if (ok) {
                touchRfidLastSeen();
                updateRfidOnlineByWindow("ping", "");
            } else {
                updateRfidOnlineByWindow("", "ping_failed");
                showToast("RFID 心跳失败，请检查设备与网络");
            }
        } catch (Throwable ignore) {}
    }

    private void ensureConnectedAndListening() {
        final String ip = settings.getDeviceIp();
        final int port = settings.getDevicePort();
        final int antenna = settings.getAntennaMask();

        if (ip == null || ip.isEmpty()) {
            AppLog.w(TAG, "RFID device IP not set");
            try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(getApplicationContext()).logRfid(false, "not_configured"); } catch (Throwable ignore) {}
            return;
        }

        if (!rfidClient.isConnected()) {
            AppLog.i(TAG, "尝试连接 RFID 设备: " + ip + ":" + port);
            rfidClient.connect(ip, port, new MiniRfidClient.ConnectCallback() {
                @Override
                public void onConnected(String message) {
                    AppLog.i(TAG, "RFID connected: " + message);
                    touchRfidLastSeen();
                    updateRfidOnlineByWindow("connect", "");
                    showToast("RFID 连接成功");
                }

                @Override
                public void onConnectFailed(String error) {
                    AppLog.e(TAG, "RFID connect failed: " + error + ", target=" + ip + ":" + port);
                    updateRfidOnlineByWindow("", "connectFailed");
                    showToast("RFID 连接失败: " + error + " (" + ip + ":" + port + ")");
                }

                @Override
                public void onDisconnected(String message) {
                    AppLog.w(TAG, "RFID disconnected: " + message);
                    updateRfidOnlineByWindow("", "disconnected");
                    showToast("RFID 已断开: " + message);
                }
            });
        } else {
            updateRfidOnlineByWindow("check", "");
        }
    }

    private void onTagRead(TagInfo tag) {
        batchCollector.onTagReported(tag);
        // EPC 上报视为设备有返回：更新lastSeen并依据窗口评估在线
        touchRfidLastSeen();
        updateRfidOnlineByWindow("epc", "");
    }

    private void onBatchOver() {
        batchCollector.onBatchOver();
    }

    private void onBatchCompleted(Set<String> epcs) {
        if (epcs == null || epcs.isEmpty()) return;
        // 异步处理批次（后续接入业务 API + GPO + 异常记录）
        worker.execute(() -> processBatch(epcs));
    }

    private void touchRfidLastSeen() {
        try {
            android.content.SharedPreferences sp = getSharedPreferences("OnlineStatePrefs", MODE_PRIVATE);
            sp.edit().putLong("rfid_last_seen_ms", System.currentTimeMillis()).apply();
        } catch (Throwable ignore) {}
    }

    private void updateRfidOnlineByWindow(String causeIfOnline, String causeIfOffline) {
        try {
            com.hzmct.androidpc.settings.AlertSettings as = new com.hzmct.androidpc.settings.AlertSettings(this);
            int winSec = Math.max(1, as.getOfflineAlertDelaySec());
            long now = System.currentTimeMillis();
            android.content.SharedPreferences sp = getSharedPreferences("OnlineStatePrefs", MODE_PRIVATE);
            long last = sp.getLong("rfid_last_seen_ms", 0L);
            boolean online = last > 0 && (now - last) < winSec * 1000L;
            boolean prev = sp.getBoolean("rfid_online", false);
            if (online != prev) {
                com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(getApplicationContext())
                        .logRfid(online, online ? (causeIfOnline == null ? "window" : causeIfOnline)
                                : (causeIfOffline == null ? "timeout" : causeIfOffline));
            } else {
                // 刷新报警器激活态（延时门控）
                try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
            }
        } catch (Throwable ignore) {}
    }

    private void rescheduleHeartbeat() {
        try {
            int sec = Math.max(5, new com.hzmct.androidpc.settings.AlertSettings(this).getRfidHeartbeatIntervalSec());
            if (pingScheduler != null) {
                try { pingScheduler.shutdownNow(); } catch (Throwable ignore) {}
            }
            pingScheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
            pingScheduler.scheduleAtFixedRate(this::rfidHeartbeatProbe, 5_000L, sec * 1000L, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            AppLog.w(TAG, "rescheduleHeartbeat error", t);
        }
    }

    private void processBatch(Set<String> epcs) {
        AppLog.i(TAG, "Process batch size=" + epcs.size());
        if (epcs == null || epcs.isEmpty()) return;
        try {
            long batchId = nextBatchId();
            String[] arr = epcs.stream().map(this::normalizeRfid).toArray(String[]::new);
            com.hzmct.androidpc.rfid.network.StockApiClient.BatchResult br = stockApi.queryByBarcodes(arr);

            boolean hasTake = !br.take.isEmpty();
            boolean hasReturn = !br.ret.isEmpty();

            if (hasTake && !hasReturn) {
                // 仅 takelist → 只脉冲 GPO1
                gpoController.pulse(1, settings.getGpo1PulseMs());
                audio.play(LocalAudioPlayer.AlertType.TAKE);
            } else if (hasTake && hasReturn) {
                // 同时存在 → 同时脉冲，时长取 GPO1 时长
                gpoController.pulseBoth(1, 2, settings.getGpo1PulseMs());
                // 可选播放：任选其一
                audio.play(LocalAudioPlayer.AlertType.TAKE);
            } else if (!hasTake && hasReturn) {
                // 仅 returnlist → 只脉冲 GPO2
                gpoController.pulse(2, settings.getGpo2PulseMs());
                audio.play(LocalAudioPlayer.AlertType.RETURN);
            } else {
                // 两者都空 → 仅记录异常（如未入库或其他分类异常）
            }

            // 按要求落异常记录（中文标题）
            long nowTs = System.currentTimeMillis();
            // takelist 记录为“未取用”
            if (hasTake) {
                for (String bc : br.take) {
                    AbnormalRecord rec = new AbnormalRecord();
                    rec.batchId = batchId;
                    rec.timestamp = nowTs;
                    rec.rfid = bc;
                    rec.action = AbnormalRecord.ActionGuess.TAKE;
                    rec.errorType = AbnormalRecord.ErrorType.TAKELIST_EVENT;
                    rec.title = "未取用";
                    rec.detailJson = br.rawJson;
                    rec.unread = true;
                    logRepo.add(rec);
                }
            }
            // 未入库（notInStockData）记录
            if (!br.notInStock.isEmpty()) {
                for (String bc : br.notInStock) {
                    AbnormalRecord rec = new AbnormalRecord();
                    rec.batchId = batchId;
                    rec.timestamp = nowTs;
                    rec.rfid = normalizeRfid(bc);
                    rec.action = AbnormalRecord.ActionGuess.UNKNOWN;
                    rec.errorType = AbnormalRecord.ErrorType.TAKELIST_EVENT; // 复用枚举，或后续扩展新枚举
                    rec.title = "未入库";
                    rec.detailJson = br.rawJson;
                    rec.unread = true;
                    logRepo.add(rec);
                }
            } else if (!hasTake && !hasReturn) {
                // 其他情况：写入一条分类异常汇总
                AbnormalRecord rec = new AbnormalRecord();
                rec.batchId = batchId;
                rec.timestamp = nowTs;
                rec.rfid = "";
                rec.action = AbnormalRecord.ActionGuess.UNKNOWN;
                rec.errorType = AbnormalRecord.ErrorType.TAKELIST_EVENT;
                rec.title = "分类异常";
                rec.detailJson = br.rawJson;
                rec.unread = true;
                logRepo.add(rec);
            }

            // 保存最近批次分组，供管理页展示
            LastBatchRepository.LastBatch lb = new LastBatchRepository.LastBatch();
            lb.timestamp = System.currentTimeMillis();
            lb.take.addAll(br.take);
            lb.ret.addAll(br.ret);
            lb.notInStock.addAll(br.notInStock);
            lb.error.addAll(br.error);
            lb.raw = br.rawJson;
            lastBatchRepo.save(lb);
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            boolean isTimeout = msg.toLowerCase().contains("timeout");
            if (isTimeout) {
                long now = System.currentTimeMillis();
                long batchId = nextBatchId();
                for (String bc : epcs) {
                    AbnormalRecord rec = new AbnormalRecord();
                    rec.batchId = batchId;
                    rec.timestamp = now;
                    rec.rfid = normalizeRfid(bc);
                    rec.action = AbnormalRecord.ActionGuess.UNKNOWN;
                    rec.errorType = AbnormalRecord.ErrorType.NETWORK_TIMEOUT;
                    rec.title = "网络超时";
                    rec.detailJson = msg;
                    rec.unread = true;
                    logRepo.add(rec);
                }
                AppLog.e(TAG, "Network timeout for batch: " + msg);
            } else {
                AppLog.e(TAG, "Batch query failed", e);
            }
        }
    }

    private long nextBatchId() {
        android.content.SharedPreferences sp = getSharedPreferences("rfid_batch", MODE_PRIVATE);
        long id = sp.getLong("last_id", 1000L);
        long next = id + 1;
        sp.edit().putLong("last_id", next).apply();
        return next;
    }

    private String normalizeRfid(String r) {
        if (r == null) return null;
        if (r.length() == 20 && r.endsWith("00") && r.matches("\\d{20}")) {
            return r.substring(0, 18);
        }
        return r;
    }

    private void createForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "RFID监控", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("后台运行，监听RFID事件");
            if (nm != null) nm.createNotificationChannel(ch);
        }
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("RFID 监控已启用")
                .setContentText("正在监听设备上传的标签")
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setOngoing(true)
                .build();
        startForeground(NOTIFY_ID, notification);
    }

    /** 在主线程显示 Toast，避免服务线程直接调用导致异常。 */
    private void showToast(String msg) {
        try {
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.post(() -> android.widget.Toast.makeText(getApplicationContext(), msg, android.widget.Toast.LENGTH_SHORT).show());
        } catch (Throwable ignore) {}
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try { if (worker != null) worker.shutdown(); } catch (Exception ignored) {}
        try { if (rfidClient != null) rfidClient.disconnect(); } catch (Exception ignored) {}
        try { if (commandReceiver != null) unregisterReceiver(commandReceiver); } catch (Exception ignored) {}
        try { if (settingsReceiver != null) unregisterReceiver(settingsReceiver); } catch (Exception ignored) {}
        try { if (pingScheduler != null) pingScheduler.shutdownNow(); } catch (Throwable ignore) {}
        AppLog.i(TAG, "Service destroyed");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
