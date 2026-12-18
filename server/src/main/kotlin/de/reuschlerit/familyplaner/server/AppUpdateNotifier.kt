package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.NotificationKind
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

/**
 * Push bei neuer App-Version (0.14.0): Liegt im APK-Ordner des Servers eine neuere Version als die zuletzt gemeldete
 * (nach `familyplaner-update` bzw. `familyplaner-apk`), bekommen alle Mitglieder aller Familien eine Benachrichtigung.
 * Die App zeigt sie nur an, wenn die eigene Version älter ist (sie prüft beim Empfang selbst nach).
 */
class AppUpdateNotifier(
    private val db: Db,
    private val family: FamilyService,
    private val notifications: NotificationService,
    private val updates: UpdateService,
) {
    /** Gemeldete Version; beim Start und danach jede Minute prüfen. Liefert die Zahl der benachrichtigten Mitglieder. */
    fun check(): Int {
        val info = updates.info() ?: return 0
        val last = db.tx { Settings.selectAll().where { Settings.key eq KEY }.singleOrNull()?.get(Settings.value)?.toIntOrNull() }
        if (last != null && info.versionCode <= last) return 0
        db.tx {
            val exists = Settings.selectAll().where { Settings.key eq KEY }.any()
            if (exists) Settings.update({ Settings.key eq KEY }) { it[value] = info.versionCode.toString() }
            else Settings.insert { it[key] = KEY; it[value] = info.versionCode.toString() }
        }
        val text = info.notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?.let { "$it – jetzt in der App herunterladen." } ?: "Unter „Mehr“ oder auf „Heute“ herunterladen und installieren."
        var n = 0
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            val recipients = family.activeMembers(familyId).map { NotificationService.Recipient(it.first, it.second) }
            n += notifications.emit(
                familyId, recipients, NotificationKind.APP_UPDATE,
                "Neue Familyplaner-Version ${info.versionName}", text, "familyplaner://open/update/${info.versionCode}",
                groupKey = "app_update:${info.versionCode}",
            )
        }
        return n
    }

    companion object { const val KEY = "app_update_notified_code" }
}
