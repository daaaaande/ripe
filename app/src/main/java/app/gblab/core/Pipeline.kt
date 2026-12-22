package app.gblab.core

import java.time.ZoneId

data class Settings(
    val tz: String = ZoneId.systemDefault().id,
    val age: Int = 30,
    val male: Boolean = true,
    val hrMaxMethod: String = "tanaka",      // tanaka | fox | obs | man
    val hrMaxManual: Int = 190,
    val rhrManual: Int = 0,                  // 0 = automatic
    val realSteps: Boolean = true,
    val stepsGoal: Int = 8000,
    val cad: Int = 60,
    val blen: Int = 5,
    val artMargin: Int = 5,
    val gapMin: Int = 120,
    val napH: Double = 3.0,
    val light: Set<Int> = setOf(6),
    val deep: Set<Int> = setOf(7),
    val rem: Set<Int> = setOf(9),
    val awake: Set<Int> = setOf(8),
    val wake0: Int = 7,
    val wake1: Int = 22,
    val theme: String = "Dark",
    val need: Double = 7.5,                  // sleep need (h)
    val actGoal: Int = 30,                   // moderate-equivalent minutes per day
    val freeDays: Set<Int> = setOf(6, 7),    // ISO weekdays without alarm clock
    val napsCount: Boolean = false,          // add naps to the sleep hours of a day
    val mapTiles: Boolean = false,           // draw OpenStreetMap tiles under routes (needs internet)
)

enum class Cls { NONE, BOUT, ARTEFACT, OTHER }

/** One row of the minute table (R: M / M2). */
class Minute(
    val t: Long, val day: Int, val hour: Int,
    var steps: Int, val stepsM: Int, val kcal: Double, val dist: Double,
    val spo: Double, val hr: Double, val rhr: Double,
) {
    var cls: Cls = Cls.NONE
    var sidx: Int = -1
    var stage: String? = null
}

/** R: M(). */
fun buildMinutes(act: List<ActRow>, clock: Clock): List<Minute> =
    act.filter { it.src == 11 }.sortedBy { it.ts }.map {
        val steps = if (it.steps == NA_I) 0 else maxOf(it.steps, 0)
        Minute(
            t = it.ts, day = clock.day(it.ts), hour = clock.hour(it.ts),
            steps = steps, stepsM = steps,
            kcal = (if (it.cal == NA_I) 0 else maxOf(it.cal, 0)) / 1000.0,
            dist = (if (it.dist == NA_I) 0 else maxOf(it.dist, 0)).toDouble(),
            spo = if (it.spo != NA_I && it.spo in 1..100) it.spo.toDouble() else Double.NaN,
            hr = fixHr(it.hr),
            rhr = if (it.rhr != NA_I && it.rhr > 0) fixHr(it.rhr) else Double.NaN,
        )
    }

/** R: classify_steps. Walking bouts, probable arm-movement artefacts (no HR response), the rest. */
fun classifySteps(m: List<Minute>, cad: Int, len: Int, base: Double, margin: Int) {
    var i = 0
    while (i < m.size) {
        val ok = m[i].stepsM >= cad
        var j = i + 1
        while (j < m.size && m[j].t - m[j - 1].t == 60L && (m[j].stepsM >= cad) == ok) j++
        val bout = ok && (j - i) >= len
        for (k in i until j) {
            val x = m[k]
            x.cls = when {
                x.stepsM == 0 -> Cls.NONE
                bout -> Cls.BOUT
                !x.hr.isNaN() && x.hr <= base + margin -> Cls.ARTEFACT
                else -> Cls.OTHER
            }
        }
        i = j
    }
}

