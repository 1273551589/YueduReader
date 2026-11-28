# M0-S7 — 阅读器

- Baseline sha：`5c2b337`（分支 `rebuild`）
- 前置：M0-S6（书架/历史/书源/设置）全部 PASS

## Director 已核实的架构事实（**决定整个方案，务必先读**）

### ① `ReadView` 会强制 cast 宿主 Activity

```kotlin
// ReadView.kt:136
val callBack: CallBack get() = activity as CallBack
```

→ **不能**把 `ReadView` 挂在一个不是 `ReadView.CallBack` 的 Activity 上，
否则 `ClassCastException`。

### ② 契约是 **42 个成员**，不是 13 个（上一版严重低估）

> ⚠️ **SPEC-DEFECT 记录**：上一版写「`CallBack` 只有 13 个成员，所以自己的 Activity 实现它完全可行」。
> **不完整**。实测宿主 Activity 必须实现**四个**接口：

| 接口 | 成员数 | 谁 cast | 证据 |
|---|---|---|---|
| `ReadView.CallBack` | 13 | `activity as CallBack` | `ReadView.kt:136` |
| `ReadBook.CallBack` | 12 | 需显式 `ReadBook.register(this)` | `ReadBook.kt:2228` |
| `ContentTextView.CallBack` | **17** | `activity as CallBack` | **`ContentTextView.kt:111`（上一版完全没提）** |
| `LayoutProgressListener` | 3（有默认实现） | 同上继承 | `ReadBook.CallBack : LayoutProgressListener` |

**`ContentTextView` 是隐藏地雷**：
`PageView.init` → `ViewBookPageBinding.inflate` → `ContentTextView.init { activity as CallBack }`。
只实现 `ReadView.CallBack` 会在 **`ReadView` 构造时**就炸。

它要求宿主提供 `pageFactory` / `pageDelegate` / `headerHeight` / `imgBgPaddingStart`
—— 这四个**依赖 `ReadView` 实例本身**，构成循环依赖。

**解法（引擎自己就是这么写的）**：用 `get()` 惰性委托：

```kotlin
private lateinit var readView: ReadView

override val pageFactory get() = readView.pageFactory
override val pageDelegate get() = readView.pageDelegate
override val headerHeight get() = readView.curPage.headerHeight
override val imgBgPaddingStart get() = readView.curPage.imgBgPaddingStart
```

`ReadBookActivity.kt:299-312` 就是这么做的（`get() = binding.readView.xxx`）。
**这条不写清，代码必炸。**

### ③ `ReadView` **不依赖 ViewModel**，读的是全局单例 `ReadBook`

```kotlin
ReadBook.curTextChapter      // ReadView.kt:1116
ReadBook.durPageIndex        // ReadView.kt:1118
```

而 `ReadBook` 是 `object ReadBook : CoroutineScope by MainScope()`（`model/ReadBook.kt:146`）。

### 结论：正确路线

```
自己的 ReadActivity
  ├─ 实现 ReadView.CallBack（13 个方法）
  ├─ ReadBook.resetData(book) → ReadBook.upData(book) → ReadBook.setProgress(progress)
  └─ AndroidView { ReadView(it, attrs) }   ← attrs 用 XML 里的空 ReadView 拿
```

**不是**桥接到 `ReadBookActivity`。规格 R-RDR-1 要求「菜单/面板用 Compose 重写」，
桥接等于没做。

### ④ `attrs` —— **Director 上一版写错了，以下是实测修正**

> ⚠️ **SPEC-DEFECT 记录**：上一版这里写「已核实 `AttributeSet(context, null)` 语法可行」。
> **那是编造的**。实测 `javap` 结果：
> ```
> public interface android.util.AttributeSet { ... }
> ```
> `AttributeSet` 是 **interface**，不存在任何构造器。
> 这与 1.8-B ④「没有对应证据却声称完成」是同一类错误，由实施者当场抓出。

**正确做法**（实施者提出，已复核语法）：

```kotlin
private fun readViewAttrs(): android.util.AttributeSet {
    val parser = android.util.Xml.newPullParser()
    parser.setInput(java.io.StringReader("<${ReadView::class.java.name}/>"))
    parser.next()   // 必须推进到 START_TAG，asAttributeSet 才拿到节点
    return android.util.Xml.asAttributeSet(parser)
}
```

**为什么不能 `LayoutInflater.inflate(R.layout.activity_book_read)`**：
那会连 `ReadMenu` / `SearchMenu` / `ParagraphReadView` 一起 inflate，
而它们的 `init` 里有 `activity as CallBack`（`ReadMenu.kt:76`、`SearchMenu.kt:33`），
在 Compose 的 `AndroidView` 工厂里会直接 `ClassCastException`。

