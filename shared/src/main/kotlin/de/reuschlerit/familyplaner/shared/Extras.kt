package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// =====================================================================================
// Version 0.9.0: Abos & Verträge, Kleidergrößen, Kochbuch-Notizen, Zeitkapsel & Kindermund,
// Familienrat, Müllabfuhr, Smart-Home, Zettel- und Kassenbon-Scanner
// =====================================================================================

private fun extrasId(key: String): String = java.util.UUID.nameUUIDFromBytes(key.toByteArray()).toString()

// ---------------- Abo- & Vertrags-Wecker ----------------

@Serializable
enum class BillingInterval(val label: String, val months: Int) {
    MONTHLY("monatlich", 1), QUARTERLY("vierteljährlich", 3), HALF_YEARLY("halbjährlich", 6), YEARLY("jährlich", 12)
}

/**
 * Laufender Vertrag oder Abo (Streaming, Musikschule, Sportverein …).
 * Laufzeit: ab [startDate] [minTermMonths] Monate, danach verlängert er sich um [renewalMonths]
 * (0 = monatlich kündbar). Kündigen spätestens [noticeDays] Tage bzw. [noticeMonths] Monate vor Ende.
 */
@Serializable
data class SubscriptionData(
    val name: String,
    val provider: String? = null,
    val emoji: String = "📄",
    val costCents: Long = 0,
    val interval: BillingInterval = BillingInterval.MONTHLY,
    /** ISO-Datum Vertragsbeginn. */
    val startDate: String,
    val minTermMonths: Int = 0,
    val renewalMonths: Int = 0,
    val noticeMonths: Int = 0,
    val noticeDays: Int = 0,
    /** Gekündigt zum (ISO-Datum) – dann keine Erinnerung mehr. */
    val cancelledTo: String? = null,
    /** Wie viele Tage vor Ablauf der Kündigungsfrist erinnern. */
    val remindDaysBefore: Int = 14,
    val memberIds: List<String> = emptyList(),
    val customerNumber: String? = null,
    val notes: String? = null,
    val category: String = "Sonstiges",
)

data class SubscriptionTerm(val termEnd: LocalDate, val cancelBy: LocalDate)

object Subscriptions {
    val CATEGORIES = listOf("Streaming" to "📺", "Musik" to "🎵", "Verein & Sport" to "⚽", "Unterricht" to "🎹", "Handy & Internet" to "📱",
        "Versicherung" to "🛡️", "Zeitschrift" to "📰", "Software" to "💻", "Fitness" to "🏋️", "Sonstiges" to "📄")

    /** Monatliche Kosten (auf den Monat umgerechnet). */
    fun monthlyCents(s: SubscriptionData): Long = s.costCents / s.interval.months

    /**
     * Nächstes mögliches Vertragsende ab [today] und der letzte Tag, an dem gekündigt werden muss.
     * Ohne Mindestlaufzeit und ohne Verlängerung (monatlich kündbar): Ende des laufenden Abrechnungsmonats.
     */
    fun nextTerm(s: SubscriptionData, today: LocalDate): SubscriptionTerm? {
        if (s.cancelledTo != null) return null
        val start = runCatching { LocalDate.parse(s.startDate) }.getOrNull() ?: return null
        val first = (if (s.minTermMonths > 0) s.minTermMonths else if (s.renewalMonths > 0) s.renewalMonths else 1).toLong()
        val step = (if (s.renewalMonths > 0) s.renewalMonths else 1).toLong()
        fun cancelBy(e: LocalDate) = e.minusMonths(s.noticeMonths.toLong()).minusDays(s.noticeDays.toLong())
        var months = first
        var end = start.plusMonths(months).minusDays(1)
        var guard = 0
        while (cancelBy(end).isBefore(today) && guard++ < 5000) { months += step; end = start.plusMonths(months).minusDays(1) }
        return SubscriptionTerm(end, cancelBy(end))
    }

    fun daysLeft(s: SubscriptionData, today: LocalDate): Long? = nextTerm(s, today)?.let { ChronoUnit.DAYS.between(today, it.cancelBy) }

    fun emojiFor(category: String) = CATEGORIES.firstOrNull { it.first == category }?.second ?: "📄"
}

// ---------------- Kleidergrößen ----------------

/** Aktuelle Größen eines Kindes (eine Karte je Person). */
@Serializable
data class SizeProfileData(
    val memberId: String? = null,
    /** Für Personen ohne eigenes Konto (z. B. Baby). */
    val name: String? = null,
    val clothing: String? = null,
    val shoes: String? = null,
    val heightCm: Int? = null,
    val pants: String? = null,
    val shirt: String? = null,
    val jacket: String? = null,
    val hat: String? = null,
    val gloves: String? = null,
    val notes: String? = null,
    /** Frühere Stände (neueste zuerst), z. B. „Schuhe 31 → 32“. */
    val history: List<SizeChange> = emptyList(),
    val updatedOn: String? = null,
) {
    companion object { fun idFor(memberId: String) = extrasId("sizes:$memberId") }
}

