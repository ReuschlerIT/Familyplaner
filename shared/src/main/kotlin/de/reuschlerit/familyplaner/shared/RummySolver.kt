package de.reuschlerit.familyplaner.shared

// ============================================================================
// 0.27.0: Zahlen-Rommé, Computer auf „Schwer“: sucht unter allen erlaubten Umbauten des Tischs die beste Auslage.
//
// Die Zahlen 1–13 werden der Reihe nach durchlaufen, je Zahl die vier Farben. Gemerkt wird nur, wie lang die offenen
// Folgen jeder Farbe sind (0, 1, 2, ab 3; höchstens zwei je Farbe), wie viele Joker verbraucht sind und welche Steine
// der Zahl für Gruppen übrig bleiben. Gleiche Zwischenstände werden zusammengelegt, der bessere gewinnt.
// Steine vom Tisch müssen alle liegen bleiben, Steine von der Hand dürfen dazu.
// ============================================================================

object RummySolver {
    /** So viele Zwischenstände je Schritt höchstens (große Tische bleiben damit auch auf alten Geräten schnell). */
    private const val WIDTH = 6000
    /** Gesamtaufwand fürs nachträgliche Ruhiglassen unbeteiligter Reihen. */
    private const val EFFORT = 400_000

    /** [table] = neuer Tisch, [used] = Steine von der Hand, die jetzt liegen. */
    class Result(val table: List<List<Int>>, val used: Set<Int>, val score: Int)

    private class Node(val score: Int, val prev: Node?, val act: Int)

    /**
     * Beste Auslage oder null, wenn nichts geht. Ein Joker von der Hand kostet [jokerCost] Punkte (ein Stein bringt gut 100):
     * er wird nur gelegt, wenn er sich lohnt oder wenn damit alles ausgelegt ist.
     */
    fun best(table: List<List<Int>>, rack: List<Int>, jokerCost: Int): Result? {
        val effort = intArrayOf(0)
        val full = solve(table.flatten(), rack, jokerCost, effort) ?: return null
        if (full.used.isEmpty()) return null
        // Reihen, die für dasselbe Ergebnis nicht gebraucht werden, bleiben unverändert liegen
        val still = mutableListOf<List<Int>>(); var active = table; var best = full
        for (m in table.sortedByDescending { it.count(Rummy::isJoker) * -20 + it.size }) {
            if (effort[0] > EFFORT) break
            val rest = active - listOf(m).toSet()
            val r = solve(rest.flatten(), rack, jokerCost, effort) ?: continue
            if (r.score >= full.score) { still += m; active = rest; best = r }
        }
        // Reihenfolge auf dem Tisch möglichst erhalten
        val fresh = best.table.toMutableList(); val out = mutableListOf<List<Int>>()
        for (m in table) {
            if (m in still) { out += m; continue }
            val i = fresh.indices.maxByOrNull { k -> fresh[k].count { it in m } }?.takeIf { k -> fresh[k].any { it in m } } ?: continue
            out += fresh.removeAt(i)
        }
        return Result(out + fresh, best.used, best.score)
    }

