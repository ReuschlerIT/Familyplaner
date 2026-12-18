# Familyplaner

Endlich nur noch eine App für alles. Egal ob Einkauf, Essenplanung, Stundenplan, Chat, Standort, Aufgaben und vieles mehr... Damit bleiben die Daten bei euch!

Privater Familienorganizer ohne Werbung, ohne Abo und ohne Cloud eines Konzerns: eine **Android-App** und ein **eigener Linux-Server** zu Hause. Alle Daten bleiben auf eurem Server.

**Einrichtung und Bedienung Schritt für Schritt: [Anleitung.md](Anleitung.md)** · Kindergeräte einrichten: [Kindergeraete.md](Kindergeraete.md) · Änderungen je Version: [UPDATE.md](UPDATE.md)

<p>
  <img src="docs/screenshots/start.png" width="200" alt="Startseite für Eltern">
  <img src="docs/screenshots/kalender.png" width="200" alt="Kalender">
  <img src="docs/screenshots/karte-3d.png" width="200" alt="Karte in 3D">
  <img src="docs/screenshots/chat.png" width="200" alt="Familienchat">
</p>

## Funktionen

- **Kalender** (Monat, Woche, Tag, Liste) mit Farben pro Person; Kinder sehen nur, was sie sehen sollen.
- **Aufgaben** mit Sternen als Belohnung, **Routinen** mit Erinnerung, **Countdowns** („Noch 12 × schlafen“).
- **Einkaufsliste**: nach Kategorien, als einfache Liste oder **mit Bildern für Kinder**. Kinder dürfen dort nur abhaken.
- **Essensplan** mit Rezepten, Kochmodus, Essenswünschen der Kinder und Rezeptvorschlägen zum Importieren.
- **Chat** mit Fotos, Sprachnachrichten und **App-Anrufen** über WLAN oder mobile Daten, ohne Telefonnummer, mit Anrufbildschirm und Klingelton.
- **Anrufe** als eigene Kachel; Kinder und Gäste rufen nur nach Freigabe durch einen Elternteil an.
- **Suche** (Lupe auf der Startseite oder unter „Mehr“): findet Bereiche, Einstellungen, Personen und Inhalte wie Termine, Rezepte, Einkauf, Chat-Nachrichten oder Geburtstage – direkt auf dem Handy. Die Bereiche sind nach klaren Themen sortiert, „Zuletzt geöffnet“ bringt oft Gebrauchtes nach oben.
- **Startseite „Heute“ für Kinder** von den Eltern einrichten: Kacheln und Karten auswählen und anordnen.
- **Infoscreen** als eigenes Gerät für ein Tablet an der Wand: Termine, Aufgaben, Essensplan, Wetter und mehr groß für alle, im Kioskmodus ohne Einstellungen; Eltern legen Kacheln (Größe, Reihenfolge, Abhaken, Einkauf ergänzen, Bilder), Person, Design, Hintergrund und Nachtruhe in ihrer App fest. Mit Karte (auch auf alten Tablets), Anrufen, Stundenplan und jedem Bereich als eigener Kachel (z. B. Müllabfuhr, Familienrat, Kindermund, Smart-Home, Geburtstage, Countdowns). Kacheln rasten bündig ins Raster ein, kleine stapeln sich neben großen; Farbe von Uhr und Datum frei wählbar. Den Infoscreen gibt es auch im Browser (`/infoscreen`) für den PC mit Windows, Linux oder Mac – mit denselben Kacheln, Karte, Abhaken und Anrufen über das Mikrofon des PCs.
- **Wetter** als eigener Bereich: 48 Stunden, bis 16 Tage, Regenradar, Luftqualität und Pollen, UV, Wind, Luftdruck, Sonne und Mond. Dazu das Design **Wetter-Blau** für die ganze App.
- **Zettel-Scanner**: Elternbrief, Einladung oder Arzttermin abfotografieren; Datum, Uhrzeit und Ort werden auf dem Handy erkannt (offline) und als Termin oder Pinnwand-Notiz übernommen. **Kassenbon-Scanner** für das Haushaltsbuch.
- **Abos & Verträge** mit Kosten-Übersicht und Erinnerung vor der Kündigungsfrist; **Kleidergrößen** der Kinder zum Teilen; **Familien-Kochbuch** mit „Wer mag's?“ und Kochnotizen.
- **Zeitkapsel & Kindermund**: Kindersprüche sammeln, Briefe und Sprachnachrichten an ein Kind, die sich erst z. B. zum 18. Geburtstag öffnen.
- **Familienrat**: Abstimmungen für gemeinsame Entscheidungen. **Müllabfuhr** aus dem iCal-Link der Gemeinde mit Erinnerung am Vorabend, wer die Tonne rausstellt, auch für mehrere Wohnorte. **Smart-Home** über Home Assistant (Steckdosen, Licht, eigene Szenen auf einen Tipp, Automatik nach Ort wie „Licht an, wenn die erste Person heimkommt“).
- **Vorrat** mit Barcode-Scan und Haltbarkeit; was leer ist, landet automatisch auf der Einkaufsliste. **Einkaufsliste nach Läden** mit Nachricht beim Vorbeigehen.
- **Tagesablauf für Kinder** mit Bildern zum Abhaken (auch am Infoscreen) und **Abfahrten** von Bus und Bahn, Fahrplan per Foto vom Aushang.
- **Server-Zustand** für Eltern (Sicherung, Speicher, Home Assistant, Updates) und ein Befehl, der die Zugangsdaten des Servers neu erzeugt.
- **Vollständige Sicherung** aller Einträge (Kalender, Periodenkalender, Profilbilder, auf Wunsch Fotos) als JSON-Datei, Wiederherstellung in der App.
- **App-Updates über den eigenen Server**: `familyplaner-update` stellt die App aus dem Repository bereit, die Handys melden das Update und installieren es direkt in der App.
- **Mehrere Geräte pro Person**: weiteres Gerät per Code oder QR-Code verbinden; die Anmeldung bleibt dauerhaft bestehen.
- **Startseite frei gestalten:** Bereiche als Symbole (Standard), Liste, Kacheln, breit oder mit Inhalt – je Kachel wählbar, Reihenfolge und Farben frei. Rezept-Zutaten per Häkchen auf die Einkaufsliste, Rezept direkt aus dem Essensplan öffnen, Push-Meldung bei neuer App-Version.
- **Mitglieder entfernen ohne Datenverlust:** Stundenplan, Taschengeld, Termine, Kinderschutz-Regeln usw. bleiben erhalten und lassen sich einem anderen Mitglied (z. B. einem neuen Kind) zuweisen. Mitglieder lassen sich mit neuem Code **erneut einladen** (gleiche ID, z. B. für ein neues Handy). Endgültig löschen auf dem Server mit `familyplaner-admin remove-member <id> --daten-loeschen`; Chats und Medien bleiben.
- **Karte**: Wo ist wer? 3D- oder 2D-Ansicht, Satellitenbilder, Sicherheitszonen mit Meldung, Verlauf.
- **Kinder-Modus** mit großen Kacheln, Vorlesen und **SOS-Knopf** (Eltern benachrichtigen oder lauter Alarm), auch als **Widget** auf dem Startbildschirm.
- **Handy suchen**: lässt ein Familienhandy laut klingeln, auch wenn es lautlos ist.
- **Periodenkalender**: Vorhersage, fruchtbare Tage, Tagebuch, Analyse und Import aus anderen Apps. Nur für die Person selbst sichtbar, optional für den Partner freigegeben. Tag antippen: Periodenbeginn, Notiz, Periode bearbeiten.
- **Familienspiele**: Familien-Quiz, Strichmännchen, Tic-Tac-Toe, Vier in einer Reihe (auch gegen den Computer) und die Familieninsel (gemeinsam bauen, basteln, Bauernhof, ohne Verlierer). Alle spielen abwechselnd, mit Schwierigkeitsstufen, Punkten und Animationen.
- **Level & Sticker**: XP für erledigte Aufgaben und Spielsiege, Level 1 bis 100, Familien-Rangliste und ein Stickeralbum mit 1000 Stickern (10 je Level).
- **Eigener Hintergrund**: Farbe, Verlauf, eigenes Bild oder das aktuelle Wetter als realistischer Himmel. Wetter auf der Startseite als Kachel oder neben der Begrüßung, für heute, 3 Tage oder die Woche, mit oder ohne Animation.
- Pinnwand, Galerie (Fotos und Videos), Stundenplan, Fahrdienst, Ferien und Betreuung, Urlaub mit Packlisten, Medikamente und Arzttermine, Haushaltsbuch, Karten & Codes, Tickets & Fahrkarten (z. B. Deutschlandticket – das Kind sieht sein eigenes Ticket), Widgets.
- **Kindergeräte** (wie Family Link): Bildschirmzeit, Sperrzeiten, App-Freigaben, Sperren mit Anfrage per Push oder Eltern-PIN am Kindgerät, Ton/Lautlos/Klingeln/Sperren aus der Ferne und Live-Ansicht von Bildschirm oder Kamera nach Zustimmung des Kindes.
- **Rechte pro Mitglied**, geprüft auf dem Server. Sensible Daten werden verschlüsselt gespeichert.
- **Sofortige Benachrichtigungen** über einen eigenen ntfy-Dienst, ohne Google-Konto. App-Anrufe klingeln dank eigener Dauerverbindung auch bei gesperrtem Handy und geschlossener App, auch ohne ntfy.

