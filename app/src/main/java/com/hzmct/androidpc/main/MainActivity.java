package com.hzmct.androidpc.main;

import android.content.Intent;
import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.cardview.widget.CardView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.ui.BaseActivity;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.login.LoginActivity;

/**
 * 主界面
 * 
 * 功能：
 * 1. 提供应用主入口
 * 2. 管理各个功能模块
 * 3. 提供用户信息和设置
 * 4. 处理会话管理
 */
public class MainActivity extends BaseActivity {
    
    private static final String TAG = "MainActivity";
    
    private DrawerLayout drawerLayout;
    private Toolbar toolbar;
    private BottomNavigationView bottomNavigationView;
    private NavigationView navigationView;
    
    private SessionManager sessionManager;
    private UserInfo currentUser;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        initViews();
        initData();
        setupEventListeners();
        checkSession();
    }
    
    /**
     * 初始化视图
     */
    private void initViews() {
        drawerLayout = findViewById(R.id.drawer_layout);
        toolbar = findViewById(R.id.toolbar);
        bottomNavigationView = findViewById(R.id.bottom_navigation);
        navigationView = findViewById(R.id.navigation_view);
        
        setSupportActionBar(toolbar);
        
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeAsUpIndicator(R.drawable.ic_menu);
        }
        
        // 设置底部导航默认选中项
        bottomNavigationView.setSelectedItemId(R.id.nav_home);

    }
    
    /**
     * 初始化数据
     */
    private void initData() {
        sessionManager = SessionManager.getInstance();
        currentUser = sessionManager.getCurrentUser();
        
        // 更新用户信息显示
        updateUserInfo();
    }
    
    /**
     * 设置事件监听器
     */
    private void setupEventListeners() {
        // 底部导航事件
        bottomNavigationView.setOnNavigationItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.nav_home) {
                showHomeFragment();
                return true;
            } else if (itemId == R.id.nav_users) {
                toolbar.setTitle(R.string.user_management);
                replaceFragment(new com.hzmct.androidpc.user.ui.UserManagementFragment());
                return true;
            } else if (itemId == R.id.nav_offline_logs) {
                toolbar.setTitle(R.string.offline_logs);
                replaceFragment(new com.hzmct.androidpc.smartlock.ui.OfflineLogFragment());
                return true;
            } else if (itemId == R.id.nav_settings) {
                toolbar.setTitle(R.string.common_settings);
                replaceFragment(new com.hzmct.androidpc.settings.SettingsFragment());
                return true;
            }
            return false;
        });
        
        // 侧边栏导航事件
        navigationView.setNavigationItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.nav_user_info) {
                showUserInfo();
            } else if (itemId == R.id.nav_settings) {
                showNetworkSettings();
            } else if (itemId == R.id.nav_logout) {
                logout();
            }
            
            drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }
    
    /**
     * 检查会话状态
     */
    private void checkSession() {
        if (!sessionManager.isSessionActive()) {
            // 会话已失效，跳转到登录界面
            navigateToLogin();
            return;
        }
        
        // 更新会话活动时间
        sessionManager.updateActivity();
        
        // 显示主页
        showHomeFragment();
    }
    
    /**
     * 显示主页
     */
    private void showHomeFragment() {
        // 标题使用系统显示名称（无配置回退 app_name）
        try {
            android.content.SharedPreferences sp = getSharedPreferences("SystemSettingsPrefs", MODE_PRIVATE);
            String name = sp.getString("system_display_name", null);
            if (name == null || name.trim().isEmpty()) {
                toolbar.setTitle(getString(R.string.app_name));
            } else {
                toolbar.setTitle(name);
            }
        } catch (Throwable ignore) { toolbar.setTitle(R.string.app_name); }
        
        // 这里可以创建并显示主页Fragment
        // 暂时使用简单的TextView作为主页
        Fragment fragment = new HomeFragment();
        replaceFragment(fragment);
    }
    
    /**
     * 替换Fragment
     */
    private void replaceFragment(Fragment fragment) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        FragmentTransaction transaction = fragmentManager.beginTransaction();
        transaction.replace(R.id.fragment_container, fragment);
        transaction.commit();
    }
    
    
    // 扫码器入口移除
    
      
    /**
     * 显示用户信息
     */
    private void showUserInfo() {
        if (currentUser != null) {
            String userInfo = String.format("用户名: %s\n姓名: %s\n角色: %s\n部门: %s",
                currentUser.getUsername(),
                currentUser.getRealName(),
                currentUser.getRole().getDisplayName(),
                currentUser.getDepartment() != null ? currentUser.getDepartment() : "未设置");
            
            Toast.makeText(this, userInfo, Toast.LENGTH_LONG).show();
        }
    }
    
    /**
     *显示网络设置界面
     */
    private void showNetworkSettings() {
        Intent intent = new Intent(this, com.hzmct.androidpc.settings.NetworkSettingsActivity.class);
        startActivity(intent);
    }
    
    /**
     * 退出登录
     */
    private void logout() {
        // 结束会话
        sessionManager.endSession();
        
        // 跳转到登录界面
        navigateToLogin();
        
        Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show();
    }
    
    /**
     * 更新用户信息显示
     */
    private void updateUserInfo() {
        if (currentUser != null && navigationView != null) {
            // 更新侧边栏头部信息
            View headerView = navigationView.getHeaderView(0);
            if (headerView != null) {
                TextView tvUsername = headerView.findViewById(R.id.tv_nav_username);
                TextView tvUserEmail = headerView.findViewById(R.id.tv_nav_user_email);
                
                if (tvUsername != null) {
                    tvUsername.setText(currentUser.getDisplayName());
                }
                
                if (tvUserEmail != null) {
                    tvUserEmail.setText(currentUser.getDepartment() != null ? 
                        currentUser.getDepartment() : "未设置部门");
                }
            }
        }
    }
    
    /**
     * 跳转到登录界面
     */
    private void navigateToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
        finish();
    }
    
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }
    
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            drawerLayout.openDrawer(GravityCompat.START);
            return true;
        } else if (itemId == R.id.action_refresh) {
            checkSession();
            return true;
        } else if (itemId == R.id.action_logout) {
            logout();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
    
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // 默认行为
        return super.onKeyDown(keyCode, event);
    }
    
    @Override
    public void onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        } else {
            super.onBackPressed();
        }
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        
        // 检查会话状态
        if (!sessionManager.isSessionActive()) {
            navigateToLogin();
            return;
        }
        
        // 更新会话活动时间
        sessionManager.updateActivity();
    }
    
    /**
     * 主页Fragment
     */
    public static class HomeFragment extends Fragment implements View.OnClickListener {

        // 扫码器卡片移除
        private CardView cardMqttSettings;
        private CardView cardRfidAccess;
        private CardView cardSmartLock;
        private CardView cardUserManagement;
        private CardView cardAbnormal;
        private CardView cardOfflineLogs;
        // 用户信息视图
        private TextView tvCurrentUserName;
        private TextView tvCurrentUserRole;
        // 异常记录 ViewModel
        private com.hzmct.androidpc.rfid.viewmodel.AbnormalViewModel abnormalViewModel;

        public HomeFragment() {
            super(R.layout.fragment_home);
        }
        
        @Override
        public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);

            // 初始化 ViewModel
            abnormalViewModel = new ViewModelProvider(this).get(com.hzmct.androidpc.rfid.viewmodel.AbnormalViewModel.class);

            // 初始化卡片视图
            initCards(view);

            // 设置点击事件监听器
            setupClickListeners();

            // 初始化 MQTT 状态与设置入口
            initMqttStatus(view);
            updateMqttStatus(view);
            updateSmartLockStatus(view);
            updateOfflineBanner(view);
            updateStatusIcons(view);

            // 绑定并渲染用户信息（用户名 + 角色）
            bindUserInfoViews(view);
            updateUserInfoBanner();

            // 订阅异常记录未读数 LiveData，异步更新 UI
            abnormalViewModel.getUnreadCount().observe(getViewLifecycleOwner(), unreadCount -> {
                updateAbnormalUnreadUI(view, unreadCount);
            });

            // 触发后台加载未读数
            abnormalViewModel.refreshUnreadCount();

            // 订阅集中状态仓库（Repository → LiveData），统一驱动主页状态更新
            try {
                com.hzmct.androidpc.common.status.StatusViewModel vm =
                        new ViewModelProvider(requireActivity()).get(com.hzmct.androidpc.common.status.StatusViewModel.class);
                vm.getStatus().observe(getViewLifecycleOwner(), s -> {
                    updateSmartLockStatus(view);
                    updateOfflineBanner(view);
                    updateStatusIcons(view);
                });
            } catch (Throwable ignore) {}
        }

        private void bindUserInfoViews(@NonNull View root) {
            tvCurrentUserName = root.findViewById(R.id.tv_current_user_name);
            tvCurrentUserRole = root.findViewById(R.id.tv_current_user_role);
        }

        private void updateUserInfoBanner() {
            try {
                com.hzmct.androidpc.common.manager.SessionManager sm = com.hzmct.androidpc.common.manager.SessionManager.getInstance();
                com.hzmct.androidpc.common.model.UserInfo u = sm != null ? sm.getCurrentUser() : null;
                if (tvCurrentUserName != null) {
                    String nameLabel = getString(R.string.username_label);
                    String nameValue = (u != null ? u.getDisplayName() : "-");
                    tvCurrentUserName.setText(nameLabel + ": " + nameValue);
                }
                if (tvCurrentUserRole != null) {
                    String roleLabel = getString(R.string.label_role);
                    String roleValue = (u != null && u.getRole() != null ? u.getRole().getDisplayName() : "-");
                    tvCurrentUserRole.setText(roleLabel + ": " + roleValue);
                }
            } catch (Throwable ignore) { /* 安全兜底，避免崩溃 */ }
        }

        private final android.content.BroadcastReceiver smartLockStatusReceiver = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                if ("com.hzmct.androidpc.smartlock.STATUS_UPDATE".equals(intent.getAction())) {
                    View v = getView();
                    if (v != null) {
                        updateSmartLockStatus(v);
                        updateOfflineBanner(v);
                        updateStatusIcons(v);
                    }
                }
            }
        };

        @Override
        public void onResume() {
            super.onResume();
            // 会话可能因 NFC 切换而变化，回到前台时刷新展示
            updateUserInfoBanner();
            try {
                android.content.IntentFilter f = new android.content.IntentFilter("com.hzmct.androidpc.smartlock.STATUS_UPDATE");
                requireContext().registerReceiver(smartLockStatusReceiver, f);
            } catch (Throwable ignored) {}
            View v = getView();
            if (v != null) updateSmartLockStatus(v);
            View v2 = getView();
            if (v2 != null) updateMqttStatus(v2);
            View v3 = getView();
            if (v3 != null) updateOfflineBanner(v3);
        }

        @Override
        public void onPause() {
            super.onPause();
            try { requireContext().unregisterReceiver(smartLockStatusReceiver); } catch (Throwable ignored) {}
        }
        
        /**
         * 初始化卡片视图
         */
        private void initCards(View view) {
            // 扫码器/用户管理/离线日志卡片移除
            cardMqttSettings = view.findViewById(R.id.card_mqtt_settings);
            cardRfidAccess = view.findViewById(R.id.card_rfid_access);
            cardSmartLock = view.findViewById(R.id.card_smart_lock);
            cardAbnormal = view.findViewById(R.id.card_abnormal_records);
            // 不再在此处同步调用 updateAbnormalUnread，改为订阅 LiveData
        }
        
        /**
         * 设置点击事件监听器
         */
        private void setupClickListeners() {
            // 扫码器卡片移除
            if (cardMqttSettings != null) cardMqttSettings.setOnClickListener(this);
            if (cardRfidAccess != null) cardRfidAccess.setOnClickListener(this);
            if (cardSmartLock != null) cardSmartLock.setOnClickListener(this);
            if (cardAbnormal != null) cardAbnormal.setOnClickListener(this);
        }

        private void initMqttStatus(@NonNull View view) {
            View btn = view.findViewById(R.id.btn_open_mqtt_settings);
            if (btn != null) {
                btn.setOnClickListener(v -> openMqttClientActivity((MainActivity) getActivity()));
            }
        }

        private void updateMqttStatus(@NonNull View view) {
            try {
                TextView tv = view.findViewById(R.id.tv_mqtt_status);
                if (tv != null) {
                    com.hzmct.androidpc.common.AndroidPCApplication app = (com.hzmct.androidpc.common.AndroidPCApplication) requireActivity().getApplication();
                    com.hzmct.androidpc.lock.util.SimpleMqttClientManager mgr = app.getMqttClientManager();
                    boolean connected = (mgr != null) && mgr.isConnected();
                    tv.setText(connected ? getString(R.string.mqtt_connected) : getString(R.string.mqtt_disconnected));
                    tv.setTextColor(getResources().getColor(connected ? android.R.color.holo_green_dark : android.R.color.holo_red_dark));
                }
            } catch (Throwable ignore) {}
        }

        private void updateStatusIcons(@NonNull View view) {
            try {
                android.widget.ImageView sSmart = view.findViewById(R.id.status_smart_lock);
                android.widget.ImageView sMqtt = view.findViewById(R.id.status_mqtt);
                android.widget.ImageView sRfid = view.findViewById(R.id.status_rfid);
                android.content.SharedPreferences sp = requireContext().getSharedPreferences("OnlineStatePrefs", android.content.Context.MODE_PRIVATE);
                boolean gw = sp.getBoolean("gateway_online", false);
                boolean lk = sp.getBoolean("lock_online", false);
                boolean mq = sp.getBoolean("mqtt_online", false);
                boolean rf = sp.getBoolean("rfid_online", false);
                if (sSmart != null) {
                    int color;
                    if (gw && lk) color = android.R.color.holo_green_dark;
                    else if (gw || lk) color = android.R.color.holo_orange_dark;
                    else color = android.R.color.holo_red_dark;
                    sSmart.setImageTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(color)));
                }
                if (sMqtt != null) {
                    int color = mq ? android.R.color.holo_green_dark : android.R.color.holo_red_dark;
                    sMqtt.setImageTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(color)));
                }
                if (sRfid != null) {
                    int color = rf ? android.R.color.holo_green_dark : android.R.color.holo_red_dark;
                    sRfid.setImageTintList(android.content.res.ColorStateList.valueOf(getResources().getColor(color)));
                }
            } catch (Throwable ignore) {}
        }

        private void updateSmartLockStatus(@NonNull View view) {
            try {
                TextView tv = view.findViewById(R.id.tv_smart_lock_status);
                if (tv == null) return;
                com.hzmct.androidpc.common.AndroidPCApplication app = (com.hzmct.androidpc.common.AndroidPCApplication) requireActivity().getApplication();
                com.hzmct.androidpc.lock.util.SimpleMqttClientManager mgr = app.getMqttClientManager();
                boolean connected = (mgr != null) && mgr.isConnected();
                android.content.SharedPreferences sp = requireContext().getSharedPreferences("SmartLockPrefs", android.content.Context.MODE_PRIVATE);
                String gw = sp.getString("gateway_id", "");
                if (!connected) {
                    tv.setText(getString(R.string.status_gateway_not_connected));
                    tv.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
                    return;
                }
                if (gw == null || gw.trim().isEmpty()) {
                    tv.setText(getString(R.string.status_not_configured));
                    tv.setTextColor(getResources().getColor(android.R.color.darker_gray));
                    return;
                }
                boolean gwOnline = sp.getBoolean("gateway_online", false);
                boolean lockOnline = sp.getBoolean("lock_online", false);
                String gwText = gwOnline ? getString(R.string.status_gateway_online) : getString(R.string.status_gateway_offline);
                String lkText = lockOnline ? getString(R.string.status_lock_online) : getString(R.string.status_lock_offline);
                String summary = gwText + "；" + lkText;
                tv.setText(summary);
                int color = (gwOnline && lockOnline) ? android.R.color.holo_green_dark : (gwOnline ? android.R.color.holo_orange_dark : android.R.color.darker_gray);
                tv.setTextColor(getResources().getColor(color));
            } catch (Throwable ignore) {}
        }
        
        @Override
        public void onClick(View v) {
            MainActivity activity = (MainActivity) getActivity();
            if (activity == null) return;
            
            int id = v.getId();
            if (id == R.id.card_mqtt_settings) {
                // 点击MQTT设置卡片，打开MQTT客户端Activity
                openMqttClientActivity(activity);
            } else if (id == R.id.card_rfid_access) {
                Intent intent = new Intent(activity, com.hzmct.androidpc.rfid.settings.RfidSettingsActivity.class);
                activity.startActivity(intent);
            } else if (id == R.id.card_smart_lock) {
                openSmartLockControlActivity(activity);
            } else if (id == R.id.card_abnormal_records) {
                openAbnormalListActivity(activity);
            }
        }
        
        /**
         * 打开MQTT客户端Activity
         */
        private void openMqttClientActivity(MainActivity activity) {
            Intent intent = new Intent(activity, com.hzmct.androidpc.lock.ui.MqttClientActivity.class);
            activity.startActivity(intent);
        }
        /** 打开智能锁具控制页面 */
        private void openSmartLockControlActivity(MainActivity activity) {
            Intent intent = new Intent(activity, com.hzmct.androidpc.smartlock.ui.SmartLockControlActivity.class);
            activity.startActivity(intent);
        }

        /** 打开异常记录列表 */
        private void openAbnormalListActivity(MainActivity activity) {
            Intent intent = new Intent(activity, com.hzmct.androidpc.rfid.ui.AbnormalRecordListActivity.class);
            activity.startActivity(intent);
        }

        private void updateOfflineBanner(@NonNull View view) {
            try {
                View banner = view.findViewById(R.id.banner_offline);
                TextView tv = view.findViewById(R.id.tv_offline_summary);
                View btn = view.findViewById(R.id.btn_close_offline_banner);
                if (banner == null || tv == null || btn == null) return;
                android.content.SharedPreferences sp = requireContext().getSharedPreferences("OnlineStatePrefs", android.content.Context.MODE_PRIVATE);
                boolean gw = sp.getBoolean("gateway_online", false);
                boolean lk = sp.getBoolean("lock_online", false);
                boolean mq = sp.getBoolean("mqtt_online", false);
                boolean rf = sp.getBoolean("rfid_online", false);
                com.hzmct.androidpc.settings.AlertSettings as = new com.hzmct.androidpc.settings.AlertSettings(requireContext());
                boolean alertActive = sp.getBoolean("alert_active", false);
                boolean show = as.isBannerEnabled() && alertActive;
                banner.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) {
                    java.util.List<String> parts = new java.util.ArrayList<>();
                    if (!gw) parts.add("网关");
                    if (!lk) parts.add("智能锁");
                    if (!mq) parts.add("MQTT");
                    if (!rf) parts.add("RFID");
                    tv.setText("离线提醒：" + android.text.TextUtils.join("/", parts));
                    btn.setOnClickListener(x -> {
                        // 仅静音当前离线事件：记录 muted_event_seq = 当前 seq
                        long seq = sp.getLong("offline_event_seq", 0L);
                        sp.edit().putLong("muted_event_seq", seq).apply();
                        try { com.hzmct.androidpc.smartlock.util.OnlineEventLogger.get(requireContext().getApplicationContext()).refreshAlert(); } catch (Throwable ignore) {}
                        updateOfflineBanner(view);
                    });
                }
            } catch (Throwable ignore) {}
        }

        /**
         * 更新异常未读数 UI（由 LiveData 驱动，在主线程执行）
         */
        private void updateAbnormalUnreadUI(@NonNull View view, int unread) {
            try {
                android.widget.TextView tv = view.findViewById(R.id.tv_abnormal_unread);
                if (tv == null) return;
                tv.setText("未读: " + unread);
                int color = unread > 0 ? android.R.color.holo_red_dark : android.R.color.darker_gray;
                tv.setTextColor(getResources().getColor(color));
            } catch (Throwable ignore) {}
        }

        // 保留上方 onResume（注册广播+刷新状态），移除重复的 onResume 定义
    }
}
