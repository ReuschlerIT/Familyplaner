# Familyplaner – Serverbefehle und Pfade

Alle Befehle, Pfade und Einstellungen für den Server, jeweils **mit Docker** und **ohne Docker** (native Installation mit `deploy/native/install.sh`). Die ausführliche Anleitung mit Erklärungen steht in [Anleitung.md](Anleitung.md), Teil 1. Kindergeräte (Kinderschutz) einrichten: [Kindergeraete.md](Kindergeraete.md); die Serverseite dazu steht hier in Abschnitt 15.

Platzhalter in spitzen Klammern ersetzen, z. B. `<mitglieds-id>`.

---

## 1. Welche Installation habe ich?

```bash
systemctl is-active familyplaner          # „active“ → ohne Docker
ls /opt/familyplaner/deploy/docker-compose.yml   # vorhanden und Container laufen → mit Docker
sudo docker compose -f /opt/familyplaner/deploy/docker-compose.yml ps
```

---

## 2. Wo liegt was?

| Was | Mit Docker | Ohne Docker |
|---|---|---|
| Projekt / Quellcode | `/opt/familyplaner` (Befehle im Ordner `/opt/familyplaner/deploy`) | `/opt/familyplaner-src` |
| Server-Programm | im Container `server` | `/opt/familyplaner/server` (vorige Version: `/opt/familyplaner/server.old`) |
| **Einstellungen** | `/opt/familyplaner/deploy/.env` | `/etc/familyplaner/familyplaner.env` |
| Vorlage für die Einstellungen | `deploy/env.example` | `deploy/native/familyplaner.env.template` |
| Daten (Fotos, Videos, Belege) | `/opt/familyplaner/deploy/data/server` | `/var/lib/familyplaner` |
| **Datenschlüssel** | `/opt/familyplaner/deploy/data/server/data-key.txt` | `/var/lib/familyplaner/data-key.txt` |
| Datenbank | Container `db` (PostgreSQL 16), Dateien in `deploy/data/postgres` | PostgreSQL des Systems, Datenbank und Benutzer `familyplaner` |
| App-Update für die Handys | `deploy/data/server/apk/app.apk` + `info.json` | `/var/lib/familyplaner/apk/app.apk` + `info.json` |
| Caddy (HTTPS) | `deploy/Caddyfile`, Zertifikate in `deploy/data/caddy` | `/etc/caddy/Caddyfile` (Original: `Caddyfile.orig`) |
| ntfy (Push) | Container `ntfy`, Daten in `deploy/data/ntfy` | `/etc/ntfy/server.yml`, Daten in `/var/cache/ntfy` |
| Systemdienst | – | `/etc/systemd/system/familyplaner.service` |
| Befehle | `familyplaner-admin` im Container | `/usr/local/bin/familyplaner-admin`, `familyplaner-update`, `familyplaner-apk` |
| Gemerktes Git-Repository | – | `/etc/familyplaner/git` |
| Modus (direkt oder hinter Proxy) | – | `/etc/familyplaner/mode` |
| Automatische Sicherungen vor Updates | – | `/var/backups/familyplaner` |
| TURN (Anrufe) | – | `/etc/turnserver.conf` (Dienst `coturn`) |

---

## 3. Einstellungen ändern

### 3.1 Datei öffnen und übernehmen

| Schritt | Mit Docker | Ohne Docker |
|---|---|---|
| Öffnen | `sudo nano /opt/familyplaner/deploy/.env` | `sudo nano /etc/familyplaner/familyplaner.env` |
| Schreibweise | `NAME=wert` (ohne `FP_`) | `FP_NAME=wert` (mit `FP_`) |
| Übernehmen | `cd /opt/familyplaner/deploy && sudo docker compose up -d` | `sudo systemctl restart familyplaner` |
| Prüfen | `sudo docker compose logs --tail 50 server` | `sudo journalctl -u familyplaner -n 50` |

Werte ohne Leerzeichen und ohne Anführungszeichen eintragen. Eine Zeile mit `#` am Anfang ist ausgeschaltet.

> Docker: Nur `docker compose up -d` liest die `.env` neu ein. `docker compose restart` reicht **nicht**.

### 3.2 Alle Einstellungen

