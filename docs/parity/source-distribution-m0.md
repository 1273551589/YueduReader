# 43 源五桶分布（M0-S3c · 2026-11-27 · v4 终版）

> **版本说明**：本文件已从 v1 修正到 v4。v1（首版）有五类系统性误判，由
> `reviewer-m0s3c-2026-11-27-b` 指出并经 Director 逐条核实修正：
> ① `sql_timeout` 用裸 `SQL|timeout` 扫全文 → 命中 JS 的 `setTimeout(`；
> ② `http404` 用文本 `404 Not Found` → 命中页面内联 JS 的 `document.title`；
> ③ 规则 1 优先级最高，把「四阶段全通、正文干净」的源打成 site dead；
> ④ `inject_hits`/`noise` 无重复度门槛，正文偶发一个词就判失败；
> ⑤ 两侧共用同一个有缺陷的分类器 →「零差异」是同构假阳性互相抵消，属自证。
>
> 数据来源：43 条源**串行**跑完 `search → bookInfo → toc → content`，
> 原始日志 `out/logs/m0s3c/src-*.log`（我方 43 份）/ `orc-src-*.log`（oracle 43 份）。
> 分类器：**`out/c6-bucket-v3.py`**（逐条实现本文件第六节的 10 条规则，含规则 7 截断判定）。
> 复算：`python3 out/c6-bucket-v3.py`

## 一、五桶分布（我方）

| 桶 | 数量 | 占比 |
|---|---|---|
| `READABLE` | **8** | 18.6% |
| `needs webView` | **0** | 0% |
| `needs Packages.*` | **0** | 0% |
| `rule-parse failure` | **21** | 48.8% |
| `site dead` | **14** | 32.6% |
| **合计** | **43** | 100% |

## 二、READABLE（8 条）

判定四条件：① 四阶段全通 ② 正文 >50 字 ③ 不是**纯**简介页 ④ 无段落级插字（≥50% 行首）⑤ 未被站点截断

| # | 源名 | 站点 | 搜索 | 章节 | 正文字数 | 类型 |
|---|---|---|---|---|---|---|
| 8 | 🔞 肉书屋 | `m.roushuwu.com` | 360 | 44 | 2205 | 纯正文 |
| 10 | 🔞 逆鳞 | `fu44.pw` | 20 | 1 | 35249 | 纯正文（作者前言里「更新」1 次，非段落级插字） |
| 17 | 🚬 第一版主i12 | `i.12bz.net` | 64 | 4 | 2191 | 纯正文 |
| 22 | 🔞 靠谱小说 🪜 | `www.kptxt.com` | 56 | 1141 | 4596 | 简介(2段)+正文(104段)，正文可读 |
| 23 | 肉肉屋① | `m.rourouwu10.com` | 582 | 44 | 2205 | 纯正文 |
| 30 | 成人小说网 | `crxs.me` | 5 | 5 | 1605 | 纯正文（v1 误判为 site dead，因为日志里有 `setTimeout(`） |
| 40 | 🔞色趣阁 | `www.sequge.com` | 3 | 20 | 3432 | 纯正文（v1 误判为 site dead，因为页面 JS 里有 `document.title="404 Not Found"`） |
| 42 | BB成人小说 | `bbxxxx.com` | 10 | 7 | 1988 | 纯正文 |

> **8 与 23 的正文 md5 相同（`6c5d40c9…`）** —— 两者是同一套模板的镜像站，搜「修真」都命中《嫁神》第一章。
> 两源是**串行**跑的、日志独立，不是串扰。

## 三、rule-parse failure（21 条）

| 原因 | 数量 | 定性 |
|---|---|---|
| **首章为纯简介页（无正文）** | **15** | **不是引擎缺陷**。同一套模板站的 TOC 第一项被做成作品简介入口（14 条都是 20 段、字数 802–825）。引擎按目录第一条读，读到简介是**正确行为**。 |
| 目录阶段失败 | 4 | `tocUrl`/`ruleToc` 问题（色友小说 / 18爱丽丝 / po18gw / wechat.idejian） |
| 正文仅 45 字 | 1 | 111bz：站点把正文搬到 `m.111bz.cc` 的 `id="nr"`，源规则仍写 `id.content` |
| 正文被站点截断 | 1 | #13 yyds：`本章尚未读完,请点击下一页继续阅读---->>>`，分页未取全 |

### 3.1 纯简介页的 15 条清单
`#5 落宅 / #7 烈火中文网② / #9 新御书屋 / #11 新御宅屋 / #12 龙腾小说城 / #16 肉书屋 /
#20 烟锁重楼 / #24 搜小说 / #27 御书屋 / #29 PO18文学 / #31 新御书屋🔞 / #32 PO18site /
#35 十八书库 / #37 18文学 / #43 PO18全书`

**为什么这不 warrant 改引擎**：这些源的 TOC 第一条就是「简介」条目，是**站点结构**。
用户点第二条即可读正文。要改的是**源规则的目录过滤**（跳过简介项），不是引擎。
→ **需业主裁决**这条要不要算进 READABLE（若算，READABLE 会从 8 涨到 23）。

## 四、site dead（14 条）

