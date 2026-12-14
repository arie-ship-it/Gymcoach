package com.arie.gymcoach.core.nutrition

import com.arie.gymcoach.core.Speech
import kotlin.math.abs
import kotlin.math.roundToInt

// ======================= Parsing free text =======================

data class ParsedFood(val food: Food, val amount: Double, val unit: String?, val grams: Double, val text: String)

data class ParseOut(val items: List<ParsedFood>, val unknown: List<String>)

/** Recognizes foods and amounts in sentences like "אכלתי סלט, חזה עוף ושתי כפות גבינה". */
object FoodParser {
    private val numberWords = linkedMapOf(
        "שתים עשרה" to "12", "חמש עשרה" to "15", "שלושים" to "30", "עשרים" to "20", "ארבעים" to "40", "חמישים" to "50",
        "שישים" to "60", "מאה" to "100", "מאתיים" to "200", "שלוש מאות" to "300",
        "אחד" to "1", "אחת" to "1", "שתיים" to "2", "שניים" to "2", "שתי" to "2", "שני" to "2",
        "שלוש" to "3", "שלושה" to "3", "ארבע" to "4", "ארבעה" to "4", "חמש" to "5", "חמישה" to "5",
        "שש" to "6", "שישה" to "6", "שבע" to "7", "שבעה" to "7", "שמונה" to "8", "תשע" to "9", "תשעה" to "9",
        "עשר" to "10", "עשרה" to "10", "חצי" to "0.5", "רבע" to "0.25", "שליש" to "0.33",
    )
    private val prefixes = setOf('ב', 'ל', 'ו', 'ה', 'מ', 'ש', 'כ')
    private val stopWords = setOf("אכלתי", "שתיתי", "עם", "של", "גם", "קצת", "בערך", "היום", "בבוקר", "בצהריים",
        "בערב", "ארוחת", "ארוחה", "בוקר", "צהריים", "ערב", "ועוד", "עוד", "אחרי", "לפני", "ואז", "וגם", "מנה", "על", "בלי", "את")
    private const val NUM = """\d+(?:\.\d+)?"""
    private val unitAlt: String by lazy {
        Units.synonyms.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    }

    fun normalize(input: String): String {
        var t = " " + input.replace('\n', ' ').replace('״', '"').replace('׳', '\'').replace('–', ' ') + " "
        for ((w, d) in numberWords) {
            t = t.replace(Regex("""(?<=[\s,.;:])[ו]?$w(?=[\s,.;:])"""), d)
        }
        t = t.replace(Regex("""(\d+),(5|25|75)(?!\d)"""), "$1.$2")
        t = t.replace(Regex("""(\d+)\s+ו?0\.5(?!\d)""")) { (it.groupValues[1].toDouble() + 0.5).let(Speech::fmt) }
        t = t.replace(Regex("""(\d+)\s*ו?חצי""")) { "${it.groupValues[1]}.5" }
        return t.replace(Regex("""\s+"""), " ")
    }

    private data class Mention(val start: Int, val end: Int, val food: Food)

    private fun mentions(text: String, foods: List<Food>): List<Mention> {
        val all = ArrayList<Mention>()
        for (food in foods) for (alias in (food.aliases + food.name).distinct()) {
            if (alias.length < 2) continue
            var from = 0
            while (true) {
                val pos = text.indexOf(alias, from, ignoreCase = true)
                if (pos < 0) break
                from = pos + 1
                var p = pos - 1
                var n = 0
                while (n < 2 && p >= 0 && text[p] in prefixes) { p--; n++ }
                val okBefore = p < 0 || !text[p].isLetter()
                val after = text.getOrNull(pos + alias.length)
                val okAfter = after == null || !after.isLetter() || alias.endsWith("%")
                if (okBefore && okAfter) all += Mention(pos, pos + alias.length, food)
            }
        }
        val chosen = ArrayList<Mention>()
        for (m in all.sortedWith(compareByDescending<Mention> { it.end - it.start }.thenBy { it.start })) {
            if (chosen.none { m.start < it.end && it.start < m.end }) chosen += m
        }
        return chosen.sortedBy { it.start }
    }

