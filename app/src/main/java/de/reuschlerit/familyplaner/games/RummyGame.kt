package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// 0.16.6: Zahlen-Rommé. Bedienung durch Antippen: Steine auswählen (Hand oder Tisch), dann „＋“ an einer Reihe
// (anlegen) oder „Neue Reihe“. „Fertig“ prüft den Zug; „Ziehen“ nimmt einen Stein und beendet den Zug.
// Der Arbeitsstand bleibt lokal, bis „Fertig“ gedrückt wird.
// ============================================================================

private val BG = Color(0xFF1E3A8A)
private val FELT = Color(0xFF172554)
private val WOOD = Color(0xFFC08A4E)
private val WOOD_LIGHT = Color(0xFFDDB07A)
private val WOOD_DARK = Color(0xFF8B5A2B)
private val TILE = Color(0xFFFFFBF0)
private val SEL = Color(0xFFF59E0B)
private val NEW = Color(0xFFDBEAFE)
/** 0.16.9: zuletzt gezogener Stein (hellgrün mit grünem Rand). */
private val DRAWN = Color(0xFFBBF7D0)
// 0.16.7: Rot, Blau, Grün, Schwarz (Orange war kaum von Rot zu unterscheiden) – dazu je ein Formzeichen
private val TILE_COLORS = listOf(Color(0xFFDC2626), Color(0xFF1D4ED8), Color(0xFF15803D), Color(0xFF111827))
private val TILE_MARKS = listOf("●", "■", "▲", "◆")
private val JOKER = Color(0xFF9333EA)

