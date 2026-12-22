# App-Anrufe einrichten (Anrufen über WLAN/mobile Daten)

Mit App-Anrufen kann man innerhalb der Familie telefonieren, ohne Telefonnummer und ohne Mobilfunkvertrag. Ein Kind ohne Handyempfang kann so zum Beispiel über WLAN anrufen.

## So funktioniert es

- **Verbindungsaufbau** läuft über euren eigenen Familyplaner-Server: wer ruft an, Klingeln, Annehmen, Auflegen. Das Klingeln weckt das Handy wie jede andere Benachrichtigung über ntfy.
- **Sprache** läuft verschlüsselt mit WebRTC (DTLS-SRTP):
  - wenn möglich direkt von Handy zu Handy,
  - sonst über den **TURN-Dienst** (coturn) auf eurem Server. Der Server leitet dabei nur verschlüsselte Pakete weiter und kann das Gespräch nicht mithören.
- Es werden keine fremden Dienste genutzt, auch kein Google-STUN.
- Gespräche werden nicht gespeichert. Nur „Verpasster Anruf“ landet als Benachrichtigung im Verlauf.

Ohne TURN klappen Anrufe meist nur, wenn beide Handys im selben WLAN sind. Für Anrufe von unterwegs braucht ihr die folgenden drei Schritte.

## 1. DNS-Name für TURN (Beispiel IONOS)

Im eigenen Netz zeigt `familyplaner.example.de` per Unbound-Override auf den Proxy-Server (192.168.255.254). Für TURN braucht es aber einen Namen, der **überall die öffentliche IP** liefert. Deshalb:

- Bei IONOS unter *Domains → example.de → DNS* einen Eintrag anlegen:
  - Typ **CNAME**, Host **turn**, Ziel **example.de** (wie damals bei `familienplaner`).
- In der OPNsense **keinen** Unbound-Override für `turn` anlegen.

Prüfen mit:

```powershell
nslookup turn.example.de
```

Die Antwort muss die öffentliche IP sein (z. B. 203.0.113.10).

## 2. TURN auf dem Familyplaner-Server installieren

Per SSH von deinem Client auf den Server verbinden und im Quellordner:

```bash
cd /opt/familyplaner-src/deploy/native
sudo FP_TURN_HOST=turn.example.de ./turn.sh
```

Das Skript:

- installiert coturn;
- erzeugt ein geheimes Schlüsselwort, das nur Server und coturn kennen. Die Handys bekommen daraus Zugangsdaten, die 12 Stunden gelten;
- trägt TURN in `/etc/familyplaner/familyplaner.env` ein und startet den Familyplaner neu;
- sperrt Weiterleitungen ins eigene Netz (Schutz vor Missbrauch), außer in die Netze aus `FP_TURN_HOME_NET` (siehe unten).

Falls der Server die öffentliche IP nicht selbst auflösen kann, gebt sie mit an: `FP_TURN_PUBLIC_IP=203.0.113.10`. Ändert sich eure öffentliche IP, das Skript einfach erneut ausführen.

### Eigenes WLAN freigeben (Kind über mobile Daten ↔ Eltern im WLAN)

Steht der TURN-Dienst bei euch zu Hause, muss er die Sprache eines Handys im Mobilfunknetz an ein Handy in eurem WLAN weitergeben. Das sperrt die Grundeinstellung (siehe oben). Dann klingelt es, nach dem Annehmen bleibt es bei „Verbinden …“. Gebt deshalb das WLAN-Netz der Familien-Handys frei, zum Beispiel:

```bash
cd /opt/familyplaner-src/deploy/native
sudo FP_TURN_HOST=turn.example.de FP_TURN_HOME_NET=192.168.10.0/24 ./turn.sh
```

- Mehrere Netze mit Komma trennen. Erlaubt sind `a.b.c.0/24`, einzelne Adressen oder Bereiche wie `192.168.10.10-192.168.10.50`.
- Die Angabe wird in `/etc/familyplaner/familyplaner.env` gemerkt; bei späteren Aufrufen von `turn.sh` bleibt sie erhalten.
- Liegen Server und WLAN in verschiedenen Netzen (VLANs), braucht die Firewall zusätzlich die Regel aus Abschnitt *Server und WLAN in getrennten Netzen*.
- Prüfen, ob die Sperre zugeschlagen hat: `journalctl -u coturn --since "-1h" | grep -i "forbidden\|403"`. Steht dort etwas zu einer Adresse aus eurem WLAN, fehlt die Freigabe.

## 3. OPNsense / Pfsense: Ports weiterleiten

*Firewall → NAT → Portweiterleitung → +*, zwei Regeln:

| | Regel 1 | Regel 2 |
|---|---|---|
| Schnittstelle | WAN | WAN |
| Protokoll | TCP/UDP | UDP |
| Ziel | WAN-Adresse | WAN-Adresse |
| Ziel-Portbereich | 3478 – 3478 | 49160 – 49200 |
| Umleitungsziel-IP | 192.168.255.254 | 192.168.255.254 |
| Umleitungsziel-Port | 3478 | 49160 |
| Beschreibung | Familyplaner TURN | Familyplaner TURN Relay |
| NAT-Reflexion | **Aktivieren** | **Aktivieren** |
| Filterregel-Zuordnung | Zugehörige Filterregel hinzufügen | Zugehörige Filterregel hinzufügen |

