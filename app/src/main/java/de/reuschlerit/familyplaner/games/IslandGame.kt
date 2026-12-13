package de.reuschlerit.familyplaner.games

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.FpCard

private fun tileColor(t: Char): Color = when (t) {
    'W' -> Color(0xFF38BDF8); 'S' -> Color(0xFFFDE68A); 'P' -> Color(0xFFFCD34D); 'G' -> Color(0xFF86EFAC)
    'F' -> Color(0xFF4ADE80); 'R' -> Color(0xFFCBD5E1); 'B' -> Color(0xFFA7F3D0); 'C' -> Color(0xFFD6B38A); else -> Color.Gray
}

private fun tileEmoji(t: Char, i: Int): String = when (t) {
    'P' -> "🌴"; 'F' -> if (i % 3 == 0) "🌳" else "🌲"; 'R' -> "🪨"; 'B' -> "🫐"; 'C' -> "🟤"
    'G' -> if (i % 7 == 0) "🌼" else ""; 'S' -> if (i % 11 == 0) "🐚" else ""; else -> ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IslandGame(ctx: GameCtx) {
    val g = ctx.g
    val s = g.island ?: return
    val me = ctx.myId
    val level = g.level
    var selected by remember { mutableStateOf<Int?>(null) }
    var craftOpen by remember { mutableStateOf(false) }
    var tradeOpen by remember { mutableStateOf(false) }

    fun act(result: Island.Result?) {
        if (result == null || me == null) return
        selected = null
        ctx.move { cur -> if (cur.moves != g.moves) null else Island.apply(cur, me, result) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TurnBanner(ctx)
            AgeCard(ctx, s)
            if (ctx.myTurn) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aktionen: ", style = MaterialTheme.typography.labelLarge)
                repeat(Island.actionsPerTurn(level, s)) { i ->
                    val on = i < s.actionsLeft
                    val sc by animateFloatAsState(if (on) 1f else 0.6f, spring(dampingRatio = 0.4f), label = "a")
                    Box(Modifier.padding(2.dp).size(16.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { ctx.move { cur -> if (cur.moves != g.moves) null else Island.apply(cur, me!!, null, endTurn = true) } }) { Text("Zug beenden") }
            }
            Resources(s)
            IslandMap(s, g, selected) { i -> selected = i }
            Text(if (ctx.myTurn) "Tippe auf ein Feld: sammeln, bauen, säen, Tiere füttern." else "Tippe auf ein Feld, um es dir anzusehen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ctx.myTurn) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { craftOpen = true }, modifier = Modifier.weight(1f)) { Text("🛠️ Basteln") }
                if ("markt" in s.buildings.values) FilledTonalButton(onClick = { tradeOpen = true }, modifier = Modifier.weight(1f)) { Text("🏪 Tauschen") }
            }
            s.event?.let { Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(12.dp)) { Text(it, Modifier.padding(12.dp)) } }
            FpCard {
                Text("Inseltagebuch", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.log.take(8).forEach { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            Scoreboard(ctx, title = "Beiträge zur Insel – zusammen ${g.scores.values.sum()} Punkte")
            Spacer(Modifier.height(40.dp))
        }
        // Zug-Anzeige, die nach oben schwebt
        MovePopup(g)
        Confetti(Modifier.matchParentSize(), key = s.age, pieces = if (s.age > 0) 90 else 0)
    }

    selected?.let { i ->
        TileSheet(ctx, s, i, onDismiss = { selected = null }, onAct = ::act)
    }
    if (craftOpen) CraftDialog(ctx, s, onDismiss = { craftOpen = false }) { id -> craftOpen = false; act(Island.craft(s, id, level, ctx.name(me))) }
    if (tradeOpen) TradeDialog(s, onDismiss = { tradeOpen = false }) { give, get -> tradeOpen = false; act(Island.trade(s, give, get, ctx.name(me))) }
}

@Composable
private fun BoxScope.MovePopup(g: GameData) {
    val text = g.lastMove ?: return
    val anim = rememberTimeProgress(g.moves, 2200)
    if (anim.value >= 1f) return
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(50),
        modifier = Modifier.align(Alignment.Center).graphicsLayer {
            translationY = -anim.value * 220f
            alpha = (if (anim.value < 0.1f) anim.value * 10f else 1f - ((anim.value - 0.6f) / 0.4f).coerceAtLeast(0f))
        },
    ) { Text(text, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun AgeCard(ctx: GameCtx, s: IslandState) {
    val age = Island.AGES[s.age]
    val next = Island.AGES.getOrNull(s.age + 1)
    val glow by rememberInfiniteTransition(label = "age").animateFloat(0.5f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "g")
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(age.emoji, fontSize = 32.sp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Zeitalter ${s.age + 1}: ${age.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Runde ${ctx.g.round}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LinearProgressIndicator(progress = { (s.age + 1f) / Island.AGES.size }, Modifier.fillMaxWidth().padding(top = 8.dp))
        if (next == null) {
            Text("🏆 Ihr habt die Inselstadt erreicht! Baut weiter, so viel ihr wollt.", Modifier.padding(top = 8.dp))
            return@FpCard
        }
        Text("Für ${next.emoji} ${next.name} braucht ihr:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        next.needs.forEach { b ->
            val done = b in s.buildings.values
            Text("${if (done) "✅" else "⬜"} ${Island.BUILDING[b]?.emoji} ${Island.BUILDING[b]?.name}", style = MaterialTheme.typography.bodySmall)
        }
        val cost = Island.cost(next.res, ctx.g.level)
        Text("${if (Island.has(s, cost)) "✅" else "⬜"} Vorrat: ${Island.fmt(cost)}", style = MaterialTheme.typography.bodySmall)
        if (ctx.myTurn && Island.canAgeUp(s, ctx.g.level)) Button(
            onClick = { ctx.move { cur -> if (cur.moves != ctx.g.moves) null else Island.apply(cur, ctx.myId!!, Island.ageUp(s, cur.level, ctx.name(ctx.myId))) } },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer { scaleX = 0.97f + glow * 0.03f; scaleY = 0.97f + glow * 0.03f },
        ) { Text("🎉 Neues Zeitalter: ${next.name}") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Resources(s: IslandState) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Island.RESOURCES.filter { (s.res[it.key] ?: 0) > 0 }.forEach { r ->
            val n by animateIntAsState(s.res[r.key] ?: 0, tween(600), label = "res")
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text("${r.emoji} $n", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        s.tools.forEach { t ->
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(Island.TOOLS[t] ?: t, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun IslandMap(s: IslandState, g: GameData, selected: Int?, onTap: (Int) -> Unit) {
    val inf = rememberInfiniteTransition(label = "map")
    val wave by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "wave")
    val bob by inf.animateFloat(-2f, 2f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0EA5E9))) {
        Column(Modifier.fillMaxSize()) {
            for (y in 0 until s.size) Row(Modifier.weight(1f)) {
                for (x in 0 until s.size) {
                    val i = y * s.size + x
                    val t = s.tiles[i]
                    val b = s.buildings[i]?.let { Island.BUILDING[it] }
                    val used = i in s.used
                    val base = tileColor(t)
                    val bg = if (t == 'W') {
                        val ph = ((wave + (x + y) * 0.09f) % 1f)
                        Brush.linearGradient(listOf(base, Color(0xFF7DD3FC).copy(alpha = 0.7f + 0.3f * kotlin.math.sin(ph * 6.28f)), base))
                    } else Brush.linearGradient(listOf(base, base.copy(alpha = 0.85f)))
                    Box(
                        Modifier.weight(1f).fillMaxHeight().padding(0.5.dp).clip(RoundedCornerShape(4.dp)).background(bg)
                            .then(if (selected == i) Modifier.border(2.dp, Color.White, RoundedCornerShape(4.dp)) else Modifier)
                            .clickable { onTap(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (b != null) {
                            // Neues Gebäude „ploppt“ auf (Überschwinger), endet sicher bei voller Größe
                            val t by rememberTimeProgress(i to b.id, 700)
                            val pop = 1f + 0.35f * kotlin.math.sin(t * Math.PI.toFloat()) * (1f - t)
                            Text(b.emoji, fontSize = 20.sp, modifier = Modifier.graphicsLayer { scaleX = (0.3f + 0.7f * t) * pop; scaleY = (0.3f + 0.7f * t) * pop })
                            val animals = s.animals[i] ?: 0
                            if (b.animal != null && animals > 0) Text("${b.animal}${if (animals > 1) animals else ""}", fontSize = 9.sp,
                                modifier = Modifier.align(Alignment.BottomEnd).graphicsLayer { translationY = bob * density })
                            s.fields[i]?.let { planted ->
                                val ready = g.round - planted >= Island.growRounds(s)
                                Text(if (ready) (if (b.id == "acker") "🥕" else "🌾") else "🌱", fontSize = 10.sp, modifier = Modifier.align(Alignment.TopEnd))
                            }
                        } else {
                            Text(tileEmoji(t, i), fontSize = 17.sp, modifier = Modifier.graphicsLayer { alpha = if (used) 0.35f else 1f })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TileSheet(ctx: GameCtx, s: IslandState, i: Int, onDismiss: () -> Unit, onAct: (Island.Result?) -> Unit) {
    val g = ctx.g
    val level = g.level
    val who = ctx.name(ctx.myId)
    val t = s.tiles[i]
    val b = s.buildings[i]?.let { Island.BUILDING[it] }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (b != null) "${b.emoji} ${b.name}" else "${tileEmoji(t, 1).ifBlank { if (t == 'W') "🌊" else "🟩" }} ${Island.TILE_NAMES[t]}",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (b != null) {
                Text(b.text, style = MaterialTheme.typography.bodyMedium)
                s.animals[i]?.let { Text("Tiere: ${b.animal} × $it", style = MaterialTheme.typography.bodyMedium) }
                if (!ctx.myTurn) return@Column
                if (b.id == "acker" || b.id == "feld") {
                    val planted = s.fields[i]
                    val r = Island.field(s, i, g.round, who)
                    val label = when {
                        planted == null -> "🌱 Säen"
                        r != null -> "🧺 Ernten"
                        else -> "Wächst noch (${Island.growRounds(s) - (g.round - planted)} Runde(n))"
                    }
                    Button(onClick = { onAct(r) }, enabled = r != null, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
                if (b.animal != null) {
                    val r = Island.care(s, i, level, who)
                    Button(onClick = { onAct(r) }, enabled = r != null, modifier = Modifier.fillMaxWidth()) {
                        Text(if ((s.animals[i] ?: 0) >= 6) "Der Stall ist voll" else "🥕 Füttern (2 Gemüse oder Beeren) – Nachwuchs!")
                    }
                }
                return@Column
            }
            if (!ctx.myTurn) { Text("Warte, bis du dran bist.", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
            // Sammeln
            val gather = Island.gather(s, i, level, who)
            val canGather = t in Island.GATHER || t == 'W'
            if (canGather) Button(onClick = { onAct(gather) }, enabled = gather != null, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    gather != null -> "Sammeln: +" + Island.fmt(gather.state.res.mapValues { (k, v) -> v - (s.res[k] ?: 0) }.filterValues { it > 0 })
                    t == 'W' && "angel" !in s.tools -> "Zum Fischen braucht ihr eine Angel 🎣"
                    i in s.used -> "Hier wurde diese Runde schon gesammelt"
                    else -> "Keine Aktionen mehr"
                })
            }
            // Bauen
            val buildable = Island.BUILDINGS.filter { it.age <= s.age && Island.canPlace(s, it, i) }
            if (buildable.isNotEmpty()) Text("Bauen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            buildable.forEach { bd ->
                val r = Island.build(s, bd.id, i, level, who)
                val needsHoe = bd.id == "acker" && "hacke" !in s.tools
                OutlinedCard(onClick = { onAct(r) }, enabled = r != null, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(bd.emoji, fontSize = 26.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(bd.name + if (bd.id in s.buildings.values) " (noch einer)" else "", fontWeight = FontWeight.SemiBold)
                            Text(bd.text, style = MaterialTheme.typography.bodySmall)
                            Text(Island.fmt(Island.cost(bd.cost, level)) + if (needsHoe) " · braucht 🔨 Hacke" else "", style = MaterialTheme.typography.labelMedium,
                                color = if (r != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            val later = Island.BUILDINGS.filter { it.age == s.age + 1 }
            if (later.isNotEmpty()) Text("Im nächsten Zeitalter: " + later.joinToString(" ") { it.emoji }, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun CraftDialog(ctx: GameCtx, s: IslandState, onDismiss: () -> Unit, onCraft: (String) -> Unit) {
    val level = ctx.g.level
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🛠️ Basteln") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if ("werkbank" !in s.buildings.values) Text("Tipp: Mit einer 🛠️ Werkbank könnt ihr Werkzeuge bauen. Seile gehen auch ohne.", style = MaterialTheme.typography.bodySmall)
                Island.RECIPES.filter { it.age <= s.age }.forEach { r ->
                    val ok = Island.craft(s, r.id, level, "") != null
                    val owned = r.tool && r.id in s.tools
                    OutlinedCard(onClick = { onCraft(r.id) }, enabled = ok, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(r.emoji, fontSize = 22.sp)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(r.name + if (owned) " ✓" else "", fontWeight = FontWeight.SemiBold)
                                Text(r.text, style = MaterialTheme.typography.bodySmall)
                                Text(when {
                                    owned -> "Schon vorhanden"
                                    r.needs != null && r.needs !in s.buildings.values -> "Braucht ${Island.BUILDING[r.needs]?.emoji} ${Island.BUILDING[r.needs]?.name}"
                                    else -> Island.fmt(Island.cost(r.cost, level))
                                }, style = MaterialTheme.typography.labelMedium, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TradeDialog(s: IslandState, onDismiss: () -> Unit, onTrade: (String, String) -> Unit) {
    var give by remember { mutableStateOf<String?>(null) }
    var get by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🏪 Marktplatz") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("3 gleiche Waren gegen 1 andere tauschen.", style = MaterialTheme.typography.bodySmall)
                Text("Ich gebe 3 ×", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Island.RESOURCES.filter { (s.res[it.key] ?: 0) >= 3 }.forEach { r -> FilterChip(give == r.key, { give = r.key }, label = { Text("${r.emoji} ${r.name}") }) }
                }
                Text("Ich bekomme 1 ×", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Island.RESOURCES.filter { it.key != give }.forEach { r -> FilterChip(get == r.key, { get = r.key }, label = { Text("${r.emoji} ${r.name}") }) }
                }
            }
        },
        confirmButton = { Button(onClick = { onTrade(give!!, get!!) }, enabled = give != null && get != null && give != get) { Text("Tauschen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
