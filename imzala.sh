#!/usr/bin/env bash
# İmzalı 1.0.2 APK'sını üretir, sonra keystore.properties'i siler.
#
# Şifre ekrana yazılmaz (read -s) ve dosyada kalmaz: geçici keystore.properties
# betik biterken trap ile silinir. Çıktı: ~/Apps/org.omarchyremote-1.0.2.apk
set -euo pipefail

cd "$(dirname "$0")"
export ANDROID_HOME=${ANDROID_HOME:-$HOME/sdk}

KEYSTORE=keystore/omarchy-remote.jks
PROPS=keystore.properties

[ -f "$KEYSTORE" ] || { echo "HATA: $KEYSTORE yok" >&2; exit 1; }

cleanup() { rm -f "$PROPS"; }
trap cleanup EXIT

read -r -s -p "Keystore şifresi (omarchy-remote.jks): " PASS
echo

cat > "$PROPS" <<EOF
storeFile=$KEYSTORE
storePassword=$PASS
keyAlias=omarchy-remote
keyPassword=$PASS
EOF

unset PASS

./gradlew --quiet :app:assembleRelease -Pomarchy.requireSigning

APK=app/build/outputs/apk/release/app-release.apk
[ -f "$APK" ] || { echo "HATA: imzalı APK üretilmedi" >&2; exit 1; }

mkdir -p "$HOME/Apps"
cp "$APK" "$HOME/Apps/org.omarchyremote-1.0.2.apk"
echo "Yazıldı: $HOME/Apps/org.omarchyremote-1.0.2.apk"

"$ANDROID_HOME"/build-tools/*/apksigner verify --print-certs \
    "$HOME/Apps/org.omarchyremote-1.0.2.apk" 2>/dev/null | grep -E "SHA-256|DN"
