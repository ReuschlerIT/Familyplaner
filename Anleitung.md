# Familyplaner – Anleitung

Stand: Version 0.8.4 (14. Dezember 2026)

Der Familyplaner besteht aus zwei Teilen:

- **Server:** läuft zu Hause auf einem Linux-Rechner, zum Beispiel einem Raspberry Pi oder einem Mini-PC. Er speichert alle Daten der Familie.
- **App:** für Android. Jedes Familienmitglied installiert sie auf seinem Handy.

Ohne Werbung, ohne Abo und ohne Google-Konto. Die Daten liegen nur auf eurem Server.

---

## Teil 1: Server einrichten

### 1.1 Was du brauchst

| Was | Hinweis |
|---|---|
| Linux-Rechner, der dauerhaft läuft | Siehe die Systemvoraussetzungen unten. |
| Internetanschluss mit **öffentlicher IPv4-Adresse** | Bei **DS-Lite** (oft bei Kabel- und Glasfaseranschlüssen) ist der Server von außen nicht per IPv4 erreichbar. Beim Anbieter nach einer öffentlichen IPv4 fragen, oder einen Tunnel-Dienst nutzen. |
| **Eigene Domain oder DynDNS-Name** | Zum Beispiel `familie.meinname.de`. Sie muss auf die IP-Adresse deines Anschlusses zeigen; ein DynDNS-Dienst hält das aktuell, wenn sich die IP ändert. |
| Zugang zum **Router** | Für die Portweiterleitung von 80 und 443. |
| E-Mail-Adresse | Für das kostenlose HTTPS-Zertifikat von Let's Encrypt. |

#### Systemvoraussetzungen für den Server

| | **Mindestens** | **Empfohlen** |
|---|---|---|
| **Gerät** | Raspberry Pi 4 (2 GB) oder ein alter PC/Laptop | Raspberry Pi 5 (4 oder 8 GB), Mini-PC (z. B. Intel N100) oder ein NAS mit Docker |
| **Prozessor** | 64 Bit (ARM64 oder x86-64), 2 Kerne | 4 Kerne |
| **Arbeitsspeicher (RAM)** | 2 GB plus 2 GB Auslagerungsspeicher (Swap) | 4 GB oder mehr |
| **Speicher** | 16 GB frei | SSD mit 128 GB oder mehr (Fotos und Videos wachsen mit der Zeit) |
| **Speichermedium** | SD-Karte (möglich, aber langsam und verschleißanfällig) | SSD, am Raspberry Pi per USB 3 oder NVMe |
| **Betriebssystem** | Debian 12, Ubuntu 22.04 LTS oder Raspberry Pi OS (64 Bit) | Debian 12 / Ubuntu 24.04 LTS / Raspberry Pi OS Bookworm (64 Bit) |
| **Software** | Docker mit Docker Compose v2 (installiert `install.sh` bei Bedarf selbst) – oder ohne Docker, siehe 1.9 | wie Mindestens |
| **Internet (Upload)** | 10 Mbit/s | 40 Mbit/s oder mehr (für Fotos und Videos von unterwegs) |
| **Sicherung** | zweites Laufwerk oder USB-Stick für `backup.sh` | externe Festplatte oder NAS, zusätzlich eine Kopie außer Haus |
| **Stromversorgung** | Original-Netzteil | zusätzlich eine USV, damit die Datenbank bei Stromausfall nicht beschädigt wird |

Hinweise:

- **Nur 64 Bit:** Ein 32-Bit-System, etwa ein altes Raspberry Pi OS oder ein Raspberry Pi 3 mit 32 Bit, wird nicht unterstützt.
- **Das erste Bauen braucht am meisten Speicher.** Der Server wird bei der Installation auf dem Gerät gebaut. Mit nur 2 GB RAM muss Swap eingerichtet sein, sonst kann das Bauen abbrechen. Auf Raspberry Pi OS geht das so: in `/etc/dphys-swapfile` den Wert `CONF_SWAPSIZE=2048` eintragen, dann `sudo systemctl restart dphys-swapfile`. Im laufenden Betrieb braucht der Server deutlich weniger, für eine Familie etwa 0,5 bis 1 GB RAM für alle Dienste zusammen.
- **Speicherbedarf grob:** Programme und Datenbank etwa 5 GB. Ein Foto belegt etwa 0,5 bis 1,5 MB (die App verkleinert es auf höchstens 2048 Pixel), ein Video bis zu 100 MB.
- Diese Werte sind Erfahrungswerte für die verwendeten Bausteine (Java-Server, PostgreSQL, ntfy, Caddy) und noch nicht auf echter Hardware gemessen.

### 1.2 Router vorbereiten

1. Dem Server im Router eine **feste lokale IP-Adresse** geben, zum Beispiel `192.168.178.50`.
2. **Portfreigaben** einrichten:
   - TCP **80** → Server (für das HTTPS-Zertifikat).
   - TCP **443** → Server (für App und Push).
3. **DynDNS** einrichten, im Router oder beim Domain-Anbieter, sodass `familie.meinname.de` auf die öffentliche IP zeigt.

Bei einer FRITZ!Box: *Internet → Freigaben → Portfreigaben* und *Internet → Freigaben → DynDNS*.

### 1.3 Installieren

Diese Anleitung nutzt Docker. Ohne Docker geht es mit den Skripten in `deploy/native/`, siehe **1.9**.

1. Den Projektordner auf den Server kopieren, zum Beispiel nach `/opt/familyplaner`, per USB-Stick, `scp` oder WinSCP.
   Nötig sind die Ordner `deploy`, `server`, `shared` und `gradle` sowie die Dateien `gradlew`, `settings.gradle.kts`, `build.gradle.kts` und `gradle.properties`.
2. Auf dem Server ein Terminal öffnen und ausführen:

   ```bash
   cd /opt/familyplaner/deploy
   chmod +x install.sh backup.sh
   sudo ./install.sh
   ```

3. Das Skript erledigt Folgendes:
   - Es installiert Docker, falls es fehlt.
   - Es fragt nach der **Domain** und der **E-Mail-Adresse**.
   - Es erzeugt zufällige Passwörter und legt sie in `deploy/.env` ab.
   - Es baut den Server und startet alle Dienste. Das dauert beim ersten Mal einige Minuten, auf einem Raspberry Pi auch länger.
   - Am Ende zeigt es die **Server-Adresse** und den **Einrichtungs-Code** an.

4. **Den Einrichtungs-Code notieren.** Mit ihm legst du in der App die Familie an. Er gilt nur einmal.

Danach laufen vier Dienste (Container):

| Dienst | Aufgabe |
|---|---|
| `db` | PostgreSQL-Datenbank |
| `server` | Familyplaner-Server |
| `ntfy` | Push-Benachrichtigungen ohne Google, erreichbar unter `https://<domain>/push` |
| `caddy` | HTTPS mit automatischem Zertifikat |

**Test:** Im Browser `https://familie.meinname.de/api/v1/health` öffnen. Es sollte eine kurze Antwort mit `"status":"ok"` und der Versionsnummer erscheinen.

### 1.4 Einstellungen in `deploy/.env`

Die Pflichtwerte legt `install.sh` an. Optional kannst du ergänzen (Vorlage: `deploy/env.example`):

> **Ohne Docker** stehen dieselben Einstellungen in `/etc/familyplaner/familyplaner.env`, jeweils mit `FP_` davor (z. B. `FP_HA_URL` statt `HA_URL`); übernehmen mit `sudo systemctl restart familyplaner`. Alle Befehle, Pfade und Einstellungen für beide Varianten in einer Übersicht: **[Serverbefehle.md](Serverbefehle.md)**.

| Einstellung | Bedeutung |
|---|---|
| `LOCATION_RETENTION_DAYS=90` | Wie viele Tage der Standortverlauf gespeichert wird. |
| `MAP_STYLE_LIGHT` / `MAP_STYLE_DARK` | Kartenstil. Standard ist OpenFreeMap, ohne Schlüssel. |
| `MAP_SATELLITE` | Satellitenbilder für die Karte. Standard: Esri World Imagery. `MAP_SATELLITE=aus` schaltet die Satellitenansicht ab. Ohne Docker heißt der Wert `FP_MAP_SATELLITE`. Nutzungsbedingungen von Esri beachten. |
| `NOMINATIM_URL` | Adresssuche (OpenStreetMap). |
| `DATA_KEY` | Schlüssel für die verschlüsselten Daten (siehe 1.6). Normalerweise leer lassen. |
| `HOLIDAYS_URL` | Quelle für Schulferien und Feiertage. Standard ist die OpenHolidays-API. |
| `HA_URL` / `HA_TOKEN` | Smart-Home über Home Assistant (ab 0.9.0): Adresse, unter der der Server Home Assistant erreicht, und ein Langzeit-Zugriffstoken. Ohne Docker: `FP_HA_URL` / `FP_HA_TOKEN`. Siehe 4.3. |

Nach einer Änderung ausführen:

```bash
cd /opt/familyplaner/deploy && sudo docker compose up -d
```

### 1.5 Sicherung (Backup) – unbedingt einrichten

`backup.sh` sichert die Datenbank und alle Dateien: Fotos, Videos, Belege und den Schlüssel. Ältere Sicherungen als 14 Tage werden gelöscht. Mit `backup.sh --nomedia /ziel` werden Fotos und Videos ausgelassen (ab 0.16.3) – kleiner und schneller, aber ohne Medien.

Einmal von Hand testen, Ziel zum Beispiel ein USB-Laufwerk:

```bash
sudo /opt/familyplaner/deploy/backup.sh /mnt/usb/familyplaner-backup
```

Täglich um 3:15 Uhr automatisch: `sudo crontab -e` öffnen und diese Zeile eintragen:

```
15 3 * * *  /opt/familyplaner/deploy/backup.sh /mnt/usb/familyplaner-backup
```

So stellst du die Datenbank wieder her:

```bash
cd /opt/familyplaner/deploy
sudo docker compose exec -T db pg_restore -U familyplaner -d familyplaner --clean < /mnt/usb/familyplaner-backup/db_<datum>.dump
```

Die Dateien stellst du so wieder her: Server stoppen, `files_<datum>.tar.gz` in `deploy/data/` entpacken, Server starten.

### 1.6 Wichtig: Der Datenschlüssel

Seit Version 0.5.0 sind diese Daten auf dem Server **verschlüsselt** gespeichert:

- Karten & Codes
- Haushaltsbuch
- Medikamente und Arzttermine
- Notfall-Infos

Der Schlüssel liegt in `deploy/data/server/data-key.txt`, außer du hast ihn in `.env` als `DATA_KEY` gesetzt.

- **Geht der Schlüssel verloren, sind diese Daten nicht mehr lesbar.** `backup.sh` sichert ihn mit. Am besten zusätzlich eine Kopie an einem sicheren Ort aufbewahren, zum Beispiel im Passwort-Manager.
- Den Schlüssel **nie nachträglich ändern**.

### 1.7 Verwaltung auf dem Server

Alle Befehle mit und ohne Docker gesammelt: [Serverbefehle.md](Serverbefehle.md).

Alle Befehle im Ordner `deploy` ausführen:

| Aufgabe | Befehl |
|---|---|
| Status der Dienste | `sudo docker compose ps` |
| Server-Protokoll ansehen | `sudo docker compose logs -f server` |
| Alles neu starten | `sudo docker compose restart` |
| Mitglieder auflisten | `sudo docker compose exec server familyplaner-admin members` |
| Elternteil hat das Passwort vergessen | `sudo docker compose exec server familyplaner-admin reset-password <e-mail> <neues-passwort>` (mindestens 10 Zeichen) |
| Alle Geräte eines Mitglieds abmelden, z. B. bei verlorenem Handy | `sudo docker compose exec server familyplaner-admin logout-member <mitglieds-id>` (die ID zeigt `members`) |
| Mitglied **entfernen** (abmelden; alle Einträge bleiben und lassen sich in der App neu zuweisen) | `sudo docker compose exec server familyplaner-admin remove-member <mitglieds-id>` |
| Mitglied **endgültig löschen** (Konto und alle eigenen Daten; Chats und Medien bleiben) | `sudo docker compose exec -it server familyplaner-admin remove-member <mitglieds-id> --daten-loeschen`, dann `ja` eingeben (siehe 4.3) |
| Einrichtungs-Code erneut anzeigen, solange noch keine Familie angelegt ist | `sudo docker compose exec server familyplaner-admin setup-code` |

### 1.8 Server aktualisieren

1. Neue Projektdateien über die alten kopieren. Den Ordner `deploy/data` und die Datei `deploy/.env` **nicht** überschreiben.
2. Vorher eine Sicherung machen (siehe 1.5).
3. Neu bauen und starten:

   ```bash
   cd /opt/familyplaner/deploy && sudo docker compose up -d --build
   ```

Datenbank-Änderungen spielt der Server beim Start automatisch ein.

### 1.9 Alternative: Installation ohne Docker

Wer kein Docker möchte, installiert alle Bausteine direkt auf dem System. Dafür liegen fertige Skripte in `deploy/native/`. Das Ergebnis ist dasselbe wie mit Docker, nur als normale Systemdienste:

| Dienst | Herkunft | erreichbar |
|---|---|---|
| `postgresql` | Paket der Distribution | nur lokal |
| `familyplaner` | aus dem Quellcode gebaut, läuft als eigener Benutzer `familyplaner` | nur lokal, `127.0.0.1:8080` |
| `ntfy` | offizielle Paketquelle `archive.ntfy.sh` | nur lokal, `127.0.0.1:2586` |
| `caddy` | Paket der Distribution (Ubuntu 22.04: offizielle Caddy-Quelle) | Ports 80 und 443 |

Java 17 kommt aus der Distribution. Debian 13 hat kein Java 17 mehr; dort nimmt das Skript Eclipse Temurin (`packages.adoptium.net`).

**Unterstützt:** Debian 12 und 13, Ubuntu 22.04 und 24.04, Raspberry Pi OS Bookworm, jeweils **64 Bit**. Die Systemvoraussetzungen aus 1.1 gelten genauso, nur ohne Docker.

> Vorher prüfen: Auf dem Rechner darf kein anderer Webserver (Apache, nginx) die Ports 80 oder 443 belegen. Das Skript bricht sonst mit einem Hinweis ab.

**Installieren**

1. Router vorbereiten wie in 1.2.
2. Den Projektordner auf den Server kopieren, und zwar nach **`/opt/familyplaner-src`**, nicht nach `/opt/familyplaner`: Dort wird der fertige Server installiert.
3. Ausführen:

   ```bash
   cd /opt/familyplaner-src/deploy/native
   chmod +x *.sh familyplaner-admin
   sudo ./install.sh
   ```

4. Das Skript fragt Domain und E-Mail ab und erledigt dann alles Weitere:
   - Es installiert die Pakete und legt Datenbank und Benutzer an.
   - Es erzeugt Passwörter.
   - Es baut den Server; das dauert beim ersten Mal 5 bis 15 Minuten.
   - Es richtet ntfy und Caddy ein und startet alles.
   - Am Ende zeigt es den **Einrichtungs-Code**. Weiter geht es mit Teil 2.

Macht schon ein anderer Rechner HTTPS für deine Domain (z. B. ein Reverse-Proxy mit Authelia), installierst du mit `sudo FP_BEHIND_PROXY=1 ./install.sh`; die Einrichtung des Proxys beschreibt `Anleitung-HTTPS-Authelia.md`.

Das Skript lässt sich gefahrlos erneut ausführen; vorhandene Passwörter und Daten bleiben erhalten. Eine vorhandene `/etc/caddy/Caddyfile` bzw. `/etc/ntfy/server.yml` wird als `.orig` gesichert.

**Wo liegt was?**

| Was | Ort |
|---|---|
| Server-Programm | `/opt/familyplaner/server` (die vorige Version liegt nach einem Update in `server.old`) |
| Daten (Fotos, Videos, **`data-key.txt`**) | `/var/lib/familyplaner` |
| Einstellungen (Passwörter, Domain, optionale Werte wie in 1.4) | `/etc/familyplaner/familyplaner.env` |
| Datenbank | PostgreSQL, Datenbank und Benutzer `familyplaner` |
| Caddy- und ntfy-Einstellungen | `/etc/caddy/Caddyfile`, `/etc/ntfy/server.yml` |

Das Skript trägt außerdem `127.0.0.1 <deine-domain>` in `/etc/hosts` ein. Damit erreicht der Server seine eigene Push-Adresse auch dann, wenn der Router kein „NAT-Loopback“ kann.

**Befehle ohne Docker**

| Aufgabe | Befehl |
|---|---|
| Status | `systemctl status familyplaner caddy ntfy postgresql` |
| Protokoll ansehen | `sudo journalctl -u familyplaner -f` |
| Neu starten (z. B. nach Änderung der Einstellungen) | `sudo systemctl restart familyplaner` |
| Einrichtungs-Code erneut anzeigen | `sudo journalctl -u familyplaner \| grep Einrichtungs-Code` oder `sudo familyplaner-admin setup-code` |
| Verwaltung (wie in 1.7) | `sudo familyplaner-admin members`, `… reset-password <e-mail> <passwort>`, `… logout-member <id>`, `… remove-member <id>` (entfernen, Daten bleiben), `… remove-member <id> --daten-loeschen` (endgültig löschen, siehe 4.3) |

**Sicherung ohne Docker**

`deploy/native/backup.sh` sichert Datenbank, Daten (mit Schlüssel) und Einstellungen. Ältere Sicherungen als 14 Tage werden gelöscht. Mit `--nomedia` (z. B. `backup.sh --nomedia /mnt/usb/familyplaner-backup`) bleiben Fotos und Videos draußen (ab 0.16.3). Täglich per `sudo crontab -e`:

```
15 3 * * *  /opt/familyplaner-src/deploy/native/backup.sh /mnt/usb/familyplaner-backup
```

So stellst du alles wieder her:

```bash
sudo systemctl stop familyplaner
sudo runuser -u postgres -- pg_restore -d familyplaner --clean --if-exists < /mnt/usb/familyplaner-backup/db_<datum>.dump
sudo tar -xzf /mnt/usb/familyplaner-backup/files_<datum>.tar.gz -C /
sudo systemctl start familyplaner
```

**Aktualisieren ohne Docker**

*Direkt von GitHub (empfohlen):* Liegt das Projekt in einem GitHub-Repository, genügt einmalig

```bash
sudo familyplaner-update --repo https://github.com/<name>/<repo>.git
```

Der Befehl merkt sich die Adresse (`/etc/familyplaner/git`), holt den neuesten Stand nach `/opt/familyplaner-src` und startet `update.sh` (Sicherung, Bauen, Neustart). Ab dann reicht `sudo familyplaner-update`; einen anderen Zweig wählt `--branch <name>`. Vor der Sicherung fragt der Befehl (ab 0.16.3): „Fotos und Videos (Medien) mitsichern? [J/n]“ – Enter = ja. Ohne Nachfrage: `sudo familyplaner-update --media` (mit Medien) oder `sudo familyplaner-update --nomedia` (ohne Medien). Läuft der Befehl nicht an einem Terminal (z. B. per Cron), wird mit Medien gesichert. Ein privates Repository braucht einen Zugang (z. B. Deploy-Key oder Token in der URL). Installiert wird der Befehl von `install.sh` und `update.sh`; beim ersten Mal also einmal wie unten von Hand aktualisieren.

*Von Hand:*

1. Die neuen Projektdateien über `/opt/familyplaner-src` kopieren.
2. Ausführen:

   ```bash
   cd /opt/familyplaner-src/deploy/native && chmod +x *.sh familyplaner-admin && sudo ./update.sh
   ```

`update.sh` macht zuerst eine Sicherung nach `/var/backups/familyplaner`, baut dann die neue Version und startet den Server neu. Startet die neue Version nicht, zeigt das Skript den Befehl, mit dem du zur alten Version zurückkehrst.

---

## Teil 2: App installieren

### 2.1 Familyplaner-App

Die App gibt es nicht im Play Store. Sie wird als APK-Datei installiert.

