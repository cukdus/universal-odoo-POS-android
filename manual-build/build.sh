#!/bin/bash
# Manual debug build for SaJa POS (no Gradle).
#
# Why this exists: the Gradle daemon cannot run in this VM — its
# client<->daemon protocol is raw TCP on loopback, which the sandbox
# blocks ("Other TCP connections is turned off for this assistant").
# This script reproduces what `gradlew assembleDebug` does, step by
# step, with the same tools Gradle would call:
#   aapt2 compile/link  ->  kotlinc  ->  d8  ->  zipalign  ->  apksigner
# The Gradle project in this repo stays the canonical definition for a
# normal dev machine; this script is the verification path here.
set -euo pipefail

PROJECT="$(cd "$(dirname "$0")/.." && pwd)"
SDK=/home/hatch/.local/android-sdk
JDK=/home/hatch/.local/jdk-17
KOTLINC=/home/hatch/.local/kotlinc
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
APP="$PROJECT/app"
OUT="$APP/build/outputs/apk/debug"
WORK="$PROJECT/manual-build/work"

export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"

rm -rf "$WORK"
mkdir -p "$WORK/classes" "$WORK/r" "$OUT"

echo "== 1. aapt2 compile (resources) =="
"$BT/aapt2" compile --dir "$APP/src/main/res" -o "$WORK/res.zip"

echo "== 2. aapt2 link (manifest + resources -> base APK + R.java) =="
"$BT/aapt2" link -o "$WORK/base.apk" \
    -I "$PLATFORM" \
    --manifest "$APP/src/main/AndroidManifest.xml" \
    --min-sdk-version 26 --target-sdk-version 34 \
    --version-code 5 --version-name 0.4.1 \
    "$WORK/res.zip" \
    --java "$WORK/r" --auto-add-overlay

# Dependency JARs fetched with curl (manual-build/deps) — Gradle
# dependency resolution cannot run in this VM (see BUILD_ENV.md).
# OkHttp 4.12.0 + okio-jvm 3.6.0 + annotations 13.0; kotlin-stdlib
# ships with the Kotlin compiler distribution.
DEPS="$PROJECT/manual-build/deps"
CP="$PLATFORM:$KOTLINC/lib/kotlin-stdlib.jar:$DEPS/okhttp-4.12.0.jar:$DEPS/okio-jvm-3.6.0.jar:$DEPS/annotations-13.0.jar"

echo "== 3. kotlinc (sources + R.java -> classes) =="
find "$APP/src/main/java" -name '*.kt' > "$WORK/sources.txt"
"$KOTLINC/bin/kotlinc" -jvm-target 17 \
    -cp "$CP" \
    -d "$WORK/classes" \
    @"$WORK/sources.txt" \
    "$WORK/r/id/distrosaja/pos/R.java"

echo "== 4. d8 (classes + deps -> dex) =="
(cd "$WORK/classes" && "$JDK/bin/jar" cf "$WORK/classes.jar" .)
mkdir -p "$WORK/dex"
"$BT/d8" --lib "$PLATFORM" --output "$WORK/dex" \
    "$WORK/classes.jar" \
    "$KOTLINC/lib/kotlin-stdlib.jar" \
    "$DEPS/okhttp-4.12.0.jar" \
    "$DEPS/okio-jvm-3.6.0.jar" \
    "$DEPS/annotations-13.0.jar"
cp "$WORK/dex/classes.dex" "$WORK/classes.dex"

echo "== 5. add dex to APK =="
python3 - "$WORK" << 'PY'
import sys, zipfile
work = sys.argv[1]
with zipfile.ZipFile(f"{work}/base.apk", "a", zipfile.ZIP_DEFLATED) as z:
    z.write(f"{work}/classes.dex", "classes.dex", compress_type=zipfile.ZIP_STORED)
print("classes.dex added")
PY

echo "== 6. debug keystore (generated once) =="
KS="$PROJECT/manual-build/debug.keystore"
if [ ! -f "$KS" ]; then
    "$JDK/bin/keytool" -genkeypair -noprompt \
        -keystore "$KS" -alias androiddebugkey \
        -storepass android -keypass android \
        -dname "CN=Android Debug,O=Android,C=US" \
        -keyalg RSA -keysize 2048 -validity 10000
fi

echo "== 7. zipalign + apksigner =="
"$BT/zipalign" -f 4 "$WORK/base.apk" "$WORK/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android \
    --key-pass pass:android --ks-key-alias androiddebugkey \
    --out "$OUT/app-debug.apk" "$WORK/aligned.apk"
"$BT/apksigner" verify "$OUT/app-debug.apk"

echo "== DONE =="
ls -lh "$OUT/app-debug.apk"
"$BT/aapt2" dump badging "$OUT/app-debug.apk" | head -5
