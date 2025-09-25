package com.hzmct.androidpc.rfid.data;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class AbnormalLogRepository {
    private static final String TAG = "AbnormalLogRepo";
    private final File file;
    private final Object lock = new Object();

    public AbnormalLogRepository(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "abnormal");
        if (!dir.exists()) dir.mkdirs();
        this.file = new File(dir, "records.json");
    }

    public void add(AbnormalRecord rec) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            if (rec.id == null) rec.id = UUID.randomUUID().toString();
            list.add(rec);
            saveAllInternal(list);
        }
    }

    public List<AbnormalRecord> listAll() {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            // 按时间倒序
            list.sort(Comparator.comparingLong((AbnormalRecord r) -> r.timestamp).reversed());
            return list;
        }
    }

    public int unreadCount() {
        synchronized (lock) {
            int c = 0;
            for (AbnormalRecord r : loadAllInternal()) if (r.unread) c++;
            return c;
        }
    }

    public void markAllRead() {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            for (AbnormalRecord r : list) r.unread = false;
            saveAllInternal(list);
        }
    }

    public void markBatchRead(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            for (AbnormalRecord r : list) if (r.batchId == batchId) r.unread = false;
            saveAllInternal(list);
        }
    }

    public void deleteBatch(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            List<AbnormalRecord> kept = new ArrayList<>();
            for (AbnormalRecord r : list) if (r.batchId != batchId) kept.add(r);
            saveAllInternal(kept);
        }
    }

    public List<AbnormalRecord> listByBatch(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            List<AbnormalRecord> res = new ArrayList<>();
            for (AbnormalRecord r : list) if (r.batchId == batchId) res.add(r);
            res.sort(Comparator.comparingLong((AbnormalRecord r) -> r.timestamp).reversed());
            return res;
        }
    }

    private List<AbnormalRecord> loadAllInternal() {
        if (!file.exists()) return new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            JSONArray arr = new JSONArray(sb.toString());
            List<AbnormalRecord> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                AbnormalRecord r = new AbnormalRecord();
                r.id = o.optString("id", null);
                r.batchId = o.optLong("batchId", 0);
                r.timestamp = o.optLong("timestamp", System.currentTimeMillis());
                r.rfid = o.optString("rfid", null);
                r.title = o.optString("title", "");
                r.detailJson = o.optString("detailJson", "");
                r.unread = o.optBoolean("unread", true);
                r.action = parseAction(o.optString("action", "UNKNOWN"));
                r.errorType = parseError(o.optString("errorType", "NETWORK_TIMEOUT"));
                list.add(r);
            }
            return list;
        } catch (Exception e) {
            Log.e(TAG, "loadAll failed", e);
            return new ArrayList<>();
        }
    }

    private void saveAllInternal(List<AbnormalRecord> list) {
        JSONArray arr = new JSONArray();
        for (AbnormalRecord r : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", r.id);
                o.put("batchId", r.batchId);
                o.put("timestamp", r.timestamp);
                o.put("rfid", r.rfid);
                o.put("title", r.title);
                o.put("detailJson", r.detailJson);
                o.put("unread", r.unread);
                o.put("action", r.action == null ? "UNKNOWN" : r.action.name());
                o.put("errorType", r.errorType == null ? "NETWORK_TIMEOUT" : r.errorType.name());
            } catch (JSONException ignored) {}
            arr.put(o);
        }
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(file, false))) {
            bw.write(arr.toString());
        } catch (Exception e) {
            Log.e(TAG, "saveAll failed", e);
        }
    }

    private AbnormalRecord.ActionGuess parseAction(String s) {
        try { return AbnormalRecord.ActionGuess.valueOf(s); } catch (Exception e) { return AbnormalRecord.ActionGuess.UNKNOWN; }
    }
    private AbnormalRecord.ErrorType parseError(String s) {
        try { return AbnormalRecord.ErrorType.valueOf(s); } catch (Exception e) { return AbnormalRecord.ErrorType.NETWORK_TIMEOUT; }
    }
}
