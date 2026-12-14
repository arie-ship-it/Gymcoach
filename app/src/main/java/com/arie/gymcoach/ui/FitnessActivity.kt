package com.arie.gymcoach.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.arie.gymcoach.core.ExerciseType
import com.arie.gymcoach.core.Phase
import com.arie.gymcoach.core.Plan
import com.arie.gymcoach.core.SetSpec
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.core.buildSteps
import com.arie.gymcoach.data.PlanStore
import com.arie.gymcoach.data.Prefs
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.text

/**
 * Fitness: a status card on top and the whole workout as a map below.
 * Tapping a station/rest jumps there (or starts the workout from there).
 */
class FitnessActivity : BaseActivity(), WorkoutMapView.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: PlanStore
    private lateinit var prefs: Prefs
    private lateinit var map: WorkoutMapView
    private lateinit var scrollView: ScrollView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var phaseLabel: TextView
    private lateinit var countdown: TextView
    private lateinit var playBtn: Button
    private lateinit var stopBtn: Button
    private lateinit var muteBtn: Button
    private val speedBtns = ArrayList<Pair<Float, Button>>()
    private var plan: Plan = Plan(emptyList())
    private var lastFocus = ""

    private val refresh = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 250) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        store = PlanStore(this)
        prefs = Prefs(this)
        if (prefs.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(topBar("כושר", Ui.ORANGE))

        // Status card
        val status = card()
        val top = row()
        val info = column(0)
        title = text("", 19f, bold = true)
        sub = text("", 16f, Ui.MUTED)
        info.addView(title); info.addView(sub)
        top.addView(info, lp(w = 0, weight = 1f))
        val clock = column(0).apply { gravity = Gravity.CENTER_HORIZONTAL }
        phaseLabel = text("", 14f, Ui.MUTED, bold = true).apply { gravity = Gravity.CENTER }
        countdown = text("", 38f, bold = true).apply { gravity = Gravity.CENTER }
        clock.addView(phaseLabel); clock.addView(countdown)
        top.addView(clock, lp(w = Ui.WRAP))
        status.addView(top)

        val controls = row()
        playBtn = button("▶ התחל", Ui.ORANGE, 17f) { onPlay() }
        controls.addView(playBtn, lp(w = 0, weight = 1.4f, side = dp(3)))
        stopBtn = button("⏹ סיום", textSize = 15f) { confirmStop() }
        controls.addView(stopBtn, lp(w = 0, weight = 1f, side = dp(3)))
        muteBtn = button("🔊", textSize = 17f) { toggleMute() }
        controls.addView(muteBtn, lp(w = dp(56), side = dp(3)))
        status.addView(controls, lp(top = dp(10)))

        val speedRow = row()
        speedRow.addView(text("מהירות דיבור:", 14f, Ui.MUTED), lp(w = Ui.WRAP, side = dp(3)))
        listOf(Prefs.RATE_SLOW to "לאט", Prefs.RATE_NORMAL to "רגיל", Prefs.RATE_FAST to "מהר").forEach { (r, l) ->
            val b = button(l, textSize = 14f) { setRate(r) }
            speedBtns += r to b
            speedRow.addView(b, lp(w = 0, weight = 1f, side = dp(3)))
        }
        status.addView(speedRow, lp(top = dp(8)))
        root.addView(status, lp(side = dp(12)))

        // Map
        map = WorkoutMapView(this)
        map.listener = this
        val mapCol = column(0)
        mapCol.addView(map)
        val bottom = column(16)
        bottom.addView(button("➕ הוסף תרגיל", Ui.CARD_SOFT, 16f) {
            ExerciseEditor.show(this, plan, -1) { savePlan(it) }
        })
        val links = row()
        links.addView(button("📝 עדכון מהמאמן", textSize = 15f) {
            startActivity(Intent(this, PlanActivity::class.java))
        }, lp(w = 0, weight = 1f, side = dp(3)))
        links.addView(button("📊 היסטוריה", textSize = 15f) {
            startActivity(Intent(this, HistoryActivity::class.java))
        }, lp(w = 0, weight = 1f, side = dp(3)))
        bottom.addView(links, lp(top = dp(10)))
        mapCol.addView(bottom)
        scrollView = ScrollView(this).apply { addView(mapCol) }
        root.addView(scrollView, lp(h = 0, weight = 1f, top = dp(6)))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        plan = WorkoutService.engine?.takeIf { WorkoutService.running }?.plan ?: store.load()
        lastFocus = ""
        updateVoiceButtons()
        handler.post(refresh)
    }

    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun render() {
        val e = WorkoutService.engine
        val running = WorkoutService.running
        if (running && e != null) {
            plan = e.plan
            map.setData(e.plan, e.steps, e.index, e.phase, e.paused)
            val s = e.step
            val ex = e.exercise
            if (s != null && ex != null) {
                title.text = "${ex.icon} ${ex.name}"
                sub.text = when (s.kind) {
                    StepKind.WARMUP -> "חימום · ${s.reps} חזרות · משקל קל"
                    StepKind.WORK -> "סט ${s.setNo}/${s.totalSets} · ${s.reps} חזרות · ${Speech.weightDisplay(s.weight, ex.weightMode)}"
                    StepKind.SPRINT -> "מחזור ${s.setNo}/${s.totalSets} · שיפוע ${Speech.fmt(ex.incline)} · מהירות ${Speech.fmt(ex.speed)}"
                }
            }
            val isSprint = s?.kind == StepKind.SPRINT
            val (label, color) = when {
                e.paused -> "מושהה" to Ui.WARN
                isSprint && e.phase == Phase.WORK -> "ספרינט" to Ui.RED
                isSprint -> "הליכה" to Ui.BLUE
                e.phase == Phase.WORK -> "בסט" to Ui.ORANGE
                else -> "מנוחה" to Ui.BLUE
            }
            phaseLabel.text = label; phaseLabel.setTextColor(color)
            countdown.text = Speech.clock(e.remainingSec())
            countdown.setTextColor(if (e.paused) Ui.WARN else Ui.TEXT)
            playBtn.text = if (e.paused) "▶ המשך" else "❚❚ השהה"
            stopBtn.isEnabled = true; stopBtn.alpha = 1f
            val focus = "${e.index}/${e.phase}"
            if (focus != lastFocus) {
                lastFocus = focus
                scrollView.post { scrollView.smoothScrollTo(0, (map.focusY() - scrollView.height / 3).coerceAtLeast(0)) }
            }
        } else {
            val done = e != null && e.phase == Phase.DONE
            map.setData(plan, buildSteps(plan), if (done) Int.MAX_VALUE else -1, if (done) Phase.DONE else null, false)
            title.text = if (done) "🎉 האימון הסתיים" else "מוכן לאימון"
            sub.text = if (done) "כל הכבוד! נשמר בהיסטוריה." else "לחץ התחל, או גע בתחנה כדי להתחיל ממנה"
            phaseLabel.text = ""; countdown.text = ""
            playBtn.text = "▶ התחל"
            stopBtn.isEnabled = false; stopBtn.alpha = 0.4f
        }
    }

    private fun onPlay() {
        if (WorkoutService.running) WorkoutService.send(this, WorkoutService.ACTION_PAUSE)
        else WorkoutService.send(this, WorkoutService.ACTION_START)
    }

    private fun confirmStop() {
        if (!WorkoutService.running) return
        dialog().setTitle("לסיים את האימון?")
            .setMessage("מה שבוצע עד עכשיו נשמר בהיסטוריה.")
            .setPositiveButton("סיים") { _, _ -> WorkoutService.send(this, WorkoutService.ACTION_STOP) }
            .setNegativeButton("ביטול", null).show()
    }

    private fun toggleMute() {
        prefs.muted = !prefs.muted
        WorkoutService.send(this, WorkoutService.ACTION_VOICE)
        updateVoiceButtons()
        toast(if (prefs.muted) "הקול כבוי" else "הקול דולק")
    }

    private fun setRate(r: Float) {
        prefs.speechRate = r
        WorkoutService.send(this, WorkoutService.ACTION_VOICE)
        updateVoiceButtons()
    }

    private fun updateVoiceButtons() {
        muteBtn.text = if (prefs.muted) "🔇" else "🔊"
        muteBtn.background = Ui.rounded(if (prefs.muted) Ui.CARD_SOFT else Ui.CARD, dp(18).toFloat(), Ui.LINE)
        speedBtns.forEach { (r, b) ->
            val sel = kotlin.math.abs(prefs.speechRate - r) < 0.05f
            b.background = Ui.rounded(if (sel) Ui.ORANGE else Ui.CARD, dp(18).toFloat(), if (sel) null else Ui.LINE)
            b.setTextColor(if (sel) android.graphics.Color.WHITE else Ui.TEXT)
        }
    }

    // ---- map callbacks ----

    override fun onStation(index: Int) {
        if (WorkoutService.running) WorkoutService.send(this, WorkoutService.ACTION_JUMP, index, false)
        else WorkoutService.send(this, WorkoutService.ACTION_START, index, false)
    }

    override fun onRest(index: Int) {
        if (WorkoutService.running) WorkoutService.send(this, WorkoutService.ACTION_JUMP, index, true)
        else WorkoutService.send(this, WorkoutService.ACTION_START, index, true)
    }

    override fun onEdit(exIndex: Int) = ExerciseEditor.show(this, plan, exIndex) { savePlan(it) }

    override fun onSets(exIndex: Int, delta: Int) {
        val ex = plan.exercises.getOrNull(exIndex) ?: return
        val updated = if (ex.type == ExerciseType.INTERVALS) {
            ex.copy(cycles = (ex.cycles + delta).coerceAtLeast(1))
        } else {
            val sets = ex.sets.toMutableList()
            if (delta > 0) sets += sets.lastOrNull() ?: SetSpec(10, null)
            else if (sets.size > 1) sets.removeAt(sets.lastIndex)
            ex.copy(sets = sets)
        }
        savePlan(plan.copy(exercises = plan.exercises.toMutableList().also { it[exIndex] = updated }))
    }

    private fun savePlan(p: Plan) {
        store.save(p)
        plan = store.load()
        WorkoutService.send(this, WorkoutService.ACTION_PLAN_CHANGED)
        if (!WorkoutService.running) render()
    }
}
