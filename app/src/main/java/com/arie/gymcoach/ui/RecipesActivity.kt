package com.arie.gymcoach.ui

import android.os.Bundle
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import com.arie.gymcoach.core.nutrition.ChoiceItem
import com.arie.gymcoach.core.nutrition.DayCalc
import com.arie.gymcoach.core.nutrition.FoodParser
import com.arie.gymcoach.core.nutrition.LogEntry
import com.arie.gymcoach.core.nutrition.Recipe
import com.arie.gymcoach.core.nutrition.RecipeTags
import com.arie.gymcoach.core.nutrition.countsAs
import com.arie.gymcoach.core.nutrition.fitsToday
import com.arie.gymcoach.core.nutrition.recipeItems
import com.arie.gymcoach.core.nutrition.recipeMacros
import com.arie.gymcoach.core.nutrition.macros
import com.arie.gymcoach.data.FoodLogStore
import com.arie.gymcoach.data.FoodStore
import com.arie.gymcoach.data.Images
import com.arie.gymcoach.data.MenuStore
import com.arie.gymcoach.data.RecipeStore
import com.arie.gymcoach.data.TrainingDay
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

/** My own dishes: calories and how they count in the menu, filtered by meal and by what's left today. */
class RecipesActivity : BaseActivity() {
    private lateinit var store: RecipeStore
    private lateinit var content: LinearLayout
    private lateinit var calc: DayCalc
    private var mealFilter: String? = null
    private var fitsOnly = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = RecipeStore(this)
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(topBar("מתכונים", Ui.BLUE))
        content = column(14)
        outer.addView(scroll(content), lp(h = 0, weight = 1f))
        setContentView(outer)
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        calc = DayCalc(MenuStore(this).load(), FoodStore(this).all(), TrainingDay.isToday(this))
        val log = FoodLogStore(this).load().items
        val st = calc.status(log)
        val minutes = FoodLogStore.minutesNow()
        content.removeAllViews()

        content.addView(button("➕ מתכון חדש", Ui.BLUE, 17f) { edit(null) })

        val filters = row()
        filters.addView(chip("הכל", mealFilter == null, Ui.BLUE) { mealFilter = null; render() }, lp(w = Ui.WRAP, side = dp(3)))
        RecipeTags.meals.forEach { t ->
            filters.addView(chip(t, mealFilter == t, Ui.BLUE) { mealFilter = if (mealFilter == t) null else t; render() }, lp(w = Ui.WRAP, side = dp(3)))
        }
        content.addView(HorizontalScrollView(this).apply { addView(filters) }, lp(top = dp(12)))
        content.addView(chip("✓ רק מה שמתאים למה שנשאר לי היום", fitsOnly, Ui.GREEN) { fitsOnly = !fitsOnly; render() },
            lp(w = Ui.WRAP, top = dp(8)))

