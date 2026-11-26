# M0-S3b — 最小可运行宿主：跑通 导入书源→搜索→详情→目录→正文

- 步骤类型：引擎有效性验证（**M0 最关键的一步**）
- Baseline sha：`a764039`（分支 `rebuild`）
- 前置：M0-S3a CONDITIONAL-PASS（2828 文件逐字复制、构建通过、APK 可启动）

## 为什么这一步最重要

M0-S3a 证明了「代码搬过来了、能编译、能启动」。
但它**没有证明引擎真的能读书**。事故 #1/#2/#3 全都是「看起来搬了引擎，实际读不出书」。
所以这一步的唯一目标：**用真实书源跑通完整四阶段链路，并留下原始日志**。

## 验收标准

### C1 — 书源导入通道可用
- 把 `sources/` 里已有的源，以及 `/Users/mac/Desktop/AI/日常/开源方案/R18书源-精选43条.json`（43 条），
  复制到可以从 App 内访问的位置（`adb push` 到 `/sdcard/Download/` 或 App 的 files 目录）。
- App 内通过真实 UI 路径完成「导入书源」（`ui/book/source/manage` → 本地导入，或 `ui/import`）。
- 证据：`adb shell run-as` 或 `dumpsys` 证明书源已进 Room 数据库；
  或用 `adb logcat` 抓到导入成功的日志。
- **不许**用「直接往数据库写」的方式绕过导入逻辑。

### C2 — 搜索（阶段 1）
- 用关键词 `修真` 对**至少 3 条**源执行搜索。
- 证据：截图（搜索结果列表有书名+作者）+ `adb logcat` 抓到请求 URL 与返回条数。
- **必须与 oracle 对账**：同一关键词、同一条源，在 oracle APK（`com.legado.app.debug`）里也能搜出结果，
  且**结果条数一致或差异可解释**。

### C3 — 详情（阶段 2）
- 点进一本书，详情页显示：书名、作者、简介、最新章节。
- 证据：截图 + logcat 里的 bookInfo 阶段请求/响应摘要。
- **oracle 对账**：同一本书在 oracle 里详情页的信息一致。

### C4 — 目录（阶段 3）
- 目录页列出章节，**章节数 > 50**（对应 1.4-4「≥100 章节」的下限要求，本步骤先看是否 >50）。
- 证据：截图 + logcat 里的章节数。
- **oracle 对账**：同一本书章节数与 oracle 一致（允许因站点更新有少量差异，但必须解释）。

### C5 — 正文（阶段 4，核心中的核心）
- 打开第一章，正文必须：
  - **长度 > 50 字**（不是只有一句）
  - **不含**「上一章」「下一章」「返回目录」「加入书签」「章节报错」等导航噪声
  - **不是**「请登录」「正在转码」「VIP」之类的拦截页
- 证据：截图 + 把正文前 200 字**原文**贴进证据。
- **oracle 对账**：同一章在 oracle 里的正文，逐段对比（允许排版差异，不允许内容缺失）。

### C6 — 三阶段全链路日志
- logcat 里必须能看到四个阶段的**入参/出参**：
  ```
  search  : keyword=修真 source=<名> → N books
  bookInfo: url=<书URL> → name/author/intro OK
  toc     : url=<目录URL> → M chapters
  content : url=<章节URL> → L chars
  ```
- 如果 Legado 原生日志不够，**可以加日志**（这是本项目自己的诊断代码，不算改模版引擎），
  但必须：
  - 加在 `io.legado.app` 包之外的自己的类里，或用 `android.util.Log` 加在调用侧
  - **不许改 `AnalyzeRule` / `AnalyzeByJSoup` 等引擎文件**
  - 每处新增日志都在证据里列出 file:line

### C7 — 失败源的诚实记录
- 43 条源里必然有读不出来的（站点已死、需要登录、需要 webView）。
- **必须**产出 `docs/parity/source-ledger-m0.md`，逐条记录：
  `源名 | 站点 | 搜索 | 详情 | 目录 | 正文 | 失败阶段 | 失败原因（规则字段/HTTP码/异常）`
