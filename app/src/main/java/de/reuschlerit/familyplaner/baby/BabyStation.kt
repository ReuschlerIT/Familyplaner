package de.reuschlerit.familyplaner.baby

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.deviceName
import de.reuschlerit.familyplaner.pairing.localIps
import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

/** 0.32.0: Das Gerät beim Baby. Hört zu, meldet Geräusche und schaltet auf Wunsch der Eltern die Kamera ein. */
@Singleton
class BabyStation @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val session: SessionStore,
) {
    data class Listener(val id: String, val name: String, val route: BabyRoute, val listening: Boolean, val watching: Boolean)
    data class State(
        val state: BabyState = BabyState.OFF,
        val listeners: List<Listener> = emptyList(),
        val level: Int = 0,
        val noise: Boolean = false,
        val micOk: Boolean = true,
        val serverOk: Boolean = false,
        val merged: Boolean = false,
        val paired: Boolean = false,
        val bluetooth: BabyBluetooth = BabyBluetooth.UNSUPPORTED,
        val quiet: Boolean = false,
        val name: String = "",
        /** 0.32.1: ohne Anmeldung eingerichtet */
        val guest: Boolean = false,
        /** Inhalt des QR-Codes ohne Anmeldung (mit den Adressen im WLAN) */
        val link: String? = null,
        val wifi: Boolean = false,
    )

    private class Peer(val link: BabySession) {
        @Volatile var wish: BabyWish? = null
        val detector = NoiseDetector()
        @Volatile var imagePending = 0L
    }

    val store = BabyStore(context)
    private val _state = MutableStateFlow(State(merged = store.merged, paired = store.paired, name = name()))
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val peers = CopyOnWriteArrayList<Peer>()
    private var net: Job? = null
    private var mic: Job? = null
    private var visible = false
    private val lan = BabyLan(context)
    private val radio = BabyRadio(context, baby = true)
    @Volatile private var port = 0
    @Volatile private var cameraError: String? = null
    private val camera = BabyCamera(context, onError = { cameraError = it; sendStatus() }, onFrame = ::frame)

    /** Läuft das Babyfon? Dann klingelt hier nichts, und die App wird nicht aktualisiert. */
    val active: Boolean get() = _state.value.state.let { it == BabyState.RUNNING || it == BabyState.PAUSED }

    fun pairing(): BabyPairing = (store.pairing ?: BabyPairing.create(name()).also { store.pairing = it }).copy(name = name())

    /** 0.33.0: Name des Raums, sonst das Handymodell */
    fun name(): String = store.label ?: deviceName()
    fun rename(n: String) {
        store.label = Babyfon.cleanName(n).ifBlank { null }
        _state.update { it.copy(name = name()) }
        updateLink(); sendStatus()
    }

    /** Dieses Gerät wird das Babygerät. */
    fun choose() {
        pairing(); store.role = BabyRole.BABY
        // Ohne Anmeldung gibt es anfangs nur die direkten Wege
        if (guest) store.merged = true
        _state.update { it.copy(merged = store.merged, guest = guest) }
        refresh()
    }

    /** 0.32.1: Auf dem Einrichtungsbildschirm als Babyfon eingerichtet, ohne Konto. */
    private val guest: Boolean get() = session.session.value == null

    private fun updateLink() {
        val g = guest
        val ips = if (g) localIps() else emptyList()
        _state.update { it.copy(guest = g, wifi = ips.isNotEmpty(), link = if (g) pairing().copy(direct = true, ips = ips, port = port).toUri() else null) }
    }

    /** Kopplung lösen: neuer Schlüssel, alle Elterngeräte müssen neu scannen. */
    fun forget() {
        stop()
        store.forget()
        restartNet()
        _state.value = State(name = name())
    }

    fun visible(on: Boolean) { visible = on; refresh() }

    /** Verbindung nur halten, wenn die Oberfläche offen ist oder das Babyfon läuft. */
    @Synchronized private fun refresh() {
        val want = store.role == BabyRole.BABY && (visible || active)
        if (want && _state.value.state == BabyState.OFF) _state.update { it.copy(state = BabyState.READY) }
        if (!want && _state.value.state == BabyState.READY) _state.update { it.copy(state = BabyState.OFF) }
        _state.update { it.copy(bluetooth = radio.state()) }
        if (want && net?.isActive != true) { net = scope.launch { network() } }
        else if (!want && net?.isActive == true) {
            sendStatus()
            val n = net; net = null
            scope.launch { delay(600); n?.cancel(); peers.forEach { it.link.close() } }
        }
        sendStatus()
    }

    @Synchronized private fun restartNet() { net?.cancel(); net = null; refresh() }

    /** Bluetooth oder eine Freigabe wurde gerade eingeschaltet. */
    fun bluetoothChanged() { if (store.merged && _state.value.bluetooth != radio.state()) restartNet() else refresh() }
    fun missingBluetooth() = radio.missing()

    // ---------------- Schieberegler ----------------

    fun start() {
        if (store.role != BabyRole.BABY) return
        _state.update { it.copy(state = BabyState.RUNNING) }
        BabyService.start(context)
        _state.update { it.copy(quiet = BabyQuiet.enter(context)) }
        refresh()
        startMic()
    }

    fun pause() {
        if (_state.value.state != BabyState.RUNNING) return
        mic?.cancel(); mic = null
        camera.stop()
        peers.forEach { it.detector.reset() }
        _state.update { it.copy(state = BabyState.PAUSED, level = 0, noise = false) }
        BabyService.start(context)
        sendStatus()
    }

    fun stop() {
        if (!active) return
        mic?.cancel(); mic = null
        camera.stop()
        peers.forEach { it.detector.reset() }
        _state.update { it.copy(state = if (visible) BabyState.READY else BabyState.OFF, level = 0, noise = false, quiet = false) }
        // Eltern erfahren „beendet“, auch wenn die Oberfläche offen bleibt
        BabyQuiet.exit(context)
        BabyService.stop(context)
        refresh()
    }

    // ---------------- Verbindungen ----------------

    private suspend fun network() = coroutineScope {
        val p = pairing()
        launch { while (true) { updateLink(); sendStatus(); delay(2_000) } }
        launch { server(p) }
        launch {
            while (!store.merged) delay(500)
            try {
                lan.start()
                port = lan.listen()
                launch { lan.answerQuestions(p, port) }
                launch { while (true) { val pipe = lan.accept() ?: break; launch { serve(p, pipe, BabyRoute.LAN) } } }
                launch {
                    while (true) {
                        // serve() blockiert; endet, wenn Bluetooth ausgeschaltet wird
                        radio.serve(p) { pipe -> launch { serve(p, pipe, BabyRoute.BLUETOOTH) } }
                        delay(3_000)
                        _state.update { it.copy(bluetooth = radio.state()) }
                    }
                }
                awaitCancellation()
            } finally { lan.stop(); radio.stop(); port = 0 }
        }
    }

    private suspend fun server(p: BabyPairing) {
        while (true) {
            val base = session.session.value?.serverUrl ?: store.server?.takeIf { store.ticket != null }
            var refused = false
            if (base != null) runCatching {
                val access = if (guest) "&ticket=" + store.ticket else "&token=" + api.freshAccessToken()
                api.http.webSocket(base.replaceFirst("http", "ws") + ApiInfo.BASE_PATH + "/ws/babyfon?as=baby&room=${p.room}" + access) {
                    val boxes = ConcurrentHashMap<Int, MailboxPipe>()
                    _state.update { it.copy(serverOk = true) }
                    try {
                        for (f in incoming) when (f) {
                            is Frame.Text -> {
                                val (what, n) = f.readText().split(' ').let { it[0] to it.getOrNull(1)?.toIntOrNull() }
                                if (n == null) continue
                                boxes.remove(n)?.close()
                                if (what == "join") {
                                    val box = MailboxPipe { b -> send(Frame.Binary(true, ByteBuffer.allocate(4 + b.size).putInt(n).put(b).array())) }
                                    boxes[n] = box
                                    launch {
                                        val link = serve(p, box, BabyRoute.SERVER)
                                        // Funkstille: Leitung ist wahrscheinlich tot, ohne es gemeldet zu haben
                                        if (link.silent && boxes.values.none { it !== box }) this@webSocket.cancel()
                                    }
                                }
                            }
                            is Frame.Binary -> { val b = f.readBytes(); if (b.size > 4) boxes[ByteBuffer.wrap(b).int]?.inbox?.trySend(b.copyOfRange(4, b.size)) }
                            else -> Unit
                        }
                    } finally { boxes.values.forEach { it.close() } }
                    refused = withTimeoutOrNull(1_000) { closeReason.await() }?.code == CloseReason.Codes.VIOLATED_POLICY.code
                }
            }.onFailure { currentCoroutineContext().ensureActive() }
            _state.update { it.copy(serverOk = false) }
            // Abgewiesen: Erst ein neuer Zugang vom Elterngerät hilft, nicht ständig anklopfen
            delay(if (refused) 30_000 else 3_000)
        }
    }

    private suspend fun serve(p: BabyPairing, pipe: BabyPipe, route: BabyRoute): BabySession {
        val link = BabySession(pipe, p.key, baby = true, route)
        val peer = Peer(link)
        try {
            link.run(Babyfon.T_STATUS to status(peer), onReady = { peers += peer }) { type, data ->
                when (type) {
                    Babyfon.T_WISH -> wish(peer, FamilyJson.decodeFromString(BabyWish.serializer(), String(data)))
                    Babyfon.T_IMAGE_OK -> peer.imagePending = 0
                    Babyfon.T_NAME -> rename(String(data))
                }
            }
        } finally {
            if (peers.remove(peer)) { publish(); updateCamera() }
        }
        return link
    }

    private fun wish(peer: Peer, w: BabyWish) {
        val first = peer.wish == null
        val changed = peer.wish != w
        peer.wish = w
        peer.detector.sensitivity = w.sensitivity
        if (!store.paired) { store.paired = true; _state.update { it.copy(paired = true) } }
        if (w.merge && !store.merged) { store.merged = true; _state.update { it.copy(merged = true) } }
        if (guest && w.server?.startsWith("http") == true && w.ticket != null && (w.ticket != store.ticket || w.server != store.server)) { store.server = w.server; store.ticket = w.ticket }
        if (changed) { publish(); updateCamera() }
        if (first || changed) peer.link.send(Babyfon.T_STATUS, status(peer))
    }

    /** Je Elterngerät nur der beste Weg: sonst käme alles doppelt an. */
    private fun best(): List<Peer> = peers.filter { it.wish != null }.groupBy { it.wish!!.id }.values.map { l -> l.minWith(compareBy({ !it.link.fresh }, { it.link.route.ordinal }, { -it.link.since })) }

    private fun publish() = _state.update { s ->
        s.copy(listeners = best().map { p -> p.wish!!.let { Listener(it.id, it.name, p.link.route, it.listening, it.camera) } }.sortedBy { it.name })
    }

    private fun battery(): Pair<Int?, Boolean> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null to false
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val max = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        return (if (level < 0 || max <= 0) null else level * 100 / max) to (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
    }

    /** Ein Elterngerät hängt oft über mehrere Wege dran: überall dasselbe melden, sonst flackert „Geräusch“. */
    private fun noisy(p: Peer) = p.detector.active || p.wish?.id?.let { id -> peers.any { it.wish?.id == id && it.detector.active } } == true

    private fun status(p: Peer): ByteArray {
        val s = _state.value
        val (percent, charging) = battery()
        return FamilyJson.encodeToString(BabyStatus.serializer(), BabyStatus(s.state, name(), noisy(p), percent, charging, s.micOk, camera.running, cameraError,
            store.merged, if (store.merged) localIps() else emptyList(), port, radio.state(), guest)).toByteArray()
    }

    private fun sendStatus() = peers.forEach { it.link.send(Babyfon.T_STATUS, status(it)) }

    // ---------------- Mikrofon ----------------

    @SuppressLint("MissingPermission")
    private fun startMic() {
        if (mic?.isActive == true) return
        mic = scope.launch {
            while (isActive) {
                val min = AudioRecord.getMinBufferSize(Babyfon.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val rec = if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) null
                    else runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, Babyfon.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, Babyfon.BLOCK * 8)) }.getOrNull()
                try {
                    if (rec?.state == AudioRecord.STATE_INITIALIZED) { rec.startRecording(); listen(rec) }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                } finally { runCatching { rec?.stop() }; runCatching { rec?.release() } }
                microphone(false)
                delay(3_000)
            }
        }
    }

    private fun microphone(ok: Boolean) { if (_state.value.micOk != ok) { _state.update { it.copy(micOk = ok) }; sendStatus() } }

    private suspend fun listen(rec: AudioRecord) {
        val pcm = ShortArray(Babyfon.BLOCK)
        val encoder = Adpcm.Encoder()
        var peak = 0
        var blocks = 0
        var lastSound = System.currentTimeMillis()
        while (currentCoroutineContext().isActive) {
            var n = 0
            while (n < pcm.size) { val r = rec.read(pcm, n, pcm.size - n); if (r <= 0) return; n += r }
            val now = System.currentTimeMillis()
            // Belegt eine andere App das Mikrofon, liefert Android nur Nullen
            if (pcm.any { it.toInt() != 0 }) { lastSound = now; microphone(true) } else if (now - lastSound > 10_000) microphone(false)
            val level = soundLevel(pcm)
            peak = maxOf(peak, level)
            val packed by lazy(LazyThreadSafetyMode.NONE) { encoder.encode(pcm) }
            var noise = false
            for (p in best()) {
                val w = p.wish ?: continue
                if (!w.listening) { p.detector.reset(); continue }
                val before = p.detector.active
                val loud = p.detector.feed(level, now)
                noise = noise || loud
                if (loud != before) p.link.send(Babyfon.T_STATUS, status(p))
                if (loud || w.always) p.link.send(Babyfon.T_AUDIO, packed)
            }
            if (++blocks % 10 == 0) {
                for (p in best()) if (p.wish?.listening == true) p.link.send(Babyfon.T_LEVEL, byteArrayOf(peak.toByte(), if (noisy(p)) 1 else 0))
                _state.update { it.copy(level = peak, noise = noise) }
                peak = 0
            }
        }
    }

    // ---------------- Kamera ----------------

    @Synchronized private fun updateCamera() {
        val w = best().mapNotNull { it.wish }.filter { it.camera && it.listening }
        if (w.isEmpty() || _state.value.state != BabyState.RUNNING) { camera.stop(); cameraError = null; return }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (cameraError == null) { cameraError = "Am Babygerät ist die Kamera nicht erlaubt."; sendStatus() }
            return
        }
        cameraError = null
        camera.start(w.last().front, w.any { it.light }) { due().isNotEmpty() }
    }

    /** Wer das vorige Bild noch nicht hat, bekommt kein neues: So passt sich die Bildrate jeder Verbindung an. */
    private fun due(): List<Peer> { val now = System.currentTimeMillis(); return best().filter { it.wish?.camera == true && it.wish?.listening == true && now - it.imagePending > 4_000 } }

    private fun frame(f: BabyCamera.Frame) {
        val to = due()
        val big by lazy(LazyThreadSafetyMode.NONE) { f.jpeg(false) }
        val small by lazy(LazyThreadSafetyMode.NONE) { f.jpeg(true) }
        for (p in to) {
            p.imagePending = System.currentTimeMillis()
            p.link.sendImage(if (p.link.route == BabyRoute.BLUETOOTH) small else big)
        }
    }
}
