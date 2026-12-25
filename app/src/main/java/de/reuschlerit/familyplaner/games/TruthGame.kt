package de.reuschlerit.familyplaner.games

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import kotlin.random.Random

// ============================================================================
// 0.17.0: Wahrheit oder Pflicht. Wer dran ist, wählt, liest die Karte vor und tippt „Geschafft“ oder „Passen“.
// ============================================================================

private val TRUTH_COLOR = Color(0xFF2563EB)
private val DARE_COLOR = Color(0xFFDB2777)

@Composable
fun TruthGame(ctx: GameCtx) {
    val g = ctx.g
    val st = g.truth ?: TruthState()
    var card by remember(g.moves) { mutableStateOf<Int?>(null) }
    var busy by remember(g.moves) { mutableStateOf(false) }

    fun finish(ok: Boolean) {
        val c = card ?: return
        val me = ctx.myId ?: return
        busy = true
        ctx.move { cur -> if (cur.moves != g.moves) null else TruthOrDare.finish(cur, me, c, ok, ctx.name(me)) }
    }

    GamePanes(ctx, top = { TurnBanner(ctx) }, main = { mod ->
        if (!ctx.myTurn) { if (ctx.wide) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🎭", fontSize = 72.sp)
            Text(if (g.finished) "Spiel beendet" else "${ctx.name(g.current)} ist dran", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        } } else Box(if (ctx.wide) Modifier.verticalScroll(rememberScrollState()) else mod) {
            AnimatedContent(card, label = "card") { c ->
                if (c == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChoiceButton("🙊", "Wahrheit", TRUTH_COLOR, Modifier.weight(1f)) { card = TruthOrDare.draw(st, g.level, false, Random.nextInt()) }
                    ChoiceButton("💪", "Pflicht", DARE_COLOR, Modifier.weight(1f)) { card = TruthOrDare.draw(st, g.level, true, Random.nextInt()) }
                } else {
                    val tc = TruthBank.cards[c]
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(colors = CardDefaults.cardColors(containerColor = if (tc.dare) DARE_COLOR else TRUTH_COLOR), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (tc.dare) "💪 Pflicht" else "🙊 Wahrheit", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(12.dp))
                                Text(tc.text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 28.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { finish(false) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Passen") }
                            Button(onClick = { finish(true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("✓ Geschafft (+${TruthOrDare.points(tc.dare)})") }
                        }
                    }
                }
            }
        }
    }, bottom = {
        Scoreboard(ctx)
        Text("Runde ${g.round} von ${g.rounds} · ${g.level.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (st.history.isNotEmpty()) {
            Text("Zuletzt", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            st.history.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    })
}

@Composable
private fun ChoiceButton(emoji: String, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = color, modifier = modifier.height(150.dp), shadowElevation = 4.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(emoji, fontSize = 48.sp)
            Text(label, color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp)
        }
    }
}
