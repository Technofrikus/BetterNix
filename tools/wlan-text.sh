#!/bin/bash
# Tippt einen Text (z. B. das WLAN-Passwort) in das aktive Eingabefeld des Rahmens.
# Die Eingabe bleibt unsichtbar und landet weder in einer Datei noch in der Shell-History.
read -rsp 'Text für das Eingabefeld (unsichtbar): ' text; echo
[ -n "$text" ] || exit 1
text=${text// /%s}
# Einfache Anführungszeichen für die Shell auf dem Gerät maskieren
text=$(printf '%s' "$text" | sed "s/'/'\\\\''/g")
printf "input text '%s'\nexit\n" "$text" | adb -d shell >/dev/null && echo 'Eingetippt.'
