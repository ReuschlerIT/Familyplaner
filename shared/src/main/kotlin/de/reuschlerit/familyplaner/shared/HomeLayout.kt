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
    /** Veraltet (0.8.5): Infoscreens sind seit 0.8.6 eigene Geräte mit der Rolle DEVICE. */
    val infoscreen: Boolean = false,
    /** Aussehen eines Infoscreen-Geräts (Rolle DEVICE); legen nur die Eltern fest, das Tablet selbst hat keine Einstellungen. */
    val info: InfoscreenConfig = InfoscreenConfig(),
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

    /** Karten des Infoscreens (Wand-Tablet), Reihenfolge = Standard. In order/hidden mit [INFO_PREFIX]. */
    val INFO_CARDS: List<Pair<String, String>> = listOf(
        "clock" to "Uhr und Datum",
        "weather" to "Wetter",
        "today" to "Termine heute",
        "week" to "Nächste 7 Tage",
        "tasks" to "Offene Aufgaben",
        "meals" to "Essensplan heute und morgen",
        "shopping" to "Einkaufsliste",
        "members" to "Wer ist wo (Status)",
        "pins" to "Pinnwand",
        // Neu in 0.8.7
        "map" to "Karte mit Standort",
        "calls" to "Anrufe",
        "timetable" to "Stundenplan",
        "birthdays" to "Geburtstage",
        "rides" to "Fahrdienst",
        "countdowns" to "Countdowns",
        "gallery" to "Fotos (Galerie)",
    )

    const val INFO_PREFIX = "info:"

    /** Infoscreen-Karten in der festgelegten Reihenfolge, ohne ausgeblendete. */
    fun infoCards(l: HomeLayoutData?): List<String> {
        val all = INFO_CARDS.map { it.first }
        if (l == null) return all
        val ordered = l.order.filter { it.startsWith(INFO_PREFIX) }.map { it.removePrefix(INFO_PREFIX) }.filter { it in all }
        return (ordered + (all - ordered.toSet())).filter { INFO_PREFIX + it !in l.hidden }
    }

    /** Kinder-Modus-Karten in der festgelegten Reihenfolge, ohne ausgeblendete. */
    fun kidCards(l: HomeLayoutData?): List<String> {
        val all = KID_CARDS.map { it.first }
        if (l == null) return all
        val ordered = l.order.filter { it.startsWith(KID_PREFIX) }.map { it.removePrefix(KID_PREFIX) }.filter { it in all }
        return (ordered + (all - ordered.toSet())).filter { KID_PREFIX + it !in l.hidden }
    }
}

/**
 * Aussehen des Infoscreens (Wand-Tablet). Werte wie in den App-Einstellungen „Design“:
 * [theme] LIGHT, DARK oder NIGHT (nachts dunkel), [accent] Name einer Akzentfarbe, [corners] ROUND/SOFT/SHARP,
 * [background] NONE, COLOR, GRADIENT, IMAGE (Foto [bgImageMediaId]) oder WEATHER (Himmel zum aktuellen Wetter).
 */