| Mit Docker (`.env`) | Ohne Docker (`familyplaner.env`) | Standard | Bedeutung |
|---|---|---|---|
| `DOMAIN` | `FP_PUBLIC_URL=https://<domain>` | – | Adresse des Servers |
| `ACME_EMAIL` | (bei der Installation abgefragt, `/etc/familyplaner/acme-email`) | – | E-Mail für das HTTPS-Zertifikat |
| `DB_PASSWORD` | `FP_DB_PASSWORD` | erzeugt | Datenbank-Passwort, nur mit dem Befehl aus Abschnitt 13 ändern |
| – | `FP_DB_URL`, `FP_DB_USER` | lokale PostgreSQL | Datenbank-Verbindung |
| `JWT_SECRET` | `FP_JWT_SECRET` | erzeugt | Signiert die kurzlebigen Zugangsmarken; Tausch (Abschnitt 13) meldet niemanden ab |
| – | `FP_HOST`, `FP_PORT` | `127.0.0.1`, `8080` | Wo der Server lauscht (Caddy leitet dorthin) |
| – | `FP_DATA_DIR` | `/var/lib/familyplaner` | Datenordner |
| – | `FP_TRUST_PROXY` | `true` | Echte IP vom Proxy übernehmen |
| – | `FP_PUSH_REWRITE` | gesetzt hinter Proxy | Push-Adresse intern umleiten (`https://<domain>/push/=http://127.0.0.1:2586/`) |
| – | `JAVA_OPTS` | `-XX:MaxRAMPercentage=40` | Arbeitsspeicher für Java |
| `LOCATION_RETENTION_DAYS` | `FP_LOCATION_RETENTION_DAYS` | `90` | Tage Standortverlauf |
| `MAP_STYLE_LIGHT` / `MAP_STYLE_DARK` | `FP_MAP_STYLE_LIGHT` / `FP_MAP_STYLE_DARK` | OpenFreeMap | Kartenstil |
| `MAP_SATELLITE` | `FP_MAP_SATELLITE` | Esri | `aus` = keine Satellitenansicht |
| – | `FP_MAP_SATELLITE_ATTRIBUTION` | Esri | Quellenangabe Satellit |
| – | `FP_MAP_STREET_TILES` / `FP_MAP_STREET_ATTRIBUTION` | Esri World Street Map | Einfache Karte für alte Infoscreen-Tablets |
| `NOMINATIM_URL` | `FP_NOMINATIM_URL` | openstreetmap.org | Adresssuche |
| `DATA_KEY` | `FP_DATA_KEY` | leer = `data-key.txt` | Datenschlüssel, **nie nachträglich ändern** |
| `HOLIDAYS_URL` | `FP_HOLIDAYS_URL` | openholidaysapi.org | Schulferien und Feiertage |
| `HA_URL` | `FP_HA_URL` | leer = aus | Home Assistant, Adresse (ab 0.9.0) |
| `HA_TOKEN` | `FP_HA_TOKEN` | leer = aus | Home Assistant, Langzeit-Token (ab 0.9.0) |
| – | `FP_TURN_SECRET`, `FP_TURN_URLS`, `FP_STUN_URLS` | setzt `turn.sh` | Anrufe über TURN (siehe 10) |
| – | `FP_TURN_HOME_NET` | leer | Eigene WLAN-Netze für TURN, z. B. `192.168.10.0/24` |
| `PRODUCT_LOOKUP_URL` | `FP_PRODUCT_LOOKUP_URL` | Open Food Facts | Barcode-Abgleich für den Vorrat (ab 0.10.0); `aus` = nie nachschlagen |
| `UPDATE_CHECK_URL` | `FP_UPDATE_CHECK_URL` | `info.json` aus `/etc/familyplaner/git` | Versionsprüfung für den Server-Zustand (ab 0.10.0); `aus` = keine Prüfung |

Die Spalte „–“ bei Docker heißt: Der Wert ist in `docker-compose.yml` fest eingestellt bzw. nicht vorgesehen.

---

## 4. Beispiel: Home Assistant eintragen (Smart-Home, ab 0.9.0)

1. **Token erzeugen:** In Home Assistant unten links auf das Profil → *Sicherheit* → **Langlebige Zugriffstoken** → *Token erstellen*, Name „Familyplaner“, Token kopieren (wird nur einmal angezeigt).
2. **Eintragen:**

   *Mit Docker* – `sudo nano /opt/familyplaner/deploy/.env`, am Ende:
   ```
   HA_URL=http://192.168.1.10:8123
   HA_TOKEN=<token>
   ```
   übernehmen:
   ```bash
   cd /opt/familyplaner/deploy && sudo docker compose up -d
   ```

   *Ohne Docker* – `sudo nano /etc/familyplaner/familyplaner.env`, am Ende:
   ```
   FP_HA_URL=http://192.168.1.10:8123
   FP_HA_TOKEN=<token>
   ```
   übernehmen:
   ```bash
   sudo systemctl restart familyplaner
   ```
