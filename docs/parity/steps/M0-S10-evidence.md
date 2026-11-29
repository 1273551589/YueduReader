# M0-S10 证据 — 模块级审计 + 发布产物

- 执行时间：2026-11-29 11:30–12:05（Asia/Shanghai）
- Baseline sha：`3ea5b7c`
- **C1~C6 达成**

---

## C1 — 1.7 假开关/死代码审计 → **PASS**

完整报告：`docs/parity/M0-audit.md`

### 四条硬判据

| 判据 | 结果 |
|---|---|
| `onClick = {}` 空 lambda | **0** |
| `// TODO handled by caller` | **0** |
| 相同 `when` 分支 / `if (a) X else X` | **0** |
| **死点击（有 UI 无行为）** | **1 → 已修** |

### 修掉的死点击：阅读器「朗读」

```kotlin
// 修前（ReaderMenu.kt:220）
MenuEntry("朗读", fg) {
    // S7b 不做 TTS（R-RDR-8 是 P1）—— 明确未做，不假装
}
```
有按钮、能点、**点了没反应**。

**修法**：`MenuEntry` 加 `enabled` 参数 → 朗读项灰显成「朗读（暂未支持）」、不可点。
TTS 是 P1，没做就不该留个假按钮。

### 设置项审计（五列，任一空列 = 假开关）

**22 项全部有「存储 / 读点 / 生效点 / 证据」**：
- 阅读器显示抽屉 6 项（字号/字距/行距/段距/翻页动画/主题）
- 阅读器进度条 1 项
- 书源管理 4 项（启用禁用/删除/校验/置顶）
- MOD 3 槽
- 设置页 8 行
- 首启引导 1 项

**统一入口 `applyConfig`（ReadActivity:493）** 做四件事：
```kotlin
ReadBookConfig.save()                      // ① 落盘
postEvent(EventBus.UP_CONFIG, channels)    // ② 通知引擎
executeChannels(channels)                  // ③ 自己执行重排
if (BG in channels) 同步根 View 背景         // ④ 根容器跟随
```
少任何一件都会出问题：不落盘→退出重进回默认；不发事件→改了没反应。

### 数据类审计

脚本扫 8 个 `data class` 的全部构造字段 → 全部被读取。
**发现并删除 1 个死字段**：`ModManifest.Mod.slotLabels`（`get()` 属性，全文零引用）。

## C2 — 依赖方向证明 → **PASS**

```bash
$ grep -rn "import io.legado" core/mod-sdk/src/main/java/ | wc -l
0
$ grep -rn "import io.legado" core/design/src/main/java/ | wc -l
0
```

两个 core 模块对引擎**零依赖**，可脱离引擎编译。

## C3 — Out-of-scope 源检查 → **PASS**

```bash
$ grep -rniE '\bIReader\b' android/app/src/main/java/com/ | wc -l
0
```

唯一命中是**误报**：`io/legado/app/lib/mobi/MobiReader.kt` ——
Legado 引擎自带的 MOBI 格式解析器（黄金副本里同名文件存在），与 IReader app 无关。

## C4 — 发布产物 → **PASS（含两个自己发现的问题）**

### 产物
```
dist/YueduReader-0.9.0-release.apk   27,656,986 bytes
package: com.ayanami.reader.release
versionCode: 159    versionName: 3.26112911
签名: debug 证书，SHA-256 = 68dd6a61...（与 v0.8.x 同证书）
```

### 装机验证
```
$ adb install -r dist/YueduReader-0.9.0-release.apk
Success
$ adb shell am start ... HostActivity
topResumedActivity = com.ayanami.reader.release/...HostActivity
FATAL EXCEPTION = 0
```
截图 `out/m0-s10-release-launch.png`（书架 + 5 tab + 隐私弹窗）。

### ★ 问题 1：versionCode 每次都回落到 30000（已修）

**根因**：`app/build.gradle` 用 upstream 的 base commit 当基准：
```kotlin
def versionCodeBaseCommit = '9639f027...'
commandLine 'git', 'rev-list', "${versionCodeBaseCommit}..HEAD", '--count'
```
但**本仓库是重新初始化的，那个 commit 不在历史里**：
```
$ git cat-file -t 9639f027...
fatal: could not get object info
$ git rev-list 9639f027...HEAD --count
fatal: Invalid revision range
```
`ignoreExitValue = true` 吞掉了错误 → 静默回落到默认 `30000`。
**后果：每次构建 versionCode 都一样，后续版本无法覆盖安装。**

**修法**：改成数本仓库全部 commit（`git rev-list HEAD --count`），基准 100。
**验证**：`versionCode = 100 + 59 = 159` ✅

### ★ 问题 2：隐私弹窗显示「采用 Google Firebase 收集崩溃报告」（已修）

截图 `out/m0-s10-release-launch.png` 里弹窗写着引擎原文那句话，
但本项目在 M0-S3a 已把 Firebase **完全剥离**（DEV-003）—— 这是**误导用户**。

`assets/privacyPolicy.md` 属于逐字复制范围不能改，所以在**读取处**替换：
新增 `host/HostPrivacy.kt`，`HostActivity` 用它而不是 assets 原文。

**修后文案**（截图 `out/m0-s10-privacy-fixed.png`）：
```
* 本应用没有服务端，不收集、不上传任何用户信息。
* 本应用不含 Firebase、崩溃上报、埋点统计等任何第三方数据采集组件。
* 网络同步与备份采用 WebDAV 协议…
* 本应用为开源软件（AGPL-3.0）…
```

### 已知限制（写进 release notes）
- **包名是 `com.ayanami.reader.release`**（引擎 `buildTypes.release` 的 `applicationIdSuffix`），
  与 v0.8.x 的 `com.ayanami.reader` **不同** → 无法覆盖升级，会并存
- **debug 证书签名**（未生成正式 keystore）

## C5 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)
$ git status --short android/app/src/main/java/io/legado/app/  → 空
```

### 白名单新增（versionCode 修正，删除 4 行 + 新增 8 行）

**放水测试**：注入 `implementation("com.evil:tracker:9.9")`
→ `VERDICT: FAIL (errors=1)` → 还原 → `PASS`。**白名单仍拦得住 production 依赖。**

## C6 — 构建与测试 → **PASS**

```
$ bash ./gradlew :app:testDebugUnitTest --rerun-tasks
  tests=2235 failures=0 errors=0
$ bash ./gradlew :app:assembleRelease
  BUILD SUCCESSFUL
我的代码零警告
```

---

## 交付物清单

| 项 | 路径 |
|---|---|
| 审计报告 | `docs/parity/M0-audit.md` |
| 发布 APK | `dist/YueduReader-0.9.0-release.apk` |
| 版本说明 | `releases/v0.9.0.md` |
| 更新记录 | `CHANGELOG.md`（0.9.0 段） |
| 隐私文案 | `android/app/src/main/java/com/ayanami/reader/host/HostPrivacy.kt` |

## 未达成（如实登记）

1. **成对明暗截图**：除 Gallery 外各页只有深色（设备默认夜间）→ DEV-053
2. **正式签名**：没有 keystore，用 debug 证书
3. **包名与 v0.8.x 不同**：无法覆盖升级（引擎 buildType 设计）
4. **书源置顶的设备验证**：代码审过，没在设备上点过
