# M0-S7b — 阅读器状态 B / 状态 C / 首启引导

- Baseline sha：`e350045`（分支 `rebuild`）
- 前置：M0-S7a PASS（状态 A 正文 + 进度已可用）

## ⚠️ Director 已核实的关键机制（**决定怎么做，务必先读**）

### ★ `ReadBookConfig` 的 setter **只写内存**

```kotlin
var textSize: Int
    get() = config.textSize
    set(value) { config.textSize = value }    // 不落盘、不重排
```

写完内存后**必须**发事件让引擎自己重排，否则「改了没反应」——
这正是规格 Part 4 §Reader 的第一条症状：
> *Setting has no effect — fake switch; the Compose panel doesn't write back to
> `ReadBookConfig` and trigger relayout*

### ★ 引擎的重排通道：`postEvent(EventBus.UP_CONFIG, listOf(n))`

`ReadBookActivity.kt:3291` 的 `when (value)` 完整映射（**已逐行核实**）：

| n | 作用 |
|---|---|
| 0 | `upSystemUiVisibility()` — 系统栏 |
| 1 | `readView.upBg()` — 背景 |
| 2 | `readView.upStyle()` + `upBookmarkIndicator()` — **样式重排（字号/字距/行距/段距/缩进）** |
| 3 | `readView.upBgAlpha()` — 背景透明度 |
| 4 | `readView.upPageSlopSquare()` — 触摸阈值 |
| 5 | `ReadBook.loadContent(resetPageOffset = isScroll, ...)` — **重新加载正文** |
| 6 | `readView.upContent(resetPageOffset = false)` — 内容重排 |
| 8 | `ChapterProvider.upStyle()` — 章节样式缓存 |
| 9 | `readView.invalidateTextPage()` — 文字页重绘 |
| 10 | `ChapterProvider.upLayout()` — 布局 |
| 11 | `readView.submitRenderTask()` |
| 12 | `readView.upPageTouchClick()` — **点击区（3×3）** |
| 13 | `upPageAnim()` — **翻页动画** |

**典型组合（照抄引擎 `ReadStyleDialog` 的用法）**：
- 改字号/字距/行距/段距/缩进 → `listOf(2, 6, 9, 11)`
- 改主题/背景色 → `listOf(1, 2, 3, 9, 11)`（**具体组合自己读 `ReadStyleDialog.kt` 确认**）
- 改翻页动画 → `listOf(13)`
- 改点击区配置 → `listOf(12)`

### ★ 引擎自己**不监听** `UP_CONFIG`（它只负责发）

宿主 Activity 必须**自己订阅** `EventBus.UP_CONFIG` 并执行上面的 `when` 分支。
`ReadBookActivity` 是通过 `registerEventBus()` 做的。
自己实现时照抄那 14 个分支（**不要漏 5 和 13**，那是「改完没反应」的重灾区）。

---

## 目标（三个独立可交付块）

### 块 1：状态 B — 菜单（Part 3 §3.4 ⑧ State B）
点屏幕中间 → 顶栏 + 底栏浮出，再点收回。

```
┌──────────────────────────────┐
│ ‹  章节名               ⋮     │  ← title_bar：返回 / 章节名 / 更多
│                              │
│           (正文)              │
│                              │
│ ‹prev ━━━●━━━━━━ next›        │  ← 上一章 / 进度条（拖动显气泡）/ 下一章
│  目录   朗读   字体   设置      │  ← 四个入口
└──────────────────────────────┘
```

- 视觉：圆角胶囊 + 半透明（借鉴 pixiv 的视觉语言），但**结构与入口集合**照 Legado
- 拖动进度条显示 `第 N 章 · 42%` 气泡
- 四个入口：目录 / 朗读 / 字体（→ 块 2）/ 设置（→ 块 3）

### 块 2：状态 C — 显示抽屉（Part 3 §3.4 ⑧ State C）
```
字号  ──●────  20
字距  ─●─────  0.1
行距  ───●───  12
段距  ─●─────  2
缩进  [　　▾]
翻页  (覆盖)(滑动)(仿真)(滚动)(无)
主题  (微信)(白)(米黄)(绿)(紫)(蓝)
```

**边界（必须做到）**：
- 字号范围与默认值**照 `ReadBookConfig` / `dialog_read_book_style.xml`**
- 五种翻页动画 = `PageAnim` 的真实枚举值（0覆盖/1滑动/2仿真/3滚动/4无）
- 六种主题 = `assets/defaultData/readConfig.json` 的六项（**已核**：微信读书/白/米黄/绿/紫/蓝）
- **改任何一项都必须真的生效**（`postEvent` + 自己订阅执行）

### 块 3：首启九宫格引导（R-RDR-2）
第一次进阅读器时铺一层半透明蒙层，画出 3×3 点击区与各自的含义，
任意点击关闭，**记住已看过**。

