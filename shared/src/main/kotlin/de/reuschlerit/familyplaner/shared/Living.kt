package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/*
 * Version 0.10.0: Smart-Home-Szenen und Ortsautomatik, Vorrat mit Barcode, Einkauf nach Laden,
 * Tagesablauf für Kinder, Abfahrten (Bus & Bahn), Server-Zustand.
 */

private fun livingId(key: String): String = java.util.UUID.nameUUIDFromBytes(key.toByteArray()).toString()

// =====================================================================================
// Smart-Home: Szenen und Automatik
// =====================================================================================

/** Eine Aktion: Gerät (oder „light.*“ = alle Lichter) ein- oder ausschalten. */
@Serializable
data class SmartAction(val entityId: String, val action: String = "off")

/** Eigene Szene, z. B. „Gute Nacht“: mehrere Geräte auf einen Tipp. Nur Eltern legen sie an. */
@Serializable
data class SmartSceneData(
    val name: String,
    val emoji: String = "✨",
    val actions: List<SmartAction> = emptyList(),
    /** Kinder mit Schreibrecht für Smart-Home (und der Infoscreen) dürfen sie starten. */
    val kidsMayRun: Boolean = false,
)

@Serializable
enum class SmartTrigger(val label: String) {
    FIRST_ARRIVES("Die erste Person kommt an"),
    LAST_LEAVES("Die letzte Person geht"),
    MEMBER_ARRIVES("Bestimmte Person kommt an"),
    MEMBER_LEAVES("Bestimmte Person geht"),
}

/** Automatik nach Ort: Wenn [trigger] an der Zone [zoneId] eintritt, Szene starten bzw. Aktionen ausführen. */
@Serializable
data class SmartAutomationData(
    val name: String,
    val trigger: SmartTrigger = SmartTrigger.FIRST_ARRIVES,
    val zoneId: String,
    val memberId: String? = null,
    val sceneId: String? = null,
    val actions: List<SmartAction> = emptyList(),
    /** Nur in diesem Zeitraum (Minuten seit Mitternacht, über Mitternacht möglich); null = immer. */
    val fromMinute: Int? = null,
    val toMinute: Int? = null,
    /** Nur wenn es dunkel ist (nach Sonnenuntergang/vor Sonnenaufgang, grob 18–7 Uhr im Winter). */
    val onlyDark: Boolean = false,
    val active: Boolean = true,
    /** Eltern bekommen eine Nachricht, wenn die Automatik geschaltet hat. */
    val notify: Boolean = true,
    /** Vom Server gesetzt. */
    val lastRunAt: Long? = null,
)

object SmartScenes {
    private val ENTITY = Regex("^[a-z_]+\\.([a-z0-9_]+|\\*)$")
    val DOMAIN_ALL = setOf("light", "switch", "fan", "media_player", "cover")

    fun validAction(a: SmartAction): Boolean {
        if (!ENTITY.matches(a.entityId) || a.action !in setOf("on", "off", "toggle")) return false
        val d = SmartHome.domainOf(a.entityId)
        return if (a.entityId.endsWith(".*")) d in DOMAIN_ALL else d in SmartHome.SWITCHABLE
    }

    fun label(a: SmartAction, names: Map<String, String> = emptyMap()): String {
        val what = if (a.entityId.endsWith(".*")) when (SmartHome.domainOf(a.entityId)) {
            "light" -> "Alle Lichter"; "switch" -> "Alle Schalter"; "fan" -> "Alle Ventilatoren"
            "media_player" -> "Alle Lautsprecher/TVs"; "cover" -> "Alle Rollläden"; else -> a.entityId
        } else names[a.entityId] ?: a.entityId
        return what + " " + when (a.action) { "on" -> "an"; "off" -> "aus"; else -> "umschalten" }
    }

    /** Liegt [minute] im Zeitraum (auch über Mitternacht)? */
    fun inWindow(minute: Int, from: Int?, to: Int?): Boolean {
        if (from == null || to == null || from == to) return true
        return if (from < to) minute in from until to else minute >= from || minute < to
    }

