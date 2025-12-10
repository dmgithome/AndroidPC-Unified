# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 构建命令

```bash
# 调试构建
./gradlew :app:assembleDebug

# 发布构建
./gradlew :app:assembleRelease

# 安装到设备
./gradlew :app:installDebug

# 运行单元测试
./gradlew :app:testDebugUnitTest

# 运行设备测试
./gradlew :app:connectedDebugAndroidTest

# 清理构建
./gradlew clean

# 查看依赖树
./gradlew :app:dependencies
```

## 项目架构

**技术栈**: Kotlin 2.2.0 + Java, Android SDK 34 (Min 28), Gradle 8.10

**架构模式**: MVVM + Repository
- `ViewModel` + `LiveData` 管理 UI 状态
- Repository 层封装数据访问 (LocalUserRepository, StatusRepository)
- 单例管理器: SessionManager, SimpleMqttClientManager, NFCLoginManager

**核心模块** (`app/src/main/java/com/hzmct/androidpc/`):
- `common/` - 网络、安全、会话管理
- `rfid/` - RFID 读卡器前台服务 (RfidMonitorService)
- `smartlock/` - 智能锁网关前台服务 (SmartLockGatewayService)
- `lock/` - MQTT 客户端管理
- `login/` - 登录流程 (支持 NFC)
- `settings/` - 网络、MQTT、RFID 配置

**前台服务**:
- `RfidMonitorService` - RFID 读卡器监控
- `SmartLockGatewayService` - 智能锁网关，MQTT 心跳和在线/离线告警

**网络通信**:
- OkHttp 4.12 + Retrofit 2.9 (REST API)
- Eclipse Paho MQTT 1.2.5 (IoT 消息)
- 集中式 HttpClientProvider 配置

## 重要配置

**构建变体**:
- Debug: `ENABLE_LOCAL_ADMIN=true` (测试用硬编码 admin/admin123)
- Release: `ENABLE_LOCAL_ADMIN=false`, 启用代码混淆和资源压缩

**安全存储**: EncryptedSharedPreferences 存储敏感数据 (MQTT 凭证、Token)

**网络安全**: Release 禁用明文流量，Debug 允许 HTTP

**本地库**: `app/libs/` 包含 RFID 读卡器 JAR (reader.jar, serialport.aar)

**APK 输出**:
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk`
