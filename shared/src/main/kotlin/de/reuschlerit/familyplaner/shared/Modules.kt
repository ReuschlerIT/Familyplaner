package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/*
 * Module der Phase 2 (Etappe 5a): Essensplan, Stundenplan, Taschengeld, Wunschzettel,
 * Fahrdienst, Geburtstage, Urlaubsorte fürs Wetter.
 */

private fun stableId(key: String): String = UUID.nameUUIDFromBytes(key.toByteArray()).toString()

// ====================== Essensplan (Abschnitt 3.9) ======================

@Serializable
enum class MealSlot(val label: String) { BREAKFAST("Frühstück"), LUNCH("Mittag"), DINNER("Abend") }

@Serializable
data class Ingredient(val name: String, val amount: Double? = null, val unit: String? = null)

@Serializable
data class RecipeData(
    val title: String,
    val imageMediaId: String? = null,
    /** Herkunft/Lizenz des Bildes (z. B. bei Openverse-Bildern). */
    val imageCredit: String? = null,
    val emoji: String? = null,
    val sourceUrl: String? = null,
    val servings: Int = 4,
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val totalMinutes: Int? = null,
    val notes: String? = null,
    val favorite: Boolean = false,
    /** Familien-Kochbuch: wer mag es? memberId → 1 (mag ich) / -1 (mag ich nicht). Jede Person setzt nur den eigenen Wert. */
    val taste: Map<String, Int> = emptyMap(),
    /** Notizen vom Kochen („Beim letzten Mal mit weniger Salz“), neueste zuerst. */
    val cookLog: List<CookNote> = emptyList(),
)

/** Ein Gericht im Wochenplan. */
@Serializable
data class MealData(
    /** ISO-Datum, z. B. 2026-12-10 */
    val date: String,
    val slot: MealSlot,
    val title: String,
    val recipeId: String? = null,
    val imageMediaId: String? = null,
    val emoji: String? = null,
    /** Für wie viele Personen gekocht wird (für die Einkaufsliste). */
    val servings: Int? = null,
    /** memberId → +1 (👍) oder -1 (👎) */
    val ratings: Map<String, Int> = emptyMap(),
)

/** Essenswunsch eines Mitglieds (Kinder dürfen sich etwas wünschen). */
@Serializable
data class MealWishData(
    val memberId: String,
    val title: String,
    val recipeId: String? = null,
    val emoji: String? = null,
    val fulfilled: Boolean = false,
)

object Meals {
    private val emojiRules = listOf(
        listOf("pizza") to "🍕",
        listOf("spaghetti", "nudel", "pasta", "lasagne", "makkaroni", "penne", "tortellini") to "🍝",
        listOf("salat") to "🥗",
        listOf("suppe", "eintopf", "brühe", "gulasch", "chili") to "🍲",
        listOf("burger") to "🍔",
        listOf("pommes") to "🍟",
        listOf("fisch", "lachs", "forelle", "thunfisch", "seelachs") to "🐟",
        listOf("hähnchen", "huhn", "chicken", "geflügel", "pute") to "🍗",
        listOf("pfannkuchen", "eierkuchen", "crêpe", "pancake", "waffel") to "🥞",
        listOf("ei", "omelett", "rührei", "spiegelei") to "🍳",
        listOf("müsli", "porridge", "haferflocken", "cornflakes") to "🥣",
        listOf("ramen", "asia", "wok", "nudelsuppe") to "🍜",
        listOf("taco", "wrap", "burrito", "fajita") to "🌮",
        listOf("brot", "sandwich", "toast", "stulle", "abendbrot") to "🥪",
        listOf("reis", "risotto", "curry") to "🍛",
        listOf("kartoffel", "püree", "bratkartoffel", "kloß", "klöße") to "🥔",
        listOf("wurst", "bratwurst", "würstchen") to "🌭",
        listOf("schnitzel", "steak", "braten", "fleisch", "frikadelle", "bulette") to "🥩",
        listOf("kuchen", "torte") to "🍰",
        listOf("auflauf", "gratin") to "🥘",
        listOf("gemüse", "brokkoli", "möhre", "karotte") to "🥦",
        listOf("obst", "apfel", "banane") to "🍎",
    )

