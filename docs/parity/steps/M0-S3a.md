# M0-S3a — 新工程骨架 + Legado 内核逐字复制（编译 + 运行通过）

- 步骤类型：架构与内核搬迁
- Baseline sha：`35a24de`（分支 `rebuild`）
- 前置：M0-S2 CONDITIONAL-PASS（oracle 已建立）
- **这一步是整个重建的地基。**

## 架构决策（Director，2026-11-27）

### 实测约束

1. 1.2-A.2 列出的"内核子集"（`data/entities`、`data/dao`、`model/analyzeRule`、`model/webBook`、
   `help/{http,source,book,config,coroutine,storage}`、`utils`、`constant`、`lib`、`base`）合计
   **392 个文件 / 50,398 行**。
2. 这些文件里 207 个声明了内部依赖，`import io.legado.app.*` 合计 **1181 处** —— 是耦合整体，不能按功能横切。
3. 更关键：它们引用 Android 资源 **318 处**（`R.color 82 / R.string 77 / R.attr 71 / R.id 39 /
   R.styleable 24 / R.drawable 23 / R.layout 16 / R.style 5 / R.array 3 / R.dimen 2`，
   集中在 `lib/theme/*`、`help/storage/BackupConfig`、`lib/prefs/*`、`help/config/ThemeConfig`），
   另有 **64 个文件**依赖 `Context` / `Activity`。
4. Legado 的 `:app` 整体（1078 个源文件，`ui/` 483 + 非 `ui/` 585）还带着 `res/` 3.8M、
   `assets/` 3.3M、`schemas/` Room 历史。

**结论：不存在「只搬内核、丢掉 UI 层」的可行路径。**
内核与资源、`Context`、主题系统缠在一起，硬拆必然撞上未解析符号，然后把"逐字复制"变成"边搬边改" ——
那正是事故 #22 的成因。

### 决策：**以整份 Legado 为工程起点，逐字复制，只改三个数字**

```
android/                          ← 新工程根
├── app/                          ← 整份 legado :app 逐字复制（1078 源文件 + res + assets + schemas）
├── modules/book/                 ← 逐字复制
├── modules/rhino/                ← 逐字复制
├── third_party/maven/            ← 逐字复制（htmlunit fork，含 SOURCE.md 与 pom）
├── gradle/{libs.versions.toml, wrapper/}
├── build.gradle / settings.gradle / gradle.properties
└── download.gradle, cronet-loader.gradle（在 app/ 下）
```

**允许的偏离只有 3 处（全部在构建配置里，源码零改动）：**

| # | 位置 | 原值 | 新值 | 依据 |
|---|---|---|---|---|
| 1 | `app/build.gradle` `defaultConfig.applicationId` | `com.legado.app` | `com.ayanami.reader` | R-PLT-3 |
| 2 | `app/build.gradle` `defaultConfig.minSdk` | `23` | `26` | R-PLT-3 + DEV-001 |
| 3 | `app/build.gradle` `namespace` | `io.legado.app` | **保持 `io.legado.app` 不变** | 1.2-A.2 要求保持包名 |

**只有 2 处数字变化**（`applicationId` 与 `minSdk`）。`namespace` 不动 —— 源码里的
`io.legado.app.R` 才能继续解析。`applicationId` 与 `namespace` 解耦是 AGP 的标准能力。

### 为什么这不违反 1.2-A

- "逐字复制、只重写 UI 层"里的**复制对象**，本步骤完整复制了（含 UI 层，因为它是资源与主题的载体）。
- UI 层的重写是**后续步骤**（M0-S4~M0-S7）逐屏替换成 Compose，而不是本步骤先删后写。
- 先有能跑的整份副本，才有可信的 parity 基准；先删 UI 再造，等于把 oracle 拆了。

### 与 1.4-7 单向依赖的关系

本步骤**暂不**引入 `:core:*` / `:feature:*` 分层 —— 那会在第一次就撞上资源与 `Context` 耦合。
分层从 **M0-S5**（宿主 + 模块注册表）开始，届时 `:app` 只保留宿主与 `FeatureModule` 注册，
业务屏逐步迁到 `:feature:*`。**这个顺序必须记录在 `docs/parity/parity-m0.md` 里**，
因为它与 1.4-7 的最终形态不同，是分阶段达成的。

