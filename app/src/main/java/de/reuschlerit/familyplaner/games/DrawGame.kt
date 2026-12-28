package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate

// ============================================================================
// 0.25.0: Malen & Raten. Quadratisches Blatt (Koordinaten 0 bis 1000), damit das Bild überall gleich aussieht.
// ============================================================================

/** Farbe 0 ist das Papier (Radiergummi). */
private val PALETTE = listOf(Color.White, Color(0xFF111827), Color(0xFFDC2626), Color(0xFFF97316), Color(0xFFFACC15), Color(0xFF16A34A),
    Color(0xFF38BDF8), Color(0xFF1D4ED8), Color(0xFF9333EA), Color(0xFF92400E))
private val COLOR_NAMES = listOf("Radiergummi", "Schwarz", "Rot", "Orange", "Gelb", "Grün", "Hellblau", "Blau", "Lila", "Braun")
private val WIDTHS = listOf(8, 20, 45)

/** Angefangene Bilder und Startzeiten bleiben beim Drehen und beim Verlassen des Spiels erhalten. */
private object DrawMemory {
    val strokes = HashMap<String, SnapshotStateList<DrawStroke>>()
    val since = HashMap<String, Long>()
    val watched = HashSet<String>()
}

@Composable
fun DrawGame(ctx: GameCtx) {
    val g = ctx.g
    val s = g.draw ?: return
    val turnKey = Draw.turnKey(g)
    val key = ctx.item.id + turnKey
    val painter = g.current == ctx.myId
    val busy by ctx.vm.drawBusy.collectAsState()
    val live by ctx.vm.drawLive.collectAsState()
    fun act(kind: DrawActionKind, text: String = "", seconds: Int = 0, strokes: List<DrawStroke> = emptyList()) =
        ctx.vm.draw(ctx.item.id, DrawAction(kind, turnKey, text, seconds, strokes))

    when {
        g.finished || s.word == null -> Waiting(ctx, s, painter, busy) { act(DrawActionKind.CHOOSE, it) }
        painter && !s.done -> {
            val strokes = remember(key) { DrawMemory.strokes.getOrPut(key) { mutableStateListOf() } }
            LaunchedEffect(key) { if (strokes.isEmpty()) ctx.vm.fetchDrawLive(ctx.item.id)?.takeIf { it.turnKey == turnKey && strokes.isEmpty() }?.let { strokes += it.strokes } }
            val current = remember(key) { mutableStateListOf<Int>() }
            var color by remember { mutableIntStateOf(1) }
            var width by remember { mutableIntStateOf(WIDTHS[1]) }
            var clear by remember { mutableStateOf(false) }
            LaunchedEffect(key) {
                snapshotFlow { strokes.toList() + if (current.size >= 2) listOf(DrawStroke(color, width, current.toList())) else emptyList() }
                    .conflate().collect { ctx.vm.sendDrawLive(DrawLive(ctx.item.id, turnKey, it)); delay(250) }
            }
            // Alle haben es schon beim Zusehen erraten (oder aufgegeben): Bild von selbst abgeben
            val allDone = Draw.guessers(g).all { it in s.solved || it in s.gaveUp }
            LaunchedEffect(allDone, strokes.size) { if (allDone && strokes.isNotEmpty() && current.isEmpty()) { delay(1200); act(DrawActionKind.FINISH, strokes = strokes.toList()) } }
            val points = strokes.sumOf { it.p.size } / 2
            val full = points >= Draw.MAX_POINTS - 50 || strokes.size >= Draw.MAX_STROKES
            DrawPanes(ctx, head = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Male:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(s.word!!, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    }
                    Button(onClick = { act(DrawActionKind.FINISH, strokes = strokes.toList()) }, enabled = strokes.isNotEmpty() && !busy) { Text("✅ Fertig") }
                }
            }, sheet = { mod ->
                DrawingSheet(mod, strokes, current, color, width, enabled = !full && !busy)
            }, tools = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PALETTE.forEachIndexed { i, c ->
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(c).border(if (color == i) 3.dp else 1.dp, if (color == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable(onClickLabel = COLOR_NAMES[i]) { color = i }, contentAlignment = Alignment.Center) { if (i == 0) Text("🧽", fontSize = 18.sp) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    WIDTHS.forEachIndexed { i, w ->
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(if (width == w) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(onClickLabel = listOf("Dünn", "Mittel", "Dick")[i]) { width = w }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size((6 + i * 8).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { strokes.removeLastOrNull2() }, enabled = strokes.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Undo, "Letzten Strich zurücknehmen") }
                    IconButton(onClick = { clear = true }, enabled = strokes.isNotEmpty()) { Icon(Icons.Default.DeleteOutline, "Alles löschen") }
                }
                if (full) Text("Das Blatt ist voll – bitte abgeben oder etwas zurücknehmen.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Guesses(ctx, s)
            })
            if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("Bild löschen?") }, text = { Text("Du fängst mit einem leeren Blatt neu an.") },
                confirmButton = { TextButton(onClick = { clear = false; strokes.clear() }) { Text("Löschen") } }, dismissButton = { TextButton(onClick = { clear = false }) { Text("Abbrechen") } })
        }
        else -> {
            // Raten – oder als malende Person auf die anderen warten
            LaunchedEffect(key, s.done) { if (!s.done) ctx.vm.fetchDrawLive(ctx.item.id) }
            val now = live?.takeIf { it.gameId == ctx.item.id && it.turnKey == turnKey }?.strokes.orEmpty()
            val shown = if (s.done) s.strokes else now
            LaunchedEffect(key, shown.isNotEmpty()) {
                if (shown.isNotEmpty()) { DrawMemory.since.getOrPut(key) { System.currentTimeMillis() }; if (!s.done) DrawMemory.watched += key }
            }
            var replay by remember(key) { mutableIntStateOf(if (painter || key in DrawMemory.watched) 0 else 1) }
            var guess by remember(key) { mutableStateOf("") }
            var confirm by remember { mutableStateOf<DrawActionKind?>(null) }
            val canGuess = Draw.canAct(g, ctx.myId) && !painter && shown.isNotEmpty()
            fun send() {
                if (guess.isBlank() || busy || !canGuess) return
                act(DrawActionKind.GUESS, guess, ((System.currentTimeMillis() - (DrawMemory.since[key] ?: System.currentTimeMillis())) / 1000).toInt())
                guess = ""
            }
            val context = LocalContext.current
            val misses = s.guesses.count { it.by == ctx.myId && !it.ok }
            var seen by remember(key) { mutableIntStateOf(misses) }
            LaunchedEffect(misses) { if (misses > seen) Haptics.error(context); seen = misses }
            LaunchedEffect(ctx.myId in s.solved) { if (ctx.myId in s.solved) Haptics.success(context) }
            DrawPanes(ctx, head = {
                Text(when {
                    painter -> "Dein Bild ist fertig: ${s.word}"
                    ctx.myId in s.solved -> "🎉 Richtig: ${s.word}! (+${s.solved[ctx.myId]})"
                    ctx.myId in s.gaveUp -> "Es war: ${s.word}"
                    shown.isEmpty() -> "🎨 ${ctx.name(g.current)} fängt gleich an zu malen …"
                    !s.done -> "🎨 ${ctx.name(g.current)} malt gerade – rate schon mit!"
                    else -> "Was hat ${ctx.name(g.current)} gemalt?"
                }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (canGuess) Text(Draw.blanks(s.word!!) + "   (${s.word!!.count { it.isLetter() }} Buchstaben)", style = MaterialTheme.typography.titleMedium)
            }, sheet = { mod -> Picture(shown, mod, if (s.done && replay > 0) key + replay else null) }, tools = {
                if (canGuess) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(guess, { guess = it.take(40) }, Modifier.weight(1f), label = { Text("Was ist das?") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }))
                    FilledIconButton(onClick = ::send, enabled = guess.isNotBlank() && !busy) { Icon(Icons.AutoMirrored.Filled.Send, "Raten") }
                }
                // Mit offener Tastatur nur das Nötigste, damit das Bild groß bleibt
                val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0 && !ctx.wide
                Guesses(ctx, s, if (typing) 1 else 5)
                if (!typing) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.done) TextButton(onClick = { replay++ }) { Text("▶ Noch einmal ansehen") }
                    if (canGuess) TextButton(onClick = { confirm = DrawActionKind.GIVE_UP }) { Text("Aufgeben") }
                    if (painter) TextButton(onClick = { confirm = DrawActionKind.NEXT }, enabled = !busy) { Text("Auflösen und weiter") }
                }
                if (!typing) Progress(ctx, s)
            })
            confirm?.let { k ->
                AlertDialog(onDismissRequest = { confirm = null },
                    title = { Text(if (k == DrawActionKind.NEXT) "Jetzt auflösen?" else "Aufgeben?") },
                    text = { Text(if (k == DrawActionKind.NEXT) "Wer noch nicht geraten hat, bekommt für dieses Bild keine Punkte. Danach malt die nächste Person." else "Du siehst dann das Wort, bekommst aber keine Punkte.") },
                    confirmButton = { TextButton(onClick = { confirm = null; act(k) }) { Text(if (k == DrawActionKind.NEXT) "Auflösen" else "Aufgeben") } },
                    dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } })
            }
        }
    }
}

