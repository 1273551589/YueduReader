# M0-S2 实测证据（未通过，停止）

Baseline `e11aab886d3a6f9a56c29685201db09e1b891dfc`，分支 `rebuild`。仓库初始已有未跟踪 `docs/parity/steps/M0-S2.md`、`docs/rebuild/`，未触碰。

## C1 构建环境

模板 `local.properties` 原先不存在；已按许可写入 `sdk.dir=/Users/mac/android-sdk`。`java -version` 实测 `openjdk version "21.0.13.1" 2026-11-17 LTS`。因 `gradlew` 文件没有执行权限，`./gradlew -version` 失败：`zsh:8: permission denied: ./gradlew`。改用 bash 执行 wrapper，结果：Gradle `8.14.4`，`Launcher JVM: 21.0.13.1 (Eclipse Adoptium 21.0.13.1+2-LTS)`，Daemon JVM 指向 JDK 21。

## C2 构建

精确命令：
```bash
export JAVA_HOME="$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home" ANDROID_HOME=/Users/mac/android-sdk PATH="$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home/bin:/Users/mac/android-sdk/platform-tools:$PATH"
cd /tmp/ref/legado-master
start=$(date +%s)
bash ./gradlew :app:assembleDebug > /tmp/m0-s2-build.log 2>&1
rc=$?
end=$(date +%s)
printf 'BUILD_EXIT=%s\nBUILD_SECONDS=%s\n' "$rc" "$((end-start))"
tail -n 80 /tmp/m0-s2-build.log
ls -la app/build/outputs/apk/debug/*.apk
du -sh "$HOME/.gradle"
```

实际尾部原文：
```text
BUILD_EXIT=1
BUILD_SECONDS=227
> Task :app:mergeExtDexAppDebug
ERROR: /private/tmp/ref/legado-master/third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4/htmlunit-core-js-5.3.0-legado.4.jar: D8: MethodHandle.invoke and MethodHandle.invokeExact are only supported starting with Android O (--min-api 26): Lorg/htmlunit/corejs/javascript/SlotMapOwner$ThreadedAccess;->checkAndReplaceMap(Lorg/htmlunit/corejs/javascript/SlotMapOwner;Lorg/htmlunit/corejs/javascript/SlotMap;Lorg/htmlunit/corejs/javascript/SlotMap;)Lorg/htmlunit/corejs/javascript/SlotMap;
> Task :app:mergeExtDexAppDebug FAILED
* What went wrong:
Execution failed for task ':app:mergeExtDexAppDebug'.
> Could not resolve all files for configuration ':app:appDebugRuntimeClasspath'.
   > Failed to transform htmlunit-core-js-5.3.0-legado.4.jar (org.htmlunit:htmlunit-core-js:5.3.0-legado.4) to match attributes {artifactType=android-dex, dexing-component-attributes=ComponentSpecificParameters(minSdkVersion=23, debuggable=true, enableCoreLibraryDesugaring=true, enableGlobalSynthetics=true, enableApiModeling=false, dependenciesClassesAreInstrumented=false, asmTransformComponent=null, useJacocoTransformInstrumentation=false, enableDesugaring=true, needsClasspath=true, useFullClasspath=false, componentIfUsingFullClasspath=null), org.gradle.category=library, org.gradle.libraryelements=jar, org.gradle.status=release, org.gradle.usage=java-runtime}.
      > Execution failed for DexingWithClasspathTransform: /private/tmp/ref/legado-master/third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4/htmlunit-core-js-5.3.0-legado.4.jar.
         > Error while dexing.
           Increase the minSdkVersion to 26 or above.
BUILD FAILED in 3m 46s
69 actionable tasks: 69 executed
```

APK `ls` 结果为空（shell glob 未匹配）；没有产物。Gradle 缓存：构建前 `2.3G`，构建后 `3.7G`。

## C3-C5 模拟器 / 安装 / 启动

未执行。按规格构建失败必须停止，不得绕过模板缺陷；因此没有安装、启动、截图或运行日志，C3-C5 未验证。

## C6 oracle

