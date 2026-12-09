#!/usr/bin/env bash
# İmzalı APK'yı GitHub Releases'e yükler.
#
# Ön koşul: ~/Apps/org.omarchyremote-1.0.2.apk hazır ve proje release anahtarıyla
# imzalanmış olmalı. Betik önce imzayı doğrular, yanlış anahtarla imzalanmış bir
# APK'yı yayınlamaz (kurulu sürümün üzerine kurulamaz, kullanıcıyı kilitler).
set -euo pipefail

VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)
[ -n "$VERSION" ] || { echo "HATA: sürüm app/build.gradle.kts'ten okunamadı" >&2; exit 1; }
TAG=v$VERSION
APK=$HOME/Apps/org.omarchyremote-$VERSION.apk
REPO=nixoslinuxb/omarchy-remote-android
EXPECTED=f3abadc6e264ea7c205ab3058a8b8f9f3711b7e925985d38b837b29a755cc29f

cd "$(dirname "$0")"

[ -f "$APK" ] || { echo "HATA: $APK yok. Önce ./imzala.sh çalıştır." >&2; exit 1; }

APKSIGNER=$(ls -d "$HOME"/sdk/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)
got=$("$APKSIGNER" verify --print-certs "$APK" 2>/dev/null \
    | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
if [ "$got" != "$EXPECTED" ]; then
    echo "HATA: APK beklenen anahtarla imzalı değil." >&2
    echo "  beklenen: $EXPECTED" >&2
    echo "  bulunan : ${got:-imzasız}" >&2
    exit 1
fi
echo "İmza doğru: $got"

git rev-parse --verify "$TAG" >/dev/null || { echo "HATA: $TAG etiketi yok" >&2; exit 1; }

if gh release view "$TAG" -R "$REPO" >/dev/null 2>&1; then
    echo "$TAG sürümü var, APK güncelleniyor"
    gh release upload "$TAG" "$APK" -R "$REPO" --clobber
else
    gh release create "$TAG" "$APK" \
        -R "$REPO" \
        --title "Omarchy Remote $VERSION (Android)" \
        --notes-file "${NOTES:-RELEASE-$VERSION.md}"
fi

gh release view "$TAG" -R "$REPO" --json url,assets \
    -q '.url, (.assets[] | "  " + .name + "  " + (.size|tostring) + " bayt")'
