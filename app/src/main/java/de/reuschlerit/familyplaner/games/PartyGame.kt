package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ============================================================================
// 0.26.0: Rundenspiele, die alle gleichzeitig spielen: Stadt, Land, Fluss · Wortsuche · Labyrinth-Rennen · Schätz-Duell ·
// Entweder – Oder. Ablauf: Los → spielen → warten → (Antworten prüfen) → Auflösung → nächste Runde.
// ============================================================================

/** Angefangene Eingaben: bleiben erhalten, wenn man das Spiel kurz verlässt oder das Handy dreht. */
private class PartyDraft {
    var start by mutableLongStateOf(0L)
    var started by mutableStateOf(false)
    /** „Los!“ wurde hier getippt: Dann zählt die Uhr dieses Geräts, nicht die des Servers. */
    var here = false
    val answers = mutableStateMapOf<Int, String>()
    val words: SnapshotStateList<String> = mutableStateListOf()
    val picks: SnapshotStateList<String> = mutableStateListOf()
    var path by mutableStateOf("")
    var number by mutableStateOf("")
    /** Hinweis (Geheimwort) oder getippte Antwort (Foto-Rätsel). */
    var text by mutableStateOf("")
    /** Fertig gespielt; bleibt die Verbindung weg, lässt sich die Abgabe wiederholen. */
    var ready by mutableStateOf<List<String>?>(null)
    var ms = 0L
}

private object PartyMemory {
    val drafts = HashMap<String, PartyDraft>()
    /** Schon angesehene Auflösung je Spiel. */
    val seen = mutableStateMapOf<String, Int>()
}

private fun clock(ms: Long) = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d".format(it / 60, it % 60) }
private fun exact(ms: Long) = "%d:%04.1f".format(java.util.Locale.GERMANY, ms / 60_000, ms % 60_000 / 1000.0)
/** Zahl in deutscher Schreibweise, höchstens zwei Nachkommastellen. */
private fun num(v: Double, year: Boolean = false): String = java.text.NumberFormat.getInstance(java.util.Locale.GERMANY).apply { maximumFractionDigits = 2; isGroupingUsed = !year }.format(v)
private fun isYear(q: PartyQuestion) = q.q.startsWith("In welchem Jahr")

@Composable
fun PartyGame(ctx: GameCtx) {
    val g = ctx.g; val s = g.party ?: return
    val id = ctx.item.id; val me = ctx.myId; val key = Party.key(g)
    val busy by ctx.vm.drawBusy.collectAsState()
    val draft = PartyMemory.drafts.getOrPut("$id-$key-${s.now.seed}") { PartyDraft() }
    // Nach einem Neustart der App läuft die Zeit seit dem Start weiter
    LaunchedEffect(draft, s.now.started[me]) { val t = s.now.started[me]; if (t != null && !draft.started) { draft.start = System.currentTimeMillis().let { if (draft.here) it else minOf(t, it) }; draft.started = true } }
    val playing = me != null && me in g.players
    val last = s.last
    val unseen = last != null && PartyMemory.seen[id] != last.seed

    fun submit(items: List<String>) {
        if (draft.ready == null) { draft.ready = items; draft.ms = if (draft.start > 0) System.currentTimeMillis() - draft.start else 0 }
        ctx.vm.party(id, PartyAction(PartyActionKind.SUBMIT, key, draft.ready!!, draft.ms))
    }
    when {
        g.finished || (unseen && !s.review) -> Result(ctx, last) { PartyMemory.seen[id] = last!!.seed }
        s.review && g.kind == GameKind.SECRET -> SecretVote(ctx, busy) { v -> ctx.vm.party(id, PartyAction(PartyActionKind.CONFIRM, key, listOf(v))) }
        s.review -> Review(ctx, busy)
        g.kind == GameKind.SECRET -> SecretPlay(ctx, draft.text, { draft.text = it }, busy) { ctx.vm.party(id, PartyAction(PartyActionKind.SUBMIT, key, it)) }
        !playing || me in s.now.entries -> Waiting(ctx, busy)
        draft.ready != null -> Center {
            if (busy) { CircularProgressIndicator(); Text("Wird übertragen …") } else {
                Text("Deine Antworten sind noch nicht beim Server.", textAlign = TextAlign.Center)
                Button(onClick = { submit(draft.ready!!) }) { Text("Noch einmal senden") }
            }
        }
        !draft.started -> Intro(ctx, busy) {
            draft.here = true
            if (g.kind == GameKind.EITHER) { draft.start = System.currentTimeMillis(); draft.started = true }
            else ctx.vm.party(id, PartyAction(PartyActionKind.START, key)) { if (!draft.started) { draft.start = System.currentTimeMillis(); draft.started = true } }
        }
        else -> when (g.kind) {
            GameKind.CITY -> CityPlay(ctx, draft, ::submit)
            GameKind.WORDGRID -> GridPlay(ctx, draft, ::submit)
            GameKind.MAZE -> MazePlay(ctx, draft, ::submit)
            GameKind.ESTIMATE -> EstimatePlay(ctx, draft, ::submit)
            GameKind.EITHER -> EitherPlay(ctx, draft, ::submit)
            GameKind.PHOTO -> {
                val left = rememberLeft(draft.start, Party.seconds(g)) { submit(listOf(draft.text)) }
                PhotoPlay(ctx, draft.start, left, { TimerBar(left, Party.seconds(g)) }, draft.text, { draft.text = it }) { submit(it) }
            }
            else -> {}
        }
    }
}

