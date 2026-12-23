package com.hzmct.androidpc.rfid.data;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class AbnormalLogRepository {
    private static final String TABLE = "records";
    private static final String ORDER = "timestamp DESC, rowid DESC";
    private static final String[] COLUMNS = {"id", "batchId", "timestamp", "rfid", "title",
            "detailJson", "unread", "action", "errorType"};
    private static final java.util.Set<Runnable> changeListeners = new java.util.concurrent.CopyOnWriteArraySet<>();
    public void observeChanges(Runnable listener) { changeListeners.add(listener); }
    public void stopObserving(Runnable listener) { changeListeners.remove(listener); }
    private static int changed(int count) {
        if (count > 0) for (Runnable listener : changeListeners) listener.run();
        return count;
    }
    private final Database helper;
    private final SharedPreferences cleanupSettings;

    public AbnormalLogRepository(Context ctx) {
        Context app = ctx.getApplicationContext();
        helper = Database.get(app);
        cleanupSettings = app.getSharedPreferences("AbnormalCleanupSettings", Context.MODE_PRIVATE);
    }

    private static class Database extends SQLiteOpenHelper {
        private static Database instance;
        private final File legacy;

        static synchronized Database get(Context ctx) {
            if (instance == null) instance = new Database(ctx);
            return instance;
        }

        private Database(Context app) {
            super(app, "rfid_abnormal.db", null, 2);
            legacy = new File(app.getFilesDir(), "abnormal/records.json");
        }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY NOT NULL, batchId INTEGER NOT NULL, "
                    + "timestamp INTEGER NOT NULL, rfid TEXT, title TEXT, detailJson TEXT, "
                    + "unread INTEGER NOT NULL, action TEXT NOT NULL, errorType TEXT NOT NULL, "
                    + "uploaded INTEGER NOT NULL DEFAULT 0, uploadedAt INTEGER, lastUploadError TEXT)");
            db.execSQL("CREATE INDEX records_batch ON records(batchId)");
            db.execSQL("CREATE INDEX records_time ON records(timestamp)");
            db.execSQL("CREATE INDEX records_upload ON records(errorType, uploaded, timestamp)");
            // SQLiteOpenHelper 将首次建表、导入和版本号写入放在同一事务中。
            if (!legacy.exists()) return;
            try {
                JSONArray items = new JSONArray(new String(Files.readAllBytes(legacy.toPath()), StandardCharsets.UTF_8));
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    AbnormalRecord r = new AbnormalRecord();
                    r.id = item.optString("id", null);
                    r.batchId = item.optLong("batchId", 0);
                    r.timestamp = item.optLong("timestamp", 0);
                    r.rfid = item.optString("rfid", null);
                    r.title = item.optString("title", "");
                    r.detailJson = item.optString("detailJson", "");
                    r.unread = item.optBoolean("unread", true);
                    r.action = action(item.optString("action"));
                    r.errorType = errorType(item.optString("errorType"));
                    db.insertOrThrow(TABLE, null, values(r));
                }
            } catch (JSONException | IOException e) {
                throw new IllegalStateException("导入旧异常记录失败，原文件已保留", e);
            }
        }

        @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
            if (from == 1 && to == 2) {
                db.execSQL("ALTER TABLE records ADD COLUMN uploaded INTEGER NOT NULL DEFAULT 0");
                db.execSQL("ALTER TABLE records ADD COLUMN uploadedAt INTEGER");
                db.execSQL("ALTER TABLE records ADD COLUMN lastUploadError TEXT");
                db.execSQL("CREATE INDEX IF NOT EXISTS records_upload ON records(errorType, uploaded, timestamp)");
                return;
            }
            throw new IllegalStateException("未知的异常记录数据库版本 " + from + " -> " + to);
        }
    }

    private static AbnormalRecord.ActionGuess action(String s) {
        try { return AbnormalRecord.ActionGuess.valueOf(s); }
        catch (IllegalArgumentException e) { return AbnormalRecord.ActionGuess.UNKNOWN; }
    }

    private static AbnormalRecord.ErrorType errorType(String s) {
        try { return AbnormalRecord.ErrorType.valueOf(s); }
        catch (IllegalArgumentException e) { return AbnormalRecord.ErrorType.NETWORK_TIMEOUT; }
    }

    private static ContentValues values(AbnormalRecord r) {
        if (r.id == null || r.id.isEmpty()) r.id = UUID.randomUUID().toString();
        ContentValues v = new ContentValues();
        v.put("id", r.id);
        v.put("batchId", r.batchId);
        v.put("timestamp", r.timestamp);
        v.put("rfid", r.rfid);
        v.put("title", r.title);
        v.put("detailJson", r.detailJson);
        v.put("unread", r.unread);
        v.put("action", (r.action == null ? AbnormalRecord.ActionGuess.UNKNOWN : r.action).name());
        v.put("errorType", (r.errorType == null ? AbnormalRecord.ErrorType.NETWORK_TIMEOUT : r.errorType).name());
        return v;
    }

    public void add(AbnormalRecord r) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.insertOrThrow(TABLE, null, values(r));
            if (cleanupSettings.getBoolean("auto_cleanup", false)) {
                cleanup(db, cleanupSettings.getInt("max_records", 1000), cleanupSettings.getInt("days_to_keep", 30));
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        changed(1);
    }

    private List<AbnormalRecord> query(String where, String[] args, String limit) {
        List<AbnormalRecord> result = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().query(TABLE, COLUMNS, where, args, null, null, ORDER, limit)) {
            while (c.moveToNext()) {
                AbnormalRecord r = new AbnormalRecord();
                r.id = c.getString(0);
                r.batchId = c.getLong(1);
                r.timestamp = c.getLong(2);
                r.rfid = c.getString(3);
                r.title = c.getString(4);
                r.detailJson = c.getString(5);
                r.unread = c.getInt(6) != 0;
                r.action = action(c.getString(7));
                r.errorType = errorType(c.getString(8));
                result.add(r);
            }
        }
        return result;
    }

    public List<AbnormalRecord> listAll() { return query(null, null, null); }
    public List<AbnormalRecord> listByBatch(long batchId) {
        return query("batchId=?", new String[]{Long.toString(batchId)}, null);
    }
    public List<AbnormalRecord> listPaged(int pageIndex, int pageSize) {
        if (pageIndex < 0 || pageSize <= 0) return new ArrayList<>();
        return query(null, null, pageSize + " OFFSET " + ((long) pageIndex * pageSize));
    }
    public int getTotalCount() {
        return (int) DatabaseUtils.queryNumEntries(helper.getReadableDatabase(), TABLE);
    }
    public int getTotalPages(int pageSize) {
        return pageSize > 0 ? (int) Math.ceil((double) getTotalCount() / pageSize) : 0;
    }
    public List<AbnormalRecord> listPendingUnclaimed(int limit) {
        if (limit <= 0) return new ArrayList<>();
        return query(
                "errorType=? AND uploaded=0 AND (lastUploadError IS NULL OR lastUploadError NOT LIKE 'INVALID_LOCAL:%')",
                new String[]{AbnormalRecord.ErrorType.TAKELIST_EVENT.name()},
                String.valueOf(limit));
    }
    public int pendingUnclaimedCount() {
        return (int) DatabaseUtils.queryNumEntries(
                helper.getReadableDatabase(), TABLE,
                "errorType=? AND uploaded=0 AND (lastUploadError IS NULL OR lastUploadError NOT LIKE 'INVALID_LOCAL:%')",
                new String[]{AbnormalRecord.ErrorType.TAKELIST_EVENT.name()});
    }
    public void markUploaded(List<String> ids, long uploadedAt) {
        if (ids == null || ids.isEmpty()) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("uploaded", 1);
            v.put("uploadedAt", uploadedAt);
            v.putNull("lastUploadError");
            for (String id : ids) {
                db.update(TABLE, v, "id=?", new String[]{id});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public void markUploadFailed(List<String> ids, String error) {
        if (ids == null || ids.isEmpty()) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("lastUploadError", error == null ? "UPLOAD_FAILED" : error);
            for (String id : ids) {
                db.update(TABLE, v, "id=?", new String[]{id});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public int unreadCount() {
        return (int) DatabaseUtils.queryNumEntries(helper.getReadableDatabase(), TABLE, "unread=1");
    }
    private void markRead(String where, String[] args) {
        ContentValues v = new ContentValues();
        v.put("unread", 0);
        changed(helper.getWritableDatabase().update(TABLE, v, where, args));
    }
    public void markAllRead() { markRead("unread=1", null); }
    public void markBatchRead(long batchId) { markRead("batchId=?", new String[]{Long.toString(batchId)}); }
    public void deleteBatch(long batchId) {
        changed(helper.getWritableDatabase().delete(TABLE, "batchId=?", new String[]{Long.toString(batchId)}));
    }
    public int deleteAllRead() { return changed(helper.getWritableDatabase().delete(TABLE, "unread=0", null)); }
    public int deleteAll() { return changed(helper.getWritableDatabase().delete(TABLE, "1", null)); }

    public static class CleanupPolicy {
        public int maxRecords = 1000;
        public int daysToKeep = 30;
        public boolean autoCleanup = true;
        public CleanupPolicy() {}
        public CleanupPolicy(int maxRecords, int daysToKeep, boolean autoCleanup) {
            this.maxRecords = maxRecords;
            this.daysToKeep = daysToKeep;
            this.autoCleanup = autoCleanup;
        }
    }

    private int cleanup(SQLiteDatabase db, int maxRecords, int days) {
        long cutoff = System.currentTimeMillis() - Math.max(0, days) * 86400000L;
        // 未上报成功的通道门未取用记录禁止被自动清理丢弃。
        return db.delete(TABLE,
                "(uploaded=1 OR errorType!='TAKELIST_EVENT') AND (timestamp < ? OR rowid NOT IN (SELECT rowid FROM records ORDER BY "
                        + ORDER + " LIMIT ?))",
                new String[]{Long.toString(cutoff), Integer.toString(Math.max(0, maxRecords))});
    }

    public int cleanupOldRecords(CleanupPolicy policy) {
        return changed(cleanup(helper.getWritableDatabase(), policy.maxRecords, policy.daysToKeep));
    }

    public int exportToArchive(File archiveFile, boolean deleteAfterExport) {
        SQLiteDatabase db = helper.getWritableDatabase();
        int exported = 0;
        db.beginTransaction();
        try {
            List<AbnormalRecord> records = listAll();
            if (!records.isEmpty()) {
                JSONArray archive = new JSONArray();
                for (AbnormalRecord r : records) {
                    ContentValues fields = values(r);
                    JSONObject item = new JSONObject();
                    for (String key : fields.keySet()) item.put(key, fields.get(key));
                    archive.put(item);
                }
                AtomicFile output = new AtomicFile(archiveFile);
                FileOutputStream stream = output.startWrite();
                try {
                    stream.write(archive.toString().getBytes(StandardCharsets.UTF_8));
                    output.finishWrite(stream);
                } catch (IOException e) {
                    output.failWrite(stream);
                    throw e;
                }
                if (deleteAfterExport) db.delete(TABLE, null, null);
            }
            db.setTransactionSuccessful();
            exported = records.size();
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("导出异常记录失败", e);
        } finally { db.endTransaction(); }
        if (deleteAfterExport) changed(exported);
        return exported;
    }
}