data class Daily(
    val day: Int, val n: Int, val cov: Double,
    val core: Int, val arte: Int, val stepsMeas: Int, val steps: Int, val kcal: Double,
    val hrP5: Double, val hrMed: Double, val hrMax: Double, val rhrW: Double,
    val hrSleep: Double, val hrAwake: Double,
    val mvpa: Int, val cad100: Int, val cad130: Int, val modMin: Int, val vigMin: Int,
    val spoMean: Double, val spoMin: Double,
    val asleepH: Double, val deepPct: Double, val midH: Double, val hrNight: Double, val eff: Double,
    val stress: Double, val stressHi: Double, val vo2: Double,
    val hrSed: Double = Double.NaN,          // median heart rate while awake and sitting still (awake resting)
) {
    val partial: Boolean get() = n < 1200
    val mem: Int get() = modMin + 2 * vigMin
    val dip: Double get() = 100.0 * (1.0 - hrSleep / hrAwake)
    val rhrDay: Double get() = if (rhrW.isNaN()) hrP5 else rhrW
}

class Dataset(
    val parts: Parts,
    val settings: Settings,
    val clock: Clock,
    val minutes: List<Minute>,
    val sleep: SleepResult,
    val daily: List<Daily>,
    val hrMax: Double,
    val hrRest: Double,
    val sedHr: Double,
    val fits: List<FitResult> = emptyList(),
) {
    val minuteTimes: LongArray by lazy { LongArray(minutes.size) { minutes[it].t } }
    val workouts: List<Workout> by lazy { buildWorkouts(this) }
    val sesX: List<SesStat> by lazy { sesStats(this) }
    val nights: List<NightDay> by lazy { nightly(sesX) }
    val sri: List<SriDay>? by lazy { sriDaily(this) }
}

fun hrMaxOf(s: Settings, minutes: List<Minute>): Double = when (s.hrMaxMethod) {
    "fox" -> 220.0 - s.age
    "obs" -> qq(DoubleArray(minutes.size) { minutes[it].hr }, .999)
    "man" -> s.hrMaxManual.toDouble()
    else -> 208.0 - 0.7 * s.age
}

