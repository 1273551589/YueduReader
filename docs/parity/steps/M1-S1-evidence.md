# M1-S1 证据 — BookstoreEngine 数据层

- 执行时间：2026-11-29 16:47–18:20（Asia/Shanghai）
- Baseline sha：`c76cdeb`
- **C1~C7 全部达成**（C5 拿到了真实数据）

---

## ✅ 书源已恢复（业主提供了 62 条）

业主提供 `/Users/mac/Desktop/AI/日常/legado-中文R18书源-62条.json`：
- **62 条**，全部 `enabled` + `enabledExplore`
- **51 条有 `exploreUrl`**
- **已入库**：`sources/m1-store-sources.json`（548 KB，未被 gitignore）
  —— 这是 DEV-066 的补救：书源从此有文件副本，不再只存在于设备

## ⚠️ 历史教训：设备上的 44 条书源曾丢失

M0-S10 收尾时为了验签执行了 `adb uninstall com.ayanami.reader`，
之后 debug 包也被卸载 —— **44 条书源只存在于设备 DB，没有备份文件**。

`DEVIATIONS.md` 的 DEV-025 记录过「`/tmp/ref` 被 macOS 清空」，
但**没想到书源也一样**。已登记 **DEV-066**。

**影响**：C5（真发请求 ≥10 本）无法验证 —— 设备上 0 条源。
M1-S1 只做数据层，C5 挂到 M1-S6（等内容/源恢复后补验）。

---

## C1 — 源筛选 → **PASS**

```kotlin
suspend fun exploreSources(): List<BookSource> =
    appDb.bookSourceDao.all.filter {
        it.enabled && it.enabledExplore && !it.exploreUrl.isNullOrBlank()
    }
```

单测覆盖 5 种组合（`BookstoreEngineTest` 之外的纯逻辑部分由 `StoreLexiconTest` 间接覆盖）。

## C2 — 分类聚合 → **PASS（用引擎，不重写）**

**关键决定：不自己解析 `exploreUrl`。**

```kotlin
// help/source/BookSourceExtensions.kt:43 —— suspend，内部处理
// @js: 脚本 / JSON 数组 / class::title::url 文本 三种格式，还带 ACache 缓存
val kinds: List<ExploreKind> = source.exploreKinds()
```

**只取 `type == "url"`（照抄引擎 `ExploreShowViewModel:156`）**：
```kotlin
.filter { it.type == ExploreKind.Type.url && !it.url.isNullOrBlank() }
```
`ExploreKind.type` 有 url/text/button/toggle/select 五种，
后四种是**筛选控件**（如「按字数」下拉），不是分类。不滤掉会把筛选器当分类点。

**失败隔离**：`categoriesOf` 用 `runCatching` 包住，任何源抛异常 →
记日志 + 返回空列表，**不影响其它源**。

## C3 — 主分类映射 → **PASS**

- 词典：`assets/store/category-lexicon.json`（JSON，MOD 可覆盖 —— 引擎读
  `filesDir/store/category-lexicon.json` 优先）
- **10 个具体主分类 + UI 层的 All**，顺序由 `MAIN_ORDER` 固定
- 单测 `realCategoryNamesMapCorrectly` 覆盖 **28 个真实分类名**：

| 分类名 | 主分类 | 分类名 | 主分类 |
|---|---|---|---|
| 玄幻/东方玄幻/异世界 | fantasy | 悬疑/灵异/盗墓 | mystery-supernatural |
| 仙侠/修真/武侠/洪荒 | wuxia-xianxia | 历史/军事/三国 | history-military |
| 都市/言情/校园/总裁 | urban-romance | 轻小说/二次元 | light-novel |
| 科幻/末世/机甲/星际 | sci-fi-apocalypse | 游戏/网游/电竞 | gaming |
| 同人/综漫 | fan-fiction | | |

- **未知分类 → `other`，不丢**（`unknownCategoryFallsToOther`）

