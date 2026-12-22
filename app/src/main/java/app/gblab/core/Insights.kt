package app.gblab.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil

// ------------------------------------------------------------------------------------------------ daily table with workout columns
/** One day with the workout columns the insight plots need (R: DD with sport_min, trimp, sessions). */
class DayX(val d: Daily, val sportMin: Double, val trimp: Double, val sessions: Double) {
    val day: Int get() = d.day
}

fun dayX(ds: Dataset): List<DayX> {
    val w = ds.workouts.groupBy { it.day }
    return ds.daily.map { d ->
        val l = w[d.day].orEmpty()
        DayX(d, l.sumOf { it.dur }, l.sumOf { if (it.trimp.isNaN()) 0.0 else it.trimp }, l.size.toDouble())
    }
}

class InsMetric(val id: String, val label: String, val better: String, val dig: Int, val weekly: Boolean, val sel: (DayX) -> Double)

/** R: INS_WM (the measures that exist so far; HRV, skin temperature, blood oxygen and sedentary time follow with their data tables). */
val INS_METRICS = listOf(
    InsMetric("steps", "Steps per day", "up", 0, false) { it.d.steps.toDouble() },
    InsMetric("mem", "Active minutes per week", "up", 0, true) { it.d.mem.toDouble() },
    InsMetric("sport_min", "Workout minutes per week", "up", 0, true) { it.sportMin },
    InsMetric("trimp", "Workout load per week (TRIMP)", "up", 0, true) { it.trimp },
    InsMetric("asleep_h", "Sleep (h per night)", "up", 1, false) { it.d.asleepH },
    InsMetric("eff", "Sleep efficiency (%)", "up", 1, false) { it.d.eff },
    InsMetric("deep_pct", "Deep-sleep share (%)", "up", 1, false) { it.d.deepPct },
    InsMetric("hr_night", "Lowest sleeping HR (bpm)", "down", 1, false) { it.d.hrNight },
    InsMetric("dip", "Night HR dip (%)", "up", 1, false) { it.d.dip },
    InsMetric("stress", "Stress score", "down", 0, false) { it.d.stress },
    InsMetric("vo2", "Fitness proxy VO2max", "up", 1, false) { it.d.vo2 },
)

fun insMetric(id: String): InsMetric = INS_METRICS.first { it.id == id }

// ------------------------------------------------------------------------------------------------ usual range (R: ins_baseline)
class BasePoint(val day: Int, val x: Double, val med: Double, val lo: Double, val hi: Double)

/** Median and about 80 % of normal days (k = 1.28 robust SDs) from the 30 days before each day; needs 10 values. */
fun insBaseline(days: IntArray, x: DoubleArray, win: Int = 30, minN: Int = 10, k: Double = 1.28): List<BasePoint> =
    days.indices.map { i ->
        val v = ArrayList<Double>()
        for (j in days.indices) if (days[j] < days[i] && days[j] >= days[i] - win && !x[j].isNaN()) v.add(x[j])
        var med = Double.NaN; var lo = Double.NaN; var hi = Double.NaN
        if (v.size >= minN) {
            val arr = v.toDoubleArray(); val m = md(arr)
            var s = mad(arr); if (!(s > 0) || s.isNaN()) s = sdev(arr)
            if (s > 0 && !s.isNaN()) { med = m; lo = m - k * s; hi = m + k * s }
        }
        BasePoint(days[i], x[i], med, lo, hi)
    }

/** R: ins_band_text. Returns (headline kind, text). kind = worse | better | normal | none. */
fun bandText(b: List<BasePoint>, c0: Int, c1: Int, better: String, dig: Int): Pair<String, String> {
    val z = b.filter { it.day in c0..c1 && !it.x.isNaN() }
    if (z.isEmpty()) return "none" to "No data in this period."
    val ok = z.filter { !it.lo.isNaN() }
    if (ok.size < 3) return "none" to "Not enough earlier days yet to define your usual range (needs about 10)."
    val nl = ok.count { it.x < it.lo }; val nh = ok.count { it.x > it.hi }; val ni = ok.size - nl - nh
    fun f(v: Double) = String.format(java.util.Locale.US, "%.${dig}f", v)
    val range = "Usual range ${f(ok.map { it.lo }.average())} to ${f(ok.map { it.hi }.average())} (median ${f(ok.map { it.med }.average())}), from the 30 days before each day."
    if (better == "neutral") return "normal" to "$ni of ${ok.size} days inside your usual range, $nh above it, $nl below it. $range"
    val nbad = if (better == "up") nl else nh; val ngood = if (better == "up") nh else nl
    val thr = maxOf(2, ceil(ok.size / 3.0).toInt())
    val kind = if (nbad >= thr && nbad > ngood) "worse" else if (ngood >= thr && ngood > nbad) "better" else "normal"
    val head = when (kind) { "worse" -> "Mostly worse than usual. "; "better" -> "Mostly better than usual. "; else -> "Within your normal range. " }
    return kind to head + "$ni of ${ok.size} days inside it, $ngood better, $nbad worse. $range"
}

