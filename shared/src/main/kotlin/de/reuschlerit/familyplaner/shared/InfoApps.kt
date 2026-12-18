package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Bereichs-Kacheln am Infoscreen (0.9.4): jeder Bereich der App als eigene Kachel („app:WASTE“ …) statt der
 * früheren Sammelkachel „Weitere Bereiche“. Der Inhalt wird hier einmal berechnet – vom Tablet aus seinen
 * lokalen Daten und vom Server für den Browser-Infoscreen –, damit beide dasselbe zeigen.
 */
@Serializable
data class InfoLine(
    val icon: String,
    val text: String,
    val detail: String? = null,
    /** Farbe des Symbols (z. B. Mülltonne), ARGB. */
    val color: Long? = null,
    /** Bild statt Symbol (Galerie, Kindermund-Foto). */
    val mediaId: String? = null,
    /** Smart-Home: Entität zum Schalten und aktueller Zustand. */
    val id: String? = null,
    val on: Boolean? = null,
    val canSwitch: Boolean = false,
    /** Hervorheben (heute, morgen, bald). */
    val highlight: Boolean = false,
)

@Serializable
data class InfoAppCard(val module: Module, val title: String, val icon: String, val lines: List<InfoLine>, val empty: String)

/** Rohdaten für die Bereichs-Kacheln. Was fehlt, bleibt leer. */
data class InfoAppInput(
    val members: List<MemberDto> = emptyList(),
    val countdowns: List<CountdownData> = emptyList(),
    val birthdayPeople: List<BirthdayPersonData> = emptyList(),
    val trips: List<TripData> = emptyList(),
    val rides: List<RideData> = emptyList(),
    val wishes: List<WishData> = emptyList(),
    val pickups: List<WastePickupData> = emptyList(),
    val wasteSettings: WasteSettingsData? = null,
    val polls: List<FamilyPollData> = emptyList(),
    val memories: List<MemoryData> = emptyList(),
    val sizes: List<SizeProfileData> = emptyList(),
    val emergency: List<EmergencyInfoData> = emptyList(),
    val medications: List<MedicationData> = emptyList(),
    /** Neueste zuerst. */
    val photos: List<PhotoData> = emptyList(),
    val smart: SmartHomeStatus? = null,
    val scenes: List<Pair<String, SmartSceneData>> = emptyList(),
    val pantry: List<PantryItemData> = emptyList(),
    val stops: List<StopTimetableData> = emptyList(),
    val holidays: Set<LocalDate> = emptySet(),
    /** Müllabfuhr: nur dieser Wohnort (null = alle). */
    val wastePlace: String? = null,
    /** Infoscreen für eine Person (null = ganze Familie). */
    val forMemberId: String? = null,
)

object InfoApps {
    const val PREFIX = "app:"

    /** Bereiche, die es als eigene Kachel gibt: Bereich → Titel, Symbol. Privates und Geld der Eltern nie. */
    val ALL: List<Triple<Module, String, String>> = listOf(
        Triple(Module.WASTE, "Müllabfuhr", "🗑️"),
        Triple(Module.COUNTDOWNS, "Countdowns", "⏳"),
        Triple(Module.BIRTHDAYS, "Geburtstage", "🎂"),
        Triple(Module.POLLS, "Familienrat", "🗳️"),
        Triple(Module.MEMORIES, "Kindermund", "💬"),
        Triple(Module.SMART_HOME, "Smart-Home", "🔌"),
        Triple(Module.DEPARTURES, "Abfahrten", "🚌"),
        Triple(Module.PANTRY, "Vorrat", "🥫"),
        Triple(Module.RIDES, "Fahrdienst", "🚗"),
        Triple(Module.TRIPS, "Urlaub", "🧳"),
        Triple(Module.SIZES, "Kleidergrößen", "👕"),
        Triple(Module.WISHLIST, "Wunschzettel", "🎁"),
        Triple(Module.GALLERY, "Galerie", "🖼️"),
        Triple(Module.MEDICATION, "Medikamente", "💊"),
        Triple(Module.EMERGENCY, "Notfall-Infos", "🆘"),
        Triple(Module.ALLOWANCE, "Taschengeld", "💶"),
        Triple(Module.HOLIDAYS, "Ferien & Betreuung", "🏖️"),
        Triple(Module.CALENDAR, "Kalender", "📅"),
        Triple(Module.TASKS, "Aufgaben", "✅"),
        Triple(Module.SHOPPING, "Einkaufsliste", "🛒"),
        Triple(Module.MEALS, "Essensplan", "🍽️"),
        Triple(Module.TIMETABLE, "Stundenplan", "🏫"),
        Triple(Module.PINBOARD, "Pinnwand", "📌"),
        Triple(Module.WEATHER, "Wetter", "🌤️"),
    )