3. **Erreichbarkeit vom Server aus prüfen** (muss `{"message":"API running."}` liefern):
   ```bash
   curl -s -H "Authorization: Bearer <token>" http://192.168.1.10:8123/api/
   ```
4. In der App als Elternteil *Smart-Home* → ＋ → Geräte freigeben.

Hinweise:
- Die Adresse muss **vom Server** aus erreichbar sein, nicht vom Handy.
- Mit Docker nicht `localhost` oder `127.0.0.1` eintragen: Das wäre der Container selbst. Die LAN-Adresse von Home Assistant verwenden (läuft Home Assistant auf demselben Rechner: dessen LAN-IP).
- Den Token wie ein Passwort behandeln. Die Einstellungsdatei ist nur für root (und bei Docker für Nutzer mit Docker-Rechten) lesbar.

---

## 5. Dienste: Status, Protokoll, Neustart

| Aufgabe | Mit Docker (im Ordner `/opt/familyplaner/deploy`) | Ohne Docker |
|---|---|---|
| Status | `sudo docker compose ps` | `systemctl status familyplaner caddy ntfy postgresql` |
| Server-Protokoll live | `sudo docker compose logs -f server` | `sudo journalctl -u familyplaner -f` |
| Letzte 100 Zeilen | `sudo docker compose logs --tail 100 server` | `sudo journalctl -u familyplaner -n 100` |
| Nur Fehler | `sudo docker compose logs server \| grep -i error` | `sudo journalctl -u familyplaner -p err` |
| Server neu starten | `sudo docker compose restart server` | `sudo systemctl restart familyplaner` |
| Alles neu starten | `sudo docker compose restart` | `sudo systemctl restart familyplaner caddy ntfy` |
| Stoppen / Starten | `sudo docker compose stop` / `sudo docker compose up -d` | `sudo systemctl stop familyplaner` / `sudo systemctl start familyplaner` |
| Caddy-Protokoll | `sudo docker compose logs caddy` | `sudo journalctl -u caddy` |
| ntfy-Protokoll | `sudo docker compose logs ntfy` | `sudo journalctl -u ntfy` |
| Caddy-Einstellungen neu laden | `sudo docker compose restart caddy` | `sudo caddy validate --config /etc/caddy/Caddyfile && sudo systemctl reload caddy` |
| Läuft der Server? | `curl -s https://<domain>/api/v1/health` | `curl -s http://127.0.0.1:8080/api/v1/health` |

---

## 6. Verwaltung (Mitglieder, Passwörter)

| Aufgabe | Mit Docker (im Ordner `/opt/familyplaner/deploy`) | Ohne Docker |
|---|---|---|
| Mitglieder auflisten (mit IDs) | `sudo docker compose exec server familyplaner-admin members` | `sudo familyplaner-admin members` |
| Passwort eines Elternteils zurücksetzen (min. 10 Zeichen) | `sudo docker compose exec server familyplaner-admin reset-password <e-mail> <neues-passwort>` | `sudo familyplaner-admin reset-password <e-mail> <neues-passwort>` |
| Alle Geräte eines Mitglieds abmelden | `sudo docker compose exec server familyplaner-admin logout-member <mitglieds-id>` | `sudo familyplaner-admin logout-member <mitglieds-id>` |
| Mitglied entfernen und abmelden – **alle Einträge bleiben** und lassen sich in der Eltern-App neu zuweisen (*Mehr → Familie → Daten ehemaliger Mitglieder*, ab 0.13.1) | `sudo docker compose exec server familyplaner-admin remove-member <mitglieds-id>` | `sudo familyplaner-admin remove-member <mitglieds-id>` |
| Mitglied **endgültig** mit allen Daten löschen (danach `ja` eingeben; Chats und Medien bleiben) | `sudo docker compose exec -it server familyplaner-admin remove-member <mitglieds-id> --daten-loeschen` | `sudo familyplaner-admin remove-member <mitglieds-id> --daten-loeschen` |
| Einrichtungs-Code anzeigen (solange keine Familie besteht) | `sudo docker compose exec server familyplaner-admin setup-code` | `sudo familyplaner-admin setup-code` oder `sudo journalctl -u familyplaner \| grep Einrichtungs-Code` |

