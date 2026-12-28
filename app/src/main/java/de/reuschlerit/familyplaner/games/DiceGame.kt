package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import kotlinx.coroutines.delay
import kotlin.random.Random

// ============================================================================
// 0.19.0: Würfelglück. Würfel antippen = festhalten; „Würfeln“ bis zu dreimal; dann ein Feld im Block wählen.
// ============================================================================

private val DICE_ACCENT = Color(0xFFD97706)

@Composable
fun DiceGame(ctx: GameCtx) {
    val g = ctx.g
    val st = g.dice ?: Dice.create(g.players)
    val context = LocalContext.current
    // Festhalten ist lokal, bis gewürfelt wird (der Server bekommt es mit dem nächsten Wurf)
    var held by remember(g.moves) { mutableStateOf(st.held) }
    var busy by remember(g.moves) { mutableStateOf(false) }
    var rolling by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(st.dice) }
    LaunchedEffect(st.dice, g.moves) {
        if (st.dice.any { it > 0 } && st.dice != shown) {
            rolling = true
            repeat(7) { i -> shown = st.dice.mapIndexed { j, v -> if (held.getOrElse(j) { false } || v == 0) v else Random.nextInt(1, 7) }; delay(45L + i * 12) }
            rolling = false
        }
        shown = st.dice
    }
    val myTurn = ctx.myTurn
    val me = ctx.myId
    val canRoll = myTurn && !busy && st.rolls < Dice.MAX_ROLLS
    val canTake = myTurn && !busy && st.rolls > 0 && !rolling

    fun roll() {
        val id = me ?: return
        busy = true
        Haptics.tap(context)
        ctx.move { cur -> if (cur.moves != g.moves) null else Dice.roll(cur.copy(dice = cur.dice?.copy(held = held)), id) }
    }
    fun take(f: DiceField) {
        val id = me ?: return
        busy = true
        Haptics.tap(context)
        ctx.move { cur -> if (cur.moves != g.moves) null else Dice.take(cur, id, f, ctx.name(id)) }
    }

    // 0.24.0: Würfel bleiben oben (quer: links) stehen, der Block füllt den Rest und passt ohne Scrollen auf den Bildschirm
    val table: @Composable () -> Unit = {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.background(Brush.verticalGradient(listOf(Color(0xFF065F46), Color(0xFF047857)))).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        g.finished -> Games.ranking(g).let { r -> if (r.size > 1 && r[0].second == r[1].second) "🤝 Unentschieden!" else r.firstOrNull()?.let { "🏆 ${ctx.name(it.first)} gewinnt mit ${it.second} Punkten!" } ?: "Spiel beendet" }
                        !myTurn -> "⏳ ${ctx.name(g.current)} würfelt … (Wurf ${st.rolls} von ${Dice.MAX_ROLLS})"
                        st.rolls == 0 -> "🎲 Du bist am Zug!"
                        st.rolls < Dice.MAX_ROLLS -> "Würfel festhalten oder ein Feld eintragen"
                        else -> "Keine Würfe mehr – wähle ein Feld"
                    }, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    shown.forEachIndexed { i, v ->
                        val isHeld = held.getOrElse(i) { false } && st.rolls > 0
                        Die(v, isHeld, rolling && !isHeld, Modifier.weight(1f, fill = false), enabled = myTurn && st.rolls in 1 until Dice.MAX_ROLLS && !busy) {
                            held = Dice.toggleHold(st.copy(held = held), i).held
                            Haptics.tap(context)
                        }
                    }
                }
                if (!g.finished) Button(
                    onClick = { roll() }, enabled = canRoll,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFBBF24), contentColor = Color(0xFF3B1D00)),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) { Text("🎲 Würfeln (${st.rolls}/${Dice.MAX_ROLLS})", fontWeight = FontWeight.Black, fontSize = 17.sp) }
            }
        }
    }
    val history: @Composable () -> Unit = {
        if (st.history.isNotEmpty()) Column(Modifier.padding(horizontal = 4.dp)) {
            Text("Zuletzt", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            st.history.take(6).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
    val offer = if (canTake) shown else null
    if (ctx.wide) Row(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(.62f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { table(); history() }
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            // Bis 4 Personen beide Hälften nebeneinander, sonst untereinander
            val split = g.players.size <= 4 && maxWidth >= 380.dp
            val row = rowHeight(maxHeight, if (split) LOWER_ROWS + 1 else ALL_ROWS)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (split) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetBlock(ctx, st, offer, row, Modifier.weight(1f), upper = true, lower = false, compact = true, onTake = ::take)
                    SheetBlock(ctx, st, offer, row, Modifier.weight(1f), upper = false, lower = true, compact = true, onTake = ::take)
                } else SheetBlock(ctx, st, offer, row, Modifier.fillMaxWidth(), upper = true, lower = true, compact = false, onTake = ::take)
            }
        }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        table()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val row = rowHeight(maxHeight, ALL_ROWS)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetBlock(ctx, st, offer, row, Modifier.fillMaxWidth(), upper = true, lower = true, compact = false, onTake = ::take)
                history()
            }
        }
    }
}

