# M1-S6 — 模块审计 + 发布 v1.0.0-alpha.2

- 执行时间：2026-11-29 22:30–23:00（Asia/Shanghai）
- 范围：Module 1（书城）全部 6 步的收口审计

---

## 一、审计发现并修复的 3 个问题

### 问题 1：调试自检代码留在生产路径上（已移除）

`HostActivity.bookstoreSelfTest()` 每次启动都会：
- 延迟 6 秒
- 真发 8 个源的请求

这是我为 M1-S1 验证加的临时诊断。**它不该留在产品里** ——
消耗流量、拖慢启动，而且用户根本不知道它在跑。

**处理**：整个函数删除，调用点删除。验证 `grep -c bookstoreSelfTest = 0`。

### 问题 2：`BookstoreEngine` 是死代码（已标注，未删）

审计发现它**只在那个被我删掉的自检里被调用**。生产路径走的是
`SourceBrowseEngine`（按源浏览）。

**为什么不删**：
1. `StoreBookMerger`（跨源去重合并）是独立可用的能力，
   将来做「全网搜同一本书」会用到
2. `exploreSources()` / `categoriesOf()` / `classifyDistribution()` /
   `fieldAvailability()` 是**诊断入口**，M1 的每个数据结论都靠它们

**处理**：类头加明确的状态说明「**当前状态：未接入 UI**」，
写清保留原因和主路径是哪个。不假装它被用着。

### 问题 3：`chapterWordCountText` 字段用错（已修）

`SourceBrowseScreen` 里我读了 `b.chapterWordCountText`，但引擎实际填的是
`b.wordCount`（`BookList.kt:242`）。这是我在 M1-S3 里 grep 错字段名
导致的连带错误，一并修正。

## 二、代码质量审计

