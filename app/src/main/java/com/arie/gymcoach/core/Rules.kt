package com.arie.gymcoach.core

object Rules {
    const val WARMUP_REPS = 8
    const val WARMUP_REST_SEC = 60

    /** Rest by reps: 6 → 2:00, 8 → 1:30, 10 → 1:00, 15+ → 0:50 (values in between are interpolated). */
    fun restSeconds(reps: Int): Int = when {
        reps <= 6 -> 120
        reps == 7 -> 105
        reps == 8 -> 90
        reps == 9 -> 75
        reps == 10 -> 60
        reps < 15 -> 55
        else -> 50
    }

    /** Estimated time to perform a set: 15 s for 6 reps up to 30 s for 15+ reps. */
    fun workSeconds(reps: Int): Int {
        val r = reps.coerceIn(6, 15)
        return (15 + (r - 6) * 15.0 / 9.0).toInt().coerceIn(15, 30)
    }
}
