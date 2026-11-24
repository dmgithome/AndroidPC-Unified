package com.hzmct.androidpc.user.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.hzmct.androidpc.user.model.LocalUser;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;

final class LocalUserStore {
    private final SharedPreferences prefs;

    LocalUserStore(Context ctx) {
        prefs = ctx.getSharedPreferences("LocalUsersPrefs", Context.MODE_PRIVATE);
    }

    List<LocalUser> loadAll() {
        try {
            JSONArray rows = new JSONArray(prefs.getString("users_json", "[]"));
            List<LocalUser> users = new ArrayList<>(rows.length());
            for (int i = 0; i < rows.length(); i++) users.add(LocalUser.fromJson(rows.getJSONObject(i)));
            return users;
        } catch (JSONException e) {
            throw new IllegalStateException("本地用户记录无法读取", e);
        }
    }

    void observe(SharedPreferences.OnSharedPreferenceChangeListener listener, boolean register) {
        if (register) prefs.registerOnSharedPreferenceChangeListener(listener);
        else prefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    void saveAll(List<LocalUser> users) {
        JSONArray rows = new JSONArray();
        try {
            for (LocalUser user : users) rows.put(user.toJson());
        } catch (JSONException e) {
            throw new IllegalStateException("本地用户记录无法编码", e);
        }
        String previous = prefs.getString("users_json", null);
        if (!prefs.edit().putString("users_json", rows.toString()).commit()) {
            // commit 失败时 SharedPreferences 的内存值仍可能已更新，恢复上次可持久化的状态。
            if (!prefs.edit().putString("users_json", previous).commit())
                throw new IllegalStateException("设备存储无法写入，本次用户操作未确认");
            throw new IllegalStateException("本地用户记录未保存");
        }
    }
}
