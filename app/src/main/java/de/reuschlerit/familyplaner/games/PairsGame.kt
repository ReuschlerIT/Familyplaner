package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.ui.components.ServerImage
import de.reuschlerit.familyplaner.ui.theme.parseColor
import kotlinx.coroutines.delay

// ============================================================================
// 0.25.0: Familien-Paare. Alle Karten passen ohne Scrollen auf den Bildschirm. Züge der anderen werden nachgespielt.
// ============================================================================

private object PairsMemory {
    /** Erste aufgedeckte Karte: bleibt offen, auch wenn man das Spiel kurz verlässt (kein Spicken). */
    val first = HashMap<String, Int>()
    /** Bis zu welchem Zug schon alles gezeigt wurde. */
    val shown = HashMap<String, Int>()
}

@Composable
fun PairsGame(ctx: GameCtx) {
    val g = ctx.g
    val s = g.pairs ?: return
    val id = ctx.item.id
    val context = LocalContext.current
    val turnKey = "$id-${g.moves}"
    var first by remember(turnKey) { mutableStateOf(PairsMemory.first[turnKey]) }
    var open by remember(id) { mutableStateOf(emptyList<Int>()) }
    var shown by remember(id) {
        // Beim ersten Öffnen alles nachspielen, was seit dem eigenen letzten Zug passiert ist
        mutableIntStateOf(PairsMemory.shown[id] ?: if (g.finished) g.moves else s.log.lastOrNull { it.by == ctx.myId }?.move ?: 0)
    }
    val pending = s.log.filter { it.move > shown }
    LaunchedEffect(id, s.log.lastOrNull()?.move) {
        for (t in s.log) {
            if (t.move <= shown) continue
            val match = s.cards[t.a] == s.cards[t.b]
            if (t.by == ctx.myId) open = listOf(t.a, t.b) else { open = listOf(t.a); delay(650); open = listOf(t.a, t.b) }
            if (match && t.by == ctx.myId) Haptics.success(context)
            delay(if (match) 750 else 1500)
            shown = t.move; PairsMemory.shown[id] = t.move
            open = emptyList()
            if (!match) delay(250)
        }
    }
    // Fotos vorab laden, damit sie beim Umdrehen gleich da sind
    val url = LocalMediaUrl.current
    LaunchedEffect(id) { if (s.gallery) s.motifs.forEach { m -> url(m, true)?.let { context.imageLoader.enqueue(ImageRequest.Builder(context).data(it).build()) } } }

    val ready = ctx.myTurn && pending.isEmpty() && open.isEmpty() && !ctx.item.pending
    fun tap(i: Int) {
        if (!ready || s.owner[i] >= 0) return
        val a = first
        if (a == i) return
        Haptics.tap(context)
        if (a == null) { first = i; PairsMemory.first[turnKey] = i; return }
        val me = ctx.myId ?: return
        ctx.move { cur -> if (cur.moves != g.moves) null else Pairs.turn(cur, me, a, i, ctx.name(me)) }
    }

    val hidden = pending.flatMap { listOf(it.a, it.b) }.toSet()
    val head: @Composable () -> Unit = {
        Text(
            when {
                g.finished && pending.isEmpty() -> if (g.players.size == 1) "🎉 Geschafft – alle Paare gefunden!" else winnerText(g) { ctx.name(it) }
                pending.isNotEmpty() && pending[0].by != ctx.myId -> "👀 ${ctx.name(pending[0].by)} deckt auf …"
                pending.isNotEmpty() -> "Schau genau hin!"
                ctx.myTurn && ctx.item.pending -> "Zug wird übertragen …"
                ctx.myTurn && first != null -> "Und die zweite Karte?"
                ctx.myTurn && s.retry -> "💪 Du hast noch einen Versuch!"
                ctx.myTurn && s.streak > 0 -> "⭐ Paar gefunden – du bist noch einmal dran!"
                ctx.myTurn -> "🎴 Du bist am Zug – decke zwei Karten auf"
                else -> "⏳ ${ctx.name(g.current)} ist am Zug"
            }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    val table: @Composable (Modifier, Boolean) -> Unit = { mod, wide ->
        BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
            val n = s.cards.size
            // Spaltenzahl mit den größten Karten
            val cols = (2..n).filter { n % it == 0 }.maxByOrNull { c -> minOf(maxWidth / c, maxHeight / (n / c)).value } ?: 4
            val side = minOf(maxWidth / cols, maxHeight / (n / cols), 190.dp)
            Column {
                (0 until n).chunked(cols).forEach { row ->
                    Row { row.forEach { i ->
                        val won = s.owner[i].takeIf { it >= 0 && i !in hidden }
                        val color = won?.let { o -> parseColor(ctx.member(g.players.getOrNull(o))?.color ?: "#9CA3AF") }
                        PairCard(s, i, side, faceUp = won != null || i in open || (i == first && pending.isEmpty()), won = color, enabled = ready && won == null) { tap(i) }
                    } }
                }
            }
        }
    }
    if (ctx.wide) Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        table(Modifier.weight(1f).fillMaxHeight(), true)
        Column(Modifier.width(210.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { head(); ScoreChips(ctx, vertical = true) { "${Pairs.found(g, it)} Paare" } }
    } else Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        head(); ScoreChips(ctx) { "${Pairs.found(g, it)} Paare" }
        table(Modifier.weight(1f).fillMaxWidth(), false)
    }
    YourTurnFlash(ctx.myTurn && pending.none { it.by != ctx.myId }, Modifier.fillMaxSize())
}

/** Punktestand als kleine Leiste; wer dran ist, ist umrandet. */
@Composable
fun ScoreChips(ctx: GameCtx, vertical: Boolean = false, sub: (String) -> String) {
    val g = ctx.g
    val chips: @Composable () -> Unit = {
        g.players.forEach { p ->
            val on = !g.finished && p == g.current
            Surface(shape = RoundedCornerShape(16.dp), color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (on) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(ctx, p, 28.dp)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text((if (p == ctx.myId) "Du" else ctx.name(p)) + " · ${g.score(p)}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text(sub(p), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
    if (vertical) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
    else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
}

private val FACES = listOf(0xFFFDE68A, 0xFFBFDBFE, 0xFFBBF7D0, 0xFFFBCFE8, 0xFFDDD6FE, 0xFFFED7AA, 0xFFA5F3FC, 0xFFE9D5FF, 0xFFFECACA, 0xFFD9F99D).map { Color(it) }

@Composable
private fun PairCard(s: PairsState, i: Int, side: Dp, faceUp: Boolean, won: Color?, enabled: Boolean, onTap: () -> Unit) {
    val rot by animateFloatAsState(if (faceUp) 180f else 0f, tween(320), label = "flip")
    val motif = s.cards[i]
    val shape = RoundedCornerShape(side * .14f)
    Box(
        Modifier.size(side).padding(side * .035f).graphicsLayer { rotationY = rot; cameraDistance = 14 * density }.alpha(if (won != null && rot > 170f) .72f else 1f)
            .clip(shape).clickable(enabled = enabled, onClick = onTap).semantics { contentDescription = "Karte ${i + 1}" + if (faceUp) " offen" else "" },
        contentAlignment = Alignment.Center,
    ) {
        if (rot < 90f) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF6366F1), Color(0xFFDB2777)))).border(side * .03f, Color.White.copy(alpha = .55f), shape), contentAlignment = Alignment.Center) {
            Emoji("❔", side * .4f)
        } else Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }.background(FACES[motif % FACES.size]).border(side * .04f, won ?: Color.White, shape), contentAlignment = Alignment.Center) {
            if (s.gallery) {
                // Nummer darunter, falls ein Foto inzwischen gelöscht ist
                Text("${motif + 1}", fontWeight = FontWeight.Black, color = Color(0xFF1F2937), style = MaterialTheme.typography.headlineSmall)
                ServerImage(s.motifs[motif], thumb = true, modifier = Modifier.fillMaxSize().padding(side * .04f).clip(shape))
            } else Emoji(s.motifs[motif], side * .52f)
        }
    }
}

/** Emoji in fester Größe, unabhängig von der Schriftgröße des Geräts. */
@Composable
fun Emoji(text: String, size: Dp) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text, fontSize = sp, lineHeight = sp * 1.2f, maxLines = 1, softWrap = false)
}
