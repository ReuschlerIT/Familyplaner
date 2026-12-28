package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

// =====================================================================================
// Kindergeräte (0.13.0): Bildschirmzeit, App-Freigaben, Sperren, Eltern-PIN, Gerät steuern
// =====================================================================================

/** Wie eine App auf dem Kindgerät behandelt wird. */
@Serializable
enum class AppMode(val label: String) {
    ALLOWED("Erlaubt"),
    LIMITED("Mit Zeitlimit"),
    BLOCKED("Gesperrt"),
    /** Auch bei Sperre und aufgebrauchter Zeit (z. B. Telefon, Familyplaner); zählt nicht zur Bildschirmzeit. */
    ALWAYS("Immer erlaubt"),
}

@Serializable
data class AppRule(
    val pkg: String,
    val label: String? = null,
    val mode: AppMode = AppMode.ALLOWED,
    /** Bei [AppMode.LIMITED]: Minuten pro Tag. */
    val dailyMinutes: Int? = null,
    /**
     * 0.14.3 „Gesperrt mit PIN“: zusammen mit [AppMode.BLOCKED] – die App öffnet sich nach Eingabe der Eltern-PIN.
     * Ältere Apps kennen das Feld nicht und sperren sie einfach (sicherer Rückfall).
     */
    val pin: Boolean = false,
) {
    val pinLocked: Boolean get() = mode == AppMode.BLOCKED && pin
}

/** Sperrzeit, z. B. Schlafenszeit 20:00–07:00 (über Mitternacht) oder Schule 08:00–13:00. */
@Serializable
data class TimeWindow(
    val from: String,
    val to: String,
    /** ISO-Wochentage 1 = Montag … 7 = Sonntag; bei Zeiten über Mitternacht zählt der Starttag. */
    val days: List<Int> = (1..7).toList(),
    val label: String? = null,
)

@Serializable
enum class GrantKind {
    /** Zusätzliche Minuten Gesamtzeit an einem Tag. */
    EXTRA_MINUTES,
    /** Alles frei bis [Grant.until] (Eltern-PIN oder Freigabe „Entsperren“). */
    UNLOCK_UNTIL,
    /** Eine App frei bis [Grant.until]. */
    APP_UNTIL,
    /** Zusätzliche Minuten für eine App an einem Tag. */
    APP_MINUTES,
}

@Serializable
data class Grant(
    val kind: GrantKind,
    val date: String? = null,
    val until: Long? = null,
    val pkg: String? = null,
    val minutes: Int? = null,
    /** Wer freigegeben hat (Mitglieds-ID) oder „PIN“. */
    val by: String? = null,
    val at: Long = 0,
)

