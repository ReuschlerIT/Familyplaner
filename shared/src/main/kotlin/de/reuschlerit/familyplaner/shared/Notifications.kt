package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

/**
 * Benachrichtigungsarten mit Standardwerten laut Abschnitt 11.2.
 * Der Server erzeugt die Benachrichtigungen und beachtet die Einstellungen; das Handy wird nur geweckt.
 */
enum class NotificationKind(
    val area: String,
    val label: String,
    val parentDefault: Boolean,
    val childDefault: Boolean,
    /** Nicht abschaltbar und auch in Ruhezeiten laut. */
    val mandatory: Boolean = false,
    /** Auch in Ruhezeiten mit Ton. */
    val urgent: Boolean = false,
    val parentsOnly: Boolean = false,
) {
    CHAT_DIRECT("Chat", "Neue Nachricht im Einzelchat", true, true),
    CHAT_GROUP("Chat", "Neue Nachricht in Gruppen", true, true),
    CHAT_REPLY("Chat", "Antwort auf meine Nachricht", true, true),
    CHAT_REACTION("Chat", "Reaktion auf meine Nachricht", false, false),
    CHAT_POLL("Chat", "Neue Umfrage", true, true),
    EVENT_CHANGED("Kalender", "Neuer oder geänderter Termin, der mich betrifft", true, true),
    TASK_NEW("Aufgaben", "Neue Aufgabe für mich", true, true),
    TASK_DONE("Aufgaben", "Kind hat Aufgabe erledigt", true, false, parentsOnly = true),
    SHOPPING_NEW("Einkaufsliste", "Neuer Eintrag", false, false),
    PIN_NEW("Pinnwand", "Neuer Eintrag", true, true),
    ZONE("Standort", "Sicherheitszone verlassen / betreten", true, false, urgent = true, parentsOnly = true),
    NOT_ARRIVED("Standort", "Kind nicht angekommen / keine Standortmeldung", true, false, urgent = true, parentsOnly = true),
    BATTERY_LOW("Standort", "Akku eines Kindes fast leer", true, false, parentsOnly = true),
    SOS("Notfall", "SOS", true, true, mandatory = true, urgent = true),
    FIND_PHONE("Notfall", "Handy suchen (Eltern lassen es klingeln)", true, true, mandatory = true, urgent = true),
    CALL("Anrufe", "Eingehender App-Anruf", true, true, mandatory = true, urgent = true),
    MISSED_CALL("Anrufe", "Verpasster App-Anruf", true, true),
    JOIN_REQUEST("Familie", "Beitrittsanfrage, neues Mitglied", true, false, parentsOnly = true),
    RIDE_TAKEN("Fahrdienst", "Jemand übernimmt eine Fahrt", true, true),
    RIDE_OPEN("Fahrdienst", "Am Vorabend: Fahrt ohne Fahrer", true, false, parentsOnly = true),
    RIDE_REMINDER("Fahrdienst", "Erinnerung vor meiner Fahrt", true, true),
    BIRTHDAY("Geburtstage", "Geburtstag in 7 Tagen und am Tag selbst", true, true),
    MEAL_WISH("Essensplan", "Neuer Essenswunsch", true, false, parentsOnly = true),
    ALLOWANCE("Taschengeld", "Gutschrift auf meinem Konto", true, true),
    MED_REMINDER("Gesundheit", "Erinnerung: Medikament nehmen", true, true, urgent = true),
    MED_MISSED("Gesundheit", "Kind hat Medikament nicht genommen", true, false, parentsOnly = true),
    APPOINTMENT("Gesundheit", "Arzttermin morgen / in 2 Stunden", true, true),
    STANDING_ORDER("Haushaltsbuch", "Dauerauftrag gebucht", false, false, parentsOnly = true),
    BUDGET("Haushaltsbuch", "Monatsbudget fast aufgebraucht", true, false, parentsOnly = true),
    GALLERY("Galerie", "Neue Fotos im Album", true, true),
    GAME_TURN("Familienspiele", "Ich bin im Spiel an der Reihe", true, true),
    GAME_OVER("Familienspiele", "Spiel beendet", true, true),
    LEVEL_UP("Level & Sticker", "Neues Level und neue Sticker", true, true),
    CARE_GAP("Ferienplaner", "Ferien ohne Betreuung in 4 Wochen", true, false, parentsOnly = true),
    SUBSCRIPTION("Abos & Verträge", "Kündigungsfrist läuft bald ab", true, false, parentsOnly = true),
    WASTE("Müllabfuhr", "Am Vorabend: Tonne rausstellen", true, true),
    POLL("Familienrat", "Neue Abstimmung und Ergebnis", true, true),
    TIME_CAPSULE("Zeitkapsel", "Ein Brief aus der Zeitkapsel ist freigeschaltet", true, true),
    SHOP_NEARBY("Einkaufsliste", "Beim Laden: Das steht auf der Liste", true, true),
    PANTRY("Vorrat", "Lebensmittel laufen bald ab", true, false),
    TICKET("Tickets", "Ticket läuft bald ab", true, true),
    GUARD_REQUEST("Kindergeräte", "Kind bittet um mehr Zeit oder eine App", true, false, parentsOnly = true),
    GUARD_ALERT("Kindergeräte", "Kinderschutz ausgeschaltet oder falsche Eltern-PIN", true, false, parentsOnly = true),
    GUARD_ANSWER("Kindergeräte", "Antwort auf meine Anfrage", false, true),
    SMART_AUTOMATION("Smart-Home", "Automatik hat geschaltet", true, false, parentsOnly = true),
    APP_UPDATE("System", "Neue App-Version zum Herunterladen", true, true),
    TEST("System", "Test-Benachrichtigung", true, true, mandatory = true);

    fun default(role: Role) = if (role == Role.PARENT) parentDefault else childDefault
}

