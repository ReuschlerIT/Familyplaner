package de.reuschlerit.familyplaner.games

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.delay

private fun categoryEmoji(c: String) = when (c) {
    "Tiere" -> "🦁"; "Natur & Weltall" -> "🪐"; "Erde & Länder" -> "🌍"; "Essen & Trinken" -> "🍕"
    "Sport & Spiel" -> "⚽"; "Wissen & Technik" -> "💡"; "Sprache & Märchen" -> "📚"
    "Geschichte" -> "🏰"; "Musik & Kunst" -> "🎨"; "Körper & Gesundheit" -> "🩺"; "Berufe & Alltag" -> "👷"; Quiz.MATH -> "🔢"; else -> "❓"
}

@Composable
fun QuizGame(ctx: GameCtx) {
    val g = ctx.g
    val st = g.quiz ?: QuizState()
    // Lokaler Ablauf eines Zuges (wird bei jedem neuen Spielstand zurückgesetzt)
    var category by remember(g.moves) { mutableStateOf(st.category) }
    var questions by remember(g.moves) { mutableStateOf(st.questions) }
    var playing by remember(g.moves) { mutableStateOf(false) }

    // Ein Aufbau für beide Formate: Die laufende Frage samt Restzeit bleibt beim Drehen erhalten
    Row(Modifier.fillMaxSize().padding(if (ctx.wide) 8.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (ctx.wide) 8.dp else 12.dp)) {
        if (!ctx.wide) TurnBanner(ctx)
        if (!g.finished) Text("Runde ${g.round} von ${g.rounds}" + (st.category?.let { " · ${categoryEmoji(it)} $it" } ?: ""),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            ctx.myTurn && playing && questions.isNotEmpty() -> QuizPlay(ctx, questions, if (st.questions.isNotEmpty()) st.picks else emptyMap()) { points, picks ->
                val me = ctx.myId ?: return@QuizPlay
                ctx.move { cur -> if (cur.moves != g.moves) null else Quiz.submit(cur, me, category, questions, points, ctx.name(me), picks) }
            }
            ctx.myTurn && questions.isEmpty() -> {
                Text("Du beginnst die Runde – wähle eine Kategorie:", style = MaterialTheme.typography.titleMedium)
                Quiz.offer(ctx.item.id.hashCode() + g.round * 7919).forEachIndexed { i, c ->
                    // Karten springen nacheinander herein; der Zielwert ist immer „sichtbar“
                    var shown by remember(c, g.round) { mutableStateOf(false) }
                    LaunchedEffect(c, g.round) { delay(i * 120L); shown = true }
                    val appear by animateFloatAsState(if (shown) 1f else 0.6f, spring(dampingRatio = 0.55f), label = "cat")
                    OutlinedCard(onClick = {
                        category = c
                        questions = Quiz.pick(c, g.level, st.used, ctx.item.id.hashCode() * 31 + g.round)
                        playing = true
                    }, modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = appear; scaleY = appear; alpha = ((appear - 0.6f) / 0.4f).coerceIn(0.3f, 1f) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(categoryEmoji(c), fontSize = 30.sp)
                            Text(c, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            }
            ctx.myTurn -> {
                Text("${ctx.name(g.players[Quiz.starter(g.round, g.players.size)])} hat ${categoryEmoji(st.category ?: "")} ${st.category} gewählt. Du bekommst dieselben ${questions.size} Fragen.",
                    style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { playing = true }, modifier = Modifier.fillMaxWidth()) { Text("Fragen starten (${Quiz.seconds(g.level)} s pro Frage)") }
            }
        }
        if (!playing && !ctx.wide) {
            if (st.results.isNotEmpty()) RoundResults(ctx, st)
            Scoreboard(ctx)
        }
        if (ctx.wide && !ctx.myTurn) TurnBanner(ctx)
    }
    if (ctx.wide && !playing) Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ctx.myTurn) TurnBanner(ctx)
        if (st.results.isNotEmpty()) RoundResults(ctx, st)
        Scoreboard(ctx)
    }
    }
}

