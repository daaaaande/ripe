package app.gblab.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ---------------------------------------------------------------- sessions with heart-rate detail
class SesStat(
    val s: SleepSession, val hrMed: Double, val hrP5: Double,
    val hrDeep: Double, val hrLight: Double, val hrRem: Double, val spoMean: Double,
)

/** R: SES(). Adds heart-rate medians per stage to every session. */
fun sesStats(ds: Dataset): List<SesStat> {
    val by = ds.minutes.filter { it.sidx >= 0 }.groupBy { it.sidx }
    return ds.sleep.ses.mapIndexed { i, s ->
        val ms = by[i].orEmpty()
        fun hrOf(stage: String?) = md(ms.filter { stage == null || it.stage == stage }.map { it.hr }.toDoubleArray())
        SesStat(s, hrOf(null), qq(ms.map { it.hr }.toDoubleArray(), .05), hrOf("Deep"), hrOf("Light"), hrOf("REM"), mn(ms.map { it.spo }.toDoubleArray()))
    }
}

/** One night (or an aggregate of nights) in hours; [day] is the wake-up day, or the period start when aggregated. */
class NightDay(
    val day: Int, val deep: Double, val light: Double, val rem: Double, val unst: Double, val awake: Double,
    val hrMed: Double, val hrP5: Double, val hrDeep: Double, val hrLight: Double, val hrRem: Double,
    val eff: Double, val midMin: Double, val asleep: Double,
) {
    val total: Double get() = deep + light + rem + unst + awake
}

/** R: NI(). */
fun nightly(stats: List<SesStat>): List<NightDay> =
    stats.filter { it.s.kind == "Night" }.groupBy { it.s.wakeDay }.toSortedMap().map { (day, g) ->
        fun m(sel: (SesStat) -> Double) = mn(g.map(sel).toDoubleArray())
        NightDay(
            day, g.sumOf { it.s.deep } / 60, g.sumOf { it.s.light } / 60, g.sumOf { it.s.rem } / 60, g.sumOf { it.s.unst } / 60,
            g.sumOf { it.s.window - it.s.asleep } / 60,
            m { it.hrMed }, m { it.hrP5 }, m { it.hrDeep }, m { it.hrLight }, m { it.hrRem },
            m { it.s.eff }, m { it.s.midMin }, g.sumOf { it.s.asleep } / 60,
        )
    }

fun weekStart(day: Int): Int = day - Math.floorMod(day + 3, 7)
fun monthStart(day: Int): Int = LocalDate.ofEpochDay(day.toLong()).withDayOfMonth(1).toEpochDay().toInt()
/** ISO weekday, Monday = 1 ... Sunday = 7. */
fun isoDow(day: Int): Int = Math.floorMod(day + 3, 7) + 1

/** R: agg_nights. how = Nightly | Weekly mean | Monthly mean. */
fun aggNights(nd: List<NightDay>, how: String): List<NightDay> {
    if (how == "Nightly") return nd
    val key: (NightDay) -> Int = { n -> if (how == "Weekly mean") weekStart(n.day) else monthStart(n.day) }
    return nd.groupBy(key).toSortedMap().map { (k, g) ->
        fun m(sel: (NightDay) -> Double) = mn(g.map(sel).toDoubleArray())
        NightDay(k, m { it.deep }, m { it.light }, m { it.rem }, m { it.unst }, m { it.awake }, m { it.hrMed }, m { it.hrP5 },
            m { it.hrDeep }, m { it.hrLight }, m { it.hrRem }, m { it.eff }, m { it.midMin }, m { it.asleep })
    }
}

// ---------------------------------------------------------------- sleep regularity index
class SriDay(val day: Int, val sri: Double, val roll7: Double)

