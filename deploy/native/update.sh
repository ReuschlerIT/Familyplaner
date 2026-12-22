#!/usr/bin/env bash
# Familyplaner-Server aktualisieren (ohne Docker).
# Vorher die neuen Projektdateien über den alten Projektordner kopieren, dann:  sudo ./update.sh [--nomedia]
#   --nomedia  Sicherung vor dem Update ohne Fotos und Videos (0.16.3)
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }
BACKUP_ARGS=()
for a in "$@"; do
  case "$a" in
    --nomedia|--media) BACKUP_ARGS+=("$a") ;;
    *) echo "Unbekannte Angabe: $a (erlaubt: --nomedia, --media)" >&2; exit 1 ;;
  esac
done

if [ "${BACKUP_ARGS[0]:-}" = "--nomedia" ]; then echo "== Sicherung vor dem Update (ohne Fotos und Videos) =="
else echo "== Sicherung vor dem Update (mit Fotos und Videos) =="; fi
bash "$HERE/backup.sh" ${BACKUP_ARGS[@]+"${BACKUP_ARGS[@]}"} /var/backups/familyplaner

echo "== Neue Version bauen =="
bash "$HERE/build.sh"

# Dienst-Dateien ggf. auffrischen
install -m 644 "$HERE/familyplaner.service" /etc/systemd/system/familyplaner.service
install -m 755 "$HERE/familyplaner-admin" /usr/local/bin/familyplaner-admin
install -m 755 "$HERE/apk.sh" /usr/local/bin/familyplaner-apk
install -m 755 "$HERE/familyplaner-update" /usr/local/bin/familyplaner-update
UPD_DATA_DIR=$(grep -E '^FP_DATA_DIR=' /etc/familyplaner/familyplaner.env 2>/dev/null | cut -d= -f2- || true)
UPD_DATA_DIR=${UPD_DATA_DIR:-/var/lib/familyplaner}
install -m 755 "$HERE/familyplaner-rotate-secrets" /usr/local/bin/familyplaner-rotate-secrets
# 0.19.0: Update aus der App (systemd wartet auf den Auftrag des Servers und startet das Update als root)
install -m 755 "$HERE/familyplaner-update-app" /usr/local/bin/familyplaner-update-app
install -m 644 "$HERE/familyplaner-update-app.service" /etc/systemd/system/familyplaner-update-app.service
sed "s#__DATA_DIR__#${UPD_DATA_DIR}#" "$HERE/familyplaner-update-app.path" > /etc/systemd/system/familyplaner-update-app.path
install -d -o root -g familyplaner -m 750 /var/lib/familyplaner-update
touch /var/lib/familyplaner-update/ready
systemctl daemon-reload
systemctl enable --now familyplaner-update-app.path >/dev/null

# App-Update aus dem Repository bereitstellen (deploy/apk), wenn sie neuer ist als die bisher bereitgestellte
APK_DIR="$HERE/../apk"
if [ -f "$APK_DIR/Familyplaner.apk" ] && [ -f "$APK_DIR/info.json" ]; then
  read -r A_NAME A_CODE < <(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(d["versionName"], d["versionCode"])' "$APK_DIR/info.json")
  A_NOTES=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1])).get("notes",""))' "$APK_DIR/info.json")
  DATA_DIR=$(grep -E '^FP_DATA_DIR=' /etc/familyplaner/familyplaner.env 2>/dev/null | cut -d= -f2- || true)
  CUR=0
  [ -n "$DATA_DIR" ] && [ -f "$DATA_DIR/apk/info.json" ] && \
    CUR=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["versionCode"])' "$DATA_DIR/apk/info.json" 2>/dev/null || echo 0)
  if [ "$A_CODE" -gt "$CUR" ]; then
    echo "== App $A_NAME für die Handys bereitstellen =="
    bash "$HERE/apk.sh" "$APK_DIR/Familyplaner.apk" "$A_NAME" "$A_CODE" "$A_NOTES"
  else
    echo "== App $A_NAME ist bereits bereitgestellt =="
  fi
fi

echo "== Server neu starten =="
systemctl restart familyplaner
for _ in $(seq 1 40); do
  curl -fsS http://127.0.0.1:8080/api/v1/health >/dev/null 2>&1 && break
  sleep 3
done
if curl -fsS http://127.0.0.1:8080/api/v1/health; then
  echo; echo "Update fertig."
else
  echo "Server startet nicht. Zurück zur alten Version:" >&2
  echo "  sudo systemctl stop familyplaner && sudo rm -rf /opt/familyplaner/server && sudo mv /opt/familyplaner/server.old /opt/familyplaner/server && sudo systemctl start familyplaner" >&2
  echo "Protokoll: sudo journalctl -u familyplaner -n 100" >&2
  exit 1
fi
