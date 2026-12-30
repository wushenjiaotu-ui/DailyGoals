<div align="center">

<img src="docs/icon.jpg" width="108" height="108" alt="DailyGoals Icon" />

# 每日目标（DailyGoals）

**1.2 MB 零第三方依赖、反焦虑、纯离线极简量化目标工具（Android）**

[![Version](https://img.shields.io/badge/version-v0.5.0-1D3557)](#版本下载)
[![APK Size](https://img.shields.io/badge/APK-1.25%20MB-2A7A58)](#版本下载)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--35)-3DDC84)](#环境与构建)
[![Zero Deps](https://img.shields.io/badge/dependencies-0-B98E3E)](#技术特点)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

无账号 · 无广告 · 无联网权限 · 凌晨翻篇结转 · 长期里程碑 · 原生桌面小组件

</div>

---

## 为什么做这个 App？

市面上的习惯打卡应用动辄 20–50 MB，还常常伴随“一过零点断签清零”的焦虑感、单一的“是/否”打勾、以及把空白日排除后虚高的完成率统计。

**每日目标（DailyGoals）** 选择了一套更克制、更诚实的做法：

1. **极致轻量，零第三方依赖（约 1.25 MB）**  
   不引入 Compose、Room、Hilt、图表库或任何网络 SDK，纯 Kotlin + Android 原生框架构建；手绘统一描边矢量图标、圆形进度环、趋势柱状图与 12 周热力图，冷启动迅速、安装即用。
2. **“反断签焦虑”的跨天规则**  
   支持**精确到分钟的每日翻篇时间**（熬夜到凌晨 04:00 也能算作前一天）；跨天未完成的目标可自主选择**仅结转剩余量到今天**或**判为过期作废**（已完成的量始终保留在历史累计中）。
3. **加权每日进度 + 长期总里程碑双层量化**  
   支持 `计数 / 时长 / 一次性` 三类目标与权重汇总；可为每个目标设定**长期总目标**（如累计阅读 1800 分钟、背诵 3000 词），每次推进同步点亮长期里程碑金条。
4. **诚实的双口径统计**  
   近 7 天 / 30 天概览同时展示 **「有记录日均」** 与 **「自然周期均分」**（明确区分分母，排除纯作废与已停用任务日期），并配备可点击回溯日期的 12 周热力图。
5. **纯离线与开箱自诊断**  
   不申请 `INTERNET` 权限，所有数据仅保存在本机 SQLite；内置 JSON 一键导出与「合并 / 覆盖」双模式恢复，并提供 **设置 → 故障诊断日志（一键导出 .txt / 复制全文）**，无需电脑也能快速排查闪退或异常。

---

## 界面预览

### 浅色（素纸墨蓝） & 深色（午夜曜蓝）

| 今日 · 浅色 | 今日 · 深色 | 统计 · 浅色 | 统计 · 深色 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/today-light.png" width="210" alt="今日页浅色" /> | <img src="docs/screenshots/today-dark.png" width="210" alt="今日页深色" /> | <img src="docs/screenshots/stats-light.png" width="210" alt="统计页浅色" /> | <img src="docs/screenshots/stats-dark.png" width="210" alt="统计页深色" /> |

### 设置、目标编辑与使用说明

| 设置与备份 | 新建/编辑目标 | 使用说明 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/settings-dark.png" width="210" alt="设置页深色" /> | <img src="docs/screenshots/edit-dark.png" width="210" alt="编辑目标页深色" /> | <img src="docs/screenshots/guide.png" width="210" alt="使用说明页" /> |

> 以上截图均采自真机应用内实拍（不含桌面或其他个人应用信息）。

---

## 核心功能清单

- **目标与周期**：支持 `计数`、`时长（分钟）`、`一次性` 三种类型；支持 `每天`、`每周指定日`、`每隔 N 天`、`每月 1–31 号`（小月月末自动吸附）；支持 6 色强调色标、权重、启用/停用与排序模式上下重排。
- **高效记录体验**：卡片自带智能/自定义快捷步进胶囊（如 `+5 / +15 / +30`），点一下直接入账；手滑误点时底部弹出 **4 秒浮动撤销条** 一键撤回。
- **内置专注计时器**：时长类目标专属，支持正向计时与倒计时番茄钟，基于前台服务与 `elapsedRealtime()` 精准计秒（锁屏/切后台不丢秒），结束自动写入当日进度与计时历史。
- **时光机与历史补卡**：首页顶栏可切换任意历史日期查看或补记；目标详情页支持按日期补卡、修改近 60 条历史记录。
- **多时段与单任务提醒**：支持配置多个全局每日提醒时段，也可为单个目标绑定独立提醒时间；通知栏直操「完成 / +步进」与延后提醒，适配重启与时区变更自动重排闹钟。
- **原生桌面小组件**：提供 `4×2` 今日目标进度小组件（自动跟随系统浅/深色），展示完成率、进度条与最多 3 条待推进目标，点击直达主界面。
- **数据备份与故障日志**：纯本地 JSON 备份（含目标、打卡记录、计时记录与偏好设置），支持合并/覆盖导入；内置本地崩溃与错误日志（上限 256 KB 自动轮转），设置页支持预览、一键导出 `.txt` 与复制全文。
- **外观与动效**：支持 `跟随系统 / 素纸浅色 / 午夜深色` 三态切换，Edge-to-Edge 透明系统栏，等宽数字（`tabular-nums`），遵循系统减弱动画设置。

---

## 版本下载

前往本仓库 **[Releases](https://github.com/wushenjiaotu-ui/DailyGoals/releases)** 下载最新正式签名包 `DailyGoals-v0.5.0.apk`（`1,250,417` 字节，包名 `com.dsh.dailygoals`，`minSdk 26` / `targetSdk 35`）。

### 真机测试环境
- 设备机型：Xiaomi 11 Ultra
- 系统版本：Android 14（HyperOS OS2.0）
- 校验结果：冷启动、亮/暗主题切换、多页面跳转、日志写入与桌面小组件注册均通过，运行期间零崩溃。

---

## 技术特点与模块结构

| 文件 | 职责 |
| --- | --- |
| `MainActivity.kt` | 精简主壳：生命周期、Edge-to-Edge、三胶囊底栏、撤销条、SAF 备份与日志导出 |
| `MainTodayTab.kt` / `MainStatsTab.kt` / `MainSettingsTab.kt` / `MainDialogs.kt` | 今日清单、统计复盘、设置备份、各类录入/跨天欠账/弹窗模块 |
| `EditActivity.kt` / `DetailActivity.kt` / `GuideActivity.kt` | 目标编辑、目标详情与历史补卡、星夜使用说明页 |
| `TimerActivity.kt` / `TimerService.kt` | 专注计时界面与前台服务 |
| `TodayWidgetProvider.kt` | 原生桌面小组件（自动跟随浅/深色） |
| `AppDb.kt` / `Plan.kt` / `Prefs.kt` / `Backup.kt` | SQLite（v2 事务迁移与唯一约束）、周期与进度算法、偏好存储、JSON 备份恢复 |
| `Reminder.kt` / `CrashLog.kt` / `DailyGoalsApp.kt` | 闹钟提醒与通知栏快捷动作、纯本地崩溃诊断日志 |
| `Ui.kt` / `Icons.kt` / `BarView.kt` / `ChartViews.kt` | 双色 Design Tokens、23 枚矢量图标、进度环/条、热力图与趋势柱图 |

### 权限说明（最小权限原则）

本应用**不申请任何网络权限**（无 `INTERNET`），仅声明运行所需权限：
- `POST_NOTIFICATIONS`：发送每日提醒与专注计时通知
- `RECEIVE_BOOT_COMPLETED`：手机重启后恢复提醒闹钟
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`：可选，引导将应用加入电池白名单以减少提醒延迟
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`：专注计时前台通知保活
- `VIBRATE`：倒计时结束振动提醒

---

## 环境与构建

### 环境要求
- JDK 17+（已在 JDK 21 下验证）
- Android SDK（`compileSdk 35`，`minSdk 26`）
- Gradle Wrapper 8.11.1（仓库已自带 `gradlew` / `gradlew.bat`）

### 编译命令

```bash
# Linux / macOS
./gradlew assembleRelease

# Windows PowerShell
.\gradlew.bat assembleRelease
```

产物路径：`app/build/outputs/apk/release/app-release.apk`。

> **签名说明**：默认未提供 `keystore.properties` 时，`assembleRelease` 会自动回退为 debug 签名，方便直接本地构建调试。如需使用自己的正式密钥签名，请复制 `keystore.properties.example` 为 `keystore.properties` 并填入密钥路径与密码（该文件已在 `.gitignore` 中排除，切勿提交到仓库）。

---

## v0.5.0 主要更新

- **修复**：每日提醒未先生成当日条目导致静默跳过的问题；一次性目标误校验周几选项；长期总分未过滤已停用任务；跨天结转重复累加已完成量；补充通知权限回调、`onDestroy` 资源释放与数据库 v2 事务迁移及 `(task_id, date)` 唯一约束。
- **重塑**：全新浅色/深色双套 Design Tokens、23 枚统一描边矢量图标、三胶囊悬浮底栏、3D 卡通小猫自适应图标与星夜使用说明背景，拆分重构 `MainActivity`。
- **新增**：内置专注计时器、12 周打卡热力图与趋势柱图、双口径均分、时光机补卡、快捷步进与 4 秒撤销条、每月 1–31 号排程、多时段全局提醒 + 单任务提醒、原生桌面小组件、JSON 备份恢复与一键导出故障诊断日志。

---

## 开源协议

基于 [MIT License](LICENSE) 开源。
