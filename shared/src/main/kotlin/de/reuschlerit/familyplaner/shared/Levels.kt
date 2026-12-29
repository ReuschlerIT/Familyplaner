package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

// ============================================================================
// Level, Erfahrungspunkte (XP) und Stickeralbum.
// XP gibt es für erledigte Aufgaben und für Spiele. Nur der Server schreibt XP-Einträge
// (RecordTypes.XP_ENTRY); die Handys zählen sie zusammen. Level 1–100, je Level 10 Sticker.
// ============================================================================

@Serializable
enum class XpKind(val emoji: String) { TASK("✅"), GAME_WIN("🏆"), GAME("🎲"), ISLAND("🏝️"), BONUS("🎁") }

@Serializable
data class XpEntryData(
    val memberId: String,
    val xp: Int,
    val reason: String,
    val kind: XpKind,
    /** Aufgabe oder Spiel, aus dem die Punkte stammen. */
    val ref: String? = null,
    val at: Long = 0,
)

object Xp {
    /** Höchstens so viele XP pro Tag aus Spielen (Aufgaben zählen immer). */
    const val GAME_DAILY_CAP = 200

    /** Aufgabe erledigt: 10 XP plus 5 je Stern. */
    fun forTask(points: Int) = 10 + 5 * points.coerceIn(0, 20)

    /** Neues Zeitalter auf der Familieninsel: für alle Mitspieler. */
    const val ISLAND_AGE = 25

    /** Feste IDs (UUID aus dem Schlüssel), damit derselbe Anlass nie doppelt zählt. */
    private fun stableId(key: String) = java.util.UUID.nameUUIDFromBytes(key.toByteArray()).toString()
    fun taskId(taskId: String) = stableId("xp-task-$taskId")
    fun gameId(gameId: String, member: String) = stableId("xp-game-$gameId-$member")
    fun islandId(gameId: String, age: Int, member: String) = stableId("xp-isle-$gameId-$age-$member")

    /** Sieg gegen den Computer, je nach Stärke. */
    fun cpuWin(level: GameLevel) = when (level) { GameLevel.EASY -> 10; GameLevel.MEDIUM -> 15; GameLevel.HARD -> 25 }

    /** Zahlenschieber (0.31.0): 1 XP und 1 weiterer je 1000 Punkte, höchstens 20 je Spiel; ganz kurze Spiele bringen nichts. */
    fun forSlider(score: Long) = if (score < 200) 0 else (1 + score / 1000).coerceAtMost(20).toInt()
    /** Schiebepuzzle (0.31.0): Die Punkte verraten die Größe – 3 × 3 ab 400, 4 × 4 ab 1200, 5 × 5 ab 2600. */
    fun forPuzzle(score: Long) = if (score < 400) 0 else if (score < 1200) 3 else if (score < 2600) 8 else 15
    fun forArcade(game: ArcadeGame, score: Long) = when (game) { ArcadeGame.SLIDER -> forSlider(score); ArcadeGame.PUZZLE -> forPuzzle(score); else -> 0 }
    fun arcadeId(game: String, member: String, play: Int) = stableId("xp-arcade-$game-$member-$play")

    /** Sudoku gelöst, je nach Stufe (0.19.6). Allein gespielt gab es vorher immer 10. */
    fun sudokuSolved(level: GameLevel) = cpuWin(level)

    /**
     * XP für ein beendetes Spiel je Mitglied (Betrag, Grund, Art).
     * 0.25.0: Truhen, Paare und erratene Bilder bringen Zusatzpunkte ([extra]).
     * Damit niemand mit „starten und sofort beenden“ Punkte sammelt, muss jede Person mindestens einmal gezogen haben.
     */
    fun forFinishedGame(g: GameData): Map<String, Triple<Int, String, XpKind>> =
        baseForGame(g).mapValues { (m, t) -> extra(g, m).let { x -> if (x > 0) t.copy(first = t.first + x, second = "${t.second} (+$x Bonus)") else t } }

