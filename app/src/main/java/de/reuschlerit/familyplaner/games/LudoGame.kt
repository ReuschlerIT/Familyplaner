package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// 0.26.0: „Raus mit dir!“. Jeder Zug (auch der des Computers) wird Feld für Feld gezeigt.
// 0.27.0: Farbe selbst wählen; räumliches Brett, springende Figuren, Rauswurf im hohen Bogen, rollender Würfel.
// ============================================================================

/** Reihenfolge wie [Ludo.COLORS]. */
private val PAINT = listOf(Color(0xFFE11D48), Color(0xFF2563EB), Color(0xFFFACC15), Color(0xFF16A34A), Color(0xFF9333EA), Color(0xFFF97316), Color(0xFF374151))
private val PAINT_EMOJI = listOf("🔴", "🔵", "🟡", "🟢", "🟣", "🟠", "⚫")
private val UNUSED = Color(0xFFB8AFA3)

/** Farben fürs neue Spiel: Wünsche zuerst, sonst die Farbe des Platzes oder die nächste freie. */
internal fun ludoColors(players: List<String>, wish: Map<String, Int>): List<Int> {
    val seats = Ludo.seats(players.size); val out = arrayOfNulls<Int>(players.size)
    players.forEachIndexed { i, p -> wish[p]?.takeIf { it !in out }?.let { out[i] = it } }
    players.indices.forEach { i -> if (out[i] == null) out[i] = (listOf(seats[i]) + Ludo.COLORS.indices).first { it !in out } }
    return out.map { it!! }
}

/** Farbpunkte zum Antippen; [taken] = schon vergeben. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LudoColors(selected: Int, taken: Set<Int>, onPick: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Ludo.COLORS.forEachIndexed { i, name ->
        val free = i !in taken
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = free && i != selected) { onPick(i) }.alpha(if (free) 1f else .2f)
            .semantics { contentDescription = "Farbe $name"; this.selected = i == selected }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(32.dp).background(Brush.radialGradient(listOf(lerp(PAINT[i], Color.White, .45f), PAINT[i], lerp(PAINT[i], Color.Black, .25f))), CircleShape)
                .border(if (i == selected) 3.dp else 0.dp, if (i == selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape))
            if (i == selected) Text("✓", color = if (i == 2) Color.Black else Color.White, fontWeight = FontWeight.Black)
        }
    }
}

/** Felder auf einem Raster von 11 × 11; jede Farbe ist die vorherige um 90° gedreht. */
private object LudoMap {
    private fun rot(o: Offset, n: Int): Offset { var p = o; repeat(n) { p = Offset(10 - p.y, p.x) }; return p }
    private val leg = listOf(0 to 4, 1 to 4, 2 to 4, 3 to 4, 4 to 4, 4 to 3, 4 to 2, 4 to 1, 4 to 0, 5 to 0).map { (x, y) -> Offset(x.toFloat(), y.toFloat()) }
    val track = List(Ludo.TRACK) { rot(leg[it % 10], it / 10) }
    val home = List(4) { s -> List(4) { rot(Offset(it + 1f, 5f), s) } }
    val base = List(4) { s -> listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1).map { (x, y) -> rot(Offset(.6f + x * 1.1f, .6f + y * 1.1f), s) } }
    fun at(seat: Int, pos: Int, token: Int) = if (pos < 0) base[seat][token] else if (pos < Ludo.TRACK) track[(seat * 10 + pos) % Ludo.TRACK] else home[seat][pos - Ludo.TRACK]
}

/** Blick schräg von vorn aufs Brett: Rasterpunkt und Höhe → Bildschirm. */
private class Cam(width: Float) {
    private val u = width / WIDE; private val cx = width / 2; private val cy = u * 5.75f
    private fun k(y: Float, z: Float) = DIST / (DIST - (y - 5) * SIN - z * COS)
    fun at(x: Float, y: Float, z: Float = 0f) = k(y, z).let { Offset(cx + (x - 5) * it * u, cy + ((y - 5) * COS - z * SIN * 1.35f) * it * u) }
    fun at(o: Offset, z: Float = 0f) = at(o.x, o.y, z)
    /** Größe eines Felds an dieser Stelle. */
    fun size(y: Float, z: Float = 0f) = k(y, z) * u
    companion object { const val WIDE = 13.2f; const val HIGH = 12.1f; const val DIST = 26f; const val SIN = .47f; const val COS = .883f }
}

