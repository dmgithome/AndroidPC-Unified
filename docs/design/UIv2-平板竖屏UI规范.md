# UIv2 平板竖屏 UI 统一规范（AndroidPC）

> 版本：v1.0（2025-09-25） 适用范围：本项目所有 Activity/Fragment 与布局资源（以竖屏平板 7–11 英寸为主）。

## 1. 设计基线（Design Tokens）
- 色板（已存在 values/colors.xml 中的 uiv2_*）
  - 主色：`uiv2_primary #2563EB` / 容器：`uiv2_primaryContainer` / 对比文本：`uiv2_onPrimary`
  - 表面/背景：`uiv2_surface #FFFFFF`，`uiv2_background #F7F8FA`；正文：`uiv2_onSurface #1F2937`；轮廓：`uiv2_outline #E5E7EB`
  - 语义：成功 `#10B981` 警告 `#F59E0B` 错误 `#DC2626`
- 排印（values/styles.xml 已映射）
  - TitleLarge 24sp；TitleMedium 20sp；BodyLarge 16sp；BodyMedium/LabelLarge 14sp；标题加粗；行距 +4sp。
- 尺寸与间距（values/dimens.xml 已存在）
  - 基线网格 8dp；推荐间距：8/16/24/32dp（`uiv2_spacing_*`）。
  - 触控最小目标 48dp（`uiv2_touch_48`）；常用控件高 56dp（`uiv2_control_56`）。
  - 圆角：12dp 主、8dp 次（`uiv2_corner_*`）；卡片阴影 2dp。
- 图标：24/32/48dp 三档（`uiv2_icon_*`）。

## 2. 栅格与版式（竖屏）
- 页面边距：左右 24dp，顶部 24dp（避开 AppBar），底部 24dp（避开 BottomNav）。
- 列数：
  - 小于 720dp：单列卡片/表单（满宽-边距）。
  - 大于等于 720dp：两列卡片，最小卡片宽 320dp，列间距 24dp。
- 组块节奏：标题（TitleMedium）→ 说明（Body）→ 内容 → 操作区；组块间距 24dp、组内 8–16dp。

## 3. 主题与样式
- 全局主题：`Theme.AndroidPC.UIv2`（Material3 DayNight NoActionBar）。
- 局部覆盖：旧页面逐步用 `ThemeOverlay.AndroidPC.UIv2` 包裹根布局，再切换到全局主题。
- 组件样式（仅列关键项）：
  - AppBar/Toolbar：`Widget.AndroidPCV2.Toolbar`（高度 64dp，标题 TitleMedium）。
  - 按钮：主按钮 `Widget.AndroidPCV2.Button.Primary`；弱化 `Widget.AndroidPCV2.Button.Tonal`；（如需 Outlined 可新增）。
  - 输入：`Widget.AndroidPCV2.TextInputLayout.Filled`（圆角 8dp，描边 `uiv2_outline`）。
  - 卡片：`Widget.AndroidPCV2.Card.Elevated`（圆角 12dp，1dp 轮廓，2dp 投影）。
  - 列表分隔：`@drawable/divider_inset_1dp`，与首列留白对齐（常用 72dp）。
  - BottomNavigation：使用 `Widget.AndroidPC.BottomNavigationView`，色值 `@color/bottom_nav_color`。

## 4. 列表/“表格”规范
- 行高：常规 72dp；主信息 Body14，副信息次级文本色。
- 多字段时用 RecyclerView Grid（≥720dp 两列），分隔线 1dp；行内操作最多 2 个、间距 8dp、右对齐。
- 空/加载/错误：统一空态（图标+标题+说明+主操作），加载骨架或进度条优先线性指示器。

## 5. 交互与动效
- Ripple：遵循 Material 波纹（主色系），不改变布局。
- 动效：页面切换 200–300ms；微交互 120–180ms；使用标准减速/加速-减速曲线。
- 通知：短反馈优先 Snackbar（2–3 秒），危险操作用确认弹窗。

## 6. 可达性与国际化
- 对比度：正文与背景 ≥ 4.5:1；禁用态仍可辨识。
- 字号：支持系统缩放 ≤ 1.3x 不截断关键信息。
- 触达：点击区域 ≥ 48dp；重要控件设置 `contentDescription`。
- 文案：所有文本转移到 `strings.xml`，布局内禁止硬编码。

## 7. 资源与命名
- 禁止在布局直接写 `#XXXXXX`、`12sp/16dp` 等硬编码；统一引用 `uiv2_*`、`dimen`、`string`。
- 样式命名：组件 `Widget.AndroidPCV2.*`；排印 `TextAppearance.AndroidPCV2.*`。
- 布局命名：`activity_*`、`fragment_*`、`item_*`；shape 与 ripple 仅放在 `drawable`。

## 8. 代码示例（Before → After）
- 输入框
```xml
<!-- Before -->
<com.google.android.material.textfield.TextInputLayout
    style="@style/Widget.MaterialComponents.TextInputLayout.OutlinedBox"/>
<!-- After -->
<com.google.android.material.textfield.TextInputLayout
    style="@style/Widget.AndroidPCV2.TextInputLayout.Filled"/>
```
- 按钮
```xml
<!-- Before -->
<Button style="@style/Widget.MaterialComponents.Button.OutlinedButton"/>
<!-- After -->
<com.google.android.material.button.MaterialButton
    style="@style/Widget.AndroidPCV2.Button.Tonal"/>
```
- AppBar 高度
```xml
<!-- Before -->
<androidx.appcompat.widget.Toolbar
    android:layout_height="?attr/actionBarSize"/>
<!-- After -->
<androidx.appcompat.widget.Toolbar
    android:layout_height="@dimen/uiv2_appbar_height_64"/>
```

## 9. 迁移策略
1) 新页面直接使用 `Theme.AndroidPC.UIv2` 与 UIv2 组件样式。
2) 旧页面先用 `ThemeOverlay.AndroidPC.UIv2` 包裹并替换控件；核对视觉后切主题。
3) 清理：移除布局中的硬编码颜色/尺寸/文本；补充空/错/载统一状态。

## 10. 验收自查清单
- [ ] Activity 主题均为 `Theme.AndroidPC.UIv2` 或根布局包裹 `ThemeOverlay.AndroidPC.UIv2`。
- [ ] 布局无硬编码 `#颜色/xxdp/xxsp`，全部改为 `@color/@dimen`/`@string`。
- [ ] 所有 `<Button>` 已改为 `MaterialButton` 且应用 `Widget.AndroidPCV2.Button.*`。
- [ ] 输入框统一 `Widget.AndroidPCV2.TextInputLayout.Filled`（或项目内 UIv2 变体）。
- [ ] 列表行高与分隔线符合规范，空/错/载三种状态具备。
- [ ] 可达性（48dp 点击、对比度、字号缩放）通过手工检查。

---
本文档与 `docs/ui-v2-migration.md` 互补：本文件为视觉/交互规范，后者强调工程化迁移步骤。
