package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable

/**
 * App-Anrufe (Sprache über WLAN/mobile Daten, ohne Telefonnummer). Der eigene Server vermittelt nur den
 * Verbindungsaufbau (Angebot/Antwort, „klingeln“, „auflegen“); die Sprache läuft verschlüsselt (WebRTC/DTLS-SRTP)
 * direkt zwischen den Handys oder – wenn das nicht geht – über den TURN-Dienst des eigenen Servers.
 */
@Serializable
data class IceServerDto(val urls: List<String>, val username: String? = null, val credential: String? = null)

@Serializable
data class StartCallRequest(val to: String)

@Serializable
data class CallStart(val callId: String, val iceServers: List<IceServerDto>)

@Serializable
data class CallInfo(
    val id: String,
    val fromId: String,
    val toId: String,
    /** RINGING, ACTIVE, ENDED */
    val state: String,
    val createdAt: Long,
    val offer: String? = null,
    val answer: String? = null,
    val iceServers: List<IceServerDto> = emptyList(),
    /** Grund bei ENDED: declined, hangup, missed, cancelled, busy */
    val reason: String? = null,
)

/** type: offer, answer, decline, hangup */
@Serializable
data class CallSignal(val type: String, val sdp: String? = null)

@Serializable
data class CallEvent(val seq: Int, val type: String, val sdp: String? = null, val at: Long)

@Serializable
data class CallEvents(val state: String, val events: List<CallEvent>, val reason: String? = null)

object Calls {
    const val RING_TIMEOUT_MS = 45_000L
    const val MAX_SDP = 20_000
}
