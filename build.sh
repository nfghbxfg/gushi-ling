#!/usr/bin/env bash
# 构建「古诗令」APK。依赖：JDK 11+、Android SDK build-tools（aapt2/d8/zipalign/apksigner）、android.jar。
# 可用环境变量覆盖：
#   BUILD_TOOLS  build-tools 目录，例如 $ANDROID_HOME/build-tools/34.0.0
#   ANDROID_JAR  platforms/android-34/android.jar
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
BT="${BUILD_TOOLS:-/tmp/bt35/android-15}"
AJ="${ANDROID_JAR:-/tmp/plat/android-34/android.jar}"
OUT="$ROOT/build"
DIST="$ROOT/dist"
KS="$ROOT/tools/gushi.jks"
APK_NAME="${APK_NAME:-GushiLing-v1.5.apk}"

echo "==> 清理"
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$DIST"

echo "==> aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$AJ" \
  --manifest "$ROOT/app/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 21 \
  --target-sdk-version 34 \
  -A "$ROOT/app/assets" \
  -0 bin \
  --auto-add-overlay

echo "==> javac"
find "$ROOT/engine/src/main/java" "$ROOT/app/src/main/java" "$OUT/gen" -name "*.java" > "$OUT/sources.txt"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$AJ" -d "$OUT/classes" @"$OUT/sources.txt"

echo "==> d8"
find "$OUT/classes" -name "*.class" > "$OUT/classes.txt"
"$BT/d8" --min-api 21 --lib "$AJ" --output "$OUT" @"$OUT/classes.txt"

echo "==> package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk classes.dex)

echo "==> zipalign"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "==> sign"
# 先签名到 /tmp 再拷贝（部分容器文件系统上 apksigner 直接写工作目录会报 I/O 错误）
SIGNED="/tmp/gushi_signed.apk"
rm -f "$SIGNED"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:gushi2026 --key-pass pass:gushi2026 \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$SIGNED" "$OUT/aligned.apk"
cp "$SIGNED" "$DIST/$APK_NAME"

"$BT/apksigner" verify --print-certs "$DIST/$APK_NAME" | head -4
ls -lh "$DIST/$APK_NAME"
echo "==> done: $DIST/$APK_NAME"
