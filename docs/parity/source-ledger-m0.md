# 书源台账 — M0（M0-S3b 覆盖轮）

> 本文件只记录 **M0-S3b 实际跑过的 7 条源**。
> 完整 43 条的四阶段回归属于 **M0-S3c**，本文件的数字**不得**当作全源结论使用。

- 执行时间：2026-11-27 06:12–06:36（Asia/Shanghai）
- Baseline sha：`a764039`
- 工程包名：`com.ayanami.reader.debug`；oracle：`com.legado.app.debug`（3.26112704debug）
- 关键词：`修真`（111bz / 肉肉屋 / yyds / 落宅 / sou78 / b483）；`魔法`（sfacg，其源自带搜索页结构不同）
- 原始日志：`out/logs/run-*.log`、`out/logs/run-or-*.log`；抽取结果：`out/logs/analysis.json`
- 截图：`out/m0-s3b-run-*.png`、`out/m0-s3b-or-*-result.png`

---

## 逐源台账（7 条）

| 源名 | 站点 | 搜索 | 详情 | 目录 | 正文 | 失败阶段 | 原因 |
|---|---|---|---|---|---|---|---|
| 第一版主111 | www.111bz.cc | 30 | OK | 4 | 45 字占位符 | 正文 | 站点把正文搬到 `m.111bz.cc` 的 `<div id="nr">`，源规则仍写 `id.content@text` → 只匹配到「阅读地址：…」跳转提示 |
| 肉肉屋① | m.rourouwu10.com | 582 | OK | 44 | 2205 字 | — | 通过，但正文每段有站点插字「发布」 |
| 🚬 永远的神小说 | www.yydsxs.com | 30 | OK | 12 | 1434 字（文案/简介，非正文） | 正文质量 | 首章页实为文案页，规则命中简介区 |
| 🚬 落宅小说 | m.lazhaiwu.com | 442 | OK | 94 | 824 字（含「简介:」噪声） | 正文质量 | 首章标题就叫「内容简介」，内容非故事正文 |
| 🚬 搜小说 | wap.sou78.com | 445 | OK | 94 | 822 字（同上） | 正文质量 | 同模板站 |
| 🔞 免费小说 | m.b483.com | 0 | — | — | — | 搜索 | 站点搜索返回空列表，oracle 同样 0 |
| SF轻小说 | book.sfacg.com | 28 | OK | 解析异常 | — | 目录 | `com.script.ScriptException` … `String.replace` 重载歧义 —— `ruleToc.chapterName` 的 `@js` 与 Rhino 签名不兼容 |

台账字段的原文出处（逐条可查）：

| 源 | 日志 | 搜索计数行 | 目录计数行 | 正文字数来源 |
|---|---|---|---|---|
| 第一版主111 | `run-111bz.log` | `◇书籍总数:30` | `◇目录总数:4` | `analysis.json: content_chars=45` |
| 肉肉屋① | `run-f-肉肉屋.log` | `◇书籍总数:582` | `◇目录总数:44` | `content_chars=2205` |
| 永远的神小说 | `run-f-yyds.log` | `◇书籍总数:30` | `◇目录总数:12` | `content_chars=1434` |
| 落宅小说 | `run-f-落宅.log` | `◇书籍总数:442` | `◇目录总数:94` | `content_chars=824` |
| 搜小说 | `run-f-sou78.log` | `◇书籍总数:445` | `◇目录总数:94` | `content_chars=822` |
| 免费小说 | `run-f-b483.log` | `︽未获取到书籍`（=0） | 未到达 | — |
| SF轻小说 | `run-sfacg.log` | `◇书籍总数:28` | 异常，无计数 | — |

补充事实（台账表里放不下、但必须留痕）：

1. **肉肉屋① 的目录数是 44，而书架里《修真》的目录是 105 章**。两者不矛盾：debug 页本次命中的首条搜索结果是《嫁神》（泠夏，44 章），书架读的是《修真》（千幻冰云，105 章），同源不同书。`chapters` 表 105 行、`books.totalChapterNum=105` 均可查。
2. **111bz 的目录只有 4 章**，是该书确实只有 4 章（站点 `og:novel:latest_chapter_name` = 「入门。第一口瓜-4」），不是目录解析丢章。
3. **yyds 的 1434 字里前 418 字是文案/简介**，`第1章 破局·第一` 之后才是故事文本（1016 字），且结尾带 `本章尚未读完,请点击下一页继续阅读---->>>`。所以它既不是完整正文，也不是纯粹的简介页 —— 是「简介 + 正文第 1 页」混合。
4. **落宅 / sou78 的 824 / 822 字是同一本书的简介**（《三十五岁，穿进修真界》作者：趴在墙头看桃花），首章标题字面就叫「内容简介」。两站同模板，字数差 2 字。

