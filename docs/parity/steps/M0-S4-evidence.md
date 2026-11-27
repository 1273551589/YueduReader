# M0-S4 证据 — `:core:design` 设计系统 + 组件库 + Design Gallery

- 执行时间：2026-11-27 22:00–23:10（Asia/Shanghai）
- Baseline sha：`f403967`
- **本步骤 C1~C8 全部达成**

---

## C1 — 模块建立，构建通过 → **PASS**

```
android/core/design/
├── build.gradle.kts
├── consumer-rules.pro
└── src/
    ├── main/
    │   ├── AndroidManifest.xml
    │   └── java/com/ayanami/reader/design/
    │       ├── tokens/      ColorTokens / BadgeTokens / ShapeTokens /
    │       │                SpacingTokens / TypographyTokens / AccentTokens / TagTokens
    │       ├── theme/       AppTheme / SchemeGenerator
    │       ├── components/  AppBadge / TagPill / CapsuleTabRow / SectionHeader /
    │       │                FloatingNavBar / SearchBar / NovelCard / WaterfallCard /
    │       │                StateView / AppIcons
    │       └── gallery/     DesignGalleryScreen / GalleryActivity
    └── test/java/.../tokens/TokensTest.kt
```

`settings.gradle:69` 注册：`include ':core:design'`

**构建结果**
```
$ bash ./gradlew :core:design:assembleDebug
BUILD SUCCESSFUL in 9s

$ bash ./gradlew :app:assembleDebug
BUILD SUCCESSFUL in 26s
```

主工程没有被新模块拖垮。

## C2 — 令牌完整（逐值对照） → **PASS（38/38）**

脚本自动比对（不是人工核对）：从 `md.styl` 的 `md-light-tokens()` / `md-dark-tokens()`
提取 38 个语义色，与 `ColorTokens.kt` 的 `val` 逐项比较：

```
逐值对照: 38 / 38 一致
```

完整对照表见 `docs/parity/m0s4-tokens.md`。

**形状**（`md.styl:31-34`）：`sm 8PX / md 12PX / xl 28PX / full 999PX` → `ShapeTokens.SmDp/MdDp/XlDp/FullDp` 逐值相同。

**徽章**（`NovelCard.vue:17-22`）：R-18 `#fb7299` / 其他分级 `#ff3f3f` / AI `#536cb8` /
字数 `#cdeefe`+`#0b6aaf` / 点赞 `#ffe1e1`+`#ad0000` —— 由 `TokensTest.badge*` 5 个测试断言守护。

## C3 — 主题接入（动态取色，未降级） → **PASS**

**没有走静态降级。** 实现了真正的 seed → tonal palette：

- 模版用 npm `@material/material-color-utilities` 的 `SchemeTonalSpot(hct, isDark, 0)`
- Kotlin 移植在 Maven/JitPack 上**全部 404**（探测了 `dev.rosemoe` / `com.kyant` / `me.zhanghai` / `Kyant0`）
- **但**项目已依赖的 `com.google.android.material:material:1.14.0` AAR 里内嵌了 Google 官方 Java 移植
- 实测验证：抽出 `classes.jar`，JDK 21 反射探针，**6 seed × light/dark × 27 role**，
  与 npm 版逐值比对 **全部一致**：
```
#6750A4 light  primary=#65558F primaryContainer=#E9DDFF surface=#FDF7FF …
#6750A4 dark   primary=#CFBDFE primaryContainer=#4D3D75 surface=#141218 …
```

风险与退路见 `DEVIATIONS.md` **DEV-011**（`@RestrictTo` 内部 API；退路是 `seed=null` 走静态基线）。

## C4 — 组件库（10 个） → **PASS**

| # | 组件 | 文件 | 在 Gallery 可见 |
|---|---|---|---|
| 1 | `CapsuleTabRow` | `components/CapsuleTabRow.kt` | ✅ 截图第 1 区 |
| 2 | `SectionHeader` | `components/SectionHeader.kt` | ✅ 第 2 区 |
| 3 | `SearchBar` | `components/SearchBar.kt` | ✅ 第 3 区 |
| 4 | `AppBadge` | `components/AppBadge.kt` | ✅ 第 4 区 |
| 5 | `TagPill` | `components/TagPill.kt` | ✅ 第 5 区（同 tag 三连同色） |
| 6 | `OutlinedCapsuleButton` | `components/OutlinedCapsuleButton`（在 Gallery 内） | ✅ 第 6 区 |
| 7 | `NovelCard` | `components/NovelCard.kt` | ✅ 滚动第 1 屏 |
| 8 | `WaterfallCard` | `components/WaterfallCard.kt` | ✅ |
| 9 | `FloatingNavBar` | `components/FloatingNavBar.kt` | ✅ 第 9 区 |
| 10 | `StateView`（loading/empty/error 三态） | `components/StateView.kt` | ✅ 滚动第 1 屏三态全见 |

