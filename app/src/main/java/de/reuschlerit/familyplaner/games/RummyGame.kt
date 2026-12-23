package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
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
// 0.16.6: Zahlen-Rommé. 0.17.0: Steine mit dem Finger auf den Tisch ziehen – auf eine Reihe (linke Hälfte = vorne)
// oder auf eine freie Stelle (neue Reihe), zurück auf die Ablage. Alternativ antippen und dann das Ziel antippen.
// „Fertig“ prüft den Zug; „Ziehen“ nimmt einen Stein und beendet den Zug.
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
    /** 0.19.7: Liegen eigene Reihen mit 30 Punkten, sind die Reihen auf dem Tisch schon in diesem Zug frei. */
    val laidPoints = remember(table, rack, opened) { if (opened) 0 else Rummy.openingValue(mine.filter { it !in rack }, table) }
    val unlocked = opened || laidPoints >= Rummy.OPEN
    val changed = table != s.table || rack.toSet() != mine.toSet()
    val names: (String) -> String = { ctx.name(it) }

    // ---------------- Steine bewegen (0.17.0: Ziehen & Ablegen oder Antippen – ohne dass sich die Reihen verschieben)
    /** Darf dieser Stein bewegt werden? Eigene Steine immer, Steine vom Tisch erst, wenn die 30 Punkte liegen (0.19.7: auch im selben Zug). */
    fun movable(t: Int) = canPlay && (t in rack || t in mine || unlocked)
    /** [tiles] an Reihe [target] anlegen (null = neue Reihe); [front] = vorne (Joker rutscht nach vorn). */
    fun moveTo(tiles: List<Int>, target: Int?, front: Boolean = false) {
        if (tiles.isEmpty()) return
        val rest = table.map { m -> m.filter { it !in tiles } }
        table = (if (target != null && target in rest.indices) rest.mapIndexed { k, m -> if (k == target) Rummy.arrange(m + tiles, low = front) else m }
            else rest + listOf(Rummy.arrange(tiles))).filter { it.isNotEmpty() }
        rack = rack - tiles.toSet(); sel = emptySet(); error = null
    }
    /** Eigene Steine vom Tisch zurück auf die Ablage. */
    fun toRack(tiles: List<Int>) {
        val own = tiles.filter { it in mine && it !in rack }
        if (own.isEmpty()) { if (tiles.any { it !in mine }) error = "Steine vom Tisch dürfen nicht auf deine Ablage."; sel = emptySet(); return }
        table = table.map { m -> m.filter { it !in own } }.filter { it.isNotEmpty() }.map(Rummy::arrange)
        rack = rack + own; sel = emptySet(); error = null
    }
    fun backToRack() = toRack(sel.toList())
    fun reset() { table = s.table; rack = mine; sel = emptySet(); error = null }
    fun tapRack(t: Int) { if (canPlay) sel = if (t in sel) sel - t else sel + t }
    /**
     * Tisch-Stein antippen: mit Auswahl → dort anlegen (linke Hälfte = vorne), sonst Stein auswählen.
     * Kommt die Auswahl ganz aus derselben Reihe, wählt Antippen weitere Steine dazu (0.19.6).
     */
    fun tapTable(t: Int) {
        if (!canPlay) return
        val i = table.indexOfFirst { t in it }
        val sameRow = i >= 0 && table[i].containsAll(sel)
        if (sel.isNotEmpty() && t !in sel && i >= 0 && !sameRow) { moveTo(sel.toList(), i, front = table[i].indexOf(t) < table[i].size / 2.0); return }
        if (!movable(t)) { error = "Lege zuerst eigene Reihen mit ${Rummy.OPEN} Punkten (ohne Joker) – dann darfst du die Reihen auf dem Tisch sofort benutzen."; return }
        sel = if (t in sel) sel - t else sel + t
    }

    // ---------------- Ziehen & Ablegen
    data class Drag(val tiles: List<Int>, val pos: Offset)
    var drag by remember(g.moves) { mutableStateOf<Drag?>(null) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val meldBounds = remember { mutableStateMapOf<Int, Rect>() }
    var tableBounds by remember { mutableStateOf(Rect.Zero) }
    var rackBounds by remember { mutableStateOf(Rect.Zero) }
    fun meldAt(p: Offset): Int? = meldBounds.entries.firstOrNull { (k, r) -> k < table.size && r.inflate(14f).contains(p) }?.key
    fun drop(d: Drag) {
        val i = meldAt(d.pos)
        when {
            i != null -> moveTo(d.tiles, i, front = d.pos.x < meldBounds[i]!!.center.x)
            rackBounds.contains(d.pos) -> toRack(d.tiles)
            tableBounds.contains(d.pos) -> moveTo(d.tiles, null)
        }
    }
    /** Macht einen Stein greifbar: ziehen verschiebt ihn (oder alle ausgewählten, wenn er dazugehört). */
    fun dragMod(t: Int): Modifier = if (!movable(t)) Modifier else Modifier.composed {
        var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        Modifier.onGloballyPositioned { coords = it }.pointerInput(t, g.moves) {
            detectDragGestures(
                onDragStart = { o -> coords?.let { c -> drag = Drag(if (t in sel) sel.toList() else listOf(t), c.localToRoot(o)) } },
                onDrag = { ch, amount -> ch.consume(); drag = drag?.let { it.copy(pos = it.pos + amount) } },
                onDragEnd = { drag?.let(::drop); drag = null },
                onDragCancel = { drag = null },
            )
        }
    }
    val hover = drag?.let { meldAt(it.pos) }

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
    val seats: @Composable () -> Unit = {
        g.players.forEachIndexed { i, p ->
            val count = if (p == ctx.myId && canPlay) rack.size else s.racks.getOrNull(i)?.size ?: 0
            PlayerSeat(ctx, p, active = !g.finished && !s.over && g.turn == i, count = count, opened = s.opened.getOrElse(i) { false })
        }
    }
    val tableArea: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.clip(RoundedCornerShape(14.dp)).background(FELT)
            .border(2.dp, if (drag != null && hover == null) Color(0xFFFBBF24).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .onGloballyPositioned { tableBounds = it.boundsInRoot() }
            // Freie Stelle antippen: Auswahl als neue Reihe legen
            .pointerInput(canPlay) { detectTapGestures { if (canPlay && sel.isNotEmpty()) moveTo(sel.toList(), null) } }) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLine(ctx, s, canPlay, busy)
                if (canPlay && !opened) {
                    val pts = laidPoints
                    Text(if (unlocked) "Erstes Auslegen: $pts Punkte ✓ – du darfst die Reihen auf dem Tisch jetzt umbauen"
                        else "Erstes Auslegen: $pts / ${Rummy.OPEN} Punkte (ohne Joker)", fontWeight = FontWeight.SemiBold,
                        color = if (pts >= Rummy.OPEN) Color(0xFF86EFAC) else Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold) }
                if (s.over) RoundResult(ctx, s)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    table.forEachIndexed { i, m ->
                        val ok = Rummy.valid(m)
                        // Rahmen immer gleich breit (nur die Farbe wechselt) – so verschiebt sich nichts
                        Row(
                            Modifier.onGloballyPositioned { meldBounds[i] = it.boundsInRoot() }
                                .clip(RoundedCornerShape(6.dp))
                                .border(2.dp, when { hover == i -> Color(0xFFFBBF24); !ok -> Color(0xFFF87171); else -> Color.Transparent }, RoundedCornerShape(6.dp))
                                .background(if (hover == i) Color(0xFFFBBF24).copy(alpha = 0.18f) else Color.Transparent)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            m.forEach { t ->
                                TileView(t, 30.dp, t in sel, t in s.last || (t in mine && changed), ghost = drag?.tiles?.contains(t) == true,
                                    modifier = dragMod(t)) { tapTable(t) }
                            }
                        }
                    }
                }
                if (!s.over && table.isEmpty()) Text(if (canPlay) "Steine hierher ziehen – oder antippen und dann hier tippen." else "Noch nichts ausgelegt.",
                    color = Color.White.copy(alpha = 0.6f))
                if (s.over && !g.finished && ctx.myTurn) Button(onClick = ::nextRound, enabled = !busy) { Text("▶  Runde ${g.round + 1} von ${g.rounds} starten") }
            }
        }
    }
    val rackArea: @Composable () -> Unit = {
        if (me >= 0 && !s.over) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .background(Brush.verticalGradient(listOf(WOOD_LIGHT, WOOD, WOOD_DARK)))
            .border(2.dp, if (drag != null && rackBounds.contains(drag!!.pos)) Color(0xFFFBBF24) else Color.Transparent,
                RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            .onGloballyPositioned { rackBounds = it.boundsInRoot() }
            .pointerInput(canPlay) { detectTapGestures { if (canPlay && sel.any { it !in rack }) backToRack() } }
            .padding(horizontal = 8.dp, vertical = 6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val drawn = s.drawn.getOrElse(me) { -1 }
                Rummy.sortRack(rack, byNumber).forEach { t ->
                    TileView(t, 36.dp, t in sel, false, newDraw = t == drawn, ghost = drag?.tiles?.contains(t) == true, modifier = dragMod(t)) { tapRack(t) }
                }
            }
        }
    }
    val back = canPlay && sel.any { it in mine && it !in rack }
    val mainButton: @Composable (Modifier, Boolean) -> Unit = { mod, compact ->
        if (canPlay && changed) BigButton("✓", "Fertig", Color(0xFF16A34A), mod, compact = compact) { submit() }
        else BigButton(if (s.pool.isEmpty()) "⏭" else "＋", if (s.pool.isEmpty()) "Passen" else "${s.pool.size}", Color(0xFF475569), mod, enabled = canPlay, compact = compact) { draw() }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { rootPos = it.positionInRoot() }) {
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
    // Gezogene Steine folgen dem Finger
    drag?.let { d ->
        val density = androidx.compose.ui.platform.LocalDensity.current
        val half = with(density) { 18.dp.toPx() }; val up = with(density) { 40.dp.toPx() }
        Row(Modifier.offset { IntOffset((d.pos.x - rootPos.x - half).roundToInt(), (d.pos.y - rootPos.y - up).roundToInt()) }
            .shadow(10.dp, RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            d.tiles.forEach { TileView(it, 36.dp, true, false, onClick = null) }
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
        canPlay -> "Du bist dran – Steine auf den Tisch ziehen (oder antippen, dann Ziel antippen)"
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

/** Ein Zahlenstein. */
@Composable
private fun TileView(t: Int, w: Dp, selected: Boolean, highlight: Boolean, newDraw: Boolean = false, ghost: Boolean = false,
                     modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(w * 0.18f)
    val joker = Rummy.isJoker(t)
    Box(
        modifier.alpha(if (ghost) 0.3f else 1f).offset(y = if (selected) (-6).dp else 0.dp)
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
