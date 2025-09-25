package com.hzmct.androidpc.rfid.data;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

public class LastBatchRepository {
    private static final String TAG = "LastBatchRepo";
    private final File file;

    public static class LastBatch {
        public long timestamp;
        public List<String> take = new ArrayList<>();
        public List<String> ret = new ArrayList<>();
        public List<String> notInStock = new ArrayList<>();
        public List<String> error = new ArrayList<>();
        public String raw;
    }

    public LastBatchRepository(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "rfid");
        if (!dir.exists()) dir.mkdirs();
        this.file = new File(dir, "last_batch.json");
    }

    public void save(LastBatch lb) {
        try {
            JSONObject o = new JSONObject();
            o.put("timestamp", lb.timestamp);
            o.put("takeList", new JSONArray(lb.take));
            o.put("returnList", new JSONArray(lb.ret));
            o.put("notInStockData", new JSONArray(lb.notInStock));
            o.put("errorData", new JSONArray(lb.error));
            o.put("raw", lb.raw == null ? "" : lb.raw);
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(file, false))) {
                bw.write(o.toString());
            }
        } catch (Exception e) {
            Log.e(TAG, "save failed", e);
        }
    }

    public LastBatch load() {
        LastBatch lb = new LastBatch();
        if (!file.exists()) return lb;
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            StringBuilder sb = new StringBuilder();
            String line; while ((line = br.readLine()) != null) sb.append(line);
            JSONObject o = new JSONObject(sb.toString());
            lb.timestamp = o.optLong("timestamp", 0);
            lb.take = toList(o.optJSONArray("takeList"));
            lb.ret = toList(o.optJSONArray("returnList"));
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

