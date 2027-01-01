#!/usr/bin/env bash
# Builds vision-board.apk with the plain Android SDK tools (no Gradle, no libraries).
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk/jdk-17.0.21+9}"; export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"; BT="$SDK/build-tools/34.0.0"; JAR="$SDK/platforms/android-34/android.jar"
VERSION="${VERSION:-$(cat VERSION)}" # raise the number in the VERSION file for each release
# The food scanner's engine: ONNX Runtime 1.20 (MIT), a version without usage reporting. Fetched once, checked, and kept out of git.
ORT=libs/onnxruntime-1.20.0.aar
if [ ! -f "$ORT" ]; then
  mkdir -p libs; curl -fsSL -o "$ORT.part" https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.20.0/onnxruntime-android-1.20.0.aar
  echo "07a8f71ef890afed8c6087a56220e6d558a492804276ee2dd7cb7f6262242027  $ORT.part" | sha256sum -c --quiet; mv "$ORT.part" "$ORT"
fi
rm -rf build; mkdir -p build/gen build/classes signing
# The key must stay the same for updates to install over the old app. Keep signing/ safe.
if [ ! -f signing/key.jks ]; then
  (umask 077; head -c 24 /dev/urandom | base64 | tr -d '/+=' > signing/password.txt)
  keytool -genkeypair -keystore signing/key.jks -storepass:file signing/password.txt -alias board \
    -keyalg RSA -keysize 2048 -validity 12000 -dname "CN=Vision board" 2>/dev/null
fi
"$BT/aapt2" compile --dir app/res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest app/AndroidManifest.xml -A app/assets --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 --version-code "$VERSION" --version-name "1.$VERSION" -o build/base.apk build/res.zip
unzip -qo "$ORT" classes.jar "jni/arm64-v8a/*" "jni/armeabi-v7a/*" -d build/ort; mv build/ort/jni build/lib
javac -nowarn -source 8 -target 8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -cp build/ort/classes.jar -d build/classes $(find app/java build/gen -name '*.java')
"$BT/d8" --release --min-api 26 --lib "$JAR" --output build $(find build/classes -name '*.class') build/ort/classes.jar
(cd build && zip -qj base.apk classes.dex && zip -qr base.apk lib)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
"$BT/apksigner" sign --ks signing/key.jks --ks-pass file:signing/password.txt --out vision-board.apk build/aligned.apk
rm -f vision-board.apk.idsig; rm -rf build; ls -l vision-board.apk
