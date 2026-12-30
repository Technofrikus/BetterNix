#!/bin/bash
# Testet die Logik ohne Android am Mac; der QR-Code wird mit macOS gegengelesen.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
out=build/test
rm -rf $out && mkdir -p $out
src=src/de/technofrikus/rahmen
"$JAVA_HOME/bin/javac" -d $out test/{LogicTest,LayoutTest,TiltTest,KnockTest,DisplayTimeTest}.java $src/{Deck,Seen,Days,Daylight,Qr,Layout,Tilt,Knock,DisplayTime}.java
"$JAVA_HOME/bin/java" -cp $out de.technofrikus.rahmen.DisplayTimeTest
"$JAVA_HOME/bin/java" -cp $out de.technofrikus.rahmen.LayoutTest
"$JAVA_HOME/bin/java" -cp $out de.technofrikus.rahmen.TiltTest
"$JAVA_HOME/bin/java" -cp $out de.technofrikus.rahmen.KnockTest test/klopfen.csv
for text in http://192.168.177.249:65535/abcdef http://10.0.0.1:8080/k3x9qz a 12345678901234567890123456789012345678901234567890123; do
  "$JAVA_HOME/bin/java" -Djava.awt.headless=true -cp $out de.technofrikus.rahmen.LogicTest $out/qr.png "$text"
  [ "$(swift test/lies-qr.swift $out/qr.png)" = "$text" ] || { echo "QR-Code falsch: $text"; exit 1; }
done
echo "QR ok"
