package de.reuschlerit.familyplaner.baby

import de.reuschlerit.familyplaner.shared.BabyCrypto
import de.reuschlerit.familyplaner.shared.BabyPipe
import de.reuschlerit.familyplaner.shared.Babyfon
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select

/** Wege zum anderen Gerät, der beste zuerst. */
enum class BabyRoute(val label: String) { LAN("WLAN direkt"), SERVER("Server"), BLUETOOTH("Bluetooth") }

/** Weg über den Server: ein Postfach, in das die WebSocket-Schleife die Pakete dieses Gegenübers legt. */
class MailboxPipe(private val sender: suspend (ByteArray) -> Unit) : BabyPipe {
    val inbox = Channel<ByteArray>(256, BufferOverflow.DROP_OLDEST)
    override suspend fun send(packet: ByteArray) = sender(packet)
    override suspend fun receive(): ByteArray? = inbox.receiveCatching().getOrNull()
    override fun close() { inbox.close() }
}

/** Eine verschlüsselte Verbindung zu genau einem anderen Gerät. */
class BabySession(private val pipe: BabyPipe, private val key: String, private val baby: Boolean, val route: BabyRoute) {
    private val crypto = BabyCrypto(key, baby)
    private val out = Channel<Pair<Byte, ByteArray>>(80, BufferOverflow.DROP_OLDEST)
    private val images = Channel<ByteArray>(Channel.CONFLATED)
    @Volatile private var lastRx = 0L
    /** Endete wegen Funkstille (nicht, weil die Gegenseite sich verabschiedet hat). */
    @Volatile var silent = false
        private set
    /** Die Gegenseite hat einen anderen Schlüssel: Kopplung passt nicht (mehr). */
    @Volatile var wrongKey = false
        private set
    val since = System.currentTimeMillis()
    /** Vor Kurzem etwas empfangen? Beide Seiten melden sich alle zwei bis drei Sekunden. */
    val fresh: Boolean get() = System.currentTimeMillis() - lastRx < 5_000

    fun send(type: Byte, data: ByteArray) { out.trySend(type to data) }
    fun sendImage(data: ByteArray) { images.trySend(data) }
    fun close() = pipe.close()

    /** Läuft, bis die Verbindung endet. [onReady] erst nach dem ersten Paket, das zum Schlüssel passt. */
    suspend fun run(first: Pair<Byte, ByteArray>, onReady: () -> Unit, onPacket: suspend (Byte, ByteArray) -> Unit) = coroutineScope {
        lastRx = System.currentTimeMillis()
        // Schließt die Leitung auch dann, wenn diese Verbindung abgebrochen wird: sonst bliebe das Lesen hängen
        val watchdog = launch {
            try {
                while (true) { delay(1_000); if (System.currentTimeMillis() - lastRx > Babyfon.SILENCE_MS) { silent = true; break } }
            } finally { pipe.close() }
        }
        try {
            pipe.send(crypto.hello)
            var hello: ByteArray? = null
            // Reste einer vorherigen Verbindung überspringen
            for (i in 0 until 300) { val p = pipe.receive() ?: return@coroutineScope; if (p.size == 17) { hello = p; break } }
            if (hello == null || !crypto.start(hello)) return@coroutineScope
            lastRx = System.currentTimeMillis()
            out.trySend(first)
            val writer = launch {
                try {
                    while (true) {
                        // select bevorzugt die erste Zeile: Ton und Meldungen gehen vor Bild
                        val (type, data) = select { out.onReceive { it }; images.onReceive { Babyfon.T_IMAGE to it } }
                        pipe.send(crypto.seal(type, data))
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { pipe.close() }
            }
            var ready = false
            var bad = 0
            while (true) {
                val p = pipe.receive() ?: break
                val m = crypto.open(p)
                if (m == null) { if (!ready && ++bad >= 3) { wrongKey = true; break } else continue }
                lastRx = System.currentTimeMillis()
                if (!ready) { ready = true; onReady() }
                onPacket(m.first, m.second)
            }
            writer.cancel()
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
        } finally { watchdog.cancel(); pipe.close() }
    }
}
