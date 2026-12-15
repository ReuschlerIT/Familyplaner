#!/usr/bin/env bash
# App-Update über den eigenen Server bereitstellen.
# Die Familien-Handys melden dann „Neue Version verfügbar“ und laden die APK direkt vom Server.
#
#   sudo familyplaner-apk /pfad/Familyplaner.apk 0.8.5 13 "Kurzer Hinweis, was neu ist"
#
# Version und versionCode stehen in app/build.gradle.kts (versionName / versionCode).
# Die APK muss mit demselben Schlüssel signiert sein wie die installierte App, sonst lehnt Android das Update ab.
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }
APK=${1:-}; NAME=${2:-}; CODE=${3:-}; NOTES=${4:-}
if [ -z "$APK" ] || [ -z "$NAME" ] || [ -z "$CODE" ]; then
  echo "Aufruf: sudo familyplaner-apk <Datei.apk> <Version, z. B. 0.8.5> <versionCode, z. B. 13> [\"Hinweis\"]" >&2; exit 1
fi
[ -f "$APK" ] || { echo "Datei nicht gefunden: $APK" >&2; exit 1; }
[[ "$CODE" =~ ^[0-9]+$ ]] || { echo "versionCode muss eine Zahl sein." >&2; exit 1; }
head -c 2 "$APK" | grep -q "PK" || { echo "Das ist keine APK-Datei." >&2; exit 1; }
ENV_FILE=/etc/familyplaner/familyplaner.env
DATA_DIR=$(grep -E '^FP_DATA_DIR=' "$ENV_FILE" | cut -d= -f2-)
[ -n "$DATA_DIR" ] || { echo "FP_DATA_DIR fehlt in $ENV_FILE" >&2; exit 1; }
DIR="$DATA_DIR/apk"
mkdir -p "$DIR"
install -m 644 "$APK" "$DIR/app.apk.new" && mv "$DIR/app.apk.new" "$DIR/app.apk"
# Hinweis-Text sicher als JSON schreiben
python3 - "$DIR/info.json" "$NAME" "$CODE" "$NOTES" <<'PY'
import json, sys
path, name, code, notes = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
json.dump({"versionName": name, "versionCode": code, "notes": notes}, open(path, "w", encoding="utf-8"), ensure_ascii=False)
PY
chown -R familyplaner: "$DIR" 2>/dev/null || true
echo "App-Update $NAME (versionCode $CODE) bereitgestellt. Die Handys melden es beim nächsten Abgleich."
