package app.gblab.core

import kotlin.math.abs
import kotlin.math.cos

/** One workout: from the watch database, from a .fit file, or both (matched by start time, 3 min tolerance). */
class Workout(
    val key: String, val start: Double, val name: String, val sport: String, val dur: Double,   // minutes
    val kcal: Double, val dist: Double,                                                          // km
    val ae: Double, val ane: Double, val rec: Double, val dbId: Double, val fitIdx: Int, val vo2w: Double, val day: Int,
    val m: HrMetrics?, val hrSrc: String?,
    val hrMax: Double,
) {
    val avgHr get() = m?.avg ?: Double.NaN
    val maxHr get() = m?.max ?: Double.NaN
    val p99Hr get() = m?.p99 ?: Double.NaN
    val trimp get() = m?.trimp ?: Double.NaN
    val edwards get() = m?.edwards ?: Double.NaN
    val s3: DoubleArray get() = m?.s3 ?: doubleArrayOf(Double.NaN, Double.NaN, Double.NaN)
    val pctAvg get() = 100.0 * avgHr / hrMax
    val trimpMin get() = trimp / dur
    val hiPct get() = if (m == null) Double.NaN else 100.0 * s3[2] / maxOf(s3.sum(), 1e-9)
    private val okDist get() = !dist.isNaN() && dist > 0.2 && dur > 0
    val speed get() = if (okDist) dist / (dur / 60.0) else Double.NaN          // km/h
    val pace get() = if (okDist) dur / dist else Double.NaN                    // min/km
    val mpb get() = if (okDist && !avgHr.isNaN()) dist * 1000.0 / (avgHr * dur) else Double.NaN   // metres per heartbeat
}

/** Time series of one workout (R: wk_series). Arrays are equally long; missing values are NaN. */
class WkSeries(
    val t: DoubleArray, val hr: DoubleArray, val speed: DoubleArray, val alt: DoubleArray, val cad: DoubleArray,
    val lat: DoubleArray, val lon: DoubleArray, val gct: DoubleArray, val vo: DoubleArray, val gtb: DoubleArray, val src: String,
) {
    val hasGps: Boolean get() = lat.count { !it.isNaN() } > 5
}

private fun nanArr(n: Int) = DoubleArray(n) { Double.NaN }

fun wkSeries(ds: Dataset, w: Workout): WkSeries? {
    if (w.fitIdx >= 0) {
        val f = ds.fits[w.fitIdx].rec
        val n = f.size
        return WkSeries(DoubleArray(n) { f[it].t }, DoubleArray(n) { f[it].hr }, DoubleArray(n) { f[it].speed }, DoubleArray(n) { f[it].alt },
            DoubleArray(n) { f[it].cad }, DoubleArray(n) { f[it].lat }, DoubleArray(n) { f[it].lon }, nanArr(n), nanArr(n), nanArr(n), "FIT file")
    }
    if (!w.dbId.isNaN()) {
        val x = ds.parts.wd.filter { it.dbl("WORKOUT_ID") == w.dbId }.sortedBy { it.dbl("TIMESTAMP") }
        if (x.isNotEmpty()) {
            val n = x.size
            fun pos(r: Row, k: String): Double { val v = r.dbl(k); return if (!v.isNaN() && v > 0) v else Double.NaN }
            val cad = DoubleArray(n) { i -> val r = x[i]; listOf(pos(r, "CADENCE"), pos(r, "RIDE_CADENCE"), pos(r, "STEP_RATE")).firstOrNull { !it.isNaN() } ?: Double.NaN }
            return WkSeries(
                DoubleArray(n) { x[it].dbl("TIMESTAMP") }, DoubleArray(n) { fixHr(x[it].dbl("HEART_RATE").let { v -> if (v.isNaN()) NA_I else v.toInt() }) },
                DoubleArray(n) { val v = x[it].dbl("SPEED"); if (!v.isNaN() && v >= 0) v / 10.0 else Double.NaN },
                DoubleArray(n) { val v = x[it].dbl("ALTITUDE"); if (v.isNaN() || v < 0) Double.NaN else v / 10.0 },
                cad, nanArr(n), nanArr(n), DoubleArray(n) { pos(x[it], "GROUND_CONTACT_TIME") }, DoubleArray(n) { pos(x[it], "VO") }, DoubleArray(n) { pos(x[it], "GTB") }, "watch DB",
            )
        }
    }
    val lo = findInterval(ds.minuteTimes, w.start - 1)                 // first minute at/after the start
    var hi = lo
    while (hi < ds.minutes.size && ds.minutes[hi].t < w.start + w.dur * 60) hi++
    val m = ds.minutes.subList(lo, hi)
    if (m.size >= 3) {
        val n = m.size
        return WkSeries(DoubleArray(n) { m[it].t.toDouble() }, DoubleArray(n) { m[it].hr }, nanArr(n), nanArr(n), nanArr(n), nanArr(n), nanArr(n), nanArr(n), nanArr(n), nanArr(n), "minute HR")
    }
    return null
}

