package com.hzmct.androidpc.main;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.hzmct.androidpc.R;
import androidx.lifecycle.ViewModelProvider;

public class OfflineLogsFragment extends Fragment implements View.OnClickListener {
    public OfflineLogsFragment() { super(R.layout.fragment_offline_logs_nav); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        View btn = view.findViewById(R.id.btn_open_offline_logs);
        if (btn != null) btn.setOnClickListener(this);

        // 订阅集中状态仓库（仅用于在离线时高亮入口或后续扩展）
        try {
            com.hzmct.androidpc.common.status.StatusViewModel vm =
                    new ViewModelProvider(requireActivity()).get(com.hzmct.androidpc.common.status.StatusViewModel.class);
            vm.getStatus().observe(getViewLifecycleOwner(), s -> {
                // 如需可在此动态调整文案或样式，此处保持轻量不改UI结构
                // 例如：按钮可根据是否有未读离线记录/当前离线状态调整可见性
            });
        } catch (Throwable ignore) {}
    }

    @Override public void onClick(View v) {
        if (v.getId() == R.id.btn_open_offline_logs) {
            try {
                startActivity(new android.content.Intent(requireContext(), com.hzmct.androidpc.smartlock.ui.OfflineLogActivity.class));
            } catch (Throwable ignore) {}
        }
    }
}
