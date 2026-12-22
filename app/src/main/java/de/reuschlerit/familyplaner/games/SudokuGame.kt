package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay

// ============================================================================
// 0.17.0: Sudoku. Alle lösen gleichzeitig. Feld antippen, dann Zahl. Falsche Zahl: kurz rot, zählt als Fehler.
// Gespeichert wird gebündelt (alle 5 richtigen Zahlen, nach 15 s Pause, beim Verlassen und beim Lösen),
// damit sich gleichzeitige Speicherungen mehrerer Personen kaum in die Quere kommen.
// ============================================================================

@Composable
fun SudokuGame(ctx: GameCtx) {
    val g = ctx.g
    val st = g.sudoku ?: return
    val me = ctx.myId
    val context = LocalContext.current
    val playing = me != null && me in g.players && me !in st.done && !g.finished
    val serverBoard = me?.let { st.boards[it] } ?: st.puzzle
    var board by remember(ctx.item.id) { mutableStateOf(serverBoard) }
    var errors by remember(ctx.item.id) { mutableIntStateOf(me?.let { st.errors[it] } ?: 0) }
    var unsaved by remember(ctx.item.id) { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(-1) }
    var wrong by remember { mutableStateOf<Pair<Int, Char>?>(null) }
    val startedAt = remember(ctx.item.id) { me?.let { st.started[it] } ?: System.currentTimeMillis() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(playing) { while (playing) { now = System.currentTimeMillis(); delay(1000) } }

    // Stand vom Server (anderes Gerät) übernehmen, ohne eigene Eingaben zu verlieren
    LaunchedEffect(serverBoard) { board = String(CharArray(81) { i -> if (board[i] != '0') board[i] else serverBoard[i] }) }

    fun save() {
        if (me == null) return
        val b = board; val e = errors
        val secs = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        unsaved = 0
        ctx.move { cur -> Sudoku.update(cur, me, b, e, secs, ctx.name(me), startedAt)?.copy(lastBy = me) }
    }
    // Beim ersten Öffnen Startzeit merken; nach einer Pause oder beim Verlassen speichern
    LaunchedEffect(ctx.item.id) { if (playing && me !in st.started) save() }
    LaunchedEffect(unsaved) { if (unsaved > 0) { delay(15_000); save() } }
    DisposableEffect(ctx.item.id) { onDispose { if (unsaved > 0) save() } }
    LaunchedEffect(wrong) { if (wrong != null) { delay(900); wrong = null } }

    fun enter(d: Char) {
        if (!playing || sel !in 0 until 81 || board[sel] != '0') return
        if (st.solution[sel] == d) {
            board = board.substring(0, sel) + d + board.substring(sel + 1)
            unsaved++
            Haptics.tap(context)
            if (board == st.solution || unsaved >= 5) save()
        } else {
            wrong = sel to d; errors++
            Haptics.error(context)
        }
    }

    val secs = if (me != null && me in st.done) st.done[me]!! else ((now - startedAt) / 1000).toInt()
    val selDigit = board.getOrNull(sel)?.takeIf { it != '0' }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Fortschritt aller
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            g.players.forEach { p ->
                val pct = (if (p == me) board.count { it != '0' } else Sudoku.progress(st, p).let { n -> n + 0 }) * 100 / 81
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(ctx, p, 26.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(if (p == me) "Du" else ctx.name(p), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(6.dp))
                        Text(st.done[p]?.let { "✓ ${time(it)} · ${g.score(p)} P." } ?: "$pct %", style = MaterialTheme.typography.labelMedium,
                            color = if (p in st.done) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⏱ ${time(secs)}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Fehler: $errors · ${g.level.label}", color = if (errors > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        g.lastMove?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        // Spielfeld
        val line = MaterialTheme.colorScheme.onSurface
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until 9) Row(Modifier.weight(1f)) {
                    for (c in 0 until 9) {
                        val i = r * 9 + c
                        val ch = board[i]
                        val given = st.puzzle[i] != '0'
                        val related = sel >= 0 && (Sudoku.row(sel) == r || Sudoku.col(sel) == c || Sudoku.box(sel) == Sudoku.box(i))
                        val same = selDigit != null && ch == selDigit
                        val bg = when {
                            i == sel -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            same -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            related -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            else -> Color.Transparent
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().background(bg).border(0.5.dp, line.copy(alpha = 0.2f)).clickable { sel = i },
                            contentAlignment = Alignment.Center) {
                            val w = wrong
                            when {
                                w != null && w.first == i -> Text("${w.second}", color = MaterialTheme.colorScheme.error, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                ch != '0' -> Text("$ch", fontSize = 22.sp, fontWeight = if (given) FontWeight.Black else FontWeight.Medium,
                                    color = if (given) line else MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            // Dicke Linien um die 3×3-Blöcke
            Canvas(Modifier.matchParentSize()) {
                val step = size.width / 3f; val w = 2.5.dp.toPx()
                for (k in 0..3) {
                    drawLine(line, Offset(k * step, 0f), Offset(k * step, size.height), w)
                    drawLine(line, Offset(0f, k * step), Offset(size.width, k * step), w)
                }
            }
        }

        // Zahlenfeld (mit Anzahl, wie oft die Zahl noch fehlt)
        if (playing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (d in '1'..'9') {
                val left = 9 - board.count { it == d }
                Surface(onClick = { enter(d) }, enabled = left > 0, shape = RoundedCornerShape(10.dp),
                    color = if (left > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f).height(58.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("$d", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(if (left > 0) "$left" else "✓", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        when {
            me != null && me in st.done -> Text("🎉 Gelöst in ${time(st.done[me]!!)} mit ${st.errors[me] ?: 0} Fehlern!", fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium)
            playing -> Text("Feld antippen, dann die Zahl. Jede Zahl kommt in jeder Zeile, Spalte und jedem 3×3-Block genau einmal vor.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(40.dp))
    }
}

private fun time(s: Int) = "%d:%02d".format(s / 60, s % 60)