    fun parse(input: String, foods: List<Food>): ParseOut {
        val text = normalize(input)
        val ms = mentions(text, foods)
        val items = ArrayList<ParsedFood>()
        val before = Regex("""(?:($NUM)\s*)?(?:($unitAlt)\s*)?(?:של\s*)?[ובלהמשכ]{0,2}$""")
        val after = Regex("""^\s*($NUM)\s*($unitAlt)?""")
        var consumed = 0
        val covered = ArrayList<IntRange>()
        ms.forEachIndexed { k, m ->
            val segStart = minOf(consumed, m.start)
            val seg = text.substring(segStart, m.start)
            var amount: Double? = null
            var unit: String? = null
            before.find(seg)?.let { r ->
                val num = r.groupValues[1]; val u = r.groupValues[2]
                if (num.isNotEmpty() || u.isNotEmpty()) {
                    amount = num.toDoubleOrNull() ?: 1.0
                    unit = Units.synonyms[u.ifEmpty { null } ?: ""]
                    covered += (segStart + r.range.first) until m.start
                }
            }
            var end = m.end
            if (amount == null) {
                val nextStart = ms.getOrNull(k + 1)?.start ?: text.length
                val tail = text.substring(m.end, nextStart)
                after.find(tail)?.let { r ->
                    val hasUnit = r.groupValues[2].isNotEmpty()
                    if (hasUnit || k == ms.lastIndex) {
                        amount = r.groupValues[1].toDouble()
                        unit = Units.synonyms[r.groupValues[2]]
                        end = m.end + r.range.last + 1
                    }
                }
            }
            covered += m.start until end
            consumed = end
            val food = m.food
            val grams = if (amount == null) food.defaultGrams else food.gramsOf(amount!!, unit)
            val shownAmount = amount ?: food.defaultAmount
            val shownUnit = unit ?: food.defaultUnit
            items += ParsedFood(food, shownAmount, shownUnit, grams, text.substring(m.start, m.end))
        }
        // Words that were not understood (for feedback).
        val unknown = Regex("""[\p{L}'"%]+""").findAll(text)
            .filter { w -> covered.none { c -> c.first <= w.range.last && w.range.first <= c.last } }
            .map { it.value.trim('\'', '"') }
            .map { w -> if (w.length > 3 && w[0] in prefixes && w.substring(1) in stopWords) w.substring(1) else w }
            .filter { it.length >= 3 && it !in stopWords && Units.synonyms[it] == null }
            .distinct().toList()
        return ParseOut(items, unknown)
    }
}

// ======================= Logging model =======================

enum class TargetKind { SLOT, QUOTA, FREE, EXTRA }

data class Target(
    val kind: TargetKind,
    val slotId: String? = null,
    val optionIdx: Int = 0,
    val portionId: String? = null,
    val quotaId: String? = null,
)

data class LoggedItem(
    val foodId: String,
    val name: String,
    val grams: Double,
    val macros: Macros,
    val target: Target,
    val note: String? = null,
)

data class LogEntry(val time: Long, val text: String, val items: List<LoggedItem>)

data class DayLog(val date: String, val trainingOverride: Boolean?, val entries: List<LogEntry>) {
    val items: List<LoggedItem> get() = entries.flatMap { it.items }
}

// ======================= Day calculation =======================

data class PortionStatus(val portion: Portion, val fill: Double)

data class SlotStatus(
    val slot: MealSlot,
    val optionIdx: Int,
    val portions: List<PortionStatus>,
    val items: List<LoggedItem>,
) {
    val fill: Double get() = if (portions.isEmpty()) 0.0 else portions.sumOf { minOf(1.0, it.fill) } / portions.size
    val done: Boolean get() = fill >= 0.97
}