    /** Passendes Symbol für Gerichte ohne Bild (💡 statt eines leeren Feldes). */
    fun emojiFor(title: String): String {
        val t = title.lowercase()
        val words = t.split(Regex("[^\\p{L}]+")).filter { it.isNotBlank() }
        return emojiRules.firstOrNull { (keys, _) ->
            keys.any { k -> if (k.length <= 3) words.any { it == k || it.startsWith("$k-") } else t.contains(k) }
        }?.second ?: "🍽️"
    }

    /** Montag der Woche, in der [date] liegt. */
    fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Mengen auf eine andere Personenzahl umrechnen. */
    fun scale(ingredients: List<Ingredient>, from: Int, to: Int): List<Ingredient> {
        if (from <= 0 || to <= 0 || from == to) return ingredients
        val f = to.toDouble() / from
        return ingredients.map { it.copy(amount = it.amount?.let { a -> a * f }) }
    }

    fun formatAmount(a: Double): String {
        val r = Math.round(a * 100) / 100.0
        return if (r == Math.floor(r)) r.toLong().toString() else r.toString().replace('.', ',')
    }

    fun format(i: Ingredient): String = listOfNotNull(i.amount?.let { formatAmount(it) }, i.unit, i.name).joinToString(" ")

    private val allergyGroups = mapOf(
        "nuss" to listOf("nuss", "nüsse", "mandel", "haselnuss", "walnuss", "cashew", "pistazie", "pekannuss", "macadamia"),
        "erdnuss" to listOf("erdnuss", "erdnüsse", "erdnussbutter"),
        "milch" to listOf("milch", "sahne", "butter", "käse", "joghurt", "quark", "schmand", "crème fraîche", "mascarpone", "mozzarella", "parmesan"),
        "laktose" to listOf("milch", "sahne", "butter", "käse", "joghurt", "quark", "schmand", "mascarpone", "mozzarella"),
        "gluten" to listOf("mehl", "weizen", "dinkel", "roggen", "gerste", "nudel", "spaghetti", "brot", "brötchen", "paniermehl", "semmelbrösel", "couscous", "bulgur"),
        "weizen" to listOf("weizen", "mehl", "nudel", "spaghetti", "brot", "paniermehl"),
        "ei" to listOf("ei", "eier", "eigelb", "eiweiß", "mayonnaise"),
        "fisch" to listOf("fisch", "lachs", "thunfisch", "forelle", "kabeljau", "seelachs", "sardelle"),
        "soja" to listOf("soja", "tofu", "sojasoße", "sojasauce"),
        "sellerie" to listOf("sellerie"),
        "senf" to listOf("senf"),
        "sesam" to listOf("sesam", "tahin"),
        "krebstiere" to listOf("garnele", "shrimp", "krabbe", "hummer"),
    )

    /**
     * Zutaten, die zu einer Allergie/Unverträglichkeit passen (Text aus den Notfall-Infos,
     * z. B. „Nüsse, Laktose“). Liefert die betroffenen Zutaten.
     */
    fun allergyHits(ingredients: List<Ingredient>, allergyText: String?): List<String> {
        if (allergyText.isNullOrBlank()) return emptyList()
        val terms = allergyText.lowercase().split(Regex("[,;/\\n]| und ")).map { it.trim().removeSuffix("allergie").trim() }.filter { it.length >= 2 }
        val keywords = terms.flatMap { term ->
            val group = allergyGroups.entries.firstOrNull { (k, _) -> term == k || term.startsWith(k) || k.startsWith(term.removeSuffix("e").removeSuffix("n")) }
            group?.value ?: listOf(term.removeSuffix("e"))
        }.distinct()
        return ingredients.map { it.name }.filter { name ->
            val n = name.lowercase()
            val words = n.split(Regex("[^\\p{L}]+")).filter { it.isNotBlank() }
            keywords.any { k -> if (k.length <= 2) words.any { it == k || it == k + "er" } else n.contains(k) }
        }.distinct()
    }
}

