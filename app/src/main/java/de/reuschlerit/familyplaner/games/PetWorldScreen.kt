package de.reuschlerit.familyplaner.games

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
    private val photos = sync.observe(RecordTypes.PET_PHOTO, PetPhotoData.serializer())
    private val quests = sync.observe(RecordTypes.PET_QUEST, PetQuestData.serializer())

    private data class World(
        val pets: List<Item<PetData>>, val rels: List<Item<PetRelationData>>, val reqs: List<Item<PetRequestData>>,
        val tasksDone: Int, val photos: List<Item<PetPhotoData>>, val quests: List<Item<PetQuestData>>,
    )

    private val world: StateFlow<World> = combine(
        combine(pets, rels, reqs) { p, r, q -> Triple(p, r, q) },
        combine(tasks, photos, quests) { t, ph, qu -> Triple(t, ph, qu) },
        account.me,
    ) { (p, r, q), (t, ph, qu), me ->
        World(p, r, q, t.count { it.data.doneAt != null && it.data.doneBy != null && it.data.doneBy == me?.member?.id }, ph, qu)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, World(emptyList(), emptyList(), emptyList(), 0, emptyList(), emptyList()))

    private val myId: String? get() = account.me.value?.member?.id
    private val canWrite: Boolean get() = account.me.value?.permissions?.get(Module.GAMES) == PermissionLevel.WRITE

    private fun treatsLeft(w: World = world.value): Int {
        val spent = w.pets.filter { !it.data.isHybrid && myId in it.data.owners }.sumOf { it.data.treatsSpent }
        return PetWorld.treatsLeft(w.tasksDone, spent, w.quests.count { it.data.done })
    }

    private fun week() = PetQuests.weekKey(System.currentTimeMillis())
    private fun questNow(w: World = world.value): PetQuestData = w.quests.firstOrNull { it.data.week == week() }?.data ?: PetQuests.newQuest(week())

    /** Eigenen Beitrag zur Wochen-Quest erhöhen, wenn die Aktion zur Quest dieser Woche passt. */
    private suspend fun bumpQuest(kind: QuestKind?) {
        val me = myId ?: return
        val familyId = account.me.value?.family?.id ?: return
        val q = questNow()
        if (kind == null || q.kind != kind.name) return
        val mine = (q.counts[me] ?: 0) + 1
        sync.save(RecordTypes.PET_QUEST, PetQuestData.serializer(), q.copy(counts = q.counts + (me to mine)), PetQuests.questId(familyId, q.week))
    }

    /** Album offen? Nur dann gehen die Bilder an die Seite (sie sind groß). */
    private val albumOpen = MutableStateFlow(false)
    val album: Flow<String?> = combine(albumOpen, photos) { open, list ->
        if (!open) null else buildJsonObject { list.forEach { put(it.id, it.data.img) } }.toString()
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
                // Wer sich schon verabschiedet hat, sieht das Tier nicht mehr (Hybride warten noch auf die anderen)
                w.pets.filter { me?.member?.id !in it.data.goodbye }.forEach { item ->
                    val p = PetWorld.current(item.data, now)
                    addJsonObject {
                        put("id", item.id); put("sp", p.species); put("n", p.name); put("born", p.bornAt)
                        putJsonArray("o") { p.owners.forEach { add(it) } }
                        putJsonArray("parents") { p.parents.forEach { add(it) } }
                        if (p.isHybrid) putJsonArray("hy") { p.hybridOf.forEach { add(it) } } else put("hy", JsonNull)
                        putJsonObject("st") { put("h", p.hunger); put("c", p.clean); put("f", p.joy); put("e", p.energy) }
                        put("sl", p.sleepUntil)
                        put("due", PetWorld.farewellDue(p, now))
                    }
                }
            }
            putJsonObject("rel") { w.rels.forEach { put(it.data.a + "|" + it.data.b, it.data.hearts) } }
            putJsonArray("requests") { w.reqs.forEach { q -> addJsonObject { put("id", q.id); put("from", q.data.fromPet); put("to", q.data.toPet) } } }
            putJsonArray("photos") {
                w.photos.sortedByDescending { it.data.takenAt }.forEach { ph ->
                    addJsonObject { put("id", ph.id); put("pet", ph.data.pet); put("at", ph.data.takenAt); put("by", ph.data.by); put("cap", ph.data.caption); put("auto", ph.data.auto) }
                }
            }
            val q = questNow(w)
            val kind = PetQuests.kindFor(q.week)
            putJsonObject("quest") {
                put("title", kind.title); put("emoji", kind.emoji); put("goal", q.goal); put("total", q.total)
                put("mine", q.counts[me?.member?.id] ?: 0); put("done", q.done); put("reward", PetQuests.REWARD_TREATS)
            }
            put("questsDone", w.quests.count { it.data.done })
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

    private suspend fun careMine(id: String, kind: PetCare, favorite: Boolean = false): Boolean {
        val item = pet(id) ?: return false
        val me = myId ?: return false
        if (me !in item.data.owners) return false
        val next = PetWorld.care(item.data, kind, System.currentTimeMillis(), treatsLeft(), favorite) ?: return false
        savePet(id, next)
        return true
    }

    /** Aktion von der Seite. */
    fun act(json: String) {
        val o = runCatching { FamilyJson.parseToJsonElement(json).jsonObject }.getOrNull() ?: return
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        val me = myId ?: return
        if (s("a") == "album") { albumOpen.value = o["open"]?.jsonPrimitive?.booleanOrNull == true; return }
        if (!canWrite) { Feedback.show("Du darfst die Haustiere nur ansehen."); return }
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
                    if (careMine(s("id") ?: return@launch, kind, o["fav"]?.jsonPrimitive?.booleanOrNull == true)) bumpQuest(PetQuests.kindOf(kind))
                    else if (kind == PetCare.TREAT) Feedback.show("Keine Leckerlis übrig.")
                }
                "farewell" -> {
                    val item = pet(s("id")) ?: return@launch
                    if (me !in item.data.owners || !PetWorld.farewellDue(item.data, System.currentTimeMillis())) return@launch
                    val next = PetWorld.farewell(item.data, me, account.members.first().map { it.id }.toSet())
                    if (next == null) sync.delete(item.id) else savePet(item.id, next)
                }
                "photo" -> {
                    val petId = s("pet") ?: return@launch
                    val img = s("img") ?: return@launch
                    if (pet(petId) == null || img.length > PetQuests.MAX_PHOTO_CHARS) return@launch
                    val auto = o["auto"]?.jsonPrimitive?.booleanOrNull == true
                    sync.save(RecordTypes.PET_PHOTO, PetPhotoData.serializer(),
                        PetPhotoData(petId, img, s("cap")?.take(80).orEmpty(), System.currentTimeMillis(), me, auto))
                    if (!auto) { bumpQuest(QuestKind.PHOTO); Feedback.show("📸 Foto im Album gespeichert") }
                }
                "photoDelete" -> {
                    val id = s("id") ?: return@launch
                    val ph = world.value.photos.firstOrNull { it.id == id } ?: return@launch
                    val parent = account.me.value?.let { it.member.role == Role.PARENT && !it.gamesOnly } == true
                    if (ph.data.by == me || parent || pet(ph.data.pet)?.data?.owners?.contains(me) == true) sync.delete(id)
                }
                "play" -> {
                    val mine = s("mine") ?: return@launch; val other = s("other") ?: return@launch
                    if (pet(mine)?.data?.owners?.contains(me) != true || pet(other) == null) return@launch
                    careMine(mine, PetCare.PLAY)
                    // 0.19.7: Ball-Spiel – Herzen je nach Treffern (1 bis 5)
                    addHearts(mine, other, (o["hearts"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 5))
                    bumpQuest(QuestKind.PLAY)
                }
                "wave" -> {
                    val mine = s("mine") ?: return@launch; val other = s("other") ?: return@launch
                    if (pet(mine)?.data?.owners?.contains(me) != true || pet(other) == null) return@launch
                    addHearts(mine, other, 1)
                    bumpQuest(QuestKind.WAVE)
                }
                "challenge" -> {
                    val mine = world.value.pets.firstOrNull { !it.data.isHybrid && me in it.data.owners } ?: return@launch
                    careMine(mine.id, PetCare.PLAY)
                    world.value.pets.filter { it.id != mine.id }.forEach { addHearts(mine.id, it.id, 3) }
                    bumpQuest(QuestKind.CHALLENGE)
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
    var crashed by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(ready, state, web) {
        val s = state ?: return@LaunchedEffect
        if (ready) web?.evaluateJavascript("window.fpState && window.fpState($s)", null)
    }
    val album by vm.album.collectAsState(initial = null)
    LaunchedEffect(ready, album, web) {
        val a = album ?: return@LaunchedEffect
        if (ready) web?.evaluateJavascript("window.fpPhotos && window.fpPhotos($a)", null)
    }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    // 0.18.3: Vollbild (hochkant und quer); Zurück über den Knopf im Garten oder die System-Geste
    FullscreenWhileShown()
    Box(Modifier.fillMaxSize().background(Color(0xFF9FD3F5))) {
        if (crashed) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Die 3D-Ansicht wurde vom Gerät beendet.", style = MaterialTheme.typography.titleMedium, color = Color(0xFF14213D))
                Spacer(Modifier.height(12.dp))
                Button(onClick = { nav.popBackStack() }) { Text("Zurück") }
            }
        } else AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.parseColor("#9FD3F5"))
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false   // Abschiedsmelodie startet ohne Antippen
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR || m.messageLevel() == ConsoleMessage.MessageLevel.WARNING)
                                Log.w("PetWorld", "${m.message()} (${m.lineNumber()})")
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        // Nur die eingebaute Seite – keine anderen Adressen öffnen
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        override fun onPageFinished(view: WebView, url: String?) { ready = true }
                        // Stürzt die Grafik ab, bleibt die App offen
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            Log.w("PetWorld", "WebView beendet (crash=${detail.didCrash()})")
                            if (web === view) web = null
                            ready = false; crashed = true
                            (view.parent as? ViewGroup)?.removeView(view)
                            view.destroy()
                            return true
                        }
                    }
                    val main = Handler(Looper.getMainLooper())
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun act(json: String) {
                            main.post {
                                if (json.contains("\"a\":\"back\"")) { nav.popBackStack(); return@post }
                                if (!json.contains("\"a\":\"album\"")) Haptics.tap(context)
                                vm.act(json)
                            }
                        }
                    }, "Android")
                    loadUrl("file:///android_asset/petworld/index.html")
                    web = this
                }
            },
        )
    }
}