data class QuotaStatus(val quota: Quota, val used: Double) {
    val left: Double get() = if (quota.target <= 0) Double.POSITIVE_INFINITY else quota.target - used
    val over: Boolean get() = quota.target > 0 && used > (if (quota.max > 0) quota.max else quota.target) + 1e-6
}

data class DayStatus(
    val slots: List<SlotStatus>,
    val quotas: List<QuotaStatus>,
    val eaten: Macros,
    val remainingKcal: Double,
    val optionalKcal: Double,
    val warnings: List<String>,
)

data class Suggestion(val title: String, val subtitle: String, val items: List<Pair<Food, Double>>, val preferSlot: String? = null)

class DayCalc(val menu: Menu, foodList: List<Food>, val training: Boolean) {
    val foods: Map<String, Food> = foodList.associateBy { it.id }

    val activeSlots: List<MealSlot> = menu.slots.filter { it.cond.active(training) }.sortedBy { it.startMinutes }
    val activeQuotas: List<Quota> = menu.quotas.filter { it.cond.active(training) }

    fun slotAt(minutes: Int): MealSlot? = activeSlots.lastOrNull { it.startMinutes <= minutes } ?: activeSlots.firstOrNull()

    /** Fraction of a full portion that [grams] of [foodId] fills. */
    fun fraction(foodId: String, grams: Double, portion: Portion): Double {
        val choice = portion.choices.firstOrNull { c -> c.items.any { it.foodId == foodId } } ?: return 0.0
        val item = choice.items.first { it.foodId == foodId }
        return grams / item.grams / choice.items.size
    }

    private fun portionHas(p: Portion, foodId: String) = p.choices.any { c -> c.items.any { it.foodId == foodId } }

    /** Decide where an eaten food counts: a meal portion, a daily quota, free, or outside the menu. */
    fun assign(food: Food, grams: Double, minutes: Int, existing: List<LoggedItem>, preferSlot: String? = null): Pair<Target, String?> {
        menu.quotas.firstOrNull { food.id in it.foodIds }?.let { q ->
            return if (q.cond.active(training)) {
                val bf = activeSlots.firstOrNull()
                val note = if (q.notAtBreakfast && bf != null && slotAt(minutes)?.id == bf.id) "${q.name}: לא בבוקר" else null
                Target(TargetKind.QUOTA, quotaId = q.id) to note
            } else Target(TargetKind.EXTRA) to "${q.name}: ${q.note.ifEmpty { "לא היום" }}"
        }
        if (food.cat == FoodCat.FORBIDDEN) return Target(TargetKind.EXTRA) to "${food.name}: לא בתפריט (אסור)"
        if (food.cat == FoodCat.VEG || food.cat == FoodCat.FREE) return Target(TargetKind.FREE) to null

        data class Cand(val slot: MealSlot, val oi: Int, val portion: Portion)
        val cands = ArrayList<Cand>()
        for (s in activeSlots) s.options.forEachIndexed { oi, o ->
            o.portions.filter { portionHas(it, food.id) }.forEach { cands += Cand(s, oi, it) }
        }
        if (cands.isEmpty()) return Target(TargetKind.EXTRA) to "${food.name}: מחוץ לתפריט"
        val nowSlot = slotAt(minutes)?.id
        fun used(c: Cand) = existing.filter { it.target.kind == TargetKind.SLOT && it.target.slotId == c.slot.id }
        fun fill(c: Cand) = used(c).filter { it.target.portionId == c.portion.id && it.target.optionIdx == c.oi }
            .sumOf { fraction(it.foodId, it.grams, c.portion) }
        fun otherOptionUsed(c: Cand) = used(c).any { it.target.optionIdx != c.oi }
        val best = cands.sortedWith(
            compareByDescending<Cand> { it.slot.id == preferSlot }
                .thenBy { otherOptionUsed(it) }
                .thenBy { fill(it) + fraction(food.id, grams, it.portion) > 1.05 }
                .thenByDescending { fill(it) < 0.97 }
                .thenByDescending { it.slot.id == nowSlot }
                .thenByDescending { used(it).any { u -> u.target.optionIdx == it.oi } }
                .thenBy { abs(it.slot.startMinutes - minutes) },
        ).first()
        return Target(TargetKind.SLOT, best.slot.id, best.oi, best.portion.id) to null
    }

