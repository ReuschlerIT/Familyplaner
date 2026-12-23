package de.reuschlerit.familyplaner.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.shared.TokenResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class Session(
    val serverUrl: String,
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val memberId: String,
    val familyId: String,
    val deviceId: String,
    /** 0.19.7: Spiele-Tablet – nur die Familienspiele. */
    val gamesOnly: Boolean = false,
)

/** Beitritt wartet auf Bestätigung durch ein Elternteil. */
data class PendingJoin(val serverUrl: String, val pollToken: String, val name: String)

/**
 * Anmeldedaten verschlüsselt im Android-Keystore (EncryptedSharedPreferences).
 * Die Tokens verlassen das Gerät nie außer zum eigenen Server.
 */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "fp_session",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _pending = MutableStateFlow(loadPending())
    val pendingJoin: StateFlow<PendingJoin?> = _pending.asStateFlow()

    var lastSeq: Long
        get() = prefs.getLong("last_seq", 0L)
        set(value) = prefs.edit().putLong("last_seq", value).apply()

    /** Zuletzt bekannte Rechte (Mitglied + Bereiche), um nach Änderungen vollständig neu abzugleichen. */
    var permissionsKey: String?
        get() = prefs.getString("perms_key", null)
        set(value) = prefs.edit().putString("perms_key", value).apply()

    fun save(serverUrl: String, t: TokenResponse) {
        prefs.edit()
            .putString("server", serverUrl)
            .putString("access", t.accessToken)
            .putString("refresh", t.refreshToken)
            .putLong("access_exp", t.accessExpiresAt)
            .putString("member", t.memberId)
            .putString("family", t.familyId)
            .putString("device", t.deviceId)
            .putBoolean("games_only", t.gamesOnly)
            .remove("pending_server").remove("pending_poll").remove("pending_name")
            // Sofort schreiben (commit statt apply): Wird die App direkt danach beendet, wäre sonst
            // noch das alte, inzwischen ungültige Erneuerungs-Token gespeichert.
            .commit()
        _session.value = load()
        _pending.value = null
    }

    fun savePending(p: PendingJoin) {
        prefs.edit().putString("pending_server", p.serverUrl).putString("pending_poll", p.pollToken).putString("pending_name", p.name).apply()
        _pending.value = p
    }

    fun clearPending() {
        prefs.edit().remove("pending_server").remove("pending_poll").remove("pending_name").apply()
        _pending.value = null
    }

    fun clear() {
        prefs.edit().clear().apply()
        _session.value = null
        _pending.value = null
    }

    private fun load(): Session? {
        val server = prefs.getString("server", null) ?: return null
        return Session(
            serverUrl = server,
            accessToken = prefs.getString("access", null) ?: return null,
            refreshToken = prefs.getString("refresh", null) ?: return null,
            accessExpiresAt = prefs.getLong("access_exp", 0),
            memberId = prefs.getString("member", null) ?: return null,
            familyId = prefs.getString("family", null) ?: return null,
            deviceId = prefs.getString("device", null) ?: return null,
            gamesOnly = prefs.getBoolean("games_only", false),
        )
    }

    private fun loadPending(): PendingJoin? {
        val server = prefs.getString("pending_server", null) ?: return null
        val poll = prefs.getString("pending_poll", null) ?: return null
        return PendingJoin(server, poll, prefs.getString("pending_name", "") ?: "")
    }
}