@Composable
fun RummyGame(ctx: GameCtx, onBack: (() -> Unit)? = null) {
    val g = ctx.g
    val s = g.rummy ?: return
    val me = g.players.indexOf(ctx.myId)
    val scope = rememberCoroutineScope()
    val mine = s.racks.getOrNull(me) ?: emptyList()
    var busy by remember(g.moves) { mutableStateOf(false) }
    var table by remember(g.moves) { mutableStateOf(s.table) }
    var rack by remember(g.moves) { mutableStateOf(mine) }
    var sel by remember(g.moves) { mutableStateOf(emptySet<Int>()) }
    var error by remember(g.moves) { mutableStateOf<String?>(null) }
    var byNumber by rememberSaveable { mutableStateOf(false) }
    val canPlay = ctx.myTurn && !s.over && !busy && me >= 0
    val opened = s.opened.getOrElse(me) { false }
    val changed = table != s.table || rack.toSet() != mine.toSet()
    val names: (String) -> String = { ctx.name(it) }

    fun removeSel(t: List<List<Int>>) = t.map { m -> m.filter { it !in sel } }
    /** Auswahl an Reihe [i] anlegen; [front] = vorne (Joker kommen dann nach vorn). */
    fun toMeld(i: Int, front: Boolean = false) {
        val moved = sel.toList()
        table = removeSel(table).mapIndexed { k, m -> if (k == i) Rummy.arrange(m + moved, low = front) else m }.filter { it.isNotEmpty() }
        rack = rack - sel; sel = emptySet(); error = null
    }
    fun newMeld() {
        val moved = sel.toList()
        table = removeSel(table).filter { it.isNotEmpty() } + listOf(Rummy.arrange(moved))
        rack = rack - sel; sel = emptySet(); error = null
    }
    fun backToRack() {
        val own = sel.filter { it in mine && it !in rack }
        table = table.map { m -> m.filter { it !in own } }.filter { it.isNotEmpty() }.map(Rummy::arrange)
        rack = rack + own; sel = emptySet(); error = null
    }
    fun reset() { table = s.table; rack = mine; sel = emptySet(); error = null }
    fun tapTable(t: Int) {
        if (!canPlay) return
        if (!opened && t !in mine) { error = "Erst nach dem ersten Auslegen (${Rummy.OPEN} Punkte) darfst du Reihen auf dem Tisch umbauen."; return }
        sel = if (t in sel) sel - t else sel + t
    }
    fun tapRack(t: Int) { if (canPlay) sel = if (t in sel) sel - t else sel + t }

    fun submit() {
        Rummy.checkTurn(s, me, table, rack)?.let { error = it; return }
        busy = true
        val t = table; val r = rack
        scope.launch {
            val out = withContext(Dispatchers.Default) { Rummy.play(g, t, r, names) }
            if (out == null) { busy = false; error = "Zug nicht möglich."; return@launch }
            ctx.move { cur -> if (cur.moves != g.moves) null else out.copy(lastBy = ctx.myId) }
        }
    }
    fun draw() {
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.Default) { Rummy.draw(g, names) }
            if (out == null) { busy = false; return@launch }
            ctx.move { cur -> if (cur.moves != g.moves) null else out.copy(lastBy = ctx.myId) }
        }
    }
    fun nextRound() {
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.Default) { Rummy.nextRound(g, kotlin.random.Random.nextInt(), names) }
            if (out == null) { busy = false; return@launch }
            ctx.move { cur -> if (cur.moves != g.moves) null else out.copy(lastBy = ctx.myId) }
        }
    }

    // 0.16.8/0.16.9: Spieltisch. Querformat nur, wenn das Handy gedreht ist (dann im Vollbild, siehe GameScreen):
    // links die Mitspielenden, Mitte Tisch und Ablage, rechts Sortieren, Fertig und Ziehen. Hochformat: dieselben Teile untereinander.
    val fresh = table.filter { m -> m.all { it in mine } && s.table.none { it.toSet() == m.toSet() } }

    val seats: @Composable () -> Unit = {
        g.players.forEachIndexed { i, p ->
            val count = if (p == ctx.myId && canPlay) rack.size else s.racks.getOrNull(i)?.size ?: 0
            PlayerSeat(ctx, p, active = !g.finished && !s.over && g.turn == i, count = count, opened = s.opened.getOrElse(i) { false })
        }
    }
    val tableArea: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.clip(RoundedCornerShape(14.dp)).background(FELT).border(2.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLine(ctx, s, canPlay, busy)
                if (canPlay && !opened) {
                    val pts = fresh.filter { m -> Rummy.valid(m) && m.none(Rummy::isJoker) }.sumOf { Rummy.meldValue(it) ?: 0 }
                    Text("Erstes Auslegen: $pts / ${Rummy.OPEN} Punkte (ohne Joker)", fontWeight = FontWeight.SemiBold,
                        color = if (pts >= Rummy.OPEN) Color(0xFF86EFAC) else Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold) }
                if (s.over) RoundResult(ctx, s)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    table.forEachIndexed { i, m ->
                        val ok = Rummy.valid(m)
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .then(if (ok) Modifier else Modifier.border(2.dp, Color(0xFFF87171), RoundedCornerShape(6.dp)))
                                .clickable(enabled = canPlay && sel.isNotEmpty()) { toMeld(i) }
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canPlay && sel.isNotEmpty()) AddChip { toMeld(i, front = true) }   // vorne anlegen
                            m.forEach { t -> TileView(t, 30.dp, t in sel, t in s.last || (t in mine && changed)) { tapTable(t) } }
                            if (canPlay && sel.isNotEmpty()) AddChip { toMeld(i) }
                        }
                    }
                    if (canPlay && sel.isNotEmpty()) Surface(onClick = ::newMeld, shape = RoundedCornerShape(6.dp), color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f))) {
                        Text("＋ Neue Reihe", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp))
                    }
                }
                if (!s.over && table.isEmpty() && sel.isEmpty()) Text("Noch nichts ausgelegt.", color = Color.White.copy(alpha = 0.6f))
                if (s.over && !g.finished && ctx.myTurn) Button(onClick = ::nextRound, enabled = !busy) { Text("▶  Runde ${g.round + 1} von ${g.rounds} starten") }
            }
        }
    }
    val rackArea: @Composable () -> Unit = {
        if (me >= 0 && !s.over) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .background(Brush.verticalGradient(listOf(WOOD_LIGHT, WOOD, WOOD_DARK))).padding(horizontal = 8.dp, vertical = 6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val drawn = s.drawn.getOrElse(me) { -1 }
                Rummy.sortRack(rack, byNumber).forEach { t -> TileView(t, 36.dp, t in sel, false, newDraw = t == drawn) { tapRack(t) } }
            }
        }
    }
    val back = canPlay && sel.any { it in mine && it !in rack }
    val mainButton: @Composable (Modifier, Boolean) -> Unit = { mod, compact ->
        if (canPlay && changed) BigButton("✓", "Fertig", Color(0xFF16A34A), mod, compact = compact) { submit() }
        else BigButton(if (s.pool.isEmpty()) "⏭" else "＋", if (s.pool.isEmpty()) "Passen" else "${s.pool.size}", Color(0xFF475569), mod, enabled = canPlay, compact = compact) { draw() }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(BG)) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Links: Zurück und Mitspielende
                Column(Modifier.width(78.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = Color.White) }
                    seats()
                }
                // Mitte: Tisch und Ablage
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tableArea(Modifier.weight(1f).fillMaxWidth())
                    rackArea()
                }
                // Rechts: Punkte, Sortieren, Aktionen, Ziehen
                Column(Modifier.width(86.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SidePill("${g.score(ctx.myId ?: "")}", "Punkte")
                    SideButton("789", Modifier.fillMaxWidth().height(52.dp), selected = !byNumber, enabled = me >= 0) { byNumber = false }
                    SideButton("777", Modifier.fillMaxWidth().height(52.dp), selected = byNumber, enabled = me >= 0) { byNumber = true }
                    Spacer(Modifier.weight(1f))
                    if (back) SideButton("↩", Modifier.fillMaxWidth().height(38.dp), small = true) { backToRack() }
                    if (canPlay && changed) SideButton("⟲", Modifier.fillMaxWidth().height(38.dp), small = true) { reset() }
                    mainButton(Modifier.fillMaxWidth().height(110.dp), false)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) { seats() }
                tableArea(Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SideButton("789", Modifier.weight(1f).fillMaxHeight(), selected = !byNumber, enabled = me >= 0) { byNumber = false }
                    SideButton("777", Modifier.weight(1f).fillMaxHeight(), selected = byNumber, enabled = me >= 0) { byNumber = true }
                    if (back) SideButton("↩", Modifier.weight(0.7f).fillMaxHeight(), small = true) { backToRack() }
                    if (canPlay && changed) SideButton("⟲", Modifier.weight(0.7f).fillMaxHeight(), small = true) { reset() }
                    mainButton(Modifier.weight(1.6f).fillMaxHeight(), true)
                }
                rackArea()
                Text("Tipp: Handy quer drehen für den großen Spieltisch.", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** 0.16.9: Vollbild (Status- und Navigationsleiste ausblenden) – mit Wischen vom Rand kurz einblendbar. */
@Composable
fun FullscreenWhileShown() {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        var c: android.content.Context? = view.context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val window = (c as? android.app.Activity)?.window
        val ctl = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose { ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
}

/** Kurze Zeile oben auf dem Tisch: wer dran ist, letzter Zug. */
@Composable
private fun StatusLine(ctx: GameCtx, s: RummyState, canPlay: Boolean, busy: Boolean) {
    val g = ctx.g
    val head = when {
        g.finished -> Games.ranking(g).let { r -> if (r.size > 1 && r[0].second == r[1].second) "🤝 Unentschieden!" else "🏆 ${ctx.name(r[0].first)} gewinnt mit ${r[0].second} Punkten!" }
        busy && Board.hasCpu(g) -> "🤖 Der Computer überlegt …"
        s.over -> "Runde ${g.round} ist vorbei"
        canPlay -> "Du bist dran – Steine antippen, dann ＋ oder „Neue Reihe“"
        else -> "⏳ ${ctx.name(g.current)} ist dran"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(head, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("Runde ${g.round}/${g.rounds}" + if (Board.hasCpu(g)) " · ${g.level.label}" else "", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
    }
    g.lastMove?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, maxLines = 2) }
}

/** Platz eines Mitspielers: rundes Bild mit Leuchtrand, Name und Zahl der Steine. */
@Composable
private fun PlayerSeat(ctx: GameCtx, id: String, active: Boolean, count: Int, opened: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(if (active) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.25f)).padding(3.dp),
            contentAlignment = Alignment.Center) {
            PlayerAvatar(ctx, id, 48.dp)
        }
        Surface(color = Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(6.dp), modifier = Modifier.offset(y = (-6).dp)) {
            Row(Modifier.padding(horizontal = 5.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (id == ctx.myId) "Du" else ctx.name(id)).take(8), color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(" ▮$count", color = Color(0xFFFDE68A), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        Text("${ctx.g.score(id)} P." + if (opened) " ✓" else "", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.offset(y = (-6).dp))
    }
}

@Composable
private fun SidePill(value: String, label: String) {
    Surface(color = Color.Black.copy(alpha = 0.35f), shape = RoundedCornerShape(50), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Color(0xFFFDE68A), fontWeight = FontWeight.Bold)
            Text(label, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SideButton(text: String, modifier: Modifier, selected: Boolean = false, enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp), shadowElevation = 3.dp,
        color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
        border = if (selected) BorderStroke(3.dp, Color(0xFFFBBF24)) else null, modifier = modifier) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = if (small) 18.sp else 22.sp, fontWeight = FontWeight.Black, color = Color(0xFF1E293B))
        }
    }
}

