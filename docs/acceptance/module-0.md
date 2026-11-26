# 模块 0 验收报告 · v0.8.2（versionCode 16）

- 日期：2026-11-27
- 分支：`module-0.2`（基于 v0.8.1 `99df5ad`）
- 设备：模拟器 `reader_test`（AVD, Android 16, 2.625x 密度），release 包 `dist/YueduReader-0.8.2-release.apk`
- 返工依据：独立验收对 v0.8.1 提出的 5 个问题（全部用多页章节复现）

## 一、总览

| 项 | 结果 |
|---|---|
| 单元测试 `clean testDebugUnitTest --rerun-tasks` | **484 通过 / 0 失败 / 12 跳过**（联网用例，需开关） |
| `assembleRelease` | BUILD SUCCESSFUL，Kotlin **0 警告** |
| `NavigationSmokeTest`（connectedDebugAndroidTest） | **3/3 通过** |
| 真机实测 logcat `FATAL EXCEPTION` / `E AndroidRuntime` | **0 行** |
| 全仓 `TODO|FIXME|NotImplemented` | 0 处 |
| 字符串字面量路由 `navigate("` / `push("` | 0 处 |

## 二、逐项结果

| # | 需求 | 实现位置 | 验证方式 | 结果 |
|---|---|---|---|---|
| 1 | 滚动模式页边距生效 | `feature/reader/.../ReadScreen.kt` 滚动 Column `.padding(horizontal = cfg.pagePadding.dp)` | 真机：页边距 40 时正文 bounds 左缘 **105px**（=40dp）；v0.8.1 同条件为 63px（写死 24dp） | ✅ `img/v082/01-scroll-padding.png` |
| 2a | 翻页模式音量键页内翻页 | `ReaderSystemHooks.kt` `PagerBridge.pageCount` + `step()`；`ReadScreen.kt` 音量键 handler（key 补 `pageMode`、`toc.size`） | 单测 `PagedReaderLogicTest`（37 页）；真机 12 页章节：音量下 ×3 → `1/12→2/12→3/12→4/12`，音量上 → `3/12` | ✅ `img/v082/02-paged-volume-key.png` |
| 2b | 末页继续按 → 下一章 | 同上 `Step.NextChapter` | 真机：`12/12` 再按 → `第2章 1/14` | ✅ |
| 2c | 快速连按（0.5s 间隔）不丢键 | — | 真机 0.5s 间隔连按 9 次，有 1 次未生效（停在 12/12，再按一次才切章） | ⚠️ 正常节奏无问题，极快连按偶尔吞一次；未修 |
| 3a | `UrlOption.webView` 分发到 WebView | `SourceSession.execute()`；`UrlOption.webJs` | `SourceWiringTest`：webView=true 时 WebViewFetcher 被调用 1 次、本地 HTTP 服务 0 次命中、webJs 透传 | ✅ |
| 3b | `jsLib` 预执行 | `JsRuntime(jsLib=)` + `SourceSession.newJsRuntime()`（会话内 4 处统一） | 单测：有 jsLib 时 `dec('abc')`=`cba`，无 jsLib 时同脚本报错返回 null | ✅（远程 `{"名":"url"}` 形式不下载，跳过） |
| 3c | `enabledCookieJar` | `HttpFetcher.SourceCookieJar` + `fetch(useCookieJar=)`；`SourceSession.cookieFor` | 单测：未启用时第二次请求无 cookie，启用后自动带 `sid=abc`；`cookie.getCookie` 可读 | ✅（内存存储，进程重启不保留） |
| 3d | `@js` 形态 `replaceRegex` | `ContentProcessor.process(jsExecutor=)` | 单测：`@js:result.replace(...)` 删除广告行，正文保留 | ✅ |
| 3e | **附带修复**：JS 全局 `result` / `src` / `baseUrl` | `JsRuntime.runInScope` 注入 | 3d 的单测就是因此暴露（以前只能 `java.get` 读，书源常见写法会 ReferenceError） | ✅ |
| 4a | 翻页测量 = 绘制 | `formatBodyMapped()` 先排版再分页，渲染直接切片；原文 ↔ 排版下标映射 | 单测：映射单调、往返一致、段距空行计入 | ✅ |
| 4b | 覆盖 / 仿真动画与平移不同 | `ReadScreen.kt` `Modifier.pageTurnLayer()`（graphicsLayer） | 代码 + 编译；**未做逐帧视觉比对** | ⚠️ 已实现，视觉效果需你上手确认；「仿真」是 3D 翻转，不是 Legado 的贝塞尔卷页 |
| 5a | Pixiv 小说卡片点击进阅读器 | `PixivScreen.kt` `NovelList(onOpenNovel)`；删除无人订阅的 `requestOpenNovel` 信号 | 真机：点小说 → 进入宿主阅读器（82 页） | ✅ `img/v082/03-pixiv-novel-open.png` |
| 5b | 搜索结果长按加入书架 | `SearchScreen.kt` `HitRow` `combinedClickable(onLongClick)` | 真机：长按「[排球] 地球OL摆烂同盟」→ 书架「收藏 1」，历史仍单独计 2 | ✅ `img/v082/04-longpress-shelf.png` |

## 三、防线

- `app/src/test/.../RouteRegistrationTest.kt`：`Routes` 每个常量必须有 `composable(Routes.X)`；禁止字面量路由。
  写好后立刻抓到 `Routes.HISTORY` 从未注册（全仓也无人使用）→ 已删除。
- `app/src/androidTest/.../NavigationSmokeTest.kt`：底栏 4 个 Tab、书架的书源 / MOD / 设置 / 搜索卡片（断言是切 Tab 不是推页）、Pixiv「免登录」→ 设置。

## 四、书源基线（只记录，本模块不修）

`R18书源-精选43条.json` → 导入去重后 **34 个有效源**（这就是此前「34 / 43」两种说法的来源）。

| 结论 | 数量 |
|---|---|
| READABLE（四段全通） | **11** |
| NO_CONTENT（选择器取不到） | 13 |
| CONNECT_FAILED（404/405/超时/TLS，多为站点已失效） | 9 |
| NEEDS_LOGIN（403） | 1 |

**基线通过率 11/34 = 32%**。逐源明细：`docs/acceptance/source-ledger-v082.txt`。
复现：`./gradlew :core:rule:testDebugUnitTest --tests '*SourceLedgerTest*online*' -DsourceLedger.online=true -DsourceLedger.file=<json> -DsourceLedger.out=<txt>`

## 五、遗留（如实）

1. ⚠️ 2c 极快连按音量键偶尔吞一次。
2. ⚠️ 4b 覆盖 / 仿真动画未做视觉验收。
3. ⚠️ 从 Pixiv 打开小说时落在第 2 页而非第 1 页，疑似沿用了上一本书的锚点，待查。
4. 书源 NO_CONTENT 13 个属于规则兼容问题，留给模块 4 台账逐个修。
5. `java.startBrowser`、远程 jsLib 未实现（与 v0.8.1 一致）。
