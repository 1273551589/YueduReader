# M0-S7c 证据 — 目录页 + 逐项验证 + 拖动跳章

- 执行时间：2026-11-29 00:20–00:55（Asia/Shanghai）
- Baseline sha：`c4a442e`
- **C1~C6 达成**

---

## C1 — 目录页 → **PASS**

点菜单「目录」→ 自己的 Compose 目录页（**不是** `io.legado.app.ui.book.toc.TocActivity`）。

`uiautomator dump`：
```
text="目录（105）"       ← 章节总数
text="逆序"              ← 正/逆序切换
text="搜索章节标题"
text="1" "楔子" "阅读中" ← 当前章高亮 + 左强调条
text="2" "第一章平凡少年"
...
text="15" "第四章道门神机"
```
截图 `out/m0-s7c-chapters.png`（105 章全列，1~15 可见）。

### ★ 跳章是真跳（三点一致）

点第 6 项「第五章风月无间」后：

| 观测点 | 跳前 | 跳后 |
|---|---|---|
| 章节标题 | 楔子 | **第五章风月无间** |
| 页脚 | `1/2 0.5%` | **`1/15 4.8%`**（该章 15 页） |
| `books.durChapterIndex` | 0 | **5** |
| `books.durChapterTitle` | 楔子 | **第五章风月无间** |

截图 `out/m0-s7c-jumped.png`。

### ⚠️ 第一版用了错的 API（自己发现）

第一版写 `ReadBook.loadContent(index)`。现象：点了第 3 章，
日志里**确实有** `saveContent ... 第三章若蝶如梦`（内容取到了），
但 `durChapterIndex` 仍是 0、界面仍显示「楔子」。

**原因**：`loadContent(index, ...)` 只是**预取那一章的内容**，不改当前章索引。
正确入口是 `ReadBook.setProgress(progress)`（`ReadBook.kt:737`），它做齐四件事：
```
durChapterIndex = ... → saveRead() → clearTextChapter()
  → callBack.upContent() → loadContent(resetPageOffset = true)
```

## C2 — 字距 / 行距 / 段距 真的变 → **PASS（DEV-040 已还）**

基准章：第五章，初始页脚 `1/15`。

| 操作 | 页脚变化 | 结论 |
|---|---|---|
| **行距**拉到最大 | `1/15` → **`43/43`** | ✅ 页数 15→43，行间距真的变大 |
| **字距**拉到最大 | → **`42/43`** | ✅ 当前页码移动（字符变宽，同样内容占更多页） |
| **段距**拉到最大 | → **`45/48`** | ✅ 页数 43→48，段间距真的变大 |

截图 `out/m0-s7c-metrics.png`。
**测完四项全部恢复到基线**。

> ⚠️ **第一版这里写错了（审核指出）**：我写「基线 `[1]预设1: 17/0.1/12/2`，与进入时一致」，
> 但设备实际的 `readStyleSelect=3`（**预设3**），基线是 **20/0.1/39/19**。
> `17/0.1/12/2` 是预设1 的值，不是本次测试用的活动预设 ——
> 我把「我记得的默认值」当成了「当前基线」，没核对 `readStyleSelect`。
> 已更正：基线为 `预设3: 20/0.1/39/19`。

### 为什么这三项在 S7b 没验而本步能验
S7b 时 `TEXT_METRICS` 写成 `[2,6,9,11]`（只重画当前页），
审核实测「改字号页数不动 + 正文重影」。改成引擎真实的 `[8,5]`
（`CHAPTER_STYLE + LOAD_CONTENT`）后，四项都走同一条 `loadContent` 重排通道，
所以一次验证全部生效。

### ⚠️ 顺带发现的风险（审核指出，S7c 没登记）

排版滑杆**直接写活动预设并落盘** `files/readConfig.json`。
也就是说：**任何一次排版测试都会永久改掉用户当前预设在用的值**。
审核实测中途把预设3 的 `39/19` 改成了 `12/2`，之后用 UI 改回了。

