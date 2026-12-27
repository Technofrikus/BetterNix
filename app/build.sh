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

# OpenCV für die Gesichtserkennung, wird einmal geladen und geprüft (nicht im Git, 24 MB nur für arm64)
OPENCV=4.13.0
OPENCV_SHA256=a8c9b0929d8d6367bb476320a1f36587db2b57ea18d8f7521ce509514903ca04
if [ ! -f "libs/opencv-$OPENCV/classes.jar" ]; then
  tmp=$(mktemp -d)
  curl -fL -o "$tmp/opencv.aar" \
    "https://repo1.maven.org/maven2/org/opencv/opencv/$OPENCV/opencv-$OPENCV.aar"
  echo "$OPENCV_SHA256  $tmp/opencv.aar" | shasum -a 256 -c -
  unzip -q "$tmp/opencv.aar" classes.jar 'jni/arm64-v8a/*' -d "$tmp"
  mkdir -p "libs/opencv-$OPENCV/lib"
  mv "$tmp/jni/arm64-v8a" "libs/opencv-$OPENCV/lib/"
  mv "$tmp/classes.jar" "libs/opencv-$OPENCV/"
  rm -r "$tmp"
fi
LIB=$PWD/libs/opencv-$OPENCV

rm -rf build && mkdir -p build/classes
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A assets -o build/base.apk
find src -name '*.java' >build/sources.txt
javac -nowarn --release 11 -classpath "$JAR:$LIB/classes.jar" -d build/classes @build/sources.txt
find build/classes -name '*.class' >build/classes.txt
"$BT/d8" --min-api 25 --lib "$JAR" --output build @build/classes.txt "$LIB/classes.jar"
(cd build && zip -qj base.apk classes.dex)
(cd "$LIB" && zip -qr "$OLDPWD/build/base.apk" lib)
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