    fun makeItem(food: Food, grams: Double, minutes: Int, existing: List<LoggedItem>, preferSlot: String? = null): LoggedItem {
        val (t, note) = assign(food, grams, minutes, existing, preferSlot)
        return LoggedItem(food.id, food.name, grams, food.macros(grams), t, note)
    }

    /** All places this food could count (for the "tap to change" control). */
    fun alternatives(foodId: String): List<Target> {
        val out = ArrayList<Target>()
        for (s in activeSlots) s.options.forEachIndexed { oi, o ->
            o.portions.filter { portionHas(it, foodId) }.forEach { out += Target(TargetKind.SLOT, s.id, oi, it.id) }
        }
        activeQuotas.filter { foodId in it.foodIds }.forEach { out += Target(TargetKind.QUOTA, quotaId = it.id) }
        out += Target(TargetKind.FREE)
        out += Target(TargetKind.EXTRA)
        return out
    }

    fun targetLabel(t: Target): String = when (t.kind) {
        TargetKind.SLOT -> {
            val s = menu.slots.firstOrNull { it.id == t.slotId }
            val p = s?.options?.getOrNull(t.optionIdx)?.portions?.firstOrNull { it.id == t.portionId }
            if (s == null) "?" else if (p == null || p.name == s.name || s.options[t.optionIdx].portions.size == 1 && s.options.size == 1) s.name
            else "${s.name} · ${p.name}"
        }
        TargetKind.QUOTA -> menu.quotas.firstOrNull { it.id == t.quotaId }?.let { "מכסה: ${it.name}" } ?: "מכסה"
        TargetKind.FREE -> "חופשי"
        TargetKind.EXTRA -> "מחוץ לתפריט"
    }

    fun quotaUnits(item: LoggedItem, q: Quota): Double = item.grams / q.gramsPerUnit

    fun status(items: List<LoggedItem>): DayStatus {
        val slots = activeSlots.map { s ->
            val its = items.filter { it.target.kind == TargetKind.SLOT && it.target.slotId == s.id }
            val fills = s.options.mapIndexed { oi, o ->
                o.portions.map { p ->
                    PortionStatus(p, its.filter { it.target.optionIdx == oi && it.target.portionId == p.id }
                        .sumOf { fraction(it.foodId, it.grams, p) })
                }
            }
            val usedOptions = its.map { it.target.optionIdx }.distinct()
            val oi = when {
                usedOptions.size == 1 -> usedOptions[0].coerceIn(0, s.options.lastIndex)
                else -> fills.indices.maxByOrNull { i -> fills[i].sumOf { minOf(1.0, it.fill) } / maxOf(1, fills[i].size) } ?: 0
            }
            SlotStatus(s, oi, fills.getOrElse(oi) { emptyList() }, its)
        }
        val quotas = activeQuotas.map { q ->
            QuotaStatus(q, items.filter { it.target.kind == TargetKind.QUOTA && it.target.quotaId == q.id }.sumOf { quotaUnits(it, q) })
        }
        val eaten = items.fold(Macros()) { a, b -> a + b.macros }
        var remaining = 0.0
        var optional = 0.0
        for (st in slots) {
            val k = st.portions.sumOf { (1.0 - minOf(1.0, it.fill)) * avgKcal(it.portion) }
            if (st.slot.optional) optional += k else remaining += k
        }
        val warnings = ArrayList<String>()
        items.mapNotNull { it.note }.distinct().forEach { warnings += it }
        quotas.filter { it.over }.forEach { warnings += "${it.quota.name}: עברת את המכסה (${Speech.fmt(round1(it.used))} מתוך ${Speech.fmt(it.quota.target)})" }
        return DayStatus(slots, quotas, eaten, remaining, optional, warnings)
    }

