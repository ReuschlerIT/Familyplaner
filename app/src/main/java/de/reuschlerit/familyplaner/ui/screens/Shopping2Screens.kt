@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package de.reuschlerit.familyplaner.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.ShopList
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.modules.DishImage
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.theme.isAppDark
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Einkaufsliste 2.0 (0.29.0, zum Ausprobieren neben der bisherigen): Start, Liste und Rezepte, Artikel werden mit Bild
 * angetippt und bekommen eine Menge, dazu Angebote der gewählten Märkte. Dieselben Listen, Einträge und Vorschläge wie in ShoppingScreens.kt.
 */

private val accent: Color @Composable get() = if (isAppDark()) Color(0xFF5CC8F0) else Color(0xFF0284C7)
private val accentSoft: Color @Composable get() = accent.copy(alpha = if (isAppDark()) 0.22f else 0.12f)
private val heart = Color(0xFFE53935)
private val cardShape = RoundedCornerShape(18.dp)

/** Was das Mengenfenster gerade bearbeitet: einen neuen Artikel oder (mit [itemId]) einen Eintrag der Liste. */
private data class Editing(val name: String, val amount: String?, val itemId: String?)

/** Angebote zu den offenen Einträgen: Eintrag → passende Angebote. */
private class Deals(val byItem: Map<String, List<OfferDto>>) {
    /** Je Artikel die größte Ersparnis (nur wo der Markt selbst einen Vergleichspreis nennt). */
    val saving: Double = byItem.values.sumOf { l -> l.maxOf { it.saving } }
    val before: Double = byItem.values.mapNotNull { l -> l.maxBy { it.saving }.takeIf { it.saving > 0 }?.oldPrice }.sum()
    fun of(item: Item<ShoppingItemData>) = byItem[item.id].orEmpty()
}

private fun euro(d: Double) = String.format(Locale.GERMANY, "%.2f €", d)
private val green: Color @Composable get() = if (isAppDark()) Color(0xFF6EE7A0) else Color(0xFF15803D)
private val greenSoft: Color @Composable get() = Color(0xFF16A34A).copy(alpha = if (isAppDark()) 0.22f else 0.12f)

