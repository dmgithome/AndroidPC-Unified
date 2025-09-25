package com.hzmct.androidpc.main;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.hzmct.androidpc.R;

public class UsersFragment extends Fragment implements View.OnClickListener {
    public UsersFragment() { super(R.layout.fragment_users_nav); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        View btn = view.findViewById(R.id.btn_open_users);
        if (btn != null) btn.setOnClickListener(this);
    }

    @Override public void onClick(View v) {
        if (v.getId() == R.id.btn_open_users) {
            try {
                startActivity(new android.content.Intent(requireContext(), com.hzmct.androidpc.user.ui.UserManagementActivity.class));
            } catch (Throwable ignore) {}
        }
    }
}

