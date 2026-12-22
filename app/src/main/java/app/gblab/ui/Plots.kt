package app.gblab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gblab.core.BoxStat
import app.gblab.core.Minute
import app.gblab.core.SesStat
import app.gblab.core.boxStat
import app.gblab.core.dbl
import app.gblab.core.tsec2
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.STAGE_COL
import app.gblab.ui.charts.Segs
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.timeAxis

private val LEVEL = mapOf("Awake" to 4.0, "REM" to 3.0, "Light" to 2.0, "Deep" to 1.0, "Unstaged" to 0.0)

/** Names of the optional curves that can be laid over a night (one at a time, so the right axis shows real numbers). */
val NIGHT_OVERLAYS = listOf("HR", "SpO2", "Skin temp", "Stress")

/** R: p_hypno. Stage staircase of one sleep session (stages connected) with one optional curve (pulse, blood oxygen, skin temperature or stress) in real units. */
@Composable
fun Hypnogram(ctx: Ctx, st: SesStat, overlay: String = "HR", title: String = "Night") {
    val pal = LocalPal.current
    val s = st.s
    val ds = ctx.ds
    val series = remember(ds, s.sid) {
        val m = ds.minutes.filter { it.t >= s.start && it.t <= s.end }
        val temp = ds.parts.temp.map { tsec2(it.dbl("ts")) to it.dbl("t") }.filter { it.first >= s.start && it.first <= s.end && it.second in 25.0..40.0 }
        val stress = ds.parts.stress.filter { it.ts >= s.start && it.ts <= s.end }
        mapOf(
            "HR" to (m.filter { !it.hr.isNaN() }.let { l -> DoubleArray(l.size) { l[it].t.toDouble() } to DoubleArray(l.size) { l[it].hr } }),
            "SpO2" to (m.filter { !it.spo.isNaN() }.let { l -> DoubleArray(l.size) { l[it].t.toDouble() } to DoubleArray(l.size) { l[it].spo } }),
            "Skin temp" to (DoubleArray(temp.size) { temp[it].first } to DoubleArray(temp.size) { temp[it].second }),
            "Stress" to (DoubleArray(stress.size) { stress[it].ts } to DoubleArray(stress.size) { stress[it].stress }),
        )
    }
    val chosen = if (overlay in series && series[overlay]!!.first.size >= 3) overlay else null
    val unit = mapOf("HR" to "bpm", "SpO2" to "%", "Skin temp" to "\u00B0C", "Stress" to "")
    val layers = remember(ds, s.sid, chosen) {
        val out = ArrayList<Layer>()
        val seg = ds.sleep.seg.filter { it.start >= s.start - 1 && it.end <= s.end + 1 }.sortedBy { it.start }
        // thin vertical connectors between consecutive stages make it a staircase
        val cx = ArrayList<Double>(); val cy = ArrayList<Double>()
        for (i in 0 until seg.size - 1) {
            val a0 = LEVEL[seg[i].stage] ?: continue; val a1 = LEVEL[seg[i + 1].stage] ?: continue
            if (seg[i + 1].start - seg[i].end > 300 || a0 == a1) continue
            cx.add(seg[i].end); cy.add(a0); cx.add(seg[i].end); cy.add(a1); cx.add(Double.NaN); cy.add(Double.NaN)
        }
        if (cx.isNotEmpty()) out.add(Lines(cx.toDoubleArray(), cy.toDoubleArray(), pal.fg.copy(alpha = .55f), 1.6f))
        for ((name, lv) in LEVEL) {
            val z = seg.filter { it.stage == name }
            if (z.isEmpty()) continue
            out.add(Segs(DoubleArray(z.size) { z[it].start }, DoubleArray(z.size) { z[it].end }, DoubleArray(z.size) { lv }, STAGE_COL[name]!!, 16f, name))
        }
        if (chosen != null) {
            val (tt, vv) = series[chosen]!!
            val col = when (chosen) { "HR" -> pal.fg.copy(alpha = .85f); "SpO2" -> pal.pal[0]; "Skin temp" -> pal.pal[1]; else -> pal.pal[3] }
            out.add(Lines(tt, vv, col, 1.3f, false, chosen + (if (unit[chosen]!!.isEmpty()) "" else " (" + unit[chosen] + ")"), 1))
        }
        out
    }
    val names = listOf("Unstaged", "Deep", "Light", "REM", "Awake")
    XYChart(
        title, layers, Modifier,
        x = timeAxis(s.start, s.end, ds.clock, ctx.zone),
        y = Axis(min = -0.6, max = 4.6, ticks = listOf(0.0, 1.0, 2.0, 3.0, 4.0), fmt = { names.getOrElse(it.toInt()) { "" } }),
        y2 = if (chosen == null) null else Axis(), height = 260.dp, yDecimals = 1,
    )
}

/** Minute rows grouped for day-by-day box plots: single days up to ~5 weeks, otherwise weeks (R: grp_days). */
fun groupKey(day: Int, spanDays: Int): Int = if (spanDays <= 35) day else app.gblab.core.weekStart(day)

fun boxesBy(minutes: List<Minute>, spanDays: Int, sel: (Minute) -> Double): Pair<List<Int>, List<BoxStat?>> {
    val g = minutes.filter { !sel(it).isNaN() }.groupBy { groupKey(it.day, spanDays) }.toSortedMap()
    return g.keys.toList() to g.values.map { ms -> boxStat(DoubleArray(ms.size) { sel(ms[it]) }) }
}
