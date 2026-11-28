# M0-S6b — 历史页 + 书源管理页

- Baseline sha：`996c9cb`（分支 `rebuild`）
- 前置：M0-S6a PASS

## 目标

把 `shelf` 的历史入口、以及 `settings` 的书源管理入口，换成真的 Compose 页面。

## ⚠️ 规格的硬要求（R-LIB-1，P0）

> **Shelf ≠ reading history**. Shelf: grid/list, groups, pin, unread badge, update check, arrange.
> History: auto-recorded, resume, clear.
> **Clearing history never loses favorites; removing from the shelf never loses progress.**

这条会作为 **C6 的核心验收**：两个操作必须**互不影响**。

## 页面 A：阅读历史（Part 3 §3.4 ① 的 ⏱ 入口）

```
┌──────────────────────────────┐
│ 历史              🔍    🗑    │  ← 标题 + 搜索 + 清空
│ (全部)(今天)(本周)(更早)       │  ← 时间范围胶囊
│ ┌──┐ 书名                     │
│ │cv│ 作者 · 读到第N章          │
│ └──┘ 阅读 12 分钟 · 3 小时前   │
│ ┌──┐ ...                     │
└──────────────────────────────┘
```

### 数据源（已核实）
```kotlin
// ReadRecordDao
flowBooks(): Flow<List<ReadRecordBook>>       // 历史列表
search(searchKey: String): List<ReadRecordShow>
delete(vararg record: ReadRecord)
// ReadRecord 字段
bookName / author / displayBookName / displayAuthor
readTime        // 累计阅读毫秒
lastRead        // 最后阅读时间戳
lastChapterTitle / lastChapterIndex / lastChapterPos
coverUrl
```

### 行为
| 行为 | 要求 |
|---|---|
| 分组 | 全部 / 今天 / 本周 / 更早（按 `lastRead` 分桶） |
| 点条目 | **恢复阅读**：`openReader`（需要 bookUrl —— 注意 `ReadRecord` 没有 bookUrl，要用 `BookDao.getBook` 反查，或读 `lastChapterIndex` 直接开） |
| 清空 | 二次确认 → `delete(*all)` → 列表变空 |
| 空状态 | 图标 + 「还没有阅读记录」+ 按钮（回书架） |

### 关键约束
**历史记录只来自 `ReadRecord`，不许从 `Book` 表拼**。这是 R-LIB-1 的语义：
一本书从书架移除了，它的历史**还在**。

## 页面 B：书源管理（Part 3 §3.4 ⑨）

```
┌──────────────────────────────┐
│ 书源 (44)          🔍  ＋  ⋮ │
│ (全部)(R18)(失效)(分组…)      │  ← 状态/分组胶囊
│ ☑ 名称              [正常 ✓] ⋮│  ← 状态徽章；⋮ = 编辑/调试/校验/置顶/删除
│   https://…   1.2s           │
│   ✗ 目录阶段失败 · ruleToc.chapterList 为空│ ← 点名具体字段（R-CHK-2）
└──────────────────────────────┘
 多选后底部条：启用 / 禁用 / 校验 / 导出 / 删除
```

### 数据源（已核实）
```kotlin
// BookSourceDao
flowAll(): Flow<List<BookSourcePart>>
flowSearch(key): Flow<List<BookSourcePart>>
flowGroupSearch(sourceGroup): Flow<List<BookSourcePart>>
flowEnabled() / flowDisabled() / flowExplore() / flowLogin()
// BookSource 字段
bookSourceUrl / bookSourceName / bookSourceGroup / bookSourceType
enabled / enabledExplore / enabledCookieJar / respondTime
```

### 行为
| 行为 | 要求 |
|---|---|
| 状态徽章 | 用 M0-S3c 的五桶口径：`READABLE` / `rule-parse failure` / `site dead` 等。**没有检查结果时显示「未校验」**，不要瞎猜 |
| 分组胶囊 | 从 `bookSourceGroup` 的真实值聚合（可能逗号分隔多组） |
| 多选 | 长按进入多选；底部条替换为操作栏（启用/禁用/校验/导出/删除） |
| 单项菜单 | 编辑（桥接 Legado）/ 调试（桥接）/ 校验（桥接）/ 置顶 / 删除 |
| 「＋」 | 桥接 Legado 的添加书源 |
| 空状态 | 图标 + 「还没有书源」+ 按钮（导入） |

