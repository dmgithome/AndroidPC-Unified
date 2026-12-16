package com.hzmct.androidpc.rfid.network;

import com.pda.hcw.rfid.EpcFormatter;
import android.content.Context;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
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
    private static final String API = "/api/gate/stock-status";
    private static final int MAX_BATCH = 500;
    private static final String[] GROUPS = {
        "takenList", "inStockList", "notInStockList", "consumedList", "usedReturnList"
    };

    private final OkHttpClient http;
    private final NetworkConfig netCfg;

    public StockApiClient(Context ctx) {
        Context context = ctx.getApplicationContext();
        this.netCfg = NetworkConfig.getInstance(context);
        // 后台监测不依赖操作员会话。只调用门禁状态接口，不向它发送登录令牌。
        this.http = HttpClientProvider.getInstance(context).get(false);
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
        Set<String> requested = new LinkedHashSet<>();
        Set<String> invalid = new LinkedHashSet<>();
        if (barcodes != null) {
            for (String barcode : barcodes) {
                if (barcode == null || barcode.isEmpty()) continue;
                String normalized = EpcFormatter.normalizeOnReceive(barcode);
                if (isValidGateTag(normalized)) {
                    requested.add(normalized);
                } else if (normalized != null && !normalized.isEmpty()) {
                    invalid.add(normalized);
                }
            }
        }
        if (requested.isEmpty()) {
            if (!invalid.isEmpty()) {
                BatchResult empty = new BatchResult("{\"status\":200,\"data\":{\"takenList\":[],\"inStockList\":[],\"notInStockList\":[],\"consumedList\":[],\"usedReturnList\":[]}}");
                empty.invalidTags.addAll(invalid);
                return empty;
            }
            throw new IOException("本批没有有效 RFID");
        }
        BatchResult result;
        if (requested.size() <= MAX_BATCH) {
            result = queryPage(url, requested);
        } else {
            // 大批次全部校验完成后再作一次判断，任一分段失败时不使用部分结果。
            List<String> tags = new ArrayList<>(requested);
            JSONObject merged = new JSONObject();
            for (String group : GROUPS) merged.put(group, new JSONArray());
            for (int start = 0; start < tags.size(); start += MAX_BATCH) {
                int end = Math.min(tags.size(), start + MAX_BATCH);
                BatchResult page = queryPage(url, new LinkedHashSet<>(tags.subList(start, end)));
                JSONObject groups = new JSONObject(page.rawJson).getJSONObject("data");
                for (String group : GROUPS) {
                    JSONArray source = groups.getJSONArray(group);
                    JSONArray target = merged.getJSONArray(group);
                    for (int i = 0; i < source.length(); i++) target.put(source.get(i));
                }
            }
            result = parseBatch(new JSONObject().put("status", 200).put("data", merged).toString(), requested);
        }
        result.invalidTags.addAll(invalid);
        return result;
    }

    /** 与服务端 /api/gate/stock-status 校验口径一致：1..255 位可见 ASCII（0x21..0x7E）。 */
    static boolean isValidGateTag(String tag) {
        if (tag == null || tag.isEmpty() || tag.length() > 255) return false;
        for (int i = 0; i < tag.length(); i++) {
            char c = tag.charAt(i);
            if (c < '!' || c > '~') return false;
        }
        return true;
    }

    private BatchResult queryPage(String url, Set<String> requested) throws IOException, JSONException {
        JSONObject bodyObj = new JSONObject();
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


    /** 门禁返回的非敏感耗材基础信息（名称/规格/编码/厂家/单位/批号，均可选）。 */
    public static class ConsumableMeta {
        public final String rfid;
        public final String name;
        public final String spec;
        public final String code;
        public final String manufacturer;
        public final String unit;
        public final String batch;

        public ConsumableMeta(String rfid, String name, String spec, String code,
                              String manufacturer, String unit, String batch) {
            this.rfid = rfid == null ? "" : rfid;
            this.name = name == null ? "" : name.trim();
            this.spec = spec == null ? "" : spec.trim();
            this.code = code == null ? "" : code.trim();
            this.manufacturer = manufacturer == null ? "" : manufacturer.trim();
            this.unit = unit == null ? "" : unit.trim();
            this.batch = batch == null ? "" : batch.trim();
        }

        public boolean hasDisplayInfo() {
            return !name.isEmpty() || !spec.isEmpty() || !code.isEmpty() || !manufacturer.isEmpty();
        }

        public static ConsumableMeta fromJson(JSONObject o, String fallbackRfid) {
            if (o == null) return null;
            String rfid = o.optString("rfid", fallbackRfid == null ? "" : fallbackRfid);
            String name = firstNonEmpty(o, "name", "commonName", "consumableName");
            String spec = firstNonEmpty(o, "spec", "specification", "specifiacation");
            String code = firstNonEmpty(o, "code", "subCode", "productCode");
            String manufacturer = firstNonEmpty(o, "manufacturer", "factory");
            String unit = firstNonEmpty(o, "unit");
            String batch = firstNonEmpty(o, "batch", "batchNumber");
            return new ConsumableMeta(rfid, name, spec, code, manufacturer, unit, batch);
        }

        private static String firstNonEmpty(JSONObject o, String... keys) {
            for (String k : keys) {
                String v = o.optString(k, "");
                if (v != null && !v.trim().isEmpty() && !"null".equalsIgnoreCase(v.trim())) {
                    return v.trim();
                }
            }
            return "";
        }
    }

    public static class BatchResult {
        public final java.util.HashSet<String> taken = new java.util.HashSet<>();       // 已取用（takenList）
        public final java.util.HashSet<String> inStock = new java.util.HashSet<>();     // 在库/未取用（inStockList）
        public final java.util.HashSet<String> notInStock = new java.util.HashSet<>();  // 未入库（notInStockList）
        public final java.util.HashSet<String> consumed = new java.util.HashSet<>();    // 已消耗（consumedList）
        public final java.util.HashSet<String> usedReturn = new java.util.HashSet<>();  // 消耗退回（usedReturnList）
        public final java.util.HashSet<String> invalidTags = new java.util.HashSet<>(); // 端侧剥离的不合规杂标签
        public final java.util.Map<String, ConsumableMeta> items = new java.util.HashMap<>(); // rfid -> 耗材基础信息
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
        readGroup(data.getJSONArray("takenList"), batch.taken, batch.items, false);
        readGroup(data.getJSONArray("inStockList"), batch.inStock, batch.items, false);
        readGroup(data.getJSONArray("notInStockList"), batch.notInStock, batch.items, true);
        readGroup(data.getJSONArray("consumedList"), batch.consumed, batch.items, false);
        readGroup(data.getJSONArray("usedReturnList"), batch.usedReturn, batch.items, false);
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

    private static void readGroup(JSONArray items, Set<String> group,
                                  java.util.Map<String, ConsumableMeta> metaMap, boolean plain) throws JSONException {
        for (int i = 0; i < items.length(); i++) {
            JSONObject obj = plain ? null : items.getJSONObject(i);
            Object value = plain ? items.get(i) : obj.get("rfid");
            if (!(value instanceof String) || ((String) value).isEmpty()) {
                throw new JSONException("库存响应缺少标签编号");
            }
            String rfid = (String) value;
            if (!group.add(rfid)) throw new JSONException("库存响应重复标签");
            if (obj != null && metaMap != null) {
                ConsumableMeta meta = ConsumableMeta.fromJson(obj, rfid);
                if (meta != null && meta.hasDisplayInfo()) {
                    metaMap.put(rfid, meta);
                }
            }
        }
    }
}
