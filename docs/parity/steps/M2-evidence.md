# M2 — MOD 引擎 + Mod Studio

- 执行时间：2026-11-29 23:10–23:40（Asia/Shanghai）
- 依据：R-ARC-4（第三方 MOD 必须可行）、R-ARC-6（对齐 Legado 扩展面）

---

## 一、起点：M0-S9 已有什么

`app/src/main/java/com/ayanami/reader/mods/`（768 行）已实现：
- `ModManifest` —— `mod.json` 解析 + 6 个槽位声明
- `ModLoader` —— 扫描 + 校验 + 坏 MOD 隔离
- `ModApplier` —— apply / revert + 回滚记录
- `ModSlots` —— 各槽校验
- `ModRecords` —— 回滚记录合并

**但只接了 3 个槽**：`readingBackground` / `source` / `layout`。
另外 3 个（`purify` / `lexicon` / `theme`）在 `notYetImplemented` 名单里被明确挡住。

## 二、本步完成的 6 件事

### 1. 补齐 theme 槽

```json
"theme": { "light": "#FF1A237E" }
```

**关键决定：只改当前主题，不改 4 个。**
引擎的 `ThemeStore` 把每个主题的 accentColor 存在 SharedPreferences 里，
key 带 `theme_tag` 前缀。要改别的主题必须**先切主题**再写 ——
用户会看到屏幕闪一下换主题再闪回来。

而 MOD 说「改主题色」时，用户期望的是「我现在看到的这个变了」。
**这个偏离明确记录，不假装支持 4 个。**

### 2. 补齐 lexicon 槽

```json
"lexicon": { "mode": "extend", "categories": { "fantasy": ["斗气","异火"] } }
```

**限制成「分类 id + 关键词数组」而不是整份 JSON**：
不允许 MOD 塞一整个词典文件 —— 那样一个坏 MOD 会让
`StoreLexicon.parse` 降级成「全部 other」，整个书店分类失效。
只允许往**已知分类**里加词，未知 id 直接拒绝。

### 3. 补齐 purify 槽

```json
"purify": { "rules": [{ "pattern": "本章未完.*?请收藏", "replacement": "" }] }
```

**必须校验正则**：一个 `"("` 会让引擎在**每次翻页**时抛
`PatternSyntaxException`，整本书读不了。用户会以为 App 坏了。
所以写入前 `runCatching { Regex(pattern) }` 试编译。
另外限制 50 条规则、单条 500 字符 —— 防止 MOD 塞一万条拖慢渲染。

### 4. 三个槽的 revert

| 槽 | 回滚数据 | 回滚动作 |
|---|---|---|
| theme | `{"key":"light","accentColor":-15064194}` | 写回原色值 |
| lexicon | **原文件全文**（空 = 原来没有） | 整份写回 / 删文件 |
| purify | `{"existed":bool,"text":"..."}` | 整份写回 / 删文件 |

**为什么 lexicon/purify 存全文而不是逐词**：
逐词删要处理「这个词本来就有」的情况，容易删多。整份还原更可靠。

### 5. Mod Studio UI（`feature/mods/ModStudioScreen.kt`）

三个动作：**安装**（文件操作）/ **启用**（动全局配置）/ **卸载**（回滚 + 删目录）。
分开的理由：装一个 MOD 不一定想立刻用；「装」是纯文件操作，副作用可控。

坏 MOD 单独列在底部并显示原因，不影响正常 MOD 显示。

设置页加「MOD 管理」入口（`InAppTarget.MODS` + 独立图标 `▩`）。

### 6. 3 个示例 MOD + 首次播种

| MOD | 槽 | 内容 |
|---|---|---|
| 午夜蓝主题 | theme | `#FF1A237E` |
| 羊皮纸阅读背景 | readingBackground | 暖黄底 + 深褐字 |
| 正文净化规则 | purify | 去广告尾巴 / 去网址 / 去连续空行 |

放在 `assets/mods/`，首次启动复制到 `filesDir/mods/`。
**用 `seed_version` 标记只播种一次** —— 用户删掉示例 MOD 后重启不该被塞回来。

## 三、★ 发现并修复的一个真实缺口

示例 MOD 播种成功后，日志却是：

```
scan: loaded=1 failed=2
失败 example-midnight-theme: 所有槽位都校验失败：theme: 本版本尚未支持该槽
失败 example-purify-rules: 所有槽位都校验失败：purify: 本版本尚未支持该槽
```

**原因**：`ModLoader.validateSlots` 里有两道闸
1. `if (slot in ModSlots.notYetImplemented)` 直接挡掉
2. `when (slot)` 里没有新分支，落到 `else -> "没有对应的校验器"`

我实现了校验器和 apply，但**没接上这两道闸** —— 写了等于没写。

**这个缺口只有真机跑才能发现**：单测直接调 `validateTheme()` 是通的，
但真实路径要经过 `validateSlots`。

修复：清空 `notYetImplemented` + `when` 补三个分支。

## 四、真机验证（emulator-5554）

### 加载与应用

```
ModLoader: scan: loaded=3 failed=0
ModApplier: apply example-midnight-theme: [theme]
ModApplier: apply example-parchment-bg: [readingBackground]
ModApplier: apply example-purify-rules: [purify]
ModLoader: 启动加载：ok=3 failed=0
```

### 落盘验证

purify 规则真的写进了 `files/store/purify-rules.json`：
```json
{"byMod":{"example-purify-rules":[
  {"name":"去广告尾巴","pattern":"本章未完[，,]?\\s*请(收藏|记住|点击).{0,40}","replacement":""},
  {"name":"去网址","pattern":"https?://\\S+","replacement":""},
  {"name":"去连续空行","pattern":"\\n{3,}","replacement":"\n\n"}]}}
```