**`attrs` 是否真被用**（这条 Director 核实过，是对的）：
`ReadView` 自己不读任何自定义属性，`attrs` 只原样传给 `FrameLayout(context, attrs)`。


---

## ⚠️ 重新拆分（第一轮实施后调整）

第一轮实施者用全部预算读源码，**一行 `ReadActivity` 都没写出来**，
但定位出三处 SPEC-DEFECT（已修，见上）。结论：**这一步骤的工作量是原估的 3 倍**。

因此再拆：

| 步骤 | 范围 | 状态 |
|---|---|---|
| **M0-S7a-1**（本步） | `ReadActivity` 起来 + 正文渲染 + 状态 A + 进度保存恢复 | **做这个** |
| M0-S7a-2 | 目录跳转 / 书签 / 净化 / 章节切换 / 文本选择 | 下一步 |
| M0-S7b | 状态 B 菜单 + 状态 C 显示抽屉 + 首启九宫格引导 | 再下一步 |

**本步只做 S7a-1**。C2 的「至少 3 个回调被触发」放宽为
**`screenOffTimerStart` 一个即可** —— 它在 `upContent` 里每次刷新都调，是最容易拿的证据。

## 目标（原有拆分，保留供参考）

规格 Part 3 §3.4 ⑧ 有三个状态（A 沉浸 / B 菜单 / C 显示抽屉），
加上首启九宫格引导，一次做不完。**拆成 S7a / S7b**：

### M0-S7a（本步）：把 `ReadView` 弄进自己的 Activity + 状态 A
- `ReadActivity` 能打开一本书并显示正文
- 实现 `ReadView.CallBack` 13 个方法（先做最小可用：菜单开关、目录、上一章/下一章）
- **状态 A（沉浸态）**：正文 + 页眉页脚六个微文字位，无任何 chrome
- 从书架点封面 → 进自己的 `ReadActivity`（不是 `ReadBookActivity`）
- 进度保存/恢复（`BookProgress`）

### M0-S7b（下一步）：状态 B 菜单 + 状态 C 显示抽屉 + 首启引导
- 上/下圆角半透明栏、进度气泡、四个入口（目录/朗读/字体/设置）
- 显示抽屉（字号/字距/行距/段距/缩进/五种翻页动画/六种主题）
- 设置抽屉（音量键翻页/常亮/方向/隐藏状态栏/3×3 点击区 14 动作）
- 首启九宫格引导（R-RDR-2，dismiss 后记住）

---

## M0-S7a 验收标准

### C1 — 自己的 ReadActivity 能显示正文（**核心**）
- 从书架点「修真」封面 → 打开**自己的** `ReadActivity`（`topResumedActivity` 是它，不是 `ReadBookActivity`）
- 正文真的渲染出来（uiautomator dump 能读到章节文字）
- **必须证明不是桥接**：`dumpsys` 显示的是 `com.ayanami.reader.read.ReadActivity`（或你自己的包名）

### C2 — `ReadView.CallBack` 13 个方法真的实现
- 编译通过（漏实现会编译失败）
- **至少 3 个回调被真实触发过**：
  - `showActionMenu`（点中间）
  - `openChapterList`（如果菜单已接）
  - `screenOffTimerStart` 或 `sureNewProgress`
- 每个都要有 logcat 或 UI 证据

### C3 — 状态 A 沉浸态

> ⚠️ **SPEC-DEFECT 记录**：上一版写「页眉左=时间、页眉右=电量；页脚左=章节名、页脚右=页码」。
> **与资产不符**。`assets/defaultData/readConfig.json` 第一项（微信读书主题）实际是：
> ```
> tipHeaderLeft = 1   (章节名)
> tipHeaderRight = 2  (时间)
> tipFooterLeft = 7   (书名)
> tipFooterRight = 6  (页码/总页 + 进度)
> ```
> 且 **`hideStatusBar` 默认 false** → `PageView.upTipStyle` 里
> `llHeader.isGone = !hideStatusBar` → **页内页眉整个隐藏**，
> 时间/电量交给**系统状态栏**。

- 无任何 chrome（没有顶栏/底栏/按钮）
- **页脚**两槽在默认配置下可见：书名 + `N/M  P%`（`uiautomator dump` 能读到）
- **页眉**：默认配置下页内不显示（见上）；要验证四槽必须
  `putPrefBoolean("hideStatusBar", true)` 后重进