## Screenshots

Alle Bilder zeigen die erfundene Beispielfamilie „Familie Muster“.

| Eltern | | | |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/start.png" width="180" alt="Startseite"> | <img src="docs/screenshots/aufgaben.png" width="180" alt="Aufgaben"> | <img src="docs/screenshots/einkaufsliste.png" width="180" alt="Einkaufsliste nach Kategorien"> | <img src="docs/screenshots/essensplan.png" width="180" alt="Essensplan"> |
| Startseite | Aufgaben | Einkaufsliste | Essensplan |
| <img src="docs/screenshots/kalender.png" width="180" alt="Kalender"> | <img src="docs/screenshots/karte-3d.png" width="180" alt="Karte"> | <img src="docs/screenshots/chat.png" width="180" alt="Chat"> | <img src="docs/screenshots/mehr.png" width="180" alt="Alle Bereiche"> |
| Kalender | Karte (3D) | Chat mit Anruf | Alle Bereiche |

| Kinder-Modus | |
|:-:|:-:|
| <img src="docs/screenshots/kind-start.png" width="180" alt="Startseite im Kinder-Modus"> | <img src="docs/screenshots/kind-einkaufsliste.png" width="180" alt="Einkaufsliste mit Bildern"> |
| Startseite mit SOS | Einkaufsliste mit Bildern |