    /** Grobe Dunkelheit ohne Internet: Sonnenzeiten für Mitteleuropa nach Monat. */
    fun isDark(t: LocalDateTime): Boolean {
        val (rise, set) = when (t.monthValue) {
            12, 1 -> 8 to 16; 2, 11 -> 7 to 17; 3, 10 -> 7 to 18; 4, 9 -> 6 to 19; 5, 8 -> 5 to 20; else -> 5 to 21
        }
        return t.hour < rise || t.hour >= set
    }

    /**
     * Soll die Automatik bei diesem Zonenwechsel laufen?
     * [insideBefore] = wer vorher in der Zone war (ohne die auslösende Person), [inside] = ob sie jetzt drin ist.
     */
    fun fires(a: SmartAutomationData, memberId: String, inside: Boolean, othersInside: Int, at: LocalDateTime): Boolean {
        if (!a.active) return false
        val ok = when (a.trigger) {
            SmartTrigger.FIRST_ARRIVES -> inside && othersInside == 0
            SmartTrigger.LAST_LEAVES -> !inside && othersInside == 0
            SmartTrigger.MEMBER_ARRIVES -> inside && memberId == a.memberId
            SmartTrigger.MEMBER_LEAVES -> !inside && memberId == a.memberId
        }
        if (!ok) return false
        if (!inWindow(at.hour * 60 + at.minute, a.fromMinute, a.toMinute)) return false
        return !a.onlyDark || isDark(at)
    }
}

// =====================================================================================
// Vorrat
// =====================================================================================

@Serializable
data class PantryItemData(
    val name: String,
    val barcode: String? = null,
    val brand: String? = null,
    val quantity: Int = 1,
    val unit: String? = null,
    /** Kühlschrank, Tiefkühler, Keller … */
    val place: String? = null,
    /** Mindesthaltbarkeit „YYYY-MM-DD“. */
    val expiresOn: String? = null,
    /** Wird der Bestand so klein (oder 0), kommt der Artikel auf die Einkaufsliste. */
    val minQuantity: Int = 0,
    /** Automatisch auf die Einkaufsliste, wenn leer bzw. unter dem Mindestbestand. */
    val autoShopping: Boolean = true,
    val store: String? = null,
    val category: String? = null,
    val mediaId: String? = null,
    /** Vom Server gesetzt: steht gerade auf der Einkaufsliste. */
    val onShoppingList: Boolean = false,
)

/** Antwort der Barcode-Suche (Open Food Facts über den Server). */
@Serializable
data class ProductInfo(val barcode: String, val name: String? = null, val brand: String? = null, val quantity: String? = null, val category: String? = null, val found: Boolean = false)

object Pantry {
    val PLACES = listOf("Kühlschrank", "Tiefkühler", "Vorratsschrank", "Keller", "Bad", "Putzschrank")

    fun isLow(p: PantryItemData) = p.quantity <= p.minQuantity

    fun daysLeft(p: PantryItemData, today: LocalDate): Long? =
        p.expiresOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { ChronoUnit.DAYS.between(today, it) }

    /** Bald ablaufend (≤ [days] Tage) oder schon abgelaufen, nach Datum sortiert. */
    fun expiring(items: List<PantryItemData>, today: LocalDate, days: Int = 3): List<PantryItemData> =
        items.filter { it.quantity > 0 && (daysLeft(it, today) ?: Long.MAX_VALUE) <= days }.sortedBy { it.expiresOn }

    fun validBarcode(code: String) = code.length in 6..14 && code.all { it.isDigit() }

    /** Einkaufslisten-Eintrag zum Vorrat (gleicher Name, nicht abgehakt)? */
    fun matches(shopping: ShoppingItemData, item: PantryItemData) = !shopping.checked && shopping.name.trim().equals(item.name.trim(), ignoreCase = true)
}

// =====================================================================================
// Einkauf nach Laden
// =====================================================================================

