# TC-stability-hardening

## 概述/范围
- 覆盖 MQTT ClientId、NFC 线程释放、BootReceiver 安全、Manifest 权限、网络健康检查。

## 用例1：MQTT ClientId 自动连接
- 前置：首次安装/清数据；未在 UI 设置 ClientId。
- 步骤：启动应用，进入 MQTT 页面或后台自动连接。
- 期望：不出现“Invalid Client ID”日志；连接成功并可订阅；断网恢复后自动重订阅。

## 用例2：NFC 接收开关无泄漏
- 前置：设备存在 `/dev/ttyS8` 或模拟环境；
- 步骤：循环执行 20 次 open()/close()；
- 期望：线程数不线性增长；无未关闭线程日志；再次 open 能正常收包。

## 用例3：BootReceiver 外部广播不可触发
- 前置：安装一个第三方测试 App。
- 步骤：第三方发送 `com.hzmct.androidpc.action.START_RFID_MONITOR/START_SMARTLOCK_GATEWAY` 广播。
- 期望：接收器不响应（仅 BOOT_COMPLETED 生效）；日志无服务启动记录。

## 用例4：Manifest 权限收敛
- 步骤：Android 13+ 设备安装运行。
- 期望：不会请求 READ_EXTERNAL_STORAGE；日志文件仍写入应用专属目录。

## 用例5：网络“测试连接”真实校验
- 前置：配置一个不可达 URL。
- 步骤：点击“测试连接”。
- 期望：按钮恢复，Toast/文本提示失败与错误原因；可达 URL 时提示成功与耗时。

## 执行记录
- 2025-09-25：待执行（实现完成后补充）。

