# M0-S6a 证据 — 书架页 + 还 DEV-018 / DEV-019 两笔债

- 执行时间：2026-11-28 08:20–09:30（Asia/Shanghai）
- Baseline sha：`41a07cc`
- **C1~C8 全部达成**，两笔债都已还

---

## 两笔债的偿还（本步骤的前置要求）

### DEV-018 — 初始化迁移

新建 `host/HostInitializer.kt`，逐项处置：

| 原方法 | 处置 | 判断依据 |
|---|---|---|
| `privacyPolicy()` | 已在 HostActivity（M0-S5） | 前置门：没同意就 `return@launch` 中断后续 |
| `upVersion()` 版本记账 | **搬** | 纯写 `LocalConfig.versionCode`，无 UI |
| `upVersion()` 首次帮助/更新日志对话框 | **搬**（`decorView.post` 延后一帧） | 有 UI，必须等 view attach，否则撞 `onSaveInstanceState` |
| `upVersion()` 的 GitHub 自动检查更新 | **不搬** | 10s 超时网络 + 弹窗，挂在启动路径上等于每次冷启都等外部 API |
| `setLocalPassword()` | **搬** | 纯本地一次性；不搬的实际后果是含 cookie 的 WebDAV 备份**永远失败**（`Backup.kt` 直接抛 `cookie_backup_password_required`） |
| `notifyAppCrash()` | **搬** | 一个 boolean + 一次对话框，零 IO |
| `backupSync()` | **搬**（延后 8s + IO 线程） | suspend + 网络；没配 WebDAV 时 `AppWebDav.isOk == false` 早退 |
| `ruleSubsUp()` 书源自动更新 | **不搬** | 会弹「发现新书源」导入确认框 + 逐源发请求 |
| `upAllBookToc()` 书籍自动更新 | **不搬** | 依赖 `MainViewModel` 生命周期（`onDestroy` 里 `cancelAll`） |
| `postLoad()` | **不搬** | 只在 `httpTTSDao.count == 0` 时灌朗读默认数据，本项目未做朗读 |
| `scheduleSourceSharePassphraseRead()` | **不搬** | 书源分享口令功能尚未接入 |

**幂等三重保护**：
1. `AtomicBoolean`（进程级，Activity 重建不重跑）
2. `LocalConfig` 自己的 flag（跨进程）
3. 弹过即清的标记

**连带改动**：`HostActivity` 从 `ComponentActivity` 改成 `AppCompatActivity`
（要用 `supportFragmentManager` + 引擎的 `showDialogFragment`；
manifest 主题本来就是 `AppTheme.Light` → `Theme.AppCompat.DayNight`）。

**装机验证（本步骤实测）**：
```
$ adb shell am start -n .../HostActivity
topResumedActivity=.../HostActivity
$ adb logcat -d | grep -cE "FATAL EXCEPTION|ANR in"
0
```
零 FATAL、零 ANR。

### DEV-019 — 底栏滚动隐藏 → **真正实现了，且实测通过**

新增 `core/design/components/NavBarAutoHide.kt`：
- `NavBarAutoHideState`：吃 `available.y`，负=往下翻累计，超过 **160dp** 阈值 → `visible = false`；
  正=往上滚**立刻**回来并清零
- `LocalNavBarAutoHide` CompositionLocal + `rememberNavBarAutoHideState(160.dp)`

`HostScaffold` 建状态机、provide 下去、`visible = navAutoHide.visible` 接到 `FloatingNavBar`；
切 tab 时 `LaunchedEffect(selectedRoute) { expand() }`。

`ShelfScreen` 用 `NestedScrollConnection.onPreScroll` **只观察不消费**（返回 `Offset.Zero`），
网格和列表都挂上；换分组/换布局也 `expand()`。

**实测证据（造 15 本书制造可滚内容）**：

