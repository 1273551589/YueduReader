#!/usr/bin/env bash
# 机器可校验的补丁前/后哈希核对。任何一项不符即 exit 1。
set -euo pipefail
GOLDEN=/tmp/ref/legado-master/app/build.gradle
BUILT=/tmp/oracle-build/app/build.gradle

need_before=3dce5dca89f556362f031f0e3618782fd05fb7c11082937e72463e94a7eb29fe
need_after=af3b7806c76da1a1568b41d6584fbd7f2888cb9d3b6351ccf082cc51430c9453

fail=0
check() {
  local label="$1" file="$2" want="$3"
  if [ ! -f "$file" ]; then
    echo "FAIL  $label: file missing ($file)"; fail=1; return
  fi
  local got; got=$(shasum -a 256 "$file" | awk '{print $1}')
  if [ "$got" = "$want" ]; then
    echo "OK    $label  $got"
  else
    echo "FAIL  $label  want=$want got=$got"; fail=1
  fi
}

check "golden (patch 前)" "$GOLDEN" "$need_before"
check "built  (patch 后)" "$BUILT"  "$need_after"

if [ "$fail" -ne 0 ]; then
  echo ""
  echo "—— 若 built 不存在，先跑 build-oracle.sh ——"
fi
exit "$fail"
