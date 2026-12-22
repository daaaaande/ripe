package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.gblab.core.NightDay
import app.gblab.core.SesStat
import app.gblab.core.aggNights
import app.gblab.core.boxStat
import app.gblab.core.rollFun
import app.gblab.core.socialJetlag
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.Donut
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.STAGE_COL
import app.gblab.ui.charts.Slice
import app.gblab.ui.charts.Violins
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.dowLabel
import app.gblab.ui.charts.hm
import app.gblab.ui.charts.monthLabel
import java.util.Locale

private fun nightLabel(st: SesStat): String =
    dowLabel(st.s.wakeDay) + " " + dayLabel(st.s.wakeDay) + "  " + hm(st.s.asleep / 60.0) + " h" + if (st.s.kind == "Nap") " (nap)" else ""

@Composable
fun SleepTab(ctx: Ctx, sec: String, focusNight: Int) {
    val ds = ctx.ds; val s = ds.settings; val pal = LocalPal.current
    val inRange = remember(ds, ctx.firstDay) { ds.sesX.filter { it.s.wakeDay >= ctx.firstDay } }
    val nights = remember(ds, ctx.firstDay) { ds.nights.filter { it.day >= ctx.firstDay } }
    if (ds.sesX.isEmpty()) { Empty("No sleep sessions found with the current stage mapping."); return }

    val recent = remember(ds) { ds.sesX.sortedByDescending { it.s.start }.take(40) }
    var nightSid by rememberSaveable { mutableStateOf(recent.first().s.sid.toString()) }
    val sel = recent.firstOrNull { it.s.sid.toString() == nightSid } ?: recent.first()
    var agg by rememberSaveable { mutableStateOf("Nightly") }
    var overlay by rememberSaveable { mutableStateOf("HR") }
    var pulse by remember { mutableStateOf(setOf("Pulse median", "Pulse nadir")) }
    LaunchedEffect(focusNight) {
        if (focusNight >= 0) ds.sesX.filter { it.s.wakeDay == focusNight && it.s.kind == "Night" }.maxByOrNull { it.s.asleep }?.let { nightSid = it.s.sid.toString() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (sec == "nights") { Heading("Night"); Picker(recent.map { nightLabel(it) to it.s.sid.toString() }, nightSid) { nightSid = it } }

        if (sec == "nights") Grid(ctx.wide) {
            item {
                PlotCard {
                    val x = sel.s
                    Donut("Night in a ring", listOf(
                        Slice("Deep", x.deep, STAGE_COL["Deep"]!!), Slice("Light", x.light, STAGE_COL["Light"]!!), Slice("REM", x.rem, STAGE_COL["REM"]!!),
                        Slice("No stages", x.unst, STAGE_COL["Unstaged"]!!), Slice("Awake in bed", x.window - x.asleep, STAGE_COL["Awake"]!!),
                    ).filter { it.value > 0 }, hm(x.asleep / 60.0), note = "Efficiency ${String.format(Locale.US, "%.0f", x.eff)} %  -  ${x.kind}")
                }
            }
            item {
                PlotCard {
                    val xs = DoubleArray(nights.size) { nights[it].day.toDouble() }
                    val a = DoubleArray(nights.size) { nights[it].deep }; val b = DoubleArray(nights.size) { nights[it].light }
                    val c = DoubleArray(nights.size) { nights[it].rem }; val d = DoubleArray(nights.size) { nights[it].unst }
                    val naps = ds.sesX.filter { it.s.kind == "Nap" && it.s.wakeDay >= ctx.firstDay }.groupBy { it.s.wakeDay }.toSortedMap()
                    val napX = DoubleArray(naps.size) { naps.keys.elementAt(it).toDouble() }
                    val napH = DoubleArray(naps.size) { naps.values.elementAt(it).sumOf { n -> n.s.asleep } / 60.0 }
                    val under = DoubleArray(naps.size) { i -> nights.firstOrNull { it.day == naps.keys.elementAt(i) }?.let { it.deep + it.light + it.rem + it.unst } ?: 0.0 }
                    XYChart("Sleep per night (hours asleep)", listOf(
                        Bars(xs, a, STAGE_COL["Deep"]!!, null, 0.75, "Deep"),
                        Bars(xs, b, STAGE_COL["Light"]!!, a, 0.75, "Light"),
                        Bars(xs, c, STAGE_COL["REM"]!!, DoubleArray(nights.size) { a[it] + b[it] }, 0.75, "REM"),
                        Bars(xs, d, STAGE_COL["Unstaged"]!!, DoubleArray(nights.size) { a[it] + b[it] + c[it] }, 0.75, "No stages"),
                        *(if (naps.isEmpty()) emptyArray<Layer>() else arrayOf<Layer>(Bars(napX, napH, pal.pal[2], under, 0.75, "Naps"))),
                        HRule(s.need, pal.pal[1]),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, note = "Dashed line = your sleep need.")
                }
            }
        }
        if (sec == "nights") {
            Chips(listOf("None") + NIGHT_OVERLAYS, overlay) { overlay = it }
            PlotCard { Hypnogram(ctx, sel, overlay, "Night viewer"); Text("Pick one curve to lay over the stages; the right axis shows its real values. Stage codes differ by brand and firmware; wrist stages are weak, sleep/wake is far better.", style = MaterialTheme.typography.bodySmall) }
        }

        if (sec == "nights") Grid(ctx.wide) {
            item {
                PlotCard {
                    val ns = inRange.filter { it.s.kind == "Night" }
                    fun clk(t: Double): Double { val m = ds.clock.minuteOfDay(t.toLong()); return Math.floorMod(m - 18 * 60, 1440) / 60.0 + 18.0 }
                    val x = DoubleArray(ns.size) { ns[it].s.wakeDay.toDouble() }
                    XYChart("Bed / wake regularity", listOf(
                        Dots(x, DoubleArray(ns.size) { clk(ns[it].s.start) }, pal.pal[4], 4f, "fell asleep"),
                        Dots(x, DoubleArray(ns.size) { clk(ns[it].s.end) }, pal.pal[1], 4f, "woke up"),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), y = Axis(ticks = (18..42 step 2).map { it.toDouble() }, fmt = { "%02d:00".format(Math.floorMod(it.toInt(), 24)) }, min = 17.0, max = 43.0), height = 250.dp)
                }
            }
            item {
                PlotCard {
                    val dd = ctx.daily
                    val xs = dd.xs()
                    XYChart("Sleeping HR vs daytime HR (median bpm)", listOf(
                        Bars(DoubleArray(dd.size) { xs[it] - .2 }, dd.ys { it.hrAwake }, pal.pal[1], null, 0.38, "outside sleep"),
                        Bars(DoubleArray(dd.size) { xs[it] + .2 }, dd.ys { it.hrSleep }, pal.pal[0], null, 0.38, "asleep"),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0)
                }
            }
        }

        // ---- stages with pulse on top and companions
        if (sec == "stages") { Heading("Stages and pulse"); Chips(listOf("Nightly", "Weekly mean", "Monthly mean"), agg) { agg = it }; MultiChips(listOf("Pulse median", "Pulse nadir"), pulse) { c -> pulse = if (c in pulse) pulse - c else pulse + c } }
        val a: List<NightDay> = remember(nights, agg) { aggNights(nights, agg) }
        val ax = a.map { it.day.toDouble() }.toDoubleArray()
        val xAxis = if (agg == "Monthly mean") Axis(fmt = { monthLabel(it.toInt()) }) else Axis(fmt = { dayLabel(it.toInt()) })
        val bw = when (agg) { "Weekly mean" -> 5.5; "Monthly mean" -> 24.0; else -> 0.75 }
        Grid(ctx.wide) {
            if (sec == "stages") item {
                PlotCard {
                    fun col(sel: (NightDay) -> Double) = DoubleArray(a.size) { sel(a[it]) }
                    val d = col { it.deep }; val l = col { it.light }; val r = col { it.rem }; val u = col { it.unst }
                    XYChart("Stages with pulse on top (hours)", listOf(
                        Bars(ax, d, STAGE_COL["Deep"]!!, null, bw, "Deep"),
                        Bars(ax, l, STAGE_COL["Light"]!!, d, bw, "Light"),
                        Bars(ax, r, STAGE_COL["REM"]!!, DoubleArray(a.size) { d[it] + l[it] }, bw, "REM"),
                        Bars(ax, u, STAGE_COL["Unstaged"]!!, DoubleArray(a.size) { d[it] + l[it] + r[it] }, bw, "No stages"),
                        Bars(ax, col { it.awake }, STAGE_COL["Awake"]!!, DoubleArray(a.size) { d[it] + l[it] + r[it] + u[it] }, bw, "Awake in bed"),
                        Lines(ax, if ("Pulse median" in pulse) col { it.hrMed } else DoubleArray(a.size) { Double.NaN }, pal.fg, 2f, false, if ("Pulse median" in pulse) "HR median" else null, 1),
                        Lines(ax, if ("Pulse nadir" in pulse) col { it.hrP5 } else DoubleArray(a.size) { Double.NaN }, pal.pal[3], 2f, false, if ("Pulse nadir" in pulse) "HR nadir" else null, 1),
                    ), x = xAxis, y2 = Axis(), height = 260.dp)
                }
            }
            if (sec == "stages") item {
                PlotCard {
                    XYChart("Pulse by sleep stage (median bpm)", listOf(
                        Lines(ax, DoubleArray(a.size) { a[it].hrDeep }, STAGE_COL["Deep"]!!, 2f, false, "Deep"),
                        Lines(ax, DoubleArray(a.size) { a[it].hrLight }, STAGE_COL["Light"]!!, 2f, false, "Light"),
                        Lines(ax, DoubleArray(a.size) { a[it].hrRem }, STAGE_COL["REM"]!!, 2f, false, "REM"),
                    ), x = xAxis, height = 260.dp, yDecimals = 0)
                }
            }
            if (sec == "stages") item {
                PlotCard {
                    fun pc(sel: (NightDay) -> Double) = DoubleArray(a.size) { i -> 100 * sel(a[i]) / a[i].total }
                    val d = pc { it.deep }; val l = pc { it.light }; val r = pc { it.rem }; val u = pc { it.unst }
                    XYChart("Stage composition (% of time in bed)", listOf(
                        Bars(ax, d, STAGE_COL["Deep"]!!, null, bw, "Deep"),
                        Bars(ax, l, STAGE_COL["Light"]!!, d, bw, "Light"),
                        Bars(ax, r, STAGE_COL["REM"]!!, DoubleArray(a.size) { d[it] + l[it] }, bw, "REM"),
                        Bars(ax, u, STAGE_COL["Unstaged"]!!, DoubleArray(a.size) { d[it] + l[it] + r[it] }, bw, "No stages"),
                        Bars(ax, pc { it.awake }, STAGE_COL["Awake"]!!, DoubleArray(a.size) { d[it] + l[it] + r[it] + u[it] }, bw, "Awake in bed"),
                    ), x = xAxis, height = 260.dp, yDecimals = 0)
                }
            }
            if (sec == "nights") item {
                PlotCard {
                    val sri = ds.sri?.filter { it.day >= ctx.firstDay }.orEmpty()
                    if (sri.isEmpty()) Empty("Sleep Regularity Index needs at least 3 days of data with detected sleep.") else
                        XYChart("Sleep Regularity Index (7-day mean)", listOf(
                            Dots(DoubleArray(sri.size) { sri[it].day.toDouble() }, DoubleArray(sri.size) { sri[it].sri }, pal.pal[0].copy(alpha = .6f), 3f, "daily"),
                            Lines(DoubleArray(sri.size) { sri[it].day.toDouble() }, DoubleArray(sri.size) { sri[it].roll7 }, pal.pal[1], 2.5f, false, "7-day mean"),
                        ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0,
                            note = "100 = identical sleep/wake pattern at the same clock time every day (Phillips 2017).")
                }
            }
            if (sec == "nights") item {
                PlotCard {
                    val dd = ctx.daily
                    val deficit = dd.ys { s.need - it.asleepH }
                    val cum = rollFun(deficit, 14, 7) { z -> z.filter { !it.isNaN() }.sum() }
                    val x = dd.xs()
                    XYChart("Sleep debt: hours short of your need", listOf(
                        Bars(x, deficit, pal.pal[4], null, 0.7, "short per night (h)"),
                        Lines(x, cum, pal.pal[3], 2.5f, false, "14-day sum (h)", 1),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), y2 = Axis(), height = 250.dp)
                }
            }
            if (sec == "nights") item {
                PlotCard {
                    val sj = remember(ds) { socialJetlag(ds.sesX, s.freeDays) }
                    if (sj.isEmpty()) Empty("Social jetlag needs a month with 2+ free-day and 3+ work-day nights.") else
                        XYChart("Social jetlag by month (minutes later on free days)", listOf(
                            Bars(DoubleArray(sj.size) { it.toDouble() }, DoubleArray(sj.size) { sj[it].second }, pal.pal[1]),
                        ), x = categoryAxis(sj.map { monthLabel(it.first) }), height = 240.dp, yDecimals = 0,
                            note = "Simplified Roenneberg measure without oversleep correction.")
                }
            }
            if (sec == "stages") item {
                PlotCard {
                    val m = remember(ds, ctx.firstDay) { ctx.minutes.filter { it.stage != null && !it.hr.isNaN() } }
                    val order = listOf("Deep", "Light", "REM", "Awake", "Unstaged").filter { st -> m.any { it.stage == st } }
                    if (order.isEmpty()) Empty("No heart rate inside detected sleep.") else
                        XYChart("Pulse during each stage (all nights in range)", order.mapIndexed { i, st ->
                            Violins(doubleArrayOf(i.toDouble()), listOf(m.filter { it.stage == st }.map { it.hr }.toDoubleArray()), STAGE_COL[st]!!, 0.85, st)
                        }, x = categoryAxis(order), height = 260.dp, yDecimals = 0)
                }
            }
            if (sec == "stages") item {
                PlotCard {
                    val defs = listOf<Triple<String, Pair<String, (NightDay) -> Double>, String>>(
                        Triple("Deep", "Deep" to { n: NightDay -> n.deep }, "Deep"), Triple("Light", "Light" to { n: NightDay -> n.light }, "Light"),
                        Triple("REM", "REM" to { n: NightDay -> n.rem }, "REM"), Triple("No stages", "Unstaged" to { n: NightDay -> n.unst }, "Unstaged"),
                        Triple("Awake in bed", "Awake" to { n: NightDay -> n.awake }, "Awake"),
                    ).filter { d -> nights.any { d.second.second(it) > 0 } }
                    XYChart("Stage minutes per night", defs.mapIndexed { i, d ->
                        Boxes(doubleArrayOf(i.toDouble()), listOf(boxStat(DoubleArray(nights.size) { nights[it].let { n -> d.second.second(n) * 60 } })), STAGE_COL[d.third]!!, 0.6, d.first)
                    }, x = categoryAxis(defs.map { it.first }), height = 260.dp, yDecimals = 0)
                }
            }
        }
        if (sec == "breathing") SleepBreathing(ctx)
    }
}