object Shops {
    /** Läden = Zonen mit „Laden“-Haken; der Name der Zone ist der Laden. */
    fun names(zones: List<ZoneData>): List<String> = zones.filter { it.store }.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

    /** Offene Einträge für diesen Laden (genau dieser Laden; [includeAny] = auch ohne Laden-Angabe). */
    fun openFor(items: List<ShoppingItemData>, store: String, includeAny: Boolean = false): List<ShoppingItemData> =
        items.filter { !it.checked && (it.store?.equals(store, true) == true || (includeAny && it.store.isNullOrBlank())) }
}

// =====================================================================================
// Tagesablauf für Kinder
// =====================================================================================

@Serializable
data class DayPlanStep(val id: String, val text: String, val emoji: String = "✅", val mediaId: String? = null)

/** Bildplan, z. B. „Morgens“: Zähne putzen, anziehen, Schultasche packen. Kinder haken selbst ab. */
@Serializable
data class DayPlanData(
    val memberId: String,
    val title: String,
    val emoji: String = "🌅",
    val steps: List<DayPlanStep> = emptyList(),
    /** Wochentage 1 = Montag … 7 = Sonntag. */
    val days: List<Int> = listOf(1, 2, 3, 4, 5),
    /** Zeitraum „HH:mm“ (optional): am Infoscreen nur dann groß zeigen. */
    val from: String? = null,
    val to: String? = null,
    /** Erledigt: Datum „YYYY-MM-DD“ → Schritt-IDs. Nur die letzten Tage werden behalten. */
    val done: Map<String, List<String>> = emptyMap(),
    /** Punkte (Level) für jeden komplett geschafften Tag. */
    val points: Int = 0,
)

object DayPlans {
    fun today(p: DayPlanData, date: LocalDate) = date.dayOfWeek.value in p.days
    fun doneOn(p: DayPlanData, date: LocalDate): Set<String> = p.done[date.toString()].orEmpty().toSet()
    fun complete(p: DayPlanData, date: LocalDate) = p.steps.isNotEmpty() && p.steps.all { it.id in doneOn(p, date) }

    /** Jetzt im Zeitraum (ohne Zeitraum: den ganzen Tag)? */
    fun current(p: DayPlanData, now: LocalDateTime): Boolean {
        if (!today(p, now.toLocalDate())) return false
        val f = p.from?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return true
        val t = p.to?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return true
        val n = now.toLocalTime()
        return if (f <= t) !n.isBefore(f) && n.isBefore(t) else !n.isBefore(f) || n.isBefore(t)
    }

    /** Schritt an- oder abhaken; ältere Tage (> 14) fallen weg. */
    fun toggle(p: DayPlanData, date: LocalDate, stepId: String): DayPlanData {
        val cur = doneOn(p, date)
        val next = if (stepId in cur) cur - stepId else cur + stepId
        val keep = p.done.filterKeys { k -> runCatching { !LocalDate.parse(k).isBefore(date.minusDays(14)) }.getOrDefault(false) }
        return p.copy(done = keep + (date.toString() to p.steps.map { it.id }.filter { it in next }))
    }

    /** Nur das Abhaken übernehmen (Kinder und Infoscreen dürfen nichts anderes ändern). */
    fun mergeDone(old: DayPlanData, new: DayPlanData, today: LocalDate): DayPlanData {
        val allowed = setOf(today.toString(), today.minusDays(1).toString())
        val ids = old.steps.map { it.id }.toSet()
        val merged = old.done.toMutableMap()
        allowed.forEach { d ->
            val n = new.done[d]
            if (n != null) merged[d] = n.filter { it in ids }.distinct() else merged.remove(d)
        }
        return old.copy(done = merged)
    }
}

// =====================================================================================
// Abfahrten (Bus & Bahn)
// =====================================================================================

@Serializable
enum class DayType(val label: String) { WEEKDAY("Montag – Freitag"), SATURDAY("Samstag"), SUNDAY("Sonn- und Feiertag") }

