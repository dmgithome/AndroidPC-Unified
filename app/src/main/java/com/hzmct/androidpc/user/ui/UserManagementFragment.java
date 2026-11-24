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
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener usersChanged =
            (prefs, key) -> main.post(() -> { refreshData(); updateStatusUi(); });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = ActivityUserManagementBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo = LocalUserRepository.get(requireContext());
        sender = SmartLockCommandSender.get(requireContext());
        fingerCountManager = new FingerCountManager(requireContext());
        mqtt = ((com.hzmct.androidpc.common.AndroidPCApplication) requireActivity().getApplication()).getMqttClientManager();
        if (mqtt != null) mqtt.addCallbackListener(this);

        initUi();
        repo.observe(usersChanged, true);
        refreshData();
        updateStatusUi();
    }

    @Override
    public void onDestroyView() {
        repo.observe(usersChanged, false);
        super.onDestroyView();
        try { if (mqtt != null) mqtt.removeCallbackListener(this); } catch (Throwable ignore) {}
        binding = null;
    }

    private void initUi() {
        binding.tvGateway.setText(sender.getGatewayId());
        binding.tvLock.setText(sender.getLockId());

        binding.btnClearAllNfc.setOnClickListener(v -> sender.clearAllNfc(feedback()));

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

    @Override public void onResume() {
        super.onResume();
        refreshData();
        updateStatusUi();
    }

    private void updateStatusUi() {
        if (binding == null) return;
        binding.tvGateway.setText(sender.getGatewayId());
        binding.tvLock.setText(sender.getLockId());
        boolean connected = sender.isConnected();
        binding.tvMqttStatus.setText(connected ? getString(R.string.mqtt_connected) : getString(R.string.mqtt_disconnected));
        binding.tvMqttStatus.setTextColor(getResources().getColor(connected ? android.R.color.holo_green_dark : android.R.color.holo_red_dark));
        String gw = sender.getGatewayId(); String lock = sender.getLockId();
        int cnt = fingerCountManager.getCount(gw, lock);
        binding.tvFingerCount.setText(String.format(Locale.CHINA, getString(R.string.finger_count_fmt), cnt, fingerCountManager.getCap()));
    }

    private void refreshData() {
        if (binding == null) return;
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

    private void toast(String message) {
        if (binding != null) Toast.makeText(binding.getRoot().getContext(), message, Toast.LENGTH_SHORT).show();
    }

    private SmartLockCommandSender.AsyncCallback feedback() {
        return new SmartLockCommandSender.AsyncCallback() {
            public void onSuccess(String message) { refreshData(); updateStatusUi(); toast(message); }
            public void onFailure(String message) { refreshData(); updateStatusUi(); toast(message); }
        };
    }

    private boolean confirmed(LocalUser user, LocalUser.Kind kind, String code) {
        if (TextUtils.isEmpty(code)) return false;
        LocalUser.Grant grant = user.findGrant(new LocalUser.Grant(sender.getGatewayId(), sender.getLockId(), kind, code));
        return grant != null && grant.confirmed;
    }

    // MQTT 回调
    @Override
    public void onMessageReceived(String topic, String message) { /* 不在此页处理 */ }
    @Override
    public void onConnected() { main.post(this::updateStatusUi); }
    @Override
    public void onDisconnected() { main.post(this::updateStatusUi); }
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
                String nfc = TextUtils.isEmpty(u.nfcCardHex) ? "未设置" : (u.nfcCardHex + (confirmed(u, LocalUser.Kind.CARD, u.nfcCardHex)?"(已下发)":""));
                tvNfc.setText("NFC:" + nfc);
                String finger = (TextUtils.isEmpty(u.fingerUserHex) ? "ID未设" : ("ID:"+u.fingerUserHex)) +
                        "/" + (TextUtils.isEmpty(u.fingerFeatureHex) ? "无特征" : "有特征") + (confirmed(u, LocalUser.Kind.FINGER, u.fingerUserHex)?"(已下发)":"");
                tvFinger.setText("指纹:" + finger);

                if (u.deleting) tvRole.setText("待撤权 · 点击删除重试（剩余 " + u.grants.size() + " 项）");
                for (View action : new View[]{btnEdit, btnNfcAuth, btnNfcDel, btnFingerCollect, btnFingerAuth, btnFingerDel}) {
                    action.setEnabled(!u.deleting);
                }
                btnEdit.setOnClickListener(v -> openAddOrEditDialog(u));
                btnDelete.setOnClickListener(v -> { sender.deleteUser(u.id, feedback()); refreshData(); });
                btnNfcAuth.setOnClickListener(v -> sender.setCredential(u, LocalUser.Kind.CARD, true, feedback()));
                btnNfcDel.setOnClickListener(v -> sender.setCredential(u, LocalUser.Kind.CARD, false, feedback()));
                btnFingerCollect.setOnClickListener(v -> sender.collectFinger(u.id, feedback()));
                btnFingerAuth.setOnClickListener(v -> sender.setCredential(u, LocalUser.Kind.FINGER, true, feedback()));
                btnFingerDel.setOnClickListener(v -> sender.setCredential(u, LocalUser.Kind.FINGER, false, feedback()));
            }
        }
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
            if (!feat.isEmpty() && !feat.matches("[0-9A-Fa-f]{1024}")) { toast("指纹特征需为512字节"); return; }
            try {
                repo.saveProfile(target == null ? null : target.id, name, role,
                        emptyToNull(nfc), emptyToNull(fid), emptyToNull(feat),
                        target == null || !java.util.Objects.equals(target.fingerFeatureHex, emptyToNull(feat)));
            } catch (IllegalStateException e) { toast(e.getMessage()); return; }
            refreshData();
            toast(getString(R.string.tip_data_saved));
        });
        b.setNegativeButton(R.string.common_cancel, null);
        b.show();
    }

    private static String val(EditText et) { return et.getText()==null?"":et.getText().toString().trim(); }
    private static String emptyToNull(String s) { return TextUtils.isEmpty(s)?null:s; }
}