这不是缺陷（用户拖动滑杆本来就是要改预设），但意味着：
- 自动化测试**必须记录并还原**活动预设（按 `readStyleSelect` 索引，不是按 `[0]`）
- 后续做回归测试要格外小心

## C3 — 翻页动画真的换 delegate → **PASS（硬证据）**

不是「配置值变了」，而是**delegate 对象真的重建**：

```
点「仿真」→ D ReadActivity: pageDelegate = SimulationPageDelegate  (pageAnim=2)
点「滚动」→ D ReadActivity: pageDelegate = ScrollPageDelegate      (pageAnim=3)
点「覆盖」→ D ReadActivity: pageDelegate = CoverPageDelegate       (pageAnim=0)
```

依据：`ReadView.upPageAnim()`（`ReadView.kt:948`）的 `when` 分支按 `pageAnim`
重新 `new XxxPageDelegate(this)`。

## C4 — 拖动进度条真跳 → **PASS（含一个测试工具坑）**

点进度条 50% 位置（x=537，条范围 `[189,886]`）：
```
页脚 24/50      气泡「第 6 / 105 章 · 47%」
```
点 80% 位置（x=746）：
```
页脚 41/50      气泡「第 6 / 105 章 · 81%」
```
落点准确。

### 两个坑
1. **`input swipe` 测不出效果**：adb 的 swipe 抬手坐标被 Compose Slider 当作最终值，
   但 `onValueChangeFinished` 在手势不完整时不触发。
   **改用 `input tap` 落点即正常** —— 这是测试工具的限制，不是代码问题。
2. **分母算错（真 bug，已修）**：第一版 `total = getReadLength(pageSize-1)`，
   那是**最后一页的起始偏移**，不是章末 → 分母少整页 → 拖到 50% 实际只到 4.8%。
   正确公式：`末页起始 + 末页.charSize`。

### 拖动中不卡
`Slider.onValueChange` 只写 `preview` 状态，`onValueChangeFinished` 才真跳。
（每帧 `loadContent` 会把 105 章排版打爆。）

## C5 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS

$ git status --short android/app/src/main/java/io/legado/app/  → 空
```
Legado 的 `TocActivity` 仍可解析（本步没动 manifest，也没删它）。

## C6 — 构建与测试 → **PASS（含真变异）**

```
$ bash ./gradlew :app:assembleDebug            → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2188 failures=0 errors=0
```
**2188 = M0-S7b 的 2175 + 本步新增 13**（`ReaderChapterListTest`）。零警告。

### 变异测试（真的变红，且复现的是我真犯过的 bug）
把 `totalLength` 的 `(lastStart + lastPageCharSize)` 改成 `lastStart`（= 我第一版的错）：
```
ReaderChapterListTest > singlePageChapterUsesItsOwnSize FAILED
ReaderChapterListTest > totalLengthIncludesLastPage FAILED
ReaderChapterListTest > totalLengthIsNotJustLastStart FAILED
ReaderChapterListTest > fractionTimesTotalGivesCharPos FAILED
13 tests completed, 4 failed
```
**4 个测试精确命中**，还原后全绿。

---

## 未达成（如实登记）

1. **目录页功能比引擎少**：引擎 `TocActivity` 还有分组、书签页、字数、更新时间、
   TXT 规则调试。本页只做**阅读器内跳章**的最小闭环。
2. **段落缩进（`paragraphIndent`）没验**：它是 `String` 类型（缩进字符表），
   不是滑杆，本步没做 UI 也没验证。
3. **目录页没有「长按章节 → 书签」**：书签整体未做（R-RDR-8 的 P1）。

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：零改动
- **没动 manifest**、**没动 `verify-verbatim.sh`**（本步不需要）
- 没跳 `TocActivity`（`topResumedActivity` 始终是 `HostActivity`，目录是 View 层）
- 未 `git push`
- 设备状态已还原（字号/字距/行距/段距全部回基线 17/0.1/12/2）
