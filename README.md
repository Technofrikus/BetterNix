# Nixplay Seed 13" mit eigener Software

Eigene App auf einem Nixplay Seed 13" statt der Nixplay-Oberfläche. Das originale
Android bleibt erhalten, weil dort alle Treiber (Display, WLAN, Ton, Infrarot)
funktionieren. Stand: 27.12.2026, Proof of Concept.

## Aktueller Stand

- Die eigene App läuft als Startbildschirm und startet nach dem Einschalten von selbst
- Diashow, Bildübersicht, Einstellungen und Standby lassen sich per Fernbedienung bedienen
- Nixplay ist deaktiviert, ein vollständiges Backup vom Originalzustand liegt in `backup/`
- Der Rahmen hängt im Hauptnetz (`192.168.177.49`), Zugriff und App-Update über WLAN funktionieren
- Gezeigt werden Fotos aus geteilten iCloud-Alben, der Rahmen gleicht sie alle 30 Minuten ab
- Bildschirmfüllend, auch zwei bis vier Fotos zusammen, der Zuschnitt achtet auf Gesichter
- Alben, Favoriten und ausgeblendete Bilder per Fernbedienung, neue Alben per QR-Code
- Alte Nixplay-Fotos sind wiederhergestellt, ein Album je Jahr
- Quer und hochkant, der Rahmen erkennt seine Lage selbst
- Zweimal schnell klopfen zeigt das nächste Bild, zweimal mit etwa einer halben Sekunde Abstand schaltet die Anzeige ein oder aus
- Bildschirm dunkel ohne Bewegung und in der Nachtruhe, Helligkeit nach Sonnenstand
- Eigenes Startlogo und eigene Bootanimation, danach öffnet sich eine Blende auf das erste Foto
- Lokales Git-Repository ohne Backup, Signaturschlüssel und Album-Links

### Schnelleinstieg

1. Am Rahmen: Zahnrad, „WLAN und Abgleich“, „WLAN-ADB“ auf „An“ (nach jedem Neustart nötig), IP unten im Menü ablesen
2. `adb connect 192.168.177.49:5555`
3. `app/build.sh install 192.168.177.49`
4. Danach WLAN-ADB wieder ausschalten

Hängt gleichzeitig das USB-Kabel dran, braucht `adb` ein Ziel: `-d` für USB, `-s <IP>:5555` für WLAN.

## Nächste Schritte

1. Ideen: feste IP im Router, Wetter oder Kalender einblenden

## Hardware

| | |
|---|---|
| Platine | R26-V1.1, 2018-08-22 |
| SoC | Rockchip RK3368H (meldet sich als `rk3368H_64`), 64-Bit-ARM |
| RAM / eMMC | 1 GB / 8 GB (`/data` 4,5 GB) |
| Display | 1920×1080, 60 Hz, Dichte 160 |
| WLAN | Realtek RTL8188ETV (2,4 GHz) |
| Eingabe | IR-Empfänger `gpio_ir_recv` (event0), Tasten `rk29-keypad` (event2), Lagesensor `gsensor` (event1), Bewegungsmelder `/dev/motion0`, kein Lichtsensor, kein Touch |
| Micro-USB | ADB, USB-ID `2207:0006`, Seriennummer `VE2DYQTJXT` |

## System

- Android 7.1.2 (API 25), Kernel 4.4.71, `userdebug` mit Test-Keys, Oktober 2018
- Sicherheitspatches von April 2017, es gibt keine Updates mehr. Keine fremden Apps installieren
- ADB ist ab Werk aktiv und fragt nicht nach einer Bestätigung (`ro.adb.secure=0`)
- Root ist vorhanden: `adb shell su 0 <befehl>` (nicht `su -c`)
- SELinux ist `permissive`, `/system` ist nur lesend eingebunden
- WebView 52 (2016), viele moderne Webseiten laufen darin nicht. Erlaubt ist nur ein
  Paket namens `com.android.webview`
- Auf der Shell fehlen u. a. `sha256sum` und `file`, vorhanden sind `sha1sum`, `md5sum`, `sqlite3`
- Keine batteriegepufferte Uhr: Nach dem Einschalten gilt kurz Januar 2013

### ADB über WLAN

Normalerweise aus. Einschalten im Zahnrad-Menü unter „WLAN und Abgleich“, gilt bis zum Ausschalten oder
bis zum nächsten Neustart. Die IP-Adresse steht unten im Menü:

    adb connect <IP>:5555