/** Figur in der Luft: von/nach auf dem Raster, Sprunghöhe, Drehung. */
private class Hop(val by: Int, val token: Int, val from: Offset, val to: Offset, val high: Float, val spin: Float = 0f)
private enum class FxKind { DUST, BOOM, STARS }
private class Fx(val kind: FxKind, val at: Offset, val color: Color, val ms: Int, val seed: Int = Random.nextInt()) { var start = -1L }

/** Läuft nach echter Zeit von 0 bis 1 (auch wenn am Gerät Animationen aus sind). */
private suspend fun over(ms: Int, set: (Float) -> Unit) {
    val t0 = withFrameMillis { it }; var t = 0f
    while (t < 1f) withFrameMillis { t = ((it - t0) / ms.toFloat()).coerceAtMost(1f); set(t) }
}

@Composable
fun LudoGame(ctx: GameCtx) {
    val g = ctx.g; val s = g.ludo ?: return
    val id = ctx.item.id; val context = LocalContext.current
    var shown by remember(id) { mutableStateOf(s) }
    var shownMoves by remember(id) { mutableIntStateOf(g.moves) }
    var face by remember(id) { mutableIntStateOf(if (s.die > 0) s.die else s.log.lastOrNull()?.die ?: 6) }
    var roller by remember(id) { mutableStateOf<Int?>(null) }
    var hop by remember(id) { mutableStateOf<Hop?>(null) }
    var thrown by remember(id) { mutableStateOf<Hop?>(null) }
    val hopT = remember(id) { mutableFloatStateOf(0f) }
    val thrownT = remember(id) { mutableFloatStateOf(0f) }
    val rollT = remember(id) { mutableFloatStateOf(1f) }
    val shake = remember(id) { mutableFloatStateOf(1f) }
    val fx = remember(id) { mutableStateListOf<Fx>() }
    val clock = remember(id) { mutableLongStateOf(0L) }
    LaunchedEffect(id, fx.isNotEmpty()) {
        while (fx.isNotEmpty()) withFrameMillis { now ->
            fx.forEach { if (it.start < 0) it.start = now }
            fx.removeAll { now - it.start > it.ms }; clock.longValue = now
        }
    }
    LaunchedEffect(g.moves, s) {
        if (g.moves == shownMoves + 1 && s.log.isNotEmpty()) {
            var turn = s.log.first().by
            for (a in s.log) {
                val before = shown
                val (next, nt) = Ludo.step(before, turn, a, g.level) ?: break
                if (a.token < 0) {
                    roller = a.by; rollT.floatValue = 0f; face = a.die
                    over(750) { rollT.floatValue = it }
                    Haptics.tap(context); delay(if (next.die == 0) 700 else 300)
                } else {
                    val seat = s.seats[a.by]; val from = before.tokens[a.by][a.token]; val to = next.tokens[a.by][a.token]
                    val out = before.tokens.indices.filter { it != a.by }.firstNotNullOfOrNull { p -> before.tokens[p].indices.firstOrNull { before.tokens[p][it] != next.tokens[p][it] }?.let { p to it } }
                    var at = LudoMap.at(seat, from, a.token)
                    val way = if (from < 0) 0..0 else from + 1..to
                    for (p in way) {
                        val o = LudoMap.at(seat, p, a.token); val hit = out != null && p == to
                        hopT.floatValue = 0f; hop = Hop(a.by, a.token, at, o, if (from < 0) 2.4f else if (hit) 2f else .9f)
                        over(if (from < 0) 520 else if (hit) 380 else 200) { hopT.floatValue = it }
                        at = o; if (!hit) fx += Fx(FxKind.DUST, o, Color.White, 380)
                    }
                    if (out != null) {
                        // Rauswurf: Aufprall, Beben und im hohen Bogen zurück ins Haus
                        val (v, t) = out; val home = LudoMap.at(s.seats[v], -1, t)
                        thrownT.floatValue = 0f; thrown = Hop(v, t, at, home, 5.5f, if (home.x < at.x) -1080f else 1080f)
                        shown = next; hop = null
                        fx += Fx(FxKind.BOOM, at, PAINT[s.color(v)], 900); Haptics.success(context)
                        coroutineScope {
                            launch { over(450) { shake.floatValue = it } }
                            over(1100) { thrownT.floatValue = it }
                        }
                        fx += Fx(FxKind.DUST, home, Color.White, 420); Haptics.tap(context)
                    } else if (to >= Ludo.TRACK) { fx += Fx(FxKind.STARS, at, PAINT[s.color(a.by)], 1100); Haptics.success(context) }
                }
                shown = next; hop = null; thrown = null; turn = nt
                if (a.token >= 0) delay(250)
            }
        }
        shown = s; shownMoves = g.moves; hop = null; thrown = null; roller = null; rollT.floatValue = 1f; shake.floatValue = 1f
        if (s.die > 0) face = s.die
    }
    val seat = g.players.indexOf(ctx.myId)
    val still = shownMoves == g.moves && roller == null && hop == null && !ctx.item.pending
    val ready = ctx.myTurn && still
    val options = if (ready && s.die > 0) Ludo.options(s, g.turn, s.die, g.level) else emptyList()
    fun act(a: LudoStep) { if (ready) ctx.move { cur -> if (cur.moves != g.moves) null else Ludo.act(cur, a) { ctx.name(it) } } }
    fun roll() { if (ready && s.die == 0) act(LudoStep(g.turn, Random.nextInt(1, 7))) }

    GamePanes(ctx, top = {
        if (g.finished && shownMoves == g.moves) TurnBanner(ctx)
        ScoreChips(ctx) { p -> val i = g.players.indexOf(p); "${PAINT_EMOJI[s.color(i)]} ${Ludo.home(shown, i)}/${s.tokens[i].size} im Ziel" }
    }, main = { m ->
        LudoBoard(shown, options, g.turn, hop, thrown, { hopT.floatValue }, { thrownT.floatValue }, fx, { clock.longValue },
            m.aspectRatio(Cam.WIDE / Cam.HIGH).graphicsLayer { val t = shake.floatValue; if (t < 1f) { translationX = sin(t * 45f) * (1 - t) * 9.dp.toPx(); translationY = cos(t * 38f) * (1 - t) * 6.dp.toPx() } }) { t -> act(LudoStep(g.turn, s.die, t)) }
    }, bottom = {
        val who = roller ?: g.turn
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LudoDie(face, { rollT.floatValue }, PAINT[s.color(who)], ready && s.die == 0, ::roll)
            Column(Modifier.weight(1f)) {
                Text(when {
                    g.finished && shownMoves == g.moves -> "Geschafft!"
                    roller != null && roller != seat -> "${ctx.name(g.players[roller!!])} ist am Zug …"
                    roller != null || hop != null || thrown != null -> " "
                    ctx.item.pending -> "Zug wird übertragen …"
                    ready && s.die == 0 -> if (s.tries > 0) "Noch einmal würfeln (${s.tries + 1}. Versuch)" else "Du bist dran – würfle!"
                    ready -> if (options.any { s.tokens[g.turn][it] < 0 }) "Bring eine Figur ins Spiel!" else "Tippe eine markierte Figur an"
                    ctx.myTurn -> " "
                    else -> "⏳ ${ctx.name(g.current)} ist am Zug"
                }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (shownMoves == g.moves) g.lastMove.orEmpty() else " ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2, maxLines = 2)
            }
        }
        if (ready && s.die == 0) Button(onClick = ::roll, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("🎲 Würfeln", fontWeight = FontWeight.Bold) } else Spacer(Modifier.height(50.dp))
        if (seat >= 0 && !g.finished && shown.tokens[seat].all { it < 0 } && s.tokens[seat].all { it < 0 }) Column {
            Text("Deine Farbe", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp))
            LudoColors(s.color(seat), s.tokens.indices.filter { it != seat }.map { s.color(it) }.toSet()) { c ->
                if (still) ctx.move { cur -> if (cur.moves != g.moves) null else Ludo.recolor(cur, ctx.myId!!, c) { ctx.name(it) } }
            }
        }
    })
    if (!Board.hasCpu(g)) YourTurnFlash(ctx.myTurn && shownMoves == g.moves && roller == null, Modifier.fillMaxSize())
}

