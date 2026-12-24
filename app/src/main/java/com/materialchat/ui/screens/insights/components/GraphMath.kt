package com.materialchat.ui.screens.insights.components

import com.materialchat.domain.util.median
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Fills [out] with a smooth line through the points ([xs] rising, any spacing), read at even steps
 * from the first point to the last. Between two points the line stays between their values, so it
 * never shows a day below zero or a peak that was not there (Fritsch-Carlson).
 */
internal fun sampleCurve(xs: FloatArray, ys: FloatArray, out: FloatArray) {
    val n = xs.size
    if (n == 0) return out.fill(0f)
    if (n == 1) return out.fill(ys[0])

    val slope = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]) }
    val tangent = FloatArray(n) { i ->
        when {
            i == 0 -> slope[0]
            i == n - 1 -> slope[n - 2]
            slope[i - 1] * slope[i] <= 0f -> 0f
            else -> (slope[i - 1] + slope[i]) / 2f
        }
    }
    for (i in 0 until n - 1) {
        if (slope[i] == 0f) {
            tangent[i] = 0f
            tangent[i + 1] = 0f
        } else {
            val limit = 3f * abs(slope[i])
            tangent[i] = tangent[i].coerceIn(-limit, limit)
            tangent[i + 1] = tangent[i + 1].coerceIn(-limit, limit)
        }
    }

    var segment = 0
    for (k in out.indices) {
        val x = xs[0] + (xs[n - 1] - xs[0]) * k / (out.size - 1)
        while (segment < n - 2 && x > xs[segment + 1]) segment++
        val width = xs[segment + 1] - xs[segment]
        val t = ((x - xs[segment]) / width).coerceIn(0f, 1f)
        val t2 = t * t
        val t3 = t2 * t
        out[k] = (2 * t3 - 3 * t2 + 1) * ys[segment] + (t3 - 2 * t2 + t) * width * tangent[segment] +
            (-2 * t3 + 3 * t2) * ys[segment + 1] + (t3 - t2) * width * tangent[segment + 1]
    }
}

/** A round number at or a little above [value], for the top of a graph. */
internal fun roundTop(value: Double): Double {
    if (value <= 0.0) return 1.0
    val unit = 10.0.pow(floor(log10(value)))
    return ROUND_STEPS.first { it * unit >= value * 0.9999 } * unit
}

/**
 * The top of a speed graph. One reply that hung would press all other days flat, so the graph ends
 * at [OUTLIER_FACTOR] times the typical value and the line runs along its top there.
 */
internal fun speedTop(values: List<Double>): Double =
    roundTop(minOf(values.maxOrNull() ?: 0.0, (values.median() ?: 0.0) * OUTLIER_FACTOR))

private const val OUTLIER_FACTOR = 2.5

private val ROUND_STEPS = doubleArrayOf(1.0, 1.5, 2.0, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0)

/** Whole percents that add up to 100 where plain rounding would give 99 or 101. */
internal fun wholePercents(counts: List<Int>): List<Int> {
    val total = counts.sum()
    if (total == 0) return counts.map { 0 }
    val exact = counts.map { it * 100.0 / total }
    val floors = exact.map { it.toInt() }.toMutableList()
    exact.indices.sortedByDescending { exact[it] - floors[it] }
        .take(100 - floors.sum())
        .forEach { floors[it]++ }
    return floors
}

/** "0.8 s", "12 s", "1 min 5 s". */
internal fun formatWait(ms: Double): String {
    val seconds = ms / 1000
    return when {
        seconds < 9.95 -> String.format(Locale.getDefault(), "%.1f s", seconds)
        seconds < 59.5 -> "${seconds.roundToInt()} s"
        else -> seconds.roundToLong().let { if (it % 60 == 0L) "${it / 60} min" else "${it / 60} min ${it % 60} s" }
    }
}

/** "62", or "8.4" where a whole number says too little. */
internal fun formatTokensPerSecond(value: Double): String =
    if (value < 9.95) String.format(Locale.getDefault(), "%.1f", value) else value.roundToInt().toString()

internal fun counted(count: Int, one: String, many: String): String =
    "${String.format(Locale.getDefault(), "%,d", count)} ${if (count == 1) one else many}"
