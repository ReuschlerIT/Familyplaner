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

    fun create(kind: GameKind, players: List<String>, level: GameLevel, rounds: Int, pairs: PairsSetup? = null, cats: List<String>? = null, colors: List<Int>? = null, oneRow: Boolean = false, photos: List<String>? = null, onCreated: (String) -> Unit) {
        val me = myId ?: return
        viewModelScope.launch {
            // Buchstabenfeld und Sudoku brauchen etwas Rechenzeit
            val g = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Games.new(kind, players, level, rounds, me, pairs = pairs, cats = cats, colors = colors, oneRow = oneRow, photos = photos) }
            onCreated(sync.save(RecordTypes.GAME, GameData.serializer(), g))
        }
    }

    /** Einen Zug speichern: [change] bekommt den aktuellen Stand und liefert den neuen (oder null = nichts tun). */
    fun move(id: String, change: (GameData) -> GameData?) {
        val cur = games.value.firstOrNull { it.id == id }?.data ?: return
        val next = change(cur) ?: return
        if (next == cur) return
        viewModelScope.launch { sync.save(RecordTypes.GAME, GameData.serializer(), next, id) }
    }

    fun skip(id: String) {
        val g = games.value.firstOrNull { it.id == id }?.data ?: return
        if (g.kind == GameKind.DRAW) draw(id, DrawAction(DrawActionKind.NEXT, Draw.turnKey(g)))
        else if (Party.isParty(g.kind)) party(id, PartyAction(PartyActionKind.NEXT, Party.key(g))) else skipTurn(id)
    }

    private fun skipTurn(id: String) = move(id) { g ->
        val base = g.copy(moves = g.moves + 1, lastBy = myId, lastMove = "${name(g.current)} wurde übersprungen")
        if (g.kind == GameKind.PAIRS) Pairs.skip(base) else if (g.kind == GameKind.LUDO) Ludo.skip(base) else if (g.kind == GameKind.CARDS) Cards.skip(base) else Games.advance(base).let { if (g.kind == GameKind.WORDS) it.copy(round = g.round) else it }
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

    // ---------- Malen & Raten (0.25.0) ----------
    val drawLive = sync.drawLive
    fun sendDrawLive(live: DrawLive) = sync.sendDrawLive(live)
    suspend fun fetchDrawLive(id: String) = sync.fetchDrawLive(id)

    /** Läuft gerade eine Aktion? Dann keine zweite losschicken. */
    val drawBusy = MutableStateFlow(false)
    fun draw(id: String, action: DrawAction, onDone: () -> Unit = {}) = act(onDone) { sync.drawAct(id, action) }
    /** 0.26.0: Rundenspiele für alle gleichzeitig. */
    fun party(id: String, action: PartyAction, onDone: () -> Unit = {}) = act(onDone) { sync.partyAct(id, action) }
    private fun act(onDone: () -> Unit, call: suspend () -> Unit) {
        if (drawBusy.value) return
        drawBusy.value = true
        viewModelScope.launch {
            try { call(); onDone() }
            catch (e: de.reuschlerit.familyplaner.data.ApiError) {
                de.reuschlerit.familyplaner.ui.components.Feedback.show(if (e.code == "offline") "Keine Verbindung zum Server – bitte gleich noch einmal versuchen." else e.message)
                sync.syncSoon()
            } finally { drawBusy.value = false }
        }
    }

    // ---------- Familien-Paare (0.25.0): Fotos aus der Galerie ----------
    val albums = sync.observe(RecordTypes.ALBUM, AlbumData.serializer()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val photos = sync.observe(RecordTypes.PHOTO, PhotoData.serializer())
        .map { l -> l.filter { it.data.kind == PhotoKind.IMAGE } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Alben mit Fotos, die alle [players] sehen dürfen → Bild-IDs. */
    fun sharedAlbums(albums: List<Item<AlbumData>>, photos: List<Item<PhotoData>>, players: List<String>): List<Triple<String, String, List<String>>> {
        val byAlbum = photos.groupBy({ it.data.albumId }, { it.data.mediaId })
        return albums.filter { a -> players.all { p -> Albums.visibleTo(a.data, a.ownerId, p, member(p)?.role == Role.PARENT) } }
            .mapNotNull { a -> byAlbum[a.id]?.distinct()?.let { Triple(a.id, a.data.title, it) } }.sortedBy { it.second.lowercase() }
    }

    val rummyLive = sync.rummyLive
    fun sendRummyLive(live: RummyLive) = sync.sendRummyLive(live)
    suspend fun fetchRummyLive(id: String) = sync.fetchRummyLive(id)
}
