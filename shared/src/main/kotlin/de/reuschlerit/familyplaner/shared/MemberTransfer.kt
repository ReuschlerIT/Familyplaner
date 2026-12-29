package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// =====================================================================================
// Daten ehemaliger Mitglieder behalten und neu zuweisen (0.13.1)
// =====================================================================================

/** Ein entferntes Mitglied, zu dem noch Einträge gespeichert sind. */
@Serializable
data class FormerMemberDto(
    val id: String,
    /** null = Mitglied wurde vor 0.13.1 endgültig gelöscht, nur seine Einträge sind übrig. */
    val name: String? = null,
    val role: Role? = null,
    val color: String? = null,
    /** Anzahl Einträge je Record-Typ. */
    val counts: Map<String, Int> = emptyMap(),
)

@Serializable
data class MemberTransferRequest(
    /** Aktives Mitglied, das die Einträge bekommt. */
    val to: String,
    /** Record-Typen, die übertragen werden (leer = Vorschlag aus [MemberTransfer.defaultTypes]). */
    val types: List<String> = emptyList(),
    /** Hat das Ziel schon z. B. einen Stundenplan, wird er durch den alten ersetzt; sonst bleibt der alte liegen. */
    val replace: Boolean = false,
    /** Rechte (Bereiche) des ehemaligen Mitglieds übernehmen. */
    val permissions: Boolean = false,
)

@Serializable
data class MemberTransferResult(val moved: Int, val replaced: Int, val skipped: Int, val permissions: Boolean = false)

object MemberTransfer {
    /** Standardmäßig nicht übertragen: Verlauf und Urheberschaft gehören zur Person, die es geschrieben hat. */
    val DEFAULT_OFF: Set<String> = setOf(
        RecordTypes.CHAT_MESSAGE, RecordTypes.CHAT_READ, RecordTypes.PHOTO, RecordTypes.PHOTO_COMMENT, RecordTypes.ALBUM,
        RecordTypes.XP_ENTRY, RecordTypes.MEMBER_STATUS, RecordTypes.GUARD_STATUS, RecordTypes.GUARD_REQUEST, RecordTypes.GUARD_COMMAND,
        RecordTypes.CYCLE_PERIOD, RecordTypes.CYCLE_DAY, RecordTypes.CYCLE_SETTINGS,
    )

    /** Nie übertragbar (gehören der ganzen Familie). */
    val NEVER: Set<String> = setOf(RecordTypes.GUARD_SETTINGS)

    fun defaultTypes(counts: Map<String, Int>): List<String> = counts.keys.filter { it !in DEFAULT_OFF && it !in NEVER }.sorted()

    /** Gehört der Eintrag dem Mitglied oder kommt es darin vor? */
    fun references(ownerId: String, json: JsonElement?, memberId: String): Boolean =
        ownerId == memberId || (json != null && contains(json, memberId))

    fun contains(e: JsonElement, value: String): Boolean = when (e) {
        is JsonPrimitive -> e.isString && e.content == value
        is JsonArray -> e.any { contains(it, value) }
        is JsonObject -> e.keys.contains(value) || e.values.any { contains(it, value) }
    }

    /** Ersetzt die Mitglieds-ID überall im Eintrag (auch in Listen und als Schlüssel). IDs sind UUIDs, Verwechslungen sind ausgeschlossen. */
    fun rewrite(e: JsonElement, old: String, new: String): JsonElement = when (e) {
        is JsonPrimitive -> if (e.isString && e.content == old) JsonPrimitive(new) else e
        is JsonArray -> JsonArray(e.map { rewrite(it, old, new) })
        is JsonObject -> JsonObject(e.entries.associate { (k, v) -> (if (k == old) new else k) to rewrite(v, old, new) })
    }

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    /**
     * Einträge mit fester, vom Mitglied abgeleiteter ID (Stundenplan, Taschengeldkonto …) bekommen
     * die ID des neuen Mitglieds. Liefert null, wenn die ID bleibt.
     */
    fun rekey(type: String, recordId: String, data: JsonObject?, old: String, new: String): String? {
        fun pair(a: (String) -> String): String? = if (recordId == a(old)) a(new) else null
        return when (type) {
            RecordTypes.TIMETABLE -> pair(TimetableData::idFor)
            RecordTypes.ALLOWANCE_ACCOUNT -> pair(AllowanceAccountData::idFor)
            RecordTypes.SIZE_PROFILE -> pair(SizeProfileData::idFor)
            RecordTypes.HOME_LAYOUT -> pair(HomeLayoutData::idFor)
            RecordTypes.EMERGENCY_INFO -> pair(EmergencyInfoData::idFor)
            RecordTypes.MEMBER_STATUS -> pair(MemberStatusData::idFor)
            RecordTypes.CYCLE_SETTINGS -> pair(CycleSettingsData::idFor)
            RecordTypes.GUARD_RULES -> pair(DeviceRulesData::idFor)
            RecordTypes.GUARD_STATUS -> pair(DeviceStatusData::idFor)
            RecordTypes.CYCLE_PERIOD -> data?.str("start")?.let { s -> pair { m -> CyclePeriodData.idFor(m, s) } }
            RecordTypes.CYCLE_DAY -> data?.str("date")?.let { d -> pair { m -> CycleDayData.idFor(m, d) } }
            RecordTypes.CHAT_READ -> data?.str("chatId")?.let { c -> pair { m -> ChatReadData.idFor(c, m) } }
            else -> null
        }
    }

