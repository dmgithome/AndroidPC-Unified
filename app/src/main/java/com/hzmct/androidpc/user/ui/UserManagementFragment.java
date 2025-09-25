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
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hzmct.androidpc.R;
import com.hzmct.androidpc.databinding.ActivityUserManagementBinding;
import com.hzmct.androidpc.lock.util.SimpleMqttClientManager;
import com.hzmct.androidpc.smartlock.bridge.SmartLockCommandSender;
import com.hzmct.androidpc.smartlock.util.FingerCountManager;
import com.hzmct.androidpc.user.data.LocalUserRepository;
import com.hzmct.androidpc.user.model.LocalUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class UserManagementFragment extends Fragment implements SimpleMqttClientManager.MqttCallback {
    private ActivityUserManagementBinding binding;
    private LocalUserRepository repo;
    private SmartLockCommandSender sender;
    private FingerCountManager fingerCountManager;
    private SimpleMqttClientManager mqtt;

    private final List<LocalUser> all = new ArrayList<>();
    private final List<LocalUser> filtered = new ArrayList<>();
    private UserAdapter adapter;
    private String collectingUserId = null; // 采集指纹的目标用户

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = ActivityUserManagementBinding.inflate(inflater, container, false);
        return binding.getRoot()
;    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo = new LocalUserRepository(requireContext());
        sender = new SmartLockCommandSender(requireContext());
        fingerCountManager = new FingerCountManager(requireContext());
        mqtt = ((com.hzmct.androidpc.common.AndroidPCApplication) requireActivity().getApplication()).getMqttClientManager();
        if (mqtt != null) mqtt.addCallbackListener(this);

        initUi();
        refreshData();
        updateStatusUi();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        try { if (mqtt != null) mqtt.removeCallbackListener(this); } catch (Throwable ignore) {}
        binding = null;
    }

    private void initUi() {
        binding.tvGateway.setText(sender.getGatewayId());
        binding.tvLock.setText(sender.getLockId());

        binding.btnClearAllNfc.setOnClickListener(v -> {
            SmartLockCommandSender.Result r = sender.clearAllNfc();
            toast(r.message);
        });

        binding.rvUsers.setLayoutManager(new LinearLayoutManager(requireContext()));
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
    }

    private void toast(String s) { Toast.makeText(requireContext(), s, Toast.LENGTH_SHORT).show(); }

    // MQTT 回调
    @Override
    public void onMessageReceived(String topic, String message) { /* 不在此页处理 */ }
    @Override
    public void onConnected() { requireActivity().runOnUiThread(this::updateStatusUi); }
    @Override
    public void onDisconnected() { requireActivity().runOnUiThread(this::updateStatusUi); }
    @Override
    public void onError(String error) { }
    @Override
    public void onSubscribeSuccess(String topic, int qos) { }
    @Override
    public void onUnsubscribeSuccess(String topic) { }

    private class UserAdapter extends RecyclerView.Adapter<UserAdapter.VH> {
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_user, parent, false);
            return new VH(v);
        }
        @Override public void onBindViewHolder(@NonNull VH h, int position) {
            LocalUser u = filtered.get(position);
            h.bind(u);
        }
        @Override public int getItemCount() { return filtered.size(); }

        class VH extends RecyclerView.ViewHolder {
            TextView tvName, tvRole, tvNfc, tvFinger; View btnEdit, btnDelete, btnNfcAuth, btnNfcDel, btnFingerCollect, btnFingerAuth, btnFingerDel;
            VH(@NonNull View itemView) {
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
                btnDelete.setOnClickListener(v -> { repo.delete(u.id); refreshData(); toast(getString(R.string.tip_data_deleted)); });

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
        com.google.android.material.dialog.MaterialAlertDialogBuilder b = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext());
        b.setTitle(target == null ? R.string.add_user : R.string.edit_user);
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.user_edit_dialog, null, false);
        EditText etName = v.findViewById(R.id.et_name);
        Spinner spRole = v.findViewById(R.id.sp_role);
        EditText etNfc = v.findViewById(R.id.et_nfc);
        EditText etFingerId = v.findViewById(R.id.et_finger_id);
        EditText etFeature = v.findViewById(R.id.et_feature);
        v.findViewById(R.id.btn_auto_id).setOnClickListener(view -> {
            String hex = repo.nextFingerUserHex(sender.getGatewayId(), sender.getLockId());
            etFingerId.setText(hex);
        });
        ArrayAdapter<String> roleAdapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, new String[]{"ADMIN","OPERATOR"});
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
}
