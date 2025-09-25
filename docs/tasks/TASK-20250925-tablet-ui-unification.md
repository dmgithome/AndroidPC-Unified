# TASK-20250925-tablet-ui-unification

背景/目标
- 背景：平板设备（sw600dp）上字体与交互存在不一致与可读性不足的问题。
- 目标：
  - 统一使用 UIv2（Material3）文本排印与组件样式；
  - 增强可读性（平板字号提升 +2sp）、控件触达高度一致（≥64dp）；
  - 减少键盘输入（数字/IP 字段键盘类型、清除按钮等）。

范围/非目标
- 范围：登录页、RFID 设置页的最小改造；输出方法论，后续批量跟进。
- 非目标：一次性全局替换所有页面；复杂表单/日期选择器功能扩展暂不纳入本次。

验收标准（G/W/T）
- Given 平板（sw600dp），When 打开登录与 RFID 设置页面，Then：
  - 字体：标题 ≥22sp、正文 ≥16sp（实际平板 +2sp）；
  - 触达：按钮/输入框最小高度 ≥64dp；工具栏高度 ≥72dp；
  - 输入：用户名支持一键清除；端口/天线/GPO 字段为数字键盘；IP 字段支持小数点；
  - 风格：输入框采用 UIv2 TextInputLayout；开关使用 MaterialSwitch；按钮为 UIv2 Button。

风险与回退
- 风险：局部样式冲突或高度变更影响布局。
- 回退：使用 ckpt 标签回滚到改动前版本；单文件变更可逐个 revert。

影响面（接口/配置/数据/日志/性能/安全）
- 纯 UI 层调整，无接口/数据结构变更；性能影响可忽略；安全性不变。

执行记录
- 2025-09-25 22:10 CP7：
  - 智能锁控制：全量将原生 Switch 替换为 MaterialSwitch（风格/反馈统一）。
  - 离线日志：3 处 Switch → MaterialSwitch；数字输入 EditText 统一 minHeight=64dp。
  - 用户管理：搜索框最小高度 64dp，禁用输入法建议，减少误触。
  - 用户编辑对话框：姓名、人脸/指纹/卡片 HEX 字段限制输入字符集、统一最小高度与 IME 链路。
  - 见标签 ckpt-20250925.07。
- 2025-09-25 22:30 CP8：
  - MQTT 配置/订阅：所有 EditText 改为 TextInputLayout(Filled) + endIcon（清除、密码切换），减少输入与误输。
  - 见标签 ckpt-20250925.08。
 - 2025-09-25 22:45 CP9：
  - 智能锁控制：清空授权类型改为 ExposedDropdown（card/password/finger），避免手输；
  - 时间选择：替换为 MaterialDatePicker + MaterialTimePicker，统一 24h，避免错误时间格式；
  - 见标签 ckpt-20250925.09。
 - 2025-09-25 23:00 CP11：
  - 全局弹窗统一：Scanner(设备信息/用户权限)与 SmartLock(指纹ID选择)改为 MaterialAlertDialogBuilder；
  - 权限引导对话框统一为 Material 风格（PermissionGuide）；
  - 用户编辑对话框输入已在 CP10 统一为 TextInputLayout。
- 2025-09-25 21:50 CP6：
  - 登录页：应用 ThemeOverlay.AndroidPC.UIv2；TextInputLayout 切换 UIv2；用户名清除图标；按钮切换 UIv2。
  - RFID 设置：用 UIv2 TextInputLayout 包裹 5 个输入；设置数字/小数键盘与 imeOptions；原生 Switch → MaterialSwitch。
  - 见提交与标签 ckpt-20250925.06。

关联
- ISSUE：docs/investigations/ISSUE-20250925-tablet-ui-readability.md
- 用例：docs/testcases/TC-tablet-ui-readability.md
