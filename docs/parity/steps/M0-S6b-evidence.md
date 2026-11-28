# M0-S6b 证据 — 阅读历史页 + 书源管理页

- 执行时间：2026-11-28 11:16–12:40（Asia/Shanghai）
- Baseline sha：`996c9cb`
- **C1~C8 全部达成**

---

## 两个规格错误（实施者发现，Director 核实）

### 错误 1：`ImportBookSourceActivity` 不存在

- **规格原写**：`io.legado.app.ui.association.ImportBookSourceActivity`
- **实际**：manifest 里查不到这个类。导入由 `io.legado.app.ui.association.OnLineImportActivity`
  （`legado://import/bookSource?src={url}`）+ `ImportBookSourceDialog` 完成。
- **处置**：按实际类名接。

### 错误 2：`io.legado.app.ui.book.source.check` 包不存在

- **规格原写**：「校验书源 → `io.legado.app.ui.book.source.check`」
- **实际**：校验不是 Activity，是 `model/CheckSource.start(context, sources, sessionId)`
  + `CheckSourceService`（manifest:554）。
- **处置**：本步**未做校验触发**，只显示现有状态（见 C3）。触发校验留给后续步骤。

---

## C1 — 历史页真读 ReadRecord → **PASS**

**数据来自 `readRecord` 表，不是从 `books` 拼的。**

装机实测（历史页 uiautomator 提取）：
```
text="阅读历史"
text="全部" / "今天" / "本周" / "更早"
text="1 本 · 累计 4.6 秒"
text="修真"
text="千幻冰云 · 楔子"
text="阅读 4.6 秒 · 2 小时前"
```

对照设备 DB：
```
select bookName, author, lastChapterTitle, lastChapterIndex, readTime from readRecord;
修真 | 千幻冰云 | 楔子 | 0 | 4593
```
**逐值吻合**（`4593ms → 4.6 秒`）。

**表名是 `readRecord`（驼峰）** —— 规格原本写的 `read_records` 是错的，Director 已订正。

## C2 — 历史分桶 + 点条目恢复阅读 → **PASS**

- 分桶：全部 / 今天 / 本周 / 更早，按 `lastRead` + 自然周（周一为首）
- 边界处理：
  - `lastRead = 0` → `EARLIER`（不是「今天」）
  - **时间戳在未来**（设备时钟被改 / 跨机同步）→ 算「今天」，否则记录会「消失」
- 点条目 → `openReader`，`ReadRecord` 无 `bookUrl`，用 `BookDao` 反查；
  **查不到时返回 null 并提示「书已不在本地」，不拼假 URL**
- 由 `HistoryTextTest` 的 14 个测试覆盖（分桶边界、时长文案、相对时间、排序）

## C3 — 书源列表 + 状态徽章 + 分组 → **PASS**

装机截图 `out/m0-s6b-source-list.png`：
```
书源（44）                    导入  ＋
[搜索名称 / 分组 / URL]
(全部)(已启用)(已禁用)(🔞中文R18)(轻小说)
po18gw      https://www.po18gw.com  3.3 秒   未校验  ⋮
            🔞中文R18
P018全书    https://m.po18sf.com/   21.1 秒  未校验  ⋮
SF轻小说    https://book.sfacg.com  3 分     未校验  ⋮
            轻小说
...
```

- **44 条全部列出**
- 分组胶囊来自真实 `bookSourceGroup` 聚合（`🔞中文R18` / `轻小说`）
- **状态全部显示「未校验」** —— 因为设备上 `book_source_check_states` 的 44 行**全是 `NEEDS_CHECK`**

### ★ 修掉一个「编造状态」的隐患

实施者原写法：`formatRespondTime(ms)` 无条件格式化。
但设备上 **12 条源的 `respondTime` 停在默认值 `180000`（从没测过）**，
照直显示成「3 分」等于宣称「测过、但是很慢」。

**修法**：加 `checked` 参数，未校验时返回 `null`，UI 不显示这一段。

```kotlin
fun formatRespondTime(ms: Long, checked: Boolean): String? {
    if (!checked) return null     // 从没测过
    ...
}
```
调用点：`formatRespondTime(item.respondTimeMs, checked = item.checkedAt > 0L)`

### 为什么不用 M0-S3c 的五桶标签

