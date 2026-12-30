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

Aktuelle Version: **0.33.0**. Was sich in welcher Version geändert hat, steht in [UPDATE.md](UPDATE.md).

### Startseite und Bedienung

- **Startseite frei gestalten:** Alle Bereiche und Einstellungen erscheinen als gleich große Symbol-Kacheln mit einzeiligem Namen, 4 nebeneinander, ohne Themen-Überschriften (abschaltbar). Je Kachel wählbar: nur Symbol, Liste, Kachel, breit oder mit Inhalt (z. B. heutige Termine, offene Aufgaben). Dazu 3 bis 6 Symbole je Zeile, Reihenfolge per Ziehen, eigene Farbe, Ausblenden. **Moderne Kacheln** mit Farbverlauf und bunten Symbolen; Intensität, Farbverlauf und Deckkraft mit Live-Vorschau einstellbar, klassische Kacheln weiter wählbar. Unter „Mehr“ ganz oben eigene **Favoriten** (abschaltbar) und „Zuletzt geöffnet“.
- **Suche** über alles: Bereiche, Einstellungen, Personen und Inhalte wie Termine, Rezepte, Einkauf, Chat-Nachrichten oder Geburtstage, direkt auf dem Handy. Unter „Mehr“ bringt „Zuletzt geöffnet“ oft Gebrauchtes nach oben.
- **Design:** hell, dunkel, wie das Handy oder **Wetter-Blau**, Akzentfarbe, Schriftgröße, eigener Hintergrund (Farbe, Verlauf, Foto oder das aktuelle Wetter als Himmel). Wetter auf der Startseite als Kachel oder neben der Begrüßung.
- **Startseite „Heute“ für Kinder:** Eltern wählen und ordnen Kacheln und Karten für jedes Kind.
- **Widgets** auf dem Startbildschirm, darunter ein **SOS-Widget**.

### Familienalltag

