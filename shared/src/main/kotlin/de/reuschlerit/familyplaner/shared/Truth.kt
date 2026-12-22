package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlin.random.Random

// ============================================================================
// 0.17.0: Wahrheit oder Pflicht – reihum wählt man „Wahrheit“ (Frage ehrlich beantworten) oder „Pflicht“
// (kleine Aufgabe erfüllen). Geschafft: Wahrheit +1, Pflicht +2 Punkte; Passen: 0. Familienfreundliche Karten,
// Leicht = für Kinder, Mittel = gemischt, Schwer = auch kniffligere Karten.
// ============================================================================

@Serializable
data class TruthState(
    /** Bereits gezogene Karten (Index in [TruthBank.cards]). */
    val used: List<Int> = emptyList(),
    /** Letzte Züge zum Nachlesen (neueste zuerst). */
    val history: List<String> = emptyList(),
)

data class TruthCard(val dare: Boolean, val level: Int, val text: String)

object TruthOrDare {
    fun points(dare: Boolean) = if (dare) 2 else 1

    private fun levels(level: GameLevel) = when (level) { GameLevel.EASY -> setOf(1); GameLevel.MEDIUM -> setOf(1, 2); GameLevel.HARD -> setOf(1, 2, 3) }

    /** Nächste Karte (Wahrheit oder Pflicht), möglichst noch nicht gezogen. */
    fun draw(st: TruthState, level: GameLevel, dare: Boolean, seed: Int): Int {
        val pool = TruthBank.cards.indices.filter { TruthBank.cards[it].dare == dare && TruthBank.cards[it].level in levels(level) }
        val fresh = pool.filter { it !in st.used }
        return (fresh.ifEmpty { pool }).random(Random(seed))
    }

    /** Zug abschließen: Karte [card] geschafft oder gepasst. */
    fun finish(g: GameData, member: String, card: Int, ok: Boolean, memberName: String): GameData? {
        val st = g.truth ?: TruthState()
        val c = TruthBank.cards.getOrNull(card) ?: return null
        if (g.finished || g.current != member) return null
        val pts = if (ok) points(c.dare) else 0
        val line = "$memberName · ${if (c.dare) "Pflicht" else "Wahrheit"}: ${c.text} ${if (ok) "✓ (+$pts)" else "– gepasst"}"
        val scored = if (pts > 0) Games.addScore(g, member, pts) else g
        var out = Games.advance(scored.copy(
            truth = st.copy(used = (st.used + card).takeLast(300), history = (listOf(line) + st.history).take(12)),
            moves = g.moves + 1, lastBy = member, lastMove = line,
        ))
        if (out.round > out.rounds) out = out.copy(finished = true, round = out.rounds)
        return out
    }
}

object TruthBank {
    private fun t(level: Int, text: String) = TruthCard(false, level, text)
    private fun d(level: Int, text: String) = TruthCard(true, level, text)

