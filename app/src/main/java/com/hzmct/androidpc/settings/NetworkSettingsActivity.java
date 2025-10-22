package com.hzmct.androidpc.settings;

import android.os.Bundle;
import android.util.Log;
import com.google.android.material.button.MaterialButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.textfield.TextInputEditText;
import com.hzmct.androidpc.R;
import com.hzmct.androidpc.common.network.NetworkAuthService;
import com.hzmct.androidpc.common.network.NetworkConfig;
import java.io.IOException;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import java.util.concurrent.TimeUnit;

/**
 * 网络设置界面
 * 用于配置API服务器地址等网络设置
 */
public class NetworkSettingsActivity extends AppCompatActivity {
    private static final String TAG = "NetworkSettingsActivity";
    
    // UI组件
    private Toolbar toolbar;
    private TextInputEditText apiUrlInput;
    private TextView networkStatusText;
    private MaterialButton saveButton;
    private MaterialButton resetButton;
    private MaterialButton testConnectionButton;
    private TextView testEndpointText;
    
    // 管理器
    private NetworkConfig networkConfig;
    private NetworkAuthService networkAuthService;
    private OkHttpClient testHttp;
    private String testEndpointPath;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        try {
            // 设置布局
            setContentView(R.layout.activity_network_settings);
            
            // 初始化管理器
            networkConfig = NetworkConfig.getInstance(this);
            networkAuthService = NetworkAuthService.getInstance(this);
            testEndpointPath = getString(R.string.network_settings_test_endpoint);
            testHttp = new OkHttpClient.Builder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build();
            
            // 初始化视图
            initViews();
            
            // 加载当前设置
            loadCurrentSettings();
            
            // 设置事件监听
            setupListeners();
            
            Log.d(TAG, "NetworkSettingsActivity创建成功");
        } catch (Exception e) {
            Log.e(TAG, "NetworkSettingsActivity创建失败", e);
            Toast.makeText(this, "网络设置界面初始化失败", Toast.LENGTH_SHORT).show();
            finish();
        }
    }
    
    private void initViews() {
        try {
            toolbar = findViewById(R.id.toolbar);
            apiUrlInput = findViewById(R.id.api_url_input);
            networkStatusText = findViewById(R.id.network_status_text);
            saveButton = findViewById(R.id.save_button);
            resetButton = findViewById(R.id.reset_button);
            testConnectionButton = findViewById(R.id.test_connection_button);
            testEndpointText = findViewById(R.id.test_endpoint_text);
            
            // 设置Toolbar
            setSupportActionBar(toolbar);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
                getSupportActionBar().setDisplayShowHomeEnabled(true);
            }
            
            Log.d(TAG, "UI组件初始化成功");
        } catch (Exception e) {
            Log.e(TAG, "UI组件初始化失败", e);
        }
    }
    
    private void loadCurrentSettings() {
        try {
            // 加载API服务器地址
            String apiUrl = networkConfig.getApiBaseUrl();
            apiUrlInput.setText(apiUrl);
            
            // 更新状态显示
            updateNetworkStatus();
            
            Log.d(TAG, "加载网络设置成功: " + apiUrl);
        } catch (Exception e) {
            Log.e(TAG, "加载网络设置失败", e);
        }
    }
    
    private void updateNetworkStatus() {
        try {
            String status = networkConfig.getConfigStatus();
            networkStatusText.setText(status);
            
            // 根据配置状态设置颜色
            if (networkConfig.isValidConfig()) {
                networkStatusText.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
            } else {
                networkStatusText.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            }
            updateTestEndpointDisplay();
        } catch (Exception e) {
            Log.e(TAG, "更新网络状态失败", e);
        }
    }

    private void updateTestEndpointDisplay() {
        try {
            if (testEndpointText == null) {
                return;
            }
            String relative = getString(R.string.network_settings_test_endpoint_label, testEndpointPath);
            String fullLine = "";
            String baseUrl = networkConfig.getApiBaseUrl();
            if (baseUrl != null && !baseUrl.trim().isEmpty()) {
                String fullUrl = networkConfig.getFullApiUrl(testEndpointPath);
                fullLine = "\n" + getString(R.string.network_settings_test_endpoint_full, fullUrl);
            }
            testEndpointText.setText(relative + fullLine);
        } catch (Exception e) {
            Log.e(TAG, "更新测试接口信息失败", e);
        }
    }
    
    private void setupListeners() {
        try {
            // 保存按钮
            saveButton.setOnClickListener(v -> {
                saveSettings();
            });
            
            // 重置按钮
            resetButton.setOnClickListener(v -> {
                resetSettings();
            });
            
            // 测试连接按钮
            testConnectionButton.setOnClickListener(v -> {
                testConnection();
            });
            
            Log.d(TAG, "事件监听器设置成功");
        } catch (Exception e) {
            Log.e(TAG, "事件监听器设置失败", e);
        }
    }
    
    private void saveSettings() {
        try {
            // 获取API服务器地址
            String apiUrl = apiUrlInput.getText().toString().trim();
            
            if (apiUrl.isEmpty()) {
                Toast.makeText(this, "API服务器地址不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            
            // 验证URL格式
            if (!apiUrl.startsWith("http://") && !apiUrl.startsWith("https://")) {
                Toast.makeText(this, "请输入有效的URL地址（以http://或https://开头）", Toast.LENGTH_SHORT).show();
                return;
            }
            
            // 保存到NetworkConfig
            networkConfig.setApiBaseUrl(apiUrl);
            
            // 更新状态显示
            updateNetworkStatus();
            
            Toast.makeText(this, "网络设置保存成功", Toast.LENGTH_SHORT).show();
            Log.d(TAG, "网络设置保存成功: " + apiUrl);
            
        } catch (Exception e) {
            Log.e(TAG, "保存网络设置失败", e);
            Toast.makeText(this, "保存网络设置失败", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void resetSettings() {
        try {
            // 重置网络设置
            networkConfig.resetToDefault();
            apiUrlInput.setText(networkConfig.getApiBaseUrl());
            updateNetworkStatus();
            
            Toast.makeText(this, "网络设置已重置为默认值", Toast.LENGTH_SHORT).show();
            Log.d(TAG, "网络设置已重置为默认值");
            
        } catch (Exception e) {
            Log.e(TAG, "重置网络设置失败", e);
            Toast.makeText(this, "重置网络设置失败", Toast.LENGTH_SHORT).show();
        }
    }
    
    private void testConnection() {
        try {
            String apiUrl = apiUrlInput.getText().toString().trim();
            if (apiUrl.isEmpty()) {
                Toast.makeText(this, "请先输入API服务器地址", Toast.LENGTH_SHORT).show();
                return;
            }
            
            // 临时保存设置进行测试
            networkConfig.setApiBaseUrl(apiUrl);
            
            // 显示测试中提示
            testConnectionButton.setText("测试中...");
            testConnectionButton.setEnabled(false);
            
            // 异步测试连接
            new Thread(() -> {
                try {
                    // 简单测试：尝试访问登录接口
                    boolean isConnected = testNetworkConnection();
                    
                    // 在主线程更新UI
                    runOnUiThread(() -> {
                        testConnectionButton.setText("测试连接");
                        testConnectionButton.setEnabled(true);
                        
                        if (isConnected) {
                            Toast.makeText(NetworkSettingsActivity.this, "连接测试成功", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(NetworkSettingsActivity.this, "连接测试失败，请检查地址和网络", Toast.LENGTH_SHORT).show();
                        }
                    });
                    
                } catch (Exception e) {
                    Log.e(TAG, "测试连接失败", e);
                    runOnUiThread(() -> {
                        testConnectionButton.setText("测试连接");
                        testConnectionButton.setEnabled(true);
                        Toast.makeText(NetworkSettingsActivity.this, "连接测试失败", Toast.LENGTH_SHORT).show();
                    });
                }
            }).start();
            
        } catch (Exception e) {
            Log.e(TAG, "测试连接失败", e);
            Toast.makeText(this, "测试连接失败", Toast.LENGTH_SHORT).show();
        }
    }
    
    private boolean testNetworkConnection() {
        String testUrl = networkConfig.getFullApiUrl(testEndpointPath);
        long t0 = System.nanoTime();
        try {
            Request req = new Request.Builder().url(testUrl).get().build();
            try (Response resp = testHttp.newCall(req).execute()) {
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                boolean ok = resp.isSuccessful();
                Log.d(TAG, "测试连接: " + testUrl + ", code=" + resp.code() + ", timeMs=" + ms);
                runOnUiThread(() -> Toast.makeText(this,
                        (ok ? "连接成功 " : "连接失败 ") + resp.code() + "，" + ms + "ms",
                        Toast.LENGTH_SHORT).show());
                return ok;
            }
        } catch (IOException e) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            Log.e(TAG, "测试连接异常: " + e.getMessage() + ", 耗时=" + ms + "ms", e);
            runOnUiThread(() -> Toast.makeText(this, "连接异常: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            return false;
        }
    }
    
    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }
}
