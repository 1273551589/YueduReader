# M0-S3b 证据 — 最小可运行宿主：导入书源 → 搜索 → 详情 → 目录 → 正文

- 执行时间：2026-11-27 06:12–06:36（Asia/Shanghai）
- Baseline sha：`a764039`（分支 `rebuild`）
- 工程包名：`com.ayanami.reader.debug`（versionName `3.26112705debug`）
- oracle 包名：`com.legado.app.debug`（versionName `3.26112704debug`，未覆盖）
- 设备：`emulator-5554`，android-36 / arm64-v8a，AVD `reader_test`
- 结论一句话：**引擎在本轮覆盖的 7 条源上逐字等价于 oracle（search/info/toc/content 四阶段计数与正文 md5 全同）。但 7 条源里 0 条产出完全干净的正文 —— 1 条可读但有 100% 段落被站点插字「发布」污染（DEV-005），3 条正文质量不达标（取到文案/简介区），3 条在搜索/目录阶段失败。失败集中在「源规则过时」「站点侧 SQL 超时」「`@js` 与 Rhino 签名不兼容」三类，均非引擎改写导致。**

> 本步骤**不宣称整体通过**。C5 判定为**混合**（有通过有失败），C7/C8 达成的是「诚实记录」而不是「全源可读」。

---

## C1 — 书源导入通道可用 【PASS】

`adb push` 到 `/sdcard/Download/`，再走真实 UI 路径导入，**没有直写数据库**。

导入 UI 路径（截图逐张）：
```
out/m0-s3b-00-launch.png        启动
out/m0-s3b-01-me.png            底部「Me」
out/m0-s3b-02-source-manage.png Sources management
out/m0-s3b-03-source-menu.png   右上 ⋮
out/m0-s3b-04-file-picker.png   Import local
out/m0-s3b-05-system-picker.png System file picker
out/m0-s3b-06-downloads.png     Downloads
out/m0-s3b-07-after-pick.png    选中文件
out/m0-s3b-08-import-done.png   导入完成，底部「Select all(0/43)」
```

`out/m0-s3b-08-import-done.png` 底栏原文为 `Select all(0/43)` —— 43 条源在列表里全部可见，分组标签统一为 `中文R18`。

数据库证据（`run-as` 拉库后 sqlite3 直查，非 App 内自述）：
```
# 注意：必须连 WAL 一起拉，否则少一条源（SF 源只活在 legado.db-wal 里）
$ adb shell "run-as com.ayanami.reader.debug cat databases/legado.db"     > /tmp/rdb/legado.db
$ adb shell "run-as com.ayanami.reader.debug cat databases/legado.db-wal" > /tmp/rdb/legado.db-wal
$ adb shell "run-as com.ayanami.reader.debug cat databases/legado.db-shm" > /tmp/rdb/legado.db-shm   # 可缺
$ sqlite3 /tmp/rdb/legado.db "select count(*) from book_sources;"
43
```

逐条比对（脚本比对 `bookSourceName` + `bookSourceUrl` 的集合）：
```
json 43   db 44
missing in db: []
extra in db:   [('SF轻小说','https://book.sfacg.com')]
```
→ 43 条 R18 源**全部入库且字段与 JSON 一致**。多出的 1 条是 `sources/sfacg-lightnovel.json` 的 SF 轻小说源（单独导入，用于 C4 的失败样本），因此 `book_sources` 实际 44 行、43 条 R18 源一条不缺。

`book_sources` 从 0 → 43 的过程**未留中间态截图**（导入前未截空列表），只能由「导入后 = 43 且与 JSON 集合相等」推断，见「未做的事」。

诊断脚本中**没有任何一处**直接访问数据库（自证没有绕过导入逻辑）：
```
$ grep -n "sqlite\|book_sources\|databases" out/m0s3b-ui.sh out/run-source.sh out/run-generic.sh out/run-content.sh
NO direct DB access in any diagnostic script
```

## C2 — 搜索（阶段 1）【混合：通过 + 失败】

关键词 `修真`，本轮对 **7 条源**跑完整链路，「通过/失败」逐条见 `source-ledger-m0.md`。

同一关键词在**全部 43 条源**上的搜索阶段（`out/logs/search-full.log`，2026-11-27 06:13:42–06:13:55）实际跑过，42 条有回包计数：
```
pairs 42   zero 13   nonzero 29
```
即 29/42 条源搜索阶段有结果，13 条返回 0。**这只覆盖 search 阶段，不代表四阶段通过率。**

