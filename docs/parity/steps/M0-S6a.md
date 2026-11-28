# M0-S6a — 书架页（Compose 落地第一次真页面）

- 步骤类型：**第一个真正的产品页面**
- Baseline sha：`41a07cc`（分支 `rebuild`）
- 前置：M0-S5 PASS

## 为什么把 M0-S6 拆成三段

M0-S6 原本是「书架 / 历史 / 书源管理 / 设置」四页。M0-S5 的实施者在调研阶段就把预算耗尽了，
四页一次做完几乎肯定做不完。按 1.8 的分步原则拆成：

| 子步骤 | 内容 |
|---|---|
| **S6a（本步）** | 书架页 + **还 DEV-018 与 DEV-019 两笔债** |
| S6b | 历史页 + 书源管理页 |
| S6c | 设置页 + 全链路验收 |

## 本步骤必须还的两笔债（M0-S5 挂的）

### DEV-018 — 初始化迁移

M0-S5 的 `HostActivity` 只补了隐私协议。以下仍在 `MainActivity.onPostCreate()`：

```kotlin
privacyPolicy()      // 已在 HostActivity 补
upVersion()          // 版本更新日志
setLocalPassword()   // 本地密码
notifyAppCrash()     // 崩溃通知
backupSync()         // 备份同步
// 还有：书源/书籍自动更新
```

**S6a 必须做的**：
1. 逐个读这 5 个方法的实现，判断**哪些需要 App 级初始化、哪些可以在 HostActivity 首次进入时跑**
2. 在 `HostActivity` 里补跑（**用一个 `HostInitializer` 类集中，不要散落**）
3. **加幂等保护**（只跑一次，用 `LocalConfig` 的 flag 或 `AtomicBoolean`）
4. 写清楚「为什么这个放这里、那个不放」的判断依据

**特别注意**：`upVersion()` / `backupSync()` 是 `suspend` 且带 UI（弹对话框），
    直接搬到 HostActivity 可能造成启动卡顿或异常弹窗。
    **若判断某个不适合搬，如实说明并登记 DEV，不要硬塞。**

### DEV-019 — 底栏滚动隐藏

M0-S5 因为「内容区无可滚动列表」没做。**S6a 的书架页是 `LazyVerticalGrid`，有了**。

要求：
- 向下滚 > 160dp → 底栏下滑消失（0.2s 动画）
- 向上滚任意 → 底栏回来
- 用 `NestedScrollConnection` 或 `LazyGridState.firstVisibleItemScrollOffset` 驱动
- **实测**：滚动时截图对比底栏位置

## 目标

把 `shelf` 模块的桥接页换成**真正的 Compose 书架页**。

## 页面规格（源自 Part 3 §3.4 ① + Legado `ui/main/bookshelf`）

```
┌──────────────────────────────┐
│ 书架              🔍  ⏱  ⋮   │  ← 标题 + 三个图标按钮
│ (全部)(最近)(分组A)(+分组…)   │  ← 分组胶囊 tab，可横滚
│ ▢ 网格 / ≡ 列表                │  ← 布局切换
│ ┌──┐ ┌──┐ ┌──┐               │
│ │cv│ │cv│ │cv│  3 列封面网格   │
│ │  │ │  │ │  │  右上角未读徽章  │
│ └──┘ └──┘ └──┘               │
│ 书名  书名  书名               │
│ 读到第12章 · 有更新            │
└──────────────────────────────┘
        [ 悬浮胶囊底栏 ]
```

### 关键行为

| 行为 | 要求 |
|---|---|
| 数据源 | **真实从 Room 读**（`BookDao`），不许造 mock |
| 分组 tab | 读 `book_groups` 表；「全部」始终第一；点分组过滤 |
| 网格/列表切换 | 切换立即生效；状态要 `rememberSaveable` |
| 封面 | 用 `Book.displayCover`；加载失败/为空显示占位 |
| 未读徽章 | `totalChapterNum - durChapterIndex - 1 > 0` 时显示数字；0 则不显示 |
| 副标题 | `读到第N章` 或 `未读`；`latestChapterTime > durChapterTime` 时加「· 有更新」 |
| 点书 | `HostServices.openReader(bookUrl, durChapterIndex)` |
| 长按 | 弹菜单：加入书架/移出书架（已在书架的书显示后者）、复制链接 |
| 空状态 | 图标 + 一句话 + **可操作按钮**（「导入书源」→ 打开 Legado 书源管理） |
| 搜索/历史/更多 三个图标 | 能点，跳对应页（历史页是 S6b，链接暂桥接到 Legado；搜索桥接到 SearchActivity；更多弹菜单） |