@Composable
fun Shopping2Screen(vm: FamilyViewModel, nav: NavHostController) {
    val lists by vm.shopLists.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val prefs = LocalContext.current.let { c -> remember { c.getSharedPreferences("shopping", Context.MODE_PRIVATE) } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var listId by rememberSaveable { mutableStateOf(prefs.getString("list2", null)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    val canWrite = vm.canWrite(Module.SHOPPING)
    val showRecipes = vm.canSee(Module.MEALS)
    // Wunschmärkte gelten für dieses Gerät
    var markets by remember { mutableStateOf(prefs.getStringSet("markets2", null).orEmpty().toSet()) }
    var choosingMarkets by rememberSaveable { mutableStateOf(false) }
    var marketOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var offersFor by remember { mutableStateOf<String?>(null) }
    val offerState by vm.offers.collectAsStateWithLifecycle()
    LaunchedEffect(markets) { vm.loadOffers(markets) }
    fun choose(id: String) { listId = id; prefs.edit().putString("list2", id).apply() }
    BackHandler(tab != 0) { tab = 0 }

    val bgActive = de.reuschlerit.familyplaner.ui.theme.LocalBackgroundActive.current
    val list = lists?.let { l -> l.firstOrNull { it.id == listId } ?: l.firstOrNull { it.main } }
    val index = remember(offerState) { OfferMatcher.Index(offerState?.offers.orEmpty()) }
    val deals = remember(index, list) { Deals(list?.open.orEmpty().associate { it.id to index.forItem(it.data.name) }.filterValues { it.isNotEmpty() }) }
    Scaffold(
        containerColor = if (bgActive) Color.Transparent else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Header(
                title = when (tab) { 0 -> me?.member?.name?.let { "Hallo $it!" } ?: "Hallo!"; 1 -> "Einkaufsliste"; else -> "Rezepte" },
                onBack = { if (tab != 0) tab = 0 else nav.popBackStack() },
                list = list.takeIf { tab != 2 }, lists = lists.orEmpty(), canWrite = canWrite, onChoose = ::choose, onCreate = { creating = true },
            ) {
                if (tab == 1 && canWrite && list != null) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mehr zur Liste") }
                        ListMenu(vm, list, menu, { nav.navigate("shopping-terms/${list.id}") }) { menu = false }
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == 1 && canWrite && list != null) FloatingActionButton(
                onClick = { picking = true }, shape = CircleShape, containerColor = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) { Icon(Icons.Default.Add, "Artikel hinzufügen") }
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
                    TabItem("Start", Icons.Default.Home, tab == 0) { tab = 0 }
                    TabItem("Liste", Icons.Default.ShoppingCart, tab == 1, list?.open?.size ?: 0) { tab = 1 }
                    if (showRecipes) TabItem("Rezepte", Icons.Default.Restaurant, tab == 2) { tab = 2 }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (list != null) when (tab) {
                0 -> StartTab(vm, list, deals, markets, offerState, canWrite, showRecipes, nav, { tab = it }, { picking = true }, { choosingMarkets = true }, { marketOpen = it }, { offersFor = it }) { editing = it }
                1 -> ListTab(vm, list, deals, canWrite, { offersFor = it }) { editing = it }
                else -> RecipesTab(nav)
            }
        }
    }

    if (choosingMarkets) MarketsSheet(markets, { choosingMarkets = false }) { m -> markets = m; prefs.edit().putStringSet("markets2", m).apply() }
    marketOpen?.let { key -> Markets.find(key)?.let { m ->
        MarketSheet(m, offerState?.offers.orEmpty().filter { it.market == key }, { marketOpen = null }) { o ->
            if (list != null && canWrite) vm.saveShopItem(list, null, OfferMatcher.product(o.name)?.name ?: o.name.take(ShoppingTerms.MAX_NAME), null)
        }
    } }
    offersFor?.let { id -> list?.items?.firstOrNull { it.id == id }?.let { item ->
        OffersSheet(item, deals.of(item), { offersFor = null }, if (canWrite) ({ offersFor = null; editing = editingOf(item) }) else null)
    } }
    if (creating) ListNameDialog("Neue Einkaufsliste", "", "Anlegen", { creating = false }) { name -> creating = false; vm.createShopList(name) { choose(it) } }
    if (picking && list != null && canWrite) PickerSheet(vm, list, { picking = false }) { editing = it }
    editing?.let { e ->
        if (list != null && canWrite) AmountSheet(e, { editing = null }, onDelete = e.itemId?.let { id -> { editing = null; vm.delete(id) } }) { name, quantity ->
            editing = null
            val item = e.itemId?.let { id -> list.items.firstOrNull { it.id == id } }
            // Hat inzwischen jemand anderes den Eintrag gelöscht, entsteht er nicht neu
            if (e.itemId == null || item != null) vm.saveShopItem(list, item, name, quantity)
        }
    }
}

@Composable
private fun RowScope.TabItem(label: String, icon: ImageVector, selected: Boolean, badge: Int = 0, onClick: () -> Unit) = NavigationBarItem(
    selected = selected, onClick = onClick, label = { Text(label, maxLines = 1) },
    icon = { if (badge > 0) BadgedBox(badge = { Badge { Text("$badge") } }) { Icon(icon, null) } else Icon(icon, null) },
    colors = NavigationBarItemDefaults.colors(selectedIconColor = accent, selectedTextColor = accent, indicatorColor = accentSoft),
)

/** Himmelblauer Kopf mit Titel und der gerade gewählten Liste. */
@Composable
private fun Header(
    title: String, onBack: () -> Unit, list: ShopList?, lists: List<ShopList>, canWrite: Boolean, onChoose: (String) -> Unit, onCreate: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val dark = isAppDark()
    val onHead = if (dark) Color.White else Color(0xFF0F172A)
    CompositionLocalProvider(LocalContentColor provides onHead) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if (dark) listOf(Color(0xFF0B3B52), Color(0xFF10293A)) else listOf(Color(0xFF8AD4F2), Color(0xFFC4EAF8)))).padding(bottom = 12.dp)) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
            if (list != null) Box(Modifier.padding(horizontal = 16.dp)) {
                var open by remember { mutableStateOf(false) }
                Surface(onClick = { open = true }, shape = CircleShape, color = Color.White.copy(alpha = if (dark) 0.14f else 0.65f), contentColor = onHead) {
                    Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(list.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Default.ArrowDropDown, "Liste wechseln")
                    }
                }
                DropdownMenu(open, { open = false }) {
                    lists.forEach { l ->
                        DropdownMenuItem(text = { Text(l.name) }, onClick = { open = false; onChoose(l.id) },
                            leadingIcon = { if (l.id == list.id) Icon(Icons.Default.Check, null) else Spacer(Modifier.size(24.dp)) },
                            trailingIcon = { Text("${l.open.size}", color = MaterialTheme.colorScheme.onSurfaceVariant) })
                    }
                    if (canWrite) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Neue Liste") }, leadingIcon = { Icon(Icons.Default.Add, null) }, onClick = { open = false; onCreate() })
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 50.dp), enabled = enabled, shape = RoundedCornerShape(12.dp),
    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface),
) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(text, fontWeight = FontWeight.SemiBold) }

