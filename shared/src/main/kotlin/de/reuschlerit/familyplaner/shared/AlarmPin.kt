package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN zum Beenden eines laufenden SOS-Alarms (nach 5 Sekunden). Legen nur Eltern fest; gespeichert wird
 * nur ein Hash, damit das Kinderhandy die PIN auch ohne Internet prüfen kann.
 */
@Serializable
data class AlarmPinData(val salt: String, val hash: String, val iterations: Int = 120_000) {
    fun matches(pin: String): Boolean = AlarmPins.hash(pin, salt, iterations) == hash

    companion object {
        val ID: String = java.util.UUID.nameUUIDFromBytes("alarm_pin".toByteArray()).toString()
    }
}

object AlarmPins {
    fun valid(pin: String) = pin.length == 4 && pin.all { it.isDigit() }

    fun create(pin: String): AlarmPinData {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val s = Base64.getEncoder().encodeToString(salt)
        return AlarmPinData(s, hash(pin, s, 120_000), 120_000)
    }

    fun hash(pin: String, salt: String, iterations: Int): String {
        val spec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(salt), iterations, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(key)
    }
}