/** Zutatenzeilen wie „200 g Mehl“, „1/2 TL Salz“, „2 Eier“ zerlegen. */
object Ingredients {
    private val units = listOf(
        "kg", "g", "mg", "l", "ml", "cl", "dl", "el", "tl", "msp", "prise", "prisen", "stück", "stk", "pck", "päckchen",
        "dose", "dosen", "becher", "bund", "zehe", "zehen", "scheibe", "scheiben", "tasse", "tassen", "glas", "handvoll", "würfel", "pkt",
    )
    private val fractions = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3)

    fun parse(line: String): Ingredient {
        var rest = line.trim().replace(Regex("\\s+"), " ")
        if (rest.isEmpty()) return Ingredient("")
        var amount: Double? = null
        fun frac(a: String, b: String) = a.toDouble() / b.toDouble().coerceAtLeast(1.0)
        val mixed = Regex("^(\\d+)\\s+(\\d+)/(\\d+)").find(rest)
        val plainFrac = Regex("^(\\d+)/(\\d+)").find(rest)
        val number = Regex("^(\\d+(?:[.,]\\d+)?)?\\s*([½¼¾⅓⅔])?").find(rest)
        val used = when {
            mixed != null -> { amount = mixed.groupValues[1].toDouble() + frac(mixed.groupValues[2], mixed.groupValues[3]); mixed.value }
            plainFrac != null -> { amount = frac(plainFrac.groupValues[1], plainFrac.groupValues[2]); plainFrac.value }
            number != null && number.value.isNotBlank() -> {
                val whole = number.groupValues[1].takeIf { it.isNotEmpty() }?.replace(',', '.')?.toDoubleOrNull()
                val f = number.groupValues[2].takeIf { it.isNotEmpty() }?.let { fractions[it.first()] }
                amount = (whole ?: 0.0) + (f ?: 0.0)
                number.value
            }
            else -> ""
        }
        if (used.isNotEmpty()) {
            rest = rest.substring(used.length)
            // Spannen wie „2-3 Zwiebeln“: obere Grenze ignorieren
            Regex("^\\s*-\\s*\\d+(?:[.,]\\d+)?").find(rest)?.let { rest = rest.substring(it.value.length) }
            rest = rest.trimStart()
        }
        var unit: String? = null
        val first = rest.substringBefore(' ')
        val firstClean = first.trimEnd('.').lowercase()
        if (rest.contains(' ') && firstClean in units) {
            unit = first.trimEnd('.')
            rest = rest.substringAfter(' ')
        } else if (Regex("^(\\d+)?(kg|g|ml|l)\\b", RegexOption.IGNORE_CASE).matches(firstClean) && rest.contains(' ')) {
            unit = first; rest = rest.substringAfter(' ')
        }
        return Ingredient(rest.trim().ifEmpty { line.trim() }, amount, unit)
    }
}

// ====================== Stundenplan ======================

@Serializable
data class PeriodTime(val start: Int, val end: Int)

@Serializable
data class Lesson(
    /** 1 = Montag … 5 = Freitag (6/7 erlaubt). */
    val day: Int,
    /** Index in [TimetableData.periods]. */
    val period: Int,
    val subject: String,
    val room: String? = null,
    val teacher: String? = null,
    /** "A", "B" oder null = jede Woche. */
    val week: String? = null,
)