- **两个状态都要截图**，不许只挑好看的那个
- 状态栏/导航栏处理正确（`WindowInsetsControllerCompat`）

**注意**：`uiautomator dump` **不含系统状态栏节点**
（实测 dump 只有 6 个节点，package 全是自己的）。
所以「时间/电量」在默认配置下**dump 拿不到**，只能靠截图。

### C4 — 进度保存与恢复（R-RDR-7）
- 读到第 N 页 → 退出 → 重进 → **回到第 N 页**（不是回到章节开头）
- 查 DB 验证 `books.durChapterIndex` / `durChapterPos` 真的更新了

### C5 — 书架入口改成本 Activity
- `ShelfScreen` 的 `onOpen` 从 `openReader`（桥接）改成打开自己的 `ReadActivity`
- `HostServices.openReader` 的实现要改（**注意：`openReader` 是 M0-S5 的契约方法，
  改实现不改签名**）

### C6 — 引擎零回归
- `./scripts/verify-verbatim.sh` → `VERDICT: PASS`
- `io/legado/app/**` 零改动
- Legado 的 `ReadBookActivity` 仍可解析、仍能打开（**不能因为你的改动让它坏掉**）

### C7 — 构建与测试
- `:app:assembleDebug` / `:app:testDebugUnitTest --rerun-tasks` 全绿
- 我的代码零警告
- 新增至少 3 个单测（进度换算 / CallBack 动作映射 / 页眉页脚槽位文案）

### C8 — 明确声明 S7b 未做的部分
- B/C 状态、首启引导 → 登记为 S7b，**不要假装做了**
- `DEVIATIONS.md` 新增条目

---

## 文件白名单

**允许新建/修改**
- `android/app/src/main/java/com/ayanami/reader/feature/read/**`
- `android/app/src/main/AndroidManifest.xml`（**只允许新增一个 `<activity>`**，
  在**已有的** `<application>` 块内，不许新建 `<application>` 块 —— M0-S4 的教训）
- `android/app/src/main/java/com/ayanami/reader/host/HostServicesImpl.kt`（改 `openReader` 实现）
- `android/app/src/main/java/com/ayanami/reader/feature/shelf/ShelfScreen.kt`（如需）
- `android/app/src/test/java/com/ayanami/reader/feature/read/**`
- `docs/parity/steps/M0-S7a-evidence.md`
- `docs/parity/STEP-LEDGER.md`、`docs/parity/DEVIATIONS.md`
- `out/m0-s7a-*.png`

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（★ 引擎零改动）
- `android/app/src/main/res/**`、`assets/**`、`schemas/**`
- `/tmp/ref/**`、`_legacy/**`、`docs/rebuild/**`
- 已完成的 feature（history/source/settings）

## 禁止事项

1. **不许桥接到 `ReadBookActivity`** —— 那等于没做（规格要求 Compose 重写菜单）
2. **不许猜 `AttributeSet` 的拿法** —— 先验证，两种方案选能跑的那个
3. **不许改引擎**（`io/legado/app/**` 零改动，包括不许改 `ReadView` 的 cast）
4. 不许造假的「菜单已实现」（S7b 才做）
5. **测试必须 `--rerun-tasks`**（DEV-026）
6. **界面写完要真的点开一本书看正文**（M0-S6b 教训：能渲染 ≠ 功能可用）
7. 不许 `git push`，不许转交会话

## 环境

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android` |
| **JDK21（必须）** | `export JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Gradle | `bash ./gradlew`（**cwd = `android/`**） |
| 设备 | `emulator-5554`，`adb` 在 `/Users/mac/android-sdk/platform-tools/` |
| 黄金副本 | `/tmp/ref/legado-master` |

## 基线数据

- 书架 1 本：**修真 / 千幻冰云 / 105 章 / 读到第 1 章（索引 0）**
- `books` 表：`name=修真, type=8, durChapterIndex=0`
- 书源 44 条
- `readRecord` 0 条

## 关键参考文件（已在上面引用，自己再读一遍）

- `io/legado/app/ui/book/read/page/ReadView.kt:136`（cast）、`:1245`（CallBack）
- `io/legado/app/model/ReadBook.kt:146`（object）、`:661 upData`、`:737 setProgress`
- `io/legado/app/ui/book/read/ReadBookActivity.kt`（看它怎么初始化，**照抄初始化顺序，
  但不要照抄它的 ViewModel 依赖**）
- `io/legado/app/help/book/BookProgress.kt`（进度结构）
