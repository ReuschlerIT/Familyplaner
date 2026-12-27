package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// 0.18.0: 3D-Tierwelt. Jedes Familienmitglied hat ein eigenes Tier (jede Art nur einmal je Familie).
// Es altert in Echtzeit über 6 Monate (Baby → Kleinkind → Teenager → Erwachsen → Weiser Senior; seit 0.22.0, vorher 10 Jahre).
// Eine Woche nach dem 6. Monat verabschiedet es sich, sobald die Besitzenden „Haustier“ öffnen; danach ist Platz für ein neues Tier.
// Pflegen dürfen nur die Besitzenden; alle anderen dürfen besuchen, winken und zum Spielen einladen.
// Freundschaften (Herzen) gehören zu einem Tier-Paar. Zwei erwachsene, seelenverwandte Tiere (≥ 80 Herzen)
// können mit Zustimmung beider Besitzenden ein Hybrid-Baby bekommen, um das sich dann beide kümmern.
// Leckerlis verdient man mit erledigten Aufgaben (2 je Aufgabe).
// Gespeichert wird über die normalen Datensätze (pet, pet_relation, pet_request) – ohne neue Tabellen.
// ============================================================================

@Serializable
data class PetData(
    /** Tierart (siehe [PetWorld.SPECIES]); bei Hybriden die Art des Körpers. */
    val species: String,
    val name: String,
    val owners: List<String>,
    /** Geburt (Serverzeit, Millisekunden). */
    val bornAt: Long = 0,
    /** Hybrid: [Art des Kopfes, Art des Körpers]; sonst leer. */
    val hybridOf: List<String> = emptyList(),
    /** Hybrid: Eltern-Tiere. */
    val parents: List<String> = emptyList(),
    /** Pflegewerte 0–100, Stand zum Zeitpunkt [careAt]; aktuelle Werte liefert [PetWorld.current]. */
    val hunger: Int = 80,
    val clean: Int = 80,
    val joy: Int = 80,
    val energy: Int = 80,
    val careAt: Long = 0,
    /** Ausgegebene Leckerlis (verdient: 2 je erledigte Aufgabe der Person). */
    val treatsSpent: Int = 0,
    /** 0.19.7: schläft im Nest von/bis (0 = wach); im Schlaf steigt die Energie, siehe [PetWorld.NAP_PER_MINUTE]. */
    val sleepFrom: Long = 0,
    val sleepUntil: Long = 0,
    /** 0.22.0: Besitzende, die den Abschied schon gesehen haben (nur bei Hybriden mit mehreren Besitzenden nötig). */
    val goodbye: List<String> = emptyList(),
) {
    fun asleep(now: Long) = sleepUntil > now
    val isHybrid: Boolean get() = hybridOf.isNotEmpty()
}

@Serializable
data class PetRelationData(val a: String, val b: String, val hearts: Int = 0)

@Serializable
data class PetRequestData(val fromPet: String, val toPet: String, val by: String = "")

enum class PetStage(val label: String, val fromMonths: Int) {
    BABY("Baby", 0), TODDLER("Kleinkind", 1), TEEN("Teenager", 2), ADULT("Erwachsen", 3), SENIOR("Weiser Senior", 6)
}

enum class PetCare(val label: String) { FEED("Füttern"), WASH("Pflegen"), SLEEP("Schlafen legen"), TREAT("Leckerli geben"), PLAY("Spielen"), WAKE("Aufwecken"), SWIM("Schwimmen") }

object PetWorld {
    val SPECIES = listOf("sheep", "monkey", "cat", "dog", "duck", "meerkat", "bunny", "penguin", "sloth", "turtle", "elephant")
    val NAMES = mapOf(
        "sheep" to "Schaf", "monkey" to "Äffchen", "cat" to "Katze", "dog" to "Hund", "duck" to "Ente", "meerkat" to "Erdmännchen",
        "bunny" to "Häschen", "penguin" to "Pinguin", "sloth" to "Faultier", "turtle" to "Schildkröte", "elephant" to "Elefant",
    )
    const val HYBRID_HEARTS = 80
    const val MAX_HEARTS_STEP = 5
    const val TREATS_PER_TASK = 2
    private const val MONTH_MS = 30.4375 * 24 * 3600 * 1000