### 关键约束
**书源的增删改全部桥接 Legado**（`BookSourceActivity` / `BookSourceDebugActivity` / `ImportBookSourceActivity`），
**不自己实现编辑器**。M0-S6b 只做「列表 + 筛选 + 多选操作 + 桥接入口」。

## 验收标准

### C1 — 历史页真读 ReadRecord
- 装机后历史页显示真实记录
- **必须证明不是从 Book 表拼的**：
  ```sql
  -- 设备 DB
  select bookName, author, lastChapterTitle, readTime from readRecord;
  select name from books;
  ```
  把一本书移出书架 → 历史记录**仍在**（这是 R-LIB-1 的核心）

### C2 — 历史分组 + 点条目恢复阅读
- 全部/今天/本周/更早 分桶正确（按 `lastRead`）
- 点条目真的打开阅读器并定位到 `lastChapterIndex`

### C3 — 书源列表 + 状态徽章 + 分组
- 44 个源全部列出
- 分组胶囊从真实 `bookSourceGroup` 聚合
- 状态徽章：**没有校验数据显示「未校验」**（不许编造状态）

### C4 — 书源多选操作
- 长按进入多选 → 底部换成操作栏
- **启用/禁用真的生效**：改 `enabled` 后查 DB 确认
- 删除真的生效

### C5 — 两个页面都从宿主可达
- 书架页 ⏱ → 历史页
- 「我的」tab → 书源管理
- **不是桥接到 Legado**，是自己的 Compose 页
- 截图证明

### C6 — R-LIB-1 的双向验证（本步硬指标）
```
① 清空历史 → 书架的书还在
② 移出书架 → 历史记录还在
```
两个操作都要实测，各一张截图。

### C7 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动
- Legado 的 `MainActivity` / `BookSourceActivity` 仍可解析

### C8 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest` 全绿
- 我的代码零警告
- 新增至少 4 个单元测试（历史分桶、书源分组解析、状态徽章文案、多选状态机）
- **必须 `--rerun-tasks` 跑一遍**（DEV-026 的教训）

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/feature/history/**`
- `android/app/src/main/java/com/ayanami/reader/feature/source/**`
- `android/app/src/main/java/com/ayanami/reader/modules/{HistoryModule,SourceModule}.kt`（如新增 tab）或改 `SettingsModule`
- `android/app/src/main/java/com/ayanami/reader/modules/ModuleCatalog.kt`（如新增模块）
- `android/app/src/main/java/com/ayanami/reader/feature/shelf/ShelfScreen.kt`（接入历史入口）
- `android/app/src/test/java/com/ayanami/reader/**`
- `docs/parity/steps/M0-S6b-evidence.md`
- `docs/parity/STEP-LEDGER.md`、`docs/parity/DEVIATIONS.md`
- `out/m0-s6b-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `/tmp/ref/**`、`_legacy/**`、`docs/rebuild/**`
- `docs/parity/{source-distribution-m0,source-ledger-ledger43,oracle-diff-m0c,dev-sfacg,m0s4-tokens}.md`
- `docs/parity/steps/M0-S1*.md` ~ `M0-S6a*.md`

## 禁止事项

1. **不许从 `Book` 表拼历史记录**（R-LIB-1 的语义核心）
2. **不许编造书源状态** —— 没有校验数据就显示「未校验」
3. 不许改引擎，书源增删改全部桥接
4. **测试结论必须 `--rerun-tasks` 验证**（DEV-026 教训：实施者曾假报 13/0/0）
5. 不许 `git push`，不许转交会话

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须显式设）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew`（**cwd 必须是 `android/`**） |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |

## 已知数据基线（供对照）

- 书架：1 本（修真 / 千幻冰云 / 105 章 / 读到索引 0）
- 书源：44 条
- **表名是 `readRecord`（驼峰，不是 `read_records`）**
- **已有 1 条真实记录**（Director 已核实）：
  ```
  bookName=修真 | author=千幻冰云 | lastChapterTitle=楔子 | lastChapterIndex=0
  readTime=4593(ms) | lastRead=1795829271720 | coverUrl=.../readRecordCovers/ff536b4a....cover
  ```
  所以 C1 **有数据可显示**，不需要造数据。
- 书源 44 条，分组只有两个真实值：`🔞中文R18`、`轻小说`
- **不许为了通过验收而手插假数据**（除非明确标注并清理）