/** Regeln für das Gerät eines Kindes. Legen nur Eltern fest. */
@Serializable
data class DeviceRulesData(
    val memberId: String,
    val enabled: Boolean = true,
    /** Bildschirmzeit pro Tag in Minuten (null = unbegrenzt). */
    val dailyMinutes: Int? = null,
    /** Abweichend je Wochentag (1 = Montag … 7 = Sonntag). */
    val perDay: Map<Int, Int> = emptyMap(),
    val blockedTimes: List<TimeWindow> = emptyList(),
    /** Gerät sofort gesperrt (nur „Immer erlaubt“-Apps). */
    val locked: Boolean = false,
    val lockMessage: String? = null,
    /**
     * 0.14.1: „Bildschirm sperren“ aus der Eltern-App – alles gesperrt (auch „Immer erlaubt“-Apps, außer Telefon/Notruf
     * und Familyplaner), bis jemand die Eltern-PIN eingibt oder ein Elternteil entsperrt. Gilt auch bei pausiertem Kinderschutz.
     */
    val screenLocked: Boolean = false,
    val apps: List<AppRule> = emptyList(),
    /** Neu installierte Apps sind gesperrt, bis Eltern sie freigeben. */
    val newAppsBlocked: Boolean = false,
    val grants: List<Grant> = emptyList(),
    // ---- nur wirksam, wenn der Familyplaner Geräteeigentümer ist ----
    /** Kinder dürfen keine Apps installieren. */
    val blockInstall: Boolean = false,
    /** Familyplaner kann nicht deinstalliert werden (Standard). */
    val blockUninstall: Boolean = true,
    /** Kein abgesicherter Modus und kein Zurücksetzen auf Werkseinstellungen. */
    val blockReset: Boolean = true,
    val cameraDisabled: Boolean = false,
    /** 0.14.7: Familyplaner-Launcher als Startseite (nur freigegebene Apps, nur als Geräteeigentümer fest). */
    val launcher: Boolean = false,
    /** 0.14.8: Knöpfe „Notruf 112“ und „Polizei 110“ auf der Kinder-Startseite (ausblendbar gegen versehentliches Antippen). */
    val launcherEmergency: Boolean = true,
    /** 0.14.8: SOS-Knopf auf der Kinder-Startseite. */
    val launcherSos: Boolean = false,
    /** 0.24.0: Ausschalten und Neustart nur mit Eltern-PIN. */
    val powerPin: Boolean = false,
    /** 0.24.0: Laut-/Leise-Tasten nur mit Eltern-PIN. */
    val volumePin: Boolean = false,
    /** Uhrzeit der letzten Änderung durch Eltern (für Anzeige). */
    val changedAt: Long = 0,
    /**
     * 0.15.1: Eigene Regeln für EIN Gerät des Kindes (z. B. Tablet zu Hause). null = Regeln des Kontos (für alle Geräte
     * ohne eigene Regeln). Ein Gerät mit eigenen Regeln folgt nur noch diesen.
     */
    val deviceId: String? = null,
    val deviceName: String? = null,
    /**
     * 0.15.1: Bereiche auf diesem Gerät begrenzen (nur bei Geräte-Regeln). Fehlt ein Bereich, gilt die Stufe des Kontos;
     * mehr als das Konto darf ein Gerät nie (der Server sieht Daten nach Konto).
     */
    val modules: Map<Module, PermissionLevel> = emptyMap(),
) {
    companion object {
        fun idFor(memberId: String): String = Cycles.uuid("guard-rules:$memberId")
        fun idFor(memberId: String, deviceId: String?): String = if (deviceId == null) idFor(memberId) else Cycles.uuid("guard-rules:$memberId:$deviceId")
    }
}

/** Schutz-Einstellungen auf dem Kindgerät (zeigt den Eltern, ob alles aktiv ist). */
@Serializable
data class GuardProtection(
    val accessibility: Boolean = false,
    val usageAccess: Boolean = false,
    val deviceAdmin: Boolean = false,
    val deviceOwner: Boolean = false,
    val dndAccess: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = true,
) {
    /** Mindestens nötig, damit Sperren wirken. */
    val enforcing: Boolean get() = deviceOwner || (accessibility && usageAccess)
}

@Serializable
data class AppUsage(val pkg: String, val label: String? = null, val minutes: Int)

@Serializable
data class InstalledApp(val pkg: String, val label: String)

/** Stand des Kindgeräts, meldet das Kindgerät selbst (etwa alle 10 Minuten und auf Anfrage). */
@Serializable
data class DeviceStatusData(
    val memberId: String,
    val deviceName: String? = null,
    val at: Long = 0,
    /** Tag (yyyy-MM-dd), auf den sich die Nutzung bezieht. */
    val date: String? = null,
    val usedMinutes: Int = 0,
    val apps: List<AppUsage> = emptyList(),
    val installed: List<InstalledApp> = emptyList(),
    val battery: Int? = null,
    val charging: Boolean = false,
    /** NORMAL, VIBRATE oder SILENT. */
    val ringer: String? = null,
    /** Klingeltonlautstärke in Prozent. */
    val volume: Int? = null,
    val protection: GuardProtection = GuardProtection(),
    /** App im Vordergrund (Paketname), falls bekannt. */
    val current: String? = null,
    val appVersion: String? = null,
    /** 0.15.1: Gerät mit eigenen Regeln meldet seinen Stand getrennt. */
    val deviceId: String? = null,
) {
    companion object {
        fun idFor(memberId: String): String = Cycles.uuid("guard-status:$memberId")
        fun idFor(memberId: String, deviceId: String?): String = if (deviceId == null) idFor(memberId) else Cycles.uuid("guard-status:$memberId:$deviceId")
    }
}

@Serializable
enum class GuardRequestKind(val label: String) {
    MORE_TIME("Mehr Zeit"),
    APP("App freigeben"),
    UNLOCK("Entsperren"),
}

@Serializable
enum class GuardRequestStatus { PENDING, APPROVED, DENIED }

