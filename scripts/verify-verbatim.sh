#!/usr/bin/env bash
# verify-verbatim.sh — 机器校验 android/ 与 Legado 黄金副本的逐字一致性
#
# 目的：让 1.2-A「逐字复制、不改引擎」成为**可验证的事实**，而不是口头承诺。
#
# 允许的偏离（具名清单，详见 docs/parity/DEVIATIONS.md）：
#   项目化   applicationId com.legado.app -> com.ayanami.reader   (R-PLT-3)
#   DEV-001  minSdk 23 -> 26                                      (R-PLT-3 + htmlunit 需 min-api 26)
#   DEV-003  移除 google-services 插件 + 3 行 firebase 依赖
#            (google-services.json 是原作者生产 Firebase 凭据，与自有 applicationId 互斥)
#
# 兼容性：macOS 自带 bash 3.2 —— 不使用关联数组、不使用 <<<、不使用 mapfile。
#
# 退出码：0 = 全部通过；1 = 有违规
set -u

REPO=$(cd "$(dirname "$0")/.." && pwd)
REF="${REF:-/tmp/ref/legado-master}"
TARGET="${TARGET:-$REPO/android}"

errors=0
err() { echo "FAIL: $*" >&2; errors=$((errors + 1)); }

[ -d "$REF" ]    || { echo "FAIL: 黄金副本不存在: $REF" >&2; exit 1; }
[ -d "$TARGET" ] || { echo "FAIL: 目标工程不存在: $TARGET" >&2; exit 1; }

# DEVIATION-001（2026-11-30）：Android 14+ 前台服务必须传 foregroundServiceType，
# 引擎的 7 处 startForeground 是两参数版本，服务会被 Stop FGS timeout 杀掉。
# 这是**唯一一处有意修改引擎**，逐文件具名放行（不用通配符，避免掩盖别的问题）。
# 详见 docs/parity/DEVIATIONS.md 的 DEV-001。
DEVIATION_001_FILES="app/src/main/java/io/legado/app/service/CacheBookService.kt app/src/main/java/io/legado/app/service/ExportBookService.kt app/src/main/java/io/legado/app/service/DownloadService.kt app/src/main/java/io/legado/app/service/VideoPlayService.kt app/src/main/java/io/legado/app/service/WebService.kt app/src/main/java/io/legado/app/service/BaseReadAloudService.kt app/src/main/java/io/legado/app/service/McpService.kt"

WHITELIST_FILES="app/build.gradle gradle/libs.versions.toml build.gradle settings.gradle app/src/main/AndroidManifest.xml app/src/main/res/values/strings.xml $DEVIATION_001_FILES"

