package com.hzmct.androidpc.user.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import com.hzmct.androidpc.user.model.LocalUser;
import com.hzmct.androidpc.user.model.LocalUser.Grant;
import com.hzmct.androidpc.user.model.LocalUser.Kind;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class LocalUserRepository {
    private static LocalUserRepository instance;
    private final LocalUserStore store;
    private final SharedPreferences binding, nextIds;

    private LocalUserRepository(Context ctx) {
        store = new LocalUserStore(ctx);
        binding = ctx.getSharedPreferences("SmartLockPrefs", Context.MODE_PRIVATE);
        nextIds = ctx.getSharedPreferences("LocalUsersNextIds", Context.MODE_PRIVATE);
    }

    public static synchronized LocalUserRepository get(Context ctx) {
        if (instance == null) instance = new LocalUserRepository(ctx.getApplicationContext());
        return instance;
    }

    public synchronized List<LocalUser> list() {
        List<LocalUser> users = store.loadAll();
        String gw = binding.getString("gateway_id", ""), lock = binding.getString("lock_id", "");
        boolean migrated = false;
        for (LocalUser user : users) {
            if (!user.legacy) continue;
            boolean hasCard = !TextUtils.isEmpty(user.nfcCardHex);
            boolean hasFinger = !TextUtils.isEmpty(user.fingerUserHex);
            if ((hasCard || hasFinger) && (gw.isEmpty() || lock.isEmpty())) continue;
            if (hasCard) user.grants.add(new Grant(gw, lock, Kind.CARD, user.nfcCardHex));
            if (hasFinger) user.grants.add(new Grant(gw, lock, Kind.FINGER, user.fingerUserHex));
            user.legacy = false;
            migrated = true;
        }
        if (migrated) store.saveAll(users);
        return users;
    }

    public void observe(SharedPreferences.OnSharedPreferenceChangeListener listener, boolean register) {
        store.observe(listener, register);
    }

    private static LocalUser require(List<LocalUser> rows, String id) {
        for (LocalUser u : rows) if (u.id.equals(id)) return u;
        throw new IllegalStateException("该用户已删除");
    }

    private static void requireEditable(LocalUser u) {
        if (u.deleting) throw new IllegalStateException("该用户正在撤权，请先完成删除");
        if (u.legacy) throw new IllegalStateException("请先绑定网关和锁，以便保存旧授权的撤销目标");
    }

    private static boolean owns(LocalUser user, Kind kind, String code) {
        if (TextUtils.isEmpty(code)) return false;
        if (code.equalsIgnoreCase(kind == Kind.CARD ? user.nfcCardHex : user.fingerUserHex)) return true;
        for (Grant g : user.grants) if (g.kind == kind && code.equalsIgnoreCase(g.code)) return true;
        return false;
    }

    public synchronized LocalUser cardOwner(String code) {
        for (LocalUser user : list()) if (owns(user, Kind.CARD, code)) return user;
        return null;
    }

    public synchronized void saveProfile(String id, String name, String role, String card, String finger, String feature, boolean featureEdited) {
        List<LocalUser> users = list();
        LocalUser user = id == null ? new LocalUser() : require(users, id);
        requireEditable(user);
        for (LocalUser other : users) {
            if (other == user) continue;
            if (owns(other, Kind.CARD, card) || owns(other, Kind.FINGER, finger))
                throw new IllegalStateException("卡号或指纹编号已被其他用户使用");
        }
        if (id == null) {
            user.id = "USR-" + UUID.randomUUID();
            user.createdAt = System.currentTimeMillis();
            users.add(user);
        }
        user.name = name;
        user.roleName = role;
        user.nfcCardHex = card;
        user.fingerUserHex = finger;
        if (id == null || featureEdited) user.fingerFeatureHex = feature;
        user.updatedAt = System.currentTimeMillis();
        store.saveAll(users);
    }

    public synchronized LocalUser getUser(String id) { return require(list(), id); }

    public synchronized void saveCapture(String id, String feature) {
        List<LocalUser> users = list();
        LocalUser user = require(users, id);
        requireEditable(user);
        user.fingerFeatureHex = feature;
        user.updatedAt = System.currentTimeMillis();
        store.saveAll(users);
    }

    public synchronized void rememberGrant(String id, Grant target) {
        List<LocalUser> users = list();
        LocalUser u = require(users, id);
        requireEditable(u);
        if (u.findGrant(target) == null) {
            u.grants.add(target);
            store.saveAll(users);
        }
    }

    public synchronized boolean confirm(String id, Grant target, boolean granted) {
        List<LocalUser> users = list();
        LocalUser u = require(users, id);
        Grant existing = u.findGrant(target);
        if (existing == null) {
            if (granted) throw new IllegalStateException("本地缺少授权记录");
            return false;
        }
        boolean previouslyConfirmed = existing.confirmed;
        if (granted) existing.confirmed = true;
        else u.grants.remove(existing);
        if (u.deleting && u.grants.isEmpty()) users.remove(u);
        store.saveAll(users);
        return previouslyConfirmed;
    }

    public synchronized LocalUser beginDeletion(String id) {
        List<LocalUser> users = list();
        LocalUser user = require(users, id);
        if (user.legacy) throw new IllegalStateException("请先绑定旧授权所在的锁");
        user.deleting = true;
        if (user.grants.isEmpty()) users.remove(user);
        store.saveAll(users);
        return user;
    }

    public synchronized void clearConfirmedCards(String gateway, String lock) {
        List<LocalUser> users = list();
        for (LocalUser user : users) {
            user.grants.removeIf(g -> g.kind == Kind.CARD && g.gateway.equals(gateway) && g.lock.equals(lock));
        }
        users.removeIf(user -> user.deleting && user.grants.isEmpty());
        store.saveAll(users);
    }

    public synchronized String nextFingerUserHex(String gateway, String lock) {
        String key = "finger_next_id:" + gateway + ":" + lock;
        List<LocalUser> users = list();
        long number = Math.max(1, nextIds.getLong(key, 1));
        while (number <= 0xFFFFFFFFL) {
            String code = String.format(Locale.ROOT, "%08X", number++);
            if (users.stream().noneMatch(u -> owns(u, Kind.FINGER, code))) {
                if (!nextIds.edit().putLong(key, number).commit()) throw new IllegalStateException("指纹编号未能保存");
                return code;
            }
        }
        throw new IllegalStateException("可用指纹编号已用尽");
    }
}
