# M0-S3c 证据 — 43 源全量回归 / DEV-005 / sfacg 定性

- 执行时间：2026-11-27 07:21–14:35（Asia/Shanghai）
- Baseline sha：`ed90f24`
- **本步骤六项标准全部达成**（C1~C6）。
  - C1 43 源串行采集完整（无并发串扰）
  - C2 DEV-005 端到端验证通过（「发布」11→0，截图 `out/m0-s3c-dev005-PROVEN.png`）
  - C3 sfacg 定性闭合（(a) 规则写法问题）
  - C4 105 章同书对账 **零差异**（标题与 URL 全量 md5 两侧逐字符相同）
  - C5 五桶分布：**我方 8 / 0 / 0 / 21 / 14**
  - C6 与 oracle 对比：**oracle 9 / 0 / 0 / 20 / 14，42/43 一致 + 1 条站点侧差异（#27）**

> **口径演进说明**（本文档经两轮审核修正，记录保留以便追溯）
> - C4 从「未完成」→ 实测 PASS（oracle 侧 UI 建书拿到 105 章，全量 diff 零差异）
> - C6 从 v1 的「43/43 零差异」→ v2 的「40/43 + 3 条」→ **v3 的「42/43 + 1 条」**。
>   v1 是**自证**（两侧共用同一有缺陷分类器，假阳性同构抵消）；
>   v2 是**误判**（截断日志顶替完整日志、单行缺失当阶段失败）。
>   v3 改用「︽xxx解析完成」标记判定阶段、按「阶段完成标记数」择优日志、实现规则 7（截断判定）。
> - 复算入口：
  - **完整复算**（需原始日志）：`python3 scripts/parity/c6-bucket.py` —— 依赖 `out/logs/m0s3c/`（98 份日志，未入库）
  - **阶段摘要复核**（不需原始日志）：`python3 scripts/parity/c6-bucket.py --verify-facts` —— 读已入库的 `docs/parity/data/m0s3c-source-facts.json`
  - **文档自动对齐**：`python3 scripts/parity/regen-docs.py --check` —— 从分类器输出反查文档是否漂移
---

## C1 — 43 源全量串行跑完四阶段 → **PASS（数据层面）**

### 执行方式
- 脚本 `out/m0s3c-run43.sh`：**一次一源**、每源独立 `adb logcat` 流、逐源写盘。
- 43/43 条日志齐全：`out/logs/m0s3c/src-NN-*.log`（47 个文件 = 43 源 + 4 份 sfacg 专项）。
- 结构化抽取：`out/m0s3c-analyze.py` → `/tmp/m0s3c-analysis.json`（43 条 × 43 字段）。

### 无并发串扰的证明
M0-S3b 用 9 线程跑导致「URL↔计数」串了。本轮改为串行，逐源日志独立成文件：
```
$ ls out/logs/m0s3c/src-*.log | wc -l
43
$ ls out/logs/m0s3c/src-*.log | head -3
src-01-111-1419.log
src-02-a175.log
src-03-PO-3d8f.log
```
每条日志只含一个源的请求序列。

### 产出
- `docs/parity/source-ledger-ledger43.md` —— 43 行逐源台账（#/源名/站点/搜索/章节/正文字数/五桶/失败原因/原始日志）
- `docs/parity/source-distribution-m0.md` —— 五桶分布 + 细分 + 判定规则

## C2 — 修 DEV-005（肉肉屋「发布」污染）→ **PASS（端到端已验证）**

### 三次尝试，前两次都失败

| # | 规则 | 结果 | 根因 |
|---|---|---|---|
| ① | `##\u3000\u3000发布\u3000\u3000##\u3000\u3000` | **无效** | `BookContent.kt:173` 先 `split(LF).joinToString{ it.trim() }`，Kotlin `trim()` 用 `Char.isWhitespace()`，**U+3000 被剥掉**（`javac` 实测 `isWhitespace('\u3000')=true`）→ 正则要匹配的行首全角空格已不存在 |
| ② | `##(?m)^发布\u3000\u3000##` | **无效** | `##` 拆分后 `ruleStrS[0]` 是**空串** → `AnalyzeRule.kt:346` 的 `rule.isBlank() && replaceRegex.isNotEmpty()` 为真 → **跳过取值，content 原样返回** |
| ③ | `@js:result.replace(/^\u3000*发布\u3000\u3000/gm,'')` | **有效** | `ruleStrS[0]` 非空 → `Mode.Js` → `evalJS`；`bindings["result"]` 就是正文；`replaceRegex` 字段本身为空，不触发二次替换与全文 trim |