// ------------------------------------------------------------------ Würfel

private class V3(val x: Float, val y: Float, val z: Float) {
    fun rotX(d: Float): V3 { val a = d * PI.toFloat() / 180; return V3(x, y * cos(a) - z * sin(a), y * sin(a) + z * cos(a)) }
    fun rotY(d: Float): V3 { val a = d * PI.toFloat() / 180; return V3(x * cos(a) + z * sin(a), y, -x * sin(a) + z * cos(a)) }
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun times(f: Float) = V3(x * f, y * f, z * f)
}

/** Je Augenzahl: Richtung der Seite, dazu ihre zwei Kanten. Gegenüber liegt immer die Ergänzung zu 7. */
private val FACES = mapOf(
    1 to Triple(V3(0f, 0f, 1f), V3(1f, 0f, 0f), V3(0f, 1f, 0f)), 6 to Triple(V3(0f, 0f, -1f), V3(-1f, 0f, 0f), V3(0f, 1f, 0f)),
    2 to Triple(V3(1f, 0f, 0f), V3(0f, 0f, -1f), V3(0f, 1f, 0f)), 5 to Triple(V3(-1f, 0f, 0f), V3(0f, 0f, 1f), V3(0f, 1f, 0f)),
    3 to Triple(V3(0f, 1f, 0f), V3(1f, 0f, 0f), V3(0f, 0f, -1f)), 4 to Triple(V3(0f, -1f, 0f), V3(1f, 0f, 0f), V3(0f, 0f, 1f)))