Der Schalter steckt in der App. Startet sie nach einem fehlerhaften Update und Neustart nicht mehr, hilft
nur noch das USB-Kabel im geöffneten Gehäuse. Updates deshalb testen, solange die Verbindung steht.

**Achtung:** ohne Passwort. Solange der Schalter an ist, hat jedes Gerät im selben Netz
Root-Zugriff auf den Rahmen. Nie per Portfreigabe ins Internet stellen.

Technik: Die App setzt `service.adb.tcp.port` und startet `adbd` neu. Das darf sie nur, weil
SELinux `permissive` ist. Folge: Jede andere installierte App könnte das auch.
`persist.adb.tcp.port` steht auf 0; mit 5555 wäre der Zugang dauerhaft offen.

### WLAN wechseln

Zahnrad-Menü, „WLAN und Abgleich“, „WLAN-Einstellungen“, OK (öffnet nach einem Neustart erst nach einigen Sekunden).
Netz wählen, Passwort mit der Bildschirmtastatur eingeben oder per USB vom Mac aus eintippen:

    bash tools/wlan-text.sh

Vor OK auf die Markierung achten: Ganz oben sitzt der Schalter, der das WLAN ausschaltet, und
offene Netze werden ohne Rückfrage gespeichert und verbunden.
Mit Zurück geht es wieder zur Diashow. Der Rahmen ist seit 27.12.2026 im Hauptnetz
(`192.168.177.49`), Zugriff und App-Update über WLAN sind getestet. Aus dem Gast-WLAN war er vom Mac
aus nicht erreichbar.

## Nixplay-Software

| Paket | Aufgabe | Datei |
|---|---|---|
| `com.kitesystems.nix.frame` 7.6.73 | Oberfläche, Startbildschirm, Port 8080 und mDNS 5353 | `/system/priv-app/NixUI.apk` |
| `com.kitesystems.nix.prod` 1.0.5 | Systemdienst, genaue Aufgabe unklar | `/system/priv-app/NixProdDroid.apk` |

Beide sind deaktiviert, aber nicht gelöscht. Danach war kein Netzwerkport mehr offen.

- Fotos: lagen in `/data/data/com.kitesystems.nix.frame/files/trash/<id>`, 2366 Fotos und 3 Videos ohne Endung.
  Am 28.12.2026 gelöscht, um 1,3 GB freizumachen. Alle sind im Backup geprüft vorhanden (`userdata` ist f2fs)
- Drehung: nicht in den Fotos (kein EXIF), sondern in `databases/NixDatabase.db`,
  Tabelle `photo`, Spalten `lookup` (= Dateiname) und `rotation` (0/90/180/270)

### Nixplay wieder aktivieren

    adb shell pm enable com.kitesystems.nix.frame
    adb shell pm enable com.kitesystems.nix.prod
    adb uninstall de.technofrikus.rahmen
    adb reboot

Noch nicht ausprobiert. `adb uninstall` lässt die Bilder in `/sdcard/Rahmen` liegen.

## Eigene App (`app/`)

Paket `de.technofrikus.rahmen`, reines Java ohne Gradle. Sie ist als Startbildschirm
gesetzt, startet nach dem Einschalten von selbst und zeigt die Fotos der iCloud-Alben und alle Bilder
aus `/sdcard/Rahmen` in zufälliger Reihenfolge mit Überblendung.

    app/build.sh                 # baut app/build/rahmen.apk
    app/build.sh install         # baut, installiert per USB und startet
    app/build.sh install <IP>    # dasselbe über WLAN

Voraussetzungen (Homebrew): `openjdk@17`, `android-commandlinetools`,
`android-platform-tools`, dazu `platforms;android-34` und `build-tools;34.0.0` per `sdkmanager`.
`app/debug.keystore` aufheben, sonst lässt sich die App nur nach Deinstallation aktualisieren.

