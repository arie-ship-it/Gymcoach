package com.arie.gymcoach.core

data class PlanChange(val before: Exercise, val after: Exercise, val warnings: List<String>)

data class ParseResult(val changes: List<PlanChange>, val unmatched: List<String>) {
    val isEmpty get() = changes.isEmpty()
}

/**
 * Turns a trainer's update (typed or dictated) into plan changes.
 *
 * Examples it understands:
 *  "לחיצת חזה 20 בכל צד"                 → all chest sets 20 kg per side
 *  "פולי עליון 62, 55, 55, 47, 47"        → per-set weights
 *  "רגליים 120 120 110 110"
 *  "כתפיים 4 סטים של 10 37.5"             → 4×10 at 37.5
 *  "יד קדמית 10 וחצי"                     → 10.5
 *  "מסילה 8 מחזורים, שיפוע 12, מהירות 10.5, הליכה 3 דקות, ספרינט 50 שניות"
 */
object UpdateParser {

    private val numberWords = mapOf(
        "אחד" to "1", "אחת" to "1", "שתיים" to "2", "שניים" to "2", "שתי" to "2",
        "שלוש" to "3", "שלושה" to "3", "ארבע" to "4", "ארבעה" to "4", "חמש" to "5",
        "חמישה" to "5", "שש" to "6", "שישה" to "6", "שבע" to "7", "שבעה" to "7",
        "שמונה" to "8", "תשע" to "9", "תשעה" to "9", "עשר" to "10", "עשרה" to "10",
        "עשרים" to "20", "שלושים" to "30", "ארבעים" to "40", "חמישים" to "50",
        "שישים" to "60", "שבעים" to "70", "שמונים" to "80", "תשעים" to "90", "מאה" to "100",
    )
    private val hebPrefixes = setOf('ב', 'ל', 'ו', 'ה', 'מ', 'ש', 'כ')
    private const val NUM = """\d+(?:\.\d+)?"""

    fun normalize(input: String): String {
        var t = " " + input.replace('\n', ' ').replace('״', '"').replace('׳', '\'') + " "
        // Words for numbers (whole words only).
        for ((w, d) in numberWords.entries.sortedByDescending { it.key.length }) {
            t = t.replace(Regex("""(?<=[\s,.;:])$w(?=[\s,.;:])"""), d)
        }
        // "17,5" written with a decimal comma (no space) → 17.5
        t = t.replace(Regex("""(\d+),(5|25|75)(?!\d)"""), "$1.$2")
        // "17 וחצי" / "17 חצי" → 17.5
        t = t.replace(Regex("""(\d+)\s*ו?חצי""")) { "${it.groupValues[1]}.5" }
        // Units are noise.
        t = t.replace(Regex("""ק"ג|קג|קילוגרם|קילו|kg""", RegexOption.IGNORE_CASE), " ")
        return t.replace(Regex("""\s+"""), " ")
    }

    private data class Mention(val start: Int, val end: Int, val exIndex: Int)

    private fun isLetter(c: Char) = c.isLetter()

    private fun findMentions(text: String, plan: Plan): List<Mention> {
        val all = ArrayList<Mention>()
        plan.exercises.forEachIndexed { i, ex ->
            for (alias in (ex.aliases + ex.name).distinct()) {
                var from = 0
                while (true) {
                    val pos = text.indexOf(alias, from, ignoreCase = true)
                    if (pos < 0) break
                    from = pos + 1
                    // Allow up to two attached Hebrew prefix letters, e.g. "ובפולי".
                    var p = pos - 1
                    var prefixes = 0
                    while (prefixes < 2 && p >= 0 && text[p] in hebPrefixes) { p--; prefixes++ }
                    val okBefore = p < 0 || !isLetter(text[p])
                    val after = text.getOrNull(pos + alias.length)
                    val okAfter = after == null || !isLetter(after)
                    if (okBefore && okAfter) all += Mention(pos, pos + alias.length, i)
                }
            }
        }
        // Longest first, no overlaps.
        val chosen = ArrayList<Mention>()
        for (m in all.sortedWith(compareByDescending<Mention> { it.end - it.start }.thenBy { it.start })) {
            if (chosen.none { m.start < it.end && it.start < m.end }) chosen += m
        }
        return chosen.sortedBy { it.start }
    }

    fun parse(input: String, plan: Plan): ParseResult {
        val text = normalize(input)
        val mentions = findMentions(text, plan)
        val unmatched = ArrayList<String>()
        if (mentions.isEmpty()) {
            if (text.isNotBlank()) unmatched += input.trim()
            return ParseResult(emptyList(), unmatched)
        }
        val lead = text.substring(0, mentions.first().start).trim(' ', ',', '.', ';', ':', '-')
        if (lead.any { it.isDigit() }) unmatched += lead

        // Merge segments that refer to the same exercise.
        val segments = LinkedHashMap<Int, StringBuilder>()
        mentions.forEachIndexed { k, m ->
            val end = mentions.getOrNull(k + 1)?.start ?: text.length
            segments.getOrPut(m.exIndex) { StringBuilder() }.append(' ').append(text.substring(m.end, end))
        }

        val changes = ArrayList<PlanChange>()
        for ((exIndex, seg) in segments) {
            val ex = plan.exercises[exIndex]
            val result = if (ex.type == ExerciseType.INTERVALS) applyIntervals(ex, seg.toString())
            else applyStrength(ex, seg.toString())
            if (result == null) unmatched += ex.name + seg.toString()
            else if (result.after != ex) changes += result
        }
        return ParseResult(changes, unmatched.map { it.trim() }.filter { it.isNotEmpty() })
    }