## 验收标准

### C1 — 目录结构完整
- `android/` 存在，且含：`app/`、`modules/book/`、`modules/rhino/`、`third_party/maven/`、
  `gradle/libs.versions.toml`、`gradle/wrapper/`、`build.gradle`、`settings.gradle`、`gradle.properties`、
  `app/download.gradle`、`app/cronet-loader.gradle`。
- `app/schemas/`（Room schema 历史）必须存在，且文件数与源一致。
- `app/src/main/res/` 与 `app/src/main/assets/` 必须存在。
- 证据：各目录 `ls` + `find | wc -l` 计数。

### C2 — 源码逐字一致（核心项，必须机器可验）
写一个脚本 `scripts/verify-verbatim.sh`，逐文件比对 `android/` 与 `/tmp/ref/legado-master/`：
- 对每个源文件算 SHA-256，与源快照对比。
- **允许的差异白名单只有 1 个文件**：`app/build.gradle`。
- 输出格式：`total=<N> identical=<N> differing=<N> missing=<N> extra=<N>`，`differing` 必须等于 1。
- 差异文件必须打印 `diff -u` 全文，且**每一行变更都必须命中具名允许清单**（不是按行数计数）。
- **具名允许清单（2026-11-27 修正，原为「只能 2 行」）**：
  - 删除：`applicationId "com.legado.app"`、`minSdk 23`、
    `alias libs.plugins.google.services`、`//firebase, 崩溃统计和性能统计`、
    `implementation platform(libs.firebase.bom)`、`implementation libs.firebase.analytics`、
    `implementation libs.firebase.perf`
  - 新增：`applicationId "com.ayanami.reader"`、`minSdk 26`
  - 原因：Firebase 剥离见 DEV-003。原「只允许 2 行」的断言本身是规格缺陷 ——
    它把第三方分析服务凭据当成引擎代码来保护了，而 `google-services.json` 是原作者的生产凭据，
    与 R-PLT-3 的自有 applicationId 原理互斥。
- 脚本必须能被后续步骤复用（幂等、可重复跑、退出码 0/1 有意义）。
- **必须兼容 macOS 自带 bash 3.2**：不使用关联数组 `declare -A`、不使用 `<<<`、不使用 `mapfile`。

### C3 — 构建通过
- 命令：`cd android && JAVA_HOME=<jdk21> bash ./gradlew :app:assembleDebug`
- 结果 `BUILD SUCCESSFUL`，贴日志最后 40 行。
- APK 存在，贴 `ls -la` 与 SHA-256。
- **注意**：`download.gradle` 会重新下载 cronet jar/so 到 `app/cronetlib`、`app/so`。
  `cronet-loader.gradle` 会校验 `cronet_impl_native_java.jar` 的 SHA-256 =
  `63e84592871f3d6e0509887c6d756a9c773385ef87e287f02ebc2a9314d6ffc8`。
  **不许改这个 hash。**
- `local.properties` 写 `sdk.dir=/Users/mac/android-sdk`。

### C4 — APK 真值（2026-11-27 修正为前缀匹配，见 DEV-004）
- **源码侧**：`android/app/build.gradle` 的 `defaultConfig.applicationId` 必须是 `com.ayanami.reader`
  （`grep -n 'applicationId "com.ayanami.reader"' app/build.gradle` 有命中）。
- **APK 侧**：`aapt2 dump badging` 必须显示：
  - `package: name='com.ayanami.reader` **前缀匹配** —— 接受 `com.ayanami.reader.debug`（debug 变体）
    或 `com.ayanami.reader.release`（release 变体）。**不接受裸名 `com.legado.app`**。
  - `minSdkVersion:'26'`
  - `targetSdkVersion:'36'`
  - `compileSdkVersion='36'`
- **为什么是前缀**：模版两个 buildType 各带 `applicationIdSuffix`（`.debug` / `.release`），
  **没有任何变体会产出裸名**。去掉后缀会引入新偏离且会让 debug 包覆盖 oracle（同签名）。详见 DEV-004。
- **不许出现 `com.legado.app` 作为 package name 的任一前缀**（versionName 里可以含 `3.26…`，
  那是模版的版本号格式，允许）。