/** Zeilen: Namen, 6 Felder, Gesamt, Bonus, Summe – 7 Felder, Summe unten, Summe oben, Gesamt. */
private const val LOWER_ROWS = 10
private const val ALL_ROWS = 20

/** Zeilenhöhe so, dass der Block in den Platz passt; bei sehr wenig Platz bleibt er lesbar und lässt sich schieben. */
@Composable
private fun rowHeight(space: Dp, rows: Int): Dp {
    val min = 24.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    return ((space - 6.dp) / rows).coerceIn(min, maxOf(min, 44.dp))
}

@Composable
private fun Die(value: Int, held: Boolean, shaking: Boolean, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(shaking) {
        if (shaking) while (true) { tilt.animateTo(Random.nextInt(-18, 18).toFloat(), tween(60)) } else tilt.animateTo(0f, tween(120))
    }
    val lift = if (held) (-8).dp else 0.dp
    Box(
        modifier.size(52.dp).offset(y = lift).rotate(tilt.value).shadow(if (held) 10.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color.White, Color(0xFFF1F5F9))))
            .border(if (held) 3.dp else 0.dp, if (held) Color(0xFFFBBF24) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (value == 0) Text("?", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color(0xFF94A3B8))
        else Canvas(Modifier.fillMaxSize().padding(8.dp)) { drawPips(value) }
        if (held) Text("🔒", fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp))
    }
}

/** Schwarze Augen eines Würfels über die ganze Zeichenfläche. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPips(value: Int) {
    val r = size.minDimension * 0.115f
    val lo = 0.18f; val mid = 0.5f; val hi = 0.82f
    val pips = when (value) {
        1 -> listOf(mid to mid)
        2 -> listOf(lo to lo, hi to hi)
        3 -> listOf(lo to lo, mid to mid, hi to hi)
        4 -> listOf(lo to lo, hi to lo, lo to hi, hi to hi)
        5 -> listOf(lo to lo, hi to lo, mid to mid, lo to hi, hi to hi)
        else -> listOf(lo to lo, hi to lo, lo to mid, hi to mid, lo to hi, hi to hi)
    }
    pips.forEach { (x, y) -> drawCircle(Color.Black, r, Offset(size.width * x, size.height * y)) }
}

/** Zweite Spalte: was das Feld zählt (wie auf dem gedruckten Block). */
private fun worth(f: DiceField) = when (f) {
    DiceField.FULL_HOUSE -> "25 Punkte"
    DiceField.SMALL_STRAIGHT -> "30 Punkte"
    DiceField.LARGE_STRAIGHT -> "40 Punkte"
    DiceField.FIVE_KIND -> "50 Punkte"
    else -> "alle Augen"
}

/**
 * 0.24.0: Punkteblock als Tabelle wie auf Papier – eine Spalte je Person, oben Einser bis Sechser mit Bonus, unten die Figuren.
 * Mögliche Punkte stehen in der eigenen Spalte; antippen lässt sich die ganze Zeile.
 */
