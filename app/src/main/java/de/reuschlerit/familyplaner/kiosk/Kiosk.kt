package de.reuschlerit.familyplaner.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Wird nur gebraucht, wenn das Tablet einmalig als verwaltetes Gerät (Device Owner) eingerichtet wurde. */
class KioskAdminReceiver : DeviceAdminReceiver() {
    /** Kindergeräte: Hinweis, bevor der Schutz abgeschaltet wird; danach erfahren es die Eltern über den Gerätestatus. */
    override fun onDisableRequested(context: Context, intent: android.content.Intent): CharSequence =
        "Wenn du das ausschaltest, bekommen Mama und Papa Bescheid, und „Bildschirm sperren“ funktioniert nicht mehr."

    override fun onDisabled(context: Context, intent: android.content.Intent) {
        runCatching { de.reuschlerit.familyplaner.guard.GuardEngine.refreshProtection() }
    }
}

/**
 * Kioskmodus für Infoscreen-Tablets: App anheften (Lock Task), als Startbildschirm eintragen, Bildschirm an lassen.
 * Normales Tablet: Android fragt einmal „App anheften?“. Als Device Owner eingerichtet: komplett gesperrt,
 * ohne Statusleiste und Sperrbildschirm. Entfernen die Eltern den Infoscreen, hebt [leave] alles wieder auf.
 */
object Kiosk {
    private const val ALIAS = "de.reuschlerit.familyplaner.kiosk.KioskHome"

