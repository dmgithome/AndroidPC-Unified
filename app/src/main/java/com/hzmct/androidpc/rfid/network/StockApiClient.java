package com.hzmct.androidpc.rfid.network;

import com.pda.hcw.rfid.EpcFormatter;
import android.content.Context;

import java.util.HashSet;
import java.util.Set;
import com.hzmct.androidpc.common.network.NetworkConfig;
import com.hzmct.androidpc.rfid.network.model.StockResult;
import com.hzmct.androidpc.common.network.HttpClientProvider;
import com.hzmct.androidpc.common.network.ErrorMapper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class StockApiClient {
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final String API = "/api/stock/getConsumeOrReturnConsumablesByBarcode";

    private final OkHttpClient http;
    private final NetworkConfig netCfg;

    public StockApiClient(Context ctx) {
        Context context = ctx.getApplicationContext();
        this.netCfg = NetworkConfig.getInstance(context);
        // 业务接口需要携带鉴权头
        this.http = HttpClientProvider.getInstance(context).get(true);
    }

    public StockResult queryByBarcode(String rfid) throws IOException, JSONException {
        // 规范化RFID（某些设备多两个0）
        rfid = EpcFormatter.normalizeOnReceive(rfid);
        // 单条调用：内部按批量接口发送 dataList=[rfid]
        BatchResult br = queryByBarcodes(new String[]{rfid});
        return new StockResult(rfid, br.action(), br.rawJson);
    }

    public BatchResult queryByBarcodes(String[] barcodes) throws IOException, JSONException {
        String url = netCfg.getFullApiUrl(API);
        JSONObject bodyObj = new JSONObject();
        Set<String> requested = new HashSet<>();
        if (barcodes != null) {
            for (String barcode : barcodes) {
                if (barcode != null && !barcode.isEmpty()) requested.add(EpcFormatter.normalizeOnReceive(barcode));
            }
        }
        bodyObj.put("dataList", new JSONArray(requested));
        RequestBody body = RequestBody.create(bodyObj.toString(), JSON);

        Request.Builder rb = new Request.Builder().url(url).post(body)
                .addHeader("Content-Type", "application/json");
        try (Response response = http.newCall(rb.build()).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException(ErrorMapper.mapHttp(response.code(), response.message()));
            }
            if (response.body() == null) throw new IOException("库存接口响应为空");
            return parseBatch(response.body().string(), requested);
        }
    }


    public static class BatchResult {
        public final java.util.HashSet<String> taken = new java.util.HashSet<>();       // 已取用（takenList）
        public final java.util.HashSet<String> inStock = new java.util.HashSet<>();     // 在库/未取用（inStockList）
        public final java.util.HashSet<String> notInStock = new java.util.HashSet<>();  // 未入库（notInStockList）
        public final java.util.HashSet<String> consumed = new java.util.HashSet<>();    // 已消耗（consumedList）
        public final java.util.HashSet<String> usedReturn = new java.util.HashSet<>();  // 消耗退回（usedReturnList）
        public final String rawJson;
        public BatchResult(String rawJson) { this.rawJson = rawJson; }
        public StockResult.Action action() {
            if (!inStock.isEmpty()) return StockResult.Action.TAKE;
            if (!taken.isEmpty() && notInStock.isEmpty() && consumed.isEmpty() && usedReturn.isEmpty())
                return StockResult.Action.RETURN;
            return StockResult.Action.UNKNOWN;
        }
        public boolean takenContains(String bc) { return taken.contains(bc); }
        public boolean inStockContains(String bc) { return inStock.contains(bc); }
    }

    static BatchResult parseBatch(String json, Set<String> requested) throws JSONException, IOException {
        JSONObject root = new JSONObject(json);
        if (root.getInt("status") != 200) {
            throw new IOException(root.optString("message", "库存查询失败"));
        }
        JSONObject data = root.getJSONObject("data");
        BatchResult batch = new BatchResult(json);
        readGroup(data.getJSONArray("takenList"), batch.taken, false);
        readGroup(data.getJSONArray("inStockList"), batch.inStock, false);
        readGroup(data.getJSONArray("notInStockList"), batch.notInStock, true);
        readGroup(data.getJSONArray("consumedList"), batch.consumed, false);
        readGroup(data.getJSONArray("usedReturnList"), batch.usedReturn, false);
        Set<String> classified = new HashSet<>();
        for (Set<String> group : java.util.Arrays.asList(batch.taken, batch.inStock, batch.notInStock,
                batch.consumed, batch.usedReturn)) {
            for (String rfid : group) {
                if (!classified.add(rfid)) throw new JSONException("同一标签有多个库存状态");
            }
        }
        if (!classified.equals(requested)) throw new JSONException("库存响应与本批扫描标签不一致");
        return batch;
    }

    private static void readGroup(JSONArray items, Set<String> group, boolean plain) throws JSONException {
        for (int i = 0; i < items.length(); i++) {
            Object value = plain ? items.get(i) : items.getJSONObject(i).get("rfid");
            if (!(value instanceof String) || ((String) value).isEmpty()) {
                throw new JSONException("库存响应缺少标签编号");
            }
            group.add((String) value);
        }
    }
}