## C5 — Design Gallery 真跑起来 → **PASS**

**浅色**：`out/m0-s4-gallery-light.png` —— 已用 Read 目视确认
**深色**：`out/m0-s4-gallery-dark.png` —— 已用 Read 目视确认
**滚动补充**：`out/m0-s4-gallery-scroll1.png` / `scroll2.png` —— 确认第 7~12 区渲染正常

**目视确认到的内容**
- 胶囊 tab：选中「插画」是玫瑰色实心胶囊 + 白字，其余是淡底
- 分区标题：`👑 排行榜 ＞`、`✦ Pixivision ＞`、`⊙ 热门 ＞`（线图标 + 右侧箭头）
- 搜索栏：圆角 + 左侧放大镜 + 右侧搜索图标
- 徽章：`R-18`（粉 `#fb7299`）/ `R-18G`（红 `#ff3f3f`）/ `AI`（蓝 `#536cb8`）/ `12.3k`（蓝底）/ `2.1k`（红底）
- TagPill：「战斗」重复三次**都是同一个橙色**（hash 稳定）
- 三态页：loading 骨架 / empty「书架还是空的 + 导入书源」/ error「加载失败 + HTTP 403 + 重试」
- 强调色：8 个预设圆点 + Default 粉
- 语义色样板：primary/onPrimary、surfaceContainer、outline 等成对展示

**深色对比**：背景 `#141218`、tint 转暗色系，但**徽章与 tag 的 pastel 品牌色保持不变**（语义色不该被主题吃掉）。

**修过的一个真实缺陷**：深色下顶部出现「白底浅字」——
`enableEdgeToEdge()` 与系统栏图标明暗不联动。改为 `SideEffect { activity?.applySystemBarContrast(darkMode) }`
同时设置 window 背景色 + `isAppearanceLightStatusBars`，重截后正常。

## C6 — 硬编码颜色审计 → **PASS**

```
$ grep -rn "Color(0x" --include="*.kt" android/ | grep -v "^./core/design" | grep -v "/build/"
（空）
```

`core/design` 内 79 处（token 定义 + Gallery 的色值展示文本），全部在设计系统内 —— 这正是它该待的地方。

## C7 — Legado 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)
```

```
$ git status --short android/app/src/main/java/io/legado/app/ | wc -l
0
$ diff -qr /tmp/ref/legado-master/app/src/main/java/io/legado/app android/app/src/main/java/io/legado/app
（空）
```

**白名单从 1 个扩到 5 个**，但每个都有防护（见 DEV-016）：
| 文件 | 防护方式 | 实际改动 |
|---|---|---|
| `app/build.gradle` | **具名允许清单**（逐行白名单） | 2 行新增 |
| `gradle/libs.versions.toml` | 只允许纯新增 | 11 行新增（compose 依赖） |
| `build.gradle` | 只允许纯新增 | 1 行（compose 插件 apply false） |
| `settings.gradle` | 只允许纯新增 | 1 行（include :core:design） |
| `app/src/main/AndroidManifest.xml` | 只允许纯新增 | 5 行（注册 GalleryActivity） |

新增了 `check_build_files_additive_only()`：这 4 个文件**任何删除/修改行都会 FAIL**，
只有 `app/build.gradle` 继续走最严的逐行允许清单。

## C8 — 构建与测试 → **PASS**

```
$ bash ./gradlew :core:design:testDebugUnitTest --rerun-tasks
BUILD SUCCESSFUL in 3s

tests=16 failures=0 errors=0 skipped=0
```

16 个测试覆盖：
- 5 个徽章色值（逐个断言，改值即红）
- 1 个形状 token（8/12/28/999）
- 3 个语义色（light primary / light surface scale / dark primary）
- 4 个 TagPill 行为（同文本同色、索引稳定、索引范围、不同文本不撞）
- 3 个强调色（默认是粉不是紫、模板色在预设里、预设名唯一）

**编译零警告**：
```
$ bash ./gradlew :core:design:compileDebugKotlin --rerun-tasks 2>&1 | grep -c "^w:"
0
```
（原先有 2 个 `Icons.Filled.List` deprecation 警告，已改用 `Icons.AutoMirrored.Filled.List`）

---

## 过程中修过的三个真实缺陷（不是为了凑数）

### ★ 最严重的一个：manifest 用第二个 `<application>` 注册 Gallery，把整个 App 变成空壳

**发现者**：Reviewer（R-M0S4-2026-11-27）。**这是本轮唯一的阻塞缺陷。**

我把 GalleryActivity 追加到了 `</queries>` 之后、**新建了一个 `<application>` 块**：
```xml
    <queries> ... </queries>
    <application>          <!-- ❌ 第二个 application 元素 -->
        <activity android:name="...GalleryActivity" ... />
    </application>
