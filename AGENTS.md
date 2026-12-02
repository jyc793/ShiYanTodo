# 「拾言」(`com.asentence.todo`) 项目架构与产品红线

> 本文件位于仓库根目录，Antigravity 会在每次新开对话时自动加载，作为轻量交接锚点。

## 1. 技术栈与工程结构
- **形态**：纯离线、无 AI 的 Android 原生待办/DDL 快记工具（Kotlin + Jetpack Compose + Material 3 + Glance）。
- **版本**：`compileSdk = 36`，`targetSdk = 35`，`minSdk = 33`，AGP `8.13.2`，Kotlin `2.3.21`，Compose UI `1.11.4`。
- **架构**：[ASentenceApplication.kt](app/src/main/java/com/asentence/todo/ASentenceApplication.kt) 内的手动容器 `AppContainer` 串联：
  - 数据层：`data/local/`（Room）、`data/prefs/AppPreferences.kt`（DataStore）、`data/model/TaskModels.kt`、`data/repository/TaskRepository.kt`
  - 解析与时间：`domain/parser/LocalMessageParser.kt`、`domain/time/CountdownFormatter.kt`
  - 提醒与调度：`reminder/ReminderCoordinator.kt`、`reminder/AlarmScheduler.kt`、`reminder/ReminderAlarmReceiver.kt`、`reminder/NotificationHelper.kt`、`reminder/AlarmPlaybackService.kt`、`ui/alarm/FullScreenAlarmActivity.kt`
  - 界面与微件：`ui/main/`（`MainActivity` / `MainScreen` / `MainViewModel`）、`ui/capture/`（`QuickCaptureSheet` / `QuickCaptureActivity` / `QuickCaptureTileService`）、`ui/settings/SettingsScreen.kt`、`ui/components/`（`GlassCards`、`AuroraShaderBackground`、`DynamicGlassPickers`、`RawContentReaderDialog`）、`widget/CountdownGlanceWidget.kt`
- **发布构建**：`app/build.gradle.kts` 的 `buildTypes.release` 已启用 `isMinifyEnabled = true`、`isShrinkResources = true` 并绑定 `debug` 签名，可直接 `assembleRelease` 后装机验证。

## 2. 产品与提醒红线（不可误删或改回旧逻辑）
1. **DDL 优先与极简时间选择**：
   - 快记面板**已彻底移除**旧版 2×4 快捷时间网格（`1小时后`/`今午`/`明早`等）与设置页“常用时间”。
   - 无识别时间时，仅展示 `自选时间` 按钮与重复周期选框（`不重复 ▾`）；有识别/已选时间时，紧邻 `自选时间` 展示 DDL 胶囊与 `×` 清除按钮。
   - 有时间时默认 `作为截止时间并提前提醒 = ON`（默认提前分钟 `DEFAULT_V3_ADVANCE_OFFSETS = [720, 120, 60, 30]`）。
   - 未设时间或非 DDL 模式下，**隐藏**“提前强闹钟提醒”开关，并按 `isStrongAlarm = false` 保存。
2. **考场静音安全红线（`ReminderAlarmReceiver.resolveReminderDeliveryMode`）**：
   - **全屏强闹钟（`STRONG_ALARM` -> `AlarmPlaybackService`）仅在 DDL 任务的提前提醒**（`ADVANCE_1D` / `ADVANCE_2H` / `CUSTOM_ADVANCE` 且 `isStrongAlarm = true`）触发。
   - **截止时刻（`DEADLINE_POINT`）与逾期提醒（`OVERDUE_NAG`）必须降级为 `SILENT_DEADLINE_NOTIFICATION`**：投递到 `NotificationHelper.CHANNEL_SILENT_DEADLINE`（`setSound(null, null)`、`enableVibration(false)`，无延后按钮），严禁在截止瞬间响铃或弹窗。
3. **通知与信息交互约定**：
   - 提前普通提醒（`ADVANCE_COUNTDOWN_NOTIFICATION`）使用原生 `Chronometer` 实时倒计时，不附带通知内“打开链接”按钮、不加延后按钮。
   - 展开完整通知原文使用独立阅读弹窗 `RawContentReaderDialog`。
   - 重复周期、主题等选项使用下拉/选框形式，不恢复多点循环按钮。

## 3. UI 响应速度与渲染约束
- **秒开快记与输入法联动**：主页 `记一句` 采用窗口内 `AnimatedVisibility` 叠加层 + `imePadding()` + `snapshotFlow { windowInfo.isWindowFocused }.first { it }` 立即拉起 IME；禁止改回独立 `ModalBottomSheet` 对话框或加入固定 `delay(...)`。`QuickCaptureActivity` 保持不使用 `FLAG_BLUR_BEHIND`。
- **零掉帧渲染原则**：`GlassCards.kt`（`pressSpringScale` / `instantTapDoubleTap` / `GlassCard`）、`AuroraShaderBackground.kt`、`DynamicGlassPickers.kt`（`CircularWheelColumn`）已改造为 `Modifier.Node` / `drawWithCache` / `graphicsLayer` 延迟读状态，修改时勿退回 `Modifier.composed` 或在高频动画中触发 Composition 重组。
- **后台线程**：`HyperOsPermissionHelper.audit` 保持在 `Dispatchers.Default`、`refreshSurfaces()` 保持在 `Dispatchers.IO` 执行，避免阻塞首帧。

## 4. 验证与真机纪律
- **单测验证**：修改逻辑后优先在本地跑 `.\gradlew.bat testDebugUnitTest`（涵盖 `LocalMessageParserTest`、`CountdownFormatterTest`、`ReminderDeliveryPolicyTest`、`PermissionAuditStateTest`）与 `assembleDebug` / `assembleRelease`。
- **真机操作**：真机测试严格遵守全局规则中关于小米/澎湃 OS 装包节制的约束，绝不在可重试脚本里写入 `adb install`，迭代仅跑本地单测，最终集中安装 1 次。
