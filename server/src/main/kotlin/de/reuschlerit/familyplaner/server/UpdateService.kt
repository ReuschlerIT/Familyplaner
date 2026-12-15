package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.AppUpdateInfo
import de.reuschlerit.familyplaner.shared.FamilyJson
import java.io.File

/**
 * App-Update über den eigenen Server: Im Ordner `<FP_DATA_DIR>/apk` liegen `app.apk` und `info.json`
 * (Version, versionCode, Hinweise). Abgelegt werden beide mit `familyplaner-apk` (deploy/native/apk.sh).
 * Die App fragt regelmäßig nach und bietet das Update zum Herunterladen an.
 */
class UpdateService(dataDir: File) {
    private val dir = File(dataDir, "apk")
    val apkFile: File get() = File(dir, "app.apk")

    fun info(): AppUpdateInfo? {
        val json = File(dir, "info.json")
        if (!json.isFile || !apkFile.isFile) return null
        val i = runCatching { FamilyJson.decodeFromString(AppUpdateInfo.serializer(), json.readText()) }.getOrNull() ?: return null
        return i.copy(size = apkFile.length())
    }
}
