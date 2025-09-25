# ISSUE-20250925-app-startup-crash

## 现象与上下文
- 设备上安装 APK 后，点击图标即闪退，无法进入应用界面。
- 本地复现环境：已连接设备 `172.16.103.178:44871 (F2)`，包名 `com.hzmct.androidpc`。

## 采集方法与命令
```
adb -s 172.16.103.178:44871 logcat -c
adb -s 172.16.103.178:44871 shell am force-stop com.hzmct.androidpc
adb -s 172.16.103.178:44871 shell am start -n com.hzmct.androidpc/.login.SplashLoginActivity
sleep 10
adb -s 172.16.103.178:44871 logcat -v time -d | tail -n 5000 > /tmp/app_log2.txt
```

## 关键日志（节选）
```
W/AndroidPCApplication: Start SmartLockGatewayService failed
W/AndroidPCApplication: android.app.ForegroundServiceStartNotAllowedException: startForegroundService() not allowed ...
W/AndroidPCApplication: ... service com.hzmct.androidpc/.smartlock.service.SmartLockGatewayService
W/AndroidPCApplication: android.app.ForegroundServiceStartNotAllowedException: startForegroundService() not allowed ...
W/AndroidPCApplication: ... service com.hzmct.androidpc/.rfid.service.RfidMonitorService
```
- 未捕获到 `AndroidRuntime FATAL EXCEPTION`；当前连接设备上应用可进入 `LoginActivity`，未复现闪退。

## 初步结论
- 在 `Application.onCreate()` 里直接启动前台服务（FGS）在 Android 12+ 上受限：系统可能判定为“后台启动前台服务”，抛出 `ForegroundServiceStartNotAllowedException`。不同 ROM/版本的处置策略差异较大：
  - 有的仅报错但不中断（当前测试机表现）；
  - 有的会直接终止进程，用户观感为“点开即闪退”。
- 见清单与代码：
  - Manifest: `app/src/main/AndroidManifest.xml` 中 `SmartLockGatewayService` 与 `RfidMonitorService` 带 `foregroundServiceType`，但仍在 `Application` 启动。
  - 入口：`app/src/main/java/com/hzmct/androidpc/common/AndroidPCApplication.java` 第 48–82 行附近同时启动两项 FGS。

## 可能的次要诱因（需要一起修正）
- 目标 SDK 34，仍使用老版蓝牙权限（`BLUETOOTH/BLUETOOTH_ADMIN`）。Android 12+ 改为运行时权限 `BLUETOOTH_CONNECT/BLUETOOTH_SCAN/...`，若早期路径访问蓝牙 API，可能触发 `SecurityException`，在设了全局未捕获处理器的情况下会 `System.exit(1)`，表现为闪退。
  - 相关代码：`app/src/main/java/com/hzmct/androidpc/common/util/PermissionUtils.java` 仅检查老权限。

## 修复建议（优先级从高到低）
1) 延迟启动前台服务（关键）
- 不要在 `Application.onCreate()` 启动 FGS。
- 方案 A（推荐）：在首个可见界面的生命周期（如 `SplashLoginActivity.onStart()` 或 `LoginActivity.onStart()`）触发启动逻辑，且仅在必要时启动；确保 Service 在 5s 内调用 `startForeground()`。
- 方案 B：使用 `ProcessLifecycleOwner.get().getLifecycle()` 观察 App 转入前台后再启动。

2) 适配 Android 12+ 蓝牙权限
- Manifest 增加：
  - `android.permission.BLUETOOTH_CONNECT`
  - `android.permission.BLUETOOTH_SCAN`（视是否扫描）、必要时 `android.permission.BLUETOOTH_ADVERTISE`
  - 同时为旧权限（`BLUETOOTH/BLUETOOTH_ADMIN`）加 `android:maxSdkVersion="30"`。
- `PermissionUtils` 按 API ≥ 31 时检查并请求上述新权限；扫描时如不需要位置信息，可给 `BLUETOOTH_SCAN` 增加 `usesPermissionFlags="neverForLocation"`。

3) 验证串口/本地库 ABI（次要）
- `libs/serialport.aar` 与目标设备 CPU 架构一致；避免 `UnsatisfiedLinkError`。

## 风险与影响面
- 服务启动时序调整：与依赖服务的功能（RFID、网关心跳）耦合，需要确保 UI 可见后再启动不影响业务流程；必要时在 UI 层给出“服务未就绪”的提示。
- 权限弹窗：首次进入 UI 可能出现蓝牙/通知权限弹窗，需要梳理引导与兜底文案。

## 验证方案
- 设备：至少在 Android 12、13、14 机型各一台验证。
- 断言：
  1. 启动应用，无 `ForegroundServiceStartNotAllowedException` 日志；
  2. 首屏可达且无闪退；
  3. 服务在 UI 可见后成功前台化并常驻；
  4. 若使用蓝牙功能，首次授权流程正常，不触发 `SecurityException`。

## 附：参考点位（便于改动）
- Application 启动服务位置：`app/src/main/java/com/hzmct/androidpc/common/AndroidPCApplication.java:50` 起。
- 首屏入口：`app/src/main/java/com/hzmct/androidpc/login/SplashLoginActivity.java`。
- 权限工具：`app/src/main/java/com/hzmct/androidpc/common/util/PermissionUtils.java`。

