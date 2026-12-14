package com.arie.gymcoach.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.arie.gymcoach.core.ExerciseType
import com.arie.gymcoach.core.Phase
import com.arie.gymcoach.core.Plan
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.Step
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.core.WeightMode
import com.arie.gymcoach.data.Images
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.dpf
import com.arie.gymcoach.ui.Ui.typeface
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The whole workout as a map: each set is a station, the rest after it is a small path pill.
 * Stations snake down the screen; done = faded with ✓, current = lit up, upcoming = normal.
 * Tap a station → jump to that set; tap a rest pill → jump to that rest.
 * Each exercise has a header with quick − / + (sets) and ✎ (edit).
 */
class WorkoutMapView(ctx: Context) : View(ctx) {

    interface Listener {
        fun onStation(index: Int)
        fun onRest(index: Int)
        fun onEdit(exIndex: Int)
        fun onSets(exIndex: Int, delta: Int)
    }

    var listener: Listener? = null

    private var plan: Plan? = null
    private var steps: List<Step> = emptyList()
    private var current = -1
    private var phase: Phase? = null
    private var paused = false

    // Layout results
    private data class Station(val i: Int, val x: Float, val y: Float)
    private data class Pill(val i: Int, val rect: RectF)
    private data class Header(val exIndex: Int, val rect: RectF, val minus: RectF, val plus: RectF, val edit: RectF)
    private val stations = ArrayList<Station>()
    private val pills = ArrayList<Pill>()
    private val headers = ArrayList<Header>()
    private var finishY = 0f
    private var contentHeight = 0