    private fun solve(must: List<Int>, rack: List<Int>, jokerCost: Int, effort: IntArray): Result? {
        val pile = List(52) { i -> must.filter { !Rummy.isJoker(it) && Rummy.color(it) * 13 + Rummy.number(it) - 1 == i } }
        val hand = List(52) { i -> rack.filter { !Rummy.isJoker(it) && Rummy.color(it) * 13 + Rummy.number(it) - 1 == i } }
        val mustJ = must.filter(Rummy::isJoker); val handJ = rack.filter(Rummy::isJoker); val jokers = mustJ.size + handJ.size
        // Schlüssel: je Farbe 4 Bit (zwei Folgenlängen), 2 Bit Joker, je Farbe 2 Bit Gruppensteine
        var layer = HashMap<Int, Node>().apply { put(0, Node(0, null, 0)) }
        for (n in 0 until 13) {
            for (c in 0..3) {
                val t = pile[c * 13 + n].size; val h = hand[c * 13 + n].size
                val next = HashMap<Int, Node>()
                for ((key, node) in layer) {
                    val a = key shr (c * 4) and 3; val b = key shr (c * 4 + 2) and 3; val j = key shr 16 and 3
                    for (x in 0..2) { // 0 = Folge endet oder beginnt nicht, 1 = Stein, 2 = Joker
                        if (x == 0 && (a == 1 || a == 2)) continue
                        for (y in 0..2) {
                            if (y == 0 && (b == 1 || b == 2)) continue
                            val nj = j + (if (x == 2) 1 else 0) + (if (y == 2) 1 else 0); if (nj > jokers) continue
                            val inRuns = (if (x == 1) 1 else 0) + (if (y == 1) 1 else 0); if (inRuns > t + h) continue
                            val na = if (x == 0) 0 else minOf(3, a + 1); val nb = if (y == 0) 0 else minOf(3, b + 1)
                            for (use in maxOf(t, inRuns)..t + h) {
                                val k = (key and (15 shl (c * 4)).inv() and (3 shl 16).inv()) or
                                    ((maxOf(na, nb) or (minOf(na, nb) shl 2)) shl (c * 4)) or (nj shl 16) or ((use - inRuns) shl (18 + 2 * c))
                                put(next, k, node.score + (use - t) * (101 + n), node, x or (y shl 2) or (use shl 4))
                            }
                        }
                    }
                }
                layer = trim(next); effort[0] += layer.size
            }
            // Gruppen dieser Zahl
            val next = HashMap<Int, Node>()
            for ((key, node) in layer) {
                val g = IntArray(4) { key shr (18 + 2 * it) and 3 }; val real = g.sum(); val j = key shr 16 and 3
                for (add in 0..(if (real == 0) 0 else jokers - j)) {
                    val size = real + add
                    if (size == 0 || size in 6..8 || (size in 3..4 && g.all { it <= 1 }))
                        put(next, (key and 0xFFFF) or ((j + add) shl 16), node.score, node, add)
                }
            }
            layer = trim(next); if (layer.isEmpty()) return null
        }
        val all = rack.count { !Rummy.isJoker(it) }
        var best: Node? = null; var bestScore = Int.MIN_VALUE; var bestJ = 0
        for ((key, node) in layer) {
            if ((0..7).any { key shr (it * 2) and 3 in 1..2 }) continue
            val own = (key shr 16 and 3) - mustJ.size; if (own < 0) continue
            val score = node.score - own * jokerCost + if (own == handJ.size && placed(node) == all) 1_000_000 else 0
            if (score > bestScore) { bestScore = score; best = node; bestJ = own }
        }
        return best?.let { build(it, pile, hand, mustJ + handJ.take(bestJ), bestScore) }
    }

    private fun put(m: HashMap<Int, Node>, key: Int, score: Int, prev: Node, act: Int) {
        val o = m[key]; if (o == null || o.score < score) m[key] = Node(score, prev, act)
    }

    private fun trim(m: HashMap<Int, Node>): HashMap<Int, Node> = if (m.size <= WIDTH) m
        else HashMap<Int, Node>().apply { m.entries.sortedByDescending { it.value.score }.take(WIDTH).forEach { put(it.key, it.value) } }

    /** Gelegte Handsteine: jeder bringt 101–113 Punkte, zusammen höchstens 104 Steine. */
    private fun placed(node: Node): Int {
        var n = 0; var x: Node? = node
        while (x?.prev != null) { if (x.score > x.prev!!.score) n += if (x.score - x.prev!!.score > 150) 2 else 1; x = x.prev }
        return n
    }

    private fun build(end: Node, pile: List<List<Int>>, hand: List<List<Int>>, jokerTiles: List<Int>, score: Int): Result {
        val acts = ArrayList<Int>(); var x: Node? = end
        while (x?.prev != null) { acts += x.act; x = x.prev }
        acts.reverse()
        val out = mutableListOf<List<Int>>(); val used = mutableSetOf<Int>(); val js = jokerTiles.toMutableList()
        val open = List(4) { mutableListOf(emptyList<Int>(), emptyList()) }
        var at = 0
        for (n in 0 until 13) {
            val groups = List(4) { c ->
                val a = acts[at++]; val tiles = (pile[c * 13 + n] + hand[c * 13 + n]).take(a shr 4).toMutableList()
                used += tiles.filter { it in hand[c * 13 + n] }
                for (i in 0..1) open[c][i] = when (a shr (2 * i) and 3) {
                    0 -> { if (open[c][i].isNotEmpty()) out += open[c][i]; emptyList() }
                    1 -> open[c][i] + tiles.removeAt(0)
                    else -> open[c][i] + js.removeAt(0)
                }
                // gleiche Reihenfolge wie im Schlüssel: die längere Folge zuerst
                if (minOf(3, open[c][0].size) < minOf(3, open[c][1].size)) open[c].reverse()
                tiles
            }
            val add = List(acts[at++]) { js.removeAt(0) }
            if (groups.sumOf { it.size } + add.size <= 4) (groups.flatten() + add).ifEmpty { null }?.let { out += it }
            else {
                val two = List(2) { i -> groups.filter { it.size == 2 }.map { it[i] }.toMutableList() }
                (groups.filter { it.size == 1 }.flatten() + add).forEach { t -> two.minBy { it.size } += t }
                out += two
            }
        }
        open.flatten().filterTo(out) { it.isNotEmpty() }
        used += jokerTiles.filter { it !in js }
        return Result(out.map { Rummy.arrange(it) }, used, score)
    }
}