@Serializable
data class InfoscreenConfig(
    val theme: String = "LIGHT",
    val accent: String = "GREEN",
    val corners: String = "ROUND",
    val background: String = "WEATHER",
    val bgColor: Long = 0xFFDCEBFF,
    val bgColor2: Long = 0xFFFCE4EC,
    val bgImageMediaId: String? = null,
    /** Abdeckung über Bild und Wetterhimmel (0 = keine). */
    val bgDim: Float = 0.35f,
    val weatherStyle: String = "REAL",
    val animateWeather: Boolean = true,
    /** Tage in der Wettervorhersage (0 = nur aktuelles Wetter). */
    val forecastDays: Int = 4,
    /** Schriftgröße (1 = normal). */
    val textScale: Float = 1.2f,
    /** Mindestbreite einer Karte in dp: kleiner = mehr Spalten. */
    val cardWidth: Int = 340,
    /** Deckkraft der Karten (0,5 = halb durchsichtig, 1 = voll). */
    val cardAlpha: Float = 0.92f,
    /** Eigene Kartenfarbe (ARGB) oder null = passend zum Design. */
    val cardColor: Long? = null,
    /** Überschrift neben der Uhr (leer = Familienname). */
    val title: String = "",
    val showSeconds: Boolean = false,
    /** Höchstzahl Einträge je Karte. */
    val maxItems: Int = 10,
    /** Nachtruhe von/bis (volle Stunde, -1 = aus): Bildschirm wird abgedunkelt. */
    val nightFrom: Int = -1,
    val nightTo: Int = -1,
    val nightDim: Float = 0.7f,
    // ---------- Neu in 0.8.7 ----------
    /** Datum oben in der Mitte (fixiert) statt neben der Uhr. */
    val dateTopCenter: Boolean = true,
    /** Uhr und Datum in der Kopfzeile zeigen (leer = ja, wenn die Karte „Uhr und Datum“ an ist). */
    val showClock: Boolean = true,
    /** Bilder im Essensplan anzeigen. */
    val mealImages: Boolean = true,
    /** Profilbilder bei Aufgaben und „Wer ist wo“ (sonst nur Initialen). */
    val avatars: Boolean = true,
    /** Bilder auf der Pinnwand anzeigen. */
    val pinImages: Boolean = true,
    /** Am Infoscreen Aufgaben abhaken können (das Tablet braucht dafür Schreibrecht). */
    val allowTaskToggle: Boolean = true,
    /** Am Infoscreen Einkaufsliste ergänzen und abhaken können. */
    val allowShoppingEdit: Boolean = true,
    /** Karte mit den Standorten der Familie zeigen. */
    val showMap: Boolean = true,
    /** Anruffunktion: Familienmitglieder direkt vom Infoscreen anrufen. */
    val allowCalls: Boolean = true,
    /** Stundenplan des Kindes (oder aller Kinder) zeigen. */
    val showTimetable: Boolean = true,
    /**
     * Für wen ist dieser Infoscreen: null = ganze Familie (wie bisher),
     * memberId = nur dieses Familienmitglied (z. B. das Kind im Kinderzimmer).
     */
    val audienceMemberId: String? = null,
    /** Nur für [audienceMemberId]: dessen Aufgaben, Stundenplan und Termine besonders hervorheben. */
    val highlightMember: Boolean = true,
    /** App-Update am Tablet anbieten (Knopf bzw. bei verwaltetem Gerät automatisch). */
    val allowAppUpdate: Boolean = true,
) {
    /** Werte in sinnvolle Grenzen bringen (der Server speichert nur bereinigte Einstellungen). */
    fun sanitized(): InfoscreenConfig = copy(
        theme = theme.take(10), accent = accent.take(20), corners = corners.take(10), background = background.take(10),
        bgImageMediaId = bgImageMediaId?.take(40), bgDim = bgDim.coerceIn(0f, 0.9f), weatherStyle = weatherStyle.take(10),
        forecastDays = forecastDays.coerceIn(0, 7), textScale = textScale.coerceIn(0.7f, 2.2f), cardWidth = cardWidth.coerceIn(220, 700),
        cardAlpha = cardAlpha.coerceIn(0.3f, 1f), title = title.trim().take(60), maxItems = maxItems.coerceIn(3, 30),
        nightFrom = nightFrom.coerceIn(-1, 23), nightTo = nightTo.coerceIn(-1, 23), nightDim = nightDim.coerceIn(0f, 0.95f),
        audienceMemberId = audienceMemberId?.take(40),
    )

    /** Ist gerade Nachtruhe (Stunde 0..23)? */
    fun isNight(hour: Int): Boolean {
        if (nightFrom < 0 || nightTo < 0 || nightFrom == nightTo) return false
        return if (nightFrom < nightTo) hour in nightFrom until nightTo else hour >= nightFrom || hour < nightTo
    }
}
