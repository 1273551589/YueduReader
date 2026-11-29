# M1-S2-classifier — BookClassifier 加权评分 + 成人判定分级

- 执行时间：2026-11-29 20:33–21:05（Asia/Shanghai）
- 依据：R-CLS-1（kind + title + intro 加权）、R-CLS-2（强阈值评分）、R-CLS-5（红绿测试集）

---

## 一、问题：原来的分类几乎全是 `other`

`StoreLexicon.mainCategoryOf` 只做**单字段 contains 匹配**（只看源 kind）。
实测印证规格里的 **"don't trust sloppy source tags"**：

```
[CLASSIFY] 旧（只用 kind）：other=40          ← 40 本全部 other
```

原因：`🚬 落宅小说` 这类站的 kind 字段填的是 `精品`/`推荐`/`其他`
这种**运营词**，不是分类。

## 二、BookClassifier 三字段加权（R-CLS-1）

| 字段 | 权重 | 理由 |
|---|---|---|
| **书名** | 3 | 作者自己起的，最能代表类型。《仙逆》→ 仙侠 |
| **源 kind** | 2 | 人工标注但可能粗糙 |
| **简介** | 1 | 最弱 —— 常提到别的类型（「一个都市人穿越到修真界」） |

`MIN_SCORE = 2`：只有简介（1 分）命中不足以定类。

### 关键设计：长度系数（这是本轮踩出来的）

第一版把「神」「龙」「战」「鬼」这种单字和「都市」「科幻」等价，
测试立刻抓到错误：

```
《都市神瞳》→ 期望 urban-romance，实际 fantasy
原因：「都市」(3分) 与「神」(3分) 撞平，kind 一推就倒向 fantasy
```

修法：**按关键词长度加权**

| 词长 | 系数 | 书名里得分 |
|---|---|---|
| 1 字 | 1/3 | 1（低于 MIN_SCORE，单靠它定不了类） |
| 2 字 | 2/3 | 2（刚好够） |
| 3 字+ | 1 | 3（强） |

修后《都市神瞳》→ `urban-romance` ✅

### 另一个设计：最长匹配优先 + 消耗

`scoreField` 按关键词长度降序遍历，命中后把该段文本替换成空格，
避免「玄幻」在「东方玄幻」内部二次计数。

**这个逻辑第一次没被测到**（变异存活）—— 补了
`nestedKeywordIsNotDoubleCounted` 断言具体分数（3 而不是 6），
再跑变异才红。

## 三、成人判定改成分级评分（R-CLS-2）

原来 `isAdult` 是**布尔**：命中任一成人词就判 true。
问题：`淫` 这个字在《淫雨霏霏》（正常古诗集）里也会触发。

改成三级：

| 级别 | 分值 | 词例 |
|---|---|---|
| tier3 | 3 | `18禁` `r18` `肉文` `h文` `做爱` |
| tier2 | 2 | `成人` `情色` `淫` `色情` `高h` |
| tier1 | 1 | `np` `h` `肉` `欲` `媚` |

- **阈值 3 分**才判 adult
- **书名得分 ×2**（作者起的书名比简介可信）

例：「np 故事」在书名 = 1×2 = 2 < 3 → 不是成人 ✅
「肉文合集」= 3×2 = 6 ≥ 3 → 成人 ✅

**`nameWeighsMoreThanIntro` 这个测试也是补出来的** —— 第一次变异
（去掉书名 ×2）存活，说明原测试没锁住这个设计。

## 四、真机验证（分类分布改善）

```
[CLASSIFY] 样本 40 本
[CLASSIFY] 旧（只用 kind）：other=40
[CLASSIFY] 新（加权+长度系数+扩词库）：
           other=24  urban-romance=12  wuxia-xianxia=2
           history-military=1  sci-fi-apocalypse=1
[CLASSIFY] other 占比：旧 100% → 新 60%
```

**实际分类正确的例子**：

| 书名 | 新分类 | 判断 |
|---|---|---|
| 《能别撒娇了吗》 | urban-romance | ✅ 校园言情 |
| 《〔万人迷〕我是剑宗唯一的小师妹》 | wuxia-xianxia | ✅ 剑宗 |
| 《继承战争（强制）》 | history-military | ✅ 继承/战争 |
| 《在未来的样子》 | sci-fi-apocalypse | ✅ 未来 |

**词库规模**：从约 100 个关键词扩到 **256 个**（10 个主分类）。

## 五、诚实记录：剩下 60% 为什么还是 other

《心尖血》这类书名**不含任何类型关键词**，必须靠简介才能分。
但 `loadPage` 拿到的是**列表页数据，简介经常为空**。

这是**结构性限制**：

1. 列表页信息量本来就不够 —— 不是词库不够大
2. 继续扩词库会造成误判（单字词已经踩过一次）
3. 真正的解法是「进详情页拿完整简介」—— 但那意味着每本书多一次请求，
   3473 本就是 3473 次额外请求，不可接受

**结论**：60% 的 other 是当前架构下的合理下限，已记录。

## 六、验证结果

```
:app:testDebugUnitTest --rerun-tasks  →  tests=2301 failures=0 errors=0（新增 23）
我的代码警告  →  0

变异测试（4 处）
- 书名权重 3→1          → 5 个测试红
- 去掉最长匹配消耗      → 第一次**存活** → 补测试后 1 红
- MIN_SCORE 2→1         → 2 个测试红
- 去掉书名 ×2           → 第一次**存活** → 补测试后 1 红
```

**两处变异存活 = 两个测试盲区，都已补测试修好。** 这是变异测试的直接价值。

## 七、文件

新建：
- `feature/store/BookClassifier.kt` —— 三字段加权 + 长度系数
- `test/.../BookClassifierTest.kt` —— 15 个测试

修改：
- `feature/store/StoreLexicon.kt` —— 加 `AdultTiers` 三级评分 + `adultScore()`
- `feature/store/StoreBookMerger.kt` —— 改用 `BookClassifier`（并复用实例）
- `assets/store/category-lexicon.json` —— 三级成人词 + 词库扩到 256
