package com.arie.gymcoach.ui

import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import com.arie.gymcoach.core.PlanChange
import com.arie.gymcoach.core.UpdateParser
import com.arie.gymcoach.data.PlanStore
import com.arie.gymcoach.service.WorkoutService
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.input
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text

/** Trainer updates (typed or dictated) → shown as before/after → saved only after confirmation. */
class PlanActivity : BaseActivity() {
    private lateinit var store: PlanStore
    private lateinit var input: EditText
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PlanStore(this)
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(topBar("עדכון מהמאמן", Ui.ORANGE, "→ חזרה"))
        val root = column(16)
        root.addView(text("הקלד, הדבק או הקלט את העדכון מאייל. למשל:\n" +
            "\"לחיצת חזה 20 בכל צד\" · \"פולי עליון 62, 55, 55, 47, 47\" · \"כתפיים 4 סטים של 10 37.5\" · " +
            "\"מסילה 8 מחזורים, שיפוע 12\"", 14f, Ui.MUTED))
        input = input("", "העדכון מאייל…", multiLine = true).apply { minLines = 3 }
        root.addView(input, lp(top = dp(10)))
        val r = row()
        r.addView(button("🎤 הקלטה", Ui.BLUE, 17f) {
            startVoice("הקרא את העדכון מאייל") { heard ->
                val cur = input.text.toString().trim()
                input.setText(if (cur.isEmpty()) heard else "$cur\n$heard")
                input.setSelection(input.text.length)
            }
        }, lp(w = 0, weight = 1f, side = dp(3)))
        r.addView(button("בדוק ועדכן", Ui.ORANGE, 17f) { parseAndConfirm() }, lp(w = 0, weight = 1f, side = dp(3)))
        root.addView(r, lp(top = dp(10)))
        root.addView(text("התוכנית הנוכחית", 20f, bold = true), lp(top = dp(22)))
        root.addView(text("לעריכה מהירה: גע בכותרת התרגיל במפת האימון.", 14f, Ui.MUTED))
        list = column(0)
        root.addView(list)
        root.addView(button("שחזור תוכנית ההתחלה", textSize = 15f) {
            dialog().setTitle("לשחזר את תוכנית ההתחלה?")
                .setMessage("כל השינויים שהוזנו יימחקו.")
                .setPositiveButton("שחזר") { _, _ -> store.resetToDefault(); changed() }
                .setNegativeButton("ביטול", null).show()
        }, lp(top = dp(20)))
        outer.addView(scroll(root), lp(h = 0, weight = 1f))
        setContentView(outer)
        renderPlan()
    }

    private fun changed() {
        renderPlan()
        WorkoutService.send(this, WorkoutService.ACTION_PLAN_CHANGED)
    }

    private fun renderPlan() {
        list.removeAllViews()
        store.load().exercises.forEachIndexed { i, ex ->
            val c = card()
            c.addView(text("${i + 1}. ${ex.icon} ${ex.name}", 17f, bold = true))
            c.addView(text(UpdateParser.describe(ex) + if (ex.warmup) " · + חימום" else "", 15f, Ui.MUTED), lp(top = dp(4)))
            list.addView(c, lp(top = dp(10)))
        }
    }

    private fun parseAndConfirm() {
        val plan = store.load()
        val res = UpdateParser.parse(input.text.toString(), plan)
        if (res.isEmpty) {
            val msg = if (res.unmatched.isNotEmpty()) "לא זיהיתי תרגיל או מספרים ב:\n" + res.unmatched.joinToString("\n")
            else "לא נמצא שינוי. כתוב שם תרגיל ואחריו משקל."
            dialog().setTitle("לא זוהה עדכון").setMessage(msg).setPositiveButton("אישור", null).show()
            return
        }
        confirm(res.changes, res.unmatched)
    }

    private fun confirm(changes: List<PlanChange>, unmatched: List<String>) {
        val sb = StringBuilder()
        for (c in changes) {
            sb.append("■ ").append(c.after.name).append('\n')
            sb.append("לפני: ").append(UpdateParser.describe(c.before)).append('\n')
            sb.append("אחרי: ").append(UpdateParser.describe(c.after)).append('\n')
            c.warnings.forEach { sb.append("⚠ ").append(it).append('\n') }
            sb.append('\n')
        }
        if (unmatched.isNotEmpty()) sb.append("⚠ לא זוהה: ").append(unmatched.joinToString(" | "))
        dialog().setTitle("לאשר את השינוי?")
            .setMessage(sb.toString().trim())
            .setPositiveButton("שמור") { _, _ ->
                val map = changes.associate { it.after.id to it.after }
                val plan = store.load()
                store.save(plan.copy(exercises = plan.exercises.map { map[it.id] ?: it }))
                input.setText("")
                changed()
                toast("התוכנית עודכנה")
            }
            .setNegativeButton("ביטול", null).show()
    }
}
