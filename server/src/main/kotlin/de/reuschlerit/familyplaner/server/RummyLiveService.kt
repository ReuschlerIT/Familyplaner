package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.GameData
import de.reuschlerit.familyplaner.shared.RecordTypes
import de.reuschlerit.familyplaner.shared.Rummy
import de.reuschlerit.familyplaner.shared.RummyLive

/** 0.21.0: Zahlen-Rommé live: Was die Person am Zug gerade auslegt, sehen die anderen sofort. Liegt nur im Arbeitsspeicher. */
class RummyLiveService(private val sync: SyncService, private val ws: WsHub) {
    private val latest = object : LinkedHashMap<String, RummyLive>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RummyLive>) = size > 200
    }

    private fun game(caller: Caller, id: String): GameData =
        sync.record(caller.familyId, RecordTypes.GAME, id, GameData.serializer())?.takeIf { caller.memberId in it.players } ?: throw notFound("Spiel nicht gefunden.")

    fun update(caller: Caller, id: String, live: RummyLive) {
        val g = game(caller, id)
        // Verspätete oder unpassende Zwischenstände einfach übergehen
        val clean = Rummy.cleanLive(g, live.copy(gameId = id), caller.memberId) ?: return
        synchronized(latest) { latest[id] = clean }
        ws.sendRummy(caller.familyId, g.players, clean, caller.deviceId)
    }

    /** Für alle, die das Spiel erst jetzt öffnen. */
    fun current(caller: Caller, id: String): RummyLive? {
        val g = game(caller, id)
        return synchronized(latest) { latest[id] }?.takeIf { it.moves == g.moves && !g.finished }
    }
}
