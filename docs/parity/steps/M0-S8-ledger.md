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

### 与 M0-S3c 离线结论的差异（必须解释）

| | M0-S3c（离线，`/tmp/ref` 上跑） | M0-S8（设备实测） |
|---|---|---|
| 可读 | 9 | **24** |
| 规则解析失败 | 0 | **20** |
| 站点不可达 | 20 | **0** |

**差异原因（推测，未逐条验证）**：
1. M0-S3c 是**命令行脚本**在 `/tmp/ref` 目录里跑，网络出口与 App 不同；
2. 设备有 App 自己的 UA / Referer / Cookie 设置，比裸 HTTP 更容易过；
3. 反过来，设备上「搜索失效」的 20 条在离线脚本里被算成了「站点不可达」
   —— 那正是 M0-S3c 记录过的 **5 类假阳性**之一（`http404`/`noise`/`inject`）。

**结论**：以**设备实测**为准（用户实际看到的是 App 的行为）。
离线脚本的 9/0/0/20/14 保留在 M0-S3c 证据里作历史记录，不覆盖。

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
