# ISSUE-20250925-tablet-ui-readability

现象与上下文
- 目标设备：平板（sw600dp）。要求字体显眼不至过小，触控目标需足够大；交互尽量减少输入、风格一致。
- 现状：工程已引入 UIv2（Material3）主题、尺寸与排印令牌，但部分页面仍沿用旧样式或直接使用原生控件（如 EditText、Switch），导致：
  - 文本字号不完全受 UIv2 控制（登录页 TextInputLayout 使用旧样式、RFID 设置页直接用 EditText）。
  - 输入框/按钮高度不一致，个别控件触达面积偏小（wrap_content）。
  - 数字/IP 等字段未限制键盘类型，需要较多手动输入与纠错。

成因假设
- 主题迁移进行中：UIv2 令牌就绪，但落地未覆盖到所有输入密集页面。
- 旧样式与新样式并存：局部仍引用 `Widget.AndroidPC.TextInputLayout` 与原生 `Switch`。

验证方案
- 搜索布局中 TextInputLayout、Button、Switch 的使用与样式引用，检查是否使用 UIv2；
- 检查 sw600dp 下的排印与尺寸令牌是否到位（字号 +2sp，控件高度 ≥ 64dp）。

影响面
- 登录与 RFID 设置为高频输入页面，体验问题影响首次上手与日常配置效率。

建议与风险
- 建议：先对上述两页做 UIv2 化最小改动（主题覆盖、TextInputLayout 包裹、MaterialSwitch），并限制输入类型，减少键盘输入。
- 风险：布局替换需要重新绑定 view id；本次保持 id 不变，仅替换父容器与样式，风险可控。