---

## 7. Server aktualisieren

**Mit Docker**

1. Sicherung machen (siehe 9).
2. Neue Projektdateien über `/opt/familyplaner` kopieren. `deploy/.env` und `deploy/data` **nicht** überschreiben.
3. Bauen und starten:
   ```bash
   cd /opt/familyplaner/deploy && sudo docker compose up -d --build
   ```

**Ohne Docker**

| Weg | Befehl |
|---|---|
| Direkt von GitHub, erstes Mal | `sudo familyplaner-update --repo https://github.com/<konto>/<projekt>.git` |
| Direkt von GitHub, danach | `sudo familyplaner-update` (fragt: „Fotos und Videos (Medien) mitsichern? [J/n]“, Enter = ja) |
| … Sicherung mit Medien, ohne Nachfrage | `sudo familyplaner-update --media` |
| … Sicherung ohne Fotos und Videos | `sudo familyplaner-update --nomedia` |
| Anderer Zweig | `sudo familyplaner-update --branch <name>` |
| Von Hand (Dateien vorher nach `/opt/familyplaner-src` kopiert) | `cd /opt/familyplaner-src/deploy/native && chmod +x *.sh familyplaner-admin && sudo ./update.sh` (ohne Medien: `sudo ./update.sh --nomedia`) |

`familyplaner-update` bzw. `update.sh` sichern vorher nach `/var/backups/familyplaner`, bauen, starten neu und stellen die App aus `deploy/apk` bereit, wenn sie neuer ist. Ab 0.16.3 lässt sich die Sicherung ohne Medien machen (`--nomedia`): Datenbank, Schlüssel und Einstellungen sind dann gesichert, Fotos, Videos und Dateien nicht. Ohne Angabe fragt `familyplaner-update` nach; ohne Terminal (Cron) wird mit Medien gesichert. **Hinweis:** Beim ersten Update auf 0.16.3 läuft noch die alte Fassung des Befehls – sie kennt `--nomedia` nicht; also einmal nur `sudo familyplaner-update`.

**Zurück zur vorigen Version (ohne Docker)**, falls die neue nicht startet:
```bash
sudo systemctl stop familyplaner
sudo rm -rf /opt/familyplaner/server && sudo mv /opt/familyplaner/server.old /opt/familyplaner/server
sudo systemctl start familyplaner
```
Hat die neue Version die Datenbank schon umgebaut, zusätzlich die Sicherung aus `/var/backups/familyplaner` einspielen (siehe 9).

**Server kann GitHub nicht erreichen** („Could not resolve host: github.com“): DNS des Servers prüfen:
```bash
resolvectl status
getent hosts github.com
```

---

## 8. App-Update für die Handys bereitstellen

| Aufgabe | Mit Docker | Ohne Docker |
|---|---|---|
| Automatisch aus `deploy/apk` | – (von Hand, siehe unten) | passiert bei `sudo familyplaner-update` |
| Von Hand | siehe unten | `sudo familyplaner-apk /pfad/Familyplaner.apk <version> <versionCode> "Was ist neu"` |
| Aktuell bereitgestellt | `cat /opt/familyplaner/deploy/data/server/apk/info.json` | `sudo cat /var/lib/familyplaner/apk/info.json` |

*Mit Docker von Hand* (Version und versionCode aus `deploy/apk/info.json` bzw. `app/build.gradle.kts`):
```bash
cd /opt/familyplaner/deploy
sudo mkdir -p data/server/apk
sudo cp apk/Familyplaner.apk data/server/apk/app.apk
sudo cp apk/info.json data/server/apk/info.json
```

Die Handys melden das Update, wenn der **versionCode** höher ist als der installierte. Die APK muss mit demselben Schlüssel signiert sein wie die installierte App.

Notlösung, wenn das Update in einer alten App abbricht: am Handy im Browser `https://github.com/ReuschlerIT/Familyplaner/raw/main/deploy/apk/Familyplaner.apk` öffnen und installieren.

---

## 9. Sicherung und Wiederherstellung

