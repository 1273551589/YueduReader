# oracle 对账 — M0-S3c（C4 105 章同书 / C6 43 源五桶）

- 执行时间：2026-11-27 14:10–14:35（Asia/Shanghai）
- oracle：`com.legado.app.debug` **3.26112704debug**（设备上原有安装，本轮**未覆盖、未重装**）
- 我方：`com.ayanami.reader.debug` **3.26112705debug**
- 设备：`emulator-5554`，android-36 / arm64-v8a
- 两侧执行方式：同一套 `adb` 动作 + 同一个 `BookSourceDebugActivity`（`--es key <bookSourceUrl>`），
  串行、逐源独立 logcat 流。分类器 `out/c6-bucket.py` 对两侧**同一份代码**执行。
- 关键词：`修真`（43 源全部）

---

## 结论

| 维度 | 结果 |
|---|---|
| **C4 章节对账** | **105 / 105，零差异**（标题 + URL 全量逐条相等，md5 各自相同） |
| **C6 五桶归类** | **43 / 43 完全一致，零差异**（4 / 0 / 0 / 22 / 17 两侧相同） |
| **C6 正文 md5** | 两侧都有正文的 24 源中 **23 源逐字节相同**；唯一不同是 #27，已定位为**站点侧返回了另一本书的 HTML** |
| **我方退化** | **未发现**。43 源没有一处在 oracle 能读而我方读不出，或反之 |

---

## C4 — 《修真》105 章同书对账

oracle 侧通过 UI 建书（搜「修真」→ 第 1 条 → 加书架 → Read → 打开目录），随后 `run-as` 直取 DB。

| 对比项 | oracle | 我方 | 一致 |
|---|---|---|---|
| 章节总数 | **105** | **105** | ✅ |
| 首章 | `楔子` | `楔子` | ✅ |
| 末章 | `大结局章它的名字叫洪荒` | `大结局章它的名字叫洪荒` | ✅ |
| 书名 / 作者 / 来源 | 修真 / 千幻冰云 / 肉肉屋① | 修真 / 千幻冰云 / 肉肉屋① | ✅ |
| `totalChapterNum` | 105 | 105 | ✅ |
| 标题 md5 | `5b8ef969…` | `5b8ef969…` | ✅ |
| 章节 URL md5 | `9aa69b96…` | `9aa69b96…` | ✅ |

```bash
diff <(sqlite3 oracle2.db "select title from chapters order by rowid") \
     <(sqlite3 mine.db    "select title from chapters order by rowid")   # → 无输出
diff <(sqlite3 oracle2.db "select url   from chapters order by rowid") \
     <(sqlite3 mine.db    "select url   from chapters order by rowid")   # → 无输出
```

随机抽 10 章（seed=20261127）全部相同，明细见 `docs/parity/steps/M0-S3c-evidence.md` C4 节。

---

## C6 — 43 源五桶对比

### 一、分布对比

| 桶 | 我方 | oracle | 差异 |
|---|---|---|---|
| `READABLE` | **4** | **4** | 0 |
| `needs webView` | **0** | **0** | 0 |
| `needs Packages.*` | **0** | **0** | 0 |
| `rule-parse failure` | **22** | **22** | 0 |
| `site dead` | **17** | **17** | 0 |
| **合计** | **43** | **43** | **0** |

### 二、逐源对比（零差异）

> `S/章/字` = 搜索结果数 / 目录章节数 / 正文字数。
> 依据规则 `rN` 指 `docs/parity/source-distribution-m0.md` §五 的 10 条判定规则序号。

