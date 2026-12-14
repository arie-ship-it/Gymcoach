package com.arie.gymcoach.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.arie.gymcoach.R
import com.arie.gymcoach.data.TrainingDay
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Opening screen: today's date + training-day line, and three big buttons. */
class HomeActivity : BaseActivity() {
    private lateinit var dayLine: TextView
    private lateinit var fitnessSub: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = column(20)
        dayLine = text("", 16f, Ui.MUTED)
        root.addView(dayLine)

        fitnessSub = bigButton(root, "כושר", R.drawable.ic_dumbbell, Ui.ORANGE) {
            startActivity(Intent(this, FitnessActivity::class.java))
        }
        bigButton(root, "תזונה", R.drawable.ic_plate, Ui.GREEN) {
            startActivity(Intent(this, NutritionActivity::class.java))
        }.text = "מה אכלתי ומה נשאר לי היום"
        bigButton(root, "מתכונים", R.drawable.ic_book, Ui.BLUE) {
            startActivity(Intent(this, RecipesActivity::class.java))
        }.text = "המנות שלי"

        root.addView(button("⚙ הגדרות", Ui.BG, 15f) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }, lp(w = Ui.WRAP, top = dp(10)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    /** A big rounded rectangle button; returns its subtitle view. */
    private fun bigButton(parent: LinearLayout, title: String, icon: Int, color: Int, onClick: () -> Unit): TextView {
        val b = row().apply {
            background = Ui.rounded(color, dp(28).toFloat())
            elevation = dp(4).toFloat()
            setPadding(dp(24), dp(16), dp(24), dp(16))
            isClickable = true
            foreground = getDrawable(android.R.drawable.list_selector_background)
            setOnClickListener { onClick() }
        }
        b.addView(ImageView(this).apply {
            setImageResource(icon); setColorFilter(Color.WHITE)
        }, LinearLayout.LayoutParams(dp(64), dp(64)))
        val col = column(0)
        col.addView(text(title, 34f, Color.WHITE, bold = true))
        val sub = text("", 15f, 0xEEFFFFFF.toInt())
        col.addView(sub)
        b.addView(col, lp(w = 0, weight = 1f, side = dp(18)))
        parent.addView(b, lp(h = 0, weight = 1f, top = dp(16)))
        return sub
    }

    override fun onResume() {
        super.onResume()
        val date = SimpleDateFormat("EEEE, d בMMMM", Locale.forLanguageTag("he-IL")).format(Date())
        val training = TrainingDay.isToday(this)
        dayLine.text = "$date  ·  " + if (training) "💪 היום יום אימון" else "🌿 היום יום מנוחה"
        fitnessSub.text = if (WorkoutService.running) "▶ אימון פעיל – לחץ לחזרה" else "מפת האימון שלי"
    }
}
