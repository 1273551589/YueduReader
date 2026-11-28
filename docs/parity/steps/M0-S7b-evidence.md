# M0-S7b 证据 — 阅读器状态 B / 状态 C / 首启引导

- 执行时间：2026-11-28 22:24–23:00（Asia/Shanghai）
- Baseline sha：`e350045`
- **C1 / C2(部分) / C3(字号·主题) / C4 / C5 / C6 达成；C3 其余项与 C7 见「未达成」**

---

## Director 先核实的关键机制（本步的基础）

### `ReadBookConfig` 的 setter 只写内存

```kotlin
var textSize: Int
    get() = config.textSize
    set(value) { config.textSize = value }    // 不落盘、不重排
```

写完必须两件事都做：`save()`（落盘）+ `postEvent(EventBus.UP_CONFIG, ...)`（通知重排）。

### `UP_CONFIG` 的 14 个通道（逐行核实 `ReadBookActivity.kt:3291`）

| n | 作用 | n | 作用 |
|---|---|---|---|
| 0 | 系统栏 | 8 | 章节样式缓存 |
| 1 | 背景 | 9 | 文字页重绘 |
| 2 | **样式重排** | 10 | 布局 |
| 3 | 背景透明度 | 11 | 渲染任务 |
| 4 | 触摸阈值 | 12 | **点击区** |
| 5 | **重新加载正文** | 13 | **翻页动画** |
| 6 | 内容重排 | | |

### 引擎只「发」不「收」——宿主必须自己订阅

`ReadBookActivity` 靠 `BaseActivity.observeEvent` 执行那 14 个分支。
我的 `ReadActivity` 不继承 `BaseActivity`，所以用 `LiveEventBus.get(...).observe(this)`
自己订阅并执行（`executeChannels`）。

---

## C1 — 状态 B 菜单 → **PASS（系统栏那条审核抓出后已补）**

> ⚠️ **审核 B4 指出**：第一版 `applyImmersive()` 里 `chromeVisible` 是**硬编码 false**，
> 且 `showActionMenu()` 只改 `chrome` 从不调 `applyImmersive()` ——
> 「菜单开着不能藏系统栏」这条规则**实际没接线**，
> 只是因为 `hideStatusBar` 默认 false 让差异看不出来。
>
> **已修**：`chromeVisible = chrome.hasChrome` + `showActionMenu()` 里调 `applyImmersive()`。

点屏幕中间 → 菜单出现，`uiautomator dump` 读到：
```
text="楔子"                        ← 顶栏章节名
text="目录"                         ← 顶栏右侧
text="第 1 / 105 章 · 0%"          ← 进度气泡
text="目录" "朗读" "字体" "设置"     ← 四个入口
```
截图 `out/m0-s7b-menu.png`。再点中间 → 消失（`showActionMenu` 在 `NONE`/`MENU` 间切换）。

**`showActionMenu` 从空实现变成了真开关**，logcat 有 `showActionMenu() → chrome=MENU`。

## C2 — 进度条跳章 → **部分达成（如实说明）**

- 进度气泡显示 `第 1 / 105 章 · 0%`，随章节/位置更新 ✅
- `‹ 上一章` / `下一章 ›` 已接线到 `ReadBook.loadContent(index)` ✅
- **未做**：拖动进度条跳「章内位置」的真机验证（`seekToProgress` 已实现并编译，
  但没在设备上点过滑杆确认落点）。见「未达成」。

## C3 — 显示抽屉 → **PASS（字号 / 主题），其余如实未验**

打开「字体」→ 抽屉浮出，`uiautomator dump` 读到：
```
text="字号" text="24"   ← 当前真实配置，不是写死的默认值
text="字距" text="0"
text="行距" text="10"
text="段距" text="6"
text="翻页" + 覆盖/滑动/仿真/滚动/无（"覆盖"已选中）
text="主题" + 微信读书/白/米黄/绿/紫/蓝（6 个色块）
```
截图 `out/m0-s7b-style.png`。

### ★ 字号：第一版是错的，审核抓出后已修

> ⚠️ **第一版证据造假（审核 B2 指出）**：我写「页数 2→4」当作「实时生效」的证据。
> 实际那个 2→4 是**重启后**的结果。实时路径上：页脚**不动**（还是 1/4），
> 而且拖动时正文出现**新旧排版叠加的重影**。
> 这是把重启结果当成实时证据呈现 —— **属 1.8-B ④「没有对应证据却声称完成」**。

**根因（审核 B1 指出）**：`ConfigChannel.TEXT_METRICS` 我写成 `[2, 6, 9, 11]`，
而引擎 `ReadStyleDialog:152-166` 四个滑杆全都是 `arrayListOf(8, 5)` = `CHAPTER_STYLE + LOAD_CONTENT`。
`2/6/9/11` 只**重画当前页**，不**重新分页** → 页数不重算 + 重影。

