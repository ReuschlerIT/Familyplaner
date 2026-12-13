package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/*
 * Periodenkalender (Zykluskalender).
 * Sehr persönliche Gesundheitsdaten: Der Server speichert sie verschlüsselt und gibt sie nur an die Besitzerin
 * und an ausdrücklich freigegebene Mitglieder (Partner-Modus) heraus – auch Eltern sehen fremde Einträge nicht.
 */

/** Eine Periode (Blutung) ab [start] (yyyy-MM-dd) für [days] Tage. */
@Serializable
data class CyclePeriodData(
    val start: String,
    val days: Int = 5,
    /** Herkunft beim Import, z. B. "pc-backup", "csv", "ics". */
    val source: String? = null,
) {
    companion object {
        fun idFor(memberId: String, start: String): String = Cycles.uuid("cycle-period:$memberId:$start")
    }
}

/** Tagebuch eines Tages (Symptome, Stimmung, Temperatur …). */
@Serializable
data class CycleDayData(
    val date: String,
    /** 0 = keine Angabe, 1 = leicht, 2 = mittel, 3 = stark, 4 = Schmierblutung. */
    val flow: Int = 0,
    val symptoms: List<String> = emptyList(),
    val moods: List<String> = emptyList(),
    /** Basaltemperatur in °C. */
    val temperature: Double? = null,
    val weight: Double? = null,
    val intimate: Boolean = false,
    /** Verhütet (null = keine Angabe). */
    val protectedSex: Boolean? = null,
    /** Eisprungtest: 0 = keiner, 1 = negativ, 2 = positiv. */
    val ovulationTest: Int = 0,
    /** Schwangerschaftstest: 0 = keiner, 1 = negativ, 2 = positiv. */
    val pregnancyTest: Int = 0,
    /** Ausfluss: 0 = keine Angabe, 1 = trocken, 2 = klebrig, 3 = cremig, 4 = wässrig, 5 = spinnbar (Eiweiß). */
    val discharge: Int = 0,
    val pillTaken: Boolean = false,
    val waterGlasses: Int = 0,
    val sleepHours: Double? = null,
    val note: String? = null,
) {
    val isEmpty: Boolean get() = this == CycleDayData(date)

    companion object {
        fun idFor(memberId: String, date: String): String = Cycles.uuid("cycle-day:$memberId:$date")
    }
}

/** Einstellungen der Besitzerin. Liegt genau einmal pro Mitglied vor. */
@Serializable
data class CycleSettingsData(
    /** Zykluslänge, solange noch keine zwei Perioden eingetragen sind (bzw. wenn [autoAverage] aus ist). */
    val cycleLength: Int = 28,
    val periodLength: Int = 5,
    /** Tage vom Eisprung bis zur nächsten Periode (Lutealphase), meist 14. */
    val lutealLength: Int = 14,
    /** Durchschnitt der letzten 6 Zyklen für die Vorhersage verwenden. */
    val autoAverage: Boolean = true,
    /** Fruchtbare Tage und Eisprung anzeigen. */
    val showFertility: Boolean = true,
    /** Erinnerung X Tage vor der nächsten Periode (null = aus). */
    val remindPeriodDaysBefore: Int? = 2,
    /** Erinnerung zu Beginn der fruchtbaren Tage. */
    val remindFertile: Boolean = false,
    /** Tägliche Pillen-Erinnerung (HH:MM) oder null. */
    val pillTime: String? = null,
    /** Unauffällige Texte in Benachrichtigungen („Erinnerung aus deinem Kalender“). */
    val discreetNotifications: Boolean = true,
    /** Partner-Modus: diese Mitglieder dürfen Perioden und Vorhersage sehen (nur lesen). */
    val sharedWith: List<String> = emptyList(),
    /** Freigegebene Mitglieder sehen auch das Tagebuch (Symptome, Notizen …). */
    val shareDetails: Boolean = false,
    /** App-Bereich nur nach Fingerabdruck/PIN öffnen. */
    val lock: Boolean = false,
) {
    companion object {
        fun idFor(memberId: String): String = Cycles.uuid("cycle-settings:$memberId")
    }
}

enum class CycleDayKind { NONE, PERIOD, PREDICTED_PERIOD, FERTILE, OVULATION }

