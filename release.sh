#!/bin/sh
# Bump nothing automatically: set versionCode/versionName in AndroidManifest.xml, then run this.
# Builds, copies the APK to docs/ and writes docs/version.json for the in-app updater.
set -e
cd "$(dirname "$0")"
./build.sh
cp build/fotorahmen.apk docs/fotorahmen.apk
CODE=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
NAME=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
SHA=$(sha256sum docs/fotorahmen.apk | cut -d' ' -f1)
printf '{"versionCode": %s, "versionName": "%s", "apk": "fotorahmen.apk", "sha256": "%s"}\n' "$CODE" "$NAME" "$SHA" > docs/version.json
cat docs/version.json
echo "Now: git add -A && git commit -m 'Release $NAME' && git push"