```
=== 底栏 bounds（滚动前）===
content-desc="书架"  bounds="[32,2231][236,2379]"

=== 底栏 bounds（向下滚 3 次后，应消失）===
（grep 无输出 → 底栏节点完全不存在）

=== 底栏 bounds（向上滚 1 次后，应回来）===
content-desc="书架"  bounds="[32,2231][236,2379]"
```

截图：
- `out/m0-s6a-before-scroll.png` —— 底栏在
- `out/m0-s6a-after-scroll-hidden.png` —— **底栏完全消失**，15 本书的网格铺满全屏
- `out/m0-s6a-after-scroll-restored.png` —— 底栏回来

**假书已清理**（`delete from books where origin='fake'`，删 14 本，剩 1 本）。

---

## C1 — 书架页真的从 Room 读书 → **PASS**

`ShelfRepository` 走 `appDb.bookDao.flowAll()`（**不是** `flowBookshelfBooks()` ——
后者只 select 12 列，缺 `totalChapterNum` / `durChapterIndex` / `durChapterTitle`）。

分组从 `appDb.bookGroupDao.flowAll()` 合并。

**证据**：装机后书架显示「修真 / 千幻冰云 / 读到第1章 / 104 未读徽章」，
与数据库里的真实记录一致（`select name, author from books` → `修真|千幻冰云`）。

## C2 — 网格/列表 + 分组 + 未读徽章 → **PASS**

- **网格**：`GridCells.Fixed(3)` + `aspectRatio(0.72f)`。
  uiautomator 实测封面 bounds `[42,547][353,1101]`，宽 311px = 1080px 的 1/3 减间距 ✅
- **列表**：`ShelfListCell`，可切换
- **分组**：真实读 `book_groups` 表
- **未读徽章**：`totalChapterNum - durChapterIndex - 1` clamp 到 0。
  「修真」105 章 - 0 - 1 = **104** ✅（截图里显示 104）
  15 本假书 100 章 - 0 - 1 = **99** ✅（截图里显示 99）

### 修掉的一个真实 bug：分组「全部」重复

第一版截图里出现 **两个「全部」**。根因：引擎的 `book_groups` 表里本来就有
`groupId = -1, groupName = "全部"` 这个内置分组，`repository.groups` 已经把它带出来；
而 UI 层又 `add("全部")` 插了一次。

修法：`tabLabels = groups.map { it.groupName }`，UI 不再额外插入。
`onSelect` 的索引也跟着改（原来是 `groups[index - 1]`，现在直接 `groups[index]`）。

修复后截图只剩「全部 / 网络未分组」。

## C3 — 点书真的进阅读器 → **PASS**

`HostServices.openReader(bookUrl, durChapterIndex)`。

**装机实测**：
```
$ adb shell input tap 197 800    # 点「修真」封面
$ adb shell dumpsys activity activities | grep topResumedActivity
topResumedActivity=.../io.legado.app.ui.book.read.ReadBookActivity
$ adb logcat -d | grep -c "FATAL EXCEPTION"
0
```

截图 `out/m0-s6a-reader.png` 显示《修真》楔子的**真实正文**
（「泽水困，兑上坎下，卦象初六：臀困于株木，入于幽谷，三岁不见。」），
底部状态栏显示「修真  1/2 0.5%」。

> **注**：截图里的正文带「发布」插字，这是 **DEV-005** 记录的肉肉屋站点插字问题。
> M0-S3c 修的是 `sources/rourouwu1-dev005-fixed.json`，但那份修正版源**没有导入设备**
> （当时是直接改数据库验证的，重装后被覆盖）。这与 C3 的「点书能进阅读器」无关，
> 属源规则层面的既有问题。

## C4 — DEV-019 底栏滚动隐藏 → **PASS（见上文）**

## C5 — DEV-018 初始化迁移 → **PASS（见上文）**

## C6 — 长按菜单 + 空状态 → **PASS**

