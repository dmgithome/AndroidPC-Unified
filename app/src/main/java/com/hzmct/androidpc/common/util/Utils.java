package com.hzmct.androidpc.common.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.preference.PreferenceManager;
import android.util.DisplayMetrics;
import android.util.Log;

import java.util.Locale;

/**
 * 应用工具类
 */
public class Utils {
    private static final String TAG = "Utils";
    private static Context mContext;

    /**
     * 初始化工具类
     */
    public static void init(Context context) {
        mContext = context.getApplicationContext();
    }

    /**
     * 获取Context
     */
    public static Context getContext() {
        if (mContext == null) {
            throw new IllegalStateException("Utils未初始化，请先调用init()方法");
        }
        return mContext;
    }

    /**
     * 获取SharedPreferences
     */
    public static SharedPreferences getSharedPreferences() {
        return PreferenceManager.getDefaultSharedPreferences(getContext());
    }

    /**
     * 获取字符串资源
     */
    public static String getString(int resId) {
        return getContext().getString(resId);
    }

    /**
     * 获取颜色资源
     */
    public static int getColor(int resId) {
        return getContext().getResources().getColor(resId);
    }

    /**
     * 获取 dimens 资源
     */
    public static float getDimen(int resId) {
        return getContext().getResources().getDimension(resId);
    }

    /**
     * 获取屏幕宽度
     */
    public static int getScreenWidth() {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return metrics.widthPixels;
    }

    /**
     * 获取屏幕高度
     */
    public static int getScreenHeight() {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return metrics.heightPixels;
    }

    /**
     * dp转px
     */
    public static int dp2px(float dp) {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return (int) (dp * metrics.density + 0.5f);
    }

    /**
     * px转dp
     */
    public static int px2dp(float px) {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return (int) (px / metrics.density + 0.5f);
    }

    /**
     * sp转px
     */
    public static int sp2px(float sp) {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return (int) (sp * metrics.scaledDensity + 0.5f);
    }

    /**
     * px转sp
     */
    public static int px2sp(float px) {
        DisplayMetrics metrics = getContext().getResources().getDisplayMetrics();
        return (int) (px / metrics.scaledDensity + 0.5f);
    }

    /**
     * 检查是否有权限
     */
    public static boolean hasPermission(String permission) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return getContext().checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /**
     * 获取应用版本名称
     */
    public static String getVersionName() {
        try {
            return getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "获取版本名称失败", e);
            return "1.0.0";
        }
    }

    /**
     * 获取应用版本号
     */
    public static int getVersionCode() {
        try {
            return getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "获取版本号失败", e);
            return 1;
        }
    }

    /**
     * 设置语言
     */
    public static void setLanguage(Locale locale) {
        Resources resources = getContext().getResources();
        Configuration config = resources.getConfiguration();
        DisplayMetrics metrics = resources.getDisplayMetrics();
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            config.setLocale(locale);
        } else {
            config.locale = locale;
        }
        
        resources.updateConfiguration(config, metrics);
    }

    /**
     * 获取当前语言
     */
    public static Locale getCurrentLanguage() {
        Configuration config = getContext().getResources().getConfiguration();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return config.getLocales().get(0);
        } else {
            return config.locale;
        }
    }

    /**
     * 判断是否为平板
     */
    public static boolean isTablet() {
        return (getContext().getResources().getConfiguration().screenLayout 
                & Configuration.SCREENLAYOUT_SIZE_MASK) 
                >= Configuration.SCREENLAYOUT_SIZE_LARGE;
    }

    /**
     * 判断是否为横屏
     */
    public static boolean isLandscape() {
        return getContext().getResources().getConfiguration().orientation 
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    /**
     * 判断是否为竖屏
     */
    public static boolean isPortrait() {
        return getContext().getResources().getConfiguration().orientation 
                == Configuration.ORIENTATION_PORTRAIT;
    }

    /**
     * 获取状态栏高度
     */
    public static int getStatusBarHeight() {
        int result = 0;
        int resourceId = getContext().getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getContext().getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    /**
     * 获取导航栏高度
     */
    public static int getNavigationBarHeight() {
        int result = 0;
        int resourceId = getContext().getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getContext().getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    /**
     * 安全的字符串转换
     */
    public static String safeToString(Object obj) {
        return obj != null ? obj.toString() : "";
    }

    /**
     * 安全的字符串转换，提供默认值
     */
    public static String safeToString(Object obj, String defaultValue) {
        return obj != null ? obj.toString() : defaultValue;
    }

    /**
     * 检查字符串是否为空或null
     */
    public static boolean isEmpty(String str) {
        return str == null || str.trim().length() == 0;
    }

    /**
     * 检查字符串是否不为空且不为null
     */
    public static boolean isNotEmpty(String str) {
        return !isEmpty(str);
    }
}