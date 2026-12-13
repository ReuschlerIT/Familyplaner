package de.reuschlerit.familyplaner.shared

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

class CycleTest {
    private fun p(start: String, days: Int = 5) = CyclePeriodData(start, days)
    private fun d(s: String): LocalDate = LocalDate.parse(s)

    // Erfundene Beispieldaten: Zyklen 25, 25, 23, 24 Tage
    private val periods = listOf(p("2026-08-20"), p("2026-09-14", 5), p("2026-10-09", 6), p("2026-11-01", 5), p("2026-11-25", 5))

    @Test
    fun averagesAndPrediction() {
        val st = Cycles.stats(periods)
        assertEquals(24, st.avgCycle) // (25+25+23+24)/4 = 24,25
        assertEquals(5, st.avgPeriod) // 5,2 → 5
        val today = Cycles.today(periods, CycleSettingsData(), d("2026-12-13"))
        assertEquals(19, today.cycleDay)
        assertEquals(d("2026-12-19"), today.next!!.periodStart)
        assertEquals(6, today.daysUntilPeriod)
        assertEquals(FertilityChance.LOW, today.chance)
        // Eisprung im laufenden Zyklus: 14 Tage vor der nächsten Periode
        val kinds = Cycles.dayKinds(periods, CycleSettingsData(), d("2026-12-13"), d("2026-12-01"), d("2026-12-31"))
        assertEquals(CycleDayKind.OVULATION, kinds[d("2026-12-05")])
        assertEquals(CycleDayKind.FERTILE, kinds[d("2026-12-01")])
        assertEquals(CycleDayKind.PREDICTED_PERIOD, kinds[d("2026-12-19")])
        assertEquals(CycleDayKind.PREDICTED_PERIOD, kinds[d("2026-12-23")])
        assertNull(kinds[d("2026-12-15")])
        // Nächster Zyklus: fruchtbar ab 24.12., Eisprung 29.12.
        assertEquals(CycleDayKind.FERTILE, kinds[d("2026-12-24")])
        assertEquals(CycleDayKind.OVULATION, kinds[d("2026-12-29")])
        // Ohne Fruchtbarkeitsanzeige keine fruchtbaren Tage
        val plain = Cycles.dayKinds(periods, CycleSettingsData(showFertility = false), d("2026-12-13"), d("2026-12-01"), d("2026-12-31"))
        assertNull(plain[d("2026-12-05")])
    }

    @Test
    fun overdueAndHistory() {
        val t = Cycles.today(periods, CycleSettingsData(), d("2026-12-22"))
        assertEquals(-3, t.daysUntilPeriod)
        assertEquals(CycleDayKind.PREDICTED_PERIOD, t.kind)
        val h = Cycles.history(periods, CycleSettingsData(), d("2026-12-13"))
        assertEquals(d("2026-11-25"), h.first().start)
        assertNull(h.first().end)
        assertEquals(19, h.first().length)
        assertEquals(24, h[1].length)
    }

    @Test
    fun editPeriodDays() {
        val (old, longer) = Cycles.addPeriodDay(periods, d("2026-11-30"), 5)
        assertEquals("2026-11-25", old); assertEquals(6, longer.days)
        val (old2, earlier) = Cycles.addPeriodDay(periods, d("2026-11-23"), 5)
        assertEquals("2026-11-25", old2); assertEquals("2026-11-23", earlier.start); assertEquals(7, earlier.days)
        val (none, fresh) = Cycles.addPeriodDay(periods, d("2026-12-19"), 5)
        assertNull(none); assertEquals(5, fresh.days)
        assertEquals("2026-11-25" to p("2026-11-25", 2), Cycles.removePeriodDay(periods, d("2026-11-27")))
        assertEquals("2026-11-25" to p("2026-11-26", 4), Cycles.removePeriodDay(periods, d("2026-11-25")))
        assertNull(Cycles.removePeriodDay(periods, d("2026-12-01")))
    }

    @Test
    fun importPeriodCalendarBackup() {
        // Aufbau wie die .pc-Sicherung: Java-Objektstrom → ZIP → verschleiertes JSON
        val periodJson = """[{"start":0,"period":4,"cycle":25,"pregnancy":false,"date_str":"2026-10-01"},""" +
            """{"start":0,"period":5,"cycle":24,"pregnancy":false,"date_str":"2026-10-26"}]"""
        val noteJson = """[{"date":0,"temperature":36.7,"weight":0,"intimate":true,"condom_int":-1,"note":"Test 💡","date_str":"2026-10-12","ovulation_test":0}]"""
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z ->
                z.putNextEntry(ZipEntry("1.period")); z.write(Cycles.deobfuscate(periodJson).toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("1.note")); z.write(Cycles.deobfuscate(noteJson).toByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val payload = byteArrayOf(-1, -1, -1, -1, 0, 0, 0, 1, 0, 0, 0, 0) + zip
        val stream = ByteArrayOutputStream()
        stream.write(byteArrayOf(0xAC.toByte(), 0xED.toByte(), 0, 5))
        payload.toList().chunked(1024).forEach { chunk ->
            stream.write(0x7A); stream.write(byteArrayOf(0, 0, (chunk.size shr 8).toByte(), chunk.size.toByte())); stream.write(chunk.toByteArray())
        }
        val r = Cycles.import(stream.toByteArray(), "Mein Kalender.pc")
        assertEquals(listOf(CyclePeriodData("2026-10-01", 5, "pc-backup"), CyclePeriodData("2026-10-26", 6, "pc-backup")), r.periods)
        val day = r.days.single()
        assertEquals("2026-10-12", day.date)
        assertEquals(36.7, day.temperature)
        assertTrue(day.intimate)
        assertEquals("Test 💡", day.note)
    }

    @Test
    fun importCsvAndIcs() {
        val csv = "Datum;Notiz\n01.10.2026;Start\n02.10.2026;\n03.10.2026\n2026-10-27;4\n20.11.2026 - 24.11.2026\n"
        val r = Cycles.import(csv.toByteArray(), "export.csv")
        assertEquals(listOf(CyclePeriodData("2026-10-01", 3, "csv"), CyclePeriodData("2026-10-27", 4, "csv"), CyclePeriodData("2026-11-20", 5, "csv")), r.periods)

        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Periode\r\nDTSTART;VALUE=DATE:20261001\r\nDTEND;VALUE=DATE:20261006\r\nEND:VEVENT\r\n" +
            "BEGIN:VEVENT\r\nSUMMARY:Zahnarzt\r\nDTSTART:20261003T100000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        assertEquals(listOf(CyclePeriodData("2026-10-01", 5, "ics")), Cycles.import(ics.toByteArray(), "x.ics").periods)

        val json = """{"data":[{"date":"2026-10-01","type":"period","flow":"medium"},{"date":"2026-10-02","period":true},{"date":"2026-10-15","mood":"happy"}]}"""
        assertEquals(listOf(CyclePeriodData("2026-10-01", 2, "json")), Cycles.import(json.toByteArray(), "clue.json").periods)
    }

    @Test
    fun stableIds() {
        assertEquals(CyclePeriodData.idFor("m1", "2026-10-01"), CyclePeriodData.idFor("m1", "2026-10-01"))
        assertNotEquals(CyclePeriodData.idFor("m1", "2026-10-01"), CyclePeriodData.idFor("m2", "2026-10-01"))
        assertTrue(CycleSettingsData.idFor("m1").matches(Regex("[0-9a-f-]{36}")))
    }
}