private fun SnapshotStateList<DrawStroke>.removeLastOrNull2() { if (isNotEmpty()) removeAt(lastIndex) }

/** Hoch: Kopf, Blatt so groß wie möglich, Werkzeuge. Quer: links das Blatt, rechts der Rest. Das Blatt lässt sich nicht wegscrollen. */
@Composable
private fun DrawPanes(ctx: GameCtx, head: @Composable ColumnScope.() -> Unit, sheet: @Composable (Modifier) -> Unit, tools: @Composable ColumnScope.() -> Unit) {
    val sheetNow by rememberUpdatedState(sheet); val toolsNow by rememberUpdatedState(tools)
    val paper = remember { movableContentOf<Modifier> { m -> sheetNow(m) } }
    val rest = remember { movableContentWithReceiverOf<ColumnScope> { toolsNow() } }
    if (ctx.wide) Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)) { paper(Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f).fillMaxHeight().imePadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { head(); rest() }
    } else Column(Modifier.fillMaxSize().imePadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val side = minOf(maxWidth, maxHeight)
            paper(Modifier.size(side))
        }
        Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { rest() }
    }
}

/** Wort aussuchen, auf die malende Person warten oder Endstand – dazu die Auflösung des letzten Bildes. */
@Composable
private fun Waiting(ctx: GameCtx, s: DrawState, painter: Boolean, busy: Boolean, onChoose: (String) -> Unit) {
    val g = ctx.g
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TurnBanner(ctx)
        if (!g.finished && painter) {
            Text("Such dir ein Wort aus und male es. Bitte keine Buchstaben oder Zahlen malen!", style = MaterialTheme.typography.bodyMedium)
            s.offer.forEach { w ->
                Button(onClick = { onChoose(w) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(w, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
            }
        } else if (!g.finished) Text("${ctx.name(g.current)} sucht sich gerade ein Wort aus. Sobald gemalt wird, siehst du das Bild hier entstehen.", style = MaterialTheme.typography.bodyMedium)
        s.last?.let { p ->
            Text("Letztes Bild von ${ctx.name(p.by)}: ${p.word}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Picture(p.strokes, Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).align(Alignment.CenterHorizontally), null)
            Text(if (p.solvedBy.isEmpty()) "Niemand hat es erraten." else "Erraten von: " + p.solvedBy.joinToString { ctx.name(it) }, style = MaterialTheme.typography.bodyMedium)
        }
        Scoreboard(ctx)
        if (!g.finished) Text("Runde ${g.round} von ${g.rounds} – in jeder Runde malt jede Person einmal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Guesses(ctx: GameCtx, s: DrawState, max: Int = 5) {
    s.guesses.takeLast(max).reversed().forEach { q ->
        Text(if (q.ok) "✅ ${ctx.name(q.by)} hat es erraten!" else "${ctx.name(q.by)}: ${q.text}" + if (q.near) "  – fast richtig!" else "", style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (q.ok) FontWeight.Bold else null, color = if (q.ok) Color(0xFF16A34A) else if (q.near) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Progress(ctx: GameCtx, s: DrawState) {
    val open = Draw.guessers(ctx.g).filter { it !in s.solved && it !in s.gaveUp && it != ctx.myId }
    if (open.isNotEmpty()) Text("Es rät noch: " + open.joinToString { ctx.name(it) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ============================================================ Blatt

private fun DrawScope.stroke(s: DrawStroke, points: Int = s.p.size / 2) = strokeOf(s.c, s.w, s.p, points)

private fun DrawScope.strokeOf(c: Int, w: Int, p: List<Int>, points: Int) {
    val k = size.width / 1000f
    val color = PALETTE.getOrElse(c) { Color.Black }
    if (points <= 0) return
    if (points == 1) { drawCircle(color, w * k / 2, Offset(p[0] * k, p[1] * k)); return }
    val path = Path().apply {
        moveTo(p[0] * k, p[1] * k)
        // Weiche Linie: Kurve jeweils bis zur Mitte zwischen zwei Punkten
        for (i in 1 until points) {
            val x0 = p[2 * i - 2] * k; val y0 = p[2 * i - 1] * k; val x = p[2 * i] * k; val y = p[2 * i + 1] * k
            quadraticTo(x0, y0, (x0 + x) / 2, (y0 + y) / 2)
        }
        lineTo(p[2 * points - 2] * k, p[2 * points - 1] * k)
    }
    drawPath(path, color, style = Stroke(w * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun Modifier.paper() = clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(16.dp))

/** Bild ansehen. [film]: Schlüssel, um die Entstehung als Film abzuspielen; null = gleich fertig. */
@Composable
private fun Picture(strokes: List<DrawStroke>, modifier: Modifier, film: String?) {
    val total = strokes.sumOf { it.p.size / 2 }
    val progress = if (film != null) rememberTimeProgress(film, (total * 14).coerceIn(1_500, 9_000)).value else 1f
    Canvas(modifier.paper()) {
        var left = if (progress >= 1f) total else (total * progress).toInt()
        for (s in strokes) { val n = s.p.size / 2; stroke(s, minOf(n, left)); left -= n; if (left <= 0) break }
    }
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun DrawingSheet(modifier: Modifier, strokes: SnapshotStateList<DrawStroke>, current: SnapshotStateList<Int>, color: Int, width: Int, enabled: Boolean) {
    val c by rememberUpdatedState(color); val w by rememberUpdatedState(width); val on by rememberUpdatedState(enabled)
    Box(modifier.paper().pointerInput(strokes) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!on) return@awaitEachGesture
            down.consume()
            fun add(o: Offset, force: Boolean = false) {
                val x = (o.x / size.width * 1000).toInt().coerceIn(0, 1000); val y = (o.y / size.height * 1000).toInt().coerceIn(0, 1000)
                val n = current.size
                if (n >= 2 && !force) { val dx = x - current[n - 2]; val dy = y - current[n - 1]; if (dx * dx + dy * dy < 64) return }
                if (n < 1_200) current.addAll(listOf(x, y))
            }
            current.clear(); add(down.position, true)
            try {
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    ch.historical.forEach { add(it.position) }
                    add(ch.position); ch.consume()
                    if (!ch.pressed) break
                }
            } finally {
                if (current.isNotEmpty()) strokes += DrawStroke(c, w, current.toList())
                current.clear()
            }
        }
    }) {
        // Fertige Striche getrennt vom laufenden zeichnen, damit nicht bei jeder Bewegung alles neu entsteht
        Canvas(Modifier.fillMaxSize()) { strokes.forEach { stroke(it) } }
        Canvas(Modifier.fillMaxSize()) { if (current.size >= 2) strokeOf(c, w, current, current.size / 2) }
    }
}
