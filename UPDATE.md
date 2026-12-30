# Update: Version 0.33.0

Datum: 30. Dezember 2026 · Mehrere Babyfone mit Namen, Vibration und Piepton

## Deutsch

### Neu
- **👶 Mehrere Babyfone:** Ein Elternhandy überwacht bis zu 6 Räume gleichzeitig. Einfach **Weiteres Babyfon koppeln** antippen und den nächsten QR-Code scannen.
- **Namen:** Jedes Babyfon bekommt beim Koppeln einen Namen, zum Beispiel „Kinderzimmer“. Ändern geht an beiden Geräten über **Umbenennen**.
- **Übersicht:** Alle Räume auf einen Blick, mit einem Regler für alle. Antippen öffnet einen Raum mit eigenem Regler, eigener Kamera und eigener Empfindlichkeit. Meldet sich dabei ein anderer Raum, erscheint oben ein Hinweis.
- **Vibration und Piepton** am Elternhandy, wenn das Babyfon ein Geräusch erkennt. Beides lässt sich einzeln ein- und ausschalten.

### Geändert
- Ein neuer QR-Code ersetzt die alte Kopplung nicht mehr, er kommt dazu.
- Alle Meldungen nennen den Raum.

### Behoben
- „Geräusch“ konnte mehrfach hintereinander anspringen, wenn beide Geräte über mehrere Wege zugleich verbunden waren.

### Hinweis
- Die bisherige Kopplung bleibt erhalten.
- Bitte auch die Babygeräte aktualisieren. Ältere Babygeräte laufen weiter, zeigen den neuen Namen aber nur am Elternhandy.
- Der Piepton richtet sich nach der Wecker-Lautstärke.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Mit drei Emulatoren geprüft: zwei Räume gleichzeitig, Namen, Übernahme der alten Kopplung, Hinweis aus dem anderen Raum, Alarm für einen einzelnen Raum, Vibration und Piepton einzeln, beides an und beides aus.
- **Noch nicht geprüft:** echte Handys und Tablets, mehr als zwei Räume gleichzeitig.

## English

Version 0.33.0 (30 December 2026):
- One parent phone can now monitor up to 6 rooms at once. Every baby monitor has its own name, camera, sensitivity and alarm.
- The parent phone vibrates and beeps when a noise is detected. Both can be switched on and off separately.
- Existing pairings are kept. Please update the baby devices too.

## Français

Version 0.33.0 (30 décembre 2026) :
- Un téléphone parent peut surveiller jusqu'à 6 pièces à la fois. Chaque babyphone a son nom, sa caméra, sa sensibilité et son alarme.
- Le téléphone vibre et émet un bip lorsqu'un bruit est détecté. Les deux se règlent séparément.
- Les appairages existants sont conservés. Mettre aussi à jour les appareils des bébés.

---

# Update: Version 0.32.1

Datum: 30. Dezember 2026 · Babyfon direkt auf dem Einrichtungsbildschirm, ohne Konto

## Deutsch

### Neu
- **👶 „Als Babyfon einrichten“** steht jetzt auf dem Einrichtungsbildschirm. Ein altes Handy oder Tablet wird so zum Babygerät, ganz ohne Konto und Anmeldung.
- Das Elternhandy scannt den QR-Code und findet das Babygerät direkt über WLAN oder Bluetooth. Beide sind danach gleich verschmolzen.
- Damit das Babyfon auch über den Server läuft, gibt das Elternhandy einen Zugang weiter, der nur für dieses Babyfon gilt. Kalender, Chat und alles andere bleiben für das Babygerät gesperrt.

### Geändert
- Beim Abmelden vergisst die App jetzt auch die Babyfon-Kopplung.

### Hinweis
- Server und App auf dem Elternhandy müssen beide auf 0.32.1 sein.
- Beim ersten Koppeln beide Geräte ins selbe WLAN bringen oder mit Bluetooth nah beieinanderlegen.
- Ein Babygerät ohne Konto bekommt App-Updates nicht von selbst. Dort die neue APK von Hand installieren.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Mit zwei Emulatoren geprüft: Einrichten ohne Konto, Koppeln mit dem angezeigten QR-Code, WLAN, Bluetooth, Betrieb nur über den Server, Neustart der App, Kopplung lösen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.32.1 (30 December 2026):
- "Set up as baby monitor" is now on the setup screen. The baby device needs no account.
- The parent phone finds it directly over Wi-Fi or Bluetooth and hands over a server access that is valid for this baby monitor only.
- Update the server and the parent phone first. Baby devices without an account need app updates installed by hand.

## Français

Version 0.32.1 (30 décembre 2026) :
- « Configurer comme babyphone » figure désormais sur l'écran de configuration. L'appareil du bébé n'a pas besoin de compte.
- Le téléphone des parents le trouve directement en Wi-Fi ou en Bluetooth et lui transmet un accès au serveur valable uniquement pour ce babyphone.
- Mettre d'abord à jour le serveur et le téléphone des parents. Sans compte, l'appareil du bébé doit être mis à jour à la main.

---

# Update: Version 0.32.0

Datum: 30. Dezember 2026 · Neu: Babyfon mit Kamera, auch ohne Internet

## Deutsch

### Neu
- **👶 Babyfon:** Zwei Geräte werden zum Babyfon, eines beim Baby, eines bei den Eltern. Es hat eine eigene Oberfläche mit einem Schieberegler für *Start*, *Pause* und *Beenden*.
- **Koppeln per QR-Code:** Das Babygerät zeigt den Code, das Elterngerät scannt ihn.
- **Kamera bei Geräusch:** Weint das Baby, geht das Elternhandy an und zeigt Bild und Ton, auch wenn es gesperrt war. Auf Wunsch auch jederzeit von Hand, mit Licht und Wechsel zwischen vorderer und hinterer Kamera.
- **Dunkel und stumm:** Das Babygerät schaltet den Bildschirm aus und stellt auf „Bitte nicht stören“. Nach dem Beenden gilt wieder die vorherige Einstellung.
- **Verschmelzen:** Danach finden sich beide Geräte auch ohne Internet, direkt über WLAN oder Bluetooth. Der Wechsel geht von selbst.
- **Warnung** am Elterngerät, wenn die Verbindung länger als 30 Sekunden fehlt, der Akku des Babygeräts leer wird oder dessen Mikrofon nichts liefert.
- Bild und Ton sind zwischen beiden Geräten verschlüsselt. Der Server leitet nur weiter und speichert nichts.

### Hinweis
- **Zuerst den Server aktualisieren**, dann die App auf beiden Geräten.
- Beide Geräte müssen mit einem Elternkonto angemeldet sein.
- Bluetooth geht erst ab Android 10.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Mit zwei Emulatoren geprüft: Koppeln, Geräusch, Kamera, ausgeschalteter Bildschirm, Stummschaltung, Wechsel von WLAN zu Bluetooth und zurück, Warnung bei Verbindungsverlust.
- **Noch nicht geprüft:** echte Handys, also Reichweite, Mikrofon-Empfindlichkeit und eine ganze Nacht am Stück.

## English

Version 0.32.0 (30 December 2026):
- New baby monitor: pair two devices with a QR code and use a slider for start, pause and stop.
- When the baby makes a noise, the parent phone wakes up and shows the camera with sound.
- The baby device keeps its screen off and switches to do not disturb.
- After "merging", both devices also connect without internet, directly over Wi-Fi or Bluetooth.
- Warnings for lost connection, low battery and a silent microphone. Picture and sound are end-to-end encrypted.
- Update the server first. Not yet tested on real devices.

## Français

Version 0.32.0 (30 décembre 2026) :
- Nouveau babyphone : deux appareils couplés par QR code, avec un curseur pour démarrer, mettre en pause et arrêter.
- Au moindre bruit, le téléphone des parents s'allume et affiche la caméra avec le son.
- L'appareil du bébé garde l'écran éteint et passe en mode « Ne pas déranger ».
- Après la « fusion », les appareils se connectent aussi sans internet, directement en Wi-Fi ou en Bluetooth.
- Alertes en cas de connexion perdue, de batterie faible ou de micro muet. Image et son sont chiffrés de bout en bout.
- Mettre d'abord le serveur à jour. Pas encore testé sur de vrais appareils.

---

# Update: Version 0.31.1

Datum: 29. Dezember 2026 · Schiebepuzzle: neue Optik, Albumauswahl und Fotos aus der Galerie repariert

## Deutsch

### Neu
- **🖼️ Schiebepuzzle:** Unter *Foto* stehen jetzt eure Alben zur Auswahl. „Alle“ nimmt ein zufälliges Foto aus allen Alben.
- Neue Optik: farbige Steine statt Holz. Jede Reihe hat ihre eigene Farbe, ein weißer Rand zeigt Steine am richtigen Platz.

### Behoben
- „Kein Foto“ erschien schon, wenn sich ein einzelnes Bild nicht laden ließ, zum Beispiel ein animiertes GIF. Jetzt klappen auch GIFs, und defekte Bilder werden übersprungen.
- Lässt sich gar kein Foto laden, nennt das Spiel den Grund und bietet „Nochmal versuchen“ an.

### Hinweis
- Dafür reicht das App-Update. Der Server braucht weiterhin mindestens 0.31.0.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator mit großen Fotos, GIFs und fehlenden Dateien geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.31.1 (29 December 2026):
- Sliding puzzle: choose which gallery albums to use, new colourful look instead of wood.
- Fixed: one photo that could not be loaded (e.g. an animated GIF) no longer stops the game; it now tries others and shows the reason if none can be loaded.

## Français

Version 0.31.1 (29 décembre 2026) :
- Taquin : choix des albums de la galerie, nouveau style coloré à la place du bois.
- Corrigé : une photo impossible à charger (par exemple un GIF animé) ne bloque plus le jeu ; il en essaie d'autres et indique la raison si aucune ne convient.

---

# Update: Version 0.31.0

Datum: 29. Dezember 2026 · Fünf neue Spiele: Geheimwort, Kartenstapel, Foto-Rätsel, Zahlenschieber und Schiebepuzzle

## Deutsch

### Neu
- **🕵️ Geheimwort** (3 bis 8 Personen): Alle kennen dasselbe Wort, nur eine Person nicht. Reihum gibt jede Person einen Hinweis, danach stimmt ihr ab, wer blufft.
- **🌈 Kartenstapel** (2 bis 6 Personen, auch gegen den Computer): Farbe auf Farbe oder Zahl auf Zahl, dazu Aussetzen, Richtungswechsel, Zwei ziehen und Farbwunsch.
- **🔍 Foto-Rätsel:** Ein Foto aus eurer Galerie zoomt langsam heraus. Je früher die richtige Antwort, desto mehr Punkte.
- **🔢 Zahlenschieber** (allein): Gleiche Zahlen zusammenschieben und verdoppeln.
- **🖼️ Schiebepuzzle** (allein): Steine in die Lücke schieben, mit Zahlen auf Holz oder einem zufälligen Foto aus der Galerie. Leicht 3 × 3, Mittel 4 × 4, Schwer 5 × 5.
- Alle fünf Spiele bringen XP. Zahlenschieber und Schiebepuzzle haben eine Familien-Bestenliste und merken sich ein angefangenes Spiel.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps auf allen Geräten.
- Foto-Rätsel und Foto-Puzzle verwenden Bilder aus der Galerie. Am Foto-Rätsel nehmen nur Fotos teil, die alle Mitspielenden sehen dürfen.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Alle fünf Spiele im Emulator angesehen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.31.0 (29 December 2026), five new games, all with XP:
- Secret word: everyone knows the word except one person. Give hints in turn, then vote on who is bluffing (3–8 players).
- Card stack: match colour or number, with skip, reverse, draw two and colour wish cards (2–6 players or against the computer).
- Photo riddle: a photo from your gallery slowly zooms out; the earlier you recognise it, the more points.
- Number slider: merge equal numbers. Sliding puzzle: numbers on wood or a random gallery photo, 3 × 3, 4 × 4 or 5 × 5. Both have a family high-score list.
- Update the server first, then the apps.

## Français