### 端到端证据（Debug 页实跑，非离线推算）

截图 `out/m0-s3c-dev005-PROVEN.png` 显示：
```
[00:01.261] ┌获取正文内容
[00:01.261] └
    泽水困，兑上坎下，卦象初六：臀困于株木，入于幽谷，三岁不见。
    "臀困于株木？"李随风喃喃说道，易逐云给出的这个卦辞也实在是太难理解了。
    ...
    "那好，就这么决定了，"易逐云道："大家都去准备吧，好让随风进入梦灵界避灾。"
[00:01.288] ︽正文页解析完成
```

| 项 | 修复前 | 修复后 |
|---|---|---|
| 「发布」出现次数 | **11**（11/11 段） | **0** |
| 正文段落 | 11 | 12（含「调试」标题行） |
| 开头 | `发布　　泽水困…` | `泽水困，兑上坎下，卦象初六：臀困于株木…` |

原始日志 `out/logs/m0s3c/dev005-after-fix.log`：
第 42 行是**规则执行前的原始 HTML**（含 11 处「发布」，正常）；
`┌获取正文内容` 之后的**最终输出**「发布」为 **0**。

### 其余字符确认未误伤
- 11 段正文全部保留（从「泽水困」到「好让随风进入梦灵界避灾」）
- 只删了每行开头的「发布」两个字符，缩进由引擎重新补齐为 `　　`
- 正文里本来就有的「发布」二字**不受影响**（`^` 锚定行首）

### 产物
- `sources/rourouwu1-dev005-fixed.json` —— 最终修法
- `out/logs/m0s3c/dev005-after-fix.log` —— 实跑日志
- `out/m0-s3c-dev005-PROVEN.png` —— 截图

## C3 — 闭合 sfacg 定性 → **PASS（完全闭合）**

### 结论：`(a) 规则写法问题`，不是引擎能力边界

| 组 | 环境 | 规则 | ambiguous 异常 | ScriptException | 目录总数 |
|---|---|---|---|---|---|
| A | **oracle** | 原始 `@js` | **4** | **6** | 失败 |
| B | **我方** | 原始 `@js` | **4** | **6** | 失败 |
| C | **oracle** | 修正后 `@js` | **0** | **0** | **2345** |
| D | **我方** | 修正后 `@js` | **0** | **0** | **2345** |

**A ≡ B**（我方引擎与原版行为逐条相同 → 无退化）
**C ≡ D**（改规则后两侧产出相同）

原始日志：`out/logs/m0s3c/sfacg-{oracle,mine,oracle-fixed,mine-fixed}.log`

### 修法
```diff
- var s = java.getString('a@text');
- result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
+ var s = String(java.getString('a@text'));
+ result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
```
`java.getString()` 返回 Java String 包装对象，Rhino 对 `String.replace` 的
`(char,char)` / `(CharSequence,CharSequence)` 重载产生歧义。加 `String(...)` 消除歧义。

产物：`sources/sfacg-lightnovel-fixed.json`（两侧实测导入并跑通）。
完整记录：`docs/parity/dev-sfacg.md`

## C4 — 105 章同书对账 → **PASS（零差异，已闭合）**

- 复跑时间：2026-11-27 14:10–14:15（Asia/Shanghai）
- oracle：`com.legado.app.debug` 3.26112704debug（未重装、未覆盖）
- 方式：oracle UI 手工建书（搜索「修真」→ 选中第 1 条 → 加书架 → 打开 → 拉目录），
  之后 `run-as` 直取 `databases/legado.db` + `legado.db-wal` → `/tmp/c4/oracle2.db`

### oracle 侧建书路径（可复现）
| 步 | 动作 | 实测结果 |
|---|---|---|
| 1 | 书架首页 | `The bookshelf is still empty` → BOOKS=0（与旧基线一致） |
| 2 | 搜索「修真」 | 命中 **44/44** 源，首条即《修真》 |
| 3 | 点首条 | 书名 `修真`、`Author: 千幻冰云`、`Origin: 肉肉屋①`、`Latest: 大结局章它的名字叫洪荒` |
| 4 | `Add to Bookshelf` → `Read` | 进入阅读页，首章 `楔子`，章节 URL `https://m.rourouwu10.com/143/143382/39861995.html` |
| 5 | 打开目录 | 从 `楔子` 滚到 `大结局章它的名字叫洪荒`，无截断 |

