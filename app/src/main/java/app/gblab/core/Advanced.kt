package app.gblab.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

// ------------------------------------------------------------------------------------------------ nightly series (R: nightly, complete_days)
class NightSeries(val days: IntArray, val v: DoubleArray)

/** R: nightly. Values recorded between 22:00 and 10:00 belong to the day of the morning; otherwise to their own day. */
fun nightlyMean(ts: DoubleArray, v: DoubleArray, clock: Clock): NightSeries? {
    if (ts.isEmpty()) return null
    val t = LongArray(ts.size) { tsec2(ts[it]).toLong() }
    val night = BooleanArray(ts.size) { val h = clock.hour(t[it]); h >= 22 || h < 10 }
    val useNight = night.count { it } >= 3
    val sum = HashMap<Int, DoubleArray>()
    for (i in ts.indices) {
        if (v[i].isNaN() || (useNight && !night[i])) continue
        val day = if (useNight) clock.day(t[i] + 12 * 3600) else clock.day(t[i])
        val a = sum.getOrPut(day) { DoubleArray(2) }; a[0] += v[i]; a[1] += 1.0
    }
    if (sum.isEmpty()) return null
    val d0 = sum.keys.min(); val d1 = sum.keys.max()
    val days = IntArray(d1 - d0 + 1) { d0 + it }
    return NightSeries(days, DoubleArray(days.size) { i -> sum[days[i]]?.let { it[0] / it[1] } ?: Double.NaN })
}

fun hrvNightly(ds: Dataset): NightSeries? = ds.parts.hrv.let { r -> nightlyMean(DoubleArray(r.size) { r[it].dbl("ts") }, DoubleArray(r.size) { r[it].dbl("v") }, ds.clock) }
fun tempNightly(ds: Dataset): NightSeries? = ds.parts.temp.let { r -> nightlyMean(DoubleArray(r.size) { r[it].dbl("ts") }, DoubleArray(r.size) { r[it].dbl("t") }, ds.clock) }

/** R: zfun. Robust z-score against the previous [win] values; needs 7 of them. */
fun zfun(y: DoubleArray, win: Int, floor: Double): DoubleArray {
    val z = DoubleArray(y.size) { Double.NaN }
    for (i in 1 until y.size) {
        val w = y.copyOfRange(max(0, i - win), i).valid()
        if (w.size >= 7 && !y[i].isNaN()) z[i] = (y[i] - md(w)) / max(mad(w), floor)
    }
    return z
}

/** Nightly statistics the watch writes itself (R: SS / sleep_extra). -1 means "not measured". */
class SleepStat(val day: Int, val score: Double, val rdi: Double, val breath: Double, val spoMin: Double, val latency: Double, val snore: Double, val avgSpo: Double, val avgHr: Double, val avgHrv: Double)

fun sleepStats(ds: Dataset): List<SleepStat> {
    fun col(r: Row, n: String): Double { val v = r.dbl(n); return if (!v.isNaN() && v >= 0) v else Double.NaN }
    return ds.parts.sstat.map { r ->
        val wk = col(r, "WAKEUP_TIME"); val tsn = if (!wk.isNaN() && wk > 0) wk else r.dbl("TIMESTAMP")
        SleepStat(ds.clock.day(tsec2(tsn).toLong()), col(r, "SLEEP_SCORE"), col(r, "RDI"), col(r, "AVG_BREATH_RATE"), col(r, "MIN_OXYGEN_SATURATION"),
            col(r, "SLEEP_LATENCY"), col(r, "SNORE_FREQ"), col(r, "AVG_OXYGEN_SATURATION"), col(r, "AVG_HEART_RATE"), col(r, "AVG_HRV"))
    }.filter { !it.day.toDouble().isNaN() }.groupBy { it.day }.map { it.value.last() }.sortedBy { it.day }
}

/** One night of skin temperature (R: temp_rhythm). */
class TempNight(val day: Int, val mean: Double, val lo: Double, val hi: Double, val rise: Double, val nadirH: Double, val n: Int)