---

## 失败原因归因（3 类，分开讲）

### 第 1 类：源规则过时 —— 不是引擎问题，改源规则即可

**111bz**。站点把正文搬到了移动站 `m.111bz.cc` 的 `<div id="nr">`，PC 页 `id="content"` 里只剩一句跳转提示。源规则还是老的 `ruleContent: {"content": "id.content@text"}`，于是引擎忠实地取到了那个 div 的**全部内容** —— 也就是那 45 个字。引擎行为正确，规则指向错误。

实测证据：
```
PC 页 id="content" 的内容（run-111bz.log 原文）：
  阅读地址：http://m.111bz.cc//33_33405/1228137.html

PC 页里的跳转脚本（同一日志）：
  <script>uaredirect("http://m.111bz.cc/33_33405/1228137.html");</script>
```

改动方向（**属源规则层，不在 M0-S3b 白名单，留给 M0-S3c**）：把 `ruleContent` 指向 `m.111bz.cc` 的容器，例如用 `nextContentUrl` 跟跳转，或直接改 `bookSourceUrl` 到 m 站并换选择器。

> **口径修正**：本次复核实测，`m.111bz.cc` 章节页 `<div id="nr">` 的**原始 HTML 片段长 1117 字符（含 `<br/>`、`&nbsp;` 等标签实体）**；同一 div **去标签后的正文**第 1 页去空白是 **752 字**，三页（`1228137.html` / `_2.html` / `_3.html`，均 HTTP 200）合计 2131 字。
> 因此「curl 实测 m 站真实正文 1117 字」这个说法**不准确** —— 1117 是 HTML 字节数，不是正文字数。可读正文是 752 字/页、约 2131 字/3 页。两者的共同结论不变：**m 站确实有真实正文，PC 页确实没有**。

### 第 2 类：站点侧 SQL 超时（不是「站点已死」）—— 非我方问题

**b483**。搜索 `modules/article/search.php` 返回 0 本，**oracle 同样 0**（`run-or-b483.log` 的 `︽未获取到书籍`），说明不是我们的解析差异。

但「站点已死 / 拦截」这个措辞**与实测不符，必须改**。本机 curl 实测：
```
$ curl -sS -m 20 -X POST "https://m.b483.com/modules/article/search.php" \
       -d "searchkey=修真&searchtype=all" -o /tmp/b483.html -w "http=%{http_code} bytes=%{size_download}\n"
http=200 bytes=4190
```
HTTP 200，页面标题正常（`搜索关键词"修真"-免费小说-无弹窗小说网`），站点**活着**。真实原因是站点自身 SQL 报错：
```
<br /><b>Warning</b>:  mysqli_query(): (HY000/3024): Query execution was interrupted,
maximum statement execution time exceeded in <b>D:\107.148.92.238\m.b483.com\lib\database\mysqli\db.php</b>
 on line <b>234</b><br />
```
并且 `c_row`（源 `ruleSearch.bookList` = `class.blockcontent@class.c_row cf` 需要的类名）出现 **0 次**，`blockcontent` 出现 1 次。

**归因修正为**：站点搜索 SQL 超时 → 结果列表为空 → 我方与 oracle 都取 0。属**站点侧故障**，非我方问题，也非「站点已死」。

### 第 3 类：`@js` 与 Rhino 签名不兼容 —— 需查是规则写法还是引擎问题，留给 M0-S3c

**sfacg**。规则里写了 `s.replace(/^[\s\uE000-\uF8FF]+/, '')`。Rhino 把 `/regex/` 字面量作为 `object` 传入，而 `java.lang.String.replace` 只有 `(CharSequence,CharSequence)` 和 `(char,char)` 两个重载，`(object,string)` 无候选 → 抛 `EvaluatorException: … is ambiguous`。

两个可能的定性，**本步骤不下结论**：
- **(a) 规则写法问题**：改成 `s.replace(new java.lang.String("^[\\s\\uE000-\\uF8FF]+"), "")` 或先 `String(s)` 再 replace，可能就过。若是这样，那是源规则的可移植性问题。
- **(b) 引擎问题**：如果 oracle（同版本 Legado，同 Rhino fork）跑同一条源也抛同样异常，则这是**上游 Legado 的 `@js` 能力边界**，两条腿一样短，不是我们的回退。

**必须由 M0-S3c 用 oracle 跑同一条 sfacg 源来区分 (a) 和 (b)。本步骤没跑，故未定性。**

