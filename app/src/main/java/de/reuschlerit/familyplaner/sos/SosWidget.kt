package de.reuschlerit.familyplaner.sos

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.action.clickable
import androidx.glance.layout.Alignment as GAlignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text as GText
import androidx.glance.text.TextAlign as GTextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.ui.map.MapViewModel
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.modules.SosPanel
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme

/**
 * SOS-Widget für den Startbildschirm: ein großer roter Knopf. Tippen öffnet sofort den SOS-Bildschirm
 * mit genau demselben Knopf wie in der App (kurz drücken = Eltern benachrichtigen, 1 Sekunde halten = Alarm).
 * Der zweite Schritt verhindert Fehlalarme durch versehentliches Berühren in der Hosentasche.
 */
class SosWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(999.dp).background(ColorProvider(androidx.compose.ui.graphics.Color(0xFFC62828)))
                    .clickable(actionStartActivity(SosActivity.intent(context))),
                contentAlignment = GAlignment.Center,
            ) {
                Column(horizontalAlignment = GAlignment.CenterHorizontally, modifier = GlanceModifier.padding(6.dp)) {
                    GText("SOS", style = TextStyle(color = ColorProvider(androidx.compose.ui.graphics.Color.White), fontSize = 30.sp, fontWeight = androidx.glance.text.FontWeight.Bold, textAlign = GTextAlign.Center))
                    GText("Hilfe", style = TextStyle(color = ColorProvider(androidx.compose.ui.graphics.Color(0xFFFFCDD2)), fontSize = 13.sp, textAlign = GTextAlign.Center))
                }
            }
        }
    }
}

class SosWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SosWidget()
}

/** Eigener schlanker Bildschirm, der direkt vom Widget startet – ohne die ganze App zu öffnen. */
@AndroidEntryPoint
class SosActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var store: de.reuschlerit.familyplaner.data.SessionStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loggedIn = store.session.value != null
        setContent { FamilyplanerTheme { SosScreen(loggedIn, onClose = { finish() }) } }
    }

    companion object {
        fun intent(context: Context) = Intent(context, SosActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

@Composable
private fun SosScreen(loggedIn: Boolean, onClose: () -> Unit, vm: ModulesViewModel = hiltViewModel(), mapVm: MapViewModel = hiltViewModel()) {
    val context = LocalContext.current
    // Anruf-Erlaubnis für den Notruf per langem Druck vorab erfragen
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (!SosCall.hasCallPermission(context)) callPermission.launch(android.Manifest.permission.CALL_PHONE) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Notfall", fontSize = 34.sp, fontWeight = FontWeight.Black, color = androidx.compose.ui.graphics.Color(0xFFC62828), modifier = Modifier.padding(top = 24.dp))
            Spacer(Modifier.weight(1f))
            if (!loggedIn) Text("Bitte zuerst in der Familyplaner-App anmelden.\nIm Notfall: 112 anrufen.", textAlign = TextAlign.Center, fontSize = 20.sp)
            else SosPanel(vm, mapVm, Modifier.fillMaxWidth(), buttonSize = 240.dp)
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onClose) { Text("Schließen", fontSize = 18.sp) }
        }
    }
}
