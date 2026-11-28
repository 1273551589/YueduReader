# M0-S7c — 阅读器收尾：目录页 + 逐项验证 + 拖动跳章

- Baseline sha：`c4a442e`（分支 `rebuild`）
- 前置：M0-S7a / S7b PASS（状态 A/B/C + 首启引导已可用）

## 本步只做三件事（都是前两步欠下的）

| # | 欠账 | 来源 |
|---|---|---|
| 1 | **目录页**（菜单里「目录」入口是空的，只打日志） | **DEV-041** |
| 2 | **字距/行距/段距/翻页动画逐项设备验证** | **DEV-040** |
| 3 | **拖动进度条跳章内位置**（`seekToProgress` 未验落点） | S7b C2 |

## 1. 目录页（Part 3 §3.4 ⑧ 的「目录」入口）

```
┌──────────────────────────────┐
│ ‹  目录（105）        🔍  ⋮  │  ← 返回 / 章数 / 搜索 / 排序
│ ● 第1章  楔子          当前  │  ← 当前章高亮
│   第2章  ...                 │
│   第3章  ...                 │
│   ...                        │
└──────────────────────────────┘
```

### 数据源（已核实）
```kotlin
// BookChapterDao
getChapterList(bookUrl: String): List<BookChapter>
// BookChapter: url / title / baseUrl / bookUrl / index / isVip / isPay / startFragmentId
```

### 行为
| 行为 | 要求 |
|---|---|
| 打开 | 点菜单「目录」→ 从底部滑出（或全屏），**不要跳 Legado 的 `TocActivity`** |
| 当前章高亮 | `ReadBook.durChapterIndex` 对应的那一项 |
| 点击 | 跳章 → `ReadBook.loadContent(index)`，跳完**关闭目录** |
| 搜索 | 按标题过滤（章节多时必要，105 章够用） |
| 空态 | 章节列表为空时给明确提示（不是白屏） |
| 逆序 | 支持「正序 / 逆序」切换（长书倒着找更近） |

**必须真的能跳章**（跳完页脚/标题真的变），不许只滚动不动。

## 2. 逐项验证（DEV-040）

`TEXT_METRICS = [CHAPTER_STYLE, LOAD_CONTENT]` 已在 S7b 修好并验证了**字号**。
本步要逐项验证剩下四项：

| 项 | 怎么算验过 |
|---|---|
| **字距** | 改值 → 正文每行字数变化（截图对比 / 页数变化） |
| **行距** | 改值 → 正文行间距变化（截图对比 / 页数变化） |
| **段距** | 改值 → 段落间距变化（截图对比 / 页数变化） |
| **翻页动画** | 改值 → `readView.pageDelegate` 类型真变了（见下） |

**翻页动画怎么验**（这条最容易被做成假的）：
```kotlin
// ReadView.kt:948 upPageAnim() 的 when 分支决定 delegate 类型
// 可选：加一行 logcat 打印 pageDelegate::class.simpleName
// 或用反射读
```
**必须证明 delegate 真的换了类型**，不是只改了配置值。

### 顺带：段落缩进
`paragraphIndent` 是 `String` 类型，**读源码看它怎么用**（可能是缩进字符表）。
如果本步做不完，如实登记。

## 3. 拖动进度条跳章内位置

`seekToProgress(fraction)` 在 S7b 已实现但**未验落点**。

```
拖动进度条到 50% → 章内位置真的到了中间（页脚 P% ≈ 50%）
```

**注意**：`Slider.onValueChange` 会在拖动过程中**连续**触发，
每帧都 `loadContent` 会卡死。必须区分「拖动中预览」和「松手才落盘」：

```kotlin
// 推荐：onValueChange 只更新气泡，onValueChangeFinished 才真跳
Slider(onValueChange = { preview = it }, onValueChangeFinished = { seekToProgress(preview) })
```

## 验收标准

### C1 — 目录页可用（核心）
- 点「目录」→ 自己的 Compose 目录页（**不是** `io.legado.app.ui.book.toc.TocActivity`）
- 105 章全列出，当前章高亮
- 搜索能过滤
- **点一章 → 真的跳过去**（页脚/章节标题变），且目录关闭
- 截图（列表 / 搜索 / 跳完）

### C2 — 字距/行距/段距 改了真的变
- 每项都要有「改前 / 改后」的页数或截图差异
- **必须用 `--rerun-tasks` 之外的真机证据**（单测证明不了排版）

### C3 — 翻页动画真的换 delegate
- 从「覆盖」切到「滚动」→ `pageDelegate` 类型变化有日志/证据
- **切到「滚动」后滑动行为真的变了**（能上下滚而不是翻页）

### C4 — 拖动进度条真跳
- 拖到 50% → 页脚 `P%` 接近 50%
- **拖动过程中不卡**（不是每帧都重排）

### C5 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动
- Legado 的 `TocActivity` 仍可解析

### C6 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest --rerun-tasks` 全绿
- 我的代码零警告
- 新增至少 3 个单测
- **变异测试至少 1 处，必须真的变红**

### C7 — 不许假开关 / 不许假证据
前两轮的教训（都是审核抓的）：
- S7a：**变异存活**（测试守不住代码）
- S7b：**把重启后的结果当「实时生效」的证据**
- S7b：**DEV-039 用未验证的猜测当归因**

所以本步要求：
- 每一项「已验证」必须写明**验证方式**（怎么观察的）
- **推测必须标注为推测**，不许写成结论

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/feature/read/**`
- `android/app/src/test/java/com/ayanami/reader/feature/read/**`
- `docs/parity/steps/M0-S7c-evidence.md`
- `docs/parity/STEP-LEDGER.md`、`docs/parity/DEVIATIONS.md`
- `out/m0-s7c-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `android/app/src/main/AndroidManifest.xml`（本步不需要动）
- `scripts/verify-verbatim.sh`
- `/tmp/ref/**`、`_legacy/**`、`docs/rebuild/**`
- 已完成的其他 feature

## 禁止事项

1. **不许跳 `TocActivity`** —— 规格要求 Compose 重写
2. **不许把「重启后」当「实时」**（S7b 的错误）
3. **不许把推测写成结论**（S7b 的错误）
4. **变异测试必须真的变红**（S7a 的错误）
5. 不许改引擎
6. 不许 `git push`，不许转交会话

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew`（**cwd = `android/`**） |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |

## 现有资产

- `ReadActivity` —— 42 个回调已实现，状态 A/B/C + 引导可用
- `ReaderMenuOverlay` / `ReaderStyleSheet` / `ReaderGuideOverlay`
- `ConfigChannel`（14 个通道，已逐行核实）
- `ReaderStyleModels`（五种翻页 / 六主题 / 四个 Metric）

## 基线数据

- 书架 1 本：修真 / **105 章**
- 当前：`readStyleSelect=1`（预设1/白）、`themeMode=2`（夜间）、`textSize=17`
- 读到 `durChapterIndex=0`、`durChapterPos=325`
