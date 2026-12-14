package com.arie.gymcoach.core.nutrition

enum class FoodCat { PROTEIN, CARB, DAIRY, FRUIT, VEG, FREE, TREAT, SAUCE, DRINK, MEAL, FORBIDDEN, OTHER }

/**
 * A food with nutrition values per 100 g (estimates from common Israeli labels / USDA).
 * [units] maps a unit name (singular, e.g. "כף") to grams.
 */
data class Food(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val cat: FoodCat,
    val units: Map<String, Double> = emptyMap(),
    val defaultUnit: String = "גרם",
    val defaultAmount: Double = 100.0,
    val custom: Boolean = false,
) {
    /** Grams for "[amount] [unit]". With no unit: a count of the default unit, or grams for gram-based foods
     *  (small numbers like "2 טונה" are read as servings). */
    fun gramsOf(amount: Double, unit: String?): Double = when {
        unit == "גרם" -> amount
        unit == "קילו" -> amount * 1000
        unit != null && unit in units -> amount * units.getValue(unit)
        defaultUnit != "גרם" -> amount * unitGrams(defaultUnit)
        amount <= 10 -> amount * (units.values.firstOrNull() ?: 100.0)
        else -> amount
    }

    fun unitGrams(unit: String): Double = if (unit == "גרם") 1.0 else units[unit] ?: 100.0
    val defaultGrams: Double get() = defaultAmount * unitGrams(defaultUnit)
}

data class Macros(val kcal: Double = 0.0, val protein: Double = 0.0, val carbs: Double = 0.0, val fat: Double = 0.0) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(k: Double) = Macros(kcal * k, protein * k, carbs * k, fat * k)
}

fun Food.macros(grams: Double): Macros = Macros(kcal, protein, carbs, fat) * (grams / 100.0)

/** Unit words as people say them → canonical unit name. */
object Units {
    val synonyms: Map<String, String> = linkedMapOf(
        "גרם" to "גרם", "גרמים" to "גרם", "גר'" to "גרם", "גר" to "גרם", "ג'" to "גרם", "ג׳" to "גרם", "g" to "גרם",
        "קילו" to "קילו", "ק\"ג" to "קילו",
        "כפות" to "כף", "כף" to "כף", "כפיות" to "כפית", "כפית" to "כפית",
        "פרוסות" to "פרוסה", "פרוסה" to "פרוסה", "פרוסת" to "פרוסה",
        "יחידות" to "יחידה", "יחידה" to "יחידה",
        "כוסות" to "כוס", "כוס" to "כוס", "כוסית" to "כוסית", "כוסיות" to "כוסית",
        "גביעים" to "גביע", "גביע" to "גביע",
        "משולשים" to "משולש", "משולש" to "משולש",
        "קוביות" to "קובייה", "קובייה" to "קובייה", "קוביה" to "קובייה",
        "סוכריות" to "סוכרייה", "סוכרייה" to "סוכרייה", "סוכריה" to "סוכרייה",
        "ליטר" to "ליטר", "ליטרים" to "ליטר", "מ\"ל" to "מ\"ל",
        "קערה" to "קערה", "קערות" to "קערה", "קערת" to "קערה",
        "פחית" to "פחית", "פחיות" to "פחית", "קופסה" to "קופסה", "קופסת" to "קופסה", "קופסאות" to "קופסה",
        "בקבוק" to "בקבוק", "בקבוקים" to "בקבוק", "חופן" to "חופן", "חופנים" to "חופן", "שקית" to "שקית", "שקיות" to "שקית",
        "ארוחה" to "ארוחה", "ארוחת" to "ארוחה", "מגש" to "מגש", "צלוחית" to "צלוחית",
        "כדורים" to "כדור", "כדור" to "כדור", "מנה" to "מנה", "מנות" to "מנה",
    )
}

object FoodDb {
    private fun f(
        id: String, name: String, aliases: List<String>, kcal: Double, p: Double, c: Double, fat: Double,
        cat: FoodCat, units: Map<String, Double> = emptyMap(), unit: String = "גרם", amount: Double = 100.0,
    ) = Food(id, name, aliases, kcal, p, c, fat, cat, units, unit, amount)

    private val veg = mapOf("יחידה" to 120.0, "קערה" to 250.0)