| Datei in `app/src/de/technofrikus/rahmen/` | Inhalt |
|---|---|
| `MainActivity.java` | Diashow, Tasten, Inhalt der Menüs |
| `BlackHome.java` | Schwarzes Bild beim Einschalten, bis Android `MainActivity` starten darf |
| `Iris.java` | Blende, die sich beim Start auf das erste Bild öffnet |
| `Menu.java` | Anzeige und Bedienung eines Menüs |
| `Settings.java` | Gespeicherte Einstellungen, neue Einträge kommen in `Key` und in `MainActivity.openSettings` ins Menü |
| `Overview.java` | Raster mit 5×3 Kacheln, für Bilder und Alben |
| `Library.java` | Bestand: Alben, Favoriten, Ausgeblendete, An/Aus/Saison |
| `Deck.java` | Reihenfolge der Diashow |
| `Seen.java` | Merkt sich über Neustarts hinweg, welche Fotos schon zu sehen waren |
| `Thumbs.java` | Gespeicherte Vorschaubilder |
| `Power.java` | Wann der Bildschirm dunkel ist |
| `MotionSensor.java` | Bewegungsmelder |
| `Tilt.java` | Lageerkennung: quer oder hochkant |
| `Knock.java` | Erkennt zweimal Klopfen am Lagesensor |
| `Backlight.java` | Verbindung zur Hilfs-App in `app/licht/` |
| `Clock.java` | Uhrzeit im schwarzen Langloch |
| `Daylight.java` | Sonnenstand, Nachtzeiten, Saison |
| `AlbumServer.java`, `Qr.java` | Seite zum Hinzufügen eines Albums und ihr QR-Code |
| `Photo.java` | Laden, Drehen und Einpassen der Bilder |
| `Collage.java` | Stellt ein bis vier Fotos zu einem Bild zusammen |
| `DayMark.java` | Kalenderblatt auf Fotos vom heutigen Datum |
| `Layout.java` | Rechnet Spalten und Ausschnitte aus, ohne Android |
| `Faces.java` | Gesichtserkennung mit YuNet und Speicher für die Ergebnisse |
| `Sync.java` | Abgleich der iCloud-Alben: Zeitplan, Laden, Löschen |
| `ICloudAlbum.java` | Liest ein geteiltes iCloud-Album über seinen Link |
| `WifiAdb.java` | Schalter für ADB über WLAN |

`app/test.sh` prüft Reihenfolge, Collagen, Zeitlogik, Lage- und Klopferkennung und QR-Code am Mac, ohne Rahmen.

### Vollbild und Collagen

Der Bildschirm wird ohne Rand gefüllt: mit einem Querformat oder mit zwei bis vier Fotos in Spalten, getrennt
durch 6 Pixel breite schwarze Striche. Umschalten im Zahnrad-Menü unter „Darstellung“ (mehrere Fotos /
einzeln, Vollbild / einzeln, ganzes Foto).

- **Zusammen zeigen** (Zahnrad-Menü, „Anzeige“): so viele Tage dürfen Fotos vom ersten Foto der Collage entfernt sein, von
  „selber Tag“ (Standard) über „± 1 Tag“ bis „± 1 Jahr“ oder „Datum egal“. Nach Uhrzeit nächstgelegene haben Vorrang
  und dürfen auch von weiter hinten im Durchlauf kommen. Gibt es kein passendes, erscheint das Foto allein. Datum und
  Uhrzeit stehen im Dateinamen (iCloud, Nixplay), Fotos ohne Datum erscheinen allein. Der Tag wechselt um 1 oder 2 Uhr
  (Weltzeit)
- **Auswahl:** aus höchstens 12 Fotos in diesem Abstand. Kein Foto verliert mehr als 23 % (allein 26 %). Hätte ein Foto
  allein einen Rand, helfen auch schon gezeigte aus demselben Zeitraum aus. Wie oft ein, zwei, drei oder vier
  Fotos angestrebt werden, steht in `Collage.SHARE`
- **Gesichter:** Der Ausschnitt richtet sich nach ihnen. Passt ein erkanntes Gesicht nicht ganz hinein, kommt eine andere
  Kombination dran, zur Not das ganze Foto vor unscharfem Hintergrund
- **Zurück** zeigt dieselbe Collage noch einmal. In der Bildübersicht ausgewählte Fotos erscheinen allein
- **Bei mehreren Fotos** fragt OK zuerst, welches Foto gemeint ist (Favorit, ausblenden)

Die Erkennung läuft vollständig auf dem Rahmen, Ergebnisse stehen im App-Speicher in `gesichter.txt`. Verglichen am
27.12.2026 mit 364 alten Nixplay-Fotos im Emulator, Maßstab war Apples Vision (378 Gesichter):

| | gefunden |
|---|---|
| `android.media.FaceDetector` (in Android eingebaut) | 52 % |
| [YuNet](https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet) (`assets/gesichter.onnx`, MIT) | 97 % |