    private fun applyStrength(ex: Exercise, segIn: String): PlanChange? {
        var seg = " $segIn "
        val warnings = ArrayList<String>()
        var newCount: Int? = null
        var newReps: Int? = null

        // "4 סטים של 10" / "4 על 10" / "4x10"
        Regex("""(\d+)\s*(?:סטים|סטים של|סטים X|x|X|×|על)\s*(?:של\s*)?(\d+)(?:\s*חזרות)?""").find(seg)?.let {
            newCount = it.groupValues[1].toInt(); newReps = it.groupValues[2].toInt()
            seg = seg.removeRange(it.range).let { s -> " $s " }
        }
        if (newCount == null) Regex("""(\d+)\s*סטים""").find(seg)?.let {
            newCount = it.groupValues[1].toInt(); seg = seg.removeRange(it.range)
        }
        if (newReps == null) Regex("""(\d+)\s*חזרות""").find(seg)?.let {
            newReps = it.groupValues[1].toInt(); seg = seg.removeRange(it.range)
        }
        var mode = ex.weightMode
        if (Regex("""(בכל|לכל|כל)\s*צד""").containsMatchIn(seg)) mode = WeightMode.PER_SIDE
        if (Regex("""סך\s*הכל|סך\s*הכול|סה"כ|בסך""").containsMatchIn(seg)) mode = WeightMode.TOTAL

        // Explicit per-set reps list like "חזרות 6 6 6 8 10" is rare; remaining numbers are weights.
        val weights = Regex(NUM).findAll(seg).map { it.value.toDouble() }.toList()

        if (newCount == null && newReps == null && weights.isEmpty() && mode == ex.weightMode) return null

        val oldSets = ex.sets
        var count = newCount ?: oldSets.size
        if (newCount == null && weights.size > oldSets.size && weights.size > 1) count = weights.size
        if (count <= 0) return null

        val sets = (0 until count).map { i ->
            val old = oldSets.getOrNull(i) ?: oldSets.lastOrNull() ?: SetSpec(8, null)
            SetSpec(newReps ?: old.reps, old.weight)
        }.toMutableList()

        when {
            weights.isEmpty() -> {}
            weights.size == 1 -> for (i in sets.indices) sets[i] = sets[i].copy(weight = weights[0])
            weights.size >= sets.size -> for (i in sets.indices) sets[i] = sets[i].copy(weight = weights[i])
            else -> {
                for (i in weights.indices) sets[i] = sets[i].copy(weight = weights[i])
                warnings += "נמסרו ${weights.size} משקלים ל-${sets.size} סטים: שאר הסטים נשארו כמו קודם"
            }
        }
        val after = ex.copy(sets = sets, weightMode = if (mode == WeightMode.NONE && weights.isNotEmpty()) WeightMode.TOTAL else mode)
        return PlanChange(ex, after, warnings)
    }

    private fun applyIntervals(ex: Exercise, seg: String): PlanChange? {
        var e = ex
        var any = false
        fun num(re: String) = Regex(re).find(seg)?.groupValues?.get(1)?.toDouble()
        num("""שיפוע\s*($NUM)""")?.let { e = e.copy(incline = it); any = true }
        num("""מהירות\s*($NUM)""")?.let { e = e.copy(speed = it); any = true }
        (num("""($NUM)\s*מחזורים""") ?: num("""מחזורים\s*($NUM)"""))?.let { e = e.copy(cycles = it.toInt()); any = true }
        Regex("""הליכה\s*(?:של\s*)?($NUM)\s*(דקות|דקה|שניות)?""").find(seg)?.let {
            val v = it.groupValues[1].toDouble()
            e = e.copy(walkSec = if (it.groupValues[2] == "שניות") v.toInt() else (v * 60).toInt()); any = true
        }
        Regex("""ספרינט\s*(?:של\s*)?($NUM)\s*(דקות|דקה|שניות)?""").find(seg)?.let {
            val v = it.groupValues[1].toDouble()
            e = e.copy(sprintSec = if (it.groupValues[2].startsWith("דק")) (v * 60).toInt() else v.toInt()); any = true
        }
        // Segment starts right after the alias, so "ספרינט 50 שניות" when the alias itself was "ספרינט":
        if (!any) Regex("""^\s*($NUM)\s*שניות""").find(seg)?.let {
            e = e.copy(sprintSec = it.groupValues[1].toDouble().toInt()); any = true
        }
        return if (any) PlanChange(ex, e, emptyList()) else null
    }

    /** One-line summary of an exercise, used in the confirmation dialog and plan screen. */
    fun describe(ex: Exercise): String = when (ex.type) {
        ExerciseType.INTERVALS ->
            "${ex.cycles} מחזורים: ספרינט ${ex.sprintSec} שנ' (שיפוע ${Speech.fmt(ex.incline)}, מהירות ${Speech.fmt(ex.speed)}), הליכה ${Speech.clock(ex.walkSec)}"
        ExerciseType.STRENGTH -> {
            val reps = ex.sets.joinToString(", ") { it.reps.toString() }
            val w = if (ex.weightMode == WeightMode.NONE || ex.sets.all { it.weight == null }) ""
            else {
                val ws = ex.sets.map { it.weight?.let(Speech::fmt) ?: "-" }
                val unit = if (ex.weightMode == WeightMode.PER_SIDE) " ק\"ג בכל צד" else " ק\"ג"
                " | משקל: " + (if (ws.distinct().size == 1) ws[0] else ws.joinToString(", ")) + unit
            }
            "${ex.sets.size} סטים: $reps$w"
        }
    }
}
