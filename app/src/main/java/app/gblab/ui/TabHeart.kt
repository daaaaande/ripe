package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gblab.core.Daily
import app.gblab.core.boxStat
import app.gblab.core.md
import app.gblab.core.mi
import app.gblab.core.mx
import app.gblab.core.rhrSeries
import app.gblab.core.rollFun
import app.gblab.core.trendStats
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Ribbon
import app.gblab.ui.charts.Spans
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.timeAxis
import java.util.Locale

private val RHR_SRC = listOf(
    "Sleeping nadir" to "hr_night", "Watch resting HR" to "rhr_w", "Daily 5th percentile" to "hr_p5", "Median sleeping HR" to "hr_sleep",
)

private fun rhrSel(id: String): (Daily) -> Double = when (id) {
    "rhr_w" -> Daily::rhrW
    "hr_p5" -> Daily::hrP5
    "hr_sleep" -> Daily::hrSleep
    else -> Daily::hrNight
}

@Composable
fun HeartTab(ctx: Ctx, sec: String) {
    val ds = ctx.ds; val pal = LocalPal.current
    var res by rememberSaveable { mutableStateOf("Auto") }
    var rsrc by rememberSaveable { mutableStateOf("hr_night") }
    var rl by remember { mutableStateOf(setOf("Awake", "Asleep", "Asleep lowest", "Trend lines")) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- timeline
        if (sec == "rate") PlotCard {
            Chips(listOf("Auto", "1 min", "5 min", "15 min", "60 min"), res) { res = it }
            val m = remember(ds, ctx.firstDay) { ctx.minutes.filter { !it.hr.isNaN() } }
            if (m.isEmpty()) Empty("No heart rate in range.") else {
                val span = (m.last().t - m.first().t) / 86400.0
                var r = when (res) { "1 min" -> 1; "5 min" -> 5; "15 min" -> 15; "60 min" -> 60; else -> if (span <= 2) 1 else if (span <= 14) 5 else 15 }
                while (span * 1440.0 / r > 5000) r *= 2
                val step = r * 60L
                val buckets = remember(m, r) { m.groupBy { it.t / step }.toSortedMap().map { (k, g) -> val h = DoubleArray(g.size) { g[it].hr }; Triple(k * step, Triple(mi(h), mx(h), md(h)), 0) } }
                val x = DoubleArray(buckets.size) { buckets[it].first.toDouble() }
                val t0 = x.first(); val t1 = x.last()
                val sess = ds.sleep.ses.filter { it.end >= t0 && it.start <= t1 }
                val layers = buildList<Layer> {
                    if (sess.isNotEmpty()) add(Spans(DoubleArray(sess.size) { sess[it].start }, DoubleArray(sess.size) { sess[it].end }, pal.pal[0].copy(alpha = .16f), "Sleep"))
                    if (r > 1) add(Ribbon(x, DoubleArray(x.size) { buckets[it].second.first }, DoubleArray(x.size) { buckets[it].second.second }, pal.pal[0].copy(alpha = .18f), "min-max"))
                    add(Lines(x, DoubleArray(x.size) { buckets[it].second.third }, pal.pal[0], 1.4f, false, "HR"))
                    add(HRule(ds.hrMax, pal.pal[3]))
                }
                XYChart("Heart rate timeline ($r min resolution)", layers, x = timeAxis(t0, t1, ds.clock, ctx.zone), height = 280.dp, yDecimals = 0,
                    note = "Shaded = detected sleep, dashed = HRmax estimate. Coarser resolution shows the median with a min-max ribbon.")
            }
        }

        Grid(ctx.wide) {
            // ---- resting heart rate: awake vs asleep, with trend lines
            if (sec == "rate") item {
                PlotCard {
                    val dd = ctx.daily
                    MultiChips(listOf("Awake", "Asleep", "Asleep lowest", "Trend lines"), rl) { c -> rl = if (c in rl) rl - c else rl + c }
                    fun series(name: String, sel: (Daily) -> Double, col: Color): List<Layer> {
                        val y = dd.ys(sel); val out = ArrayList<Layer>()
                        out.add(Lines(dd.xs(), y, col, 2.4f, false, name))
                        if ("Trend lines" in rl) {
                            val t = trendStats(dd.xs(), y)
                            if (!t.slope.isNaN()) out.add(Lines(doubleArrayOf(dd.first().day.toDouble(), dd.last().day.toDouble()),
                                doubleArrayOf(t.icpt + t.slope * dd.first().day, t.icpt + t.slope * dd.last().day), col, 1.8f, true, String.format(Locale.US, "%s trend %+.1f bpm/month", name, t.slope * 30)))
                        }
                        return out
                    }
                    val layers = buildList<Layer> {
                        if ("Awake" in rl) addAll(series("Awake, sitting still", { it.hrSed }, pal.pal[1]))
                        if ("Asleep" in rl) addAll(series("Asleep (median)", { it.hrSleep }, pal.pal[0]))
                        if ("Asleep lowest" in rl) addAll(series("Asleep, lowest", { it.hrNight }, pal.pal[4]))
                    }
                    XYChart("Resting heart rate: awake vs asleep (bpm)", layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 260.dp, yDecimals = 0,
                        note = "Awake = median heart rate in minutes outside sleep with no steps. Asleep = median and 5th percentile inside detected sleep. Dashed = Theil-Sen trend over the selected range.")
                }
            }
            if (sec == "rate") item {
                PlotCard {
                    val dd = ctx.daily
                    val gap = dd.ys { it.hrSed - it.hrSleep }
                    if (gap.all { it.isNaN() }) Empty("Needs both awake and sleep heart rate.") else
                        XYChart("Awake minus asleep (bpm)", listOf(
                            Bars(dd.xs(), gap, pal.pal[2], null, 0.7, "difference"),
                            Lines(dd.xs(), rollFun(gap, 7, 3), pal.pal[1], 2.4f, false, "7-day mean"),
                        ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0,
                            note = "Resting heart rate normally falls 10 to 20 bpm during sleep. A shrinking gap can accompany stress, illness, a late meal or alcohol.")
                }
            }
            // ---- daily rhythm
            if (sec == "rate") item {
                PlotCard {
                    val g = remember(ds, ctx.firstDay) { ctx.minutes.filter { !it.hr.isNaN() }.groupBy { it.hour } }
                    val hs = (0..23).toList()
                    XYChart("Daily rhythm: heart rate by hour of day", listOf(
                        Boxes(DoubleArray(24) { it.toDouble() }, hs.map { h -> g[h]?.let { ms -> boxStat(DoubleArray(ms.size) { ms[it].hr }) } }, pal.pal[0], 0.7),
                    ), x = Axis(ticks = listOf(0.0, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0), fmt = { "%02d".format(it.toInt()) }), height = 260.dp, yDecimals = 0)
                }
            }
            // ---- stress by hour
            if (sec == "recovery") item {
                PlotCard {
                    val st = remember(ds, ctx.firstDay) { ds.parts.stress.filter { ds.clock.day(it.ts.toLong()) >= ctx.firstDay } }
                    if (st.isEmpty()) Empty("No stress samples in range.") else {
                        val g = st.groupBy { ds.clock.hour(it.ts.toLong()) }
                        XYChart("Stress by hour of day", listOf(
                            Boxes(DoubleArray(24) { it.toDouble() }, (0..23).map { h -> g[h]?.let { l -> boxStat(DoubleArray(l.size) { l[it].stress }) } }, pal.pal[1], 0.7),
                        ), x = Axis(ticks = listOf(0.0, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0), fmt = { "%02d".format(it.toInt()) }), height = 260.dp, yDecimals = 0)
                    }
                }
            }
            // ---- stress per day
            if (sec == "recovery") item {
                PlotCard {
                    val dd = ctx.daily
                    if (dd.all { it.stress.isNaN() }) Empty("No stress samples in range.") else
                        XYChart("Stress, day by day", listOf(
                            Bars(dd.xs(), dd.ys { it.stress }, pal.pal[1], null, 0.7, "mean score"),
                            Lines(dd.xs(), dd.ys { it.stressHi }, pal.pal[3], 2f, false, "% of day in high stress", 1),
                        ), x = Axis(fmt = { dayLabel(it.toInt()) }), y2 = Axis(), height = 250.dp, yDecimals = 0)
                }
            }
            // ---- daily HR lines
            if (sec == "rate") item {
                PlotCard {
                    val dd = ctx.daily
                    XYChart("Heart rate, day by day (bpm)", listOf(
                        Lines(dd.xs(), dd.ys { it.hrMax }, pal.pal[3], 2f, false, "max"),
                        Lines(dd.xs(), dd.ys { it.hrMed }, pal.pal[0], 2f, false, "median"),
                        Lines(dd.xs(), dd.ys { it.hrP5 }, pal.pal[2], 2f, false, "5th pct (rest proxy)"),
                        Lines(dd.xs(), dd.ys { it.hrSleep }, pal.pal[4], 2f, true, "median asleep"),
                        Dots(dd.xs(), dd.ys { it.rhrW }, pal.pal[1], 3f, "watch RHR"),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0)
                }
            }
        }

        // ---- resting heart rate
        if (sec == "rate") PlotCard {
            Text("Resting heart rate over time", style = MaterialTheme.typography.titleSmall)
            Chips(RHR_SRC.map { it.first }, RHR_SRC.first { it.second == rsrc }.first) { l -> rsrc = RHR_SRC.first { it.first == l }.second }
            val all = ds.daily.filter { !it.partial }
            val pts = remember(ds, rsrc) { rhrSeries(IntArray(all.size) { all[it].day }, DoubleArray(all.size) { rhrSel(rsrc)(all[it]) }) }.filter { it.day >= ctx.firstDay }
            if (pts.count { !it.y.isNaN() } < 3) Empty("Not enough days with this measurement.") else {
                val x = DoubleArray(pts.size) { pts[it].day.toDouble() }
                val ts = trendStats(x, DoubleArray(pts.size) { pts[it].y })
                val fl = pts.filter { it.flag }
                val layers = buildList<Layer> {
                    if (pts.any { !it.base.isNaN() }) add(Ribbon(x, DoubleArray(pts.size) { pts[it].base - 2 * pts[it].sd }, DoubleArray(pts.size) { pts[it].base + 2 * pts[it].sd }, pal.pal[0].copy(alpha = .18f), "personal range"))
                    add(Dots(x, DoubleArray(pts.size) { pts[it].y }, pal.pal[0].copy(alpha = .7f), 3.5f, "daily"))
                    add(Lines(x, DoubleArray(pts.size) { pts[it].roll }, pal.pal[1], 2.5f, false, "7-day mean"))
                    if (fl.isNotEmpty()) add(Dots(DoubleArray(fl.size) { fl[it].day.toDouble() }, DoubleArray(fl.size) { fl[it].y }, pal.pal[3], 5.5f, "above range"))
                    if (!ts.slope.isNaN()) add(Lines(doubleArrayOf(x.first(), x.last()), doubleArrayOf(ts.icpt + ts.slope * x.first(), ts.icpt + ts.slope * x.last()), pal.pal[2], 2f, true,
                        String.format(Locale.US, "trend %+.2f bpm / month", ts.slope * 30)))
                }
                XYChart("", layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 260.dp, yDecimals = 0,
                    note = "Band = your own normal range (previous 28 days). Red dots = above it; 2+ days in a row can mean illness, heavy training or short sleep.")
                val last = pts.lastOrNull { !it.y.isNaN() }
                if (last != null) Text("Latest: ${String.format(Locale.US, "%.0f", last.y)} bpm" +
                    (if (!last.base.isNaN()) " (usual ${String.format(Locale.US, "%.0f", last.base)} +/- ${String.format(Locale.US, "%.0f", 2 * last.sd)})" else ""), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (sec == "recovery") HeartRecovery(ctx)
        if (sec == "extras") HeartExtras(ctx)
    }
}