**14 个动作**来自 `ClickActionConfigDialog`，**读源码拿真实值，不许猜**。

---

## 验收标准

### C1 — 状态 B 能开关（**核心**）
- 点屏幕中间 → 顶栏+底栏出现（`uiautomator dump` 能找到「目录」「朗读」「字体」「设置」）
- 再点中间 → 消失
- 有/无 chrome 时 `upSystemUiVisibility` 行为正确（菜单开着不能藏系统栏）
- 截图（带菜单 / 不带菜单）

### C2 — 进度条真能跳章
- 拖动进度条 → 真的跳到对应章节（不是假的）
- 气泡显示 `第 N 章 · P%`
- 跳完 `books.durChapterIndex` 真的变了（查 DB，**读 WAL**）

### C3 — 状态 C 每一项都真的生效（★ 最容易被做成假开关）
**逐项验证**，每项都要有前后对比证据：

| 项 | 怎么证明生效 |
|---|---|
| 字号 | 改完 `uiautomator` 文本行数变化，或截图对比 |
| 字距 | 同上 |
| 行距 | 同上 |
| 段距 | 同上 |
| 缩进 | 段首空格宽度变化 |
| 翻页动画 | 改完滑动，pageDelegate 类型变了（logcat 或反射查） |
| 主题 | 截图背景色真的变了（**取像素值对比**） |

- **改完必须重启阅读器再验一次**（确认落盘了，不是只在内存）
- **落盘证据**：`SharedPreferences` 里对应 key 的值

### C4 — 首启引导
- 首次进入 → 蒙层出现，能看到 3×3 分区标识
- 任意点击 → 关闭
- 退出重进 → **不再出现**（记住已看过）
- 清掉该标记后重进 → 又出现

### C5 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动
- 引擎 `ReadBookActivity` 仍能打开

### C6 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest --rerun-tasks` 全绿
- 我的代码零警告
- 新增至少 5 个单测
- **必须做变异测试**：至少 2 处，且**必须真的变红**
  （M0-S7a 的教训：变异存活 = 测试是空壳）

### C7 — 不许有假开关
**这是本步最重要的一条**。规格 Part 4 首条症状就是「假开关」。
每一项都要有「改了 → 界面真的变了」的证据。做不到的项**如实标为未做**，
不许画一个能点但没用的控件。

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/feature/read/**`
- `android/app/src/test/java/com/ayanami/reader/feature/read/**`
- `android/app/src/main/java/com/ayanami/reader/host/HostServicesImpl.kt`（如需）
- `docs/parity/steps/M0-S7b-evidence.md`
- `docs/parity/STEP-LEDGER.md`、`docs/parity/DEVIATIONS.md`
- `out/m0-s7b-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `scripts/verify-verbatim.sh`（**本步不需要动它**——不加 Activity）
- `android/app/src/main/AndroidManifest.xml`（本步不需要动）
- `/tmp/ref/**`、`_legacy/**`、`docs/rebuild/**`
- 已完成的 feature（shelf/history/source/settings）

## 禁止事项

1. **不许假开关** —— 能点但没效果的控件比没有更糟
2. **不许猜 `PageAnim` / 主题色 / 点击区动作的真实值** —— 全部从源码/资产读
3. 不许改引擎
4. **测试必须 `--rerun-tasks`**，且**变异测试必须真的变红**（M0-S7a 有变异存活的教训）
5. **写完必须真的点**（M0-S6b 教训：能渲染 ≠ 功能可用）
6. 不许 `git push`，不许转交会话

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew`（**cwd = `android/`**） |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |

## 现有可复用资产（M0-S7a 已建）

- `ReadActivity` —— 已实现 42 个回调成员，状态 A 可用
- `ReaderStateA.kt` —— `ReaderProgress`（字符偏移↔页号）、`ReaderImmersivePolicy`、`ReaderInfoSlots`
- `ReaderCallBackActions.kt` —— 13 个回调的登记表
- 设计系统：`AppTheme.typography`、`CapsuleTabRow`、`SectionHeader`、`StateView`

## 基线数据

- 书架 1 本：修真 / 千幻冰云 / 105 章
- 当前读到：`durChapterIndex=0`、`durChapterPos=325`（第 2 页）
- 书源 44 条
- 章节缓存已清过（正文干净）

## 建议的推进顺序（做不完就按这个顺序停）

1. **C1 状态 B 开关**（最高价值，用户点中间有反应）
2. **C3 字号 + 主题**（最能体现「不是假开关」）
3. **C4 首启引导**（R-RDR-2 明确要求）
4. C2 进度条跳章
5. C3 其余项（字距/行距/段距/缩进/翻页动画）

**如果预算不够，做完 1-3 就停，如实报告 4-5 未做。**
不要为了「全做完」而把某项做成假的。
