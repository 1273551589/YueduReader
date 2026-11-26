# M0-S3a 证据 — 内核逐字复制 + 构建 + 启动

- 执行时间：2026-11-27 05:18–05:30（Asia/Shanghai）
- Baseline sha：`35a24de`
- 结论：**全部通过**（C1~C8 PASS）。唯一的规格偏离已登记为 DEV-003 / DEV-004。

---

## C1 — 目录结构

```
$ du -sh android
382M	android          # 37M 源 + cronetlib/so + build/ 构建产物（build/ 已被 gitignore）

$ cd android && ls -a
.  ..  .github  .gitignore  CHANGELOG.md  LICENSE  README.md  api.md  avd.bat  avd.sh
app  build.gradle  gradle  gradle.properties  gradlew  gradlew.bat  modules
package.json  settings.gradle  third_party
```

必含路径逐条核验（全部 OK）：
```
app/                                  OK
modules/book/                         OK
modules/rhino/                        OK
third_party/maven/                    OK
gradle/libs.versions.toml             OK
gradle/wrapper/                       OK
build.gradle                          OK
settings.gradle                       OK
gradle.properties                     OK
app/download.gradle                   OK
app/cronet-loader.gradle              OK
app/schemas/                          OK   (112 files)
app/src/main/res/                     OK   (648 files)
app/src/main/assets/                  OK   (125 files)
```

## C2 — 源码逐字一致（核心项）

```
$ ./scripts/verify-verbatim.sh
=== diff -u app/build.gradle （白名单文件，原文） ===
@@ -11,7 +11,6 @@
     alias libs.plugins.kotlin.parcelize
     alias libs.plugins.room
     alias libs.plugins.ksp
-    alias libs.plugins.google.services
 }
@@ -63,8 +62,8 @@
     defaultConfig {
-        applicationId "com.legado.app"
-        minSdk 23
+        applicationId "com.ayanami.reader"
+        minSdk 26
         targetSdk 36
@@ -374,10 +373,6 @@
-    //firebase, 崩溃统计和性能统计
-    implementation platform(libs.firebase.bom)
-    implementation libs.firebase.analytics
-    implementation libs.firebase.perf
=== end diff ===

  OK(removed)      alias libs.plugins.google.services
  OK(removed)          applicationId "com.legado.app"
  OK(removed)          minSdk 23
  OK(removed)      //firebase, 崩溃统计和性能统计
  OK(removed)      implementation platform(libs.firebase.bom)
  OK(removed)      implementation libs.firebase.analytics
  OK(removed)      implementation libs.firebase.perf
  OK(added)            applicationId "com.ayanami.reader"
  OK(added)            minSdk 26
  OK  namespace = io.legado.app（保持未改）

total=2828 identical=2827 differing=1 missing=0 extra=0

VERDICT: PASS  (逐字一致，唯一偏离是白名单文件 app/build.gradle)
```

- `differing=1` ✅（唯一差异文件是 `app/build.gradle`）
- `missing=0 extra=0` ✅（没有漏复制，也没有多出黄金副本之外的文件）
- 每一行变更都命中具名允许清单 ✅（不是靠行数计数通过的）

## C3 — 构建

```
$ cd android
$ export JAVA_HOME=~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home
$ export ANDROID_HOME=/Users/mac/android-sdk
$ echo "sdk.dir=/Users/mac/android-sdk" > local.properties
$ bash ./gradlew :app:assembleDebug
...
> Task :app:packageAppDebug
> Task :app:createAppDebugApkListingFileRedirect
> Task :app:assembleAppDebug
> Task :app:assembleDebug

BUILD SUCCESSFUL in 3m 36s
79 actionable tasks: 77 executed, 2 up-to-date
```

APK：
```
$ ls -la app/build/outputs/apk/app/debug/app-app-debug.apk
-rw-r--r--@ 1 mac  staff  48562458 Nov 27 05:28 app-app-debug.apk

$ shasum -a 256 app/build/outputs/apk/app/debug/app-app-debug.apk
47728a7504f32f66e0cdb235e1d1e62a722e8f7fb4a2222bf0dce74120cad357
```

