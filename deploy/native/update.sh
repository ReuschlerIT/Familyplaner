#!/usr/bin/env bash
# Familyplaner-Server aktualisieren (ohne Docker).
# Vorher die neuen Projektdateien über den alten Projektordner kopieren, dann:  sudo ./update.sh
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }

echo "== Sicherung vor dem Update =="
bash "$HERE/backup.sh" /var/backups/familyplaner

echo "== Neue Version bauen =="
bash "$HERE/build.sh"

# Dienst-Dateien ggf. auffrischen
install -m 644 "$HERE/familyplaner.service" /etc/systemd/system/familyplaner.service
install -m 755 "$HERE/familyplaner-admin" /usr/local/bin/familyplaner-admin
install -m 755 "$HERE/apk.sh" /usr/local/bin/familyplaner-apk
install -m 755 "$HERE/familyplaner-update" /usr/local/bin/familyplaner-update
systemctl daemon-reload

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