| # | 源名 | 站点 | 我方归类 | oracle 归类 | 一致? | 我方 S/章/字 | oracle S/章/字 | 依据规则 |
|---|---|---|---|---|---|---|---|---|
| 1 | 第一版主111 | `www.111bz.cc` | rule-parse failure | rule-parse failure | ✅ | 30/4/45 | 30/4/45 | r6 正文仅 45 字 |
| 2 | 第一版主网👿 | `www.diyibanzhu.buzz` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r1 HTTP 404 |
| 3 | 🎈牛站小说「PO文」 | `m.niuzhanxs.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r1 Cloudflare 挑战 |
| 4 | ♜第一小说② #破冰 | `www.diyitxt.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 5 | 🚬 落宅小说 | `m.lazhaiwu.com` | rule-parse failure | rule-parse failure | ✅ | 442/94/824 | 442/94/824 | r7 首章实为简介页 |
| 6 | 🚬 po18⁷ | `po18wen.vip` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 7 | 🚬 烈火中文网② | `m.liehuozw.com` | rule-parse failure | rule-parse failure | ✅ | 168/94/824 | 168/94/824 | r7 首章实为简介页 |
| 8 | 🔞 肉书屋 | `m.roushuwu.com` | **READABLE** | **READABLE** | ✅ | 360/44/2205 | 360/44/2205 | r10 正文 2205 字 |
| 9 | 🚬 新御书屋 | `m.yy228.com` | rule-parse failure | rule-parse failure | ✅ | 443/94/824 | 443/94/824 | r7 首章实为简介页 |
| 10 | 🔞 逆鳞 | `fu44.pw` | rule-parse failure | rule-parse failure | ✅ | 20/1/35249 | 20/1/35249 | r9 站点插字: 更新 |
| 11 | 🚬 新御宅屋 | `mm.xyuzhaiwu.xyz` | rule-parse failure | rule-parse failure | ✅ | 400/94/824 | —/94/824 | r7 首章实为简介页 |
| 12 | 🔞📖龙腾小说城 | `m.longtengxiaoshuo.org` | rule-parse failure | rule-parse failure | ✅ | 181/94/822 | 181/94/822 | r7 首章实为简介页 |
| 13 | 🔞 永远的神小说 🪜 | `www.yydsxs.com` | rule-parse failure | rule-parse failure | ✅ | 30/12/1434 | 30/12/1434 | r8 导航噪声 |
| 14 | 第一版主⑦ | `m.diyibanzhu.buzz` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r1 HTTP 404 |
| 15 | 🔞 白马楼小说④ | `www.baimalou123.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r1 站点侧 SQL/超时 |
| 16 | 🚬 肉书屋 | `m.roushuwu7.com` | rule-parse failure | rule-parse failure | ✅ | 442/94/824 | 442/94/824 | r7 首章实为简介页 |
| 17 | 🚬 第一版主i12 | `i.12bz.net` | **READABLE** | **READABLE** | ✅ | 64/4/2191 | 64/4/2191 | r10 正文 2191 字 |
| 18 | 🚬 御书屋 | `m.yushuwu.asia` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 19 | 🔞 老王看书 | `lwkk.xyz` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 20 | 🚬 烟锁重楼 | `www.eyushuwu.com` | rule-parse failure | rule-parse failure | ✅ | 31/20/802 | 1/—/— | 见下 §三-2 |
| 21 | wechat.idejian.com | `wechat.idejian.com` | site dead | site dead | ✅ | 20/—/— | 0/—/— | 见下 §三-3 |
| 22 | 🔞 靠谱小说 🪜 | `www.kptxt.com` | rule-parse failure | rule-parse failure | ✅ | 56/1141/4596 | 56/1141/4596 | r7 首章实为简介页 |
| 23 | 肉肉屋① | `m.rourouwu10.com` | **READABLE** | **READABLE** | ✅ | 582/44/2205 | 582/44/2205 | r10 正文 2205 字 |
| 24 | 🚬 搜小说 | `wap.sou78.com` | rule-parse failure | rule-parse failure | ✅ | 445/94/822 | 445/94/822 | r7 首章实为简介页 |
| 25 | 🔞 免费小说 | `m.b483.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | 见下 §三-4 |
| 26 | 源社区出品-色友小说 | `seyouxiaoshuo.com` | rule-parse failure | rule-parse failure | ✅ | 10/—/— | 10/—/— | r5 阶段未全通 |
| 27 | 御书屋 | `m.po18xs.com` | rule-parse failure | rule-parse failure | ✅ | 444/94/824 | 444/18/3460 | 见下 §三-1 |
| 28 | 18爱丽丝书屋 | `www.alicesw.com` | rule-parse failure | rule-parse failure | ✅ | 1/—/— | 1/—/— | r5 阶段未全通 |
| 29 | PO18文学 | `wap.po18bl.com` | rule-parse failure | rule-parse failure | ✅ | 20/94/824 | 20/94/824 | r7 首章实为简介页 |
| 30 | 成人小说网 | `crxs.me` | site dead | site dead | ✅ | 5/5/1605 | 5/5/1605 | r1 站点侧 SQL/超时 |
| 31 | 新御书屋🔞 | `m.xyushuwu.one` | rule-parse failure | rule-parse failure | ✅ | 20/94/824 | 20/94/824 | r7 首章实为简介页 |
| 32 | ⭕️PO18site | `www.po18site.com` | rule-parse failure | rule-parse failure | ✅ | 30/94/824 | 30/94/824 | r7 首章实为简介页 |
| 33 | 🔞三叠书阁-繁 | `www.noveltri.com` | site dead | site dead | ✅ | 36/—/— | 36/—/— | r1 Cloudflare 挑战 |
| 34 | 18小说 | `m.18xsorg.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 35 | 🙈十八书库 | `www.18shuku.com` | rule-parse failure | rule-parse failure | ✅ | 100/94/825 | 100/94/825 | r7 首章实为简介页 |
| 36 | po18gw | `www.po18gw.com` | rule-parse failure | rule-parse failure | ✅ | 1/—/— | 1/—/— | r5 阶段未全通 |
| 37 | 🔞18文学 | `wap.po18.in` | rule-parse failure | rule-parse failure | ✅ | 343/94/824 | 343/94/824 | r7 首章实为简介页 |
| 38 | 🔞爱丽丝书屋 | `www.alicesw.tw` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 39 | 🍏 18小说网 | `www.kyankanshu.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 40 | 🔞色趣阁 | `www.sequge.com` | site dead | site dead | ✅ | 3/20/3432 | 3/20/3432 | r1 HTTP 404 |
| 41 | PO18_御宅屋 | `www.po18xs.com` | site dead | site dead | ✅ | 0/—/— | 0/—/— | r4 搜索 0 条 |
| 42 | BB成人小说 | `bbxxxx.com` | **READABLE** | **READABLE** | ✅ | 10/7/1988 | 10/7/1988 | r10 正文 1988 字 |
| 43 | PO18全书 | `m.po18sf.com` | rule-parse failure | rule-parse failure | ✅ | 20/94/824 | 20/94/824 | r7 首章实为简介页 |

