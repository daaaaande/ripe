package app.gblab.ui

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gblab.Jump
import app.gblab.core.Cls
import app.gblab.core.dayX
import app.gblab.core.Daily
import app.gblab.core.hourStats
import app.gblab.core.monthFirstDay
import app.gblab.core.monthLastDay
import app.gblab.core.monthOf
import app.gblab.core.radarCalc
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Boxes
import app.gblab.ui.charts.DayStrips
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Radar
import app.gblab.ui.charts.RadarSeries
import app.gblab.ui.charts.Avocado
import app.gblab.ui.charts.Toast
import app.gblab.ui.charts.STAGE_COL
import app.gblab.ui.charts.Spark
import app.gblab.ui.charts.ZCOL
import app.gblab.ui.charts.Spans
import app.gblab.ui.charts.StripDay
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.dowLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.hm
import app.gblab.ui.charts.monthLabel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** A metric tile: coloured title, big value, change against the previous week and a 14-day trend line. */
@Composable
private fun MetricTile(
    title: String, color: Color, value: String, unit: String, delta: Double, better: String, series: DoubleArray,
    onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    val pal = LocalPal.current
    Card(modifier.clickable { onClick() }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(8.dp)) { drawCircle(color) }
                Text(title, style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                if (unit.isNotEmpty()) Text(unit, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 4.dp))
            }
            if (delta.isNaN()) Text(" ", style = MaterialTheme.typography.labelSmall) else {
                val good = if (better == "up") delta > 0 else if (better == "down") delta < 0 else null
                val c = if (abs(delta) < 1.0 || good == null) pal.fg.copy(alpha = .6f) else if (good) Color(0xFF34D399) else Color(0xFFEF4444)
                Text((if (delta >= 0) "\u25B2 " else "\u25BC ") + String.format(Locale.US, "%.0f%%", abs(delta)) + " vs last week", style = MaterialTheme.typography.labelSmall, color = c)
            }
            Spark(series, color, Modifier.fillMaxWidth().height(42.dp))
        }
    }
}