/** Anfrage des Kindes („Darf ich noch 30 Minuten?“). Eltern bekommen eine Push-Benachrichtigung. */
@Serializable
data class GuardRequestData(
    val memberId: String,
    val kind: GuardRequestKind,
    val pkg: String? = null,
    val appLabel: String? = null,
    val minutes: Int = 30,
    val message: String? = null,
    val status: GuardRequestStatus = GuardRequestStatus.PENDING,
    /** Von Eltern bei der Freigabe gewählte Minuten (0 = App dauerhaft erlauben). */
    val approvedMinutes: Int? = null,
    val answer: String? = null,
    val decidedBy: String? = null,
    val decidedAt: Long? = null,
    val createdAt: Long = 0,
    /** 0.15.1: Von einem Gerät mit eigenen Regeln – die Freigabe gilt dann nur dort. */
    val deviceId: String? = null,
)

@Serializable
enum class GuardCommandKind(val label: String) {
    RINGER_NORMAL("Ton an"),
    RINGER_VIBRATE("Vibration"),
    RINGER_SILENT("Lautlos"),
    VOLUME("Lautstärke"),
    RING("Klingeln lassen"),
    LOCK_SCREEN("Bildschirm sperren"),
    MESSAGE("Nachricht anzeigen"),
    LIVE_SCREEN("Bildschirm ansehen"),
    LIVE_CAMERA_BACK("Kamera ansehen (hinten)"),
    LIVE_CAMERA_FRONT("Kamera ansehen (vorne)"),
    REFRESH("Status aktualisieren"),
}

/** Befehl der Eltern an das Kindgerät. Das Kindgerät führt ihn aus und meldet das Ergebnis. */
@Serializable
data class GuardCommandData(
    val memberId: String,
    val kind: GuardCommandKind,
    /** Lautstärke in Prozent (VOLUME). */
    val value: Int? = null,
    val text: String? = null,
    val sessionId: String? = null,
    val createdBy: String? = null,
    val createdAt: Long = 0,
    val doneAt: Long? = null,
    val ok: Boolean? = null,
    val result: String? = null,
    /** 0.15.1: Nur für dieses Gerät (eigene Regeln). null = alle Geräte des Kindes ohne eigene Regeln. */
    val deviceId: String? = null,
)

/** Familienweite Einstellungen: Eltern-PIN (nur als Hash auf dem Server, nie auf Kindgeräten). */
@Serializable
data class GuardSettingsData(
    /** Nur beim Setzen: neue PIN im Klartext; der Server speichert sie als Hash und verwirft den Klartext. */
    val pin: String? = null,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val pinSet: Boolean = false,
    /** Minuten, die eine PIN-Freigabe gilt (Standard). */
    val pinUnlockMinutes: Int = 30,
) {
    companion object {
        val ID: String = Cycles.uuid("guard-settings")
    }
}

// ---------------- API (PIN-Freigabe, Live-Ansicht) ----------------

@Serializable
data class GuardUnlockRequest(val pin: String, val minutes: Int? = null, val pkg: String? = null)

@Serializable
data class GuardUnlockResult(val ok: Boolean, val until: Long? = null, val message: String? = null, val retryAfterSeconds: Int? = null)

@Serializable
enum class LiveSource { SCREEN, CAMERA_BACK, CAMERA_FRONT }

@Serializable
enum class LiveState { WAITING, ACTIVE, DECLINED, ENDED }

@Serializable
data class LiveStartRequest(val memberId: String, val source: LiveSource)

@Serializable
data class LiveInfo(
    val id: String,
    val memberId: String,
    val source: LiveSource,
    val state: LiveState,
    val message: String? = null,
    val frameSeq: Long = 0,
    val startedAt: Long = 0,
)

@Serializable
data class LiveStateUpdate(val state: LiveState, val message: String? = null)

// ---------------- Regeln auswerten ----------------

object Guard {
    /** 0.23.0: Ab diesem Akkustand erscheint auf Geräten mit Kinder-Startseite „Bitte aufladen!“. */
    const val BATTERY_WARN_PERCENT = 15
    fun batteryWarning(percent: Int?, plugged: Boolean): Boolean = percent != null && percent <= BATTERY_WARN_PERCENT && !plugged

    /** 0.24.0: Freigaben für Tasten laufen als [GrantKind.APP_UNTIL] mit diesen Kennungen (auch ältere Server nehmen sie an). */
    const val KEY_POWER = "familyplaner.power"
    const val KEY_VOLUME = "familyplaner.volume"
    /** So lange lässt sich das Gerät nach Eingabe der PIN ausschalten. */
    const val POWER_MINUTES = 5