### C5 — 安装并真实启动
- `adb install -r` → `Success`
- **注意**：本工程 debug APK 与 oracle APK 使用同一个 debug keystore 签名，
  但包名不同（`com.ayanami.reader.debug` vs `com.legado.app.debug`），所以**不会互相覆盖**。
  若发现 oracle 被覆盖，说明包名出错了。
- `adb shell pm list packages | grep ayanami` → `package:com.ayanami.reader.debug`（debug 变体，见 DEV-004）
- 启动（launcher 是 `io.legado.app.ui.welcome.WelcomeActivity`，用 `aapt2` 确认）
- 截图到 `out/m0-s3a-launch.png`，**用 Read 打开确认**是 Legado 界面，不是白屏/崩溃
- `adb logcat -d -s AndroidRuntime:E` 无 fatal

### C6 — 与 oracle 的一致性
- 本工程 APK 与 M0-S2 的 oracle APK（`/tmp/oracle-build/.../app-app-debug.apk`）在**同一次启动**下的界面应当一致。
- 证据：两边的启动截图并排（`out/m0-s3a-launch.png` + `out/m0-s2-launch.png`），
  并说明看到的差异（应当只有包名不可见/时间戳/空态渲染时序）。
- 记录两个 APK 的大小与 SHA-256 对比，并解释差异原因（包名不同必然导致不同哈希）。

### C7 — 分层路线记录
- 新建 `docs/parity/parity-m0.md`，说明：
  - 本步骤为什么是整份复制而不是只搬内核（引用本规格的实测数字）
  - 3 处（实为 2 处值变化）偏离的清单
  - `:core:*` / `:feature:*` 分层从 M0-S5 开始引入的路线，以及为什么延后
  - Legado `ui/*` 目录树 → 「待重写 / 已重写 / 保留」的初始状态表（本步骤全部标 `保留(未重写)`）

### C8 — 构建产物不进 git
- `android/` 下的 `build/`、`.gradle/`、`local.properties`、`app/cronetlib/`、`app/so/` 不得被 git 跟踪。
- 根 `.gitignore` 需要补充相应规则。
- 但 **`app/src/main/assets/`、`app/schemas/`、`third_party/maven/` 必须进 git**（它们是源码/资源）。

## 文件白名单

**允许创建/修改**
- `android/**`（新建，由复制产生 + 2 处构建配置改动）
- `scripts/verify-verbatim.sh`（新建）
- `docs/parity/parity-m0.md`（新建）
- `docs/parity/steps/M0-S3a-evidence.md`（新建）
- `docs/parity/STEP-LEDGER.md`（本步骤行）
- 根 `.gitignore`（补构建产物规则）
- `out/m0-s3a-launch.png`

**禁止改动**
- `/tmp/ref/legado-master/**`（黄金副本，只读）
- `_legacy/**`
- `docs/rebuild/**`、`docs/parity/SOURCES.md`、`docs/parity/oracle*.md`、`docs/parity/DEVIATIONS.md`
  （DEVIATIONS 若需新增条目，**只报告，不自己写**，由 Director 落）
- `LICENSE`、`NOTICE`、`THIRD_PARTY.md`
- `dist/`、`releases/`、`README.md`、`CHANGELOG.md`

## 禁止事项

1. **不许改任何 `.kt` / `.java` / `.xml` 源码**。复制就是复制。
2. **不许改 `namespace`**（必须保持 `io.legado.app`）。
3. 不许改 `libs.versions.toml` 里任何版本号（Gradle 8.14.4 / AGP 8.13.2 / Kotlin 2.4.20 /
   KSP 2.3.12 / Room 2.8.4 / compileSdk 36）。
4. 不许改 `cronet-loader.gradle` 里的 SHA-256 校验值。
5. 不许改 `download.gradle` 的下载地址。
6. 不许删 `app/src/main/res/`、`app/src/main/assets/`、`app/schemas/` 里的任何文件来"瘦身"。
7. **不许把 `/tmp/ref/legado-master` 当构建目录**（会污染黄金副本）。构建只在 `android/` 里跑。
8. 不许伪造构建输出/截图/计数。
9. 不许 `git push`。

