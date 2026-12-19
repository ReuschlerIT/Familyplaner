#!/usr/bin/env bash
# Sicherung der Datenbank, der Server-Dateien (Fotos, Videos, Schlüssel) und der Einstellungen – ohne Docker.
# Per Cron täglich, z. B. (sudo crontab -e):
#   15 3 * * *  /opt/familyplaner-src/deploy/native/backup.sh /mnt/usb/familyplaner-backup
# Ohne Fotos und Videos (Medien), z. B. wenn der Platz knapp ist (0.16.3):
#   backup.sh --nomedia [Ziel]
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }
MEDIA=1
TARGET=""
for a in "$@"; do
  case "$a" in
    --nomedia) MEDIA=0 ;;
    --media) MEDIA=1 ;;
    -*) echo "Unbekannte Angabe: $a (erlaubt: --nomedia, --media)" >&2; exit 1 ;;
    *) TARGET="$a" ;;
  esac
done
TARGET=${TARGET:-/var/backups/familyplaner}
KEEP_DAYS=${KEEP_DAYS:-14}
install -d -m 700 "$TARGET"
STAMP=$(date +%Y-%m-%d_%H%M)
DATA_DIR=$(grep -E '^FP_DATA_DIR=' /etc/familyplaner/familyplaner.env 2>/dev/null | cut -d= -f2- || true)
DATA_DIR=${DATA_DIR:-/var/lib/familyplaner}

runuser -u postgres -- pg_dump -Fc familyplaner > "$TARGET/db_$STAMP.dump"
if [ "$MEDIA" = 1 ]; then
  tar -czf "$TARGET/files_$STAMP.tar.gz" -C / var/lib/familyplaner etc/familyplaner
else
  # Medienordner (Fotos, Videos, Vorschaubilder) auslassen – Datenbank, Schlüssel und Einstellungen bleiben drin
  tar -czf "$TARGET/files_$STAMP.tar.gz" --exclude="var/lib/familyplaner/media" --exclude="${DATA_DIR#/}/media" \
    -C / var/lib/familyplaner etc/familyplaner
fi
chmod 600 "$TARGET/db_$STAMP.dump" "$TARGET/files_$STAMP.tar.gz"

# Für „Server-Zustand“ in der App: Zeitpunkt der letzten Sicherung
if [ -d "$DATA_DIR" ]; then printf '%s\n%s\n' "$(date +%s)" "$TARGET" > "$DATA_DIR/last-backup.txt"; chmod 644 "$DATA_DIR/last-backup.txt"; fi

find "$TARGET" -name 'db_*.dump' -mtime +"$KEEP_DAYS" -delete
find "$TARGET" -name 'files_*.tar.gz' -mtime +"$KEEP_DAYS" -delete
if [ "$MEDIA" = 1 ]; then echo "Sicherung fertig: $TARGET ($STAMP, mit Medien)"
else echo "Sicherung fertig: $TARGET ($STAMP, OHNE Fotos und Videos)"; fi
# Wiederherstellen: siehe Anleitung.md, Abschnitt „Ohne Docker → Sicherung“
