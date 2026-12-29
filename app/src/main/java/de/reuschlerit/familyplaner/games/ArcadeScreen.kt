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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import coil.imageLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import javax.inject.Inject

// ============================================================================
// 0.19.0: Arcade-Spiele (assets/arcade/*.html) in einer WebView. Die App liefert Name, Farbe und die
// Familien-Bestenliste (window.fpInit) und speichert Ergebnisse als arcade_score. Für die Schlangen-Party
// hält die App die Live-Verbindung zum Server (/ws/snake) und reicht den Spielstand an die Seite weiter.
// ============================================================================

@HiltViewModel
class ArcadeViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
    private val api: ApiClient,
    private val store: SessionStore,
) : ViewModel() {
    val scores = sync.observe(RecordTypes.ARCADE_SCORE, ArcadeScoreData.serializer())
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val myId get() = account.me.value?.member?.id

    /** Album mit Fotos für das Schiebepuzzle. */
    private data class PuzzleAlbum(val id: String, val title: String, val photos: List<String>)

    /** 0.31.1: Schiebepuzzle – nur Alben, die es noch gibt und die man selbst sehen darf (am Spiele-Tablet keine). */
    private val puzzleAlbums = combine(sync.observe(RecordTypes.ALBUM, AlbumData.serializer()), sync.observe(RecordTypes.PHOTO, PhotoData.serializer())) { albums, photos ->
        val by = photos.filter { it.data.kind == PhotoKind.IMAGE }.groupBy({ it.data.albumId }, { it.data.mediaId })
        albums.mapNotNull { a -> by[a.id]?.distinct()?.let { PuzzleAlbum(a.id, a.data.title, it) } }.sortedBy { it.title.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private var lastPhoto = ""

    /**
     * Foto für window.fpPhoto, quadratisch zugeschnitten. [ask]: {"id": gewünschtes Foto oder leer, "albums": [Alben, leer = alle]}.
     * Lässt sich ein Foto nicht laden, kommen weitere dran; erst wenn keins geht, steht der Grund in „error“.
     */
    suspend fun photo(context: android.content.Context, ask: String): String {
        val o = runCatching { Json.parseToJsonElement(ask).jsonObject }.getOrNull()
        val wanted = o?.get("id")?.jsonPrimitive?.contentOrNull.orEmpty()
        val chosen = (o?.get("albums") as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val list = puzzleAlbums.value
        val all = (list.filter { it.id in chosen }.ifEmpty { list }).flatMap { it.photos }.distinct()
        if (all.isEmpty()) return buildJsonObject { put("error", "In den Alben sind keine Fotos.") }.toString()
        val order = (listOf(wanted).filter { w -> list.any { w in it.photos } } + (all - lastPhoto).shuffled() + lastPhoto.takeIf { it in all }).filterNotNull().distinct().take(6)
        var why = ""
        for (id in order) {
            val r = runCatching { square(context, id) }
            r.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it; why = reason(it); Log.w("Arcade", "Foto $id: $it") }
            r.getOrNull()?.let { lastPhoto = id; return buildJsonObject { put("id", id); put("data", it) }.toString() }
        }
        return buildJsonObject { put("error", why) }.toString()
    }

    private fun reason(e: Throwable) = when (e) {
        is coil.network.HttpException -> "Der Server antwortet mit Fehler ${e.response.code}."
        is java.io.IOException -> "Der Server ist gerade nicht erreichbar."
        else -> "Die Fotos lassen sich nicht öffnen (${e.javaClass.simpleName})."
    }

    /** Lädt ein Foto als Standbild (auch GIF) und schneidet die Mitte quadratisch aus. */
    private suspend fun square(context: android.content.Context, id: String): String {
        val url = api.mediaUrl(id, false) ?: throw java.io.IOException("nicht angemeldet")
        val req = coil.request.ImageRequest.Builder(context.applicationContext).data(url).size(1000).scale(coil.size.Scale.FILL).allowHardware(false)
            .decoderFactory(coil.decode.BitmapFactoryDecoder.Factory()).build()
        val res = kotlinx.coroutines.withTimeoutOrNull(20_000) { context.imageLoader.execute(req) } ?: throw java.io.IOException("Zeit abgelaufen")
        val pic = when (res) { is coil.request.SuccessResult -> res.drawable; is coil.request.ErrorResult -> throw res.throwable }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val bmp = pic.toBitmap()
            val side = minOf(bmp.width, bmp.height)
            val cut = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val small = if (side > 1000) android.graphics.Bitmap.createScaledBitmap(cut, 1000, 1000, true) else cut
            val out = java.io.ByteArrayOutputStream()
            check(small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)) { "Bild nicht umwandelbar" }
            "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }
    }

    /** JSON für window.fpInit. */
    fun init(game: ArcadeGame): Flow<String> = combine(scores, account.members, account.me, puzzleAlbums) { list, members, me, pics ->
        val mine = list.firstOrNull { it.data.game == game.key && it.data.memberId == me?.member?.id }?.data
        buildJsonObject {
            put("name", me?.member?.name ?: "Du")
            put("color", me?.member?.color ?: "#22c55e")
            put("best", mine?.best ?: 0)
            if (game == ArcadeGame.PUZZLE) putJsonArray("albums") { pics.forEach { a -> addJsonObject { put("id", a.id); put("title", a.title); put("count", a.photos.size) } } }
            putJsonArray("top") {
                list.filter { it.data.game == game.key && it.data.best > 0 }.sortedByDescending { it.data.best }.take(3).forEach { s ->
                    val m = members.firstOrNull { it.id == s.data.memberId } ?: return@forEach
                    addJsonObject { put("name", m.name); put("color", m.color); put("score", s.data.best) }
                }
            }
        }.toString()
    }

    /** Ergebnis eines Spiels speichern (nur der eigene Bestwert-Datensatz). */
    fun score(game: ArcadeGame, score: Long) {
        val me = myId ?: return
        val id = Arcade.idFor(game.key, me)
        val old = scores.value.firstOrNull { it.id == id }?.data
        val next = Arcade.record(old, me, game.key, score, System.currentTimeMillis())
        viewModelScope.launch { sync.save(RecordTypes.ARCADE_SCORE, ArcadeScoreData.serializer(), next, id) }
    }

    // ---------------- Schlangen-Party: Live-Verbindung ----------------
    val snakeState = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    val snakeStatus = MutableStateFlow("verbinde …")
    private val outbox = Channel<String>(Channel.CONFLATED)
    private var snakeJob: Job? = null
    @Volatile private var snakeBest = 0
    @Volatile private var lastDeathLen = -1

    fun startSnake() {
        if (snakeJob?.isActive == true) return
        snakeJob = viewModelScope.launch {
            var backoff = 1_000L
            while (isActive) {
                val s = store.session.value ?: break
                runCatching {
                    val token = api.freshAccessToken()
                    val url = s.serverUrl.replaceFirst("http", "ws") + ApiInfo.BASE_PATH + "/ws/snake?token=" + token
                    api.http.webSocket(url) {
                        snakeStatus.value = ""
                        backoff = 1_000L
                        val sender = launch { for (m in outbox) send(Frame.Text(m)) }
                        try {
                            for (frame in incoming) if (frame is Frame.Text) {
                                val text = frame.readText()
                                snakeState.tryEmit(text)
                                trackSnake(text)
                            }
                        } finally { sender.cancel() }
                    }
                }.onFailure { Log.w("Arcade", "Schlangen-Verbindung: ${it.message}") }
                snakeStatus.value = "getrennt – verbinde neu …"
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(15_000L)
            }
        }
    }

    fun sendSnake(json: String) { if (json.length <= 200) outbox.trySend(json) }

    /** Bestwert merken und nach dem Ausscheiden speichern. */
    private fun trackSnake(text: String) {
        val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        o["best"]?.jsonPrimitive?.intOrNull?.let { snakeBest = maxOf(snakeBest, it) }
        val dead = o["dead"] as? JsonObject
        val len = dead?.get("l")?.jsonPrimitive?.intOrNull
        if (len != null && len != lastDeathLen) { lastDeathLen = len; score(ArcadeGame.SNAKE, len.toLong()) }
        if (dead == null && o["me"] !is JsonNull) lastDeathLen = -1
    }

    fun stopSnake() {
        outbox.trySend("""{"t":"leave"}""")
        viewModelScope.launch {
            delay(300)
            snakeJob?.cancel(); snakeJob = null
        }
    }

    override fun onCleared() { snakeJob?.cancel() }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArcadeScreen(nav: NavHostController, key: String, vm: ArcadeViewModel = hiltViewModel()) {
    val game = ArcadeGame.of(key) ?: ArcadeGame.BLOCKS
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var crashed by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val scope = rememberCoroutineScope()
    val init by remember(game) { vm.init(game) }.collectAsState(initial = null)
    LaunchedEffect(ready, init, web) {
        val i = init ?: return@LaunchedEffect
        if (ready) web?.evaluateJavascript("window.fpInit && window.fpInit($i)", null)
    }
    if (game == ArcadeGame.SNAKE) {
        DisposableEffect(Unit) { vm.startSnake(); onDispose { vm.stopSnake() } }
        LaunchedEffect(ready, web) {
            if (!ready) return@LaunchedEffect
            launch { vm.snakeState.collect { s -> web?.evaluateJavascript("window.snakeState && window.snakeState($s)", null) } }
            vm.snakeStatus.collect { st -> web?.evaluateJavascript("window.snakeStatus && window.snakeStatus(${JsonPrimitive(st)})", null) }
        }
    }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    FullscreenWhileShown()
    Box(Modifier.fillMaxSize().background(Color(0xFF0B1020))) {
        if (crashed) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Das Spiel wurde vom Gerät beendet.", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { nav.popBackStack() }) { Text("Zurück") }
            }
        } else AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.parseColor("#0B1020"))
                    settings.javaScriptEnabled = true
                    // 0.31.0: Zahlenschieber merkt sich das angefangene Spiel
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.w("Arcade", "${m.message()} (${m.lineNumber()})")
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        override fun onPageFinished(view: WebView, url: String?) { ready = true }
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            if (web === view) web = null
                            ready = false; crashed = true
                            (view.parent as? ViewGroup)?.removeView(view)
                            view.destroy()
                            return true
                        }
                    }
                    val main = Handler(Looper.getMainLooper())
                    addJavascriptInterface(object {
                        @JavascriptInterface fun back() { main.post { nav.popBackStack() } }
                        @JavascriptInterface fun haptic() { main.post { Haptics.tap(context) } }
                        @JavascriptInterface fun score(json: String) {
                            val o = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return
                            val g = ArcadeGame.of(o["game"]?.jsonPrimitive?.contentOrNull ?: return) ?: return
                            if (g == ArcadeGame.SNAKE) return // kommt vom Server
                            val s = o["score"]?.jsonPrimitive?.longOrNull ?: return
                            main.post { vm.score(g, s) }
                        }
                        /** Schiebepuzzle: Foto holen (siehe ArcadeViewModel.photo). */
                        @JavascriptInterface fun photo(ask: String) { scope.launch {
                            val json = runCatching { vm.photo(context, ask) }.getOrDefault("null")
                            web?.evaluateJavascript("window.fpPhoto && window.fpPhoto($json)", null)
                        } }
                        @JavascriptInterface fun send(json: String) { vm.sendSnake(json) }
                    }, "Android")
                    loadUrl("file:///android_asset/arcade/${game.key}.html")
                    web = this
                }
            },
        )
    }
}
