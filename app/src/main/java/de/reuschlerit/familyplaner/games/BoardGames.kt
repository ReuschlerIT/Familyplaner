package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import kotlinx.coroutines.delay

// ============================================================================
// Tic-Tac-Toe und Vier in einer Reihe: Spielfelder mit Animationen.
// Die Animationen laufen nach echter Zeit (auch wenn am Handy Animationen aus sind).
// ============================================================================

private val P0 = Color(0xFFEF4444)
private val P1 = Color(0xFFFACC15)
private val X_COLOR = Color(0xFFEF4444)
private val O_COLOR = Color(0xFF3B82F6)

/** Avatar, auch für den Computer-Gegner. */
@Composable
fun PlayerAvatar(ctx: GameCtx, id: String, size: Dp) {
    if (id == Board.CPU) Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Text("🤖", fontSize = (size.value * 0.55f).sp)
    } else MemberAvatar(ctx.member(id), size)
}

@Composable
fun BoardGame(ctx: GameCtx) {
    val g = ctx.g
    val b = g.board ?: return
    val ttt = g.kind == GameKind.TICTACTOE
    var busy by remember(g.moves) { mutableStateOf(false) }
    val canPlay = ctx.myTurn && !b.over && !busy
    val cpuIdx = Board.cpuIndex(g)

    fun playAt(cell: Int) {
        if (!canPlay || cell !in Board.legal(g.kind, b)) return
        busy = true
        ctx.move { cur ->
            val cb = cur.board ?: return@move null
            if (cur.moves != g.moves) return@move null
            val after = Board.place(cur.kind, cb, cell, cur.turn)
            val cpuCell = if (Board.hasCpu(cur) && !after.over) Board.cpuMove(cur.kind, after, cpuIdx, cur.level) else null
            Board.play(cur, cell, cpuCell) { ctx.name(it) }?.copy(lastBy = ctx.myId)
        }
    }

    fun nextRound() {
        busy = true
        ctx.move { cur ->
            val cb = cur.board ?: return@move null
            val starter = 1 - cb.starter
            val cpuCell = if (Board.hasCpu(cur) && cur.players[starter] == Board.CPU) Board.cpuMove(cur.kind, Board.create(cur.kind, starter), starter, cur.level) else null
            Board.nextRound(cur, cpuCell)?.copy(lastBy = ctx.myId)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TurnBanner(ctx)
        Versus(ctx, ttt)
        val boardMod = Modifier.fillMaxWidth().aspectRatio(b.cols / b.rows.toFloat() * if (ttt) 1f else 0.95f)
        if (ttt) TicTacToeBoard(b, g.moves, canPlay, boardMod, ::playAt) else ConnectFourBoard(b, g.moves, canPlay, boardMod, ::playAt)
        when {
            b.over && !g.finished && ctx.myTurn -> Button(onClick = ::nextRound, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("▶  Runde ${g.round + 1} von ${g.rounds} starten")
            }
            b.over && !g.finished -> Text("Warte auf ${ctx.name(g.current)} – die nächste Runde beginnt gleich.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            canPlay -> Text(if (ttt) "Tippe auf ein freies Feld." else "Tippe auf eine Spalte – der Stein fällt nach unten.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            if (Board.hasCpu(g)) "Computer: ${g.level.label} · Runde ${g.round} von ${g.rounds}" + if (b.draws > 0) " · ${b.draws}× unentschieden" else ""
            else "Runde ${g.round} von ${g.rounds}" + if (b.draws > 0) " · ${b.draws}× unentschieden" else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(40.dp))
    }
}

/** „Lena 2 : 1 Mama“ mit Spielfarbe. */
@Composable
private fun Versus(ctx: GameCtx, ttt: Boolean) {
    val g = ctx.g
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        g.players.forEachIndexed { i, p ->
            if (i == 1) {
                val s0 by animateIntAsState(g.score(g.players[0]), label = "s0")
                val s1 by animateIntAsState(g.score(g.players[1]), label = "s1")
                Text("$s0 : $s1", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp))
            }
            val active = !g.finished && g.board?.over == false && g.turn == i
            Surface(shape = RoundedCornerShape(50), color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (active) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 28.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(if (p == ctx.myId) "Du" else ctx.name(p), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    if (ttt) Text(if (i == 0) "✕" else "◯", color = if (i == 0) X_COLOR else O_COLOR, fontWeight = FontWeight.Black)
                    else Box(Modifier.size(16.dp).clip(CircleShape).background(if (i == 0) P0 else P1))
                }
            }
        }
    }
}

/** Zeitpunkt (ms), ab dem der Zug des Computers erscheint – erst eigener Stein, dann kurz „überlegen“. */
private const val CPU_DELAY = 650