    fun speciesName(id: String) = NAMES[id] ?: id
    fun months(bornAt: Long, now: Long): Int = ((now - bornAt).coerceAtLeast(0) / MONTH_MS).toInt()
    fun stage(bornAt: Long, now: Long): PetStage { val m = months(bornAt, now); return PetStage.entries.last { m >= it.fromMonths } }

    /** 0.22.0: So lange bleibt ein weiser Senior noch, dann ist es Zeit für den Abschied. */
    const val FAREWELL_DAYS = 7
    fun farewellAt(bornAt: Long): Long = bornAt + (PetStage.SENIOR.fromMonths * MONTH_MS).toLong() + FAREWELL_DAYS * 24 * 3_600_000L
    fun farewellDue(p: PetData, now: Long): Boolean = p.bornAt > 0 && now >= farewellAt(p.bornAt)

    /**
     * [me] hat den Abschied gesehen. Null = alle Besitzenden haben sich verabschiedet, das Tier kann gehen.
     * Wer nicht mehr zur Familie ([members]) gehört, wird nicht mehr abgewartet.
     */
    fun farewell(p: PetData, me: String, members: Set<String>): PetData? {
        val seen = (p.goodbye + me).distinct()
        return if (p.owners.all { it in seen || (members.isNotEmpty() && it !in members) }) null else p.copy(goodbye = seen)
    }

    /** Was der Server speichert: nur die eigene Verabschiedung und erst, wenn es so weit ist. */
    fun mergeGoodbye(old: PetData, new: PetData, caller: String, now: Long): List<String> =
        if (caller in new.goodbye && caller in old.owners && farewellDue(old, now)) (old.goodbye + caller).distinct() else old.goodbye

    /** Abnahme je Stunde (so hält ein volles Tier etwa anderthalb Tage ohne Pflege). */
    private val RATES = doubleArrayOf(2.5, 1.5, 2.0, 1.5)

    /** Werte zum Zeitpunkt [now] (langsam sinkend, nie unter 0 – Tiere werden höchstens traurig und müde). */
    fun current(p: PetData, now: Long): PetData {
        val h = ((now - p.careAt).coerceAtLeast(0)) / 3_600_000.0
        fun d(v: Int, r: Double) = (v - r * h).toInt().coerceIn(0, 100)
        // Schlafzeit seit dem letzten Stand: Energie steigt; in der übrigen Zeit sinkt sie wie immer
        val nap = if (p.sleepUntil <= 0) 0L else (minOf(now, p.sleepUntil) - maxOf(p.careAt, p.sleepFrom)).coerceAtLeast(0)
        val awake = ((now - p.careAt).coerceAtLeast(0) - nap).coerceAtLeast(0) / 3_600_000.0
        val energy = ((p.energy + nap / 60_000.0 * NAP_PER_MINUTE).coerceAtMost(100.0) - awake * RATES[3]).toInt().coerceIn(0, 100)
        return p.copy(hunger = d(p.hunger, RATES[0]), clean = d(p.clean, RATES[1]), joy = d(p.joy, RATES[2]), energy = energy, careAt = now,
            sleepFrom = if (p.asleep(now)) p.sleepFrom else 0, sleepUntil = if (p.asleep(now)) p.sleepUntil else 0)
    }

    fun mood(p: PetData): Int = (p.hunger * 3 + p.clean + p.joy * 2 + p.energy * 2) / 8

    /** 0.19.7: Energie je Minute Schlaf – ein müdes Tier ist nach höchstens 5 Minuten wieder fit. */
    const val NAP_PER_MINUTE = 20

