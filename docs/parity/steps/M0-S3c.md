# M0-S3c — 43 源全量回归 + 修 DEV-005 + 闭合 sfacg 定性

- 步骤类型：真实覆盖度验证与已知缺陷修复
- Baseline sha：`ed90f24`（分支 `rebuild`）
- 前置：M0-S3b CONDITIONAL-PASS（引擎逐字等价已证）

## 目标

M0-S3b 只覆盖了 7/43 条源，且遗留三件事。这一步做完：

1. **43 源全量跑一遍**，产出真实的五桶分布（对应 R-SRC-9）。
2. **修 DEV-005**（肉肉屋正文「发布」污染）。
3. **闭合 sfacg 定性**：`@js` 与 Rhino 签名不兼容，到底是规则写法问题还是引擎能力边界。
4. **补 105 章同书对账**（M0-S3b 空缺项）。

## 验收标准

### C1 — 43 源全量，逐源四阶段
- 43 条源**每一条**都跑完 `search → bookInfo → toc → content`。
- 用 `BookSourceDebugActivity`（Legado 自带，一次跑完四阶段）批量跑，但**必须逐源独立记录**，
  不许用并发把不同源的日志串在一起（M0-S3b 的 `search-full.log` 就有串扰问题）。
- 产出 `docs/parity/source-ledger-ledger43.md`，逐源一行：
  ```
  序号 | 源名 | 站点 | 搜索条数 | 详情 | 章节数 | 正文字数 | 五桶归类 | 失败阶段 | 失败原因(具体到规则字段/HTTP码/异常)
  ```
- **五桶归类**（R-SRC-9 要求）：
  - `READABLE` —— 四阶段全通 且 正文 >50 字 且 无导航噪声 且 无站点插字
  - `needs webView` —— 需要 WebView 渲染才能拿到内容
  - `needs Packages.*` —— 需要 Rhino 的 `Packages.*` Java 互操作
  - `rule-parse failure` —— 规则能跑但取不到内容（选择器不匹配/站点改版）
  - `site dead` —— 站点不可达，或站点侧故障（SQL 超时/502）导致必然失败
- 每桶给出**数量**与**源名清单**。
- **不许**只报通过率不报明细。

### C2 — 修 DEV-005（肉肉屋正文「发布」污染）
- 给「肉肉屋①」的 `ruleContent` 补 `replaceRegex`，去掉站点插字「发布」。
- 要求：
  - 修正后同一章正文**不含「发布」**
  - 且**其余字符一字不少**（用 M0-S3b 记录的 md5 反推：原 2205 字，去掉「发布」后应为确定值）
  - 不能误伤正文里本来就有的「发布」二字（如果有）
- **改法**：只改这条源的 JSON（书源是数据，不是引擎代码），**不许改引擎**。
- 证据：
  - 改前/改后同章正文对比（字数 + md5 + 前 200 字）
  - 截图改前（已有 `out/m0-s3b-16-content-clean.png`）与改后
  - `replaceRegex` 的具体正则原文与它为什么不会误伤

### C3 — 闭合 sfacg 定性
- 报错：`com.script.ScriptException: The choice of Java method java.lang.String.replace matching JavaScript argument types (object,string) is ambiguous`，落在 `ruleToc.chapterName` 的 `@js` 规则。
- 必须给出**结论**，二选一：
  - **(a) 规则写法问题**：该 `@js` 用了引擎不支持的写法（例如把 Rhino 的 `String` 包装对象传给 `replace`），改写规则即可。→ 给出改好的规则并验证通过。
  - **(b) 引擎能力边界**：这是 Legado 引擎/`modules/rhino` 的固有限制，规则怎么写都不行。→ 给出验证过程（至少 2 种写法都失败）+ oracle 上同样的表现。
- **关键实验**：把 SF 源导入 **oracle**（`com.legado.app.debug`）跑同一次 debug。
  - 如果 oracle 也报同样异常 → 引擎能力边界（与原版一致，不是我方退化）
  - 如果 oracle 能跑通 → **我方引擎有问题**，这是阻塞缺陷
- 产出 `docs/parity/dev-sfacg.md` 记录完整实验。

### C4 — 补 105 章同书对账
- M0-S3b 只在《嫁神》（44 章）上做过目录对账。
- 这次在 **《修真》（105 章，`m.rourouwu10.com`）** 上，我方与 oracle 逐条对比章节目录：
  - 章节总数
  - 首章/末章标题
  - 随机抽 10 章标题
- 证据：两侧章节列表 diff。