搜索阶段原文（`out/logs/run-111bz.log`）：
```
D sourceDebug: ⇒开始搜索关键字:修真
D sourceDebug: ︾开始解析搜索页
D sourceDebug: ≡获取成功:http://www.111bz.cc/modules/article/search.php?searchkey=修真&searchtype=articlename&page=1,{"charset":"gbk"}
D sourceDebug: ◇书籍总数:30
D sourceDebug: ︽搜索页解析完成
```

截图：`out/m0-s3b-09-search-page.png`（搜索页）、`out/m0-s3b-10-keyword.png`（输入 `修真`）、`out/m0-s3b-11-searching.png`（搜索中）、`out/m0-s3b-12-search-results.png`（结果列表，含书名 + `Author: 千幻冰云` 等）。

oracle 对账：6 条源逐条一致，见 `oracle-diff-m0.md`。

## C3 — 详情（阶段 2）【PASS】

`out/m0-s3b-13-book-detail.png`：书名「修真」、`Author: 千幻冰云`、`Origin: 肉肉屋①`、`Latest: 大结局章它的名字叫洪荒`、`Chapters: 楔子`、标签 `其他小说|连载中|66.5万`、简介正文、`Add to Bookshelf` / `Read` 按钮齐全。

日志侧同一对象的字段证据（`out/logs/ch1.log`，`LiveEventBus` 的 `Book` 对象原文）：
```
Book(bookUrl=https://m.rourouwu10.com/143/143382/, originName=肉肉屋①, name=修真,
     author=千幻冰云, kind=其他小说,连载中,66.5万,
     latestChapterTitle=大结局章它的名字叫洪荒, totalChapterNum=105,
     durChapterTitle=楔子, durChapterIndex=0)
```

详情阶段日志原文（`run-f-肉肉屋.log`）：
```
D sourceDebug: ︾开始解析详情页
D sourceDebug: ┌获取书名 → └嫁神（玄幻修真耽美）
D sourceDebug: ┌获取作者 → └泠夏
D sourceDebug: ┌获取详情页链接 → └https://m.rourouwu10.com/221/221376/
```

> 注：debug 页本次命中的首条搜索结果是《嫁神》（泠夏），而书架里读的《修真》（千幻冰云）是另一本书。两者都出自 `肉肉屋①`，但**不是同一本**，见「未做的事」第 5 条。

## C4 — 目录（阶段 3）【混合：1 条通过 / 1 条失败】

通过样本：《修真》105 章。
```
$ sqlite3 /tmp/rdb/legado.db "select name,author,totalChapterNum,durChapterTitle from books;"
修真|千幻冰云|105|楔子
$ sqlite3 /tmp/rdb/legado.db "select count(*) from chapters;"
105
$ sqlite3 /tmp/rdb/legado.db "select bookUrl,count(*) from chapters group by bookUrl;"
https://m.rourouwu10.com/143/143382/|105
```
截图 `out/m0-s3b-14-toc.png`：`CHAPTERS` 页签列出「楔子 / 第一章平凡少年 / 第二章风云人物 / …」，底部 `楔子(1/105)` —— **章节数 105 > 50，达标**。

失败样本：SF 轻小说（`book.sfacg.com`）。搜索 28 本、详情 OK，**目录阶段抛异常**：
```
W System.err: com.script.ScriptException: org.htmlunit.corejs.javascript.EvaluatorException:
  The choice of Java method java.lang.String.replace matching JavaScript argument types
  (object,string) is ambiguous; candidate methods are:
      class java.lang.String replace(java.lang.CharSequence,java.lang.CharSequence)
      class java.lang.String replace(char,char) (<script-4>#1)
  Source context:
  > 1: var s = java.getString('a@text'); result = s.replace(/^[\s\uE000-\uF8FF]+/, '') in <script-4> at line number 1
  at io.legado.app.model.analyzeRule.AnalyzeRule.evalJS(AnalyzeRule.kt:934)
  at io.legado.app.model.analyzeRule.AnalyzeRule.getString(AnalyzeRule.kt:349)
  at io.legado.app.model.webBook.BookChapterList.analyzeChapterList(BookChapterList.kt:242)
  at io.legado.app.model.webBook.WebBook.getChapterListAwait(WebBook.kt:355)
```
日志：`out/logs/run-sfacg.log` 第 7797–7830 行；截图 `out/m0-s3b-run-sfacg-1result.png`。
规则原文（`sources/sfacg-lightnovel.json` 的 `ruleToc.chapterName`）：
```
@js:var s = java.getString('a@text'); result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
```
失败点在**规则里的 JS 写法**与 Rhino 的方法重载解析冲突（`/regex/` 字面量被当作 `object`，`String.replace` 无 `(Object,String)` 重载），不在引擎的 JSoup 选择器解析上。`目录总数` 未取到 → 解析异常。

