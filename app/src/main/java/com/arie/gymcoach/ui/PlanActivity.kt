package com.arie.gymcoach.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import com.arie.gymcoach.core.Exercise
import com.arie.gymcoach.core.ExerciseType
import com.arie.gymcoach.core.PlanChange
import com.arie.gymcoach.core.SetSpec
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.UpdateParser
import com.arie.gymcoach.core.WeightMode
import com.arie.gymcoach.data.PlanStore
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.setupWindow
import com.arie.gymcoach.ui.Ui.text

/** Shows the plan; applies the trainer's updates (typed or dictated) after confirmation; manual edit per exercise. */
class PlanActivity : Activity() {
    private lateinit var store: PlanStore
    private lateinit var input: EditText
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
        store = PlanStore(this)
        val root = column(16)
        root.addView(text("עדכון מהמאמן", 24f, bold = true))
        root.addView(text("הקלד, הדבק או הקלט את העדכון מאייל. למשל:\n" +
            "\"לחיצת חזה 20 בכל צד\" · \"פולי עליון 62, 55, 55, 47, 47\" · \"כתפיים 4 סטים של 10 37.5\" · " +
            "\"מסילה 8 מחזורים, שיפוע 12\"", 14f, Ui.MUTED), lp(top = dp(4)))

        input = EditText(this).apply {
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            textDirection = EditText.TEXT_DIRECTION_RTL
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); textSize = 17f
            hint = "העדכון מאייל…"
            background = Ui.rounded(Ui.CARD, dp(12).toFloat())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        root.addView(input, lp(top = dp(10)))

        val r = row()
        r.addView(button("🎤 הקלטה", Ui.REST, 18f) { startVoice() }, lp(w = 0, h = dp(64), weight = 1f, side = dp(4)))
        r.addView(button("בדוק ועדכן", Ui.ACCENT, 18f) { parseAndConfirm() }, lp(w = 0, h = dp(64), weight = 1f, side = dp(4)))
        root.addView(r, lp(top = dp(10)))

