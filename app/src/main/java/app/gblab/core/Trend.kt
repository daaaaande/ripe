package app.gblab.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

data class Trend(val n: Int, val slope: Double, val p: Double, val sd: Double, val icpt: Double)

/**
 * R: trend_stats. Theil-Sen slope (per day) + Kendall tau p-value (normal approximation with tie
 * correction, as R's cor.test(method = "kendall", exact = FALSE)). Weekly means when the series is long.
 */
fun trendStats(dayNum: DoubleArray, yIn: DoubleArray): Trend {
    val keep = yIn.indices.filter { !yIn[it].isNaN() }
    var x = DoubleArray(keep.size) { dayNum[keep[it]] }
    var y = DoubleArray(keep.size) { yIn[keep[it]] }
    val n = y.size
    val sdv = if (n > 1) sdev(y) else Double.NaN
    if (n < 10 || sdv.isNaN() || sdv == 0.0) return Trend(n, Double.NaN, Double.NaN, sdv, Double.NaN)
    if (n > 700) {
        val groups = x.indices.groupBy { floor(x[it] / 7.0) }.toSortedMap()
        val nx = DoubleArray(groups.size); val ny = DoubleArray(groups.size)
        var k = 0
        for ((wk, idx) in groups) { nx[k] = wk * 7.0; ny[k] = idx.map { y[it] }.average(); k++ }
        x = nx; y = ny
    }
    val slopes = ArrayList<Double>()
    for (i in x.indices) for (j in i + 1 until x.size) {
        val dx = x[j] - x[i]
        if (dx != 0.0) slopes.add((y[j] - y[i]) / dx)
    }
    if (slopes.isEmpty()) return Trend(n, Double.NaN, Double.NaN, sdv, Double.NaN)
    val slope = md(slopes.toDoubleArray())
    val p = kendallP(x, y)
    val icpt = md(DoubleArray(x.size) { y[it] - slope * x[it] })
    return Trend(n, slope, p, sdv, icpt)
}

private fun tieCounts(v: DoubleArray): List<Int> = v.toList().groupingBy { it }.eachCount().values.filter { it > 1 }

/** Two-sided p of Kendall's tau-b, normal approximation with ties (matches R, exact = FALSE). */
fun kendallP(x: DoubleArray, y: DoubleArray): Double {
    val n = x.size
    if (n < 3) return Double.NaN
    var s = 0.0
    for (i in 0 until n) for (j in i + 1 until n) {
        val a = Math.signum(x[j] - x[i]); val b = Math.signum(y[j] - y[i])
        s += a * b
    }
    val tx = tieCounts(x).map { it.toDouble() }
    val ty = tieCounts(y).map { it.toDouble() }
    val nn = n.toDouble()
    val v0 = nn * (nn - 1) * (2 * nn + 5)
    val vt = tx.sumOf { it * (it - 1) * (2 * it + 5) }
    val vu = ty.sumOf { it * (it - 1) * (2 * it + 5) }
    val v1 = tx.sumOf { it * (it - 1) } * ty.sumOf { it * (it - 1) }
    val v2 = tx.sumOf { it * (it - 1) * (it - 2) } * ty.sumOf { it * (it - 1) * (it - 2) }
    val varS = (v0 - vt - vu) / 18.0 + v1 / (2 * nn * (nn - 1)) + v2 / (9 * nn * (nn - 1) * (nn - 2))
    if (varS <= 0.0) return Double.NaN
    return pTwoSided(s / sqrt(varS))
}

/** R: trend_verdict. "improving" only if p < 0.05 AND total change > 0.2 SD (Hopkins' smallest worthwhile change). */
fun trendVerdict(t: Trend, span: Double, better: String): String {
    if (t.slope.isNaN() || t.p.isNaN()) return "not enough data"
    val ch = t.slope * span
    if (t.p >= 0.05 || abs(ch) < 0.2 * t.sd) return "stable"
    val up = ch > 0
    return when (better) {
        "up" -> if (up) "improving" else "worsening"
        "down" -> if (up) "worsening" else "improving"
        else -> if (up) "rising" else "falling"
    }
}