    /**
     * Pflege durch die Besitzenden. Null = nicht möglich (z. B. kein Leckerli übrig). [favorite] = Lieblingsfutter (macht Spaß).
     * Schlafen legen dauert, bis die Energie voll ist; jede andere Pflege weckt das Tier.
     */
    fun care(p: PetData, kind: PetCare, now: Long, treatsLeft: Int = 0, favorite: Boolean = false): PetData? {
        val c = current(p, now).copy(sleepFrom = 0, sleepUntil = 0)
        return when (kind) {
            PetCare.WAKE -> c
            PetCare.FEED -> c.copy(hunger = (c.hunger + 35).coerceAtMost(100), joy = (c.joy + if (favorite) 10 else 0).coerceAtMost(100), energy = (c.energy + 5).coerceAtMost(100))
            PetCare.WASH -> c.copy(clean = (c.clean + 40).coerceAtMost(100), joy = (c.joy + 5).coerceAtMost(100))
            PetCare.SLEEP -> c.copy(sleepFrom = now, sleepUntil = now + ((100 - c.energy + NAP_PER_MINUTE - 1) / NAP_PER_MINUTE).coerceAtLeast(1) * 60_000L)
            PetCare.PLAY -> c.copy(joy = (c.joy + 20).coerceAtMost(100), energy = (c.energy - 8).coerceAtLeast(0))
            PetCare.SWIM -> if (c.energy < 8) null else c.copy(joy = (c.joy + 25).coerceAtMost(100), energy = c.energy - 8)
            PetCare.TREAT -> if (treatsLeft <= 0) null else c.copy(joy = (c.joy + 25).coerceAtMost(100), hunger = (c.hunger + 10).coerceAtMost(100), treatsSpent = c.treatsSpent + 1)
        }
    }

    fun newPet(species: String, name: String, me: String, now: Long) =
        PetData(species = species, name = name.trim().take(20), owners = listOf(me), bornAt = now, hunger = 90, clean = 95, joy = 85, energy = 90, careAt = now)

    fun relId(a: String, b: String): String { val (x, y) = if (a < b) a to b else b to a; return UUID.nameUUIDFromBytes("petrel:$x:$y".toByteArray()).toString() }
    fun relation(a: String, b: String, hearts: Int) = if (a < b) PetRelationData(a, b, hearts) else PetRelationData(b, a, hearts)

    fun hybridName(head: String, body: String) = speciesName(head).take(3) + speciesName(body).takeLast(3).lowercase()

    /** Dürfen [a] und [b] ein Hybrid-Baby bekommen? Null = ja, sonst Grund. */
    fun hybridProblem(a: PetData, b: PetData, hearts: Int, now: Long): String? = when {
        a.isHybrid || b.isHybrid -> "Hybrid-Tiere bekommen keine eigenen Babys."
        a.owners.intersect(b.owners.toSet()).isNotEmpty() -> "Dafür braucht es zwei Tiere verschiedener Besitzender."
        stage(a.bornAt, now) != PetStage.ADULT || stage(b.bornAt, now) != PetStage.ADULT -> "Beide Tiere müssen erwachsen sein (3 bis 6 Monate)."
        hearts < HYBRID_HEARTS -> "Dafür braucht es mindestens $HYBRID_HEARTS Herzen (jetzt: $hearts)."
        else -> null
    }

    /** Verdiente minus ausgegebene Leckerlis einer Person (über alle Tiere, die ihr gehören). */
    fun treatsLeft(tasksDone: Int, spentByMe: Int, questsDone: Int = 0) = (treatsEarned(tasksDone, questsDone) - spentByMe).coerceAtLeast(0)

    /** 2 je erledigter Aufgabe, 3 je geschaffter Wochen-Quest der Familie (0.18.1). */
    fun treatsEarned(tasksDone: Int, questsDone: Int) = tasksDone * TREATS_PER_TASK + questsDone * PetQuests.REWARD_TREATS

    // ---------------- Server-Prüfungen (Rückgabe: Fehlercode oder null)

    /** Neues eigenes Tier: Art frei, Person hat noch keins, Name gesetzt. */
    fun checkCreate(new: PetData, caller: String, family: List<PetData>): String? = when {
        new.species !in SPECIES -> "bad_species"
        new.isHybrid -> "bad_species"
        new.owners != listOf(caller) -> "not_owner"
        new.name.isBlank() -> "bad_name"
        family.any { !it.isHybrid && it.species == new.species } -> "species_taken"
        family.any { !it.isHybrid && caller in it.owners } -> "already_has_pet"
        else -> null
    }