    /** Schatzsuche: 3 je Truhe. Familien-Paare: 1 je Paar, 2 je Serienpaar. Malen & Raten: 2 je erratenes Bild und je Person, die das eigene Bild errät. */
    fun extra(g: GameData, m: String): Int = when (g.kind) {
        GameKind.SEA -> if (Sea.winner(g) == null) 0 else 3 * Sea.chestsFound(g.sea!!, g.players.indexOf(m))
        GameKind.PAIRS -> if (!Pairs.complete(g)) 0 else Pairs.found(g, m) + 2 * (g.pairs?.combos?.get(m) ?: 0)
        GameKind.DRAW -> 2 * ((g.draw?.hits?.get(m) ?: 0) + (g.draw?.painted?.get(m) ?: 0))
        // 0.26.0: eigene Antworten, Wörter, gelöste Irrgärten, beste Schätzungen und richtige Tipps; 2 je Rauswurf
        GameKind.LUDO -> if (g.ludo?.let { Ludo.winner(it) } == null) 0 else 2 * (g.ludo!!.kicks.getOrNull(g.players.indexOf(m)) ?: 0)
        // 0.31.0: 2 je gewonnener Runde
        GameKind.CARDS -> if (!Cards.over(g)) 0 else 2 * (g.cards!!.wins.getOrNull(g.players.indexOf(m)) ?: 0)
        else -> g.party?.takeIf { it.over }?.bonus?.get(m) ?: 0
    }.coerceIn(0, 25)

    private fun baseForGame(g: GameData): Map<String, Triple<Int, String, XpKind>> {
        if (!g.finished || g.kind == GameKind.ISLAND) return emptyMap()
        val humans = g.players.filter { it != Board.CPU }
        if (humans.isEmpty() || g.moves < g.players.size) return emptyMap()
        val title = g.kind.title
        // Vorzeitig beendet: kein Sieg nach Zwischenstand
        if ((g.kind == GameKind.SEA && Sea.winner(g) == null) || (g.kind == GameKind.PAIRS && !Pairs.complete(g)) ||
            (g.kind == GameKind.LUDO && g.ludo?.let { Ludo.winner(it) } == null) || (Party.isParty(g.kind) && g.party?.over != true) || (g.kind == GameKind.CARDS && !Cards.over(g)))
            return humans.associateWith { Triple(3, "$title gespielt, nicht beendet", XpKind.GAME) }
        if (Board.hasCpu(g) && humans.size == 1) {
            val h = humans.first()
            val mine = g.score(h); val cpu = g.score(Board.CPU)
            return mapOf(h to when {
                mine > cpu -> Triple(cpuWin(g.level), "$title: Sieg gegen den Computer (${g.level.label})", XpKind.GAME_WIN)
                mine == cpu -> Triple(5, "$title: unentschieden gegen den Computer", XpKind.GAME)
                else -> Triple(3, "$title gegen den Computer gespielt", XpKind.GAME)
            })
        }
        fun solved(m: String) = g.kind == GameKind.SUDOKU && g.sudoku?.done?.containsKey(m) == true
        if (g.kind == GameKind.SUDOKU && humans.size == 1) return mapOf(humans[0] to
            if (solved(humans[0])) Triple(sudokuSolved(g.level), "$title gelöst (${g.level.label})", XpKind.GAME_WIN)
            else Triple(3, "$title gespielt, nicht gelöst", XpKind.GAME))
        if (humans.size == 1) return mapOf(humans[0] to Triple(if (g.kind == GameKind.PAIRS || Party.isParty(g.kind)) 5 else 10, "$title gespielt", XpKind.GAME))
        val best = humans.maxOf { g.score(it) }
        val top = humans.filter { g.score(it) == best }
        val bonus = 5 * g.level.ordinal
        return humans.associateWith { m ->
            when {
                best > 0 && top.size == 1 && m in top -> Triple(30 + bonus, "$title gewonnen", XpKind.GAME_WIN)
                best > 0 && m in top -> Triple(20 + bonus, "$title: geteilter erster Platz", XpKind.GAME_WIN)
                solved(m) -> Triple(sudokuSolved(g.level), "$title gelöst (${g.level.label})", XpKind.GAME)
                else -> Triple(10, "$title mitgespielt", XpKind.GAME)
            }
        }
    }
}

object Levels {
    const val MAX = 100
    const val STICKERS_PER_LEVEL = 10
    const val TOTAL_STICKERS = MAX * STICKERS_PER_LEVEL

    /** XP, die man in Level [level] sammeln muss, um aufzusteigen (Level 1: 50, Level 2: 60 … Level 100: 1040). */
    fun need(level: Int) = 50 + 10 * (level.coerceIn(1, MAX) - 1)

    /** Gesamt-XP, ab denen [level] erreicht ist. */
    fun start(level: Int): Int { val l = level.coerceIn(1, MAX) - 1; return 50 * l + 10 * l * (l - 1) / 2 }

