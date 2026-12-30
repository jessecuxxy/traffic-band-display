#!/usr/bin/env bash
# 生成 APK 与 RPK 共用的签名材料。
#
# interconnect 要求两端的包名完全一致，并且证书同源：
#   APK: com.trafficband.light / phone/keystore/trafficband.p12
#   RPK: com.trafficband.light / band/sign/{debug,release}/{private,certificate}.pem
#
# 已有 keystore 时默认复用；只有明确 --force 才会生成新的一套。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STORE="$ROOT/phone/keystore/trafficband.p12"
PROPS="$ROOT/phone/keystore.properties"
ALIAS="trafficband"
FORCE=0
[ "${1:-}" = "--force" ] && FORCE=1

KEYTOOL="keytool"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/keytool" ]; then
  KEYTOOL="$JAVA_HOME/bin/keytool"
fi
if [ ! -x "$KEYTOOL" ] && [ -x "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool" ]; then
  KEYTOOL="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"
fi
command -v "$KEYTOOL" >/dev/null 2>&1 || {
  echo "找不到 keytool，请安装 JDK 17+ 或设置 JAVA_HOME" >&2
  exit 1
}
command -v openssl >/dev/null 2>&1 || {
  echo "找不到 openssl" >&2
  exit 1
}

PASS="${TRAFFICBAND_PASS:-}"
if [ -z "$PASS" ] && [ -f "$PROPS" ] && [ "$FORCE" -eq 0 ]; then
  PASS="$(grep -E '^store\.password=' "$PROPS" | head -1 | cut -d= -f2- || true)"
fi
GENERATED=0
if [ -z "$PASS" ]; then
  PASS="$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 20)"
  GENERATED=1
fi

mkdir -p "$(dirname "$STORE")"
if [ -f "$STORE" ] && [ "$FORCE" -eq 1 ]; then
  mv "$STORE" "$STORE.bak.$(date +%Y%m%d%H%M%S)"
  echo "旧 keystore 已备份"
fi

if [ ! -f "$STORE" ]; then
  echo "生成 keystore…"
  "$KEYTOOL" -genkeypair -noprompt \
    -storetype PKCS12 -keystore "$STORE" -alias "$ALIAS" \
    -keyalg RSA -keysize 2048 -sigalg SHA384withRSA -validity 3650 \
    -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=TrafficBand" >/dev/null
  echo "  已生成 $STORE"
else
  echo "复用已有 keystore：$STORE"
fi

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

openssl pkcs12 -in "$STORE" -nodes -passin "pass:$PASS" -out "$TMP/all.pem" 2>/dev/null || {
  echo "导出失败：keystore 密码不对？用 TRAFFICBAND_PASS=你的密码 或 --force 重建" >&2
  exit 1
}
awk '/-----BEGIN (PRIVATE KEY|ENCRYPTED PRIVATE KEY)-----/,/-----END (PRIVATE KEY|ENCRYPTED PRIVATE KEY)-----/' \
  "$TMP/all.pem" > "$TMP/private.pem"
awk '/-----BEGIN CERTIFICATE-----/,/-----END CERTIFICATE-----/' "$TMP/all.pem" > "$TMP/certificate.pem"
[ -s "$TMP/private.pem" ] && [ -s "$TMP/certificate.pem" ] || {
  echo "未能从 keystore 提取私钥或证书" >&2
  exit 1
}

mkdir -p "$ROOT/band/sign/debug" "$ROOT/band/sign/release"
cp "$TMP/private.pem" "$ROOT/band/sign/debug/private.pem"
cp "$TMP/certificate.pem" "$ROOT/band/sign/debug/certificate.pem"
cp "$TMP/private.pem" "$ROOT/band/sign/release/private.pem"
cp "$TMP/certificate.pem" "$ROOT/band/sign/release/certificate.pem"
echo "已导出 band/sign/{debug,release}/{private,certificate}.pem"

cat > "$PROPS" <<EOF
# 由 scripts/gen-signing.sh 生成，请勿提交或公开分享
store.file=keystore/trafficband.p12
store.password=$PASS
key.alias=$ALIAS
key.password=$PASS
EOF
chmod 600 "$PROPS" 2>/dev/null || true
echo "已写入 phone/keystore.properties"
if [ "$GENERATED" -eq 1 ]; then
  echo "本次生成的 keystore 密码：$PASS"
fi
echo
echo "下一步：bash scripts/build.sh"
echo "换签名后 APK 与 RPK 都必须卸载重装；RPK 还要把 versionCode 加 1。"
