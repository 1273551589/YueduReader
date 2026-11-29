# YueduReader

一个 Android 阅读器，兼容 [Legado（阅读）](https://github.com/gedoor/legado) 的书源格式。

底层引擎是 Legado 的**逐字副本**（GPL-3.0），UI 层重写为 Jetpack Compose，
自家页面通过「模块注册表 + 宿主」的插件式结构挂上去。

> **当前状态：M0 测试版（v1.0.0）**，经历了大规模重构。
> 五大页面骨架已通、书源导入→搜索→详情→目录→正文全链路可用，
> 但仍有明确未完成项，见文末[已知限制](#已知限制)。

---

## 它是什么

导入 Legado 格式的 `.json` 书源，搜索、加书架、读正文。

| | |
|---|---|
| 语言 / UI | Kotlin + Jetpack Compose（自家页面）/ AndroidX View + XML（引擎页面） |
| 引擎 | Legado 逐字复制（规则：CSS / JSONPath / XPath / `@js` Rhino / WebView） |
| 目标平台 | Android 8.0+（`minSdk 26`，`targetSdk 36`） |
| 包名 | `com.ayanami.reader` |
| 许可 | AGPL-3.0（见[许可](#许可)） |

## 架构

分两半：**引擎**和**自家 UI**。

```
android/
  app/                       宿主与自家页面
    src/main/java/
      com/ayanami/reader/
        host/                HostActivity + HostScaffold（底栏、路由、内容区）
        modules/             ModuleCatalog — 全 App 唯一知道「有哪些 Tab」的地方
        feature/             自家 Compose 页面
          shelf/             书架
          history/           历史
          source/            书源管理
          settings/          设置
          read/              阅读器（Activity + 三态菜单 + 目录）
        mods/               MOD 加载
      io/legado/app/         引擎（逐字复制，不改）
  core/design/               设计令牌 + 组件库 + Design Gallery
  core/mod-sdk/              FeatureModule / HostServices / 路由契约
  modules/{book,rhino,web}/  引擎依赖模块
```

### 宿主是「空壳」

`:app` 不硬编码任何业务页面。底栏每一格来自 `FeatureModuleRegistry.tabs()`，
点进去渲染什么来自 `ModuleRoute`。加一个 Tab = 写一个 `FeatureModule` + 在
`ModuleCatalog.modules()` 里加一行，宿主一行不用改。

```kotlin
// android/app/src/main/java/com/ayanami/reader/modules/ModuleCatalog.kt
fun modules(): List<FeatureModule> = listOf(
    ShelfModule(),      // 书架   order 10
    StoreModule(),      // 书城   order 20（占位）
    PixivModule(),      // Pixiv  order 30（占位）
    SearchModule(),     // 搜索   order 40
    SettingsModule(),   // 我的   order 50
)
```

`RouteRegistrationTest` 守着这条：`Routes` 里每个常量必须在 NavHost 注册过，
禁止字符串字面量路由。

### 引擎是逐字副本

`scripts/verify-verbatim.sh` 拿 `io.legado.app` 全部源码跟上游快照逐个比对。
任何一处不一致都判 FAIL（`strings.xml` 的 `app_name` 一行例外，有专用断言守着）。

改动引擎的唯一合法方式是 `docs/parity/DEVIATIONS.md` 里登记过的构建配置层改动
（`applicationId` / `minSdk` / 剥离 Firebase）。**源码一个字都不改。**

## 功能

按 M0 实际交付：

### ✅ 可用

- **书源导入**：本地文件 / 在线 / 扫码（走引擎的 `BookSourceActivity`）
- **书源管理**：列表、分组、多选批量启用/禁用/校验/导出/删除
- **搜索**：走引擎 `SearchActivity`，多源并发
- **详情 → 目录 → 正文**：完整链路
- **书架**：网格/列表、分组胶囊、未读徽章、长按菜单、滚动隐藏底栏
- **历史**：只读 `readRecord`，按今天/本周/更早分桶；清空历史不影响书架
- **阅读器**：沉浸 / 菜单 / 显示抽屉三态，3×3 点击区，目录跳章，进度记忆，首启九宫格引导
- **显示抽屉 6 项真生效**：字号 / 行距 / 页边距 / 三套纸色 / 翻页模式 / 音量键翻页
- **MOD**：声明式 JSON，3 个槽（阅读背景 / 额外书源 / App 主色），装/卸/回滚都验过
- **备份与恢复**：WebDAV

### ⚠️ 占位（点得进去，明确写着「待实现」）

- **书城**：`StoreModule` 是一个说明页 —— 书城是 Legado 没有的东西，不桥接
- **Pixiv**：同上

## 安装

从 [Releases](https://github.com/1273551589/YueduReader/releases) 下载 APK。

**从 v0.8.x 升级必须先卸载**（签名变了，无法覆盖安装）：

```bash
adb uninstall com.ayanami.reader
adb install YueduReader-1.0.0-release.apk
```

卸载会清空 App 数据。要保留书架/进度，先在新旧版里都用「我的 → 备份与恢复」走 WebDAV。
**不要**指望 `adb shell run-as ... tar` —— release 包 `debuggable=false`，那条命令会失败，
而且是在数据已经清空之后才发现备份根本没生成。

## 从源码构建

```bash
cd android
./gradlew :app:testDebugUnitTest   # 2235 个测试
./gradlew :app:assembleRelease     # 产出 APK
```

需要 **JDK 21**（JDK 25 会在 AGP 配置阶段报 `25.0.4.1` 直接失败）和 Android SDK（`compileSdk 36`）。
`local.properties` 里写 `sdk.dir=...`。

release 签名读 `keystore/keystore.properties`（不进仓库）。没有该文件时产出 `-unsigned.apk`，
**不会**悄悄回落到 debug 证书。

## 验证

| 项 | 命令 | 结果 |
|---|---|---|
| 单元测试 | `:app:testDebugUnitTest --rerun-tasks` | 2235 通过 / 0 失败 |
| 引擎逐字一致 | `./scripts/verify-verbatim.sh` | 2823/2828 文件一致，差异全在登记过的偏差里 |
| 审计引用可解析 | `./scripts/verify-audit-refs.py` | PASS |
| 签名凭据可读 | `./scripts/verify-keystore-credential.sh` | PASS（从凭据文件反读 → keytool 实签） |
| 装机冒烟 | 模拟器启动 | 零 `FATAL EXCEPTION` |

## 已知限制

- **TTS 未做** —— 阅读器「朗读」入口灰显「暂未支持」，不是死点击
- **目录页**没有引擎 `TocActivity` 的分组与书签页
- **MOD 还有 3 个槽未实现**：`purify`（净化规则）/ `lexicon`（词典）/ `theme`（主题）
- **后台书源巡检未做** —— 只能手动点「全部重测」
- **书城 / Pixiv 是占位页**
- 除 Design Gallery 外，各页没有成对的浅色/深色截图

完整清单见 [docs/LIMITATIONS.md](docs/LIMITATIONS.md)。

## 文档

- [CHANGELOG.md](CHANGELOG.md) — 版本更新记录
- [releases/](releases/) — 每个版本的详细说明
- [docs/parity/](docs/parity/) — 与上游的对账、偏差登记、逐步证据
- [docs/mod-dev-guide.md](docs/mod-dev-guide.md) — 写一个 MOD
- [SECURITY.md](SECURITY.md) — 安全边界与设计取舍
- [docs/LIMITATIONS.md](docs/LIMITATIONS.md) — 完整限制清单

## 许可

本项目整体以 **AGPL-3.0** 发布，见 [LICENSE](LICENSE)。

因为它**包含 Legado 的逐字副本**（上游 GPL-3.0）并参考了 pixiv-viewer-app
（上游 AGPL-3.0-only），合并分发时采用最严格的那个。

- 上游来源与快照哈希：[NOTICE](NOTICE)
- 第三方组件清单与许可证：[THIRD_PARTY.md](THIRD_PARTY.md)
- 重构前的旧代码（MIT）归档在 `_legacy/`，保留其原始 LICENSE

> ⚠️ **这个许可结论尚未经法律确认**，是工程上最保守的选择。若你要用于商业场景，
> 请自行咨询律师。

---

> 本项目不内置任何内容，不带书源。使用者需自行确保所访问内容的合法性。
