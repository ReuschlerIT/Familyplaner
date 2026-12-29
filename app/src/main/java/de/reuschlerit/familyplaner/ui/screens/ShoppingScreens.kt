@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package de.reuschlerit.familyplaner.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.ShopList
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val words = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)

// ====================== Übersicht aller Listen (0.28.0) ======================

@Composable
fun ShoppingScreen(vm: FamilyViewModel, nav: NavHostController) {
    val lists by vm.shopLists.collectAsStateWithLifecycle()
    val canWrite = vm.canWrite(Module.SHOPPING)
    var creating by rememberSaveable { mutableStateOf(false) }

    SubScaffold("Einkaufslisten", nav, actions = {
        if (canWrite) IconButton(onClick = { nav.navigate("shopping-terms") }) { Icon(Icons.Default.PlaylistAdd, "Vorschläge verwalten") }
    }, fab = {
        if (canWrite) ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Neue Liste") })
    }) { pad ->
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(lists.orEmpty(), key = { it.id }) { l -> ShopListCard(vm, l, canWrite, Modifier.animateItem()) { nav.navigate("shopping/${l.id}") } }
        }
    }
    if (creating) ListNameDialog("Neue Einkaufsliste", "", "Anlegen", { creating = false }) { name ->
        creating = false
        vm.createShopList(name) { nav.navigate("shopping/$it") }
    }
}

/** Kachel wie ein Notizblatt: Vorschau der Einträge, darunter Name und letzte Änderung. */
@Composable
private fun ShopListCard(vm: FamilyViewModel, list: ShopList, canWrite: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val open = remember(list) { list.open.sortedBy { it.data.name.lowercase() } }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(20.dp)).combinedClickable(onClick = onOpen, onLongClick = { if (canWrite) menu = true }),
            shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (open.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (list.items.isEmpty()) "Noch leer" else "Alles im Wagen 🎉", color = muted, style = MaterialTheme.typography.bodyMedium)
                }
                open.take(if (open.size > 7) 6 else 7).forEach {
                    Text("☐  " + listOfNotNull(it.data.quantity?.takeIf { q -> q.isNotBlank() }, it.data.name).joinToString(" "),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                if (open.size > 7) Text("+ ${open.size - 6} weitere", color = muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(list.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull("${open.size} offen", changed(list.changedAt)).joinToString(" · "), color = muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (canWrite) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mehr zu ${list.name}") }
                ListMenu(vm, list, menu) { menu = false }
            }
        }
    }
}

private fun changed(at: Long): String? {
    if (at <= 0) return null
    val t = at.toLocalDateTime(); val today = LocalDate.now()
    return when {
        t.toLocalDate() == today -> t.format(timeFmt)
        t.toLocalDate() == today.minusDays(1) -> "gestern"
        t.year == today.year -> t.format(DateTimeFormatter.ofPattern("d. MMM", DE))
        else -> t.format(DateTimeFormatter.ofPattern("d.M.yy", DE))
    }
}

