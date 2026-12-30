package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.log10
import kotlin.math.sqrt

/*
 * 0.32.0: Babyfon. Ein Gerät steht beim Baby, ein oder mehrere Geräte sind bei den Eltern.
 *
 * Gekoppelt wird mit einem QR-Code. Er enthält eine zufällige Raum-Kennung und einen Schlüssel, den der Server nie sieht.
 * Danach läuft überall dasselbe Protokoll: über den Server (er reicht nur verschlüsselte Pakete weiter), direkt im WLAN
 * oder über Bluetooth. Ton, Bild und Meldungen sind von Gerät zu Gerät verschlüsselt.
 */

/**
 * Inhalt des QR-Codes am Babygerät.
 * 0.32.1: [direct] = Babygerät ohne Anmeldung. Es kennt den Server noch nicht; das Elterngerät findet es direkt im WLAN
 * ([ips], [port]) oder über Bluetooth und gibt ihm dann einen Zugang nur für diesen Raum.
 */
data class BabyPairing(val room: String, val key: String, val name: String, val direct: Boolean = false, val ips: List<String> = emptyList(), val port: Int = 0) {
    fun toUri(): String = "familyplaner://babyfon?r=$room&k=$key&n=" + URLEncoder.encode(name, "UTF-8") + if (direct) "&d=1&i=${ips.joinToString(",")}&o=$port" else ""

    /** Dasselbe Babygerät? Adressen dürfen sich ändern. */
    fun same(o: BabyPairing?) = o != null && o.room == room && o.key == key

    /** Womit sich gekoppelte Geräte im WLAN und über Bluetooth finden – verrät weder Raum noch Schlüssel. */
    val beacon: UUID get() = UUID.nameUUIDFromBytes("familyplaner-babyfon:$room".toByteArray())

    companion object {
        private val ROOM = Regex("[A-Za-z0-9_-]{22}")
        private fun random(n: Int) = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(n).also { SecureRandom().nextBytes(it) })
        fun create(name: String) = BabyPairing(random(16), random(32), name.take(60))
        fun validRoom(room: String?) = room != null && ROOM.matches(room)

        fun parse(text: String?): BabyPairing? = runCatching {
            val t = text?.trim() ?: return null
            if (!t.startsWith("familyplaner://babyfon?")) return null
            val q = t.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            val room = q["r"]?.takeIf { validRoom(it) } ?: return null
            val key = q["k"]?.takeIf { Base64.getUrlDecoder().decode(it).size == 32 } ?: return null
            BabyPairing(room, key, q["n"].orEmpty().take(60).ifBlank { "Babygerät" }, q["d"] == "1",
                q["i"].orEmpty().split(',').filter { PairLink.isLocal(it) }.take(6), q["o"]?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 0)
        }.getOrNull()
    }
}

@Serializable
enum class BabyState {
    /** Babygerät ist aus oder die Oberfläche wurde verlassen. */
    OFF,
    /** Gekoppelt und sichtbar, aber noch nicht gestartet. */
    READY,
    RUNNING,
    PAUSED,
}

/** Bluetooth am Babygerät: ON, OFF (ausgeschaltet), PERMISSION (Freigabe fehlt), UNSUPPORTED. */
@Serializable
enum class BabyBluetooth { ON, OFF, PERMISSION, UNSUPPORTED }

/** Babygerät → Elterngerät, alle zwei Sekunden und bei jeder Änderung. */
@Serializable
data class BabyStatus(
    val state: BabyState = BabyState.OFF,
    val name: String = "",
    val noise: Boolean = false,
    val battery: Int? = null,
    val charging: Boolean = false,
    /** Kommt vom Mikrofon wirklich etwas an? */
    val micOk: Boolean = true,
    val camera: Boolean = false,
    val cameraError: String? = null,
    val merged: Boolean = false,
    val ips: List<String> = emptyList(),
    val port: Int = 0,
    val bluetooth: BabyBluetooth = BabyBluetooth.UNSUPPORTED,
    /** 0.32.1: Ohne Anmeldung eingerichtet; braucht den Server-Zugang vom Elterngerät. */
    val guest: Boolean = false,
)

/** Elterngerät → Babygerät: wer hört zu und was wird gebraucht. */
@Serializable
data class BabyWish(
    val id: String,
    val name: String,
    /** Hört gerade zu (Schieberegler auf „Start“). */
    val listening: Boolean = false,
    /** Ton durchgehend senden, nicht nur bei Geräuschen. */
    val always: Boolean = false,
    /** 1 (nur lautes Weinen) bis 5 (jedes Geräusch) */
    val sensitivity: Int = 3,
    val camera: Boolean = false,
    val front: Boolean = false,
    val light: Boolean = false,
    /** Verschmelzen: Babygerät soll auch ohne Internet erreichbar sein. */
    val merge: Boolean = false,
    /** 0.32.1: Server und Zugang für ein Babygerät ohne Anmeldung (gilt nur für diesen Raum). */
    val server: String? = null,
    val ticket: String? = null,
)

