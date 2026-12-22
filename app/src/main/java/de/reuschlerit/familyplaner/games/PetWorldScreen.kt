package de.reuschlerit.familyplaner.games

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Feedback
import de.reuschlerit.familyplaner.ui.components.Haptics
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import javax.inject.Inject

// ============================================================================
// 0.18.0: 3D-Tierwelt. Der Garten ist eine Three.js-Seite (assets/petworld, läuft offline in einer WebView).
// Die App liefert den Stand als JSON (window.fpState) und speichert die Aktionen der Seite (Android.act)
// als normale Datensätze (pet, pet_relation, pet_request). Der Server prüft alle Regeln.
// ============================================================================

@HiltViewModel
class PetWorldViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
) : ViewModel() {
    private val pets = sync.observe(RecordTypes.PET, PetData.serializer())
    private val rels = sync.observe(RecordTypes.PET_RELATION, PetRelationData.serializer())
    private val reqs = sync.observe(RecordTypes.PET_REQUEST, PetRequestData.serializer())
    private val tasks = sync.observe(RecordTypes.TASK, TaskData.serializer())

    private data class World(val pets: List<Item<PetData>>, val rels: List<Item<PetRelationData>>, val reqs: List<Item<PetRequestData>>, val tasksDone: Int)

    private val world: StateFlow<World> = combine(pets, rels, reqs, tasks, account.me) { p, r, q, t, me ->
        World(p, r, q, t.count { it.data.doneAt != null && it.data.doneBy != null && it.data.doneBy == me?.member?.id })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, World(emptyList(), emptyList(), emptyList(), 0))

    private val myId: String? get() = account.me.value?.member?.id
    private val canWrite: Boolean get() = account.me.value?.permissions?.get(Module.GAMES) == PermissionLevel.WRITE

    private fun treatsLeft(w: World = world.value): Int {
        val spent = w.pets.filter { !it.data.isHybrid && myId in it.data.owners }.sumOf { it.data.treatsSpent }
        return PetWorld.treatsLeft(w.tasksDone, spent)
    }

    /** Stand für die Seite (aktuelle Pflegewerte, Herzen, Anfragen). */
    fun state(dark: Boolean): Flow<String> = combine(world, account.members, account.me) { w, members, me ->
        val now = System.currentTimeMillis()
        buildJsonObject {
            put("dark", dark)
            put("me", me?.member?.id)
            put("canWrite", me?.permissions?.get(Module.GAMES) == PermissionLevel.WRITE)
            put("treats", treatsLeft(w))
            putJsonArray("members") { members.forEach { m -> addJsonObject { put("id", m.id); put("n", m.name); put("c", m.color) } } }
            putJsonArray("pets") {
                w.pets.forEach { item ->
                    val p = PetWorld.current(item.data, now)
                    addJsonObject {
                        put("id", item.id); put("sp", p.species); put("n", p.name); put("born", p.bornAt)
                        putJsonArray("o") { p.owners.forEach { add(it) } }
                        if (p.isHybrid) putJsonArray("hy") { p.hybridOf.forEach { add(it) } } else put("hy", JsonNull)
                        putJsonObject("st") { put("h", p.hunger); put("c", p.clean); put("f", p.joy); put("e", p.energy) }
                    }
                }
            }
            putJsonObject("rel") { w.rels.forEach { put(it.data.a + "|" + it.data.b, it.data.hearts) } }
            putJsonArray("requests") { w.reqs.forEach { q -> addJsonObject { put("id", q.id); put("from", q.data.fromPet); put("to", q.data.toPet) } } }
        }.toString()
    }

    private fun pet(id: String?) = world.value.pets.firstOrNull { it.id == id }

    private suspend fun savePet(id: String, p: PetData) = sync.save(RecordTypes.PET, PetData.serializer(), p, id)

    private suspend fun addHearts(a: String, b: String, plus: Int) {
        val id = PetWorld.relId(a, b)
        val cur = world.value.rels.firstOrNull { it.id == id }?.data?.hearts ?: 0
        val next = (cur + plus.coerceAtMost(PetWorld.MAX_HEARTS_STEP)).coerceAtMost(100)
        if (next != cur) sync.save(RecordTypes.PET_RELATION, PetRelationData.serializer(), PetWorld.relation(a, b, next), id)
    }

    private suspend fun careMine(id: String, kind: PetCare): Boolean {
        val item = pet(id) ?: return false
        val me = myId ?: return false
        if (me !in item.data.owners) return false
        val next = PetWorld.care(item.data, kind, System.currentTimeMillis(), treatsLeft()) ?: return false
        savePet(id, next)
        return true
    }

    /** Aktion von der Seite. */
    fun act(json: String) {
        val o = runCatching { FamilyJson.parseToJsonElement(json).jsonObject }.getOrNull() ?: return
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        val me = myId ?: return
        if (!canWrite) { Feedback.show("Du darfst die Tierwelt nur ansehen."); return }
        viewModelScope.launch {
            when (s("a")) {
                "claim" -> {
                    val sp = s("sp") ?: return@launch
                    val name = s("name")?.trim()?.take(20)?.ifEmpty { null } ?: PetWorld.speciesName(sp)
                    val family = world.value.pets.map { it.data }
                    val p = PetWorld.newPet(sp, name, me, System.currentTimeMillis())
                    when (PetWorld.checkCreate(p, me, family)) {
                        null -> savePet(java.util.UUID.randomUUID().toString(), p)
                        "species_taken" -> Feedback.show("Diese Tierart ist schon vergeben.")
                        "already_has_pet" -> Feedback.show("Du hast schon ein Tier.")
                        else -> Feedback.show("Das geht leider nicht.")
                    }
                }
                "care" -> {
                    val kind = runCatching { PetCare.valueOf(s("kind")!!) }.getOrNull() ?: return@launch
                    if (!careMine(s("id") ?: return@launch, kind) && kind == PetCare.TREAT) Feedback.show("Keine Leckerlis übrig.")
                }
                "play" -> {
                    val mine = s("mine") ?: return@launch; val other = s("other") ?: return@launch
                    if (pet(mine)?.data?.owners?.contains(me) != true || pet(other) == null) return@launch
                    careMine(mine, PetCare.PLAY)
                    addHearts(mine, other, 5)
                }
                "wave" -> {
                    val mine = s("mine") ?: return@launch; val other = s("other") ?: return@launch
                    if (pet(mine)?.data?.owners?.contains(me) != true || pet(other) == null) return@launch
                    addHearts(mine, other, 1)
                }
                "challenge" -> {
                    val mine = world.value.pets.firstOrNull { !it.data.isHybrid && me in it.data.owners } ?: return@launch
                    careMine(mine.id, PetCare.PLAY)
                    world.value.pets.filter { it.id != mine.id }.forEach { addHearts(mine.id, it.id, 3) }
                }
                "hybridRequest" -> {
                    val from = pet(s("from")) ?: return@launch; val to = pet(s("to")) ?: return@launch
                    if (me !in from.data.owners) return@launch
                    val hearts = world.value.rels.firstOrNull { it.id == PetWorld.relId(from.id, to.id) }?.data?.hearts ?: 0
                    PetWorld.hybridProblem(from.data, to.data, hearts, System.currentTimeMillis())?.let { Feedback.show(it); return@launch }
                    sync.save(RecordTypes.PET_REQUEST, PetRequestData.serializer(), PetRequestData(from.id, to.id, me))
                }
                "hybridAccept" -> {
                    val reqId = s("id") ?: return@launch
                    val q = world.value.reqs.firstOrNull { it.id == reqId }?.data ?: return@launch
                    val a = pet(q.fromPet) ?: return@launch; val b = pet(q.toPet) ?: return@launch
                    if (me !in b.data.owners) return@launch
                    val hearts = world.value.rels.firstOrNull { it.id == PetWorld.relId(a.id, b.id) }?.data?.hearts ?: 0
                    PetWorld.hybridProblem(a.data, b.data, hearts, System.currentTimeMillis())?.let { Feedback.show(it); return@launch }
                    val now = System.currentTimeMillis()
                    val baby = PetData(species = b.data.species, name = PetWorld.hybridName(a.data.species, b.data.species),
                        owners = (a.data.owners + b.data.owners).distinct(), bornAt = now, hybridOf = listOf(a.data.species, b.data.species),
                        parents = listOf(a.id, b.id), hunger = 90, clean = 95, joy = 85, energy = 90, careAt = now)
                    savePet(java.util.UUID.randomUUID().toString(), baby)
                    sync.delete(reqId)
                    Feedback.show("🐣 ${baby.name} ist geboren!")
                }
                "hybridDecline" -> sync.delete(s("id") ?: return@launch)
            }
        }
    }

    fun refresh() = sync.syncSoon()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PetWorldScreen(nav: NavHostController, vm: PetWorldViewModel = hiltViewModel()) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val state by remember(dark) { vm.state(dark) }.collectAsState(initial = null)
    var ready by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(ready, state, web) {
        val s = state ?: return@LaunchedEffect
        if (ready) web?.evaluateJavascript("window.fpState && window.fpState($s)", null)
    }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    SubScaffold("3D-Tierwelt", nav) { pad ->
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(pad),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        // Nur die eingebaute Seite – keine anderen Adressen öffnen
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        override fun onPageFinished(view: WebView, url: String?) { ready = true }
                    }
                    val main = Handler(Looper.getMainLooper())
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun act(json: String) { main.post { Haptics.tap(context); vm.act(json) } }
                    }, "Android")
                    loadUrl("file:///android_asset/petworld/index.html")
                    web = this
                }
            },
        )
    }
}