1. Die Datei `app-debug.apk` aufs Handy bringen, zum Beispiel per USB-Kabel, Cloud oder E-Mail an dich selbst. Sie liegt nach dem Bauen unter `app\build\outputs\apk\debug\`.
2. Die Datei auf dem Handy antippen.
3. Android fragt nach „Unbekannte Apps installieren“: für den Dateimanager oder Browser **erlauben**.
4. **Installieren** tippen.

Voraussetzung ist **Android 8.0** oder neuer.

> Updates: Eine neue APK einfach über die alte installieren, die Daten bleiben erhalten. Die neue APK muss auf demselben PC gebaut sein, sonst lehnt Android das Update ab.

### 2.2 ntfy-App (für sofortige Benachrichtigungen)

Damit Nachrichten, SOS und Erinnerungen **sofort** ankommen, braucht jedes Handy zusätzlich die kostenlose App **ntfy**. Es gibt sie im Play Store oder bei F-Droid. Die App muss nur installiert sein, eingerichtet wird nichts: Der Familyplaner meldet sich dort automatisch an.

Ohne ntfy kommen Meldungen nur etwa alle 15 Minuten, es sei denn, die **Dauerverbindung für Anrufe** ist an (ab 0.8.10 Standard, siehe 4.3). Sie hält selbst eine Verbindung zum Familien-Server; ntfy ist dann nicht nötig, schadet aber nicht.

### 2.3 Akku-Optimierung ausschalten

Viele Handys beenden Apps im Hintergrund. Dann kommen Benachrichtigungen zu spät, und der Standort wird nicht geteilt. In der App unter **Mehr → Benachrichtigungen** steht die passende Anleitung für dein Handy, zum Beispiel Samsung oder Xiaomi. Wichtig ist das für **Familyplaner und ntfy**.

---

## Teil 3: Familie einrichten

### 3.1 Erstes Elternteil: Familie anlegen

1. App öffnen und **„Neue Familie einrichten“** wählen.
2. Folgendes eingeben:
   - **Server-Adresse**, z. B. `familie.meinname.de`
   - **Einrichtungs-Code** vom Server
   - **Familienname**, dein Name und deine Farbe
   - **E-Mail und Passwort** (mindestens 10 Zeichen)
3. **„Familie anlegen“** tippen.

Danach bitte gleich einstellen:

- **Mehr → Familie & Wohnort:** Wohnort (für Wetter und Kleidungstipp) und ob neue Mitglieder bestätigt werden müssen.
- **Ferien & Betreuung → Bundesland** (oben rechts) für die Schulferien. Standard ist Thüringen.

### 3.2 Weitere Mitglieder einladen

1. Ein Elternteil öffnet **Mehr → Mitglied einladen**.
2. Die Rolle wählen:
   - **Elternteil:** darf alles.
   - **Kind:** mit Vorlage „unter 10“, „ab 10“ oder „Teenager“. Die Vorlage legt fest, welche Bereiche das Kind sieht und bearbeiten darf.
   - **Gast:** zum Beispiel Oma oder Babysitter, mit eingeschränkten Rechten.
3. Die App zeigt eine **Einladungs-ID** (`XXXX-XXXX`) und einen **QR-Code**. Die Einladung gilt nur einmal und läuft nach einer Weile ab.
4. Auf dem neuen Handy:
   - **„Mit Einladung beitreten“** wählen.
   - **QR-Code scannen**, oder Server-Adresse und ID von Hand eingeben.
   - Namen und Farbe wählen und **„Beitreten“** tippen.
5. Ist die Bestätigung eingeschaltet, nimmt ein Elternteil das neue Mitglied unter **Mehr → Beitrittsanfragen** an.

Kinder brauchen kein Passwort. Ihr Handy bleibt angemeldet.

### 3.3 Weiteres Gerät für ein Elternteil

Auf einem neuen Handy oder Tablet **„Als Elternteil anmelden“** wählen und Server-Adresse, E-Mail und Passwort eingeben.

**Tablet nur zum Spielen:** *Mehr → Angemeldete Geräte → Spiele-Tablet verbinden* verknüpft ein Tablet mit einer Person, zeigt dort aber nur die Familienspiele (ab 0.19.7, siehe 4.3).

### 3.4 Rechte anpassen

Unter **Mehr → Familienmitglieder** öffnet das Schild-Symbol neben einem Kind oder Gast die Rechte. Pro Bereich gibt es drei Stufen: **keins**, **lesen** oder **bearbeiten**. Dort wird auch der **Kinder-Modus** ein- oder ausgeschaltet; er bietet große Bildkacheln, Vorlesen und gesperrte Einstellungen.

Das **Haushaltsbuch** ist immer nur für Eltern.

---

## Teil 4: Die App benutzen

### 4.1 Grundlagen

- **Unten** sind die Hauptbereiche: Heute, Kalender, Aufgaben, Karte, Chat und **Mehr**. Unter „Mehr“ liegen alle Module und Einstellungen.
- **Startseite:** Oben stehen Datum, Begrüßung, Aktualisieren, Benachrichtigungen und dein Profilbild, darunter die Familie. Es folgt die Wetter-Kachel mit animiertem Himmel (Sonne, Wolken, Regen, Schnee, Gewitter, nachts Mond und Sterne), Temperatur, Kleidungstipp und 6-Tage-Vorschau. Darunter liegen alle Bereiche als Kacheln. Die Animation läuft auch, wenn am Handy „Animationen entfernen“ aktiv ist; abschalten kannst du sie unter *Mehr → Design*.
- **Kalender:** Oben wählst du die Ansicht **Monat**, **Woche**, **Tag** oder **Liste**. Die Woche beginnt am Montag, im Monat stehen die Kalenderwochen links. Mit den Pfeilen oder durch Wischen nach links/rechts blätterst du. In der Wochenansicht öffnet ein Tipp auf den Tag die Tagesansicht mit Zeitleiste. Die Farbe eines Termins ist die Farbe des Familienmitglieds. Die App merkt sich die zuletzt gewählte Ansicht.
- **Design** (*Mehr → Design*, gilt nur für dieses Handy): Hell, Dunkel oder wie das Handy, Akzentfarbe, Farben vom Hintergrundbild (ab Android 12), Schriftgröße, Ecken und ob die Bereiche als **Symbole** (Standard ab 0.14.0), **Liste** oder **Kacheln** erscheinen. „Zurücksetzen“ stellt das helle Standard-Design wieder her.
- **Kacheln anpassen** (Startseite unten oder *Mehr → Design*): Am Griff ⠿ ziehen verschiebt eine Kachel. Oben stellst du **alle Kacheln** auf eine Darstellung und wählst, wie viele Symbole in einer Zeile stehen (3 bis 6). Über das Symbol rechts wählst du je Kachel **Nur Symbol** (klein mit Namen, wie unter „Zuletzt geöffnet“), **Liste** (Zeile mit kurzer Info), **Kachel** (zwei nebeneinander), **Breit** (ganze Zeile) oder **Mit Inhalt** (ganze Zeile mit Inhalt: heutige Termine, offene Aufgaben, Einkaufsliste, Chats, Countdowns, Essen heute, Fahrten, Geburtstage). Das Auge blendet eine Kachel auf der Startseite aus, unter „Mehr“ bleibt sie erreichbar. „Nach Themen gruppieren“ aus erlaubt eine völlig freie Reihenfolge. „Standard“ stellt die ursprüngliche Anordnung wieder her.
- **Moderne Kacheln (ab 0.19.3, Standard):** Farbverlauf und buntes Symbol. Intensität, Farbverlauf und Deckkraft stellst du unter *Mehr → Design → Kachelfarben* mit Live-Vorschau ein. Ausschalten bringt die klassischen Kacheln zurück.
- **Farbige Kacheln (klassische Kacheln):** Die Kacheln sind hell eingefärbt, passend zur Farbe ihres Symbols. Unter *Kacheln anpassen* wählst du über die Palette je Kachel eine andere Pastellfarbe, „Ohne“ (weiß) oder „Automatisch“. Der Schalter „Farbige Kacheln“ schaltet alle Farben ab.
- **Schnell-Status:** Oben auf der Startseite setzt ein Tipp z. B. „ist auf dem Heimweg“. Über „Status setzen“ gibt es weitere Vorschläge oder einen eigenen Text. Die Familie sieht den Status, Kinder unter „Wo ist …?“. Er läuft nach einigen Stunden ab, eigene Texte am Ende des Tages.
- **Benachrichtigungsverlauf leeren:** in der Benachrichtigungszentrale oben rechts das Besen-Symbol. Löscht nur deine eigenen Benachrichtigungen, auf all deinen Geräten.
- **SOS-Fenster beim Kind:** neben „Telefon“ gibt es je Elternteil den Knopf **App** – ruft über WLAN an, auch ohne Handyempfang.
- **Handy suchen** (nur Eltern, *Mehr → Handy suchen* oder auf der Karte bei einer Person „Klingeln“): Das Handy klingelt laut und vibriert, auch wenn es lautlos ist. Es hört auf, wenn dort „Gefunden – Ton aus“ gedrückt wird, spätestens nach 3 Minuten. Ohne die ntfy-App kann es bis zu 15 Minuten dauern, bis das Handy die Anfrage bekommt. Damit es sofort klingelt, auf dem gesuchten Handy: ntfy installiert und verbunden (*Einstellungen → Benachrichtigungen → Selbsttest*), Familyplaner und ntfy bei der Akku-Optimierung **ausgenommen** (Samsung: *Akku → Hintergrundnutzungslimits*, beide nicht unter „Schlafende Apps“), und „Wecker und Erinnerungen“ erlaubt.
- **Routinen** (*Alltag planen → Routinen*): Wiederkehrende Erinnerungen, z. B. jeden Morgen um 7:00 „Schwimmsachen einpacken“ oder So–Do um 19:30 „Hausaufgabenheft vorschreiben“. Wochentage und Personen wählst du aus; jede gewählte Person wird auf dem eigenen Handy erinnert, auch Kinder. Für Erinnerungen genau auf die Minute fragt die App einmal nach der Erlaubnis „Alarme & Erinnerungen“.
- **Karte:** Sie ist immer hell und gut lesbar. Nur wer das dunkle Design nutzt und *Design → Karte auch dunkel* einschaltet, bekommt eine dunkle Karte.
- **Offline:** Alles funktioniert auch ohne Netz. Änderungen werden übertragen, sobald der Server wieder erreichbar ist.
- **Benachrichtigungen** stellst du unter **Mehr → Benachrichtigungen** ein: was du bekommst, eine Ruhezeit, und ein **Selbsttest** prüft, ob Push funktioniert.

### 4.2 Die Bereiche im Überblick

| Bereich | Wofür |
|---|---|
| **Heute** | Termine, Aufgaben, Essen, Fahrten, Geburtstage, Wetter und Countdowns auf einen Blick. |
| **Kalender** | Familientermine, auch wiederkehrend. Ferien, Feiertage, Reisen, Arzttermine und Fahrten erscheinen automatisch. Import aus dem Handy-Kalender über *Mehr → Kalender importieren*. |
| **Aufgaben** | Mit Bild, Punkten und Erledigt-Haken. Kinder bekommen eine Belohnungs-Animation. |
| **Anrufe** | Eigene Kachel: Familienmitglied antippen und per App anrufen (WLAN oder mobile Daten). Kinder und Gäste nur, wenn ein Elternteil es freigibt (siehe 4.3). |
| **Chat** | Familien- und Einzelchats mit Fotos, Sprachnachrichten und Dateien. **App-Anruf** über das Hörer-Symbol oben rechts: telefonieren über WLAN oder mobile Daten, ohne Telefonnummer (Einrichtung: [Anleitung-Anrufe.md](Anleitung-Anrufe.md)). Ein Anruf öffnet einen Anrufbildschirm zum Annehmen, klingelt und vibriert (siehe 4.5). |
| **Karte** | Wo ist wer? Standort teilen, Verlauf, **Sicherheitszonen** (z. B. Meldung „Lena ist in der Schule angekommen“; Ort per Adresssuche oder Tippen auf die Karte). Startet in **3D**; unten rechts umschalten zwischen **2D/3D** und **Satellit/Karte**. Zoomen mit zwei Fingern. |
| **Wo ist …?** | Zeigt, wo die Eltern sind. Haben sie einen Schnell-Status gesetzt (z. B. „ist auf dem Heimweg“), steht dieser dort. |
| **SOS** | Großer Knopf. **Kurz drücken:** schickt allen Eltern sofort eine Meldung mit Standort. **1 Sekunde halten** (der Kreis um den Knopf füllt sich): Meldung und ein sehr lauter Sirenenton, auch bei lautlosem Handy. Dazu öffnet sich ein Fenster mit großen Bildern der Eltern (und den Notfallkontakten): Antippen ruft direkt an. Das Fenster schließt ein Tipp daneben, die Zurück-Taste oder „Schließen“; „Jemanden anrufen“ öffnet es wieder. Der Ton hört erst auf, wenn man noch einmal kurz auf SOS drückt. Läuft er schon länger als 5 Sekunden, ist dafür die 4-stellige **Alarm-PIN** nötig, die Eltern unter *Mehr → SOS-Alarm-PIN* festlegen. Die App fragt einmal nach der Erlaubnis zum Telefonieren. |
| **Einkaufsliste** | Gemeinsam, mit Abhaken. Mehrere benannte Listen, jede mit eigenen Vorschlägen aus oft gekauften Artikeln (0.28.1). Auch als Widget. Oben rechts umschalten: nach Kategorien, einfache Liste oder **mit Bildern (für Kinder)** – große Bildkacheln. Im Kinder-Modus öffnen Kinder die Liste über „Einkaufsliste“ und können dort nur abhaken, nichts hinzufügen oder löschen. Die Ansicht gilt je Gerät. **Mengen** wie „2 Stk.“ oder „4x“ (0.30.0, siehe 4.3). |
| **Pinnwand** | Zettel und Fotos für alle. |
| **Notfall-Infos** | Allergien, Medikamente, Ärzte und Versicherung, auch offline lesbar. |
| **Essensplan** | Wochenplan, Rezepte (Import per „Teilen“ aus dem Browser), Kochmodus, Essenswünsche der Kinder. Reiter **Entdecken**: Rezeptvorschläge von Gaumenfreundin, Familienkost und Chefkoch mit Suche und Schnellfiltern (Schnell, Kinder, Vegetarisch …); antippen → *Importieren* legt das Rezept unter *Rezepte* ab. |
| **Stundenplan** | Pro Kind, mit A/B-Wochen, Ausfall und Vertretung. |
| **Fahrdienst** | Wer fährt wann wohin? Knopf „Ich fahre“, Hinweis, wenn niemand eingetragen ist. |
| **Taschengeld** | Automatische Gutschrift, Aufgaben-Bonus, Sparziele. |
| **Wunschzettel** | Reservierungen sieht der Beschenkte nie. |
| **Geburtstage** | Mit Erinnerung und geheimen Geschenkideen. |
| **Periodenkalender** | Zyklus, Vorhersage der nächsten Periode und der fruchtbaren Tage, Tagebuch, Import aus anderen Apps. Streng privat (siehe 4.5). Tag im Kalender antippen für Periodenbeginn, Notiz und Bearbeiten (4.4). |
| **Familienspiele** | Familien-Quiz, Strichmännchen, Tic-Tac-Toe, Vier in einer Reihe, Mühle, Dame, Zahlen-Rommé, Sudoku und Wahrheit oder Pflicht: alle spielen abwechselnd, wer dran ist, bekommt eine Benachrichtigung (siehe 4.3 und 4.4). |
| **Level & Sticker** | Erfahrungspunkte (XP) für erledigte Aufgaben und Spiele, Level 1 bis 100, Familien-Rangliste und Stickeralbum mit 1000 Stickern (siehe 4.3). |

### 4.3 Neu in Version 0.8.0 bis 0.33.0

**👶 Babyfon (0.32.0, ohne Konto ab 0.32.1, mehrere Räume ab 0.33.0)**

Ihr braucht zwei Geräte. Das Elternhandy muss mit einem **Elternkonto** angemeldet sein, das Babygerät braucht **kein Konto**. Server und Elternhandy müssen mindestens Version 0.32.1 haben.

*Babygerät ohne Konto einrichten (empfohlen für ein altes Handy oder Tablet)*

1. Familyplaner installieren und öffnen. Auf dem Einrichtungsbildschirm **Als Babyfon einrichten** antippen und die Freigaben erlauben. Es erscheint ein QR-Code.
2. Beide Geräte ins selbe WLAN bringen (kein Gäste-WLAN). Ohne WLAN geht es über Bluetooth, dann nah beieinander.
3. Am Elternhandy **Babyfon → Bei den Eltern** öffnen und den Code scannen.

Das Verschmelzen passiert dabei von selbst. Beim nächsten Start öffnet die App gleich das Babyfon. **Kopplung lösen** (Menü oben rechts) führt zurück zum Einrichtungsbildschirm. Das Babygerät sieht nichts aus eurem Familienplaner.

*Babygerät mit Elternkonto*

Ist auf dem Babygerät schon ein Elternkonto angemeldet, geht es über die Kachel:

1. Auf beiden Geräten die Kachel **Babyfon** öffnen.
2. Am Gerät im Kinderzimmer **Beim Baby** wählen. Es zeigt einen QR-Code.
3. Am eigenen Handy **Bei den Eltern** wählen und den Code scannen.
4. Am Babygerät unter **Vorbereitung** alles erlauben: Mikrofon, Kamera, *Nicht stören* und *Bildschirm sofort aus*.

*Mehrere Babyfone, für jeden Raum eines (ab 0.33.0)*

1. Im nächsten Raum ein weiteres Gerät als Babygerät einrichten, wie oben beschrieben.
2. Am Elternhandy im Babyfon **Weiteres Babyfon koppeln** antippen und den Code scannen.
3. Einen Namen vergeben, zum Beispiel „Kinderzimmer“. Das Babygerät übernimmt ihn. Ändern: Menü oben rechts → **Umbenennen**, an beiden Geräten.

Bis zu 6 Räume gehen gleichzeitig. Ab zwei Räumen zeigt das Elternhandy eine Übersicht. Der Regler oben gilt für alle Räume. Einen Raum antippen öffnet seine eigene Ansicht mit Regler, Kamera, Empfindlichkeit und den letzten Geräuschen. Macht dabei ein anderer Raum ein Geräusch, erscheint oben ein Hinweis zum Antippen. Der Ton mehrerer Räume läuft gleichzeitig.

*Vibration und Piepton (ab 0.33.0)*

Erkennt das Babyfon ein Geräusch, vibriert das Elternhandy und piept kurz. Unter **Bei einem Geräusch** schaltest du **Vibrieren** und **Piepton** einzeln ein und aus. Das gilt für alle Räume. Der Piepton richtet sich nach der Wecker-Lautstärke des Handys.

*Auch ohne Internet: Verschmelzen*

1. Beide Geräte nebeneinanderlegen, WLAN und Bluetooth einschalten.
2. Am Elterngerät auf **Jetzt verschmelzen** tippen und die Abfrage zu Bluetooth erlauben.
3. Die App testet beide Wege. Grüne Haken bedeuten: bereit.

Danach wählt die App selbst den besten Weg: direkt über WLAN, sonst über den Server, sonst über Bluetooth. Ohne Router geht auch der **Hotspot** eines der beiden Handys. Wi-Fi Direct wird nicht benutzt.

*Benutzen*

- An beiden Geräten den Regler auf **Start** schieben. Antippen reicht nicht, damit nichts aus Versehen passiert.
- Das Babygerät wird nach etwa 8 Sekunden dunkel und bleibt stumm. Einmal tippen (oder die Einschalttaste drücken) zeigt den Regler wieder.
- Bei einem Geräusch geht das Elternhandy an und zeigt Bild und Ton. Ist **Kamera automatisch** aus, kommt nur der Ton.
- **Ton durchgehend** überträgt auch die Stille, das sind rund 30 MB pro Stunde.
- **Empfindlichkeit** hat fünf Stufen. Probiert sie vor der ersten Nacht aus.
- **Pause** schaltet Mikrofon und Kamera ab. **Beenden** stellt Ton und „Nicht stören“ am Babygerät wieder her.
- Fehlt die Verbindung länger als 30 Sekunden, schlägt das Elterngerät Alarm. Dasselbe gilt bei höchstens 15 % Akku am Babygerät und bei stummem Mikrofon.

*Wichtig*

- Babygerät ans Ladegerät, mindestens einen Meter vom Bett entfernt und Kabel außer Reichweite.
- Das Babyfon ersetzt nicht die Aufsicht und ist kein medizinisches Gerät.
- *Bildschirm sofort aus* macht die App zum Geräteadministrator. Wer die App später deinstallieren will, muss das vorher in den Android-Einstellungen abschalten.

**Schiebepuzzle: Alben auswählen und neue Optik (0.31.1)**

- Unter **Foto** ein oder mehrere **Alben** antippen. **Alle** nimmt ein zufälliges Foto aus allen Alben.
- Die Steine sind jetzt farbig statt aus Holz. Jede Reihe hat ihre eigene Farbe.
- Bilder, die sich nicht laden lassen, werden übersprungen. Geht keins, steht der Grund dabei: *Fehler 404* heißt, dass die Bilddatei auf dem Server fehlt.

**Fünf neue Spiele (0.31.0)**

Alle stehen unter **Familienspiele** und bringen XP.

**🕵️ Geheimwort** (3 bis 8 Personen, am schönsten am selben Tisch)

1. Karte antippen und heimlich nachsehen. Alle sehen dasselbe Wort, nur eine Person erfährt, dass sie blufft.
2. Reihum einen Hinweis eintippen oder **Ich habe ihn laut gesagt** antippen.
3. Danach stimmen alle ab, wer blufft. Die bluffende Person rät stattdessen das Wort.
4. Richtig getippt: 10 Punkte. Nicht aufgeflogen: 15 Punkte, Wort erraten: 10 Punkte extra. Bei *Schwer* sieht die bluffende Person das Thema nicht.

**🌈 Kartenstapel** (2 bis 6 Personen, auch gegen den Computer)

- Eine Karte passt, wenn Farbe oder Zahl stimmt. Passende Karten stehen etwas höher. Passt nichts: **Karte ziehen**.
- **Aussetzen** überspringt die nächste Person, **Richtungswechsel** dreht die Reihenfolge um, **+2** lässt zwei Karten ziehen, der **Farbwunsch** passt immer.
- Wer zuerst keine Karten mehr hat, gewinnt die Runde und bekommt die Punkte der anderen: Zahlen nach Wert, Sonderkarten 20, Farbwunsch 40.
- *Leicht* beginnt mit 5 Karten, sonst sind es 7. Bei *Schwer* lässt sich „Zwei ziehen“ mit einer weiteren +2 weitergeben.
- Jede Farbe hat ein eigenes Zeichen (● ■ ▲ ◆), falls Farben schwer zu unterscheiden sind.

**🔍 Foto-Rätsel**

- Beim Start Alben auswählen. Verwendet werden nur Fotos, die alle Mitspielenden sehen dürfen.
- Das Bild beginnt stark vergrößert und zoomt langsam heraus. Jede Person hat einen Versuch; je früher richtig, desto mehr Punkte.
- *Leicht* und *Mittel*: das richtige Foto aus mehreren auswählen. *Schwer*: die Antwort eintippen, die anderen prüfen sie.

**🔢 Zahlenschieber** (allein)

- Wischen schiebt alle Steine. Gleiche Zahlen verschmelzen und verdoppeln sich. Schluss ist, wenn nichts mehr geht.
- Ab 200 Punkten gibt es XP, je mehr Punkte, desto mehr (höchstens 20).

**🖼️ Schiebepuzzle** (allein)

- **Schwierigkeit:** Leicht 3 × 3, Mittel 4 × 4, Schwer 5 × 5.
- **Motiv:** *Zahlen* auf farbigen Steinen oder *Foto*, zufällig aus den gewählten Alben.
- Einen Stein in derselben Reihe oder Spalte wie die Lücke antippen oder dorthin wischen. Mehrere Steine rutschen gemeinsam. Zahlensteine am richtigen Platz bekommen einen weißen Rand.
- Beim Foto zeigt 👁 das ganze Bild, solange man drückt. **12** blendet die Zahlen auf den Steinen ein oder aus.
- Jedes Puzzle ist lösbar. Weniger Züge und weniger Zeit bringen mehr Punkte. Gelöst gibt es 3 / 8 / 15 XP.

Zahlenschieber und Schiebepuzzle haben eine Familien-Bestenliste und merken sich am Gerät ein angefangenes Spiel.

**Zahlen-Rommé: letzten Zug ansehen (0.30.3)**

- Nach dem Ende einer Runde auf „Runde …: … gewinnt!“ tippen: Der Tisch erscheint so, wie er nach dem letzten Zug lag. Die zuletzt gelegten Steine sind grün.
- Noch einmal tippen zeigt wieder das Ergebnis mit den übrigen Steinen.

**Server-Zustand sucht nach neuer Version (0.30.2)**

- **Aktualisieren** (oben rechts im *Server-Zustand*) sucht sofort nach einer neuen Server-Version. Solange steht dort „Suche nach einer neuen Version …“.
- Danach erscheint „Server ist aktuell“ oder „Neue Version … verfügbar“ mit dem Zeitpunkt der letzten Prüfung. Zum Aktualisieren unten **Auf … aktualisieren** antippen.
- Ohne Antippen sucht der Server beim Öffnen der Seite höchstens einmal pro Stunde.

**Einkaufsliste bleibt beim Abhaken stehen (0.30.1)**

- Hakst du den obersten sichtbaren Artikel ab, springt die Liste nicht mehr nach unten zu „Im Wagen“. Der Artikel wandert dorthin, der nächste rückt nach.

**Einkaufsliste mit Mengen, Rezepte als Kacheln (0.30.0)**

- **Menge vor dem Hinzufügen:** Unter dem Eingabefeld mit **−** und **+** einstellen, dann den Artikel eintippen oder aus den Vorschlägen wählen. Danach steht die Menge wieder auf „ohne“.
- **Einheit:** Das Feld zwischen **−** und **+** antippen. Es gibt Stk., x, g, kg, ml, l, Packung, Flasche, Dose, Glas, Becher, Bund und weitere.
- **Direkt eintippen:** „2 Stk. Zitronen“, „4x Schnitzel“ oder „500 g Tomaten“ geht auch. Eine eingetippte Menge gilt vor der eingestellten.
- **Später ändern:** Stift neben dem Artikel antippen. **Ohne Menge** entfernt sie wieder.
- **Rezepte:** *Essensplan → Rezepte* zeigt Kacheln mit Bild, Dauer und Zahl der Zutaten. Lieblingsrezepte stehen vorn und tragen ein Herz.
- Die **Einkaufsliste 2.0** (Test in 0.29.0) gibt es nicht mehr. Listen und Einträge sind unverändert.

**Einkaufslisten: Vorschläge je Liste, Liste leeren (0.28.1)**

- **Name oben:** In der Übersicht steht der Name jetzt über der Kachel.
- **Vorschläge je Liste:** Jede Liste merkt sich ihre eigenen Artikel, die häufigsten zuerst. Ein Artikel erscheint schon ab der ersten Eingabe auf dieser Liste. *Vorschläge verwalten* (im Aufklappmenü oder unter **⋮**) gilt ebenfalls nur für die gewählte Liste.
- **Liste leeren:** Ist alles abgehakt, erscheint **Alles eingekauft: Liste leeren**. Jederzeit geht es auch über **⋮ → Liste leeren**. Die Liste und ihre Vorschläge bleiben, für den nächsten Einkauf tippst du sie einfach wieder an.
- **Liste löschen** entfernt auch ihre Vorschläge.

**Mehrere Einkaufslisten und Vorschläge (0.28.0)**

- **Übersicht:** *Einkaufsliste* öffnet jetzt alle Listen als Kacheln mit Vorschau, die zuletzt geänderte zuerst. **Neue Liste** fragt nach dem Namen, z. B. „Wocheneinkauf“ oder „Geburtstag“.
- **Umbenennen und löschen:** über **⋮** an der Kachel oder oben in der Liste. Beim Löschen verschwinden auch die Einträge, und zwar für die ganze Familie.
- **Hauptliste:** Eure bisherige Liste bleibt mit allen Einträgen erhalten. Auf ihr landet auch, was aus Vorrat, Chat und Infoscreen kommt. Sie lässt sich umbenennen und leeren, aber nicht löschen.
- **Vorschläge:** Ein Tipp ins Eingabefeld klappt die am häufigsten eingegebenen Artikel dieser Liste auf, beim Tippen nur die passenden. Mengen davor zählen nicht mit: „2x Milch“ und „Milch“ sind derselbe Artikel. Was schon offen auf der Liste steht, fehlt im Menü.
- **Eigene Vorschläge:** *Vorschläge verwalten* (unten im Aufklappmenü). Dort nimmst du eigene Artikel auf und entfernst andere mit **✕**. Entfernte kommen nicht von selbst wieder; unter „Entfernt“ holst du sie zurück. Die Vorschläge sehen alle in der Familie.
- **Einzelner Eintrag:** Lange drücken, um ihn zu löschen oder auf eine andere Liste zu verschieben.
- **Rezepte:** Bei *Zutaten auf die Einkaufsliste …* wählst du oben die Liste, sobald es mehrere gibt.
- **Widget und Infoscreen** zeigen die Einträge aller Listen zusammen. Steht einer nicht auf der Hauptliste, steht der Listenname dabei.

**Zahlen-Rommé: Regel fürs erste Auslegen wählen (0.27.1)**

Beim Start eines Spiels wählst du unter **Erstes Auslegen mit 30 Punkten**:

- **Summe aller Reihen** (wie bisher, voreingestellt): Alle eigenen Reihen ohne Joker zählen zusammen. 5 5 5 und 9 9 9 ergeben 42 Punkte und reichen.
- **Eine Reihe mit 30:** Eine einzelne Reihe ohne Joker muss mindestens 30 Punkte haben, zum Beispiel 10 10 10, 9 10 11 oder 4 5 6 7 8. Weitere eigene Reihen darfst du im selben Zug dazulegen.

Die Wahl gilt für das ganze Spiel und für alle, auch für den Computer. Bei **Eine Reihe mit 30** steht sie auch am Spieltisch. Laufende Spiele behalten die Summe.

**Raus mit dir! in 3D mit Farbwahl, stärkerer Rommé-Computer (0.27.0)**

- **Raus mit dir! – Farbe wählen:** Zur Wahl stehen Rot, Blau, Gelb, Grün, Lila, Orange und Schwarz. Wer das Spiel startet, legt die Farben im Startfenster fest. Tippst du dort auf eine vergebene Farbe, wird getauscht. Danach kann jede Person ihre Farbe unter **Deine Farbe** noch selbst auf eine freie wechseln, solange alle eigenen Figuren im Haus stehen, auch wenn gerade jemand anderes dran ist.
- **Raus mit dir! – 3D:** Das Brett ist räumlich, die Figuren hüpfen von Feld zu Feld und der Würfel rollt. Beim Rauswerfen kracht es, und die Figur fliegt im hohen Bogen zurück in ihr Haus. Im Ziel gibt es Sterne.
- **Zahlen-Rommé – Computer auf Schwer:** Er legt nicht mehr nur an, sondern baut den Tisch um. Er löst Steine aus anderen Reihen, tauscht Joker gegen den passenden Stein aus und bildet daraus neue Reihen. Einen Joker auf der Hand hebt er auf, bis er sich lohnt oder jemand fast fertig ist. Unten steht dann „… und baut den Tisch um“. **Leicht** und **Mittel** spielen wie bisher.

**Schätz-Duell auf Zeit und neue Farben für Turmbau (0.26.1)**

- **Schätz-Duell:** Nach **Los!** erscheint die Frage und die Zeit läuft: 40 Sekunden auf **Leicht**, 30 auf **Mittel**, 20 auf **Schwer**. Ist sie um, wird automatisch abgegeben, was gerade im Feld steht. Ein leeres Feld bringt keine Punkte.
- **Turmbau:** Jedes Stockwerk hat eine eigene kräftige Farbe, dahinter steht ein Abendhimmel, der sich mit der Höhe verändert.

**Sieben neue Spiele (0.26.0)**

Alle stehen unter **Familienspiele** und laufen auch im Querformat. Bis auf Turmbau bringen alle XP.

**So laufen die fünf Rundenspiele** (Stadt, Land, Fluss · Wortsuche · Labyrinth-Rennen · Schätz-Duell · Entweder – Oder)

- Alle bekommen dieselbe Aufgabe. Ihr könnt gleichzeitig spielen oder nacheinander, jede Person dann, wenn es passt. Bei Spielen auf Zeit läuft die Uhr erst ab **Los!**.
- Sind alle fertig, erscheint die Auflösung mit den Punkten, und die nächste Runde beginnt.
- Fehlt jemand länger, können Eltern oder wer das Spiel gestartet hat mit **Nicht warten – Runde auswerten** weitermachen.

**🌍 Stadt, Land, Fluss** (2 bis 8 Personen)

- Beim Start wählst du bis zu acht aus 16 Kategorien. Dann füllen alle zum selben Buchstaben die Felder aus. Ä, Ö und Ü zählen als A, O und U.
- Danach schaut ihr die Antworten gemeinsam an. Wer eine Antwort falsch findet, tippt sie an. Sie zählt nicht, wenn mehr als die Hälfte der anderen dagegen ist.
- 20 Punkte, wenn nur du etwas gefunden hast, 10 für eine eigene Antwort, 5 für eine doppelte.
- Zeit je Kategorie: 30, 20 oder 12 Sekunden. Auf **Schwer** kommen auch C, J und V vor.

**🔤 Wortsuche** (1 bis 8 Personen)

- Mit dem Finger Nachbarbuchstaben zu Wörtern verbinden, auch schräg. Jedes Feld zählt je Wort nur einmal.
- Punkte nach Länge: 3 Buchstaben 1, 4: 2, 5: 4, 6: 6, 7: 9, ab 8: 12. Hat nur eine Person das Wort gefunden, zählt es doppelt.
- Kennt das eingebaute Wörterbuch ein Wort nicht, kannst du es **trotzdem nehmen**. Dann entscheiden die anderen, ob es gilt.
- Stufen: 4 × 4 Felder und 3 Minuten, 5 × 5 und 2:30 Minuten oder 5 × 5 und 1:30 Minuten (Wörter ab 4 Buchstaben).

**🎯 Raus mit dir!** (2 bis 4 Personen, auch gegen den Computer)

- Das bekannte Laufspiel: Mit einer 6 kommt eine Figur ins Spiel, läuft einmal ums Feld und ins Ziel. Wer auf einer fremden Figur landet, schickt sie nach Hause.
- Nach einer 6 noch einmal würfeln. Geht ohne eine 6 gar nichts, hast du drei Versuche.
- Züge der anderen werden Feld für Feld vorgespielt.
- Stufen: **Leicht** mit 2 Figuren (kurzes Spiel), **Mittel** mit 4 Figuren, **Schwer** mit 4 Figuren und Rauswurfpflicht. Der Computer spielt je nach Stufe besser.

**🌀 Labyrinth-Rennen** (1 bis 8 Personen)

- In jeder Runde gibt es einen neuen, zufälligen Irrgarten, für alle denselben. Kugel mit dem Finger zur Fahne ziehen. Die schnellste Person bekommt 10 Punkte, danach 7, 5, 4 und 3.
- Stufen: 8 × 10, 12 × 15 oder 17 × 22 Felder.

**📏 Schätz-Duell** (2 bis 8 Personen)

- Alle schätzen dieselbe Zahl. Wer am nächsten dran liegt, bekommt 10 Punkte, danach 5 und 3, alle anderen 1. Genau getroffen bringt 5 extra.

**⚖️ Entweder – Oder** (2 bis 8 Personen)

- In jeder Runde kommt jede Person einmal dran: Sie wählt bei fünf Fragen, was ihr lieber ist. Die anderen tippen, wie sie sich entscheidet, und haben je Frage 10 Sekunden. Jeder richtige Tipp bringt 5 Punkte.

**🏗️ Turmbau** (allein, mit Familien-Bestenliste)

- Tippen, sobald der Block genau über dem Turm steht. Was übersteht, fällt ab. Drei perfekte Treffer hintereinander machen den Turm wieder breiter. Mit jedem Stockwerk werden die Blöcke schneller.

**XP:** wie bei den anderen Familienspielen für Sieg und Mitspielen, dazu Bonus-XP (höchstens 25 je Spiel), zum Beispiel für eigene Antworten, gefundene Wörter, gelöste Irrgärten, richtige Tipps und Rauswürfe. Vorzeitig beendete Spiele bringen nur 3 XP. Turmbau ist ein Arcade-Spiel und bringt keine XP.

**Neue Familienspiele: Malen & Raten, Schatzsuche auf See, Familien-Paare (0.25.0)**

Alle drei stehen unter **Familienspiele**, bringen XP und laufen auch im Querformat.

**🎨 Malen & Raten** (2 bis 8 Personen)

- Wer dran ist, sucht eins von drei Wörtern aus und malt es mit dem Finger. Es gibt neun Farben, einen Radiergummi, drei Strichstärken, Zurücknehmen und Löschen. Mit **Fertig** wird das Bild abgegeben.
- Die anderen sehen das Bild **live** entstehen und können sofort raten. Wer später dazukommt, sieht es als Film.
- Erraten bringt 10 Punkte und bis zu 5 extra für Schnelligkeit. Wer gemalt hat, bekommt 5 Punkte je Person, die das Bild errät. Groß- und Kleinschreibung, Umlaute und Artikel sind egal; bei einem falschen Buchstaben steht „fast richtig!“ da.
- Haben alle geraten oder aufgegeben, malt die nächste Person. Wer gemalt hat, kann mit **Auflösen und weiter** auch früher weitermachen.
- Stufen: **Leicht** einfache Wörter, **Mittel** gemischt, **Schwer** knifflige Wörter wie „Heimweh“ oder „Stau“.

**🚢 Schatzsuche auf See** (zu zweit oder gegen den Computer)

- Zuerst verstecken: Schiff oder Truhe antippen und dann das neue Feld antippen; ein ausgewähltes Schiff noch einmal antippen dreht es. **Neu mischen** verteilt alles zufällig. Schiffe dürfen sich nicht berühren.
- Danach sucht ihr abwechselnd. Bei einem Treffer oder einer Truhe bist du noch einmal dran, bei Wasser ist die andere Seite an der Reihe.
- Truhen bringen 2 Punkte und ein Extra: **🔭 Fernrohr** zeigt 3 × 3 Felder, **💥 Salve** untersucht ein Feld und seine vier Nachbarn. Zum Benutzen erst das Extra, dann das Feld antippen.
- Stufen: 6 × 6, 8 × 8 oder 10 × 10 Felder. Der Computer spielt je nach Stufe stärker.

**🎴 Familien-Paare** (1 bis 6 Personen)

- Zwei Karten aufdecken. Gleiche Karten gehören dir und du bist noch einmal dran. Züge der anderen werden dir vorgespielt, auch wenn du erst später öffnest.
- Beim Start wählst du die **Motive**: **Standardmotive** (Gemischt, Tiere, Essen, Fahrzeuge, Natur, Dinge) oder **Fotos aus der Galerie** (alle oder einzelne Alben, die Fotos werden zufällig gezogen).
- Zur Auswahl stehen nur Alben, die alle Mitspielenden sehen dürfen. Gebraucht werden 6, 10 oder 15 Fotos, je nach Stufe.
- **Zweiter Versuch für Jüngere:** Wer dort ausgewählt ist, darf nach einem Fehlversuch noch einmal aufdecken.
- Stufen: 12, 20 oder 30 Karten.

**XP:** wie bei den anderen Familienspielen für Sieg und Mitspielen. Dazu Bonus-XP (höchstens 25 je Spiel): 2 je erratenem Bild und je Person, die dein Bild errät, 3 je Truhe, 1 je Paar und 2 für jedes Paar direkt nach einem anderen.

**Kindergerät: Ausschalten und Lautstärketasten nur mit Eltern-PIN (0.24.0)**

Unter *Kindergeräte → Kind → Mehr* gibt es die Karte **Tasten nur mit Eltern-PIN**. Beide Schalter sind zunächst aus.

- **Ausschalten nur mit PIN:** Das Ausschaltmenü (Ausschalten, Neustart) lässt sich nicht mehr öffnen.
  - Am sichersten ist das als Geräteeigentümer mit eingeschaltetem *Familyplaner-Launcher als Startseite*. Android blendet dann auch die Schnelleinstellungen (WLAN, Taschenlampe …) und die Übersicht der zuletzt geöffneten Apps aus. Startseite, Benachrichtigungen und Sperrbildschirm bleiben.
  - Ohne Geräteeigentümer schließt die Bedienungshilfe das Menü sofort wieder und fragt nach der PIN.
- **Laut-/Leise-Tasten nur mit PIN:** Die Tasten wirken nicht mehr, ein kurzer Hinweis erscheint. Dafür muss am Kindgerät die Bedienungshilfe eingeschaltet sein. Während eines Telefonats bleiben die Tasten frei.
- **PIN eingeben:** Unten auf der Kinder-Startseite stehen **🔒 Ausschalten** und **🔒 Lautstärke**. Alternativ eine gesperrte Lautstärketaste etwa eine Sekunde gedrückt halten. Ausschalten ist danach 5 Minuten frei, die Lautstärke wahlweise 1, 5, 15 oder 60 Minuten.
- Eine allgemeine Freigabe mit der Eltern-PIN („alles frei“) gilt auch für die Tasten. Eltern können die Lautstärke weiterhin aus der Ferne unter *Gerät* einstellen.

**Behoben: Sperrbildschirm auf der Kinder-Startseite (0.24.0)**

War beim Sperren („Jetzt sperren“, Sperrzeit) gerade die Kinder-Startseite offen, konnte sich der Sperrbildschirm sofort wieder schließen. Jetzt bleibt er stehen.

**Würfelglück: Punkteblock als Tabelle (0.24.0)**

- Der Block ist aufgebaut wie auf Papier: oben Einser bis Sechser mit Gesamt, Bonus und Summe, unten die Figuren mit Summe unten, Summe oben und Gesamt. Jede Person hat eine Spalte, daneben steht, was ein Feld zählt.
- Würfel und Block passen zusammen auf den Bildschirm. Im Querformat stehen die beiden Hälften nebeneinander (ab fünf Personen untereinander).
- Mögliche Punkte sind gelb hinterlegt. Zum Eintragen genügt ein Tipp irgendwo in die Zeile.
- Alle Würfel haben schwarze Augen.

**Kinder-Startseite: „Bitte aufladen!“ bei leerem Akku (0.23.0)**

- Hat das Kinderhandy nur noch **15 % Akku oder weniger** und steckt kein Ladegerät, erscheint bei jedem Einschalten des Displays groß die Meldung **Akku fast leer!** mit einem Stecker mit Blitz und dem Akkustand.
- Mit **Okay, mache ich** lässt sie sich wegdrücken. Beim nächsten Einschalten ist sie wieder da, bis ein Ladegerät angeschlossen wird. Dann verschwindet sie von selbst.
- Sie erscheint auch über dem Sperrbildschirm und über anderen Apps. Anrufe und klingelnde Wecker haben Vorrang.
- Eingeschaltet ist sie automatisch auf allen Geräten mit Kinder-Startseite (Familyplaner-Launcher).

**Eigenen Standort zeitweise vor Kindern verbergen (0.23.0)**

Unter **Mehr → Standort teilen** gibt es für Eltern die Karte **Zeitweise vor Kindern verbergen**. Sie erscheint, wenn **Kinder dürfen meinen Standort sehen** eingeschaltet ist. Jedes Elternteil legt die Regeln für sich selbst fest.

- **+ Nach Ort:** Sicherheitszone auswählen und festlegen, wann dein Standort verborgen ist: sobald das Kind die Zone **betritt** (bis es sie verlässt) oder sobald es sie **verlässt** (bis es zurück ist).
- **+ Nach Rhythmus:** Anfang und Ende des ersten Zeitraums wählen und alle wie viele Wochen er sich wiederholt. Beispiel: Freitag 15:00 Uhr bis Montag 08:00 Uhr, alle 2 Wochen. Die nächsten drei Zeiträume stehen zur Kontrolle darunter.
- **Gilt für:** alle Kinder oder nur bestimmte.
- Mehrere Regeln sind möglich. Es genügt, wenn eine zutrifft.
- Oben in der Karte steht, für welche Kinder du **gerade verborgen** bist. Regel antippen zum Ändern, mit ✕ löschen.
- Verborgen bist du überall, wo Kinder deinen Standort sehen könnten: auf der Karte, bei „Wo ist …?“ und bei „Wer ist wo“. Andere Eltern sehen dich weiterhin und du siehst dein Kind weiterhin.
- Kinder bekommen keinen Hinweis auf die Regeln. Ein von Hand gesetzter Status („ist auf dem Heimweg“) bleibt für alle sichtbar.

**Haustier: ein Leben in 6 Monaten, Abschied und neues Tier (0.22.0)**

- **Alter:** Ein Haustier wird jetzt in 6 Monaten groß, vorher dauerte es 10 Jahre. Baby (ab Einzug), Kleinkind (ab 1 Monat), Teenager (ab 2 Monaten), Erwachsen (ab 3 Monaten), Weiser Senior (ab 6 Monaten). Das gilt auch für Tiere, die schon da sind.
- **Aussehen:** Jede Stufe sieht anders aus. Babys sind klein und hell mit großem Kopf, danach werden die Tiere größer und kräftiger in der Farbe. Erwachsene sind am größten und dunkelsten, Senioren sind weiß.
- **Abschied:** Eine Woche nach dem 6. Monat ist es Zeit, Tschüss zu sagen. Öffnet die Besitzerin oder der Besitzer **Haustier**, schwebt das Tier als Geist mit einer ruhigen Melodie in den Himmel (etwa 25 Sekunden). Vorher passiert nichts, das Tier wartet als Senior im Garten.
- **Neues Tier:** Danach öffnet sich gleich die Auswahl für ein neues Tier. Mit **Später** geht es auch ein andermal. Die Fotos bleiben im Album.
- **Hybrid-Tiere** gehen erst, wenn alle, denen sie gehören, sich verabschiedet haben. Ein Hybrid-Baby ist möglich, solange beide Eltern-Tiere erwachsen sind, also zwischen 3 und 6 Monaten.
- **Ball spielen:** Dein Tier hüpft jetzt bei jedem Tippen, auch ohne Treffer. Ein viel zu früher Tipp kostet nicht mehr den Versuch, und du hast etwas mehr Zeit. Getippt werden kann überall auf dem Bild. Tippe, wenn der Ring grün wird.
- **Schwimmen gehen:** In der Karte deines Tiers gibt es **🛟 Schwimmreifen** und **🏊 Schwimmflügel**. Dein Tier läuft zum See, schwimmt etwa 15 Sekunden und bekommt dafür **+25 Spaß**. Das kostet etwas Energie, sehr müde Tiere müssen erst schlafen.
- **Freie Tiere:** Tierarten, die sich noch niemand ausgesucht hat, laufen jetzt auch im Garten herum. Sie haben das Schild **frei** und brauchen keine Pflege. Sucht jemand das Tier aus, zieht es als Baby ein.

**Zahlen-Rommé: Steine vormerken und live zusehen (0.21.0)**

- **Vormerken:** Eigene Steine lassen sich jederzeit antippen, auch wenn andere dran sind. Mit **📌** werden die ausgewählten Steine zu einer Gruppe, die vorne auf der Ablage steht. Du kannst mehrere Gruppen anlegen.
- **Grüner Rahmen:** Die Gruppe ist eine gültige Reihe, ihre Punkte stehen daneben. Bist du dran, legt **▲** sie mit einem Tippen aus. **Oranger Rahmen:** noch keine gültige Reihe, zum Beispiel Steine zum Anlegen. Das 📌 an der Gruppe wählt alle ihre Steine aus.
- **Ändern:** Einen Stein auf eine Gruppe ziehen nimmt ihn dazu, daneben auf die Ablage ziehen nimmt ihn heraus. Vorgemerkte Steine antippen und **📌✕** löst sie aus der Gruppe.
- Die Vormerkungen sehen die anderen nicht. Sie bleiben gespeichert, bis die Steine gelegt sind oder die Runde vorbei ist, aber nur auf diesem Gerät.
- **Live auslegen:** Während jemand Steine legt oder Reihen umbaut, sehen die anderen das sofort auf ihrem Tisch („👀 … legt gerade aus“). Neue Steine sind hellblau. Nimmt die Person etwas zurück, verschwindet es wieder. Erst **Fertig** macht den Zug gültig.

**Alle Familienspiele im Querformat (0.21.0)**

- Alle Spiele mit **XP**-Zeichen nutzen jetzt quer gehalten den ganzen Bildschirm: links das Spielfeld in voller Höhe, rechts Punkte und Tasten. Zurück und **⋮** stehen ganz links.
- Beim Drehen läuft das Spiel einfach weiter: Die Quizfrage samt Restzeit, angefangene Züge und noch nicht bestätigte Rommé-Steine bleiben erhalten.

**Mühle: erst setzen, dann wegnehmen (0.21.0)**

- Schließt du eine Mühle, liegt dein Stein sofort auf dem Brett. Erst danach sind die Steine rot markiert, die du wegnehmen darfst.
- Verklickt? Den eben gesetzten Stein noch einmal antippen nimmt ihn zurück, solange du noch nichts weggenommen hast.

**Beliebig viele Fotos auf einmal hochladen (0.20.3)**

- **+** im Album öffnet jetzt die Bilder-Ordner des Handys. Dort lassen sich beliebig viele Fotos markieren (ein Foto lange drücken, dann weitere antippen), über **⋮ → Alle auswählen** auch alle eines Ordners. Bisher waren es höchstens 30.
- Videos stehen in derselben Auswahl unter **☰ → Videos**.
- Das Hochladen läuft im Hintergrund weiter, auch wenn du das Album verlässt. Den Stand zeigen das Album und eine Benachrichtigung. *Abbrechen* stoppt den Rest, schon Hochgeladenes bleibt.
- Fehlt das Netz, geht es später von selbst an derselben Stelle weiter. Einzelne Videos dürfen weiterhin höchstens 100 MB groß sein.

**Bilderrahmen: weicher Rand bei Hochkant-Bildern (0.20.3)**

- Der Hintergrund links und rechts ist jetzt wirklich weichgezeichnet und nicht mehr pixelig.

**Bilderrahmen mischt alle Alben (0.20.3)**

- In zufälliger Reihenfolge wechselt der Bilderrahmen jetzt zwischen allen gewählten Alben. Auch ein neu hinzugefügtes Album läuft nicht mehr am Stück durch.
- Aus großen Alben kommen mehr Bilder als aus kleinen. Innerhalb eines Albums ist jedes Bild einmal dran, bevor sich eines wiederholt. Bilder aus kleinen Alben kommen deshalb früher wieder.

**Zwei weitere Uhren, Sekunden überall, Wetter-Icon (0.20.2)**

- Neue Stile „Eisblau“ (feine leuchtende Ziffern, Doppelpunkt und Sekunden in Hellblau) und „LED-Tafel“ (weiße Punkte, Doppelpunkt und Sekunden in Rot). Damit sind es 37 Stile.
- „Sekunden anzeigen“ wirkt jetzt bei jeder Uhr, auch bei Fein, Buchstabenfeld, In Worten, Zweigeteilt und Einzeiger. Zeigeruhren haben einen Sekundenzeiger oder einen Punkt, der im Kreis läuft.
- Neuer Schalter „Wetter als Icon anzeigen“ unter Mehr → Infoscreens → Vollbild-Uhr. Das Icon steht neben dem Datum und zeigt das aktuelle Wetter am Wohnort der Familie, nachts mit Mond.

**Bilderrahmen: Video-Schleife und besserer Zufall (0.20.2)**

- Enthält die Auswahl nur ein einziges Video, läuft es endlos. Bisher blieb es am Ende stehen.
- „Zufällige Reihenfolge“ zeigt jedes Bild einmal, bevor sich eines wiederholt. Der Rahmen merkt sich, was schon lief, auch über einen Neustart hinweg. Neue Bilder kommen noch in derselben Runde dran.

**15 weitere Uhren (0.20.1)**

- Neu in der Auswahl: Elegant, Schreibmaschine, Kontur, Gestapelt, Streifen, Farbverlauf, Retro, Pixel, Quadratisch, Punktkreis, Tortenuhr, Einzeiger, Sonne & Mond, Sanduhr und Wasserstand. Damit sind es 35 Stile.
- Leuchtziffern, Punktmatrix, Binär und Buchstabenfeld zeigen nur noch, was zur Uhrzeit gehört. Die blassen Platzhalter dahinter sind weg.

**Status, Vollbild-Uhr und Verbinden per QR-Code (0.20.0)**

- **Status:** Unter *Mehr → Infoscreens* steht bei jedem Infoscreen ein grüner Punkt mit „Verbunden“ oder ein roter mit „Getrennt“, dazu seine IP-Adresse im Heimnetz. Ist er getrennt, siehst du, wann er zuletzt da war. In den Einstellungen des Infoscreens stehen zusätzlich App-Version und Gerät. Die Anzeige erneuert sich alle 5 Sekunden.
- **Infoscreen ohne Kamera verbinden:**
  1. Auf dem Rahmen den Familyplaner öffnen und „Als Infoscreen einrichten“ antippen. Er zeigt einen QR-Code.
  2. Auf dem Elternhandy *Mehr → Infoscreens → QR-Code vom Infoscreen scannen* antippen.
  3. Namen eingeben oder einen vorhandenen Infoscreen wählen, dessen Einstellungen das Gerät übernehmen soll, dann „Verbinden“.
  - Handy und Rahmen müssen im selben Heimnetz sein. Der QR-Code gilt nur, solange er zu sehen ist. Sind die Netze durch eine Firewall getrennt, muss das Handy den Rahmen über TCP-Port 47810 erreichen.
- **Vollbild-Uhr:** *Mehr → Infoscreens → Infoscreen antippen → Vollbild-Uhr*. „Immer“ oder „Zu festen Zeiten“ (von–bis, auch über Mitternacht), 20 Stile, Hintergrundfarbe, auf Wunsch eigene Farbe für Ziffern und Zeiger, Datum und Sekunden. Danach „Speichern“. Antippen am Infoscreen zeigt für eine Minute die normale Ansicht.

**Home-Taste am Infoscreen ausgeblendet (0.19.11)**

- Die Home-Taste zum Entsperren erscheint erst, wenn jemand den Bildschirm berührt, und verschwindet nach 8 Sekunden wieder. Also: einmal antippen, dann die Home-Taste unten 5 Sekunden halten.

**Infoscreen entsperren (0.19.10)**

- **Am Tablet:** Unten in der Mitte des Infoscreens ist jetzt eine kleine **Home-Taste**. **5 Sekunden halten** löst die Fixierung; ein Ring zeigt, wie lange noch. Kurzes Antippen zeigt nur den Hinweis.
- **In der Eltern-App:** *Mehr → Infoscreens* → Fernbedienungs-Symbol → **🔓 Entsperren** oder **🔒 Fixieren**. Dafür müssen Server und Infoscreen Version 0.19.10 haben.
- **Danach** steht am Tablet „Fixierung gelöst“ mit den Knöpfen **Wieder fixieren**, **Startbildschirm** und **Einstellungen**. Der Infoscreen läuft weiter und bleibt gelöst, bis jemand wieder fixiert oder die App bzw. das Tablet neu startet. Ohne Geräteverwaltung fragt Android beim Fixieren erneut nach dem Anheften.
- **Echte Home-Taste am Gehäuse** (z. B. ältere Samsung-Tablets): Android meldet sie nur einer Bedienungshilfe. Einmal entsperren, **Gehäuse-Taste einrichten** antippen und den Dienst **„Familyplaner Home-Taste“** einschalten. Danach löst auch sie nach 5 Sekunden die Fixierung. Der Dienst beachtet nur diese eine Taste.
- Das gilt auch für Tablets, die als verwaltetes Gerät ganz gesperrt sind. **Wer die Taste kennt, kann entsperren, auch Kinder.**

**Infoscreen auf Frameo-Bilderrahmen (0.19.9)**

- **⚠️ Frameo-Rahmen erst ab 0.19.9 als Infoscreen verbinden.** Ältere Versionen melden sich als Startbildschirm an. Dann startet beim Einschalten die Frameo-App nicht mehr, und der Rahmen kann in der Startanimation hängen bleiben.
- Ab 0.19.9 bleibt Frameo der Startbildschirm. Nach dem Einschalten erscheint zuerst Frameo, etwa 20 bis 30 Sekunden später öffnet sich der Infoscreen darüber.
- **Frameo auf dem Rahmen nie deaktivieren oder deinstallieren.** Der Rahmen braucht die App zum Starten.
- Android fragt nach jedem Einschalten, ob der Bildschirm angeheftet werden soll. Tippe auf „OK“.

**Updates von selbst, Display im Spiel, Wetter antippen (0.19.8)**

- **Neue App-Versionen kommen von selbst.** Die App sucht etwa alle 15 Minuten nach einer neuen Version und lädt sie, sobald das Gerät im **WLAN** ist (rund 80 MB). Installiert wird, wenn gerade niemand die App benutzt, nie während eines Anrufs.
  - **Auf 0.19.8 musst du noch einmal wie bisher aktualisieren.** Erst ab dieser Version geht es von selbst.
  - **Ab Android 12** fragt Android nicht mehr nach. Dafür muss dem Familyplaner einmal „Apps aus dieser Quelle zulassen“ erlaubt sein. Wer schon einmal aus der App heraus aktualisiert hat, hat das bereits getan.
  - **Bis Android 11** verlangt Android für jede Installation einen Tipp. Die App lädt trotzdem von selbst und meldet „Schon geladen – antippen zum Installieren“.
  - **Geräte mit Geräteverwaltung** (Kindgerät Variante 2, Infoscreen) installieren wie bisher von selbst, auch unter Android 11 und älter.
  - **Google Play Protect** kann bei einer neuen Version fragen, ob es die App prüfen soll. Das Fenster kommt von Google, die App kann es nicht verhindern. Ohne Antwort oder bei „Nicht installieren“ bleibt die alte Version; die Meldung zum Antippen erscheint dann.
  - **Infoscreens** öffnen sich nach dem Update selbst wieder. Dafür braucht die App dort „Über anderen Apps einblenden“ oder die Geräteverwaltung. Sonst erscheint eine Meldung zum Antippen.
- **Display bleibt im Spiel an**, auf Tablets und Handys. Fasst 30 Minuten niemand das Gerät an, gilt wieder die Wartezeit von Android, damit der Akku nicht leer läuft. In der Spiele-Übersicht geht das Display normal aus.
- **Heute:** Antippen des Wetters öffnet die Wetter-Ansicht jetzt auch dann, wenn das Wetter oben in der Begrüßung steht.

**Spiele-Tablet, Infoscreen-Display aus und an, Haustiere, Rommé (0.19.7)**

- **Wichtig:** Zuerst den **Server** aktualisieren, danach die App auf Handys und Tablets.
- **Spiele-Tablet:** Ein Tablet lässt sich mit dem Profil einer Person verknüpfen (Kind oder erwachsen) und zeigt dann **nur die Familienspiele**.
  - Einrichten: *Mehr → Angemeldete Geräte → Spiele-Tablet verbinden* → Person wählen. Am Tablet Familyplaner öffnen → **„Mit Einladung beitreten“** → QR-Code scannen, Namen leer lassen. Der Code gilt 30 Minuten und nur einmal.
  - Spielstände, Haustier, Bestenlisten und XP zählen für diese Person. Ein Spiel vom Handy lässt sich am Tablet weiterspielen.
  - Kalender, Chat, Fotos, Standorte und Einstellungen sind auf dem Server gesperrt, nicht nur ausgeblendet. Das gilt auch, wenn das Tablet mit dem Profil eines Elternteils verknüpft ist.
  - In der Geräteliste steht 🎮 und „nur Spiele“. Dort meldest du das Tablet auch wieder ab.
- **Infoscreen: Display aus und an:** Unter *Mehr → Infoscreens* öffnet das Fernbedienungs-Symbol die Knöpfe **☀️ Display an**, **🌙 Display aus** und **App starten und Display wecken**.
  - **Nachtmodus:** In den Einstellungen des Infoscreens unter *Nachtmodus: Display aus* legst du feste Zeiten fest, z. B. aus um 22:00, an um 06:00.
  - Antippen oder die Einschalttaste zeigt den Infoscreen in dieser Zeit für 2 Minuten. „Display an“ oder „Display aus“ per Hand gilt bis zur nächsten Schaltzeit.
  - Mit Geräteverwaltung geht das Display sofort aus. Ohne wird es erst schwarz, und Android schaltet es nach seiner eigenen Wartezeit ab. Stelle diese am Tablet möglichst kurz ein.
- **Haustiere:**
  - **Füttern:** Du wählst das Futter aus und siehst, wie das Tier es auffrisst. Lieblingsfutter macht zusätzlich Freude.
  - **Schlafen:** Das Tier legt sich in ein Nest und schläft höchstens 5 Minuten, bis die Energie voll ist. Mit **Aufwecken** geht es früher.
  - **Zusammen spielen** ist jetzt ein kleines **Ball-Spiel**: Tippe, wenn der gelbe Ring auf den weißen trifft. 10 Treffer sind das Ziel, drei Fehler sind erlaubt. Je mehr Treffer, desto mehr Herzen (1 bis 5).
  - Alle Tiere haben sichtbare Augen, und die Schatten sind weich statt gestreift.
- **Zahlen-Rommé:**
  - Hast du im ersten Zug eigene Reihen mit 30 Punkten gelegt, darfst du **im selben Zug** auch die Reihen auf dem Tisch benutzen und umbauen.
  - Gegen den Computer wurde ein gültiger erster Zug mit einer Joker-Reihe nach „Fertig“ manchmal komplett zurückgesetzt. Das ist behoben. Lehnt der Server einmal einen Spielzug ab, sagt die App das jetzt.
- **Privater Chat:** Empfangene Nachrichten stehen jetzt ganz links.
- **Nach dem Beitreten** bekommt ein neues Gerät Änderungen und Fernbefehle sofort, nicht erst nach dem nächsten Öffnen der App.

**Chat beim Drehen, Rommé: mehrere Steine, Sudoku-XP, Anrufe (0.19.6)**

- **Sudoku-XP nach Stufe:** Allein gelöst gibt es jetzt **10 / 15 / 25 XP** (Leicht / Mittel / Schwer) statt immer 10. Allein beendet, ohne es zu lösen: 3 XP. Spielt ihr zusammen, bekommen auch die anderen, die es lösen, die XP der Stufe. Schon verbuchte Spiele ändern sich nicht. Dafür muss der **Server** aktualisiert sein.
- **Profilbild beim Anrufen:** Das Foto ist jetzt sofort da, auch bei langsamer Verbindung. Vorher erschien nur der Anfangsbuchstabe, bis das große Bild geladen war.
- **Spiele im Querformat:** Hattest du die App über eine Chat-Nachricht geöffnet und danach in einem Spiel das Handy gedreht, sprang die App zurück in den Chat. Jetzt bleibt das Spiel offen.
- **Zahlen-Rommé:** In einer gelegten Reihe kannst du mehrere Steine nacheinander antippen. Danach ziehst du einen davon, und alle ausgewählten gehen mit. Oder du tippst eine andere Reihe oder eine freie Stelle an. Noch einmal antippen hebt die Auswahl eines Steins auf.
- **Anruf bleibt bei „Verbinden …“:** Läuft der Anrufdienst (TURN), ist aber von diesem Handy aus nicht erreichbar, sagt die App das jetzt so. Stehen Server und WLAN in getrennten Netzen, braucht die Firewall eine Regel, siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md), Abschnitt *Server und WLAN in getrennten Netzen*.

**App-Anrufe über Bluetooth-Headset, Profilbild beim Anrufen (0.19.5)**

- **Bluetooth:** Ist ein Headset verbunden, läuft das Gespräch jetzt darüber, mit Ton und Mikrofon. Bisher klingelte es nur dort.
  - Statt „Lautsprecher“ zeigt der Anrufbildschirm dann das Headset. Antippen öffnet die Auswahl: **Bluetooth**, **Kabel-Headset**, **Telefon** oder **Lautsprecher**.
  - Verbindest du das Headset erst während des Gesprächs, wechselt der Ton dorthin. Trennst du es, geht es am Handy weiter.
  - Uhren werden nicht als Headset benutzt, soweit sie am Namen zu erkennen sind.
- **Profilbild:** Der Anrufbildschirm zeigt das Foto der anderen Person statt nur der Anfangsbuchstaben.
- **Haustier:** Die aufsteigenden Herzen stehen richtig herum.

**Favoriten unter „Mehr“, „Zuletzt geöffnet“ verbessert (0.19.4)**

- **Favoriten:** Unter „Mehr“ stehen direkt unter der Suchleiste deine Lieblings-Bereiche.
  - Mit **„Hinzufügen“** bzw. **„Bearbeiten“** wählst du sie per Häkchen aus. Die Reihenfolge entspricht der Reihenfolge des Anhakens (die Zahl zeigt die Position).
  - Ein- und ausschalten: *Mehr → Design → „Favoriten unter ‚Mehr‘“* oder unter *Kacheln anpassen*. Die Auswahl gilt nur für dieses Handy.
- **Zuletzt geöffnet:**
  - Zeigt jetzt bis zu zwei Zeilen, auch Kalender, Aufgaben, Karte und Chat.
  - Unterseiten zählen jetzt ebenfalls, zum Beispiel ein einzelnes Spiel, ein Rezept oder eine Fahrt, auch wenn sie über eine Benachrichtigung geöffnet wurden. Vorher blieb die Liste in solchen Fällen stehen.

**Moderne Kacheln, Kachelfarben einstellbar, „Haustier“ (0.19.3)**

- **Moderne Kacheln:** Alle Kacheln der App haben jetzt einen Farbverlauf und ein buntes Symbol auf einem leuchtenden Kreis, wie bei den Familienspielen. Das gilt für die Startseite, „Zuletzt geöffnet“, alle Bereiche unter „Mehr“, die Einstellungen, die Listenzeilen und die großen Knöpfe im Kinder-Modus.
  - **Zurück zum alten Aussehen:** *Mehr → Design → Kachelfarben → Moderne Kacheln* ausschalten (oder unter *Kacheln anpassen*).
- **Kachelfarben einstellen** (*Mehr → Design → Kachelfarben*). Eine Vorschaukachel zeigt jede Änderung sofort:
  - **Intensität:** wie kräftig die Farben sind (25–100 %);
  - **Farbverlauf:** wie stark der Unterschied zwischen hell und dunkel ist (0–200 %);
  - **Deckkraft:** weniger lässt den Hintergrund durchscheinen (30–100 %).
  - Werden Kacheln sehr hell, schaltet die Schrift automatisch auf dunkel. „Kachelfarben zurücksetzen“ stellt die Standardwerte wieder her.
- **Haustier:** Die 3D-Tierwelt heißt jetzt **Haustier** und steht als Kachel bei den Familienspielen.
- **XP-Zeichen:** Spiele, die Erfahrungspunkte (XP) bringen, haben oben rechts in der Kachel ein kleines **XP**. Das sind alle Familienspiele (Quiz, Brettspiele, Rommé, Sudoku, Würfelglück, Malen & Raten, Stadt, Land, Fluss …). Arcade-Spiele und Haustier bringen keine XP.
- **Design:** Die Knöpfe unter „Erscheinungsbild“ stehen in zwei Zeilen. „Wetter-Blau“ wird nicht mehr umgebrochen.

**Flipper: Kugel hängt nicht mehr im Loch fest (0.19.2)**

- Im Loch „Andocken“ konnte die Kugel nach dem Auswerfen sofort wieder eingefangen werden. Dann kam endlos „Super-Jackpot!“ (oder „Jackpot!“), und das Spiel ließ sich nicht mehr bedienen. Jetzt wirft das Loch die Kugel sicher aus und fängt sie erst nach einer kurzen Pause wieder.

**Familienspiele als Kacheln, neuer Flipper „Sternenstation“ (0.19.1)**

- **Familienspiele:** Alle Spiele stehen jetzt als gleichartige bunte Kacheln mit Farbverlauf untereinander, ohne Bereiche wie „Arcade“ oder „Neues Spiel“. Lange Namen wie „Schlangen-Party“ werden nicht mehr mitten im Wort umgebrochen, sondern bei Bedarf etwas kleiner geschrieben. Einige Spiele haben neue Symbole (🧠 Quiz, ❌ Tic-Tac-Toe, 🪙 Vier in einer Reihe, ♟️ Mühle, 👑 Dame, 🃏 Zahlen-Rommé).
- **Flipper:**
  - Die Kugel bleibt nicht mehr auf den ruhenden Flippern liegen. Hochgezogene Flipper halten sie weiterhin fest.
  - Eine gelbe Klappe oben am Abschuss-Kanal schließt nach dem Abschuss. Die Kugel kann vom Spielfeld aus nicht mehr in den Kanal fallen.
  - Neuer Weltraum-Tisch **„Sternenstation“** in schräger 3D-Ansicht, mit Sternenhimmel, Planet, Galaxie, Holzrahmen und Chromflippern.
  - Elemente:
    - **Bumper-Nest** mit drei Pilz-Bumpern oben links, zwei große Bumper in der Mitte;
    - lila **Rampe** ins Bumper-Nest;
    - **Orbits** links und rechts (rechts mit Drehscheibe);
    - vier **Fallziele** („Asteroiden“);
    - das Loch **„Andocken“** (Jackpot);
    - drei Bahnen oben;
    - **Kickback** links;
    - kleiner oberer Flipper rechts.
  - **Missionen** (Rampe 3×, Fallziele, Andocken, Orbit 2×, Bumper 20×, Bahnen) erhöhen das **Stationslevel** bis 9. Auf Stufe 9 leuchtet „Spezial“ für eine Extrakugel.
  - **Multiball:** zweimal alle Fallziele oder zweimal Andocken.
  - In den ersten 5 Sekunden jeder Kugel gibt es eine **Ballrettung**. Eine Extrakugel gibt es auch bei 75.000 Punkten.

**Neue Spiele: Schlangen-Party, Blocksturz, Flipper und Würfelglück (0.19.0)**

Unter **Mehr → Familienspiele** gibt es den neuen Bereich **Arcade**. Die Arcade-Spiele laufen im Vollbild, hochkant und quer.

- **🐍 Schlangen-Party (live mit allen):** Alle aus der Familie spielen gleichzeitig auf demselben Spielfeld.
  - Steuern: Finger in die gewünschte Richtung halten.
  - Turbo: zweiter Finger oder Turbo-Knopf. Turbo kostet etwas Länge.
  - Leuchtperlen fressen lässt die Schlange wachsen.
  - Wer mit dem Kopf gegen eine andere Schlange oder den Rand stößt, scheidet aus und wird zu Perlen.
  - Sind weniger als fünf Personen da, spielen bis zu vier Computer-Schlangen (🤖) mit.
  - Oben rechts steht die Rangliste, unten rechts die Übersichtskarte.
- **🧱 Blocksturz:** Fallende Steine verschieben und drehen, volle Reihen verschwinden. Mehrere Reihen auf einmal bringen mehr Punkte, und alle 10 Reihen wird es schneller.
  - Bedienung: wischen oder die Knöpfe unten.
  - Mit „Halten“ legst du einen Stein zur Seite.
- **🪩 Flipper:** Neon-Flipper mit drei Kugeln.
  - Linke oder rechte Bildschirmhälfte antippen = linker oder rechter Flipper.
  - „Start“ gedrückt halten spannt die Feder.
  - A-B-C-Ziele erhöhen den Bonus-Faktor.
  - Bei 50.000 Punkten gibt es eine Extrakugel.
- **Bestenliste:** Jedes Arcade-Spiel merkt sich deinen Bestwert und zeigt die besten drei der Familie.
- **🎲 Würfelglück:** ein neues Spiel unter „Neues Spiel“. Gespielt wird reihum, auch allein.
  - Wer dran ist, würfelt bis zu dreimal mit fünf Würfeln. Würfel antippen hält sie fest.
  - Danach trägst du ein freies Feld im Block ein. Die möglichen Punkte stehen schon in deiner Spalte.
  - Oben zählen Einser bis Sechser; ab 63 Punkten oben gibt es 35 Bonuspunkte.
  - Unten gibt es Dreier- und Viererpasch, Full House (25), kleine (30) und große Straße (40), Fünferpasch (50) und Chance.
  - Nach 13 Runden gewinnt die höchste Summe.

**Server-Zustand: Auslastung und Update aus der App (0.19.0)**

- **Auslastung:** Der Server-Zustand zeigt jetzt Prozessor (CPU), Arbeitsspeicher (RAM), den Speicher des Familyplaner-Servers und die Systemlast. Die Werte erneuern sich alle 15 Sekunden.
- **Server aktualisieren:** Eltern können den Server direkt aus der App aktualisieren. Das entspricht „sudo familyplaner-update“ am Server.
  - Vorher fragt die App wie der Server: **„Fotos und Videos (Medien) mitsichern?“**
  - Danach holt der Server den neuesten Stand, legt eine Sicherung an, baut neu und startet neu. Die App zeigt den Fortschritt und die letzten Zeilen des Protokolls.
  - **Einmalig einrichten:** nach dem Erscheinen dieser Version einmal am Server `sudo familyplaner-update` ausführen. Danach geht es auch aus der App.
  - **Sicherheit:** Der Familyplaner-Server bekommt dafür keine Admin-Rechte. Er legt nur einen Auftrag („mit“ oder „ohne Medien“) in seinen Datenordner. Ein eigener Systemdienst (`familyplaner-update-app.path`) startet daraufhin das Update. Zustand und Protokoll stehen in `/var/lib/familyplaner-update`, das der Server nur lesen kann.

**3D-Tierwelt: Garten im Vollbild, Karte erst bei Auswahl (0.18.4)**

- Ohne ausgewähltes Tier zeigt die Tierwelt nur den Garten im Vollbild.
- **Tier antippen:** Die Kamera folgt dem Tier, und unten (quer: rechts) erscheint die Tier-Karte mit allem zum Ansehen und Ausführen (Lebensweg, Wie geht es, Füttern, Spielen, Fotos …). Auch knapp daneben tippen zählt, damit kleine Babys gut zu treffen sind.
- **Schließen:** ✕ in der Karte oder auf eine freie Stelle im Garten tippen.
- **☰** oben rechts öffnet die Familien-Übersicht: Wochen-Quest, Hybrid-Anfragen (Zahl am Knopf), Liste aller Tiere, Challenge, Hybrid-Baby und Alben.
- **Zwei Finger nach unten wischen:** Die Kamera kippt bis zur Draufsicht. Nach oben wischen kippt sie zurück. Zwei Finger auseinander/zusammen zoomt weiterhin.

**3D-Tierwelt im Vollbild (0.18.3)**

- Die Tierwelt öffnet sich im Vollbild. Hochkant ist oben der Garten und unten die Tier-Karte, quer stehen beide nebeneinander.
- **‹** oben links führt zurück, **☰** oben rechts blendet die Karte aus und ein (dann zeigt der Garten den ganzen Bildschirm).
- Beim Öffnen schaut die Kamera auf dein eigenes Tier.
- Auf Handys läuft der Garten jetzt sparsamer: weniger Fellschichten, kleinere Auflösung, 30 Bilder pro Sekunde.

**Zahlen-Rommé: Joker beim ersten Auslegen (0.18.2)**

- Die 30 Punkte beim ersten Auslegen müssen weiterhin aus eigenen Reihen **ohne** Joker kommen. Im selben Zug darfst du jetzt aber **zusätzlich** weitere eigene Reihen mit Joker legen. Beispiel: 10 11 12 (33 Punkte) und dazu 5 6 ★ 8. Die Joker-Reihen zählen nicht zu den 30 Punkten.

**3D-Tierwelt: Fotos, Album, Wochen-Quests und Erinnerungen (0.18.1)**

- **Erinnerungsfotos:** In der Tier-Karte macht *📸 Foto von …* ein Bild aus dem Garten. Beim Einzug, bei der Geburt eines Hybrid-Babys und bei jeder neuen Lebensstufe entsteht automatisch ein Foto.
- **Album:** *Album* zeigt alle Fotos, wahlweise nur von einem Tier. Löschen dürfen die Person, die das Foto gemacht hat, und die Besitzenden des Tiers.
- **Hybrid-Album:** Alle Hybrid-Babys der Familie mit Foto, Eltern, Geburtstag und Besitzenden.
- **Wochen-Quest:** Jede Woche gibt es eine gemeinsame Aufgabe, z. B. „Füttert eure Tiere zusammen 20-mal“ oder „Macht 5 Erinnerungsfotos“. Der Fortschritt steht oben in der Tier-Karte. Geschafft bekommen alle 3 Leckerlis. Montags kommt eine Benachrichtigung mit der neuen Quest.
- **Benachrichtigungen:** Hat dein Tier großen Hunger oder ist es sehr müde, bekommst du höchstens einmal am Tag eine Erinnerung (9–19 Uhr). Hybrid-Anfragen und geschaffte Wochen-Quests werden ebenfalls gemeldet.

**3D-Tierwelt (0.18.0)**

- *Mehr → Familienspiele → 🐾 3D-Tierwelt* öffnet einen drehbaren 3D-Garten (mit einem Finger drehen, mit zwei zoomen). Dort wohnen die Tiere der Familie.
- **Eigenes Tier:** Beim ersten Öffnen suchst du dir ein Tier aus: Schaf, Äffchen, Katze, Hund, Ente, Erdmännchen, Häschen, Pinguin, Faultier, Schildkröte oder Elefant. Jede Art gibt es nur einmal in der Familie; vergebene Arten sind gesperrt und zeigen, wem sie gehören. Dein Tier zieht als Baby ein, alle anderen kommen zur Begrüßung, und die Familie bekommt eine Benachrichtigung.
- **Altern in Echtzeit:** Baby (bis 3 Monate) → Kleinkind (bis 1 Jahr) → Teenager (bis 3 Jahre) → Erwachsen (bis 8 Jahre) → Weiser Senior. Der Lebensweg mit Daten steht in der Tier-Karte.
- **Pflege (nur dein eigenes Tier):** Füttern, Pflegen, Schlafen legen und Leckerli geben. Hunger, Sauberkeit, Spaß und Energie sinken langsam. Tiere werden nie krank, höchstens traurig und müde.
- **Leckerlis:** Für jede erledigte Aufgabe im Familyplaner gibt es 2 Leckerlis.
- **Andere Tiere:** Antippen zum Ansehen. Du kannst winken (+1 Herz) oder zum Spielen einladen (+5 Herzen). Füttern und pflegen dürfen nur die Besitzenden.
- **Familien-Challenge „Futter-Regen“:** 20 Sekunden lang fallende Beeren antippen. Bei 20 Beeren bekommen alle Freundschaften deines Tiers +3 Herzen.
- **Hybrid-Baby:** Zwei erwachsene Tiere verschiedener Besitzender mit mindestens 80 Herzen können ein gemeinsames Baby bekommen (Kopf vom ersten, Körper vom zweiten Tier). Die Besitzenden des ersten Tiers stellen die Anfrage, die des zweiten nehmen an. Danach kümmern sich alle Besitzenden gemeinsam darum. Eine Vorschau geht jederzeit.

**Sudoku, Wahrheit oder Pflicht, „Du bist dran“-Signal, Rommé zum Ziehen, Kalender-Tag als Fenster (0.17.0)**

- **Neues Spiel Sudoku** (*Mehr → Familienspiele*): Alle Mitspielenden bekommen **dasselbe Rätsel** und lösen es **gleichzeitig** (nicht reihum). Feld antippen, dann Zahl antippen; unter jeder Zahl steht, wie oft sie noch fehlt. Eine falsche Zahl leuchtet kurz rot auf und zählt als Fehler. Oben sieht man, wie weit die anderen sind. Punkte: Leicht 100, Mittel 150, Schwer 200, minus 10 je Fehler, plus Zeitbonus und Platzbonus (30/15/5). Das Spiel endet, wenn alle fertig sind. Beim Start bekommen alle eine Benachrichtigung.
- **Neues Spiel Wahrheit oder Pflicht**: Wer dran ist, tippt **🙊 Wahrheit** (Frage ehrlich beantworten) oder **💪 Pflicht** (kleine Aufgabe erfüllen), liest die Karte vor und tippt **✓ Geschafft** (Wahrheit 1 Punkt, Pflicht 2 Punkte) oder **Passen**. Leicht = Kinderkarten, Mittel = gemischt, Schwer = auch kniffligere Karten. Alle Karten sind familienfreundlich. Am schönsten im selben Raum.
- **„Du bist dran!“ in allen Spielen:** Kommt man an die Reihe, während das Spiel offen ist, vibriert das Handy kurz und der Rand leuchtet mit „🎲 Du bist dran!“ auf.
- **Zahlen-Rommé einfacher bedienen:** Steine einfach **mit dem Finger auf den Tisch ziehen** – auf eine Reihe (linke Hälfte = vorne anlegen) oder auf eine freie Stelle (neue Reihe); zurück auf die Ablage ziehen geht auch. Das Ziel leuchtet gelb auf. Wer lieber tippt: Stein antippen, dann einen Stein der Ziel-Reihe oder eine freie Stelle auf dem Tisch antippen. Die ＋-Zeichen an den Reihen gibt es nicht mehr – nichts verschiebt sich beim Auswählen.
- **Kalender: Tag antippen** (Monatsansicht) öffnet ein Fenster mit allen Terminen des Tages (Uhrzeit, Ort, Notiz). Termin antippen = ansehen bzw. bearbeiten, **Neuer Termin** legt einen Termin für genau diesen Tag an (9:00 Uhr vorgeschlagen).

**Zahlen-Rommé: Querformat nur beim Drehen, Vollbild, Anlegen beim ersten Auslegen, gezogener Stein markiert (0.16.9)**

- **Erstes Auslegen:** Wer im selben Zug eigene, vollständige Reihen mit mindestens 30 Punkten (ohne Joker) legt, darf jetzt zusätzlich eigene Steine an Reihen auf dem Tisch **anlegen**. Die angelegten Steine zählen nicht zu den 30 Punkten. Reihen auf dem Tisch umbauen geht weiterhin erst ab dem nächsten Zug.
- **Neu gezogener Stein:** Der zuletzt gezogene Stein ist auf der eigenen Ablage **hellgrün mit grünem Rand** markiert, bis man wieder zieht oder auslegt.

- Das Spiel dreht den Bildschirm nicht mehr selbst. **Hochformat:** Mitspielende oben, Tisch in der Mitte, darunter 789 / 777 / ↩ / ⟲ und der Ziehen- bzw. Fertig-Knopf, ganz unten die eigenen Steine.
- **Handy quer drehen** (automatisches Drehen muss am Handy an sein): Der Spieltisch füllt dann den ganzen Bildschirm – ohne Kopfzeile, Status- und Navigationsleiste. Zurück geht es mit dem Pfeil oben links oder der Zurück-Geste; die Leisten lassen sich mit einem Wisch vom Rand kurz einblenden.

**Zahlen-Rommé als Spieltisch im Querformat (0.16.8)**

- Das Spiel zeigt (ab 0.16.9 nur, wenn das Handy quer gedreht ist) einen Spieltisch: **links** die Mitspielenden (rundes Bild, gelber Rand = ist dran, Name, Zahl der Steine ▮, Punkte, ✓ = hat ausgelegt), **in der Mitte** der Tisch mit den Reihen, **unten** die eigenen Steine auf einer Holzablage, **rechts** die eigenen Punkte, die Sortierknöpfe **789** und **777** und unten der große Knopf **＋** mit der Zahl der Steine im Stapel (ziehen). Hat man etwas gelegt, wird daraus **✓ Fertig**; darüber **↩** (eigene Steine zurück auf die Ablage) und **⟲** (Zug zurücksetzen).
- Oben auf dem Tisch steht, wer dran ist und was zuletzt passiert ist. Beim Verlassen des Spiels kehrt die gewohnte Ausrichtung zurück.

**Zahlen-Rommé: vorne anlegen, Erstauslage ohne Joker, neue Farben (0.16.7)**

- **Vorne anlegen:** Sind Steine ausgewählt, steht an jeder Reihe vorne und hinten ein **＋**. Vorne angelegt rutscht ein Joker an den Anfang der Folge (z. B. ★ 5 6 statt 5 6 ★); die Reihenfolge bleibt so auf dem Tisch.
- **Erstes Auslegen ohne Joker:** Die ersten 30 Punkte müssen ohne Joker gelegt werden. Den Joker darf man ab dem nächsten Zug einsetzen. Auch der Computer hält sich daran.
- **Farben:** Statt Orange gibt es jetzt **Grün** (Orange war kaum von Rot zu unterscheiden). Zusätzlich trägt jeder Stein ein Zeichen unter der Zahl: Rot ●, Blau ■, Grün ▲, Schwarz ◆.

**Zahlen-Rommé, Mühle-Regel, beendete Spiele löschen, Vorlesen (0.16.6)**

- **Neues Familienspiel Zahlen-Rommé** (*Mehr → Familienspiele*) für 2–4 Personen, auf Wunsch mit dem Computer (Leicht, Mittel, Schwer), über mehrere Runden.
  - Jede Person bekommt 14 Zahlensteine (1–13 in Rot, Blau, Grün und Schwarz – bis 0.16.6 Orange statt Grün –, jeder doppelt, dazu zwei Joker ★).
  - **Folge:** mindestens 3 aufeinanderfolgende Zahlen einer Farbe (z. B. 7 8 9). **Gruppe:** 3 oder 4 gleiche Zahlen in verschiedenen Farben (z. B. 7 7 7). Der Joker ersetzt jeden Stein.
  - **Erstes Auslegen:** mindestens 30 Punkte nur aus eigenen Steinen, ohne Joker (ab 0.16.7); ab 0.16.9 darf man danach im selben Zug auch anlegen, ab 0.19.7 auch umbauen. Die Anzeige „Erstes Auslegen: … von mindestens 30 Punkten“ hilft dabei.
  - Danach darf man **anlegen** und die Reihen auf dem Tisch **umbauen** – am Ende des Zugs muss jede Reihe gültig sein, sonst ist sie rot umrandet und *Fertig* erklärt, was fehlt.
  - **Bedienung:** Steine antippen (sie heben sich an), dann **＋** an einer Reihe (anlegen) oder **＋ Neue Reihe**. *↩ Zur Hand* nimmt eigene Steine zurück, *Zurücksetzen* stellt den Zugbeginn wieder her, **✓ Fertig** beendet den Zug. Wer nichts legen kann oder will, tippt **＋ Ziehen** (ist der Stapel leer: *Passen*).
  - **789 / 777** sortiert die eigenen Steine nach Farbe oder nach Zahl.
  - Wer zuerst keine Steine mehr hat, gewinnt die Runde und bekommt die Punkte, die die anderen noch auf der Hand haben (Joker 30). Ist der Stapel leer und passen alle, gewinnt, wer die wenigsten Punkte auf der Hand hat.
- **Mühle:** Steine in einer Mühle sind jetzt **immer geschützt** – auch wenn die andere Person nur noch ihre letzten drei Steine als Mühle hat. Gibt es keinen freien Stein, wird beim Schließen einer Mühle nichts weggenommen.
- **Beendete Spiele gesammelt löschen:** In der Spieleliste steht neben *Beendet* der Knopf **Alle löschen**. Gelöscht werden alle beendeten Spiele, die man löschen darf (selbst gestartet; Eltern: alle). Laufende Spiele bleiben.
- **Vorlesen (Kinder-Modus, Essensplan):** Die Sprachausgabe wird jetzt zuverlässig gefunden (Android 11 und neuer) und startet neu, wenn sie ausgefallen war. Der Kinderschutz hält die Sprachausgabe-App nicht mehr an. Ist der Ton ganz leise gestellt, erscheint ein Hinweis.

**Fahrplan: ganzen Aushang fotografieren (0.16.5)**

- *Abfahrten → Linie hinzufügen/bearbeiten → **📷 Ganzer Aushang*** (oder *Aus Galerie*): Ein Foto vom ganzen Aushang genügt. Die App erkennt die Spalten **Montag – Donnerstag**, **Freitag**, **Samstag** und **Sonntag / Feiertag** und füllt alle Felder auf einmal. Linie und Richtung („Tram 5, Richtung: Zoopark“) werden übernommen, wenn die Felder noch leer sind.
- Neues Feld **Freitag (nur wenn abweichend)**: Zeigt der Aushang Freitag getrennt, gilt am Freitag dieser Plan, an Montag bis Donnerstag der erste. Bleibt es leer, gilt der erste Plan von Montag bis Freitag.
- Umgebrochene Zeilen (z. B. eine zweite Zeile unter „7“) werden der Stunde darüber zugeordnet; Fußnoten-Buchstaben an den Minuten (G, z, R, N …) werden ignoriert.
- Einzelne Spalten lassen sich weiterhin mit *📷 Nur diese Spalte* nachfotografieren.
- Tipp: Den Aushang möglichst gerade und formatfüllend fotografieren, mit der Kopfzeile (Montag … Sonntag) und der Stundenspalte links.

**Nachrichten auf dem Gerät, Essensplan, Galerie, Quiz-Profilbilder, Knöpfe (0.16.4)**

- **Chat-Bilder, Sprachnachrichten und Dateien** bleiben dauerhaft auf dem Handy, sobald sie einmal geladen sind (eigener Speicher, bis 1 GB für Bilder). Sie werden nicht mehr neu vom Server geholt, auch nicht, wenn Android den Zwischenspeicher leert oder viele Galerie-Fotos angesehen werden. Chat-Texte lagen schon immer auf dem Gerät. Beim Abmelden wird alles gelöscht.
- **Benachrichtigungen** (Glocke): Die Liste wird auf dem Gerät gespeichert und erscheint beim Öffnen sofort, auch offline; danach wird sie vom Server aufgefrischt.
- **Essensplan:** In der laufenden Woche steht **heute ganz oben**, dann die folgenden Tage. Vergangene Tage der Woche rutschen blass ans Ende („vorbei“).
- **Galerie:** Die Anzahl unter einem Album („280 Einträge“) wird nicht mehr von der runden Ecke abgeschnitten.
- **Foto öffnen:** Bildunterschrift, Reaktionen und Kommentare liegen nicht mehr unter der Navigationsleiste und werden von der Tastatur nicht verdeckt.
- **Familien-Quiz:** Sobald du geantwortet hast, siehst du an jeder Antwort die **Profilbilder** der Mitspielenden, die diese Antwort vorher gewählt haben. Wer keine Zeit mehr hatte, steht darunter.
- **Knöpfe überall sichtbar:** Reihen mit Knöpfen und Auswahlfeldern scrollen nicht mehr seitlich über den Bildschirmrand hinaus, sondern brechen in die nächste Zeile um (z. B. *Geräte → Gerät*, *Fahrplan → Linie hinzufügen*, Kategorien, Filter).
- Unter *Level & Sticker → So sammelst du XP* steht die Familieninsel nicht mehr; die App-Suche findet stattdessen Mühle und Dame.

**Mühle und Dame, Videos im Bilderrahmen, Sicherung ohne Medien (0.16.3)**

- **Neue Familienspiele Mühle und Dame** (*Mehr → Familienspiele*), für zwei Personen oder gegen den Computer (Leicht, Mittel, Schwer), über mehrere Runden. Wer eine Runde gewinnt, bekommt einen Sieg; die nächste Runde beginnt die andere Person.
  - **Mühle:** Erst setzt jede Person abwechselnd 9 Steine, dann wird entlang der Linien gezogen. Drei in einer Reihe sind eine Mühle: Dann einen roten markierten Stein der anderen Person antippen, er wird weggenommen (ab 0.16.6 nie einen Stein aus einer Mühle). Wer nur noch 3 Steine hat, darf springen. Mit 2 Steinen oder ohne möglichen Zug ist die Runde verloren.
  - **Dame** (8×8, nur dunkle Felder): Steine ziehen schräg nach vorn. **Schlagen ist Pflicht**, auch rückwärts und mehrmals hintereinander – dafür die Felder des Sprungs nacheinander antippen. Wer die letzte Reihe erreicht, wird **Dame** (goldene Krone) und zieht und schlägt beliebig weit. Wer keine Steine oder keinen Zug mehr hat, verliert. 50 Züge ohne Schlagen und ohne Bewegung eines einfachen Steins: unentschieden.
  - Bedienung: eigenen Stein antippen (gold umrandet), dann ein grün markiertes Ziel. Der letzte Zug ist blau hinterlegt. Die zweite Person sieht das Damebrett von ihrer Seite.
- **Familieninsel entfernt.** Sie lässt sich nicht mehr starten; alte Insel-Spiele werden in der Liste ausgeblendet. Schon verdiente XP bleiben.
- **Familien-Quiz:** jetzt rund 9.700 Fragen (vorher 108), dazu die neuen Kategorien **Geschichte**, **Musik & Kunst**, **Körper & Gesundheit** und **Berufe & Alltag**.
- **Videos im Bilderrahmen:** Neue Handys filmen in H.265 (HEVC). Ältere Tablets können das nicht abspielen, deshalb blieb das Bild schwarz bzw. das Video wurde übersprungen. Jetzt wandelt ein **Elternhandy** Galerie-Videos im Hintergrund in eine abspielbare Fassung um (H.264, 720p) und lädt sie zusätzlich auf den Server – nur im **WLAN** und **beim Laden**, höchstens 5 Videos auf einmal, etwa alle 6 Stunden. Der Bilderrahmen nimmt diese Fassung, sobald es sie gibt. Videos, die das Tablet noch nicht abspielen kann, werden bis dahin übersprungen. Außerdem wird das Video jetzt so gezeichnet, dass Überblendungen es nicht mehr verdecken.
- **Server-Sicherung ohne Fotos und Videos:** `sudo familyplaner-update` fragt vor der Sicherung: „Fotos und Videos (Medien) mitsichern? [J/n]“. Enter oder J = mit Medien, N = ohne. Ohne Nachfrage: `sudo familyplaner-update --media` (mit Medien) bzw. `sudo familyplaner-update --nomedia` (ohne Medien). Auch `backup.sh --nomedia /ziel` geht. Ohne Medien sind Datenbank, Schlüssel und Einstellungen gesichert, aber keine Fotos, Videos und Dateien – die fehlen nach einer Wiederherstellung.

**Infoscreen fernsteuern, Absturz behoben, Quiz reihum (0.16.2)**

- *Mehr → Infoscreens* → beim Tablet das Fernbedienungs-Symbol → **App starten** oder **App aktualisieren**. Der Befehl kommt über die Push-Verbindung an, auch wenn die App am Tablet geschlossen oder abgestürzt ist.
- **App starten:** Damit die App von selbst nach vorn kommt, muss am Tablet einmal *Einstellungen → Apps → Familyplaner → Über anderen Apps einblenden* erlaubt sein (oder das Tablet ist als verwaltetes Gerät eingerichtet). Sonst erscheint eine Meldung „Familyplaner antippen zum Starten“; bei ausgeschaltetem Bildschirm öffnet sie die App direkt.
- **App aktualisieren:** Das Tablet lädt die neueste Version vom eigenen Server. Als verwaltetes Gerät installiert es still und startet neu. Sonst öffnet sich der Android-Installationsdialog; dort muss jemand **Installieren** tippen (das Anheften wird dafür kurz gelöst).
- **Behoben:** Auf langsamen Tablets stürzte die App kurz nach dem Start ab („Familyplaner wurde beendet“). Ursache war der Hintergrunddienst für Anrufe, den Android nach 10 Sekunden ohne Rückmeldung beendet. Er startet jetzt erst, wenn die App fertig geladen ist.
- **Familien-Quiz:** Jede Runde beginnt ein anderer Spieler und wählt die Kategorie – Runde 1 der erste, Runde 2 der zweite usw.

**Strichmännchen und Bilderrahmen (0.16.1)**

- **Strichmännchen:** Wer einen Buchstaben richtig rät, bleibt dran. Erst ein falscher Buchstabe (oder ein falsch geratenes Wort) gibt den Zug an den Nächsten weiter.
- **Bilderrahmen:** Fotos im Hochformat werden immer ganz gezeigt. Links und rechts füllt dasselbe Bild weichgezeichnet und leicht abgedunkelt den Rand.
- **Bilderrahmen ohne Blinken:** Das nächste Foto (bzw. Video) wird erst vollständig geladen, dann beginnt der Übergang; das alte bleibt bis zum Ende stehen. Kein kurzes Zurückspringen und keine schwarzen Pausen mehr. Nach einem Abgleich geht es hinter dem zuletzt gezeigten Foto weiter.

**Infoscreen als digitaler Bilderrahmen (0.16.0)**

- *Mehr → Infoscreens* → Tablet → **Anzeige: 🖼️ Bilderrahmen**. Danach **Speichern**; das Tablet wechselt beim nächsten Abgleich (spätestens nach 2 Minuten).
- **Alben** wählen (keins = alle). Eingeschränkte Alben (🔒) werden beim Auswählen für den Infoscreen freigegeben.
- **Wechsel nach** 5 s bis 2 min, **Übergang**: Überblenden, Schieben, Zoomen, Langsamer Schwenk, Drehen oder Gemischt. **Bildschirm füllen** oder **Ganzes Bild**, zufällige Reihenfolge, Videos (stumm oder mit Ton).
- Unten bleiben **Uhr, Datum und Familienname** (bzw. die eigene Überschrift) stehen. Nachtruhe und Bewegungsmelder gelten weiter.
- **Antippen** zeigt eine Minute lang den Infoscreen, danach geht der Bilderrahmen weiter (abschaltbar).
- Der Bilderrahmen läuft wie der Infoscreen angeheftet im Vollbild (Kioskmodus).

**Ordner vom Handy freigeben (0.16.0)**

- *Galerie* → oben **📁** → **Ordner wählen …** (z. B. DCIM/Camera oder ein eigener Ordner „Bilderrahmen“). Es entsteht ein Album „📱 Ordnername“.
- Neue Fotos und Videos (bis 100 MB) werden hochgeladen, aus dem Ordner gelöschte verschwinden aus dem Album: sofort und danach **alle 6 Stunden im WLAN**. *Jetzt abgleichen* startet es von Hand.
- *Freigabe beenden*: Das Album bleibt, es kommt nur nichts mehr dazu. Die Verknüpfung gibt es nur auf dem Handy, das den Ordner freigegeben hat.

**Eigene Regeln pro Gerät, z. B. Tablet zu Hause (0.15.1)**

- Ein Kind kann mehrere Geräte mit **demselben Konto** nutzen: *Geräte* → **„Weiteres Gerät für …“** → Kind wählen, auf dem neuen Gerät den Code eingeben (Name leer lassen).
- Ohne weitere Einstellung gelten Rechte und Kinderschutz-Regeln **für alle Geräte** des Kindes (am Konto).
- Neu: *Kindergeräte* → Kind → **„+ Eigene Regeln für ein Gerät“** → Gerät wählen. Das Gerät bekommt eine Kopie der Regeln und folgt ab dann **nur noch seinen eigenen**: Bildschirmzeit, Sperrzeiten, Apps, Kinder-Startseite, Sperren, Befehle (Ton, Nachricht, Klingeln), Anfragen und Eltern-PIN-Freigaben gelten nur dort.
- Oben wählt ihr zwischen **„Alle Geräte“** und den Geräten mit eigenen Regeln. **Bereiche** begrenzt die Rechte nur auf diesem Gerät (*Wie Konto / Nur lesen / Aus*), z. B. Chat auf dem Tablet aus. Mehr als im Konto erlaubt geht nicht.
- **Entfernen** → das Gerät folgt wieder den Regeln für alle Geräte.

**Rechte: eigene Bereiche und Sortierung (0.15.0)**

- **Tagesablauf, Routinen, Zettel-Scanner und Level & Sticker** haben jetzt eigene Rechte (*Aus / Lesen / Schreiben*). Bisher liefen sie über Aufgaben, Kalender bzw. Startseite mit und ließen sich beim Kind nicht einzeln freischalten.
- Beim Update übernimmt jeder neue Bereich die bisherige Stufe (Tagesablauf und Routinen von *Aufgaben*, Scanner von *Kalender*, Level von *Startseite*) – es ändert sich also erst etwas, wenn ihr es umstellt.
- Tagesablauf: *Lesen* reicht, damit das Kind den eigenen Plan sieht und abhakt. Zettel-Scanner: Termine anlegen braucht zusätzlich *Kalender: Schreiben*.
- Die Rechte-Liste lässt sich **A–Z** oder **wie in der App** sortieren (wird auf dem Gerät gemerkt).
- Die neuen Bereiche einstellen geht nur mit App 0.15.0; ältere Apps lassen sie beim Speichern unverändert.

**Kinder-Startseite: Hintergrundbild, Apps ausblenden (0.14.9)**

- Der **Inhalt unter der Uhr** lässt sich jetzt immer wieder wechseln: einfach erneut gedrückt halten, auch wenn dort Aufgaben, „Wo ist …?“ oder Knöpfe stehen.
- **Hintergrundbild:** Die **Uhr gedrückt halten** → *Startseite anpassen* → **Hintergrundbild wählen** (Bild aus der Galerie). *Standard-Hintergrund* stellt den blauen Verlauf wieder her.
- **Apps ausblenden:** App **gedrückt halten und loslassen, ohne zu ziehen** → Menü mit *Von der Startseite ausblenden* und *In die Leiste unten legen*. Wieder einblenden: Uhr gedrückt halten → Liste „Ausgeblendete Apps“. Den Familyplaner selbst kann man nicht ausblenden. Ausblenden versteckt die App nur auf der Startseite – erlaubt oder gesperrt bestimmen weiter die Eltern.
- Der **SOS-Knopf** erscheint auf der Kinder-Startseite nur noch als roter Knopf, ohne weiße Kachel und ohne Text (Hinweise nur während eines Alarms).

**Kinder-Startseite zum Selbstgestalten (0.14.8)**

- Der Familyplaner erscheint mit seinem richtigen App-Logo; die doppelte Telefon-Kachel ist weg (das Telefon erscheint als normale App).
- **Apps verschieben:** App gedrückt halten, bis das Handy kurz vibriert, dann an eine andere Stelle ziehen und loslassen.
- **Favoritenleiste unten:** Bis zu 5 Apps lassen sich in die Leiste am unteren Rand ziehen. Sie werden gleichmäßig über die Breite verteilt, die Kacheln behalten ihre Größe. Zurück ins Raster ziehen nimmt sie wieder heraus.
- **Inhalt oben wählen:** Das Feld unter der Uhr (vorher „Viel Spaß!“) gedrückt halten und auswählen: Bildschirmzeit, Wo ist …?, Mein Status, Meine Aufgaben, Wer holt mich ab?, Heutiges Essen, Anrufen, Karte oder nichts. Antippen öffnet die passende Stelle im Familyplaner. Sperrzeit oder „Frei bis …“ steht immer darüber.
- **Für Eltern** (*Kindergeräte → Kind → Gerät*, bei eingeschalteter Kinder-Startseite): **„Notruf 112 / Polizei 110 anzeigen“** (ausschaltbar, damit nichts versehentlich angetippt wird) und **„SOS-Knopf anzeigen“**. Der Sperrbildschirm zeigt den Notruf weiterhin immer.

**Kinder-Startseite, Freigabe vorzeitig beenden, kurze PIN-Freigaben (0.14.7)**

- **Kinder-Startseite (Familyplaner-Launcher):** In *Kindergeräte → Kind → Gerät → Nur als Geräteeigentümer* den Schalter **„Familyplaner-Launcher als Startseite“** einschalten. Das Kindgerät zeigt dann statt der Hersteller-Startseite eine aufgeräumte Seite:
  - große Uhrzeit und Datum, Restzeit heute bzw. Sperrzeit oder „Frei bis …“;
  - bis zu drei offene Aufgaben (antippen öffnet den Familyplaner);
  - Kacheln für Familyplaner, Telefon und **nur die Apps, die gerade erlaubt sind** – 4 nebeneinander, alle gleich groß;
  - immer die Knöpfe **Notruf 112** und **Polizei 110**.
  - Das Kind kann die Startseite nicht wechseln. Ausschalten mit demselben Schalter bringt die Hersteller-Startseite zurück.
- **Kinderschutz wieder aktivieren:** Hat jemand das Kindgerät mit der Eltern-PIN freigegeben, erscheint in der Kindergeräte-Übersicht der rote Knopf **„Kinderschutz wieder aktivieren (Freigabe beenden)“**. Er beendet die Freigabe sofort (auch einzelne App-Freigaben); danach gelten wieder alle Regeln und Sperrzeiten, bis erneut mit Eltern-PIN freigegeben wird.
- **Eltern-PIN-Freigabe auch für 1, 5 und 10 Minuten** (zusätzlich zu 15 Min. bis 2 Std.), ebenso als Standard-Dauer wählbar.

**„Immer erlaubt“ auch auf dem Sperrbildschirm, Notruf immer erreichbar (0.14.6)**

- Apps, die ihr unter *Kindergeräte → Kind → Apps* auf **„Immer erlaubt“** stellt, lassen sich bei Bildschirmsperre, „Gesperrt“ und Sperrzeit direkt vom Sperrbildschirm aus öffnen. Alles andere bleibt gesperrt. Mit *Zurück* kommt das Kind wieder auf den Sperrbildschirm.
- Auf dem Sperrbildschirm gibt es immer die Knöpfe **🚑 Notruf 112** und **🚓 Polizei 110** (öffnen die Telefon-App mit der Nummer, Anruf mit dem grünen Hörer) sowie *📞 Telefon*.
- Den Familyplaner selbst kann das Kind während der Sperre nicht öffnen; „Mama oder Papa fragen“ und „Eltern-PIN eingeben“ gehen direkt auf dem Sperrbildschirm.

**Kinderschutz-Regeln greifen zuverlässig (0.14.5)**

- Fehler behoben: Die App *Einstellungen* wurde bei „Gesperrt“ oder in Sperrzeiten mit angehalten, obwohl sie auf „Immer erlaubt“ stand. Android-Einstellungen enthalten eine Ersatz-Startseite, deshalb galten sie fälschlich als Launcher.
- Änderungen der Eltern (App sperren, Bildschirm sperren) kommen per Push sofort am Kindgerät an, auch wenn die App dort nicht geöffnet ist. Voraussetzung ist ein laufendes ntfy. Bis 0.14.3 wurde ntfy vom Kinderschutz selbst angehalten, dadurch kamen Änderungen erst beim nächsten Abgleich (bis zu 15 Minuten) oder beim Öffnen der App an.
- **„Jetzt sperren“** in der Kindergeräte-Übersicht macht jetzt dasselbe wie *Gerät → Bildschirm → Sperren*: Sperrbildschirm mit Eltern-PIN, Tasten und Power-Menü gesperrt. „Entsperren“ hebt beides auf.
- **Sperrzeiten** (*Zeiten*, z. B. Schlafenszeit) und „Gesperrt“ wirken genauso: Zu Beginn legt sich der Sperrbildschirm sofort über jede App (ab 0.14.6 außer „Immer erlaubt“). Tasten, Statusleiste und Power-Menü sind gesperrt (Geräteeigentümer). Frei bleibt nur ein laufendes Telefonat. Mit der Eltern-PIN lässt sich das Gerät für eine gewählte Zeit freigeben; am Ende der Sperrzeit verschwindet der Sperrbildschirm von selbst.
- Absturz behoben: *Standort teilen → Offline-Karte herunterladen*, wenn die Karte vorher noch nicht geöffnet war.

**Gesperrte Apps werden wieder zuverlässig freigegeben (0.14.4)**

- Fehler behoben: Auf Kindgeräten mit Geräteeigentümer blieben vom Kinderschutz angehaltene Apps (z. B. *Einstellungen*, Chrome, Kontakte) gesperrt, obwohl sie freigegeben oder per Eltern-PIN entsperrt wurden. Nach dem Update gibt der Familyplaner alle zu Unrecht angehaltenen Apps innerhalb von 30 Sekunden frei.
- ntfy (Push-Zustellung) wird nie mehr gesperrt, damit Anrufe und Meldungen der Eltern immer ankommen.

**Einheitliche Symbol-Kacheln überall, harte Bildschirmsperre (0.14.3)**

- **Mehr → Einstellungen** (Werkzeuge, Familie verwalten, Benachrichtigungen, Konto) erscheinen jetzt ebenfalls als Symbol-Kacheln, wie die Bereiche. Wer unter *Design* „Liste“ wählt, bekommt sie wieder als Zeilen.
- Alle kleinen Kacheln sind **gleich hoch und gleich breit**. Der Name steht **einzeilig und vollständig** darin; lange Namen werden dafür kleiner geschrieben.
- Neuer Standard für alle Handys (einmalig umgestellt): **ohne Themen-Überschriften**, **4 Kacheln nebeneinander**. Beides lässt sich unter *Kacheln anordnen* wieder ändern („Nach Themen gruppieren“, „Symbole je Zeile“).
- **Bildschirmsperre ohne Hintertür** (Kindgerät mit Geräteeigentümer): Während der Sperre sind Home, Übersicht, Zurück, Statusleiste, Benachrichtigungen, Lautstärke- und andere Tasten ohne Wirkung. Der **Powerknopf** schaltet nur noch das Display an und aus; langes Drücken (Neustart, Ausschalten) ist abgeschaltet. Erreichbar bleibt nur die Telefon-App für Notrufe.
- **App „Gesperrt mit PIN“:** In *Kindergeräte → Kind → Apps* eine App antippen → **Gesperrt mit PIN**. Am Kindgerät erscheint beim Öffnen der Sperrbildschirm; nach Eingabe der **Eltern-PIN** ist die App für die gewählte Zeit (15 Min. bis 2 Std.) nutzbar, danach wieder gesperrt. Die PIN legt ihr unter *Kindergeräte → Eltern-PIN* fest und könnt sie dort jederzeit ändern. Ältere Kinder-Apps behandeln die App als „Gesperrt“.
- Die Zeit-Knöpfe (15 Min. bis 2 Std.) im PIN-Dialog und bei Freigaben brechen nicht mehr um, sondern rutschen bei Platzmangel als Ganzes in die nächste Zeile.
- Kindgeräte ohne Geräteeigentümer (Variante 1): Die Benachrichtigungsleiste wird sofort wieder geschlossen (ab Android 12), der Sperrbildschirm kommt nach jedem anderen Fenster zurück. Power-Menü und Systemtasten lassen sich dort nicht abschalten.

**Kindergeräte und Infoscreens aktualisieren sich selbst (0.14.2)**

- Liegt nach `sudo familyplaner-update` eine neue App auf dem Server, laden **Kindergeräte mit Geräteeigentümer (Variante 2)** und **verwaltete Infoscreens** sie selbst und installieren sie ohne Rückfrage. „Keine Apps installieren“ gilt dafür nicht: Die Sperre wird nur für das eigene Update aufgehoben und danach wieder gesetzt.
- Die App prüft dafür alle 15 Minuten im Hintergrund (auch ohne geöffnete App) und sofort, wenn die Push-Meldung „Neue Version“ ankommt.
- Alle anderen Handys bekommen weiterhin einmal je Version die Benachrichtigung und installieren mit *Herunterladen und installieren*. Diese Benachrichtigung kommt jetzt auch ohne Push spätestens nach 15 Minuten.
- Kindergeräte nach Variante 1 (ohne Geräteeigentümer) brauchen beim Update weiterhin einmal *Installieren* am Gerät; das verlangt Android.

**Bildschirmsperre mit Eltern-PIN, Absturz auf Android 13 behoben, Anruf-Hinweis nach Updates (0.14.1)**

- **Bildschirm sperren:** *Kindergeräte → Kind → Gerät → Sperren* sperrt das Kindgerät, bis die Eltern-PIN eingegeben wird. Das Kind kommt nach dem Entsperren der Android-Sperre nur bis zum Familyplaner-Sperrbildschirm. Erlaubt bleiben Telefon, Notruf und der Familyplaner. Eltern entsperren mit **Entsperren** in der Eltern-App oder am Kindgerät mit der PIN. Details: Kindergeraete.md.
- **Absturz behoben:** Auf Handys mit Android 13 und älter stürzte die App ab, sobald jemand einen Status (z. B. „ist auf dem Heimweg“) gesetzt hatte und die Kinder-Startseite „Wo ist …?“ zeigte.
- **Anruf-Hinweis nach jedem Update:** Android setzt „Vollbild-Benachrichtigungen“ bei jedem App-Update außerhalb des Play Store zurück. Das lässt sich nicht verhindern. Ab 0.14.1 empfiehlt die App stattdessen **„Über anderen Apps einblenden“**: Das bleibt bei Updates erhalten und öffnet den Anrufbildschirm auch bei gesperrtem Handy. Ist es erlaubt, erscheint der Hinweis nicht mehr.
- **Updates trotz „Keine Apps installieren“:** Diese Sperre (Variante 2) blockierte bisher auch die Updates des Familyplaners selbst. Ab 0.14.1 hebt die App sie nur für ihr eigenes Update kurz auf und setzt sie danach wieder. **Einmalig für das Update auf 0.14.1:** in der Eltern-App beim Kind *Mehr → Keine Apps installieren* ausschalten, das Update am Kindgerät installieren lassen und den Schalter wieder einschalten.

**Startseite frei gestalten, Zutaten auswählen, Rezept aus dem Essensplan, Push bei neuer Version (0.14.0)**

- **Startseite:** Alle Bereiche erscheinen jetzt standardmäßig als kleine **Symbol-Kacheln** mit Namen, wie unter *Mehr → Zuletzt geöffnet*. Das gilt auch für *Mehr → Alle Bereiche*.
- **Eigene Anordnung:** *Kacheln anordnen und Darstellung wählen* (unten auf der Startseite) bzw. *Mehr → Design → Kacheln anpassen*:
  - Reihenfolge per Ziehen am Griff ⠿, Kacheln ausblenden, eigene Farbe je Kachel;
  - **Alle Kacheln als:** Nur Symbol, Liste, Kachel, Breit oder Mit Inhalt;
  - je Kachel eine eigene Darstellung, z. B. Kalender und Aufgaben *Mit Inhalt*, alles andere als Symbol;
  - **Symbole je Zeile:** 3 bis 6.
- Die Einstellung gilt nur für dieses Handy. *Standard* stellt alles auf Symbole zurück. Wer vorher breite Kacheln oder Kacheln mit Inhalt hatte, sieht nach dem Update erst einmal Symbole und kann sie wieder einstellen.
- **Zutaten auf die Einkaufsliste:** Im Rezept *Zutaten auf die Einkaufsliste …* öffnet eine Liste mit Häkchen. Nur die angehakten Zutaten kommen auf die Liste. Was schon offen auf der Einkaufsliste steht, ist anfangs nicht angehakt („steht schon auf der Liste“). *Alle* und *Keine* setzen alle Häkchen auf einmal.
- **Rezept aus dem Essensplan öffnen:** Gerichte aus einem Rezept tragen im Wochenplan ein kleines Buch-Symbol. Antippen → **Rezept öffnen** zeigt das Rezept mit Zutaten und Zubereitung. Das geht auch für Kinder, die den Plan nur ansehen dürfen.
- **Push bei neuer Version:** Sobald nach `sudo familyplaner-update` eine neuere App auf dem Server liegt, bekommt jedes Handy eine Benachrichtigung „Neue Familyplaner-Version …“. Nur Handys mit älterer App zeigen sie an, einmal je Version. Antippen öffnet *Mehr* mit dem Knopf zum Herunterladen. Abschaltbar unter *Benachrichtigungen → System → Neue App-Version zum Herunterladen*.

**Mitglied erneut einladen – gleiche ID, alles bleibt (0.13.3)**

- *Mehr → Familie → Familienmitglieder* → beim Mitglied auf das **QR-Symbol (Erneut einladen)** tippen. Für entfernte Mitglieder: *Mehr → Familie → Daten ehemaliger Mitglieder* → **Erneut einladen**.
- **Bisherige Geräte abmelden** (Standard an): für ein neues, zurückgesetztes oder verlorenes Handy. Aus = zusätzliches Gerät, die alten bleiben angemeldet.
- **Gültig:** 1 Stunde, 1 Tag oder 7 Tage; der Code gilt nur einmal.
- Auf dem Handy: Familyplaner öffnen (ggf. vorher abmelden) → **Mit Einladung beitreten** → QR-Code scannen oder Code eingeben, **Namen leer lassen**.
- Das Mitglied meldet sich mit **derselben ID** an: Stundenplan, Taschengeld, Termine, Rechte, Kinderschutz-Regeln, Punkte usw. sind sofort da. Ein entferntes Mitglied ist danach wieder Mitglied der Familie (keine Beitrittsbestätigung nötig).
- Hat sich ein Kind schon mit einem **neuen** Konto angemeldet, die Einträge des alten Kontos unter *Daten ehemaliger Mitglieder* → **Zuweisen …** übernehmen (siehe 0.13.1) und das alte Konto nicht erneut einladen.

**Korrektur Kindergeräte als Geräteeigentümer (0.13.2)**

- Bis 0.13.1 gab der Familyplaner die Geräteverwaltung (Device Owner) beim Öffnen sofort wieder ab, wenn das Gerät kein Infoscreen war. Damit blieben die harten Sperren der Variante 2 wirkungslos. Jetzt gibt nur ein Infoscreen, der entfernt wird, die Verwaltung ab; ein Kindgerät behält sie.
- Wer Variante 2 schon eingerichtet hat: Familyplaner auf 0.13.2 aktualisieren und mit `adb shell dpm list-owners` prüfen. Steht dort kein Familyplaner mehr, den Befehl aus [Kindergeraete.md](Kindergeraete.md), D.4, erneut ausführen (ohne Konten auf dem Gerät geht das ohne Zurücksetzen).

**Daten ehemaliger Mitglieder behalten und neu zuweisen (0.13.1)**

- Wird ein Mitglied entfernt (*Mehr → Familie → Familienmitglieder → Entfernen* oder `familyplaner-admin remove-member`), werden nur seine Geräte abgemeldet. **Alle Einträge bleiben erhalten:** Stundenplan, Taschengeld-Konto und Buchungen, Termine, Aufgaben, Wünsche, Notfall-Infos, Kleidergrößen, Startseite, Kinderschutz-Regeln usw.
- **Neu zuweisen:** *Mehr → Familie → Daten ehemaliger Mitglieder* (nur Eltern). Dort steht jedes entfernte Mitglied mit seinen Einträgen. **Zuweisen …** antippen:
  - **An:** das Mitglied, das die Einträge bekommt (z. B. das neue Kind).
  - **Was:** Bereiche ankreuzen. Chatnachrichten, Fotos, Punkte/Level, Periodenkalender und Verlauf sind vorab abgewählt, weil sie zur Person gehören, die sie erstellt hat.
  - **Vorhandenes ersetzen:** Hat das Ziel schon einen eigenen Stundenplan, ein Taschengeld-Konto oder Kinderschutz-Regeln, werden sie nur mit diesem Schalter durch die alten ersetzt; sonst bleiben die alten Einträge liegen und lassen sich später noch zuweisen.
  - **Rechte übernehmen** (Kind → Kind): Die freigegebenen Bereiche des alten Kindes gelten auch für das neue.
- Überall, wo das alte Mitglied genannt war (Aufgabe zugewiesen, Termin-Teilnahme, Fahrdienst, Ticket-Inhaber …), steht danach das neue Mitglied.
- **Löschen** entfernt die übrigen Einträge eines ehemaligen Mitglieds endgültig (Chats und Medien bleiben).
- Endgültiges Löschen mit allen Daten per Server-Befehl geht weiterhin: `familyplaner-admin remove-member <mitglieds-id> --daten-loeschen` (siehe [Serverbefehle.md](Serverbefehle.md), Abschnitt 6).
- Wurde ein Mitglied vor 0.13.1 per `remove-member` gelöscht, sind seine Daten schon weg; zurück nur über eine Sicherung (1.5). Wurde es in der App entfernt, sind die Daten noch da und erscheinen nach dem Update in der Liste.

**Kindergeräte – Bildschirmzeit, Apps, Sperren und Fernsteuerung (0.13.0)**

Ähnlich wie Google Family Link, aber über den eigenen Server. Eltern verwalten alles in der Eltern-App unter **Mehr → Gesundheit & Sicherheit → Kindergeräte** (Suche: „Kindergeräte“ oder „Bildschirmzeit“); Kinder sehen dort **„Mein Handy“**.

*Einrichten (einmalig je Kind):*

1. Eltern: **Kindergeräte → Eltern-PIN** festlegen (4–8 Ziffern). Die PIN wird nur als Hash auf dem Server gespeichert und nie an Kindgeräte geschickt.
2. Eltern: Kind antippen → **Kinderschutz einschalten** (Vorschlag: 2 Stunden pro Tag, Schlafenszeit 20–7 Uhr).
3. Am Kindgerät (angemeldet als das Kind): **Kindergeräte → Mein Handy → Einrichtung** der Reihe nach antippen:
   - **Bedienungshilfe „Familyplaner Kinderschutz“** – erkennt, welche App geöffnet wird. Es werden keine Bildschirminhalte oder Eingaben gelesen.
   - **Nutzungszugriff** – misst die Bildschirmzeit.
   - **Geräteadministrator** – für „Bildschirm sperren“ und als Schutz vor dem Abschalten.
   - **Bitte-nicht-stören-Zugriff** – damit „Lautlos“ geht (sonst wird nur auf Vibration geschaltet).
   - **Über anderen Apps einblenden** – der Sperrbildschirm erscheint sofort.
   - Lässt sich die Bedienungshilfe nicht einschalten (**„Eingeschränkte Einstellung“**, Android 13+ bei Apps außerhalb des Play Store): *Einstellungen → Apps → Familyplaner → ⋮ oben rechts → „Eingeschränkte Einstellungen zulassen“*, danach erneut versuchen.
4. Benachrichtigungen am Kindgerät erlauben (Hinweise „Noch 5 Minuten“, Anfragen, Live-Ansicht).

*Was Eltern einstellen können (Kind antippen):*

- **Übersicht:** heutige Nutzung, Zustand (frei, gesperrt, Sperrzeit, Zeit aufgebraucht), **Jetzt sperren / Entsperren**, **+15/+30/+60 Min.** für heute, offene **Anfragen** (Erlauben mit 15 Min. bis 2 Std., bei Apps auch *Dauerhaft*, oder Ablehnen) und die heute genutzten Apps.
- **Zeiten:** Bildschirmzeit pro Tag getrennt für Mo–Fr und Sa/So, **Sperrzeiten** (Vorlagen *Schlafenszeit*, *Schule*, *Essenszeit* oder eigene; über Mitternacht möglich).
- **Apps:** Liste der installierten Apps mit heutiger Nutzung. Je App: *Erlaubt* (zählt zur Zeit), *Begrenzt* (eigenes Tageslimit), *Gesperrt* oder *Immer erlaubt* (auch bei Sperre, zählt nicht zur Zeit). Schalter **„Neue Apps erst freigeben“**.
- **Gerät:** **Ton an**, **Vibration**, **Lautlos**, Lautstärke setzen, **Klingeln** (30 Sek. laut, auch bei lautlos – zum Wiederfinden), **Bildschirm sperren**, **Nachricht** auf den Bildschirm, **Status aktualisieren**. Unter jedem Befehl steht, ob das Gerät ihn ausgeführt hat.
- **Live ansehen:** **Bildschirm**, **Kamera hinten** oder **Kamera vorne**. Das Kind bekommt eine Anfrage und muss **Zulassen** tippen; beim Bildschirm fragt Android zusätzlich selbst. Während der Übertragung zeigt das Kindgerät dauerhaft „🔴 … sieht deinen Bildschirm“ mit **Beenden**. Höchstens 10 Minuten, etwa ein Bild pro Sekunde, nichts wird gespeichert.
- **Mehr:** Schutzstatus des Kindgeräts (was eingerichtet ist), eigener Sperrhinweis, Kinderschutz pausieren, Optionen für Geräteeigentümer.

*Am Kindgerät:*

- Ist etwas gesperrt, erscheint ein Sperrbildschirm mit Grund und drei Wegen:
  - **🙋 Mama oder Papa fragen** – schickt eine Anfrage (mehr Zeit, diese App, Entsperren) als Push an alle Eltern. Die Antwort kommt als Benachrichtigung zurück, und die Sperre geht von selbst weg.
  - **🔑 Eltern-PIN eingeben** – Eltern geben persönlich am Kindgerät frei (15 Min. bis 2 Std., wahlweise nur für diese App). Nach 5 falschen Versuchen 15 Minuten Pause (ab dem 10. eine Stunde), und Eltern bekommen eine Warnung.
  - **Telefon**, **Familyplaner** und Apps auf *Immer erlaubt* bleiben nutzbar.
- 5 Minuten vor Ablauf kommt ein Hinweis.
- Schaltet das Kind Bedienungshilfe, Nutzungszugriff oder Geräteadministrator ab, bekommen Eltern eine Benachrichtigung („⚠️ Kinderschutz … ausgeschaltet“).

*Optional: harte Sperren als Geräteeigentümer (Device Owner)*

Ohne diesen Schritt lässt sich der Schutz von einem geschickten Kind abschalten (Eltern werden dann benachrichtigt). Als Geräteeigentümer setzt der Familyplaner zusätzlich: gesperrte Apps werden **pausiert** (lassen sich gar nicht öffnen), **nicht deinstallierbar**, **kein abgesicherter Modus und kein Zurücksetzen** über die Einstellungen, auf Wunsch **keine App-Installationen** und **Kamera aus** (*Kind → Mehr*). Dafür muss das Kindgerät **zurückgesetzt** und **ohne Google-Konto** eingerichtet werden (Konten erst danach hinzufügen), dann am PC:

```
adb shell dpm set-device-owner de.reuschlerit.familyplaner.debug/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
```

(Die APK aus dem Repository ist eine Debug-Version; bei einer selbst signierten Release-Version ohne `.debug`.) Wieder entfernen: im Familyplaner Kinderschutz pausieren und das Gerät zurücksetzen.

**Ausführliche Schritt-für-Schritt-Anleitung für beide Varianten, inklusive aller Rechte per `adb`: [Kindergeraete.md](Kindergeraete.md).**

**App-Anrufe an der Smartwatch (0.12.2)**

- Eingehende App-Anrufe erscheinen jetzt auch auf verbundenen Uhren (z. B. Amazfit über die Zepp-App, Galaxy Watch, Huawei/Honor). Die Uhr zeigt **„📞 Anruf von …“** wie eine Nachricht und vibriert so, wie sie es bei Nachrichten tut.
- Grund: Uhren-Apps leiten die dauerhafte Anruf-Benachrichtigung von Apps nicht weiter. Der Familyplaner schickt deshalb zusätzlich eine normale, am Handy stille Benachrichtigung. Sie verschwindet beim Annehmen, Ablehnen oder Auflegen.
- Annehmen geht nur am Handy. Auf Uhren, die Knöpfe aus Benachrichtigungen zeigen (z. B. Wear OS), gibt es *Ablehnen*.
- In der Uhren-App muss der **Familyplaner für Benachrichtigungen freigegeben** sein (Zepp: *Profil → Gerät → Benachrichtigungen → App-Benachrichtigungen*). Abschalten lässt sich das am Handy unter *Einstellungen → Apps → Familyplaner → Benachrichtigungen → „App-Anrufe an der Smartwatch“*.

**Korrektur (0.12.1)**

- Infoscreen im Webbrowser: Die Profilbilder der Familienmitglieder werden wieder ganz und scharf im Kreis gezeigt (vorher war nur ein vergrößerter, verschwommener Ausschnitt zu sehen). Nach dem Server-Update die Infoscreen-Seite einmal neu laden (F5).

**Tickets & Fahrkarten (0.12.0)**

- Neuer Bereich **Tickets** (*Mehr → Freizeit & Unterwegs → Tickets*, auch über *Karten & Codes*): Deutschlandticket, Monats- und Schülerkarten, Bahn- und Flugtickets oder Eintrittskarten der ganzen Familie an einem Ort.
- **+** → Art wählen → **Für wen?** → Ticket übernehmen: **Screenshot / Foto**, **PDF** (z. B. aus der Mail) oder **Code scannen**. Der QR-, Aztec- oder PDF417-Code wird auf dem Handy erkannt; das Bild wird zusätzlich als Original gespeichert.
- **Gültig ab/bis**: Beim Deutschlandticket und bei Monatskarten wird der laufende Monat vorgeschlagen.
- **Das Kind sieht sein Ticket:** Wer als Inhaberin oder Inhaber gewählt ist, sieht das Ticket in der eigenen App – ganz ohne weitere Freigabe. Unter *Wer darf es außerdem sehen?* lassen sich z. B. die anderen Eltern hinzufügen (Standard). Geschwister sehen fremde Tickets nicht.
- Antippen zeigt das Ticket **groß mit voller Helligkeit** zum Vorzeigen – als Original oder nur der Code groß.
- **Gleiches Ticket für den nächsten Monat**: ein Tipp, wenn sich das Abo verlängert und der Code gleich bleibt. Ändern dürfen die Person, die das Ticket angelegt hat, und freigegebene Eltern; Kinder nur ansehen.
- **Erinnerung** 2 Tage vor Ablauf um 18 Uhr an alle, die das Ticket sehen (abschaltbar je Ticket und unter *Benachrichtigungen → Tickets*).
- Kinder brauchen dafür das Recht **Karten & Codes: Lesen** (bei Kindern Standard). Tickets erscheinen nie am Infoscreen.

**Übersichtlicher und besser suchen (0.11.0)**

- **Suche findet jetzt auch Inhalte:** Lupe oben auf der Startseite oder Suchfeld unter *Mehr*. Neben Bereichen und Einstellungen findet sie **Personen** und **Inhalte**: Termine (auch Ort und Notiz), Aufgaben, Routinen, Tagesabläufe, Einkaufsliste, Vorrat, Rezepte (auch Zutaten und Schritte), Essensplan, Chat-Nachrichten, Pinnwand, Geburtstage und Geschenkideen, Wunschzettel, Urlaub und Packlisten, Fotos und Alben, Medikamente und Arzttermine, Abos, Zeitkapsel, Familienrat, Haltestellen, Smart-Home-Geräte und mehr.
- Ein Tipp auf einen Treffer öffnet ihn direkt (z. B. den Termin, das Rezept, den Chat). Bei vielen Treffern filtern Knöpfe nach Art („Termin“, „Rezept“ …).
- Mehrere Wörter grenzen ein („zahn lena“). Umlaute dürfen fehlen („mueller“ findet „Müller“). Treffer im Titel stehen oben.
- **Zuletzt gesucht** steht als Knöpfe im leeren Suchfeld. Ohne Eingabe zeigt die Suche alle Bereiche nach Themen und alle Einstellungen.
- Nie durchsucht werden Periodenkalender, die Nummern, Passwörter und Notizen von *Karten & Codes* (nur deren Namen) und alles, was die Person nicht sehen darf. Die Suche läuft nur auf dem Handy.
- **Neue Themen:** Die Bereiche sind sortiert nach *Alltag planen*, *Haushalt & Zuhause*, *Familie & Kontakt*, *Spiel & Erinnerungen*, *Freizeit & Unterwegs*, *Gesundheit & Sicherheit* und *Geld & Verwaltung*. Eigene Reihenfolgen bleiben erhalten.
- **Mehr** ist aufgeräumt: oben **Zuletzt geöffnet** (die letzten Bereiche zum schnellen Wiederfinden), dann *Alle Bereiche*, darunter die **Einstellungen** in klaren Gruppen (*Werkzeuge*, *Familie verwalten*, *Benachrichtigungen & Standort*, *Mein Konto & Aussehen*) – jetzt mit kurzer Beschreibung je Eintrag und *Kacheln anordnen* direkt erreichbar.

**Smart-Home-Szenen und Automatik nach Ort (0.10.0)**

- *Smart-Home* → Symbol oben **Szenen & Automatik** (nur Eltern). Eine **Szene** schaltet mehrere Geräte auf einen Tipp, zum Beispiel „🌙 Gute Nacht“: *Alle Lichter* aus und Fernseher aus. Sammel-Einträge gibt es für alle Lichter, Schalter, Lautsprecher/TVs und Rollläden.
- Die Szenen erscheinen oben im Smart-Home als Knöpfe. Mit *Kinder und Infoscreen dürfen starten* starten auch Kinder (mit Schreibrecht für Smart-Home) und die Smart-Home-Kachel am Infoscreen sie.
- **Automatik nach Ort:** Auslöser *Erste Person kommt an*, *Letzte Person geht*, *Bestimmte Person kommt an / geht* für eine Zone der Karte (z. B. „Zuhause“). Dazu optional ein Zeitfenster und *Nur wenn es dunkel ist*. Ausgeführt wird eine Szene und/oder einzelne Geräte. Beispiel: Erste Person kommt nach Hause, dunkel → Flurlicht an.
- Es zählen alle, die ihren Standort teilen. Eine Automatik läuft höchstens alle 5 Minuten; auf Wunsch bekommen die Eltern eine Nachricht („Smart-Home“).

**Vorrat mit Barcode (0.10.0)**

- Neuer Bereich **Vorrat**: was zu Hause ist, wie viel und bis wann es haltbar ist, sortiert nach Ort (Kühlschrank, Tiefkühler, Vorratsschrank …). Oben steht, was bald aufgebraucht werden sollte.
- **Barcode scannen:** Symbol oben rechts. Ist das Produkt schon im Vorrat, wird eins dazugezählt; sonst schlägt die App Name und Marke vor (über den Server bei Open Food Facts, abschaltbar).
- **Leer → Einkaufsliste:** Fällt die Anzahl auf den Mindestbestand (0 = wenn leer), steht der Artikel automatisch auf der Einkaufsliste. Wird er im Laden abgehakt, zählt der Vorrat wieder hoch.
- Erinnerung morgens um 9 Uhr, wenn etwas in den nächsten 2 Tagen abläuft (Benachrichtigungsart „Vorrat“).

**Einkaufsliste nach Läden (0.10.0)**

- Auf der Karte eine Zone anlegen (z. B. „Bäcker“, „Drogerie“) und **Das ist ein Laden** einschalten.
- Einkaufsliste → Ansicht **Nach Läden**: Artikel stehen unter ihrem Laden, im Laden nach Gängen (Kategorien) sortiert. Laden eines Artikels: lange drücken → *Laden*. Oben filtern die Laden-Knöpfe; neue Artikel bekommen den gewählten Laden.
- **Erinnerung beim Vorbeigehen:** Wer mit geteiltem Standort an einem Laden ankommt, bekommt eine Nachricht, was dort auf der Liste steht (höchstens alle 3 Stunden je Laden, Art „Einkaufsliste“).

**Müllabfuhr für mehrere Wohnorte (0.10.0)**

- *Müllabfuhr* → **Wohnort hinzufügen** (z. B. zweiter Haushalt oder Oma): eigener Kalender-Link (oder ICS-Datei), eigene Personen, die dort wohnen, und eigene Regeln, wer rausstellt.
- Oben schalten Knöpfe zwischen *Alle* und den Wohnorten um. Die Erinnerung am Vorabend bekommen nur die Personen des Wohnorts (leer = alle) und sie nennt den Wohnort.
- Am Infoscreen lässt sich die Müll-Kachel auf einen Wohnort festlegen (Kachel antippen → *Wohnort*).
- Bisherige Termine bleiben unverändert beim ersten Wohnort „Zuhause“.

**Tagesablauf für Kinder (0.10.0)**

- Neuer Bereich **Tagesablauf**: Eltern legen je Kind Abläufe mit Bildern an, z. B. „🌅 Morgens“: 🪥 Zähne putzen, 👕 Anziehen, 🎒 Schultasche packen. Vorlagen für morgens, abends und nach der Schule; Wochentage und Zeitraum wählbar.
- Kinder haken selbst ab, in ihrer App oder am Infoscreen. Sind alle Schritte erledigt, gibt es ein 🎉. Am nächsten Tag ist alles wieder offen.
- Infoscreen: Kachel **Tagesablauf (Kinder)** einschalten und bei Bedarf *Abhaken am Infoscreen erlauben*. Gerade laufende Abläufe stehen oben.

**Abfahrten Bus & Bahn (0.10.0)**

- Neuer Bereich **Abfahrten** (unter Freizeit & Unterwegs): Haltestelle anlegen (mit Fußweg in Minuten), Linie und Richtung eintragen.
- **Fahrplanaushang abfotografieren:** bei der Linie je Spalte (Montag–Freitag, Samstag, Sonn- und Feiertag) *📷 Aushang* oder *Aus Galerie*. Die Uhrzeiten werden auf dem Handy erkannt – auch die übliche Form „6 | 05 25 45“. Bitte danach kurz prüfen.
- Die App und die Infoscreen-Kachel **🚌 Abfahrten** zeigen die nächsten Abfahrten, die man zu Fuß noch erreicht, mit „in 4 Min.“.

**Bewegungsmelder am Infoscreen (0.10.0)**

- *Mehr → Infoscreens → Gerät → Bewegungsmelder*: einen Bewegungs- oder Präsenzmelder aus Home Assistant wählen. Der Bildschirm wird nach der eingestellten Zeit ohne Bewegung dunkel und wacht auf, sobald jemand vorbeigeht (oder ihn antippt).
- *Nur während der Nachtruhe* oder *Den ganzen Tag*. Funktioniert am Tablet und im Browser.

**Server-Zustand für Eltern (0.10.0)**

- Neue Kachel **Server-Zustand** (nur Eltern): letzte Sicherung, freier Speicher, ob Home Assistant erreichbar ist, Server-Version und ob ein Update verfügbar ist. Probleme stehen oben als Warnung.
- Die Angabe zur Sicherung schreibt das Sicherungsskript (ab 0.10.0). Nach dem Update also einmal eine Sicherung laufen lassen.

**Zugangsdaten tauschen und Release-Signatur (0.10.0)**

- Neuer Befehl auf dem Server: `sudo familyplaner-rotate-secrets` (ohne Docker) bzw. `./rotate-secrets.sh` (Docker) erzeugt Datenbank-Passwort, Anmelde-Schlüssel und TURN-Schlüssel neu. Die Geräte bleiben angemeldet. Details: *Serverbefehle.md*, Abschnitt 13.
- Die App kann jetzt als **signierte Release-Version** mit eigenem, neuem Schlüssel gebaut werden (Anleitung in *Serverbefehle.md*, Abschnitt 14). Achtung: Die Release-App ist eine **eigene App** neben der bisherigen. Alle Geräte müssen sie einmal neu installieren und neu verbinden; danach die alte App deinstallieren.

**Vibration beim Schalten (0.9.5)**

- Beim Schalten eines Smart-Home-Geräts vibriert das Handy: kurz beim Antippen, ein Doppelklick, sobald Home Assistant geschaltet hat, und ein längeres Brummen, wenn es nicht geklappt hat. Gilt in *Smart-Home* und an der Smart-Home-Kachel des Infoscreens.

**Jeder Bereich als eigene Infoscreen-Kachel (0.9.4)**

- Die Sammelkachel „Weitere Bereiche“ gibt es nicht mehr. Stattdessen lässt sich **jeder Bereich als eigene Kachel** einschalten, verschieben und in der Größe ändern: *Mehr → Infoscreens → Gerät → Kacheln*.
- Neu dabei sind auch die Bereiche aus 0.9.0: **Müllabfuhr** (nächste Abholungen mit farbiger Tonne und wer rausstellt), **Familienrat** (offene Abstimmungen mit Zwischenstand, sonst das letzte Ergebnis), **Kindermund** (die neuesten Sprüche und Fotos; Briefe der Zeitkapsel nie), **Smart-Home** (Geräte mit Zustand), **Kleidergrößen**.
- Weitere Kacheln mit Inhalt: Countdowns, Geburtstage, Fahrdienst (nächste 7 Tage, „Fahrer gesucht“), Urlaub, Wunschzettel, Galerie (neueste Fotos), Medikamente, Notfall-Infos. Taschengeld, Ferien & Betreuung, Kalender, Aufgaben, Einkauf, Essensplan, Stundenplan, Pinnwand und Wetter gibt es zusätzlich als Kachel zum Öffnen.
- Am Tablet öffnet ein Tipp auf eine Bereichs-Kachel den Bereich zum Ansehen (nach 3 Minuten zurück zum Infoscreen). Im Browser zeigen die Kacheln denselben Inhalt.
- **Smart-Home am Infoscreen schalten:** bei der Kachel *Schalten am Infoscreen erlauben* einschalten. Geschaltet werden nur Geräte, bei denen „Kinder dürfen schalten“ an ist.
- Wer vorher „Weitere Bereiche“ benutzt hat, bekommt die dort ausgewählten Bereiche automatisch als einzelne Kacheln an derselben Stelle.
- Nie als Kachel: Chat, Periodenkalender, Haushaltsbuch, Abos & Verträge, Karten & Codes, Spiele.

**Mülltonnen-Symbole (0.9.3)**

- Die Müllabfuhr zeigt jetzt farbige **Mülltonnen** statt farbiger Punkte: Restmüll grau, Bio braun, Papier blau, Gelber Sack gelb, Glas grün, Sperrmüll lila, Schadstoffe rot, Grünschnitt hellgrün, Weihnachtsbaum dunkelgrün. Auch in *Einrichten → Wer stellt raus?*.


**Update läuft im Hintergrund weiter (0.9.2)**

- Der Update-Download hing bis 0.9.1 an der Update-Karte. Wer während des Ladens wegscrollte, den Bereich wechselte oder das Handy drehte, brach ihn ab („The coroutine scope left the composition“). Jetzt lädt die App weiter, egal wohin man geht. Auch der automatische Download am verwalteten Infoscreen brach dadurch ab und ist behoben.
- **Update von einer älteren App (bis 0.9.1):** nach *Herunterladen und installieren* auf der Startseite bleiben, nicht scrollen und den Bildschirm anlassen, bis „Installieren“ erscheint. Einfacher: die APK einmal im Browser installieren (siehe unten bei 0.9.1).


**Update-Download repariert (0.9.1)**

- Das App-Update wird jetzt direkt in eine Datei geladen statt erst in den Arbeitsspeicher. Vorher brach der Download großer Updates mit „Server nicht erreichbar“ ab, obwohl der Server erreichbar war. Dasselbe gilt für das Speichern großer Videos.
- Die Texterkennung für den Scanner kommt jetzt über die Google-Play-Dienste des Handys (einmalig, danach offline). Die App ist dadurch wieder rund 20 MB kleiner. Beim allerersten Scannen kann die Meldung kommen, dass die Texterkennung eingerichtet wird: kurz warten, nochmal versuchen.
- Eigene Zeile bei „Wer ist wo“: „Du bist unterwegs“.
- **Falls das Update in der App trotzdem abbricht** (alte App vor 0.9.1): die APK einmal von Hand installieren. Am Handy im Browser `https://github.com/ReuschlerIT/Familyplaner/raw/main/deploy/apk/Familyplaner.apk` öffnen, herunterladen, antippen, *Installieren* (Daten und Anmeldung bleiben erhalten). Ab 0.9.1 klappen Updates wieder in der App.


