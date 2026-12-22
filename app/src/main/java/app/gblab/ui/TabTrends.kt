package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.gblab.core.Daily
import app.gblab.core.METRICS
import app.gblab.core.Metric
import app.gblab.core.boxStat
import app.gblab.core.isoDow
import app.gblab.core.mn
import app.gblab.core.metricById
import app.gblab.core.monthStart
import app.gblab.core.pearson
import app.gblab.core.rollFun
import app.gblab.core.trendStats
import app.gblab.core.trendVerdict
import app.gblab.core.weekStart
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.DAYS
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Violins
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.monthLabel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun spearman(x: DoubleArray, y: DoubleArray): app.gblab.core.Corr {
    val idx = x.indices.filter { !x[it].isNaN() && !y[it].isNaN() }
    fun rank(v: List<Double>): DoubleArray {
        val o = v.indices.sortedBy { v[it] }; val r = DoubleArray(v.size)
        var i = 0
        while (i < o.size) { var j = i; while (j + 1 < o.size && v[o[j + 1]] == v[o[i]]) j++; for (k in i..j) r[o[k]] = (i + j) / 2.0 + 1; i = j + 1 }
        return r
    }
    return pearson(rank(idx.map { x[it] }), rank(idx.map { y[it] }))
}

/** Series for correlation: day, week (4+ valid days) or month resolution, as (period start day, value). */
private fun series(days: List<Daily>, m: Metric, how: String): List<Pair<Int, Double>> = when (how) {
    "Day" -> days.map { it.day to m.sel(it) }
    else -> {
        val key: (Daily) -> Int = { d -> if (how == "Week") weekStart(d.day) else monthStart(d.day) }
        days.groupBy(key).toSortedMap().map { (k, g) ->
            val v = g.map { m.sel(it) }.filter { !it.isNaN() }
            k to (if (v.size >= (if (how == "Week") 4 else 10)) v.average() else Double.NaN)
        }
    }
}

