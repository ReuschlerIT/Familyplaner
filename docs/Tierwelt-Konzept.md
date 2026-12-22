# Konzept: 3D-Tierwelt (Familien-Haustiere)

Stand: 22.12.2026 · Status: **Grundlage umgesetzt in 0.18.0** (siehe Abschnitt 16) · Bereich in der App: *Mehr → Familienspiele → 3D-Tierwelt*
Interaktive Vorschau: `docs/Tierwelt-Vorschau.html` (Three.js, im Browser öffnen)

> **Name:** In der App heißt das Spiel **„3D-Tierwelt“** (oder „Familien-Tierwelt“). „Tamagotchi“ ist eine geschützte Marke und wird weder als Name noch als Logo oder Optik verwendet. Die Tiere sind eigene, einfache Figuren.

## 1. Idee in einem Satz

Jedes Familienmitglied hat **ein eigenes Tier**. Es wächst über **10 echte Jahre** vom Baby zum weisen Senior heran. Alle Tiere wohnen zusammen in einem **3D-Garten**. Gepflegt wird das eigene Tier. Die anderen besucht man, winkt ihnen oder spielt mit ihnen. Freundschaften lassen Herzen wachsen. Wer im Alltag **Aufgaben erledigt**, verdient Leckerlis.

## 2. Grundregeln

| Regel | Umsetzung |
|---|---|
| Ein Tier je Mitglied | Eindeutiger DB-Index `(family_id, owner_member_id)` |
| Jede Tierart nur einmal je Familie | Eindeutiger DB-Index `(family_id, species)`. Belegte Arten zeigen Avatar und Namen des Besitzers. |
| Nur Besitzende pflegen | Füttern, Waschen, Schlafenlegen und Umbenennen nur durch `owner_member_id`. Bei Hybrid-Babys dürfen beide Besitzende. |
| Andere dürfen besuchen | Winken, zum Spielen einladen und Fotos machen darf jede Person mit Modulrecht `GAMES`. |
| Kein Sterben | Vernachlässigte Tiere werden traurig und schläfrig, aber nie krank oder tot. Das ist familien- und kinderfreundlich. Nach Pflege sind sie sofort wieder fröhlich. |
| Keine Echtgeld-Käufe | Leckerlis gibt es nur durch Pflege, Aufgaben und Quests. |

Tierpool (11 Arten): Schaf, Äffchen, Katze, Hund, Ente, Erdmännchen, Häschen, Pinguin, Faultier, Schildkröte, Elefant.
Hat eine Familie mehr als 11 Mitglieder, bekommen die übrigen ein Hybrid-Baby oder warten, bis eine Art frei wird (z. B. wenn ein Mitglied die Familie verlässt).

## 3. Altern in Echtzeit (10 Jahre)

Das Alter wird **nicht hochgezählt**, sondern aus `born_at` (Serverzeit) berechnet. So gibt es keinen Cronjob und keine Abweichung zwischen Geräten.

| Stufe | Alter | Aussehen / Verhalten |
|---|---|---|
| 🍼 Baby | 0 – 3 Monate | klein (45 %), großer Kopf, schläft viel, tapsig |
| 🧸 Kleinkind | 3 – 12 Monate | 60 %, hüpft, neugierig |
| 🎧 Teenager | 1 – 3 Jahre | 80 %, eigensinnig, Accessoire (Mütze, Kopfhörer) |
| 💼 Erwachsen | 3 – 8 Jahre | 100 %, ruhig, kann Hybrid-Babys bekommen |
| 🦉 Weiser Senior | 8 – 10 Jahre | graues Fell oder Gefieder, Brille, langsamer, gibt „Weisheiten“ (Tipps) |
| 🌟 Legende | ab 10 Jahren | bleibt als Senior im Garten und bekommt einen Ehrenplatz im Album. Danach darf man auf Wunsch ein neues Baby derselben Art beginnen. |

Funktion (in `shared`, testbar): `PetWorld.stage(bornAt, now)` und `PetWorld.ageLabel(...)`.

## 4. Pflegezustand

Vier Werte von 0 bis 100: **Hunger, Sauberkeit, Spaß, Energie**. Gespeichert werden nur der letzte Wert und der Zeitpunkt (`*_at`). Den aktuellen Wert rechnet man faul aus: `wert(now) = max(0, wert_at − rate × stunden)`.