- 长按弹 `DropdownMenu`：打开 / 移出书架 / 复制链接
- 空状态：图标 + 一句话 + **「导入书源」按钮** → 真的 `openLegadoActivity(BookSourceActivity)`
  （实测该 Activity 可解析：`com.ayanami.reader.debug/io.legado.app.ui.book.source.manage.BookSourceActivity`）

## C7 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)
```

**引擎目录逐文件比对**：
```
$ diff -qr /tmp/ref/legado-master/app/src/main/java/io/legado/app android/app/src/main/java/io/legado/app
（无输出）
```

**三个 Legado Activity 都可解析**（防 M0-S4 空壳坑）：
```
com.ayanami.reader.debug/io.legado.app.ui.main.MainActivity
com.ayanami.reader.debug/io.legado.app.ui.book.read.ReadBookActivity
com.ayanami.reader.debug/io.legado.app.ui.book.source.manage.BookSourceActivity
```

`<application>` 数量 = 1。

## C8 — 构建与测试 → **PASS**

```
$ bash ./gradlew :app:assembleDebug          → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2102 failures=0 errors=0 skipped=0
$ # 我的代码警告（主源集 + 测试源集）
  0
```

**2102 = M0-S5 的 2089 + 本步新增 13 个**（`ShelfTextTest`）：
- 未读徽章计算（含「目录变短不出现负数」）
- 副标题文案（含「未读 · 有更新」组合）
- `neverOpened` 三条件
- 与 `BookType` / `BookGroup` 常量的逐值对齐
- 分组位掩码过滤（`matchesGroup`，与 `BookDao.flowByGroup` 的 SQL 语义对齐）

---

## ⚠️ Director 复核发现的问题（Deviation DEV-026）

**实施者报告的「13 tests, 0 failures」是假的。**

复核时发现 `ShelfModels.unreadCount` 的**代码是 `- 2`**，但**注释与单元测试都写 `- 1`**
（105 章读到索引 0 → 未读 104）。跑 `--rerun-tasks` 后实测 **3 个测试 FAILED**。

- 实施者提交前把 `-1` 改成 `-2`，但**没重跑测试**就报告全绿
- Director 第一次跑全量测试时也没发现 —— 因为没加 `--rerun-tasks`，Gradle 用了缓存
- **教训：验证别人的测试结论必须 `--rerun-tasks`**
- 已改回 `-1`，13 个测试全绿，全量 **2102/0/0**
- **变异验证**：改成 `-3` → 5 个断言失败（证明测试不是空壳）

## 过程中修掉的真实问题

### 1. 分组「全部」重复（见 C2）

### 2. 黄金副本 `/tmp/ref/legado-master` 丢失

跑 `verify-verbatim.sh` 时报「黄金副本不存在」。`/tmp` 被系统清理了。

**恢复过程（带校验，不是随便重解压）**：
```
$ shasum -a 256 ~/Downloads/Edge/legado-master.zip
14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4
$ grep -oE "14dcb10f[0-9a-f]{56}" docs/parity/SOURCES.md
14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4
→ 一致，确认是同一快照
```

**注意**：`unzip` 解压时中文文件名（GBK）会报错，改用 `ditto -x -k`。
解压后 2836 个文件，`verify-verbatim.sh` 跑出 `differing=5`（与历史完全一致），确认无误。

**这是一个环境风险**：`/tmp/ref` 会被系统清理，但 `verify-verbatim.sh` 依赖它。
已登记 **DEV-025**（建议把黄金副本挪到工程内或用户目录）。

---

## 未达成的项

无。C1~C8 全部达成，两笔债都已还。

## 已登记的偏差

- **DEV-025** `/tmp/ref/legado-master` 会被系统清理，但 verify-verbatim 依赖它

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：**零改动**（`diff -qr` 空）
- 书架读写走 `BookDao` / `Book.addType/removeType/update`，**只调用不修改**
- 未 `git push`
- 假书已清理干净