未建立：无 APK、无 versionName、无截图。当前 oracle.md 明确标为未建立，不可用于 parity。

## C7 副作用

构建耗时 227 秒；Gradle 缓存从 2.3G 增至 3.7G。未删除 `/tmp/ref/legado-master`。模板源码/构建脚本未修改，只增加 `local.properties`。模拟器未启动。

## 全部命令与原始输出记录

```text
$ pwd; git status --short --branch; git rev-parse HEAD; ls -ld /tmp/ref/legado-master; git -C /tmp/ref/legado-master status --short --branch 2>/dev/null || true; du -sh ~/.gradle
/Users/mac/Desktop/AI/阅读软件
## rebuild
?? docs/parity/steps/M0-S2.md
?? docs/rebuild/
e11aab886d3a6f9a56c29685201db09e1b891dfc
drwxr-xr-x@ 20 mac wheel 640 Nov 27 03:41 /tmp/ref/legado-master
2.3G /Users/mac/.gradle

$ ls -l /tmp/ref/legado-master/gradlew /tmp/ref/legado-master/app/cronet-loader.gradle; test -f /tmp/ref/legado-master/local.properties && cat /tmp/ref/legado-master/local.properties || true
-rw-r--r--@ ... /tmp/ref/legado-master/gradlew
-rw-r--r--@ ... /tmp/ref/legado-master/app/cronet-loader.gradle

$ "$JAVA_HOME/bin/java" -version
openjdk version "21.0.13.1" 2026-11-17 LTS
OpenJDK Runtime Environment Temurin-21.0.13.1+2 (build 21.0.13.1+2-LTS)
OpenJDK 64-Bit Server VM Temurin-21.0.13.1+2 (build 21.0.13.1+2-LTS, mixed mode, sharing)

$ ./gradlew -version
zsh:8: permission denied: ./gradlew
(exit 126)

$ bash ./gradlew -version
Welcome to Gradle 8.14.4!
Launcher JVM: 21.0.13.1 (Eclipse Adoptium 21.0.13.1+2-LTS)
Daemon JVM: /Users/mac/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home (no JDK specified, using current Java home)
(exit 0)

$ bash ./gradlew :app:assembleDebug
见上方 C2 原始失败关键段落；exit 1。
```

### 失败后的决策

明确失败在 Android D8 dexing `htmlunit-core-js-5.3.0-legado.4.jar` 的 `MethodHandle.invoke/invokeExact` 与 `minSdkVersion=23` 冲突。未擅自改 minSdk、依赖或模板。

可选方案（需业主/规格负责人决定，不是本轮执行）：
1. 由模板维护者修复/提供可兼容 API 23 的 Rhino/HtmlUnit artifact 或转换方案，再原样重跑；维持 minSdk 23，需上游准备兼容构件，时间不确定。
2. 经明确批准调整模板 dex/minSdk 配置至 26 及以上后编译；会改变 oracle 模板配置并放弃 API 23-25 覆盖，违反当前硬约束，不能作为本步骤 oracle。

# 第二轮实测证据（2026-11-27）

## 黄金副本核验与唯一差异
```text
$ shasum -a 256 /tmp/ref/legado-master/app/build.gradle
3dce5dca89f556362f031f0e3618782fd05fb7c11082937e72463e94a7eb29fe  /tmp/ref/legado-master/app/build.gradle
$ grep -n "minSdk" /tmp/oracle-build/app/build.gradle
67:        minSdk 26
$ diff -u /tmp/ref/legado-master/app/build.gradle /tmp/oracle-build/app/build.gradle
-        minSdk 23
+        minSdk 26
```
副本仅此一行差异；补丁及复现脚本、哈希见 `docs/parity/oracle-patch/`。

