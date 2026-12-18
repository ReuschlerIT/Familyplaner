#!/usr/bin/env bash
# Zugangsdaten des Servers neu erzeugen (Docker) – z. B. wenn sie auf einem Bildschirmfoto zu sehen waren.
#
#   ./rotate-secrets.sh          Datenbank-Passwort und Anmelde-Schlüssel (JWT_SECRET) in .env
#
# Nicht getauscht: DATA_KEY (sonst sind Codes, Haushaltsbuch und Gesundheitsdaten nicht mehr lesbar)
# und HA_TOKEN (in Home Assistant neu erzeugen und in .env eintragen).
# Die Handys bleiben angemeldet. Die neuen Werte werden nicht angezeigt.
set -euo pipefail
cd "$(dirname "$0")"
[ -f .env ] || { echo ".env fehlt (im Ordner deploy ausführen)." >&2; exit 1; }
gen() { head -c 64 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 48; }
setvar() { if grep -qE "^$1=" .env; then sed -i "s|^$1=.*|$1=$2|" .env; else printf '%s=%s\n' "$1" "$2" >> .env; fi; }

BAK=".env.bak-$(date +%Y%m%d-%H%M%S)"
cp .env "$BAK"; chmod 600 "$BAK"
echo "Kopie der bisherigen Einstellungen: $BAK"

NEW=$(gen)
printf "ALTER USER familyplaner WITH PASSWORD '%s';\n" "$NEW" | docker compose exec -T db psql -q -U familyplaner -d familyplaner -v ON_ERROR_STOP=1 >/dev/null
setvar DB_PASSWORD "$NEW"
setvar JWT_SECRET "$(gen)"
unset NEW
echo "✓ Datenbank-Passwort und JWT_SECRET getauscht"

docker compose up -d
echo "Fertig. Die Handys bleiben angemeldet. HA_TOKEN bei Bedarf in Home Assistant neu erzeugen und in .env eintragen."