@Serializable
data class NotificationDto(
    val id: String,
    val kind: NotificationKind,
    val title: String,
    val text: String,
    /** z. B. familyplaner://open/chat/<id> – öffnet direkt den Eintrag (11.6). */
    val deepLink: String,
    val actorId: String? = null,
    val createdAt: Long,
    val read: Boolean = false,
    /** In Ruhezeiten: ohne Ton anzeigen. */
    val silent: Boolean = false,
    /** Gleicher Schlüssel = in einer Benachrichtigung gebündelt (z. B. ein Chat). */
    val groupKey: String? = null,
)

@Serializable
data class NotificationList(val items: List<NotificationDto>, val unread: Int)

@Serializable
data class MarkReadRequest(val ids: List<String> = emptyList(), val all: Boolean = false, val deepLink: String? = null)

/** Einstellungen pro Mitglied (11.3), auf dem Server gespeichert. */
@Serializable
data class NotificationPrefs(
    /** Abweichungen von den Standardwerten. */
    val overrides: Map<NotificationKind, Boolean> = emptyMap(),
    /** Ruhezeit in Minuten ab Mitternacht, z. B. 21:00–7:00 = 1260–420. */
    val quietFrom: Int? = null,
    val quietTo: Int? = null,
    /** „Alle pausieren“ bis zu diesem Zeitpunkt (außer SOS). */
    val pausedUntil: Long? = null,
    /** Stummgeschaltete Chats: Chat-ID → bis (Long.MAX_VALUE = immer). */
    val mutedChats: Map<String, Long> = emptyMap(),
    /** Inhalt auf dem Sperrbildschirm zeigen. */
    val showPreview: Boolean = true,
    /** Von Eltern gesperrt: das Kind kann nichts ändern. */
    val lockedByParent: Boolean = false,
) {
    fun enabled(kind: NotificationKind, role: Role): Boolean {
        if (kind.mandatory) return true
        if (kind.parentsOnly && role != Role.PARENT) return false
        return overrides[kind] ?: kind.default(role)
    }

    fun inQuietHours(minuteOfDay: Int): Boolean {
        val from = quietFrom ?: return false
        val to = quietTo ?: return false
        return if (from <= to) minuteOfDay in from until to else (minuteOfDay >= from || minuteOfDay < to)
    }
}
