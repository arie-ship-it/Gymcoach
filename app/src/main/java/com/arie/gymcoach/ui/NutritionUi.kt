package com.arie.gymcoach.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.nutrition.DayCalc
import com.arie.gymcoach.core.nutrition.Food
import com.arie.gymcoach.core.nutrition.LogEntry
import com.arie.gymcoach.core.nutrition.LoggedItem
import com.arie.gymcoach.core.nutrition.Macros
import com.arie.gymcoach.core.nutrition.TargetKind
import com.arie.gymcoach.core.nutrition.macros
import com.arie.gymcoach.data.FoodLogStore
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.card
import com.arie.gymcoach.ui.Ui.column
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.dpf
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.scroll
import com.arie.gymcoach.ui.Ui.text
import com.arie.gymcoach.ui.Ui.typeface
import kotlin.math.roundToInt
import kotlin.math.sin

fun Macros.short(): String = "${kcal.roundToInt()} קל' · ח ${protein.roundToInt()} · פ ${carbs.roundToInt()} · ש ${fat.roundToInt()}"

/**
 * Shows what was recognized before saving. Each row: food, amount −/+, where it counts (tap to change), ✕.
 * Saving writes one log entry for today.
 */
object LogDialog {
    private class Row(val food: Food, var grams: Double, var item: LoggedItem)

