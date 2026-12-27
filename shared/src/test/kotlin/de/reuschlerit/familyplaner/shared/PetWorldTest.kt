package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class PetWorldTest {
    private val day = 24 * 3600 * 1000L
    private val now = 2_000_000_000_000L

    @Test
    fun stagesOverSixMonths() {
        assertEquals(PetStage.BABY, PetWorld.stage(now - 30 * day, now))
        assertEquals(PetStage.TODDLER, PetWorld.stage(now - 40 * day, now))
        assertEquals(PetStage.TEEN, PetWorld.stage(now - 70 * day, now))
        assertEquals(PetStage.ADULT, PetWorld.stage(now - 120 * day, now))
        assertEquals(PetStage.ADULT, PetWorld.stage(now - 182 * day, now))
        assertEquals(PetStage.SENIOR, PetWorld.stage(now - 183 * day, now))
    }

    @Test
    fun farewellOneWeekAfterSixMonths() {
        fun pet(days: Int) = PetWorld.newPet("cat", "Minka", "a", now - days * day)
        assertFalse(PetWorld.farewellDue(pet(189), now)); assertTrue(PetWorld.farewellDue(pet(190), now))
        assertFalse(PetWorld.farewellDue(pet(190).copy(bornAt = 0), now))
        assertNull(PetWorld.farewell(pet(190), "a", setOf("a", "b")))
        // Hybrid: bleibt, bis beide sich verabschiedet haben; Ausgezogene werden nicht abgewartet
        val hy = pet(190).copy(owners = listOf("a", "b"), hybridOf = listOf("cat", "dog"))
        val one = PetWorld.farewell(hy, "a", setOf("a", "b"))!!
        assertEquals(listOf("a"), one.goodbye)
        assertNull(PetWorld.farewell(one, "b", setOf("a", "b"))); assertNull(PetWorld.farewell(hy, "a", setOf("a", "c")))
        assertEquals(listOf("a"), PetWorld.farewell(hy, "a", emptySet())!!.goodbye)
        // Server: nur die eigene Verabschiedung, nicht zu früh, ältere Apps löschen nichts
        assertEquals(listOf("a"), PetWorld.mergeGoodbye(hy, hy.copy(goodbye = listOf("a", "b")), "a", now))
        assertEquals(emptyList(), PetWorld.mergeGoodbye(pet(100), pet(100).copy(goodbye = listOf("a")), "a", now))
        assertEquals(listOf("a"), PetWorld.mergeGoodbye(one, hy, "b", now))
    }

    @Test
    fun careAndDecay() {
        val p = PetWorld.newPet("cat", "Minka", "a", now)
        val later = PetWorld.current(p, now + 10 * 3600_000L)
        assertEquals(65, later.hunger)
        assertTrue(PetWorld.current(p, now + 100 * day).let { it.hunger == 0 && it.energy == 0 })
        val fed = PetWorld.care(later, PetCare.FEED, now + 10 * 3600_000L)!!
        assertEquals(100, fed.hunger)
        val swum = PetWorld.care(p.copy(joy = 50), PetCare.SWIM, now)!!
        assertEquals(75, swum.joy); assertEquals(p.energy - 8, swum.energy)
        assertNull(PetWorld.checkUpdate(p, swum, "a", 0, 0, now)); assertNull(PetWorld.care(p.copy(energy = 5), PetCare.SWIM, now))
        assertNull(PetWorld.care(p, PetCare.TREAT, now, treatsLeft = 0))
        assertEquals(1, PetWorld.care(p, PetCare.TREAT, now, treatsLeft = 2)!!.treatsSpent)
    }

    @Test
    fun sleepRefillsEnergyWithinMinutes() {
        val min = 60_000L
        val tired = PetWorld.newPet("cat", "Minka", "a", now).copy(energy = 30)
        val nap = PetWorld.care(tired, PetCare.SLEEP, now)!!
        assertEquals(now + 4 * min, nap.sleepUntil); assertEquals(30, nap.energy)
        assertNull(PetWorld.checkUpdate(tired, nap, "a", 0, 0, now))
        assertEquals("bad_time", PetWorld.checkUpdate(tired, nap.copy(sleepUntil = now + 60 * min), "a", 0, 0, now))
        val half = PetWorld.current(nap, now + 2 * min)
        assertEquals(70, half.energy); assertTrue(half.asleep(now + 2 * min))
        // Zwischenstand verändert das Ergebnis nicht
        assertEquals(100, PetWorld.current(half, now + 4 * min).energy)
        val woken = PetWorld.care(nap, PetCare.WAKE, now + 2 * min)!!
        assertEquals(70, woken.energy); assertFalse(woken.asleep(now + 2 * min))
        // Ausgeschlafen: danach sinkt die Energie wie immer
        val later = PetWorld.current(nap, now + 4 * min + 10 * 3600_000L)
        assertEquals(85, later.energy); assertEquals(0L, later.sleepUntil)
        // Lieblingsfutter macht zusätzlich Spaß
        val fav = PetWorld.care(tired.copy(joy = 50), PetCare.FEED, now, favorite = true)!!
        assertEquals(60, fav.joy)
    }

    @Test
    fun speciesOnlyOncePerFamily() {
        val family = listOf(PetWorld.newPet("cat", "Minka", "a", now))
        assertEquals("species_taken", PetWorld.checkCreate(PetWorld.newPet("cat", "Mimi", "b", now), "b", family))
        assertEquals("already_has_pet", PetWorld.checkCreate(PetWorld.newPet("dog", "Bruno", "a", now), "a", family))
        assertEquals("not_owner", PetWorld.checkCreate(PetWorld.newPet("dog", "Bruno", "a", now), "b", family))
        assertNull(PetWorld.checkCreate(PetWorld.newPet("dog", "Bruno", "b", now), "b", family))
    }

    @Test
    fun onlyOwnersCare() {
        val p = PetWorld.newPet("cat", "Minka", "a", now)
        val fed = PetWorld.care(p, PetCare.FEED, now + 1000)!!
        assertEquals("not_owner", PetWorld.checkUpdate(p, fed, "b", 10, 0, now + 1000))
        assertNull(PetWorld.checkUpdate(p, fed, "a", 0, 0, now + 1000))
        assertEquals("bad_change", PetWorld.checkUpdate(p, fed.copy(species = "dog"), "a", 0, 0, now))
        val treat = PetWorld.care(p, PetCare.TREAT, now, 1)!!
        assertEquals("no_treats", PetWorld.checkUpdate(p, treat, "a", 0, 0, now))
        assertNull(PetWorld.checkUpdate(p, treat, "a", 2, 0, now))
    }

    @Test
    fun heartsAndHybrids() {
        val a = PetWorld.newPet("cat", "Minka", "m1", now - 120 * day)
        val b = PetWorld.newPet("dog", "Bruno", "m2", now - 150 * day)
        val id = PetWorld.relId("p1", "p2")
        assertEquals(id, PetWorld.relId("p2", "p1"))
        val r = PetWorld.relation("p2", "p1", 5)
        assertNull(PetWorld.checkRelation(id, null, r, setOf("p2"), setOf("p1", "p2")))
        assertEquals("not_owner", PetWorld.checkRelation(id, null, r, setOf("p3"), setOf("p1", "p2")))
        assertEquals("bad_hearts", PetWorld.checkRelation(id, r, r.copy(hearts = 20), setOf("p1"), setOf("p1", "p2")))
        assertNotNull(PetWorld.hybridProblem(a, b, 70, now))
        assertNull(PetWorld.hybridProblem(a, b, 85, now))
        val baby = PetData(species = "dog", name = PetWorld.hybridName("cat", "dog"), owners = listOf("m1", "m2"), hybridOf = listOf("cat", "dog"), parents = listOf("p1", "p2"))
        assertNull(PetWorld.checkHybrid(baby, "m2", a, b, 85, true, now))
        assertEquals("no_request", PetWorld.checkHybrid(baby, "m2", a, b, 85, false, now))
        assertEquals("not_owner", PetWorld.checkHybrid(baby, "m1", a, b, 85, true, now))
        assertNull(PetWorld.checkCreate(PetWorld.newPet("duck", "Quak", "m3", now), "m3", listOf(a, b, baby)))
    }

    @Test
    fun weeklyQuestCountsOnlyOwnShare() {
        val week = PetQuests.weekKey(now)
        val id = PetQuests.questId("fam", week)
        val q = PetQuests.newQuest(week)
        assertEquals(PetQuests.kindFor(week).goal, q.goal)
        val (m1, e1) = PetQuests.merge(id, "fam", null, q.copy(counts = mapOf("m1" to 2)), "m1", now)
        assertNull(e1); assertEquals(2, m1!!.total)
        // m2 schickt einen veralteten Stand ohne m1 – m1 bleibt erhalten
        val (m2, _) = PetQuests.merge(id, "fam", m1, q.copy(counts = mapOf("m2" to 1)), "m2", now)
        assertEquals(mapOf("m1" to 2, "m2" to 1), m2!!.counts)
        assertEquals("bad_count", PetQuests.merge(id, "fam", m2, q.copy(counts = mapOf("m2" to 9)), "m2", now).second)
        assertEquals("bad_count", PetQuests.merge(id, "fam", m2, q.copy(counts = mapOf("m1" to 1)), "m1", now).second)
        assertEquals("bad_id", PetQuests.merge(PetQuests.questId("other", week), "fam", null, q, "m1", now).second)
        assertEquals("bad_week", PetQuests.merge(PetQuests.questId("fam", "2020-W01"), "fam", null, PetQuests.newQuest("2020-W01"), "m1", now).second)
        assertEquals(2 * 2 + 3, PetWorld.treatsEarned(2, 1))
        assertEquals(5, PetWorld.treatsLeft(2, 2, 1))
    }

    @Test
    fun photosAreSmallAndOnlyCaptionEditable() {
        val img = "data:image/jpeg;base64,AAAA"
        val p = PetPhotoData("p1", img, "Erster Tag", now, "m1")
        assertNull(PetQuests.checkPhoto(null, p, "m1", setOf("p1"), 0))
        assertEquals("bad_pet", PetQuests.checkPhoto(null, p.copy(pet = "x"), "m1", setOf("p1"), 0))
        assertEquals("bad_image", PetQuests.checkPhoto(null, p.copy(img = "data:image/png;base64,AA"), "m1", setOf("p1"), 0))
        assertEquals("bad_image", PetQuests.checkPhoto(null, p.copy(img = img + "A".repeat(PetQuests.MAX_PHOTO_CHARS)), "m1", setOf("p1"), 0))
        assertEquals("too_many", PetQuests.checkPhoto(null, p, "m1", setOf("p1"), PetQuests.MAX_PHOTOS))
        assertNull(PetQuests.checkPhoto(p, p.copy(caption = "Neu"), "m1", setOf("p1"), 0))
        assertEquals("bad_change", PetQuests.checkPhoto(p, p.copy(caption = "Neu"), "m2", setOf("p1"), 0))
    }
}