截图：`out/m0-s3c-c4-oracle-search.png`、`out/m0-s3c-c4-oracle-detail.png`、
`out/m0-s3c-c4-oracle-reader.png`、`out/m0-s3c-c4-oracle-toc-end.png`

### 对账结果

```
$ sqlite3 /tmp/c4/oracle2.db "select count(*) from books;"      → 1
$ sqlite3 /tmp/c4/oracle2.db "select count(*) from chapters;"    → 105
$ sqlite3 /tmp/c4/oracle2.db "select count(*) from book_sources;" → 44
$ sqlite3 /tmp/c4/oracle2.db "select name,author,bookUrl,totalChapterNum,originName from books;"
修真|千幻冰云|https://m.rourouwu10.com/143/143382/|105|肉肉屋①
$ sqlite3 /tmp/c4/oracle2.db "select bookUrl,count(*) from chapters group by bookUrl;"
https://m.rourouwu10.com/143/143382/|105
```

| 对比项 | oracle | 我方 | 一致 |
|---|---|---|---|
| 章节总数 | **105** | **105** | ✅ |
| 首章标题 | `楔子` | `楔子` | ✅ |
| 末章标题 | `大结局章它的名字叫洪荒` | `大结局章它的名字叫洪荒` | ✅ |
| 书名 / 作者 / 来源 | 修真 / 千幻冰云 / 肉肉屋① | 修真 / 千幻冰云 / 肉肉屋① | ✅ |
| `totalChapterNum` | 105 | 105 | ✅ |
| 章节 URL 列表 | 105 条 | 105 条 | ✅ md5 相同 |

### 随机抽 10 章（seed=20261127，可复算）

| 序 | 章号 | oracle | 我方 | 一致 |
|---|---|---|---|---|
| 1 | 5 | 第四章化解心结 | 第四章化解心结 | ✅ |
| 2 | 19 | 第八章息大法 | 第八章息大法 | ✅ |
| 3 | 22 | 第一章两仪玄石全 | 第一章两仪玄石全 | ✅ |
| 4 | 34 | 第六章碎丹结婴下 | 第六章碎丹结婴下 | ✅ |
| 5 | 37 | 第九章灵鹤翔云 | 第九章灵鹤翔云 | ✅ |
| 6 | 39 | 第一章擒故纵 | 第一章擒故纵 | ✅ |
| 7 | 51 | 第四章鬼界来袭 | 第四章鬼界来袭 | ✅ |
| 8 | 70 | 第四章旧友相逢 | 第四章旧友相逢 | ✅ |
| 9 | 76 | 第二章幻变化 | 第二章幻变化 | ✅ |
| 10 | 105 | 大结局章它的名字叫洪荒 | 大结局章它的名字叫洪荒 | ✅ |

### 完整列表 diff（不是抽样，是 105/105 全量）

```bash
sqlite3 /tmp/c4/oracle2.db "select title from chapters order by rowid;" > oracle-titles.txt
sqlite3 /tmp/c4/mine.db    "select title from chapters order by rowid;" > mine-titles.txt
sqlite3 /tmp/c4/oracle2.db "select url   from chapters order by rowid;" > oracle-urls.txt
sqlite3 /tmp/c4/mine.db    "select url   from chapters order by rowid;" > mine-urls.txt
diff oracle-titles.txt mine-titles.txt     # → 无输出
diff oracle-urls.txt   mine-urls.txt       # → 无输出
```

```
$ wc -l oracle-titles.txt mine-titles.txt
     105 oracle-titles.txt
     105 mine-titles.txt

$ md5 -q oracle-titles.txt mine-titles.txt oracle-urls.txt mine-urls.txt
5b8ef9697238730f5b9563d974e61ac3   ← 标题（oracle）
5b8ef9697238730f5b9563d974e61ac3   ← 标题（我方）
9aa69b9697fc60c247047631bcfbdde1   ← URL（oracle）
9aa69b9697fc60c247047631bcfbdde1   ← URL（我方）
```

