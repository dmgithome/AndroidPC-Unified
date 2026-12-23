package com.hzmct.androidpc.rfid.network;

import android.content.Context;

import com.hzmct.androidpc.common.log.AppLog;
import com.hzmct.androidpc.common.network.ErrorMapper;
import com.hzmct.androidpc.common.network.HttpClientProvider;
import com.hzmct.androidpc.common.network.NetworkConfig;
import com.hzmct.androidpc.rfid.data.AbnormalLogRepository;
import com.hzmct.androidpc.rfid.data.AbnormalRecord;
import com.hzmct.androidpc.rfid.settings.RfidSettings;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 通道门未取用记录幂等上报器：免登录调用 POST /api/gate/unclaimed-records，
 * 仅在服务端明确返回 acceptedIds/duplicateIds 后标记本地 uploaded=1。
 */
public class GateUnclaimedUploader {
    private static final String TAG = "GateUnclaimedUploader";
    private static final String API = "/api/gate/unclaimed-records";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    public static final int BATCH_SIZE = 100;
    private static final long MIN_TS = 946684800000L;
    private static final long MAX_TS = 4102444800000L;
    private static final int MAX_DETAIL_LEN = 16384;

    private final Context appContext;
    private final OkHttpClient http;
    private final NetworkConfig netCfg;
    private final RfidSettings settings;
    private final AbnormalLogRepository repo;

    public GateUnclaimedUploader(Context context, AbnormalLogRepository repo, RfidSettings settings) {
        this.appContext = context.getApplicationContext();
        this.netCfg = NetworkConfig.getInstance(appContext);
        this.http = HttpClientProvider.getInstance(appContext).get(false);
        this.settings = settings;
        this.repo = repo;
    }

    /** 连续分批补传待上报的未取用记录，遇到网络或服务端失败立即停止等待下轮重试。 */
    public int drainPending(int maxBatchesPerRun) {
        if (!netCfg.isValidConfig()) return 0;
        String deviceId;
        try {
            deviceId = settings.resolveGateDeviceId(appContext);
        } catch (IllegalStateException e) {
            AppLog.w(TAG, e.getMessage());
            return 0;
        }
        String url = netCfg.getFullApiUrl(API);
        int totalConfirmed = 0;
        for (int round = 0; round < maxBatchesPerRun; round++) {
            List<AbnormalRecord> pending = repo.listPendingUnclaimed(BATCH_SIZE);
            if (pending.isEmpty()) break;

            JSONArray arr = new JSONArray();
            List<String> sentIds = new ArrayList<>(pending.size());
            for (AbnormalRecord r : pending) {
                try {
                    arr.put(buildRecordJson(r));
                    sentIds.add(r.id);
                } catch (IllegalArgumentException | JSONException e) {
                    repo.markUploadFailed(Collections.singletonList(r.id), "INVALID_LOCAL: " + e.getMessage());
                    AppLog.w(TAG, "跳过不合规的历史记录 id=" + r.id + ": " + e.getMessage());
                }
            }
            if (sentIds.isEmpty()) continue;

            try {
                JSONObject body = new JSONObject();
                body.put("deviceId", deviceId);
                body.put("records", arr);
                Set<String> confirmed = postBatch(url, body.toString());
                long now = System.currentTimeMillis();
                List<String> okIds = new ArrayList<>(confirmed.size());
                List<String> unconfirmedIds = new ArrayList<>();
                for (String id : sentIds) {
                    if (confirmed.contains(id)) okIds.add(id);
                    else unconfirmedIds.add(id);
                }
                repo.markUploaded(okIds, now);
                totalConfirmed += okIds.size();
                if (!unconfirmedIds.isEmpty()) {
                    repo.markUploadFailed(unconfirmedIds, "UPLOAD_FAILED: 服务端未确认部分记录");
                    AppLog.w(TAG, "部分记录未获服务端确认: " + unconfirmedIds.size());
                    break;
                }
                if (pending.size() < BATCH_SIZE) break;
                try {
                    Thread.sleep(150);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            } catch (IOException | JSONException e) {
                repo.markUploadFailed(sentIds, "UPLOAD_FAILED: " + e.getMessage());
                AppLog.w(TAG, "上报通道门未取用记录失败，待重试: " + e.getMessage());
                break;
            }
        }
        if (totalConfirmed > 0) {
            AppLog.i(TAG, "本轮成功上报未取用记录: " + totalConfirmed + " 条");
        }
        return totalConfirmed;
    }

    private Set<String> postBatch(String url, String payload) throws IOException, JSONException {
        Request req = new Request.Builder()
                .url(url)
                .post(RequestBody.create(payload, JSON))
                .addHeader("Content-Type", "application/json")
                .build();
        try (Response resp = http.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                throw new IOException(ErrorMapper.mapHttp(resp.code(), resp.message()));
            }
            if (resp.body() == null) {
                throw new IOException("上报接口响应为空");
            }
            return parseConfirmedIds(resp.body().string());
        }
    }