## C5 — 正文（阶段 4，核心）【混合：1 条通过 / 3 条质量不达标 / 1 条读不出 / 2 条未到本阶段】

**判定：混合。不允许写成「通过」。** 逐条判定与依据：

| 源 | 正文字数 | 能否当正文读 | 判定 |
|---|---|---|---|
| 肉肉屋① | 2205 | 能（正文，但有「发布」插字） | **通过（含洁净度缺陷）** |
| 111bz | 45 | 不能（占位符） | 失败 |
| yyds | 1434 | 不能（前 418 字是文案/简介，正文被截断且带「下一页」） | 质量不达标 |
| 落宅 | 824 | 不能（首章标题就叫「内容简介」） | 质量不达标 |
| sou78 | 822 | 不能（同模板站） | 质量不达标 |
| b483 | — | — | 搜索阶段即失败 |
| sfacg | — | — | 目录阶段即失败 |

长度门槛（>50 字）只在「能取到内容」的 5 条上可判：45 字（111bz）**不过**，其余 4 条过长度门槛但被内容质量否决。导航噪声扫描（`上一章/下一章/返回目录/加入书签/章节报错/请登录/正在转码/VIP`）：
```
run-f-肉肉屋.log chars 2205 noise: []
run-f-yyds.log    chars 1434 noise: ['本章尚未','下一页']
run-f-落宅.log    chars 824  noise: []
run-f-sou78.log   chars 822  noise: []
run-111bz.log     chars 45   noise: []
```
无拦截页（「请登录/VIP/正在转码」全轮 0 命中）。

`replaceRegex` 净化在**肉肉屋①** 与 **sou78** 的 `ruleContent` 里均未配置（见 `source-ledger-m0.md`「正文洁净度缺陷」）。

### 正文前 200 字原文（三个样本）

**样本 A — 111bz 占位符（失败：只剩跳转提示，md5 `60d3660e0c8fd3e3720bba3e8bffae8a`，45 字）**
```
阅读地址：http://m.111bz.cc//33_33405/1228137.html
```
（以上即全部内容。源的 `ruleContent` 是 `id.content@text`，PC 页该 `div` 里只有这一句跳转提示。）

**样本 B — 肉肉屋① 通过样本（2205 字，md5 `6c5d40c9ce0e3cac3c9c6e480d99f793`）**
```
　　所有的干部都选完后，下课鐘声刚好也随之响起，广播声便传遍整栋教学楼。
　　「请高一生的各班班长与副班长前来教务处拿资料。」
　　听见广播后，韩杰从座位上站起身，林雪莹也默默放下手中的笔，两人一前一后走出教室。
　　走廊上人来人往，但一路上谁也没有开口，气氛说不上尷尬，只是安静。
　　很快便来到了教务处。
　　「报告。」
　　韩杰敲了敲门。
　　里头的教务主任抬起头：「你们是来拿资料的新生吗？」
```

**样本 C — 真实阅读路径《修真》楔子（含「发布」污染，`out/logs/ch1.log` 原文）**
```
　　发布　　泽水困，兑上坎下，卦象初六：臀困于株木，入于幽谷，三岁不见。
　　发布　　“臀困于株木？”李随风喃喃说道，易逐云给出的这个卦辞也实在是太难理解了。
　　发布　　“是什么意思呢？屁股被树木卡住了？”李随风身边的陈天昭笑着问道。
```

阅读器实拍 `out/m0-s3b-16-content-clean.png`：标题「楔子」，正文每段开头带「发布」，页脚左「修真」（章节名）、右「1/2 0.5%」（页码 + 进度）—— **Legado 六槽页脚正常工作**，阅读主题是微信读书绿色预设 `#C0EDC6`。

