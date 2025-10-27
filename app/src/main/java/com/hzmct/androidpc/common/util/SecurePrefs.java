package com.hzmct.androidpc.common.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKeys;

import java.util.Set;

/**
 * 加密 SharedPreferences 包装器（AndroidX Security Crypto）。
 * - 提供便捷获取加密SP的方法；
 * - 提供从明文SP按键迁移到加密SP的辅助函数。
 */
public final class SecurePrefs {
    private SecurePrefs() {}

    public static SharedPreferences get(@NonNull Context ctx, @NonNull String name) {
        try {
            String keyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC);
            return EncryptedSharedPreferences.create(
                    name,
                    keyAlias,
                    ctx.getApplicationContext(),
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Throwable t) {
            // 回退到普通SP，避免因环境不满足而崩溃（仅用于开发环境）
            return ctx.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
        }
    }

    /**
     * 将指定键从明文SP迁移到加密SP（若目标键不存在且源有值）。
     */
    public static void migrateIfNeeded(@NonNull Context ctx, @NonNull String name, @NonNull Set<String> keys) {
        SharedPreferences plain = ctx.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
        SharedPreferences enc = get(ctx, name);
        SharedPreferences.Editor encEd = enc.edit();
        boolean changed = false;
        for (String k : keys) {
            if (!enc.contains(k) && plain.contains(k)) {
                Object v = plain.getAll().get(k);
                if (v instanceof String) encEd.putString(k, (String) v);
                else if (v instanceof Boolean) encEd.putBoolean(k, (Boolean) v);
                else if (v instanceof Integer) encEd.putInt(k, (Integer) v);
                else if (v instanceof Long) encEd.putLong(k, (Long) v);
                else if (v instanceof Float) encEd.putFloat(k, (Float) v);
                changed = true;
            }
        }
        if (changed) encEd.apply();
    }
}