- **Kalender** (Monat, Woche, Tag, Liste) mit Farben pro Person; Kinder sehen nur, was sie sehen sollen. Tag antippen öffnet ein Fenster mit allen Terminen des Tages und „Neuer Termin“. **Import aus den Handy-Kalendern** (gehört dann allen Eltern, jederzeit wieder entfernbar). **Zettel-Scanner**: Elternbrief oder Arzttermin abfotografieren, Datum und Ort werden offline erkannt.
- **Aufgaben** mit Sternen als Belohnung, **Routinen** mit Erinnerung, **Tagesablauf für Kinder** mit Bildern zum Abhaken, **Countdowns** („Noch 12 × schlafen“).
- **Einkaufslisten:** beliebig viele mit eigenem Namen und **Mengen** („2 Stk. Zitronen“), dazu je Liste **Vorschläge** aus den dort am häufigsten eingegebenen Artikeln. Anzeige nach Kategorien, als einfache Liste oder **mit Bildern für Kinder**, auch **nach Läden** mit Hinweis beim Vorbeigehen. **Vorrat** mit Barcode-Scan und Haltbarkeit; was leer ist, landet auf der Liste.
- **Essensplan** mit Rezepten, Kochmodus, Familien-Kochbuch („Wer mag's?“), Essenswünschen der Kinder und Rezept-Import per Link. Zutaten **per Häkchen** auf die Einkaufsliste übernehmen; geplante Gerichte öffnen ihr Rezept direkt.
- **Pinnwand**, **Galerie** (Fotos und Videos), **Familienrat** mit Abstimmungen, **Zeitkapsel & Kindermund**.
- **Stundenplan**, **Fahrdienst**, **Ferien und Betreuung**, **Urlaub** mit Packlisten, **Geburtstage**, **Taschengeld**, **Wunschzettel**.
- **Müllabfuhr** aus dem iCal-Link der Gemeinde (oder ICS-Datei, mehrere Wohnorte) mit „Wer stellt raus?“ und Erinnerung am Vorabend.
- **Abfahrten** von Bus und Bahn: Fahrplan per Foto vom **ganzen Aushang** einlesen (Mo–Do, Freitag, Samstag, Sonntag/Feiertag werden erkannt).
- **Haushaltsbuch** mit Kassenbon-Scanner, **Abos & Verträge** mit Erinnerung vor der Kündigungsfrist, **Karten & Codes**, **Tickets & Fahrkarten** (z. B. Deutschlandticket, das Kind sieht sein eigenes), **Kleidergrößen**.
- **Gesundheit:** Medikamente mit Erinnerung, Arzttermine, Notfall-Infos mit Allergie-Warnung im Rezept.
- **Periodenkalender**: Vorhersage, fruchtbare Tage, Tagebuch, Analyse und Import. Nur für die Person selbst sichtbar, optional für den Partner freigegeben.
- **Wetter** als eigener Bereich: 48 Stunden, bis 16 Tage, Regenradar, Luftqualität und Pollen, UV, Wind, Sonne und Mond.
- **Smart-Home** über Home Assistant: Steckdosen, Licht, Szenen auf einen Tipp, Automatik nach Ort („Licht an, wenn die erste Person heimkommt“).

### Kommunikation und Sicherheit

- **Chat** mit Fotos, Sprachnachrichten, Dateien und Umfragen. Einmal geladene Bilder, Sprachnachrichten und Dateien bleiben auf dem Handy; die Liste der Benachrichtigungen ist auch offline da.
- **Babyfon:** Zwei Geräte per QR-Code koppeln, das Babygerät braucht kein Konto. Bis zu 6 benannte Räume pro Elternhandy, Vibration und Piepton einzeln schaltbar. Bei Geräuschen zeigt das Elternhandy Kamera und Ton, das Babygerät bleibt dunkel und stumm. Nach dem Verschmelzen auch ohne Internet über WLAN oder Bluetooth, Ende-zu-Ende verschlüsselt.
- **App-Anrufe** über WLAN oder mobile Daten, ohne Telefonnummer, mit Anrufbildschirm und Klingelton, auch über Bluetooth-Headset, bei gesperrtem Handy und geschlossener App. Anrufe erscheinen auch auf der Smartwatch. Kinder und Gäste rufen nur nach Freigabe an.
- **Karte:** Wo ist wer? 3D- oder 2D-Ansicht, Satellitenbilder, Sicherheitszonen mit Meldung, Verlauf, Status wie „ist auf dem Heimweg“. „Wer ist wo“ zeigt automatisch die Zone („📍 ist in der Schule“) oder „🚶 Unterwegs“.
- **SOS-Knopf** im Kinder-Modus (Eltern benachrichtigen oder lauter Alarm) und **Handy suchen** (klingelt auch bei lautlos).
- **Sofortige Benachrichtigungen** über einen eigenen ntfy-Dienst, ohne Google-Konto, mit Ruhezeiten und Einstellungen je Art.

### Kinder

- **Kinder-Modus** mit großen Kacheln, Vorlesen und SOS-Knopf.
- **Level & Sticker:** XP für erledigte Aufgaben und Spielsiege, Level 1 bis 100, Familien-Rangliste und ein Stickeralbum mit 1000 Stickern.
- **Familienspiele:** Familien-Quiz (rund 9.700 Fragen, jede Runde wählt eine andere Person die Kategorie), Strichmännchen, Tic-Tac-Toe, Vier in einer Reihe, Mühle, Dame, **Zahlen-Rommé** (2–4 Personen, Steine per Ziehen legen, für den nächsten Zug vormerken und live zusehen, was die anderen auslegen), **Sudoku** (alle lösen dasselbe Rätsel gleichzeitig) **Wahrheit oder Pflicht** (familienfreundliche Karten) **Würfelglück** (fünf Würfel, 13 Felder), **Malen & Raten** (live zusehen und raten), **Schatzsuche auf See** (Schiffe und Truhen finden), **Familien-Paare** (mit Standardmotiven oder eigenen Fotos), **Stadt, Land, Fluss** (Kategorien wählbar), **Wortsuche** (Buchstaben im Raster verbinden), **Raus mit dir!** (Würfel-Laufspiel in 3D, Farbe wählbar), **Labyrinth-Rennen**, **Schätz-Duell**, **Entweder – Oder**, **Geheimwort** (wer blufft?), **Kartenstapel** (Farbe auf Farbe, Zahl auf Zahl) und **Foto-Rätsel** (Fotos aus der eigenen Galerie erkennen). Brettspiele, Kartenstapel, Raus mit dir!, Schatzsuche und Rommé auch gegen den Computer (Leicht, Mittel, Schwer). Wer an der Reihe ist, bekommt ein **„Du bist dran!“**-Signal; beendete Spiele lassen sich gesammelt löschen. Alle Familienspiele gibt es im Querformat als Vollbild.
- **Arcade:** **Schlangen-Party** (alle aus der Familie live auf einem Spielfeld, dazu Computer-Schlangen), **Blocksturz** (Fallsteine-Puzzle), **Flipper** (Neon-Flipper), **Turmbau** (Blöcke stapeln), **Zahlenschieber** (gleiche Zahlen verdoppeln) und **Schiebepuzzle** (farbige Zahlen oder ein Foto aus der Galerie, drei Größen), jeweils mit Familien-Bestenliste.
- **Spiele-Tablet:** Ein Tablet, das mit dem Profil einer Person verknüpft ist, aber nur die Familienspiele zeigt. Alles andere sperrt der Server.
- **Haustier** (3D-Tierwelt): Jede Person adoptiert ein Tierbaby (Schaf, Äffchen, Katze, Hund, Ente, Erdmännchen, Häschen, Pinguin, Faultier, Schildkröte, Elefant; jede Art einmal je Familie), das in 6 Monaten vom Baby zum weisen Senior heranwächst und sich eine Woche später verabschiedet. Danach darf ein neues einziehen. Ein drehbarer 3D-Garten im Vollbild, hochkant und quer: Tier antippen, die Kamera folgt; mit zwei Fingern bis zur Draufsicht kippen.
  - Füttern (mit Futterauswahl), Pflegen, im Nest schlafen legen und Leckerlis geben nur beim eigenen Tier; Leckerlis gibt es für erledigte Aufgaben und geschaffte Wochen-Quests.
  - Andere Tiere besuchen, winken und zusammen das Ball-Spiel spielen bringt Herzen; ab 80 Herzen können zwei erwachsene Tiere mit Zustimmung beider Seiten ein **Hybrid-Baby** bekommen.
  - Familien-Challenge „Futter-Regen“, **wöchentliche Familien-Quests**, **Erinnerungsfotos** (auch automatisch bei Einzug, Geburt und neuer Lebensstufe), Album und Hybrid-Album.
  - Benachrichtigungen bei Hunger oder Müdigkeit des eigenen Tiers, Hybrid-Anfragen, neuen Tieren und Quests. Der Garten läuft offline auf dem Handy.
- **Kindergeräte** (wie Family Link), in zwei Varianten: normal eingerichtet oder als Geräteeigentümer mit harten Sperren. Siehe [Kindergeraete.md](Kindergeraete.md).
  - Bildschirmzeit je Tag, Sperrzeiten, Freigabe einzelner Apps (erlaubt, mit Zeitlimit, gesperrt, **gesperrt mit PIN**, immer erlaubt), neue Apps erst nach Freigabe;
  - Anfragen des Kindes per Push („mehr Zeit“, „App freigeben“), Freigabe am Kindgerät mit **Eltern-PIN**;
  - aus der Ferne: Ton, Vibration, Lautlos, Lautstärke, Klingeln, Nachricht und **Bildschirm sperren**, bis die Eltern-PIN eingegeben wird (als Geräteeigentümer ohne Systemtasten und Power-Menü);
  - Live-Ansicht von Bildschirm oder Kamera nur nach Zustimmung des Kindes;
  - als Geräteeigentümer zusätzlich: keine App-Installation, kein Deinstallieren, kein Zurücksetzen, Kamera aus. Updates des Familyplaners installieren sich trotzdem von selbst;
  - **Kinder-Startseite** (eigener Launcher, abschaltbar): Uhrzeit, Inhalt nach Wahl des Kindes, nur freigegebene Apps (per Gedrückthalten verschiebbar), Favoritenleiste mit bis zu 5 Apps, Notruf 112/110 und SOS-Knopf nach Wahl der Eltern;
  - Kinder-Startseite mit eigenem **Hintergrundbild**; Apps lassen sich dort ausblenden oder in die Leiste legen;
  - Eltern-PIN-Freigabe für 1 Min. bis 2 Std., von den Eltern jederzeit vorzeitig beendbar („Kinderschutz wieder aktivieren“);
  - **mehrere Geräte pro Kind** mit demselben Konto, auf Wunsch mit **eigenen Regeln pro Gerät** (z. B. Tablet zu Hause: andere Bildschirmzeit, Chat aus).

### Infoscreen

- **Wand-Tablet** als eigenes Gerät im Kioskmodus, ohne Einstellungen am Tablet: Termine, Aufgaben, Essensplan, Einkauf, Wetter, Karte, Stundenplan, Anrufe und **jeder Bereich als eigene Kachel**.
- Eltern legen in ihrer App fest: Kacheln (Größe, Reihenfolge, Abhaken, Einkauf ergänzen), Person, Design, Hintergrund, Nachtruhe und Bewegungsmelder aus Home Assistant.
- **Im Browser** (`/infoscreen`) für PC mit Windows, Linux oder Mac, mit denselben Kacheln, Karte, Abhaken und Anrufen.
- **Digitaler Bilderrahmen** als zweite Anzeige: Fotos und Videos aus Galerie-Alben mit Übergängen (Überblenden, Schieben, Zoomen, Schwenk, Drehen), Uhr, Datum und Familienname bleiben stehen. Hochformat-Fotos ganz mit weichgezeichnetem Rand. Videos neuer Handys (H.265) wandelt ein Elternhandy im WLAN beim Laden für ältere Tablets um. **Ordner vom Handy** (z. B. Kamera) lassen sich als Album freigeben und gleichen sich selbst ab.
- **Vollbild-Uhr** in 37 Stilen (digital, Klappzahlen, Buchstabenfeld, Bahnhof, Kinderuhr …) mit wählbarer Hintergrundfarbe, auf Wunsch mit Sekunden, Datum und Wetter-Icon, immer oder zu festen Zeiten.
- **Verbinden ohne Kamera:** Der Infoscreen zeigt einen QR-Code, ein Elternhandy im selben Heimnetz scannt ihn.
- **Status** in der Eltern-App: verbunden oder getrennt, IP-Adresse, zuletzt gesehen und App-Version.
- **Fernsteuern:** Eltern starten oder aktualisieren die App am Tablet aus der Ferne, auch wenn sie dort geschlossen ist, und schalten das **Display aus und an**. Der **Nachtmodus** macht das zu festen Zeiten.

### Familie und Server

- **Rechte pro Mitglied** (Aus, Lesen, Schreiben je Bereich, auch einzeln für Tagesablauf, Routinen, Zettel-Scanner und Level & Sticker; Liste A–Z oder wie in der App sortierbar), geprüft auf dem Server; sensible Daten werden verschlüsselt gespeichert.
- **Einladen** per Code oder QR-Code, **mehrere Geräte pro Person**, dauerhaft angemeldet. Ein Mitglied lässt sich mit neuem Code **erneut einladen**, z. B. für ein neues Handy. Es behält seine ID, alle Einträge bleiben.
- **Mitglieder entfernen ohne Datenverlust:** Stundenplan, Taschengeld, Termine, Kinderschutz-Regeln usw. bleiben erhalten und lassen sich einem anderen Mitglied zuweisen. Endgültig löschen auf dem Server mit `familyplaner-admin remove-member <id> --daten-loeschen`.
- **App-Updates über den eigenen Server:** `familyplaner-update` stellt die neue App bereit. Alle Geräte laden sie im WLAN **von selbst** und installieren sie, sobald niemand die App benutzt: ab Android 12 und mit Geräteverwaltung ohne Rückfrage, auf älteren Geräten mit einem Tipp. Google Play Protect kann zusätzlich nachfragen.
- **Server-Zustand** für Eltern (Sicherung, Speicher, CPU- und RAM-Auslastung, Home Assistant). **Server-Update direkt aus der App**, mit Rückfrage, ob Fotos und Videos mitgesichert werden.
- **Vollständige Sicherung** aller Einträge als JSON-Datei, Wiederherstellung in der App; dazu die Server-Sicherung mit `backup.sh` (z. B. täglich per Cron), wahlweise ohne Fotos und Videos.

## Screenshots

Alle Bilder zeigen die erfundene Beispielfamilie „Familie Muster“.

| Eltern | | | |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/start.png" width="180" alt="Startseite"> | <img src="docs/screenshots/aufgaben.png" width="180" alt="Aufgaben"> | <img src="docs/screenshots/einkaufsliste.png" width="180" alt="Einkaufsliste nach Kategorien"> | <img src="docs/screenshots/essensplan.png" width="180" alt="Essensplan"> |
| Startseite | Aufgaben | Einkaufsliste | Essensplan |
| <img src="docs/screenshots/kalender.png" width="180" alt="Kalender"> | <img src="docs/screenshots/karte-3d.png" width="180" alt="Karte"> | <img src="docs/screenshots/chat.png" width="180" alt="Chat"> | <img src="docs/screenshots/mehr.png" width="180" alt="Alle Bereiche"> |
| Kalender | Karte (3D) mit Zonen | Familienchat | Alle Bereiche |

| Kinder-Modus und Spiele | | | |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/kind-start.png" width="180" alt="Startseite im Kinder-Modus"> | <img src="docs/screenshots/kind-einkaufsliste.png" width="180" alt="Einkaufsliste mit Bildern"> | <img src="docs/screenshots/spiele.png" width="180" alt="Familienspiele"> | <img src="docs/screenshots/tierwelt.png" width="180" alt="Haustier: 3D-Garten mit Tierkarte"> |
| Startseite mit Level und Stickern | Einkaufsliste mit Bildern | Familienspiele | Haustier (3D) |

## Aufbau

| Ordner    | Inhalt |
|-----------|--------|
| `shared/` | Gemeinsamer Kotlin-Code: Datenformate, Rollen, Rechte-Vorlagen, Einladungs-IDs |
| `server/` | Ktor-Server (Kotlin): Anmeldung, Einladungen, Rechte, Abgleich (`/sync`), WebSocket, Push, Anrufe |
| `app/`    | Android-App (Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, MapLibre, WebRTC) |
| `deploy/` | Docker Compose (PostgreSQL, Server, ntfy, Caddy/HTTPS); `deploy/native/` für die Installation ohne Docker |
| `docs/`   | Screenshots, Konzept und Vorschau der 3D-Tierwelt |
| `deploy/apk/` | Fertige App (`Familyplaner.apk`) und `info.json`, aus denen `familyplaner-update` das App-Update bereitstellt |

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
sudo familyplaner-update                                                # danach (fragt, ob Fotos/Videos mitgesichert werden)
sudo familyplaner-update --nomedia                                      # Sicherung ohne Fotos und Videos
sudo familyplaner-update --media                                        # Sicherung mit Medien, ohne Nachfrage
```

Der Befehl holt den neuesten Stand, sichert Datenbank und Daten nach `/var/backups/familyplaner`, baut den Server neu, startet ihn und stellt die neue App bereit. Die Handys bekommen danach eine Benachrichtigung; Kindergeräte und Infoscreens installieren das Update selbst. Ein anderer Zweig: `--branch <name>`.

### Optional

- **Anrufe von unterwegs** (über mobile Daten): TURN-Server einrichten mit `sudo bash deploy/native/turn.sh`, siehe [Anleitung-Anrufe.md](Anleitung-Anrufe.md). Im selben WLAN geht es auch ohne.
- **Sicherung:** `deploy/native/backup.sh /ziel` täglich per Cron (Anleitung 1.9); `backup.sh --nomedia /ziel` lässt Fotos und Videos aus. Die Datei `data-key.txt` unbedingt mitsichern, sonst sind verschlüsselte Daten verloren.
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
- Wählt ihr Wunschmärkte, lädt der Server die öffentlichen Angebotsseiten von Aldi Nord und Penny. Eure Einkaufsliste wird dabei nicht übertragen, der Abgleich läuft auf dem Handy.
- Positionen, Chats und Fotos liegen nur auf eurem Server. Sensible Bereiche (Codes, Haushaltsbuch, Gesundheit) werden mit AES-256-GCM verschlüsselt gespeichert.

## Lizenz

[MIT](LICENSE). Die Produktfotos sind gemeinfrei (Public Domain oder CC0), Quellen in [docs/produktfotos.md](docs/produktfotos.md).

Die 3D-Tierwelt enthält [three.js](https://threejs.org) 0.147 (MIT-Lizenz) in `app/src/main/assets/petworld/`.