**Neue Bereiche und „Unterwegs“ (0.9.0)**

- **„Unterwegs“:** Teilt eine Person ihren Standort und ist in keiner angelegten Zone, zeigt „Wer ist wo“ jetzt **🚶 Unterwegs** (vorher: nichts). Ein von Hand gesetzter Status hat weiterhin Vorrang. Ist der letzte Standort älter als 6 Stunden, steht dort weiter nichts.
- **Zettel-Scanner** (*Mehr → Alltag planen → Zettel-Scanner*): Elternbrief, Einladung zum Kindergeburtstag oder Terminkarte vom Arzt fotografieren (oder aus der Galerie wählen). Die App erkennt **Datum, Uhrzeit und Ort**, zeigt alles zum Prüfen an und trägt es mit **In den Kalender** als Termin ein, oder heftet es mit **Als Notiz** samt Foto an die Pinnwand. Die Texterkennung läuft **nur auf dem Handy** (Google ML Kit, offline); das Foto verlässt das Handy nur, wenn ihr es als Notiz oder Beleg speichert.
- **Kassenbon-Scanner** (Eltern; *Haushaltsbuch* → Scanner-Symbol oben, oder im Zettel-Scanner „Kassenbon“): Summe, Datum und Geschäft werden erkannt, die Kategorie vorgeschlagen (z. B. REWE → Lebensmittel, dm → Drogerie). Speichern legt eine Ausgabe im Haushaltsbuch an, auf Wunsch mit dem Foto als Beleg.
- **Abos & Verträge** (nur Eltern, *Mehr → Geld*): Streaming, Musikschule, Sportverein, Handy … mit Betrag, Beginn, Mindestlaufzeit, Verlängerung und Kündigungsfrist. Die App rechnet den **letzten Kündigungstag** aus und zeigt die Tage bis dahin; der Server erinnert die Eltern **X Tage vorher** (Standard 14) und am letzten Tag. Oben stehen die monatlichen und jährlichen Gesamtkosten. „0 Monate Laufzeit und Verlängerung“ heißt monatlich kündbar. Ist ein Vertrag gekündigt, „Schon gekündigt“ einschalten – dann kommt keine Erinnerung mehr.
- **Kleidergrößen** (*Mehr → Familie*): pro Kind Körpergröße, Kleidung, Schuhe, Hose, Oberteil, Jacke, Mütze, Handschuhe und Notizen. Jede Änderung wird mit Datum gemerkt („Zuletzt: Schuhe 30 → 31“). Mit **Teilen** schickt ihr die Größen z. B. an Oma vor dem Geburtstag. Mit ＋ lassen sich auch Personen ohne eigenes Konto eintragen. Kinder sehen die Größen, ändern dürfen nur Mitglieder mit Schreibrecht.
- **Familien-Kochbuch** (im Rezept unten): **Wer mag's?** – jede Person setzt für sich 😋, 😐 oder 🙅 (auch Kinder, die den Essensplan nur lesen dürfen). Abneigungen stehen rot darunter („Mag Lena nicht“). Dazu **Notizen vom Kochen** („Beim letzten Mal mit weniger Salz“) mit Person und Datum.
- **Zeitkapsel & Kindermund** (*Mehr → Familie*):
  - **Kindermund:** lustige Sprüche mit Alter oder Anlass, auch Fotos. Sieht die ganze Familie.
  - **Zeitkapsel** (Eltern): **Briefe** oder **Sprachnachrichten** an ein Kind mit einem Öffnungsdatum, vorgeschlagen ist der **18. Geburtstag** (aus dem Geburtsdatum im Profil). Bis dahin sieht das Kind höchstens einen verschlossenen Umschlag („Verschlossen bis …“), ohne Inhalt; mit „Verschlossenen Umschlag vorher zeigen“ aus sieht es gar nichts. Am Öffnungstag schaltet der Server den Inhalt frei und das Kind bekommt eine Benachrichtigung. Andere Kinder sehen fremde Briefe nie. Briefe und Sprachnachrichten werden auf dem Server verschlüsselt gespeichert.