**逐源差异数：0 / 43。**

### 三、四个计数项的差异（**归类全部一致**，只解释数字差）

| 统计口径 | 结果 |
|---|---|
| 两侧都有搜索数的源 | 42 → **40 相同**，2 不同（#20、#21） |
| 两侧都有目录数的源 | 24 → **23 相同**，1 不同（#27） |
| 两侧都有正文的源 | 24 → **23 md5 逐字节相同**，1 不同（#27） |
| 四项（搜索/目录/字数/md5）全同的源 | **39 / 43** |

四个有数字差的源，逐条定性：

#### 1. #27 御书屋 `m.po18xs.com` — **站点侧返回了另一本书的 HTML**

同一 URL 两次请求，服务端给了**两本不同的书**：

| | 请求 URL | 返回书名 `<h3>` | 作者 | 「章节目录」链接 | 目录页数 | 章节 | 正文字数 |
|---|---|---|---|---|---|---|---|
| 我方 07:28 | `/book/154176/` | 三十五岁，穿进修真界 | 趴在墙头看桃花 | `/154/154176/` | 5 | 94 | 824 |
| oracle 14:24 | `/book/154176/` | **战栗** | **声声夫人** | **`/11/11856/`** | 2 | **18** | **3460** |

原始日志取证：
```
src-27-067e.log:      <a href="https://m.po18xs.com/154/154176/">章节目录</a>
orc-src-27-067e.log:  <a href="https://m.po18xs.com/11/11856/">章节目录</a>
```
该源规则 `ruleBookInfo.tocUrl = "text.章节目录@href"`（按可见文字「章节目录」定位）。
**两侧都正确地按规则取到了页面上「章节目录」的实际 href** —— 是页面内容本身不同。

→ **站点侧（CDN / 缓存 / 分库）漂移，不是引擎差异。** 两侧归类同为 `rule-parse failure`。
（仅桶内理由串不同：我方命中 r7「首章实为简介页」，oracle 命中 r8「导航噪声」，
因为拿到的两本书首章内容本就不同。）

#### 2. #20 🚬 烟锁重楼 `www.eyushuwu.com` — **站点搜索索引在两次跑之间变了**

| 运行 | 时间 | `◇书籍总数` |
|---|---|---|
| 我方 | 07:25:46 | **31** |
| oracle 首轮 | 14:21:44 | **1** |
| oracle 耐心重跑 | 14:30:58 | **1**（复现，非偶发） |

同一 `searchUrl` + 同一 POST body `searchkey=修真`，服务端返回的结果集从 31 条变成 1 条，
且 oracle 侧 9 分钟内两次独立重跑都稳定拿到 1 条 → **站点侧数据变化**，非我方退化。
两侧归类同为 `rule-parse failure`（oracle 停在详情页后 SI..）。

#### 3. #21 wechat.idejian.com — **站点 API 从 20 条变成 0 条**

| 运行 | 时间 | `◇书籍总数` |
|---|---|---|
| 我方 | 07:26:23 | **20** |
| oracle 首轮 | 14:22:16 | **0** |
| oracle 耐心重跑 | 14:32:11 | **0**（`︽未获取到书籍`） |

