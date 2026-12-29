@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.reuschlerit.familyplaner.ui.modules

import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// ====================== Bausteine ======================

/** Bild eines Gerichts oder – ohne Bild – ein großes Symbol (💡 Abschnitt 3.9). */
@Composable
fun DishImage(mediaId: String?, emoji: String?, title: String, modifier: Modifier = Modifier, emojiSize: Int = 40) {
    if (mediaId != null) {
        ServerImage(mediaId, thumb = false, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Text(emoji ?: Meals.emojiFor(title), fontSize = emojiSize.sp)
        }
    }
}

@Composable
fun SpeakButton(text: String, vm: ModulesViewModel, size: Dp = 40.dp) {
    IconButton(onClick = { vm.speak(text) }, modifier = Modifier.size(size)) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, "Vorlesen", tint = MaterialTheme.colorScheme.primary)
    }
}

/** „Heute gibt es …“ – großes Bild mit Vorlese-Knopf (Startseite und Kinder-Modus). */
@Composable
fun TodayMealCard(vm: ModulesViewModel, onClick: () -> Unit, big: Boolean = false, bare: Boolean = false) {
    val meals by vm.meals.collectAsStateWithLifecycle()
    val today = LocalDate.now().toString()
    val todays = meals.filter { it.data.date == today }.sortedBy { it.data.slot.ordinal }
    // Mittag bevorzugt, sonst die nächste Mahlzeit
    val main = todays.firstOrNull { it.data.slot == MealSlot.LUNCH } ?: todays.firstOrNull { it.data.slot == MealSlot.DINNER } ?: todays.firstOrNull()
    if (main == null) {
        if (bare) Text("Für heute ist noch nichts geplant.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Heute gibt es …", style = if (bare) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                fontWeight = if (bare) FontWeight.Normal else FontWeight.SemiBold, modifier = Modifier.weight(1f))
            SpeakButton("Heute gibt es ${main.data.title}", vm)
        }
        DishImage(
            main.data.imageMediaId, main.data.emoji, main.data.title,
            Modifier.padding(top = 6.dp).fillMaxWidth().height(if (big) 220.dp else 160.dp).clip(RoundedCornerShape(12.dp)),
            emojiSize = if (big) 96 else 64,
        )
        Text(main.data.title, style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        todays.filter { it.id != main.id }.forEach { Text("${it.data.slot.label}: ${it.data.title}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (bare) Column(content = body) else FpCard(onClick = onClick, content = body)
}

// ====================== Essensplan ======================

@Composable
fun MealsScreen(nav: NavHostController, initialTab: Int = 0, vm: ModulesViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val wishes by vm.mealWishes.collectAsStateWithLifecycle()
    val openWishes = wishes.count { !it.data.fulfilled }
    var importing by remember { mutableStateOf(false) }
    SubScaffold("Essensplan", nav, fab = {
        if (tab == 1 && vm.canWrite(Module.MEALS)) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallFloatingActionButton(onClick = { importing = true }) { Icon(Icons.Default.Link, "Rezept per Link") }
            FloatingActionButton(onClick = { nav.navigate("recipe-edit/new") }) { Icon(Icons.Default.Add, "Neues Rezept") }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ScrollableTabRow(tab, edgePadding = 0.dp) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Wochenplan", maxLines = 1, softWrap = false) })
                Tab(tab == 1, { tab = 1 }, text = { Text("Rezepte", maxLines = 1, softWrap = false) })
                Tab(tab == 2, { tab = 2 }, text = { BadgedBox(badge = { if (openWishes > 0) Badge { Text("$openWishes") } }) { Text("Wünsche", maxLines = 1, softWrap = false) } })
                Tab(tab == 3, { tab = 3 }, text = { Text("Entdecken", maxLines = 1, softWrap = false) })
            }
            when (tab) {
                0 -> WeekPlan(vm, nav)
                1 -> RecipeList(vm, nav)
                2 -> WishTab(vm, nav)
                else -> DiscoverTab(vm, nav)
            }
        }
    }
    if (importing) ImportLinkDialog(onDismiss = { importing = false }) { text -> importing = false; nav.navigate("recipe-import?text=" + Uri.encode(text)) }
}

@Composable
private fun ImportLinkDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rezept per Link") },
        text = {
            Column {
                Text("Tipp: Auf einer Rezeptseite im Browser „Teilen“ → Familyplaner wählen. Oder den Link hier einfügen:", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, label = { Text("https://…") }, singleLine = true, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = text.contains("http"), onClick = { onImport(text) }) { Text("Importieren") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun WeekPlan(vm: ModulesViewModel, nav: NavHostController) {
    val meals by vm.meals.collectAsStateWithLifecycle()
    var monday by rememberSaveable { mutableStateOf(Meals.mondayOf(LocalDate.now()).toString()) }
    val start = LocalDate.parse(monday)
    var editing by remember { mutableStateOf<Triple<LocalDate, MealSlot, Item<MealData>?>?>(null) }
    var menu by remember { mutableStateOf(false) }
    val canEdit = vm.canWrite(Module.MEALS)
    val today = LocalDate.now()

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { monday = start.minusWeeks(1).toString() }) { Icon(Icons.Default.ChevronLeft, "Vorige Woche") }
                Text(
                    "${start.format(DateTimeFormatter.ofPattern("d. MMM", DE))} – ${start.plusDays(6).format(DateTimeFormatter.ofPattern("d. MMM", DE))}",
                    Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { monday = start.plusWeeks(1).toString() }) { Icon(Icons.Default.ChevronRight, "Nächste Woche") }
                if (canEdit) Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mehr") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Vorige Woche hierher kopieren") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = { menu = false; vm.copyWeek(start.minusWeeks(1), start) })
                        DropdownMenuItem(text = { Text("Diese Woche in die nächste kopieren") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = { menu = false; vm.copyWeek(start, start.plusWeeks(1)) })
                    }
                }
            }
        }
        // 0.16.4: In der laufenden Woche steht heute ganz oben, danach die restlichen Tage; vergangene Tage kommen ans Ende
        val week = (0..6).map { start.plusDays(it.toLong()) }
        val ordered = if (today in week) week.filter { !it.isBefore(today) } + week.filter { it.isBefore(today) } else week
        items(ordered, key = { it.toString() }) { day ->
            val dayMeals = meals.filter { it.data.date == day.toString() }
            val past = today in week && day.isBefore(today)
            FpCard(Modifier.alpha(if (past) 0.6f else 1f)) {
                Text(
                    day.format(DateTimeFormatter.ofPattern("EEEE, d. MMM", DE)) + when { day == today -> " · heute"; past -> " · vorbei"; else -> "" },
                    fontWeight = FontWeight.SemiBold, color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MealSlot.entries.forEach { slot ->
                        val m = dayMeals.firstOrNull { it.data.slot == slot }
                        MealSlotTile(vm, slot, m, Modifier.weight(1f), canEdit) { editing = Triple(day, slot, m) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(60.dp)) }
    }
    editing?.let { (day, slot, item) ->
        MealEditDialog(vm, day, slot, item, onDismiss = { editing = null }, onOpenRecipe = { id -> editing = null; nav.navigate("recipe/$id") })
    }
}

@Composable
private fun MealSlotTile(vm: ModulesViewModel, slot: MealSlot, item: Item<MealData>?, modifier: Modifier, canEdit: Boolean, onClick: () -> Unit) {
    val me = vm.myId
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = canEdit || item != null, onClick = onClick)) {
        Text(slot.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (item == null) {
            Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (canEdit) Icon(Icons.Default.Add, "Gericht eintragen", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            DishImage(item.data.imageMediaId, item.data.emoji, item.data.title, Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(10.dp)), emojiSize = 32)
            Text(item.data.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val up = item.data.ratings.values.count { it > 0 }
                val down = item.data.ratings.values.count { it < 0 }
                val mine = item.data.ratings[me]
                Text("👍${if (up > 0) up else ""}", Modifier.clip(RoundedCornerShape(6.dp)).background(if (mine == 1) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { vm.rateMeal(item, 1) }.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                Text("👎${if (down > 0) down else ""}", Modifier.clip(RoundedCornerShape(6.dp)).background(if (mine == -1) MaterialTheme.colorScheme.errorContainer else Color.Transparent)
                    .clickable { vm.rateMeal(item, -1) }.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                // Aus einem Rezept: Antippen öffnet das Gericht mit dem Knopf „Rezept öffnen“
                if (item.data.recipeId != null) Icon(Icons.Default.MenuBook, "Mit Rezept", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** Gericht eintragen: aus den Rezepten wählen oder frei eingeben, Bild aus Rezept, eigenem Foto oder Bildsuche. */
@Composable
fun MealEditDialog(
    vm: ModulesViewModel, day: LocalDate, slot: MealSlot, item: Item<MealData>?, prefillTitle: String? = null,
    onDismiss: () -> Unit, onOpenRecipe: (String) -> Unit,
) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(item?.data?.title ?: prefillTitle ?: "") }
    var recipeId by remember { mutableStateOf(item?.data?.recipeId) }
    var imageId by remember { mutableStateOf(item?.data?.imageMediaId) }
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val canEdit = vm.canWrite(Module.MEALS)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val jpeg = withContext(Dispatchers.IO) { loadBitmap(context, uri, 1600)?.toJpeg() }
            if (jpeg != null) vm.uploadImage(jpeg).onSuccess { imageId = it }.onFailure { error = it.message }
            busy = false
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) scope.launch { busy = true; vm.uploadImage(bmp.toJpeg()).onSuccess { imageId = it }.onFailure { error = it.message }; busy = false }
    }
    val matches = recipes.filter { title.length >= 2 && it.data.title.contains(title, ignoreCase = true) && it.id != recipeId }.take(4)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${day.format(DateTimeFormatter.ofPattern("EE d.M.", DE))} · ${slot.label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DishImage(imageId, null, title.ifBlank { "?" }, Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)), emojiSize = 56)
                if (!canEdit) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    recipeId?.takeIf { id -> recipes.any { it.id == id } }?.let { id ->
                        FilledTonalButton(onClick = { onOpenRecipe(id) }) { Icon(Icons.Default.MenuBook, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Rezept öffnen") }
                    }
                    return@Column
                }
                OutlinedTextField(title, { title = it; if (recipeId != null && recipes.firstOrNull { r -> r.id == recipeId }?.data?.title != it) recipeId = null }, label = { Text("Gericht") }, singleLine = true)
                matches.forEach { r ->
                    ListItem(
                        headlineContent = { Text(r.data.title) },
                        leadingContent = { Text(r.data.emoji ?: Meals.emojiFor(r.data.title), fontSize = 22.sp) },
                        modifier = Modifier.clickable { title = r.data.title; recipeId = r.id; imageId = r.data.imageMediaId ?: imageId },
                    )
                }
                recipeId?.let { id ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✓ mit Rezept verknüpft", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        if (recipes.any { it.id == id }) FilledTonalButton(onClick = { onOpenRecipe(id) }) {
                            Icon(Icons.Default.MenuBook, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Rezept öffnen")
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, label = { Text("Foto", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Default.Image, null) })
                    AssistChip(onClick = { camera.launch(null) }, label = { Text("Kamera", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Default.PhotoCamera, null) })
                    AssistChip(onClick = { search = true }, label = { Text("Suchen", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Default.ImageSearch, null) })
                }
                if (imageId != null) TextButton(onClick = { imageId = null }) { Text("Bild entfernen (Symbol zeigen)") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                ErrorText(error)
            }
        },
        confirmButton = {
            if (canEdit) TextButton(enabled = title.isNotBlank() && !busy, onClick = {
                vm.setMeal(item?.id, MealData(day.toString(), slot, title.trim(), recipeId, imageId, Meals.emojiFor(title), ratings = item?.data?.ratings ?: emptyMap()))
                onDismiss()
            }) { Text("Speichern") } else TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            Row {
                if (canEdit && item != null) TextButton(onClick = { vm.delete(item.id); onDismiss() }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
    if (search) ImageSearchDialog(vm, title, onDismiss = { search = false }) { mediaId, _ -> imageId = mediaId; search = false }
}

/** Bildsuche über den eigenen Server (Openverse, frei nutzbare Bilder). */
@Composable
fun ImageSearchDialog(vm: ModulesViewModel, initial: String, onDismiss: () -> Unit, onPicked: (mediaId: String, credit: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<ImageResult>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run() = scope.launch {
        busy = true; error = null
        vm.searchImages(q).onSuccess { results = it; if (it.isEmpty()) error = "Keine Bilder gefunden." }.onFailure { error = it.message }
        busy = false
    }
    LaunchedEffect(Unit) { if (q.length >= 2) run() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bild suchen") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, trailingIcon = { IconButton(onClick = { run() }) { Icon(Icons.Default.Search, "Suchen") } })
                Text("Frei nutzbare Bilder von Openverse. Tipp: englische Begriffe finden oft mehr.", style = MaterialTheme.typography.labelSmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                ErrorText(error)
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.height(320.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(results, key = { it.id }) { r ->
                        AsyncImage(
                            model = vm.previewUrl(r.id), contentDescription = r.title, contentScale = ContentScale.Crop,
                            modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp)).clickable(enabled = !busy) {
                                scope.launch {
                                    busy = true
                                    vm.importImage(r.id).onSuccess { onPicked(it.media.id, it.credit) }.onFailure { error = it.message }
                                    busy = false
                                }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

// ====================== Rezepte ======================

@Composable
private fun RecipeList(vm: ModulesViewModel, nav: NavHostController) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val list = recipes.filter { query.isBlank() || it.data.title.contains(query, true) || it.data.ingredients.any { i -> i.name.contains(query, true) } }
        .sortedWith(compareByDescending<Item<RecipeData>> { it.data.favorite }.thenBy { it.data.title.lowercase() })
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 140.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(query, { query = it }, placeholder = { Text("Rezept oder Zutat suchen") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (list.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
            EmptyHint(if (recipes.isEmpty()) "Noch keine Rezepte. Auf einer Rezeptseite „Teilen“ → Familyplaner wählen, oder unten rechts selbst anlegen." else "Nichts gefunden")
        }
        items(list, key = { it.id }) { r -> RecipeTile(r.data) { nav.navigate("recipe/${r.id}") } }
    }
}

/** Rezept als Kachel: großes Bild, Name, Dauer und Zahl der Zutaten (0.30.0). */
@Composable
private fun RecipeTile(r: RecipeData, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Box {
                DishImage(r.imageMediaId, r.emoji, r.title, Modifier.fillMaxWidth().height(100.dp), emojiSize = 44)
                if (r.favorite) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Favorite, "Lieblingsrezept", Modifier.size(18.dp), tint = Color(0xFFE53935))
                }
            }
            Text(r.title, Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(listOfNotNull(r.totalMinutes?.let { "$it Min." }, "${r.ingredients.size} Zutaten").joinToString(" · "), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
fun RecipeScreen(nav: NavHostController, id: String, vm: ModulesViewModel = hiltViewModel()) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val item = recipes.firstOrNull { it.id == id }
    var servings by remember(item?.data?.servings) { mutableIntStateOf(item?.data?.servings ?: 4) }
    var planning by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (item == null) {
        SubScaffold("Rezept", nav) { pad -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("Rezept nicht gefunden.") } }
        return
    }
    val r = item.data
    val ingredients = Meals.scale(r.ingredients, r.servings, servings)
    val warnings = vm.allergyWarnings(r.ingredients)
    val canEdit = vm.canWrite(Module.MEALS)

    SubScaffold(r.title, nav, actions = {
        if (canEdit) {
            IconButton(onClick = { vm.save(RecordTypes.RECIPE, RecipeData.serializer(), r.copy(favorite = !r.favorite), id) }) {
                Icon(if (r.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Lieblingsrezept", tint = if (r.favorite) Color(0xFFE53935) else LocalContentColor.current)
            }
            IconButton(onClick = { nav.navigate("recipe-edit/$id") }) { Icon(Icons.Default.Edit, "Bearbeiten") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                DishImage(r.imageMediaId, r.emoji, r.title, Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)), emojiSize = 96)
                r.imageCredit?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text(r.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    SpeakButton(r.title, vm)
                }
                r.totalMinutes?.let { Text("⏱ $it Minuten", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (warnings.isNotEmpty()) item {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("⚠️ Achtung Allergien", fontWeight = FontWeight.Bold)
                        warnings.forEach { (name, hits) -> Text("$name: ${hits.joinToString()}") }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { nav.navigate("cook/$id?servings=$servings") }, enabled = r.steps.isNotEmpty()) { Icon(Icons.Default.Restaurant, null); Spacer(Modifier.width(6.dp)); Text("Kochmodus") }
                    if (canEdit) OutlinedButton(onClick = { planning = true }) { Text("In den Plan") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Zutaten", Modifier.weight(1f))
                    IconButton(onClick = { if (servings > 1) servings-- }) { Icon(Icons.Default.Remove, "Weniger Portionen") }
                    Text("$servings Pers.", fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { if (servings < 30) servings++ }) { Icon(Icons.Default.Add, "Mehr Portionen") }
                }
            }
            items(ingredients.size) { i ->
                val ing = ingredients[i]
                val hit = warnings.any { (_, hits) -> ing.name in hits }
                Text("• " + Meals.format(ing), color = if (hit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, fontWeight = if (hit) FontWeight.SemiBold else null)
            }
            if (ingredients.isNotEmpty() && vm.canSee(Module.SHOPPING)) item {
                OutlinedButton(onClick = { picking = true }) {
                    Icon(Icons.Default.AddShoppingCart, null); Spacer(Modifier.width(6.dp))
                    Text(if (added > 0) "$added auf der Einkaufsliste ✓ – weitere …" else "Zutaten auf die Einkaufsliste …")
                }
            }
            if (r.steps.isNotEmpty()) item { SectionTitle("Zubereitung") }
            items(r.steps.size) { i ->
                Row {
                    Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                    Text(r.steps[i], Modifier.weight(1f))
                }
            }
            r.notes?.let { item { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            item { RecipeFamilyNotes(vm, id, r, canEdit) }
            r.sourceUrl?.let { url ->
                item {
                    TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }) { Text("Quelle: " + (Uri.parse(url).host ?: url)) }
                    Text("Nur für die private Nutzung in der Familie.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    if (picking) IngredientPickDialog(vm, ingredients, onDismiss = { picking = false }) { chosen, listId ->
        picking = false
        vm.addToShopping(chosen, listId); added += chosen.size
    }
    if (planning) PlanPicker(onDismiss = { planning = false }) { day, slot ->
        planning = false
        vm.setMeal(vm.meals.value.firstOrNull { it.data.date == day.toString() && it.data.slot == slot }?.id,
            MealData(day.toString(), slot, r.title, id, r.imageMediaId, r.emoji ?: Meals.emojiFor(r.title), servings))
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Rezept löschen?") },
        confirmButton = { TextButton(onClick = { vm.delete(id); confirmDelete = false; nav.popBackStack() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}

/** Tag und Mahlzeit für „Zum Essensplan hinzufügen“ wählen. */
/**
 * Zutaten per Häkchen auswählen, bevor sie auf die Einkaufsliste kommen (0.14.0).
 * Was schon offen auf der Liste steht, ist anfangs nicht angehakt.
 */
@Composable
fun IngredientPickDialog(vm: ModulesViewModel, ingredients: List<Ingredient>, onDismiss: () -> Unit, onAdd: (List<Ingredient>, String?) -> Unit) {
    val lists by vm.shopLists.collectAsStateWithLifecycle()
    var listId by remember { mutableStateOf<String?>(null) }
    val target = lists.firstOrNull { it.id == listId } ?: lists.firstOrNull { it.main }
    val onList = remember(target) { target?.open.orEmpty().map { it.data.name.trim().lowercase() }.toSet() }
    val list = remember(ingredients) { ingredients.filter { it.name.isNotBlank() } }
    var chosen by remember(list, target?.id) { mutableStateOf(list.indices.filter { list[it].name.trim().lowercase() !in onList }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Was soll auf die Einkaufsliste?") },
        text = {
            Column {
                if (lists.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(lists, key = { it.id }) { l -> FilterChip(l.id == target?.id, { listId = l.id }, label = { Text(l.name) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { chosen = list.indices.toSet() }) { Text("Alle") }
                    TextButton(onClick = { chosen = emptySet() }) { Text("Keine") }
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list.size) { i ->
                        val ing = list[i]
                        val already = ing.name.trim().lowercase() in onList
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable { chosen = if (i in chosen) chosen - i else chosen + i }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(i in chosen, { chosen = if (it) chosen + i else chosen - i })
                            Column(Modifier.weight(1f)) {
                                Text(Meals.format(ing))
                                if (already) Text("steht schon auf der Liste", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onAdd(chosen.sorted().map { list[it] }, target?.id) }) {
                Text(if (chosen.isEmpty()) "Hinzufügen" else "${chosen.size} hinzufügen")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun PlanPicker(onDismiss: () -> Unit, onPick: (LocalDate, MealSlot) -> Unit) {
    var day by remember { mutableStateOf(LocalDate.now()) }
    var slot by remember { mutableStateOf(MealSlot.LUNCH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zum Essensplan hinzufügen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((0..13).map { LocalDate.now().plusDays(it.toLong()) }) { d ->
                        FilterChip(selected = d == day, onClick = { day = d }, label = { Text(d.format(DateTimeFormatter.ofPattern("EE d.M.", DE))) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MealSlot.entries.forEach { s -> FilterChip(selected = s == slot, onClick = { slot = s }, label = { Text(s.label) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(day, slot) }) { Text("Hinzufügen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun RecipeEditScreen(nav: NavHostController, id: String?, vm: ModulesViewModel = hiltViewModel()) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val existing = recipes.firstOrNull { it.id == id }?.data
    if (id != null && existing == null) {
        SubScaffold("Rezept", nav) { pad -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var servings by remember { mutableStateOf((existing?.servings ?: 4).toString()) }
    var minutes by remember { mutableStateOf(existing?.totalMinutes?.toString() ?: "") }
    var ingredients by remember { mutableStateOf(existing?.ingredients?.joinToString("\n") { Meals.format(it) } ?: "") }
    var steps by remember { mutableStateOf(existing?.steps?.joinToString("\n") ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var imageId by remember { mutableStateOf(existing?.imageMediaId) }
    var credit by remember { mutableStateOf(existing?.imageCredit) }
    var search by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val jpeg = withContext(Dispatchers.IO) { loadBitmap(context, uri, 1600)?.toJpeg() }
            if (jpeg != null) vm.uploadImage(jpeg).onSuccess { imageId = it; credit = null }.onFailure { error = it.message }
            busy = false
        }
    }
    SubScaffold(if (id == null) "Neues Rezept" else "Rezept bearbeiten", nav, actions = {
        TextButton(enabled = title.isNotBlank() && !busy, onClick = {
            val data = (existing ?: RecipeData(title)).copy(
                title = title.trim(), servings = servings.toIntOrNull()?.coerceIn(1, 100) ?: 4, totalMinutes = minutes.toIntOrNull(),
                ingredients = ingredients.lines().map { Ingredients.parse(it) }.filter { it.name.isNotBlank() },
                steps = steps.lines().map { it.trim() }.filter { it.isNotEmpty() },
                notes = notes.trim().ifBlank { null }, imageMediaId = imageId, imageCredit = credit, emoji = Meals.emojiFor(title),
            )
            vm.save(RecordTypes.RECIPE, RecipeData.serializer(), data, id) { saved -> nav.popBackStack(); if (id == null) nav.navigate("recipe/$saved") }
        }) { Text("Speichern") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DishImage(imageId, null, title.ifBlank { "?" }, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)), emojiSize = 72)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, label = { Text("Eigenes Foto", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Default.Image, null) })
                AssistChip(onClick = { search = true }, label = { Text("Bild suchen", maxLines = 1, softWrap = false) }, leadingIcon = { Icon(Icons.Default.ImageSearch, null) })
                if (imageId != null) AssistChip(onClick = { imageId = null; credit = null }, label = { Text("Entfernen", maxLines = 1, softWrap = false) })
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(title, { title = it.take(120) }, label = { Text("Name des Gerichts") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(servings, { servings = it.filter(Char::isDigit).take(3) }, label = { Text("Personen") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Minuten") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            OutlinedTextField(ingredients, { ingredients = it }, label = { Text("Zutaten – eine pro Zeile, z. B. „200 g Mehl“") }, minLines = 5, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(steps, { steps = it }, label = { Text("Zubereitung – ein Schritt pro Zeile") }, minLines = 5, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text("Notizen (optional)") }, modifier = Modifier.fillMaxWidth())
            ErrorText(error)
            Spacer(Modifier.height(40.dp))
        }
    }
    if (search) ImageSearchDialog(vm, title, onDismiss = { search = false }) { mediaId, c -> imageId = mediaId; credit = c; search = false }
}

/** Rezept per „Teilen“ aus dem Browser: Server liest das Rezept, danach prüfen und speichern. */
@Composable
fun RecipeImportScreen(nav: NavHostController, text: String, vm: ModulesViewModel = hiltViewModel()) {
    var error by remember { mutableStateOf<String?>(null) }
    var warning by remember { mutableStateOf<String?>(null) }
    var savedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text) {
        if (!vm.canWrite(Module.MEALS)) { error = "Du darfst keine Rezepte anlegen."; return@LaunchedEffect }
        vm.importRecipe(text)
            .onSuccess { res ->
                warning = res.warning
                vm.save(RecordTypes.RECIPE, RecipeData.serializer(), res.recipe) { savedId = it }
            }
            .onFailure { error = it.message ?: "Import fehlgeschlagen" }
    }
    LaunchedEffect(savedId, warning) {
        val id = savedId ?: return@LaunchedEffect
        if (warning == null) { nav.popBackStack(); nav.navigate("recipe/$id") }
    }
    SubScaffold("Rezept importieren", nav) { pad ->
        Column(Modifier.padding(pad).padding(24.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            when {
                error != null -> {
                    Text("😕", fontSize = 48.sp)
                    Text(error!!, textAlign = TextAlign.Center)
                    TextButton(onClick = { nav.popBackStack() }) { Text("Zurück") }
                }
                savedId != null && warning != null -> {
                    Text(warning!!, textAlign = TextAlign.Center)
                    Button(onClick = { nav.popBackStack(); nav.navigate("recipe-edit/$savedId") }, modifier = Modifier.padding(top = 12.dp)) { Text("Rezept ergänzen") }
                }
                else -> {
                    CircularProgressIndicator()
                    Text("Rezept wird gelesen …", Modifier.padding(top = 12.dp))
                    Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ====================== Kochmodus ======================

private val minutesInStep = Regex("(\\d+)\\s*(?:-\\s*\\d+\\s*)?(Min|Minuten|min)\\b")

@Composable
fun CookModeScreen(nav: NavHostController, id: String, servings: Int, vm: ModulesViewModel = hiltViewModel()) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    val r = recipes.firstOrNull { it.id == id }?.data
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true // Bildschirm bleibt an
        onDispose { view.keepScreenOn = false }
    }
    var step by rememberSaveable { mutableIntStateOf(-1) } // -1 = Zutaten
    var timerEnd by remember { mutableStateOf<Long?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timerEnd) {
        while (timerEnd != null) {
            now = System.currentTimeMillis()
            if (now >= timerEnd!!) {
                runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100).startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 3000) }
                vm.speak("Der Timer ist abgelaufen.")
                timerEnd = null
            }
            delay(500)
        }
    }
    if (r == null) { SubScaffold("Kochmodus", nav) { pad -> Box(Modifier.padding(pad)) }; return }
    SubScaffold("Kochmodus", nav) { pad ->
        Column(Modifier.padding(pad).padding(20.dp).fillMaxSize()) {
            Text(r.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { (step + 2f) / (r.steps.size + 1) }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (step < 0) {
                    Text("Zutaten für $servings Personen", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Meals.scale(r.ingredients, r.servings, servings).forEach { Text("• " + Meals.format(it), fontSize = 22.sp, modifier = Modifier.padding(top = 6.dp)) }
                } else {
                    val text = r.steps[step]
                    Text("Schritt ${step + 1} von ${r.steps.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(text, fontSize = 28.sp, lineHeight = 36.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.speak(text) }) { Icon(Icons.AutoMirrored.Filled.VolumeUp, null); Spacer(Modifier.width(6.dp)); Text("Vorlesen") }
                        minutesInStep.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { min ->
                            OutlinedButton(onClick = { timerEnd = System.currentTimeMillis() + min * 60_000L }) { Icon(Icons.Default.Timer, null); Spacer(Modifier.width(6.dp)); Text("Timer $min Min.") }
                        }
                    }
                }
            }
            timerEnd?.let { end ->
                val left = ((end - now) / 1000).coerceAtLeast(0)
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⏱ %d:%02d".format(left / 60, left % 60), fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { timerEnd = null }) { Text("Stopp") }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { step-- }, enabled = step > -1, modifier = Modifier.weight(1f).height(64.dp)) { Text("Zurück", fontSize = 18.sp) }
                Button(onClick = { if (step < r.steps.size - 1) step++ else nav.popBackStack() }, modifier = Modifier.weight(1f).height(64.dp)) {
                    Text(if (step < r.steps.size - 1) "Weiter" else "Fertig 🎉", fontSize = 18.sp)
                }
            }
        }
    }
}

// ====================== Wünsche ======================

@Composable
private fun WishTab(vm: ModulesViewModel, nav: NavHostController) {
    val wishes by vm.mealWishes.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var planning by remember { mutableStateOf<Item<MealWishData>?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Was möchtest du gern mal essen?", fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, placeholder = { Text("z. B. Pfannkuchen") }, singleLine = true, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.wishMeal(text); text = "" }, enabled = text.isNotBlank()) { Icon(Icons.Default.Send, "Wünschen") }
            }
        }
        val sorted = wishes.sortedWith(compareBy<Item<MealWishData>> { it.data.fulfilled }.thenByDescending { it.updatedAt })
        if (sorted.isEmpty()) item { EmptyHint("Noch keine Wünsche") }
        items(sorted, key = { it.id }) { w ->
            val who = vm.member(w.data.memberId)
            ListItem(
                leadingContent = { Text(w.data.emoji ?: Meals.emojiFor(w.data.title), fontSize = 28.sp) },
                headlineContent = { Text(w.data.title, fontWeight = if (w.data.fulfilled) null else FontWeight.SemiBold) },
                supportingContent = { Text((who?.name ?: "") + if (w.data.fulfilled) " · erfüllt ✓" else "") },
                trailingContent = {
                    Row {
                        if (vm.canWrite(Module.MEALS) && !w.data.fulfilled) IconButton(onClick = { planning = w }) { Icon(Icons.Default.EventAvailable, "In den Plan") }
                        if (vm.isParent || w.data.memberId == vm.myId) IconButton(onClick = { vm.delete(w.id) }) { Icon(Icons.Default.Delete, "Löschen") }
                    }
                },
            )
        }
    }
    planning?.let { w ->
        PlanPicker(onDismiss = { planning = null }) { day, slot ->
            val recipe = w.data.recipeId?.let { id -> vm.recipes.value.firstOrNull { it.id == id } }
            vm.setMeal(vm.meals.value.firstOrNull { it.data.date == day.toString() && it.data.slot == slot }?.id,
                MealData(day.toString(), slot, w.data.title, recipe?.id, recipe?.data?.imageMediaId, w.data.emoji))
            vm.save(RecordTypes.MEAL_WISH, MealWishData.serializer(), w.data.copy(fulfilled = true), w.id)
            planning = null
        }
    }
}

/** Familien-Kochbuch (0.9.0): wer mag was, und Notizen vom letzten Kochen. */
@Composable
private fun RecipeFamilyNotes(vm: ModulesViewModel, id: String, r: RecipeData, canEdit: Boolean) {
    val members by vm.members.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf("") }
    val me = vm.myId
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Wer mag's?")
        members.filter { it.role != Role.DEVICE }.forEach { m ->
            val t = r.taste[m.id] ?: 0
            val mine = m.id == me
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(m, 28.dp)
                Text(m.name, Modifier.padding(start = 8.dp).weight(1f))
                listOf(1 to "😋", 0 to "😐", -1 to "🙅").forEach { (v, e) ->
                    val sel = t == v && (v != 0 || m.id in r.taste)
                    FilterChip(sel, enabled = mine, onClick = {
                        vm.save(RecordTypes.RECIPE, RecipeData.serializer(), r.copy(taste = if (sel) r.taste - m.id else r.taste + (m.id to v)), id)
                    }, label = { Text(e) }, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        val dislikes = r.taste.filterValues { it < 0 }.keys.mapNotNull { vm.member(it)?.name }
        if (dislikes.isNotEmpty()) Text("Mag ${dislikes.joinToString(" und ")} nicht", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        SectionTitle("Notizen vom Kochen")
        if (r.cookLog.isEmpty()) Text("Noch keine – z. B. „Mit weniger Salz gekocht“.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.cookLog.sortedByDescending { it.at }.forEach { n ->
            Row(verticalAlignment = Alignment.Top) {
                MemberAvatar(vm.member(n.by), 22.dp)
                Column(Modifier.padding(start = 8.dp).weight(1f)) {
                    Text(n.text)
                    Text(java.time.Instant.ofEpochMilli(n.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d. MMM yyyy", java.util.Locale.GERMANY)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canEdit) IconButton(onClick = { vm.save(RecordTypes.RECIPE, RecipeData.serializer(), r.copy(cookLog = r.cookLog - n), id) }) { Icon(Icons.Default.Close, "Notiz löschen") }
            }
        }
        if (canEdit) Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(note, { note = it.take(300) }, label = { Text("Neue Notiz") }, singleLine = true, modifier = Modifier.weight(1f))
            IconButton(enabled = note.isNotBlank() && me != null, onClick = {
                vm.save(RecordTypes.RECIPE, RecipeData.serializer(), r.copy(cookLog = (r.cookLog + CookNote(note.trim(), me!!, System.currentTimeMillis())).takeLast(50)), id)
                note = ""
            }) { Icon(Icons.Default.Send, "Notiz speichern") }
        }
    }
}
