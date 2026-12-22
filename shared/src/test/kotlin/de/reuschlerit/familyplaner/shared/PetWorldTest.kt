package de.reuschlerit.familyplaner.shared

import kotlin.test.*

class PetWorldTest {
    private val day = 24 * 3600 * 1000L
    private val now = 2_000_000_000_000L

    @Test
    fun stagesOverTenYears() {
        assertEquals(PetStage.BABY, PetWorld.stage(now - 30 * day, now))
        assertEquals(PetStage.TODDLER, PetWorld.stage(now - 120 * day, now))
        assertEquals(PetStage.TEEN, PetWorld.stage(now - 400 * day, now))
        assertEquals(PetStage.ADULT, PetWorld.stage(now - 4 * 365 * day, now))
        assertEquals(PetStage.SENIOR, PetWorld.stage(now - 9 * 365 * day, now))
        assertEquals(PetStage.SENIOR, PetWorld.stage(now - 12 * 365 * day, now))
    }

    @Test
    fun careAndDecay() {
        val p = PetWorld.newPet("cat", "Minka", "a", now)
        val later = PetWorld.current(p, now + 10 * 3600_000L)
        assertEquals(65, later.hunger)
        assertTrue(PetWorld.current(p, now + 100 * day).let { it.hunger == 0 && it.energy == 0 })
        val fed = PetWorld.care(later, PetCare.FEED, now + 10 * 3600_000L)!!
        assertEquals(100, fed.hunger)
        assertNull(PetWorld.care(p, PetCare.TREAT, now, treatsLeft = 0))
        assertEquals(1, PetWorld.care(p, PetCare.TREAT, now, treatsLeft = 2)!!.treatsSpent)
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
        val a = PetWorld.newPet("cat", "Minka", "m1", now - 4 * 365 * day)
        val b = PetWorld.newPet("dog", "Bruno", "m2", now - 5 * 365 * day)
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
}
