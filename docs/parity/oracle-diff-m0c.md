# oracle 对账 — M0-S3c（C4 105 章 + C6 43 源五桶）

> 本文件由 `scripts/parity/regen-docs.py` 从分类器输出自动生成，**不要手改**。
> 复算：`python3 scripts/parity/c6-bucket.py`

- oracle：`com.legado.app.debug` **3.26112704debug**（未覆盖、未重装）
- 我方：`com.ayanami.reader.debug` **3.26112705debug**
- 设备：`emulator-5554`，android-36 / arm64-v8a
- 关键词：`修真`（43 源全部）
- 两侧执行：同一套 `adb` 动作 + 同一个 `BookSourceDebugActivity`，**串行**、逐源独立 logcat

---

## 一、结论

| 项 | 结果 |
|---|---|
| C4 105 章同书对账 | **105 / 105 逐条相等，零差异** |
| C6 五桶 | 我方 **8/0/0/21/14**，oracle **9/0/0/20/14**（R/W/P/rp/sd） |
| C6 逐源差异 | **1 条** |
| 可归因到我方引擎的差异 | **0 条** |

---

## 二、C4 — 105 章同书对账

| 对比项 | oracle | 我方 |
|---|---|---|
| 章节总数 | **105** | **105** |
| 标题全量 md5 | `5b8ef9697238730f5b9563d974e61ac3` | 同 |
| URL 全量 md5 | `9aa69b9697fc60c247047631bcfbdde1` | 同 |
| `diff` | — | **0 行** |

## 三、C6 — 43 源五桶对比

### 3.1 汇总

| 桶 | 我方 | oracle |
|---|---|---|
| `READABLE` | **8** | **9** |
| `needs webView` | 0 | 0 |
| `needs Packages.*` | 0 | 0 |
| `rule-parse failure` | **21** | **20** |
| `site dead` | **14** | **14** |

### 3.2 READABLE 名单

| 侧 | 名单 |
|---|---|
| 我方 | `#8` `#10` `#17` `#22` `#23` `#30` `#40` `#42` |
| oracle | `#8` `#10` `#17` `#22` `#23` `#27` `#30` `#40` `#42` |

### 3.3 逐源差异（1 条）

| # | 源 | 我方 | oracle | 我方理由 | oracle 理由 |
|---|---|---|---|---|---|
| 27 | 御书屋 | rule-parse failure | READABLE | r8 首章为纯简介页 | r10 纯正文 |

**42/43 一致。**

---

## 四、可复核方式

```bash
python3 scripts/parity/c6-bucket.py       # 完整复算（需 out/logs/m0s3c/）
python3 scripts/parity/regen-docs.py --check   # 检查文档是否漂移
```
