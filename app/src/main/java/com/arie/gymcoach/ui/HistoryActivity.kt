package com.arie.gymcoach.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.LinearLayout
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.data.HistoryStore
import com.arie.gymcoach.data.Session
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.setupWindow
import com.arie.gymcoach.ui.Ui.text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Simple history by date. Tap a workout for details, long-press to delete. */
class HistoryActivity : Activity() {
    private lateinit var store: HistoryStore
    private lateinit var list: LinearLayout
    private val dateFmt = SimpleDateFormat("EEEE dd/MM/yyyy · HH:mm", Locale.forLanguageTag("he-IL"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
        store = HistoryStore(this)
        val root = column(16)
        root.addView(text("היסטוריה", 24f, bold = true))
        list = column(0)
        root.addView(list)
        setContentView(scroll(root))
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        list.removeAllViews()
        val sessions = store.list()
        if (sessions.isEmpty()) {
            list.addView(text("עדיין אין אימונים שמורים.", 16f, Ui.MUTED), lp(top = dp(16)))
            return
        }
        for (s in sessions) {
            val c = card()
            val done = s.records.count { it.completed && it.kind != StepKind.WARMUP }
            val total = s.records.count { it.kind != StepKind.WARMUP }
            val mins = ((s.endedAt - s.startedAt) / 60000).coerceAtLeast(0)
            c.addView(text(dateFmt.format(Date(s.startedAt)), 17f, bold = true))
            c.addView(text("$mins דקות · $done/$total סטים" + if (s.finished) " · הושלם" else " · לא הושלם", 15f, Ui.MUTED),
                lp(top = dp(2)))
            c.setOnClickListener { showDetails(s) }
            c.setOnLongClickListener {
                AlertDialog.Builder(this).setTitle("למחוק את האימון?")
                    .setPositiveButton("מחק") { _, _ -> store.delete(s.startedAt); render() }
                    .setNegativeButton("ביטול", null).show()
                true
            }
            list.addView(c, lp(top = dp(10)))
        }
    }

    private fun showDetails(s: Session) {
        val sb = StringBuilder()
        var lastEx = ""
        for (r in s.records) {
            if (r.exerciseName != lastEx) {
                if (lastEx.isNotEmpty()) sb.append('\n')
                sb.append("■ ").append(r.exerciseName).append('\n')
                lastEx = r.exerciseName
            }
            val what = when (r.kind) {
                StepKind.WARMUP -> "חימום · ${r.reps} חזרות"
                StepKind.WORK -> "סט ${r.setNo} · ${r.reps} × ${Speech.weightDisplay(r.weight, r.weightMode)}"
                StepKind.SPRINT -> "מחזור ${r.setNo}"
            }
            sb.append(what)
            if (r.skipped) { sb.append(" · דולג\n"); continue }
            sb.append(" · ").append(if (r.kind == StepKind.SPRINT) "ספרינט " else "סט ").append(Speech.clock(r.setSec))
            sb.append(" · ").append(if (r.kind == StepKind.SPRINT) "הליכה " else "מנוחה ")
                .append(Speech.clock(r.restSec)).append(" (מתוכנן ").append(Speech.clock(r.restPlannedSec)).append(")")
            if (r.restResets > 0) sb.append(" · איפוס ×").append(r.restResets)
            sb.append('\n')
        }
        val tv = text(sb.toString(), 15f).apply { setTextIsSelectable(true); setPadding(dp(20), dp(12), dp(20), dp(12)) }
        AlertDialog.Builder(this)
            .setTitle(dateFmt.format(Date(s.startedAt)))
            .setView(scroll(tv))
            .setPositiveButton("סגור", null)
            .show()
    }
}
