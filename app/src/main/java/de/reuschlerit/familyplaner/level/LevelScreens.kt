package de.reuschlerit.familyplaner.level

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.games.Confetti
import de.reuschlerit.familyplaner.games.rememberTimeProgress
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import de.reuschlerit.familyplaner.ui.theme.isAppDark
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================ Bausteine

/** Farben je Stufe (passend zu den Sticker-Ausgaben): Level 1–20 Klassik, 21–40 Silber, 41–60 Gold, 61–80 Regenbogen, 81–100 Diamant. */
private fun tierOf(level: Int) = ((level.coerceIn(1, Levels.MAX) - 1) / 20)

private fun tierColors(tier: Int): List<Color> = when (tier) {
    0 -> listOf(Color(0xFF34D399), Color(0xFF059669))
    1 -> listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF64748B))
    2 -> listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), Color(0xFFB45309))
    3 -> listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF22C55E), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFFEF4444))
    else -> listOf(Color(0xFFA5F3FC), Color(0xFFE0E7FF), Color(0xFFF0ABFC), Color(0xFFA5F3FC))
}

/** Rundes Abzeichen mit der Levelzahl. */
@Composable
fun LevelBadge(level: Int, size: Dp = 56.dp, modifier: Modifier = Modifier) {
    val tier = tierOf(level)
    val colors = tierColors(tier)
    val spin = if (tier >= 3) rememberInfiniteTransition(label = "badge").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin").value else 0f
    val density = LocalDensity.current
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            // Zackenkranz wie ein Siegel
            val path = Path()
            val spikes = 16
            for (i in 0 until spikes * 2) {
                val a = (i * PI / spikes + spin * PI / 180).toFloat()
                val rr = if (i % 2 == 0) r else r * 0.88f
                val p = Offset(center.x + rr * cos(a), center.y + rr * sin(a))
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, Brush.sweepGradient(colors, center))
            drawCircle(Brush.linearGradient(colors.take(3).reversed(), Offset.Zero, Offset(this.size.width, this.size.height)), r * 0.74f)
            drawCircle(Color.White.copy(alpha = 0.55f), r * 0.74f, style = Stroke(r * 0.06f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("LEVEL", fontSize = with(density) { (size * 0.13f).toSp() }, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = with(density) { (size * 0.14f).toSp() })
            Text("$level", fontSize = with(density) { (size * 0.34f).toSp() }, fontWeight = FontWeight.Black, color = Color.White, lineHeight = with(density) { (size * 0.36f).toSp() },
                style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 4f)))
        }
    }
}