    val cards: List<TruthCard> = listOf(
        // ---------------- Wahrheit – Leicht
        t(1, "Was ist dein Lieblingsessen?"),
        t(1, "Welches Tier wärst du gern und warum?"),
        t(1, "Was war heute das Schönste an deinem Tag?"),
        t(1, "Welche Superkraft hättest du gern?"),
        t(1, "Was ist dein Lieblingsspielzeug oder Lieblingsspiel?"),
        t(1, "Wovor hast du ein bisschen Angst?"),
        t(1, "Was möchtest du werden, wenn du groß bist?"),
        t(1, "Welches Lied singst du am liebsten?"),
        t(1, "Was magst du an der Person rechts neben dir besonders?"),
        t(1, "Was war dein schönster Urlaub?"),
        t(1, "Welche Farbe magst du am liebsten?"),
        t(1, "Was würdest du mit einem Tag ohne Regeln machen?"),
        t(1, "Welches Essen magst du überhaupt nicht?"),
        t(1, "Wer ist dein Lieblingsheld aus einem Buch oder Film?"),
        t(1, "Was hast du zuletzt geträumt?"),
        t(1, "Wenn du zaubern könntest – was würdest du als Erstes herzaubern?"),
        t(1, "Was ist das Lustigste, das dir je passiert ist?"),
        t(1, "Welches Geräusch magst du am liebsten?"),
        t(1, "Was machst du am liebsten mit der Familie?"),
        t(1, "Welcher Wochentag ist dein Lieblingstag und warum?"),
        // ---------------- Wahrheit – Mittel
        t(2, "Was war das Peinlichste, das dir in der Schule oder auf der Arbeit passiert ist?"),
        t(2, "Hast du schon mal heimlich etwas Süßes genascht? Was?"),
        t(2, "Was ist eine Sache, die niemand hier über dich weiß?"),
        t(2, "Welche Regel in unserer Familie würdest du gern ändern?"),
        t(2, "Was war die beste Ausrede, die du je benutzt hast?"),
        t(2, "Wer in der Familie bringt dich am meisten zum Lachen?"),
        t(2, "Was ist dein größter Wunsch für dieses Jahr?"),
        t(2, "Worüber hast du dich zuletzt richtig geärgert?"),
        t(2, "Welche App oder welches Spiel nutzt du am meisten?"),
        t(2, "Was würdest du mit 1.000 Euro machen?"),
        t(2, "Welchen Fehler hast du einmal gemacht, aus dem du viel gelernt hast?"),
        t(2, "Wann hast du zuletzt geweint – und warum?"),
        t(2, "Welches Kompliment hat dich am meisten gefreut?"),
        t(2, "Was ist deine komischste Angewohnheit?"),
        t(2, "Welchen Promi würdest du gern einen Tag lang treffen?"),
        t(2, "Was war dein schlimmstes Essen, das du je probiert hast?"),
        t(2, "Was würdest du tun, wenn du einen Tag unsichtbar wärst?"),
        t(2, "Hast du schon mal vergessen, etwas Wichtiges zu erledigen? Was?"),
        t(2, "Welcher Film hat dich am meisten beeindruckt?"),
        t(2, "Was magst du an dir selbst am meisten?"),
        // ---------------- Wahrheit – Schwer
        t(3, "Was würdest du an dir ändern, wenn du könntest?"),
        t(3, "Wofür bist du deiner Familie am meisten dankbar?"),
        t(3, "Was ist eine Entscheidung, die du heute anders treffen würdest?"),
        t(3, "Was macht dich wirklich glücklich?"),
        t(3, "Welches Geheimnis aus deiner Kindheit kannst du jetzt verraten?"),
        t(3, "Wann hast du zuletzt geflunkert – und worum ging es?"),
        t(3, "Wer hat dich in deinem Leben am meisten geprägt?"),
        t(3, "Was ist dein größter Traum, den du noch nie jemandem erzählt hast?"),
        t(3, "Worüber machst du dir manchmal Sorgen?"),
        t(3, "Was möchtest du in fünf Jahren erreicht haben?"),
        // ---------------- Pflicht – Leicht
        d(1, "Mach 10 Hampelmänner."),
        d(1, "Mach drei Tiergeräusche – die anderen raten die Tiere."),
        d(1, "Sing ein Lied mit „la la la“ statt Text – die anderen raten es."),
        d(1, "Hüpf 15 Sekunden lang auf einem Bein."),
        d(1, "Erzähl einen Witz."),
        d(1, "Tanz 20 Sekunden wie ein Roboter."),
        d(1, "Sprich bis zu deinem nächsten Zug nur in Flüsterstimme."),
        d(1, "Mach das lustigste Gesicht, das du kannst."),
        d(1, "Gib jeder Person hier ein Kompliment."),
        d(1, "Lauf einmal wie ein Pinguin durchs Zimmer."),
        d(1, "Nenne fünf Obstsorten in 10 Sekunden."),
        d(1, "Mach eine Pantomime – die anderen raten, was du tust."),
        d(1, "Zähl rückwärts von 20 bis 0, so schnell du kannst."),
        d(1, "Umarme die Person links neben dir."),
        d(1, "Balanciere ein Kissen 20 Sekunden auf dem Kopf."),
        d(1, "Krabbel wie eine Katze einmal um den Tisch."),
        d(1, "Sag das Alphabet bis zum M rückwärts auf (von M nach A)."),
        d(1, "Mach 5 Kniebeugen und miaue dabei."),
        d(1, "Erfinde ein Gedicht mit zwei Zeilen über die Person dir gegenüber."),
        d(1, "Imitiere die Lieblingsfigur aus einem Film – die anderen raten."),
        // ---------------- Pflicht – Mittel
        d(2, "Sprich bis zu deinem nächsten Zug wie ein Pirat."),
        d(2, "Mach ein Selfie mit deinem lustigsten Gesicht und zeig es allen."),
        d(2, "Erzähl einen Witz, ohne selbst dabei zu lachen."),
        d(2, "Erzähl 30 Sekunden lang etwas, ohne „äh“ zu sagen."),
        d(2, "Mach eine Modenschau mit drei Kleidungsstücken aus dem Zimmer."),
        d(2, "Versuche, 30 Sekunden lang nicht zu lachen, während dich die anderen ansehen."),
        d(2, "Mach eine Sportreporter-Ansage über das, was gerade im Raum passiert."),
        d(2, "Sing den Refrain deines Lieblingslieds laut."),
        d(2, "Lass dir von der Person rechts eine Frisur machen (mit Händen, ohne Schere)."),
        d(2, "Iss etwas (Erlaubtes) mit verbundenen Augen und rate, was es ist."),
        d(2, "Mach 10 Liegestütze (oder 20 an der Wand)."),
        d(2, "Erfinde eine Geschichte, in der alle Mitspielenden vorkommen."),
        d(2, "Sprich bis zu deinem nächsten Zug in Reimen."),
        d(2, "Mach eine Minute lang alles, was die Person links vormacht."),
        d(2, "Versuch, mit der nicht schreibenden Hand deinen Namen zu schreiben."),
        d(2, "Erklär, wie man ein Butterbrot schmiert – als wärst du ein Professor."),
        d(2, "Räum in zwei Minuten etwas im Zimmer auf."),
        d(2, "Mach ein Gruppenfoto mit allen in einer lustigen Pose."),
        d(2, "Erzähl deinen Tag rückwärts – vom Jetzt bis zum Aufstehen."),
        d(2, "Imitiere ein anderes Familienmitglied – die anderen raten, wer es ist."),
        // ---------------- Pflicht – Schwer
        d(3, "Halte eine 1-Minuten-Rede zum Thema „Warum Socken wichtig sind“."),
        d(3, "Mach 30 Sekunden lang den Unterarmstütz (Plank)."),
        d(3, "Sing ein Lied, das die anderen aussuchen."),
        d(3, "Erzähl einen Witz in einer erfundenen Sprache – mit Händen und Füßen."),
        d(3, "Übernimm beim nächsten Abwasch oder Tischdecken eine zusätzliche Aufgabe."),
        d(3, "Erkläre ein Gericht, das du kochen kannst, Schritt für Schritt."),
        d(3, "Lass die anderen einen Satz aussuchen, den du dreimal schnell sagen musst."),
        d(3, "Mach 20 Hampelmänner und zähl dabei auf Englisch."),
        d(3, "Spiele eine Szene aus einem Film nach – die anderen raten den Film."),
        d(3, "Schreib jeder Person eine kurze, nette Nachricht im Familien-Chat."),
    )
}