@Serializable
data class SizeChange(val field: String, val from: String?, val to: String?, val date: String)

object Sizes {
    val FIELDS = listOf("clothing" to "Kleidergröße", "shoes" to "Schuhgröße", "pants" to "Hose", "shirt" to "Oberteil", "jacket" to "Jacke",
        "hat" to "Mütze", "gloves" to "Handschuhe")

    fun value(p: SizeProfileData, field: String): String? = when (field) {
        "clothing" -> p.clothing; "shoes" -> p.shoes; "pants" -> p.pants; "shirt" -> p.shirt; "jacket" -> p.jacket
        "hat" -> p.hat; "gloves" -> p.gloves; else -> null
    }

    /** Neue Werte übernehmen und Änderungen in der Historie vermerken. */
    fun update(old: SizeProfileData?, new: SizeProfileData, today: LocalDate): SizeProfileData {
        if (old == null) return new.copy(updatedOn = today.toString())
        val changes = FIELDS.mapNotNull { (f, _) ->
            val a = value(old, f)?.trim()?.ifEmpty { null }; val b = value(new, f)?.trim()?.ifEmpty { null }
            if (a != b) SizeChange(f, a, b, today.toString()) else null
        } + listOfNotNull(if (old.heightCm != new.heightCm) SizeChange("height", old.heightCm?.toString(), new.heightCm?.toString(), today.toString()) else null)
        return new.copy(history = (changes + old.history).take(60), updatedOn = if (changes.isEmpty()) old.updatedOn else today.toString())
    }

    /** Text zum Teilen, z. B. für Verwandte vor dem Geburtstag. */
    fun shareText(name: String, p: SizeProfileData): String = buildString {
        append("Größen von ").append(name)
        p.updatedOn?.let { append(" (Stand ").append(LocalDate.parse(it).let { d -> "%d.%d.%d".format(d.dayOfMonth, d.monthValue, d.year) }).append(")") }
        append(":\n")
        p.heightCm?.let { append("• Körpergröße: ").append(it).append(" cm\n") }
        FIELDS.forEach { (f, label) -> value(p, f)?.takeIf { it.isNotBlank() }?.let { append("• ").append(label).append(": ").append(it).append('\n') } }
        p.notes?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
    }.trimEnd()
}

// ---------------- Kochbuch-Notizen ----------------

@Serializable
data class CookNote(val text: String, val by: String, val at: Long)

// ---------------- Zeitkapsel & Kindermund ----------------

@Serializable
enum class MemoryKind(val label: String, val emoji: String) {
    QUOTE("Kindermund", "💬"), LETTER("Brief", "💌"), VOICE("Sprachnachricht", "🎙️"), PHOTO("Foto", "📷")
}

/**
 * Ein Erinnerungsstück. [forMemberId] = Kind, um das es geht bzw. an das der Brief gerichtet ist.
 * Mit [unlockOn] liegt es in der Zeitkapsel: Das Kind sieht es erst ab diesem Tag (z. B. 18. Geburtstag).
 */
@Serializable
data class MemoryData(
    val kind: MemoryKind,
    val text: String = "",
    val forMemberId: String? = null,
    /** Bei Kindermund: Alter oder Anlass („mit 4“). */
    val context: String? = null,
    /** ISO-Datum, an dem es gesagt / geschrieben wurde. */
    val date: String,
    val mediaId: String? = null,
    val durationMs: Long? = null,
    /** ISO-Datum der Freischaltung; null = sofort sichtbar. */
    val unlockOn: String? = null,
    /** Vor der Freischaltung sieht das Kind einen verschlossenen Umschlag mit Datum (sonst gar nichts). */
    val teaser: Boolean = true,
    val authorId: String? = null,
    /** Vom Server gesetzt, wenn das Kind nur den verschlossenen Umschlag sieht. */
    val locked: Boolean = false,
)

object TimeCapsule {
    /** 18. Geburtstag aus dem Geburtsdatum (ISO oder „TT.MM.JJJJ“). */
    fun eighteenth(birthday: String?): LocalDate? = birthday?.let { b ->
        runCatching { LocalDate.parse(b) }.getOrNull() ?: Birthdays.parse(b)?.let { i -> i.year?.let { y -> LocalDate.of(y, i.month, i.day) } }
    }?.plusYears(18)