@Serializable
data class TimetableData(
    val memberId: String,
    val periods: List<PeriodTime> = Timetables.DEFAULT_PERIODS,
    val lessons: List<Lesson> = emptyList(),
    val abWeeks: Boolean = false,
    /** Ein Montag, der in einer A-Woche liegt (ISO-Datum). */
    val weekAStart: String? = null,
) {
    companion object {
        fun idFor(memberId: String) = stableId("timetable:$memberId")
    }
}

/** Ausfall oder Vertretung an einem Tag. */
@Serializable
data class TimetableChangeData(
    val memberId: String,
    val date: String,
    val period: Int,
    val cancelled: Boolean = true,
    val substitute: String? = null,
    val room: String? = null,
    val note: String? = null,
)

data class LessonView(val period: Int, val time: PeriodTime?, val lesson: Lesson, val change: TimetableChangeData?)

object Timetables {
    val DEFAULT_PERIODS = listOf(
        PeriodTime(7 * 60 + 45, 8 * 60 + 30), PeriodTime(8 * 60 + 35, 9 * 60 + 20),
        PeriodTime(9 * 60 + 40, 10 * 60 + 25), PeriodTime(10 * 60 + 30, 11 * 60 + 15),
        PeriodTime(11 * 60 + 35, 12 * 60 + 20), PeriodTime(12 * 60 + 25, 13 * 60 + 10),
        PeriodTime(13 * 60 + 40, 14 * 60 + 25), PeriodTime(14 * 60 + 30, 15 * 60 + 15),
    )

    /** "A"/"B" für die Woche von [date], null ohne A/B-Wochen. */
    fun weekType(t: TimetableData, date: LocalDate): String? {
        if (!t.abWeeks) return null
        val ref = t.weekAStart?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return "A"
        val weeks = ChronoUnit.WEEKS.between(Meals.mondayOf(ref), Meals.mondayOf(date))
        return if (Math.floorMod(weeks, 2L) == 0L) "A" else "B"
    }

    fun lessonsOn(t: TimetableData, changes: List<TimetableChangeData>, date: LocalDate): List<LessonView> {
        val week = weekType(t, date)
        val day = date.dayOfWeek.value
        val iso = date.toString()
        return t.lessons
            .filter { it.day == day && (it.week == null || week == null || it.week == week) }
            .sortedBy { it.period }
            .map { l -> LessonView(l.period, t.periods.getOrNull(l.period), l, changes.lastOrNull { it.memberId == t.memberId && it.date == iso && it.period == l.period }) }
    }

    fun format(minute: Int) = "%d:%02d".format(minute / 60, minute % 60)
}

// ====================== Taschengeld ======================

@Serializable
enum class AllowanceInterval { WEEKLY, MONTHLY }

@Serializable
data class AllowanceAccountData(
    val memberId: String,
    val amountCents: Long = 0,
    val interval: AllowanceInterval = AllowanceInterval.WEEKLY,
    /** WEEKLY: 1 = Montag … 7 = Sonntag; MONTHLY: Tag 1–28. */
    val payDay: Int = 6,
    /** Automatische Gutschrift an? */
    val active: Boolean = false,
    /** Bonus pro Aufgaben-Punkt (in Cent), 0 = aus. */
    val centsPerPoint: Long = 0,
    /** Vom Server gepflegt: letzter Tag mit automatischer Gutschrift. */
    val lastPaidOn: String? = null,
) {
    companion object {
        fun idFor(memberId: String) = stableId("allowance:$memberId")
    }
}

@Serializable
enum class AllowanceTxKind { MANUAL, AUTO, TASK_BONUS, PAYOUT }

@Serializable
data class AllowanceTxData(
    val memberId: String,
    val amountCents: Long,
    val text: String,
    val at: Long,
    val kind: AllowanceTxKind = AllowanceTxKind.MANUAL,
    val taskId: String? = null,
) {
    companion object {
        fun bonusIdFor(taskId: String) = stableId("bonus:$taskId")
        fun autoIdFor(memberId: String, date: String) = stableId("auto:$memberId:$date")
    }
}