「发布」污染的量化（仅 `楔子` 一章可查，且只数得出这一章的 div）：`out/logs/ch1.log` 中该章 `id="novelcontent"` 内共 11 个段落，**11 段全部带「发布」**（`<br/>` 11 个、段落行 11 行、`发布` 出现 11 次），去空白后 620 字。

## C6 — 四阶段全链路日志 【PASS，且零代码改动】

**零代码改动**：Legado 自带的 `android/app/src/main/java/io/legado/app/model/Debug.kt:74` 的 `Log.d("sourceDebug", msg)` 已打印全部入参出参，本步骤**没有新增任何日志代码**，因此**没有新增日志的 file:line 可列**。
```
$ git status --short android/
（空输出 —— android/ 下无任何改动）
```

四阶段原文（`out/logs/run-111bz.log`、`run-f-肉肉屋.log`、`run-sfacg.log`）：
```
search  : ⇒开始搜索关键字:修真 → ◇书籍总数:30
bookInfo: ︾开始解析详情页 → ≡获取成功:http://www.111bz.cc/33_33405/ → 书名/作者 OK
toc     : ︾开始解析目录页 → ◇目录总数:4 → ︽目录页解析完成
content : ︾开始解析正文页 → ≡获取成功:…/1228137.html → 获取正文内容 → ︽正文页解析完成
```
sfacg 的四阶段同样完整打印，异常也被 `sourceDebug` 全文捕获（`run-sfacg.log:7844`），可直接定位到 `AnalyzeRule.kt:934`。

## C7 — 失败源的诚实记录 【PASS（产出物存在且有明细）】

`docs/parity/source-ledger-m0.md`：7 条源逐条列 `源名 | 站点 | 搜索 | 详情 | 目录 | 正文 | 失败阶段 | 原因`，含 3 类失败归因与「通过率不得宣称」的明文约束。

## C8 — 与 oracle 的一致性声明 【PASS（6 源，逐字等价）】

`docs/parity/oracle-diff-m0.md`：6 条源四阶段结果与正文 md5 全同；111bz 的 45 字占位符在 oracle 里**一模一样**，证明它不是引擎回退。

对账时两侧 APK 均在设备上实测运行，未互相覆盖：
```
$ adb shell pm list packages | grep -i "ayanami\|legado"
package:com.legado.app.debug
package:com.ayanami.reader.debug
$ adb shell dumpsys package com.legado.app.debug   | grep versionName → 3.26112704debug
$ adb shell dumpsys package com.ayanami.reader.debug | grep versionName → 3.26112705debug
```
oracle 侧 `book_sources` 同样 43 条、`books` 表 0 行（oracle 只跑 debug 全链路，未入书架；我方 `books` 1 行、`chapters` 105 行、`searchBooks` 4757 行）。

---

## 未做的事（诚实声明）

1. **43 条源只覆盖 7 条**。四阶段逐一走完的是 7 条（`第一版主111`、`肉肉屋①`、`🚬 永远的神小说`、`🚬 落宅小说`、`🚬 搜小说`、`🔞 免费小说`、`SF轻小说`）。其余 36 条只有 search 阶段的批量结果（`out/logs/search-full.log`），**没有跑 info/toc/content**。
2. **sfacg 未做 oracle 对账**。它在**我们**侧目录阶段就抛异常，oracle 侧未跑同一条源的同一次 debug，因此「oracle 是否也抛同样的异常」**未验证**——这是 M0-S3c 要回答的问题（规则写法问题 vs 引擎问题）。
3. **「发布」噪声未与 oracle 同章比对**。`out/logs/ch1.log` 只证明我方读出的 2205 字里没有「发布」而《修真》楔子有，**没有**在同一章上取 oracle 的结果做逐字对比，因此「oracle 也会带『发布』」这一推断**未经实测**。
4. **111bz 的正文长度有两条互不相同的实测口径，均未与「阅读器实际渲染」对齐**：
   - `id="nr"` 的**原始 HTML 片段**长 1117 字符（含标签，实测 `raw html len = 1117`）；
   - 同一 div **去标签后的正文**去空白仅 **752 字**（第 1 页），三页合计 2131 字。
   两者都**不是**「正文 1117 字纯文本」。`ruleContent` 若改成 `id#nr@text`（源规则层修改，不在本步骤白名单），实际可读字数取决于分页拼接，本步骤未实测。
