package com.arie.gymcoach.core

/** Builds the short Hebrew phrases spoken over the music, and the display text for weights. */
object Speech {

    fun number(v: Double): String {
        val whole = v.toLong()
        val frac = v - whole
        return when {
            frac == 0.0 -> whole.toString()
            frac == 0.5 -> if (whole == 0L) "חצי" else "$whole וחצי"
            else -> fmt(v)
        }
    }

    /** Short numeric display, e.g. 17.5 → "17.5", 60.0 → "60". */
    fun fmt(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    fun weight(w: Double?, mode: WeightMode): String {
        if (w == null || mode == WeightMode.NONE) return ""
        val base = "${number(w)} קילו"
        return when (mode) {
            WeightMode.PER_SIDE -> "$base בכל צד"
            WeightMode.TOTAL -> base
            WeightMode.NONE -> ""
        }
    }

    fun weightDisplay(w: Double?, mode: WeightMode): String {
        if (w == null || mode == WeightMode.NONE) return "ללא משקל"
        return when (mode) {
            WeightMode.PER_SIDE -> "${fmt(w)} ק\"ג בכל צד"
            else -> "${fmt(w)} ק\"ג"
        }
    }

    fun duration(sec: Int): String {
        val m = sec / 60
        val s = sec % 60
        val minutes = when (m) {
            0 -> ""
            1 -> "דקה"
            2 -> "2 דקות"
            else -> "$m דקות"
        }
        return when {
            m == 0 -> "$s שניות"
            s == 0 -> minutes
            s == 30 -> "$minutes וחצי"
            else -> "$minutes ו-$s שניות"
        }
    }

    fun clock(sec: Int): String {
        val s = sec.coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }
}
