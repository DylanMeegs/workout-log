#!/usr/bin/env bash
# Bouwt de Android-app met alleen de Android SDK, zonder Gradle. Gebruik: bouw.sh <bronmap> <uitvoer.apk>
# Het resultaat is nog niet ondertekend.
set -euo pipefail
src=$(realpath "$1"); out=$(realpath -m "$2")
sdk=${ANDROID_HOME:?ANDROID_HOME ontbreekt}
tools="$sdk/build-tools/$(ls "$sdk/build-tools" | sort -V | tail -1)"
jar="$sdk/platforms/android-34/android.jar"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/gen" "$tmp/classes" "$tmp/dex" "$(dirname "$out")"
res=()
if [ -d "$src/res" ]; then "$tools/aapt2" compile --dir "$src/res" -o "$tmp/res.zip"; res=("$tmp/res.zip"); fi
"$tools/aapt2" link -I "$jar" --manifest "$src/AndroidManifest.xml" --java "$tmp/gen" -o "$tmp/app.apk" ${res[@]+"${res[@]}"}
find "$src/src" "$tmp/gen" -name '*.java' > "$tmp/files"
javac -nowarn -Xlint:-options --release 11 -cp "$jar" -d "$tmp/classes" @"$tmp/files"
"$tools/d8" --release --min-api 29 --lib "$jar" --output "$tmp/dex" $(find "$tmp/classes" -name '*.class')
(cd "$tmp/dex" && zip -q "$tmp/app.apk" classes.dex)
"$tools/zipalign" -f -p 4 "$tmp/app.apk" "$out"
echo "gebouwd: $out"