// ------------------------------------------------------------------------------------------------ change vs previous period (R: ins_win)
class ChangeRow(val m: InsMetric, val cur: Double, val prv: Double, val es: Double) {
    val sig: String get() = if (es.isNaN() || abs(es) < 0.2 || m.better == "neutral") "steady" else if ((m.better == "up") == (es > 0)) "better" else "worse"
}

class ChangeWin(val last: Int, val n: Int, val rows: List<ChangeRow>)

fun insWinRange(x: List<DayX>, c0: Int, c1: Int, p0: Int, p1: Int): List<ChangeRow> {
    val n = c1 - c0 + 1
    return INS_METRICS.map { m ->
        val a = x.filter { it.day in c0..c1 }.map { m.sel(it) }.toDoubleArray()
        val b = x.filter { it.day in p0..p1 }.map { m.sel(it) }.toDoubleArray()
        val sdv = sdev(DoubleArray(x.size) { m.sel(x[it]) })
        val na = a.count { !it.isNaN() }; val nb = b.count { !it.isNaN() }; val mi = ceil(n / 3.0).toInt()
        val es = if (na >= mi && nb >= mi && !sdv.isNaN() && sdv > 0) (mn(a) - mn(b)) / sdv else Double.NaN
        val f = if (m.weekly) 7.0 else 1.0
        ChangeRow(m, mn(a) * f, mn(b) * f, es)
    }
}

fun insWin(x: List<DayX>, n: Int): ChangeWin? {
    val has = x.filter { it.d.steps > 0 || !it.d.asleepH.isNaN() || !it.d.hrNight.isNaN() }
    if (has.isEmpty()) return null
    val last = has.last().day
    return ChangeWin(last, n, insWinRange(x, last - n + 1, last, last - 2 * n + 1, last - n))
}

// ------------------------------------------------------------------------------------------------ cumulative period (R: ins_cum_html)
class Cum(val cur: DoubleArray, val prv: DoubleArray, val nd: Int, val pd: Int, val el: Int, val proj: Double)

val INS_CUM = listOf(
    "steps" to "Steps", "mem" to "Active minutes", "sport_min" to "Workout minutes", "sessions" to "Workout sessions", "trimp" to "Workout load (TRIMP)",
)

fun cumValue(d: DayX, id: String): Double = when (id) {
    "steps" -> d.d.steps.toDouble(); "mem" -> d.d.mem.toDouble(); "sport_min" -> d.sportMin; "sessions" -> d.sessions; else -> d.trimp
}

fun cumulative(x: List<DayX>, id: String, start: Int, last: Int, month: Boolean): Cum? {
    val nd: Int; val pd: Int; val pm0: Int
    if (month) {
        val s = LocalDate.ofEpochDay(start.toLong()); val p = s.minusMonths(1)
        nd = s.lengthOfMonth(); pd = p.lengthOfMonth(); pm0 = p.toEpochDay().toInt()
    } else { nd = 7; pd = 7; pm0 = start - 7 }
    val el = minOf(nd, last - start + 1); if (el < 1) return null
    val by = HashMap<Int, Double>(); for (d in x) { val v = cumValue(d, id); if (!v.isNaN()) by[d.day] = v }
    fun cs(s: Int, n: Int): DoubleArray { var acc = 0.0; return DoubleArray(n) { acc += by[s + it] ?: 0.0; acc } }
    val cur = cs(start, el); val prv = cs(pm0, pd)
    if (maxOf(cur.max(), prv.max()) <= 0) return null
    val proj = if (el >= (if (month) 5 else 3) && el < nd) cur[el - 1] / el * nd else Double.NaN
    return Cum(cur, prv, nd, pd, el, proj)
}

// ------------------------------------------------------------------------------------------------ training load (R: LOAD)
class LoadDay(val day: Int, val load: Double, val atl: Double, val ctl: Double)

fun loadSeries(ds: Dataset): List<LoadDay> {
    val w = ds.workouts.filter { !it.trimp.isNaN() }
    if (w.isEmpty()) return emptyList()
    val d0 = w.minOf { it.day }; val d1 = ds.daily.last().day
    if (d1 < d0) return emptyList()
    val by = w.groupBy { it.day }
    val l = DoubleArray(d1 - d0 + 1) { by[d0 + it]?.sumOf { x -> x.trimp } ?: 0.0 }
    fun ewma(n: Int): DoubleArray { val lam = 2.0 / (n + 1); val o = DoubleArray(l.size); var prev = l[0]
        for (i in l.indices) { prev = if (i == 0) l[0] else lam * l[i] + (1 - lam) * prev; o[i] = prev }; return o }
    val atl = ewma(7); val ctl = ewma(28)
    return l.indices.map { LoadDay(d0 + it, l[it], atl[it], ctl[it]) }
}