- **Familienrat** (*Mehr → Familie*): Abstimmung mit Frage und 2 bis 12 Antworten starten, z. B. „Was machen wir am Sonntag?“. Alle bekommen eine Benachrichtigung und tippen ihre Antwort an (nochmal tippen nimmt die Stimme zurück). Einstellbar: mehrere Antworten, Ergebnis erst nach der eigenen Stimme, automatisches Ende nach 1 Tag, 2 Tagen oder 1 Woche. Am Ende bekommen alle das Ergebnis 🏆. Kinder unter 10 dürfen abstimmen, Kinder ab 10 auch Fragen stellen. Jede Person kann nur ihre eigene Stimme abgeben.
- **Müllabfuhr** (*Mehr → Haushalt & Zuhause*): Elternteil tippt auf ⚙ und trägt den **Link zum Abfuhrkalender** ein. Fast jeder Abfallbetrieb bietet ihn auf seiner Website an (meist „Abfuhrkalender“ → Straße wählen → „Kalender exportieren / abonnieren / iCal“). Der Link endet oft auf `.ics` oder beginnt mit `webcal://` – beides geht. Der Server holt die Termine **täglich** und erkennt Restmüll, Bio, Papier, Gelber Sack, Glas, Sperrmüll usw. Es geht auch ohne Link: **ICS-Datei** importieren.
  - **Wer stellt raus?** Pro Tonne eine feste Person, oder **reihum** (wechselt jede Woche). 🔕 schaltet die Erinnerung für eine Tonne ab.
  - **Erinnerung am Vorabend** zur eingestellten Uhrzeit (Standard 18 Uhr): Die zuständige Person bekommt „Du bist dran: Gelber Sack rausstellen“, alle anderen „Morgen: Gelber Sack · Max stellt raus“.