- Raten pro Stunde, damit es zum Alltag passt: Hunger −4, Sauberkeit −2, Spaß −3, Energie −2 (nachts von 21 bis 7 Uhr halb so schnell).
- Stimmung = gewichteter Mittelwert, angezeigt als Gesichtsausdruck und Körperhaltung.
- Aktionen (nur Besitzende): Füttern (+35 Hunger, kostet 1 Leckerli ab dem 4. Mal am Tag), Waschen (+40 Sauberkeit), Spielen (+30 Spaß, −10 Energie), Schlafen (Energie füllt sich in 30 Minuten).
- Push-Hinweis höchstens 1× täglich, wenn ein Wert unter 20 fällt, z. B. „Minka hat Hunger 🐟“. Er lässt sich abschalten und kommt nie in den Ruhezeiten.

## 5. Herzen und Beziehungen

- **Herz-Level** (0–100) je Tier-Paar, gespeichert in `pet_relations(pet_a, pet_b)` mit `a < b`.
- **Miteinander spielen:** A lädt B ein, B nimmt an (in der App oder automatisch, wenn B offen ist). Beide Tiere spielen eine kurze Animation, das Herz-Level steigt um 5. Pro Paar zählt das höchstens 3× am Tag.
- **Winken / Besuchen:** +1 Herz, höchstens 1× am Tag pro Paar.
- **Familien-Challenge geschafft:** +3 Herzen für alle Paare, die mitgemacht haben.
- Stufen: 💛 Bekannte (0–29), 🧡 Freunde (30–59), ❤️ Beste Freunde (60–79), 💞 Seelenverwandt (80–100).

## 6. Hybrid-Babys

- Voraussetzung: zwei **erwachsene** Tiere, Herz-Level ≥ 80 und Zustimmung **beider** Besitzender (zweistufig: Antrag und Annahme).
- Das Baby ist eine Mischung. Kopf und Ohren kommen von Tier A, Körper und Schwanz von Tier B, die Fellfarbe ist gemischt. Der Name ist ein Kofferwort-Vorschlag (z. B. Katze × Hund = „Kund“) und lässt sich ändern.
- **Gemeinsame Pflege:** `pet_owners` enthält beide. Beide dürfen füttern und pflegen.
- Hybrid-Babys belegen **keine** Art im Pool. Je Paar gibt es höchstens 1 Hybrid in 12 Monaten, je Familie höchstens 6 gleichzeitig.
- Sie altern wie alle anderen (eigenes `born_at`) und kommen ins **Hybrid-Album**.

## 7. Später hinzukommende Mitglieder (Onboarding)

1. Beim ersten Öffnen der Tierwelt erscheint der Auswahlbildschirm. Freie Arten sind farbig, belegte Arten grau mit 🔒 und dem Avatar des Besitzers.
2. Art wählen, Namen geben, bestätigen. Der Server reserviert die Art atomar. Ist jemand schneller, kommt der Hinweis „Gerade vergeben – bitte eine andere Art wählen“.
3. Animation: Das Baby wird mit einem Körbchen in den Garten getragen. Alle anderen Tiere kommen und begrüßen es.
4. Benachrichtigung an die Familie: „🐣 Neu in der Tierwelt: Pingo (Pinguin) von Jonas“. Dazu startet die Quest **„Begrüßt Pingo“**: Jedes Tier, das in 7 Tagen winkt, bekommt +2 Leckerlis.
5. Kinderkonten mit Elternfreigabe: Die Reservierung wird sofort gemacht, der Name muss bestätigt werden (wie bei anderen Kinder-Einträgen).

## 8. Synergie mit Aufgaben und Terminen

Belohnungen bucht der **Server**, nicht die App. So kann niemand schummeln. Sie landen im Leckerli-Konto (`pet_wallet`).

