package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Infoscreen im Browser: berechnet die Ansicht für ein Infoscreen-Gerät (Rolle DEVICE) aus den Einträgen,
 * die dieses Gerät sehen darf. Kurz zwischengespeichert, damit viele Browser den Server nicht belasten.
 */
class InfoscreenWebService(
    private val family: FamilyService,
    private val sync: SyncService,
    private val locations: LocationService,
    private val weather: suspend (FamilyDto) -> WeatherResponse?,
    private val mapTiles: String?,
    private val mapAttribution: String?,
    private val clock: AppClock,
) {
    private class Cached(val at: Long, val seq: Long, val view: InfoscreenView)
    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun view(caller: Caller): InfoscreenView {
        if (caller.role != Role.DEVICE) throw ApiException(HttpStatusCode.Forbidden, "forbidden", "Nur für Infoscreens. Bitte im Browser mit einem Infoscreen-Code anmelden.")
        val now = clock.now()
        val seq = sync.latestSeq()
        cache[caller.deviceId]?.let { if (it.seq == seq && now - it.at < 60_000) return it.view }
        val v = build(caller, now)
        cache[caller.deviceId] = Cached(now, seq, v)
        return v
    }

    private suspend fun build(caller: Caller, now: Long): InfoscreenView {
        val fam = family.family(caller)
        val zone = runCatching { ZoneId.of(fam.timezone) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

        // Alle Einträge, die dieses Gerät sehen darf (wie beim Abgleich des Tablets)
        val records = mutableListOf<RecordDto>()
        var since = 0L
        do {
            val page = sync.pull(caller, since, 1000)
            records += page.records
            since = page.latestSeq
        } while (page.hasMore)
        val live = records.filter { !it.deleted && it.data != null }.associateBy { it.id }.values
        fun <T> typed(type: String, s: KSerializer<T>): List<Pair<RecordDto, T>> =
            live.filter { it.type == type }.mapNotNull { r -> runCatching { r to FamilyJson.decodeFromJsonElement(s, r.data!!) }.getOrNull() }

        val layout = typed(RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer()).firstOrNull { it.second.memberId == caller.memberId }?.second
        val cfg = layout?.info ?: InfoscreenConfig()
        val allCards = HomeLayouts.infoCards(layout)
        val cards = allCards.filter { it != "clock" && it != "calls" && it != "apps" }

        val members = family.members(caller, includeDevices = false)
        val pid = cfg.forMemberId?.takeIf { id -> members.any { it.id == id } }
        val people = if (pid != null) members.filter { it.id == pid } else members
        fun forPerson(ids: List<String>) = pid == null || ids.isEmpty() || pid in ids
        val max = cfg.maxItems

        val events = typed(RecordTypes.EVENT, EventData.serializer()).map { it.second }
        fun expand(from: LocalDate, toEx: LocalDate): List<EventData> {
            val f = from.atStartOfDay(zone).toInstant().toEpochMilli()
            val t = toEx.atStartOfDay(zone).toInstant().toEpochMilli()
            return events.flatMap { ev ->
                val d = ev.end - ev.start
                Recurrences.occurrences(ev.start, ev.end, Recurrences.parse(ev.recurrence), ev.recurrenceUntil, f, t, zone)
                    .map { st -> ev.copy(start = st, end = st + d) }
            }
        }
        fun spans(e: EventData, day: LocalDate): Boolean {
            val s = Instant.ofEpochMilli(e.start).atZone(zone).toLocalDate()
            val en = Instant.ofEpochMilli(if (e.end > e.start) e.end - 1 else e.end).atZone(zone).toLocalDate()
            return !day.isBefore(s) && !day.isAfter(en)
        }
        fun web(e: EventData) = WebEvent(e.title, e.start, e.end, e.allDay, e.memberIds, e.location)
        val todayEvents = expand(today.minusDays(31), today.plusDays(1)).filter { spans(it, today) && forPerson(it.memberIds) }
            .sortedWith(compareBy({ !it.allDay }, { it.start })).take(max).map(::web)
        val weekEvents = expand(today.plusDays(1), today.plusDays(8)).filter { forPerson(it.memberIds) }.sortedBy { it.start }.take(max).map(::web)

        val tasks = typed(RecordTypes.TASK, TaskData.serializer()).map { it.second }
            .filter { it.doneAt == null && (pid == null || it.assigneeId == pid) }
            .sortedBy { it.dueAt ?: Long.MAX_VALUE }.take(max).map { WebTask(it.title, it.dueAt, it.assigneeId) }

        val meals = typed(RecordTypes.MEAL, MealData.serializer()).map { it.second }
        val mealDays = listOf(today to "Heute", today.plusDays(1) to "Morgen").map { (d, label) ->
            WebMealDay(label, meals.filter { it.date == d.toString() }.sortedBy { it.slot.ordinal }
                .map { WebMeal(it.slot.label, it.title, it.emoji, it.imageMediaId) })
        }

        val shopping = typed(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).map { it.second }
            .filter { !it.checked }.map { WebShopping(it.name, it.quantity) }

        val pins = typed(RecordTypes.PIN_POST, PinPostData.serializer())
            .filter { it.second.expiresAt == null || it.second.expiresAt!! > now }
            .sortedWith(compareBy({ !it.second.pinned }, { -it.first.updatedAt })).take(max)
            .map { WebPin(it.second.text, it.second.pinned, it.second.mediaId) }

        val needsLocations = "members" in cards || "map" in cards
        val locs = if (needsLocations) runCatching { locations.latest(caller) }.getOrDefault(emptyList()) else emptyList()
        val statuses = typed(RecordTypes.MEMBER_STATUS, MemberStatusData.serializer()).map { it.second }
        val whereIs = people.map { m ->
            val st = WhereIs.effective(m.id, statuses, locs, now)
            WebWhere(m.id, st?.emoji, st?.text)
        }

        val changes = typed(RecordTypes.TIMETABLE_CHANGE, TimetableChangeData.serializer()).map { it.second }
        fun hm(min: Int) = "%d:%02d".format(min / 60, min % 60)
        val timetable = typed(RecordTypes.TIMETABLE, TimetableData.serializer()).map { it.second }
            .filter { pid == null || it.memberId == pid }
            .mapNotNull { t ->
                val lessons = Timetables.lessonsOn(t, changes.filter { it.memberId == t.memberId }, today)
                if (lessons.isEmpty()) null else WebTimetable(t.memberId, lessons.map { l ->
                    // wie in der App: Vertretung statt Fach, Ausfall durchgestrichen
                    val cancelled = l.change?.cancelled == true
                    val meta = listOfNotNull(
                        if (cancelled) "fällt aus" else l.change?.substitute?.let { "Vertretung statt ${l.lesson.subject}" },
                        (l.change?.room ?: l.lesson.room)?.let { "Raum $it" }, l.lesson.teacher, l.change?.note,
                    ).joinToString(" · ")
                    WebLesson(l.period + 1, l.time?.let { hm(it.start) }, l.change?.substitute?.takeIf { !cancelled } ?: l.lesson.subject, meta, cancelled)
                })
            }

        val mapLocs = if ("map" in cards) locs.filter { l -> people.any { it.id == l.memberId } }.map { WebLocation(it.memberId, it.lat, it.lon, it.at) } else emptyList()
        val wx = if ("weather" in cards) runCatching { weather(fam) }.getOrNull() else null

        return InfoscreenView(
            familyName = fam.name,
            title = cfg.title.ifBlank { members.firstOrNull { it.id == pid }?.let { "Für ${it.name}" } ?: fam.name },
            config = cfg,
            cards = cards,
            showClock = "clock" in allCards,
            timezone = zone.id,
            members = members.map { WebMember(it.id, it.name, it.color, it.avatarMediaId) },
            weather = wx,
            today = todayEvents, week = weekEvents, tasks = tasks, meals = mealDays, shopping = shopping, pins = pins,
            whereIs = whereIs, timetable = timetable, locations = mapLocs,
            mapTiles = mapTiles, mapAttribution = mapAttribution,
            generatedAt = now,
        )
    }
}
