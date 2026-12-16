##
## AndroidPC Unified - ProGuard/R8 规则（Release）
## 说明：在不改变现有依赖版本的前提下，尽量使用最小保留集合，避免因反射/组件注册导致的运行时问题。
##

# 保留应用四大组件（由 Manifest 引用通常会被自动保留，此处显式声明以提高可读性）
-keep class ** extends android.app.Application { *; }
-keep class ** extends android.app.Activity { *; }
-keep class ** extends android.app.Service { *; }
-keep class ** extends android.content.BroadcastReceiver { *; }
-keep class ** extends android.content.ContentProvider { *; }

# DataBinding/ViewBinding 常规保留（AGP 默认模板已包含，补充稳妥）
-keep class androidx.databinding.** { *; }
-keep class **BR { *; }

# OkHttp/Okio/Retrofit 基础（一般无需额外keep，此处仅限制性保留Logger原型，防止因优化内联影响）
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**

# Eclipse Paho MQTT 客户端（反射与回调接口）
-keep class org.eclipse.paho.** { *; }
-dontwarn org.eclipse.paho.**

# Gson（若使用反射反序列化，可按需为模型补充保留；当前项目主要使用 org.json，保持最小化）
-dontwarn com.google.gson.**

# 记录库（Blankj LogUtils）
-dontwarn com.blankj.utilcode.util.LogUtils

# 避免移除枚举及序列化必要方法
-keepclassmembers enum * { *; }
-keepclassmembers class * implements java.io.Serializable { *; }

# 保持注解
-keepattributes *Annotation*

# 保留生成的R类（通常无需，但便于阅读）
-keep class **.R$* { *; }

# The NFC JNI library resolves Device.path, Device.speed and the other
# serial-port fields by their exact Java names when the physical port opens.
-keep class android_serialport_api.** { *; }
