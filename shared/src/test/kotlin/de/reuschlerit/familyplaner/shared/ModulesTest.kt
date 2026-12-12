package de.reuschlerit.familyplaner.shared

import java.time.LocalDate
import kotlin.test.*

class ModulesTest {
    @Test
    fun ingredientsAndAllergies() {
        assertEquals(Ingredient("Mehl", 200.0, "g"), Ingredients.parse("200 g Mehl"))
        assertEquals(Ingredient("Salz", 0.5, "TL"), Ingredients.parse("1/2 TL Salz"))
        assertEquals(Ingredient("Eier", 2.0, null), Ingredients.parse("2 Eier"))
        assertEquals(Ingredient("Milch", 1.5, "l"), Ingredients.parse("1,5 l Milch"))
        assertEquals(Ingredient("Butter", 0.5, "Päckchen"), Ingredients.parse("½ Päckchen Butter"))
        assertEquals(Ingredient("Etwas Pfeffer"), Ingredients.parse("Etwas Pfeffer"))

        val scaled = Meals.scale(listOf(Ingredient("Mehl", 200.0, "g")), 4, 6)
        assertEquals("300 g Mehl", Meals.format(scaled.single()))
        assertEquals("0,5 TL Salz", Meals.format(Ingredient("Salz", 0.5, "TL")))

        val ing = listOf(Ingredient("Haselnüsse"), Ingredient("Sahne"), Ingredient("Eier"), Ingredient("Reis"), Ingredient("Weizenmehl"))
        assertEquals(listOf("Haselnüsse"), Meals.allergyHits(ing, "Nüsse"))
        assertEquals(listOf("Sahne"), Meals.allergyHits(ing, "Laktoseintoleranz"))
        assertEquals(listOf("Eier", "Weizenmehl"), Meals.allergyHits(ing, "Ei, Gluten"))
        assertTrue(Meals.allergyHits(ing, null).isEmpty())

        assertEquals("🍝", Meals.emojiFor("Spaghetti Bolognese"))
        assertEquals("🍕", Meals.emojiFor("Pizza Margherita"))
        assertEquals("🍳", Meals.emojiFor("Rührei mit Speck"))
        assertEquals("🍽️", Meals.emojiFor("Überraschung"))
    }

    @Test
    fun timetableWeeks() {
        val t = TimetableData(
            "lena",
            lessons = listOf(Lesson(4, 0, "Mathe"), Lesson(4, 1, "Sport", week = "A"), Lesson(4, 1, "Musik", week = "B")),
            abWeeks = true, weekAStart = "2026-12-07",
        )
        val thu = LocalDate.of(2026, 12, 10)
        assertEquals("A", Timetables.weekType(t, thu))
        assertEquals("B", Timetables.weekType(t, thu.plusWeeks(1)))
        assertEquals("A", Timetables.weekType(t, thu.minusWeeks(2)))
        assertEquals(listOf("Mathe", "Sport"), Timetables.lessonsOn(t, emptyList(), thu).map { it.lesson.subject })
        val change = TimetableChangeData("lena", thu.plusWeeks(1).toString(), 1, cancelled = true)
        val next = Timetables.lessonsOn(t, listOf(change), thu.plusWeeks(1))
        assertEquals(listOf("Mathe", "Musik"), next.map { it.lesson.subject })
        assertTrue(next[1].change!!.cancelled)
        assertEquals("7:45", Timetables.format(next[0].time!!.start))
    }

    @Test
    fun allowanceDueDatesAndMoney() {
        val weekly = AllowanceAccountData("lena", 500, AllowanceInterval.WEEKLY, payDay = 6, active = true)
        // 10.12.2026 ist ein Donnerstag; Samstage danach: 12. und 19.
        assertEquals(
            listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 19)),
            Allowances.dueDates(weekly, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 20)),
        )
        assertTrue(Allowances.dueDates(weekly, LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 12)).isEmpty(), "nicht doppelt")
        val monthly = weekly.copy(interval = AllowanceInterval.MONTHLY, payDay = 1)
        assertEquals(listOf(LocalDate.of(2027, 1, 1)), Allowances.dueDates(monthly, LocalDate.of(2026, 12, 10), LocalDate.of(2027, 1, 5)))

        assertEquals("5,00 €", Money.format(500))
        assertEquals("−2,50 €", Money.format(-250))
        assertEquals(550L, Money.parse("5,50"))
        assertEquals(-200L, Money.parse("-2 €"))
        assertNull(Money.parse("abc"))
    }

    @Test
    fun birthdays() {
        val today = LocalDate.of(2026, 12, 10)
        val oma = Birthdays.parse("24.12.1956")!!
        assertEquals(BirthdayInfo(12, 24, 1956), oma)
        assertEquals("1956-12-24", Birthdays.store(oma))
        assertEquals(14, Birthdays.daysUntil(oma, today))
        assertEquals(70, Birthdays.ageAtNext(oma, today))
        assertEquals("Oma wird 70 – in 14 Tagen", Birthdays.describe("Oma", oma, today))
        assertEquals("Heute: Oma wird 70 🎂", Birthdays.describe("Oma", oma, LocalDate.of(2026, 12, 24)))

        val noYear = Birthdays.parse("--03-05")!!
        assertNull(noYear.year)
        assertEquals("--03-05", Birthdays.store(noYear))
        assertEquals(LocalDate.of(2027, 3, 5), Birthdays.next(noYear, today))

        val leap = Birthdays.parse("2016-02-29")!!
        assertEquals(LocalDate.of(2027, 2, 28), Birthdays.next(leap, today))
        assertNull(Birthdays.parse("31.13.2000"))
    }

    @Test
    fun taskIcons() {
        assertEquals("🪥", TaskIcons.guess("Zähne putzen"))
        assertEquals("🛏️", TaskIcons.guess("Bett machen"))
        assertEquals("🍽️", TaskIcons.guess("Spülmaschine ausräumen"))
    }
}