    private fun admin(c: Context) = ComponentName(c, KioskAdminReceiver::class.java)
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    fun isDeviceOwner(c: Context) = runCatching { dpm(c).isDeviceOwnerApp(c.packageName) }.getOrDefault(false)
    private fun pinned(c: Context) = c.getSystemService(ActivityManager::class.java).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    private fun alias(c: Context) = ComponentName(c.packageName, ALIAS)
    internal fun aliasEnabled(c: Context) =
        c.packageManager.getComponentEnabledSetting(alias(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    /**
     * 0.19.9: Bilderrahmen, dessen Startbildschirm bleiben muss (Frameo). Dort beendet erst die Rahmen-App beim
     * Einschalten das Startbild. Startet stattdessen eine andere App, hängt der Rahmen in der Startanimation fest und
     * lässt sich nicht mehr bedienen. Der Familyplaner meldet sich dort deshalb nie als Startbildschirm an.
     */
    fun mustKeepHome(c: Context) = FRAME_APPS.any { p -> runCatching { c.packageManager.getPackageInfo(p, 0) }.isSuccess }
    private val FRAME_APPS = listOf("net.frameo.frame")

    /** Beim App-Start: eine Anmeldung als Startbildschirm aus einer älteren Version zurücknehmen. */
    fun protectFrame(c: Context) {
        if (!aliasEnabled(c) || !mustKeepHome(c)) return
        kioskPrefs(c).edit().putBoolean(KEY_INFOSCREEN, true).apply()
        disableAlias(c)
    }

    private fun disableAlias(c: Context) = runCatching {
        c.packageManager.setComponentEnabledSetting(alias(c), PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
    }

    /** Ist dieses Gerät ein Infoscreen? */
    fun isInfoscreen(c: Context) = aliasEnabled(c) || kioskPrefs(c).getBoolean(KEY_INFOSCREEN, false)

    /**
     * Seiten, die ein Infoscreen nie öffnen darf (Einstellungen, Profil, Chat, Karte im Vollbild …).
     * Freigegebene Bereiche öffnen sich aus der Karte „Weitere Bereiche“.
     */
    private val BLOCKED = listOf(
        "more", "design", "profile", "devices", "members", "member", "invite", "requests", "family", "notification",
        "location", "zones", "zone", "infoscreen", "home-layout", "permissions", "tiles", "search", "calendar-import",
        "sos", "history", "map", "chat", "calls", "cycle", "household", "codes", "tickets", "former-members", "guard", "guard-live", "games", "game", "level", "stickers", "settings",
        "notifications", "backup", "babyfon",
    )

    fun blockedRoute(route: String): Boolean {
        val head = route.substringBefore('/').substringBefore('?')
        // Bearbeiten und Importieren ist auf dem Infoscreen nie vorgesehen
        if (head.endsWith("-edit") || head.endsWith("-import")) return true
        return BLOCKED.any { head == it || head.startsWith("$it-") }
    }

    private fun homeKey(c: Context, on: Boolean) = runCatching {
        c.packageManager.setComponentEnabledSetting(ComponentName(c, HomeKeyService::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
    }

    /** 0.19.10: Fixierung lösen; der Infoscreen läuft weiter. [enter] fixiert wieder. */
    fun unlock(a: Activity) {
        if (isDeviceOwner(a)) runCatching { dpm(a).setStatusBarDisabled(admin(a), false) }
        if (pinned(a)) runCatching { a.stopLockTask() }
    }

    /** Eigentlichen Startbildschirm des Geräts öffnen (die Home-Taste führt sonst wieder zum Infoscreen). */
    fun openHome(a: Activity) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = a.packageManager.queryIntentActivities(home, 0)
            .filter { it.activityInfo.packageName != a.packageName && it.activityInfo.packageName != "com.android.settings" }
            .maxByOrNull { it.priority }
        if (r != null) home.component = ComponentName(r.activityInfo.packageName, r.activityInfo.name)
        runCatching { a.startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun enter(a: Activity) {
        homeKey(a, true)
        // 0.19.7: Bei „Display aus“ darf Android den Bildschirm ausschalten
        if (!ScreenPower.off.value) a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        showWhenLocked(a, true)
        kioskPrefs(a).edit().putBoolean(KEY_INFOSCREEN, true).apply()
        val keepHome = mustKeepHome(a)
        if (keepHome) protectFrame(a)
        else if (!aliasEnabled(a)) runCatching {
            a.packageManager.setComponentEnabledSetting(alias(a), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        }
        if (isDeviceOwner(a)) runCatching {
            // 0.13.2: merken, dass der Infoscreen die Geräteverwaltung nutzt – nur dann gibt leave() sie wieder ab
            kioskPrefs(a).edit().putBoolean(KEY_KIOSK_OWNER, true).apply()
            val d = dpm(a); val adm = admin(a)
            d.setLockTaskPackages(adm, arrayOf(a.packageName))
            if (Build.VERSION.SDK_INT >= 28) d.setLockTaskFeatures(adm, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            if (keepHome) d.clearPackagePersistentPreferredActivities(adm, a.packageName)
            else d.addPersistentPreferredActivity(adm, IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT)
            }, alias(a))
            d.setKeyguardDisabled(adm, true)
            d.setStatusBarDisabled(adm, true)
            // Am Ladegerät nie ausschalten (USB, Netzteil, kabellos)
            d.setGlobalSetting(adm, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "7")
        }
        if (!pinned(a)) runCatching { a.startLockTask() }
    }

    /** Infoscreen nach dem Einschalten direkt zeigen, auch über einem Sperrbildschirm. */
    private fun showWhenLocked(a: Activity, on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) a.setShowWhenLocked(on)
        else @Suppress("DEPRECATION") if (on) a.window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    /** Darf die App den Bildschirm sofort ausschalten (Geräteverwaltung aktiv)? */
    fun canLock(c: Context) = runCatching { isDeviceOwner(c) || dpm(c).isAdminActive(admin(c)) }.getOrDefault(false)
    fun lockNow(c: Context) = runCatching { dpm(c).lockNow() }.isSuccess

    private const val KEY_KIOSK_OWNER = "kioskOwner"
    private const val KEY_INFOSCREEN = "infoscreen"
    private fun kioskPrefs(c: Context) = c.getSharedPreferences("kiosk", Context.MODE_PRIVATE)

    /**
     * Alles zurücknehmen – nur, wenn überhaupt etwas gesetzt ist (normale Handys bleiben unberührt).
     * Die Geräteverwaltung (Device Owner) wird nur abgegeben, wenn sie der Infoscreen genutzt hat.
     * Ein als Geräteeigentümer eingerichtetes Kindgerät (Kinderschutz, 0.13.0) behält sie.
     */
    fun leave(a: Activity) {
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (ScreenPower.stop(a)) showWhenLocked(a, false)
        val owner = isDeviceOwner(a) && kioskPrefs(a).getBoolean(KEY_KIOSK_OWNER, false)
        // 0.24.0: auf Kindergeräten hält der Kinderschutz die Fixierung („Ausschalten nur mit PIN“) – nicht lösen
        if (!isInfoscreen(a) && !owner && (!pinned(a) || de.reuschlerit.familyplaner.guard.KeyLock.powerActive(a))) return
        KioskUnlock.set(false)
        homeKey(a, false)
        kioskPrefs(a).edit().remove(KEY_INFOSCREEN).apply()
        if (pinned(a)) runCatching { a.stopLockTask() }
        disableAlias(a)
        if (owner) runCatching {
            val d = dpm(a); val adm = admin(a)
            d.clearPackagePersistentPreferredActivities(adm, a.packageName)
            d.setStatusBarDisabled(adm, false)
            d.setKeyguardDisabled(adm, false)
            d.setGlobalSetting(adm, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0")
            d.setLockTaskPackages(adm, emptyArray())
            // Verwaltung abgeben: danach ist es wieder ein ganz normales Tablet
            @Suppress("DEPRECATION") d.clearDeviceOwnerApp(a.packageName)
            kioskPrefs(a).edit().remove(KEY_KIOSK_OWNER).apply()
        }
    }
}

/** Status- und Navigationsleiste ausblenden, solange der Infoscreen läuft (Wischen zeigt sie kurz). */
@Composable
fun ImmersiveMode() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val ctrl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { ctrl?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