@Serializable
data class TransitLine(
    val line: String,
    val direction: String,
    val emoji: String = "🚌",
    /** Abfahrtszeiten „HH:mm“ je Tagesart. */
    val times: Map<DayType, List<String>> = emptyMap(),
    /**
     * 0.16.5: Freitag, wenn er vom Rest der Woche abweicht (Aushang „Montag – Donnerstag | Freitag“). Leer = wie WEEKDAY.
     * Eigenes Feld statt neuer Tagesart, damit ältere Apps den Fahrplan weiter lesen können.
     */
    val friday: List<String> = emptyList(),
)

/** Ein erkanntes Wort mit Lage im Foto (Pixel). */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
    val height get() = bottom - top
}

/** Aus einem Aushang-Foto erkannte Tabelle. Leere Listen = Spalte nicht gefunden. */
data class TimetableScan(
    val weekday: List<String> = emptyList(),
    /** Nur gesetzt, wenn der Aushang Freitag getrennt von Montag – Donnerstag zeigt. */
    val friday: List<String> = emptyList(),
    val saturday: List<String> = emptyList(),
    val sunday: List<String> = emptyList(),
    /** true: Spalte „Montag – Donnerstag“ (Freitag eigene Spalte). */
    val splitFriday: Boolean = false,
    val line: String? = null,
    val direction: String? = null,
) {
    val columns get() = listOf(weekday, friday, saturday, sunday).count { it.isNotEmpty() }
}

/** Fahrplan einer Haltestelle (abgetippt oder vom Fahrplanaushang fotografiert). */
@Serializable
data class StopTimetableData(
    val stop: String,
    val lines: List<TransitLine> = emptyList(),
    /** Fußweg zur Haltestelle in Minuten: Abfahrten, die nicht mehr erreichbar sind, werden ausgeblendet. */
    val walkMinutes: Int = 0,
    val note: String? = null,
)

data class Departure(val stop: String, val line: String, val direction: String, val emoji: String, val at: LocalDateTime)

object Departures {
    private val HHMM = Regex("""\b([01]?\d|2[0-3])[:.]([0-5]\d)\b""")
    private val ROW = Regex("""^\s*([01]?\d|2[0-3])\s*[|:;,.\-]?\s+((?:[0-5]\d\D{0,3}\s*)+)$""")
    private val MIN = Regex("""\b([0-5]\d)\b""")

    fun dayType(date: LocalDate, holidays: Set<LocalDate> = emptySet()): DayType = when {
        date in holidays || date.dayOfWeek == DayOfWeek.SUNDAY -> DayType.SUNDAY
        date.dayOfWeek == DayOfWeek.SATURDAY -> DayType.SATURDAY
        else -> DayType.WEEKDAY
    }

    fun normalize(times: Collection<String>): List<String> = times.mapNotNull { t ->
        runCatching { LocalTime.parse(t.trim().padStart(5, '0').replace('.', ':')) }.getOrNull()?.toString()
    }.distinct().sorted()

    /**
     * Abfahrtszeiten aus erkanntem Text eines Fahrplanaushangs.
     * Versteht „6:05 6:25“ wie auch die übliche Tabelle „Stunde  Minuten“ („6 | 05 25 45“).
     */
    fun parseTimes(text: String): List<String> {
        val out = mutableListOf<String>()
        text.lines().forEach { raw ->
            val line = raw.trim()
            val row = ROW.find(line)
            if (row != null && !line.contains(':')) {
                val h = row.groupValues[1].toInt()
                MIN.findAll(row.groupValues[2]).forEach { out += "%02d:%s".format(h, it.groupValues[1]) }
            } else HHMM.findAll(line).forEach { m -> out += "%02d:%s".format(m.groupValues[1].toInt(), m.groupValues[2]) }
        }
        return normalize(out)
    }

    // ---------------------------------------------------------------- Aushang als Tabelle (0.16.5)

