# TASK-20250925-uiv2-standardization

## 背景/目标
- 背景：项目已引入 UIv2（Material3）主题与 tokens，但布局中存在旧样式与硬编码混用，导致视觉/交互不一致。
- 目标：完成“规范落库 + 待办清单”，并为后续逐步改造提供明确验收口径与自动化自检命令。

## 范围/非目标
- 范围：`app/src/main/res/layout/**` 及与之相关的 `values/*`（不改业务逻辑）。
- 非目标：功能需求变更、网络/数据层改动。

## 验收标准（Given/When/Then）
1. Given 扫描布局 When 检索硬编码文本 Then 0 处命中：
   - `rg -n --pcre2 'android:text="(?!@string/)' app/src/main/res/layout`
2. Given 扫描布局 When 检索原生 `<Button>` Then 0 处命中：
   - `rg -n '<Button\b' app/src/main/res/layout`
3. Given 扫描布局 When 检索旧样式 `Widget.MaterialComponents.*` Then 0 处命中：
   - `rg -n 'Widget.MaterialComponents' app/src/main/res/layout`
4. Given 扫描布局 When 检索硬编码颜色 Then 0 处命中：
   - `rg -n '#[0-9a-fA-F]{6,8}' app/src/main/res/layout`
5. Given 扫描布局 When 检索硬编码尺寸 Then 0 处命中（0dp 除外）：
   - `rg -n --pcre2 '\b(?!0\b)\d+(dp|sp)\b' app/src/main/res/layout`
6. Given Activity/Fragment 页面 When 检查主题 Then 主题为 `Theme.AndroidPC.UIv2` 或根布局包裹 `ThemeOverlay.AndroidPC.UIv2`。
7. Given 表单页面 When 检查输入框 Then 使用 `Widget.AndroidPCV2.TextInputLayout.Filled`（或项目定义 UIv2 变体）。

## 风险与回退
- 风险：批量替换可能造成局部排版变化；需逐屏核对。
- 回退：按改动批次打标签（ckpt），问题页面回滚到上一个检查点；必要时局部恢复旧样式。

## 影响面（接口/配置/数据/日志/性能/安全）
- 仅资源与布局，性能/安全/接口无直接影响。可能影响：深色模式适配与部分第三方控件的样式叠加。

## 执行记录
- 2025-09-25 19:10 CP0：落库《UIv2 平板竖屏 UI 统一规范》与当前扫描待办清单（见下）。
- 2025-09-25 19:35 CP1：完成两页（网络设置/扫码）初步改造：
  - 硬编码文本迁移至 strings.xml；
  - TextInputLayout 统一为 UIv2 Filled；
  - 网络设置页 `<Button>` → `MaterialButton` 并同步 Java 类型；
  - Toolbar 高度统一为 64dp；
  - 自检（两页）：文本/旧样式/原生 Button 均为 0 命中。
- 2025-09-25 20:05 CP2：完成“离线日志页”改造：
  - 文本全部资源化；`<Button>` → `MaterialButton`；
  - 统一间距：`8/12/16dp` → `uiv2_spacing_*`（4dp 场景用 `spacing_small`）；
  - 自检：文本/原生 Button 清零。
- 2025-09-25 20:20 CP3：完成“智能锁控制页”首轮改造：
  - 全量 `<Button>` → `MaterialButton`；
  - 清理硬编码颜色：`#DDDDDD/#F5F6F7/#EEF3FF/#333333` → `@color/uiv2_outline/uiv2_background/uiv2_primaryContainer/text_primary`；
  - 统一常用间距（8/12/16dp）至 `uiv2_spacing_*`；
  - 自检：页面内“硬编码文本/原生 Button/十六进制颜色”清零。
- 2025-09-25 20:45 CP4：批量治理 fragment_scanner、用户管理、MQTT Client ID 测试、异常记录/批次列表、对话框与首页导航卡片：
   - 全局原生 Button 清零；M2 TextInputLayout 清零；
   - 文案资源化覆盖上述页面；
   - MQTT 测试页视觉对齐 UIv2（容器底色/对比色）。
 - 2025-09-25 21:10 CP5：硬编码尺寸与 AppBar 统一：
   - AppBar 高度：activity_login -> @dimen/uiv2_appbar_height_64；main 页底部留白按 @dimen/bottom_nav_height；
   - 常用尺寸 tokens：uiv2_icon_20、uiv2_time_cell_60、uiv2_block_height_100、uiv2_dialog_list_height_300、uiv2_spinner_short_80、uiv2_nav_header_height_176；
   - 应用范围：fragment_home 状态点尺寸、nav_header_main 高度与内边距、item_scan_history 时间列宽、MQTT 统一页 spinner/列表高度、对话框列表高度、user_edit_dialog 多行输入高度。
