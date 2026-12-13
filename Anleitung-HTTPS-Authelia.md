# Familyplaner über HTTPS freigeben (mit vorhandenem Reverse-Proxy und Authelia)

Ziel: Die App erreicht den Server unter **https://familyplaner.example.de**. HTTPS macht dein vorhandener Reverse-Proxy (der auch Guacamole ausliefert). Von dort geht es intern als normales HTTP zum Familyplaner-Server **192.168.255.254**.

Genau das ist die „Weiterleitung von HTTPS auf HTTP“: Eine reine Umleitung (Redirect) von `https://` auf `http://` funktioniert nicht, weil für die `https://`-Anfrage immer zuerst jemand das Zertifikat vorzeigen muss. Das übernimmt der Reverse-Proxy, danach reicht er die Anfrage unverschlüsselt im Heimnetz weiter.

```
Handy ──HTTPS──▶ Router :443 ──▶ Reverse-Proxy (Zertifikat) ──HTTP──▶ 192.168.255.254:80 (Familyplaner)
```

## 1. Was auf dem Familyplaner-Server läuft

Installiert im Modus „hinter Proxy“:

```
sudo FP_DOMAIN=familyplaner.example.de FP_BEHIND_PROXY=1 ./install.sh
```

- Port **80** (HTTP) nimmt die Anfragen vom Reverse-Proxy an.
- Unter `/push` liegt der Push-Dienst (ntfy), alles andere ist die Familyplaner-API inklusive WebSocket.
- Port 443 wird auf diesem Rechner nicht gebraucht.

Test im Heimnetz: `http://192.168.255.254/api/v1/health` liefert `{"status":"ok",…}`.

## 2. DNS

Bei deinem DNS-Anbieter für `example.de` einen Eintrag anlegen:

| Name | Typ | Ziel |
|---|---|---|
| `familienplaner` | CNAME (oder A) | dieselbe Adresse wie deine Guacamole-Domain |

## 3. Reverse-Proxy: neuer Eintrag

Wichtig für alle Proxys:
- **Ziel:** `http://192.168.255.254:80`
- **WebSockets einschalten** (Live-Aktualisierung und Push)
- **Lange Zeitlimits** (mindestens 1 Stunde), weil Handys Verbindungen lange offen halten
- **Uploads bis 25 MB** (Fotos, Belege)
- Zertifikat per Let's Encrypt für `familyplaner.example.de`
- **Kein Authelia** vor diesem Eintrag (siehe Abschnitt 4)

### Caddy (so läuft es auf dem Proxy-Server, 192.168.255.254)

In die Caddyfile auf dem Proxy-Server (meist `/etc/caddy/Caddyfile` oder im Docker-Ordner) einen eigenen Block eintragen:

```caddy
familyplaner.example.de {
	# KEIN "import authelia" / KEIN forward_auth hier – die App hat eine eigene Anmeldung
	reverse_proxy 192.168.50.31:80
}
```

Danach neu laden: `caddy reload --config /etc/caddy/Caddyfile` (bzw. `docker exec <caddy> caddy reload --config /etc/caddy/Caddyfile`).

- WebSockets, lange Verbindungen und große Uploads beherrscht Caddy ohne Zusatzeinstellungen.
- Das Zertifikat holt Caddy selbst über Port 80. Der ist an der OPNsense schon an den Proxy-Server weitergeleitet (ohne Länderfilter); das ist wichtig, weil Let's Encrypt auch aus dem Ausland prüft.

### nginx

```nginx
server {
    listen 443 ssl http2;
    server_name familyplaner.example.de;

    ssl_certificate     /etc/letsencrypt/live/familyplaner.example.de/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/familyplaner.example.de/privkey.pem;

    client_max_body_size 25m;

    location / {
        # KEIN "include authelia-authrequest.conf;" hier!
        proxy_pass http://192.168.255.254:80;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
        proxy_buffering off;
    }
}
```

### Nginx Proxy Manager

*Hosts → Proxy Hosts → Add Proxy Host*
- Domain: `familyplaner.example.de`, Scheme `http`, Forward IP `192.168.255.254`, Port `80`
- „Websockets Support“ an, „Block Common Exploits“ an
- Reiter *SSL*: neues Let's-Encrypt-Zertifikat, „Force SSL“ und „HTTP/2“ an
- Reiter *Advanced*: **keine** Authelia-Zeilen eintragen, dafür:
  ```
  client_max_body_size 25m;
  proxy_read_timeout 3600s;
  proxy_buffering off;
  ```

### Traefik (Docker-Labels oder Datei)

```yaml
http:
  routers:
    familyplaner:
      rule: "Host(`familyplaner.example.de`)"
      entryPoints: [websecure]
      service: familyplaner
      tls:
        certResolver: letsencrypt
      # KEINE middlewares: [authelia]
  services:
    familyplaner:
      loadBalancer:
        servers:
          - url: "http://192.168.255.254:80"
```

## 4. Authelia: Familyplaner ausnehmen

Die App meldet sich mit eigenen Zugangsdaten und Geräte-Schlüsseln an. Eine Authelia-Anmeldeseite kann sie nicht anzeigen, deshalb würde jede Anfrage scheitern. Der Familyplaner-Eintrag darf also **nicht** durch Authelia laufen.

1. Im Reverse-Proxy-Eintrag für `familyplaner.example.de` die Authelia-Einbindung weglassen (siehe oben).
2. Zusätzlich in der Authelia-`configuration.yml` eine Ausnahme ganz **oben** in `access_control.rules` eintragen:

   ```yaml
   access_control:
     default_policy: deny
     rules:
       - domain: 'familyplaner.example.de'
         policy: bypass
       # … deine bisherigen Regeln (z. B. für Guacamole) bleiben darunter
   ```

3. Authelia neu starten (z. B. `docker restart authelia`).

Guacamole bleibt dabei unverändert durch Authelia geschützt.

**Sicherheit:** Der Familyplaner hat einen eigenen Schutz: Anmeldung pro Gerät, Sperre nach zu vielen Fehlversuchen, verschlüsselte Ablage für Codes, Finanzen und Gesundheit. Ohne Konto in deiner Familie sieht man nur die Meldung `{"status":"ok"}`.

## 5. Router

Nichts Neues nötig, wenn Port 443 schon auf den Reverse-Proxy zeigt (für Guacamole). **Nicht** Port 80 oder 443 direkt auf 192.168.255.254 weiterleiten.

## 6. Prüfen

1. Im Browser `https://familyplaner.example.de/api/v1/health` öffnen: Es kommt `{"status":"ok",…}` **ohne** Authelia-Anmeldung.
2. In der App als Server-Adresse `https://familyplaner.example.de` eingeben.
3. Push-Test: *Mehr → Benachrichtigungen → Selbsttest*.

## Alternative: Server direkt freigeben

Nur sinnvoll, wenn Port 443 am Router noch frei ist, also kein anderer Dienst ihn nutzt. Dann:
- Den Server im normalen Modus installieren (`FP_BEHIND_PROXY=0`). Caddy holt das Zertifikat selbst.
- Am Router Port 80 und 443 auf 192.168.50.31 weiterleiten.

Da dein Port 443 schon für Guacamole belegt ist, ist der Weg über den Reverse-Proxy der richtige.
