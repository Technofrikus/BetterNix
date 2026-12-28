#!/usr/bin/env python3
"""Stellt die alten Nixplay-Playlists als Alben in /sdcard/Rahmen/alben/nixplay-* wieder her.

Aufruf: python3 tools/nixplay-alben.py <IP oder Seriennummer>
Kopiert auf dem Rahmen, die Originale im Papierkorb von Nixplay bleiben unverändert. Videos fehlen.
Mehrfach aufrufbar, vorhandene Dateien werden übersprungen.
"""
import collections
import io
import json
import pathlib
import re
import sqlite3
import subprocess
import sys
import tarfile
import tempfile
import time

NIX = "/data/data/com.kitesystems.nix.frame"
TARGET = "/sdcard/Rahmen/alben"
REST = "Nixplay ohne Album"

target = sys.argv[1]
device = target + ":5555" if re.fullmatch(r"[\d.]+", target) else target
adb = ["adb", "-s", device]


def file_name(lookup, taken, rotation):
    stamp = time.strftime("%Y%m%d-%H%M%S", time.gmtime(taken))
    return f"{stamp}_{lookup[:16]}{f'_r{rotation}' if rotation else ''}.jpg"


with tempfile.TemporaryDirectory() as tmp:
    data = subprocess.run(adb + ["exec-out", f"su 0 tar -cf - -C {NIX} files/slideshows databases"],
                          stdout=subprocess.PIPE, check=True).stdout
    with tarfile.open(fileobj=io.BytesIO(data)) as tar:
        tar.extractall(tmp, filter="data")
    base = pathlib.Path(tmp)
    db = sqlite3.connect(base / "databases/NixDatabase.db")
    photos = {}
    # Aufnahme, sonst Hochladen, sonst Ankunft auf dem Rahmen
    for lookup, rotation, original, created, arrived in db.execute(
            "select lookup, rotation, original_date_created, date_created, timestamp from photo where type = 'nixPhoto'"):
        assert re.fullmatch(r"[0-9a-f]{32}", lookup)
        photos[lookup] = file_name(lookup, original or created or arrived // 1000, rotation)
    db.close()
    albums = {}
    for path in sorted((base / "files/slideshows").glob("*.json")):
        show = json.loads(path.read_text())
        members = {slide["lookup"] for slide in show["slides"] if slide.get("lookup") in photos}
        if members:
            albums["nixplay-" + str(int(show["ssId"]))] = (show["name"], members)

rest = set(photos) - set().union(*(members for _, members in albums.values()))
if rest:
    albums["nixplay-rest"] = (REST, rest)
assert len(set(photos.values())) == len(photos), "Dateinamen nicht eindeutig"

script = ["set -e", f"cd {NIX}/files/trash"]
for album, (title, members) in albums.items():
    print(f"{title}: {len(members)} Fotos")
    folder = f"{TARGET}/{album}"
    script.append(f"mkdir -p {folder}")
    # Erst der Titel, die Fotos folgen; .part verhindert halbe Bilder nach einem Abbruch
    quoted = re.sub(r"[\r\n']", " ", title)
    script.append(f"echo '{quoted}' > {folder}/fotos.txt")
    for lookup in sorted(members):
        file = f"{folder}/{photos[lookup]}"
        script.append(f"[ -f {file} ] || {{ cp {lookup} {folder}/neu.part; mv {folder}/neu.part {file}; }}")
script += ["echo FERTIG", "exit"]
result = subprocess.run(adb + ["shell", "su 0 sh"], input="\n".join(script) + "\n", stdout=subprocess.PIPE, text=True)
if "FERTIG" not in result.stdout:
    sys.exit("Abgebrochen: " + result.stdout[-500:])
counts = collections.Counter(len(members) for _, members in albums.values())
print("Fertig:", sum(size * n for size, n in counts.items()), "Dateien in", len(albums), "Alben")
