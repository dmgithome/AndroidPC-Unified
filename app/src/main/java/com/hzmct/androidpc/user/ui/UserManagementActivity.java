package com.hzmct.androidpc.user.ui;

import android.os.Bundle;
import androidx.annotation.Nullable;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.ui.BaseActivity;

/** 独立页面与首页共用用户管理流程。 */
public class UserManagementActivity extends BaseActivity {
    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setTitle(R.string.user_management);
        if (state == null) getSupportFragmentManager().beginTransaction()
                .replace(android.R.id.content, new UserManagementFragment()).commit();
    }
}
