package de.reuschlerit.familyplaner.shared

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 0.20.0: Infoscreen ohne Kamera verbinden. Der Infoscreen zeigt einen QR-Code mit seiner Adresse im Heimnetz und einem
 * Einmalschlüssel. Ein Elternhandy scannt ihn und schickt die Einladung (Server + Code) verschlüsselt direkt dorthin.
 */
data class PairLink(val ips: List<String>, val port: Int, val key: String, val device: String) {
    fun toUri(): String = "familyplaner://pair?ip=${ips.joinToString(",")}&port=$port&key=$key&name=" + java.net.URLEncoder.encode(device, "UTF-8")

    companion object {
        /** Bevorzugter Port, damit er sich in einer Firewall freigeben lässt. */
        const val PORT = 47810
        private val IPV4 = Regex("(\\d{1,3})(\\.\\d{1,3}){3}")

        fun newKey(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })

        fun parse(text: String): PairLink? = runCatching {
            val t = text.trim()
            if (!t.startsWith("familyplaner://pair?")) return null
            val q = t.substringAfter('?').split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            // Nur Adressen im Heimnetz: ein fremder QR-Code soll keine Einladung ins Internet schicken können
            val ips = q["ip"].orEmpty().split(',').filter { isLocal(it) }.take(5)
            val port = q["port"]?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: return null
            val key = q["key"]?.takeIf { Base64.getUrlDecoder().decode(it).size == 16 } ?: return null
            if (ips.isEmpty()) null else PairLink(ips, port, key, q["name"].orEmpty().take(60))
        }.getOrNull()

        fun isLocal(ip: String): Boolean {
            if (!IPV4.matches(ip)) return false
            val p = ip.split('.').map { it.toInt() }
            return p.all { it in 0..255 } && (p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168))
        }

        /** Verschlüsselt und gegen Veränderung geschützt (AES-GCM); Ergebnis passt in eine Zeile. */
        fun seal(key: String, text: String): String {
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(Base64.getUrlDecoder().decode(key), "AES"), GCMParameterSpec(128, iv))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(iv + c.doFinal(text.toByteArray()))
        }

        /** null = falscher Schlüssel oder verändert. */
        fun open(key: String, sealed: String): String? = runCatching {
            val b = Base64.getUrlDecoder().decode(sealed.trim())
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(Base64.getUrlDecoder().decode(key), "AES"), GCMParameterSpec(128, b, 0, 12))
            String(c.doFinal(b, 12, b.size - 12))
        }.getOrNull()
    }
}
