package com.arie.gymcoach.core.nutrition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionTest {
    private val foods = FoodDb.defaults
    private val menu = DefaultMenu.create()
    private fun parse(t: String) = FoodParser.parse(t, foods)
    private fun calc(training: Boolean = false) = DayCalc(menu, foods, training)
    private val noon = 13 * 60
    private val morning = 8 * 60
    private val evening = 20 * 60

    @Test fun parsesExampleSentence() {
        val r = parse("אכלתי סלט, חזה עוף ושתי כפות גבינה")
        assertEquals(listOf("salad", "chicken_breast", "cheese3"), r.items.map { it.food.id })
        assertEquals(60.0, r.items[2].grams, 0.01)
        assertTrue(r.unknown.toString(), r.unknown.isEmpty())
    }

    @Test fun parsesAmountsBeforeAndAfter() {
        val r = parse("200 גרם אנטריקוט, 3 פיתות וחזה הודו 150 גרם")
        assertEquals(listOf("entrecote", "pita", "turkey_breast"), r.items.map { it.food.id })
        assertEquals(200.0, r.items[0].grams, 0.01)
        assertEquals(300.0, r.items[1].grams, 0.01)
        assertEquals(150.0, r.items[2].grams, 0.01)
    }

    @Test fun parsesHalvesAndWords() {
        val r = parse("חצי פיתה ושתי קוביות שוקולד ו-2 וחצי כוסות מים")
        assertEquals(50.0, r.items[0].grams, 0.01)
        assertEquals(10.0, r.items[1].grams, 0.01)
        assertEquals(625.0, r.items[2].grams, 0.01)
    }

    @Test fun milkDoesNotMatchInsideProtein() {
        val r = parse("חטיף חלבון")
        assertEquals(listOf("protein_bar"), r.items.map { it.food.id })
    }

    @Test fun unknownWordsReported() {
        val r = parse("אכלתי שקשוקה וקרואסון")
        assertEquals(listOf("egg"), r.items.map { it.food.id })
        assertTrue(r.unknown.contains("וקרואסון") || r.unknown.contains("קרואסון"))
    }

    @Test fun assignsToMealByTimeAndQuota() {
        val c = calc()
        val cheese = c.makeItem(foods.first { it.id == "cheese3" }, 60.0, morning, emptyList())
        assertEquals("breakfast", cheese.target.slotId)
        val meat = c.makeItem(foods.first { it.id == "entrecote" }, 220.0, noon, listOf(cheese))
        assertEquals("lunch", meat.target.slotId)
        val choc = c.makeItem(foods.first { it.id == "chocolate" }, 10.0, noon, emptyList())
        assertEquals(TargetKind.QUOTA, choc.target.kind)
        val veg = c.makeItem(foods.first { it.id == "salad" }, 250.0, noon, emptyList())
        assertEquals(TargetKind.FREE, veg.target.kind)
        val tahini = c.makeItem(foods.first { it.id == "tahini" }, 15.0, noon, emptyList())
        assertEquals(TargetKind.EXTRA, tahini.target.kind)
        val st = c.status(listOf(cheese, meat, choc))
        assertTrue(st.slots.first { it.slot.id == "lunch" }.done)
        assertTrue(st.slots.first { it.slot.id == "breakfast" }.done)
        assertEquals(2.0, st.quotas.first { it.quota.id == "chocolate" }.used, 0.01)
    }

    @Test fun lunchFullGoesToDinner() {
        val c = calc()
        val meat = foods.first { it.id == "lean_meat" }
        val a = c.makeItem(meat, 380.0, noon, emptyList())
        val b = c.makeItem(meat, 200.0, noon + 30, listOf(a))
        assertEquals("dinner_rest", b.target.slotId)
    }

    @Test fun mixingWithinPortion() {
        val c = calc(training = true)
        val pita = foods.first { it.id == "pita" }
        val chicken = foods.first { it.id == "chicken_breast" }
        val lunch = c.makeItem(chicken, 380.0, noon, emptyList())
        val p = c.makeItem(pita, 200.0, evening, listOf(lunch))
        assertEquals("dinner_training", p.target.slotId)
        assertEquals("carbs", p.target.portionId)
        val st = c.status(listOf(lunch, p))
        val dinner = st.slots.first { it.slot.id == "dinner_training" }
        assertEquals(1, dinner.optionIdx)
        assertEquals(2.0 / 3, dinner.portions.first { it.portion.id == "carbs" }.fill, 0.01)
        val left = c.leftLines(st).joinToString("\n")
        assertTrue(left, left.contains("שליש פחמימה"))
    }

    @Test fun trainingDayShowsPostWorkoutDinnerOnly() {
        assertTrue(calc(true).activeSlots.any { it.id == "dinner_training" })
        assertTrue(calc(true).activeSlots.none { it.id == "dinner_rest" })
        assertTrue(calc(false).activeSlots.none { it.id == "dinner_training" })
    }

    @Test fun sosOffersOnlyWhatIsLeft() {
        val c = calc(training = true)
        val choc = foods.first { it.id == "chocolate" }
        val items = listOf(c.makeItem(choc, 25.0, noon, emptyList()))   // 5 cubes = all
        val s = c.sos(c.status(items), 15 * 60)
        assertTrue(s.none { it.title.contains("שוקולד") })
        assertTrue(s.any { it.title.contains("גלידה") })
        val fresh = c.sos(c.status(emptyList()), 15 * 60)
        assertTrue(fresh.any { it.title.contains("שוקולד") })
        val morningSos = c.sos(c.status(emptyList()), morning)
        assertTrue(morningSos.none { it.title.contains("שוקולד") })
    }

    @Test fun recipeCounting() {
        val c = calc()
        val r = Recipe("r1", "סלט חסה עם אנטריקוט", "", listOf(ChoiceItem("entrecote", 220.0), ChoiceItem("lettuce", 200.0)),
            "", null, setOf("צהריים"))
        val lines = c.countsAs(r, morning)
        assertTrue(lines.toString(), lines[0].contains("צהריים") && lines[0].contains("מנה מלאה"))
        assertTrue(lines[1].contains("חופשי"))
        assertTrue(c.fitsToday(r, c.status(emptyList()), noon, emptyList()))
        val ate = c.recipeItems(r, noon, emptyList())
        val ate2 = c.recipeItems(r, noon, ate)
        assertTrue(!c.fitsToday(r, c.status(ate + ate2), noon, ate + ate2))
    }
}
