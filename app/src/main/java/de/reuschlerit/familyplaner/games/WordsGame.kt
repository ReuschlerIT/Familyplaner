package de.reuschlerit.familyplaner.games

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WordsGame(ctx: GameCtx) {
    val g = ctx.g
    val st = g.words ?: WordsState()
    val me = ctx.myId
    var ownWord by remember { mutableStateOf(false) }
    var guessWord by remember(g.moves) { mutableStateOf("") }
    val needsWord = st.word.isEmpty() || st.over
    val canGuess = ctx.myTurn && !needsWord && st.setter != me

    GamePanes(ctx, top = {
        TurnBanner(ctx)
        Text("Wort ${g.round} von ${g.rounds}" + if (st.hint.isNotBlank() && !needsWord) " · Tipp: ${st.hint}" else "",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

    }, main = { mod -> Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StickFigure(st.wrong, Words.maxWrong(g.level), solved = st.over && st.solvedBy != null, lost = st.over && st.solvedBy == null,
            modifier = Modifier.fillMaxWidth().then(if (ctx.wide) Modifier.weight(1f) else Modifier.height(220.dp)))
        if (st.word.isNotEmpty()) WordTiles(st, showAll = st.over || st.setter == me)
    } }, bottom = {
        if (st.word.isNotEmpty()) {
            Text("Fehlversuche: ${st.wrong} von ${Words.maxWrong(g.level)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (st.over) Text(
                if (st.solvedBy != null) "🎉 ${ctx.name(st.solvedBy)} hat „${st.word}“ erraten!" else "Das Wort war „${st.word}“." + (st.setter?.let { " ${ctx.name(it)} bekommt 15 Punkte." } ?: ""),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            if (st.setter == me && !st.over) Text("Das ist dein Wort – die anderen raten.", style = MaterialTheme.typography.bodyMedium)
        }

        if (ctx.myTurn && needsWord && !g.finished) {
            Text(if (st.word.isEmpty()) "Du startest das erste Wort:" else "Nächstes Wort – du bist dran:", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ctx.move { cur -> if (cur.moves != g.moves) null else Words.startRound(cur, me!!, null, ctx.name(me), (ctx.item.id.hashCode() xor cur.moves * 7919)) } },
                    modifier = Modifier.weight(1f)) { Text("🎲 Zufallswort") }
                if (g.players.size > 1) OutlinedButton(onClick = { ownWord = true }, modifier = Modifier.weight(1f)) { Text("✍️ Selbst ausdenken") }
            }
        }

        if (canGuess) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Words.LETTERS.forEach { c ->
                    val used = c in st.guessed
                    val hit = used && c in st.word
                    FilledTonalButton(
                        onClick = { ctx.move { cur -> if (cur.moves != g.moves) null else Words.guess(cur, me!!, c.toString(), ctx.name(me)) } },
                        enabled = !used, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(42.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            disabledContainerColor = if (hit) Color(0xFF16A34A).copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
                        ),
                    ) { Text(c.toString(), fontWeight = FontWeight.Bold) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(guessWord, { guessWord = it.take(20) }, label = { Text("Ganzes Wort raten") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                Spacer(Modifier.width(8.dp))
                Button(onClick = { val w = guessWord; ctx.move { cur -> if (cur.moves != g.moves) null else Words.guess(cur, me!!, w, ctx.name(me)) } }, enabled = guessWord.trim().length >= 2) { Text("Raten") }
            }
            Text("Ein Buchstabe oder ein Wort pro Zug. Ein falsches Wort zählt als Fehlversuch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (ctx.myTurn && st.setter == me && !needsWord) {
            Text("Du hast das Wort ausgedacht und rätst nicht mit.", style = MaterialTheme.typography.bodyMedium)
        }
        if (st.guessed.isNotEmpty() && !canGuess) Text("Geraten: " + st.guessed.toList().joinToString(" "), style = MaterialTheme.typography.bodySmall)
        Scoreboard(ctx)
    })

    if (ownWord) OwnWordDialog(onDismiss = { ownWord = false }) { word, hint ->
        ownWord = false
        ctx.move { cur -> if (cur.moves != g.moves) null else Words.startRound(cur, me!!, word to hint, ctx.name(me), 0) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordTiles(st: WordsState, showAll: Boolean) {
    // Lange Wörter brechen in die nächste Zeile um, statt über den Bildschirmrand hinauszulaufen.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        val size = if (st.word.length > 11) 26.dp else 30.dp
        st.word.forEach { c ->
            val open = c in st.guessed || showAll
            val flip by animateFloatAsState(if (open) 0f else 180f, tween(500), label = "flip")
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (open && c in st.guessed) MaterialTheme.colorScheme.primaryContainer else if (open) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.padding(2.dp).size(size, size + 10.dp).graphicsLayer { rotationY = flip; cameraDistance = 12 * density },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (flip < 90f && open) Text(c.toString(), fontSize = if (size < 30.dp) 16.sp else 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun OwnWordDialog(onDismiss: () -> Unit, onOk: (String, String) -> Unit) {
    var word by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    val ok = Words.validWord(word)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wort ausdenken") },
        text = {
            Column {
                Text("Die anderen raten dein Wort. Du bekommst 15 Punkte, wenn es niemand errät.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(word, { word = it.take(20) }, label = { Text("Wort (3–20 Buchstaben)") }, singleLine = true, isError = word.isNotEmpty() && !ok,
                    supportingText = { if (word.isNotEmpty() && !ok) Text("Nur Buchstaben, keine Leer- oder Sonderzeichen.") },
                    modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(hint, { hint = it.take(40) }, label = { Text("Tipp (optional, z. B. „Tier“)") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onOk(word, hint) }, enabled = ok) { Text("Los") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/**
 * Freundliches Strichmännchen (ohne Galgen): mit jedem Fehlversuch wird ein Stück gemalt.
 * Erraten → es springt und lacht. Nicht erraten → eine Regenwolke zieht auf (niemandem passiert etwas).
 */
@Composable
fun StickFigure(wrong: Int, maxWrong: Int, solved: Boolean, lost: Boolean, modifier: Modifier = Modifier) {
    val parts = 10
    val shown = if (maxWrong == 0) 0f else wrong * parts.toFloat() / maxWrong
    val progress by animateFloatAsState(shown, tween(700, easing = FastOutSlowInEasing), label = "draw")
    val inf = rememberInfiniteTransition(label = "fig")
    val jump by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "jump")
    val rain by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "rain")
    val sway by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    val ink = MaterialTheme.colorScheme.onSurface
    val grass = Color(0xFF65A30D)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val cx = w / 2f
        val unit = h / 10f
        val lift = if (solved) -jump * unit * 0.8f else 0f
        val stroke = unit * 0.22f
        fun part(i: Int): Float = (progress - i).coerceIn(0f, 1f)
        fun line(a: Offset, b: Offset, p: Float, color: Color = ink) { if (p > 0f) drawLine(color, a, a + (b - a) * p, stroke, StrokeCap.Round) }

        // 0: Hügel
        if (part(0) > 0f || solved) drawArc(grass, 180f, 180f * (if (solved) 1f else part(0)), false, Offset(cx - unit * 4f, h - unit * 1.2f), Size(unit * 8f, unit * 2f), style = Stroke(stroke * 1.4f, cap = StrokeCap.Round))
        val p = Offset(cx, h - unit * 1.2f + lift)
        val hip = p + Offset(0f, -unit * 2.6f)
        val neck = hip + Offset(0f, -unit * 2.6f)
        val head = neck + Offset(0f, -unit * 1.1f)
        val armY = neck + Offset(0f, unit * 0.6f)
        val all = if (solved) 1f else 0f
        // 1: Kopf
        val ph = maxOf(part(1), all)
        if (ph > 0f) drawArc(ink, -90f, 360f * ph, false, head - Offset(unit, unit), Size(unit * 2f, unit * 2f), style = Stroke(stroke, cap = StrokeCap.Round))
        // 2: Körper
        line(neck, hip, maxOf(part(2), all))
        // 3/4: Arme (bei Sieg nach oben)
        val armUp = if (solved) -1f else 0.4f + sway * 0.1f
        line(armY, armY + Offset(-unit * 1.8f, unit * 1.4f * armUp), maxOf(part(3), all))
        line(armY, armY + Offset(unit * 1.8f, unit * 1.4f * armUp), maxOf(part(4), all))
        // 5/6: Beine
        line(hip, p + Offset(-unit * 1.3f, 0f), maxOf(part(5), all))
        line(hip, p + Offset(unit * 1.3f, 0f), maxOf(part(6), all))
        // 7: Augen
        if (maxOf(part(7), all) > 0.5f) {
            drawCircle(ink, unit * 0.14f, head + Offset(-unit * 0.38f, -unit * 0.2f))
            drawCircle(ink, unit * 0.14f, head + Offset(unit * 0.38f, -unit * 0.2f))
        }
        // 8: Mund (lacht bei Sieg, sonst unsicher)
        if (maxOf(part(8), all) > 0f) {
            if (solved) drawArc(ink, 20f, 140f, false, head + Offset(-unit * 0.55f, -unit * 0.35f), Size(unit * 1.1f, unit * 0.9f), style = Stroke(stroke * 0.7f, cap = StrokeCap.Round))
            else drawArc(ink, 200f, 140f, false, head + Offset(-unit * 0.5f, unit * 0.35f), Size(unit, unit * 0.6f), style = Stroke(stroke * 0.7f, cap = StrokeCap.Round))
        }
        // 9: Mütze
        val pc = maxOf(part(9), all)
        if (pc > 0f) {
            val top = head + Offset(0f, -unit * 2.1f)
            line(head + Offset(-unit * 0.9f, -unit * 0.75f), top, pc, Color(0xFFDC2626))
            line(top, head + Offset(unit * 0.9f, -unit * 0.75f), pc, Color(0xFFDC2626))
            if (pc >= 1f) drawCircle(Color(0xFFFACC15), unit * 0.28f, top)
        }
        if (lost) rainCloud(Offset(cx, unit * 0.9f), unit, rain)
        if (solved) sunRays(Offset(w * 0.82f, unit * 1.6f), unit, jump)
    }
}

private fun DrawScope.rainCloud(c: Offset, u: Float, t: Float) {
    val cloud = Color(0xFF94A3B8)
    drawCircle(cloud, u * 0.8f, c + Offset(-u * 0.8f, 0f))
    drawCircle(cloud, u * 1.0f, c + Offset(0f, -u * 0.3f))
    drawCircle(cloud, u * 0.75f, c + Offset(u * 0.85f, 0f))
    repeat(7) { i ->
        val x = c.x - u * 1.4f + i * u * 0.45f
        val y = c.y + u * 0.6f + ((t + i * 0.37f) % 1f) * u * 2.2f
        drawLine(Color(0xFF3B82F6), Offset(x, y), Offset(x - u * 0.1f, y + u * 0.35f), u * 0.08f, StrokeCap.Round)
    }
}

private fun DrawScope.sunRays(c: Offset, u: Float, t: Float) {
    drawCircle(Color(0xFFFACC15), u * 0.7f, c)
    repeat(8) { i ->
        val a = i * PI / 4 + t * 0.4
        val r1 = u * 0.95f; val r2 = u * (1.3f + 0.15f * t)
        drawLine(Color(0xFFFACC15), c + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), c + Offset((cos(a) * r2).toFloat(), (sin(a) * r2).toFloat()), u * 0.12f, StrokeCap.Round)
    }
}
