#!/usr/bin/env bash
# Builds build/ev-charger-map.apk without the Android SDK.
# Needs: JDK 9+, and from Ubuntu: apt install aapt apksigner zipalign dalvik-exchange
# The signing key stays out of git. An update installs over the old app only with the same key:
#   KEYSTORE=/path/to/signing.keystore tools/build.sh
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/lib
A=14-robolectric-10818077
JAR=build/lib/android-all-$A.jar
[ -f "$JAR" ] || curl -sSfL -o "$JAR" "https://repo1.maven.org/maven2/org/robolectric/android-all/$A/android-all-$A.jar"
KEYSTORE=${KEYSTORE:-build/signing.keystore}
[ -f "$KEYSTORE" ] || keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android -alias app \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=ev-charger-map"
rm -rf build/gen build/classes build/*.apk build/classes.dex
mkdir -p build/gen build/classes
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$JAR" -F build/raw.apk
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$JAR" -d build/classes $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=29 --output=build/classes.dex build/classes
(cd build && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --out build/ev-charger-map.apk build/aligned.apk
apksigner verify --min-sdk-version 29 build/ev-charger-map.apk
ls -l build/ev-charger-map.apk
