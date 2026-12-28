package de.reuschlerit.familyplaner.shared

// 0.26.0: Fragen für Schätz-Duell und Entweder – Oder. Neue Einträge immer hinten anhängen, damit die Nummern gleich bleiben.

/** Schätzfragen: Stufe | Frage | Wert | Einheit | kurze Erklärung. */
object EstimateBank {
    private val TEXT = """
1|Wie viele Zähne hat ein Erwachsener mit allen Weisheitszähnen?|32|Zähne|
1|Wie viele Tasten hat ein Klavier?|88|Tasten|52 weiße und 36 schwarze.
1|Wie viele Felder hat ein Schachbrett?|64|Felder|8 mal 8 Felder.
1|Wie viele Tage sind zehn Wochen?|70|Tage|
1|Wie viele Karten hat ein Skatspiel?|32|Karten|
1|Wie viele Figuren stehen am Anfang auf einem Schachbrett?|32|Figuren|16 weiße und 16 schwarze.
1|Wie viele Augen hat ein Würfel auf allen Seiten zusammen?|21|Augen|1 + 2 + 3 + 4 + 5 + 6.
1|Wie viele Minuten hat ein Tag?|1440|Minuten|24 mal 60.
1|Wie viele Sekunden hat eine Stunde?|3600|Sekunden|60 mal 60.
1|Wie viele Bundesländer hat Deutschland?|16|Bundesländer|
1|Wie viele Nachbarländer hat Deutschland?|9|Länder|
1|Wie viele Tage brütet eine Henne, bis das Küken schlüpft?|21|Tage|
1|Wie viele Halswirbel hat eine Giraffe?|7|Halswirbel|Genauso viele wie ein Mensch.
1|Wie viele Herzen hat ein Krake?|3|Herzen|
1|Wie viele Knochen hat ein erwachsener Mensch?|206|Knochen|
1|Wie viele Zähne hat ein ausgewachsener Hund?|42|Zähne|
1|Wie viele Zähne hat eine ausgewachsene Katze?|30|Zähne|
1|Wie viele Monate dauert es ungefähr, bis ein Elefantenbaby geboren wird?|22|Monate|
1|Wie hoch hängt ein Basketballkorb?|305|Zentimeter|
1|Wie viele Meter sind es beim Elfmeter bis zum Tor?|11|Meter|
1|Wie lang ist ein Blatt Papier im Format A4?|297|Millimeter|
1|Wie groß wird ein Kaiserpinguin ungefähr?|120|Zentimeter|
1|Wie schnell rennt ein Gepard höchstens ungefähr?|110|Kilometer pro Stunde|
1|Wie viele Saiten hat eine normale Gitarre?|6|Saiten|
1|Wie viele Stunden hat eine Woche?|168|Stunden|7 mal 24.
1|Wie viele Tage hat ein Schaltjahr?|366|Tage|
1|Wie viele Steine hat ein Dominospiel bis zur Doppel-Sechs?|28|Steine|
1|Wie viele Bundesstaaten haben die USA?|50|Staaten|
1|Wie viele Gramm wiegt ein Liter Wasser?|1000|Gramm|
1|Wie viele Gramm wiegt ein Straußenei ungefähr?|1500|Gramm|So viel wie etwa 25 Hühnereier.
1|Wie lang kann ein Blauwal höchstens ungefähr werden?|33|Meter|
1|Wie hoch wird eine Giraffe ungefähr?|550|Zentimeter|
2|Wie hoch ist der Eiffelturm mit Antenne?|330|Meter|
2|Wie hoch ist der Kölner Dom?|157|Meter|
2|Wie viele Stufen führen zur Aussicht im Südturm des Kölner Doms?|533|Stufen|
2|Wie hoch ist die Zugspitze?|2962|Meter|
2|Wie hoch ist der Mount Everest?|8849|Meter|
2|Wie hoch ist der Kilimandscharo?|5895|Meter|
2|Wie hoch ist der Berliner Fernsehturm?|368|Meter|
2|Wie hoch ist das Brandenburger Tor?|26|Meter|
2|Wie hoch ist die Freiheitsstatue in New York mit Sockel?|93|Meter|
2|Wie hoch ist der Burj Khalifa in Dubai?|828|Meter|
2|Wie lang ist der Rhein?|1233|Kilometer|
2|Wie lang ist die Elbe?|1094|Kilometer|
2|Wie lang ist die Donau ungefähr?|2850|Kilometer|
2|Wie tief ist der Bodensee an der tiefsten Stelle?|251|Meter|
2|Wie viele Länder gehören zu den Vereinten Nationen?|193|Länder|
2|Wie viele Länder gibt es in Afrika?|54|Länder|
2|Wie viele Länder gehören zur Europäischen Union?|27|Länder|Stand 2026.
2|Wie viele Kantone hat die Schweiz?|26|Kantone|
2|Wie viele chemische Elemente stehen im Periodensystem?|118|Elemente|
2|Wie viele Saiten hat eine große Konzertharfe?|47|Saiten|
2|Wie breit ist ein Fußballtor?|732|Zentimeter|
2|Wie viele Meter lang ist ein Marathon?|42195|Meter|
2|Wie viele Punkte kann man mit drei Darts höchstens werfen?|180|Punkte|Dreimal die dreifache 20.
2|Wie viele Sekunden hat ein Tag?|86400|Sekunden|
2|Wie viele Stunden hat ein normales Jahr?|8760|Stunden|365 mal 24.
2|Wie viele Minuten hat eine Woche?|10080|Minuten|
2|Was kommt heraus, wenn man alle Zahlen von 1 bis 100 zusammenzählt?|5050||
2|Wie weit kommt der Schall in der Luft in einer Sekunde ungefähr?|343|Meter|
2|Wie lang war die Titanic?|269|Meter|
2|In welchem Jahr betrat zum ersten Mal ein Mensch den Mond?|1969||
2|In welchem Jahr fiel die Berliner Mauer?|1989||
2|In welchem Jahr sank die Titanic?|1912||
2|In welchem Jahr wurde der Eiffelturm fertig?|1889||
2|In welchem Jahr kam Kolumbus nach Amerika?|1492||
2|In welchem Jahr fand die erste Fußball-Weltmeisterschaft statt?|1930||In Uruguay.
2|In welchem Jahr kam das erste iPhone heraus?|2007||
2|In welchem Jahr startete YouTube?|2005||
2|In welchem Jahr lief die erste „Sendung mit der Maus“?|1971||
2|In welchem Jahr gelang den Brüdern Wright der erste Motorflug?|1903||
2|In welchem Jahr kamen die Euro-Münzen und -Scheine?|2002||
2|In welchem Jahr erschien „Pippi Langstrumpf“ zum ersten Mal?|1945||
2|Wie groß ist eine 1-Euro-Münze im Durchmesser?|23.25|Millimeter|
2|Wie viele Schritte braucht man für einen Marathon, wenn jeder Schritt 75 Zentimeter lang ist?|56260|Schritte|42.195 Meter geteilt durch 0,75.
2|Wie viele Blatt Papier ergeben einen Stapel von einem Meter, wenn jedes Blatt 0,1 Millimeter dick ist?|10000|Blatt|
3|Wie viele Schritte sind es bis zum Mond, wenn jeder Schritt 75 Zentimeter lang ist?|512533333|Schritte|Der Mond ist im Schnitt 384.400 Kilometer entfernt.
3|Wie weit ist der Mond im Durchschnitt entfernt?|384400|Kilometer|
3|Wie weit ist die Sonne im Durchschnitt entfernt?|149600000|Kilometer|
3|Wie lang ist der Äquator?|40075|Kilometer|
3|Wie groß ist der Durchmesser der Erde?|12742|Kilometer|
3|Wie groß ist der Durchmesser des Mondes?|3474|Kilometer|
3|Wie weit kommt das Licht in einer Sekunde?|299792|Kilometer|
3|Wie viele Sekunden braucht das Licht von der Sonne zur Erde ungefähr?|499|Sekunden|Gut acht Minuten.
3|Wie viele Tage müsste man ohne Pause mit 5 Kilometern pro Stunde bis zum Mond laufen?|3203|Tage|Fast neun Jahre.
3|Wie viele Jahre bräuchte ein Auto mit 100 Kilometern pro Stunde ohne Pause bis zur Sonne?|171|Jahre|
3|Wie viele Schritte sind es einmal um den Äquator, wenn jeder Schritt 75 Zentimeter lang ist?|53433333|Schritte|
3|Wie viele Sekunden hat ein normales Jahr?|31536000|Sekunden|
3|Wie oft schlägt ein Herz an einem Tag bei 70 Schlägen pro Minute?|100800|Schläge|
3|Wie viele 1-Euro-Münzen ergeben nebeneinander einen Kilometer?|43011|Münzen|Jede ist 23,25 Millimeter breit.
3|Wie viele Badewannen mit 150 Litern füllen ein Olympia-Schwimmbecken (50 × 25 × 2 Meter)?|16667|Badewannen|
3|Wie viele Quadratmeter hat ein Fußballfeld mit 105 mal 68 Metern?|7140|Quadratmeter|
3|Wie lang ist die Chinesische Mauer mit allen Abschnitten laut offizieller Vermessung?|21196|Kilometer|
3|Wie lang ist die Golden Gate Bridge?|2737|Meter|
3|Wie lang ist der Nil ungefähr?|6650|Kilometer|
3|Wie tief ist die tiefste Stelle im Meer ungefähr?|11000|Meter|Im Marianengraben.
3|Vor wie vielen Millionen Jahren starben die großen Dinosaurier aus?|66|Millionen Jahre|
3|Wie heiß ist die Oberfläche der Sonne ungefähr?|5500|Grad Celsius|
3|Wie groß ist die Fläche von Berlin?|891|Quadratkilometer|
3|Wie groß ist die Fläche des Bodensees?|536|Quadratkilometer|
3|Wie hoch war die Cheops-Pyramide ursprünglich ungefähr?|147|Meter|
3|In welchem Jahr begann der Bau des Kölner Doms?|1248||
3|In welchem Jahr wurde der Kölner Dom fertig?|1880||Nach über 600 Jahren.
3|In welchem Jahr meldete Carl Benz sein Auto zum Patent an?|1886||
3|In welchem Jahr erschien der erste Band von Grimms Märchen?|1812||
3|In welchem Jahr fanden die ersten Olympischen Spiele der Neuzeit statt?|1896||In Athen.
3|In welchem Jahr wurde Alexander Graham Bell das Patent fürs Telefon erteilt?|1876||
3|In welchem Jahr ging Wikipedia online?|2001||
3|In welchem Jahr erschien der erste „Harry Potter“ auf Englisch?|1997||
3|In welchem Jahr wurde der Klemmbaustein mit Noppen und Röhren zum Patent angemeldet?|1958||
3|Wie schwer ist eine 1-Euro-Münze?|7.5|Gramm|
3|Wie viele Tropfen zu 0,05 Millilitern passen in eine Badewanne mit 150 Litern?|3000000|Tropfen|
3|Wie viele Mahlzeiten isst man in 80 Jahren bei drei Mahlzeiten am Tag (ohne Schalttage)?|87600|Mahlzeiten|
3|Wie viele Stunden schläft man in 80 Jahren bei acht Stunden pro Nacht (ohne Schalttage)?|233600|Stunden|Fast 27 Jahre am Stück.
""".trim()

