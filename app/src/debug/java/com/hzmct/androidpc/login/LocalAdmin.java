package com.hzmct.androidpc.login;

import com.hzmct.androidpc.common.model.UserInfo;
import com.hzmct.androidpc.common.model.UserRole;

/**
 * Debug 专用的本地管理员助手。
 * 说明：该类仅编译进 debug 变体，release 不包含，从而避免硬编码口令泄露。
 */
public final class LocalAdmin {
    private static final String U = "admin";   // 调试账号
    private static final String P = "admin123"; // 调试口令

    private LocalAdmin() {}

    /**
     * 校验是否匹配本地管理员调试口令。
     */
    public static boolean match(String username, String password) {
        return U.equals(username) && P.equals(password);
    }

    /**
     * 构造本地管理员用户对象（供 LoginActivity 反射调用）。
     */
    public static UserInfo createUser(String username) {
        UserInfo localAdmin = new UserInfo();
        localAdmin.setUserId("local_admin_001");
        localAdmin.setUsername(username);
        localAdmin.setRealName("系统管理员");
        localAdmin.setRole(UserRole.ADMIN);
        localAdmin.setDepartment("系统管理");
        localAdmin.setIsLocalAccount(true);
        return localAdmin;
    }
}