## 已知环境事实

| 项 | 值 |
|---|---|
| 黄金副本 | `/tmp/ref/legado-master`（37M，纯净，源码 1675 文件） |
| JDK 21 | `~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| Android SDK | `/Users/mac/android-sdk`（build-tools 36.0.0） |
| AVD | `reader_test`（android-36 / arm64-v8a） |
| Gradle | 8.14.4，用 `bash ./gradlew`（wrapper 无执行位） |
| oracle APK | `/tmp/oracle-build/app/build/outputs/apk/app/debug/app-app-debug.apk`（sha `d3a75668…`） |
| 源 zip 的 mojibake | 现有黄金副本已完整解压，**直接 `cp -R` 即可，不需要再解压 zip** |

## 提示

- 复制用 `cp -R` 整目录搬，**不要手抄、不要逐文件 sed**。
- `app/build.gradle` 的改动用精确 `sed` 并当场 `diff -u` 验证只有 2 行。
- M0-S2 已经把这套依赖下载进 `~/.gradle`（3.9G），本步骤构建应当比首轮快很多。
- 若构建失败，**不要靠改源码修复**。先定位是哪个 task、哪个符号、哪个资源；
  若是「复制时漏了某个目录」就补复制；若是「模版自身在 minSdk 26 下的别的问题」，
  停止并上报（写清失败点 + 两个方案 + 代价）。

---

## 规格勘误汇总（M0-S3a，2026-11-27）

| 标准 | 原写法 | 修正为 | 原因 | 判定 |
|---|---|---|---|---|
| C2 | `app/build.gradle` 只允许 2 行变化 | 具名允许清单（7 删 2 增） | Firebase 剥离（DEV-003）；原断言把第三方运营凭据当引擎代码保护 | SPEC-DEFECT |
| C4 | `package: name='com.ayanami.reader'` | 前缀匹配（接受 `.debug`/`.release`） | 模版两个 buildType 都带 `applicationIdSuffix`，无变体产出裸名；去掉后缀会覆盖 oracle | SPEC-DEFECT |
| C5 | `package:com.ayanami.reader` | `package:com.ayanami.reader.debug` | 同上 | SPEC-DEFECT |

## 事故记录 #2 — google-services 包名校验阻塞（2026-11-27）

### 现象
```
> Task :app:processAppDebugGoogleServices FAILED
> No matching client found for package name 'com.ayanami.reader.debug'
  in .../android/app/google-services.json
BUILD FAILED in 1s
```

### 根因（诊断者定位，Director 复核）
`app/build.gradle:14` 的 `alias libs.plugins.google.services`
+ `:66` `applicationId "com.ayanami.reader"`
+ `:132` `applicationIdSuffix '.debug'`
→ 变体包名 `com.ayanami.reader.debug`；而 `google-services.json` 只登记了
`com.legado.app.debug`、`com.legado.app.release`、`com.legado.play.debug`、`com.legado.play.release`
（**注意：四个全带后缀，没有裸名** —— 说明原作者自己两个 buildType 都带后缀，后缀是模版的架构事实）→ 插件硬校验无匹配即 throw。

### 决策：A-full（剥离 Firebase）
见 DEV-003。否决了「往 json 里加伪条目」（数据会投进别人的 Firebase 项目，且 installations 会永久后台重试）
与「保留 `com.legado.app`」（违反 R-PLT-3，且因同签名会**物理覆盖设备上的 oracle**）。

### 顺带发现（安全红线，已处置）
`app/google-services.json` 含他人生产凭据：`project_id=legado-b3157`、`project_number=620835636521`、
真实 `api_key`、4 个 `oauth_client`、`certificate_hash=acc4d404…`。
而 `android/` 当时**完全未被 git 跟踪**（`git ls-files android` = 0）。
→ 已把 `android/app/google-services.json` 加入 `.gitignore`（第 45 行），永不进版本库。

### 探针证据（证明 minSdk 26 本身无问题）
只注释掉插件行 → `BUILD SUCCESSFUL in 1m 31s`（79 tasks，96 warnings，0 errors），
APK 能安装启动进 `MainActivity`，`AndroidRuntime:E` 全空。→ 唯一阻塞就是 google-services。
