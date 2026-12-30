package de.reuschlerit.familyplaner.baby

import android.content.Context
import de.reuschlerit.familyplaner.shared.BabyPairing
import java.util.UUID

enum class BabyRole { NONE, BABY, PARENT }

/** Einstellungen des Babyfons auf diesem Gerät (bleiben auf dem Gerät, Sicherung ist abgeschaltet). */
class BabyStore(context: Context) {
    private val p = context.getSharedPreferences("babyfon", Context.MODE_PRIVATE)
    private fun put(key: String, v: Any?) = p.edit().apply {
        when (v) { null -> remove(key); is Boolean -> putBoolean(key, v); is Int -> putInt(key, v); is Long -> putLong(key, v); else -> putString(key, v.toString()) }
    }.apply()

    var role: BabyRole
        get() = runCatching { BabyRole.valueOf(p.getString("role", null) ?: "NONE") }.getOrDefault(BabyRole.NONE)
        set(v) = put("role", v.name)
    var pairing: BabyPairing?
        get() = BabyPairing.parse(p.getString("pairing", null))
        set(v) = put("pairing", v?.toUri())
    /** Schon einmal verbunden (Babygerät: mindestens ein Elterngerät hat den Code gescannt). */
    var paired: Boolean get() = p.getBoolean("paired", false); set(v) = put("paired", v)
    /** Verschmolzen: direkte Wege ohne Internet sind eingeschaltet. */
    var merged: Boolean get() = p.getBoolean("merged", false); set(v) = put("merged", v)
    /** Letzte Adressen des Babygeräts im Heimnetz */
    var ips: List<String> get() = p.getString("ips", "").orEmpty().split(',').filter { it.isNotBlank() }; set(v) = put("ips", v.take(6).joinToString(","))
    /** 0.32.1: Babygerät ohne Anmeldung – Server und Zugang, die ein Elterngerät geschickt hat */
    var server: String? get() = p.getString("server", null); set(v) = put("server", v)
    var ticket: String? get() = p.getString("ticket", null); set(v) = put("ticket", v)
    var port: Int get() = p.getInt("port", 0); set(v) = put("port", v)
    var wifiTested: Boolean get() = p.getBoolean("wifiTested", false); set(v) = put("wifiTested", v)
    var bluetoothTested: Boolean get() = p.getBoolean("btTested", false); set(v) = put("btTested", v)
    var sensitivity: Int get() = p.getInt("sensitivity", 3); set(v) = put("sensitivity", v)
    var autoCamera: Boolean get() = p.getBoolean("autoCamera", true); set(v) = put("autoCamera", v)
    var always: Boolean get() = p.getBoolean("always", false); set(v) = put("always", v)
    var frontCamera: Boolean get() = p.getBoolean("front", false); set(v) = put("front", v)
    /** Elterngerät hört zu (für die Fortsetzung, falls Android die App beendet). */
    var listening: Boolean get() = p.getBoolean("listening", false); set(v) = put("listening", v)
    val id: String get() = p.getString("id", null) ?: UUID.randomUUID().toString().also { put("id", it) }

    /** Kopplung vergessen; die eigenen Vorlieben bleiben. */
    fun forget() = p.edit().apply { listOf("role", "pairing", "paired", "merged", "ips", "port", "wifiTested", "btTested", "listening", "server", "ticket").forEach { remove(it) } }.apply()
}
