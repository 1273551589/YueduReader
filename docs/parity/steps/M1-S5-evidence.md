# M1-S5 — 快照缓存 + sourceGroup + R18 三态

- 执行时间：2026-11-29 22:05–22:25（Asia/Shanghai）
- 依据：R-STR-8（30 分钟快照 + R18 关时不用快照 + 存 sourceGroup）、
  R-CLS-4（R18 关闭时什么都不泄露）、R-PX-13（三态 hidden/blurred/shown）

---

## 一、快照缓存（R-STR-8）

### 三条硬约束都实现了

| 约束 | 实现 | 证据 |
|---|---|---|
| 有效期 30 分钟 | `TTL_MS = 30min`，`isFresh(now)` | 3 个 TTL 单测（刚写/31分/正好30分） |
| **R18 关时绝不用快照做首屏** | 快照里存 `writtenWithR18`，读取时判定 | 4 个隔离单测 + 变异验证 |
| **必须存 `sourceGroup`** | `CachedBook.sourceGroup` 序列化 | 2 个单测 + 变异验证 |

### 为什么「R18 关时不能用快照」

快照是 **R18 打开时**写的，里面**确实含成人数据**。
如果 R18 关着还拿它做首屏，等于把成人内容泄露给关闭状态的用户。

**处理方式**：不是「过滤掉成人书」，而是**整个快照不用**。
理由：没法保证重新判定的结果和写入时一致，**漏判就是泄露**。
宁可慢（重新拉取），不可泄露。

```kotlin
// Codec.decode
if (!r18Enabled && writtenWithR18) return null
```

### 真机快照内容（真实落盘文件）

```
$ adb shell run-as ... cat files/store_snapshot/dc3b09d9.json
writtenWithR18: True
savedAt: 1795962029140
书数: 30
第一本: 畸恋
sourceGroup: '🔞中文R18'      ← R-STR-8 明确要求的字段
```

文件 17.6 KB，只存第 1 页（避免文件过大）。

### 为什么把逻辑抽成 `Codec`

我一开始写了 `@RunWith(RobolectricTestRunner::class)` 的测试 ——
**项目里根本没有 Robolectric 依赖**（这个错我自己犯了）。

引入新测试依赖会增加构建风险。而快照的核心逻辑
（R18 隔离、sourceGroup 持久化、TTL）**全在编解码里**，
文件 IO 只是搬运字节。所以抽成纯函数 `Codec`：

```kotlin
internal object Codec {
    fun encode(...): String
    fun decode(text: String, r18Enabled: Boolean): Snapshot?
}
```

15 个纯 JVM 单测覆盖，不需要任何 Android 环境。

## 二、R18 三态（R-CLS-4 / R-PX-13）

### 为什么是三态而不是两态

规格 R-PX-13 原文：
> Implement R18 as three states — hidden / blurred / shown

两态的问题是：用户有时候**知道有成人书但不想现在看到内容** ——
比如在公共场合。全部隐藏会让他找不到自己加过的书；
全部显示又尴尬。模糊态填这个空。

| 状态 | 列表可见 | 封面 | 简介 | 能点进去 |
|---|---|---|---|---|
| Hidden | ❌ | — | — | — |
| **Blurred** | ✅ 书名/作者 | **「18」标记** | **「成人内容，已模糊（点开可看）」** | ✅ |
| Shown | ✅ | ✅ | ✅ | ✅ |

### 结构保证：唯一入口

```kotlin
companion object {
    fun of(r18Enabled: Boolean, blurredWhenOn: Boolean): R18DisplayMode =
        if (!r18Enabled) Hidden else if (blurredWhenOn) Blurred else Shown
}
```

**R18 关闭时强制 Hidden** —— 不给上层任何「关着但显示」的可能性。
两态实现里常见的 bug 是「关着以为过滤了，但某个分支忘了判断」，
三态 + 唯一入口把这条路封死。

### 真机验证

**R18 打开时**，顶部栏显示：
```
成人内容：完整显示    [模糊]    R18 开
```

**点「模糊」后**：
```
成人内容：模糊显示    [模糊中]   R18 开
```

**书列表实测**（同一本书从完整变模糊）：
```
模糊前：畸 / 全家一起雙修(NPH) / 简介：...
模糊后：18 / 全家一起雙修(NPH) / 成人内容，已模糊（点开可看）
```

**书名仍然可见** —— 这是设计意图：用户要能认出自己加过的书。

### R18 关闭时的隔离

```
成人内容：已隐藏 / R18 关 / 书源 / 0 个源 · 已探测 0
```

**0 个源** —— 62 条源全在 `🔞中文R18` 分组，关闭时整源被过滤，
根本走不到「看书」那一层。这比「过滤成人书」更彻底。

## 三、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2382 failures=0 errors=0（新增 21）
我的代码警告  →  0

变异测试（3 处，全部真红）
- 去掉快照 R18 隔离                → 1 红（破坏 R-CLS-4）
- 不存 sourceGroup                 → 2 红（破坏 R-STR-8）
- R18 关时返回 Blurred 而非 Hidden → 1 红（破坏三态语义）
```

### 截图
- `out/m1s5-r18-bar.png` —— 顶部三态切换栏
- `out/m1s5-blurred.png` —— 模糊态书列表（「18」+ 打码提示）

## 四、文件

新建：
- `feature/store/StoreSnapshotCache.kt` —— 文件缓存 + 纯函数 Codec
- `feature/store/R18DisplayMode.kt` —— 三态枚举 + 唯一入口
- `test/.../StoreSnapshotTest.kt` —— 15 个测试
- `test/.../R18DisplayModeTest.kt` —— 6 个测试

修改：
- `feature/store/StorePrefs.kt` —— 加 `r18Blurred` + `displayMode()`
- `feature/store/SourceBrowseScreen.kt` —— 快照首屏 + 模糊渲染
- `modules/StoreModule.kt` —— 三态切换栏

## 五、遗留（诚实记录）

1. **快照首屏在真机上没被观测到**（只有 1 个分类的快照，且每次进都是新分类）。
   逻辑正确（单测 + 落盘验证），但「秒开」的体感没测出来。
   要验证需要「进同一分类两次」，留给 M1-S6 的整体验收。
2. **快照 LRU 淘汰已补，但没有单测**
   - 实现：`MAX_FILES = 40`，超出后按 `lastModified()` 最旧淘汰
   - **未测原因**：淘汰是纯文件 IO，`Codec` 抽出来的是序列化逻辑，
     淘汰发生在 `write()` 里 —— 纯 JVM 测不了，而项目没有 Robolectric
   - 代码已写，真机未跑到 40 个文件的场景。**如实记录为未验证**
3. **模糊态只对「书名+作者」以外的内容打码**，没有真正的视觉模糊（blur effect）。
   用的是「18」占位 + 文字提示，比像素级模糊更省性能。
   如果业主要真模糊可以换 `Modifier.blur()`（API 31+）。