@Serializable data class BabyTicketRequest(val room: String)
@Serializable data class BabyTicket(val ticket: String)

object Babyfon {
    const val RATE = 16_000
    /** 40 ms Ton je Paket */
    const val BLOCK = 640
    const val PORT = 47811
    const val MAX_FRAME = 300_000
    const val MAX_LISTENERS = 6
    /** So lange darf Funkstille sein, bis ein Weg als unterbrochen gilt. */
    const val SILENCE_MS = 10_000L
    /** Danach schlägt das Elterngerät Alarm. */
    const val LOST_MS = 30_000L
    const val LOW_BATTERY = 15

    const val T_STATUS: Byte = 1
    const val T_WISH: Byte = 2
    const val T_AUDIO: Byte = 3
    const val T_LEVEL: Byte = 4
    const val T_IMAGE: Byte = 5
    const val T_IMAGE_OK: Byte = 6
    /** 0.33.0: Elterngerät gibt dem Babygerät einen Namen („Zimmer Emma“). */
    const val T_NAME: Byte = 7
    /** So viele Babygeräte kann ein Elterngerät gleichzeitig überwachen. */
    const val MAX_ROOMS = 6
    fun cleanName(s: String) = s.filter { !it.isISOControl() }.trim().take(40)

    /** Frage und Antwort im WLAN: „Wo ist mein Babygerät?“ */
    fun question(p: BabyPairing) = "FPB?${p.beacon}"
    fun answer(p: BabyPairing, port: Int) = "FPB!${p.beacon}:$port"
    fun portFrom(p: BabyPairing, text: String): Int? =
        text.takeIf { it.startsWith("FPB!${p.beacon}:") }?.substringAfterLast(':')?.trim()?.toIntOrNull()?.takeIf { it in 1024..65535 }
}

/** Ein Weg zwischen zwei Geräten, der ganze Pakete überträgt. */
interface BabyPipe {
    suspend fun send(packet: ByteArray)
    /** null = Verbindung zu Ende */
    suspend fun receive(): ByteArray?
    fun close()
}

/** Pakete über einen Datenstrom (WLAN-Socket oder Bluetooth): Länge, dann Inhalt. Blockiert – auf einem IO-Thread benutzen. */
class StreamPipe(input: InputStream, private val output: OutputStream, private val onClose: () -> Unit) : BabyPipe {
    private val data = DataInputStream(input.buffered(16_384))
    override suspend fun send(packet: ByteArray) {
        val b = ByteBuffer.allocate(packet.size + 4).putInt(packet.size).put(packet).array()
        output.write(b); output.flush()
    }
    override suspend fun receive(): ByteArray? = try {
        val n = data.readInt()
        if (n !in 1..Babyfon.MAX_FRAME) null else ByteArray(n).also { data.readFully(it) }
    } catch (_: java.io.IOException) { null }
    override fun close() { runCatching { onClose() } }
}

/**
 * Verschlüsselung einer Verbindung. Beide Seiten schicken zuerst eine Zufallszahl; daraus und aus dem Schlüssel vom QR-Code
 * entstehen zwei Einmalschlüssel (je Richtung einer). Der Zähler verhindert, dass alte Pakete noch einmal eingespielt werden.
 */
class BabyCrypto(private val key: String, private val baby: Boolean) {
    val hello: ByteArray = ByteArray(17).also { SecureRandom().nextBytes(it); it[0] = VERSION }
    private var out: SecretKeySpec? = null
    private var inn: SecretKeySpec? = null
    private var sent = 0L
    private var received = 0L

    /** false = Gegenseite spricht eine andere Version. */
    fun start(peer: ByteArray): Boolean {
        if (peer.size != 17 || peer[0] != VERSION) return false
        val b = if (baby) hello else peer
        val p = if (baby) peer else hello
        fun derive(label: String) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(Base64.getUrlDecoder().decode(key), "HmacSHA256"))
            update(label.toByteArray()); update(b); update(p)
            SecretKeySpec(doFinal(), "AES")
        }
        val fromBaby = derive("baby"); val fromParent = derive("parent")
        out = if (baby) fromBaby else fromParent
        inn = if (baby) fromParent else fromBaby
        return true
    }

    private fun iv(n: Long) = GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(n).array())

    @Synchronized fun seal(type: Byte, data: ByteArray): ByteArray {
        val n = ++sent
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, out!!, iv(n)) }
        val body = ByteArray(1 + data.size).also { it[0] = type; data.copyInto(it, 1) }
        return ByteBuffer.allocate(8 + body.size + 16).putLong(n).put(c.doFinal(body)).array()
    }

    /** null = falscher Schlüssel, verändert oder schon einmal empfangen. */
    @Synchronized fun open(packet: ByteArray): Pair<Byte, ByteArray>? {
        if (packet.size < 8 + 1 + 16) return null
        val n = ByteBuffer.wrap(packet).long
        if (n <= received) return null
        val body = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, inn!!, iv(n)) }.doFinal(packet, 8, packet.size - 8)
        }.getOrNull() ?: return null
        received = n
        return body[0] to body.copyOfRange(1, body.size)
    }

    private companion object { const val VERSION: Byte = 1 }
}

