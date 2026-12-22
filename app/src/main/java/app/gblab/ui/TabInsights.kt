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
import app.gblab.core.INS_CUM
import app.gblab.core.INS_GRP
import app.gblab.core.INS_OUT
import app.gblab.core.bandText
import app.gblab.core.avgCumulative
import app.gblab.core.cumulative
import app.gblab.core.dayX
import app.gblab.core.insBaseline
import app.gblab.core.insClock
import app.gblab.core.insFit
import app.gblab.core.insMetric
import app.gblab.core.insWin
import app.gblab.core.loadSeries
import app.gblab.core.mn
import app.gblab.core.nightTable
import app.gblab.core.rollFun
import app.gblab.core.sdev
import app.gblab.core.spearman
import app.gblab.core.weekStart
import app.gblab.core.wilcoxonP
import app.gblab.core.md
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.HBars
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Ribbon
import app.gblab.ui.charts.Spans
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.core.boxStat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val GOOD = Color(0xFF34D399); private val BAD = Color(0xFFEF4444); private val STEADY = Color(0x8C969696)

private fun pct(a: Double, b: Double): String = if (a.isNaN() || b.isNaN() || b == 0.0) "n/a" else String.format(Locale.US, "%+.0f%%", 100 * (a - b) / b)

/** Insight plots of the R "Insights" tab: change, fitness, usual range, month so far, explore a pattern, activity mix. */
@Composable
fun InsightsTab(ctx: Ctx, part: String) {
    val ds = ctx.ds; val pal = LocalPal.current
    var win by rememberSaveable { mutableStateOf("7 days") }
    var cond by rememberSaveable { mutableStateOf("nap") }
    var outId by rememberSaveable { mutableStateOf("onset_min") }
    val n = win.substringBefore(' ').toInt()
    val xAll = remember(ds) { dayX(ds) }
    val load = remember(ds) { loadSeries(ds) }
    val xr = remember(ds, ctx.firstDay) { xAll.filter { it.day >= ctx.firstDay } }
    val last = remember(ds) { insWin(xAll, 7)?.last ?: ds.daily.last().day }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (part == "insights") {
        Chips(listOf("7 days", "14 days", "30 days"), win) { win = it }
        Note("Compares the last $n days with the $n before. Fitness and the usual-range bands always use all your data.")

        Grid(ctx.wide) {
            // ---- change vs previous period
            item {
                PlotCard {
                    val w = insWin(xAll, n)
                    val rows = w?.rows?.filter { !it.es.isNaN() }?.sortedBy { it.es }.orEmpty()
                    if (rows.isEmpty()) Empty("Not enough data in both periods.") else
                        HBars("Change vs the previous period", rows.map { it.m.label }, rows.map { it.es },
                            rows.map { when (it.sig) { "better" -> GOOD; "worse" -> BAD; else -> STEADY } },
                            rows.map { "${it.m.label}: now ${fmtNum(it.cur, it.m.dig)}, before ${fmtNum(it.prv, it.m.dig)} (${pct(it.cur, it.prv)})" },
                            refs = listOf(-0.2, 0.2), xTitle = "change in SD of your daily values",
                            note = "Bars are changes in SD of your own daily values; colour says whether that is better or worse for you. Bars between the dotted lines count as steady.")
                }
            }
            // ---- fitness
            item {
                PlotCard {
                    val fv = insFit(xAll, load)
                    Text("Fitness", style = MaterialTheme.typography.titleSmall)
                    if (!fv.ok) Text(fv.msg, style = MaterialTheme.typography.bodySmall) else {
                        Text("Verdict: ${fv.verdict} (${fv.conf})", style = MaterialTheme.typography.bodyMedium,
                            color = when (fv.verdict) { "improving" -> GOOD; "declining" -> BAD; else -> pal.fg })
                        fv.lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                    val days = xAll.map { it.day }
                    val ctlBy = load.associate { it.day to it.ctl }
                    val ind = listOf(
                        "Sleeping HR (inverted)" to DoubleArray(xAll.size) { -xAll[it].d.hrNight }, "VO2 proxy" to DoubleArray(xAll.size) { xAll[it].d.vo2 },
                        "Night HR dip" to DoubleArray(xAll.size) { xAll[it].d.dip }, "Training fitness load" to DoubleArray(xAll.size) { ctlBy[days[it]] ?: Double.NaN },
                    )
                    val layers = ArrayList<Layer>()
                    var i = 0
                    for ((nm, v) in ind) {
                        if (v.count { !it.isNaN() } < 7) continue
                        val s = sdev(v); if (s.isNaN() || s == 0.0) continue
                        val m = mn(v)
                        layers.add(Lines(DoubleArray(days.size) { days[it].toDouble() }, rollFun(DoubleArray(v.size) { (v[it] - m) / s }, 14, 5), pal.pal[i % 6], 2.4f, false, nm)); i++
                    }
                    if (layers.isEmpty()) Empty("Not enough data for fitness indicators yet.") else
                        XYChart("", layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, note = "Each line is a 14-day mean of one indicator, shown as z-score so that higher always means fitter.")
                }
            }
        }

        // ---- recovery vs usual range
        Heading("Recovery vs your usual range")
        Note("Grey band = your usual range (median and about 80 % of normal days, from the 30 days before each day). Green dots are better than usual, red worse; the shaded block is the compared period.")
        Grid(ctx.wide) {
            for (id in listOf("hr_night", "asleep_h", "stress", "dip")) item {
                PlotCard {
                    val m = insMetric(id)
                    val b = remember(ds, id) { insBaseline(IntArray(xAll.size) { xAll[it].day }, DoubleArray(xAll.size) { m.sel(xAll[it]) }) }
                    val s0 = last - 41; val v = b.filter { it.day in s0..last && !it.x.isNaN() }
                    if (v.size < 3) Empty("${m.label}: not enough data.") else {
                        val c0 = last - n + 1
                        val band = b.filter { it.day in s0..last && !it.lo.isNaN() }
                        val x = DoubleArray(v.size) { v[it].day.toDouble() }
                        val st = v.map { p -> if (!p.lo.isNaN() && p.x < p.lo) "low" else if (!p.hi.isNaN() && p.x > p.hi) "high" else "in" }
                        val goodS = if (m.better == "up") "high" else "low"; val badS = if (m.better == "up") "low" else "high"
                        fun pick(s: String) = v.indices.filter { st[it] == s }
                        val layers = buildList<Layer> {
                            add(Spans(doubleArrayOf(c0 - 0.5), doubleArrayOf(last + 0.5), pal.fg.copy(alpha = .06f)))
                            if (band.size >= 2) {
                                add(Ribbon(DoubleArray(band.size) { band[it].day.toDouble() }, DoubleArray(band.size) { band[it].lo }, DoubleArray(band.size) { band[it].hi }, Color(0x389CA3AF), "usual range"))
                                add(Lines(DoubleArray(band.size) { band[it].day.toDouble() }, DoubleArray(band.size) { band[it].med }, Color(0xFF9CA3AF), 1.2f, true))
                            }
                            add(Lines(x, DoubleArray(v.size) { v[it].x }, pal.fg.copy(alpha = .4f), 1.3f))
                            fun dots(ix: List<Int>, c: Color, name: String?) { if (ix.isNotEmpty()) add(Dots(DoubleArray(ix.size) { x[ix[it]] }, DoubleArray(ix.size) { v[ix[it]].x }, c, 4f, name)) }
                            if (m.better == "neutral") { dots(pick("in"), Color(0xFF9CA3AF), null); dots(pick("low") + pick("high"), Color(0xFFF59E0B), "outside range") }
                            else { dots(pick("in"), Color(0xFF9CA3AF), null); dots(pick(goodS), GOOD, "better"); dots(pick(badS), BAD, "worse") }
                        }
                        XYChart(m.label, layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 200.dp, yDecimals = if (m.dig == 0) 0 else 1)
                        val (kind, txt) = bandText(b, c0, last, m.better, m.dig)
                        Text(txt, style = MaterialTheme.typography.bodySmall, color = when (kind) { "worse" -> BAD; "better" -> GOOD; else -> pal.fg })
                    }
                }
            }
        }

        // ---- this month vs last month
        Heading("This month vs last month")
        Note("Orange = this month, grey = last month, dashed = last month's total, dotted = projection at the current pace. Only measures that add up over time are shown.")
        Grid(ctx.wide) {
            for ((id, lab) in INS_CUM) if (id != "steps" && id != "sport_min") item { PlotCard { CumulativeCard(ctx, xAll, id, lab) } }
        }

        // ---- activity mix over time
        Heading("Activity mix over time")
        PlotCard {
            val w = ds.workouts
            if (w.isEmpty()) Empty("No workouts in the selected range.") else {
                val w1 = weekStart(ds.daily.last().day); val w0 = maxOf(weekStart(ds.daily.first().day), w1 - 7 * 15)
                val weeks = (w0..w1 step 7).toList()
                val sports = w.map { it.sport }.distinct().sorted()
                var base = DoubleArray(weeks.size)
                val layers = ArrayList<Layer>()
                val xs = DoubleArray(weeks.size) { it.toDouble() }
                for ((i, s) in sports.withIndex()) {
                    val v = DoubleArray(weeks.size) { k -> w.filter { it.sport == s && weekStart(it.day) == weeks[k] }.sumOf { it.dur } }
                    layers.add(Bars(xs, v, (pal.pal + Color(0xFF8899AA))[i % 7], base.copyOf(), 0.75, s)); base = DoubleArray(weeks.size) { base[it] + v[it] }
                }
                val steps = DoubleArray(weeks.size) { k -> mn(ds.daily.filter { weekStart(it.day) == weeks[k] }.map { it.steps.toDouble() }.toDoubleArray()) }
                layers.add(Lines(xs, steps, pal.fg, 2.2f, true, "steps / day", 1))
                XYChart("Workout minutes per week", layers, x = categoryAxis(weeks.map { dayLabel(it) }), y2 = Axis(), height = 280.dp, yDecimals = 0)
            }
        }
        }
        if (part == "patterns") {
        // ---- explore a pattern
        Heading("Explore a pattern")
        val nt = remember(ds) { nightTable(ds) }.filter { it.kd >= ctx.firstDay }
        val gdef = INS_GRP.first { it.id == cond }; val odef = INS_OUT.first { it.id == outId }
        Row2 {
            Picker(INS_GRP.map { "When you had " + it.label to it.id }, cond) { cond = it }
            Picker(INS_OUT.map { "... look at " + it.label to it.id }, outId) { outId = it }
        }
        val yAxis = if (outId == "onset_min") Axis(ticks = (0..720 step 60).map { it.toDouble() }, fmt = { insClock(it) }) else Axis()
        Grid(ctx.wide) {
            item {
                PlotCard {
                    val ok = nt.filter { gdef.f(it) != null && !odef.sel(it).isNaN() }
                    val g1 = ok.filter { gdef.f(it) == true }; val g0 = ok.filter { gdef.f(it) == false }
                    if (ok.size < 8 || g1.size < 3 || g0.size < 3) Empty("Not enough nights in both groups for this comparison.") else {
                        val y1 = DoubleArray(g1.size) { odef.sel(g1[it]) }; val y0 = DoubleArray(g0.size) { odef.sel(g0[it]) }
                        val layers = listOf<Layer>(
                            Boxes(doubleArrayOf(0.0), listOf(boxStat(y0)), pal.pal[0], 0.5, "${gdef.vs} (n=${g0.size})"),
                            Boxes(doubleArrayOf(1.0), listOf(boxStat(y1)), pal.pal[1], 0.5, "${gdef.label} (n=${g1.size})"),
                            Dots(DoubleArray(y0.size) { 0.0 + jit(it) }, y0, pal.pal[0].copy(alpha = .7f), 3.5f), Dots(DoubleArray(y1.size) { 1.0 + jit(it) }, y1, pal.pal[1].copy(alpha = .7f), 3.5f),
                        )
                        XYChart("", layers, x = categoryAxis(listOf(gdef.vs, gdef.label)), y = yAxis, height = 280.dp, yDecimals = 1)
                        val fmtV = { v: Double -> if (outId == "onset_min") insClock(v) else fmtNum(v, 1) }
                        Text("median ${fmtV(md(y1))} vs ${fmtV(md(y0))},  p = ${String.format(Locale.US, "%.3g", wilcoxonP(y1, y0))} (Wilcoxon)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                PlotCard {
                    val ok = nt.filter { !odef.sel(it).isNaN() }
                    val names = listOf("rest", "1-29 min", "30-59 min", "60-89 min", "90+ min")
                    fun bin(m: Double) = if (m <= 0) 0 else if (m <= 29) 1 else if (m <= 59) 2 else if (m <= 89) 3 else 4
                    if (ok.size < 10) Empty("Not enough nights.") else {
                        val cols = listOf(Color(0xFF9CA3AF), pal.pal[0], pal.pal[2], pal.pal[1], pal.pal[3])
                        val layers = ArrayList<Layer>()
                        for (b in 0 until 5) {
                            val z = ok.filter { bin(it.wkMin) == b }; if (z.size < 2) continue
                            val y = DoubleArray(z.size) { odef.sel(z[it]) }
                            layers.add(Boxes(doubleArrayOf(b.toDouble()), listOf(boxStat(y)), cols[b], 0.5, "${names[b]} (n=${z.size})"))
                            layers.add(Dots(DoubleArray(y.size) { b + jit(it) }, y, cols[b].copy(alpha = .7f), 3f))
                        }
                        XYChart("", layers, x = categoryAxis(names), y = yAxis, height = 280.dp, yDecimals = 1)
                        val c = spearman(DoubleArray(ok.size) { ok[it].wkMin }, DoubleArray(ok.size) { odef.sel(ok[it]) })
                        Text("rank correlation with workout minutes: ${String.format(Locale.US, "%.2f", c.r)}, p = ${String.format(Locale.US, "%.3g", c.p)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Note("Observational patterns from your own nights, not proof of cause. Left: the selected comparison. Right: the same outcome against the amount of sport on the day (boxes show the spread of nights, each dot is one night).")

        }
        if (part == "insights") Note("Written insights and the plan for next week come with the insights engine.")
    }
}

/** Deterministic horizontal jitter for dot-on-box plots. */
private fun jit(i: Int): Double = (((i * 37) % 100) / 100.0 - 0.5) * 0.36

@Composable
private fun Row2(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}



/** This month against last month, cumulative, with a projection at the current pace. */
@Composable
fun CumulativeCard(ctx: Ctx, xAll: List<app.gblab.core.DayX>, id: String, lab: String) {
    val ds = ctx.ds
    val start = LocalDate.ofEpochDay(ds.daily.last().day.toLong()).withDayOfMonth(1).toEpochDay().toInt()
    val mf = DateTimeFormatter.ofPattern("MMMM", Locale.getDefault())
    val m1 = LocalDate.ofEpochDay(start.toLong()).format(mf); val m0 = LocalDate.ofEpochDay(start.toLong()).minusMonths(1).format(mf)
    val c = remember(ds, id) { cumulative(xAll, id, start, ds.daily.last().day, true) }
    val avg = remember(ds, id) { avgCumulative(xAll, id, start, ds.daily.first().day) }
    if (c == null) { Empty("$lab: nothing recorded in these two months."); return }
    val ox = DoubleArray(c.pd) { it + 1.0 }; val cx = DoubleArray(c.el) { it + 1.0 }
    val layers = buildList<Layer> {
        if (avg != null) add(Lines(DoubleArray(c.nd) { it + 1.0 }, avg.copyOf(c.nd), Color(0xFF22C55E), 2.2f, false, "all-data average"))
        add(HRule(c.prv[c.pd - 1], Color(0xFF9CA3AF)))
        add(Lines(ox, c.prv, Color(0xFF9CA3AF), 2.2f, false, m0))
        if (!c.proj.isNaN()) add(Lines(doubleArrayOf(c.el.toDouble(), c.nd.toDouble()), doubleArrayOf(c.cur[c.el - 1], c.proj), Color(0xFFF97316).copy(alpha = .7f), 2f, true))
        add(Lines(cx, c.cur, Color(0xFFF97316), 2.8f, false, m1))
        add(Dots(doubleArrayOf(c.el.toDouble()), doubleArrayOf(c.cur[c.el - 1]), Color(0xFFF97316), 5f))
    }
    XYChart("$lab - $m1 vs $m0", layers, x = Axis(ticks = (listOf(1) + (5..c.nd step 5) + listOf(c.nd)).distinct().map { it.toDouble() }, fmt = { it.toInt().toString() }), height = 210.dp, yDecimals = 0)
    val same = c.prv[minOf(c.el, c.pd) - 1]
    Text("After ${c.el} of ${c.nd} days: ${fmtNum(c.cur[c.el - 1], 0)} vs ${fmtNum(same, 0)} at the same point last month (${pct(c.cur[c.el - 1], same)}). Last month ended at ${fmtNum(c.prv[c.pd - 1], 0)}." +
        (if (!c.proj.isNaN()) " On this pace the month ends at about ${fmtNum(c.proj, 0)}." else "") +
        (if (avg != null && avg.size >= c.el && !avg[c.el - 1].isNaN()) " A typical month is at ${fmtNum(avg[c.el - 1], 0)} by now." else ""), style = MaterialTheme.typography.bodySmall)
}