/** R: sri_daily (Phillips 2017): agreement of the sleep/wake state 24 h apart. */
fun sriDaily(ds: Dataset): List<SriDay>? {
    val m = ds.minutes
    if (m.size < 2880) return null
    val t0 = m.first().t
    val nn = ((m.last().t - t0) / 60.0).toInt() + 1
    if (nn <= 1440) return null
    val have = BooleanArray(nn); val st = BooleanArray(nn)
    for (x in m) { val k = Math.round((x.t - t0) / 60.0).toInt(); if (k in 0 until nn) { have[k] = true; st[k] = x.stage != null && x.stage != "Awake" } }
    val sum = HashMap<Int, DoubleArray>()          // day -> [sum, count]
    for (i in 0 until nn - 1440) {
        if (!(have[i] && have[i + 1440])) continue
        val a = sum.getOrPut(ds.clock.day(t0 + i * 60L)) { DoubleArray(2) }
        a[0] += if (st[i] == st[i + 1440]) 1.0 else 0.0; a[1] += 1.0
    }
    if (sum.isEmpty()) return null
    val d0 = sum.keys.min(); val d1 = sum.keys.max()
    val days = (d0..d1).toList()
    val sri = DoubleArray(days.size) { i -> sum[days[i]]?.let { 100.0 * (2.0 * it[0] / it[1] - 1.0) } ?: Double.NaN }
    val roll = rollFun(sri, 7, 4)
    return days.indices.map { SriDay(days[it], sri[it], roll[it]) }
}

// ---------------------------------------------------------------- resting heart rate against a personal baseline
class RhrPoint(val day: Int, val y: Double, val base: Double, val sd: Double, val flag: Boolean, val roll: Double)

fun mad(x: DoubleArray): Double { val m = md(x); return 1.4826 * md(DoubleArray(x.size) { abs(x[it] - m) }) }

/** R: RH(). Baseline = median of the previous 28 days (needs 7), band = +/- 2 robust SD. */
fun rhrSeries(days: IntArray, y: DoubleArray): List<RhrPoint> {
    val n = y.size
    val base = DoubleArray(n) { Double.NaN }; val sdv = DoubleArray(n) { Double.NaN }
    for (i in 1 until n) {
        val w = y.copyOfRange(max(0, i - 28), i).valid()
        if (w.size >= 7) { base[i] = md(w); sdv[i] = max(mad(w), 1.0) }
    }
    val roll = rollFun(y, 7, 3)
    return (0 until n).map { i ->
        val z = (y[i] - base[i]) / sdv[i]
        RhrPoint(days[i], y[i], base[i], sdv[i], !z.isNaN() && z > 2, roll[i])
    }
}

// ---------------------------------------------------------------- social jetlag
/** R: p_sjl. Returns (month start day, minutes later on free days). */
fun socialJetlag(stats: List<SesStat>, freeDays: Set<Int>): List<Pair<Int, Double>> {
    val nt = stats.filter { it.s.kind == "Night" }
    return nt.groupBy { monthStart(it.s.wakeDay) }.toSortedMap().mapNotNull { (mon, g) ->
        val free = g.filter { isoDow(it.s.wakeDay) in freeDays }; val work = g.filter { isoDow(it.s.wakeDay) !in freeDays }
        if (free.size >= 2 && work.size >= 3) mon to (mn(free.map { it.s.midMin }.toDoubleArray()) - mn(work.map { it.s.midMin }.toDoubleArray())) else null
    }
}

// ---------------------------------------------------------------- hourly aggregates
class HourStat(val h: Int, val lo: Double, val hi: Double, val med: Double, val asleep: Boolean)

/** R: p_home_hrh. Heart rate per hour of one day. */
fun hourStats(minutes: List<Minute>, day: Int): List<HourStat> =
    minutes.filter { it.day == day && !it.hr.isNaN() }.groupBy { it.hour }.toSortedMap().map { (h, g) ->
        val hr = g.map { it.hr }.toDoubleArray()
        HourStat(h, mi(hr), mx(hr), md(hr), g.count { it.sidx >= 0 } >= g.size / 2.0)
    }

// ---------------------------------------------------------------- distributions
class BoxStat(val lo: Double, val q1: Double, val med: Double, val q3: Double, val hi: Double, val n: Int)

/** Tukey box: whiskers reach the most extreme value within 1.5 IQR (as plotly's default). */
fun boxStat(x: DoubleArray): BoxStat? {
    val v = x.valid(); if (v.isEmpty()) return null
    v.sort()
    val q1 = qq(v, .25); val q3 = qq(v, .75); val iqr = q3 - q1
    val lo = v.firstOrNull { it >= q1 - 1.5 * iqr } ?: v.first()
    val hi = v.lastOrNull { it <= q3 + 1.5 * iqr } ?: v.last()
    return BoxStat(lo, q1, qq(v, .5), q3, hi, v.size)
}

