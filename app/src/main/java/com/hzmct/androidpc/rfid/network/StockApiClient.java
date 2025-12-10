package com.hzmct.androidpc.rfid.network;

import android.content.Context;
import com.hzmct.androidpc.common.log.AppLog;

import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.network.NetworkConfig;
import com.hzmct.androidpc.rfid.network.model.StockResult;
import com.hzmct.androidpc.common.network.HttpClientProvider;
import com.hzmct.androidpc.common.network.ErrorMapper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class StockApiClient {
    private static final String TAG = "StockApiClient";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final String API = "/api/stock/getConsumeOrReturnConsumablesByBarcode";

    private final Context context;
    private final OkHttpClient http;
    private final NetworkConfig netCfg;

    public StockApiClient(Context ctx) {
        this.context = ctx.getApplicationContext();
        this.netCfg = NetworkConfig.getInstance(context);
        // 业务接口需要携带鉴权头
        this.http = HttpClientProvider.getInstance(context).get(true);
    }

    public StockResult queryByBarcode(String rfid) throws IOException, JSONException {
        // 规范化RFID（某些设备多两个0）
        rfid = normalizeRfid(rfid);
        // 单条调用：内部按批量接口发送 dataList=[rfid]
        BatchResult br = queryByBarcodes(new String[]{rfid});
        StockResult.Action action;
        if (br.taken.contains(rfid)) action = StockResult.Action.TAKE;
        else if (br.inStock.contains(rfid)) action = StockResult.Action.RETURN;
        else action = StockResult.Action.UNKNOWN;
        return new StockResult(rfid, action, br.rawJson);
    }

    public BatchResult queryByBarcodes(String[] barcodes) throws IOException, JSONException {
        String url = netCfg.getFullApiUrl(API);
        JSONObject bodyObj = new JSONObject();
        JSONArray arr = new JSONArray();
        if (barcodes != null) {
            for (String bc : barcodes) {
                if (bc != null && !bc.isEmpty()) arr.put(normalizeRfid(bc));
            }
        }
        bodyObj.put("dataList", arr);
        RequestBody body = RequestBody.create(bodyObj.toString(), JSON);

        Request.Builder rb = new Request.Builder().url(url).post(body)
                .addHeader("Content-Type", "application/json");
        // 可选：附加认证头
        SessionManager sm = SessionManager.getInstance();
        try {
            String token = sm != null && sm.getCurrentUser() != null ? sm.getCurrentUser().getToken() : null;
            if (token != null && !token.isEmpty()) {
                rb.addHeader("Authorization", "Bearer " + token);
            }
        } catch (Throwable ignore) {}

        Response resp = http.newCall(rb.build()).execute();
        if (!resp.isSuccessful()) {
            throw new IOException(ErrorMapper.mapHttp(resp.code(), resp.message()));
        }
        String respStr = resp.body() != null ? resp.body().string() : "";
        AppLog.d(TAG, "resp=" + respStr);

        return parseBatch(respStr);
    }

    private String normalizeRfid(String r) {
        if (r == null) return null;
        // 设备读取20位数字且尾部多两个0的情况，去掉尾部两个0
        if (r.length() == 20 && r.endsWith("00") && r.matches("\\d{20}")) {
            return r.substring(0, 18);
        }
        return r;
    }

    private StockResult.Action parseAction(String json, String rfid) throws JSONException {
        if (json == null || json.isEmpty()) return StockResult.Action.UNKNOWN;
        JSONObject root = new JSONObject(json);

        // 兼容 data 包裹层
        JSONObject data = root.optJSONObject("data");
        if (data != null) {
            StockResult.Action a = parseLists(data, rfid);
            if (a != null) return a;

            // 兼容 type 字段
            String type = data.optString("type", null);
            if ("consume".equalsIgnoreCase(type) || "take".equalsIgnoreCase(type)) return StockResult.Action.TAKE;
            if ("return".equalsIgnoreCase(type)) return StockResult.Action.RETURN;
        }

        StockResult.Action a = parseLists(root, rfid);
        return a != null ? a : StockResult.Action.UNKNOWN;
    }

    private StockResult.Action parseLists(JSONObject obj, String rfid) {
        JSONArray take = obj.optJSONArray("takeList");
        if (take == null) take = obj.optJSONArray("takelist");
        JSONArray ret = obj.optJSONArray("returnList");
        if (ret == null) ret = obj.optJSONArray("returnlist");

        boolean inTake = containsRfid(take, rfid);
        boolean inReturn = containsRfid(ret, rfid);

        // takelist 优先
        if (inTake) return StockResult.Action.TAKE;
        if (inReturn) return StockResult.Action.RETURN;

        // 若列表非空但没有匹配项，返回 UNKNOWN
        return null;
    }

    private boolean containsRfid(JSONArray arr, String rfid) {
        if (arr == null || rfid == null) return false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            String v = it.optString("rfid", null);
            if (rfid.equalsIgnoreCase(v)) return true;
        }
        return false;
    }
    public static class BatchResult {
        public final java.util.HashSet<String> taken = new java.util.HashSet<>();       // 已取用（takenList）
        public final java.util.HashSet<String> inStock = new java.util.HashSet<>();     // 在库/未取用（inStockList）
        public final java.util.HashSet<String> notInStock = new java.util.HashSet<>();  // 未入库（notInStockList）
        public final java.util.HashSet<String> consumed = new java.util.HashSet<>();    // 已消耗（consumedList）
        public final java.util.HashSet<String> usedReturn = new java.util.HashSet<>();  // 消耗退回（usedReturnList）
        public final String rawJson;
        public BatchResult(String rawJson) { this.rawJson = rawJson; }
        public boolean takenContains(String bc) { return taken.contains(bc); }
        public boolean inStockContains(String bc) { return inStock.contains(bc); }
    }

    private BatchResult parseBatch(String json) throws JSONException {
        BatchResult br = new BatchResult(json);
        if (json == null || json.isEmpty()) return br;
        JSONObject root = new JSONObject(json);
        JSONObject data = root.optJSONObject("data");
        if (data != null) {
            fillSetsFromLists(data, br);
        } else {
            fillSetsFromLists(root, br);
        }
        return br;
    }

    private void fillSetsFromLists(JSONObject obj, BatchResult br) {
        // 新版后端字段名
        JSONArray taken = obj.optJSONArray("takenList");
        JSONArray inStock = obj.optJSONArray("inStockList");
        JSONArray notIn = obj.optJSONArray("notInStockList");
        JSONArray consumed = obj.optJSONArray("consumedList");
        JSONArray usedRet = obj.optJSONArray("usedReturnList");

        putBarcodes(taken, br.taken);
        putBarcodes(inStock, br.inStock);
        putPlainArray(notIn, br.notInStock);
        putBarcodes(consumed, br.consumed);
        putBarcodes(usedRet, br.usedReturn);
    }

    private void putBarcodes(JSONArray arr, java.util.HashSet<String> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            // 根据 Apifox 定义：列表元素为对象，字段名为 rfid
            String v = it.optString("rfid", null);
            if (v != null && !v.isEmpty()) out.add(v);
        }
    }
    private void putPlainArray(JSONArray arr, java.util.HashSet<String> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, null);
            if (v != null && !v.isEmpty()) out.add(v);
        }
    }
}
