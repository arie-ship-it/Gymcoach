package com.arie.gymcoach.core

enum class StepKind { WARMUP, WORK, SPRINT }

/** One set (or one sprint+walk cycle) in the flattened workout. */
data class Step(
    val exIndex: Int,
    val kind: StepKind,
    val setNo: Int,       // 1-based within its kind (warm-up is always 1)
    val totalSets: Int,
    val reps: Int,
    val weight: Double?,
    val workSec: Int,     // estimated set time (or sprint time)
    val restSec: Int,     // rest after the set (or walk time)
)

enum class Phase { WORK, REST, DONE }

/** What happened in each set — saved to history. */
data class SetRecord(
    val exerciseName: String,
    val kind: StepKind,
    val setNo: Int,
    val reps: Int,
    val weight: Double?,
    val weightMode: WeightMode,
    val startedAtWall: Long,
    var setSec: Int = 0,
    val restPlannedSec: Int,
    var restSec: Int = 0,
    var restResets: Int = 0,
    var skipped: Boolean = false,
    var completed: Boolean = false,
)

fun buildSteps(plan: Plan): List<Step> {
    val out = ArrayList<Step>()
    plan.exercises.forEachIndexed { i, ex ->
        when (ex.type) {
            ExerciseType.INTERVALS -> for (c in 1..ex.cycles) {
                out += Step(i, StepKind.SPRINT, c, ex.cycles, 0, null, ex.sprintSec, ex.walkSec)
            }
            ExerciseType.STRENGTH -> {
                if (ex.sets.isEmpty()) return@forEachIndexed
                if (ex.warmup) {
                    out += Step(i, StepKind.WARMUP, 1, 1, Rules.WARMUP_REPS, null,
                        Rules.workSeconds(Rules.WARMUP_REPS), Rules.WARMUP_REST_SEC)
                }
                ex.sets.forEachIndexed { s, spec ->
                    out += Step(i, StepKind.WORK, s + 1, ex.sets.size, spec.reps, spec.weight,
                        Rules.workSeconds(spec.reps), Rules.restSeconds(spec.reps))
                }
            }
        }
    }
    return out
}

/**
 * The workout state machine. Time is injected so it can run in tests.
 * [clock] is monotonic milliseconds; [wall] is wall-clock milliseconds.
 * [speak] receives short Hebrew phrases.
 */
