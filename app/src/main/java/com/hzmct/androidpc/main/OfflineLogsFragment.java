package com.hzmct.androidpc.main;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.hzmct.androidpc.R;

public class OfflineLogsFragment extends Fragment implements View.OnClickListener {
    public OfflineLogsFragment() { super(R.layout.fragment_offline_logs_nav); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        View btn = view.findViewById(R.id.btn_open_offline_logs);
        if (btn != null) btn.setOnClickListener(this);
    }

    @Override public void onClick(View v) {
        if (v.getId() == R.id.btn_open_offline_logs) {
            try {
                startActivity(new android.content.Intent(requireContext(), com.hzmct.androidpc.smartlock.ui.OfflineLogActivity.class));
            } catch (Throwable ignore) {}
        }
    }
}