Version 0.31.0 (29 décembre 2026), cinq nouveaux jeux, tous avec XP :
- Mot secret : tout le monde connaît le mot sauf une personne. Chacun donne un indice, puis on vote (3 à 8 personnes).
- Pile de cartes : même couleur ou même nombre, avec cartes spéciales (2 à 6 personnes ou contre l'ordinateur).
- Énigme photo : une photo de la galerie se dévoile peu à peu ; plus la réponse est rapide, plus elle rapporte.
- Nombres à glisser : fusionner les nombres égaux. Taquin : nombres sur bois ou photo de la galerie au hasard, 3 × 3, 4 × 4 ou 5 × 5. Les deux ont un classement familial.
- Mettre à jour d'abord le serveur, puis les applications.

---

# Update: Version 0.30.3

Datum: 29. Dezember 2026 · Rommé: letzten Zug einer gewonnenen Runde ansehen

## Deutsch

### Neu
- **🃏 Zahlen-Rommé:** Ist eine Runde vorbei, zeigt ein Tipp auf „Runde …: … gewinnt!“ den Tisch nach dem letzten Zug. Die zuletzt gelegten Steine sind grün. Noch ein Tipp führt zurück zum Ergebnis.

### Hinweis
- Das geht, bis jemand die nächste Runde startet, nach der letzten Runde dauerhaft.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Ansicht im Emulator geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.30.3 (29 December 2026):
- Number rummy: when a round is over, tap the "Runde …: … gewinnt!" headline to see the table after the final move, with the tiles laid last in green. Tap again to return to the result. Available until the next round starts.

## Français

Version 0.30.3 (29 décembre 2026) :
- Rami des chiffres : à la fin d'une manche, toucher le titre « Runde … : … gewinnt! » affiche la table après le dernier coup, avec les dernières pièces posées en vert. Toucher à nouveau pour revenir au résultat. Possible jusqu'au début de la manche suivante.

---

# Update: Version 0.30.2

Datum: 29. Dezember 2026 · Server-Zustand sucht beim Aktualisieren nach einer neuen Version

## Deutsch

### Neu
- **🖥️ Server-Zustand:** „Aktualisieren“ sucht jetzt sofort nach einer neuen Server-Version. Erst danach erscheint „Server ist aktuell“ oder „Neue Version … verfügbar“, mit dem Zeitpunkt der letzten Prüfung.
- Klappt die Suche nicht, steht das jetzt da.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps. Mit einem älteren Server frischt der Knopf wie bisher nur die Werte auf.
- GitHub liefert eine gerade erst veröffentlichte Version manchmal mit einigen Minuten Verzögerung aus.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Alle Ergebnisse der Prüfung im Emulator angesehen.
- **Noch nicht geprüft:** echte Handys und der echte Server.

## English

Version 0.30.2 (29 December 2026):
- Server status: the refresh button now looks for a new server version right away and only then reports "up to date" or "new version available", including the time of the last check. Update the server first, then the apps.

## Français

Version 0.30.2 (29 décembre 2026) :
- État du serveur : le bouton d'actualisation recherche désormais tout de suite une nouvelle version et n'affiche qu'ensuite « à jour » ou « nouvelle version disponible », avec l'heure de la dernière vérification. Mettre à jour le serveur d'abord, puis les apps.

---

# Update: Version 0.30.1

Datum: 29. Dezember 2026 · Einkaufsliste springt beim Abhaken nicht mehr

## Deutsch

### Behoben
- **🛒 Einkaufsliste:** Beim Abhaken des obersten sichtbaren Artikels sprang die Liste nach unten zu „Im Wagen“. Dadurch sah es aus, als wäre alles abgehakt. Jetzt bleibt sie an ihrer Stelle, in allen Ansichten.

### Getestet
- App-Tests und App-Build sind bestanden. Abhaken und Zurückhaken im Emulator geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.30.1 (29 December 2026):
- Shopping list: ticking off the topmost visible item no longer makes the list jump down to the items already in the cart, which looked as if everything had been ticked off.

## Français

Version 0.30.1 (29 décembre 2026) :
- Liste de courses : cocher le premier article visible ne fait plus sauter la liste vers les articles déjà dans le chariot, ce qui donnait l'impression que tout était coché.

---

# Update: Version 0.30.0

Datum: 29. Dezember 2026 · Einkaufsliste mit Mengen, Rezepte als Kacheln, Einkaufsliste 2.0 entfernt

## Deutsch

### Neu
- **🛒 Menge in der Einkaufsliste:** Unter dem Eingabefeld stellst du die Menge ein, zum Beispiel „2 Stk. Zitronen“ oder „4x Schnitzel“. Zur Wahl stehen auch g, kg, ml, l, Packung, Flasche und weitere Einheiten.
- **✏️ Menge nachträglich ändern:** Stift neben dem Artikel antippen.
- **⌨️ Direkt eintippen:** „500 g Tomaten“ wird als Menge und Artikel erkannt.

### Geändert
- **🍝 Rezepte:** Die Übersicht unter *Essensplan → Rezepte* zeigt jetzt Kacheln mit großem Bild, Dauer und Zahl der Zutaten.

### Entfernt
- **Einkaufsliste 2.0** (Testversion aus 0.29.0) samt Angeboten und Produktfotos. Eure Listen und Einträge bleiben vollständig erhalten.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Mengen und Rezeptkacheln im Emulator geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.30.0 (29 December 2026):
- Shopping list: amounts such as "2 Stk." (pieces), "4x" or "500 g", set below the input field, typed in front of the item or changed later with the pencil. Recipes are shown as picture tiles. The shopping list 2.0 trial, including offers and product photos, has been removed; all lists and entries are kept.

## Français

Version 0.30.0 (29 décembre 2026) :
- Liste de courses : quantités comme « 2 Stk. » (pièces), « 4x » ou « 500 g », à régler sous le champ de saisie, à taper devant l'article ou à modifier avec le crayon. Les recettes s'affichent en tuiles avec image. L'essai « liste de courses 2.0 », avec promotions et photos, est supprimé ; toutes les listes sont conservées.

---

# Update: Version 0.29.0

Datum: 29. Dezember 2026 · Einkaufsliste 2.0 zum Testen, mit Produktfotos und Angeboten eurer Märkte

## Deutsch

### Neu
- **🧺 Einkaufsliste 2.0 (Test):** neue Kachel neben der bisherigen Einkaufsliste. Beide zeigen dieselben Listen, ihr könnt also jederzeit wechseln.
- **🧺 Artikel auswählen:** 157 Artikel als Kacheln, mit Suche, Abteilungen und Favoriten (Herz). Menge und Einheit per Tippen. 102 Artikel haben ein echtes Produktfoto, die übrigen ein gezeichnetes Bild.
- **🏷️ Angebote:** Wunschmärkte auswählen und sehen, was von der Liste im Angebot ist, mit Preis und Gültigkeit. Das geht bei **Aldi Nord** und **Penny**.
- **🏷️ Aldi Süd, Lidl, Rewe, Edeka, Kaufland, Netto:** Hier öffnet ein Knopf die Angebotsseite im Browser. Diese Märkte geben ihre Angebote nicht für andere Apps frei.
- **🍝 Rezepte** aus dem Familien-Kochbuch direkt in der neuen Ansicht.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps.
- Angebote können je nach Filiale abweichen. „Mögliche Ersparnis“ erscheint nur, wenn der Markt selbst einen Vergleichspreis nennt.
- Die Fotos sind gemeinfrei (Public Domain oder CC0). Quellen: docs/produktfotos.md.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Liste, Auswahl, Mengen, Angebote, dunkles Design und Kinderansicht im Emulator geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.29.0 (29 December 2026):
- Shopping list 2.0 (trial): a second view of the same lists with 157 items to tap, favourites, amounts and 102 public-domain product photos. Choose your favourite markets to see which items on your list are on offer (Aldi Nord and Penny); for the other markets a button opens their offers page. Update the server first, then the apps.

## Français

Version 0.29.0 (29 décembre 2026) :
- Liste de courses 2.0 (essai) : une deuxième vue des mêmes listes avec 157 articles à toucher, favoris, quantités et 102 photos de produits du domaine public. Choisissez vos magasins préférés pour voir les articles en promotion (Aldi Nord et Penny) ; pour les autres, un bouton ouvre leur page d'offres. Mettre à jour le serveur d'abord, puis les apps.

---

# Update: Version 0.28.1

Datum: 29. Dezember 2026 · Einkaufslisten: eigene Vorschläge je Liste, Liste leeren

## Deutsch

### Neu
- **🛒 Liste leeren:** Ist alles abgehakt, erscheint „Alles eingekauft: Liste leeren“. Sonst geht es über ⋮. Liste und Vorschläge bleiben erhalten.

### Geändert
- **🛒 Vorschläge gelten nur noch für ihre Liste.** Ein Artikel erscheint schon ab der ersten Eingabe, die häufigsten stehen oben. Wird eine Liste gelöscht, verschwinden auch ihre Vorschläge.
- **🛒 Übersicht:** Der Name steht über der Kachel.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps. Der Server teilt die bisherigen Einträge einmal auf die Vorschläge ihrer Listen auf. Eigene Vorschläge aus 0.28.0 kommen auf die Hauptliste, entfernte bleiben entfernt.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Übernahme aus 0.28.0, Vorschläge und Leeren im Emulator geprüft.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.28.1 (29 December 2026):
- Shopping lists: every list now has its own suggestions, items appear after the first entry. A list can be emptied once everything is bought; the list and its suggestions stay. The name is shown above the tile. Update the server first, then the apps.

## Français

Version 0.28.1 (29 décembre 2026) :
- Listes de courses : chaque liste a maintenant ses propres suggestions, dès la première saisie. Une liste peut être vidée quand tout est acheté ; la liste et ses suggestions restent. Le nom s'affiche au-dessus de la tuile. Mettre à jour le serveur d'abord, puis les apps.

---

# Update: Version 0.28.0

Datum: 29. Dezember 2026 · Mehrere benannte Einkaufslisten mit Vorschlägen

## Deutsch

### Neu
- **🛒 Mehrere Einkaufslisten:** Übersicht mit einer Kachel je Liste. Listen anlegen, benennen, umbenennen und löschen.
- **🛒 Vorschläge:** Das Eingabefeld klappt eure am häufigsten eingegebenen Artikel auf, auch von gelöschten Listen. Aufgenommen wird, was mindestens zweimal eingegeben wurde.
- **🛒 Vorschläge verwalten:** Eigene Artikel aufnehmen, andere entfernen und wieder zurückholen.
- **🛒 Einträge** einzeln löschen oder auf eine andere Liste verschieben: lange drücken.
- **🍝 Rezepte:** Beim Übernehmen der Zutaten lässt sich die Liste wählen.

### Geändert
- Die bisherige Liste ist jetzt die Hauptliste, alle Einträge bleiben erhalten. Vorrat, Chat und Infoscreen schreiben weiter auf sie. Sie lässt sich umbenennen und leeren, aber nicht löschen.
- In der Liste steht jetzt auch die Menge vor dem Artikel, z. B. bei Rezeptzutaten.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps. Der Server zählt beim ersten Start einmal alle bisherigen Einträge für die Vorschläge.
- Ältere Apps zeigen weiterhin alle Einträge in einer Liste.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden, Übersicht, Listen und Vorschläge im Emulator bedient.
- **Noch nicht geprüft:** echte Handys und Tablets, Widget, Infoscreen.

## English

Version 0.28.0 (29 December 2026):
- Shopping: any number of named lists in an overview, suggestions from your most frequently entered items (also from deleted lists), and a page to add or remove suggestions. Move or delete single items by long press; choose the list when adding recipe ingredients. Your existing list stays as the main list. Update the server first, then the apps.

## Français

Version 0.28.0 (29 décembre 2026) :
- Courses : autant de listes nommées que souhaité, avec un aperçu, des suggestions tirées des articles les plus souvent saisis (même de listes supprimées) et une page pour en ajouter ou en retirer. Appui long pour déplacer ou supprimer un article ; choix de la liste pour les ingrédients d'une recette. La liste actuelle reste la liste principale. Mettre à jour le serveur d'abord, puis les apps.

---

# Update: Version 0.27.1

Datum: 28. Dezember 2026 · Zahlen-Rommé: Regel fürs erste Auslegen wählbar

## Deutsch

### Neu
- **🔢 Zahlen-Rommé:** Beim Start wählst du, wie die 30 Punkte fürs erste Auslegen zählen: **Summe aller Reihen** (wie bisher) oder **Eine Reihe mit 30**. Der Computer hält sich auch daran.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps aller Mitspielenden. Laufende Spiele behalten die Summe.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden, Auswahl und Spieltisch im Emulator angesehen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.27.1 (28 December 2026):
- Number rummy: when starting a game you choose how the 30 points for the first meld count: the sum of all rows (as before) or one single row with 30. Update the server first, then all apps.

## Français

Version 0.27.1 (28 décembre 2026) :
- Rummy des chiffres : au début de la partie, on choisit comment comptent les 30 points de la première pose : somme de toutes les suites (comme avant) ou une seule suite de 30. Mettre à jour le serveur d'abord, puis toutes les apps.

---

# Update: Version 0.27.0

Datum: 28. Dezember 2026 · Raus mit dir! in 3D mit Farbwahl, Rommé-Computer baut um

## Deutsch

### Neu
- **🎯 Raus mit dir! – Farbe wählen:** Sieben Farben zur Auswahl, beim Start des Spiels und danach, solange alle eigenen Figuren im Haus stehen.
- **🎯 Raus mit dir! in 3D:** Räumliches Brett, hüpfende Figuren und ein rollender Würfel. Wer rausgeworfen wird, fliegt im hohen Bogen zurück ins Haus.

### Geändert
- **🔢 Zahlen-Rommé, Computer auf Schwer:** Er nimmt jetzt Steine und Joker aus Reihen auf dem Tisch und bildet daraus neue. Leicht und Mittel bleiben wie bisher.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps aller Mitspielenden. Mit selbst gewählten Farben können ältere Apps bei Raus mit dir! nicht mitspielen.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden, Raus mit dir! im Emulator angesehen.
- 40 Rommé-Runden „Schwer“ gegen „Mittel“ am PC durchgespielt: jeder Zug gültig, alle Runden gewonnen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.27.0 (28 December 2026):
- "Raus mit dir!": choose your colour, 3D board with jumping pieces, a rolling die and knocked-out pieces flying back home. Number rummy: on "Schwer" the computer now rearranges the table and takes jokers. Update the server first, then all apps.

## Français

Version 0.27.0 (28 décembre 2026) :
- « Raus mit dir! » : choix de la couleur, plateau en 3D, pions qui sautent, dé qui roule et pions éjectés qui volent jusqu'à leur maison. Rummy des chiffres : au niveau « Schwer », l'ordinateur réorganise la table et récupère les jokers. Mettre à jour le serveur d'abord, puis toutes les apps.

---

# Update: Version 0.26.1

Datum: 28. Dezember 2026 · Schätz-Duell mit Zeitablauf, Turmbau in neuen Farben

## Deutsch

### Geändert
- **📏 Schätz-Duell:** Für jede Frage läuft jetzt die Zeit: 40, 30 oder 20 Sekunden, je nach Stufe. Ist sie um, zählt, was gerade im Feld steht.
- **🏗️ Turmbau:** Neue Farben. Jedes Stockwerk ist anders bunt, vor einem Abendhimmel, der sich mit der Höhe verändert.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps aller Mitspielenden.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden, beide Spiele im Emulator angesehen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.26.1 (28 December 2026):
- "Schätz-Duell" now has a time limit per question (40, 30 or 20 seconds). "Turmbau" has a new colour design. Update the server first, then all apps.

## Français

Version 0.26.1 (28 décembre 2026) :
- « Schätz-Duell » a désormais un temps limité par question (40, 30 ou 20 secondes). « Turmbau » a de nouvelles couleurs. Mettre à jour le serveur d'abord, puis toutes les apps.

---

# Update: Version 0.26.0

Datum: 28. Dezember 2026 · Sieben neue Spiele: Stadt, Land, Fluss, Wortsuche, Raus mit dir!, Labyrinth-Rennen, Schätz-Duell, Entweder – Oder und Turmbau

## Deutsch

### Neu
- **🌍 Stadt, Land, Fluss** (2 bis 8 Personen): Kategorien selbst wählen, Antworten gemeinsam prüfen.
- **🔤 Wortsuche** (1 bis 8): Buchstaben im Raster mit dem Finger verbinden, gegen die Zeit.
- **🎯 Raus mit dir!** (2 bis 4, auch gegen den Computer): Würfeln, ums Feld laufen und andere rauswerfen.
- **🌀 Labyrinth-Rennen** (1 bis 8): Wer findet am schnellsten aus dem zufälligen Irrgarten?
- **📏 Schätz-Duell** (2 bis 8): Wer am nächsten dran liegt, bekommt die meisten Punkte.
- **⚖️ Entweder – Oder** (2 bis 8): Tippen, wie sich das andere Familienmitglied entscheidet.
- **🏗️ Turmbau**: Blöcke im richtigen Moment fallen lassen, mit Familien-Bestenliste.
- Alle außer Turmbau bringen XP und Bonus-XP.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps aller Mitspielenden. Ältere Apps zeigen die neuen Spiele nicht an.
- Die Rundenspiele brauchen eine Verbindung zum Server. Alle spielen dieselbe Runde, jede Person dann, wenn es passt.
- Kennt die Wortsuche ein Wort nicht, entscheiden die anderen, ob es gilt.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: alle sieben Spiele hochkant, Wortsuche, Raus mit dir! und Labyrinth-Rennen auch quer.
- **Noch nicht geprüft:** echte Handys und Tablets, mehrere Geräte gleichzeitig.

## English

Version 0.26.0 (28 December 2026):
- Seven new games: categories by letter ("Stadt, Land, Fluss"), word search in a letter grid ("Wortsuche"), a dice race game ("Raus mit dir!", also against the computer), a maze race, an estimation duel, "Entweder – Oder" (guess what the other person prefers) and the arcade game "Turmbau" (stack blocks). All except "Turmbau" give XP. Update the server first, then all apps.

## Français

Version 0.26.0 (28 décembre 2026) :
- Sept nouveaux jeux : le jeu des catégories par lettre (« Stadt, Land, Fluss »), la recherche de mots dans une grille (« Wortsuche »), un jeu de parcours aux dés (« Raus mit dir! », aussi contre l'ordinateur), une course de labyrinthe, un duel d'estimation, « Entweder – Oder » (deviner la préférence de l'autre) et le jeu d'arcade « Turmbau » (empiler des blocs). Tous sauf « Turmbau » donnent des XP. Mettre à jour le serveur d'abord, puis toutes les apps.

---

# Update: Version 0.25.0

Datum: 28. Dezember 2026 · Drei neue Familienspiele mit XP: Malen & Raten, Schatzsuche auf See und Familien-Paare

## Deutsch

### Neu
- **🎨 Malen & Raten** (2 bis 8 Personen): Eine Person malt ein geheimes Wort, die anderen raten. Sie sehen das Bild live entstehen oder später als Film.
- **🚢 Schatzsuche auf See** (zu zweit oder gegen den Computer): Schiffe und Schatztruhen verstecken und beim anderen suchen. Truhen geben ein Fernrohr oder eine Salve.
- **🎴 Familien-Paare** (1 bis 6 Personen): Gleiche Karten finden, wahlweise mit **Standardmotiven** oder **Fotos aus der Galerie**. Jüngere können einen zweiten Versuch bekommen.
- Alle drei bringen XP, dazu Bonus-XP für erratene Bilder, Truhen und Paare.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps aller Mitspielenden. Ältere Apps zeigen die neuen Spiele nicht an.
- Malen & Raten braucht eine Verbindung zum Server.
- Bei Familien-Paaren mit Fotos stehen nur Alben zur Auswahl, die alle Mitspielenden sehen dürfen.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: alle drei Spiele, hoch und quer.
- **Noch nicht geprüft:** echte Handys und Tablets, Schatzsuche zwischen zwei Geräten.

## English

Version 0.25.0 (28 December 2026):
- Three new family games with XP. "Malen & Raten": one person draws a secret word, the others guess live or later. "Schatzsuche auf See": hide ships and treasure chests and search the other sea, for two or against the computer. "Familien-Paare": find matching cards with standard motifs or photos from your gallery. Update the server first, then all apps.

## Français

Version 0.25.0 (28 décembre 2026) :
- Trois nouveaux jeux familiaux avec XP. « Malen & Raten » : une personne dessine un mot secret, les autres devinent en direct ou plus tard. « Schatzsuche auf See » : cacher des navires et des coffres et fouiller la mer adverse, à deux ou contre l'ordinateur. « Familien-Paare » : retrouver les paires avec des motifs standard ou des photos de la galerie. Mettre à jour le serveur d'abord, puis toutes les apps.

---

# Update: Version 0.24.0

Datum: 28. Dezember 2026 · Würfelglück mit übersichtlichem Punkteblock als Tabelle und schwarzen Augen; Kindergerät: Ausschalten und Lautstärketasten nur mit Eltern-PIN

## Deutsch

### Neu
- **Ausschalten nur mit PIN:** Auf Kindergeräten lässt sich das Ausschaltmenü nur noch mit der Eltern-PIN öffnen.
- **Laut-/Leise-Tasten nur mit PIN:** Die Lautstärketasten sind gesperrt, bis die Eltern-PIN eingegeben wird. Beim Telefonieren bleiben sie frei.
- Einschalten unter **Kindergeräte → Kind → Mehr → Tasten nur mit Eltern-PIN**. Beide Schalter sind zunächst aus.

### Geändert
- **Würfelglück:** Der Punkteblock ist eine Tabelle wie auf Papier und passt mit den Würfeln auf einen Bildschirm. Alle Würfel haben schwarze Augen.

### Behoben
- **Bildschirmsperre und Sperrzeiten:** Der Sperrbildschirm konnte sich sofort wieder schließen, wenn gerade die Kinder-Startseite offen war.

### Hinweis
- Bitte zuerst den Server aktualisieren, dann die Apps der Eltern und Kinder.
- Mit „Ausschalten nur mit PIN“ blendet Android am Kindgerät (als Geräteeigentümer mit Kinder-Startseite) auch Schnelleinstellungen und App-Übersicht aus.
- Der erzwungene Neustart durch sehr langes Drücken der Ein/Aus-Taste lässt sich nicht verhindern.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: Tastensperren mit und ohne Geräteeigentümer-Fixierung, PIN-Freigabe, Bildschirmsperre, Punkteblock hoch und quer.
- **Noch nicht geprüft:** echte Handys.

## English

Version 0.24.0 (28 December 2026):
- Child devices: powering off and the volume keys can be restricted to the parent PIN (two switches, off by default). Volume keys stay available during calls. A forced restart by holding the power key very long cannot be prevented. Update the server first.
- Fixed: the lock screen could close itself when the child home screen was open.
- Dice game: the score sheet is now a table like on paper and fits on one screen together with the dice; all pips are black.

## Français

Version 0.24.0 (28 décembre 2026) :
- Appareils des enfants : l'extinction et les touches de volume peuvent être réservées au code PIN des parents (deux réglages, désactivés par défaut). Les touches de volume restent libres pendant un appel. Un redémarrage forcé par appui très long ne peut pas être empêché. Mettre à jour le serveur d'abord.
- Corrigé : l'écran de verrouillage pouvait se refermer seul lorsque l'accueil enfant était ouvert.
- Jeu de dés : la feuille de score est un tableau comme sur papier et tient sur un écran avec les dés ; tous les points sont noirs.

---

# Update: Version 0.23.0

Datum: 27. Dezember 2026 · Eltern können ihren Standort zeitweise vor Kindern verbergen, nach Ort des Kindes oder nach festem Rhythmus; große Akku-Warnung auf der Kinder-Startseite

## Deutsch

### Neu
- **Standort verbergen nach Ort:** Dein Standort ist für ein Kind verborgen, sobald es eine Sicherheitszone betritt oder sobald es sie verlässt.
- **Standort verbergen nach Rhythmus:** Zum Beispiel alle zwei Wochen von Freitagnachmittag bis Montag früh.
- Regeln gelten für alle oder einzelne Kinder. Jedes Elternteil stellt sie für sich ein, unter **Mehr → Standort teilen**. Dort steht auch, für wen du gerade verborgen bist.
- **Kinder-Startseite, Akku-Warnung:** Bei 15 % oder weniger erscheint bei jedem Einschalten des Displays groß „Akku fast leer!“, bis ein Ladegerät angeschlossen ist. Wegdrücken geht, beim nächsten Einschalten kommt die Meldung wieder.

### Hinweis
- Bitte zuerst den Server aktualisieren. Ohne den neuen Server werden die Regeln nicht gespeichert.
- Infoscreens haben weiterhin ihren eigenen Schalter.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: Verberge-Regeln und Akku-Warnung.
- **Noch nicht geprüft:** echte Handys.

## English

Version 0.23.0 (27 December 2026):
- Parents can hide their location from children at times: while a child is inside a chosen safe zone, while it is outside of it, or on a fixed schedule, for example every two weeks from Friday to Monday morning. Each parent sets this for themselves under "Standort teilen", for all or selected children. Update the server first.
- Child home screen: at 15 % battery or less, a large "please charge" message appears every time the display is turned on until a charger is connected. It can be dismissed.

## Français

Version 0.23.0 (27 décembre 2026) :
- Les parents peuvent masquer temporairement leur position aux enfants : tant qu'un enfant est dans une zone de sécurité choisie, tant qu'il n'y est pas, ou selon un rythme fixe, par exemple toutes les deux semaines du vendredi au lundi matin. Chaque parent le règle pour soi sous « Standort teilen », pour tous les enfants ou certains. Mettre à jour le serveur d'abord.
- Écran d'accueil enfant : à 15 % de batterie ou moins, un grand message demandant de recharger apparaît à chaque allumage de l'écran jusqu'au branchement d'un chargeur. Il peut être fermé.

---

# Update: Version 0.22.0

Datum: 27. Dezember 2026 · Haustiere werden in 6 Monaten groß, sehen in jedem Alter anders aus und verabschieden sich, Schwimmen im See, freie Tiere im Garten, Ballspiel verbessert

## Deutsch

### Neu
- **Haustier, Abschied:** Eine Woche nach dem 6. Monat schwebt das Tier mit einer ruhigen Melodie als Geist in den Himmel, sobald du „Haustier“ öffnest. Danach darfst du dir ein neues Tier aussuchen. Die Fotos bleiben im Album.
- **Haustier, Aussehen:** Jede Altersstufe hat eine eigene Größe und Fellfarbe, vom hellen Baby bis zum weißen Senior.
- **Haustier, Schwimmen:** Dein Tier kann mit Schwimmreifen oder Schwimmflügeln im See schwimmen und bekommt dafür Spaßpunkte.
- **Haustier, freie Tiere:** Tiere, die sich noch niemand ausgesucht hat, laufen jetzt auch im Garten herum.

### Geändert
- **Haustier, Alter:** Ein Tier ist jetzt mit 6 Monaten ein weiser Senior, vorher dauerte es 10 Jahre. Das gilt auch für vorhandene Tiere.
- **Ball spielen:** Dein Tier hüpft bei jedem Tippen, auch ohne Treffer. Ein viel zu früher Tipp kostet nicht mehr den Versuch, und das Zeitfenster ist etwas größer.

### Hinweis
- Bitte Server und Geräte aktualisieren, damit überall dasselbe Alter gilt und Hybrid-Babys ab 3 Monaten möglich sind.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: Altersstufen, Abschied, neues Tier, Schwimmen, freie Tiere und Ballspiel.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.22.0 (27 December 2026):
- Pets now grow up in 6 months instead of 10 years, and every stage has its own size and fur colour. One week after turning 6 months, a pet floats up to the sky as a ghost with a calm melody when its owner opens "Haustier"; then a new pet can be chosen. Pets can go swimming in the pond with a swim ring or armbands for fun points, and animals nobody has chosen yet roam the garden. Ball game: your pet jumps on every tap and the timing is more forgiving. Update the server and all devices.

## Français

Version 0.22.0 (27 décembre 2026) :
- Les animaux grandissent désormais en 6 mois au lieu de 10 ans, et chaque étape a sa taille et sa couleur. Une semaine après ses 6 mois, l'animal s'envole vers le ciel en fantôme, avec une mélodie douce, quand la personne à qui il appartient ouvre « Haustier » ; un nouvel animal peut ensuite être choisi. Les animaux peuvent nager dans l'étang avec une bouée ou des brassards pour gagner des points de plaisir, et ceux que personne n'a choisis se promènent dans le jardin. Jeu de balle : l'animal saute à chaque toucher et le délai est plus souple. Mettre à jour le serveur et tous les appareils.

---

# Update: Version 0.21.0

Datum: 25. Dezember 2026 · Rommé live und mit Vormerken, alle Familienspiele im Querformat, Mühle verbessert

## Deutsch

### Neu
- **Zahlen-Rommé, vormerken:** Eigene Steine schon für den nächsten Zug zu Gruppen zusammenstellen (antippen, dann 📌), auch wenn andere dran sind. Gültige Gruppen legst du mit ▲ auf einmal aus.
- **Zahlen-Rommé, live:** Was jemand gerade auslegt oder umbaut, sehen die anderen sofort auf ihrem Tisch.
- **Querformat:** Alle Familienspiele mit XP-Zeichen nutzen quer den ganzen Bildschirm. Beim Drehen läuft das Spiel weiter.

### Geändert
- **Mühle:** Beim Schließen einer Mühle liegt dein Stein zuerst auf dem Brett. Danach sind die Steine markiert, die du wegnehmen darfst.

### Behoben
- **Zahlen-Rommé:** Beim Drehen des Handys mitten im Zug sprangen gelegte Steine zurück auf die Ablage.
- **Mühle und Dame:** Mögliche Züge der anderen Person sind nicht mehr grün markiert.

### Hinweis
- Für das Live-Auslegen den Server und alle beteiligten Geräte aktualisieren. Mit einem älteren Server läuft das Spiel wie bisher.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: alle zehn Spiele im Querformat, Mühle, Vormerken und Live-Auslegen in beide Richtungen.
- **Noch nicht geprüft:** echte Handys und Tablets.

## English

Version 0.21.0 (25 December 2026):
- Number rummy: group your own tiles for your next turn at any time (tap, then 📌) and lay a valid group with ▲. Everyone sees live what the current player is laying out. All family games with an XP badge now use the full screen in landscape and keep running when you rotate. Nine men's morris: your stone is placed first, then the stones you may take are marked. Update the server and all devices for the live view.

## Français

Version 0.21.0 (25 décembre 2026) :
- Rami : regrouper ses propres pièces pour le prochain tour à tout moment (toucher, puis 📌) et poser un groupe valide avec ▲. Tout le monde voit en direct ce que pose la personne dont c'est le tour. Tous les jeux familiaux avec le badge XP utilisent le plein écran en paysage et continuent après rotation. Jeu du moulin : le pion est d'abord posé, puis les pions à retirer sont marqués. Mettre à jour le serveur et tous les appareils pour la vue en direct.

---

# Update: Version 0.20.3

Datum: 25. Dezember 2026 · Unbegrenzt Fotos hochladen, Bilderrahmen mischt alle Alben

## Deutsch

### Neu
- **Galerie:** Beliebig viele Fotos und Videos auf einmal in ein Album laden, bisher höchstens 30. Das Hochladen läuft im Hintergrund weiter und setzt nach einem Verbindungsabbruch von selbst fort.

### Behoben
- **Bilderrahmen, Hochkant-Bilder:** Der unscharfe Hintergrund links und rechts war pixelig, jetzt ist er weich.
- **Bilderrahmen, zufällige Reihenfolge:** Kam ein Album neu dazu, lief es erst komplett durch, und ein großes Album verdrängte die kleinen. Jetzt wechselt der Rahmen zwischen allen gewählten Alben.

### Geändert
- Jedes Album hat seine eigene Runde: Darin kommt jedes Bild einmal dran, bevor sich eines wiederholt. Aus großen Alben kommen mehr Bilder, Bilder aus kleinen Alben kommen früher wieder.

### Hinweis
- Den Server zuerst aktualisieren: Ein älterer Server nimmt höchstens 60 Dateien je Minute an. Danach die App auf Handys und Bilderrahmen.

### Getestet
- Alle automatischen Tests und der App-Build sind bestanden. Im Emulator: 150 Fotos auf einmal hochgeladen (auch mit Unterbrechung) und der Rand bei Hochkant-Bildern.
- **Noch nicht geprüft:** echte Handys und echter Bilderrahmen.

## English

Version 0.20.3 (25 December 2026):
- Gallery: upload any number of photos and videos at once (previously 30), in the background. Picture frame: the blurred background beside portrait pictures is smooth now. Shuffle now mixes all selected albums instead of playing a newly added or large album in one go. Each album shows every picture once before repeating. Update the app on the frame.

## Français

Version 0.20.3 (25 décembre 2026) :
- Galerie : envoi d'un nombre illimité de photos et vidéos à la fois (30 auparavant), en arrière-plan. Cadre photo : l'arrière-plan flou des images en portrait est maintenant lisse. Le mode aléatoire mélange désormais tous les albums choisis au lieu de passer d'un bloc un album ajouté ou volumineux. Dans chaque album, chaque image passe une fois avant de se répéter. Mettre à jour l'application sur le cadre.

---

# Update: Version 0.20.2

Datum: 25. Dezember 2026 · Zwei weitere Uhren, Sekunden bei jeder Uhr, Wetter-Icon, Bilderrahmen verbessert

## Deutsch

### Neu
- **Vollbild-Uhr:** zwei weitere Stile, jetzt 37: Eisblau und LED-Tafel.
- **Wetter-Icon:** Auf Wunsch steht das aktuelle Wetter als Icon neben dem Datum.

### Geändert
- „Sekunden anzeigen“ wirkt jetzt bei jeder Uhr, auch bei Fein, Buchstabenfeld, In Worten, Zweigeteilt und Einzeiger.
- **Bilderrahmen, zufällige Reihenfolge:** Jedes Bild kommt einmal dran, bevor sich eines wiederholt. Das gilt auch nach einem Neustart oder wenn zwischendurch die Uhr lief.

### Behoben
- **Bilderrahmen:** Ein einzelnes Video lief nur einmal und blieb dann stehen. Es wiederholt sich jetzt endlos.

### Hinweis
- Zuerst den Server aktualisieren. Ein älterer Server speichert die neuen Stile als „Digital“ und verwirft den Schalter für das Wetter-Icon.

### Getestet
- Alle Tests und der App-Build sind bestanden, die Uhren sind im Emulator geprüft.
- **Noch nicht geprüft:** echte Tablets und der Frameo-Rahmen.

## English

Version 0.20.2 (25 December 2026):
- Full-screen clock: two more styles (37 in total), seconds available on every clock, optional icon with the current weather. Picture frame: a single video now loops, and shuffle shows every picture once before repeating. Update the server first.

## Français

Version 0.20.2 (25 décembre 2026) :
- Horloge plein écran : deux styles de plus (37 au total), secondes possibles sur chaque horloge, icône météo en option. Cadre photo : une vidéo seule tourne en boucle, et en mode aléatoire chaque image passe une fois avant de se répéter. Mettre d'abord le serveur à jour.

---

# Update: Version 0.20.1

Datum: 24. Dezember 2026 · 15 weitere Uhren für den Infoscreen

## Deutsch

### Neu
- **Vollbild-Uhr:** 15 weitere Stile, jetzt 35: Elegant, Schreibmaschine, Kontur, Gestapelt, Streifen, Farbverlauf, Retro, Pixel, Quadratisch, Punktkreis, Tortenuhr, Einzeiger, Sonne & Mond, Sanduhr, Wasserstand.

### Geändert
- Leuchtziffern, Punktmatrix, Binär und Buchstabenfeld zeigen keine blassen Platzhalter mehr.

### Hinweis
- Zuerst den Server aktualisieren. Ein älterer Server speichert die neuen Stile als „Digital“.

### Getestet
- Alle Tests und der App-Build sind bestanden, alle neuen und geänderten Uhren sind im Emulator geprüft (Android 8.1).
- **Noch nicht geprüft:** echte Tablets und der Frameo-Rahmen.

## English

Version 0.20.1 (24 December 2026):
- Full-screen clock: 15 more styles, 35 in total. Segment, dot matrix, binary and word clocks no longer show faint placeholders. Update the server first.

## Français

Version 0.20.1 (24 décembre 2026) :
- Horloge plein écran : 15 styles de plus, 35 au total. Les horloges à segments, à points, binaire et à lettres n'affichent plus de repères pâles. Mettre d'abord le serveur à jour.

---

# Update: Version 0.20.0

Datum: 24. Dezember 2026 · Infoscreen: Status mit IP, Vollbild-Uhr, Verbinden per QR-Code

## Deutsch

### Neu
- **Status der Infoscreens:** Unter Mehr → Infoscreens zeigt ein grüner Punkt „Verbunden“, ein roter „Getrennt“, dazu IP-Adresse und zuletzt gesehen.
- **Vollbild-Uhr:** 20 Stile, Hintergrundfarbe wählbar, immer oder zu festen Zeiten.
- **Verbinden ohne Kamera:** Der Infoscreen zeigt einen QR-Code, ein Elternhandy im selben Heimnetz scannt ihn und verbindet das Gerät.

### Hinweis
- Zuerst den Server aktualisieren, dann die Apps. Die Datenbank wird dabei automatisch erweitert.
- Die Vollbild-Uhr gibt es nur in der App, nicht im Infoscreen im Browser.

### Getestet
- Alle Tests und der App-Build sind bestanden. Verbinden, Status und alle 20 Uhren sind im Emulator geprüft (Android 8.1 als Infoscreen).
- **Noch nicht geprüft:** echte Tablets, der Frameo-Rahmen und das Scannen mit einer echten Kamera.

## English

Version 0.20.0 (24 December 2026):
- Info screens show their status (green dot connected, red dot disconnected), IP address and last contact in the parent app.
- Full-screen clock with 20 styles and a selectable background colour, always on or at set times.
- Pairing without a camera: the info screen shows a QR code, a parent's phone on the same home network scans it.
- Update the server first, then the apps.

## Français

Version 0.20.0 (24 décembre 2026) :
- L'application des parents affiche l'état des écrans d'information (point vert connecté, point rouge déconnecté), l'adresse IP et le dernier contact.
- Horloge plein écran avec 20 styles et couleur de fond au choix, en permanence ou à heures fixes.
- Connexion sans caméra : l'écran d'information affiche un code QR, le téléphone d'un parent sur le même réseau domestique le scanne.
- Mettre d'abord le serveur à jour, puis les applications.

---

# Update: Version 0.19.11

Datum: 24. Dezember 2026 · Home-Taste am Infoscreen erscheint erst beim Antippen

## Deutsch

### Geändert
- **Infoscreen:** Die Home-Taste zum Entsperren ist ausgeblendet. Sie erscheint, sobald jemand den Bildschirm berührt, und verschwindet nach 8 Sekunden wieder.

### Getestet
- Alle Tests und der App-Build sind bestanden, das Ein- und Ausblenden ist im Emulator geprüft.
- **Noch nicht geprüft:** echte Tablets und der Frameo-Rahmen.

## English

Version 0.19.11 (24 December 2026):
- Info screen: the Home button for unlocking is hidden. It appears when the screen is touched and disappears after 8 seconds.

## Français

Version 0.19.11 (24 décembre 2026) :
- Écran d'information : le bouton d'accueil est masqué. Il apparaît quand on touche l'écran et disparaît après 8 secondes.

---

# Update: Version 0.19.10

Datum: 24. Dezember 2026 · Infoscreen entsperren

## Deutsch

### Neu
- **Home-Taste halten:** Unten im Infoscreen gibt es eine kleine Home-Taste. 5 Sekunden halten löst die Fixierung. Danach lassen sich Startbildschirm und Einstellungen öffnen oder der Infoscreen wieder fixieren.
- **Aus der Eltern-App:** *Mehr → Infoscreens* → Fernbedienung → **Entsperren** und **Fixieren**.
- **Home-Taste am Gehäuse:** Geht ebenfalls, wenn am Tablet einmal die Bedienungshilfe „Familyplaner Home-Taste“ eingeschaltet wird.

### Hinweis
- Zuerst den Server aktualisieren, dann Infoscreen und Elternhandy. Ein älterer Server lehnt den neuen Befehl ab.
- Die Home-Taste kann jeder am Tablet halten, auch Kinder.

### Behoben
- Ein früherer Infoscreen, der als Handy oder Tablet eines Familienmitglieds neu beitritt, fragt nicht mehr nach dem Anheften.
- Am Rand des Infoscreens blieb auf manchen Geräten ein heller Streifen frei.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator mit aktuellem Android und mit Android 8.1: Taste kurz und lang halten, wieder fixieren, Entsperren und Fixieren aus der Ferne.
- Nur mit aktuellem Android: Home-Taste am Gehäuse und verwaltetes Gerät.
- **Noch nicht geprüft:** echte Tablets und der Frameo-Rahmen.

## English

Version 0.19.10 (24 December 2026):
- Info screen: hold the new Home button at the bottom for 5 seconds to unlock the pinned screen. A physical Home button works too once the accessibility service "Familyplaner Home-Taste" is switched on.
- Parents can unlock and lock an info screen from *Mehr → Infoscreens* → remote control. Update the server first.

## Français

Version 0.19.10 (24 décembre 2026) :
- Écran d'information : maintenir 5 secondes le nouveau bouton d'accueil en bas de l'écran pour le déverrouiller. Un bouton d'accueil physique fonctionne aussi après activation du service d'accessibilité « Familyplaner Home-Taste ».
- Les parents peuvent déverrouiller et verrouiller un écran depuis *Mehr → Infoscreens* → télécommande. Mettre d'abord le serveur à jour.

---

# Update: Version 0.19.9

Datum: 24. Dezember 2026 · Infoscreen auf Frameo-Bilderrahmen abgesichert

## Deutsch

### Behoben
- **Frameo-Bilderrahmen:** Als Infoscreen meldete sich die App als Startbildschirm an. Der Rahmen startet aber nur mit seiner Frameo-App richtig und konnte beim Einschalten hängen bleiben. Frameo bleibt jetzt Startbildschirm, der Infoscreen öffnet sich danach von selbst darüber. Eine frühere Anmeldung nimmt das Update zurück.

### Hinweis
- **Frameo-Rahmen erst ab 0.19.9 als Infoscreen verbinden** und Frameo dort nie deaktivieren.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator mit Android 8.1 und einer Attrappe der Frameo-App: Mit 0.19.8 erschien beim Einschalten ein Auswahlfenster statt der Rahmen-App. Mit 0.19.9 startet die Rahmen-App, danach der Infoscreen.
- **Noch nicht geprüft:** ein echter Rahmen mit Frameo.

## English

Version 0.19.9 (24 December 2026):
- Frameo picture frames: the info screen no longer registers as the home screen, because these frames only finish starting with their own app. Frameo starts first, then the info screen opens on top.
- Use a Frameo frame as an info screen only with 0.19.9 or later, and never disable Frameo.

## Français

Version 0.19.9 (24 décembre 2026) :
- Cadres photo Frameo : l'écran d'information ne devient plus l'écran d'accueil, car ces cadres ne démarrent correctement qu'avec leur propre application. Frameo démarre d'abord, puis l'écran d'information s'ouvre par-dessus.
- N'utiliser un cadre Frameo comme écran d'information qu'à partir de la version 0.19.9 et ne jamais désactiver Frameo.

---

# Update: Version 0.19.8

Datum: 23. Dezember 2026 · Updates installieren sich selbst, Display bleibt im Spiel an, Wetter antippen

## Deutsch

### Neu
- **Updates von selbst:** Neue App-Versionen werden im WLAN geladen und installiert, sobald niemand die App benutzt. Ab Android 12 ohne Rückfrage von Android. Ältere Geräte laden von selbst und brauchen noch einen Tipp auf die Meldung.
- **Infoscreens** öffnen sich nach einem Update selbst wieder.

### Behoben
- **Spiele:** Das Display ging nach der Wartezeit von Android aus, obwohl ein Spiel offen war. Es bleibt jetzt an, bis 30 Minuten niemand das Gerät berührt.
- **Heute:** Das Wetter in der Begrüßung ließ sich nicht antippen. Es öffnet jetzt die Wetter-Ansicht.

### Hinweis
- **Auf 0.19.8 noch einmal wie bisher aktualisieren.** Erst danach geht es von selbst.
- Google Play Protect kann bei einer neuen Version fragen, ob es die App prüfen soll. Das kann die App nicht verhindern.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator (Android 17): Wetter als Kachel und in der Begrüßung, Display im Spiel und in der Übersicht, Update laden, Verlassen der App, abgelehnte Prüfung, Meldung antippen, Infoscreen nach dem Update.
- **Noch nicht geprüft:** eine stille Installation bis zum Ende. Im Emulator hielt Google Play Protect sie an.

## English

Version 0.19.8 (23 December 2026):
- New app versions download on Wi-Fi and install themselves when nobody is using the app. Android 12 and later does not ask; older devices still need one tap.
- Update to 0.19.8 by hand once; later versions install themselves. Google Play Protect may still ask to scan a new version.
- The display stays on during a game, until the device has not been touched for 30 minutes.
- Tapping the weather in the greeting on the Today page opens the weather view.

## Français

Version 0.19.8 (23 décembre 2026) :
- Les nouvelles versions se téléchargent en Wi-Fi et s'installent seules quand personne n'utilise l'application. À partir d'Android 12, sans question ; les appareils plus anciens demandent encore un appui.
- Passer une dernière fois à la version 0.19.8 à la main. Google Play Protect peut encore proposer une analyse.
- L'écran reste allumé pendant un jeu, jusqu'à 30 minutes sans toucher l'appareil.
- Toucher la météo dans l'accueil ouvre la page météo.

---

# Update: Version 0.19.7

Datum: 23. Dezember 2026 · Spiele-Tablet, Infoscreen-Display aus und an mit Nachtmodus, Haustiere, Rommé-Fehler behoben

## Deutsch

### Neu
- **Spiele-Tablet:** Ein Tablet mit dem Profil einer Person verknüpfen, das nur die Familienspiele zeigt. Alles andere sperrt der Server. *Mehr → Angemeldete Geräte → Spiele-Tablet verbinden*.
- **Infoscreen:** Display aus der Ferne aus- und einschalten. „App starten“ weckt auch den Bildschirm. Nachtmodus mit festen Zeiten.
- **Haustiere:** Futter auswählen und beim Fressen zusehen, im Nest schlafen und aufwecken, Ball-Spiel beim Zusammenspielen.
- **Zahlen-Rommé:** Nach den ersten 30 Punkten im selben Zug die Reihen auf dem Tisch benutzen und umbauen.

### Behoben
- **Zahlen-Rommé:** Gegen den Computer wurde ein gültiger erster Zug mit Joker-Reihe nach „Fertig“ zurückgesetzt.
- **Privater Chat:** Empfangene Nachrichten waren eingerückt.
- **Haustiere:** fehlende Augen und gestreifte Schatten.
- **Neu beigetretene Geräte** bekamen Änderungen und Fernbefehle erst nach dem nächsten Öffnen der App.

### Geändert
- Lehnt der Server einen Spielzug ab, zeigt die App einen Hinweis.

### Hinweis
- **Zuerst den Server aktualisieren, dann die Apps.** Der Rommé-Fehler steckte im Server. Infoscreens brauchen ebenfalls 0.19.7.

### Getestet
- Alle Tests und der App-Build sind bestanden, darunter der gemeldete Rommé-Zug und die Sperren des Spiele-Tablets.
- Im Emulator: Spiele-Tablet, privater Chat, Display aus und an, „App starten“ bei schlafendem Display. Im Browser: Haustiere und Infoscreen.
- **Noch nicht geprüft:** ein echtes Wand-Tablet, der Nachtmodus über eine ganze Nacht.

## English

Version 0.19.7 (23 December 2026):
- Games tablet: link a tablet to one person's profile; it shows the family games only. The server blocks everything else.
- Info screen: switch the display off and on remotely, wake it when starting the app, and set night hours.
- Pets: choose food and watch it being eaten, sleep in a nest, wake them up, and play a small ball game together. Missing eyes and striped shadows are fixed.
- Number rummy: after laying 30 points you may rearrange the table in the same turn. A valid first turn against the computer is no longer reset.
- Private chat: received messages are aligned to the left.
- Update the server first, then the apps.

## Français

Version 0.19.7 (23 décembre 2026) :
- Tablette de jeux : une tablette liée au profil d'une personne n'affiche que les jeux de la famille. Le serveur bloque tout le reste.
- Écran d'information : éteindre et rallumer l'écran à distance, le réveiller au démarrage de l'application, horaires de nuit.
- Animaux : choisir la nourriture, dormir dans un nid, réveiller l'animal et jouer à un petit jeu de balle. Yeux manquants et ombres rayées corrigés.
- Rami des nombres : après 30 points, on peut réorganiser la table dans le même tour. Un premier tour valable contre l'ordinateur n'est plus annulé.
- Chat privé : les messages reçus sont alignés à gauche.
- Mettre à jour d'abord le serveur, puis les applications.

---

# Update: Version 0.19.6

Datum: 22. Dezember 2026 · Sudoku-XP nach Stufe, Rommé: mehrere Steine auswählen, Profilbild beim Anrufen

## Deutsch

### Neu
- **Zahlen-Rommé:** Mehrere Steine einer gelegten Reihe auswählen und zusammen verschieben.

### Behoben
- **Drehen im Spiel:** Nach dem Öffnen über eine Chat-Nachricht sprang die App beim Drehen aus dem Spiel zurück in den Chat.

- **Sudoku-XP:** Allein gelöst gab es immer 10 XP. Jetzt sind es 10 / 15 / 25 (Leicht / Mittel / Schwer), ungelöst beendet 3.
- **Profilbild beim Anrufen:** Bei langsamer Verbindung erschien nur der Anfangsbuchstabe. Jetzt kommt sofort das Vorschaubild, danach das scharfe Foto.

### Geändert
- **Anruf-Meldung:** Läuft der Anrufdienst (TURN), ist aber von diesem Handy aus nicht erreichbar, sagt die App das jetzt genau.
- **Anleitung-Anrufe.md:** neue Firewall-Regel für Server und WLAN in getrennten Netzen (VLANs).

### Hinweis
- **Server und App aktualisieren:** Die XP vergibt der Server. Die Firewall-Regel richtet ihr selbst ein.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator: Der Chat-Fehler war mit 0.19.5 nachstellbar und ist mit 0.19.6 weg. Drei Steine einer Reihe zusammen verschoben.
- Profilbild mit verzögertem großem Foto: vorher Buchstabe, jetzt Bild. Sudoku-XP per automatischem Test.
- **Noch nicht geprüft:** ein Anruf von außen ins WLAN mit der neuen Firewall-Regel.

## English

Version 0.19.6 (22 December 2026):
- Number rummy: select several tiles of a laid row and move them together.
- Rotating the phone in a game no longer jumps back to a chat opened from a notification.
- Clearer message when the call relay (TURN) is running but this phone cannot reach it. The call guide (German) describes the firewall rule for separate networks.
- Sudoku now gives 10 / 15 / 25 XP by level (3 if ended unsolved).
- The profile picture appears immediately in calls, even on slow connections.
- Update both the server and the app.

## Français

Version 0.19.6 (22 décembre 2026) :
- Rami des nombres : sélectionner plusieurs tuiles d'une même rangée et les déplacer ensemble.
- Tourner le téléphone pendant un jeu ne ramène plus au chat ouvert depuis une notification.
- Message plus clair si le relais d'appel (TURN) fonctionne mais reste inaccessible depuis ce téléphone.
- Le Sudoku rapporte 10 / 15 / 25 XP selon le niveau (3 s'il n'est pas résolu).
- La photo de profil s'affiche tout de suite pendant les appels.
- Mettre à jour le serveur et l'application.

---

# Update: Version 0.19.5

Datum: 22. Dezember 2026 · App-Anrufe über Bluetooth-Headset, Profilbild beim Anrufen

## Deutsch

### Neu
- **Ton-Auswahl im Anruf:** Mit verbundenem Headset zwischen Bluetooth, Kabel-Headset, Telefon und Lautsprecher wechseln.

### Behoben
- **Bluetooth-Headset:** Es klingelte im Headset, das Gespräch lief aber nur am Handy. Jetzt laufen Ton und Mikrofon über das Headset.
- **Profilbild:** Beim Anrufen erschienen nur die Anfangsbuchstaben statt des Fotos.
- **Haustier:** Die aufsteigenden Herzen standen auf dem Kopf.

### Hinweis
- Nur App-Update nötig.
- Die Tasten am Headset nehmen App-Anrufe noch nicht an und legen nicht auf.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator: Profilbild beim Anrufen, Umschalten auf Lautsprecher, Auflegen. Im Browser: Herzen richtig herum.
- **Noch nicht geprüft:** ein echtes Gespräch über ein Bluetooth-Headset. Der Emulator hat kein Bluetooth-Headset.

## English

Version 0.19.5 (22 December 2026):
- App calls now use a connected Bluetooth headset for sound and microphone. You can switch between Bluetooth, wired headset, phone and speaker during a call.
- The call screen shows the other person's profile picture.
- The rising hearts in the pet game are the right way up.
- App update only.

## Français

Version 0.19.5 (22 décembre 2026) :
- Les appels passent désormais par le casque Bluetooth connecté (son et micro). Pendant l'appel, vous choisissez entre Bluetooth, casque filaire, téléphone et haut-parleur.
- L'écran d'appel affiche la photo de profil de l'autre personne.
- Les cœurs du jeu des animaux sont à l'endroit.
- Mise à jour de l'application uniquement.

---

# Update: Version 0.19.4

Datum: 22. Dezember 2026 · Favoriten unter „Mehr“, „Zuletzt geöffnet“ zuverlässiger

## Deutsch

### Neu
- **Favoriten** unter „Mehr“ direkt unter der Suchleiste: eigene Lieblings-Bereiche über „Hinzufügen“ bzw. „Bearbeiten“ auswählen. Unter *Design* oder *Kacheln anpassen* ein- und ausschaltbar.

### Behoben
- **Zuletzt geöffnet:**
  - Kalender, Aufgaben, Karte und Chat wurden gezählt, aber nicht angezeigt.
  - Unterseiten (ein Spiel, ein Chat, ein Rezept, über Benachrichtigungen geöffnet) wurden gar nicht erfasst. Dadurch wirkte die Liste wie eingefroren.
  - Jetzt zeigt sie bis zu zwei Zeilen.

### Hinweis
- Nur App-Update nötig.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator geprüft, im Kinder- und im Eltern-Modus:
  - sechs Bereiche nacheinander geöffnet, über „Mehr“ und über die Startseite; die Liste war jedes Mal aktuell;
  - Favoriten hinzugefügt;
  - Aufgaben erscheint in „Zuletzt geöffnet“.
- Den Fall „hängt nach mehr als 4 Bereichen“ konnte ich im Emulator nicht nachstellen. Die beiden Lücken oben sind die wahrscheinliche Ursache.

## English

Version 0.19.4 (22 December 2026):
- New favourites section at the top of „Mehr“. You can switch it on or off.
- „Recently opened“ now includes the bottom-bar areas and sub-pages such as a game or recipe, and shows up to two rows.
- App update only.

## Français

Version 0.19.4 (22 décembre 2026) :
- Nouvelle section de favoris en haut de « Mehr », activable ou désactivable.
- « Récemment ouverts » inclut aussi les onglets du bas et les sous-pages (un jeu, une recette), sur deux lignes au maximum.
- Mise à jour de l'application uniquement.

---

# Update: Version 0.19.3

Datum: 22. Dezember 2026 · Moderne Kacheln mit einstellbaren Farben, „Haustier“ als Spiele-Kachel, XP-Zeichen

## Deutsch

### Neu
- **Moderne Kacheln** in der ganzen App: Farbverlauf und bunte Symbole wie bei den Familienspielen. Unter *Design → Kachelfarben* lassen sie sich auf die klassischen Kacheln zurückschalten.
- **Kachelfarben einstellen:** Intensität, Farbverlauf und Deckkraft, mit einer Vorschaukachel, die sich beim Schieben sofort ändert.
- **XP-Zeichen** auf allen Spiele-Kacheln, die Erfahrungspunkte bringen.

### Geändert
- Die **3D-Tierwelt heißt jetzt „Haustier“** und steht als Kachel bei den Familienspielen. Auch die Benachrichtigungen sind umbenannt.

### Behoben
- „Wetter-Blau“ unter *Design → Erscheinungsbild* wurde umgebrochen.

### Hinweis
- App- und Server-Update. Der Server verschickt jetzt die Haustier-Benachrichtigungen mit dem neuen Namen.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Im Emulator mit Beispieldaten angesehen:
  - Startseite, „Mehr“, Kinder-Modus, Familienspiele mit Haustier und XP-Zeichen;
  - die Kachelfarben-Regler mit Live-Vorschau;
  - „Wetter-Blau“ ohne Umbruch.
- Nicht auf einem echten Handy geprüft.

## English

Version 0.19.3 (22 December 2026):
- Modern tiles across the app: gradient tiles with colourful icons. You can switch back to the classic tiles.
- Tile intensity, gradient and opacity are adjustable, with a live preview tile.
- The 3D pet world is now called „Haustier“ and appears as a games tile.
- An XP badge marks games that award XP.
- Fixed a line break in „Wetter-Blau“.

## Français

Version 0.19.3 (22 décembre 2026) :
- Tuiles modernes dans toute l'application : tuiles en dégradé avec des icônes colorées. Les tuiles classiques restent disponibles.
- L'intensité, le dégradé et l'opacité des tuiles sont réglables, avec un aperçu en direct.
- Le monde animal 3D s'appelle désormais « Haustier » et apparaît comme une tuile de jeu.
- Un badge XP signale les jeux qui rapportent de l'XP.
- Correction d'un retour à la ligne dans « Wetter-Blau ».

---

# Update: Version 0.19.2

Datum: 22. Dezember 2026 · Flipper: Kugel blieb im Loch „Andocken“ hängen (endlos Super-Jackpot)

## Deutsch

### Behoben
- **Flipper:** Die Kugel kam aus dem Loch „Andocken“ nicht mehr heraus, und es gab endlos „Super-Jackpot!“. Ursache: Beim Auswerfen stand die Kugel noch im Loch und wurde sofort wieder eingefangen. Jetzt wird sie am Rand ausgeworfen, und das Loch fängt sie erst nach 0,8 Sekunden wieder.

### Hinweis
- Nur App-Update nötig.

### Getestet
- App-Build ist bestanden.
- 80 automatische Läufe mit einer und mit zwei Kugeln: Die Kugel wird jedes Mal genau einmal eingefangen und kommt wieder heraus.
- Nicht auf einem Handy geprüft.

## English

Version 0.19.2 (22 December 2026): pinball fix. The ball no longer gets stuck in the „Andocken“ saucer, which used to repeat „Super-Jackpot!“ endlessly. App update only.

## Français

Version 0.19.2 (22 décembre 2026) : correction du flipper. La bille ne reste plus bloquée dans le trou « Andocken », qui répétait « Super-Jackpot! » sans fin. Mise à jour de l'application uniquement.

---

# Update: Version 0.19.1

Datum: 22. Dezember 2026 · Familienspiele als bunte Kacheln, neuer Flipper-Tisch „Sternenstation“ in 3D-Optik

## Deutsch

### Geändert
- **Familienspiele:** Alle Spiele als einheitliche Kacheln mit Farbverlauf, ohne Bereiche. Neue, modernere Symbole.
- **Flipper:** neuer Weltraum-Tisch „Sternenstation“ in schräger 3D-Ansicht. Neue Elemente: Bumper-Nest mit Rampe, Orbits, Fallziele, Andocken-Loch, Kickback, oberer Flipper, Multiball, Missionen mit Stationslevel und Ballrettung.

### Behoben
- Zeilenumbruch mitten in „Schlangen-Party“ auf der Kachel.
- Flipper: Die Kugel blieb auf den Flippern liegen und fiel oft zurück in den Abschuss-Kanal. Jetzt gibt es eine Klappe, die den Kanal nach dem Abschuss schließt.

### Hinweis
- Nur App-Update nötig.

### Getestet
- Alle Tests und der App-Build sind bestanden.
- Flipper automatisch geprüft:
  - Die Kugel rollt von ruhenden Flippern ab.
  - Hochgezogene Flipper halten sie.
  - In 200 Zufallsläufen fiel sie nie in den Abschuss-Kanal.
- Flipper im Browser angesehen.
- Nicht auf einem Handy geprüft, auch die neuen Kacheln nicht.

## English

Version 0.19.1 (22 December 2026):
- All family games are now shown as uniform gradient tiles with new icons.
- Pinball: the ball no longer rests on the flippers, and a gate closes the launch lane after launch.
- Pinball has a new space table, „Sternenstation“, in a tilted 3D view. It adds a ramp, a bumper nest, drop targets, orbits, a saucer, a kickback, multiball and missions.
- App update only.

## Français

Version 0.19.1 (22 décembre 2026) :
- Tous les jeux de la famille s'affichent en tuiles colorées avec de nouvelles icônes.
- Flipper : la bille ne reste plus sur les flippers, et un clapet ferme le couloir de lancement.
- Nouvelle table spatiale « Sternenstation » en vue 3D inclinée. Elle ajoute une rampe, des bumpers, des cibles tombantes, des orbites, un trou, un kickback, la multibille et des missions.
- Mise à jour de l'application uniquement.

---

# Update: Version 0.19.0

Datum: 22. Dezember 2026 · Neue Spiele (Schlangen-Party live, Blocksturz, Flipper, Würfelglück), CPU/RAM im Server-Zustand, Server-Update aus der App

## Deutsch

### Neu
- **Arcade** unter Familienspiele:
  - **Schlangen-Party:** alle aus der Familie live auf einem Spielfeld, mit Computer-Schlangen.
  - **Blocksturz:** Fallsteine-Puzzle.
  - **Flipper:** Neon-Flipper.
  - Jedes Arcade-Spiel hat eigene Bestwerte und eine Familien-Bestenliste.
- **Würfelglück:** Würfelspiel mit fünf Würfeln und 13 Feldern, reihum gespielt.
- **Server-Zustand:**
  - Zeigt jetzt die Auslastung von Prozessor und Arbeitsspeicher.
  - Neuer Knopf **„Server aktualisieren“**. Er fragt wie am Server, ob Fotos und Videos mitgesichert werden sollen.

### Hinweis
- **Server-Update nötig:** einmal am Server `sudo familyplaner-update` ausführen. Das richtet auch das Update aus der App ein (neuer Systemdienst `familyplaner-update-app.path`). Ab dann geht das Update auch aus der App.
- Ältere Apps zeigen die neuen Spiele nicht an.

### Getestet
- Alle Tests und der App-Build sind bestanden, ebenso neue Tests für Würfelglück, das Schlangen-Spielfeld, die Bestwerte, die Auslastung und den Update-Auftrag.
- Am Test-Server geprüft: Die Schlangen-Party verbindet sich (etwa 8 Stände pro Sekunde, 4 Computer-Schlangen), eine falsche Anmeldung wird abgewiesen, und die Update-Abfrage antwortet richtig.
- Die drei Arcade-Seiten wurden im Browser geprüft.
- Nicht geprüft: auf einem Handy und das Update aus der App auf einem echten Linux-Server.

## English

Version 0.19.0 (22 December 2026):
- New arcade games with family high scores: Snake Party (live, everyone in one arena, plus computer snakes), Blocksturz (falling blocks) and Flipper (pinball).
- New turn-based dice game „Würfelglück“.
- Server status now shows CPU and RAM usage, and parents can update the server from the app. The app asks whether photos and videos should be included in the backup.
- Server update required: run `sudo familyplaner-update` once on the server.

## Français

Version 0.19.0 (22 décembre 2026) :
- Nouveaux jeux d'arcade avec meilleurs scores de la famille : Snake Party (en direct, toute la famille dans une même arène, avec des serpents ordinateur), Blocksturz (blocs qui tombent) et Flipper.
- Nouveau jeu de dés « Würfelglück », chacun son tour.
- L'état du serveur affiche l'utilisation du processeur et de la mémoire, et les parents peuvent mettre à jour le serveur depuis l'application. L'application demande si les photos et vidéos doivent être sauvegardées.
- Mise à jour du serveur nécessaire : exécuter une fois `sudo familyplaner-update` sur le serveur.

---

# Update: Version 0.18.4

Datum: 22. Dezember 2026 · Tierwelt: Kamera folgt dem Tier, Karte erst bei Auswahl, Draufsicht

## Deutsch

### Geändert
- **3D-Tierwelt:** Ohne Auswahl Garten im Vollbild. Tier antippen öffnet die Tier-Karte, und die Kamera folgt dem Tier. ✕ oder Tippen auf die Wiese schließt.
- ☰ öffnet die Familien-Übersicht (Quest, Hybrid-Anfragen, alle Tiere, Challenge, Alben).
- Mit zwei Fingern nach unten wischen kippt die Kamera bis zur Draufsicht.
- Kleine Tiere lassen sich leichter antippen.

### Hinweis
- Nur App-Update nötig.

### Getestet
- App-Build und Tests bestanden. Im Browser (375 × 812) geprüft: Vollbild ohne Auswahl, Antippen mit Kamera-Folgen, Schließen, Draufsicht per Zwei-Finger-Wischen. Nicht auf einem Gerät ausprobiert.

## English

Version 0.18.4 (22 December 2026): the 3D pet world shows the garden full screen until you tap an animal; then the camera follows it and its card opens. ☰ opens the family overview. Swipe down with two fingers to tilt to a top view. App update only.

## Français

Version 0.18.4 (22 décembre 2026) : le monde animal 3D affiche le jardin en plein écran jusqu'à ce qu'on touche un animal ; la caméra le suit alors et sa fiche s'ouvre. ☰ ouvre la vue d'ensemble de la famille. Glisser vers le bas avec deux doigts pour une vue de dessus. Mise à jour de l'application uniquement.

---

# Update: Version 0.18.3

Datum: 22. Dezember 2026 · Tierwelt: Vollbild, hochkant und quer, Garten startete auf Handys nicht richtig

## Deutsch

### Behoben
- **3D-Tierwelt** zeigte auf Handys nach dem Anlegen des Tiers nur die obere Zeile der Tier-Karte, der Garten fehlte. Ursache: Der Garten war für Handys zu aufwendig (Fell mit vielen Schichten, volle Auflösung), und das Tier stand hochkant außerhalb des Bildausschnitts.

### Geändert
- Vollbild, hochkant (Garten oben, Karte unten) und quer (nebeneinander). Zurück-Knopf und Knopf zum Ausblenden der Karte im Garten.
- Kamera schaut beim Öffnen auf das eigene Tier.
- Handys: halb so viele Fellschichten, geringere Auflösung, einfachere Schatten, 30 Bilder/s.
- Stürzt die 3D-Ansicht ab, bleibt die App offen und zeigt einen Hinweis. Fehler der Seite landen im Geräte-Protokoll (Kennung „PetWorld“).

### Hinweis
- Nur App-Update nötig.

### Getestet
- Automatische Tests und App-Build bestanden. Layout hochkant (375 × 812) und quer (812 × 375) im Browser mit Beispieldaten geprüft. Nicht auf einem Gerät ausprobiert.

## English

Version 0.18.3 (22 December 2026): the 3D pet world now runs full screen in portrait and landscape, with a back button and a button to hide the card. Fixed the garden not showing on phones (lighter rendering on phones, camera now centres on your own pet). App update only.

## Français

Version 0.18.3 (22 décembre 2026) : le monde animal 3D s'affiche en plein écran en portrait et en paysage, avec un bouton retour et un bouton pour masquer la fiche. Correction du jardin qui ne s'affichait pas sur téléphone (rendu allégé, caméra centrée sur son propre animal). Mise à jour de l'application uniquement.

---

# Update: Version 0.18.2

Datum: 22. Dezember 2026 · Rommé: Joker-Reihen schon beim ersten Auslegen

## Deutsch

### Geändert
- **Zahlen-Rommé:** Beim ersten Auslegen zählen für die 30 Punkte weiterhin nur Reihen ohne Joker. Im selben Zug dürfen jetzt zusätzlich eigene Reihen mit Joker gelegt werden (z. B. 10 11 12 und dazu 5 6 ★ 8).

### Hinweis
- Server-Update nötig (`sudo familyplaner-update`).

### Getestet
- Automatische Tests bestanden (neu: Erstauslage mit zusätzlicher Joker-Reihe, nur Joker-Reihe weiterhin verboten). Nicht auf einem Gerät ausprobiert.

## English

Version 0.18.2 (22 December 2026): Number rummy – the first 30 points must still come from rows without a joker, but additional rows with a joker may now be laid in the same turn. Requires the server update.

## Français

Version 0.18.2 (22 décembre 2026) : Rami des chiffres – les 30 premiers points doivent toujours venir de séries sans joker, mais d'autres séries avec joker peuvent désormais être posées au même tour. Mise à jour du serveur nécessaire.

---

# Update: Version 0.18.1

Datum: 22. Dezember 2026 · Tierwelt: Erinnerungsfotos, Hybrid-Album, Wochen-Quests, Hunger-Erinnerung

## Deutsch

### Neu
- **Erinnerungsfotos** aus dem 3D-Garten, automatisch bei Einzug, Hybrid-Geburt und neuer Lebensstufe.
- **Album** und **Hybrid-Album** (alle Hybrid-Babys mit Eltern und Geburtstag).
- **Wochen-Quest** für die ganze Familie. Geschafft gibt es 3 Leckerlis für alle.
- **Benachrichtigungen:** Hunger oder Müdigkeit des eigenen Tiers (höchstens einmal täglich, 9–19 Uhr), Hybrid-Anfragen, neue und geschaffte Wochen-Quests.

### Hinweis
- Server-Update nötig (`sudo familyplaner-update`). Keine Datenbank-Änderung (neue Datensatz-Typen `pet_photo`, `pet_quest`).

### Getestet
- Automatische Tests bestanden (neu: Quest-Zähler je Person, Foto-Prüfung, Leckerli-Belohnung). Fotos, Quest-Anzeige und Album im Browser mit Beispieldaten geprüft. Nicht auf einem Gerät ausprobiert.

## English

Version 0.18.1 (22 December 2026): pet world memory photos (manual and automatic at milestones), photo album and hybrid album, weekly family quests (3 treats for everyone when completed), and notifications for a hungry or tired pet, hybrid requests and quests. Requires the server update.

## Français

Version 0.18.1 (22 décembre 2026) : photos souvenirs dans le monde animal (manuelles et automatiques aux étapes clés), album photo et album des hybrides, quêtes familiales hebdomadaires (3 friandises pour tous) et notifications pour un animal affamé ou fatigué, les demandes d'hybride et les quêtes. Mise à jour du serveur nécessaire.

---

# Update: Version 0.18.0

Datum: 22. Dezember 2026 · 3D-Tierwelt: eigenes Tierbaby im Familiengarten

## Deutsch

### Neu
- **3D-Tierwelt** (*Familienspiele*): Jede Person sucht sich ein Tier aus (jede Art nur einmal je Familie). Es wächst in 10 echten Jahren vom Baby zum weisen Senior heran.
- Pflege nur für das eigene Tier: Füttern, Pflegen, Schlafen legen, Leckerli geben. Leckerlis gibt es für erledigte Aufgaben.
- Andere Tiere besuchen: winken und zum Spielen einladen bringt Herzen.
- Familien-Challenge „Futter-Regen“ und Hybrid-Babys (Anfrage und Zustimmung beider Seiten, gemeinsame Pflege).
- Benachrichtigung an die Familie, wenn ein neues Tier einzieht.

### Hinweis
- Server-Update nötig (`sudo familyplaner-update`). Keine Datenbank-Änderung: Die Tiere sind normale Datensätze, die der Server prüft.
- Die 3D-Bibliothek Three.js (MIT-Lizenz) ist in der App enthalten. Der Garten läuft ohne Internet.

### Getestet
- Automatische Tests bestanden (neu: Altern, Pflege, Prüfregeln für Tierarten, Besitz, Herzen und Hybride). Garten-Seite im Browser mit Beispieldaten geprüft. Nicht auf einem Gerät ausprobiert.

## English

Version 0.18.0 (22 December 2026): new 3D pet world in Family games. Everyone adopts one animal baby (each species once per family), which grows up over 10 real years. Only owners feed and care for their pet; others can visit, wave and invite to play (hearts). Includes a family challenge and hybrid babies with consent of both sides. Requires the server update.

## Français

Version 0.18.0 (22 décembre 2026) : nouveau monde animal en 3D dans les jeux de famille. Chaque personne adopte un bébé animal (chaque espèce une seule fois par famille) qui grandit pendant 10 années réelles. Seuls les propriétaires le nourrissent et le soignent ; les autres peuvent rendre visite, saluer et inviter à jouer (cœurs). Avec un défi familial et des bébés hybrides (accord des deux côtés). Mise à jour du serveur nécessaire.

---

# Update: Version 0.17.0

Datum: 22. Dezember 2026 · Sudoku, Wahrheit oder Pflicht, Du-bist-dran-Signal, Rommé zum Ziehen, Kalender-Tagesfenster

## Deutsch

### Neu
- Familienspiel **Sudoku**: alle lösen gleichzeitig dasselbe Rätsel, mit Fortschritt der anderen, Fehlern, Zeit und Platzpunkten.
- Familienspiel **Wahrheit oder Pflicht** mit über 100 familienfreundlichen Karten in drei Stufen.
- Alle Spiele: kurzes Vibrieren und Aufleuchten „Du bist dran!“, wenn man bei offenem Spiel an die Reihe kommt.
- Kalender: Tag antippen öffnet ein Fenster mit den Terminen des Tages – ansehen, bearbeiten oder neuen Termin für diesen Tag anlegen.

### Geändert
- Zahlen-Rommé: Steine per Finger auf den Tisch ziehen (oder antippen und Ziel antippen); keine ＋-Zeichen mehr, nichts verschiebt sich.

### Getestet
- Automatische Tests bestanden (neu: Sudoku eindeutig lösbar, gleichzeitiges Lösen und Server-Prüfung, Punkte; Wahrheit oder Pflicht Runden und Punkte). Nicht auf einem Gerät ausprobiert.

## English

Version 0.17.0 (22 December 2026): new family games Sudoku (everyone solves the same puzzle at the same time) and Truth or Dare; a short vibration and "It's your turn!" flash in all games; Number Rummy now uses drag and drop; tapping a calendar day opens a pop-up to view, edit or add events for that day.

## Français

Version 0.17.0 (22 décembre 2026) : nouveaux jeux familiaux Sudoku (tout le monde résout la même grille en même temps) et Action ou Vérité ; courte vibration et « C’est ton tour ! » dans tous les jeux ; le Rami des chiffres se joue par glisser-déposer ; toucher un jour du calendrier ouvre une fenêtre pour voir, modifier ou ajouter des rendez-vous.

---

# Update: Version 0.16.9

Datum: 21. Dezember 2026 · Zahlen-Rommé: Querformat nur beim Drehen, Vollbild, Anlegen beim ersten Auslegen, gezogener Stein markiert

## Deutsch

### Geändert
- Zahlen-Rommé dreht den Bildschirm nicht mehr selbst. Im Hochformat gibt es eine eigene Ansicht; quer gedreht füllt der Spieltisch den ganzen Bildschirm (ohne Kopfzeile und Systemleisten).
- Beim ersten Auslegen darf man anlegen, sobald eigene Reihen mit 30 Punkten (ohne Joker) liegen.
- Der zuletzt gezogene Stein ist hellgrün markiert.

### Getestet
- Automatische Tests bestanden (neu: Anlegen beim ersten Auslegen, kein Umbauen, gezogener Stein gemerkt). Nicht auf einem Gerät ausprobiert.

## English

Version 0.16.9 (21 December 2026): Number Rummy no longer forces landscape – portrait gets its own layout, and turning the phone sideways shows the game table in full screen without bars. After a 30-point first meld you may add tiles to melds on the table in the same turn, and the last drawn tile is highlighted.

## Français

Version 0.16.9 (21 décembre 2026) : le Rami des chiffres ne force plus le mode paysage – le mode portrait a sa propre disposition, et en tournant le téléphone la table de jeu s’affiche en plein écran sans barres. Après une première pose de 30 points, on peut compléter les combinaisons de la table dans le même tour, et la dernière tuile piochée est mise en évidence.

---

# Update: Version 0.16.8

Datum: 21. Dezember 2026 · Zahlen-Rommé als Spieltisch im Querformat

## Deutsch

### Geändert
- Zahlen-Rommé im Querformat: Mitspielende links, Tisch in der Mitte, eigene Steine unten auf einer Holzablage, rechts Punkte, 789/777 und der große Ziehen-Knopf mit Stapelzahl (wird nach dem Legen zu „Fertig“).

### Getestet
- Automatische Tests bestanden, App gebaut. Nicht auf einem Gerät ausprobiert.

## English

Version 0.16.8 (21 December 2026): Number Rummy now uses a landscape game-table layout – players on the left, table in the middle, your tiles on a wooden rack at the bottom, sort and draw buttons on the right.

## Français

Version 0.16.8 (21 décembre 2026) : le Rami des chiffres s’affiche en paysage comme une table de jeu – joueurs à gauche, table au centre, vos tuiles sur un chevalet en bas, boutons de tri et de pioche à droite.

---

# Update: Version 0.16.7

Datum: 21. Dezember 2026 · Zahlen-Rommé: vorne anlegen, Erstauslage ohne Joker, Grün statt Orange

## Deutsch

### Neu
- Zahlen-Rommé: Steine lassen sich mit **＋** auch vorne an eine Reihe anlegen (Joker rutscht dann nach vorn).

### Geändert
- Erstes Auslegen (30 Punkte) nur ohne Joker – auch beim Computer.
- Farbe Orange durch Grün ersetzt; jeder Stein trägt zusätzlich ein Zeichen (● ■ ▲ ◆).

### Getestet
- Automatische Tests bestanden (neu: vorne anlegen mit Joker, Erstauslage ohne Joker). Nicht auf einem Gerät ausprobiert.

## English

Version 0.16.7 (21 December 2026): Number Rummy – tiles can be added at the front of a run, the first 30-point meld must not use jokers, orange tiles are now green and every tile shows a colour symbol.

## Français

Version 0.16.7 (21 décembre 2026) : Rami des chiffres – on peut poser des tuiles au début d’une suite, la première pose de 30 points se fait sans joker, les tuiles orange deviennent vertes et chaque tuile porte un symbole de couleur.

---

# Update: Version 0.16.6

Datum: 21. Dezember 2026 · Zahlen-Rommé, Mühle-Regel, Spiele gesammelt löschen, Vorlesen

## Deutsch

### Neu
- Familienspiel **Zahlen-Rommé** für 2–4 Personen, auch mit dem Computer: Zahlensteine zu Folgen und Gruppen auslegen, anlegen und umbauen; wer zuerst alle Steine los ist, gewinnt die Runde.
- **Alle löschen** für beendete Spiele in der Spieleliste.

### Geändert
- Mühle: Steine in einer Mühle sind immer geschützt, auch bei den letzten drei Steinen.

### Behoben
- Vorlesen (Kinder-Modus, Essensplan) blieb stumm: Die Sprachausgabe wird unter Android 11+ gefunden, startet nach einem Ausfall neu und wird vom Kinderschutz nicht angehalten.

### Hinweis
- Zahlen-Rommé sehen nur Apps ab 0.16.6. Server und Apps aktualisieren.

### Getestet
- Automatische Tests bestanden (neu: Reihen/Joker, erstes Auslegen 30 Punkte, Umbauen und Rundensieg, Server lehnt gefälschte Stände ab, ganze Spiele mit Computer auf allen Stufen, Mühle-Schutz). Nicht auf einem Gerät ausprobiert.

## English

Version 0.16.6 (21 December 2026): new family game "Number Rummy" (2–4 players, optionally with the computer), delete all finished games at once, mill stones are always protected in Nine Men's Morris, text-to-speech fixed on Android 11+.

## Français

Version 0.16.6 (21 décembre 2026) : nouveau jeu familial « Rami des chiffres » (2 à 4 joueurs, avec l’ordinateur si on veut), suppression de toutes les parties terminées en une fois, au jeu du moulin les pions d’un moulin sont toujours protégés, synthèse vocale réparée sous Android 11+.

---

# Update: Version 0.16.5

Datum: 20. Dezember 2026 · Fahrplan: ganzen Aushang fotografieren

## Deutsch

### Neu
- Fahrplan: **📷 Ganzer Aushang** erkennt die Spalten Montag – Donnerstag, Freitag, Samstag und Sonntag/Feiertag und füllt alle Felder auf einmal; Linie und Richtung werden mit übernommen.
- Eigener Freitag-Plan (Feld „Freitag (nur wenn abweichend)“).

### Behoben
- Beim Foto-Import landeten alle Zeiten unter „Montag – Freitag“; Freitag, Samstag, Sonntag und Feiertag blieben leer.

### Getestet
- Automatische Tests bestanden (neu: Aushang mit getrennter Freitag-Spalte, Mo–Fr in einer Spalte, umgebrochene Zeile, schräges Foto, Nachbaraushang am Rand, Freitag-Plan am Freitag). Nicht mit echten Fotos auf einem Handy ausprobiert.

## English

Version 0.16.5 (20 December 2026): timetable import reads the whole poster – Monday–Thursday, Friday, Saturday and Sunday/holiday columns are recognised separately, with a separate Friday schedule.

## Français

Version 0.16.5 (20 décembre 2026) : l’import d’horaires lit l’affiche entière – les colonnes lundi–jeudi, vendredi, samedi et dimanche/jours fériés sont reconnues séparément, avec un horaire du vendredi distinct.

---

# Update: Version 0.16.4

Datum: 20. Dezember 2026 · Nachrichten auf dem Gerät, Essensplan, Galerie, Quiz-Profilbilder, Knöpfe ohne Querscrollen

## Deutsch

### Neu
- Familien-Quiz: Nach der eigenen Antwort zeigen Profilbilder, wer welche Antwort gewählt hat.
- Chat-Bilder, Sprachnachrichten und Dateien werden dauerhaft auf dem Gerät gespeichert; die Benachrichtigungsliste ebenso.

### Geändert
- Essensplan: heutiger Tag ganz oben, vergangene Tage der Woche am Ende.
- Knopf- und Auswahlreihen in der ganzen App brechen um, statt seitlich über den Bildschirm zu scrollen.
- „So sammelst du XP“: Eintrag zur Familieninsel entfernt; App-Suche mit Mühle und Dame.

### Behoben
- Galerie: Anzahl der Einträge unten links abgeschnitten.
- Foto-Ansicht: Bildunterschrift und Kommentare lagen unter der Navigationsleiste bzw. hinter der Tastatur.

### Getestet
- Automatische Tests bestanden (neu: Quiz-Auswahl je Runde). Nicht auf Geräten ausprobiert.

## English

Version 0.16.4 (20 December 2026): family quiz shows the avatars of players on the answers they chose; chat images, voice messages, files and the notification list are kept on the device; meal plan starts with today; button rows wrap instead of scrolling sideways; gallery count and photo comments are no longer cut off.

## Français

Version 0.16.4 (20 décembre 2026) : le quiz familial affiche les photos de profil des joueurs sur les réponses choisies ; les images, messages vocaux et fichiers du chat ainsi que la liste des notifications sont conservés sur l’appareil ; le planning des repas commence par aujourd’hui ; les rangées de boutons passent à la ligne au lieu de défiler ; le nombre d’éléments de la galerie et les commentaires des photos ne sont plus coupés.

---

# Update: Version 0.16.3

Datum: 19. Dezember 2026 · Mühle und Dame, Videos im Bilderrahmen, Sicherung ohne Medien

## Deutsch

### Neu
- Familienspiele **Mühle** und **Dame** – zu zweit oder gegen den Computer (Leicht, Mittel, Schwer).
- Familien-Quiz: rund 9.700 Fragen statt 108, neue Kategorien Geschichte, Musik & Kunst, Körper & Gesundheit, Berufe & Alltag.
- Server-Sicherung ohne Fotos und Videos: `sudo familyplaner-update` fragt „Fotos und Videos (Medien) mitsichern? [J/n]“ (Enter = ja). Ohne Nachfrage: `sudo familyplaner-update --media` bzw. `sudo familyplaner-update --nomedia`. Auch `backup.sh --nomedia /ziel` und `update.sh --nomedia`.
- Elternhandys wandeln Galerie-Videos im Hintergrund (WLAN + Laden) in eine Fassung um, die auch alte Tablets abspielen (H.264, 720p).

### Geändert
- **Familieninsel entfernt.** Neue Insel-Spiele sind nicht mehr möglich, alte werden ausgeblendet; verdiente XP bleiben.

### Behoben
- Videos im Bilderrahmen wurden nicht abgespielt: Das Tablet konnte H.265-Videos neuer Handys nicht dekodieren, und das Video lag hinter der Bildfläche. Jetzt wird die umgewandelte Fassung genommen und das Video richtig angezeigt; nicht abspielbare Videos werden übersprungen statt schwarz zu bleiben.

### Hinweis
- Server zuerst aktualisieren. Beim ersten Update auf 0.16.3 läuft noch das alte `familyplaner-update` (ohne Nachfrage, ohne `--nomedia`) – also einmal nur `sudo familyplaner-update`. Ab dem nächsten Update gibt es die Abfrage.
- Mindestens ein Elternhandy auf 0.16.3 bringen und im WLAN laden lassen, damit die Videos umgewandelt werden.
- Eine Sicherung mit `--nomedia` enthält keine Fotos, Videos und Dateien. Zwischendurch vollständig sichern.

### Getestet
- Automatische Tests bestanden (neu: Mühle – Brett, Mühle schließen und Stein wegnehmen, Verlust mit 2 Steinen; Dame – Schlagpflicht, Mehrfachsprung, Dame-Umwandlung, fliegende Dame; ganze Partien gegen den Computer auf allen Stufen mit Server-Prüfung; Server – Videofassung hochladen und abrufen, Rechte). Skripte nur auf Syntax geprüft. Spiele, Video-Umwandlung und Abfrage beim Update nicht auf Geräten bzw. am Server ausprobiert.

## English

Version 0.16.3 (19 December 2026): new family games Nine Men's Morris and Checkers (two players or against the computer); the Family Island game was removed; the family quiz now has about 9,700 questions and four new categories; photo frame videos play again – parent phones convert H.265 videos to H.264 in the background (Wi-Fi and charging) for older tablets; `sudo familyplaner-update` asks whether photos and videos should be included in the backup, or use `--media` / `--nomedia`.

## Français

Version 0.16.3 (19 décembre 2026) : nouveaux jeux familiaux Moulin et Dames (à deux ou contre l’ordinateur) ; le jeu « Île familiale » a été supprimé ; le quiz familial compte désormais environ 9 700 questions et quatre nouvelles catégories ; les vidéos du cadre photo sont de nouveau lues – les téléphones des parents convertissent les vidéos H.265 en H.264 en arrière-plan (Wi-Fi et en charge) pour les anciennes tablettes ; `sudo familyplaner-update` demande si les photos et vidéos doivent être sauvegardées, ou utiliser `--media` / `--nomedia`.

---

# Update: Version 0.16.2

Datum: 19. Dezember 2026 · Infoscreen fernsteuern, Absturz am Infoscreen behoben, Quiz-Kategorie reihum

## Deutsch

### Neu
- *Mehr → Infoscreens*: Infoscreen-App vom Elterngerät **starten** und **aktualisieren**.

### Geändert
- Familien-Quiz: Jede Runde wählt ein anderer Spieler die Kategorie (reihum), nicht mehr nur, wer das Spiel gestartet hat.

### Behoben
- Absturz am Infoscreen kurz nach dem Start auf langsamen Tablets (Hintergrunddienst für Anrufe meldete sich nicht rechtzeitig bei Android).

### Hinweis
- Server zuerst aktualisieren (`sudo familyplaner-update`), dann den Infoscreen einmal von Hand auf 0.16.2 bringen. Danach geht es aus der Ferne.

### Getestet
- Automatische Tests bestanden (neu: Fernbefehle nur von Eltern und nur an Infoscreens, Quiz-Wahl reihum). Fernstart und Fernupdate nicht auf Geräten ausprobiert.

## English

Version 0.16.2 (19 December 2026): parents can start and update the infoscreen app remotely; fixed a crash on slow infoscreen tablets shortly after start; family quiz – players take turns choosing the category.

## Français

Version 0.16.2 (19 décembre 2026) : les parents peuvent démarrer et mettre à jour l’application de l’écran d’information à distance ; correction d’un plantage au démarrage sur les tablettes lentes ; quiz familial – les joueurs choisissent la catégorie à tour de rôle.

---

# Update: Version 0.16.1

Datum: 19. Dezember 2026 · Strichmännchen-Regel, Hochformat im Bilderrahmen

## Deutsch

### Geändert
- Strichmännchen: Wer richtig rät, bleibt dran; erst ein Fehler gibt den Zug weiter.
- Bilderrahmen: Hochformat-Fotos ganz, mit weichgezeichnetem Hintergrund links und rechts.

### Behoben
- Bilderrahmen blinkte beim Bildwechsel (neues Bild kurz sichtbar, dann wieder das alte) und war zwischendurch schwarz: Fotos werden jetzt vorab vollständig geladen.

### Getestet
- Automatische Tests bestanden (neu: Zugwechsel nur bei Fehlern, Reihenfolge nach Abgleich). Nicht auf Geräten ausprobiert.

## English

Version 0.16.1 (19 December 2026): hangman – a player keeps the turn until a wrong guess; photo frame – portrait photos shown in full with a blurred background, no more flicker or black gaps between photos.

## Français

Version 0.16.1 (19 décembre 2026) : pendu – le joueur garde la main jusqu’à une erreur ; cadre photo – photos en portrait entières avec fond flouté, plus de clignotement ni d’écran noir entre les photos.

---

# Update: Version 0.16.0

Datum: 19. Dezember 2026 · Infoscreen als digitaler Bilderrahmen

## Deutsch

### Neu
- Infoscreen wahlweise als **Bilderrahmen**: Fotos und Videos aus Galerie-Alben, Übergänge (Überblenden, Schieben, Zoomen, Schwenk, Drehen, gemischt), Uhr/Datum/Familienname bleiben stehen, Vollbild im Kioskmodus.
- **Ordner vom Handy freigeben**: ein Ordner wird als Album automatisch abgeglichen (alle 6 Stunden im WLAN).

### Hinweis
- Server zuerst aktualisieren (`sudo familyplaner-update`), dann Eltern-Apps und Infoscreens.

### Getestet
- Automatische Tests bestanden (neu: Wiedergabeliste, Übergänge, Rechte des Bilderrahmens). Nicht auf Geräten ausprobiert.

## English

Version 0.16.0 (19 December 2026): the infoscreen can run as a digital photo frame (gallery photos and videos, transitions, clock/date/family name stay visible, kiosk fullscreen); share a phone folder as an auto-synced album.

## Français

Version 0.16.0 (19 décembre 2026) : l’écran d’information peut servir de cadre photo numérique (photos et vidéos de la galerie, transitions, heure/date/nom de famille, plein écran kiosque) ; partager un dossier du téléphone comme album synchronisé.

---

# Update: Version 0.15.1

Datum: 19. Dezember 2026 · Eigene Regeln pro Kindgerät

## Deutsch

### Neu
- Kinderschutz-Regeln pro Gerät: Ein Zweitgerät (z. B. Tablet) desselben Kindes kann eigene Zeiten, Apps, Startseite und Sperren bekommen.
- Bereiche (Rechte) pro Gerät begrenzen: Wie Konto / Nur lesen / Aus.

### Hinweis
- Server zuerst aktualisieren (`sudo familyplaner-update`), dann alle Apps.

### Getestet
- Automatische Tests bestanden (neu: Server-Test mit Zweitgerät, Grenzen, Status und Freigabe). Nicht auf Geräten ausprobiert.

## English

Version 0.15.1 (19 December 2026): per-device child protection rules (e.g. a home tablet) and per-device permission limits for the same child account.

## Français

Version 0.15.1 (19 décembre 2026) : règles de protection par appareil (p. ex. tablette à la maison) et droits limités par appareil pour le même compte enfant.

---

# Update: Version 0.15.0

Datum: 19. Dezember 2026 · Eigene Rechte für Tagesablauf & Co., Rechte sortierbar

## Deutsch

### Neu
- Eigene Rechte (Aus / Lesen / Schreiben) für Tagesablauf, Routinen, Zettel-Scanner und Level & Sticker. Bisherige Stufen werden übernommen.
- Rechte-Liste alphabetisch (A–Z) oder wie in der App sortierbar.

### Hinweis
- Server zuerst aktualisieren (`sudo familyplaner-update`), dann die Apps.

### Getestet
- Automatische Tests bestanden (neuer Test für die übernommenen Rechte). Nicht auf Geräten ausprobiert.

## English

Version 0.15.0 (19 December 2026): separate permissions for day plans, routines, scanner and level & stickers (existing levels are carried over); permission list sortable A–Z.

## Français

Version 0.15.0 (19 décembre 2026) : droits séparés pour le déroulé de la journée, les routines, le scanner et les niveaux & autocollants (niveaux existants repris) ; liste des droits triable A–Z.

---

# Update: Version 0.14.9

Datum: 19. Dezember 2026 · Kinder-Startseite: Hintergrundbild, Apps ausblenden

## Deutsch

### Neu
- Hintergrundbild der Kinder-Startseite wählbar (Uhr gedrückt halten).
- Apps auf der Kinder-Startseite ausblenden und wieder einblenden.

### Behoben
- Inhalt unter der Uhr ließ sich nur einmal wechseln.
- SOS-Knopf auf der Startseite ohne weiße Kachel und Text.

### Getestet
- Automatische Tests bestanden. Nicht auf dem Kindgerät installiert (nicht per USB verbunden).

## English

Version 0.14.9 (19 December 2026): kid launcher background image, hide/unhide apps, content under the clock can be changed any time, compact SOS button.

## Français

Version 0.14.9 (19 décembre 2026) : image de fond de l’écran d’accueil enfant, masquer des applis, contenu modifiable à tout moment, bouton SOS compact.

---

# Update: Version 0.14.8

Datum: 18. Dezember 2026 · Kinder-Startseite zum Selbstgestalten

## Deutsch

### Neu
- Apps auf der Kinder-Startseite per Gedrückthalten verschieben; Favoritenleiste unten mit bis zu 5 Apps.
- Inhalt unter der Uhr vom Kind wählbar (Wo ist …?, Status, Aufgaben, Abholen, Essen, Anrufen, Karte …).
- Eltern können Notruf 112/110 auf der Startseite ausblenden und einen SOS-Knopf einblenden.

### Behoben
- Familyplaner-Kachel mit richtigem App-Logo; Telefon nicht mehr doppelt.

### Getestet
- Automatische Tests bestanden; Installation auf dem Kindgerät.

## English

Version 0.14.8 (18 December 2026): kid launcher — drag apps to reorder, dock with up to 5 favourites, child-selectable content under the clock, parents can hide 112/110 and show an SOS button; real app logo, no duplicate phone tile.

## Français

Version 0.14.8 (18 décembre 2026) : écran d’accueil enfant personnalisable (déplacer les applis, barre de 5 favoris, contenu au choix), 112/110 masquables et bouton SOS activable par les parents.

---

# Update: Version 0.14.7

Datum: 18. Dezember 2026 · Kinder-Startseite, Freigabe vorzeitig beenden, PIN-Freigabe ab 1 Minute

## Deutsch

### Neu
- Kinder-Startseite (Familyplaner-Launcher) für Kindgeräte mit Geräteeigentümer: Uhrzeit, Restzeit, Aufgaben, nur erlaubte Apps, Notruf. Ein- und ausschaltbar in der Eltern-App.
- Knopf „Kinderschutz wieder aktivieren“: beendet eine Eltern-PIN-Freigabe sofort.
- Eltern-PIN-Freigabe auch für 1, 5 und 10 Minuten.

### Getestet
- Automatische Tests bestanden; Installation auf dem Kindgerät.

## English

Version 0.14.7 (18 December 2026): kid launcher for device-owner child phones (clock, remaining time, tasks, only allowed apps, emergency); parents can end a PIN unlock early; PIN unlock also for 1, 5 and 10 minutes.

## Français

Version 0.14.7 (18 décembre 2026) : écran d’accueil enfant (lanceur Familyplaner) ; les parents peuvent mettre fin à un déverrouillage par PIN ; déverrouillage aussi pour 1, 5 et 10 minutes.

---

# Update: Version 0.14.6

Datum: 18. Dezember 2026 · „Immer erlaubt“ auf dem Sperrbildschirm, Notruf 112/110

## Deutsch

### Neu
- Apps mit „Immer erlaubt“ lassen sich bei Bildschirmsperre, „Gesperrt“ und Sperrzeit vom Sperrbildschirm aus öffnen – sonst nichts.
- Notruf-Knöpfe 112 und 110 auf dem Sperrbildschirm.

### Getestet
- Automatische Tests bestanden; Installation auf dem Kindgerät.

## English

Version 0.14.6 (18 December 2026): "Always allowed" apps can be opened from the lock screen during screen lock, lock and blocked times; emergency buttons 112/110 always available.

## Français

Version 0.14.6 (18 décembre 2026) : les applications « Toujours autorisées » restent accessibles depuis l’écran de verrouillage ; boutons d’urgence 112/110.

---

# Update: Version 0.14.5

Datum: 18. Dezember 2026 · Kinderschutz-Regeln greifen zuverlässig, Absturz Offline-Karte behoben

## Deutsch

### Behoben
- Die App „Einstellungen“ wurde trotz „Immer erlaubt“ gesperrt (galt als Launcher).
- Absturz beim Herunterladen der Offline-Karte.
- „Jetzt sperren“ in der Kindergeräte-Übersicht sperrt den Bildschirm wie „Gerät → Bildschirm → Sperren“ (Eltern-PIN, Tasten aus).
- Sperrzeiten wirken ebenso: Sperrbildschirm sofort über jeder App, Entsperren nur mit Eltern-PIN.
- Diagnose: Das Kindgerät protokolliert empfangene Regeln und Befehle (`adb logcat -s FPGuard`).

### Getestet
- Automatische Tests bestanden; am Kindgerät (moto e13) geprüft: Chrome gesperrt, Einstellungen frei.

## English

Version 0.14.5 (18 December 2026): Settings app was blocked despite "Always allowed" (treated as launcher) – fixed; offline map download crash fixed; rule/command logging on child devices; "Lock now" and blocked times now behave like the screen lock (parent PIN, keys disabled).

## Français

Version 0.14.5 (18 décembre 2026) : l’application Paramètres était bloquée malgré « Toujours autorisée » – corrigé ; plantage du téléchargement de la carte hors ligne corrigé.

---

# Update: Version 0.14.4

Datum: 18. Dezember 2026 · Gesperrte Apps am Kindgerät werden wieder freigegeben

## Deutsch

### Behoben
- Auf Kindgeräten mit Geräteeigentümer blieben angehaltene Apps (z. B. Einstellungen) trotz Freigabe oder Eltern-PIN gesperrt. Sie werden jetzt automatisch freigegeben.
- ntfy (Push) wird nie gesperrt.

### Getestet
- Automatische Tests bestanden; auf dem Kindgerät (moto e13) installiert und Freigabe geprüft.

## English

Version 0.14.4 (18 December 2026): Apps suspended by parental control on device-owner child phones (e.g. Settings) stayed blocked despite approval or parent PIN; fixed. ntfy is never blocked.

## Français

Version 0.14.4 (18 décembre 2026) : les applications suspendues sur l’appareil enfant (p. ex. Paramètres) restaient bloquées malgré l’autorisation ou le code PIN ; corrigé. ntfy n’est jamais bloqué.

---

# Update: Version 0.14.3

Datum: 18. Dezember 2026 · Einheitliche Symbol-Kacheln überall, harte Bildschirmsperre

## Deutsch

### Neu
- Auch die Einstellungen unter „Mehr“ erscheinen als Symbol-Kacheln.
- Alle kleinen Kacheln sind gleich groß; der Name steht einzeilig und vollständig darin.
- Neuer Standard: ohne Themen-Überschriften, 4 Kacheln nebeneinander.
- Bildschirmsperre am Kindgerät (Geräteeigentümer): Systemtasten, Statusleiste und Power-Menü sind gesperrt, der Powerknopf schaltet nur das Display.
- Neue App-Regel **„Gesperrt mit PIN“**: Die App öffnet sich am Kindgerät nach Eingabe der Eltern-PIN für eine gewählte Zeit.

### Getestet
- App und Server gebaut, automatische Tests bestanden. Nicht auf einem Handy getestet.

## English

Version 0.14.3 (18 December 2026):
- Settings under "More" shown as icon tiles; all small tiles equal size with single-line labels; default: no section headings, 4 per row.
- Child device screen lock (device owner): system keys, status bar and power menu disabled; power button only toggles the display.
- New app rule "Locked with PIN": the app opens after the parent PIN is entered.

## Français

Version 0.14.3 (18 décembre 2026) :
- Réglages sous « Plus » en petites tuiles ; toutes les tuiles de même taille, libellé sur une ligne ; par défaut sans rubriques, 4 par ligne.
- Verrouillage de l’appareil enfant (propriétaire de l’appareil) : touches système, barre d’état et menu marche/arrêt désactivés.
- Nouvelle règle « Verrouillée par PIN » : l’application s’ouvre après saisie du code PIN parental.

---

# Update: Version 0.14.2

Datum: 18. Dezember 2026 · Kindergeräte und Infoscreens aktualisieren sich selbst, README überarbeitet

## Deutsch

### Neu
- **Automatische Updates auf verwalteten Geräten:** Kindergeräte mit Geräteeigentümer und Infoscreens laden neue Versionen vom Server selbst und installieren sie still, auch bei „Keine Apps installieren“.
- Die App prüft alle 15 Minuten im Hintergrund auf eine neue Version; die Update-Benachrichtigung kommt so auch ohne Push.
- README mit vollständiger, nach Themen geordneter Übersicht aller Funktionen.

### Getestet
- App und Server gebaut, automatische Tests bestanden. Nicht getestet: automatisches Update am Kindgerät (braucht eine neuere Version auf dem Server).

## English

Version 0.14.2 (18 December 2026):
- Managed child devices and info screens download and install new versions from the server on their own, even when app installs are blocked.
- Background check for new versions every 15 minutes. README overview rewritten.

## Français

Version 0.14.2 (18 décembre 2026) :
- Les appareils enfants gérés et les écrans d’information téléchargent et installent eux-mêmes les nouvelles versions, même si l’installation d’applications est bloquée.
- Vérification en arrière-plan toutes les 15 minutes. Présentation du README remaniée.

---

# Update: Version 0.14.1

Datum: 18. Dezember 2026 · Bildschirmsperre mit Eltern-PIN, Absturz auf Android 13 behoben, Anruf-Hinweis nach Updates

## Deutsch

### Neu und behoben
- **Bildschirm sperren** am Kindgerät gilt jetzt, bis die Eltern-PIN eingegeben wird; das Kind kann die Sperre nicht mehr einfach aufheben. Eltern können auch aus der Eltern-App entsperren.
- **Absturz behoben:** Auf Android 13 und älter stürzte die App ab, sobald ein Status gesetzt war („Wo ist …?“ auf der Kinder-Startseite).
- **Anruf-Hinweis:** Android setzt „Vollbild-Benachrichtigungen“ bei jedem Update zurück. Die App empfiehlt jetzt „Über anderen Apps einblenden“, das erhalten bleibt; dann erscheint kein Hinweis mehr.
- **Kindgerät-Updates:** „Keine Apps installieren“ blockiert das Familyplaner-Update nicht mehr. Für das Update auf 0.14.1 den Schalter einmal kurz ausschalten.

### Getestet
- App und Server gebaut, automatische Tests bestanden (neu: Bildschirmsperre, Status bis Tagesende). Absturz-Fix auf dem Kindgerät (Android 13) geprüft.

## English

Version 0.14.1 (18 December 2026):
- Remote screen lock on a child device now stays until the parent PIN is entered.
- Fixed a crash on Android 13 and older when a member status was set.
- Call screen hint: recommends "Display over other apps", which survives app updates.

## Français

Version 0.14.1 (18 décembre 2026) :
- Le verrouillage à distance de l’appareil de l’enfant reste actif jusqu’à la saisie du code PIN parental.
- Correction d’un plantage sous Android 13 et versions antérieures lorsqu’un statut était défini.
- Écran d’appel : l’application recommande « Afficher par-dessus les autres applications », conservé lors des mises à jour.

---

# Update: Version 0.14.0

Datum: 18. Dezember 2026 · Startseite frei gestalten, Zutaten auswählen, Rezept aus dem Essensplan, Push bei neuer Version

## Deutsch

### Neu
- **Startseite:** Bereiche standardmäßig als kleine Symbol-Kacheln (wie „Zuletzt geöffnet“). Je Kachel wählbar: Nur Symbol, Liste, Kachel, Breit oder Mit Inhalt; Symbole je Zeile 3 bis 6; Reihenfolge, Farben und Ausblenden wie bisher.
- **Rezept → Einkaufsliste:** Zutaten per Häkchen auswählen; was schon auf der Liste steht, ist nicht angehakt.
- **Essensplan:** Gerichte aus einem Rezept haben ein Buch-Symbol und den Knopf „Rezept öffnen“.
- **Push bei neuer Version:** Benachrichtigung auf allen Handys mit älterer App, sobald eine neue Version auf dem Server liegt.

### Getestet
- App und Server gebaut, automatische Tests bestanden (neu: Update-Meldung einmal je Version, nicht für ältere Versionen). Nicht auf einem echten Handy getestet.

## English

Version 0.14.0 (18 December 2026):
- Home screen: areas shown as small icon tiles by default; per tile choose icon, list, tile, wide or with content.
- Pick recipe ingredients with checkboxes before adding them to the shopping list.
- Meal plan: open the linked recipe directly.
- Push notification when a new app version is available on the server.

## Français

Version 0.14.0 (18 décembre 2026) :
- Écran d’accueil : petites icônes par défaut ; pour chaque tuile, au choix icône, liste, tuile, large ou avec contenu.
- Choisir les ingrédients d’une recette par cases à cocher avant de les ajouter à la liste de courses.
- Menu de la semaine : ouvrir directement la recette liée.
- Notification push lorsqu’une nouvelle version de l’application est disponible.

---

# Update: Version 0.13.3

Datum: 18. Dezember 2026 · Mitglied erneut einladen – gleiche ID, alles bleibt erhalten

## Deutsch

### Neu
- **Erneut einladen:** In *Familienmitglieder* (QR-Symbol) und bei *Daten ehemaliger Mitglieder* einen neuen Code für ein bestehendes Mitglied erzeugen. Wer damit beitritt, ist wieder dasselbe Mitglied mit derselben ID; Stundenplan, Taschengeld, Rechte, Kinderschutz usw. bleiben.
- Wahlweise **bisherige Geräte abmelden** (neues Handy) oder zusätzliches Gerät. Gültigkeit 1 Stunde, 1 Tag oder 7 Tage.
- Entfernte Mitglieder werden beim Beitritt mit dem Code wieder aktiv.

### Getestet
- App und Server gebaut, automatische Tests bestanden (neu: gleiche ID beim Beitritt, alte Geräte abgemeldet, entferntes Mitglied zurück mit allen Einträgen). Nicht getestet: Beitritt auf einem echten Handy.

## English

Version 0.13.3 (18 December 2026):
- Re-invite an existing (or removed) member with a new code: joining keeps the same member ID, so all entries, permissions and settings stay. Optionally sign out the member's previous devices.

## Français

Version 0.13.3 (18 décembre 2026) :
- Réinviter un membre existant (ou retiré) avec un nouveau code : il garde le même identifiant, toutes ses données, droits et réglages sont conservés. Option : déconnecter ses anciens appareils.

---

# Update: Version 0.13.2

Datum: 18. Dezember 2026 · Kindergeräte: Geräteeigentümer bleibt erhalten

## Deutsch

### Behoben
- Kindergeräte als Geräteeigentümer (Variante 2): Der Familyplaner gab die Geräteverwaltung beim Öffnen sofort wieder ab, wenn das Gerät kein Infoscreen war. Jetzt behält ein Kindgerät sie; nur ein entfernter Infoscreen gibt sie ab.
- Bereits eingerichtete Kindgeräte: aktualisieren und `adb shell dpm list-owners` prüfen, ggf. `set-device-owner` erneut ausführen (Kindergeraete.md, D.4).

### Getestet
- Auf einem echten Kindgerät (Android 13): Geräteeigentümer gesetzt, App neu gestartet, Status bleibt; alle Rechte per adb gesetzt. Automatische Tests bestanden. Nicht getestet: Sperren mit angemeldetem Kind, Infoscreen entfernen.

## English

Version 0.13.2 (18 December 2026):
- Child devices in device-owner mode: the app no longer gives up device ownership when it starts on a device that is not an infoscreen.

## Français

Version 0.13.2 (18 décembre 2026) :
- Appareils enfants en mode propriétaire : l'application ne renonce plus à la gestion de l'appareil au démarrage lorsqu'il ne s'agit pas d'un écran d'information.

---

# Update: Version 0.13.1

Datum: 18. Dezember 2026 · Daten entfernter Mitglieder bleiben erhalten und lassen sich neu zuweisen

## Deutsch

### Neu
- Beim Entfernen eines Mitglieds bleiben alle Einträge erhalten (Stundenplan, Taschengeld, Termine, Aufgaben, Notfall-Infos, Kinderschutz-Regeln …).
- **Mehr → Familie → Daten ehemaliger Mitglieder** (Eltern): Einträge eines entfernten Mitglieds einem anderen Mitglied zuweisen – Bereiche auswählbar, auf Wunsch vorhandene Einträge ersetzen und Rechte übernehmen – oder endgültig löschen.
- Server-Befehl `familyplaner-admin remove-member <id>` entfernt jetzt nur noch (Daten bleiben). Endgültig löschen: `… remove-member <id> --daten-loeschen`.

### Getestet
- App und Server gebaut, automatische Tests bestanden (neu: Behalten, Zuweisen mit und ohne Ersetzen, Löschen, nur Eltern). Nicht getestet: auf echten Geräten.

## English

Version 0.13.1 (18 December 2026):
- Removing a family member now keeps all their entries (timetable, allowance, events, tasks, child-device rules …).
- New “Former members' data” screen for parents: assign those entries to another member (selectable areas, optional replace and permission copy) or delete them.
- `familyplaner-admin remove-member <id>` now only removes; add `--daten-loeschen` to delete everything.

## Français

Version 0.13.1 (18 décembre 2026) :
- La suppression d'un membre conserve désormais toutes ses entrées (emploi du temps, argent de poche, rendez-vous, tâches, règles des appareils enfants …).
- Nouvel écran « Données des anciens membres » pour les parents : attribuer ces entrées à un autre membre (domaines au choix, remplacement et reprise des droits en option) ou les supprimer.
- `familyplaner-admin remove-member <id>` ne fait plus que retirer le membre ; `--daten-loeschen` supprime tout.

---

# Update: Version 0.13.0

Datum: 18. Dezember 2026 · Kindergeräte: Bildschirmzeit, App-Freigaben, Sperren, PIN-Freigabe und Fernsteuerung

## Deutsch

### Neu
- **Kindergeräte** (Mehr → Gesundheit & Sicherheit → Kindergeräte): Eltern legen je Kind Bildschirmzeit (Mo–Fr / Sa–So), Sperrzeiten (Schlafenszeit, Schule …) und App-Regeln fest (erlaubt, begrenzt, gesperrt, immer erlaubt; neue Apps erst freigeben).
- **Sperren und Freigeben:** Jetzt sperren/entsperren, Extra-Zeit für heute. Am Kindgerät erscheint ein Sperrbildschirm mit **„Mama oder Papa fragen“** (Push-Anfrage an die Eltern) und **„Eltern-PIN eingeben“** (persönliche Freigabe am Kindgerät, gegen Ausprobieren geschützt).
- **Fernsteuerung:** Ton an, Vibration, Lautlos, Lautstärke, Klingeln zum Wiederfinden, Bildschirm sperren, Nachricht auf den Bildschirm.
- **Live ansehen:** Bildschirm oder Kamera (vorne/hinten) des Kindgeräts – nur wenn das Kind zustimmt, mit sichtbarem Hinweis und Beenden-Knopf, höchstens 10 Minuten.
- **Warnung**, wenn der Schutz am Kindgerät abgeschaltet wird. Optional harte Sperren als Geräteeigentümer (siehe Anleitung).
- Nach dem Update am Kindgerät einmal **Kindergeräte → Mein Handy → Einrichtung** durchgehen. Ausführliche Anleitung für beide Varianten (normal und als Geräteeigentümer, auch per `adb`): [Kindergeraete.md](Kindergeraete.md).

### Getestet
- App und Server gebaut, automatische Tests bestanden (u. a. Regeln, Sperrzeiten über Mitternacht, PIN-Hash und -Sperre, Rechte von Eltern und Kindern, Live-Sitzungen). Nicht getestet: auf echten Geräten.

## English

Version 0.13.0 (18 December 2026):
- New **child devices** section (like Family Link): screen time per day, blocked times, per-app rules, lock/unlock, extra time.
- On the child's device a block screen offers “Ask a parent” (push request) and “Enter parent PIN” (in-person unlock, brute-force protected).
- Remote control: ringer normal/vibrate/silent, volume, ring to find, lock screen, on-screen message.
- Live view of the child's screen or camera, only after the child agrees, with a visible indicator, max. 10 minutes.
- Parents are alerted when protection is switched off. Optional device-owner mode for hard restrictions.

## Français

Version 0.13.0 (18 décembre 2026) :
- Nouvelle section **appareils des enfants** (comme Family Link) : temps d'écran par jour, plages bloquées, règles par application, verrouiller/déverrouiller, temps supplémentaire.
- Sur l'appareil de l'enfant, un écran de blocage propose « Demander à un parent » (notification push) et « Code PIN parent » (déblocage en personne, protégé contre les essais).
- Commande à distance : sonnerie, vibreur, silencieux, volume, faire sonner, verrouiller l'écran, message à l'écran.
- Vue en direct de l'écran ou de la caméra, uniquement avec l'accord de l'enfant, indicateur visible, 10 minutes max.
- Alerte aux parents si la protection est désactivée. Mode propriétaire de l'appareil (device owner) en option.

---

# Update: Version 0.12.2

Datum: 18. Dezember 2026 · App-Anrufe erscheinen auch auf der Smartwatch

## Deutsch

### Neu
- Eingehende App-Anrufe werden jetzt an verbundene Uhren gemeldet (z. B. Amazfit über Zepp): „📞 Anruf von …“. Bisher kam nichts an, weil Uhren-Apps dauerhafte Anruf-Benachrichtigungen nicht weiterleiten.
- Am Handy ist die zusätzliche Meldung still; sie verschwindet beim Annehmen, Ablehnen oder Auflegen.

### Getestet
- App gebaut, automatische Tests bestanden. Nicht getestet: Anzeige an einer echten Uhr.

## English

Version 0.12.2 (18 December 2026):
- Incoming app calls now also reach connected smartwatches (e.g. Amazfit via Zepp) as a notification “📞 Call from …”. Watch apps don't forward ongoing call notifications, so an extra, silent-on-phone notification is posted.

## Français

Version 0.12.2 (18 décembre 2026) :
- Les appels de l'application sont désormais aussi signalés aux montres connectées (p. ex. Amazfit via Zepp) : « 📞 Appel de … ». Les applications de montre ne transmettent pas les notifications d'appel permanentes ; une notification supplémentaire, silencieuse sur le téléphone, est donc envoyée.

---

# Update: Version 0.12.1

Datum: 18. Dezember 2026 · Profilbilder am Web-Infoscreen wieder scharf

## Deutsch

### Behoben
- Infoscreen im Webbrowser: Profilbilder zeigten nur einen vergrößerten, verschwommenen Ausschnitt. Jetzt ist das ganze Bild im Kreis zu sehen. Nach dem Update die Seite einmal neu laden (F5).

### Getestet
- Automatische Tests bestanden (neue Prüfung der Infoscreen-Seite). Nicht getestet: Anzeige im Browser.

## English

Version 0.12.1 (18 December 2026):
- Web infoscreen: member photos showed only a blurry zoomed-in corner; they now show the whole picture. Reload the page (F5) after updating.

## Français

Version 0.12.1 (18 décembre 2026) :
- Écran d'information dans le navigateur : les photos des membres n'affichaient qu'un coin agrandi et flou ; l'image entière est maintenant visible. Recharger la page (F5) après la mise à jour.

---

# Update: Version 0.12.0

Datum: 18. Dezember 2026 · Tickets & Fahrkarten der Familie, auch für die Kinder

## Deutsch

### Neu
- **Tickets & Fahrkarten:** Deutschlandticket, Monats-/Schülerkarte, Bahn- oder Flugticket aus Screenshot, PDF oder per Kamera übernehmen. QR-, Aztec- und PDF417-Codes werden auf dem Handy erkannt, das Original wird mitgespeichert.
- **Für wen?** Das Kind, für das ein Ticket ist, sieht es in seiner eigenen App. Andere Eltern lassen sich dazu freigeben.
- Großanzeige mit voller Helligkeit, „Gleiches Ticket für den nächsten Monat“, Erinnerung 2 Tage vor Ablauf.

### Getestet
- Automatische Tests bestanden (Gültigkeit, Sichtbarkeit nur für Inhaber und Freigegebene, Erinnerung), App gebaut. Nicht getestet: Erkennung echter Tickets und Bedienung am Handy.

## English

Version 0.12.0 (18 December 2026):
- New **Tickets** area: store Deutschlandticket, passes and train or flight tickets from a screenshot, PDF or camera scan (QR, Aztec, PDF417). The child a ticket belongs to sees it in their own app. Full-brightness display, “same ticket next month”, reminder two days before it expires.

## Français

Version 0.12.0 (18 décembre 2026) :
- Nouvelle rubrique **Billets** : enregistrer le Deutschlandticket, abonnements, billets de train ou d'avion depuis une capture d'écran, un PDF ou la caméra (QR, Aztec, PDF417). L'enfant titulaire voit son billet dans sa propre application. Affichage plein écran lumineux, « même billet le mois prochain », rappel deux jours avant l'expiration.

---

# Update: Version 0.11.0

Datum: 18. Dezember 2026 · Suche in allen Inhalten, übersichtlichere Bereiche und Mehr-Seite

## Deutsch

### Neu
- **Suche findet Inhalte:** Termine, Aufgaben, Einkauf, Vorrat, Rezepte, Chat-Nachrichten, Pinnwand, Geburtstage, Urlaub, Fotos, Medikamente, Abos und mehr – dazu Personen, alle Bereiche und Einstellungen. Treffer öffnen direkt, Filter nach Art, „Zuletzt gesucht“.
- **Lupe auf der Startseite** öffnet die Suche.
- **Neue Themen** für die Bereiche: Alltag planen, Haushalt & Zuhause, Familie & Kontakt, Spiel & Erinnerungen, Freizeit & Unterwegs, Gesundheit & Sicherheit, Geld & Verwaltung.
- **Mehr** mit „Zuletzt geöffnet“, klaren Einstellungsgruppen und Beschreibungen.
- Datenschutz: Periodenkalender und Geheimnisse aus Karten & Codes werden nie durchsucht; die Suche läuft nur auf dem Handy.

### Getestet
- Alle automatischen Tests bestanden (neue Tests für die Inhaltssuche), App gebaut. Nicht getestet: Bedienung am Handy.

## English

Version 0.11.0 (18 December 2026):
- Search now finds content (events, tasks, shopping, pantry, recipes, chat messages, pinboard, birthdays, trips, photos and more) plus people, areas and settings; search button on the home screen; areas regrouped into clearer topics; tidier "More" page with recently opened areas.

## Français

Version 0.11.0 (18 décembre 2026) :
- La recherche trouve désormais les contenus (rendez-vous, tâches, courses, garde-manger, recettes, messages, tableau d'affichage, anniversaires, voyages, photos …) ainsi que les personnes, rubriques et réglages ; loupe sur l'écran d'accueil ; rubriques regroupées par thèmes plus clairs ; page « Plus » réorganisée avec les rubriques ouvertes récemment.

---

# Update: Version 0.10.0

Datum: 18. Dezember 2026 · Szenen, Vorrat, Läden, Tagesablauf, Abfahrten, Bewegungsmelder, Server-Zustand

## Deutsch

### Neu
- **Smart-Home-Szenen** auf einen Tipp (z. B. „Gute Nacht“: alle Lichter aus) und **Automatik nach Ort** (z. B. Licht an, wenn die erste Person heimkommt und es dunkel ist).
- **Vorrat** mit Barcode-Scan und Haltbarkeit: was leer ist, kommt automatisch auf die Einkaufsliste; im Laden abgehakt, zählt der Vorrat wieder hoch.
- **Einkaufsliste nach Läden** (Zonen mit „Das ist ein Laden“), im Laden nach Gängen sortiert, mit Nachricht beim Vorbeigehen.
- **Müllabfuhr für mehrere Wohnorte** mit eigenem Kalender, eigenen Bewohnern und Regeln.
- **Tagesablauf für Kinder** mit Bildern zum Abhaken, auch als Infoscreen-Kachel.
- **Abfahrten Bus & Bahn** mit Erkennung abfotografierter Fahrplanaushänge, auch als Infoscreen-Kachel.
- **Bewegungsmelder** (Home Assistant) weckt den Infoscreen, statt starrer Nachtruhe.
- **Server-Zustand** für Eltern: Sicherung, Speicher, Home Assistant, Updates.
- **Zugangsdaten tauschen:** `sudo familyplaner-rotate-secrets` (ohne Docker) bzw. `deploy/rotate-secrets.sh` (Docker).
- **Signierte Release-App** vorbereitet (Schlüssel erzeugen die Eltern selbst, siehe Serverbefehle.md). Die Release-App muss einmal neu installiert werden.

### Getestet
- Alle automatischen Tests bestanden (neue Tests für Szenen, Automatik, Vorrat, Läden, Tagesablauf, Fahrplan-Erkennung, Wohnorte, Bewegungsmelder und Server-Zustand), App gebaut. Nicht getestet: Bedienung am Handy, Tablet und im Browser, Barcode-Scanner, Fotoerkennung, Home Assistant, Schlüsseltausch auf dem Server.

## English

Version 0.10.0 (18 December 2026):
- Smart home scenes and location-based automations, pantry with barcode scanning and automatic shopping list, shopping list by store with nearby reminders, waste collection for several homes, picture routines for children, bus and train departures with timetable photo import, motion sensor wake-up for the info screen, server health for parents, a command to rotate server secrets and a prepared signed release build.

## Français

Version 0.10.0 (18 décembre 2026) :
- Scènes et automatismes selon le lieu pour la maison connectée, garde-manger avec code-barres et liste de courses automatique, liste de courses par magasin avec rappel à proximité, collecte des déchets pour plusieurs domiciles, routines en images pour les enfants, départs de bus et de train avec import d'une photo d'horaire, réveil de l'écran d'information par détecteur de mouvement, état du serveur pour les parents, commande de renouvellement des secrets et version signée préparée.

---

# Update: Version 0.9.5

Datum: 18. Dezember 2026 · Vibration beim Schalten von Smart-Home-Geräten

## Deutsch

### Neu
- **Smart-Home:** Das Handy vibriert beim Schalten – kurz beim Antippen, Doppelklick wenn geschaltet, Brummen bei Fehler. Auch an der Smart-Home-Kachel des Infoscreens.

### Getestet
- Alle automatischen Tests bestanden, App gebaut. Nicht getestet: Vibration am Handy.

## English

Version 0.9.5 (18 December 2026):
- Smart home: the phone vibrates when switching a device (tap, success double click, error buzz).

## Français

Version 0.9.5 (18 décembre 2026) :
- Maison connectée : le téléphone vibre lors de la commutation d'un appareil (appui, double clic en cas de succès, vibration longue en cas d'erreur).

---

# Update: Version 0.9.4

Datum: 17. Dezember 2026 · Jeder Bereich als eigene Infoscreen-Kachel

## Deutsch

### Neu
- **Infoscreen:** Statt der Sammelkachel „Weitere Bereiche“ ist jetzt jeder Bereich eine eigene Kachel mit Inhalt, einzeln ein- und ausblendbar, verschiebbar und in der Größe änderbar.
- **Neue Bereiche am Infoscreen:** Müllabfuhr, Familienrat, Kindermund, Smart-Home (auf Wunsch schaltbar), Kleidergrößen – dazu Countdowns, Geburtstage, Fahrdienst, Urlaub, Wunschzettel, Galerie, Medikamente und Notfall-Infos mit Vorschau.
- Auch der Browser-Infoscreen zeigt die neuen Kacheln.
- Bisher in „Weitere Bereiche“ ausgewählte Bereiche werden automatisch zu einzelnen Kacheln.

### Getestet
- Alle automatischen Tests bestanden (neue Tests für Kacheln, Rechte und Umstellung), App gebaut. Nicht getestet: Darstellung am Tablet und im Browser.

## English

Version 0.9.4 (17 December 2026):
- Infoscreen: every app area is now its own tile (instead of the single "More areas" tile), including waste collection, family polls, quotes, smart home and clothing sizes. The browser infoscreen shows them too.

## Français

Version 0.9.4 (17 décembre 2026) :
- Écran d'information : chaque rubrique de l'app devient une tuile à part (au lieu de la tuile « Autres rubriques »), y compris collecte des déchets, sondages, citations, maison connectée et tailles. Aussi dans le navigateur.

---

# Update: Version 0.9.3

Datum: 17. Dezember 2026 · Müllabfuhr mit farbigen Mülltonnen-Symbolen

## Deutsch

### Geändert
- **Müllabfuhr:** farbige Mülltonnen statt farbiger Punkte, in der Terminliste und beim Einrichten.

### Getestet
- Alle automatischen Tests bestanden, App gebaut. Nicht getestet: Darstellung am Handy.

## English

Version 0.9.3 (17 December 2026):
- Waste collection now shows coloured bin icons instead of coloured dots.

## Français

Version 0.9.3 (17 décembre 2026) :
- La collecte des déchets affiche des poubelles colorées au lieu de points de couleur.

---

# Update: Version 0.9.2

Datum: 17. Dezember 2026 · Update-Download bricht beim Scrollen nicht mehr ab

## Deutsch

### Behoben
- **„The coroutine scope left the composition“** beim App-Update: Der Download hing an der Update-Karte und brach ab, sobald man wegscrollte, den Bereich wechselte oder das Handy drehte. Er läuft jetzt in der App weiter. Betraf auch den automatischen Download am Infoscreen.

### Wichtig
- Mit der alten App: nach dem Tippen auf der Startseite bleiben und nicht scrollen, bis „Installieren“ erscheint – oder die APK einmal im Browser installieren: `https://github.com/ReuschlerIT/Familyplaner/raw/main/deploy/apk/Familyplaner.apk`.

### Getestet
- Alle automatischen Tests bestanden, App gebaut. Nicht getestet: Download am Handy.

## English

Version 0.9.2 (17 December 2026):
- Fixed the app update download being cancelled (“The coroutine scope left the composition”) when scrolling away or switching screens; it now continues in the background.

## Français

Version 0.9.2 (17 décembre 2026) :
- Le téléchargement de la mise à jour n’est plus interrompu (« The coroutine scope left the composition ») quand on fait défiler ou change d’écran ; il continue en arrière-plan.

---

# Update: Version 0.9.1

Datum: 17. Dezember 2026 · App-Update-Download repariert, App wieder kleiner

## Deutsch

### Behoben
- **App-Update ließ sich nicht herunterladen** („Server nicht erreichbar“): Die App lud die ganze APK in den Arbeitsspeicher, bei der großen 0.9.0 lief der Speicher voll. Jetzt wird direkt in eine Datei geschrieben (auch beim Speichern großer Videos).
- **„Wer ist wo“** in der Eltern-App: „Unterwegs“ erscheint, sobald die App auf 0.9.x ist; die eigene Zeile heißt jetzt „Du bist unterwegs“.

### Geändert
- Die Texterkennung für den Scanner kommt über die Google-Play-Dienste (einmalig laden, danach offline). Die App ist dadurch rund 20 MB kleiner (72 statt 91 MB).

### Wichtig
- Bricht das Update in der alten App weiter ab: einmal von Hand installieren, am Handy im Browser `https://github.com/ReuschlerIT/Familyplaner/raw/main/deploy/apk/Familyplaner.apk` öffnen und installieren. Daten und Anmeldung bleiben erhalten.

### Getestet
- Alle automatischen Tests bestanden, App gebaut. Nicht getestet: Download und Installation am Handy, Scanner mit Play-Diensten.

## English

Version 0.9.1 (17 December 2026):
- Fixed in-app update download failing with “server not reachable” for large updates (the app now streams the APK to a file). Text recognition now uses Google Play services, making the app about 20 MB smaller. If the old app still fails, install the APK once manually from the repository.

## Français

Version 0.9.1 (17 décembre 2026) :
- Correction du téléchargement des mises à jour qui échouait avec « serveur injoignable » pour les grosses mises à jour (l’APK est désormais écrit directement dans un fichier). La reconnaissance de texte passe par les services Google Play, l’application est environ 20 Mo plus petite. Si l’ancienne application échoue encore, installer une fois l’APK à la main depuis le dépôt.

---

# Update: Version 0.9.0

Datum: 17. Dezember 2026 · Scanner, Abos, Zeitkapsel, Familienrat, Müllabfuhr, Smart-Home, „Unterwegs“

## Deutsch

### Neu
- **„Unterwegs“:** Wer seinen Standort teilt und in keiner Zone ist, steht bei „Wer ist wo“ jetzt als 🚶 Unterwegs (ein Status von Hand hat Vorrang).
- **Zettel-Scanner:** Elternbrief, Einladung oder Terminkarte fotografieren – Datum, Uhrzeit und Ort werden auf dem Handy erkannt und als Termin oder Pinnwand-Notiz gespeichert.
- **Kassenbon-Scanner** (Eltern): Summe, Datum, Geschäft und Kategorie erkennen und ins Haushaltsbuch übernehmen, mit Foto als Beleg.
- **Abos & Verträge** (Eltern): Kosten im Monat/Jahr, letzter Kündigungstag, Erinnerung vor Ablauf der Frist.
- **Kleidergrößen** der Kinder mit Verlauf und Teilen-Knopf.
- **Familien-Kochbuch:** im Rezept „Wer mag's?“ pro Person und Notizen vom Kochen.
- **Zeitkapsel & Kindermund:** Sprüche und Fotos sammeln; Briefe und Sprachnachrichten an ein Kind, die sich erst am gewählten Tag (z. B. 18. Geburtstag) öffnen.
- **Familienrat:** Abstimmungen mit Benachrichtigung, Ergebnis und automatischem Ende.
- **Müllabfuhr:** Abfuhrtermine aus dem iCal-Link der Gemeinde (oder ICS-Datei), Erinnerung am Vorabend an die Person, die rausstellt (fest oder reihum).
- **Smart-Home über Home Assistant:** freigegebene Steckdosen, Lichter und Szenen schalten; Kinder nur nach Freigabe.

### Neu auf dem Server
- Neue Einstellungen `HA_URL` und `HA_TOKEN` (ohne Docker `FP_HA_URL`, `FP_HA_TOKEN`) für Home Assistant, siehe Anleitung 4.3.
- Schnittstellen `/api/v1/waste/refresh`, `/api/v1/waste/import`, `/api/v1/smarthome…`; tägliches Laden der Abfuhrtermine, Erinnerungen für Müll, Abos, Zeitkapsel und Familienrat.

### Getestet
- Alle automatischen Tests bestanden (Server, gemeinsamer Code, App). Neu geprüft: „Unterwegs“, Erkennung von Elternbrief, Einladung, Arzttermin und Kassenbon, ICS-Kalender mit Wiederholungen und Ausnahmen, Müll-Erinnerung und Zuständigkeit, Kündigungsfristen und Abo-Erinnerung, Zeitkapsel (verschlossen, Umschlag, Freischaltung), Familienrat (nur eigene Stimme, Ergebnis), Kochbuch-Bewertung durch Kinder, Kleidergrößen-Rechte, Smart-Home mit nachgebildetem Home Assistant.
- Nicht getestet: Bedienung am Handy, Kamera und Texterkennung mit echten Fotos, echter Home-Assistant-Server, echte Abfuhrkalender.

## English

Version 0.9.0 (17 December 2026):
- People sharing their location outside every zone now show as “On the way”. New: document scanner (dates, times and places from letters and invitations into the calendar or pinboard, on-device OCR), receipt scanner for the household book, subscriptions and contracts with cancellation reminders, children’s clothing sizes, family cookbook notes and likes, time capsule and quotes, family polls, waste collection calendar from the municipality’s iCal link with evening reminders, smart home control via Home Assistant (`HA_URL`, `HA_TOKEN`).

## Français

Version 0.9.0 (17 décembre 2026) :
- Les personnes qui partagent leur position hors de toute zone apparaissent « En route ». Nouveau : scanner de documents (dates, heures et lieux vers le calendrier ou le tableau, reconnaissance sur le téléphone), scanner de tickets de caisse pour le livre de comptes, abonnements et contrats avec rappel avant le délai de résiliation, tailles de vêtements des enfants, livre de cuisine familial avec avis et notes, capsule temporelle et mots d’enfants, votes en famille, calendrier des collectes de déchets via le lien iCal de la commune avec rappel la veille, maison connectée via Home Assistant (`HA_URL`, `HA_TOKEN`).

---

# Update: Version 0.8.12

Datum: 17. Dezember 2026 · Browser-Infoscreen wie am Tablet: alle Kacheln, moderne Karte, Abhaken, Anrufe

## Deutsch

### Neu
- **Browser-Infoscreen zeigt alle Kacheln** aus der Eltern-App, auch „Anrufen“ und „Weitere Bereiche“.
- **Karte wie in der App** (moderne Straßenkarte, verschiebbar und zoombar). „Einfache Karte“ gilt auch für den Browser.
- **Abhaken und „Etwas fehlt“** im Browser, wenn bei der Kachel „Bedienen erlaubt“ an ist.
- **Anrufen vom PC** mit Mikrofon und Lautsprecher bzw. Headset (der Browser fragt einmal nach dem Mikrofon).

### Getestet
- Alle automatischen Tests bestanden. Neu geprüft: Anruf-Kachel und Anruf aus dem Browser, Abhaken nur mit „Bedienen erlaubt“, Einkauf ergänzen, Kartenstil in der Ansicht, Auslieferung der Kartendateien und Mikrofon-Freigabe der Seite.

## English

Version 0.8.12 (17 December 2026):
- The browser info screen now shows every tile set in the parent app, including calls and more areas; the same modern map as the app; ticking off tasks and shopping items and adding items when allowed; calls from the PC using its microphone.

## Français

Version 0.8.12 (17 décembre 2026) :
- L’écran d’information dans le navigateur affiche toutes les tuiles de l’application parent, y compris les appels ; même carte moderne que l’application ; cocher tâches et courses et ajouter des articles si autorisé ; appels depuis le PC avec son microphone.

---

# Update: Version 0.8.11

Datum: 17. Dezember 2026 · Infoscreen im Browser für PC (Windows, Linux, Mac)

## Deutsch

### Neu
- **Infoscreen im Browser:** `https://<eure-domain>/infoscreen` im Browser öffnen und einen Infoscreen-Code eingeben. Der PC zeigt dieselben Kacheln, Farben und Inhalte wie das Tablet (oder eine eigene Anzeige), aktualisiert sich in Echtzeit und läuft mit F11 im Vollbild. Nichts zu installieren.
- In der App zeigt der Dialog zum Verbinden eines Infoscreens jetzt auch die Browser-Adresse.

### Neu auf dem Server
- Seite `/infoscreen` und Schnittstelle `/api/v1/infoscreen/view` (nur für Infoscreen-Geräte), mit strengen Sicherheitsregeln für die Seite (nur eigene Skripte).

### Getestet
- Alle automatischen Tests bestanden. Der Geburtstags-Test hängt nicht mehr vom Kalendertag ab und prüft jetzt auch zwei Geburtstage am selben Tag. Neu: Ansicht für ein weiteres Gerät desselben Infoscreens, nur Infoscreens dürfen sie abrufen, Seite wird mit Sicherheitsregeln ausgeliefert.

## English

Version 0.8.11 (17 December 2026):
- The info screen now also runs in any browser (Windows, Linux, Mac): open `https://<your-domain>/infoscreen` and enter an info screen code from the app. Same tiles and colours as the tablet, live updates, full screen with F11.

## Français

Version 0.8.11 (17 décembre 2026) :
- L’écran d’information fonctionne aussi dans un navigateur (Windows, Linux, Mac) : ouvrir `https://<votre-domaine>/infoscreen` et saisir un code d’écran d’information de l’application. Mêmes tuiles et couleurs que la tablette, mise à jour en direct, plein écran avec F11.

---

# Update: Version 0.8.10

Datum: 16. Dezember 2026 · Anrufe kommen jetzt auch bei gesperrtem Handy und geschlossener App an

## Deutsch

### Neu in der App
- **Dauerverbindung für Anrufe:** Der Familyplaner hält selbst eine Verbindung zum Familien-Server. App-Anrufe klingeln sofort, auch bei gesperrtem Handy (Anrufbildschirm) und wenn die App geschlossen ist (Anruf-Banner mit Annehmen/Ablehnen), ohne dass ntfy nötig ist. Android zeigt dafür eine stille Benachrichtigung „Bereit für Anrufe“.
- Ein- und ausschalten unter *Mehr → Benachrichtigungen → Selbsttest* (Standard an).
- Hinweise auf der Startseite, wenn die Akku-Optimierung die Verbindung trennen würde oder der Anrufbildschirm bei gesperrtem Handy ausgeschaltet ist.
- Tote Verbindungen (Funkloch, WLAN-Wechsel) werden durch einen Ping alle 25 Sekunden schnell erkannt und neu aufgebaut.

### Neu auf dem Server
- Keine Änderung nötig; der Server liefert Anrufe über die bestehende Echtzeit-Verbindung.

### Getestet
- Alle automatischen Tests bestanden; App gebaut.

## English

Version 0.8.10 (16 December 2026):
- New persistent connection to your family server: app calls now ring immediately even when the phone is locked or the app is closed, without ntfy. Android shows a silent “Ready for calls” notification. Switch it in Notifications → Self-test.
- Home screen hints when battery optimisation or a disabled full-screen permission would block calls.

## Français

Version 0.8.10 (16 décembre 2026) :
- Nouvelle connexion permanente au serveur familial : les appels sonnent immédiatement, même téléphone verrouillé ou application fermée, sans ntfy. Android affiche une notification silencieuse « Prêt pour les appels ». Réglage dans Notifications → Autotest.
- Avertissements sur l’accueil si l’optimisation de la batterie ou l’écran d’appel désactivé bloquent les appels.

---

# Update: Version 0.8.9

Datum: 16. Dezember 2026 · Infoscreen-Raster mit gestapelten Kacheln, Farbe für Uhr und Datum, Eltern auf der Infoscreen-Karte

## Deutsch

### Neu in der App
- **Infoscreen-Raster:** Kacheln rasten auf Spalten und Zeilen ein und sind bündig. Kleine Kacheln stapeln sich neben größeren, z. B. mehrere kleine übereinander rechts neben der Karte. Die Vorschau der Eltern zeigt die Anordnung genauso.
- **Farbe für Uhr und Datum** am Infoscreen einstellbar (Kachel *Uhr*). Ohne eigene Farbe passt sich die Schrift dem Design an; ein leichter Schatten hält sie auf Fotos lesbar.
- **Wetter-Hintergrund:** Schrift überall hell, Kacheln dunkel, heller Himmel abgedunkelt (App und Infoscreen).
- **Standort teilen → Auf Infoscreens zeigen** (für Eltern, standardmäßig an).

### Neu auf dem Server
- Infoscreens sehen den Standort eines Elternteils, solange dieses „Auf Infoscreens zeigen“ nicht ausschaltet. Bisher galt dafür der Schalter „Kinder dürfen meinen Standort sehen“. Datenbank-Migration V5 (eine neue Spalte, läuft beim Start automatisch).

### Getestet
- Alle automatischen Tests bestanden, neu: Anordnung im Raster (kleine Kacheln neben großen, Lücken füllen, Breite begrenzen), Infoscreen sieht Elternteil standardmäßig und nach Ausschalten nicht mehr.

## English

Version 0.8.9 (16 December 2026):
- Info screen tiles snap to a grid; small tiles stack next to larger ones.
- Clock and date colour on the info screen can be chosen; text stays readable on photos.
- Weather background now always uses light text and dark tiles.
- Parents’ locations appear on info screens unless they switch off “Show on info screens”.

## Français

Version 0.8.9 (16 décembre 2026) :
- Les tuiles de l’écran d’information s’alignent sur une grille ; les petites tuiles s’empilent à côté des grandes.
- La couleur de l’heure et de la date est réglable ; le texte reste lisible sur les photos.
- Avec le fond météo, le texte est toujours clair et les tuiles foncées.
- La position des parents s’affiche sur les écrans d’information, sauf s’ils désactivent « Afficher sur les écrans d’information ».

---

# Update: Version 0.8.8

Datum: 16. Dezember 2026 · Infoscreen-Kacheln, Wetter-Seite mit Regenradar, Design Wetter-Blau, vollständige Sicherung

## Deutsch

### Neu in der App
- **Kacheln antippen:** Unter *Mehr → Infoscreens → Name* zeigt ein verkleinertes Raster die Kacheln wie auf dem Tablet. Antippen öffnet die Einstellungen der Kachel: anzeigen, nach vorne/hinten, Breite (Spalten) und Höhe (Zeilen oder automatisch) und was die Kachel kann. Spaltenzahl und Zeilenhöhe gelten für den ganzen Infoscreen.
- **Für wen?** Ein Infoscreen zeigt die ganze Familie oder nur eine Person (z. B. im Kinderzimmer: nur deren Termine, Aufgaben, Stundenplan, Status und Standort).
- **Bilder:** Essensplan mit Fotos der Gerichte, Pinnwand mit Bildern, Profilbilder bei Aufgaben, Terminen, „Wer ist wo“, Stundenplan, Karte und Anrufen. Je Kachel abschaltbar.
- **Am Infoscreen mitmachen (je Kachel erlauben):** Aufgaben abhaken (die Punkte bekommt, wem die Aufgabe gehört), Einkaufsliste ergänzen und abhaken.
- **Neue Kacheln:** Stundenplan heute, Karte mit Standorten, Anrufen (über die App, auch im angehefteten Kioskmodus) und „Weitere Bereiche“, mit dem sich freigegebene Bereiche wie Kalender, Geburtstage, Galerie oder Notfall am Tablet öffnen lassen (nur ansehen, nach 3 Minuten zurück).
- **Karte auch auf alten Tablets:** Tablets ohne OpenGL ES 3 (z. B. Galaxy Tab A SM-T560 mit Mali-400) bekommen automatisch eine einfache Karte aus Kartenbildern, neuere die gewohnte Karte. Die einfache Karte lässt sich auch erzwingen.
- **Uhr fest oben**, Datum auf Knopfdruck oben mittig.
- **Kinder-App:** zeigt jetzt ebenfalls an, wenn der Server eine neue App-Version hat, und installiert sie.
- **Wetter als eigener Bereich:** 48-Stunden-Verlauf mit Regenwahrscheinlichkeit, Morgen im Vergleich, Gestern bis 16 Tage, Regenradar, Luftqualität und Pollen, UV, Feuchtigkeit, Wind, Taupunkt, Luftdruck, Sichtweite, Sonne und Mond.
- **Design „Wetter-Blau“:** die Farben der Wetter-Seite für die ganze App (Verlauf, durchscheinende Kacheln, helle Schrift), auch für Infoscreens.
- **Vollständige Sicherung:** *Mehr → Sicherung* exportiert alle Einträge (Kalender, Periodenkalender, Aufgaben, Profilbilder, auf Wunsch alle Fotos) als JSON-Datei und spielt sie wieder ein.
- **Kalender-Import:** Importierte Termine gehören allen Elternteilen (lesen und schreiben). Neu: *Importierten Kalender löschen* für einen sauberen Neuimport.
- **„Wer ist wo“** zeigt automatisch die Zone (z. B. „ist zu Hause“), in der sich jemand befindet, wenn kein Status gesetzt ist.
- **Kurze Rückmeldung** unten nach Aktionen wie Status setzen, Speichern oder Abhaken.
- Nach geänderten Rechten lädt die App einmal alles neu, damit ältere Einträge nicht fehlen. Große Kalender-Importe werden in Teilen hochgeladen.

### Neu auf dem Server
- Die Rechte eines Infoscreens ergeben sich automatisch aus seinen Kacheln. Ändern darf er nur: Aufgaben abhaken, Einkäufe ergänzen und abhaken (wenn erlaubt).
- Kartenbilder für die einfache Karte: Standard Esri World Street Map, änderbar mit `FP_MAP_STREET_TILES` und `FP_MAP_STREET_ATTRIBUTION`.
- `GET /weather/details`: ausführliches Wetter (Open-Meteo Vorhersage und Luftqualität/Pollen), 15 Minuten zwischengespeichert.

### Getestet
- Alle automatischen Tests bestanden, neu: Rechte aus den Kacheln, neue Kacheln standardmäßig aus, Grenzwerte der Kachelgrößen, Abhaken und Ergänzen am Infoscreen erlaubt, Umbenennen und Löschen verboten, Zonen unter „Wer ist wo“, Auswertung der Wetterdaten, 1100 importierte Termine erreichen ein später hinzugekommenes Elternteil.
- Im Tablet-Emulator: Infoscreen mit 3 Spalten, Datum mittig, Abhaken mit Rückmeldung, Karte, „Wer ist wo“ mit Zonen, Stundenplan, Pinnwand- und Essensbilder, Anruf aus dem angehefteten Kioskmodus, Wetter-Seite mit Regenradar.

## English

Version 0.8.8 (16 December 2026):
- Info screen tiles are now set up by tapping them in the parent app: show/hide, order, width and height, plus per-tile options (images, ticking off tasks, adding shopping items).
- An info screen can show the whole family or just one person, e.g. in a child’s room.
- New tiles: today’s timetable, a map with locations (simple map for old tablets without OpenGL ES 3, e.g. SM-T560), calls (also in pinned kiosk mode) and further sections to open read-only.
- Meal photos, pinboard images and profile pictures; clock fixed at the top, date optionally centred.
- The kids’ app now also offers app updates from your server.
- New weather section: 48-hour forecast with rain chance, yesterday to 16 days, rain radar, air quality and pollen, UV, humidity, wind, dew point, pressure, visibility, sun and moon.
- New “Weather blue” design: the weather page’s colours for the whole app.
- Full backup and restore of all entries (calendar, cycle tracker, profile pictures, optionally all photos) as a JSON file.
- Imported calendars now belong to all parents; imported events can be deleted for a clean re-import.
- “Who is where” shows the zone a person is in when no status is set; short confirmation messages after actions.

## Français

Version 0.8.8 (16 décembre 2026) :
- Les tuiles de l’écran d’information se règlent en les touchant dans l’application des parents : affichage, ordre, largeur et hauteur, et options par tuile (images, cocher des tâches, compléter la liste de courses).
- Un écran d’information peut afficher toute la famille ou une seule personne, par exemple dans une chambre d’enfant.
- Nouvelles tuiles : emploi du temps du jour, carte des positions (carte simple pour les anciennes tablettes sans OpenGL ES 3, p. ex. SM-T560), appels (aussi en mode kiosque épinglé) et autres rubriques consultables.
- Photos des repas, images du tableau d’affichage et photos de profil ; horloge fixe en haut, date centrée au choix.
- L’application enfant propose désormais aussi les mises à jour depuis votre serveur.
- Nouvelle rubrique météo : prévisions sur 48 heures avec risque de pluie, d’hier à 16 jours, radar de pluie, qualité de l’air et pollens, UV, humidité, vent, point de rosée, pression, visibilité, soleil et lune.
- Nouveau thème « Bleu météo » : les couleurs de la page météo pour toute l’application.
- Sauvegarde et restauration complètes de toutes les entrées (calendrier, suivi du cycle, photos de profil, en option toutes les photos) dans un fichier JSON.
- Les calendriers importés appartiennent désormais à tous les parents ; les événements importés peuvent être supprimés pour un nouvel import.
- « Qui est où » affiche la zone où se trouve une personne si aucun statut n’est défini ; brefs messages de confirmation après les actions.

---

# Update: Version 0.8.6

Datum: 15. Dezember 2026 · Infoscreen als eigenes Gerät mit Kioskmodus

## Deutsch

### Neu in der App
- **Infoscreen als eigenes Gerät:** kein Elternteil, Kind oder Gast. Er erscheint nicht in Mitgliederlisten, Chats, Spielen oder auf der Karte, darf nichts ändern, teilt keinen Standort und bekommt keine Benachrichtigungen.
- **Mehr → Infoscreens** (nur Eltern): hinzufügen, per QR-Code verbinden, neu verbinden, entfernen.
- **Alle Einstellungen in der Eltern-App:** Karten und Reihenfolge, Design (Hell/Dunkel/nachts dunkel, Akzentfarbe, Ecken, Schriftgröße, Kartenbreite, Kartenfarbe und Deckkraft), Hintergrund (Farbe, Verlauf, Foto, Wetterhimmel), Wettervorhersage, Nachtruhe, mit Vorschau.
- **Kioskmodus:** Das Tablet zeigt nur den Infoscreen, ohne Einstellungen, angeheftet, ohne Leisten, Bildschirm an. Als verwaltetes Gerät eingerichtet komplett gesperrt, mit stillen App-Updates.

### Neu auf dem Server
- Neue Rolle für Infoscreens mit festen Leserechten, ohne Beitrittsbestätigung, ohne Benachrichtigungen und Standort.
- Apps vor 0.8.6 bekommen Infoscreens nicht in der Mitgliederliste. Server aktualisieren (`sudo familyplaner-update`), danach alle Handys auf 0.8.6.

### Getestet
- Alle automatischen Tests bestanden, neu: Infoscreen-Beitritt ohne Namen und Bestätigung, Leserechte, keine Änderungen, kein Standort, Mitgliederliste je nach App-Version, Nachtruhe und Grenzwerte der Einstellungen.

## English

Version 0.8.6 (15 December 2026):
- The info screen is now its own device type (not a parent, child or guest): hidden from member lists, chats, games and the map, read-only, no location, no notifications.
- Parents add, connect and remove info screens under “More → Info screens” and set everything there (cards, design, colours, background, weather, night mode) with a preview.
- Kiosk mode: the tablet shows only the info screen, pinned, without settings or system bars. As a managed device it is fully locked and installs app updates silently.

## Français

Version 0.8.6 (15 décembre 2026) :
- L’écran d’information est désormais un appareil à part entière (ni parent, ni enfant, ni invité) : absent des listes de membres, des discussions, des jeux et de la carte, en lecture seule, sans position ni notifications.
- Les parents ajoutent, connectent et retirent les écrans d’information sous « Plus → Écrans d’information » et y règlent tout (cartes, design, couleurs, fond, météo, mode nuit), avec aperçu.
- Mode kiosque : la tablette n’affiche que l’écran d’information, épinglé, sans réglages ni barres système. En appareil géré, elle est entièrement verrouillée et installe les mises à jour automatiquement.

---

# Update: Version 0.8.5

Datum: 15. Dezember 2026 · Dauerhaft angemeldet, Infoscreen, Updates über den Server

## Deutsch

### Neu in der App
- **Bleibt angemeldet:** Ein Netzabbruch beim Erneuern der Anmeldung meldet die App nicht mehr ab. Sie meldet nur noch ab, wenn der Server das Gerät gesperrt hat. Dadurch aktualisieren auch die Handys der Familie Status und Standort weiter. Bereits abgemeldete Handys einmal neu anmelden.
- **Zweites Gerät für dasselbe Konto:** *Angemeldete Geräte → Weiteres Gerät für mich* zeigt Code und QR-Code; auf dem neuen Gerät beitreten und den Namen leer lassen. Auch für andere Familienmitglieder.
- **Infoscreen:** Ein Tablet an der Wand zeigt Uhr, Wetter, Termine, Aufgaben, Essensplan, Einkaufsliste, Wer ist wo und Pinnwand groß an. Eltern legen im „Heute“-Editor des Tablet-Mitglieds fest, was erscheint.
- **App-Update über den eigenen Server:** Hinweis per Benachrichtigung, Download und Installation direkt in der App.
- „Mehr“: Einträge ab „Werkzeuge“ überlagern sich nicht mehr. Dunkle Hintergrundfarben schalten automatisch auf helle Schrift.
- Strichmännchen: lange Wörter brechen um, das eigene Wort ist beim Eingeben lesbar. Chat scrollt bei neuen Nachrichten mit.

### Neu auf dem Server
- Der vorherige Anmelde-Schlüssel eines Geräts gilt einmal weiter, falls die Antwort unterwegs verloren ging.
- Einladungen für ein weiteres Gerät eines bestehenden Mitglieds.
- `sudo familyplaner-update` stellt die App aus dem Repository (`deploy/apk`) automatisch als Update bereit. Von Hand: `sudo familyplaner-apk <Datei.apk> <Version> <versionCode> ["Hinweis"]`.
- Datenbank-Erweiterung (V4) läuft beim Start automatisch. Server aktualisieren (`sudo familyplaner-update`).

### Getestet
- Alle automatischen Tests bestanden, neu: erneute Annahme des vorherigen Anmelde-Schlüssels, zweites Gerät für ein bestehendes Mitglied, App-Update-Abfrage und Download.

## English

Version 0.8.5 (15 December 2026):
- The app stays signed in: a network drop while renewing the login no longer signs it out, so family phones keep updating status and location. Phones that were signed out need to sign in once more.
- A second device for the same account via code or QR code under “Signed-in devices”.
- Info screen for a wall tablet (clock, weather, events, tasks, meal plan, shopping list, who is where, pinboard); parents choose what it shows.
- App updates from your own server, with a notification and in-app download; `sudo familyplaner-update` publishes the app from the repository automatically.
- Fixes for overlapping entries in “More”, readability on dark background colours, long words in Hangman, the hidden word when entering it, and chat auto-scroll.

## Français

Version 0.8.5 (15 décembre 2026) :
- L’application reste connectée : une coupure réseau pendant le renouvellement de la connexion ne la déconnecte plus, les téléphones de la famille continuent donc à mettre à jour statut et position. Les téléphones déjà déconnectés doivent se reconnecter une fois.
- Un deuxième appareil pour le même compte, par code ou QR code sous « Appareils connectés ».
- Écran d’information pour une tablette murale (heure, météo, rendez-vous, tâches, menus, liste de courses, qui est où, tableau d’affichage) ; les parents choisissent ce qui s’affiche.
- Mises à jour de l’application depuis votre propre serveur, avec notification et téléchargement dans l’application ; `sudo familyplaner-update` publie automatiquement l’application du dépôt.
- Corrections : entrées superposées dans « Plus », lisibilité sur fond de couleur sombre, mots longs au pendu, mot visible lors de la saisie, défilement automatique du chat.

---

# Update: Version 0.8.4

Datum: 14. Dezember 2026 · Anrufe trotz „Bitte nicht stören“

## Deutsch

### Neu in der App
- **Rote Karte auf „Heute“**, wenn „Bitte nicht stören“ an ist und App-Anrufe nicht als Ausnahme erlaubt sind. Der Knopf „Ausnahme erlauben“ führt direkt zur passenden Einstellung.
- Mit erlaubter Ausnahme klingelt der Anruf bei „Bitte nicht stören“ über die Wecker-Lautstärke, weil das System den normalen Klingelton dann stummschaltet.

### Getestet
- App-Tests bestanden. Auf dem Kinder-Handy geprüft: „Bitte nicht stören“ war aktiv und hat Klingelton und Anrufbildschirm unterdrückt.

## English

Version 0.8.4 (14 December 2026):
- A red card on “Today” warns when Do Not Disturb is on and app calls are not allowed as an exception, with a button to the right setting.
- With the exception allowed, calls ring through the alarm volume while Do Not Disturb is on.

## Français

Version 0.8.4 (14 décembre 2026) :
- Une carte rouge sur « Aujourd’hui » avertit quand « Ne pas déranger » est actif et que les appels de l’application ne sont pas autorisés en exception, avec un bouton vers le bon réglage.
- Avec l’exception autorisée, l’appel sonne au volume de l’alarme pendant « Ne pas déranger ».

---

# Update: Version 0.8.3

Datum: 14. Dezember 2026 · Warnung, wenn ntfy fehlt

## Deutsch

### Neu in der App
- **Rote Karte auf „Heute“**, wenn auf dem Handy die App ntfy fehlt: Ohne ntfy klingeln Anrufe nur bei offener App. Mit Knopf „ntfy installieren“; ist ntfy da, meldet sich der Familyplaner selbst an.
- **Eltern** sehen in der Mitgliederliste, auf wessen Handy Push fehlt.

### Neu auf dem Server
- Neue Abfrage für Eltern: welche Mitglieder ein Gerät mit Push haben. Server aktualisieren (`sudo familyplaner-update`).

### Getestet
- Alle automatischen Tests bestanden, neu: Push-Status nur für Eltern, Wechsel nach Anmeldung der Push-Adresse.

## English

Version 0.8.3 (14 December 2026):
- A red card on “Today” warns when the ntfy app is missing (calls only ring while the app is open), with an “Install ntfy” button.
- Parents see in the member list whose phone has no push.

## Français

Version 0.8.3 (14 décembre 2026) :
- Une carte rouge sur « Aujourd’hui » avertit quand l’application ntfy manque (les appels ne sonnent que si l’application est ouverte), avec un bouton « Installer ntfy ».
- Les parents voient dans la liste des membres quel téléphone n’a pas de push.

---

# Update: Version 0.8.2

Datum: 14. Dezember 2026 · Anrufe: Absturz behoben, Kind über mobile Daten

## Deutsch

### Neu in der App
- **Absturz behoben:** Die App beendete sich beim Auflegen oder Scheitern eines Anrufs hart. Die Verbindung wird jetzt geordnet geschlossen.
- **Genauere Meldung**, wenn ein Anruf nicht zustande kommt: Anrufdienst (TURN) nicht eingerichtet, nicht erreichbar oder unbekannt.

### Neu auf dem Server
- `turn.sh` kennt `FP_TURN_HOME_NET`: Das eigene WLAN-Netz wird für den TURN-Dienst freigegeben. Nötig, damit ein Handy über mobile Daten ein Handy im eigenen WLAN erreicht. Beispiel: `sudo FP_TURN_HOST=turn.example.de FP_TURN_HOME_NET=192.168.10.0/24 ./turn.sh`.
- Danach Server aktualisieren (`sudo familyplaner-update`) und alle Handys auf 0.8.2 bringen.

### Getestet
- Alle automatischen Tests bestanden. Ursache des Absturzes aus dem Absturzprotokoll des Eltern-Handys ermittelt.

## English

Version 0.8.2 (14 December 2026):
- Fixed a crash when a call ended or failed.
- Clearer message when a call cannot connect (TURN missing, unreachable or unknown).
- `turn.sh` supports `FP_TURN_HOME_NET` to allow relaying into the home Wi-Fi, needed when one phone is on mobile data and the other on the home Wi-Fi.

## Français

Version 0.8.2 (14 décembre 2026) :
- Correction d’un plantage à la fin ou à l’échec d’un appel.
- Message plus précis quand un appel ne peut pas s’établir (TURN absent, injoignable ou inconnu).
- `turn.sh` accepte `FP_TURN_HOME_NET` pour autoriser le relais vers le Wi-Fi de la maison, nécessaire quand un téléphone est en données mobiles et l’autre sur le Wi-Fi.

---

# Update: Version 0.8.1

Datum: 14. Dezember 2026 · Startseite „Heute“ für Kinder, Anrufe Eltern → Kind

## Deutsch

### Neu in der App
- **Startseite „Heute“ für Kinder einrichten:** Eltern legen unter *Mehr → Familienmitglieder → Rechte → Startseite „Heute“ einrichten* fest, was ein Kind sieht: Status-Leiste, Level-Karte und Wetter; Kacheln ein-/ausschalten und anordnen; im Kinder-Modus die großen Karten ein-/ausschalten und anordnen (SOS bleibt immer). Auf Wunsch darf das Kind nichts selbst ändern.
- **Anrufe Eltern → Kind:** Angenommene Anrufe blieben auf langsameren Handys bei „Verbinden …“ hängen. Die App wartet jetzt bis zu 15 Sekunden auf den Weg über den Anrufdienst (TURN) und geht sofort weiter, sobald er gefunden ist.

### Neu auf dem Server
- Neuer Datensatz-Typ für die Startseiten-Vorgabe; nur Eltern dürfen ihn schreiben.
- **Server aktualisieren** (`sudo familyplaner-update`) und **alle Handys auf 0.8.1** bringen.

### Getestet
- Alle automatischen Tests bestanden, neu: Startseiten-Vorgabe nur durch Eltern, falsche ID abgelehnt, Kind erhält die Vorgabe beim Abgleich.
- Im Android-Emulator: Editor „Heute“ für ein Kind (Kachel nach oben verschoben, Wetter ausgeschaltet, gespeichert und beim Server angekommen).

## English

Version 0.8.1 (14 December 2026):
- Parents can set up a child’s **“Today” home screen**: show or hide the status bar, level card and weather, choose and order tiles, and choose and order the big cards in kid mode (SOS always stays). Optionally the child cannot change it.
- **Calls parent → child:** accepted calls could hang at “Connecting …” on slower phones. The app now waits up to 15 seconds for the TURN relay path.
- **Server update required** (`sudo familyplaner-update`); update all phones to 0.8.1.

## Français

Version 0.8.1 (14 décembre 2026) :
- Les parents peuvent configurer l’écran **« Aujourd’hui »** d’un enfant : afficher ou masquer la barre d’état, la carte de niveau et la météo, choisir et ordonner les tuiles, et choisir et ordonner les grandes cartes du mode enfant (le bouton SOS reste toujours). L’enfant peut être empêché de le modifier.
- **Appels parent → enfant :** sur les téléphones plus lents, un appel accepté pouvait rester sur « Connexion … ». L’application attend maintenant jusqu’à 15 secondes le relais TURN.
- **Mise à jour du serveur nécessaire** (`sudo familyplaner-update`) ; mettre tous les téléphones en 0.8.1.

---

# Update: Version 0.8.0

Datum: 14. Dezember 2026 · Tic-Tac-Toe, Vier in einer Reihe, Level & Sticker, Anrufe-Kachel, Suche, Mitglieder löschen

## Deutsch

### Neu in der App
- **Tic-Tac-Toe** und **Vier in einer Reihe** (*Mehr → Familienspiele*): zu zweit gegen ein Familienmitglied (jede Person auf dem eigenen Handy, mit Benachrichtigung, wenn man dran ist) oder gegen den **Computer** in drei Stärken. 1 bis 9 Runden, gemalte ✕ und ◯, fallende Steine, hervorgehobene Gewinnreihe.
- **Level & Sticker** (neue Kachel; Kinder sehen ihre Level-Karte auf der Startseite):
  - XP für erledigte Aufgaben (10 XP + 5 je ⭐) und Spiele (Sieg 30 XP, mitgespielt 10 XP, gegen den Computer 10–25 XP, Familieninsel 25 XP je Zeitalter). Aus Spielen höchstens 200 XP pro Tag.
  - Level 1 bis 100 mit Fortschrittsbalken und Benachrichtigung beim Aufstieg.
  - Familien-Rangliste: gesamt, diese Woche oder nach Siegen; kleine Rangliste auch über den Familienspielen.
  - **Stickeralbum:** je Level eine Seite mit 10 Stickern, 1000 Sticker in 20 Themen und 5 Ausgaben (Klassik, Silber, Gold, Regenbogen, Diamant). Neue Sticker springen mit Konfetti herein. Im Kinder-Modus großer Knopf „Mein Stickeralbum“.
- **Anrufe** als eigene Kachel: Familienmitglied antippen und per App anrufen. Eltern immer; Kinder und Gäste nur, wenn ein Elternteil unter *Rechte → Anrufe* freigibt (gilt auch für den Hörer im Chat).
- **Suche** unter *Mehr*: „In der App suchen …“ findet Bereiche, einzelne Spiele und Einstellungen, auch über andere Wörter (z. B. *Zyklus* → Periodenkalender).
- Chatnachrichten gelöschter Mitglieder erscheinen als „Ehemaliges Mitglied“.

### Neu auf dem Server
- Der Server vergibt die XP (neuer Datensatz-Typ, den kein Handy schreiben darf), meldet Level-Aufstiege und schreibt bereits erledigte Aufgaben beim ersten Start einmalig gut.
- Tic-Tac-Toe und Vier in einer Reihe: Jeder Zug wird nachgespielt und nur angenommen, wenn er regelgerecht ist.
- Neues Recht **Anrufe**: Der Server lehnt Anrufe von Kindern und Gästen ohne Freigabe ab.
- Neuer Verwaltungsbefehl **`familyplaner-admin remove-member <id>`**: sperrt das Mitglied sofort und löscht es danach endgültig mit allen eigenen Daten (Geräte, Rechte, Standorte, Benachrichtigungen, XP, Periodenkalender …). Chats und Medien bleiben. Fragt vorher nach („ja“). Der letzte Elternteil ist geschützt.
- Das Verwaltungsprogramm führt keine Startaufgaben des Servers mehr aus.
- **Server muss aktualisiert werden** (`sudo familyplaner-update`), sonst lehnt er die neuen Spiele ab und es gibt keine XP.

### Getestet
- Alle automatischen Tests bestanden (`:shared:test :server:test`, App-Tests), neu: Spielregeln, Computer-Gegner (der schwere Tic-Tac-Toe-Computer verliert nie), Level-Kurve, 1000 verschiedene Sticker, XP-Vergabe, Mogel-Schutz und Level-Benachrichtigung auf dem Server.
- Im Android-Emulator: beide neuen Spiele gegen den Computer (Animationen, Sieg, nächste Runde mit Computer-Eröffnung), Level-Seite mit Rangliste und Verlauf, Stickeralbum mit Feier für neue Sticker, Alben anderer Mitglieder, Ausgaben Silber, Gold und Diamant.
- Neu getestet: Anruf-Freigabe (Kind ohne Freigabe abgelehnt, mit Freigabe erlaubt) und Löschen eines Mitglieds (Daten weg, Chat bleibt, Abmeldung, letzter Elternteil geschützt) als Server-Test; im Emulator Anrufe-Kachel, Suche („periode“, „spiele“) und `remove-member` am Demo-Server.

### Bekannte Einschränkungen
- Bei Quiz und Strichmännchen berechnet das Handy die Punkte; Siege dort sind weniger streng geprüft als bei den Brettspielen.
- Handys mit App-Version 0.7.0 können die neuen Spiele nicht anzeigen. Bitte alle Handys aktualisieren.

## English

Version 0.8.0 (14 December 2026):
- **Tic-tac-toe** and **Four in a row** (*More → Family games*): two players, each on their own phone with a notification when it is their turn, or against the **computer** at three strengths. 1 to 9 rounds, animated marks, falling discs and a highlighted winning line.
- **Levels & stickers:** XP for completed tasks (10 XP + 5 per ⭐) and games (win 30 XP, taking part 10 XP, vs. computer 10–25 XP, family island 25 XP per age; at most 200 game XP per day). Levels 1–100 with a progress bar and a notification on level-up, a family leaderboard (overall, this week, wins) and a **sticker album** with 10 stickers per level, 1000 in total, in 20 themes and 5 editions. New stickers are celebrated with an animation. Children see their level card on the home screen.
- XP is granted only by the server; tasks completed before the update are credited once. Every board-game move is checked by the server.
- **Calls** get their own tile. Parents can always call; children and guests only after a parent enables *Permissions → Calls*.
- **Search** under *More* finds areas, single games and settings by keyword.
- New admin command **`familyplaner-admin remove-member <id>`** permanently deletes a member and all of their data; chats and media are kept. It asks for confirmation; the last parent cannot be deleted.
- **Server update required** (`sudo familyplaner-update`).
- Tested with automated tests and in the Android emulator.

## Français

Version 0.8.0 (14 décembre 2026) :
- **Morpion** et **Quatre en ligne** (*Plus → Jeux en famille*) : à deux, chacun sur son téléphone avec une notification quand c’est son tour, ou contre l’**ordinateur** en trois niveaux. 1 à 9 manches, symboles dessinés, jetons qui tombent, ligne gagnante mise en évidence.
- **Niveaux et autocollants :** des XP pour les tâches terminées (10 XP + 5 par ⭐) et les jeux (victoire 30 XP, participation 10 XP, contre l’ordinateur 10 à 25 XP, île familiale 25 XP par époque ; au plus 200 XP de jeux par jour). Niveaux 1 à 100 avec barre de progression et notification, classement familial (total, cette semaine, victoires) et **album d’autocollants** : 10 par niveau, 1000 au total, 20 thèmes et 5 éditions. Les nouveaux autocollants arrivent avec une animation. Les enfants voient leur niveau sur l’écran d’accueil.
- Seul le serveur attribue les XP ; les tâches déjà terminées avant la mise à jour sont comptées une fois. Chaque coup des jeux de plateau est vérifié par le serveur.
- **Appels** dans une tuile dédiée. Les parents peuvent toujours appeler ; les enfants et les invités seulement après autorisation d’un parent (*Droits → Appels*).
- **Recherche** dans *Plus* : trouver les rubriques, les jeux et les réglages par mot-clé.
- Nouvelle commande d’administration **`familyplaner-admin remove-member <id>`** : supprime définitivement un membre et toutes ses données ; les discussions et les médias sont conservés. Confirmation demandée ; le dernier parent ne peut pas être supprimé.
- **Mise à jour du serveur nécessaire** (`sudo familyplaner-update`).
- Testé avec les tests automatiques et dans l’émulateur Android.

---

# Update: Version 0.7.0

Datum: 13. Dezember 2026 · Eigener Hintergrund, Wetter-Ansichten, Periodenkalender-Tagesmenü, Familienspiele

## Deutsch

### Neu in der App
- **Eigener Hintergrund** (*Mehr → Design → Hintergrund*): Standard, Farbe, Verlauf (zwei Farben), eigenes Bild aus der Galerie oder **das aktuelle Wetter** als realistischer Himmel (Tageszeit, Sonne, Mond, Sterne, Wolken, Regen, Schnee, Nebel, Gewitter; Sonnenauf- und -untergang je nach Jahreszeit). Ein Regler „Abdeckung“ hält Text lesbar; bei dunklem Himmel und hellem Design deckt die App automatisch mehr ab.
- **Wetter auf der Startseite** (*Mehr → Design*):
  - Anzeige als Kachel, ohne Kachel direkt bei „Guten Tag …!“ (Temperatur, Wetter, Min/Max, Tipp) oder aus.
  - Stil: Standard-Design oder realistische Ansicht.
  - Zeitraum: nur heute, 3 Tage oder Wochenvorschau.
  - Animation an oder aus.
- **Periodenkalender:** Ein Tipp auf einen Kalendertag öffnet jetzt ein Menü mit **Beginn der Periode** (bzw. „Periode endet an diesem Tag“), **Notiz hinzufügen/bearbeiten**, **Periode bearbeiten** (Beginn verschieben, Dauer ändern, löschen) und **Tagebuch**. Vorher ließen sich dort keine neuen Einträge anlegen.
- **Familienspiele** (*Mehr → Familienspiele*): Alle ausgewählten Mitglieder sind abwechselnd dran und bekommen eine Benachrichtigung, wenn sie am Zug sind. Drei Schwierigkeitsstufen, Punkte und Animationen.
  - **Familien-Quiz:** Kategorie wählen, 3 Fragen mit Zeitlimit für alle, Bonus für schnelle Antworten. Über 100 Fragen in 7 Kategorien plus Rechenaufgaben.
  - **Strichmännchen:** Wort raten, Buchstabe für Buchstabe. Freundliches Strichmännchen ohne Galgen; das Wort kommt aus der App oder jemand denkt sich eins aus.
  - **Familieninsel:** gemeinsam eine Insel aufbauen: sammeln, basteln (Werkzeuge, Seile, Bretter, Brot …), bauen, säen, Tiere halten und füttern, tauschen, fünf Zeitalter bis zur Inselstadt. Kein Gewinner, niemand verliert.
  - Kinder dürfen standardmäßig mitspielen; Eltern können das pro Kind abschalten.

### Neu auf dem Server
- Neuer Datensatz-Typ „Spiel“. Der Server prüft, dass nur die Person ziehen darf, die dran ist, dass alle Mitspieler zur Familie gehören und dass niemand einen veralteten Spielstand speichert. Löschen dürfen nur Eltern und wer das Spiel gestartet hat.
- Benachrichtigungen „Ich bin im Spiel an der Reihe“ und „Spiel beendet“.
- **Server muss aktualisiert werden** (`sudo familyplaner-update`), sonst lehnt er die Spiele ab.

### Getestet
- Alle automatischen Tests bestanden (`:shared:test :server:test`, App-Tests), neu: Spielregeln, Quiz-Fragen und Rechenaufgaben, Strichmännchen, Insel, Zugreihenfolge und Rechte auf dem Server.
- Im Android-Emulator: Hintergründe (Wetter klassisch und realistisch, Regen, Abend, Nacht), Wetter-Kachel und Wetter bei der Begrüßung, Quiz (Kategorie, Zeitlimit, Punkte, zweite Runde), Strichmännchen (Zufallswort, Fehler, Zugwechsel), Insel (sammeln, bauen, Runde beenden), Periodenkalender-Tagesmenü (Beginn, Notiz, Bearbeiten, Löschen).
- **Nicht geprüft:** auf einem echten Handy, Hintergrund mit eigenem Bild, dunkles Design mit Hintergrund, Insel ab Zeitalter 2.

### Bekannte Einschränkungen
- Sonnenauf- und -untergang im Wetter-Hintergrund gelten für Mitteldeutschland, nicht exakt für den Wohnort.
- Ein Spiel, bei dem man Wörter auf ein Brett legt, fehlt noch: Dafür bräuchte die App ein Wörterbuch.

## English

Version 0.7.0 (13 December 2026):
- **Custom background** (*More → Design*): colour, gradient, your own photo, or **the current weather** as a realistic sky (time of day, sun, moon, stars, clouds, rain, snow, fog, thunderstorms). A “cover” slider keeps text readable.
- **Weather on the home screen:** as a tile, inline next to the greeting, or off; classic or realistic style; today only, 3 days or the week; with or without animation.
- **Period calendar:** tapping a day now offers *Period started*, *Add note*, *Edit period* (move start, change length, delete) and *Log*. Before, no new entries could be added there.
- **Family games** (*More → Family games*): everyone takes turns and gets a notification when it is their turn. Three difficulty levels, points and animations. *Family quiz* (timed questions, over 100 in 7 categories plus maths), *Stick figure* (guess the word, friendly drawing without gallows) and *Family island* (build an island together: gather, craft, build, farm animals, five ages, no winner and nobody loses). Children may play by default; parents can turn it off.
- **Server update required** (`sudo familyplaner-update`): new record type with turn checks.
- Tested with automated tests and in the Android emulator; not yet on a real phone.

## Français

Version 0.7.0 (13 décembre 2026) :
- **Fond personnalisé** (*Plus → Design*) : couleur, dégradé, photo personnelle ou **la météo actuelle** en ciel réaliste (moment de la journée, soleil, lune, étoiles, nuages, pluie, neige, brouillard, orage). Un curseur « Voile » garde le texte lisible.
- **Météo sur l’accueil :** en tuile, à côté du message d’accueil ou désactivée ; style classique ou réaliste ; aujourd’hui, 3 jours ou la semaine ; avec ou sans animation.
- **Calendrier des règles :** un appui sur un jour propose *Début des règles*, *Ajouter une note*, *Modifier les règles* (décaler le début, changer la durée, supprimer) et *Journal*. Avant, on ne pouvait pas y ajouter d’entrées.
- **Jeux en famille** (*Plus → Jeux en famille*) : chacun joue à son tour et reçoit une notification quand c’est à lui ou à elle. Trois niveaux, des points et des animations. *Quiz familial* (questions chronométrées, plus de 100 dans 7 catégories plus du calcul), *Bonhomme bâton* (deviner le mot, dessin sympathique sans potence) et *Île familiale* (construire une île ensemble : récolter, fabriquer, bâtir, ferme et animaux, cinq époques, sans gagnant ni perdant). Les enfants peuvent jouer par défaut ; les parents peuvent le désactiver.
- **Mise à jour du serveur nécessaire** (`sudo familyplaner-update`) : nouveau type de données avec contrôle des tours.
- Testé avec les tests automatiques et dans l’émulateur Android ; pas encore sur un vrai téléphone.

---

# Update: Version 0.6.0

Datum: 13. Dezember 2026 · Anrufbildschirm, SOS-Widget, Periodenkalender

## Deutsch

### Neu in der App
- **Anrufe mit Anrufbildschirm, Klingelton und Vibration:**
  - Ein App-Anruf öffnet jetzt einen Anrufbildschirm mit Annehmen und Ablehnen, auch bei gesperrtem Handy. Vorher kam nur eine Benachrichtigung.
  - Das Handy klingelt mit dem eingestellten Klingelton und vibriert, bis angenommen, abgelehnt oder aufgelegt wird. Die Lautstärketaste macht es leise.
  - Wie bei normalen Anrufen: lautlos = kein Ton, Vibration = nur vibrieren.
  - Zwei neue Zeilen im Selbsttest (*Mehr → Benachrichtigungen*): „Anrufbildschirm bei gesperrtem Handy“ und „… bei entsperrtem Handy“ (Erlaubnis *Über anderen Apps einblenden*). Antippen öffnet die passende Einstellung.
  - Der Name des Anrufers erscheint auch, wenn das Mitglied gerade erst beigetreten ist.
- **SOS-Widget** für den Startbildschirm: roter SOS-Knopf (1 × 1). Antippen öffnet sofort den Notfall-Bildschirm mit dem gleichen SOS-Knopf wie in der App (kurz drücken: Eltern benachrichtigen, 1 Sekunde halten: lauter Alarm). Das Kind muss die App nicht erst öffnen.
- **Periodenkalender** (*Mehr → Periodenkalender*):
  - Heute-Ansicht mit Tagen bis zur Periode, Zyklustag, fruchtbaren Tagen und Eisprung; Knopf „Periode hat begonnen“ bzw. „endet heute“.
  - Monatskalender mit Periode, erwarteter Periode, fruchtbaren Tagen und Eisprung; Tage einzeln als Periodentag markieren.
  - Tagebuch: Blutung, Symptome, Stimmung, Temperatur, Gewicht, Intimität, Tests, Pille, Wasser, Schlaf, Notiz.
  - Analyse: mittlere Zyklus- und Periodenlänge, alle Zyklen als Punktleiste, Temperaturkurve, häufigste Symptome.
  - Erinnerungen vor der Periode, an fruchtbare Tage und an die Pille, standardmäßig diskret formuliert.
  - **Import** aus der App „Periodenkalender“ (Sicherungsdatei `.pc`), aus CSV/Text, Kalenderdateien (`.ics`) und JSON, mit Vorschau und ohne Doppelte. **Export** als CSV.
  - **Privat:** nur die Person selbst sieht ihre Daten (auch Eltern nicht), verschlüsselt auf dem Server. Optional Freigabe an ausgewählte Mitglieder (Partner-Modus) und Sperre mit Fingerabdruck/PIN.
  - Jugendliche (Vorlage „Teenager“) haben den Bereich automatisch, für andere Kinder schalten Eltern ihn frei.

### Neu auf dem Server
- Drei neue Datensatz-Typen für den Periodenkalender, verschlüsselt gespeichert.
- Nur die Besitzerin bzw. der Besitzer darf schreiben. Andere bekommen die Einträge nicht, auch Eltern nicht, außer bei Freigabe. Wird eine Freigabe zurückgenommen, löschen die betroffenen Handys die Daten.
- **Server muss aktualisiert werden** (`sudo familyplaner-update`), sonst lehnt er die neuen Einträge ab.

### Getestet
- Alle automatischen Tests bestanden (`:shared:test :server:test`, App-Tests), darunter neu: Vorhersage, Verspätung, Import (.pc, CSV, ICS, JSON), Datenschutz und Zurücknehmen der Freigabe auf dem Server.
- Import mit einer echten Periodenkalender-Sicherung geprüft: Werte stimmen mit der Original-App überein.
- Im Android-Emulator: Periodenkalender (Import, Heute, Kalender, Analyse), Anruf im Vordergrund und bei gesperrtem Handy (Bildschirm wacht auf, Klingelton und Vibration laufen, enden beim Auflegen und Ablehnen), SOS-Widget (hinzufügen, antippen, SOS gesendet).
- **Nicht auf einem echten Handy geprüft.** Besonders Samsung kann bei Vollbild-Anrufen eigene Einstellungen haben.

### Bekannte Einschränkungen
- Bei entsperrtem Handy erscheint ohne die Erlaubnis „Über anderen Apps einblenden“ nur ein Banner (Android-Vorgabe).
- Die Zyklus-Vorhersage ist eine Schätzung und kein Verhütungsmittel.

## English

Version 0.6.0 (13 December 2026):
- **Incoming calls with a call screen, ringtone and vibration:** an app call now opens a full call screen with answer/decline, even on the lock screen (before: only a notification). It rings with the phone’s ringtone and vibrates until answered, declined or hung up; volume keys silence it. Silent mode means no sound, as with normal calls. Two new rows in *More → Notifications → Self-test* show whether the needed permissions (full-screen notifications, display over other apps) are granted.
- **SOS widget:** a red SOS button on the home screen (1 × 1). Tapping it opens the emergency screen with the same SOS button as in the app, so a child doesn’t have to open the app first.
- **Period calendar** (*More → Period calendar*): today view with days until the next period, cycle day, fertile window and ovulation; month calendar; daily log (flow, symptoms, mood, temperature, weight, intimacy, tests, pill, water, sleep, notes); analysis with averages, all cycles and a temperature chart; discreet reminders. **Import** from the “Period Calendar” app backup (`.pc`), CSV/text, `.ics` and JSON with a preview; **export** as CSV.
- **Private by design:** only the owner sees their data (parents too can’t), stored encrypted on the server. Optional sharing with chosen members (partner mode) and fingerprint/PIN lock. Teens get the module automatically; parents can enable it for other children.
- **Server update required** (`sudo familyplaner-update`): new record types.
- Tested with automated tests, a real backup file and in the Android emulator; not yet on a real phone.

## Français

Version 0.6.0 (13 décembre 2026) :
- **Appels avec écran d’appel, sonnerie et vibration :** un appel dans l’app ouvre maintenant un écran d’appel avec Répondre/Refuser, même téléphone verrouillé (avant : seulement une notification). Le téléphone sonne avec sa sonnerie et vibre jusqu’à la réponse, au refus ou au raccrochage ; les touches de volume coupent la sonnerie. En mode silencieux, pas de son, comme pour un appel normal. Deux nouvelles lignes dans *Plus → Notifications → Autotest* indiquent si les autorisations nécessaires (notifications plein écran, affichage par-dessus les autres applis) sont accordées.
- **Widget SOS :** un bouton SOS rouge sur l’écran d’accueil (1 × 1). Un appui ouvre l’écran d’urgence avec le même bouton SOS que dans l’app : l’enfant n’a pas besoin d’ouvrir l’app.
- **Calendrier des règles** (*Plus → Calendrier des règles*) : vue du jour (jours avant les prochaines règles, jour du cycle, fenêtre fertile, ovulation), calendrier mensuel, journal quotidien (flux, symptômes, humeur, température, poids, rapports, tests, pilule, eau, sommeil, notes), analyse avec moyennes, tous les cycles et courbe de température, rappels discrets. **Import** depuis la sauvegarde de l’app « Period Calendar » (`.pc`), CSV/texte, `.ics` et JSON avec aperçu ; **export** en CSV.
- **Privé :** seule la personne concernée voit ses données (pas même les parents), chiffrées sur le serveur. Partage optionnel avec des membres choisis (mode partenaire) et verrouillage par empreinte/PIN. Les adolescents ont le module automatiquement ; les parents peuvent l’activer pour les autres enfants.
- **Mise à jour du serveur nécessaire** (`sudo familyplaner-update`) : nouveaux types de données.
- Testé avec les tests automatiques, un vrai fichier de sauvegarde et dans l’émulateur Android ; pas encore sur un vrai téléphone.

---

# Update: Version 0.5.0

Datum: 11. Dezember 2026 · Etappe 5b der Worklist (Module Phase 3)

## Deutsch

### Neu in der App
- **Neues Design** (hell, modern): weiße Flächen, Karten ohne Schatten, farbige Symbole.
  - Startseite: eigene Kopfzeile (Begrüßung, Datum, Profil, Benachrichtigungen), darunter eine **animierte Wetter-Kachel**, dann die Bereiche als **Kacheln** (oder Liste).
  - **Kalender** mit den Ansichten Monat, Woche, Tag und Liste, Woche ab Montag, Kalenderwochen, Wischen zum Blättern.
  - **Mehr → Design:** Hell/Dunkel/wie Handy, 8 Akzentfarben, Farben vom Hintergrundbild, Schriftgröße, Ecken, Kacheln oder Liste.
  - **Kacheln frei anpassen:** ziehen, klein/breit/**mit Inhalt** (wie „Heute“ oder „Offene Aufgaben“), ausblenden, mit oder ohne Themen-Überschriften.
  - **Karte** bleibt hell und lesbar, auch wenn das Handy im Dunkelmodus ist.
- **Handy suchen** (Eltern, *Mehr → Handy suchen* oder auf der Karte „Klingeln“): Das gewählte Handy klingelt und vibriert laut, auch wenn es lautlos ist, bis „Ton aus“ gedrückt wird (höchstens 3 Minuten).
- **Server hinter Reverse-Proxy:** Installation mit `FP_BEHIND_PROXY=1`; HTTPS macht der vorhandene Proxy, Anleitung inklusive Authelia in `Anleitung-HTTPS-Authelia.md`.
- **Farbige Kacheln:** Kacheln in hellen Pastellfarben passend zum Symbol (z. B. Kalender hellblau). Unter *Kacheln anpassen* über die Palette je Kachel eine andere Farbe oder ohne Farbe wählen; ganz abschaltbar.
- **Routinen:** wiederkehrende Erinnerungen zu fester Uhrzeit an gewählten Wochentagen, z. B. „Schwimmsachen einpacken“ morgens oder „Hausaufgabenheft vorschreiben“ abends. Jede gewählte Person wird auf dem eigenen Handy erinnert, auch Kinder.
- **Schnell-Status:** auf der Startseite mit einem Tipp „ist auf dem Heimweg“, „ist bei der Arbeit“ … oder eigenen Text setzen. Die Familie sieht ihn, Kinder unter „Wo ist …?“. Er verschwindet von selbst.
- **Kinder-Modus:** Countdowns vollständig lesbar (Titel über die ganze Breite, Restzeit darunter, Schrift passt sich an).
- **Startseite:** Begrüßung in einer Zeile („Hallo, Papa!“) in großer Schrift.
- **SOS im Kinder-Modus:** kurz drücken benachrichtigt die Eltern. 1 Sekunde halten (Timerkreis um den Knopf) benachrichtigt, öffnet ein Fenster mit großen Bildern der Eltern zum direkten Anrufen (schließbar) und startet auf dem Kinderhandy einen sehr lauten Sirenenton der App, auch bei lautlos gestelltem Handy. Der Alarm endet erst mit einem erneuten kurzen Druck auf SOS; läuft er länger als 5 Sekunden, nur mit der 4-stelligen Alarm-PIN (*Mehr → SOS-Alarm-PIN*, legen Eltern fest).
- **Neues App-Symbol:** bunte Notizzettel, in der Mitte eine Familie mit Herz.
- **Behoben:** Bei der Bildersuche im Essensplan erschienen keine Vorschaubilder (Server bekam von Openverse Fehler 406).
- **Haushaltsbuch** (nur Eltern, Menü „Mehr“):
  - Einnahmen und Ausgaben mit Kategorien, Monatsübersicht mit Saldo.
  - Tortendiagramm nach Kategorie und Balken für die letzten 6 Monate.
  - Kassenbon fotografieren oder aus der Galerie wählen.
  - **Daueraufträge** (monatlich, vierteljährlich, jährlich) werden am Fälligkeitstag automatisch gebucht, nie rückwirkend.
  - **Budgets** gesamt und pro Kategorie, mit Hinweis bei 90 % und 100 %.
  - **CSV-Export** (für Excel, mit Semikolon; Formeln werden entschärft).
  - Keine Screenshots und keine Vorschau im App-Wechsler.
- **Karten & Codes:**
  - Kundenkarten als Barcode oder QR-Code (zum Einscannen mit der Kamera), WLAN mit QR-Code zum Verbinden, Codes (Alarmanlage, Schloss), Zugänge und Notizen.
  - **Entsperren mit Fingerabdruck oder Handy-PIN** (gilt 5 Minuten).
  - Freigabe pro Eintrag: nur für mich, für ausgewählte Mitglieder oder für alle. Nur der Ersteller ändert einen Eintrag.
  - Beim Anzeigen einer Karte wird der Bildschirm hell. Kopierte Codes werden als vertraulich markiert.
  - Keine Screenshots und keine Vorschau im App-Wechsler.
- **Ferien & Betreuung:**
  - Schulferien und Feiertage für das eingestellte Bundesland, automatisch (Eltern wechseln das Bundesland oben rechts).
  - Betreuungsplan: wer hat frei, wer betreut (auch Oma & Co.). Pro Ferien steht, ob alle Tage abgedeckt sind.
  - Ferien und Feiertage erscheinen im Kalender.
- **Urlaub:**
  - Reisen mit Ort, Datum und Mitreisenden. Wetter am Ziel (über die Ortssuche).
  - **Packlisten pro Person** mit Vorschlägen nach Jahreszeit; Kinder bekommen große Bilder und haken ihre eigene Liste selbst ab.
  - Budget mit Ausgaben, Dokumente (PDF oder Foto, z. B. Buchung und Tickets).
  - Reisen erscheinen im Kalender und als Countdown.
- **Medikamente & Arzttermine:**
  - Einnahmeplan mit Uhrzeiten und Erinnerung; „genommen“ abhaken. Eltern sehen, ob ein Kind es genommen hat.
  - Arzt-, Vorsorge-, Impf- und Zahnarzttermine mit Erinnerung am Vorabend und 2 Stunden vorher; sie stehen auch im Kalender.
  - **U-Untersuchungen** (U3 bis J2) werden für Kinder mit Geburtsjahr vorgeschlagen, ein Tipp legt den Termin an.
  - Kinder sehen nur ihre eigenen Gesundheitsdaten.
- **Familien-Galerie:**
  - Alben mit Fotos und **Videos** (bis 100 MB). Das Vorschaubild für Videos erzeugt das Handy.
  - Reaktionen und Kommentare, Bildunterschrift, Titelbild.
  - Alben lassen sich auf ausgewählte Mitglieder beschränken.
  - **„Ins Album“** direkt aus der Bildansicht im Chat und auf der Pinnwand.
  - Fotos werden verkleinert, der Server entfernt GPS-Daten.
- **Countdowns:**
  - Automatisch für Ferien, Weihnachten, Reisen und Geburtstage, dazu eigene Countdowns mit Symbol.
  - Karte auf der Startseite. Für Kinder heißt es „Noch 12 × schlafen“.
  - Neues **Widget „Countdowns“**.

### Neu auf dem Server
- **Kindgerechte Einkaufsliste:** neue Ansicht „Mit Bildern (für Kinder)“ – große Bildkacheln zeigen, was gebraucht wird (🍌 🥛 🍞 …). Kinder öffnen sie über „Einkaufsliste“ im Kinder-Modus und können dort **nur abhaken**, nichts hinzufügen oder löschen; das prüft auch der Server. Eltern können die Ansicht ebenfalls wählen, müssen aber nicht.
- **Karte:** startet mit dem Abstand wie nach „Mein Standort“ statt ganz nah, standardmäßig in **3D** (schräg von vorne). Kleine Schalter: **2D/3D** und **Satellit/Karte** (Satellitenbilder von Esri, abschaltbar mit `MAP_SATELLITE=aus` bzw. `FP_MAP_SATELLITE=aus`).
- **Server direkt von GitHub aktualisieren:** `sudo familyplaner-update --repo <GitHub-URL>` holt den neuesten Stand, macht eine Sicherung und spielt das Update ein. Danach reicht `sudo familyplaner-update`.
- **Bereit für GitHub:** README mit Screenshots (nur Beispieldaten „Familie Muster“), persönliche Anleitungen nach `privat/` (nicht hochgeladen), `.gitattributes` für Linux-Zeilenenden.
- Kleinigkeiten: Reiter im Essensplan und die untere Leiste („Aufgaben“) werden nicht mehr abgeschnitten.
- **App-Anrufe:** telefonieren in der Familie über WLAN oder mobile Daten, ohne Telefonnummer – aus dem Chat (Hörer-Symbol) oder beim Kind im SOS-Fenster („App“). Klingelt mit Annehmen/Ablehnen, auch bei gesperrtem Bildschirm. Für Anrufe von unterwegs TURN einrichten: [Anleitung-Anrufe.md](Anleitung-Anrufe.md).
- **Rezepte entdecken:** neuer Reiter im Essensplan mit Vorschlägen von Gaumenfreundin, Familienkost und Chefkoch, Suche und Schnellfiltern; „Importieren“ legt das Rezept unter „Rezepte“ ab.
- **Einkaufsliste ohne Kategorien** (umschaltbar) und **Benachrichtigungsverlauf leeren**.
- **Handy suchen sofort:** der Suchton startet direkt nach dem Push, auch wenn Android Hintergrunddienste blockiert (Wecker-Umweg bzw. Vollbild-Benachrichtigung).
- **Karte:** lädt sofort und lässt sich mit einem Finger verschieben. **Sicherheitszonen** haben eine Adresssuche.
- **Bildsuche robuster:** wartet länger auf den Bilderdienst (Openverse) und meldet „antwortet gerade zu langsam“ statt „Server nicht erreichbar“. Im Essensplan bleiben die Bild-Knöpfe („Suchen“ usw.) einzeilig.
- **Verschlüsselung gespeicherter Daten** (AES-256-GCM) für Codes, Haushaltsbuch, Medikamente, Einnahmen, Arzttermine und Notfall-Infos. Ältere Notfall-Infos werden beim Start einmalig nachträglich verschlüsselt.
  - Der Schlüssel liegt in `data-key.txt` im Datenordner (wird mitgesichert) oder kommt aus `DATA_KEY` in der `.env`.
  - **Wichtig:** Ohne diesen Schlüssel sind die verschlüsselten Daten verloren. Backup des Datenordners aufbewahren.
- **Ferien:** Der Server holt Schulferien und Feiertage bei der OpenHolidays-API (kostenlos, ohne Schlüssel) und speichert sie 7 Tage zwischen. Ohne Internet berechnet er die gesetzlichen Feiertage selbst. Die Handys sprechen keine fremde Seite an.
- Neue Hintergrund-Aufgaben: Daueraufträge buchen, Medikamenten-Erinnerung und Hinweis an die Eltern bei vergessener Einnahme, Arzttermin-Erinnerungen, Hinweis bei Betreuungslücken (bis 4 Wochen vor den Ferien).
- Hinweise bei Budget-Grenzen und neuen Fotos in einem Album (höchstens einer pro halbe Stunde).
- Uploads bis 100 MB für Videos (mp4, 3gp, webm, mov), Abruf als Stream. Neue Routen `PUT /api/v1/media/{id}/thumb` und `GET /api/v1/holidays`.
- Strenge Rechteprüfung pro Typ. Versteckte Codes und Alben bekommen die Geräte als gelöscht gemeldet, damit sie dort verschwinden.
- **Installation ohne Docker** (nachgereicht): `deploy/native/install.sh` richtet PostgreSQL, den Server als systemd-Dienst, ntfy und Caddy direkt auf Debian, Ubuntu oder Raspberry Pi OS (64 Bit) ein; dazu `backup.sh`, `update.sh` und `familyplaner-admin`. Neue Einstellung `FP_HOST`: Der Server lauscht dann nur lokal. Noch nicht auf einem echten Linux-System ausprobiert.

### Getestet
- 73 automatische Tests (24 gemeinsam, 49 Server), alle bestanden. Neu getestet:
  - Codes verschlüsselt in der Datenbank, Freigabe und Entzug, nur der Ersteller ändert.
  - Nachträgliche Verschlüsselung der Notfall-Infos.
  - Haushaltsbuch nur für Eltern; Dauerauftrag bucht genau einmal und nicht rückwirkend; Budget-Hinweis bei 90 %.
  - Medikamenten-Erinnerung und Hinweis bei vergessener Einnahme; Abhaken nur selbst oder durch Eltern; Gesundheitsdaten nur für das eigene Kind sichtbar.
  - Arzttermin-Erinnerungen, versteckte Alben, Reaktionen, Kommentare, Video-Vorschaubild.
  - Ferien aus der API, Zwischenspeicher, Ersatz ohne Internet, Betreuungslücken.
  - Packlisten-Rechte, Feiertage aller Bundesländer, Ostern, Daueraufträge, CSV, U-Untersuchungen, Countdowns.
- Debug-APK baut fehlerfrei (ca. 77 MB).
- **Nicht auf einem Handy oder Emulator ausprobiert.** Ungeprüft sind damit alle neuen Bildschirme, Fingerabdruck/PIN, Screenshot-Sperre, Barcode-Anzeige und -Scan, Video-Upload und -Wiedergabe, CSV-Export und das neue Widget. Die OpenHolidays-API wurde einmal von Hand für Thüringen abgefragt; die automatischen Tests laufen gegen nachgestellte Antworten. Docker-Betrieb auf Linux weiterhin ungetestet.

### Bekannte Einschränkungen
- Datei-IDs (Fotos, Belege, Dokumente) sind nicht zu erraten. Wer eine ID kennt, kann die Datei aber als Familienmitglied abrufen, auch aus einem versteckten Album.
- Fotos aus einem Album, das nachträglich versteckt wird, verschwinden aus der App. Bereits geladene Bilder können im Zwischenspeicher des Handys bleiben.
- Das Countdown-Widget zeigt immer „Noch N Tage“, nicht die Kinder-Form.

## English

Version 0.5.0 (11 December 2026) adds stage 5b of the worklist (modules, phase 3):
- **New light design:** animated weather behind the greeting on Home, areas as tiles or a list, calendar with month, week, day and list views (weeks start on Monday), and *More → Design* for light/dark, accent colour, font size and corners.
- **Child-friendly shopping list:** new “With pictures (for kids)” view with large picture tiles (🍌 🥛 🍞 …). Children open it via “Shopping list” in kid mode and can **only tick items off**, not add or delete (enforced by the server). Parents can use the view too, but don’t have to.
- **Map:** opens at the distance of “My location” instead of very close, in **3D** (tilted) by default. Small toggles for **2D/3D** and **satellite/map** (Esri imagery, disable with `MAP_SATELLITE=aus` / `FP_MAP_SATELLITE=aus`).
- **Update the server from GitHub:** `sudo familyplaner-update --repo <GitHub URL>` fetches the latest version, makes a backup and installs it. Afterwards `sudo familyplaner-update` is enough.
- **Ready for GitHub:** README with screenshots (sample data only), personal guides moved to `privat/` (not uploaded), `.gitattributes` for Linux line endings.
- **App calls:** call family members over Wi-Fi or mobile data without a phone number – from a chat (phone icon) or on the child’s SOS screen (“App”). Rings with answer/decline, even on the lock screen. For calls on the go, set up TURN: [Anleitung-Anrufe.md](Anleitung-Anrufe.md).
- **Discover recipes:** new meal plan tab with suggestions from Gaumenfreundin, Familienkost and Chefkoch, search and quick filters; “Import” saves the recipe under “Recipes”.
- **Shopping list without categories** (switchable) and **clear notification history**.
- **Find phone immediately:** the sound starts right after the push, even when Android blocks background services (alarm workaround or full-screen notification).
- **Map:** loads immediately and pans with one finger. **Safe zones** have an address search.
- **Image search more robust:** waits longer for the image service (Openverse) and says it is “responding too slowly” instead of “server not reachable”. Meal plan image buttons (“Search” etc.) stay on one line.
- **Find phone** (parents, *More → Find phone* or “Ring” on the map): the chosen phone rings and vibrates loudly, even in silent mode, until “Sound off” is pressed (max. 3 minutes).
- **Server behind a reverse proxy:** install with `FP_BEHIND_PROXY=1`; the existing proxy handles HTTPS (guide incl. Authelia in `Anleitung-HTTPS-Authelia.md`).
- **Coloured tiles:** pastel tiles matching their icon; colour per tile (or none) in *Customise tiles*.
- **Routines:** recurring reminders at a set time on chosen weekdays (e.g. swim kit in the morning, homework diary in the evening), delivered on each chosen person’s phone.
- **Quick status:** one tap on Home sets “is on the way home”, “is at work” … or your own text; children see it under “Where is …?”. It expires automatically.
- **Kid mode:** countdowns fully readable (title across the full width, time left below).
- **Home:** greeting on one line (“Hallo, Papa!”) in large type.
- **SOS in kid mode:** a short press notifies the parents. Holding for 1 second (timer ring around the button) opens a pop-up with large parent pictures for a direct call (can be closed) and plays a very loud siren generated by the app on the child’s phone, even in silent mode. The alarm stops only with another short press on SOS; after 5 seconds this requires the 4-digit alarm PIN set by the parents.
- **New app icon:** colourful sticky notes with a family and a heart in the middle.
- **Household book** (parents only):
  - Income and expenses with categories, pie and bar charts, and receipt photos.
  - Standing orders booked automatically on the due date.
  - Monthly budgets with 90 % and 100 % warnings, and CSV export.
  - Screenshots are blocked.
- **Cards & codes:**
  - Loyalty cards as barcode or QR (scan with the camera), Wi-Fi with a join QR code, alarm and lock codes, logins and notes.
  - Unlocked with fingerprint or phone PIN, shared per entry, and screenshots are blocked.
- **Holidays & care:**
  - School and public holidays per federal state, fetched by the server from OpenHolidays (with an offline fallback for public holidays).
  - A care plan showing who is off or looking after the children, with a warning about uncovered days.
  - Holidays appear in the calendar.
- **Trips:** destination weather, packing lists per person (kids tick off their own), budget and documents.
- **Medication & appointments:**
  - Dose schedules with reminders and a "taken" check, with parents alerted if a child missed a dose.
  - Doctor, check-up and vaccination appointments with reminders, also shown in the calendar.
  - German U-check-ups are suggested from the child's birth date.
- **Family gallery:** albums with photos and videos up to 100 MB (the phone makes the video thumbnail), reactions, comments, per-member visibility and "add to album" from chat and pinboard.
- **Countdowns:** automatic and custom ones on Home, as "Noch 12 × schlafen" for kids, plus a new widget.
- **Encryption at rest** (AES-256-GCM) for codes, finances, health data and emergency info. The key is `data-key.txt` in the data folder or `DATA_KEY`; losing it means losing that data.
- 73 automated tests pass and the debug APK builds. Nothing has been run on a device yet.

## Français

La version 0.5.0 (11 décembre 2026) ajoute l’étape 5b (modules, phase 3) :
- **Nouveau design clair :** météo animée derrière le message d’accueil, rubriques en tuiles ou en liste, calendrier en vue mois, semaine, jour et liste (semaine commençant le lundi), et *Plus → Design* pour clair/sombre, couleur d’accent, taille du texte et coins.
- **Liste de courses pour enfants :** nouvelle vue « Avec images (pour enfants) » avec de grandes tuiles illustrées (🍌 🥛 🍞 …). Les enfants l’ouvrent via « Liste de courses » en mode enfant et peuvent **seulement cocher**, ni ajouter ni supprimer (contrôlé par le serveur). Les parents peuvent aussi l’utiliser, sans obligation.
- **Carte :** s’ouvre à la distance de « Ma position » au lieu de très près, en **3D** (inclinée) par défaut. Petits boutons **2D/3D** et **satellite/carte** (images Esri, désactivables avec `MAP_SATELLITE=aus` / `FP_MAP_SATELLITE=aus`).
- **Mettre à jour le serveur depuis GitHub :** `sudo familyplaner-update --repo <URL GitHub>` récupère la dernière version, fait une sauvegarde et l’installe. Ensuite `sudo familyplaner-update` suffit.
- **Prêt pour GitHub :** README avec captures d’écran (données d’exemple uniquement), guides personnels déplacés dans `privat/` (non publié), `.gitattributes` pour les fins de ligne Linux.
- **Appels dans l’app :** appeler la famille via Wi-Fi ou données mobiles, sans numéro de téléphone – depuis une discussion (icône de combiné) ou sur l’écran SOS de l’enfant (« App »). Sonnerie avec accepter/refuser, même écran verrouillé. Pour appeler en déplacement, configurer TURN : [Anleitung-Anrufe.md](Anleitung-Anrufe.md).
- **Découvrir des recettes :** nouvel onglet du plan des repas avec des suggestions de Gaumenfreundin, Familienkost et Chefkoch, recherche et filtres rapides ; « Importer » enregistre la recette sous « Recettes ».
- **Liste de courses sans catégories** (commutable) et **effacer l’historique des notifications**.
- **Retrouver un téléphone immédiatement :** le son démarre dès le push, même si Android bloque les services en arrière-plan (réveil ou notification plein écran).
- **Carte :** se charge immédiatement et se déplace avec un doigt. Les **zones de sécurité** ont une recherche d’adresse.
- **Recherche d’images plus fiable :** attend plus longtemps le service d’images (Openverse) et indique qu’il « répond trop lentement » au lieu de « serveur injoignable ». Les boutons d’image du plan des repas (« Rechercher », etc.) restent sur une ligne.
- **Retrouver un téléphone** (parents, *Plus → Retrouver un téléphone* ou « Sonner » sur la carte) : le téléphone choisi sonne et vibre fort, même en silencieux, jusqu’à « Couper le son » (3 minutes max.).
- **Serveur derrière un proxy inverse :** installation avec `FP_BEHIND_PROXY=1` ; le proxy existant gère le HTTPS (guide avec Authelia dans `Anleitung-HTTPS-Authelia.md`).
- **Tuiles colorées :** tuiles pastel assorties à leur icône ; couleur réglable par tuile (ou aucune) dans *Personnaliser les tuiles*.
- **Routines :** rappels récurrents à heure fixe les jours choisis (affaires de piscine le matin, cahier de textes le soir), sur le téléphone de chaque personne choisie.
- **Statut rapide :** en un geste sur l’accueil, « rentre à la maison », « est au travail »… ou un texte libre ; les enfants le voient sous « Où est … ? ». Il expire tout seul.
- **Mode enfant :** comptes à rebours entièrement lisibles (titre sur toute la largeur, durée restante en dessous).
- **Accueil :** message d’accueil sur une seule ligne (« Hallo, Papa! ») en grands caractères.
- **SOS en mode enfant :** un appui court prévient les parents. Un appui d’une seconde (cercle de minuterie autour du bouton) ouvre une fenêtre avec les photos des parents pour un appel direct (refermable) et déclenche sur le téléphone de l’enfant une sirène très forte générée par l’app, même en mode silencieux. L’alarme ne s’arrête qu’avec un nouvel appui court sur SOS ; au-delà de 5 secondes, uniquement avec le code PIN d’alarme à 4 chiffres défini par les parents.
- **Nouvelle icône de l’app :** des notes autocollantes colorées, avec au centre une famille et un cœur.
- **Livre de comptes** (parents uniquement) : recettes et dépenses, graphiques, photo du ticket, virements permanents automatiques, budgets avec alerte, export CSV, captures d’écran bloquées.
- **Cartes & codes :** cartes de fidélité en code-barres ou QR, Wi-Fi avec QR de connexion, codes d’alarme ou de cadenas ; déverrouillage par empreinte ou code PIN, partage par entrée.
- **Vacances & garde :** vacances scolaires et jours fériés du Land, planning de garde avec alerte pour les jours non couverts, affichage dans le calendrier.
- **Voyages :** météo sur place, listes de bagages par personne, budget et documents.
- **Médicaments & rendez-vous :** rappels de prise avec case « pris », alerte aux parents en cas d’oubli ; rendez-vous médicaux, examens « U » et vaccins avec rappels.
- **Galerie familiale :** albums avec photos et vidéos, réactions, commentaires, visibilité par membre, « ajouter à l’album » depuis le chat et le tableau d’affichage.
- **Comptes à rebours :** automatiques et personnalisés, « Noch 12 × schlafen » pour les enfants, nouveau widget.
- **Chiffrement des données sensibles** sur le serveur (codes, finances, santé). Conserver la sauvegarde de la clé `data-key.txt`.
- 73 tests automatiques réussis. L’application n’a pas encore été essayée sur un téléphone.

# Update: Version 0.4.0

Datum: 10. Dezember 2026 · Etappe 5a der Worklist (Module Phase 2)

## Deutsch

### Neu in der App
- **Essensplan** (Menü „Mehr“):
  - Wochenplan mit Frühstück, Mittag und Abend, Wochen vor und zurück, Woche kopieren.
  - Jedes Gericht mit echtem Bild oder großem Symbol (🍝, 🍕 …). Bilder kommen aus dem Rezept, als eigenes Foto, von der Kamera oder über die Bildsuche (frei nutzbare Bilder von Openverse, über den eigenen Server).
  - 👍/👎 pro Person.
  - Reiter **Rezepte**:
    - Suche nach Name oder Zutat, Lieblingsrezepte.
    - Rezept selbst anlegen, oder per Link importieren: Im Browser „Teilen“ → Familyplaner, oder Link einfügen.
    - Zutaten umrechnen auf beliebig viele Personen und **auf die Einkaufsliste** setzen.
    - **Allergie-Warnung** aus den Notfall-Infos.
    - „In den Plan“.
  - **Kochmodus:** Bildschirm bleibt an, große Schritte, Vorlesen, Timer aus „10 Minuten“ im Text mit Signalton.
  - Reiter **Wünsche:** Kinder wünschen sich Gerichte, Eltern planen sie mit einem Tipp ein.
  - Karte „Heute gibt es …“ auf der Startseite, mit Vorlese-Knopf.
- **Stundenplan pro Kind:**
  - Tages- und Wochenansicht, farbige Fächer.
  - A/B-Wochen. Uhrzeiten der Stunden lassen sich ändern.
  - Ausfall und Vertretung für einen bestimmten Tag eintragen.
- **Taschengeld** (nur Eltern buchen):
  - Wöchentlich oder monatlich automatisch gutgeschrieben, mit Mitteilung an das Kind.
  - Gutschrift, Auszahlung und Abzug.
  - Bonus pro Aufgaben-Punkt bei erledigten Aufgaben; er wird wieder abgezogen, wenn der Haken entfernt wird.
  - Sparziele mit Fortschrittsbalken, auch direkt vom Wunschzettel.
  - Kinder sehen nur ihr eigenes Konto.
- **Wunschzettel** für jedes Familienmitglied, mit Link, Foto, Preis und ⭐.
  - „Ich besorge das“ reserviert den Wunsch und „Gekauft“ hakt ihn ab.
  - **Der Beschenkte sieht Reservierungen nie**, auch Eltern nicht auf ihrer eigenen Liste.
- **Geburtstage:**
  - Aus den Profilen der Familie, dazu Verwandte und Freunde mit Datum (Jahr optional), Beziehung und Telefon.
  - Anzeige mit Alter, sortiert nach dem nächsten Termin.
  - Erinnerung 7 Tage vorher und am Tag selbst (nicht an das Geburtstagskind).
  - Geschenkideen, die die Person selbst nicht sieht.
  - „Gratulieren“ öffnet den Chat, „Anrufen“ wählt die Nummer der Person.
- **Fahrdienst:**
  - Einzelne und wöchentliche Fahrten (z. B. „Di 16:00 Fußball“), als Hinfahrt, Abholung oder beides.
  - Knopf „Ich fahre“.
  - Abends um 18 Uhr Hinweis an die Eltern, wenn für morgen noch niemand eingetragen ist.
  - Erinnerung an den Fahrer 30 Minuten vorher.
  - Fahrten erscheinen im Kalender und auf „Heute“. Das Ziel öffnet sich in der Karten-App.
- **Wetter am Urlaubsort:** beliebige Orte hinzufügen, mit 7-Tage-Vorhersage und Kleidungstipp.
- **Homescreen-Widgets:**
  - „Heute“ mit Terminen, Essen und Wetter.
  - „Einkaufsliste“: direkt im Widget abhaken.
  - „Stundenplan“: nach 15 Uhr der nächste Schultag.
  - „Essen heute“ mit Bild.
  - Antippen öffnet die passende Stelle in der App.
- **Kinder-Modus** (für neue Kinder und mit der Vorlage „unter 10“ automatisch an; Eltern schalten ihn unter Mitglieder → Rechte um):
  - Große Bildkacheln: Essen, „Meine Aufgaben“ (großer Haken mit Belohnungs-Animation), „Wer holt mich ab?“, „Wo ist Mama/Papa?“ und der Stundenplan.
  - Alles lässt sich vorlesen.
  - Großer SOS-Knopf, großer Mikrofon-Knopf im Chat.
  - Einstellungen sind gesperrt.
- Aufgaben bekommen ein Bild (🪥, 🛏️, 🐕 …), das automatisch vorgeschlagen wird.
- Korrigiert: Die Handynummer aus 0.3.0 wurde in der App nicht gespeichert, dadurch blieb „Anrufen“ bei SOS ausgegraut. Die App-Datenbank hat dafür jetzt Version 2.

### Neu auf dem Server
- Neue Datensatz-Typen, ohne neue Migration: Rezept, Mahlzeit, Essenswunsch, Stundenplan, Stundenplan-Änderung, Taschengeld-Konto, Buchung, Sparziel, Wunsch, Geschenkidee, Fahrt, Geburtstagsperson und Wetterort.
- Strenge Rechteprüfung pro Typ, zum Beispiel:
  - Bewertungen ändert jede Person nur für sich.
  - Nur Eltern buchen Taschengeld.
  - Reservierungen nur für sich selbst.
  - Kinder tragen beim Fahrdienst nur sich selbst als Fahrer ein oder aus.
- **Rezept-Import:** Der Server liest das Rezept (schema.org/Recipe) und lädt das Bild. Er ist gegen Anfragen ins Heimnetz geschützt: nur http/https, keine internen Adressen, Weiterleitungen werden einzeln geprüft, Größe begrenzt.
- **Bildsuche** über Openverse, ohne dass die Handys eine fremde Seite ansprechen. Übernommen werden nur Bilder, die der Server selbst gefunden hat.
- Hintergrund-Aufgaben jede Minute: Taschengeld auszahlen (doppelt ausgeschlossen), Fahrten aus Wochenvorlagen für 14 Tage anlegen, Fahrdienst-Hinweise und Geburtstags-Erinnerungen.
- Neue Benachrichtigungsarten: Fahrdienst (übernommen, offen, Erinnerung), Geburtstage, Essenswunsch und Taschengeld.
- Geburtsdatum im Profil wird geprüft und einheitlich gespeichert.
- Wetter für beliebige Orte: `GET /api/v1/weather/at`.

### Getestet
- 60 automatische Tests (20 gemeinsam, 40 Server), alle bestanden. Neu getestet:
  - Geheimhaltung von Wunsch-Reservierungen und Geschenkideen.
  - Taschengeld: einmalige Auszahlung, Sichtbarkeit und Aufgaben-Bonus.
  - Wöchentliche Fahrten mit allen drei Hinweisen; Geburtstags-Erinnerung ohne das Geburtstagskind.
  - Bewertungen, Essenswünsche und Stundenplan-Rechte.
  - Rezept-Import (auch ohne strukturierte Daten), Schutz vor internen Adressen, Openverse-Auswertung.
  - Zutaten-Erkennung (½, 1/2, 1 1/2, 2–3) mit Umrechnung, Allergie-Treffer, A/B-Wochen und Geburtstage (29. Februar).
- Debug-APK baut fehlerfrei (ca. 73 MB).
- **Nicht auf einem Handy oder Emulator ausprobiert.** Ungeprüft sind damit alle neuen Bildschirme, die Widgets, der „Teilen“-Import, Vorlesen, Kochmodus-Timer und Kinder-Modus. Auch die Umstellung der App-Datenbank auf Version 2 ist ungeprüft; sie muss beim Update von 0.3.0 vorhandene Daten behalten. Rezept-Import und Bildsuche liefen nur gegen nachgestellte Antworten, nicht gegen echte Webseiten. Docker-Betrieb auf Linux weiterhin ungetestet.

### Noch nicht enthalten
- Etappe 5b (Module Phase 3) folgt als Version 0.5.0.
- Rezeptvorschläge aus fremden Datenbanken gibt es bewusst nicht (Entscheidung: nur Link-Import).

## English

Version 0.4.0 (10 December 2026) adds stage 5a of the worklist (modules, phase 2):
- **Meal plan:**
  - Weekly plan with photos or emoji, ratings and copy-week.
  - Recipes imported by sharing a link from the browser (parsed by the family server via schema.org/Recipe), or created by hand.
  - Free image search through Openverse, proxied by the server.
  - Servings scaling, ingredients to the shopping list, allergy warnings from the emergency info.
  - Cooking mode with screen-on, read-aloud and timers; children's meal wishes.
- **Timetable** per child with A/B weeks, cancellations and substitutes.
- **Allowance:** automatic weekly or monthly credit, manual bookings, a task bonus per point, and savings goals linked to the wish list. Children only see their own account.
- **Wish lists:** reservations are hidden from the recipient.
- **Birthdays:** from member profiles plus relatives, with age, reminders 7 days before and on the day, secret gift ideas, and "congratulate" via chat.
- **Rides:** one-off and weekly rides with an "I'll drive" button, an evening warning when nobody has signed up and a driver reminder. Rides appear in the calendar and on Home.
- Weather for holiday destinations.
- Home screen widgets (Jetpack Glance): Today, shopping list with check-off, timetable, and today's meal.
- **Kid mode:** big picture tiles, read-aloud, task icons with a reward animation, "who picks me up" and "where is mum/dad". It also has a big SOS button and a big mic button in chat, and settings are locked.
- **Fix:** the phone number added in 0.3.0 was not stored in the app database (Room migration to version 2).
- 60 automated tests pass and the debug APK builds. Nothing has been run on a device yet, and recipe import was tested only against simulated pages.

## Français

La version 0.4.0 (10 décembre 2026) ajoute l’étape 5a (modules, phase 2) :
- **Menu de la semaine :**
  - Photos ou emoji pour chaque plat, avis 👍/👎.
  - Recettes importées via « Partager » depuis le navigateur ; recherche d’images libres (Openverse) passant par le serveur.
  - Portions recalculées, ingrédients ajoutés à la liste de courses, alerte allergies.
  - Mode cuisine avec écran allumé, lecture à voix haute et minuteur ; souhaits de plats des enfants.
- **Emploi du temps** par enfant (semaines A/B, cours annulés ou remplacés).
- **Argent de poche** automatique avec bonus pour les tâches et objectifs d’épargne.
- **Listes de souhaits :** les réservations restent invisibles pour la personne concernée.
- **Anniversaires :** rappels à J-7 et le jour même, idées cadeaux secrètes.
- **Trajets :** bouton « Je conduis », alerte la veille si personne n’est inscrit, rappel au conducteur.
- Météo des lieux de vacances.
- Widgets d’écran d’accueil : aujourd’hui, liste de courses, emploi du temps, repas du jour.
- **Mode enfant :** grandes tuiles, lecture à voix haute, grand bouton SOS, réglages verrouillés.
- 60 tests automatiques réussis. L’application n’a pas encore été essayée sur un téléphone.

# Update: Version 0.3.0

Datum: 10. Dezember 2026 · Etappe 4 der Worklist (Push, Standort, Sicherheitszonen, SOS)

## Deutsch

### Neu in der App
- **Push ohne Google (UnifiedPush über ntfy):** Die App meldet sich bei der ntfy-App auf dem Handy an. Der Server schickt nur ein inhaltsloses Wecksignal, danach holt die App die Meldung verschlüsselt vom eigenen Server. **Dafür muss die ntfy-App installiert sein** (F-Droid oder Play Store); ohne sie kommen Meldungen nur beim Abgleich etwa alle 15 Minuten.
- **Benachrichtigungen nach Tabelle 11.2:** Chat (Einzel, Gruppe, Antworten, Reaktionen, Umfragen), geänderte Termine, neue und erledigte Aufgaben, Einkauf, Pinnwand, Sicherheitszonen, Nicht-Ankunft, Akku fast leer, SOS, Beitrittsanfragen.
  - Chat-Meldungen mit Profilbild, gruppiert pro Chat, mit **Antworten direkt aus der Benachrichtigung** und „Als gelesen markieren“.
  - **SOS** auf eigenem Kanal: laut, durchbricht „Nicht stören“, nicht abschaltbar.
  - Antippen öffnet genau den Eintrag und markiert ihn als gelesen. Für eigene Aktionen gibt es keine Meldung.
- **Benachrichtigungs-Einstellungen:** Schalter pro Art (mit „Alle an/aus“ pro Bereich), Ruhezeit, Pausieren (1 Std. / bis morgen), Inhalt auf dem Sperrbildschirm ja/nein, Chats stummschalten (8 Std. / 1 Woche / immer, im Chat oben über ⋮). Eltern können die Einstellungen der Kinder ändern und sperren.
- **Selbsttest:** zeigt, ob Benachrichtigungen erlaubt sind, ob ntfy verbunden ist und ob die Akku-Optimierung aus ist, mit Knopf „Test-Benachrichtigung senden“ und Anleitung für Samsung, Xiaomi, Huawei und OnePlus.
- **Benachrichtigungszentrale:** Glocke auf „Heute“ mit Zähler, Liste der letzten 30 Tage, „Alle gelesen“.
- **Standort teilen:** Hintergrunddienst mit dauerhaftem Hinweis. In Bewegung höchstens alle 5 Minuten, im Stillstand alle 15 Minuten, mit Akkustand. Ohne Netz werden Punkte gepuffert. Funktioniert auch ohne Google-Dienste und startet nach einem Neustart wieder. Vor jeder Berechtigung erklärt ein Hinweis, wofür sie gebraucht wird.
  - Eltern schalten das Teilen der Kinder an oder aus. Jedes Elternteil entscheidet selbst, ob Kinder seinen Standort sehen. Eltern können ihr eigenes Teilen pausieren.
- **Karte (MapLibre mit OpenStreetMap-Daten über OpenFreeMap, ohne API-Schlüssel):** ruhige Farben ähnlich Google Maps, dazu ein dunkles Design.
  - Mitglieder als runde Profilbilder. Antippen zeigt Adresse, „vor X Min.“, Genauigkeit und Akku, mit Verlauf, Chat und Anrufen.
  - Unten eine Leiste mit allen Mitgliedern. Dazu Adresssuche, Adresse per langem Druck und „Mein Standort“.
- **Standortverlauf:** pro Person und Tag als Linie auf der Karte, mit Zeitleiste (Aufenthalte, Zonen-Ereignisse) und Schieberegler zum Abspielen. Gespeichert werden 90 Tage. Kinder sehen nur ihren eigenen Verlauf.
- **Sicherheitszonen (nur Eltern):** Kreis per Tippen auf die Karte, Radius 50–1000 m, pro Kind „Betreten“ und/oder „Verlassen“, Wochentage, Uhrzeitfenster und „Warnung, wenn bis HH:MM nicht angekommen“. Eine Zone lässt sich auch per langem Druck auf die Karte anlegen.
- **Warnungen an die Eltern:** keine Standortmeldung seit 30 Minuten und Akku ≤ 15 %. Jede Warnung kommt nur einmal, bis sich die Lage geändert hat.
- **SOS:** Knopf auf der Karte, 2 Sekunden gedrückt halten. Er sendet die aktuelle Position und den Akkustand an die Eltern. Bei ihnen öffnet sich eine SOS-Ansicht mit Live-Position, „Anrufen“, „Im Chat antworten“ und „In Navigations-App öffnen“.
- **Profil:** Handynummer für „Anrufen“.
- **Offline-Karte:** den Wohnort (ca. 8 × 8 km) auf dem Handy speichern.

### Neu auf dem Server
- Datenbank-Migration `V3__location_notifications.sql`: Standorte, Freigaben, Zonenstatus und -ereignisse, Benachrichtigungen (30 Tage), Einstellungen und Warn-Merker.
- Der Server erstellt alle Benachrichtigungen selbst und beachtet dabei Datenschutz (private Chats, Sichtbarkeit von Terminen für Kinder), Einstellungen, Ruhezeit und Stummschaltungen. Die Weck-Signale (Push und WebSocket) enthalten keinen Inhalt.
- Zonenprüfung mit Toleranz gegen GPS-Springen, Hintergrundprüfung jede Minute (Funkstille, Nicht-Ankunft, Aufräumen).
- Adresssuche und Rückwärtssuche über Nominatim mit höchstens 1 Anfrage pro Sekunde und 7 Tagen Zwischenspeicher. Die Handys fragen nur den eigenen Server.
- Neue optionale Einstellungen in `.env`: `LOCATION_RETENTION_DAYS`, `MAP_STYLE_LIGHT`, `MAP_STYLE_DARK`, `NOMINATIM_URL`.

### Getestet
- 45 automatische Tests (15 gemeinsam, 30 Server), alle bestanden. Neu getestet: Sichtbarkeit von Standorten, eigener Verlauf für Kinder, Zonen-Meldung an Eltern, SOS trotz Pause, private Chats und Stummschaltung, Termin-Sichtbarkeit für Kinder, Funkstille und Nicht-Ankunft (je nur einmal), Akku-Warnung, gesperrte Kinder-Einstellungen, Adress-Auswertung.
- Debug-APK baut fehlerfrei (jetzt ca. 74 MB, weil die Karten-Bibliothek für alle Prozessortypen enthalten ist).
- **Nicht auf einem Handy oder Emulator ausprobiert.** Ungeprüft sind damit Karte, Standortdienst, Hintergrundstart, ntfy-Anmeldung, Benachrichtigungen, SOS und Offline-Karte. UnifiedPush ist ohne Bibliothek direkt nach dem Protokoll umgesetzt und wurde noch nie mit einer echten ntfy-App getestet. Docker-Betrieb auf Linux weiterhin ungetestet.

### Noch nicht enthalten
- Kartenausschnitt in der Release-APK nach Prozessortyp aufteilen (macht die App kleiner).
- GIFs im Chat (Entscheidung offen), Videos, Weiterleiten.

## English

Version 0.3.0 (10 December 2026) adds stage 4 of the worklist:
- Push without Google via UnifiedPush and the ntfy app, which must be installed on the phone. The server sends a content-free wake-up, and the app then fetches the notification from the family server.
- Notifications for chat, events, tasks, shopping, pinboard, zones, not-arrived, low battery, SOS and join requests. Chat notifications support direct reply and mark as read. SOS bypasses Do Not Disturb.
- Per-member notification settings: per-type switches, quiet hours, pause, lock-screen preview and per-chat mute. Parents can lock their children's settings. Includes a self-test screen with manufacturer battery tips, and a notification center with a 30-day history.
- Background location sharing as a foreground service (5 min moving / 15 min still), with an offline queue, restart after boot and an explanation before each permission. Parents control their children's sharing, and each parent decides whether children see them.
- Map with MapLibre and OpenFreeMap (no API key), recolored in a Google-like style plus a dark mode. It shows avatar markers, address search, a 90-day history with timeline and playback, and safety zones with day and time windows and not-arrived warnings. The SOS button is hold-to-send; parents get an SOS screen with call and chat actions. Also an offline map of the home area.
- 45 automated tests pass and the debug APK builds. Nothing has been run on a device yet; the hand-written UnifiedPush integration is untested against a real ntfy app.

## Français

La version 0.3.0 (10 décembre 2026) ajoute l’étape 4 :
- Notifications push sans Google via UnifiedPush. L’application ntfy doit être installée sur le téléphone. Le serveur envoie seulement un signal de réveil, sans contenu.
- Notifications pour le chat, les rendez-vous, les tâches, les courses, le tableau, les zones, les retards d’arrivée, la batterie faible, le SOS et les demandes d’adhésion. Réponse directe depuis la notification. Le SOS passe outre le mode « Ne pas déranger ».
- Réglages par membre : choix par type, heures calmes, pause, aperçu sur l’écran verrouillé, chats en sourdine. Les parents peuvent verrouiller les réglages des enfants. Écran d’autotest et centre de notifications (30 jours).
- Partage de position en arrière-plan (toutes les 5 min en mouvement, 15 min à l’arrêt), avec carte MapLibre/OpenFreeMap, historique de 90 jours, zones de sécurité avec horaires, bouton SOS et carte hors ligne du domicile.
- 45 tests automatiques réussis, APK de débogage compilé. Pas encore testé sur un appareil.

---

# Update: Version 0.2.0

Datum: 10. Dezember 2026 · Etappe 3 der Worklist (Module der Phase 1)

## Deutsch

### Neu in der App
- **Chat wie WhatsApp:** Familien-Chat, Einzelchats und Gruppen (z. B. „Nur Eltern“). Private Chats sieht nur, wer dabei ist, auch Eltern nicht. Ungelesen-Zähler auf dem Chat-Reiter, Datumstrenner, Häkchen (gesendet / teilweise gelesen / von allen gelesen), „Info: gelesen von“.
  - Sprachnachrichten: Mikrofon gedrückt halten, nach links wischen bricht ab. Wiedergabe mit 1× / 1,5× / 2×.
  - Fotos mit Bildunterschrift, PDF-Dokumente, Emoji-Auswahl, Umfragen (eine oder mehrere Antworten, mit Profilbildern der Abstimmenden).
  - Antworten (auch durch Wischen nach rechts), Reaktionen, Kopieren, Bearbeiten (15 Minuten), „Für alle löschen“.
  - Lange drücken auf eine Nachricht: **Zum Kalender hinzufügen** (erkennt z. B. „Freitag 15 Uhr“, „morgen um 9:30“, „am 24.12.“), **Als Aufgabe**, **Auf die Einkaufsliste** (trennt bei Komma/„und“), **An die Pinnwand**.
- **Profilbilder:** Foto aus der Galerie oder Kamera, Editor mit Zoomen, Verschieben und Drehen, runde Vorschau. Eltern können Bilder für Kinder setzen. Überall rund mit Ring in der Mitgliedsfarbe.
- **Heute:** Wetter mit Kleidungstipp und 6-Tage-Vorschau, angeheftete Pinnwand-Einträge.
- **Kalender:** Wiederholungen (täglich, wöchentlich, alle 2 Wochen, monatlich, jährlich, optional mit Ende), Erinnerungen (zur Startzeit bis 1 Tag vorher).
- **Kalender-Import:** Samsung Kalender und alle anderen Kalender auf dem Handy. Pro Kalender wählbar, was Kinder sehen. Einmalig oder laufend; keine Doppelten; einzeln geänderte Sichtbarkeit bleibt erhalten.
- **Aufgaben:** Fälligkeitsdatum, Wiederholung und Reihum-Verteilung. Beim Abhaken legt der Server die nächste Aufgabe für die nächste Person an.
- **Einkaufsliste:** automatische Kategorien (Obst & Gemüse, Milch & Käse, …), lange drücken zum Ändern.
- **Pinnwand:** Text und Foto, Anheften, Reaktionen, automatisches Entfernen nach 1 Tag / 1 Woche / 1 Monat.
- **Notfall-Infos:** pro Person Blutgruppe, Allergien, Medikamente, Erkrankungen, Krankenkasse, Ärzte und Kontakte (antippen = anrufen), Notruf 112. Offline verfügbar; Eltern bearbeiten alle, Kinder mit Schreibrecht nur sich selbst.
- **Familie & Wohnort:** Ortssuche für das Wetter, Familienname, Bestätigung neuer Mitglieder.
- **Benachrichtigungen:** neue Chat-Nachrichten, neue Aufgaben für mich und Termin-Erinnerungen. Antippen öffnet direkt Chat, Termin oder Aufgabe.

### Neu auf dem Server
- Medien-Upload bis 25 MB (Fotos, Sprachnachrichten, PDF). Fotos werden neu kodiert (Standortdaten/EXIF entfernt), dazu ein Vorschaubild. Abruf nur innerhalb der eigenen Familie.
- Wetter über Open-Meteo (ohne API-Schlüssel) mit 30-Minuten-Zwischenspeicher. Die Handys fragen nur den eigenen Server, nie direkt den Wetterdienst.
- Regeln pro Datentyp: Mitgliedschaft in Chats, Reaktionen und Stimmen nur für sich selbst, Bearbeitungsfrist, Lesebestätigungen, Pinnwand, Notfall-Infos, wiederkehrende Aufgaben mit Rotation.

### Getestet
- 32 automatische Tests (12 gemeinsam, 20 Server), alle bestanden. Neu sind u. a. Datums-Erkennung, Wiederholungen über die Zeitumstellung, Einkaufskategorien, Medien, Wetter, private Chats, Bearbeitungsfrist und Rotation.
- Debug-APK baut fehlerfrei.
- **Noch nicht auf einem Handy oder Emulator ausprobiert**, also auch nicht Kamera, Mikrofon, Kalender-Import und Benachrichtigungen. Docker-Betrieb noch nicht auf Linux getestet.

### Noch nicht enthalten
- GIFs im Chat (Entscheidung offen), Videos, Weiterleiten.
- Push-Empfang über UnifiedPush; bis dahin kommen Benachrichtigungen nur, wenn die App im Hintergrund abgleicht (etwa alle 15 Minuten).
- Karte, Standort, Sicherheitszonen und SOS (Etappe 4).

## English

Version 0.2.0 (10 December 2026) adds stage 3 of the worklist:
- WhatsApp-style chat (family, direct and group chats) with voice messages, photos, PDFs, emojis, polls, replies, reactions, editing, delete for everyone, and read receipts. Long-press a message to turn it into an event (German date detection), a task, shopping items or a pinboard post.
- Profile pictures with a zoom, pan and rotate editor. Parents can set pictures for their children.
- Home: weather with a clothing tip and forecast. Calendar: recurrence, reminders, and import from Samsung and other device calendars with per-calendar visibility for children.
- Tasks: due date, recurrence and rotation. Shopping categories, pinboard and emergency info.
- Server: media upload with EXIF stripping, weather proxy (Open-Meteo), per-type authorization rules.
- 32 automated tests pass and the debug APK builds. Not yet run on a device; Docker not yet run on Linux.

## Français

La version 0.2.0 (10 décembre 2026) ajoute l’étape 3 :
- Chat façon WhatsApp (famille, discussions privées, groupes) : messages vocaux, photos, PDF, emojis, sondages, réponses, réactions, modification, suppression pour tous et accusés de lecture. Un appui long transforme un message en rendez-vous, tâche, article de courses ou note sur le tableau.
- Photos de profil avec éditeur (zoom, déplacement, rotation). Les parents peuvent les définir pour les enfants.
- Accueil avec météo et conseil vestimentaire. Agenda avec répétitions, rappels et import du calendrier Samsung et des autres calendriers du téléphone.
- Tâches avec échéance, répétition et rotation ; catégories de courses, tableau d’affichage, infos d’urgence.
- 32 tests automatiques réussis, APK de débogage compilé. Pas encore testé sur un appareil.

---

# Update: Version 0.1.0

Datum: 10. Dezember 2026 · Erste Version (Etappen 0–2 der Worklist, Teile von Etappe 3)

## Deutsch

### Server (Linux, Docker)
- Ktor-Server mit PostgreSQL (Docker) bzw. H2 (Entwicklung), Datenbank-Migrationen mit Flyway.
- **Einrichtung:** Beim ersten Start wird ein einmaliger Einrichtungs-Code ins Log geschrieben (und von `install.sh` angezeigt). Damit legt das erste Elternteil die Familie an.
- **Anmeldung:** Zugriffstoken (15 Min.) + Erneuerungs-Token pro Gerät mit Rotation. Passwörter mit Argon2id. Entfernte Mitglieder und abgemeldete Geräte verlieren sofort den Zugriff.
- **Einladungen:** 8-stellige ID ohne verwechselbare Zeichen (`XXXX-XXXX`) + QR-Inhalt `familyplaner://join?...`. Einmalig, mit Ablaufzeit (15 Min. bis 7 Tage), nur als Hash gespeichert, 5 Versuche pro Minute. Bestätigung durch ein Elternteil (Standard: an).
- **Rechte:** Matrix pro Modul (Aus/Lesen/Schreiben) mit Vorlagen „unter 10“, „ab 10“, „Teenager“. Haushaltsbuch nur für Eltern. Alle Prüfungen auf dem Server.
- **Abgleich:** `/sync/push` und `/sync/pull` mit fortlaufender Nummer. Für Kinder wird gefiltert: Module ohne Recht werden nicht gesendet, Termine je nach Sichtbarkeit vollständig, als „Termin von …“ (ohne Ort und Notiz) oder gar nicht. Kinder können fremde Termine nicht ändern und keine Sichtbarkeit setzen; mit Leserecht dürfen sie nur eigene Aufgaben abhaken.
- **Echtzeit:** WebSocket-Hinweis an verbundene Geräte; Push-Weckruf über UnifiedPush/ntfy an die übrigen (ohne Inhalt).
- **Betrieb:** `docker-compose.yml` (PostgreSQL, Server, ntfy, Caddy mit automatischem HTTPS), `install.sh`, `backup.sh`, Verwaltungsbefehl `familyplaner-admin`.

### App (Android)
- Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, Ktor-Client. Farben und Aufbau laut App-Entwürfen.
- **Start:** „Mit Einladung beitreten“ (QR-Code scannen oder ID eingeben, Name und Farbe), „Neue Familie einrichten“, „Als Elternteil anmelden“, Warteseite bis zur Bestätigung. Einladungslinks öffnen die App direkt.
- **Untere Navigation:** Heute, Kalender, Aufgaben, Karte, Chat + Mehr. Module ohne Recht werden ausgeblendet.
- **Heute:** Begrüßung, Familienmitglieder, Termine des Tages, offene Aufgaben, Einkaufsliste, Hinweis auf Beitrittsanfragen.
- **Kalender:** Tagesleiste, Tagesliste, „Demnächst“, Termin anlegen und bearbeiten (Datum/Uhrzeit, ganztägig, Ort, Notiz, Teilnehmer). Eltern wählen, was Kinder sehen (Alles / Nur „Termin“ / Nichts), auch abweichend pro Kind.
- **Aufgaben:** Meine/Alle, Zuweisung, Punkte, Abhaken, Punkte-Übersicht der Kinder.
- **Einkaufsliste:** Hinzufügen, Abhaken, Erledigte löschen.
- **Mehr:** Profil (Name, Farbe), Mitglieder, Einladen (ID, QR-Code, Countdown, Teilen, Widerrufen), Beitrittsanfragen, Rechte pro Kind, Geräte, Abmelden.
- **Offline:** Änderungen werden sofort lokal gespeichert und später übertragen. Anmeldedaten verschlüsselt im Android-Keystore.
- Benachrichtigungs-Links `familyplaner://open/event/<id>` öffnen den Termin.

### Getestet
- 15 automatische Tests (Server-Abläufe, Einladungs-ID, Rechte-Vorlagen), alle bestanden.
- Server lokal gestartet: Einrichtungs-Code, Einrichtung und Statusabfrage funktionieren.
- Debug-APK baut fehlerfrei. **Noch nicht auf einem Handy oder Emulator getestet** (kein Gerät angeschlossen).
- Docker-Image und `install.sh` noch nicht auf einem Linux-Server ausprobiert.

### Noch nicht enthalten (nächste Etappen)
- Push-Empfang in der App (UnifiedPush-Anbindung), Benachrichtigungseinstellungen und Benachrichtigungszentrale.
- Karte mit Standort, Verlauf und Sicherheitszonen; SOS.
- Chat, Profilfotos und Medien-Upload; Wetter; Essensplan und alle weiteren Module.
- Samsung-Kalender-Import, Englisch als zweite Sprache, verschlüsselte lokale Datenbank (SQLCipher), Update-Prüfung in der App, Release-Signatur.

## English

First version 0.1.0 (worklist stages 0–2, parts of stage 3).
- **Server:** Ktor + PostgreSQL in Docker (H2 for development). One-time setup code, device tokens with rotation, Argon2id passwords. Single-use invite IDs (`XXXX-XXXX` + QR) with expiry, stored only as a hash, rate-limited, with parent approval. Server-enforced permission matrix with templates. Delta sync (`/sync/push`, `/sync/pull`) that filters data for children: modules without permission are not sent, events are sent in full, as "Appointment of …" without details, or not at all. WebSocket hints and content-free UnifiedPush/ntfy wake-ups. Docker Compose with Caddy (automatic HTTPS), install and backup scripts, admin CLI.
- **App:** Kotlin, Compose, Material 3, Hilt, Room, WorkManager. Onboarding (join via QR/ID, set up family, parent login, waiting for approval), bottom navigation as in the mockups, Today, Calendar with per-child visibility, Tasks with points, Shopping list, profile, members, invites with QR and countdown, join requests, per-child permissions, devices. Offline-first with encrypted credentials.
- **Tested:** 15 automated tests pass; server started locally; debug APK builds. Not yet tested on a phone/emulator or on a Linux server.
- **Not yet included:** push reception in the app, map/location/safety zones, chat, profile photos and media, weather, meal plan and further modules, Samsung calendar import, English UI, SQLCipher, in-app update check.

## Français

Première version 0.1.0 (étapes 0 à 2 de la liste de travail, une partie de l'étape 3).
- **Serveur :** Ktor + PostgreSQL dans Docker (H2 pour le développement). Code d'installation à usage unique, jetons par appareil avec rotation, mots de passe Argon2id. Identifiants d'invitation à usage unique (`XXXX-XXXX` + QR) avec expiration, stockés uniquement sous forme de hachage, tentatives limitées, avec validation par un parent. Matrice de droits contrôlée par le serveur, avec modèles. Synchronisation différentielle (`/sync/push`, `/sync/pull`) qui filtre les données pour les enfants : les modules sans droit ne sont pas envoyés, les rendez-vous sont envoyés en entier, sous la forme « Rendez-vous de … » sans détails, ou pas du tout. Notifications WebSocket et réveils UnifiedPush/ntfy sans contenu. Docker Compose avec Caddy (HTTPS automatique), scripts d'installation et de sauvegarde, outil d'administration.
- **Application :** Kotlin, Compose, Material 3, Hilt, Room, WorkManager. Accueil (rejoindre par QR/identifiant, créer la famille, connexion parent, attente de validation), navigation du bas conforme aux maquettes, Aujourd'hui, Agenda avec visibilité par enfant, Tâches avec points, Liste de courses, profil, membres, invitations avec QR et compte à rebours, demandes d'adhésion, droits par enfant, appareils. Fonctionne hors ligne, identifiants chiffrés.
- **Testé :** 15 tests automatiques réussis ; serveur démarré en local ; l'APK de débogage se construit. Pas encore testé sur un téléphone/émulateur ni sur un serveur Linux.
- **Pas encore inclus :** réception des notifications push dans l'application, carte/position/zones de sécurité, chat, photos de profil et médias, météo, menu des repas et autres modules, import de l'agenda Samsung, interface en anglais, SQLCipher, vérification des mises à jour dans l'application.
