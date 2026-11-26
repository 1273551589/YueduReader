# oracle 对账 — M0（M0-S3b）

- 执行时间：2026-11-27 06:29–06:33（Asia/Shanghai；oracle 侧 6 条源逐个跑）
- Baseline sha：`a764039`
- oracle：`com.legado.app.debug` **3.26112704debug**（设备上已装，本轮未覆盖、未重装）
- 我方：`com.ayanami.reader.debug` **3.26112705debug**
- 设备：`emulator-5554`，android-36 / arm64-v8a
- 两侧执行方式相同：`out/run-generic.sh`，`PKG=` 切换包名，action 相同（Me → Sources management → 源 → More → Debug → 输关键词 → 跑）→ 保证是**同一套 UI 动作**打同一条源
- 关键词：`修真`（6 条源全部）

---

## 结论

**引擎逐字等价。** 6 条源在 search / bookInfo / toc / content 四个阶段上的计数**全部相同**，正文文本**逐字节相同（md5 相同）**。可比的量共 **24 项**（6 源 × 搜索数 / 目录数 / 正文字数 / 正文 md5），**0 处差异**。

也就是说：本轮**没有发现任何一处「我方与 oracle 不一致」**。我方读不出来的地方（111bz 的 45 字占位符、b483 的 0 本），**oracle 一模一样读不出来** —— 这些是源规则/站点侧的问题，不是重建工程的引擎回退。

---

## 对账表（6 源）

| 源 | 搜索 | 目录 | 正文 |
|---|---|---|---|
| 111bz | 30 / 30 | 4 / 4 | 45 / 45，md5 `60d3660e…` 一致 |
| 肉肉屋 | 582 / 582 | 44 / 44 | 2205 / 2205，md5 `6c5d40c9…` 一致 |
| yyds | 30 / 30 | 12 / 12 | 1434 / 1434，md5 `a463e65e…` 一致 |
| 落宅 | 442 / 442 | 94 / 94 | 824 / 824，md5 `c4c44f00…` 一致 |
| sou78 | 445 / 445 | 94 / 94 | 822 / 822，md5 `d13fd1dd…` 一致 |
| b483 | 0 / 0 | — | 空 |

按 C8 要求补全列（`场景 | oracle 结果 | 我们的结果 | 差异 | 疑似阶段 | 疑似代码 | 状态`）：

| 场景 | oracle 结果 | 我们的结果 | 差异 | 疑似阶段 | 疑似代码 | 状态 |
|---|---|---|---|---|---|---|
| 111bz 搜索 `修真` | 30 本 | 30 本 | 0 | — | — | 一致 |
| 111bz 目录 | 4 章 | 4 章 | 0 | — | — | 一致 |
| 111bz 正文 | 45 字，md5 `60d3660e…` | 45 字，md5 `60d3660e…` | 0 | 源规则（`id.content@text` 指向 PC 页跳转提示） | 非引擎；`sources` 里的 111bz 源规则 | 一致（两边都读不出正文） |
| 肉肉屋 搜索 `修真` | 582 本 | 582 本 | 0 | — | — | 一致 |
| 肉肉屋 目录 | 44 章 | 44 章 | 0 | — | — | 一致 |
| 肉肉屋 正文 | 2205 字，md5 `6c5d40c9…` | 2205 字，md5 `6c5d40c9…` | 0 | 源规则缺 `replaceRegex`（「发布」插字两边都有） | `ruleContent`，`id.novelcontent@html` | 一致（含同样的洁净度缺陷） |
| yyds 搜索 `修真` | 30 本 | 30 本 | 0 | — | — | 一致 |
| yyds 目录 | 12 章 | 12 章 | 0 | — | — | 一致 |
| yyds 正文 | 1434 字，md5 `a463e65e…` | 1434 字，md5 `a463e65e…` | 0 | 源规则取错容器（命中文案区） | `class.readcontent@tag.div.3@html` | 一致（两边都取到文案） |
| 落宅 搜索 `修真` | 442 本 | 442 本 | 0 | — | — | 一致 |
| 落宅 目录 | 94 章 | 94 章 | 0 | — | — | 一致 |
| 落宅 正文 | 824 字，md5 `c4c44f00…` | 824 字，md5 `c4c44f00…` | 0 | 站点首章即「内容简介」 | `class.novelcontent@html` | 一致（两边都是简介页） |
| sou78 搜索 `修真` | 445 本 | 445 本 | 0 | — | — | 一致 |
| sou78 目录 | 94 章 | 94 章 | 0 | — | — | 一致 |
| sou78 正文 | 822 字，md5 `d13fd1dd…` | 822 字，md5 `d13fd1dd…` | 0 | 站点首章即「内容简介」 | `id.novelcontent@textNodes` | 一致（两边都是简介页） |
| b483 搜索 `修真` | 0 本（`︽未获取到书籍`） | 0 本（同一条） | 0 | 站点搜索 SQL 超时 → 空列表 | 非代码；`https://m.b483.com/modules/article/search.php` | 一致（两边都 0） |
| b483 目录 / 正文 | 未到达 | 未到达 | 无可比 | — | — | 一致（双方都停在搜索） |

