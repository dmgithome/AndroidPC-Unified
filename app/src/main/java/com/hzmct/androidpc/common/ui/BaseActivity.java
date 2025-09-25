package com.hzmct.androidpc.common.ui;

import android.Manifest;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;
import com.hzmct.androidpc.common.model.Permissions;
import com.hzmct.androidpc.common.util.PermissionGuide;
import com.hzmct.androidpc.common.util.PermissionUtils;
// 语音相关已移除：保留同名方法为无操作以兼容调用

/**
 * 基础Activity类
 * 所有Activity的基类，提供通用功能
 */
public class BaseActivity extends AppCompatActivity {
    
    private static final String TAG = "BaseActivity";
    private boolean mPermissionsChecked = false;
    
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate: " + getClass().getSimpleName());
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "onResume: " + getClass().getSimpleName());
        
        // 检查权限（存储 + 通知）
        checkAndRequestPermissions();
        if (!com.hzmct.androidpc.common.util.PermissionUtils.hasNotificationPermission(this)) {
            com.hzmct.androidpc.common.util.PermissionUtils.requestNotificationPermission(this);
        }
    }
    
    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "onPause: " + getClass().getSimpleName());
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "onDestroy: " + getClass().getSimpleName());
    }
    
    /**
     * 获取当前用户信息
     */
    protected UserInfo getCurrentUser() {
        // 这里应该从SessionManager或其他地方获取当前用户信息
        // 暂时返回一个默认用户
        UserInfo user = new UserInfo();
        user.setUserId("default_user");
        user.setUsername("默认用户");
        user.setRole(UserRole.OPERATOR); // 设置操作员角色
        return user;
    }
    
    // 语音相关方法已完全移除
    
    /**
     * 检查并请求权限
     */
    private void checkAndRequestPermissions() {
        if (mPermissionsChecked) {
            return; // 避免重复检查
        }
        
        // 检查存储权限
        if (!PermissionUtils.hasStoragePermissions(this)) {
            Log.d(TAG, "存储权限未授予，准备请求权限");
            requestStoragePermissions();
        } else {
            Log.d(TAG, "存储权限已授予");
            mPermissionsChecked = true;
            onPermissionsGranted();
        }
    }
    
    /**
     * 请求存储权限
     */
    private void requestStoragePermissions() {
        PermissionGuide.showStoragePermissionGuide(this);
    }
    
    /**
     * 权限授予回调
     */
    protected void onPermissionsGranted() {
        // 子类可以重写此方法来处理权限授予后的逻辑
        Log.d(TAG, "权限已授予");
        
        // 重新初始化LogUtils
        com.hzmct.androidpc.common.util.LogUtils.setContext(this);
        com.hzmct.androidpc.common.util.LogUtils.reinitLogFile();
    }
    
    /**
     * 权限拒绝回调
     */
    protected void onPermissionsDenied() {
        // 子类可以重写此方法来处理权限拒绝后的逻辑
        Log.d(TAG, "权限被拒绝");
        Toast.makeText(this, "某些权限被拒绝，可能影响应用功能", Toast.LENGTH_SHORT).show();
    }
    
    /**
     * 处理权限请求结果
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        
        if (requestCode == PermissionUtils.REQUEST_CODE_STORAGE_PERMISSIONS) {
            boolean allGranted = PermissionUtils.handlePermissionResult(requestCode, permissions, grantResults);
            
            if (allGranted) {
                mPermissionsChecked = true;
                onPermissionsGranted();
            } else {
                onPermissionsDenied();
            }
        }
    }
    
    /**
     * 检查是否拥有存储权限
     */
    protected boolean hasStoragePermissions() {
        return PermissionUtils.hasStoragePermissions(this);
    }
    
    /**
     * 检查是否拥有位置权限
     */
    protected boolean hasLocationPermissions() {
        return PermissionUtils.hasLocationPermissions(this);
    }
    
    /**
     * 检查是否拥有蓝牙权限
     */
    // 本应用不使用蓝牙
    
    /**
     * 请求特定权限
     */
    protected void requestAppPermissions(String[] permissions, int requestCode) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            ActivityCompat.requestPermissions(this, permissions, requestCode);
        }
    }
}
