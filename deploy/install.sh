#!/usr/bin/env bash
# Familyplaner – Installation auf einem Linux-Heimserver (Debian/Ubuntu/Raspberry Pi OS)
# Aufruf im Ordner deploy/:   sudo ./install.sh
set -euo pipefail
cd "$(dirname "$0")"

echo "== Familyplaner-Server einrichten =="

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker fehlt – wird installiert ..."
  curl -fsSL https://get.docker.com | sh
fi
if ! docker compose version >/dev/null 2>&1; then
  echo "Fehler: 'docker compose' ist nicht verfügbar. Bitte Docker Compose v2 installieren." >&2
  exit 1
fi

if [ ! -f .env ]; then
  read -rp "Domain des Servers (z. B. familie.meinname.de): " DOMAIN
  read -rp "E-Mail für das HTTPS-Zertifikat (Let's Encrypt): " ACME_EMAIL
  DB_PASSWORD=$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 32)
  JWT_SECRET=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 48)
  cat > .env <<EOF
DOMAIN=$DOMAIN
ACME_EMAIL=$ACME_EMAIL
DB_PASSWORD=$DB_PASSWORD
JWT_SECRET=$JWT_SECRET
EOF
  chmod 600 .env
  echo ".env angelegt."
fi

mkdir -p data/postgres data/server data/ntfy data/caddy
chown 10001 data/server 2>/dev/null || true

echo "Container werden gebaut und gestartet (beim ersten Mal einige Minuten) ..."
docker compose up -d --build

echo "Warte auf den Server ..."
for _ in $(seq 1 60); do
  if docker compose exec -T server wget -qO- http://localhost:8080/api/v1/health >/dev/null 2>&1; then break; fi
  sleep 3
done

CODE=$(docker compose logs server 2>/dev/null | grep -o 'Einrichtungs-Code: [A-Z0-9]*' | tail -1 | cut -d' ' -f2 || true)
source .env
echo
echo "=========================================================="
echo " Fertig. Server-Adresse:  https://$DOMAIN"
if [ -n "$CODE" ]; then
  echo " Einrichtungs-Code:       $CODE"
  echo " In der App: 'Neue Familie einrichten' wählen und beides eingeben."
else
  echo " Der Server ist bereits eingerichtet."
fi
echo
echo " Wichtig: Im Router die Ports 80 und 443 auf diesen Rechner"
echo " weiterleiten und die Domain per DynDNS auf die Heim-IP zeigen lassen."
echo "=========================================================="