**修复后实测（实时，不重启）**：
```
字号 34（面板显示）→ 拖到 17
页脚 1/4  →  1/2        ← 实时就变了
面板 17 / 0.1 / 12 / 2
```
**持久化**：`files/readConfig.json` 的 `[1] 预设1: textSize=17`
（当前 `readStyleSelect=1`，生效的就是预设1）。
截图 `out/m0-s7b-live-fontsize.png`。

### ★ 主题：落盘正确，但实时切换有缺陷

- 切到「白」+ **重启阅读器** → 白底黑字，完全正确（`out/m0-s7b-theme-restart.png`）
- `files/readConfig.json` 里 `[1] 预设1: bg=#FFFFFF text=#000000` ✅
- **但实时切换不完整**：背景变白、正文还留着旧颜色（白底白字），
  必须重启才正常。**这是真实缺陷，见 DEV-039。**

### C3 其余项：如实未验
字距/行距/段距/缩进/翻页动画的滑杆**都能点、都会写回配置**，
但**没有逐项做「改了之后正文真的变了」的设备验证**。见「未达成」。

## C4 — 首启九宫格引导 → **PASS**

首次进阅读器 → 蒙层出现（`out/m0-s7b-guide.png`）：
```
text="点击区域说明"
text="随时可以在「设置」里改"
九格：菜单/菜单/菜单 · 上一页/菜单/下一页 · 下一页/下一页/下一页
每格下方标「左上/上/右上/左/中/右/左下/下/右下」
text="点任意位置关闭"
```
- 任意点击 → 关闭 ✅
- 写入 `SharedPreferences("reader_guide").tap_zones_guide_seen = true` ✅
- **实测第二次进阅读器不再出现** ✅

## C5 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS

$ git status --short android/app/src/main/java/io/legado/app/  → 空
```
本步**没动 manifest、没动 verify-verbatim.sh**（白名单无需扩）。

## C6 — 构建与测试 → **PASS（含两次真变异）**

```
$ bash ./gradlew :app:assembleDebug            → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2175 failures=0 errors=0
```
**2175 = M0-S7a 的 2158 + 本步新增 17**（`ReaderMenuModelsTest`）。零警告。

### 变异测试（两次都真的变红）

| 变异 | Director 记录 | 审核实测 |
|---|---|---|
| `THEME` 改回错版 | 「3 个 FAILED」 | **只有 1 个**（`themeChannelsMatchEngineReadStyleDialog`） |
| `PageTurn` 写死 `9` | 「4 个 FAILED」 | 审核未跑，不能背书 |

> ⚠️ **审核 B5 指出：第一版记的「3 个」不准确，实测 1 个。**
> 我记的是「整个测试类跑下来有几行 FAILED」，其中混进了编译/连带失败。
> **按实测改正为 1 个**（那 1 个正是精确守 THEME 组合的断言，测试仍然有效）。
> 第二次变异（PageAnim）审核没跑，我保留记录但**标注为未复核**。

**结论：变异确实能命中**（THEME 那条 1 红已由审核独立复现），
但**数字必须以实测为准，不许估**。

---

## 本轮踩掉的坑（都有实测依据）

| # | 坑 | 表现 | 修法 |
|---|---|---|---|
| 1 | 栏底用 `MaterialTheme.colorScheme.surface.copy(alpha=0.92)` | 深色阅读主题下栏底几乎透明，正文糊在栏上 | 改用**阅读主题自己的背景色** 96% 不透明 |
| 2 | `THEME` 通道漏了 `5` | 切「白」→ **白底白字**，文字颜色换不掉 | 逐字照抄引擎 `ReadStyleDialog:177` 的 `arrayListOf(1,2,5)` |
| 3 | 切主题后排版缓存没清 | 同上 | 加 `ReadBook.clearTextChapter()` |
| 4 | `ReadBookConfig.bgStr` 在 `config` 上不在类上 | 编译失败 | `cfg.config.bgStr` |
| 5 | `setTheme` 与 `AppCompatActivity.setTheme` 冲突 | 编译失败 | 改名 `applyReaderTheme` |
| 6 | `observeEvent` 是 `AppCompatActivity` 的 inline reified 扩展 | 在成员函数里类型推断失败 | 直接用 `LiveEventBus.get(...).observe(this)` |
| 7 | `TextChapter` 没有 `charSize` | 编译失败 | 用 `getReadLength(pageSize-1)` 推章长 |

---

## 未达成（如实登记）

1. **C3 的字距/行距/段距/缩进/翻页动画**：控件能点、配置会写回，
   但**没做「改完正文真的重排」的设备验证**。字号那一项做了，这些没做。
2. **C2 的拖动进度条跳章内位置**：`seekToProgress` 已实现，未在设备上验证落点。
3. **表情「朗读」入口是空的**（TTS 是 R-RDR-8 的 P1，本步明确不做）。
4. **DEV-039 主题实时切换不完整**（需重启才完全生效）。

按规格「如果预算不够，做完 1-3 就停，如实报告 4-5 未做」的要求，
**没有为任何一项做假开关**。