YuNet braucht OpenCV 4.13.0 (Apache 2.0). `app/build.sh` lädt es beim ersten Mal von Maven Central (116 MB), prüft
die Prüfsumme und legt den nötigen Teil in `app/libs/` ab. Die App wird dadurch rund 10 MB groß.

### iCloud-Alben

Hinzufügen: Albumtaste, Kachel „Album hinzufügen“, QR-Code mit dem iPhone im selben WLAN scannen, Link einfügen.
Die Seite läuft unverschlüsselt nur im Heimnetz, unter einer zufälligen Adresse und nur, solange der QR-Code zu sehen
ist (höchstens 10 Minuten). Entfernen: Albumtaste, Album mit OK öffnen. Abgleich von Hand: Zahnrad, „WLAN und Abgleich“, „Jetzt mit iCloud abgleichen“.

Die Album-Links stehen in `/sdcard/Rahmen/alben.txt`, einer pro Zeile (`https://photos.icloud.com/shared/album/…`,
Album ab iOS 27, Zugriff für jeden mit dem Link). Zeilen mit `#` werden übersprungen. Ein Link ist wie ein
Passwort, deshalb nicht ins Git. Vom Mac aus geht es auch, danach App neu starten:

    adb push alben.txt /sdcard/Rahmen/alben.txt
    adb shell am force-stop de.technofrikus.rahmen
    adb shell am start -n de.technofrikus.rahmen/.MainActivity

- Abgleich beim Start und alle 30 Minuten, nach Fehlern früher. Der Stand steht unten im Zahnrad-Menü
- Fotos liegen in `/sdcard/Rahmen/alben/<Kennung>/`, dort nichts von Hand ablegen, es wird gelöscht
- Im Album entfernte Fotos verschwinden auch vom Rahmen. Ist ein Album ganz leer, bleiben die letzten Fotos
  stehen (Schutz vor fehlerhaften Antworten), bis das Album im Menü entfernt wird
- Bei Fehlern (kein Internet, falscher Link) wird nichts entfernt, außer in Alben, deren Liste vollständig ankam
- Videos werden übersprungen, 500 MB Speicher bleiben immer frei
- Die Schnittstelle ist inoffiziell. Geht nichts mehr, zuerst `tools/album-test.py` vom Mac aus probieren
- Mitlesen: `adb logcat -s Rahmen`

### Alte Nixplay-Alben

    python3 tools/nixplay-alben.py 192.168.177.49

Kopiert die Fotos aus dem Papierkorb von Nixplay nach `/sdcard/Rahmen/alben/nixplay-<Nummer>/`, je Playlist ein Album,
dazu „Nixplay ohne Album“. Ausgeführt am 28.12.2026. Der iCloud-Abgleich fasst diese Ordner nicht an, er löscht nur Ordner mit
12-stelliger Kennung. Drei Videos fehlen. Bei rund 280 Fotos ist das Aufnahmedatum unbekannt, dort gilt das Datum
des Hochladens. Die Originale bei Nixplay sind inzwischen gelöscht, das
Skript läuft also nur noch nach dem Zurückspielen des Backups.

Danach einmalig nach Aufnahmejahr umsortiert (28.12.2026): `nixplay-2020` bis `nixplay-2024`, 271 Fotos ohne Aufnahmedatum in
`nixplay-sonstiges`. Die Playlist-Alben gibt es nicht mehr.

Eigene Bilder ohne iCloud hinzufügen:

    adb push foto.jpg /sdcard/Rahmen/

Sie erscheinen nach einem Durchlauf, dem nächsten geänderten Abgleich oder App-Neustart. Endet der Name auf `_r90`,
`_r180` oder `_r270` (z. B. `foto_r90.jpg`), dreht die App das Bild im Uhrzeigersinn,
sonst gilt die EXIF-Drehung.

| Taste | Diashow | Menüs | Alben und Bildübersicht |
|---|---|---|---|
| Ein/Aus | dunkel, bis eine Taste gedrückt wird | ebenso | ebenso |
| Bilderstapel (F2, „Albumtaste“) | Albumauswahl | Albumauswahl | markiertes Album an/aus, in der Bildübersicht: zurück zu den Alben |
| Zahnrad (F4) | Einstellungen | schließen | Einstellungen |
| Links / Rechts | voriges / nächstes Bild | Wert ändern, Rechts öffnet auch Untermenüs | auswählen |
| Hoch / Runter | langsamer / schneller wechseln | Zeile wählen | auswählen |
| OK | Menü zum Bild: Pause, Favorit, Ausblenden | ausführen | Menü zum Album (Bilder ansehen, nur dieses abspielen, Saison, entfernen), Bild anzeigen |
| Zurück | Einblendung schließen | eine Ebene zurück | eine Ebene zurück |

