# Plan: Fotos, Organisation, Sensor und Startlogo

Stand: 27.12.2026. Machbarkeit geprüft (Schritt 1), am Rahmen ist noch nichts gebaut.

## Idee in einem Satz

Die Familie sammelt Fotos in geteilten iCloud-Alben, der Rahmen holt sie sich direkt bei Apple ab.

    iCloud-Album(en) ──> Rahmen (speichert die Fotos, läuft auch ohne Internet weiter)

Ursprünglich war Netcup als Zwischenstation geplant. Der Test hat gezeigt, dass das nicht nötig ist:
Apple liefert bereits passende JPEGs. Vorteile: kein Server zu pflegen, keine Fotokopien bei einem weiteren
Anbieter. Nachteil: Ändert Apple die Schnittstelle, braucht die App auf dem Rahmen ein Update. Die schon
geladenen Fotos laufen bis dahin weiter. Netcup mit Upload-Seite bleibt der Ausweichplan.

## Testergebnis vom 27.12.2026

Testalbum mit 6 Fotos, abgerufen mit `tools/album-test.py` vom Mac:

- Liste und alle 6 Fotos kamen ohne Apple-Anmeldung an
- Zu jedem Foto gibt es `JPEGMed`: JPEG, 2048 Pixel an der langen Seite, 0,4 bis 1,0 MB, auch bei HEIC-Originalen
  und bearbeiteten Fotos. Ein geprüftes Hochformat-Foto steht richtig, bei allen passt das Seitenverhältnis
- Aufnahmedatum und Datum des Hinzufügens sind dabei
- Der Rahmen kann sichere Verbindungen zu den Apple-Servern aufbauen (Zertifikate, Android 7.1.2)
- Die Download-Adressen gelten 15 Minuten, die Liste muss also direkt vor dem Laden geholt werden
- **Die JPEGs enthalten einen Block mit Standortdaten.** Wer den Album-Link hat, kann vermutlich sehen, wo
  Fotos entstanden sind

Noch nicht getestet: der komplette Abruf auf dem Rahmen selbst, Videos, große Alben, neue und entfernte Fotos,
Beisteuern durch andere Personen.

## iCloud: was geht

| Variante | Geht das? | Bewertung |
|---|---|---|
| **Geteiltes Album, neues Format (ab iOS 27)** | ja, über den Album-Link, ohne Apple-Anmeldung | **Empfehlung** |
| Geteiltes Album, altes Format (bis iOS 26) | ja, über „Öffentliche Webseite“ | ältere Schnittstelle, bei umgestellten Alben schon ausgefallen |
| Ganze Mediathek oder geteilte iCloud-Mediathek | nur mit Apple-Anmeldung auf dem Server | nein: Zugang zum ganzen Konto, Anmeldung läuft regelmäßig ab, geht mit dem Werkzeug icloudpd nicht bei „Erweitertem Datenschutz“ |

Laut Apple gilt für Alben im neuen Format:

- Mitmachen und Fotos beisteuern geht im Browser auch **ohne Apple-Konto und ohne Apple-Gerät**
- Fotos bleiben in voller Auflösung und zählen zum iCloud-Speicher des Besitzers
- Höchstens 100 Teilnehmer, keine feste Obergrenze für Fotos

Einschränkungen:

- Der Abruf über den Link ist von Bastlern herausgefunden und nicht von Apple dokumentiert. Zwei
  Open-Source-Projekte haben ihn im Dezember 2026 an echten Alben getestet
- Wer den Link hat, sieht die Fotos. Er gehört deshalb nicht in den Quellcode, ins Git oder in dieses Dokument

## Organisation

**Ein iCloud-Album entspricht einem Album auf dem Rahmen.** Sortiert wird also in der Fotos-App,
eine eigene Verwaltung ist am Anfang nicht nötig. Vorschlag für den Start:

| Album | Wann es läuft |
|---|---|
| Familie (alle dürfen beisteuern) | immer |
| Urlaub, Feste usw. | einzeln an- und abschaltbar |
| Weihnachten | nur im Dezember |

Regeln für die Auswahl:

1. **Neues zuerst:** Fotos der letzten 14 Tage kommen etwa dreimal so oft
2. **An diesem Tag:** Fotos vom gleichen Datum früherer Jahre kommen bevorzugt
3. **Keine Wiederholung,** bis alle aktiven Fotos einmal dran waren (neue Fotos ausgenommen)
4. **Ausblenden und Favorit** per Fernbedienung. Ausblenden gilt nur für den Rahmen, im Album bleibt das Foto