    private enum class Col { WEEKDAY, FRIDAY, SATURDAY, SUNDAY }

    private fun norm(s: String) = s.lowercase().replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace("ß", "ss")

    private fun headerCol(word: String): Col? {
        val w = norm(word).trim(' ', ',', '/', '-', '–', ':', '.')
        return when {
            w == "montag" || w == "mo" || w.startsWith("werktag") || w == "mo-fr" || w == "mo-do" || w == "mo–fr" || w == "mo–do" -> Col.WEEKDAY
            w == "freitag" || w == "fr" -> Col.FRIDAY
            w == "samstag" || w == "sonnabend" || w == "sa" -> Col.SATURDAY
            w == "sonntag" || w == "feiertag" || w == "so" || w.startsWith("sonn-") || w == "sonn" -> Col.SUNDAY
            else -> null
        }
    }

    /** Minuten aus einem Tabellenwort („05“, „24ı“, „35N“, „15●17●25“, „05z09ı“). */
    internal fun minutesIn(text: String): List<String> =
        // „O5“ → „05“ (häufiger Lesefehler bei kurzen Zahlen)
        Regex("""\d+""").findAll(if (text.length <= 6) text.replace('O', '0').replace('o', '0') else text).flatMap { m ->
            val d = m.value
            if (d.length % 2 == 0) d.chunked(2).asSequence() else emptySequence()
        }.filter { it.toInt() in 0..59 }.toList()

    /**
     * Fahrplanaushang als Tabelle lesen: Spaltenköpfe (Montag[–Donnerstag], Freitag, Samstag, Sonntag/Feiertag) geben die
     * Spalten vor, die Stunden links die Zeilen. Jede Minute wird nach ihrer Lage im Foto zugeordnet; umgebrochene
     * Zeilen (z. B. „55“ unter der 7) zählen zur Stunde darüber. Gibt null zurück, wenn keine Tabelle erkannt wurde.
     */
    fun parseTable(words: List<OcrWord>): TimetableScan? {
        if (words.isEmpty()) return null
        // Spaltenköpfe: je Spalte das oberste passende Wort (Hinweise unter der Tabelle erwähnen „wie Samstag“ usw.)
        val heads = words.mapNotNull { w -> headerCol(w.text)?.let { it to w } }
        val thursday = words.any { norm(it.text).trim(' ', '-', '–', ',').let { t -> t == "donnerstag" || t == "do" || t.startsWith("thursday") } }
        val byCol = heads.groupBy({ it.first }, { it.second }).mapValues { (_, l) -> l.minBy { it.top } }.toMutableMap()
        val wd = byCol[Col.WEEKDAY] ?: return null
        // „Montag – Freitag“: Freitag gehört zur ersten Spalte, keine eigene Spalte
        byCol[Col.FRIDAY]?.let { f -> if (!thursday || f.left < wd.right + wd.height) byCol.remove(Col.FRIDAY) }
        // Köpfe müssen etwa auf einer Höhe stehen
        byCol.entries.removeIf { (c, w) -> c != Col.WEEKDAY && kotlin.math.abs(w.cy - wd.cy) > 4 * maxOf(wd.height, 10) }
        if (byCol.size < 2) return null
        val cols = byCol.entries.sortedBy { it.value.left }
        val headBottom = cols.maxOf { it.value.bottom }
        val firstLeft = cols.first().value.left
        val gap = cols.zipWithNext { a, b -> b.value.left - a.value.left }.minOrNull() ?: 100
        val tol = gap / 8

        // Stunden: Zahlen 0..23 links der ersten Spalte, unter den Köpfen
        val hours = words.filter { w ->
            w.top > headBottom && w.right <= firstLeft + tol && w.right >= firstLeft - gap * 6 / 10 && w.text.trim().matches(Regex("""\d{1,2}""")) && w.text.trim().toInt() in 0..23
        }.let { c ->
            // Nur Zahlen, die untereinander in einer Spalte stehen (nicht Reste eines Nachbaraushangs am Bildrand)
            if (c.isEmpty()) c else { val mid = c.map { it.right }.sorted()[c.size / 2]; c.filter { kotlin.math.abs(it.right - mid) <= maxOf(gap / 6, 8) } }
        }.sortedBy { it.cy }
        if (hours.size < 3) return null
        val rowH = hours.zipWithNext { a, b -> b.cy - a.cy }.filter { it > 0 }.sorted().let { it[it.size / 2] }.coerceAtLeast(1)
        // Schräglage des Fotos: Neigung der Kopfzeile, damit Zeilen rechts nicht in die Nachbarstunde rutschen
        val slope = cols.first().value.let { a -> cols.last().value.let { b -> if (b.cx != a.cx) (b.cy - a.cy).toDouble() / (b.cx - a.cx) else 0.0 } }
        val hourX = hours.map { it.cx }.sorted()[hours.size / 2]
        fun level(w: OcrWord) = w.cy - (slope * (w.cx - hourX)).toInt()
        val top = hours.first().cy - rowH * 6 / 10
        val bottom = hours.last().cy + rowH * 16 / 10

        val out = Col.entries.associateWith { mutableListOf<String>() }
        words.forEach { w ->
            val y = level(w)
            if (y < top || y > bottom || w.left < firstLeft - tol || w in hours) return@forEach
            if (w.top <= headBottom) return@forEach
            val col = cols.lastOrNull { it.value.left - tol <= w.cx }?.key ?: return@forEach
            // Zeile: letzte Stunde, deren Mitte über (oder fast auf) dem Wort liegt – umgebrochene Zeilen gehören zur Stunde darüber
            val hour = hours.lastOrNull { level(it) <= y + rowH * 4 / 10 } ?: return@forEach
            val h = hour.text.trim().toInt()
            minutesIn(w.text).forEach { m -> out.getValue(col) += "%02d:%s".format(h, m) }
        }
        val split = Col.FRIDAY in byCol
        val scan = TimetableScan(
            weekday = normalize(out.getValue(Col.WEEKDAY)),
            friday = if (split) normalize(out.getValue(Col.FRIDAY)) else emptyList(),
            saturday = normalize(out.getValue(Col.SATURDAY)),
            sunday = normalize(out.getValue(Col.SUNDAY)),
            splitFriday = split,
            line = lineOf(words), direction = directionOf(words),
        )
        return scan.takeIf { it.columns >= 1 && it.weekday.isNotEmpty() }
    }

