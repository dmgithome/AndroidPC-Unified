package com.hzmct.androidpc.rfid.data;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class LastBatchRepository {
    private static final String TAG = "LastBatchRepo";
    private static final Object fileLock = new Object();
    private final AtomicFile file;

    public static class LastBatch {
        public long timestamp;
        public List<String> inStock = new ArrayList<>();    // 在库/未取用（inStockList）
        public List<String> taken = new ArrayList<>();      // 已取用（takenList）
        public List<String> take = new ArrayList<>();       // 兼容旧字段：已取用
        public List<String> ret = new ArrayList<>();        // 兼容旧字段：在库/未取用
        public List<String> notInStock = new ArrayList<>();
        public List<String> error = new ArrayList<>();
        public String raw;
    }

    public LastBatchRepository(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "rfid");
        if (!dir.exists()) dir.mkdirs();
        this.file = new AtomicFile(new File(dir, "last_batch.json"));
    }

    public void save(LastBatch lb) {
        try {
            JSONObject o = new JSONObject();
            List<String> inStockList = !lb.inStock.isEmpty() ? lb.inStock : lb.ret;
            List<String> takenList = !lb.taken.isEmpty() ? lb.taken : lb.take;
            o.put("timestamp", lb.timestamp);
            o.put("inStockList", new JSONArray(inStockList));
            o.put("takenList", new JSONArray(takenList));
            o.put("takeList", new JSONArray(takenList));
            o.put("returnList", new JSONArray(inStockList));
            o.put("notInStockData", new JSONArray(lb.notInStock));
            o.put("errorData", new JSONArray(lb.error));
            o.put("raw", lb.raw == null ? "" : lb.raw);
            byte[] bytes = o.toString().getBytes(StandardCharsets.UTF_8);
            synchronized (fileLock) {
                FileOutputStream output = file.startWrite();
                try {
                    output.write(bytes);
                    file.finishWrite(output);
                } catch (IOException e) {
                    file.failWrite(output);
                    throw e;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("最近一次库存结果未能保存", e);
        }
    }

    public LastBatch load() {
        LastBatch lb = new LastBatch();
        String raw;
        synchronized (fileLock) {
            try {
                raw = new String(file.readFully(), StandardCharsets.UTF_8);
            } catch (FileNotFoundException e) {
                return lb;
            } catch (IOException e) {
                throw new IllegalStateException("最近一次库存结果无法读取", e);
            }
        }
        try {
            JSONObject o = new JSONObject(raw);
            lb.timestamp = o.optLong("timestamp", 0);
            lb.take = toList(o.optJSONArray("takeList"));
            lb.ret = toList(o.optJSONArray("returnList"));
            lb.inStock = o.has("inStockList") ? toList(o.optJSONArray("inStockList")) : new ArrayList<>(lb.ret);
            lb.taken = o.has("takenList") ? toList(o.optJSONArray("takenList")) : new ArrayList<>(lb.take);
            lb.notInStock = toList(o.optJSONArray("notInStockData"));
            lb.error = toList(o.optJSONArray("errorData"));
            lb.raw = o.optString("raw", "");
        } catch (Exception e) {
            Log.e(TAG, "load failed", e);
        }
        return lb;
    }

    private List<String> toList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, null);
            if (v != null && !v.isEmpty()) list.add(v);
        }
        return list;
    }
}

