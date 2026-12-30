#!/usr/bin/env bash
# 一键构建手环端 RPK 与安卓端 APK，产物统一输出到 dist/。
# 用法：
#   bash scripts/build.sh              # 两端都构建
#   bash scripts/build.sh --band-only  # 只构建 RPK
#   bash scripts/build.sh --phone-only # 只构建 APK
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUILD_BAND=1
BUILD_PHONE=1
for arg in "$@"; do
  case "$arg" in
    --band-only) BUILD_PHONE=0 ;;
    --phone-only) BUILD_BAND=0 ;;
    *) echo "未知参数：$arg" >&2; exit 1 ;;
  esac
done

# Java
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/java" ]; then
  if [ -x "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java" ]; then
    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  fi
fi
# Android SDK
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

mkdir -p "$ROOT/dist"

if [ "$BUILD_BAND" -eq 1 ]; then
  echo "== 手环端 RPK =="
  cd "$ROOT/band"
  if [ ! -d node_modules/aiot-toolkit ]; then
    npm install --ignore-scripts --no-bin-links --no-audit --no-fund \
      --registry=https://registry.npmmirror.com
  fi
  rm -f dist/*.rpk 2>/dev/null || true
  npm run release
  RPK="$(ls dist/*.rpk 2>/dev/null | head -1)"
  if [ -z "$RPK" ]; then
    echo "没有找到 RPK 产物" >&2
    exit 1
  fi
  cp -f "$RPK" "$ROOT/dist/$(basename "$RPK")"
  echo "RPK: $(basename "$RPK")"
fi

if [ "$BUILD_PHONE" -eq 1 ]; then
  echo "== 安卓端 APK =="
  cd "$ROOT/phone"
  if [ ! -f local.properties ] && [ -n "${ANDROID_HOME:-}" ]; then
    echo "sdk.dir=$ANDROID_HOME" > local.properties
  fi
  if [ -n "${GRADLE:-}" ]; then
    GRADLE="$GRADLE"
  elif [ -x ./gradlew ]; then
    GRADLE="./gradlew"
  else
    GRADLE="gradle"
  fi
  "$GRADLE" assembleRelease --no-daemon
  APK="app/build/outputs/apk/release/app-release.apk"
  if [ ! -f "$APK" ]; then
    echo "没有找到 APK 产物" >&2
    exit 1
  fi
  cp -f "$APK" "$ROOT/dist/traffic-band-light.apk"
  echo "APK: traffic-band-light.apk"
fi

echo
echo "== 产物 =="
ls -lh "$ROOT/dist"