@Serializable
data class SavingsGoalData(
    val memberId: String,
    val title: String,
    val targetCents: Long,
    /** Verknüpfter Wunsch vom Wunschzettel. */
    val wishId: String? = null,
    val reachedAt: Long? = null,
)

object Money {
    fun format(cents: Long): String {
        val sign = if (cents < 0) "−" else ""
        val a = Math.abs(cents)
        return "$sign${a / 100},%02d €".format(a % 100)
    }

    /** „5“, „5,50“, „5.5“, „-2“ → Cent. */
    fun parse(text: String): Long? {
        val t = text.trim().replace("€", "").replace(" ", "").replace('−', '-').replace(',', '.')
        val v = t.toBigDecimalOrNull() ?: return null
        return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }
}

object Allowances {
    /** Fällige Auszahlungstage nach [lastPaid] bis einschließlich [today] (höchstens 12). */
    fun dueDates(account: AllowanceAccountData, lastPaid: LocalDate, today: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var d = lastPaid.plusDays(1)
        while (!d.isAfter(today) && out.size < 12) {
            val due = when (account.interval) {
                AllowanceInterval.WEEKLY -> d.dayOfWeek.value == account.payDay.coerceIn(1, 7)
                AllowanceInterval.MONTHLY -> d.dayOfMonth == account.payDay.coerceIn(1, 28)
            }
            if (due) out += d
            d = d.plusDays(1)
        }
        return out
    }
}

// ====================== Wunschzettel & Geschenkideen ======================

@Serializable
data class WishData(
    /** Für wen der Wunsch ist. */
    val forMemberId: String,
    val title: String,
    val url: String? = null,
    val priceCents: Long? = null,
    val mediaId: String? = null,
    val note: String? = null,
    /** 0 = normal, 1 = wünsche ich mir sehr */
    val priority: Int = 0,
    /** Wer den Wunsch „reserviert“ hat – für den Beschenkten unsichtbar. */
    val reservedBy: String? = null,
    val purchased: Boolean = false,
)

/** Geschenkidee für eine Person (Familienmitglied oder Geburtstagsperson) – für diese Person unsichtbar. */
@Serializable
data class GiftIdeaData(
    val personId: String,
    val text: String,
    val url: String? = null,
    val done: Boolean = false,
)

// ====================== Fahrdienst / Abholplan ======================

@Serializable
enum class RideDirection(val label: String) { THERE("Hinfahrt"), BACK("Abholung"), BOTH("Hin und zurück") }

@Serializable
data class RideData(
    val childIds: List<String>,
    val destination: String,
    val lat: Double? = null,
    val lon: Double? = null,
    /** Abfahrt bzw. Abholzeit. */
    val at: Long,
    val direction: RideDirection = RideDirection.THERE,
    /** Rückfahrt (bei BOTH). */
    val returnAt: Long? = null,
    val driverId: String? = null,
    val note: String? = null,
    /** true = Vorlage für eine wöchentliche Fahrt; der Server legt daraus die einzelnen Fahrten an. */
    val weekly: Boolean = false,
    /** Bei einzelnen Fahrten aus einer Vorlage: deren ID. */
    val templateId: String? = null,
    /** Fahrt fällt aus (z. B. Ferien). */
    val cancelled: Boolean = false,
) {
    companion object {
        fun instanceIdFor(templateId: String, date: String) = stableId("ride:$templateId:$date")
    }
}

// ====================== Geburtstage ======================

/** Verwandte und Freunde (Familienmitglieder kommen aus ihrem Profil). */
@Serializable
data class BirthdayPersonData(
    val name: String,
    /** „YYYY-MM-DD“ oder „--MM-DD“, wenn das Jahr unbekannt ist. */
    val date: String,
    val relation: String? = null,
    val mediaId: String? = null,
    val phone: String? = null,
)

data class BirthdayInfo(val month: Int, val day: Int, val year: Int?)

