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
    private final Context context; // 用于访问 SharedPreferences

    // 内存缓存：避免重复读取文件
    private List<AbnormalRecord> cachedRecords = null;
    private long cacheTimestamp = 0;
    private Integer cachedUnreadCount = null;

    public AbnormalLogRepository(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "abnormal");
        if (!dir.exists()) dir.mkdirs();
        this.file = new File(dir, "records.json");
        this.context = ctx;
    }

    public void add(AbnormalRecord rec) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            if (rec.id == null) rec.id = UUID.randomUUID().toString();
            list.add(rec);
            saveAllInternal(list);
            invalidateCache(); // 清除缓存

            // 自动清理（如果启用）
            tryAutoCleanup();
        }
    }

    /**
     * 尝试执行自动清理（如果启用）
     * 线程安全：调用者必须持有 lock
     */
    private void tryAutoCleanup() {
        try {
            if (context == null) return;

            android.content.SharedPreferences prefs =
                context.getSharedPreferences("AbnormalCleanupSettings", Context.MODE_PRIVATE);

            boolean autoCleanup = prefs.getBoolean("auto_cleanup", false);
            if (!autoCleanup) return;

            int maxRecords = prefs.getInt("max_records", 1000);
            int daysToKeep = prefs.getInt("days_to_keep", 30);

            CleanupPolicy policy = new CleanupPolicy(maxRecords, daysToKeep, true);
            int cleaned = cleanupOldRecordsInternal(policy);

            if (cleaned > 0) {
                Log.i(TAG, "Auto cleanup: removed " + cleaned + " old records");
            }
        } catch (Exception e) {
            Log.e(TAG, "Auto cleanup failed", e);
        }
    }

    public List<AbnormalRecord> listAll() {
        synchronized (lock) {
            List<AbnormalRecord> list = getOrLoadCache();
            // 创建新列表副本并排序，避免修改缓存
            List<AbnormalRecord> result = new ArrayList<>(list);
            result.sort(Comparator.comparingLong((AbnormalRecord r) -> r.timestamp).reversed());
            return result;
        }
    }

    public int unreadCount() {
        synchronized (lock) {
            // 优先使用缓存的未读数
            if (cachedUnreadCount != null && isCacheValid()) {
                return cachedUnreadCount;
            }
            // 计算并缓存
            int c = 0;
            for (AbnormalRecord r : getOrLoadCache()) {
                if (r.unread) c++;
            }
            cachedUnreadCount = c;
            return c;
        }
    }

    public void markAllRead() {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            for (AbnormalRecord r : list) r.unread = false;
            saveAllInternal(list);
            invalidateCache(); // 清除缓存
        }
    }

    public void markBatchRead(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            for (AbnormalRecord r : list) if (r.batchId == batchId) r.unread = false;
            saveAllInternal(list);
            invalidateCache(); // 清除缓存
        }
    }

    public void deleteBatch(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = loadAllInternal();
            List<AbnormalRecord> kept = new ArrayList<>();
            for (AbnormalRecord r : list) if (r.batchId != batchId) kept.add(r);
            saveAllInternal(kept);
            invalidateCache(); // 清除缓存
        }
    }

    public List<AbnormalRecord> listByBatch(long batchId) {
        synchronized (lock) {
            List<AbnormalRecord> list = getOrLoadCache();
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

    /**
     * 获取或加载缓存数据
     * 线程安全：调用者必须持有 lock
     */
    private List<AbnormalRecord> getOrLoadCache() {
        if (isCacheValid()) {
            return cachedRecords;
        }
        // 缓存失效，重新加载
        cachedRecords = loadAllInternal();
        cacheTimestamp = System.currentTimeMillis();
        return cachedRecords;
    }

    /**
     * 检查缓存是否有效
     * 线程安全：调用者必须持有 lock
     */
    private boolean isCacheValid() {
        if (cachedRecords == null) return false;
        // 检查文件是否被外部修改
        long fileModified = file.exists() ? file.lastModified() : 0;
        return fileModified <= cacheTimestamp;
    }

    /**
     * 清除所有缓存
     * 线程安全：调用者必须持有 lock
     */
    private void invalidateCache() {
        cachedRecords = null;
        cachedUnreadCount = null;
        cacheTimestamp = 0;
    }

    // ==================== 分页查询功能 ====================

    /**
     * 分页获取记录列表（按时间倒序）
     * @param pageIndex 页索引（从 0 开始）
     * @param pageSize 每页大小
     * @return 当前页的记录列表
     */
    public List<AbnormalRecord> listPaged(int pageIndex, int pageSize) {
        synchronized (lock) {
            List<AbnormalRecord> all = getOrLoadCache();
            // 创建副本并排序
            List<AbnormalRecord> sorted = new ArrayList<>(all);
            sorted.sort(Comparator.comparingLong((AbnormalRecord r) -> r.timestamp).reversed());

            // 计算分页范围
            int startIndex = pageIndex * pageSize;
            int endIndex = Math.min(startIndex + pageSize, sorted.size());

            if (startIndex >= sorted.size()) {
                return new ArrayList<>(); // 超出范围，返回空列表
            }

            return new ArrayList<>(sorted.subList(startIndex, endIndex));
        }
    }

    /**
     * 获取记录总数
     */
    public int getTotalCount() {
        synchronized (lock) {
            return getOrLoadCache().size();
        }
    }

    /**
     * 获取总页数
     */
    public int getTotalPages(int pageSize) {
        synchronized (lock) {
            int total = getOrLoadCache().size();
            return (int) Math.ceil((double) total / pageSize);
        }
    }

    // ==================== 数据清理功能 ====================

    /**
     * 清理策略配置
     */
    public static class CleanupPolicy {
        public int maxRecords = 1000;        // 最大保留记录数（默认 1000）
        public int daysToKeep = 30;          // 保留天数（默认 30 天）
        public boolean autoCleanup = true;   // 是否自动清理

        public CleanupPolicy() {}

        public CleanupPolicy(int maxRecords, int daysToKeep, boolean autoCleanup) {
            this.maxRecords = maxRecords;
            this.daysToKeep = daysToKeep;
            this.autoCleanup = autoCleanup;
        }
    }

    /**
     * 根据策略清理旧数据
     * @param policy 清理策略
     * @return 被清理的记录数量
     */
    public int cleanupOldRecords(CleanupPolicy policy) {
        synchronized (lock) {
            return cleanupOldRecordsInternal(policy);
        }
    }

    /**
     * 清理旧数据的内部实现
     * 线程安全：调用者必须持有 lock
     */
    private int cleanupOldRecordsInternal(CleanupPolicy policy) {
        List<AbnormalRecord> all = loadAllInternal();
        int originalSize = all.size();

        // 按时间倒序排序
        all.sort(Comparator.comparingLong((AbnormalRecord r) -> r.timestamp).reversed());

        // 1. 按数量限制清理
        if (all.size() > policy.maxRecords) {
            all = new ArrayList<>(all.subList(0, policy.maxRecords));
        }

        // 2. 按时间限制清理
        long cutoffTime = System.currentTimeMillis() - (policy.daysToKeep * 24L * 60 * 60 * 1000);
        List<AbnormalRecord> kept = new ArrayList<>();
        for (AbnormalRecord r : all) {
            if (r.timestamp >= cutoffTime) {
                kept.add(r);
            }
        }

        // 保存清理后的数据
        if (kept.size() < originalSize) {
            saveAllInternal(kept);
            invalidateCache();
            Log.i(TAG, "Cleanup: removed " + (originalSize - kept.size()) + " old records");
            return originalSize - kept.size();
        }

        return 0;
    }

    /**
     * 删除所有已读记录
     * @return 被删除的记录数量
     */
    public int deleteAllRead() {
        synchronized (lock) {
            List<AbnormalRecord> all = loadAllInternal();
            int originalSize = all.size();

            List<AbnormalRecord> unreadOnly = new ArrayList<>();
            for (AbnormalRecord r : all) {
                if (r.unread) {
                    unreadOnly.add(r);
                }
            }

            if (unreadOnly.size() < originalSize) {
                saveAllInternal(unreadOnly);
                invalidateCache();
                Log.i(TAG, "Deleted " + (originalSize - unreadOnly.size()) + " read records");
                return originalSize - unreadOnly.size();
            }

            return 0;
        }
    }

    /**
     * 删除所有记录
     * @return 被删除的记录数量
     */
    public int deleteAll() {
        synchronized (lock) {
            List<AbnormalRecord> all = loadAllInternal();
            int count = all.size();
            if (count > 0) {
                saveAllInternal(new ArrayList<>());
                invalidateCache();
                Log.i(TAG, "Deleted all " + count + " records");
            }
            return count;
        }
    }

    /**
     * 导出记录到归档文件
     * @param archiveFile 归档文件路径
     * @param deleteAfterExport 导出后是否删除原记录
     * @return 导出的记录数量
     */
    public int exportToArchive(File archiveFile, boolean deleteAfterExport) {
        synchronized (lock) {
            try {
                List<AbnormalRecord> all = loadAllInternal();
                if (all.isEmpty()) return 0;

                // 写入归档文件
                JSONArray arr = new JSONArray();
                for (AbnormalRecord r : all) {
                    JSONObject o = new JSONObject();
                    o.put("id", r.id);
                    o.put("batchId", r.batchId);
                    o.put("timestamp", r.timestamp);
                    o.put("rfid", r.rfid);
                    o.put("title", r.title);
                    o.put("detailJson", r.detailJson);
                    o.put("unread", r.unread);
                    o.put("action", r.action == null ? "UNKNOWN" : r.action.name());
                    o.put("errorType", r.errorType == null ? "NETWORK_TIMEOUT" : r.errorType.name());
                    arr.put(o);
                }

                try (BufferedWriter bw = new BufferedWriter(new FileWriter(archiveFile, false))) {
                    bw.write(arr.toString());
                }

                int count = all.size();

                // 如果需要，删除原记录
                if (deleteAfterExport) {
                    saveAllInternal(new ArrayList<>());
                    invalidateCache();
                }

                Log.i(TAG, "Exported " + count + " records to " + archiveFile.getAbsolutePath());
                return count;

            } catch (Exception e) {
                Log.e(TAG, "Export failed", e);
                return 0;
            }
        }
    }
}
