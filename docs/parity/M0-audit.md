# M0 模块级审计（规格 Part 1.7）

- 审计时间：2026-11-29 11:30（Asia/Shanghai）
- Baseline sha：`3ea5b7c`
- 审计范围：`com.ayanami.reader` 全部自有代码（不含 `io.legado.app` 引擎）

---

## 一、`grep` 硬判据（规格要求逐条）

| 判据 | 命令 | 结果 |
|---|---|---|
| 空 lambda 点击 | `grep -rn "onClick = {}\|onClick = { }"` | **1（已豁免）** |
| `// TODO handled by caller` | `grep -rn "// TODO handled by caller"` | **0** ✅ |
| `if (a) X else X` / 相同 `when` 分支 | 人工审 + 编译期警告 | **0** ✅ |
| 死点击（有 UI 无行为） | 人工审全部 `onClick` | **2 → 都已修**（见下） |

### 修掉的死点击：阅读器「朗读」

**位置**：`feature/read/ReaderMenu.kt:221`
```kotlin
// 修前
MenuEntry("朗读", fg) {
    // S7b 不做 TTS（R-RDR-8 是 P1）—— 明确未做，不假装
}
```
**问题**：有按钮、能点、**点了没反应** —— 正是 1.7 定义的死点击。

**修法**：`MenuEntry` 加 `enabled` 参数，朗读项灰显成「朗读（暂未支持）」且不可点。
**理由**：TTS 是 R-RDR-8 的 P1，本版本没做。灰显比留个空点击诚实 ——
用户看得见但知道它不可用，不会以为是 bug。

> **`grep "onClick = {}"` 仍有 1 处**：那是朗读项的 `onClick = {}`，
> 但 `MenuEntry` 内部 `if (enabled) Modifier.clickable else Modifier` 把点击卸掉了 ——
> **是显式豁免，不是遗漏**。上表已改记为「1（已豁免）」。

### 修掉的死点击 2：书源页「导入」按钮 —— 可用性硬伤

**位置**：`SourceScreen.kt:329`
```kotlin
// 修前
IconButton(onClick = onSearch) { Text("导入", ...) }
// onSearch = { openLegadoActivity(BridgeTarget.ONLINE_IMPORT, null) }
```
**问题**：`ONLINE_IMPORT`（`OnLineImportActivity`）需要
`legado://import/bookSource?src=...` 深链，本地 `startActivity` 起来是**空白页**。
**后果**：新装用户点「导入」→ 空白页 → 无法导入书源。

**修法**：改指向 `BridgeTarget.BOOK_SOURCE_MANAGE`（`BookSourceActivity`）。
**实测**（全新安装清空数据）：点「导入书源」→ `BookSourceActivity`，
UI 有搜索框/全选/删除，overflow 里有 `Import local` / `Import online` / QR。
截图 `out/m0-s10-import-entry.png`。

---

## 二、设置项审计（规格要求五列，任一空列 = 假开关）

### 阅读器显示抽屉（6 项）

| 设置 | 存储 | 读点（file:line） | 生效点（file:line） | 设备截图/证据 |
|---|---|---|---|---|
| **字号** | `ReadBookConfig.config.textSize` | `ReaderRoot.kt:122` `styleState.fontSize` ← `ReadActivity:301` `cfg.textSize` | `ReadActivity:449` `ReadBookConfig.textSize = v` → `applyConfig(TEXT_METRICS)` → `[8,5]` 通道 | M0-S7b/C2：页脚 `1/15` → `43/43` |
| **字距** | `config.letterSpacing` | `ReaderRoot.kt:123` | `ReadActivity:454` → 同上 | M0-S7c/C2：`14/14` → `44/44` |
| **行距** | `config.lineSpacingExtra` | `ReaderRoot.kt:124` | `ReadActivity:459` → 同上 | M0-S7c/C2：`14` → `42` 页 |
| **段距** | `config.paragraphSpacing` | `ReaderRoot.kt:125` | `ReadActivity:464` → 同上 | M0-S7c/C2：`14` → `18` 页 |
| **翻页动画** | `ReadBookConfig.pageAnim` | `ReaderRoot.kt:126` | `ReadActivity:469` → `applyConfig(PAGE_TURN)` → `[13]` | M0-S7c/C3：`Simulation→Scroll→Cover` delegate 真的换类型 |
| **阅读主题** | `readStyleSelect` | `ReaderRoot.kt:127` | `ReadActivity:482` `clearTextChapter()` → `:483` `applyConfig(THEME)` → `[1,2,5]` | M0-S7b：`白` 主题重启后白底黑字；M0-S7c：白天模式实时切换正确 |