| Aufgabe | Mit Docker | Ohne Docker |
|---|---|---|
| Sicherung von Hand | `sudo /opt/familyplaner/deploy/backup.sh /mnt/usb/familyplaner-backup` | `sudo /opt/familyplaner-src/deploy/native/backup.sh /mnt/usb/familyplaner-backup` |
| Ohne Fotos und Videos (ab 0.16.3) | `sudo /opt/familyplaner/deploy/backup.sh --nomedia /mnt/usb/familyplaner-backup` | `sudo /opt/familyplaner-src/deploy/native/backup.sh --nomedia /mnt/usb/familyplaner-backup` |
| Täglich um 3:15 (`sudo crontab -e`) | `15 3 * * *  /opt/familyplaner/deploy/backup.sh /mnt/usb/familyplaner-backup` | `15 3 * * *  /opt/familyplaner-src/deploy/native/backup.sh /mnt/usb/familyplaner-backup` |
| Was wird gesichert | Datenbank + `deploy/data/server` (mit Schlüssel); mit `--nomedia` ohne `deploy/data/server/media` | Datenbank + `/var/lib/familyplaner` + `/etc/familyplaner`; mit `--nomedia` ohne `/var/lib/familyplaner/media` |
| Aufbewahrung | 14 Tage (`KEEP_DAYS=30 …backup.sh …` für länger) | 14 Tage (ebenso) |
| Anzeige in der App (*Server-Zustand*, ab 0.10.0) | `deploy/data/server/last-backup.txt` | `/var/lib/familyplaner/last-backup.txt` |

Nach jeder erfolgreichen Sicherung schreibt das Skript Zeitpunkt und Zielordner in `last-backup.txt`; daraus liest die App das Alter der Sicherung. Älter als 2 Tage → Warnung.

**Wiederherstellen mit Docker**
```bash
cd /opt/familyplaner/deploy
sudo docker compose stop server
sudo docker compose exec -T db pg_restore -U familyplaner -d familyplaner --clean < /mnt/usb/familyplaner-backup/db_<datum>.dump
sudo tar -xzf /mnt/usb/familyplaner-backup/files_<datum>.tar.gz -C data
sudo docker compose up -d
```

**Wiederherstellen ohne Docker**
```bash
sudo systemctl stop familyplaner
sudo runuser -u postgres -- pg_restore -d familyplaner --clean --if-exists < /mnt/usb/familyplaner-backup/db_<datum>.dump
sudo tar -xzf /mnt/usb/familyplaner-backup/files_<datum>.tar.gz -C /
sudo systemctl start familyplaner
```

---

## 10. Anrufe über TURN (coturn)

Das Skript gibt es nur für die Installation **ohne Docker**. Ausführliche Anleitung: [Anleitung-Anrufe.md](Anleitung-Anrufe.md).

| Aufgabe | Befehl |
|---|---|
| Einrichten | `cd /opt/familyplaner-src/deploy/native && sudo FP_TURN_HOST=<turn-name> ./turn.sh` |
| Mit eigenem WLAN-Netz | `sudo FP_TURN_HOST=<turn-name> FP_TURN_HOME_NET=192.168.10.0/24 ./turn.sh` |
| Öffentliche IP von Hand | `sudo FP_TURN_HOST=<turn-name> FP_TURN_PUBLIC_IP=<ip> ./turn.sh` |
| Status | `systemctl status coturn` |
| Eingetragene Werte | `sudo grep TURN /etc/familyplaner/familyplaner.env` |
| Router/Firewall | UDP + TCP 3478 und UDP 49160–49200 an den Server weiterleiten |

Ändert sich die öffentliche IP, `turn.sh` erneut ausführen.

---

## 11. Installation

| | Mit Docker | Ohne Docker |
|---|---|---|
| Projekt ablegen in | `/opt/familyplaner` | `/opt/familyplaner-src` (nicht `/opt/familyplaner`) |
| Installieren | `cd /opt/familyplaner/deploy && sudo ./install.sh` | `cd /opt/familyplaner-src/deploy/native && chmod +x *.sh familyplaner-admin && sudo ./install.sh` |
| Ohne Rückfragen | – | `sudo FP_DOMAIN=<domain> ./install.sh` |
| Hinter einem anderen HTTPS-Proxy (z. B. Authelia) | – | `sudo FP_BEHIND_PROXY=1 ./install.sh`, siehe [Anleitung-HTTPS-Authelia.md](Anleitung-HTTPS-Authelia.md) |
| Erneut ausführen | gefahrlos, `.env` bleibt | gefahrlos, Passwörter und Daten bleiben |

