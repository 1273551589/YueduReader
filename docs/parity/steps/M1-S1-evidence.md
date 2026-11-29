# M1-S1 证据 — BookstoreEngine 数据层

- 执行时间：2026-11-29 16:47–17:05（Asia/Shanghai）
- Baseline sha：`c76cdeb`
- **C1~C4 / C6 / C7 达成；C5（真发请求）未达成，原因如实登记**

---

## ⚠️ 前提：设备上的 44 条书源已丢失（Director 的疏忽）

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
我的代码零警告
```

### 变异测试（3 处，全部真红）

| 变异 | 结果 |
|---|---|
| 校园/家庭词加入成人强词表（违反 R-CLS-3） | **3 红** |
| 去掉书名号剥离（归一化失效） | **3 红** |
| R18 关闭仍产出成人书（违反 R-CLS-4） | **1 红** |

---

## C5 — 真发请求 → **未达成（如实登记）**

- **原因**：设备上 **0 条书源**。M0 收尾时卸载清空，无备份（DEV-066）。
- **已做**：`BookstoreEngine.loadPage` / `aggregatePage` 已实现，
  走引擎 `WebBook.exploreBookAwait`（`WebBook.kt:131`），代码路径完整。
- **未做**：没在设备上真跑过一次拿回 ≥10 本。
- **计划**：M1-S6 前必须补 —— 需要先恢复书源。

---

## 未达成清单

1. **C5 真发请求**：无书源，未验证
2. **并发限流未实测**：`Semaphore(4)` 已实现，但没在设备上验证过
   「同域串行」的实际效果（需要真实源才能观察）
3. **书源清单未补**：规格要求 `sources/m1-store-sources.json` 至少 8 条，
   没有可用源可写

## 硬约束核对

- `io/legado/app/**`：零改动
- 没动 `res/`、manifest
- 未 `git push`
- **没有造假数据**：C5 老实说未做
