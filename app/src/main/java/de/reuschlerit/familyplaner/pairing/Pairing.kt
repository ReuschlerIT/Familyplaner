package de.reuschlerit.familyplaner.pairing

import de.reuschlerit.familyplaner.data.deviceName
import de.reuschlerit.familyplaner.shared.PairLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/** Adressen dieses Geräts im Heimnetz, WLAN und Netzwerkkabel zuerst. */
fun localIps(): List<String> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .sortedBy { n -> when { n.name.startsWith("wlan") -> 0; n.name.startsWith("eth") -> 1; else -> 2 } }
        .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.filter { PairLink.isLocal(it) }.distinct()
}.getOrDefault(emptyList())

/** Eine Zeile lesen, höchstens [max] Zeichen (niemand soll den Speicher füllen können). */
private fun Socket.readShortLine(max: Int = 4_000): String {
    val sb = StringBuilder(); val i = getInputStream()
    while (sb.length < max) { val c = i.read(); if (c < 0 || c == '\n'.code) break; sb.append(c.toChar()) }
    return sb.toString()
}

/**
 * 0.20.0: Gegenstelle am Infoscreen. Wartet, solange der QR-Code zu sehen ist, auf genau eine gültige Einladung.
 * Was nicht mit dem Schlüssel aus dem QR-Code verschlüsselt ist, wird verworfen.
 */
class PairingHost(private val scope: CoroutineScope, private val onInvite: suspend (String) -> String?) {
    private val key = PairLink.newKey()
    private val server = runCatching { ServerSocket(PairLink.PORT) }.getOrElse { ServerSocket(0) }

    fun link(ips: List<String>) = PairLink(ips, server.localPort, key, deviceName())

    fun start() {
        scope.launch(Dispatchers.IO) {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    s.use {
                        it.soTimeout = 5_000
                        val text = PairLink.open(key, it.readShortLine()) ?: return@use
                        // onInvite liefert null bei Erfolg, sonst den Fehlertext für das Elternhandy
                        val answer = onInvite(text)?.let { e -> "ERR $e" } ?: "OK"
                        it.getOutputStream().write((PairLink.seal(key, answer) + "\n").toByteArray())
                    }
                }
            }
        }
    }

    /** Nimmt nichts Neues mehr an; eine laufende Antwort geht noch hinaus. */
    fun stop() { runCatching { server.close() } }
}

object PairingClient {
    /** Einladung an den Infoscreen schicken. null = verbunden, sonst Fehlertext. */
    suspend fun send(link: PairLink, invite: String): String? = withContext(Dispatchers.IO) {
        for (ip in link.ips) {
            val s = Socket()
            try { s.connect(InetSocketAddress(ip, link.port), 4_000) } catch (_: Exception) { runCatching { s.close() }; continue }
            return@withContext runCatching {
                s.use {
                    it.soTimeout = 45_000
                    it.getOutputStream().write((PairLink.seal(link.key, invite) + "\n").toByteArray())
                    val a = PairLink.open(link.key, it.readShortLine()) ?: return@use "Der Infoscreen hat nicht geantwortet. Bitte den QR-Code neu scannen."
                    if (a == "OK") null else a.removePrefix("ERR ")
                }
            }.getOrElse { "Die Verbindung zum Infoscreen ist abgebrochen." }
        }
        "Der Infoscreen ist unter ${link.ips.joinToString(" / ")} nicht erreichbar. Handy und Infoscreen müssen im selben Heimnetz sein (kein Gäste-WLAN, keine mobilen Daten)."
    }
}