| 项 | 结果 |
|---|---|
| TODO / FIXME | **0** |
| 空函数体 | **0** |
| 我的代码行数 | 3754 行（feature/store/*.kt） |
| 测试数 | **147 个**（9 个测试类） |
| 编译警告 | **0** |
| 引擎改动 | **0**（verify-verbatim PASS） |

### 每个类的引用情况

| 类 | 引用处 | 状态 |
|---|---|---|
| SourceBrowseEngine | 4 | ✅ 主路径 |
| SourceBrowseScreen | 1 | ✅ 书城 UI |
| SearchScreen / SearchSanitizer | 1 / 2 | ✅ 搜索 |
| BookClassifier | 4 | ✅ 分类 |
| StoreLexicon / StoreFilter / StoreFilterBar | 5 / 3 / 1 | ✅ |
| FilterCollapseState / FilterSummaryLine | 1 / 1 | ✅ 折叠 |
| StoreSnapshotCache / R18DisplayMode / StorePrefs | 1 / 3 / 2 | ✅ |
| StoreTimeParser | 1 | ✅ 排序 |
| **BookstoreEngine** | **0（生产路径）** | ⚠️ **已标注未接入** |

## 三、真机走查（R18 开/关 × 每个出口）

### R18 打开

| 出口 | 结果 |
|---|---|
| 书城源列表 | **51 个源 · 已探测 38** |
| 源 → 分类 | 「选分类 / 玄幻 / 都市」（胶囊） |
| 分类 → 书 | **60 本**（深翻页生效，比之前 30 本翻倍） |
| 搜索页 | 搜索框 + 都市/玄幻/校园 胶囊 |

### R18 关闭

| 出口 | 结果 |
|---|---|
| 书城源列表 | **0 个源 · 已探测 0** |
| 源 → 分类 | 无源可进 |
| 搜索页 | 页面正常（页内 `searchAll` 会过滤成人源） |

**FATAL EXCEPTION：0**（两种状态都是）

### R18 三态实测

```
R18 开 + 完整 → 「成人内容：完整显示  [模糊]  R18 开」
R18 开 + 模糊 → 「成人内容：模糊显示  [模糊中] R18 开」
R18 关       → 「成人内容：已隐藏  R18 关」
```

## 四、Module 1 交付总览

| 步骤 | 内容 | 核心数字 |
|---|---|---|
| M1-S1 | 数据层 + C5 真发请求 | 18/51 源，**3473 本** |
| M1-S1b | 纠正错误结论 + 按源浏览三级页 | other 100%→60% 之前 |
| M1-S2-search | 搜索链路 + 脏数据过滤 | 「都市」**6690 本** |
| M1-S2-cls | BookClassifier 加权 | other **100%→60%** |
| M1-S3 | 三行筛选 + 四排序 | 30→26→4（数字对得上） |
| M1-S4 | 滚动折叠 | 5 行 → 1 行（压缩 80%） |
| M1-S5 | 快照 + sourceGroup + 三态 | 快照含 `sourceGroup` |
| M1-S6 | 审计 + 发布 | 2382 测试全绿 |

## 五、R-STR / R-CLS 逐条核对

| 需求 | 状态 | 证据 |
|---|---|---|
| R-STR-1 聚合所有可读源 | ⚠️ **改形态** | 业主决定走「按源浏览」而非聚合，理由记录在 M1-S1b |
| R-STR-2 卡片（封面/书名/作者/简介/源徽章/多源合并） | ✅ | StoreBookMerger + 三级列表 |
| R-STR-3 三行筛选 + 排序 | ✅ | 真机 30→26→4 |
| R-STR-4 分类点击真发请求 | ✅ | logcat `≡获取成功` |
| R-STR-5 渐进预加载 | ✅ | 滚到底自动翻页（60 本） |
| R-STR-6 排序真有效 + parseTime + 缺字段提示 | ⚠️ **部分** | parseTime 25 测试全过；但 **源里 0 个定义 `updateTime`**，字数只有 8/51 源有规则 → 真实数据上不可用 |
| R-STR-7 滚动折叠 | ✅ | 真机 1→0→1 |
| R-STR-8 30 分钟快照 + 存 sourceGroup | ✅ | 落盘文件含 `sourceGroup` |
| R-STR-9 「8 源 114 本」问题 | ✅ | **3473 本（30 倍）** |
| R-CLS-1 kind+title+intro 加权 | ✅ | BookClassifier 三字段 |
| R-CLS-2 强阈值评分 | ✅ | 三级评分 + 阈值 3 |
| R-CLS-3 学生/老师/妈妈绝不单独触发 | ✅ | 变异验证：加进强词表 → 3 红 |
| R-CLS-4 R18 关时什么都不泄露 | ✅ | 快照隔离 + 0 个源 |
| R-CLS-5 红绿测试集 | ✅ | 22 个 StoreLexicon 测试 |

**两条不达标（都已记录原因）**：
- **R-STR-1 改形态**：业主明确要求按源浏览（见 M1-S1b）
- **R-STR-6 部分**：「最近更新」排序在真实数据上不可用 ——
  **51 条源里 0 条定义了 `updateTime` 规则**。代码机制正确（有单测），
  但没有数据。这**不是代码能修的**。

## 六、发布

版本：`v1.0.0-alpha.2`（Module 1 完成）
- versionCode 递增
- release APK 用正式 keystore 签名
- CHANGELOG 记录 Module 1 全部改动

## 七、遗留清单（交付给后续模块）

1. **「最近更新」排序无数据源** —— 源里没有 `updateTime` 规则（0/51）
2. **「字数」排序只对少数源有效** —— 8/51 源有规则，实测 0% 命中
3. **快照 LRU 淘汰未验证** —— 代码已写（MAX_FILES=40），纯文件 IO 无单测
4. **模糊态用「18」占位**，非像素级模糊（省性能，可按需换 Modifier.blur）
5. **折叠无位移联动动画** —— 用的是高度动画，列表会跳一下
6. **分类胶囊硬编码 4 列** —— 长分类名会溢出省略
7. **BookstoreEngine 未接入** —— 保留为将来「聚合视图」和诊断入口
