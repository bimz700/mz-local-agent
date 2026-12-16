#!/usr/bin/env bash
# Build manual tanpa Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Toolchain dicari di ~/workspace/tools (bisa dioverride lewat env).
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-sdk}"
NDK="${ANDROID_NDK_HOME:-$HOME/workspace/tools/android-ndk-r26d}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
# Varian (satu source, dua APK; v1.6 = Mz Local Agent, keyboard + chat local background):
#   VARIANT=legacy -> package com.budi.aichat, label "AI Chat Semua Mode"
#                     (update jembatan ekspor, menimpa v0.7)
#   VARIANT=mz     -> package com.mz.agent, label "Mz Local Agent"
#                     (aplikasi baru, ikon Mz, kategori Backup ekspor/impor)
VARIANT="${VARIANT:-mz}"
case "$VARIANT" in
  legacy) PKG="com.budi.aichat"; LABEL="AI Chat Semua Mode"; ICON="@drawable/ic_launcher"
          DEFAULT_OUT="$HOME/workspace/your_files/ai-chat-apk/1-update-lama-ekspor-v0.8.apk" ;;
  mz)     PKG="com.mz.agent"; LABEL="Mz Local Agent"; ICON="@mipmap/ic_launcher"
          DEFAULT_OUT="$HOME/workspace/your_files/ai-chat-apk/MzLocalAgent-v1.8.10.apk" ;;
  *) echo "VARIANT tidak dikenal: $VARIANT (legacy|mz)"; exit 1 ;;
esac
OUT="${OUT:-$DEFAULT_OUT}"
echo "== Varian $VARIANT: package $PKG, label $LABEL =="

mkdir -p build/gen build/classes build/dex native-libs/arm64-v8a "$(dirname "$OUT")"

# --- Native (llama.cpp) : hanya bila diminta eksplisit ---
if [ "${BUILD_NATIVE:-0}" = "1" ]; then
  echo "== Build native llama.cpp (arm64-v8a) =="
  cmake -S native -B build/native \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
    -DCMAKE_BUILD_TYPE=Release
  cmake --build build/native -j2
  # Semua .so: JNI + llama/ggml + varian backend CPU (dotprod/fp16/i8mm/SVE)
  rm -f native-libs/arm64-v8a/*.so
  find build/native -name '*.so' -exec cp {} native-libs/arm64-v8a/ \;
  ls -lh native-libs/arm64-v8a/
  "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" \
    native-libs/arm64-v8a/*.so || true
fi

echo "== aapt2 compile+link =="
# Manifest + res per varian (ikon Mz untuk varian mz)
sed -e "s/__PACKAGE__/$PKG/g" -e "s/__LABEL__/$LABEL/g" -e "s|__ICON__|$ICON|g" \
  AndroidManifest.xml > build/AndroidManifest.xml
rm -rf build/res-variant && cp -r res build/res-variant
if [ "$VARIANT" = "mz" ]; then
  # Overlay resource Mz: adaptive icon logo user + legacy densities + logo drawer
  cp -r res-mz/. build/res-variant/
fi
rm -rf build/res-compiled && mkdir -p build/res-compiled
"$BT/aapt2" compile --dir build/res-variant -o build/res-compiled
"$BT/aapt2" link -o build/unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest build/AndroidManifest.xml \
  --java build/gen \
  build/res-compiled/*.flat

echo "== javac =="
rm -rf build/classes && mkdir -p build/classes
find src -name '*.java' > build/sources.txt
SHERPA_JAR="third_party/sherpa-onnx/sherpa-onnx-2.0.4-classes.jar"
KOTLIN_JAR="third_party/sherpa-onnx/kotlin-stdlib-2.0.21.jar"
"$JAVA_HOME/bin/javac" --release 11 -encoding UTF-8 \
  -classpath "$ANDROID_JAR:$SHERPA_JAR:$KOTLIN_JAR" -d build/classes @build/sources.txt

echo "== d8 =="
rm -rf build/dex && mkdir -p build/dex
# shellcheck disable=SC2046
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" \
  --output build/dex $(find build/classes -name '*.class') \
  "$SHERPA_JAR" "$KOTLIN_JAR"

echo "== paket APK =="
cp build/unsigned.apk build/packaged.apk
(cd build/dex && zip -q ../packaged.apk classes.dex)
if ls native-libs/arm64-v8a/*.so >/dev/null 2>&1; then
  mkdir -p build/lib/arm64-v8a
  cp native-libs/arm64-v8a/*.so build/lib/arm64-v8a/
  # Mesin TTS Piper: sherpa-onnx v2.0.4 (Apache-2.0) + ONNX Runtime
  # statis, arm64 saja. extractNativeLibs=true, jadi .so boleh
  # terkompresi di APK agar ukuran tidak membengkak 26 MB.
  cp third_party/sherpa-onnx/jni/arm64-v8a/libsherpa-onnx-jni.so build/lib/arm64-v8a/
  for so in build/lib/arm64-v8a/*.so; do echo "   + lib/arm64-v8a/$(basename "$so")"; done
  (cd build && zip -q packaged.apk lib/arm64-v8a/*.so)
else
  echo "   (tanpa library native: mode Local Offline tidak aktif di build ini)"
fi

echo "== zipalign + sign (debug key) =="
"$BT/zipalign" -p -f 4 build/packaged.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=AIChat,C=ID"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --v4-signing-enabled false --out "$OUT" build/aligned.apk

echo "== verify =="
"$BT/apksigner" verify --verbose "$OUT" | awk 'NR<=5'
"$BT/aapt2" dump badging "$OUT" | awk 'NR<=5'
ls -lh "$OUT"
sha256sum "$OUT"
echo "SELESAI: $OUT"
