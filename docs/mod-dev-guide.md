# MOD 开发指南

> 适用版本：`com.ayanami.reader` M0-S9

## 什么是 MOD

MOD 是一个**纯声明式的 JSON 包**，用来改阅读器/App 的外观或补充数据。

**它不是插件，不执行代码。** 所有内容都是数据（颜色、文件路径），
加载器会先校验再应用 —— 所以：

- 写错了只会让**这个 MOD** 不生效，不影响 App
- 不需要编译、不需要签名、不需要重启 App（下次启动生效）

## 目录结构

```
<App 私有目录>/files/mods/<目录名>/
  ├── mod.json            ← 必需：清单
  └── ...                 ← 可选：MOD 自带的资源（书源 json 等）
```

`<目录名>` 随便起（比如 `sepia-background`），只用于区分目录。

## mod.json 字段

| 字段 | 必需 | 说明 |
|---|---|---|
| `id` | ✅ | 唯一标识。**只能含字母/数字/`.`/`_`/`-`，≤64 字符**（防路径穿越） |
| `name` | ✅ | 显示名 |
| `version` | | 语义化版本，默认 `0.0.0` |
| `author` | | 作者，默认 `unknown` |
| `description` | | 一句话说明 |
| `slots` | ✅ | 槽位对象，见下。**至少要有一个已知槽** |

## 槽位（slots）

### ✅ `readingBackground` —— 阅读背景（已支持）

```json
{
  "readingBackground": {
    "bgStr": "#DDC090",
    "bgStrNight": "#3E3422",
    "textColor": "#3E3422"
  }
}
```

| 键 | 必需 | 说明 |
|---|---|---|
| `bgStr` | ✅ | 白天背景色 |
| `bgStrNight` | | 夜间背景色（不填则保留原值） |
| `textColor` | | 正文颜色（不填则保留原值） |

**颜色格式**：`#RGB` / `#RRGGBB` / `#AARRGGBB`，也接受不带 `#`。
其它格式（如 `red`、`rgb(1,2,3)`）会被**拒绝**，该 MOD 的这个槽不生效。

**注意**：夜间模式下引擎用 `bgStrNight` 渲染，所以想让夜间也一致就填 `bgStrNight`。

### ✅ `source` —— 额外书源（已支持）

```json
{
  "source": {
    "files": ["sources/extra.json"]
  }
}
```

`files` 是**相对 MOD 目录**的路径，**不许**绝对路径或含 `..`（会被拒绝）。

每个文件是一个书源 JSON 数组，元素格式与 Legado 书源一致：
```json
[
  {
    "bookSourceUrl": "https://example.com/",
    "bookSourceName": "示例源",
    "bookSourceGroup": "MOD",
    "enabled": true,
    "ruleSearch": { "bookList": "class.item", "name": "tag.a@text" },
    "ruleToc": { "chapterList": "class.ch", "chapterName": "tag.a@text" },
    "ruleContent": { "content": "id.content@text" }
  }
]
```

**卸载时只删「本 MOD 插入的」** —— 你原本就有的同名书源不会被删。

### ✅ `layout` —— App 主色（已支持）

```json
{ "layout": { "accent": "#39C5BB" } }
```

写入 `ThemeStore` 的 `accent_color`，`HostScaffold` 的 `AppTheme(seed=...)` 会用它。

**注意**：这个接线是 M0-S9 才补上的 —— 在此之前用户选的主色一直没生效
（`HostScaffold` 的 `AppTheme {}` 没传 `seed`）。

### ❌ `purify` / `lexicon` / `theme` —— **尚未支持**

声明了会被**跳过**并记日志。原因：
- `purify`：需处理「MOD 规则与用户规则冲突」
- `lexicon`：分类器在 M1 才做，暂无对接点
- `theme`：与 `readStyleSelect` 预设体系冲突，需先设计

## 完整示例

### 示例 1：护眼米黄（改背景）

`files/mods/sepia-background/mod.json`：
```json
{
  "id": "com.ayanami.mod.sepia",
  "name": "护眼米黄",
  "version": "1.0.0",
  "author": "example",
  "description": "把阅读背景换成米黄色，正文用深棕字，长时间阅读更护眼。",
  "slots": {
    "readingBackground": {
      "bgStr": "#DDC090",
      "bgStrNight": "#3E3422",
      "textColor": "#3E3422"
    }
  }
}
```

