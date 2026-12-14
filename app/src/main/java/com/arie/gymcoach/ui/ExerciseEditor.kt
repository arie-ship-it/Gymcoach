package com.arie.gymcoach.ui

import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.arie.gymcoach.core.Exercise
import com.arie.gymcoach.core.ExerciseType
import com.arie.gymcoach.core.Plan
import com.arie.gymcoach.core.Rules
import com.arie.gymcoach.core.SetSpec
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.WeightMode
import com.arie.gymcoach.data.Images
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.chip
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.input
import com.arie.gymcoach.ui.Ui.label
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text

/** One dialog to edit everything about an exercise. [exIndex] = -1 adds a new exercise. */
object ExerciseEditor {
    private val emojis = listOf("🏋️", "💪", "🦵", "🧗", "🙆", "🦾", "🧘", "🏃", "🚴", "🤸", "🚣", "🥊", "🎯", "⭐")

    private fun numbers(s: String): List<Double> =
        Regex("""\d+(?:\.\d+)?""").findAll(s.replace(" וחצי", ".5").replace(',', ' ')).map { it.value.toDouble() }.toList()

    fun show(a: BaseActivity, plan: Plan, exIndex: Int, onSave: (Plan) -> Unit) {
        val isNew = exIndex < 0
        val ex0 = if (isNew) Exercise(
            id = "ex_${System.currentTimeMillis()}", group = "", name = "", aliases = emptyList(),
            weightMode = WeightMode.TOTAL, warmup = true, sets = List(3) { SetSpec(10, null) }, icon = "🏋️",
        ) else plan.exercises[exIndex]

        var icon = ex0.icon
        var image = ex0.imagePath
        var sets = ex0.sets.toMutableList()
        var cycles = ex0.cycles

        val box = a.column(18)
        val name = a.input(ex0.name, "שם התרגיל")
        box.addView(a.label("שם")); box.addView(name, lp(top = a.dp(4)))
        val group = a.input(ex0.group, "שם קצר לדיבור (למשל: חזה)")
        box.addView(a.label("שם קצר (מה שנאמר בקול)"), lp(top = a.dp(10))); box.addView(group, lp(top = a.dp(4)))

        // Icon / photo
        box.addView(a.label("אייקון או תמונה"), lp(top = a.dp(12)))
        val preview = ImageView(a)
        val iconRow = a.row()
        lateinit var refreshIcons: () -> Unit
        refreshIcons = {
            iconRow.removeAllViews()
            val bmp = Images.load(a, image, a.dp(56))
            if (bmp != null) {
                preview.setImageBitmap(bmp)
                iconRow.addView(preview, LinearLayout.LayoutParams(a.dp(52), a.dp(52)).apply { marginEnd = a.dp(6) })
            }
            emojis.forEach { e ->
                iconRow.addView(a.chip(e, selected = image == null && e == icon) { icon = e; image = null; refreshIcons() },
                    lp(w = Ui.WRAP, side = a.dp(3)))
            }
        }
        refreshIcons()
        box.addView(HorizontalScrollView(a).apply { addView(iconRow) }, lp(top = a.dp(4)))
        val photoRow = a.row()
        photoRow.addView(a.button("📷 תמונה מהגלריה", textSize = 15f) {
            a.pickImage { p -> image = p; refreshIcons() }
        }, lp(w = 0, weight = 1f, side = a.dp(3)))
        photoRow.addView(a.button("הסר תמונה", textSize = 15f) { image = null; refreshIcons() }, lp(w = 0, weight = 1f, side = a.dp(3)))
        box.addView(photoRow, lp(top = a.dp(6)))

        val fields = HashMap<String, EditText>()
        var modeSel = ex0.weightMode
        val warm = CheckBox(a).apply { text = "סט חימום לפני התרגיל"; setTextColor(Ui.TEXT); isChecked = ex0.warmup }

        if (ex0.type == ExerciseType.INTERVALS) {
            val countText = a.text("$cycles", 22f, bold = true)
            box.addView(a.label("מחזורים"), lp(top = a.dp(12)))
            box.addView(stepper(a, countText, { cycles = (cycles - 1).coerceAtLeast(1); countText.text = "$cycles" },
                { cycles += 1; countText.text = "$cycles" }))
            fields["sprint"] = a.input("${ex0.sprintSec}", numeric = true)
            fields["walk"] = a.input("${ex0.walkSec}", numeric = true)
            fields["incline"] = a.input(Speech.fmt(ex0.incline), numeric = true)
            fields["speed"] = a.input(Speech.fmt(ex0.speed), numeric = true)
            listOf("sprint" to "ספרינט (שניות)", "walk" to "הליכה אחרי כל ספרינט (שניות)",
                "incline" to "שיפוע", "speed" to "מהירות (קמ\"ש)").forEach { (k, l) ->
                box.addView(a.label(l), lp(top = a.dp(10))); box.addView(fields.getValue(k), lp(top = a.dp(4)))
            }
        } else {
            val countText = a.text("${sets.size}", 22f, bold = true)
            val repsField = a.input(sets.joinToString(", ") { it.reps.toString() })
            val weightField = a.input(sets.joinToString(", ") { it.weight?.let(Speech::fmt) ?: "" }.trim(',', ' '),
                "ריק = בלי משקל")
            fun resize(n: Int) {
                val reps = numbers(repsField.text.toString()).map { it.toInt() }
                val ws = numbers(weightField.text.toString())
                sets = (0 until n).map { i ->
                    SetSpec(reps.getOrElse(i) { reps.lastOrNull() ?: 10 },
                        if (ws.size == 1) ws[0] else ws.getOrElse(i) { ws.lastOrNull() } )
                }.toMutableList()
                countText.text = "$n"
                repsField.setText(sets.joinToString(", ") { it.reps.toString() })
                if (ws.size > 1) weightField.setText(sets.joinToString(", ") { it.weight?.let(Speech::fmt) ?: "" })
            }
            box.addView(a.label("מספר סטים"), lp(top = a.dp(12)))
            box.addView(stepper(a, countText, { if (sets.size > 1) resize(sets.size - 1) }, { resize(sets.size + 1) }))
            box.addView(a.label("חזרות לכל סט (מספר אחד = לכל הסטים)"), lp(top = a.dp(10)))
            box.addView(repsField, lp(top = a.dp(4)))
            box.addView(a.label("משקל בק\"ג (מספר אחד = לכל הסטים)"), lp(top = a.dp(10)))
            box.addView(weightField, lp(top = a.dp(4)))
            fields["reps"] = repsField; fields["weight"] = weightField

            val modes = listOf(WeightMode.PER_SIDE to "בכל צד", WeightMode.TOTAL to "סך הכול", WeightMode.NONE to "בלי משקל")
            val modeRow = a.row()
            fun drawModes() {
                modeRow.removeAllViews()
                modes.forEach { (m, l) -> modeRow.addView(a.chip(l, m == modeSel) { modeSel = m; drawModes() }, lp(w = Ui.WRAP, side = a.dp(3))) }
            }
            drawModes()
            box.addView(modeRow, lp(top = a.dp(8)))

            val autoSet = Rules.workSeconds(sets.firstOrNull()?.reps ?: 8)
            val autoRest = Rules.restSeconds(sets.firstOrNull()?.reps ?: 8)
            fields["setSec"] = a.input(ex0.setSec?.toString() ?: "", "אוטומטי (~$autoSet)", numeric = true)
            fields["restSec"] = a.input(ex0.restSec?.toString() ?: "", "אוטומטי לפי חזרות (~$autoRest)", numeric = true)
            box.addView(a.label("משך הסט (שניות)"), lp(top = a.dp(12))); box.addView(fields.getValue("setSec"), lp(top = a.dp(4)))
            box.addView(a.label("מנוחה אחרי כל סט (שניות)"), lp(top = a.dp(10))); box.addView(fields.getValue("restSec"), lp(top = a.dp(4)))
            box.addView(warm, lp(top = a.dp(8)))
        }

        var result = plan
        fun build(): Exercise? {
            val n = name.text.toString().trim()
            if (n.isEmpty()) { a.toast("צריך שם לתרגיל"); return null }
            val g = group.text.toString().trim().ifEmpty { n.split(" ").first() }
            val aliases = (ex0.aliases + n + g).distinct()
            return if (ex0.type == ExerciseType.INTERVALS) ex0.copy(
                name = n, group = g, aliases = aliases, icon = icon, imagePath = image, cycles = cycles,
                sprintSec = fields["sprint"]!!.text.toString().toIntOrNull()?.coerceIn(5, 600) ?: ex0.sprintSec,
                walkSec = fields["walk"]!!.text.toString().toIntOrNull()?.coerceIn(10, 1200) ?: ex0.walkSec,
                incline = fields["incline"]!!.text.toString().toDoubleOrNull() ?: ex0.incline,
                speed = fields["speed"]!!.text.toString().toDoubleOrNull() ?: ex0.speed,
            ) else {
                val reps = numbers(fields["reps"]!!.text.toString()).map { it.toInt() }.filter { it > 0 }
                val ws = numbers(fields["weight"]!!.text.toString())
                val count = sets.size
                val newSets = (0 until count).map { i ->
                    SetSpec(reps.getOrElse(i) { reps.lastOrNull() ?: sets[i].reps },
                        when { modeSel == WeightMode.NONE || ws.isEmpty() -> null; ws.size == 1 -> ws[0]; else -> ws.getOrElse(i) { ws.last() } })
                }
                ex0.copy(
                    name = n, group = g, aliases = aliases, icon = icon, imagePath = image, sets = newSets,
                    weightMode = modeSel, warmup = warm.isChecked,
                    setSec = fields["setSec"]!!.text.toString().toIntOrNull()?.coerceIn(5, 300),
                    restSec = fields["restSec"]!!.text.toString().toIntOrNull()?.coerceIn(5, 900),
                )
            }
        }

        val dlg = a.dialog()
            .setTitle(if (isNew) "תרגיל חדש" else ex0.name)
            .setView(a.scroll(box))
            .setPositiveButton("שמור", null)
            .setNegativeButton("ביטול", null)
            .create()

        if (!isNew) {
            val manage = a.row()
            manage.addView(a.button("⬆ למעלה", textSize = 14f) {
                build()?.let { e -> result = move(plan, exIndex, e, -1); onSave(result); dlg.dismiss() }
            }, lp(w = 0, weight = 1f, side = a.dp(3)))
            manage.addView(a.button("⬇ למטה", textSize = 14f) {
                build()?.let { e -> result = move(plan, exIndex, e, +1); onSave(result); dlg.dismiss() }
            }, lp(w = 0, weight = 1f, side = a.dp(3)))
            manage.addView(a.button("🗑 מחק", Ui.RED, 14f) {
                a.dialog().setTitle("למחוק את \"${ex0.name}\"?")
                    .setPositiveButton("מחק") { _, _ ->
                        onSave(plan.copy(exercises = plan.exercises.filterIndexed { i, _ -> i != exIndex })); dlg.dismiss()
                    }.setNegativeButton("ביטול", null).show()
            }, lp(w = 0, weight = 1f, side = a.dp(3)))
            box.addView(manage, lp(top = a.dp(16)))
        }

        dlg.setOnShowListener {
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val e = build() ?: return@setOnClickListener
                val list = plan.exercises.toMutableList()
                if (isNew) list += e else list[exIndex] = e
                onSave(plan.copy(exercises = list))
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    private fun move(plan: Plan, i: Int, e: Exercise, d: Int): Plan {
        val list = plan.exercises.toMutableList()
        list[i] = e
        val j = (i + d).coerceIn(0, list.lastIndex)
        if (j != i) { val t = list[j]; list[j] = list[i]; list[i] = t }
        return plan.copy(exercises = list)
    }

    private fun stepper(a: BaseActivity, count: TextView, minus: () -> Unit, plus: () -> Unit): LinearLayout {
        val r = a.row()
        r.addView(a.button("−", textSize = 22f) { minus() }, LinearLayout.LayoutParams(a.dp(64), a.dp(52)))
        count.gravity = android.view.Gravity.CENTER
        r.addView(count, LinearLayout.LayoutParams(a.dp(64), a.dp(52)))
        r.addView(a.button("+", textSize = 22f) { plus() }, LinearLayout.LayoutParams(a.dp(64), a.dp(52)))
        return r
    }
}