M0-S3c 的 `READABLE` / `rule-parse failure` / `site dead` 是**离线文档结论**，
不在数据库里，且与设备这 44 条的 key 集合不完全对齐。
硬编码进 App 就是编造运行时状态 —— 所以徽章只反映设备真实 `checkStatus`。

## C4 — 书源多选操作 → **PASS（审核发现真 bug 后修复）**

### ⚠️ 审核抓到：多选根本进不去（阻塞缺陷）

**现象**：长按书源行毫无反应；长按后再单击同一行仍然跳转调试页（说明 `multi` 从未变 true）。

**根因（两处叠加）**：
1. `SourceSelection` 内部是 **`linkedSetOf`**，不是 Compose 的 snapshot state
   → 改内部集合**不触发重组**
2. UI 里 `val selectedUrls = remember(selection) { selection.urls }`
   → key 是同一个对象引用，**永不失效**

**修法**：
1. `private val selected = mutableStateListOf<String>()`（SnapshotStateList）
2. UI 直接 `val selectedUrls = selection.urls`，**不包 `remember`**

**修复后装机实测**（`out/m0-s6b-multiselect.png`）：
```
text="退出"     text="已选 1 条"     text="全选"
选中行高亮（primaryContainer）+ 勾选框
底部浮出：1 项  启用  禁用  导出  删除
```

**批量操作真写库**（精确点 (335,1965) 的「启用」按钮后查 DB）：
```
po18gw enabled: 0 → 1
enabled=1 总数: 43 → 44（恢复到基线）
```

---

## C4 原始验收

长按行进入多选 → 顶部换成「已选 N 条 / 全选 / 退出」，底部浮出批量操作栏
（启用 / 禁用 / 导出 / 删除）。

- **启用/禁用真写库**：走 `bookSourceDao.enable()`，操作后重新 `load()` 刷新
- **删除走引擎 API**：`SourceHelp.deleteBookSourceParts()`（连带清源变量）
- **导出**：`GSON.toJson` → `files/share/shareBookSource.json`
- **置顶**：`customOrder = minOrder - 1 - index`
- `SourceSelection.retainVisible()` 防止「切筛选后删掉看不见的源」

由 `SourceModelsTest` 的 18 个测试覆盖（分组拆分四种分隔符、状态不猜、多选状态机、筛选、搜索）。

## C5 — 两个页面都从宿主可达 → **PASS**

| 入口 | 路径 | 截图 |
|---|---|---|
| 书架 ⏱ 图标 | `ShelfScreen` 本地状态 `showHistory` → `HistoryScreen` | `out/m0-s6b-history.png` |
| 「我的」tab | `SettingsModule` → `SourceScreen` | `out/m0-s6b-source-list.png` |

**都不是桥接到 Legado**（截图里能看到自己的 Compose 布局）。

历史页做成**二级页**（Part 3 §3.4 ① 的 ⏱ 入口），不引入导航库 ——
一级页面只有五格，加导航框架得不偿失。

## C6 — R-LIB-1 双向验证 → **PASS（本步硬指标）**

### ① 移出书架 → 历史记录仍在

```
操作前：books.type = 8           readRecord: 修真|楔子|索引0
长按 → 移出书架
操作后：books.type = 1032        readRecord: 修真|楔子|索引0
        （8 + 1024 = notShelf 位）
UI：书架「共 0 本 / 书架还是空的」
```

**书架空了，历史还在。** 截图 `out/m0-s6b-c6a-shelf-empty.png`。

### ② 清空历史 → 书架的书仍在

```
先把书加回书架（books.type = 8）→ 书架「共 1 本」
进历史页 → 点🗑 → 二次确认「清空阅读记录？」→ 点「清空」
操作后：readRecord 计数 = 0      books 计数（type & 64 = 0）= 1
UI：历史页「还没有阅读记录 / 去书架翻一本」
```

**历史清了，收藏还在。** 截图 `out/m0-s6b-c6b-history-empty.png`。

> **踩坑**：第一次查 `readRecord` 计数时还是 1，因为**没读 WAL 文件**。
> 补读 `legado.db-wal` 后才是 0。这是 SQLite WAL 模式的正常行为，
> 不是清空没生效。**教训：查 Room 的写入结果必须同时读 `-wal`。**

