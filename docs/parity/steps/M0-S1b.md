# M0-S1b — 归还 M0-S1 的非阻塞欠账

- 步骤类型：治理补丁（不产出产品代码）
- Baseline sha：`fb77d5b`（当前分支 `rebuild`）
- 前置：M0-S1 判决 CONDITIONAL-PASS（阻塞 0 / 非阻塞 8）
- 为什么插队：Reviewer 的第 ③⑥ 条会直接影响 M0-S2 —— 版本列退化的第三方清单不可用于后续许可证审查；产物未提交则 `git mv` 的大规模 rename 有被 `checkout`/`stash` 打断的风险。

## 验收标准

### D1 — 证据补齐整树计数与交叉验证
`docs/parity/steps/M0-S1-evidence.md` 必须新增：
- `find /tmp/ref/legado-master -name '*.kt' -o -name '*.java' | wc -l` → **1675**（原文 + 输出）
- `find /tmp/ref/legado-master/app/src -name '*.kt' -o -name '*.java' | wc -l` → **1567**
- Python `zipfile` 独立统计非目录 `.kt`/`.java` 条目数的脚本原文与输出（应为 1575 + 100 = 1675）
- **两者一致性结论**：一句话说明「解压目录计数 == zip 条目独立计数」

### D2 — 删掉已作废的断言
- 证据文件中所有「1567 未达到 ≥1900 / C1 FAIL」的表述必须改写为：C1 按**修正后**口径（1675 / 1567）判 PASS，并注明原标准是 SPEC-DEFECT（见 `M0-S1.md` 文末勘误表）。
- 验收：`grep -n "1900" docs/parity/steps/M0-S1-evidence.md` 只允许出现在**勘误引用**的上下文里（即提到「原标准 1900 已作废」），不得再作为判 FAIL 的依据。

### D3 — THIRD_PARTY.md 版本列填真实版本
- 从 `/tmp/ref/legado-master/gradle/libs.versions.toml` 读取真实版本，替换 `manifest-pinned`。
- 必须至少精确到下列值（与 toml 逐条比对）：

| 组件 | 版本 |
|---|---|
| Kotlin | 2.4.20 |
| OkHttp | 5.4.0 |
| jsoup | 1.23.2 |
| Glide | 5.0.7 |
| media3 | 1.10.1 |
| nanohttpd | 2.3.1 |
| hutool | 5.8.22 |
| Markwon | 4.6.2 |
| zxing-lite | 3.5.0 |
| SoraEditor | 0.24.6 |
| pdfbox-android | 2.0.27.0 |
| libarchive | 1.1.6 |
| JsonPath | 3.0.0 |
| JsoupXpath | 2.5.3 |
| quickChineseTransfer | 0.2.17 |
| Room | 2.8.4 |
| Rhino (htmlunit fork) | 5.3.0-legado.4 |

- AndroidX / jsoup 之类若 toml 里有 ref 就填实际值；`activity` / `lifecycle` / `recyclerview` / `viewpager2` 等也在 toml 里，按 `[versions]` 段填。
- 验收：`grep -c "manifest-pinned" THIRD_PARTY.md` = **0**（除非某组件确实在 toml 里找不到版本，此时该行必须在「备注」列写明 `toml 未固定版本`，且总数 ≤ 2）。

### D4 — 修正 Rhino fork 的来源与许可证
- 读 `/tmp/ref/legado-master/third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4/SOURCE.md` 与同名 `.pom`。
- `THIRD_PARTY.md` 该行必须反映真实来源（packaging：`mgz0227/htmlunit-core-js@3eb5071`；Rhino fork：`mgz0227/htmlunit-rhino-fork@76460c0`）。
- 许可证列必须同时体现 **MPL-2.0**（Rhino 派生）与 **Apache-2.0**（upstream packaging），不得只写一个。

### D5 — 环境项实测留痕
证据文件新增「环境核实」小节，贴原始输出：
- `~/Library/../adb devices` → 用 `/Users/mac/android-sdk/platform-tools/adb devices`，记录输出（可为空列表，说明模拟器未启动属正常）
- `/Users/mac/android-sdk/emulator/emulator -list-avds` → 应含 `reader_test`
- `test -w /Users/mac/android-sdk && echo WRITABLE` → 记录结果
- `ls -d ~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` → 存在
- `~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home/bin/java -version` → 输出 21.x
- 四条网络探测（google maven / mavenCentral / jitpack / cronet GCS），贴 HTTP 码

### D6 — 提交，闭合账本
- `git status` 里 M0-S1 + S1b 的全部产物已提交（rename + 新文件 + `.gitignore` + 证据 + 账本）。
- 提交信息：`chore(m0-s1): 模版快照核验 + legacy 归档 + 许可证/第三方声明`
- **禁止 `git push`**。
- 证据文件补一段 `git status --short` 的 rename 原文（C6 明确要求的那条）。
- 提交后贴：`git log --oneline -1`、`git status --short`（应为空或只剩无关的 `??`）。

### D7 — 账本闭合
- `docs/parity/STEP-LEDGER.md` 中 M0-S1b 行填好 Implementer / Rounds / Reviewer / Verdict / Time。
- M0-S1 的 7 条欠账「已还」列改为 ✅。

## 文件白名单

**允许修改**
- `docs/parity/steps/M0-S1-evidence.md`
- `THIRD_PARTY.md`
- `docs/parity/STEP-LEDGER.md`
- `NOTICE`（仅当需要补 Apache-2.0 说明时）

**禁止改动**：任何产品代码、`docs/rebuild/**`、`docs/parity/SOURCES.md`、`docs/parity/steps/M0-S1.md`、`LICENSE`、`dist/`、`releases/`、`README.md`、`CHANGELOG.md`。

## 禁止事项
1. 不许 `git push`。
2. 不许为了让 `grep -c manifest-pinned` 归零而删除行——只能填真版本或注明 `toml 未固定版本`。
3. 不许伪造任何命令输出。
4. 不许改 `M0-S1.md`（那是 Director 的规格文件；若你认为规格有错，只报告）。
