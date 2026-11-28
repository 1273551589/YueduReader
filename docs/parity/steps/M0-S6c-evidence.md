# M0-S6c 证据 — 设置页 + M0-S6 全链路验收

- 执行时间：2026-11-28 15:40–16:15（Asia/Shanghai）
- Baseline sha：`43d4e01`
- **C1~C8 全部达成**

---

## 修掉的现状问题

M0-S6b 为了先落地书源管理，把 `SettingsModule` 的 `settings/home` **直接换成了 `SourceScreen`**
——「我的」tab 点进去是书源列表，设置页本身缺失。本步已恢复。

## Director 先核实的三个事实（避免重犯 M0-S6b 的类名错误）

| # | 核实项 | 结论 |
|---|---|---|
| 1 | `io.legado.app.ui.login.LoginActivity` | **不存在**。`ui/login/` 下只有 `SourceLoginActivity`（**书源**登录） |
| 2 | `OtherConfigFragment` 包含什么 | 缓存 + 下载 + 数据库 + MCP + 源编辑限制 + hosts + JSON 格式**全在一页** |
| 3 | `ConfigTag` 的真实值 | `myMore` / `otherConfig` / `themeConfig` / `backupConfig` / `coverConfig` / `coverFontConfig` / `welcomeConfig`（7 个，**没有「阅读设置」**） |

**因此**：
- 不做「账号与登录」行（引擎没有通用账号页，造假的比不放更糟 → DEV-031）
- 「内容显示 / 缓存 / 阅读」**合并成一行「内容与缓存」**（三行指向同一页会像 bug → DEV-030）

## C1 — 「我的」tab 是真设置页 → **PASS**

装机截图 `out/m0-s6c-settings.png`：
```
┌─────────────────────────┐
│ [阅] 阅读               ＞│  ← App 标题块（紫色圆角图标）
│      你的私人书房         │
├─────────────────────────┤
│ 阅读历史               ＞│
│ 阅读记录同步           ＞│
├─────────────────────────┤
│ 内容与缓存             ＞│
├─────────────────────────┤
│ 书源与 MOD             ＞│
│ 外观与主题             ＞│
│ 欢迎页配置             ＞│
├─────────────────────────┤
│ 备份与恢复             ＞│
│ 关于                   ＞│
└─────────────────────────┘
阅读 · 基于 Legado 引擎
```

**8 行**（验收要求 ≥8）。视觉符合 Part 3 §3.4 ⑩：
- App 标题块（图标 + 名 + 副标题）
- 四个分组用**留白**分隔，**没有分隔线**
- 每行右侧 `＞`

## C2 — 每行都能真的打开 → **PASS（八行逐个实测）**

| 行 | 实测 `topResumedActivity` | 结果 |
|---|---|---|
| 阅读历史 | `com.ayanami.reader.host.HostActivity` + UI 显示「阅读历史 / 还没有阅读记录」 | ✅ 自有二级页 |
| 阅读记录同步 | `io.legado.app.ui.about.ReadRecordActivity` | ✅ |
| 内容与缓存 | `io.legado.app.ui.config.ConfigActivity` | ✅ |
| 书源与 MOD | `com.ayanami.reader.host.HostActivity` + UI 显示「书源（44）」 | ✅ 自有二级页 |
| 外观与主题 | `io.legado.app.ui.config.ConfigActivity` | ✅ |
| 欢迎页配置 | `io.legado.app.ui.config.ConfigActivity` | ✅ |
| 备份与恢复 | `io.legado.app.ui.config.ConfigActivity` | ✅ |
| 关于 | `io.legado.app.ui.about.AboutActivity` + UI 显示「About / legado·D / Contributors / What's new」 | ✅ |

### ★ 四个 `ConfigActivity` 行打开的是**四个不同子页**（审核实测快照）

这是本轮最容易被漏的验收点 —— 四个 tag 都进 `ConfigActivity`，如果 tag 没生效
就会全部落在同一页，用户的「外观」和「备份」会是一坨东西。

| tag | 首屏文本（审核独立实测） | |
|---|---|---|
| `otherConfig`（内容、缓存与杂项） | Other settings / Language / Auto-refresh / **Start page** / User agent | 页 A |
| `themeConfig`（外观与主题） | Theme settings / **THEME MODE** / Change icon / Immersive status bar / font scale / Theme list | 页 B |
| `welcomeConfig`（欢迎页配置） | Launch interface style / **欢迎页显示时间** / Customize the welcome page / Background image | 页 C |
| `backupConfig`（备份与恢复） | Backup and restore / **WebDav settings** / WebDav server address / Sub dir / Device name | 页 D |