    /** „Tram 5“, „Bus 51“, „Linie 1, N1“ → „5“, „51“, „1“. */
    private fun lineOf(words: List<OcrWord>): String? {
        val sorted = words.sortedWith(compareBy({ it.cy / maxOf(it.height, 1) }, { it.left }))
        sorted.forEachIndexed { i, w ->
            if (norm(w.text).trim(':') in setOf("tram", "bus", "linie", "strassenbahn", "s-bahn", "u-bahn")) {
                val next = words.filter { it !== w && kotlin.math.abs(it.cy - w.cy) < maxOf(w.height, 10) && it.left > w.left }.minByOrNull { it.left }
                next?.text?.trim(',', ' ')?.takeIf { it.isNotEmpty() && it.length <= 6 }?.let { return it }
            }
        }
        return null
    }

    /** Text rechts von „Richtung:“ auf derselben Zeile. */
    private fun directionOf(words: List<OcrWord>): String? {
        val r = words.firstOrNull { norm(it.text).trim(':') == "richtung" } ?: return null
        val rest = words.filter { it !== r && it.left > r.left && kotlin.math.abs(it.cy - r.cy) < maxOf(r.height, 10) }.sortedBy { it.left }
            .takeWhile { headerCol(it.text) == null }.joinToString(" ") { it.text }.trim(':', ' ')
        return rest.takeIf { it.isNotBlank() }?.take(60)
    }