// ====================== Start ======================

@Composable
private fun StartTab(
    vm: FamilyViewModel, list: ShopList, deals: Deals, markets: Set<String>, offers: FamilyViewModel.OfferState?, canWrite: Boolean, showRecipes: Boolean, nav: NavHostController,
    onTab: (Int) -> Unit, onAdd: () -> Unit, onMarkets: () -> Unit, onMarket: (String) -> Unit, onOffers: (String) -> Unit, onEdit: (Editing) -> Unit,
) {
    val open = remember(list) { sorted(list.open) }
    val done = list.items.size - open.size
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "facts") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Fact("Noch zu kaufen", "${open.size} Artikel", accentSoft, Modifier.weight(1f)) { onTab(1) }
                Fact("Schon im Wagen", "$done Artikel", Color(0xFF16A34A).copy(alpha = 0.13f), Modifier.weight(1f)) { onTab(1) }
            }
        }
        item(key = "offers") { OffersCard(deals, markets, offers, onMarkets, onMarket) }
        item(key = "title") { Heading(Icons.Default.Checklist, "Deine Einkaufsliste") }
        item(key = "list") {
            Card2 {
                if (open.isEmpty()) Text(if (done > 0) "Alles im Wagen 🎉" else "Die Liste ist noch leer.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                open.take(5).forEachIndexed { i, item -> if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant); ItemRow(vm, item, deals.of(item), canWrite, check = false, onOffers, onEdit) }
                if (list.items.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable { onTab(1) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Alle anzeigen (${list.items.size})", Modifier.weight(1f), color = accent, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = accent)
                    }
                }
            }
        }
        if (canWrite) item(key = "add") { DarkButton("Artikel hinzufügen", Icons.Default.Add, Modifier.fillMaxWidth(), onClick = onAdd) }
        if (showRecipes) item(key = "recipes") { NewRecipes(nav) { onTab(2) } }
    }
}

@Composable
private fun Fact(label: String, value: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = cardShape, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.background(color).padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Heading(icon: ImageVector, text: String, action: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        action()
    }
}

@Composable
private fun Card2(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = cardShape, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { Column(content = content) }

@Composable
private fun NewRecipes(nav: NavHostController, vm: ModulesViewModel = hiltViewModel(), onAll: () -> Unit) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    if (recipes.isEmpty()) return
    val newest = remember(recipes) { recipes.sortedByDescending { it.updatedAt }.take(8) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading(Icons.Default.Restaurant, "Eure Rezepte") { TextButton(onClick = onAll) { Text("Alle anzeigen") } }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(newest, key = { it.id }) { r -> RecipeCard(r, Modifier.width(160.dp)) { nav.navigate("recipe/${r.id}") } }
        }
    }
}

// ====================== Rezepte ======================

@Composable
private fun RecipesTab(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val sorted = remember(recipes) { recipes.sortedWith(compareByDescending<Item<RecipeData>> { it.data.favorite }.thenBy { it.data.title.lowercase() }) }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(if (recipes.isEmpty()) "Noch keine Rezepte. Unter „Essensplan“ könnt ihr welche anlegen." else "Rezept öffnen und die Zutaten auf die Einkaufsliste setzen.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(sorted, key = { it.id }) { r -> RecipeCard(r, Modifier) { nav.navigate("recipe/${r.id}") } }
    }
}

