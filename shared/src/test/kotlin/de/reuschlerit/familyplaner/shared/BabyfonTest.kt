package de.reuschlerit.familyplaner.shared

import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.*

class BabyfonTest {
    /** StreamPipe blockiert statt zu warten – dafür genügt ein direkter Aufruf ohne Coroutinen-Bibliothek. */
    private fun direct(block: suspend () -> Unit) {
        var result: Result<Unit>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
        result!!.getOrThrow()
    }

    @Test
    fun qrCode() {
        val p = BabyPairing.create("Tablet im Kinderzimmer & Co")
        assertEquals(p, BabyPairing.parse(p.toUri()))
        // 0.32.1: ohne Anmeldung, mit Adressen im Heimnetz (fremde Adressen fallen weg)
        val d = p.copy(direct = true, ips = listOf("192.168.1.20"), port = 47811)
        assertEquals(d, BabyPairing.parse(d.copy(ips = d.ips + "8.8.8.8").toUri()))
        assertTrue(d.same(p)); assertFalse(d.same(BabyPairing.create("x")))
        assertNull(BabyPairing.parse("familyplaner://pair?ip=1"))
        assertNull(BabyPairing.parse("familyplaner://babyfon?r=kurz&k=${p.key}"))
        assertNull(BabyPairing.parse("familyplaner://babyfon?r=${p.room}&k=abc"))
        assertNotEquals(p.beacon, BabyPairing.create("x").beacon)
        assertEquals(47811, Babyfon.portFrom(p, Babyfon.answer(p, 47811)))
        assertNull(Babyfon.portFrom(p, Babyfon.answer(BabyPairing.create("x"), 47811)))
    }

    @Test
    fun encryption() {
        val p = BabyPairing.create("x")
        val baby = BabyCrypto(p.key, true); val parent = BabyCrypto(p.key, false)
        assertTrue(baby.start(parent.hello)); assertTrue(parent.start(baby.hello))
        val one = baby.seal(Babyfon.T_AUDIO, byteArrayOf(1, 2, 3))
        val two = baby.seal(Babyfon.T_LEVEL, byteArrayOf(9))
        assertContentEquals(byteArrayOf(1, 2, 3), parent.open(one)!!.second)
        assertNull(parent.open(one), "gleiches Paket darf nicht zweimal gelten")
        assertNull(baby.open(two), "eigenes Paket zurückgespiegelt")
        val bad = two.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertNull(parent.open(bad))
        assertEquals(Babyfon.T_LEVEL, parent.open(two)!!.first)
        // Falscher Schlüssel (alter QR-Code)
        val stranger = BabyCrypto(BabyPairing.create("y").key, false).also { it.start(baby.hello) }
        assertNull(stranger.open(baby.seal(Babyfon.T_LEVEL, byteArrayOf(1))))
        assertFalse(baby.start(ByteArray(17)))
    }

    @Test
    fun streamKeepsPackets() = direct {
        val out = PipedOutputStream(); val inp = PipedInputStream(out, 100_000)
        val pipe = StreamPipe(inp, out) { out.close() }
        pipe.send(byteArrayOf(5)); pipe.send(ByteArray(50_000) { it.toByte() })
        assertEquals(1, pipe.receive()!!.size)
        assertEquals(50_000, pipe.receive()!!.size)
        pipe.close()
        assertNull(pipe.receive())
    }

    @Test
    fun speechSurvivesCompression() {
        val enc = Adpcm.Encoder()
        var err = 0.0; var count = 0
        for (b in 0 until 10) {
            val pcm = ShortArray(Babyfon.BLOCK) { i -> (8000 * sin(2 * PI * 440 * (b * Babyfon.BLOCK + i) / Babyfon.RATE)).toInt().toShort() }
            val packed = enc.encode(pcm)
            assertEquals(Babyfon.BLOCK / 2 + 3, packed.size)
            val back = Adpcm.decode(packed)
            assertEquals(pcm.size, back.size)
            if (b > 0) pcm.indices.forEach { err += abs(pcm[it] - back[it]); count++ }
        }
        assertTrue(err / count < 400, "mittlerer Fehler ${err / count}")
    }

    private fun run(d: NoiseDetector, from: Long, seconds: Int, level: (Int) -> Int): Pair<Long, Boolean> {
        var t = from; var any = false
        repeat(seconds * 25) { any = d.feed(level(it), t) || any; t += 40 }
        return t to any
    }

    @Test
    fun noiseDetection() {
        assertEquals(0, soundLevel(ShortArray(640)))
        assertTrue(soundLevel(ShortArray(640) { if (it % 2 == 0) 8000 else -8000 }) in 75..80)
        val d = NoiseDetector(3)
        var (t, any) = run(d, 1, 30) { 25 + it % 5 }
        assertFalse(any, "ruhiges Zimmer")
        // Ein kurzes Knacken
        run(d, t, 1) { if (it < 2) 80 else 28 }.let { t = it.first; assertFalse(it.second) }
        // Weinen mit Atempausen: bleibt minutenlang erkannt
        run(d, t, 1) { 70 }.let { t = it.first; assertTrue(it.second) }
        run(d, t, 180) { if (it % 50 < 35) 70 else 32 }.let { t = it.first }
        assertTrue(d.active)
        run(d, t, 9) { 28 }.let { t = it.first }
        assertFalse(d.active, "nach 8 Sekunden Ruhe zu Ende")
        // Gleichmäßiges Rauschen meldet sich höchstens am Anfang, Weinen darüber wird erkannt
        run(d, t, 80) { 55 + it % 2 }.let { t = it.first }
        assertFalse(d.active, "weißes Rauschen")
        run(d, t, 1) { 72 }.let { assertTrue(it.second) }
        // Unempfindlich: normales Sprechen löst nicht aus
        assertFalse(run(NoiseDetector(1), 1, 10) { 55 }.second)
        assertTrue(run(NoiseDetector(5), 1, 10) { 40 }.second)
    }
}