/** Builds the minute table, sleep sessions and the daily summary from the raw parts (R: M, SL, M2, Dly). */
fun buildDataset(parts: Parts, s: Settings, fits: List<FitResult> = emptyList()): Dataset {
    val clock = Clock(ZoneId.of(s.tz))
    val minutes = buildMinutes(parts.act, clock)

    // ---- sleep segments from all three sources ----
    val inp = ArrayList<SegIn>()
    parts.act.filter { it.src == 13 }.forEach { inp.add(SegIn(it.ts.toDouble(), it.ots.toDouble(), it.kind, false)) }
    parts.act.filter { it.src == 10 }.forEach { inp.add(SegIn(it.ts.toDouble(), it.ots.toDouble(), -10, true)) }
    val sg = parts.sstage.map { it.dbl("ts") to it.int("stage") }.filter { !it.first.isNaN() }.sortedBy { it.first }
    if (sg.isNotEmpty()) {         // one row per minute (TruSleep) -> merged into segments
        var gs = sg[0].first; var gl = gs; var gc = sg[0].second
        for (i in 1 until sg.size) {
            val (t, c) = sg[i]
            if (t - gl != 60.0 || c != gc) { inp.add(SegIn(gs, gl + 60, 1000 + gc, false)); gs = t; gc = c }
            gl = t
        }
        inp.add(SegIn(gs, gl + 60, 1000 + gc, false))
    }
    val sleep = sleepSessions(inp, s.light + 1001, s.deep + 1003, s.rem + 1002, s.awake + 1004,
        s.gapMin.toDouble(), s.napH * 60.0, ZoneId.of(s.tz))

    // ---- sleep membership, sedentary baseline, step classes ----
    for (m in minutes) { m.sidx = inSleep(m.t.toDouble(), sleep.ses); m.stage = stageOf(m.t.toDouble(), sleep.seg) }
    val sed = md(minutes.filter { it.stepsM == 0 && it.sidx < 0 }.map { it.hr }.toDoubleArray())
    classifySteps(minutes, s.cad, s.blen, sed, s.artMargin)
    if (s.realSteps) for (m in minutes) if (m.cls == Cls.ARTEFACT) m.steps = 0

    val hm = hrMaxOf(s, minutes)
    val h0 = if (s.rhrManual > 0) s.rhrManual.toDouble() else qq(DoubleArray(minutes.size) { minutes[it].hr }, .05)

    // ---- per session heart-rate floor ----
    val sesHr = HashMap<Int, Double>()
    minutes.filter { it.sidx >= 0 }.groupBy { it.sidx }.forEach { (i, ms) ->
        sesHr[sleep.ses[i].sid] = qq(ms.map { it.hr }.toDoubleArray(), .05)
    }
    val nights = sleep.ses.filter { it.kind == "Night" }.groupBy { it.wakeDay }
    val stressByDay = parts.stress.groupBy { clock.day(it.ts.toLong()) }

    val daily = minutes.groupBy { it.day }.toSortedMap().map { (day, ms) ->
        val hr = DoubleArray(ms.size) { ms[it].hr }
        val asleepHr = ms.filter { it.sidx >= 0 }.map { it.hr }.toDoubleArray()
        val awakeHr = ms.filter { it.sidx < 0 }.map { it.hr }.toDoubleArray()
        val nt = nights[day].orEmpty()
        val tot = nt.sumOf { it.deep + it.light + it.rem }
        val st = stressByDay[day].orEmpty()
        val spo = DoubleArray(ms.size) { ms[it].spo }
        Daily(
            day = day, n = ms.size, cov = 100.0 * hr.count { !it.isNaN() } / 1440.0,
            core = ms.filter { it.cls == Cls.BOUT }.sumOf { it.stepsM },
            arte = ms.filter { it.cls == Cls.ARTEFACT }.sumOf { it.stepsM },
            stepsMeas = ms.sumOf { it.stepsM }, steps = ms.sumOf { it.steps }, kcal = ms.sumOf { it.kcal },
            hrP5 = qq(hr, .05), hrMed = md(hr), hrMax = mx(hr), rhrW = md(DoubleArray(ms.size) { ms[it].rhr }),
            hrSleep = md(asleepHr), hrAwake = md(awakeHr),
            mvpa = hr.count { !it.isNaN() && it >= .64 * hm },
            cad100 = ms.count { it.steps >= 100 }, cad130 = ms.count { it.steps >= 130 },
            modMin = hr.count { !it.isNaN() && it >= h0 + .4 * (hm - h0) && it < h0 + .6 * (hm - h0) },
            vigMin = hr.count { !it.isNaN() && it >= h0 + .6 * (hm - h0) },
            spoMean = mn(spo), spoMin = mi(spo),
            asleepH = if (nt.isEmpty()) Double.NaN else (nt.sumOf { it.asleep } + if (s.napsCount) sleep.ses.filter { it.kind == "Nap" && it.wakeDay == day }.sumOf { it.asleep } else 0.0) / 60.0,
            deepPct = if (nt.isEmpty() || tot <= 0) Double.NaN else 100.0 * nt.sumOf { it.deep } / tot,
            midH = if (nt.isEmpty()) Double.NaN else nt.map { it.midMin }.average() / 60.0 + 18.0,
            hrNight = if (nt.isEmpty()) Double.NaN else mn(nt.map { sesHr[it.sid] ?: Double.NaN }.toDoubleArray()),
            eff = if (nt.isEmpty()) Double.NaN else nt.map { it.eff }.average(),
            stress = if (st.isEmpty()) Double.NaN else st.map { it.stress }.average(),
            stressHi = if (st.isEmpty()) Double.NaN else 100.0 * st.count { it.level >= 3 } / st.size,
            hrSed = md(ms.filter { it.sidx < 0 && it.stepsM == 0 }.map { it.hr }.toDoubleArray()),
            vo2 = 15.3 * hm / (md(DoubleArray(ms.size) { ms[it].rhr }).let { r -> if (r.isNaN()) qq(hr, .05) else r }),
        )
    }
    return Dataset(parts, s, clock, minutes, sleep, daily, hm, h0, sed, fits)
}
