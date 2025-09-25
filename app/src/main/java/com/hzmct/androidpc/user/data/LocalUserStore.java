package com.hzmct.androidpc.user.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import com.hzmct.androidpc.user.model.LocalUser;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 本地用户存储（SharedPreferences + JSON）
 */
public class LocalUserStore {
    private static final String TAG = "LocalUserStore";
    private static final String PREFS = "LocalUsersPrefs";
    private static final String KEY_USERS_JSON = "users_json";

    private final SharedPreferences sp;

    public LocalUserStore(Context ctx) {
        this.sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized List<LocalUser> loadAll() {
        try {
            String json = sp.getString(KEY_USERS_JSON, null);
            if (TextUtils.isEmpty(json)) return new ArrayList<>();
            JSONArray arr = new JSONArray(json);
            List<LocalUser> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                out.add(LocalUser.fromJson(o));
            }
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "loadAll failed", t);
            return Collections.emptyList();
        }
    }

    public synchronized void saveAll(List<LocalUser> list) {
        try {
            JSONArray arr = new JSONArray();
            if (list != null) {
                for (LocalUser u : list) {
                    arr.put(u == null ? new JSONObject() : u.toJson());
                }
            }
            sp.edit().putString(KEY_USERS_JSON, arr.toString()).apply();
        } catch (Throwable t) {
            Log.w(TAG, "saveAll failed", t);
        }
    }
}