    data class Info(val level: Int, val xpInLevel: Int, val need: Int, val total: Int, val stickers: Int) {
        val progress: Float get() = (xpInLevel.toFloat() / need).coerceIn(0f, 1f)
        val toNext: Int get() = (need - xpInLevel).coerceAtLeast(0)
        val maxed: Boolean get() = level >= MAX && xpInLevel >= need
    }

    fun of(totalXp: Int): Info {
        val xp = totalXp.coerceAtLeast(0)
        var level = 1
        while (level < MAX && xp >= start(level + 1)) level++
        val inLevel = xp - start(level)
        val n = need(level)
        val onPage = minOf(STICKERS_PER_LEVEL, inLevel * STICKERS_PER_LEVEL / n)
        return Info(level, inLevel, n, xp, (level - 1) * STICKERS_PER_LEVEL + onPage)
    }

    /** Summe der XP eines Mitglieds. */
    fun total(entries: Iterable<XpEntryData>, member: String) = entries.filter { it.memberId == member }.sumOf { it.xp }
}

/** 1000 Sticker: 20 Themen × 10 Motive, in 5 Ausgaben (Klassik, Silber, Gold, Regenbogen, Diamant). */
object Stickers {
    data class Theme(val name: String, val color: Long, val items: List<Pair<String, String>>)
    data class Edition(val name: String, val emoji: String)
    data class Sticker(val index: Int, val page: Int, val slot: Int, val emoji: String, val name: String, val theme: Theme, val edition: Edition)

    val EDITIONS = listOf(Edition("Klassik", "⚪"), Edition("Silber", "🥈"), Edition("Gold", "🥇"), Edition("Regenbogen", "🌈"), Edition("Diamant", "💎"))

    private fun t(name: String, color: Long, s: String) = Theme(name, color, s.split(",").map { p -> p.trim().split(" ", limit = 2).let { it[0] to it[1] } })