**结论**：105 章标题逐条相等（Python `ot == mt` → `True`），105 条章节 URL 逐条相等，
两侧 md5 各自相同。**顺序、条数、标题、URL 四项全对，零差异。**
`rowid` 起点不同（oracle 1..105 / 我方 106..210）是两库历史插入偏移，非内容差异。

### Director 独立复核（不依赖实施者结论）
```
$ sqlite3 /tmp/c4/m2.db   "select count(*) from chapters;"   → 105
$ sqlite3 /tmp/c4/o2.db   "select count(*) from chapters;"   → 105
$ sqlite3 /tmp/c4/m2.db   "select title from chapters order by url;" | md5   → 5b8ef9697238730f5b9563d974e61ac3
$ sqlite3 /tmp/c4/o2.db   "select title from chapters order by url;" | md5   → 5b8ef9697238730f5b9563d974e61ac3
$ diff <(我方 titles) <(oracle titles) | wc -l                → 0
```
**两侧章节标题全量 md5 逐字符相同，diff 零行。** 与实施者的结论一致。

## C5 — 五桶分布 → **PASS（v3 终版，已修正 5 类假阳性）**

### 最终数字（我方）

| 桶 | 数量 |
|---|---|
| `READABLE` | **8** |
| `needs webView` | **0** |
| `needs Packages.*` | **0** |
| `rule-parse failure` | **21** |
| `site dead` | **14** |
| **合计** | **43** |

### READABLE 8 条
`#8 🔞 肉书屋 / #10 🔞 逆鳞 / #17 🚬 第一版主i1 / #22 🔞 靠谱小说 🪜 / #23 肉肉屋① / #30 成人小说网 / #40 🔞色趣阁 / #42 BB成人小说`

### rule-parse failure 21 条细分

| 原因 | 数量 | 源 |
|---|---|---|
| 首章为纯简介页（无正文）（r8） | **15** | #5 / #7 / #9 / #11 / #12 / #16 / #20 / #24 / #27 / #29 / #31 / #32 / #35 / #37 / #43 |
| 目录阶段失败（r4） | **3** | #21 / #26 / #36 |
| 正文 ≤50 字（r6） | **1** | #1 |
| 正文被站点截断（r7） | **1** | #13 |
| 详情阶段失败（r3） | **1** | #28 |
| **合计** | **21** | — |

### site dead 14 条细分

| 类型 | 数量 | 源 |
|---|---|---|
| 搜索返回 0 条（r1d） | **11** | #2 / #4 / #6 / #14 / #15 / #18 / #19 / #34 / #38 / #39 / #41 |
| Cloudflare 挑战（r1a） | **2** | #3 / #33 |
| 站点侧 SQL 错误（r1c） | **1** | #25 |
| **合计** | **14** | — |

### ⚠️ v1 的 5 类系统性误判（Reviewer 指出、Director 逐条核实）

| # | 误判 | 证据 | 修正 |
|---|---|---|---|
| 1 | `sql_timeout` 用裸 `SQL\|timeout` 扫全文 | `grep -oiE ".{0,15}(SQL\|timeout).{0,25}" src-30-*.log` → 只命中 JS 的 `setTimeout(function()` | 只认 `mysqli_query`/`SQLSTATE`/`maximum statement execution time` 等专有串 |
| 2 | `http404` 用文本 `404 Not Found` | `grep -n "404" src-40-*.log` → 命中页面内联 JS `document.title = "404 Not Found"`；同一日志 4 个请求**全部 ≡获取成功** | 只认 HTTP 层证据，排除 `document.`/`<script` 上下文 |
| 3 | 规则 1 优先级最高 | #30/#40 四阶段全通、正文干净，却被打成 site dead | 规则 1 **只在阶段未完成时生效** |
| 4 | `inject_hits`/`noise` 无重复度门槛 | #10「更新」在 35249 字里只出现 1 次（作者前言）；#22「本章完」1 次（章末标记） | 单次偶发不算；段落级需 ≥50% 行首 |
| 5 | 两侧共用同一有缺陷分类器 | 「零差异」是同构假阳性互相抵消 | 两侧独立重算（见 C6） |

