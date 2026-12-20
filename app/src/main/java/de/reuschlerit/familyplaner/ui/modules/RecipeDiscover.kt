package de.reuschlerit.familyplaner.ui.modules

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.delay

/** Schnellfilter: werden als Suchbegriff an die Rezeptseiten geschickt. */
private val QUICK_FILTERS = listOf(
    "⚡" to "Schnell", "🧒" to "Kinder", "🥦" to "Vegetarisch", "🍝" to "Nudeln", "🍲" to "Suppe", "🧀" to "Auflauf",
    "🍗" to "Hähnchen", "🐟" to "Fisch", "🥗" to "Salat", "🥞" to "Frühstück", "🍰" to "Kuchen", "🎄" to "Weihnachten",
)

private val SOURCE_COLORS = mapOf("gaumenfreundin" to Color(0xFFD9467A), "familienkost" to Color(0xFF2E9E6A), "chefkoch" to Color(0xFF8A5A2B))

/** „Entdecken“: Rezeptvorschläge von Gaumenfreundin, Familienkost und Chefkoch mit Filtern; „Importieren“ legt das Rezept unter „Rezepte“ ab. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverTab(vm: ModulesViewModel, nav: NavHostController) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf("all") }
    var result by remember { mutableStateOf<RecipeSuggestions?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<RecipeSuggestion?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val query = listOfNotNull(text.trim().takeIf { it.isNotEmpty() }, filter).joinToString(" ")

    LaunchedEffect(query, source, reload) {
        if (text.isNotBlank()) delay(600)
        busy = true; error = null
        vm.suggestRecipes(query, source).onSuccess { result = it }.onFailure { error = it.message; result = null }
        busy = false
    }
    val imported = recipes.mapNotNull { it.data.sourceUrl?.let { u -> u.trimEnd('/') to it.id } }.toMap()

    LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { text = it.take(60) }, placeholder = { Text("Rezepte suchen, z. B. Lasagne") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Default.Close, "Leeren") } },
                    singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(source == "all", { source = "all" }, label = { Text("Alle Seiten", maxLines = 1) })
                    RecipeSources.all.forEach { (key, name) ->
                        FilterChip(source == key, { source = key }, label = { Text(name, maxLines = 1) },
                            leadingIcon = { Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(SOURCE_COLORS[key] ?: Color.Gray)) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    QUICK_FILTERS.forEach { (emoji, label) ->
                        val on = filter == label
                        Surface(
                            onClick = { filter = if (on) null else label },
                            shape = RoundedCornerShape(16.dp),
                            color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(min = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { ErrorText(it) }
                result?.failed?.takeIf { it.isNotEmpty() }?.let {
                    Text("Gerade nicht erreichbar: ${it.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!busy && result?.items?.isEmpty() == true) EmptyHint("Keine Rezepte gefunden – anderen Begriff probieren.")
                if (error != null) TextButton(onClick = { reload++ }) { Text("Nochmal versuchen") }
            }
        }
        items(result?.items.orEmpty(), key = { it.url }) { s ->
            SuggestionCard(vm, s, imported.containsKey(s.url.trimEnd('/'))) { open = s }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Vorschläge von gaumenfreundin.de, familienkost.de und chefkoch.de. Rezepte gehören den jeweiligen Seiten; „Importieren“ speichert sie nur für eure Familie.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 80.dp))
        }
    }

    open?.let { s ->
        SuggestionDialog(vm, s, imported[s.url.trimEnd('/')], onDismiss = { open = null },
            onImport = { open = null; nav.navigate("recipe-import?text=" + Uri.encode(s.url)) },
            onOpenRecipe = { id -> open = null; nav.navigate("recipe/$id") })
    }
}

@Composable
private fun SuggestionCard(vm: ModulesViewModel, s: RecipeSuggestion, imported: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(2.dp)) {
        Box {
            if (s.imageId != null) AsyncImage(vm.previewUrl(s.imageId!!), s.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).background(MaterialTheme.colorScheme.surfaceVariant))
            else Box(Modifier.fillMaxWidth().aspectRatio(1.25f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text(Meals.emojiFor(s.title), style = MaterialTheme.typography.displaySmall) }
            Text(
                RecipeSources.all[s.source] ?: s.source, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(8.dp)).background(SOURCE_COLORS[s.source] ?: Color.Gray).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            if (imported) Icon(Icons.Default.CheckCircle, "Schon in Rezepten", tint = Color(0xFF2E7D32),
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(12.dp)).background(Color.White))
        }
        Text(s.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2, modifier = Modifier.padding(10.dp))
    }
}

@Composable
private fun SuggestionDialog(vm: ModulesViewModel, s: RecipeSuggestion, importedId: String?, onDismiss: () -> Unit, onImport: () -> Unit, onOpenRecipe: (String) -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(24.dp)) {
            Column {
                if (s.imageId != null) AsyncImage(vm.previewUrl(s.imageId!!), s.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(200.dp))
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(RecipeSources.all[s.source] ?: s.source, style = MaterialTheme.typography.labelMedium, color = SOURCE_COLORS[s.source] ?: MaterialTheme.colorScheme.primary)
                    Text(s.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (importedId != null) {
                        Text("✓ Schon in euren Rezepten", color = Color(0xFF2E7D32))
                        Button(onClick = { onOpenRecipe(importedId) }, modifier = Modifier.fillMaxWidth()) { Text("Rezept öffnen") }
                    } else if (vm.canWrite(Module.MEALS)) {
                        Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Importieren") }
                    }
                    OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.OpenInBrowser, null); Spacer(Modifier.width(8.dp)); Text("Auf der Webseite ansehen")
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Schließen") }
                }
            }
        }
    }
}
