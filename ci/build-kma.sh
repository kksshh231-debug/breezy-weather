#!/usr/bin/env bash
# 기상청(KMA)·에어코리아 소스가 들어간 Breezy Weather 디버그 APK를 빌드한다.
# CI 러너에 미리 설치된 Android SDK를 쓰고, 필요한 패키지/라이선스만 보충한다.
set -euo pipefail

export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/cmdline-tools/16.0/bin:$ANDROID_HOME/platform-tools:$PATH"

if command -v sdkmanager > /dev/null 2>&1; then
  yes | sdkmanager --licenses > /dev/null 2>&1 || true
  # compileSdk 37(마이너 2) 기준. 패키지 이름이 없으면 다음 후보를 시도하고,
  # 그래도 없으면 AGP가 라이선스를 확인한 뒤 자동으로 내려받는다.
  sdkmanager --install "platform-tools" "platforms;android-37.2" "build-tools;37.0.0" || \
    sdkmanager --install "platform-tools" "platforms;android-37" "build-tools;36.0.0" || true
  sdkmanager --list_installed 2> /dev/null | head -40 || true
fi

./gradlew testBasicDebugUnitTest assembleBasicDebug --no-daemon --stacktrace

# ABI별로 쪼개진 APK가 5개(합계 190MB)라 아티팩트가 너무 크다.
# 휴대폰(arm64-v8a)용 한 개만 남기고 나머지는 지운다.
APK_DIR=app/build/outputs/apk/basic/debug
KEEP=$(ls "$APK_DIR"/*arm64-v8a*.apk 2> /dev/null | head -1 || true)
if [ -z "$KEEP" ]; then
  KEEP=$(ls "$APK_DIR"/*universal*.apk 2> /dev/null | head -1 || true)
fi
if [ -n "$KEEP" ]; then
  for apk in "$APK_DIR"/*.apk; do
    if [ "$apk" != "$KEEP" ]; then rm -f "$apk"; fi
  done
fi
ls -l "$APK_DIR"
