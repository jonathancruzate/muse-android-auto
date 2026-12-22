#!/bin/bash
# Build Muse for Android Auto (Android Auto media app) from source.
# Toolchain: meta-muse-widget tools/sdk (build-tools 35.0.0, platform
# android-35), used READ-ONLY for compilation, + Temurin JDK 21.
# No emulator is touched by this build.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-$HOME/workspace/meta-muse-widget/tools/sdk}"
export JAVA_HOME="$HOME/workspace/custom-skills/local-rea/tools/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
KS="keystore/musedrive.keystore"
KS_PASS_FILE="keystore/keystore-password.txt"
VERSION_CODE=26
VERSION_NAME="2.8.0"

# --- v2.5.5: DYNAMIC album art -------------------------------------
# The source tree bundles ONLY a generic, non-person placeholder as
# res/drawable-nodpi/album_art.jpg — never any specific user's Muse
# avatar. At runtime the app prefers a user-chosen avatar image in
# app-private storage (see MuseAvatar.java / MainActivity's picker).
#
# Optional PERSONALIZED BUILD (the agent lane): set MUSE_AVATAR_FILE
# to a jpg/png/webp holding YOUR user's Muse avatar and this build —
# and only this build — bundles that image as the album art:
#     MUSE_AVATAR_FILE=/path/to/avatar.webp ./build.sh
# This is how a Muse agent building for its own user injects that
# user's active avatar without ever committing a personal image.
# The generic source file is restored when the build exits, on
# success OR failure (EXIT trap below) — verify afterwards with
# `md5sum res/drawable-nodpi/album_art.jpg` if in doubt.
ART_FILE="res/drawable-nodpi/album_art.jpg"
ART_BACKUP=""
restore_art() {
  if [ -n "$ART_BACKUP" ] && [ -f "$ART_BACKUP" ]; then
    cp "$ART_BACKUP" "$ART_FILE" || true
    rm -f "$ART_BACKUP" || true
  fi
}
trap restore_art EXIT
if [ -n "${MUSE_AVATAR_FILE:-}" ]; then
  if [ ! -f "$MUSE_AVATAR_FILE" ]; then
    echo "FATAL: MUSE_AVATAR_FILE does not exist: $MUSE_AVATAR_FILE"
    exit 1
  fi
  ART_BACKUP="$(mktemp /tmp/muse-generic-art-XXXXXX.jpg)"
  cp "$ART_FILE" "$ART_BACKUP"
  echo "== personalized build: injecting MUSE_AVATAR_FILE as album art (this build only; generic source restored on exit) =="
  MUSE_AVATAR_FILE="$MUSE_AVATAR_FILE" MUSE_ART_FILE="$ART_FILE" python3 - << 'PY'
import os
from PIL import Image
src = Image.open(os.environ["MUSE_AVATAR_FILE"]).convert("RGB")
side = min(src.size)
x = (src.size[0] - side) // 2
y = (src.size[1] - side) // 2
src.crop((x, y, x + side, y + side)).resize((512, 512), Image.LANCZOS).save(
    os.environ["MUSE_ART_FILE"], quality=90)
print("personalized album art written from", os.environ["MUSE_AVATAR_FILE"])
PY
fi
# --- end dynamic album art ------------------------------------------

rm -rf build
mkdir -p build/gen build/classes build/dex keystore res/raw

if [ ! -f "$KS" ]; then
  PASS="$(openssl rand -base64 24 | tr -d '/+=' | head -c 24)"
  echo "$PASS" > "$KS_PASS_FILE"
  chmod 600 "$KS_PASS_FILE"
  keytool -genkeypair -keystore "$KS" -alias musedrive -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=Muse Drive, O=JonathanCruzate, C=US" 2>/dev/null
  echo "keystore created"
fi
PASS="$(cat "$KS_PASS_FILE")"

echo "== silent loop (5s, 8kHz mono PCM) =="
python3 - << 'PY'
import struct
sr = 8000
frames = b"\x00\x00" * sr * 5
with open("res/raw/silence.wav", "wb") as f:
    f.write(b"RIFF" + struct.pack("<I", 36 + len(frames)) + b"WAVE")
    f.write(b"fmt " + struct.pack("<IHHIIHH", 16, 1, 1, sr, sr * 2, 2, 16))
    f.write(b"data" + struct.pack("<I", len(frames)) + frames)
print("silence.wav written", 44 + len(frames), "bytes")
PY

echo "== aapt2 compile =="
find res -type f | sort > build/res-files.txt
"$BT/aapt2" compile --dir res -o build/res.zip

echo "== aapt2 link =="
"$BT/aapt2" link -o build/unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 29 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  build/res.zip

