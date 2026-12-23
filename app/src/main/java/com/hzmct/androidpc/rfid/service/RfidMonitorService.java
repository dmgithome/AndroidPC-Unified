package com.hzmct.androidpc.rfid.service;

import com.pda.hcw.rfid.EpcFormatter;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.hzmct.androidpc.common.log.AppLog;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.rfid.core.MiniRfidClient;
import com.hzmct.androidpc.rfid.core.RfidBatchCollector;
import com.hzmct.androidpc.rfid.core.TagInfo;
import com.hzmct.androidpc.rfid.core.GpoController;
import com.hzmct.androidpc.rfid.core.LocalAudioPlayer;
import com.hzmct.androidpc.rfid.core.UnclaimedAlertDeduplicator;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;
import com.hzmct.androidpc.rfid.network.GateUnclaimedUploader;
import com.hzmct.androidpc.rfid.network.StockApiClient;
import com.hzmct.androidpc.rfid.network.model.StockResult;
import com.hzmct.androidpc.rfid.data.LastBatchRepository;
import com.hzmct.androidpc.rfid.settings.RfidSettings;
import com.hzmct.androidpc.settings.AlertSettings;
import com.hzmct.androidpc.smartlock.util.OnlineEventLogger;

import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 后台前台化服务：常驻监听 RFID，按结束标记处理一批 EPC。
 */
public class RfidMonitorService extends Service {
    private static final String TAG = "RfidMonitorService";
    private static final String CHANNEL_ID = "rfid_monitor";
    private static final int NOTIFY_ID = 0x1019;

    private volatile boolean destroyed;
    // 连接回调、定时检测结果与读卡事件均在主线程按顺序处理。
    private final Handler main = new Handler(Looper.getMainLooper());
    private MiniRfidClient rfidClient;
    private boolean connecting;
    private boolean probing;
    private String readerAddress = "";
    private long lastReplyElapsed = -1;
    private OnlineEventLogger events;
    private AlertSettings alertSettings;
    private final Runnable markOfflineAfterGrace = () -> {
        if (monitoringEnabled()) events.logRfid(readerAddress, false, "timeout");
    };
    private RfidSettings settings;
    private ExecutorService worker;
    private GpoController gpoController;
    private LocalAudioPlayer audio;
    private AbnormalLogRepository logRepo;
    private StockApiClient stockApi;
    private GateUnclaimedUploader unclaimedUploader;
    private ScheduledExecutorService uploadScheduler;
    private final AtomicBoolean uploadRunning = new AtomicBoolean(false);
    private LastBatchRepository lastBatchRepo;
    private final UnclaimedAlertDeduplicator alertDeduplicator = new UnclaimedAlertDeduplicator();
    private ScheduledExecutorService pingScheduler;
    private ScheduledFuture<?> heartbeat;
    private android.content.BroadcastReceiver settingsReceiver;
    public static final String ACTION_GPO_PULSE = "com.hzmct.androidpc.action.GPO_PULSE";
    public static final String EXTRA_GPO_PORT = "gpo_port";
    public static final String EXTRA_DURATION_MS = "duration_ms";
    private android.content.BroadcastReceiver commandReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        settings = new RfidSettings(this);
        events = OnlineEventLogger.get(this);
        events.resetRfidObservation();
        alertSettings = new AlertSettings(this);
        worker = Executors.newSingleThreadExecutor();

        audio = new LocalAudioPlayer(this);
        logRepo = new AbnormalLogRepository(this);
        stockApi = new StockApiClient(this);
        unclaimedUploader = new GateUnclaimedUploader(this, logRepo, settings);
        uploadScheduler = Executors.newSingleThreadScheduledExecutor();
        lastBatchRepo = new LastBatchRepository(this);

        commandReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !monitoringEnabled()) return;
                if (ACTION_GPO_PULSE.equals(intent.getAction()) && isCurrent(rfidClient)) {
                    int port = intent.getIntExtra(EXTRA_GPO_PORT, 1);
                    int dur = intent.getIntExtra(EXTRA_DURATION_MS, 800);
                    gpoController.pulse(port, dur);
                }
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(ACTION_GPO_PULSE);
        try {
            androidx.core.content.ContextCompat.registerReceiver(this, commandReceiver, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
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
            androidx.core.content.ContextCompat.registerReceiver(this, settingsReceiver, sf, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Throwable t) { AppLog.w(TAG, "registerReceiver(settingsReceiver) failed", t); }

        createForeground();
        uploadScheduler.scheduleWithFixedDelay(this::runUploadDrain, 2, 60, TimeUnit.SECONDS);
        AppLog.i(TAG, "Service created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!monitoringEnabled()) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (pingScheduler == null) rescheduleHeartbeat();
        rfidHeartbeatProbe();
        return START_STICKY;
    }

    private void rfidHeartbeatProbe() {
        if (!monitoringEnabled()) return;
        String configured = settings.getReaderAddress();
        if (!configured.equals(readerAddress)) {
            releaseReader();
            readerAddress = configured;
            lastReplyElapsed = -1;
            main.removeCallbacks(markOfflineAfterGrace);
        }
        if (configured.isEmpty() || connecting) return;
        if (rfidClient == null || !rfidClient.isConnected()) {
            connectReader();
        } else {
            probe(rfidClient);
        }
    }

    private boolean monitoringEnabled() {
        return !destroyed && settings.isMonitorEnabled();
    }

    private boolean monitoringAddress(String address) {
        return monitoringEnabled() && address.equals(settings.getReaderAddress());
    }

    private boolean isCurrent(MiniRfidClient reader) {
        return reader != null && reader == rfidClient && monitoringAddress(readerAddress);
    }

    private boolean finishConnectionAttempt(MiniRfidClient reader) {
        if (reader != rfidClient) return false;
        connecting = false;
        return monitoringAddress(readerAddress);
    }

    private void releaseReader() {
        MiniRfidClient previous = rfidClient;
        GpoController previousGpo = gpoController;
        rfidClient = null;
        gpoController = null;
        connecting = false;
        probing = false;
        if (previousGpo != null) previousGpo.cancel();
        if (previous != null) previous.disconnect();
    }

    private void connectReader() {
        releaseReader();
        MiniRfidClient reader = new MiniRfidClient();
        rfidClient = reader;
        connecting = true;
        GpoController output = new GpoController(reader);
        gpoController = output;
        String address = readerAddress;
        RfidBatchCollector batches = new RfidBatchCollector();
        batches.setBatchListener(epcs -> {
            if (!epcs.isEmpty()) worker.execute(() -> processBatch(epcs, address, output));
        });
        reader.setTagReadCallback(tag -> {
            if (!isCurrent(reader)) return;
            recordReply("epc");
            batches.onTagReported(tag);
        });
        reader.setBatchOverCallback(() -> {
            if (!isCurrent(reader)) return;
            recordReply("epc_over");
            batches.onBatchOver();
        });
        reader.connect(settings.getDeviceIp().trim(), settings.getDevicePort(), new MiniRfidClient.ConnectCallback() {
            @Override public void onConnected(String message) {
                if (!finishConnectionAttempt(reader)) {
                    reader.disconnect();
                    return;
                }
                // TCP 接通后立即查询，收到读写器应答才算在线。
                probe(reader);
            }

            @Override public void onConnectFailed(String error) {
                if (!finishConnectionAttempt(reader)) return;
                AppLog.w(TAG, "RFID 连接失败 " + address + " " + error);
                recordFailure("connectFailed");
            }

            @Override public void onDisconnected(String message) {
                if (!finishConnectionAttempt(reader)) return;
                AppLog.w(TAG, "RFID 连接已断开 " + address);
                recordFailure("disconnected");
            }
        });
    }

    private void probe(MiniRfidClient reader) {
        if (probing) return;
        probing = true;
        pingScheduler.execute(() -> {
            boolean ok = reader.ping();
            main.post(() -> {
                if (reader != rfidClient) return;
                probing = false;
                if (!monitoringAddress(readerAddress)) return;
                if (ok && reader.isConnected()) recordReply("ping");
                else recordFailure("ping_failed");
            });
        });
    }

    private void recordReply(String cause) {
        main.removeCallbacks(markOfflineAfterGrace);
        lastReplyElapsed = SystemClock.elapsedRealtime();
        events.logRfid(readerAddress, true, cause);
    }

    private void recordFailure(String cause) {
        main.removeCallbacks(markOfflineAfterGrace);
        long graceMs = Math.max(1, alertSettings.getOfflineAlertDelaySec()) * 1000L;
        long remaining = graceMs - (SystemClock.elapsedRealtime() - lastReplyElapsed);
        if (lastReplyElapsed >= 0 && remaining > 0) {
            main.postDelayed(markOfflineAfterGrace, remaining);
        } else {
            events.logRfid(readerAddress, false, cause);
        }
    }

    private void rescheduleHeartbeat() {
        if (!monitoringEnabled()) return;
        if (heartbeat != null) heartbeat.cancel(false);
        if (pingScheduler == null) pingScheduler = Executors.newSingleThreadScheduledExecutor();
        int sec = Math.max(5, alertSettings.getRfidHeartbeatIntervalSec());
        heartbeat = pingScheduler.scheduleWithFixedDelay(() -> main.post(this::rfidHeartbeatProbe),
                sec, sec, TimeUnit.SECONDS);
    }

    private void processBatch(Set<String> epcs, String address, GpoController output) {
        if (epcs == null || epcs.isEmpty() || !monitoringAddress(address)) return;
        long batchId = nextBatchId();
        String[] arr = epcs.stream().map(EpcFormatter::normalizeOnReceive).distinct().toArray(String[]::new);
        StockApiClient.BatchResult br;
        try {
            br = stockApi.queryByBarcodes(arr);
        } catch (Exception e) {
            if (!monitoringAddress(address)) return;
            long now = System.currentTimeMillis();
            boolean timeout = e instanceof java.io.InterruptedIOException;
            for (String rfid : arr) {
                AbnormalRecord record = new AbnormalRecord();
                record.batchId = batchId;
                record.timestamp = now;
                record.rfid = rfid;
                record.action = AbnormalRecord.ActionGuess.UNKNOWN;
                record.errorType = timeout ? AbnormalRecord.ErrorType.NETWORK_TIMEOUT : AbnormalRecord.ErrorType.QUERY_FAILED;
                record.title = timeout ? "网络超时" : "库存查询失败";
                record.detailJson = e.getMessage();
                record.unread = true;
                logRepo.add(record);
            }
            AppLog.e(TAG, "库存查询失败", e);
            return;
        }
        if (!monitoringAddress(address)) return;
        try {
            if (!br.invalidTags.isEmpty()) {
                AppLog.w(TAG, "本批剥离不合规杂标签 " + br.invalidTags.size() + " 个，未影响其余标签查询");
            }
            // 新业务逻辑：
            // 1. 有任意耗材在 inStockList（在库/未取用）：按院内码短时冷却去重；
            //    若存在冷却期外的新未取用标签，则记录"未取用"，非静默模式时触发 GPO1 脉冲和本机警示音。
            // 2. 所有耗材都在 takenList（已取用）：非静默模式时触发 GPO2 脉冲（归还）与提示音，不记录异常。
            // 3. 其他情况（notInStock/consumed/usedReturn）不做处理。
            boolean silentOnly = settings.isSilentRecordOnly();
            StockResult.Action action = br.action();
            if (action == StockResult.Action.TAKE) {
                int cooldownSec = settings.getAlertCooldownSec();
                UnclaimedAlertDeduplicator.FilterResult filtered = alertDeduplicator.filterAndRecord(
                        br.inStock, SystemClock.elapsedRealtime(), cooldownSec);
                if (!filtered.hasFresh()) {
                    AppLog.i(TAG, "未取用标签均在冷却期内(" + cooldownSec + "s)，抑制重复报警与记录: count=" + filtered.suppressedTags.size());
                } else {
                    if (silentOnly) {
                        AppLog.i(TAG, "静默记录模式已开启，仅记录未取用异常不触发声光报警: count=" + filtered.freshTags.size());
                    } else {
                        output.pulse(1, settings.getGpo1PulseMs());
                        audio.play(LocalAudioPlayer.AlertType.TAKE);
                    }

                    // 仅记录冷却期外的 inStockList 标签为"未取用"，精简每条 detailJson 避免重复存整批 JSON
                    long nowTs = System.currentTimeMillis();
                    for (String bc : filtered.freshTags) {
                        AbnormalRecord rec = new AbnormalRecord();
                        rec.batchId = batchId;
                        rec.timestamp = nowTs;
                        rec.rfid = bc;
                        rec.action = AbnormalRecord.ActionGuess.TAKE;
                        rec.errorType = AbnormalRecord.ErrorType.TAKELIST_EVENT;
                        rec.title = "未取用";
                        rec.detailJson = buildRecordDetail(bc, br.items.get(bc), silentOnly, br.inStock.size(), filtered.suppressedTags.size());
                        rec.unread = true;
                        logRepo.add(rec);
                    }
                    triggerUploadNow();
                }
            } else if (action == StockResult.Action.RETURN) {
                // 都已取用 → 非静默模式时 GPO2 脉冲（归还），不记录
                if (!silentOnly) {
                    output.pulse(2, settings.getGpo2PulseMs());
                    audio.play(LocalAudioPlayer.AlertType.RETURN);
                }
            }
            // 其他情况（notInStock/consumed/usedReturn）不做处理

            // 保存最近批次分组，供管理页展示（inStock=未取用/在库，taken=已取用）
            LastBatchRepository.LastBatch lb = new LastBatchRepository.LastBatch();
            lb.timestamp = System.currentTimeMillis();
            lb.inStock.addAll(br.inStock);
            lb.taken.addAll(br.taken);
            lb.take.addAll(br.taken);
            lb.ret.addAll(br.inStock);
            lb.notInStock.addAll(br.notInStock);
            lb.error.addAll(br.consumed);
            lb.error.addAll(br.usedReturn);
            lb.raw = br.rawJson;
            lastBatchRepo.save(lb);
        } catch (Exception e) {
            AppLog.e(TAG, "保存或处理库存批次失败", e);
        }
    }

    private static String buildRecordDetail(String rfid, StockApiClient.ConsumableMeta meta,
                                            boolean silentOnly, int batchInStockCount, int suppressedCount) {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("rfid", rfid);
            o.put("status", "inStock");
            if (meta != null) {
                if (!meta.name.isEmpty()) o.put("name", meta.name);
                if (!meta.spec.isEmpty()) o.put("spec", meta.spec);
                if (!meta.code.isEmpty()) o.put("code", meta.code);
                if (!meta.manufacturer.isEmpty()) o.put("manufacturer", meta.manufacturer);
                if (!meta.unit.isEmpty()) o.put("unit", meta.unit);
                if (!meta.batch.isEmpty()) o.put("batch", meta.batch);
            }
            o.put("silentRecordOnly", silentOnly);
            o.put("batchInStockCount", batchInStockCount);
            if (suppressedCount > 0) o.put("cooldownSuppressedCount", suppressedCount);
            return o.toString();
        } catch (Exception ignore) {
            return "{\"rfid\":\"" + rfid + "\",\"status\":\"inStock\"}";
        }
    }

    private long nextBatchId() {
        android.content.SharedPreferences sp = getSharedPreferences("rfid_batch", MODE_PRIVATE);
        long id = sp.getLong("last_id", 1000L);
        long next = id + 1;
        sp.edit().putLong("last_id", next).commit();
        return next;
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

    private void triggerUploadNow() {
        if (destroyed || uploadScheduler == null || uploadScheduler.isShutdown()) return;
        uploadScheduler.execute(this::runUploadDrain);
    }

    private void runUploadDrain() {
        if (destroyed || !uploadRunning.compareAndSet(false, true)) return;
        try {
            // 每轮最多补传 100 批（10,000 条），避免长时间占用单线程队列。
            unclaimedUploader.drainPending(100);
        } finally {
            uploadRunning.set(false);
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        super.onDestroy();
        try { if (worker != null) worker.shutdownNow(); } catch (Exception ignored) {}
        try { if (uploadScheduler != null) uploadScheduler.shutdownNow(); } catch (Exception ignored) {}
        try { if (audio != null) audio.release(); } catch (Exception ignored) {}
        alertDeduplicator.clear();
        releaseReader();
        main.removeCallbacksAndMessages(null);
        events.resetRfidObservation();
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