/** Chance, schwanger zu werden (nur eine grobe Schätzung nach Kalendermethode – keine Verhütungsmethode!). */
enum class FertilityChance(val text: String) {
    LOW("Geringe Wahrscheinlichkeit, schwanger zu werden"),
    MEDIUM("Mittlere Wahrscheinlichkeit, schwanger zu werden"),
    HIGH("Hohe Wahrscheinlichkeit, schwanger zu werden"),
}

data class CycleStats(
    /** Gerundete mittlere Zykluslänge (für die Vorhersage). */
    val avgCycle: Int,
    val avgPeriod: Int,
    /** Anzahl Zyklen, aus denen gemittelt wurde. */
    val basedOn: Int,
    val shortest: Int?,
    val longest: Int?,
    /** Unregelmäßig: kürzester und längster der letzten Zyklen liegen mehr als 7 Tage auseinander. */
    val irregular: Boolean,
)

/** Ein abgeschlossener oder laufender Zyklus für die Analyse-Liste. */
data class CycleEntry(
    val start: LocalDate,
    /** Letzter Tag des Zyklus (null = laufender Zyklus). */
    val end: LocalDate?,
    val length: Int,
    val periodDays: Int,
    val ovulation: LocalDate?,
)

data class CyclePrediction(
    val periodStart: LocalDate,
    val periodDays: Int,
    val ovulation: LocalDate,
    val fertileStart: LocalDate,
    val fertileEnd: LocalDate,
)

data class CycleToday(
    val date: LocalDate,
    /** Zyklustag (1 = erster Tag der letzten Periode) oder null ohne Daten. */
    val cycleDay: Int?,
    val kind: CycleDayKind,
    val inPeriodDay: Int?,
    val next: CyclePrediction?,
    /** Tage bis zur nächsten Periode (negativ = überfällig). */
    val daysUntilPeriod: Int?,
    val chance: FertilityChance?,
    val lastStart: LocalDate?,
)

object Cycles {
    /** Zyklen außerhalb dieses Bereichs (z. B. vergessene Einträge) zählen nicht zum Durchschnitt. */
    val PLAUSIBLE = 15..60
    const val AVERAGE_OF = 6

    fun uuid(key: String): String = UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString()

    fun parse(date: String): LocalDate? = runCatching { LocalDate.parse(date.take(10)) }.getOrNull()

    private fun sorted(periods: List<CyclePeriodData>): List<Pair<LocalDate, Int>> =
        periods.mapNotNull { p -> parse(p.start)?.let { it to p.days.coerceIn(1, 15) } }.distinctBy { it.first }.sortedBy { it.first }

