package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

/*
 * Module der Phase 3 (Etappe 5b): Haushaltsbuch, Karten & Codes, Ferienplaner, Urlaubsplaner,
 * Medikamente & Arzttermine, Familien-Galerie, Countdowns.
 */

private fun stableId3(key: String): String = UUID.nameUUIDFromBytes(key.toByteArray()).toString()

// ====================== Haushaltsbuch (nur Eltern) ======================

@Serializable
data class BookEntryData(
    /** Immer positiv; [income] entscheidet über die Richtung. */
    val amountCents: Long,
    val income: Boolean = false,
    val category: String,
    /** ISO-Datum. */
    val date: String,
    val text: String = "",
    val receiptMediaId: String? = null,
    /** Automatisch aus einem Dauerauftrag gebucht. */
    val standingId: String? = null,
) {
    companion object {
        fun standingIdFor(standingId: String, date: String) = stableId3("standing:$standingId:$date")
    }
}

@Serializable
enum class StandingInterval(val label: String, val months: Int) { MONTHLY("monatlich", 1), QUARTERLY("vierteljährlich", 3), YEARLY("jährlich", 12) }

@Serializable
data class StandingOrderData(
    val amountCents: Long,
    val income: Boolean = false,
    val category: String,
    val text: String,
    val interval: StandingInterval = StandingInterval.MONTHLY,
    /** Erster Termin (ISO); der Tag im Monat ergibt sich daraus. */
    val startDate: String,
    val endDate: String? = null,
    val active: Boolean = true,
    /** Vom Server gepflegt: zuletzt gebuchter Termin. */
    val lastBookedOn: String? = null,
)

/** Monatsbudget; [category] null = Gesamtbudget. */
@Serializable
data class BudgetData(val category: String? = null, val monthlyCents: Long) {
    companion object {
        fun idFor(category: String?) = stableId3("budget:" + (category ?: "*"))
    }
}

data class CategorySum(val category: String, val cents: Long)
data class MonthSummary(val month: String, val incomeCents: Long, val expenseCents: Long, val byCategory: List<CategorySum>) {
    val balanceCents get() = incomeCents - expenseCents
}

object Household {
    /** Vorgeschlagene Kategorien mit Symbol. Eigene Kategorien sind erlaubt. */
    val EXPENSE_CATEGORIES = listOf(
        "Lebensmittel" to "🛒", "Wohnen" to "🏠", "Strom & Heizung" to "💡", "Auto & Mobilität" to "🚗", "Versicherungen" to "🛡️",
        "Kinder" to "🧸", "Kleidung" to "👕", "Gesundheit" to "💊", "Freizeit" to "🎡", "Urlaub" to "🏖️", "Geschenke" to "🎁",
        "Telefon & Internet" to "📱", "Haushalt" to "🧽", "Sonstiges" to "📦",
    )
    val INCOME_CATEGORIES = listOf("Gehalt" to "💶", "Kindergeld" to "👶", "Erstattung" to "↩️", "Sonstige Einnahmen" to "➕")

    fun emojiFor(category: String): String =
        (EXPENSE_CATEGORIES + INCOME_CATEGORIES).firstOrNull { it.first.equals(category, true) }?.second ?: "📦"

    fun summary(entries: List<BookEntryData>, month: String): MonthSummary {
        val inMonth = entries.filter { it.date.startsWith(month) }
        val expenses = inMonth.filter { !it.income }
        return MonthSummary(
            month,
            inMonth.filter { it.income }.sumOf { it.amountCents },
            expenses.sumOf { it.amountCents },
            expenses.groupBy { it.category }.map { (c, l) -> CategorySum(c, l.sumOf { it.amountCents }) }.sortedByDescending { it.cents },
        )
    }

    /** Fällige Termine eines Dauerauftrags nach [lastBooked] bis einschließlich [today] (höchstens 24). */
    fun dueDates(order: StandingOrderData, today: LocalDate): List<LocalDate> {
        if (!order.active) return emptyList()
        val start = runCatching { LocalDate.parse(order.startDate) }.getOrNull() ?: return emptyList()
        val end = order.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val last = order.lastBookedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val out = mutableListOf<LocalDate>()
        var i = 0L
        while (out.size < 24) {
            val d = start.plusMonths(i * order.interval.months)
            i++
            if (d.isAfter(today) || (end != null && d.isAfter(end))) break
            if (last == null || d.isAfter(last)) out += d
            if (i > 1200) break
        }
        return out
    }