    private val R = dpf(31f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ctx.typeface(); textAlign = Paint.Align.CENTER }
    private val tpBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ctx.typeface(true); textAlign = Paint.Align.CENTER }
    private val dash = DashPathEffect(floatArrayOf(dpf(2f), dpf(9f)), 0f)

    fun setData(plan: Plan, steps: List<Step>, current: Int, phase: Phase?, paused: Boolean) {
        val relayout = this.plan != plan || this.steps != steps
        this.plan = plan; this.steps = steps; this.current = current; this.phase = phase; this.paused = paused
        if (relayout) { computeLayout(width); requestLayout() }
        invalidate()
    }

    /** Y of the highlighted element, for auto-scrolling. */
    fun focusY(): Int {
        if (current < 0) return 0
        if (phase == Phase.REST) pills.firstOrNull { it.i == current }?.let { return it.rect.centerY().toInt() }
        return stations.firstOrNull { it.i == current }?.y?.toInt() ?: 0
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        computeLayout(w)
        setMeasuredDimension(w, contentHeight)
    }

    private fun columnX(k: Int, w: Int): Float {
        val cols = floatArrayOf(0.76f, 0.5f, 0.24f, 0.5f)   // right → center → left → center (RTL snake)
        return w * cols[k % cols.size]
    }

    private fun computeLayout(w: Int) {
        stations.clear(); pills.clear(); headers.clear()
        val pl = plan ?: run { contentHeight = dp(100); return }
        if (w <= 0) { contentHeight = dp(100); return }
        var y = dpf(12f)
        var k = 0
        val pad = dpf(14f)
        steps.forEachIndexed { i, s ->
            val newEx = i == 0 || steps[i - 1].exIndex != s.exIndex
            if (newEx) {
                val h = dpf(56f)
                val rect = RectF(pad, y, w - pad, y + h)
                val bs = dpf(40f)
                val cy = rect.centerY()
                val edit = RectF(rect.left + dpf(8f), cy - bs / 2, rect.left + dpf(8f) + bs, cy + bs / 2)
                val plus = RectF(edit.right + dpf(8f), edit.top, edit.right + dpf(8f) + bs, edit.bottom)
                val minus = RectF(plus.right + dpf(30f), edit.top, plus.right + dpf(30f) + bs, edit.bottom)
                headers += Header(s.exIndex, rect, minus, plus, edit)
                y += h + dpf(18f)
                k = 0
            }
            val x = columnX(k, w)
            val r = if (s.kind == StepKind.WARMUP) R * 0.8f else R
            stations += Station(i, x, y + r)
            y += 2 * r + dpf(40f)                       // station + label
            val next = steps.getOrNull(i + 1)
            val hasRest = next != null || s.kind == StepKind.SPRINT
            if (hasRest) {
                val sameEx = next != null && next.exIndex == s.exIndex
                val px = if (sameEx) (x + columnX(k + 1, w)) / 2 else x
                val pw = dpf(78f); val ph = dpf(30f)
                pills += Pill(i, RectF(px - pw / 2, y - dpf(6f), px + pw / 2, y - dpf(6f) + ph))
                y += ph + dpf(10f)
            }
            k++
        }
        finishY = y + dpf(22f)
        contentHeight = (finishY + dpf(50f)).toInt()
    }

    private fun stateOf(i: Int, isRest: Boolean): Int {
        // 0 = upcoming, 1 = done, 2 = current
        if (current < 0 || phase == null) return 0
        if (phase == Phase.DONE) return 1
        return when {
            i < current -> 1
            i > current -> 0
            isRest -> if (phase == Phase.REST) 2 else 0
            else -> if (phase == Phase.WORK) 2 else 1
        }
    }

    override fun onDraw(c: Canvas) {
        val pl = plan ?: return
        val pulse = (sin(SystemClock.uptimeMillis() / 260.0) * 0.5 + 0.5).toFloat()

        // 1. Trail: line through stations and pills, solid where done, dotted ahead.
        val points = ArrayList<Triple<Float, Float, Boolean>>()   // x, y, done
        stations.forEach { st ->
            points += Triple(st.x, st.y, stateOf(st.i, false) == 1)
            pills.firstOrNull { it.i == st.i }?.let { points += Triple(it.rect.centerX(), it.rect.centerY(), stateOf(st.i, true) == 1) }
        }
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = dpf(5f)
        for (j in 0 until points.size - 1) {
            val a = points[j]; val b = points[j + 1]
            val done = a.third && b.third
            p.color = if (done) Ui.DONE else 0xFFE2CDB6.toInt()
            p.pathEffect = if (done) null else dash
            val path = Path().apply {
                moveTo(a.first, a.second)
                val mx = (a.first + b.first) / 2
                quadTo(mx, a.second, b.first, b.second)
            }
            c.drawPath(path, p)
        }
        p.pathEffect = null

        // 2. Exercise headers
        headers.forEach { h ->
            val ex = pl.exercises.getOrNull(h.exIndex) ?: return@forEach
            p.style = Paint.Style.FILL; p.color = Ui.CARD_SOFT
            c.drawRoundRect(h.rect, dpf(18f), dpf(18f), p)
            tpBold.textAlign = Paint.Align.RIGHT; tpBold.color = Ui.TEXT; tpBold.textSize = dpf(17f)
            val title = "${ex.icon}  ${ex.name}"
            val maxW = h.rect.right - h.minus.right - dpf(24f)
            c.drawText(ellipsize(title, tpBold, maxW), h.rect.right - dpf(14f), h.rect.centerY() - dpf(2f), tpBold)
            tp.textAlign = Paint.Align.RIGHT; tp.color = Ui.MUTED; tp.textSize = dpf(12.5f)
            val sub = if (ex.type == ExerciseType.INTERVALS) "${ex.cycles} מחזורים" else "${ex.sets.size} סטים"
            c.drawText(sub, h.rect.right - dpf(14f), h.rect.centerY() + dpf(16f), tp)
            tpBold.textAlign = Paint.Align.CENTER
            roundButton(c, h.minus, "−", Ui.CARD)
            roundButton(c, h.plus, "+", Ui.CARD)
            roundButton(c, h.edit, "✎", Ui.CARD)
            tpBold.color = Ui.TEXT; tpBold.textSize = dpf(16f)
            val n = if (ex.type == ExerciseType.INTERVALS) ex.cycles else ex.sets.size
            c.drawText("$n", (h.minus.left + h.plus.right) / 2, h.rect.centerY() + dpf(6f), tpBold)
        }

        // 3. Rest pills
        pills.forEach { pi ->
            val s = steps[pi.i]
            val st = stateOf(pi.i, true)
            p.style = Paint.Style.FILL
            if (st == 2) {
                p.color = Ui.BLUE; p.alpha = (60 + 80 * pulse).toInt()
                val g = dpf(6f) + dpf(4f) * pulse
                c.drawRoundRect(RectF(pi.rect.left - g, pi.rect.top - g, pi.rect.right + g, pi.rect.bottom + g), dpf(20f), dpf(20f), p)
                p.alpha = 255
            }
            p.color = when (st) { 2 -> Ui.BLUE; 1 -> 0xFFEDEFEE.toInt(); else -> Ui.CARD }
            c.drawRoundRect(pi.rect, dpf(15f), dpf(15f), p)
            if (st == 0) {
                p.style = Paint.Style.STROKE; p.strokeWidth = dpf(1.5f); p.color = Ui.LINE
                c.drawRoundRect(pi.rect, dpf(15f), dpf(15f), p)
            }
            tp.textAlign = Paint.Align.CENTER; tp.textSize = dpf(13f)
            tp.color = when (st) { 2 -> Color.WHITE; 1 -> Ui.MUTED; else -> Ui.TEXT }
            val icon = if (s.kind == StepKind.SPRINT) "🚶" else "⏱"
            c.drawText("$icon ${Speech.clock(s.restSec)}", pi.rect.centerX(), pi.rect.centerY() + dpf(4.5f), tp)
        }

        // 4. Stations
        stations.forEach { st ->
            val s = steps[st.i]
            val ex = pl.exercises.getOrNull(s.exIndex) ?: return@forEach
            val state = stateOf(st.i, false)
            val r = if (s.kind == StepKind.WARMUP) R * 0.8f else R
            p.style = Paint.Style.FILL
            if (state == 2) {
                val color = if (s.kind == StepKind.SPRINT) Ui.RED else Ui.ORANGE
                p.color = color; p.alpha = (50 + 90 * pulse).toInt()
                c.drawCircle(st.x, st.y, r + dpf(8f) + dpf(6f) * pulse, p)
                p.alpha = 255
            }
            p.color = Ui.CARD
            c.drawCircle(st.x, st.y, r, p)
            val bmp = Images.load(context, ex.imagePath, (2 * r).toInt())
            if (bmp != null) {
                val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val scale = (2 * r) / minOf(bmp.width, bmp.height)
                shader.setLocalMatrix(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(st.x - bmp.width * scale / 2, st.y - bmp.height * scale / 2)
                })
                p.shader = shader
                c.drawCircle(st.x, st.y, r - dpf(2f), p)
                p.shader = null
            } else {
                tp.textAlign = Paint.Align.CENTER; tp.textSize = r * 0.9f; tp.color = Ui.TEXT
                c.drawText(ex.icon, st.x, st.y + r * 0.32f, tp)
            }
            // ring
            p.style = Paint.Style.STROKE
            p.strokeWidth = if (state == 2) dpf(5f) else dpf(3f)
            p.color = when (state) {
                2 -> if (s.kind == StepKind.SPRINT) Ui.RED else Ui.ORANGE
                1 -> Ui.DONE
                else -> 0xFFE7D6C4.toInt()
            }
            c.drawCircle(st.x, st.y, r, p)
            if (state == 1) {
                p.style = Paint.Style.FILL; p.color = 0x88FFFFFF.toInt()
                c.drawCircle(st.x, st.y, r - dpf(1.5f), p)
                p.color = Ui.GREEN
                val bx = st.x + r * 0.72f; val by = st.y - r * 0.72f
                c.drawCircle(bx, by, dpf(10f), p)
                tpBold.color = Color.WHITE; tpBold.textSize = dpf(12f); tpBold.textAlign = Paint.Align.CENTER
                c.drawText("✓", bx, by + dpf(4.5f), tpBold)
            }
            if (state == 2 && paused) {
                p.style = Paint.Style.FILL; p.color = Ui.YELLOW
                c.drawCircle(st.x - r * 0.72f, st.y - r * 0.72f, dpf(10f), p)
                tpBold.color = Ui.TEXT; tpBold.textSize = dpf(10f)
                c.drawText("❚❚", st.x - r * 0.72f, st.y - r * 0.72f + dpf(3.5f), tpBold)
            }
            // labels
            val (l1, l2) = labels(s, ex.weightMode)
            tpBold.textAlign = Paint.Align.CENTER; tpBold.textSize = dpf(13.5f)
            tpBold.color = if (state == 1) Ui.MUTED else Ui.TEXT
            c.drawText(l1, st.x, st.y + r + dpf(17f), tpBold)
            if (l2.isNotEmpty()) {
                tp.textAlign = Paint.Align.CENTER; tp.textSize = dpf(12f); tp.color = Ui.MUTED
                c.drawText(l2, st.x, st.y + r + dpf(33f), tp)
            }
        }

        // 5. Finish
        tpBold.textAlign = Paint.Align.CENTER; tpBold.textSize = dpf(18f); tpBold.color = if (phase == Phase.DONE) Ui.GREEN else Ui.MUTED
        c.drawText("🏁 סוף האימון", width / 2f, finishY, tpBold)

        if (current >= 0 && phase != Phase.DONE) postInvalidateDelayed(40)
    }

    private fun labels(s: Step, mode: WeightMode): Pair<String, String> = when (s.kind) {
        StepKind.WARMUP -> "חימום" to "${s.reps} · קל"
        StepKind.WORK -> {
            val w = if (s.weight == null || mode == WeightMode.NONE) "" else " · ${Speech.fmt(s.weight)}${if (mode == WeightMode.PER_SIDE) "×2" else ""}"
            "סט ${s.setNo}/${s.totalSets}" to "${s.reps} חז'$w"
        }
        StepKind.SPRINT -> "ספרינט ${s.setNo}" to "${s.workSec} שנ'"
    }

    private fun roundButton(c: Canvas, r: RectF, label: String, color: Int) {
        p.style = Paint.Style.FILL; p.color = color
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = dpf(1.5f); p.color = Ui.LINE
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
        tpBold.color = Ui.TEXT; tpBold.textSize = dpf(20f); tpBold.textAlign = Paint.Align.CENTER
        c.drawText(label, r.centerX(), r.centerY() + dpf(7f), tpBold)
    }

    private fun ellipsize(s: String, paint: Paint, maxW: Float): String {
        if (paint.measureText(s) <= maxW) return s
        var t = s
        while (t.length > 1 && paint.measureText("$t…") > maxW) t = t.dropLast(1)
        return "$t…"
    }

    // ---- touch ----
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; return true }
            MotionEvent.ACTION_UP -> {
                if (hypot(e.x - downX, e.y - downY) > slop) return false
                handleTap(e.x, e.y)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun handleTap(x: Float, y: Float) {
        val l = listener ?: return
        val grow = dpf(8f)
        headers.forEach { h ->
            if (h.minus.contains(x, y)) { l.onSets(h.exIndex, -1); return }
            if (h.plus.contains(x, y)) { l.onSets(h.exIndex, +1); return }
            if (h.edit.contains(x, y) || h.rect.contains(x, y)) { l.onEdit(h.exIndex); return }
        }
        pills.forEach { pi ->
            if (RectF(pi.rect.left - grow, pi.rect.top - grow, pi.rect.right + grow, pi.rect.bottom + grow).contains(x, y)) {
                l.onRest(pi.i); return
            }
        }
        stations.minByOrNull { hypot(it.x - x, it.y - y) }?.let { st ->
            if (hypot(st.x - x, st.y - y) <= R + dpf(16f)) l.onStation(st.i)
        }
    }
}