    val THEMES = listOf(
        t("Bauernhof", 0xFF84CC16, "🐄 Kuh, 🐖 Schwein, 🐑 Schaf, 🐓 Hahn, 🐴 Pferd, 🐐 Ziege, 🦆 Ente, 🚜 Traktor, 🌾 Weizen, 🐣 Küken"),
        t("Wald", 0xFF16A34A, "🦊 Fuchs, 🦔 Igel, 🦉 Eule, 🐿️ Eichhörnchen, 🦌 Hirsch, 🍄 Pilz, 🌲 Tanne, 🐻 Bär, 🐗 Wildschwein, 🍂 Herbstlaub"),
        t("Meer", 0xFF0EA5E9, "🐳 Wal, 🐬 Delfin, 🐙 Krake, 🦀 Krebs, 🐠 Tropenfisch, 🦈 Hai, 🐢 Schildkröte, 🐚 Muschel, ⚓ Anker, 🏝️ Insel"),
        t("Weltall", 0xFF6366F1, "🚀 Rakete, 🌍 Erde, 🌙 Mond, ⭐ Stern, ☄️ Komet, 🛸 Ufo, 👽 Besuch vom Mars, 🛰️ Satellit, 🌌 Milchstraße, 🔭 Teleskop"),
        t("Dinos", 0xFF65A30D, "🦖 T-Rex, 🦕 Langhals, 🌋 Vulkan, 🦴 Knochen, 🐊 Krokodil, 🦎 Echse, 🌿 Farn, 🐲 Drache, 🥚 Dino-Ei, 🐾 Spuren"),
        t("Dschungel", 0xFF059669, "🦁 Löwe, 🐯 Tiger, 🐘 Elefant, 🦒 Giraffe, 🦓 Zebra, 🐒 Affe, 🦜 Papagei, 🦛 Nilpferd, 🐍 Schlange, 🌴 Palme"),
        t("Süßes", 0xFFEC4899, "🍰 Torte, 🍩 Donut, 🍪 Keks, 🍭 Lutscher, 🍦 Eis, 🧁 Cupcake, 🍫 Schokolade, 🍬 Bonbon, 🥞 Pfannkuchen, 🍯 Honig"),
        t("Obst & Gemüse", 0xFFF97316, "🍎 Apfel, 🍌 Banane, 🍓 Erdbeere, 🍉 Melone, 🍇 Trauben, 🍍 Ananas, 🥕 Möhre, 🥦 Brokkoli, 🌽 Mais, 🍒 Kirschen"),
        t("Sport", 0xFFEF4444, "⚽ Fußball, 🏀 Basketball, 🎾 Tennis, 🏐 Volleyball, 🏓 Tischtennis, 🚲 Fahrrad, 🏸 Federball, ⛸️ Schlittschuh, 🏆 Pokal, 🥇 Goldmedaille"),
        t("Musik", 0xFFA855F7, "🎸 Gitarre, 🎹 Klavier, 🥁 Trommel, 🎺 Trompete, 🎻 Geige, 🎷 Saxofon, 🎤 Mikrofon, 🎧 Kopfhörer, 🎵 Noten, 📯 Horn"),
        t("Fahrzeuge", 0xFF3B82F6, "🚗 Auto, 🚌 Bus, 🚒 Feuerwehr, 🚑 Krankenwagen, 🚂 Lok, ✈️ Flugzeug, 🚁 Hubschrauber, ⛵ Segelboot, 🏎️ Rennwagen, 🛴 Roller"),
        t("Wetter", 0xFF38BDF8, "☀️ Sonne, 🌈 Regenbogen, ⛅ Wolke, 🌧️ Regen, ⛈️ Gewitter, ❄️ Schneeflocke, ⛄ Schneemann, 🌪️ Wirbelwind, ☂️ Schirm, 🌤️ Heiter"),
        t("Märchen", 0xFFD946EF, "🏰 Schloss, 👑 Krone, 🦄 Einhorn, 🧙 Zauberer, 🧚 Fee, 🔮 Zauberkugel, 🐸 Froschkönig, 🗝️ Schlüssel, 📜 Schriftrolle, 🧜 Meerwesen"),
        t("Krabbeltiere", 0xFFEAB308, "🐝 Biene, 🦋 Schmetterling, 🐞 Marienkäfer, 🐛 Raupe, 🐌 Schnecke, 🐜 Ameise, 🦗 Grille, 🕷️ Spinne, 🕸️ Netz, 🌻 Sonnenblume"),
        t("Eis & Schnee", 0xFF60A5FA, "🐧 Pinguin, 🏂 Snowboard, 🏔️ Berg, 🐺 Wolf, 🐋 Blauwal, 🛷 Schlitten, 🧤 Handschuhe, 🧣 Schal, 🌨️ Schneefall, 🎿 Ski"),
        t("Haustiere", 0xFFF59E0B, "🐶 Hund, 🐱 Katze, 🐰 Hase, 🐹 Hamster, 🐭 Maus, 🐦 Vogel, 🐟 Fisch, 🐩 Pudel, 🧶 Wollknäuel, 🐈 Kater"),
        t("Abenteuer", 0xFFB45309, "🧭 Kompass, 🗺️ Schatzkarte, 🔦 Taschenlampe, ⛺ Zelt, 🎒 Rucksack, 🔥 Lagerfeuer, 🏕️ Camping, 💎 Schatz, 🏴‍☠️ Piratenflagge, 🥾 Wanderschuh"),
        t("Spielzeug", 0xFF14B8A6, "🧸 Teddy, 🎈 Ballon, 🎲 Würfel, 🧩 Puzzle, 🎨 Malkasten, 🤖 Roboter, 🎮 Spielkonsole, 🎯 Zielscheibe, 🃏 Spielkarte, 🎠 Karussell"),
        t("Blumen", 0xFFF472B6, "🌷 Tulpe, 🌹 Rose, 🌸 Kirschblüte, 🌼 Gänseblümchen, 🌺 Hibiskus, 💐 Blumenstrauß, 🌵 Kaktus, 🍀 Kleeblatt, 🌱 Keimling, 🍁 Ahornblatt"),
        t("Feste", 0xFFDC2626, "🎂 Geburtstagstorte, 🎁 Geschenk, 🎄 Tannenbaum, 🎃 Kürbis, 🎆 Feuerwerk, 🎉 Party, 🕯️ Kerze, 🎅 Weihnachtsmann, 🎊 Konfetti, 🔔 Glocke"),
    )

    /** Sticker 0 … 999. Seite = Level (1 … 100). */
    fun get(index: Int): Sticker {
        val i = index.coerceIn(0, Levels.TOTAL_STICKERS - 1)
        val page = i / Levels.STICKERS_PER_LEVEL
        val slot = i % Levels.STICKERS_PER_LEVEL
        val theme = THEMES[page % THEMES.size]
        val edition = EDITIONS[(page / THEMES.size).coerceAtMost(EDITIONS.lastIndex)]
        val (emoji, name) = theme.items[slot]
        return Sticker(i, page + 1, slot, emoji, name, theme, edition)
    }

    fun page(level: Int): List<Sticker> = List(Levels.STICKERS_PER_LEVEL) { get((level.coerceIn(1, Levels.MAX) - 1) * Levels.STICKERS_PER_LEVEL + it) }
}