/** Karte „Name · Level 3 · 12 / 70 XP“ mit Fortschrittsbalken. */
@Composable
fun LevelCard(name: String, info: Levels.Info, modifier: Modifier = Modifier, newStickers: Int = 0, onClick: (() -> Unit)? = null) {
    val progress by animateFloatAsState(info.progress, tween(900), label = "xp")
    FpCard(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LevelBadge(info.level, 64.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$name · Level ${info.level}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                    Text("  ${info.xpInLevel} / ${info.need} XP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).clip(RoundedCornerShape(6.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFFA855F7)))))
                }
                Text(
                    when {
                        info.maxed -> "Höchstes Level erreicht – Album komplett! 🏆"
                        info.level >= Levels.MAX -> "Noch ${info.toNext} XP bis das Album komplett ist"
                        else -> "Noch ${info.toNext} XP bis Level ${info.level + 1}"
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("🌟 ${info.stickers} von ${Levels.TOTAL_STICKERS} Stickern" + if (newStickers > 0) " · ✨ $newStickers neu!" else "",
                    style = MaterialTheme.typography.bodySmall, fontWeight = if (newStickers > 0) FontWeight.Bold else null,
                    color = if (newStickers > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Level-Karte für die Startseite (öffnet „Level & Sticker“). */
@Composable
fun LevelHomeCard(nav: NavHostController, vm: LevelViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    vm.seenVersion.collectAsStateWithLifecycle().value
    val id = me?.member?.id ?: return
    val info = Levels.of(Levels.total(entries, id))
    val newOnes = (info.stickers - vm.seen(id).coerceAtLeast(0)).coerceAtLeast(0)
    LevelCard(me?.member?.name ?: "", info, newStickers = newOnes) { nav.navigate(if (newOnes > 0) "stickers" else "level") }
}

/** Ein Sticker: ausgestanzt mit weißem Rand und Rahmen je Ausgabe. Gesperrte Sticker sind gestrichelte Platzhalter. */
@Composable
fun StickerView(s: Stickers.Sticker, unlocked: Boolean, size: Dp, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val tilt = remember(s.index) { ((s.index * 37) % 13 - 6).toFloat() }
    val ed = s.page.let { (it - 1) / 20 }.coerceAtMost(4)
    val outline = MaterialTheme.colorScheme.outline
    val shimmer = if (unlocked && ed >= 3) rememberInfiniteTransition(label = "st").animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "sh").value else 0f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2 * 0.92f
            if (!unlocked) {
                drawCircle(outline.copy(alpha = 0.08f), r)
                drawCircle(outline.copy(alpha = 0.5f), r, style = Stroke(3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
                return@Canvas
            }
            val theme = Color(s.theme.color)
            drawCircle(Color.Black.copy(alpha = 0.18f), r, center + Offset(0f, r * 0.06f))
            drawCircle(Color.White, r)
            val inner = r * 0.84f
            val ring: Brush = when (ed) {
                0 -> SolidColor(theme)
                1 -> Brush.linearGradient(listOf(Color(0xFFF8FAFC), Color(0xFF94A3B8), Color(0xFFE2E8F0), Color(0xFF64748B)), Offset.Zero, Offset(this.size.width, this.size.height))
                2 -> Brush.linearGradient(listOf(Color(0xFFFDE68A), Color(0xFFD97706), Color(0xFFFEF3C7), Color(0xFFB45309)), Offset.Zero, Offset(this.size.width, this.size.height))
                3 -> Brush.sweepGradient(listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF22C55E), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFFEF4444)), center)
                else -> Brush.sweepGradient(listOf(Color(0xFF22D3EE), Color(0xFFE0F2FE), Color(0xFFE879F9), Color(0xFF818CF8), Color(0xFFE0F2FE), Color(0xFF22D3EE)), center)
            }
            rotate(shimmer) { drawCircle(ring, inner) }
            drawCircle(Brush.radialGradient(listOf(Color.White, theme.copy(alpha = 0.25f).compositeOver(Color.White)), center, inner * 0.9f), inner * 0.86f)
            // Glanzlicht
            drawArc(Color.White.copy(alpha = 0.7f), 200f, 60f, false, center - Offset(inner * 0.7f, inner * 0.7f), Size(inner * 1.4f, inner * 1.4f), style = Stroke(r * 0.05f))
            if (ed == 4) {
                // Funkeln beim Diamant-Sticker
                for (k in 0 until 4) {
                    val a = (k * 90 + shimmer) * PI.toFloat() / 180
                    val p = center + Offset(cos(a) * r * 0.95f, sin(a) * r * 0.95f)
                    val l = r * 0.13f * (0.6f + 0.4f * sin(a * 3))
                    drawLine(Color(0xFF0EA5E9), p - Offset(l, 0f), p + Offset(l, 0f), 4f)
                    drawLine(Color(0xFF0EA5E9), p - Offset(0f, l), p + Offset(0f, l), 4f)
                }
            }
        }
        if (unlocked) Text(s.emoji, fontSize = with(density) { (size * 0.42f).toSp() }, modifier = Modifier.rotate(tilt))
        else Text("?", fontSize = with(density) { (size * 0.3f).toSp() }, color = outline.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
    }
}

// ============================================================ Level & Rangliste

@Composable
fun LevelScreen(nav: NavHostController, vm: LevelViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    vm.seenVersion.collectAsStateWithLifecycle().value
    val myId = me?.member?.id
    var selected by remember { mutableStateOf<String?>(null) }
    var period by remember { mutableStateOf(LevelViewModel.Companion.Period.ALL) }
    val who = selected ?: myId
    val people = members.filter { it.role != Role.GUEST }

    SubScaffold("Level & Sticker", nav) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (who != null) item {
                val info = Levels.of(Levels.total(entries, who))
                val newOnes = if (who == myId) (info.stickers - vm.seen(who).coerceAtLeast(0)).coerceAtLeast(0) else 0
                LevelCard(people.firstOrNull { it.id == who }?.name ?: "", info, newStickers = newOnes)
                Button(onClick = { nav.navigate(if (who == myId) "stickers" else "stickers/$who") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("📒  " + if (who == myId) "Mein Stickeralbum" else "Stickeralbum von ${people.firstOrNull { it.id == who }?.name ?: ""}")
                }
            }
            item {
                FpCard {
                    Text("🏆 Familien-Rangliste", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LevelViewModel.Companion.Period.entries.forEach { p -> FilterChip(period == p, onClick = { period = p }, label = { Text(p.label) }) }
                    }
                    val ranked = people.map { it to LevelViewModel.score(entries, it.id, period) }.sortedByDescending { it.second }
                    val top = ranked.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
                    ranked.forEachIndexed { i, (m, v) ->
                        val info = Levels.of(Levels.total(entries, m.id))
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (m.id == who) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                            .padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(when { v == 0 -> "  "; i == 0 -> "🥇"; i == 1 -> "🥈"; i == 2 -> "🥉"; else -> "${i + 1}." }, fontSize = 20.sp, modifier = Modifier.width(32.dp), textAlign = TextAlign.Center)
                            Surface(onClick = { selected = m.id }, color = Color.Transparent, modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box { MemberAvatar(m, 40.dp); LevelBadge(info.level, 24.dp, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp)) }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(m.name + if (m.id == myId) " (du)" else "", fontWeight = FontWeight.SemiBold)
                                        val frac by animateFloatAsState(v.toFloat() / top, tween(700), label = "r")
                                        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Color(0xFFF59E0B)))
                                        }
                                    }
                                    Text(if (period == LevelViewModel.Companion.Period.WINS) "$v 🏆" else "$v XP", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (who != null) {
                val mine = entries.filter { it.memberId == who }.take(25)
                item { Text("Zuletzt bekommen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp)) }
                if (mine.isEmpty()) item {
                    Text("Noch keine Punkte. Erledige eine Aufgabe oder spiele ein Familienspiel!", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(mine) { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(e.kind.emoji, fontSize = 20.sp)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(e.reason, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(LevelViewModel.dayText(e.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("+${e.xp} XP", fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                    }
                }
            }
            item {
                FpCard {
                    Text("So sammelst du XP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    listOf(
                        "✅" to "Aufgabe erledigt: 10 XP + 5 XP je ⭐",
                        "🏆" to "Spiel gewonnen: 30 XP (Mittel +5, Schwer +10)",
                        "🎲" to "Mitgespielt: 10 XP",
                        "🤖" to "Sieg gegen den Computer: 10 / 15 / 25 XP",
                        "🧩" to "Sudoku gelöst: 10 / 15 / 25 XP (Leicht / Mittel / Schwer)",
                        "🔢" to "Zahlenschieber: 1 XP und 1 weiterer je 1.000 Punkte, höchstens 20 je Spiel",
                        "🖼️" to "Schiebepuzzle gelöst: 3 / 8 / 15 XP (3 × 3 / 4 × 4 / 5 × 5)",
                        "⏱️" to "Aus Spielen höchstens ${Xp.GAME_DAILY_CAP} XP pro Tag",
                        "📒" to "Je Level 10 Sticker – bis Level ${Levels.MAX} (${Levels.TOTAL_STICKERS} Sticker)",
                    ).forEach { (e, t) -> Row(Modifier.padding(top = 6.dp)) { Text(e, Modifier.width(30.dp)); Text(t, style = MaterialTheme.typography.bodyMedium) } }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

// ============================================================ Stickeralbum

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerAlbumScreen(nav: NavHostController, memberId: String? = null, vm: LevelViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    vm.seenVersion.collectAsStateWithLifecycle().value
    val myId = me?.member?.id
    var who by remember(memberId, myId) { mutableStateOf(memberId ?: myId) }
    val owner = members.firstOrNull { it.id == who }
    val info = Levels.of(Levels.total(entries, who ?: ""))
    val unlocked = info.stickers
    val currentPage = (info.level - 1).coerceIn(0, Levels.MAX - 1)
    val pager = rememberPagerState(initialPage = currentPage) { Levels.MAX }
    val scope = rememberCoroutineScope()
    LaunchedEffect(who, entries.isNotEmpty()) { pager.scrollToPage(currentPage) }

    // Neue Sticker feiern (nur im eigenen Album)
    val seen = if (who == myId && who != null) vm.seen(who!!).coerceAtLeast(0) else unlocked
    val fresh = if (unlocked > seen && entries.isNotEmpty()) (maxOf(seen, unlocked - 10) until unlocked).map { Stickers.get(it) } else emptyList()

    SubScaffold("Stickeralbum", nav, actions = {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(end = 8.dp)) {
            Text("$unlocked von ${Levels.TOTAL_STICKERS}", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontWeight = FontWeight.Bold)
        }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            val people = members.filter { it.role != Role.GUEST }
            if (people.size > 1) FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                people.forEach { m -> FilterChip(who == m.id, onClick = { who = m.id }, label = { Text(if (m.id == myId) "Meins" else m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) }) }
            }
            HorizontalPager(pager, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { page ->
                AlbumPage(page + 1, unlocked, owner?.name ?: "")
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                FilledTonalIconButton(onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }, enabled = pager.currentPage > 0) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Vorige Seite")
                }
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(horizontal = 12.dp),
                    onClick = { scope.launch { pager.animateScrollToPage(currentPage) } }) {
                    Text("Seite ${pager.currentPage + 1} von ${Levels.MAX}", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold)
                }
                FilledIconButton(onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(Levels.MAX - 1)) } }, enabled = pager.currentPage < Levels.MAX - 1) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "Nächste Seite")
                }
            }
        }
    }
    if (fresh.isNotEmpty() && who == myId) NewStickersDialog(fresh) {
        vm.markSeen(myId!!, unlocked)
        scope.launch { pager.animateScrollToPage(currentPage) }
    }
}

@Composable
private fun AlbumPage(level: Int, unlocked: Int, ownerName: String) {
    val stickers = Stickers.page(level)
    val theme = stickers.first().theme
    val edition = stickers.first().edition
    val dark = isAppDark()
    val paper = if (dark) Color(0xFF2B2620) else Color(0xFFFFF8EA)
    val cover = Color(theme.color)
    val have = stickers.count { it.index < unlocked }
    Surface(shape = RoundedCornerShape(18.dp), color = cover, shadowElevation = 4.dp, modifier = Modifier.fillMaxSize().padding(vertical = 8.dp)) {
        Box(Modifier.padding(start = 14.dp, top = 6.dp, end = 6.dp, bottom = 6.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = paper, modifier = Modifier.fillMaxSize()) {
                Box {
                    // Naht am Rand
                    val stitch = if (dark) Color.White.copy(alpha = 0.25f) else cover.copy(alpha = 0.55f)
                    Canvas(Modifier.matchParentSize()) {
                        val inset = 10.dp.toPx()
                        drawRoundRect(stitch, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), CornerRadius(10.dp.toPx()),
                            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))))
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(50), color = cover) {
                                Text(theme.name, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("${edition.emoji} ${edition.name}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Text("Level $level", Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(if (have == 10) "Seite komplett! 🎉" else "$have von 10 Stickern" + if (ownerName.isNotBlank()) " · $ownerName" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                        stickers.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                                row.forEach { s ->
                                    val got = s.index < unlocked
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        StickerView(s, got, 96.dp)
                                        Text(if (got) s.name else "Nr. ${s.slot + 1}", style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (got) FontWeight.SemiBold else null, textAlign = TextAlign.Center,
                                            color = if (got) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** „Neue Sticker!“ – die Sticker springen nacheinander herein. */
@Composable
private fun NewStickersDialog(stickers: List<Stickers.Sticker>, onDone: () -> Unit) {
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            val t by rememberTimeProgress(stickers.first().index, 600 + stickers.size * 350)
            val total = 600f + stickers.size * 350f
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(24.dp)) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✨ Neue Sticker! ✨", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    Text(if (stickers.size == 1) "Du hast einen neuen Sticker bekommen." else "Du hast ${stickers.size} neue Sticker bekommen.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
                    stickers.chunked(3).forEachIndexed { r, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            row.forEachIndexed { c, s ->
                                val i = r * 3 + c
                                val local = ((t * total - i * 350f) / 450f).coerceIn(0f, 1f)
                                // Hineinspringen mit Überschwingen und Drehung
                                val pop = if (local <= 0f) 0f else local + 0.4f * sin(local * PI.toFloat())
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp)) {
                                    StickerView(s, true, 76.dp, Modifier.graphicsLayer { scaleX = pop; scaleY = pop; rotationZ = (1f - local) * -180f; alpha = if (local > 0f) 1f else 0f })
                                    Text(s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = local })
                                }
                            }
                        }
                    }
                    Button(onClick = onDone, modifier = Modifier.padding(top = 14.dp)) { Text("📒 Ins Album kleben") }
                }
            }
            Confetti(Modifier.matchParentSize(), key = stickers.first().index)
        }
    }
}
