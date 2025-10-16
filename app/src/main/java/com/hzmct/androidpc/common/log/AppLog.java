package com.hzmct.androidpc.common.log;

import android.util.Log;

/**
 * 日志门面：统一输出与敏感信息脱敏。
 * - Debug：全部输出
 * - Release：过滤 debug 级别；同时对可能包含敏感信息的文本进行脱敏
 */
public final class AppLog {
    private AppLog() {}

    private static boolean isDebug() { return com.hzmct.androidpc.BuildConfig.DEBUG; }

    public static void d(String tag, String msg) {
        if (!isDebug()) return; Log.d(tag, redact(msg));
    }
    public static void d(String tag, String msg, Throwable tr) {
        if (!isDebug()) return; Log.d(tag, redact(msg), tr);
    }
    public static void i(String tag, String msg) {
        Log.i(tag, redact(msg));
    }
    public static void i(String tag, String msg, Throwable tr) {
        Log.i(tag, redact(msg), tr);
    }
    public static void w(String tag, String msg) {
        Log.w(tag, redact(msg));
    }
    public static void w(String tag, String msg, Throwable tr) {
        Log.w(tag, redact(msg), tr);
    }
    public static void e(String tag, String msg) {
        Log.e(tag, redact(msg));
    }
    public static void e(String tag, String msg, Throwable tr) {
        Log.e(tag, redact(msg), tr);
    }

    /** 文件日志（复用现有实现） */
    public static void file(String tag, String msg, Throwable tr) {
        try {
            com.hzmct.androidpc.common.util.LogUtils.file(tag, redact(msg), tr);
        } catch (Throwable ignore) {
            Log.e(tag, "file log failed", tr);
        }
    }

    /**
     * 对文本中常见敏感字段进行脱敏。
     */
    public static String redact(String body) {
        if (body == null) return null;
        try {
            String s = body;
            s = s.replaceAll("\"token\"\\s*:\\s*\"[^\"]*\"", "\"token\":\"****\"");
            s = s.replaceAll("\"sid\"\\s*:\\s*\"[^\"]*\"", "\"sid\":\"****\"");
            s = s.replaceAll("Authorization\\s*:\\s*Bearer\\s+[^\\\\\"]+", "Authorization: Bearer ****");
            s = s.replaceAll("Set-Cookie\\s*:\\s*[^;\\r\\n]+", "Set-Cookie: ****");
            return s;
        } catch (Throwable ignore) {
            return body;
        }
    }
}

