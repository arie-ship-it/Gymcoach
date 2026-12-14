package com.arie.gymcoach.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {

    private class FakeClock { var t = 0L; fun adv(sec: Int) { t += sec * 1000L } }

    private fun engine(plan: Plan = DefaultPlan.create()): Triple<Engine, FakeClock, MutableList<String>> {
        val c = FakeClock()
        val said = mutableListOf<String>()
        val e = Engine(plan, { c.t }, { 1_700_000_000_000L + c.t }, { t, _ -> said += t })
        return Triple(e, c, said)
    }

    private fun run(e: Engine, c: FakeClock, sec: Int) { repeat(sec * 4) { c.t += 250; e.tick() } }

    @Test fun restTable() {
        assertEquals(120, Rules.restSeconds(6))
        assertEquals(90, Rules.restSeconds(8))
        assertEquals(60, Rules.restSeconds(10))
        assertEquals(50, Rules.restSeconds(15))
        assertEquals(50, Rules.restSeconds(20))
        assertEquals(15, Rules.workSeconds(6))
        assertEquals(30, Rules.workSeconds(15))
        assertTrue(Rules.workSeconds(8) in 15..30)
    }

    @Test fun speechFormatting() {
        assertEquals("17 וחצי קילו בכל צד", Speech.weight(17.5, WeightMode.PER_SIDE))
        assertEquals("35 קילו", Speech.weight(35.0, WeightMode.TOTAL))
        assertEquals("דקה וחצי", Speech.duration(90))
        assertEquals("2 דקות", Speech.duration(120))
        assertEquals("50 שניות", Speech.duration(50))
        assertEquals("דקה", Speech.duration(60))
    }

    @Test fun stepsIncludeWarmupsAndIntervals() {
        val steps = buildSteps(DefaultPlan.create())
        // 6 warm-ups + 5+5+4+3+3+3+3 sets + 6 sprints
        assertEquals(6 + 26 + 6, steps.size)
        assertEquals(StepKind.WARMUP, steps[0].kind)
        assertEquals(StepKind.WORK, steps[1].kind)
        assertEquals(StepKind.SPRINT, steps.last().kind)
    }

    @Test fun flowAnnouncesRestAndNextSet() {
        val (e, c, said) = engine()
        e.start()
        assertTrue(said[0], said[0].contains("לחיצת חזה במוט חופשי") && said[0].contains("חימום"))
        run(e, c, Rules.workSeconds(8))
        assertEquals(Phase.REST, e.phase)
        assertTrue(said.last().startsWith("מנוחה, דקה"))
        run(e, c, 60)
        assertEquals(Phase.WORK, e.phase)
        assertTrue(said.any { it == "עוד 10 שניות" })
        val ann = said.last()
        assertTrue(ann, ann.startsWith("המנוחה נגמרה") && ann.contains("סט 1 מתוך 5") &&
            ann.contains("6 חזרות") && ann.contains("17 וחצי קילו בכל צד"))
    }

    @Test fun restartRestCountsResetsAndExtendsSetTime() {
        val (e, c, _) = engine()
        e.start()
        run(e, c, 20)               // warm-up estimate is ~18s, now resting
        assertEquals(Phase.REST, e.phase)
        run(e, c, 10)
        e.restartRest()             // actually finished only now
        assertEquals(0, e.elapsedSec())
        assertEquals(1, e.records[0].restResets)
        assertTrue(e.records[0].setSec >= 29)
    }

    @Test fun pauseFreezesTimer() {
        val (e, c, _) = engine()
        e.start()
        run(e, c, 5)
        e.togglePause()
        run(e, c, 100)
        assertEquals(Phase.WORK, e.phase)
        assertEquals(5, e.elapsedSec())
        e.togglePause()
        run(e, c, 20)
        assertEquals(Phase.REST, e.phase)
    }

    @Test fun nextAndPrev() {
        val (e, c, _) = engine()
        e.start()
        e.next()
        assertEquals(1, e.index)
        assertTrue(e.records[0].skipped)
        run(e, c, 16)  // finish set 1 → rest
        assertEquals(Phase.REST, e.phase)
        e.prev()       // repeat set just done
        assertEquals(1, e.index); assertEquals(Phase.WORK, e.phase)
        e.prev()
        assertEquals(0, e.index)
    }

    @Test fun lastExerciseChangeAnnouncedAndWholeWorkoutFinishes() {
        val (e, c, said) = engine()
        e.start()
        run(e, c, 3 * 60 * 60)
        assertEquals(Phase.DONE, e.phase)
        assertTrue(said.last().contains("האימון הסתיים"))
        assertTrue(said.any { it.contains("הבא: פולי עליון באחיזה רחבה") })
        assertTrue(said.any { it.contains("ספרינט 1 מתוך 6") && it.contains("שיפוע 11") })
        assertTrue(said.any { it.startsWith("הליכה, 3 דקות") })
        assertTrue(e.records.all { it.completed })
    }

    @Test fun jumpToStationAndRest() {
        val (e, c, said) = engine()
        e.start()
        e.jumpTo(5, toRest = false)
        assertEquals(5, e.index); assertEquals(Phase.WORK, e.phase)
        assertTrue(e.records[0].skipped)
        run(e, c, 5)
        e.jumpTo(5, toRest = true)            // "finished the current set now"
        assertEquals(Phase.REST, e.phase); assertEquals(0, e.elapsedSec())
        assertTrue(said.last().startsWith("מנוחה"))
        e.jumpTo(2, toRest = true)            // back two sets, into a rest
        assertEquals(2, e.index); assertEquals(Phase.REST, e.phase)
        run(e, c, e.steps[2].restSec + 1)
        assertEquals(3, e.index); assertEquals(Phase.WORK, e.phase)
    }

    @Test fun userSpeechIsFlaggedAndAutoIsNot() {
        val c = FakeClock()
        val flags = mutableListOf<Boolean>()
        val e = Engine(DefaultPlan.create(), { c.t }, { c.t }, { _, byUser -> flags += byUser })
        e.start(); assertEquals(false, flags.last())
        e.jumpTo(3, false); assertEquals(true, flags.last())
        repeat(400) { c.t += 250; e.tick() }
        assertEquals(false, flags.last())
    }

    @Test fun updatePlanKeepsPositionAndChangesStationCount() {
        val (e, _, _) = engine()
        e.start()
        e.jumpTo(3, false)                    // chest set 3
        val before = e.steps.size
        val p = e.plan
        val chest = p.exercises[0]
        val more = chest.copy(sets = chest.sets + List(3) { SetSpec(10, 12.5) })
        e.updatePlan(p.copy(exercises = listOf(more) + p.exercises.drop(1)))
        assertEquals(before + 3, e.steps.size)
        assertEquals(3, e.index)
        assertEquals("chest", e.step!!.exId); assertEquals(3, e.step!!.setNo)
        // Remove sets so the current one disappears → stays on the last set of that exercise
        val fewer = chest.copy(sets = chest.sets.take(2))
        e.updatePlan(p.copy(exercises = listOf(fewer) + p.exercises.drop(1)))
        assertEquals("chest", e.step!!.exId); assertEquals(2, e.step!!.setNo)
    }

    @Test fun overridesChangeTiming() {
        val p = DefaultPlan.create()
        val ex = p.exercises[0].copy(setSec = 40, restSec = 150)
        val steps = buildSteps(p.copy(exercises = listOf(ex)))
        assertTrue(steps.filter { it.kind == StepKind.WORK }.all { it.workSec == 40 && it.restSec == 150 })
    }

    // ---------- parser ----------

    private val plan = DefaultPlan.create()
    private fun ex(id: String, p: Plan) = p.exercises.first { it.id == id }
    private fun apply(text: String): Pair<Plan, ParseResult> {
        val r = UpdateParser.parse(text, plan)
        val map = r.changes.associate { it.after.id to it.after }
        return Plan(plan.exercises.map { map[it.id] ?: it }) to r
    }

    @Test fun parseSingleWeightAllSets() {
        val (p, r) = apply("לחיצת חזה 20 בכל צד")
        assertEquals(1, r.changes.size)
        assertTrue(ex("chest", p).sets.all { it.weight == 20.0 })
        assertEquals(WeightMode.PER_SIDE, ex("chest", p).weightMode)
    }

    @Test fun parsePerSetWeights() {
        val (p, _) = apply("פולי עליון 62, 55, 55, 47, 47")
        assertEquals(listOf(62.0, 55.0, 55.0, 47.0, 47.0), ex("back", p).sets.map { it.weight })
        assertEquals(listOf(6, 6, 6, 8, 10), ex("back", p).sets.map { it.reps })
    }

    @Test fun parseMultipleExercisesAndHalf() {
        val (p, r) = apply("רגליים 120 120 110 110. כתפיים 37 וחצי קילו\nיד אחורית 45")
        assertEquals(3, r.changes.size)
        assertEquals(listOf(120.0, 120.0, 110.0, 110.0), ex("legs", p).sets.map { it.weight })
        assertTrue(ex("shoulders", p).sets.all { it.weight == 37.5 })
        assertTrue(ex("triceps", p).sets.all { it.weight == 45.0 })
        assertEquals(plan.exercises.first { it.id == "chest" }, ex("chest", p))
    }

    @Test fun parseSetsAndReps() {
        val (p, _) = apply("לחיצת כתפיים 4 סטים של 10 עם 30")
        val s = ex("shoulders", p).sets
        assertEquals(4, s.size)
        assertTrue(s.all { it.reps == 10 && it.weight == 30.0 })
    }

    @Test fun parseSpokenWordsAndPrefixes() {
        val (p, _) = apply("ובפולי עליון שישים")
        assertTrue(ex("back", p).sets.all { it.weight == 60.0 })
        val (p2, _) = apply("יד קדמית עשר")
        assertTrue(ex("biceps", p2).sets.all { it.weight == 10.0 })
    }

    @Test fun parseTreadmill() {
        val (p, _) = apply("מסילה 8 מחזורים, שיפוע 12, מהירות 10.5, הליכה 2 דקות")
        val t = ex("cardio", p)
        assertEquals(8, t.cycles); assertEquals(12.0, t.incline, 0.0)
        assertEquals(10.5, t.speed, 0.0); assertEquals(120, t.walkSec)
    }

    @Test fun parseUnknownIsReported() {
        val r = UpdateParser.parse("סקוואט 80", plan)
        assertTrue(r.isEmpty)
        assertEquals(1, r.unmatched.size)
    }

    @Test fun fewerWeightsThanSetsWarns() {
        val r = UpdateParser.parse("חזה 20, 17.5", plan)
        assertEquals(1, r.changes.size)
        assertTrue(r.changes[0].warnings.isNotEmpty())
        assertEquals(listOf(20.0, 17.5, 17.5, 15.0, 12.5), r.changes[0].after.sets.map { it.weight })
    }
}