- **Smart-Home über Home Assistant** (*Mehr → Haushalt & Zuhause*): Steckdosen (z. B. Smart Life/Tuya), Lichter, Ventilatoren und Szenen aus Home Assistant schalten.
  1. Home Assistant: *Profil* (unten links) → *Sicherheit* → **Langlebige Zugriffstoken** → *Token erstellen*, Namen „Familyplaner“, Token kopieren. Smart-Life-Geräte vorher in Home Assistant einbinden (Integration „Tuya“).
  2. Auf dem Server in `deploy/.env` eintragen: `HA_URL=http://<adresse-von-home-assistant>:8123` und `HA_TOKEN=<token>`, dann `cd /opt/familyplaner/deploy && sudo docker compose up -d` (ohne Docker: `FP_HA_URL`/`FP_HA_TOKEN` in der env-Datei, Dienst neu starten). Der Server muss Home Assistant erreichen; die Handys nicht.
  3. In der App als Elternteil *Smart-Home* → ＋ → Geräte aus der Liste **freigeben**. Nur freigegebene Geräte erscheinen und lassen sich schalten. Antippen: Name, Raum, Symbol und **Kinder dürfen schalten**.
  - Kinder sehen Smart-Home erst, wenn Eltern es unter *Rechte* freigeben (Lesen = sehen, Schreiben = Geräte mit „Kinder dürfen schalten“ bedienen). Der Token bleibt auf dem Server.


**Browser-Infoscreen wie am Tablet (0.8.12)**

- **Alle Kacheln** aus der Eltern-App erscheinen jetzt auch im Browser, auch **Anrufen** und **Weitere Bereiche**.
- **Karte wie in der App:** dieselbe moderne Straßenkarte (verschiebbar, zoombar) mit den Personen. Ist beim Infoscreen „Einfache Karte (für alte Tablets)“ an, zeigt auch der Browser die einfache Karte.
- **Bedienen:** Ist bei Aufgaben bzw. Einkaufsliste „Bedienen erlaubt“ an, lassen sich im Browser Aufgaben abhaken, Einkäufe abhaken und mit **＋ Etwas fehlt** ergänzen.
- **Anrufen am PC:** In der Kachel „Anrufen“ auf eine Person klicken. Beim ersten Mal fragt der Browser nach dem **Mikrofon** → *Zulassen*. Das Gespräch läuft über Mikrofon und Lautsprecher bzw. Headset des PCs; *Auflegen* beendet es. Geht nur über eure HTTPS-Adresse.
- „Weitere Bereiche“ zeigt die freigegebenen Bereiche; öffnen lassen sie sich nur am Tablet in der App.


**Infoscreen im Browser – für den PC bei der Arbeit (0.8.11)**

Der Infoscreen läuft jetzt auch in jedem Browser, z. B. am PC mit Windows oder Linux. Es wird nichts installiert.

1. In der App als Elternteil: *Mehr → Infoscreens*.
   - **Gleiche Anzeige wie das Tablet:** beim Infoscreen auf das **QR-Symbol** tippen. Der PC wird ein weiteres Gerät dieses Infoscreens; Änderungen an den Kacheln gelten für Tablet und PC.
   - **Eigene Anzeige für den PC:** *Infoscreen hinzufügen*, z. B. „Büro“, und die Kacheln dafür einrichten.
2. Der Dialog zeigt einen Code und die Adresse, z. B. `https://familyplaner.example.de/infoscreen`.
3. Am PC die Adresse im Browser öffnen, den Code eingeben, *Verbinden*. Der Code gilt 60 Minuten und nur einmal.
4. Mit **F11** (oder dem Knopf ⛶ unten rechts, sichtbar beim Bewegen der Maus) auf Vollbild schalten.

- Der Browser zeigt dieselben Kacheln, Größen, Farben, Hintergrund, Person und Nachtruhe wie in der App eingestellt: Uhr, Wetter, Termine heute und nächste 7 Tage, offene Aufgaben, Essensplan mit Fotos, Einkaufsliste, Wer ist wo, Pinnwand, Stundenplan und eine Karte mit Standorten.
- Änderungen der Familie erscheinen sofort (Echtzeit-Verbindung), spätestens nach 2 Minuten.
- Die Anmeldung bleibt im Browser gespeichert. **Abmelden:** Knopf ⎋ unten rechts; oder als Elternteil in der App *Mehr → Angemeldete Geräte* das Gerät „Browser“ abmelden.
- Der PC braucht dieselbe Adresse wie die Handys unterwegs (eure Domain über HTTPS). Hinter Authelia muss die Familyplaner-Domain wie bisher ausgenommen sein.

**Anrufe kommen immer an: Dauerverbindung (0.8.10)**

- Bisher klingelten App-Anrufe bei gesperrtem Handy oder geschlossener App nur, wenn die ntfy-App das Handy geweckt hat. Fehlte ntfy oder wurde es vom Handy schlafen gelegt, sah man den Anruf erst beim Öffnen der App.
- Jetzt hält der Familyplaner selbst eine **Dauerverbindung** zum Familien-Server. Ein Anruf klingelt sofort: bei gesperrtem Handy mit dem Anrufbildschirm, bei entsperrtem Handy als Anruf-Banner mit *Annehmen* und *Ablehnen* (mit „Über anderen Apps einblenden“ direkt als Anrufbildschirm).
- Dafür zeigt Android eine stille, dauerhafte Benachrichtigung **„Bereit für Anrufe“**. Sie lässt sich in den Android-Einstellungen beim Kanal „Verbindung für Anrufe“ ausblenden; die Verbindung bleibt.
- Die Dauerverbindung startet beim ersten Öffnen nach dem Update und nach jedem Neustart des Handys von selbst.
- Ein- und ausschalten: *Mehr → Benachrichtigungen → Selbsttest → Dauerverbindung für Anrufe* (Standard an).
- **Wichtig:** Den Familyplaner von der **Akku-Optimierung ausnehmen**, sonst trennt Android die Verbindung im Ruhezustand. Die Startseite zeigt dazu einen Hinweis mit Knopf *Ausnehmen*. Bei Samsung zusätzlich: *Einstellungen → Akku → Hintergrundnutzungslimits*, Familyplaner nicht unter „Schlafende Apps“ oder „Tief schlafende Apps“.
- Sind weder „Vollbild-Benachrichtigungen“ (Android 14+) noch „Über anderen Apps einblenden“ erlaubt, zeigt die Startseite einen Hinweis; sonst erscheint ein Anruf nur als kleine Benachrichtigung. Android setzt „Vollbild-Benachrichtigungen“ bei jedem App-Update außerhalb des Play Store zurück. „Über anderen Apps einblenden“ bleibt erhalten und reicht für den Anrufbildschirm, auch über dem Sperrbildschirm (ab 0.14.1).

**Infoscreen: Kacheln, Karte, Anrufe, Stundenplan, Abhaken (0.8.8)**

- **Kacheln einstellen:** *Mehr → Infoscreens → Name*. Unter **Kacheln** stellst du die Spaltenzahl und die Höhe einer Zeile ein; darunter siehst du die Kacheln verkleinert so angeordnet wie auf dem Tablet. **Tippe auf eine Kachel**, um sie ein- oder auszublenden, nach vorne oder hinten zu schieben, ihre Breite (1 bis alle Spalten) und Höhe (automatisch oder 1–6 Zeilen) zu ändern. Ist eine Kachel höher als ihr Inhalt erlaubt, lässt sie sich am Tablet in sich scrollen. Danach **Speichern**.
- **Was die Kacheln zusätzlich können** (im selben Dialog):
  - *Essensplan:* Fotos der Gerichte zeigen.
  - *Pinnwand:* Bilder der Zettel zeigen.
  - *Offene Aufgaben:* Profilbilder zeigen und **Abhaken am Infoscreen erlauben**. Die Punkte bekommt die Person, der die Aufgabe gehört.
  - *Einkaufsliste:* **Ergänzen und abhaken am Infoscreen erlauben** („Etwas fehlt“).
  - *Wer ist wo, Termine, Stundenplan, Anrufen:* Profilbilder zeigen.
  - *Karte mit Standorten:* Profilbilder, „Einfache Karte“ erzwingen.
  - *Uhr:* **Datum oben mittig setzen**, Sekunden, Überschrift. Uhr und Datum stehen immer fest oben und scrollen nicht mit.
  - *Bereichs-Kacheln* (seit 0.9.4, z. B. Müllabfuhr, Familienrat, Geburtstage, Galerie, Notfall): jeder Bereich ist eine eigene Kachel mit Inhalt; ein Tipp öffnet ihn am Tablet nur zum Ansehen, nach 3 Minuten springt er zurück zum Infoscreen. Smart-Home: *Schalten am Infoscreen erlauben*. Chat, Karte im Vollbild, Periodenkalender, Haushaltsbuch, Abos, Karten & Codes, Spiele und Einstellungen sind am Infoscreen nie erreichbar.
- **Neue Kacheln** (anfangs aus): *Stundenplan heute*, *Karte mit Standorten*, *Anrufen* und alle Bereichs-Kacheln.
- **Anrufen:** Am Tablet auf eine Person tippen, der App-Anruf startet sofort, auch wenn das Tablet angeheftet ist. Danach kehrt es zum Infoscreen zurück. Anrufe an den Infoscreen gibt es nicht.
- **Für wen?** Oben in den Einstellungen *Ganze Familie* oder eine Person wählen. Für eine Person zeigt der Infoscreen nur ihre Termine (und solche ohne zugeordnete Personen), ihre Aufgaben, ihren Stundenplan, ihren Status und Standort. Essensplan, Einkaufsliste und Pinnwand bleiben für alle gleich. Beispiel: Tablet im Kinderzimmer nur für das Kind, Tablet im Flur für die ganze Familie.
- **Karte auf alten Tablets:** Die normale Karte braucht OpenGL ES 3. Ältere Tablets (z. B. Galaxy Tab A SM-T560 mit Mali-400-Grafik) bekommen automatisch eine einfache Karte aus fertigen Kartenbildern; sie passt den Ausschnitt an alle Standorte an. Neuere Tablets zeigen weiterhin die normale Karte. Die Kartenbilder kommen standardmäßig von Esri (World Street Map); eine andere Quelle stellt ihr mit `FP_MAP_STREET_TILES` ein.
- **Rechte:** Was ein Infoscreen sehen darf, ergibt sich automatisch aus seinen Kacheln. Ändern darf er nur Aufgaben abhaken und Einkäufe ergänzen oder abhaken, und das nur, wenn ihr es erlaubt.
- **Kinder-App:** Auch im Kinder-Modus erscheint auf der Startseite die Karte „Neue Version verfügbar“, sobald der Server eine neue App hat.

**Infoscreen: Raster, Farbe der Uhr, helle Schrift, Eltern auf der Karte (0.8.9)**