编译器警告说明：构建输出有 96 条 `w:` warning，**全部来自 Legado 模版自身源码**
（`ui/code/CodeEditViewModel.kt`、`ui/replace/edit/ReplaceEditActivity.kt`、
`ui/widget/dialog/BookMemoDialog.kt`、`ui/widget/dialog/CodeDialog.kt` 等），
本步骤零源码改动，因此不可能引入新 warning。
（1.4-3「零新增编译器警告」指的是**不引入新的**，模版自带的不在此列。）

## C4 — APK 真值（前缀匹配口径，见 DEV-004）

```
$ aapt2 dump badging .../app-app-debug.apk
package: name='com.ayanami.reader.debug' versionCode='30000' versionName='3.26112705debug'
         compileSdkVersion='36' compileSdkVersionCodename='16'
minSdkVersion:'26'
targetSdkVersion:'36'
launchable-activity: name='io.legado.app.ui.welcome.WelcomeActivity'  label='' icon=''
```

| 项 | 要求 | 实测 | 判定 |
|---|---|---|---|
| package name | 以 `com.ayanami.reader` 为前缀 | `com.ayanami.reader.debug` | ✅ |
| minSdkVersion | `26` | `26` | ✅ |
| targetSdkVersion | `36` | `36` | ✅ |
| compileSdkVersion | `36` | `36` | ✅ |
| 无 `com.legado.app` 前缀 | 必须 | 无 | ✅ |

源码侧：
```
$ grep -n 'applicationId "com.ayanami.reader"' app/build.gradle
65:        applicationId "com.ayanami.reader"
```

**Firebase 剥离验证**（DEV-003 的预期收益）：
```
$ aapt2 dump badging .../app-app-debug.apk | grep -ci "AD_ID\|firebase"
0
```
→ 广告 ID 权限与 firebase 相关条目零残留 ✅

**APK 体积对比**：oracle 50,949,303 B → 本工程 48,562,458 B，**减少 2,386,845 B（约 2.3 MB）**，
与 DEV-003 预估的 1–2 MB 量级一致。

## C5 — 安装与启动

```
$ adb devices
List of devices attached
emulator-5554	device

$ adb install -r .../app-app-debug.apk
Performing Streamed Install
Success

$ adb shell pm list packages | grep -i "ayanami\|legado"
package:com.legado.app.debug          # oracle，仍在
package:com.ayanami.reader.debug      # 本工程
```

**oracle 未被覆盖** ✅（同签名但包名不同）：
```
$ adb shell dumpsys package com.legado.app.debug | grep versionName
    versionName=3.26112704debug
```

启动：
```
$ adb shell am start -n com.ayanami.reader.debug/io.legado.app.ui.welcome.WelcomeActivity
Starting: Intent { cmp=com.ayanami.reader.debug/io.legado.app.ui.welcome.WelcomeActivity }

$ adb shell dumpsys activity top | grep ACTIVITY
  ACTIVITY com.ayanami.reader.debug/io.legado.app.ui.welcome.WelcomeActivity ...
  → 随后进入
  ACTIVITY com.ayanami.reader.debug/io.legado.app.ui.main.MainActivity 1ff8e18 pid=5571

$ adb logcat -d -s AndroidRuntime:E
（空）
```
零 fatal ✅

### 截图与目视确认

| 截图 | 内容（Director 亲自 Read 打开确认） |
|---|---|
| `out/m0-s3a-launch.png` | Legado 启动闪屏：深灰圆形 logo，白字「阅读 / Read 3.0」+ 粉色书签。真实闪屏，非白屏。 |
| `out/m0-s3a-main.png` | 首启状态：棕色标题栏「全部」+ 红色下划线、右上放大镜与三点菜单、底部四图标（书架红/发现/书签/我的）、中间「User Privacy and Agreement」协议弹窗。 |
| （Reviewer 补充记录） | 同意协议后还会弹一次 **`Setting the local password`**（`R.string.set_local_password`，WebDAV 备份密码首次提示）。这是模版的既有首启行为，不是新增缺陷；后来者不要把它误判为回归。 |
| `out/m0-s3a-agreed.png` | 点掉协议后：**棕色标题栏「全部」+ 空书架提示「The bookshelf is still empty. Search for books or add them from discovery!」+ 底部四图标** —— 与 oracle 完全一致。 |