/** When the last heart-rate reading of the day arrived, and the longest hole between two readings. */
@Composable
private fun LastReadingCard(ctx: Ctx, day: Int, onClick: () -> Unit) {
    val ds = ctx.ds
    val t = remember(ds, day) { ds.minutes.filter { it.day == day && !it.hr.isNaN() }.map { it.t } }
    if (t.isEmpty()) return
    fun dur(sec: Long) = (sec / 60).let { if (it < 60) "$it min" else if (it < 2880) "${it / 60} h ${it % 60} min" else "${it / 1440} days" }
    fun clock(x: Long) = ds.clock.minuteOfDay(x).let { "%02d:%02d".format(it / 60, it % 60) }
    val gap = (1 until t.size).maxByOrNull { t[it] - t[it - 1] }
    val ago = System.currentTimeMillis() / 1000 - t.last()
    PlotCard(Modifier.fillMaxWidth().clickable { onClick() }) {
        Text("Last reading", style = MaterialTheme.typography.labelMedium)
        Text(clock(t.last()) + if (day == ds.daily.last().day) "  (${dur(maxOf(ago, 0L))} ago)" else "", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        if (gap != null) Text("Longest gap: ${dur(t[gap] - t[gap - 1])} (${clock(t[gap - 1])} to ${clock(t[gap])})", style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayTab(ctx: Ctx, sec: String, pickedIn: Int, onPick: (Int) -> Unit, onJump: (Jump) -> Unit) {
    val ds = ctx.ds; val s = ds.settings; val pal = LocalPal.current
    val completeDays = ds.daily.filter { !it.partial }.ifEmpty { ds.daily }
    val picked = if (pickedIn in ds.daily.first().day..ds.daily.last().day) pickedIn else ds.daily.last().day
    var tlWin by rememberSaveable { mutableStateOf("14 days") }
    var tlHr by rememberSaveable { mutableStateOf(true) }
    var boxWin by rememberSaveable { mutableStateOf("30 days") }
    val d = ds.daily.firstOrNull { it.day == picked }
    val xAll = remember(ds) { dayX(ds) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- date title, tap for a calendar
        var calendar by remember { mutableStateOf(false) }
        if (sec == "overview") TextButton(onClick = { calendar = true }) {
            Text(LocalDate.ofEpochDay(picked.toLong()).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())), style = MaterialTheme.typography.titleLarge)
        }
        if (calendar) {
            val state = rememberDatePickerState(initialSelectedDateMillis = picked * 86_400_000L)
            DatePickerDialog(onDismissRequest = { calendar = false }, confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { onPick((it / 86_400_000L).toInt().coerceIn(ds.daily.first().day, ds.daily.last().day)) }; calendar = false }) { Text("Show") }
            }) { DatePicker(state) }
        }

        // ---- rings
        val n = 14
        val end = if (picked > ds.daily.last().day - n) ds.daily.last().day else picked
        val rd = ds.daily.filter { it.day <= end }.takeLast(n)
        if (sec == "overview" && rd.isNotEmpty()) PlotCard {
            Text("Avocados: your goals per day", style = MaterialTheme.typography.titleSmall)
            fun fr(x: Daily) = listOf(x.steps / s.stepsGoal.toDouble(), x.mem / s.actGoal.toDouble(), x.asleepH / s.need)
            val perfect = rd.map { x -> fr(x).all { !it.isNaN() && it >= 1.0 } }
            var streak = 0; for (j in perfect.indices.reversed()) { if (perfect[j]) streak++ else break }
            val row = remember(rd.last().day) { LazyListState(rd.size - 1) }
            LazyRow(Modifier.fillMaxWidth(), state = row, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rd.size) { i ->
                    val x = rd[i]
                    val f = fr(x).filter { !it.isNaN() }.map { minOf(it, 1.0) }
                    val shape = RoundedCornerShape(10.dp)
                    Column(Modifier.width(if (ctx.wide) 104.dp else 80.dp).clickable { onPick(x.day) }.then(if (x.day == picked) Modifier.border(1.5.dp, pal.pal[1], shape) else Modifier).padding(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (x.day == ds.daily.last().day) "today" else dowLabel(x.day).take(2) + " " + dayLabel(x.day).substringBefore(' '), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        Avocado(if (f.isEmpty()) 0.0 else f.average(), perfect[i], Modifier.fillMaxWidth().aspectRatio(64f / 80f))
                    }
                }
            }
            if (streak >= 3) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Toast(64.dp); Text("Avocado toast! $streak perfect days in a row.", style = MaterialTheme.typography.titleSmall)
            }
            fun hit(f: (Daily) -> Boolean): Int = rd.count(f)
            Text("Steps goal on ${hit { it.steps >= s.stepsGoal }} of ${rd.size} days, active-minutes goal on ${hit { it.mem >= s.actGoal }}, sleep need on ${hit { !it.asleepH.isNaN() && it.asleepH >= s.need }}." +
                (if (perfect.any { it }) "   Perfect days: ${perfect.count { it }}" + (if (streak >= 2) "  (streak $streak)" else "") else ""), style = MaterialTheme.typography.bodySmall)
        }

        // ---- tiles for the picked day
        if (sec == "overview" && d != null) {
            val row = if (ctx.wide) 4 else 2
            val win = ds.daily.filter { it.day <= picked }.takeLast(14)
            class T(val title: String, val color: Color, val sel: (Daily) -> Double, val unit: String, val dig: Int, val better: String, val to: Jump, val fmt: ((Double) -> String)? = null)
            val watch = ds.workouts.filter { !it.vo2w.isNaN() && it.day <= picked }.sortedBy { it.start }
            val tiles = listOf(
                T("Steps", pal.pal[2], { it.steps.toDouble() }, "", 0, "up", Jump("activity", "Daily activity")),
                T("Sleep", pal.pal[0], { it.asleepH }, "h", 1, "up", Jump("sleep", "Nights", picked), { hm(it) }),
                T("Sleeping HR", pal.pal[4], { it.hrNight }, "bpm", 0, "down", Jump("heart", "Heart rate")),
                T("Active minutes", pal.pal[1], { it.mem.toDouble() }, "min", 0, "up", Jump("activity", "Daily activity")),
                T("Resting HR", pal.pal[3], { it.rhrDay }, "bpm", 0, "down", Jump("heart", "Heart rate")),
                T("Median HR", pal.pal[5], { it.hrMed }, "bpm", 0, "neutral", Jump("heart", "Heart rate")),
                T(if (watch.size >= 2) "VO2max (watch)" else "VO2max (estimate)", pal.pal[2], { it.vo2 }, "ml/kg/min", 1, "up", Jump("activity", "Daily activity")),
            )
            fun mean(l: List<Double>): Double { val v = l.filter { !it.isNaN() }; return if (v.size >= 3) v.average() else Double.NaN }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(row).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        r.forEach { x ->
                            val isVo2 = x.title.startsWith("VO2max") && watch.size >= 2
                            val series = if (isVo2) DoubleArray(minOf(watch.size, 14)) { watch.takeLast(14)[it].vo2w } else DoubleArray(win.size) { x.sel(win[it]) }
                            val last = if (isVo2) watch.last().vo2w else x.sel(d)
                            // compare finished days only
                            val done = if (isVo2) series.toList() else ds.daily.filter { it.day <= picked && !(it.partial && it.day == ds.daily.last().day) }.takeLast(14).map(x.sel)
                            val cur = mean(done.takeLast(7)); val prev = mean(done.dropLast(7).takeLast(7))
                            val delta = if (cur.isNaN() || prev.isNaN() || prev == 0.0) Double.NaN else 100 * (cur - prev) / abs(prev)
                            MetricTile(x.title, x.color, if (last.isNaN()) "-" else (x.fmt?.invoke(last) ?: fmtNum(last, x.dig)), if (last.isNaN()) "" else x.unit, delta, x.better, series, { onJump(x.to) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (sec == "overview") LastReadingCard(ctx, picked) { onJump(Jump("settings", "")) }

        Grid(ctx.wide) {
            if (sec == "overview") item { PlotCard { Text("Energy reserve", style = MaterialTheme.typography.titleSmall); EnergyCard(ctx, picked) } }
            if (sec == "overview") item { PlotCard { CumulativeCard(ctx, xAll, "steps", "Steps") } }
            if (sec == "overview") item { PlotCard { CumulativeCard(ctx, xAll, "mem", "Active minutes") } }
            if (sec == "overview") item { PlotCard { CumulativeCard(ctx, xAll, "sport_min", "Workout minutes") } }
            // ---- heart rate by hour on the picked day
            if (sec == "day") item {
                PlotCard {
                    val hs = remember(ds, picked) { hourStats(ds.minutes, picked) }
                    if (hs.isEmpty()) Empty("No heart rate on this day.") else {
                        val aw = hs.filter { !it.asleep }; val sl = hs.filter { it.asleep }
                        fun bars(z: List<app.gblab.core.HourStat>, c: Color, name: String): Layer =
                            Bars(DoubleArray(z.size) { z[it].h.toDouble() }, DoubleArray(z.size) { max(z[it].hi - z[it].lo, 1.0) }, c, DoubleArray(z.size) { z[it].lo }, 0.62, name)
                        val layers = buildList<Layer> {
                            if (aw.isNotEmpty()) add(bars(aw, pal.pal[3], "Awake"))
                            if (sl.isNotEmpty()) add(bars(sl, pal.pal[0], "Asleep"))
                            add(Dots(DoubleArray(hs.size) { hs[it].h.toDouble() }, DoubleArray(hs.size) { hs[it].med }, pal.fg, 3f, "median"))
                        }
                        XYChart("Heart rate by hour", layers, x = Axis(min = -0.6, max = 23.6, ticks = listOf(0.0, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0), fmt = { "%02d:00".format(it.toInt()) }),
                            y = Axis(), height = 250.dp, yDecimals = 0, note = "Bar = lowest to highest heart rate in that hour, dot = median. Blue = mostly asleep.")
                    }
                }
            }
            // ---- heart rate on the picked day
            if (sec == "day") item {
                PlotCard {
                    val m = remember(ds, picked) { ds.minutes.filter { it.day == picked && !it.hr.isNaN() } }
                    if (m.isEmpty()) Empty("No heart rate on this day.") else {
                        val dayStart = m.first().t - ds.clock.minuteOfDay(m.first().t) * 60L
                        val sess = ds.sleep.ses.filter { it.end > dayStart && it.start < dayStart + 86400 }
                        val layers = buildList<Layer> {
                            if (sess.isNotEmpty()) add(Spans(DoubleArray(sess.size) { max(0.0, (sess[it].start - dayStart) / 3600.0) }, DoubleArray(sess.size) { minOf(24.0, (sess[it].end - dayStart) / 3600.0) }, pal.pal[0].copy(alpha = .16f), "Sleep"))
                            add(Lines(DoubleArray(m.size) { ds.clock.minuteOfDay(m[it].t) / 60.0 }, DoubleArray(m.size) { m[it].hr }, pal.pal[0], 1.4f, false, "HR"))
                            add(HRule(ds.hrMax, pal.pal[3]))
                        }
                        XYChart("Heart rate on this day", layers, x = Axis(min = 0.0, max = 24.0, ticks = listOf(0.0, 3.0, 6.0, 9.0, 12.0, 15.0, 18.0, 21.0, 24.0), fmt = { "%02d:00".format(it.toInt()) }), height = 250.dp, yDecimals = 0, note = "Shaded = detected sleep, dashed = HRmax estimate.")
                    }
                }
            }
            // ---- heart rate day by day
            if (sec == "day") item {
                PlotCard {
                    Chips(listOf("7 days", "30 days", "Whole range"), boxWin) { boxWin = it }
                    val span = when (boxWin) { "7 days" -> 7; "30 days" -> 30; else -> 0 }
                    val from = if (span == 0) ds.daily.first().day else max(ds.daily.first().day, ds.daily.last().day - span + 1)
                    val spanDays = ds.daily.last().day - from + 1
                    val bx = remember(ds, from) { app.gblab.ui.boxesBy(ds.minutes.filter { it.day >= from }, spanDays) { it.hr } }
                    if (bx.first.isEmpty()) Empty("No heart rate in range.") else {
                        val labels = bx.first.map { dayLabel(it) }
                        XYChart("Heart rate, day by day", listOf(Boxes(DoubleArray(labels.size) { it.toDouble() }, bx.second, pal.pal[0])), x = categoryAxis(labels), height = 250.dp, yDecimals = 0,
                            note = if (spanDays > 35) "Grouped by week." else null)
                    }
                }
            }
            // ---- daily totals
            if (sec == "day") item {
                PlotCard {
                    val dd = ctx.full.takeLast(30)
                    val rows = remember(ds, ctx.firstDay) {
                        dd.map { x ->
                            val ms = ds.minutes.filter { it.day == x.day }
                            val sleep = ms.count { it.sidx >= 0 } / 60.0
                            val walk = ms.count { it.sidx < 0 && it.stepsM > 0 } / 60.0
                            Triple(sleep, walk, max(0.0, ms.size / 60.0 - sleep - walk))
                        }
                    }
                    val x = DoubleArray(dd.size) { it.toDouble() }
                    val b1 = DoubleArray(dd.size) { rows[it].first }; val b2 = DoubleArray(dd.size) { rows[it].second }
                    XYChart("Daily totals: sleep, walking, idle (h)", listOf(
                        Bars(x, b1, pal.pal[0], null, 0.7, "Asleep"),
                        Bars(x, b2, pal.pal[2], b1, 0.7, "Walking / moving"),
                        Bars(x, DoubleArray(dd.size) { rows[it].third }, pal.idle, DoubleArray(dd.size) { b1[it] + b2[it] }, 0.7, "Idle awake"),
                    ), x = categoryAxis(dd.map { dayLabel(it.day) }), height = 240.dp, note = "Workouts are not separated yet (they arrive with the workout import).")
                }
            }
        }

        // ---- days at a glance
        if (sec == "day") PlotCard {
            Text("Your days at a glance", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chips(listOf("14 days", "31 days", "90 days", "All"), tlWin) { tlWin = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Switch(checked = tlHr, onCheckedChange = { tlHr = it }); Text("Heart rate line") }
            val from = when (tlWin) { "14 days" -> 14; "31 days" -> 31; "90 days" -> 90; else -> 0 }
            val first = if (from == 0) ds.daily.first().day else max(ds.daily.first().day, ds.daily.last().day - from + 1)
            val strips = remember(ds, first) {
                val wks = ds.workouts.filter { it.day >= first - 1 }
                ds.minutes.filter { it.day >= first }.groupBy { it.day }.toSortedMap().map { (day, ms) ->
                    val cats = ByteArray(1440); val hr = DoubleArray(1440) { Double.NaN }
                    for (m in ms) {
                        val k = ds.clock.minuteOfDay(m.t).coerceIn(0, 1439)
                        cats[k] = when {
                            m.sidx >= 0 -> when (m.stage) { "Deep" -> 4; "Light" -> 5; "REM" -> 6; "Awake" -> 3; else -> 7 }
                            wks.any { m.t >= it.start && m.t < it.start + it.dur * 60 } -> {
                                val fz = if (m.hr.isNaN()) 0.0 else m.hr / ds.hrMax
                                10 + (if (fz < .5) 0 else if (fz < .6) 1 else if (fz < .7) 2 else if (fz < .8) 3 else if (fz < .9) 4 else 5)
                            }
                            m.cls == Cls.BOUT -> 2
                            m.stepsM > 0 -> 1
                            else -> 0
                        }.toByte()
                        hr[k] = m.hr
                    }
                    StripDay(day, cats, hr)
                }
            }
            val colors = (0..5).associate { 10 + it to ZCOL[it] } + mapOf(1 to pal.pal[2].copy(alpha = .55f), 2 to pal.pal[2], 3 to STAGE_COL["Awake"]!!, 4 to STAGE_COL["Deep"]!!, 5 to STAGE_COL["Light"]!!, 6 to STAGE_COL["REM"]!!, 7 to STAGE_COL["Unstaged"]!!)
            DayStrips("", strips, colors, tlHr, listOf("Idle" to pal.idle, "Walking bout" to pal.pal[2], "Workout Z1" to ZCOL[1], "Z2" to ZCOL[2], "Z3" to ZCOL[3], "Z4" to ZCOL[4], "Z5" to ZCOL[5], "Other movement" to pal.pal[2].copy(alpha = .45f), "Deep" to STAGE_COL["Deep"]!!, "Light" to STAGE_COL["Light"]!!, "REM" to STAGE_COL["REM"]!!, "Awake in bed" to STAGE_COL["Awake"]!!), onDay = { onPick(it) })
            Note("One column per day, midnight at the top. Workouts are coloured by heart-rate zone (Z1 to Z5 as share of HRmax). Tap a day to show it above.")
        }

        // ---- this month vs last month
        val months = ds.daily.map { monthOf(it.day) }.distinct().sortedDescending()
        var mSel by rememberSaveable { mutableIntStateOf(months.first()) }
        if (mSel !in months) mSel = months.first()
        if (sec == "overview") PlotCard {
            Text("This month vs last month", style = MaterialTheme.typography.titleSmall)
            Chips(months.take(12).map { monthLabel(monthFirstDay(it)) }, monthLabel(monthFirstDay(mSel))) { lab -> mSel = months.first { monthLabel(monthFirstDay(it)) == lab } }
            val f1 = monthFirstDay(mSel); val l1 = minOf(monthLastDay(mSel), ds.daily.last().day)
            RadarCard(ctx, f1, l1, monthFirstDay(mSel - 1), monthLastDay(mSel - 1), monthLabel(f1), monthLabel(monthFirstDay(mSel - 1)))
        }
    }
}
