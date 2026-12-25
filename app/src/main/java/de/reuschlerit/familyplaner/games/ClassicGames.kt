package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// 0.16.3: Mühle und Dame. Antippen: eigenen Stein wählen, dann Ziel; bei einer Mühle danach den Stein zum Wegnehmen.
// Bei Dame tippt man die Sprünge einzeln an, bis der Zug vollständig ist. Der Computer rechnet im Hintergrund.
// ============================================================================

private val WHITE = Color(0xFFF5F5F4)
private val BLACK = Color(0xFF1F2937)
private val GOLD = Color(0xFFF59E0B)
private val HINT = Color(0xFF22C55E)
private val TAKE = Color(0xFFEF4444)
private val LAST = Color(0xFF3B82F6)

@Composable
fun ClassicGame(ctx: GameCtx) {
    val g = ctx.g
    val b = g.board ?: return
    val kind = g.kind
    val scope = rememberCoroutineScope()
    var busy by remember(g.moves) { mutableStateOf(false) }
    var sel by remember(g.moves) { mutableStateOf(emptyList<Int>()) }
    val canPlay = ctx.myTurn && !b.over && !busy && b.toMove == g.turn
    val legal = remember(g.moves) { if (b.over) emptyList() else Classic.legal(kind, b) }
    // Züge, die zum bisher Angetippten passen
    val fitting = legal.filter { it.path.size >= sel.size && it.path.subList(0, sel.size) == sel }
    val takeMode = sel.isNotEmpty() && fitting.any { it.path == sel && it.take != null }

    fun send(m: ClassicMove) {
        busy = true
        scope.launch {
            val after = Classic.apply(kind, b, m)
            val cpu = if (Board.hasCpu(g) && !after.over) withContext(Dispatchers.Default) { Classic.cpuMove(kind, after, g.level) } else null
            ctx.move { cur -> if (cur.moves != g.moves) null else Classic.play(cur, m, cpu) { ctx.name(it) }?.copy(lastBy = ctx.myId) }
        }
    }

    fun tap(cell: Int) {
        if (!canPlay) return
        if (takeMode) {
            fitting.firstOrNull { it.path == sel && it.take == cell }?.let(::send)
                ?: run { if (cell == sel.last()) sel = emptyList() }   // eigenen Stein noch einmal antippen = zurücknehmen
            return
        }
        val next = sel + cell
        val opts = legal.filter { it.path.size >= next.size && it.path.subList(0, next.size) == next }
        when {
            opts.isEmpty() -> {
                // Anderen eigenen Stein wählen oder neu anfangen
                sel = if (legal.any { it.path.size > 1 && it.path[0] == cell }) listOf(cell) else emptyList()
            }
            opts.any { it.path == next && it.take == null } && opts.none { it.path.size > next.size } -> send(opts.first { it.path == next && it.take == null })
            opts.all { it.path == next } -> sel = next   // jetzt Stein zum Wegnehmen wählen
            else -> sel = next
        }
    }

    fun nextRound() {
        busy = true
        scope.launch {
            val starter = 1 - b.starter
            val cpu = if (Board.hasCpu(g) && g.players[starter] == Board.CPU)
                withContext(Dispatchers.Default) { Classic.cpuMove(kind, Classic.create(kind, starter), g.level) } else null
            ctx.move { cur -> if (cur.moves != g.moves) null else Classic.nextRound(cur, cpu)?.copy(lastBy = ctx.myId) }
        }
    }

    // Ziele und wegnehmbare Steine hervorheben
    val targets = if (takeMode || !canPlay) emptySet() else fitting.filter { it.path.size > sel.size }.map { it.path[sel.size] }.toSet()
    val takeable = if (takeMode) fitting.mapNotNull { it.take }.toSet() else emptySet()
    // Spieler 1 sieht das Damebrett von seiner Seite
    val flip = kind == GameKind.CHECKERS && g.players.indexOf(ctx.myId) == 1

    // 0.21.0: Mühle geschlossen → der eigene Stein liegt schon am neuen Platz, erst dann wird der gegnerische Stein gewählt
    val shown = if (takeMode && kind == GameKind.MILL) b.copy(
        cells = b.cells.toMutableList().also { c -> if (sel.size == 2) c[sel[0]] = -1; c[sel.last()] = b.toMove },
        hand = if (sel.size == 1) b.hand.mapIndexed { i, n -> if (i == b.toMove) n - 1 else n } else b.hand,
    ) else b

    GamePanes(ctx, top = { TurnBanner(ctx); ClassicVersus(ctx) }, main = { mod ->
        if (kind == GameKind.MILL) MillBoard(shown, if (takeMode) sel.takeLast(1) else sel, targets, takeable, mod.aspectRatio(1f), ::tap)
        else CheckersBoard(b, sel, targets, flip, mod.aspectRatio(1f), ::tap)
    }, bottom = {
        if (kind == GameKind.MILL) MillHands(shown)
        when {
            b.over && !g.finished && ctx.myTurn -> Button(onClick = ::nextRound, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("▶  Runde ${g.round + 1} von ${g.rounds} starten")
            }
            b.over && !g.finished -> Text("Warte auf ${ctx.name(g.current)} – die nächste Runde beginnt gleich.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            busy && Board.hasCpu(g) -> Text("🤖 Der Computer überlegt …", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            canPlay -> Text(hint(kind, b, sel, takeMode), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            (if (Board.hasCpu(g)) "Computer: ${g.level.label} · " else "") + "Runde ${g.round} von ${g.rounds}" +
                (if (b.draws > 0) " · ${b.draws}× unentschieden" else "") + if (b.quiet >= 30 && !b.over) " · noch ${Classic.QUIET_DRAW - b.quiet} Züge bis Remis" else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    })
}

private fun hint(kind: GameKind, b: BoardState, sel: List<Int>, takeMode: Boolean): String = when {
    takeMode -> "Mühle! Tippe einen rot markierten Stein an, um ihn wegzunehmen. (Deinen neuen Stein antippen = zurücknehmen.)"
    kind == GameKind.MILL && b.hand.getOrElse(b.toMove) { 0 } > 0 -> "Tippe auf einen freien Punkt, um einen Stein zu setzen."
    sel.isEmpty() -> "Tippe auf einen eigenen Stein, dann auf ein grün markiertes Ziel."
    kind == GameKind.CHECKERS && sel.size > 1 -> "Weiterspringen: tippe auf das nächste grüne Feld."
    else -> "Tippe auf ein grün markiertes Ziel (oder einen anderen eigenen Stein)."
}

@Composable
private fun ClassicVersus(ctx: GameCtx) {
    val g = ctx.g
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        g.players.forEachIndexed { i, p ->
            if (i == 1) Text("${g.score(g.players[0])} : ${g.score(g.players[1])}", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp))
            val active = !g.finished && g.board?.over == false && g.turn == i
            Surface(shape = RoundedCornerShape(50), color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 28.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(if (p == ctx.myId) "Du" else ctx.name(p), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(16.dp).clip(CircleShape).background(if (i == 0) WHITE else BLACK).border(1.dp, Color.Gray, CircleShape))
                }
            }
        }
    }
}