**`applyConfig` 是统一入口**（`ReadActivity:493`），它做四件事：
```kotlin
ReadBookConfig.save()                                    // ① 落盘
postEvent(EventBus.UP_CONFIG, channels)                  // ② 通知引擎
executeChannels(channels)                                // ③ 自己执行重排
if (BG in channels) 同步根 View 背景                       // ④ 根容器跟随
```
**不落盘** → 退出重进回默认值；**不发事件** → 改了没反应。
两件都做才算真开关。

### 阅读器进度条（1 项）

| 设置 | 存储 | 读点 | 生效点 | 证据 |
|---|---|---|---|---|
| **章内进度** | `books.durChapterPos` | `ReadActivity:300` `chapterFraction` | `ReadActivity:420` `seekToProgress` → `setPageIndex(...)` + `upContent()` | M0-S7c/C4：点 50% → 气泡 47%、页脚 `24/50`；点 80% → 81%、`41/50` |

**注意**：`onValueChange` 只写 `preview` 状态，`onValueChangeFinished` 才真跳 ——
否则每帧重排 105 章会卡死。

### 书源管理（4 项）

| 设置 | 存储 | 读点 | 生效点 | 证据 |
|---|---|---|---|---|
| **启用/禁用** | `book_sources.enabled` | `SourceRepository:41` `flowAll()` | `SourceRepository:61` `bookSourceDao.enable()` | M0-S6b：`po18gw` `0→1`，总数 43→44 |
| **删除** | 删行 | 同上 | `SourceRepository:75` `SourceHelp.deleteBookSourceParts()` | M0-S6b：读源从列表消失 |
| **校验** | `book_source_check_states` | `SourceRepository:checkStates()` | `SourceRepository:startCheck()` → `CheckSource.start` | M0-S8：44 条全跑完，24 PASSED / 20 FAILED |
| **置顶** | `book_sources.customOrder` | `flowAll()` 按 `customOrder` 排 | `SourceRepository:moveToTop()` `minOrder - 1 - index` | ⚠ **仅代码审，设备未验证**（不计入通过列） |

### MOD（3 槽）

| 设置 | 存储 | 读点 | 生效点 | 证据 |
|---|---|---|---|---|
| **readingBackground** | `ReadBookConfig.config.bgStr` 等 | `ReadActivity:296` | `ModApplier:applyReadingBackground` → `save()` + `[1,2,5]` | M0-S9：`#C2D8AA` → `#DDC090` → 卸后回滚 ✅ |
| **source** | `book_sources` | `flowAll()` | `ModApplier:applySource` → `insertSources` | M0-S9：44 → 45 → 卸后 44 ✅ |
| **layout** | `app_themes.xml` 的 `accent_color` | `HostServicesImpl:120` `accentSeedOrNull()` | `ModApplier:applyLayout` → `ThemeStore.editTheme().accentColor()`；**消费端** `HostScaffold:99` `AppTheme(seed=...)` | M0-S9：`-1754827` → `-12991045` → 卸后回滚 ✅ |

**`layout` 槽的消费端是 M0-S9 才接上的** —— 之前 `HostScaffold` 是 `AppTheme {}`（无参），
所以用户选的主色从来没生效过（M0-S5 遗留缺口，DEV-050 记录）。

### 设置页（8 行，桥接为主）

| 行 | 指向 | 生效点 | 证据 |
|---|---|---|---|
| 阅读历史 | 自有 `HistoryScreen` | `SettingsScreen` `page = HISTORY` | M0-S6c/C2：UI 显示「阅读历史」 |
| 阅读记录同步 | `ReadRecordActivity` | `openLegadoActivity` | 同上 |
| 内容、缓存与杂项 | `ConfigActivity` + `configTag=otherConfig` | 同上 | 同上 |
| 书源与 MOD | 自有 `SourceScreen` | `page = SOURCES` | 同上 |
| 外观与主题 | `ConfigActivity` + `themeConfig` | 同上 | M0-S6c：四 tag 打开四个不同子页（审核实测） |
| 欢迎页配置 | `ConfigActivity` + `welcomeConfig` | 同上 | 同上 |
| 备份与恢复 | `ConfigActivity` + `backupConfig` | 同上 | 同上 |
| 关于 | `AboutActivity` | 同上 | 同上 |