Dann *Übernehmen*.

- **NAT-Reflexion** ist nötig, damit ein Handy in eurem eigenen WLAN den TURN-Dienst über die öffentliche Adresse erreicht.
- **Quelle:** Wie bei 443 könnt ihr die Quelle auf `GEO_DE` (Dann klappen App-Anrufe aber nicht aus dem Ausland, zum Beispiel im Urlaub.) / `WAN Adress` beschränken. 

### Server und WLAN in getrennten Netzen (VLANs)

Der TURN-Dienst schickt die Sprache von seinen Ports 49160–49200 direkt an das Handy im WLAN. Trennt die Firewall die beiden Netze, braucht sie dafür eine Ausnahme. Sonst klingelt es, bleibt nach dem Annehmen aber bei „Verbinden …“.

So erkennt ihr es im Live-Protokoll der Firewall: viele geblockte UDP-Pakete, Quelle ist der Server mit einem Port zwischen 49160 und 49200, Ziel ein Handy im WLAN mit wechselndem Port.

*Firewall → Regeln → (Schnittstelle des Server-Netzes) → +*:

| Feld | Wert |
|---|---|
| Aktion | Erlauben (Pass) |
| Richtung | Eingehend (in) |
| Protokoll | UDP |
| Quelle | IP des Familyplaner-Servers |
| Quell-Portbereich | 49160 – 49200 |
| Ziel | WLAN-Netz der Handys, z. B. 192.168.10.0/24 |
| Ziel-Portbereich | beliebig (die Handys wählen ihn bei jedem Anruf neu) |
| Beschreibung | Familyplaner TURN ins WLAN |

Die Regel muss **über** der Regel stehen, die interne Netze sperrt. Danach *Übernehmen*. Antworten der Handys lässt die Firewall von selbst zurück.

## 4. Testen

1. Neue App-Version auf beiden Handys installieren.
2. Beim ersten Anruf die **Mikrofon-Erlaubnis** erteilen. Kinder und Gäste dürfen erst anrufen, wenn ein Elternteil es unter *Rechte → Anrufe* freigibt.
3. Ein Handy ins WLAN, das andere nur ins Mobilfunknetz (WLAN aus), dann anrufen:
   - über die Kachel **Anrufe** (Familienmitglied antippen),
   - aus einem Chat über das Hörer-Symbol oben rechts,
   - oder beim Kind: SOS lange drücken, dann im Fenster beim Elternteil auf **App** tippen.
4. Auf dem angerufenen Handy klingelt es mit dem normalen Klingelton. Dort *Annehmen* oder *Ablehnen*.

Für sofortiges Klingeln gilt dasselbe wie bei „Handy suchen“:

- ntfy ist verbunden.
- Familyplaner und ntfy sind von der Akku-Optimierung ausgenommen.
- Bei Samsung stehen beide nicht unter „Schlafende Apps“.

## Fehlersuche

| Meldung / Verhalten | Ursache |
|---|---|
| „Keine Verbindung möglich. Ist der Anrufdienst (TURN) …“ | TURN fehlt oder Ports nicht weitergeleitet. Auf dem Familyplaner-Server: `systemctl status coturn`, `grep TURN /etc/familyplaner/familyplaner.env`. |
| Klingelt erst viel später | Push (ntfy) oder Akku-Optimierung, siehe *Einstellungen → Benachrichtigungen → Selbsttest*. |
| Kind über mobile Daten, Eltern im WLAN: klingelt, bleibt dann bei „Verbinden …“ | WLAN-Netz nicht freigegeben, siehe *Eigenes WLAN freigeben* (Abschnitt 2). |
| „Der Anrufdienst (TURN) ist auf dem Server nicht eingerichtet …“ | `turn.sh` wurde noch nicht ausgeführt oder `FP_TURN_*` fehlt in `/etc/familyplaner/familyplaner.env`. |
| „Der Anrufdienst (TURN) ist nicht erreichbar …“ | Portweiterleitung 3478/49160–49200 oder NAT-Reflexion fehlt, oder der TURN-Name zeigt auf eine falsche Adresse. |
| „Der Anrufdienst (TURN) läuft, aber dieses Handy erreicht ihn nicht …“ | Firewall sperrt zwischen Server und WLAN, siehe *Server und WLAN in getrennten Netzen* (Abschnitt 3). Möglich ist auch fehlende NAT-Reflexion. |
| Im eigenen WLAN geht's, unterwegs nicht | NAT-Reflexion nicht aktiv oder `turn.example.de` zeigt intern auf eine private Adresse. |
| Man hört sich nur in eine Richtung | Portbereich 49160–49200 (UDP) fehlt in der Weiterleitung. |

Mitlesen auf dem Server: `journalctl -u coturn -f`.