/** R: W() + Wm(). Workouts from the database and the .fit files, with heart-rate metrics. */
fun buildWorkouts(ds: Dataset): List<Workout> {
    val p = ds.parts; val F = ds.fits
    class Raw(val key: String, val start: Double, val name: String, val sport: String, var dur: Double, val kcal: Double, val dist: Double,
              val ae: Double, val ane: Double, val rec: Double, val db: Double, var fit: Int, val vo2w: Double)
    val out = ArrayList<Raw>()
    val baseBy = HashMap<Double, Row>()
    for (b in p.base) { val s = b.dbl("s"); if (!s.isNaN()) baseBy.putIfAbsent(s, b) }
    for (r in p.wk) {
        val s = r.dbl("START_TIMESTAMP"); val id = r.dbl("WORKOUT_ID")
        val b = baseBy[s]
        val kind = b?.dbl("kind")?.let { if (it.isNaN()) null else it.toInt() }
        val met = r.dbl("MAX_MET")
        out.add(Raw("db" + id.toLong(), s, (b?.get("name") as? String) ?: ("Workout " + (id.toLong() % 10_000_000)), if (b == null) "Workout" else sportLabel(kind),
            r.dbl("TOTAL_TIME") / 60.0, r.dbl("CALORIES"), r.dbl("DISTANCE") / 1000.0, r.dbl("WORKOUT_AEROBIC_EFFECT") / 10.0,
            r.dbl("WORKOUT_ANAEROBIC_EFFECT") / 10.0, r.dbl("RECOVERY_TIME") / 60.0, id, -1,
            if (!met.isNaN() && met > 0) met / 65536.0 * 3.5 else Double.NaN))
    }
    for ((j, f) in F.withIndex()) {
        val cand = out.filter { abs(it.start - f.start) <= 180 && it.fit < 0 }.minByOrNull { abs(it.start - f.start) }
        if (cand != null) cand.fit = j
        else out.add(Raw("fit$j", f.start, f.name ?: "FIT workout", f.sport, f.dur / 60.0, f.kcal, f.dist / 1000.0, f.te, Double.NaN, Double.NaN, Double.NaN, j, Double.NaN))
    }
    // a duration far beyond the recorded span (or missing) is replaced so it cannot colour the rest of the day
    for (r in out) {
        val span = if (r.fit >= 0) F[r.fit].rec.let { (it.maxOf { x -> x.t } - it.minOf { x -> x.t }) / 60.0 } else Double.NaN
        val bad = r.dur.isNaN() || r.dur <= 0 || r.dur > (if (span.isNaN()) 720.0 else span * 1.5 + 2)
        if (bad) r.dur = if (span.isNaN()) 30.0 else span
    }
    val tmp = ArrayList<Workout>()
    for (r in out.sortedByDescending { it.start }) {
        val shell = Workout(r.key, r.start, r.name, r.sport, r.dur, r.kcal, r.dist, r.ae, r.ane, r.rec, r.db, r.fit, r.vo2w, ds.clock.day(r.start.toLong()), null, null, ds.hrMax)
        val s = wkSeries(ds, shell)
        val k = s?.let { hrMetrics(it.t, it.hr, ds.hrMax, ds.hrRest, ds.settings.male) }
        tmp.add(Workout(r.key, r.start, r.name, r.sport, r.dur, r.kcal, r.dist, r.ae, r.ane, r.rec, r.db, r.fit, r.vo2w, shell.day, k, s?.src, ds.hrMax))
    }
    return tmp
}

/** Cumulative distance in metres for a series (GPS speed integrated if there is no distance). */
fun cumDistance(s: WkSeries): DoubleArray {
    val d = DoubleArray(s.t.size)
    var v = 0.0                                                    // last known speed (m/s); records often carry only some fields
    for (i in 1 until s.t.size) {
        val dt = s.t[i] - s.t[i - 1]
        if (!s.speed[i].isNaN()) v = s.speed[i]
        d[i] = d[i - 1] + (if (dt in 0.0..30.0) v * dt else 0.0)
    }
    return d
}

/** Time per full kilometre (min/km), from cumulative distance. */
fun kmSplits(t: DoubleArray, dist: DoubleArray): List<Double> {
    val out = ArrayList<Double>()
    var next = 1000.0; var tPrev = t.firstOrNull() ?: return out
    for (i in 1 until t.size) {
        while (dist[i] >= next && dist[i] > dist[i - 1]) {
            val f = (next - dist[i - 1]) / (dist[i] - dist[i - 1])
            val tc = t[i - 1] + f * (t[i] - t[i - 1])
            out.add((tc - tPrev) / 60.0); tPrev = tc; next += 1000.0
        }
    }
    return out
}

/** Projects lat/lon to local metres (equirectangular), good enough for a single route. */
/** Replaces missing values by the nearest earlier (or, at the start, later) valid value, so curves and colours have no holes. */
fun fillGaps(v: DoubleArray): DoubleArray {
    val out = v.copyOf(); var last = Double.NaN
    for (i in out.indices) { if (out[i].isNaN()) out[i] = last else last = out[i] }
    var next = Double.NaN
    for (i in out.indices.reversed()) { if (out[i].isNaN()) out[i] = next else next = out[i] }
    return out
}

fun projectRoute(lat: DoubleArray, lon: DoubleArray): Pair<DoubleArray, DoubleArray> {
    val la = lat.filter { !it.isNaN() }; if (la.isEmpty()) return DoubleArray(0) to DoubleArray(0)
    val lat0 = la.average(); val k = cos(Math.toRadians(lat0))
    return DoubleArray(lat.size) { lon[it] * k * 111_320.0 } to DoubleArray(lat.size) { lat[it] * 110_540.0 }
}
