package com.hzmct.androidpc.common.model;

/**
 * 权限常量定义
 * 定义系统中所有可用的权限标识
 */
public class Permissions {
    
    // 扫码器权限
    public static final String SCANNER_USE = "scanner_use";                    // 使用扫码器
    public static final String SCANNER_CONFIG = "scanner_config";              // 配置扫码器
    
    // 硬件控制权限
    public static final String GPIO_CONTROL = "gpio_control";                  // GPIO控制
    
    // 系统管理权限
    public static final String USER_MANAGE = "user_manage";                    // 用户管理
    public static final String SYSTEM_CONFIG = "system_config";                // 系统配置
    public static final String LOG_VIEW = "log_view";                          // 查看日志
    public static final String DATA_EXPORT = "data_export";                    // 数据导出

    /**
     * 权限显示名称映射
     */
    public static String getDisplayName(String permission) {
        switch (permission) {
            case SCANNER_USE:
                return "使用扫码器";
            case SCANNER_CONFIG:
                return "配置扫码器";
            case GPIO_CONTROL:
                return "GPIO控制";
            case USER_MANAGE:
                return "用户管理";
            case SYSTEM_CONFIG:
                return "系统配置";
            case LOG_VIEW:
                return "查看日志";
            case DATA_EXPORT:
                return "数据导出";
            default:
                return "未知权限";
        }
    }

    /**
     * 获取权限描述信息
     * @param permission 权限标识
     * @return 权限描述
     */
    public static String getDescription(String permission) {
        switch (permission) {
            case SCANNER_USE:
                return "允许使用扫码器进行条码扫描";
            case SCANNER_CONFIG:
                return "允许配置扫码器参数和设置";
            case GPIO_CONTROL:
                return "允许控制GPIO硬件接口";
            case USER_MANAGE:
                return "允许管理系统用户和权限";
            case SYSTEM_CONFIG:
                return "允许修改系统配置和参数";
            case LOG_VIEW:
                return "允许查看系统运行日志";
            case DATA_EXPORT:
                return "允许导出系统数据";
            default:
                return "未知权限";
        }
    }

    /**
     * 检查权限是否有效
     * @param permission 权限标识
     * @return 是否有效
     */
    public static boolean isValidPermission(String permission) {
        return permission != null && !permission.isEmpty() && 
               (SCANNER_USE.equals(permission) ||
                SCANNER_CONFIG.equals(permission) ||
                GPIO_CONTROL.equals(permission) ||
                USER_MANAGE.equals(permission) ||
                SYSTEM_CONFIG.equals(permission) ||
                LOG_VIEW.equals(permission) ||
                DATA_EXPORT.equals(permission));
    }

    /**
     * 获取所有可用权限
     * @return 所有权限数组
     */
    public static String[] getAllPermissions() {
        return new String[]{
            SCANNER_USE,
            SCANNER_CONFIG,
            GPIO_CONTROL,
            USER_MANAGE,
            SYSTEM_CONFIG,
            LOG_VIEW,
            DATA_EXPORT
        };
    }

    /**
     * 获取权限分组
     * @return 权限分组映射
     */
    public static String[][] getPermissionGroups() {
        return new String[][]{
            {"扫码器权限", SCANNER_USE, SCANNER_CONFIG},
            {"硬件控制权限", GPIO_CONTROL},
            {"系统管理权限", USER_MANAGE, SYSTEM_CONFIG, LOG_VIEW, DATA_EXPORT}
        };
    }

    /**
     * 检查权限是否属于指定分组
     * @param permission 权限标识
     * @param groupName 分组名称
     * @return 是否属于该分组
     */
    public static boolean isInGroup(String permission, String groupName) {
        String[][] groups = getPermissionGroups();
        for (String[] group : groups) {
            if (group[0].equals(groupName)) {
                for (int i = 1; i < group.length; i++) {
                    if (group[i].equals(permission)) {
                        return true;
                    }
                }
                break;
            }
        }
        return false;
    }

    /**
     * 获取分组的所有权限
     * @param groupName 分组名称
     * @return 该分组的所有权限
     */
    public static String[] getGroupPermissions(String groupName) {
        String[][] groups = getPermissionGroups();
        for (String[] group : groups) {
            if (group[0].equals(groupName)) {
                String[] result = new String[group.length - 1];
                System.arraycopy(group, 1, result, 0, result.length);
                return result;
            }
        }
        return new String[0];
    }

    /**
     * 获取权限的默认角色
     * @param permission 权限标识
     * @return 默认需要的角色
     */
    public static UserRole getDefaultRequiredRole(String permission) {
        switch (permission) {
            case SCANNER_USE:
            case GPIO_CONTROL:
            case LOG_VIEW:
            case DATA_EXPORT:
                return UserRole.OPERATOR;
                
            case SCANNER_CONFIG:
            case USER_MANAGE:
            case SYSTEM_CONFIG:
                return UserRole.ADMIN;
                
            default:
                return UserRole.ADMIN;
        }
    }

    /**
     * 检查用户是否有权限执行特定操作
     * @param operation 操作类型
     * @return 对应的权限标识
     */
    public static String getPermissionForOperation(String operation) {
        switch (operation) {
            case "scan":
                return SCANNER_USE;
            case "scanner_config":
                return SCANNER_CONFIG;
            case "gpio_control":
                return GPIO_CONTROL;
            case "user_manage":
                return USER_MANAGE;
            case "system_config":
                return SYSTEM_CONFIG;
            case "log_view":
                return LOG_VIEW;
            case "data_export":
                return DATA_EXPORT;
            default:
                return null;
        }
    }
}