    fun isLocked(m: MemoryData, today: LocalDate): Boolean =
        m.unlockOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.isAfter(today) == true

    /** Was ein gesperrtes Kind sieht: nur der Umschlag mit Datum. */
    fun teaserOf(m: MemoryData) = MemoryData(m.kind, "", m.forMemberId, null, m.date, unlockOn = m.unlockOn, teaser = true, authorId = m.authorId, locked = true)
}

// ---------------- Familienrat & Abstimmungen ----------------

@Serializable
data class FamilyPollData(
    val question: String,
    val options: List<String>,
    /** memberId → gewählte Optionen (Index). */
    val votes: Map<String, List<Int>> = emptyMap(),
    val multiple: Boolean = false,
    /** Ergebnis erst nach eigener Stimme bzw. nach Ende zeigen. */
    val hideResultsUntilVoted: Boolean = true,
    val closesAt: Long? = null,
    val closed: Boolean = false,
    val createdBy: String? = null,
    val emoji: String = "🗳️",
)

object FamilyPolls {
    fun isOpen(p: FamilyPollData, now: Long) = !p.closed && (p.closesAt == null || p.closesAt > now)
    fun counts(p: FamilyPollData): List<Int> = p.options.indices.map { i -> p.votes.values.count { i in it } }
    fun winners(p: FamilyPollData): List<Int> {
        val c = counts(p); val max = c.maxOrNull() ?: 0
        return if (max == 0) emptyList() else c.indices.filter { c[it] == max }
    }

    /** Eigene Stimme bereinigen (gültige, eindeutige Indizes; bei Einzelwahl höchstens eine). */
    fun cleanVote(p: FamilyPollData, vote: List<Int>): List<Int> {
        val v = vote.distinct().filter { it in p.options.indices }
        return if (p.multiple) v.sorted() else v.take(1)
    }
}

// ---------------- Müllabfuhr ----------------

@Serializable
enum class WasteKind(val label: String, val emoji: String, val color: Long) {
    REST("Restmüll", "⚫", 0xFF4B5563), BIO("Biotonne", "🟤", 0xFF8B5E34), PAPER("Papier", "🔵", 0xFF2563EB),
    YELLOW("Gelber Sack", "🟡", 0xFFEAB308), GLASS("Glas", "🟢", 0xFF16A34A), BULKY("Sperrmüll", "🛋️", 0xFF7C3AED),
    HAZARD("Schadstoffe", "☣️", 0xFFDC2626), GREEN("Grünschnitt", "🌿", 0xFF65A30D), TREE("Weihnachtsbaum", "🎄", 0xFF15803D),
    OTHER("Abfuhr", "🗑️", 0xFF64748B),
}

/** Einstellungen der Familie (ein Datensatz, ID [ID]). Nur Eltern ändern. */
@Serializable
data class WasteSettingsData(
    /** iCal/ICS-Adresse des Abfallbetriebs (https). */
    val icsUrl: String? = null,
    /** Uhrzeit der Erinnerung am Vorabend (Stunde). */
    val remindHour: Int = 18,
    /** Wer stellt welche Tonne raus? Art → Mitglied. */
    val responsible: Map<WasteKind, String> = emptyMap(),
    /** Statt fester Zuständigkeit reihum (Reihenfolge der Mitglieder). */
    val rotation: List<String> = emptyList(),
    /** Arten ohne Erinnerung. */
    val muted: List<WasteKind> = emptyList(),
    /** Vom Server gesetzt. */
    val lastFetchAt: Long? = null,
    val lastError: String? = null,
    val count: Int = 0,
    /** 0.10.0: Name des ersten Wohnorts und wer dort wohnt (leer = alle). */
    val homeName: String = "Zuhause",
    val homeMemberIds: List<String> = emptyList(),
    /** Weitere Wohnorte mit eigenem Abfuhrkalender (z. B. zweiter Haushalt, Ferienwohnung, Großeltern). */
    val places: List<WastePlace> = emptyList(),
) {
    companion object { val ID: String = extrasId("waste-settings") }
}

/** Ein Wohnort mit eigenem Abfuhrkalender. Der erste Wohnort steht direkt in [WasteSettingsData] (ID [Waste.MAIN]). */
@Serializable
data class WastePlace(
    val id: String,
    val name: String,
    val icsUrl: String? = null,
    val responsible: Map<WasteKind, String> = emptyMap(),
    val rotation: List<String> = emptyList(),
    val muted: List<WasteKind> = emptyList(),
    /** Wer wohnt dort (bekommt die Erinnerung)? Leer = alle. */
    val memberIds: List<String> = emptyList(),
    val lastFetchAt: Long? = null,
    val lastError: String? = null,
    val count: Int = 0,
)

