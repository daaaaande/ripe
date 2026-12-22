package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import app.gblab.core.Cls
import app.gblab.core.mn
import app.gblab.core.rollFun
import app.gblab.core.monthStart
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Heatmap
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Ribbon
import app.gblab.ui.charts.Violins
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.monthLabel
import kotlin.math.floor

@Composable
fun ActivityTab(ctx: Ctx) {
    val ds = ctx.ds; val s = ds.settings; val pal = LocalPal.current
    val dd = ctx.daily
    val x = dd.xs()
    val dayAx = Axis(fmt = { dayLabel(it.toInt()) })

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val full = ctx.full
        if (full.isNotEmpty()) Text(
            "Average per complete day in range: ${fmtNum(mn(full.ys { it.steps.toDouble() }), 0)} steps, ${fmtNum(mn(full.ys { it.mem.toDouble() }), 0)} active min, ${fmtNum(mn(full.ys { it.kcal }), 0)} active kcal.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground,
        )
        Grid(ctx.wide) {
            item {
                PlotCard {
                    val other = dd.ys { (it.stepsMeas - it.core - it.arte).toDouble() }
                    val core = dd.ys { it.core.toDouble() }
                    val layers = buildList<app.gblab.ui.charts.Layer> {
                        add(Bars(x, core, pal.pal[0], null, 0.75, "Walking bouts"))
                        add(Bars(x, other, pal.pal[2], core, 0.75, "Other movement"))
                        if (!s.realSteps) add(Bars(x, dd.ys { it.arte.toDouble() }, pal.pal[3], DoubleArray(dd.size) { core[it] + other[it] }, 0.75, "Likely artefact"))
                        add(HRule(s.stepsGoal.toDouble(), pal.fg))
                    }
                    XYChart("Steps (${if (s.realSteps) "real" else "measured"})", layers, x = dayAx, height = 250.dp)
                }
            }
            item {
                PlotCard {
                    XYChart("Active time (minutes)", listOf(
                        Bars(DoubleArray(dd.size) { x[it] - .2 }, dd.ys { it.mem.toDouble() }, pal.pal[0], null, 0.38, "moderate-equivalent (HR)"),
                        Bars(DoubleArray(dd.size) { x[it] + .2 }, dd.ys { it.cad100.toDouble() }, pal.pal[1], null, 0.38, "cadence >= 100/min"),
                        HRule(150.0 / 7.0, pal.fg),
                    ), x = dayAx, height = 250.dp, yDecimals = 0, note = "Dashed = WHO minimum of 150 min/week spread over a day.")
                }
            }
            item {
                PlotCard {
                    XYChart("Cadence-based intensity (steps/min)", listOf(
                        Bars(x, dd.ys { (it.cad100 - it.cad130).toDouble() }, pal.pal[2], null, 0.75, "100-129 /min (moderate)"),
                        Bars(x, dd.ys { it.cad130.toDouble() }, pal.pal[3], dd.ys { (it.cad100 - it.cad130).toDouble() }, 0.75, ">= 130 /min (vigorous)"),
                    ), x = dayAx, height = 250.dp, yDecimals = 0)
                }
            }
            item {
                PlotCard {
                    if (dd.all { it.stress.isNaN() }) Empty("No stress samples in range.") else
                        XYChart("Stress score", listOf(Lines(x, dd.ys { it.stress }, pal.pal[1], 2.2f, false, "mean"), Dots(x, dd.ys { it.stress }, pal.pal[1], 3f)), x = dayAx, height = 250.dp, yDecimals = 0)
                }
            }
            item {
                PlotCard {
                    val rng = remember(ds, ctx.firstDay) {
                        val byDay = ctx.minutes.filter { !it.spo.isNaN() }.groupBy { it.day }
                        dd.map { d -> byDay[d.day].orEmpty().map { it.spo } }
                    }
                    if (rng.all { it.isEmpty() }) Empty("No SpO2 readings in range.") else
                        XYChart("SpO2 range per day (%)", listOf(
                            Ribbon(x, DoubleArray(dd.size) { rng[it].minOrNull() ?: Double.NaN }, DoubleArray(dd.size) { rng[it].maxOrNull() ?: Double.NaN }, pal.pal[0].copy(alpha = .25f), "min-max"),
                            Lines(x, dd.ys { it.spoMean }, pal.pal[0], 2f, false, "mean"), HRule(94.0, pal.pal[3]),
                        ), x = dayAx, height = 250.dp, yDecimals = 0, note = "Dotted line = 94 %. Wrist oximetry is not diagnostic.")
                }
            }
            item {
                PlotCard {
                    XYChart("Calories from activity (kcal)", listOf(Bars(x, dd.ys { it.kcal }, pal.pal[1], null, 0.75, "active kcal")), x = dayAx, height = 250.dp, yDecimals = 0,
                        note = "Total calories need weight and height (coming with the profile settings).")
                }
            }
            item {
                PlotCard {
                    val est = rollFun(dd.ys { it.vo2 }, 14, 5)
                    val wv = ds.workouts.filter { !it.vo2w.isNaN() && it.day >= ctx.firstDay }
                    if (est.all { it.isNaN() } && wv.isEmpty()) Empty("No VO2max estimate yet.") else {
                        val layers = buildList<app.gblab.ui.charts.Layer> {
                            if (est.any { !it.isNaN() }) add(Lines(x, est, pal.pal[2], 2.4f, false, "own estimate from heart rate (14-day mean)"))
                            if (wv.isNotEmpty()) add(Dots(DoubleArray(wv.size) { wv[it].day.toDouble() }, DoubleArray(wv.size) { wv[it].vo2w }, pal.pal[1], 4.5f, "watch estimate per workout"))
                        }
                        XYChart("VO2max estimates over time (ml/kg/min)", layers, x = dayAx, height = 250.dp, yDecimals = 1,
                            note = "Own estimate: Uth method, 15.3 x HRmax / resting HR, which follows your resting heart rate. Watch estimate: the value the watch stores with each workout.")
                    }
                }
            }
            item {
                PlotCard {
                    val m = ctx.minutes
                    val g = remember(ds, ctx.firstDay) {
                        m.groupBy { it.day * 24 + it.hour }.toSortedMap().map { (k, ms) ->
                            Triple(k, ms.filter { it.cls == Cls.BOUT }.sumOf { it.stepsM }, Pair(ms.filter { it.cls == Cls.OTHER }.sumOf { it.stepsM }, ms.filter { it.cls == Cls.ARTEFACT }.sumOf { it.stepsM }))
                        }
                    }
                    val hx = DoubleArray(g.size) { g[it].first / 24.0 }
                    val c1 = DoubleArray(g.size) { g[it].second.toDouble() }; val c2 = DoubleArray(g.size) { g[it].third.first.toDouble() }
                    XYChart("Step quality (steps per hour)", listOf(
                        Bars(hx, c1, pal.pal[0], null, 0.04, "Walking bouts"),
                        Bars(hx, c2, pal.pal[2], c1, 0.04, "Other"),
                        Bars(hx, DoubleArray(g.size) { g[it].third.second.toDouble() }, pal.pal[3], DoubleArray(g.size) { c1[it] + c2[it] }, 0.04, "Likely artefact"),
                    ), x = Axis(fmt = { dayLabel(floor(it).toInt()) }), height = 250.dp,
                        note = "Walking bout = sustained cadence. 'Likely artefact' = steps below walking cadence while HR shows no response (typing, hand movement).")
                }
            }
            item {
                PlotCard {
                    val days = ctx.minutes.groupBy { it.day }.toSortedMap().entries.toList().takeLast(60)
                    val z = days.map { e -> DoubleArray(24) { h -> e.value.filter { it.hour == h }.sumOf { it.steps }.toDouble() } }
                    if (z.isEmpty()) Empty("No data.") else
                        Heatmap("Steps by hour of day", (0..23).map { "%02d".format(it) }, days.map { dayLabel(it.key) }, z, pal.pal[0], unit = "steps", note = "Last ${days.size} days in range.")
                }
            }
            item {
                PlotCard {
                    val span = ctx.lastDay - ctx.firstDay + 1
                    val g = remember(ds, ctx.firstDay) { ctx.minutes.filter { it.stepsM > 0 }.groupBy { groupKey(it.day, span) }.toSortedMap() }
                    if (g.isEmpty()) Empty("No walking minutes in range.") else
                        XYChart("Walking cadence (steps/min while moving)", g.values.mapIndexed { i, ms ->
                            Violins(doubleArrayOf(i.toDouble()), listOf(DoubleArray(ms.size) { ms[it].stepsM.toDouble() }), pal.pal[1], 0.85)
                        }, x = categoryAxis(g.keys.map { dayLabel(it) }), height = 260.dp, yDecimals = 0, note = if (span > 35) "Grouped by week." else null)
                }
            }
        }
        Note("Queued: sedentary time, steps per waking hour by weekday, the day on a clock, watch VO2max, total calories.")
    }
}