    /** Abfahrten einer Linie an [date] (Freitag eigene Liste, falls vorhanden). */
    fun timesOn(l: TransitLine, date: LocalDate, holidays: Set<LocalDate> = emptySet()): List<String> {
        val type = dayType(date, holidays)
        return if (type == DayType.WEEKDAY && date.dayOfWeek == DayOfWeek.FRIDAY && l.friday.isNotEmpty()) l.friday else l.times[type].orEmpty()
    }

    /** Nächste Abfahrten ab [now] (heute und morgen früh), Fußweg berücksichtigt. */
    fun next(stops: List<StopTimetableData>, now: LocalDateTime, holidays: Set<LocalDate> = emptySet(), max: Int = 6): List<Departure> {
        val out = mutableListOf<Departure>()
        listOf(now.toLocalDate(), now.toLocalDate().plusDays(1)).forEach { day ->
            stops.forEach { s ->
                val earliest = now.plusMinutes(s.walkMinutes.toLong())
                s.lines.forEach { l ->
                    timesOn(l, day, holidays).forEach { t ->
                        val at = runCatching { day.atTime(LocalTime.parse(t)) }.getOrNull() ?: return@forEach
                        if (!at.isBefore(earliest) && at.isBefore(now.plusHours(18))) out += Departure(s.stop, l.line, l.direction, l.emoji, at)
                    }
                }
            }
        }
        return out.sortedBy { it.at }.take(max)
    }

    fun inMinutes(d: Departure, now: LocalDateTime): Long = ChronoUnit.MINUTES.between(now.withSecond(0).withNano(0), d.at)
}

// =====================================================================================
// Server-Zustand (für Eltern)
// =====================================================================================

@Serializable
data class ServerHealth(
    val version: String,
    val startedAt: Long,
    val database: String,
    val diskFreeBytes: Long? = null,
    val diskTotalBytes: Long? = null,
    /** Neueste Sicherung (Zeitpunkt) und Ordner; null = keine gefunden. */
    val lastBackupAt: Long? = null,
    val backupDir: String? = null,
    val homeAssistant: String,
    val latestVersion: String? = null,
    val latestVersionCode: Int? = null,
    val updateAvailable: Boolean = false,
    val appVersionOnServer: String? = null,
    val warnings: List<String> = emptyList(),
    /** 0.19.0: Auslastung (null = nicht ermittelbar, z. B. kein Linux). */
    val cpuPercent: Double? = null,
    val cpuCores: Int? = null,
    val load1: Double? = null,
    val memUsedBytes: Long? = null,
    val memTotalBytes: Long? = null,
    /** Speicher, den der Familyplaner-Server selbst belegt (Java). */
    val processMemBytes: Long? = null,
    /** 0.19.0: Update aus der App; null = auf dem Server noch nicht eingerichtet. */
    val update: ServerUpdateState? = null,
    /** 0.30.2: letzte gelungene Suche nach einer neuen Version; null = noch keine (oder älterer Server). */
    val latestCheckedAt: Long? = null,
    /** 0.30.2: Ergebnis der letzten Suche; null = älterer Server. */
    val versionCheck: VersionCheck? = null,
)

@Serializable
enum class VersionCheck { OK, FAILED, OFF }

/** 0.19.0: Stand eines aus der App angestoßenen Server-Updates. */
@Serializable
data class ServerUpdateState(
    val running: Boolean = false,
    val requested: Boolean = false,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    /** Ergebnis des letzten Laufs: true = fertig, false = Fehler, null = noch keiner. */
    val ok: Boolean? = null,
    val media: Boolean? = null,
    /** Letzte Zeilen des Update-Protokolls. */
    val log: List<String> = emptyList(),
)

@Serializable
data class ServerUpdateRequest(val media: Boolean = true)

@Serializable
data class SceneRunResult(val failed: Int)

@Serializable
data class MotionState(val configured: Boolean, val motion: Boolean, val lastChangedAt: Long? = null, val error: String? = null)

object LivingIds {
    fun step(seed: String) = livingId("step:$seed").take(8)
}
