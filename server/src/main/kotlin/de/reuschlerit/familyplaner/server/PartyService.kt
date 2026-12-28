package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*

/**
 * 0.26.0: Stadt, Land, Fluss · Wortsuche · Labyrinth-Rennen · Schätz-Duell · Entweder – Oder.
 * Alle spielen gleichzeitig; der Server rechnet jede Aktion auf dem aktuellen Stand aus, damit keine Abgabe verloren geht.
 */
class PartyService(private val sync: SyncService, private val family: FamilyService, private val clock: AppClock) {
    private val lock = Any()

    fun act(caller: Caller, id: String, action: PartyAction): GameData = synchronized(lock) {
        val names = family.memberNames(caller.familyId)
        repeat(6) {
            val g = sync.record(caller.familyId, RecordTypes.GAME, id, GameData.serializer())?.takeIf { Party.isParty(it.kind) && (caller.memberId in it.players || caller.isParent) }
                ?: throw notFound("Spiel nicht gefunden.")
            val admin = caller.isParent || g.createdBy == caller.memberId
            val next = Party.apply(g, caller.memberId, action, admin, clock.now(), { m -> names[m] ?: "Jemand" })
                ?: throw badRequest("round_over", "Das geht in dieser Runde nicht mehr.")
            val r = sync.push(caller, PushRequest(listOf(PushChange(id, RecordTypes.GAME, FamilyJson.encodeToJsonElement(GameData.serializer(), next)))), trusted = true).results.single()
            if (r.accepted) return next
            // Inzwischen hat jemand das Spiel beendet oder geändert: auf dem neuen Stand noch einmal
            if (r.error != "game_stale") throw forbidden("Das ist in diesem Spiel nicht erlaubt.")
        }
        throw badRequest("busy", "Das hat gerade nicht geklappt. Bitte noch einmal versuchen.")
    }
}