## 验收标准

### C1 — 书架页真的从 Room 读书
- `ShelfModule` 的 route content 换成真的 `ShelfScreen`
- 数据来自 `AppDatabase` 的 `BookDao`
- **必须证明不是 mock**：改装机前书架是「修真」1 本，页面必须显示「修真 / 千幻冰云」

### C2 — 网格/列表 + 分组 + 未读徽章
- 网格 3 列（或自适应），列表是「左封面 + 右信息」
- 分组 tab 真实读 `book_groups` 表
- 未读徽章按 `totalChapterNum - durChapterIndex - 1` 计算

### C3 — 点书真的进阅读器
- `HostServices.openReader(...)` 真的打开 Legado `ReadBookActivity`
- 装机实测：点「修真」→ 进阅读器 → 显示章节内容

### C4 — **DEV-019 底栏滚动隐藏（本步硬指标）**
- 向下滚底栏消失、向上滚回来
- **实测证据**：滚动前后各一张截图，底栏位置明显不同
- 若书架书太少滚不动，**临时在 DB 里插入若干本假书**（或调整网格为 2 列让内容超屏），
  测完删掉。**必须真做，不许推理。**

### C5 — **DEV-018 初始化迁移**
- 新建 `HostInitializer`（或等价），集中处理 `upVersion` / `setLocalPassword` / `notifyAppCrash` / `backupSync`
- 幂等（只跑一次）
- **每个方法的处置（搬/不搬）都要在证据里写明判断依据**
- 启动时没有异常弹窗、没有 ANR（`logcat` 无 FATAL / ANR）

### C6 — 长按菜单 + 空状态
- 长按弹菜单（加入/移出书架、复制链接），真的能操作
- 空状态：把书移出书架到 0 本 → 显示空状态 + 按钮 → 点按钮真的能进书源管理

### C7 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动（**书架的读写必须通过 DAO/引擎 API，不许改引擎**）
- Legado 自己的 MainActivity 仍可解析（防 M0-S4 那个空壳坑）

### C8 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest` 全绿
- 我的代码零警告
- 新增至少 2 个单元测试（建议：未读徽章计算、副标题文案生成）

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/modules/ShelfModule.kt`
- `android/app/src/main/java/com/ayanami/reader/feature/shelf/**`（新包）
- `android/app/src/main/java/com/ayanami/reader/host/HostInitializer.kt`（新）
- `android/app/src/main/java/com/ayanami/reader/host/HostActivity.kt`（接入 initializer）
- `android/core/design/**`（如需给 `FloatingNavBar` 的 `visible` 接上滚动状态）
- `android/app/src/test/java/com/ayanami/reader/**`
- `docs/parity/steps/M0-S6a-evidence.md`
- `docs/parity/STEP-LEDGER.md`
- `docs/parity/DEVIATIONS.md`
- `scripts/verify-verbatim.sh`（如需，保持纯新增校验）
- `out/m0-s6a-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `/tmp/ref/**`
- `_legacy/**`、`docs/rebuild/**`
- `docs/parity/{source-distribution-m0,source-ledger-ledger43,oracle-diff-m0c,dev-sfacg,m0s4-tokens}.md`
- `docs/parity/steps/M0-S1*.md` ~ `M0-S5*.md`

## 禁止事项

1. 不许改引擎。书架读写用 `AppDatabase` / `BookDao` / `Book`（都是引擎的**公开 API**，只调用不修改）。
2. 不许造 mock 数据充数 —— **必须读真实 Room**。
3. C4 的滚动隐藏**必须实测**，不许推理。
4. 不许 `git push`，不许转交会话。
5. DEV-018 若判定某项不能搬，要写明理由，不许静默跳过。

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须显式设）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew` |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |

## 引擎 API 速查（已核实）

```kotlin
// 数据库
val db = AppDatabase.getInstance(context)
// 有：flowBookshelfBooks() / flowAll() / flowByGroup(groupId)
// 注意 flowBookshelfBooks() 返回 BookshelfBook（字段少），
//      要 totalChapterNum / latestChapterTitle / durChapterIndex 用 flowAll() 或 flowByGroup(0)

// Book 关键字段
book.bookUrl / name / author / displayCover
book.totalChapterNum / durChapterIndex / durChapterTitle / latestChapterTitle
book.latestChapterTime / durChapterTime
book.group / isNotShelf

// 打开阅读器（HostServices 已有）
services.openReader(bookUrl, chapterIndex)
```

**先读 `BookDao.kt` 确认每个 query 的真实返回类型，不要照抄上面的猜测。**
