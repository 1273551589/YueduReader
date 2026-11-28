# M0-S8 证据 — 健康检查 + 43 源台账

- 执行时间：2026-11-29 01:21–02:00（Asia/Shanghai）
- Baseline sha：`7f7edd7`
- **C1 / C2 / C4 / C5 / C6 达成；C3（后台巡检 R-CHK-3）未做，见末节**

---

## C1 — 触发检查且结果落库 → **PASS**

书源页 → 长按 → 全选（44 条）→ 点「校验」。
通知栏出现前台服务；服务跑约 **90 秒**后结束。

**结果（设备的 `book_source_check_states` 表，main + `-wal` 合并读出）**：
```
PASSED  | 24
FAILED  | 20
```
**44 条全部跑完**，没有 `NEEDS_CHECK` 残留。

### ★ 第一版完全没跑起来（自己发现并修）

第一版用 `System.currentTimeMillis()` 当 `sessionId`。现象：
```
CheckSourceService onCreate
CheckSourceService onStartCommand ... checkSourceSessionId=1795886990548
CheckSourceService onDestroy      ← 立刻销毁
```
44 条源**一条都没检查**，DB 里 44 行仍是 `NEEDS_CHECK`。

**根因**（`service/CheckSourceService.kt:164` + `model/Debug.kt:182`）：
```kotlin
if (!Debug.markCheckServiceStarted(sessionId)) { stopSelf(startId); return }
// markCheckServiceStarted 内部：if (!isChecking || activeCheckSessionId != sessionId) return false
```
`activeCheckSessionId` **只能**由 `Debug.tryStartCheckSession()`（`Debug.kt:168`）生成。
自己造的 ID 永远不会等于它 → 服务直接自杀。

**修法**：
```kotlin
val sessionId = Debug.tryStartCheckSession() ?: return   // 先注册会话
CheckSource.start(context, parts, sessionId)
```

## C2 — 五桶台账 → **PASS（44 行齐全）**

`docs/parity/steps/M0-S8-ledger.md`：44 行，每行有桶归属 + 失败阶段 + 引擎 detail。

**结果**：**可读 24 · 规则解析失败 20**（无 WebView / 无 Packages / 无站点不可达 / 无未校验）

### 桶的口径写在文件开头
`SourceBuckets.of(status, detail)` —— 引擎只给 4 个状态，5 桶靠 detail 文本判。

### ★ 第一版把「搜索失效」判错了（自己发现并修）

第一版映射只认 `rule` / `解析` / `为空` / `选择器`。而引擎的真实 detail 是：
```
搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效
发现失效
搜索目录失效, 发现目录失效
```
**这些全都被归到了 `SITE_DEAD`（站点不可达）** —— 正是 M0-S3c 记录过的误判类型。

**为什么这算错**：「站返回了 HTML，但 `ruleSearch` 没匹配到」是**规则要修**；
「站连不上」是**站要换**。两种处置完全不同。若台账把 20 条规则问题报成站点全挂，
用户会以为要换书源，实际只需改规则。

**修法**：加 `搜索失效` / `发现失效` / `目录失效` 三个中文关键词 → 规则解析失败。

### ★ 判定顺序也是坑（单测抓出）

修映射后加单测，`networkFailureIsSiteDead` **红了**：
「**DNS 解析失败**」里含「解析」两个字，若先判规则就会被错杀。
→ 把**站点侧判定提到规则判定之前**。这是我在 KDoc 里写过风险、但实现时真踩了。

### 与 M0-S3c 离线结论的差异（已在台账里解释）
| | M0-S3c（离线脚本） | M0-S8（设备实测） |
|---|---|---|
| 可读 | 9 | **24** |
| 规则解析失败 | 0 | **20** |
| 站点不可达 | 20 | **0** |

以**设备实测为准**（用户看到的是 App 的行为）。离线脚本的 `http404`/`noise` 假阳性
是 M0-S3c 自己记录过的。M0-S3c 的历史数字不覆盖。

## C4 — 失败原因可读（R-CHK-2）→ **PASS**

引擎的 `detail` 已经「点名具体阶段」：
```
po18gw            搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效
18爱丽丝书屋      搜索目录失效, 发现目录失效 | ...
wechat.idejian    搜索目录失效, 网站失效 | No results for path: $['body']['bookInfo']
```
不是「未知错误」这种糊话。M0-S6b 的书源行已经渲染 `detail`，用户能直接看到。

## C5 — 引擎零回归 → **PASS**
```
VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)
git status --short android/app/src/main/java/io/legado/app/  → 空
```

## C6 — 构建与测试 → **PASS（含真变异）**
```
tests=2204 failures=0 errors=0      （2188 + 本步新增 16）
我的代码零警告
```
变异：把 `detail.contains("搜索失效")` 改成 `false`（= 我第一版的错）
→ **4 个测试 FAILED** → 已还原。

## C3 — 后台巡检（R-CHK-3）→ **未做**

规格要求：阅读中暂停 / 拉取章节时暂停 / TTL 6h / 低并发静默采样。
**本步没做**，只做了「用户主动点校验」。

原因：本步预算花在「让校验真的跑起来」上了（两次根因排查：
sessionId 注册 + 桶映射顺序）。**如实登记，不做假**。

## 未达成清单
1. **C3 后台巡检**：没做（见上）
2. **R-CHK-4**（连续 N 次失败后建议禁用）：P1，没做
3. **R-SRC-10 oracle diff**：没做（要求「一个关键词在编译版模板与这里的返回一致」，
   需要同时驱动两个 APK 对比，本步范围外）
