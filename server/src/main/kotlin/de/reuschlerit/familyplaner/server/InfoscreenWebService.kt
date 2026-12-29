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
    private val mapStyle: String,
    private val clock: AppClock,
    /** Smart-Home-Zustand für die Kachel (null = nicht eingerichtet bzw. kein Recht). */
    private val smartHome: suspend (Caller) -> SmartHomeStatus? = { null },
    /** Feiertage (für Sonntagsfahrplan), 0.10.0. */
    private val publicHolidays: (FamilyDto, LocalDate) -> Set<LocalDate> = { _, _ -> emptySet() },
    /** Letzter Befehl „Display aus/an“ und sein Zeitpunkt, 0.19.7. */
    private val screenCommand: (Caller) -> Pair<Boolean, Long>? = { null },
) {
    private class Cached(val at: Long, val seq: Long, val view: InfoscreenView)
    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun view(caller: Caller): InfoscreenView {
        device(caller)
        val now = clock.now()
        val seq = sync.latestSeq()
        val v = cache[caller.deviceId]?.takeIf { it.seq == seq && now - it.at < 60_000 }?.view
            ?: build(caller, now).also { cache[caller.deviceId] = Cached(now, seq, it) }
        // 0.19.7: Display aus/an gehört nicht zu den Familiendaten und darf deshalb nicht aus dem Zwischenspeicher kommen
        val (off, at) = screenCommand(caller) ?: return v
        return v.copy(screenOff = off, screenOffAt = at)
    }

    /** Alle Einträge, die dieses Gerät sehen darf (wie beim Abgleich des Tablets). */
    private fun live(caller: Caller): Collection<RecordDto> {
        val records = mutableListOf<RecordDto>()
        var since = 0L
        do {
            val page = sync.pull(caller, since, 1000)
            records += page.records
            since = page.latestSeq
        } while (page.hasMore)
        return records.filter { !it.deleted && it.data != null }.associateBy { it.id }.values
    }

    private fun device(caller: Caller) {
        if (caller.role != Role.DEVICE) throw ApiException(HttpStatusCode.Forbidden, "forbidden", "Nur für Infoscreens. Bitte im Browser mit einem Infoscreen-Code anmelden.")
    }

    private fun options(caller: Caller, live: Collection<RecordDto>, key: String): Pair<InfoscreenConfig, InfoCardOptions> {
        val layout = live.filter { it.type == RecordTypes.HOME_LAYOUT }
            .mapNotNull { runCatching { FamilyJson.decodeFromJsonElement(HomeLayoutData.serializer(), it.data!!) }.getOrNull() }
            .firstOrNull { it.memberId == caller.memberId }
        val cfg = layout?.info ?: InfoscreenConfig()
        if (key !in HomeLayouts.infoCards(layout)) throw forbidden("Diese Kachel ist auf dem Infoscreen ausgeblendet.")
        return cfg to cfg.card(key)
    }

    private fun save(caller: Caller, id: String, type: String, data: kotlinx.serialization.json.JsonElement) {
        val r = sync.push(caller, PushRequest(listOf(PushChange(id, type, data)))).results.single()
        if (!r.accepted) throw forbidden(r.error ?: "Keine Berechtigung")
        cache.remove(caller.deviceId)
    }

    /** Aufgabe abhaken (nur wenn „Bedienen erlaubt“ an ist und der Infoscreen Aufgaben bearbeiten darf). */
    fun checkTask(caller: Caller, id: String) {
        device(caller)
        val live = live(caller)
        if (!options(caller, live, "tasks").second.interact) throw forbidden("Abhaken ist für diesen Infoscreen nicht freigegeben.")
        val rec = live.firstOrNull { it.id == id && it.type == RecordTypes.TASK } ?: throw notFound("Aufgabe nicht gefunden.")
        val t = FamilyJson.decodeFromJsonElement(TaskData.serializer(), rec.data!!)
        if (t.doneAt != null) return
        save(caller, id, RecordTypes.TASK, FamilyJson.encodeToJsonElement(TaskData.serializer(), t.copy(doneAt = clock.now(), doneBy = caller.memberId)))
    }

    fun checkShopping(caller: Caller, id: String) {
        device(caller)
        val live = live(caller)
        if (!options(caller, live, "shopping").second.interact) throw forbidden("Abhaken ist für diesen Infoscreen nicht freigegeben.")
        val rec = live.firstOrNull { it.id == id && it.type == RecordTypes.SHOPPING_ITEM } ?: throw notFound("Eintrag nicht gefunden.")
        val s = FamilyJson.decodeFromJsonElement(ShoppingItemData.serializer(), rec.data!!)
        if (s.checked) return
        save(caller, id, RecordTypes.SHOPPING_ITEM, FamilyJson.encodeToJsonElement(ShoppingItemData.serializer(), s.copy(checked = true)))
    }

    /** Schritt im Tagesablauf an- oder abhaken (nur mit „Abhaken erlauben“ bei der Kachel). */
    fun toggleDayPlan(caller: Caller, id: String, stepId: String) {
        device(caller)
        val live = live(caller)
        val (cfg, o) = options(caller, live, "dayplan")
        if (!o.interact) throw forbidden("Abhaken ist für diesen Infoscreen nicht freigegeben.")
        val rec = live.firstOrNull { it.id == id && it.type == RecordTypes.DAY_PLAN } ?: throw notFound("Tagesablauf nicht gefunden.")
        val p = FamilyJson.decodeFromJsonElement(DayPlanData.serializer(), rec.data!!)
        if (cfg.forMemberId != null && p.memberId != cfg.forMemberId) throw forbidden()
        if (p.steps.none { it.id == stepId }) throw notFound("Schritt nicht gefunden.")
        val zone = runCatching { ZoneId.of(family.family(caller).timezone) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
        save(caller, id, RecordTypes.DAY_PLAN, FamilyJson.encodeToJsonElement(DayPlanData.serializer(), DayPlans.toggle(p, today, stepId)))
    }

    fun addShopping(caller: Caller, name: String) {
        device(caller)
        val n = name.trim().take(200)
        if (n.isEmpty()) throw badRequest("name", "Bitte etwas eingeben.")
        if (!options(caller, live(caller), "shopping").second.interact) throw forbidden("Ergänzen ist für diesen Infoscreen nicht freigegeben.")
        save(caller, java.util.UUID.randomUUID().toString(), RecordTypes.SHOPPING_ITEM,
            FamilyJson.encodeToJsonElement(ShoppingItemData.serializer(), ShoppingItemData(n, category = ShoppingCategories.guess(n))))
    }

    private suspend fun build(caller: Caller, now: Long): InfoscreenView {
        val fam = family.family(caller)
        val zone = runCatching { ZoneId.of(fam.timezone) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

        val live = live(caller)
        fun <T> typed(type: String, s: KSerializer<T>): List<Pair<RecordDto, T>> =
            live.filter { it.type == type }.mapNotNull { r -> runCatching { r to FamilyJson.decodeFromJsonElement(s, r.data!!) }.getOrNull() }

        val layout = typed(RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer()).firstOrNull { it.second.memberId == caller.memberId }?.second
        val cfg = layout?.info ?: InfoscreenConfig()
        val perms = family.permissionsOf(caller.memberId, caller.role)
        fun sees(m: Module) = (perms[m] ?: PermissionLevel.NONE) != PermissionLevel.NONE
        fun writes(m: Module) = perms[m] == PermissionLevel.WRITE
        val allCards = HomeLayouts.infoCards(layout)
        // Wie am Tablet: Kacheln ohne Recht für den Bereich bleiben weg
        val cards = allCards.filter { key ->
            when (key) {
                "clock" -> false
                "today", "week" -> sees(Module.CALENDAR)
                "tasks" -> sees(Module.TASKS)
                "meals" -> sees(Module.MEALS)
                "shopping" -> sees(Module.SHOPPING)
                "pins" -> sees(Module.PINBOARD)
                "members", "map" -> sees(Module.MAP)
                "timetable" -> sees(Module.TIMETABLE)
                "calls" -> sees(Module.CALLS)
                "dayplan" -> sees(Module.DAY_PLANS)
                else -> InfoApps.moduleOf(key)?.let { sees(it) } ?: true
            }
        }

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

        val tasks = typed(RecordTypes.TASK, TaskData.serializer())
            .filter { it.second.doneAt == null && (pid == null || it.second.assigneeId == pid) }
            .sortedBy { it.second.dueAt ?: Long.MAX_VALUE }.take(max).map { (r, t) -> WebTask(r.id, t.title, t.dueAt, t.assigneeId) }

        val meals = typed(RecordTypes.MEAL, MealData.serializer()).map { it.second }
        val mealDays = listOf(today to "Heute", today.plusDays(1) to "Morgen").map { (d, label) ->
            WebMealDay(label, meals.filter { it.date == d.toString() }.sortedBy { it.slot.ordinal }
                .map { WebMeal(it.slot.label, it.title, it.emoji, it.imageMediaId) })
        }

        // Alle Listen zusammen; der Name steht nur dabei, wenn der Eintrag nicht auf der Hauptliste ist (0.28.0)
        val shopLists = typed(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer()).associate { (r, l) -> r.id to l.name } - ShoppingListData.defaultId(caller.familyId)
        val shopping = typed(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer())
            .filter { !it.second.checked }.sortedBy { it.first.updatedAt }.map { (r, s) -> WebShopping(r.id, s.name, s.quantity, s.listId?.let { shopLists[it] }) }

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

        val appModules = cards.mapNotNull { InfoApps.moduleOf(it) }
        val appCards = if (appModules.isEmpty()) emptyList() else {
            fun <T> data(type: String, s: KSerializer<T>) = typed(type, s).map { it.second }
            val input = InfoAppInput(
                members = members,
                countdowns = data(RecordTypes.COUNTDOWN, CountdownData.serializer()),
                birthdayPeople = data(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer()),
                trips = data(RecordTypes.TRIP, TripData.serializer()),
                rides = data(RecordTypes.RIDE, RideData.serializer()),
                wishes = data(RecordTypes.WISH, WishData.serializer()),
                pickups = data(RecordTypes.WASTE_PICKUP, WastePickupData.serializer()),
                wasteSettings = data(RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer()).firstOrNull(),
                polls = typed(RecordTypes.POLL, FamilyPollData.serializer()).sortedBy { it.first.updatedAt }.map { it.second },
                memories = data(RecordTypes.MEMORY, MemoryData.serializer()),
                sizes = data(RecordTypes.SIZE_PROFILE, SizeProfileData.serializer()),
                emergency = data(RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer()),
                medications = data(RecordTypes.MEDICATION, MedicationData.serializer()),
                photos = typed(RecordTypes.PHOTO, PhotoData.serializer()).sortedByDescending { it.second.takenAt ?: it.first.updatedAt }.map { it.second },
                smart = if (Module.SMART_HOME in appModules) runCatching { smartHome(caller) }.getOrNull() else null,
                scenes = typed(RecordTypes.SMART_SCENE, SmartSceneData.serializer()).map { it.first.id to it.second },
                pantry = data(RecordTypes.PANTRY_ITEM, PantryItemData.serializer()),
                stops = data(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer()),
                holidays = if (Module.DEPARTURES in appModules) runCatching { publicHolidays(fam, today) }.getOrDefault(emptySet()) else emptySet(),
                wastePlace = cfg.card(InfoApps.key(Module.WASTE)).place,
                forMemberId = pid,
            )
            appModules.map { InfoApps.build(it, input, today, now, zone, max) }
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
            mapStyle = mapStyle.takeIf { cfg.mapMode != "SIMPLE" },
            home = if (fam.latitude != null && fam.longitude != null) WebLocation("", fam.latitude!!, fam.longitude!!, now) else null,
            canCheckTasks = cfg.card("tasks").interact && writes(Module.TASKS),
            canEditShopping = cfg.card("shopping").interact && writes(Module.SHOPPING),
            callTargets = if ("calls" in cards) members.filter { it.id != pid }.map { it.id } else emptyList(),
            appCards = appCards,
            dayPlans = if ("dayplan" in cards) DayPlanView.build(typed(RecordTypes.DAY_PLAN, DayPlanData.serializer()).map { it.first.id to it.second },
                Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime(), pid) else emptyList(),
            canCheckDayPlans = cfg.card("dayplan").interact && writes(Module.DAY_PLANS),
            generatedAt = now,
        )
    }
}