@Composable
private fun SheetBlock(
    ctx: GameCtx, st: DiceState, dice: List<Int>?, row: Dp, modifier: Modifier,
    upper: Boolean, lower: Boolean, compact: Boolean, onTake: (DiceField) -> Unit,
) {
    val g = ctx.g
    val me = ctx.myId
    val line = MaterialTheme.colorScheme.outlineVariant
    val strong = MaterialTheme.colorScheme.outline
    val sumBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val first = if (compact) 90.dp else 88.dp
    val second = if (compact) 0.dp else 66.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val font = with(density) { (row * .5f).coerceIn(12.dp, 17.dp).toSp() }
    val small = with(density) { (row * .42f).coerceIn(11.dp, if (compact) 12.dp else 14.dp).toSp() }

    @Composable
    fun Line(
        left: @Composable BoxScope.() -> Unit, right: String?, sum: Boolean = false, thick: Boolean = false, field: DiceField? = null,
        cell: @Composable (String) -> Unit,
    ) {
        val open = field != null && dice != null && me == g.current && field.name !in st.sheets[me].orEmpty()
        Row(
            Modifier.fillMaxWidth().height(row).background(if (sum) sumBg else Color.Transparent)
                .drawBehind { drawLine(if (thick) strong else line, Offset(0f, size.height), Offset(size.width, size.height), if (thick) 2.dp.toPx() else 1.dp.toPx()) }
                .then(if (open) Modifier.clickable { onTake(field!!) } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(if (right == null) first + second else first).padding(start = 6.dp), contentAlignment = Alignment.CenterStart, content = left)
            if (right != null && !compact) Text(right, Modifier.width(second), fontSize = small, maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
            g.players.forEach { p ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().background(if (p == g.current && !g.finished) DICE_ACCENT.copy(alpha = .10f) else Color.Transparent)
                        .drawBehind { drawLine(line, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) },
                    contentAlignment = Alignment.Center,
                ) { cell(p) }
            }
        }
    }
    @Composable
    fun Num(text: String, bold: Boolean = false, color: Color = MaterialTheme.colorScheme.onSurface) =
        Text(text, fontSize = font, maxLines = 1, softWrap = false, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color)
    @Composable
    fun Label(text: String, bold: Boolean = false) =
        Text(text, fontSize = small, maxLines = 1, softWrap = false, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    @Composable
    fun FieldCell(f: DiceField, p: String) {
        val v = st.sheets[p].orEmpty()[f.name]
        if (v != null) Num(v.toString(), bold = p == me)
        else if (p == me && dice != null && p == g.current) {
            val pts = Dice.score(f, dice)
            Box(
                Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(6.dp)).background(if (pts > 0) Color(0xFFFBBF24) else sumBg),
                contentAlignment = Alignment.Center,
            ) { if (pts > 0) Num("$pts", bold = true, color = Color(0xFF3B1D00)) else Num("0", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }

    Column(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface).border(1.5.dp, strong, RoundedCornerShape(10.dp))) {
        Line({ Label(if (upper) (if (lower) "Block" else "Oben") else "Unten", bold = true) }, null, sum = true, thick = true) { p ->
            Text(ctx.name(p), Modifier.padding(horizontal = 2.dp), fontSize = small, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (p == me || p == g.current) FontWeight.Black else FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        if (upper) {
            DiceField.entries.filter { it.upper }.forEachIndexed { i, f ->
                Line({
                    // Drei kleine Würfel wie auf dem Block
                    val s = (row - 8.dp).coerceIn(14.dp, 22.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(3) {
                            Canvas(Modifier.size(s).clip(RoundedCornerShape(4.dp)).background(Color.White).border(1.dp, Color(0xFF64748B), RoundedCornerShape(4.dp)).padding(2.dp)) { drawPips(i + 1) }
                        }
                    }
                }, f.label, thick = f == DiceField.SIXES, field = f) { p -> FieldCell(f, p) }
            }
            Line({ Label("Gesamt") }, "") { p -> Num("${Dice.upper(st.sheets[p].orEmpty())}") }
            Line({ Label(if (compact) "Bonus ab ${Dice.UPPER_BONUS_AT}" else "Bonus bei ${Dice.UPPER_BONUS_AT}") }, "+${Dice.UPPER_BONUS} Punkte") { p ->
                val sh = st.sheets[p].orEmpty()
                Num(if (Dice.bonus(sh) > 0) "+${Dice.UPPER_BONUS}" else "–", bold = Dice.bonus(sh) > 0)
            }
            Line({ Label("Summe", bold = true) }, "", sum = true, thick = true) { p -> val sh = st.sheets[p].orEmpty(); Num("${Dice.upper(sh) + Dice.bonus(sh)}", bold = true) }
        }
        if (lower) {
            DiceField.entries.filter { !it.upper }.forEach { f ->
                Line({ Label(f.label) }, worth(f), thick = f == DiceField.CHANCE, field = f) { p -> FieldCell(f, p) }
            }
            Line({ Label("Summe unten") }, "") { p -> val sh = st.sheets[p].orEmpty(); Num("${sh.values.sum() - Dice.upper(sh)}") }
            Line({ Label("Summe oben") }, "") { p -> val sh = st.sheets[p].orEmpty(); Num("${Dice.upper(sh) + Dice.bonus(sh)}") }
            Line({ Label("Gesamt", bold = true) }, "", sum = true) { p -> Num("${Dice.total(st.sheets[p].orEmpty())}", bold = true) }
        }
    }
}
