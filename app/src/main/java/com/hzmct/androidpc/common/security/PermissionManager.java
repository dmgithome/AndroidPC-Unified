package com.hzmct.androidpc.common.security;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;

import com.blankj.utilcode.util.LogUtils;
import com.hzmct.androidpc.common.manager.SessionManager;
import com.hzmct.androidpc.common.model.Permissions;
import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 权限管理器 - 统一管理应用权限系统
 * 基于PDA项目实现，简化为两种角色：管理员和操作员
 */
public class PermissionManager {
    private static final String TAG = "PermissionManager";
    private static PermissionManager instance;
    
    private SharedPreferences prefs;
    private Context context;

    private PermissionManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences("permission_prefs", Context.MODE_PRIVATE);
    }

    public static synchronized PermissionManager getInstance(Context context) {
        if (instance == null) {
            instance = new PermissionManager(context.getApplicationContext());
        }
        return instance;
    }

    /**
     * 检查当前用户是否有指定权限
     * @param permission 权限标识
     * @return 是否有权限
     */
    public boolean hasPermission(String permission) {
        SessionManager sessionManager = SessionManager.getInstance(context);
        UserInfo currentUser = sessionManager.getCurrentUser();
        
        if (currentUser == null) {
            Log.w(TAG, "没有当前用户，拒绝权限");
            return false;
        }
        
        // 管理员拥有所有权限
        if (currentUser.isAdmin()) {
            Log.d(TAG, "用户 " + currentUser.getUsername() + " 是管理员，拥有权限: " + permission);
            return true;
        }
        
        // 普通用户根据角色权限检查
        boolean hasPermission = currentUser.hasPermission(permission);
        Log.d(TAG, "用户 " + currentUser.getUsername() + " " + 
              (hasPermission ? "有" : "没有") + "权限: " + permission);
        
        return hasPermission;
    }

    /**
     * 检查当前用户是否有任意一个权限
     * @param permissions 权限列表
     * @return 是否有任意一个权限
     */
    public boolean hasAnyPermission(String... permissions) {
        for (String permission : permissions) {
            if (hasPermission(permission)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 检查当前用户是否有所有权限
     * @param permissions 权限列表
     * @return 是否有所有权限
     */
    public boolean hasAllPermissions(String... permissions) {
        for (String permission : permissions) {
            if (!hasPermission(permission)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 获取当前用户角色
     * @return 用户角色
     */
    public UserRole getCurrentUserRole() {
        SessionManager sessionManager = SessionManager.getInstance(context);
        UserInfo currentUser = sessionManager.getCurrentUser();
        
        if (currentUser == null) {
            return UserRole.OPERATOR; // 默认操作员角色
        }
        
        return currentUser.getRole();
    }

    /**
     * 获取当前用户角色显示名称
     * @return 角色显示名称
     */
    public String getCurrentUserRoleDisplayName() {
        UserRole role = getCurrentUserRole();
        return role != null ? role.getDisplayName() : "未知角色";
    }

    /**
     * 更新Activity的UI基于权限
     * @param activity Activity
     */
    public void updateUIBasedOnPermissions(Activity activity) {
        SessionManager sessionManager = SessionManager.getInstance(context);
        UserInfo currentUser = sessionManager.getCurrentUser();
        
        if (currentUser == null) {
            Log.w(TAG, "没有当前用户，不更新UI权限");
            return;
        }
        
        Log.d(TAG, "更新UI权限，用户: " + currentUser.getUsername());
        
        // 管理员拥有所有权限
        if (currentUser.isAdmin()) {
            Log.d(TAG, "用户是管理员，显示所有功能");
            // 这里应该显示所有功能按钮，具体UI控制需要在实际Activity中实现
            return;
        }
        
        // 操作员权限
        Log.d(TAG, "用户是操作员，显示基础功能");
        // 扫码器使用权限 - 具体UI控制需要在实际Activity中实现
        
        // GPIO控制权限 - 具体UI控制需要在实际Activity中实现
        
        // 系统配置权限 - 操作员无权访问
    }

    /**
     * 设置视图可见性
     * @param activity Activity
     * @param viewId 视图ID
     * @param visible 是否可见
     */
    private void setViewVisibility(Activity activity, int viewId, boolean visible) {
        View view = activity.findViewById(viewId);
        if (view != null) {
            view.setVisibility(visible ? View.VISIBLE : View.GONE);
            Log.d(TAG, "设置视图 " + viewId + " 可见性: " + visible);
        } else {
            Log.w(TAG, "找不到视图: " + viewId);
        }
    }

    /**
     * 检查权限并处理拒绝情况
     * @param permission 权限标识
     * @param errorMessage 错误消息
     * @return 是否有权限
     */
    public boolean checkPermissionWithMessage(String permission, String errorMessage) {
        if (!hasPermission(permission)) {
            Log.w(TAG, "权限检查失败: " + permission);
            // 可以在这里显示Toast或其他提示
            return false;
        }
        return true;
    }

    /**
     * 获取用户权限列表
     * @return 权限列表
     */
    public String[] getCurrentUserPermissions() {
        UserRole role = getCurrentUserRole();
        if (role == null) {
            return new String[0];
        }
        
        return role.getPermissions().toArray(new String[0]);
    }

    /**
     * 检查是否为管理员
     * @return 是否为管理员
     */
    public boolean isAdmin() {
        SessionManager sessionManager = SessionManager.getInstance(context);
        UserInfo currentUser = sessionManager.getCurrentUser();
        
        if (currentUser == null) {
            return false;
        }
        
        return currentUser.isAdmin();
    }

    /**
     * 检查是否为普通用户
     * @return 是否为普通用户
     */
    public boolean isRegularUser() {
        SessionManager sessionManager = SessionManager.getInstance(context);
        UserInfo currentUser = sessionManager.getCurrentUser();
        
        if (currentUser == null) {
            return false;
        }
        
        return currentUser.isRegularUser();
    }

    /**
     * 获取权限描述信息
     * @param permission 权限标识
     * @return 权限描述
     */
    public String getPermissionDescription(String permission) {
        return Permissions.getDescription(permission);
    }

    /**
     * 获取权限显示名称
     * @param permission 权限标识
     * @return 权限显示名称
     */
    public String getPermissionDisplayName(String permission) {
        return Permissions.getDisplayName(permission);
    }

    /**
     * 获取所有可用权限
     * @return 所有权限数组
     */
    public String[] getAllAvailablePermissions() {
        return Permissions.getAllPermissions();
    }

    /**
     * 验证用户是否有权限执行特定操作
     * @param operation 操作类型
     * @return 是否有权限
     */
    public boolean canPerformOperation(String operation) {
        String permission = Permissions.getPermissionForOperation(operation);
        if (permission == null) {
            return false;
        }
        return hasPermission(permission);
    }

    /**
     * 缓存用户权限信息
     * @param userInfo 用户信息
     */
    public void cacheUserPermissions(UserInfo userInfo) {
        if (userInfo != null && userInfo.isValid()) {
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString("cached_user_id", userInfo.getUserId());
            editor.putString("cached_username", userInfo.getUsername());
            editor.putString("cached_user_role", userInfo.getRole().name());
            editor.putLong("cache_time", System.currentTimeMillis());
            editor.apply();
            
            Log.d(TAG, "缓存用户权限: " + userInfo.getUsername() + " - " + userInfo.getRole().getDisplayName());
        }
    }

    /**
     * 清除缓存的权限信息
     */
    public void clearCachedPermissions() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove("cached_user_id");
        editor.remove("cached_username");
        editor.remove("cached_user_role");
        editor.remove("cache_time");
        editor.apply();
        
        Log.d(TAG, "清除缓存的权限信息");
    }

    /**
     * 权限变更监听器接口
     */
    public interface PermissionChangeListener {
        void onPermissionChanged();
    }
}