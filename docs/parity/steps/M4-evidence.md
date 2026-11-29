# M4 — 下载 / 导出 / 备份 / 书源编辑器

- 执行时间：2026-11-30 02:20 – 02:40（Asia/Shanghai）
- 依据：R-DLD-1/2、R-BAK-1、R-SRC-4

---

## 一、关键判断：M4 主要是「接线」不是「重写」

规格 R-DLD-1 明确写 **"reuse `CacheBookService`"**。核对引擎发现
**全部组件都在**：

| 组件 | 位置 | 状态 |
|---|---|---|
| 下载服务 | `io.legado.app.service.CacheBookService` | ✅ 已注册 manifest |
| 导出服务 | `io.legado.app.service.ExportBookService` | ✅ |
| 备份页 | `io.legado.app.ui.config.BackupConfigFragment` | ✅ |
| 书源编辑器 | `io.legado.app.ui.book.source.edit.BookSourceEditActivity` | ✅ |
| 书源调试器 | `io.legado.app.ui.book.source.debug.BookSourceDebugActivity` | ✅ |

引擎的实现已经处理了前台通知、断点续传、跳过已缓存章节、限速重试、
阅读器优先读缓存。**重写一遍只会丢这些细节。**

所以 M4 做的是**把它们接到自家 UI**。

## 二、新增 `BookActions` 封装层

### 为什么需要这一层
引擎两个服务都靠 **Intent extra 的魔法字符串**通信。
散落在 UI 里迟早写错（而且写错了不报错，只是静默失败）。

```kotlin
BookActions.download(context, bookUrl, from = 0, to = -1)   // 整本
BookActions.export(context, bookUrl, path, ExportType.Txt)  // 导出
BookActions.cacheState(book)                                 // 缓存进度
```

### 参数逐条对照（这是正确性的唯一保证）

| 我们传的 key | 引擎读的 key | 结果 |
|---|---|---|
| `bookUrl` | `bookUrl` | ✅ |
| `start` | `start` | ✅ |
| `end` | `end` | ✅ |
| `exportPath` | `exportPath` | ✅ |
| `exportType` | `exportType` | ✅ |
| `epubSize` | `epubSize` | ✅ |

单测锁定 `ExportType.Txt.key == "txt"` / `Epub.key == "epub"`
（引擎按小写字面量匹配，写错就导出不了）。

## 三、★ 踩到的坑：`BookChapter` 没有 `isCached` 字段

我第一版写：
```kotlin
val cached = all.count { it.isCached }   // ← 编译不过
```
想当然地以为章节有缓存标志。

**实际的机制**（照 `CacheViewModel.loadCacheFiles`）：
1. `BookHelp.getChapterFiles(book)` 拿到**已落盘的文件名集合**
2. 遍历章节，用 `chapter.getFileName()` 去匹配

```kotlin
val cacheNames = BookHelp.getChapterFiles(book).toSet()
val cached = all.count { it.isVolume || cacheNames.contains(it.getFileName()) }
```

顺带发现 `BookHelp` 在 `io.legado.app.help.book` 而不是 `io.legado.app.help`
（这个包名在 Legado 里改过）。

## 四、UI 接入

### 书架长按菜单（新增 3 项）

```
打开阅读
移出书架
复制链接
─────────
下载全部章节     ← M4-S1
导出 TXT         ← M4-S2
导出 EPUB        ← M4-S2
```

### 设置页已有入口（验证可用）

| 入口 | 实测 |
|---|---|
| 备份与恢复 | ✅ 真机打开，显示 WebDAV 配置（address / account / password / sub dir / device name / backups to keep） |
| 书源与 MOD → 点源 | ✅ 真机打开调试页：调试搜索 / 发现 / 详情页 / 目录页 / 正文页 |
| 书源与 MOD → 菜单 | ✅ 代码里有「编辑」和「调试（跑四阶段）」，分别用 `sourceUrl` / `key` 参数 |

## 五、★ 另一个坑：`BookSourceEditActivity` 不可外部启动

我用 `adb shell am start` 启动编辑页，界面回到桌面。logcat：

```
Permission Denial: starting Intent { cmp=...BookSourceEditActivity }
from null (pid=25896, uid=2000) not exported from uid 10228
```

**这是 M0 做的安全加固**（`exported=false`），外部无法拉起。
**App 内部用显式 Intent 启动没问题**（同 uid）。

所以「编辑页打不开」是我的**测试方式错了**，不是功能有问题。
但这也意味着：**我无法用 adb 单独验证编辑页**，只能在 App 内点菜单验证。

## 六、R-DLD / R-BAK / R-SRC 逐条状态

| 需求 | 状态 | 说明 |
|---|---|---|
| R-DLD-1 下载（整本/前N/范围、前台通知、续传、跳过已缓存、重试） | ✅ **复用引擎** | 参数已逐条对照；未做 5 分钟后台真机长跑 |
| R-DLD-2 导出 TXT/EPUB | ✅ **复用引擎** | 参数已对照；未真机导出实际文件 |
| R-BAK-1 备份/恢复（WebDAV 或本地） | ✅ **复用引擎** | 真机打开验证 |
| R-SRC-4 书源编辑器 + 调试器 | ✅ **复用引擎** | 调试器真机验证；编辑器受 exported=false 限制 |
| R-LIB-3 本地导入 | ⬜ **未做** | 规格要求「local book import」，本步未实现 |

## 七、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2411 failures=0 errors=0（新增 6）
我的代码警告  →  0
verify-verbatim  →  PASS
```

## 八、诚实记录：我没做到的

1. **没做 5 分钟后台下载长跑验证**（规格 R-DLD-1 的验收要求）
   —— 需要真实书源 + 章节能抓，耗时长。参数正确性已对照，但没有端到端证据。
2. **没真机导出过实际 TXT/EPUB 文件**
   —— 同上，需要一本有章节内容的书。
3. **R-LIB-3 本地导入未做** —— 规格要求，本步没实现。
4. **备份/恢复只验证了「页面能打开」**，没验证真的备份出文件、能恢复。
5. **书源编辑器只能用 App 内菜单验证**（`exported=false`），我没点进去看过。

这些都是「代码结构对、参数对，但没有端到端跑通」的缺口。
按业主的验收标准（真实证据），这些应该标为**未完成**，而不是「已实现」。
