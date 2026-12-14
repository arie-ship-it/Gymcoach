package com.arie.gymcoach.ui

import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.nutrition.Choice
import com.arie.gymcoach.core.nutrition.ChoiceItem
import com.arie.gymcoach.core.nutrition.DayCond
import com.arie.gymcoach.core.nutrition.Food
import com.arie.gymcoach.core.nutrition.FoodCat
import com.arie.gymcoach.core.nutrition.FoodParser
import com.arie.gymcoach.core.nutrition.Menu
import com.arie.gymcoach.data.FoodStore
import com.arie.gymcoach.data.MenuStore
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.chip
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.input
import com.arie.gymcoach.ui.Ui.label
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text
import kotlin.math.roundToInt

/** Edit the trainer's menu: meal times, the options in each portion, daily quotas, free/forbidden lists, own foods. */
class MenuEditActivity : BaseActivity() {
    private lateinit var store: MenuStore
    private lateinit var foods: FoodStore
    private lateinit var menu: Menu
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MenuStore(this); foods = FoodStore(this)
        menu = store.load()
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(topBar("עריכת תפריט", Ui.GREEN, "→ חזרה"))
        content = column(14)
        outer.addView(scroll(content), lp(h = 0, weight = 1f))
        setContentView(outer)
        render()
    }

    private fun save(m: Menu) { menu = m; store.save(m); render() }

    private fun foodName(id: String) = foods.all().firstOrNull { it.id == id }?.name ?: id

    private fun render() {
        content.removeAllViews()
        content.addView(text("כל שינוי נשמר מיד. בכל ארוחה: לחץ על אפשרות כדי לערוך אותה, או \"+ אפשרות\" להוספה.", 14f, Ui.MUTED))

        menu.slots.forEachIndexed { si, s ->
            val c = card()
            val head = row()
            head.addView(text(s.name, 19f, bold = true), lp(w = 0, weight = 1f))
            val cond = when (s.cond) { DayCond.TRAINING -> "ביום אימון"; DayCond.REST -> "ביום בלי אימון"; else -> "כל יום" }
            head.addView(text(cond, 13f, Ui.MUTED), lp(w = Ui.WRAP))
            c.addView(head)
            val timeRow = row()
            timeRow.addView(text("שעה:", 15f, Ui.MUTED), lp(w = Ui.WRAP))
            val time = input(s.time).apply { textDirection = android.view.View.TEXT_DIRECTION_LTR }
            time.setOnFocusChangeListener { _, has ->
                if (!has) {
                    val t = time.text.toString().trim()
                    if (Regex("""\d{1,2}:\d{2}""").matches(t) && t != s.time) save(menu.copy(slots = menu.slots.toMutableList().also { it[si] = s.copy(time = t) }))
                }
            }
            timeRow.addView(time, lp(w = dp(100), side = dp(8)))
            timeRow.addView(CheckBox(this).apply {
                text = "לא חובה"; setTextColor(Ui.TEXT); isChecked = s.optional
                setOnCheckedChangeListener { _, v -> save(menu.copy(slots = menu.slots.toMutableList().also { it[si] = s.copy(optional = v) })) }
            }, lp(w = Ui.WRAP))
            c.addView(timeRow, lp(top = dp(6)))

            s.options.forEachIndexed { oi, o ->
                if (o.name.isNotEmpty()) c.addView(text(o.name, 15f, Ui.ORANGE, bold = true), lp(top = dp(10)))
                o.portions.forEachIndexed { pi, p ->
                    c.addView(text(p.name, 15f, bold = true), lp(top = dp(8)))
                    p.choices.forEachIndexed { ci, ch ->
                        val r = row()
                        r.addView(button(ch.label, Ui.CARD, 14f) { editChoice(si, oi, pi, ci) }, lp(w = 0, weight = 1f))
                        r.addView(button("🗑", textSize = 13f) {
                            updateChoices(si, oi, pi) { it.removeAt(ci) }
                        }, lp(w = Ui.WRAP, side = dp(4)))
                        c.addView(r, lp(top = dp(4)))
                    }
                    c.addView(chip("+ אפשרות", false) { editChoice(si, oi, pi, -1) }, lp(w = Ui.WRAP, top = dp(6)))
                }
            }
            content.addView(c, lp(top = dp(12)))
        }

        // Quotas
        val qc = card()
        qc.addView(text("מכסות יומיות", 19f, bold = true))
        menu.quotas.forEachIndexed { qi, q ->
            val r = row()
            r.addView(text("${q.emoji} ${q.name}", 15f), lp(w = 0, weight = 1f))
            val target = input(if (q.target > 0) Speech.fmt(q.target) else "", "ללא", numeric = true)
            val max = input(if (q.max > 0) Speech.fmt(q.max) else "", "גג", numeric = true)
            fun commit() {
                val t = target.text.toString().toDoubleOrNull() ?: 0.0
                val m = max.text.toString().toDoubleOrNull() ?: 0.0
                if (t != q.target || m != q.max) save(menu.copy(quotas = menu.quotas.toMutableList().also { it[qi] = q.copy(target = t, max = m) }))
            }
            target.setOnFocusChangeListener { _, has -> if (!has) commit() }
            max.setOnFocusChangeListener { _, has -> if (!has) commit() }
            r.addView(target, lp(w = dp(70), side = dp(3)))
            r.addView(max, lp(w = dp(70), side = dp(3)))
            r.addView(text(q.unit, 13f, Ui.MUTED), lp(w = dp(60)))
            qc.addView(r, lp(top = dp(6)))
        }
        qc.addView(label("עמודה ראשונה: היעד היומי · שנייה: הגג המותר"), lp(top = dp(4)))
        content.addView(qc, lp(top = dp(12)))

        // Lists
        val lc = card()
        fun listField(title: String, value: String, set: (String) -> Menu) {
            lc.addView(text(title, 16f, bold = true), lp(top = dp(8)))
            val f = input(value, multiLine = true)
            f.setOnFocusChangeListener { _, has -> if (!has && f.text.toString() != value) save(set(f.text.toString())) }
            lc.addView(f, lp(top = dp(4)))
        }
        listField("✅ חופשי", menu.free) { menu.copy(free = it) }
        listField("⛔ אסור", menu.forbidden) { menu.copy(forbidden = it) }
        listField("ℹ️ הערות", menu.notes) { menu.copy(notes = it) }
        content.addView(lc, lp(top = dp(12)))

        // Own foods
        val fc = card()
        fc.addView(text("המזונות שלי", 19f, bold = true))
        fc.addView(text("מזון שהאפליקציה לא מכירה – מוסיפים כאן עם ערכים ל-100 גרם (מהתווית).", 14f, Ui.MUTED))
        foods.custom().forEach { f ->
            val r = row()
            r.addView(text("${f.name} · ${f.kcal.roundToInt()} קל'/100ג'", 15f), lp(w = 0, weight = 1f))
            r.addView(button("🗑", textSize = 13f) { foods.delete(f.id); render() }, lp(w = Ui.WRAP))
            fc.addView(r, lp(top = dp(4)))
        }
        fc.addView(button("+ מזון חדש", Ui.GREEN, 15f) { newFood() }, lp(top = dp(8)))
        content.addView(fc, lp(top = dp(12)))

        content.addView(button("שחזור לתפריט של המאמן", textSize = 15f) {
            dialog().setTitle("לשחזר את התפריט המקורי?").setMessage("השינויים שעשית בתפריט יימחקו (היומן נשאר).")
                .setPositiveButton("שחזר") { _, _ -> store.reset(); menu = store.load(); render() }
                .setNegativeButton("ביטול", null).show()
        }, lp(top = dp(16)))
    }

    private fun updateChoices(si: Int, oi: Int, pi: Int, f: (MutableList<Choice>) -> Unit) {
        val s = menu.slots[si]
        val o = s.options[oi]
        val p = o.portions[pi]
        val ch = p.choices.toMutableList().also(f)
        val np = p.copy(choices = ch)
        val no = o.copy(portions = o.portions.toMutableList().also { it[pi] = np })
        val ns = s.copy(options = s.options.toMutableList().also { it[oi] = no })
        save(menu.copy(slots = menu.slots.toMutableList().also { it[si] = ns }))
    }

    /** A choice is written as text, e.g. "380 גרם חזה עוף" or "פרוסת לחם קל ופרוסת צהובה". */
    private fun editChoice(si: Int, oi: Int, pi: Int, ci: Int) {
        val p = menu.slots[si].options[oi].portions[pi]
        val old = p.choices.getOrNull(ci)
        val box = column(18)
        box.addView(text("כתוב מה ובאיזו כמות זו מנה מלאה. למשל: \"380 גרם חזה עוף\" או \"פרוסת לחם קל ופרוסת צהובה\".", 14f, Ui.MUTED))
        val f = input(old?.label ?: "", "מנה מלאה…")
        box.addView(f, lp(top = dp(8)))
        val preview = text("", 14f, Ui.GREEN)
        box.addView(preview, lp(top = dp(6)))
        fun parse(): List<Pair<Food, Double>> = FoodParser.parse(f.text.toString(), foods.all()).items.map { it.food to it.grams }
        f.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) {
                val items = parse()
                preview.text = if (items.isEmpty()) "לא זוהה מזון" else items.joinToString("\n") { "• ${it.first.name}: ${it.second.roundToInt()} ג'" }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        if (old != null) preview.text = old.items.joinToString("\n") { "• ${foodName(it.foodId)}: ${it.grams.roundToInt()} ג'" }
        dialog().setTitle(p.name).setView(box)
            .setPositiveButton("שמור") { _, _ ->
                val items = parse()
                if (items.isEmpty()) { toast("לא זוהה מזון – לא נשמר"); return@setPositiveButton }
                val ch = Choice(f.text.toString().trim(), items.map { ChoiceItem(it.first.id, it.second) })
                updateChoices(si, oi, pi) { if (ci >= 0) it[ci] = ch else it += ch }
            }
            .setNegativeButton("ביטול", null).show()
    }

    private fun newFood() {
        val box = column(18)
        val name = input("", "שם (למשל: קרקר אורז)")
        val aliases = input("", "שמות נוספים, מופרדים בפסיק")
        val kcal = input("", "קלוריות ל-100 ג'", numeric = true)
        val p = input("", "חלבון ל-100 ג'", numeric = true)
        val c = input("", "פחמימה ל-100 ג'", numeric = true)
        val fat = input("", "שומן ל-100 ג'", numeric = true)
        val unit = input("", "יחידה (למשל: יחידה / פרוסה / כף)")
        val unitG = input("", "כמה גרם ביחידה", numeric = true)
        listOf(name, aliases, kcal, p, c, fat, unit, unitG).forEach { box.addView(it, lp(top = dp(6))) }
        var cat = FoodCat.OTHER
        val cats = listOf(FoodCat.PROTEIN to "חלבון", FoodCat.CARB to "פחמימה", FoodCat.FRUIT to "פרי", FoodCat.VEG to "ירק (חופשי)", FoodCat.OTHER to "אחר")
        val catRow = row()
        fun drawCats() {
            catRow.removeAllViews()
            cats.forEach { (k, l) -> catRow.addView(chip(l, k == cat) { cat = k; drawCats() }, lp(w = Ui.WRAP, side = dp(2))) }
        }
        drawCats()
        box.addView(android.widget.HorizontalScrollView(this).apply { addView(catRow) }, lp(top = dp(8)))
        dialog().setTitle("מזון חדש").setView(scroll(box))
            .setPositiveButton("שמור") { _, _ ->
                val n = name.text.toString().trim()
                val k = kcal.text.toString().toDoubleOrNull()
                if (n.isEmpty() || k == null) { toast("צריך שם וקלוריות"); return@setPositiveButton }
                val u = unit.text.toString().trim()
                val ug = unitG.text.toString().toDoubleOrNull()
                val units = if (u.isNotEmpty() && ug != null) mapOf(u to ug) else emptyMap()
                foods.add(Food(
                    id = "custom_${System.currentTimeMillis()}", name = n,
                    aliases = (listOf(n) + aliases.text.toString().split(',', '،').map { it.trim() }).filter { it.isNotEmpty() },
                    kcal = k, protein = p.text.toString().toDoubleOrNull() ?: 0.0, carbs = c.text.toString().toDoubleOrNull() ?: 0.0,
                    fat = fat.text.toString().toDoubleOrNull() ?: 0.0, cat = cat, units = units,
                    defaultUnit = if (units.isNotEmpty()) u else "גרם", defaultAmount = if (units.isNotEmpty()) 1.0 else 100.0, custom = true,
                ))
                render()
            }
            .setNegativeButton("ביטול", null).show()
    }

    override fun onPause() {
        currentFocus?.clearFocus()   // commit fields being edited
        super.onPause()
    }

}