### 示例 2：额外书源（加一条源）

`files/mods/extra-source/mod.json`：
```json
{
  "id": "com.ayanami.mod.extrasource",
  "name": "额外书源示例",
  "version": "1.0.0",
  "author": "example",
  "description": "安装后会在书源列表里多出一条示例书源；卸载后该条会被移除。",
  "slots": {
    "source": { "files": ["sources/extra.json"] }
  }
}
```

`files/mods/extra-source/sources/extra.json`：
```json
[
  {
    "bookSourceUrl": "https://example.mod.local/",
    "bookSourceName": "示例书源（MOD）",
    "bookSourceGroup": "MOD 示例",
    "bookSourceType": 0,
    "enabled": true,
    "ruleSearch": { "bookList": "class.item", "name": "tag.a@text", "author": "class.au@text", "bookUrl": "tag.a@href" },
    "ruleToc": { "chapterList": "class.ch", "chapterName": "tag.a@text", "chapterUrl": "tag.a@href" },
    "ruleContent": { "content": "id.content@text" }
  }
]
```

### 示例 3：坏 MOD（用来验证隔离）

```json
{
  "id": "com.ayanami.mod.broken",
  "name": "坏 MOD 示例",
  "slots": {
    "readingBackground": { "bgStr": "not-a-color" }
  }
}
```
装上后：日志会记 `ModLoader: MOD ... 有槽位校验失败：readingBackground: bgStr 不是合法颜色`，
**App 正常启动，背景不变**。

## 安装 / 卸载

### 手动

```bash
# 安装（调试包）
adb shell "run-as com.ayanami.reader.debug mkdir -p files/mods/<目录名>"
adb push mod.json /data/local/tmp/
adb shell "run-as com.ayanami.reader.debug cp /data/local/tmp/mod.json files/mods/<目录名>/mod.json"

# 卸载（删目录即可，下次启动自动回滚）
adb shell "run-as com.ayanami.reader.debug rm -rf files/mods/<目录名>"
```

**重启 App 生效**（加载在启动时做，且必须在隐私协议同意之后）。

## 调试

| 想看什么 | 命令 |
|---|---|
| 加载结果 | `adb logcat -s ModLoader` |
| 应用结果 | `adb logcat -s ModApplier` |
| 当前读到的配置 | `adb shell "run-as <pkg> cat files/readConfig.json"` |
| 已应用的记录 | `adb shell "run-as <pkg> cat shared_prefs/mod_applied.xml"` |

正常日志形如：
```
I ModLoader: scan: loaded=2 failed=0
I ModApplier: apply com.ayanami.mod.extrasource: [source]
I ModApplier: apply com.ayanami.mod.sepia: [readingBackground]
I ModLoader: 启动加载：ok=2 failed=0
```

## 卸载会自动回滚

**删除 MOD 目录后，下次启动会自动把改动还原**：

```
I ModApplier: revert com.ayanami.mod.sepia: [readingBackground]
I ModLoader: 自动回滚已移除的 MOD: com.ayanami.mod.sepia → [readingBackground]
```

回滚依据是应用时记下的 `previous` 值。**同槽重复 apply 不会覆盖最初的 previous**
（否则会「回滚到 MOD 的值」等于没回滚 —— 这是个真实踩过的坑）。

## 已知限制

1. **没有 UI 管理界面** —— 只能手动放/删文件
2. **`purify` / `lexicon` / `theme` 三个槽未实现** —— 声明了会被跳过
3. **不能执行代码** —— 这是设计选择（GPL 项目的法律与安全考虑）
4. **没有版本兼容检查** —— 老 MOD 装了新槽会被静默跳过
5. **不支持热更新** —— 改完要重启 App

## 为什么不用 APK/dex 插件

- 规格 R-ARC-4 明确要求「declarative MODs」
- 执行第三方代码在 GPL-3.0 项目里是法律和安全双重负担
- 声明式可以**静态校验**：坏的坏在解析层，不会崩到一半