// ------------------------------------------------------------------------------------------------ fitness verdict (R: ins_fit)
class FitVerdict(val ok: Boolean, val msg: String, val verdict: String, val conf: String, val lines: List<String>)

fun insFit(x: List<DayX>, load: List<LoadDay>): FitVerdict {
    val has = x.filter { it.d.steps > 0 || !it.d.asleepH.isNaN() || !it.d.hrNight.isNaN() }
    if (has.isEmpty()) return FitVerdict(false, "No data.", "", "", emptyList())
    val span = has.last().day - has.first().day + 1
    val k = if (span >= 120) 28 else if (span >= 56) 21 else 14
    if (span < 2 * k) return FitVerdict(false, "A fitness verdict needs about ${2 * k} days of data (you have $span in the selected range).", "", "", emptyList())
    val w = insWin(x, k)!!
    var nb = 0; var nw = 0; val lines = ArrayList<String>()
    for (r in w.rows.filter { it.m.id in listOf("hr_night", "vo2", "dip") }) {
        if (r.es.isNaN()) continue
        if (r.sig == "better") nb++; if (r.sig == "worse") nw++
        lines.add("${r.m.label}: ${String.format(java.util.Locale.US, "%.${r.m.dig}f", r.cur)} vs ${String.format(java.util.Locale.US, "%.${r.m.dig}f", r.prv)} before (${r.sig})")
    }
    if (load.size > 2 * k) {
        val c1 = load.last().ctl; val c0 = load[load.size - 1 - k].ctl
        if (!c0.isNaN() && c0 > 5) {
            val r = (c1 - c0) / c0; val sg = if (r > .1) "better" else if (r < -.1) "worse" else "steady"
            if (sg == "better") nb++; if (sg == "worse") nw++
            lines.add(String.format(java.util.Locale.US, "Training fitness load (28-day EWMA): %.0f vs %.0f, %d days ago (%s)", c1, c0, k, sg))
        }
    }
    val t = trendStats(DoubleArray(x.size) { x[it].day.toDouble() }, DoubleArray(x.size) { x[it].d.hrNight })
    if (!t.p.isNaN() && t.p < .05) lines.add(String.format(java.util.Locale.US, "Long-term sleeping-HR trend: %+.1f bpm per month (p = %.2g)", t.slope * 30, t.p))
    val verdict = if (nb > nw) "improving" else if (nw > nb) "declining" else "stable"
    return FitVerdict(true, "", verdict, if (maxOf(nb, nw) >= 2) "several independent signs agree" else "only tentative signs", lines)
}

// ------------------------------------------------------------------------------------------------ per-night table for "explore a pattern" (R: NT)
class NightRow(
    val kd: Int, val wake: Int, val onsetMin: Double, val asleepH: Double, val eff: Double, val deepPct: Double, val hrNight: Double, val hrSleep: Double,
    val dip: Double, val steps: Double, val mem: Double, val stress: Double,
    val napMin: Double, val wkMin: Double, val wkTrimp: Double, val late: Boolean?, val hard: Boolean?,
)

fun nightTable(ds: Dataset): List<NightRow> {
    val clock = ds.clock; val zone = java.time.ZoneId.of(ds.settings.tz)
    val nights = ds.sesX.filter { it.s.kind == "Night" }.groupBy { clock.day((it.s.start - 6 * 3600).toLong()) }.toSortedMap().map { (kd, g) -> kd to g.maxByOrNull { it.s.asleep }!! }
    if (nights.isEmpty()) return emptyList()
    val dBy = ds.daily.associateBy { it.day }
    val naps = ds.sesX.filter { it.s.kind == "Nap" }.groupBy { it.s.wakeDay }.mapValues { e -> e.value.sumOf { it.s.asleep } }
    val wBy = ds.workouts.groupBy { it.day }
    val dayTrimp = wBy.mapValues { e -> e.value.sumOf { if (it.trimp.isNaN()) 0.0 else it.trimp } }
    val pos = dayTrimp.values.filter { it > 0 }
    val hardThr = if (pos.size >= 8) qq(pos.toDoubleArray(), .75) else Double.NaN
    return nights.map { (kd, st) ->
        val s = st.s; val stg = s.deep + s.light + s.rem
        val wd = dBy[s.wakeDay]; val kdd = dBy[kd]
        val ws = wBy[kd].orEmpty()
        val wkMin = ws.sumOf { it.dur }; val tr = dayTrimp[kd] ?: 0.0
        var endH = Double.NaN
        for (w in ws) {
            val st0 = java.time.Instant.ofEpochSecond(w.start.toLong()).atZone(zone); val en = java.time.Instant.ofEpochSecond((w.start + w.dur * 60).toLong()).atZone(zone)
            val sh = st0.hour + st0.minute / 60.0; var eh = en.hour + en.minute / 60.0; if (eh < sh) eh += 24
            if (endH.isNaN() || eh > endH) endH = eh
        }
        NightRow(
            kd, s.wakeDay, Math.floorMod(clock.minuteOfDay(s.start.toLong()) - 18 * 60, 1440).toDouble(), s.asleep / 60.0, s.eff, if (stg > 0) 100 * s.deep / stg else Double.NaN,
            st.hrP5, st.hrMed, wd?.dip ?: Double.NaN, kdd?.steps?.toDouble() ?: Double.NaN, kdd?.mem?.toDouble() ?: Double.NaN, kdd?.stress ?: Double.NaN,
            naps[kd] ?: 0.0, wkMin, tr, if (wkMin > 0 && !endH.isNaN()) endH >= 19.5 else null, if (hardThr.isNaN()) null else tr >= hardThr,
        )
    }
}