Benötigte Ports von außen: TCP 80 und 443 (HTTPS), für Anrufe zusätzlich die TURN-Ports aus 10.

---

## 12. Datenschlüssel sichern

```bash
# Mit Docker
sudo cat /opt/familyplaner/deploy/data/server/data-key.txt
# Ohne Docker
sudo cat /var/lib/familyplaner/data-key.txt
```

Den Inhalt zusätzlich an einem sicheren Ort aufbewahren (z. B. Passwort-Manager). Ohne ihn sind Karten & Codes, Haushaltsbuch, Gesundheitsdaten, Abos und die Zeitkapsel nicht mehr lesbar. Nie nachträglich ändern.


---

## 13. Zugangsdaten tauschen (ab 0.10.0)

Wenn Passwörter oder Schlüssel auf einem Bildschirmfoto, in einem Chat oder in einer Datei zu sehen waren, erzeugt ein Befehl neue Werte. Die neuen Werte werden **nicht angezeigt**; eine Kopie der alten Einstellungen bleibt nur für root lesbar liegen (`*.bak-<datum>`, nach dem erfolgreichen Tausch löschen).

| | Mit Docker | Ohne Docker |
|---|---|---|
| Alles tauschen | `cd /opt/familyplaner/deploy && sudo ./rotate-secrets.sh` | `sudo familyplaner-rotate-secrets` |
| Nur einzelne Werte | – | `sudo familyplaner-rotate-secrets --db` (ebenso `--jwt`, `--turn`, kombinierbar) |
| Was wird getauscht | `DB_PASSWORD`, `JWT_SECRET` | `FP_DB_PASSWORD`, `FP_JWT_SECRET`, `FP_TURN_SECRET` (auch in `/etc/turnserver.conf`) |

- Handys und Infoscreens **bleiben angemeldet**: Die dauerhafte Anmeldung liegt als Prüfwert in der Datenbank; der JWT-Schlüssel signiert nur Zugangsmarken für 15 Minuten, die die App selbst erneuert.
- **Nicht** getauscht wird der Datenschlüssel (`FP_DATA_KEY` / `DATA_KEY`): Mit einem neuen Schlüssel wären Codes, Haushaltsbuch und Gesundheitsdaten nicht mehr lesbar.
- **Home-Assistant-Token** in Home Assistant erneuern: Profil → *Sicherheit* → *Langlebige Zugriffstoken* → neues Token anlegen, das alte löschen, dann in die Einstellungen eintragen (Abschnitt 4) und den Server neu starten.
- Danach im Browser-Infoscreen und in den Apps nichts tun – alles läuft weiter. Laufende Anrufe brechen beim TURN-Tausch einmal ab.

---

## 14. Signierte Release-App mit eigenem Schlüssel (ab 0.10.0)

Bisher wird die App als Debug-Version gebaut; der alte Signierschlüssel gilt als nicht mehr geheim. Für die Release-Version erzeugen die Eltern **selbst** einen neuen Schlüssel – auf dem eigenen PC, nicht auf dem Server, und **nie** im Repository (der Ordner `privat/` und `keystore.properties` sind von Git ausgenommen).

