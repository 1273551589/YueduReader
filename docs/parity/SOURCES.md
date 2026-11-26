# 模版来源与校验（provenance）

> M0-S1 产出。所有 parity 对比都以本文件记录的快照为准。
> 规则：任何「和模版一致」的结论，必须能指回这里的 SHA-256。

## 快照

| 模版 | 原始文件 | SHA-256 | 许可证 | 角色 |
|---|---|---|---|---|
| Legado | `/Users/mac/Downloads/Edge/legado-master.zip` | `14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4` | GPL-3.0 | 主体：书源引擎 / 书架 / 阅读器 / 下载 / 净化 / TTS / 备份 |
| pixiv-viewer-app | `/Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip` | `69ef5740d87952e29afcce86a671a8c6373697501f47537a13e703ceeade3774` | AGPL-3.0-only | Pixiv 模块 + 视觉语言（色板/形状/页面 IA） |

- 校验日期：2026-11-27
- 校验命令：`shasum -a 256 <zip>`
- 两个 zip 都**不含 `.git`**，因此无法从上游记录 commit；SHA-256 是唯一的身份凭据。
- 旧的 `pixiv-viewer-master.zip` 与 `pixiv-viewer-app-main.zip` 是同一版本（1.37.6）的同一份 Vue 代码。**只用 `app` 版**（它多了 `platform/`、`android/`、`packages/`）。

## 解压位置

| 模版 | 解压路径 | 说明 |
|---|---|---|
| Legado | `/tmp/ref/legado-master/` | 供逐字复制；不进 git |
| pixiv-viewer-app | `/tmp/ref/pixiv-viewer-app-main/` | 供逐文件移植；不进 git |

**解压注意（踩过的坑）**：zip 内含 mojibake 文件名的图片，`unzip` 会在中途整体退出。用 Python `zipfile` 按目录选择性解压，或让 `unzip -qo` 在 `bg/`、`font_preview/` 上失败后继续。

## Legado 关键构建参数（复制时照抄，禁止自行升级）

| 项 | 值 |
|---|---|
| Gradle | 8.14.4 |
| AGP | 8.13.2 |
| Kotlin | 2.4.20 |
| KSP | 2.3.12 |
| Java toolchain | **21**（本机需 Temurin 21：`~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home`） |
| compileSdk | 36（`compile_sdk_version`，在根 `build.gradle` 的 `ext`） |
| minSdk | 23（本项目用 26） |
| targetSdk | 36 |
| Room | 2.8.4（schema 在 `app/schemas/`，**保持迁移**） |
| Cronet | `152.0.7977.54`（构建期从 `storage.googleapis.com/chromium-cronet/android/...` 下载 jar + so） |
| 内部 maven | `third_party/maven`（`org.htmlunit:htmlunit-core-js:5.3.0-legado.4`） |
| 仓库 | google / mavenCentral / jitpack；`FAIL_ON_PROJECT_REPOS` |

## pixiv-viewer-app 关键参数

| 项 | 值 |
|---|---|
| 版本 | v1.37.6 |
| 栈 | Vue 2.7 + Vuex 3 + Vue Router 3 + Vant 2 + Stylus |
| 壳 | Capacitor 5.6（`appId org.eu.cocomi.pxvek`）+ Tauri 2 |
| 原生插件 | `packages/` 下 8 个：cronet / login / mediastore / saf / filedownload / filesystem / navigation-bar / file-opener |
| 默认开放节点 | `DEF_HIBIAPI_MAIN = https://api.cocomi.eu.org` |
| 默认图床 | `DEF_PXIMG_MAIN = i.pixiv.re` |
| 截图 | `docs/screenshots/{1,2,3,4}.jpg`（主色为**粉色**） |
