UI v2 主题切换说明（仅样式，不改业务）

目标
- 统一间距/圆角/字号，采用 Material 3 外观；不改布局 ID 与业务逻辑。

包含内容
- 新色板与尺寸令牌：`uiv2_*`（独立命名，不影响现有）。
- 新主题：`Theme.AndroidPC.UIv2` 与 `ThemeOverlay.AndroidPC.UIv2`。
- 组件样式：`Widget.AndroidPCV2.*`（按钮/输入框/卡片/Toolbar）。
- inset 分割线：`@drawable/divider_inset_1dp`。

最小切换方式
1) Manifest 按页覆盖主题（推荐先从次要/测试页开始）：
   在目标 Activity 上设置 `android:theme="@style/Theme.AndroidPC.UIv2"`。

2) 布局级覆盖（无需改 Manifest）：
   在根布局外包一层，可使用主题覆盖：
   
   ```xml
   <androidx.appcompat.widget.LinearLayoutCompat
       android:layout_width="match_parent"
       android:layout_height="match_parent"
       android:theme="@style/ThemeOverlay.AndroidPC.UIv2">
       <!-- 原有内容 -->
   </androidx.appcompat.widget.LinearLayoutCompat>
   ```

可复用片段
- AppBar：`@layout/include_appbar_uiv2`（`MaterialToolbar`，高 64dp）
- 底部操作条：`@layout/include_bottom_actions_uiv2`（主按钮高 56dp）
- 列表条目示例：`@layout/item_list_two_line_uiv2`（行高 72dp）

关键尺寸（可感）
- 触达区 ≥48dp；主按钮高 56dp；Toolbar 高 64dp。
- 卡片圆角 12dp、描边 1dp、轻投影 2dp；分割线左右 inset 72dp。
- 标题 24/20sp，正文 16sp，次级 14sp。

回滚
- Manifest 中去掉 `android:theme` 覆盖或把主题改回 `@style/Theme.AndroidPC` 即可。