1. Schlüssel erzeugen (Java/Android Studio nötig; Passwort sicher aufbewahren, z. B. im Passwortmanager):
   ```powershell
   keytool -genkeypair -v -keystore privat\familyplaner-release.jks -alias familyplaner -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Im Projektordner die Datei `keystore.properties` anlegen:
   ```properties
   storeFile=privat/familyplaner-release.jks
   storePassword=<Passwort>
   keyAlias=familyplaner
   keyPassword=<Passwort>
   ```
   Alternativ als Umgebungsvariablen: `FP_KEYSTORE`, `FP_KEYSTORE_PASSWORD`, `FP_KEY_ALIAS`, `FP_KEY_PASSWORD`.
3. Bauen: `.\gradlew :app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`. Ohne Schlüssel bricht `deploy/apk/ins-repo.sh` bei unsignierten APKs ab.
4. Schlüsseldatei und Passwort **doppelt sichern** (z. B. USB-Stick im Schrank). Ohne genau diesen Schlüssel lassen sich später keine Updates mehr installieren.

**Wichtig beim Umstieg:** Die Release-App hat eine andere App-Kennung als die Debug-App. Sie wird **neben** der alten installiert, nicht darüber. Auf jedem Gerät (Handys, Infoscreen-Tablets) einmal: Release-App installieren → mit Code neu verbinden → alte App deinstallieren. Infoscreens im Kioskmodus vorher entsperren. Die Daten auf dem Server bleiben erhalten.

**Kindergeräte als Geräteeigentümer (ab 0.13.0):** Der Geräteeigentümer hängt an der Debug-App. Nach dem Umstieg auf die Release-App muss ein solches Kindgerät zurückgesetzt und neu eingerichtet werden ([Kindergeraete.md](Kindergeraete.md), Teil D, mit dem Paketnamen ohne `.debug`). Vorher in der Eltern-App den Kinderschutz pausieren.

---

## 15. Kindergeräte (ab 0.13.0)

Die Einrichtung am Kindgerät (normal oder als Geräteeigentümer, auch per `adb`) steht in [Kindergeraete.md](Kindergeraete.md). Auf dem Server ist **nichts einzustellen**: keine neuen Einstellungen, Ports oder Dienste. Es reicht das Update auf 0.13.0 (Abschnitt 7).

**Version prüfen**

| Mit Docker | Ohne Docker |
|---|---|
| `curl -s https://<domain>/api/v1/health` | `curl -s http://127.0.0.1:8080/api/v1/health` |

In der Antwort muss `"version":"0.13.0"` oder neuer stehen. Ältere Server kennen weder die PIN-Freigabe noch die Live-Ansicht; die App meldet dann einen Fehler.

**Schnittstellen** (nur zur Fehlersuche; alle brauchen eine Anmeldung)

| Pfad | Wer | Wozu | Grenze |
|---|---|---|---|
| `POST /api/v1/guard/unlock` | Kindgerät | Freigabe mit Eltern-PIN | 10 Versuche/Minute; nach 5 Fehlversuchen 15 Min. gesperrt, ab dem 10. 60 Min. |
| `POST /api/v1/guard/live` | Eltern | Live-Ansicht anfragen | 10/Minute |
| `GET /api/v1/guard/live/<id>` | Eltern, Kind | Zustand der Sitzung | – |
| `POST /api/v1/guard/live/<id>/state` | Eltern, Kind | Zulassen, Ablehnen, Beenden | – |
| `PUT /api/v1/guard/live/<id>/frame` | Kindgerät | Einzelbild hochladen (JPEG) | max. 800 KB je Bild |
| `GET /api/v1/guard/live/<id>/frame` | anfragender Elternteil | aktuelles Bild abholen | – |

Regeln, Status, Anfragen und Befehle laufen über den normalen Abgleich (`/api/v1/sync`) und die Push-Benachrichtigungen (ntfy).

**Vorgeschalteter Reverse-Proxy** (nginx, Nginx Proxy Manager, Traefik, OPNsense …): Die Live-Ansicht schickt Bilder bis 800 KB per `PUT`. Der mitgelieferte Caddy hat keine Größengrenze. Bei nginx muss `client_max_body_size` mindestens `1m` sein (nginx-Standard; für Fotos und Videos in der Galerie besser deutlich mehr, z. B. `200m`). Weitere Anpassungen sind nicht nötig.

**Protokoll**

| Aufgabe | Mit Docker (im Ordner `/opt/familyplaner/deploy`) | Ohne Docker |
|---|---|---|
| Meldungen zum Kinderschutz | `sudo docker compose logs server \| grep -i -E "kinderger\|guard"` | `sudo journalctl -u familyplaner \| grep -i -E "kinderger\|guard"` |
| Anfragen an die Schnittstellen (Caddy) | `sudo docker compose logs caddy \| grep /guard/` | `sudo journalctl -u caddy \| grep /guard/` |

**PIN-Sperre aufheben, Live-Sitzungen beenden**

Fehlversuche der Eltern-PIN und laufende Live-Sitzungen liegen nur im Arbeitsspeicher des Servers. Ein Neustart des Servers hebt alle PIN-Sperren auf und beendet alle Live-Sitzungen (Regeln, Freigaben und Anfragen bleiben erhalten):

| Mit Docker | Ohne Docker |
|---|---|
| `sudo docker compose restart server` | `sudo systemctl restart familyplaner` |

Eine vergessene PIN wird nicht auf dem Server zurückgesetzt, sondern in der Eltern-App neu festgelegt (*Kindergeräte → Eltern-PIN*). Sie ist nur als Hash gespeichert und kann nicht ausgelesen werden.