/** Gaussian kernel density on [lo, hi], Silverman bandwidth. Large samples are thinned for speed. */
fun kde(x: DoubleArray, points: Int = 40): Pair<DoubleArray, DoubleArray>? {
    var v = x.valid(); if (v.size < 2) return null
    if (v.size > 3000) { val src = v; val step = src.size / 3000.0; v = DoubleArray(3000) { src[(it * step).toInt()] } }
    val s = sdev(v); val q = qq(v, .75) - qq(v, .25)
    var bw = 0.9 * min(s, if (q > 0) q / 1.34 else s) * Math.pow(v.size.toDouble(), -0.2)
    if (!(bw > 0)) bw = 1.0
    val lo = v.min(); val hi = v.max()
    if (hi <= lo) return null
    val ys = DoubleArray(points) { lo + (hi - lo) * it / (points - 1) }
    val dens = DoubleArray(points) { i -> v.sumOf { val z = (ys[i] - it) / bw; Math.exp(-0.5 * z * z) } }
    return ys to dens
}

// ---------------------------------------------------------------- correlation
class Corr(val r: Double, val p: Double, val n: Int, val slope: Double, val icpt: Double)

fun pearson(x: DoubleArray, y: DoubleArray): Corr {
    val idx = x.indices.filter { !x[it].isNaN() && !y[it].isNaN() }
    val n = idx.size
    if (n < 3) return Corr(Double.NaN, Double.NaN, n, Double.NaN, Double.NaN)
    val mx = idx.sumOf { x[it] } / n; val my = idx.sumOf { y[it] } / n
    var sxx = 0.0; var syy = 0.0; var sxy = 0.0
    for (i in idx) { sxx += (x[i] - mx) * (x[i] - mx); syy += (y[i] - my) * (y[i] - my); sxy += (x[i] - mx) * (y[i] - my) }
    if (sxx == 0.0 || syy == 0.0) return Corr(Double.NaN, Double.NaN, n, Double.NaN, Double.NaN)
    val r = sxy / sqrt(sxx * syy)
    // Fisher z transformation for the p-value (needs n > 3)
    val rc = r.coerceIn(-0.999999, 0.999999)
    val p = if (n > 3) pTwoSided(0.5 * Math.log((1 + rc) / (1 - rc)) * sqrt(n - 3.0)) else Double.NaN
    return Corr(r, p, n, sxy / sxx, my - sxy / sxx * mx)
}

// ---------------------------------------------------------------- radar (this month vs last month)
class RadarAx(val label: String, val better: String, val unit: String, val dig: Int, val cur: Double, val base: Double, val all: Double, val score: Double, val allScore: Double)

private class AxDef(val id: String, val label: String, val better: String, val unit: String, val dig: Int)

private val RAD = listOf(
    AxDef("asleep_h", "Sleep duration", "up", "h / night", 1), AxDef("eff", "Sleep efficiency", "up", "%", 0),
    AxDef("reg", "Sleep regularity", "down", "min (SD of midpoint)", 0), AxDef("steps", "Steps", "up", "/ day", 0),
    AxDef("mem", "Active minutes", "up", "/ day", 0), AxDef("rhr", "Resting heart rate", "down", "bpm", 0),
    AxDef("stress", "Stress", "down", "score", 0),
)