@Composable
private fun RecipeCard(r: Item<RecipeData>, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = cardShape, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            DishImage(r.data.imageMediaId, r.data.emoji, r.data.title, Modifier.fillMaxWidth().height(100.dp), emojiSize = 44)
            Text(r.data.title, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(listOfNotNull(r.data.totalMinutes?.let { "$it Min." }, "${r.data.ingredients.size} Zutaten").joinToString(" · "), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ====================== Liste ======================

private fun categoryOf(i: Item<ShoppingItemData>) = i.data.category?.takeIf { it in ShoppingCategories.all } ?: ShoppingCatalog.category(i.data.name) ?: "Sonstiges"

private fun sorted(items: List<Item<ShoppingItemData>>) = items.sortedWith(compareBy({ ShoppingCategories.all.indexOf(categoryOf(it)) }, { ShoppingTerms.key(it.data.name) }))

@Composable
private fun ListTab(vm: FamilyViewModel, list: ShopList, deals: Deals, canWrite: Boolean, onOffers: (String) -> Unit, onEdit: (Editing) -> Unit) {
    val groups = remember(list) { sorted(list.open).groupBy { categoryOf(it) } }
    val checked = list.items.filter { it.data.checked }
    val open = list.items.size - checked.size
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp)) {
        item(key = "count") { Text("$open Artikel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        if (list.items.isEmpty()) item(key = "empty") { EmptyHint("„${list.name}“ ist leer") }
        if (canWrite && open == 0 && checked.isNotEmpty()) item(key = "clear") {
            DarkButton("Alles eingekauft: Liste leeren", Icons.Default.RemoveShoppingCart, Modifier.fillMaxWidth().padding(top = 12.dp)) { vm.clearShopList(list) }
        }
        groups.forEach { (category, l) ->
            item(key = "h-$category") { GroupTitle("${ShoppingEmoji.forItem("", category)}  ${category.uppercase(DE)}", l.size) }
            item(key = "g-$category") { Group(vm, l, deals, canWrite, onOffers, onEdit) }
        }
        if (checked.isNotEmpty()) {
            item(key = "h-done") {
                GroupTitle("🛒  IM WAGEN", checked.size) { if (canWrite && open > 0) TextButton(onClick = { vm.clearCheckedShopping(list) }) { Text("Erledigte löschen") } }
            }
            item(key = "g-done") { Group(vm, checked, deals, canWrite, onOffers, onEdit) }
        }
    }
}

@Composable
private fun GroupTitle(text: String, count: Int, action: @Composable () -> Unit = {}) {
    Row(Modifier.padding(top = 14.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = muted, letterSpacing = 1.sp)
        action()
        Text("$count", style = MaterialTheme.typography.labelMedium, color = muted)
    }
}

@Composable
private fun Group(vm: FamilyViewModel, items: List<Item<ShoppingItemData>>, deals: Deals, canWrite: Boolean, onOffers: (String) -> Unit, onEdit: (Editing) -> Unit) = Card2 {
    items.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        key(item.id) { ItemRow(vm, item, deals.of(item), canWrite, check = true, onOffers, onEdit) }
    }
}

/** Zeile mit Bild, Name und Menge; [check] = mit Kreis zum Abhaken (Kinder ohne Schreibrecht dürfen abhaken, aber nicht ändern). */
@Composable
private fun ItemRow(vm: FamilyViewModel, item: Item<ShoppingItemData>, offers: List<OfferDto>, canWrite: Boolean, check: Boolean, onOffers: (String) -> Unit, onEdit: (Editing) -> Unit) {
    val done = item.data.checked
    val canCheck = check && (canWrite || !vm.isParent)
    val (name, quantity) = remember(item.data) { ShoppingAmount.split(item.data.name, item.data.quantity) }
    Row(Modifier.fillMaxWidth().clickable(enabled = canCheck) { vm.toggleShopping(item) }.heightIn(min = 64.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (check) {
            Icon(if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, if (done) "Im Wagen" else "Noch offen", Modifier.size(26.dp), tint = if (done) accent else MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(12.dp))
        }
        ItemPicture(item.data.name, item.data.category, 44, Modifier.alpha(if (done) 0.45f else 1f))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = if (done) TextDecoration.LineThrough else null,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            listOfNotNull(ShoppingAmount.show(quantity), item.data.store?.takeIf { it.isNotBlank() }).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (offers.isNotEmpty()) Row(Modifier.padding(top = 4.dp).clip(CircleShape).clickable { onOffers(item.id) }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(if (offers.size == 1) "1 Angebot ab ${euro(offers[0].price)}" else "${offers.size} Angebote ab ${euro(offers.minOf { it.price })}", accent, accentSoft)
                offers.maxOf { it.saving }.takeIf { it > 0 }?.let { Pill("▼ ${euro(it)}", green, greenSoft) }
            }
        }
        if (canWrite) IconButton(onClick = { onEdit(Editing(name, quantity, item.id)) }) { Icon(Icons.Default.Edit, "$name ändern", Modifier.size(20.dp), tint = accent) }
    }
}

@Composable
private fun Pill(text: String, color: Color, back: Color) =
    Text(text, Modifier.background(back, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 12.sp, lineHeight = 16.sp, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1)

private fun editingOf(item: Item<ShoppingItemData>) = ShoppingAmount.split(item.data.name, item.data.quantity).let { (n, q) -> Editing(n, q, item.id) }

// ====================== Angebote ======================

@Composable
private fun OffersCard(deals: Deals, markets: Set<String>, state: FamilyViewModel.OfferState?, onMarkets: () -> Unit, onMarket: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading(Icons.Default.LocalOffer, "Angebote für deine Liste") { if (markets.isNotEmpty()) TextButton(onClick = onMarkets) { Text("Märkte") } }
        if (markets.isEmpty()) Card2 {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Wähle deine Lieblingsmärkte. Dann siehst du hier, was von deiner Liste im Angebot ist.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                DarkButton("Märkte wählen", Icons.Default.Storefront, Modifier.fillMaxWidth(), onClick = onMarkets)
            }
        } else {
            val readable = markets.any { Markets.find(it)?.readable == true }
            if (readable) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (deals.saving > 0) Column(Modifier.weight(1f).background(greenSoft, cardShape).padding(14.dp)) {
                    Text("Mögliche Ersparnis", style = MaterialTheme.typography.bodySmall, color = green)
                    Text(euro(deals.saving), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = green)
                    if (deals.before > 0) Text("▼ ${(deals.saving / deals.before * 100).toInt()} % zum Vergleichspreis", style = MaterialTheme.typography.bodySmall, color = green)
                }
                Column(Modifier.weight(1f).background(accentSoft, cardShape).padding(14.dp)) {
                    Text("Im Angebot", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (state == null) "Lädt …" else "${deals.byItem.size} Artikel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("von deiner Liste", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state?.error?.let { Text("Angebote gerade nicht abrufbar: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Markets.all.filter { it.key in markets }.forEach { m ->
                    val hits = deals.byItem.values.count { l -> l.any { it.market == m.key } }
                    val note = when { !m.readable -> "Prospekt"; state == null -> "…"; m.key in state.failed && hits == 0 -> "nicht lesbar"; else -> "$hits Artikel" }
                    Column(Modifier.clip(cardShape).clickable { onMarket(m.key) }.padding(4.dp).widthIn(min = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        MarketBadge(m, 60)
                        Text(m.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Eigenes schlichtes Zeichen je Markt (keine fremden Logos). */
@Composable
private fun MarketBadge(m: Market, size: Int) = Box(
    Modifier.size(size.dp).background(Color(m.color), CircleShape).border(2.dp, accent.copy(alpha = 0.5f), CircleShape).semantics { contentDescription = m.name }, contentAlignment = Alignment.Center,
) { Text(m.short, color = Color.White, fontWeight = FontWeight.Black, fontSize = (size * 0.24f).sp, lineHeight = (size * 0.26f).sp, textAlign = TextAlign.Center, maxLines = 1) }

@Composable
private fun MarketsSheet(selected: Set<String>, onDismiss: () -> Unit, onChange: (Set<String>) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text("Lieblingsmärkte", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Bei Märkten ohne Angebotsdaten öffnet die App deren Prospekt.", Modifier.padding(top = 4.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Markets.all.forEach { m ->
                val on = m.key in selected
                Row(Modifier.fillMaxWidth().clip(cardShape).clickable { onChange(if (on) selected - m.key else selected + m.key) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MarketBadge(m, 44)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(m.name, fontWeight = FontWeight.SemiBold)
                        Text(if (m.readable) "Angebote direkt in der App" else "Nur Link zum Prospekt", style = MaterialTheme.typography.bodySmall, color = if (m.readable) green else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (on) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (on) "${m.name} ist Favorit" else "${m.name} als Favorit", tint = if (on) heart else MaterialTheme.colorScheme.outline)
                }
            }
            DarkButton("Fertig", Icons.Default.Check, Modifier.fillMaxWidth().padding(top = 12.dp), onClick = onDismiss)
        }
    }
}

/** Alle Angebote eines Marktes; ohne lesbare Angebote der Link zu seiner Seite. */
@Composable
private fun MarketSheet(m: Market, offers: List<OfferDto>, onDismiss: () -> Unit, onAdd: (OfferDto) -> Unit) {
    val uri = LocalUriHandler.current
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(offers, query) { offers.filter { query.isBlank() || query.trim().lowercase() in "${it.brand.orEmpty()} ${it.name}".lowercase() }.sortedBy { it.name.lowercase() } }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().then(if (offers.isEmpty()) Modifier else Modifier.fillMaxHeight(0.9f)), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MarketBadge(m, 48)
                    Text(m.name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                if (offers.isEmpty()) Text(if (m.readable) "Gerade sind keine Angebote lesbar." else "${m.name} gibt seine Angebote nicht für andere Apps frei. Du kannst sie auf der Seite des Marktes ansehen.", Modifier.padding(vertical = 12.dp))
                DarkButton("Prospekt im Browser öffnen", Icons.Default.OpenInNew, Modifier.fillMaxWidth().padding(vertical = 10.dp)) { runCatching { uri.openUri(m.url) } }
                if (offers.isNotEmpty()) OutlinedTextField(query, { query = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("In ${offers.size} Angeboten suchen") }, leadingIcon = { Icon(Icons.Default.Search, null) })
            }
            items(shown) { o -> OfferRow(o, showMarket = false) { IconButton(onClick = { onAdd(o) }) { Icon(Icons.Default.AddShoppingCart, "${o.name} auf die Liste", tint = accent) } } }
            if (offers.isNotEmpty()) item { OfferNote() }
        }
    }
}

/** Angebote zu einem Eintrag der Liste. */
@Composable
private fun OffersSheet(item: Item<ShoppingItemData>, offers: List<OfferDto>, onDismiss: () -> Unit, onEdit: (() -> Unit)?) {
    val (name, quantity) = ShoppingAmount.split(item.data.name, item.data.quantity)
    val best = offers.maxByOrNull { it.saving }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ItemPicture(item.data.name, item.data.category, 56)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        ShoppingAmount.show(quantity)?.let { Text("Auf deiner Liste: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Menge ändern", tint = accent) }
                }
                if (best != null && best.saving > 0) Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(greenSoft, cardShape).padding(14.dp)) {
                    Text("Mögliche Ersparnis bei ${Markets.find(best.market)?.name}", style = MaterialTheme.typography.bodySmall, color = green)
                    Text("${euro(best.saving)}  ▼ ${(best.saving / best.oldPrice!! * 100).toInt()} %", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = green)
                }
                Text("Angebote (${offers.size})", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(offers) { OfferRow(it, showMarket = true) }
            item { OfferNote() }
        }
    }
}

@Composable
private fun OfferNote() = Text("Preise laut Webseite des Marktes, ohne Gewähr. Angebote können je Region und Filiale abweichen.", Modifier.padding(top = 14.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun OfferRow(o: OfferDto, showMarket: Boolean, action: @Composable () -> Unit = {}) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showMarket) Markets.find(o.market)?.let { MarketBadge(it, 42); Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) {
                Text(listOfNotNull(o.brand, o.name).joinToString(" "), fontWeight = FontWeight.SemiBold)
                o.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    period(o)?.let { Pill(it, accent, accentSoft) }
                    o.condition?.let { Pill(it, MaterialTheme.colorScheme.onTertiaryContainer, MaterialTheme.colorScheme.tertiaryContainer) }
                }
            }
            Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                Text(euro(o.price), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (o.saving > 0) {
                    Text(listOfNotNull(o.oldLabel, euro(o.oldPrice!!)).joinToString(" "), style = MaterialTheme.typography.bodySmall, color = muted, textDecoration = TextDecoration.LineThrough)
                    Text("▼ ${(o.saving / o.oldPrice!! * 100).toInt()} %", style = MaterialTheme.typography.bodySmall, color = green, fontWeight = FontWeight.Bold)
                }
                o.unitPrice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            }
            action()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private val shortDay = DateTimeFormatter.ofPattern("EEE d.M.", Locale.GERMAN)

private fun period(o: OfferDto): String? {
    fun day(s: String?) = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val from = day(o.from)
    return if (from != null && from.isAfter(LocalDate.now())) "ab ${from.format(shortDay)}" else day(o.until)?.let { "bis ${it.format(shortDay)}" }
}

// ====================== Auswahl mit Bildern ======================

@Composable
private fun PickerSheet(vm: FamilyViewModel, list: ShopList, onDismiss: () -> Unit, onEdit: (Editing) -> Unit) {
    val allTerms by vm.shopTerms.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    // null = alles, FAV = Herzen, sonst Abteilung
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    // Reihenfolge bleibt stehen, solange das Fenster offen ist: sonst springen die Kacheln beim Hinzufügen und Herzen
    val latest = remember(allTerms, list.id) { ShoppingCatalog.picks(allTerms.filter { it.listId == list.id }) }
    val order = remember(list.id) { latest.withIndex().associate { ShoppingCatalog.key(it.value.name) to it.index } }
    val picks = remember(latest) { latest.sortedBy { order[ShoppingCatalog.key(it.name)] ?: -1 } }
    val onList = remember(list) { list.open.associateBy { ShoppingCatalog.key(it.data.name) } }
    val shown = remember(picks, query, filter) {
        if (query.isNotBlank()) ShoppingCatalog.search(picks, query)
        else picks.filter { filter == null || (filter == FAV && it.favorite) || it.category == filter }
    }
    val exact = query.isBlank() || shown.any { ShoppingCatalog.key(it.name) == ShoppingCatalog.key(query) }
    fun open(name: String, amount: String?) {
        val item = onList[ShoppingCatalog.key(name)]
        if (item == null) onEdit(Editing(name, amount, null))
        else ShoppingAmount.split(item.data.name, item.data.quantity).let { (n, q) -> onEdit(Editing(n, q, item.id)) }
    }
    fun openQuery() { if (query.isNotBlank()) ShoppingAmount.split(query).let { (n, q) -> open(n.take(ShoppingTerms.MAX_NAME), q ?: ShoppingCatalog.find(n)?.amount) } }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Column {
                Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Zu „${list.name}“ hinzufügen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Schließen") }
                }
                OutlinedTextField(query, { query = it.take(ShoppingTerms.MAX_NAME) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, shape = RoundedCornerShape(14.dp),
                    placeholder = { Text("Suchen oder neu eingeben") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Suche leeren") } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { openQuery() }))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fun pick(f: String?) { filter = f; query = "" }
                    FilterChip(filter == null, { pick(null) }, label = { Text("Alles") }, leadingIcon = { Icon(Icons.Default.GridView, null, Modifier.size(18.dp)) })
                    FilterChip(filter == FAV, { pick(FAV) }, label = { Icon(if (filter == FAV) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favoriten", Modifier.size(20.dp), tint = heart) })
                    ShoppingCategories.all.forEach { c -> FilterChip(filter == c, { pick(c) }, label = { Text("${ShoppingEmoji.forItem("", c)} $c") }) }
                }
                LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!exact) item(key = "+new", span = { GridItemSpan(maxLineSpan) }) {
                        DarkButton("„${query.trim()}“ hinzufügen", Icons.Default.Add, Modifier.fillMaxWidth()) { openQuery() }
                    }
                    if (shown.isEmpty() && filter == FAV && query.isBlank()) item(key = "+nofav", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyHint("Noch keine Favoriten. Tippe bei einem Artikel auf das Herz.")
                    }
                    items(shown, key = { ShoppingCatalog.key(it.name) }) { p ->
                        PickTile(p, onList[ShoppingCatalog.key(p.name)], { vm.setShopFavorite(list.id, p.name, !p.favorite) }) { open(p.name, p.amount) }
                    }
                }
            }
            DarkButton("Fertig", Icons.Default.Check, Modifier.align(Alignment.BottomEnd).padding(16.dp), onClick = onDismiss)
        }
    }
}

private const val FAV = "+fav"

/** Welche Artikel ein Foto haben (assets/shop, Dateiname = [ShoppingCatalog.key] ohne Leerzeichen). */
private object ShopPhotos {
    @Volatile private var names: Set<String>? = null
    fun of(ctx: Context, name: String): String? {
        val all = names ?: runCatching { ctx.assets.list("shop").orEmpty().toSet() }.getOrDefault(emptySet()).also { names = it }
        val file = ShoppingCatalog.find(name)?.let { ShoppingCatalog.key(it.name).replace(' ', '_') + ".webp" } ?: return null
        return if (file in all) "file:///android_asset/shop/$file" else null
    }
}

/** Foto des Artikels, sonst ein gezeichnetes Bild. Fotos stehen auf weißem Grund und bekommen deshalb eine weiße Karte. */
@Composable
private fun ItemPicture(name: String, category: String?, size: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val photo = remember(name) { ShopPhotos.of(ctx, name) }
    if (photo != null) coil.compose.AsyncImage(photo, null, modifier.size(size.dp).clip(RoundedCornerShape((size / 6).dp)).background(Color.White).padding((size / 24).dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    else Box(modifier.size(size.dp), contentAlignment = Alignment.Center) { Text(ShoppingCatalog.emoji(name, category), fontSize = (size * 0.62f).sp, lineHeight = (size * 0.8f).sp) }
}

@Composable
private fun PickTile(p: ShoppingCatalog.Pick, item: Item<ShoppingItemData>?, onHeart: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.clip(cardShape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surface, cardShape)
            .border(if (item != null) 2.dp else 1.dp, if (item != null) accent else MaterialTheme.colorScheme.outlineVariant, cardShape)) {
            ItemPicture(p.name, p.category, 84, Modifier.align(Alignment.Center))
            IconButton(onHeart, Modifier.align(Alignment.TopEnd).size(40.dp)) {
                Icon(if (p.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (p.favorite) "${p.name}: kein Favorit mehr" else "${p.name} als Favorit",
                    Modifier.size(20.dp), tint = if (p.favorite) heart else MaterialTheme.colorScheme.outline)
            }
            if (item == null) Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp).background(accent, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, null, Modifier.size(20.dp), tint = if (isAppDark()) Color(0xFF06283A) else Color.White)
            } else Row(Modifier.align(Alignment.BottomEnd).padding(6.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)).border(1.dp, accent, RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ShoppingCart, "Auf der Liste", Modifier.size(14.dp), tint = accent)
                ShoppingAmount.split(item.data.name, item.data.quantity).second?.let { q ->
                    Text(" $q", fontSize = 12.sp, lineHeight = 14.sp, color = accent, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(p.name, Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ====================== Menge ======================

@Composable
private fun AmountSheet(e: Editing, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onDone: (String, String?) -> Unit) {
    val start = remember(e) { ShoppingAmount.parse(e.amount) }
    // Angaben wie „etwas“ oder „1/2 Bund“ bleiben, bis jemand hier eine Menge wählt
    var touched by remember(e) { mutableStateOf(false) }
    var unit by remember(e) { mutableStateOf(start?.unit ?: ShoppingAmount.PIECE) }
    var number by remember(e) { mutableStateOf((start ?: ShoppingAmount(1.0)).numberText) }
    var name by remember(e) { mutableStateOf(e.name) }
    var more by remember(e) { mutableStateOf(false) }
    val value = ShoppingAmount.number(number)
    fun set(a: ShoppingAmount) { number = a.numberText; unit = a.unit; touched = true }
    fun step(up: Boolean) = set(value?.let { ShoppingAmount(it, unit).step(up) } ?: ShoppingAmount.default(unit))
    fun done() {
        val n = value ?: return
        if (name.isBlank()) return
        // Unverändert gelassene Einträge ohne (lesbare) Menge bekommen keine
        onDone(name.trim(), if (e.itemId != null && start == null && !touched) e.amount else ShoppingAmount(n, unit).stored())
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ItemPicture(name, null, 96)
            if (e.itemId == null) Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            else OutlinedTextField(name, { name = it.take(ShoppingTerms.MAX_NAME) }, Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true, label = { Text("Artikel") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done))
            if (e.itemId != null && start == null && !touched) Text(if (e.amount == null) "Bisher ohne Menge" else "Bisher: ${e.amount}", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedIconButton({ step(false) }, Modifier.size(52.dp)) { Icon(Icons.Default.Remove, "Weniger") }
                BasicTextField(number, { t -> number = t.filter { it.isDigit() || it == ',' || it == '.' }.take(7); touched = true }, Modifier.width(140.dp), singleLine = true,
                    textStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { done() }))
                OutlinedIconButton({ step(true) }, Modifier.size(52.dp)) { Icon(Icons.Default.Add, "Mehr") }
            }
            val chip: @Composable (String) -> Unit = { u -> FilterChip(unit == u, { if (unit != u) set(ShoppingAmount.default(u)) else touched = true }, label = { Text(u) }, shape = CircleShape) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                ShoppingAmount.mainUnits.forEach { chip(it) }
                if (more) (ShoppingAmount.moreUnits + unit).distinct().filter { it !in ShoppingAmount.mainUnits }.forEach { chip(it) }
                else {
                    if (unit !in ShoppingAmount.mainUnits) chip(unit)
                    FilterChip(false, { more = true }, label = { Text("Andere Einheit") }, shape = CircleShape)
                }
            }
            DarkButton(if (e.itemId == null) "Hinzufügen" else "Speichern", if (e.itemId == null) Icons.Default.AddShoppingCart else Icons.Default.Check,
                Modifier.fillMaxWidth().padding(top = 16.dp), enabled = value != null && name.isNotBlank()) { done() }
            if (onDelete != null) TextButton(onClick = onDelete, modifier = Modifier.padding(top = 4.dp)) { Text("Von der Liste nehmen", color = MaterialTheme.colorScheme.error) }
        }
    }
}