**Gespeicherte Daten**

Alles liegt verschlüsselt in der Tabelle `records` (Typen `guard_rules`, `guard_status`, `guard_request`, `guard_command`, `guard_settings`) und ist in der normalen Sicherung (Abschnitt 9) enthalten. Live-Bilder werden nicht gespeichert. Anzahl der Einträge ansehen (nur lesend):

Mit Docker:
```bash
cd /opt/familyplaner/deploy
sudo docker compose exec db psql -U familyplaner -d familyplaner -c "SELECT record_type, count(*), max(to_timestamp(updated_at/1000)) AS zuletzt FROM records WHERE record_type LIKE 'guard_%' AND NOT deleted GROUP BY record_type;"
```

Ohne Docker:
```bash
sudo runuser -u postgres -- psql -d familyplaner -c "SELECT record_type, count(*), max(to_timestamp(updated_at/1000)) AS zuletzt FROM records WHERE record_type LIKE 'guard_%' AND NOT deleted GROUP BY record_type;"
```

`guard_status` „zuletzt“ zeigt, wann sich zuletzt ein Kindgerät gemeldet hat.

**Notfälle**

| Lage | Was tun |
|---|---|
| Kind ist ausgesperrt, Eltern-Handy nicht greifbar | Anderer Elternteil: *Kindergeräte → Kind → Entsperren*. Oder am Kindgerät die Eltern-PIN eingeben. Telefon und Notruf gehen immer. |
| Alle Eltern-Handys weg | Passwort eines Elternteils zurücksetzen (Abschnitt 6, `reset-password`), auf einem neuen Handy anmelden, dann Kind → *Mehr → Kinderschutz aktiv* aus. |
| Kindgerät verloren oder gestohlen | Eltern-App: *Gerät → Klingeln* zum Wiederfinden, *Sperren*. Danach das Gerät des Kindes abmelden: `familyplaner-admin logout-member <mitglieds-id>` (meldet **alle** Geräte des Kindes ab, Abschnitt 6) oder in der App *Mehr → Angemeldete Geräte*. |
| Kind verlässt die Familie | Vorher Kinderschutz pausieren, dann `remove-member` (Abschnitt 6). Die Geräte des Kindes werden abgemeldet; seine Einträge samt Kinderschutz-Regeln bleiben und lassen sich in der Eltern-App einem anderen Kind zuweisen (*Mehr → Familie → Daten ehemaliger Mitglieder*). |
| Server war lange aus | Kindgeräte arbeiten mit den zuletzt bekannten Regeln weiter. Die PIN-Freigabe geht erst wieder, wenn der Server läuft. |

---

## 16. Daten ehemaliger Mitglieder (ab 0.13.1)

Beim Entfernen eines Mitglieds (App oder `remove-member` ohne `--daten-loeschen`) bleiben alle Einträge in der Datenbank. Zuweisen und Löschen geschieht in der Eltern-App unter *Mehr → Familie → Daten ehemaliger Mitglieder*; auf dem Server ist nichts einzustellen.

| Aufgabe | Mit Docker (im Ordner `/opt/familyplaner/deploy`) | Ohne Docker |
|---|---|---|
| Entfernte Mitglieder anzeigen (Status `REMOVED`) | `sudo docker compose exec server familyplaner-admin members` | `sudo familyplaner-admin members` |
| Protokoll zum Zuweisen | `sudo docker compose logs caddy \| grep /members/former` | `sudo journalctl -u caddy \| grep /members/former` |

Ein entferntes Mitglied lässt sich in der Eltern-App auch **erneut einladen** (ab 0.13.3): Beim Beitritt mit dem Code wird es mit derselben ID wieder aktiv. Dafür ist die Datenbank-Änderung `V6__invite_replace_devices.sql` nötig; sie läuft beim Server-Update automatisch.

Schnittstellen (nur Eltern): `GET /api/v1/members/former` (Liste mit Anzahl je Bereich), `POST /api/v1/members/former/<id>/transfer` (zuweisen), `DELETE /api/v1/members/former/<id>` (übrige Einträge endgültig löschen).

Vor größeren Zuweisungen empfiehlt sich eine Sicherung (Abschnitt 9). Rückgängig machen lässt sich eine Zuweisung, indem man das Ziel-Mitglied entfernt und die Einträge zurück zuweist; dabei wandern aber auch dessen eigene Einträge mit.
