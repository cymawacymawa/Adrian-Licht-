#!/bin/bash
# Baut AdrianLicht.apk ohne Gradle.
# Umgebungsvariablen (optional):
#   VERSION_CODE  – ganze Zahl, muss bei jedem Update größer werden
#   VERSION_NAME  – z.B. 1.5
#   UPDATE_REPO   – GitHub-Repo "besitzer/name", in dem die App nach Updates sucht
#   KEYSTORE / KS_PASS – Signatur-Schlüssel und Passwort
set -euo pipefail
cd "$(dirname "$0")"

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/home/user/android-sdk}}
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-34/android.jar
VERSION_CODE=${VERSION_CODE:-2}
VERSION_NAME=${VERSION_NAME:-1.$VERSION_CODE}
UPDATE_REPO=${UPDATE_REPO:-}
KEYSTORE=${KEYSTORE:-release.keystore}
KS_PASS=${KS_PASS:-adrianlicht}

rm -rf build && mkdir -p build/gen/de/adrian/licht build/classes build/dex

cat > build/gen/de/adrian/licht/UpdateConfig.java <<JAVA
package de.adrian.licht;
final class UpdateConfig {
    static final String REPO = "$UPDATE_REPO";
    private UpdateConfig() {}
}
JAVA

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o build/unsigned.apk \
  --java build/gen --min-sdk-version 23 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" --replace-version \
  build/res.zip
javac -Xlint:-options -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d build/classes \
  $(find src build/gen -name '*.java')
"$BT/d8" --release --min-api 23 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f "$KEYSTORE" ]; then
  echo "Kein Schlüssel gefunden ($KEYSTORE) – erzeuge einen neuen."
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias adrian -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Adrian Licht" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out AdrianLicht.apk build/aligned.apk
"$BT/apksigner" verify AdrianLicht.apk
echo "OK: $(pwd)/AdrianLicht.apk (Version $VERSION_NAME / $VERSION_CODE, Updates: ${UPDATE_REPO:-aus})"