private fun pips(n: Int) = when (n) { 1 -> listOf(4); 2 -> listOf(0, 8); 3 -> listOf(0, 4, 8); 4 -> listOf(0, 2, 6, 8); 5 -> listOf(0, 2, 4, 6, 8); else -> listOf(0, 2, 3, 5, 6, 8) }

@Composable
private fun LudoDie(face: Int, roll: () -> Float, color: Color, active: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "die").animateFloat(1f, if (active) 1.09f else 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p")
    Canvas(Modifier.size(92.dp).clip(CircleShape).clickable(enabled = active, onClick = onClick).semantics { contentDescription = "Würfel $face" }) {
        val t = roll(); val e = 1 - (1 - t) * (1 - t) * (1 - t); val left = 1 - e
        val jump = abs(sin(t * PI.toFloat() * 2)) * (1 - t) * size.height * .3f
        val r = size.width * .235f * pulse; val mid = Offset(size.width / 2, size.height * .5f - jump)
        // Schatten und Schein in der Farbe der Person am Zug
        drawOval(Brush.radialGradient(listOf(color.copy(alpha = .75f), color.copy(alpha = 0f)), Offset(size.width / 2, size.height * .8f), size.width * .46f), Offset(size.width * .04f, size.height * .62f), Size(size.width * .92f, size.height * .36f))
        fun turn(v: V3): V3 {
            val front = when (face) { 6 -> v.rotY(180f); 2 -> v.rotY(-90f); 5 -> v.rotY(90f); 3 -> v.rotX(90f); 4 -> v.rotX(-90f); else -> v }
            return front.rotX(left * 900f).rotY(left * 620f).rotY(-24f).rotX(-24f)
        }
        fun flat(v: V3) = (4.5f / (4.5f - v.z)).let { mid + Offset(v.x, v.y) * r * it }
        for ((n, f) in FACES) {
            val (nn, uu, vv) = f; val a = turn(nn); if (4.5f * a.z - 1 <= 0) continue
            val u = turn(uu); val v = turn(vv)
            val light = (a.z * .55f - a.y * .55f - a.x * .2f).coerceIn(0f, 1f)
            val tone = lerp(Color(0xFFB9BDC9), Color.White, light)
            val path = Path().apply { listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).forEachIndexed { i, (p, q) -> flat(a + u * (p * .9f) + v * (q * .9f)).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }
            drawPath(path, tone); drawPath(path, tone, style = Stroke(r * .24f, join = StrokeJoin.Round))
            pips(n).forEach { i ->
                val c = a + u * ((i % 3 - 1) * .55f) + v * ((i / 3 - 1) * .55f)
                drawPath(Path().apply { for (k in 0..13) { val w = k / 14f * 2 * PI.toFloat(); flat(c + u * (cos(w) * .2f) + v * (sin(w) * .2f)).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }, Color(0xFF111827))
            }
        }
    }
}

// ------------------------------------------------------------------ Brett

@Composable
private fun LudoBoard(s: LudoState, options: List<Int>, turn: Int, hop: Hop?, thrown: Hop?, hopT: () -> Float, thrownT: () -> Float, fx: List<Fx>, clock: () -> Long, modifier: Modifier, onTap: (Int) -> Unit) {
    val opts by rememberUpdatedState(options); val tap by rememberUpdatedState(onTap); val st by rememberUpdatedState(s); val who by rememberUpdatedState(turn)
    val glow = rememberInfiniteTransition(label = "glow").animateFloat(0f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "g")
    val text = rememberTextMeasurer()
    val word = remember(text) { text.measure("RAUS!", TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black)) }
    val seats = s.seats; val paint = List(4) { i -> seats.indexOf(i).takeIf { it >= 0 }?.let { PAINT[s.color(it)] } ?: UNUSED }; val count = s.tokens[0].size
    Box(modifier) {
        // Ruht, solange sich nur Figuren bewegen
        Canvas(Modifier.fillMaxSize()) { plate(Cam(size.width), seats, paint, count) }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Spielfeld" }.pointerInput(Unit) {
            detectTapGestures { p ->
                val cam = Cam(size.width.toFloat())
                opts.map { val o = LudoMap.at(st.seats[who], st.tokens[who][it], it); it to (cam.at(o, .45f) - p).getDistance() / cam.size(o.y) }.minByOrNull { it.second }?.takeIf { it.second < 1.15f }?.let { tap(it.first) }
            }
        }) {
            val cam = Cam(size.width); val now = clock()
            fx.forEach { if (it.start >= 0) effect(cam, it, (now - it.start) / it.ms.toFloat(), true) }
            // Von hinten nach vorn
            val stand = s.tokens.flatMapIndexed { p, l -> l.mapIndexed { t, pos -> Triple(p, t, LudoMap.at(s.seats[p], pos, t)) } }
                .filter { (p, t) -> !(hop?.by == p && hop.token == t) && !(thrown?.by == p && thrown.token == t) }
            val air = hop?.let { h -> h.from + (h.to - h.from) * hopT() }
            (stand.map { it.third.y to it } + listOfNotNull(air?.let { it.y + .01f to null })).sortedBy { it.first }.forEach { (_, x) ->
                if (x == null) {
                    val t = hopT(); val up = sin(t * PI.toFloat())
                    pawn(cam, air!!, hop!!.high * up, PAINT[s.color(hop.by)], .84f + .34f * up)
                } else {
                    val (p, t, o) = x; val can = p == turn && t in options
                    if (can) {
                        val r = cam.size(o.y) * (.46f + .12f * glow.value); val c = cam.at(o)
                        drawOval(Color.White.copy(alpha = .9f), c - Offset(r, r * Cam.COS), Size(r * 2, r * 2 * Cam.COS), style = Stroke(r * .3f))
                        drawOval(PAINT[s.color(p)], c - Offset(r, r * Cam.COS), Size(r * 2, r * 2 * Cam.COS), style = Stroke(r * .16f))
                    }
                    pawn(cam, o, if (can) .28f * glow.value else 0f, PAINT[s.color(p)])
                }
            }
            thrown?.let { h ->
                val t = thrownT()
                fun ghost(q: Float, alpha: Float) = pawn(cam, h.from + (h.to - h.from) * q, h.high * 4 * q * (1 - q), PAINT[s.color(h.by)], 1f, h.spin * q, alpha)
                for (i in 4 downTo 1) if (t - i * .035f > 0 && t < 1f) ghost(t - i * .035f, .3f / i)
                ghost(t, 1f)
            }
            fx.forEach { f ->
                if (f.start < 0) return@forEach
                val t = (now - f.start) / f.ms.toFloat(); effect(cam, f, t, false)
                if (f.kind == FxKind.BOOM && t in 0f..1f) {
                    val c = cam.at(f.at, 1.4f + t); val z = (t * 6).coerceAtMost(1f) * (1.15f - .15f * (t * 6 - 1).coerceIn(0f, 1f)); val a = ((1 - t) * 3).coerceIn(0f, 1f)
                    val tl = Offset((c.x - word.size.width / 2).coerceIn(0f, maxOf(0f, size.width - word.size.width)), c.y - word.size.height / 2)
                    rotate(-9f, c) { scale(z, c) { drawText(word, Color(0xFF7F1D1D).copy(alpha = a), tl, drawStyle = Stroke(7.dp.toPx(), join = StrokeJoin.Round)); drawText(word, Color(0xFFFDE047).copy(alpha = a), tl, drawStyle = androidx.compose.ui.graphics.drawscope.Fill) } }
                }
            }
        }
    }
}

