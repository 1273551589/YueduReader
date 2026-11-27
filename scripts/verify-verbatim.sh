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

WHITELIST_FILES="app/build.gradle gradle/libs.versions.toml build.gradle settings.gradle app/src/main/AndroidManifest.xml"

# 构建产物 / 本地环境文件 / 第三方凭据：不参与比对。
# 必须按「路径段」匹配；用 *build* 通配会误伤 app/build.gradle。
should_skip() {
  case "$1" in
    build|build/*|*/build|*/build/*)                     return 0 ;;
    .gradle|.gradle/*|*/.gradle|*/.gradle/*)             return 0 ;;
    .kotlin|.kotlin/*|*/.kotlin|*/.kotlin/*)             return 0 ;;
    local.properties|*/local.properties)                 return 0 ;;
    app/cronetlib|app/cronetlib/*|*/app/cronetlib/*)     return 0 ;;
    app/so|app/so/*|*/app/so/*)                          return 0 ;;
    app/google-services.json|*/app/google-services.json) return 0 ;;
    # 本项目自己新增的模块（不在 Legado 模版里，不参与逐字比对）
    core|core/*)                                          return 0 ;;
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
        applicationId "com.legado.app"
        minSdk 23
    alias libs.plugins.google.services
    //firebase, 崩溃统计和性能统计
    implementation platform(libs.firebase.bom)
    implementation libs.firebase.analytics
    implementation libs.firebase.perf
EOF
  cat > "$allowed_added" <<'EOF'
        applicationId "com.ayanami.reader"
        minSdk 26
    implementation(project(path: ':core:design'))   // M0-S4 设计系统
        // M0-S4：app 本身不写 Compose；Gallery 是 :core:design 里的 Activity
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
  for f in gradle/libs.versions.toml build.gradle settings.gradle app/src/main/AndroidManifest.xml; do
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

# ---- 4. 结论 ----
echo "total=$total identical=$identical differing=$differing missing=$missing extra=$extra"
echo ""
if [ "$errors" -eq 0 ] && [ "$differing" -eq 5 ] && [ "$missing" -eq 0 ] && [ "$extra" -eq 0 ]; then
  echo "VERDICT: PASS  (逐字一致，偏离仅限白名单 5 个构建/配置文件)"
  exit 0
else
  echo "VERDICT: FAIL  (errors=$errors differing=$differing missing=$missing extra=$extra)"
  exit 1
fi