@Serializable
data class WasteImportResult(val count: Int)

/** Ein Abholtermin (vom Server aus dem ICS-Kalender angelegt). */
@Serializable
data class WastePickupData(val date: String, val kind: WasteKind, val title: String, val placeId: String? = null) {
    companion object {
        fun idFor(date: String, kind: WasteKind, title: String, placeId: String? = null) =
            extrasId("waste:" + (if (placeId.isNullOrEmpty()) "" else "$placeId:") + "$date:$kind:${title.lowercase()}")
    }
}

object Waste {
    const val MAIN = ""

    /** Alle Wohnorte; der erste kommt aus den bisherigen Einstellungen. */
    fun places(s: WasteSettingsData): List<WastePlace> =
        listOf(WastePlace(MAIN, s.homeName.ifBlank { "Zuhause" }, s.icsUrl, s.responsible, s.rotation, s.muted, s.homeMemberIds, s.lastFetchAt, s.lastError, s.count)) +
            s.places.filter { it.id != MAIN }

    fun place(s: WasteSettingsData, id: String?): WastePlace? = places(s).firstOrNull { it.id == (id ?: MAIN) }

    /** Wohnort zurückschreiben (neu, geändert). */
    fun withPlace(s: WasteSettingsData, p: WastePlace): WasteSettingsData =
        if (p.id == MAIN) s.copy(homeName = p.name, icsUrl = p.icsUrl, responsible = p.responsible, rotation = p.rotation, muted = p.muted,
            homeMemberIds = p.memberIds, lastFetchAt = p.lastFetchAt, lastError = p.lastError, count = p.count)
        else s.copy(places = if (s.places.any { it.id == p.id }) s.places.map { if (it.id == p.id) p else it } else s.places + p)

    fun withoutPlace(s: WasteSettingsData, id: String) = s.copy(places = s.places.filter { it.id != id })

    fun responsibleFor(p: WastePlace, kind: WasteKind, date: LocalDate): String? =
        p.responsible[kind] ?: p.rotation.takeIf { it.isNotEmpty() }?.let { r -> r[date.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) % r.size] }

    /** Zuständig für einen Abholtermin (am richtigen Wohnort). */
    fun responsibleFor(s: WasteSettingsData, pickup: WastePickupData, date: LocalDate): String? =
        place(s, pickup.placeId)?.let { responsibleFor(it, pickup.kind, date) }

    fun kindOf(summary: String): WasteKind {
        val s = summary.lowercase()
        return when {
            "weihnachtsbaum" in s || "tannenbaum" in s || "christbaum" in s -> WasteKind.TREE
            "rest" in s || "grau" in s || "hausmüll" in s || "hausmuell" in s || "schwarz" in s -> WasteKind.REST
            "bio" in s || "braun" in s || "kompost" in s -> WasteKind.BIO
            "papier" in s || "pappe" in s || "blau" in s || "ppk" in s -> WasteKind.PAPER
            "gelb" in s || "wertstoff" in s || "verpackung" in s || "lvp" in s -> WasteKind.YELLOW
            "glas" in s -> WasteKind.GLASS
            "sperr" in s -> WasteKind.BULKY
            "schadstoff" in s || "sondermüll" in s || "problemabfall" in s -> WasteKind.HAZARD
            "grün" in s || "gruen" in s || "garten" in s || "laub" in s -> WasteKind.GREEN
            else -> WasteKind.OTHER
        }
    }

    /** Abholtermine aus einem ICS-Kalender (nur ganze Tage; Wiederholungen bis [until]). */
    fun fromIcs(text: String, from: LocalDate, until: LocalDate, placeId: String? = null): List<WastePickupData> =
        Ics.parse(text, from, until).map { ev ->
            WastePickupData(ev.start.toLocalDate().toString(), kindOf(ev.summary), ev.summary.trim().ifEmpty { "Abfuhr" }.take(80), placeId?.ifEmpty { null })
        }.distinctBy { WastePickupData.idFor(it.date, it.kind, it.title, it.placeId) }.sortedBy { it.date }

    /** Wer ist für diese Abfuhr zuständig? Feste Zuordnung vor Reihum (Reihum nach Kalenderwoche). */
    fun responsibleFor(s: WasteSettingsData, kind: WasteKind, date: LocalDate): String? =
        s.responsible[kind] ?: s.rotation.takeIf { it.isNotEmpty() }?.let { r ->
            val week = date.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            r[week % r.size]
        }
}

/** Kleiner ICS-Leser (RFC 5545): VEVENT mit DTSTART, SUMMARY, LOCATION, DESCRIPTION, RRULE, EXDATE. */
object Ics {
    data class Event(val summary: String, val start: LocalDateTime, val end: LocalDateTime?, val allDay: Boolean, val location: String?, val description: String?)