    fun avgKcal(p: Portion): Double {
        if (p.choices.isEmpty()) return 0.0
        return p.choices.map { c -> c.items.sumOf { i -> foods[i.foodId]?.macros(i.grams)?.kcal ?: 0.0 } }.average()
    }

    fun choiceKcal(c: Choice): Double = c.items.sumOf { i -> foods[i.foodId]?.macros(i.grams)?.kcal ?: 0.0 }

    /** "What's left today" lines. */
    fun leftLines(st: DayStatus): List<String> {
        val out = ArrayList<String>()
        for (s in st.slots) {
            if (s.done) continue
            val parts = s.portions.filter { it.fill < 0.97 }.map { ps ->
                val r = 1.0 - minOf(1.0, ps.fill)
                val ex = example(ps.portion, r)
                val head = if (r > 0.97) ps.portion.name else "${fracText(r)} ${ps.portion.name}"
                if (ex != null) "$head (למשל $ex)" else head
            }
            if (parts.isNotEmpty()) out += "${s.slot.name}${if (s.slot.optional) " (לא חובה)" else ""}: ${parts.joinToString(" + ")}"
        }
        for (q in st.quotas) {
            if (q.quota.target <= 0) continue
            val left = q.quota.target - q.used
            if (left > 0.01) out += "${q.quota.emoji} ${q.quota.name}: עוד ${Speech.fmt(round1(left))} ${q.quota.unit}"
        }
        return out
    }

    /** An example amount for a fraction of a portion, e.g. "2 פיתות". */
    fun example(p: Portion, r: Double): String? {
        val c = p.choices.firstOrNull { it.items.size == 1 } ?: p.choices.firstOrNull() ?: return null
        if (c.items.size != 1) return if (r > 0.97) c.label else null
        val item = c.items[0]
        val food = foods[item.foodId] ?: return null
        return amountText(food, item.grams * r)
    }

    companion object {
        fun round1(v: Double) = (v * 10).roundToInt() / 10.0

        private val plural = mapOf("כף" to "כפות", "כפית" to "כפיות", "פרוסה" to "פרוסות", "כוס" to "כוסות",
            "גביע" to "גביעים", "משולש" to "משולשים", "קובייה" to "קוביות", "סוכרייה" to "סוכריות",
            "כדור" to "כדורים", "כוסית" to "כוסיות", "צלוחית" to "צלוחיות", "קערה" to "קערות", "מגש" to "מגשים",
            "ארוחה" to "ארוחות", "פחית" to "פחיות", "קופסה" to "קופסאות", "בקבוק" to "בקבוקים", "שקית" to "שקיות", "חופן" to "חופנים")

        /** Human amount: "380 ג' בשר רזה", "2 כפות גבינה 3%", "פיתה × 3". */
        fun amountText(food: Food, grams: Double): String {
            val unit = food.defaultUnit
            if (unit == "גרם") return "${(grams / 5).roundToInt() * 5} ג' ${food.name}"
            val n = ((grams / food.unitGrams(unit)) * 2).roundToInt() / 2.0
            if (n <= 0) return "${grams.roundToInt()} ג' ${food.name}"
            return if (unit == "יחידה") "${food.name} × ${Speech.fmt(n)}"
            else "${Speech.fmt(n)} ${if (n == 1.0 || n == 0.5) unit else plural[unit] ?: unit} ${food.name}"
        }

        fun fracText(r: Double): String = when {
            r > 0.97 -> "מנה מלאה"
            abs(r - 0.5) < 0.05 -> "חצי"
            abs(r - 0.25) < 0.04 -> "רבע"
            abs(r - 0.75) < 0.04 -> "3/4"
            abs(r - 1.0 / 3) < 0.04 -> "שליש"
            abs(r - 2.0 / 3) < 0.04 -> "2/3"
            else -> "${(r * 100).roundToInt()}%"
        }
    }

