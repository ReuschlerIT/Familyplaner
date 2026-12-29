package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Datensätze der Module. Jeder Datensatz wird als JSON-Dokument gespeichert und über /sync abgeglichen.
 * Der Server prüft beim Speichern, dass das JSON zum Typ passt, und prüft die Rechte des Moduls.
 */
object RecordTypes {
    const val EVENT = "event"
    const val TASK = "task"
    const val SHOPPING_ITEM = "shopping_item"
    // 0.28.0: benannte Einkaufslisten
    const val SHOPPING_LIST = "shopping_list"
    /** Nur Version 0.28.0: Vorschläge für alle Listen gemeinsam. Der Server übernimmt sie einmal nach [SHOPPING_SUGGESTION]. */
    const val SHOPPING_TERM = "shopping_term"
    /** 0.28.1: Vorschläge je Einkaufsliste. */
    const val SHOPPING_SUGGESTION = "shopping_suggestion"
    const val PIN_POST = "pin_post"
    const val CHAT = "chat"
    const val CHAT_MESSAGE = "chat_message"
    const val CHAT_READ = "chat_read"
    const val EMERGENCY_INFO = "emergency_info"
    const val ZONE = "zone"
    const val RECIPE = "recipe"
    const val MEAL = "meal"
    const val MEAL_WISH = "meal_wish"
    const val TIMETABLE = "timetable"
    const val TIMETABLE_CHANGE = "timetable_change"
    const val ALLOWANCE_ACCOUNT = "allowance_account"
    const val ALLOWANCE_TX = "allowance_tx"
    const val SAVINGS_GOAL = "savings_goal"
    const val WISH = "wish"
    const val GIFT_IDEA = "gift_idea"
    const val RIDE = "ride"
    const val BIRTHDAY_PERSON = "birthday_person"
    const val WEATHER_PLACE = "weather_place"
    // Etappe 5b
    const val BOOK_ENTRY = "book_entry"
    const val STANDING_ORDER = "standing_order"
    const val BUDGET = "budget"
    const val CODE = "code"
    const val CARE_PLAN = "care_plan"
    const val TRIP = "trip"
    const val PACK_ITEM = "pack_item"
    const val TRIP_EXPENSE = "trip_expense"
    const val TRIP_DOC = "trip_doc"
    const val MEDICATION = "medication"
    const val MED_INTAKE = "med_intake"
    const val APPOINTMENT = "appointment"
    const val ALBUM = "album"
    const val PHOTO = "photo"
    const val PHOTO_COMMENT = "photo_comment"
    const val COUNTDOWN = "countdown"
    // Automationen
    const val ROUTINE = "routine"
    const val MEMBER_STATUS = "member_status"
    const val ALARM_PIN = "alarm_pin"
    // Periodenkalender (nur Besitzerin und freigegebene Mitglieder)
    const val CYCLE_PERIOD = "cycle_period"
    const val CYCLE_DAY = "cycle_day"
    const val CYCLE_SETTINGS = "cycle_settings"
    // Familienspiele
    const val GAME = "game"
    // 0.18.0 3D-Tierwelt
    const val PET = "pet"
    const val PET_RELATION = "pet_relation"
    const val PET_REQUEST = "pet_request"
    const val PET_PHOTO = "pet_photo"
    const val PET_QUEST = "pet_quest"
    // 0.19.0 Arcade-Bestwerte
    const val ARCADE_SCORE = "arcade_score"
    // Level & Sticker: XP-Einträge schreibt nur der Server
    const val XP_ENTRY = "xp_entry"
    const val HOME_LAYOUT = "home_layout"
    // 0.9.0
    const val SUBSCRIPTION = "subscription"
    const val SIZE_PROFILE = "size_profile"
    const val MEMORY = "memory"
    const val POLL = "poll"
    const val WASTE_SETTINGS = "waste_settings"
    const val WASTE_PICKUP = "waste_pickup"
    const val SMART_DEVICE = "smart_device"
    // 0.10.0
    const val SMART_SCENE = "smart_scene"
    const val SMART_AUTOMATION = "smart_automation"
    const val PANTRY_ITEM = "pantry_item"
    const val DAY_PLAN = "day_plan"
    const val STOP_TIMETABLE = "stop_timetable"
    // 0.13.0 Kindergeräte
    const val GUARD_RULES = "guard_rules"
    const val GUARD_STATUS = "guard_status"
    const val GUARD_REQUEST = "guard_request"
    const val GUARD_COMMAND = "guard_command"
    const val GUARD_SETTINGS = "guard_settings"

