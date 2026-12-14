package com.arie.gymcoach.ui

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.nutrition.DayCalc
import com.arie.gymcoach.core.nutrition.DayStatus
import com.arie.gymcoach.core.nutrition.FoodParser
import com.arie.gymcoach.core.nutrition.LogEntry
import com.arie.gymcoach.core.nutrition.SlotStatus
import com.arie.gymcoach.core.nutrition.TargetKind
import com.arie.gymcoach.data.FoodLogStore
import com.arie.gymcoach.data.FoodStore
import com.arie.gymcoach.data.MenuStore
import com.arie.gymcoach.data.TrainingDay
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.chip
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.input
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text
import kotlin.math.roundToInt

/** The day as a map of meals, daily quotas, free-text logging and an SOS button. */
class NutritionActivity : BaseActivity() {
    private lateinit var content: LinearLayout
    private lateinit var entry: EditText
    private lateinit var calc: DayCalc

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(topBar("תזונה", Ui.GREEN))
        content = column(14)
        outer.addView(scroll(content), lp(h = 0, weight = 1f))
        setContentView(outer)
        entry = input("", "מה אכלת? למשל: סלט, חזה עוף ושתי כפות גבינה", multiLine = true)
    }

    override fun onResume() { super.onResume(); render() }

    private fun newCalc(): DayCalc = DayCalc(MenuStore(this).load(), FoodStore(this).all(), TrainingDay.isToday(this))

    private fun render() {
        calc = newCalc()
        val log = FoodLogStore(this).load()
        val st = calc.status(log.items)
        val minutes = FoodLogStore.minutesNow()
        content.removeAllViews()

        // Training day toggle
        val tr = row()
        tr.addView(text("יום אימון כוח היום?", 15f, Ui.MUTED), lp(w = Ui.WRAP, side = dp(3)))
        tr.addView(chip("💪 כן", calc.training, Ui.ORANGE) { TrainingDay.setToday(this, true); render() }, lp(w = Ui.WRAP, side = dp(3)))
        tr.addView(chip("🌿 לא", !calc.training, Ui.GREEN) { TrainingDay.setToday(this, false); render() }, lp(w = Ui.WRAP, side = dp(3)))
        content.addView(tr)

        // Summary
        val sum = card(Ui.CARD)
        sum.addView(text("נאכלו היום ~${st.eaten.kcal.roundToInt()} קל'", 22f, bold = true))
        sum.addView(text("חלבון ${st.eaten.protein.roundToInt()} ג' · פחמימה ${st.eaten.carbs.roundToInt()} ג' · שומן ${st.eaten.fat.roundToInt()} ג'", 14f, Ui.MUTED))
        val rest = "נשאר לפי התפריט: ~${st.remainingKcal.roundToInt()} קל'" +
            if (st.optionalKcal > 1) " (+ ביניים עד ~${st.optionalKcal.roundToInt()})" else ""
        sum.addView(text(rest, 15f, Ui.GREEN, bold = true), lp(top = dp(4)))
        val left = calc.leftLines(st)
        sum.addView(text(if (left.isEmpty()) "🎉 סיימת את כל התפריט להיום!" else "מה נשאר לי היום:", 16f, bold = true), lp(top = dp(10)))
        left.forEach { sum.addView(text("• $it", 15f), lp(top = dp(3))) }
        st.warnings.forEach { sum.addView(text("⚠ $it", 14f, Ui.WARN), lp(top = dp(4))) }
        content.addView(sum, lp(top = dp(10)))

        // Free-text input
        val inCard = card(Ui.CARD)
        (entry.parent as? LinearLayout)?.removeView(entry)
        inCard.addView(entry)
        val ir = row()
        ir.addView(button("🎤", Ui.BLUE, 18f) {
            startVoice("מה אכלת?") { heard -> entry.setText(heard); logText() }
        }, lp(w = dp(64), side = dp(3)))
        ir.addView(button("✓ רשום", Ui.GREEN, 17f) { logText() }, lp(w = 0, weight = 1f, side = dp(3)))
        inCard.addView(ir, lp(top = dp(8)))
        content.addView(inCard, lp(top = dp(12)))

        // SOS
        content.addView(button("🆘  בא לי עכשיו משהו / מתוק", Ui.RED, 19f) { sos(st, minutes) }, lp(h = dp(64), top = dp(12)))

        // Day map
        content.addView(text("מפת היום", 20f, bold = true), lp(top = dp(18)))
        val nowSlot = calc.slotAt(minutes)?.id
        st.slots.forEachIndexed { i, s ->
            content.addView(slotRow(s, i == 0, i == st.slots.lastIndex, s.slot.id == nowSlot), lp(top = dp(0)))
        }

        // Quotas
        content.addView(text("מכסות יומיות", 20f, bold = true), lp(top = dp(18)))
        st.quotas.chunked(2).forEach { pair ->
            val r = row()
            pair.forEach { q -> r.addView(quotaTile(q), lp(w = 0, weight = 1f, side = dp(4))) }
            if (pair.size == 1) r.addView(android.view.View(this), lp(w = 0, weight = 1f, side = dp(4)))
            content.addView(r, lp(top = dp(8)))
        }

        // Today's log
        content.addView(text("היומן של היום", 20f, bold = true), lp(top = dp(18)))
        if (log.entries.isEmpty()) content.addView(text("עוד לא נרשם כלום היום.", 15f, Ui.MUTED))
        log.entries.sortedByDescending { it.time }.forEach { e -> content.addView(entryCard(e), lp(top = dp(8))) }

        val bottom = row()
        bottom.addView(button("📋 מה מותר / אסור", textSize = 15f) {
            dialog().setTitle("מה מותר ומה אסור")
                .setMessage("✅ חופשי:\n${calc.menu.free}\n\n⛔ אסור:\n${calc.menu.forbidden}\n\nℹ️ ${calc.menu.notes}")
                .setPositiveButton("סגור", null).show()
        }, lp(w = 0, weight = 1f, side = dp(3)))
        bottom.addView(button("✏️ עריכת תפריט", textSize = 15f) {
            startActivity(Intent(this, MenuEditActivity::class.java))
        }, lp(w = 0, weight = 1f, side = dp(3)))
        content.addView(bottom, lp(top = dp(18)))
    }

    private fun slotRow(s: SlotStatus, first: Boolean, last: Boolean, current: Boolean): LinearLayout {
        val r = row().apply { gravity = android.view.Gravity.TOP }
        val node = RailNode(this).apply {
            fill = s.fill.toFloat(); this.current = current && !s.done; this.first = first; this.last = last
            color = if (s.slot.optional) Ui.BLUE else Ui.GREEN; label = s.slot.time
        }
        r.addView(node, LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.MATCH_PARENT))
        val c = card(if (current && !s.done) Ui.CARD_SOFT else Ui.CARD)
        c.addView(text(s.slot.name + if (s.slot.optional) " (לא חובה)" else "", 18f, bold = true))
        if (s.slot.note.isNotEmpty()) c.addView(text(s.slot.note, 13f, Ui.MUTED))
        if (s.items.isNotEmpty()) {
            c.addView(text("אכלתי: " + s.items.joinToString(", ") { DayCalc.amountText(calc.foods[it.foodId] ?: return@joinToString it.name, it.grams) }, 14f), lp(top = dp(4)))
        }
        val missing = s.portions.filter { it.fill < 0.97 }
        if (missing.isEmpty()) c.addView(text("✓ הושלם", 15f, Ui.GREEN, bold = true), lp(top = dp(4)))
        else missing.forEach { ps ->
            val rem = 1.0 - minOf(1.0, ps.fill)
            val ex = calc.example(ps.portion, rem)
            val head = if (rem > 0.97) ps.portion.name else "${DayCalc.fracText(rem)} ${ps.portion.name}"
            c.addView(text("נשאר: $head" + (ex?.let { " · למשל $it" } ?: ""), 14f, Ui.GREEN), lp(top = dp(4)))
        }
        if (s.slot.options.size > 1) c.addView(text("${s.slot.options[s.optionIdx].name}", 13f, Ui.MUTED), lp(top = dp(2)))
        c.isClickable = true
        c.setOnClickListener { slotDialog(s) }
        r.addView(c, lp(w = 0, weight = 1f, top = dp(8)))
        r.setPadding(0, 0, 0, dp(4))
        return r
    }

    /** Quick logging from the menu: tap a choice → full / half / other amount. */
    private fun slotDialog(s: SlotStatus) {
        val box = column(16)
        s.slot.options.forEachIndexed { oi, o ->
            if (o.name.isNotEmpty()) box.addView(text(o.name, 17f, Ui.ORANGE, bold = true), lp(top = dp(10)))
            o.portions.forEach { p ->
                val fill = if (oi == s.optionIdx) s.portions.firstOrNull { it.portion.id == p.id }?.fill ?: 0.0 else 0.0
                box.addView(text("${p.name}${if (fill > 0.01) " · נוצל ${DayCalc.fracText(minOf(1.0, fill))}" else ""}", 16f, bold = true), lp(top = dp(8)))
                p.choices.forEach { ch ->
                    box.addView(button("${ch.label}  ·  ${calc.choiceKcal(ch).roundToInt()} קל'", textSize = 14f) {
                        val items = ch.items.mapNotNull { i -> calc.foods[i.foodId]?.let { it to i.grams } }
                        dialog().setTitle(ch.label)
                            .setItems(arrayOf("אכלתי מנה מלאה", "אכלתי חצי מנה", "כמות אחרת…")) { _, w ->
                                when (w) {
                                    0 -> LogDialog.show(this, calc, items, ch.label, preferSlot = s.slot.id) { render() }
                                    1 -> LogDialog.show(this, calc, items.map { it.first to it.second / 2 }, ch.label, preferSlot = s.slot.id) { render() }
                                    else -> LogDialog.show(this, calc, items.map { it.first to it.second / 4 }, ch.label, preferSlot = s.slot.id) { render() }
                                }
                            }.show()
                    }, lp(top = dp(4)))
                }
            }
        }
        if (s.items.isNotEmpty()) {
            box.addView(text("נרשם בארוחה הזו", 16f, bold = true), lp(top = dp(14)))
            s.items.forEach { it -> box.addView(text("• ${it.name} – ${it.grams.roundToInt()} ג' (${it.macros.kcal.roundToInt()} קל')", 14f)) }
            box.addView(text("למחיקה: ביומן של היום למטה.", 13f, Ui.MUTED))
        }
        dialog().setTitle("${s.slot.name} · ${s.slot.time}").setView(scroll(box)).setPositiveButton("סגור", null).show()
    }

    private fun quotaTile(q: com.arie.gymcoach.core.nutrition.QuotaStatus): LinearLayout {
        val c = card(Ui.CARD)
        c.setPadding(dp(10), dp(10), dp(10), dp(10))
        c.addView(text("${q.quota.emoji} ${q.quota.name}", 15f, bold = true))
        val amount = if (q.quota.target > 0) "${NutFmt.units(q.used)} / ${Speech.fmt(q.quota.target)} ${q.quota.unit}"
        else "${NutFmt.units(q.used)} ${q.quota.unit} · ${q.quota.note}"
        c.addView(text(amount, 14f, if (q.over) Ui.RED else Ui.MUTED))
        if (q.quota.target > 0) c.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = (q.used / q.quota.target * 100).roundToInt().coerceIn(0, 100)
            progressTintList = android.content.res.ColorStateList.valueOf(if (q.over) Ui.RED else Ui.ORANGE)
        }, lp(top = dp(4)))
        val r = row()
        val step = if (q.quota.id == "water") 0.25 else if (q.quota.target in 0.01..0.99) q.quota.target else 1.0
        r.addView(button("−", textSize = 16f) { removeLastQuota(q.quota.id) }, lp(w = 0, weight = 1f, side = dp(2)))
        r.addView(button("+", Ui.ORANGE, 16f) {
            val food = q.quota.foodIds.firstNotNullOfOrNull { calc.foods[it] } ?: return@button
            val grams = step * q.quota.gramsPerUnit
            val item = calc.makeItem(food, grams, FoodLogStore.minutesNow(), FoodLogStore(this).load().items)
            FoodLogStore(this).add(LogEntry(System.currentTimeMillis(), "${q.quota.name} +${Speech.fmt(step)}", listOf(item)))
            item.note?.let { toast(it) }
            render()
        }, lp(w = 0, weight = 1f, side = dp(2)))
        c.addView(r, lp(top = dp(6)))
        return c
    }

    private fun removeLastQuota(quotaId: String) {
        val store = FoodLogStore(this)
        val d = store.load()
        val e = d.entries.lastOrNull { en -> en.items.any { it.target.kind == TargetKind.QUOTA && it.target.quotaId == quotaId } } ?: return
        val items = e.items.toMutableList()
        items.removeAt(items.indexOfLast { it.target.kind == TargetKind.QUOTA && it.target.quotaId == quotaId })
        store.save(d.copy(entries = d.entries.mapNotNull { if (it === e) (if (items.isEmpty()) null else it.copy(items = items)) else it }))
        render()
    }

    private fun entryCard(e: LogEntry): LinearLayout {
        val c = card(Ui.CARD)
        val top = row()
        top.addView(text("${NutFmt.time(e.time)} · ${e.items.sumOf { it.macros.kcal }.roundToInt()} קל'", 14f, Ui.MUTED, bold = true), lp(w = 0, weight = 1f))
        top.addView(button("🗑", textSize = 13f) {
            dialog().setTitle("למחוק את הרישום?").setPositiveButton("מחק") { _, _ ->
                val store = FoodLogStore(this)
                val d = store.load()
                store.save(d.copy(entries = d.entries.filter { it.time != e.time }))
                render()
            }.setNegativeButton("ביטול", null).show()
        }, lp(w = Ui.WRAP))
        c.addView(top)
        e.items.forEach { it ->
            c.addView(text("• ${it.name} – ${DayCalc.amountText(calc.foods[it.foodId] ?: return@forEach, it.grams)} → ${calc.targetLabel(it.target)}", 14f))
        }
        return c
    }

    private fun logText() {
        val t = entry.text.toString().trim()
        if (t.isEmpty()) return
        val res = FoodParser.parse(t, calc.foods.values.toList())
        if (res.items.isEmpty()) {
            dialog().setTitle("לא זיהיתי מזון")
                .setMessage("לא מצאתי מזון מוכר ב: \"$t\".\nאפשר לנסות במילים אחרות, או להוסיף מזון חדש ב\"עריכת תפריט\".")
                .setPositiveButton("אישור", null).show()
            return
        }
        LogDialog.show(this, calc, res.items.map { it.food to it.grams }, t, res.unknown) {
            entry.setText(""); render()
        }
    }

    private fun sos(st: DayStatus, minutes: Int) {
        val list = calc.sos(st, minutes)
        val box = column(16)
        box.addView(text("לפי מה שנשאר לך היום:", 15f, Ui.MUTED))
        lateinit var dlg: android.app.AlertDialog
        list.forEach { s ->
            box.addView(button("${s.title}\n${s.subtitle}", textSize = 15f) {
                val existing = FoodLogStore(this).load().items
                val acc = ArrayList(existing)
                val items = s.items.map { (f, g) -> calc.makeItem(f, g, minutes, acc, s.preferSlot).also { acc += it } }
                FoodLogStore(this).add(LogEntry(System.currentTimeMillis(), s.title, items))
                toast("נרשם: ${s.title}")
                dlg.dismiss()
                render()
            }, lp(top = dp(6)))
        }
        dlg = dialog().setTitle("🆘 מה מותר לי עכשיו?").setView(scroll(box)).setNegativeButton("סגור", null).create()
        dlg.show()
    }
}
