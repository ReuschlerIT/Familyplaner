package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
private val DICE_COLORS = listOf(Color(0xFFEF4444), Color(0xFF3B82F6), Color(0xFF22C55E), Color(0xFFA855F7), Color(0xFFF59E0B))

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

    GamePanes(ctx, top = { if (!ctx.wide) TurnBanner(ctx) }, main = { mod -> Column(if (ctx.wide) Modifier.verticalScroll(rememberScrollState()) else mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ctx.wide) TurnBanner(ctx)
        // Würfeltisch
        Surface(shape = RoundedCornerShape(24.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.background(Brush.verticalGradient(listOf(Color(0xFF065F46), Color(0xFF047857)))).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    shown.forEachIndexed { i, v ->
                        val isHeld = held.getOrElse(i) { false } && st.rolls > 0
                        Die(v, isHeld, DICE_COLORS[i], rolling && !isHeld, Modifier.weight(1f, fill = false), enabled = myTurn && st.rolls in 1 until Dice.MAX_ROLLS && !busy) {
                            held = Dice.toggleHold(st.copy(held = held), i).held
                            Haptics.tap(context)
                        }
                    }
                }
                Text(
                    when {
                        g.finished -> "Spiel beendet"
                        !myTurn -> "${ctx.name(g.current)} würfelt … (Wurf ${st.rolls} von ${Dice.MAX_ROLLS})"
                        st.rolls == 0 -> "Tippe auf „Würfeln“"
                        st.rolls < Dice.MAX_ROLLS -> "Würfel antippen zum Festhalten · oder unten ein Feld wählen"
                        else -> "Keine Würfe mehr – wähle ein Feld"
                    }, color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                Button(
                    onClick = { roll() }, enabled = canRoll,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFBBF24), contentColor = Color(0xFF3B1D00)),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("🎲 Würfeln (${st.rolls}/${Dice.MAX_ROLLS})", fontWeight = FontWeight.Black, fontSize = 18.sp) }
            }
        }
    } }, bottom = {
        DiceSheet(ctx, st, if (canTake) shown else null, onTake = ::take)
        if (st.history.isNotEmpty()) {
            Text("Zuletzt", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            st.history.take(6).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    })
}

@Composable
private fun Die(value: Int, held: Boolean, color: Color, shaking: Boolean, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(shaking) {
        if (shaking) while (true) { tilt.animateTo(Random.nextInt(-18, 18).toFloat(), tween(60)) } else tilt.animateTo(0f, tween(120))
    }
    val lift = if (held) (-8).dp else 0.dp
    Box(
        modifier.size(56.dp).offset(y = lift).rotate(tilt.value).shadow(if (held) 10.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color.White, Color(0xFFF1F5F9))))
            .border(if (held) 3.dp else 0.dp, if (held) Color(0xFFFBBF24) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (value == 0) Text("?", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color(0xFF94A3B8))
        else Canvas(Modifier.fillMaxSize().padding(9.dp)) {
            val r = size.minDimension * 0.11f
            val lo = 0.18f; val mid = 0.5f; val hi = 0.82f
            val pips = when (value) {
                1 -> listOf(mid to mid)
                2 -> listOf(lo to lo, hi to hi)
                3 -> listOf(lo to lo, mid to mid, hi to hi)
                4 -> listOf(lo to lo, hi to lo, lo to hi, hi to hi)
                5 -> listOf(lo to lo, hi to lo, mid to mid, lo to hi, hi to hi)
                else -> listOf(lo to lo, hi to lo, lo to mid, hi to mid, lo to hi, hi to hi)
            }
            pips.forEach { (x, y) -> drawCircle(color, r, Offset(size.width * x, size.height * y)) }
        }
        if (held) Text("🔒", fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp))
    }
}

/** Block mit allen Spielern; in der eigenen Spalte werden mögliche Punkte zum Antippen angeboten. */
@Composable
private fun DiceSheet(ctx: GameCtx, st: DiceState, dice: List<Int>?, onTake: (DiceField) -> Unit) {
    val g = ctx.g
    val me = ctx.myId
    val cols = g.players
    FpCardLike {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                SheetCell("", header = true, width = 128)
                DiceField.entries.forEach { f ->
                    SheetCell(f.label, width = 128, bold = false)
                    if (f == DiceField.SIXES) { SheetCell("Bonus (ab ${Dice.UPPER_BONUS_AT})", width = 128, muted = true) }
                }
                SheetCell("Summe", width = 128, bold = true)
            }
            cols.forEach { p ->
                val sheet = st.sheets[p].orEmpty()
                val mine = p == me && dice != null && p == g.current
                Column(Modifier.background(if (p == g.current && !g.finished) DICE_ACCENT.copy(alpha = .08f) else Color.Transparent)) {
                    SheetCell(ctx.name(p).take(8), header = true, width = 64)
                    DiceField.entries.forEach { f ->
                        val v = sheet[f.name]
                        if (v != null) SheetCell(v.toString(), width = 64)
                        else if (mine) {
                            val pts = Dice.score(f, dice!!)
                            SheetCell(if (pts == 0) "✗ 0" else "+$pts", width = 64, offer = true, zero = pts == 0) { onTake(f) }
                        } else SheetCell("–", width = 64, muted = true)
                        if (f == DiceField.SIXES) SheetCell(if (Dice.bonus(sheet) > 0) "+${Dice.UPPER_BONUS}" else "${Dice.upper(sheet)}/${Dice.UPPER_BONUS_AT}", width = 64, muted = Dice.bonus(sheet) == 0)
                    }
                    SheetCell(Dice.total(sheet).toString(), width = 64, bold = true)
                }
            }
        }
    }
}

@Composable
private fun FpCardLike(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.padding(8.dp)) { content() }
    }
}

@Composable
private fun SheetCell(
    text: String, width: Int, header: Boolean = false, bold: Boolean = false, muted: Boolean = false,
    offer: Boolean = false, zero: Boolean = false, onClick: (() -> Unit)? = null,
) {
    val bg = when { offer && !zero -> DICE_ACCENT.copy(alpha = .22f); offer -> MaterialTheme.colorScheme.surfaceContainerHighest; else -> Color.Transparent }
    Box(
        Modifier.width(width.dp).height(34.dp).padding(1.dp).clip(RoundedCornerShape(8.dp)).background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = if (width > 100) Alignment.CenterStart else Alignment.Center,
    ) {
        Text(
            text, modifier = Modifier.padding(horizontal = 6.dp), maxLines = 1,
            fontWeight = if (header || bold || (offer && !zero)) FontWeight.Bold else FontWeight.Normal,
            color = when { muted -> MaterialTheme.colorScheme.onSurfaceVariant; offer && !zero -> Color(0xFF92400E); else -> MaterialTheme.colorScheme.onSurface },
            style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
        )
    }
}