    fun show(
        a: BaseActivity, calc: DayCalc, foods: List<Pair<Food, Double>>, text: String,
        unknown: List<String> = emptyList(), preferSlot: String? = null, onSaved: () -> Unit,
    ) {
        val store = FoodLogStore(a)
        val existing = store.load().items
        val minutes = FoodLogStore.minutesNow()
        val rows = ArrayList<Row>()
        val acc = ArrayList(existing)
        for ((f, g) in foods) {
            val it = calc.makeItem(f, g, minutes, acc, preferSlot)
            acc += it
            rows += Row(f, g, it)
        }
        val box = a.column(16)
        val totals = a.text("", 15f, bold = true)
        val list = a.column(0)

        lateinit var redraw: () -> Unit
        redraw = {
            list.removeAllViews()
            rows.forEach { r ->
                val c = a.card(Ui.CARD)
                val top = a.row()
                top.addView(a.text(r.food.name, 17f, bold = true), lp(w = 0, weight = 1f))
                top.addView(a.button("✕", Ui.CARD, 14f) { rows.remove(r); redraw() }, lp(w = Ui.WRAP))
                c.addView(top)
                val amountRow = a.row()
                val step = if (r.food.defaultUnit == "גרם") maxOf(10.0, (r.grams * 0.25 / 10).roundToInt() * 10.0)
                else r.food.unitGrams(r.food.defaultUnit) * (if (r.food.unitGrams(r.food.defaultUnit) < 5) 10 else 1)
                amountRow.addView(a.button("−", textSize = 18f) {
                    if (r.grams - step > 0.5) { r.grams -= step; r.item = rebuild(calc, r, minutes, existing, rows, preferSlot); redraw() }
                }, LinearLayout.LayoutParams(a.dp(48), a.dp(44)))
                amountRow.addView(a.text(DayCalc.amountText(r.food, r.grams), 15f).apply { gravity = Gravity.CENTER },
                    lp(w = 0, weight = 1f))
                amountRow.addView(a.button("+", textSize = 18f) {
                    r.grams += step; r.item = rebuild(calc, r, minutes, existing, rows, preferSlot); redraw()
                }, LinearLayout.LayoutParams(a.dp(48), a.dp(44)))
                c.addView(amountRow, lp(top = a.dp(4)))
                val where = a.row()
                val color = when (r.item.target.kind) {
                    TargetKind.SLOT -> Ui.GREEN; TargetKind.QUOTA -> Ui.ORANGE; TargetKind.FREE -> Ui.BLUE; TargetKind.EXTRA -> Ui.RED
                }
                where.addView(a.button("📍 ${calc.targetLabel(r.item.target)}", color, 14f) {
                    val alts = calc.alternatives(r.food.id)
                    a.dialog().setTitle("לאן לספור את ${r.food.name}?")
                        .setItems(alts.map { calc.targetLabel(it) }.toTypedArray()) { _, i ->
                            r.item = r.item.copy(target = alts[i], note = null); redraw()
                        }.show()
                }, lp(w = Ui.WRAP))
                where.addView(a.text("  ${r.item.macros.kcal.roundToInt()} קל'", 14f, Ui.MUTED), lp(w = Ui.WRAP))
                c.addView(where, lp(top = a.dp(6)))
                r.item.note?.let { c.addView(a.text("⚠ $it", 13f, Ui.WARN), lp(top = a.dp(4))) }
                list.addView(c, lp(top = a.dp(8)))
            }
            val m = rows.fold(Macros()) { s, r -> s + r.item.macros }
            totals.text = "סה\"כ: ${m.short()}"
        }
        if (unknown.isNotEmpty()) box.addView(a.text("לא זיהיתי: ${unknown.joinToString(", ")}\n(אפשר להוסיף מזון חדש בעריכת התפריט)", 13f, Ui.WARN))
        box.addView(list)
        box.addView(totals, lp(top = a.dp(10)))
        redraw()

        a.dialog().setTitle("זה מה שזיהיתי")
            .setView(a.scroll(box))
            .setPositiveButton("רשום") { _, _ ->
                if (rows.isEmpty()) return@setPositiveButton
                store.add(LogEntry(System.currentTimeMillis(), text, rows.map { it.item }))
                onSaved()
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    private fun rebuild(calc: DayCalc, r: Row, minutes: Int, existing: List<LoggedItem>, rows: List<Row>, prefer: String?): LoggedItem {
        // Keep a manually chosen target; just update grams and macros.
        return r.item.copy(grams = r.grams, macros = r.food.macros(r.grams))
    }
}

/** The vertical "trail" next to each meal: a line and a node whose ring fills up as you eat. */
class RailNode(ctx: Context) : View(ctx) {
    var fill = 0f
    var current = false
    var first = false
    var last = false
    var color = Ui.GREEN
    var label = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ctx.typeface(true); textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = dpf(40f)
        val r = dpf(24f)
        p.strokeWidth = dpf(5f); p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.color = 0xFFE2CDB6.toInt()
        if (!first) c.drawLine(cx, 0f, cx, cy - r, p)
        if (!last) c.drawLine(cx, cy + r, cx, height.toFloat(), p)
        val pulse = (sin(SystemClock.uptimeMillis() / 260.0) * 0.5 + 0.5).toFloat()
        p.style = Paint.Style.FILL
        if (current) {
            p.color = color; p.alpha = (50 + 90 * pulse).toInt()
            c.drawCircle(cx, cy, r + dpf(6f) + dpf(5f) * pulse, p); p.alpha = 255
        }
        p.color = Ui.CARD
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dpf(4f); p.color = 0xFFEDE2D6.toInt()
        c.drawCircle(cx, cy, r - dpf(2f), p)
        p.color = color
        val rect = RectF(cx - r + dpf(2f), cy - r + dpf(2f), cx + r - dpf(2f), cy + r - dpf(2f))
        c.drawArc(rect, -90f, -360f * fill.coerceIn(0f, 1f), false, p)
        if (fill >= 0.97f) {
            p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r - dpf(5f), p)
            tp.color = Color.WHITE; tp.textSize = dpf(18f); c.drawText("✓", cx, cy + dpf(6f), tp)
        } else {
            tp.color = Ui.TEXT; tp.textSize = dpf(12f); c.drawText(label, cx, cy + dpf(4.5f), tp)
        }
        if (current) postInvalidateDelayed(50)
    }
}

/** Formatting helpers for the nutrition screens. */
object NutFmt {
    fun time(t: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(t))
    fun units(v: Double) = Speech.fmt(DayCalc.round1(v))
}

fun Context.pill(textValue: String, color: Int): TextView = text(textValue, 13f, Color.WHITE, bold = true).apply {
    background = Ui.rounded(color, dp(12).toFloat())
    setPadding(dp(10), dp(4), dp(10), dp(4))
}