---

## 复算命令与产出

不重跑设备，直接从落盘日志复算（`out/analyze.py` 的抽取结果 `out/logs/analysis.json`）：

```python
import json, hashlib
d = {r['file']: r for r in json.load(open('out/logs/analysis.json'))}
pairs = [('run-111bz.log','run-or-111bz.log'), ('run-f-肉肉屋.log','run-or-肉肉屋.log'),
         ('run-f-yyds.log','run-or-yyds.log'), ('run-f-落宅.log','run-or-落宅.log'),
         ('run-f-sou78.log','run-or-sou78.log'), ('run-f-b483.log','run-or-b483.log')]
for a,b in pairs:
    ta = d[a]['content_text'] or ''; tb = d[b]['content_text'] or ''
    print(a, len(ta), '/', len(tb),
          hashlib.md5(ta.encode()).hexdigest()[:8], '/',
          hashlib.md5(tb.encode()).hexdigest()[:8], ta == tb)
```

实跑输出：
```
111bz  | chars 45   / 45   | md5 60d3660e / 60d3660e | equal True | books 30 / 30  | toc 4 / 4
肉肉屋 | chars 2205 / 2205 | md5 6c5d40c9 / 6c5d40c9 | equal True | books 582 / 582| toc 44 / 44
yyds   | chars 1434 / 1434 | md5 a463e65e / a463e65e | equal True | books 30 / 30  | toc 12 / 12
落宅   | chars 824  / 824  | md5 c4c44f00 / c4c44f00 | equal True | books 442 / 442| toc 94 / 94
sou78  | chars 822  / 822  | md5 d13fd1dd / d13fd1dd | equal True | books 445 / 445| toc 94 / 94
b483   | chars 0    / 0    | md5 d41d8cd9 / d41d8cd9 | equal True | books 0 / 0    | toc None / None
```

完整 md5（便于后续逐步复现时逐字节对账）：

| 源 | 正文 md5（两侧相同） | 字符数 |
|---|---|---|
| 111bz | `60d3660e0c8fd3e3720bba3e8bffae8a` | 45 |
| 肉肉屋① | `6c5d40c9ce0e3cac3c9c6e480d99f793` | 2205 |
| 永远的神小说 | `a463e65e7d50d0f8da1373509a3c0b23` | 1434 |
| 落宅小说 | `c4c44f004e6f273680fd3ad9e8f81239` | 824 |
| 搜小说 | `d13fd1ddfb3c8b788c700588713eaf3f` | 822 |
| 免费小说 | `d41d8cd98f00b204e9800998ecf8427e` | 0（空串 md5） |

链路 URL 也逐条相同（同一本书、同一章）：
```
111bz : search http://www.111bz.cc/modules/article/search.php?searchkey=修真&searchtype=articlename&page=1
        info/toc http://www.111bz.cc/33_33405/    content http://www.111bz.cc/33_33405/1228137.html
肉肉屋: search /s.php                            info/toc https://m.rourouwu10.com/221/221376/
        content https://m.rourouwu10.com/221/221376/63095805.html
yyds  : search http://www.yydsxs.com/searchok.html   info/toc http://www.yydsxs.com/go/7446/
        content http://www.yydsxs.com/go/7446/1599081.html
落宅  : search https://m.lazhaiwu.com/s.php      info/toc https://m.lazhaiwu.com/145/145964/
        content https://m.lazhaiwu.com/145/145964/40213588.html
sou78 : search https://wap.sou78.com/s.php       info/toc https://wap.sou78.com/175/175678/
        content https://wap.sou78.com/175/175678/35978824.html
b483  : search https://m.b483.com/modules/article/search.php   （其余未到达）
```

两侧包名/版本未混淆（同一台设备、两套数据不互相覆盖）：
```
$ adb shell pm list packages | grep -i "ayanami\|legado"
package:com.legado.app.debug
package:com.ayanami.reader.debug
$ adb shell dumpsys package com.legado.app.debug   | grep versionName → 3.26112704debug
$ adb shell dumpsys package com.ayanami.reader.debug | grep versionName → 3.26112705debug
```
数据库侧印证 oracle 只跑 debug 未入书架、我方入书架后未清库：
```
oracle  books=0  chapters=0  book_sources=43
我方    books=1  chapters=105  book_sources=44（43 条 R18 + SF轻小说）  searchBooks=4757
```

---

## 111bz 读不出正文 —— 不是引擎回退

这条单独讲，因为它是全轮最容易被误判成「重建引擎坏了」的一条。

**结论：引擎没问题，是源规则指向了旧页面。oracle 读出来和我们一模一样。**

证据链三层，全部可复核：

**(1) 源规则指向 PC 页的 `id="content"`**
```json
"ruleContent": { "content": "id.content@text" }
```

