# sfacg `@js` 报错定性（M0-S3c · 2026-11-27）

> **结论：`(a) 规则写法问题`，不是引擎能力边界。**
> 我方引擎与原版 oracle 在同一个源上表现**完全对称** —— 同一份规则两边都失败，改好规则两边都通过。
> 因此 engine 无退化，规则可修。

## 一、原始报错

```
com.script.ScriptException: org.mozilla.javascript.EcmaError:
  The choice of Java method java.lang.String.replace matching
  JavaScript argument types (object,string) is ambiguous
  at ...
    AnalyzeRule.kt:934
    BookChapterList.kt:242
```

出问题的字段：`ruleToc.chapterName` 的 `@js`：
```javascript
var s = java.getString('a@text');
result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
```

## 二、触发原因

`java.getString(...)` 返回的是 **Java String 的包装对象**，不是 JS 原生 string。
Rhino 在调 `String.replace` 时有多个重载（`replace(char,char)` / `replace(CharSequence,CharSequence)`），
传进去的是 `(object, string)` → **重载歧义**，Rhino 拒绝猜测，直接抛 `EcmaError`。

## 三、实验：四组对照

| 组 | 环境 | 源规则 | 结果 |
|---|---|---|---|
| A | **oracle**（`com.legado.app.debug` 3.26112704debug） | 原始 `@js` | **失败**，`is ambiguous` × 4，`ScriptException` × 6 |
| B | **我方**（`com.ayanami.reader.debug` 3.26112705debug） | 原始 `@js` | **失败**，`is ambiguous` × 4，`ScriptException` × 6 |
| C | **oracle** | 修正后 `@js` | **通过**，书籍 30 / 目录 **2345** / 正文解析 2 阶段完成 |
| D | **我方** | 修正后 `@js` | **通过**，书籍 30 / 目录 **2345** / 正文解析 2 阶段完成 |

**A ≡ B**（失败形态逐条相同）→ 我方引擎在这一点上与原版**行为一致**，无退化。
**C ≡ D**（成功形态逐条相同）→ 修好规则后两侧产出一致。

原始日志：`out/logs/m0s3c/sfacg-{oracle,mine,oracle-fixed,mine-fixed}.log`

## 四、修法

把取值显式转成 JS 原生字符串，消除重载歧义：

```diff
- var s = java.getString('a@text');
- result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
+ var s = String(java.getString('a@text'));
+ result = s.replace(/^[\s\uE000-\uF8FF]+/, '')
```

只加了 `String(...)` 包装。产物：`sources/sfacg-lightnovel-fixed.json`
（已在两侧实测导入并跑通）。

## 五、为什么这不算「引擎问题」

1. 报错发生在 **Rhino 的方法重载解析**，不在 Legado 的规则引擎逻辑里。
2. `java.getString()` 返回 Java 包装对象是 **Legado 的既有 API 行为**（不是我们改的）；
   oracle 上完全一样。
3. 同一个引擎，**只把规则写法改一处就通** —— 这是「规则写法」的定义。
4. 若这是引擎能力边界，改规则应该无效。**改规则有效，所以不是能力边界。**

## 六、遗留

- 修正版源已放进 `sources/sfacg-lightnovel-fixed.json`，**尚未替换 43 源清单里的原始版本**
  （43 源清单是业主给的只读文件，改造需业主确认）。
- `chapterName` 里剥掉 `[\s\uE000-\uF8FF]+` 是为了去掉私用区字符（站点加的图标字形）。
  修正后目录 2345 章，标题是否仍带字形噪声**未逐条核对**，留给后续。
## 七、DEV-005 修复验证（离线）

### 修正规则
```json
"replaceRegex": "##\\u3000\\u3000发布\\u3000\\u3000##\\u3000\\u3000"
```
JSON 层是 `\\u3000`（字面反斜杠 + u3000），进入 `analyzeRule.getString()` 后
作为 **JavaScript 正则** 的 `\u3000`（全角空格）被解析。
链路核实：`BookContent.kt:171-174` → `analyzeRule.getString(replaceRegex, contentStr)`。

### 形态核实（站点原始 HTML，11 次全部同形）
```
'  发布\u3000\u3000'
```
= 两个**半角空格** + 「发布」 + 两个**全角空格**。**没有第二种形态**，
所以「误伤正文里本来就有的『发布』」这个风险在本章为 0（正文中间无「发布」）。

### 离线计算结果

| 项 | 修正前 | 修正后 |
|---|---|---|
| 「发布」出现次数 | 11（11/11 段） | **0** |
| 去空白字数 | **620** | **598** |
| 差值 | — | **22 = 11 段 × 2 字**（正好等于 11 个「发布」的两个汉字） |

其余字符**一字不少**（只删了「发布」两个字符，保留了段落缩进的 `\u3000\u3000`）。

> **基准订正**：DEV-005 原写「2205 字那章 11/11 段污染」，**这个配对是错的**。
> 2205 字是《嫁神》第一章（`/221/221376/63095805.html`），实测「发布」出现 **0 次**；
> 真正被污染的是《修真》楔子（`/143/143382/39861995.html`），620 字、11 次。
> 详见 `DEVIATIONS.md` DEV-005 的「基准数字订正」。

### 未完成
- **未在 App 里实跑验证**（未把 `sources/rourouwu1-dev005-fixed.json` 导入设备复跑该章截图）。
  上面是离线（站点原始 HTML + 规则语义）推算。
- 因此 C2 只能判 **部分达成**：规则正确性已证，端到端未验。
