# M0-S7a 证据 — 阅读器状态 A（沉浸态）

- 执行时间：2026-11-28 19:12–21:45（Asia/Shanghai）
- Baseline sha：`5c2b337`
- **C1~C8 达成**（C1/C2/C3/C4/C6/C7；C5 已在 M0-S6b 接线，本步只改目标常量；C8 已登记）

---

## 第一轮实施者：0 交付，但抓出我三处 SPEC-DEFECT

第一轮实施者用全部预算读源码，**一行 `ReadActivity` 都没写出来**，
但当场用 `javap` 抓出规格三处错误（其中一条是**我自己编造的**）。已登记 DEV-034/035/036。

**DEV-034 是 1.8-B ④ 的同型错误，而且是 Director 犯的**：规格里写
「已核实 `AttributeSet(context, null)` 语法可行」，实际 `AttributeSet` 是 **interface**，
根本不存在构造器。我那句「已核实」时没跑 `javap`，是照记忆写的。

**教训**：「已核实」三个字必须有可复现的命令输出支撑。

---

## C1 — 自己的 ReadActivity 显示正文 → **PASS**

从书架点「修真」封面 → `topResumedActivity` = **`com.ayanami.reader.feature.read.ReadActivity`**
（不是 `io.legado.app.ui.book.read.ReadBookActivity`）。

`uiautomator dump` 读到：
```
text="修真"        ← 页脚左（书名）
text="1/2  0.5%"   ← 页脚右（页码/总页 + 进度）
```

截图 `out/m0-s7a-reader.png` 显示：
- 章节标题「楔子」
- 6 段正文全部可读（「泽水困，兑上坎下，卦象初六…」）
- 页脚槽位与引擎基线一致

**与引擎自己的阅读器基线（`out/m0-s7a-ref-engine.png`）的页脚完全一致**。

## C2 — `CallBack` 真实现 + 回调真被触发 → **PASS**

宿主必须实现**四个**接口共 42 个成员（DEV-035），漏一个就是 `ClassCastException`。

**真被触发的回调（logcat 证据）**：
```
D ReadActivity: screenOffTimerStart() — 状态 A 刷新触发   ×6
```
`screenOffTimerStart` 在 `ReadView.upContent` 末尾（`ReadView.kt:1024`）每刷新一次就调，
所以它是「回调链真的通了」最硬的证据 —— 6 次说明 `upContent` 真的走完了。

**明确留 S7b 的 4 个**（`showActionMenu` / `showTextActionMenu` /
`setReplacePreview` / `openSearchActivity`）：空实现 + 日志，**不假装做了**。

## C3 — 状态 A 沉浸态 → **PASS**

- 无 chrome（截图里没有任何顶栏/底栏/按钮）
- **页脚**两槽可见：`修真` + `1/2  0.5%`
- **页眉**默认不显示 —— 与 `readConfig.json` 一致（`hideStatusBar` 默认 false
  → `PageView.upTipStyle` 里 `llHeader.isGone = !hideStatusBar`）。见 DEV-036
- 系统栏用 `WindowCompat.setDecorFitsSystemWindows` +
  `WindowInsetsControllerCompat` 处理（不再用已废弃的 `systemUiVisibility` flag）

## C4 — 进度保存与恢复 → **PASS（含一个语义陷阱）**

**`durChapterPos` 是章内字符偏移，不是页号。** 实测：
```
翻到第 2 页 → 退出 → books 表：durChapterPos = 325
从书架重进  → 页码显示 2/2 1.0%   ← 精确回到第 2 页
```

如果按「页号」理解这个字段，会在多页章节上表现为「重进回到章节开头」，
而单页章节恰好第 0 页看起来「对」。已写进 `ReaderProgress` 的 KDoc。

## C5 — 书架入口指向自己的 Activity → **PASS**

`HostServicesImpl.READ_ACTIVITY` 从
`io.legado.app.ui.book.read.ReadBookActivity` 改为
`com.ayanami.reader.feature.read.ReadActivity`。
**只改常量值，`HostServices.openReader` 的签名/契约没动**（M0-S5 的契约不变）。

## C6 — 引擎零回归 → **PASS（含「引擎阅读器仍能打开」）**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS

$ git status --short android/app/src/main/java/io/legado/app/   → 空
```

**额外验证（规格特别要求）**：引擎的 `ReadBookActivity` **仍然能打开**：
```
$ adb shell cmd package resolve-activity --brief .../io.legado.app.ui.book.read.ReadBookActivity
com.ayanami.reader.debug/io.legado.app.ui.book.read.ReadBookActivity