    static JSONObject buildRecordJson(AbnormalRecord r) throws JSONException {
        if (r == null) throw new IllegalArgumentException("record 为空");
        String eventId = r.id == null ? "" : r.id.trim();
        if (eventId.isEmpty() || eventId.length() > 64) {
            throw new IllegalArgumentException("eventId 无效");
        }
        if (r.batchId < 0) throw new IllegalArgumentException("batchId 无效");
        String rfid = r.rfid == null ? "" : r.rfid.trim();
        if (!StockApiClient.isValidGateTag(rfid)) {
            throw new IllegalArgumentException("rfid 格式无效: " + rfid);
        }
        if (r.timestamp < MIN_TS || r.timestamp > MAX_TS) {
            throw new IllegalArgumentException("timestamp 超出范围: " + r.timestamp);
        }

        JSONObject item = new JSONObject();
        item.put("eventId", eventId);
        item.put("batchId", r.batchId);
        item.put("rfid", rfid);
        item.put("detectedTs", r.timestamp);

        String detailRaw = r.detailJson == null ? "" : r.detailJson.trim();
        if (!detailRaw.isEmpty() && detailRaw.length() <= MAX_DETAIL_LEN) {
            item.put("detailJson", detailRaw);
        }
        if (!detailRaw.isEmpty() && detailRaw.startsWith("{")) {
            try {
                JSONObject detail = new JSONObject(detailRaw);
                putIfText(item, "name", detail.optString("name", ""), 255);
                putIfText(item, "code", detail.optString("code", ""), 255);
                putIfText(item, "spec", detail.optString("spec", ""), 255);
                putIfText(item, "manufacturer", detail.optString("manufacturer", ""), 255);
                putIfText(item, "unit", detail.optString("unit", ""), 64);
                putIfText(item, "batch", detail.optString("batch", ""), 255);
                if (detail.has("silentRecordOnly") && !detail.isNull("silentRecordOnly")) {
                    item.put("silentRecordOnly", detail.optBoolean("silentRecordOnly", false));
                }
                int batchCount = detail.optInt("batchInStockCount", 1);
                if (batchCount >= 1) item.put("batchInStockCount", batchCount);
                int suppressed = detail.optInt("cooldownSuppressedCount", 0);
                if (suppressed >= 0) item.put("cooldownSuppressedCount", suppressed);
            } catch (JSONException ignore) {
                // 历史 records.json 中的旧格式 detailJson 无法按对象解析时，仅保留基础字段由后端补查。
            }
        }
        return item;
    }

    private static void putIfText(JSONObject target, String key, String value, int maxLen) throws JSONException {
        if (value == null) return;
        String trimmed = value.trim();
        if (!trimmed.isEmpty() && trimmed.length() <= maxLen && !"null".equalsIgnoreCase(trimmed)) {
            target.put(key, trimmed);
        }
    }

    static Set<String> parseConfirmedIds(String responseJson) throws JSONException, IOException {
        JSONObject root = new JSONObject(responseJson);
        if (root.getInt("status") != 200) {
            throw new IOException(root.optString("message", "上报未取用记录失败"));
        }
        JSONObject data = root.getJSONObject("data");
        Set<String> confirmed = new HashSet<>();
        addStringArray(data.getJSONArray("acceptedIds"), confirmed);
        addStringArray(data.getJSONArray("duplicateIds"), confirmed);
        return confirmed;
    }

    private static void addStringArray(JSONArray arr, Set<String> out) throws JSONException {
        for (int i = 0; i < arr.length(); i++) {
            String id = arr.getString(i);
            if (id != null && !id.isEmpty()) out.add(id);
        }
    }
}
