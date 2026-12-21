package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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

private val FELT = Color(0xFF0F5132)
private val WOOD = Color(0xFFC08A4E)
private val TILE = Color(0xFFFFFBF0)
private val SEL = Color(0xFFF59E0B)
private val NEW = Color(0xFFDBEAFE)
// 0.16.7: Rot, Blau, Grün, Schwarz (Orange war kaum von Rot zu unterscheiden) – dazu je ein Formzeichen
private val TILE_COLORS = listOf(Color(0xFFDC2626), Color(0xFF1D4ED8), Color(0xFF15803D), Color(0xFF111827))
private val TILE_MARKS = listOf("●", "■", "▲", "◆")
private val JOKER = Color(0xFF9333EA)

@Composable
fun RummyGame(ctx: GameCtx) {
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TurnBanner(ctx)
        Players(ctx, s, if (canPlay) rack.size else null)

        // ---------------- Tisch
        val fresh = table.filter { m -> m.all { it in mine } && s.table.none { it.toSet() == m.toSet() } }
        Surface(color = FELT, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp)) {
            Column(Modifier.padding(10.dp)) {
                if (table.isEmpty() && sel.isEmpty()) Text("Noch nichts ausgelegt.", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    table.forEachIndexed { i, m ->
                        val ok = Rummy.valid(m)
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.5.dp, if (ok) Color.White.copy(alpha = 0.18f) else Color(0xFFF87171), RoundedCornerShape(8.dp))
                                .clickable(enabled = canPlay && sel.isNotEmpty()) { toMeld(i) }
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canPlay && sel.isNotEmpty()) AddChip { toMeld(i, front = true) }   // 0.16.7: vorne anlegen
                            m.forEach { t -> TileView(t, 26.dp, t in sel, t in s.last || (t in mine && changed)) { tapTable(t) } }
                            if (canPlay && sel.isNotEmpty()) AddChip { toMeld(i) }
                        }
                    }
                    if (canPlay && sel.isNotEmpty()) Surface(onClick = ::newMeld, shape = RoundedCornerShape(8.dp), color = Color.Transparent,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.6f))) {
                        Text("＋ Neue Reihe", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                    }
                }
            }
        }

        if (canPlay && !opened) {
            val pts = fresh.filter { m -> Rummy.valid(m) && m.none(Rummy::isJoker) }.sumOf { Rummy.meldValue(it) ?: 0 }
            Text("Erstes Auslegen: $pts von mindestens ${Rummy.OPEN} Punkten (ohne Joker)", style = MaterialTheme.typography.bodyMedium,
                color = if (pts >= Rummy.OPEN) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

        // ---------------- Knöpfe
        if (!s.over && me >= 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(!byNumber, onClick = { byNumber = false }, label = { Text("789", fontWeight = FontWeight.Bold) })
            FilterChip(byNumber, onClick = { byNumber = true }, label = { Text("777", fontWeight = FontWeight.Bold) })
            if (canPlay && sel.any { it in mine && it !in rack }) OutlinedButton(onClick = ::backToRack) { Text("↩ Zur Hand") }
            if (canPlay && changed) OutlinedButton(onClick = ::reset) { Text("Zurücksetzen") }
            if (canPlay && changed) Button(onClick = ::submit) { Text("✓ Fertig") }
            if (canPlay && !changed) Button(onClick = ::draw) { Text(if (s.pool.isEmpty()) "Passen" else "＋ Ziehen (${s.pool.size})") }
        }
        when {
            busy && Board.hasCpu(g) -> Text("🤖 Der Computer überlegt …", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            canPlay && sel.isEmpty() && !changed -> Text("Tippe Steine an und lege sie mit „＋“ an eine Reihe oder als „Neue Reihe“ – oder ziehe einen Stein.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // ---------------- Eigene Steine
        if (me >= 0 && !s.over) Surface(color = WOOD, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Deine Steine (${rack.size})", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rummy.sortRack(rack, byNumber).forEach { t -> TileView(t, 36.dp, t in sel, false) { tapRack(t) } }
                }
            }
        }

        // ---------------- Rundenende
        if (s.over) RoundResult(ctx, s)
        if (s.over && !g.finished && ctx.myTurn) Button(onClick = ::nextRound, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("▶  Runde ${g.round + 1} von ${g.rounds} starten")
        } else if (s.over && !g.finished) Text("Warte auf ${ctx.name(g.current)} – die nächste Runde beginnt gleich.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text((if (Board.hasCpu(g)) "Computer: ${g.level.label} · " else "") + "Runde ${g.round} von ${g.rounds} · Stapel: ${s.pool.size} Steine",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(40.dp))
    }
}

/** Mitspielende mit Steinzahl und Punkten. */
@Composable
private fun Players(ctx: GameCtx, s: RummyState, myCount: Int?) {
    val g = ctx.g
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        g.players.forEachIndexed { i, p ->
            val active = !g.finished && !s.over && g.turn == i
            val count = if (p == ctx.myId && myCount != null) myCount else s.racks.getOrNull(i)?.size ?: 0
            Surface(shape = RoundedCornerShape(50), color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 28.dp)
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(if (p == ctx.myId) "Du" else ctx.name(p), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        Text("▮ $count · ${g.score(p)} P." + if (s.opened.getOrElse(i) { false }) " · ✓" else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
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
                    Rummy.sortRack(rack, false).forEach { TileView(it, 20.dp, false, false, null) }
                }
            }
        }
    }
}

@Composable
private fun AddChip(onClick: () -> Unit) {
    Box(Modifier.size(26.dp, 36.dp).clip(RoundedCornerShape(6.dp)).background(SEL.copy(alpha = 0.85f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("＋", color = Color.White, fontWeight = FontWeight.Black)
    }
}

/** Ein Zahlenstein. */
@Composable
private fun TileView(t: Int, w: Dp, selected: Boolean, highlight: Boolean, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(w * 0.18f)
    val joker = Rummy.isJoker(t)
    Box(
        Modifier.offset(y = if (selected) (-6).dp else 0.dp)
            .size(w, w * 1.38f)
            .shadow(if (selected) 6.dp else 2.dp, shape)
            .clip(shape)
            .background(if (highlight) NEW else TILE)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) SEL else Color(0xFFD6CFC0), shape)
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