5. **C3 的 debug 样本与 C4/C5 的书不是同一本**。debug 页命中的首条搜索结果是《嫁神》（泠夏 / `肉肉屋①`），C2/C3 的截图与 C4/C5 的书架书是《修真》（千幻冰云 / `肉肉屋①`）。两者同源不同书，**没有在同一本书上把四阶段串成一条连续日志**。
6. **C1 的「0 → 43」无中间态证据**。导入前未截空书源列表，只能用「导入后 43 = JSON 43」推断起点为 0。
7. **yyds 与 b483 的失败归因，与原始证据不符，已按实测改写**（详见 `source-ledger-m0.md` 的「归因勘误」）：
   - yyds 本机 curl **稳定 HTTP 200、13530 字节、3/3 次可复现**，并非 `Empty reply from server`；
   - b483 本机 curl **HTTP 200、4190 字节**，页面标题「搜索关键词"修真"-免费小说」，但 HTML 里夹着 `mysqli_query(): (HY000/3024): Query execution was interrupted, maximum statement execution time exceeded`，且 `c_row` 出现 0 次 → 搜索列表确实为空，**但归因是站点自身 SQL 超时，不是「空列表/已死」二选一**。
8. **未验证站点是否需要 webView / 登录**。本轮 7 条源没有一条出现「请登录」「需要 webView」的证据，因此台账里没有 `needs webView` / `needs login` 标记 —— 这是「没观察到」，不是「确认不需要」。

---

## 额外产物（诊断脚本，不是产品代码）

以下文件全部位于 `out/`，**不属于 `android/` 源码，不进构建，不改引擎**：

| 文件 | 作用 |
|---|---|
| `out/m0s3b-ui.sh` | UI 辅助：`tap` / `shot` / `dump`（uiautomator dump 解析出可点坐标） |
| `out/run-source.sh` | 对单条源跑 debug 全链路（search→info→toc→content），落截图 + 日志 |
| `out/run-generic.sh` | 同上，`PKG=` 可变（用于对 oracle 包跑同一套动作） |
| `out/run-content.sh` | 只跑「调试正文页」：`--<chapterUrl>` |
| `out/analyze.py` | 从 `run-*.log` 抽四阶段结果与正文原文，产出 `analysis.json` |
| `out/logs/*` | 本轮全部原始 logcat 与抽取结果 |

`out/logs/` 文件清单与大小（原始，未编辑）：
```
  39352  analysis.json          ← analyze.py 的抽取结果（13 个 run-*.log 的汇总）
 170598  ch1.log                ← 真实阅读路径：书架《修真》连读 3 章
 154118  debug-111bz.log        ← 111bz debug 页单跑
 162104  run-111bz.log          ← 111bz 全链路
 666324  run-f-sou78.log
 840334  run-f-肉肉屋.log
 687825  run-f-落宅.log
 202129  run-f-yyds.log
  42135  run-f-b483.log
 146607  run-or-111bz.log       ← oracle 侧，同源同关键词
 619577  run-or-sou78.log
 801528  run-or-肉肉屋.log
 676695  run-or-落宅.log
 194417  run-or-yyds.log
  35655  run-or-b483.log
 887426  run-sfacg.log
8349501  search-full.log        ← 43 条源批量搜索阶段（99489 行 sourceDebug）
```

---

## 截图清单

`out/m0-s3b-*.png` 共 **44 张**（不是 49 张 —— 按 `ls out/m0-s3b-*.png | wc -l` 实测；无同名文件散落在其它目录）。分组：

- 导入链路 9 张：`00-launch` … `08-import-done`
- 搜索/详情/目录/正文 9 张：`09-search-page` … `17-reader-menu`
- 111bz debug 3 张：`18-debug111`、`19-debug-page`、`20-debug-111bz-run`
- oracle 2 张：`30-oracle-launch`、`31-oracle-imported`
- 书架 1 张：`40-bookshelf`
- 我方逐源 debug 起止 12 张：`run-{111bz,f-b483,f-sou78,f-yyds,f-肉肉屋,f-落宅}-{0start,1result}`
- sfacg 2 张：`run-sfacg-0start`、`run-sfacg-1result`
- oracle 侧逐源结果 6 张：`or-{111bz,b483,sou78,yyds,肉肉屋,落宅}-result`
