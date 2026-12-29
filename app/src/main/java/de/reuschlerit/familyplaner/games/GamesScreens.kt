package de.reuschlerit.familyplaner.games

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlin.random.Random

// ============================================================ Übersicht

@Composable
fun GamesScreen(nav: NavHostController, vm: GamesViewModel = hiltViewModel(), tabletTop: (@Composable () -> Unit)? = null) {
    val games by vm.games.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var newKind by remember { mutableStateOf<GameKind?>(null) }
    var confirmClear by remember { mutableStateOf<List<String>?>(null) }
    val myId = me?.member?.id

    var confirmLogout by remember { mutableStateOf(false) }
    SubScaffold("Familienspiele", nav, actions = {
        if (tabletTop != null) IconButton(onClick = { confirmLogout = true }) { Icon(Icons.AutoMirrored.Filled.Logout, "Tablet abmelden") }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 0.19.7: Spiele-Tablet – statt der Rangliste (braucht andere Bereiche) steht hier, wer spielt
            item { if (tabletTop != null) tabletTop() else RankingTeaser(nav) }
            // 0.19.0: Arcade-Spiele (Schlangen-Party live mit allen, Blocksturz, Flipper)
            // 0.19.1: alle Spiele als gleichartige Kacheln mit Farbverlauf (ohne Bereiche)
            item {
                // 0.19.3: Haustier (früher 3D-Tierwelt) als Kachel; XP-Zeichen bei allen Spielen, die XP bringen (Xp.forFinishedGame)
                val tiles = listOf(TileSpec("🐾", "Haustier", null, listOf(Color(0xFF38BDF8), Color(0xFF1E3A8A)), 0, xp = false, always = true) { nav.navigate("petworld") }) +
                    ArcadeGame.entries.map { a -> TileSpec(a.emoji, a.title, if (a == ArcadeGame.SNAKE) "live mit allen" else null, arcadeColors(a), a.ordinal + 1, xp = a.xp) { nav.navigate("arcade/${a.key}") } } +
                    GameKind.entries.filter { it.available }.map { k -> TileSpec(k.emoji, k.title, null, kindColors(k), k.ordinal + 4, xp = k != GameKind.ISLAND) { newKind = k } }
                tiles.chunked(3).forEach { row ->
                    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t -> GameTile(t, Modifier.weight(1f), enabled = t.always || vm.canPlay()) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (!vm.canPlay()) Text("Du darfst die Spiele nur ansehen. Eltern können das unter Mitglieder → Rechte ändern.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            val mine = games.filter { myId in it.data.players || vm.isParent }
            if (mine.isEmpty()) item {
                Text("Noch keine Spiele. Wählt oben ein Spiel aus – alle Mitspieler sind abwechselnd an der Reihe und bekommen Bescheid, wenn sie dran sind.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
            val running = mine.filter { !it.data.finished }
            val done = mine.filter { it.data.finished }
            if (running.isNotEmpty()) item { Text("Laufende Spiele", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
            items(running, key = { it.id }) { g -> GameRow(g, myId, members) { nav.navigate("game/${g.id}") } }
            if (done.isNotEmpty()) item {
                // 0.16.6: alle beendeten Spiele auf einmal löschen (nur die, die man löschen darf)
                val deletable = done.filter { vm.isAdmin(it) }.map { it.id }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Beendet (${done.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (deletable.isNotEmpty()) TextButton(onClick = { confirmClear = deletable }) {
                        Icon(Icons.Default.DeleteSweep, null); Spacer(Modifier.width(4.dp)); Text("Alle löschen")
                    }
                }
            }
            items(done.take(20), key = { it.id }) { g -> GameRow(g, myId, members) { nav.navigate("game/${g.id}") } }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Tablet abmelden?") },
        text = { Text("Danach braucht dieses Tablet einen neuen Code von den Eltern. Spielstände bleiben auf dem Server erhalten.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; vm.logout() }) { Text("Abmelden") } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Abbrechen") } },
    )
    confirmClear?.let { ids ->
        AlertDialog(
            onDismissRequest = { confirmClear = null },
            title = { Text("Beendete Spiele löschen?") },
            text = { Text("${ids.size} beendete${if (ids.size == 1) "s Spiel verschwindet" else " Spiele verschwinden"} für alle Mitspieler. Laufende Spiele bleiben." +
                if (ids.size < games.count { it.data.finished && (myId in it.data.players || vm.isParent) }) "\n\nSpiele, die andere gestartet haben, kannst nur du als Elternteil oder die startende Person löschen – sie bleiben stehen." else "") },
            confirmButton = { TextButton(onClick = { vm.deleteAll(ids); confirmClear = null }) { Text("Alle löschen") } },
            dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Abbrechen") } },
        )
    }
    newKind?.let { k ->
        NewGameDialog(k, members.filter { it.role != Role.GUEST }, myId, vm, onDismiss = { newKind = null }) { players, level, rounds, pairs, cats, colors, oneRow, photos ->
            newKind = null
            vm.create(k, players, level, rounds, pairs, cats, colors, oneRow, photos) { id -> nav.navigate("game/$id") }
        }
    }
}


/** Kleine Rangliste über den Spielen (öffnet „Level & Sticker“). */
@Composable
private fun RankingTeaser(nav: NavHostController, vm: de.reuschlerit.familyplaner.level.LevelViewModel = hiltViewModel()) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val top = members.filter { it.role != Role.GUEST }.map { it to Levels.total(entries, it.id) }.sortedByDescending { it.second }.take(3)
    FpCard(onClick = { nav.navigate("level") }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🏆", fontSize = 26.sp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("Rangliste & Level", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Siege und erledigte Aufgaben bringen XP und Sticker", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            top.forEachIndexed { i, (m, xp) ->
                Box(Modifier.padding(start = 6.dp)) {
                    MemberAvatar(m, 34.dp)
                    de.reuschlerit.familyplaner.level.LevelBadge(Levels.of(xp).level, 20.dp, Modifier.align(Alignment.BottomEnd).offset(5.dp, 5.dp))
                    if (i == 0 && xp > 0) Text("👑", fontSize = 12.sp, modifier = Modifier.align(Alignment.TopEnd).offset(4.dp, (-8).dp))
                }
            }
        }
    }
}

private class TileSpec(val emoji: String, val title: String, val sub: String?, val colors: List<Color>, val seed: Int, val xp: Boolean, val always: Boolean = false, val onClick: () -> Unit)

private fun arcadeColors(a: ArcadeGame) = when (a) {
    ArcadeGame.SNAKE -> listOf(Color(0xFF22C55E), Color(0xFF0EA5E9))
    ArcadeGame.BLOCKS -> listOf(Color(0xFFF97316), Color(0xFFDB2777))
    ArcadeGame.PINBALL -> listOf(Color(0xFF8B5CF6), Color(0xFF2563EB))
    ArcadeGame.STACK -> listOf(Color(0xFFFF5C7A), Color(0xFF312E81))
    ArcadeGame.SLIDER -> listOf(Color(0xFF14B8A6), Color(0xFF6D28D9))
    ArcadeGame.PUZZLE -> listOf(Color(0xFFD9954A), Color(0xFF6B3216))
}

private fun kindColors(k: GameKind) = when (k) {
    GameKind.QUIZ -> listOf(Color(0xFFA855F7), Color(0xFF6366F1))
    GameKind.WORDS -> listOf(Color(0xFFF59E0B), Color(0xFFEA580C))
    GameKind.ISLAND -> listOf(Color(0xFF06B6D4), Color(0xFF0891B2))
    GameKind.TICTACTOE -> listOf(Color(0xFF38BDF8), Color(0xFF2563EB))
    GameKind.CONNECT4 -> listOf(Color(0xFFF43F5E), Color(0xFFB91C1C))
    GameKind.MILL -> listOf(Color(0xFFD97706), Color(0xFF92400E))
    GameKind.CHECKERS -> listOf(Color(0xFF64748B), Color(0xFF1E293B))
    GameKind.RUMMY -> listOf(Color(0xFF10B981), Color(0xFF047857))
    GameKind.SUDOKU -> listOf(Color(0xFF2DD4BF), Color(0xFF0F766E))
    GameKind.TRUTH -> listOf(Color(0xFFEC4899), Color(0xFFBE185D))
    GameKind.DICE -> listOf(Color(0xFFFBBF24), Color(0xFFEA580C))
    GameKind.DRAW -> listOf(Color(0xFFFB7185), Color(0xFF7C3AED))
    GameKind.SEA -> listOf(Color(0xFF22D3EE), Color(0xFF1D4ED8))
    GameKind.PAIRS -> listOf(Color(0xFF818CF8), Color(0xFFDB2777))
    GameKind.CITY -> listOf(Color(0xFF34D399), Color(0xFF0369A1))
    GameKind.WORDGRID -> listOf(Color(0xFFFB923C), Color(0xFFBE123C))
    GameKind.LUDO -> listOf(Color(0xFFF43F5E), Color(0xFF7C3AED))
    GameKind.MAZE -> listOf(Color(0xFF4ADE80), Color(0xFF166534))
    GameKind.ESTIMATE -> listOf(Color(0xFF60A5FA), Color(0xFF4338CA))
    GameKind.EITHER -> listOf(Color(0xFFF97316), Color(0xFF6D28D9))
    GameKind.SECRET -> listOf(Color(0xFF8B5CF6), Color(0xFF1E1B4B))
    GameKind.CARDS -> listOf(Color(0xFF14B8A6), Color(0xFF0B2F3A))
    GameKind.PHOTO -> listOf(Color(0xFF38BDF8), Color(0xFFBE185D))
}

/** Spiel-Kachel: Farbverlauf, Symbol auf leuchtendem Kreis, Name ohne Trennung mitten im Wort. */
@Composable
private fun GameTile(t: TileSpec, modifier: Modifier, enabled: Boolean) {
    val inf = rememberInfiniteTransition(label = "tile")
    val bob by inf.animateFloat(-3f, 3f, infiniteRepeatable(tween(1400 + t.seed * 230, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Surface(onClick = t.onClick, enabled = enabled, shape = RoundedCornerShape(20.dp), color = Color.Transparent, shadowElevation = de.reuschlerit.familyplaner.ui.home.tileShadow(3.dp), modifier = modifier.height(136.dp)) {
        Column(
            Modifier.fillMaxSize().background(de.reuschlerit.familyplaner.ui.home.modernBrushOf(t.colors)).padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(58.dp).graphicsLayer { translationY = bob * density }
                    .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .08f))), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(t.emoji, fontSize = 32.sp) }
            Spacer(Modifier.height(6.dp))
            val on = de.reuschlerit.familyplaner.ui.home.tileOn(androidx.compose.ui.graphics.lerp(t.colors.first(), t.colors.last(), 0.5f))
            FitTitle(t.title, on)
            if (t.sub != null) Text(t.sub, color = on.copy(alpha = .85f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        if (t.xp) Box(Modifier.fillMaxSize().padding(7.dp), contentAlignment = Alignment.TopEnd) { XpBadge() }
    }
}

/** Kleines „XP“-Zeichen: Hier gibt es Erfahrungspunkte. */
@Composable
private fun XpBadge() {
    Box(
        Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFFDE047), Color(0xFFF59E0B))), RoundedCornerShape(8.dp))
            .border(1.dp, Color.White.copy(alpha = .8f), RoundedCornerShape(8.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
    ) { Text("XP", color = Color(0xFF7C2D12), fontWeight = FontWeight.Black, fontSize = 10.sp, lineHeight = 12.sp) }
}

/**
 * Titel höchstens zweizeilig, Umbruch nur an Leerzeichen – nie mitten im Wort oder am Bindestrich
 * („Schlangen-Party“ bleibt zusammen). Passt es nicht, wird die Schrift kleiner.
 */
@Composable
private fun FitTitle(text: String, color: Color = Color.White) {
    val words = text.split(' ').size
    var size by remember(text) { mutableFloatStateOf(15f) }
    var ready by remember(text) { mutableStateOf(false) }
    Text(
        text, color = color, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
        fontSize = size.sp, lineHeight = (size * 1.15f).sp, maxLines = if (words > 1) 2 else 1, softWrap = words > 1,
        modifier = Modifier.fillMaxWidth().drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            var badBreak = false
            for (i in 0 until r.lineCount - 1) {
                val end = r.getLineEnd(i)
                if (end in 1..text.length && text[end - 1] != ' ' && text.getOrNull(end) != ' ') badBreak = true
            }
            if ((r.hasVisualOverflow || badBreak) && size > 10f) size *= 0.92f else ready = true
        },
    )
}

@Composable
private fun GameRow(item: Item<GameData>, myId: String?, members: List<MemberDto>, onClick: () -> Unit) {
    val g = item.data
    val myTurn = if (g.kind == GameKind.SUDOKU) !g.finished && myId in g.players && myId !in g.sudoku?.done.orEmpty() else if (g.kind == GameKind.DRAW) Draw.canAct(g, myId) else if (g.party != null) Party.canAct(g, myId) else !g.finished && g.current == myId
    val pulse = rememberInfiniteTransition(label = "turn").animateFloat(1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    FpCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(kindColors(g.kind))), contentAlignment = Alignment.Center) { Text(g.kind.emoji, fontSize = 24.sp) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(g.title.ifBlank { g.kind.title }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val status = when {
                    g.finished -> winnerText(g) { id -> if (id == Board.CPU) "Computer" else members.firstOrNull { it.id == id }?.name ?: "?" }
                    g.kind == GameKind.SUDOKU -> "Alle lösen gleichzeitig · ${g.sudoku?.done?.size ?: 0}/${g.players.size} fertig"
                    g.kind == GameKind.DRAW && g.current != myId && g.draw?.word != null -> "${members.firstOrNull { it.id == g.current }?.name ?: "?"} " + (if (g.draw?.done == true) "hat gemalt" else "malt gerade") + if (myTurn) " – rate mit!" else ""
                    g.kind == GameKind.DRAW && g.current == myId && g.draw?.done == true -> "Die anderen raten dein Bild"
                    g.party != null -> if (myTurn && g.kind == GameKind.SECRET) (if (g.party!!.review) "Stimm ab, wer blufft!" else "Gib einen Hinweis!") else if (myTurn) (if (g.party!!.review) "Schau dir die Antworten an!" else "Du kannst spielen!") else "Warten auf " + Party.waitingFor(g).joinToString(", ") { p -> members.firstOrNull { it.id == p }?.name ?: "?" }
                    myTurn -> "Du bist am Zug!"
                    else -> "${members.firstOrNull { it.id == g.current }?.name ?: "?"} ist am Zug"
                }
                Text(status + " · " + g.level.label + when (g.kind) { GameKind.SEA, GameKind.LUDO -> ""; GameKind.PAIRS -> " · noch ${g.pairs?.left ?: 0} Paare"; else -> " · Runde ${g.round}/${g.rounds}" },
                    style = MaterialTheme.typography.bodySmall, color = if (myTurn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (myTurn) FontWeight.Bold else null)
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    g.players.take(6).forEach {
                        if (it == Board.CPU) Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) { Text("🤖", fontSize = 14.sp) }
                        else MemberAvatar(members.firstOrNull { m -> m.id == it }, 26.dp)
                    }
                }
            }
            if (myTurn) Badge(Modifier.padding(start = 8.dp).scale(pulse.value), containerColor = MaterialTheme.colorScheme.primary) { Text("Dran", Modifier.padding(horizontal = 4.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewGameDialog(kind: GameKind, members: List<MemberDto>, myId: String?, vm: GamesViewModel, onDismiss: () -> Unit, onStart: (List<String>, GameLevel, Int, PairsSetup?, List<String>?, List<Int>?, Boolean, List<String>?) -> Unit) {
    var players by remember { mutableStateOf(listOfNotNull(myId)) }
    var level by remember { mutableStateOf(GameLevel.EASY) }
    var rounds by remember { mutableIntStateOf(if (kind == GameKind.QUIZ) 4 else if (kind == GameKind.DRAW || kind == GameKind.EITHER) 2 else if (kind == GameKind.ESTIMATE) 5 else 3) }
    /** Zu zweit: ein Gegenüber oder der Computer. */
    val board = Board.isBoard(kind) || kind == GameKind.SEA
    val rummy = kind == GameKind.RUMMY
    val ludo = kind == GameKind.LUDO
    val cards = kind == GameKind.CARDS
    val minPlayers = if (kind == GameKind.DRAW || ludo || cards) 2 else if (Party.isParty(kind)) Party.minPlayers(kind) else 1
    var cats by remember { mutableStateOf(City.DEFAULT) }
    val pairs = remember { PairsChoice() }
    /** 0.27.1: Zahlen-Rommé – 30 Punkte in einer einzelnen Reihe statt als Summe. */
    var oneRow by remember { mutableStateOf(false) }
    /** 0.27.0: „Raus mit dir!“ – gewünschte Farbe je Person. */
    var wish by remember { mutableStateOf(mapOf<String, Int>()) }
    val colors = if (ludo) ludoColors(players, wish) else emptyList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${kind.emoji} ${kind.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(kind.description, style = MaterialTheme.typography.bodyMedium)
                Text(rulesOf(kind), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                if (board) {
                    Text("Gegen wen spielst du?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(players.getOrNull(1) == Board.CPU, onClick = { players = listOfNotNull(myId, Board.CPU) },
                            label = { Text("Computer") }, leadingIcon = { Text("🤖") })
                        members.filter { it.id != myId }.forEach { m ->
                            FilterChip(players.getOrNull(1) == m.id, onClick = { players = listOfNotNull(myId, m.id) },
                                label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) })
                        }
                    }
                } else Text("Wer spielt mit? (Reihenfolge = Antippen)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                if (!board) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val max = if (rummy) Rummy.MAX_PLAYERS else if (ludo) Ludo.MAX_PLAYERS else if (cards) Cards.MAX_PLAYERS else if (kind == GameKind.PAIRS) Pairs.MAX_PLAYERS else Games.MAX_PLAYERS
                    members.forEach { m ->
                        val idx = players.indexOf(m.id)
                        FilterChip(idx >= 0, onClick = {
                            players = if (idx >= 0) players - m.id else (players.filter { it != Board.CPU } + m.id + players.filter { it == Board.CPU }).take(max)
                        }, label = { Text(if (idx >= 0) "${idx + 1}. ${m.name}" else m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) })
                    }
                    // 0.16.6: Zahlen-Rommé auch mit dem Computer (spielt immer als Letzter)
                    if (rummy || ludo || cards) FilterChip(Board.CPU in players, onClick = {
                        players = if (Board.CPU in players) players - Board.CPU else if (players.size < max) players + Board.CPU else players
                    }, label = { Text("Computer") }, leadingIcon = { Text("🤖") })
                }
                if (rummy) Text("2 bis 4 Mitspielende. Jede Person sieht nur die eigenen Steine.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (rummy) {
                    Text("Erstes Auslegen mit 30 Punkten", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(!oneRow, onClick = { oneRow = false }, label = { Text("Summe aller Reihen") })
                        FilterChip(oneRow, onClick = { oneRow = true }, label = { Text("Eine Reihe mit 30") })
                    }
                    Text(if (oneRow) "Eine einzelne Reihe muss mindestens 30 Punkte haben, z. B. 10 10 10 oder 9 10 11." else "Alle eigenen Reihen zählen zusammen, z. B. 5 5 5 und 9 9 9 = 42 Punkte.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (ludo) Text("2 bis 4 Mitspielende, auf Wunsch mit dem Computer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (ludo) players.forEachIndexed { i, p ->
                    Text(if (p == myId) "Deine Farbe" else "Farbe für ${if (p == Board.CPU) "den Computer" else vm.name(p)}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    // Eine vergebene Farbe wird getauscht
                    LudoColors(colors[i], emptySet()) { c -> wish = players.indices.associate { players[it] to colors[it] } + listOfNotNull(colors.indexOf(c).takeIf { it >= 0 }?.let { players[it] to colors[i] }, p to c) }
                }
                if (cards) Text("2 bis ${Cards.MAX_PLAYERS} Mitspielende, auf Wunsch mit dem Computer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (kind == GameKind.SECRET) Text("3 bis ${Games.MAX_PLAYERS} Mitspielende. Am schönsten am selben Tisch, es geht aber auch von unterwegs.", style = MaterialTheme.typography.bodySmall,
                    color = if (players.size < minPlayers) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                else if (Party.isParty(kind)) Text((if (minPlayers == 1) "Allein oder mit bis zu ${Games.MAX_PLAYERS} Personen." else "2 bis ${Games.MAX_PLAYERS} Mitspielende.") + " Alle spielen dieselbe Runde, jede Person dann, wenn es passt.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (kind == GameKind.DRAW) Text("2 bis ${Games.MAX_PLAYERS} Mitspielende. In jeder Runde malt jede Person einmal.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                if (kind != GameKind.DICE) {
                    Text("Schwierigkeit", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GameLevel.entries.forEach { l -> FilterChip(level == l, onClick = { level = l }, label = { Text(l.label) }) }
                    }
                    Text(levelHint(kind, level), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text("${Dice.FIELDS} Runden – alle füllen ihren Block. Allein spielen geht auch.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                if (kind == GameKind.CITY) {
                    Text("Kategorien (${cats.size} von höchstens ${City.MAX_CATS})", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        City.CATEGORIES.forEach { c -> FilterChip(c in cats, onClick = { cats = if (c in cats) cats - c else (cats + c).take(City.MAX_CATS) }, label = { Text(c) }) }
                    }
                }
                if (kind == GameKind.PAIRS) PairsOptions(pairs, vm, players, level, members)
                if (kind == GameKind.PHOTO) PhotoOptions(pairs, vm, players, PhotoRiddle.min(level))
                if (kind != GameKind.ISLAND && kind != GameKind.SUDOKU && kind != GameKind.DICE && kind != GameKind.SEA && kind != GameKind.PAIRS && !ludo) {
                    Text("Runden: $rounds", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                    if (board) Slider(rounds.toFloat(), { rounds = it.toInt() }, valueRange = 1f..9f, steps = 7)
                    else if (kind == GameKind.DRAW || kind == GameKind.EITHER) Slider(rounds.toFloat(), { rounds = it.toInt() }, valueRange = 1f..5f, steps = 3)
                    else Slider(rounds.toFloat(), { rounds = it.toInt() }, valueRange = 1f..10f, steps = 8)
                }
            }
        },
        confirmButton = { Button(onClick = { onStart(players, level, rounds, if (kind == GameKind.PAIRS) pairs.setup(level, players) else null, if (kind == GameKind.CITY) City.CATEGORIES.filter { it in cats } else null, colors.ifEmpty { null }, rummy && oneRow, if (kind == GameKind.PHOTO) pairs.photos.shuffled().take(PhotoRiddle.MAX) else null) }, enabled = players.size >= minPlayers && (kind != GameKind.PHOTO || pairs.photos.size >= PhotoRiddle.min(level)) && (kind != GameKind.CITY || cats.isNotEmpty()) && (kind != GameKind.PAIRS || pairs.enough(level)) && players.isNotEmpty() && myId in players && (!board || players.size == 2) &&
            (!rummy || players.size in Rummy.MIN_PLAYERS..Rummy.MAX_PLAYERS) && players.firstOrNull() != Board.CPU) { Text("Los geht's") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

private fun rulesOf(k: GameKind) = when (k) {
    GameKind.CITY -> "Alle bekommen denselben Buchstaben und füllen zu jeder Kategorie ein Wort aus, bis die Zeit um ist. Danach schaut ihr die Antworten gemeinsam an: Wer eine Antwort falsch findet, tippt sie an. Sind mehr als die Hälfte der anderen dagegen, zählt sie nicht. 20 Punkte, wenn nur du etwas gefunden hast, 10 für eine eigene Antwort, 5 für eine doppelte. Ä, Ö und Ü zählen als A, O und U."
    GameKind.WORDGRID -> "Zieh mit dem Finger von Buchstabe zu Buchstabe, auch schräg. Jedes Feld darf in einem Wort nur einmal vorkommen. Längere Wörter bringen mehr Punkte (3 Buchstaben 1, 4: 2, 5: 4, 6: 6, 7: 9, ab 8: 12). Wörter, die nur du gefunden hast, zählen doppelt. Unbekannte Wörter kannst du trotzdem nehmen, dann entscheiden die anderen."
    GameKind.LUDO -> "Mit einer 6 kommt eine Figur aufs Startfeld. Danach läuft sie einmal ums Feld ins eigene Ziel. Landest du auf einer fremden Figur, muss sie zurück ins Haus. Bei einer 6 würfelst du noch einmal. Geht ohne eine 6 gar nichts, hast du drei Versuche. Mit einer 6 muss zuerst eine Figur heraus, und das Startfeld muss danach wieder frei werden. Im Ziel wird nicht übersprungen. Wer zuerst alle Figuren im Ziel hat, gewinnt. Deine Farbe kannst du wechseln, solange alle deine Figuren im Haus stehen."
    GameKind.MAZE -> "Alle bekommen in jeder Runde denselben zufälligen Irrgarten. Zieh die Kugel von oben links zur Fahne unten rechts. Die Zeit läuft ab „Los!“. Wer am schnellsten ist, bekommt 10 Punkte, danach 7, 5, 4 und 3."
    GameKind.ESTIMATE -> "In jeder Runde schätzen alle dieselbe Zahl. Wer am nächsten dran liegt, bekommt 10 Punkte, danach 5 und 3, alle anderen 1. Genau getroffen bringt 5 extra. Die Zeit läuft ab „Los!“: Ist sie um, zählt, was gerade im Feld steht."
    GameKind.EITHER -> "Reihum geht es um eine Person: Sie wählt bei 5 Fragen, was ihr lieber ist. Die anderen tippen, wie sie sich entscheidet, und haben je Frage 10 Sekunden. Jeder richtige Tipp bringt 5 Punkte."
    GameKind.SECRET -> "Alle sehen dasselbe geheime Wort, nur eine Person nicht. Reihum gibt jede Person einen kurzen Hinweis: so, dass die anderen merken, dass du das Wort kennst, aber ohne es zu verraten. Danach stimmt ihr ab, wer blufft. Richtig getippt bringt 10 Punkte. Wer blufft und nicht auffliegt, bekommt 15 Punkte, und 10 extra, wenn das Wort erraten ist."
    GameKind.CARDS -> "Leg eine Karte auf den Stapel, die in Farbe oder Zahl passt. Passt nichts, ziehst du eine Karte und darfst sie gleich legen, wenn sie passt. 🚫 Aussetzen: Die nächste Person ist nicht dran. ⇄ Richtungswechsel: Es geht andersherum weiter. +2: Die nächste Person zieht zwei Karten und setzt aus. 🎨 Farbwunsch passt immer, und du bestimmst die Farbe. Wer zuerst keine Karten mehr hat, gewinnt die Runde und bekommt die Punkte der anderen: Zahlen nach Wert, Sonderkarten 20, Farbwunsch 40."
    GameKind.PHOTO -> "In jeder Runde sehen alle dasselbe Foto, erst stark vergrößert, dann zoomt es langsam heraus. Tippe das richtige Foto an, sobald du es erkennst. Du hast nur einen Versuch. Die schnellste richtige Antwort bringt 10 Punkte, danach 7, 5, 4 und 3. Auf Schwer gibt es keine Auswahl: Du schreibst, was zu sehen ist, und die anderen prüfen die Antworten."
    GameKind.DRAW -> "Wer dran ist, sucht sich eins von drei Wörtern aus und malt es mit dem Finger. Die anderen sehen das Bild live entstehen oder später als Film und tippen ein, was es ist. Fürs Erraten gibt es 10 Punkte und bis zu 5 extra für Schnelligkeit. Wer malt, bekommt 5 Punkte für jede Person, die das Bild errät. Bitte keine Buchstaben oder Zahlen malen."
    GameKind.SEA -> "Beide verstecken Schiffe und Schatztruhen im eigenen Meer. Dann sucht ihr abwechselnd beim anderen. Bei einem Treffer oder einer Truhe bist du noch einmal dran, bei Wasser wechselt ihr. Truhen bringen 2 Punkte und ein Extra: 🔭 Fernrohr (zeigt 9 Felder auf einmal) oder 💥 Salve (untersucht 5 Felder auf einmal). Wer zuerst alle Schiffe gefunden hat, gewinnt. Schiffe berühren sich nie."
    GameKind.PAIRS -> "Decke zwei Karten auf. Sind sie gleich, gehört dir das Paar und du bist noch einmal dran. Sonst drehen sie sich wieder um. Ein Paar bringt 10 Punkte, mehrere hintereinander immer 5 mehr. Allein spielen geht auch."
    GameKind.QUIZ -> "Wer eine Runde beginnt, wählt eine von drei Kategorien. Alle beantworten dieselben 3 Fragen. Richtige Antworten bringen Punkte, schnelle Antworten Bonuspunkte."
    GameKind.WORDS -> "Reihum einen Buchstaben oder das ganze Wort raten. Jeder Fehler malt ein Stück vom Strichmännchen. Ihr könnt ein Zufallswort nehmen oder euch selbst eins ausdenken."
    GameKind.ISLAND -> "Die Familieninsel gibt es nicht mehr."
    GameKind.MILL -> "Erst setzt jede Person abwechselnd 9 Steine, dann wird gezogen. Drei in einer Reihe sind eine Mühle: Dein Stein liegt dann schon, und du tippst einen rot markierten gegnerischen Stein an, um ihn wegzunehmen – aber nie einen, der selbst in einer Mühle steht. Wer nur noch 3 Steine hat, darf springen. Mit 2 Steinen oder ohne Zug hat man verloren."
    GameKind.CHECKERS -> "Steine ziehen schräg nach vorn. Steht ein gegnerischer Stein schräg vor dir und dahinter ist frei, musst du ihn überspringen – auch mehrmals hintereinander und auch rückwärts. Wer die letzte Reihe erreicht, wird Dame und zieht beliebig weit. Wer keine Steine oder keinen Zug mehr hat, verliert."
    GameKind.RUMMY -> "Jede Person bekommt 14 Zahlensteine (1–13 in Rot, Blau, Grün und Schwarz, dazu zwei Joker ★). Lege Folgen (mindestens 3 aufeinanderfolgende Zahlen einer Farbe, z. B. 7 8 9) oder Gruppen (3–4 gleiche Zahlen in verschiedenen Farben) aus. Beim ersten Auslegen brauchst du mindestens 30 Punkte aus eigenen Reihen ohne Joker – je nach Wahl unten zusammen oder in einer einzelnen Reihe; im selben Zug darfst du zusätzlich Reihen mit Joker legen (sie zählen nicht zu den 30). Steine legst du, indem du sie mit dem Finger auf den Tisch ziehst – auf eine Reihe (linke Hälfte = vorne) oder auf eine freie Stelle für eine neue Reihe. Sobald deine 30 Punkte liegen, darfst du die Reihen auf dem Tisch benutzen und umbauen – auch noch im selben Zug. Kannst oder willst du nichts legen, ziehst du einen Stein. Während die anderen dran sind, kannst du eigene Steine antippen und mit 📌 für deinen nächsten Zug vormerken. Wer zuerst alle Steine los ist, gewinnt die Runde und bekommt die Punkte der anderen."
    GameKind.SUDOKU -> "Alle bekommen dasselbe Rätsel und lösen es gleichzeitig. In jede Zeile, jede Spalte und jeden 3×3-Block gehören die Zahlen 1 bis 9 genau einmal. Feld antippen, dann Zahl antippen. Falsche Zahlen werden rot angezeigt und zählen als Fehler. Punkte: je nach Stufe, minus Fehler, plus Bonus für Schnelligkeit und Platz."
    GameKind.TRUTH -> "Wer dran ist, wählt Wahrheit (eine Frage ehrlich beantworten) oder Pflicht (eine kleine Aufgabe erfüllen). Geschafft: Wahrheit 1 Punkt, Pflicht 2 Punkte. Passen ist erlaubt (0 Punkte). Am besten spielt ihr zusammen im selben Raum."
    GameKind.DICE -> "Wer dran ist, würfelt bis zu dreimal mit fünf Würfeln. Würfel antippen hält sie fest, die anderen werden neu geworfen. Danach trägst du genau ein freies Feld ein – passt nichts, trägst du 0 ein (Streichen). Oben zählen gleiche Augen (Einser bis Sechser); ab 63 Punkten oben gibt es 35 Bonuspunkte. Unten: Dreier- und Viererpasch (Summe aller Würfel), Full House 25, kleine Straße 30, große Straße 40, Fünferpasch 50 und Chance (Summe). Nach 13 Runden gewinnt die höchste Summe."
    GameKind.TICTACTOE -> "Abwechselnd ✕ und ◯ setzen. Wer zuerst drei in einer Reihe hat (waagrecht, senkrecht oder schräg), gewinnt die Runde. Jede Runde beginnt die andere Person."
    GameKind.CONNECT4 -> "Abwechselnd einen Stein in eine Spalte fallen lassen. Wer zuerst vier in einer Reihe hat (waagrecht, senkrecht oder schräg), gewinnt die Runde."
}

/** 0.25.0: Auswahl für die Familien-Paare: Standardmotive oder Fotos aus der Galerie. */
private class PairsChoice {
    var gallery by mutableStateOf(false)
    var theme by mutableStateOf(Pairs.MIXED)
    /** Ausgewählte Alben; leer = alle. */
    var albums by mutableStateOf(emptySet<String>())
    var helped by mutableStateOf(emptySet<String>())
    var photos by mutableStateOf(emptyList<String>())

    fun enough(level: GameLevel) = !gallery || photos.size >= Pairs.pairs(level)
    fun setup(level: GameLevel, players: List<String>) = PairsSetup(
        if (gallery) photos.shuffled().take(Pairs.pairs(level)) else Pairs.motifs(theme, level), gallery, helped.filter { it in players })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairsOptions(c: PairsChoice, vm: GamesViewModel, players: List<String>, level: GameLevel, members: List<MemberDto>) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val shared = remember(albums, photos, players) { vm.sharedAlbums(albums, photos, players) }
    LaunchedEffect(shared, c.albums) { c.photos = shared.filter { c.albums.isEmpty() || it.first in c.albums }.flatMap { it.third }.distinct() }
    Text("Motive", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(!c.gallery, onClick = { c.gallery = false }, label = { Text("Standardmotive") }, leadingIcon = { Text("🐶") })
        FilterChip(c.gallery, onClick = { c.gallery = true }, enabled = shared.isNotEmpty(), label = { Text("Fotos aus der Galerie") }, leadingIcon = { Text("📷") })
    }
    if (!c.gallery) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(Pairs.MIXED) + Pairs.THEMES.keys).forEach { t -> FilterChip(c.theme == t, onClick = { c.theme = t }, label = { Text(t) }) }
    } else {
        AlbumChips(c, shared)
        val need = Pairs.pairs(level)
        Text(if (c.photos.size >= need) "$need zufällige Fotos aus ${c.photos.size}. Alle Mitspielenden sehen sie." else "Das sind nur ${c.photos.size} Fotos, gebraucht werden $need. Bitte mehr Alben oder eine leichtere Stufe wählen.",
            style = MaterialTheme.typography.bodySmall, color = if (c.photos.size >= need) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
    }
    if (shared.isEmpty()) Text(if (vm.gamesOnly) "Fotospiele lassen sich am Spiele-Tablet nicht starten, nur mitspielen." else "Für Fotos braucht ihr ein Album, das alle Mitspielenden sehen dürfen.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (players.isNotEmpty()) {
        Text("Zweiter Versuch für Jüngere", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            members.filter { it.id in players }.forEach { m -> FilterChip(m.id in c.helped, onClick = { c.helped = if (m.id in c.helped) c.helped - m.id else c.helped + m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) }) }
        }
        Text("Wer ausgewählt ist, darf nach einem Fehlversuch noch einmal aufdecken.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumChips(c: PairsChoice, shared: List<Triple<String, String, List<String>>>) {
    Text("Aus welchen Alben?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(c.albums.isEmpty(), onClick = { c.albums = emptySet() }, label = { Text("Alle") })
        shared.forEach { (id, title, ids) -> FilterChip(id in c.albums, onClick = { c.albums = if (id in c.albums) c.albums - id else c.albums + id }, label = { Text("$title (${ids.size})", maxLines = 1) }) }
    }
}

/** 0.31.0: Foto-Rätsel – Alben auswählen, die alle Mitspielenden sehen dürfen. */
@Composable
private fun PhotoOptions(c: PairsChoice, vm: GamesViewModel, players: List<String>, need: Int) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val shared = remember(albums, photos, players) { if (vm.gamesOnly) emptyList() else vm.sharedAlbums(albums, photos, players) }
    LaunchedEffect(shared, c.albums) { c.photos = shared.filter { c.albums.isEmpty() || it.first in c.albums }.flatMap { it.third }.distinct() }
    if (shared.isNotEmpty()) AlbumChips(c, shared)
    val ok = c.photos.size >= need
    Text(when {
        vm.gamesOnly -> "Fotospiele lassen sich am Spiele-Tablet nicht starten, nur mitspielen."
        shared.isEmpty() -> "Dafür braucht ihr ein Album mit Fotos, das alle Mitspielenden sehen dürfen."
        ok -> "${c.photos.size} Fotos stehen zur Wahl. Alle Mitspielenden sehen sie."
        else -> "Gebraucht werden mindestens $need Fotos, hier sind es ${c.photos.size}. Bitte mehr Alben wählen."
    }, style = MaterialTheme.typography.bodySmall, color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
}

/** „🏆 Lena (2 Punkte)“ oder „Unentschieden“. */
fun winnerText(g: GameData, name: (String) -> String): String {
    val r = Games.ranking(g)
    if (r.isEmpty()) return "Beendet"
    if (r.size > 1 && r[0].second == r[1].second) return "🤝 Unentschieden (${r[0].second} : ${r[1].second})"
    return "🏆 ${name(r[0].first)} (${r[0].second} ${if (!Board.isBoard(g.kind)) "Punkte" else if (r[0].second == 1) "Sieg" else "Siege"})"
}

private fun levelHint(k: GameKind, l: GameLevel) = when (k) {
    GameKind.CITY -> when (l) { GameLevel.EASY -> "Einfache Buchstaben, 30 Sekunden je Kategorie"; GameLevel.MEDIUM -> "20 Sekunden je Kategorie"; GameLevel.HARD -> "Auch C, J und V, 12 Sekunden je Kategorie" }
    GameKind.WORDGRID -> "${WordGrid.size(l)} × ${WordGrid.size(l)} Buchstaben, ${WordGrid.seconds(l)} Sekunden, Wörter ab ${WordGrid.minLength(l)} Buchstaben"
    GameKind.LUDO -> when (l) { GameLevel.EASY -> "Kurzes Spiel mit 2 Figuren, der Computer spielt locker"; GameLevel.MEDIUM -> "4 Figuren"; GameLevel.HARD -> "4 Figuren, wer rauswerfen kann, muss es tun. Der Computer spielt vorsichtig." }
    GameKind.MAZE -> Maze.size(l).let { (w, h) -> "Irrgarten mit $w × $h Feldern" }
    GameKind.ESTIMATE -> when (l) { GameLevel.EASY -> "Kleine Zahlen aus dem Alltag"; GameLevel.MEDIUM -> "Gemischt, auch Bauwerke und Jahre"; GameLevel.HARD -> "Auch riesige Zahlen und Kniffliges" } + ", ${Party.estimateSeconds(l)} Sekunden je Frage"
    GameKind.EITHER -> when (l) { GameLevel.EASY -> "Fragen für alle"; GameLevel.MEDIUM -> "Dazu Alltag und Familie"; GameLevel.HARD -> "Auch Fragen zum Nachdenken" }
    GameKind.SECRET -> when (l) { GameLevel.EASY -> "Einfache Wörter. Wer blufft, sieht das Thema"; GameLevel.MEDIUM -> "Einfache und mittlere Wörter. Wer blufft, sieht das Thema"; GameLevel.HARD -> "Schwierigere Wörter ohne jede Hilfe fürs Bluffen" }
    GameKind.CARDS -> when (l) { GameLevel.EASY -> "5 Karten, der Computer spielt locker"; GameLevel.MEDIUM -> "7 Karten"; GameLevel.HARD -> "7 Karten. „Zwei ziehen“ darfst du weitergeben, dann werden es 4, 6 …" }
    GameKind.PHOTO -> if (l == GameLevel.HARD) "Ohne Auswahl: Du schreibst, was zu sehen ist" else "${PhotoRiddle.choices(l)} Fotos zur Auswahl, nach ${PhotoRiddle.zoomSeconds(l)} Sekunden ist alles zu sehen"
    GameKind.DRAW -> when (l) { GameLevel.EASY -> "Einfache Wörter, auch für Kinder"; GameLevel.MEDIUM -> "Einfache und mittlere Wörter"; GameLevel.HARD -> "Knifflige Wörter wie Heimweh oder Stau" }
    GameKind.SEA -> "Meer mit ${Sea.size(l)} × ${Sea.size(l)} Feldern, ${Sea.fleet(l).size} Schiffe, ${Sea.chests(l)} Truhen. Der Computer spielt " + when (l) { GameLevel.EASY -> "locker."; GameLevel.MEDIUM -> "ordentlich."; GameLevel.HARD -> "stark." }
    GameKind.PAIRS -> "${2 * Pairs.pairs(l)} Karten"
    GameKind.QUIZ -> when (l) { GameLevel.EASY -> "Kinderfragen, ${Quiz.seconds(l)} s Zeit"; GameLevel.MEDIUM -> "Gemischt, ${Quiz.seconds(l)} s Zeit"; GameLevel.HARD -> "Knifflig, ${Quiz.seconds(l)} s Zeit" }
    GameKind.WORDS -> "Kurze bis lange Wörter, ${Words.maxWrong(l)} Fehlversuche"
    GameKind.SUDOKU -> "${Sudoku.givens(l)} Zahlen vorgegeben"
    GameKind.TRUTH -> when (l) { GameLevel.EASY -> "Karten für Kinder"; GameLevel.MEDIUM -> "Gemischte Karten"; GameLevel.HARD -> "Auch kniffligere Karten" }
    GameKind.ISLAND, GameKind.DICE -> ""
    GameKind.RUMMY -> when (l) {
        GameLevel.EASY -> "Computer spielt locker – gut zum Üben"
        GameLevel.MEDIUM -> "Computer legt eigene Reihen und legt an"
        GameLevel.HARD -> "Computer baut den ganzen Tisch um und holt sich Joker – schwer zu schlagen"
    } + " (gilt nur gegen den Computer)"
    GameKind.TICTACTOE, GameKind.CONNECT4, GameKind.MILL, GameKind.CHECKERS -> when (l) {
        GameLevel.EASY -> "Computer spielt locker – gut zum Üben"
        GameLevel.MEDIUM -> "Computer gewinnt, wenn er kann, und wehrt ab"
        GameLevel.HARD -> "Computer rechnet voraus – schwer zu schlagen"
    } + " (gilt nur gegen den Computer)"
}

// ============================================================ Ein Spiel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(nav: NavHostController, id: String, vm: GamesViewModel = hiltViewModel()) {
    val item by vm.game(id).collectAsStateWithLifecycle(null)
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val it = item
    // 0.21.0: alle Familienspiele im Querformat ohne Kopfzeile und Systemleisten (bisher nur Zahlen-Rommé). Der Aufbau bleibt
    // beim Drehen derselbe, damit Zug, Zeit und Auswahl erhalten bleiben.
    val wide = it != null && androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (wide) FullscreenWhileShown()
    val menuButton: @Composable (Color) -> Unit = { tint ->
        if (it != null && vm.isAdmin(it)) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mehr", tint = tint) }
            DropdownMenu(menu, { menu = false }) {
                if (it.data.party != null) { if (!it.data.finished) DropdownMenuItem({ Text("Runde jetzt auswerten") }, { menu = false; vm.skip(id) }, leadingIcon = { Icon(Icons.Default.SkipNext, null) }) }
                else if (!it.data.finished && it.data.current != me?.member?.id && !Board.isBoard(it.data.kind) && it.data.kind != GameKind.RUMMY && it.data.kind != GameKind.SUDOKU && it.data.kind != GameKind.SEA) DropdownMenuItem({ Text("${vm.name(it.data.current)} überspringen") }, { menu = false; vm.skip(id) }, leadingIcon = { Icon(Icons.Default.SkipNext, null) })
                if (!it.data.finished) DropdownMenuItem({ Text("Spiel beenden") }, { menu = false; vm.finish(id) }, leadingIcon = { Icon(Icons.Default.Flag, null) })
                DropdownMenuItem({ Text("Spiel löschen") }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Default.Delete, null) })
            }
        }
    }
    /** Zurück und Menü – im Querformat statt der Kopfzeile. */
    val rail: @Composable (Color) -> Unit = { tint ->
        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = tint) }
        menuButton(tint)
    }
    SubScaffold(it?.data?.let { g -> "${g.kind.emoji} ${g.title.ifBlank { g.kind.title }}" } ?: "Spiel", nav, actions = { menuButton(LocalContentColor.current) }, bar = !wide) { pad ->
        val ownTable = it?.data?.kind == GameKind.RUMMY   // zeichnet Zurück und Menü selbst auf den Spieltisch
        Row(Modifier.fillMaxSize().padding(pad).then(if (wide && !ownTable) Modifier.windowInsetsPadding(WindowInsets.displayCutout) else Modifier)) {
        if (wide && !ownTable) Column(Modifier.width(48.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) { rail(LocalContentColor.current) }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (it == null) {
                Text("Spiel wird geladen …", Modifier.align(Alignment.Center))
                return@Box
            }
            val myId = me?.member?.id
            val ctx = GameCtx(it, myId, members, vm, wide)
            when (it.data.kind) {
                GameKind.QUIZ -> QuizGame(ctx)
                GameKind.WORDS -> WordsGame(ctx)
                GameKind.ISLAND -> Text("Die Familieninsel gibt es nicht mehr.", Modifier.align(Alignment.Center))
                GameKind.TICTACTOE, GameKind.CONNECT4 -> BoardGame(ctx)
                GameKind.MILL, GameKind.CHECKERS -> ClassicGame(ctx)
                GameKind.RUMMY -> RummyGame(ctx, if (wide) rail else null)
                GameKind.SUDOKU -> SudokuGame(ctx)
                GameKind.TRUTH -> TruthGame(ctx)
                GameKind.DICE -> DiceGame(ctx)
                GameKind.DRAW -> DrawGame(ctx)
                GameKind.SEA -> SeaGame(ctx)
                GameKind.PAIRS -> PairsGame(ctx)
                GameKind.LUDO -> LudoGame(ctx)
                GameKind.CITY, GameKind.WORDGRID, GameKind.MAZE, GameKind.ESTIMATE, GameKind.EITHER, GameKind.SECRET, GameKind.PHOTO -> PartyGame(ctx)
                GameKind.CARDS -> CardsGame(ctx)
            }
            if (it.data.finished && it.data.kind != GameKind.ISLAND) Confetti(Modifier.matchParentSize())
            // Familien-Paare und Schatzsuche zeigen erst den Zug der anderen und melden sich danach selbst
            if (it.data.kind != GameKind.PAIRS && it.data.kind != GameKind.SEA && it.data.kind != GameKind.LUDO && it.data.kind != GameKind.CARDS && it.data.party == null) YourTurnFlash(ctx.myTurn, Modifier.matchParentSize())
        }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Spiel löschen?") },
        text = { Text("Das Spiel verschwindet für alle Mitspieler.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(id); nav.popBackStack() }) { Text("Löschen") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}

/**
 * 0.17.0: Kurzes Zeichen, sobald man (bei offenem Spiel) an die Reihe kommt: Vibration und ein aufleuchtender Rand
 * mit „Du bist dran!“ in der Mitte. Nicht beim Öffnen, nur beim Wechsel „andere dran“ → „ich dran“.
 */
@Composable
fun YourTurnFlash(myTurn: Boolean, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var prev by remember { mutableStateOf(myTurn) }
    var flashKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(myTurn) {
        if (myTurn && !prev) { flashKey++; de.reuschlerit.familyplaner.ui.components.Haptics.success(context) }
        prev = myTurn
    }
    if (flashKey == 0) return
    val p by rememberTimeProgress(flashKey, 1600)
    if (p >= 1f) return
    val alpha = if (p < 0.15f) p / 0.15f else (1f - (p - 0.15f) / 0.85f)
    val primary = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = 14.dp.toPx()
            drawRect(primary.copy(alpha = 0.55f * alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 2))
        }
        // Kein Surface: das würde Berührungen abfangen
        Box(Modifier.scale(0.85f + 0.15f * kotlin.math.min(1f, p * 5f)).clip(RoundedCornerShape(24.dp)).background(primary.copy(alpha = 0.92f * alpha))) {
            Text("🎲 Du bist dran!", color = Color.White.copy(alpha = alpha), fontWeight = FontWeight.Black, fontSize = 26.sp,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp))
        }
    }
}

/** Was jedes Spiel braucht. */
class GameCtx(val item: Item<GameData>, val myId: String?, val members: List<MemberDto>, val vm: GamesViewModel,
    /** Querformat im Vollbild (0.21.0). */ val wide: Boolean = false) {
    val g get() = item.data
    val myTurn get() = if (g.kind == GameKind.SUDOKU) !g.finished && myId in g.players && myId !in g.sudoku?.done.orEmpty()
        else if (g.kind == GameKind.DRAW) Draw.canAct(g, myId) else if (g.party != null) Party.canAct(g, myId) else !g.finished && g.current == myId && myId != null
    fun name(id: String?) = if (id == Board.CPU) "Computer" else members.firstOrNull { it.id == id }?.name ?: "Jemand"
    fun member(id: String?) = members.firstOrNull { it.id == id }
    fun move(change: (GameData) -> GameData?) = vm.move(item.id, change)
}

/**
 * 0.21.0: Aufteilung eines Spiels. Hochformat: alles untereinander. Querformat: links das Spielfeld in voller Höhe, rechts der Rest.
 * [main] bekommt im Hochformat die volle Breite vorgegeben; im Querformat passt sich das Feld in den Platz ein.
 */
@Composable
fun GamePanes(ctx: GameCtx, top: @Composable ColumnScope.() -> Unit, main: @Composable (Modifier) -> Unit, bottom: @Composable ColumnScope.() -> Unit) {
    // Beide Teile ziehen beim Drehen um, statt neu zu entstehen – so bleibt z. B. halb Eingetipptes stehen
    val mainNow by rememberUpdatedState(main); val bottomNow by rememberUpdatedState(bottom)
    val field = remember { movableContentOf<Modifier> { m -> mainNow(m) } }
    val rest = remember { movableContentWithReceiverOf<ColumnScope> { bottomNow() } }
    if (ctx.wide) Row(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1.15f).fillMaxHeight(), contentAlignment = Alignment.Center) { field(Modifier) }
        Column(Modifier.weight(1f).fillMaxHeight().imePadding().verticalScroll(rememberScrollState()).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { top(); rest() }
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        top(); field(Modifier.fillMaxWidth()); rest()
        Spacer(Modifier.height(40.dp))
    }
}

/** Punktestand mit Krone für die Führung und Markierung, wer dran ist. */
@Composable
fun Scoreboard(ctx: GameCtx, title: String = "Punkte", modifier: Modifier = Modifier) {
    val g = ctx.g
    val best = g.scores.values.maxOrNull() ?: 0
    FpCard(modifier) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        g.players.forEach { p ->
            val score by animateIntAsState(g.score(p), tween(900), label = "score")
            val current = !g.finished && if (g.party != null) Party.canAct(g, p) else p == g.current
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box { PlayerAvatar(ctx, p, 32.dp); if (best > 0 && g.score(p) == best && g.kind != GameKind.ISLAND) Text("👑", fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).offset(6.dp, (-8).dp)) }
                Text(ctx.name(p) + if (p == ctx.myId) " (du)" else "", Modifier.weight(1f).padding(start = 10.dp), fontWeight = if (current) FontWeight.Bold else null)
                if (current) Text("⏳ dran ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("$score", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Banner: wer dran ist, letzter Zug. */
@Composable
fun TurnBanner(ctx: GameCtx) {
    val g = ctx.g
    val color = when { g.finished -> MaterialTheme.colorScheme.tertiaryContainer; ctx.myTurn -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerHigh }
    Surface(color = color, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            AnimatedContent(Triple(g.finished, ctx.myTurn, g.current), label = "turn") { (fin, mine, cur) ->
                Text(
                    when {
                        fin -> if (g.kind == GameKind.ISLAND) "🏝️ Spiel beendet – danke fürs gemeinsame Bauen!" else Games.ranking(g).let { r ->
                            if (r.size > 1 && r[0].second == r[1].second) "🤝 Unentschieden!" else "🏆 ${ctx.name(r[0].first)} gewinnt mit ${r[0].second} ${if (!Board.isBoard(g.kind)) "Punkten" else if (r[0].second == 1) "Sieg" else "Siegen"}!"
                        }
                        g.kind == GameKind.DRAW && !mine && g.draw?.word == null -> "🎨 ${ctx.name(cur)} malt als Nächstes"
                        g.kind == GameKind.DRAW -> "🎨 Du malst!"
                        mine -> "🎲 Du bist am Zug!"
                        else -> "⏳ ${ctx.name(cur)} ist am Zug"
                    }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
            }
            g.lastMove?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
            if (!ctx.myTurn && !g.finished) Text("Du bekommst eine Benachrichtigung, sobald du dran bist.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Fortschritt 0 → 1 über [durationMs] nach echter Zeit (läuft auch, wenn am Handy Animationen aus sind). */
@Composable
fun rememberTimeProgress(key: Any, durationMs: Int): State<Float> {
    val p = remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(key) {
        val start = withFrameMillis { it }
        while (p.floatValue < 1f) withFrameMillis { now -> p.floatValue = ((now - start) / durationMs.toFloat()).coerceAtMost(1f) }
    }
    return p
}

/** Konfetti-Regen (für Sieg, richtige Antwort, neues Zeitalter). */
@Composable
fun Confetti(modifier: Modifier = Modifier, pieces: Int = 90, durationMs: Int = 3500, key: Any = Unit) {
    val progress = rememberTimeProgress(key, durationMs)
    val parts = remember(key) {
        val r = Random(key.hashCode())
        List(pieces) { floatArrayOf(r.nextFloat(), r.nextFloat() * 0.5f, 0.6f + r.nextFloat() * 0.8f, r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 0.2f, r.nextInt(6).toFloat()) }
    }
    val colors = listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFFEC4899))
    if (progress.value >= 1f) return
    Canvas(modifier) {
        val t = progress.value
        parts.forEach { p ->
            val y = (-0.1f - p[1] + t * p[2] * 1.6f) * size.height
            if (y < -20f || y > size.height + 20f) return@forEach
            val x = (p[0] + kotlin.math.sin((t * 10f + p[3]).toDouble()).toFloat() * 0.03f + p[4] * t) * size.width
            val rot = p[3] + t * 720f
            val c = colors[p[5].toInt()].copy(alpha = (1f - t * 0.6f).coerceIn(0f, 1f))
            drawContext.canvas.save()
            drawContext.transform.rotate(rot, Offset(x, y))
            drawRect(c, Offset(x - 5f, y - 3f), Size(10f + p[5] * 1.5f, 6f))
            drawContext.canvas.restore()
        }
    }
}