    private val all: List<Pair<Int, PartyQuestion>> = TEXT.lines().mapIndexed { i, l -> l.trim().split('|').let { p -> p[0].toInt() to PartyQuestion(i + 1, p[1], value = p[2].toDouble(), unit = p[3], info = p[4]) } }
    fun of(level: GameLevel) = all.filter { (l, _) -> when (level) { GameLevel.EASY -> l == 1; GameLevel.MEDIUM -> l <= 2; GameLevel.HARD -> l >= 2 } }.map { it.second }
}

/** Entscheidungsfragen: Stufe 1 für alle, 2 Alltag und Familie, 3 zum Nachdenken. */
object EitherBank {
    private val L1 = "Hund/Katze, Pizza/Pasta, Sommer/Winter, Meer/Berge, Schokolade/Gummibärchen, Kino/Schwimmbad, Fahrrad/Roller, Tag/Nacht, Süß/Salzig, Apfel/Banane, Malen/Basteln, Fußball/Tanzen, " +
        "Pommes/Kartoffelbrei, Ketchup/Mayo, Zelt/Hotel, Einhorn/Drache, Fliegen können/Unsichtbar sein, Superkraft/Zauberstab, Schaukel/Rutsche, Erdbeereis/Schokoeis, Waffel/Pfannkuchen, Pferd/Delfin, " +
        "Rakete/U-Boot, Dinosaurier/Roboter, Buch vorlesen/Hörspiel, Schneemann/Sandburg, Regenbogen/Sternschnuppe, Zoo/Freizeitpark, Weihnachten/Geburtstag, Saft/Kakao, Rot/Blau, Barfuß/Dicke Socken, " +
        "Verstecken/Fangen, Gitarre/Schlagzeug, Achterbahn/Karussell, Pirat/Ritter, Löwe/Pinguin, Kuchen/Torte, Puzzle/Bausteine, Baumhaus/Höhle, Popcorn/Chips, Gurke/Paprika, Marmelade/Nussmus, " +
        "Pool/See, Schlitten/Schlittschuhe, Traktor/Feuerwehrauto, Kissenschlacht/Kitzelschlacht, Frühling/Herbst, Hase/Igel, Kaugummi/Lutscher"
    private val L2 = "Früh aufstehen/Lange schlafen, Kochen/Abwaschen, Serie/Film, Anrufen/Schreiben, Auto/Bahn, Stadt/Dorf, Frühstück/Abendessen, Kaffee/Tee, Balkon/Garten, Planen/Drauflos, Musik laut/Musik leise, " +
        "Staubsaugen/Fenster putzen, Wandern/Strandliege, Museum/Konzert, Buch/Hörbuch, Döner/Burger, Käse/Wurst, Socken im Bett/Nie im Leben, Sofa/Spaziergang, Brettspiel/Videospiel, Grillen/Restaurant, " +
        "Überraschung/Lieber vorher wissen, Kleine Runde/Große Party, Turnschuhe/Hausschuhe, Selfie/Landschaftsfoto, Krimi/Komödie, Regenschirm/Kapuze, Einkaufsliste/Aus dem Kopf, Fenster auf/Fenster zu, " +
        "Dusche/Badewanne, Rätsel lösen/Quizshow schauen, Selbst fahren/Mitfahren, Sushi/Schnitzel, Müll rausbringen/Wäsche aufhängen, Karaoke singen/Pantomime spielen, Flohmarkt/Einkaufszentrum, Eis im Winter/Suppe im Sommer, " +
        "Karte lesen/Navi fragen, Sonnenaufgang/Sonnenuntergang, Weißbrot/Vollkornbrot, Ordnung/Kreatives Chaos, Vorne sitzen/Hinten sitzen, Spülmaschine einräumen/Spülmaschine ausräumen, Nachtisch zuerst/Nachtisch zuletzt, " +
        "Popmusik/Rockmusik, Camping/Ferienwohnung, Horoskop lesen/Wetterbericht lesen, Pünktlich/Fünf Minuten später, Zimmer streichen/Möbel aufbauen, Bus/Fahrrad"
    private val L3 = "In die Vergangenheit reisen/In die Zukunft reisen, Ein Jahr ohne Handy/Ein Jahr ohne Süßes, Alle Sprachen sprechen/Mit Tieren sprechen, Berühmt sein/Unerkannt bleiben, Immer die Wahrheit sagen/Immer schweigen, " +
        "Gedanken lesen/Zukunft sehen, Nie wieder frieren/Nie wieder schwitzen, Ein Haus am See/Eine Wohnung in Paris, Zum Mond fliegen/Zur Tiefsee tauchen, Mehr Zeit/Mehr Geld, Verzeihen/Vergessen, Kopf/Bauchgefühl, " +
        "Abenteuer/Sicherheit, Anführen/Im Hintergrund wirken, Immer Sommer/Immer Winter, Nur noch Frühstück essen/Nie wieder frühstücken, Fotografisches Gedächtnis/Alles vergessen können, Zehn Freunde/Ein bester Freund, " +
        "Reden/Zuhören, Risiko/Abwarten, Eine Insel für mich allein/Ein Schloss voller Leute, Immer lachen müssen/Immer flüstern müssen, Fallschirmspringen/Höhlentauchen, Vieles ein bisschen können/Eine Sache perfekt können, " +
        "Ein Jahr Weltreise/Ein neues Zuhause, Noch einmal Kind sein/Schon alt und weise sein, Streit sofort klären/Erst eine Nacht schlafen, Selbst gemachtes Geschenk/Gekauftes Geschenk, Nie mehr warten/Nie mehr aufräumen, " +
        "Ein Buch schreiben/Einen Film drehen, Bühne/Hinter den Kulissen, Lieber recht haben/Lieber Frieden haben, Teleportieren/Zeit anhalten, Ein Tag als Tier/Ein Tag als Baby, Ohne Musik/Ohne Filme"

    private fun parse(level: Int, s: String) = s.split(", ").map { it.trim() }.filter { "/" in it }.map { level to it.split("/") }
    private val all = (parse(1, L1) + parse(2, L2) + parse(3, L3))
        .mapIndexed { i, (l, p) -> l to PartyQuestion(i + 1, a = p[0], b = p[1]) }
    fun of(level: GameLevel) = all.filter { (l, _) -> when (level) { GameLevel.EASY -> l == 1; GameLevel.MEDIUM -> l <= 2; GameLevel.HARD -> l >= 2 } }.map { it.second }
}
