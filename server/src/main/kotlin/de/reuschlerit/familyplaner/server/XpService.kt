package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.selectAll
import java.time.Instant
import java.time.ZoneId

/**
 * Level & Sticker: der Server vergibt Erfahrungspunkte (XP) für erledigte Aufgaben,
 * beendete Spiele und neue Zeitalter auf der Familieninsel. Jeder Eintrag hat eine feste ID,
 * damit nichts doppelt zählt. Wird eine Aufgabe wieder geöffnet, verschwinden ihre XP.
 */
class XpService(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val clock: AppClock,
) {
    private val log = org.slf4j.LoggerFactory.getLogger("Xp")

    private inline fun <reified T> decode(s: String?): T? = s?.let { runCatching { FamilyJson.decodeFromString<T>(it) }.getOrNull() }

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        runCatching {
            when (type) {
                RecordTypes.TASK -> if (!deleted) task(caller.familyId, id, decode(old), decode(new))
                RecordTypes.GAME -> if (!deleted) decode<GameData>(new)?.let { game(caller.familyId, id, decode(old), it) }
                RecordTypes.ARCADE_SCORE -> if (!deleted) decode<ArcadeScoreData>(new)?.let { arcade(caller.familyId, id, decode(old), it) }
            }
        }.onFailure { log.warn("XP-Vergabe fehlgeschlagen", it) }
    }

    private fun entries(familyId: String): List<XpEntryData> =
        sync.recordsOfType(familyId, RecordTypes.XP_ENTRY, XpEntryData.serializer()).map { it.second }

    private fun exists(familyId: String, id: String) = sync.record(familyId, id, XpEntryData.serializer()) != null

    /** Schreibt einen XP-Eintrag und meldet einen Level-Aufstieg. */
    private fun grant(familyId: String, id: String, e: XpEntryData, all: List<XpEntryData> = entries(familyId)) {
        if (e.xp <= 0 || exists(familyId, id)) return
        val before = Levels.of(Levels.total(all, e.memberId))
        sync.systemUpsert(familyId, RecordTypes.XP_ENTRY, id, e.memberId, FamilyJson.encodeToString(XpEntryData.serializer(), e))
        val after = Levels.of(before.total + e.xp)
        if (after.level > before.level) {
            notifications.emit(
                familyId, family.activeMembers(familyId).filter { it.first == e.memberId }.map { NotificationService.Recipient(it.first, it.second) }, NotificationKind.LEVEL_UP,
                "🎉 Level ${after.level} erreicht!",
                if (before.level < Levels.MAX) "Im Stickeralbum ist eine neue Seite voll. Schau sie dir an!" else "Weiter so!",
                "familyplaner://open/stickers", groupKey = "level",
            )
        }
    }

    private fun task(familyId: String, taskId: String, old: TaskData?, new: TaskData?) {
        new ?: return
        val id = Xp.taskId(taskId)
        val wasDone = old?.doneAt != null
        val isDone = new.doneAt != null
        if (!wasDone && isDone) {
            val who = new.doneBy ?: new.assigneeId ?: return
            grant(familyId, id, XpEntryData(who, Xp.forTask(new.points), "Aufgabe: ${new.title}".take(120), XpKind.TASK, taskId, clock.now()))
        } else if (wasDone && !isDone) {
            sync.systemUpsert(familyId, RecordTypes.XP_ENTRY, id, "", null, deleted = true)
        }
    }

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    /** XP aus Spielen, die das Mitglied heute schon bekommen hat. */
    private fun gameXpToday(familyId: String, member: String, all: List<XpEntryData>): Int {
        val z = zone(familyId)
        val today = Instant.ofEpochMilli(clock.now()).atZone(z).toLocalDate()
        return all.filter { it.memberId == member && it.kind != XpKind.TASK && it.kind != XpKind.BONUS && Instant.ofEpochMilli(it.at).atZone(z).toLocalDate() == today }.sumOf { it.xp }
    }

    private fun game(familyId: String, gameId: String, old: GameData?, g: GameData) {
        val active = family.activeMembers(familyId).map { it.first }.toSet()
        if (!g.finished || old?.finished == true) return
        Xp.forFinishedGame(g).forEach { (m, award) ->
            if (m !in active) return@forEach
            val all = entries(familyId)
            val xp = minOf(award.first, Xp.GAME_DAILY_CAP - gameXpToday(familyId, m, all))
            grant(familyId, Xp.gameId(gameId, m), XpEntryData(m, xp, award.second, award.third, gameId, clock.now()), all)
        }
    }

    /** 0.31.0: Zahlenschieber und Schiebepuzzle – XP nach jedem Spiel, innerhalb der Tagesgrenze. */
    private fun arcade(familyId: String, id: String, old: ArcadeScoreData?, s: ArcadeScoreData) {
        val game = ArcadeGame.of(s.game)?.takeIf { it.xp } ?: return
        if (s.plays <= (old?.plays ?: 0)) return
        val all = entries(familyId)
        val xp = minOf(Xp.forArcade(game, s.lastScore), Xp.GAME_DAILY_CAP - gameXpToday(familyId, s.memberId, all))
        grant(familyId, Xp.arcadeId(s.game, s.memberId, s.plays), XpEntryData(s.memberId, xp, "${game.title}: ${s.lastScore} Punkte", XpKind.GAME, id, clock.now()), all)
    }

    /** Beim Start: bereits erledigte Aufgaben nachträglich gutschreiben (einmalig je Aufgabe, ohne Benachrichtigung). */
    fun backfill(): Int {
        var n = 0
        val families = db.tx { Families.selectAll().map { it[Families.id] } }
        for (fam in families) {
            val have = sync.recordsOfType(fam, RecordTypes.XP_ENTRY, XpEntryData.serializer()).map { it.first }.toSet()
            sync.recordsOfType(fam, RecordTypes.TASK, TaskData.serializer()).forEach { (id, t) ->
                val who = t.doneBy ?: t.assigneeId
                if (t.doneAt != null && who != null && Xp.taskId(id) !in have) {
                    val e = XpEntryData(who, Xp.forTask(t.points), "Aufgabe: ${t.title}".take(120), XpKind.TASK, id, t.doneAt!!)
                    sync.systemUpsert(fam, RecordTypes.XP_ENTRY, Xp.taskId(id), who, FamilyJson.encodeToString(XpEntryData.serializer(), e), notify = false)
                    n++
                }
            }
        }
        return n
    }
}
