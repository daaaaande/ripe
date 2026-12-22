package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.gblab.core.Workout
import app.gblab.core.hrrTable
import app.gblab.core.loadSeries
import app.gblab.core.trendVerdict
import app.gblab.core.sdev
import app.gblab.core.boxStat
import app.gblab.core.dbl
import app.gblab.ui.charts.HBars
import app.gblab.ui.charts.timeAxis
import androidx.compose.ui.graphics.Color
import app.gblab.core.cumDistance
import app.gblab.core.isoDow
import app.gblab.core.kmSplits
import app.gblab.core.mn
import app.gblab.core.monthStart
import app.gblab.core.rollFun
import app.gblab.core.trendStats
import app.gblab.core.weekStart
import app.gblab.core.wkSeries
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.DAYS
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Heatmap
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.RouteMap
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.ZCOL
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.monthLabel
import app.gblab.core.ZLAB
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

private val WK_METRICS = listOf(
    "Peak HR (99th pct of session)" to "p99_hr", "Max HR" to "max_hr", "Average HR" to "avg_hr", "Average % of HRmax" to "pct_avg", "Duration (min)" to "dur",
    "Energy (kcal)" to "kcal", "Load (TRIMP)" to "trimp", "Load per minute" to "trimp_min", "Time above 87 % HRmax (%)" to "hi_pct", "Distance (km)" to "dist",
    "Average speed (km/h)" to "speed", "Pace (min/km)" to "pace", "Metres per heartbeat (efficiency)" to "mpb",
)

private fun wkMetric(w: Workout, id: String): Double = when (id) {
    "p99_hr" -> w.p99Hr; "max_hr" -> w.maxHr; "avg_hr" -> w.avgHr; "pct_avg" -> w.pctAvg; "dur" -> w.dur; "kcal" -> w.kcal; "trimp" -> w.trimp
    "trimp_min" -> w.trimpMin; "hi_pct" -> w.hiPct; "dist" -> w.dist; "speed" -> w.speed; "pace" -> w.pace; else -> w.mpb
}

private fun fmtStart(w: Workout, zone: ZoneId) = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.getDefault()).format(Instant.ofEpochSecond(w.start.toLong()).atZone(zone))