## Aufbau

| Ordner    | Inhalt |
|-----------|--------|
| `shared/` | Gemeinsamer Kotlin-Code: Datenformate, Rollen, Rechte-Vorlagen, Einladungs-IDs |
| `server/` | Ktor-Server (Kotlin): Anmeldung, Einladungen, Rechte, Abgleich (`/sync`), WebSocket, Push, Anrufe |
| `app/`    | Android-App (Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, MapLibre, WebRTC) |
| `deploy/` | Docker Compose (PostgreSQL, Server, ntfy, Caddy/HTTPS); `deploy/native/` für die Installation ohne Docker |
| `docs/`   | Screenshots |

## Server installieren

Alle Serverbefehle, Pfade und Einstellungen mit und ohne Docker: [Serverbefehle.md](Serverbefehle.md).

Unterstützt: Debian 12/13, Ubuntu 22.04/24.04, Raspberry Pi OS (64 Bit). Du brauchst eine eigene Domain, die auf deinen Anschluss zeigt (z. B. per DynDNS), und die Ports 80 und 443 im Router.

**Ohne Docker (empfohlen):**

```bash
sudo apt install -y git
sudo git clone https://github.com/ReuschlerIT/Familyplaner.git /opt/familyplaner-src
cd /opt/familyplaner-src/deploy/native
sudo bash install.sh
```

