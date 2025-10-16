# TASK-20250925-stability-hardening

- 背景/目标：
  - 修复稳定性与安全高优问题，确保 MQTT 连接、NFC 接收与自启动行为符合预期；清理 Manifest 与权限；完善网络健康检查。
- 范围/非目标：
  - 范围：MQTT ClientId 生成与校验、NFC 接收线程模型、BootReceiver 与 Manifest、NetworkSettings 测试连接逻辑、权限清理。
  - 非目标：UI 全量改版、业务接口改动、混淆与发布流程调整。
- 验收标准（G/W/T）：
  - Given 应用冷启动（未手动填写 ClientId），When 自动连接 MQTT，Then 连接成功且订阅恢复，无非法 ClientId 报错。
  - Given 多次启动/停止 NFCReader，When 重复 open/close，Then 线程数不增长且无泄漏（日志无残留线程）。
  - Given 第三方应用无法发送自定义广播，When 发送与 BootReceiver 相同自定义 Action，Then 接收器不响应（仅系统 BOOT_COMPLETED 生效）。
  - Given 设备运行 Android 13+，When 运行时，Then 不再请求 READ_EXTERNAL_STORAGE 且日志正常写入应用专属目录。
  - Given 网络设置页点击“测试连接”，When 目标服务不可达，Then 显示失败与错误信息；可达时显示成功与耗时。
- 风险与回退：
  - MQTT 兼容性：如个别 Broker 仍需 3.1.1 长 ClientId，保留自定义 ClientId 输入作为兜底。
  - 自启动：若业务确需内部广播触发，改用 `Context.registerReceiver()` 动态注册 Not Exported 接收器。
- 影响面：
  - 接口：无
  - 配置/权限：Manifest 权限与 receiver 配置
  - 日志：LogUtils/OnlineEventLogger 行为不变
  - 性能/安全：线程泄漏修复、安全面收敛

## 执行记录
- 2025-09-25 09:00 CP0：建立任务卡与当日日志。
- 2025-09-25 09:20 CP1：fix(mqtt) 生成仅字母数字 ClientId，消除连接前校验冲突。标签：ckpt-20250925.18
- 2025-09-25 09:35 CP2：fix(nfc) 线程池泄漏修复，close/stop 显式 shutdownNow。标签：ckpt-20250925.19
- 2025-09-25 09:50 CP3：fix(boot) 收敛 BootReceiver & 权限清理；删除残留 Manifest。标签：ckpt-20250925.20/21
- 2025-09-25 10:05 CP4：refactor 移除 Paho MqttCallback 未用导入，规避命名冲突。标签：ckpt-20250925.22
- 2025-09-25 10:20 CP5：feat(settings) OkHttp 健康检查并反馈耗时/状态。标签：ckpt-20250925.23

## 关联
- 测试用例：docs/testcases/TC-stability-hardening.md
