# 43 源逐源台账（M0-S3c · 2026-11-27）

> 串行跑（一次一源、独立 logcat 流），无并发串扰。原始日志 `out/logs/m0s3c/`。
> 判定规则见 `source-distribution-m0.md` 第五节。

| # | 源名 | 站点 | 搜索 | 章节 | 正文字数 | 五桶归类 | 失败阶段/原因 | 原始日志 |
|---|---|---|---|---|---|---|---|---|
| 1 | 第一版主111 | https://www.111bz.cc | 30 | 4 | 45 | **rule-parse failure** | 正文仅 45 字（站点改版/规则过时） | `src-01-111-1419.log` |
| 2 | 第一版主网👿 | http://www.diyibanzhu.buzz/ | 0 | - | - | **site dead** | HTTP 404 | `src-02-a175.log` |
| 3 | 🎈牛站小说「PO文」 | http://m.niuzhanxs.com | 0 | - | - | **site dead** | Cloudflare 挑战 | `src-03-PO-3d8f.log` |
| 4 | ♜第一小说② #破冰 | https://www.diyitxt.com/#♤pb | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-04-82c3.log` |
| 5 | 🚬 落宅小说 | https://m.lazhaiwu.com | 442 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-05-6e97.log` |
| 6 | 🚬 po18⁷ | https://po18wen.vip | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-06-po18-b813.log` |
| 7 | 🚬 烈火中文网② | https://m.liehuozw.com | 168 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-07-4e0c.log` |
| 8 | 🔞 肉书屋 | https://m.roushuwu.com | 360 | 44 | 2205 | **READABLE** | 四阶段全通，正文合格 | `src-08-de97.log` |
| 9 | 🚬 新御书屋 | https://m.yy228.com | 443 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-09-3d6e.log` |
| 10 | 🔞 逆鳞 | https://fu44.pw | 20 | 1 | 35249 | **rule-parse failure** | 站点插字 更新 | `src-10-f3be.log` |
| 11 | 🚬 新御宅屋 | https://mm.xyuzhaiwu.xyz | 400 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-11-c963.log` |
| 12 | 🔞📖龙腾小说城 | https://m.longtengxiaoshuo.org | 181 | 94 | 822 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-12-7ba1.log` |
| 13 | 🔞 永远的神小说 🪜 | http://www.yydsxs.com/ | 30 | 12 | 1434 | **rule-parse failure** | 导航噪声 下一页,本章尚未 | `src-13-107e.log` |
| 14 | 第一版主⑦ | http://m.diyibanzhu.buzz | 0 | - | - | **site dead** | HTTP 404 | `src-14-491e.log` |
| 15 | 🔞 白马楼小说④ | https://www.baimalou123.com/ | 0 | - | - | **site dead** | 站点侧 SQL 超时 | `src-15-cd68.log` |
| 16 | 🚬 肉书屋 | https://m.roushuwu7.com | 442 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-16-39c0.log` |
| 17 | 🚬 第一版主i12 | http://i.12bz.net | 64 | 4 | 2191 | **READABLE** | 四阶段全通，正文合格 | `src-17-i12-1e24.log` |
| 18 | 🚬 御书屋 | http://m.yushuwu.asia | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-18-d0ee.log` |
| 19 | 🔞 老王看书 | https://lwkk.xyz | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-19-90ce.log` |
| 20 | 🚬 烟锁重楼 | https://www.eyushuwu.com | 31 | 20 | 802 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-20-4db0.log` |
| 21 | wechat.idejian.com[apiw] | https://wechat.idejian.com/ | 20 | - | - | **site dead** | 站点侧 SQL 超时 | `src-21-wechat-idejian-com-fc44.log` |
| 22 | 🔞 靠谱小说 🪜 | http://www.kptxt.com/ | 56 | 1141 | 4596 | **rule-parse failure** | 站点插字 （本章完）,本章完 | `src-22-0b35.log` |
| 23 | 肉肉屋① | https://m.rourouwu10.com/ | 582 | 44 | 2205 | **READABLE** | 四阶段全通，正文合格 | `src-23-fbed.log` |
| 24 | 🚬 搜小说 | https://wap.sou78.com | 445 | 94 | 822 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-24-5c02.log` |
| 25 | 🔞 免费小说 | https://m.b483.com/ | 0 | - | - | **site dead** | 站点侧 SQL 超时 | `src-25-4b70.log` |
| 26 | 源社区出品-色友小说 | https://seyouxiaoshuo.com/ | 10 | - | - | **rule-parse failure** | 目录阶段失败（tocUrl/ruleToc） | `src-26-f202.log` |
| 27 | 御书屋 | https://m.po18xs.com | 444 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-27-067e.log` |
| 28 | 18爱丽丝书屋 | https://www.alicesw.com/ | 1 | - | - | **rule-parse failure** | 目录阶段失败（tocUrl/ruleToc） | `src-28-18-ceb8.log` |
| 29 | PO18文学 | https://wap.po18bl.com/ | 20 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-29-PO18-d146.log` |
| 30 | 成人小说网 | https://crxs.me | 5 | 5 | 1605 | **site dead** | 站点侧 SQL 超时 | `src-30-e0e2.log` |
| 31 | 新御书屋🔞 | https://m.xyushuwu.one/#防 | 20 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-31-3668.log` |
| 32 | ⭕️PO18site | https://www.po18site.com | 30 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-32-PO18site-04c3.log` |
| 33 | 🔞三叠书阁-繁 | https://www.noveltri.com | 36 | - | - | **site dead** | Cloudflare 挑战 | `src-33-a5a4.log` |
| 34 | 18小说 | https://m.18xsorg.com | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-34-18-2d94.log` |
| 35 | 🙈十八书库 | https://www.18shuku.com | 100 | 94 | 825 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-35-db3c.log` |
| 36 | po18gw | https://www.po18gw.com | 1 | - | - | **rule-parse failure** | 目录阶段失败（tocUrl/ruleToc） | `src-36-po18gw-b367.log` |
| 37 | 🔞18文学 | https://wap.po18.in | 343 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-37-18-d22e.log` |
| 38 | 🔞爱丽丝书屋 | https://www.alicesw.tw | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-38-0007.log` |
| 39 | 🍏 18小说网 | https://www.kyankanshu.com | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-39-18-a48b.log` |
| 40 | 🔞色趣阁 | http://www.sequge.com | 3 | 20 | 3432 | **site dead** | HTTP 404 | `src-40-8661.log` |
| 41 | PO18_御宅屋 | https://www.po18xs.com/ | 0 | - | - | **site dead** | 搜索返回 0 条 | `src-41-PO18-d530.log` |
| 42 | BB成人小说 | https://bbxxxx.com | 10 | 7 | 1988 | **READABLE** | 四阶段全通，正文合格 | `src-42-BB-a703.log` |
| 43 | PO18全书 | https://m.po18sf.com/ | 20 | 94 | 824 | **rule-parse failure** | 首章实为「简介页」非正文 | `src-43-PO18-92b7.log` |

---

## 统计

- **READABLE**: 4 条
- **needs webView**: 0 条
- **needs Packages.***: 0 条
- **rule-parse failure**: 22 条
- **site dead**: 17 条

合计 **43** 条。

> ⚠️ 只测了一个关键词「修真」，43 条是业主精选的 R18 源，**不是随机样本**。
> 任何「通过率」的说法都只在「这 43 条 + 关键词修真」这个固定组合下成立。