// ============================================================ Rahmen

@Composable
private fun Center(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), content = content)

/** Spielfeld ohne Scrollen: hoch untereinander, quer nebeneinander. */
@Composable
private fun PlayPanes(ctx: GameCtx, top: @Composable ColumnScope.() -> Unit, main: @Composable () -> Unit, bottom: @Composable ColumnScope.() -> Unit) {
    if (ctx.wide) Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1.3f).fillMaxHeight(), contentAlignment = Alignment.Center) { main() }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { top(); bottom() }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        top(); Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { main() }; bottom()
    }
}

private fun roundTitle(ctx: GameCtx) = ctx.g.let { g -> if (g.rounds > 1) "Runde ${g.round} von ${g.rounds}" else g.level.label }

@Composable
private fun Intro(ctx: GameCtx, busy: Boolean, onStart: () -> Unit) {
    val g = ctx.g; val s = g.party!!
    val focusMe = s.now.focus == ctx.myId
    // Foto-Rätsel: erst starten, wenn das Foto geladen ist
    val loaded = if (g.kind == GameKind.PHOTO) rememberPhotoReady(s.now.text) else true
    Center {
        Text(roundTitle(ctx), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (g.kind == GameKind.EITHER) PlayerAvatar(ctx, s.now.focus ?: "", 84.dp) else Text(g.kind.emoji, fontSize = 64.sp)
        Text(when (g.kind) {
            GameKind.EITHER -> if (focusMe) "Jetzt geht es um dich!" else "Wie entscheidet sich ${ctx.name(s.now.focus)}?"
            GameKind.MAZE -> "Finde den Weg nach unten rechts!"
            GameKind.ESTIMATE -> "Wie gut kannst du schätzen?"
            GameKind.WORDGRID -> "Finde so viele Wörter wie möglich!"
            GameKind.PHOTO -> "Was ist auf dem Foto?"
            else -> "Bereit für den Buchstaben?"
        }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(when (g.kind) {
            GameKind.EITHER -> if (focusMe) "Tippe bei ${Either.PER_TURN} Fragen an, was dir lieber ist. Die anderen raten, was du gewählt hast." else "${Either.PER_TURN} schnelle Fragen mit je ${Either.SECONDS} Sekunden. Jeder richtige Tipp bringt ${Either.HIT} Punkte."
            GameKind.MAZE -> "Zieh die Kugel mit dem Finger durch die Gänge. Die Zeit läuft ab „Los!“."
            GameKind.ESTIMATE -> "Nach „Los!“ siehst du die Frage und hast ${Party.seconds(g)} Sekunden für deine Schätzung."
            GameKind.PHOTO -> "Das Foto ist erst stark vergrößert und zoomt ${PhotoRiddle.zoomSeconds(g.level)} Sekunden lang heraus. " + if (s.now.choices.isEmpty()) "Schreib so schnell wie möglich, was du erkennst." else "Tippe so schnell wie möglich das richtige Foto an. Du hast einen Versuch."
            GameKind.WORDGRID -> "Verbinde Nachbarbuchstaben mit dem Finger, auch schräg. Mindestens ${WordGrid.minLength(g.level)} Buchstaben, lange Wörter zählen mehr. Du hast ${clock(Party.seconds(g) * 1000L)} Minuten."
            else -> "${s.cats.size} Kategorien, ${clock(Party.seconds(g) * 1000L)} Minuten Zeit: " + s.cats.joinToString(", ")
        }, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onStart, enabled = !busy && loaded == true, modifier = Modifier.widthIn(min = 220.dp).height(56.dp)) { Text("Los!", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        if (loaded != true) Text(if (loaded == null) "Das Foto wird geladen …" else "Das Foto lässt sich gerade nicht laden. Ist es gelöscht, kann die Person, die das Spiel gestartet hat, über ⋮ die Runde auswerten.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Text("Alle spielen dieselbe Runde – jede Person dann, wenn es passt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Waiting(ctx: GameCtx, busy: Boolean) {
    val g = ctx.g; val s = g.party!!; val open = Party.waitingFor(g)
    Center {
        Text("⏳", fontSize = 52.sp)
        Text(if (ctx.myId in s.now.entries) "Du bist fertig!" else roundTitle(ctx), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Es fehlt noch: " + open.joinToString(", ") { ctx.name(it) } + ".", textAlign = TextAlign.Center)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            g.players.forEach { p -> Column(horizontalAlignment = Alignment.CenterHorizontally) { PlayerAvatar(ctx, p, 44.dp); Text(if (p in open) (if (p in s.now.started) "spielt …" else "⏳") else "✅", style = MaterialTheme.typography.labelMedium) } }
        }
        if (ctx.myId in s.now.entries) Text("Du bekommst Bescheid, sobald es weitergeht.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ctx.vm.isAdmin(ctx.item) && s.now.entries.isNotEmpty()) TextButton(onClick = { ctx.vm.skip(ctx.item.id) }, enabled = !busy) { Text("Nicht warten – Runde auswerten") }
        Scoreboard(ctx)
    }
}

@Composable
private fun TimerBar(leftMs: Long, totalSec: Int) {
    val f = (leftMs / (totalSec * 1000f)).coerceIn(0f, 1f)
    val hot = leftMs < 15_000
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(progress = { f }, modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape), color = if (hot) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Text(clock(leftMs + 999), fontWeight = FontWeight.Bold, color = if (hot) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

/** Verbleibende Zeit; ruft [onEnd] genau einmal auf. */
@Composable
private fun rememberLeft(start: Long, seconds: Int, onEnd: () -> Unit): Long {
    val end by rememberUpdatedState(onEnd)
    fun left() = start + seconds * 1000L - System.currentTimeMillis()
    var v by remember(start) { mutableLongStateOf(left()) }
    LaunchedEffect(start) { while (true) { v = left(); if (v <= 0) { end(); break }; delay(200) } }
    return v.coerceAtLeast(0)
}

// ============================================================ Stadt, Land, Fluss

@Composable
private fun CityPlay(ctx: GameCtx, d: PartyDraft, submit: (List<String>) -> Unit) {
    val s = ctx.g.party!!; val letter = s.now.text; val total = Party.seconds(ctx.g)
    fun all() = s.cats.indices.map { d.answers[it].orEmpty() }
    val left = rememberLeft(d.start, total) { submit(all()) }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(64.dp).background(Brush.linearGradient(listOf(Color(0xFF34D399), Color(0xFF0369A1))), RoundedCornerShape(18.dp)).semantics { contentDescription = "Buchstabe $letter" }, contentAlignment = Alignment.Center) {
                Text(letter, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
            }
            Column(Modifier.weight(1f)) { Text(roundTitle(ctx), style = MaterialTheme.typography.labelLarge); TimerBar(left, total) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val field: @Composable (Int, Modifier) -> Unit = { i, m ->
                val t = d.answers[i].orEmpty(); val wrong = t.isNotBlank() && t.trim().length > 1 && !City.fits(letter, t)
                OutlinedTextField(t, { d.answers[i] = it.take(40) }, m, singleLine = true, label = { Text(s.cats[i]) }, isError = wrong,
                    supportingText = if (wrong) { { Text("Muss mit $letter beginnen") } } else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (i == s.cats.lastIndex) ImeAction.Done else ImeAction.Next))
            }
            if (ctx.wide) s.cats.indices.chunked(2).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { field(it, Modifier.weight(1f)) }; if (r.size == 1) Spacer(Modifier.weight(1f)) } }
            else s.cats.indices.forEach { field(it, Modifier.fillMaxWidth()) }
            Button(onClick = { submit(all()) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(50.dp)) { Text("✅ Fertig", fontWeight = FontWeight.Bold) }
        }
    }
}

// ============================================================ Wortsuche

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GridPlay(ctx: GameCtx, d: PartyDraft, submit: (List<String>) -> Unit) {
    val g = ctx.g; val grid = g.party!!.now.text; val total = Party.seconds(g); val min = WordGrid.minLength(g.level)
    val context = LocalContext.current
    val solo = g.players.size == 1
    val left = rememberLeft(d.start, total) { submit(d.words.toList()) }
    LaunchedEffect(Unit) { withContext(Dispatchers.Default) { WordGrid.known("A") } }
    var sel by remember { mutableStateOf(emptyList<Int>()) }
    var info by remember { mutableStateOf("Zieh mit dem Finger von Buchstabe zu Buchstabe.") }
    var ask by remember { mutableStateOf<String?>(null) }
    fun done(word: String) {
        ask = null
        when {
            word.length < 2 -> {}
            word.length < min -> info = "„$word“ ist zu kurz (mindestens $min Buchstaben)."
            word in d.words -> info = "„$word“ hast du schon."
            WordGrid.known(word) -> { d.words.add(0, word); info = "✅ $word +${WordGrid.points(word)}"; Haptics.success(context) }
            solo -> { info = "„$word“ kennt das Wörterbuch nicht."; Haptics.error(context) }
            else -> { info = "„$word“ kennt das Wörterbuch nicht."; ask = word; Haptics.error(context) }
        }
    }
    PlayPanes(ctx, top = {
        TimerBar(left, total)
        Text(if (sel.isNotEmpty()) sel.map { grid[it] }.joinToString("") else info, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }, main = {
        LetterGrid(grid, sel, Modifier.fillMaxSize(), onSelect = { if (it.size > sel.size) Haptics.tap(context); sel = it }) { val w = sel.map { grid[it] }.joinToString(""); sel = emptyList(); done(w) }
    }, bottom = {
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            ask?.let { w -> OutlinedButton(onClick = { d.words.add(0, w); ask = null; info = "❓ $w – die anderen entscheiden" }) { Text("„$w“ trotzdem nehmen") } }
        }
        Text("${d.words.size} ${if (d.words.size == 1) "Wort" else "Wörter"} · ${d.words.filter { WordGrid.known(it) }.sumOf { WordGrid.points(it) }} Punkte", fontWeight = FontWeight.Bold)
        FlowRow(Modifier.fillMaxWidth().then(if (ctx.wide) Modifier else Modifier.height(96.dp).verticalScroll(rememberScrollState())), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            d.words.forEach { w -> Pill(if (WordGrid.known(w)) w else "❓ $w") }
        }
        Button(onClick = { submit(d.words.toList()) }, modifier = Modifier.fillMaxWidth()) { Text("✅ Fertig") }
    })
}

@Composable
private fun Pill(text: String, color: Color = MaterialTheme.colorScheme.surfaceContainerHigh) =
    Text(text, Modifier.background(color, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)

@Composable
private fun LetterGrid(grid: String, sel: List<Int>, modifier: Modifier, onSelect: (List<Int>) -> Unit, onDone: () -> Unit) {
    val n = kotlin.math.sqrt(grid.length.toDouble()).toInt()
    val tm = rememberTextMeasurer(64)
    val cur by rememberUpdatedState(sel); val select by rememberUpdatedState(onSelect); val end by rememberUpdatedState(onDone)
    val on = MaterialTheme.colorScheme.primary; val card = MaterialTheme.colorScheme.surfaceContainerHighest; val ink = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, 560.dp)
        Canvas(Modifier.size(side).semantics { contentDescription = "Buchstabenfeld " + grid.chunked(n).joinToString(" ") }.pointerInput(grid) {
            awaitEachGesture {
                fun hit(p: Offset): Int? {
                    val c = size.width / n.toFloat(); val x = (p.x / c).toInt(); val y = (p.y / c).toInt()
                    if (p.x < 0 || p.y < 0 || x !in 0 until n || y !in 0 until n) return null
                    // Nur nahe der Mitte, damit schräge Züge nicht den Nachbarn mitnehmen
                    return (y * n + x).takeIf { (p - Offset((x + .5f) * c, (y + .5f) * c)).getDistance() < c * .42f }
                }
                val down = awaitFirstDown(); down.consume()
                var path = listOfNotNull(hit(down.position)); if (path.isNotEmpty()) select(path)
                while (true) {
                    val e = awaitPointerEvent(); val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    ch.consume()
                    // Auch bei schnellen Bewegungen kein Feld überspringen
                    val from = ch.previousPosition
                    for (k in 1..6) {
                        val i = hit(from + (ch.position - from) * (k / 6f)) ?: continue
                        val next = when {
                            path.isEmpty() -> listOf(i)
                            i == path.last() -> path
                            path.size > 1 && i == path[path.size - 2] -> path.dropLast(1)
                            i !in path && i in WordGrid.neighbours(n, path.last()) -> path + i
                            else -> path
                        }
                        if (next != path) { path = next; select(path) }
                    }
                }
                end()
            }
        }) {
            val c = size.width / n; val pad = c * .07f
            for (i in grid.indices) {
                val o = Offset(i % n * c, i / n * c); val active = i in cur
                drawRoundRect(if (active) on else card, o + Offset(pad, pad), Size(c - 2 * pad, c - 2 * pad), CornerRadius(c * .2f))
            }
            if (cur.size > 1) {
                val p = Path(); cur.forEachIndexed { k, i -> val x = (i % n + .5f) * c; val y = (i / n + .5f) * c; if (k == 0) p.moveTo(x, y) else p.lineTo(x, y) }
                drawPath(p, Color(0xFFFACC15).copy(alpha = .55f), style = Stroke(c * .14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // Schrift zuletzt, damit die Spur sie nicht verdeckt
            grid.forEachIndexed { i, ch ->
                val l = tm.measure(ch.toString(), TextStyle(fontSize = (c * .46f).toSp(), fontWeight = FontWeight.Black, color = if (i in cur) Color.White else ink))
                drawText(l, topLeft = Offset(i % n * c + (c - l.size.width) / 2, i / n * c + (c - l.size.height) / 2))
            }
        }
    }
}

// ============================================================ Labyrinth

@Composable
private fun MazePlay(ctx: GameCtx, d: PartyDraft, submit: (List<String>) -> Unit) {
    val g = ctx.g; val m = remember(g.party!!.now.seed, g.level) { Maze.of(g) }
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(100) } }
    var giveUp by remember { mutableStateOf(false) }
    PlayPanes(ctx, top = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⏱ ${clock(now - d.start)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(roundTitle(ctx), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, main = {
        MazeBoard(m, d.path, Modifier.fillMaxSize()) { p ->
            if (d.ready == null) { d.path = p; if (m.solves(p)) { Haptics.success(context); submit(listOf(p)) } }
        }
    }, bottom = {
        Text("Zieh die Kugel zur Fahne. Zurückgehen ist erlaubt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { giveUp = true }) { Text("Aufgeben") }
    })
    if (giveUp) AlertDialog(onDismissRequest = { giveUp = false }, title = { Text("Diese Runde aufgeben?") }, text = { Text("Du bekommst dafür keine Punkte.") },
        confirmButton = { TextButton(onClick = { giveUp = false; submit(listOf("")) }) { Text("Aufgeben") } }, dismissButton = { TextButton(onClick = { giveUp = false }) { Text("Weiterspielen") } })
}

/** [path]: Richtungen 0–3 ab dem Start; Zurückgehen verkürzt den Weg wieder. */
@Composable
private fun MazeBoard(m: Maze, path: String, modifier: Modifier, solution: Boolean = false, onPath: ((String) -> Unit)? = null) {
    val wall = MaterialTheme.colorScheme.onSurface; val floor = MaterialTheme.colorScheme.surfaceContainerLow; val trail = MaterialTheme.colorScheme.primary
    val tm = rememberTextMeasurer()
    val cells = remember(m, path) { path.runningFold(0) { i, c -> m.step(i, c - '0') } }
    val best = remember(m, solution) { if (solution) m.solution() else emptyList() }
    val cur by rememberUpdatedState(path); val out by rememberUpdatedState(onPath)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val c = minOf(maxWidth / m.w, maxHeight / m.h, 60.dp)
        Canvas(Modifier.size(c * m.w, c * m.h).semantics { contentDescription = "Irrgarten" }.pointerInput(m) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                var p = cur
                fun pos(s: String) = s.fold(0) { i, ch -> m.step(i, ch - '0') }
                fun follow(o: Offset) {
                    val cs = size.width / m.w.toFloat()
                    var i = pos(p); var moved = false
                    // Schritt für Schritt Richtung Finger, soweit die Gänge offen sind
                    for (k in 0 until 40) {
                        if (i == m.goal) break
                        val dx = o.x / cs - (i % m.w + .5f); val dy = o.y / cs - (i / m.w + .5f)
                        val h = if (dx > .5f) 1 else if (dx < -.5f) 3 else -1; val v = if (dy > .5f) 2 else if (dy < -.5f) 0 else -1
                        val order = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) listOf(h, v) else listOf(v, h)
                        val dir = order.firstOrNull { it >= 0 && m.canGo(i, it) } ?: break
                        p = if (p.isNotEmpty() && (p.last() - '0' + 2) % 4 == dir) p.dropLast(1) else p + dir
                        i = m.step(i, dir); moved = true
                    }
                    if (moved) out?.invoke(p)
                }
                follow(down.position)
                while (true) {
                    val e = awaitPointerEvent(); val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    ch.consume()
                    for (k in 1..4) follow(ch.previousPosition + (ch.position - ch.previousPosition) * (k / 4f))
                }
            }
        }) {
            val cs = size.width / m.w; val w = (cs * .13f).coerceAtLeast(2f)
            fun mid(i: Int) = Offset((i % m.w + .5f) * cs, (i / m.w + .5f) * cs)
            drawRoundRect(floor, cornerRadius = CornerRadius(cs * .2f))
            fun line(l: List<Int>, color: Color, width: Float) { if (l.size > 1) drawPath(Path().apply { l.forEachIndexed { k, i -> val o = mid(i); if (k == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            line(best, Color(0xFF22C55E).copy(alpha = .8f), cs * .22f)
            line(cells, trail.copy(alpha = .45f), cs * .34f)
            for (i in 0 until m.w * m.h) {
                val x = i % m.w * cs; val y = i / m.w * cs
                if (!m.canGo(i, 1)) drawLine(wall, Offset(x + cs, y), Offset(x + cs, y + cs), w, StrokeCap.Round)
                if (!m.canGo(i, 2)) drawLine(wall, Offset(x, y + cs), Offset(x + cs, y + cs), w, StrokeCap.Round)
                if (i < m.w) drawLine(wall, Offset(x, 0f), Offset(x + cs, 0f), w, StrokeCap.Round)
                if (i % m.w == 0) drawLine(wall, Offset(0f, y), Offset(0f, y + cs), w, StrokeCap.Round)
            }
            val f = tm.measure("🏁", TextStyle(fontSize = (cs * .6f).toSp())); drawText(f, topLeft = mid(m.goal) - Offset(f.size.width / 2f, f.size.height / 2f))
            if (onPath != null) { drawCircle(Color(0xFFF97316), cs * .34f, mid(cells.last())); drawCircle(Color.White.copy(alpha = .6f), cs * .1f, mid(cells.last()) - Offset(cs * .1f, cs * .1f)) }
        }
    }
}

// ============================================================ Schätz-Duell

@Composable
private fun EstimatePlay(ctx: GameCtx, d: PartyDraft, submit: (List<String>) -> Unit) {
    val q = ctx.g.party!!.now.questions.firstOrNull() ?: return
    val v = d.number.replace(".", "").replace(',', '.').toDoubleOrNull()
    fun send() { if (v != null) submit(listOf(v.toString())) }
    val total = Party.seconds(ctx.g)
    // Zeit um: Was schon dasteht, zählt
    val left = rememberLeft(d.start, total) { submit(listOf(v?.toString().orEmpty())) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(q.id) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("📏 ${roundTitle(ctx)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TimerBar(left, total)
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Text(q.q, Modifier.padding(20.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        OutlinedTextField(d.number, { t -> d.number = t.filter { it.isDigit() || it == ',' }.take(16) }, Modifier.widthIn(max = 420.dp).fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("Deine Schätzung") },
            suffix = if (q.unit.isNotBlank()) { { Text(q.unit) } } else null, textStyle = MaterialTheme.typography.headlineSmall,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { send() }))
        Text(if (v != null && v >= 1000 && !isYear(q)) "= ${num(v)} ${q.unit}" else " ", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = ::send, enabled = v != null, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(52.dp)) { Text("Schätzung abgeben", fontWeight = FontWeight.Bold) }
        Text("Ist die Zeit um, zählt, was gerade im Feld steht. Genau getroffen: 5 Punkte extra.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// ============================================================ Entweder – Oder

@Composable
private fun EitherPlay(ctx: GameCtx, d: PartyDraft, submit: (List<String>) -> Unit) {
    val n = ctx.g.party!!.now; val focusMe = n.focus == ctx.myId; val i = d.picks.size
    val q = n.questions.getOrNull(i) ?: return
    val context = LocalContext.current
    fun pick(x: String) { if (d.picks.size != i) return; Haptics.tap(context); d.picks.add(x); if (d.picks.size == n.questions.size) submit(d.picks.toList()) }
    val p by rememberTimeProgress(i, Either.SECONDS * 1000)
    LaunchedEffect(p >= 1f, i) { if (!focusMe && p >= 1f) pick("") }
    val opt: @Composable (String, String, List<Color>, Modifier) -> Unit = { text, x, colors, m ->
        Surface(onClick = { pick(x) }, shape = RoundedCornerShape(28.dp), color = Color.Transparent, shadowElevation = 3.dp, modifier = m) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors)).padding(16.dp), contentAlignment = Alignment.Center) {
                Text(text, color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayerAvatar(ctx, n.focus ?: "", 40.dp)
            Column(Modifier.weight(1f)) {
                Text(if (focusMe) "Was ist dir lieber?" else "Was nimmt ${ctx.name(n.focus)}?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Frage ${i + 1} von ${n.questions.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!focusMe) LinearProgressIndicator(progress = { 1f - p }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = if (p > .7f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        val a = listOf(Color(0xFFF97316), Color(0xFFDB2777)); val b = listOf(Color(0xFF0EA5E9), Color(0xFF6D28D9))
        if (ctx.wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) { opt(q.a, "0", a, Modifier.weight(1f).fillMaxHeight()); opt(q.b, "1", b, Modifier.weight(1f).fillMaxHeight()) }
        else { opt(q.a, "0", a, Modifier.weight(1f).fillMaxWidth()); Text("oder", Modifier.align(Alignment.CenterHorizontally), fontWeight = FontWeight.Bold); opt(q.b, "1", b, Modifier.weight(1f).fillMaxWidth()) }
    }
}

// ============================================================ Antworten prüfen

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Review(ctx: GameCtx, busy: Boolean) {
    val g = ctx.g; val s = g.party!!; val r = s.now; val key = Party.key(g); val id = ctx.item.id
    val open = Party.canAct(g, ctx.myId)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (g.kind == GameKind.PHOTO) PhotoFull(r.text)
            Text(if (g.kind == GameKind.CITY) "Antworten mit ${r.text}" else if (g.kind == GameKind.PHOTO) "Wer hat es erkannt?" else "Gelten diese Wörter?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(if (open) "Stimmt etwas nicht? Tippe die Antwort an. Sie zählt nicht, wenn mehr als die Hälfte der anderen dagegen ist." else "Warten auf: " + Party.waitingFor(g).joinToString(", ") { ctx.name(it) },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val row: @Composable (String, Int, String) -> Unit = { m, i, t ->
                val votes = r.objections[Party.answerId(m, i)].orEmpty(); val out = Party.rejected(g, r, m, i)
                val fits = g.kind != GameKind.CITY || City.fits(r.text, t)
                Surface(onClick = { ctx.vm.party(id, PartyAction(PartyActionKind.OBJECT, key, listOf(Party.answerId(m, i)))) }, enabled = open && !busy && m != ctx.myId && fits, shape = RoundedCornerShape(12.dp),
                    color = if (ctx.myId in votes) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(ctx, m, 26.dp)
                        Text(t, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.SemiBold, textDecoration = if (out || !fits) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                        Text(if (!fits) "falscher Buchstabe" else if (votes.isNotEmpty()) "👎 ${votes.size}" else "", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (g.kind == GameKind.CITY) s.cats.forEachIndexed { i, c ->
                Text(c, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                val given = g.players.filter { r.entries[it]?.getOrNull(i).orEmpty().isNotBlank() }
                if (given.isEmpty()) Text("Niemand hatte etwas.", style = MaterialTheme.typography.bodySmall)
                given.forEach { m -> row(m, i, r.entries[m]!![i]) }
            } else if (g.kind == GameKind.PHOTO) g.players.forEach { m -> r.entries[m]?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { row(m, 0, it) } }
            else g.players.forEach { m -> r.entries[m].orEmpty().forEachIndexed { i, w -> if (!WordGrid.known(w)) row(m, i, w) } }
        }
        if (open) Button(onClick = { ctx.vm.party(id, PartyAction(PartyActionKind.CONFIRM, key)) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("👍 So passt es", fontWeight = FontWeight.Bold) }
        else if (ctx.vm.isAdmin(ctx.item)) TextButton(onClick = { ctx.vm.skip(id) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Nicht warten – Runde auswerten") }
    }
}

// ============================================================ Auflösung

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Result(ctx: GameCtx, r: PartyRound?, onNext: () -> Unit) {
    val g = ctx.g; val s = g.party!!
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (g.finished) Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text(if (!s.over) "Spiel beendet" else if (g.players.size == 1) "🎉 Geschafft: ${g.scores.values.sum()} Punkte" else winnerText(g) { ctx.name(it) }, Modifier.padding(14.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (r != null) {
                val each = Party.answerPoints(g, r)
                Text(if (g.kind == GameKind.EITHER) "So hat sich ${ctx.name(r.focus)} entschieden" else "Auflösung der letzten Runde", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                when (g.kind) {
                    GameKind.CITY -> CityResult(ctx, r, each)
                    GameKind.WORDGRID -> GridResult(ctx, r, each)
                    GameKind.SECRET -> SecretResult(ctx, r) { p, t, x -> Line(ctx, p, t, x) }
                    GameKind.PHOTO -> {
                        PhotoFull(r.text)
                        ranked(g, r).forEach { p ->
                            val e = r.entries[p]?.firstOrNull().orEmpty(); val time = "⏱ ${exact(r.ms[p] ?: 0)}"
                            Line(ctx, p, if (e.isBlank()) "nicht erkannt" else if (g.level == GameLevel.HARD) "„$e“ · $time" else if (e == r.text) "✅ $time" else "❌ falsches Foto", r.points[p] ?: 0)
                        }
                    }
                    GameKind.MAZE -> {
                        val m = remember(r.seed) { Maze.of(g.level, r.seed) }
                        ranked(g, r).forEach { p -> Line(ctx, p, if (r.entries[p]?.firstOrNull().orEmpty().isEmpty()) "nicht gefunden" else "⏱ ${exact(r.ms[p] ?: 0)}", r.points[p] ?: 0) }
                        Text("Der richtige Weg:", style = MaterialTheme.typography.labelLarge)
                        MazeBoard(m, r.entries[ctx.myId]?.firstOrNull().orEmpty(), Modifier.fillMaxWidth().height(280.dp), solution = true)
                    }
                    GameKind.ESTIMATE -> r.questions.firstOrNull()?.let { q ->
                        Text(q.q, style = MaterialTheme.typography.bodyLarge)
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(num(q.value, isYear(q)) + if (q.unit.isBlank()) "" else " ${q.unit}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                                if (q.info.isNotBlank()) Text(q.info, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                            }
                        }
                        ranked(g, r).forEach { p -> Line(ctx, p, r.entries[p]?.firstOrNull()?.toDoubleOrNull()?.let { num(it, isYear(q)) } ?: "keine Schätzung", r.points[p] ?: 0) }
                    }
                    GameKind.EITHER -> {
                        val mine = r.entries[r.focus]
                        if (mine == null) Text("Diese Runde wurde übersprungen.") else r.questions.forEachIndexed { i, q ->
                            FpCard {
                                Text(if (mine[i] == "0") "👉 ${q.a}" else q.a, fontWeight = if (mine[i] == "0") FontWeight.Black else null)
                                Text(if (mine[i] == "1") "👉 ${q.b}" else q.b, fontWeight = if (mine[i] == "1") FontWeight.Black else null)
                                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    g.players.filter { it != r.focus && it in r.entries }.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) { PlayerAvatar(ctx, p, 24.dp); Text(if ((each[p]?.getOrNull(i) ?: 0) > 0) " ✅" else " ❌") } }
                                }
                            }
                        }
                        ranked(g, r).filter { it != r.focus }.forEach { p -> Line(ctx, p, "${each[p].orEmpty().count { it > 0 }} von ${r.questions.size} richtig", r.points[p] ?: 0) }
                    }
                    else -> {}
                }
            }
            if (g.players.size > 1) Scoreboard(ctx, "Gesamtpunkte")
        }
        if (!g.finished) Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Weiter ▶", fontWeight = FontWeight.Bold) }
    }
}

private fun ranked(g: GameData, r: PartyRound) = g.players.sortedByDescending { r.points[it] ?: 0 }

@Composable
private fun Line(ctx: GameCtx, p: String, text: String, points: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    PlayerAvatar(ctx, p, 32.dp)
    Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(ctx.name(p) + if (p == ctx.myId) " (du)" else "", fontWeight = FontWeight.SemiBold); Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Text("+$points", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (points > 0) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CityResult(ctx: GameCtx, r: PartyRound, each: Map<String, List<Int>>) {
    val g = ctx.g
    Text("Buchstabe ${r.text}", style = MaterialTheme.typography.labelLarge)
    ranked(g, r).forEach { p -> Line(ctx, p, "${each[p].orEmpty().count { it > 0 }} gültige Antworten", r.points[p] ?: 0) }
    g.party!!.cats.forEachIndexed { i, c ->
        FpCard {
            Text(c, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            g.players.forEach { p ->
                val x = each[p]?.getOrNull(i) ?: 0; val t = r.entries[p]?.getOrNull(i).orEmpty()
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 22.dp)
                    Text(t.ifBlank { "–" }, Modifier.weight(1f).padding(start = 8.dp), textDecoration = if (x == 0 && t.isNotBlank()) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                    Text("$x", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    Text("20 = als Einzige eine Antwort, 10 = eigene Antwort, 5 = doppelt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GridResult(ctx: GameCtx, r: PartyRound, each: Map<String, List<Int>>) {
    val g = ctx.g
    ranked(g, r).forEach { p ->
        val words = r.entries[p].orEmpty()
        Line(ctx, p, "${each[p].orEmpty().count { it > 0 }} Wörter", r.points[p] ?: 0)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            words.forEachIndexed { i, w -> val x = each[p]?.getOrNull(i) ?: 0; Pill(if (x > 0) "$w $x" else "✗ $w", if (x > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) }
        }
    }
    val more by produceState(emptyList<String>(), r.seed) { value = withContext(Dispatchers.Default) { WordGrid.solve(r.text, WordGrid.minLength(g.level)).filter { w -> r.entries.values.none { w in it } }.take(12) } }
    if (more.isNotEmpty()) {
        Text("Das steckte auch noch drin:", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { more.forEach { Pill(it) } }
    }
    if (g.players.size > 1) Text("Wörter, die nur eine Person gefunden hat, zählen doppelt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