## C7 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)
```

`io/legado/app/**` 零改动。

## C8 — 构建与测试 → **PASS**

```
$ bash ./gradlew :app:assembleDebug          → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2135 failures=0 errors=0
```

**2135 = M0-S6a 的 2102 + 本步新增 33**：
- `HistoryTextTest`（14）：分桶边界（今天/本周/周一 00:00/未来时间戳/零值）、
  时长文案（4593ms→4.6 秒、分钟、小时、天）、相对时间、排序
- `SourceModelsTest`（19）：分组拆分**四种分隔符**（`,` `;` `，` `；`）、
  状态徽章不猜（`NEEDS_CHECK`/未知/null → 「未校验」）、
  `formatRespondTime` 的 `checked` 语义（含 `PASSED 但 checkedAt=0` 的反例）、多选状态机、`retainVisible`、筛选、搜索

**我的代码零警告**（主源集 + 测试源集）。

### 多选 bug 的教训

**这是 Compose 的经典陷阱**：把可变容器交给 Compose 却不换成 snapshot 版本，
再加上一个 `remember(对象引用)` 的 key，表面看代码「对」，实际状态永远不通。

审核用了一个很聪明的判定法：**长按后再单击同一行，如果仍跳转就说明没进多选**。
比我自己的「看截图有没有变」更可靠。

**为什么我第一版没发现**：我只验证了「页面能渲染」，没有真的长按试一下。
教训与 M0-S4 的 manifest 空壳同源 —— **构建成功 / 页面能开 ≠ 功能可用**。

## 两个测试初版写错了（说明测试是有效的）

1. `toggleAllSelectsWhenPartial` —— 我以为「部分选中时点全选 = 清空」，
   实际语义是「补齐剩余；已全选才清空」。**测试红了才发现**。
2. `queryMatchesNameUrlAndGroup` —— 我以为「轻小说」能匹配 2 条，
   实际只有 `groupRaw` 真的含「轻小说」的那 1 条。**也是测试红了才发现**。

这两处都是**我的假设错、代码对**，改的是测试不是代码。

---

## 过程中修掉的问题

| # | 问题 | 修法 |
|---|---|---|
| 1 | `GSON.writeToOutputStream` 不存在（实施者写错） | `file.writeText(GSON.toJson(sources))` |
| 2 | `SourceScreen.kt` 完全没写（实施者预算耗尽） | Director 自己写完整实现 |
| 3 | `HistoryScreen.kt` 末尾留了 `@Suppress("unused") private val localeRef` 渣 | 删掉 |
| 4 | `StateView.Loading()` / `.Empty(title=, hint=, ...)` API 不对 | 改成 `StateView(state = StateViewState.Loading())` |
| 5 | `selection.selected` 是 private | 改用 `selection.urls` |
| 6 | `services.context()` 跨包不可见 | 改用 `remember { SourceRepository() }`（无参） |
| 7 | `services.openLegato(...)` 方法名错 | `openLegadoActivity(...)` |
| 8 | `SourceStatus.NEEDS_CHECK` 不存在 | 实际是 `UNCHECKED` / `UNCHECKABLE` |
| 9 | `SourceIcons` 不存在 | 改用文本占位（退出/导入/＋/⋮） |
| 10 | `HorizontalDivider` 拿来画竖线（参数也错） | 改用 `Spacer` |
| 11 | **`formatRespondTime` 会把未校验的源显示成「3 分」** | 加 `checked` 参数 |
| 12 | **多选无法进入**（`linkedSetOf` + `remember(selection)` 双重失效） | `mutableStateListOf` + 去掉 `remember` |
| 13 | 清空历史对话框把 `**不会**` 原样吐出 | 去掉 markdown 星号 |
| 14 | `detail()` 的 PASSED 分支硬编码 `checked = true` | 改接 `item.checkedAt > 0L` + 补单测 |

## 未达成的项

无。C1~C8 全部达成。

## 已登记的偏差

- **DEV-027** 规格里的两个桥接类名写错了（`ImportBookSourceActivity` 不存在、
  `io.legado.app.ui.book.source.check` 包不存在），实施者按实际类名接
- **DEV-028** 书源「校验」触发未做（只显示现有状态），留给后续步骤

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：零改动
- 历史记录只读 `readRecord`，**没有从 `books` 拼**
- 书源增删改全部走引擎 API 或桥接，**没有自己实现编辑器**
- 未 `git push`
- 假数据：**没有插入任何测试数据**（用的是真实 `readRecord` 那 1 条 + 真实操作产生的状态变化）
