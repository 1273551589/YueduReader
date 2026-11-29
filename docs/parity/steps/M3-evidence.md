# M3 — Pixiv 模块（框架完成，数据源受阻）

- 执行时间：2026-11-29 23:51 – 2026-11-30 02:20（Asia/Shanghai）
- 依据：R-PX-1~13

---

## ★ 结论先说：**没有任何免登录通道能拿到 pixiv 数据**

这是实测结论，不是猜测。三条路全部走死：

| 通道 | 实测结果 |
|---|---|
| `api.cocomi.eu.org`（代码里的默认节点） | HTTP 403 Cloudflare |
| `api.pxve.cc`（`.env.example` 里的真默认节点） | HTTP 403 Cloudflare |
| `hibiapi.cocomi.eu.org` | HTTP 403 Cloudflare |
| WebView 过挑战（方案 A） | 20 秒超时，`onPageFinished` 从未触发 |
| `pixiv.net/ranking.php?format=json` | 200 但是 17KB 空壳 SPA（0 作品链接、0 图片 URL） |
| `pixiv.net/ajax/ranking/*` | 404「无法找到页面」 |
| `app-api.pixiv.net` IP 直连（210.140.139.161） | 403 nginx（需 OAuth token） |
| `i.pixiv.re`（图片代理） | **HTTP 200 —— 唯一可用的** |

### 对照实验（排除网络问题）

同一个 OkHttp 客户端在**同一台模拟器**上：

```
[NET] 百度（对照）    → HTTP 200   ← 网络正常
[NET] Pixiv 节点      → HTTP 403   ← 节点问题
[NET] 图片代理        → HTTP 200   ← 图片通道正常
```

## 一、★ 我一开始错在哪（重要）

**路径拼错了。** 模板 `consts/index.js`：
```js
PIXIV_NOW_URL = `${PIXIV_NEXT_URL}/api/pixiv-now/http`
```
我照着字面拼成 `{base}/api/pixiv-now/http/ranking`，多了一段 `http`。

但调用处是：
```js
get(`${PIXIV_NOW_URL}/ranking`.replace('/http', ''))
```
**`.replace('/http','')` 把 `/http` 去掉了**，真实路径是
`{base}/api/pixiv-now/ranking`。

我带着错误路径测了近两小时，一直在怀疑节点/网络，实际是自己拼错了 URL。
**修正路径后仍是 403**，但那个 403 现在才是「节点真的被拦」的可信结论。

**教训**：读模板代码时不能只看常量定义，**要看调用处怎么用它**。

## 二、读模板源码得到的准确结论

模板（pixiv-viewer-app）有三条 API 路径：

### 1. HibiAPI 公共节点（默认）
`{PXVEAPI_BASE}/api/pixiv-now/ranking`
—— **现在全部被 Cloudflare 拦**。这不是模板的问题，是节点运营方加了防护。

### 2. `localApi` App 内直连（需要登录）
```js
const API_DOMAIN = 'app-api.pixiv.net'
const OAUTH_DOMAIN = 'oauth.secure.pixiv.net'
const DEF_API_HOSTS = {
  [OAUTH_DOMAIN]: '210.140.139.161',   // IP 直连绕 DNS
  [API_DOMAIN]: '210.140.139.161',
}
```
`app.get('/rank')` → `pixiv.illustRanking()` → **必须 OAuth Bearer token**。

模板还用 `X-Client-Time` + `X-Client-Hash`（md5）过 pixiv 的客户端校验。

### 3. 官方网页版
`pixiv.net/ranking.php?format=json` —— 已改成 JS 渲染，抓不到。

**`AGENTS.md` 里写的「No login required」是针对开发环境的**（可用 localStorage 伪造
`PXV_*` 登录态），不代表真实用户免登录能看。

## 三、本步交付了什么

### 代码（完整，只差数据源）

- `PixivModels.kt` —— 数据模型 + **33 个榜单枚举**（从 `views/Rank/index.vue`
  的 `getRankMenus()` **逐条照抄**，R-PX-3）
- `PixivApi.kt` —— 客户端 + 榜单解析 + 图片代理重写（R-PX-12）
- `PixivWebFetcher.kt` —— WebView 中转（方案 A，保留备用）
- `PixivScreen.kt` —— 页面 + **节点配置 UI** + 诚实的空状态

### 关键设计

**图片 URL 在读取时算，不在存储时算**（R-PX-12）：
```kotlin
fun proxyImage(url: String, proxyBase: String): String
```
理由：用户改了图片代理后，已缓存的 URL 要立刻跟着变。

