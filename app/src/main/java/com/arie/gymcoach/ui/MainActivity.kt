package com.arie.gymcoach.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.arie.gymcoach.core.Phase
import com.arie.gymcoach.core.UpdateParser
import com.arie.gymcoach.data.PlanStore
import com.arie.gymcoach.data.Prefs
import com.arie.gymcoach.service.Speaker
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.setupWindow
import com.arie.gymcoach.ui.Ui.text

class MainActivity : Activity() {
    private lateinit var startBtn: Button
    private lateinit var ttsWarning: TextView
    private lateinit var planBox: LinearLayout
    private var testSpeaker: Speaker? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
        val prefs = Prefs(this)
        val root = column(20)

        root.addView(text("מאמן קולי", 30f, bold = true))
        root.addView(text("אימון בקול, מעל המוזיקה", 15f, Ui.MUTED), lp(top = dp(2)))

        ttsWarning = text("", 15f, Ui.WARN).apply { visibility = TextView.GONE }
        root.addView(ttsWarning, lp(top = dp(12)))

        startBtn = button("התחל אימון", Ui.ACCENT, 26f) { startOrResume() }
        root.addView(startBtn, lp(h = dp(110), top = dp(20)))

        root.addView(button("תוכנית ועדכון משקלים") {
            startActivity(Intent(this, PlanActivity::class.java))
        }, lp(h = dp(70), top = dp(14)))
        root.addView(button("היסטוריה") {
            startActivity(Intent(this, HistoryActivity::class.java))
        }, lp(h = dp(70), top = dp(12)))

        // Settings
        val settings = card()
        settings.addView(text("הגדרות", 18f, bold = true))
        settings.addView(CheckBox(this).apply {
            text = "להגיד \"עוד 10 שניות\" לפני סוף מנוחה"; setTextColor(Ui.TEXT); textSize = 16f
            isChecked = prefs.warnBeforeEnd
            setOnCheckedChangeListener { _, c -> prefs.warnBeforeEnd = c }
        }, lp(top = dp(6)))
        settings.addView(CheckBox(this).apply {
            text = "להשאיר את המסך דלוק במסך האימון"; setTextColor(Ui.TEXT); textSize = 16f
            isChecked = prefs.keepScreenOn
            setOnCheckedChangeListener { _, c -> prefs.keepScreenOn = c }
        })
        val rateLabel = text("מהירות דיבור: ${"%.1f".format(prefs.speechRate)}", 15f, Ui.MUTED)
        settings.addView(rateLabel, lp(top = dp(8)))
        settings.addView(SeekBar(this).apply {
            max = 10; progress = ((prefs.speechRate - 0.5f) * 10).toInt().coerceIn(0, 10)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val r = 0.5f + p / 10f
                    prefs.speechRate = r
                    testSpeaker?.rate = r
                    rateLabel.text = "מהירות דיבור: ${"%.1f".format(r)}"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        val testRow = row()
        testRow.addView(button("בדיקת קול", textSize = 16f) {
            val sp = testSpeaker ?: Speaker(this) { p -> runOnUiThread { showTts(p) } }.also { testSpeaker = it }
            sp.rate = prefs.speechRate
            sp.say("לחיצת חזה, סט 1 מתוך 5: 6 חזרות, 17 וחצי קילו בכל צד.")
        }, lp(w = 0, weight = 1f, side = dp(4)))
        testRow.addView(button("התקנת קול עברי", textSize = 16f) {
            runCatching { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
        }, lp(w = 0, weight = 1f, side = dp(4)))
        settings.addView(testRow, lp(top = dp(8)))
        root.addView(settings, lp(top = dp(22)))

        planBox = card()
        root.addView(planBox, lp(top = dp(16)))

        setContentView(scroll(root))

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun showTts(problem: String?) {
        ttsWarning.text = problem ?: ""
        ttsWarning.visibility = if (problem == null) TextView.GONE else TextView.VISIBLE
    }

    private fun startOrResume() {
        val running = WorkoutService.engine?.let { it.phase != Phase.DONE } == true
        if (!running) WorkoutService.send(this, WorkoutService.ACTION_START)
        startActivity(Intent(this, WorkoutActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        val running = WorkoutService.engine?.let { it.phase != Phase.DONE } == true
        startBtn.text = if (running) "חזרה לאימון" else "התחל אימון"
        showTts(WorkoutService.ttsProblem)
        planBox.removeAllViews()
        planBox.addView(text("התוכנית הנוכחית", 18f, bold = true))
        PlanStore(this).load().exercises.forEachIndexed { i, ex ->
            planBox.addView(text("${i + 1}. ${ex.group} – ${ex.name}", 16f, bold = true), lp(top = dp(10)))
            planBox.addView(text(UpdateParser.describe(ex) + if (ex.warmup) " · + חימום" else "", 14f, Ui.MUTED))
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        testSpeaker?.shutdown()
        super.onDestroy()
    }
}