    fun stats(periods: List<CyclePeriodData>, settings: CycleSettingsData = CycleSettingsData()): CycleStats {
        val s = sorted(periods)
        val lengths = s.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.first, b.first).toInt() }.filter { it in PLAUSIBLE }.takeLast(AVERAGE_OF)
        val days = s.takeLast(AVERAGE_OF).map { it.second }
        val avgCycle = if (settings.autoAverage && lengths.isNotEmpty()) roundHalfUp(lengths.average()) else settings.cycleLength
        val avgPeriod = if (settings.autoAverage && days.isNotEmpty()) roundHalfUp(days.average()) else settings.periodLength
        return CycleStats(
            avgCycle = avgCycle.coerceIn(PLAUSIBLE),
            avgPeriod = avgPeriod.coerceIn(1, 15),
            basedOn = lengths.size,
            shortest = lengths.minOrNull(),
            longest = lengths.maxOrNull(),
            irregular = lengths.size >= 3 && (lengths.max() - lengths.min()) > 7,
        )
    }

    private fun roundHalfUp(v: Double): Int = (v + 0.5).toInt()

    private fun prediction(start: LocalDate, stats: CycleStats, settings: CycleSettingsData): CyclePrediction {
        val ovulation = start.plusDays((stats.avgCycle - settings.lutealLength.coerceIn(8, 20)).toLong().coerceAtLeast(6))
        return CyclePrediction(start, stats.avgPeriod, ovulation, ovulation.minusDays(5), ovulation.plusDays(1))
    }

    /**
     * Vorhersagen ab dem Zyklus der letzten Periode: Eintrag 0 = Eisprung/fruchtbare Tage des laufenden Zyklus
     * (periodStart = letzte echte Periode), danach die nächsten [count] vorhergesagten Perioden.
     */
    fun predictions(periods: List<CyclePeriodData>, settings: CycleSettingsData, today: LocalDate, count: Int = 12): List<CyclePrediction> {
        val s = sorted(periods)
        val last = s.lastOrNull()?.first ?: return emptyList()
        val stats = stats(periods, settings)
        val out = mutableListOf(prediction(last, stats, settings))
        var next = last.plusDays(stats.avgCycle.toLong())
        // Überfällig: die nächste Periode wird ab heute erwartet, nicht in der Vergangenheit.
        if (next.isBefore(today)) next = today
        repeat(count) {
            out += prediction(next, stats, settings)
            next = next.plusDays(stats.avgCycle.toLong())
        }
        return out
    }

    /** Art jedes Tages im Bereich [from]..[to] (für den Kalender). */
    fun dayKinds(periods: List<CyclePeriodData>, settings: CycleSettingsData, today: LocalDate, from: LocalDate, to: LocalDate): Map<LocalDate, CycleDayKind> {
        val out = HashMap<LocalDate, CycleDayKind>()
        fun mark(start: LocalDate, days: Int, kind: CycleDayKind, override: Boolean) {
            var d = start
            repeat(days) {
                if (!d.isBefore(from) && !d.isAfter(to) && (override || d !in out)) out[d] = kind
                d = d.plusDays(1)
            }
        }
        val s = sorted(periods)
        val preds = predictions(periods, settings, today, count = (ChronoUnit.DAYS.between(today, to) / 20 + 2).toInt().coerceIn(2, 40))
        if (settings.showFertility) {
            // Vergangene Zyklen: Eisprung rückwärts von der jeweils nächsten echten Periode.
            s.zipWithNext { a, b ->
                val len = ChronoUnit.DAYS.between(a.first, b.first).toInt()
                if (len in PLAUSIBLE) {
                    val ov = b.first.minusDays(settings.lutealLength.toLong())
                    mark(ov.minusDays(5), 7, CycleDayKind.FERTILE, false)
                    mark(ov, 1, CycleDayKind.OVULATION, true)
                }
            }
            preds.forEach { p ->
                mark(p.fertileStart, 7, CycleDayKind.FERTILE, false)
                mark(p.ovulation, 1, CycleDayKind.OVULATION, true)
            }
        }
        preds.drop(1).forEach { p -> mark(p.periodStart, p.periodDays, CycleDayKind.PREDICTED_PERIOD, true) }
        s.forEach { (start, days) -> mark(start, days, CycleDayKind.PERIOD, true) }
        return out
    }

    fun today(periods: List<CyclePeriodData>, settings: CycleSettingsData, today: LocalDate): CycleToday {
        val s = sorted(periods).filter { !it.first.isAfter(today) }
        val last = s.lastOrNull()
        if (last == null) return CycleToday(today, null, CycleDayKind.NONE, null, null, null, null, null)
        val preds = predictions(periods, settings, today, count = 2)
        val next = preds.getOrNull(1)
        val cycleDay = ChronoUnit.DAYS.between(last.first, today).toInt() + 1
        val inPeriod = if (cycleDay <= last.second) cycleDay else null
        val current = preds.first()
        val kind = when {
            inPeriod != null -> CycleDayKind.PERIOD
            next != null && !today.isBefore(next.periodStart) -> CycleDayKind.PREDICTED_PERIOD
            settings.showFertility && today == current.ovulation -> CycleDayKind.OVULATION
            settings.showFertility && !today.isBefore(current.fertileStart) && !today.isAfter(current.fertileEnd) -> CycleDayKind.FERTILE
            else -> CycleDayKind.NONE
        }
        val chance = when (kind) {
            CycleDayKind.OVULATION, CycleDayKind.FERTILE -> FertilityChance.HIGH
            else -> {
                val nearFertile = !today.isBefore(current.fertileStart.minusDays(3)) && !today.isAfter(current.fertileEnd.plusDays(2))
                if (nearFertile) FertilityChance.MEDIUM else FertilityChance.LOW
            }
        }
        // Erwarteter Beginn ohne Verschiebung auf heute: negativ = überfällig.
        val expected = last.first.plusDays(stats(periods, settings).avgCycle.toLong())
        val until = ChronoUnit.DAYS.between(today, expected).toInt()
        return CycleToday(today, cycleDay, kind, inPeriod, next, until, if (settings.showFertility) chance else null, last.first)
    }

    /** Liste der Zyklen, neueste zuerst. */
    fun history(periods: List<CyclePeriodData>, settings: CycleSettingsData, today: LocalDate): List<CycleEntry> {
        val s = sorted(periods).filter { !it.first.isAfter(today) }
        return s.mapIndexed { i, (start, days) ->
            val nextStart = s.getOrNull(i + 1)?.first
            val end = nextStart?.minusDays(1)
            val length = ChronoUnit.DAYS.between(start, nextStart ?: today).toInt() + (if (nextStart == null) 1 else 0)
            val ov = nextStart?.minusDays(settings.lutealLength.toLong())?.takeIf { it.isAfter(start) }
                ?: start.plusDays((stats(periods, settings).avgCycle - settings.lutealLength).toLong())
            CycleEntry(start, end, length, days, ov)
        }.reversed()
    }

    /**
     * Fügt einen Periodentag hinzu: verlängert eine angrenzende Periode oder legt eine neue an.
     * Liefert die geänderte bzw. neue Periode (alter Start, neue Daten).
     */
    fun addPeriodDay(periods: List<CyclePeriodData>, day: LocalDate, defaultDays: Int): Pair<String?, CyclePeriodData> {
        val s = periods.mapNotNull { p -> parse(p.start)?.let { it to p } }
        // Tag direkt nach (oder bis 2 Tage nach) einer Periode: verlängern
        s.firstOrNull { (start, p) -> !day.isBefore(start) && ChronoUnit.DAYS.between(start, day) < p.days + 2 }?.let { (start, p) ->
            val days = maxOf(p.days, ChronoUnit.DAYS.between(start, day).toInt() + 1)
            return p.start to p.copy(days = days.coerceAtMost(15))
        }
        // Tag kurz vor einer Periode: Start vorziehen
        s.firstOrNull { (start, _) -> day.isBefore(start) && ChronoUnit.DAYS.between(day, start) <= 2 }?.let { (start, p) ->
            return p.start to p.copy(start = day.toString(), days = (p.days + ChronoUnit.DAYS.between(day, start).toInt()).coerceAtMost(15))
        }
        return null to CyclePeriodData(day.toString(), defaultDays.coerceIn(1, 15))
    }

    /** Entfernt einen Periodentag. Liefert (alter Start, neue Periode oder null = Periode löschen) oder null, wenn der Tag keiner ist. */
    fun removePeriodDay(periods: List<CyclePeriodData>, day: LocalDate): Pair<String, CyclePeriodData?>? {
        val (start, p) = periods.mapNotNull { p -> parse(p.start)?.let { it to p } }
            .firstOrNull { (start, p) -> !day.isBefore(start) && ChronoUnit.DAYS.between(start, day) < p.days } ?: return null
        val offset = ChronoUnit.DAYS.between(start, day).toInt()
        return when {
            p.days <= 1 -> p.start to null
            offset == 0 -> p.start to p.copy(start = day.plusDays(1).toString(), days = p.days - 1)
            else -> p.start to p.copy(days = offset)
        }
    }

    // ------------------------------------------------------------------ Import

    data class ImportResult(
        val periods: List<CyclePeriodData>,
        val days: List<CycleDayData>,
        val format: String,
        val settings: CycleSettingsData? = null,
    )

    /** Erkennt das Format an Inhalt und Dateiname und liest Perioden (und, wenn vorhanden, Tagebuch-Einträge). */
    fun import(bytes: ByteArray, fileName: String? = null, defaultDays: Int = 5): ImportResult {
        val name = fileName.orEmpty().lowercase()
        if (bytes.size > 4 && bytes[0] == 0xAC.toByte() && bytes[1] == 0xED.toByte()) return importPeriodCalendarBackup(bytes)
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return importPeriodCalendarZip(bytes)
        val text = String(bytes, StandardCharsets.UTF_8).removePrefix("﻿")
        if (name.endsWith(".ics") || text.contains("BEGIN:VCALENDAR")) return importIcs(text, defaultDays)
        val trimmed = text.trimStart()
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) runCatching { return importJson(trimmed, defaultDays) }
        return importText(text, defaultDays)
    }

    /**
     * Sicherung der App „Periodenkalender“ (Dateiendung .pc): Java-Objektstrom mit einer ZIP-Datei,
     * darin JSON-Dateien, deren Zeichen an geraden Stellen mit „Period“ verschleiert sind.
     */
    fun importPeriodCalendarBackup(bytes: ByteArray): ImportResult {
        val out = ByteArrayOutputStream()
        var i = 4 // Magic + Version
        while (i < bytes.size) {
            when (bytes[i].toInt() and 0xFF) {
                0x77 -> { val n = bytes[i + 1].toInt() and 0xFF; out.write(bytes, i + 2, n); i += 2 + n }
                0x7A -> {
                    val n = ((bytes[i + 1].toInt() and 0xFF) shl 24) or ((bytes[i + 2].toInt() and 0xFF) shl 16) or
                        ((bytes[i + 3].toInt() and 0xFF) shl 8) or (bytes[i + 4].toInt() and 0xFF)
                    out.write(bytes, i + 5, n); i += 5 + n
                }
                else -> break
            }
        }
        val raw = out.toByteArray()
        val zipAt = indexOf(raw, byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        require(zipAt >= 0) { "Keine Daten in der Sicherung gefunden." }
        return importPeriodCalendarZip(raw.copyOfRange(zipAt, raw.size))
    }

    fun importPeriodCalendarZip(zip: ByteArray): ImportResult {
        val files = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name.substringAfterLast('/')
                if (n.endsWith(".period") || n.endsWith(".note") || n.endsWith(".user")) files[n.substringAfter('.')] = String(z.readBytes(), StandardCharsets.UTF_8)
            }
        }
        val periodsJson = files["period"]?.let { deobfuscate(it) } ?: throw IllegalArgumentException("Die Sicherung enthält keine Perioden.")
        val periods = (Json.parseToJsonElement(periodsJson) as JsonArray).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            if (o.bool("pregnancy") == true) return@mapNotNull null
            val start = o.str("date_str")?.takeIf { parse(it) != null } ?: o.long("start")?.let { epochDay(it) } ?: return@mapNotNull null
            // „period“ zählt die Tage nach dem ersten Tag (4 = 5 Tage).
            val days = ((o.int("period") ?: 4) + 1).coerceIn(1, 15)
            CyclePeriodData(start, days, "pc-backup")
        }.distinctBy { it.start }.sortedBy { it.start }
        val days = files["note"]?.let { deobfuscate(it) }?.let { json ->
            (Json.parseToJsonElement(json) as JsonArray).mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val date = o.str("date_str")?.takeIf { parse(it) != null } ?: o.long("date")?.let { epochDay(it) } ?: return@mapNotNull null
                val temp = o.double("temperature")?.takeIf { it in 34.0..43.0 }
                val weight = o.double("weight")?.takeIf { it > 0 }
                val condom = o.int("condom_int")
                val ovu = o.int("ovulation_test") ?: 0
                val preg = o.int("pregnancyTest") ?: 0
                CycleDayData(
                    date = date,
                    temperature = temp,
                    weight = weight,
                    intimate = o.bool("intimate") == true,
                    protectedSex = if (o.bool("intimate") == true) when { o.bool("condom") == true || condom == 1 -> true; condom == 0 -> false; else -> null } else null,
                    ovulationTest = if (ovu > 0) (if (ovu >= 2) 2 else 1) else 0,
                    pregnancyTest = if (preg > 0) (if (preg >= 2) 2 else 1) else 0,
                    note = o.str("note")?.trim()?.takeIf { it.isNotEmpty() }?.take(1000),
                ).takeUnless { it.isEmpty }
            }
        }.orEmpty()
        return ImportResult(periods, days, "Periodenkalender-Sicherung (.pc)")
    }

    /** Zeichen an geraden Stellen (außer dem letzten) sind mit „Period“ per XOR verschleiert. */
    fun deobfuscate(s: String): String {
        val key = "Period"
        val c = s.toCharArray()
        var i = 0
        while (i < c.size - 1) {
            c[i] = (c[i].code xor key[(i / 2) % key.length].code).toChar()
            i += 2
        }
        return String(c)
    }

    /** Kalenderdatei (.ics): jedes ganztägige Ereignis ist eine Periode. Gibt es Titel mit „Periode/Menstruation“, nur diese. */
    fun importIcs(text: String, defaultDays: Int = 5): ImportResult {
        val unfolded = text.replace(Regex("\r?\n[ \t]"), "")
        val events = unfolded.split("BEGIN:VEVENT").drop(1).map { it.substringBefore("END:VEVENT") }
        data class Ev(val summary: String, val start: LocalDate, val end: LocalDate?)
        fun dateOf(line: String?): LocalDate? = line?.substringAfterLast(':')?.trim()?.take(8)?.let {
            runCatching { LocalDate.parse(it, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
        }
        val evs = events.mapNotNull { e ->
            val lines = e.lines()
            val start = dateOf(lines.firstOrNull { it.startsWith("DTSTART") }) ?: return@mapNotNull null
            val endLine = lines.firstOrNull { it.startsWith("DTEND") }
            val isDate = lines.firstOrNull { it.startsWith("DTSTART") }?.contains("VALUE=DATE") == true || endLine?.contains("VALUE=DATE") == true
            // DTEND bei ganztägigen Ereignissen ist exklusiv.
            val end = dateOf(endLine)?.let { if (isDate) it.minusDays(1) else it }
            Ev(lines.firstOrNull { it.startsWith("SUMMARY") }?.substringAfter(':')?.trim().orEmpty(), start, end)
        }
        val keyword = Regex("perio|menstru|mens\\b|blutung|tage\\b", RegexOption.IGNORE_CASE)
        val chosen = if (evs.any { keyword.containsMatchIn(it.summary) }) evs.filter { keyword.containsMatchIn(it.summary) } else evs
        val ranges = chosen.map { e ->
            val end = e.end?.takeIf { !it.isBefore(e.start) } ?: e.start
            e.start to end
        }
        return ImportResult(mergeDays(ranges, defaultDays, "ics"), emptyList(), "Kalenderdatei (.ics)")
    }

    /** JSON-Export anderer Apps: sucht Objekte mit Datum und Periodenangabe (z. B. „period“, „flow“, „bleeding“). */
    fun importJson(text: String, defaultDays: Int = 5): ImportResult {
        val root = Json.parseToJsonElement(text)
        val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
        fun visit(el: kotlinx.serialization.json.JsonElement) {
            when (el) {
                is JsonArray -> el.forEach { visit(it) }
                is JsonObject -> {
                    val date = listOf("date", "day", "start", "startDate", "start_date", "date_str").firstNotNullOfOrNull { k -> el.str(k)?.let { findDates(it).firstOrNull() } }
                    val end = listOf("end", "endDate", "end_date").firstNotNullOfOrNull { k -> el.str(k)?.let { findDates(it).firstOrNull() } }
                    val type = (el.str("type") ?: el.str("category") ?: "").lowercase()
                    val isPeriod = listOf("period", "flow", "bleeding", "menstruation").any { k -> el[k]?.let { v -> v !is JsonPrimitive || (v.booleanOrNull != false && v.content != "0" && v.content.isNotBlank() && v.content != "none") } == true } ||
                        type.contains("period") || type.contains("bleeding") || type.contains("menstru")
                    if (date != null && isPeriod) ranges += date to (end ?: date)
                    el.values.forEach { if (it is JsonArray || it is JsonObject) visit(it) }
                }
                else -> {}
            }
        }
        visit(root)
        require(ranges.isNotEmpty()) { "In der Datei wurden keine Perioden gefunden." }
        return ImportResult(mergeDays(ranges, defaultDays, "json"), emptyList(), "JSON-Datei")
    }

    /**
     * CSV oder Text: jede Zeile mit Datum. Zwei Daten in einer Zeile = Zeitraum, Datum + Zahl bis 15 = Start + Tage,
     * einzelne Daten werden zu zusammenhängenden Perioden gruppiert (einzelne Tage = Periodenbeginn).
     */
    fun importText(text: String, defaultDays: Int = 5): ImportResult {
        val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
        text.lines().forEach { line ->
            val dates = findDates(line)
            when {
                dates.size >= 2 -> ranges += dates[0] to dates[1]
                dates.size == 1 -> {
                    val rest = line.replace(DATE_PATTERN, " ")
                    val n = Regex("(?<![\\d.])(\\d{1,2})(?![\\d.])").findAll(rest).map { it.value.toInt() }.firstOrNull { it in 1..15 }
                    ranges += if (n != null) dates[0] to dates[0].plusDays((n - 1).toLong()) else dates[0] to dates[0]
                }
            }
        }
        require(ranges.isNotEmpty()) { "In der Datei wurden keine Daten gefunden." }
        return ImportResult(mergeDays(ranges, defaultDays, "csv"), emptyList(), "Text/CSV-Datei")
    }

    private val DATE_PATTERN = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})|(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})|(\\d{1,2})/(\\d{1,2})/(\\d{4})")

    fun findDates(s: String): List<LocalDate> = DATE_PATTERN.findAll(s).mapNotNull { m ->
        val g = m.groupValues
        runCatching {
            when {
                g[1].isNotEmpty() -> LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
                g[4].isNotEmpty() -> LocalDate.of(g[6].toInt(), g[5].toInt(), g[4].toInt())
                // 03/14/2026 (US) oder 14/03/2026 (EU): eindeutig nur, wenn eine Zahl > 12 ist; sonst Tag/Monat.
                else -> if (g[7].toInt() <= 12 && g[8].toInt() > 12) LocalDate.of(g[9].toInt(), g[7].toInt(), g[8].toInt())
                        else LocalDate.of(g[9].toInt(), g[8].toInt(), g[7].toInt())
            }
        }.getOrNull()
    }.toList()

    /** Zeiträume zu Perioden zusammenfassen: Lücken bis 1 Tag gehören zur selben Periode. */
    fun mergeDays(ranges: List<Pair<LocalDate, LocalDate>>, defaultDays: Int, source: String): List<CyclePeriodData> {
        val sorted = ranges.map { (a, b) -> if (b.isBefore(a)) b to a else a to b }
            .filter { ChronoUnit.DAYS.between(it.first, it.second) < 15 }.sortedBy { it.first }
        val merged = mutableListOf<Pair<LocalDate, LocalDate>>()
        for (r in sorted) {
            val last = merged.lastOrNull()
            if (last != null && ChronoUnit.DAYS.between(last.second, r.first) <= 2) merged[merged.size - 1] = last.first to maxOf(last.second, r.second)
            else merged += r
        }
        return merged.map { (a, b) ->
            val days = ChronoUnit.DAYS.between(a, b).toInt() + 1
            CyclePeriodData(a.toString(), (if (days == 1) defaultDays else days).coerceIn(1, 15), source)
        }
    }

    /** CSV-Export (Semikolon) für eigene Sicherungen oder andere Apps. */
    fun exportCsv(periods: List<CyclePeriodData>, days: List<CycleDayData>): String = buildString {
        appendLine("Periodenbeginn;Periodenende;Tage")
        sorted(periods).forEach { (start, d) -> appendLine("$start;${start.plusDays((d - 1).toLong())};$d") }
        if (days.isNotEmpty()) {
            appendLine()
            appendLine("Datum;Blutung;Symptome;Stimmung;Temperatur;Gewicht;Intim;Verhütet;Eisprungtest;Notiz")
            days.sortedBy { it.date }.forEach { d ->
                appendLine(listOf(d.date, d.flow.toString(), d.symptoms.joinToString(","), d.moods.joinToString(","), d.temperature?.toString().orEmpty(),
                    d.weight?.toString().orEmpty(), if (d.intimate) "ja" else "", when (d.protectedSex) { true -> "ja"; false -> "nein"; null -> "" },
                    when (d.ovulationTest) { 1 -> "negativ"; 2 -> "positiv"; else -> "" }, d.note.orEmpty().replace(';', ',').replace('\n', ' ')).joinToString(";"))
            }
        }
    }

    private fun epochDay(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.of("Europe/Berlin")).toLocalDate().toString()

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.content
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.content?.toLongOrNull()
    private fun JsonObject.double(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull

    /** Auswahl für das Tagebuch. */
    val SYMPTOMS = listOf(
        "cramps" to "🤕 Krämpfe", "headache" to "🤯 Kopfschmerzen", "backache" to "🦴 Rückenschmerzen", "breasts" to "🍈 Brustspannen",
        "bloating" to "🎈 Blähbauch", "acne" to "🔴 Pickel", "nausea" to "🤢 Übelkeit", "tired" to "😴 Müdigkeit",
        "cravings" to "🍫 Heißhunger", "diarrhea" to "🚽 Verdauung", "insomnia" to "🌙 Schlafprobleme", "dizzy" to "💫 Schwindel",
    )
    val MOODS = listOf(
        "happy" to "😊 Fröhlich", "calm" to "😌 Ruhig", "energetic" to "⚡ Energiegeladen", "sensitive" to "🥺 Empfindlich",
        "sad" to "😢 Traurig", "irritable" to "😠 Gereizt", "anxious" to "😰 Ängstlich", "stressed" to "😵 Gestresst",
    )
    val FLOWS = listOf(1 to "Leicht", 2 to "Mittel", 3 to "Stark", 4 to "Schmierblutung")
}
