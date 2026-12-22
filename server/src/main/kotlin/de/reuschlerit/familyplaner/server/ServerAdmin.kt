package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.ServerUpdateState
import kotlinx.coroutines.delay
import java.io.File
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// ============================================================================
// 0.19.0: Auslastung (CPU, RAM) und Server-Update aus der App.
//
// Das Update läuft NICHT im Server-Prozess (der hat absichtlich keine Root-Rechte). Der Server legt nur
// eine Auftragsdatei „update-request“ (Inhalt „media“ oder „nomedia“) in seinen Datenordner. Eine
// systemd-Pfad-Einheit (familyplaner-update-app.path, von install.sh/update.sh eingerichtet) startet dann
// als root „familyplaner-update --media|--nomedia“ und schreibt Zustand und Protokoll in einen Ordner,
// den der Server nur lesen kann (/var/lib/familyplaner-update).
// ============================================================================

/** Auslastung aus /proc (nur Linux). Alle Werte sind null, wenn sie nicht lesbar sind. */
class SystemMonitor(private val proc: File = File("/proc")) {
    data class Snapshot(
        val cpuPercent: Double?, val cores: Int, val load1: Double?,
        val memUsed: Long?, val memTotal: Long?, val processMem: Long?,
    )

    @Volatile private var last: Pair<Long, SystemStats.Cpu>? = null

    suspend fun snapshot(now: Long = System.currentTimeMillis()): Snapshot {
        val cpu = cpuPercent(now)
        val mem = read("meminfo")?.let { SystemStats.parseMem(it) }
        val load = read("loadavg")?.let { SystemStats.parseLoad(it) }
        val rt = Runtime.getRuntime()
        val heap = rt.totalMemory() - rt.freeMemory()
        val nonHeap = runCatching { ManagementFactory.getMemoryMXBean().nonHeapMemoryUsage.used }.getOrDefault(0L)
        val rss = read("self/status")?.let { SystemStats.parseRss(it) }
        return Snapshot(cpu, rt.availableProcessors(), load, mem?.first, mem?.second, rss ?: (heap + nonHeap))
    }

    private suspend fun cpuPercent(now: Long): Double? {
        val first = sample() ?: return null
        val prev = last
        // Vorherige Messung nutzen, wenn sie aussagekräftig ist (0,5 s bis 10 min alt) – sonst kurz nachmessen
        val base = if (prev != null && now - prev.first in 500..600_000) prev.second else {
            delay(400)
            val second = sample() ?: return null
            last = now to second
            return SystemStats.cpuPercent(first, second)
        }
        last = now to first
        return SystemStats.cpuPercent(base, first)
    }

    private fun sample(): SystemStats.Cpu? = read("stat")?.lineSequence()?.firstOrNull { it.startsWith("cpu ") }?.let { SystemStats.parseCpu(it) }

    private fun read(name: String): String? = runCatching { File(proc, name).takeIf { it.canRead() }?.readText() }.getOrNull()
}

object SystemStats {
    data class Cpu(val idle: Long, val total: Long)

    /** „cpu  user nice system idle iowait irq softirq steal …“ */
    fun parseCpu(line: String): Cpu? {
        val v = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        val idle = v[3] + (v.getOrNull(4) ?: 0) // idle + iowait
        val total = v.take(8).sum()
        return Cpu(idle, total)
    }

    fun cpuPercent(a: Cpu, b: Cpu): Double? {
        val total = b.total - a.total
        if (total <= 0) return null
        val busy = total - (b.idle - a.idle)
        return (busy * 100.0 / total).coerceIn(0.0, 100.0)
    }

    /** Belegt (Gesamt − verfügbar) und Gesamt in Bytes. */
    fun parseMem(meminfo: String): Pair<Long, Long>? {
        fun kb(key: String) = Regex("^$key:\\s+(\\d+)", RegexOption.MULTILINE).find(meminfo)?.groupValues?.get(1)?.toLongOrNull()
        val total = kb("MemTotal") ?: return null
        val avail = kb("MemAvailable") ?: ((kb("MemFree") ?: 0) + (kb("Buffers") ?: 0) + (kb("Cached") ?: 0))
        return ((total - avail).coerceAtLeast(0) * 1024) to total * 1024
    }

    fun parseLoad(loadavg: String): Double? = loadavg.trim().split(' ').firstOrNull()?.toDoubleOrNull()

    fun parseRss(status: String): Long? = Regex("^VmRSS:\\s+(\\d+)", RegexOption.MULTILINE).find(status)?.groupValues?.get(1)?.toLongOrNull()?.times(1024)
}

/** Auftrag und Zustand des Server-Updates aus der App. */
class ServerUpdater(
    /** Hier legt der Server den Auftrag ab (Datenordner, schreibbar). */
    private val requestFile: File,
    /** Hier schreibt das Root-Skript Zustand und Protokoll (für den Server nur lesbar). */
    private val statusDir: File,
) {
    /** Auf dem Server eingerichtet? (install.sh/update.sh legen „ready“ an.) */
    val available: Boolean get() = File(statusDir, "ready").exists()

    fun state(): ServerUpdateState? {
        if (!available) return null
        val kv = runCatching { File(statusDir, "state").readLines() }.getOrDefault(emptyList())
            .mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
        val log = runCatching { File(statusDir, "log").readLines() }.getOrDefault(emptyList()).takeLast(40).map { it.take(300) }
        val rc = kv["rc"]?.toIntOrNull()
        return ServerUpdateState(
            running = kv["running"] == "1",
            requested = requestFile.exists(),
            startedAt = kv["started"]?.toLongOrNull()?.times(1000),
            finishedAt = kv["finished"]?.toLongOrNull()?.times(1000),
            ok = if (kv["running"] == "1" || rc == null) null else rc == 0,
            media = kv["media"]?.let { it == "1" },
            log = log,
        )
    }

    /** Legt den Auftrag ab. Liefert einen Fehlertext, wenn das gerade nicht geht. */
    fun request(media: Boolean): String? {
        if (!available) return "Das Update aus der App ist auf dem Server noch nicht eingerichtet. Einmal am Server „sudo familyplaner-update“ ausführen."
        val s = state()
        if (s?.running == true || requestFile.exists()) return "Es läuft bereits ein Update."
        val tmp = File(requestFile.parentFile, requestFile.name + ".tmp")
        tmp.writeText(if (media) "media\n" else "nomedia\n")
        Files.move(tmp.toPath(), requestFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        return null
    }
}
