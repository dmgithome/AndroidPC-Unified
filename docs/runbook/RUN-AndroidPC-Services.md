# RUN-AndroidPC-Services

目的：指导本地/现场验证两个前台服务（RFID 监听、智能锁网关守护）的运行状况、通知渠道、在线/告警策略与必要的 ADB 操作。

## 1. 构建与安装
```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 2. 前台服务
- RFID 监听服务：`com.hzmct.androidpc.rfid.service.RfidMonitorService`
- 网关守护服务：`com.hzmct.androidpc.smartlock.service.SmartLockGatewayService`

两者均在 `AndroidPCApplication` 启动时尝试 `startForegroundService`，或在开机后由 `BootReceiver` 启动。

### 手动启动（ADB）
```bash
adb shell am start-foreground-service -n com.hzmct.androidpc/.rfid.service.RfidMonitorService
adb shell am start-foreground-service -n com.hzmct.androidpc/.smartlock.service.SmartLockGatewayService
```

### 通知渠道
- RFID：channelId=`rfid_monitor`，标题“RFID 监控已启用”
- 网关：channelId=`smartlock_gateway`，标题“智能锁网关守护运行中”

## 3. 在线状态与告警
统一由 `OnlineEventLogger` 写入 `SharedPreferences(OnlineStatePrefs)`，同时在 `files/smartlock_logs/online_YYYYMMDD.log` 落日志。

- 受影响的组件：MQTT、Gateway、Lock、RFID
- 延时激活：由 `AlertSettings.offline_alert_delay_sec` 控制（默认 10s）
- 声音/横幅：受 `AlertSettings` 开关与音量控制

### 关键参数（AlertSettings）
- 网关离线阈值（ms）：`gw_offline_ms`（默认 60000）
- 锁查询间隔（分钟）：`lock_query_interval_min`（默认 10）
- 锁离线宽限（ms）：`lock_offline_grace_ms`（默认 10000）
- 统一离线报警延时（s）：`offline_alert_delay_sec`（默认 10）
- RFID 心跳轮询间隔（s）：`rfid_heartbeat_interval_sec`（默认 60）

## 4. 快速自检
1) 安装并启动 App，确保看到两个常驻通知；
2) 在设置页配置 MQTT（broker、clientId、auth）与 SmartLock 的 gatewayId/lockId；
3) 模拟 MQTT 心跳：向 `device/{gatewayId}` 发布 `{ "cmd":"heartbeat", "id":"1", "clientId":"{gw}" }`，检查服务是否发布 ACK 至 `smartHouse/{gw}`；
4) RFID 设备连通后读取 EPC，观察 GPO 脉冲与本地音效提示，检查 `docs/deps` 与日志文件；
5) 将设备断网/断开读写器，观察延时离线触发行为与日志记录；

## 5. 故障定位
- 订阅表：`SimpleMqttClientManager.getSubscriptions()`；自动重连后会重放本地订阅表。
- 状态广播：`SmartLockGatewayService.ACTION_STATUS_UPDATE`，附带 `gateway_online`/`lock_online` 与电量/门锁状态字段。
- RFID 启动时首页显示“检测中”。服务接通后立即查询读写器，收到应答或读卡上报后显示“在线”，首次连接失败或查询超时则显示“离线”。后续按心跳间隔复测，已在线设备的短暂中断按报警延时保留宽限期。
- “监控已停用”和“未配置读写器”不会触发 RFID 离线提醒。磁盘上的 `rfid_online` 记录上次确认的结果，首页和离线日志页显示本次监控的状态。

## 6. 注意
- 生产环境建议固定镜像与官方仓库优先级；
- 依赖冲突通过 `docs/deps/*` 定期导出复核；
- 若启用外设串口，确保打包内 `libserial_port.so` 已与目标架构匹配（strip 失败会保留原样）。

生成时间：2025-09-25