    // ---------------- SOS ----------------

    fun sos(st: DayStatus, minutes: Int): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        fun food(id: String) = foods[id]
        val now = slotAt(minutes)
        val isBreakfastTime = now != null && now.id == activeSlots.firstOrNull()?.id
        fun q(id: String) = st.quotas.firstOrNull { it.quota.id == id }

        q("chocolate")?.let { c ->
            val left = (c.quota.target - c.used).toInt()
            val f = food("chocolate")
            if (f != null && left >= 1 && !isBreakfastTime) {
                out += Suggestion("קוביית שוקולד 🍫", "נשארו לך $left קוביות היום", listOf(f to 5.0))
                if (left >= 2) out += Suggestion("2 קוביות שוקולד 🍫", "נשארו לך $left קוביות", listOf(f to 10.0))
            }
        }
        // Snack slot (optional) still open
        st.slots.firstOrNull { it.slot.id == "snack" && !it.done }?.let { s ->
            val r = 1.0 - s.fill
            s.slot.options.getOrNull(s.optionIdx)?.portions?.firstOrNull()?.choices
                ?.sortedByDescending { c -> c.items.any { foods[it.foodId]?.cat == FoodCat.FRUIT } }
                ?.take(4)?.forEach { c ->
                    val items = c.items.mapNotNull { i -> food(i.foodId)?.let { it to i.grams * r } }
                    out += Suggestion(c.label + (if (r < 0.97) " (${fracText(r)})" else ""), "ארוחת ביניים – עוד לא נוצלה", items, "snack")
                }
        }
        // Breakfast still open in the morning
        st.slots.firstOrNull { it.slot.id == "breakfast" && !it.done }?.let { s ->
            if (isBreakfastTime) {
                food("yogurt_protein")?.let { out += Suggestion("מעדן/יוגורט חלבון", "ארוחת בוקר", listOf(it to 200.0), "breakfast") }
                food("protein_bar")?.let { out += Suggestion("חטיף חלבון", "ארוחת בוקר (עד 250 קל')", listOf(it to 60.0), "breakfast") }
            }
        }
        // Post-workout dinner: ice cream from the carb portion
        st.slots.firstOrNull { it.slot.id == "dinner_training" }?.let { s ->
            val option1Used = s.items.any { it.target.optionIdx == 0 }
            val carb = s.slot.options.getOrNull(1)?.portions?.firstOrNull { it.id == "carbs" }
            if (!option1Used && carb != null) {
                val used = s.items.filter { it.target.optionIdx == 1 && it.target.portionId == "carbs" }
                    .sumOf { fraction(it.foodId, it.grams, carb) }
                val r = 1.0 - used
                val ice = food("ice_cream")
                if (ice != null && r > 0.1) {
                    val g = minOf(150.0, 300.0 * r)
                    out += Suggestion("גלידה ${g.roundToInt()} ג' 🍦", "מתוך מכסת הפחמימה של אחרי האימון", listOf(ice to g), "dinner_training")
                }
            }
        }
        q("candy")?.let { c ->
            val left = (c.quota.target - c.used).toInt()
            food("candy_sf")?.let { if (left >= 1) out += Suggestion("סוכרייה בלי סוכר 🍬", "נשארו $left", listOf(it to 3.0)) }
        }
        food("diet_drink")?.let { out += Suggestion("שתייה דיאט קרה 🥤", "חופשי", listOf(it to 330.0)) }
        food("gum")?.let { out += Suggestion("מסטיק בלי סוכר", "חופשי", listOf(it to 2.0)) }
        food("coffee")?.let { out += Suggestion("קפה/תה בלי סוכר ☕", "חופשי", listOf(it to 250.0)) }
        return out
    }
}

