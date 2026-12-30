package de.reuschlerit.familyplaner.call

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.ToneGenerator
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.db.AppDatabase
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * App-Anrufe (nur Sprache) über WLAN oder mobile Daten – ohne Telefonnummer.
 * Verbindungsaufbau über den eigenen Server (Angebot/Antwort per REST, Warten per Long-Polling),
 * Sprache per WebRTC (Ende-zu-Ende verschlüsselt mit DTLS-SRTP), bei Bedarf über den TURN-Dienst des Servers.
 */
@Singleton
class CallManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val db: AppDatabase,
) {
    enum class Phase { IDLE, OUTGOING, INCOMING, CONNECTING, ACTIVE, ENDED }

    data class State(
        val phase: Phase = Phase.IDLE,
        val callId: String? = null,
        val peer: MemberDto? = null,
        val since: Long = 0,
        val muted: Boolean = false,
        /** Wohin der Ton gerade geht und was zur Auswahl steht (Headset nur, wenn verbunden). */
        val route: CallRoute = CallRoute.PHONE,
        val routes: List<CallRoute> = emptyList(),
        val message: String? = null,
        /** Name des Anrufers, falls er (noch) nicht in der Mitgliederliste ist. */
        val peerName: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Alles, was die WebRTC-Verbindung anfasst, läuft nacheinander auf diesem einen Thread.
     * Vorher lief es parallel auf mehreren Threads, und die Verbindung wurde teils direkt aus einer
     * WebRTC-Rückmeldung heraus geschlossen – das ließ die App beim Auflegen oder Scheitern abstürzen.
     */
    private val rtcThreadName = "fp-call"
    private val rtc = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, rtcThreadName) }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + rtc)
    private val onRtc: Boolean get() = Thread.currentThread().name == rtcThreadName
    /** Zählt Verbindungen hoch; Rückmeldungen einer alten (geschlossenen) Verbindung werden ignoriert. */
    @Volatile private var generation = 0
    private var job: Job? = null
    private var watchJob: Job? = null
    private var pc: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var ringback: ToneGenerator? = null
    private var gathering: CompletableDeferred<Unit>? = null
    @Volatile private var relayFound = false
    @Volatile private var expectRelay = false
    private val TAG = "FpCall"
    private var disconnectJob: Job? = null

    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        val adm = org.webrtc.audio.JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory()
    }

    val busy: Boolean get() = _state.value.phase.let { it != Phase.IDLE && it != Phase.ENDED }

    private suspend fun member(id: String?): MemberDto? = id?.let {
        db.members().all().firstOrNull { m -> m.id == it }?.let { m ->
            MemberDto(m.id, m.name, Role.valueOf(m.role), m.color, m.avatarMediaId, m.birthday, MemberStatus.ACTIVE, m.kidMode, m.phone)
        }
    }

    // ---------------- Ausgehend ----------------

    fun startCall(memberId: String) {
        if (busy) return
        _state.value = State(Phase.OUTGOING)
        job = scope.launch {
            try {
                _state.value = _state.value.copy(peer = member(memberId))
                val start = api.startCall(memberId)
                _state.value = _state.value.copy(callId = start.callId)
                CallOngoingService.start(context)
                setupAudio()
                val peer = createPeer(start.iceServers)
                val offer = peer.createSdp(offer = true)
                peer.setSdp(local = true, offer)
                val sdp = awaitGathering(peer)
                api.callSignal(start.callId, CallSignal("offer", sdp))
                startRingback()
                poll(start.callId, outgoing = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { _state.value.callId?.let { api.callSignal(it, CallSignal("hangup")) } }
                end(errorText(e))
            }
        }
    }

    // ---------------- Eingehend ----------------

    /** Neue CALL-Benachrichtigung: klingeln lassen und beobachten, ob der Anrufer wieder auflegt. */
    fun incoming(callId: String, fromId: String?, fromName: String?, avatar: Bitmap?) {
        if (_state.value.callId == callId) return
        // 0.32.0: Gerät steht als Babyfon im Kinderzimmer – nicht klingeln, auch nicht ablehnen (andere Handys klingeln weiter)
        if (de.reuschlerit.familyplaner.baby.BabyService.quietDevice) return
        if (busy) {
            scope.launch { runCatching { api.callSignal(callId, CallSignal("decline")) } }
            return
        }
        _state.value = State(Phase.INCOMING, callId, peerName = fromName)
        CallRinger.start(context)
        CallNotifier.showIncoming(context, callId, fromName ?: "Familie", avatar)
        watchJob?.cancel()
        watchJob = scope.launch {
            _state.value = _state.value.copy(peer = member(fromId))
            var after = 0
            while (isActive && _state.value.phase == Phase.INCOMING && _state.value.callId == callId) {
                val ev = runCatching { api.callEvents(callId, after) }.getOrNull()
                if (ev == null) { delay(2000); continue }
                ev.events.lastOrNull()?.let { after = it.seq }
                if (ev.state == "ENDED") { if (_state.value.phase == Phase.INCOMING) end(reasonText(ev.reason, outgoing = false)); break }
            }
        }
    }

    fun accept(callId: String) {
        if (_state.value.callId == callId && _state.value.phase in setOf(Phase.CONNECTING, Phase.ACTIVE)) return
        watchJob?.cancel()
        CallRinger.stop()
        CallNotifier.cancelIncoming(context)
        _state.value = _state.value.copy(phase = Phase.CONNECTING, callId = callId)
        job?.cancel()
        job = scope.launch {
            try {
                val info = api.callInfo(callId)
                if (_state.value.peer == null) _state.value = _state.value.copy(peer = member(info.fromId))
                if (info.state != "RINGING" || info.offer == null) { end(reasonText(info.reason ?: "cancelled", outgoing = false)); return@launch }
                CallOngoingService.start(context)
                setupAudio()
                val peer = createPeer(info.iceServers)
                peer.setSdp(local = false, SessionDescription(SessionDescription.Type.OFFER, info.offer))
                val answer = peer.createSdp(offer = false)
                peer.setSdp(local = true, answer)
                val sdp = awaitGathering(peer)
                api.callSignal(callId, CallSignal("answer", sdp))
                poll(callId, outgoing = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { api.callSignal(callId, CallSignal("hangup")) }
                end(errorText(e))
            }
        }
    }

    fun decline(callId: String) {
        CallRinger.stop()
        CallNotifier.cancelIncoming(context)
        scope.launch { runCatching { api.callSignal(callId, CallSignal("decline")) } }
        if (_state.value.callId == callId) end(null)
    }

    fun hangup() {
        val id = _state.value.callId
        if (id != null) scope.launch { runCatching { api.callSignal(id, CallSignal("hangup")) } }
        end(null)
    }

    // ---------------- Bedienung ----------------

    /** Klingeln stummschalten (Lautstärketaste), der Anruf klingelt still weiter. */
    fun silenceRinging() = CallRinger.stop()

    fun toggleMute() {
        val m = !_state.value.muted
        _state.value = _state.value.copy(muted = m)
        scope.launch { runCatching { audioTrack?.setEnabled(!m) } }
    }

    /** Ton umlegen: Telefon, Lautsprecher, Kabel-Headset oder Bluetooth. */
    fun selectRoute(r: CallRoute) {
        scope.launch { if (r in _state.value.routes) route(r) }
    }

    // ---------------- Intern ----------------

    private suspend fun poll(callId: String, outgoing: Boolean) {
        var after = 0
        while (currentCoroutineContext().isActive && _state.value.callId == callId && busy) {
            val ev = try { api.callEvents(callId, after) } catch (e: CancellationException) { throw e } catch (e: Exception) { delay(2000); continue }
            for (e in ev.events) {
                after = e.seq
                if (e.type == "answer" && outgoing && e.sdp != null) {
                    stopRingback()
                    _state.value = _state.value.copy(phase = Phase.CONNECTING)
                    pc?.setSdp(local = false, SessionDescription(SessionDescription.Type.ANSWER, e.sdp))
                }
            }
            if (ev.state == "ENDED") { end(reasonText(ev.reason, outgoing)); return }
        }
    }

    private fun createPeer(servers: List<IceServerDto>): PeerConnection {
        relayFound = false
        expectRelay = servers.any { s -> s.urls.any { it.startsWith("turn") } }
        android.util.Log.i(TAG, "ICE-Server: " + servers.flatMap { it.urls }.joinToString().ifEmpty { "keine" })
        val ice = servers.map { s ->
            PeerConnection.IceServer.builder(s.urls).apply {
                s.username?.let { setUsername(it) }
                s.credential?.let { setPassword(it) }
            }.createIceServer()
        }
        val config = PeerConnection.RTCConfiguration(ice).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }
        gathering = CompletableDeferred()
        val gen = ++generation
        val peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) { if (s == PeerConnection.IceGatheringState.COMPLETE) gathering?.complete(Unit) }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                android.util.Log.i(TAG, "ICE-Verbindung: $s")
                // Nie direkt hier reagieren (WebRTC-Thread), sondern auf dem eigenen Thread – und nur für die aktuelle Verbindung.
                scope.launch { if (gen == generation && pc != null) iceChanged(s) }
            }
            private fun iceChanged(s: PeerConnection.IceConnectionState) {
                when (s) {
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> {
                        disconnectJob?.cancel()
                        stopRingback()
                        if (_state.value.phase != Phase.ACTIVE) {
                            _state.value = _state.value.copy(phase = Phase.ACTIVE, since = System.currentTimeMillis())
                            // Android kann die Wahl verwerfen, solange noch kein Ton läuft – jetzt noch einmal setzen.
                            audio.start()
                            route(_state.value.route)
                        }
                        CallOngoingService.update(context)
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        disconnectJob?.cancel()
                        disconnectJob = scope.launch { delay(10_000); hangupWith("Verbindung abgebrochen.") }
                    }
                    PeerConnection.IceConnectionState.FAILED -> hangupWith(
                        when {
                            !expectRelay -> "Keine Verbindung möglich. Der Anrufdienst (TURN) ist auf dem Server nicht eingerichtet – ohne ihn klappen Anrufe nur im selben WLAN."
                            // Die Gegenseite hat einen TURN-Weg: Der Dienst läuft, nur dieses Handy kommt nicht an ihn heran.
                            !relayFound && pc?.remoteDescription?.description?.contains(" typ relay") == true ->
                                "Keine Verbindung möglich. Der Anrufdienst (TURN) läuft, aber dieses Handy erreicht ihn nicht. Im eigenen WLAN blockt meist die Firewall zwischen Server und WLAN."
                            !relayFound -> "Keine Verbindung möglich. Der Anrufdienst (TURN) ist nicht erreichbar – Portweiterleitung am Router prüfen."
                            else -> "Keine Verbindung möglich. Bitte noch einmal versuchen."
                        },
                    )
                    else -> Unit
                }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceCandidate(c: IceCandidate) {
                // Ohne „Trickle ICE“ zählt nur, was beim Absenden gesammelt ist: Umweg über TURN abwarten.
                val sdp = c.sdp ?: return
                when {
                    " typ relay" in sdp -> { relayFound = true; android.util.Log.i(TAG, "ICE: TURN-Weg gefunden") }
                    " typ srflx" in sdp -> android.util.Log.i(TAG, "ICE: öffentliche Adresse gefunden")
                }
            }
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onDataChannel(d: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
        }) ?: throw IllegalStateException("WebRTC nicht verfügbar")
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        audioSource = factory.createAudioSource(constraints)
        audioTrack = factory.createAudioTrack("audio0", audioSource).also { peer.addTrack(it, listOf("stream0")) }
        pc = peer
        return peer
    }

    private fun hangupWith(msg: String) {
        val id = _state.value.callId
        if (id != null) scope.launch { runCatching { api.callSignal(id, CallSignal("hangup")) } }
        end(msg)
    }

    /**
     * Wartet, bis die Verbindungswege gesammelt sind. Langsame Handys (z. B. Moto e13) brauchen für den
     * TURN-Weg länger als 5 s; ohne ihn klappt der Anruf nicht, wenn die Handys sich nicht direkt erreichen.
     * Darum: bis zu 15 s warten, aber sofort weiter, sobald alles gesammelt ist oder (kurz nach) der TURN-Weg da ist.
     */
    private suspend fun awaitGathering(peer: PeerConnection): String {
        val started = System.currentTimeMillis()
        withTimeoutOrNull(15_000) {
            while (gathering?.isCompleted != true) {
                if (relayFound && System.currentTimeMillis() - started > 1_500) break
                if (!expectRelay && System.currentTimeMillis() - started > 5_000) break
                delay(100)
            }
        }
        if (pc !== peer) throw CancellationException("Anruf beendet")
        val sdp = peer.localDescription?.description
        android.util.Log.i(TAG, "ICE gesammelt nach ${System.currentTimeMillis() - started} ms, TURN-Weg: $relayFound, Kandidaten: ${sdp?.lines()?.count { it.startsWith("a=candidate") }}")
        return peer.localDescription?.description ?: throw IllegalStateException("Keine Verbindungsdaten")
    }

    private suspend fun PeerConnection.createSdp(offer: Boolean): SessionDescription {
        if (pc !== this) throw CancellationException("Anruf beendet")
        return createSdpRaw(offer)
    }

    private suspend fun PeerConnection.setSdp(local: Boolean, d: SessionDescription) {
        if (pc !== this) throw CancellationException("Anruf beendet")
        setSdpRaw(local, d)
    }

    private suspend fun PeerConnection.createSdpRaw(offer: Boolean): SessionDescription = suspendCancellableCoroutine { cont ->
        val obs = object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) { if (cont.isActive) cont.resume(d) }
            override fun onCreateFailure(e: String?) { if (cont.isActive) cont.resumeWithException(IllegalStateException(e)) }
            override fun onSetSuccess() {}
            override fun onSetFailure(e: String?) {}
        }
        val c = MediaConstraints().apply { mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true")) }
        if (offer) createOffer(obs, c) else createAnswer(obs, c)
    }

    private suspend fun PeerConnection.setSdpRaw(local: Boolean, d: SessionDescription): Unit = suspendCancellableCoroutine { cont ->
        val obs = object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) {}
            override fun onCreateFailure(e: String?) {}
            override fun onSetSuccess() { if (cont.isActive) cont.resume(Unit) }
            override fun onSetFailure(e: String?) { if (cont.isActive) cont.resumeWithException(IllegalStateException(e)) }
        }
        if (local) setLocalDescription(obs, d) else setRemoteDescription(obs, d)
    }

    private val audio = CallAudio(context) { scope.launch { devicesChanged() } }
    private var routeJob: Job? = null

    /** Gesprächston vorbereiten; ist ein Headset verbunden, läuft das Gespräch gleich darüber. */
    private fun setupAudio() {
        audio.start()
        val routes = audio.available()
        _state.value = _state.value.copy(routes = routes)
        route(routes.first())
    }

    private fun route(r: CallRoute) {
        _state.value = _state.value.copy(route = r)
        routeJob?.cancel()
        // Bluetooth braucht direkt nach dem Klingeln manchmal einen Moment, bis es die Sprachverbindung annimmt.
        routeJob = scope.launch { repeat(4) { if (audio.apply(r)) return@launch; delay(700) } }
    }

    /** Headset während des Gesprächs verbunden oder getrennt. */
    private fun devicesChanged() {
        val st = _state.value
        if (pc == null || st.routes.isEmpty()) return
        val routes = audio.available()
        if (routes == st.routes) return
        _state.value = st.copy(routes = routes)
        val added = routes.firstOrNull { it !in st.routes }
        when {
            added != null -> route(added)
            st.route !in routes -> route(routes.first())
        }
    }

    private fun startRingback() {
        stopRingback()
        ringback = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) } }.getOrNull()
    }

    private fun stopRingback() {
        ringback?.runCatching { stopTone(); release() }
        ringback = null
    }

    private fun end(message: String?) {
        if (!onRtc) { scope.launch { end(message) }; return }
        if (_state.value.phase == Phase.ENDED || _state.value.phase == Phase.IDLE) return
        generation++
        stopRingback()
        CallRinger.stop()
        disconnectJob?.cancel()
        watchJob?.cancel()
        val j = job; job = null
        val oldPc = pc; val oldTrack = audioTrack; val oldSource = audioSource
        pc = null; audioTrack = null; audioSource = null
        runCatching { oldPc?.close() }
        runCatching { oldPc?.dispose() }
        runCatching { oldTrack?.dispose() }
        runCatching { oldSource?.dispose() }
        routeJob?.cancel()
        audio.stop()
        CallNotifier.cancelIncoming(context)
        CallOngoingService.stop(context)
        _state.value = _state.value.copy(phase = Phase.ENDED, message = message)
        scope.launch {
            delay(2500)
            if (_state.value.phase == Phase.ENDED) _state.value = State()
        }
        j?.cancel()
    }

    private fun reasonText(reason: String?, outgoing: Boolean): String? = when (reason) {
        "declined" -> if (outgoing) "Anruf abgelehnt." else null
        "missed" -> if (outgoing) "Keine Antwort." else "Verpasster Anruf."
        "busy" -> "Gerade in einem anderen Gespräch."
        "cancelled" -> if (outgoing) null else "Anrufer hat aufgelegt."
        "hangup" -> "Gespräch beendet."
        else -> null
    }

    private fun errorText(e: Exception): String = (e as? de.reuschlerit.familyplaner.data.ApiError)?.message ?: "Anruf fehlgeschlagen: ${e.message ?: "unbekannter Fehler"}"
}
