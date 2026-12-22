package app.gblab.core

import kotlin.math.exp

val ZLAB = listOf("<Z1", "Z1", "Z2", "Z3", "Z4", "Z5")

class HrMetrics(
    val avg: Double, val max: Double, val p99: Double, val trimp: Double, val edwards: Double,
    val zoneMin: DoubleArray, val s3: DoubleArray, val minutes: Double,
)

/** R: hr_metrics. Banister TRIMP (1991), heart-rate zones, Edwards load, 3-zone split. */
fun hrMetrics(t: DoubleArray, hr: DoubleArray, hrMax: Double, hrRest: Double, male: Boolean): HrMetrics? {
    val idx = hr.indices.filter { !hr[it].isNaN() }
    if (idx.size < 3) return null
    val tt = DoubleArray(idx.size) { t[idx[it]] }
    val h = DoubleArray(idx.size) { hr[idx[it]] }
    val diffs = DoubleArray(tt.size - 1) { tt[it + 1] - tt[it] }
    val medDiff = md(diffs)
    val dt = DoubleArray(tt.size) { minOf(if (it < diffs.size) diffs[it] else medDiff, 30.0) / 60.0 }
    var trimp = 0.0
    val zmin = DoubleArray(6); val s3 = DoubleArray(3)
    for (i in h.indices) {
        val hrr = ((h[i] - hrRest) / (hrMax - hrRest)).coerceIn(0.0, 1.0)
        trimp += dt[i] * hrr * 0.64 * exp((if (male) 1.92 else 1.67) * hrr)
        val f = h[i] / hrMax
        val z = when { f < .5 -> 0; f < .6 -> 1; f < .7 -> 2; f < .8 -> 3; f < .9 -> 4; else -> 5 }
        zmin[z] += dt[i]
        val b = when { f < .82 -> 0; f < .87 -> 1; else -> 2 }
        s3[b] += dt[i]
    }
    val edwards = (1..5).sumOf { zmin[it] * it }
    return HrMetrics(h.average(), h.max(), qq(h, .99), trimp, edwards, zmin, s3, dt.sum())
}