@Composable
private fun RoundResults(ctx: GameCtx, st: QuizState) {
    de.reuschlerit.familyplaner.ui.components.FpCard {
        Text("Diese Runde", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        st.results.forEach { (p, pts) ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(ctx.name(p), Modifier.weight(1f))
                Text(pts.joinToString(" ") { if (it > 0) "✅" else "❌" })
                Text("+${pts.sum()}", Modifier.width(48.dp), textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QuizPlay(ctx: GameCtx, questions: List<QuizQuestion>, others: Map<String, List<Int>>, onDone: (List<Int>, List<Int>) -> Unit) {
    val level = ctx.g.level
    val total = Quiz.seconds(level)
    var index by remember { mutableIntStateOf(0) }
    val points = remember { mutableStateListOf<Int>() }
    val picks = remember { mutableStateListOf<Int>() }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var timedOut by remember { mutableStateOf(false) }
    // Restzeit 1 → 0 nach echter Uhrzeit (unabhängig von „Animationen entfernen“ am Handy)
    var left by remember { mutableFloatStateOf(1f) }
    var finished by remember { mutableStateOf(false) }

    val q = questions.getOrNull(index)
    val answers = remember(index) { q?.let { Quiz.shuffledAnswers(it, ctx.g.round) }.orEmpty() }
    val revealed = chosen != null || timedOut

    LaunchedEffect(index) {
        if (q == null) return@LaunchedEffect
        chosen = null; timedOut = false
        left = 1f
        val start = System.currentTimeMillis()
        while (chosen == null) {
            left = (1f - (System.currentTimeMillis() - start) / (total * 1000f)).coerceAtLeast(0f)
            if (left <= 0f) { timedOut = true; points += 0; picks += -1; break }
            delay(50)
        }
    }
    LaunchedEffect(revealed, index) {
        if (!revealed) return@LaunchedEffect
        delay(if (others.isEmpty()) 1600 else 2600)   // etwas länger, wenn Profilbilder der anderen erscheinen
        if (index < questions.lastIndex) index++ else finished = true
    }
    if (finished) {
        LaunchedEffect(Unit) { delay(1800); onDone(points.toList(), picks.toList()) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val right = points.count { it > 0 }
            Text(if (right == questions.size) "🌟" else if (right > 0) "👍" else "🙈", fontSize = 64.sp)
            Text("$right von ${questions.size} richtig", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("+${points.sum()} Punkte", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text("Wird gespeichert …", style = MaterialTheme.typography.bodySmall)
        }
        if (points.all { it > 0 }) Confetti(Modifier.fillMaxWidth().height(300.dp))
        return
    }
    if (q == null) return

    Text("Frage ${index + 1} von ${questions.size}", style = MaterialTheme.typography.labelLarge)
    val barColor by animateColorAsState(if (left < 0.25f) Color(0xFFEF4444) else if (left < 0.5f) Color(0xFFF59E0B) else Color(0xFF10B981), label = "bar")
    LinearProgressIndicator(progress = { left }, modifier = Modifier.fillMaxWidth().height(10.dp), color = barColor, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
    Text("${kotlin.math.ceil(left * total).toInt()} s", style = MaterialTheme.typography.labelMedium, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
    AnimatedContent(index, transitionSpec = { (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut()) }, label = "q") { i ->
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Text(questions[i].q, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(20.dp))
        }
    }
    answers.chunked(if (ctx.wide) 2 else 1).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { (orig, text) -> key(orig) {
        val isRight = orig == q.correct
        val isChosen = chosen == orig
        val shake = remember(index) { Animatable(0f) }
        LaunchedEffect(isChosen, revealed) {
            if (isChosen && !isRight) repeat(4) { shake.animateTo(if (it % 2 == 0) 12f else -12f, tween(50)) }.also { shake.animateTo(0f, tween(50)) }
        }
        val bg by animateColorAsState(
            when { !revealed -> MaterialTheme.colorScheme.surfaceContainerHigh; isRight -> Color(0xFF16A34A); isChosen -> Color(0xFFDC2626); else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) },
            label = "ans",
        )
        val pop by animateFloatAsState(if (revealed && isRight) 1.04f else 1f, spring(dampingRatio = 0.4f), label = "pop")
        Surface(
            onClick = {
                if (revealed) return@Surface
                chosen = orig
                val secondsLeft = kotlin.math.ceil(left * total).toInt()
                points += Quiz.points(level, isRight, secondsLeft)
                picks += orig
            },
            shape = RoundedCornerShape(14.dp), color = bg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f).graphicsLayer { translationX = shake.value; scaleX = pop; scaleY = pop },
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = if (revealed && (isRight || isChosen)) Color.White else MaterialTheme.colorScheme.onSurface)
                // 0.16.4: Nach der eigenen Wahl erscheinen die Profilbilder derer, die diese Antwort schon gewählt haben
                val who = others.filter { (p, l) -> p != ctx.myId && l.getOrNull(index) == orig }.keys.toList()
                AnimatedVisibility(revealed && who.isNotEmpty(), enter = fadeIn() + scaleIn()) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp), modifier = Modifier.padding(start = 6.dp)) {
                        who.take(5).forEach { PlayerAvatar(ctx, it, 28.dp) }
                    }
                }
                if (revealed && isRight) Text("✓", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
            }
        }
    } } } }
    // Wer hatte keine Zeit mehr?
    val late = others.filter { (p, l) -> p != ctx.myId && l.getOrNull(index) == -1 }.keys
    if (revealed && late.isNotEmpty()) Text("⏰ Keine Antwort: " + late.joinToString { ctx.name(it) }, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    AnimatedVisibility(revealed, enter = fadeIn() + slideInVertically { it / 2 }) {
        val last = points.lastOrNull() ?: 0
        Text(if (timedOut) "⏰ Zeit um!" else if (last > 0) "Richtig! +$last" else "Leider falsch", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = if (last > 0) Color(0xFF16A34A) else Color(0xFFDC2626), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