    private fun unfold(text: String): List<String> {
        val out = mutableListOf<String>()
        text.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
            if ((line.startsWith(" ") || line.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + line.substring(1)
            else if (line.isNotEmpty()) out += line
        }
        return out
    }

    private fun unescape(v: String) = v.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    /** „20250314“ oder „20250314T070000(Z)“ → Datum/Zeit (UTC-Angaben werden nicht umgerechnet, nur für Abfuhrtage gedacht). */
    private fun parseDate(v: String): Pair<LocalDateTime, Boolean>? = runCatching {
        val s = v.trim().removeSuffix("Z")
        if (s.length == 8) LocalDate.of(s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt()).atStartOfDay() to true
        else LocalDateTime.of(s.substring(0, 4).toInt(), s.substring(4, 6).toInt(), s.substring(6, 8).toInt(), s.substring(9, 11).toInt(), s.substring(11, 13).toInt()) to false
    }.getOrNull()

    fun parse(text: String, from: LocalDate, until: LocalDate): List<Event> {
        val out = mutableListOf<Event>()
        var props: MutableMap<String, String>? = null
        val exdates = mutableListOf<String>()
        for (line in unfold(text)) {
            when {
                line.equals("BEGIN:VEVENT", true) -> { props = mutableMapOf(); exdates.clear() }
                line.equals("END:VEVENT", true) -> {
                    val p = props ?: continue
                    props = null
                    val (start, allDay) = p["DTSTART"]?.let(::parseDate) ?: continue
                    val end = p["DTEND"]?.let(::parseDate)?.first
                    val summary = unescape(p["SUMMARY"] ?: "")
                    val excluded = exdates.flatMap { it.split(',') }.mapNotNull { parseDate(it)?.first?.toLocalDate() }.toSet()
                    fun add(st: LocalDateTime) {
                        val d = st.toLocalDate()
                        if (!d.isBefore(from) && !d.isAfter(until) && d !in excluded)
                            out += Event(summary, st, end?.let { e -> st.plus(ChronoUnit.MINUTES.between(start, e), ChronoUnit.MINUTES) }, allDay,
                                p["LOCATION"]?.let(::unescape), p["DESCRIPTION"]?.let(::unescape))
                    }
                    val rule = p["RRULE"]
                    if (rule == null) add(start) else expand(rule, start, until).forEach(::add)
                }
                props != null -> {
                    val i = line.indexOf(':')
                    if (i <= 0) continue
                    val key = line.substring(0, i).substringBefore(';').uppercase()
                    val value = line.substring(i + 1)
                    if (key == "EXDATE") exdates += value else props!!.putIfAbsent(key, value)
                }
            }
            if (out.size > 5000) break
        }
        return out.sortedBy { it.start }
    }

    private fun expand(rule: String, start: LocalDateTime, until: LocalDate): List<LocalDateTime> {
        val parts = rule.split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0].uppercase() to p[1] } }.toMap()
        val interval = parts["INTERVAL"]?.toLongOrNull()?.coerceAtLeast(1) ?: 1
        val count = parts["COUNT"]?.toIntOrNull()
        val end = parts["UNTIL"]?.let(::parseDate)?.first?.toLocalDate()?.let { if (it.isBefore(until)) it else until } ?: until
        val byDay = parts["BYDAY"]?.split(',')?.mapNotNull { d ->
            when (d.takeLast(2).uppercase()) { "MO" -> DayOfWeek.MONDAY; "TU" -> DayOfWeek.TUESDAY; "WE" -> DayOfWeek.WEDNESDAY; "TH" -> DayOfWeek.THURSDAY
                "FR" -> DayOfWeek.FRIDAY; "SA" -> DayOfWeek.SATURDAY; "SU" -> DayOfWeek.SUNDAY; else -> null }
        }.orEmpty()
        val out = mutableListOf<LocalDateTime>()
        var i = 0L
        while (out.size < (count ?: 2000)) {
            val base = when (parts["FREQ"]?.uppercase()) {
                "DAILY" -> start.plusDays(i * interval)
                "WEEKLY" -> start.plusWeeks(i * interval)
                "MONTHLY" -> start.plusMonths(i * interval)
                "YEARLY" -> start.plusYears(i * interval)
                else -> return listOf(start)
            }
            if (base.toLocalDate().isAfter(end)) break
            if (parts["FREQ"]?.uppercase() == "WEEKLY" && byDay.isNotEmpty()) {
                val monday = base.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                byDay.sorted().forEach { d ->
                    val day = monday.with(TemporalAdjusters.nextOrSame(d)).atTime(start.toLocalTime())
                    if (!day.isBefore(start) && !day.toLocalDate().isAfter(end) && out.size < (count ?: 2000)) out += day
                }
            } else out += base
            i++
            if (i > 5000) break
        }
        return out
    }
}