/** „Umbenennen“ und „Löschen“ mit ihren Dialogen; die Hauptliste lässt sich nur leeren. */
@Composable
private fun ListMenu(vm: FamilyViewModel, list: ShopList, open: Boolean, onDeleted: () -> Unit = {}, onClose: () -> Unit) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    DropdownMenu(open, onClose) {
        DropdownMenuItem(text = { Text("Umbenennen") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { onClose(); renaming = true })
        DropdownMenuItem(text = { Text(if (list.main) "Liste leeren" else "Liste löschen") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
            enabled = !list.main || list.items.isNotEmpty(), onClick = { onClose(); deleting = true })
    }
    if (renaming) ListNameDialog("Liste umbenennen", list.name, "Speichern", { renaming = false }) { renaming = false; vm.renameShopList(list.id, it) }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(if (list.main) "„${list.name}“ leeren?" else "„${list.name}“ löschen?") },
        text = {
            val n = list.items.size
            val what = if (n == 1) "1 Eintrag wird" else "$n Einträge werden"
            Text((if (n == 0) "Die Liste ist leer." else "$what für alle in der Familie gelöscht.") +
                (if (list.main) " Die Liste selbst bleibt, denn hier landet auch, was Vorrat und Infoscreen melden." else "") +
                " Die Vorschläge bleiben erhalten.")
        },
        confirmButton = {
            TextButton(onClick = { deleting = false; vm.deleteShopList(list); if (!list.main) onDeleted() }) {
                Text(if (list.main) "Leeren" else "Löschen", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun ListNameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun done() { if (name.isNotBlank()) onDone(name.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it.take(ShoppingListData.MAX_NAME) }, singleLine = true, label = { Text("Name der Liste") },
                placeholder = { Text("z. B. Wocheneinkauf") }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = words, keyboardActions = KeyboardActions(onDone = { done() }))
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { done() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ====================== Eine Liste ======================

@Composable
fun ShoppingListScreen(vm: FamilyViewModel, nav: NavHostController, listId: String) {
    val lists by vm.shopLists.collectAsStateWithLifecycle()
    val list = lists?.firstOrNull { it.id == listId }
    if (list == null) {
        SubScaffold("Einkaufsliste", nav) { pad -> if (lists != null) EmptyHint("Diese Liste gibt es nicht mehr.", Modifier.padding(pad)) }
        return
    }
    val items = list.items
    val stores by vm.stores.collectAsStateWithLifecycle()
    var storeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val canWrite = vm.canWrite(Module.SHOPPING)
    // Laden-Filter: dieser Laden und alles ohne Laden-Angabe
    val open = items.filter { !it.data.checked && (storeFilter == null || it.data.store.isNullOrBlank() || it.data.store.equals(storeFilter, true)) }
        .sortedBy { it.data.name.lowercase() }
    val checked = items.filter { it.data.checked }
    // Ansicht je Gerät: nach Kategorien, einfache Liste oder Bilder (kindgerecht; Kinder dort nur abhaken)
    val ctx = LocalContext.current
    val shopPrefs = remember { ctx.getSharedPreferences("shopping", Context.MODE_PRIVATE) }
    var mode by remember {
        mutableStateOf(shopPrefs.getString("mode", null) ?: if (!shopPrefs.getBoolean("grouped", true)) "list" else if (vm.isParent) "grouped" else "pictures")
    }
    var modeMenu by remember { mutableStateOf(false) }
    var listMenu by remember { mutableStateOf(false) }
    fun setMode(m: String) { mode = m; modeMenu = false; shopPrefs.edit().putString("mode", m).apply() }
    val pictures = mode == "pictures"
    // In der Bilder-Ansicht dürfen Kinder nur abhaken
    val canEdit = canWrite && (!pictures || vm.isParent)

    SubScaffold(list.name, nav, actions = {
        IconButton(onClick = { modeMenu = true }) {
            Icon(when (mode) { "pictures" -> Icons.Default.GridView; "list" -> Icons.Default.ViewList; else -> Icons.Default.Category }, "Ansicht wählen")
        }
        DropdownMenu(modeMenu, { modeMenu = false }) {
            listOf(Triple("grouped", "Nach Kategorien", Icons.Default.Category), Triple("stores", "Nach Läden", Icons.Default.Store),
                Triple("list", "Einfache Liste", Icons.Default.ViewList), Triple("pictures", "Mit Bildern (für Kinder)", Icons.Default.GridView)).forEach { (key, label, icon) ->
                DropdownMenuItem(leadingIcon = { Icon(icon, null) }, text = { Text(label) }, onClick = { setMode(key) },
                    trailingIcon = { if (mode == key) Icon(Icons.Default.Check, null) })
            }
        }
        if (canEdit) Box {
            IconButton(onClick = { listMenu = true }) { Icon(Icons.Default.MoreVert, "Mehr") }
            ListMenu(vm, list, listMenu, onDeleted = { nav.popBackStack() }) { listMenu = false }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (canEdit) ShoppingInput(vm, list, storeFilter) { nav.navigate("shopping-terms") }
            if (stores.isNotEmpty() && !pictures) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(storeFilter == null, { storeFilter = null }, label = { Text("Alle Läden") })
                stores.forEach { s -> FilterChip(storeFilter.equals(s, true), { storeFilter = s }, label = { Text("🛒 $s") }) }
            }
            if (pictures) {
                ShoppingPictureGrid(vm, open, checked, canCheck = canWrite || !vm.isParent)
                return@Column
            }
            val groups = open.groupBy { it.data.category ?: "Sonstiges" }
                .toSortedMap(compareBy { ShoppingCategories.all.indexOf(it).let { i -> if (i < 0) 99 else i } })
            val row: @Composable (Item<ShoppingItemData>, Boolean) -> Unit = { item, showStore -> ShoppingRow(vm, item, canWrite, stores, lists.orEmpty().filter { it.id != list.id }, showStore) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp)) {
                if (items.isEmpty()) item { EmptyHint("„${list.name}“ ist leer") }
                if (mode == "grouped") groups.forEach { (category, l) ->
                    item(key = "c-$category") { SectionTitle(category) }
                    items(l, key = { it.id }) { row(it, true) }
                } else if (mode == "stores") open.groupBy { it.data.store?.trim()?.ifEmpty { null } ?: "Egal wo" }
                    .toSortedMap(compareBy { if (it == "Egal wo") "~" else it.lowercase() }).forEach { (store, l) ->
                        item(key = "s-$store") { SectionTitle(if (store == "Egal wo") store else "🛒 $store") }
                        // im Laden nach Gängen (Kategorien) sortiert
                        items(l.sortedBy { ShoppingCategories.all.indexOf(it.data.category ?: "Sonstiges").let { i -> if (i < 0) 99 else i } }, key = { it.id }) { row(it, false) }
                    }
                else items(open, key = { it.id }) { row(it, true) }
                if (checked.isNotEmpty()) {
                    item(key = "c-done") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("Im Wagen", Modifier.weight(1f))
                            if (canEdit) TextButton(onClick = { vm.clearCheckedShopping(list) }) { Text("Erledigte löschen") }
                        }
                    }
                    items(checked, key = { it.id }) { row(it, true) }
                }
            }
        }
    }
}

/** Eingabefeld mit aufklappbaren Vorschlägen: oft eingegebene und eigene Artikel. */
@Composable
private fun ShoppingInput(vm: FamilyViewModel, list: ShopList, store: String?, onManage: () -> Unit) {
    val terms by vm.shopTerms.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val hits = remember(terms, text, list) { ShoppingTerms.suggest(terms, text, list.open.map { it.data.name }) }
    fun add(name: String) { vm.addShopping(name, store, list); text = "" }
    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ExposedDropdownMenuBox(expanded, { expanded = it }, Modifier.weight(1f)) {
            OutlinedTextField(
                text, { text = it.take(200); expanded = true }, placeholder = { Text("Artikel hinzufügen …", maxLines = 1) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded, Modifier.menuAnchor(MenuAnchorType.SecondaryEditable)) },
                keyboardOptions = words,
                keyboardActions = KeyboardActions(onDone = { add(text); expanded = false }),
            )
            // Beim Tippen ohne Treffer bleibt das Menü zu
            if (hits.isNotEmpty() || text.isBlank()) ExposedDropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 340.dp)) {
                if (hits.isEmpty()) Text("Noch keine Vorschläge. Was ihr mindestens zweimal eingebt, steht künftig hier.",
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                hits.forEach { t ->
                    // Bleibt nach dem Antippen offen, damit sich mehrere Artikel nacheinander wählen lassen
                    DropdownMenuItem(
                        leadingIcon = { Text(ShoppingEmoji.forItem(t.name), fontSize = 20.sp) },
                        text = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Default.Add, null) },
                        onClick = { add(t.name) },
                    )
                }
                if (text.isBlank()) {
                    HorizontalDivider()
                    DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Tune, null) }, text = { Text("Vorschläge verwalten") }, onClick = { expanded = false; onManage() })
                }
            }
        }
        IconButton(onClick = { add(text); expanded = false }, enabled = text.isNotBlank()) { Icon(Icons.Default.Add, "Hinzufügen") }
    }
}