/** R: radar_calc (workout, HRV and sedentary axes are added when those data exist). Scores are scaled so the earlier period = 1. */
fun radarCalc(daily: List<Daily>, f1: Int, l1: Int, f0: Int, l0: Int): List<RadarAx> {
    fun vals(a: Int, b: Int): Map<String, Double> {
        val s = daily.filter { it.day in a..b }
        val mid = s.map { it.midH }.toDoubleArray()
        return mapOf(
            "asleep_h" to mn(s.map { it.asleepH }.toDoubleArray()), "eff" to mn(s.map { it.eff }.toDoubleArray()),
            "reg" to (if (mid.count { !it.isNaN() } >= 5) sdev(mid) * 60 else Double.NaN),
            "steps" to mn(s.map { it.steps.toDouble() }.toDoubleArray()), "mem" to mn(s.map { it.mem.toDouble() }.toDoubleArray()),
            "rhr" to mn(s.map { it.rhrDay }.toDoubleArray()), "stress" to mn(s.map { it.stress }.toDoubleArray()),
        )
    }
    if (daily.isEmpty()) return emptyList()
    val cur = vals(f1, l1); val base = vals(f0, l0); val all = vals(daily.first().day, daily.last().day)
    return RAD.mapNotNull { a ->
        val c = cur[a.id]!!; val b = base[a.id]!!; val al = all[a.id]!!
        val ok = !c.isNaN() && !b.isNaN() && (b > 0 || a.better == "down") && !(a.better == "down" && c <= 0 && b <= 0)
        if (!ok) null else {
            val sc = (if (a.better == "up") c / b else if (c <= 0) 1.6 else b / c).coerceIn(0.0, 1.6)
            val asc = (if (al.isNaN()) 1.0 else if (a.better == "up") al / b else if (al <= 0) 1.6 else b / al).coerceIn(0.0, 1.6)
            RadarAx(a.label, a.better, a.unit, a.dig, c, b, al, sc, asc)
        }
    }
}

fun monthOf(day: Int): Int = LocalDate.ofEpochDay(day.toLong()).let { it.year * 12 + it.monthValue - 1 }
fun monthFirstDay(m: Int): Int = LocalDate.of(m / 12, m % 12 + 1, 1).toEpochDay().toInt()
fun monthLastDay(m: Int): Int = LocalDate.of(m / 12, m % 12 + 1, 1).plusMonths(1).toEpochDay().toInt() - 1

// ---------------------------------------------------------------- watch battery
class BattSeries(val name: String, val ts: DoubleArray, val lvl: DoubleArray)

/** R: p_batt data. One series per database file (= per watch). */
fun battSeries(parts: Parts): List<BattSeries> =
    parts.batt.groupBy { (it["dbf"] as? String) ?: "watch" }.map { (n, rows) ->
        val r = rows.filter { !it.dbl("ts").isNaN() && !it.dbl("lvl").isNaN() }.sortedBy { it.dbl("ts") }
        BattSeries(n, DoubleArray(r.size) { tsec2(r[it].dbl("ts")) }, DoubleArray(r.size) { r[it].dbl("lvl") })
    }.filter { it.ts.isNotEmpty() }

/** R: batt_txt. Mean drain in % per day from discharge intervals shorter than 12 h; null when there is too little data. */
fun battDrainPerDay(b: BattSeries): Double? {
    var dtSum = 0.0; var dlSum = 0.0
    for (i in 1 until b.ts.size) {
        val dt = (b.ts[i] - b.ts[i - 1]) / 86400.0; val dl = b.lvl[i] - b.lvl[i - 1]
        if (dl <= 0 && dt > 0 && dt < 0.5) { dtSum += dt; dlSum += -dl }
    }
    return if (dtSum >= 0.5 && dlSum > 0) dlSum / dtSum else null
}

// ---------------------------------------------------------------- energy reserve (body-battery style model)
class EnergySim(val t: DoubleArray, val level: DoubleArray, val charged: Double, val drained: Double)

private const val EN_CHARGE = 0.125
private const val EN_BASE = 0.012
private const val EN_ACT = 0.7
private const val EN_STRESS = 0.0008

/**
 * R: energy_sim. Reserve in points 0-100 in 5 minute steps from 60 at the start: sleep charges (deep 1.3x, REM 1x,
 * light 0.9x, awake in bed 0.25x), waking drains with a base rate plus squared heart-rate effort plus stress above 30.
 * An orientation model of my own, not a validated measure.
 */
