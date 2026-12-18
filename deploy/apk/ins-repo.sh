#!/usr/bin/env bash
# Fertig gebaute App ins Repository legen, damit `sudo familyplaner-update` sie auf dem Server bereitstellt
# und die Handys „Neue Version verfügbar“ melden.
#
#   ./gradlew :app:assembleDebug
#   bash deploy/apk/ins-repo.sh [pfad/zur.apk]
#
# Signierte Release-APK (0.10.0, Schlüssel siehe Serverbefehle.md „Release-Signatur“):
#   ./gradlew :app:assembleRelease
#   bash deploy/apk/ins-repo.sh app/build/outputs/apk/release/app-release.apk
#
# Version und versionCode kommen aus app/build.gradle.kts, der Hinweistext aus der ersten Zeile „Datum: … · <Text>“
# in UPDATE.md. Danach Familyplaner.apk und info.json committen.
# Ohne -Pfp.allAbis bauen (nur Handys/Tablets), sonst wird die Datei zu groß für GitHub (max. 100 MB).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
APK=${1:-"$ROOT/app/build/outputs/apk/debug/app-debug.apk"}
[ -f "$APK" ] || { echo "APK nicht gefunden: $APK" >&2; exit 1; }
case "$APK" in *unsigned*) echo "Die APK ist nicht signiert (keystore.properties fehlt). Nicht installierbar." >&2; exit 1;; esac
SIZE=$(wc -c < "$APK")
[ "$SIZE" -lt 95000000 ] || { echo "APK ist $((SIZE / 1000000)) MB groß – zu groß für GitHub. Ohne -Pfp.allAbis bauen." >&2; exit 1; }
NAME=$(sed -nE 's/^\s*versionName = "([^"]+)".*/\1/p' "$ROOT/app/build.gradle.kts" | head -1)
CODE=$(sed -nE 's/^\s*versionCode = ([0-9]+).*/\1/p' "$ROOT/app/build.gradle.kts" | head -1)
NOTES=$(sed -nE 's/^Datum: [^·]*· *(.*)$/\1/p' "$ROOT/UPDATE.md" | head -1)
[ -n "$NAME" ] && [ -n "$CODE" ] || { echo "versionName/versionCode nicht gefunden." >&2; exit 1; }
cp "$APK" "$ROOT/deploy/apk/Familyplaner.apk"
# JSON von Hand, Anführungszeichen im Hinweis entschärfen
ESC=$(printf '%s' "$NOTES" | sed 's/\\/\\\\/g; s/"/\\"/g')
printf '{"versionName":"%s","versionCode":%s,"notes":"%s"}\n' "$NAME" "$CODE" "$ESC" > "$ROOT/deploy/apk/info.json"
echo "App $NAME (versionCode $CODE, $((SIZE / 1000000)) MB) liegt in deploy/apk. Jetzt committen und pushen."