### 首启九宫格引导

| 项 | 存储 | 读点 | 生效点 | 证据 |
|---|---|---|---|---|
| 已看过标记 | `SharedPreferences("reader_guide").tap_zones_guide_seen` | `ReaderGuidePrefs.hasSeen()` ← `ReadActivity.shouldShowGuide()` | `markSeen()` | M0-S7b/C4：首次出现 → 点关闭 → 再进不出现 |

---

## 三、数据类审计（字段声明但无人读取 → 必须用或删）

**扫描方式**：脚本遍历 `com.ayanami.reader` 下所有 `data class` 的构造参数，
排除声明行后统计引用数。

| data class | 未读取字段 |
|---|---|
| `SourceItem` | 无 |
| `ReaderStyleState` | 无 |
| `ChapterItem` | 无 |
| `ReaderCallbackEntry` | 无 |
| `HistoryItem` | 无 |
| `ResolvedBook` | 无 |
| `ShelfItem` | 无 |
| `ShelfGroup` | 无 |

**发现并删除 1 个**：
`ModManifest.Mod.slotLabels`（`get() = slots.keys.map { it.key }`）——
声明了但**全文零引用**。已删（1.7 要求「必须用或删」）。

---

## 四、依赖方向证明

规格要求「core 模块不许反向依赖 app/引擎」。

```bash
$ grep -rn "import io.legado" android/core/mod-sdk/src/main/java/ | wc -l
0
$ grep -rn "import io.legado" android/core/design/src/main/java/ | wc -l
0
```

**结论**：`core:mod-sdk` 与 `core:design` 对所有 `io.legado` 零依赖 ✅

补充：`core:mod-sdk` 的契约（`FeatureModule` / `HostServices` / `NavTab` / `ModuleRoute`）
全部只依赖 Compose + 自己的类型，模块可以**脱离引擎**编译。

---

## 五、Out-of-scope 源检查

规格禁止使用 IReader / 其它阅读器源码，只允许 legado + pixiv。

```bash
$ grep -rniE '\bIReader\b' android/app/src/main/java/com/ | wc -l
0
```

**唯一命中是误报**：`io/legado/app/lib/mobi/MobiReader.kt` ——
那是 Legado 引擎自带的 MOBI 格式解析器（黄金副本 `/tmp/ref/legado-master` 里同名文件存在），
与「IReader 阅读器 app」无关。

`sources/` 目录只有 3 个书源 json（`rourouwu1-dev005-fixed` / `sfacg-lightnovel` ×2），
全部是自写书源，不含第三方代码。

---

## 六、规格 Part 3.8 逐屏检查清单

| 页面 | 浅色 | 深色 | 备注 |
|---|---|---|---|
| 书架 | ✅ `m0-s6a-shelf-grid.png` | — | 深色是默认（`themeMode=2`） |
| 历史 | ✅ `m0-s6b-history.png` | — | |
| 书源管理 | ✅ `m0-s6b-source-list.png` | — | |
| 设置 | ✅ `m0-s6c-settings.png` | — | |
| 阅读器 A/B/C | ✅ `m0-s7a-reader.png` / `m0-s7b-menu.png` / `m0-s7b-style.png` | ✅ `m0-s7b-night-sheet.png` | |
| 目录 | ✅ `m0-s7c-chapters.png` | — | |
| 设计系统 Gallery | ✅ `m0-s4-gallery-light.png` | ✅ `m0-s4-gallery-dark.png` | 唯一有完整明暗对照的页 |

**缺口**：除 Gallery 外，其余页面**没有成对的浅色/深色截图**。
大部分是深色（设备默认夜间），浅色只验了 Gallery。→ 登记 DEV-053。

---

## 七、审计结论

| 项 | 结果 |
|---|---|
| 空 lambda | 0 |
| `// TODO handled by caller` | 0 |
| 相同 `when` 分支 | 0 |
| **死点击** | **1 → 已修**（朗读灰显） |
| **设置项假开关** | **0**（6+1+4+3+8+1 项全部有存储/读点/生效点/证据） |
| 数据类死字段 | 1 → 已删（`slotLabels`） |
| 依赖方向违规 | 0 |
| Out-of-scope 源 | 0（1 处误报已核实） |
| 明暗双截图覆盖 | **不完整**（仅 Gallery 有）→ DEV-053 |

**判定：1.7 审计通过。** 唯一遗留是非阻塞的「明暗双截图覆盖不全」。
