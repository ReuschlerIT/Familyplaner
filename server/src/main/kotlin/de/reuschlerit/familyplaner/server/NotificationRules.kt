package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.server.NotificationService.Recipient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Leitet aus gespeicherten Änderungen die Benachrichtigungen laut Tabelle 11.2 ab.
 * Die Sichtbarkeitsregeln (private Chats, Termin-Sichtbarkeit für Kinder) gelten auch hier.
 */
class NotificationRules(
    private val notifications: NotificationService,
    private val family: FamilyService,
    private val chatMembersOf: (familyId: String, chatId: String) -> List<String>?,
    private val chatOf: (familyId: String, chatId: String) -> ChatData?,
    private val messageOwner: (familyId: String, messageId: String) -> String?,
    /** 0.18.1: Tiere der Familie (ID → Daten) für Hybrid-Anfragen. */
    private val petsOf: (familyId: String) -> Map<String, PetData> = { emptyMap() },
) {
    private val de = Locale.GERMANY

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        if (deleted || new == null) return
        runCatching {
            when (type) {
                RecordTypes.CHAT_MESSAGE -> chatMessage(caller, id, decode<ChatMessageData>(old), decode<ChatMessageData>(new)!!)
                RecordTypes.EVENT -> event(caller, id, decode<EventData>(old), decode<EventData>(new)!!)
                RecordTypes.TASK -> task(caller, id, decode<TaskData>(old), decode<TaskData>(new)!!)
                RecordTypes.PIN_POST -> if (old == null) pin(caller, id, decode<PinPostData>(new)!!)
                RecordTypes.SHOPPING_ITEM -> if (old == null) shopping(caller, decode<ShoppingItemData>(new)!!)
                RecordTypes.GAME -> game(caller, id, decode<GameData>(old), decode<GameData>(new)!!)
                RecordTypes.PET -> if (old == null) pet(caller, decode<PetData>(new)!!)
                RecordTypes.PET_REQUEST -> if (old == null) petRequest(caller, decode<PetRequestData>(new)!!)
                RecordTypes.PET_QUEST -> petQuest(caller, decode<PetQuestData>(old), decode<PetQuestData>(new)!!)
            }
        }
    }

    private inline fun <reified T> decode(s: String?): T? = s?.let { runCatching { FamilyJson.decodeFromString<T>(it) }.getOrNull() }

    private fun name(familyId: String, memberId: String?) = if (memberId == Board.CPU) "der Computer" else memberId?.let { family.memberNames(familyId)[it] } ?: "Jemand"

    private fun preview(m: ChatMessageData): String = when {
        m.poll != null -> "📊 ${m.poll!!.question}"
        m.mediaKind == MediaKind.IMAGE -> "📷 " + m.text.ifBlank { "Foto" }
        m.mediaKind == MediaKind.AUDIO -> "🎤 Sprachnachricht"
        m.mediaKind != null -> "📎 " + (m.mediaName ?: "Datei")
        else -> m.text
    }

    private fun chatMessage(caller: Caller, id: String, old: ChatMessageData?, m: ChatMessageData) {
        val fam = caller.familyId
        val members = chatMembersOf(fam, m.chatId)
        val readers = notifications.readersOf(fam, Module.CHAT).filter { members == null || it.memberId in members }
        val link = "familyplaner://open/chat/${m.chatId}"
        val sender = name(fam, caller.memberId)
        if (old == null) {
            if (m.deletedForAll) return
            val chat = chatOf(fam, m.chatId)
            val direct = chat?.direct == true
            val title = when {
                members == null -> "$sender in Familie"
                direct -> sender
                else -> "$sender in ${chat?.name ?: "Gruppe"}"
            }
            val replyOwner = m.replyToId?.let { messageOwner(fam, it) }
            val baseKind = when {
                m.poll != null -> NotificationKind.CHAT_POLL
                direct -> NotificationKind.CHAT_DIRECT
                else -> NotificationKind.CHAT_GROUP
            }
            // Antwort auf meine Nachricht: eigene Art, damit man sie getrennt schalten kann.
            readers.groupBy { if (it.memberId == replyOwner) NotificationKind.CHAT_REPLY else baseKind }.forEach { (kind, rs) ->
                notifications.emit(fam, rs, kind, title, preview(m), link, caller.memberId, groupKey = "chat:${m.chatId}", chatId = m.chatId)
            }
            return
        }
        // Neue Reaktion auf eine Nachricht → nur an den Verfasser
        val newReaction = m.reactions[caller.memberId]
        if (newReaction != null && old.reactions[caller.memberId] != newReaction) {
            val owner = messageOwner(fam, id) ?: return
            readers.filter { it.memberId == owner }.let { rs ->
                notifications.emit(fam, rs, NotificationKind.CHAT_REACTION, sender, "$newReaction zu „${preview(m).take(60)}“", link, caller.memberId, chatId = m.chatId)
            }
        }
    }

    private fun event(caller: Caller, id: String, old: EventData?, e: EventData) {
        if (e.sourceId?.startsWith("device:") == true && old != null) return // laufender Import: keine Flut
        val changed = old == null || old.title != e.title || old.start != e.start || old.end != e.end || old.location != e.location
        if (!changed) return
        val fam = caller.familyId
        val zone = runCatching { ZoneId.of(family.familyTimezone(fam)) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val whenText = Instant.ofEpochMilli(e.start).atZone(zone).let {
            if (e.allDay) it.format(DateTimeFormatter.ofPattern("EE d. MMM", de)) else it.format(DateTimeFormatter.ofPattern("EE d. MMM, HH:mm", de))
        }
        val owner = name(fam, caller.memberId)
        val readers = notifications.readersOf(fam, Module.CALENDAR).filter { it.memberId in e.memberIds }
        notifications.emit(
            fam, readers, NotificationKind.EVENT_CHANGED, "", "", "familyplaner://open/event/$id", caller.memberId,
        ) { r ->
            val vis = if (r.role == Role.PARENT) ChildVisibility.FULL else e.childVisibilityOverrides[r.memberId] ?: e.childVisibility
            when (vis) {
                ChildVisibility.HIDDEN -> null
                ChildVisibility.BUSY_ONLY -> (if (old == null) "Neuer Termin" else "Termin geändert") to "Termin von $owner · $whenText"
                ChildVisibility.FULL -> (if (old == null) "Neuer Termin: ${e.title}" else "Termin geändert: ${e.title}") to
                    listOfNotNull(whenText, e.location).joinToString(" · ")
            }
        }
    }

    private fun task(caller: Caller, id: String, old: TaskData?, t: TaskData) {
        val fam = caller.familyId
        val link = "familyplaner://open/task/$id"
        val assignee = t.assigneeId
        if (assignee != null && (old == null || old.assigneeId != assignee) && t.doneAt == null) {
            val r = notifications.readersOf(fam, Module.TASKS).filter { it.memberId == assignee }
            notifications.emit(fam, r, NotificationKind.TASK_NEW, "Neue Aufgabe für dich", t.title, link, caller.memberId)
        }
        if (old != null && old.doneAt == null && t.doneAt != null && caller.role != Role.PARENT) {
            notifications.emit(
                fam, notifications.parentsOf(fam), NotificationKind.TASK_DONE,
                "${name(fam, caller.memberId)} hat eine Aufgabe erledigt", t.title + if (t.points > 0) " (⭐ ${t.points})" else "", link, caller.memberId,
            )
        }
    }

    private fun pin(caller: Caller, id: String, p: PinPostData) {
        val fam = caller.familyId
        notifications.emit(
            fam, notifications.readersOf(fam, Module.PINBOARD), NotificationKind.PIN_NEW,
            "📌 ${name(fam, caller.memberId)} an der Pinnwand", p.text.ifBlank { "📷 Foto" }, "familyplaner://open/pinboard", caller.memberId,
        )
    }

    /** Familienspiele: wer jetzt an der Reihe ist, bekommt Bescheid; am Ende alle Mitspieler. */
    private fun game(caller: Caller, id: String, old: GameData?, g: GameData) {
        val fam = caller.familyId
        val link = "familyplaner://open/game/$id"
        val readers = notifications.readersOf(fam, Module.GAMES)
        val title = "${g.kind.emoji} ${g.title.ifBlank { g.kind.title }}"
        if (g.finished) {
            if (old?.finished == true) return
            val text = Games.ranking(g).firstOrNull()?.let { (m, p) -> "Spiel beendet – vorne liegt ${name(fam, m)} mit $p Punkten." } ?: "Spiel beendet."
            notifications.emit(fam, readers.filter { it.memberId in g.players && it.memberId != caller.memberId }, NotificationKind.GAME_OVER, title, text, link, caller.memberId, groupKey = "game-$id")
            return
        }
        // 0.17.0: Sudoku spielen alle gleichzeitig – beim Start alle einladen, danach keine Zug-Meldungen
        if (g.kind == GameKind.SUDOKU) {
            if (old == null) notifications.emit(fam, readers.filter { it.memberId in g.players && it.memberId != caller.memberId }, NotificationKind.GAME_TURN, title,
                "${name(fam, caller.memberId)} hat ein Sudoku gestartet – alle lösen gleichzeitig!", link, caller.memberId, groupKey = "game-$id")
            return
        }
        // 0.25.0: Malen & Raten – Bild fertig: alle einladen, die es noch nicht erraten haben
        val d = g.draw
        if (g.kind == GameKind.DRAW && d != null && d.done && old?.draw?.done == false) {
            notifications.emit(fam, readers.filter { it.memberId != caller.memberId && Draw.canAct(g, it.memberId) }, NotificationKind.GAME_TURN, title,
                "${name(fam, g.current ?: "")} hat ein Bild gemalt – was ist das?", link, caller.memberId, groupKey = "game-$id")
            return
        }
        // 0.26.0: Rundenspiele – beim Start, bei jeder neuen Runde und zum Anschauen der Antworten alle einladen, die noch etwas tun können
        val p = g.party
        if (p != null) {
            // Geheimwort: Zu Beginn einer Runde schauen sich alle ihr Wort an, auch wenn erst eine Person dran ist
            val newRound = g.kind == GameKind.SECRET && (old == null || Party.key(old) != Party.key(g))
            val text = when {
                old == null -> if (g.kind == GameKind.SECRET) "${name(fam, caller.memberId)} hat ein Spiel gestartet – schau dir dein Wort an!" else "${name(fam, caller.memberId)} hat ein Spiel gestartet – alle spielen gleichzeitig!"
                Party.key(old) != Party.key(g) -> listOfNotNull(g.lastMove, if (g.kind == GameKind.EITHER) "Jetzt geht es um ${name(fam, p.now.focus ?: "")}." else "Runde ${g.round} kann losgehen.").joinToString(" · ")
                p.review && old.party?.review == false && g.kind == GameKind.SECRET -> "Alle Hinweise sind da – stimm ab, wer blufft!"
                g.kind == GameKind.SECRET && !p.review && Secret.next(old) != Secret.next(g) -> listOfNotNull(g.lastMove, "Du bist mit einem Hinweis dran.").joinToString(" · ")
                p.review && old.party?.review == false -> "Alle sind fertig – schau dir die Antworten an."
                else -> return
            }
            notifications.emit(fam, readers.filter { it.memberId != caller.memberId && (Party.canAct(g, it.memberId) || (newRound && it.memberId in g.players)) }, NotificationKind.GAME_TURN, title, text, link, caller.memberId, groupKey = "game-$id")
            return
        }
        val current = g.current ?: return
        if (current == caller.memberId || (old != null && old.current == current && !old.finished)) return
        val text = (g.lastMove?.let { "$it · " } ?: if (old == null) "${name(fam, caller.memberId)} hat ein neues Spiel gestartet · " else "") + "Du bist am Zug!"
        notifications.emit(fam, readers.filter { it.memberId == current }, NotificationKind.GAME_TURN, title, text, link, caller.memberId, groupKey = "game-$id")
    }

    /** 0.18.0: neues Tier in der 3D-Tierwelt – die Familie bekommt Bescheid. */
    private fun pet(caller: Caller, p: PetData) {
        val fam = caller.familyId
        val readers = notifications.readersOf(fam, Module.GAMES).filter { it.memberId != caller.memberId }
        val text = if (p.isHybrid) "Hybrid-Baby ${p.name} (${PetWorld.speciesName(p.hybridOf[0])} × ${PetWorld.speciesName(p.hybridOf[1])}) ist geboren!"
            else "${p.name} (${PetWorld.speciesName(p.species)}) von ${name(fam, caller.memberId)} zieht ein. Kommt vorbei und winkt!"
        notifications.emit(fam, readers, NotificationKind.GAME_TURN, "🐣 Neu in der Tierwelt", text, "familyplaner://open/petworld", caller.memberId, groupKey = "petworld")
    }

    /** 0.18.1: Hybrid-Anfrage an die Besitzenden des zweiten Tiers. */
    private fun petRequest(caller: Caller, r: PetRequestData) {
        val fam = caller.familyId
        val pets = petsOf(fam)
        val from = pets[r.fromPet] ?: return
        val to = pets[r.toPet] ?: return
        val readers = notifications.readersOf(fam, Module.GAMES).filter { it.memberId in to.owners && it.memberId != caller.memberId }
        notifications.emit(fam, readers, NotificationKind.GAME_TURN, "💞 Hybrid-Anfrage für ${to.name}",
            "${name(fam, caller.memberId)} möchte, dass ${from.name} und ${to.name} ein Hybrid-Baby bekommen. Öffne Haustier zum Annehmen oder Ablehnen.",
            "familyplaner://open/petworld", caller.memberId, groupKey = "petworld")
    }

    /** 0.18.1: Wochen-Quest geschafft → alle Bescheid geben (einmal, beim Überschreiten des Ziels). */
    private fun petQuest(caller: Caller, old: PetQuestData?, q: PetQuestData) {
        if (!q.done || old?.done == true) return
        val fam = caller.familyId
        val kind = runCatching { QuestKind.valueOf(q.kind) }.getOrNull() ?: return
        notifications.emit(fam, notifications.readersOf(fam, Module.GAMES), NotificationKind.GAME_TURN, "🏆 Wochen-Quest geschafft!",
            "${kind.emoji} ${kind.title} – erledigt! Alle bekommen ${PetQuests.REWARD_TREATS} Leckerlis für ihre Tiere.",
            "familyplaner://open/petworld", null, groupKey = "petworld")
    }

    private fun shopping(caller: Caller, s: ShoppingItemData) {
        val fam = caller.familyId
        notifications.emit(
            fam, notifications.readersOf(fam, Module.SHOPPING), NotificationKind.SHOPPING_NEW,
            "🛒 Einkaufsliste", "${name(fam, caller.memberId)}: ${s.name}", "familyplaner://open/shopping", caller.memberId,
            groupKey = "shopping",
        )
    }

    fun joinRequest(familyId: String, memberId: String, memberName: String) {
        notifications.emit(
            familyId, notifications.parentsOf(familyId), NotificationKind.JOIN_REQUEST,
            "Beitrittsanfrage", "$memberName möchte der Familie beitreten.", "familyplaner://open/requests",
        )
    }

    @Suppress("unused")
    private fun recipients(list: List<Recipient>) = list
}
