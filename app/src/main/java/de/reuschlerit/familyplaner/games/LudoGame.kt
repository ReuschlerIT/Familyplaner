package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.*
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay
import kotlin.random.Random

// ============================================================================
// 0.26.0: „Raus mit dir!“. Jeder Zug (auch der des Computers) wird Feld für Feld gezeigt.
// ============================================================================

private val SEAT = listOf(Color(0xFFE11D48), Color(0xFF2563EB), Color(0xFFF59E0B), Color(0xFF16A34A))
private val SEAT_EMOJI = listOf("🔴", "🔵", "🟡", "🟢")

/** Felder auf einem Raster von 11 × 11; jede Farbe ist die vorherige um 90° gedreht. */
private object LudoMap {
    private fun rot(o: Offset, n: Int): Offset { var p = o; repeat(n) { p = Offset(10 - p.y, p.x) }; return p }
    private val leg = listOf(0 to 4, 1 to 4, 2 to 4, 3 to 4, 4 to 4, 4 to 3, 4 to 2, 4 to 1, 4 to 0, 5 to 0).map { (x, y) -> Offset(x.toFloat(), y.toFloat()) }
    val track = List(Ludo.TRACK) { rot(leg[it % 10], it / 10) }
    val home = List(4) { s -> List(4) { rot(Offset(it + 1f, 5f), s) } }
    val base = List(4) { s -> listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1).map { (x, y) -> rot(Offset(.6f + x * 1.1f, .6f + y * 1.1f), s) } }
    fun at(seat: Int, pos: Int, token: Int) = if (pos < 0) base[seat][token] else if (pos < Ludo.TRACK) track[(seat * 10 + pos) % Ludo.TRACK] else home[seat][pos - Ludo.TRACK]
}

