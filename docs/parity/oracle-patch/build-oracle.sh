#!/bin/bash
set -euo pipefail
rm -rf /tmp/oracle-build
cp -R /tmp/ref/legado-master /tmp/oracle-build
cd /tmp/oracle-build
patch -p0 < /Users/mac/Desktop/AI/阅读软件/docs/parity/oracle-patch/minSdk26.patch
JAVA_HOME="$HOME/.local/share/jdks/jdk-21.0.13.1+2/Contents/Home" bash ./gradlew :app:assembleDebug
shasum -a 256 app/build/outputs/apk/app/debug/*.apk
