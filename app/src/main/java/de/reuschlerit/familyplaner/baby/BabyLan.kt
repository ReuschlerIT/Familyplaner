package de.reuschlerit.familyplaner.baby

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import de.reuschlerit.familyplaner.shared.BabyPairing
import de.reuschlerit.familyplaner.shared.BabyPipe
import de.reuschlerit.familyplaner.shared.Babyfon
import de.reuschlerit.familyplaner.shared.PairLink
import de.reuschlerit.familyplaner.shared.StreamPipe
import java.net.*
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Direkter Weg im selben WLAN – auch wenn der Router kein Internet hat oder eines der Handys einen Hotspot aufmacht.
 * Hat ein WLAN kein Internet, leitet Android normale Verbindungen über mobile Daten. Deshalb werden die Verbindungen hier
 * ausdrücklich an das WLAN gebunden.
 */
class BabyLan(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val nets = CopyOnWriteArraySet<Network>()
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val multicast = context.applicationContext.getSystemService(WifiManager::class.java).createMulticastLock("familyplaner:babyfon").apply { setReferenceCounted(false) }
    @Volatile private var server: ServerSocket? = null
    @Volatile private var udp: DatagramSocket? = null

    @Synchronized fun start() {
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { nets += network }
            override fun onLost(network: Network) { nets -= network }
        }
        // Hält das WLAN auch dann, wenn es kein Internet hat
        runCatching { cm.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb); callback = cb }
        runCatching { multicast.acquire() }
    }

    @Synchronized fun stop() {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
        nets.clear()
        runCatching { multicast.release() }
        runCatching { server?.close() }; server = null
        runCatching { udp?.close() }; udp = null
    }

    // ---------------- Babygerät ----------------

    /** Öffnet den Eingang und liefert seinen Port. */
    fun listen(): Int {
        val s = runCatching { ServerSocket(Babyfon.PORT) }.getOrElse { ServerSocket(0) }
        server = s
        return s.localPort
    }

    /** Wartet auf das nächste Elterngerät (blockiert); null = Eingang geschlossen. */
    fun accept(): BabyPipe? = runCatching { server?.accept()?.let { pipe(it) } }.getOrNull()

    /** Beantwortet „Wo ist mein Babygerät?“ (blockiert bis [stop]). */
    fun answerQuestions(pairing: BabyPairing, port: Int) {
        val s = runCatching { DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(Babyfon.PORT)) } }.getOrNull() ?: return
        udp = s
        val buf = ByteArray(200)
        while (!s.isClosed) {
            val packet = DatagramPacket(buf, buf.size)
            if (runCatching { s.receive(packet) }.isFailure) { if (s.isClosed) break; Thread.sleep(500); continue }
            if (String(packet.data, 0, packet.length) != Babyfon.question(pairing)) continue
            val text = Babyfon.answer(pairing, port).toByteArray()
            val reply = DatagramPacket(text, text.size, packet.socketAddress)
            runCatching { s.send(reply) }
            nets.forEach { n -> runCatching { DatagramSocket().use { o -> n.bindSocket(o); o.send(reply) } } }
        }
    }

    // ---------------- Elterngerät ----------------

    /** Sucht das Babygerät und verbindet sich (blockiert höchstens einige Sekunden). */
    fun connect(pairing: BabyPairing, ips: List<String>, port: Int): BabyPipe? {
        for (net in nets.toList<Network?>() + null) {
            val found = runCatching { ask(net, pairing, ips) }.getOrNull()
            val targets = (listOfNotNull(found) + ips.filter { port > 0 && it != found?.first }.map { it to port })
            for ((ip, p) in targets) {
                val s = net?.let { runCatching { it.socketFactory.createSocket() }.getOrNull() } ?: Socket()
                try { s.connect(InetSocketAddress(ip, p), 1_500); return pipe(s) } catch (_: Exception) { runCatching { s.close() } }
            }
        }
        return null
    }

    private fun ask(net: Network?, pairing: BabyPairing, ips: List<String>): Pair<String, Int>? = DatagramSocket().use { s ->
        net?.bindSocket(s)
        s.broadcast = true
        s.soTimeout = 400
        val q = Babyfon.question(pairing).toByteArray()
        val broadcast = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }.filter { it.address is Inet4Address && PairLink.isLocal(it.address.hostAddress ?: "") }.mapNotNull { it.broadcast?.hostAddress }
        val buf = ByteArray(200)
        repeat(2) {
            (broadcast + ips).distinct().forEach { runCatching { s.send(DatagramPacket(q, q.size, InetAddress.getByName(it), Babyfon.PORT)) } }
            val until = System.currentTimeMillis() + 700
            while (System.currentTimeMillis() < until) {
                val a = DatagramPacket(buf, buf.size)
                if (runCatching { s.receive(a) }.isFailure) continue
                val ip = a.address.hostAddress ?: continue
                val p = Babyfon.portFrom(pairing, String(a.data, 0, a.length)) ?: continue
                if (PairLink.isLocal(ip)) return@use ip to p
            }
        }
        null
    }

    private fun pipe(s: Socket): BabyPipe {
        s.tcpNoDelay = true
        s.keepAlive = true
        return StreamPipe(s.getInputStream(), s.getOutputStream()) { s.close() }
    }
}
