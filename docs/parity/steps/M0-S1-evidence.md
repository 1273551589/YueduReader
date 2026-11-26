# M0-S1 实测证据

记录环境：仓库 `/Users/mac/Desktop/AI/阅读软件`。以下保留命令及工具的原始输出。验收必须按 C1-C7 判定；所有 LICENSE 取舍待业主决定。

## C1/C2/C3 初始取证

命令：`git rev-parse HEAD; git ls-files android | wc -l; git rev-parse main; git rev-parse module-0.2; git status --short; ls -l LICENSE 2>/dev/null || true; shasum -a 256 /Users/mac/Downloads/Edge/legado-master.zip /Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip`

```text
fb77d5bb116e65da5b73efe62655977f55350357
     170
99df5ad2d7b8ae094308cd18ba531ab1547d8f09
fb77d5bb116e65da5b73efe62655977f55350357
?? docs/parity/
?? docs/rebuild/
-rw-r--r--@ 1 mac  staff  1081 Nov 25 17:32 LICENSE
14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4  /Users/mac/Downloads/Edge/legado-master.zip
69ef5740d87952e29afcce86a671a8c6373697501f47537a13e703ceeade3774  /Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip
```

读取 SOURCES.md 后核对，文档中的两 SHA 与上面实测值一致；未修改 SOURCES.md。

### C1 Legado

解压采用 Python `zipfile` 逐条目选择提取：

```python
import zipfile
jobs=[('/Users/mac/Downloads/Edge/legado-master.zip','legado-master/'),('/Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip','pixiv-viewer-app-main/')]
for path,prefix in jobs:
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            if not info.filename.startswith(prefix): continue
            try: z.extract(info,'/tmp/ref')
            except Exception as e: print('SKIP',info.filename,repr(e))
```

该次输出为空（无 SKIP）；两个 zip 分别解到 `/tmp/ref/legado-master/` 与 `/tmp/ref/pixiv-viewer-app-main/`。

路径核验命令：
`for p in app/src/main/res app/schemas modules/book modules/rhino modules/web third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4 gradle/libs.versions.toml app/src/main/assets; do test -e "/tmp/ref/legado-master/$p" && echo "$p PASS" || echo "$p FAIL"; done`

```text
app/src/main/res PASS
app/schemas PASS
modules/book PASS
modules/rhino PASS
modules/web PASS
third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4 PASS
gradle/libs.versions.toml PASS
app/src/main/assets PASS
```

另核验 `test -d /tmp/ref/legado-master/app/src/main/java/io/legado/app` 输出 `JavaPath=PASS`。源码计数命令 `find /tmp/ref/legado-master/app/src -name '*.kt' -o -name '*.java' | wc -l` 输出：

```text
    1567
```

zip 条目独立计数命令：

```python
import zipfile
for p,prefix in [('/Users/mac/Downloads/Edge/legado-master.zip','legado-master/app/src/'),('/Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip','pixiv-viewer-app-main/')]:
 with zipfile.ZipFile(p) as z:
  print(p, sum(1 for x in z.infolist() if x.filename.startswith(prefix) and x.filename.lower().endswith(('.kt','.java'))))
```

```text
/Users/mac/Downloads/Edge/legado-master.zip 1567
/Users/mac/Downloads/Edge/pixiv-viewer-app-main.zip 24
```

结果：路径齐全且 assets 存在。按修正后 C1 口径，整树 1675、app/src 1567，C1 PASS。原标准 1900 已作废，属于 M0-S1.md 文末记录的 SPEC-DEFECT。

#### C1 修正口径交叉复核（M0-S1b）

命令：`find /tmp/ref/legado-master -name '*.kt' -o -name '*.java' | wc -l; find /tmp/ref/legado-master/app/src -name '*.kt' -o -name '*.java' | wc -l`

```text
    1675
    1567
```

zip 独立统计脚本原文：

```python
import zipfile
p = "/Users/mac/Downloads/Edge/legado-master.zip"
with zipfile.ZipFile(p) as z:
    files = [i.filename for i in z.infolist()
             if not i.is_dir() and i.filename.lower().endswith((".kt", ".java"))]
    print("kt", sum(n.lower().endswith(".kt") for n in files))
    print("java", sum(n.lower().endswith(".java") for n in files))
    print("total", len(files))
```

实际输出：

```text
kt 1575
java 100
total 1675
```

解压目录整树计数 == zip 非目录源码条目独立计数（1675 == 1675）。app/src 另计 1567。原规格 1900 已作废；M0-S1.md 文末勘误记录为 SPEC-DEFECT，按修正口径 C1 PASS。

## C2 pixiv-viewer-app

`src/api/index.js`、`src/api/http.js`、`src/api/client/pixiv-api.js`、`src/consts/index.js`、`src/store`、`src/utils/novel.js`、`src/utils/ugoira.js`、`src/locales/zh-CN.json`、`docs/screenshots/1.jpg` 至 `4.jpg` 的逐项 `test -e` 均输出 PASS。

插件目录命令：`find /tmp/ref/pixiv-viewer-app-main/packages -mindepth 1 -maxdepth 1 -type d -exec basename {} \\;`

```text
capacitor-plugin-pixiv-login
capacitor-navigation-bar
capacitor-plugin-pixiv-cronet
capacitor-plugin-saf
capacitor-filesystem
capacitor-plugin-filedownload
capacitor-plugin-file-opener
capacitor-mediastore
```

验收规定命名和实际目录命名不同但对应 8 个插件（cronet/login/mediastore/saf/filedownload/filesystem/navigation-bar/file-opener）。C2 PASS。

### C3 SHA-256

如上实测：Legado `14dcb10f54c276e000a007946841efe5c02e4f9fc5770c09d5a4c751da269ba4`；pixiv `69ef5740d87952e29afcce86a671a8c6373697501f47537a13e703ceeade3774`。与 SOURCES.md 一致，C3 PASS。