@Composable
private fun TicTacToeBoard(b: BoardState, moves: Int, canPlay: Boolean, modifier: Modifier, onTap: (Int) -> Unit) {
    val t by rememberTimeProgress(moves, 1600)
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val cellColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val win = Color(0xFF22C55E)
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).pointerInput(canPlay, b) {
        detectTapGestures { p ->
            val c = (p.x / (size.width / 3f)).toInt().coerceIn(0, 2)
            val r = (p.y / (size.height / 3f)).toInt().coerceIn(0, 2)
            onTap(r * 3 + c)
        }
    }) {
        val cw = size.width / 3f
        val ch = size.height / 3f
        val gap = 6.dp.toPx()
        for (i in 0 until 9) {
            val o = Offset(i % 3 * cw + gap, i / 3 * ch + gap)
            drawRoundRect(cellColor, o, Size(cw - gap * 2, ch - gap * 2), CornerRadius(16.dp.toPx()))
        }
        val total = 1600f
        b.cells.forEachIndexed { i, v ->
            if (v < 0) return@forEachIndexed
            // Neue Zeichen werden „gemalt“, der Computer-Zug kommt etwas später.
            val startMs = when (i) { b.last -> 0f; b.lastCpu -> CPU_DELAY.toFloat(); else -> -1f }
            val p = if (startMs < 0) 1f else ((t * total - startMs) / 450f).coerceIn(0f, 1f)
            if (p <= 0f) return@forEachIndexed
            val cx = i % 3 * cw + cw / 2; val cy = i / 3 * ch + ch / 2
            val rad = minOf(cw, ch) * 0.28f
            val w = 10.dp.toPx()
            if (v == 0) {
                val a = (p * 2f).coerceAtMost(1f); val bb = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
                drawLine(X_COLOR, Offset(cx - rad, cy - rad), Offset(cx - rad + 2 * rad * a, cy - rad + 2 * rad * a), w, StrokeCap.Round)
                if (bb > 0f) drawLine(X_COLOR, Offset(cx + rad, cy - rad), Offset(cx + rad - 2 * rad * bb, cy - rad + 2 * rad * bb), w, StrokeCap.Round)
            } else {
                drawArc(O_COLOR, -90f, 360f * p, false, Offset(cx - rad, cy - rad), Size(rad * 2, rad * 2), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        if (b.line.size >= 3) {
            val endMs = if (b.lastCpu != null && b.lastCpu in b.line) CPU_DELAY + 450f else 450f
            val p = ((t * total - endMs) / 400f).coerceIn(0f, 1f)
            if (p > 0f) {
                val a = b.line.first(); val z = b.line.last()
                val s = Offset(a % 3 * cw + cw / 2, a / 3 * ch + ch / 2); val e = Offset(z % 3 * cw + cw / 2, z / 3 * ch + ch / 2)
                drawLine(win.copy(alpha = 0.85f), s, s + (e - s) * p, 14.dp.toPx(), StrokeCap.Round)
            }
        }
        // Raster
        for (k in 1..2) {
            drawLine(lineColor, Offset(k * cw, gap), Offset(k * cw, size.height - gap), 2f)
            drawLine(lineColor, Offset(gap, k * ch), Offset(size.width - gap, k * ch), 2f)
        }
    }
}

@Composable
private fun ConnectFourBoard(b: BoardState, moves: Int, canPlay: Boolean, modifier: Modifier, onTap: (Int) -> Unit) {
    val t by rememberTimeProgress(moves, 1800)
    val pulse = rememberInfiniteTransition(label = "win").animateFloat(0.75f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "p").value
    // Kleiner Pfeil über der Spalte, die man antippt
    var hover by remember { mutableIntStateOf(-1) }
    LaunchedEffect(hover) { if (hover >= 0) { delay(700); hover = -1 } }
    val frame = Brush.verticalGradient(listOf(Color(0xFF4F46E5), Color(0xFF3730A3)))
    val hole = MaterialTheme.colorScheme.surface
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(22.dp)) {
            repeat(b.cols) { c ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (canPlay && Board.dropCell(b, c) != null) Text(if (hover == c) "⬇️" else "▾", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                }
            }
        }
        Canvas(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(frame).pointerInput(canPlay, b) {
            detectTapGestures { p ->
                val c = (p.x / (size.width / b.cols.toFloat())).toInt().coerceIn(0, b.cols - 1)
                hover = c
                Board.dropCell(b, c)?.let(onTap)
            }
        }) {
            val cw = size.width / b.cols
            val ch = size.height / b.rows
            val r = minOf(cw, ch) * 0.38f
            val total = 1800f
            // Löcher
            for (row in 0 until b.rows) for (col in 0 until b.cols) {
                drawCircle(hole, r, Offset(col * cw + cw / 2, row * ch + ch / 2))
                drawCircle(Color.Black.copy(alpha = 0.18f), r, Offset(col * cw + cw / 2, row * ch + ch / 2), style = Stroke(3f))
            }
            b.cells.forEachIndexed { i, v ->
                if (v < 0) return@forEachIndexed
                val col = i % b.cols; val row = i / b.cols
                val target = row * ch + ch / 2
                val startMs = when (i) { b.last -> 0f; b.lastCpu -> CPU_DELAY.toFloat(); else -> -1f }
                val fall = 260f + row * 55f
                val p = if (startMs < 0) 1f else ((t * total - startMs) / fall).coerceIn(0f, 1f)
                if (startMs >= 0 && t * total < startMs) return@forEachIndexed
                // Fallen mit kleinem Abprall am Ende
                val eased = if (p < 0.8f) (p / 0.8f).let { it * it } else 1f - 0.08f * kotlin.math.sin((p - 0.8f) / 0.2f * Math.PI).toFloat()
                val y = -ch / 2 + (target + ch / 2) * eased
                val color = if (v == 0) P0 else P1
                val center = Offset(col * cw + cw / 2, y)
                val inLine = i in b.line
                val rr = if (inLine && p >= 1f) r * (0.9f + 0.1f * pulse) else r
                drawCircle(color, rr, center)
                drawCircle(Color.White.copy(alpha = 0.35f), rr * 0.62f, center, style = Stroke(rr * 0.12f))
                if (inLine && p >= 1f) drawCircle(Color.White, rr + 4f, center, style = Stroke(5f * pulse))
            }
        }
    }
}
