# ISSUE-20250925-build-stack-compat

目的：联网核验当前项目的 AGP/Gradle/Kotlin 版本组合是否兼容，并输出可选升级路径与回退说明；同时导出依赖树以检查潜在冲突。

## 当前版本
- Gradle Wrapper: 8.11.1（`gradle-wrapper.properties`）
- Android Gradle Plugin (AGP): 8.10.0（根 `build.gradle`）
- Kotlin 插件: 2.2.0（根 `build.gradle`）

## 结论（兼容性）
- 官方兼容表：
  - AGP 8.10.0 ↔ Gradle 8.11.1（最小/精确版本）：已满足。
  - Kotlin 2.2.x 需要 AGP ≥ 8.10（并要求 D8/R8 8.10.21+）：已满足。
- 因此：现状三者（Gradle 8.11.1 / AGP 8.10.0 / Kotlin 2.2.0）完全兼容，无需强制升级。

引用来源：
- Android 官方：Android Gradle plugin and release notes → Compatibility table（AGP 8.10 与 Gradle 8.11.1）
- Android 官方：AGP, D8, and R8 versions required for Kotlin versions（Kotlin 2.2 需 AGP 8.10 及 D8/R8 8.10.21）

## 可选升级路径（若需与最新 AS 同步）
- 方案 A（保持现状，建议）：AGP=8.10.0 / Gradle=8.11.1 / Kotlin=2.2.0（稳定、已验证）
- 方案 B（小幅升级）：AGP=8.11.0 / Gradle=8.12.0 / Kotlin=2.2.0
- 方案 C（跟随最新稳定）：AGP=8.12.0 / Gradle=8.13.0 / Kotlin=2.2.0
  - 注意：升级需本机安装对应 Gradle 发行包；若 Android Studio 版本较旧，优先与其匹配。

## 升级与回退脚本（命令式）
> 仅供需要时执行；建议在分支上操作并创建检查点。

- 升级到方案 C（AGP 8.12 + Gradle 8.13）
```bash
# 1) 更新 wrapper（Gradle -> 8.13）
./gradlew wrapper --gradle-version 8.13 --distribution-type all

# 2) 更新根 build.gradle 插件版本（修改为）
# plugins {
#   id 'com.android.application' version '8.12.0' apply false
#   id 'org.jetbrains.kotlin.android' version '2.2.0' apply false
# }

# 3) 验证：
./gradlew help
```

- 回退到现状（AGP 8.10 + Gradle 8.11.1）
```bash
# 1) wrapper 回退：
sed -i "s/gradle-8\.13-all.zip/gradle-8.11.1-all.zip/" gradle/wrapper/gradle-wrapper.properties

# 2) 根 build.gradle 插件版本改回：8.10.0 / 2.2.0
# 3) 验证：
./gradlew help
```

## 依赖树审计（导出）
- 产物：
  - `docs/deps/deps-releaseRuntimeClasspath.txt`
  - `docs/deps/deps-debugRuntimeClasspath.txt`
- 观察：
  - Kotlin 运行时以 2.2.0 为主，但存在 `kotlin-stdlib-jdk7/jdk8` 2.1.0 的传递依赖（由部分 AndroidX/协程链路带入）。该混用通常可工作，但如需严格对齐，可在 `dependencies` 增加 constraints 统一到 2.2.0。
  - `packagingOptions` 中包含 `io.netty.versions.properties` 等 pickFirst；当前依赖树未见 Netty/Jetty 相关工件，可考虑后续裁剪无用项以减少维护成本。

### 建议的 Kotlin 对齐方式（可选）
```gradle
dependencies {
  constraints {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.2.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.2.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.2.0")
  }
}
```

## 手工验证建议
1) `./gradlew :app:assembleDebug` 验证打包（需本机 Android SDK）；
2) 连接真机/模拟器，确认两个前台服务（RFID、SmartLock）启动与通知渠道可见；
3) 重点回归在线延时告警策略（`AlertSettings.offline_alert_delay_sec`）。

---
生成时间：2025-09-25 18:55\n