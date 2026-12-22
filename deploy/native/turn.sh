#!/usr/bin/env bash
# TURN-Dienst (coturn) für die App-Anrufe einrichten.
# Leitet die Sprache weiter, wenn sich zwei Handys nicht direkt erreichen (z. B. mobiles Netz ↔ fremdes WLAN).
#
#   sudo FP_TURN_HOST=turn.example.de ./turn.sh
#
# FP_TURN_HOST: Name, unter dem der Server von außen erreichbar ist (muss auf die öffentliche IP zeigen,
#               auch im eigenen Netz – siehe Anleitung-Anrufe.md). Standard: Domain aus der Installation.
# FP_TURN_HOME_NET: (optional) eigene WLAN-Netze, in die TURN weiterleiten darf, z. B. 192.168.10.0/24
#               (mehrere mit Komma). Nötig, wenn ein Handy über mobile Daten ein Handy im eigenen WLAN
#               anruft: TURN steht im eigenen Netz und muss die Sprache dorthin schicken. Wird gemerkt.
# Danach im Router/der Firewall weiterleiten: UDP+TCP 3478 und UDP 49160-49200 an diesen Server.
set -euo pipefail
[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo starten." >&2; exit 1; }
ENV_FILE=/etc/familyplaner/familyplaner.env
[ -f "$ENV_FILE" ] || { echo "Familyplaner ist hier nicht installiert ($ENV_FILE fehlt)." >&2; exit 1; }

DOMAIN=$(grep -E '^FP_PUBLIC_URL=' "$ENV_FILE" | sed -E 's#^FP_PUBLIC_URL=https?://##; s#/.*$##')
HOST=${FP_TURN_HOST:-$DOMAIN}
LOCAL_IP=$(hostname -I | awk '{print $1}')
PUBLIC_IP=${FP_TURN_PUBLIC_IP:-$(getent ahostsv4 "$HOST" | awk 'NR==1{print $1}')}
[ -n "$PUBLIC_IP" ] || { echo "Konnte die öffentliche IP von $HOST nicht ermitteln. Bitte FP_TURN_PUBLIC_IP=… angeben." >&2; exit 1; }
case "$PUBLIC_IP" in 10.*|192.168.*|172.1[6-9].*|172.2?.*|172.3[01].*)
  echo "Achtung: $HOST zeigt hier auf die interne Adresse $PUBLIC_IP. Bitte FP_TURN_PUBLIC_IP=<öffentliche IP> angeben." >&2; exit 1;;
esac

echo "== coturn installieren =="
apt-get install -y coturn >/dev/null

SECRET=$(grep -E '^FP_TURN_SECRET=' "$ENV_FILE" | cut -d= -f2- || true)
HOME_NET=${FP_TURN_HOME_NET:-$(grep -E '^FP_TURN_HOME_NET=' "$ENV_FILE" | cut -d= -f2- || true)}
ALLOWED=""
IFS=',' read -ra NETS <<< "$HOME_NET"
for n in "${NETS[@]}"; do
  n=$(echo "$n" | tr -d ' ')
  [ -z "$n" ] && continue
  if [[ "$n" =~ ^([0-9]+\.[0-9]+\.[0-9]+)\.0/24$ ]]; then n="${BASH_REMATCH[1]}.0-${BASH_REMATCH[1]}.255"
  elif [[ "$n" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then n="$n-$n"
  elif ! [[ "$n" =~ ^[0-9.]+-[0-9.]+$ ]]; then echo "FP_TURN_HOME_NET: „$n“ nicht verstanden (Beispiel: 192.168.10.0/24)." >&2; exit 1; fi
  ALLOWED+="allowed-peer-ip=$n"$'\n'
done
[ -n "$SECRET" ] || SECRET=$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')

cat > /etc/turnserver.conf <<CONF
# Familyplaner – TURN für App-Anrufe (erzeugt von turn.sh)
listening-port=3478
listening-ip=$LOCAL_IP
relay-ip=$LOCAL_IP
external-ip=$PUBLIC_IP/$LOCAL_IP
min-port=49160
max-port=49200
realm=$HOST
use-auth-secret
static-auth-secret=$SECRET
fingerprint
no-cli
no-tls
no-dtls
no-multicast-peers
# Keine Weiterleitung ins eigene Netz (Schutz vor Missbrauch)
denied-peer-ip=0.0.0.0-0.255.255.255
denied-peer-ip=10.0.0.0-10.255.255.255
denied-peer-ip=100.64.0.0-100.127.255.255
denied-peer-ip=127.0.0.0-127.255.255.255
denied-peer-ip=169.254.0.0-169.254.255.255
denied-peer-ip=172.16.0.0-172.31.255.255
denied-peer-ip=192.168.0.0-192.168.255.255
# Ausnahme: eigene WLAN-Netze (FP_TURN_HOME_NET), damit Anrufe mobil ↔ eigenes WLAN klappen
${ALLOWED}user-quota=6
total-quota=60
stale-nonce=600
syslog
simple-log
CONF
chmod 640 /etc/turnserver.conf
chown root:turnserver /etc/turnserver.conf 2>/dev/null || true
[ -f /etc/default/coturn ] && sed -i 's/^#\?TURNSERVER_ENABLED=.*/TURNSERVER_ENABLED=1/' /etc/default/coturn
systemctl enable --now coturn >/dev/null
systemctl restart coturn

echo "== Familyplaner-Server verbinden =="
sed -i '/^FP_TURN_SECRET=/d; /^FP_TURN_URLS=/d; /^FP_STUN_URLS=/d; /^FP_TURN_HOME_NET=/d' "$ENV_FILE"
{
  [ -n "$HOME_NET" ] && echo "FP_TURN_HOME_NET=$HOME_NET"
  echo "FP_TURN_SECRET=$SECRET"
  echo "FP_TURN_URLS=turn:$HOST:3478?transport=udp,turn:$HOST:3478?transport=tcp"
  echo "FP_STUN_URLS=stun:$HOST:3478"
} >> "$ENV_FILE"
systemctl restart familyplaner

if command -v ufw >/dev/null && ufw status | grep -q "Status: active"; then
  ufw allow 3478/udp >/dev/null; ufw allow 3478/tcp >/dev/null; ufw allow 49160:49200/udp >/dev/null
fi

systemctl is-active --quiet coturn && echo "coturn läuft." || { echo "coturn startet nicht – siehe: journalctl -u coturn" >&2; exit 1; }
cat <<MSG

Fertig. TURN-Adresse: $HOST:3478 (öffentliche IP $PUBLIC_IP, intern $LOCAL_IP)
Jetzt in der Firewall/im Router an $LOCAL_IP weiterleiten:
  - UDP 3478 und TCP 3478
  - UDP 49160-49200
Liegen Server und WLAN in getrennten Netzen (VLANs), zusätzlich erlauben:
  - UDP von $LOCAL_IP, Quellports 49160-49200, ins WLAN-Netz der Handys
Details: Anleitung-Anrufe.md
MSG
