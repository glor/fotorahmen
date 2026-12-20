#!/bin/sh
# Build + sign without Gradle. Usage: ./build.sh  (KEYSTORE / KS_PASS env override)
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-23/android.jar
KEYSTORE=${KEYSTORE:-$HOME/.android/fotorahmen.jks}
KS_PASS=${KS_PASS:-$(cat "$HOME/.android/fotorahmen.pass")}
rm -rf build && mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml build/res.zip
javac -nowarn -Xlint:-options --release 8 -classpath "$JAR" -d build/classes $(find src -name '*.java') 2>/dev/null || \
javac -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d build/classes $(find src -name '*.java')
$BT/d8 --release --min-api 23 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
$BT/apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --out build/fotorahmen.apk build/aligned.apk
ls -l build/fotorahmen.apk
