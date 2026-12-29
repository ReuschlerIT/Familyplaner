package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay
import kotlin.math.ceil

// ============================================================================
// 0.31.0: Kartenstapel. Jede Farbe hat zusätzlich ein eigenes Zeichen, damit man sie auch ohne Farbsehen unterscheiden kann.
// Züge der anderen (auch des Computers) werden Karte für Karte gezeigt.
// ============================================================================

private val PAINT = listOf(Color(0xFFDC2648), Color(0xFF2563EB), Color(0xFF15924B), Color(0xFFF5B800))
private val SIGNS = listOf("●", "■", "▲", "◆")
private val FELT = listOf(Color(0xFF155E63), Color(0xFF0B2F3A))

private object CardsMemory {
    /** Bis zu welchem Zug schon alles gezeigt wurde. */
    val shown = HashMap<String, Int>()
    /** Schon angesehenes Rundenergebnis je Spiel. */
    val round = mutableStateMapOf<String, Int>()
}

@Composable
fun CardsGame(ctx: GameCtx) {
    val g = ctx.g; val s = g.cards ?: return
    val id = ctx.item.id; val context = LocalContext.current
    val me = g.players.indexOf(ctx.myId)
    val last = s.last
    if (last != null && CardsMemory.round[id] != last.round) {
        CardsResult(ctx, last) { CardsMemory.round[id] = last.round; CardsMemory.shown[id] = g.moves }
        return
    }
    // Nachspielen: Schritte der anderen aus dem letzten Zug, dazu die Karte, die jeweils obenauf liegt
    val tops = remember(g.moves) {
        val b = s.before ?: return@remember emptyList()
        var top = b.top; var color = b.color
        s.log.filter { !it.keep }.map { a -> if (a.card >= 0) { top = a.card; color = if (a.wish >= 0) a.wish else Cards.color(a.card) }; Triple(a, top, color) }.filter { it.first.by != me }
    }
    var at by remember(id, g.moves) { mutableIntStateOf(if (CardsMemory.shown[id] == g.moves) tops.size else 0) }
    LaunchedEffect(id, g.moves) {
        while (at < tops.size) { delay(if (at == 0) 1100 else 1200); at++ }
        CardsMemory.shown[id] = g.moves
    }
    val replay = tops.getOrNull(at)
    val ready = ctx.myTurn && replay == null && !ctx.item.pending
    var note by remember(g.moves) { mutableStateOf<String?>(null) }
    var wishFor by remember(g.moves) { mutableStateOf<Int?>(null) }

    fun send(a: CardStep) {
        Haptics.tap(context)
        ctx.move { cur -> if (cur.moves != g.moves) null else Cards.act(cur, a, names = { ctx.name(it) }) }
    }
    fun tap(c: Int) {
        if (!ready) return
        if (!Cards.fits(s, c)) {
            Haptics.error(context)
            note = when { s.drew >= 0 -> "Jetzt darfst du nur die gezogene Karte legen."; s.pending > 0 -> "Hier hilft nur „Zwei ziehen“."; else -> "Passt nicht: Es muss ${Cards.COLORS[s.color]} oder dasselbe Zeichen sein." }
        } else if (Cards.isWish(c)) wishFor = c else send(CardStep(me, c))
    }
    fun draw() { if (ready && s.drew < 0) send(CardStep(me)) }

    val counts = if (replay != null && s.before != null) s.before!!.counts else s.hands.map { it.size }
    val status = when {
        g.finished -> "Spiel beendet"
        replay != null -> replay.first.let { a -> "${ctx.name(g.players[a.by])} " + if (a.card >= 0) "legt ${Cards.name(a.card, a.wish)}" else "zieht" }
        ctx.myTurn && ctx.item.pending -> "Zug wird übertragen …"
        note != null -> note!!
        ready && s.pending > 0 -> "Zieh ${s.pending} Karten – oder leg „Zwei ziehen“ dazu!"
        ready && s.drew >= 0 -> "${Cards.name(s.drew)} gezogen: legen oder behalten?"
        ready && s.hands[me].none { Cards.fits(s, it) } -> "Nichts passt – zieh eine Karte."
        ready -> "🌈 Du bist dran!"
        else -> "⏳ ${ctx.name(g.current)} ist am Zug"
    }

    val others: @Composable (Boolean) -> Unit = { vertical ->
        val chips: @Composable () -> Unit = {
            g.players.forEachIndexed { i, p ->
                val on = if (replay != null) replay.first.by == i else !g.finished && g.turn == i
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = if (on) .95f else .16f), contentColor = if (on) Color(0xFF0B2F3A) else Color.White,
                    border = if (on) BorderStroke(2.dp, Color(0xFFFACC15)) else null) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.background(Color.White, CircleShape)) { PlayerAvatar(ctx, p, 30.dp) }
                        Column(Modifier.padding(start = 7.dp)) {
                            Text(if (i == me) "Du" else ctx.name(p), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            Text(if (counts[i] == 1) "❗ 1 Karte" else "${counts[i]} Karten", style = MaterialTheme.typography.labelMedium, fontWeight = if (counts[i] == 1) FontWeight.Black else null)
                        }
                    }
                }
            }
        }
        if (vertical) Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
    val piles: @Composable (Dp) -> Unit = { w ->
        val top = replay?.second ?: s.top; val color = replay?.third ?: s.color
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(w * .3f)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CardBack(w, Modifier.clickable(enabled = ready && s.drew < 0, onClick = { draw() }).semantics { contentDescription = "Karte ziehen" })
                Text("${s.deck.size}", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelLarge)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Rahmen in der Farbe, die gerade gilt
                Box(Modifier.border(4.dp, PAINT[color], RoundedCornerShape(w * .2f)).padding(7.dp)) {
                    val pop = remember { Animatable(1f) }
                    LaunchedEffect(top) { pop.snapTo(.55f); pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
                    CardFace(top, w, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1 - pop.value) * 40 })
                }
                Text("${SIGNS[color]} ${Cards.COLORS[color]}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }
            if (g.players.size > 2) Text(if (s.dir > 0) "↻" else "↺", color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { contentDescription = if (s.dir > 0) "Reihum in Reihenfolge der Namen" else "Reihum rückwärts" })
        }
    }
    val info: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(status, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("Runde ${g.round} von ${g.rounds}" + (if (me >= 0) " · ${g.score(ctx.myId!!)} Punkte" else ""), color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelMedium)
        }
    }
    val action: @Composable () -> Unit = {
        // Immer gleich hoch, damit sich die Karten nicht verschieben
        Box(Modifier.height(50.dp), contentAlignment = Alignment.Center) {
            if (ready) Button(onClick = { if (s.drew >= 0) send(CardStep(me, keep = true)) else draw() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1F2937))) {
                Text(if (s.drew >= 0) "Behalten" else if (s.pending > 0) "${s.pending} Karten ziehen" else "Karte ziehen", fontWeight = FontWeight.Bold)
            }
        }
    }
    val hand: @Composable (Dp) -> Unit = { w -> if (me >= 0) Hand(Cards.sorted(s.hands[me]), w, lit = { ready && Cards.fits(s, it) }, dim = ready, fresh = s.drew, onTap = { tap(it) }) }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(FELT))) {
        if (ctx.wide) Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(150.dp)) { others(true) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { piles(minOf((maxHeight - 46.dp) / 1.45f, maxWidth / 3.4f, 120.dp)) }
                Column(Modifier.width(210.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { info(); action() }
            }
            hand(66.dp)
        } else Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            others(false)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { piles(minOf((maxHeight - 46.dp) / 1.45f, maxWidth / 3.4f, 130.dp)) }
            info(); action(); hand(76.dp)
        }
        YourTurnFlash(ctx.myTurn && replay == null, Modifier.matchParentSize())
    }
    wishFor?.let { c ->
        AlertDialog(onDismissRequest = { wishFor = null }, title = { Text("Welche Farbe wünschst du dir?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Cards.COLORS.forEachIndexed { i, name ->
                    val n = s.hands[me].count { it != c && Cards.color(it) == i }
                    Surface(onClick = { wishFor = null; send(CardStep(me, c, i)) }, shape = RoundedCornerShape(16.dp), color = PAINT[i], contentColor = ink(i), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${SIGNS[i]}  $name", Modifier.weight(1f), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                            Text(if (n == 1) "1 Karte" else "$n Karten", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }, confirmButton = {}, dismissButton = { TextButton(onClick = { wishFor = null }) { Text("Abbrechen") } })
    }
}

private fun ink(color: Int) = if (color == 3) Color(0xFF1F2937) else Color.White

/** Eigene Karten: überlappen, wenn es eng wird, notfalls in mehreren Reihen. */
@Composable
private fun Hand(cards: List<Int>, w: Dp, lit: (Int) -> Boolean, dim: Boolean, fresh: Int, onTap: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        if (cards.isEmpty()) return@BoxWithConstraints
        val min = 34.dp
        val fit = (((maxWidth - w) / min).toInt() + 1).coerceAtLeast(1)
        val rows = ceil(cards.size / fit.toFloat()).toInt()
        // Ab vier Reihen werden die Karten kleiner statt höher gestapelt
        val cw = if (rows > 3) w * .75f else w; val h = cw * 1.45f
        val per = ceil(cards.size / rows.toFloat()).toInt()
        val rowStep = if (rows == 1) h else h * .62f
        val step = if (per > 1) minOf(cw + 5.dp, (maxWidth - cw) / (per - 1)) else 0.dp
        Box(Modifier.width(step * (per - 1) + cw).height(rowStep * (rows - 1) + h + 12.dp)) {
            cards.forEachIndexed { i, c -> key(c) {
                val on = lit(c)
                CardFace(c, cw, Modifier.offset(step * (i % per), rowStep * (i / per) + if (on) 0.dp else 12.dp).clickable { onTap(c) }, faded = dim && !on, glow = c == fresh)
            } }
        }
    }
}

@Composable
private fun CardBack(w: Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(w * .14f)
    Box(Modifier.shadow(6.dp, shape).size(w, w * 1.45f).clip(shape).then(modifier).background(Brush.linearGradient(listOf(Color(0xFF312E81), Color(0xFF7C3AED)))).border(w * .05f, Color.White.copy(alpha = .9f), shape), contentAlignment = Alignment.Center) {
        Emoji("🌈", w * .42f)
    }
}

@Composable
private fun CardFace(c: Int, w: Dp, modifier: Modifier = Modifier, faded: Boolean = false, glow: Boolean = false) {
    val shape = RoundedCornerShape(w * .14f); val color = Cards.color(c); val type = Cards.type(c)
    val fill = if (color < 0) Brush.sweepGradient(PAINT + PAINT[0]) else Brush.linearGradient(listOf(lerp(PAINT[color], Color.White, .18f), PAINT[color], lerp(PAINT[color], Color.Black, .22f)))
    val fg = if (color < 0) Color(0xFF1F2937) else ink(color)
    fun sp(d: Dp, dens: androidx.compose.ui.unit.Density) = with(dens) { d.toSp() }
    val dens = LocalDensity.current
    Box(modifier.shadow(4.dp, shape).size(w, w * 1.45f).clip(shape).background(fill).border(w * .05f, if (glow) Color(0xFFFACC15) else Color.White, shape)
        .semantics(mergeDescendants = true) { contentDescription = Cards.name(c) }) {
        if (color < 0) Box(Modifier.align(Alignment.Center).size(w * .62f).background(Color.White.copy(alpha = .92f), CircleShape), contentAlignment = Alignment.Center) { Emoji("🎨", w * .36f) }
        else {
            val mark = when (type) { Cards.DRAW2 -> "+2"; Cards.SKIP -> "🚫"; Cards.REVERSE -> "⇄"; else -> "${type + 1}" }
            Text(mark, Modifier.align(Alignment.Center), color = fg, fontSize = sp(w * if (type == Cards.SKIP) .4f else .52f, dens), lineHeight = sp(w * .6f, dens), fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
            // Oben links bleibt auch bei überlappenden Karten sichtbar
            Text(if (type == Cards.SKIP) "✕" else mark, Modifier.align(Alignment.TopStart).padding(start = w * .1f, top = w * .06f), color = fg, fontSize = sp(w * .22f, dens), lineHeight = sp(w * .26f, dens), fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
            Text(SIGNS[color], Modifier.align(Alignment.BottomStart).padding(start = w * .1f, bottom = w * .06f), color = fg, fontSize = sp(w * .22f, dens), lineHeight = sp(w * .26f, dens), maxLines = 1)
        }
        if (faded) Box(Modifier.matchParentSize().background(Color(0xFF0B2F3A).copy(alpha = .45f)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardsResult(ctx: GameCtx, r: CardsRound, onNext: () -> Unit) {
    val g = ctx.g
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (g.finished) Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text(winnerText(g) { ctx.name(it) }, Modifier.padding(14.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CardFace(r.top, 60.dp)
                Column {
                    Text("Runde ${r.round}: ${ctx.name(g.players.getOrNull(r.winner))} gewinnt!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("+${r.points} Punkte für die Karten der anderen", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            r.hands.forEachIndexed { i, h -> if (i != r.winner) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { PlayerAvatar(ctx, g.players[i], 28.dp); Text(" ${ctx.name(g.players[i])}: ${h.sumOf(Cards::value)} Punkte übrig", fontWeight = FontWeight.SemiBold) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { Cards.sorted(h).forEach { CardFace(it, 34.dp) } }
            } }
            Scoreboard(ctx, "Gesamtpunkte")
        }
        if (!g.finished) Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Weiter zu Runde ${g.round} ▶", fontWeight = FontWeight.Bold) }
    }
}
