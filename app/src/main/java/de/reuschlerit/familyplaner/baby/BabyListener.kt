package de.reuschlerit.familyplaner.baby

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.ApiError
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.deviceName
import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 0.32.0: Das Gerät bei den Eltern. Spielt den Ton ab, zeigt das Bild und schlägt Alarm, wenn die Verbindung abreißt.
 * 0.33.0: Eines je Babygerät (Raum), verwaltet von [BabyRooms].
 */
class BabyListener(
    private val context: Context,
    private val api: ApiClient,
    private val session: SessionStore,
    /** Nummer des Raums; trennt Ablage und Benachrichtigungen */
    val id: Int,
    private val onNoise: () -> Unit,
    /** Dienst starten, auffrischen oder beenden, je nachdem ob noch ein Raum läuft */
    private val service: () -> Unit,
) {
    enum class Run { OFF, RUNNING, PAUSED }
    data class Noise(val from: Long, val to: Long?)

    data class State(
        val run: Run = Run.OFF,
        val babyName: String = "",
        /** Bester Weg, der gerade steht; null = nicht verbunden */
        val route: BabyRoute? = null,
        val status: BabyStatus? = null,
        val level: Int = 0,
        val levels: List<Int> = emptyList(),
        val noise: Boolean = false,
        val history: List<Noise> = emptyList(),
        val lost: Boolean = false,
        val error: String? = null,
        val watching: Boolean = false,
        val light: Boolean = false,
        // Einstellungen
        val sensitivity: Int = 3,
        val autoCamera: Boolean = true,
        val always: Boolean = false,
        val front: Boolean = false,
        // Verschmelzung
        val merged: Boolean = false,
        val testing: Boolean = false,
        val wifiTested: Boolean = false,
        val bluetoothTested: Boolean = false,
        val bluetooth: BabyBluetooth = BabyBluetooth.UNSUPPORTED,
        /** 0.32.1: Babygerät ohne Anmeldung, das noch nie gefunden wurde */
        val firstContact: Boolean = false,
    )

    val store = BabyStore(context, "babyfon_room_$id")
    private val _state = MutableStateFlow(fromStore())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _picture = MutableStateFlow<Bitmap?>(null)
    val picture: StateFlow<Bitmap?> = _picture.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val links = CopyOnWriteArrayList<BabySession>()
    private var net: Job? = null
    private var visible = false
    private val lan = BabyLan(context)
    private val radio = BabyRadio(context, baby = false)
    private val player = BabyPlayer(scope)
    @Volatile private var lastLink = 0L
    @Volatile private var testUntil = 0L
    /** Babyfon lief zuletzt: nur dann ist eine abgerissene Verbindung ein Alarm. */
    @Volatile private var expected = false
    private var batteryWarned = false
    private var micWarned = false
    /** Von Hand ein- oder ausgeschaltet; null = die Automatik entscheidet. */
    @Volatile private var manual: Boolean? = null
    @Volatile private var noiseEnded = 0L

    /** 0.32.1: Server-Zugang für ein Babygerät ohne Anmeldung, wird täglich erneuert */
    @Volatile private var ticket: String? = null
    @Volatile private var ticketAt = 0L

    val active: Boolean get() = _state.value.run != Run.OFF

    private fun fromStore() = State(babyName = store.label ?: store.pairing?.name.orEmpty(), sensitivity = store.sensitivity, autoCamera = store.autoCamera, always = store.always, front = store.frontCamera,
        merged = store.merged, wifiTested = store.wifiTested, bluetoothTested = store.bluetoothTested,
        firstContact = store.pairing?.direct == true && !store.paired)

    /** QR-Code des Babygeräts gescannt. */
    fun pair(p: BabyPairing) {
        stop()
        store.forget()
        store.pairing = p
        if (p.direct) { store.merged = true; store.ips = p.ips; store.port = p.port }
        ticket = null; ticketAt = 0
        _state.value = fromStore()
        restartNet()
    }

    fun forget() {
        stop(); store.forget(); restartNet()
        _picture.value = null
        _state.value = fromStore()
    }

    fun visible(on: Boolean) { visible = on; if (!on) { manual = null; _state.update { it.copy(light = false) } }; refresh() }

    @Synchronized private fun refresh() {
        val want = store.pairing != null && (visible || active)
        _state.update { it.copy(bluetooth = radio.state()) }
        if (want && net?.isActive != true) net = scope.launch { network() }
        else if (!want) { net?.cancel(); net = null }
        updateCamera()
    }

    @Synchronized private fun restartNet() { net?.cancel(); net = null; refresh() }

    fun bluetoothChanged() { val b = radio.state(); if (_state.value.bluetooth != b) { _state.update { it.copy(bluetooth = b) }; if (store.merged && b == BabyBluetooth.ON) test() } }
    fun missingBluetooth() = radio.missing()

    // ---------------- Schieberegler ----------------

    fun start() {
        if (store.pairing == null) return
        if (_state.value.run != Run.RUNNING) { lastLink = System.currentTimeMillis(); expected = _state.value.status?.state == BabyState.RUNNING }
        _state.update { it.copy(run = Run.RUNNING) }
        store.listening = true
        batteryWarned = false; micWarned = false
        service()
        refresh(); sendWish()
    }

    fun pause() {
        if (_state.value.run != Run.RUNNING) return
        _state.update { it.copy(run = Run.PAUSED, noise = false, level = 0, lost = false) }
        endNoise()
        BabyNotifier.clear(context, id)
        service()
        updateCamera(); sendWish()
    }

    fun stop() {
        if (!active) return
        _state.update { it.copy(run = Run.OFF, noise = false, level = 0, lost = false, levels = emptyList()) }
        endNoise()
        store.listening = false
        expected = false
        manual = null
        updateCamera(); sendWish()
        BabyNotifier.clear(context, id)
        service()
        // Den letzten Wunsch („höre nicht mehr zu“) noch abschicken
        scope.launch { delay(500); refresh() }
    }

    // ---------------- Bedienung ----------------

    fun camera(on: Boolean) { manual = on; if (!on) _state.update { it.copy(light = false) }; updateCamera() }
    fun light() { _state.update { it.copy(light = !it.light) }; sendWish() }
    fun front() { store.frontCamera = !store.frontCamera; _state.update { it.copy(front = store.frontCamera, light = false) }; sendWish() }
    fun sensitivity(v: Int) { store.sensitivity = v; _state.update { it.copy(sensitivity = v) }; sendWish() }
    fun always(v: Boolean) { store.always = v; _state.update { it.copy(always = v) }; sendWish() }
    fun autoCamera(v: Boolean) { store.autoCamera = v; _state.update { it.copy(autoCamera = v) }; updateCamera() }

    /** Verschmelzen: Babygerät bekommt den Auftrag, danach werden beide direkten Wege ausprobiert. */
    /** 0.33.0: Raum benennen; das Babygerät übernimmt den Namen, sobald es verbunden ist. */
    fun rename(n: String) {
        val name = Babyfon.cleanName(n).ifBlank { return }
        store.label = name
        _state.update { it.copy(babyName = name) }
        sendWish()
    }

    fun merge() { store.merged = true; _state.update { it.copy(merged = true) }; sendWish(); test() }

    fun test() {
        testUntil = System.currentTimeMillis() + 45_000
        _state.update { it.copy(testing = true, wifiTested = false, bluetoothTested = false) }
    }

    /** Kamera an, wenn jemand hinsieht und es gewünscht ist: von Hand oder automatisch bei einem Geräusch. */
    private fun updateCamera() {
        val s = _state.value
        val auto = s.autoCamera && (s.noise || System.currentTimeMillis() - noiseEnded < 20_000)
        val on = visible && s.run == Run.RUNNING && (manual ?: auto)
        if (on == s.watching) return
        _state.update { it.copy(watching = on) }
        if (!on) _picture.value = null
        sendWish()
    }

    private fun wish(): ByteArray {
        val s = _state.value
        return FamilyJson.encodeToString(BabyWish.serializer(), BabyWish(store.id, deviceName(), s.run == Run.RUNNING, s.always, s.sensitivity, s.watching, s.front, s.light, store.merged,
            session.session.value?.serverUrl?.takeIf { ticket != null }, ticket)).toByteArray()
    }

    private fun sendWish() {
        val w = wish(); val name = store.label?.toByteArray()
        links.forEach { l -> l.send(Babyfon.T_WISH, w); name?.let { l.send(Babyfon.T_NAME, it) } }
    }

    // ---------------- Verbindungen ----------------

    private suspend fun network() = coroutineScope {
        val p = store.pairing ?: return@coroutineScope
        lastLink = System.currentTimeMillis()
        try {
            launch { server(p) }
            launch {
                while (!store.merged) delay(500)
                lan.start()
                delay(500)
                while (true) {
                    if (links.none { it.route == BabyRoute.LAN }) lan.connect(p, store.ips, store.port)?.let { run(p, it, BabyRoute.LAN) }
                    delay(4_000)
                }
            }
            launch {
                while (true) {
                    delay(1_000)
                    val now = System.currentTimeMillis()
                    if (!store.merged || links.any { it.route == BabyRoute.BLUETOOTH }) continue
                    val needed = links.isEmpty() && now - lastLink > 6_000
                    val testing = now < testUntil && !store.bluetoothTested
                    if ((needed || testing) && radio.state() == BabyBluetooth.ON) {
                        radio.connect(p)?.let { run(p, it, BabyRoute.BLUETOOTH) }
                        delay(2_000)
                    }
                }
            }
            launch {
                while (true) {
                    if (_state.value.status?.guest == true && links.isNotEmpty() && System.currentTimeMillis() - ticketAt > 24 * 3600_000L) {
                        val e = runCatching { ticket = api.babyTicket(p.room); ticketAt = System.currentTimeMillis(); sendWish() }.exceptionOrNull()
                        if (e != null) {
                            ensureActive()
                            if ((e as? ApiError)?.status == 404) _state.update { it.copy(error = "Bitte den Server auf 0.32.1 aktualisieren. Bis dahin geht das Babyfon nur direkt über WLAN und Bluetooth.") }
                            delay(30_000)
                        }
                    }
                    delay(2_000)
                }
            }
            launch {
                var beat = 0
                while (true) { if (beat++ % 3 == 0) sendWish(); check(); delay(1_000) }
            }
            awaitCancellation()
        } finally { lan.stop(); links.forEach { it.close() } }
    }

    private suspend fun server(p: BabyPairing) {
        while (true) {
            val s = session.session.value
            if (s != null) runCatching {
                val url = s.serverUrl.replaceFirst("http", "ws") + ApiInfo.BASE_PATH + "/ws/babyfon?as=parent&room=${p.room}&token=" + api.freshAccessToken()
                api.http.webSocket(url) {
                    var box: MailboxPipe? = null
                    try {
                        for (f in incoming) when (f) {
                            is Frame.Text -> {
                                box?.close(); box = null
                                if (f.readText() == "on") {
                                    val b = MailboxPipe { send(Frame.Binary(true, it)) }
                                    box = b
                                    launch { val link = run(p, b, BabyRoute.SERVER); if (link.silent || link.wrongKey) this@webSocket.cancel() }
                                }
                            }
                            is Frame.Binary -> box?.inbox?.trySend(f.readBytes())
                            else -> Unit
                        }
                    } finally { box?.close() }
                }
            }.onFailure { e ->
                currentCoroutineContext().ensureActive()
                if (e.message?.contains("404") == true) _state.update { it.copy(error = "Der Server kennt das Babyfon noch nicht. Bitte den Server auf 0.32.0 aktualisieren.") }
            }
            delay(3_000)
        }
    }

    private suspend fun run(p: BabyPairing, pipe: BabyPipe, route: BabyRoute): BabySession {
        val link = BabySession(pipe, p.key, baby = false, route)
        try {
            link.run(Babyfon.T_WISH to wish(), onReady = {
                links += link
                if (route == BabyRoute.LAN) { store.wifiTested = true; _state.update { it.copy(wifiTested = true) } }
                if (route == BabyRoute.BLUETOOTH) { store.bluetoothTested = true; _state.update { it.copy(bluetoothTested = true) } }
                store.paired = true
                connected()
            }) { type, data ->
                when (type) {
                    Babyfon.T_STATUS -> status(FamilyJson.decodeFromString(BabyStatus.serializer(), String(data)))
                    Babyfon.T_AUDIO -> if (_state.value.run == Run.RUNNING) player.play(data)
                    Babyfon.T_LEVEL -> if (data.size == 2) level(data[0].toInt(), data[1].toInt() == 1)
                    Babyfon.T_IMAGE -> {
                        // Erst nach dem Anzeigen bestätigen: danach kommt das nächste Bild
                        if (_state.value.watching) decode(data)?.let { _picture.value = it }
                        link.send(Babyfon.T_IMAGE_OK, ByteArray(0))
                    }
                }
            }
        } finally {
            if (links.remove(link)) connected()
        }
        if (link.wrongKey) _state.update { it.copy(error = "Die Kopplung passt nicht mehr. Bitte den QR-Code am Babygerät neu scannen.") }
        return link
    }

    private fun connected() {
        lastLink = System.currentTimeMillis()
        val best = links.minByOrNull { it.route.ordinal }?.route
        _state.update { it.copy(route = best, error = if (best != null) null else it.error, firstContact = it.firstContact && !store.paired) }
        if (best != null && _state.value.lost) { _state.update { it.copy(lost = false) }; BabyNotifier.cancelAlarm(context, id) }
        if (active) service()
    }

    private fun decode(b: ByteArray): Bitmap? = runCatching {
        val raw = BitmapFactory.decodeByteArray(b, 1, b.size - 1) ?: return null
        val turns = b[0].toInt() and 3
        if (turns == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turns * 90f) }, true)
    }.getOrNull()

    // ---------------- Meldungen ----------------

    private fun status(s: BabyStatus) {
        val before = _state.value.status
        // Eigener Name gilt, bis das Babygerät ihn übernommen hat (ältere Babygeräte kennen Namen noch nicht)
        if (store.label == s.name) store.label = null
        val name = store.label ?: s.name.ifBlank { _state.value.babyName }
        store.pairing?.let { if (it.name != name && name.isNotBlank()) store.pairing = it.copy(name = name) }
        _state.update { it.copy(status = s, babyName = name) }
        if (store.merged && s.ips.isNotEmpty()) {
            val ips = (s.ips + store.ips).distinct().take(6)
            if (ips != store.ips) store.ips = ips
            if (s.port > 0 && s.port != store.port) store.port = s.port
        }
        val run = _state.value.run
        if (run == Run.RUNNING) {
            if (s.state == BabyState.RUNNING) expected = true
            else {
                noise(false)
                if (expected && s.state != BabyState.PAUSED) BabyNotifier.info(context, id, "${_state.value.babyName}: Babyfon beendet", "Am Babygerät wurde das Babyfon ausgeschaltet.")
                else if (expected) BabyNotifier.info(context, id, "${_state.value.babyName}: Babyfon pausiert", "Am Babygerät wurde auf Pause gestellt.")
                expected = false
            }
            if (s.state == BabyState.RUNNING) noise(s.noise)
            val low = (s.battery ?: 100) <= Babyfon.LOW_BATTERY && !s.charging
            if (low && !batteryWarned) { batteryWarned = true; BabyNotifier.alarm(context, id, "🪫 ${_state.value.babyName}: Akku fast leer", "Noch ${s.battery} %. Bitte ans Ladegerät anschließen.") }
            if (s.charging) batteryWarned = false
            if (!s.micOk && s.state == BabyState.RUNNING && !micWarned) { micWarned = true; BabyNotifier.alarm(context, id, "🎙️ ${_state.value.babyName}: kein Ton", "Das Mikrofon liefert nichts. Vielleicht benutzt es eine andere App.") }
            if (s.micOk) micWarned = false
        }
        if (before?.state != s.state && active) service()
    }

    private fun level(level: Int, loud: Boolean) {
        if (_state.value.run != Run.RUNNING) return
        _state.update { it.copy(level = level, levels = (it.levels + level).takeLast(90)) }
        noise(loud)
    }

    @Synchronized private fun noise(on: Boolean) {
        val s = _state.value
        if (s.noise == on) return
        if (on) {
            _state.update { it.copy(noise = true, history = (listOf(Noise(System.currentTimeMillis(), null)) + it.history).take(30)) }
            // „Aus“ von Hand gilt nur bis zum nächsten Geräusch
            if (manual == false) manual = null
            updateCamera()
            // Kurze Aussetzer (Wechsel des Wegs) zählen nicht als neues Geräusch
            if (System.currentTimeMillis() - noiseEnded > 1_500) onNoise()
            if (!visible) BabyNotifier.noise(context, id, s.babyName, openCamera = s.autoCamera)
        } else { _state.update { it.copy(noise = false) }; endNoise(); updateCamera() }
    }

    private fun endNoise() {
        noiseEnded = if (_state.value.run == Run.RUNNING) System.currentTimeMillis() else 0
        _state.update { s -> s.copy(history = s.history.mapIndexed { i, n -> if (i == 0 && n.to == null) n.copy(to = System.currentTimeMillis()) else n }) }
    }

    /** Jede Sekunde: Verbindung noch da? Kamera nach dem Geräusch wieder aus? Test vorbei? */
    private fun check() {
        val now = System.currentTimeMillis()
        val s = _state.value
        if (links.isNotEmpty()) lastLink = now
        else if (s.run == Run.RUNNING && now - lastLink > Babyfon.SILENCE_MS) noise(false)
        if (s.run == Run.RUNNING && expected && !s.lost && now - lastLink > Babyfon.LOST_MS) {
            _state.update { it.copy(lost = true, level = 0) }
            BabyNotifier.alarm(context, id, "⚠️ ${s.babyName} nicht erreichbar", "Seit ${(now - lastLink) / 1000} Sekunden keine Verbindung. Bitte nach dem Baby sehen.")
        }
        if (s.testing && (now > testUntil || store.wifiTested && store.bluetoothTested)) _state.update { it.copy(testing = false) }
        // Bluetooth wieder schließen, sobald ein besserer Weg seit 20 Sekunden steht
        if (!_state.value.testing && links.any { it.route != BabyRoute.BLUETOOTH && now - it.since > 20_000 }) links.filter { it.route == BabyRoute.BLUETOOTH }.forEach { it.close() }
        updateCamera()
    }
}

/** Spielt die Tonblöcke ab. Staut sich etwas (Funkloch), wird aufgeholt statt verzögert weiterzuspielen. */
class BabyPlayer(private val scope: CoroutineScope) {
    private val queue = Channel<ByteArray>(40, BufferOverflow.DROP_OLDEST)
    private var job: Job? = null

    @Synchronized fun play(block: ByteArray) {
        queue.trySend(block)
        if (job?.isActive != true) job = scope.launch { loop() }
    }

    private suspend fun loop() {
        val size = maxOf(AudioTrack.getMinBufferSize(Babyfon.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), Babyfon.BLOCK * 2 * 6)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Babyfon.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(size).setTransferMode(AudioTrack.MODE_STREAM).build()
        }.getOrNull() ?: return
        try {
            // 120 ms Vorlauf gegen Aussetzer
            track.write(ShortArray(Babyfon.BLOCK * 3), 0, Babyfon.BLOCK * 3)
            track.play()
            while (true) {
                val b = withTimeoutOrNull(2_000) { queue.receive() } ?: break
                val pcm = Adpcm.decode(b)
                track.write(pcm, 0, pcm.size)
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
        } finally { runCatching { track.stop() }; runCatching { track.release() } }
    }
}
