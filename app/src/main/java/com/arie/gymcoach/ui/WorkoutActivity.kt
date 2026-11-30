package com.arie.gymcoach.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import com.arie.gymcoach.core.Engine
import com.arie.gymcoach.core.Phase
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.data.Prefs
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.setupWindow
import com.arie.gymcoach.ui.Ui.text

/** The in-workout screen. Visible over the lock screen; one huge "restart rest" button. */
class WorkoutActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var progress: TextView
    private lateinit var exerciseName: TextView
    private lateinit var setInfo: TextView
    private lateinit var weight: TextView
    private lateinit var phaseLabel: TextView
    private lateinit var countdown: TextView
    private lateinit var nextUp: TextView
    private lateinit var pauseBtn: Button
    private lateinit var restartBtn: Button
    private var waitedForStart = 0

    private val refresh = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 250) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
        setShowWhenLocked(true)
        if (Prefs(this).keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = column(16)
        progress = text("", 14f, Ui.MUTED)
        exerciseName = text("", 24f, bold = true)
        setInfo = text("", 20f)
        weight = text("", 30f, Ui.ACCENT, bold = true)
        phaseLabel = text("", 18f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        countdown = text("", 72f, bold = true).apply { gravity = Gravity.CENTER }
        nextUp = text("", 15f, Ui.MUTED)

        root.addView(progress)
        root.addView(exerciseName, lp(top = dp(4)))
        root.addView(setInfo, lp(top = dp(2)))
        root.addView(weight, lp(top = dp(2)))
        root.addView(phaseLabel, lp(top = dp(14)))
        root.addView(countdown)
        root.addView(nextUp, lp(top = dp(4)))

        restartBtn = button("התחל מנוחה מחדש", Ui.REST, 28f) {
            WorkoutService.send(this, WorkoutService.ACTION_RESTART_REST)
        }
        root.addView(restartBtn, lp(h = 0, weight = 1f, top = dp(16)))

        val controls = row()
        controls.addView(button("הקודם", textSize = 18f) {
            WorkoutService.send(this, WorkoutService.ACTION_PREV)
        }, lp(w = 0, h = dp(76), weight = 1f, side = dp(4)))
        pauseBtn = button("השהה", textSize = 18f) { WorkoutService.send(this, WorkoutService.ACTION_PAUSE) }
        controls.addView(pauseBtn, lp(w = 0, h = dp(76), weight = 1f, side = dp(4)))
        controls.addView(button("הבא", textSize = 18f) {
            WorkoutService.send(this, WorkoutService.ACTION_NEXT)
        }, lp(w = 0, h = dp(76), weight = 1f, side = dp(4)))
        root.addView(controls, lp(top = dp(12)))

        root.addView(button("סיום אימון", Ui.CARD, 16f) { confirmStop() }, lp(h = dp(54), top = dp(10)))
        setContentView(root)
    }

    private fun confirmStop() {
        val e = WorkoutService.engine
        if (e == null || e.phase == Phase.DONE) { finish(); return }
        AlertDialog.Builder(this)
            .setTitle("לסיים את האימון?")
            .setMessage("מה שבוצע עד עכשיו נשמר בהיסטוריה.")
            .setPositiveButton("סיים") { _, _ -> WorkoutService.send(this, WorkoutService.ACTION_STOP); finish() }
            .setNegativeButton("ביטול", null)
            .show()
    }

    override fun onResume() { super.onResume(); waitedForStart = 0; handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }

    private fun render() {
        val e: Engine? = WorkoutService.engine
        if (e == null) {
            // The service may still be starting; give it a few seconds.
            if (++waitedForStart > 20) { finish(); return }
            exerciseName.text = "טוען…"
            return
        }
        if (e.phase == Phase.DONE) {
            progress.text = ""
            exerciseName.text = "האימון הסתיים"
            setInfo.text = "כל הכבוד! האימון נשמר בהיסטוריה."
            weight.text = ""; phaseLabel.text = ""; countdown.text = "✓"; nextUp.text = ""
            restartBtn.isEnabled = false; restartBtn.alpha = 0.4f
            return
        }
        val s = e.step ?: return
        val ex = e.exercise ?: return
        progress.text = "תרגיל ${s.exIndex + 1} מתוך ${e.plan.exercises.size} · ${ex.group}"
        exerciseName.text = ex.name
        when (s.kind) {
            StepKind.WARMUP -> { setInfo.text = "סט חימום · ${s.reps} חזרות"; weight.text = "משקל קל" }
            StepKind.WORK -> {
                setInfo.text = "סט ${s.setNo} מתוך ${s.totalSets} · ${s.reps} חזרות"
                weight.text = Speech.weightDisplay(s.weight, ex.weightMode)
            }
            StepKind.SPRINT -> {
                setInfo.text = "מחזור ${s.setNo} מתוך ${s.totalSets}"
                weight.text = "שיפוע ${Speech.fmt(ex.incline)} · מהירות ${Speech.fmt(ex.speed)}"
            }
        }
        val isSprint = s.kind == StepKind.SPRINT
        val (label, color) = when {
            e.paused -> "מושהה" to Ui.WARN
            isSprint && e.phase == Phase.WORK -> "ספרינט" to Ui.DANGER
            isSprint -> "הליכה" to Ui.REST
            e.phase == Phase.WORK -> "בסט (הערכה)" to Ui.ACCENT
            else -> "מנוחה" to Ui.REST
        }
        phaseLabel.text = label
        phaseLabel.setTextColor(color)
        countdown.text = Speech.clock(e.remainingSec())
        countdown.setTextColor(if (e.paused) Ui.WARN else Ui.TEXT)
        pauseBtn.text = if (e.paused) "המשך" else "השהה"
        restartBtn.text = if (isSprint) (if (e.phase == Phase.WORK) "ספרינט מההתחלה" else "הליכה מההתחלה") else "התחל מנוחה מחדש"

        val next = e.steps.getOrNull(e.index + 1)
        nextUp.text = when {
            next == null -> "אחרון באימון"
            next.exIndex != s.exIndex -> "הבא: ${e.plan.exercises[next.exIndex].name}"
            next.kind == StepKind.WORK -> "הבא: סט ${next.setNo} · ${next.reps} חזרות · ${Speech.weightDisplay(next.weight, ex.weightMode)}"
            else -> ""
        }
    }

    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }
}
