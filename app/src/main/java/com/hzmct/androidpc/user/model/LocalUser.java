package com.hzmct.androidpc.user.model;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 本地用户模型（不依赖后端）
 */
public class LocalUser {
    public String id;               // USR-yyMMddHHmmss-xxx
    public String name;             // 姓名
    public String roleName;         // 角色名称（ADMIN/OPERATOR）
    public String nfcCardHex;       // 8位HEX（可空）
    public String fingerUserHex;    // 8位HEX（可空）
    public String fingerFeatureHex; // 设备回报的 feature HEX（可空）
    public long createdAt;
    public long updatedAt;

    // 本地状态提示（非设备真实状态，仅用于UI提示）
    public boolean nfcOnLock;
    public boolean fingerOnLock;

    public LocalUser() {}

    public static LocalUser fromJson(JSONObject o) {
        LocalUser u = new LocalUser();
        if (o == null) return u;
        u.id = o.optString("id", null);
        u.name = o.optString("name", null);
        u.roleName = o.optString("roleName", "OPERATOR");
        u.nfcCardHex = o.optString("nfcCardHex", null);
        u.fingerUserHex = o.optString("fingerUserHex", null);
        u.fingerFeatureHex = o.optString("fingerFeatureHex", null);
        u.createdAt = o.optLong("createdAt", System.currentTimeMillis());
        u.updatedAt = o.optLong("updatedAt", u.createdAt);
        u.nfcOnLock = o.optInt("nfcOnLock", 0) == 1;
        u.fingerOnLock = o.optInt("fingerOnLock", 0) == 1;
        return u;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            if (id != null) o.put("id", id);
            if (name != null) o.put("name", name);
            if (roleName != null) o.put("roleName", roleName);
            if (nfcCardHex != null) o.put("nfcCardHex", nfcCardHex);
            if (fingerUserHex != null) o.put("fingerUserHex", fingerUserHex);
            if (fingerFeatureHex != null) o.put("fingerFeatureHex", fingerFeatureHex);
            o.put("createdAt", createdAt);
            o.put("updatedAt", updatedAt);
            o.put("nfcOnLock", nfcOnLock ? 1 : 0);
            o.put("fingerOnLock", fingerOnLock ? 1 : 0);
        } catch (JSONException ignored) {}
        return o;
    }
}