Das Skript fragt Domain und E-Mail ab, installiert PostgreSQL, den Server (systemd), ntfy und Caddy und zeigt am Ende den **Einrichtungs-Code**. Läuft schon ein Reverse-Proxy mit HTTPS: `sudo FP_BEHIND_PROXY=1 bash install.sh` (siehe [Anleitung-HTTPS-Authelia.md](Anleitung-HTTPS-Authelia.md)).

**Mit Docker:** `cd deploy && sudo ./install.sh`, Details in der [Anleitung](Anleitung.md), Abschnitt 1.3.

Danach die App installieren, **„Neue Familie einrichten“** wählen, Server-Adresse und Einrichtungs-Code eingeben.

### Server aktualisieren (direkt von GitHub)

```bash
sudo familyplaner-update --repo https://github.com/ReuschlerIT/Familyplaner.git   # beim ersten Mal
sudo familyplaner-update                                                # danach
```

Der Befehl holt den neuesten Stand, sichert Datenbank und Daten nach `/var/backups/familyplaner`, baut den Server neu und startet ihn. Ein anderer Zweig: `--branch <name>`.

### Optional

- **Anrufe von unterwegs** (über mobile Daten): TURN-Server einrichten mit `sudo bash deploy/native/turn.sh`, siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md). Im selben WLAN geht es auch ohne.
- **Sicherung:** `deploy/native/backup.sh /ziel` täglich per Cron (Anleitung 1.9). Die Datei `data-key.txt` unbedingt mitsichern, sonst sind verschlüsselte Daten verloren.
- **Satellitenbilder** kommen standardmäßig von Esri World Imagery. Bitte deren Nutzungsbedingungen prüfen; abschalten mit `FP_MAP_SATELLITE=aus` (Docker: `MAP_SATELLITE=aus`).
- **Einfache Karte für alte Tablets** (Infoscreen ohne OpenGL ES 3) nutzt standardmäßig Esri World Street Map. Andere Kachelquelle (https, `{z}/{x}/{y}`) mit `FP_MAP_STREET_TILES` und `FP_MAP_STREET_ATTRIBUTION`.

## Entwickeln

Voraussetzung: JDK 17, Android SDK (Pfad in `local.properties`).

```powershell
.\gradlew :server:test :shared:test        # Tests
.\gradlew :server:run                      # Server lokal mit H2-Datenbank, Port 8080
.\gradlew :app:assembleDebug               # APK: app\build\outputs\apk\debug\app-debug.apk
.\gradlew :app:assembleDebug -Pfp.allAbis  # zusätzlich x86_64 für den Emulator
```

Im Android-Emulator ist der lokale Server unter `http://10.0.2.2:8080` erreichbar. Klartext-HTTP erlaubt die App nur in der Debug-Version und nur für lokale Adressen (`app/src/debug/res/xml/network_security_config.xml`; eigene LAN-Adresse dort eintragen).

## Datenschutz

- Keine Werbung, kein Tracking, keine Analyse-Dienste.
- Der Server spricht nur mit wenigen freien Diensten: Kartenkacheln (OpenFreeMap), Adresssuche (Nominatim/OpenStreetMap), Wetter, Schulferien (OpenHolidays), Bildersuche (Openverse), Rezeptvorschläge und auf Wunsch Satellitenbilder (Esri). Die einfache Infoscreen-Karte lädt Straßenkarten-Bilder von Esri, das Regenradar lädt Radarbilder direkt von RainViewer. Für den Vorrat schlägt der Server Barcodes bei Open Food Facts nach (nur die Nummer, abschaltbar), und der Server-Zustand prüft auf GitHub, ob eine neue Version da ist (abschaltbar). Die Handys laden Karten- und Satellitenkacheln direkt, alles andere läuft über euren Server.
- Positionen, Chats und Fotos liegen nur auf eurem Server. Sensible Bereiche (Codes, Haushaltsbuch, Gesundheit) werden mit AES-256-GCM verschlüsselt gespeichert.

## Lizenz

[MIT](LICENSE)
