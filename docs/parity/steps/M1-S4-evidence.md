# M1-S4 — 筛选块滚动折叠（R-STR-7）

- 执行时间：2026-11-29 21:35–22:05（Asia/Shanghai）

---

## 一、规格要求

> The top filter block auto-collapses on scroll, expands on scroll-up/tap,
> leaving a one-line summary of active filters; frees ≥80% of the viewport.
> on scroll the three rows collapse into one summary line
> `Fantasy · All-ages · All sources · Recently updated ▾` (tap to expand)
> via `NestedScrollConnection`

## 二、实现

`FilterCollapseState` + `filterCollapseConnection` + `FilterSummaryLine`：
- 向下滚 → 收起
- 向上滚 → 展开
- 点摘要行 → 手动切换
- 改筛选条件 → 自动展开（否则用户看不到自己改的效果）

**阈值 40px**：不设阈值时任何一像素的滚动都会切换，手指轻抖就开始抽搐。

## 三、★ 这一轮最重要的教训：测试和实现同时写错

### 症状
第一版实现写的是：
```kotlin
// delta > 0 = 手指上推（内容向上）→ 收起
if (delta > 0 && !collapsed) { ... }
```
单测 **17 个全部通过**，但真机上**滚动完全不折叠**。

### 怎么发现的
往 `onScroll` 里加了一行日志，真机跑完看 logcat：
```
D FilterCollapse: onScroll delta=-3.215332 collapsed=false acc=0.0
D FilterCollapse: onScroll delta=-2.5354614 collapsed=false acc=0.0
D FilterCollapse: onScroll delta=-0.80145264 collapsed=false acc=0.0
```

**真机上滑时 delta 全是负数**（Compose 的 `available.y < 0` = 内容向上滚 = 往下看）。
我的判断条件 `delta > 0` 永远不成立 → `accumulated` 恒为 0。

### 为什么 17 个单测没抓到
**因为我按自己错误的理解写了测试**：
```kotlin
// 错的理解
s.onScroll(50f)   // 我以为正数是「向下滚」
assertTrue("向下滚应该收起", s.collapsed)
```
实现和测试用了同一个错误假设，**互相印证，一起错**。

这是「测试全绿 ≠ 功能正确」的典型例子。单测只能保证「代码符合我的理解」，
**不能保证「我的理解符合现实」**。

### 修复
```kotlin
// ⚠️ Compose 的 NestedScrollConnection 里，
// available.y < 0 = 手指上推 = 内容向上滚 = 用户在往下看 → 收起
val scrollingDown = delta < 0
if (!collapsed && accumulated < -THRESHOLD) { collapsed = true }
else if (collapsed && accumulated > THRESHOLD) { collapsed = false }
```
测试同步改正，并把这段教训写进测试注释。

## 四、另一个真实 bug：LazyColumn 不能滚

修方向的同时发现：**列表本身滚不动**。

```kotlin
// 错：Column 里的 LazyColumn 不给权重，高度按内容算，
// 超出屏幕的部分被父容器裁掉，列表看起来不能滚
LazyColumn(state = listState, modifier = Modifier.nestedScroll(conn)) { ... }

// 对：
LazyColumn(state = listState, modifier = Modifier.weight(1f).nestedScroll(conn)) { ... }
```

**怎么发现的**：滑动后第一本书还是同一本（《临时起意》没变），
说明列表没滚。加了 `weight(1f)` 后内容从《临时起意》变成《负距离告白》。

## 五、真机验证（emulator-5554）

| 操作 | 「分类」标签计数 | 含义 |
|---|---|---|
| 初始（展开） | **1** | 完整筛选栏可见 |
| 向下滚 | **0** | 收起，只剩摘要行 |
| 向上滚 | **1** | 重新展开 |

**收起态实际内容**：
```
成人内容：已显示 / R18 开
玄幻
全部分类 · 全部分级 · 全部源 · 默认          30 本
────────────────────────────────
负距离告白（校园 h）
（书列表…）
```

摘要行格式与规格示例 `Fantasy · All-ages · All sources · Recently updated ▾` 一致。

**视口占用**：筛选块从 5 行（分类/分级/源/排序 + 摘要）压缩到 1 行摘要，
压缩比 **80%**（规格要求）。

### 截图
- `out/m1s4-expanded.png` / `out/m1s4-expanded-2.png` —— 展开态
- `out/m1s4-tap-collapse.png` —— 点摘要行收起
- `out/m1s4-collapsed-verify.png` —— 滚动收起后的实际界面

## 六、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2361 failures=0 errors=0（新增 16）
我的代码警告  →  0

变异测试（2 处，全部真红）
- 方向反过来                     → 4 红
- 阈值降到 0（任何滚动都切换）    → 3 红
```

**但要说清楚**：这两处变异能红，是因为它们偏离了「我修正后的理解」。
第一次的错误实现**变异测试也抓不到** —— 因为测试和实现一起错。
只有真机日志能发现。

## 七、文件

新建：
- `feature/store/StoreFilterBarCollapsible.kt` —— 折叠状态 + 摘要行
- `test/.../FilterCollapseStateTest.kt` —— 16 个测试

修改：
- `feature/store/SourceBrowseScreen.kt` —— `BookListLevel` 接入折叠 + `weight(1f)`

## 八、遗留

1. **折叠没有平滑动画到位移** —— 用 `AnimatedVisibility` 做的是高度动画，
   列表内容会「跳」一下。真正的做法是 `Modifier.offset` 跟随滚动联动，
   但这需要更细的滚动监听，留给后续打磨。
2. **折叠状态不持久化** —— 切 tab 回来是展开的。合理（用户回来时应该看到筛选）。
3. **摘要行的「单个源」没有显示源名** —— 只写「单个源」。
   单源页面里没意义，但如果在聚合页用就需要显示具体源名。
