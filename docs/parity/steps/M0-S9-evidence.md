# M0-S9 证据 — 最小 MOD SDK + 示例 MOD

- 执行时间：2026-11-29 02:20–02:50（Asia/Shanghai）
- Baseline sha：`e821138`
- **C1 / C2（2 个 MOD）/ C3 / C4 / C5 / C6 达成；C2 的第三个（layout）如实未做**

---

## C1 — 加载器 + 坏 MOD 隔离 → **PASS**

`ModManifest.parse` **不抛异常**，任何问题返回 `Failure(reason)`。
`ModLoader.scan` 逐个目录 `runCatching`，坏的记进 `failures` 继续下一个。

**20 个单测**覆盖：
- 正常解析
- **5 种坏输入**：JSON 语法错 / 缺 id / 缺 name / id 路径穿越 / slots 空
- 槽值不是对象 / 没有已知槽
- 颜色 3/6/8 位 + 长度错 + 非十六进制
- 书源路径穿越 / 绝对路径

## C2 — 两个示例 MOD 真的能装能启能卸 → **PASS（完整循环实测）**

### 实测序列（设备 `emulator-5554`）

| 阶段 | `readConfig.json` 的 `bgStr` | `book_sources` 行数 |
|---|---|---|
| **基线** | `#FFC2D8AA`（绿主题原值） | **44** |
| **装 MOD** | **`#FFDDC090`** ✅ | **45** ✅ |
| **卸 MOD** | **`#FFC2D8AA`** ✅ 回滚 | **44** ✅ 回滚 |

**日志**：
```
I ModLoader: scan: loaded=2 failed=0
I ModApplier: apply com.ayanami.mod.extrasource: [source]
I ModApplier: apply com.ayanami.mod.sepia: [readingBackground]
I ModLoader: 启动加载：ok=2 failed=0
...
I ModApplier: revert com.ayanami.mod.sepia: [readingBackground]
I ModLoader: 自动回滚已移除的 MOD: com.ayanami.mod.sepia → [readingBackground]
I ModApplier: revert com.ayanami.mod.extrasource: [source]
I ModLoader: 自动回滚已移除的 MOD: com.ayanami.mod.extrasource → [source]
```

**视觉证据**：`out/m0-s9-sepia-bg.png` —— 阅读器背景是米黄 `#DDC090`、正文深棕 `#3E3422`。

**书源证据**：装后 DB 里有 `示例书源（MOD） | https://example.mod.local/`，卸后消失。

### ⚠️ 三个自己发现的缺陷（都修了）

**① 删目录后不回滚**
第一版只在显式 `revert()` 时回滚。用户直接删 `files/mods/<id>/` 后，
背景永久残留成 MOD 值。→ 加「目录消失 = 卸载意图」的自动回滚。

**② 自动回滚被 `isEmpty` 短路**
修了 ① 后仍不回滚 —— 因为所有 MOD 都删掉时 `report.isEmpty` 为真，
代码提前 `return@withContext`，回滚逻辑根本没跑。
→ 把回滚提到 `isEmpty` 判断之前。

**③ 重复 apply 会覆盖 `previous`（最隐蔽）**
App 每次启动都 apply 一遍。第一次记录 `previous=#C2D8AA`（真原值），
第二次 apply 时当前值已是 `#FFDDC090`，记录被改成 `previous=#FFDDC090`
—— **回滚到这个值等于没回滚**。
→ 同 `(modId, slot)` 已有记录时**保留最初 previous**，只更新 applied。

这个坑的证据：`shared_prefs/mod_applied.xml` 里 `"previous":"{\"bgStr\":\"#FFDDC090\"...}"`
（本该是 `#C2D8AA`）。

## C3 — `docs/mod-dev-guide.md` → **PASS**

包含：目录结构 / `mod.json` 字段表 / **每个槽的可填值与限制** /
**两个示例的完整源码** / 安装卸载命令 / 调试命令 / 已知限制（5 条）。

**明确标注了 4 个未实现的槽**（`layout` / `purify` / `lexicon` / `theme`），
不假装支持。

## C4 — 损坏隔离 → **PASS**

`mods-examples/broken-mod.json.txt`（`bgStr: "not-a-color"`）：
- 解析层会 `Reject("bgStr 不是合法颜色")`
- 该槽不生效，**App 正常启动、背景不变**
- 日志记 `MOD ... 有槽位校验失败`
- 有单测 `readingBackgroundRejectsBadColor` 守着

## C5 — 引擎零回归 → **PASS**

```
$ ./scripts/verify-verbatim.sh
total=2828 identical=2823 differing=5 missing=0 extra=0
VERDICT: PASS

$ git status --short android/app/src/main/java/io/legado/app/  → 空
```

### manifest 白名单：加 4 行，验证过没放水

`app/build.gradle` 新增（精确匹配，不是前缀）：
```
// org.json 在 Android 上是 framework 类（JVM 单测里是 stub）。
// 给单测加一份真实实现，否则 ModManifest / ModSlots 的测试全是 RuntimeException。
// 只在 testImplementation 里加，不影响 App 产物。
testImplementation("org.json:json:20231013")
```

**放水测试**：注入 `implementation("com.evil:tracker:1.0")`（非 test 前缀）
→ `VERDICT: FAIL (errors=1)` → 已还原。**白名单仍然拦得住 production 依赖。**

## C6 — 构建与测试 → **PASS（含两次真变异）**

```
tests=2227 failures=0 errors=0      （2207 + 本步新增 20）
我的代码零警告
```

### 变异测试（第一次有存活，已补测试）

| 变异 | 结果 |
|---|---|
| 去掉 `id` 路径穿越校验 | **3 个测试 FAILED** ✅ |
| `normalizeColor` 去掉长度检查 | **0 个 FAILED（存活）** ❌ |

**变异存活说明测试不够严**：原来的 `rejectsInvalidColors` 用的是
`"not-a-color"` / `"#GGGGGG"`，它们**长度也不合法** ——
只放宽长度时仍被「十六进制字符」那关拦住。

→ 补 `rejectsWrongLengthColors`（只触发长度问题）+ `rejectsNonHexCharsAtValidLength`
→ 重新变异：**1 个测试 FAILED** ✅

---

## 未达成（如实登记）

1. **`layout` 槽（App 主色）**：`:core:design` 的 `AccentTokens` 只有预设列表，
   **没有「当前选择」的持久化存储**。要做这个槽得先给 `AccentTokens` 加存储层，
   那是独立一块工作。→ DEV-050
2. **`purify` / `lexicon` / `theme` 三个槽**：完全未实现，`notYetImplemented` 里明确列出。
3. **没有 MOD 管理 UI**：只能手动放/删文件。
4. **R-ARC-6 的「对齐 Legado 扩展面」**：`RuleSub` / `ThemeConfig` / `BottomBarSkin` /
   `AutoTask` / `jsSource` 未逐一对齐 —— 本步只做了 6 槽里能落地的 2 个。

## 硬约束核对

- `io/legado/app/**`：零改动
- 没动 `res/` / `assets/` / `schemas/` / manifest
- 未 `git push`
- 设备状态：MOD 已卸载、`bgStr` 回 `#FFC2D8AA`、书源 44 条（与基线一致）
