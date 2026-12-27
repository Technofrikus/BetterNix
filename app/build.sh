#!/bin/bash
# Baut build/rahmen.apk. "install" spielt sie per USB auf den Rahmen und startet sie,
# "install <IP>" über WLAN (vorher im Zahnrad-Menü WLAN-ADB einschalten).
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
SDK=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
BT=$SDK/build-tools/34.0.0
JAR=$SDK/platforms/android-34/android.jar
export PATH=$JAVA_HOME/bin:$PATH
APP=de.technofrikus.rahmen

rm -rf build && mkdir -p build/classes
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o build/base.apk
find src -name '*.java' >build/sources.txt
javac -nowarn --release 11 -classpath "$JAR" -d build/classes @build/sources.txt
find build/classes -name '*.class' >build/classes.txt
"$BT/d8" --min-api 25 --lib "$JAR" --output build @build/classes.txt
(cd build && zip -qj base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk
# Ohne denselben Schlüssel lässt sich die App nicht aktualisieren
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android \
  -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Rahmen 2>/dev/null
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --out build/rahmen.apk build/aligned.apk
ls -l build/rahmen.apk

if [ "${1:-}" = install ]; then
  target=(-d)
  if [ -n "${2:-}" ]; then
    adb connect "$2:5555"
    target=(-s "$2:5555")
  fi
  adb "${target[@]}" install -r -g build/rahmen.apk
  adb "${target[@]}" shell am start -n $APP/.MainActivity
fi