class Engine(
    val plan: Plan,
    private val clock: () -> Long,
    private val wall: () -> Long,
    private val speak: (String) -> Unit,
    var warnBeforeEnd: Boolean = true,
) {
    val steps: List<Step> = buildSteps(plan)
    val records = ArrayList<SetRecord>()
    val startedAtWall: Long = wall()

    var index = 0; private set
    var phase = Phase.WORK; private set
    var paused = false; private set

    private var phaseStart = 0L
    private var pausedAt = 0L
    private var workStartMono = 0L
    private var warned = false
    private var current: SetRecord? = null

    val step: Step? get() = steps.getOrNull(index)
    val exercise: Exercise? get() = step?.let { plan.exercises[it.exIndex] }

    fun start() {
        if (steps.isEmpty()) { phase = Phase.DONE; speak("אין תרגילים בתוכנית"); return }
        speak("מתחילים אימון. " + announce(0, isFirst = true))
        beginWork(0)
    }

    /** Seconds elapsed in the current phase. */
    fun elapsedSec(): Int {
        val now = if (paused) pausedAt else clock()
        return ((now - phaseStart) / 1000).toInt()
    }

    /** Planned length of the current phase in seconds. */
    fun phaseLengthSec(): Int {
        val s = step ?: return 0
        return if (phase == Phase.WORK) s.workSec else s.restSec
    }

    fun remainingSec(): Int = (phaseLengthSec() - elapsedSec()).coerceAtLeast(0)

    fun tick() {
        if (paused || phase == Phase.DONE) return
        val s = step ?: return
        val now = clock()
        val elapsedMs = now - phaseStart
        when (phase) {
            Phase.WORK -> if (elapsedMs >= s.workSec * 1000L) {
                if (index == steps.lastIndex && s.kind != StepKind.SPRINT) finish()
                else beginRest(speakIt = true)
            }
            Phase.REST -> {
                val remainingMs = s.restSec * 1000L - elapsedMs
                if (warnBeforeEnd && !warned && s.restSec >= 30 && remainingMs <= 10_000) {
                    warned = true
                    speak("עוד 10 שניות")
                }
                if (remainingMs <= 0) endRestAndAdvance(prefix = restEndPrefix(s))
            }
            Phase.DONE -> {}
        }
    }

    /** The big button: the set really ended now, so start the rest from now. */
    fun restartRest() {
        if (phase == Phase.DONE) return
        val s = step ?: return
        if (paused) resumeInternal()
        if (s.kind == StepKind.SPRINT) {
            // In intervals: restart the current sprint / walk from now.
            phaseStart = clock(); warned = false
            speak(if (phase == Phase.WORK) "ספרינט מההתחלה" else "הליכה מההתחלה, ${Speech.duration(s.restSec)}")
            return
        }
        if (phase == Phase.REST) current?.let { it.restResets++ }
        if (index == steps.lastIndex && phase == Phase.WORK) { finish(); return }
        beginRest(speakIt = false)
        speak("מנוחה מחדש, ${Speech.duration(s.restSec)}")
    }

    fun togglePause() {
        if (phase == Phase.DONE) return
        if (paused) { resumeInternal(); speak("ממשיכים") }
        else { paused = true; pausedAt = clock(); speak("השהיה") }
    }

    private fun resumeInternal() {
        if (!paused) return
        phaseStart += clock() - pausedAt
        paused = false
    }

    /** Skip forward: from a set → next set; from a rest → end the rest now. */
    fun next() {
        if (phase == Phase.DONE) return
        if (paused) resumeInternal()
        if (phase == Phase.WORK) current?.let { if (!it.completed) it.skipped = true }
        if (index >= steps.lastIndex) { finish(); return }
        closeCurrent()
        val target = index + 1
        speak(announce(target, isFirst = false))
        beginWork(target)
    }

    /** Go back: during a rest → repeat the set just done; during a set → the previous set. */
    fun prev() {
        if (phase == Phase.DONE) return
        if (paused) resumeInternal()
        val target = if (phase == Phase.REST) index else (index - 1).coerceAtLeast(0)
        if (phase == Phase.WORK) current?.let { if (!it.completed) it.skipped = true }
        closeCurrent()
        speak("חוזרים. " + announce(target, isFirst = false))
        beginWork(target)
    }

    fun stop() {
        if (phase == Phase.DONE) return
        closeCurrent()
        phase = Phase.DONE
        paused = false
    }

    // ---- internals ----

    private fun beginWork(i: Int) {
        index = i
        phase = Phase.WORK
        warned = false
        val now = clock()
        phaseStart = now
        workStartMono = now
        val s = steps[i]
        val ex = plan.exercises[s.exIndex]
        current = SetRecord(
            exerciseName = ex.name, kind = s.kind, setNo = s.setNo, reps = s.reps,
            weight = s.weight, weightMode = ex.weightMode, startedAtWall = wall(),
            restPlannedSec = s.restSec,
        ).also { records += it }
    }

    private fun beginRest(speakIt: Boolean) {
        val s = step ?: return
        val now = clock()
        phase = Phase.REST
        phaseStart = now
        warned = false
        current?.let {
            it.setSec = ((now - workStartMono) / 1000).toInt()
            it.completed = true
            it.skipped = false
        }
        if (!speakIt) return
        if (s.kind == StepKind.SPRINT) {
            speak("הליכה, ${Speech.duration(s.restSec)}")
        } else {
            val nextStep = steps.getOrNull(index + 1)
            var text = "מנוחה, ${Speech.duration(s.restSec)}"
            if (nextStep != null && nextStep.exIndex != s.exIndex) {
                text += ". הבא: ${plan.exercises[nextStep.exIndex].name}"
            }
            speak(text)
        }
    }

    private fun restEndPrefix(s: Step) = if (s.kind == StepKind.SPRINT) "ההליכה נגמרה. " else "המנוחה נגמרה. "

    private fun endRestAndAdvance(prefix: String) {
        closeCurrent()
        if (index >= steps.lastIndex) { finish(); return }
        val target = index + 1
        speak(prefix + announce(target, isFirst = false))
        beginWork(target)
    }

    /** Close the rest of the current record (if it was resting). */
    private fun closeCurrent() {
        val rec = current ?: return
        if (phase == Phase.REST) rec.restSec = ((clock() - phaseStart) / 1000).toInt()
        current = null
    }

    private fun finish() {
        current?.let { if (phase == Phase.WORK && !it.completed && !it.skipped) {
            it.setSec = ((clock() - workStartMono) / 1000).toInt(); it.completed = true
        } }
        closeCurrent()
        phase = Phase.DONE
        paused = false
        speak("האימון הסתיים. כל הכבוד!")
    }

    /** Spoken text announcing step [i]. */
    fun announce(i: Int, isFirst: Boolean): String {
        val s = steps[i]
        val ex = plan.exercises[s.exIndex]
        val prev = steps.getOrNull(i - 1)
        val newExercise = prev == null || prev.exIndex != s.exIndex
        val sb = StringBuilder()
        if (newExercise) sb.append(if (isFirst) "תרגיל ראשון: " else "התרגיל הבא: ").append(ex.name).append(". ")
        when (s.kind) {
            StepKind.WARMUP -> sb.append("סט חימום: ${s.reps} חזרות במשקל קל.")
            StepKind.WORK -> {
                if (!newExercise || ex.warmup) sb.append(ex.group).append(", ")
                sb.append(if (s.setNo == s.totalSets && s.totalSets > 1) "סט אחרון" else "סט ${s.setNo} מתוך ${s.totalSets}")
                sb.append(": ${s.reps} חזרות")
                val w = Speech.weight(s.weight, ex.weightMode)
                if (w.isNotEmpty()) sb.append(", ").append(w)
                sb.append(".")
            }
            StepKind.SPRINT -> {
                if (newExercise) sb.append("${s.totalSets} מחזורים. ")
                sb.append("ספרינט ${s.setNo} מתוך ${s.totalSets}: ")
                sb.append("שיפוע ${Speech.number(ex.incline)}, מהירות ${Speech.number(ex.speed)}, ")
                sb.append("${Speech.duration(s.workSec)}. קדימה!")
            }
        }
        return sb.toString()
    }
}