    /** Hybrid-Baby: angefragt von den Besitzenden des Kopf-Tiers, angenommen (angelegt) von denen des Körper-Tiers. */
    fun checkHybrid(new: PetData, caller: String, a: PetData?, b: PetData?, hearts: Int, requested: Boolean, now: Long): String? = when {
        a == null || b == null || new.parents.size != 2 -> "bad_parents"
        new.hybridOf != listOf(a.species, b.species) || new.species != b.species -> "bad_species"
        caller !in b.owners -> "not_owner"
        !requested -> "no_request"
        new.owners.toSet() != (a.owners + b.owners).toSet() -> "bad_owners"
        hybridProblem(a, b, hearts, now) != null -> "not_ready"
        new.name.isBlank() -> "bad_name"
        else -> null
    }

    /** Änderung eines Tiers: nur Besitzende; Art, Besitz, Geburt und Herkunft bleiben; Leckerlis nur im Rahmen. */
    fun checkUpdate(old: PetData, new: PetData, caller: String, treatsEarned: Int, spentOnOtherPets: Int, now: Long): String? = when {
        caller !in old.owners -> "not_owner"
        new.species != old.species || new.owners != old.owners || new.bornAt != old.bornAt || new.hybridOf != old.hybridOf || new.parents != old.parents -> "bad_change"
        listOf(new.hunger, new.clean, new.joy, new.energy).any { it !in 0..100 } -> "bad_values"
        new.careAt > now + 120_000 || new.sleepUntil > now + 10 * 60_000 -> "bad_time"
        new.name.isBlank() -> "bad_name"
        new.treatsSpent < old.treatsSpent || new.treatsSpent - old.treatsSpent > 1 || (old.isHybrid && new.treatsSpent != old.treatsSpent) -> "bad_treats"
        new.treatsSpent > old.treatsSpent && new.treatsSpent + spentOnOtherPets > treatsEarned -> "no_treats"
        else -> null
    }

    /** Herzen: nur Besitzende eines der beiden Tiere, höchstens +[MAX_HEARTS_STEP] je Speichern, nie weniger. */
    fun checkRelation(id: String, old: PetRelationData?, new: PetRelationData, callerPets: Set<String>, familyPets: Set<String>): String? = when {
        new.a >= new.b || id != relId(new.a, new.b) -> "bad_id"
        new.a !in familyPets || new.b !in familyPets -> "bad_pets"
        new.a !in callerPets && new.b !in callerPets -> "not_owner"
        old != null && (old.a != new.a || old.b != new.b) -> "bad_change"
        new.hearts < (old?.hearts ?: 0) || new.hearts - (old?.hearts ?: 0) > MAX_HEARTS_STEP || new.hearts > 100 -> "bad_hearts"
        else -> null
    }
}

// ============================================================================
// 0.18.1: Erinnerungsfotos, Hybrid-Album und wöchentliche Familien-Quests.
// Fotos sind kleine JPEGs (Bild aus dem 3D-Garten) direkt im Datensatz, damit das Album offline funktioniert.
// Die Wochen-Quest ist ein Datensatz je Familie und Woche; jede Person zählt nur ihren eigenen Beitrag hoch.
// ============================================================================

@Serializable
data class PetPhotoData(
    val pet: String,
    /** data:image/jpeg;base64,… (ca. 480 × 360) */
    val img: String,
    val caption: String = "",
    val takenAt: Long = 0,
    val by: String = "",
    /** true = automatisch (Einzug, neue Lebensstufe, Hybrid-Geburt) */
    val auto: Boolean = false,
)

@Serializable
data class PetQuestData(
    /** ISO-Woche, z. B. "2026-W52" */
    val week: String,
    val kind: String,
    val goal: Int,
    /** Beitrag je Person (memberId → Anzahl) */
    val counts: Map<String, Int> = emptyMap(),
) {
    val total: Int get() = counts.values.sum()
    val done: Boolean get() = total >= goal
}

