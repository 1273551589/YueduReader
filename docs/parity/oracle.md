# Legado parity oracle

由只读黄金源 `/tmp/ref/legado-master/` 复制至 `/tmp/oracle-build/`，并只应用 `docs/parity/oracle-patch/minSdk26.patch`。oracle 为 Legado 构建配置 minSdk 26（非原样 minSdk 23）。源码快照无 `.git`，源溯源依据为快照 SHA-256，不以 versionCode 对账。

- APK：`/tmp/oracle-build/app/build/outputs/apk/app/debug/app-app-debug.apk`
- 大小：50,949,303 bytes
- SHA-256：`d3a75668ecbb425171633cd6e66468b8f757bfda970633015db4c0dfda7fbd93`
- `versionName=3.26112704debug` —— **注意：versionName 取自构建墙钟小时**（`app/build.gradle:20` `new Date().format("yyMMddHH", GMT+8)`），不是源码常量。跨小时重放会得到 `3.<yyMMddHH>debug`，**APK 的 SHA-256 只在同一构建小时内可复现**。它同样不可作为稳定的对账锚点。
- `versionCode=30000`：不可用作对账锚点；模版无 `.git`，`app/build.gradle` 的 `git rev-list` 进入 catch 分支，恒为 30000。
- `minSdkVersion:'26'` / `targetSdkVersion:'36'` / `compileSdkVersion:'36'`
- DEV-001 偏离：minSdk 23→26，因为 htmlunit-core-js-5.3.0-legado.4.jar 使用 VarHandle / MethodHandle.invokeExact，D8 要求 min-api≥26。豁免依据：只改构建配置数字；引擎源码、依赖、desugar、R8 均零改动，黄金副本逐字节未变；与产品 API 26 基线一致。
- 启动截图：`/Users/mac/Desktop/AI/阅读软件/out/m0-s2-launch.png`
- AVD `reader_test` 已安装并运行。截图看到 Legado「全部」书架空状态，上方搜索/菜单、底部书架/发现/书签/我的导航；无崩溃弹窗。首次协议与密码初始化提示经交互后进入主界面。

可复现启动命令原文：
```bash
export PATH=/Users/mac/android-sdk/platform-tools:$PATH
APK=/tmp/oracle-build/app/build/outputs/apk/app/debug/app-app-debug.apk
adb install -r "$APK"
adb shell am start -n com.legado.app.debug/io.legado.app.ui.welcome.WelcomeActivity
sleep 3
adb exec-out screencap -p > /Users/mac/Desktop/AI/阅读软件/out/m0-s2-launch.png
```

## 黄金副本状态（2026-11-27 05:00 经 Director 重置）

`/tmp/ref/legado-master/` 曾被第一轮误建产物污染（`.gradle/`、`.kotlin/`、`app/build/`、
`modules/*/build/`、`local.properties`）。虽经全量 diff 确认**源码逐字节与原始 zip 一致**，
但为消除歧义，已从 `/Users/mac/Downloads/Edge/legado-master.zip` 重新解压替换。

重置后核验：
```
$ du -sh /tmp/ref/legado-master
 37M                                    # 重置前 196M

$ shasum -a 256 /tmp/ref/legado-master/app/build.gradle
3dce5dca89f556362f031f0e3618782fd05fb7c11082937e72463e94a7eb29fe   # 锚点未变

$ find /tmp/ref/legado-master -name '*.kt' -o -name '*.java' | wc -l
1675
$ find /tmp/ref/legado-master/app/src -name '*.kt' -o -name '*.java' | wc -l
1567
```
`.gradle` / `.kotlin` / `app/build` / `build` / `local.properties` 全部不存在。

> ⚠️ **黄金副本的只读纪律**：任何构建**必须**在 `/tmp/oracle-build/`（或其它副本）里跑。
> 直接 `cd /tmp/ref/legado-master && ./gradlew` 会再次污染它。若发现污染，按上面的方法重置。
