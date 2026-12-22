package app.gblab.core

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sqrt

/** Marker for a missing integer value (R's NA). */
const val NA_I = Int.MIN_VALUE

/** R: fix_hr. Huawei stores heart rate in a SIGNED byte: 128..254 bpm arrive as -128..-2, -1 = missing. */
fun fixHr(x: Int): Double {
    if (x == NA_I) return Double.NaN
    val v = if (x < -1) x + 256 else x
    return if (v in 25..230) v.toDouble() else Double.NaN
}

/** R: tsec2. Some tables use milliseconds. */
fun tsec2(x: Double): Double = if (x > 1e11) x / 1000.0 else x

// ---- NaN-aware summaries (R: mn, md, mx, qq) --------------------------------------------------
fun DoubleArray.valid(): DoubleArray = filter { !it.isNaN() }.toDoubleArray()

fun mn(x: DoubleArray): Double {
    val v = x.valid(); return if (v.isEmpty()) Double.NaN else v.average()
}

/** R's quantile(type = 7). */
fun qq(x: DoubleArray, p: Double): Double {
    val v = x.valid(); if (v.isEmpty()) return Double.NaN
    v.sort()
    val h = (v.size - 1) * p
    val lo = floor(h).toInt()
    val hi = minOf(lo + 1, v.size - 1)
    return v[lo] + (h - lo) * (v[hi] - v[lo])
}

fun md(x: DoubleArray): Double = qq(x, 0.5)
fun mx(x: DoubleArray): Double { val v = x.valid(); return if (v.isEmpty()) Double.NaN else v.max() }
fun mi(x: DoubleArray): Double { val v = x.valid(); return if (v.isEmpty()) Double.NaN else v.min() }

/** Sample standard deviation (R: sd). */
fun sdev(x: DoubleArray): Double {
    val v = x.valid(); if (v.size < 2) return Double.NaN
    val m = v.average()
    return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1))
}

/** R: roll_fun - trailing window of k values, needs at least minObs non-missing values. */
fun rollFun(x: DoubleArray, k: Int, minObs: Int = ceil(k / 2.0).toInt(), f: (DoubleArray) -> Double = ::mn): DoubleArray {
    val out = DoubleArray(x.size) { Double.NaN }
    for (i in x.indices) {
        val w = x.copyOfRange(maxOf(0, i - k + 1), i + 1)
        if (w.count { !it.isNaN() } >= minObs) out[i] = f(w)
    }
    return out
}

/** Number of elements of the sorted array that are <= v (R: findInterval). */
fun findInterval(sorted: LongArray, v: Double): Int {
    var lo = 0; var hi = sorted.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (sorted[mid] <= v) lo = mid + 1 else hi = mid }
    return lo
}

fun findInterval(sorted: DoubleArray, v: Double): Int {
    var lo = 0; var hi = sorted.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (sorted[mid] <= v) lo = mid + 1 else hi = mid }
    return lo
}

// ---- time helpers (wall-clock in the chosen zone) ---------------------------------------------
class Clock(val zone: ZoneId) {
    fun offset(t: Long): Int = zone.rules.getOffset(Instant.ofEpochSecond(t)).totalSeconds
    /** Local calendar day as days since 1970-01-01. */
    fun day(t: Long): Int = Math.floorDiv(t + offset(t), 86400L).toInt()
    fun hour(t: Long): Int = (Math.floorMod(t + offset(t), 86400L) / 3600L).toInt()
    fun minuteOfDay(t: Long): Int = (Math.floorMod(t + offset(t), 86400L) / 60L).toInt()
}

/** Abramowitz/Stegun style erfc (fractional error < 1.2e-7), plenty for p-values. */
fun erfc(x: Double): Double {
    val z = abs(x)
    val t = 1.0 / (1.0 + 0.5 * z)
    val r = t * exp(
        -z * z - 1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418 +
            t * (-0.18628806 + t * (0.27886807 + t * (-1.13520398 + t * (1.48851587 +
            t * (-0.82215223 + t * 0.17087277))))))))
    )
    return if (x >= 0) r else 2.0 - r
}

/** Two-sided normal p-value for a z statistic. */
fun pTwoSided(z: Double): Double = erfc(abs(z) / sqrt(2.0))
