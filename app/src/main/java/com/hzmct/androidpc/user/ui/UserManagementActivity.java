package com.hzmct.androidpc.user.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.ui.BaseActivity;
import com.hzmct.androidpc.databinding.ActivityUserManagementBinding;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.smartlock.bridge.SmartLockCommandSender;
import com.hzmct.androidpc.smartlock.util.FingerCountManager;
import com.hzmct.androidpc.user.data.LocalUserRepository;
import com.hzmct.androidpc.user.model.LocalUser;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 本地用户管理
 */
public class UserManagementActivity extends BaseActivity implements SimpleMqttClientManager.MqttCallback {
    private ActivityUserManagementBinding binding;
    private LocalUserRepository repo;
    private SmartLockCommandSender sender;
    private FingerCountManager fingerCountManager;
    private SimpleMqttClientManager mqtt;

    private final List<LocalUser> all = new ArrayList<>();
    private final List<LocalUser> filtered = new ArrayList<>();
    private UserAdapter adapter;
    private String collectingUserId = null; // 采集指纹的目标用户

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityUserManagementBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repo = new LocalUserRepository(this);
        sender = new SmartLockCommandSender(this);
        fingerCountManager = new FingerCountManager(this);
        mqtt = ((com.hzmct.androidpc.common.AndroidPCApplication) getApplication()).getMqttClientManager();
        if (mqtt != null) mqtt.addCallbackListener(this);

