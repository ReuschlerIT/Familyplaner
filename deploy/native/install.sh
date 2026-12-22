#!/usr/bin/env bash
# Familyplaner – Installation OHNE Docker auf einem Linux-Server
# (Debian 12/13, Ubuntu 22.04/24.04, Raspberry Pi OS Bookworm – jeweils 64 Bit)
#
# Aufruf im Ordner deploy/native/ des Projekts:   sudo ./install.sh
#
# Richtet ein:
#   - PostgreSQL (Datenbank)            Paket der Distribution
#   - Java 17 + Familyplaner-Server     systemd-Dienst "familyplaner", lauscht nur auf 127.0.0.1:8080
#   - ntfy (Push ohne Google)           Paket von archive.ntfy.sh, lauscht nur auf 127.0.0.1:2586
#   - Caddy (HTTPS, Let's Encrypt)      Ports 80 und 443
#     oder, hinter einem vorhandenen Reverse-Proxy, nur HTTP auf Port 80 (FP_BEHIND_PROXY=1)
#
# Ohne Rückfragen:  sudo FP_DOMAIN=familie.example.de FP_BEHIND_PROXY=1 ./install.sh
# Das Skript kann gefahrlos erneut ausgeführt werden; vorhandene Passwörter und Daten bleiben erhalten.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$(cd "$HERE/../.." && pwd)"          # Projekt-Hauptordner (enthält gradlew)
APP_DIR=/opt/familyplaner
DATA_DIR=/var/lib/familyplaner
CONF_DIR=/etc/familyplaner
ENV_FILE=$CONF_DIR/familyplaner.env
SVC_USER=familyplaner

