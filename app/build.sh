#!/bin/bash
# Baut build/rahmen.apk und die Hilfs-App build/licht.apk. "install" spielt sie per USB auf den Rahmen und startet sie,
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

# Öffentlicher Testschlüssel aus dem Android-Quellcode, mit dem auch die Firmware des Rahmens signiert ist.
# Nur damit darf die Hilfs-App in licht/ als Systemnutzer laufen.
KEY=libs/plattform
if [ ! -f $KEY/platform.pk8 ]; then
  tmp=$(mktemp -d)
  for file in platform.pk8 platform.x509.pem; do
    curl -fsSL "https://android.googlesource.com/platform/build/+/refs/tags/android-7.1.2_r36/target/product/security/$file?format=TEXT" |
      base64 -d >"$tmp/$file"
  done
  (cd "$tmp" && shasum -a 256 -c -) <<'SUMS'
1ad8ef556870edb70f69a9d3c112544c07de5162ba440d84d33f8bb0c5962875  platform.pk8
9837de028f460c35cc8d3fa45f14eecce30f6fbfe4b93d399aef1acb80c20d14  platform.x509.pem
SUMS
  mkdir -p $KEY
  mv "$tmp"/platform.* $KEY/
  rmdir "$tmp"
fi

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

# Hilfs-App für die Hintergrundbeleuchtung
mkdir -p build/licht/classes
"$BT/aapt2" link -I "$JAR" --manifest licht/AndroidManifest.xml -o build/licht/base.apk
find licht/src -name '*.java' >build/licht/sources.txt
javac -nowarn --release 11 -classpath "$JAR" -d build/licht/classes @build/licht/sources.txt
find build/licht/classes -name '*.class' >build/licht/classes.txt
"$BT/d8" --min-api 25 --lib "$JAR" --output build/licht @build/licht/classes.txt
(cd build/licht && zip -qj base.apk classes.dex)
"$BT/zipalign" -f 4 build/licht/base.apk build/licht/aligned.apk
"$BT/apksigner" sign --key $KEY/platform.pk8 --cert $KEY/platform.x509.pem --out build/licht.apk build/licht/aligned.apk
ls -l build/rahmen.apk build/licht.apk

if [ "${1:-}" = install ]; then
  target=(-d)
  if [ -n "${2:-}" ]; then
    adb connect "$2:5555"
    target=(-s "$2:5555")
  fi
  adb "${target[@]}" install -r build/licht.apk
  adb "${target[@]}" install -r -g build/rahmen.apk
  adb "${target[@]}" shell am start -n $APP/.MainActivity
fi
