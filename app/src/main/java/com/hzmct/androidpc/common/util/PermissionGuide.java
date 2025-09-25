package com.hzmct.androidpc.common.util;

import android.Manifest;
import android.app.Activity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * 权限引导工具类
 * 提供友好的权限请求界面和引导
 */
public class PermissionGuide {
    private static final String TAG = "PermissionGuide";
    
    /**
     * 显示权限说明对话框
     */
    public static void showPermissionRationale(Activity activity, String[] permissions, 
            DialogInterface.OnClickListener onPositiveClick, 
            DialogInterface.OnClickListener onNegativeClick) {
        
        String message = buildPermissionRationaleMessage(activity, permissions);
        
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity);
        builder.setTitle("权限请求");
        builder.setMessage(message);
        builder.setPositiveButton("授予权限", onPositiveClick);
        builder.setNegativeButton("取消", onNegativeClick);
        builder.setCancelable(false);
        builder.show();
    }
    
    /**
     * 显示权限设置引导对话框
     */
    public static void showPermissionSettingsGuide(Activity activity, String permission, 
            DialogInterface.OnClickListener onPositiveClick) {
        
        String permissionName = getPermissionDisplayName(permission);
        
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity);
        builder.setTitle("权限被拒绝");
        builder.setMessage(permissionName + "权限被拒绝，请在设置中手动授予权限以使用相关功能。");
        builder.setPositiveButton("去设置", onPositiveClick);
        builder.setNegativeButton("取消", (dialog, which) -> {
            dialog.dismiss();
        });
        builder.setCancelable(false);
        builder.show();
    }
    
    /**
     * 打开应用设置页面
     */
    public static void openAppSettings(Activity activity) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            Uri uri = Uri.fromParts("package", activity.getPackageName(), null);
            intent.setData(uri);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "无法打开应用设置", e);
            // 备用方案：打开通用设置页面
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS);
                activity.startActivity(intent);
            } catch (Exception ex) {
                Log.e(TAG, "无法打开应用管理设置", ex);
            }
        }
    }
    
    /**
     * 构建权限说明消息
     */
    private static String buildPermissionRationaleMessage(Context context, String[] permissions) {
        StringBuilder message = new StringBuilder();
        message.append("应用需要以下权限才能正常运行：\n\n");
        
        for (String permission : permissions) {
            String description = getPermissionDescription(permission);
            if (!TextUtils.isEmpty(description)) {
                message.append("• ").append(description).append("\n");
            }
        }
        
        message.append("\n请点击\"授予权限\"继续。");
        return message.toString();
    }
    
    /**
     * 获取权限描述
     */
    private static String getPermissionDescription(String permission) {
        switch (permission) {
            case Manifest.permission.READ_EXTERNAL_STORAGE:
                return "读取存储：用于读取日志文件和应用数据";
            case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                return "写入存储：用于保存日志文件和应用数据";
            case Manifest.permission.ACCESS_FINE_LOCATION:
                return "精确位置：用于旧版蓝牙扫描（API≤30）";
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return "大致位置：用于旧版蓝牙扫描（API≤30）";
            case Manifest.permission.BLUETOOTH:
                return "蓝牙：旧版蓝牙权限（API≤30）";
            case Manifest.permission.BLUETOOTH_ADMIN:
                return "蓝牙管理：旧版蓝牙权限（API≤30）";
            case Manifest.permission.BLUETOOTH_CONNECT:
                return "蓝牙连接：用于连接配对设备（API≥31）";
            case Manifest.permission.BLUETOOTH_SCAN:
                return "蓝牙扫描：用于扫描邻近设备（API≥31）";
            case Manifest.permission.POST_NOTIFICATIONS:
                return "通知：用于显示前台服务常驻通知与业务通知（API≥33）";
            default:
                return "未知权限";
        }
    }
    
    /**
     * 获取权限显示名称
     */
    private static String getPermissionDisplayName(String permission) {
        switch (permission) {
            case Manifest.permission.READ_EXTERNAL_STORAGE:
            case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                return "存储";
            case Manifest.permission.ACCESS_FINE_LOCATION:
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return "位置";
            case Manifest.permission.BLUETOOTH:
            case Manifest.permission.BLUETOOTH_ADMIN:
            case Manifest.permission.BLUETOOTH_CONNECT:
            case Manifest.permission.BLUETOOTH_SCAN:
                return "蓝牙";
            case Manifest.permission.POST_NOTIFICATIONS:
                return "通知";
            default:
                return "未知权限";
        }
    }
    
    /**
     * 检查是否需要显示权限说明
     */
    public static boolean shouldShowPermissionRationale(Activity activity, String[] permissions) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        
        for (String permission : permissions) {
            if (ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * 检查权限是否被永久拒绝
     */
    public static boolean isPermissionPermanentlyDenied(Activity activity, String permission) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        
        return !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission) &&
               ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED;
    }
    
    /**
     * 智能请求权限
     */
    public static void requestPermissionsSmartly(Activity activity, String[] permissions, int requestCode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // Android 6.0以下不需要运行时权限
            return;
        }
        
        List<String> deniedPermissions = new ArrayList<>();
        List<String> permanentlyDeniedPermissions = new ArrayList<>();
        
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED) {
                if (isPermissionPermanentlyDenied(activity, permission)) {
                    permanentlyDeniedPermissions.add(permission);
                } else {
                    deniedPermissions.add(permission);
                }
            }
        }
        
        if (!deniedPermissions.isEmpty()) {
            // 有可请求的权限
            if (shouldShowPermissionRationale(activity, deniedPermissions.toArray(new String[0]))) {
                // 用户之前拒绝过，显示说明
                showPermissionRationale(activity, deniedPermissions.toArray(new String[0]), 
                    (dialog, which) -> {
                        ActivityCompat.requestPermissions(activity, deniedPermissions.toArray(new String[0]), requestCode);
                    },
                    (dialog, which) -> {
                        dialog.dismiss();
                        // 可以在这里处理用户取消的情况
                    });
            } else {
                // 直接请求权限
                ActivityCompat.requestPermissions(activity, deniedPermissions.toArray(new String[0]), requestCode);
            }
        }
        
        if (!permanentlyDeniedPermissions.isEmpty()) {
            // 有被永久拒绝的权限，显示设置引导
            String permission = permanentlyDeniedPermissions.get(0);
            showPermissionSettingsGuide(activity, permission, 
                (dialog, which) -> {
                    openAppSettings(activity);
                });
        }
    }
    
    /**
     * 显示存储权限引导
     */
    public static void showStoragePermissionGuide(Activity activity) {
        // 根据系统版本构造需要请求的权限
        List<String> list = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            // Android 13+ 本项目不读取媒体库，这里无需请求
        } else if (Build.VERSION.SDK_INT >= 29) {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        } else {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (list.isEmpty()) return;
        requestPermissionsSmartly(activity, list.toArray(new String[0]), PermissionUtils.REQUEST_CODE_STORAGE_PERMISSIONS);
    }
    
    /**
     * 显示位置权限引导
     */
    public static void showLocationPermissionGuide(Activity activity) {
        String[] permissions = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        };
        
        requestPermissionsSmartly(activity, permissions, PermissionUtils.REQUEST_CODE_LOCATION_PERMISSIONS);
    }
    
    /**
     * 显示蓝牙权限引导
     */
    public static void showBluetoothPermissionGuide(Activity activity) {
        List<String> list = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            list.add(Manifest.permission.BLUETOOTH_CONNECT);
            list.add(Manifest.permission.BLUETOOTH_SCAN);
        } else {
            list.add(Manifest.permission.BLUETOOTH);
            list.add(Manifest.permission.BLUETOOTH_ADMIN);
        }
        requestPermissionsSmartly(activity, list.toArray(new String[0]), PermissionUtils.REQUEST_CODE_BLUETOOTH_PERMISSIONS);
    }
}