echo "== androidx libs (v2.2.0: MediaBrowserServiceCompat) =="
# Pinned AndroidX artifacts, fetched from Google's Maven repo if absent.
# AARs are unzipped and their classes.jar used for javac + d8.
mkdir -p libs build/libsjar
fetch() { # $1 = maven path, $2 = local name
  if [ ! -f "libs/$2" ]; then
    curl -sL --max-time 60 -o "libs/$2" "https://dl.google.com/dl/android/maven2/$1"
  fi
}
fetch "androidx/media/media/1.7.0/media-1.7.0.aar" media-1.7.0.aar
fetch "androidx/core/core/1.13.1/core-1.13.1.aar" core-1.13.1.aar
fetch "androidx/versionedparcelable/versionedparcelable/1.1.1/versionedparcelable-1.1.1.aar" versionedparcelable-1.1.1.aar
fetch "androidx/annotation/annotation/1.8.2/annotation-1.8.2.jar" annotation-1.8.2.jar
# v2.3.2 ROOT-CAUSE FIX: the versions below are pinned to the last
# pre-Kotlin-Multiplatform artifacts (and the exact versions media
# 1.7.0 / core 1.13.1 declare in their own POMs). The previously
# fetched collection-1.4.5.jar and lifecycle-common-2.8.4.jar are
# KMP *metadata* jars — they contain .knm files and ZERO .class
# files — so d8 silently dexed nothing from them, and the shipped
# APK referenced androidx.collection.ArrayMap without defining it.
# MediaBrowserServiceCompat.<init> creates an ArrayMap, so EVERY
# DriveMediaService instantiation died with NoClassDefFoundError
# before onCreate — the v2.2.0 "won't open" crash and the v2.3.x
# "crashing frequently" loop (proven by the on-device CrashLog
# trace captured 2026-11-01, Jonathan's screenshot 14:54 EST).
# A raw curl does NOT follow Gradle module-metadata redirects to
# the -android variants; never fetch a bare *.jar for an androidx
# artifact that has gone KMP. The fetch guard below fails the
# build if a runtime library ever arrives empty again.
fetch "androidx/collection/collection/1.2.0/collection-1.2.0.jar" collection-1.2.0.jar
fetch "androidx/lifecycle/lifecycle-common/2.6.2/lifecycle-common-2.6.2.jar" lifecycle-common-2.6.2.jar
fetch "androidx/lifecycle/lifecycle-runtime/2.6.2/lifecycle-runtime-2.6.2.aar" lifecycle-runtime-2.6.2.aar
fetch "androidx/interpolator/interpolator/1.0.0/interpolator-1.0.0.aar" interpolator-1.0.0.aar
fetch "androidx/arch/core/core-common/2.2.0/core-common-2.2.0.jar" core-common-2.2.0.jar
fetch "androidx/arch/core/core-runtime/2.2.0/core-runtime-2.2.0.aar" core-runtime-2.2.0.aar
fetch "androidx/concurrent/concurrent-futures/1.1.0/concurrent-futures-1.1.0.jar" concurrent-futures-1.1.0.jar
# Fetch guard: every runtime library must contain real classes.
# (annotation-*.jar is compile-only and exempt: androidx
# annotations are CLASS-retention and never resolved at runtime.)
for jar in libs/collection-*.jar libs/lifecycle-common-*.jar libs/core-common-*.jar libs/concurrent-futures-*.jar; do
  n=$(unzip -l "$jar" | grep -c '\.class' || true)
  if [ "$n" -eq 0 ]; then echo "FATAL: $jar contains 0 .class files (KMP metadata jar?) — refusing to build"; exit 1; fi
done
for aar in media core versionedparcelable lifecycle-runtime interpolator core-runtime; do
  jar=$(ls libs/${aar}-*.aar | head -1)
  name=$(basename "$jar" .aar)
  if [ ! -f "build/libsjar/${name}-classes.jar" ]; then
    unzip -o -q "$jar" classes.jar -d "build/libsjar/${name}"
    mv "build/libsjar/${name}/classes.jar" "build/libsjar/${name}-classes.jar"
  fi