/** Steine, die noch gesetzt werden (Mühle). */
@Composable
private fun MillHands(b: BoardState) {
    if (b.hand.sum() == 0) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(0, 1).forEach { who ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(b.hand.getOrElse(who) { 0 }) { Box(Modifier.size(12.dp).clip(CircleShape).background(if (who == 0) WHITE else BLACK).border(1.dp, Color.Gray, CircleShape)) }
            }
        }
    }
}

private fun DrawScope.stone(center: Offset, r: Float, who: Int, king: Boolean = false) {
    drawCircle(Color.Black.copy(alpha = 0.25f), r, center + Offset(2f, 3f))
    drawCircle(if (who == 0) WHITE else BLACK, r, center)
    drawCircle(if (who == 0) Color(0xFFD6D3D1) else Color(0xFF4B5563), r * 0.7f, center, style = Stroke(r * 0.1f))
    if (king) { drawCircle(GOLD, r * 0.38f, center); drawCircle(Color.White.copy(alpha = 0.6f), r * 0.38f, center, style = Stroke(r * 0.08f)) }
}

@Composable
private fun MillBoard(b: BoardState, sel: List<Int>, targets: Set<Int>, takeable: Set<Int>, modifier: Modifier, onTap: (Int) -> Unit) {
    val pulse = rememberInfiniteTransition(label = "p").animateFloat(0.6f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a").value
    val wood = Color(0xFFE7C9A0)
    val line = Color(0xFF6B4423)
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).background(wood).pointerInput(b, sel, targets, takeable) {
        detectTapGestures { p ->
            val step = size.width / 8f
            val hit = (0 until 24).minByOrNull { i -> val (x, y) = Classic.millXY(i); (Offset((x + 1) * step, (y + 1) * step) - p).getDistance() }
            if (hit != null) { val (x, y) = Classic.millXY(hit); if ((Offset((x + 1) * step, (y + 1) * step) - p).getDistance() < step * 0.7f) onTap(hit) }
        }
    }) {
        val step = size.width / 8f
        fun at(i: Int) = Classic.millXY(i).let { (x, y) -> Offset((x + 1) * step, (y + 1) * step) }
        val w = 4.dp.toPx()
        for (ring in 0..2) for (k in 0 until 8) drawLine(line, at(ring * 8 + k), at(ring * 8 + (k + 1) % 8), w)
        for (k in listOf(1, 3, 5, 7)) drawLine(line, at(k), at(16 + k), w)
        val r = step * 0.36f
        for (i in 0 until 24) {
            val c = at(i)
            drawCircle(line, 5.dp.toPx(), c)
            if (i in b.path || i in b.cpuPath || i == b.take || i == b.cpuTake) drawCircle(LAST.copy(alpha = 0.35f), r * 1.15f, c)
            val v = b.cells[i]
            if (v >= 0) stone(c, r, v)
            if (i in sel) drawCircle(GOLD, r * 1.1f, c, style = Stroke(4.dp.toPx()))
            if (i in targets) drawCircle(HINT.copy(alpha = pulse), r * 0.4f, c)
            if (i in takeable) drawCircle(TAKE.copy(alpha = pulse), r * 1.1f, c, style = Stroke(5.dp.toPx()))
        }
    }
}