        root.addView(text("התוכנית", 22f, bold = true), lp(top = dp(24)))
        list = column(0)
        root.addView(list)
        root.addView(button("שחזור תוכנית ההתחלה", textSize = 15f) {
            AlertDialog.Builder(this).setTitle("לשחזר את תוכנית ההתחלה?")
                .setMessage("כל השינויים שהוזנו יימחקו.")
                .setPositiveButton("שחזר") { _, _ -> store.resetToDefault(); renderPlan() }
                .setNegativeButton("ביטול", null).show()
        }, lp(top = dp(20)))
        setContentView(scroll(root))
        renderPlan()
    }

    private fun renderPlan() {
        list.removeAllViews()
        store.load().exercises.forEachIndexed { i, ex ->
            val c = card()
            c.addView(text("${i + 1}. ${ex.group} – ${ex.name}", 17f, bold = true))
            c.addView(text(UpdateParser.describe(ex) + if (ex.warmup) " · + חימום" else "", 15f, Ui.MUTED), lp(top = dp(4)))
            c.addView(button("עריכה", textSize = 15f) { editExercise(ex) }.apply {
                background = Ui.rounded(Ui.BG, dp(12).toFloat())
            }, lp(w = dp(120), top = dp(8)))
            list.addView(c, lp(top = dp(10)))
        }
    }

    // ---- voice ----

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VOICE || resultCode != RESULT_OK) return
        val heard = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        val cur = input.text.toString().trim()
        input.setText(if (cur.isEmpty()) heard else "$cur\n$heard")
        input.setSelection(input.text.length)
    }

    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "הקרא את העדכון מאייל")
        }
        try {
            @Suppress("DEPRECATION") startActivityForResult(i, REQ_VOICE)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "זיהוי דיבור לא זמין במכשיר. אפשר להקליד או להשתמש במיקרופון של המקלדת.", Toast.LENGTH_LONG).show()
        }
    }

    // ---- trainer update ----

    private fun parseAndConfirm() {
        val plan = store.load()
        val res = UpdateParser.parse(input.text.toString(), plan)
        if (res.isEmpty) {
            val msg = if (res.unmatched.isNotEmpty()) "לא זיהיתי תרגיל או מספרים ב:\n" + res.unmatched.joinToString("\n")
            else "לא נמצא שינוי. כתוב שם תרגיל ואחריו משקל."
            AlertDialog.Builder(this).setTitle("לא זוהה עדכון").setMessage(msg).setPositiveButton("אישור", null).show()
            return
        }
        confirm(res.changes, res.unmatched) { input.setText("") }
    }

    private fun confirm(changes: List<PlanChange>, unmatched: List<String> = emptyList(), onSaved: () -> Unit = {}) {
        val sb = StringBuilder()
        for (c in changes) {
            sb.append("■ ").append(c.after.name).append('\n')
            sb.append("לפני: ").append(UpdateParser.describe(c.before)).append('\n')
            sb.append("אחרי: ").append(UpdateParser.describe(c.after)).append('\n')
            if (c.before.warmup != c.after.warmup) sb.append("חימום: ").append(if (c.after.warmup) "כן" else "לא").append('\n')
            c.warnings.forEach { sb.append("⚠ ").append(it).append('\n') }
            sb.append('\n')
        }
        if (unmatched.isNotEmpty()) sb.append("⚠ לא זוהה: ").append(unmatched.joinToString(" | "))
        AlertDialog.Builder(this)
            .setTitle("לאשר את השינוי?")
            .setMessage(sb.toString().trim())
            .setPositiveButton("שמור") { _, _ ->
                val map = changes.associate { it.after.id to it.after }
                val plan = store.load()
                store.save(plan.copy(exercises = plan.exercises.map { map[it.id] ?: it }))
                renderPlan()
                onSaved()
                Toast.makeText(this, "התוכנית עודכנה", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    // ---- manual edit ----

    private fun field(label: String, value: String, parent: LinearLayout, numeric: Boolean = false): EditText {
        parent.addView(text(label, 14f, Ui.MUTED), lp(top = dp(10)))
        return EditText(this).apply {
            setText(value); setTextColor(Ui.TEXT); textSize = 17f
            textDirection = EditText.TEXT_DIRECTION_LTR
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else InputType.TYPE_CLASS_TEXT
            parent.addView(this)
        }
    }

    private fun numbers(s: String): List<Double> =
        Regex("""\d+(?:\.\d+)?""").findAll(s.replace(" וחצי", ".5")).map { it.value.toDouble() }.toList()

    private fun editExercise(ex: Exercise) {
        val box = column(20)
        val dialogView = scroll(box)
        if (ex.type == ExerciseType.INTERVALS) {
            val cycles = field("מספר מחזורים", ex.cycles.toString(), box, true)
            val sprint = field("ספרינט (שניות)", ex.sprintSec.toString(), box, true)
            val walk = field("הליכה (שניות, 120–240)", ex.walkSec.toString(), box, true)
            val incline = field("שיפוע", Speech.fmt(ex.incline), box, true)
            val speed = field("מהירות (קמ\"ש)", Speech.fmt(ex.speed), box, true)
            AlertDialog.Builder(this).setTitle(ex.name).setView(dialogView)
                .setPositiveButton("המשך") { _, _ ->
                    val after = ex.copy(
                        cycles = cycles.text.toString().toIntOrNull()?.coerceIn(1, 30) ?: ex.cycles,
                        sprintSec = sprint.text.toString().toIntOrNull()?.coerceIn(5, 600) ?: ex.sprintSec,
                        walkSec = walk.text.toString().toIntOrNull()?.coerceIn(10, 1200) ?: ex.walkSec,
                        incline = incline.text.toString().toDoubleOrNull() ?: ex.incline,
                        speed = speed.text.toString().toDoubleOrNull() ?: ex.speed,
                    )
                    if (after != ex) confirm(listOf(PlanChange(ex, after, emptyList())))
                }
                .setNegativeButton("ביטול", null).show()
            return
        }
        val reps = field("חזרות לכל סט (מופרד בפסיקים)", ex.sets.joinToString(", ") { it.reps.toString() }, box)
        val weights = field("משקל לכל סט בק\"ג (מופרד בפסיקים; משקל אחד = לכל הסטים)",
            ex.sets.joinToString(", ") { it.weight?.let(Speech::fmt) ?: "" }.trim(',', ' '), box)
        box.addView(text("סוג משקל", 14f, Ui.MUTED), lp(top = dp(10)))
        val modes = listOf(WeightMode.PER_SIDE to "בכל צד", WeightMode.TOTAL to "סך הכול", WeightMode.NONE to "ללא משקל")
        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        modes.forEachIndexed { i, (m, label) ->
            group.addView(RadioButton(this).apply {
                id = 100 + i; text = label; setTextColor(Ui.TEXT); isChecked = m == ex.weightMode
            })
        }
        box.addView(group)
        val warm = CheckBox(this).apply {
            text = "סט חימום לפני התרגיל"; setTextColor(Ui.TEXT); isChecked = ex.warmup
        }
        box.addView(warm, lp(top = dp(8)))

        AlertDialog.Builder(this).setTitle(ex.name).setView(dialogView)
            .setPositiveButton("המשך") { _, _ ->
                val r = numbers(reps.text.toString()).map { it.toInt() }.filter { it > 0 }
                if (r.isEmpty()) { Toast.makeText(this, "צריך לפחות סט אחד", Toast.LENGTH_LONG).show(); return@setPositiveButton }
                val w = numbers(weights.text.toString())
                val mode = modes[(group.checkedRadioButtonId - 100).coerceIn(0, 2)].first
                val sets = r.mapIndexed { i, rep ->
                    val wt = when {
                        mode == WeightMode.NONE -> null
                        w.isEmpty() -> null
                        w.size == 1 -> w[0]
                        else -> w.getOrElse(i) { w.last() }
                    }
                    SetSpec(rep, wt)
                }
                val after = ex.copy(sets = sets, weightMode = mode, warmup = warm.isChecked)
                if (after != ex) confirm(listOf(PlanChange(ex, after, emptyList())))
            }
            .setNegativeButton("ביטול", null).show()
    }

    companion object { private const val REQ_VOICE = 7 }
}