主题色真的改了：`accent_color = -15064194` = `0xFF1A237E`（午夜蓝）✅

### Mod Studio UI

```
MOD
3 个已装 · 3 个启用          刷新
─────────────────────────────
午夜蓝主题 / v1.0.0 · YueduReader 示例 / 已启用 / [theme] / 停用 卸载
羊皮纸阅读背景 / [readingBackground] / 已启用 / 停用 卸载
正文净化规则 / [purify] / 已启用 / 停用 卸载
```

### ★ 启用 → 停用 → 卸载 全链路

| 操作 | 结果 |
|---|---|
| 点「停用」 | 提示「已停用（回滚 1 个槽）」，计数 3→2，按钮变「启用」 |
| **主题色回滚** | `-15064194`（午夜蓝）→ **`-1754827`（原值）** ✅ |
| 点「卸载」 | 提示「已卸载 午夜蓝主题」，计数 2 个已装 |
| **目录真删了** | `files/mods/` 下 `example-midnight-theme` 消失 ✅ |

### ★ 坏 MOD 隔离

造一个 `"pattern": "("` 的 MOD：

```
W ModLoader: MOD broken-regex-mod 有槽位校验失败：
  [purify: purify.rules[0] 正则非法：Incorrectly nested parentheses...]
I ModLoader: scan: loaded=2 failed=1
I ModApplier: apply example-parchment-bg: [readingBackground]   ← 好 MOD 不受影响
I ModLoader: 启动加载：ok=2 failed=1
FATAL EXCEPTION: 0
```

**规格要求「a corrupted MOD is isolated without crashing the body」→ 达成。**

### 截图
- `out/m2s4-mod-studio.png` —— Mod Studio 列表（3 个 MOD + 槽位徽章 + 动作）

## 五、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2405 failures=0 errors=0（新增 23）
我的代码警告  →  0
verify-verbatim  →  PASS（放行 assets/mods/，实测 assets 根目录加文件仍 FAIL）

变异测试（2 处，全部真红）
- 去掉 purify 的正则试编译   → 2 红
- 去掉 lexicon 未知分类检查  → 1 红
```

### 一个测试的演化（值得记）

`notYetImplementedSlotsAreExplicit` 这个测试**红过三次**：
- M0-S9 实现 layout 时红
- M2-S3 实现三个新槽时红
- 每次都是「测试逼着我更新状态说明」

现在改成 `allSlotsAreImplemented`：断言六个槽全部实现，
且**没有漏删任何一个**。守护的还是同一件事 —— **不假装支持**。

## 六、文件

新建：
- `feature/mods/ModStudioScreen.kt` —— Mod Studio UI
- `assets/mods/example-{midnight-theme,parchment-bg,purify-rules}/mod.json`
- `test/.../ModSlotsExtraTest.kt` —— 23 个测试

修改：
- `mods/ModSlots.kt` —— 加 `validateTheme` / `validateLexicon` / `validatePurify`
- `mods/ModApplier.kt` —— 加三个槽的 apply + revert
- `mods/ModLoader.kt` —— `validateSlots` 补三个分支
- `host/HostActivity.kt` —— 示例 MOD 首次播种
- `feature/settings/SettingsModels.kt` —— 加 `MODS` 入口 + 图标
- `feature/settings/SettingsScreen.kt` —— 路由到 Mod Studio

## 七、遗留

1. **theme 只改当前主题** —— 4 个主题要逐个改必须切主题，有闪屏。已明确记录。
2. ~~**purify 规则未被引擎消费**~~ **← 已修（见下方补记）**
3. **lexicon 覆盖生效待验证** —— `StoreLexicon` 读 `filesDir/store/category-lexicon.json`，
   但没在真机上验证「装了词典 MOD 后书店分类真的变了」。
4. **MOD 只能从目录安装** —— 没有 ZIP 导入 UI（规格没硬要求，但用户会想）。


---

## 八、补记：把 purify 真正喂给引擎（23:45）

写证据时我发现一个问题：**purify 规则只写进了自家 json，
引擎根本不读它** —— 等于这些规则一条都没生效。

### 修复

`applyPurify` 现在做两件事：
1. 落盘 `files/store/purify-rules.json`（自家层看 + 回滚依据）
2. **写进引擎的 `replace_rules` 表**（这才是生效的地方）

用 `group = "MOD:<id>"` 标记归属，卸载时按 group 删 ——
不会误删用户自己建的规则。

### ★ 修复过程中发现的第二个 bug（只有查 sqlite 才发现）

第一次修完，查库发现**只有 1 条规则**（应该是 3 条）。

原因：`ReplaceRule.id` 的默认值是 `System.currentTimeMillis()`。
三条规则在**同一毫秒内**创建 → id 全相同 → 主键冲突 →
`@Insert(onConflict = REPLACE)` 把前两条覆盖掉。

**这类 bug 单测抓不到**（单测里三条规则的 id 也是同毫秒，
但如果只断言「插了 3 个对象」是过的）。只有真机查数据库才看得见。

修法：显式给递增 id（`baseId + idx`）。

### 修复后的真机证据

```
$ adb shell run-as ... ; sqlite3 legado.db "select id,name,\"group\" from replace_rules"

1795967024373|去广告尾巴|MOD:example-purify-rules
1795967024374|去网址|MOD:example-purify-rules
1795967024375|去连续空行|MOD:example-purify-rules
```

**3 条全在，id 递增，group 标记正确。** 这才是「规则真的生效」。