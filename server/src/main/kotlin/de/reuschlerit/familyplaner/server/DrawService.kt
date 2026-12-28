package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*

/**
 * 0.25.0: Malen & Raten. Mehrere raten gleichzeitig: Der Server rechnet jede Aktion auf dem aktuellen Stand aus,
 * damit sich niemand gegenseitig überschreibt. Das entstehende Bild liegt nur im Arbeitsspeicher.
 */
class DrawService(private val sync: SyncService, private val family: FamilyService, private val ws: WsHub) {
    private val latest = object : LinkedHashMap<String, DrawLive>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DrawLive>) = size > 100
    }

    private fun game(caller: Caller, id: String): GameData =
        sync.record(caller.familyId, RecordTypes.GAME, id, GameData.serializer())?.takeIf { it.kind == GameKind.DRAW && (caller.memberId in it.players || caller.isParent) }
            ?: throw notFound("Spiel nicht gefunden.")

    /** Lesen, Rechnen und Speichern am Stück: Zwei gleichzeitige Tipps dürfen sich nicht überschreiben. */
    private val lock = Any()

    fun act(caller: Caller, id: String, action: DrawAction): GameData = synchronized(lock) {
        val names = family.memberNames(caller.familyId)
        repeat(6) {
            val g = game(caller, id)
            val admin = caller.isParent || g.createdBy == caller.memberId
            val next = Draw.apply(g, caller.memberId, action, admin, { m -> names[m] ?: "Jemand" })
                ?: throw badRequest("draw_over", "Das geht bei diesem Bild nicht mehr.")
            val r = sync.push(caller, PushRequest(listOf(PushChange(id, RecordTypes.GAME, FamilyJson.encodeToJsonElement(GameData.serializer(), next)))), trusted = true).results.single()
            if (r.accepted) return next
            // Inzwischen hat jemand das Spiel beendet oder geändert: auf dem neuen Stand noch einmal
            if (r.error != "game_stale") throw forbidden("Das ist in diesem Spiel nicht erlaubt.")
        }
        throw badRequest("busy", "Das hat gerade nicht geklappt. Bitte noch einmal versuchen.")
    }

    fun live(caller: Caller, id: String, live: DrawLive) {
        val g = game(caller, id)
        if (g.finished || g.current != caller.memberId || g.draw?.word == null || g.draw?.done == true || live.turnKey != Draw.turnKey(g) || !Draw.validStrokes(live.strokes)) return
        val clean = live.copy(gameId = id)
        synchronized(latest) { latest[id] = clean }
        ws.sendDraw(caller.familyId, g.players, clean, caller.deviceId)
    }

    /** Für alle, die erst jetzt dazukommen – und für die malende Person nach einem Neustart der App. */
    fun current(caller: Caller, id: String): DrawLive? {
        val g = game(caller, id)
        return synchronized(latest) { latest[id] }?.takeIf { it.turnKey == Draw.turnKey(g) && !g.finished }
    }
}