    /** Zyklusdaten: privat, auch Eltern sehen sie nur mit Freigabe. */
    val CYCLE: Set<String> by lazy { setOf(CYCLE_PERIOD, CYCLE_DAY, CYCLE_SETTINGS) }

    /** Werden auf dem Server verschlüsselt gespeichert (Codes, Finanzen, Gesundheit – Abschnitt 13). */
    val ENCRYPTED: Set<String> by lazy { setOf(CODE, BOOK_ENTRY, STANDING_ORDER, BUDGET, MEDICATION, MED_INTAKE, APPOINTMENT, EMERGENCY_INFO, CYCLE_PERIOD, CYCLE_DAY, CYCLE_SETTINGS, SUBSCRIPTION, MEMORY) }

    data class Spec<T>(val type: String, val module: Module, val serializer: KSerializer<T>)

    val all: Map<String, Spec<*>> = listOf(
        Spec(EVENT, Module.CALENDAR, EventData.serializer()),
        Spec(TASK, Module.TASKS, TaskData.serializer()),
        Spec(SHOPPING_ITEM, Module.SHOPPING, ShoppingItemData.serializer()),
        Spec(SHOPPING_LIST, Module.SHOPPING, ShoppingListData.serializer()),
        Spec(SHOPPING_TERM, Module.SHOPPING, ShoppingTermData.serializer()),
        Spec(SHOPPING_SUGGESTION, Module.SHOPPING, ShoppingTermData.serializer()),
        Spec(PIN_POST, Module.PINBOARD, PinPostData.serializer()),
        Spec(CHAT, Module.CHAT, ChatData.serializer()),
        Spec(CHAT_MESSAGE, Module.CHAT, ChatMessageData.serializer()),
        Spec(CHAT_READ, Module.CHAT, ChatReadData.serializer()),
        Spec(EMERGENCY_INFO, Module.EMERGENCY, EmergencyInfoData.serializer()),
        Spec(ZONE, Module.MAP, ZoneData.serializer()),
        Spec(RECIPE, Module.MEALS, RecipeData.serializer()),
        Spec(MEAL, Module.MEALS, MealData.serializer()),
        Spec(MEAL_WISH, Module.MEALS, MealWishData.serializer()),
        Spec(TIMETABLE, Module.TIMETABLE, TimetableData.serializer()),
        Spec(TIMETABLE_CHANGE, Module.TIMETABLE, TimetableChangeData.serializer()),
        Spec(ALLOWANCE_ACCOUNT, Module.ALLOWANCE, AllowanceAccountData.serializer()),
        Spec(ALLOWANCE_TX, Module.ALLOWANCE, AllowanceTxData.serializer()),
        Spec(SAVINGS_GOAL, Module.ALLOWANCE, SavingsGoalData.serializer()),
        Spec(WISH, Module.WISHLIST, WishData.serializer()),
        Spec(GIFT_IDEA, Module.BIRTHDAYS, GiftIdeaData.serializer()),
        Spec(RIDE, Module.RIDES, RideData.serializer()),
        Spec(BIRTHDAY_PERSON, Module.BIRTHDAYS, BirthdayPersonData.serializer()),
        Spec(WEATHER_PLACE, Module.WEATHER, WeatherPlaceData.serializer()),
        Spec(BOOK_ENTRY, Module.HOUSEHOLD_BOOK, BookEntryData.serializer()),
        Spec(STANDING_ORDER, Module.HOUSEHOLD_BOOK, StandingOrderData.serializer()),
        Spec(BUDGET, Module.HOUSEHOLD_BOOK, BudgetData.serializer()),
        Spec(CODE, Module.CARDS, CodeData.serializer()),
        Spec(CARE_PLAN, Module.HOLIDAYS, CarePlanData.serializer()),
        Spec(TRIP, Module.TRIPS, TripData.serializer()),
        Spec(PACK_ITEM, Module.TRIPS, PackItemData.serializer()),
        Spec(TRIP_EXPENSE, Module.TRIPS, TripExpenseData.serializer()),
        Spec(TRIP_DOC, Module.TRIPS, TripDocData.serializer()),
        Spec(MEDICATION, Module.MEDICATION, MedicationData.serializer()),
        Spec(MED_INTAKE, Module.MEDICATION, MedIntakeData.serializer()),
        Spec(APPOINTMENT, Module.MEDICATION, AppointmentData.serializer()),
        Spec(ALBUM, Module.GALLERY, AlbumData.serializer()),
        Spec(PHOTO, Module.GALLERY, PhotoData.serializer()),
        Spec(PHOTO_COMMENT, Module.GALLERY, PhotoCommentData.serializer()),
        Spec(COUNTDOWN, Module.COUNTDOWNS, CountdownData.serializer()),
        Spec(ROUTINE, Module.ROUTINES, RoutineData.serializer()),
        Spec(MEMBER_STATUS, Module.MAP, MemberStatusData.serializer()),
        Spec(ALARM_PIN, Module.HOME, AlarmPinData.serializer()),
        Spec(CYCLE_PERIOD, Module.CYCLE, CyclePeriodData.serializer()),
        Spec(CYCLE_DAY, Module.CYCLE, CycleDayData.serializer()),
        Spec(CYCLE_SETTINGS, Module.CYCLE, CycleSettingsData.serializer()),
        Spec(GAME, Module.GAMES, GameData.serializer()),
        Spec(PET, Module.GAMES, PetData.serializer()),
        Spec(PET_RELATION, Module.GAMES, PetRelationData.serializer()),
        Spec(PET_REQUEST, Module.GAMES, PetRequestData.serializer()),
        Spec(PET_PHOTO, Module.GAMES, PetPhotoData.serializer()),
        Spec(PET_QUEST, Module.GAMES, PetQuestData.serializer()),
        Spec(ARCADE_SCORE, Module.GAMES, ArcadeScoreData.serializer()),
        Spec(XP_ENTRY, Module.LEVEL, XpEntryData.serializer()),
        Spec(HOME_LAYOUT, Module.HOME, HomeLayoutData.serializer()),
        Spec(SUBSCRIPTION, Module.SUBSCRIPTIONS, SubscriptionData.serializer()),
        Spec(SIZE_PROFILE, Module.SIZES, SizeProfileData.serializer()),
        Spec(MEMORY, Module.MEMORIES, MemoryData.serializer()),
        Spec(POLL, Module.POLLS, FamilyPollData.serializer()),
        Spec(WASTE_SETTINGS, Module.WASTE, WasteSettingsData.serializer()),
        Spec(WASTE_PICKUP, Module.WASTE, WastePickupData.serializer()),
        Spec(SMART_DEVICE, Module.SMART_HOME, SmartDeviceData.serializer()),
        Spec(SMART_SCENE, Module.SMART_HOME, SmartSceneData.serializer()),
        Spec(SMART_AUTOMATION, Module.SMART_HOME, SmartAutomationData.serializer()),
        Spec(PANTRY_ITEM, Module.PANTRY, PantryItemData.serializer()),
        Spec(DAY_PLAN, Module.DAY_PLANS, DayPlanData.serializer()),
        Spec(STOP_TIMETABLE, Module.DEPARTURES, StopTimetableData.serializer()),
        Spec(GUARD_RULES, Module.GUARD, DeviceRulesData.serializer()),
        Spec(GUARD_STATUS, Module.GUARD, DeviceStatusData.serializer()),
        Spec(GUARD_REQUEST, Module.GUARD, GuardRequestData.serializer()),
        Spec(GUARD_COMMAND, Module.GUARD, GuardCommandData.serializer()),
        Spec(GUARD_SETTINGS, Module.GUARD, GuardSettingsData.serializer()),
    ).associateBy { it.type }