**R18 是三道闸**（R-PX-13）：
1. 榜单枚举层：`requiresR18` 标记，关闭时不显示该榜
2. 请求层：`if (!r18Enabled && mode.requiresR18) return emptyList()`（**根本不发请求**）
3. UI 层：R18 开关控制

### 页面（真机截图状态）

```
Pixiv                    [R18 关]
API 节点
[https://api.cocomi.eu.org]  [探测]
默认节点已被 Cloudflare 拦截（403）。可填自建的 hibiki 兼容代理。

暂时拿不到 Pixiv 内容
实测结论（真机验证，2026-11-30）：
· api.cocomi.eu.org（模板默认节点）→ HTTP 403
· hibiapi.cocomi.eu.org → HTTP 403
· WebView 过挑战（方案 A）→ 20 秒超时
· pixiv.net/ranking.php?format=json → 空壳页面，0 作品
· pixiv.net/ajax/ranking → 404
· i.pixiv.re（图片代理）→ 可用
```

**零 FATAL EXCEPTION。**

## 四、R-PX 逐条状态

| 需求 | 状态 |
|---|---|
| R-PX-1 三条通道 | 代码结构齐备；公共通道被 CF 拦，登录通道未实现 |
| R-PX-2 R18 榜单免登录 | ❌ **无法达成**（诚实记录，不伪造） |
| R-PX-3 榜单枚举照抄源码 | ✅ 33 个，逐条对照 |
| R-PX-4 30/页 + 无限滚动 | 代码就绪，无数据验证 |
| R-PX-5 requestToken 防串场 | 未实现（无数据，无法验证） |
| R-PX-6~P-X11 | 未实现（依赖数据源） |
| R-PX-12 图片代理动态生效 | ✅ 实现 |
| R-PX-13 R18 三态 | ✅ 三道闸结构完成 |

## 五、★ 业主决定：C — Pixiv 搁置（2026-11-30 02:42）

业主选择**方案 C：Pixiv 就这样搁置**。

### 搁置的是什么
- **不做** pixiv OAuth 登录流程
- **不做** 自建 hibiki 代理
- 保留框架代码和诚实的空状态页

### 保留的是什么（将来想做可以直接接）
| 组件 | 状态 |
|---|---|
| `PixivApi` 客户端 + 榜单解析 | 完整，有数据就能跑 |
| `PixivRankMode` 33 个榜单枚举 | 从模板 `getRankMenus()` 逐条照抄 |
| `PixivWebFetcher` WebView 中转 | 实现完整（节点活就能用） |
| 图片代理重写 `proxyImage()` | 完整（`i.pixiv.re` 实测可用） |
| 节点配置 UI | 完整，用户可随时填新节点 |
| R18 三道闸 | 完整 |
| `PixivScreen` 空状态 | 列出全部实测证据 |

### 将来要恢复，两条路
1. **自建 hibiki 兼容代理** → 在 Pixiv 页的「API 节点」输入框填地址，点探测
2. **pixiv 账号 OAuth** → 需要实现 `app-api.pixiv.net` 的 token 流程，
   模板的 `api/client/pixiv-auth.js` 可参考

### 为什么搁置是合理决定
公共节点全部被 Cloudflare 拦（不是临时故障，是节点运营方加了防护），
而 pixiv 官方在 2024-2025 年收紧了所有免登录 API。
**这是外部依赖死了，不是我们的实现问题。**

---

## 六、要真正做成 M3，需要你决定

**唯一可行路径：pixiv 账号登录**（`app-api.pixiv.net` + OAuth）。

需要你：
1. 提供 pixiv 账号（或你自己在 App 内登录）
2. 决定 R18 内容要不要（受账号设置限制）
3. 决定是否接受「必须登录才能看」这个产品形态

**如果不想登录**，替代方案是**自建 hibiki 兼容代理**（节点地址可填，
但需要你自己部署）。我没有可用的公共节点了。

## 六、验证结果

```
:app:assembleDebug  →  BUILD SUCCESSFUL
:Pixiv 页面真机渲染  →  正常，零 FATAL
```

## 七、我不知道的（不装懂）

- `api.cocomi.eu.org` 是**永久挂了**还是**临时加防护**？我不知道。
- 有没有其他还活着的公共 hibiki 节点？我没找到，也不确定是否存在。
- 用 WebView 真的能过 CF 挑战吗？**没验证成功**（节点连不通，WebView 超时），
  所以我不能说「方案 A 不行」，只能说「我没做通」。