/** IMA-ADPCM: ein Viertel der Datenmenge, ohne Verzögerung und ohne Encoder des Geräts. Jeder Block ist für sich lesbar. */
object Adpcm {
    private val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)
    private val STEP = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173,
        190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818,
        18500, 20350, 22385, 24623, 27086, 29794, 32767,
    )

    private class State(var value: Int, var index: Int) {
        fun next(code: Int): Int {
            val step = STEP[index]
            var d = step shr 3
            if (code and 1 != 0) d += step shr 2
            if (code and 2 != 0) d += step shr 1
            if (code and 4 != 0) d += step
            value = (if (code and 8 != 0) value - d else value + d).coerceIn(-32768, 32767)
            index = (index + INDEX[code and 7]).coerceIn(0, 88)
            return value
        }
    }

    class Encoder {
        private var index = 0
        fun encode(pcm: ShortArray, n: Int = pcm.size): ByteArray {
            val s = State(if (n > 0) pcm[0].toInt() else 0, index)
            val out = ByteArray(3 + (n + 1) / 2)
            out[0] = (s.value shr 8).toByte(); out[1] = s.value.toByte(); out[2] = s.index.toByte()
            for (i in 0 until n) {
                val step = STEP[s.index]
                var diff = pcm[i] - s.value
                var code = 0
                if (diff < 0) { code = 8; diff = -diff }
                if (diff >= step) { code = code or 4; diff -= step }
                if (diff >= step shr 1) { code = code or 2; diff -= step shr 1 }
                if (diff >= step shr 2) code = code or 1
                s.next(code)
                out[3 + i / 2] = (out[3 + i / 2].toInt() or (if (i % 2 == 0) code else code shl 4)).toByte()
            }
            index = s.index
            return out
        }
    }

    fun decode(b: ByteArray): ShortArray {
        if (b.size < 3) return ShortArray(0)
        val s = State((b[0].toInt() shl 8) or (b[1].toInt() and 0xFF), (b[2].toInt() and 0xFF).coerceIn(0, 88))
        return ShortArray((b.size - 3) * 2) { i ->
            val x = b[3 + i / 2].toInt()
            s.next(if (i % 2 == 0) x and 15 else (x shr 4) and 15).toShort()
        }
    }
}

/** Lautstärke eines Tonblocks von 0 (Stille) bis 90 (Anschlag). Leises Zimmer ≈ 20–35, Sprechen ≈ 45–60, Weinen ≈ 60–80. */
fun soundLevel(pcm: ShortArray, n: Int = pcm.size): Int {
    if (n == 0) return 0
    var sum = 0.0
    var mean = 0.0
    for (i in 0 until n) mean += pcm[i]
    mean /= n
    for (i in 0 until n) { val v = pcm[i] - mean; sum += v * v }
    val rms = sqrt(sum / n)
    return if (rms < 1) 0 else (20 * log10(rms)).toInt().coerceIn(0, 90)
}

/**
 * Erkennt Geräusche. Ein einzelnes Knacken zählt nicht; gleichmäßiges Rauschen (Lüfter, Einschlafhilfe mit weißem Rauschen)
 * hebt die Schwelle an, Weinen dagegen nicht, weil es Atempausen hat.
 */
class NoiseDetector(@Volatile var sensitivity: Int = 3) {
    private val recent = ArrayDeque<Boolean>()
    /** Mittelwert je Sekunde der letzten Minute */
    private val seconds = ArrayDeque<Int>()
    private var secondStart = 0L
    private var secondSum = 0
    private var secondCount = 0
    private var lastLoud = 0L
    var active = false
        private set

    fun threshold(): Int {
        val base = BASE[(sensitivity - 1).coerceIn(0, 4)]
        val floor = if (seconds.size < 20) 0 else seconds.min()
        return maxOf(base, minOf(floor + 8, base + 18))
    }

    /** Einen Block von 40 ms melden. Liefert, ob gerade ein Geräusch läuft. */
    fun feed(level: Int, now: Long): Boolean {
        if (secondStart == 0L) secondStart = now
        secondSum += level; secondCount++
        if (now - secondStart >= 1000) {
            seconds.addLast(secondSum / secondCount)
            while (seconds.size > 60) seconds.removeFirst()
            secondStart = now; secondSum = 0; secondCount = 0
        }
        val loud = level >= threshold()
        recent.addLast(loud)
        while (recent.size > 12) recent.removeFirst()
        if (recent.count { it } >= 4) { active = true; lastLoud = now }
        else if (active && now - lastLoud > HOLD_MS) active = false
        return active
    }

    fun reset() { recent.clear(); seconds.clear(); secondStart = 0; secondSum = 0; secondCount = 0; active = false }

    companion object {
        /** So lange nach dem letzten Laut gilt das Geräusch noch als laufend. */
        const val HOLD_MS = 8_000L
        private val BASE = intArrayOf(66, 58, 51, 44, 37)
    }
}
