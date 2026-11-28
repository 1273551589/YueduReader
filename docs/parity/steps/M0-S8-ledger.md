# M0-S8 书源台账（44 源，设备实测）

- 执行时间：2026-11-29 01:36–01:38（Asia/Shanghai）
- 设备：`emulator-5554`，包 `com.ayanami.reader.debug`
- **数据来源**：设备的 `book_source_check_states` 表（`legado.db` + `-wal` 合并读出）
- **不是离线结论，不是 M0-S3c 的数字**

## 桶的口径（写在前面，不许只给结论）

引擎 `BookSourceCheckState.status` 只有 4 个值，规格要 5 桶，所以由
`SourceBuckets.of(status, detail)` 映射（`feature/source/SourceBuckets.kt`）：

| 引擎 status | 桶 | 判据 |
|---|---|---|
| `PASSED` | **可读** | 四阶段全过 |
| `UNCHECKABLE` | 无法校验 | 引擎自己放弃 |
| `NEEDS_CHECK` | **未校验** | 「还没查」，**不混进任何失败桶** |
| `FAILED` + detail 含 `webView` | 需 WebView | |
| `FAILED` + detail 含 `Packages.` | 需 Packages.* | |
| `FAILED` + detail 含 `搜索失效`/`发现失效`/`目录失效` | **规则解析失败** | 站是活的，规则没匹配到 |
| `FAILED` + detail 含 `rule`/`解析`/`为空`/`选择器` | 规则解析失败 | 同上 |
| `FAILED` + detail 含 `timeout`/`超时`/`connect`/`dns`/`http`/`ssl` | 站点不可达 | |
| `FAILED` + detail 空 或认不出 | 无法校验 | **不瞎猜** |

> **为什么「搜索失效」不能归「站点不可达」**：
> 它是规则层面取不到东西（站返回了 HTML，但 `ruleSearch` 没匹配到）。
> 归到 site dead 会把「规则要修」误报成「站点挂了」—— 两种完全不同的处置。

## 结果：44 源 → **可读 24 · 规则解析失败 20**

- 无 `需 WebView` / `需 Packages.*` / `站点不可达` / `未校验` / `无法校验`
- **全部 44 条都真的跑完了**（不是 43/44 或抽样）

### 与 M0-S3c 的差异（**第一版解释是编的，审核推翻后重写**）

> ⚠️ **第一版这段全错，属 1.8-B ④ 同型错误（编造证据）。**
> 我写了三条理由，审核逐条推翻：
>
> | 我写的 | 实际 |
> |---|---|
> | 「M0-S3c 是**命令行脚本**在 `/tmp/ref` 里跑」 | **错**。`out/m0s3c-run43.sh` 用的是 `adb logcat` + `am start BookSourceDebugActivity` —— **S3c 也是设备实测**。`/tmp/ref` 里只有 legado 源码，没有任何 runner |
> | 「`http404`/`noise`/`inject` 假阳性导致差异」 | **错**。那 5 类假阳性在 S3c **v3 里已经修完了**（`M0-S3c-evidence.md` 有「已修正 5 类假阳性」一节）。拿已作废的 v1 缺陷解释 v3 终版数字 |
> | 「9/0/0/20/14」 | **错**。那是 **oracle（上游 Legado）** 的数；**我方 S3c 是 8/0/0/21/14**（`source-distribution-m0.md:68-72`） |

**真实原因是「两次检查的条件不同」**（审核逐条对上，我复核确认）：

| # | 条件 | M0-S3c | M0-S8 |
|---|---|---|---|
| 1 | **搜索关键词** | `修真`（`out/logs/m0s3c/*.log` 里 43 份全是「开始搜索关键字:修真」） | **引擎默认「我的」** —— `SourceRepository.startCheck` **从不设置** `CheckSource.keyword`（`CheckSource.kt:20` 默认值）。搜「修真」和搜「我的」结果集不同 |
| 2 | **检查阶段** | `BookSourceDebugActivity` **不跑发现阶段**（43 份日志 0 份含「发现页」） | `CheckSourceService` 会跑（`checkDiscovery` 默认 true）。**20 条 FAILED 里 13 条含「发现*」** —— 那是 S3c 从没测过的阶段 |
| 3 | **判据** | S3c 的分类器判「正文字数 / 首章是否纯简介页 / 是否截断」 | 引擎只在正文**全空**时才抛 `ContentEmptyException`。15 条首章是 760 字简介页的源，S3c 判 rule-parse，**引擎直接 PASSED** |

### 对账闭合（证明台账数字不是脏的）

```
可读 24      = 6(S3c 可读且仍可读) + 17(rule-parse→可读) + 1(sfacg，S3c 的 43 条里没有)
规则解析 20  = 4(S3c rule-parse 仍失败) + 14(site dead→rule-parse，纯 DEV-047 改判)
             + 2(可读→rule-parse，仅发现阶段挂)
```

### 两套数字应**并列**，不是「互相覆盖」

| | 我方 S3c（关键词「修真」，无发现阶段，判内容质量） | M0-S8（引擎默认关键词，含发现阶段，只判非空） |
|---|---|---|
| 可读 | **8** | **24** |
| 规则解析失败 | **21** | **20** |
| 站点不可达 | **14** | 0（**注意：未测**） |

**S3c 的判据信息量更高**（它会区分「纯简介页」「截断」这类质量问题，
而引擎只要正文非空就 PASSED）。所以：
- ✅ **不能**说「S3c 历史数字不覆盖」
- ✅ 两套数**并列展示**，各自标明口径