// ---------------- Smart-Home (Home Assistant) ----------------

/** Ein freigegebenes Gerät aus Home Assistant (Steckdose, Licht …). Nur Eltern legen an. */
@Serializable
data class SmartDeviceData(
    /** Home-Assistant-Entity, z. B. switch.steckdose_wohnzimmer. */
    val entityId: String,
    val name: String,
    val room: String? = null,
    val emoji: String = "🔌",
    /** Kinder mit Schreibrecht für Smart-Home dürfen schalten. */
    val kidsMaySwitch: Boolean = false,
    /** Auf dem Infoscreen und Startseite anbieten. */
    val favorite: Boolean = false,
)

@Serializable
data class SmartEntityDto(val entityId: String, val name: String, val state: String, val domain: String, val deviceId: String? = null,
    val emoji: String = "🔌", val room: String? = null, val canSwitch: Boolean = true, val power: String? = null)

@Serializable
data class SmartHomeStatus(val configured: Boolean, val reachable: Boolean, val devices: List<SmartEntityDto>, val error: String? = null)

object SmartHome {
    val SWITCHABLE = setOf("switch", "light", "fan", "input_boolean", "cover", "climate", "media_player", "scene", "script", "lock")
    fun domainOf(entityId: String) = entityId.substringBefore('.')
    fun validEntity(entityId: String) = Regex("^[a-z_]+\\.[a-z0-9_]+$").matches(entityId) && domainOf(entityId) in SWITCHABLE
    fun isOn(state: String) = state in setOf("on", "open", "opening", "unlocked", "playing", "heat", "cool", "auto")
}

// ---------------- Scanner: Zettel und Kassenbon ----------------

/** Erkannter Termin aus einem Elternbrief, einer Einladung oder einer Terminkarte. */
data class ScannedEvent(
    val title: String,
    val date: LocalDate?,
    val start: LocalTime?,
    val end: LocalTime?,
    val location: String?,
    val notes: String,
)

data class ScannedReceipt(val merchant: String?, val totalCents: Long?, val date: LocalDate?, val category: String)

object Scanner {
    private val MONTHS = mapOf(
        "januar" to 1, "jan" to 1, "jänner" to 1, "februar" to 2, "feb" to 2, "märz" to 3, "maerz" to 3, "mär" to 3, "mrz" to 3, "april" to 4, "apr" to 4,
        "mai" to 5, "juni" to 6, "jun" to 6, "juli" to 7, "jul" to 7, "august" to 8, "aug" to 8, "september" to 9, "sep" to 9, "sept" to 9,
        "oktober" to 10, "okt" to 10, "november" to 11, "nov" to 11, "dezember" to 12, "dez" to 12,
    )
    private val WEEKDAYS = mapOf("montag" to DayOfWeek.MONDAY, "dienstag" to DayOfWeek.TUESDAY, "mittwoch" to DayOfWeek.WEDNESDAY,
        "donnerstag" to DayOfWeek.THURSDAY, "freitag" to DayOfWeek.FRIDAY, "samstag" to DayOfWeek.SATURDAY, "sonnabend" to DayOfWeek.SATURDAY,
        "sonntag" to DayOfWeek.SUNDAY)

    private val numericDate = Regex("""(?<!\d)(\d{1,2})\s?\.\s?(\d{1,2})\s?\.(?:\s?(\d{4}|\d{2}))?(?!\d)""")
    private val wordDate = Regex("""(?<!\d)(\d{1,2})\.?\s+(januar|jänner|februar|märz|maerz|april|mai|juni|juli|august|september|oktober|november|dezember|jan|feb|mär|mrz|apr|jun|jul|aug|sept?|okt|nov|dez)\.?(?:\s+(\d{4}))?""", RegexOption.IGNORE_CASE)
    private val isoDate = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")
    private val timeRange = Regex("""(?<![\d.,])([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*(?:uhr)?\s*(?:-|–|bis)\s*([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*uhr""", RegexOption.IGNORE_CASE)
    private val timeRange2 = Regex("""(?<![\d.,])([01]?\d|2[0-3])[:.]([0-5]\d)\s*(?:uhr)?\s*(?:-|–|bis)\s*([01]?\d|2[0-3])[:.]([0-5]\d)""", RegexOption.IGNORE_CASE)
    private val timeSingle = Regex("""(?<![\d.,])([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*uhr""", RegexOption.IGNORE_CASE)
    private val timeColon = Regex("""(?<![\d.,:])([01]?\d|2[0-3]):([0-5]\d)(?![\d:])""")
    private val street = Regex("""([A-ZÄÖÜ][\wäöüß.-]*(?:[ \t][A-ZÄÖÜ]?[\wäöüß.-]+)?(?:straße|strasse|str\.|weg|platz|allee|gasse|ring|damm|ufer|chaussee|steig|pfad))[ \t]*(\d+[ \t]?[a-zA-Z]?)?(?:,?[ \t]*(\d{5})[ \t]+([A-ZÄÖÜ][\wäöüß-]+))?""")

