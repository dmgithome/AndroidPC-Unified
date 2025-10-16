package com.hzmct.androidpc.common.network;

import android.util.Log;

import java.io.IOException;

/**
 * 统一的错误码与异常到用户文案映射工具。
 */
public final class ErrorMapper {
    private static final String TAG = "ErrorMapper";
    private ErrorMapper() {}

    public static String mapHttp(int code, String message) {
        Log.w(TAG, "HTTP错误: " + code + " - " + message);
        switch (code) {
            case 400: return "请求参数错误，请检查输入信息";
            case 401: return "认证失败，请检查用户名和密码";
            case 403: return "访问被拒绝，权限不足";
            case 404: return "服务不存在，请联系系统管理员";
            case 408: return "请求超时，请稍后再试";
            case 429: return "请求过于频繁，请稍后再试";
            case 500: return "服务器内部错误，请稍后再试";
            case 502:
            case 503:
            case 504: return "服务器暂时不可用，请稍后再试";
            default: return "请求失败(" + code + ")，请检查网络连接";
        }
    }

    public static String mapNetwork(IOException e) {
        String m = e.getMessage();
        if (m == null) return "网络连接失败，请检查网络设置后重试";
        if (m.contains("timeout")) return "网络请求超时，请检查网络连接后重试";
        if (m.contains("Connection refused")) return "无法连接到服务器，请确认服务器地址正确";
        if (m.contains("Host is unresolved")) return "无法解析服务器地址，请检查网络配置";
        if (m.contains("Network is unreachable")) return "网络不可达，请检查网络连接";
        if (m.contains("SSLHandshakeException")) return "SSL连接失败，请检查服务器证书";
        if (m.contains("SocketException")) return "网络连接异常，请检查网络设置";
        return "网络连接失败，请检查网络设置后重试";
    }
}