- 2025-09-25 21:35 CP6：尺寸收敛收尾：
   - Splash 页 Logo/进度尺寸、间距 token 化；
   - 智能锁控制页：16dp/6dp/1dp 等统一为 uiv2_spacing_* / spacing_small / uiv2_stroke_1；minHeight 80/120dp → card_height_small/uiv2_block_height_120；
   - 列表/条目补充：item_list_two_line_uiv2、item_topic_message 等 12/8dp padding → tokens；
   - 全局再检：非零硬编码 dp/sp 清零（仅保留 0dp 权重布局）。
 - 2025-09-25 21:50 CP7：夜间模式适配：
   - 新增 `values-night/colors.xml`，覆盖基础与 UIv2 色板（背景/表面/对比/边框/语义色）；
   - 目标：在 Theme.DayNight 下，无需代码切换即可启用暗色；对比度满足 ≥ 4.5:1。

---

## 附：待办清单（初始扫描）
> 说明：以下为按类别聚合的“命中项统计 + 文件列表 + 示例行”。后续改造以文件为最小提交单元，改 1 屏 1 提交。

### A. 布局硬编码文本（需迁移到 strings.xml）
命中文件数：如下（计数 = 命中次数/文件）
```
app/src/main/res/layout/activity_abnormal_batch_detail.xml:7
app/src/main/res/layout/activity_abnormal_records.xml:4
app/src/main/res/layout/activity_login.xml:2
app/src/main/res/layout/activity_mqtt_client_id_test.xml:4
app/src/main/res/layout/activity_mqtt_client_unified.xml:9
app/src/main/res/layout/activity_network_settings.xml:6
app/src/main/res/layout/activity_offline_log.xml:29
app/src/main/res/layout/activity_permission.xml:2
app/src/main/res/layout/activity_rfid_settings.xml:15
app/src/main/res/layout/activity_scanner.xml:10
app/src/main/res/layout/activity_smart_lock_control.xml:6
app/src/main/res/layout/activity_splash_login.xml:1
app/src/main/res/layout/activity_user_management.xml:5
app/src/main/res/layout/dialog_topic_messages.xml:3
app/src/main/res/layout/fragment_home.xml:3
app/src/main/res/layout/fragment_offline_logs_nav.xml:2
app/src/main/res/layout/fragment_scanner.xml:8
app/src/main/res/layout/fragment_users_nav.xml:2
app/src/main/res/layout/include_bottom_actions_uiv2.xml:1
app/src/main/res/layout/item_abnormal_batch.xml:9
app/src/main/res/layout/item_abnormal_record.xml:4
app/src/main/res/layout/item_list_two_line_uiv2.xml:2
app/src/main/res/layout/item_scan_history.xml:3
app/src/main/res/layout/item_topic_message.xml:3
app/src/main/res/layout/item_user.xml:4
app/src/main/res/layout/nav_header_main.xml:2
```
示例（需改为 @string）：
- app/src/main/res/layout/activity_scanner.xml:13 `android:text="扫码器"`
- app/src/main/res/layout/activity_network_settings.xml:54 `android:text="API服务器配置"`

### B. 原生 Button 使用（需统一为 MaterialButton + UIv2 样式）
命中统计：
```
app/src/main/res/layout/activity_smart_lock_control.xml:26
app/src/main/res/layout/item_user.xml:7
app/src/main/res/layout/activity_rfid_settings.xml:6
…（其余见命令输出）
```
代表文件：
- app/src/main/res/layout/activity_network_settings.xml（3 处）
- app/src/main/res/layout/activity_offline_log.xml（2 处）
- app/src/main/res/layout/item_abnormal_batch.xml（3 处）
处理建议：逐文件替换为 `<com.google.android.material.button.MaterialButton … style="@style/Widget.AndroidPCV2.Button.*"/>`。

### C. 旧样式 Widget.MaterialComponents.*（改为 UIv2 样式）
- app/src/main/res/layout/activity_network_settings.xml（4 处）
- app/src/main/res/layout/fragment_scanner.xml（1 处）
- app/src/main/res/layout/activity_scanner.xml（1 处）
处理建议：TextInputLayout 改为 `Widget.AndroidPCV2.TextInputLayout.Filled`；Button 改 UIv2 按钮样式。

### D. 硬编码颜色（#XXXXXX → @color/uiv2_*）
- app/src/main/res/layout/activity_smart_lock_control.xml（8 处）
  - 示例：行 49 `android:background="#DDDDDD"`，行 838 `android:textColor="#333333"`

### E. 硬编码尺寸（xxdp/xxsp → @dimen）
- 代表文件与计数：
```
activity_smart_lock_control.xml:80
activity_offline_log.xml:31
item_scan_history.xml:7
fragment_home.xml:12
…（其余见命令输出）
```
处理建议：统一替换为 `uiv2_spacing_*`、`uiv2_corner_*`、`uiv2_body_*` 等；缺失时在 `dimens.xml` 新增。

### F. AppBar 高度不统一（建议 64dp）
- activity_main.xml / activity_network_settings.xml / activity_login.xml：将 `?attr/actionBarSize` 统一为 `@dimen/uiv2_appbar_height_64`。

---

## 下一步建议（执行顺序）
1) 先文本国际化（A），并跑构建排查遗漏；
2) 再按钮替换（B）与输入框样式（C），优先改少文件的页面；
3) 清理硬编码颜色/尺寸（D/E）；
4) 统一 AppBar 高度（F），核对各屏对齐；
5) 每屏改造完成即打本地检查点 `ckpt-20250925.N` 并记录到本任务卡“执行记录”。
