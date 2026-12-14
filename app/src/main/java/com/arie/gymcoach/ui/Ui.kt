package com.arie.gymcoach.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.arie.gymcoach.R

/** Tiny view-building helpers so the app needs no layout XML or support libraries. */
object Ui {
    // Warm, friendly light palette
    const val BG = 0xFFFFF7EE.toInt()
    const val CARD = 0xFFFFFFFF.toInt()
    const val CARD_SOFT = 0xFFFFEFDF.toInt()
    const val LINE = 0xFFF0E2D2.toInt()
    const val TEXT = 0xFF2E2A27.toInt()
    const val MUTED = 0xFF8A7F76.toInt()
    const val ORANGE = 0xFFFF8A3D.toInt()
    const val GREEN = 0xFF34B36B.toInt()
    const val BLUE = 0xFF3D8BFF.toInt()
    const val RED = 0xFFF0454F.toInt()
    const val YELLOW = 0xFFFFC53D.toInt()
    const val DONE = 0xFFB9C7BE.toInt()

    // Older names still used by some screens
    const val ACCENT = GREEN
    const val REST = BLUE
    const val WARN = 0xFFE07A00.toInt()
    const val DANGER = RED

    private var font: Typeface? = null
    private var fontBold: Typeface? = null

    fun Context.typeface(bold: Boolean = false): Typeface {
        if (font == null) {
            font = runCatching { resources.getFont(R.font.varela_round) }.getOrDefault(Typeface.DEFAULT)
            fontBold = Typeface.create(font, Typeface.BOLD)
        }
        return if (bold) fontBold!! else font!!
    }

    fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
    fun View.dp(v: Int): Int = context.dp(v)
    fun View.dpf(v: Float): Float = context.dpf(v)

    fun Activity.setupWindow() {
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        window.decorView.setBackgroundColor(BG)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    fun Context.column(padding: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

    fun Context.row(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun Context.scroll(child: View): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        addView(child)
    }

    fun Context.text(s: String, size: Float = 16f, color: Int = TEXT, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = Gravity.START
            typeface = typeface(bold)
            setLineSpacing(0f, 1.1f)
        }

    fun rounded(color: Int, radius: Float, stroke: Int? = null, strokeWidth: Int = 3): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        stroke?.let { setStroke(strokeWidth, it) }
    }

    private fun Context.pressable(color: Int, radius: Float, stroke: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(0x33000000), rounded(color, radius, stroke), null)

    fun Context.button(label: String, color: Int = CARD, textSize: Float = 18f, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            this.textSize = textSize
            isAllCaps = false
            typeface = typeface(true)
            setTextColor(if (color == CARD || color == CARD_SOFT || color == BG) TEXT else Color.WHITE)
            background = pressable(color, dp(18).toFloat(), if (color == CARD) LINE else null)
            stateListAnimator = null
            minHeight = 0; minimumHeight = 0
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }

    /** Small rounded pill button (chips, +/−). */
    fun Context.chip(label: String, selected: Boolean = false, color: Int = ORANGE, onClick: () -> Unit): TextView =
        text(label, 15f, if (selected) Color.WHITE else TEXT, bold = selected).apply {
            gravity = Gravity.CENTER
            background = pressable(if (selected) color else CARD, dp(20).toFloat(), if (selected) null else LINE)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun Context.input(value: String = "", hint: String = "", numeric: Boolean = false, multiLine: Boolean = false): EditText =
        EditText(this).apply {
            setText(value)
            this.hint = hint
            setTextColor(TEXT); setHintTextColor(MUTED); textSize = 17f
            typeface = typeface()
            textDirection = View.TEXT_DIRECTION_RTL
            gravity = (if (multiLine) Gravity.TOP else Gravity.CENTER_VERTICAL) or Gravity.START
            background = rounded(CARD, dp(14).toFloat(), LINE)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = when {
                numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                multiLine -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (multiLine) minLines = 2
        }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
           weight: Float = 0f, top: Int = 0, side: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = top; marginStart = side; marginEnd = side }

    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun Context.card(color: Int = CARD): LinearLayout = column(14).apply {
        background = rounded(color, dp(20).toFloat(), if (color == CARD) LINE else null)
        elevation = dp(1).toFloat()
    }

    fun Context.label(s: String) = text(s, 14f, MUTED)

    fun Context.space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }
}