### C5 — 五桶分布汇总
- 产出 `docs/parity/source-distribution-m0.md`：
  ```
  READABLE          : N 条（清单）
  needs webView     : N 条（清单）
  needs Packages.*  : N 条（清单）
  rule-parse failure: N 条（清单 + 每条的具体失败字段）
  site dead         : N 条（清单 + 具体故障类型）
  合计              : 43
  ```
- **必须诚实**：如果 `READABLE` 只有几条，就写几条。不许为了好看把「正文有插字」算成 READABLE。

### C6 — 与 oracle 的同源对比表
- 逐源对比「我方五桶归类」与「oracle 五桶归类」。
- **目标：零差异**。任何差异必须追到阶段与规则字段。
- 产出 `docs/parity/oracle-diff-m0c.md`。

## 文件白名单

**允许新建/修改**
- `docs/parity/steps/M0-S3c-evidence.md`
- `docs/parity/source-ledger-ledger43.md`
- `docs/parity/source-distribution-m0.md`
- `docs/parity/oracle-diff-m0c.md`
- `docs/parity/dev-sfacg.md`
- `docs/parity/STEP-LEDGER.md`（本步骤行）
- `out/m0-s3c-*.png`
- **`sources/` 下的源 JSON**（改 DEV-005 用；这是数据不是引擎）
- 设备侧书源数据（通过 App 内 UI 改，或重新导入修正后的 JSON）

**禁止改动**
- `android/app/src/main/java/io/legado/app/**`（引擎，只读）
- `android/app/src/main/java/com/ayanami/**`（如果 S3b 建了，也别动；S3b 实际没建）
- `android/app/build.gradle`、`libs.versions.toml`、`cronet-loader.gradle`、`download.gradle`
- `/tmp/ref/legado-master/**`
- `_legacy/**`、`docs/rebuild/**`、`docs/parity/SOURCES.md`、`oracle*.md`、`parity-m0.md`、
  `steps/M0-S1*.md`、`steps/M0-S2*.md`、`steps/M0-S3a*.md`、`steps/M0-S3b*.md`
- `DEVIATIONS.md`（**需要新增条目只报告，不自己写**，由 Director 落）
- `LICENSE`、`NOTICE`、`THIRD_PARTY.md`、`dist/`、`releases/`、`README.md`、`CHANGELOG.md`

## 禁止事项

1. **不许改引擎**。修源规则是数据改动。
2. 不许用并发把自己的日志串在一起（M0-S3b 踩过）。
3. 不许为了好看把不合格的源算进 `READABLE`。判定标准见 C1 的四条件，全满足才算。
4. 不许只报数字不报清单。
5. 不许 `git push`。
6. 不许转交其他会话。
7. 不许覆盖 oracle。
8. 若某源判定需要人来拍板（例如「这算不算 readable」），**如实标 `需业主裁决`**，不要自己放宽。

## 环境

| 项 | 值 |
|---|---|
| 工程 | `com.ayanami.reader.debug`（3.26112705debug） |
| oracle | `com.legado.app.debug`（3.26112704debug）—— 别覆盖 |
| 设备 | `emulator-5554`（android-36/arm64-v8a） |
| 43 源 | `/Users/mac/Desktop/AI/日常/开源方案/R18书源-精选43条.json`（**只读，别原地改**） |
| 单源 | `/Users/mac/Desktop/AI/阅读软件/sources/sfacg-lightnovel.json` |
| adb | `/Users/mac/android-sdk/platform-tools/adb` |
| 中文输入 | ADBKeyboard：`adb shell am broadcast -a ADB_INPUT_TEXT --es msg '修真'` |
| 四阶段工具 | Legado 自带 `BookSourceDebugActivity`（书源管理 → 更多 → Debug） |
| 已知失败样本 | 111bz（规则过时，正文在 m 站 `id=nr`）／b483（站点 SQL 超时）／sfacg（`@js` 签名）／yyds（取到文案区）／落宅+sou78（首章是简介页） |

## 提示

- 43 条跑完可能要 20–40 分钟（每源 4 个 HTTP 请求 + 解析）。**串行跑，别并发**。
- 用 `adb logcat -c` 清空后再抓，用 pid + 时间戳确认是本轮。
- DEV-005 修源后要**重新导入到 App**（UI 路径：书源管理 → 编辑该源 → 改 ruleContent → 保存；或删除后重新导入改好的 JSON）。
- 判定「正文有插字」的检查：把正文里出现频次异常的词（如「发布」）单独 grep，看是不是每段都有。
- `needs Packages.*` 的判定：看日志里有没有 `Packages.` 相关异常或 `ClassNotFoundException`。
- `needs webView` 的判定：看源配置里 `ruleContent`/`ruleBookInfo` 是否含 `webView:true`，或日志里有 WebView 相关超时。
