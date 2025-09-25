package com.hzmct.androidpc.common.model;

import java.util.Arrays;
import java.util.List;

/**
 * 用户角色枚举
 * 定义系统中支持的角色及其对应的权限
 * 简化为两种角色：管理员拥有所有权限，操作员拥有业务权限
 */
public enum UserRole {
    ADMIN("管理员", Arrays.asList(
        Permissions.SCANNER_USE,        // 扫码器使用
        Permissions.SCANNER_CONFIG,     // 扫码器配置
        Permissions.GPIO_CONTROL,      // GPIO控制
        Permissions.USER_MANAGE,        // 用户管理
        Permissions.SYSTEM_CONFIG,      // 系统配置
        Permissions.LOG_VIEW,           // 查看日志
        Permissions.DATA_EXPORT         // 数据导出
    )),
    
    OPERATOR("操作员", Arrays.asList(
        Permissions.SCANNER_USE,        // 扫码器使用
        Permissions.GPIO_CONTROL,      // GPIO控制
        Permissions.LOG_VIEW,           // 查看日志
        Permissions.DATA_EXPORT         // 数据导出
    ));

    private final String displayName;
    private final List<String> permissions;

    UserRole(String displayName, List<String> permissions) {
        this.displayName = displayName;
        this.permissions = permissions;
    }

    public String getDisplayName() {
        return displayName;
    }

    public List<String> getPermissions() {
        return permissions;
    }

    /**
     * 检查是否有指定权限
     * @param permission 权限标识
     * @return 是否有权限
     */
    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }

    /**
     * 检查是否为管理员角色
     * @return 是否为管理员
     */
    public boolean isAdmin() {
        return this == ADMIN;
    }

    /**
     * 检查是否为操作员角色
     * @return 是否为操作员
     */
    public boolean isOperator() {
        return this == OPERATOR;
    }

    /**
     * 检查是否为普通用户角色（非管理员）
     * @return 是否为普通用户
     */
    public boolean isRegularUser() {
        return this == OPERATOR;
    }

    /**
     * 根据角色字符串解析角色
     * @param roleString 角色字符串
     * @return 用户角色枚举
     */
    public static UserRole fromString(String roleString) {
        if (roleString == null || roleString.isEmpty()) {
            return OPERATOR;
        }
        
        String roleUpper = roleString.toUpperCase();
        if (roleUpper.contains("ADMIN") || roleUpper.contains("管理员")) {
            return ADMIN;
        } else {
            return OPERATOR;
        }
    }

    /**
     * 获取所有可用角色
     * @return 角色数组
     */
    public static UserRole[] getAllRoles() {
        return UserRole.values();
    }

    @Override
    public String toString() {
        return displayName;
    }
}