    /** Deutsche Bezeichnung eines Record-Typs für die Auswahl. */
    fun label(type: String): String = LABELS[type] ?: type

    private val LABELS = mapOf(
        RecordTypes.EVENT to "Termine", RecordTypes.TASK to "Aufgaben", RecordTypes.SHOPPING_ITEM to "Einkaufsliste",
        RecordTypes.SHOPPING_LIST to "Einkaufslisten (Namen)", RecordTypes.SHOPPING_TERM to "Einkaufs-Vorschläge (0.28.0)",
        RecordTypes.SHOPPING_SUGGESTION to "Einkaufs-Vorschläge",
        RecordTypes.PIN_POST to "Pinnwand", RecordTypes.CHAT to "Chats (Mitgliedschaft)", RecordTypes.CHAT_MESSAGE to "Chatnachrichten (Absender)",
        RecordTypes.CHAT_READ to "Chat-Lesestand", RecordTypes.EMERGENCY_INFO to "Notfall-Infos", RecordTypes.ZONE to "Orte",
        RecordTypes.RECIPE to "Rezepte", RecordTypes.MEAL to "Essensplan", RecordTypes.MEAL_WISH to "Essenswünsche",
        RecordTypes.TIMETABLE to "Stundenplan", RecordTypes.TIMETABLE_CHANGE to "Stundenplan-Änderungen",
        RecordTypes.ALLOWANCE_ACCOUNT to "Taschengeld-Konto", RecordTypes.ALLOWANCE_TX to "Taschengeld-Buchungen",
        RecordTypes.SAVINGS_GOAL to "Sparziele", RecordTypes.WISH to "Wunschzettel", RecordTypes.GIFT_IDEA to "Geschenkideen",
        RecordTypes.RIDE to "Fahrdienst", RecordTypes.BIRTHDAY_PERSON to "Geburtstage", RecordTypes.WEATHER_PLACE to "Wetter-Orte",
        RecordTypes.BOOK_ENTRY to "Haushaltsbuch", RecordTypes.STANDING_ORDER to "Daueraufträge", RecordTypes.BUDGET to "Budgets",
        RecordTypes.CODE to "Karten, Codes & Tickets", RecordTypes.CARE_PLAN to "Ferien & Betreuung", RecordTypes.TRIP to "Urlaube",
        RecordTypes.PACK_ITEM to "Packlisten", RecordTypes.TRIP_EXPENSE to "Urlaubsausgaben", RecordTypes.TRIP_DOC to "Reisedokumente",
        RecordTypes.MEDICATION to "Medikamente", RecordTypes.MED_INTAKE to "Einnahmen", RecordTypes.APPOINTMENT to "Arzttermine",
        RecordTypes.ALBUM to "Alben", RecordTypes.PHOTO to "Fotos & Videos (Urheber)", RecordTypes.PHOTO_COMMENT to "Foto-Kommentare",
        RecordTypes.COUNTDOWN to "Countdowns", RecordTypes.ROUTINE to "Routinen", RecordTypes.MEMBER_STATUS to "Status",
        RecordTypes.ALARM_PIN to "Alarm", RecordTypes.CYCLE_PERIOD to "Periodenkalender: Perioden", RecordTypes.CYCLE_DAY to "Periodenkalender: Tagebuch",
        RecordTypes.CYCLE_SETTINGS to "Periodenkalender: Einstellungen", RecordTypes.GAME to "Spiele", RecordTypes.XP_ENTRY to "Punkte & Level (XP)",
        RecordTypes.HOME_LAYOUT to "Startseite & Kacheln", RecordTypes.SUBSCRIPTION to "Abos & Verträge", RecordTypes.SIZE_PROFILE to "Kleidergrößen",
        RecordTypes.MEMORY to "Zeitkapsel & Kindermund", RecordTypes.POLL to "Familienrat", RecordTypes.WASTE_SETTINGS to "Müllabfuhr",
        RecordTypes.WASTE_PICKUP to "Abholtermine", RecordTypes.SMART_DEVICE to "Smart-Home-Geräte", RecordTypes.SMART_SCENE to "Smart-Home-Szenen",
        RecordTypes.SMART_AUTOMATION to "Smart-Home-Automationen", RecordTypes.PANTRY_ITEM to "Vorrat", RecordTypes.DAY_PLAN to "Tagesplan",
        RecordTypes.STOP_TIMETABLE to "Abfahrten", RecordTypes.GUARD_RULES to "Kindergeräte: Regeln", RecordTypes.GUARD_STATUS to "Kindergeräte: Gerätestatus",
        RecordTypes.GUARD_REQUEST to "Kindergeräte: Anfragen", RecordTypes.GUARD_COMMAND to "Kindergeräte: Befehle",
    )
}
