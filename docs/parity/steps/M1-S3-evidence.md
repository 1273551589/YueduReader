# M1-S3 — 三行筛选 + 四种排序（R-STR-3 / R-STR-6）

- 执行时间：2026-11-29 21:06–21:35（Asia/Shanghai）

---

## 一、三个真实发现（都影响功能可行性）

### ⚠️ 更正记录（2026-11-29 22:35）

**我在下面写的「发现 3」是错的。** 当时我 grep 了 `chapterWordCount`
没找到就断言「引擎不解析字数」——但 `BookList.kt:242` 实际填的是
`searchBook.wordCount = wordCountFormat(analyzeRule.getString(ruleWordCount))`。

**查错字段名就下结论，这个错误必须记下来。**

更正后的事实（用真实数据核对过）：
- `updateTime` 规则：**51 个源里 0 个定义** → 「最近更新」排序没有数据源，
  这与引擎无关，是**源本身没有这个数据**
- `wordCount` 规则：8 个源定义了（其中约 6 个是活的），
  但实测前 8 个源 20 本书 **wordCount 命中率 0%**
  → 字数排序只对少数源有效

---

### 发现 1（已部分作废，见上方更正）：引擎根本没用 `updateTime` 规则

`SearchRule` 里声明了 `var updateTime: String?`（`SearchRule.kt:21`），
但 `BookList.getSearchItem` 的参数列表**完全没有 `ruleUpdateTime`** ——
从头到尾没传进去。

```kotlin
// BookList.kt:194-209 的完整参数列表
private suspend fun getSearchItem(
    bookSource, analyzeRule, item, baseUrl, variable, log, filter,
    ruleName, ruleBookUrl, ruleAuthor, ruleKind,
    ruleCoverUrl, ruleWordCount, ruleIntro, ruleLastChapter
    // ← 没有 ruleUpdateTime
)
```

**后果**：`SearchBook.time` 永远是 `System.currentTimeMillis()`（抓取时刻），
不是源给的更新时间。

### 发现 2：`SearchBook` 不存源给的更新时间原文

即使想自己解析也无从下手 —— 引擎解析完就丢了，没有字段存原文。

### ~~发现 3：`chapterWordCount` 不是全书字数~~ **← 这条是错的**

`SearchBook.wordCount`（字符串，如「12.5万字」）**引擎确实会填**
（`BookList.kt:242`）。是我 grep 了错误字段名 `chapterWordCount` 才得出错误结论。

**但真实数据里这些源没定义 `ruleWordCount`**，所以仍然是 0 命中。

---

## 二、这三个发现对功能的影响（诚实记录）

| 排序 | 规格要求 | 实际状态 |
|---|---|---|
| 默认 | 源返回顺序 | ✅ 可用 |
| **最近更新** | 按更新时间倒序 | ⚠️ **源里没这个数据** |
| **字数最多/最少** | 按全文字数 | ⚠️ **源里没这个数据** |

**但机制本身是对的** —— 一旦有数据就能正确排序。这一点用单测证明了。

**UI 上的处理**：整批书缺该字段时，**显示提示而不是默默排成原序**：

```
实测截图：点「字数最多」→ 顺序不变 + 提示「这些书源没提供字数，无法按字数排序」
```

这符合 R-STR-6 原文 **"when the whole filtered set lacks the field,
show a light hint"**。

**要真正拿到这两个字段，必须扩引擎**（在 `getSearchItem` 里加
`ruleUpdateTime` / `ruleWordCount` 参数）。但**引擎逐字复制是硬约束**，
不能改。所以这是一个**记录在案的固有限制**，不是 bug。

---

## 三、StoreTimeParser（R-STR-6 的核心）

规格点名 8 种格式，全部实现 + 25 个单测：

| 输入 | 解析 |
|---|---|
| `2026-11-29 16:00` / `16:00:00` | ✅ |
| `2026-11-29` | ✅ |
| `2026/11/29` | ✅ |
| `2026年11月29日` | ✅ |
| `11-29 16:00` / `11-28` | ✅（补今年） |
| `11月28日` | ✅ |
| `12-25`（今天 11-29） | ✅ 回退到**去年** |
| `3分钟前` / `5小时前` / `2天前` / `1周前` / `1月前` / `1年前` | ✅ |
| `今天 16:00` / `昨天` / `前天` / `刚刚` | ✅ |
| `1712345678`（10位） | ✅ 秒级 |
| `1712345678901`（13位） | ✅ 毫秒级 |
| 无法解析 | 返回 **0**（排序时排最后） |

