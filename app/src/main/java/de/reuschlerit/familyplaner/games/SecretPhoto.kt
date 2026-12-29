package de.reuschlerit.familyplaner.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.Haptics
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.ui.components.ServerImage
import kotlin.math.exp
import kotlin.math.ln

// ============================================================================
// 0.31.0: Geheimwort und Foto-Rätsel (Ablauf der Runden in PartyGame.kt)
// ============================================================================

private val NIGHT = listOf(Color(0xFF7C3AED), Color(0xFF1E1B4B))

/** Karte mit dem geheimen Wort: verdeckt, bis man sie antippt – das Handy liegt vielleicht mitten auf dem Tisch. */
@Composable
private fun WordCard(ctx: GameCtx) {
    val g = ctx.g; val n = g.party!!.now; val bluff = n.focus == ctx.myId
    var open by rememberSaveable(ctx.item.id, g.round) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().heightIn(min = 130.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(NIGHT)).clickable { open = !open }.padding(16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!open) {
                Emoji("🤫", 40.dp)
                Text("Antippen und heimlich nachsehen", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            } else if (bluff) {
                Text("🕵️ Du kennst das Wort nicht!", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Text((if (Secret.showsTopic(g.level)) "Das Thema ist: ${n.questions.firstOrNull()?.a.orEmpty()}. " else "") + "Lass dir nichts anmerken.", color = Color.White.copy(alpha = .9f), textAlign = TextAlign.Center)
            } else {
                Text("Das geheime Wort ist", color = Color.White.copy(alpha = .85f))
                Text(n.text, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            }
            if (open) Text("Zum Verdecken antippen", color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun hint(t: String?) = if (t.isNullOrBlank()) "🗣️ laut gesagt" else "„$t“"

/** Hinweise reihum: alle sehen ihre Karte und die bisherigen Hinweise. */
@Composable
internal fun SecretPlay(ctx: GameCtx, text: String, onText: (String) -> Unit, busy: Boolean, submit: (List<String>) -> Unit) {
    val g = ctx.g; val n = g.party!!.now; val next = Secret.next(g); val mine = next == ctx.myId; val playing = ctx.myId in g.players
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Runde ${g.round} von ${g.rounds}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (playing) WordCard(ctx)
        Text("Hinweise", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Secret.order(g).forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerAvatar(ctx, p, 34.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(ctx.name(p) + if (p == ctx.myId) " (du)" else "", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (p in n.entries) hint(n.entries[p]?.firstOrNull()) else if (p == next) "⏳ ist dran" else "wartet", fontWeight = if (p in n.entries) FontWeight.Bold else null, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (mine) {
            OutlinedTextField(text, { onText(it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Dein Hinweis (ein Wort oder zwei)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank() && !busy) submit(listOf(text)) }))
            Button(onClick = { submit(listOf(text)) }, enabled = text.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Hinweis abschicken", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { submit(listOf("")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("🗣️ Ich habe ihn laut gesagt") }
            Text(if (n.focus == ctx.myId) "Gib einen Hinweis, der überall passen könnte. Hör bei den anderen genau zu: Am Ende darfst du das Wort raten." else "Verrate das Wort nicht zu deutlich, sonst errät es die Person, die blufft.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text("Du bekommst Bescheid, sobald du dran bist.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ctx.vm.isAdmin(ctx.item) && !mine) TextButton(onClick = { ctx.vm.skip(ctx.item.id) }, enabled = !busy) { Text("Nicht warten – Runde ohne Punkte beenden") }
    }
}

/** Abstimmung: Wer blufft? Die Person ohne Wort rät stattdessen das Wort. */
@Composable
internal fun SecretVote(ctx: GameCtx, busy: Boolean, send: (String) -> Unit) {
    val g = ctx.g; val n = g.party!!.now; val bluff = n.focus == ctx.myId; val open = Party.canAct(g, ctx.myId)
    var pick by rememberSaveable(ctx.item.id, g.round) { mutableStateOf<String?>(null) }
    var guess by rememberSaveable(ctx.item.id, g.round) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (!open) "Warten auf: " + Party.waitingFor(g).joinToString(", ") { ctx.name(it) } else if (bluff) "Wie heißt das geheime Wort?" else "Wer blufft?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (ctx.myId in g.players) WordCard(ctx)
            if (open) Text(if (bluff) "Die anderen stimmen gerade ab. Errätst du das Wort, gibt es 10 Punkte." else "Bei wem passt der Hinweis nicht zum Wort? Besprecht euch und tippt dann eine Person an.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Secret.order(g).forEach { p ->
                val can = open && !bluff && p != ctx.myId
                Surface(onClick = { pick = p }, enabled = can && !busy, shape = RoundedCornerShape(16.dp), color = if (pick == p && can) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (pick == p && can) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(ctx, p, 36.dp)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(ctx.name(p) + if (p == ctx.myId) " (du)" else "", style = MaterialTheme.typography.labelLarge); Text(hint(n.entries[p]?.firstOrNull()), fontWeight = FontWeight.Bold) }
                        if (p in n.confirmed) Text("✅")
                    }
                }
            }
            if (open && bluff) OutlinedTextField(guess, { guess = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Dein Tipp") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done))
        }
        if (open) Button(onClick = { send(if (bluff) guess else pick ?: "") }, enabled = !busy && (bluff || pick != null), modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text(if (!bluff) "Abstimmen" else if (guess.isBlank()) "Ohne Tipp weiter" else "Tipp abgeben", fontWeight = FontWeight.Bold)
        } else if (ctx.vm.isAdmin(ctx.item)) TextButton(onClick = { ctx.vm.skip(ctx.item.id) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Nicht warten – Runde auswerten") }
    }
}

@Composable
internal fun SecretResult(ctx: GameCtx, r: PartyRound, line: @Composable (String, String, Int) -> Unit) {
    val g = ctx.g; val x = r.focus
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(NIGHT)).padding(16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Das geheime Wort war", color = Color.White.copy(alpha = .85f))
            Text(r.text, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.background(Color.White, CircleShape)) { PlayerAvatar(ctx, x ?: "", 40.dp) }
                Text("${ctx.name(x)} hat geblufft" + if (r.votes.isEmpty()) "." else if (Secret.caught(r)) " und wurde erwischt!" else " – nicht erwischt!", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
    if (r.votes.isEmpty()) Text("Diese Runde wurde ohne Abstimmung beendet.")
    g.players.sortedByDescending { r.points[it] ?: 0 }.forEach { p ->
        val v = r.votes[p]
        line(p, hint(r.entries[p]?.firstOrNull()).takeIf { p in r.entries }.orEmpty() + when {
            v == null -> ""
            p == x -> if (Secret.guessed(r)) " · hat das Wort erraten" else if (v.isBlank()) "" else " · tippte auf „$v“"
            else -> " · Stimme für ${ctx.name(v)}"
        }, r.points[p] ?: 0)
    }
}

// ============================================================ Foto-Rätsel

private fun photoRequest(context: android.content.Context, url: String) = ImageRequest.Builder(context).data(url).size(2400).build()

/** Lädt das Foto vor „Los!“, damit die Ladezeit nicht mitzählt. null = lädt noch, false = nicht gefunden. */
@Composable
internal fun rememberPhotoReady(mediaId: String): Boolean? {
    val context = LocalContext.current; val url = LocalMediaUrl.current(mediaId, false)
    var tries by remember(mediaId) { mutableIntStateOf(0) }
    val ok by produceState<Boolean?>(null, url, tries) {
        value = url?.let { context.imageLoader.execute(photoRequest(context, it)) is SuccessResult }
        if (value != true && tries < 5) { kotlinx.coroutines.delay(3000); tries++ }
    }
    return ok
}

@Composable
internal fun PhotoPlay(ctx: GameCtx, start: Long, left: Long, bar: @Composable () -> Unit, text: String, onText: (String) -> Unit, submit: (List<String>) -> Unit) {
    val g = ctx.g; val n = g.party!!.now; val context = LocalContext.current; val typed = n.choices.isEmpty()
    val focus = remember(n.seed) { PhotoRiddle.center(n.seed) }
    val url = LocalMediaUrl.current(n.text, false)
    val zoomMs = PhotoRiddle.zoomSeconds(g.level) * 1000f
    val scale = remember(n.seed) { mutableFloatStateOf(PhotoRiddle.zoom(g.level)) }
    // Gleichmäßig wirkender Zoom: die Vergrößerung sinkt in gleichen Verhältnissen
    LaunchedEffect(n.seed, start) { while (true) withFrameMillis {
        val p = ((System.currentTimeMillis() - start) / zoomMs).coerceIn(0f, 1f); scale.floatValue = exp(ln(PhotoRiddle.zoom(g.level)) * (1 - p))
    } }
    val photo: @Composable (Modifier) -> Unit = { m ->
        BoxWithConstraints(m, contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            Box(Modifier.size(side).clip(RoundedCornerShape(24.dp)).clipToBounds().background(Color.Black)) {
                AsyncImage(remember(url) { url?.let { photoRequest(context, it) } }, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(focus.first, focus.second); scaleX = scale.floatValue; scaleY = scale.floatValue
                })
            }
        }
    }
    val answers: @Composable () -> Unit = {
        if (typed) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { onText(it.take(60)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Was ist zu sehen?") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) submit(listOf(text)) }))
            Button(onClick = { submit(listOf(text)) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Ich hab's!", fontWeight = FontWeight.Bold) }
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Welches Foto ist es? Du hast einen Versuch.", fontWeight = FontWeight.Bold)
            n.choices.chunked(if (n.choices.size == 4 && !ctx.wide) 4 else 3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { c -> Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { Haptics.tap(context); submit(listOf(c)) }) { ServerImage(c, thumb = true, modifier = Modifier.fillMaxSize()) } }
                    repeat((if (n.choices.size == 4 && !ctx.wide) 4 else 3) - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (ctx.wide) Row(Modifier.fillMaxSize().imePadding().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        photo(Modifier.weight(1f).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { bar(); answers() }
    } else Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bar(); photo(Modifier.weight(1f).fillMaxWidth()); answers()
    }
}

/** Das ganze Foto zur Auflösung. */
@Composable
internal fun PhotoFull(mediaId: String) = ServerImage(mediaId, thumb = false, modifier = Modifier.fillMaxWidth().height(if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500) 130.dp else 260.dp).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Fit)
