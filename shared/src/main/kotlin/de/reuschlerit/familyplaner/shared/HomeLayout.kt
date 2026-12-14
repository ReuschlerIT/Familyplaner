package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * „Heute“-Ansicht eines Kindes, festgelegt von den Eltern (0.8.0).
 * [order] = Kacheln in dieser Reihenfolge (Schlüssel wie in der App-Kachelliste), [hidden] = ausgeblendete Kacheln,
 * [hiddenWidgets] = ausgeblendete Bausteine oben auf der Seite (siehe [HomeLayouts.WIDGETS]),
 * [locked] = das Kind darf die Ansicht nicht selbst ändern.
 */
@Serializable
data class HomeLayoutData(
    val memberId: String,
    val order: List<String> = emptyList(),
    val hidden: List<String> = emptyList(),
    val hiddenWidgets: List<String> = emptyList(),
    val locked: Boolean = true,
) {
    companion object {
        fun idFor(memberId: String): String = UUID.nameUUIDFromBytes("home_layout:$memberId".toByteArray()).toString()
    }
}

object HomeLayouts {
    /** Bausteine oben auf der normalen „Heute“-Seite: Schlüssel → Bezeichnung. */
    val WIDGETS: List<Pair<String, String>> = listOf(
        "status" to "Status-Leiste (Bin unterwegs, Bin da …)",
        "level" to "Level-Karte",
        "weather" to "Wetter",
    )

    /** Karten im Kinder-Modus (Reihenfolge = Standard). Der SOS-Knopf bleibt immer sichtbar. */
    val KID_CARDS: List<Pair<String, String>> = listOf(
        "level" to "Level-Karte",
        "stickers" to "Knopf „Mein Stickeralbum“",
        "meal" to "Heutiges Essen",
        "countdown" to "Countdowns",
        "tasks" to "Meine Aufgaben",
        "rides" to "Wer holt mich ab?",
        "where" to "Wo ist …?",
        "school" to "Schule heute",
        "buttons" to "Knöpfe Chat, Wünsche, Geld",
        "shopping" to "Einkaufsliste",
        "calls" to "Knopf „Anrufen“",
    )

    const val KID_PREFIX = "kid:"

    /** Kinder-Modus-Karten in der festgelegten Reihenfolge, ohne ausgeblendete. */
    fun kidCards(l: HomeLayoutData?): List<String> {
        val all = KID_CARDS.map { it.first }
        if (l == null) return all
        val ordered = l.order.filter { it.startsWith(KID_PREFIX) }.map { it.removePrefix(KID_PREFIX) }.filter { it in all }
        return (ordered + (all - ordered.toSet())).filter { KID_PREFIX + it !in l.hidden }
    }
}