四页文本互不重叠 ⇒ `configTag` 路由真实生效。
源码佐证：`ConfigActivity.onActivityCreated` 按 tag 分发到
`Other/Theme/Backup/WelcomeConfigFragment`，各自 `addPreferencesFromResource(pref_config_*)`。

> **第一次测「关于」时误判**：连续 `input tap` + `BACK` 节奏太快，上一页还没退出就判了。
> 加 7 秒冷启动 + 单独验证后确认正确 —— **这才是 `AboutActivity`**。
> 教训：自动化遍历时 `BACK` 之后要等页面真的消失，不能只看下一个 `dumpsys`。

**返回测试**：`BACK` 后回到设置页（UI 出现「你的私人书房」）。

## C3 — 书源管理作为一行 → **PASS**

「书源与 MOD」→ `SourceScreen`（44 条列表，UI 显示「书源（44）」+「po18gw」）
→ `BACK` → 回到设置页。

截图 `out/m0-s6c-sources-from-settings.png`。

## C4 — M0-S6 全链路 → **PASS**

| 链路 | 实测 |
|---|---|
| 书架 ⏱ → 历史 → 返回书架 | 进「阅读历史」→ 回「共 1 本」 ✅ |
| 书架 → 我的 → 书源 → 返回我的 | 进「书源（44）」→ 回「你的私人书房」 ✅ |
| 我的 → 阅读历史 → 返回我的 | 进「阅读历史 / 还没有阅读记录」→ 回「你的私人书房」 ✅ |

## C5 — 底栏 5 tab 全部可达 → **PASS**

```
tab0(书架) → HostActivity   FATAL=0
tab1(书城) → HostActivity   FATAL=0
tab2(Pixiv) → HostActivity   FATAL=0
tab3(搜索) → HostActivity   FATAL=0
tab4(我的) → HostActivity   FATAL=0
```

## C6 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS

$ git status --short android/app/src/main/java/io/legado/app/ | wc -l
0
```

## C7 — 构建与测试 → **PASS**

```
$ bash ./gradlew :app:assembleDebug          → BUILD SUCCESSFUL
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2144 failures=0 errors=0
```

**2144 = M0-S6b 的 2135 + 本步新增 9**（`SettingsCatalogTest`）：
- 行数 = 8、顺序固定
- 每个 `Bridge` 行有非空全限定类名
- `ConfigActivity` 的行**都带 `configTag`**（漏了会打开默认页，最难查的那种 bug）
- `configTag` 值与 `ui/config/ConfigTag.kt` 逐字对齐
- 无重复标题

**我的代码零警告**（主源集 + 测试源集）。

### 变异测试（证明测试非空壳）
把「备份与恢复」的 `TAG_BACKUP` 改成 `null` → **1 个测试变红**：
```
SettingsCatalogTest > configActivityRowsCarryConfigTag FAILED
  AssertionError: 「备份与恢复」缺 configTag，会打开错误的页
```
（Director 初记「3 个」是按影响面估的，审核实测是 1 个 —— **按实测算**。）
恢复后全绿。

## C8 — 偏差登记 → **PASS**

见 DEV-030 / DEV-031 / DEV-032。

---

## 过程中修掉的问题

| # | 问题 | 修法 |
|---|---|---|
| 1 | `SettingsCatalog` 静态初始化崩（`ExceptionInInitializerError`） | `Row.Bridge` 不持 `Bundle`（JVM 单测里是 stub），只持 `configTag: String?`，`Bundle` 在 UI 层现造 |
| 2 | `SourceScreen` 没有 `onBack`，从设置页进不去也退不出 | 用 `BackHandler`，不改 `SourceScreen` 签名（那边是 tab 场景） |
| 3 | 引用了不存在的 `minimumInteractiveComponentSize` import | 删掉（`heightIn(min=52.dp)` 已够 48dp） |
| 4 | **每行缺线图标**（规格 §3.4 ⑩ 要求「line icon + title + chevron」） | `Row` 加 `icon: SettingIcon` 枚举 + UI 渲染 glyp，补 `everyRowHasIcon` 测试 |

**第 1 个值得记**：这是「Android 类进纯 JVM 单测」的经典坑。
第一版测试全红，报 `NoClassDefFoundError: Could not initialize class SettingsCatalog`。
**没有**去给整个工程开 `unitTests.returnDefaultValues`（那会掩盖其他 Android API 问题），
而是**把 `Bundle` 从数据类里彻底移出去** —— 数据层只持纯字符串，Android 类型只在 UI 层出现。

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：零改动
- 未 `git push`
- 每行都真的点过（不是只读代码）