    fun moduleOf(type: String): Module? = all[type]?.module
}

val FamilyJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class EventData(
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val location: String? = null,
    val notes: String? = null,
    val memberIds: List<String> = emptyList(),
    /** Name aus [Recurrence] oder null. */
    val recurrence: String? = null,
    /** Wiederholung endet nach diesem Zeitpunkt (optional). */
    val recurrenceUntil: Long? = null,
    val reminderMinutes: Int? = null,
    /** Sichtbarkeit für Kinder (Abschnitt 3.8). */
    val childVisibility: ChildVisibility = ChildVisibility.FULL,
    /** Abweichende Sichtbarkeit pro Kind (memberId → Stufe). */
    val childVisibilityOverrides: Map<String, ChildVisibility> = emptyMap(),
    val visibilityManuallySet: Boolean = false,
    /** Herkunft bei Import, z. B. "samsung:<kalender-id>". */
    val sourceId: String? = null,
    val externalEventId: String? = null,
    /** Vom Server gesetzt, wenn ein Kind nur „Termin von …“ sehen darf. */
    val busyOnly: Boolean = false,
)

@Serializable
data class TaskData(
    val title: String,
    val dueAt: Long? = null,
    val assigneeId: String? = null,
    val points: Int = 0,
    val doneAt: Long? = null,
    val doneBy: String? = null,
    /** Name aus [Recurrence] oder null. Beim Erledigen legt der Server die nächste Aufgabe an. */
    val recurrence: String? = null,
    /** Reihum-Verteilung: die nächste Aufgabe bekommt das nächste Mitglied dieser Liste. */
    val rotation: List<String> = emptyList(),
    /** Vom Server gesetzt, sobald die Folgeaufgabe angelegt wurde. */
    val nextCreated: Boolean = false,
    /** Bild-Symbol für den Kinder-Modus (z. B. 🪥). */
    val icon: String? = null,
    /** Foto als Erledigt-Nachweis (💡). */
    val proofMediaId: String? = null,
)

