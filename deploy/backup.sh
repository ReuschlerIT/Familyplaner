#!/usr/bin/env bash
# Tägliche Sicherung der Datenbank und der Server-Dateien. Per Cron einrichten, z. B.:
#   15 3 * * *  /opt/familyplaner/deploy/backup.sh /mnt/usb/familyplaner-backup
set -euo pipefail
cd "$(dirname "$0")"
TARGET=${1:-./backups}
KEEP_DAYS=${KEEP_DAYS:-14}
mkdir -p "$TARGET"
STAMP=$(date +%Y-%m-%d_%H%M)

docker compose exec -T db pg_dump -U familyplaner -Fc familyplaner > "$TARGET/db_$STAMP.dump"
tar -czf "$TARGET/files_$STAMP.tar.gz" -C data server
# Für „Server-Zustand“ in der App: Zeitpunkt der letzten Sicherung
printf '%s\n%s\n' "$(date +%s)" "$TARGET" > data/server/last-backup.txt

find "$TARGET" -name 'db_*.dump' -mtime +"$KEEP_DAYS" -delete
find "$TARGET" -name 'files_*.tar.gz' -mtime +"$KEEP_DAYS" -delete
echo "Sicherung fertig: $TARGET ($STAMP)"
# Wiederherstellen: docker compose exec -T db pg_restore -U familyplaner -d familyplaner --clean < db_<datum>.dump