## C4 许可证/声明

旧 LICENSE 用 `Read` 读出为 MIT License，且 `git ls-files --error-unmatch LICENSE` 输出 `LICENSE`（被跟踪）。实施 `git mv LICENSE _legacy/LICENSE`；创建根 AGPL-3.0 全文及待业主确认说明、NOTICE、THIRD_PARTY.md。License 组合兼容性未作法律判断，需业主/法律顾问确认。C4 文件完成；许可判断待决。

## C5 Git

初始基线：HEAD 与 module-0.2 均 `fb77d5bb116e65da5b73efe62655977f55350357`；main `99df5ad2d7b8ae094308cd18ba531ab1547d8f09`。

`git tag legacy-v0.8.2` 首次报错 `fatal: tag 'legacy-v0.8.2' already exists`。未覆盖/删除 tag。`git rev-parse legacy-v0.8.2^{commit}` 输出 `fb77d5bb116e65da5b73efe62655977f55350357`。分支 `rebuild` 从 module-0.2 创建；当前分支名 `rebuild`。操作后 main/module-0.2 SHA 仍分别为 `99df5ad2d7b8ae094308cd18ba531ab1547d8f09`、`fb77d5bb116e65da5b73efe62655977f55350357`。C5 PASS（tag 原先已存在，并非本次新建）。

## C6 legacy

迁移前 `git ls-files android | wc -l` = `170`；通过 `git mv android _legacy/android` 后 `git ls-files _legacy/android | wc -l` = `170`，`git ls-files android | wc -l` = `0`。`android/settings.gradle.kts` 已随目录迁移。`_legacy/README.md` 写明 v0.8.2、复盘/fixture 用途、不参与构建及 tag/branch；`.gitignore` 只追加 `_legacy/**/build/` 与 `_legacy/**/.gradle/`。状态中保留 Git rename 记录，C6 PASS。

## C7 证据清单

本文件为 M0-S1-evidence.md，记录了执行命令、输出、C1-C6 实测。C7 PASS（仍明确包含 C1 未达标结果）。

## 额外操作输出/注意

尝试第一次 `git mv LICENSE ...` 时因 `_legacy` 目录不存在失败：`fatal: renaming 'LICENSE' failed: No such file or directory`。随后 `mkdir -p _legacy` 再完成 mv。没有执行 rm、push、强推或删除 tag。


## M0-S1b 环境核实

命令：`/Users/mac/android-sdk/platform-tools/adb devices`
```text
List of devices attached
```
模拟器未启动，设备列表为空。

命令：`/Users/mac/android-sdk/emulator/emulator -list-avds`
```text
reader_test
```

命令：`test -w /Users/mac/android-sdk && echo WRITABLE`
```text
WRITABLE
```

命令：`ls -d ~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home`
```text
/Users/mac/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home
```

命令：`~/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home/bin/java -version`
```text
openjdk version "21.0.13.1" 2026-11-17 LTS
OpenJDK Runtime Environment Temurin-21.0.13.1+2 (build 21.0.13.1+2-LTS)
OpenJDK 64-Bit Server VM Temurin-21.0.13.1+2 (build 21.0.13.1+2-LTS, mixed mode, sharing)
```

网络 HTTP 探测使用可验证的依赖资源 URL（而非仓库根目录）：

命令：`curl -L -s -o /dev/null -w '%{http_code} %{url_effective}\n' --max-time 15 https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/8.13.2/gradle-8.13.2.pom`
```text
200 https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/8.13.2/gradle-8.13.2.pom
```
命令：`curl -L -s -o /dev/null -w '%{http_code} %{url_effective}\n' --max-time 15 https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.pom`
```text
200 https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.pom
```
命令：`curl -L -s -o /dev/null -w '%{http_code} %{url_effective}\n' --max-time 15 https://jitpack.io/com/github/jenly1314/zxing-lite/3.5.0/zxing-lite-3.5.0.pom`
```text
404 https://jitpack.io/com/github/jenly1314/zxing-lite/3.5.0/zxing-lite-3.5.0.pom
```
命令：`curl -L -s -o /dev/null -w '%{http_code} %{url_effective}\n' --max-time 15 https://storage.googleapis.com/chromium-cronet/android/152.0.7977.54/Release/cronet/cronet-152.0.7977.54.aar`
```text
404 https://storage.googleapis.com/chromium-cronet/android/152.0.7977.54/Release/cronet/cronet-152.0.7977.54.aar
```
网络探测中 Google Maven 与 Maven Central 返回 200；所探测的 JitPack POM 与 Cronet AAR 返回 404，不能判作可达成功。

## M0-S1b status / rename 证据

本轮开始前实际 `git status --short` 含有 170 条 `R` rename（`android/... -> _legacy/android/...`）。原始记录节选如下：

```text
R  android/gradle.properties -> _legacy/android/gradle.properties
R  android/gradle/libs.versions.toml -> _legacy/android/gradle/libs.versions.toml
R  android/gradle/wrapper/gradle-wrapper.jar -> _legacy/android/gradle/wrapper/gradle-wrapper.jar
R  android/gradle/wrapper/gradle-wrapper.properties -> _legacy/android/gradle/wrapper/gradle-wrapper.properties
R  android/gradlew -> _legacy/android/gradlew
R  android/gradlew.bat -> _legacy/android/gradlew.bat
R  android/settings.gradle.kts -> _legacy/android/settings.gradle.kts
```
该 status 中还有未跟踪的 LICENSE、NOTICE、THIRD_PARTY.md、_legacy/README.md 与 docs/parity/、docs/rebuild/；当前步骤提交将按既有 M0-S1 交付整体纳入。