- **Kacheln rasten ein:** Alle Kacheln liegen jetzt genau auf Spalten und Zeilen; die Kanten sind bündig. Kleine Kacheln füllen freie Plätze neben einer größeren auf, z. B. drei kleine Kacheln übereinander rechts neben einer Karte, die 2 Spalten breit und 3 Zeilen hoch ist. Kacheln mit automatischer Höhe bekommen so viele Zeilen, wie ihr Inhalt braucht. Die verkleinerte Ansicht unter *Mehr → Infoscreens → Name* zeigt die Anordnung genauso; ausgeblendete Kacheln stehen darunter.
- **Farbe von Uhr und Datum:** Kachel *Uhr* antippen → *Eigene Farbe für Uhr und Datum*. Ohne eigene Farbe passt sich die Schrift dem Design an (hell auf dunklem Grund). Uhr, Datum und Überschrift haben einen leichten Schatten, damit sie auch auf einem Foto lesbar bleiben.
- **Wetter-Hintergrund mit heller Schrift:** Ist als Hintergrund *Wetter* gewählt (in der App oder am Infoscreen), ist die Schrift überall hell und die Kacheln sind dunkel. Ein heller Himmel wird dafür abgedunkelt.
- **Eltern auf der Infoscreen-Karte:** Neuer Schalter *Standort teilen → Auf Infoscreens zeigen* (für Eltern, standardmäßig an). Bisher zeigten Infoscreens Eltern nur, wenn „Kinder dürfen meinen Standort sehen“ an war. Kinder sehen den Standort der Eltern weiterhin nur mit diesem Schalter.

**Kalender-Import, Sicherung, Zonen, Wetter-Seite und Design „Wetter-Blau“ (0.8.8)**

- **Kalender-Import für alle Eltern:** Importierte Termine gehören jetzt automatisch allen Elternteilen (lesen und schreiben), nicht nur der Person, die importiert. Wer später als Elternteil dazukommt, sieht sie ebenfalls. Bereits importierte Termine bekommen die Eltern beim nächsten Import.
- **Importierten Kalender löschen:** *Mehr → Kalender importieren → Importierten Kalender löschen*. Entfernt alle aus Handy-Kalendern importierten Termine (als Elternteil die aller Eltern), danach lässt sich alles neu importieren. Selbst angelegte Termine bleiben.
- **Vollständige Sicherung:** *Mehr → Sicherung*. **Exportieren** speichert alles, was in der App eingetragen ist (Kalender, Aufgaben, Einkauf, Essensplan, Pinnwand, Periodenkalender, Haushaltsbuch, Einstellungen …) mit Profilbildern als eine JSON-Datei; auf Wunsch auch alle Fotos und Dokumente. **Importieren** spielt so eine Datei wieder ein; mit „Vorhandene Einträge überschreiben“ ersetzt sie neuere Stände. Die Datei enthält private Daten unverschlüsselt: sicher aufbewahren und nicht weitergeben.
- **„Wer ist wo“ über Zonen:** Ist eine Person (Elternteil oder Kind) gerade in einer angelegten Zone, z. B. „Zuhause“ oder „Schule“, steht dort automatisch „📍 ist zu Hause“ bzw. „📍 ist in der Schule“, sofern niemand einen Status von Hand gesetzt hat. Ein gesetzter Status hat immer Vorrang. Der Standort darf höchstens 6 Stunden alt sein.
- **Kurze Rückmeldung:** Nach Aktionen wie Status setzen, Speichern, Abhaken oder Löschen erscheint unten kurz ein Hinweis, z. B. „Status gesetzt: Bin unterwegs“.
- **Wetter-Seite:** Startseite → Wetter-Kachel antippen oder *Mehr → Wetter*. Zeigt die nächsten 48 Stunden mit Regenwahrscheinlichkeit und Temperaturkurve, morgen im Vergleich zu heute, gestern bis 16 Tage, **Regenradar** (Animation der letzten 2 Stunden), Luftqualität und Pollen, UV-Index, Feuchtigkeit, Wind, Taupunkt, Luftdruck, Sichtweite, Sonnenauf- und -untergang und Mondphase. Oben lassen sich die Urlaubsorte umschalten.
- **Design „Wetter-Blau“:** *Mehr → Design → Erscheinungsbild → Wetter-Blau*. Die ganze App bekommt den nachtblauen Verlauf der Wetter-Seite, durchscheinende dunkle Kacheln und weiße Schrift. Auch für Infoscreens wählbar.
- **Rechte geändert:** Bekommt ein Gerät oder eine Person neue Bereiche freigegeben, lädt die App danach einmal alle Daten neu, damit auch ältere Einträge (z. B. ein früher angelegter Stundenplan) erscheinen.

**Infoscreen als eigenes Gerät mit Kioskmodus (0.8.6)**

- Ein Infoscreen ist jetzt ein **eigenes Gerät**, kein Elternteil, Kind oder Gast. Er taucht nicht in Mitgliederlisten, Chats, Spielen, Ranglisten oder auf der Karte auf, darf nichts ändern, teilt keinen Standort und bekommt keine Benachrichtigungen.
- **Einrichten:** *Mehr → Infoscreens → Infoscreen hinzufügen*, Namen eingeben (z. B. „Flur“). Auf dem Tablet den Familyplaner installieren, „Mit Einladung beitreten“ wählen, Serveradresse eingeben und den QR-Code scannen. Einen Namen muss dort niemand eintippen, eine Beitrittsbestätigung ist nicht nötig.
- **Alles stellen die Eltern ein:** Antippen eines Infoscreens öffnet seine Einstellungen. Karten und Reihenfolge, Höchstzahl der Einträge, Überschrift, Uhr mit Sekunden, Hell/Dunkel/Nachts dunkel, Akzentfarbe, Ecken, Schriftgröße, Kartenbreite, Deckkraft und Farbe der Karten, Hintergrund (Farbe, Verlauf, eigenes Foto, Wetterhimmel mit oder ohne Bewegung), Abdeckung, Tage der Wettervorhersage und Nachtruhe mit Abdunkeln. Mit **Vorschau** siehst du das Ergebnis vorher auf deinem Handy. Das Tablet übernimmt die Änderungen spätestens nach 2 Minuten.
- **Kioskmodus:** Das Tablet zeigt nur den Infoscreen, ohne Menüs und Einstellungen, blendet Status- und Navigationsleiste aus und lässt den Bildschirm an. Beim ersten Start fragt Android „App anheften?“: mit „OK“ bestätigen. Beim Drücken der Home-Taste einmal „Familyplaner“ und „Immer“ wählen, dann startet das Tablet auch nach einem Neustart direkt im Infoscreen.
- **Ganz gesperrt (empfohlen für die Wand):** Das Tablet einmalig als verwaltetes Gerät einrichten. Das geht nur auf einem frisch zurückgesetzten Tablet **ohne Google-Konto**: Familyplaner installieren, USB-Debugging einschalten und am PC ausführen:
  `adb shell dpm set-device-owner de.reuschlerit.familyplaner.debug/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver`
  Danach lässt sich der Infoscreen nur noch über „Entsperren“ verlassen (ab 0.19.10), es gibt keinen Sperrbildschirm, am Ladegerät bleibt der Bildschirm an, und App-Updates installieren sich von selbst.
- **Beenden:** Unter *Mehr → Infoscreens* den Infoscreen entfernen. Sobald sich das Tablet meldet, hebt es den Kioskmodus auf und gibt auch die Geräteverwaltung ab; danach ist es wieder ein normales Tablet.
- Ein Infoscreen aus 0.8.5 (Gast mit Schalter „Als Infoscreen anzeigen“) wird nicht übernommen: Gast entfernen und den Infoscreen neu hinzufügen.
- **Erst alle Handys auf 0.8.6 aktualisieren**, dann Infoscreens hinzufügen. Ältere Apps bekommen Infoscreens vom Server nicht angezeigt.


**Dauerhaft angemeldet, Infoscreen, Updates über den Server (0.8.5)**

- **Keine tägliche Neuanmeldung mehr.** Bisher konnte ein kurzer Netzabbruch beim Erneuern der Anmeldung dazu führen, dass die App am nächsten Morgen abgemeldet war. Davon waren auch die Handys der Familienmitglieder betroffen; deshalb standen alle auf „zuhause“ und haben Status und Standort nicht mehr aktualisiert. Ab 0.8.5 meldet die App nur noch ab, wenn der Server das Gerät wirklich gesperrt hat. **Wer abgemeldet wurde, muss sich nach dem Update einmal neu anmelden** (Einladung oder E-Mail-Anmeldung).
- **Zweites Gerät für dasselbe Konto:** *Mehr → Angemeldete Geräte → Weiteres Gerät für mich* zeigt einen Code und einen QR-Code (30 Minuten gültig). Auf dem neuen Gerät „Mit Einladung beitreten“ wählen, den Code eingeben, **Namen leer lassen**. Beide Geräte sind dann dasselbe Mitglied. Mit **Für …** geht das auch für ein anderes Familienmitglied, z. B. ein zweites Tablet des Kindes.
- **Infoscreen für ein Tablet an der Wand** (ab 0.8.6 als eigenes Gerät, siehe oben).
- **App-Update über den eigenen Server:** `sudo familyplaner-update` stellt die App, die im Repository unter `deploy/apk` liegt, automatisch bereit, sobald sie neuer ist als die bisherige. Von Hand geht es mit `sudo familyplaner-apk /pfad/Familyplaner.apk 0.8.5 13 "Was ist neu"`. Die Handys melden dann „Neue Familyplaner-Version“ und zeigen auf „Heute“ und unter „Mehr“ den Knopf **Herunterladen und installieren**. Beim ersten Mal fragt Android, ob der Familyplaner Apps installieren darf. Die APK muss mit demselben Schlüssel signiert sein wie die installierte App.
- **Mehr:** Die Einträge ab „Werkzeuge“ liegen nicht mehr übereinander.
- **Dunkle Hintergrundfarbe:** Ist als Hintergrund eine dunkle Farbe oder ein dunkler Verlauf eingestellt, schaltet die App automatisch auf helle Schrift und dunkle Kacheln.
- **Strichmännchen:** Lange Wörter brechen in eine neue Zeile um, und beim Ausdenken eines eigenen Worts ist das Wort lesbar statt als Punkte.
- **Chat:** Springt bei neuen Nachrichten nach unten, wenn man schon unten war oder selbst geschrieben hat.

**Anrufe trotz „Bitte nicht stören“ (0.8.4)**

- Ist auf einem Handy **„Bitte nicht stören“** an, bleiben App-Anrufe stumm, und der Anrufbildschirm geht nicht auf.
- „Heute“ zeigt dann die rote Karte **„Bitte nicht stören“ ist an**. Der Knopf **Ausnahme erlauben** öffnet die Einstellung „Eingehende App-Anrufe“; dort **„Bitte nicht stören ignorieren“** einschalten.
- Mit dieser Ausnahme klingelt der Familyplaner bei „Bitte nicht stören“ über die Wecker-Lautstärke. Die Wecker-Lautstärke darf also nicht auf null stehen.


**Warnung, wenn ntfy fehlt (0.8.3)**

- Ohne die App **ntfy** weckt nichts den Familyplaner: Anrufe klingeln dann nur, wenn die App gerade offen ist, und Meldungen kommen verspätet.
- Fehlt ntfy auf einem Handy, zeigt „Heute“ dort oben eine rote Karte **„Anrufe kommen nicht an“** mit dem Knopf **ntfy installieren**. Nach der Installation ntfy einmal öffnen und zum Familyplaner zurückkehren; die App meldet sich dann selbst an und die Karte verschwindet.
- Eltern sehen unter *Mehr → Familienmitglieder* bei jedem Mitglied ohne Push den Hinweis **„⚠ Kein Push (ntfy fehlt)“**.


**Anrufe: Absturz behoben, Kind über mobile Daten (0.8.2)**

- Die App stürzte beim Beenden oder Scheitern eines Anrufs ab. Behoben: Die Verbindung wird jetzt geordnet auf einem einzigen Ablauf geschlossen.
- Klappt ein Anruf nicht, sagt die App jetzt genauer, woran es liegt: Anrufdienst (TURN) nicht eingerichtet, nicht erreichbar oder unbekannt.
- **Kind über mobile Daten, Eltern im WLAN:** Steht der TURN-Dienst bei euch zu Hause, muss das WLAN-Netz der Handys einmal freigegeben werden (`FP_TURN_HOME_NET`), sonst bleibt der Anruf bei „Verbinden …“. Siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md), Abschnitt *Eigenes WLAN freigeben*.


**Startseite „Heute“ für Kinder einrichten (0.8.1)**

- Eltern legen fest, was ein Kind (oder ein Gast) auf „Heute“ sieht: *Mehr → Familienmitglieder → Schild-Symbol (Rechte) beim Kind → **Startseite „Heute“ einrichten***.
- **Oben auf der Seite:** Status-Leiste, Level-Karte und Wetter einzeln ein- oder ausschalten.
- **Kacheln:** jede Kachel ein- oder ausschalten und mit den Pfeilen ▲ ▼ in die gewünschte Reihenfolge bringen. Zur Auswahl stehen nur Bereiche, die unter *Rechte* freigegeben sind. Bei einer Vorgabe werden die Kacheln nicht nach Thema gruppiert, sondern genau in dieser Reihenfolge gezeigt.
- **Kinder-Modus:** die großen Karten (Level, Stickeralbum, Essen, Countdowns, Aufgaben, Wer holt mich ab?, Wo ist …?, Schule heute, Chat/Wünsche/Geld, Einkaufsliste, Anrufen) ein- oder ausschalten und anordnen. Der **SOS-Knopf bleibt immer** sichtbar.
- **„Nur Eltern dürfen ändern“** (Standard): Beim Kind verschwindet der Knopf „Kacheln anpassen“. Ausgeschaltet darf das Kind die Kacheln selbst anordnen; bis es das tut, gilt die Vorgabe.
- **Speichern** oben rechts oder unten. Das Handy des Kindes übernimmt die Vorgabe beim nächsten Abgleich (spätestens beim Öffnen der App). **Zurücksetzen** entfernt die Vorgabe.
- Nur Eltern können eine Vorgabe speichern; der Server lehnt es vom Kinder-Handy ab.

**Anrufe Eltern → Kind verbessert (0.8.1)**

- Problem: Beim Kind blieb ein angenommener Anruf auf „Verbinden …“ hängen und brach ab, zwischen Eltern-Handys klappte es.
- Ursache: Die App wartete nur 5 Sekunden darauf, ihre Verbindungswege zu sammeln. Langsamere Handys (z. B. Moto e13) haben den Umweg über den Anrufdienst (TURN) bis dahin oft noch nicht. Ohne diesen Weg kommt keine Verbindung zustande, wenn sich die Handys nicht direkt erreichen.
- Jetzt wartet die App bis zu 15 Sekunden und geht sofort weiter, sobald der TURN-Weg gefunden ist. Dadurch kann das Annehmen ein paar Sekunden länger dauern.
- **Beide Handys** (Eltern und Kind) müssen auf 0.8.1 sein.


**Zwei neue Spiele für zwei** (*Mehr → Familienspiele*)

- **Tic-Tac-Toe:** 3 × 3 Felder, abwechselnd ✕ und ◯. Wer zuerst drei in einer Reihe hat (waagrecht, senkrecht, schräg), gewinnt die Runde.
- **Vier in einer Reihe:** 7 Spalten, 6 Reihen. Spalte antippen, der Stein fällt nach unten. Wer zuerst vier in einer Reihe hat, gewinnt die Runde.
- Beim Start wählt man den Gegner: ein Familienmitglied (jede Person spielt auf dem eigenen Handy, wer dran ist, bekommt eine Benachrichtigung) oder den **Computer** 🤖.
- Gegen den Computer bestimmt die **Schwierigkeit**, wie gut er spielt: *Leicht* (locker, gut zum Üben), *Mittel* (gewinnt, wenn er kann, und wehrt ab), *Schwer* (rechnet voraus, bei Tic-Tac-Toe unschlagbar).
- 1 bis 9 Runden. Jede Runde beginnt die andere Person. Wer die nächste Runde beginnt, tippt auf **„Runde … starten“**.
- Der Server prüft jeden Zug. Mogeln (zwei Steine, falsches Feld, falscher Punktestand) wird abgelehnt.

**Anrufe als eigene Kachel**

- Neue Kachel **Anrufe** (Bereich *Familie*): Liste der Familienmitglieder, grünen Hörer antippen, schon klingelt es beim anderen Handy (App-Anruf über WLAN oder mobile Daten, siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md)). Der Hörer oben im Chat funktioniert weiterhin.
- **Eltern** dürfen immer anrufen.
- **Kinder und Gäste** brauchen eine Freigabe: *Mehr → Familienmitglieder → Name → Rechte*, Zeile **„Anrufe“** auf *Lesen* oder *Schreiben* stellen und speichern. Ohne Freigabe zeigt die Kachel „Anrufen ist für dich noch nicht freigegeben“, und der Server lehnt den Anruf ab.
- Eltern können Kinder auch ohne Freigabe anrufen; das Kind kann den Anruf annehmen.
- Achtung: Vor 0.8.0 konnten Kinder aus dem Chat ohne Freigabe anrufen. Nach dem Update geht das erst nach der Freigabe. Eine Vorlage (*unter 10*, *ab 10*, *Teenager*) schaltet Anrufe aus; danach die Freigabe bei Bedarf wieder setzen.

**Suche unter „Mehr“**

- Oben unter *Mehr* (und über die Lupe auf der Startseite) steht das Suchfeld. Einfach ein Wort eingeben, zum Beispiel *Periode*, *Spiele*, *Anruf*, *Taschengeld*, *Ruhezeit* oder *Vier gewinnt*.
- Gefunden werden alle Bereiche, die einzelnen Spiele und die Einstellungen (Benachrichtigungen, Design, Standort, Mitglieder …). Antippen öffnet den Bereich.
- Die Suche kennt auch andere Wörter für dasselbe (z. B. *Zyklus* oder *Menstruation* → Periodenkalender, *telefonieren* → Anrufe). Sie zeigt nur, was die Person auch öffnen darf.

**Mitglied endgültig löschen (Server)**

- *Entfernen* setzt ein Mitglied nur auf „entfernt“, die Daten bleiben auf dem Server (ab 0.13.1 lassen sie sich neu zuweisen, siehe oben). Der Verwaltungsbefehl **`remove-member … --daten-loeschen`** löscht das Mitglied wirklich (bis 0.13.0 ohne den Zusatz).
- Ohne Docker auf dem Server:
  ```
  sudo familyplaner-admin members
  sudo familyplaner-admin remove-member <mitglieds-id> --daten-loeschen
  ```
  Mit Docker: `sudo docker compose exec -it server familyplaner-admin remove-member <mitglieds-id> --daten-loeschen`.
- Der Befehl zeigt den Namen und fragt nach. Erst nach Eingabe von **`ja`** wird gelöscht (für Skripte: `--ja` anhängen). Groß- und Kleinschreibung des Befehls ist egal.
- **Gelöscht werden:** die Mitglieds-ID mit Name, E-Mail und Passwort, alle Geräte, Rechte, Standorte und Standortverlauf, Zonen-Ereignisse, Benachrichtigungen und deren Einstellungen sowie alle Datensätze, die der Person gehören oder ihr zugeordnet sind (z. B. XP, Periodenkalender, Taschengeldkonto, Wünsche, Notfall-Infos, eigene Termine).
- **Erhalten bleiben:** Chats und Chatnachrichten (sie erscheinen als „Ehemaliges Mitglied“) sowie Medien (Fotos, Videos, Dateien, Alben). Aufgaben, Termine und Spiele, die anderen gehören, bleiben ebenfalls; dort steht dann kein Name mehr.
- Die Person ist sofort abgemeldet. Das eigentliche Löschen erledigt der laufende Server innerhalb einer Minute; die Handys entfernen die Daten beim nächsten Abgleich. Läuft der Server gerade nicht, löscht er beim nächsten Start.
- Der letzte Elternteil einer Familie lässt sich nicht löschen.
- **Nicht rückgängig zu machen.** Vorher ggf. eine Sicherung anlegen (1.5).

**Level & Sticker** (Kachel *Level & Sticker*; Kinder sehen ihre Level-Karte direkt auf der Startseite)

- Für erledigte **Aufgaben** und **Spiele** gibt es Erfahrungspunkte (**XP**):
  - Aufgabe erledigt: 10 XP plus 5 XP je ⭐ der Aufgabe. Wird die Aufgabe wieder geöffnet, verschwinden die XP.
  - Spiel gewonnen: 30 XP (Mittel +5, Schwer +10). Mitgespielt: 10 XP. Geteilter erster Platz: 20 XP.
  - Gegen den Computer: Sieg 10 / 15 / 25 XP (Leicht / Mittel / Schwer), unentschieden 5 XP, verloren 3 XP.
  - Sudoku allein gelöst: 10 / 15 / 25 XP (Leicht / Mittel / Schwer), nicht gelöst 3 XP (ab 0.19.6).
  - Zahlenschieber: ab 200 Punkten 1 XP, dazu 1 XP je 1.000 Punkte, höchstens 20 (ab 0.31.0).
  - Schiebepuzzle gelöst: 3 / 8 / 15 XP (3 × 3 / 4 × 4 / 5 × 5, ab 0.31.0).
  - Familieninsel (bis 0.16.2): Jedes neue Zeitalter brachte allen Mitspielern 25 XP. Die Insel gibt es ab 0.16.3 nicht mehr.
  - Aus Spielen gibt es höchstens 200 XP pro Tag. Ein Spiel zählt nur, wenn alle mindestens einmal gezogen haben.
- Die XP vergibt nur der Server; am Handy lassen sie sich nicht verändern. Aufgaben, die schon vor dem Update erledigt waren, werden beim ersten Start des neuen Servers einmalig gutgeschrieben.
- **Level 1 bis 100.** Level 1 braucht 50 XP, jedes weitere 10 XP mehr (Level 2: 60 XP … Level 100: 1040 XP). Die Level-Karte zeigt Level, XP und „Noch … XP bis Level …“. Beim Aufstieg kommt eine Benachrichtigung.
- **Familien-Rangliste:** sortiert nach XP *Gesamt*, *Diese Woche* oder nach *Siegen*. Antippen zeigt Level und zuletzt bekommene XP einer Person. Eine kleine Rangliste steht auch oben bei den Familienspielen.
- **Stickeralbum** (*Level & Sticker → Mein Stickeralbum*, im Kinder-Modus großer Knopf auf der Startseite):
  - Je Level eine Albumseite mit **10 Stickern**, insgesamt 100 Seiten und **1000 Sticker**. Während man ein Level sammelt, kommt etwa alle 10 % ein Sticker dazu; mit dem Aufstieg ist die Seite voll.
  - 20 Themen (Bauernhof, Wald, Meer, Weltall, Dinos, Dschungel, Süßes, Obst & Gemüse, Sport, Musik, Fahrzeuge, Wetter, Märchen, Krabbeltiere, Eis & Schnee, Haustiere, Abenteuer, Spielzeug, Blumen, Feste) in fünf Ausgaben: *Klassik* (Level 1–20), *Silber* (21–40), *Gold* (41–60), *Regenbogen* (61–80) und *Diamant* (81–100).
  - Neue Sticker werden beim Öffnen des Albums gefeiert: Sie springen nacheinander herein, dann **„Ins Album kleben“**.
  - Mit den Namen oben lassen sich auch die Alben der anderen ansehen.

### 4.4 Neu in Version 0.7.0

**Hintergrund der App** (*Mehr → Design → Hintergrund*)

- **Standard:** wie bisher.
- **Farbe** oder **Verlauf:** aus 24 Farben wählen (beim Verlauf eine Farbe oben, eine unten).
- **Bild:** ein eigenes Foto aus der Galerie. Die App speichert eine verkleinerte Kopie nur auf diesem Handy; das Original bleibt unverändert.
- **Wetter:** Der ganze Hintergrund zeigt das aktuelle Wetter am Wohnort, mit Tageszeit, Sonne, Mond, Sternen, Wolken, Regen, Schnee, Nebel oder Gewitter. Sonnenauf- und -untergang richten sich nach der Jahreszeit.
- **Abdeckung:** Bei Bild und Wetter legt ein Schieberegler fest, wie stark der Hintergrund abgedeckt wird, damit Text gut lesbar bleibt. Ist der Himmel dunkel (Nacht, Regen) und das Design hell, deckt die App automatisch etwas mehr ab.
- Die Einstellung gilt nur für dieses Handy.

**Wetter auf der Startseite** (*Mehr → Design → Wetter auf der Startseite*)

- **Anzeige:** *Als Kachel* (wie bisher), *Ohne Kachel, bei der Begrüßung* (klein unter „Guten Tag …!“ mit Temperatur, Wetter, Min/Max, Regenrisiko und Kleidungstipp) oder *Aus*.
- **Stil:** *Standard-Design* (gezeichnet) oder *Realistische Ansicht* (Himmel mit Licht und Schatten, Landschaft, Dämmerung).
- **Zeitraum:** *Nur heute*, *3 Tage* (Heute, Morgen, Übermorgen) oder *Wochenvorschau* (7 Tage).
- **Wetter animieren:** an oder aus (aus spart Akku). Die Vorschau darunter zeigt alle Wetterlagen zum Antippen.

**Periodenkalender: Tag antippen**

- Im Reiter **Kalender** öffnet ein Tipp auf einen Tag ein Auswahlfenster:
  - **Beginn der Periode:** die Periode hat an diesem Tag begonnen (für zukünftige Tage erst am Tag selbst möglich). Ist der Tag schon ein Periodentag, steht hier **Periode endet an diesem Tag**.
  - **Notiz hinzufügen** bzw. **Notiz bearbeiten**.
  - **Periode bearbeiten:** Beginn um Tage verschieben, Dauer ändern oder die Periode löschen (mit Rückfrage).
  - **Tagebuch:** alle Angaben des Tages wie bisher.

**Familienspiele** (*Mehr → Familienspiele*)

- Alle ausgewählten Mitglieder spielen **abwechselnd**. Wer an der Reihe ist, bekommt eine Benachrichtigung „Du bist am Zug“ und sieht in der Liste das Zeichen **Dran**. Am Ende gibt es eine Benachrichtigung für alle Mitspieler.
- Beim Start wählt man die Mitspieler (die Reihenfolge ergibt sich aus dem Antippen), die **Schwierigkeit** (*Leicht*, *Mittel*, *Schwer*) und bei Quiz und Strichmännchen die Anzahl der Runden.
- **Familien-Quiz:** Wer eine Runde beginnt, wählt eine von drei Kategorien (Tiere, Natur & Weltall, Erde & Länder, Essen & Trinken, Sport & Spiel, Wissen & Technik, Sprache & Märchen, Rechnen). Alle beantworten dieselben 3 Fragen mit Zeitlimit (25, 20 oder 15 Sekunden). Richtige Antworten bringen 10, 15 oder 20 Punkte, schnelle Antworten bis zu 5 Bonuspunkte.
- **Strichmännchen:** Ein Wort raten, pro Zug einen Buchstaben oder das ganze Wort. Jeder Fehler malt ein Stück vom Strichmännchen (ohne Galgen). Erraten: das Männchen springt vor Freude. Nicht erraten: eine Regenwolke zieht auf. Das Wort kommt aus der Wortliste der App oder jemand **denkt sich selbst eins aus** (rät dann nicht mit und bekommt 15 Punkte, wenn es niemand errät). Leicht: 10 Fehlversuche, Mittel: 8, Schwer: 6.
- **Familieninsel** (bis 0.16.2, ab 0.16.3 entfernt – stattdessen Mühle und Dame, siehe 4.3): Ihr wart zusammen auf einer Insel gestrandet und habt sie gemeinsam aufgebaut.
  - Wer dran ist, hat 4 (Leicht) bzw. 3 Aktionen: **sammeln** (Holz, Stein, Fasern, Beeren, Lehm, mit Angel auch Fisch), **bauen**, **basteln** (Seile, Werkzeuge, Bretter, Ziegel, Mehl, Brot), **säen und ernten**, **Tiere füttern** (bekommen Nachwuchs), am Marktplatz **tauschen**.
  - Fünf Zeitalter: Gestrandet → Lager → Dorf → Bauernhof → Inselstadt. Was für das nächste Zeitalter fehlt, steht oben in der Karte.
  - Wenn alle einmal dran waren, liefern Tiere und Gebäude Waren (Eier, Wolle, Milch, Honig, Fisch …) und manchmal passiert etwas Schönes, z. B. Delfine bringen Fisch. Auf *Schwer* kann ein Sturm etwas Holz wegwehen.
  - Punkte zeigen, wer wie viel beigetragen hat, und die Summe der ganzen Familie.
- **Sudoku** (ab 0.17.0): alle lösen gleichzeitig dasselbe Rätsel; **Wahrheit oder Pflicht** (ab 0.17.0): reihum Fragen beantworten oder Aufgaben erfüllen (siehe 4.3).
- **Zahlen-Rommé** (ab 0.16.6, siehe 4.3): 2–4 Personen, auch mit dem Computer; Zahlensteine zu Folgen und Gruppen auslegen, wer zuerst alle los ist, gewinnt die Runde.
- Wer ein Spiel gestartet hat und Eltern können über **⋮** jemanden **überspringen**, das Spiel **beenden** oder **löschen**. Alle beendeten Spiele auf einmal: **Alle löschen** neben *Beendet* (ab 0.16.6).
- Kinder dürfen standardmäßig mitspielen. Eltern können das unter *Mehr → Familienmitglieder* → Schild-Symbol → **Familienspiele** ändern.

### 4.5 Neu in Version 0.6.0

**Anrufe: Anrufbildschirm, Klingelton und Vibration**

- Ein App-Anruf öffnet jetzt einen **Anrufbildschirm** mit großem Bild, Name und den Knöpfen **Ablehnen** und **Annehmen**, auch bei gesperrtem Handy.
- Das Handy **klingelt mit dem eingestellten Klingelton und vibriert**, bis angenommen, abgelehnt oder aufgelegt wird (höchstens etwa 50 Sekunden). Die Lautstärketaste schaltet das Klingeln stumm.
- Wie bei einem normalen Anruf gilt: Steht das Handy auf **lautlos**, klingelt es nicht. Bei **Vibration** vibriert es nur.
- Damit der Bildschirm immer erscheint, braucht die App zwei Erlaubnisse. Der Stand steht unter **Mehr → Benachrichtigungen → Selbsttest**:
  - **„Anrufbildschirm bei gesperrtem Handy“** (Android 14 und neuer: *Vollbild-Benachrichtigungen*). Antippen öffnet die Einstellung.
  - **„Anrufbildschirm bei entsperrtem Handy“** (*Über anderen Apps einblenden*). Ohne diese Erlaubnis zeigt Android bei entsperrtem Handy nur ein Banner oben mit Annehmen/Ablehnen. Das ist eine Vorgabe von Android.
- Auch hier gilt: ntfy und Akku-Optimierung wie in 2.2 und 2.3 einrichten, sonst kommt der Anruf zu spät an.

**SOS-Widget**

- Neues Widget **„Familyplaner: SOS“** (1 × 1, vergrößerbar): ein roter SOS-Knopf auf dem Startbildschirm. Hinzufügen wie in 4.7 beschrieben.
- Antippen öffnet sofort den Notfall-Bildschirm mit dem **gleichen SOS-Knopf** wie in der App: kurz drücken benachrichtigt die Eltern, 1 Sekunde halten startet zusätzlich den lauten Alarm und das Anruffenster.
- Das Widget sendet absichtlich nicht schon beim ersten Antippen. So löst es in der Hosentasche keinen Fehlalarm aus.

**Periodenkalender** (*Mehr → Periodenkalender*)

- **Heute:** Tage bis zur nächsten Periode, Zyklustag, fruchtbare Tage und Eisprung, die Wahrscheinlichkeit schwanger zu werden, Knopf **„Periode hat begonnen“** bzw. **„Periode endet heute“**.
- **Kalender:** Monatsansicht mit Periode (rot), erwarteter Periode (hellrot), fruchtbaren Tagen (gelb, 🌱) und Eisprung (orange). Tag antippen → Schalter **Periodentag** oder **Bearbeiten**.
- **Tagebuch** pro Tag: Blutung, Symptome, Stimmung, Temperatur, Gewicht, Ausfluss, Intimität (mit/ohne Schutz), Eisprung- und Schwangerschaftstest, Pille, Wasser, Schlaf und Notiz.
- **Analyse:** mittlere Zyklus- und Periodenlänge, kürzester und längster Zyklus, alle Zyklen als Punktleiste, Temperaturkurve, häufigste Symptome.
- **Vorhersage:** Durchschnitt der letzten 6 Zyklen. Eisprung 14 Tage vor der nächsten Periode, fruchtbar 5 Tage davor bis 1 Tag danach. Die Werte lassen sich in den Einstellungen auch fest vorgeben.
- **Erinnerungen** (Zahnrad oben rechts): vor der Periode, zu Beginn der fruchtbaren Tage, tägliche Pille. Standardmäßig **diskret** („Erinnerung aus deinem Kalender“), ohne Hinweis auf den Inhalt.
- **Import** (Zahnrad → *Daten → Importieren*):
  - Sicherung der App **„Periodenkalender“** (Datei `.pc`, in der App unter *Sichern & Wiederherstellen* erstellen und z. B. per WhatsApp oder in den Download-Ordner schicken). Perioden, Notizen und Temperatur werden übernommen, Schwangerschafts-Einträge übersprungen.
  - **CSV- oder Textdateien** mit Datumsangaben (z. B. Export aus Clue, Flo oder einer Tabelle), **Kalenderdateien (.ics)** und **JSON**.
  - Vor dem Übernehmen zeigt eine Vorschau, was gefunden wurde. Bereits vorhandene Perioden werden nicht doppelt angelegt.
- **Export** als CSV-Datei und **Alles löschen**.
- **Datenschutz:**
  - Die Einträge sieht **nur die Person selbst**, auch Eltern nicht. Der Server speichert sie verschlüsselt.
  - Optional **Partner-Freigabe**: ausgewählte Mitglieder sehen Vorhersage und Kalender, auf Wunsch auch das Tagebuch. Die Freigabe kann jederzeit zurückgenommen werden; die Daten verschwinden dann von deren Handys.
  - Optional **Sperre** mit Fingerabdruck oder Handy-PIN. Mit Sperre sind in diesem Bereich auch Screenshots und die Vorschau im App-Wechsler gesperrt.
- **Wer bekommt den Bereich?** Jugendliche (Vorlage „Teenager“) haben ihn automatisch. Für andere Kinder schalten Eltern ihn unter *Mehr → Familienmitglieder* → Schild-Symbol → **Periodenkalender** frei (siehe 3.4). Eltern haben ihn immer.
- Die Vorhersage ist eine Schätzung und **kein Verhütungsmittel**.

### 4.6 Neu in Version 0.5.0

**Haushaltsbuch** (nur Eltern, *Mehr → Haushaltsbuch*)

- **+** legt eine Buchung an: Betrag, Ausgabe oder Einnahme, Kategorie, Datum und optional ein Foto vom Kassenbon.
- Im Reiter **Daueraufträge** stehen zum Beispiel Miete, Strom oder Kindergeld. Sie werden am Fälligkeitstag automatisch gebucht.
- Im Reiter **Budget** legst du Monatsgrenzen fest, gesamt oder pro Kategorie. Bei 90 % kommt ein Hinweis.
- Das Download-Symbol oben exportiert alles als **CSV-Datei** für Excel.
- Screenshots sind in diesem Bereich gesperrt.

**Karten & Codes** (*Mehr → Karten & Codes*)

- Zum Öffnen braucht es **Fingerabdruck oder Handy-PIN**. Das Handy muss also eine Bildschirmsperre haben.
- **Kundenkarte:** „Karte scannen“ liest den Barcode mit der Kamera. An der Kasse die Karte antippen; der Bildschirm wird dann hell.
- **WLAN:** Netzname und Passwort eintragen. Gäste scannen den angezeigten QR-Code mit ihrer Kamera und sind verbunden.
- **Code / Zugang / Notiz:** zum Beispiel Alarmanlage, Fahrradschloss oder Router-Passwort.
- **Wer darf das sehen?** Pro Eintrag: nur ich, ausgewählte Mitglieder oder alle. Nur wer den Eintrag angelegt hat, kann ihn ändern.
- **Tickets & Fahrkarten** haben einen eigenen Bereich (Karte oben in der Liste oder *Mehr → Tickets*), siehe Abschnitt 4.3 „Tickets & Fahrkarten“. Er öffnet sich ohne Fingerabdruck, damit ein Kind das Ticket schnell vorzeigen kann.

**Ferien & Betreuung** (*Mehr → Ferien & Betreuung*)