| Ereignis im Familyplaner | Belohnung |
|---|---|
| Aufgabe erledigt (durch die zuständige Person) | +2 Leckerlis, bei Kindern +3 |
| Routine-Schritt / Tagesroutine komplett | +1 / +3 |
| Einkaufsartikel abgehakt | +1 (max. 5 am Tag) |
| Termin mit Teilnahme bestätigt | +1 |
| Belohnungssystem-Punkte (vorhanden) | Eltern können „Tierwelt-Leckerlis“ als Belohnung anbieten |
| Familien-Quest erfüllt | Sonderpreis (Accessoire, Gartendeko) |

Umsetzung: Im `SyncService` gibt es nach dem Speichern einen Hook `PetRewards.onRecord(caller, type, old, new)`. Er erkennt z. B. bei `TASK`, dass `done` von false auf true wechselt, und bucht mit Tageslimit und ohne Doppelbuchung (Index auf `source_record_id, reason`).

## 9. Extras

- **Familien-Quests** (wöchentlich, automatisch erzeugt): „Gemeinsam 20 Aufgaben erledigen“, „Jedes Tier einmal besucht“, „3 Challenges gespielt“. Der Fortschritt wird für alle sichtbar als Balken im Garten angezeigt.
- **Hybrid-Album:** Galerie aller Hybrid-Babys mit Eltern-Tieren, Geburtsdatum und Fotos.
- **Erinnerungsfotos:** Ein „📸“-Button macht einen Screenshot der 3D-Szene. Er wird wie Pinnwand-Fotos auf dem eigenen Server gespeichert (`media`) und im Tier-Tagebuch angezeigt. Automatische Fotos gibt es bei jedem Stufenwechsel („Pingo ist jetzt Teenager!“).
- **Gartendeko:** Mit Quest-Preisen schmücken alle gemeinsam den Garten (Bank, Schaukel, Teich, Lichterkette).

## 10. Familien-Challenges (3D-Minispiele)

Kurze kooperative Runden von 30 bis 60 Sekunden, bei denen jede Person mit dem eigenen Tier mitmacht. Es zählt die Summe der Familie, kein Gegeneinander:

1. **Futter-Regen:** Beeren fallen in den Garten, antippen zum Fangen. Ziel: gemeinsam 50 Beeren.
2. **Teich-Staffel:** Tiere laufen nacheinander um den Teich. Jede Person tippt im Takt, um zu sprinten.
3. **Verstecken:** Ein Tier versteckt sich (Gerät der suchenden Person), die anderen raten den Ort aus 5 Verstecken.
4. **Gartenfest:** An Geburtstagen (aus dem Kalender) schmücken alle Tiere den Garten und es gibt Konfetti.

Synchronisiert wird über den vorhandenen Spiele-Mechanismus (`GameData`, neuer `GameKind.PET_CHALLENGE`). Jede Person meldet ihr Teilergebnis, ähnlich wie beim Sudoku (alle gleichzeitig, nur der eigene Eintrag). Der Server prüft Obergrenzen.

## 11. Server: Tabellen (Flyway `V<n>__pet_world.sql`)