    private fun year(y: String?, month: Int, day: Int, today: LocalDate): Int {
        if (y != null) return if (y.length == 2) 2000 + y.toInt() else y.toInt()
        // ohne Jahr: nächstes Vorkommen (Elternbriefe kündigen Kommendes an)
        val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
        return if (thisYear != null && thisYear.isBefore(today.minusDays(14))) today.year + 1 else today.year
    }

    fun dates(text: String, today: LocalDate): List<LocalDate> {
        val found = mutableListOf<Pair<Int, LocalDate>>()
        isoDate.findAll(text).forEach { m -> runCatching { found += m.range.first to LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) } }
        numericDate.findAll(text).forEach { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            if (d in 1..31 && mo in 1..12) runCatching { found += m.range.first to LocalDate.of(year(m.groupValues[3].ifEmpty { null }, mo, d, today), mo, d) }
        }
        wordDate.findAll(text).forEach { m ->
            val mo = MONTHS[m.groupValues[2].lowercase().removeSuffix(".")] ?: return@forEach
            val d = m.groupValues[1].toInt()
            runCatching { found += m.range.first to LocalDate.of(year(m.groupValues[3].ifEmpty { null }, mo, d, today), mo, d) }
        }
        return found.sortedBy { it.first }.map { it.second }.distinct()
    }

    /** Liegt ein Datum in der Zukunft (oder heute), wird es bevorzugt – Briefdatum oben ist meist vergangen. */
    private fun pickDate(all: List<LocalDate>, today: LocalDate, text: String): LocalDate? {
        if (all.isEmpty()) {
            // „am Freitag“ / „nächsten Dienstag“ ohne Datum
            val t = text.lowercase()
            WEEKDAYS.entries.firstOrNull { (w, _) -> Regex("""\b(am|nächsten|naechsten|kommenden)\s+$w""").containsMatchIn(t) }?.let { (_, d) ->
                return today.with(TemporalAdjusters.next(d))
            }
            return null
        }
        return all.firstOrNull { !it.isBefore(today) } ?: all.last()
    }

    fun times(text: String): Pair<LocalTime?, LocalTime?> {
        (timeRange2.find(text) ?: timeRange.find(text))?.let { m ->
            val s = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt())
            val e = LocalTime.of(m.groupValues[3].toInt(), m.groupValues[4].ifEmpty { "0" }.toInt())
            return s to e.takeIf { it.isAfter(s) }
        }
        (timeSingle.find(text) ?: timeColon.find(text))?.let { m -> return LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt()) to null }
        return null to null
    }

    fun location(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.forEach { l ->
            Regex("""^(ort|treffpunkt|wo|adresse|location|veranstaltungsort|praxis)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE).find(l)?.let { return it.groupValues[2].trim().take(120) }
        }
        street.find(text)?.let { m -> return m.value.trim().trimEnd(',').take(120) }
        lines.forEach { l ->
            Regex("""\b(?:in der|im|in die|bei)\s+((?:[A-ZÄÖÜ][\wäöüß-]+)(?:\s+[A-ZÄÖÜ][\wäöüß-]+){0,3})""").find(l)?.let { return it.groupValues[1].take(120) }
        }
        return null
    }

    private val TITLE_WORDS = listOf("elternabend", "elternsprechtag", "einladung", "kindergeburtstag", "geburtstag", "schulfest", "sommerfest", "ausflug",
        "wandertag", "klassenfahrt", "theater", "aufführung", "konzert", "termin", "untersuchung", "impfung", "vorsorge", "zahnarzt", "kinderarzt",
        "arzt", "praxis", "fotograf", "schwimm", "turnier", "training", "infoabend", "laternenumzug", "weihnachtsfeier", "abschlussfeier", "projekttag")

    fun title(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.length >= 3 }
        val lower = text.lowercase()
        // „Einladung zum Kindergeburtstag von Mia“ / „Elternabend der Klasse 3b“
        lines.firstOrNull { l -> TITLE_WORDS.any { it in l.lowercase() } && l.length <= 80 }?.let { l ->
            Regex("""(?i)einladung\s+(?:zu[mr]?\s+)?(.+)""").find(l)?.let { return it.groupValues[1].trim().trimEnd('!', '.', ':').replaceFirstChar { c -> c.uppercase() }.take(80) }
            return l.trimEnd('!', '.', ':').take(80)
        }
        if ("geburtstag" in lower) return "Kindergeburtstag"
        return lines.firstOrNull { l -> l.count { it.isLetter() } >= 4 && !numericDate.containsMatchIn(l) }?.take(80) ?: "Termin"
    }

    fun parseEvent(text: String, today: LocalDate): ScannedEvent {
        val clean = text.replace(' ', ' ')
        val (s, e) = times(clean)
        return ScannedEvent(title(clean), pickDate(dates(clean, today), today, clean), s, e, location(clean), clean.trim().take(2000))
    }

    // ---------- Kassenbon ----------

    private val amount = Regex("""(?<![\d,.])(\d{1,5})[,.](\d{2})(?!\d)""")
    private val TOTAL_WORDS = listOf("zu zahlen", "gesamtbetrag", "gesamt", "summe", "total", "betrag", "bar", "ec-karte", "girocard", "kartenzahlung", "endbetrag")
    private val MERCHANTS = mapOf(
        "rewe" to "Lebensmittel", "edeka" to "Lebensmittel", "aldi" to "Lebensmittel", "lidl" to "Lebensmittel", "netto" to "Lebensmittel", "penny" to "Lebensmittel",
        "kaufland" to "Lebensmittel", "norma" to "Lebensmittel", "globus" to "Lebensmittel", "tegut" to "Lebensmittel", "real" to "Lebensmittel", "nahkauf" to "Lebensmittel",
        "bäckerei" to "Lebensmittel", "baeckerei" to "Lebensmittel", "metzgerei" to "Lebensmittel",
        "dm-drogerie" to "Haushalt", "dm drogerie" to "Haushalt", "rossmann" to "Haushalt", "müller" to "Haushalt", "budni" to "Haushalt",
        "apotheke" to "Gesundheit", "aral" to "Auto & Mobilität", "shell" to "Auto & Mobilität", "esso" to "Auto & Mobilität", "jet" to "Auto & Mobilität",
        "total" to "Auto & Mobilität", "tankstelle" to "Auto & Mobilität", "h&m" to "Kleidung", "c&a" to "Kleidung", "kik" to "Kleidung", "deichmann" to "Kleidung",
        "ikea" to "Wohnen", "obi" to "Wohnen", "hornbach" to "Wohnen", "bauhaus" to "Wohnen", "toom" to "Wohnen", "smyths" to "Kinder", "mytoys" to "Kinder",
        "thalia" to "Freizeit", "kino" to "Freizeit", "mcdonald" to "Freizeit", "burger king" to "Freizeit", "restaurant" to "Freizeit",
    )

    private fun cents(m: MatchResult) = m.groupValues[1].toLong() * 100 + m.groupValues[2].toLong()

    fun parseReceipt(text: String, today: LocalDate): ScannedReceipt {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val lower = text.lowercase()
        // Summe: Betrag in einer Zeile mit Summen-Wort (oder der nächsten Zeile); sonst größter Betrag
        var total: Long? = null
        loop@ for (w in TOTAL_WORDS) {
            for ((i, l) in lines.withIndex()) {
                val ll = l.lowercase()
                if (w !in ll || "zwischensumme" in ll || "mwst" in ll || "steuer" in ll || "netto" in ll) continue
                val inLine = amount.findAll(l).map(::cents).toList()
                val v = inLine.lastOrNull() ?: lines.getOrNull(i + 1)?.let { n -> amount.findAll(n).map(::cents).lastOrNull() }
                if (v != null && v > 0) { total = v; break@loop }
            }
        }
        if (total == null) total = amount.findAll(text).map(::cents).filter { it in 1..500_000 }.maxOrNull()
        val merchantKey = MERCHANTS.keys.firstOrNull { k -> Regex("""(?<![a-zäöü])${Regex.escape(k)}(?![a-zäöü])""").containsMatchIn(lower) }
        val merchant = merchantKey?.let { k -> lines.firstOrNull { k in it.lowercase() }?.take(60) ?: k.replaceFirstChar { it.uppercase() } }
            ?: lines.firstOrNull { l -> l.count { it.isLetter() } >= 3 && amount.find(l) == null }?.take(60)
        val date = dates(text, today).filter { !it.isAfter(today) }.maxOrNull()
        return ScannedReceipt(merchant, total, date, merchantKey?.let { MERCHANTS[it] } ?: "Sonstiges")
    }
}