### Was läuft

- „Eingeschaltete Alben“ mischt alle Alben, die in der Albumauswahl auf „an“ stehen oder gerade Saison haben.
  Ausgeschaltete sind dort abgedunkelt. Wer ein Album umschaltet, bekommt danach wieder diese Mischung
- Bildwechsel von 10 Sekunden bis 1 Tag. Die Anzeigezeit pausiert bei dunklem Bildschirm, geöffnetem Menü oder
  pausierter Diashow und läuft danach weiter. Bei „1 Tag“ kommt das neue Bild morgens um 4 Uhr
- Jeden Morgen um 4 Uhr geht es zurück auf „Eingeschaltete Alben“, nach einem Neustart ebenso
- Pro Durchlauf kommt jedes Bild einmal, erst danach wird neu gemischt. Der Rahmen merkt sich die gezeigten Bilder auch
  über einen Neustart (`gezeigt.txt` im App-Speicher), nach dem Einschalten geht es mit dem nächsten weiter. Bilder aus
  einem einzeln abgespielten Album zählen mit
- Neue Bilder kommen als Nächstes, bei mehr als 20 auf einmal werden sie untergemischt. Fotos vom selben Tag früherer
  Jahre werden vorgezogen, aber nur, wenn sie im Durchlauf noch nicht dran waren
- Fotos vom heutigen Datum tragen unten links ein kleines Kalenderblatt mit Jahreszahl, von heute mit „heute“
- Favoriten und Ausblenden gelten nur auf dem Rahmen und gehen bei einer Deinstallation verloren. Bearbeitet man
  ein Foto in iCloud, gilt es als neues Bild. Ausgeblendete Bilder haben eine eigene Kachel in der Albumauswahl

### Einstellungen (Zahnrad)

Bildwechsel, Reihenfolge und Darstellung stehen direkt im Hauptmenü, der Rest in Gruppen. Hinter jeder Gruppe steht das
Wichtigste daraus, OK oder Rechts öffnet sie:

| Gruppe | Inhalt |
|---|---|
| Anzeige | Helligkeit tags und abends, Zusammen zeigen, Ausrichtung, Uhrzeit |
| Abschalten | Aus ohne Bewegung, Nachtruhe ab und bis |
| WLAN und Abgleich | Jetzt mit iCloud abgleichen, WLAN-Einstellungen, WLAN-ADB |

### Ausrichtung

- „Ausrichtung“ im Zahnrad-Menü unter „Anzeige“: automatisch nach Lagesensor oder fest quer, hochkant oder hochkant andersherum
- Eine neue Lage gilt nach gut einer Sekunde. Im Dunkeln dreht die Anzeige erst beim Wecken
- Hochkant stehen Collagen in Zeilen statt Spalten, die Übersicht hat 3 mal 5 statt 5 mal 3 Kacheln
- Der Sensor wird selbst ausgewertet: Er meldet auf dem Standfuß -25° Neigung, darunter gibt Androids Erkennung auf

### Klopfen

- Zweimal schnell an eine beliebige Kante klopfen zeigt das nächste Bild, solange die Anzeige an ist.
- Zweimal an eine beliebige Kante klopfen, mit etwa einer halben Sekunde Abstand, schaltet die Anzeige ein oder aus.
  Beim Blättern liegen die Schläge höchstens 350 ms auseinander, beim Schalten 450 bis 750 ms. Bei offenem Menü
  reagiert die Diashow nicht auf Klopfen.
- Das Bild wechselt gut eine halbe Sekunde danach: Erst wenn Ruhe ist, steht fest, dass niemand am Rahmen hantiert
- Der Lagesensor (Bosch BMA2xx) liefert höchstens alle 30 ms einen Wert, egal was man anfordert. Das reicht, weil der
  Rahmen nachschwingt. Zweimal und dreimal Klopfen lassen sich deshalb aber nicht sicher unterscheiden
- Schwelle: `MIN_JUMP` in `Knock.java`. Der Test prüft an einer Aufnahme vom Rahmen (`app/test/klopfen.csv`).
  Mitlesen: `adb logcat -s Rahmen`, Zeilen mit „Klopfen“