object Birthdays {
    fun parse(date: String?): BirthdayInfo? {
        if (date.isNullOrBlank()) return null
        Regex("^(\\d{4}|--)-?(\\d{2})-(\\d{2})$").find(date.trim())?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            if (mo !in 1..12 || d !in 1..31) return null
            return BirthdayInfo(mo, d, y)
        }
        // „24.12.1956“ oder „24.12.“
        Regex("^(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})?$").find(date.trim())?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            if (mo !in 1..12 || d !in 1..31) return null
            return BirthdayInfo(mo, d, m.groupValues[3].toIntOrNull())
        }
        return null
    }

    /** ISO-Speicherform. */
    fun store(info: BirthdayInfo): String =
        (info.year?.let { "%04d".format(it) } ?: "-") + "-%02d-%02d".format(info.month, info.day)

    /** Nächster Geburtstag ab [today] (heute zählt). 29.2. → 28.2. in Nicht-Schaltjahren. */
    fun next(info: BirthdayInfo, today: LocalDate): LocalDate {
        fun inYear(y: Int): LocalDate {
            val ym = java.time.YearMonth.of(y, info.month)
            return ym.atDay(info.day.coerceAtMost(ym.lengthOfMonth()))
        }
        val thisYear = inYear(today.year)
        return if (thisYear.isBefore(today)) inYear(today.year + 1) else thisYear
    }

    fun daysUntil(info: BirthdayInfo, today: LocalDate): Long = ChronoUnit.DAYS.between(today, next(info, today))

    /** Alter am nächsten Geburtstag (null ohne Jahr). */
    fun ageAtNext(info: BirthdayInfo, today: LocalDate): Int? = info.year?.let { next(info, today).year - it }

    fun describe(name: String, info: BirthdayInfo, today: LocalDate): String {
        val age = ageAtNext(info, today)
        val days = daysUntil(info, today)
        val who = if (age != null) "$name wird $age" else "$name hat Geburtstag"
        return when (days) {
            0L -> "Heute: $who 🎂"
            1L -> "Morgen: $who"
            else -> "$who – in $days Tagen"
        }
    }
}

// ====================== Wetter für Urlaubsorte ======================

@Serializable
data class WeatherPlaceData(val name: String, val lat: Double, val lon: Double, val from: String? = null, val to: String? = null)

// ====================== Kinder-Modus ======================

object TaskIcons {
    /** Bild-Symbole für Aufgaben (Kinder-Modus). */
    val all = listOf("🪥", "🛏️", "🍽️", "🧹", "🧺", "🗑️", "🐕", "🐈", "🪴", "📚", "🎒", "🧸", "🚿", "👕", "🥾", "🧽", "🍎", "🎹", "⚽", "✏️")

    fun guess(title: String): String {
        val t = title.lowercase()
        return when {
            "zähne" in t || "zahn" in t -> "🪥"
            "bett" in t -> "🛏️"
            "spülmaschine" in t || "geschirr" in t || "tisch" in t -> "🍽️"
            "staub" in t || "fegen" in t || "saugen" in t || "aufräumen" in t -> "🧹"
            "wäsche" in t -> "🧺"
            "müll" in t || "mülleimer" in t -> "🗑️"
            "hund" in t || "gassi" in t -> "🐕"
            "katze" in t -> "🐈"
            "blumen" in t || "gießen" in t || "pflanze" in t -> "🪴"
            "hausaufgabe" in t || "lesen" in t || "lernen" in t -> "📚"
            "ranzen" in t || "schultasche" in t -> "🎒"
            "spielzeug" in t || "zimmer" in t -> "🧸"
            "duschen" in t || "baden" in t -> "🚿"
            "anziehen" in t || "kleidung" in t -> "👕"
            "schuhe" in t -> "🥾"
            "üben" in t || "klavier" in t -> "🎹"
            else -> "✅"
        }
    }
}