Alben schaltet man im Zahnrad-Menü des Rahmens an und aus. Zeiträume stehen in der Konfigurationsdatei auf dem Rahmen.

## Technik

### Rahmen

- Neue Klasse für den Abgleich, alle 30 Minuten, im Hintergrund, Berechtigung `INTERNET`
- Ablauf: `records/resolve` mit dem Album-Link, `records/query` für die Liste, dann `JPEGMed` pro neuem Foto
- Lädt nur Neues, Videos werden übersprungen. Löscht nur Bilder, die der Abgleich selbst angelegt hat
- **Schutz:** Bei Fehler oder leerer Liste wird nichts gelöscht
- Platz: 4,5 GB in `/data` (nicht alles frei), bei 0,7 MB pro Bild reicht das für einige tausend Fotos.
  Die App bekommt eine Obergrenze
- Nach dem Einschalten steht die Uhr auf 2013 und HTTPS schlägt fehl: warten und wiederholen
- Die Album-Links kommen per ADB in eine Datei auf dem Rahmen, nicht in den Quellcode

### Ausweichplan: Upload-Seite auf Netcup (PHP)

Wird nur gebaut, wenn Apple den Abruf sperrt oder das iCloud-Album im Alltag nicht passt. Dann: Telefon einmal
koppeln, Fotos auswählen, hochladen. Der Rahmen holt die Bilder dann von dort statt von Apple.

## Schritte

1. ~~**Machbarkeit prüfen**~~ erledigt am 27.12.2026
2. **Projekt unter Git stellen** (lokal). Das Backup bleibt ausgeschlossen, Album-Links ebenso
3. **Abgleich im Rahmen bauen,** Testbilder entfernen.
   *Fertig, wenn:* neue Fotos nach spätestens 30 Minuten erscheinen, entfernte verschwinden und ohne Internet
   alles weiterläuft
4. **Familie einladen,** jemand anderes steuert ein Foto bei
5. **Organisation:** Alben im Menü, Auswahlregeln, Ausblenden und Favorit
6. **Bewegungsmelder und Helligkeit** (siehe unten)
7. **Startlogo** (siehe unten)

Schritte 6 und 7 hängen nicht an den Fotos und können jederzeit vorgezogen werden.

### Zu Schritt 6: Bewegungsmelder und Helligkeit

- Lichtsensor: keiner gefunden. Android meldet keinen, am I²C-Bus ist keiner, Nixplays Bibliothek `als_jni` fehlt
- Bewegungsmelder: Treiber `nix-sensor` aktiv, Gerät `/dev/motion0` für alle les- und schreibbar, noch nicht getestet.
  Er muss vor dem Lesen eingeschaltet werden. Nixplays `libgpio_jni.so` benutzt dafür ioctl-Aufrufe
  (gesehen: `0x4701`, `0x4703`, `0x4704`), die Zuordnung ist noch offen
- Ziel: Nach 15 Minuten ohne Bewegung dunkel, bei Bewegung wieder an, nachts immer aus
- Helligkeit nach Uhrzeit oder Sonnenstand statt nach Sensor

### Zu Schritt 7: Startlogo

- Android-Animation: `/system/media/bootanimation.zip`, unkomprimiertes ZIP, PNGs 500×500, 24 Bilder/s,
  weißer Hintergrund. Geringes Risiko, zuerst machen
- Erstes Bild: `logo.bmp` und `logo_kernel.bmp`, BMP 240×240, 24 Bit, je 172854 Byte. Liegen in `resource`, mit
  Kopien in `boot` und `recovery`. Welche Kopie angezeigt wird, ist offen. Erst angehen, wenn das Zurückspielen
  des Backups geklärt ist

## Geklärt und offen

- Geklärt: iOS 27 und Speicher vorhanden, alle in der Familie haben iPhones, Freigabe per Link ist in Ordnung
- Offen: Wie viele Fotos werden es ungefähr? Vorschlag: nur Fotos, keine Videos

## Quellen

- Apple: [Neue geteilte Alben](https://support.apple.com/en-eg/108916), [Grenzen](https://support.apple.com/en-gb/148868)
- Abruf im neuen Format: [icloud-shared-album-go](https://github.com/Shogoki/icloud-shared-album-go/pull/7),
  [tvphotosync](https://github.com/dylanhthomas/tvphotosync/pull/3)
- Linkformat und Freigabe: [Portal-Frame](https://github.com/Tech33/Portal-Frame/issues/1)
- Anmeldung bei ganzer Mediathek: [icloudpd](https://icloud-photos-downloader.github.io/icloud_photos_downloader/authentication.html)