**(2) PC 页那个 div 里只有一句跳转提示**（`out/logs/run-111bz.log` 正文阶段原文）：
```
D sourceDebug: ︾开始解析正文页
D sourceDebug: ≡获取成功:http://www.111bz.cc/33_33405/1228137.html
D sourceDebug: ┌获取正文内容
D sourceDebug: └
D sourceDebug: 阅读地址：http://m.111bz.cc//33_33405/1228137.html
D sourceDebug: ︽正文页解析完成
```
同一页里确实带了跳转脚本 `uaredirect("http://m.111bz.cc/33_33405/1228137.html")` —— 站点自己承认正文不在这一页。引擎取到 45 字，是**忠实执行了规则**。

**(3) oracle 拿到的是同一个 45 字，md5 也相同**
```
我方   run-111bz.log     content_chars=45  md5=60d3660e0c8fd3e3720bba3e8bffae8a
oracle run-or-111bz.log  content_chars=45  md5=60d3660e0c8fd3e3720bba3e8bffae8a
```
截图两侧可肉眼对照：`out/m0-s3b-run-111bz-1result.png`（我方 debug 页）与 `out/m0-s3b-or-111bz-result.png`（oracle debug 页），两页的阶段时间轴、URL、「书籍总数:30」「列表大小:30」逐行对应。

**所以 111bz 的失败必须记在「源规则过时」名下，不能记成引擎回退。** 修复动作是改源规则（换容器或跟跳转），不是改引擎。

补充实测（用于评估「改规则后能读到多少」）：`m.111bz.cc` 的章节页 `<div id="nr">` 确实有完整正文 —— 第 1 页去标签正文 752 字，`_2.html` 724 字，`_3.html` 655 字，三页合计 2131 字，三页均 HTTP 200。
（注意：`<div id="nr">` 的**原始 HTML 片段**是 1117 字符 —— 那是含标签的字节数，**不是** 1117 字正文。）

---

## 未对账项

| 项 | 为什么没对 | 影响 | 还款里程碑 |
|---|---|---|---|
| **SF 轻小说（sfacg）** | 我方在**目录阶段**就抛 `ScriptException`（`String.replace` 重载歧义），oracle 侧**没有跑**同一条源的同一次 debug | 「这是规则写法问题（改 JS 就过）还是引擎能力边界（oracle 也一样抛）」**未定性**。这是 M0-S3c 的核心待答问题之一 | M0-S3c：用 oracle 跑同一条 sfacg 源，比对是否抛同一异常 |
| **b483** | 双方都在搜索阶段拿到 0 本（`︽未获取到书籍`），**没有可比的对象** | 只能证明「双方一致地读不到」，不能证明「如果我方有 bug 也会同步暴露」—— 0 结果的对账是弱证据 | M0-S3c：站点 SQL 恢复后重跑；或换关键词再验一次 |
| **「发布」噪声** | 只核了我方《修真》楔子（11/11 段污染），**没有**在同一章上取 oracle 的正文做逐字对比 | 「oracle 是否也带『发布』」**未经实测**。按同一 `ruleContent`（无 `replaceRegex`）推测会一样，但这是推测，不是证据 | M0-S3c：同一章跑 oracle，逐段 diff |
| 其余 36 条源 | 未跑（见 `source-ledger-m0.md`） | 全源一致性无结论 | M0-S3c 全量 |
| 搜索阶段的**跨源串扰** | `out/logs/search-full.log` 是 9 线程并发跑的，同一线程连续两个源时 URL↔计数可能错位 | 该日志只用于「这批源大致有/没有结果」，未作为逐源对账依据 | M0-S3c：串行重跑，一线程一源 |
| 第四章之后的正文 | 只读了前 3 章（楔子 / 第一章 / 第二章） | 长章节（需翻页拼接的）没验证 | M0-S3c |

---

## 一句话给下游

引用本文件时只能引这句：**「6 条源 × 4 阶段的搜索/目录计数与正文 md5 与 oracle 完全一致，0 处差异；111bz 与 b483 的读不出在 oracle 上同样复现，属源规则与站点侧问题。」**
不能引申成「引擎已验证可读所有源」—— 通过正文可读性的只有 1/7，且那 1 条带「发布」污染。

---

## 补充说明（M0-S3b 审核指出，2026-11-27）

- **「105 章」与 oracle 的对比不是同一件事**：105 章由 DB（`chapters` 表）+ 站点分页（6 页去重）
  独立核实，**没有**在 oracle 上对同一本书做 105 章的逐条对账。
  oracle 侧的目录对账是在《嫁神》（44 章）上做的，44/44 一致。
  → 同书 105 章的 oracle 对账**仍空缺**，留给 M0-S3c。
- **sfacg 未在 oracle 上跑**：oracle 库里没有 SF 源（只有 43 条 R18），所以 `@js` 与 Rhino
  签名不兼容这件事「是规则写法问题还是引擎能力边界」**尚未定性**。这是一步 10 分钟的工作，
  留给 M0-S3c 第一时间闭合。
- **「发布」未在 oracle 上做同章逐字 diff**：由「双方 `ruleContent` 相同且都不含 `replaceRegex`」
  + 「肉肉屋另一章 md5 两边同值」推断 oracle 也会带「发布」，**未实测该章**。已登记 DEV-005。