enum class QuestKind(val title: String, val goal: Int, val emoji: String) {
    FEED("Füttert eure Tiere zusammen 20-mal", 20, "🍓"),
    CARE("Pflegt eure Tiere oder legt sie 15-mal schlafen", 15, "🛁"),
    PLAY("Lasst eure Tiere 10-mal miteinander spielen", 10, "⚽"),
    WAVE("Winkt anderen Tieren 15-mal zu", 15, "👋"),
    CHALLENGE("Schafft 3 Familien-Challenges", 3, "🫐"),
    PHOTO("Macht 5 Erinnerungsfotos", 5, "📸"),
}

object PetQuests {
    const val REWARD_TREATS = 3
    const val MAX_STEP = 3
    const val MAX_PHOTO_CHARS = 150_000
    const val MAX_PHOTOS = 500

    fun weekKey(now: Long, zone: java.time.ZoneId = java.time.ZoneId.of("Europe/Berlin")): String {
        val d = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return "%d-W%02d".format(d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR), d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    }

    /** Jede Woche eine andere Aufgabe (fest aus der Woche berechnet, auf allen Geräten gleich). */
    fun kindFor(week: String): QuestKind {
        val (y, w) = week.split("-W").let { (it.getOrNull(0)?.toIntOrNull() ?: 0) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        return QuestKind.entries[Math.floorMod(y * 53 + w, QuestKind.entries.size)]
    }

    fun questId(familyId: String, week: String): String = UUID.nameUUIDFromBytes("petquest:$familyId:$week".toByteArray()).toString()

    fun newQuest(week: String) = kindFor(week).let { PetQuestData(week, it.name, it.goal) }

    /** Welche Aktion zählt für welche Quest. */
    fun kindOf(care: PetCare): QuestKind? = when (care) {
        PetCare.FEED, PetCare.TREAT -> QuestKind.FEED
        PetCare.WASH, PetCare.SLEEP -> QuestKind.CARE
        PetCare.PLAY, PetCare.WAKE, PetCare.SWIM -> null
    }

    /**
     * Server: Woche passt (diese, letzte oder nächste – Zeitzonen), Art und Ziel stimmen, ID passt zur Familie.
     * Rückgabe: zusammengeführter Stand (nur der eigene Zähler wird übernommen) oder Fehlercode.
     */
    fun merge(id: String, familyId: String, old: PetQuestData?, new: PetQuestData, caller: String, now: Long): Pair<PetQuestData?, String?> {
        val weeks = listOf(-7L, 0L, 7L).map { weekKey(now + it * 86_400_000L) }
        val kind = kindFor(new.week)
        val mine = new.counts[caller] ?: 0
        val before = old?.counts?.get(caller) ?: 0
        return when {
            id != questId(familyId, new.week) -> null to "bad_id"
            old == null && new.week !in weeks -> null to "bad_week"
            new.kind != kind.name || new.goal != kind.goal || (old != null && old.week != new.week) -> null to "bad_change"
            mine < before || mine - before > MAX_STEP -> null to "bad_count"
            else -> (old ?: newQuest(new.week)).let { base -> base.copy(counts = if (mine == 0) base.counts else base.counts + (caller to mine)) } to null
        }
    }

    /** Foto prüfen: Tier gehört zur Familie, kleines JPEG, kurzer Text. */
    fun checkPhoto(old: PetPhotoData?, new: PetPhotoData, caller: String, familyPets: Set<String>, count: Int): String? = when {
        new.pet !in familyPets && old == null -> "bad_pet"
        !new.img.startsWith("data:image/jpeg;base64,") || new.img.length > MAX_PHOTO_CHARS -> "bad_image"
        new.caption.length > 80 -> "bad_caption"
        old != null && (old.by != caller || old.img != new.img || old.pet != new.pet) -> "bad_change"
        old == null && count >= MAX_PHOTOS -> "too_many"
        else -> null
    }
}