- **不许**只报通过率不报失败明细。
- 这一轮是 **M0-S3c 的预演**，完整 43 源回归在那里做；本步骤**至少覆盖 5 条源**逐个走完四阶段。

### C8 — 与 oracle 的一致性声明
- 产出 `docs/parity/oracle-diff-m0.md`，格式：
  `场景 | oracle 结果 | 我们的结果 | 差异 | 疑似阶段 | 疑似代码 | 状态`
- 每个差异必须追到阶段，不能只写「不一致」。

## 文件白名单

**允许新建/修改**
- `docs/parity/steps/M0-S3b-evidence.md`
- `docs/parity/source-ledger-m0.md`
- `docs/parity/oracle-diff-m0.md`
- `docs/parity/STEP-LEDGER.md`（本步骤行）
- `android/app/src/main/java/com/ayanami/reader/**`（**新建包**，放诊断/日志代码）
- `out/m0-s3b-*.png`（截图）
- `/sdcard/` 上的源文件（设备侧）

**禁止改动**
- `android/app/src/main/java/io/legado/app/**` 里的任何引擎文件
  （`model/analyzeRule/*`、`model/webBook/*`、`help/http/*`、`help/source/*` 全部只读）
- `android/app/build.gradle`、`libs.versions.toml`、`cronet-loader.gradle`、`download.gradle`
- `/tmp/ref/legado-master/**`（黄金副本）
- `_legacy/**`、`docs/rebuild/**`、`docs/parity/SOURCES.md`、`docs/parity/oracle*.md`、
  `docs/parity/M0-S3-split.md`、`docs/parity/parity-m0.md`
- `LICENSE`、`NOTICE`、`THIRD_PARTY.md`、`dist/`、`releases/`、`README.md`、`CHANGELOG.md`

## 禁止事项

1. **不许为了让搜索成功而改模版引擎**。引擎读不出来就如实记录，那是 M0-S3c 要修的东西。
2. 不许伪造搜索结果/章节数/正文。
3. 不许只测一条源就宣布通过。
4. 不许 `git push`。
5. 不许把任务转交给其他会话/agent。
6. 若某条源需要登录/webView，**如实标为 `needs webView` / `needs login`**，不要硬绕。

## 已知环境事实

| 项 | 值 |
|---|---|
| 工程 | `/Users/mac/Desktop/AI/阅读软件/android`，包名 `com.ayanami.reader.debug` |
| oracle | 设备上已装 `com.legado.app.debug`（3.26112704debug） |
| 设备 | `emulator-5554`（android-36 / arm64-v8a），AVD `reader_test` |
| 43 源 | `/Users/mac/Desktop/AI/日常/开源方案/R18书源-精选43条.json`（43 条，R18） |
| 单源 | `/Users/mac/Desktop/AI/阅读软件/sources/sfacg-lightnovel.json` |
| 已验证可用的源 | 「第一版主111」`https://www.111bz.cc`（GBK，搜索 `searchkey={{key}}&searchtype=articlename`，实测 HTTP 200，返回 15769 字节，`tr id="nr"` 结构匹配 `tag.tbody.0@id.nr`） |
| JDK21 | `~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home` |
| SDK | `/Users/mac/android-sdk`（build-tools 36.0.0） |

## 提示

- Legado 的 `Debug` 类（`model/Debug.kt`）本身就会打印每个阶段的入参出参。先看它够不够用，
  不够再用 `android.util.Log` 在自己的包里补。
- 导入书源的真实 UI 路径：底栏「我的」→ 书源管理 → 右上菜单 → 本地导入 / 或直接文件选择。
  具体路径自己从 `ui/main/my`、`ui/book/source/manage` 的代码里确认，不要猜。
- `adb push` 到 `/sdcard/Download/` 后，Legado 的导入器应该能在文件选择器里看到。
- 若用 R18 源，注意 Legado 可能有内容分级限制；如实记录。
- **本步骤允许失败**。它的价值是给出真实的失败分布，不是刷通过率。
