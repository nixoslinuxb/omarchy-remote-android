#!/usr/bin/env bash
# İmzalı APK
#
# Şifre ekrana yazılmaz (read -s) ve dosyada kalmaz: geçici keystore.properties
# betik biterken trap ile silinir. Çıktı: ~/Apps/org.omarchyremote-1.0.2.apk
set -euo pipefail

cd "$(dirname "$0")"
export ANDROID_HOME=${ANDROID_HOME:-$HOME/sdk}

VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)
[ -n "$VERSION" ] || { echo "HATA: sürüm app/build.gradle.kts'ten okunamadı" >&2; exit 1; }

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
cp "$APK" "$HOME/Apps/org.omarchyremote-$VERSION.apk"
echo "Yazıldı: $HOME/Apps/org.omarchyremote-$VERSION.apk"

"$ANDROID_HOME"/build-tools/*/apksigner verify --print-certs \
    "$HOME/Apps/org.omarchyremote-$VERSION.apk" 2>/dev/null | grep -E "SHA-256|DN"
