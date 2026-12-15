package de.reuschlerit.familyplaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.home.ModuleCatalog

/** Ein Eintrag im Editor: Schlüssel, Name, sichtbar? */
private data class LayoutRow(val key: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val color: Long = 0, val visible: Boolean = true)

/**
 * Eltern legen fest, was ein Kind auf „Heute“ sieht: Bausteine oben, Kacheln (Auswahl und Reihenfolge)
 * und die Karten im Kinder-Modus. Gespeichert wird beim Server, das Handy des Kindes übernimmt es beim Abgleich.
 */
@Composable
fun HomeLayoutScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String) {
    val member = vm.member(memberId)
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val saved = layouts.firstOrNull { it.data.memberId == memberId }?.data
    var perms by remember { mutableStateOf<Map<Module, PermissionLevel>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(memberId) { runCatching { perms = vm.api.permissions(memberId).levels }.onFailure { error = it.message } }

    var widgets by remember { mutableStateOf<List<LayoutRow>?>(null) }
    var tiles by remember { mutableStateOf<List<LayoutRow>?>(null) }
    var kid by remember { mutableStateOf<List<LayoutRow>?>(null) }
    var infoRows by remember { mutableStateOf<List<LayoutRow>?>(null) }
    var infoscreen by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<String?>(null) }

    // Startwerte aus der gespeicherten Vorgabe (einmal, sobald die Rechte da sind)
    LaunchedEffect(perms, saved == null) {
        val p = perms ?: return@LaunchedEffect
        if (tiles != null) return@LaunchedEffect
        val hidden = saved?.hidden.orEmpty().toSet()
        val avail = ModuleCatalog.visible({ (p[it] ?: PermissionLevel.NONE) != PermissionLevel.NONE }, isParent = false)
        val order = saved?.order.orEmpty().filter { !it.startsWith(HomeLayouts.KID_PREFIX) && !it.startsWith(HomeLayouts.INFO_PREFIX) }
        val idx = order.withIndex().associate { it.value to it.index }
        tiles = avail.sortedBy { idx[it.key] ?: (10_000 + ModuleCatalog.all.indexOf(it)) }
            .map { LayoutRow(it.key, it.title, it.icon, it.color, it.key !in hidden) }
        widgets = HomeLayouts.WIDGETS.map { (k, t) -> LayoutRow(k, t, visible = k !in saved?.hiddenWidgets.orEmpty()) }
        kid = HomeLayouts.KID_CARDS.let { all ->
            val ord = HomeLayouts.kidCards(saved?.copy(hidden = emptyList()))
            ord.map { k -> LayoutRow(k, all.first { it.first == k }.second, visible = HomeLayouts.KID_PREFIX + k !in hidden) }
        }
        infoRows = HomeLayouts.INFO_CARDS.let { all ->
            HomeLayouts.infoCards(saved?.copy(hidden = emptyList())).map { k -> LayoutRow(k, all.first { it.first == k }.second, visible = HomeLayouts.INFO_PREFIX + k !in hidden) }
        }
        infoscreen = saved?.infoscreen ?: false
        locked = saved?.locked ?: true
    }

    fun save() {
        val t = tiles ?: return; val k = kid ?: return; val w = widgets ?: return; val inf = infoRows ?: return
        vm.saveHomeLayout(HomeLayoutData(
            memberId = memberId,
            order = t.map { it.key } + k.map { HomeLayouts.KID_PREFIX + it.key } + inf.map { HomeLayouts.INFO_PREFIX + it.key },
            hidden = t.filter { !it.visible }.map { it.key } + k.filter { !it.visible }.map { HomeLayouts.KID_PREFIX + it.key } +
                inf.filter { !it.visible }.map { HomeLayouts.INFO_PREFIX + it.key },
            hiddenWidgets = w.filter { !it.visible }.map { it.key },
            locked = locked,
            infoscreen = infoscreen,
        ))
        info = "Gespeichert ✓ – ${member?.name ?: "Das Kind"} sieht es beim nächsten Abgleich."
    }

    fun List<LayoutRow>.move(i: Int, d: Int): List<LayoutRow> {
        val j = i + d
        if (j !in indices) return this
        return toMutableList().also { val x = it[i]; it[i] = it[j]; it[j] = x }
    }

    SubScaffold("„Heute“ für ${member?.name ?: ""}", nav, actions = {
        TextButton(enabled = tiles != null, onClick = { save() }) { Text("Speichern") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                ErrorTextLocal(error)
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
                Text("Lege fest, was ${member?.name ?: "das Kind"} auf der Startseite „Heute“ sieht und in welcher Reihenfolge. " +
                    "Zur Auswahl stehen nur Bereiche, die unter „Rechte“ freigegeben sind.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Nur Eltern dürfen ändern", fontWeight = FontWeight.SemiBold)
                        Text(if (locked) "Der Knopf „Kacheln anpassen“ ist beim Kind ausgeblendet."
                            else "Das Kind darf die Kacheln selbst anordnen; bis dahin gilt deine Vorgabe.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(locked, { locked = it })
                }
            }
            if (tiles == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            widgets?.let { list ->
                item { SectionTitle("Oben auf der Seite") }
                itemsIndexed(list, key = { _, r -> "w" + r.key }) { i, r ->
                    LayoutRowItem(r, canMove = false, onToggle = { widgets = list.toMutableList().also { it[i] = r.copy(visible = !r.visible) } })
                }
            }
            tiles?.let { list ->
                item { SectionTitle("Kacheln (Reihenfolge mit den Pfeilen)") }
                if (list.isEmpty()) item { Text("Keine Bereiche freigegeben.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                itemsIndexed(list, key = { _, r -> "t" + r.key }) { i, r ->
                    LayoutRowItem(r, canMove = true, first = i == 0, last = i == list.lastIndex,
                        onUp = { tiles = list.move(i, -1) }, onDown = { tiles = list.move(i, 1) },
                        onToggle = { tiles = list.toMutableList().also { it[i] = r.copy(visible = !r.visible) } })
                }
            }
            kid?.let { list ->
                item {
                    SectionTitle("Kinder-Modus")
                    Text("Gilt, wenn bei ${member?.name ?: "dem Kind"} der Kinder-Modus an ist. Der SOS-Knopf bleibt immer sichtbar; " +
                        "Karten für nicht freigegebene Bereiche erscheinen trotzdem nicht.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(list, key = { _, r -> "k" + r.key }) { i, r ->
                    LayoutRowItem(r, canMove = true, first = i == 0, last = i == list.lastIndex,
                        onUp = { kid = list.move(i, -1) }, onDown = { kid = list.move(i, 1) },
                        onToggle = { kid = list.toMutableList().also { it[i] = r.copy(visible = !r.visible) } })
                }
            }
            infoRows?.let { list ->
                item {
                    SectionTitle("Infoscreen (Tablet an der Wand)")
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Als Infoscreen anzeigen", fontWeight = FontWeight.SemiBold)
                            Text("Die Geräte von ${member?.name ?: "diesem Mitglied"} zeigen statt der App eine große Übersicht für alle, " +
                                "der Bildschirm bleibt an. Gezeigt wird nur, was unter „Rechte“ freigegeben ist.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(infoscreen, { infoscreen = it })
                    }
                }
                if (infoscreen) itemsIndexed(list, key = { _, r -> "i" + r.key }) { i, r ->
                    LayoutRowItem(r, canMove = true, first = i == 0, last = i == list.lastIndex,
                        onUp = { infoRows = list.move(i, -1) }, onDown = { infoRows = list.move(i, 1) },
                        onToggle = { infoRows = list.toMutableList().also { it[i] = r.copy(visible = !r.visible) } })
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { save() }, enabled = tiles != null, modifier = Modifier.weight(1f)) { Text("Speichern") }
                    if (saved != null) OutlinedButton(onClick = {
                        vm.resetHomeLayout(memberId); tiles = null; widgets = null; kid = null; infoRows = null
                        info = "Vorgabe entfernt – ${member?.name ?: "das Kind"} sieht wieder die Standard-Ansicht."
                    }, modifier = Modifier.weight(1f)) { Text("Zurücksetzen") }
                }
            }
        }
    }
}

@Composable
private fun ErrorTextLocal(msg: String?) { if (msg != null) Text(msg, color = MaterialTheme.colorScheme.error) }

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
private fun LayoutRowItem(
    r: LayoutRow, canMove: Boolean, first: Boolean = false, last: Boolean = false,
    onUp: () -> Unit = {}, onDown: () -> Unit = {}, onToggle: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = if (r.visible) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r.icon != null) Box(Modifier.size(34.dp).clip(MaterialTheme.shapes.small).background(Color(r.color)), contentAlignment = Alignment.Center) {
                Icon(r.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(r.title, Modifier.weight(1f).padding(horizontal = 10.dp),
                color = if (r.visible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (canMove) {
                IconButton(onClick = onUp, enabled = !first) { Icon(Icons.Default.KeyboardArrowUp, "Nach oben") }
                IconButton(onClick = onDown, enabled = !last) { Icon(Icons.Default.KeyboardArrowDown, "Nach unten") }
            }
            Switch(r.visible, { onToggle() })
        }
    }
}
