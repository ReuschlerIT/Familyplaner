package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// 0.19.0: Arcade-Spiele (Schlangen-Party, Blocksturz, Flipper). Die Spiele laufen als Canvas-Seiten
// (assets/arcade). Pro Person und Spiel gibt es einen Bestwert-Datensatz für die Familien-Bestenliste.
// ============================================================================

@Serializable
enum class ArcadeGame(val key: String, val title: String, val emoji: String, val description: String, val unit: String) {
    SNAKE("snake", "Schlangen-Party", "🐍", "Alle gleichzeitig live: Leuchtperlen fressen, wachsen und anderen den Weg abschneiden.", "Länge"),
    BLOCKS("blocks", "Blocksturz", "🧱", "Fallende Steine drehen und Reihen füllen – je mehr Reihen auf einmal, desto mehr Punkte.", "Punkte"),
    PINBALL("pinball", "Flipper", "🪩", "Neon-Flipper mit Bumpern, Rampe und Bonus-Lichtern. Drei Kugeln – wie weit kommst du?", "Punkte"),
    /** 0.26.0 */
    STACK("stack", "Turmbau", "🏗️", "Blöcke im richtigen Moment fallen lassen: Je höher der Turm, desto kniffliger.", "Stockwerke"),
    /** 0.31.0 */
    SLIDER("slider", "Zahlenschieber", "🔢", "Gleiche Zahlen zusammenschieben und verdoppeln, bis das Feld voll ist.", "Punkte"),
    PUZZLE("puzzle", "Schiebepuzzle", "🖼️", "Steine in die Lücke schieben, bis Zahlen oder Foto wieder stimmen.", "Punkte");

    /** Bringt XP (der Server vergibt sie nach jedem Spiel). */
    val xp: Boolean get() = this == SLIDER || this == PUZZLE

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } }
}

@Serializable
data class ArcadeScoreData(
    val memberId: String,
    val game: String,
    val best: Long = 0,
    val plays: Int = 0,
    val lastScore: Long = 0,
    val lastAt: Long = 0,
)

object Arcade {
    const val MAX_SCORE = 100_000_000L

    fun idFor(game: String, memberId: String): String = UUID.nameUUIDFromBytes("arcade:$game:$memberId".toByteArray()).toString()

    /** Neuer Stand nach einem Spiel. */
    fun record(old: ArcadeScoreData?, memberId: String, game: String, score: Long, now: Long): ArcadeScoreData {
        val s = score.coerceIn(0, MAX_SCORE)
        return ArcadeScoreData(memberId, game, maxOf(old?.best ?: 0, s), (old?.plays ?: 0) + 1, s, now)
    }

    /** Server: Fehlercode oder null. */
    fun check(id: String, old: ArcadeScoreData?, new: ArcadeScoreData, caller: String): String? {
        if (ArcadeGame.of(new.game) == null) return "bad_game"
        if (new.memberId != caller || id != idFor(new.game, caller)) return "bad_id"
        if (new.best !in 0..MAX_SCORE || new.lastScore !in 0..MAX_SCORE || new.lastScore > new.best) return "bad_score"
        if (old != null && (old.game != new.game || new.best < old.best || new.plays < old.plays)) return "bad_score"
        return null
    }
}