### Helligkeit und Abschalten

- Einen Lichtsensor hat der Rahmen nicht. Die Nixplay-App kennt zwar einen (`AmbientLightSensor`), braucht dafür aber
  `libals_jni.so`, und die fehlt auf diesem Modell (W13B)
- Die Helligkeit wechselt in der Dämmerung gleitend zwischen „tags“ und „abends“, gerechnet für Hamburg
- Unter 4 % (10 von 255) lässt Android die Beleuchtung nicht. 1 bis 3 % und ganz aus stellt die Hilfs-App ein.
  Fehlt sie, dunkelt die App bei 1 bis 3 % das Bild ab
- „Aus ohne Bewegung“: Bewegung oder eine Taste weckt. Hat der Bewegungsmelder seit dem Start noch nie etwas gemeldet,
  bleibt das Bild an, er könnte ja defekt sein. Stand unten im Zahnrad-Menü
- „Nachtruhe ab“ (18 bis 2 Uhr oder aus) und „Nachtruhe bis“ (4 bis 10 Uhr) in halben Stunden: Bewegung weckt nicht, eine Taste weckt für 10 Minuten. Am Ende geht der Rahmen von selbst an
- Mit Ein/Aus ausgeschaltet bleibt er dunkel, bis jemand eine Taste drückt oder zweimal mit Abstand klopft
- Bewegungsmelder: ioctl auf `/dev/motion0`, `0x4702` ein, `0x4703` aus, dann liefert Lesen ein Byte, ungleich 0 bei
  Bewegung (aus Nixplays `libgpio_jni.so`). Android selbst kennt den Sensor nicht

**Standby** zeigt Schwarz und schaltet die Hintergrundbeleuchtung ganz aus. Mit aktivem Lagesensor bleibt Android
für die Klopferkennung im Vordergrundbetrieb. Fernbedienung und Bewegungsmelder bleiben ebenfalls verfügbar.

**Hilfs-App „Rahmen-Licht“ (`app/licht/`, Paket `de.technofrikus.licht`):** schreibt
`/sys/class/backlight/backlight/brightness`, das dürfen nur root und `system`. Sie läuft als `android.uid.system`, weil
sie mit dem öffentlichen AOSP-Testschlüssel signiert ist, den auch die Firmware benutzt (`app/build.sh` lädt ihn). Sie
nimmt nur Nachrichten der Rahmen-App an und kann nur die Beleuchtung ändern, sofort oder für den nächsten Start,
und sich die Lage für die Bootanimation merken. Stürzt die Rahmen-App im Dunkeln ab, macht
sie das Licht wieder an. Der Schlüssel ist öffentlich: Jeder könnte damit Apps mit Systemrechten für den Rahmen bauen.

Untersucht am 28.12.2026:

- **Prozessor schlafen legen (`mem`):** nicht ausprobiert, der Rahmen hat seit dem Start nie geschlafen. Als Weckquelle
  eingetragen sind `rockchip-key` (Taste an der Platine) und die Uhr `rk808-rtc`. Infrarot (`gpio3_30`) und
  Bewegungsmelder (`gpio0_30`, wird nur abgefragt, ohne Interrupt) sind es nicht. Ob Infrarot trotzdem weckt, zeigt
  nur ein Versuch am Gerät. Im Schlaf gibt es kein WLAN, keinen Abgleich und kein ADB

### Fernbedienung (gemessen am 27.12.2026)

| IR-Code | Linux-Taste | kommt in der App an als | Belegung |
|---|---|---|---|
| `0x18870` | KEY_POWER | `KEYCODE_F1` (Scancode 116) | Ein/Aus |
| `0x18878` | KEY_FN_F2 | `KEYCODE_F2` (467) | Bilderstapel |
| `0x18872` | KEY_UP | `KEYCODE_DPAD_UP` (103) | langsamer |
| `0x18877` | KEY_DOWN | `KEYCODE_DPAD_DOWN` (108) | schneller |
| `0x18874` | KEY_LEFT | `KEYCODE_DPAD_LEFT` (105) | voriges Bild |
| `0x18876` | KEY_RIGHT | `KEYCODE_DPAD_RIGHT` (106) | nächstes Bild |
| `0x18875` | KEY_I | `KEYCODE_DPAD_CENTER` (23) | Pause / Weiter |
| `0x18871` | KEY_BACK | `KEYCODE_BACK` (158) | Zurück |
| `0x1887a` | KEY_FN_F4 | `KEYCODE_F4` (469) | Zahnrad |

