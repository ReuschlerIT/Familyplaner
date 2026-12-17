package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

/**
 * Fertig berechnete Infoscreen-Ansicht für den Browser (Windows, Linux, …): `GET /infoscreen/view`.
 * Der Server wendet dieselben Regeln wie das Tablet an (Rechte, Person, Wiederholungen, Zonen),
 * die Webseite muss nur noch zeichnen.
 */
@Serializable
data class InfoscreenView(
    val familyName: String,
    val title: String,
    val config: InfoscreenConfig,
    /** Sichtbare Kacheln in Reihenfolge wie am Tablet (ohne Uhr, die steht in [showClock]). */
    val cards: List<String>,
    val showClock: Boolean,
    val timezone: String,
    val members: List<WebMember>,
    val weather: WeatherResponse? = null,
    val today: List<WebEvent> = emptyList(),
    val week: List<WebEvent> = emptyList(),
    val tasks: List<WebTask> = emptyList(),
    val meals: List<WebMealDay> = emptyList(),
    val shopping: List<WebShopping> = emptyList(),
    val pins: List<WebPin> = emptyList(),
    val whereIs: List<WebWhere> = emptyList(),
    val timetable: List<WebTimetable> = emptyList(),
    val locations: List<WebLocation> = emptyList(),
    val mapTiles: String? = null,
    val mapAttribution: String? = null,
    /** Kartenstil wie in der App (MapLibre); bei „Einfache Karte“ null, dann Rasterkacheln aus [mapTiles]. */
    val mapStyle: String? = null,
    /** Mittelpunkt, wenn noch niemand einen Standort teilt (Wohnort der Familie). */
    val home: WebLocation? = null,
    /** Aufgaben abhaken (Kachel „Bedienen erlaubt“ und Schreibrecht für Aufgaben). */
    val canCheckTasks: Boolean = false,
    /** Einkaufsliste abhaken und ergänzen. */
    val canEditShopping: Boolean = false,
    /** Wer über die Kachel „Anrufen“ angerufen werden kann. */
    val callTargets: List<String> = emptyList(),
    /** Veraltet (bis 0.9.3): Sammelkachel „Weitere Bereiche“. */
    val apps: List<String> = emptyList(),
    /** Bereichs-Kacheln (Schlüssel „app:…“ in [cards]) mit fertigem Inhalt. */
    val appCards: List<InfoAppCard> = emptyList(),
    val generatedAt: Long,
)

@Serializable data class WebAddShopping(val name: String)

@Serializable data class WebMember(val id: String, val name: String, val color: String, val avatarMediaId: String? = null)
@Serializable data class WebEvent(val title: String, val start: Long, val end: Long, val allDay: Boolean, val memberIds: List<String>, val location: String? = null)
@Serializable data class WebTask(val id: String, val title: String, val dueAt: Long?, val assigneeId: String?)
@Serializable data class WebMeal(val slot: String, val title: String, val emoji: String?, val imageMediaId: String?)
@Serializable data class WebMealDay(val label: String, val meals: List<WebMeal>)
@Serializable data class WebShopping(val id: String, val name: String, val quantity: String?)
@Serializable data class WebPin(val text: String, val pinned: Boolean, val mediaId: String?)
@Serializable data class WebWhere(val memberId: String, val emoji: String?, val text: String?)
@Serializable data class WebLesson(val period: Int, val from: String?, val subject: String, val meta: String, val cancelled: Boolean)
@Serializable data class WebTimetable(val memberId: String, val lessons: List<WebLesson>)
@Serializable data class WebLocation(val memberId: String, val lat: Double, val lon: Double, val at: Long)