// ======================= Recipes =======================

data class Recipe(
    val id: String,
    val name: String,
    val ingredientsText: String,
    val items: List<ChoiceItem>,
    val instructions: String,
    val photoPath: String?,
    val tags: Set<String>,
)

object RecipeTags {
    val meals = listOf("בוקר", "צהריים", "ביניים", "ערב")
    val days = listOf("אחרי אימון", "בלי אימון")

    fun slotFor(tag: String, training: Boolean): String? = when (tag) {
        "בוקר" -> "breakfast"; "צהריים" -> "lunch"; "ביניים" -> "snack"
        "ערב" -> if (training) "dinner_training" else "dinner_rest"
        else -> null
    }

    fun mealTagForSlot(slotId: String?): String? = when (slotId) {
        "breakfast" -> "בוקר"; "lunch" -> "צהריים"; "snack" -> "ביניים"
        "dinner_rest", "dinner_training" -> "ערב"; else -> null
    }
}

fun DayCalc.recipeMacros(r: Recipe): Macros = r.items.fold(Macros()) { a, i -> a + (foods[i.foodId]?.macros(i.grams) ?: Macros()) }

/** Preferred slot for a recipe: a tagged meal that matches the current time, else its first tagged meal. */
fun DayCalc.recipeSlot(r: Recipe, minutes: Int): String? {
    val tagged = r.tags.mapNotNull { RecipeTags.slotFor(it, training) }.filter { id -> activeSlots.any { it.id == id } }
    val now = slotAt(minutes)?.id
    return if (now in tagged) now else tagged.firstOrNull()
}

fun DayCalc.recipeItems(r: Recipe, minutes: Int, existing: List<LoggedItem>): List<LoggedItem> {
    val prefer = recipeSlot(r, minutes)
    val acc = ArrayList(existing)
    return r.items.mapNotNull { i ->
        foods[i.foodId]?.let { f -> makeItem(f, i.grams, minutes, acc, prefer).also { acc += it } }
    }
}

/** How each ingredient counts in the menu, e.g. "220 ג' אנטריקוט → צהריים: מנה מלאה". */
fun DayCalc.countsAs(r: Recipe, minutes: Int): List<String> = recipeItems(r, minutes, emptyList()).map { it ->
    val food = foods[it.foodId]
    val amount = if (food != null) DayCalc.amountText(food, it.grams) else it.name
    val where = when (it.target.kind) {
        TargetKind.SLOT -> {
            val s = menu.slots.first { s -> s.id == it.target.slotId }
            val p = s.options[it.target.optionIdx].portions.first { p -> p.id == it.target.portionId }
            "${targetLabel(it.target)}: ${DayCalc.fracText(fraction(it.foodId, it.grams, p))}"
        }
        TargetKind.QUOTA -> menu.quotas.first { q -> q.id == it.target.quotaId }.let { q ->
            "מכסת ${q.name}: ${Speech.fmt(DayCalc.round1(it.grams / q.gramsPerUnit))} ${q.unit}"
        }
        TargetKind.FREE -> "חופשי"
        TargetKind.EXTRA -> it.note ?: "מחוץ לתפריט"
    }
    "$amount ← $where"
}

/** Does the recipe fit what is left today? */
fun DayCalc.fitsToday(r: Recipe, st: DayStatus, minutes: Int, existing: List<LoggedItem>): Boolean {
    val items = recipeItems(r, minutes, existing)
    if (items.any { it.target.kind == TargetKind.EXTRA }) return false
    val after = status(existing + items)
    val slotOk = after.slots.all { s -> s.portions.all { it.fill <= 1.05 } }
    val quotaOk = after.quotas.none { it.over }
    // Must add to something that was still open.
    return slotOk && quotaOk && st.slots.isNotEmpty()
}
