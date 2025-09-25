package com.hzmct.androidpc.user.data;

import android.content.Context;
import android.text.TextUtils;

import com.hzmct.androidpc.user.model.LocalUser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 本地用户仓库：内存列表 + 持久化 + 索引
 */
public class LocalUserRepository {
    private final LocalUserStore store;
    private final List<LocalUser> users;
    private final Map<String, String> nfcIndex = new HashMap<>(); // nfcHex -> userId
    private final Map<String, String> fingerIndex = new HashMap<>(); // fingerUserHex -> userId

    // 指纹ID自增（每个 gw:lock 单独序列）
    private static final String PREFS_NEXT = "LocalUsersNextIds";
    private final android.content.SharedPreferences nextPref;

    public LocalUserRepository(Context ctx) {
        this.store = new LocalUserStore(ctx);
        this.users = new ArrayList<>(store.loadAll());
        this.nextPref = ctx.getSharedPreferences(PREFS_NEXT, Context.MODE_PRIVATE);
        rebuildIndex();
    }

    private void rebuildIndex() {
        nfcIndex.clear();
        fingerIndex.clear();
        for (LocalUser u : users) {
            if (u == null) continue;
            if (!TextUtils.isEmpty(u.nfcCardHex)) nfcIndex.put(u.nfcCardHex.toUpperCase(), u.id);
            if (!TextUtils.isEmpty(u.fingerUserHex)) fingerIndex.put(u.fingerUserHex.toUpperCase(), u.id);
        }
    }

    public synchronized List<LocalUser> list() { return new ArrayList<>(users); }

    public synchronized void upsert(LocalUser u) {
        if (u == null) return;
        if (TextUtils.isEmpty(u.id)) u.id = newUserId();
        long now = System.currentTimeMillis();
        if (u.createdAt == 0) u.createdAt = now;
        u.updatedAt = now;
        int idx = indexOf(u.id);
        if (idx >= 0) {
            users.set(idx, u);
        } else {
            users.add(u);
        }
        rebuildIndex();
        store.saveAll(users);
    }

    public synchronized void delete(String userId) {
        int idx = indexOf(userId);
        if (idx >= 0) {
            users.remove(idx);
            rebuildIndex();
            store.saveAll(users);
        }
    }

    public synchronized LocalUser findById(String userId) {
        int idx = indexOf(userId);
        return idx >= 0 ? users.get(idx) : null;
    }

    public synchronized LocalUser findByNfc(String nfc8Hex) {
        if (TextUtils.isEmpty(nfc8Hex)) return null;
        String id = nfcIndex.get(nfc8Hex.toUpperCase());
        return id == null ? null : findById(id);
    }

    public synchronized LocalUser findByFingerUser(String user8Hex) {
        if (TextUtils.isEmpty(user8Hex)) return null;
        String id = fingerIndex.get(user8Hex.toUpperCase());
        return id == null ? null : findById(id);
    }

    private int indexOf(String userId) {
        if (TextUtils.isEmpty(userId)) return -1;
        for (int i = 0; i < users.size(); i++) {
            if (userId.equals(users.get(i).id)) return i;
        }
        return -1;
    }

    private String newUserId() {
        String time = new SimpleDateFormat("yyMMddHHmmss", Locale.CHINA).format(new Date());
        String rnd = UUID.randomUUID().toString().replace("-", "");
        return "USR-" + time + "-" + rnd.substring(0, 3).toUpperCase();
    }

    public synchronized String nextFingerUserHex(String gatewayId, String lockId) {
        String key = "finger_next_id:" + safe(gatewayId) + ":" + safe(lockId);
        long v = nextPref.getLong(key, 1L);
        if (v < 1) v = 1;
        if (v > 0xFFFFFFFFL) v = 1; // wrap
        String hex = String.format(Locale.US, "%08X", v);
        nextPref.edit().putLong(key, v + 1).apply();
        return hex;
    }

    private String safe(String s) { return s == null ? "" : s; }
}

