# Familyplaner – Kindergeräte verwalten (ab Version 0.13.0)

Mit **Kindergeräte** verwalten Eltern die Handys und Tablets ihrer Kinder, ähnlich wie mit Google Family Link, aber über euren eigenen Familien-Server:

- Bildschirmzeit pro Tag, Sperrzeiten (Schlafenszeit, Schule …), Regeln je App.
- Sperren und Freigeben, Extra-Zeit, Anfragen der Kinder per Push.
- Freigabe persönlich am Kindgerät mit der **Eltern-PIN**.
- Fernsteuerung: Ton an, Vibration, Lautlos, Lautstärke, Klingeln, Bildschirm sperren, Nachricht.
- Live-Ansicht von Bildschirm oder Kamera, **nur mit Zustimmung des Kindes**.

Es gibt **zwei Varianten**. Beide nutzen dieselbe App und dieselbe Verwaltung in der Eltern-App. Ihr könnt später von Variante 1 auf Variante 2 wechseln.

| | **Variante 1: Normal** (ohne Zurücksetzen) | **Variante 2: Geräteeigentümer** (Device Owner) |
|---|---|---|
| Aufwand | 10 Minuten am Kindgerät | Kindgerät zurücksetzen, PC mit `adb` nötig, ca. 45 Minuten |
| Daten auf dem Kindgerät | bleiben erhalten | werden gelöscht (vorher sichern) |
| Bildschirmzeit, Sperrzeiten, App-Regeln | ✅ (Sperrbildschirm legt sich über die App) | ✅ zusätzlich werden gesperrte Apps von Android **pausiert** (grau, lassen sich gar nicht öffnen) |
| Anfrage per Push, Eltern-PIN | ✅ | ✅ |
| Ton, Lautlos, Klingeln, Nachricht, Sperren, Live-Ansicht | ✅ | ✅ |
| Kind kann den Schutz abschalten | ja, über die Android-Einstellungen (Eltern bekommen eine Warnung) | deutlich schwerer |
| Familyplaner deinstallieren | möglich, nachdem der Geräteadministrator abgeschaltet wurde | **gesperrt** |
| Abgesicherter Modus / Zurücksetzen über die Einstellungen | möglich | **gesperrt** (abschaltbar) |
| Apps installieren verbieten | – | ✅ (wahlweise) |
| Kamera ganz ausschalten | – | ✅ (wahlweise) |
| Geeignet für | jüngere Kinder, schneller Einstieg, Geräte mit vielen Daten | ältere Kinder, neue oder frisch zurückgesetzte Geräte |

> Tipp: Mit Variante 1 anfangen. Wenn das Kind den Schutz umgeht, später auf Variante 2 umstellen (siehe Teil E).

---

## Inhalt