        val all = store.all()
        val shown = all.filter { r ->
            (mealFilter == null || mealFilter in r.tags) && (!fitsOnly || calc.fitsToday(r, st, minutes, log))
        }
        if (all.isEmpty()) {
            content.addView(text("עוד אין מתכונים. לחץ \"מתכון חדש\" והוסף מנה שאתה אוהב – למשל \"סלט חסה עם אנטריקוט\".", 15f, Ui.MUTED), lp(top = dp(16)))
        } else if (shown.isEmpty()) {
            content.addView(text("אין מתכון שמתאים לסינון הזה.", 15f, Ui.MUTED), lp(top = dp(16)))
        }
        shown.forEach { r -> content.addView(recipeCard(r, minutes), lp(top = dp(10))) }
    }

    private fun recipeCard(r: Recipe, minutes: Int): LinearLayout {
        val c = card()
        val top = row()
        val bmp = Images.load(this, r.photoPath, dp(64))
        if (bmp != null) top.addView(ImageView(this).apply {
            setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true; background = Ui.rounded(Ui.CARD, dp(14).toFloat())
        }, LinearLayout.LayoutParams(dp(64), dp(64)))
        else top.addView(text("🍽", 34f), lp(w = Ui.WRAP))
        val info = column(0)
        info.addView(text(r.name, 18f, bold = true))
        val m = calc.recipeMacros(r)
        info.addView(text("~${m.kcal.roundToInt()} קל' · חלבון ${m.protein.roundToInt()} ג'", 14f, Ui.MUTED))
        if (r.tags.isNotEmpty()) info.addView(text(r.tags.joinToString(" · "), 13f, Ui.BLUE))
        top.addView(info, lp(w = 0, weight = 1f, side = dp(12)))
        c.addView(top)
        calc.countsAs(r, minutes).take(2).forEach { c.addView(text(it, 13f, Ui.GREEN), lp(top = dp(2))) }
        c.isClickable = true
        c.setOnClickListener { details(r, minutes) }
        return c
    }

    private fun details(r: Recipe, minutes: Int) {
        val box = column(18)
        Images.load(this, r.photoPath, dp(320))?.let { b ->
            box.addView(ImageView(this).apply {
                setImageBitmap(b); scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true; background = Ui.rounded(Ui.CARD, dp(16).toFloat())
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(180)))
        }
        val m = calc.recipeMacros(r)
        box.addView(text(m.short(), 15f, bold = true), lp(top = dp(8)))
        box.addView(text("מרכיבים ואיך זה נספר בתפריט:", 15f, bold = true), lp(top = dp(10)))
        calc.countsAs(r, minutes).forEach { box.addView(text("• $it", 14f), lp(top = dp(2))) }
        if (r.instructions.isNotBlank()) {
            box.addView(text("הוראות:", 15f, bold = true), lp(top = dp(10)))
            box.addView(text(r.instructions, 14f))
        }
        lateinit var dlg: android.app.AlertDialog
        val actions = row()
        actions.addView(button("✅ אכלתי", Ui.GREEN, 15f) {
            val existing = FoodLogStore(this).load().items
            val items = calc.recipeItems(r, minutes, existing)
            FoodLogStore(this).add(LogEntry(System.currentTimeMillis(), r.name, items))
            toast("נרשם במפת התזונה: ${r.name}")
            dlg.dismiss(); render()
        }, lp(w = 0, weight = 1.3f, side = dp(3)))
        actions.addView(button("✏️ עריכה", textSize = 15f) { dlg.dismiss(); edit(r) }, lp(w = 0, weight = 1f, side = dp(3)))
        actions.addView(button("🗑", textSize = 15f) {
            dialog().setTitle("למחוק את \"${r.name}\"?").setPositiveButton("מחק") { _, _ ->
                store.delete(r.id); dlg.dismiss(); render()
            }.setNegativeButton("ביטול", null).show()
        }, lp(w = Ui.WRAP, side = dp(3)))
        box.addView(actions, lp(top = dp(14)))
        dlg = dialog().setTitle(r.name).setView(scroll(box)).setNegativeButton("סגור", null).create()
        dlg.show()
    }

    private fun edit(old: Recipe?) {
        val box = column(18)
        val name = input(old?.name ?: "", "שם המנה (למשל: סלט חסה עם אנטריקוט)")
        box.addView(label("שם")); box.addView(name, lp(top = dp(4)))
        val ingredients = input(old?.ingredientsText ?: "", "למשל: 220 גרם אנטריקוט, חסה, עגבנייה, כף רוטב פיצה", multiLine = true)
        box.addView(label("מרכיבים וכמויות"), lp(top = dp(10))); box.addView(ingredients, lp(top = dp(4)))
        val preview = text("", 14f, Ui.GREEN)
        box.addView(preview, lp(top = dp(4)))
        fun parsed() = FoodParser.parse(ingredients.text.toString(), calc.foods.values.toList())
        fun refresh() {
            val p = parsed()
            val lines = p.items.map { "• ${DayCalc.amountText(it.food, it.grams)} · ${it.food.macros(it.grams).kcal.roundToInt()} קל'" }
            val total = p.items.sumOf { it.food.macros(it.grams).kcal }
            preview.text = (lines + (if (p.items.isNotEmpty()) listOf("סה\"כ ~${total.roundToInt()} קל'") else emptyList()) +
                (if (p.unknown.isNotEmpty()) listOf("⚠ לא זוהה: ${p.unknown.joinToString(", ")}") else emptyList())).joinToString("\n")
        }
        ingredients.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) = refresh()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        refresh()
        val instructions = input(old?.instructions ?: "", "לא חובה", multiLine = true)
        box.addView(label("הוראות הכנה"), lp(top = dp(10))); box.addView(instructions, lp(top = dp(4)))

        var photo = old?.photoPath
        val photoRow = row()
        val photoInfo = text(if (photo != null) "📷 יש תמונה" else "", 14f, Ui.MUTED)
        photoRow.addView(button("📷 תמונה", textSize = 15f) { pickImage { p -> photo = p; photoInfo.text = "📷 יש תמונה" } }, lp(w = Ui.WRAP))
        photoRow.addView(button("הסר", textSize = 15f) { photo = null; photoInfo.text = "" }, lp(w = Ui.WRAP, side = dp(6)))
        photoRow.addView(photoInfo, lp(w = Ui.WRAP, side = dp(6)))
        box.addView(photoRow, lp(top = dp(10)))

        val tags = (old?.tags ?: emptySet()).toMutableSet()
        val tagRow1 = row(); val tagRow2 = row()
        fun drawTags() {
            tagRow1.removeAllViews(); tagRow2.removeAllViews()
            RecipeTags.meals.forEach { t -> tagRow1.addView(chip(t, t in tags, Ui.BLUE) { if (!tags.remove(t)) tags += t; drawTags() }, lp(w = Ui.WRAP, side = dp(2))) }
            RecipeTags.days.forEach { t -> tagRow2.addView(chip(t, t in tags, Ui.ORANGE) { if (!tags.remove(t)) tags += t; drawTags() }, lp(w = Ui.WRAP, side = dp(2))) }
        }
        drawTags()
        box.addView(label("תגיות (אפשר כמה)"), lp(top = dp(10)))
        box.addView(HorizontalScrollView(this).apply { addView(tagRow1) }, lp(top = dp(4)))
        box.addView(tagRow2, lp(top = dp(6)))

        val dlg = dialog().setTitle(if (old == null) "מתכון חדש" else "עריכת מתכון").setView(scroll(box))
            .setPositiveButton("שמור", null).setNegativeButton("ביטול", null).create()
        dlg.setOnShowListener {
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text.toString().trim()
                val items = parsed().items
                if (n.isEmpty()) { toast("צריך שם למנה"); return@setOnClickListener }
                if (items.isEmpty()) { toast("לא זיהיתי מרכיבים – כתוב למשל \"220 גרם אנטריקוט, חסה\""); return@setOnClickListener }
                store.upsert(Recipe(
                    id = old?.id ?: "r_${System.currentTimeMillis()}", name = n, ingredientsText = ingredients.text.toString(),
                    items = items.map { ChoiceItem(it.food.id, it.grams) }, instructions = instructions.text.toString(),
                    photoPath = photo, tags = tags,
                ))
                dlg.dismiss(); render()
            }
        }
        dlg.show()
    }
}