    private fun keyLocked(r: DeviceRulesData, key: String, nowMs: Long) =
        r.enabled && unlockedUntil(r, nowMs) == null && appUnlockedUntil(r, key, nowMs) == null
    fun powerLocked(r: DeviceRulesData?, nowMs: Long): Boolean = r != null && r.powerPin && keyLocked(r, KEY_POWER, nowMs)
    fun volumeLocked(r: DeviceRulesData?, nowMs: Long): Boolean = r != null && r.volumePin && keyLocked(r, KEY_VOLUME, nowMs)

    /** 0.15.1: Rechte des Kontos durch die Grenzen eines Geräts einschränken (nie mehr als das Konto). */
    fun capped(levels: Map<Module, PermissionLevel>, caps: Map<Module, PermissionLevel>): Map<Module, PermissionLevel> =
        if (caps.isEmpty()) levels else levels.mapValues { (m, l) -> caps[m]?.takeIf { it.ordinal < l.ordinal } ?: l }

    /** Gilt ein Befehl auf diesem Gerät? Geräte mit eigenen Regeln nehmen nur an sie gerichtete Befehle. */
    fun commandFor(c: GuardCommandData, deviceId: String?, ownRules: Boolean): Boolean =
        if (c.deviceId != null) c.deviceId == deviceId else !ownRules

    /** Höchstdauer einer Live-Ansicht. */
    const val LIVE_MAX_MS = 10 * 60_000L
    /** Ohne Abruf durch die Eltern endet die Live-Ansicht nach dieser Zeit. */
    const val LIVE_IDLE_MS = 45_000L
    const val MAX_FRAME_BYTES = 800 * 1024

    enum class Reason(val label: String) {
        NONE(""),
        LOCKED("Dein Handy ist gerade gesperrt."),
        SCREEN_LOCKED("Mama oder Papa haben dein Handy gesperrt. Entsperren nur mit der Eltern-PIN."),
        BLOCKED_TIME("Jetzt ist Sperrzeit."),
        DAILY_LIMIT("Deine Bildschirmzeit für heute ist aufgebraucht."),
        APP_LIMIT("Die Zeit für diese App ist für heute aufgebraucht."),
        APP_BLOCKED("Diese App ist gesperrt."),
        APP_PIN("Diese App ist mit der Eltern-PIN geschützt."),
        NEW_APP("Diese App muss erst freigegeben werden."),
    }

    /**
     * 0.14.5: Gerätesperren, die wie „Bildschirm sperren“ wirken – harter Sperrbildschirm über allem,
     * Tasten aus, Entsperren nur mit Eltern-PIN: Bildschirmsperre, „Gesperrt“ und Sperrzeiten.
     */
    /** Mögliche Dauer einer Eltern-PIN-Freigabe in Minuten (0.14.7: auch 1, 5 und 10 Minuten). */
    val PIN_MINUTES = listOf(1, 5, 10, 15, 30, 60, 120)

    /** „Kinderschutz wieder aktivieren“: alle befristeten Freigaben (Eltern-PIN, Anfragen) sofort beenden. */
    fun endUnlocks(rules: DeviceRulesData): DeviceRulesData =
        rules.copy(grants = rules.grants.filter { it.kind != GrantKind.UNLOCK_UNTIL && it.kind != GrantKind.APP_UNTIL })

    fun hardLock(r: Reason): Boolean = r == Reason.SCREEN_LOCKED || r == Reason.LOCKED || r == Reason.BLOCKED_TIME

    data class Decision(val allowed: Boolean, val reason: Reason = Reason.NONE, val remainingMinutes: Int? = null, val window: TimeWindow? = null)

    private fun time(s: String): LocalTime? = runCatching { LocalTime.parse(s) }.getOrNull()

    fun validWindow(w: TimeWindow): Boolean = time(w.from) != null && time(w.to) != null && w.from != w.to && w.days.all { it in 1..7 }

    /** Gilt das Zeitfenster gerade? Fenster über Mitternacht zählen zum Starttag. */
    fun inWindow(w: TimeWindow, now: LocalDateTime): Boolean {
        val from = time(w.from) ?: return false
        val to = time(w.to) ?: return false
        val t = now.toLocalTime()
        val day = now.dayOfWeek.value
        return if (from < to) day in w.days && t >= from && t < to
        else {
            // über Mitternacht: abends am Starttag oder morgens am Folgetag
            (day in w.days && t >= from) || (now.minusDays(1).dayOfWeek.value in w.days && t < to)
        }
    }

    fun activeWindow(rules: DeviceRulesData, now: LocalDateTime): TimeWindow? = rules.blockedTimes.firstOrNull { inWindow(it, now) }

