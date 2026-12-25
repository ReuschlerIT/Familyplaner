package de.reuschlerit.familyplaner.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GamesViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val games: StateFlow<List<Item<GameData>>> = sync.observe(RecordTypes.GAME, GameData.serializer())
        .map { list -> list.filter { it.data.kind.available }.sortedWith(compareBy<Item<GameData>> { it.data.finished }.thenByDescending { it.updatedAt }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.let { it.member.role == Role.PARENT && !it.gamesOnly } == true
    /** 0.19.7: Spiele-Tablet (nur Familienspiele, verknüpft mit dem Konto eines Mitglieds). */
    val gamesOnly: Boolean get() = account.session.value?.gamesOnly == true
    fun logout() { viewModelScope.launch { account.logout() } }
    fun canPlay(): Boolean = me.value?.permissions?.get(Module.GAMES) == PermissionLevel.WRITE

    fun game(id: String): Flow<Item<GameData>?> = games.map { l -> l.firstOrNull { it.id == id } }

    fun name(id: String?): String = members.value.firstOrNull { it.id == id }?.name ?: "Jemand"
    fun member(id: String?): MemberDto? = members.value.firstOrNull { it.id == id }

    /** Darf eingreifen (überspringen, beenden, löschen): wer das Spiel gestartet hat, und Eltern. */
    fun isAdmin(item: Item<GameData>): Boolean = isParent || item.ownerId == myId || item.data.createdBy == myId

    fun create(kind: GameKind, players: List<String>, level: GameLevel, rounds: Int, onCreated: (String) -> Unit) {
        val me = myId ?: return
        val g = Games.new(kind, players, level, rounds, me)
        viewModelScope.launch { onCreated(sync.save(RecordTypes.GAME, GameData.serializer(), g)) }
    }

    /** Einen Zug speichern: [change] bekommt den aktuellen Stand und liefert den neuen (oder null = nichts tun). */
    fun move(id: String, change: (GameData) -> GameData?) {
        val cur = games.value.firstOrNull { it.id == id }?.data ?: return
        val next = change(cur) ?: return
        if (next == cur) return
        viewModelScope.launch { sync.save(RecordTypes.GAME, GameData.serializer(), next, id) }
    }

    fun skip(id: String) = move(id) { g ->
        val base = g.copy(moves = g.moves + 1, lastBy = myId, lastMove = "${name(g.current)} wurde übersprungen")
        Games.advance(base).let { if (g.kind == GameKind.WORDS) it.copy(round = g.round) else it }
            // 0.19.0: Würfelglück – die nächste Person beginnt mit frischen Würfeln
            .let { if (it.kind == GameKind.DICE) it.copy(dice = it.dice?.copy(dice = List(5) { 0 }, held = List(5) { false }, rolls = 0)) else it }
    }

    fun finish(id: String) = move(id) { it.copy(finished = true, moves = it.moves + 1, lastBy = myId, lastMove = "${name(myId)} hat das Spiel beendet") }

    fun delete(id: String) { viewModelScope.launch { sync.delete(id) } }

    /** 0.16.6: mehrere (beendete) Spiele löschen. */
    fun deleteAll(ids: List<String>) {
        viewModelScope.launch {
            ids.forEach { sync.delete(it) }
            de.reuschlerit.familyplaner.ui.components.Feedback.show("${ids.size} ${if (ids.size == 1) "Spiel" else "Spiele"} gelöscht")
        }
    }

    fun refresh() = sync.syncSoon()

    val rummyLive = sync.rummyLive
    fun sendRummyLive(live: RummyLive) = sync.sendRummyLive(live)
    suspend fun fetchRummyLive(id: String) = sync.fetchRummyLive(id)
}