/** Das leere Brett mit Dicke, Häusern und eingelassenen Feldern. */
private fun DrawScope.plate(cam: Cam, seats: List<Int>, paint: List<Color>, count: Int) {
    fun quad(l: Float, t: Float, r: Float, b: Float, z: Float = 0f) = Path().apply { cam.at(l, t, z).let { moveTo(it.x, it.y) }; listOf(cam.at(r, t, z), cam.at(r, b, z), cam.at(l, b, z)).forEach { lineTo(it.x, it.y) }; close() }
    val u = cam.size(5f); val round = Stroke(u * .5f, join = StrokeJoin.Round)
    // Schatten, Seitenkante, Oberfläche
    quad(-.45f, -.3f, 10.45f, 10.5f, -.95f).let { drawPath(it, Color.Black.copy(alpha = .16f)); drawPath(it, Color.Black.copy(alpha = .16f), style = round) }
    for (z in listOf(-.55f to Color(0xFF5B3716), -.3f to Color(0xFF7A4B20))) quad(-.45f, -.45f, 10.45f, 10.45f, z.first).let { drawPath(it, z.second); drawPath(it, z.second, style = round) }
    val wood = Brush.linearGradient(listOf(Color(0xFFC98B4B), Color(0xFF9A6230)), cam.at(0f, 0f), cam.at(10f, 10f))
    quad(-.45f, -.45f, 10.45f, 10.45f).let { drawPath(it, wood); drawPath(it, wood, style = round) }
    val top = Brush.linearGradient(listOf(Color(0xFFFFF7E6), Color(0xFFEBD7B2)), cam.at(0f, 0f), cam.at(10f, 10f))
    quad(-.35f, -.35f, 10.35f, 10.35f).let { drawPath(it, top); drawPath(it, top, style = Stroke(u * .3f, join = StrokeJoin.Round)) }
    fun disc(o: Offset, r: Float, z: Float, brush: Brush) { val k = cam.size(o.y, z) * r; val c = cam.at(o, z); drawOval(brush, c - Offset(k, k * Cam.COS), Size(k * 2, k * 2 * Cam.COS)) }
    /** Eingelassenes Feld: dunkler Rand oben, heller unten. */
    fun field(o: Offset, r: Float, c: Color, rim: Color) {
        val m = cam.at(o); val k = cam.size(o.y) * r
        disc(o, r + .05f, 0f, Brush.verticalGradient(listOf(lerp(rim, Color.Black, .35f), lerp(rim, Color.White, .55f)), m.y - k, m.y + k))
        disc(o, r - .03f, 0f, Brush.verticalGradient(listOf(lerp(c, Color.Black, .16f), c, lerp(c, Color.White, .3f)), m.y - k, m.y + k))
    }
    for (i in 0..3) {
        val b = LudoMap.base[i]; val l = b.minOf { it.x } - .55f; val t = b.minOf { it.y } - .55f; val r = b.maxOf { it.x } + .55f; val d = b.maxOf { it.y } + .55f
        val edge = Stroke(u * .4f, join = StrokeJoin.Round); val dark = lerp(paint[i], Color.Black, .35f)
        quad(l, t, r, d, 0f).let { drawPath(it, dark); drawPath(it, dark, style = edge) }
        val c = lerp(paint[i], Color.White, .28f); val shine = Brush.linearGradient(listOf(lerp(c, Color.White, .35f), c), cam.at(l, t), cam.at(r, d))
        quad(l, t, r, d, .16f).let { drawPath(it, shine); drawPath(it, shine, style = edge) }
        b.forEachIndexed { n, o -> if (i !in seats || n < count) field(o, .4f, Color.White.copy(alpha = 1f), paint[i]) }
    }
    LudoMap.track.forEachIndexed { i, o -> val start = i % 10 == 0 && i / 10 in seats; field(o, .4f, if (start) lerp(paint[i / 10], Color.White, .15f) else Color(0xFFFFFDF8), if (start) paint[i / 10] else Color(0xFFA08C70)) }
    LudoMap.home.forEachIndexed { i, l -> if (i in seats) l.forEachIndexed { n, o -> if (n < count) field(o, .38f, lerp(paint[i], Color.White, .4f), paint[i]) } }
}

