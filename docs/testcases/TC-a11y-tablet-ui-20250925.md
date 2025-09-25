# TC-a11y-tablet-ui-20250925（平板无障碍与可读性抽检）

范围
- 登录、RFID 设置、MQTT 配置、智能锁控制、用户管理、用户编辑对话框、扫码器弹窗。

检查项
- 触达尺寸：主要可点击控件（按钮/输入框/开关/列表项）≥64dp，AppBar ≥72dp。
- 文本可读性：标题≥22sp、正文≥16sp（平板 +2sp 令牌生效）。
- 输入最小化：数字/IP/HEX 键盘类型正确；清除/密码切换 endIcon 可用；时间/枚举使用选择器或下拉。
- 无障碍：
  - 图片 `contentDescription` 已设置；
  - 重要控件 `focusable` 可达、标签清晰（TextInputLayout 会以 hint 朗读）。
- 弹窗统一：对话框均为 MaterialAlertDialogBuilder；对话框内输入使用 TextInputLayout（如适用）。

执行记录（2025-09-25）
- 自动扫描
  - 未发现 `<Switch>` 残留（已统一为 MaterialSwitch）。
  - 带图标 ImageView 均设置了 `contentDescription`（抽样见文件：nav_header_main.xml、activity_login.xml、fragment_home.xml、item_list_two_line_uiv2.xml）。
- 手工抽检
  - 登录页：用户/密码为 TextInputLayout(Filled)，用户名清除、密码切换可用；按钮高度达标。
  - RFID 设置：5 项输入使用 TextInputLayout，IP 键盘含小数点；开关为 MaterialSwitch。
  - MQTT 配置：URL/用户名/密码/ClientId/Topic 全部采用 TextInputLayout + endIcon；IME 链路合理。
  - 智能锁：时间选择器为 MaterialDate/TimePicker；清空授权类型为下拉；常开/拒拷/推送等开关为 MaterialSwitch；动作输入仍保留自由文本（下一步可考虑下拉）。
  - 用户管理：搜索框高度达标；用户编辑对话框为 TextInputLayout；HEX 字段输入限制正确。
  - 扫码器：信息/权限弹窗为 Material 对话框，仅展示。

结论
- 验收通过（本批范围内）。后续建议将 SmartLock 的 `editAction` 改为下拉（open/close…）。