@Serializable
data class ShoppingItemData(
    val name: String,
    val category: String? = null,
    val quantity: String? = null,
    val checked: Boolean = false,
    /** Laden (0.10.0), z. B. „Aldi“; null = egal wo. */
    val store: String? = null,
    /** Vom Vorrat angelegt (ID des Vorrats-Eintrags). */
    val pantryId: String? = null,
    /** Liste (0.28.0); null oder unbekannt = Hauptliste. Ältere Apps kennen das Feld nicht, der Server behält es dann bei. */
    val listId: String? = null,
)

@Serializable
data class PinPostData(
    val text: String,
    val pinned: Boolean = false,
    val expiresAt: Long? = null,
    val mediaId: String? = null,
    /** memberId → Emoji */
    val reactions: Map<String, String> = emptyMap(),
)

// ---------------- Chat (Abschnitt 3.6) ----------------

/**
 * Ein Chat. Der Familien-Chat ist virtuell und hat als ID die Familien-ID (alle Mitglieder).
 * Weitere Gruppen und Einzelchats sind Datensätze; nur ihre Mitglieder bekommen sie zu sehen.
 */
@Serializable
data class ChatData(
    val name: String? = null,
    val memberIds: List<String>,
    val direct: Boolean = false,
)

@Serializable
enum class MediaKind { IMAGE, AUDIO, VIDEO, FILE }

@Serializable
data class PollData(
    val question: String,
    val options: List<String>,
    val multiple: Boolean = false,
    val closesAt: Long? = null,
)

@Serializable
data class ChatMessageData(
    val chatId: String,
    val text: String = "",
    val mediaId: String? = null,
    val mediaKind: MediaKind? = null,
    val mediaName: String? = null,
    val durationMs: Long? = null,
    val replyToId: String? = null,
    val poll: PollData? = null,
    /** memberId → gewählte Antwort-Indizes */
    val votes: Map<String, List<Int>> = emptyMap(),
    /** memberId → Emoji */
    val reactions: Map<String, String> = emptyMap(),
    /** Vom Server beim Anlegen gesetzt. */
    val sentAt: Long = 0,
    val editedAt: Long? = null,
    val deletedForAll: Boolean = false,
) {
    companion object {
        const val EDIT_WINDOW_MS = 15 * 60_000L
    }
}

