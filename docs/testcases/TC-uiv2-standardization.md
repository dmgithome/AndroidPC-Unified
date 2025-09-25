# TC-uiv2-standardization（UIv2 统一改造用例）

## 概述/范围
- 覆盖布局资源统一性、组件样式一致性、可达性与适配性。

## 用例列表
- 用例1：硬编码文本清零
  - 前置：编译通过
  - 步骤：执行 `rg -n --pcre2 'android:text="(?!@string/)' app/src/main/res/layout`
  - 期望：无输出
- 用例2：原生 Button 清零
  - 步骤：`rg -n '<Button\b' app/src/main/res/layout`
  - 期望：无输出
- 用例3：旧样式清零（M2）
  - 步骤：`rg -n 'Widget.MaterialComponents' app/src/main/res/layout`
  - 期望：无输出（保留 TextInputLayout 的 UIv2 变体除外）
- 用例4：硬编码颜色清零
  - 步骤：`rg -n '#[0-9a-fA-F]{6,8}' app/src/main/res/layout`
  - 期望：无输出
- 用例5：硬编码尺寸清零（0dp 除外）
  - 步骤：`rg -n --pcre2 '\b(?!0\b)\d+(dp|sp)\b' app/src/main/res/layout`
  - 期望：无输出
- 用例6：主题应用一致
  - 步骤：检查 AndroidManifest 中 Activity 主题或根布局 ThemeOverlay 包裹
  - 期望：全部为 `Theme.AndroidPC.UIv2`（或根布局 `ThemeOverlay.AndroidPC.UIv2`）
- 用例7：AppBar 高度统一
  - 步骤：检查 Toolbar 高度
  - 期望：均为 `@dimen/uiv2_appbar_height_64`
- 用例8：列表空/错/载三态
  - 前置：关闭/断网/空数据三种场景
  - 步骤：进入含列表页面
  - 期望：显示规范化的空态/错误态/加载骨架或进度条
- 用例9：可达性（触达与对比度）
  - 步骤：开启系统“显示大小/字体大小”至 1.3x；抽检主要页面
  - 期望：点击区≥48dp，无截断；文本与背景对比度 ≥ 4.5:1
- 用例10：横竖屏与 ≥720dp 自适应
  - 步骤：切换横竖屏，模拟 ≥720dp 宽度
  - 期望：布局稳定，无元素重叠，双列卡片在 ≥720dp 生效

## 执行记录
- 2025-09-25 19:10：创建用例集，待首轮改造后执行。
