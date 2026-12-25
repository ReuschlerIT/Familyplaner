package de.reuschlerit.familyplaner.shared

/** 0.20.3: Weichzeichnen ohne Android-Funktionen: drei Durchgänge Mittelwert je Richtung ergeben fast eine Gauß-Kurve. */
object SoftBlur {
    /** Deckende ARGB-Pixel [px] ([w] x [h]) mit Radius [r] weichzeichnen; am Rand wird das letzte Pixel fortgesetzt. */
    fun blur(px: IntArray, w: Int, h: Int, r: Int): IntArray {
        val out = IntArray(px.size) { 0xFF shl 24 }
        val a = FloatArray(px.size); val b = FloatArray(px.size)
        for (shift in intArrayOf(16, 8, 0)) {
            for (i in px.indices) a[i] = (px[i] ushr shift and 0xFF).toFloat()
            repeat(3) {
                for (y in 0 until h) line(a, b, y * w, 1, w, r)
                for (x in 0 until w) line(b, a, x, w, h, r)
            }
            for (i in px.indices) out[i] = out[i] or ((a[i] + 0.5f).toInt().coerceIn(0, 255) shl shift)
        }
        return out
    }

    private fun line(src: FloatArray, dst: FloatArray, from: Int, step: Int, n: Int, r: Int) {
        fun at(i: Int) = src[from + i.coerceIn(0, n - 1) * step]
        var sum = 0f
        for (i in -r..r) sum += at(i)
        for (i in 0 until n) {
            dst[from + i * step] = sum / (2 * r + 1)
            sum += at(i + r + 1) - at(i - r)
        }
    }
}
