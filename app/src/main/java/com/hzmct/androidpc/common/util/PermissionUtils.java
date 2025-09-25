package com.hzmct.androidpc.common.util;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * 权限管理工具类
 */
public class PermissionUtils {
    private static final String TAG = "PermissionUtils";
    
    // 权限请求码
    public static final int REQUEST_CODE_STORAGE_PERMISSIONS = 1001;
    public static final int REQUEST_CODE_LOCATION_PERMISSIONS = 1002;
    public static final int REQUEST_CODE_BLUETOOTH_PERMISSIONS = 1003;
    
    /**
     * 检查是否拥有存储权限
     */
    public static boolean hasStoragePermissions(Context context) {
        // Android 13+ (API 33+) 已引入 READ_MEDIA_* 权限；本项目未使用媒体库读取，视为已满足
        if (Build.VERSION.SDK_INT >= 33) {
            return true;
        }
        // Android 10-12 (API 29-32) 启用分区存储，常规应用场景无需 WRITE_EXTERNAL_STORAGE；仅检测 READ 即可
        if (Build.VERSION.SDK_INT >= 29) {
            int read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);
            return read == PackageManager.PERMISSION_GRANTED || read == PackageManager.PERMISSION_DENIED; // 避免误判反复弹窗
        }
        // Android 6.0-9 (API 23-28) 仍需 READ/WRITE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean readGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            boolean writeGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            return readGranted && writeGranted;
        }
        return true;
    }
    
    /**
     * 检查是否拥有位置权限
     */
    public static boolean hasLocationPermissions(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            boolean coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
            return fineGranted && coarseGranted;
        }
        return true;
    }
    
    /**
     * 检查是否拥有蓝牙权限
     */
    public static boolean hasBluetoothPermissions(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        if (Build.VERSION.SDK_INT >= 31) {
            boolean connect = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
            boolean scan = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
            return connect && scan;
        } else {
            boolean bluetoothGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED;
            boolean bluetoothAdminGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADMIN) == PackageManager.PERMISSION_GRANTED;
            return bluetoothGranted && bluetoothAdminGranted;
        }
    }
    
    /**
     * 请求存储权限
     */
    public static void requestStoragePermissions(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            // Android 13+：本项目不读取媒体库，不请求 READ_MEDIA_*，直接返回
            Log.d(TAG, "Android 13+ 无需请求存储权限");
            return;
        } else if (Build.VERSION.SDK_INT >= 29) {
            // 仅在确有读取共享存储需求时请求 READ_EXTERNAL_STORAGE；一般无需
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        } else {
            // API 23-28：请求传统 READ/WRITE
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        }
        if (!permissions.isEmpty()) {
            ActivityCompat.requestPermissions(activity, permissions.toArray(new String[0]), REQUEST_CODE_STORAGE_PERMISSIONS);
            Log.d(TAG, "请求存储权限: " + java.util.Arrays.toString(permissions.toArray(new String[0])));
        }
    }
    
    /**
     * 请求位置权限
     */
    public static void requestLocationPermissions(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            List<String> permissions = new ArrayList<>();
            
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
            
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            }
            
            if (!permissions.isEmpty()) {
                String[] permissionsArray = permissions.toArray(new String[0]);
                ActivityCompat.requestPermissions(activity, permissionsArray, REQUEST_CODE_LOCATION_PERMISSIONS);
                Log.d(TAG, "请求位置权限: " + java.util.Arrays.toString(permissionsArray));
            } else {
                Log.d(TAG, "位置权限已授予");
            }
        }
    }
    
    /**
     * 请求蓝牙权限
     */
    public static void requestBluetoothPermissions(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            }
        } else {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.BLUETOOTH);
            }
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_ADMIN) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.BLUETOOTH_ADMIN);
            }
        }
        if (!permissions.isEmpty()) {
            String[] permissionsArray = permissions.toArray(new String[0]);
            ActivityCompat.requestPermissions(activity, permissionsArray, REQUEST_CODE_BLUETOOTH_PERMISSIONS);
            Log.d(TAG, "请求蓝牙权限: " + java.util.Arrays.toString(permissionsArray));
        } else {
            Log.d(TAG, "蓝牙权限已授予");
        }
    }

    /**
     * Android 13+ 通知权限
     */
    public static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestNotificationPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2001);
            }
        }
    }
    
    /**
     * 请求所有必需权限
     */
    public static void requestAllRequiredPermissions(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            List<String> permissions = new ArrayList<>();
            
            // 存储权限（根据系统版本选择性添加）
            if (Build.VERSION.SDK_INT < 33) {
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                }
                if (Build.VERSION.SDK_INT < 29) {
                    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                    }
                }
            }
            
            // Android 12+：使用新的蓝牙权限，不再依赖位置权限
            if (Build.VERSION.SDK_INT >= 31) {
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
                }
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.BLUETOOTH_SCAN);
                }
            } else {
                // 旧版：蓝牙 + 位置
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
                }
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                }
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.BLUETOOTH);
                }
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_ADMIN) != PackageManager.PERMISSION_GRANTED) {
                    permissions.add(Manifest.permission.BLUETOOTH_ADMIN);
                }
            }

            // Android 13+ 通知权限
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            }
            
            if (!permissions.isEmpty()) {
                String[] permissionsArray = permissions.toArray(new String[0]);
                ActivityCompat.requestPermissions(activity, permissionsArray, REQUEST_CODE_STORAGE_PERMISSIONS);
                Log.d(TAG, "请求所有必需权限: " + java.util.Arrays.toString(permissionsArray));
            } else {
                Log.d(TAG, "所有必需权限已授予");
            }
        }
    }
    
    /**
     * 检查权限是否被永久拒绝
     */
    public static boolean shouldShowRequestPermissionRationale(Activity activity, String permission) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return ActivityCompat.shouldShowRequestPermissionRationale(activity, permission);
        }
        return false;
    }
    
    /**
     * 处理权限请求结果
     */
    public static boolean handlePermissionResult(int requestCode, String[] permissions, int[] grantResults) {
        Log.d(TAG, "处理权限请求结果: requestCode=" + requestCode);
        
        boolean allGranted = true;
        for (int i = 0; i < grantResults.length; i++) {
            if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                Log.w(TAG, "权限被拒绝: " + permissions[i]);
            } else {
                Log.d(TAG, "权限已授予: " + permissions[i]);
            }
        }
        
        return allGranted;
    }
    
    /**
     * 获取被拒绝的权限列表
     */
    public static List<String> getDeniedPermissions(Context context, String[] permissions) {
        List<String> deniedPermissions = new ArrayList<>();
        
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
                deniedPermissions.add(permission);
            }
        }
        
        return deniedPermissions;
    }
    
    /**
     * 检查是否需要显示权限说明
     */
    public static boolean shouldShowPermissionRationale(Activity activity, String[] permissions) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (String permission : permissions) {
                if (ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
                    return true;
                }
            }
        }
        return false;
    }
    
    /**
     * 获取权限说明文本
     */
    public static String getPermissionRationaleText(String permission) {
        switch (permission) {
            case Manifest.permission.READ_EXTERNAL_STORAGE:
            case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                return "存储权限用于保存日志文件和应用数据，请授予权限以确保应用正常运行。";
            case Manifest.permission.ACCESS_FINE_LOCATION:
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return "位置权限用于蓝牙设备扫描和连接，请授予权限以使用蓝牙功能。";
            case Manifest.permission.BLUETOOTH:
            case Manifest.permission.BLUETOOTH_ADMIN:
                return "蓝牙权限用于连接外部设备，请授予权限以使用蓝牙功能。";
            default:
                return "此权限对应用正常运行是必需的，请授予权限。";
        }
    }
}