| 类型 | 数量 | 清单 |
|---|---|---|
| 搜索返回 0 条 | **10** | #2 第一版主网 / #4 第一小说② / #6 po18⁷ / #14 第一版主⑦ / #15 白马楼④ / #18 御书屋 / #19 老王看书 / #34 18小说 / #38 爱丽丝 / #39 18小说网 / #41 PO18_御宅屋 |
| Cloudflare 挑战 | 2 | #3 牛站小说 / #33 三叠书阁-繁 |
| 站点侧 SQL 错误 | 1 | #25 免费小说（`maximum statement execution time exceeded`，**真 SQL 报错，不是 setTimeout**） |
| 其他 | 1 | — |

> v1 把 #30、#40 判成 site dead 是**错的**：#30 命中的是 JS `setTimeout(function()`，
> #40 命中的是页面内联 JS `document.title = "404 Not Found"`。两源四阶段全通、正文干净，
> 已改判 READABLE。#21 我方也从 site dead 改为 rule-parse（目录阶段失败）。

## 五、侧对比（我方 vs oracle，同一套 v4 规则）

| 桶 | 我方 | oracle | 差 |
|---|---|---|---|
| `READABLE` | **8** | **9** | −1 |
| `needs webView` | 0 | 0 | 0 |
| `needs Packages.*` | 0 | 0 | 0 |
| `rule-parse failure` | 21 | 18 | +3 |
| `site dead` | 14 | 16 | −2 |

### 逐源差异：3 条，全部可解释

| # | 源 | 我方 | oracle | 真相 |
|---|---|---|---|---|
| 5 | 落宅小说 | rule-parse（纯简介页，760 字） | site dead（日志丢 `◇书籍总数` 行） | **正文完全相同**（760 字、同样「《三十五岁…》作者：…简介:」开头）→ 判定口径一致，差异是 **logcat 丢行** |
| 11 | 新御宅屋 | rule-parse（纯简介页，760 字） | site dead（日志丢 `◇书籍总数` 行） | 同上，**正文完全相同** |
| 27 | 御书屋 | rule-parse（纯简介页，760 字） | READABLE（3281 字另一本书） | **站点侧返回了不同的书**：我方 `/book/154176/` 页面指向 `/154/154176/`（《三十五岁》94 章），oracle 同一 URL 指向 `/11/11856/`（另一本 18 章）。两侧都正确执行了 `tocUrl="text.章节目录@href"` |

**结论：#5/#11 是采样丢行（正文内容逐字相同），#27 是站点/CDN 分片。
没有一条能归因到 `io/legado/app/**`。**

> ⚠️ v1 曾写「43/43 零差异」——那是**自证**：两侧共用同一个有缺陷的分类器，
> 假阳性互相抵消。真实是 **40/43 一致 + 3 条可解释差异**。

## 六、判定规则（最终口径，可复核）

```
【前置】四阶段 = search / info / toc / content
【规则 1】仅在「阶段未完成」时生效（v1 错在让它无条件优先）：
   1a. Cloudflare 专有串（cf-browser-verification / Just a moment... / cf_chl_） → site dead
   1b. HTTP 层错误：必须命中 `≡获取失败` 或带 HTTP 上下文的态码；
       **排除**出现在 document./window./<script/function(/if(/var = 附近的行 → site dead
   1c. SQL 错误：只认 `mysqli_query` / `SQLSTATE` / `maximum statement execution time` /
       `Query execution was interrupted` / `MySQL server has gone away`；
       **排除** setTimeout / clearTimeout → site dead
   1d. !search_ok 且 book_total ∈ {0, 空} → site dead
【规则 2-5】阶段失败（search→info→toc→content）→ rule-parse failure
【规则 6】content_chars ≤ 50 → rule-parse failure
【规则 7】正文被站点截断（`本章尚未读完`/`请点击下一页`/`---->>>`）→ rule-parse failure
【规则 8】首章为**纯**简介页（开头匹配 `《书名》作者：` 或 `简介:`，且后续无「第N章」正文）
          → rule-parse failure
          （若简介后紧跟 ≥10 段正文 → 视为 mixed，判 READABLE）
【规则 9】段落级插字：某词出现在 ≥50% 的行首 → rule-parse failure
          （单次偶发不算：作者前言里的「更新」、章末的「本章完」都不算）
【规则 10】以上全过 → READABLE
```

## 七、必须说清的四件事

1. **不许把这 43 条的结果外推成「整体通过率」。**
   43 条是业主精选的 R18 源，不是随机样本；只测一个关键词「修真」。

2. **READABLE=8 是「纯简介页不计入」的结果。**
   若把「首章是简介页但第二章可读」视为可接受，会涨到约 23 条。
   **这是产品口径问题，需业主裁决。**

3. **`needs webView` / `needs Packages.*` 都是 0，但这不代表不需要。**
   本轮只测一个关键词，日志里未见 WebView 超时或 `ClassNotFoundException`。

4. **v1 的错误教训（必须记住）**：
   分类器如果只看「日志里出现了某个词」，会把页面内联 JS/HTML 当成引擎行为。
   必须锚定到**协议层**（HTTP 状态码、专有错误串）而不是**文本层**。
   另外，两侧用同一个分类器得出「零差异」是**自证**，必须先独立验证分类器本身。