- Zeigt die kommenden Schulferien und Feiertage.
- Antippen einer Ferienzeit trägt ein, **wer frei hat** oder **wer betreut**, auch Personen außerhalb der App wie „Oma“.
- Bei jeder Ferienzeit steht, ob alle Tage abgedeckt sind. Bis 4 Wochen vorher bekommen die Eltern einen Hinweis auf Lücken.

**Urlaub** (*Mehr → Urlaub*)

- Neue Reise anlegen: Ziel suchen (für das Wetter), Zeitraum und Mitreisende.
- **Packliste:** pro Person, mit Vorschlägen passend zur Jahreszeit. Kinder haken ihre eigene Liste ab.
- **Budget**, **Dokumente** (PDF oder Foto von Buchung und Tickets) und **Infos** mit Wetter am Ziel.

**Medikamente & Arzttermine** (*Mehr → Medikamente & Arzttermine*)

- **Medikament anlegen:** für wen, Dosis, Uhrzeiten und Zeitraum. Zur Uhrzeit kommt eine Erinnerung.
- Im Reiter **Heute** wird abgehakt. Eltern sehen, ob ein Kind sein Medikament genommen hat, und bekommen nach 30 Minuten einen Hinweis, wenn nicht.
- **Termine:** Arzt, Vorsorge, Impfung oder Zahnarzt. Die Erinnerung kommt am Vorabend und 2 Stunden vorher.
- **U-Untersuchungen** werden vorgeschlagen, wenn beim Kind das Geburtsdatum **mit Jahr** im Profil steht. Antippen legt den Termin an.
- Kinder sehen nur ihre eigenen Einträge.

**Galerie** (*Mehr → Galerie*)

- Album anlegen. Optional „Nur für ausgewählte Mitglieder“; Eltern sehen es immer.
- **+** im Album fügt beliebig viele Fotos und **Videos** (je bis 100 MB) hinzu.
- Ein Foto antippen öffnet die Großansicht mit Reaktionen ❤️😂, Kommentaren und Bildunterschrift.
- Aus **Chat und Pinnwand:** Bild groß öffnen, dann **„Ins Album“**.
- GPS-Daten werden aus Fotos entfernt.

**Countdowns** (*Mehr → Countdowns*)

- Ferien, Weihnachten, Reisen und Geburtstage erscheinen automatisch, eigene kommen mit **+** dazu.
- Die nächsten Countdowns erscheinen auf „Heute“. Für Kinder heißt es „Noch 12 × schlafen“.

### 4.7 Widgets für den Startbildschirm

Lange auf den Startbildschirm tippen → **Widgets** → **Familyplaner**. Es gibt sechs Widgets:

- **Heute:** Termine, Essen und Wetter.
- **Einkaufsliste:** direkt abhaken.
- **Stundenplan**
- **Essen heute**
- **Countdowns**
- **SOS:** roter Notfall-Knopf, öffnet direkt den SOS-Bildschirm (siehe 4.5).

### 4.8 Standort teilen

Unter **Mehr → Standort teilen**:

1. Das Teilen einschalten.
2. Die Standort-Berechtigung auf **„Immer erlauben“** stellen, damit es auch im Hintergrund funktioniert.
3. Die Akku-Optimierung ausschalten (siehe 2.3).

Jedes Elternteil legt fest, ob die Kinder den eigenen Standort auf der Karte sehen, und kann ihn zeitweise verbergen: je nachdem, wo das Kind ist, oder in einem festen Rhythmus (siehe 4.3). Der Verlauf wird nach 90 Tagen gelöscht, sofern nichts anderes eingestellt ist.

---

## Teil 5: Hilfe bei Problemen

| Problem | Lösung |
|---|---|
| App findet den Server nicht | Adresse ohne `https://` eingeben, z. B. `familie.meinname.de`. Im Browser `https://<domain>/api/v1/health` testen. Portfreigaben 80/443 und DynDNS prüfen. Bei DS-Lite siehe 1.1. |
| Kein HTTPS-Zertifikat | Port 80 muss von außen erreichbar sein. Protokoll ansehen: `sudo docker compose logs caddy` (ohne Docker: `sudo journalctl -u caddy`). |
| Benachrichtigungen kommen spät | ntfy-App installieren (2.2), Akku-Optimierung für Familyplaner **und** ntfy ausschalten (2.3), dann *Mehr → Benachrichtigungen → Selbsttest*. |
| Standort wird nicht aktualisiert | Berechtigung „Immer erlauben“ prüfen, Akku-Optimierung ausschalten. |
| „Karten & Codes“ lässt sich nicht öffnen | Am Handy eine Bildschirmsperre (PIN, Muster oder Fingerabdruck) einrichten. |
| Ferien fehlen | Bundesland prüfen. Ist die Ferien-Quelle nicht erreichbar, zeigt die App nur die gesetzlichen Feiertage („offline berechnet“). |
| Handy verloren | `familyplaner-admin logout-member <id>` auf dem Server (1.7 bzw. 1.9). Das Gerät verliert sofort den Zugang. |
| Passwort vergessen (Elternteil) | `familyplaner-admin reset-password <e-mail> <neues-passwort>` (1.7). |
| Einladung abgelaufen | Unter *Mehr → Mitglied einladen* eine neue erzeugen. |
| Anruf: nur Banner statt Anrufbildschirm | *Mehr → Benachrichtigungen → Selbsttest*: beide Zeilen „Anrufbildschirm …“ antippen und erlauben (4.5). |
| Anruf: kein Klingelton | Handy steht auf lautlos oder die Klingeltonlautstärke ist 0. Auf „Ton“ stellen. |
| Periodenkalender fehlt | Eltern schalten ihn unter *Mehr → Familienmitglieder* → Schild-Symbol frei. Der Server muss mindestens auf 0.6.0 aktualisiert sein (1.8). |
| Periodenkalender-Import findet nichts | Die Sicherung als `.pc`-Datei erstellen, nicht als Screenshot. Bei CSV muss jede Zeile ein Datum enthalten (z. B. `2026-11-22` oder `22.11.2026`). |
| Familienspiele fehlen | Server auf 0.7.0 aktualisieren (1.8). Bei Kindern prüfen, ob Eltern *Familienspiele* unter *Mehr → Familienmitglieder* → Schild-Symbol ausgeschaltet haben. |
| Spielzug wird zurückgesetzt | Jemand anderes hat in der Zwischenzeit gespielt oder du bist nicht mehr dran. Liste aktualisieren und erneut ziehen. |
| Keine XP oder kein Level sichtbar | Server auf 0.8.0 aktualisieren (1.8). Spiele zählen erst, wenn alle mindestens einmal gezogen haben; aus Spielen gibt es höchstens 200 XP pro Tag. |
| Anruf hängt nach dem Annehmen bei „Verbinden …“ und bricht ab | Beide Handys auf 0.8.2 aktualisieren (4.3). Ist ein Handy nur über mobile Daten verbunden: eigenes WLAN-Netz im TURN-Dienst freigeben (`FP_TURN_HOME_NET`). Klappt es weiterhin nicht: Ist der Anrufdienst (TURN) eingerichtet und erreichbar? Siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md). |
| Kind wird nicht angerufen, solange die App geschlossen ist | Auf dem Kinder-Handy fehlt ntfy (rote Karte auf „Heute“, Hinweis in der Mitgliederliste): ntfy installieren, einmal öffnen, Familyplaner öffnen. Oder „Bitte nicht stören“ ist an: Ausnahme erlauben (4.3). |
| Kind sieht andere Kacheln als eingestellt | Das Kinder-Handy übernimmt die Vorgabe beim Abgleich: App beim Kind schließen und neu öffnen. Ist „Nur Eltern dürfen ändern“ aus, gilt die eigene Anordnung des Kindes. |
| Kind kann nicht anrufen („nicht freigegeben“) | Elternteil: *Mehr → Familienmitglieder → Name → Rechte → Anrufe* auf *Lesen* oder *Schreiben*, speichern. Danach App beim Kind kurz neu öffnen. |
| `remove-member` meldet „Der Server hat den Auftrag noch nicht erledigt“ | Der Server läuft nicht oder ist noch beim Start. Er löscht beim nächsten Start automatisch; mit `familyplaner-admin members` prüfen, ob die Person verschwunden ist. |
| Sticker fehlen nach dem Update | Bereits erledigte Aufgaben schreibt der Server beim ersten Start einmalig gut. App kurz schließen und wieder öffnen, damit sie abgleicht. |
| App muss sich jeden Tag neu anmelden, Familie steht auf „zuhause“ | App und Server auf 0.8.5 aktualisieren (Server: `sudo familyplaner-update`). Abgemeldete Handys einmal neu anmelden. |
| Update-Hinweis erscheint nicht | Auf dem Server prüfen, ob `familyplaner-apk` mit einem **höheren** versionCode aufgerufen wurde. Die App fragt beim Öffnen nach. |
| Update lässt sich nicht installieren („App nicht installiert“) | Die neue APK ist mit einem anderen Schlüssel signiert als die installierte App. Mit demselben Schlüssel bauen. |
| Infoscreen zeigt eine Karte nicht | Unter *Mehr → Infoscreens → Name* prüfen, ob die Karte angehakt ist, und speichern. Das Tablet übernimmt es spätestens nach 2 Minuten. |
| Infoscreen lässt sich am Tablet verlassen | Ohne verwaltetes Gerät kann man das Anheften mit „Zurück“ + „Übersicht“ lange drücken aufheben, ab 0.19.10 auch mit der Home-Taste unten (Bildschirm antippen, dann 5 Sekunden halten). Für einen gesperrten Kiosk das Tablet als verwaltetes Gerät einrichten (4.3). |
| `dpm set-device-owner` meldet einen Fehler | Auf dem Tablet ist noch ein Konto angemeldet oder es wurde schon eingerichtet. Tablet zurücksetzen, ohne Google-Konto einrichten, dann erneut. |
| Infoscreen zeigt keine Karte, nur „Noch keine Standorte geteilt“ | Die Familie teilt noch keinen Standort, oder der Infoscreen ist auf eine Person gestellt, die keinen teilt. |
| Karte auf altem Tablet bleibt grau | Das Tablet erreicht den Kartendienst nicht (Internet/Firewall prüfen). Auf Geräten mit normaler Karte hilft notfalls „Einfache Karte“ in der Kachel „Karte“. |
| Abhaken oder „Etwas fehlt“ fehlt am Infoscreen | In der Kachel „Offene Aufgaben“ bzw. „Einkaufsliste“ das Erlauben einschalten und speichern; das Tablet übernimmt es spätestens nach 2 Minuten. |
| Infoscreen fehlt in der Liste anderer Eltern | Deren App ist älter als 0.8.6. App aktualisieren. |
| Importierte Termine fehlen bei einem Elternteil | Beide Apps auf 0.8.8 aktualisieren und den Import einmal wiederholen (oder *Importierten Kalender löschen* und neu importieren). |
| Elternteil fehlt am Infoscreen auf der Karte oder unter „Wer ist wo“ | Server und Apps auf 0.8.9 aktualisieren. Das Elternteil prüft in seiner App *Standort teilen*: „Standort teilen“ und „Auf Infoscreens zeigen“ müssen an sein. |
| Elternteil fehlt bei Kindern auf der Karte | Kinder sehen Eltern nur, wenn das Elternteil *Standort teilen → Kinder dürfen meinen Standort sehen* einschaltet. |
| Browser-Infoscreen zeigt „Der Code gehört nicht zu einem Infoscreen“ | Es wurde ein Code für ein Handy erzeugt. In *Mehr → Infoscreens* beim Infoscreen das QR-Symbol antippen und diesen Code verwenden. |
| Browser-Infoscreen zeigt wieder die Code-Eingabe | Das Gerät wurde in der App abgemeldet, der Infoscreen entfernt oder die Browserdaten gelöscht. Neuen Code erzeugen. |
| Browser-Infoscreen ohne Karte | Für die Kachel „Karte“ müssen Standorte geteilt werden. Die Karte kommt von OpenFreeMap (einfache Karte: Esri). Blockiert die Firma diesen Dienst, bleibt die Karte grau. |
| Anruf im Browser: „Kein Mikrofon freigegeben“ | Im Browser links neben der Adresse auf das Schloss klicken → Mikrofon *Zulassen*, Seite neu laden. Am Firmen-PC kann die IT das Mikrofon gesperrt haben. |
| Anruf im Browser verbindet nicht | Firmennetze sperren oft direkte Verbindungen. Dann hilft nur ein TURN-Server auf dem Familyplaner-Server (siehe Server-Anleitung, Anrufe). |
| Anruf erscheint erst beim Öffnen der App | App auf 0.8.10 aktualisieren und einmal öffnen. *Mehr → Benachrichtigungen → Selbsttest*: „Dauerverbindung für Anrufe“ an, Akku-Optimierung „Ausgenommen“, beide Anrufbildschirm-Zeilen „Erlaubt“. Bei Samsung den Familyplaner aus „Schlafende Apps“ nehmen. |
| Benachrichtigung „Bereit für Anrufe“ stört | Lange drücken → Kanal „Verbindung für Anrufe“ ausblenden. Nicht die Dauerverbindung ausschalten, sonst kommen Anrufe nur noch mit ntfy an. |
| Kachel am Infoscreen ist viel höher als ihr Inhalt | Automatische Höhe rundet auf ganze Zeilen auf. *Zeilenhöhe* kleiner stellen oder der Kachel eine feste Höhe geben. |
| „Wer ist wo“ zeigt keine Zone | Die Person teilt keinen Standort, der letzte Standort ist älter als 6 Stunden, oder es ist ein Status von Hand gesetzt. |
| Regenradar bleibt leer | Es regnet gerade nirgends im Ausschnitt, oder das Handy erreicht RainViewer nicht. |
| Sicherung lässt sich nicht einspielen | Nur Dateien aus *Mehr → Sicherung* (Familyplaner-Backup) werden angenommen, und nur in derselben Familie. |
| App-Update: „The coroutine scope left the composition“ | Fehler der App bis 0.9.1: Während des Ladens nicht scrollen oder den Bereich wechseln, oder die APK einmal im Browser installieren (4.3). Ab 0.9.2 behoben. |
| App-Update: „Server nicht erreichbar. Änderungen werden später übertragen.“, obwohl der Server erreichbar ist | Fehler der App bis 0.9.0 bei großen Updates. Einmal von Hand installieren (4.3, „Update-Download repariert“). |
| Scanner: „Texterkennung wird eingerichtet“ | Die Play-Dienste laden das Erkennungsmodell. Mit Internet eine Minute warten und nochmal versuchen. |
| Zettel-Scanner erkennt nichts oder falsches Datum | Gerade von oben, hell und ohne Schatten fotografieren, Zettel füllt das Bild. Handschrift wird kaum erkannt. Erkanntes vor dem Speichern prüfen und korrigieren. |
| Kassenbon: falsche Summe | Die App sucht „Summe“, „Gesamt“, „zu zahlen“ o. Ä. Bei zerknitterten oder blassen Bons den Betrag von Hand eintragen. |
| Müllabfuhr: „Kein Kalender gefunden“ / Fehler beim Laden | Den Link im Browser öffnen: Es muss eine Datei mit `BEGIN:VCALENDAR` kommen, keine Webseite. Manche Anbieter erzeugen den Link nur für eine Straße und ein Jahr. Alternativ die ICS-Datei herunterladen und in der App importieren. |
| Müllabfuhr: keine Erinnerung am Vorabend | Bei der Tonne ist 🔕 an, oder es ist weder eine Person noch „reihum“ eingestellt (dann bekommen alle eine allgemeine Erinnerung). Server auf 0.9.0 prüfen. |
| Smart-Home: „Home Assistant ist nicht eingerichtet“ | `HA_URL` und `HA_TOKEN` in `deploy/.env` fehlen, oder der Server wurde danach nicht neu gestartet (4.3). |
| Smart-Home: „nicht erreichbar“ / Token ungültig | Vom Server aus `curl -H "Authorization: Bearer <token>" <HA_URL>/api/` testen. Der Token wurde in Home Assistant gelöscht, oder eine Firewall trennt Server und Home Assistant. |
| Kind kann ein Gerät nicht schalten | Beim Gerät „Kinder dürfen schalten“ an und unter *Rechte* Smart-Home auf *Schreiben*. |
| Abo-Erinnerung kommt nicht | Ist „Schon gekündigt“ an, gibt es keine Erinnerung. Benachrichtigungsart „Abos & Verträge“ unter *Mehr → Benachrichtigungen* prüfen. |
| Neue Bereiche fehlen beim Kind | Eltern geben sie unter *Mehr → Familienmitglieder → Name → Rechte* frei. Familienrat, Zeitkapsel, Kleidergrößen und Müllabfuhr sind für Kinder schon zum Lesen frei. |
| Keine Vibration beim Schalten | Handy nicht auf „Nicht stören“/ohne Vibration stellen; unter Android *Einstellungen → Töne und Vibration* die Vibrationsstärke prüfen. Tablets ohne Vibrationsmotor vibrieren nie. |
| Barcode-Scanner öffnet nicht | Braucht die Google-Play-Dienste; beim ersten Mal wird das Scanner-Modul geladen (Internet nötig). |
| Produkt wird beim Scannen nicht erkannt | Nicht jedes Produkt steht bei Open Food Facts. Namen selbst eintragen – beim nächsten Scan kennt die App es. Ist `FP_PRODUCT_LOOKUP_URL=aus` gesetzt, wird nie nachgeschlagen. |
| Vorrat kommt nicht auf die Einkaufsliste | Beim Artikel *Automatisch auf die Einkaufsliste* an? Mindestbestand prüfen (0 = erst wenn leer). |
| Keine Nachricht beim Laden | Zone mit *Das ist ein Laden* anlegen, Standort teilen, Benachrichtigungsart „Einkaufsliste“ an; es muss etwas für diesen Laden (oder ohne Laden) offen sein. |
| Automatik schaltet nicht | Zone stimmt? Standort der Personen geteilt? Zeitfenster und „nur wenn dunkel“ prüfen; nach einem Lauf 5 Minuten Pause. |
| Fahrplan-Foto erkennt keine Zeiten | Ganzen Aushang gerade und scharf fotografieren (mit Kopfzeile und Stundenspalte); notfalls *Nur diese Spalte* oder Zeiten von Hand eintippen (z. B. „6:05 6:25“). |
| Fahrplan-Foto füllt nur „Montag – Freitag“ | Ab 0.16.5 behoben: *📷 Ganzer Aushang* ordnet Mo–Do, Fr, Sa und So/Feiertag getrennt zu. |
| Bildschirm wird trotz Bewegungsmelder nicht dunkel | Modus *Nur während der Nachtruhe* gilt nur in der Nachtruhe-Zeit; sonst *Den ganzen Tag* wählen. Home Assistant muss erreichbar sein. |
| Server-Zustand: „keine Sicherung gefunden“ | Erst Sicherungen ab Version 0.10.0 werden erkannt: einmal das Sicherungsskript laufen lassen (Serverbefehle.md, Abschnitt 9). |
| Release-App: Update wird nicht installiert | Die Release-App ist eine eigene App. Einmal von Hand installieren, neu verbinden, alte App deinstallieren. |
| Nach jedem App-Update erscheint „Anrufbildschirm ist ausgeschaltet“ | Android setzt „Vollbild-Benachrichtigungen“ bei Updates außerhalb des Play Store zurück. Ab 0.14.1 einmal **„Über anderen Apps einblenden“** erlauben (Knopf im Hinweis), danach kommt der Hinweis nicht mehr. |
| Regeln aus der Eltern-App (App sperren, Bildschirm sperren) wirken am Kindgerät erst nach Minuten | ntfy am Kindgerät prüfen (muss laufen, Akku „Nicht eingeschränkt“). Ab 0.14.4 sperrt der Kinderschutz ntfy nicht mehr. Kontrolle per adb: `adb logcat -s FPGuard` zeigt „Regeln erhalten …“ Sekunden nach der Änderung. |
| Einstellungen stehen auf „Immer erlaubt“, sind am Kindgerät aber gesperrt | Fehler bis 0.14.4 (Einstellungen galten als Launcher). Auf 0.14.5 aktualisieren. |
| Einstellungen (oder andere Apps) bleiben am Kindgerät trotz Freigabe/Eltern-PIN gesperrt, beim Antippen „App nicht verfügbar“ | Fehler bis 0.14.3: Die Liste der angehaltenen Apps wurde nicht gespeichert. Auf 0.14.4 aktualisieren – danach werden sie automatisch freigegeben. |
| Kind kommt über Systemtasten (Home, Übersicht, Benachrichtigungen, Power lang) aus der Bildschirmsperre | Ab 0.14.3 sind diese Tasten bei Kindgeräten mit Geräteeigentümer (Variante 2) während der Sperre ohne Wirkung. Bei Variante 1 lässt Android das nicht zu – für eine sichere Sperre Variante 2 einrichten (Kindergeraete.md, Teil D). |
| Kind entsperrt das Handy nach „Sperren“ einfach wieder | Ab 0.14.1 bleibt der Familyplaner-Sperrbildschirm, bis die Eltern-PIN eingegeben wird. Am Kindgerät müssen die Bedienungshilfe „Familyplaner Kinderschutz“ und „Über anderen Apps einblenden“ an sein (*Kindergeräte → Einrichtung*). |
| Kindgerät installiert das Familyplaner-Update nicht („User restriction prevents installing“) | „Keine Apps installieren“ ist an. Bis 0.14.0 blockierte das auch das eigene Update: einmal ausschalten, Update installieren, wieder einschalten. Ab 0.14.1 klappt das Update von selbst. |
| App stürzt auf dem Kindgerät beim Öffnen ab (Android 13 oder älter) | Behoben in 0.14.1 (Status-Anzeige „Wo ist …?“). App aktualisieren. |
| Keine Benachrichtigung „Neue Familyplaner-Version“ | Kommt erst ab 0.14.0 und nur, wenn die App auf dem Handy älter ist als die auf dem Server. ntfy muss eingerichtet sein (Startseite zeigt sonst „Push fehlt“). Unter *Benachrichtigungen → System* prüfen, ob „Neue App-Version“ an ist. |
| Startseite zeigt nach dem Update nur noch kleine Symbole | Neuer Standard ab 0.14.0. *Kacheln anordnen und Darstellung wählen* → „Alle Kacheln als“ bzw. je Kachel die alte Darstellung (Kachel, Breit, Mit Inhalt) wählen. |
| Kind hat ein neues Handy und soll sein bisheriges Konto behalten | *Familienmitglieder* → QR-Symbol **Erneut einladen** (Bisherige Geräte abmelden an) → am neuen Handy mit dem Code beitreten, Namen leer lassen. |
| Erneute Einladung: „Einladung ungültig“ | Code schon benutzt, widerrufen oder abgelaufen, oder das Mitglied wurde inzwischen endgültig gelöscht (`--daten-loeschen`). Neuen Code erzeugen. |
| Kindgerät ist nach dem Öffnen des Familyplaners nicht mehr Geräteeigentümer (`dpm list-owners` leer) | Fehler bis 0.13.1. Auf 0.13.2 aktualisieren und `dpm set-device-owner` erneut ausführen (siehe Kindergeraete.md, D.4). |
| Nach dem Entfernen eines Kindes fehlt sein Stundenplan (oder Taschengeld, Termine …) | Die Einträge sind noch da: *Mehr → Familie → Daten ehemaliger Mitglieder* → **Zuweisen …** an das neue Kind. Hat das neue Kind schon einen eigenen Stundenplan, **Vorhandenes ersetzen** einschalten. |
| Zugewiesener Eintrag erscheint nicht beim neuen Kind | Am Handy des Kindes einmal aktualisieren (nach unten ziehen). Wurde „übersprungen“ gemeldet, hatte das Kind schon einen eigenen Eintrag: erneut zuweisen mit **Vorhandenes ersetzen**. |
| Kindergeräte: Bedienungshilfe lässt sich nicht einschalten („Eingeschränkte Einstellung“) | Am Kindgerät *Einstellungen → Apps → Familyplaner → ⋮ → „Eingeschränkte Einstellungen zulassen“*, dann erneut unter *Bedienungshilfen* einschalten. |
| Kindergeräte: Sperren wirken nicht | Am Kindgerät *Kindergeräte → Mein Handy → Einrichtung* prüfen (alle Haken grün). In der Eltern-App unter *Kind → Mehr* steht, was fehlt. Manche Hersteller (Xiaomi, Huawei, Samsung) beenden Hintergrund-Apps: Akku-Optimierung für den Familyplaner ausschalten. |
| Kindergeräte: Befehl bleibt bei „wartet auf das Gerät“ | Das Kindgerät ist offline oder schläft tief. Befehle werden beim nächsten Verbinden ausgeführt; ältere als 15 Minuten (Live-Ansicht: 2 Minuten) werden verworfen. |
| Kindergeräte: „Lautlos“ schaltet nur auf Vibration | Am Kindgerät *Mein Handy → Bitte-nicht-stören-Zugriff* erlauben. |
| Kindergeräte: Live-Ansicht startet nicht | Das Kind muss zustimmen (und beim Bildschirm zusätzlich Androids Frage „Aufnahme starten?“ bestätigen). Ohne Antwort wird nach einer Minute abgebrochen. Für die Kamera muss das Kindgerät entsperrt sein. |
| Kindergeräte: PIN wird abgelehnt, obwohl richtig | Nach 5 falschen Versuchen ist 15 Minuten Pause (ab dem 10. eine Stunde). Die PIN braucht eine Internetverbindung zum Server. Ggf. in der Eltern-App neu festlegen. |
| App-Anruf kommt nicht an der Uhr an | Ab 0.12.2 kommt eine eigene Benachrichtigung. In der Uhren-App (z. B. Zepp → *App-Benachrichtigungen*) den Familyplaner einschalten und am Handy den Kanal *App-Anrufe an der Smartwatch* nicht abschalten. Bei Zepp außerdem prüfen, ob „Nur bei gesperrtem Handy“/„Bei Bildschirm an nicht senden“ aktiv ist. |
| Profilbilder am Web-Infoscreen verschwommen | Ab 0.12.1 behoben. Server aktualisieren (`sudo familyplaner-update`) und die Seite im Browser mit F5 neu laden. |
| Ticket-Code wird nicht erkannt | Screenshot nur vom Code machen oder näher heranzoomen, PDF direkt auswählen statt Foto vom Bildschirm. Ohne erkannten Code wird das Bild selbst als Ticket gezeigt. |
| Kind sieht sein Ticket nicht | Im Ticket bei *Für wen?* das Kind wählen und prüfen, ob das Kind das Recht *Karten & Codes* (Lesen) hat. Danach in der Kinder-App kurz aktualisieren. |
| Suche findet einen Eintrag nicht | Kürzeres Wort probieren (z. B. „Zahn“ statt „Zahnarzttermin“). Gesucht wird in dem, was auf dem Handy schon abgeglichen ist; nach dem Neuverbinden kurz warten. Periodenkalender und Geheimnisse aus *Karten & Codes* werden bewusst nie durchsucht. |
| Bereich ist nicht mehr unter „Planen“ | Die Themen heißen seit 0.11.0 anders, z. B. Einkauf, Vorrat, Essensplan, Müll und Smart-Home unter *Haushalt & Zuhause*. Oder einfach suchen. |
| Bereich fehlt am Infoscreen | *Mehr → Infoscreens → Gerät → Kacheln*: die Kachel (z. B. „🗑️ Müllabfuhr“) antippen und einblenden. Neue Kacheln sind anfangs aus. |
| Smart-Home-Kachel zeigt „Keine Geräte freigegeben“ | Ein Elternteil gibt Geräte unter *Smart-Home* mit dem **+** frei; Home Assistant muss auf dem Server eingerichtet sein (siehe Serverbefehle.md). |
| Text auf eigenem Hintergrund schlecht lesbar | *Mehr → Design → Hintergrund*: Regler **Abdeckung** höher stellen oder ein ruhigeres Bild wählen. |

### Bekannte Einschränkungen (Version 0.14.1)

- Die Bildschirmsperre braucht am Kindgerät die Bedienungshilfe „Familyplaner Kinderschutz“. Ist sie aus, wirkt nur die normale Android-Sperre. Der Familyplaner meldet das den Eltern als „Kinderschutz ausgeschaltet“.
- Während der Bildschirmsperre bleibt der Familyplaner selbst nutzbar (SOS, Anrufe, Chat mit den Eltern).
- Ohne Internet am Kindgerät prüft die Eltern-PIN der Server nicht; dann hilft nur Entsperren in der Eltern-App, sobald das Kindgerät wieder online ist.
- „Vollbild-Benachrichtigungen“ setzt Android weiterhin bei jedem Update zurück; das lässt sich bei Apps außerhalb des Play Store nicht verhindern.
- Während eines Familyplaner-Updates ist „Keine Apps installieren“ für bis zu 3 Minuten aufgehoben.

### Bekannte Einschränkungen (Version 0.33.0)

- Mehrere Räume sind mit zwei Babygeräten in Emulatoren geprüft, noch nicht auf echten Geräten.
- Vibration und Piepton gelten für alle Räume gemeinsam. Der Alarm bei fehlender Verbindung bleibt davon unberührt und klingelt immer.
- Babygeräte vor 0.33.0 übernehmen den Namen nicht. Er steht dann nur am Elternhandy.

### Bekannte Einschränkungen (Version 0.32.1)

- Ein Babygerät ohne Konto bekommt App-Updates nicht von selbst. Dort die neue APK von Hand installieren.
- Sein Server-Zugang hängt am Elternhandy, das ihn vergeben hat. Meldet sich dieses ab, geht das Babyfon nur noch direkt über WLAN und Bluetooth, bis ein Elternhandy neu koppelt.

### Bekannte Einschränkungen (Version 0.32.0)

- Das Babyfon ist nur in Emulatoren geprüft. Bluetooth-Reichweite, Mikrofon-Empfindlichkeit und der Betrieb über eine ganze Nacht sind auf echten Geräten noch offen. Manche Hersteller beenden Apps im Hintergrund: Bitte die Akku-Optimierung für Familyplaner ausschalten.
- Bluetooth geht erst ab Android 10. Unter Android 10 und 11 braucht das Elterngerät dafür die Standort-Berechtigung. Über Bluetooth ist das Bild kleiner und langsamer.
- Mehrere Babygeräte pro Elternhandy gehen erst ab 0.33.0. Mehrere Elterngeräte pro Babygerät gehen.
- Gegensprechen ist nicht enthalten.
- SOS-Alarm und „Handy finden“ klingeln auch am Babygerät. Normale App-Anrufe klingeln dort nicht.

### Bekannte Einschränkungen (Version 0.31.0)

- Die neuen Spiele brauchen den Server ab 0.31.0 und die App ab 0.31.0 auf allen beteiligten Geräten.
- Ein angefangener Zahlenschieber oder ein angefangenes Schiebepuzzle liegt nur auf dem Gerät, auf dem es begonnen wurde.
- An einem Spiele-Tablet gibt es im Schiebepuzzle nur Zahlen, weil dort die Galerie gesperrt ist.
- Fotos werden für das Schiebepuzzle quadratisch zugeschnitten. Fotos mit großen gleichen Flächen sind ohne Zahlen schwer zu lösen.

### Bekannte Einschränkungen (Version 0.30.3)

- Der letzte Zug einer Runde lässt sich nur ansehen, bis jemand die nächste Runde startet. Nach der letzten Runde bleibt er sichtbar.

### Bekannte Einschränkungen (Version 0.30.2)

- Eine gerade erst auf GitHub veröffentlichte Version wird manchmal erst nach einigen Minuten gefunden, weil GitHub die Datei zwischenspeichert.
- Die Suche auf Knopfdruck braucht Server und App ab 0.30.2.

### Bekannte Einschränkungen (Version 0.30.1)

- Keine neuen. Die Punkte zu 0.30.0 gelten weiter.

### Bekannte Einschränkungen (Version 0.30.0)

- In der Ansicht „Mit Bildern (für Kinder)“ wird die Menge angezeigt. Ändern lässt sie sich in den anderen Ansichten.
- Apps in Version 0.29.0 zeigen in der Einkaufsliste 2.0 mit dem neuen Server keine Angebote mehr.

### Bekannte Einschränkungen (Version 0.28.1)

- Ein verschobener Eintrag zählt nicht als Eingabe auf der neuen Liste und erscheint dort deshalb nicht in den Vorschlägen.
- Die App in Version 0.28.0 zeigt mit dem neuen Server keine Vorschläge mehr. Nach dem Update sind sie wieder da.

### Bekannte Einschränkungen (Version 0.28.0)

- Ältere Apps zeigen weiterhin alles in einer einzigen Liste. Was dort eingetragen wird, kommt auf die Hauptliste.
- Gezählt wird auf dem Server. Ohne Verbindung eingegebene Artikel erscheinen deshalb erst nach dem nächsten Abgleich in den Vorschlägen.

### Bekannte Einschränkungen (Version 0.27.1)

- Zahlen-Rommé mit **Eine Reihe mit 30**: Der Server und alle Mitspielenden brauchen 0.27.1. Züge älterer Apps werden in diesen Spielen abgelehnt.

### Bekannte Einschränkungen (Version 0.27.0)

- Raus mit dir!: Mit selbst gewählten Farben müssen alle Mitspielenden (und der Server) auf 0.27.0 sein. Ältere Apps zeigen die alten Farben, und ihre Züge werden abgelehnt.
- Der stärkere Rommé-Computer spielt nur, wenn die App der Person, die vor ihm dran ist, auf 0.27.0 ist.

### Bekannte Einschränkungen (Version 0.26.1)

- Schätz-Duell: Erst den Server aktualisieren. Ein Server mit 0.26.0 nimmt eine abgelaufene Runde ohne Schätzung nicht an.
- Apps mit 0.26.0 zeigen im Schätz-Duell keine Zeit an. Für ein faires Spiel sollten alle dieselbe Version haben.

### Bekannte Einschränkungen (Version 0.26.0)

- Ältere Apps zeigen die neuen Spiele nicht an, und ein älterer Server nimmt sie nicht an. Erst den Server, dann alle Apps aktualisieren.
- Die fünf Rundenspiele brauchen eine Verbindung zum Server. Bricht sie bei der Abgabe ab, lassen sich die Antworten noch einmal senden.
- Eingaben einer laufenden Runde überstehen das Drehen und kurzes Verlassen, aber keinen Neustart der App. Die Zeit läuft dabei weiter.
- Das Wörterbuch der Wortsuche enthält rund 18.400 Wörter und kennt nicht jedes richtige Wort. Allein gespielt zählen nur Wörter aus dem Wörterbuch.
- Bei Stadt, Land, Fluss prüft die App nur den Anfangsbuchstaben. Ob eine Antwort stimmt, entscheidet die Familie.

### Bekannte Einschränkungen (Version 0.25.0)

- Ältere Apps zeigen die drei neuen Spiele nicht an, und ein älterer Server nimmt sie nicht an. Erst den Server, dann alle Apps aktualisieren.
- Malen & Raten geht nur mit Verbindung zum Server. Ein angefangenes Bild übersteht das Drehen und Verlassen des Spiels, aber keinen Neustart von App und Server zugleich.
- Bei Schatzsuche und Familien-Paaren geht es erst weiter, wenn der letzte Zug übertragen ist („Zug wird übertragen …“).
- Am Spiele-Tablet lassen sich Familien-Paare mit Fotos nicht starten, nur mitspielen. Es zeigt dann die Fotos dieses Spiels.
- Wird ein Foto während des Spiels gelöscht, steht auf der Karte eine Nummer.

### Bekannte Einschränkungen (Version 0.24.0)

