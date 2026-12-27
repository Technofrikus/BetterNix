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
- Bildschirm dunkel ohne Bewegung und in der Nachtruhe, Helligkeit nach Sonnenstand
- Lokales Git-Repository ohne Backup, Signaturschlüssel und Album-Links

### Schnelleinstieg

1. Am Rahmen: Zahnrad, „WLAN-ADB“ auf „An“ (nach jedem Neustart nötig), IP unten im Menü ablesen
2. `adb connect 192.168.177.49:5555`
3. `app/build.sh install 192.168.177.49`
4. Danach WLAN-ADB wieder ausschalten

Hängt gleichzeitig das USB-Kabel dran, braucht `adb` ein Ziel: `-d` für USB, `-s <IP>:5555` für WLAN.

## Nächste Schritte

1. **Startlogo:** siehe `PLAN.md`
2. **Standby ganz dunkel.** Vorbild ist ClearFrame, dort geht der Bildschirm nach einer Wartezeit aus und
   ein Tastendruck weckt ihn. Achtung: Beim Testen könnte der Rahmen schwer wieder aufzuwecken sein
3. Ideen: feste IP im Router, Wetter oder Kalender einblenden, Drehung per Fernbedienung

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

Normalerweise aus. Einschalten im Zahnrad-Menü unter „WLAN-ADB“, gilt bis zum Ausschalten oder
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

Zahnrad-Menü, „WLAN-Einstellungen“, OK (öffnet nach einem Neustart erst nach einigen Sekunden).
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

- Fotos: `/data/data/com.kitesystems.nix.frame/files/trash/<id>`, 2369 Dateien ohne Endung,
  in der Datenbank als gelöscht markiert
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
| `Menu.java` | Anzeige und Bedienung eines Menüs |
| `Settings.java` | Gespeicherte Einstellungen, neue Einträge kommen in `Key` |
| `Overview.java` | Raster mit 5×3 Kacheln, für Bilder und Alben |
| `Library.java` | Bestand: Alben, Favoriten, Ausgeblendete, An/Aus/Saison |
| `Deck.java` | Reihenfolge der Diashow |
| `Thumbs.java` | Gespeicherte Vorschaubilder |
| `Power.java` | Wann der Bildschirm dunkel ist |
| `MotionSensor.java` | Bewegungsmelder |
| `Daylight.java` | Sonnenstand, Nachtzeiten, Saison |
| `AlbumServer.java`, `Qr.java` | Seite zum Hinzufügen eines Albums und ihr QR-Code |
| `Photo.java` | Laden, Drehen und Einpassen der Bilder |
| `Collage.java` | Stellt ein bis vier Fotos zu einem Bild zusammen |
| `Layout.java` | Rechnet Spalten und Ausschnitte aus, ohne Android |
| `Faces.java` | Gesichtserkennung mit YuNet und Speicher für die Ergebnisse |
| `Sync.java` | Abgleich der iCloud-Alben: Zeitplan, Laden, Löschen |
| `ICloudAlbum.java` | Liest ein geteiltes iCloud-Album über seinen Link |
| `WifiAdb.java` | Schalter für ADB über WLAN |

`app/test.sh` prüft Reihenfolge, Collagen, Zeitlogik und QR-Code am Mac, ohne Rahmen.

### Vollbild und Collagen

Der Bildschirm wird ohne Rand gefüllt: mit einem Querformat oder mit zwei bis vier Fotos in Spalten, getrennt
durch 6 Pixel breite schwarze Striche. Umschalten im Zahnrad-Menü unter „Darstellung“ (mehrere Fotos /
einzeln, Vollbild / einzeln, ganzes Foto).

- **Auswahl:** Zum nächsten Foto kommen passende aus den 12 folgenden. Kein Foto verliert mehr als 23 % (allein 26 %).
  Am Ende eines Durchlaufs helfen schon gezeigte Fotos als Partner aus. Wie oft ein, zwei, drei oder vier
  Fotos angestrebt werden, steht in `Collage.SHARE`