## 构建
`JAVA_HOME=... bash ./gradlew -version` 实测 Gradle 8.14.4，Launcher JVM 21.0.13.1。第一次误从项目根目录执行导致 Gradle 找不到 build，此后在 `/tmp/oracle-build` 正确构建。
```text
$ cd /tmp/oracle-build && JAVA_HOME="$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home" bash ./gradlew :app:assembleDebug
> Task :app:assembleDebug
BUILD SUCCESSFUL in 1m 15s
80 actionable tasks: 80 executed
```
完整构建日志：`/tmp/m0-s2-build-2.log`。构建缓存前后均显示 `3.9G`（du -sh 粒度下未见增量）。实际 APK flavor 路径为 `app/build/outputs/apk/app/debug/app-app-debug.apk`（不是规格命令所假定的 debug/ 目录）。

## APK badging 与摘要
```text
package: name='com.legado.app.debug' versionCode='30000' versionName='3.26112704debug' platformBuildVersionName='16' platformBuildVersionCode='36' compileSdkVersion='36' compileSdkVersionCodename='16'
minSdkVersion:'26'
targetSdkVersion:'36'
uses-permission: name='android.permission.INTERNET'
uses-permission: name='android.permission.WAKE_LOCK'
uses-permission: name='android.permission.RECEIVE_BOOT_COMPLETED'
```
APK 大小 50,949,303 bytes；SHA-256 `d3a75668ecbb425171633cd6e66468b8f757bfda970633015db4c0dfda7fbd93`。versionCode 30000 不作为对账锚点，原因见 oracle.md。

## 模拟器、安装与真实启动
```text
$ adb devices
emulator-5554 device
$ adb shell getprop ro.build.version.sdk
36
$ adb shell getprop ro.product.cpu.abi
arm64-v8a
$ adb emu avd name
reader_test
$ adb install -r /tmp/oracle-build/app/build/outputs/apk/app/debug/app-app-debug.apk
Performing Streamed Install
Success
$ adb shell pm list packages | grep legado
package:com.legado.app.debug
$ aapt2 dump badging ... | grep launchable-activity
launchable-activity: name='io.legado.app.ui.welcome.WelcomeActivity'
$ adb shell am start -n com.legado.app.debug/io.legado.app.ui.welcome.WelcomeActivity
Starting: Intent { cmp=com.legado.app.debug/io.legado.app.ui.welcome.WelcomeActivity }
$ adb shell dumpsys activity activities | grep topResumedActivity
topResumedActivity=ActivityRecord{... u0 com.legado.app.debug/io.legado.app.ui.main.MainActivity ...}
$ adb logcat -d -s AndroidRuntime:E | tail -20
（空；无 fatal exception）
```
首次进入出现隐私协议及本地密码设置提示；完成/关闭首启界面后主界面稳定。截图 `/Users/mac/Desktop/AI/阅读软件/out/m0-s2-launch.png` 已用 Read 人工核验：Legado「全部」书架空状态、搜索与溢出菜单、底部书架/发现/书签/我的图标；无错误气泡或崩溃。应用数据为空属首次启动状态。

## 失败点与重试
1. 创建 `/tmp/oracle-build` 后第一次 diff 因预期差异返回 exit 1（diff 正常语义）；输出确认只有 minSdk 一行。
2. 一次 Gradle 命令误在仓库根目录启动，返回“不包含 Gradle build”；纠正 cwd 后构建成功。
3. 初始按指定通配符 `outputs/apk/debug/*.apk` 找不到 APK；实际 flavor 路径为 `outputs/apk/app/debug/`，后续使用真实路径完成 badging、安装及启动。
4. 首屏截图曾捕获启动图/首启对话框；交互完成初始化后重新截图，最终截图为真实书架页面。

## 收尾复核
```text
$ shasum -a 256 /tmp/ref/legado-master/app/build.gradle
3dce5dca89f556362f031f0e3618782fd05fb7c11082937e72463e94a7eb29fe  /tmp/ref/legado-master/app/build.gradle
$ git -C "/Users/mac/Desktop/AI/阅读软件" status --short
 M docs/parity/STEP-LEDGER.md
?? docs/parity/DEVIATIONS.md
?? docs/parity/oracle-patch/
?? docs/parity/oracle.md
?? docs/parity/steps/M0-S2-evidence.md
?? docs/parity/steps/M0-S2.md
?? docs/rebuild/
```