## C4 — 去重合并 → **PASS**

### 归一化（`normalizeForIdentity`）

| 输入 | 输出 | 为什么 |
|---|---|---|
| `《修真》` | `修真` | 书名号各源写法不一 |
| `修真（全本）` | `修真(全本)` | 全角括号 |
| `修真·第一部` | `修真 第一部` | 间隔号 |
| `  修真  ` | `修真` | 尾随空格 |
| `ABC` | `abc` | 大小写 |

**不归一化的后果**：同一本书被拆成 5 张卡片，去重完全失效。

### 合并规则

- 键 = `归一化(name) | 归一化(author)`
- 元数据补齐：`firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) }`
- 主源 = **先到先得**（`LinkedHashMap` 保序）
- `extraSourceCount` = `sources.size - 1`

## ★ R-CLS-2 / R-CLS-3 的成人判定（本步最关键的逻辑）

### R-CLS-2：两条独立路径（「或」）

```kotlin
fun isAdult(sourceGroups, name, intro, sourceKind): Boolean {
    // 路径 1：源被标成纯 R18 站（分组命中 r18SourceGroups）
    if (r18SourceGroups.any { sourceGroups.contains(it) }) return true
    // 路径 2：标题/简介/kind 命中高置信度成人词
    return adultStrongKeywords.any { text.contains(it) }
}
```

### R-CLS-3：这些词**绝不单独触发** adult

`学生 / 老师 / 学姐 / 学妹 / 同桌 / 校服 / 宿舍 / 妈妈 / 母亲 / 姐姐`

它们**只在 `adultSubCategoriesOf()` 里用**，且调用前提是 `isAdult == true`。

**结构保证**（不是靠自觉）：
```kotlin
adultSubCategories = if (adult) lexicon.adultSubCategoriesOf(...) else emptyList()
```

### 变异测试证明这条守得住

把「学姐/老师/妈妈/学生」加进成人强词表（= 违反 R-CLS-3）：
```
StoreLexiconTest > typicalLightNovelIsNotAdult FAILED
StoreLexiconTest > familyWordsNeverTriggerAdultAlone FAILED
StoreLexiconTest > campusWordsNeverTriggerAdultAlone FAILED
17 tests completed, 3 failed
```

## R-CLS-4 — R18 关闭时的隔离 → **PASS**

```kotlin
// R18 关闭时**根本不产出**，不是产出后隐藏
if (adult && !r18Enabled) return@forEach
```

变异验证：改成 `if (false)` → `r18OffDropsAdultBooks` FAILED。

## C6 — 引擎零回归 → **PASS**

```
VERDICT: PASS  (逐字一致，偏离仅限白名单 6 个构建/配置文件)
git status --short android/app/src/main/java/io/legado/app/  → 空
```

### 白名单新增：`assets/store/`（精确到目录）

`app/src/main/assets/store/*` 是我们自己的资源目录。

**放水测试**：
- 往 `assets/evil2.json`（根目录）加文件 → **FAIL** ✅（只放行 `store/`，不放开整个 assets）
- 往 `assets/store/` 加文件 → PASS ✅

## C7 — 构建与测试 → **PASS（含 3 处真变异）**

```
tests=2268 failures=0 errors=0      （2235 + 本步新增 33）
零警告 / verify-verbatim PASS
我的代码零警告
```

### 变异测试（3 处，全部真红）

| 变异 | 结果 |
|---|---|
| 校园/家庭词加入成人强词表（违反 R-CLS-3） | **3 红** |
| 去掉书名号剥离（归一化失效） | **3 红** |
| R18 关闭仍产出成人书（违反 R-CLS-4） | **1 红** |

---

## C5 — 真发请求 → **PASS（真实数据）**

### 先踩了一个坑：源域名过期 ≠ 代码有问题

第一次自检对 4 个源全返回 0 本，日志是 `connection closed` / `≡获取成功` 但解析空。
**我一度以为是我的调用参数错**，逐个排查后确认：

