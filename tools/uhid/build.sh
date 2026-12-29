#!/usr/bin/env bash
# Builds the tiny fast-input helper (UHID mouse + keyboard) into a dex file.
# Usage: tools/uhid/build.sh [output.dex]
set -euo pipefail
here="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
out="${1:-$here/omarchy-uhid.dex}"
sdk="${ANDROID_HOME:-$HOME/sdk}"
jar="$(ls "$sdk"/platforms/android-*/android.jar | sort -V | tail -1)"
d8="$(ls "$sdk"/build-tools/*/d8 | sort -V | tail -1)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
javac -source 8 -target 8 -nowarn -cp "$jar" -d "$tmp" "$here/UhidServer.java"
"$d8" --output "$tmp" --min-api 36 --lib "$jar" "$tmp"/UhidServer*.class
cp "$tmp/classes.dex" "$out"
echo "built $out ($(stat -c%s "$out") bytes)"
