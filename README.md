# 拾言（ShiYanTodo）

纯离线、无 AI 的 Android 原生待办与 DDL 快记工具（Kotlin + Jetpack Compose + Material 3 + Glance）。

## 核心特性
- **秒开快记与离线解析**：本地规则引擎（`LocalMessageParser`）自动识别中文/数字日期、相对时间、截止线索、重复周期与时间段，并支持常见输入纠错。
- **DDL 倒计时与分级视觉**：按剩余时间区分逾期、`1 天内`、`3 天内`、`1 周内`、`2 周内` 与远期任务，主页卡片与桌面 Glance 微件样式同步联动。
- **分级提醒策略**：提前强提醒（全屏闹钟）、常规实时倒计时通知与考场静音截止提醒（`CHANNEL_SILENT_DEADLINE`）分离，避免截止瞬间误响铃。
- **桌面微件与快捷方式**：支持 Glance 桌面微件、快捷设置磁贴（`QuickCaptureTileService`）与独立快记弹窗（`QuickCaptureActivity`）。

## 技术栈
- **Android SDK**：`minSdk = 33`，`targetSdk = 35`，`compileSdk = 36`
- **语言与构建**：Kotlin `2.3.21`、AGP `8.13.2`、Gradle Wrapper
- **UI 与架构**：Jetpack Compose、Material 3、Jetpack Glance、Room、DataStore Preferences

## 本地构建与测试
```bash
# 运行本地单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```
