package com.arie.gymcoach.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Tiny view-building helpers so the app needs no layout XML or support libraries. */
object Ui {
    const val BG = 0xFF101418.toInt()
    const val CARD = 0xFF1C232B.toInt()
    const val TEXT = 0xFFF2F5F7.toInt()
    const val MUTED = 0xFF9AA7B4.toInt()
    const val ACCENT = 0xFF2EC27E.toInt()
    const val REST = 0xFF3D8BFD.toInt()
    const val WARN = 0xFFF5A623.toInt()
    const val DANGER = 0xFFE5484D.toInt()

    fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    fun Activity.setupWindow() {
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        window.decorView.setBackgroundColor(BG)
        window.statusBarColor = BG
        window.navigationBarColor = BG
    }

    fun Context.column(padding: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

    fun Context.row(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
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
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun rounded(color: Int, radius: Float, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        stroke?.let { setStroke(3, it) }
    }

    fun Context.button(label: String, color: Int = CARD, textSize: Float = 20f, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            this.textSize = textSize
            isAllCaps = false
            setTextColor(if (color == CARD) TEXT else Color.WHITE)
            background = rounded(color, dp(18).toFloat())
            stateListAnimator = null
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { onClick() }
        }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
           weight: Float = 0f, top: Int = 0, side: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = top; marginStart = side; marginEnd = side }

    fun Context.card(): LinearLayout = column(14).apply { background = rounded(CARD, dp(16).toFloat()) }
}