```sql
CREATE TABLE pets (
  id            UUID PRIMARY KEY,
  family_id     UUID NOT NULL REFERENCES families(id) ON DELETE CASCADE,
  species       TEXT NOT NULL,                 -- 'sheep','monkey','cat',…; bei Hybriden 'hybrid'
  name          TEXT NOT NULL,
  born_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
  hybrid_of     UUID[] NULL,                   -- Eltern-Tiere bei Hybriden
  look          JSONB NOT NULL DEFAULT '{}',   -- Farben, Accessoires, Hybrid-Mischung
  hunger NUMERIC NOT NULL DEFAULT 80,  hunger_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  clean  NUMERIC NOT NULL DEFAULT 80,  clean_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  fun    NUMERIC NOT NULL DEFAULT 80,  fun_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  energy NUMERIC NOT NULL DEFAULT 80,  energy_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  retired_at    TIMESTAMPTZ NULL
);
-- Jede Art nur einmal je Familie (Hybride ausgenommen, Legenden zählen nicht mehr)
CREATE UNIQUE INDEX pets_species_once ON pets(family_id, species) WHERE species <> 'hybrid' AND retired_at IS NULL;

CREATE TABLE pet_owners (
  pet_id    UUID REFERENCES pets(id) ON DELETE CASCADE,
  member_id UUID REFERENCES members(id) ON DELETE CASCADE,
  PRIMARY KEY (pet_id, member_id)
);
-- Ein eigenes (Nicht-Hybrid-)Tier je Mitglied: geprüft im Service (Partial Index über Join nicht möglich)

CREATE TABLE pet_relations (
  family_id UUID NOT NULL, pet_a UUID NOT NULL, pet_b UUID NOT NULL,   -- pet_a < pet_b
  hearts INT NOT NULL DEFAULT 0, updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (pet_a, pet_b)
);

CREATE TABLE pet_events (            -- Tagebuch, Limits und Doppelbuchungs-Schutz
  id BIGSERIAL PRIMARY KEY, family_id UUID NOT NULL, pet_id UUID NULL, member_id UUID NULL,
  kind TEXT NOT NULL,                -- feed, wash, play, wave, reward, stage, hybrid_request, …
  source_id TEXT NULL,               -- z. B. Aufgaben-ID bei Belohnungen
  data JSONB NOT NULL DEFAULT '{}', at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX pet_events_reward_once ON pet_events(member_id, kind, source_id) WHERE source_id IS NOT NULL;

CREATE TABLE pet_wallet (member_id UUID PRIMARY KEY, family_id UUID NOT NULL, treats INT NOT NULL DEFAULT 0);

CREATE TABLE pet_quests (
  id UUID PRIMARY KEY, family_id UUID NOT NULL, kind TEXT NOT NULL, goal INT NOT NULL,
  progress INT NOT NULL DEFAULT 0, starts_at TIMESTAMPTZ NOT NULL, ends_at TIMESTAMPTZ NOT NULL, done_at TIMESTAMPTZ NULL
);

CREATE TABLE pet_photos (
  id UUID PRIMARY KEY, family_id UUID NOT NULL, pet_id UUID NOT NULL REFERENCES pets(id) ON DELETE CASCADE,
  media_id UUID NOT NULL, caption TEXT NOT NULL DEFAULT '', taken_by UUID NOT NULL, at TIMESTAMPTZ NOT NULL DEFAULT now()
);
```

Familien-Zugehörigkeit wird wie überall über `caller.familyId` erzwungen. Jede Abfrage filtert nach `family_id`.

## 12. Server: Endpunkte (`/api/pets`, mit JWT, Modulrecht `GAMES`)

| Methode & Pfad | Wer | Zweck |
|---|---|---|
| `GET /api/pets` | alle | Garten: alle Tiere (mit berechneten Werten und Stufe), Beziehungen, Quests, eigenes Leckerli-Konto |
| `GET /api/pets/species` | alle | Pool mit Status `free` / `taken` (+ `ownerMemberId`) |
| `POST /api/pets/claim` `{species, name}` | Mitglied ohne Tier | Art reservieren und Baby anlegen. 409 `species_taken`, 409 `already_has_pet` |
| `POST /api/pets/{id}/care` `{action: feed\|wash\|play\|sleep}` | nur Besitzende | Pflege, gibt neuen Zustand zurück; 403 `not_owner` |
| `PATCH /api/pets/{id}` `{name?, look?}` | nur Besitzende | Umbenennen, Accessoires |
| `POST /api/pets/{id}/wave` | alle außer Besitzende | Winken (+1 Herz, Limit) |
| `POST /api/pets/{id}/invite` `{withPetId}` | Besitzende von `withPetId` | Spiel-Einladung → Push an Besitzende von `{id}` |
| `POST /api/pets/invites/{inviteId}/accept` | Eingeladene | Spiel starten (+5 Herzen beiden) |
| `POST /api/pets/hybrid` `{petA, petB}` | Besitzende von A | Hybrid-Antrag (prüft Erwachsen + Herz ≥ 80 + Limits) |
| `POST /api/pets/hybrid/{requestId}/accept` | Besitzende von B | Hybrid-Baby entsteht, beide werden Besitzende |
| `GET /api/pets/album` | alle | Hybrid-Album und Erinnerungsfotos |
| `POST /api/pets/{id}/photo` (multipart) | alle | Erinnerungsfoto speichern (wie Pinnwand-Medien) |
| `GET /api/pets/quests` | alle | aktuelle Familien-Quests mit Fortschritt |