$ adb shell am start .../ReadBookActivity --es bookUrl ...
topResumedActivity = com.ayanami.reader.debug/io.legado.app.ui.book.read.ReadBookActivity
FATAL = 0
```

### manifest 白名单：加了登记，但验证过没放水

`verify-verbatim.sh` 的 manifest 新增行白名单新增 3 条（都极窄）：
```bash
*'com.ayanami.reader.feature.read.ReadActivity'*) ;;   # 具体类名，不是包前缀
*'注意：必须放在已有的 application 块内'*) ;;
*'另开一个 application 块会让全部 Legado Activity 无法解析'*) ;;
```

**放水测试**：注入 `<uses-permission android:name="android.permission.READ_CONTACTS" />`
→ `VERDICT: FAIL (errors=2)` → 已还原。**白名单仍然拦得住权限新增与未登记行。**

## C7 — 构建与测试 → **PASS**

```
$ bash ./gradlew :app:assembleDebug            → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2158 failures=0 errors=0
```

**2158 = M0-S6c 的 2144 + 本步新增 14**（`ReaderStateATest`）。

**我的代码零警告**（主源集 + 测试源集，`grep '^w:.*com/ayanami/reader'` = 0）。

### 测试抓出了 2 个真 bug
第一版 `ReaderProgress.pageIndexForPos` 在「空页表」和「负偏移」时返回 **`-1`**，
而调用方会拿它去 `pages[index]` → **负数越界**。测试红了才发现，已修为归 0（首页）。

### 变异测试（审核抓出一次「变异存活」，已修）

**审核实测**：把 `pageIndexForPos` 的 `return if (found < 0) 0 else found`
改成 `return found` → **13/13 全绿，变异存活**。

原因：当时有个前置守卫 `if (charPos < pageStarts.first()) return 0`，
把手上的用例（有序表 + 负偏移）都提前拦住了，**走不到那条守卫**。
→ 那条守卫对已有测试而言是**死代码**，`negativePosIsSafe` 是空壳断言。

**修法**：
1. 删掉前置守卫（其逻辑已由 `found < 0` 分支覆盖）
2. 补一个**能真正到达**该分支的用例 `unsortedPageStartsFallsBackToFirstPage`
   —— 喂一个**未排序**的页表，二分找不到任何页，`found` 保持 -1

**复验**：再注入 `return found` → **2 个测试变红**
（`unsortedPageStartsFallsBackToFirstPage` + `negativePosIsSafe`）→ 已还原。

## DEV-038 归因被审核推翻（重要）

第一版证据写「正文『发布』污染是因为设备上的书源还没换成修好的版本」。
**审核实测推翻**：设备的 `ruleContent` **已包含** DEV-005 修复串，书源早就是好的。

**真因是陈旧章节缓存**：缓存 mtime `2026-11-27 06:15` < DEV-005 修复时刻 `15:50`。
审核做决定性实验：备份缓存目录 → 删除 → 重进 → 「发布」完全消失。
**Director 复验**：`uiautomator dump` 里「发布」计数 = 0，正文干净
（截图 `out/m0-s7a-after-cache-fix.png`，页脚 `2/2 1.0%`）。

**这个错误如果带进 M0-S8 会导致「做了动作但污染依旧」**，已在 DEV-038 写明正确处置
（缓存失效，不是导入书源）。

## C8 — S7b 未做的部分 → **已登记 DEV-037**

---

## 本轮踩掉的 5 个坑（全部有实测依据）

| # | 坑 | 现象 | 修法 |
|---|---|---|---|
| 1 | `AttributeSet(context, null)` 不存在 | 编译失败 | 改用 `Xml.asAttributeSet(parser)`（DEV-034） |
| 2 | `XmlPullAttributes` 不能给 `View` 用 | 运行时 `ClassCastException: XmlPullAttributes cannot be cast to XmlBlock$Parser` | 改用 `resources.getLayout()` 的资源解析器（走 `XmlBlock$Parser`） |
| 3 | 没调 `upPageAnim()` | 页码显示 **`1/~1`**（`pageDelegate` 为 null） | `pageDelegate` **只在 `upPageAnim()` 里赋值**（`ReadView.kt:948`），必须先调 |
| 4 | 在非主线程调 `upContent` | `CalledFromWrongThreadException` **7 次/启动** | 回调里切主线程（`readView.post` / `withContext(Main)`） |
| 5 | 自己多调一次 `readView.upContent()` | 重复 `requestLayout` | 引擎 `loadContent` 内部会通过 `callBack.upContent()` 通知，**不要自己再调** |

**第 2 条最隐蔽**：`Xml.asAttributeSet()` 在纯 JVM 上完全合法，
但 `View.<init>` 里会 `obtainStyledAttributes`，那里硬要 framework 内部的
`XmlBlock$Parser`。**纯 JVM 造的 attrs 永远用不了。**

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：零改动
- manifest：只在**已有**的 `<application>` 块内新增 1 个 `<activity>`（块数仍为 1，已核）
- 未 `git push`
- 没桥接到 `ReadBookActivity`（`topResumedActivity` 是自建类，已实测）
