# M0 内核搬迁与分层路线

> M0-S3a 产出。记录本模块**架构上的关键决定**，供后续步骤与审核引用。

## 一、为什么是「整份复制」而不是「只搬内核」

1.2-A.2 原本设想「只复制内核层，UI 层重写」。实测后发现这条路走不通。

### 实测数据

| 层 | 文件 | 行数 |
|---|---|---|
| `data/entities` | 49 | 3,982 |
| `data/dao` | 25 | 2,513 |
| `model/analyzeRule` | 13 | 4,129 |
| `model/webBook` | 6 | 2,074 |
| `help/http` | 19 | 3,607 |
| `help/source` | 7 | 951 |
| `help/book` | 14 | 2,858 |
| `help/config` | 9 | 3,623 |
| `help/coroutine` | 4 | 362 |
| `help/storage` | 10 | 2,580 |
| `utils` | 108 | 12,331 |
| `constant` | 14 | 909 |
| `lib` | 95 | 8,648 |
| `base` | 19 | 1,831 |
| **合计** | **392** | **50,398** |

三条耦合证据：

1. 这 392 个文件里，有 **207 个文件**声明了内部依赖，`import io.legado.app.*` 合计 **1181 处** ——
   是耦合整体，不能按功能横切。
2. 内核层引用 Android 资源 **318 处**（`R.<type>.<name>` 全量计数），分布：
   `R.color` 82 / `R.string` 77 / `R.attr` 71 / `R.id` 39 / `R.styleable` 24 /
   `R.drawable` 23 / `R.layout` 16 / `R.style` 5 / `R.array` 3 / `R.dimen` 2。
   按文件集中：`lib/theme/TintHelper.kt` 88、`help/config/ThemeConfig.kt` 18、
   `lib/theme/Selector.kt` 14、`lib/theme/MaterialValueHelper.kt` 12、
   `help/gsyVideo/VideoPlayer.kt` 11、`base/BaseActivity.kt` 11、
   `help/storage/BackupConfig.kt` 22、`lib/prefs/ColorPreference.kt` 22、
   `lib/prefs/SeekBarPreference.kt` 10。
3. **64 个文件**直接引用 `Activity` 或 `Context`（词边界匹配）。

### 结论

内核与资源、主题系统、`Context` 缠在一起。硬拆必然撞上未解析符号，然后把「逐字复制」变成
「边搬边改」—— 那正是事故 #22（"Core re-written from an impression of Legado"）的成因。

**因此：以整份 Legado 为工程起点，逐字复制，先有能跑的完整副本，再把 UI 逐屏替换成 Compose。**

先删 UI 再造，等于把 oracle 拆了。

### 与 1.4-7「单向依赖」的关系

本步骤**暂不**引入 `:core:*` / `:feature:*` 分层。分层从 **M0-S5**（宿主 + 模块注册表）开始：
届时 `:app` 只保留宿主与 `FeatureModule` 注册，业务屏逐步迁到 `:feature:*`。
1.4-7 的最终形态是**分阶段达成**的，不是一步到位。这个顺序必须在每次模块审计时说明，
否则会被误判为"违反依赖方向"。

## 二、偏离清单（全部为构建配置层，源码零改动）

| # | 位置 | 原值 | 新值 | 依据 | 记录 |
|---|---|---|---|---|---|
| 1 | `app/build.gradle` `defaultConfig.applicationId` | `com.legado.app` | `com.ayanami.reader` | R-PLT-3 | 项目化 |
| 2 | `app/build.gradle` `defaultConfig.minSdk` | `23` | `26` | R-PLT-3 + DEV-001 | DEV-001 |
| 3 | `app/build.gradle` `plugins` | `alias libs.plugins.google.services` | **删除** | DEV-003 | DEV-003 |
| 4 | `app/build.gradle` `dependencies` | 4 行 firebase（`bom`/`analytics`/`perf` + 注释） | **删除** | DEV-003 | DEV-003 |