Auf die Einschalttaste reagiert Android nicht von selbst, den Standby übernimmt die App.
Mitlesen: `adb shell getevent -lt` oder `adb logcat -s Rahmen`.

## Startlogo und Startvorgang (`tools/bootlogo/`)

Eingerichtet und gemessen am 28.12.2026. Zeiten in Sekunden ab Kernelstart:

| Zeit | Was passiert |
|---|---|
| 0 bis 5 | Erstes Logo aus der Partition `resource`, Beleuchtung anfangs 200 von 255 |
| 3 | `rahmen.rc` dunkelt auf die gemerkte Stufe ab und sperrt die Helligkeit |
| 5 | Die Bootanimation beginnt |
| 13 | Android zeigt den vorläufigen Startbildschirm (`BlackHome`) |
| 16 | Android ist fertig, `MainActivity` startet |
| 19 | Die Firmware gibt das Endsignal, die Animation spielt ihren Durchlauf und den Abschluss zu Ende |
| 21 | Animation zu Ende, Helligkeit wieder frei, die App öffnet ihre Blende |

### Dateien

| Datei | Ziel auf dem Rahmen | Original in `backup/` |
|---|---|---|
| `bootanimation.zip` | `/system/media/bootanimation.zip` | `bootanimation-original.zip` |
| `bootanimation-1.zip` bis `-3.zip` | `/system/media/rahmen/<1 bis 3>/media/bootanimation.zip` | gab es nicht |
| `bootanim.rc` | `/system/etc/init/bootanim.rc` | `bootanim-original.rc` |
| `rahmen.rc` | `/system/etc/init/rahmen.rc` | gab es nicht |
| `logos.bin` | `mmcblk0p4` (`resource`), ab Sektor 107, 676 Sektoren | `logos-original.bin`, ganze Partition: `resource-original.img` |

`vorschau.html` ist Quelle und Vorschau der Animation, `python3 tools/bootlogo/bauen.py` baut daraus die ZIP und die
drei gedrehten. Die gedrehten liegen nicht im Git, `bauen.py --drehen` baut nur sie, ohne Browser.
`bootanimation.mp4` und `logo.png` sind nur zum Ansehen.

**Aufspielen nach `/system`:** Datei nach `/data/local/tmp` schieben, dann mit `su 0`:

    mount -o rw,remount /system      # "remount,rw" scheitert mit "Device or resource busy"
    cp /data/local/tmp/<datei> <ziel>
    chmod 644 <ziel>
    chcon u:object_r:system_file:s0 <ziel>
    mount -o ro,remount /system

**Zurück zum Original:** Mit der originalen `bootanim.rc` muss auch `rahmen.rc` weg. Sie gibt die Helligkeit erst frei, wenn
der Dienst `rahmenanim` endet, und den gibt es nur in unserer `bootanim.rc`.

**Logo schreiben** (mit `su 0`, vorher und nachher die Prüfsumme der ganzen Partition vergleichen):

    dd if=logos.bin of=/dev/block/mmcblk0p4 bs=512 seek=107 count=676

Daneben liegt in derselben Partition der Gerätebaum (Sektor 4 bis 106), den der Rahmen zum Starten braucht.

### Erkenntnisse

- **Bootanimation:** `desc.txt` mit drei Teilen vom Typ `c`. Die Schleife (`c 0`) spielt nach dem Endsignal ihren Durchlauf zu
  Ende, danach kommt der Abschluss. Die ZIP muss unkomprimiert sein, `trim.txt` wird unterstützt
- **Die Firmware weicht von Android ab:** Sie wartet nach dem Zeichnen des Sperrbildschirms 3 Sekunden, setzt
  `service.bootanim.exit=1` und stoppt im selben Moment den Dienst `bootanim` (in `KeyguardServiceDelegate`, `services.odex`).
  Der Abschluss lief deshalb nie. Jetzt ist `bootanim` nur ein Auslöser, die Animation spielt der Dienst `rahmenanim`