</manifest>
```

**后果**：Android 只认第一个 `<application>`，第二个里的 activity 反而注册成功了，
但**第一个 application 块的元数据被破坏** → Legado 全部 61 个 Activity 运行时不可解析：
```
$ adb shell am start -n com.ayanami.reader.debug/io.legado.app.ui.welcome.WelcomeActivity
Error type 3 ... does not exist
$ adb shell cmd package resolve-activity --brief .../WelcomeActivity
No activity found
$ adb shell monkey -p com.ayanami.reader.debug -c android.intent.category.LAUNCHER 1
** No activities found to run, monkey aborted.
（而 Gallery 反而 Status: ok）
```

**为什么构建仍然是绿的**：AAPT2 **不校验** `<application>` 只能出现一次，所以
`assembleDebug` 照样 `BUILD SUCCESSFUL` —— 这是**假绿**。

**为什么我一开始没发现**：我只验证了「Gallery 能打开 + 截图正常」，
**没有验证 Legado 自己的 Activity 还能不能打开**。这正是「只测了自己写的东西」的陷阱。

**修法**：删掉第二个 `<application>`，把 activity 插进真正的 `<application>` 块内
（`</application>` 之前）。

**修复后的三重验证**：
```
$ python3 -c "print(manifest.count('<application'))"
1
$ aapt2 dump xmltree app-app-debug.apk --file AndroidManifest.xml | grep -cE "^ *E: application"
1
$ adb shell cmd package resolve-activity --brief .../io.legado.app.ui.main.MainActivity
com.ayanami.reader.debug/io.legado.app.ui.main.MainActivity      ← 恢复
$ adb shell cmd package resolve-activity --brief .../GalleryActivity
com.ayanami.reader.debug/com.ayanami.reader.design.gallery.GalleryActivity   ← 仍在
$ adb shell am start -n .../io.legado.app.ui.welcome.WelcomeActivity
→ 正常跳到 MainActivity，logcat 零 FATAL
```
截图 `out/m0-s4-legado-main.png`（书架上的《修真》正常显示）。

**教训**：加 Activity 到别人的 manifest，必须验证「原来的入口还能进」。
构建绿 ≠ 装机可用。

### 其他两个

1. **深色下顶栏「白底浅字」**：`enableEdgeToEdge()` 让内容顶到屏幕边缘，
   但系统栏图标仍是深色 → 深色主题下变成白底浅字，完全看不清。
   **修法**：`SideEffect` 里同步 window 背景 + `isAppearanceLightStatusBars`。重截确认。

2. **`app` 开 compose 后编译失败**：`The Compose Compiler requires the Compose Runtime to be on the class path`。
   **根因**：只有 `:core:design` 引入了 compose runtime，`app` 的编译期类路径上没有。
   **修法**：`app` 不开 `compose = true`（它自己一行 Compose 都不写），
   Gallery 作为 `:core:design` 里的 `ComponentActivity` 由 manifest 引用。这样最小化改动面。

---

## 未达成的项

无。C1~C8 全部达成。

## 审核后补修的非阻塞项

| 项 | 修法 |
|---|---|
| `TagPill` 触摸目标仅 ~24dp | 加 `minimumInteractiveComponentSize()`（视觉尺寸不变，触摸区 ≥48dp） |
| `WaterfallCard` 心形按钮 32dp | 同上 |
| DEV-016 写「白名单 4 个」但实际 5 个 | 已改为 5 个并补上 manifest |
| 账本 M0-S4 行仍 pending | 已回填（Verdict 仍留 pending 待复审） |

## 已登记的偏差（DEV-011 ~ DEV-016）

见 `docs/parity/DEVIATIONS.md`：
- **DEV-011** 动态取色复用 material AAR 内嵌的 MCU（`@RestrictTo` 风险 + 静态基线退路）
- **DEV-012** 强调色只搬 8 个（模版 40+）
- **DEV-013** 卡片圆角取 12dp（模版三处不一致：20px / 12 / 16）
- **DEV-014** 底栏不做真背景模糊（Compose `Modifier.blur` 模糊的是自己不是背景）
- **DEV-015** NovelCard 系列名用 `tertiary` 而非模版橙色 `#faa200`
- **DEV-016** verify-verbatim 白名单扩到 5 个 + 新增「纯新增」校验

## 硬约束核对

- `android/app/src/main/java/io/legado/app/**`：**零改动**（`git status` 0 行、`diff -qr` 空）
- `Color(0x` 在 `core/design` 外：**0 命中**
- `/tmp/ref/**`：未触碰
- 未 `git push`
- 截图非伪造（Gallery 真跑起来截的，且滚动确认了下方区块）