Echtzeit: Änderungen gehen über den vorhandenen WebSocket-/Sync-Hinweis an alle Geräte der Familie (`changed: pets`), die Geräte laden dann `GET /api/pets` neu.

Alternative ohne neue Endpunkte: Tiere als Sync-Records (`RecordTypes.PET`) mit Serverprüfung in `PetRules.validate` (wie `Games.validate`). Wegen der atomaren Art-Reservierung, der Belohnungsbuchung und der Limits sind **eigene Endpunkte mit Tabellen** hier aber sauberer. Die App speichert den Garten-Stand nur als Cache in Room.

## 13. App (Android)

- **3D-Darstellung:** [SceneView](https://github.com/SceneView/sceneview-android) (Compose-Wrapper um Googles Filament) mit glTF-Modellen. Dazu kommen weiche Schatten (Shadow Maps), eine Kamera mit Wischen/Zoomen und Tippen auf ein Tier zur Auswahl.
- **Modelle:** eigene einfache Low-Poly-Tiere (wie in der Vorschau) oder CC0-Modelle (z. B. Quaternius-Tierpakete, Lizenz vorher prüfen). Je Stufe gibt es dasselbe Modell mit anderer Skalierung und anderen Proportionen (Morph Targets: Kopf/Körper-Verhältnis) plus Accessoires als eigene Knoten.
- **Schwächere Geräte** (z. B. das Kinder-Handy, Tablet SM-T560): Schatten aus, weniger Deko, 30 fps. Ohne OpenGL ES 3 gibt es eine 2D-Ansicht mit denselben Daten.
- **Bildschirme:** Garten (Startansicht) · Tier-Karte (Werte, Stufe, Zeitstrahl, Aktionen) · Auswahl (Onboarding) · Hybrid-Antrag und Album · Challenges · Quests.
- **Infoscreen:** optionale Kachel „Tierwelt“ mit dem Garten in Ruhe-Animation.

## 14. Datenschutz

- Alles bleibt auf dem eigenen Server der Familie. Erinnerungsfotos sind Screenshots der 3D-Szene, keine Kamerafotos.
- Keine Werbung, keine Käufe, keine externen Dienste.
- Kinder sehen nur ihre Familie. Einladungen und Hybrid-Anträge an Kinder brauchen keine Daten außerhalb der Familie.

## 15. Umsetzung in Schritten

1. **0.18 – Grundlage:** Tabellen, `claim`/`care`, Altern, Garten in 3D, Onboarding, Push bei Hunger.
2. **0.19 – Miteinander:** Winken, Einladen, Herzen, Belohnungen aus Aufgaben/Routinen, Leckerli-Konto.
3. **0.20 – Extras:** Hybrid-Babys und Album, Erinnerungsfotos, Familien-Quests, erste Challenge (Futter-Regen).
4. **Danach:** weitere Challenges, Gartendeko, Infoscreen-Kachel.

Tests: `PetWorld` (Stufen, Verfall, Herz-Limits, Hybrid-Regeln) in `shared` als Unit-Tests. Endpunkte mit Ktor-`testApplication` testen: Art doppelt reservieren → 409, fremdes Tier füttern → 403, Belohnung doppelt → nur einmal.

## 16. Umsetzung in 0.18.0 (abweichend vom Plan oben)

- Statt eigener Tabellen und Endpunkte nutzt 0.18.0 die vorhandenen Datensätze: `pet`, `pet_relation` (ID aus beiden Tier-IDs) und `pet_request`. Der Server prüft sie in `SyncService` mit `PetWorld.check*`. So ist keine Datenbank-Änderung nötig, und Offline-Betrieb und Abgleich funktionieren wie bei allen Modulen.
- Der 3D-Garten ist eine Three.js-Seite in den App-Assets (WebView, offline) statt SceneView.
- Leckerlis werden aus erledigten Aufgaben berechnet (2 je Aufgabe), nicht gebucht.
- 0.18.1: Erinnerungsfotos (Bild aus dem Garten im Datensatz `pet_photo`), Album, Hybrid-Album, Wochen-Quests (`pet_quest`, je Person eigener Zähler), Benachrichtigungen für Hunger/Müdigkeit, Hybrid-Anfragen und Quests.
- Offen: weitere Challenges, Infoscreen-Kachel.