@Composable
fun LudoGame(ctx: GameCtx) {
    val g = ctx.g; val s = g.ludo ?: return
    val id = ctx.item.id; val context = LocalContext.current
    var shown by remember(id) { mutableStateOf(s) }
    var shownMoves by remember(id) { mutableIntStateOf(g.moves) }
    var face by remember(id) { mutableIntStateOf(if (s.die > 0) s.die else s.log.lastOrNull()?.die ?: 6) }
    var roller by remember(id) { mutableStateOf<Int?>(null) }
    var moving by remember(id) { mutableStateOf<Pair<Int, Int>?>(null) }
    val where = remember(id) { Animatable(Offset.Zero, Offset.VectorConverter) }
    LaunchedEffect(g.moves, s) {
        if (g.moves == shownMoves + 1 && s.log.isNotEmpty()) {
            var turn = s.log.first().by
            for (a in s.log) {
                val (next, nt) = Ludo.step(shown, turn, a, g.level) ?: break
                if (a.token < 0) {
                    roller = a.by
                    repeat(8) { face = Random.nextInt(1, 7); delay(55) }
                    face = a.die; Haptics.tap(context); delay(if (next.die == 0) 750 else 350)
                } else {
                    val seat = s.seats[a.by]; val from = shown.tokens[a.by][a.token]; val to = next.tokens[a.by][a.token]
                    where.snapTo(LudoMap.at(seat, from, a.token)); moving = a.by to a.token
                    for (p in (if (from < 0) 0..0 else from + 1..to)) where.animateTo(LudoMap.at(seat, p, a.token), tween(if (from < 0) 300 else 130))
                    if (next.kicks != shown.kicks || to >= Ludo.TRACK) Haptics.success(context)
                }
                shown = next; moving = null; turn = nt
                if (a.token >= 0) delay(250)
            }
        }
        shown = s; shownMoves = g.moves; moving = null; roller = null
        if (s.die > 0) face = s.die
    }
    val seat = g.players.indexOf(ctx.myId)
    val ready = ctx.myTurn && shownMoves == g.moves && roller == null && moving == null && !ctx.item.pending
    val options = if (ready && s.die > 0) Ludo.options(s, g.turn, s.die, g.level) else emptyList()
    fun act(a: LudoStep) { if (ready) ctx.move { cur -> if (cur.moves != g.moves) null else Ludo.act(cur, a) { ctx.name(it) } } }
    fun roll() { if (ready && s.die == 0) act(LudoStep(g.turn, Random.nextInt(1, 7))) }

    GamePanes(ctx, top = {
        if (g.finished && shownMoves == g.moves) TurnBanner(ctx)
        ScoreChips(ctx) { p -> val i = g.players.indexOf(p); "${SEAT_EMOJI[s.seats[i]]} ${Ludo.home(shown, i)}/${s.tokens[i].size} im Ziel" }
    }, main = { m -> LudoBoard(shown, options, g.turn, moving, where.value, m.aspectRatio(1f)) { t -> act(LudoStep(g.turn, s.die, t)) } }, bottom = {
        val who = roller ?: g.turn
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LudoDie(face, SEAT[s.seats[who]], ready && s.die == 0, ::roll)
            Column(Modifier.weight(1f)) {
                Text(when {
                    g.finished && shownMoves == g.moves -> "Geschafft!"
                    roller != null && roller != seat -> "${ctx.name(g.players[roller!!])} ist am Zug …"
                    roller != null || moving != null -> " "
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
    })
    if (!Board.hasCpu(g)) YourTurnFlash(ctx.myTurn && shownMoves == g.moves && roller == null, Modifier.fillMaxSize())
}

@Composable
private fun LudoDie(face: Int, color: Color, active: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "die").animateFloat(1f, if (active) 1.08f else 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p")
    Surface(onClick = onClick, enabled = active, shape = RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 4.dp, border = androidx.compose.foundation.BorderStroke(3.dp, color),
        modifier = Modifier.size(76.dp * pulse).semantics { contentDescription = "Würfel $face" }) {
        Canvas(Modifier.fillMaxSize().padding(13.dp)) {
            val dots = when (face) { 1 -> listOf(4); 2 -> listOf(0, 8); 3 -> listOf(0, 4, 8); 4 -> listOf(0, 2, 6, 8); 5 -> listOf(0, 2, 4, 6, 8); else -> listOf(0, 2, 3, 5, 6, 8) }
            dots.forEach { drawCircle(Color(0xFF111827), size.width * .11f, Offset((it % 3 * .4f + .1f) * size.width, (it / 3 * .4f + .1f) * size.height)) }
        }
    }
}

@Composable
private fun LudoBoard(s: LudoState, options: List<Int>, turn: Int, moving: Pair<Int, Int>?, at: Offset, modifier: Modifier, onTap: (Int) -> Unit) {
    val opts by rememberUpdatedState(options); val tap by rememberUpdatedState(onTap); val st by rememberUpdatedState(s); val who by rememberUpdatedState(turn)
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(.35f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "g")
    Canvas(modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFFF5E9D3)).semantics { contentDescription = "Spielfeld" }.pointerInput(Unit) {
        detectTapGestures { p ->
            val c = size.width / 11.6f
            opts.map { it to (LudoMap.at(st.seats[who], st.tokens[who][it], it) + Offset(.8f, .8f)) * c }.minByOrNull { (it.second - p).getDistance() }
                ?.takeIf { (it.second - p).getDistance() < c * 1.1f }?.let { tap(it.first) }
        }
    }) {
        val c = size.width / 11.6f
        fun mid(o: Offset) = (o + Offset(.8f, .8f)) * c
        // Häuser in den Ecken
        for (i in 0..3) {
            val o = mid(LudoMap.base[i][0]); val e = mid(LudoMap.base[i][3])
            val tl = Offset(minOf(o.x, e.x) - c * .8f, minOf(o.y, e.y) - c * .8f)
            val used = i in s.seats
            drawRoundRect(SEAT[i].copy(alpha = if (used) .28f else .1f), tl, Size(c * 2.7f, c * 2.7f), CornerRadius(c * .7f))
            LudoMap.base[i].forEachIndexed { t, b -> if (!used || t < s.tokens[s.seats.indexOf(i)].size) { drawCircle(Color.White.copy(alpha = if (used) 1f else .5f), c * .4f, mid(b)); drawCircle(SEAT[i].copy(alpha = if (used) .8f else .3f), c * .4f, mid(b), style = Stroke(c * .06f)) } }
        }
        LudoMap.track.forEachIndexed { i, o ->
            val start = i % 10 == 0
            drawCircle(if (start) SEAT[i / 10].copy(alpha = .75f) else Color.White, c * .43f, mid(o)); drawCircle(Color(0xFF78716C), c * .43f, mid(o), style = Stroke(c * .045f))
        }
        LudoMap.home.forEachIndexed { i, l -> l.forEachIndexed { t, o -> if (i !in s.seats || t < s.tokens[s.seats.indexOf(i)].size) { drawCircle(SEAT[i].copy(alpha = .35f), c * .4f, mid(o)); drawCircle(SEAT[i], c * .4f, mid(o), style = Stroke(c * .06f)) } } }
        s.tokens.forEachIndexed { p, l -> l.forEachIndexed { t, pos ->
            if (moving != p to t) {
                val o = mid(LudoMap.at(s.seats[p], pos, t))
                if (p == turn && t in options) drawCircle(Color(0xFF111827).copy(alpha = glow), c * .5f, o, style = Stroke(c * .1f))
                pawn(o, c, SEAT[s.seats[p]])
            }
        } }
        moving?.let { (p, _) -> pawn(mid(at) - Offset(0f, c * .18f), c * 1.12f, SEAT[s.seats[p]]) }
    }
}

/** Spielfigur: Schatten, Körper, Kopf. */
private fun DrawScope.pawn(o: Offset, c: Float, color: Color) {
    drawOval(Color.Black.copy(alpha = .22f), o + Offset(-c * .27f, c * .14f), Size(c * .54f, c * .2f))
    val body = androidx.compose.ui.graphics.Path().apply { moveTo(o.x - c * .26f, o.y + c * .24f); quadraticTo(o.x - c * .05f, o.y, o.x - c * .08f, o.y - c * .2f); lineTo(o.x + c * .08f, o.y - c * .2f); quadraticTo(o.x + c * .05f, o.y, o.x + c * .26f, o.y + c * .24f); close() }
    drawPath(body, color); drawPath(body, Color.Black.copy(alpha = .35f), style = Stroke(c * .03f))
    drawCircle(color, c * .17f, o - Offset(0f, c * .24f)); drawCircle(Color.Black.copy(alpha = .35f), c * .17f, o - Offset(0f, c * .24f), style = Stroke(c * .03f))
    drawCircle(Color.White.copy(alpha = .55f), c * .05f, o - Offset(c * .06f, c * .3f))
}
