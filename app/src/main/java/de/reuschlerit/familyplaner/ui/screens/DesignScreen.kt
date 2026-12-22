package de.reuschlerit.familyplaner.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.SectionTitle
import de.reuschlerit.familyplaner.ui.theme.*

private val fontSizes = listOf(0.9f to "Klein", 1f to "Normal", 1.15f to "Groß", 1.3f to "Sehr groß")

/** Design pro Gerät: Hell/Dunkel, Akzentfarbe, Material You, Schriftgröße, Ecken. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DesignScreen(nav: NavHostController) {
    val s by DesignStore.settings.collectAsState()
    val dark = isAppDark(s)
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var imageError by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var previewSky by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(de.reuschlerit.familyplaner.ui.home.currentSky(null)) }
    val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { importBackgroundImage(context, uri) }
            if (path != null) { imageError = null; DesignStore.update { it.copy(background = BackgroundMode.IMAGE, bgImage = path) } }
            else imageError = "Das Bild konnte nicht geladen werden."
        }
    }
    SubScaffold("Design", nav, actions = {
        TextButton(onClick = { DesignStore.reset() }) { Text("Zurücksetzen") }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("Gilt nur für dieses Handy.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // Vorschau
            SectionTitle("Vorschau")
            FpCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text("P", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text("Elternabend", style = MaterialTheme.typography.titleMedium)
                        Text("Heute, 19:00 · Grundschule", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AssistChip(onClick = {}, label = { Text("Papa") })
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {}) { Text("Zusagen") }
                    OutlinedButton(onClick = {}) { Text("Später") }
                }
            }

            SectionTitle("Erscheinungsbild")
            // 0.19.3: zwei Zeilen à zwei Knöpfe – vier nebeneinander brachen „Wetter-Blau“ um
            ThemeMode.entries.chunked(2).forEachIndexed { row, pair ->
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = if (row > 0) 8.dp else 0.dp)) {
                    pair.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = s.mode == m,
                            onClick = { DesignStore.update { it.copy(mode = m) } },
                            shape = SegmentedButtonDefaults.itemShape(i, pair.size),
                            icon = {
                                SegmentedButtonDefaults.Icon(s.mode == m) {
                                    Icon(when (m) { ThemeMode.LIGHT -> Icons.Default.LightMode; ThemeMode.DARK -> Icons.Default.DarkMode; ThemeMode.SYSTEM -> Icons.Default.PhoneAndroid; ThemeMode.SKY -> Icons.Default.Cloud }, null, Modifier.size(18.dp))
                                }
                            },
                        ) { Text(m.label, maxLines = 1, softWrap = false) }
                    }
                }
            }

            SectionTitle("Bereiche anzeigen als")
            val styles = listOf(de.reuschlerit.familyplaner.ui.theme.TileStyle.ICON, de.reuschlerit.familyplaner.ui.theme.TileStyle.LIST, de.reuschlerit.familyplaner.ui.theme.TileStyle.SMALL)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                styles.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = s.tileStyle == v && s.tileStyles.isEmpty(),
                        onClick = { DesignStore.update { it.copy(tileStyle = v, tileStyles = emptyMap()) } },
                        shape = SegmentedButtonDefaults.itemShape(i, styles.size),
                        icon = { SegmentedButtonDefaults.Icon(s.tileStyle == v && s.tileStyles.isEmpty()) { Icon(when (v) { de.reuschlerit.familyplaner.ui.theme.TileStyle.ICON -> Icons.Default.Apps; de.reuschlerit.familyplaner.ui.theme.TileStyle.LIST -> Icons.Default.ViewList; else -> Icons.Default.GridView }, null, Modifier.size(18.dp)) } },
                    ) { Text(if (v == de.reuschlerit.familyplaner.ui.theme.TileStyle.ICON) "Symbole" else v.label, maxLines = 1, softWrap = false) }
                }
            }
            Text("Gilt für alle Kacheln auf der Startseite und unter „Mehr“. Einzelne Kacheln anders darstellen: „Kacheln anpassen“.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            OutlinedButton(onClick = { nav.navigate("tiles-edit") }, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.Default.Dashboard, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Kacheln anpassen")
            }

            SectionTitle("Akzentfarbe")
            val dynamicActive = s.dynamicColor && Build.VERSION.SDK_INT >= 31
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Accent.entries.forEach { a ->
                    val c = Color(if (dark) a.dark else a.light)
                    val selected = s.accent == a && !dynamicActive
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).clickable {
                        DesignStore.update { it.copy(accent = a, dynamicColor = false) }
                    }) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                .padding(if (selected) 5.dp else 0.dp).clip(CircleShape).background(c),
                            contentAlignment = Alignment.Center,
                        ) { if (selected) Icon(Icons.Default.Check, "Ausgewählt", tint = Color.White, modifier = Modifier.size(20.dp)) }
                        Text(a.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                ListItem(
                    headlineContent = { Text("Farben vom Hintergrundbild") },
                    supportingContent = { Text("Material You: übernimmt die Farben deines Handy-Hintergrunds") },
                    trailingContent = { Switch(s.dynamicColor, { v -> DesignStore.update { it.copy(dynamicColor = v) } }) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (s.mode != ThemeMode.LIGHT) {
                ListItem(
                    headlineContent = { Text("Karte auch dunkel") },
                    supportingContent = { Text("Aus: Die Karte bleibt hell, Straßen und Gebäude sind besser zu erkennen.") },
                    trailingContent = { Switch(s.darkMap, { v -> DesignStore.update { it.copy(darkMap = v) } }) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                )
            }

            SectionTitle("Hintergrund")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BackgroundMode.entries.forEach { m ->
                    FilterChip(s.background == m, onClick = {
                        if (m == BackgroundMode.IMAGE && s.bgImage == null) pickImage.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        else DesignStore.update { it.copy(background = m) }
                    }, label = { Text(m.label) }, leadingIcon = {
                        Icon(when (m) {
                            BackgroundMode.NONE -> Icons.Default.CropSquare; BackgroundMode.COLOR -> Icons.Default.FormatColorFill
                            BackgroundMode.GRADIENT -> Icons.Default.Gradient; BackgroundMode.IMAGE -> Icons.Default.Image; BackgroundMode.WEATHER -> Icons.Default.WbSunny
                        }, null, Modifier.size(18.dp))
                    })
                }
            }
            when (s.background) {
                BackgroundMode.COLOR -> ColorPalette("Farbe", s.bgColor) { c -> DesignStore.update { it.copy(bgColor = c) } }
                BackgroundMode.GRADIENT -> {
                    ColorPalette("Oben", s.bgColor) { c -> DesignStore.update { it.copy(bgColor = c) } }
                    ColorPalette("Unten", s.bgColor2) { c -> DesignStore.update { it.copy(bgColor2 = c) } }
                }
                BackgroundMode.IMAGE -> Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickImage.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Default.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (s.bgImage == null) "Bild wählen" else "Anderes Bild")
                    }
                }
                BackgroundMode.WEATHER -> Text("Der Himmel zeigt das aktuelle Wetter am Wohnort – mit Tageszeit, Sonne, Mond, Wolken, Regen oder Schnee. Stil und Animation wie unten beim Wetter.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                BackgroundMode.NONE -> {}
            }
            if (s.background == BackgroundMode.IMAGE || s.background == BackgroundMode.WEATHER) {
                Text("Abdeckung (für gut lesbaren Text): ${(s.bgDim * 100).toInt()} %", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                Slider(s.bgDim, { v -> DesignStore.update { it.copy(bgDim = v) } }, valueRange = 0f..0.9f)
            }
            imageError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            SectionTitle("Wetter auf der Startseite")
            Text("Anzeige", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.showWeather && s.weatherPlace == WeatherPlace.TILE, onClick = { DesignStore.update { it.copy(showWeather = true, weatherPlace = WeatherPlace.TILE) } }, label = { Text("Als Kachel") })
                FilterChip(s.showWeather && s.weatherPlace == WeatherPlace.HEADER, onClick = { DesignStore.update { it.copy(showWeather = true, weatherPlace = WeatherPlace.HEADER) } }, label = { Text("Ohne Kachel, bei der Begrüßung") })
                FilterChip(!s.showWeather, onClick = { DesignStore.update { it.copy(showWeather = false) } }, label = { Text("Aus") })
            }
            Text("Stil", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeatherStyle.entries.forEach { st ->
                    FilterChip(s.weatherStyle == st, onClick = { DesignStore.update { it.copy(weatherStyle = st) } }, label = { Text(if (st == WeatherStyle.REAL) "Realistische Ansicht" else "Standard-Design") })
                }
            }
            Text("Zeitraum", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeatherRange.entries.forEach { r ->
                    FilterChip(s.weatherRange == r, onClick = { DesignStore.update { it.copy(weatherRange = r) } },
                        label = { Text(when (r) { WeatherRange.TODAY -> "Nur heute"; WeatherRange.THREE -> "3 Tage"; WeatherRange.WEEK -> "Wochenvorschau" }) })
                }
            }
            // Vorschau des Himmels
            Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(110.dp).clip(MaterialTheme.shapes.large)) {
                de.reuschlerit.familyplaner.ui.home.SkyBackdrop(previewSky, s.weatherStyle, s.animateWeather, Modifier.matchParentSize())
                Row(Modifier.align(Alignment.BottomStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(de.reuschlerit.familyplaner.ui.home.Sky.CLEAR to "☀️", de.reuschlerit.familyplaner.ui.home.Sky.PARTLY to "⛅", de.reuschlerit.familyplaner.ui.home.Sky.RAIN to "🌧️",
                        de.reuschlerit.familyplaner.ui.home.Sky.STORM to "⛈️", de.reuschlerit.familyplaner.ui.home.Sky.SNOW to "❄️", de.reuschlerit.familyplaner.ui.home.Sky.FOG to "🌫️",
                        de.reuschlerit.familyplaner.ui.home.Sky.NIGHT_CLEAR to "🌙").forEach { (sky, e) ->
                        Surface(onClick = { previewSky = sky }, shape = CircleShape, color = Color.White.copy(alpha = if (previewSky == sky) 0.85f else 0.4f)) {
                            Text(e, Modifier.padding(6.dp))
                        }
                    }
                }
            }
            Text("Vorschau – antippen, um andere Wetterlagen zu sehen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            ListItem(
                headlineContent = { Text("Wetter animieren") },
                supportingContent = { Text("Sonne, Wolken, Regen und Schnee bewegen sich – auch wenn am Handy „Animationen entfernen“ an ist. Aus spart Akku.") },
                trailingContent = { Switch(s.animateWeather, { v -> DesignStore.update { it.copy(animateWeather = v) } }) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )

            // 0.19.4: Favoriten unter „Mehr“
            ListItem(
                headlineContent = { Text("Favoriten unter „Mehr“") },
                supportingContent = { Text("Eigene Lieblings-Bereiche unter „Mehr“ direkt unter der Suche. Auswahl dort über „Hinzufügen“ bzw. „Bearbeiten“.") },
                trailingContent = { Switch(s.favoritesEnabled, { v -> DesignStore.update { it.copy(favoritesEnabled = v) } }) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )

            // 0.19.3: Kachelfarben mit Live-Vorschau
            SectionTitle("Kachelfarben")
            ListItem(
                headlineContent = { Text("Moderne Kacheln") },
                supportingContent = { Text("Farbverlauf und bunte Symbole wie bei den Familienspielen. Aus = klassische Kacheln.") },
                trailingContent = { Switch(s.modernTiles, { v -> DesignStore.update { it.copy(modernTiles = v) } }) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            Text("Vorschau", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 6.dp))
            val cat = de.reuschlerit.familyplaner.ui.home.ModuleCatalog.all
            val prevBig = cat.first { it.key == "calendar" }
            val prevSmall = listOf("shopping").map { k -> cat.first { it.key == k } }
            // Kompakt, damit Vorschau und Regler gleichzeitig zu sehen sind
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                de.reuschlerit.familyplaner.ui.home.ModuleTile(prevBig, "Heute 2 Termine", 0, Modifier.weight(1.6f)) {}
                de.reuschlerit.familyplaner.ui.home.ModuleIconTile(prevSmall[0], 0, Modifier.weight(1f)) {}
            }
            if (s.modernTiles) {
                TileSlider("Intensität", "Wie kräftig die Farben sind", s.tileIntensity, 0.25f..1f) { v -> DesignStore.update { it.copy(tileIntensity = v) } }
                TileSlider("Farbverlauf", "Unterschied zwischen hell und dunkel", s.tileGradient, 0f..2f) { v -> DesignStore.update { it.copy(tileGradient = v) } }
                TileSlider("Deckkraft", "Weniger = Hintergrund scheint durch", s.tileOpacity, 0.3f..1f) { v -> DesignStore.update { it.copy(tileOpacity = v) } }
                TextButton(onClick = { DesignStore.update { it.copy(tileIntensity = 1f, tileGradient = 1f, tileOpacity = 1f) } }) { Text("Kachelfarben zurücksetzen") }
            } else Text("Die Regler für Intensität, Farbverlauf und Deckkraft gibt es bei den modernen Kacheln. Bei klassischen Kacheln: „Kacheln anordnen“ → „Farbige Kacheln“.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))

            SectionTitle("Schriftgröße")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                fontSizes.forEachIndexed { i, (f, label) ->
                    SegmentedButton(
                        selected = s.fontScale == f,
                        onClick = { DesignStore.update { it.copy(fontScale = f) } },
                        shape = SegmentedButtonDefaults.itemShape(i, fontSizes.size),
                        icon = {},
                    ) { Text(label, maxLines = 1) }
                }
            }
            Text("Zusätzlich zur Schriftgröße in den Handy-Einstellungen.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

            SectionTitle("Ecken")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                CornerStyle.entries.forEachIndexed { i, c ->
                    SegmentedButton(
                        selected = s.corners == c,
                        onClick = { DesignStore.update { it.copy(corners = c) } },
                        shape = SegmentedButtonDefaults.itemShape(i, CornerStyle.entries.size),
                        icon = {},
                    ) { Text(c.label) }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** Farbauswahl: helle Pastelltöne, kräftige und dunkle Farben. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPalette(label: String, selected: Long, onPick: (Long) -> Unit) {
    val colors = listOf(
        0xFFDCEBFF, 0xFFE3F2FD, 0xFFE0F7FA, 0xFFE8F5E9, 0xFFF1F8E9, 0xFFFFFDE7, 0xFFFFF3E0, 0xFFFCE4EC,
        0xFFF3E5F5, 0xFFEDE7F6, 0xFFEFEBE9, 0xFFECEFF1, 0xFF90CAF9, 0xFFA5D6A7, 0xFFFFCC80, 0xFFF48FB1,
        0xFFCE93D8, 0xFF80CBC4, 0xFF1E3A5F, 0xFF263238, 0xFF3E2723, 0xFF1B5E20, 0xFF4A148C, 0xFF000000,
    )
    Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEach { c ->
            val sel = c == selected
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                    .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { onPick(c) },
                contentAlignment = Alignment.Center,
            ) { if (sel) Icon(Icons.Default.Check, "Ausgewählt", tint = if (Color(c).luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}


/** Regler für die Kachelfarben; Prozentwert rechts, Änderung wirkt sofort auf die Vorschau. */
@Composable
private fun TileSlider(title: String, hint: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${(value * 100).toInt()} %", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