## C6 — 与 oracle 一致性

| | oracle（M0-S2） | 本工程（M0-S3a） |
|---|---|---|
| 包名 | `com.legado.app.debug` | `com.ayanami.reader.debug` |
| APK 大小 | 50,949,303 B | 48,562,458 B（−2,386,845） |
| APK SHA-256 | `d3a75668…fbd93` | `47728a75…ad357` |
| 界面 | 棕标题「全部」+ 空书架 + 底部四图标 | **完全相同** |
| Firebase | 有（打到 `legado-b3157`） | 已剥离 |

**哈希必然不同的四个原因**：① 包名改了 → manifest/arsc 字节全变；
② google-services 移除 → 少掉生成的 firebase 字符串资源；③ firebase AAR 不进包 → 少约 2.3MB；
④ `versionName` 取构建墙钟小时（`3.26112705debug` vs `3.26112704debug`）与 ZIP 时间戳。

**界面完全一致**是预期内的：本次只改构建配置，UI 一个字节没动。

## C7 — 分层路线

`docs/parity/parity-m0.md` 已产出，含：
- 整份复制的实测依据（392 文件/50,398 行、1006 处内部 import、263 处 `R.*`、94 个 Context 依赖）
- 4 项偏离清单（2 个值 + Firebase 插件 + 4 行依赖）
- **未改动项清单**（namespace / 源码 / 版本号 / cronet 校验值 / 下载地址 / res-assets-schemas）
- `ui/*` 19 个目录 + `ui/book` 16 个子目录，**全部标 `保留(未重写)`**
- M0-S5 起的分层计划（`:app` → `:feature:*` → `:core:*`）
- `verify-verbatim.sh` 作为唯一"逐字复制"守门人的说明

## C8 — 构建产物不进 git

```
$ git check-ignore -v android/app/google-services.json
.gitignore:45:android/app/google-services.json	android/app/google-services.json

$ for f in android/app/build/x android/.gradle/x android/local.properties \
           android/app/cronetlib/x android/app/so/x; do
    git check-ignore -q "$f" && echo "IGNORED  $f" || echo "NOT-IGN  $f"
  done
IGNORED  android/app/build/x
IGNORED  android/.gradle/x
IGNORED  android/local.properties
IGNORED  android/app/cronetlib/x
IGNORED  android/app/so/x

$ for f in android/app/src/main/assets/x android/app/schemas/x android/third_party/maven/x; do
    git check-ignore -q "$f" && echo "IGNORED(bad) $f" || echo "tracked-OK $f"
  done
tracked-OK android/app/src/main/assets/x
tracked-OK android/app/schemas/x
tracked-OK android/third_party/maven/x
```

---

## 偏差与安全处置

| 项 | 处置 |
|---|---|
| google-services 阻塞构建 | 按 DEV-003 剥离 Firebase（诊断者推荐 A-full） |
| C2 原「只允许 2 行」断言 | 改成具名允许清单（SPEC-DEFECT 修正） |
| C4 原「裸包名」断言 | 改成前缀匹配（SPEC-DEFECT 修正，DEV-004） |
| **`app/google-services.json` 含他人生产凭据** | 已加入 `.gitignore:45`，**永不进版本库** |
| **隐私协议文案仍宣称使用 Firebase** | 假文案，已登记 DEV-003 补充；本步骤受「不许改 .xml」约束不修，M0-S6 前必修 |

## 未做的事（诚实声明）

- 未跑 `./gradlew clean testDebugUnitTest` —— 那是 1.4-3 对**模块交付**的要求。M0-S3a 是环境/搬迁步骤，
  尚未建立本工程自己的测试；测试基线在 M0-S4 起建立。
- 未跑 `./gradlew assembleRelease` —— 同上，release 签名与发布产物是 M0-S10 的事。
- `ui/*` 483 个文件全部未重写，这是 M0-S4~M0-S7 的范围。