@Composable
fun TrendsTab(ctx: Ctx) {
    val pal = LocalPal.current
    val opts = METRICS.map { it.label to it.id }
    var mid by rememberSaveable { mutableStateOf("asleep_h") }
    var smooth by rememberSaveable { mutableStateOf("28 days") }
    var cx by rememberSaveable { mutableStateOf("asleep_h") }
    var cy by rememberSaveable { mutableStateOf("hr_night") }
    var agg by rememberSaveable { mutableStateOf("Day") }
    var lag by rememberSaveable { mutableFloatStateOf(0f) }
    var colByDate by rememberSaveable { mutableStateOf(false) }
    var scan by remember { mutableStateOf<List<Triple<String, String, Double>>?>(null) }
    val days = ctx.full
    val span = (ctx.lastDay - ctx.firstDay).toDouble()
    val m = metricById(mid)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- is it getting better or worse?
        PlotCard {
            Text("Is it getting better or worse?", style = MaterialTheme.typography.titleSmall)
            Text("Theil-Sen slope over the selected range with a Kendall test. A metric counts as improving/worsening only if p < 0.05 AND the total change exceeds 0.2 SD of its daily values.", style = MaterialTheme.typography.bodySmall)
            val rows = remember(ctx.ds, ctx.firstDay) {
                METRICS.map { mm ->
                    val y = days.ys(mm.sel); val t = trendStats(days.xs(), y)
                    Triple(mm, t, trendVerdict(t, span, mm.better))
                }
            }
            rows.forEach { (mm, t, v) ->
                val col = when (v) { "improving" -> pal.pal[2]; "worsening" -> pal.pal[3]; else -> pal.fg.copy(alpha = .75f) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(mm.label, style = MaterialTheme.typography.bodySmall, modifier = androidx.compose.ui.Modifier.weight(1f))
                    Text(fmtNum(mn(days.ys(mm.sel)), mm.dig), style = MaterialTheme.typography.bodySmall, modifier = androidx.compose.ui.Modifier.weight(.35f))
                    Text(if (t.slope.isNaN()) "-" else String.format(Locale.US, "%+.${mm.dig + 1}f / 30 d", t.slope * 30), style = MaterialTheme.typography.bodySmall, color = col, modifier = androidx.compose.ui.Modifier.weight(.6f))
                    Text(v, style = MaterialTheme.typography.bodySmall, color = col, modifier = androidx.compose.ui.Modifier.weight(.5f))
                }
            }
        }

        // ---- metric explorer
        Heading("Metric explorer")
        Picker(opts, mid) { mid = it }
        Chips(listOf("7 days", "14 days", "28 days", "56 days"), smooth) { smooth = it }
        PlotCard {
            val k = smooth.substringBefore(' ').toInt()
            val dd = ctx.daily; val y = dd.ys(m.sel)
            if (y.count { !it.isNaN() } < 3) Empty("Not enough data.") else {
                val t = trendStats(dd.xs(), y)
                val layers = buildList<Layer> {
                    add(Dots(dd.xs(), y, pal.pal[0].copy(alpha = .6f), 3f, "daily"))
                    add(Lines(dd.xs(), rollFun(y, k, maxOf(3, k / 2)), pal.pal[1], 2.5f, false, "$k-day mean"))
                    if (!t.slope.isNaN()) add(Lines(doubleArrayOf(dd.first().day.toDouble(), dd.last().day.toDouble()),
                        doubleArrayOf(t.icpt + t.slope * dd.first().day, t.icpt + t.slope * dd.last().day), pal.pal[2], 2f, true, String.format(Locale.US, "trend %+.2f / 30 d", t.slope * 30)))
                }
                XYChart(m.label, layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 270.dp)
            }
        }
        Grid(ctx.wide) {
            item {
                PlotCard {
                    val ok = ctx.daily.filter { !m.sel(it).isNaN() }
                    if (ok.size < 3) Empty("Not enough data.") else {
                        val g = ok.groupBy { monthStart(it.day) }.toSortedMap()
                        XYChart("Monthly distribution: ${m.label}", listOf(
                            Boxes(DoubleArray(g.size) { it.toDouble() }, g.values.map { l -> boxStat(DoubleArray(l.size) { m.sel(l[it]) }) }, pal.pal[0], 0.6),
                        ), x = categoryAxis(g.keys.map { monthLabel(it) }), height = 260.dp)
                    }
                }
            }
            item {
                PlotCard {
                    val ok = ctx.daily.filter { !m.sel(it).isNaN() }
                    if (ok.size < 3) Empty("Not enough data.") else {
                        val g = ok.groupBy { isoDow(it.day) }
                        XYChart("Weekday pattern: ${m.label}", (1..7).map { w ->
                            Violins(doubleArrayOf((w - 1).toDouble()), listOf(DoubleArray(g[w].orEmpty().size) { m.sel(g[w]!![it]) }), pal.pal[2], 0.85)
                        }, x = categoryAxis(DAYS), height = 260.dp)
                    }
                }
            }
        }

        // ---- relate any two measurements
        Heading("Relate any two measurements")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Text("X"); Picker(opts, cx) { cx = it }; Text("Y"); Picker(opts, cy) { cy = it } }
        Chips(listOf("Day", "Week", "Month"), agg) { agg = it }
        Text("Lag: Y is taken ${lag.roundToInt()} periods after X", style = MaterialTheme.typography.bodySmall)
        Slider(value = lag, onValueChange = { lag = it.roundToInt().toFloat() }, valueRange = -7f..14f)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(checked = colByDate, onCheckedChange = { colByDate = it }); Text("Colour points by date (older to newer)") }
        PlotCard {
            val mx = metricById(cx); val my = metricById(cy)
            val sx = series(ctx.daily, mx, agg); val sy = series(ctx.daily, my, agg)
            val L = lag.roundToInt()
            val pts = sx.indices.mapNotNull { i -> val j = i + L; if (j in sy.indices && !sx[i].second.isNaN() && !sy[j].second.isNaN()) Triple(sx[i].first, sx[i].second, sy[j].second) else null }
            if (pts.size < 5) Empty("Fewer than 5 shared values for this pair.") else {
                val px = DoubleArray(pts.size) { pts[it].second }; val py = DoubleArray(pts.size) { pts[it].third }
                val c = pearson(px, py); val sp = spearman(px, py)
                val layers = buildList<Layer> {
                    if (colByDate) {
                        val b = 6
                        for (q in 0 until b) {
                            val part = pts.filterIndexed { i, _ -> i * b / pts.size == q }
                            if (part.isNotEmpty()) add(Dots(DoubleArray(part.size) { part[it].second }, DoubleArray(part.size) { part[it].third }, lerp(pal.pal[0], pal.pal[1], q / (b - 1f)), 4f, if (q == 0) "older" else if (q == b - 1) "newer" else null))
                        }
                    } else add(Dots(px, py, pal.pal[0].copy(alpha = .7f), 4f, "points"))
                    if (!c.slope.isNaN()) add(Lines(doubleArrayOf(px.min(), px.max()), doubleArrayOf(c.icpt + c.slope * px.min(), c.icpt + c.slope * px.max()), pal.pal[3], 2f, false, "trend line"))
                }
                XYChart("${my.label}  vs  ${mx.label}", layers, x = Axis(title = mx.label), y = Axis(title = my.label), height = 300.dp)
                Text(String.format(Locale.US, "n = %d   Pearson r = %.2f (R2 = %.2f, p = %s)   Spearman rho = %.2f", c.n, c.r, c.r * c.r, if (c.p.isNaN()) "-" else String.format(Locale.US, "%.3g", c.p), sp.r), style = MaterialTheme.typography.bodySmall)
            }
        }

        // ---- strongest relationships
        Heading("Strongest relationships in your data")
        Button(onClick = {
            val res = ArrayList<Triple<String, String, Double>>()
            for (i in METRICS.indices) for (j in i + 1 until METRICS.size) {
                val a = METRICS[i]; val b = METRICS[j]
                val c = spearman(days.ys(a.sel), days.ys(b.sel))
                if (c.n >= 15 && !c.r.isNaN() && abs(c.r) < 0.95) res.add(Triple(a.label, b.label, c.r))
            }
            scan = res.sortedByDescending { abs(it.third) }.take(15)
        }) { Text("Scan all pairs (Spearman, daily)") }
        scan?.let { r ->
            PlotCard {
                if (r.isEmpty()) Empty("No pairs with 15+ shared days.") else r.forEach { (a, b, v) ->
                    Text(String.format(Locale.US, "%+.2f   %s  /  %s", v, a, b), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Note("Near-duplicates (|rho| >= 0.95) are left out. Same-family filtering and the correlation map come with the next batch.")
    }
}