    fun limitFor(rules: DeviceRulesData, date: LocalDate): Int? = rules.perDay[date.dayOfWeek.value] ?: rules.dailyMinutes

    fun extraMinutes(rules: DeviceRulesData, date: LocalDate): Int =
        rules.grants.filter { it.kind == GrantKind.EXTRA_MINUTES && it.date == date.toString() }.sumOf { it.minutes ?: 0 }

    /** Restminuten heute (null = unbegrenzt). */
    fun remaining(rules: DeviceRulesData, date: LocalDate, usedMinutes: Int): Int? =
        limitFor(rules, date)?.let { (it + extraMinutes(rules, date) - usedMinutes).coerceAtLeast(0) }

    fun appRemaining(rules: DeviceRulesData, pkg: String, date: LocalDate, usedMinutes: Int): Int? {
        val r = rules.apps.firstOrNull { it.pkg == pkg } ?: return null
        if (r.mode != AppMode.LIMITED) return null
        val extra = rules.grants.filter { it.kind == GrantKind.APP_MINUTES && it.pkg == pkg && it.date == date.toString() }.sumOf { it.minutes ?: 0 }
        return ((r.dailyMinutes ?: 0) + extra - usedMinutes).coerceAtLeast(0)
    }

    fun unlockedUntil(rules: DeviceRulesData, nowMs: Long): Long? =
        rules.grants.filter { it.kind == GrantKind.UNLOCK_UNTIL && (it.until ?: 0) > nowMs }.maxOfOrNull { it.until!! }

    fun appUnlockedUntil(rules: DeviceRulesData, pkg: String, nowMs: Long): Long? =
        rules.grants.filter { it.kind == GrantKind.APP_UNTIL && it.pkg == pkg && (it.until ?: 0) > nowMs }.maxOfOrNull { it.until!! }

    /**
     * Darf [pkg] jetzt laufen? [usedTotal]: Bildschirmzeit heute (ohne „Immer erlaubt“-Apps), [usedApp]: Nutzung dieser App heute.
     * [pkg] = null prüft nur das Gerät (gesperrt, Sperrzeit, Zeit aufgebraucht).
     */
    fun decide(rules: DeviceRulesData?, pkg: String?, now: LocalDateTime, nowMs: Long, usedTotal: Int, usedApp: Int = 0): Decision {
        if (rules == null) return Decision(true)
        val app = pkg?.let { p -> rules.apps.firstOrNull { it.pkg == p } }
        // 0.14.6: „Immer erlaubt“ gilt auch bei Bildschirmsperre, Sperrzeit und „Gesperrt“ (von den Eltern festgelegt)
        if (app?.mode == AppMode.ALWAYS) return Decision(true)
        if (rules.screenLocked) return Decision(false, Reason.SCREEN_LOCKED)
        if (!rules.enabled) return Decision(true)
        if (unlockedUntil(rules, nowMs) != null) return Decision(true)
        if (pkg != null && appUnlockedUntil(rules, pkg, nowMs) != null) return Decision(true)
        if (rules.locked) return Decision(false, Reason.LOCKED)
        activeWindow(rules, now)?.let { return Decision(false, Reason.BLOCKED_TIME, window = it) }
        if (app?.pinLocked == true) return Decision(false, Reason.APP_PIN)
        if (app?.mode == AppMode.BLOCKED) return Decision(false, Reason.APP_BLOCKED)
        if (pkg != null && app == null && rules.newAppsBlocked) return Decision(false, Reason.NEW_APP)
        val date = now.toLocalDate()
        val total = remaining(rules, date, usedTotal)
        if (total != null && total <= 0) return Decision(false, Reason.DAILY_LIMIT, 0)
        val appRem = pkg?.let { appRemaining(rules, it, date, usedApp) }
        if (appRem != null && appRem <= 0) return Decision(false, Reason.APP_LIMIT, 0)
        val rem = listOfNotNull(total, appRem).minOrNull()
        return Decision(true, remainingMinutes = rem)
    }

    /** Abgelaufene Freigaben entfernen (Tages-Freigaben älter als gestern, abgelaufene Zeit-Freigaben). */
    fun prune(rules: DeviceRulesData, today: LocalDate, nowMs: Long): DeviceRulesData = rules.copy(
        grants = rules.grants.filter { g ->
            when (g.kind) {
                GrantKind.EXTRA_MINUTES, GrantKind.APP_MINUTES -> g.date != null && runCatching { !LocalDate.parse(g.date).isBefore(today.minusDays(1)) }.getOrDefault(false)
                GrantKind.UNLOCK_UNTIL, GrantKind.APP_UNTIL -> (g.until ?: 0) > nowMs
            }
        }.takeLast(100),
    )