fun energySim(ds: Dataset, dFrom: Int, dTo: Int): EnergySim? {
    val zone = java.time.ZoneId.of(ds.settings.tz)
    val warm = minOf(dFrom, maxOf(ds.daily.first().day, dTo - 9))   // same start for every window
    val shown = LocalDate.ofEpochDay(dFrom.toLong()).atStartOfDay(zone).toEpochSecond()
    val st0 = LocalDate.ofEpochDay(warm.toLong()).atStartOfDay(zone).toEpochSecond()
    val en = LocalDate.ofEpochDay(dTo.toLong() + 1).atStartOfDay(zone).toEpochSecond()
    val nb = Math.round((en - st0) / 300.0).toInt()
    val ms = ds.minutes.filter { it.day in warm..dTo }
    if (ms.isEmpty() || nb < 2) return null
    val sv = ds.parts.stress.sortedBy { it.ts }
    val svT = DoubleArray(sv.size) { sv[it].ts }
    val h0 = ds.hrRest; val hm = ds.hrMax
    val delta = DoubleArray(nb)
    for (m in ms) {
        val b = Math.floor((m.t - st0) / 300.0).toInt()
        if (b !in 0 until nb) continue
        val j = findInterval(svT, m.t.toDouble())
        val s = if (j > 0 && m.t - sv[j - 1].ts <= 5400) sv[j - 1].stress else 30.0
        val ihr = if (m.hr.isNaN()) 0.0 else ((m.hr - h0) / (hm - h0)).coerceIn(0.0, 1.0)
        val cw = when (m.stage) { "Deep" -> 1.3; "REM" -> 1.0; "Awake" -> 0.25; else -> 0.9 }
        delta[b] += if (m.sidx >= 0) EN_CHARGE * cw else -(EN_BASE + EN_ACT * ihr * ihr + EN_STRESS * max(s - 30.0, 0.0))
    }
    val lastT = ms.last().t
    val last = minOf(nb, Math.floor((lastT - st0) / 300.0).toInt() + 1)
    var lv = 60.0; var ch = 0.0; var dr = 0.0
    val t = DoubleArray(last) { st0 + it * 300.0 }; val level = DoubleArray(last)
    for (i in 0 until last) {
        val nl = (lv + delta[i]).coerceIn(0.0, 100.0)
        if (t[i] >= shown) { if (nl > lv) ch += nl - lv else dr += lv - nl }
        lv = nl; level[i] = lv
    }
    val from = t.indexOfFirst { it >= shown }
    if (from < 0) return null
    return EnergySim(t.copyOfRange(from, last), level.copyOfRange(from, last), ch, dr)
}

/** Spearman rank correlation (p-value from the Fisher approximation on ranks). */
fun spearman(x: DoubleArray, y: DoubleArray): Corr {
    val idx = x.indices.filter { !x[it].isNaN() && !y[it].isNaN() }
    fun rank(v: List<Double>): DoubleArray {
        val o = v.indices.sortedBy { v[it] }; val r = DoubleArray(v.size)
        var i = 0
        while (i < o.size) { var j = i; while (j + 1 < o.size && v[o[j + 1]] == v[o[i]]) j++; for (k in i..j) r[o[k]] = (i + j) / 2.0 + 1; i = j + 1 }
        return r
    }
    return pearson(rank(idx.map { x[it] }), rank(idx.map { y[it] }))
}

/** Two-sided Mann-Whitney / Wilcoxon rank-sum p-value, normal approximation with tie and continuity correction (as R's exact = FALSE). */
fun wilcoxonP(a: DoubleArray, b: DoubleArray): Double {
    val x = a.valid(); val y = b.valid(); val n1 = x.size; val n2 = y.size
    if (n1 < 2 || n2 < 2) return Double.NaN
    val all = (x.map { it to 0 } + y.map { it to 1 }).sortedBy { it.first }
    val ranks = DoubleArray(all.size); val ties = ArrayList<Int>()
    var i = 0
    while (i < all.size) { var j = i; while (j + 1 < all.size && all[j + 1].first == all[i].first) j++; for (k in i..j) ranks[k] = (i + j) / 2.0 + 1; ties.add(j - i + 1); i = j + 1 }
    val w = all.indices.filter { all[it].second == 0 }.sumOf { ranks[it] } - n1 * (n1 + 1) / 2.0
    val n = (n1 + n2).toDouble()
    val z0 = w - n1 * n2 / 2.0
    val sigma = Math.sqrt(n1 * n2 / 12.0 * ((n + 1) - ties.sumOf { it.toDouble().let { t -> t * t * t - t } } / (n * (n - 1))))
    if (sigma <= 0) return Double.NaN
    return pTwoSided((z0 - Math.signum(z0) * 0.5) / sigma)
}
