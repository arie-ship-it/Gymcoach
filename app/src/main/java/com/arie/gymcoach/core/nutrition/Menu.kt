package com.arie.gymcoach.core.nutrition

/** Which days a meal or quota applies to. */
enum class DayCond { ANY, TRAINING, REST;
    fun active(training: Boolean) = this == ANY || (this == TRAINING) == training
}

/** One food in a menu choice, with the amount that makes a full portion. */
data class ChoiceItem(val foodId: String, val grams: Double)

/** One way to fill a portion, e.g. "380 ג' בשר רזה" or "פרוסת לחם קל + פרוסת צהובה". */
data class Choice(val label: String, val items: List<ChoiceItem>)

/** A portion to fill (e.g. "חלבון"). Mixing choices is allowed: amounts add up as fractions of 1. */
data class Portion(val id: String, val name: String, val choices: List<Choice>)

data class MealOption(val name: String, val portions: List<Portion>)

data class MealSlot(
    val id: String,
    val name: String,
    val time: String,            // "HH:mm" — start of this meal's time window
    val optional: Boolean,
    val cond: DayCond,
    val options: List<MealOption>,
    val note: String = "",
) {
    val startMinutes: Int get() = time.split(":").let { (it[0].toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
}

/** A daily allowance, e.g. 5 chocolate cubes. target <= 0 means "allowed, no fixed amount". */
data class Quota(
    val id: String,
    val name: String,
    val emoji: String,
    val unit: String,
    val target: Double,
    val max: Double,
    val cond: DayCond,
    val foodIds: List<String>,
    val gramsPerUnit: Double,
    val note: String = "",
    val notAtBreakfast: Boolean = false,
)

data class Menu(
    val slots: List<MealSlot>,
    val quotas: List<Quota>,
    val free: String,
    val forbidden: String,
    val notes: String,
)

object DefaultMenu {
    private fun c(label: String, vararg items: Pair<String, Double>) = Choice(label, items.map { ChoiceItem(it.first, it.second) })

    private val protein = listOf(
        c("380 ג' בשר רזה", "lean_meat" to 380.0),
        c("380 ג' חזה עוף", "chicken_breast" to 380.0),
        c("380 ג' חזה הודו", "turkey_breast" to 380.0),
        c("220 ג' בשר שמן – אנטריקוט", "entrecote" to 220.0),
        c("220 ג' בשר שמן – פרגית", "pargit" to 220.0),
        c("220 ג' בשר שמן – טחון", "ground_beef" to 220.0),
        c("220 ג' בשר שמן – סטייק", "steak" to 220.0),
        c("220 ג' בשר שמן – המבורגר", "burger" to 220.0),
        c("380 ג' דג רזה", "lean_fish" to 380.0),
        c("220 ג' סלמון (עד 3 בשבוע)", "salmon" to 220.0),
        c("500 ג' גבינה 5%", "cheese5" to 500.0),
        c("380 ג' טונה במים", "tuna" to 380.0),
    )

    private val eveningProtein = protein + listOf(
        c("8 ביצים (4 חלמונים)", "egg" to 220.0, "egg_white" to 132.0),
        c("8 פרוסות צהובה 9%", "yellow9" to 160.0),
    )

    fun create(): Menu = Menu(
        slots = listOf(
            MealSlot("breakfast", "בוקר", "07:00", false, DayCond.ANY, listOf(
                MealOption("", listOf(Portion("main", "ארוחת בוקר", listOf(
                    c("חטיף חלבון (עד 250 קל')", "protein_bar" to 60.0),
                    c("2 כפות גבינה 3% + ירקות", "cheese3" to 60.0),
                    c("יוגורט 0%", "yogurt0" to 150.0),
                    c("יוגורט/מעדן חלבון 0%", "yogurt_protein" to 200.0),
                )))),
            ), "ירקות חופשי"),
            MealSlot("lunch", "צהריים", "12:00", false, DayCond.ANY, listOf(
                MealOption("", listOf(Portion("protein", "מנת חלבון", protein))),
            ), "4–5 שעות לפחות אחרי ההשכמה · ירקות ללא הגבלה · אפשר לערבב באותה מכסה"),
            MealSlot("snack", "ביניים", "16:00", true, DayCond.ANY, listOf(
                MealOption("", listOf(Portion("main", "ביניים", listOf(
                    c("פרוסת לחם קל + פרוסת צהובה 9%", "light_bread" to 25.0, "yellow9" to 20.0),
                    c("פרוסת לחם קל + 2 פרוסות פסטרמה", "light_bread" to 25.0, "pastrami" to 30.0),
                    c("יוגורט 0% + 15 תותים", "yogurt0" to 150.0, "strawberry" to 180.0),
                    c("יוגורט 0% + 60 אוכמניות", "yogurt0" to 150.0, "blueberry" to 72.0),
                    c("יוגורט 0% + 250 ג' מלון", "yogurt0" to 150.0, "melon" to 250.0),
                    c("יוגורט 0% + 350 ג' אבטיח", "yogurt0" to 150.0, "watermelon" to 350.0),
                )))),
            ), "לא חובה · + ירקות"),
            MealSlot("dinner_rest", "ערב", "19:00", false, DayCond.REST, listOf(
                MealOption("", listOf(
                    Portion("protein", "מנת חלבון", eveningProtein),
                    Portion("bread", "לחם", listOf(c("2 פרוסות לחם קל", "light_bread" to 50.0))),
                )),
            ), "יום ללא אימון · + ירקות"),
            MealSlot("dinner_training", "ערב אחרי אימון", "19:00", false, DayCond.TRAINING, listOf(
                MealOption("אופציה 1 – ארוחת פינוק", listOf(Portion("treat", "ארוחת פינוק", listOf(
                    c("5 משולשי פיצה", "pizza_slice" to 550.0),
                    c("2 לחמניות סודוך", "sudoch" to 560.0),
                    c("40 יחידות סושי סלמון/טונה", "sushi" to 1120.0),
                    c("לאפה שווארמה + צלוחית צ'יפס", "lafa_shawarma" to 450.0, "fried_fries" to 150.0),
                    c("ארוחת דאבל מק רויאל ענק", "mac_meal" to 620.0),
                    c("מגש פיצה מעדנות 525 ג' + רבע פיתה", "pizza_tray" to 525.0, "pita" to 25.0),
                )))),
                MealOption("אופציה 2 – חלבון + פחמימה", listOf(
                    Portion("protein", "מנת חלבון", eveningProtein),
                    Portion("carbs", "פחמימה", listOf(
                        c("6 כוסות אורז לבן מבושל", "rice" to 960.0),
                        c("5 תפוחי אדמה בינוניים", "potato" to 850.0),
                        c("500 ג' צ'יפס קפוא בתנור", "oven_fries" to 500.0),
                        c("3 פיתות", "pita" to 300.0),
                        c("300 ג' גלידה (עד 12% שומן)", "ice_cream" to 300.0),
                    )),
                )),
            ), "60–75 דק' אחרי אימון כוח · אפשר לערבב בלי לחרוג"),
        ),
        quotas = listOf(
            Quota("chocolate", "שוקולד", "🍫", "קוביות", 5.0, 6.0, DayCond.ANY, listOf("chocolate"), 5.0, "לא בבוקר", notAtBreakfast = true),
            Quota("mustard", "חרדל", "🌭", "כפיות", 2.0, 2.0, DayCond.ANY, listOf("mustard"), 5.0),
            Quota("sauce_training", "רטבים (לייט/קטשופ מופחת)", "🥫", "כפות", 2.0, 2.0, DayCond.TRAINING, listOf("mayo_light", "ketchup_light"), 15.0, "ביום אימון"),
            Quota("sauce_rest", "רוטב פיצה", "🍅", "כפות", 2.0, 2.0, DayCond.REST, listOf("pizza_sauce"), 15.0),
            Quota("candy", "סוכריות בלי סוכר", "🍬", "סוכריות", 3.0, 4.0, DayCond.ANY, listOf("candy_sf"), 3.0),
            Quota("water", "מים", "💧", "ליטר", 1.5, 0.0, DayCond.ANY, listOf("water"), 1000.0, "1–1.5 ליטר"),
            Quota("milk", "חלב 1%", "🥛", "כוס", 0.5, 0.5, DayCond.ANY, listOf("milk1"), 240.0, "חצי כוס ביום"),
            Quota("alcohol", "אלכוהול נקי עם דיאט", "🥃", "כוסיות", 0.0, 0.0, DayCond.TRAINING, listOf("alcohol"), 40.0, "רק ביום אימון"),
        ),
        free = "ירקות, ספריי שמן, שתייה דיאט, קפה/תה בלי סוכר, מסטיק בלי סוכר, תבלינים, סחוג, טבסקו, סויה",
        forbidden = "טחינה, חומוס, אבוקדו, שעועית, עדשים, אפונה, תירס, בורגול, חיטה, קינואה, סלק, סולת, בטטה, דלעת, דלורית, רטבים אחרים, בירה, יין, קוקטיילים, ערק, שמן (רק ספריי)",
        notes = "פיתה = לחמנייה / בייגלה / לחמניית קשר / בגט קטן. המשקלים לפני בישול.",
    )
}