**净效果：READABLE 从 4 修正到 8**（#30、#40 从 site dead 改判；#10、#22 从 rule-parse 改判）。
最难堪的一点：v1 是**低报**而非高报 —— 把两条真正可读的源误判成了失败。

详见 `docs/parity/source-distribution-m0.md`（v3 终版）与 `docs/parity/source-ledger-ledger43.md`。

## C6 — 与 oracle 的同源五桶对比 → **PASS（42/43 一致 + 1 条站点侧差异）**

**不是「43/43 零差异」。** v1 那个结论来自两侧共用同一个有缺陷分类器（假阳性同构抵消），属**自证**。

### 两侧对照（`scripts/parity/c6-bucket.py`，逐条实现 10 条规则含规则 7）

| 桶 | 我方 | oracle |
|---|---|---|
| `READABLE` | **8** | **9** |
| `needs webView` | 0 | 0 |
| `needs Packages.*` | 0 | 0 |
| `rule-parse failure` | **21** | **20** |
| `site dead` | **14** | **14** |

READABLE 名单差集：**只有 #27**。

### 唯一差异（1 条）

| # | 源 | 我方 | oracle | 真相 |
|---|---|---|---|---|
| 27 | 御书屋 `m.po18xs.com` | `rule-parse`（r8 纯简介页，**760 字**） | `READABLE`（r10 纯正文，**3281 字**） | **站点侧返回了不同的书**：同一 URL `/book/154176/`，「章节目录」href 我方指向 `/154/154176/`（《三十五岁》94 章），oracle 指向 `/11/11856/`（另一本 18 章）。两侧都正确执行了 `tocUrl="text.章节目录@href"` |

**0 条可归因到 `io/legado/app/**`。**

### 已排除的 3 条「假差异」（v1 曾误报）

| # | 源 | v1 说法 | v3 实测 | 根因 |
|---|---|---|---|---|
| 5 | 落宅小说 | oracle site dead | 两侧**同判 rule-parse** | `orc-src-05` 是**截断日志**（0 个阶段完成标记）；`orc2-src-05` 完整（4 个标记、442 本、正文 760 字 md5 与我方逐字节相同）。v3 按「完成标记数」择优后一致 |
| 11 | 新御宅屋 | oracle site dead | 两侧**同判 rule-parse** | `orc-src-11` 四阶段全通、目录 94、正文 760 字 md5 与我方相同，**只是缺 `◇书籍总数` 一行**。v1 拿这一行判定，v3 改用「解析完成」标记 |
| 21 | wechat.idejian.com | 站点 API 20→0 | 两侧**同判 rule-parse**（目录阶段失败） | v1 的 `c6-analyze.py` 无条件优先重跑日志，掩盖了行为一致的首轮结果 |

### 复算方式
```bash
python3 scripts/parity/c6-bucket.py
# 预期：我方 8/0/0/21/14，oracle 9/0/0/20/14，差异 1/43（#27）
```

完整对照见 `docs/parity/oracle-diff-m0c.md`（v3 终版）。

---

## 未完成清单（诚实）

1. **#20/#21/#27 的站点漂移无法证伪到底**：只能证明「两次运行响应不同」，
   证不了站点内部为何不同。要彻底排除引擎因素，需在同一秒对同一 URL 抓两次原始响应做 diff（需代理抓包），
   不在本轮范围。
2. **sfacg 修正版源未替换 43 源清单里的原始版本**：`sources/sfacg-lightnovel-fixed.json` 已就绪，
   但 43 源清单是业主给的只读文件，替换需业主确认。
3. **`chapterName` 私用区字符未逐条核对**：修正后目录 2345 章，标题是否仍带字形噪声未逐条查。

## 额外产物登记（不在白名单，但都是诊断脚本，位于 `out/`）
- `out/m0s3c-run43.sh`、`out/m0s3c-analyze.py`
- `out/logs/m0s3c/*`（47 个日志）
- `sources/rourouwu1-dev005-fixed.json`、`sources/sfacg-lightnovel-fixed.json`（白名单允许）

`out/` 已被 `.gitignore:6:out/` 忽略，不进版本库。

## 硬约束核对
- `android/app/src/main/java/io/legado/app/**`：**零改动**（引擎只读）
- `/tmp/ref/legado-master/**`：未触碰
- 未 `git push`
- oracle 未被覆盖（`versionName=3.26112704debug` 仍在）