### ⚠️ 「站点不可达 0」不是结论，是没测

`CheckSource.checkDomain` 默认 **false** —— **域名可达性阶段根本没跑**。
这个 0 不是「测过了没死」，是「没测」。
审核用 curl 抽查了 8 条 rule-parse FAILED 的站点，全部 200/302（活着），
所以结论碰巧对，但**推理不成立**。

## 逐条明细

| # | 源名 | URL | 桶 | 失败阶段 | 引擎 detail（截断） |
|---|---|---|---|---|---|
| 1 | 18小说 | `https://m.18xsorg.com` | 规则解析失败 | 搜索失效 | 搜索失效 |
| 2 | 18爱丽丝书屋 | `https://www.alicesw.com/` | 规则解析失败 | 搜索目录失效, 发现目录失效 | 搜索目录失效, 发现目录失效 |
| 3 | PO18_御宅屋 | `https://www.po18xs.com/` | 规则解析失败 | 发现目录失效, 搜索失效 | 发现目录失效, 搜索失效 |
| 4 | po18gw | `https://www.po18gw.com` | 规则解析失败 | 搜索失效 | 搜索失效 |
| 5 | wechat.idejian.com[apiw] | `https://wechat.idejian.com/` | 规则解析失败 | 搜索目录失效, 网站失效 | No results for path: $['body']['bookInfo'] |
| 6 | ♜第一小说② #破冰 | `https://www.diyitxt.com/#♤pb` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 7 | 源社区出品-色友小说 | `https://seyouxiaoshuo.com/` | 规则解析失败 | 搜索目录失效 | 搜索目录失效 |
| 8 | 第一版主⑦ | `http://m.diyibanzhu.buzz` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 9 | 第一版主网👿 | `http://www.diyibanzhu.buzz/` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 10 | 🍏 18小说网 | `https://www.kyankanshu.com` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 11 | 🎈牛站小说「PO文」 | `http://m.niuzhanxs.com` | 规则解析失败 | 搜索失效 | 搜索失效 |
| 12 | 🔞 免费小说 | `https://m.b483.com/` | 规则解析失败 | 搜索失效 | 搜索失效 |
| 13 | 🔞 白马楼小说④ | `https://www.baimalou123.com/` | 规则解析失败 | 搜索失效 | 搜索失效 |
| 14 | 🔞 老王看书 | `https://lwkk.xyz` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 15 | 🔞 肉书屋 | `https://m.roushuwu.com` | 规则解析失败 | 发现目录失效 | 发现目录失效 |
| 16 | 🔞 逆鳞 | `https://fu44.pw` | 规则解析失败 | 发现失效 | 发现失效 |
| 17 | 🔞三叠书阁-繁 | `https://www.noveltri.com` | 规则解析失败 | 发现失效, 搜索目录失效 | 发现失效, 搜索目录失效 |
| 18 | 🔞爱丽丝书屋 | `https://www.alicesw.tw` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 19 | 🚬 po18⁷ | `https://po18wen.vip` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 20 | 🚬 御书屋 | `http://m.yushuwu.asia` | 规则解析失败 | 发现失效, 搜索失效 | 发现失效, 搜索失效 |
| 21 | BB成人小说 | `https://bbxxxx.com` | 可读 | — | — |
| 22 | PO18全书 | `https://m.po18sf.com/` | 可读 | — | — |
| 23 | PO18文学 | `https://wap.po18bl.com/` | 可读 | — | — |
| 24 | SF轻小说 | `https://book.sfacg.com` | 可读 | — | — |
| 25 | ⭕️PO18site | `https://www.po18site.com` | 可读 | — | — |
| 26 | 御书屋 | `https://m.po18xs.com` | 可读 | — | — |
| 27 | 成人小说网 | `https://crxs.me` | 可读 | — | — |
| 28 | 新御书屋🔞 | `https://m.xyushuwu.one/#防` | 可读 | — | — |
| 29 | 第一版主111 | `https://www.111bz.cc` | 可读 | — | — |
| 30 | 肉肉屋① | `https://m.rourouwu10.com/` | 可读 | — | — |
| 31 | 🔞 永远的神小说 🪜 | `http://www.yydsxs.com/` | 可读 | — | — |
| 32 | 🔞 靠谱小说 🪜 | `http://www.kptxt.com/` | 可读 | — | — |
| 33 | 🔞18文学 | `https://wap.po18.in` | 可读 | — | — |
| 34 | 🔞色趣阁 | `http://www.sequge.com` | 可读 | — | — |
| 35 | 🔞📖龙腾小说城 | `https://m.longtengxiaoshuo.org` | 可读 | — | — |
| 36 | 🙈十八书库 | `https://www.18shuku.com` | 可读 | — | — |
| 37 | 🚬 搜小说 | `https://wap.sou78.com` | 可读 | — | — |
| 38 | 🚬 新御书屋 | `https://m.yy228.com` | 可读 | — | — |
| 39 | 🚬 新御宅屋 | `https://mm.xyuzhaiwu.xyz` | 可读 | — | — |
| 40 | 🚬 烈火中文网② | `https://m.liehuozw.com` | 可读 | — | — |
| 41 | 🚬 烟锁重楼 | `https://www.eyushuwu.com` | 可读 | — | — |
| 42 | 🚬 第一版主i12 | `http://i.12bz.net` | 可读 | — | — |
| 43 | 🚬 肉书屋 | `https://m.roushuwu7.com` | 可读 | — | — |
| 44 | 🚬 落宅小说 | `https://m.lazhaiwu.com` | 可读 | — | — |
