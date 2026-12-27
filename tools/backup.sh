#!/bin/bash
# Sichert den eMMC des Rahmens in 64-MiB-Blöcken, nur lesend und fortsetzbar.
# Jeder Block wird gegen eine auf dem Gerät berechnete Prüfsumme verglichen.
# Aufruf: backup.sh <zielordner>
set -u
SERIAL=VE2DYQTJXT
DEV=/dev/block/mmcblk0
CHUNK_MB=64
TOTAL=$((7634944 * 1024))
OUT=${1:?Zielordner fehlt}/chunks
CHUNK=$((CHUNK_MB * 1048576))
COUNT=$(((TOTAL + CHUNK - 1) / CHUNK))
mkdir -p "$OUT"

# adb kann hängen bleiben, wenn der Rahmen einfriert
limit() { local s=$1; shift; perl -e 'alarm shift; exec @ARGV' "$s" "$@"; }

fails=0
for ((i = 0; i < COUNT; i++)); do
  name=$(printf '%s/%04d' "$OUT" "$i")
  [ -f "$name.zst" ] && continue
  want=$CHUNK
  ((i == COUNT - 1)) && want=$((TOTAL - i * CHUNK))
  dd="dd if=$DEV bs=1048576 skip=$((i * CHUNK_MB)) count=$CHUNK_MB 2>/dev/null"
  done=0
  for try in 1 2 3; do
    limit 60 adb -s $SERIAL exec-out "su 0 $dd" </dev/null >"$name.part"
    if [ "$(stat -f %z "$name.part")" != "$want" ]; then
      echo "Block $i: unvollständig (Versuch $try)"
      sleep 5
      continue
    fi
    local_sum=$(shasum -a 1 <"$name.part" | cut -c1-40)
    dev_sum=$(limit 60 adb -s $SERIAL shell "su 0 $dd | sha1sum" </dev/null | cut -c1-40)
    if [ "$local_sum" = "$dev_sum" ] || { [ "$try" = 3 ] && [ ${#dev_sum} = 40 ]; }; then
      # Beschreibbare Bereiche ändern sich im Betrieb; Abweichungen festhalten
      [ "$local_sum" = "$dev_sum" ] || echo "$i" >>"$OUT/changed.txt"
      zstd -q -f -6 -T0 "$name.part" -o "$name.tmp.part" &&
        mv "$name.tmp.part" "$name.zst" && echo "$local_sum  $i" >>"$OUT/sha1.txt"
      rm -f "$name.part"
      done=1
      break
    fi
  done
  if [ $done = 0 ]; then
    echo "Block $i fehlgeschlagen"
    fails=$((fails + 1))
    [ $fails -ge 2 ] && { echo "Abbruch, Skript später erneut starten"; exit 1; }
  fi
done
echo "Vorhanden: $(ls "$OUT"/*.zst | wc -l | tr -d ' ') von $COUNT Blöcken"
[ $fails = 0 ]