done
for jar in build/libsjar/*-classes.jar; do
  n=$(unzip -l "$jar" | grep -c '\.class' || true)
  if [ "$n" -eq 0 ]; then echo "FATAL: $jar contains 0 .class files — refusing to build"; exit 1; fi
done
# v2.7.0 optional Shizuku boost: vendored official
# dev.rikka.shizuku 13.1.5 artifacts (Maven Central), house
# pattern from Device Assistance v1.57.0: AAR+POM in libs-src/,
# extracted classes.jar in libs/ (local-only build input, like
# the keystore). No AndroidX added (annotation only, already
# vendored above). A clean checkout fetches the AARs from Maven
# Central and verifies them against the pinned SHA-256 below
# before extracting; a hash mismatch fails the build.
# AAR SHA-256: api 4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b,
# provider b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3,
# aidl 33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963,
# shared 4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635.
# Extracted jar SHA-256: api 4315fcd853f487321548be5a997749fe43105fa29aaaa6f6e7a8cdc958a38357,
# provider 35aee86b938cb8d06b315c9d73c30f41ec7cfdc10009a5de83733bc5c4db5051,
# aidl 584945c98f21b0c4e3ccdb74b51528f89852174c30bb2a4786c43a8ca456e496,
# shared 8557b8c715d374f8da18e148ca5b971d1c7435e91447e6d4f7664403c7328760.
mkdir -p libs-src
fetch_shizuku() { # $1 = artifact, $2 = pinned AAR sha256
  if [ ! -f "libs-src/shizuku-$1-13.1.5.aar" ]; then
    curl -sL --max-time 60 -o "libs-src/shizuku-$1-13.1.5.aar" \
      "https://repo1.maven.org/maven2/dev/rikka/shizuku/$1/13.1.5/$1-13.1.5.aar"
    curl -sL --max-time 60 -o "libs-src/shizuku-$1-13.1.5.pom" \
      "https://repo1.maven.org/maven2/dev/rikka/shizuku/$1/13.1.5/$1-13.1.5.pom" || true
  fi
  actual=$(sha256sum "libs-src/shizuku-$1-13.1.5.aar" | cut -d' ' -f1)
  if [ "$actual" != "$2" ]; then
    echo "FATAL: shizuku-$1-13.1.5.aar SHA-256 $actual != pinned $2"
    exit 1
  fi
  if [ ! -f "libs/shizuku-$1-13.1.5.jar" ]; then
    unzip -o -q "libs-src/shizuku-$1-13.1.5.aar" classes.jar -d "build/libsjar/shizuku-$1"
    mv "build/libsjar/shizuku-$1/classes.jar" "libs/shizuku-$1-13.1.5.jar"
  fi
  n=$(unzip -l "libs/shizuku-$1-13.1.5.jar" | grep -c '\.class' || true)
  if [ "$n" -eq 0 ]; then echo "FATAL: libs/shizuku-$1-13.1.5.jar contains 0 .class files"; exit 1; fi
}
fetch_shizuku api 4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b
fetch_shizuku provider b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3
fetch_shizuku aidl 33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963
fetch_shizuku shared 4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635
SHIZUKU_JARS=$(ls libs/shizuku-*-13.1.5.jar | tr '\n' ':')
CP_LIBS=$(ls build/libsjar/*-classes.jar libs/annotation-*.jar libs/collection-*.jar libs/lifecycle-common-*.jar libs/core-common-*.jar libs/concurrent-futures-*.jar | tr '\n' ':')$SHIZUKU_JARS
DEX_LIBS="$(ls build/libsjar/*-classes.jar libs/collection-*.jar libs/lifecycle-common-*.jar libs/core-common-*.jar libs/concurrent-futures-*.jar) $(ls libs/shizuku-*-13.1.5.jar)"

echo "== javac =="
find src build/gen -name "*.java" > build/sources.txt
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -cp "$CP_LIBS" -d build/classes @build/sources.txt

echo "== d8 =="
"$BT/d8" --release --min-api 29 --lib "$ANDROID_JAR" --output build/dex $(find build/classes -name "*.class") $DEX_LIBS

echo "== dex completeness guard (v2.3.2) =="
# Fail the build if the dex REFERENCES any androidx class it does
# not DEFINE (androidx.annotation exempt — never resolved at
# runtime). This is the exact defect that shipped in v2.2.0–v2.3.1
# (ArrayMap referenced, never defined, NoClassDefFoundError in
# MediaBrowserServiceCompat.<init>); it must never ship again.
"$BT/dexdump" -f build/dex/classes.dex | grep "Class descriptor" | sed "s/.*: *//; s/'//g" | sort -u > build/defined.txt
# Exempt: androidx.annotation (never resolved at runtime) and
# library R classes (Landroidx/.../R$*;) — resource stubs for
# library-internal layouts this app never inflates (it uses no
# NotificationCompat / ComponentActivity code paths, and the raw
# build links no library resources, so those paths are unusable
# by construction, with or without the stub).
strings build/dex/classes.dex | grep -oE "Landroidx/[a-zA-Z0-9/\$_]+;" | grep -v "^Landroidx/annotation/" | grep -vE "/R\\\$[^;]*;|/R;" | sort -u > build/referenced.txt
missing=$(comm -23 build/referenced.txt build/defined.txt)
if [ -n "$missing" ]; then
  echo "FATAL: dex references androidx classes it does not define:"
  echo "$missing"
  exit 1
fi
echo "dex guard OK: all referenced androidx classes are defined"
# v2.7.0: the Shizuku client classes must be DEFINED in the dex,
# not merely referenced (same defect class as the v2.2.0
# ArrayMap crash, applied to the boost libraries).
for libcls in "Lrikka/shizuku/Shizuku;" "Lrikka/shizuku/ShizukuProvider;"; do
  grep -q "^$libcls" build/defined.txt \
    || { echo "FATAL: library class $libcls missing from dex"; exit 1; }
done
echo "dex guard OK: Shizuku client classes defined"

echo "== package dex =="
(cd build/dex && zip -q ../unsigned.apk classes.dex)

echo "== zipalign + sign =="
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --out "Muse-Android-Auto-$VERSION_NAME.apk" build/aligned.apk
"$BT/apksigner" verify --print-certs "Muse-Android-Auto-$VERSION_NAME.apk" | head -3
ls -la "Muse-Android-Auto-$VERSION_NAME.apk"