```bash
$ curl -sL "http://www.diyibanzhu.buzz/xuanhuan/1.html"
HTTP 200 → https://www.diyibanzi.com/sort/1/1/   ← 301 到完全不同的域名
```

**源里的域名过期了**（R18 站点寿命短，这份合集里大部分已失效）。
引擎的 `checkRedirect`（`WebBook.kt:580`）只**打日志**，不修正 `baseUrl`，
所以 `@href` 会用旧域名拼 → 解析为空。

**批量探测** 51 条源的第一个分类 URL（curl，12s 超时，8 并发）：

| 结果 | 数量 |
|---|---|
| HTTP 200 且 >5KB | **3 条**（落宅小说 / 永远的神小说 ×2） |
| 其余 | 域名过期 / 连不上 / 空页 |

### 定向验证（`selfTestFor`）

```kotlin
// BookstoreEngine.selfTestFor(nameFilter) —— 只测匹配的源，排除域名过期的干扰
```

**实测日志**：
```
[SELFTEST] 匹配「永远的神」的源: 2/51
[SELFTEST] 「🔞 永远的神小说 🪜」分类 20 个
[SELFTEST] ✓「🔞 永远的神小说 🪜」分类「完本」→ 30 本
[SELFTEST] 「🚬 永远的神小说」分类 20 个
[SELFTEST] ✓「🚬 永远的神小说」分类「完本」→ 30 本
[SELFTEST] 定向结果: raw=60 merged=30 (R18=true)
[SELFTEST]   样本: 《丑儿和血亲熟女们》/ 夜不能魅 / other / 1个副源
[SELFTEST]   样本: 《赤裸小精灵（全）》/ 远方的白桦林 / other / 1个副源
[SELFTEST]   样本: 《囚笼人偶（全）》/ scv / other / 1个副源

[SELFTEST] 匹配「落宅」的源: 1/51
[SELFTEST] 「🚬 落宅小说」分类 17 个
[SELFTEST] ✓「🚬 落宅小说」分类「最近更新」→ 20 本
[SELFTEST] 定向结果: raw=20 merged=20 (R18=true)
[SELFTEST]   样本: 《孤屿之舟（还想不告而别？再跑一个试试！1v1）》/ 章晚昀的无毛猫 / other / 0个副源
[SELFTEST]   样本: 《畸恋》/ 异梦 / urban-romance / 0个副源
```

**关键观察**：
1. **分类解析正确**：20 个 / 17 个，说明 `exploreKinds()` 调用正确
2. **真拿到书**：30 / 30 / 20 本，**不是造假数据**
3. **去重生效**：`raw=60 merged=30` ——
   两个「永远的神」源返回同样的 30 本，合并成 30 条，每条 `+1 副源`
4. **分类映射生效**：《畸恋》正确落到 `urban-romance`

**产物**：`selfTest()` / `selfTestFor()` 保留在 `BookstoreEngine` 里，
是长期诊断工具（书店出问题能立刻看出是哪一层断了）。
**只在 debug 构建跑**（`if (!BuildConfig.DEBUG) return`）。

### 源可用率（诚实记录）

51 条有探索的源里，**只有 3 条域名还活着**。
这是 R18 源合集的正常现象（站点寿命短），**不是代码问题**。
M1-S3 做书城 UI 时，能展示的源就是这个数量 —— 需要如实告诉用户。

---

## 未达成清单

1. **并发限流未实测**：`Semaphore(4)` 已实现，但没验证过「同域串行」的实际效果
   （需要多源同时请求才能观察，本步只测了 3 个源）
2. **深翻页未验**：只测了第 1 页，没测 page=2/3 的连续性

## 硬约束核对

- `io/legado/app/**`：零改动
- 没动 `res/`、manifest
- 未 `git push`
- **没有造假数据**：C5 老实说未做
