package de.reuschlerit.familyplaner.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import de.reuschlerit.familyplaner.ui.theme.DesignStore
import de.reuschlerit.familyplaner.ui.theme.isAppDark
import de.reuschlerit.familyplaner.ui.theme.TileStyle
import de.reuschlerit.familyplaner.ui.theme.styleOf
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

/** Kacheln der Startseite anordnen: ziehen, Darstellung wählen (Symbol, Liste, Kachel, breit, mit Inhalt), ausblenden. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TilesEditScreen(vm: FamilyViewModel, nav: NavHostController) {
    val s by DesignStore.settings.collectAsState()
    val visible = remember { ModuleCatalog.visible({ vm.canSee(it) }, vm.isParent) }
    var order by remember(s.groupTiles) { mutableStateOf(ModuleCatalog.arrange(visible, s.tileOrder, s.groupTiles).map { it.key }) }
    val byKey = visible.associateBy { it.key }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowH = 68.dp
    val rowPx = with(LocalDensity.current) { rowH.toPx() }

    fun persist() = DesignStore.update { it.copy(tileOrder = order) }
    fun canSwap(a: String, b: String) = !s.groupTiles || byKey[a]?.section == byKey[b]?.section
    fun move(key: String, dir: Int): Boolean {
        val i = order.indexOf(key); val j = i + dir
        if (i < 0 || j !in order.indices || !canSwap(key, order[j])) return false
        order = order.toMutableList().also { it[i] = it[j]; it[j] = key }
        return true
    }

    SubScaffold("Kacheln anpassen", nav, actions = {
        TextButton(onClick = {
            DesignStore.update { it.copy(tileOrder = emptyList(), hiddenTiles = emptySet(), wideTiles = emptySet(), groupTiles = false,
                detailTiles = de.reuschlerit.familyplaner.ui.theme.DEFAULT_DETAIL_TILES, tileStyle = TileStyle.ICON, tileStyles = emptyMap(), iconColumns = 4) }
            order = ModuleCatalog.arrange(visible, emptyList(), false).map { it.key }
        }) { Text("Standard") }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState(), enabled = dragKey == null).padding(horizontal = 16.dp)) {
            Text("Am Griff ⠿ ziehen zum Verschieben. Über das Symbol rechts wählst du je Kachel die Darstellung: nur Symbol, Liste, Kachel, breit oder mit Inhalt " +
                "(z. B. die heutigen Termine). Ausgeblendete Kacheln findest du weiter unter „Mehr“.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Alle Kacheln als", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TileStyle.entries.forEach { st ->
                    FilterChip(s.tileStyle == st && s.tileStyles.isEmpty(), { DesignStore.update { it.copy(tileStyle = st, tileStyles = emptyMap()) } },
                        label = { Text(st.label) }, leadingIcon = { Icon(styleIcon(st), null, Modifier.size(18.dp)) })
                }
            }
            if (s.tileStyles.isNotEmpty()) Text("${s.tileStyles.size} Kachel(n) weichen ab. Ein Tipp oben stellt alle gleich.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Symbole je Zeile", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (3..6).forEach { n -> FilterChip(s.iconColumns == n, { DesignStore.update { it.copy(iconColumns = n) } }, label = { Text("$n") }) }
            }
            ListItem(
                headlineContent = { Text("Nach Themen gruppieren") },
                supportingContent = { Text(if (s.groupTiles) "Verschieben innerhalb eines Themas" else "Völlig freie Reihenfolge") },
                trailingContent = { Switch(s.groupTiles, { v -> DesignStore.update { it.copy(groupTiles = v, tileOrder = order) } }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )
            ListItem(
                headlineContent = { Text("Favoriten unter „Mehr“") },
                supportingContent = { Text("Eigene Lieblings-Bereiche unter „Mehr“ direkt unter der Suche") },
                trailingContent = { Switch(s.favoritesEnabled, { v -> DesignStore.update { it.copy(favoritesEnabled = v) } }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )
            ListItem(
                headlineContent = { Text("Moderne Kacheln") },
                supportingContent = { Text(if (s.modernTiles) "Farbverlauf und bunte Symbole wie bei den Familienspielen" else "Klassische Kacheln") },
                trailingContent = { Switch(s.modernTiles, { v -> DesignStore.update { it.copy(modernTiles = v) } }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )
            ListItem(
                headlineContent = { Text("Farbige Kacheln") },
                supportingContent = { Text("Helle Pastellfarben, je Kachel über die Palette änderbar") },
                trailingContent = { Switch(s.colorTiles, { v -> DesignStore.update { it.copy(colorTiles = v) } }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))
            order.forEachIndexed { index, key ->
                val m = byKey[key] ?: return@forEachIndexed
                if (s.groupTiles && (index == 0 || byKey[order[index - 1]]?.section != m.section)) {
                    Text(m.section.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp))
                }
                key(key) {
                val hidden = key in s.hiddenTiles
                val style = s.styleOf(key)
                var menu by remember { mutableStateOf(false) }
                var colorDialog by remember { mutableStateOf(false) }
                val dragging = dragKey == key
                val base = tileBaseColor(key, m.color, s.colorTiles, s.tileColors)
                val rowBg = base?.let { pastelOf(it, isAppDark()) } ?: MaterialTheme.colorScheme.surfaceContainerLow
                Row(
                    Modifier.fillMaxWidth().height(rowH).padding(vertical = 3.dp)
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                        .then(if (dragging) Modifier.shadow(8.dp, MaterialTheme.shapes.medium) else Modifier)
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh else rowBg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.fillMaxHeight().width(44.dp).pointerInput(key, s.groupTiles) {
                            detectDragGestures(
                                onDragStart = { dragKey = key; dragOffset = 0f },
                                onDragEnd = { dragKey = null; dragOffset = 0f; persist() },
                                onDragCancel = { dragKey = null; dragOffset = 0f; persist() },
                            ) { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                                if (dragOffset > rowPx / 2 && move(key, 1)) dragOffset -= rowPx
                                else if (dragOffset < -rowPx / 2 && move(key, -1)) dragOffset += rowPx
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.DragIndicator, "Verschieben", tint = MaterialTheme.colorScheme.outline) }
                    Box(Modifier.size(36.dp).clip(MaterialTheme.shapes.small).background(Color(m.color).copy(alpha = if (hidden) 0.35f else 1f)),
                        contentAlignment = Alignment.Center) { Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(m.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (hidden) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                        Text(if (hidden) "Ausgeblendet" else style.label + if (key in s.tileStyles) "" else " (Standard)", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(styleIcon(style), "Darstellung", tint = MaterialTheme.colorScheme.primary) }
                        DropdownMenu(menu, { menu = false }) {
                            TileStyle.entries.forEach { st ->
                                val sel = st == style
                                DropdownMenuItem(
                                    text = { Column { Text(st.label, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal); Text(st.hint, style = MaterialTheme.typography.bodySmall) } },
                                    leadingIcon = { Icon(styleIcon(st), null) },
                                    trailingIcon = { if (sel) Icon(Icons.Default.Check, null) },
                                    onClick = {
                                        menu = false
                                        DesignStore.update { it.copy(tileStyles = if (st == it.tileStyle) it.tileStyles - key else it.tileStyles + (key to st)) }
                                    },
                                )
                            }
                        }
                    }
                    if (s.colorTiles) IconButton(onClick = { colorDialog = true }) {
                        Icon(Icons.Default.Palette, "Kachelfarbe", tint = base ?: MaterialTheme.colorScheme.outline)
                    }
                    if (colorDialog) TileColorDialog(m, s.tileColors[key], onPick = { c ->
                        colorDialog = false
                        DesignStore.update { it.copy(tileColors = if (c == null) it.tileColors - key else it.tileColors + (key to c)) }
                    }, onDismiss = { colorDialog = false })
                    IconButton(onClick = { DesignStore.update { it.copy(hiddenTiles = if (hidden) it.hiddenTiles - key else it.hiddenTiles + key) } }) {
                        Icon(if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (hidden) "Einblenden" else "Ausblenden",
                            tint = if (hidden) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary)
                    }
                }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}


private fun styleIcon(st: TileStyle) = when (st) {
    TileStyle.ICON -> Icons.Default.Apps
    TileStyle.LIST -> Icons.Default.ViewList
    TileStyle.SMALL -> Icons.Default.GridView
    TileStyle.WIDE -> Icons.Default.ViewStream
    TileStyle.DETAIL -> Icons.Default.ViewAgenda
}

/** Farbwahl für eine Kachel: Automatisch (Symbolfarbe), Ohne Farbe oder eine der Grundfarben (als Pastell). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TileColorDialog(m: AppModule, current: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    val dark = isAppDark()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Farbe: ${m.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                @Composable
                fun Swatch(fill: Color, label: String, selected: Boolean, value: Long?) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp).clickable { onPick(value) }) {
                        Box(
                            Modifier.size(46.dp).clip(CircleShape).background(fill)
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Swatch(pastelOf(Color(m.color), dark), "Automatisch", current == null, null)
                    Swatch(MaterialTheme.colorScheme.surfaceContainerLowest, "Ohne", current == 0L, 0L)
                    TILE_PALETTE.forEach { (c, name) -> Swatch(pastelOf(Color(c), dark), name, current == c, c) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