    /** CSV (Semikolon, deutsches Zahlenformat) für Excel/LibreOffice. */
    fun csv(entries: List<BookEntryData>): String = buildString {
        append("Datum;Art;Kategorie;Text;Betrag\n")
        entries.sortedBy { it.date }.forEach { e ->
            val amount = (if (e.income) e.amountCents else -e.amountCents).let { c -> "%s%d,%02d".format(if (c < 0) "-" else "", Math.abs(c) / 100, Math.abs(c) % 100) }
            append(listOf(e.date, if (e.income) "Einnahme" else "Ausgabe", e.category, e.text).joinToString(";") { csvCell(it) }).append(';').append(amount).append('\n')
        }
    }

    private fun csvCell(s: String): String {
        // Formeln in Tabellenprogrammen verhindern (=, +, -, @ am Anfang), außer bei Beträgen
        val safe = if (s.isNotEmpty() && s[0] in "=+-@\t\r")"'$s" else s
        return if (safe.any { it == ';' || it == '"' || it == '\n' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}

// ====================== Karten & Codes ======================

@Serializable
enum class CodeKind(val label: String, val emoji: String) {
    CARD("Kundenkarte", "💳"), WIFI("WLAN", "📶"), CODE("Code / PIN", "🔢"), LOGIN("Zugangsdaten", "🔑"), NOTE("Notiz", "📝"),
    TICKET("Ticket / Fahrkarte", "🎫"),
}

/** Barcode-Formate, die die App anzeigen kann (Namen wie bei ZXing). */
@Serializable
enum class CodeFormat { QR_CODE, EAN_13, EAN_8, CODE_128, CODE_39, UPC_A, ITF, PDF_417, AZTEC, DATA_MATRIX, TEXT }

/**
 * Ein Eintrag in „Karten & Codes“. Wird auf dem Server verschlüsselt gespeichert.
 * Sichtbar für: Ersteller, alle in [sharedWith], oder alle mit Modul-Recht bei [shareAll].
 */
@Serializable
data class CodeData(
    val kind: CodeKind,
    val title: String,
    /** Inhalt des Barcodes, Code, PIN oder Passwort. */
    val value: String = "",
    val format: CodeFormat = CodeFormat.TEXT,
    val username: String? = null,
    /** WLAN-Name (bei WIFI). */
    val ssid: String? = null,
    /** WPA, WEP oder nopass (bei WIFI). */
    val security: String? = "WPA",
    val note: String? = null,
    val color: String? = null,
    val shareAll: Boolean = false,
    val sharedWith: List<String> = emptyList(),
    // ---- Tickets (0.12.0) ----
    /** Für wen das Ticket ist (Inhaberin/Inhaber). Sieht es immer. */
    val holderId: String? = null,
    /** Art, z. B. „Deutschlandticket“. */
    val ticketType: String? = null,
    /** Gültig von/bis (yyyy-MM-dd). */
    val validFrom: String? = null,
    val validTo: String? = null,
    /** Bild des Original-Tickets (Screenshot, Foto, PDF-Seite). */
    val mediaId: String? = null,
    /** [value] ist Base64 der Rohdaten des Barcodes (Tickets mit Binär-Inhalt, z. B. VDV/UIC-Aztec). */
    val binary: Boolean = false,
    /** Erinnerung, bevor das Ticket abläuft. */
    val remind: Boolean = true,
)

object Codes {
    fun visibleTo(c: CodeData, ownerId: String, memberId: String): Boolean =
        c.shareAll || ownerId == memberId || memberId in c.sharedWith || (c.kind == CodeKind.TICKET && c.holderId == memberId)

    private fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")

    /** QR-Inhalt zum WLAN-Verbinden (Standardformat, von Android und iOS lesbar). */
    fun wifiQr(c: CodeData): String = "WIFI:T:${c.security ?: "WPA"};S:${esc(c.ssid ?: "")};P:${esc(c.value)};;"
}

/** Tickets & Fahrkarten (0.12.0). */
object Tickets {
    val TYPES = listOf("Deutschlandticket", "Deutschlandticket Jugend / Schüler", "Monatskarte", "Schülerticket", "Einzelfahrschein",
        "Bahnticket", "Flugticket", "Eintrittskarte", "Sonstiges")

    enum class State(val label: String) { NOT_YET("noch nicht gültig"), VALID("gültig"), EXPIRES_SOON("läuft bald ab"), EXPIRED("abgelaufen") }

    fun state(c: CodeData, today: java.time.LocalDate): State {
        val from = c.validFrom?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val to = c.validTo?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        return when {
            from != null && today.isBefore(from) -> State.NOT_YET
            to != null && today.isAfter(to) -> State.EXPIRED
            to != null && !today.plusDays(3).isBefore(to) -> State.EXPIRES_SOON
            else -> State.VALID
        }
    }

    /** Gültigkeit eines Monatstickets (z. B. Deutschlandticket): 1. bis letzter Tag des Monats. */
    fun month(date: java.time.LocalDate): Pair<String, String> {
        val first = date.withDayOfMonth(1)
        return first.toString() to first.plusMonths(1).minusDays(1).toString()
    }

    /** Das gleiche Ticket für den Folgemonat (Abo verlängert sich, Code bleibt oft gleich). */
    fun nextMonth(c: CodeData): CodeData {
        val base = c.validTo?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }?.plusDays(1) ?: java.time.LocalDate.now()
        val (f, t) = month(base)
        return c.copy(validFrom = f, validTo = t)
    }

    /** Wer das Ticket sehen darf: Inhaber, Freigegebene und wer es angelegt hat. */
    fun viewers(c: CodeData, ownerId: String): Set<String> = (setOf(ownerId) + c.sharedWith + listOfNotNull(c.holderId)).toSet()
}

// ====================== Ferien & Feiertage ======================

@Serializable
enum class HolidayType { SCHOOL, PUBLIC }

@Serializable
data class HolidayDto(val name: String, val start: String, val end: String, val type: HolidayType)

@Serializable
data class HolidayList(val subdivision: String, val holidays: List<HolidayDto>, val source: String)

/** Wer hat wann frei / wer betreut die Kinder (Betreuungsplan). */
@Serializable
enum class CareKind(val label: String) { OFF("hat frei"), CARE("betreut") }

@Serializable
data class CarePlanData(
    val from: String,
    val to: String,
    val kind: CareKind,
    /** Familienmitglied … */
    val memberId: String? = null,
    /** … oder jemand außerhalb (z. B. „Oma“). */
    val personName: String? = null,
    /** Betreute Kinder (leer = alle). */
    val childIds: List<String> = emptyList(),
    val note: String? = null,
)

object Holidays {
    private val STATES = mapOf(
        "BW" to "Baden-Württemberg", "BY" to "Bayern", "BE" to "Berlin", "BB" to "Brandenburg", "HB" to "Bremen", "HH" to "Hamburg",
        "HE" to "Hessen", "MV" to "Mecklenburg-Vorpommern", "NI" to "Niedersachsen", "NW" to "Nordrhein-Westfalen", "RP" to "Rheinland-Pfalz",
        "SL" to "Saarland", "SN" to "Sachsen", "ST" to "Sachsen-Anhalt", "SH" to "Schleswig-Holstein", "TH" to "Thüringen",
    )
    val states: List<Pair<String, String>> get() = STATES.map { (k, v) -> "DE-$k" to v }.sortedBy { it.second }

    /** „Thüringen“, „TH“ oder „DE-TH“ → „DE-TH“ (Standard: Thüringen, Entscheidung der Familie). */
    fun subdivision(bundesland: String?): String {
        val b = bundesland?.trim().orEmpty()
        if (b.isEmpty()) return "DE-TH"
        val code = b.uppercase().removePrefix("DE-")
        if (code in STATES) return "DE-$code"
        return STATES.entries.firstOrNull { it.value.equals(b, true) }?.let { "DE-" + it.key } ?: "DE-TH"
    }

    fun stateName(subdivision: String): String = STATES[subdivision.removePrefix("DE-")] ?: subdivision

    fun easter(year: Int): LocalDate {
        val a = year % 19; val b = year / 100; val c = year % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - h - k) % 7; val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31; val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** Gesetzliche Feiertage, offline berechnet (Ersatz, wenn die OpenHolidays-API nicht erreichbar ist). */
    fun publicHolidays(subdivision: String, year: Int): List<HolidayDto> {
        val s = subdivision.removePrefix("DE-")
        val e = easter(year)
        val list = mutableListOf(
            "Neujahr" to LocalDate.of(year, 1, 1), "Karfreitag" to e.minusDays(2), "Ostermontag" to e.plusDays(1),
            "Tag der Arbeit" to LocalDate.of(year, 5, 1), "Christi Himmelfahrt" to e.plusDays(39), "Pfingstmontag" to e.plusDays(50),
            "Tag der Deutschen Einheit" to LocalDate.of(year, 10, 3), "1. Weihnachtstag" to LocalDate.of(year, 12, 25), "2. Weihnachtstag" to LocalDate.of(year, 12, 26),
        )
        if (s in setOf("BW", "BY", "ST")) list += "Heilige Drei Könige" to LocalDate.of(year, 1, 6)
        if (s == "BE" || (s == "MV" && year >= 2023)) list += "Internationaler Frauentag" to LocalDate.of(year, 3, 8)
        if (s in setOf("BW", "BY", "HE", "NW", "RP", "SL")) list += "Fronleichnam" to e.plusDays(60)
        if (s == "SL") list += "Mariä Himmelfahrt" to LocalDate.of(year, 8, 15)
        if (s == "TH" && year >= 2019) list += "Weltkindertag" to LocalDate.of(year, 9, 20)
        if (s in setOf("BB", "HB", "HH", "MV", "NI", "SN", "ST", "SH", "TH")) list += "Reformationstag" to LocalDate.of(year, 10, 31)
        if (s in setOf("BW", "BY", "NW", "RP", "SL")) list += "Allerheiligen" to LocalDate.of(year, 11, 1)
        if (s == "SN") {
            // Buß- und Bettag: Mittwoch vor dem 23. November
            var d = LocalDate.of(year, 11, 22)
            while (d.dayOfWeek != DayOfWeek.WEDNESDAY) d = d.minusDays(1)
            list += "Buß- und Bettag" to d
        }
        return list.sortedBy { it.second }.map { (n, d) -> HolidayDto(n, d.toString(), d.toString(), HolidayType.PUBLIC) }
    }

    fun on(list: List<HolidayDto>, day: LocalDate): List<HolidayDto> =
        list.filter { day.toString() >= it.start && day.toString() <= it.end }

    /** Ferientage (Mo–Fr, ohne Feiertage), an denen kein Elternteil frei hat und niemand betreut. */
    fun uncoveredDays(holiday: HolidayDto, plans: List<CarePlanData>, publicHolidays: List<HolidayDto>, parentIds: Set<String>): List<LocalDate> {
        val start = LocalDate.parse(holiday.start); val end = LocalDate.parse(holiday.end)
        val out = mutableListOf<LocalDate>()
        var d = start
        while (!d.isAfter(end)) {
            val ds = d.toString()
            val workday = d.dayOfWeek.value <= 5 && on(publicHolidays, d).isEmpty()
            val covered = plans.any { p -> ds >= p.from && ds <= p.to && (p.kind == CareKind.CARE || p.memberId in parentIds) }
            if (workday && !covered) out += d
            d = d.plusDays(1)
        }
        return out
    }
}

// ====================== Urlaubsplaner ======================

@Serializable
data class TripData(
    val title: String,
    val destination: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val from: String,
    val to: String,
    val memberIds: List<String> = emptyList(),
    val budgetCents: Long? = null,
    val notes: String? = null,
    val coverMediaId: String? = null,
)

@Serializable
data class PackItemData(
    val tripId: String,
    /** Für wen (null = für alle / gemeinsam). */
    val memberId: String? = null,
    val text: String,
    val packed: Boolean = false,
    val emoji: String? = null,
)

@Serializable
data class TripExpenseData(val tripId: String, val amountCents: Long, val text: String, val date: String, val paidBy: String? = null)

@Serializable
data class TripDocData(val tripId: String, val title: String, val mediaId: String, val mime: String, val note: String? = null)

object Packing {
    /** Vorschläge je nach Person; Kinder bekommen kindgerechte Einträge mit Bild. */
    fun suggestions(child: Boolean, summer: Boolean): List<Pair<String, String>> {
        val common = listOf(
            "Unterhosen" to "🩲", "Socken" to "🧦", "T-Shirts" to "👕", "Hosen" to "👖", "Schlafanzug" to "🛌", "Zahnbürste" to "🪥",
            "Jacke" to "🧥", "Schuhe" to "👟", "Ladekabel" to "🔌",
        )
        val season = if (summer) listOf("Badesachen" to "🩱", "Sonnencreme" to "🧴", "Sonnenhut" to "👒", "Sonnenbrille" to "🕶️")
        else listOf("Mütze" to "🧢", "Handschuhe" to "🧤", "Schal" to "🧣", "Warme Pullover" to "🧶")
        val extra = if (child) listOf("Kuscheltier" to "🧸", "Lieblingsbuch" to "📖", "Spielzeug" to "🪀")
        else listOf("Ausweis / Reisepass" to "🪪", "Krankenkassenkarte" to "💳", "Medikamente" to "💊", "Geldbeutel" to "👛")
        return common + season + extra
    }

    fun emojiFor(text: String): String? = (suggestions(true, true) + suggestions(false, false)).firstOrNull { it.first.equals(text.trim(), true) }?.second
}

// ====================== Medikamente & Arzttermine ======================

@Serializable
data class MedicationData(
    val memberId: String,
    val name: String,
    val dose: String = "",
    /** Uhrzeiten „HH:MM“. */
    val times: List<String>,
    val from: String,
    /** Letzter Tag (inklusive); null = dauerhaft. */
    val to: String? = null,
    val notes: String? = null,
    val active: Boolean = true,
)

@Serializable
data class MedIntakeData(
    val medicationId: String,
    val memberId: String,
    val date: String,
    val time: String,
    val takenAt: Long,
    val takenBy: String? = null,
) {
    companion object {
        fun idFor(medicationId: String, date: String, time: String) = stableId3("intake:$medicationId:$date:$time")
    }
}

@Serializable
enum class AppointmentKind(val label: String, val emoji: String) { DOCTOR("Arzttermin", "🩺"), CHECKUP("Vorsorge", "📋"), VACCINATION("Impfung", "💉"), DENTIST("Zahnarzt", "🦷") }

@Serializable
data class AppointmentData(
    val memberId: String,
    val kind: AppointmentKind,
    val title: String,
    val at: Long,
    val doctor: String? = null,
    val location: String? = null,
    val note: String? = null,
    val done: Boolean = false,
)

data class CheckupDue(val name: String, val from: LocalDate, val to: LocalDate)

object Medications {
    private val time = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    fun validTime(t: String) = time.matches(t)

    fun activeOn(m: MedicationData, day: LocalDate): Boolean {
        if (!m.active) return false
        val from = runCatching { LocalDate.parse(m.from) }.getOrNull() ?: return false
        val to = m.to?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return !day.isBefore(from) && (to == null || !day.isAfter(to))
    }

    /** Kinder-Vorsorge (U- und J-Untersuchungen) mit Zeitfenster ab Geburt. */
    fun checkups(birth: LocalDate): List<CheckupDue> = listOf(
        Triple("U3", 3 to 0, 8 to 0), Triple("U4", 3 * 30 to 1, 4 * 30 + 15 to 1), Triple("U5", 6 * 30 to 1, 7 * 30 to 1),
        Triple("U6", 10 * 30 to 1, 12 * 30 to 1), Triple("U7", 21 * 30 to 1, 24 * 30 to 1), Triple("U7a", 34 * 30 to 1, 36 * 30 to 1),
        Triple("U8", 46 * 30 to 1, 48 * 30 to 1), Triple("U9", 60 * 30 to 1, 64 * 30 to 1),
        Triple("J1", 12 * 365 to 1, 14 * 365 to 1), Triple("J2", 16 * 365 to 1, 17 * 365 + 364 to 1),
    ).map { (name, f, t) ->
        // Wochen (Einheit 0) oder Tage (Einheit 1)
        fun at(v: Pair<Int, Int>) = if (v.second == 0) birth.plusWeeks(v.first.toLong()) else birth.plusDays(v.first.toLong())
        CheckupDue(name, at(f), at(t))
    }

    /** Anstehende oder gerade fällige Vorsorge (Fenster endet frühestens heute, beginnt in ≤ 60 Tagen). */
    fun upcomingCheckups(birth: LocalDate, today: LocalDate): List<CheckupDue> =
        checkups(birth).filter { !it.to.isBefore(today) && ChronoUnit.DAYS.between(today, it.from) <= 60 }
}

// ====================== Familien-Galerie ======================

@Serializable
data class AlbumData(
    val title: String,
    val coverMediaId: String? = null,
    /** null = alle mit Galerie-Recht; sonst nur diese Mitglieder (+ Ersteller und Eltern). */
    val visibleTo: List<String>? = null,
    val description: String? = null,
)

@Serializable
enum class PhotoKind { IMAGE, VIDEO }

@Serializable
data class PhotoData(
    val albumId: String,
    val mediaId: String,
    val kind: PhotoKind = PhotoKind.IMAGE,
    val caption: String? = null,
    val takenAt: Long? = null,
    /** Mitglied → Emoji. */
    val reactions: Map<String, String> = emptyMap(),
    val durationMs: Long? = null,
)

@Serializable
data class PhotoCommentData(val photoId: String, val albumId: String, val text: String, val at: Long)

object Albums {
    fun visibleTo(a: AlbumData, ownerId: String, memberId: String, isParent: Boolean): Boolean =
        a.visibleTo == null || isParent || ownerId == memberId || memberId in a.visibleTo
}

// ====================== Countdowns ======================

@Serializable
data class CountdownData(val title: String, val date: String, val emoji: String = "🎉", val mediaId: String? = null, val showOnHome: Boolean = true)

data class CountdownItem(val title: String, val date: LocalDate, val emoji: String, val auto: Boolean, val id: String? = null)

object Countdowns {
    fun daysUntil(date: LocalDate, today: LocalDate): Long = ChronoUnit.DAYS.between(today, date)

    /** „Noch 12 Tage“ / „Noch 12 × schlafen“ (Kinder) / „Morgen“ / „Heute!“. */
    fun label(date: LocalDate, today: LocalDate, child: Boolean): String = when (val d = daysUntil(date, today)) {
        0L -> "Heute!"
        1L -> if (child) "Noch 1 × schlafen" else "Morgen"
        else -> if (child) "Noch $d × schlafen" else "Noch $d Tage"
    }

    /** Automatische Countdowns: nächste Ferien, Weihnachten, Reisen, Geburtstage (≤ 60 Tage). */
    fun auto(
        today: LocalDate,
        schoolHolidays: List<HolidayDto>,
        trips: List<TripData>,
        birthdays: List<Pair<String, BirthdayInfo>>,
    ): List<CountdownItem> {
        val out = mutableListOf<CountdownItem>()
        schoolHolidays.filter { it.type == HolidayType.SCHOOL && LocalDate.parse(it.start).isAfter(today) && !it.name.contains("schulfrei", true) }
            .minByOrNull { it.start }?.let { out += CountdownItem(it.name, LocalDate.parse(it.start), "🏖️", true) }
        val xmas = LocalDate.of(today.year, 12, 24).let { if (it.isBefore(today)) it.plusYears(1) else it }
        out += CountdownItem("Weihnachten", xmas, "🎄", true)
        trips.mapNotNull { t -> runCatching { LocalDate.parse(t.from) }.getOrNull()?.takeIf { !it.isBefore(today) }?.let { CountdownItem(t.title, it, "✈️", true) } }.forEach { out += it }
        birthdays.forEach { (name, info) ->
            val next = Birthdays.next(info, today)
            if (daysUntil(next, today) <= 60) out += CountdownItem("Geburtstag $name", next, "🎂", true)
        }
        return out
    }
}