fun tempRhythm(ds: Dataset): List<TempNight> {
    val tp = ds.parts.temp.map { tsec2(it.dbl("ts")) to it.dbl("t") }.filter { !it.second.isNaN() && it.second in 25.0..40.0 }.sortedBy { it.first }
    if (tp.size <= 20) return emptyList()
    val ts = DoubleArray(tp.size) { tp[it].first }; val tv = DoubleArray(tp.size) { tp[it].second }
    val nights = ds.sesX.filter { it.s.kind == "Night" }.groupBy { it.s.wakeDay }.toSortedMap().map { it.value.maxByOrNull { x -> x.s.asleep }!!.s }
    val out = ArrayList<TempNight>()
    for (s in nights) {
        val idx = ts.indices.filter { ts[it] >= s.start && ts[it] <= s.end }
        if (idx.size < 20) continue
        val z = DoubleArray(idx.size) { tv[idx[it]] }; val zt = DoubleArray(idx.size) { ts[idx[it]] }
        val pre = ts.indices.filter { ts[it] >= s.start - 3600 && ts[it] < s.start }.map { tv[it] }
        val post = idx.filter { ts[it] <= s.start + 2700 }.map { tv[it] }
        // centred 15-sample moving average, lowest point
        var best = -1; var bv = Double.POSITIVE_INFINITY
        for (j in 7 until z.size - 7) { var a = 0.0; for (k in -7..7) a += z[j + k]; a /= 15.0; if (a < bv) { bv = a; best = j } }
        out.add(TempNight(s.wakeDay, z.average(), qq(z, .05), qq(z, .95),
            if (pre.size >= 10 && post.size >= 10) post.average() - pre.average() else Double.NaN, if (best >= 0) (zt[best] - s.start) / 3600.0 else Double.NaN, idx.size))
    }
    return out
}

/** One night of SpO2 inside sleep (R: spo_night). */
class SpoNight(val day: Int, val mean: Double, val min: Double, val p94: Double, val p90: Double, val n: Int)

fun spoNights(ds: Dataset): Pair<List<SpoNight>, List<Triple<String, Double, Int>>> {
    val by = ds.minutes.filter { it.sidx >= 0 && !it.spo.isNaN() && it.spo > 0 }.groupBy { it.sidx }
    val nights = ArrayList<SpoNight>()
    val best = ds.sleep.ses.withIndex().filter { it.value.kind == "Night" }.groupBy { it.value.wakeDay }.toSortedMap().map { it.value.maxByOrNull { x -> x.value.asleep }!! }
    for (iv in best) {
        val z = by[iv.index].orEmpty(); if (z.size < 5) continue
        val v = DoubleArray(z.size) { z[it].spo }
        nights.add(SpoNight(iv.value.wakeDay, v.average(), v.min(), 100.0 * v.count { it < 94 } / v.size, 100.0 * v.count { it < 90 } / v.size, v.size))
    }
    val stage = ds.minutes.filter { it.sidx >= 0 && !it.spo.isNaN() && it.spo > 0 }.groupBy { it.stage ?: "Unstaged" }.map { Triple(it.key, it.value.map { m -> m.spo }.average(), it.value.size) }
    return nights to stage
}

// ------------------------------------------------------------------------------------------------ ECG (R: ecg_cur, ecg_peaks, ecg_deriv, ecg_label)
class EcgRec(val id: Double, val ts: Double, val hr: Double, val type: Double)

fun ecgList(ds: Dataset): List<EcgRec> {
    val have = ds.parts.ecgd.map { it.dbl("id") }.toSet()
    return ds.parts.ecg.filter { it.dbl("id") in have }.map { EcgRec(it.dbl("id"), it.dbl("ts"), it.dbl("hr"), it.dbl("a")) }.sortedByDescending { it.ts }
}

fun ecgLabel(a: Double): String {
    if (a.isNaN() || a == 0.0) return "no result"
    val nm = listOf("sinus rhythm", "atrial premature beats", "premature ventricular beats", "atrial fibrillation", "tachycardia", "bradycardia", "uncertain", "poor signal")
    val x = a.toInt()
    return nm.filterIndexed { i, _ -> (x and (1 shl i)) != 0 }.joinToString(" + ")
}

