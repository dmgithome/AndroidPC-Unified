package com.hzmct.androidpc.user.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LocalUser {
    public enum Kind { CARD, FINGER }

    /** 发送授权前保存目标。未收到确认的授权也需要在删除用户时撤销。 */
    public static final class Grant {
        public final String gateway, lock, code;
        public final Kind kind;
        public boolean confirmed;

        public Grant(String gateway, String lock, Kind kind, String code) {
            this.gateway = gateway;
            this.lock = lock;
            this.kind = kind;
            this.code = code.toUpperCase(Locale.ROOT);
        }

        public boolean matches(Grant other) {
            return kind == other.kind && gateway.equals(other.gateway)
                    && lock.equals(other.lock) && code.equals(other.code);
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("gateway", gateway).put("lock", lock)
                    .put("kind", kind.name()).put("code", code).put("confirmed", confirmed);
        }
    }

    public String id, name, roleName, nfcCardHex, fingerUserHex, fingerFeatureHex;
    public long createdAt, updatedAt;
    public boolean deleting;
    public boolean legacy;
    public final List<Grant> grants = new ArrayList<>();

    public Grant findGrant(Grant target) {
        for (Grant grant : grants) if (grant.matches(target)) return grant;
        return null;
    }

    public static LocalUser fromJson(JSONObject o) throws JSONException {
        LocalUser u = new LocalUser();
        u.id = o.getString("id");
        u.name = o.optString("name", null);
        u.roleName = o.optString("roleName", "OPERATOR");
        u.nfcCardHex = o.optString("nfcCardHex", null);
        u.fingerUserHex = o.optString("fingerUserHex", null);
        u.fingerFeatureHex = o.optString("fingerFeatureHex", null);
        u.createdAt = o.optLong("createdAt", 0);
        u.updatedAt = o.optLong("updatedAt", u.createdAt);
        u.deleting = o.optBoolean("deleting");
        u.legacy = !o.has("grants");
        if (!u.legacy) {
            JSONArray items = o.getJSONArray("grants");
            for (int i = 0; i < items.length(); i++) {
                JSONObject g = items.getJSONObject(i);
                Grant grant = new Grant(g.getString("gateway"), g.getString("lock"),
                        Kind.valueOf(g.getString("kind")), g.getString("code"));
                grant.confirmed = g.getBoolean("confirmed");
                u.grants.add(grant);
            }
        }
        return u;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject().put("id", id).put("name", name).put("roleName", roleName)
                .put("nfcCardHex", nfcCardHex).put("fingerUserHex", fingerUserHex)
                .put("fingerFeatureHex", fingerFeatureHex).put("createdAt", createdAt)
                .put("updatedAt", updatedAt).put("deleting", deleting);
        if (!legacy) {
            JSONArray items = new JSONArray();
            for (Grant g : grants) items.put(g.toJson());
            o.put("grants", items);
        }
        return o;
    }
}