同一 API `https://wechat.idejian.com/api/wechat/search/do?keyword=修真&page=1`。
我方那次拿到 20 条但后续 `allcatalog/?bookId=` 为空（SQL 超时标记）→ 判 r1；
oracle 直接 0 条 → 判 r4。**桶同为 `site dead`**，只是触发的是两条不同的规则，
根因都是「站点后端不稳」。

#### 4. #25 🔞 免费小说 `m.b483.com` — 同桶不同规则，**无数据差异**

两侧 `◇书籍总数` 都是 0，桶都是 `site dead`。仅因日志中「超时」字样出现与否，
我方命中 r1、oracle 命中 r4。**属于分类器的规则先后顺序问题，不是行为差异。**

#### 附：#11 🚬 新御宅屋 — 仅缺一行日志，**行为完全一致**

| | 搜索数 | 目录 | 正文 | 正文 md5 |
|---|---|---|---|---|
| 我方 | 400 | 94 | 824 | `c4c44f00…` |
| oracle | **日志该行缺失** | 94 | 824 | `c4c44f00…` |

oracle 日志里 `◇书籍总数` 这一行没有落盘（同批 9.4k 行高密度输出时 logcat 丢了一行），
但 `︽搜索页解析完成` 在、目录 94 章在、正文 824 字且 **md5 与我方逐字节相同**。
→ **纯采样/日志丢失，行为一致**，两侧归类与理由串均相同。

---

## 四、五桶分布结论一字未变

```
READABLE 4 / needs webView 0 / needs Packages.* 0 / rule-parse failure 22 / site dead 17
```

oracle 上跑出来的分布与 `docs/parity/source-distribution-m0.md` **完全相同**。
这同时反向验证了该文档的分类口径可复现：`out/c6-bucket.py` 用我方原始抽取重算，
精确复现 4/0/0/22/17，再用**同一函数**算 oracle，得到同一组数字。

---

## 五、疑似阶段 / 疑似代码 / 状态（C8 口径）

| 场景 | oracle 结果 | 我方结果 | 差异 | 疑似阶段 | 疑似代码 | 状态 |
|---|---|---|---|---|---|---|
| 《修真》105 章 | 105 章，标题+URL 全同 | 105 章 | 0 | — | — | 一致 |
| 43 源五桶归类 | 4/0/0/22/17 | 4/0/0/22/17 | 0 | — | — | 一致 |
| #27 目录/正文 | 18 章 / 3460 字 | 94 章 / 824 字 | 有 | 站点返回内容不同 | 非代码；`m.po18xs.com` `/book/154176/` | 站点侧漂移，非退化 |
| #20 搜索数 | 1 本 | 31 本 | 有 | 站点搜索索引 | 非代码；`www.eyushuwu.com/modules/article/search.php` | 站点侧变化，非退化 |
| #21 搜索数 | 0 本 | 20 本 | 有 | 站点 API | 非代码；`wechat.idejian.com/api/wechat/search/do` | 站点侧变化，非退化 |
| #11 搜索数 | 日志缺行 | 400 本 | 有（仅日志） | 日志采样 | 非代码 | 行为一致 |
| #25 规则号 | r4 | r1 | 无（同桶） | 分类器规序 | `out/c6-bucket.py` | 同桶，无行为差 |

**没有任何一行可以归因到 `android/app/src/main/java/io/legado/app/**`。**

---

## 六、复算命令

```bash
# 43 源串行跑 oracle（首轮）
./out/c6-run43-oracle.sh 1 43

# 首轮被判 STALL（站点慢，日志被截断）的 7 条，用更长耐心重跑
CAP_SEC=300 STALL_SEC=60 TAGPREFIX=orc2- ./out/c6-retry.sh 5 20 21 26 28 33 36

# 分类 + 对比（自动优先用 orc2- 重跑日志）
cd out && python3 c6-analyze.py
```

原始日志：`out/logs/m0s3c/orc-src-*.log`（43 份首轮）、`out/logs/m0s3c/orc2-src-*.log`（7 份耐心重跑）。
截图：`out/c6-shots/orc-src-*.png`。
结构化抽取：`/tmp/c6-oracle-analysis.json`（oracle）、`/tmp/m0s3c-analysis.json`（我方）。

## 七、必须说清

1. **零差异 ≠ 43 条都能读。** 五桶里 `READABLE` 只有 4 条 —— orale 与我家**一样读不出另外 39 条**。
   本对账证明的是「两边行为相同」，不是「源没问题」。
2. **不许外推成通过率。** 43 条是业主精选的 R18 源、单一关键词「修真」，不构成抽样样本。
3. **站点侧 3 处变化（#20/#21/#27）是实测到的环境漂移**，不是推断。
   若要判「我方退化」，需要的是「同一时刻、同一响应，两边产出不同」——本轮没有出现这种情形。
