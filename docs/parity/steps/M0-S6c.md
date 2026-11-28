# M0-S6c — 设置页 + M0-S6 全链路验收

- Baseline sha：`43d4e01`（分支 `rebuild`）
- 前置：M0-S6a / S6b PASS

## 现状（必须修的问题）

M0-S6b 为了先落地书源管理，把 `SettingsModule` 的 `settings/home` **直接换成了 `SourceScreen`**。
结果：「我的」tab 点进去是**书源列表**，tab 名与内容不符，设置页本身缺失。

本步要把「我的」恢复成**真正的设置页**，书源管理降为其中一行。

## 目标

1. 真正的 Compose 设置页（分组列表）
2. 书源管理作为其中一个入口
3. **M0-S6 全链路验收**（四页都能从宿主到达、互相能走通）

## 页面规格（Part 3 §3.4 ⑩）

```
┌──────────────────────────────┐
│  ┌──┐  阅读                     │  ← App 标题块（图标 + 名 + 副标题）
│  │ic│  你的私人书房               │     点标题块 → 强调色选择
│  └──┘                           │
│                                 │
│  👤 账号与登录              ＞   │
│  ⏱  阅读历史                ＞   │
│                                 │  ← 分组之间用留白分隔，不用分隔线
│  👁  内容显示                ＞   │
│  💾  缓存管理                ＞   │
│  📖  阅读设置                ＞   │
│                                 │
│  🧩  书源与 MOD              ＞   │
│  🎨  外观                    ＞   │
│                                 │
│  ☁️  备份与恢复              ＞   │
│  ⓘ  关于                    ＞   │
└──────────────────────────────┘
```

### 每行的行为（**桥接目标已 grep 确认，不许猜**）

| 行 | 桥接目标 | 参数 |
|---|---|---|
| App 标题块 | 强调色选择 → 自绘（`AccentTokens.Presets`）或桥接 `ConfigActivity(THEME_CONFIG)` | — |
| ~~账号与登录~~ | **该行不做账号登录** | Legado 没有通用账号登录页（`ui/login/` 下只有 `SourceLoginActivity`，那是**书源**登录）。本行改为「阅读记录同步/备份」或直接删掉 |
| 阅读历史 | **自己的 `HistoryScreen`**（导航到二级页） | — |
| **内容显示 / 缓存 / 阅读 / 数据库 / MCP** | **全部落在 `OtherConfigFragment`**（已读源码确认：`bitmap_cache_size` / `clear_cache` / `clear_webview_data` / `pre_download` / `shrink_database` / `mcp_port` 等都在这一页） | `putExtra("configTag", "otherConfig")` |
| 书源与 MOD | **自己的 `SourceScreen`**（导航到二级页） | — |
| 外观 | `ConfigActivity` + `configTag = "themeConfig"` | `putExtra("configTag", "themeConfig")` |
| 备份与恢复 | `ConfigActivity` + `configTag = "backupConfig"` | `putExtra("configTag", "backupConfig")` |
| 关于 | `io.legado.app.ui.about.AboutActivity` | — |

**`ConfigTag` 的真实值**（已核对 `ui/config/ConfigTag.kt`）：
```kotlin
MY_MORE = "myMore"  / OTHER_CONFIG = "otherConfig" / THEME_CONFIG = "themeConfig"
BACKUP_CONFIG = "backupConfig" / COVER_CONFIG = "coverConfig"
COVER_FONT_CONFIG = "coverFontConfig" / WELCOME_CONFIG = "welcomeConfig"
```

**`ConfigActivity` 的 extra key 是 `configTag`**（`intent.getStringExtra("configTag")`）。

> **注意**：上表的「内容显示 / 缓存管理 / 阅读设置」可能**都落在 `otherConfig` 这一页**。
> 如果确实如此，**如实合并成一行或标注**，不要假装是三页不同的东西。
> 先读 `OtherConfigFragment.kt` 看它包含哪些设置项，再决定拆几行。

### 视觉要求
- 分组之间用**留白**分隔，不用分隔线（Part 3 §3.4 ⑩）
- 每行：线图标 + 标题 + 右侧 `＞`
- 用 `AppTheme` 的 typography，不许硬编码字号

## 验收标准

### C1 — 「我的」tab 是真设置页
- 点「我的」→ 设置页（**不是**书源列表）
- 截图，行数 ≥ 8

### C2 — 每行都能真的打开
**逐行点一遍**，每行都要有证据：
- 桥接行 → `topResumedActivity` 变成对应 Legado Activity
- 自有页行（阅读历史 / 书源与 MOD）→ 进自己的 Compose 二级页
- **返回键能回到设置页**