/** Spielfigur mit Licht von links oben. [lift] = Höhe über dem Brett, [tall] = gestreckt/gestaucht, [spin] = Drehung. */
private fun DrawScope.pawn(cam: Cam, o: Offset, lift: Float, color: Color, tall: Float = 1f, spin: Float = 0f, alpha: Float = 1f) {
    if (alpha == 1f) {
        val g = cam.at(o); val k = cam.size(o.y) * (.4f / (1 + lift * .22f))
        drawOval(Color.Black.copy(alpha = .34f / (1 + lift * .5f)), g + Offset(-k * .8f + lift * k * .3f, -k * .45f), Size(k * 2.1f, k * 1.15f))
    }
    val c = cam.size(o.y, lift); val f = cam.at(o, lift); val w = c / tall.coerceAtLeast(.5f).let { kotlin.math.sqrt(it) }; val h = c * tall
    val light = lerp(color, Color.White, .5f).copy(alpha = alpha); val main = color.copy(alpha = alpha); val dark = lerp(color, Color.Black, .45f).copy(alpha = alpha)
    val side = Brush.horizontalGradient(0f to main, .3f to light, .6f to main, 1f to dark, startX = f.x - w * .34f, endX = f.x + w * .34f)
    rotate(spin, f - Offset(0f, h * .5f)) {
        // Fuß, Kegel, Kragen, Kopf
        drawOval(dark, f + Offset(-w * .34f, -h * .1f), Size(w * .68f, h * .3f))
        drawOval(side, f + Offset(-w * .34f, -h * .17f), Size(w * .68f, h * .3f))
        drawPath(Path().apply {
            moveTo(f.x - w * .28f, f.y - h * .04f); quadraticTo(f.x - w * .1f, f.y - h * .2f, f.x - w * .09f, f.y - h * .6f)
            lineTo(f.x + w * .09f, f.y - h * .6f); quadraticTo(f.x + w * .1f, f.y - h * .2f, f.x + w * .28f, f.y - h * .04f)
            quadraticTo(f.x, f.y + h * .1f, f.x - w * .28f, f.y - h * .04f); close()
        }, side)
        drawOval(dark, f + Offset(-w * .17f, -h * .62f), Size(w * .34f, h * .13f)); drawOval(side, f + Offset(-w * .17f, -h * .65f), Size(w * .34f, h * .13f))
        val head = f - Offset(0f, h * .78f); val r = w * .21f
        drawCircle(Brush.radialGradient(0f to lerp(color, Color.White, .75f).copy(alpha = alpha), .35f to main, 1f to dark, center = head - Offset(r * .35f, r * .4f), radius = r * 1.6f), r, head)
        drawCircle(Color.White.copy(alpha = .75f * alpha), r * .2f, head - Offset(r * .38f, r * .42f))
    }
}