- **Selber Tag:** In zwei von drei Fällen haben Fotos vom selben Tag Vorrang, sie dürfen auch von weiter hinten kommen
  (`MainActivity.SAME_DAY_PERCENT`). Nur bei iCloud-Fotos, dort steht das Datum im Dateinamen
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

Hinzufügen: Zahnrad, „Alben …“, „Album hinzufügen …“, QR-Code mit dem iPhone im selben WLAN scannen, Link einfügen.
Die Seite läuft unverschlüsselt nur im Heimnetz, unter einer zufälligen Adresse und nur, solange der QR-Code zu sehen
ist (höchstens 10 Minuten). Entfernen: „Alben …“, Album mit OK öffnen. Abgleich von Hand: Zahnrad, „Jetzt mit iCloud abgleichen“.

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

Eigene Bilder ohne iCloud hinzufügen:

    adb push foto.jpg /sdcard/Rahmen/

Sie erscheinen nach einem Durchlauf, dem nächsten geänderten Abgleich oder App-Neustart. Endet der Name auf `_r90`,
`_r180` oder `_r270` (z. B. `foto_r90.jpg`), dreht die App das Bild im Uhrzeigersinn,
sonst gilt die EXIF-Drehung.

| Taste | Diashow | Menüs | Alben und Bildübersicht |
|---|---|---|---|
| Ein/Aus | dunkel, bis eine Taste gedrückt wird | ebenso | ebenso |
| Bilderstapel (F2) | Albumauswahl | Albumauswahl | Bilder des markierten Albums, dann schließen |
| Zahnrad (F4) | Einstellungen | schließen | Einstellungen |
| Links / Rechts | voriges / nächstes Bild | Wert ändern | auswählen |
| Hoch / Runter | langsamer / schneller wechseln | Zeile wählen | auswählen |
| OK | Menü zum Bild: Pause, Favorit, Ausblenden | ausführen | Album abspielen, Bild anzeigen |
| Zurück | Einblendung schließen | eine Ebene zurück | eine Ebene zurück |

### Was läuft

- „Alle“ mischt die Alben, die im Zahnrad-Menü unter „Alben …“ auf „an“ stehen oder gerade Saison haben
- Jeden Morgen um 4 Uhr geht es zurück auf „Alle“, nach einem Neustart ebenso
- Pro Durchlauf kommt jedes Bild einmal, in den ersten 14 Tagen nach dem Hinzufügen dreimal (nur solange weniger als
  die Hälfte aller Bilder neu ist). Fotos vom selben Tag früherer Jahre werden zusätzlich eingestreut
- Favoriten und Ausblenden gelten nur auf dem Rahmen und gehen bei einer Deinstallation verloren. Bearbeitet man
  ein Foto in iCloud, gilt es als neues Bild. Ausgeblendete Bilder haben eine eigene Kachel in der Albumauswahl

### Helligkeit und Abschalten

- Die Helligkeit wechselt in der Dämmerung gleitend zwischen „tags“ und „abends“, gerechnet für die Mitte Deutschlands
- „Aus ohne Bewegung“: Bewegung oder eine Taste weckt. Hat der Bewegungsmelder seit dem Start noch nie etwas gemeldet,
  bleibt das Bild an, er könnte ja defekt sein. Stand unten im Zahnrad-Menü
- „Nachtruhe“: Bewegung weckt nicht, eine Taste weckt für 10 Minuten. Am Ende geht der Rahmen von selbst an
- Mit Ein/Aus ausgeschaltet bleibt er dunkel, bis jemand eine Taste drückt
- Bewegungsmelder: ioctl auf `/dev/motion0`, `0x4702` ein, `0x4703` aus, dann liefert Lesen ein Byte, ungleich 0 bei
  Bewegung (aus Nixplays `libgpio_jni.so`). Android selbst kennt den Sensor nicht

**Standby** zeigt Schwarz mit Helligkeit 10 von 255. Tiefer lässt Android die App nicht, die
Hintergrundbeleuchtung ist also nicht ganz aus. Mögliche Wege, beide nicht
ausprobiert: der Android-Ruhezustand wie bei ClearFrame oder mit Root über
`/sys/class/backlight/backlight/` (`bl_power` oder `brightness`).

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