- Hält man die Ein/Aus-Taste sehr lange (etwa 10 Sekunden oder mehr, je nach Handy auch mit einer Lautstärketaste), startet die Hardware neu. Das kann keine App verhindern. Auch ein leerer Akku schaltet das Gerät aus.
- Die Eltern-PIN prüft der Server. Ohne Internet am Kindgerät lassen sich Ausschalten und Lautstärke nicht freigeben.
- Die Lautstärke lässt sich weiterhin über Regler in Apps oder in den Einstellungen ändern. Bei ausgeschaltetem Display (z. B. laufende Musik) können die Tasten je nach Gerät wirken.
- Ohne Geräteeigentümer erscheint das Ausschaltmenü kurz. Bei manchen Herstellern wird es nicht erkannt.
- Bei Gestensteuerung kann Android nach dem Einschalten einmal zur Startseite springen, wenn sich hell/dunkel umstellt. Die offene App bleibt erhalten.
- Direkt nach dem Einschalten greift die Fixierung erst, wenn die Kinder-Startseite kurz zu sehen war.
- Erst Server und Eltern-Apps aktualisieren: Ältere Versionen löschen die beiden neuen Schalter beim Speichern der Regeln.

### Bekannte Einschränkungen (Version 0.23.0)

- Die Akku-Meldung kommt beim Einschalten des Displays. Sinkt der Akku während der Benutzung auf 15 %, erscheint sie erst beim nächsten Einschalten.
- Regeln nach Ort brauchen den Standort des Kindes. Der Wechsel wirkt erst, wenn sich das Kinderhandy meldet, das kann einige Minuten dauern. Ohne neue Meldung gilt der letzte bekannte Stand.
- Ist noch gar kein Standort des Kindes bekannt, zählt es als „nicht in der Zone“.
- Infoscreens richten sich nicht nach diesen Regeln. Soll dein Standort auch dort fehlen, schalte **Auf Infoscreens zeigen** aus.
- Hat ein Kind die Karte gerade offen, verschwindet der Standort mit der nächsten Aktualisierung. Ist das Handy offline, bleibt die zuletzt geladene Position bis dahin stehen.

### Bekannte Einschränkungen (Version 0.22.0)

- Haustier: Wer die Ansicht während des Abschieds verlässt, sieht ihn beim nächsten Öffnen noch einmal von vorn.
- Die Abschiedsmelodie läuft über die Medienlautstärke. Ist sie auf null, bleibt der Abschied stumm.
- Haustier: Das Schwimmen siehst nur du auf deinem Gerät, die Spaßpunkte gelten überall. Verlässt du die Ansicht vorher, gibt es keine Punkte.
- Hybrid-Babys mit den neuen Altersstufen brauchen auch den Server ab 0.22.0. Ältere App-Versionen zeigen weiter das alte Alter an.

### Bekannte Einschränkungen (Version 0.21.0)

- Live auslegen beim Zahlen-Rommé braucht den Server und beide Apps ab 0.21.0 und eine Internetverbindung. Sonst sieht man wie bisher erst den fertigen Zug.
- Vorgemerkte Steine gelten nur auf dem Gerät, auf dem sie vorgemerkt wurden.
- Verlässt jemand das Spiel mitten im Zug, liegen nicht bestätigte Steine wieder auf der Ablage (auch in der Ansicht der anderen).
- Das Querformat erscheint nur, wenn am Handy das automatische Drehen eingeschaltet ist.

### Bekannte Einschränkungen (Version 0.20.3)

- **Viele Fotos hochladen:** Mit einem älteren Server geht es ebenfalls, aber nur mit höchstens 60 Dateien je Minute. Wird die App bei mehreren hundert Fotos aus der Übersicht gewischt oder das Handy neu gestartet, müssen einzelne Fotos eventuell noch einmal ausgewählt werden.
- **Wetter-Icon der Uhr:** Es erscheint nur, wenn der Wohnort festgelegt ist. Sind die Wetterdaten älter als drei Stunden, blendet die Uhr das Icon aus. Server und Infoscreen brauchen Version 0.20.2.

- **Neue Uhren:** Ein Infoscreen mit älterer App zeigt bei einem der 15 neuen Stile die Uhr „Digital“, bis er aktualisiert ist. Ein Server vor 0.20.1 speichert die neuen Stile als „Digital“, darum zuerst den Server aktualisieren.

- **Status:** Version und IP-Adresse melden nur Infoscreens mit der App ab 0.20.0, auch der Server muss 0.20.0 haben. Der Infoscreen im Browser meldet keine IP-Adresse. Fällt das WLAN eines Infoscreens plötzlich aus, dauert es bis zu etwa anderthalb Minuten, bis der Punkt rot wird.
- **Vollbild-Uhr:** nur in der App, nicht im Infoscreen im Browser. „Display aus“ hat Vorrang vor der Uhr.
- **Verbinden per QR-Code:** geht nicht über mobile Daten, ein Gäste-WLAN oder ein WLAN, das Geräte voneinander trennt.

- **Infoscreen entsperren:** Die Home-Taste in der eingeblendeten Android-Leiste kann die App nicht auswerten. Es zählt die Home-Taste im Infoscreen oder, nach dem Einrichten, die Taste am Gehäuse. Ist das Display per „Display aus“ dunkel, zuerst antippen.

- Bilderrahmen: Erkannt werden nur Rahmen mit Frameo. Bei Rahmen anderer Hersteller meldet sich der Infoscreen weiter als Startbildschirm an. Verbinde sie nicht als Infoscreen, wenn du nicht sicher bist, dass sie auch ohne ihre eigene App starten.

### Bekannte Einschränkungen (Version 0.19.8)

- Updates von selbst: Bis Android 11 ist ohne Geräteverwaltung immer ein Tipp nötig. Google Play Protect und Schutzfunktionen einzelner Hersteller (z. B. „Automatische Sperre“ bei Samsung) können Installationen anhalten.
- Ist ein Gerät nie im WLAN, lädt es nicht von selbst. Nach zwei Tagen erscheint eine Meldung.

### Bekannte Einschränkungen (Version 0.19.7)

- **Spiele-Tablet:** Es begrenzt nur den Familyplaner. Andere Apps am Tablet sperrt es nicht; dafür gibt es die Kindergeräte-Funktion oder die Bildschirm-Anheftung von Android.
- Das Spiele-Tablet meldet nicht, wenn du an der Reihe bist, und zeigt keine Rangliste. „Du bist dran“ kommt weiter auf das Handy der Person. Bildschirmzeit-Regeln gelten dort nicht.
- Infoscreen: Weckt das Display nicht, prüfe am Tablet die Akku-Einstellung der App (nicht einschränken). Auf Geräten einzelner Hersteller kann Android das Wecken verhindern.
- Infoscreen im Browser: Die Seite wird nur schwarz. Den Monitor kann sie nicht ausschalten.
- Der Bewegungsmelder weckt das Display während der Aus-Zeit nicht.
- Haustiere: Handys mit älterer App-Version zeigen schlafende Tiere als wach.

### Bekannte Einschränkungen (Version 0.19.6)

- Zahlen-Rommé: Drehst du das Handy mitten im Zug, liegen noch nicht mit „Fertig“ bestätigte Steine wieder auf der Ablage (behoben in 0.21.0).
- Zahlen-Rommé: Vom Tisch lassen sich mehrere Steine nur aus derselben Reihe gemeinsam auswählen.

### Bekannte Einschränkungen (Version 0.19.5)

- Die Tasten am Bluetooth-Headset nehmen App-Anrufe noch nicht an und legen nicht auf. Das geht nur am Handy.

### Bekannte Einschränkungen (Version 0.19.4)

- Favoriten lassen sich noch nicht per Ziehen umsortieren. Für eine neue Reihenfolge die Häkchen in der gewünschten Reihenfolge neu setzen.

### Bekannte Einschränkungen (Version 0.19.3)

- Die Kachelfarben gelten nur für die modernen Kacheln. Bei klassischen Kacheln gibt es weiterhin die Pastellfarben je Kachel unter *Kacheln anpassen*.
- Das Wand-Tablet (Infoscreen) hat seine eigenen Kacheln und ist nicht umgestellt.

### Bekannte Einschränkungen (Version 0.19.2)

- Wie bei Version 0.19.1.

### Bekannte Einschränkungen (Version 0.19.1)

- Flipper: Dass die Kugel auf den Flippern liegen blieb, ließ sich am Computer nicht nachstellen. Die Ursachen wurden vorsorglich behoben, ein Test auf dem Handy steht noch aus.
- Flipper: Die Rampe ist ein schmales Ziel, und die 3D-Ansicht ist nur angedeutet. Ob der Tisch auf älteren Handys flüssig läuft, ist noch nicht geprüft.
- Sonst wie bei Version 0.19.0.

### Bekannte Einschränkungen (Version 0.19.0)

- Schlangen-Party braucht eine Verbindung zum eigenen Server. Bei schlechtem Netz ruckeln die anderen Schlangen.
- In der Schlangen-Party hat jede Person höchstens eine Schlange. Spielt sie auf einem zweiten Gerät mit, wird die erste ersetzt.
- Flipper und Blocksturz sind nur auf dem Computer mit Maus und Tastatur ausprobiert, noch nicht auf einem Handy mit Touch.
- Die Bestwerte der Arcade-Spiele beruhen auf Vertrauen: Die App meldet sie, der Server prüft nur, dass niemand fremde Bestwerte ändert oder einen Bestwert senkt.
- Auslastung (CPU, RAM) gibt es nur auf Linux-Servern.
- Das Update aus der App geht erst, nachdem einmal am Server `sudo familyplaner-update` gelaufen ist. Während des Updates ist der Server einige Sekunden nicht erreichbar.

### Bekannte Einschränkungen (Version 0.18.4)

- In der Draufsicht verdecken sich Namensschilder dicht stehender Tiere teilweise.

### Bekannte Einschränkungen (Version 0.18.3)

- Beim Drehen des Geräts lädt der Garten kurz neu.
- Beendet das Gerät die 3D-Ansicht (zu wenig Speicher), erscheint ein Hinweis mit „Zurück“; danach die Tierwelt neu öffnen.

### Bekannte Einschränkungen (Version 0.18.2)

- Die neue Joker-Regel braucht den Server ab 0.18.2 (`sudo familyplaner-update`); ältere Server lehnen solche Züge ab.
- Der Computer legt beim ersten Auslegen weiterhin keine Joker.

### Bekannte Einschränkungen (Version 0.18.1)

- Fotos, Quests und die neuen Benachrichtigungen brauchen App und Server ab 0.18.1 (`sudo familyplaner-update`).
- Fotos sind kleine Bilder (480 × 360) aus dem 3D-Garten, keine Kamerafotos. Je Familie passen 500 Fotos ins Album.
- Automatische Fotos entstehen, wenn jemand aus dem Kreis der Besitzenden die Tierwelt öffnet.

### Bekannte Einschränkungen (Version 0.18.0)

- Die 3D-Tierwelt braucht App 0.18.0 und den Server ab 0.18.0 (`sudo familyplaner-update`). Ältere Server lehnen die Tier-Daten ab.
- Auf schwachen Geräten (z. B. älteren Tablets) kann der Garten ruckeln, weil das Fell aus vielen Schichten besteht.
- Noch nicht umgesetzt: weitere Challenges (Erinnerungsfotos, Hybrid-Album, Wochen-Quests und Benachrichtigungen folgen in 0.18.1).
- Leckerlis werden aus den erledigten Aufgaben berechnet. Wird eine erledigte Aufgabe gelöscht, sinkt das Guthaben.

### Bekannte Einschränkungen (Version 0.17.0)

- Sudoku und Wahrheit oder Pflicht sehen nur Apps ab 0.17.0.
- Sudoku speichert den Fortschritt gebündelt (alle 5 Zahlen, nach 15 Sekunden Pause, beim Verlassen und beim Lösen). Lösen zwei Personen genau gleichzeitig, kann eine Speicherung abgelehnt werden; sie wird mit der nächsten Zahl nachgeholt. Die Lösung steckt im Spielstand – wer es darauf anlegt, könnte schummeln.
- Das „Du bist dran“-Signal kommt nur bei offenem Spiel; sonst wie bisher als Benachrichtigung. Tablets ohne Vibrationsmotor zeigen nur das Leuchten.
- Rommé-Ziehen: Beim Ziehen über den Rand des Tisches hinaus wird der Stein nicht abgelegt (bleibt, wo er war).

### Bekannte Einschränkungen (Version 0.16.9)

- Ist am Handy das automatische Drehen ausgeschaltet, bleibt Zahlen-Rommé im Hochformat.
- Im Querformat fehlt das Menü ⋮ (Spiel beenden/löschen): dafür das Handy kurz hochkant drehen (ab 0.21.0 steht es links).

### Bekannte Einschränkungen (Version 0.16.8)

- Zahlen-Rommé übernimmt den Aufbau bekannter Legespiel-Apps (Mitspielende links, Ablage unten, Knöpfe rechts), aber bewusst nicht deren Namen, Logo, Joker-Figur oder Grafiken.
- Auf kleinen Handys wird es im Querformat eng: Viele Reihen auf dem Tisch lassen sich nach oben und unten schieben.

### Bekannte Einschränkungen (Version 0.16.7)

- Neue Regeln und Farben gelten erst, wenn Server und alle Mitspielenden 0.16.7 haben. Mit einer älteren App sieht man noch Orange und kann eine Erstauslage mit Joker versuchen – der Server (ab 0.16.7) lehnt sie ab.
- Ein Spiel, das vor dem Update mit Joker in der Erstauslage eröffnet wurde, läuft normal weiter.

### Bekannte Einschränkungen (Version 0.16.6)

- Zahlen-Rommé braucht auf allen beteiligten Handys 0.16.6; ältere Apps zeigen das Spiel nicht an. Höchstens ein Computer spielt mit.
- Beim Zahlen-Rommé bekommt jede App den ganzen Spielstand; sie zeigt fremde Steine nur nicht an. Wer ein Spiel ⋮ überspringen möchte: Das geht beim Zahlen-Rommé nicht – stattdessen *Spiel beenden*.
- Der Computer legt Reihen aus seinen Steinen und legt an, baut aber keine Reihen auf dem Tisch um.
- Ob das Vorlesen auf einem bestimmten Gerät klappt, hängt von der dort eingerichteten Sprachausgabe ab (*Android-Einstellungen → Bedienungshilfen → Sprachausgabe*, Sprache Deutsch). Am Kindergerät nicht ausprobiert.

### Bekannte Einschränkungen (Version 0.16.5)

- Die Spaltenerkennung braucht die Kopfzeile mit den Tagen und die Stundenspalte links. Stark schräge oder gewölbte Fotos können Zeiten in die falsche Stunde rutschen lassen – bitte nach dem Foto prüfen.
- Fußnoten („nur an Schultagen“, „nur bis Rieth“) werden nicht ausgewertet; solche Fahrten erscheinen wie alle anderen.
- Fahrten nach Mitternacht (Zeilen 0 und 1) zählen zum selben Tag, also am frühen Morgen.
- Den eigenen Freitag-Plan zeigen nur Apps ab 0.16.5; ältere zeigen am Freitag den Plan Montag – Donnerstag.

### Bekannte Einschränkungen (Version 0.16.4)

- Quiz-Profilbilder erscheinen nur für Mitspielende mit 0.16.4; wer mit einer älteren App gespielt hat, wird an den Antworten nicht angezeigt. In einer schon laufenden Runde gilt das ab der nächsten Runde.
- Chat-Medien, die vor 0.16.4 im Zwischenspeicher lagen, werden einmal neu geladen (Sprachnachrichten werden übernommen).
- Die gespeicherten Chat-Bilder brauchen Platz auf dem Handy (höchstens 1 GB, die ältesten werden dann ersetzt).

### Bekannte Einschränkungen (Version 0.16.3)

- Mühle und Dame brauchen auf allen beteiligten Handys 0.16.3; ältere Apps zeigen diese Spiele nicht an.
- Die Video-Umwandlung braucht ein Elternhandy mit 0.16.3, das im WLAN geladen wird. Bis dahin überspringt ein altes Tablet H.265-Videos. Das Umwandeln dauert je Video etwa so lang wie das Video selbst oder länger; sehr lange Videos (Fassung über 100 MB) werden nicht umgewandelt.
- Die umgewandelten Fassungen brauchen zusätzlichen Platz auf dem Server (etwa 20 MB je Minute Video) und werden mitgesichert, außer mit `--nomedia`.
- Beim **ersten** Update auf 0.16.3 läuft noch das alte `familyplaner-update`: Es kennt `--nomedia` nicht und fragt noch nicht, die Sicherung erfolgt dann mit Medien. Ab dem nächsten Update gilt die neue Abfrage.
- Eine Sicherung mit `--nomedia` enthält keine Fotos, Videos und Dateien. Daneben also ab und zu eine vollständige Sicherung anlegen.

### Bekannte Einschränkungen (Version 0.16.2)

- Ohne Geräteverwaltung kann Android ein Update nicht ohne Tippen am Tablet installieren; danach startet die App erst nach „Öffnen“ oder dem nächsten Fernstart.
- Fernbefehle wirken nur, wenn der Infoscreen schon 0.16.2 hat und eine Push-Verbindung besteht (UnifiedPush/ntfy oder offene App). Ältere Infoscreens einmal von Hand aktualisieren.
- Ein Befehl gilt 10 Minuten; war das Tablet so lange offline, wird er verworfen.
- Quiz: Alle Mitspielenden sollten 0.16.2 haben; in schon laufenden Spielen gilt die neue Reihenfolge ab der nächsten Runde.

### Bekannte Einschränkungen (Version 0.16.1)

- Ein laufendes Strichmännchen-Spiel übernimmt die neue Regel ab dem nächsten Zug; alle Mitspielenden sollten 0.16.1 haben.
- Auf Tablets vor Android 12 wird der Rand durch starkes Verkleinern weichgezeichnet (etwas gröber als ab Android 12).

### Bekannte Einschränkungen (Version 0.16.0)

- Videos im Bilderrahmen werden einmal aufs Tablet geladen (höchstens 20 im Zwischenspeicher) und immer ganz gezeigt; Übergänge gibt es bei Videos nicht.
- Fotos aus Cloud-Alben (z. B. Google Fotos) lassen sich nicht als Ordner freigeben, nur Ordner, die auf dem Handy liegen. Android erlaubt nicht den ganzen Speicher oder „Download“ als Ordner.
- Fotos werden auf 2048 Pixel verkleinert hochgeladen.

### Bekannte Einschränkungen (Version 0.15.1)

- Server, Eltern- und Kind-Apps sollten alle auf 0.15.1 sein. Ältere Eltern-Apps können Geräte-Regeln mit den Regeln für alle Geräte verwechseln.
- Bereiche pro Gerät können nur einschränken, nie mehr erlauben als das Konto. Benachrichtigungen richten sich weiter nach dem Konto.
- „Jetzt sperren“ unter „Alle Geräte“ wirkt nicht auf Geräte mit eigenen Regeln – diese einzeln sperren.

### Bekannte Einschränkungen (Version 0.15.0)

- Server und Eltern-App sollten beide auf 0.15.0 sein, damit die neuen Rechte sichtbar und einstellbar sind.

### Bekannte Einschränkungen (Version 0.14.9)

- Das Hintergrundbild wird abgedunkelt angezeigt, damit Uhr und Namen lesbar bleiben.
- Die Bildauswahl des Systems ist vom Kinderschutz ausgenommen, damit das Kind ein Bild wählen kann.

### Bekannte Einschränkungen (Version 0.14.8)

- Reihenfolge, Favoriten und gewählter Inhalt der Kinder-Startseite gelten nur für dieses Gerät (nicht in der Sicherung).
- Beim Verschieben scrollt die Startseite nicht mit; bei sehr vielen Apps erst scrollen, dann verschieben.

### Bekannte Einschränkungen (Version 0.14.7)

- Die Kinder-Startseite wird nur auf Kindgeräten mit Geräteeigentümer fest gesetzt. Ohne Geräteeigentümer bleibt der Schalter wirkungslos.
- Termine zeigt die Kinder-Startseite noch nicht direkt an; sie sind über die Familyplaner-Kachel erreichbar.
- Widgets und die Google-Suchleiste der Hersteller-Startseite gibt es auf der Kinder-Startseite nicht.

### Bekannte Einschränkungen (Version 0.14.6)

- Steht *Einstellungen* auf „Immer erlaubt“, kann das Kind sie auch während der Sperre öffnen. Für eine dichte Sperre die Einstellungen besser auf „Gesperrt“ stellen.
- Die Notruf-Knöpfe wählen die Nummer vor; den Anruf startet das Kind mit dem grünen Hörer (Android erlaubt Apps keinen direkten Notruf).

### Bekannte Einschränkungen (Version 0.14.5)

- Während Sperrzeiten waren in 0.14.5 auch Apps mit „Immer erlaubt“ gesperrt – ab 0.14.6 vom Sperrbildschirm aus nutzbar.
- Ohne Internet oder ohne laufendes ntfy übernimmt das Kindgerät Änderungen erst beim nächsten Abgleich (spätestens nach etwa 15 Minuten) oder beim Öffnen der App.

### Bekannte Einschränkungen (Version 0.14.4)

- Ob die Kamera-Sperre greift, hängt davon ab, ob Android die neue Richtlinie „Kamera deaktivieren“ nach dem Update übernimmt. Falls nicht, bleibt die Kamera nutzbar (alles andere funktioniert trotzdem).

### Bekannte Einschränkungen (Version 0.14.3)

- Die harte Bildschirmsperre (Tasten aus, kein Power-Menü) gibt es nur bei Kindgeräten mit Geräteeigentümer.
- Während der harten Sperre ist auch die Android-Displaysperre (Code/Muster) aus; der Familyplaner-Sperrbildschirm mit Eltern-PIN ersetzt sie bis zum Entsperren.
- Sehr lange Kachelnamen werden bei 5 oder 6 Symbolen je Zeile deutlich kleiner geschrieben.

### Bekannte Einschränkungen (Version 0.14.2)

- Das automatische Update braucht Internet am Kindgerät bzw. Infoscreen. Android führt die Prüfung im Hintergrund etwa alle 15 Minuten aus, bei Akku-Sparmodus auch seltener.
- Während des Updates startet die App neu; ein laufender Anruf auf dem Kindgerät bricht dabei ab.

### Bekannte Einschränkungen (Version 0.14.0)

- Die Darstellung der Startseite wird je Handy gespeichert, nicht im Konto. Auf einem zweiten Gerät muss man sie erneut einstellen.
- Kinder mit einer Eltern-Vorgabe für „Heute“ bekommen Reihenfolge und Auswahl von den Eltern, die Darstellung (Symbol, Liste …) richtet sich nach dem Kinderhandy selbst.
- Die Push-Meldung zur neuen Version kommt nur auf Handys an, die per ntfy erreichbar sind oder den Familyplaner gerade offen haben. Ohne Push erscheint der Hinweis wie bisher beim nächsten Öffnen der App.
- Zutaten werden beim Abgleich mit der Einkaufsliste nur über den Namen erkannt („Milch“ ≠ „Vollmilch“).
- Handys mit App bis 0.13.3 zeigen die Update-Meldung als normale System-Benachrichtigung; abschalten lässt sie sich erst ab 0.14.0.
- In der Benachrichtigungsliste trägt die Update-Meldung das allgemeine Glocken-Symbol.

### Bekannte Einschränkungen (Version 0.13.3)

- Erneut einladen geht nur für Mitglieder, die noch auf dem Server stehen (aktiv oder entfernt). Endgültig gelöschte Mitglieder (`remove-member … --daten-loeschen`) lassen sich nicht zurückholen.
- Zwei Konten (altes, neues) lassen sich nicht zu einer ID verschmelzen; stattdessen die Einträge des alten Kontos zuweisen.
- „Bisherige Geräte abmelden“ meldet alle Handys und Tablets ab, die als dieses Mitglied angemeldet sind, auch ein noch benutztes zweites Gerät. Für ein zusätzliches Gerät den Schalter ausschalten.

### Bekannte Einschränkungen (Version 0.13.2)

- Keine neuen. Ein Infoscreen, der vor 0.13.2 eingerichtet wurde und seit dem Update nie gestartet ist, gibt beim Entfernen die Geräteverwaltung nicht ab: dann das Tablet zurücksetzen.

### Bekannte Einschränkungen (Version 0.13.1)

- Zuweisen ersetzt die Mitglieds-ID in den ausgewählten Bereichen vollständig. Einzelne Einträge (z. B. nur ein Termin) lassen sich nicht auswählen; das geht danach in den Bereichen selbst.
- Punkte/Level (XP) und Spielstände werden auf Wunsch mit übertragen, zählen dann aber für das neue Kind ab dem nächsten Spiel teils neu.
- Daten, die vor 0.13.1 per `remove-member` gelöscht wurden, lassen sich nur aus einer Sicherung wiederherstellen.
- Infoscreen-Geräte erscheinen nicht unter „Daten ehemaliger Mitglieder“.

### Bekannte Einschränkungen (Version 0.13.0)

- Ohne Geräteeigentümer kann ein Kind den Kinderschutz in den Android-Einstellungen abschalten oder die App deinstallieren (der Geräteadministrator erschwert es nur). Eltern bekommen dann eine Warnung, sobald das Gerät sich meldet; nach einer Deinstallation meldet es sich nicht mehr („Stand vor … Std.“).
- Die Sperre greift beim Öffnen einer App bzw. spätestens nach 30 Sekunden. Die Bildschirmzeit wird über Android gemessen und kann um ein bis zwei Minuten abweichen.
- Die PIN-Freigabe braucht eine Verbindung zum Server (Schutz gegen Ausprobieren). Offline geht nur die Freigabe über die Eltern-App, sobald das Kindgerät wieder online ist.
- Live-Ansicht: ca. 1 Bild pro Sekunde in reduzierter Auflösung, kein Ton. Android verlangt für den Bildschirm jedes Mal eine eigene Bestätigung; die Kamera startet nur, wenn das Kindgerät entsperrt ist.
- „Lautlos“ braucht den Bitte-nicht-stören-Zugriff. „Bildschirm sperren“ braucht den Geräteadministrator.
- Geräteeigentümer setzt ein Zurücksetzen des Kindgeräts voraus. Kiosk-Infoscreen und Kinderschutz teilen sich denselben Geräteadministrator.
- Kindergeräte werden nicht von Google Family Link übernommen; beides gleichzeitig zu nutzen kann sich gegenseitig stören.

### Bekannte Einschränkungen (Version 0.12.2)

- Die Uhr zeigt App-Anrufe als Benachrichtigung, nicht mit dem eigenen Anrufbildschirm der Uhr. Den Anrufbildschirm (Annehmen/Ablehnen, Klingeln) zeigen Uhren wie Amazfit/Zepp nur für echte Telefonanrufe über die SIM-Karte; Apps können sich dort nicht als Telefonanruf melden.
- Viele Uhren-Apps senden nichts an die Uhr, solange das Handy entsperrt und in Benutzung ist (Einstellung in der Uhren-App).

### Bekannte Einschränkungen (Version 0.12.0)

- Ob Kontrolleure ein Ticket aus der Familyplaner-App akzeptieren, entscheidet der Verkehrsbetrieb. Manche Tickets (z. B. personalisierte Handy-Tickets mit Sicherheitsmerkmalen oder Animationen) gelten nur in der App des Anbieters – dann dort vorzeigen.
- Ein PDF wird nur mit der ersten Seite übernommen.
- Ticket-Daten (Code, Gültigkeit) liegen verschlüsselt auf dem Server; das gespeicherte Original-Bild liegt wie Fotos im Medienordner des Servers und ist nicht zusätzlich verschlüsselt.
- Ändert der Anbieter den Code jeden Monat, muss das neue Ticket neu übernommen werden („Gleiches Ticket für den nächsten Monat“ passt nur bei gleichbleibendem Code).

### Bekannte Einschränkungen (Version 0.11.0)

- Die Inhaltssuche findet nur, was schon auf dem Handy liegt. Fotos und Sprachnachrichten werden nur über Bildunterschrift bzw. Dateiname gefunden, nicht über ihren Inhalt.
- Termine öffnen direkt; Aufgaben, Einkauf, Vorrat und einige andere Treffer öffnen den Bereich, nicht den einzelnen Eintrag.
- „Zuletzt geöffnet“ und „Zuletzt gesucht“ merkt sich jedes Handy für sich; sie werden nicht mit der Familie geteilt und nicht gesichert.
- Wiederkehrende Termine erscheinen in der Suche einmal (die Serie), nicht je Termin.

### Bekannte Einschränkungen (Version 0.10.0)

- Abfahrten kommen aus dem eingetragenen Fahrplan, nicht live: Verspätungen und Ausfälle zeigt die App nicht. Gesetzliche Feiertage gelten am Infoscreen als Sonntag; in der App zeigt der Bereich an Feiertagen den Fahrplan des Wochentags.
- Die Fahrplan-Erkennung liest gedruckte Zeiten; Fußnoten („nur an Schultagen“) erkennt sie nicht. Bitte nach dem Foto prüfen.
- Der Barcode-Abgleich fragt über den Server bei Open Food Facts nach (nur die Barcode-Nummer). Wer das nicht möchte: `FP_PRODUCT_LOOKUP_URL=aus`.
- „Dunkel“ für Automatiken ist eine grobe Schätzung nach Monat (Mitteleuropa), keine genaue Sonnenuntergangszeit.
- Automatiken nach Ort hängen davon ab, wann die Handys ihren Standort melden; das kann einige Minuten dauern.
- Der Bewegungsmelder wird alle 3 Sekunden abgefragt; der Bildschirm wacht also mit kurzer Verzögerung auf. Ein echtes Abschalten des Displays gibt es nicht, nur Schwarz.
- Die Versionsprüfung im Server-Zustand fragt GitHub (die `info.json` des eingestellten Repositorys) von selbst höchstens einmal pro Stunde ab, mit **Aktualisieren** sofort (ab 0.30.2). Mit `FP_UPDATE_CHECK_URL=aus` abschaltbar.
- Eine signierte Release-App ersetzt die bisherige Debug-App nicht, sondern wird daneben installiert (andere App-Kennung). Daten in der App (Anmeldung, Zwischenspeicher) müssen neu verbunden werden; die Daten auf dem Server bleiben.


- Die Vibration beim Schalten braucht einen Vibrationsmotor; viele Tablets haben keinen und bleiben still. Ist das Handy auf „Lautlos ohne Vibration“ gestellt, kann Android die Vibration unterdrücken.

- Bereichs-Kacheln zeigen eine Vorschau (bis zur eingestellten Anzahl Einträge); bearbeiten lässt sich dort nur Smart-Home (Ein/Aus). Im Browser öffnet ein Tipp keinen Bereich.
- Die Smart-Home-Kachel fragt den Zustand am Tablet alle 30 Sekunden ab, im Browser bei jedem Neuladen der Seite.
- In der Benachrichtigung zur Müllabfuhr steht die Farbe weiter als farbiger Punkt (⚫ 🟤 🔵 🟡 🟢), weil Benachrichtigungen keine eigenen Symbole im Text anzeigen können.


- Der Zettel- und Kassenbon-Scanner erkennt gedruckten Text gut, Handschrift kaum. Termine mit mehreren Daten (z. B. Elternbrief mit Elternabend und Ausflug) übernimmt er nur einzeln: Er schlägt das erste Datum vor, die anderen stehen im erkannten Text.
- Der Kassenbon-Scanner erkennt nur die Summe, keine einzelnen Artikel. Beträge auf ausländischen Bons können falsch gelesen werden.
- Der Scanner braucht die Google-Play-Dienste auf dem Handy; das Erkennungsmodell wird einmalig darüber geladen (danach offline). Handys ohne Play-Dienste können nicht scannen.
- Die Zeitkapsel wird erst am Öffnungstag ausgeliefert; ein Elternteil kann sie bis dahin aber jederzeit lesen und ändern. Die Inhalte sind auf dem Server verschlüsselt, wer den Datenschlüssel des Servers hat, könnte sie lesen.
- Abo-Fristen werden aus Beginn, Laufzeit und Frist berechnet. Sonderkündigungsrechte, Preiserhöhungen oder Fristen „zum Quartalsende“ kennt die App nicht; im Zweifel den Vertrag prüfen.
- Die Müllabfuhr übernimmt nur, was im Kalender des Anbieters steht; Verschiebungen nach Feiertagen erscheinen nur, wenn der Anbieter sie dort einträgt. Termine werden für die nächsten 400 Tage geladen.
- Smart-Home schaltet nur Ein/Aus (und startet Szenen); Helligkeit, Farbe oder Thermostate lassen sich nicht einstellen. Den Zustand fragt die App alle 20 Sekunden ab, nicht in Echtzeit.
- Smart-Home ist nur über Home Assistant angebunden, nicht direkt an die Smart-Life-Cloud.

- Im Browser kann der Infoscreen anrufen, aber nicht angerufen werden (wie am Tablet). Video gibt es nicht, nur Ton.
- Im Browser ist der Wetterhimmel ein ruhiger Farbverlauf ohne Bewegung.
- Die Anmeldung liegt im Speicher des Browsers. Wer am PC Zugriff auf diesen Browser hat, sieht den Infoscreen. Auf fremden oder geteilten PCs nach Gebrauch abmelden.
- Die Karte im Browser lädt Kartendaten direkt vom Kartendienst (OpenFreeMap, bei einfacher Karte Esri); dieser sieht die IP-Adresse des PCs.

- Die Dauerverbindung braucht etwas mehr Akku (eine kleine Nachricht alle 25 Sekunden). Ohne Ausnahme von der Akku-Optimierung kann Android sie im Ruhezustand trotzdem trennen; dann kommen Anrufe erst nach dem Aufwachen oder über ntfy an.
- Nach einem Handy-Neustart startet die Dauerverbindung von selbst; nach einem App-Update erst, wenn die App einmal geöffnet wurde, falls Android den Start im Hintergrund verweigert.
- Infoscreens bekommen keine Anrufe, die Dauerverbindung hält dort nur die Anzeige aktuell.

- Kacheln werden der Reihe nach an die erste freie Stelle gesetzt; bleibt eine Lücke, die keine spätere Kachel füllen kann, bleibt sie frei. Abhilfe: Reihenfolge oder Größen ändern.
- Die Vorschau unter *Infoscreens* zeigt Kacheln mit automatischer Höhe eine Zeile hoch; am Tablet können sie höher sein.

- Das App-Update installiert sich nur auf Infoscreens, die als verwaltetes Gerät eingerichtet sind, von selbst. Sonst verlangt Android, dass jemand auf dem Gerät „Installieren“ bestätigt.
- Ohne verwaltetes Gerät lässt sich das Anheften am Tablet mit einer Tastenkombination aufheben.
- Ist der Infoscreen auf eine Person gestellt, kann er über den Server trotzdem die Daten der ganzen Familie abfragen; er zeigt nur die der Person an.
- Ein Infoscreen kann anrufen, aber nicht angerufen werden.
- Die einfache Karte lädt Kartenbilder direkt vom Kartendienst (Standard Esri); dieser sieht die IP-Adresse des Tablets.
- Das Regenradar lädt die Radarbilder direkt von RainViewer; dieser sieht die IP-Adresse des Handys. Die übrigen Wetterdaten (Open-Meteo) holt euer Server.
- Die Sicherung enthält nur, was das exportierende Handy sehen darf; private Einträge anderer (z. B. deren Periodenkalender) fehlen. Beim Einspielen gehören neu angelegte Einträge der Person, die importiert. Einspielen in eine andere Familie ist nicht vorgesehen.
- Die Sicherungsdatei ist nicht verschlüsselt.
- Pollenwerte gibt es nur für Europa.

- Datei-Adressen (Fotos, Belege, Dokumente) sind nicht zu erraten. Wer eine solche Adresse kennt, kann die Datei als Familienmitglied aber abrufen, auch aus einem versteckten Album.
- Bereits geladene Fotos eines nachträglich versteckten Albums können im Zwischenspeicher des Handys bleiben.
- Das Countdown-Widget zeigt immer „Noch N Tage“, nicht die Kinder-Form.
- Es gibt nur eine App für Android, keine für iPhone.
- Der Wetter-Hintergrund berechnet Sonnenauf- und -untergang für Mitteldeutschland, nicht exakt für den Wohnort.
- Bei Quiz und Strichmännchen rechnet das Handy die Punkte aus; der Server prüft nur, wer dran ist. Siege dort sind deshalb nicht so streng geprüft wie bei Tic-Tac-Toe und Vier in einer Reihe.
- Welche Sticker schon gefeiert wurden, merkt sich jedes Handy selbst. Auf einem neuen Handy erscheint die Feier für die letzten Sticker noch einmal.