/** Staub, Aufprall, Sterne. [under] = Teil, der auf dem Brett liegt (unter den Figuren). */
private fun DrawScope.effect(cam: Cam, f: Fx, t: Float, under: Boolean) {
    if (t !in 0f..1f) return
    val u = cam.size(f.at.y); val c = cam.at(f.at); val out = 1 - (1 - t) * (1 - t); val r = Random(f.seed)
    fun ring(k: Float, w: Float, color: Color) = drawOval(color, c - Offset(u * k, u * k * Cam.COS), Size(u * k * 2, u * k * 2 * Cam.COS), style = Stroke(u * w))
    fun star(at: Offset, s: Float, turn: Float, color: Color) = drawPath(Path().apply { for (i in 0..9) { val a = turn + i * PI.toFloat() / 5; val q = if (i % 2 == 0) s else s * .45f; if (i == 0) moveTo(at.x + cos(a) * q, at.y + sin(a) * q) else lineTo(at.x + cos(a) * q, at.y + sin(a) * q) }; close() }, color)
    when (f.kind) {
        FxKind.DUST -> if (under) {
            ring(.4f + .3f * out, .07f * (1 - t), Color(0xFF8B6B43).copy(alpha = .5f * (1 - t)))
            repeat(7) { val a = r.nextFloat() * 6.28f; val d = .4f + .4f * out; drawCircle(Color(0xFFD6C3A0).copy(alpha = .8f * (1 - t)), u * (.06f + .06f * r.nextFloat()) * (1 + t), cam.at(f.at + Offset(cos(a) * d, sin(a) * d), .12f * out)) }
        }
        FxKind.BOOM -> if (under) {
            drawOval(Brush.radialGradient(listOf(Color(0xFFFFF3B0).copy(alpha = 1 - t), Color(0xFFFB923C).copy(alpha = .6f * (1 - t)), Color.Transparent), c, u * (.6f + 1.6f * out)), c - Offset(u * 2.3f, u * 2.3f), Size(u * 4.6f, u * 4.6f))
            ring(.4f + 2.2f * out, .22f * (1 - t), f.color.copy(alpha = 1 - t)); ring(.3f + 1.5f * out, .14f * (1 - t), Color.White.copy(alpha = 1 - t))
        } else repeat(22) { i ->
            val a = r.nextFloat() * 6.28f; val d = (1f + 2f * r.nextFloat()) * out; val z = (3f + 3f * r.nextFloat()) * t * (1 - t) * 1.6f
            val p = cam.at(f.at + Offset(cos(a) * d, sin(a) * d), z); val q = u * (.09f + .1f * r.nextFloat()) * (1 - t * .6f); val k = listOf(f.color, Color(0xFFFDE047), Color.White, Color(0xFFFB923C))[i % 4].copy(alpha = ((1 - t) * 2).coerceAtMost(1f))
            if (i % 3 == 0) star(p, q * 1.7f, t * 8 + i, k) else drawCircle(k, q, p)
        }
        FxKind.STARS -> if (under) {
            ring(.4f + 1.1f * out, .14f * (1 - t), Color(0xFFFACC15).copy(alpha = 1 - t))
        } else repeat(16) { i ->
            val a = i / 16f * 6.28f + r.nextFloat() * .4f; val d = (.3f + 1f * r.nextFloat()) * out; val z = (1.5f + 2.2f * r.nextFloat()) * out
            star(cam.at(f.at + Offset(cos(a) * d, sin(a) * d), z), u * (.12f + .12f * r.nextFloat()) * (1 - t * .5f), t * 5 + i, (if (i % 3 == 0) f.color else Color(0xFFFACC15)).copy(alpha = ((1 - t) * 2).coerceAtMost(1f)))
        }
    }
}
