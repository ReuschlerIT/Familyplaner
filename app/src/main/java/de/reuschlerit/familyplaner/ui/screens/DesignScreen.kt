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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = s.mode == m,
                        onClick = { DesignStore.update { it.copy(mode = m) } },
                        shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                        icon = {
                            SegmentedButtonDefaults.Icon(s.mode == m) {
                                Icon(when (m) { ThemeMode.LIGHT -> Icons.Default.LightMode; ThemeMode.DARK -> Icons.Default.DarkMode; ThemeMode.SYSTEM -> Icons.Default.PhoneAndroid }, null, Modifier.size(18.dp))
                            }
                        },
                    ) { Text(m.label) }
                }
            }

            SectionTitle("Bereiche anzeigen als")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true to "Kacheln", false to "Liste").forEachIndexed { i, (v, label) ->
                    SegmentedButton(
                        selected = s.tiles == v,
                        onClick = { DesignStore.update { it.copy(tiles = v) } },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                        icon = { SegmentedButtonDefaults.Icon(s.tiles == v) { Icon(if (v) Icons.Default.GridView else Icons.Default.ViewList, null, Modifier.size(18.dp)) } },
                    ) { Text(label) }
                }
            }
            Text("Gilt für die Startseite und „Mehr“.", style = MaterialTheme.typography.bodySmall,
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

            SectionTitle("Wetter auf der Startseite")
            ListItem(
                headlineContent = { Text("Wetter-Kachel anzeigen") },
                trailingContent = { Switch(s.showWeather, { v -> DesignStore.update { it.copy(showWeather = v) } }) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )
            ListItem(
                headlineContent = { Text("Wetter animieren") },
                supportingContent = { Text("Sonne, Wolken, Regen und Schnee bewegen sich – auch wenn am Handy „Animationen entfernen“ an ist.") },
                trailingContent = { Switch(s.animateWeather, { v -> DesignStore.update { it.copy(animateWeather = v) } }, enabled = s.showWeather) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
            )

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
