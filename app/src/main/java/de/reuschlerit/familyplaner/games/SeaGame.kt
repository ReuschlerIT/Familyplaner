package de.reuschlerit.familyplaner.games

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay

// ============================================================================
// 0.25.0: Schatzsuche auf See. Groß das Meer, um das es gerade geht; das andere klein darunter.
// ============================================================================

@Composable
fun SeaGame(ctx: GameCtx) {
    val g = ctx.g
    val s = g.sea ?: return
    // Eltern dürfen zusehen, sehen dabei aber keine Verstecke
    val seat = g.players.indexOf(ctx.myId)
    val me = seat.coerceAtLeast(0)
    if (!g.finished && s.placing) {
        if (ctx.myTurn) PlaceShips(ctx, me) else GamePanes(ctx, { TurnBanner(ctx) }, { m ->
            SeaBoard(s.size, s.fields[me], own = seat >= 0, reveal = false, modifier = m.aspectRatio(1f))
        }, { Text("${ctx.name(g.current)} versteckt gerade Schiffe und Truhen.", style = MaterialTheme.typography.bodyMedium) })
        return
    }
    val foe = 1 - me
    val context = LocalContext.current
    var shown by remember(ctx.item.id) { mutableStateOf(s) }
    var shownMoves by remember(ctx.item.id) { mutableIntStateOf(g.moves) }
    var last by remember(ctx.item.id) { mutableStateOf<SeaAction?>(null) }
    var watching by remember(ctx.item.id) { mutableStateOf(false) }
    LaunchedEffect(g.moves, s) {
        // Den letzten Zug Schritt für Schritt zeigen (auch die Züge des Computers)
        if (g.moves == shownMoves + 1 && !shown.placing) for (a in s.log) {
            val mine = a.by == seat
            if (!mine) { watching = true; delay(700) }
            val next = Sea.step(shown, a)?.first ?: break
            val before = shown
            shown = next; last = a
            val f = next.fields[1 - a.by]; val news = f.shots - before.fields[1 - a.by].shots.toSet()
            if (news.any { it in f.shipCells || it in f.chests }) Haptics.success(context) else if (mine) Haptics.tap(context)
            if (mine && s.log.size > 1) delay(500)
        }
        if (watching) delay(900)
        shown = s; shownMoves = g.moves; watching = false
    }
    var tool by remember(ctx.item.id) { mutableStateOf(SeaTool.SHOT) }
    val my = shown.fields[me]
    LaunchedEffect(my.scopes, my.salvos) { if ((tool == SeaTool.SCOPE && my.scopes == 0) || (tool == SeaTool.SALVO && my.salvos == 0)) tool = SeaTool.SHOT }
    val ready = ctx.myTurn && shown == s && shownMoves == g.moves && !watching && !ctx.item.pending
    fun tap(cell: Int) {
        if (!ready) return
        val a = SeaAction(me, cell, tool)
        val (after, again) = Sea.step(s, a) ?: return
        val cpu = Board.cpuIndex(g)
        val all = listOf(a) + if (cpu >= 0 && !again && !after.fields[cpu].allSunk) Sea.cpuTurn(after, cpu, g.level) else emptyList()
        tool = SeaTool.SHOT
        ctx.move { cur -> if (cur.moves != g.moves) null else Sea.play(cur, all) { ctx.name(it) } }
    }
    val ownBig = !g.finished && seat >= 0 && (watching || (!ctx.myTurn && shownMoves == g.moves))
    val foeName = ctx.name(g.players[foe])
    val foeSea: @Composable (Modifier, Boolean) -> Unit = { m, big ->
        SeaBoard(s.size, shown.fields[foe], own = false, reveal = g.finished, modifier = m, last = last?.takeIf { it.by == me }, onTap = if (big && ready) ::tap else null)
    }
    val ownSea: @Composable (Modifier) -> Unit = { m -> SeaBoard(s.size, my, own = seat >= 0, reveal = g.finished, modifier = m, last = last?.takeIf { it.by == foe }) }
    val foeOf = if (g.players[foe] == Board.CPU) "des Computers" else "von $foeName"
    GamePanes(ctx, top = {
        // Immer genau eine Zeile, damit das Spielfeld beim Tippen nicht springt
        if (g.finished) TurnBanner(ctx) else Text(if (shownMoves == g.moves) g.lastMove.orEmpty() else if (watching) "$foeName sucht …" else "", style = MaterialTheme.typography.bodyMedium, minLines = 1, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        ScoreChips(ctx) { p -> val i = g.players.indexOf(p); "${shown.fields[1 - i].ships.count { shown.fields[1 - i].sunk(it) }}/${s.fields[1 - i].ships.size} Schiffe · ${Sea.chestsFound(shown, i)} 💰" }
        Text(if (ownBig) "🛡️ Dein Meer – $foeName sucht" else if (seat < 0) "🌊 Meer $foeOf" else if (g.finished) "🔎 Meer $foeOf" else "🔎 Meer $foeOf – hier suchst du", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }, main = { m -> m.aspectRatio(1f).let { if (ownBig) ownSea(it) else foeSea(it, true) } }, bottom = {
        if (!g.finished && seat >= 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SeaTool.entries.forEach { t ->
                    val n = when (t) { SeaTool.SHOT -> 1; SeaTool.SCOPE -> my.scopes; SeaTool.SALVO -> my.salvos }
                    FilterChip(tool == t, onClick = { tool = t }, enabled = n > 0 && ready, label = { Text(t.label + if (t != SeaTool.SHOT) " ($n)" else "") }, leadingIcon = { Text(t.emoji) })
                }
            }
        }
        // Kleines Meer neben den Hinweisen, damit alles ohne Scrollen zu sehen ist
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Modifier.weight(1f).aspectRatio(1f).let { if (ownBig) foeSea(it, false) else ownSea(it) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (ownBig) "🔎 Meer $foeOf" else if (seat < 0) "🌊 Meer von ${ctx.name(g.players[me])}" else "🛡️ Dein Meer", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (!g.finished && seat >= 0) {
                    Text("Noch zu finden:\n" + shown.fields[foe].let { f -> f.ships.filter { !f.sunk(it) }.joinToString("  ") { "■".repeat(it.size) } }, style = MaterialTheme.typography.bodyMedium)
                    Text(when {
                        ctx.item.pending -> "Zug wird übertragen …"
                        !ctx.myTurn -> "$foeName ist am Zug."
                        tool == SeaTool.SCOPE -> "Fernrohr: Tippe auf die Mitte von 3 × 3 Feldern. Danach bist du weiter dran."
                        tool == SeaTool.SALVO -> "Salve: untersucht das Feld und seine vier Nachbarn auf einmal."
                        else -> "Tippe im großen Meer auf ein Feld. Bei einem Treffer oder einer Truhe bist du noch einmal dran."
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    })
    if (!Board.hasCpu(g)) YourTurnFlash(ctx.myTurn && (shownMoves == g.moves || s.log.lastOrNull()?.by == seat), Modifier.fillMaxSize())
}

/** Eigene Schiffe und Truhen verstecken: antippen, dann das Zielfeld; noch einmal antippen dreht. */
@Composable
private fun PlaceShips(ctx: GameCtx, me: Int) {
    val g = ctx.g; val n = g.sea!!.size
    val context = LocalContext.current
    var field by remember(ctx.item.id) { mutableStateOf(Sea.randomField(g.level)) }
    var sel by remember(ctx.item.id) { mutableIntStateOf(-1) }   // 0.. = Schiff, 100.. = Truhe
    var busy by remember(g.moves) { mutableStateOf(false) }
    fun use(f: SeaField) { if (Sea.validField(g.level, f)) { field = f; Haptics.tap(context) } else { Haptics.error(context); de.reuschlerit.familyplaner.ui.components.Feedback.show("Hier ist kein Platz. Schiffe dürfen sich nicht berühren.") } }
    fun moveShip(i: Int, cell: Int, vertical: Boolean) {
        val len = field.ships[i].size
        // Ragt es über den Rand, so weit wie nötig zurückschieben
        val x = cell % n; val y = cell / n
        val c = if (vertical) minOf(y, n - len) * n + x else y * n + minOf(x, n - len)
        use(field.copy(ships = field.ships.mapIndexed { j, s -> if (j == i) Sea.ship(n, c, len, vertical)!! else s }))
    }
    fun tap(cell: Int) {
        val ship = field.ships.indexOfFirst { cell in it }; val chest = field.chests.indexOf(cell)
        when {
            ship >= 0 && ship == sel -> field.ships[ship].let { s -> moveShip(ship, s[0], vertical = s[1] == s[0] + 1) }
            ship >= 0 -> sel = ship
            chest >= 0 -> sel = if (sel == 100 + chest) -1 else 100 + chest
            sel in field.ships.indices -> moveShip(sel, cell, vertical = field.ships[sel].let { it[1] != it[0] + 1 })
            sel >= 100 -> use(field.copy(chests = field.chests.mapIndexed { j, c -> if (j == sel - 100) cell else c }))
        }
    }
    GamePanes(ctx, top = {
        Text("🚢 Verstecke deine Schiffe und Truhen", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Antippen wählt aus, noch einmal antippen dreht das Schiff. Dann auf ein freies Feld tippen, um es dorthin zu setzen.", style = MaterialTheme.typography.bodyMedium)
    }, main = { m ->
        SeaBoard(n, field, own = true, reveal = false, modifier = m.aspectRatio(1f), selected = if (sel >= 100) setOf(field.chests[sel - 100]) else field.ships.getOrNull(sel)?.toSet().orEmpty(), onTap = ::tap)
    }, bottom = {
        OutlinedButton(onClick = { sel = -1; field = Sea.randomField(g.level) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("🔀 Neu mischen") }
        Button(onClick = {
            busy = true
            val id = ctx.myId ?: return@Button
            ctx.move { cur -> if (cur.moves != g.moves) null else Sea.place(cur, id, field, ctx.name(id)) }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("✅ So verstecken", fontWeight = FontWeight.Bold) }
        if (Board.hasCpu(g)) Text("Computer: ${g.level.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    })
}

// ============================================================ Spielfeld

/** [own]: eigene Schiffe und Truhen zeigen. [reveal]: am Ende alles aufdecken. */
@Composable
private fun SeaBoard(n: Int, f: SeaField, own: Boolean, reveal: Boolean, modifier: Modifier, selected: Set<Int> = emptySet(), last: SeaAction? = null, onTap: ((Int) -> Unit)? = null) {
    val tm = rememberTextMeasurer(64)
    val tap by rememberUpdatedState(onTap)
    Canvas(
        modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFF0369A1), Color(0xFF1E3A8A)))).pointerInput(n) {
            detectTapGestures { p ->
                val x = (p.x / size.width * n).toInt().coerceIn(0, n - 1); val y = (p.y / size.height * n).toInt().coerceIn(0, n - 1)
                tap?.invoke(y * n + x)
            }
        },
    ) {
        val c = size.width / n
        val open = f.shots.toSet(); val seen = f.spotted.toSet(); val cells = f.shipCells
        fun at(i: Int) = Offset(i % n * c, i / n * c)
        for (i in 0 until n * n) {
            val o = at(i)
            val color = when (i) { in open -> Color(0xFF7DD3FC); in seen -> Color(0xFF38BDF8).copy(alpha = .55f); else -> Color.White.copy(alpha = if ((i % n + i / n) % 2 == 0) .07f else .02f) }
            drawRect(color, o, Size(c, c))
        }
        for (i in 1 until n) {
            drawLine(Color.White.copy(alpha = .22f), Offset(i * c, 0f), Offset(i * c, size.height), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = .22f), Offset(0f, i * c), Offset(size.width, i * c), 1.dp.toPx())
        }
        f.ships.forEach { ship ->
            val sunk = f.sunk(ship)
            if (own || sunk || reveal) ship(at(ship.first()), at(ship.last()), c, if (sunk) Color(0xFF475569) else Color(0xFFE2E8F0), if (own || sunk) 1f else .5f, ship.any { it in selected })
            else ship.forEach { i -> if (i in open) drawRoundRect(Color(0xFFF1F5F9), at(i) + Offset(c * .14f, c * .14f), Size(c * .72f, c * .72f), CornerRadius(c * .16f))
                else if (i in seen) drawRoundRect(Color.White, at(i) + Offset(c * .22f, c * .22f), Size(c * .56f, c * .56f), CornerRadius(c * .14f), style = Stroke(c * .07f)) }
            ship.forEach { i -> if (i in open) emoji(tm, if (sunk) "✖️" else "💥", at(i), c, if (sunk) .42f else .55f) }
        }
        f.chests.forEach { i ->
            if (i in selected) drawRect(Color(0xFFFACC15), at(i), Size(c, c), style = Stroke(c * .08f))
            if (own || i in open || i in seen || reveal) emoji(tm, "💰", at(i), c, .58f, if (i in open || own || reveal) 1f else .65f)
            if (own && i in open) drawLine(Color(0xFFDC2626), at(i) + Offset(c * .2f, c * .8f), at(i) + Offset(c * .8f, c * .2f), c * .08f, StrokeCap.Round)
        }
        for (i in open + seen) if (i !in cells && i !in f.chests) drawCircle(Color(0xFF0C4A6E).copy(alpha = if (i in open) .55f else .35f), c * .09f, at(i) + Offset(c / 2, c / 2))
        last?.let { a -> drawRect(Color(0xFFFACC15), at(a.cell), Size(c, c), style = Stroke(c * .07f)) }
    }
}

private fun DrawScope.ship(a: Offset, b: Offset, c: Float, color: Color, alpha: Float, selected: Boolean) {
    val pad = c * .12f
    val sz = Size(b.x - a.x + c - 2 * pad, b.y - a.y + c - 2 * pad)
    val r = CornerRadius(minOf(sz.width, sz.height) / 2)
    drawRoundRect(color, a + Offset(pad, pad), sz, r, alpha = alpha)
    drawRoundRect(if (selected) Color(0xFFFACC15) else Color(0xFF334155), a + Offset(pad, pad), sz, r, style = Stroke(if (selected) c * .09f else c * .04f), alpha = alpha)
    val n = Math.round((maxOf(sz.width, sz.height) + 2 * pad) / c).coerceAtLeast(1)
    repeat(n) { i -> drawCircle(Color(0xFF64748B), c * .1f, a + Offset(c / 2 + if (b.x > a.x) i * c else 0f, c / 2 + if (b.y > a.y) i * c else 0f), alpha = alpha) }
}

private fun DrawScope.emoji(tm: TextMeasurer, text: String, o: Offset, c: Float, scale: Float, alpha: Float = 1f) {
    val l = tm.measure(text, TextStyle(fontSize = (c * scale).toSp()), softWrap = false)
    drawText(l, topLeft = o + Offset((c - l.size.width) / 2, (c - l.size.height) / 2), alpha = alpha)
}