@Composable
private fun BigButton(symbol: String, label: String, color: Color, modifier: Modifier, enabled: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(18.dp), shadowElevation = 4.dp,
        color = if (enabled) color else color.copy(alpha = 0.4f), border = BorderStroke(2.dp, Color.White.copy(alpha = 0.5f)), modifier = modifier) {
        if (compact) Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.Bold)
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(label, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RoundResult(ctx: GameCtx, s: RummyState) {
    val g = ctx.g
    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (s.winner != null && s.winner!! >= 0) "Runde ${g.round}: ${ctx.name(g.players[s.winner!!])} gewinnt!" else "Runde ${g.round}: unentschieden",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            g.players.forEachIndexed { i, p ->
                val rack = s.racks.getOrNull(i) ?: emptyList()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 26.dp)
                    Text(" ${ctx.name(p)}: ${if (rack.isEmpty()) "fertig" else "${Rummy.handValue(rack)} Punkte übrig"}" +
                        (s.gain.getOrNull(i)?.takeIf { it > 0 }?.let { " · +$it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                }
                if (rack.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Rummy.sortRack(rack, false).forEach { TileView(it, 20.dp, false, false, onClick = null) }
                }
            }
        }
    }
}

@Composable
private fun AddChip(onClick: () -> Unit) {
    Box(Modifier.size(22.dp, 41.dp).clip(RoundedCornerShape(6.dp)).background(SEL.copy(alpha = 0.85f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("＋", color = Color.White, fontWeight = FontWeight.Black)
    }
}

/** Ein Zahlenstein. */
@Composable
private fun TileView(t: Int, w: Dp, selected: Boolean, highlight: Boolean, newDraw: Boolean = false, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(w * 0.18f)
    val joker = Rummy.isJoker(t)
    Box(
        Modifier.offset(y = if (selected) (-6).dp else 0.dp)
            .size(w, w * 1.38f)
            .shadow(if (selected) 6.dp else 2.dp, shape)
            .clip(shape)
            .background(if (newDraw) DRAWN else if (highlight) NEW else TILE)
            .border(if (selected || newDraw) 2.5.dp else 1.dp, if (selected) SEL else if (newDraw) Color(0xFF16A34A) else Color(0xFFD6CFC0), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (joker) Text("★", color = JOKER, fontSize = (w.value * 0.62f).sp, fontWeight = FontWeight.Black)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val c = TILE_COLORS[Rummy.color(t)]
            Text("${Rummy.number(t)}", color = c, fontSize = (w.value * 0.5f).sp, fontWeight = FontWeight.Black, lineHeight = (w.value * 0.52f).sp)
            Text(TILE_MARKS[Rummy.color(t)], color = c, fontSize = (w.value * 0.24f).sp, lineHeight = (w.value * 0.26f).sp)
        }
    }
}