- **Hochkant:** `bootanimation` legt seine Fläche beim Start fest an (1920×1080). Dreht sich das Display, während die Animation
  läuft, verrutscht sie. Deshalb dreht die App erst, wenn `rahmenanim` beendet ist, und die Animation selbst gibt es je
  Lage gedreht. Die Hilfs-App merkt sich die Lage in `persist.sys.rahmen.lage` (wie `Tilt.turn()`), `bootanim.rc` legt danach den
  passenden Ordner auf `/oem`, wo `bootanimation` zuerst sucht. Wird der Rahmen ausgeschaltet gedreht, stimmt erst der
  übernächste Start
- **Startvorgang mit Bildschirmfotos prüfen:** `stop; start` (mit `su 0`) startet nur Android neu, WLAN-ADB bleibt an. Neue
  `.rc`-Dateien liest erst ein echter Neustart
- **Speicher:** Die Animation braucht 210 bis 270 MB, danach ist alles wieder frei. 24 Bilder/s laufen ohne Aussetzer
- **Testen ohne Neustart** (mit `su 0`): `setprop service.bootanim.exit 0`, `setprop ctl.start bootanim`, beenden mit
  `setprop service.bootanim.exit 1`
- **Weißes Bild vor der App:** Das war `FallbackHome` aus den Android-Einstellungen. Es läuft, bis der Nutzer entsperrt ist, auch
  ohne Sperrbildschirm. `BlackHome` ist `directBootAware` und hat Priorität -500: höher als `FallbackHome` (-1000), niedriger
  als `MainActivity`
- **Helligkeit:** Android setzt beim Hochfahren eine eigene, hellere Stufe und regelt sie herunter, genau wenn es
  `sys.boot_completed` meldet. Als Ende der Sperre taugt das deshalb nicht. Die gemerkte Stufe steht in
  `persist.sys.rahmen.licht` und in Androids Einstellung `screen_brightness`
- **Uhr:** Solange Januar 2013 gilt, ist der Sonnenstand falsch. Bis zum Abgleich nimmt die App die letzte Helligkeit
- **Logo:** Zweimal BMP, 240×240, 24 Bit (`logo.bmp`, `logo_kernel.bmp`), 1:1 in der Bildmitte. Angezeigt wird die Kopie in
  `resource`. Der Bootloader und der Kernel zeigen es immer quer, bevor
  der Lagesensor läuft. Die Kopien in `boot` und `recovery` sind unverändert, der Bootloader prüft bei beiden eine Prüfsumme
- **Partitionen im Backup:** Die Startsektoren aus `mtdparts` gelten plus `0x2000`, `resource` beginnt also bei Sektor 40960
- **Startprotokoll:** WLAN-ADB ist nach dem Neustart aus. Schaltet man es bald ein, enthält `adb logcat -d -b all` noch den
  ganzen Start

## Backup (`backup/`)

Kompletter eMMC vom Zustand vor allen Änderungen, siehe `backup/README.md`. Enthält private
Daten und ist per `.gitignore` ausgeschlossen. Erstellt mit `tools/backup.sh`.

Beim ersten Versuch über mehrere USB-Hubs fror die ADB-Verbindung ein und der Rahmen startete
von selbst neu, Ursache unbekannt. Direkt am Mac lief es durch, ein Block hing aber einmal.

## Alternativen

- [ClearFrame](https://github.com/hartez/ClearFrame): für den Nixplay W13D geschrieben, Einstellungen
  fest einprogrammiert, keine Lizenz gefunden. Beschrieben im [Blog](https://ezhart.com/posts/digital-frame-hacking-4)
- [OpenPhotoFrame](https://github.com/micw/OpenPhotoFrame): ab Android 7, Nextcloud-Freigabelink,
  Fernbedienung nicht erwähnt
- [ImmichFrame](https://github.com/immichFrame/ImmichFrame): braucht einen Immich-Server
- Neueres Android: kein fertiges Image für dieses Gerät bekannt, Anpassung an die Platine nötig
- Aktuelles Linux: Kernel unterstützt den SoC grundsätzlich, für die PowerVR-GPU ist aber
  kein brauchbarer freier Treiber bekannt (nicht näher recherchiert)

## Stolperfallen beim Testen

- `adb shell input keyevent` ist langsam (rund 0,9 s pro Taste)
- In den WLAN-Einstellungen nicht blind mit Tasten navigieren, die Liste sortiert sich um. Ein Test hat
  so das WLAN ausgeschaltet und ein fremdes offenes Netz gespeichert (wieder entfernt)
- Simulierte Tasten: 131 = Ein/Aus, 132 = Bilderstapel, 134 = Zahnrad, 19 bis 22 = Pfeile, 23 = OK, 4 = Zurück