    val defaults: List<Food> = listOf(
        // ---- Proteins (weights before cooking) ----
        f("lean_meat", "בשר בקר רזה", listOf("בשר רזה", "בקר רזה", "סינטה", "שייטל", "פילה בקר", "פילה", "צלי בקר", "בשר"), 140.0, 22.0, 0.0, 5.5, FoodCat.PROTEIN),
        f("chicken_breast", "חזה עוף", listOf("חזה עוף", "חזה", "עוף", "שניצל לא מטוגן", "פילה עוף"), 110.0, 23.0, 0.0, 1.5, FoodCat.PROTEIN),
        f("turkey_breast", "חזה הודו", listOf("חזה הודו", "הודו"), 105.0, 23.0, 0.0, 1.0, FoodCat.PROTEIN),
        f("pargit", "פרגית", listOf("פרגית", "פרגיות", "שוקיים"), 160.0, 19.0, 0.0, 9.0, FoodCat.PROTEIN),
        f("entrecote", "אנטריקוט", listOf("אנטריקוט", "אנטרקוט", "ריב איי"), 250.0, 20.0, 0.0, 19.0, FoodCat.PROTEIN),
        f("ground_beef", "בשר טחון", listOf("בשר טחון", "טחון", "קציצות", "קבב"), 250.0, 17.0, 0.0, 20.0, FoodCat.PROTEIN),
        f("steak", "סטייק", listOf("סטייק", "סטייקים", "אסאדו", "שפונדרה"), 220.0, 22.0, 0.0, 14.0, FoodCat.PROTEIN),
        f("burger", "המבורגר (קציצה)", listOf("המבורגר", "קציצת המבורגר"), 250.0, 18.0, 0.0, 20.0, FoodCat.PROTEIN, mapOf("יחידה" to 160.0), "יחידה", 1.0),
        f("lean_fish", "דג לבן רזה", listOf("דג לבן", "אמנון", "מושט", "דניס", "לברק", "בקלה", "הייק", "נסיכת הנילוס", "דג"), 100.0, 20.0, 0.0, 2.0, FoodCat.PROTEIN),
        f("salmon", "סלמון", listOf("סלמון", "סלומון"), 208.0, 20.0, 0.0, 13.0, FoodCat.PROTEIN),
        f("tuna", "טונה במים", listOf("טונה במים", "טונה"), 110.0, 25.0, 0.0, 1.0, FoodCat.PROTEIN, mapOf("קופסה" to 120.0)),
        f("egg", "ביצה", listOf("ביצה", "ביצים", "חביתה", "ביצה קשה", "שקשוקה"), 143.0, 12.6, 0.7, 9.5, FoodCat.PROTEIN, mapOf("יחידה" to 55.0), "יחידה", 2.0),
        f("egg_white", "חלבון ביצה", listOf("חלבון ביצה", "חלבונים"), 52.0, 11.0, 0.7, 0.2, FoodCat.PROTEIN, mapOf("יחידה" to 33.0), "יחידה", 1.0),
        f("protein_bar", "חטיף חלבון", listOf("חטיף חלבון", "חטיף"), 370.0, 30.0, 35.0, 12.0, FoodCat.PROTEIN, mapOf("יחידה" to 60.0), "יחידה", 1.0),
        f("pastrami", "פסטרמה דלת שומן", listOf("פסטרמה", "פסטרמת הודו", "נקניק"), 100.0, 18.0, 2.0, 2.0, FoodCat.PROTEIN, mapOf("פרוסה" to 15.0), "פרוסה", 2.0),
        // ---- Dairy ----
        f("cheese3", "גבינה לבנה 3%", listOf("גבינה 3%", "גבינה לבנה 3%", "גבינה לבנה", "גבינה"), 75.0, 10.0, 3.5, 3.0, FoodCat.DAIRY, mapOf("כף" to 30.0, "גביע" to 250.0), "כף", 2.0),
        f("cheese5", "גבינה 5% / קוטג'", listOf("גבינה 5%", "קוטג' 5%", "קוטג'", "קוטג", "בולגרית 5%", "גבינה בולגרית"), 95.0, 9.0, 3.5, 5.0, FoodCat.DAIRY, mapOf("כף" to 30.0, "גביע" to 250.0), "גביע", 1.0),
        f("yellow9", "גבינה צהובה 9%", listOf("צהובה 9%", "גבינה צהובה", "צהובה", "עמק"), 205.0, 31.0, 1.0, 9.0, FoodCat.DAIRY, mapOf("פרוסה" to 20.0), "פרוסה", 1.0),
        f("yogurt0", "יוגורט 0%", listOf("יוגורט 0%", "יוגורט"), 50.0, 5.5, 6.0, 0.0, FoodCat.DAIRY, mapOf("גביע" to 150.0), "גביע", 1.0),
        f("yogurt_protein", "יוגורט/מעדן חלבון", listOf("יוגורט חלבון", "מעדן חלבון", "יופלה גו", "go", "פרו", "מעדן"), 65.0, 10.0, 5.0, 0.5, FoodCat.DAIRY, mapOf("גביע" to 200.0), "גביע", 1.0),
        f("milk1", "חלב 1%", listOf("חלב 1%", "חלב"), 42.0, 3.3, 4.8, 1.0, FoodCat.DAIRY, mapOf("כוס" to 240.0, "כף" to 15.0), "כוס", 0.5),
        // ---- Carbs ----
        f("light_bread", "לחם קל", listOf("לחם קל", "לחם דל", "פרוסת לחם קל"), 230.0, 11.0, 38.0, 2.5, FoodCat.CARB, mapOf("פרוסה" to 25.0), "פרוסה", 1.0),
        f("pita", "פיתה", listOf("פיתה", "פיתות", "לחמנייה", "לחמניה", "בייגלה", "לחמניית קשר", "בגט קטן", "באגט"), 275.0, 9.0, 55.0, 1.2, FoodCat.CARB, mapOf("יחידה" to 100.0), "יחידה", 1.0),
        f("rice", "אורז לבן מבושל", listOf("אורז לבן", "אורז"), 130.0, 2.7, 28.0, 0.3, FoodCat.CARB, mapOf("כוס" to 160.0), "כוס", 1.0),
        f("potato", "תפוח אדמה", listOf("תפוח אדמה", "תפוחי אדמה", "תפו\"א", "פירה"), 77.0, 2.0, 17.0, 0.1, FoodCat.CARB, mapOf("יחידה" to 170.0), "יחידה", 1.0),
        f("oven_fries", "צ'יפס קפוא בתנור", listOf("צ'יפס בתנור", "צ'יפס קפוא", "צ'יפס", "ציפס"), 160.0, 2.6, 25.0, 5.5, FoodCat.CARB, mapOf("צלוחית" to 150.0)),
        f("ice_cream", "גלידה (עד 12% שומן)", listOf("גלידה", "גלידת"), 200.0, 3.5, 24.0, 10.0, FoodCat.TREAT, mapOf("כדור" to 60.0, "גביע" to 150.0), "כדור", 2.0),
        // ---- Post-workout meals ----
        f("pizza_slice", "משולש פיצה", listOf("משולש פיצה", "משולשי פיצה", "פיצה", "דומינוס", "פיצה האט"), 265.0, 11.0, 32.0, 10.0, FoodCat.MEAL, mapOf("משולש" to 110.0, "יחידה" to 110.0), "משולש", 1.0),
        f("pizza_tray", "מגש פיצה מעדנות", listOf("מגש פיצה מעדנות", "פיצה מעדנות", "מגש פיצה"), 250.0, 11.0, 30.0, 9.5, FoodCat.MEAL, mapOf("מגש" to 525.0), "מגש", 1.0),
        f("sudoch", "לחמניית סודוך", listOf("סודוך", "לחמניית סודוך"), 230.0, 12.0, 25.0, 9.0, FoodCat.MEAL, mapOf("יחידה" to 280.0), "יחידה", 1.0),
        f("sushi", "סושי סלמון/טונה", listOf("סושי", "רולים", "ניגירי"), 150.0, 6.0, 28.0, 1.5, FoodCat.MEAL, mapOf("יחידה" to 28.0), "יחידה", 8.0),
        f("lafa_shawarma", "לאפה שווארמה", listOf("לאפה שווארמה", "לאפה", "שווארמה"), 220.0, 13.0, 22.0, 9.0, FoodCat.MEAL, mapOf("יחידה" to 450.0), "יחידה", 1.0),
        f("fried_fries", "צלוחית צ'יפס מטוגן", listOf("צלוחית צ'יפס", "צ'יפס מטוגן"), 312.0, 3.4, 41.0, 15.0, FoodCat.MEAL, mapOf("צלוחית" to 150.0), "צלוחית", 1.0),
        f("mac_meal", "ארוחת דאבל מק רויאל ענק", listOf("דאבל מק רויאל", "מק רויאל", "מקדונלדס", "ארוחת מקדונלדס"), 215.0, 11.0, 20.0, 10.0, FoodCat.MEAL, mapOf("ארוחה" to 620.0, "יחידה" to 620.0), "ארוחה", 1.0),
        // ---- Fruit ----
        f("strawberry", "תות שדה", listOf("תותים", "תות", "תות שדה"), 32.0, 0.7, 7.7, 0.3, FoodCat.FRUIT, mapOf("יחידה" to 12.0), "יחידה", 15.0),
        f("blueberry", "אוכמניות", listOf("אוכמניות", "אוכמנית", "בלובריז"), 57.0, 0.7, 14.5, 0.3, FoodCat.FRUIT, mapOf("יחידה" to 1.2, "כוס" to 145.0), "יחידה", 60.0),
        f("melon", "מלון", listOf("מלון"), 34.0, 0.8, 8.2, 0.2, FoodCat.FRUIT, mapOf("פרוסה" to 125.0), "גרם", 250.0),
        f("watermelon", "אבטיח", listOf("אבטיח"), 30.0, 0.6, 7.6, 0.2, FoodCat.FRUIT, mapOf("פרוסה" to 175.0), "גרם", 350.0),
        f("apple", "תפוח", listOf("תפוח עץ", "תפוח"), 52.0, 0.3, 14.0, 0.2, FoodCat.FRUIT, mapOf("יחידה" to 180.0), "יחידה", 1.0),
        f("banana", "בננה", listOf("בננה"), 89.0, 1.1, 23.0, 0.3, FoodCat.FRUIT, mapOf("יחידה" to 120.0), "יחידה", 1.0),
        f("orange", "תפוז", listOf("תפוז", "קלמנטינה", "מנדרינה"), 47.0, 0.9, 12.0, 0.1, FoodCat.FRUIT, mapOf("יחידה" to 150.0), "יחידה", 1.0),
        f("grapes", "ענבים", listOf("ענבים"), 69.0, 0.7, 18.0, 0.2, FoodCat.FRUIT, mapOf("כוס" to 150.0)),
        // ---- Vegetables (free) ----
        f("salad", "סלט ירקות", listOf("סלט ירקות", "סלט", "ירקות"), 20.0, 1.0, 4.0, 0.2, FoodCat.VEG, mapOf("קערה" to 250.0), "קערה", 1.0),
        f("cucumber", "מלפפון", listOf("מלפפון", "מלפפונים"), 15.0, 0.7, 3.6, 0.1, FoodCat.VEG, veg, "יחידה", 1.0),
        f("tomato", "עגבנייה", listOf("עגבנייה", "עגבניה", "עגבניות", "שרי"), 18.0, 0.9, 3.9, 0.2, FoodCat.VEG, veg, "יחידה", 1.0),
        f("lettuce", "חסה", listOf("חסה"), 15.0, 1.4, 2.9, 0.2, FoodCat.VEG, veg, "קערה", 1.0),
        f("pepper", "פלפל", listOf("פלפל", "גמבה", "פלפלים"), 26.0, 1.0, 6.0, 0.3, FoodCat.VEG, mapOf("יחידה" to 150.0), "יחידה", 1.0),
        f("carrot", "גזר", listOf("גזר"), 41.0, 0.9, 10.0, 0.2, FoodCat.VEG, mapOf("יחידה" to 70.0), "יחידה", 1.0),
        f("onion", "בצל", listOf("בצל"), 40.0, 1.1, 9.3, 0.1, FoodCat.VEG, mapOf("יחידה" to 110.0), "יחידה", 1.0),
        f("broccoli", "ברוקולי", listOf("ברוקולי", "כרובית"), 34.0, 2.8, 6.6, 0.4, FoodCat.VEG, mapOf("קערה" to 150.0), "קערה", 1.0),
        f("zucchini", "קישוא", listOf("קישוא", "קישואים", "חציל", "חצילים"), 20.0, 1.2, 3.5, 0.2, FoodCat.VEG, mapOf("יחידה" to 200.0), "יחידה", 1.0),
        f("mushroom", "פטריות", listOf("פטריות", "פטרייה"), 22.0, 3.1, 3.3, 0.3, FoodCat.VEG, mapOf("קערה" to 150.0), "קערה", 1.0),
        f("cabbage", "כרוב", listOf("כרוב", "סלט כרוב", "תרד", "עלי בייבי", "רוקט"), 25.0, 1.3, 5.8, 0.1, FoodCat.VEG, mapOf("קערה" to 150.0), "קערה", 1.0),
        // ---- Free ----
        f("diet_drink", "שתייה דיאט", listOf("קולה זירו", "קולה דיאט", "שתייה דיאט", "דיאט", "זירו", "סודה"), 0.5, 0.0, 0.0, 0.0, FoodCat.FREE, mapOf("כוס" to 250.0, "פחית" to 330.0), "כוס", 1.0),
        f("coffee", "קפה/תה בלי סוכר", listOf("קפה", "תה", "אספרסו"), 2.0, 0.1, 0.3, 0.0, FoodCat.FREE, mapOf("כוס" to 250.0), "כוס", 1.0),
        f("gum", "מסטיק בלי סוכר", listOf("מסטיק"), 0.0, 0.0, 0.0, 0.0, FoodCat.FREE, mapOf("יחידה" to 2.0), "יחידה", 1.0),
        f("oil_spray", "ספריי שמן", listOf("ספריי שמן", "ספריי"), 0.0, 0.0, 0.0, 0.0, FoodCat.FREE),
        f("schug", "סחוג/טבסקו/תבלינים", listOf("סחוג", "טבסקו", "תבלינים", "חריף"), 30.0, 1.0, 5.0, 0.5, FoodCat.FREE, mapOf("כפית" to 5.0), "כפית", 1.0),
        f("soy", "רוטב סויה", listOf("סויה", "רוטב סויה"), 53.0, 8.0, 5.0, 0.0, FoodCat.FREE, mapOf("כף" to 15.0), "כף", 1.0),
        // ---- Daily quotas ----
        f("chocolate", "שוקולד", listOf("קוביות שוקולד", "שוקולד מריר", "שוקולד"), 540.0, 6.0, 55.0, 32.0, FoodCat.TREAT, mapOf("קובייה" to 5.0), "קובייה", 1.0),
        f("mustard", "חרדל", listOf("חרדל"), 66.0, 4.0, 6.0, 4.0, FoodCat.SAUCE, mapOf("כפית" to 5.0), "כפית", 1.0),
        f("mayo_light", "מיונז לייט", listOf("מיונז לייט", "מיונז"), 260.0, 1.0, 8.0, 25.0, FoodCat.SAUCE, mapOf("כף" to 15.0), "כף", 1.0),
        f("ketchup_light", "קטשופ מופחת סוכר", listOf("קטשופ מופחת", "קטשופ"), 50.0, 1.0, 10.0, 0.2, FoodCat.SAUCE, mapOf("כף" to 15.0), "כף", 1.0),
        f("pizza_sauce", "רוטב פיצה", listOf("רוטב פיצה", "רוטב עגבניות"), 50.0, 1.5, 9.0, 1.0, FoodCat.SAUCE, mapOf("כף" to 15.0), "כף", 1.0),
        f("candy_sf", "סוכרייה בלי סוכר", listOf("סוכריות בלי סוכר", "סוכרייה", "סוכריות", "סוכריה"), 240.0, 0.0, 95.0, 0.0, FoodCat.TREAT, mapOf("סוכרייה" to 3.0, "יחידה" to 3.0), "סוכרייה", 1.0),
        f("water", "מים", listOf("מים"), 0.0, 0.0, 0.0, 0.0, FoodCat.DRINK, mapOf("כוס" to 250.0, "ליטר" to 1000.0, "בקבוק" to 500.0, "מ\"ל" to 1.0), "כוס", 1.0),
        f("alcohol", "אלכוהול נקי (וודקה/ויסקי/ג'ין)", listOf("וודקה", "ויסקי", "וויסקי", "ג'ין", "אלכוהול", "צ'ייסר"), 230.0, 0.0, 0.0, 0.0, FoodCat.DRINK, mapOf("כוסית" to 40.0, "יחידה" to 40.0), "כוסית", 1.0),
        // ---- Forbidden in the current menu ----
        f("tahini", "טחינה", listOf("טחינה"), 600.0, 17.0, 20.0, 53.0, FoodCat.FORBIDDEN, mapOf("כף" to 15.0), "כף", 1.0),
        f("hummus", "חומוס", listOf("חומוס", "פלאפל"), 170.0, 7.0, 14.0, 10.0, FoodCat.FORBIDDEN, mapOf("כף" to 30.0)),
        f("avocado", "אבוקדו", listOf("אבוקדו"), 160.0, 2.0, 9.0, 15.0, FoodCat.FORBIDDEN, mapOf("יחידה" to 150.0)),
        f("legumes", "קטניות (שעועית/עדשים/אפונה)", listOf("שעועית", "עדשים", "אפונה", "מג'דרה"), 115.0, 8.0, 20.0, 0.5, FoodCat.FORBIDDEN),
        f("corn", "תירס", listOf("תירס"), 96.0, 3.4, 21.0, 1.5, FoodCat.FORBIDDEN, mapOf("יחידה" to 150.0)),
        f("grains", "דגנים (בורגול/קינואה/חיטה/סולת)", listOf("בורגול", "קינואה", "חיטה", "סולת", "קוסקוס", "פתיתים"), 120.0, 4.0, 23.0, 1.0, FoodCat.FORBIDDEN, mapOf("כוס" to 180.0)),
        f("sweet_veg", "בטטה/דלעת/דלורית/סלק", listOf("בטטה", "דלעת", "דלורית", "סלק"), 60.0, 1.5, 14.0, 0.1, FoodCat.FORBIDDEN, mapOf("יחידה" to 150.0)),
        f("beer_wine", "בירה/יין/קוקטייל/ערק", listOf("בירה", "יין", "קוקטייל", "ערק"), 80.0, 0.5, 4.0, 0.0, FoodCat.FORBIDDEN, mapOf("כוס" to 330.0), "כוס", 1.0),
        f("oil", "שמן", listOf("שמן זית", "שמן"), 884.0, 0.0, 0.0, 100.0, FoodCat.FORBIDDEN, mapOf("כף" to 14.0, "כפית" to 5.0), "כף", 1.0),
        // ---- Common extras (outside the menu) ----
        f("bread", "לחם רגיל", listOf("לחם רגיל", "לחם", "חלה", "טוסט"), 260.0, 9.0, 49.0, 3.2, FoodCat.OTHER, mapOf("פרוסה" to 30.0), "פרוסה", 1.0),
        f("pasta", "פסטה מבושלת", listOf("פסטה", "ספגטי", "מקרוני"), 158.0, 5.8, 31.0, 0.9, FoodCat.OTHER, mapOf("כוס" to 140.0), "כוס", 1.0),
        f("schnitzel", "שניצל מטוגן", listOf("שניצל"), 250.0, 18.0, 13.0, 14.0, FoodCat.OTHER, mapOf("יחידה" to 120.0), "יחידה", 1.0),
        f("cake", "עוגה", listOf("עוגה", "עוגיות", "עוגייה", "בורקס", "רוגלך"), 420.0, 5.0, 50.0, 22.0, FoodCat.OTHER, mapOf("פרוסה" to 70.0, "יחידה" to 30.0), "פרוסה", 1.0),
        f("nuts", "אגוזים/בוטנים", listOf("אגוזים", "שקדים", "בוטנים", "גרעינים", "קשיו"), 600.0, 20.0, 18.0, 52.0, FoodCat.OTHER, mapOf("חופן" to 30.0), "חופן", 1.0),
        f("snack", "חטיף מלוח/מתוק", listOf("במבה", "ביסלי", "צ'יטוס", "תפוצ'יפס", "וופל", "קרמבו"), 520.0, 8.0, 55.0, 30.0, FoodCat.OTHER, mapOf("שקית" to 50.0, "יחידה" to 25.0), "שקית", 1.0),
    )
}