### C3 — 书源管理作为一行
- 「书源与 MOD」点进去是 M0-S6b 的 `SourceScreen`（44 条列表）
- 返回能回设置页

### C4 — M0-S6 全链路（四页互通）
```
书架 ──⏱──→ 历史 ──返回──→ 书架
书架 ──tab──→ 我的 ──书源与MOD──→ 44 源 ──返回──→ 我的
我的 ──阅读历史──→ 历史 ──返回──→ 我的
```
三条链路都要实测 + 截图。

### C5 — 底栏 5 tab 全部可达（M0-S6 总验收）
逐个点：书架 / 书城 / Pixiv / 搜索 / 我的，确认都能进且不崩。

### C6 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动
- Legado 的 `MainActivity` / `ConfigActivity` / `AboutActivity` 仍可解析

### C7 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest --rerun-tasks` 全绿
- 我的代码零警告
- 新增至少 2 个单测（设置项分组结构、桥接参数构造）

### C8 — 与规格的偏差登记
- 若「内容显示/缓存/阅读」合并成一行，登记 DEV
- 若某行只能桥接不能自绘，登记 DEV

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/feature/settings/**`
- `android/app/src/main/java/com/ayanami/reader/modules/SettingsModule.kt`
- `android/app/src/test/java/com/ayanami/reader/feature/settings/**`
- `docs/parity/steps/M0-S6c-evidence.md`
- `docs/parity/STEP-LEDGER.md`、`docs/parity/DEVIATIONS.md`
- `out/m0-s6c-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `/tmp/ref/**`、`_legacy/**`、`docs/rebuild/**`
- `docs/parity/steps/M0-S1*.md` ~ `M0-S6b*.md`
- 其他已完成的 feature（shelf/history/source）

## 禁止事项

1. **不许猜 Activity 类名** —— 每个都要 `grep` manifest 或 `find` 确认
2. **不许硬编码字号/颜色** —— 用 `AppTheme.typography` / `MaterialTheme.colorScheme`
3. 不许改引擎
4. **测试必须 `--rerun-tasks`**（DEV-026 教训）
5. **界面写完要真的点一遍** —— M0-S6b 的教训：页面能渲染 ≠ 功能可用
6. 不许 `git push`，不许转交会话

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew`（**cwd = `android/`**） |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |

## 现有可复用资产

- `SourceScreen(services, modifier)` —— M0-S6b 的书源管理页
- `HistoryScreen(services, onBack, modifier)` —— M0-S6b 的历史页
- `AppTheme.typography.{sectionTitle, cardTitle, meta, badge, stateBody}`
- `CapsuleTabRow` / `SectionHeader` / `OutlinedCapsuleButton` / `StateView`

## 基线数据（供对照）

- 书架 1 本（修真）
- 书源 44 条，全部 `enabled=1`
- `readRecord` 0 条（M0-S6b 验收时清空了）


---

## Director 已核实的三个事实（2026-11-28）

1. **`ui/login/` 下没有通用账号登录页** —— 只有 `SourceLoginActivity`（书源登录）
   和 `SourceLoginDialog`。所以「账号与登录」这一行**不能桥接到一个不存在的东西**。
   建议：改用 `备份与恢复`（`backupConfig`）或直接删掉这一行。
   **不许自己造一个假的登录页。**

2. **`OtherConfigFragment` 是「杂项」大杂烩** —— 已 `grep` 确认它包含：
   缓存（`bitmap_cache_size` / `clear_cache` / `clear_webview_data`）、
   下载（`pre_download` / `select_book_folder`）、
   数据库（`shrink_database`）、MCP（`mcp_port`）、
   源编辑限制、自定义 hosts、JSON 格式等。
   **所以「内容显示 / 缓存管理 / 阅读设置」三行其实指向同一页。**
   处置（二选一，在证据里说明理由）：
   - (a) 合并成一行「内容与缓存」
   - (b) 保留三行但都桥接同一页（**必须在证据里明说它们打开的是同一个页面**）

3. **`ConfigActivity` 的 `configTag` 只有 7 个值**：
   `myMore` / `otherConfig` / `themeConfig` / `backupConfig` / `coverConfig` /
   `coverFontConfig` / `welcomeConfig`。**没有「阅读设置」这个 tag**
   —— 阅读字号等在 `ReadBookConfig`，入口在阅读器内部，不在设置页。
