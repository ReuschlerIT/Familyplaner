package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.InviteCodes
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object Crypto {
    private val random = SecureRandom()
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val b64d = Base64.getUrlDecoder()

    fun randomToken(bytes: Int = 32): String {
        val buf = ByteArray(bytes)
        random.nextBytes(buf)
        return b64.encodeToString(buf)
    }

    fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    fun inviteCode(): String = buildString {
        repeat(InviteCodes.LENGTH) { append(InviteCodes.ALPHABET[random.nextInt(InviteCodes.ALPHABET.length)]) }
    }

    /** Einrichtungs-Code: 12 Zeichen, gut abtippbar. */
    fun setupCode(): String = buildString {
        repeat(12) { append(InviteCodes.ALPHABET[random.nextInt(InviteCodes.ALPHABET.length)]) }
    }

    // ---- Passwörter mit Argon2id ----
    private const val MEMORY_KB = 65536
    private const val ITERATIONS = 3
    private const val PARALLELISM = 1

    fun hashPassword(password: String): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val hash = argon2(password, salt, MEMORY_KB, ITERATIONS, PARALLELISM)
        return "\$argon2id\$v=19\$m=$MEMORY_KB,t=$ITERATIONS,p=$PARALLELISM\$${b64.encodeToString(salt)}\$${b64.encodeToString(hash)}"
    }

    fun verifyPassword(password: String, encoded: String): Boolean {
        val parts = encoded.split('$')
        if (parts.size != 6 || parts[1] != "argon2id") return false
        val params = parts[3].split(',').associate { it.substringBefore('=') to it.substringAfter('=').toInt() }
        val salt = b64d.decode(parts[4])
        val expected = b64d.decode(parts[5])
        val actual = argon2(password, salt, params.getValue("m"), params.getValue("t"), params.getValue("p"))
        return MessageDigest.isEqual(expected, actual)
    }

    private fun argon2(password: String, salt: ByteArray, memoryKb: Int, iterations: Int, parallelism: Int): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(memoryKb)
            .withIterations(iterations)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build()
        val generator = Argon2BytesGenerator()
        generator.init(params)
        val out = ByteArray(32)
        generator.generateBytes(password.toCharArray(), out)
        return out
    }
}

/**
 * Verschlüsselung sensibler Datensätze in der Datenbank (Abschnitt 13: Karten & Codes, Finanzen, Gesundheit).
 * AES-256-GCM; gespeichert als „enc1:<Base64(IV + Chiffrat)>“. Unverschlüsselte Altdaten werden weiter gelesen.
 * Der Schlüssel kommt aus FP_DATA_KEY (.env) oder – falls nicht gesetzt – aus data/data-key.txt.
 * **Ohne diesen Schlüssel sind die verschlüsselten Daten verloren** (Backup!).
 */
object DataCipher {
    private const val PREFIX = "enc1:"
    @Volatile private var key: javax.crypto.spec.SecretKeySpec? = null
    private val random = SecureRandom()

    fun init(rawKey: ByteArray) {
        require(rawKey.size == 32) { "FP_DATA_KEY muss 32 Bytes (Base64) lang sein." }
        key = javax.crypto.spec.SecretKeySpec(rawKey, "AES")
    }

    val ready: Boolean get() = key != null

    fun encrypt(plain: String): String {
        val k = key ?: error("DataCipher nicht initialisiert")
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, k, javax.crypto.spec.GCMParameterSpec(128, iv))
        return PREFIX + Base64.getEncoder().encodeToString(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    fun decrypt(stored: String): String {
        if (!stored.startsWith(PREFIX)) return stored
        val k = key ?: error("DataCipher nicht initialisiert")
        val raw = Base64.getDecoder().decode(stored.removePrefix(PREFIX))
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, k, javax.crypto.spec.GCMParameterSpec(128, raw, 0, 12))
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }

    fun isEncrypted(stored: String?) = stored?.startsWith(PREFIX) == true

    /** Für die Datenbank: sensible Typen verschlüsseln, alles andere unverändert. */
    fun seal(type: String, json: String?): String? =
        if (json != null && type in de.reuschlerit.familyplaner.shared.RecordTypes.ENCRYPTED && !isEncrypted(json)) encrypt(json) else json
}

/** Inhalt eines Datensatzes, bei Bedarf entschlüsselt. */
fun org.jetbrains.exposed.sql.ResultRow.recordData(): String? = this[Records.data]?.let { DataCipher.decrypt(it) }
