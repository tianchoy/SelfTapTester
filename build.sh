#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BUILD_TOOLS="$SDK_DIR/build-tools/35.0.0"
ANDROID_JAR="$SDK_DIR/platforms/android-35/android.jar"
WORK_DIR="$PROJECT_DIR/build"
OUTPUT_APK="$PROJECT_DIR/SelfTapTester-v1.0.apk"
KEYSTORE="$PROJECT_DIR/test-key.p12"

if [[ ! -f "$ANDROID_JAR" ]]; then
  echo "找不到 Android SDK platform: $ANDROID_JAR" >&2
  exit 1
fi

for tool in aapt2 d8 apksigner zipalign; do
  if [[ ! -x "$BUILD_TOOLS/$tool" ]]; then
    echo "找不到构建工具: $BUILD_TOOLS/$tool" >&2
    exit 1
  fi
done

rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR/compiled-res" "$WORK_DIR/classes" "$WORK_DIR/dex"

echo "[1/6] 编译资源"
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/res" -o "$WORK_DIR/compiled-res/res.zip"

echo "[2/6] 链接 Manifest 与资源"
"$BUILD_TOOLS/aapt2" link \
  -o "$WORK_DIR/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  -R "$WORK_DIR/compiled-res/res.zip" \
  --auto-add-overlay \
  --min-sdk-version 24 \
  --target-sdk-version 35 \
  --version-code 1 \
  --version-name 1.0

echo "[3/6] 编译 Java"
find "$PROJECT_DIR/src" -name "*.java" -print0 | xargs -0 javac \
  -source 8 \
  -target 8 \
  -bootclasspath "$ANDROID_JAR" \
  -encoding UTF-8 \
  -d "$WORK_DIR/classes"

echo "[4/6] 生成 DEX"
find "$WORK_DIR/classes" -name "*.class" -print0 | xargs -0 "$BUILD_TOOLS/d8" \
  --lib "$ANDROID_JAR" \
  --min-api 24 \
  --output "$WORK_DIR/dex"

echo "[5/6] 打包并对齐"
(
  cd "$WORK_DIR/dex"
  zip -q -u "$WORK_DIR/base.apk" classes.dex
)
"$BUILD_TOOLS/zipalign" -f -p 4 "$WORK_DIR/base.apk" "$WORK_DIR/aligned.apk"

echo "[6/6] 签名并验证"
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -storetype PKCS12 \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass android \
    -keypass android \
    -dname "CN=Self Tap Tester, OU=QA, O=Local, L=Local, ST=Local, C=CN" >/dev/null 2>&1
fi

rm -f "$OUTPUT_APK"
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias androiddebugkey \
  --ks-pass pass:android \
  --key-pass pass:android \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --out "$OUTPUT_APK" \
  "$WORK_DIR/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --print-certs "$OUTPUT_APK"

echo "构建完成：$OUTPUT_APK"