class OutDef(val id: String, val label: String, val sel: (NightRow) -> Double)

val INS_OUT = listOf(
    OutDef("onset_min", "sleep-onset time") { it.onsetMin }, OutDef("asleep_h", "sleep duration (h)") { it.asleepH }, OutDef("eff", "sleep efficiency (%)") { it.eff },
    OutDef("deep_pct", "deep-sleep share (%)") { it.deepPct }, OutDef("hr_night", "lowest sleeping heart rate") { it.hrNight },
    OutDef("hr_sleep", "median sleeping heart rate") { it.hrSleep }, OutDef("dip", "night-time heart-rate dip (%)") { it.dip },
)

class GrpDef(val id: String, val label: String, val vs: String, val f: (NightRow) -> Boolean?)

val INS_GRP = listOf(
    GrpDef("nap", "a nap", "days without a nap") { it.napMin > 0 },
    GrpDef("long_nap", "a long nap (45+ min)", "days with a shorter nap") { if (it.napMin > 0) it.napMin >= 45 else null },
    GrpDef("workout", "a workout", "rest days") { it.wkMin > 0 },
    GrpDef("hard", "a hard workout", "other days") { it.hard },
    GrpDef("late", "a workout ending after 19:30", "days with an earlier workout") { if (it.wkMin > 0) it.late else null },
)

/** R: ins_clock. Minutes after 18:00 -> clock text. */
fun insClock(m: Double): String { val c = Math.floorMod(Math.round(m + 1080).toInt(), 1440); return String.format(java.util.Locale.US, "%02d:%02d", (c / 60) % 24, c % 60) }

// ------------------------------------------------------------------------------------------------ heart-rate recovery (R: hrr_tbl)
class HrrRow(val start: Double, val sport: String, val dur: Double, val hrEnd: Double, val drop1: Double, val drop2: Double)

fun hrrTable(ds: Dataset): List<HrrRow> {
    val out = ArrayList<HrrRow>()
    for (w in ds.workouts) {
        val en = w.start + w.dur * 60
        val lo = findInterval(ds.minuteTimes, en - 101); var hi = lo
        val z = ArrayList<Minute>()
        while (hi < ds.minutes.size && ds.minutes[hi].t <= en + 170) { val m = ds.minutes[hi]; if (!m.hr.isNaN() && m.hr > 0) z.add(m); hi++ }
        if (z.size < 3) continue
        val he = z.filter { it.t >= en - 100 && it.t <= en }.map { it.hr }.maxOrNull() ?: continue
        fun near(sec: Int): Double = z.filter { abs(it.t - (en + sec)) <= 40 }.minByOrNull { abs(it.t - (en + sec)) }?.hr ?: Double.NaN
        val d1 = he - near(60)
        if (w.dur >= 8 && he >= 0.6 * ds.hrMax && !d1.isNaN()) out.add(HrrRow(w.start, w.sport, w.dur, he, d1, he - near(120)))
    }
    return out
}

/** Average cumulative curve of all complete earlier months: what a typical month looks like day by day. */
fun avgCumulative(x: List<DayX>, id: String, currentStart: Int, firstDay: Int): DoubleArray? {
    // mean of all recorded data for each day of the month, summed up
    val by = x.map { LocalDate.ofEpochDay(it.day.toLong()).dayOfMonth to cumValue(it, id) }.filter { !it.second.isNaN() }
    if (by.isEmpty()) return null
    val all = by.map { it.second }.average()
    val dom = by.groupBy({ it.first }, { it.second })
    var acc = 0.0
    return DoubleArray(31) { acc += dom[it + 1]?.average() ?: all; acc }
}