say()  { echo -e "\n== $* =="; }
fail() { echo "Fehler: $*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || fail "Bitte mit sudo starten:  sudo ./install.sh"
[ -f "$SRC/gradlew" ] || fail "Projektordner nicht gefunden (erwartet: $SRC/gradlew)."
case "$SRC" in /opt/familyplaner|/opt/familyplaner/*)
  echo "Fehler: Der Projektordner darf nicht unter /opt/familyplaner liegen (dort wird der Server installiert)." >&2
  echo "Bitte z. B. nach /opt/familyplaner-src kopieren und von dort starten." >&2; exit 1 ;;
esac
command -v apt-get >/dev/null || fail "Nur für Debian/Ubuntu/Raspberry Pi OS (apt)."
ARCH=$(dpkg --print-architecture)
case "$ARCH" in amd64|arm64) ;; *) fail "Nur 64-Bit-Systeme (amd64/arm64) werden unterstützt, gefunden: $ARCH." ;; esac
. /etc/os-release
CODENAME=${VERSION_CODENAME:-}

# Hinter Proxy? (gemerkt in /etc/familyplaner/mode)
if [ -z "${FP_BEHIND_PROXY:-}" ] && [ -f "$CONF_DIR/mode" ]; then
  [ "$(cat "$CONF_DIR/mode")" = "proxy" ] && FP_BEHIND_PROXY=1 || FP_BEHIND_PROXY=0
fi
if [ -z "${FP_BEHIND_PROXY:-}" ]; then
  read -rp "Macht schon ein anderer Rechner HTTPS für die Domain (Reverse-Proxy)? [j/N]: " a
  case "$a" in j|J|y|Y) FP_BEHIND_PROXY=1 ;; *) FP_BEHIND_PROXY=0 ;; esac
fi
[ "$FP_BEHIND_PROXY" = "1" ] && PORTS="80" || PORTS="80 443"

for p in $PORTS; do
  if ss -ltnH "sport = :$p" 2>/dev/null | grep -q . && ! pgrep -x caddy >/dev/null; then
    fail "Port $p ist schon belegt (z. B. Apache oder nginx). Bitte diesen Dienst beenden oder einen anderen Rechner verwenden."
  fi
done

# ---------------------------------------------------------------- Angaben
if [ -f "$ENV_FILE" ]; then
  say "Vorhandene Einstellungen gefunden ($ENV_FILE) – werden übernommen"
  DOMAIN=$(grep '^FP_PUBLIC_URL=' "$ENV_FILE" | sed 's#^FP_PUBLIC_URL=https://##')
  ACME_EMAIL=$(cat "$CONF_DIR/acme-email" 2>/dev/null || true)
  DB_PASSWORD=$(grep '^FP_DB_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)
else
  DOMAIN=${FP_DOMAIN:-}
  [ -n "$DOMAIN" ] || read -rp "Domain des Servers (z. B. familie.meinname.de): " DOMAIN
  [ "$FP_BEHIND_PROXY" = "1" ] || read -rp "E-Mail für das HTTPS-Zertifikat (Let's Encrypt): " ACME_EMAIL
  DB_PASSWORD=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 32)
fi
DOMAIN=${DOMAIN#https://}; DOMAIN=${DOMAIN%%/*}
[[ "$DOMAIN" =~ ^[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]] || fail "Ungültige Domain: '$DOMAIN'"
[ "$FP_BEHIND_PROXY" = "1" ] || [ -n "${ACME_EMAIL:-}" ] || read -rp "E-Mail für das HTTPS-Zertifikat (Let's Encrypt): " ACME_EMAIL

# ---------------------------------------------------------------- Pakete
say "Pakete installieren"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q ca-certificates curl gnupg postgresql

# Java 17 (zum Bauen und Ausführen). Debian 13 hat kein OpenJDK 17 mehr → Eclipse Temurin.
if ! apt-get install -y -q openjdk-17-jdk-headless 2>/dev/null; then
  echo "OpenJDK 17 nicht in der Distribution – nutze Eclipse Temurin (packages.adoptium.net)."
  install -d -m 755 /etc/apt/keyrings
  curl -fsSL https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor --yes -o /etc/apt/keyrings/adoptium.gpg
  echo "deb [signed-by=/etc/apt/keyrings/adoptium.gpg] https://packages.adoptium.net/artifactory/deb $CODENAME main" > /etc/apt/sources.list.d/adoptium.list
  apt-get update -q
  apt-get install -y -q temurin-17-jdk
fi
JAVA17=$(ls -d /usr/lib/jvm/*17* 2>/dev/null | head -1)
[ -n "$JAVA17" ] || fail "Java 17 wurde nicht gefunden."

# Caddy: Paket der Distribution, sonst offizielle Quelle
if ! apt-get install -y -q caddy 2>/dev/null; then
  echo "Caddy nicht in der Distribution – nutze die offizielle Paketquelle."
  install -d -m 755 /etc/apt/keyrings
  curl -fsSL https://dl.cloudsmith.io/public/caddy/stable/gpg.key | gpg --dearmor --yes -o /etc/apt/keyrings/caddy-stable.gpg
  echo "deb [signed-by=/etc/apt/keyrings/caddy-stable.gpg] https://dl.cloudsmith.io/public/caddy/stable/deb/debian any-version main" > /etc/apt/sources.list.d/caddy-stable.list
  apt-get update -q
  apt-get install -y -q caddy
fi

# ntfy: offizielle Paketquelle
if ! command -v ntfy >/dev/null; then
  install -d -m 755 /etc/apt/keyrings
  curl -fsSL https://archive.ntfy.sh/apt/keyring.gpg -o /etc/apt/keyrings/ntfy.gpg
  echo "deb [arch=$ARCH signed-by=/etc/apt/keyrings/ntfy.gpg] https://archive.ntfy.sh/apt stable main" > /etc/apt/sources.list.d/ntfy.list
  apt-get update -q
  apt-get install -y -q ntfy
fi

# ---------------------------------------------------------------- Benutzer, Ordner, Einstellungen
say "Benutzer und Ordner anlegen"
id "$SVC_USER" >/dev/null 2>&1 || useradd --system --home "$DATA_DIR" --shell /usr/sbin/nologin "$SVC_USER"
install -d -m 750 -o "$SVC_USER" -g "$SVC_USER" "$DATA_DIR"
install -d -m 750 -o root -g "$SVC_USER" "$CONF_DIR"
echo "${ACME_EMAIL:-}" > "$CONF_DIR/acme-email"
[ "$FP_BEHIND_PROXY" = "1" ] && echo proxy > "$CONF_DIR/mode" || echo direct > "$CONF_DIR/mode"

if [ ! -f "$ENV_FILE" ]; then
  JWT_SECRET=$(head -c 64 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 48)
  sed -e "s#__DOMAIN__#$DOMAIN#g" -e "s#__DB_PASSWORD__#$DB_PASSWORD#g" -e "s#__JWT_SECRET__#$JWT_SECRET#g" \
      -e "s#__DATA_DIR__#$DATA_DIR#g" -e "s#__JAVA_HOME__#$JAVA17#g" \
      "$HERE/familyplaner.env.template" > "$ENV_FILE"
  echo "Einstellungen angelegt: $ENV_FILE"
fi
# Hinter Proxy: Push-Weckrufe direkt an den lokalen ntfy statt über die öffentliche Adresse
if [ "$FP_BEHIND_PROXY" = "1" ]; then
  grep -q '^FP_PUSH_REWRITE=' "$ENV_FILE" || echo "FP_PUSH_REWRITE=https://$DOMAIN/push/=http://127.0.0.1:2586/" >> "$ENV_FILE"
fi
chown root:"$SVC_USER" "$ENV_FILE"; chmod 640 "$ENV_FILE"

# ---------------------------------------------------------------- Datenbank
say "Datenbank einrichten"
systemctl enable --now postgresql
if ! runuser -u postgres -- psql -tAc "SELECT 1 FROM pg_roles WHERE rolname='familyplaner'" | grep -q 1; then
  runuser -u postgres -- psql -q -c "CREATE ROLE familyplaner LOGIN PASSWORD '$DB_PASSWORD';"
fi
if ! runuser -u postgres -- psql -tAc "SELECT 1 FROM pg_database WHERE datname='familyplaner'" | grep -q 1; then
  runuser -u postgres -- createdb -O familyplaner familyplaner
fi

# ---------------------------------------------------------------- Server bauen und installieren
say "Server bauen (beim ersten Mal mehrere Minuten)"
bash "$HERE/build.sh"

# ---------------------------------------------------------------- ntfy
say "Push-Dienst (ntfy) einrichten"
[ -f /etc/ntfy/server.yml ] && [ ! -f /etc/ntfy/server.yml.orig ] && cp /etc/ntfy/server.yml /etc/ntfy/server.yml.orig
install -d -m 755 /etc/ntfy
sed "s#__DOMAIN__#$DOMAIN#g" "$HERE/ntfy-server.yml" > /etc/ntfy/server.yml
install -d -m 750 -o ntfy -g ntfy /var/cache/ntfy 2>/dev/null || install -d -m 755 /var/cache/ntfy
systemctl enable ntfy >/dev/null
systemctl restart ntfy

# ---------------------------------------------------------------- Caddy
say "HTTPS (Caddy) einrichten"
[ -f /etc/caddy/Caddyfile ] && [ ! -f /etc/caddy/Caddyfile.orig ] && cp /etc/caddy/Caddyfile /etc/caddy/Caddyfile.orig
if [ "$FP_BEHIND_PROXY" = "1" ]; then
  cp "$HERE/Caddyfile.proxy" /etc/caddy/Caddyfile
else
  sed -e "s#__DOMAIN__#$DOMAIN#g" -e "s#__ACME_EMAIL__#$ACME_EMAIL#g" "$HERE/Caddyfile" > /etc/caddy/Caddyfile
fi
caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null
systemctl enable caddy >/dev/null
systemctl restart caddy

# Der Server erreicht seine eigene Push-Adresse (https://DOMAIN/push) direkt über diesen Rechner,
# auch wenn der Router kein "NAT-Loopback" kann.
if [ "$FP_BEHIND_PROXY" != "1" ]; then
  grep -qE "^127\.0\.0\.1[[:space:]]+$DOMAIN\$" /etc/hosts || echo "127.0.0.1 $DOMAIN" >> /etc/hosts
fi

# Firewall (falls ufw aktiv ist)
if command -v ufw >/dev/null && ufw status | grep -q "Status: active"; then
  for p in $PORTS; do ufw allow "$p/tcp" >/dev/null; done
fi

# ---------------------------------------------------------------- Dienst starten
say "Familyplaner-Server starten"
install -m 644 "$HERE/familyplaner.service" /etc/systemd/system/familyplaner.service
install -m 755 "$HERE/familyplaner-admin" /usr/local/bin/familyplaner-admin
install -m 755 "$HERE/apk.sh" /usr/local/bin/familyplaner-apk
install -m 755 "$HERE/familyplaner-update" /usr/local/bin/familyplaner-update
UPD_DATA_DIR="$DATA_DIR"
install -m 755 "$HERE/familyplaner-rotate-secrets" /usr/local/bin/familyplaner-rotate-secrets
# 0.19.0: Update aus der App (systemd wartet auf den Auftrag des Servers und startet das Update als root)
install -m 755 "$HERE/familyplaner-update-app" /usr/local/bin/familyplaner-update-app
install -m 644 "$HERE/familyplaner-update-app.service" /etc/systemd/system/familyplaner-update-app.service
sed "s#__DATA_DIR__#${UPD_DATA_DIR}#" "$HERE/familyplaner-update-app.path" > /etc/systemd/system/familyplaner-update-app.path
install -d -o root -g familyplaner -m 750 /var/lib/familyplaner-update
touch /var/lib/familyplaner-update/ready
systemctl daemon-reload
systemctl enable --now familyplaner-update-app.path >/dev/null
systemctl enable familyplaner >/dev/null
systemctl restart familyplaner

echo "Warte auf den Server ..."
for _ in $(seq 1 60); do
  curl -fsS http://127.0.0.1:8080/api/v1/health >/dev/null 2>&1 && break
  sleep 3
done
curl -fsS http://127.0.0.1:8080/api/v1/health >/dev/null 2>&1 || fail "Server antwortet nicht. Protokoll: sudo journalctl -u familyplaner -n 100"

CODE=$(journalctl -u familyplaner --no-pager -o cat 2>/dev/null | grep -o 'Einrichtungs-Code: [A-Z0-9]*' | tail -1 | cut -d' ' -f2 || true)
SETUP_DONE=$(curl -fsS http://127.0.0.1:8080/api/v1/health | grep -o '"setupDone":[a-z]*' | cut -d: -f2 || true)
echo
echo "=========================================================="
echo " Fertig. Server-Adresse:  https://$DOMAIN"
[ "$FP_BEHIND_PROXY" = "1" ] && echo " Reverse-Proxy auf:       http://$(hostname -I | awk '{print $1}'):80  weiterleiten (WebSocket an)."
if [ "$SETUP_DONE" != "true" ] && [ -n "$CODE" ]; then
  echo " Einrichtungs-Code:       $CODE"
  echo " In der App: 'Neue Familie einrichten' wählen und beides eingeben."
elif [ "$SETUP_DONE" != "true" ]; then
  echo " Einrichtungs-Code anzeigen:  sudo familyplaner-admin setup-code"
else
  echo " Der Server ist bereits eingerichtet."
fi
echo
echo " Daten:          $DATA_DIR   (enthält data-key.txt – unbedingt sichern!)"
echo " Einstellungen:  $ENV_FILE"
echo " Sicherung:      sudo $HERE/backup.sh /pfad/zum/ziel"
echo
if [ "$FP_BEHIND_PROXY" = "1" ]; then
  echo " Wichtig: Im vorhandenen Reverse-Proxy https://$DOMAIN auf diesen Rechner (Port 80) weiterleiten,"
  echo " ohne Anmeldeseite (z. B. Authelia) davor – siehe Anleitung-HTTPS-Authelia.md."
else
  echo " Wichtig: Im Router die Ports 80 und 443 auf diesen Rechner"
  echo " weiterleiten und die Domain per DynDNS auf die Heim-IP zeigen lassen."
fi
echo "=========================================================="