        initUi();
        refreshData();
        updateStatusUi();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (mqtt != null) mqtt.removeCallbackListener(this); } catch (Throwable ignore) {}
    }

    private void initUi() {
        setTitle(R.string.user_management);

        binding.tvGateway.setText(sender.getGatewayId());
        binding.tvLock.setText(sender.getLockId());

        binding.btnClearAllNfc.setOnClickListener(v -> {
            SmartLockCommandSender.Result r = sender.clearAllNfc();
            toast(r.message);
        });

        binding.rvUsers.setLayoutManager(new LinearLayoutManager(this));
        adapter = new UserAdapter();
        binding.rvUsers.setAdapter(adapter);

        binding.fabAdd.setOnClickListener(v -> openAddOrEditDialog(null));

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filter(s==null?"":s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void updateStatusUi() {
        boolean connected = sender.isConnected();
        binding.tvMqttStatus.setText(connected ? getString(R.string.mqtt_connected) : getString(R.string.mqtt_disconnected));
        binding.tvMqttStatus.setTextColor(getResources().getColor(connected ? android.R.color.holo_green_dark : android.R.color.holo_red_dark));
        String gw = sender.getGatewayId(); String lock = sender.getLockId();
        int cnt = fingerCountManager.getCount(gw, lock);
        binding.tvFingerCount.setText(String.format(Locale.CHINA, getString(R.string.finger_count_fmt), cnt, fingerCountManager.getCap()));
    }

    private void refreshData() {
        all.clear();
        all.addAll(repo.list());
        filter(binding.etSearch.getText()==null?"":binding.etSearch.getText().toString());
    }

    private void filter(String key) {
        filtered.clear();
        if (TextUtils.isEmpty(key)) {
            filtered.addAll(all);
        } else {
            String k = key.toUpperCase();
            for (LocalUser u : all) {
                if (u == null) continue;
                if ((u.name != null && u.name.toUpperCase().contains(k)) ||
                        (u.nfcCardHex != null && u.nfcCardHex.toUpperCase().contains(k)) ||
                        (u.fingerUserHex != null && u.fingerUserHex.toUpperCase().contains(k))) {
                    filtered.add(u);
                }
            }
        }
        adapter.notifyDataSetChanged();
        binding.tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // --- MQTT 回调：用于处理授权结果并更新计数/状态 ---
    @Override public void onMessageReceived(String topic, String message) {
        runOnUiThread(() -> {
            try {
                String gw = sender.getGatewayId();
                if (!TextUtils.isEmpty(gw) && !TextUtils.isEmpty(topic) && topic.equals("device/" + gw)) {
                    JSONObject obj = new JSONObject(message == null ? "{}" : message);
                    String cmd = obj.optString("cmd", "");
                    String lock = sender.getLockId();
                    String lockId = obj.optString("lockId", null);
                    if (!TextUtils.isEmpty(lock) && !lock.equals(lockId)) return; // 非当前锁
                    String result = obj.optString("result", "");
                    if ("collectFinger".equalsIgnoreCase(cmd)) {
                        String feature = obj.optString("feature", null);
                        if (!TextUtils.isEmpty(feature) && !TextUtils.isEmpty(collectingUserId)) {
                            LocalUser tu = null;
                            for (LocalUser u : all) { if (collectingUserId.equals(u.id)) { tu = u; break; } }
                            if (tu != null) {
                                tu.fingerFeatureHex = feature;
                                repo.upsert(tu);
                                refreshData();
                                toast(getString(R.string.collect_success));
                            }
                            collectingUserId = null;
                        }
                    } else if ("authFinger".equalsIgnoreCase(cmd) && "ok".equalsIgnoreCase(result)) {
                        fingerCountManager.incOnSuccess(gw, lock);
                        updateStatusUi();
                        // 同步行内状态（best effort）
                        String userHex = obj.optString("user", null);
                        if (!TextUtils.isEmpty(userHex)) {
                            for (LocalUser u : all) {
                                if (userHex.equalsIgnoreCase(u.fingerUserHex)) { u.fingerOnLock = true; repo.upsert(u); break; }
                            }
                        }
                    } else if ("delFinger".equalsIgnoreCase(cmd) && "ok".equalsIgnoreCase(result)) {
                        fingerCountManager.decOnSuccess(gw, lock);
                        updateStatusUi();
                        String userHex = obj.optString("user", null);
                        if (!TextUtils.isEmpty(userHex)) {
                            for (LocalUser u : all) {
                                if (userHex.equalsIgnoreCase(u.fingerUserHex)) { u.fingerOnLock = false; repo.upsert(u); break; }
                            }
                        }
                    } else if ("authCard".equalsIgnoreCase(cmd) && !TextUtils.isEmpty(result)) {
                        // 更新nfcOnLock提示（仅近似）
                        String cardcodes = obj.optString("cardcodes", "");
                        if (!TextUtils.isEmpty(cardcodes) && cardcodes.length() >= 20) {
                            String op = cardcodes.substring(0, 2);
                            String nfc8 = cardcodes.substring(10, 18);
                            for (LocalUser u : all) {
                                if (nfc8.equalsIgnoreCase(u.nfcCardHex)) { u.nfcOnLock = "01".equals(op); repo.upsert(u); break; }
                            }
                        }
                    } else if ("clearAuth".equalsIgnoreCase(cmd) && "ok".equalsIgnoreCase(result)) {
                        // 清空卡授权后，仅将本地提示置为false
                        for (LocalUser u : all) { if (u.nfcOnLock) { u.nfcOnLock = false; repo.upsert(u);} }
                    }
                }
            } catch (Throwable ignore) {}
        });
    }

    // 以下回调不特别处理UI
    @Override public void onConnected() { runOnUiThread(this::updateStatusUi); }
    @Override public void onDisconnected() { runOnUiThread(this::updateStatusUi); }
    @Override public void onError(String error) { runOnUiThread(this::updateStatusUi); }
    @Override public void onSubscribeSuccess(String topic, int qos) { }
    @Override public void onUnsubscribeSuccess(String topic) { }

    // --- 适配器 ---
    private class UserAdapter extends RecyclerView.Adapter<UserVH> {
        @NonNull @Override public UserVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_user, parent, false);
            return new UserVH(v);
        }
        @Override public void onBindViewHolder(@NonNull UserVH h, int pos) { h.bind(filtered.get(pos)); }
        @Override public int getItemCount() { return filtered.size(); }
    }

    private class UserVH extends RecyclerView.ViewHolder {
        TextView tvName, tvRole, tvNfc, tvFinger;
        View btnEdit, btnDelete, btnNfcAuth, btnNfcDel, btnFingerCollect, btnFingerAuth, btnFingerDel;
        UserVH(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_user_name);
            tvRole = itemView.findViewById(R.id.tv_user_role);
            tvNfc = itemView.findViewById(R.id.tv_nfc_state);
            tvFinger = itemView.findViewById(R.id.tv_finger_state);
            btnEdit = itemView.findViewById(R.id.btn_edit);
            btnDelete = itemView.findViewById(R.id.btn_delete);
            btnNfcAuth = itemView.findViewById(R.id.btn_nfc_auth);
            btnNfcDel = itemView.findViewById(R.id.btn_nfc_delete);
            btnFingerCollect = itemView.findViewById(R.id.btn_finger_collect);
            btnFingerAuth = itemView.findViewById(R.id.btn_finger_auth);
            btnFingerDel = itemView.findViewById(R.id.btn_finger_delete);
        }
        void bind(LocalUser u) {
            tvName.setText(TextUtils.isEmpty(u.name) ? "(未命名)" : u.name);
            tvRole.setText(TextUtils.isEmpty(u.roleName) ? "OPERATOR" : u.roleName);
            String nfc = TextUtils.isEmpty(u.nfcCardHex) ? "未设置" : (u.nfcCardHex + (u.nfcOnLock?"(已下发)":""));
            tvNfc.setText("NFC:" + nfc);
            String finger = (TextUtils.isEmpty(u.fingerUserHex) ? "ID未设" : ("ID:"+u.fingerUserHex)) +
                    "/" + (TextUtils.isEmpty(u.fingerFeatureHex) ? "无特征" : "有特征") + (u.fingerOnLock?"(已下发)":"");
            tvFinger.setText("指纹:" + finger);

            btnEdit.setOnClickListener(v -> openAddOrEditDialog(u));
            btnDelete.setOnClickListener(v -> {
                repo.delete(u.id);
                refreshData();
                toast(getString(R.string.tip_data_deleted));
            });

            btnNfcAuth.setOnClickListener(v -> {
                if (TextUtils.isEmpty(u.nfcCardHex)) { toast("请先在用户信息中填写NFC卡号(8HEX)"); return; }
                SmartLockCommandSender.Result r = sender.authorizeNfc(u.nfcCardHex, true);
                toast(r.message);
            });
            btnNfcDel.setOnClickListener(v -> {
                if (TextUtils.isEmpty(u.nfcCardHex)) { toast("该用户无NFC卡号"); return; }
                SmartLockCommandSender.Result r = sender.authorizeNfc(u.nfcCardHex, false);
                toast(r.message);
            });

            btnFingerCollect.setOnClickListener(v -> { collectingUserId = u.id; collectFinger(); });
            btnFingerAuth.setOnClickListener(v -> {
                if (TextUtils.isEmpty(u.fingerUserHex)) { toast("请先设置指纹ID(8HEX)"); return; }
                if (TextUtils.isEmpty(u.fingerFeatureHex)) { toast("请先采集指纹或填写特征HEX"); return; }
                SmartLockCommandSender.Result r = sender.authorizeFinger(u.fingerUserHex, u.fingerFeatureHex);
                toast(r.message);
            });
            btnFingerDel.setOnClickListener(v -> {
                if (TextUtils.isEmpty(u.fingerUserHex)) { toast("无指纹ID，无法删除"); return; }
                SmartLockCommandSender.Result r = sender.deleteFinger(u.fingerUserHex);
                toast(r.message);
            });
        }
    }

    private void collectFinger() {
        try {
            if (!sender.isConnected()) { toast("请先连接到网关"); return; }
            String gw = sender.getGatewayId(); if (TextUtils.isEmpty(gw)) { toast("请先设置网关ID"); return; }
            String lock = sender.getLockId(); if (TextUtils.isEmpty(lock)) { toast("请先填写锁ID"); return; }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("cmd", "collectFinger");
            obj.put("clientId", gw);
            obj.put("lockId", lock);
            obj.put("id", String.valueOf(System.currentTimeMillis()));
            SimpleMqttClientManager m = mqtt;
            if (m != null) {
                boolean ok = m.publishMessage("smartHouse/" + gw, obj.toString(), 1);
                if (ok) toast("已下发采集指令"); else toast("发布失败");
                try { m.subscribeToTopic("device/" + gw, 1); } catch (Throwable ignore) {}
            }
        } catch (Throwable t) { toast("采集失败:" + t.getMessage()); }
    }

    // --- 新增/编辑对话框 ---
    private void openAddOrEditDialog(@Nullable LocalUser target) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder b = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this);
        b.setTitle(target == null ? R.string.add_user : R.string.edit_user);
        View v = LayoutInflater.from(this).inflate(R.layout.user_edit_dialog, null, false);
        EditText etName = v.findViewById(R.id.et_name);
        Spinner spRole = v.findViewById(R.id.sp_role);
        EditText etNfc = v.findViewById(R.id.et_nfc);
        EditText etFingerId = v.findViewById(R.id.et_finger_id);
        EditText etFeature = v.findViewById(R.id.et_feature);
        v.findViewById(R.id.btn_auto_id).setOnClickListener(view -> {
            String hex = repo.nextFingerUserHex(sender.getGatewayId(), sender.getLockId());
            etFingerId.setText(hex);
        });
        ArrayAdapter<String> roleAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, new String[]{"ADMIN","OPERATOR"});
        roleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spRole.setAdapter(roleAdapter);
        if (target != null) {
            etName.setText(target.name);
            spRole.setSelection("ADMIN".equalsIgnoreCase(target.roleName) ? 0 : 1);
            if (!TextUtils.isEmpty(target.nfcCardHex)) etNfc.setText(target.nfcCardHex);
            if (!TextUtils.isEmpty(target.fingerUserHex)) etFingerId.setText(target.fingerUserHex);
            if (!TextUtils.isEmpty(target.fingerFeatureHex)) etFeature.setText(target.fingerFeatureHex);
        }
        b.setView(v);
        b.setPositiveButton(R.string.common_ok, (dialog, which) -> {
            String name = val(etName);
            String role = spRole.getSelectedItemPosition()==0?"ADMIN":"OPERATOR";
            String nfc = val(etNfc);
            String fid = val(etFingerId);
            String feat = val(etFeature);
            if (TextUtils.isEmpty(name)) { toast("姓名不能为空"); return; }
            if (!TextUtils.isEmpty(nfc) && !nfc.matches("[0-9A-Fa-f]{8}")) { toast("NFC需8位HEX"); return; }
            if (!TextUtils.isEmpty(fid) && !fid.matches("[0-9A-Fa-f]{8}")) { toast("指纹ID需8位HEX"); return; }
            LocalUser u = (target==null? new LocalUser(): target);
            u.name = name; u.roleName = role; u.nfcCardHex = emptyToNull(nfc); u.fingerUserHex = emptyToNull(fid); u.fingerFeatureHex = emptyToNull(feat);
            repo.upsert(u);
            refreshData();
            toast(getString(R.string.tip_data_saved));
        });
        b.setNegativeButton(R.string.common_cancel, null);
        b.show();
    }

    private static String val(EditText et) { return et.getText()==null?"":et.getText().toString().trim(); }
    private static String emptyToNull(String s) { return TextUtils.isEmpty(s)?null:s; }

    // --- 轻量辅助：批量保存（不重建索引，保持最少改动） ---
    private static class RepoExt extends LocalUserRepository {
        public RepoExt(android.content.Context ctx) { super(ctx); }
    }
}
