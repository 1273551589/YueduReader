# M0-S3 拆解方案（Director 决策，2026-11-27）

## 为什么必须拆

1.2-A.2 要求逐字复制的内核规模（实测）：

| 层 | 文件 | 行数 |
|---|---|---|
| `data/entities` | 49 | 3,982 |
| `data/dao` | 25 | 2,513 |
| `data/AppDatabase.kt` | — | — |
| `model/analyzeRule` | 13 | 4,129 |
| `model/webBook` | 6 | 2,074 |
| `help/http` | 19 | 3,607 |
| `help/source` | 7 | 951 |
| `help/book` | 14 | 2,858 |
| `help/config` | 9 | 3,623 |
| `help/coroutine` | 4 | 362 |
| `help/storage` | 10 | 2,580 |
| `utils` | 108 | 12,331 |
| `constant` | 14 | 909 |
| `lib` | 95 | 8,648 |
| `ui/book/read/page` | 43 | 11,755 |
| `ui/book/read/page/delegate` | 7 | 1,390 |
| `ui/book/read/page/provider` | 11 | 4,171 |
| `ui/book/read/page/entities` | 13 | 2,162 |
| `ui/book/read/config` | 21 | 4,497 |
| `service` | 25 | 8,737 |
| **合计** | **≈ 494** | **≈ 81,000** |

1.8-B 的步骤上限是 **≤8 文件 / ≤1 个 Gradle 模块**。81,000 行的复制显然不是一步能做完的，也不是一个 Reviewer 能审的。

## 关键结构判断（实测得出）

内核层对 `io.legado.app.*` 内部包的 import 有 **1006 处**；外部依赖集中在 room / kotlinx-coroutines / gson / chromium-cronet / rhino / androidx。

**结论：内核是耦合整体，不能按功能横切挑着复制。** 必须"整块搬入 + 按编译依赖分阶段解锁"，而不是"先搬 analyzeRule 再搬 webBook"。任何试图拆开挑的做法都会立刻撞上未解析的符号。

## 拆分方案

### M0-S3a — 工程骨架 + 内核整块搬入（编译通过即止）
- 建新工程 `android/`：根 `build.gradle.kts`、`settings.gradle.kts`、`gradle/libs.versions.toml`、`gradle.properties`、`local.properties`。**所有版本号照抄 Legado**（Gradle 8.14.4 / AGP 8.13.2 / Kotlin 2.4.20 / KSP 2.3.12 / Room 2.8.4 / compileSdk 36 / minSdk 26）。
- 模块划分按 1.4-7 的单向依赖：`:app` → `:feature:*` → `:core:*`。
- 把 1.2-A.2 列出的内核层**整块复制**进 `:core:legado`（Gradle 模块可以自己定，但**源文件保持 `io.legado.app.*` 包名不变、内容不改**）。
- 目标：`:core:legado:assembleDebug` 编译通过。**不要求跑到任何 UI**。
- 这一步骤的验收 = 编译通过 + 逐字复制核验（用 SHA-256 对每个复制文件与 `/tmp/ref` 原文件比对，**必须 100% 一致**）。

### M0-S3b — 最小可运行宿主（跑通一条链路）
- 建一个最小的 Activity，能：导入一条书源 JSON → 搜索关键词 → 拿到书籍列表 → 点开详情 → 拿目录 → 拿到第一章正文。
- **不写 UI 层**（用最朴素的 Compose/TextView 即可，本步骤不做设计）。
- 日志输出每个阶段的入参/出参（对应 4.0 第 3 条）。
- 验收：logcat 里能看到 `search → bookInfo → toc → content` 四阶段成功，且正文 >50 字、不含"上一章/下一章"。

### M0-S3c — 43 源首轮回归（暴露真实差距）
- 载入 `sources/` 里的 43 条源，跑 `SourceLedgerTest`，产出五桶分布（READABLE / needs webView / needs Packages.* / rule-parse failure / site dead）。
- 与 M0-S2 的 oracle APK 同源同词对账。
- 这一步**大概率会 FAIL**，这是预期的 —— 它的目的是给出真实的失败分布，而不是通过。FAIL 后走诊断者。

## 为什么按这个顺序

- **S3a 先编译通过**：没有编译通过就没有任何可测量的事实。先搬再修，比边搬边改更容易保证"逐字复制"这个核心约束。
- **S3b 再跑一条链路**：证明内核不是"编译过但跑不起来"的空壳。
- **S3c 最后暴露差距**：43 源测试是唯一能证明"引擎真的对"的手段，但它必须建立在 S3a+S3b 之上。

## 必须记录

- `docs/parity/core-copy.md`：Legado 原文件 → 我们文件 → SHA-256 → 状态（逐字复制 / 有偏差+原因）。
- 任何一行偏离都要进 `docs/parity/DEVIATIONS.md`。

## 风险与预案

| 风险 | 预案 |
|---|---|
| 内核依赖 Legado 的 `base/`（Activity/Fragment 基类） | 一并复制 `base/`，不重写 |
| Room schema 迁移 | 复制 `app/schemas/` 全量，`room.schemaLocation` 指向它；**保持版本号和迁移不动** |
| Cronet 构建脚本依赖 | 照抄 `download.gradle` + `cronet-loader.gradle`（含那个 SHA-256 校验），不许绕 |
| 81,000 行复制出错 | 用 `rsync`/`cp -R` 整目录搬，**不许手抄**；复制后用 SHA-256 全量比对 |
| `ui/book/read/*` 依赖 Legado 的 XML 布局与主题 | 阅读器单独一步（M0-S7），S3a 先不搬 `ui/book/read/*` |