    /** Freigegebene Anfrage auf die Regeln anwenden. [minutes] = 0 bei einer App heißt: dauerhaft erlauben. */
    fun applyRequest(rules: DeviceRulesData, req: GuardRequestData, minutes: Int, by: String, today: LocalDate, nowMs: Long): DeviceRulesData {
        val m = minutes.coerceIn(0, 24 * 60)
        val base = prune(rules, today, nowMs)
        return when (req.kind) {
            GuardRequestKind.MORE_TIME -> base.copy(grants = base.grants + Grant(GrantKind.EXTRA_MINUTES, date = today.toString(), minutes = m.coerceAtLeast(1), by = by, at = nowMs))
            GuardRequestKind.UNLOCK -> base.copy(screenLocked = false, grants = base.grants + Grant(GrantKind.UNLOCK_UNTIL, until = nowMs + m.coerceAtLeast(1) * 60_000L, by = by, at = nowMs))
            GuardRequestKind.APP -> {
                val pkg = req.pkg ?: return base
                if (m == 0) {
                    // Dauerhaft erlauben: Regel auf „Erlaubt“ setzen bzw. anlegen
                    val apps = if (base.apps.any { it.pkg == pkg }) base.apps.map { if (it.pkg == pkg) it.copy(mode = AppMode.ALLOWED) else it }
                    else base.apps + AppRule(pkg, req.appLabel, AppMode.ALLOWED)
                    base.copy(apps = apps)
                } else {
                    val existing = base.apps.firstOrNull { it.pkg == pkg }
                    // Zeitlimit-App: zusätzliche Minuten; gesperrte/neue App: für die Minuten freigeben
                    if (existing?.mode == AppMode.LIMITED) base.copy(grants = base.grants + Grant(GrantKind.APP_MINUTES, date = today.toString(), pkg = pkg, minutes = m, by = by, at = nowMs))
                    else base.copy(grants = base.grants + Grant(GrantKind.APP_UNTIL, pkg = pkg, until = nowMs + m * 60_000L, by = by, at = nowMs))
                }
            }
        }
    }

    /** Freigabe mit Eltern-PIN am Kindgerät: alles oder nur eine App. */
    fun pinUnlock(rules: DeviceRulesData, pkg: String?, minutes: Int, today: LocalDate, nowMs: Long): DeviceRulesData {
        val base = prune(rules, today, nowMs)
        // Bildschirmsperre: die PIN hebt sie ganz auf (keine befristete Freigabe nötig)
        if (base.screenLocked) return base.copy(screenLocked = false)
        val until = nowMs + minutes.coerceIn(1, 24 * 60) * 60_000L
        val g = if (pkg != null) Grant(GrantKind.APP_UNTIL, pkg = pkg, until = until, by = "PIN", at = nowMs)
        else Grant(GrantKind.UNLOCK_UNTIL, until = until, by = "PIN", at = nowMs)
        return base.copy(grants = base.grants + g)
    }

    // ---------------- Eltern-PIN ----------------

    fun validPin(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }

    fun newSalt(): String = Base64.getEncoder().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })

    fun hashPin(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(salt), 120_000, 256)
        return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
    }

    fun checkPin(pin: String, settings: GuardSettingsData?): Boolean {
        val hash = settings?.pinHash ?: return false
        val salt = settings.pinSalt ?: return false
        if (!validPin(pin)) return false
        return java.security.MessageDigest.isEqual(hashPin(pin, salt).toByteArray(), hash.toByteArray())
    }

    // ---------------- Anzeige ----------------

    fun minutesText(m: Int?): String = when {
        m == null -> "unbegrenzt"
        m < 60 -> "$m Min."
        m % 60 == 0 -> "${m / 60} Std."
        else -> "${m / 60} Std. ${m % 60} Min."
    }

    fun dayName(d: Int): String = DayOfWeek.of(d).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.GERMANY)

    /** Standard-Sperrzeiten zum schnellen Hinzufügen. */
    val PRESETS = listOf(
        TimeWindow("20:00", "07:00", (1..7).toList(), "Schlafenszeit"),
        TimeWindow("08:00", "13:00", (1..5).toList(), "Schule"),
        TimeWindow("12:00", "13:00", (1..7).toList(), "Essenszeit"),
    )
}