# 构建产物 / 本地环境文件 / 第三方凭据：不参与比对。
# 必须按「路径段」匹配；用 *build* 通配会误伤 app/build.gradle。
should_skip() {
  case "$1" in
    build|build/*|*/build|*/build/*)                     return 0 ;;
    .gradle|.gradle/*|*/.gradle|*/.gradle/*)             return 0 ;;
    .kotlin|.kotlin/*|*/.kotlin|*/.kotlin/*)             return 0 ;;
    local.properties|*/local.properties)                 return 0 ;;
    # macOS Finder 自动生成的垃圾文件（不是源码，不该参与比对）
    .DS_Store|*/.DS_Store)                               return 0 ;;
    app/cronetlib|app/cronetlib/*|*/app/cronetlib/*)     return 0 ;;
    app/so|app/so/*|*/app/so/*)                          return 0 ;;
    app/google-services.json|*/app/google-services.json) return 0 ;;
    # 本项目自己新增的模块（不在 Legado 模版里，不参与逐字比对）
    core|core/*)                                          return 0 ;;
    # 本项目自己的包（M0-S4/M0-S5 新增：设计系统 Gallery、Compose 宿主、模块）
    */com/ayanami/reader/*|com/ayanami/reader/*)          return 0 ;;
    # 本项目自己的 assets 资源（M1 新增：书店分类词典）。
    # 只放行 assets/store/ 这一个目录，**不放 assets/ 整体** ——
    # 引擎的 assets 里有 defaultData/bookSources.json 等，那些必须逐字一致。
    app/src/main/assets/store/*|*/app/src/main/assets/store/*) return 0 ;;
    # 本项目自己的示例 MOD（M2-S5 新增：3 个演示槽位的 MOD）。
    # 只放行 assets/mods/ —— 引擎自己的 assets 里有 defaultData/ 等，那些必须一致。
    app/src/main/assets/mods/*|*/app/src/main/assets/mods/*) return 0 ;;
  esac
  return 1
}

total=0
identical=0
differing=0
missing=0

# ---- 1. 遍历黄金副本，逐个比对 ----
find "$REF" -type f -print0 > /tmp/.vv_ref_list.$$
while IFS= read -r -d '' ref_file; do
  rel=${ref_file#"$REF"/}
  if should_skip "$rel"; then continue; fi

  if [ ! -f "$TARGET/$rel" ]; then
    err "目标缺失文件: $rel"
    missing=$((missing + 1))
    continue
  fi

  total=$((total + 1))
  h_ref=$(shasum -a 256 "$ref_file" | awk '{print $1}')
  h_tgt=$(shasum -a 256 "$TARGET/$rel" | awk '{print $1}')

  if [ "$h_ref" = "$h_tgt" ]; then
    identical=$((identical + 1))
  else
    differing=$((differing + 1))
    case " $WHITELIST_FILES " in
      *" $rel "*) : ;;   # 在白名单内
      *) err "内容不一致（且不在白名单）: $rel" ;;
    esac
  fi
done < /tmp/.vv_ref_list.$$
rm -f /tmp/.vv_ref_list.$$

# ---- 2. 目标里多出的文件 ----
extra=0
find "$TARGET" -type f -print0 > /tmp/.vv_tgt_list.$$
while IFS= read -r -d '' tgt_file; do
  rel=${tgt_file#"$TARGET"/}
  if should_skip "$rel"; then continue; fi
  if [ ! -f "$REF/$rel" ]; then
    err "目标多出文件（黄金副本里没有）: $rel"
    extra=$((extra + 1))
  fi
done < /tmp/.vv_tgt_list.$$
rm -f /tmp/.vv_tgt_list.$$

# ---- 3. 白名单文件的具名允许清单校验 ----
check_whitelist() {
  f=app/build.gradle   # 只有它需要具名允许清单；另三个构建文件走 check_build_files_additive_only
  if [ ! -f "$REF/$f" ] || [ ! -f "$TARGET/$f" ]; then
    err "$f 缺失"; return
  fi

  diff_out=$(diff -u "$REF/$f" "$TARGET/$f" || true)
  if [ -z "$diff_out" ]; then
    err "$f 与源完全一致 —— 期望有项目化偏离"
    return
  fi

  echo ""
  echo "=== diff -u $f （白名单文件，原文） ==="
  echo "$diff_out"
  echo "=== end diff ==="
  echo ""

  added_file=/tmp/.vv_added.$$
  removed_file=/tmp/.vv_removed.$$
  printf '%s\n' "$diff_out" | grep '^+[^+]' | sed 's/^+//' > "$added_file" || true
  printf '%s\n' "$diff_out" | grep '^-[^-]' | sed 's/^-//' > "$removed_file" || true

  allowed_removed=/tmp/.vv_allowed_removed.$$
  allowed_added=/tmp/.vv_allowed_added.$$
  cat > "$allowed_removed" <<'EOF'
// Preserve the published code at this point, then ignore GitHub wrapper merge commits.
def versionCodeBaseCommit = '9639f027fbc8cfdf57ce136a9e0c98829a235aef'
def versionCodeAtBase = 37540
def version = "3." + releaseTime()
        commandLine 'git', 'rev-list', "${versionCodeBaseCommit}..HEAD", '--count', '--no-merges'
        applicationId "com.legado.app"
        minSdk 23
    alias libs.plugins.google.services
    //firebase, 崩溃统计和性能统计
    implementation platform(libs.firebase.bom)
    implementation libs.firebase.analytics
    implementation libs.firebase.perf
        if (project.hasProperty("RELEASE_STORE_FILE")) {
                storeFile file(RELEASE_STORE_FILE)
                storePassword RELEASE_STORE_PASSWORD
                keyAlias RELEASE_KEY_ALIAS
                keyPassword RELEASE_KEY_PASSWORD
            if (project.hasProperty("RELEASE_STORE_FILE")) {
            applicationIdSuffix '.release'
                signingConfig = signingConfigs.myConfig
            }
EOF
  cat > "$allowed_added" <<'EOF'
}
// M0-S10 修正：原实现以 upstream 的 base commit 为基准，
// 但本仓库是**重新初始化**的（该 commit 不在历史里），
// `git rev-list` 会报 "Invalid revision range" 并静默回落到 30000 ——
// 后果是**每次构建 versionCode 都不变**，后续版本无法覆盖安装。
// 改为「本仓库首个提交起按 commit 数递增」，从 1 开始。
// 起始值 100 留出空间，避免与历史 debug 包的 versionCode 撞车。
def versionCodeAtBase = 100
def appVersion = "1.0.0-alpha.4"
def version = appVersion + "-" + releaseTime()
        // 本仓库全部 commit（去掉 --no-merges 依赖的 base，直接数 HEAD）
        commandLine 'git', 'rev-list', 'HEAD', '--count', '--no-merges'
        applicationId "com.ayanami.reader"
        minSdk 26
    // org.json 在 Android 上是 framework 类（JVM 单测里是 stub）。
    // 给单测加一份真实实现，否则 ModManifest / ModSlots 的测试全是 RuntimeException。
    // 只在 testImplementation 里加，不影响 App 产物。
    testImplementation("org.json:json:20231013")
    implementation(project(path: ':core:design'))   // M0-S4 设计系统
        // M0-S4：app 本身不写 Compose；Gallery 是 :core:design 里的 Activity
    alias libs.plugins.kotlin.compose   // M0-S5：宿主是 Compose 的
        compose = true   // M0-S5：宿主 HostActivity 是 Compose 的
    implementation(project(path: ':core:mod-sdk'))   // M0-S5 模块契约
    // M0-S5：宿主是 Compose 的，需要 compose 依赖（版本由 compose-bom 统一裁定）
    implementation libs.activity.compose
    implementation platform(libs.compose.bom)
    implementation libs.compose.ui
    implementation libs.compose.foundation
    implementation libs.compose.runtime
    implementation libs.compose.material3
    debugImplementation libs.compose.ui.tooling
// M0：正式签名。优先命令行 -PRELEASE_STORE_FILE=...，否则读 keystore/keystore.properties。
// 两者都没有时 release 不签名（产出 -unsigned.apk），不会悄悄用 debug key。
def keystorePropsFile = rootProject.file("../keystore/keystore.properties")
def keystoreProps = new Properties()
if (keystorePropsFile.exists()) {
    keystorePropsFile.withInputStream { keystoreProps.load(it) }
def ksStoreFile = project.findProperty("RELEASE_STORE_FILE") ?: keystoreProps.getProperty("storeFile")
def ksStorePass = project.findProperty("RELEASE_STORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
def ksKeyAlias = project.findProperty("RELEASE_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
def ksKeyPass = project.findProperty("RELEASE_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")
        if (ksStoreFile != null) {
                storeFile rootProject.file(ksStoreFile)
                storePassword ksStorePass
                keyAlias ksKeyAlias
                keyPassword ksKeyPass
            if (ksStoreFile != null) {
            // M0 决定：release 用**正式包名** com.ayanami.reader，
            // 不再加 '.release' 后缀 —— 否则与 v0.8.x 包名不同、无法覆盖升级。
            // 代价：同一台设备上 release 与 debug 不能共存（debug 仍是 .debug，所以其实可以）。
            // debug 保持自己的签名（不占用正式 keystore），避免调试包污染正式签名
EOF

  while IFS= read -r line; do
    [ -z "$line" ] && continue
    if grep -qxF "$line" "$allowed_removed"; then
      echo "  OK(removed)  $line"
    else
      err "$f 有清单外的删除行: [$line]"
    fi
  done < "$removed_file"

  while IFS= read -r line; do
    [ -z "$line" ] && continue
    if grep -qxF "$line" "$allowed_added"; then
      echo "  OK(added)    $line"
    else
      err "$f 有清单外的新增行: [$line]"
    fi
  done < "$added_file"

  # 必备项
  grep -qxF '        applicationId "com.ayanami.reader"' "$added_file" \
    || err "$f 缺少 applicationId \"com.ayanami.reader\""
  grep -qxF '        minSdk 26' "$added_file" \
    || err "$f 缺少 minSdk 26"

  # 剥离项必须真的被删（DEV-003）
  grep -qxF '    alias libs.plugins.google.services' "$removed_file" \
    || err "$f 未移除 google-services 插件（DEV-003 要求剥离）"
  grep -qxF '    implementation libs.firebase.analytics' "$removed_file" \
    || err "$f 未移除 firebase-analytics 依赖（DEV-003 要求剥离）"

  # namespace 必须保持 io.legado.app
  if grep -qE "^[[:space:]]*namespace[[:space:]]*=?[[:space:]]*[\"']io\.legado\.app[\"']" "$TARGET/$f"; then
    echo "  OK  namespace = io.legado.app（保持未改）"
  else
    err "$f 的 namespace 不是 io.legado.app —— 禁止改动"
  fi

  rm -f "$added_file" "$removed_file" "$allowed_removed" "$allowed_added"
  echo ""
}

check_whitelist


# ---- 追加：M0-S4 新增的三个构建文件，只允许「纯新增」，不许删改任何已有行 ----
check_build_files_additive_only() {
  local f
  for f in gradle/libs.versions.toml build.gradle settings.gradle; do
    [ -f "$REF/$f" ] && [ -f "$TARGET/$f" ] || { err "$f 缺失"; continue; }
    local d
    d=$(diff -u "$REF/$f" "$TARGET/$f" || true)
    if [ -z "$d" ]; then
      echo "  OK  $f 与模版完全一致"
      continue
    fi
    # 必须没有任何删除行（--- 开头除外）
    local removed
    removed=$(printf '%s\n' "$d" | grep -E '^-[^-]' || true)
    if [ -n "$removed" ]; then
      err "$f 有删除/修改行（M0-S4 只允许纯新增）："
      printf '%s\n' "$removed" | head -5 | while IFS= read -r l; do err "    $l"; done
      continue
    fi
    local added
    added=$(printf '%s\n' "$d" | grep -cE '^\+[^+]' || true)
    echo "  OK  $f 纯新增 $added 行（无删改）"
    echo "=== diff -u $f （白名单，纯新增） ==="
    echo "$d"
    echo "=== end diff ==="
    echo ""
  done
}

check_build_files_additive_only


# ---- M0 发布：strings.xml 只允许改 app_name 一行 ----
# 为什么单独校验：strings.xml 属于「逐字复制」范围，但应用名是发布品牌必须改。
# 只允许 `app_name` 一行不同 —— 防止有人借机改别的文案（如隐私提示、按钮文字）。
check_strings_only_app_name() {
  local f="app/src/main/res/values/strings.xml"
  local ref="$REF/app/src/main/res/values/strings.xml"
  if [ ! -f "$TARGET/$f" ]; then return 0; fi
  if [ ! -f "$ref" ]; then
    err "$f 在黄金副本里不存在，无法校验"
    return 0
  fi
  local d
  d=$(diff -u "$ref" "$TARGET/$f" || true)
  if [ -z "$d" ]; then
    echo "  OK  $f  与原文一致"
    return 0
  fi
  # 差异行里，除了 app_name 那一行，不许有别的
  local bad
  bad=$(printf '%s\n' "$d" | grep -E '^[+-][^+-]' | grep -vE 'app_name' || true)
  if [ -n "$bad" ]; then
    err "$f 除 app_name 外还有改动：$bad"
  else
    echo "  OK  $f  仅 app_name 不同（品牌名）"
  fi
}

# ---- 追加：M0-S5 的 manifest 专用校验 ----
# manifest 是唯一允许「移动 intent-filter」的文件：MAIN/LAUNCHER 从 WelcomeActivity
# 移到 HostActivity。除此之外不许有任何改动。
check_manifest_moves_launcher_only() {
  local f=app/src/main/AndroidManifest.xml
  [ -f "$REF/$f" ] && [ -f "$TARGET/$f" ] || { err "$f 缺失"; return; }
  local d
  d=$(diff -u "$REF/$f" "$TARGET/$f" || true)
  if [ -z "$d" ]; then
    echo "  OK  $f 与模版完全一致"
    return
  fi

  # 1) <application> 必须仍然只有 1 个（M0-S4 那个空壳坑）
  local napp
  napp=$(grep -c '<application' "$TARGET/$f" || true)
  if [ "$napp" != "1" ]; then
    err "$f 的 <application> 数量 = $napp，必须为 1"
  else
    echo "  OK  $f  <application> 数量 = 1"
  fi

  # 2) 允许的删除行：只允许是 WelcomeActivity 的 intent-filter 那几行
  local removed
  removed=$(printf '%s\n' "$d" | grep -E '^-[^-]' | sed 's/^-//' || true)
  local bad_removed=""
  # M0：只允许**一处** \`android:exported="true"\` 被删（MainActivity 关掉外部拉起）。
  # 用计数而不用通配，防止将来悄悄把别的组件也改成不导出。
  local exported_removed
  exported_removed=$(printf '%s\n' "$removed" | grep -c '^\s*android:exported="true"\s*$' || true)
  if [ "$exported_removed" -gt 1 ]; then
    err "$f 删除了 $exported_removed 处 android:exported=\"true\" —— 只允许 1 处（MainActivity）"
  fi
  while IFS= read -r line; do
    [ -z "$line" ] && continue
    case "$line" in
      *'<intent-filter>'*|*'</intent-filter>'*|*'android.intent.action.MAIN'*|*'android.intent.category.LAUNCHER'*|'') ;;
      *'android:theme="@style/AppTheme.Welcome">'*) ;;
      *'<!--'*|*'-->'*) ;;   # 注释可以增删
      # M0：MainActivity 由导出改不导出（计数在上面已限制为 1 处）
      *'android:exported="true"'*) ;;
      *) bad_removed="$bad_removed\n$line" ;;
    esac
  done <<EOF
$removed
EOF
  if [ -n "$bad_removed" ]; then
    err "$f 有非预期删除行：$bad_removed"
  else
    echo "  OK  $f  删除行仅限 WelcomeActivity 的 intent-filter"
  fi

  # 2b) 新增行也必须在具名允许清单内
  # （审核实测：以前只查删除行，往 manifest 里偷偷加 exported=true 的 Activity
  #  或新权限都能通过 —— 这有安全含义）
  local added_bad=""
  while IFS= read -r line; do
    [ -z "$line" ] && continue
    case "$line" in
      # M0-S5：欢迎页降级为普通 activity（去掉 intent-filter 后的收尾）
      *'<!-- 原主入口'*|*'<!-- M0-S5'*|*'<!--'*|*'-->'*) ;;
      # M0：MainActivity exported=true→false 的说明注释
      *'它已经没有 LAUNCHER intent-filter'*) ;;
      *'但仍 exported=true'*) ;;
      *'看到的是引擎原文隐私协议'*) ;;
      *'改 false 后'*) ;;
      *'M0 决定：exported 改 false'*) ;;
      *'com.ayanami.reader.host.HostActivity'*) ;;
      *'android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|uiMode"'*) ;;
      *'android:windowSoftInputMode="adjustResize"'*) ;;
      *'<intent-filter>'*|*'</intent-filter>'*) ;;
      *'android.intent.action.MAIN'*|*'android.intent.category.LAUNCHER'*|'') ;;
      *'android:exported="true"'*) ;;
      # M0：MainActivity 的 exported 由 true 改 false（唯一允许的一处 exported 删除）
      *'android:exported="true"'*) ;;
      *'android:theme="@style/AppTheme.Light"'*) ;;
      *'</activity>'*) ;;
      # M0-S4：设计系统 Gallery（调试用，不导出）
      *'com.ayanami.reader.design.gallery.GalleryActivity'*) ;;
      # M0-S7a：本项目自己的阅读器（不导出；只允许这一个具体类名，
      # 不许写成 *'reader.feature'* 之类的宽泛前缀 —— 那等于放开整个包）
      *'com.ayanami.reader.feature.read.ReadActivity'*) ;;
      # M0-S7a：紧邻 <activity> 的说明注释正文（缩进的纯文本行，
      # 以 `注意：` / `另开一个` 开头，不含任何 XML 标签或属性）
      *'注意：必须放在已有的 application 块内'*) ;;
      *'另开一个 application 块会让全部 Legado Activity 无法解析'*) ;;
      *'android:exported="false"'*) ;;
      # M0：MainActivity 从 exported=true 改 false（外部拉起会显示引擎原文隐私）
      *'它已经没有 LAUNCHER intent-filter'*) ;;
      *'但仍 exported=true → 外部 App 可直接拉起它'*) ;;
      *'看到的是引擎原文隐私协议'*) ;;
      *'改 false 后：App 内部'*) ;;
      *'android:theme="@style/Theme.AppCompat.Light.NoActionBar"'*) ;;
      *'android:theme="@style/AppTheme.Welcome" />'*) ;;   # 欢迎页去掉 intent-filter 的收尾
      *'<activity'*) ;;
      *) added_bad="$added_bad\n$line" ;;
    esac
  done <<EOF
$(printf '%s\n' "$d" | grep -E '^\+[^+]' | sed 's/^+//' || true)
EOF
  if [ -n "$added_bad" ]; then
    err "$f 有非预期新增行：$added_bad"
  else
    echo "  OK  $f  新增行均在允许清单内"
  fi

  # 2c) 权限不许新增（安全）
  local added_perms
  added_perms=$(printf '%s\n' "$d" | grep -E '^\+.*uses-permission' || true)
  if [ -n "$added_perms" ]; then
    err "$f 新增了权限：$added_perms"
  else
    echo "  OK  $f  未新增任何权限"
  fi

  # 2d) 不许新增 exported=true 的组件（安全）
  local added_exported
  added_exported=$(printf '%s\n' "$d" | grep -cE '^\+.*android:exported="true"' || true)
  local allowed_exported=2   # WelcomeActivity(原有保留) + HostActivity(新增)
  if [ "$added_exported" -gt "$allowed_exported" ]; then
    err "$f 新增了过多 exported=true（$added_exported > $allowed_exported）"
  fi

  # 3) 必须存在 HostActivity 且带 MAIN/LAUNCHER
  if ! grep -q 'com.ayanami.reader.host.HostActivity' "$TARGET/$f"; then
    err "$f 缺少 HostActivity 注册"
  elif ! awk '/com\.ayanami\.reader\.host\.HostActivity/,/<\/activity>/' "$TARGET/$f" | grep -q 'android.intent.category.LAUNCHER'; then
    err "$f 的 HostActivity 没有 LAUNCHER intent-filter"
  else
    echo "  OK  $f  HostActivity 已注册且带 LAUNCHER"
  fi

  echo "=== diff -u $f （白名单） ==="
  echo "$d"
  echo "=== end diff ==="
  echo ""
}

check_manifest_moves_launcher_only
check_strings_only_app_name

# ---- 4. 结论 ----
echo "total=$total identical=$identical differing=$differing missing=$missing extra=$extra"
echo ""
# 期望的 differing 数 = 白名单文件数（每个文件最多 1 次）。动态推，避免每加一个白名单都改这里。
EXPECTED_DIFFERING=$(printf '%s' "$WHITELIST_FILES" | wc -w | tr -d ' ')
if [ "$errors" -eq 0 ] && [ "$differing" -eq "$EXPECTED_DIFFERING" ] && [ "$missing" -eq 0 ] && [ "$extra" -eq 0 ]; then
  echo "VERDICT: PASS  (逐字一致，偏离仅限白名单 ${EXPECTED_DIFFERING} 个构建/配置文件)"
  exit 0
else
  echo "VERDICT: FAIL  (errors=$errors differing=$differing missing=$missing extra=$extra)"
  exit 1
fi
