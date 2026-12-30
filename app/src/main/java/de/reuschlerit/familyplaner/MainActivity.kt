package de.reuschlerit.familyplaner

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.ui.MainScreen
import de.reuschlerit.familyplaner.ui.onboarding.JoinLink
import de.reuschlerit.familyplaner.ui.onboarding.OnboardingScreen
import de.reuschlerit.familyplaner.ui.onboarding.WaitingForApprovalScreen
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : androidx.fragment.app.FragmentActivity() {
    @Inject lateinit var account: AccountRepository
    @Inject lateinit var updater: de.reuschlerit.familyplaner.update.AppUpdater

    /** Zuletzt geöffneter Link (Einladung oder Benachrichtigung). */
    private val incomingIntent = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        de.reuschlerit.familyplaner.ui.theme.DesignStore.init(this)
        de.reuschlerit.familyplaner.ui.screens.UsageStore.init(this)
        enableEdgeToEdge()
        // Beim Drehen baut Android die Ansicht mit dem alten Intent neu auf. Ein schon geöffneter Link
        // (z. B. aus einer Chat-Benachrichtigung) darf dann nicht noch einmal aufgehen.
        if (savedInstanceState?.getBoolean(LINK_HANDLED) != true) incomingIntent.value = intent
        startAlarmFrom(intent)
        // 0.32.1: Als Babyfon ohne Konto eingerichtet – gleich dessen Oberfläche zeigen
        if (savedInstanceState == null && account.session.value == null && intent?.data == null &&
            de.reuschlerit.familyplaner.baby.BabyStore(this).role == de.reuschlerit.familyplaner.baby.BabyRole.BABY) startActivity(de.reuschlerit.familyplaner.baby.BabyActivity.intent(this))
        de.reuschlerit.familyplaner.kiosk.RemoteControl.handle(this, intent, updater)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            FamilyplanerTheme {
                // Statusleiste: dunkle Symbole im hellen Design, helle im dunklen – unabhängig vom Handy-Modus
                val dark = de.reuschlerit.familyplaner.ui.theme.isAppDark()
                androidx.compose.runtime.LaunchedEffect(dark) {
                    val t = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        statusBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                        navigationBarStyle = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                    )
                }
                val session by account.session.collectAsStateWithLifecycle()
                val pending by account.pendingJoin.collectAsStateWithLifecycle()
                val intent by incomingIntent.collectAsStateWithLifecycle()
                val joinLink = intent?.dataString?.let { JoinLink.parse(it) }
                // Abgemeldet (z. B. Infoscreen von den Eltern entfernt): Kioskmodus aufheben
                androidx.compose.runtime.LaunchedEffect(session == null) {
                    if (session == null) de.reuschlerit.familyplaner.kiosk.Kiosk.leave(this@MainActivity)
                }
                when {
                    session != null -> MainScreen(deepLink = intent?.takeIf { joinLink == null }, onDeepLinkHandled = { incomingIntent.value = null })
                    pending != null -> WaitingForApprovalScreen(pending!!.name)
                    else -> OnboardingScreen(initialLink = joinLink)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(LINK_HANDLED, incomingIntent.value == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingIntent.value = intent
        startAlarmFrom(intent)
        de.reuschlerit.familyplaner.kiosk.RemoteControl.handle(this, intent, updater)
    }

    /** Jede Berührung und Taste (auch in Spielen) – siehe [de.reuschlerit.familyplaner.games.PlayAwake]. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        de.reuschlerit.familyplaner.games.PlayAwake.touched()
        de.reuschlerit.familyplaner.kiosk.KioskUnlock.touched()
    }

    private companion object { const val LINK_HANDLED = "linkHandled" }

    private fun startAlarmFrom(i: Intent?) {
        val kind = i?.getStringExtra(de.reuschlerit.familyplaner.sos.SosAlarm.EXTRA_START_ALARM) ?: return
        i.removeExtra(de.reuschlerit.familyplaner.sos.SosAlarm.EXTRA_START_ALARM)
        getSystemService(android.app.NotificationManager::class.java).cancel(4716)
        runCatching { de.reuschlerit.familyplaner.sos.SosAlarm.start(this, find = kind == "find") }
    }

}
