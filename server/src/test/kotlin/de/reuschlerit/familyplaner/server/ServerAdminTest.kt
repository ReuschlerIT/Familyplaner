package de.reuschlerit.familyplaner.server

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerAdminTest {
    @Test
    fun parsesProcFiles() {
        val a = SystemStats.parseCpu("cpu  100 0 100 800 0 0 0 0 0 0")!!
        val b = SystemStats.parseCpu("cpu  200 0 200 900 0 0 0 0 0 0")!!
        assertEquals(1000, a.total)
        assertEquals(200.0 / 300 * 100, SystemStats.cpuPercent(a, b)!!, 0.01)
        assertNull(SystemStats.cpuPercent(a, a))
        val mem = SystemStats.parseMem("MemTotal:        8000000 kB\nMemFree:  1000000 kB\nMemAvailable:    6000000 kB\n")!!
        assertEquals(2_000_000L * 1024, mem.first)
        assertEquals(8_000_000L * 1024, mem.second)
        assertEquals(0.42, SystemStats.parseLoad("0.42 0.30 0.20 1/123 4567")!!, 0.0001)
        assertEquals(51200L * 1024, SystemStats.parseRss("Name:\tjava\nVmRSS:\t   51200 kB\n"))
    }

    @Test
    fun monitorReadsFakeProc() = runBlocking {
        val proc = Files.createTempDirectory("proc").toFile()
        File(proc, "stat").writeText("cpu  100 0 100 800 0 0 0 0\ncpu0 1 1 1 1\n")
        File(proc, "meminfo").writeText("MemTotal: 1000 kB\nMemAvailable: 250 kB\n")
        File(proc, "loadavg").writeText("1.50 1.00 0.50 1/1 1\n")
        val s = SystemMonitor(proc).snapshot()
        assertEquals(750L * 1024, s.memUsed)
        assertEquals(1.5, s.load1)
        assertEquals(0.0, s.cpuPercent) // unveränderte Zähler → keine Last
        assertTrue(s.cores >= 1)
        assertNotNull(s.processMem)
    }

    @Test
    fun updaterWritesRequestAndReadsState() {
        val data = Files.createTempDirectory("data").toFile()
        val status = Files.createTempDirectory("upd").toFile()
        val req = File(data, "update-request")
        val u = ServerUpdater(req, status)
        // Nicht eingerichtet
        File(status, "ready").delete()
        assertFalse(u.available)
        assertNotNull(u.request(true))
        assertFalse(req.exists())
        // Eingerichtet
        File(status, "ready").writeText("")
        assertNull(u.request(false))
        assertEquals("nomedia", req.readText().trim())
        assertNotNull(u.request(true)) // läuft schon (Auftrag liegt)
        req.delete()
        File(status, "state").writeText("running=1\nstarted=100\nfinished=\nrc=\nmedia=1\n")
        File(status, "log").writeText("a\nb\n")
        val running = u.state()!!
        assertTrue(running.running)
        assertNull(running.ok)
        assertEquals(100_000L, running.startedAt)
        assertEquals(listOf("a", "b"), running.log)
        assertNotNull(u.request(true))
        File(status, "state").writeText("running=0\nstarted=100\nfinished=200\nrc=1\nmedia=0\n")
        val failed = u.state()!!
        assertEquals(false, failed.ok)
        assertEquals(false, failed.media)
        assertNull(u.request(true))
    }
}
