package app.gblab.core

import java.time.ZoneId

/** One input segment: start/end in epoch seconds, a raw code, and whether it is "begin/end only" sleep. */
data class SegIn(val start: Double, val end: Double, val code: Int, val unst: Boolean)

data class Seg(val start: Double, val end: Double, val stage: String, val dur: Double)

data class SleepSession(
    val sid: Int, val start: Double, val end: Double,
    val asleep: Double, val deep: Double, val light: Double, val rem: Double, val unst: Double,
    val window: Double, val eff: Double, val kind: String, val wakeDay: Int, val midMin: Double,
)

class SleepResult(val seg: List<Seg>, val ses: List<SleepSession>)

/** R: sleep_sessions. Groups sleep segments into sessions and classifies them as night or nap. */
fun sleepSessions(
    input: List<SegIn>, light: Set<Int>, deep: Set<Int>, rem: Set<Int>, awake: Set<Int>,
    gapMin: Double, nightMinMinutes: Double, zone: ZoneId,
): SleepResult {
    val known = light + deep + rem + awake
    var df = input.filter { it.unst || it.code in known }
    if (df.isEmpty()) return SleepResult(emptyList(), emptyList())

    // begin/end-only sleep is dropped where staged segments already cover it
    val staged = df.filter { !it.unst && (it.code in light || it.code in deep || it.code in rem) }
    if (df.any { it.unst } && staged.isNotEmpty()) {
        df = df.filter { u -> !(u.unst && staged.any { s -> s.start < u.end && s.end > u.start }) }
    }
    df = df.sortedBy { it.start }
    if (df.isEmpty()) return SleepResult(emptyList(), emptyList())

    val segs = df.map {
        val stage = when {
            it.unst -> "Unstaged"
            it.code in deep -> "Deep"
            it.code in rem -> "REM"
            it.code in light -> "Light"
            else -> "Awake"
        }
        Seg(it.start, it.end, stage, (it.end - it.start) / 60.0)
    }
    val sid = IntArray(segs.size)
    var cur = 0
    for (i in segs.indices) {
        val gap = if (i == 0) Double.POSITIVE_INFINITY else (segs[i].start - segs[i - 1].end) / 60.0
        if (gap > gapMin) cur++
        sid[i] = cur
    }
    val clock = Clock(zone)
    val out = ArrayList<SleepSession>()
    for ((id, idx) in segs.indices.groupBy { sid[it] }) {
        val g = idx.map { segs[it] }
        val asleep = g.filter { it.stage != "Awake" }.sumOf { it.dur }
        if (asleep < 20.0) continue
        val start = g.minOf { it.start }; val end = g.maxOf { it.end }
        val window = (end - start) / 60.0
        val midT = ((start + end) / 2.0).toLong()
        val midMin = Math.floorMod(clock.minuteOfDay(midT) - 18 * 60, 1440).toDouble()
        out.add(SleepSession(
            sid = id, start = start, end = end, asleep = asleep,
            deep = g.filter { it.stage == "Deep" }.sumOf { it.dur },
            light = g.filter { it.stage == "Light" }.sumOf { it.dur },
            rem = g.filter { it.stage == "REM" }.sumOf { it.dur },
            unst = g.filter { it.stage == "Unstaged" }.sumOf { it.dur },
            window = window, eff = 100.0 * asleep / window,
            kind = if (asleep >= nightMinMinutes) "Night" else "Nap",
            wakeDay = clock.day(end.toLong()), midMin = midMin,
        ))
    }
    out.sortBy { it.start }
    return SleepResult(segs, out)
}

/** R: in_sleep. Index into [ses] (sorted by start) of the session containing t, or -1. */
fun inSleep(t: Double, ses: List<SleepSession>): Int {
    if (ses.isEmpty()) return -1
    var lo = 0; var hi = ses.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (ses[mid].start <= t) lo = mid + 1 else hi = mid }
    val j = maxOf(lo - 1, 0)
    return if (lo > 0 && t <= ses[j].end) j else -1
}

/** R: stage_of. Sleep stage at time t, or null. */
fun stageOf(t: Double, seg: List<Seg>): String? {
    if (seg.isEmpty()) return null
    var lo = 0; var hi = seg.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (seg[mid].start <= t) lo = mid + 1 else hi = mid }
    val j = maxOf(lo - 1, 0)
    return if (lo > 0 && t < seg[j].end) seg[j].stage else null
}