/** Lesestand eines Mitglieds in einem Chat (für Häkchen „gelesen“). ID = [ChatReadData.idFor]. */
@Serializable
data class ChatReadData(val chatId: String, val memberId: String, val readUntil: Long) {
    companion object {
        fun idFor(chatId: String, memberId: String): String =
            java.util.UUID.nameUUIDFromBytes("read:$chatId:$memberId".toByteArray()).toString()
    }
}

// ---------------- Notfall-Infos ----------------

@Serializable
data class EmergencyContact(val name: String, val phone: String, val relation: String? = null)

@Serializable
data class EmergencyInfoData(
    val memberId: String,
    val bloodType: String? = null,
    val allergies: String? = null,
    val medications: String? = null,
    val conditions: String? = null,
    val doctors: List<EmergencyContact> = emptyList(),
    val contacts: List<EmergencyContact> = emptyList(),
    val insurance: String? = null,
    val notes: String? = null,
) {
    companion object {
        fun idFor(memberId: String): String = java.util.UUID.nameUUIDFromBytes("emergency:$memberId".toByteArray()).toString()
    }
}

// ---------------- Wiederholungen ----------------

@Serializable
enum class Recurrence { DAILY, WEEKLY, BIWEEKLY, MONTHLY, YEARLY }

object Recurrences {
    fun parse(value: String?): Recurrence? = value?.let { v -> Recurrence.entries.firstOrNull { it.name == v } }

    /** Nächster Zeitpunkt nach [millis] in der Zeitzone [zone]. */
    fun next(millis: Long, rule: Recurrence, zone: java.time.ZoneId): Long {
        val t = java.time.Instant.ofEpochMilli(millis).atZone(zone)
        val n = when (rule) {
            Recurrence.DAILY -> t.plusDays(1)
            Recurrence.WEEKLY -> t.plusWeeks(1)
            Recurrence.BIWEEKLY -> t.plusWeeks(2)
            Recurrence.MONTHLY -> t.plusMonths(1)
            Recurrence.YEARLY -> t.plusYears(1)
        }
        return n.toInstant().toEpochMilli()
    }

    /** Alle Beginn-Zeitpunkte eines Termins, die den Zeitraum [from, to) berühren (höchstens 500). */
    fun occurrences(start: Long, end: Long, rule: Recurrence?, until: Long?, from: Long, to: Long, zone: java.time.ZoneId): List<Long> {
        val duration = (end - start).coerceAtLeast(0)
        if (rule == null) return if (start < to && start + duration >= from) listOf(start) else emptyList()
        val out = mutableListOf<Long>()
        var s = start
        var guard = 0
        while (s < to && guard++ < 5000) {
            if (until != null && s > until) break
            if (s + duration >= from) out += s
            if (out.size >= 500) break
            s = next(s, rule, zone)
        }
        return out
    }
}

object WeatherTips {
    /** Kleidungstipp für Kinder aus Tageswerten (WMO-Wettercode). */
    fun tip(minTemp: Double, maxTemp: Double, rainProbability: Int, weatherCode: Int): String = when {
        weatherCode in 71..77 || weatherCode in 85..86 -> "Schnee! Winterjacke, Mütze und Handschuhe."
        weatherCode >= 95 -> "Gewitter möglich – lieber drinnen bleiben."
        rainProbability >= 50 || weatherCode in 51..67 || weatherCode in 80..82 -> "Regenjacke anziehen!"
        maxTemp < 5 -> "Sehr kalt: Winterjacke, Mütze und Handschuhe."
        maxTemp < 12 -> "Warme Jacke anziehen."
        maxTemp < 18 -> "Pulli oder leichte Jacke."
        maxTemp >= 27 -> "Heiß: Sonnencreme, Kappe und viel trinken!"
        else -> "T-Shirt-Wetter."
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Sonnig"
        1, 2 -> "Leicht bewölkt"
        3 -> "Bewölkt"
        45, 48 -> "Nebel"
        in 51..57 -> "Nieselregen"
        in 61..67 -> "Regen"
        in 71..77 -> "Schnee"
        in 80..82 -> "Regenschauer"
        85, 86 -> "Schneeschauer"
        in 95..99 -> "Gewitter"
        else -> "Wechselhaft"
    }
}