    val MODULES: List<Module> = ALL.map { it.first }

    fun key(m: Module) = PREFIX + m.name
    fun moduleOf(key: String): Module? =
        if (key.startsWith(PREFIX)) MODULES.firstOrNull { it.name == key.removePrefix(PREFIX) } else null
    fun title(m: Module) = ALL.firstOrNull { it.first == m }?.second ?: m.name
    fun icon(m: Module) = ALL.firstOrNull { it.first == m }?.third ?: "📁"

    private val DE = Locale.GERMANY
    private val dm = DateTimeFormatter.ofPattern("d.M.", DE)
    private val wd = DateTimeFormatter.ofPattern("EE d.M.", DE)
    private val hm = DateTimeFormatter.ofPattern("HH:mm", DE)

    private fun day(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
        0L -> "Heute"
        1L -> "Morgen"
        else -> d.format(wd)
    }

    private fun inDays(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) {
        0L -> "heute"
        1L -> "morgen"
        else -> "in $n Tagen"
    }

    private fun String.date(): LocalDate? = runCatching { LocalDate.parse(this) }.getOrNull()

    /** Inhalt der Kachel für [module]. Bereiche ohne eigene Vorschau liefern keine Zeilen (Tablet: zum Öffnen antippen). */
    fun build(module: Module, input: InfoAppInput, today: LocalDate, now: Long, zone: ZoneId, max: Int = 8): InfoAppCard {
        val names = input.members.associate { it.id to it.name }
        val pid = input.forMemberId
        fun mine(ids: Collection<String>) = pid == null || ids.isEmpty() || pid in ids
        val lines: List<InfoLine> = when (module) {
            Module.WASTE -> {
                val s = input.wasteSettings ?: WasteSettingsData()
                val several = Waste.places(s).size > 1 && input.wastePlace == null
                input.pickups.filter { input.wastePlace == null || (it.placeId ?: Waste.MAIN) == input.wastePlace }
                    .mapNotNull { p -> p.date.date()?.let { it to p } }
                    .filter { !it.first.isBefore(today) }.sortedBy { it.first }.take(max)
                    .map { (d, p) ->
                        val who = Waste.responsibleFor(s, p, d)?.let { names[it] }
                        val where = if (several) Waste.place(s, p.placeId)?.name else null
                        InfoLine("🗑️", p.title, listOfNotNull(day(d, today), where, who?.let { "$it stellt raus" }).joinToString(" · "),
                            color = p.kind.color, highlight = ChronoUnit.DAYS.between(today, d) <= 1)
                    }
            }
            Module.COUNTDOWNS -> {
                val own = input.countdowns.mapNotNull { c -> c.date.date()?.let { CountdownItem(c.title, it, c.emoji, false) } }
                val bdays = birthdays(input).map { (name, info) -> name to info }
                (own + Countdowns.auto(today, emptyList(), input.trips, bdays))
                    .filter { !it.date.isBefore(today) }.distinctBy { it.title to it.date }.sortedBy { it.date }.take(max)
                    .map { InfoLine(it.emoji, it.title, Countdowns.label(it.date, today, child = false), highlight = it.date == today) }
            }
            Module.BIRTHDAYS -> birthdays(input)
                .map { (name, info) -> Triple(name, info, Birthdays.next(info, today)) }
                .sortedBy { it.third }.take(max)
                .map { (name, info, next) ->
                    val age = info.year?.let { next.year - it }
                    InfoLine("🎂", name, listOfNotNull(next.format(dm), inDays(next, today), age?.let { "wird $it" }).joinToString(" · "),
                        highlight = ChronoUnit.DAYS.between(today, next) <= 7)
                }
            Module.POLLS -> {
                val open = input.polls.filter { FamilyPolls.isOpen(it, now) }
                val closed = input.polls.filter { !FamilyPolls.isOpen(it, now) }.takeLast(2)
                (open.map { p ->
                    val counts = FamilyPolls.counts(p)
                    val result = if (p.hideResultsUntilVoted) "${p.votes.size} Stimme(n) – in der App abstimmen"
                    else p.options.mapIndexed { i, o -> "$o ${counts[i]}" }.joinToString(" · ")
                    InfoLine(p.emoji, p.question, result, highlight = true)
                } + closed.map { p ->
                    val w = FamilyPolls.winners(p).map { p.options[it] }
                    InfoLine("🏆", p.question, if (w.isEmpty()) "beendet" else "Ergebnis: " + w.joinToString(" / "))
                }).take(max)
            }
            Module.MEMORIES -> input.memories
                .filter { (it.kind == MemoryKind.QUOTE || it.kind == MemoryKind.PHOTO) && !it.locked }
                .filter { mine(listOfNotNull(it.forMemberId)) }
                .sortedByDescending { it.date }.take(max)
                .map { m ->
                    val who = listOfNotNull(names[m.forMemberId], m.context).joinToString(", ")
                    InfoLine(if (m.kind == MemoryKind.QUOTE) "💬" else "📷", if (m.kind == MemoryKind.QUOTE) "„${m.text}“" else m.text,
                        who.ifEmpty { null }, mediaId = m.mediaId.takeIf { m.kind == MemoryKind.PHOTO })
                }
            Module.DEPARTURES -> {
                val t = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
                val several = input.stops.size > 1
                Departures.next(input.stops, t, input.holidays, max).map { d ->
                    val mins = Departures.inMinutes(d, t)
                    InfoLine(d.emoji, "${d.line} → ${d.direction}", listOfNotNull(
                        d.at.format(hm) + if (d.at.toLocalDate() != today) " (morgen)" else "",
                        if (mins <= 60) "in $mins Min." else null, if (several) d.stop else null,
                    ).joinToString(" · "), highlight = mins in 0..10)
                }
            }
            Module.PANTRY -> {
                val soon = Pantry.expiring(input.pantry, today, 3).map { p ->
                    val left = Pantry.daysLeft(p, today) ?: 0
                    InfoLine("⏰", p.name, listOfNotNull(when { left < 0 -> "abgelaufen"; left == 0L -> "läuft heute ab"; left == 1L -> "läuft morgen ab"; else -> "noch $left Tage" },
                        p.place).joinToString(" · "), highlight = left <= 1)
                }
                val empty = input.pantry.filter { Pantry.isLow(it) }.map { p ->
                    InfoLine("🛒", p.name, if (p.quantity <= 0) "leer" + (if (p.onShoppingList) " · steht auf der Einkaufsliste" else "") else "nur noch ${p.quantity}")
                }
                (soon + empty).take(max)
            }
            Module.SMART_HOME -> input.scenes.filter { it.second.kidsMayRun }.take(4).map { (id, sc) ->
                InfoLine(sc.emoji, sc.name, "Szene", id = "scene:$id", on = false, canSwitch = true)
            } + input.smart?.devices.orEmpty().take(max * 2).map { d ->
                val on = SmartHome.isOn(d.state)
                val off = d.state == "unavailable" || d.state == "unknown"
                InfoLine(d.emoji, d.name, listOfNotNull(if (off) "nicht erreichbar" else if (on) "an" else "aus", d.power).joinToString(" · "),
                    id = d.entityId, on = on, canSwitch = d.canSwitch && !off)
            }
            Module.RIDES -> input.rides.filter { !it.weekly && it.at >= now - 3_600_000 && it.at <= now + 7 * 86_400_000L && mine(it.childIds) }
                .sortedBy { it.at }.take(max).map { r ->
                    val t = Instant.ofEpochMilli(r.at).atZone(zone)
                    InfoLine("🚗", r.destination, listOfNotNull(
                        day(t.toLocalDate(), today) + " " + t.format(hm),
                        r.childIds.mapNotNull { names[it] }.joinToString(", ").ifEmpty { null },
                        r.driverId?.let { names[it] }?.let { "fährt: $it" } ?: "Fahrer gesucht",
                    ).joinToString(" · "), highlight = r.driverId == null)
                }
            Module.TRIPS -> input.trips.mapNotNull { t -> t.from.date()?.let { f -> Triple(t, f, t.to.date() ?: f) } }
                .filter { !it.third.isBefore(today) && mine(it.first.memberIds) }.sortedBy { it.second }.take(max)
                .map { (t, f, to) ->
                    val running = !today.isBefore(f)
                    InfoLine("✈️", t.title, listOfNotNull(t.destination.ifBlank { null }, "${f.format(dm)}–${to.format(dm)}",
                        if (running) "läuft" else inDays(f, today)).joinToString(" · "), highlight = running)
                }
            Module.SIZES -> input.sizes.filter { pid == null || it.memberId == pid }.mapNotNull { p ->
                val name = p.memberId?.let { names[it] } ?: p.name ?: return@mapNotNull null
                val parts = listOfNotNull(p.heightCm?.let { "$it cm" }) +
                    Sizes.FIELDS.mapNotNull { (f, label) -> Sizes.value(p, f)?.takeIf { it.isNotBlank() }?.let { "$label $it" } }
                InfoLine("👕", name, parts.joinToString(" · ").ifEmpty { "noch nichts eingetragen" })
            }.take(max)
            Module.WISHLIST -> input.wishes.filter { !it.purchased && (pid == null || it.forMemberId == pid) }
                .groupBy { it.forMemberId }.mapNotNull { (id, list) ->
                    val name = names[id] ?: return@mapNotNull null
                    InfoLine("🎁", name, "${list.size} Wünsche · " + list.sortedByDescending { it.priority }.take(3).joinToString(", ") { it.title })
                }.take(max)
            Module.GALLERY -> input.photos.filter { it.kind == PhotoKind.IMAGE }.take(max).map { InfoLine("🖼️", "", mediaId = it.mediaId) }
            Module.MEDICATION -> input.medications.filter { m ->
                m.active && (pid == null || m.memberId == pid) && (m.from.date()?.isAfter(today) != true) && (m.to?.date()?.isBefore(today) != true)
            }.take(max).map { m ->
                InfoLine("💊", listOf(m.name, m.dose).filter { it.isNotBlank() }.joinToString(" "),
                    listOfNotNull(names[m.memberId], m.times.sorted().joinToString(", ").ifEmpty { null }).joinToString(" · "))
            }
            Module.EMERGENCY -> input.emergency.filter { pid == null || it.memberId == pid }.mapNotNull { e ->
                val name = names[e.memberId] ?: return@mapNotNull null
                val parts = listOfNotNull(e.bloodType?.takeIf { it.isNotBlank() }?.let { "Blutgruppe $it" },
                    e.allergies?.takeIf { it.isNotBlank() }?.let { "Allergien: $it" },
                    e.conditions?.takeIf { it.isNotBlank() })
                if (parts.isEmpty()) null else InfoLine("🆘", name, parts.joinToString(" · "))
            }.take(max)
            else -> emptyList()
        }
        val empty = when (module) {
            Module.WASTE -> "Keine Abfuhrtermine. Eltern richten den Kalender in der App ein."
            Module.COUNTDOWNS -> "Keine Countdowns."
            Module.BIRTHDAYS -> "Keine Geburtstage eingetragen."
            Module.POLLS -> "Gerade keine Abstimmung."
            Module.MEMORIES -> "Noch keine Sprüche gesammelt."
            Module.SMART_HOME -> input.smart?.error ?: "Keine Geräte freigegeben."
            Module.DEPARTURES -> if (input.stops.isEmpty()) "Noch kein Fahrplan eingetragen." else "Heute keine Abfahrten mehr."
            Module.PANTRY -> "Nichts läuft ab, nichts ist leer."
            Module.RIDES -> "Keine Fahrten in den nächsten Tagen."
            Module.TRIPS -> "Keine Reise geplant."
            Module.SIZES -> "Noch keine Größen eingetragen."
            Module.WISHLIST -> "Keine offenen Wünsche."
            Module.GALLERY -> "Noch keine Fotos."
            Module.MEDICATION -> "Keine Medikamente."
            Module.EMERGENCY -> "Keine Notfall-Infos eingetragen."
            else -> ""
        }
        return InfoAppCard(module, title(module), icon(module), lines, empty)
    }

    private fun birthdays(input: InfoAppInput): List<Pair<String, BirthdayInfo>> =
        input.members.filter { input.forMemberId == null || it.id == input.forMemberId }.mapNotNull { m -> Birthdays.parse(m.birthday)?.let { m.name to it } } +
            (if (input.forMemberId == null) input.birthdayPeople.mapNotNull { p -> Birthdays.parse(p.date)?.let { p.name to it } } else emptyList())

}