@Composable
fun WorkoutsTab(ctx: Ctx, sec: String) {
    val ds = ctx.ds; val pal = LocalPal.current
    val all = ds.workouts
    if (all.isEmpty()) {
        Empty("No workouts yet. Import your .fit files (Settings > Workout files) or use an export whose database contains workout records.")
        return
    }
    val inR = remember(ds, ctx.firstDay) { all.filter { it.day >= ctx.firstDay } }
    if (inR.isEmpty()) { Empty("No workouts in the selected range. Choose a longer range above."); return }
    var selKey by rememberSaveable { mutableStateOf(inR.first().key) }
    val sel = inR.firstOrNull { it.key == selKey } ?: inR.first()
    var over by remember { mutableStateOf(setOf("HR", "Speed")) }
    var routeCol by rememberSaveable { mutableStateOf("Speed") }
    var spAgg by rememberSaveable { mutableStateOf("Week") }
    var dowMetric by rememberSaveable { mutableStateOf("Sessions") }
    var psSport by rememberSaveable { mutableStateOf("") }
    var psMetric by rememberSaveable { mutableStateOf("p99_hr") }
    var psWin by rememberSaveable { mutableStateOf("5") }
    val sports = remember(inR) { inR.map { it.sport }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    val sportCol = { s: String -> pal.pal[sports.indexOf(s).coerceAtLeast(0) % pal.pal.size] }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${inR.size} workouts in range (${all.count { it.fitIdx >= 0 }} with a .fit file)", style = MaterialTheme.typography.bodyMedium)

        if (sec == "workouts") {
        // ---- training calendar
        PlotCard {
            val w1 = weekStart(ctx.lastDay); val w0 = max(weekStart(ctx.firstDay), w1 - 7 * 29)
            val weeks = (w0..w1 step 7).toList()
            val z = (0 until 7).map { r -> DoubleArray(weeks.size) { c ->
                val d = weeks[c] + r
                val ws = inR.filter { it.day == d }
                if (ws.isEmpty()) Double.NaN else ws.sumOf { if (it.trimp.isNaN()) it.dur else it.trimp }
            } }
            Heatmap("Training calendar (workout load per day, TRIMP)", weeks.map { dayLabel(it) }, DAYS, z, pal.pal[1], cellDp = 22f, unit = "load", note = "Workouts without heart rate count by minutes.")
        }

        // ---- table
        PlotCard {
            Text("Workouts", style = MaterialTheme.typography.titleSmall)
            SimpleTable(listOf("Start", "Name", "Sport", "Min", "kcal", "km", "Avg HR", "Max HR", "TRIMP", "Edwards", "TE aer.", "TE anaer.", "Rec h", "HR from"),
                inR.take(120).map { w -> listOf(fmtStart(w, ctx.zone), w.name, w.sport, fmtNum(w.dur, 0), fmtNum(w.kcal, 0), fmtNum(w.dist, 2), fmtNum(w.avgHr, 0), fmtNum(w.maxHr, 0),
                    fmtNum(w.trimp, 0), fmtNum(w.edwards, 0), fmtNum(w.ae, 1), fmtNum(w.ane, 1), fmtNum(w.rec, 0), w.hrSrc ?: "-") },
                listOf(130, 130, 110, 44, 50, 50, 56, 56, 56, 62, 58, 66, 48, 80))
        }

        // ---- session viewer
        Heading("Session viewer")
        Picker(inR.take(150).map { (fmtStart(it, ctx.zone) + "  " + it.sport + "  " + Math.round(it.dur) + " min") to it.key }, sel.key) { selKey = it }
        val ser = remember(ds, sel.key) { wkSeries(ds, sel) }
        Text("${sel.name}: ${fmtNum(sel.dur, 0)} min, ${fmtNum(sel.dist, 2)} km, ${fmtNum(sel.kcal, 0)} kcal   avg HR ${fmtNum(sel.avgHr, 0)}, max ${fmtNum(sel.maxHr, 0)}   TRIMP ${fmtNum(sel.trimp, 0)}   " +
            "TE ${fmtNum(sel.ae, 1)} / ${fmtNum(sel.ane, 1)}   recovery ${fmtNum(sel.rec, 0)} h   source: ${sel.hrSrc ?: "none"}", style = MaterialTheme.typography.bodySmall)
        if (ser == null) Empty("No heart-rate or track data for this workout.") else {
            val avail = listOf("HR" to ser.hr, "Speed" to DoubleArray(ser.speed.size) { ser.speed[it] * 3.6 }, "Elevation" to ser.alt, "Cadence" to ser.cad, "Ground contact" to ser.gct, "Vertical osc." to ser.vo, "GT balance" to ser.gtb)
                .filter { (_, v) -> v.any { !it.isNaN() } }
            Text("Overlay curves", style = MaterialTheme.typography.labelMedium)
            MultiChips(avail.map { it.first }, over) { c ->
                over = when {
                    c == "HR" -> if ("HR" in over) over - "HR" else over + "HR"
                    c in over -> over - c
                    else -> over.filter { it == "HR" }.toSet() + c           // one other curve at a time: its real numbers are on the right axis
                }
            }
            PlotCard {
                val x0 = DoubleArray(ser.t.size) { (ser.t[it] - ser.t[0]) / 60.0 }
                val layers = buildList<Layer> {
                    for ((name, v) in avail) {
                        if (name !in over) continue
                        // watch records often carry only some fields: keep the valid samples so the line connects them
                        val ix = x0.indices.filter { !v[it].isNaN() }
                        if (ix.size < 2) continue
                        val xx = DoubleArray(ix.size) { x0[ix[it]] }; val vv = DoubleArray(ix.size) { v[ix[it]] }
                        if (name == "HR") add(Lines(xx, vv, pal.pal[3], 1.6f, false, "HR (bpm)"))
                        else add(Lines(xx, vv, pal.pal[0], 1.5f, false, name, 1))
                    }
                }
                XYChart("Heart rate and other curves", layers, x = Axis(title = "minutes"), y2 = Axis(), height = 280.dp, yDecimals = 1,
                    note = "Left axis: heart rate. Right axis: the other curve you picked, in its real units (speed in km/h, elevation in m). Source: ${ser.src}.")
            }
            if (ser.hasGps) {
                Heading("Route map")
                Chips(listOf("Speed", "Heart rate", "Elevation"), routeCol) { routeCol = it }
                PlotCard {
                    val vals = when (routeCol) { "Heart rate" -> ser.hr; "Elevation" -> ser.alt; else -> DoubleArray(ser.speed.size) { ser.speed[it] * 3.6 } }
                    RouteMap("Route", ser.lat, ser.lon, vals, if (routeCol == "Speed") "Speed" else routeCol, tiles = ds.settings.mapTiles,
                        unit = when (routeCol) { "Heart rate" -> "bpm"; "Elevation" -> "m"; else -> "km/h" }, decimals = if (routeCol == "Speed") 1 else 0)
                }
            }
        }

        if (ser != null && ser.gct.count { !it.isNaN() } > 20) {
            PlotCard {
                val ix = ser.gct.indices.filter { !ser.gct[it].isNaN() }
                val fx = DoubleArray(ix.size) { ser.t[ix[it]] }
                XYChart("Running form", listOf(
                    Lines(fx, DoubleArray(ix.size) { ser.gct[ix[it]] }, pal.pal[0], 1.8f, false, "ground contact time (ms)"),
                    Lines(fx, DoubleArray(ix.size) { ser.vo[ix[it]] }, pal.pal[1], 1.8f, false, "vertical oscillation (cm)", 1),
                ), x = timeAxis(fx.first(), fx.last(), ds.clock, ctx.zone), y2 = Axis(), height = 250.dp, yDecimals = 0)
                Text("Average ground contact time ${fmtNum(mn(ser.gct), 0)} ms, vertical oscillation ${fmtNum(mn(ser.vo), 1)} cm, left/right balance ${fmtNum(mn(ser.gtb), 1)} % (left).", style = MaterialTheme.typography.bodySmall)
            }
        } else Note("Running form (ground contact time, vertical oscillation) is recorded by the watch for runs only; none for this workout.")
        // ---- pace zones (runs, from the watch database)
        PlotCard {
            val k = ds.parts.wk.firstOrNull { !sel.dbId.isNaN() && it.dbl("WORKOUT_ID") == sel.dbId }
            val tm = DoubleArray(5) { k?.dbl("RUN_PACE_ZONE${it + 1}_TIME") ?: Double.NaN }
            val lo = DoubleArray(5) { k?.dbl("RUN_PACE_ZONE${it + 1}_MIN") ?: Double.NaN }
            if (k == null || lo.any { it.isNaN() } || tm.filter { !it.isNaN() && it > 0 }.sum() <= 0) Empty("Pace zones come from the watch database and exist for runs only.") else {
                val hi = DoubleArray(5) { if (it < 4) lo[it + 1] else k.dbl("RUN_PACE_ZONE5_MAX") }
                fun pc(sec: Double) = if (sec.isNaN()) "?" else "%d:%02d".format((sec / 60).toInt(), Math.round(sec % 60).toInt())
                HBars("Time in pace zones (min)", (0 until 5).map { "Zone ${it + 1}: ${pc(lo[it])} to ${pc(hi[it])} /km" }, (0 until 5).map { maxOf(tm[it], 0.0) / 60.0 },
                    listOf(Color(0xFF60A5FA), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFFB923C), Color(0xFFF87171)),
                    (0 until 5).map { "Zone ${it + 1}: ${fmtNum(maxOf(tm[it], 0.0) / 60.0, 1)} min" })
            }
        }

        Grid(ctx.wide) {
            // ---- time in zone
            item {
                PlotCard {
                    val m = sel.m
                    if (m == null) Empty("No heart rate for this workout.") else XYChart("Time in zone (min)", (0 until 6).map { z ->
                        Bars(doubleArrayOf(z.toDouble()), doubleArrayOf(m.zoneMin[z]), ZCOL[z], null, 0.7)
                    }, x = categoryAxis(ZLAB), height = 260.dp, yDecimals = 0, note = "Zones as share of HRmax: <50, 50-60, 60-70, 70-80, 80-90, 90+ %.")
                }
            }
            // ---- pace per km
            item {
                PlotCard {
                    val s = ser
                    val sp = if (s == null || !s.hasGps) emptyList() else kmSplits(s.t, cumDistance(s))
                    if (sp.isEmpty()) Empty("Pace per km needs a GPS workout with speed.") else XYChart("Pace per km (min/km)", listOf(
                        Bars(DoubleArray(sp.size) { it + 1.0 }, sp.toDoubleArray(), pal.pal[0]), HRule(sp.average(), pal.pal[1])),
                        x = Axis(ticks = (1..sp.size).map { it.toDouble() }, fmt = { it.toInt().toString() }), height = 260.dp, note = "Dashed = average. Full kilometres only.")
                }
            }
        }

        }
        if (sec == "training") {
        // ---- sport volume and composition
        Heading("Sport volume and composition")
        Chips(listOf("Week", "Month"), spAgg) { spAgg = it }
        val key: (Workout) -> Int = { w -> if (spAgg == "Week") weekStart(w.day) else monthStart(w.day) }
        val per = remember(inR, spAgg) { inR.groupBy(key).toSortedMap() }
        Grid(ctx.wide) {
            item {
                PlotCard {
                    val xs = DoubleArray(per.size) { it.toDouble() }
                    var base = DoubleArray(per.size)
                    val layers = ArrayList<Layer>()
                    for (s in sports) {
                        val v = DoubleArray(per.size) { i -> per.values.elementAt(i).filter { it.sport == s }.sumOf { it.dur } }
                        layers.add(Bars(xs, v, sportCol(s), base.copyOf(), 0.75, s)); base = DoubleArray(per.size) { base[it] + v[it] }
                    }
                    if (spAgg == "Week") layers.add(HRule(150.0, pal.fg))
                    XYChart("Minutes per ${spAgg.lowercase()}", layers, x = categoryAxis(per.keys.map { if (spAgg == "Week") dayLabel(it) else monthLabel(it) }), height = 280.dp, yDecimals = 0,
                        note = "Dashed = WHO minimum of 150 min/week (workout minutes only).")
                }
            }
            item {
                PlotCard {
                    val xs = DoubleArray(per.size) { it.toDouble() }
                    val tot = DoubleArray(per.size) { i -> per.values.elementAt(i).sumOf { it.dur }.coerceAtLeast(1e-9) }
                    var base = DoubleArray(per.size)
                    val layers = ArrayList<Layer>()
                    for (s in sports) {
                        val v = DoubleArray(per.size) { i -> 100 * per.values.elementAt(i).filter { it.sport == s }.sumOf { it.dur } / tot[i] }
                        layers.add(Bars(xs, v, sportCol(s), base.copyOf(), 0.75, s)); base = DoubleArray(per.size) { base[it] + v[it] }
                    }
                    XYChart("Composition (% of workout time)", layers, x = categoryAxis(per.keys.map { if (spAgg == "Week") dayLabel(it) else monthLabel(it) }), height = 280.dp, yDecimals = 0)
                }
            }
            // ---- weekday
            item {
                PlotCard {
                    Chips(listOf("Sessions", "Minutes", "Load (TRIMP)"), dowMetric) { dowMetric = it }
                    val v = DoubleArray(7) { i -> inR.filter { isoDow(it.day) == i + 1 }.sumOf { when (dowMetric) { "Minutes" -> it.dur; "Load (TRIMP)" -> if (it.trimp.isNaN()) 0.0 else it.trimp; else -> 1.0 } } }
                    XYChart("Which weekday?", listOf(Bars(DoubleArray(7) { it.toDouble() }, v, pal.pal[2])), x = categoryAxis(DAYS), height = 240.dp, yDecimals = 0)
                }
            }
            // ---- start hour
            item {
                PlotCard {
                    val hrs = DoubleArray(24) { h -> inR.count { Instant.ofEpochSecond(it.start.toLong()).atZone(ctx.zone).hour == h }.toDouble() }
                    XYChart("Start time of day (sessions)", listOf(Bars(DoubleArray(24) { it.toDouble() }, hrs, pal.pal[4])),
                        x = Axis(ticks = listOf(0.0, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0), fmt = { "%02d".format(it.toInt()) }), height = 270.dp, yDecimals = 0)
                }
            }
            // ---- intensity distribution
            item {
                PlotCard {
                    val keys = per.keys.toList()
                    val s3 = keys.map { k -> val ws = per[k]!!.filter { !it.s3[0].isNaN() }; DoubleArray(3) { j -> ws.sumOf { it.s3[j] } } }
                    val tot = s3.map { it.sum().coerceAtLeast(1e-9) }
                    val x = DoubleArray(keys.size) { it.toDouble() }
                    val a = DoubleArray(keys.size) { 100 * s3[it][0] / tot[it] }; val b = DoubleArray(keys.size) { 100 * s3[it][1] / tot[it] }; val c = DoubleArray(keys.size) { 100 * s3[it][2] / tot[it] }
                    XYChart("Intensity distribution of workouts", listOf(
                        Bars(x, a, pal.pal[2], null, 0.75, "< 82 % HRmax"), Bars(x, b, pal.pal[5], a, 0.75, "82-87 %"), Bars(x, c, pal.pal[3], DoubleArray(keys.size) { a[it] + b[it] }, 0.75, "> 87 %"),
                    ), x = categoryAxis(keys.map { if (spAgg == "Week") dayLabel(it) else monthLabel(it) }), height = 260.dp, yDecimals = 0,
                        note = "Approximation of Seiler's 3-zone model; thresholds differ per person.")
                }
            }
        }

        // ---- training load model
        val loadAll = remember(ds) { loadSeries(ds) }
        PlotCard {
            val l = loadAll.filter { it.day >= ctx.firstDay }
            if (l.isEmpty()) Empty("No workouts with heart-rate data for a load model.") else {
                val x = DoubleArray(l.size) { l[it].day.toDouble() }
                XYChart("Training load (TRIMP)", listOf(
                    Bars(x, DoubleArray(l.size) { l[it].load }, pal.grid, null, 0.8, "daily TRIMP"),
                    Lines(x, DoubleArray(l.size) { l[it].ctl }, pal.pal[0], 2.5f, false, "fitness (28 d EWMA)"),
                    Lines(x, DoubleArray(l.size) { l[it].atl }, pal.pal[3], 2f, false, "fatigue (7 d EWMA)"),
                    Lines(x, DoubleArray(l.size) { l[it].ctl - l[it].atl }, pal.pal[2], 1.6f, true, "form (fitness - fatigue)"),
                ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 270.dp, yDecimals = 0)
            }
        }

        // ---- weekly training log with monotony, strain and acute:chronic ratio
        PlotCard {
            Text("Weekly training log", style = MaterialTheme.typography.titleSmall)
            val weeks = inR.groupBy { weekStart(it.day) }.toSortedMap(reverseOrder())
            val ldBy = loadAll.associateBy { it.day }
            SimpleTable(listOf("Week of", "Sessions", "Hours", "TRIMP", "Monotony", "Strain", "ACWR", "% > 87 %"),
                weeks.entries.take(40).map { (wk, l) ->
                    val tr = l.sumOf { if (it.trimp.isNaN()) 0.0 else it.trimp }
                    val dl = (0 until 7).mapNotNull { ldBy[wk + it]?.load }
                    val mo = if (dl.size < 7 || sdev(dl.toDoubleArray()) == 0.0) Double.NaN else dl.average() / sdev(dl.toDoubleArray())
                    val e = ldBy[wk + 6]; val ac = if (e != null && e.ctl > 0 && loadAll.indexOf(e) >= 28) e.atl / e.ctl else Double.NaN
                    val s3 = DoubleArray(3) { j -> l.filter { !it.s3[0].isNaN() }.sumOf { it.s3[j] } }
                    listOf(dayLabel(wk), l.size.toString(), fmtNum(l.sumOf { it.dur } / 60, 1), fmtNum(tr, 0), fmtNum(mo, 2), fmtNum(tr * mo, 0), fmtNum(ac, 2), fmtNum(100 * s3[2] / maxOf(s3.sum(), 1e-9), 0))
                },
                listOf(80, 70, 56, 60, 72, 56, 56, 66))
            Note("Monotony = mean / SD of the 7 daily loads (needs a full week), strain = TRIMP x monotony, ACWR = 7-day / 28-day EWMA (after 4 weeks of history).")
        }

        // ---- heart-rate recovery
        PlotCard {
            val hr = remember(ds) { hrrTable(ds) }.filter { it.start >= ctx.firstDay * 86400.0 - 86400 }
            if (hr.isEmpty()) Empty("Heart-rate recovery needs workouts of 8+ minutes at a decent intensity with heart-rate rows right after them.") else {
                val ix = DoubleArray(hr.size) { it.toDouble() }
                XYChart("Heart-rate recovery after workouts (bpm)", listOf(
                    Bars(ix, DoubleArray(hr.size) { hr[it].drop1 }, pal.pal[2], null, 0.7, "drop after 1 min"),
                    Dots(ix, DoubleArray(hr.size) { hr[it].drop2 }, pal.pal[1], 5f, "drop after 2 min"),
                ), x = categoryAxis(hr.map { dayLabel(ctx.ds.clock.day(it.start.toLong())) }), height = 250.dp, yDecimals = 0,
                    note = "Bigger drops mean faster recovery. Taken from the minute heart-rate rows, so values are approximate.")
            }
        }

        // ---- trends within one sport
        Heading("Trends within one sport")
        val sport = if (psSport in sports) psSport else sports.first()
        Chips(sports, sport) { psSport = it }
        Picker(WK_METRICS, psMetric) { psMetric = it }
        Chips(listOf("3", "5", "10"), psWin) { psWin = it }
        PlotCard {
            val ws = inR.filter { it.sport == sport }.sortedBy { it.start }.filter { !wkMetric(it, psMetric).isNaN() }
            if (ws.size < 3) Empty("Fewer than 3 sessions with this measure.") else {
                val x = DoubleArray(ws.size) { ws[it].day.toDouble() }; val y = DoubleArray(ws.size) { wkMetric(ws[it], psMetric) }
                val k = psWin.toInt(); val t = trendStats(x, y)
                val layers = buildList<Layer> {
                    add(Dots(x, y, pal.pal[0], 4f, "sessions")); add(Lines(x, rollFun(y, k, 2), pal.pal[1], 2.4f, false, "$k-session mean"))
                    if (!t.slope.isNaN()) add(Lines(doubleArrayOf(x.first(), x.last()), doubleArrayOf(t.icpt + t.slope * x.first(), t.icpt + t.slope * x.last()), pal.pal[2], 2f, true, "trend"))
                }
                XYChart(WK_METRICS.first { it.second == psMetric }.first + " - $sport", layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 270.dp)
                Text(if (t.slope.isNaN()) "Trend: needs 10+ sessions." else String.format(Locale.US, "Theil-Sen trend %+.2f per 30 days (n = %d, p = %s)", t.slope * 30, t.n, if (t.p.isNaN()) "-" else String.format(Locale.US, "%.3f", t.p)), style = MaterialTheme.typography.bodySmall)
            }
        }
        PlotCard {
            val ws = inR.filter { it.sport == sport }.sortedBy { it.start }
            val span = (ws.lastOrNull()?.day ?: 0) - (ws.firstOrNull()?.day ?: 0)
            val third = maxOf(1, ws.size / 3)
            Text("Statistics for $sport", style = MaterialTheme.typography.titleSmall)
            SimpleTable(listOf("Metric", "Sessions", "First third", "Last third", "Trend / month", "p", "Verdict"),
                WK_METRICS.mapNotNull { (lab, id) ->
                    val y = DoubleArray(ws.size) { wkMetric(ws[it], id) }
                    if (y.count { !it.isNaN() } < 2) null else {
                        val t = trendStats(DoubleArray(ws.size) { ws[it].day.toDouble() }, y)
                        listOf(lab, y.count { !it.isNaN() }.toString(), fmtNum(mn(y.copyOfRange(0, third)), 1), fmtNum(mn(y.copyOfRange(ws.size - third, ws.size)), 1),
                            if (t.slope.isNaN()) "-" else fmtNum(t.slope * 30, 2), if (t.p.isNaN()) "-" else String.format(Locale.US, "%.2g", t.p), trendVerdict(t, span.toDouble(), "neutral"))
                    }
                }, listOf(210, 66, 70, 70, 86, 50, 90))
        }
        Grid(ctx.wide) {
            item {
                PlotCard {
                    val ws = inR.filter { it.sport == sport && !wkMetric(it, psMetric).isNaN() }.sortedBy { it.start }
                    val g = ws.groupBy { monthStart(it.day) }.toSortedMap()
                    if (g.size < 1) Empty("Not enough sessions.") else XYChart("By month: " + WK_METRICS.first { it.second == psMetric }.first,
                        listOf(Boxes(DoubleArray(g.size) { it.toDouble() }, g.values.map { l -> boxStat(DoubleArray(l.size) { wkMetric(l[it], psMetric) }) }, pal.pal[0], 0.6)),
                        x = categoryAxis(g.keys.map { monthLabel(it) }), height = 250.dp)
                }
            }
            item {
                PlotCard {
                    val layers = ArrayList<Layer>(); val months = inR.map { monthStart(it.day) }.distinct().sorted()
                    for (sp in sports) {
                        val v = DoubleArray(months.size) { i -> mn(inR.filter { it.sport == sp && monthStart(it.day) == months[i] }.map { wkMetric(it, psMetric) }.toDoubleArray()) }
                        if (v.any { !it.isNaN() }) layers.add(Lines(DoubleArray(months.size) { it.toDouble() }, v, sportCol(sp), 2f, false, sp))
                    }
                    if (layers.isEmpty()) Empty("No data for this measure.") else XYChart("All sports, monthly mean: " + WK_METRICS.first { it.second == psMetric }.first, layers,
                        x = categoryAxis(months.map { monthLabel(it) }), height = 250.dp)
                }
            }
        }
        }
        if (sec == "workouts") Note("Map tiles under the route are queued; the route is drawn offline.")
    }
}