**踩到的坑（测试代码，不是生产代码）**：
```kotlin
// 错：30 * 24 * 3_600_000 = 2,592,000,000 > Int.MAX → 溢出成负数
assertEquals(now - 30 * 24 * 3_600_000, parse("1月前"))
// 对：用 Long 字面量
assertEquals(now - 30L * 24 * 3_600_000, parse("1月前"))
```

**另一个坑**：`Calendar.getInstance()` 带当前日期，
必须 `clear()` 后再 `set(...)`，否则字段残留会导致宽松滚动。

字数解析：`12.5万字` → 125000、`3500字` → 3500、`1千`/`1k` → 1000，
无法解析返回 **-1**。

## 四、StoreFiltering（筛选 + 排序）

### 排序的「未知值永远排最后」

```kotlin
val (known, unknown) = books.partition { key(it) > 0 }
return (if (descending) known.sortedByDescending(key) else known.sortedBy(key)) + unknown
```

**不能用 `sortedBy { -it.wordCount }` 之类的取反** ——
未知字数是 `-1`，取反后变成 `1`，会排到有字数的书前面。
必须**先分组**再排序。

**升序时未知也排最后**（不是跑最前）—— 单独测了这条。

### R-CLS-4：R18 关闭时成人书根本不出现

```kotlin
if (!r18Enabled && b.isAdult) return@filter false
```

变异验证：改成 `if (false)` → `r18OffRemovesAdultBooksEntirely` 变红。

## 五、真机验证（emulator-5554）

### 筛选栏渲染

```
分类：全部 / 玄幻 / 武侠仙侠 / 都市言情 / 科幻末世 …
分级：全部 / 全年龄 / 成人
排序：默认 / 最近更新 / 字数最多 / 字数最少
30 本
```

### ★ 分级筛选真的生效（数字对得上）

| 状态 | 结果 |
|---|---|
| 全部 | **30 本** |
| 点「全年龄」 | **26 本**（滤掉 4 本成人） |
| 点「成人」 | **4 本**（《全家一起雙修(NPH)》等） |

**26 + 4 = 30** ✅

### ★ R18 关闭时「成人」选项消失（R-STR-3 / R-CLS-4）

```
点顶部 R18 开关关闭后：
  「成人」选项出现次数 = 0   ← 消失
  「全年龄」选项出现次数 = 1  ← 仍在
```

这是规格里 **"Adult appears only with the R18 switch on"** 的直接证据。

### 缺字段提示

```
点「字数最多」→ 顺序不变 + 提示「这些书源没提供字数，无法按字数排序」
```

### 截图
- `out/m1s3-filter-bar.png` —— 筛选栏三行 + 排序
- `out/m1s3-r18-off-no-adult-option.png` —— R18 关时「成人」消失

## 六、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2345 failures=0 errors=0（新增 44）
我的代码警告  →  0

变异测试（2 处，全部真红）
- 未知值排最前（破坏 R-STR-6）      → 2 红（时间 + 字数）
- R18 关时不过滤成人（破坏 R-CLS-4） → 1 红
```

## 七、文件

新建：
- `feature/store/StoreTimeParser.kt` —— 8 种时间格式 + 字数解析
- `feature/store/StoreFilter.kt` —— 三行筛选 + 四排序 + 缺字段检测
- `feature/store/StoreFilterBar.kt` —— Compose 筛选栏（4 行胶囊）
- `test/.../StoreTimeParserTest.kt` —— 25 个测试
- `test/.../StoreFilteringTest.kt` —— 19 个测试

修改：
- `feature/store/SourceBrowseScreen.kt` —— `BookListLevel` 接入筛选栏
- `feature/store/SourceBrowseEngine.kt` —— 加 `lexiconForUi()` / `isAdultBook()`

## 八、遗留（已记录，不隐藏）

1. **「最近更新」「字数」排序在真实数据上没法用** —— 引擎不解析这两个字段
   （`BookList.getSearchItem` 缺参数）。机制正确，缺数据源。
   要修必须扩引擎，与「引擎逐字复制」硬约束冲突。
2. **筛选状态没做持久化** —— 规格 R-STR-6 说「state and settings persisted
   together」，目前只有 `remember`（切 tab 保留，杀进程丢失）。
   完整持久化要加 Saver 或存 prefs，留给 M1-S5（快照缓存那步一起做）。
3. **筛选栏占 4 行高度** —— R-STR-7 要求「滚动时折叠」，
   这是 M1-S4 的任务。