class EcgCur(val t: DoubleArray, val v: DoubleArray, val peaks: IntArray, val rr: DoubleArray, val fs: Double, val rec: EcgRec)

private fun runMedian(x: DoubleArray, k: Int): DoubleArray {
    val h = k / 2; val out = DoubleArray(x.size)
    for (i in x.indices) { val a = maxOf(0, i - h); val b = minOf(x.size - 1, i + h); out[i] = md(x.copyOfRange(a, b + 1)) }
    return out
}

fun ecgPeaks(x0: DoubleArray, fs: Double): IntArray {
    val s = if (x0.max() >= -x0.min()) 1.0 else -1.0
    val x = DoubleArray(x0.size) { s * x0[it] }; val th = 0.5 * x.max()
    val idx = x.indices.filter { x[it] > th }; if (idx.isEmpty()) return IntArray(0)
    val out = ArrayList<Int>(); var grp = ArrayList<Int>(); grp.add(idx[0])
    for (k in 1 until idx.size) { if (idx[k] - idx[k - 1] > fs * 0.2) { out.add(grp.maxByOrNull { x[it] }!!); grp = ArrayList() }; grp.add(idx[k]) }
    out.add(grp.maxByOrNull { x[it] }!!)
    return out.toIntArray()
}

fun ecgCurrent(ds: Dataset, e: EcgRec): EcgCur? {
    val d = ds.parts.ecgd.filter { it.dbl("id") == e.id }.sortedBy { it.dbl("td") }
    if (d.size <= 1000) return null
    val sum = ds.parts.ecg.first { it.dbl("id") == e.id }
    val dur = max((sum.dbl("ets") - sum.dbl("ts")) / 1000.0, 1.0); val fs = d.size / dur
    val raw = DoubleArray(d.size) { d[it].dbl("v") }
    val k = 2 * Math.round(fs * .4 / 2).toInt() + 1
    val base = runMedian(raw, k)
    var v = DoubleArray(raw.size) { raw[it] - base[it] }
    val m = v.maxOf { abs(it) }.coerceAtLeast(1e-9); v = DoubleArray(v.size) { v[it] / m }
    val pk = ecgPeaks(v, fs); val tt = DoubleArray(v.size) { it / fs }
    val rr = if (pk.size > 2) DoubleArray(pk.size - 1) { (tt[pk[it + 1]] - tt[pk[it]]) * 1000 } else DoubleArray(0)
    return EcgCur(tt, v, pk, rr, fs, e)
}

fun ecgDerivatives(v: DoubleArray, fs: Double): List<DoubleArray> {
    fun sm(x: DoubleArray, k: Int = 5): DoubleArray = DoubleArray(x.size) { i ->
        if (i < k / 2 || i >= x.size - k / 2) x[i] else { var a = 0.0; for (j in -(k / 2)..(k / 2)) a += x[i + j]; a / k }
    }
    fun d(x: DoubleArray): DoubleArray = sm(DoubleArray(x.size) { if (it < x.size - 1) (x[it + 1] - x[it]) * fs else 0.0 })
    fun nz(x: DoubleArray): DoubleArray { val m = x.maxOf { abs(it) }.coerceAtLeast(1e-9); return DoubleArray(x.size) { x[it] / m } }
    val d1 = d(sm(v)); val d2 = d(d1); val d3 = d(d2)
    return listOf(nz(d1), nz(d2), nz(d3))
}

fun ecgStats(c: EcgCur): String {
    val rr = c.rr
    if (rr.size < 3) return "Too few heartbeats detected in this recording."
    val diffs = DoubleArray(rr.size - 1) { rr[it + 1] - rr[it] }
    return String.format(java.util.Locale.US, "%d beats found: heart rate %.0f bpm (watch: %.0f), RR %.0f to %.0f ms, SDNN %.0f ms, RMSSD %.0f ms. Watch classification: %s. For information only, not a diagnosis.",
        c.peaks.size, 60000 / md(rr), c.rec.hr, rr.min(), rr.max(), sdev(rr), sqrt(diffs.sumOf { it * it } / diffs.size), ecgLabel(c.rec.type))
}