@Composable
private fun CheckersBoard(b: BoardState, sel: List<Int>, targets: Set<Int>, flip: Boolean, modifier: Modifier, onTap: (Int) -> Unit) {
    val pulse = rememberInfiniteTransition(label = "p").animateFloat(0.6f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a").value
    val light = Color(0xFFF0D9B5); val dark = Color(0xFFB58863)
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).pointerInput(b, sel, targets, flip) {
        detectTapGestures { p ->
            val cs = size.width / 8f
            val c = (p.x / cs).toInt().coerceIn(0, 7); val r = (p.y / cs).toInt().coerceIn(0, 7)
            val i = r * 8 + c
            onTap(if (flip) 63 - i else i)
        }
    }) {
        val cs = size.width / 8f
        for (d in 0 until 64) {
            val i = if (flip) 63 - d else d
            val o = Offset(d % 8 * cs, d / 8 * cs)
            drawRect(if ((i / 8 + i % 8) % 2 == 0) light else dark, o, Size(cs, cs))
            if (i in b.path || i in b.cpuPath) drawRect(LAST.copy(alpha = 0.35f), o, Size(cs, cs))
            val center = o + Offset(cs / 2, cs / 2)
            val v = b.cells[i]
            if (v >= 0) stone(center, cs * 0.38f, v % 2, v >= 2)
            if (i in sel) drawRect(GOLD, o, Size(cs, cs), style = Stroke(4.dp.toPx()))
            if (i in targets) drawCircle(HINT.copy(alpha = pulse), cs * 0.16f, center)
        }
    }
}