---

## 通过率

**本轮覆盖 7 / 43 条源。**

按「四阶段全部走通且正文可读」严格计：
- 通过：**1**（肉肉屋①，且带「发布」洁净度缺陷）
- 正文质量不达标：3（yyds、落宅、sou78）
- 正文阶段失败：1（111bz）
- 搜索阶段失败：1（b483）
- 目录阶段失败：1（sfacg）

**不允许据此宣称「通过率 X%」。** 理由三条，缺一不可：

1. 样本 7/43，覆盖率 16.3%，且这 7 条是**挑选出来的**（1 条已预先验证可用 + 5 条 R18 里看起来有希望的 + 1 条仓库自带 SF 源），不是随机抽样，**不能外推**。
2. 其余 36 条只有 search 阶段结果（`out/logs/search-full.log`：42 条有回包，29 条非零、13 条为零），**info/toc/content 完全没跑**，这 36 条的四阶段状态是「未知」，不是「失败」也不是「通过」。
3. 本轮的 `search-full.log` 是**并发批量**跑的（9 个线程，2026-11-27 06:13:44–06:13:55），计数会互相串（同一线程连续两个源时 URL↔计数的配对可能错位）。它只能支撑「这个关键词在这批源上大致有/没有结果」，**不足以当逐源台账用**。

正确的说法只有一句：**「7 条源里 0 条产出完全干净的正文：1 条可读但 100% 段落被站点插字污染（DEV-005），3 条正文质量不达标，3 条在搜索/目录/正文阶段失败。」** 任何形如「通过率 14%」「90% 源可用」的说法都**没有依据**。

---

## 正文洁净度缺陷（源规则层，可净化，M0-S3c 待办）

**现象**：《修真》楔子（肉肉屋①）正文每段开头被插入站点广告字「发布」。

**量化**（`out/logs/ch1.log` 中该章 `id="novelcontent"` 的 HTML 原文）：
```
段落数（<br/>）= 11
段落行数       = 11
含「发布」的行 = 11      → 100% 段落被污染
去空白字数     = 620
```
每个段落形如 `&nbsp;&nbsp;&nbsp;&nbsp;发布&nbsp;&nbsp;&nbsp;&nbsp;泽水困，兑上坎下…`。

**根因**：肉肉屋① 的 `ruleContent` 只有 `{"content": "id.novelcontent@html"}` —— 用 `@html` 取整块 HTML，**没有配置 `replaceRegex`**，所以站点插字被原样保留。sou78 的 `ruleContent` 虽然写了 `"replaceRegex": ""` 字段，但**值为空串**，等于没净化。

**这是源规则层面的可净化项，不是引擎缺陷**。Legado 的 `replaceRegex` 就是为这类插字设计的：在 `ruleContent` 里配一条能吃掉段首「发布」的正则即可，引擎不需要改。

**列为 M0-S3c 待办**，验收标准：配好 `replaceRegex` 后重跑《修真》楔子，同一段落的正文**不含**「发布」，且**原文其余字符一字不少**（本步骤未做这一步，因此现在不能说「已解决」）。

附带一条同源缺陷：yyds 的正文结尾带 `本章尚未读完,请点击下一页继续阅读---->>>`（导航噪声），其 `ruleContent` 是 `class.readcontent@tag.div.3@html`，同样没有 `replaceRegex`。sou78 虽然配了 `nextContentUrl`（`text.下一章@href`），但正文仍是简介页 —— 分页/取容器两件事都没对齐。

---

## 与 M0-S3b 提示词给定事实的差异（勘误）

写进台账前先纠三处，避免下游引用错数字：

| 提示词原话 | 实测 | 修正后写法 |
|---|---|---|
| 111bz「curl 实测 m 站真实正文 1117 字」 | `id="nr"` 原始 HTML 1117 字符；去标签正文 752 字/页，3 页合计 2131 字 | 「m 站有真实正文（752 字/页，3 页 2131 字）」，1117 是 HTML 字节数 |
| yyds「curl 该站 `Empty reply from server`」 | `http=200 bytes=13530`，带 UA 与不带 UA 各测，**3/3 次稳定 200** | 站点可访问；失败原因是首章页内容是「文案 + 正文第 1 页」混合，规则取错了容器 |
| b483「站点已死/拦截」 | `http=200 bytes=4190`，标题正常；页面内 `mysqli_query(): (HY000/3024) maximum statement execution time exceeded`；`c_row` 出现 0 次 | 站点活着，**搜索 SQL 超时导致结果为空** |
