package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.Babyfon
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 0.32.0: Babyfon. Reicht verschlüsselte Pakete zwischen dem Babygerät und den Elterngeräten eines Raums weiter.
 * Der Server kennt den Schlüssel nicht (er steht nur im QR-Code), speichert nichts und kann weder mithören noch zusehen.
 *
 * Elterngerät: Text „on“/„off“ (Babygerät da oder weg), sonst reine Pakete.
 * Babygerät: Text „join <n>“/„leave <n>“, Pakete mit vorangestellter Nummer des Elterngeräts (4 Byte).
 */
class BabyHub {
    private class Conn(val id: Int, val session: DefaultWebSocketSession) {
        // Ein langsames Gerät darf die anderen nicht aufhalten: lieber alte Pakete verwerfen
        val out = Channel<Frame>(128, BufferOverflow.DROP_OLDEST)
        fun text(t: String) { out.trySend(Frame.Text(t)) }
        fun bytes(b: ByteArray) { out.trySend(Frame.Binary(true, b)) }
    }

    private class Room { var baby: Conn? = null; val parents = HashMap<Int, Conn>() }

    private val rooms = ConcurrentHashMap<String, Room>()
    private val ids = AtomicInteger()
    internal val roomCount: Int get() = rooms.size

    /** Läuft, bis die Verbindung endet. Räume verschiedener Familien können sich nie begegnen. */
    suspend fun serve(familyId: String, roomId: String, baby: Boolean, session: DefaultWebSocketSession) {
        val key = "$familyId:$roomId"
        val me = Conn(ids.incrementAndGet(), session)
        var replaced: Conn? = null
        var full = false
        rooms.compute(key) { _, old ->
            val room = old ?: Room()
            synchronized(room) {
            if (baby) {
                replaced = room.baby
                room.baby = me
                room.parents.values.forEach { p -> if (replaced != null) p.text("off"); p.text("on"); me.text("join ${p.id}") }
            } else if (room.parents.size >= Babyfon.MAX_LISTENERS) full = true
            else {
                room.parents[me.id] = me
                room.baby?.let { me.text("on"); it.text("join ${me.id}") }
            }
            }
            room
        }
        if (full) { session.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "full")); return }
        replaced?.let { old -> session.launch { runCatching { old.session.close(CloseReason(CloseReason.Codes.NORMAL, "replaced")) } } }
        val writer = session.launch { for (f in me.out) session.send(f) }
        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Binary) continue
                val b = frame.readBytes()
                if (b.size > Babyfon.MAX_FRAME) continue
                val room = rooms[key] ?: break
                if (baby) {
                    if (b.size <= 4 || room.baby !== me) continue
                    val target = ByteBuffer.wrap(b).int
                    synchronized(room) { room.parents[target] }?.bytes(b.copyOfRange(4, b.size))
                } else synchronized(room) { room.baby }?.bytes(ByteBuffer.allocate(4 + b.size).putInt(me.id).put(b).array())
            }
        } finally {
            writer.cancel()
            rooms.computeIfPresent(key) { _, room ->
                synchronized(room) {
                    if (baby) { if (room.baby === me) { room.baby = null; room.parents.values.forEach { it.text("off") } } }
                    else { room.parents.remove(me.id); room.baby?.text("leave ${me.id}") }
                    if (room.baby == null && room.parents.isEmpty()) null else room
                }
            }
        }
    }
}