/** Kindgerechte Einkaufsliste: große Kacheln mit Bildchen; antippen = in den Wagen gelegt (und wieder zurück). */
@Composable
private fun ShoppingPictureGrid(vm: FamilyViewModel, open: List<Item<ShoppingItemData>>, checked: List<Item<ShoppingItemData>>, canCheck: Boolean) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (open.isEmpty() && checked.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { EmptyHint("Die Einkaufsliste ist leer 🎉") }
        if (open.isEmpty() && checked.isNotEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Text("Alles im Wagen! 🎉", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
        }
        items(open.size, key = { open[it].id }) { i -> ShoppingPictureTile(vm, open[i], canCheck) }
        if (checked.isNotEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { SectionTitle("Schon im Wagen 🛒") }
        items(checked.size, key = { checked[it].id }) { i -> ShoppingPictureTile(vm, checked[i], canCheck) }
    }
}

@Composable
private fun ShoppingPictureTile(vm: FamilyViewModel, item: Item<ShoppingItemData>, canCheck: Boolean) {
    val done = item.data.checked
    Surface(
        onClick = { if (canCheck) vm.toggleShopping(item) },
        enabled = canCheck,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = if (done) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(2.dp, if (done) Color(0xFF66BB6A) else MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (done) 0.dp else 2.dp,
    ) {
        Box(Modifier.fillMaxWidth().padding(12.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ShoppingEmoji.forItem(item.data.name, item.data.category), fontSize = 56.sp, modifier = Modifier.alpha(if (done) 0.45f else 1f))
                Text(
                    item.data.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                item.data.quantity?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (done) Icon(Icons.Default.CheckCircle, "Im Wagen", tint = Color(0xFF2E7D32), modifier = Modifier.align(Alignment.TopEnd).size(30.dp))
        }
    }
}

@Composable
private fun ShoppingRow(vm: FamilyViewModel, item: Item<ShoppingItemData>, canWrite: Boolean, stores: List<String>, otherLists: List<ShopList>, showStore: Boolean) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(enabled = canWrite, onClick = { vm.toggleShopping(item) }, onLongClick = { menu = true })
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(item.data.checked, { vm.toggleShopping(item) }, enabled = canWrite)
            Text(
                listOfNotNull(item.data.quantity?.takeIf { it.isNotBlank() }, item.data.name).joinToString(" "),
                textDecoration = if (item.data.checked) TextDecoration.LineThrough else null,
                color = if (item.data.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (showStore) item.data.store?.takeIf { it.isNotBlank() }?.let {
                Text("  · $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Löschen") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { vm.delete(item.id); menu = false })
            if (otherLists.isNotEmpty()) {
                HorizontalDivider()
                Text("Verschieben nach", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                otherLists.forEach { l -> DropdownMenuItem(text = { Text(l.name) }, onClick = { vm.moveShopping(item, l); menu = false }) }
            }
            HorizontalDivider()
            Text("Laden", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            DropdownMenuItem(text = { Text("Egal wo") }, onClick = { vm.setShoppingStore(item, null); menu = false },
                trailingIcon = { if (item.data.store.isNullOrBlank()) Icon(Icons.Default.Check, null) })
            stores.forEach { s ->
                DropdownMenuItem(text = { Text(s) }, onClick = { vm.setShoppingStore(item, s); menu = false },
                    trailingIcon = { if (item.data.store.equals(s, true)) Icon(Icons.Default.Check, null) })
            }
            HorizontalDivider()
            Text("Kategorie ändern", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            ShoppingCategories.all.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { vm.setShoppingCategory(item, c); menu = false })
            }
        }
    }
}

// ====================== Vorschläge verwalten ======================

@Composable
fun ShoppingTermsScreen(vm: FamilyViewModel, nav: NavHostController) {
    val terms by vm.shopTerms.collectAsStateWithLifecycle()
    val canWrite = vm.canWrite(Module.SHOPPING)
    var text by rememberSaveable { mutableStateOf("") }
    val shown = remember(terms) { terms.filter { ShoppingTerms.suggested(it) }.sortedWith(ShoppingTerms.order) }
    val hidden = remember(terms) { terms.filter { it.hidden }.sortedBy { it.name.lowercase() } }
    fun add() { if (text.isNotBlank()) { vm.addShopTerm(text); text = "" } }
    SubScaffold("Vorschläge", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 8.dp, bottom = 32.dp)) {
            item(key = "intro") {
                Text("Diese Artikel stehen beim Hinzufügen im Aufklappmenü. Was ihr mindestens zweimal eingebt, kommt von selbst dazu, auch von gelöschten Listen.",
                    Modifier.padding(top = 4.dp, end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (canWrite) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(ShoppingTerms.MAX_NAME) }, singleLine = true, placeholder = { Text("Eigenen Artikel aufnehmen …", maxLines = 1) },
                        modifier = Modifier.weight(1f), keyboardOptions = words, keyboardActions = KeyboardActions(onDone = { add() }))
                    IconButton(onClick = { add() }, enabled = text.isNotBlank()) { Icon(Icons.Default.Add, "Aufnehmen") }
                }
            }
            if (shown.isEmpty()) item(key = "empty") { EmptyHint("Noch keine Vorschläge") }
            items(shown, key = { "s-" + ShoppingTerms.key(it.name) }) { t ->
                TermRow(t, Modifier.animateItem(), listOfNotNull("selbst hinzugefügt".takeIf { t.own }, "${t.count}× eingegeben".takeIf { t.count > 0 }).joinToString(" · ")) {
                    if (canWrite) IconButton(onClick = { vm.removeShopTerm(t.name) }) { Icon(Icons.Default.Close, "${t.name} entfernen") }
                }
            }
            if (hidden.isNotEmpty()) {
                item(key = "h") { SectionTitle("Entfernt") }
                items(hidden, key = { "h-" + ShoppingTerms.key(it.name) }) { t ->
                    TermRow(t, Modifier.animateItem().alpha(0.7f), "wird nicht vorgeschlagen") {
                        if (canWrite) IconButton(onClick = { vm.addShopTerm(t.name) }) { Icon(Icons.Default.Undo, "${t.name} wieder aufnehmen") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TermRow(t: ShoppingTermData, modifier: Modifier, note: String, action: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ShoppingEmoji.forItem(t.name), fontSize = 22.sp, modifier = Modifier.width(38.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action()
    }
}