**未改动的关键项**：
- `namespace` 保持 `io.legado.app`（否则源码里的 `io.legado.app.R` 全部解析失败）
- 所有 `.kt` / `.java` / `.xml` 源码
- `libs.versions.toml` 任何版本号
- `cronet-loader.gradle` 的 SHA-256 校验值
- `download.gradle` 的下载地址
- `res/` / `assets/` / `schemas/` 里任何文件

**唯一内容不同的文件**：`app/build.gradle`（`scripts/verify-verbatim.sh` 机器校验，具名允许清单）。

## 三、Legado `ui/*` 目录树 —— 初始状态

共 483 个 UI 文件。本步骤全部标 **`保留(未重写)`**，重写是 M0-S4~M0-S7 的工作。

| 目录 | 文件数 | 状态 |
|---|---|---|
| `ui/about` | 8 | 保留(未重写) |
| `ui/association` | 39 | 保留(未重写) |
| `ui/autoTask` | 6 | 保留(未重写) |
| `ui/book` | 215 | 保留(未重写) |
| `ui/browser` | 2 | 保留(未重写) |
| `ui/code` | 11 | 保留(未重写) |
| `ui/config` | 17 | 保留(未重写) |
| `ui/dict` | 6 | 保留(未重写) |
| `ui/file` | 8 | 保留(未重写) |
| `ui/font` | 3 | 保留(未重写) |
| `ui/highlight` | 5 | 保留(未重写) |
| `ui/login` | 8 | 保留(未重写) |
| `ui/main` | 27 | 保留(未重写) |
| `ui/qrcode` | 4 | 保留(未重写) |
| `ui/replace` | 7 | 保留(未重写) |
| `ui/rss` | 35 | 保留(未重写) |
| `ui/video` | 4 | 保留(未重写) |
| `ui/welcome` | 1 | 保留(未重写) |
| `ui/widget` | 78 | 保留(未重写) |

`ui/book` 的 16 个子目录（`audio 5 / bookmark 5 / cache 3 / changecover 3 / changesource 10 /
explore 3 / group 4 / import 13 / info 6 / manage 4 / manga 21 / read 93 / search 7 /
searchContent 5 / source 13 / toc 20`）同样是 `保留(未重写)`。

> 注：`ui/book/read`（93 文件）按 1.2-A.2 的要求**永久保留**，不重写 —— 阅读器排版与翻页引擎
> 必须复用原 `ReadView`，只用 `AndroidView` 包进 Compose。这条不随 M0-S7 改变。

## 四、后续分层计划（M0-S5 起）

```
:app                  宿主 + FeatureModule 注册 + 悬浮底栏
  └─ :feature:shelf    书架 / 历史 / 书源管理 / 设置
  └─ :feature:reader   阅读器（AndroidView 包 ReadView）
  └─ :feature:bookstore 书城
  └─ :feature:pixiv    Pixiv
      └─ :core:design      设计令牌 + 组件
      └─ :core:legado      Legado 内核（本次复制的 2828 文件）
      └─ :core:mod-sdk     FeatureModule/HostServices 契约
```

`core` 永不依赖 `feature`；`feature:reader` 不依赖 `feature:pixiv`。
证明方式：`./gradlew :module:dependencies`（1.4-7）。

## 五、验证手段

`scripts/verify-verbatim.sh` 是本模块唯一的"逐字复制"守门人：

```bash
./scripts/verify-verbatim.sh
# total=2828 identical=2827 differing=1 missing=0 extra=0
# VERDICT: PASS  (逐字一致，唯一偏离是白名单文件 app/build.gradle)
```

- 逐文件 SHA-256 比对 `android/` 与 `/tmp/ref/legado-master/`
- 跳过构建产物与 `google-services.json`（已 gitignore，含他人凭据）
- 白名单文件按**具名允许清单**校验（不是按行数），清单外任何一行改动都会 FAIL
- 兼容 macOS 自带 bash 3.2（不用关联数组 / `<<<` / `mapfile`）
- 幂等，可重复跑，退出码 0/1 有意义

**后续每个涉及内核的步骤都必须跑一次这个脚本。**
