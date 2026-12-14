package com.arie.gymcoach.ui

import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.CheckBox
import android.widget.LinearLayout
import com.arie.gymcoach.data.Backup
import com.arie.gymcoach.data.Prefs
import com.arie.gymcoach.service.Speaker
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.chip
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : BaseActivity() {
    private var speaker: Speaker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(topBar("הגדרות"))
        val root = column(16)

        // Voice
        val voice = card()
        voice.addView(text("🔊 קול באימון", 18f, bold = true))
        fun check(label: String, value: Boolean, set: (Boolean) -> Unit) = CheckBox(this).apply {
            text = label; setTextColor(Ui.TEXT); textSize = 16f; typeface = Ui.run { context.typeface() }
            isChecked = value; setOnCheckedChangeListener { _, c -> set(c); WorkoutService.send(context, WorkoutService.ACTION_VOICE) }
        }
        voice.addView(check("השתק את כל ההודעות הקוליות", prefs.muted) { prefs.muted = it }, lp(top = dp(6)))
        voice.addView(check("להגיד \"עוד 10 שניות\" לפני סוף מנוחה", prefs.warnBeforeEnd) { prefs.warnBeforeEnd = it })
        voice.addView(check("להשאיר את המסך דלוק במסך הכושר", prefs.keepScreenOn) { prefs.keepScreenOn = it })
        val speedRow = row()
        fun drawSpeeds() {
            speedRow.removeAllViews()
            speedRow.addView(text("מהירות:", 15f, Ui.MUTED), lp(w = Ui.WRAP, side = dp(3)))
            listOf(Prefs.RATE_SLOW to "לאט", Prefs.RATE_NORMAL to "רגיל", Prefs.RATE_FAST to "מהר").forEach { (r, l) ->
                speedRow.addView(chip(l, kotlin.math.abs(prefs.speechRate - r) < 0.05f) {
                    prefs.speechRate = r; WorkoutService.send(this, WorkoutService.ACTION_VOICE); drawSpeeds()
                }, lp(w = Ui.WRAP, side = dp(3)))
            }
        }
        drawSpeeds()
        voice.addView(speedRow, lp(top = dp(8)))
        val testRow = row()
        testRow.addView(button("בדיקת קול", textSize = 15f) {
            val sp = speaker ?: Speaker(this) { p -> if (p != null) runOnUiThread { toast(p) } }.also { speaker = it }
            sp.rate = prefs.speechRate; sp.muted = false
            sp.say("לחיצת חזה, סט 1 מתוך 5: 6 חזרות, 17 וחצי קילו בכל צד.", flush = true)
        }, lp(w = 0, weight = 1f, side = dp(3)))
        testRow.addView(button("התקנת קול עברי", textSize = 15f) {
            runCatching { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
        }, lp(w = 0, weight = 1f, side = dp(3)))
        voice.addView(testRow, lp(top = dp(8)))
        root.addView(voice)

        // Training days
        val days = card()
        days.addView(text("💪 ימי אימון קבועים", 18f, bold = true))
        days.addView(text("משמש לתפריט (ארוחת ערב אחרי אימון). יום שבו התחלת אימון נחשב יום אימון גם בלי זה, ואפשר לשנות ידנית במסך התזונה.", 14f, Ui.MUTED))
        val dayRow = row()
        val names = listOf(1 to "א", 2 to "ב", 3 to "ג", 4 to "ד", 5 to "ה", 6 to "ו", 7 to "ש")
        fun drawDays() {
            dayRow.removeAllViews()
            names.forEach { (d, n) ->
                val on = d in prefs.trainingDays
                dayRow.addView(chip(n, on) {
                    prefs.trainingDays = if (on) prefs.trainingDays - d else prefs.trainingDays + d
                    drawDays()
                }, lp(w = 0, weight = 1f, side = dp(2)))
            }
        }
        drawDays()
        days.addView(dayRow, lp(top = dp(8)))
        root.addView(days, lp(top = dp(14)))

        // Backup
        val backup = card()
        backup.addView(text("💾 גיבוי ושחזור", 18f, bold = true))
        backup.addView(text("שומר קובץ אחד עם הכול: תוכנית, היסטוריה, תפריט, יומן אכילה, מתכונים ותמונות. כדאי לשמור עותק ב-Google Drive.", 14f, Ui.MUTED))
        val br = row()
        br.addView(button("גיבוי לקובץ", Ui.GREEN, 15f) {
            val name = "gymcoach-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip"
            createDocument(name, "application/zip") { uri ->
                runCatching { Backup.export(this, uri) }
                    .onSuccess { toast("הגיבוי נשמר") }.onFailure { toast("הגיבוי נכשל: ${it.message}") }
            }
        }, lp(w = 0, weight = 1f, side = dp(3)))
        br.addView(button("שחזור מגיבוי", textSize = 15f) {
            dialog().setTitle("לשחזר מגיבוי?")
                .setMessage("הנתונים מהקובץ יחליפו את הנתונים הנוכחיים באותם קבצים.")
                .setPositiveButton("בחר קובץ") { _, _ ->
                    openDocument { uri ->
                        runCatching { Backup.import(this, uri) }
                            .onSuccess { toast("שוחזרו $it קבצים") }.onFailure { toast("השחזור נכשל: ${it.message}") }
                    }
                }.setNegativeButton("ביטול", null).show()
        }, lp(w = 0, weight = 1f, side = dp(3)))
        backup.addView(br, lp(top = dp(8)))
        root.addView(backup, lp(top = dp(14)))

        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        root.addView(text("גרסה $version", 13f, Ui.MUTED), lp(top = dp(16)))

        outer.addView(scroll(root), lp(h = 0, weight = 1f))
        setContentView(outer)
    }

    override fun onDestroy() { speaker?.shutdown(); super.onDestroy() }
}
