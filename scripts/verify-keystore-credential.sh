#!/usr/bin/env bash
# 校验桌面凭据文件里的密码真的能打开 keystore。
# 由来：写凭据文件时曾因 shell 变量替换导致密码字段为空（文件看起来正常但密码是空的）。
# 这个脚本把「凭据文件 → 真实可打开」这条链固化成可执行断言。
set -u
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home}"

REPO=$(cd "$(dirname "$0")/.." && pwd)
CRED="${1:-$HOME/Desktop/阅读App-签名凭据.txt}"
KS="$REPO/keystore/yuedu-reader.jks"

[ -f "$CRED" ] || { echo "FAIL: 凭据文件不存在: $CRED" >&2; exit 1; }
[ -f "$KS" ]   || { echo "FAIL: keystore 不存在: $KS" >&2; exit 1; }

PW=$(python3 -c "
import re,sys
s=open(sys.argv[1],encoding='utf-8').read()
m=re.search(r'^keystore 密码：(\S+)\$', s, re.M)
print(m.group(1) if m else '')
" "$CRED")

[ -n "$PW" ] || { echo "FAIL: 凭据文件里取不到密码（为空？）" >&2; exit 1; }

OUT=$("$JAVA_HOME/bin/keytool" -list -keystore "$KS" -storepass "$PW" 2>&1)
if printf '%s' "$OUT" | grep -q "yuedu-reader"; then
  echo "VERDICT: PASS  (凭据文件里的密码可打开 keystore，${#PW} 位)"
  exit 0
else
  echo "FAIL: 密码打不开 keystore" >&2
  printf '%s\n' "$OUT" | head -3 >&2
  exit 1
fi