- [Teil A – Voraussetzungen](#teil-a--voraussetzungen)
- [Teil B – Vorbereitung in der Eltern-App (beide Varianten)](#teil-b--vorbereitung-in-der-eltern-app-beide-varianten)
- [Teil C – Variante 1: Normal einrichten](#teil-c--variante-1-normal-einrichten)
- [Teil D – Variante 2: Als Geräteeigentümer einrichten](#teil-d--variante-2-als-geräteeigentümer-einrichten)
- [Teil E – Wechsel, Pause und Entfernen](#teil-e--wechsel-pause-und-entfernen)
- [Teil F – Täglich verwalten (Eltern-App)](#teil-f--täglich-verwalten-eltern-app)
- [Teil G – So erlebt es das Kind](#teil-g--so-erlebt-es-das-kind)
- [Teil H – Live-Ansicht und Datenschutz](#teil-h--live-ansicht-und-datenschutz)
- [Teil I – Benachrichtigungen an die Eltern](#teil-i--benachrichtigungen-an-die-eltern)
- [Teil J – Probleme und Lösungen](#teil-j--probleme-und-lösungen)
- [Teil K – Grenzen](#teil-k--grenzen)
- [Teil L – Alles per adb (beide Varianten)](#teil-l--alles-per-adb-beide-varianten)

---

## Teil A – Voraussetzungen

1. **Server ab 0.13.0.** Nach dem Update prüfen:
   ```bash
   curl -s https://<eure-domain>/api/v1/health
   ```
   In der Antwort muss `"version":"0.13.0"` (oder neuer) stehen. Server aktualisieren: siehe [Serverbefehle.md](Serverbefehle.md), Abschnitt 7.
2. **App ab 0.13.0** auf allen Eltern-Handys und auf dem Kindgerät.
3. Das Kind ist **Mitglied der Familie mit der Rolle „Kind“** (*Mehr → Familie → Mitglied einladen*). Jedes Kind braucht ein eigenes Mitglied; teilen sich Geschwister ein Gerät, gelten die Regeln des Kindes, das dort angemeldet ist.
4. Das Kindgerät hat **Android 8 oder neuer**. Ab Android 13 ist ein Zusatzschritt nötig („Eingeschränkte Einstellungen“, siehe C.4).
5. Das Kindgerät ist **mit dem Kind angemeldet**, nicht mit einem Elternteil. Kinderschutz wirkt nur für das angemeldete Mitglied.
6. Für Variante 2 zusätzlich: ein **PC mit `adb`** (Android Platform Tools) und ein USB-Kabel.

> Google Family Link und der Familyplaner-Kinderschutz sollten **nicht gleichzeitig** Apps sperren, sonst widersprechen sich Sperren und Zeiten. Ist das Kind bei Family Link beaufsichtigt, müsst ihr dort ggf. erst die Installation von Apps aus unbekannten Quellen erlauben.

---

## Teil B – Vorbereitung in der Eltern-App (beide Varianten)

### B.1 Eltern-PIN festlegen (einmal für die ganze Familie)

1. Eltern-App öffnen → **Mehr → Gesundheit & Sicherheit → Kindergeräte** (oder in der Suche „Kindergeräte“ / „Bildschirmzeit“ eingeben).
2. **Eltern-PIN** antippen.
3. PIN mit **4 bis 8 Ziffern** zweimal eingeben.
4. Darunter festlegen, wie lange eine PIN-Freigabe standardmäßig gilt (15 Min., 30 Min., 1 Std., 2 Std.).
5. **Speichern**.

Gut zu wissen:

- Die PIN gilt für alle Kinder und kann von jedem Elternteil geändert werden.
- Sie wird **nur als Hash** auf eurem Server gespeichert. Kein Handy, auch kein Eltern-Handy, bekommt sie zurück; die Prüfung macht der Server.
- PIN vergessen? Einfach eine neue festlegen (leer lassen = alte behalten). **PIN entfernen** schaltet die PIN-Freigabe am Kindgerät ab.
- Wählt eine PIN, die das Kind nicht kennt und nicht erraten kann (kein Geburtstag, nicht `1234`).

### B.2 Kinderschutz für ein Kind einschalten

1. In **Kindergeräte** das Kind antippen.
2. **Kinderschutz einschalten**. Voreingestellt sind 2 Stunden pro Tag und die Schlafenszeit 20–7 Uhr.
3. Unter **Zeiten** und **Apps** nach Wunsch anpassen (siehe Teil F). Das geht auch später.

Solange sich das Kindgerät noch nicht gemeldet hat, steht in der Übersicht „Das Kindgerät hat sich noch nicht gemeldet“. Weiter mit Teil C oder Teil D.

---

## Teil C – Variante 1: Normal einrichten

Dauer: ca. 10 Minuten. Am besten gemeinsam mit dem Kind, damit es weiß, was passiert.

### C.1 App installieren und als Kind anmelden

1. Am Kindgerät im Browser die APK laden (z. B. `https://github.com/ReuschlerIT/Familyplaner/raw/main/deploy/apk/Familyplaner.apk` oder über euren Server) und installieren. Android fragt einmal, ob der Browser Apps installieren darf → erlauben, danach kann die Erlaubnis wieder entzogen werden.
2. Familyplaner öffnen und **mit dem Konto des Kindes** anmelden (Einladungscode bzw. QR-Code aus *Mehr → Familie*).
3. **Benachrichtigungen erlauben**, wenn gefragt. Ohne sie gibt es keine Warnung „Noch 5 Minuten“, keine Antworten auf Anfragen und keine Anfrage zur Live-Ansicht.

### C.2 Einrichtung am Kindgerät

Am Kindgerät **Kindergeräte → Mein Handy** öffnen. Unten steht **Einrichtung** mit fünf Punkten. Jeden Punkt antippen; ein ✅ zeigt, dass er erledigt ist.

| Punkt | Wozu | Was am Gerät zu tun ist |
|---|---|---|
| **Bedienungshilfe „Familyplaner Kinderschutz“** | Erkennt sofort, welche App geöffnet wird, und legt bei Bedarf den Sperrbildschirm darüber. Liest **keine** Bildschirminhalte und keine Eingaben. | In der Liste *Installierte Apps / Heruntergeladene Apps* → „Familyplaner Kinderschutz“ → einschalten → bestätigen. Geht das nicht: C.4. |
| **Nutzungszugriff** | Misst die Bildschirmzeit (aus Androids eigener Nutzungsstatistik). | Familyplaner in der Liste antippen → „Zugriff auf Nutzungsdaten zulassen“. |
| **Geräteadministrator** | Schaltet bei **Bildschirm sperren** den Bildschirm aus und ist eine Hürde gegen das Abschalten/Deinstallieren. Die Sperre mit Eltern-PIN (ab 0.14.1) wirkt auch ohne ihn, dann bleibt der Bildschirm an. | „Diese App zur Geräteverwaltung aktivieren“ bestätigen. |
| **Bitte-nicht-stören-Zugriff** | Damit **Lautlos** geht. Ohne ihn schaltet „Lautlos“ nur auf Vibration. | Familyplaner einschalten → zulassen. |
| **Über anderen Apps einblenden** | Damit der Sperrbildschirm sofort erscheint. | Schalter einschalten. |

Danach zurück in den Familyplaner. Die Haken aktualisieren sich beim Zurückkehren.

> Mit einem PC geht das auch ohne Tippen am Kindgerät: alle Rechte auf einmal per `adb`, siehe [Teil L](#teil-l--alles-per-adb-beide-varianten).

### C.3 Akku-Optimierung ausnehmen (wichtig)

Sonst legt Android den Familyplaner schlafen, Befehle kommen verspätet an und Zeiten werden nicht geprüft.

- Startseite des Familyplaners: Hinweis **Ausnehmen** antippen, oder *Einstellungen → Apps → Familyplaner → Akku → Nicht eingeschränkt*.
- **Samsung:** zusätzlich *Einstellungen → Akku → Hintergrundnutzungslimits*: Familyplaner darf nicht unter „Schlafende Apps“ / „Tief schlafende Apps“ stehen.
- **Xiaomi / Redmi / POCO:** *Einstellungen → Apps → Familyplaner → Autostart* an, *Akkusparmodus → Keine Einschränkungen*.
- **Huawei / Honor:** *Akku → App-Start → Familyplaner → manuell verwalten*, alle drei Schalter an.
- **Motorola:** *Einstellungen → Apps → Familyplaner → Akku → Nicht eingeschränkt*.

### C.4 Android 13 und neuer: „Eingeschränkte Einstellung“

Bei Apps, die nicht aus dem Play Store kommen, sperrt Android die Bedienungshilfe zuerst („Eingeschränkte Einstellung – aus Sicherheitsgründen ist diese Einstellung derzeit nicht verfügbar“). So wird sie freigeschaltet:

1. Einmal versuchen, die Bedienungshilfe einzuschalten (damit Android die Meldung zeigt).
2. *Einstellungen → Apps → Familyplaner* öffnen (oder in **Mein Handy** auf **App-Einstellungen öffnen** tippen).
3. Oben rechts **⋮** → **Eingeschränkte Einstellungen zulassen** → mit der Bildschirmsperre des Geräts bestätigen.
4. Bedienungshilfe erneut einschalten.

Wird der Punkt ⋮ nicht angezeigt, erst Schritt 1 wiederholen.

### C.5 Prüfen in der Eltern-App

1. Eltern-App → **Kindergeräte** → Kind → Reiter **Mehr** → *Schutz auf dem Kindgerät*. Alle Punkte außer „Geräteeigentümer“ sollten ✅ zeigen.
2. Reiter **Gerät** → **Status jetzt aktualisieren**. Nach einigen Sekunden steht in der Übersicht „Stand gerade eben“ und unter *Apps* erscheint die App-Liste des Kindgeräts.
3. Testweise **Jetzt sperren** → am Kindgerät erscheint der Sperrbildschirm. Danach **Entsperren**.

### C.6 Kind sperrt sich selbst aus? Sicherung gegen Abschalten

In Variante 1 kann ein Kind mit Wissen die Bedienungshilfe, den Nutzungszugriff oder den Geräteadministrator wieder ausschalten. Dann:

- Ihr bekommt die Benachrichtigung **„⚠️ Kinderschutz bei <Name> eingeschränkt“**, sobald das Gerät sich meldet.
- Beim Abschalten des Geräteadministrators zeigt Android dem Kind vorher den Hinweis, dass Mama und Papa Bescheid bekommen.
- Zusätzlich hilft eine **App-Sperre für die Einstellungen-App** mit einem Code, den nur Eltern kennen. Manche Hersteller bieten das an (z. B. Xiaomi *App-Sperre*, Huawei *App-Sperre*). Die zuverlässige Lösung ist Variante 2.

---

## Teil D – Variante 2: Als Geräteeigentümer einrichten

Als **Geräteeigentümer** (Device Owner) bekommt der Familyplaner von Android die Rechte einer Firmen-Geräteverwaltung. Das geht nur auf einem **frisch zurückgesetzten Gerät**, **bevor** ein Konto (Google, Samsung, Xiaomi …) angemeldet wird.

> ⚠️ Das Zurücksetzen löscht **alles** auf dem Kindgerät. Vorher Fotos, Chats (z. B. WhatsApp-Sicherung) und Spielstände sichern.

### D.1 Vorbereitung am PC

1. **Android Platform Tools** installieren (enthält `adb`): von der offiziellen Android-Entwicklerseite herunterladen und entpacken, oder unter Windows `winget install Google.PlatformTools`.
2. Die APK auf den PC laden: `deploy/apk/Familyplaner.apk` aus dem Repository (oder von GitHub).
3. Prüfen, dass `adb` läuft:
   ```powershell
   adb version
   ```

### D.2 Kindgerät zurücksetzen und ohne Konto einrichten

1. Kindgerät: *Einstellungen → System → Zurücksetzen → Alle Daten löschen (Auslieferungszustand)*.
   Wurde dort ein Google-Konto verwendet, fragt das Gerät nach dem Neustart evtl. dieses Konto ab (Diebstahlschutz) – Zugangsdaten bereithalten.
2. Im Einrichtungsassistenten:
   - WLAN verbinden ist in Ordnung.
   - **Google-Konto: „Überspringen“** bzw. „Später einrichten“.
   - **Samsung-/Xiaomi-/Huawei-Konto ebenfalls überspringen.**
   - Bildschirmsperre (PIN/Muster) für das Kind einrichten ist in Ordnung.
3. Einrichtung abschließen, bis der Startbildschirm erscheint.

### D.3 USB-Debugging einschalten

1. *Einstellungen → Über das Telefon* → **7× auf „Build-Nummer“** tippen (bei Xiaomi „MIUI-/HyperOS-Version“, bei Samsung *Softwareinformationen → Buildnummer*). „Sie sind jetzt Entwickler“.
2. *Einstellungen → System → Entwickleroptionen* → **USB-Debugging** einschalten.
   Bei Xiaomi zusätzlich **„USB-Debugging (Sicherheitseinstellungen)“** und „Über USB installieren“.
3. Kindgerät per USB mit dem PC verbinden. Am Kindgerät **„USB-Debugging zulassen?“** → *Zulassen*.
4. Am PC prüfen:
   ```powershell
   adb devices
   ```
   Das Gerät muss mit `device` (nicht `unauthorized`) erscheinen. Ist **mehr als ein** Gerät angeschlossen, die anderen abziehen oder bei jedem Befehl `-s <seriennummer>` ergänzen.

### D.4 Familyplaner installieren und zum Geräteeigentümer machen

1. APK installieren (Pfad anpassen):
   ```powershell
   adb install "C:\Pfad\zu\Familyplaner.apk"
   ```
2. Geräteeigentümer setzen. Die APK aus dem Repository ist eine **Debug-Version** (Paketname mit `.debug`):
   ```powershell
   adb shell dpm set-device-owner de.reuschlerit.familyplaner.debug/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
   ```
   Nur wenn ihr eine selbst signierte **Release-Version** installiert habt (siehe [Serverbefehle.md](Serverbefehle.md), Abschnitt 14):
   ```powershell
   adb shell dpm set-device-owner de.reuschlerit.familyplaner/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
   ```
   Erfolg: `Success: Device owner set to package …`.
3. Prüfen:
   ```powershell
   adb shell dpm list-owners
   ```

Typische Fehlermeldungen:

| Meldung | Ursache | Lösung |
|---|---|---|
| `Not allowed to set the device owner because there are already some accounts on the device` | Ein Konto ist angemeldet (auch Samsung-/Xiaomi-Konto, manchmal WhatsApp/Telegram als Konto). | Unter *Einstellungen → Konten* alle Konten entfernen und erneut versuchen; sonst zurücksetzen (D.2). |
| `Not allowed to set the device owner because there are already several users on the device` | Zweiter Benutzer, Gastmodus, „Sicherer Ordner“ (Samsung) oder „Zweiter Bereich“ (Xiaomi). | Diese entfernen bzw. zurücksetzen. |
| `Trying to set the device owner, but device owner is already set` | Schon eingerichtet (z. B. früher als Infoscreen). | `adb shell dpm list-owners` prüfen; ist es der Familyplaner, ist nichts zu tun. Mit D.5 weitermachen. |
| Nach dem Öffnen des Familyplaners ist der Geräteeigentümer wieder weg | Fehler bis 0.13.1 (die App gab die Verwaltung beim Start ab). | App auf 0.13.2 oder neuer aktualisieren (`adb install -r …`), dann `set-device-owner` erneut. |
| `Unknown admin` / `ComponentInfo… not found` | Paketname passt nicht zur installierten Version. | Die andere Variante des Befehls (mit bzw. ohne `.debug`) nehmen. |
| `java.lang.SecurityException: Neither user … nor current process has android.permission.MANAGE_DEVICE_ADMINS` | Bei manchen Xiaomi-Geräten. | „USB-Debugging (Sicherheitseinstellungen)“ einschalten (D.3) und erneut. |

### D.5 Gerät fertig einrichten

1. Jetzt dürfen **Konten** angemeldet werden (Google-Konto des Kindes für den Play Store usw.).
2. **USB-Debugging wieder ausschalten** (*Entwickleroptionen* → aus), damit das Kind nicht per PC eingreifen kann. Wer ganz sicher gehen will: Entwickleroptionen komplett ausschalten.
3. Familyplaner öffnen, **als Kind anmelden** (nicht als Infoscreen-Gerät – sonst startet der Kiosk-Modus).
4. Weiter wie in Variante 1: **C.1 Schritt 3**, **C.2** (Einrichtung), **C.3** (Akku), **C.5** (Prüfen).
   - In **Mein Handy** steht unten „✅ Als Geräteeigentümer eingerichtet“.
   - Die Bedienungshilfe bleibt trotzdem empfehlenswert: Sie zeigt den Sperrbildschirm sofort beim Öffnen einer App und den Grund. Ohne sie werden gesperrte Apps nur pausiert (Android zeigt „App pausiert“).
   - Die „Eingeschränkte Einstellung“ (C.4) entfällt meist, weil Geräteeigentümer-Apps nicht eingeschränkt werden.
   - Schneller: Solange das Kabel noch steckt, alle Rechte per `adb` setzen ([Teil L](#teil-l--alles-per-adb-beide-varianten), L.3) und **erst danach** USB-Debugging ausschalten.

### D.6 Harte Sperren einstellen

Eltern-App → **Kindergeräte** → Kind → Reiter **Mehr** → **Nur als Geräteeigentümer**:

| Schalter | Wirkung | Standard |
|---|---|---|
| **Familyplaner nicht deinstallierbar** | Familyplaner lässt sich nicht deinstallieren oder deaktivieren. | an |
| **Kein abgesicherter Modus / Zurücksetzen** | Kein Neustart im abgesicherten Modus, kein Zurücksetzen über die Einstellungen. (Zurücksetzen über die Tasten im Recovery bleibt technisch möglich, löscht dann aber alles.) | an |
| **Keine Apps installieren** | Weder Play Store noch APK-Dateien können Apps installieren. Zum Installieren kurz ausschalten. | aus |
| **Kamera ausschalten** | Alle Kamera-Apps sind gesperrt. Die Live-Ansicht der Kamera geht dann auch nicht. | aus |

Außerdem werden in dieser Variante **gesperrte Apps** (App-Regel „Gesperrt“, Sperrzeit, Zeit aufgebraucht, „Jetzt sperren“) von Android **pausiert**: Ihr Symbol wird grau und sie lassen sich nicht öffnen. Apps auf *Immer erlaubt*, Telefon und Familyplaner bleiben nutzbar. Sobald die Sperre endet, hebt der Familyplaner die Pause automatisch auf (spätestens nach 30 Sekunden).

---

### Kinder-Startseite (ab 0.14.7, nur Geräteeigentümer)

- Eltern-App → Kindergeräte → Kind → **Gerät** → *Nur als Geräteeigentümer* → **„Familyplaner-Launcher als Startseite“**.
- Das Kindgerät wechselt sofort auf die Kinder-Startseite: Uhrzeit, Restzeit, Aufgaben, Familyplaner, Telefon, nur erlaubte Apps, Notruf 112/110.
- Technisch: Der Familyplaner aktiviert seinen Startseiten-Eintrag und setzt ihn per Geräteverwaltung als bevorzugte Startseite (`addPersistentPreferredActivity`). Ausschalten entfernt das wieder.
- Log: `adb logcat -s FPGuard` zeigt „Kinder-Startseite an/aus“.

### Zweites Gerät mit eigenen Regeln (ab 0.15.1)

- Zweitgerät (z. B. Tablet) mit demselben Konto anmelden: *Geräte* → „Weiteres Gerät für …“. Danach dort die Kinderschutz-Einrichtung wie beim Handy (Geräteeigentümer für den Kinderlauncher).
- *Kindergeräte* → Kind → „+ Eigene Regeln für ein Gerät“: eigene Zeiten, Apps, Startseite und begrenzte Bereiche nur für dieses Gerät.
- Ohne eigene Regeln gilt für jedes Gerät, was unter „Alle Geräte“ eingestellt ist.

### Kinder-Startseite: Hintergrund und Ausblenden (ab 0.14.9)

- Uhr gedrückt halten → *Startseite anpassen*: Hintergrundbild, Standard-Hintergrund, Inhalt, ausgeblendete Apps wieder einblenden.
- App gedrückt halten und ohne Ziehen loslassen → *Ausblenden* oder *In die Leiste unten legen*.
- SOS nur als roter Knopf.

### Kinder-Startseite anpassen (ab 0.14.8)

- Das Kind verschiebt Apps per Gedrückthalten und kann bis zu 5 Lieblings-Apps in die Leiste unten ziehen.
- Das Feld unter der Uhr gedrückt halten: Inhalt wählen (Bildschirmzeit, Wo ist …?, Mein Status, Aufgaben, Abholen, Essen, Anrufen, Karte).
- Eltern schalten unter *Gerät* die Notruf-Knöpfe 112/110 aus oder ein und den SOS-Knopf ein.

### Eltern-PIN-Freigabe vorzeitig beenden (ab 0.14.7)

- Kindergeräte → Kind → Übersicht → **„Kinderschutz wieder aktivieren (Freigabe beenden)“**. Wirkt in wenigen Sekunden (Push). PIN-Freigaben gibt es ab 0.14.7 auch für 1, 5 und 10 Minuten.

### „Immer erlaubt“ und Notruf auf dem Sperrbildschirm (ab 0.14.6)

- Was auf dem Sperrbildschirm nutzbar ist, legt ihr fest: Apps mit **„Immer erlaubt“** erscheinen dort als Knöpfe und dürfen trotz Sperre laufen (Geräteeigentümer: im Sperrmodus freigeschaltet).
- **Notruf 112 und Polizei 110** sind immer da, dazu die Telefon-App.
- Einstellungen nicht auf „Immer erlaubt“ stellen, wenn die Sperre dicht sein soll.

### Regeln kommen nicht oder verspätet an (0.14.5)

- Änderungen weckt der Server per Push (ntfy). ntfy muss am Kindgerät laufen und darf nicht akku-optimiert sein.
- Kontrolle: `adb logcat -s FPGuard` – nach einer Änderung in der Eltern-App erscheint innerhalb weniger Sekunden „Regeln erhalten: …“, bei Befehlen „Befehl LOCK_SCREEN“ usw.
- Sperrzeiten und „Gesperrt“ wirken ab 0.14.5 wie die Bildschirmsperre: Sperrbildschirm über allem, Tasten aus, Entsperren mit Eltern-PIN für eine gewählte Zeit.
- „Jetzt sperren“ in der Übersicht sperrt ab 0.14.5 den Bildschirm wie *Gerät → Bildschirm → Sperren* (Eltern-PIN nötig).
- Bis 0.14.4 galt die App *Einstellungen* als Launcher und wurde trotz „Immer erlaubt“ gesperrt – behoben in 0.14.5.

### Apps bleiben trotz Freigabe gesperrt (behoben in 0.14.4)

- Bis 0.14.3 konnten angehaltene Apps (z. B. Einstellungen) gesperrt bleiben, obwohl sie freigegeben oder per Eltern-PIN entsperrt waren – erkennbar an „App nicht verfügbar“ und grauem Symbol.
- Ab 0.14.4 gibt der Familyplaner sie automatisch frei. Prüfen per adb, z. B. für die Einstellungen: `adb shell dumpsys package com.android.settings | grep "User 0:"` – maßgeblich ist die **erste** Zeile (`suspended=false` = frei). Weitere Zeilen mit `suspended=true` gehören bei vorinstallierten Apps zur ausgeblendeten Werkskopie und sind ohne Bedeutung.
- Was der Kinderschutz anhält oder freigibt, steht im Log: `adb logcat -s FPGuard`.

### App „Gesperrt mit PIN“ (ab 0.14.3)

- Eltern-App → Kindergeräte → Kind → **Apps** → App antippen → **Gesperrt mit PIN**.
- Am Kindgerät öffnet sich beim Start der App der Sperrbildschirm. Nach **🔑 Eltern-PIN eingeben** ist die App für 15 Min. bis 2 Std. nutzbar (Auswahl im PIN-Dialog), danach wieder gesperrt.
- Die PIN ist die Eltern-PIN unter *Kindergeräte → Eltern-PIN*; dort lässt sie sich jederzeit ändern. Zum Prüfen braucht das Kindgerät Internet.

### Bildschirm sperren mit Eltern-PIN (ab 0.14.1)

- Eltern-App → Kindergeräte → Kind → **Gerät** → **Sperren**.
- Das Kindgerät schaltet den Bildschirm aus (mit Geräteadministrator). Entsperrt das Kind die Android-Sperre, erscheint sofort der Familyplaner-Sperrbildschirm über allen Apps, auch über „Immer erlaubt“-Apps.
- **Entsperren:** am Kindgerät **🔑 Eltern-PIN eingeben** → *Entsperren*, oder in der Eltern-App **Entsperren** bzw. eine Bitte „Entsperren“ des Kindes annehmen. Die PIN hebt die Sperre ganz auf, ohne Zeitlimit.
- Erreichbar bleiben: Telefon und Notruf sowie der Familyplaner selbst (SOS, Anrufe zu den Eltern).
- Die Sperre gilt auch, wenn der Kinderschutz pausiert ist. Sie braucht die Bedienungshilfe „Familyplaner Kinderschutz“ und „Über anderen Apps einblenden“.
- **Variante 2 (Geräteeigentümer, ab 0.14.3):** Der Sperrbildschirm überlagert alles. Home, Übersicht, Zurück, Statusleiste, Benachrichtigungen, Lautstärke- und andere Tasten sind ohne Wirkung. Der Powerknopf schaltet nur das Display an und aus; das Power-Menü (Neustart, Ausschalten) per langem Druck ist abgeschaltet. Nur die Telefon-App für Notrufe bleibt erreichbar.
- **Variante 1:** Die Benachrichtigungsleiste wird sofort wieder geschlossen (ab Android 12), Systemtasten und Power-Menü kann Android dort aber nicht sperren.

> **Updates bei „Keine Apps installieren“:** Ab 0.14.1 hebt der Familyplaner die Sperre nur für sein eigenes Update kurz auf (höchstens 3 Minuten). Ab 0.14.2 lädt und installiert das Kindgerät (Variante 2) neue Versionen vom Server **von selbst**, ohne Tippen. Bis 0.14.0 blockierte die Sperre auch das eigene Update. Für den Sprung von 0.14.0 oder älter den Schalter deshalb einmal aus- und nach dem Update wieder einschalten.

## Teil E – Wechsel, Pause und Entfernen

| Was | So geht's |
|---|---|
| **Von Variante 1 auf 2 wechseln** | Daten sichern, dann Teil D komplett. Die Regeln in der Eltern-App bleiben erhalten (sie hängen am Kind, nicht am Gerät). |
| **Neues Gerät für das Kind** | *Mehr → Familie → Familienmitglieder* → beim Kind **Erneut einladen** (QR-Symbol, „Bisherige Geräte abmelden“ an). Auf dem neuen Gerät mit dem Code beitreten (Namen leer lassen) – das Kind behält seine ID, die Regeln gelten sofort. Dann Teil C bzw. D durchgehen. |
| **Kinderschutz kurz pausieren** (Urlaub, Krankheit) | Eltern-App → Kind → **Mehr → Kinderschutz aktiv** aus. Keine Sperren und Limits mehr; Befehle (Ton, Nachricht, Live) gehen weiter. Wieder einschalten = alles wie vorher. Bei Variante 2 werden dabei auch alle harten Sperren und Pausen aufgehoben. |
| **Eine Freigabe vorzeitig beenden** | Übersicht → **Freigabe beenden**. |
| **Kinderschutz an einem Gerät ganz entfernen (Variante 1)** | Eltern-App: Kinderschutz pausieren. Am Kindgerät Bedienungshilfe, Nutzungszugriff und Geräteadministrator ausschalten. |
| **Geräteeigentümer entfernen (Variante 2)** | Eltern-App: Kinderschutz pausieren (hebt alle harten Sperren auf), dann das Kindgerät zurücksetzen. Ein Geräteeigentümer lässt sich bei normalen Apps nur durch Zurücksetzen entfernen. |
| **Kind ist aus der Familie raus** | Mitglied entfernen (*Mehr → Familie* oder `familyplaner-admin remove-member`, siehe [Serverbefehle.md](Serverbefehle.md)). Vorher Kinderschutz pausieren, sonst bleiben bei Variante 2 Pausen bestehen, bis das Gerät zurückgesetzt wird. Die Regeln bleiben gespeichert (ab 0.13.1). |
| **Regeln eines entfernten Kindes für ein neues Kind übernehmen** | *Mehr → Familie → Daten ehemaliger Mitglieder* → altes Kind → **Zuweisen …** → neues Kind, „Kindergeräte: Regeln“ angekreuzt lassen. Hat das neue Kind schon Regeln, **Vorhandenes ersetzen** einschalten. |

---

## Teil F – Täglich verwalten (Eltern-App)

**Kindergeräte** zeigt alle Kinder mit heutiger Nutzung, Akku, letztem Stand und einer Zahl für offene Anfragen. 🔒 = gerade gesperrt, ⚠️ = Schutz nicht vollständig eingerichtet. Ein Kind antippen öffnet fünf Reiter:

### Übersicht

- **Heute:** genutzte Zeit, Tageslimit, Balken und Zustand: ✅ Freigegeben · 🔒 Gesperrt · 🌙 Sperrzeit bis … · ⏳ Zeit aufgebraucht · 🔓 Frei bis …
- **Jetzt sperren / Entsperren** – sperrt alles außer Telefon, Familyplaner und *Immer erlaubt*.
- **+15 / +30 / +60 Min.** – Extra-Zeit nur für heute.
- **Freigabe beenden** – erscheint während einer PIN- oder Anfrage-Freigabe.
- **Anfragen:** Dauer wählen (15 Min. bis 2 Std.; bei einer App-Anfrage auch **Dauerhaft** = App wird auf *Erlaubt* gestellt) → **Erlauben** oder **Ablehnen**. Das Kind bekommt die Antwort als Benachrichtigung. Hat ein Elternteil entschieden, ist die Anfrage für alle erledigt.
- **Heute genutzt:** Apps mit Nutzungszeit, **Letzte Entscheidungen**.

### Zeiten

- **Bildschirmzeit pro Tag**, getrennt für **Montag–Freitag** und **Samstag & Sonntag**. Schalter aus = unbegrenzt.
  Gezählt werden alle Apps außer Familyplaner, Telefon und Apps auf *Immer erlaubt*.
- **Sperrzeiten:** Vorlagen *Schlafenszeit* (20–7 Uhr), *Schule*, *Essenszeit* oder **+ Eigene**. Eine Sperrzeit antippen zum Ändern (Name, von–bis, Wochentage). Geht „bis“ vor „von“ (z. B. 21:00–06:30), läuft sie über Mitternacht und zählt zum Starttag.
- **Speichern** nicht vergessen.

### Apps

- Liste der installierten Apps des Kindgeräts mit heutiger Nutzung (kommt mit dem nächsten Statusbericht; ggf. *Gerät → Status jetzt aktualisieren*).
- App antippen und wählen:
  - **Erlaubt** – zählt zur Bildschirmzeit.
  - **Begrenzt** – eigenes Tageslimit (5 Min. bis 4 Std.), zusätzlich zur Bildschirmzeit.
  - **Gesperrt** – lässt sich nicht öffnen.
  - **Immer erlaubt** – auch bei Sperre und Sperrzeit, zählt nicht zur Zeit (z. B. Lern-Apps, Navigation, Bus & Bahn).
- **Neue Apps erst freigeben:** Neu installierte Apps bleiben gesperrt, bis ihr sie erlaubt. Das Kind kann sie direkt vom Sperrbildschirm aus anfragen.

### Gerät

| Knopf | Was am Kindgerät passiert | Voraussetzung |
|---|---|---|
| **Ton an** | Klingelmodus normal | – |
| **Vibration** | Nur Vibration | – |
| **Lautlos** | Lautlos | Bitte-nicht-stören-Zugriff (sonst Vibration) |
| **Lautstärke** (Regler + „setzen“) | Klingel-/Medienlautstärke in % | – |
| **Klingeln** | 30 Sek. laut über den Weckerton, auch bei lautlos; „Stopp“ in der Benachrichtigung | – |
| **Sperren** | Bildschirm geht aus, Entsperren mit der normalen Gerätesperre | Geräteadministrator |
| **Nachricht** | Vollbild-Nachricht „Nachricht von …“ mit OK | Benachrichtigungen |
| **Bildschirm / Kamera hinten / Kamera vorne** | Live-Ansicht (Teil H) | Zustimmung des Kindes |
| **Status jetzt aktualisieren** | Gerät meldet Nutzung, Apps, Akku, Ton, Schutzstatus | – |

Unter **Zuletzt gesendet** steht je Befehl: ⏳ wartet auf das Gerät · ✅ ausgeführt · ⚠️ nicht möglich (mit Grund). Befehle, die älter als 15 Minuten sind (Live-Ansicht: 2 Minuten), werden am Gerät nicht mehr ausgeführt.

### Mehr

- **Schutz auf dem Kindgerät:** Was eingerichtet ist (Bedienungshilfe, Nutzungszugriff, Geräteadministrator, Bitte-nicht-stören, Einblenden, Geräteeigentümer) und die App-Version.
- **Sperrhinweis:** eigener Text, der bei „Jetzt sperren“ auf dem Sperrbildschirm steht.
- **Nur als Geräteeigentümer:** siehe D.6.
- **Kinderschutz aktiv:** Pause (siehe Teil E).

---

## Teil G – So erlebt es das Kind

### Sperrbildschirm

Öffnet das Kind eine gesperrte App (oder läuft die Zeit ab), kommt es zum Startbildschirm, und der Sperrbildschirm zeigt den Grund (z. B. „Bildschirmzeit für heute aufgebraucht“, „Schlafenszeit bis 07:00 Uhr“, „Diese App ist gesperrt“). Darunter:

- **🙋 Mama oder Papa fragen** – Art wählen (*Mehr Zeit*, *Diese App*, *Entsperren*), Dauer und optional einen Grund → **Senden**. Alle Eltern bekommen eine Push-Benachrichtigung. Wird erlaubt, verschwindet der Sperrbildschirm von selbst.
- **🔑 Eltern-PIN eingeben** – Ein Elternteil gibt **persönlich** am Kindgerät die PIN ein, wählt die Dauer und optional **„Nur diese App“** → **Freigeben**. Die anderen Eltern bekommen eine Info („🔑 Mit Eltern-PIN freigegeben“).
- **Zum Startbildschirm**.
- **Immer erlaubt:** 📞 Telefon, 🏠 Familyplaner und Apps auf *Immer erlaubt*. Notrufe gehen immer.

Schutz gegen Ausprobieren der PIN: Nach **5 falschen Versuchen 15 Minuten Pause**, ab dem **10. Fehlversuch eine Stunde**. Nach dem 5. und 10. Fehlversuch bekommen die Eltern „⚠️ Falsche Eltern-PIN“. Die PIN-Freigabe braucht Internet.

### Mein Handy

Im Familyplaner unter **Kindergeräte** sieht das Kind:

- verbleibende Zeit heute, genutzte Zeit, Sperrzeiten,
- **🙋 Mehr Zeit oder Entsperren anfragen**, **🔑 Eltern-PIN eingeben**,
- seine letzten Anfragen mit Antwort,
- die Einrichtungs-Liste.

### Hinweise

- **„⏳ Noch 5 Minuten Bildschirmzeit“** kurz vor Ablauf.
- Antworten auf Anfragen: **„✅ … hat es erlaubt“** bzw. **„❌ … hat es abgelehnt“**.

---

## Teil H – Live-Ansicht und Datenschutz

**Ablauf:**

1. Eltern: *Kind → Gerät → Bildschirm* (bzw. *Kamera hinten/vorne*). Die Eltern-App zeigt „Warte auf Zustimmung am Kindgerät …“.
2. Kindgerät: Vollbild-Anfrage **„👀 <Name> möchte deinen Bildschirm sehen“** mit **Zulassen** / **Ablehnen**. Ohne Antwort wird nach **1 Minute** abgelehnt.
3. Beim Bildschirm fragt **Android zusätzlich** („Aufnahme starten?“ bzw. „Ganzen Bildschirm teilen“). Bei der Kamera fragt Android beim ersten Mal nach der Kamera-Berechtigung.
4. Während der Übertragung zeigt das Kindgerät dauerhaft **„🔴 <Name> sieht deinen Bildschirm“** mit **Beenden**.
5. Eltern sehen ca. ein Bild pro Sekunde in reduzierter Auflösung, ohne Ton. **Beenden** oder Zurück beendet die Übertragung.

**Grenzen und Schutz:**

- Höchstens **10 Minuten** je Sitzung; danach neu anfragen. Bricht die Verbindung ab, endet die Sitzung nach 45 Sekunden.
- Es läuft immer nur **eine** Sitzung je Kind; nur der anfragende Elternteil sieht die Bilder.
- Die Bilder werden **nur im Arbeitsspeicher eures Servers** weitergereicht und **nicht gespeichert** (kein Verlauf, keine Aufnahme).
- Die Kamera startet nur, wenn das Kindgerät **entsperrt** ist (Android-Vorgabe).
- Ein heimliches Mitschauen ist bewusst **nicht** möglich.

**Was der Server sonst speichert:** Regeln, Anfragen, Befehle, die tägliche Nutzungszeit je App, die App-Liste, Akku- und Schutzstatus. Gelesen werden diese nur von Eltern und vom Kind selbst (seine eigenen Daten). Erledigte Befehle werden nach 2 Tagen, entschiedene Anfragen nach 7 Tagen gelöscht, sobald ein Elternteil die Kindergeräte öffnet.

> Sprecht mit dem Kind darüber, was eingestellt ist und warum. Der Familyplaner zeigt dem Kind bewusst, welche Regeln gelten und wann es beobachtet wird.

---

## Teil I – Benachrichtigungen an die Eltern

| Benachrichtigung | Wann |
|---|---|
| **🔓 <Name> möchte …** | Neue Anfrage (Antippen öffnet das Kind in der Eltern-App) |
| **🔑 Mit Eltern-PIN freigegeben** | Ein Elternteil hat am Kindgerät per PIN freigegeben |
| **⚠️ Falsche Eltern-PIN** | 5 bzw. 10 falsche PIN-Versuche |
| **⚠️ Kinderschutz bei <Name> eingeschränkt** | Bedienungshilfe, Nutzungszugriff oder Geräteadministrator wurde am Kindgerät ausgeschaltet |

Ein- und ausschalten in der Eltern-App unter *Mehr → Benachrichtigungen* (Bereich *Kindergeräte*).

---

## Teil J – Probleme und Lösungen

| Problem | Lösung |
|---|---|
| Bedienungshilfe lässt sich nicht einschalten („Eingeschränkte Einstellung“) | C.4 |
| Sperren wirken nicht | Am Kindgerät *Mein Handy → Einrichtung*: alle Haken grün? Ist das richtige Kind angemeldet? Ist der Kinderschutz in der Eltern-App aktiv? Akku-Optimierung (C.3). |
| Sperre kommt erst nach einer Weile | Ohne Bedienungshilfe prüft der Familyplaner nur alle 30 Sekunden. Bedienungshilfe einschalten. |
| Bildschirmzeit stimmt nicht genau | Gemessen wird über Androids Nutzungsstatistik; Abweichungen von 1–2 Minuten sind normal. Nutzungszugriff prüfen. |
| Eltern-App: „Das Kindgerät hat sich noch nicht gemeldet“ / alter Stand | Kindgerät online? Familyplaner dort einmal öffnen. *Gerät → Status jetzt aktualisieren*. Akku-Optimierung (C.3). |
| Befehl bleibt bei „⏳ wartet auf das Gerät“ | Kindgerät offline oder im Tiefschlaf. Wird beim nächsten Verbinden ausgeführt (bis 15 Minuten). |
| „Lautlos“ schaltet nur auf Vibration | Bitte-nicht-stören-Zugriff am Kindgerät erlauben. |
| „Sperren“ meldet ⚠️ | Geräteadministrator am Kindgerät einschalten. |
| Live-Ansicht startet nicht | Kind muss zustimmen und beim Bildschirm Androids Frage bestätigen. Kamera nur bei entsperrtem Gerät. Bei *Kamera ausschalten* (Variante 2) geht keine Kamera. |
| Live-Bild ruckelt stark | Langsames Netz am Kindgerät. Ein Bild pro Sekunde ist das Ziel; WLAN hilft. |
| PIN wird abgelehnt, obwohl richtig | Sperre nach Fehlversuchen (15 bzw. 60 Minuten) oder keine Internetverbindung. Notfalls neue PIN festlegen. Server-Neustart hebt die Sperre auf (siehe [Serverbefehle.md](Serverbefehle.md), Abschnitt 15). |
| App-Liste fehlt oder ist unvollständig | *Status jetzt aktualisieren*. Es erscheinen nur Apps mit Startsymbol. |
| Kind hat eine neue App, die nicht gesperrt ist | *Apps → Neue Apps erst freigeben* einschalten. |
| `dpm set-device-owner` meldet einen Fehler | Tabelle in D.4. |
| Nach dem Einrichten als Geräteeigentümer startet der Infoscreen-Kiosk | Am Kindgerät wurde mit einem Infoscreen-Gerät angemeldet. Abmelden und als Kind anmelden. |
| Kind kommt gar nicht mehr ins Gerät (Variante 2) | Telefon und Familyplaner gehen immer. Eltern-App: Entsperren / Kinderschutz pausieren, oder am Kindgerät die Eltern-PIN eingeben. |

---

## Teil K – Grenzen

- **Variante 1:** Ein Kind kann den Schutz in den Android-Einstellungen abschalten oder den Familyplaner nach dem Abschalten des Geräteadministrators deinstallieren. Ihr bekommt dann eine Warnung, nach einer Deinstallation meldet sich das Gerät aber nicht mehr („Stand vor … Std.“).
- **Variante 2:** Setzt ein Zurücksetzen voraus. Ein Zurücksetzen über die Hardware-Tasten (Recovery) kann Android nicht verhindern; dabei werden aber alle Daten gelöscht, und das Gerät meldet sich nicht mehr.
- Sperren greifen beim Öffnen einer App bzw. spätestens nach 30 Sekunden.
- Die PIN-Freigabe braucht eine Verbindung zum Server.
- Websites im Browser werden nicht gefiltert (nur ganze Apps). Für einen Inhaltsfilter einen DNS-Filter im Heimnetz nutzen.
- Live-Ansicht: ca. 1 Bild/Sekunde, kein Ton, max. 10 Minuten, immer mit Zustimmung.
- Kiosk-Infoscreen und Kinderschutz nutzen denselben Geräteadministrator; ein Gerät ist entweder Infoscreen oder Kindgerät.
- Funktioniert nur auf Android. iPhones und iPads werden nicht unterstützt.

---

## Teil L – Alles per adb (beide Varianten)

Mit `adb` lassen sich alle Schritte vom PC aus erledigen: Installieren, Rechte setzen, prüfen und wieder entfernen. Das ist praktisch, wenn mehrere Kindgeräte einzurichten sind oder die Menüs des Herstellers schwer zu finden sind. Alle Befehle laufen in der **PowerShell** am PC.

### L.1 Verbindung herstellen

**Per USB:**

1. Am Kindgerät Entwickleroptionen und **USB-Debugging** einschalten (D.3, Schritt 1–2).
2. Kabel anstecken, am Kindgerät **„USB-Debugging zulassen?“** → *Zulassen*.
3. Prüfen:
   ```powershell
   adb devices
   ```
   Das Gerät muss mit `device` erscheinen. Bei mehreren Geräten an jeden Befehl `-s <seriennummer>` hängen, z. B. `adb -s ZY22ABC123 shell …`.

**Ohne Kabel (WLAN, ab Android 11):**

1. *Entwickleroptionen → Kabelloses Debugging* einschalten → **Gerät über Kopplungscode koppeln**. Das Kindgerät zeigt IP-Adresse, Port und Code.
2. Am PC (Werte vom Kindgerät):
   ```powershell
   adb pair 192.168.1.50:37123
   ```
   Code eingeben.
3. Danach mit der IP-Adresse und dem Port aus *Kabelloses Debugging* (nicht dem Kopplungs-Port) verbinden:
   ```powershell
   adb connect 192.168.1.50:41234
   ```

### L.2 Paketnamen festlegen

Die APK aus dem Repository ist eine Debug-Version mit dem Paketnamen `de.reuschlerit.familyplaner.debug`. Damit die folgenden Befehle kürzer werden, den Namen einmal in eine Variable schreiben (gilt bis die PowerShell geschlossen wird):

```powershell
$p = "de.reuschlerit.familyplaner.debug"
```

Bei einer selbst signierten Release-Version stattdessen:

```powershell
$p = "de.reuschlerit.familyplaner"
```

Welche Version installiert ist:

```powershell
adb shell pm list packages de.reuschlerit
```

### L.3 Installieren und alle Rechte setzen

Reihenfolge einhalten. Jeder Befehl einzeln; keine Ausgabe bedeutet in der Regel Erfolg.

1. **Installieren bzw. aktualisieren** (Pfad anpassen; `-r` behält die Daten):
   ```powershell
   adb install -r "C:\Pfad\zu\Familyplaner.apk"
   ```
2. **Familyplaner einmal öffnen und als Kind anmelden.** Das geht nur am Kindgerät selbst. Öffnen per adb:
   ```powershell
   adb shell monkey -p $p -c android.intent.category.LAUNCHER 1
   ```
3. **Benachrichtigungen** (Android 13+):
   ```powershell
   adb shell pm grant $p android.permission.POST_NOTIFICATIONS
   ```
4. **Eingeschränkte Einstellungen zulassen** (Android 13+, ersetzt C.4):
   ```powershell
   adb shell appops set $p ACCESS_RESTRICTED_SETTINGS allow
   ```
5. **Nutzungszugriff:**
   ```powershell
   adb shell appops set $p GET_USAGE_STATS allow
   ```
6. **Bedienungshilfe.** Zuerst nachsehen, ob schon andere Bedienungshilfen aktiv sind:
   ```powershell
   adb shell settings get secure enabled_accessibility_services
   ```
   - Ausgabe `null` oder leer → einfach setzen:
     ```powershell
     adb shell settings put secure enabled_accessibility_services "$p/de.reuschlerit.familyplaner.guard.GuardAccessibilityService"
     ```
   - Steht dort schon etwas (z. B. `com.beispiel/.Dienst`), beide mit Doppelpunkt verbinden, sonst wird die andere Bedienungshilfe abgeschaltet:
     ```powershell
     adb shell settings put secure enabled_accessibility_services "com.beispiel/.Dienst:$p/de.reuschlerit.familyplaner.guard.GuardAccessibilityService"
     ```
   Danach einschalten:
   ```powershell
   adb shell settings put secure accessibility_enabled 1
   ```
7. **Geräteadministrator** (nur Variante 1; in Variante 2 ist der Geräteeigentümer automatisch auch Administrator):
   ```powershell
   adb shell dpm set-active-admin "$p/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver"
   ```
8. **Bitte-nicht-stören-Zugriff** (für „Lautlos“):
   ```powershell
   adb shell cmd notification allow_dnd $p
   ```
9. **Über anderen Apps einblenden:**
   ```powershell
   adb shell appops set $p SYSTEM_ALERT_WINDOW allow
   ```
10. **Akku-Optimierung ausnehmen:**
    ```powershell
    adb shell dumpsys deviceidle whitelist +$p
    ```
    Hersteller-Einstellungen (Samsung „Schlafende Apps“, Xiaomi „Autostart“ usw., siehe C.3) lassen sich nicht per adb setzen und müssen am Gerät erledigt werden.
11. **Kamera** (optional, nur für die Live-Ansicht der Kamera; das Kind muss trotzdem jedes Mal zustimmen):
    ```powershell
    adb shell pm grant $p android.permission.CAMERA
    ```
12. Familyplaner am Kindgerät einmal öffnen (Schritt 2), damit er den neuen Schutzstatus an den Server meldet. In der Eltern-App unter *Kind → Mehr* prüfen (C.5).

**Variante 2 zusätzlich** (vor Schritt 2, auf einem frisch zurückgesetzten Gerät ohne Konten, siehe D.2):

```powershell
adb shell dpm set-device-owner "$p/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver"
```

Zum Schluss **USB-Debugging bzw. kabelloses Debugging wieder ausschalten**, sonst kann jemand mit einem PC alles rückgängig machen. Per adb (trennt die Verbindung sofort):

```powershell
adb shell settings put global adb_enabled 0
```

### L.4 Prüfen

| Was | Befehl | Erwartet |
|---|---|---|
| Installierte Version | `adb shell dumpsys package $p \| findstr versionName` | `versionName=0.13.0` oder neuer |
| Geräteeigentümer / Administratoren | `adb shell dpm list-owners` | Variante 2: `…KioskAdminReceiver` als Device Owner |
| Bedienungshilfe | `adb shell settings get secure enabled_accessibility_services` | enthält `GuardAccessibilityService` |
| Nutzungszugriff | `adb shell appops get $p GET_USAGE_STATS` | `allow` |
| Einblenden | `adb shell appops get $p SYSTEM_ALERT_WINDOW` | `allow` |
| Akku-Ausnahme | `adb shell dumpsys deviceidle whitelist` | Zeile mit dem Paketnamen |
| Pausierte (gesperrte) Apps, Variante 2 | `adb shell dumpsys package \| findstr "suspended=true"` | gerade gesperrte Apps |
| Läuft der Familyplaner? | `adb shell pidof $p` | eine Zahl |
| Protokoll des Kinderschutzes | `adb logcat -d \| findstr /i "guard familyplaner"` | Meldungen zum Kinderschutz |

### L.5 Wieder entfernen

**Variante 1:**

```powershell
adb shell dpm remove-active-admin "$p/de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver"
```
```powershell
adb shell settings put secure enabled_accessibility_services '""'
```
Steht noch eine andere Bedienungshilfe in der Liste (L.3, Schritt 6), stattdessen nur diese wieder eintragen.
```powershell
adb shell appops set $p GET_USAGE_STATS default
```
```powershell
adb shell cmd notification disallow_dnd $p
```
Ganz deinstallieren:
```powershell
adb uninstall $p
```

**Variante 2:** Erst in der Eltern-App den Kinderschutz pausieren (hebt Pausen und Sperren auf). Ein Geräteeigentümer lässt sich bei dieser App **nicht** per adb entfernen (`dpm remove-active-admin` lehnt das ab); dafür das Kindgerät zurücksetzen:

```powershell
adb reboot recovery
```

Dann im Recovery-Menü *Wipe data / factory reset* wählen. Ist „Kein abgesicherter Modus / Zurücksetzen“ aktiv, geht das Zurücksetzen nur noch über das Recovery.

### L.6 Häufige adb-Fehler

| Meldung | Lösung |
|---|---|
| `adb` wird nicht erkannt | Platform Tools installieren (D.1) bzw. PowerShell neu öffnen. |
| `unauthorized` bei `adb devices` | Am Kindgerät die Frage „USB-Debugging zulassen?“ bestätigen; ggf. *Entwickleroptionen → USB-Debugging-Autorisierungen aufheben* und neu verbinden. |
| `no devices/emulators found` | Kabel (Datenkabel, nicht nur Ladekabel), USB-Modus „Dateiübertragung“, Treiber (Samsung: USB-Treiber vom Hersteller). |
| `more than one device/emulator` | `-s <seriennummer>` anhängen (Seriennummer aus `adb devices`). |
| `Security exception: … appops` / `pm grant` bei Xiaomi | *USB-Debugging (Sicherheitseinstellungen)* einschalten. |
| `Unknown package` | `$p` stimmt nicht; mit `adb shell pm list packages de.reuschlerit` prüfen (L.2). |
| Bedienungshilfe springt nach dem Setzen wieder aus | Android 13+: erst Schritt 4 (*Eingeschränkte Einstellungen*), dann Schritt 6 wiederholen. Manche Hersteller schalten Bedienungshilfen schlafender Apps ab: Akku-Ausnahme (Schritt 10, C.3). |
| `dpm set-device-owner` schlägt fehl | Tabelle in D.4. |
