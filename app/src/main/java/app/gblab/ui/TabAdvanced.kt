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
import app.gblab.core.NightSeries
import app.gblab.core.dbl
import app.gblab.core.ecgCurrent
import app.gblab.core.ecgDerivatives
import app.gblab.core.ecgLabel
import app.gblab.core.ecgList
import app.gblab.core.ecgStats
import app.gblab.core.hrvNightly
import app.gblab.core.inSleep
import app.gblab.core.md
import app.gblab.core.mn
import app.gblab.core.rollFun
import app.gblab.core.sdev
import app.gblab.core.sleepStats
import app.gblab.core.spoNights
import app.gblab.core.tempNightly
import app.gblab.core.tempRhythm
import app.gblab.core.tsec2
import app.gblab.core.zfun
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Bars
import app.gblab.ui.charts.Dots
import app.gblab.ui.charts.DivHeatmap
import app.gblab.ui.charts.HRule
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Ribbon
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.categoryAxis
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.timeAxis
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

private val GOOD = Color(0xFF34D399); private val BAD = Color(0xFFEF4444); private val NEUTRAL = Color(0xFF9CA3AF)

/** Values by day for [from]..[to]; missing days are NaN. */
private fun overDays(m: Map<Int, Double>, from: Int, to: Int): DoubleArray = DoubleArray(to - from + 1) { m[from + it] ?: Double.NaN }
private fun NightSeries?.asMap(): Map<Int, Double> = if (this == null) emptyMap() else days.indices.filter { !v[it].isNaN() }.associate { days[it] to v[it] }

/** HRV band of the previous 60 nights in log space (R: p_hrv). */
private fun hrvBand(l: DoubleArray): Triple<DoubleArray, DoubleArray, DoubleArray> {
    val base = DoubleArray(l.size) { Double.NaN }; val sd = DoubleArray(l.size) { Double.NaN }
    for (i in 1 until l.size) { val w = l.copyOfRange(max(0, i - 60), i).filter { !it.isNaN() }; if (w.size >= 14) { base[i] = w.average(); sd[i] = sdev(w.toDoubleArray()) } }
    return Triple(base, sd, rollFun(l, 7, 3))
}

// ------------------------------------------------------------------------------------------------ recovery
@Composable
fun HeartRecovery(ctx: Ctx) {
    val ds = ctx.ds; val pal = LocalPal.current
    val hrv = remember(ds) { hrvNightly(ds) }; val tmp = remember(ds) { tempNightly(ds) }; val ss = remember(ds) { sleepStats(ds) }
    val d0 = ds.daily.first().day; val d1 = ds.daily.last().day
    val from = max(ctx.firstDay, d1 - 89)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- recovery overview
        val rows = ArrayList<Pair<String, DoubleArray>>()
        fun add(name: String, z: DoubleArray) { val s = z.copyOfRange(from - d0, z.size); if (s.any { !it.isNaN() }) rows.add(name to s) }
        val hn = overDays(ds.daily.associate { it.day to it.hrNight }, d0, d1)
        add("Resting HR (low = good)", zfun(hn, 28, 1.0).map { -it }.toDoubleArray())
        add("Sleep duration", zfun(overDays(ds.daily.associate { it.day to it.asleepH }, d0, d1), 28, 0.5))
        if (hrv != null) add("HRV", zfun(overDays(hrv.asMap().mapValues { ln(it.value) }, d0, d1), 60, 0.05))
        if (tmp != null) add("Skin temperature (steady = good)", zfun(overDays(tmp.asMap(), d0, d1), 28, 0.1).map { -abs(it) }.toDoubleArray())
        add("Sleep score", zfun(overDays(ss.associate { it.day to it.score }, d0, d1), 28, 3.0))
        add("Breathing disturbance (low = good)", zfun(overDays(ss.associate { it.day to it.rdi }, d0, d1), 28, 0.5).map { -it }.toDoubleArray())
        add("Lowest SpO2", zfun(overDays(ss.associate { it.day to it.spoMin }, d0, d1), 28, 1.0))
        if (rows.size >= 2) PlotCard {
            DivHeatmap("Recovery overview (last ${d1 - from + 1} days)", (from..d1).map { dayLabel(it) }, rows.map { it.first }, rows.map { r -> DoubleArray(r.second.size) { r.second[it].coerceIn(-3.0, 3.0) } },
                note = "Each cell compares a night with your own previous 28 (HRV 60) nights in robust SD. Green = better than usual, red = worse, grey = no data.")
        }
        Grid(ctx.wide) {
            // ---- HRV
            if (hrv != null) item {
                PlotCard {
                    if (hrv == null) Empty("No HRV samples in this export.") else {
                        val keep = hrv.days.indices.filter { hrv.days[it] >= ctx.firstDay || true }
                        val l = DoubleArray(hrv.v.size) { if (hrv.v[it] > 0) ln(hrv.v[it]) else Double.NaN }
                        val (base, sd, roll) = hrvBand(l)
                        val ix = hrv.days.indices.filter { hrv.days[it] >= ctx.firstDay }
                        if (ix.size < 3) Empty("No HRV in the selected range.") else {
                            val x = DoubleArray(ix.size) { hrv.days[ix[it]].toDouble() }
                            val y = DoubleArray(ix.size) { hrv.v[ix[it]] }
                            val st = ix.map { i -> if (base[i].isNaN() || l[i].isNaN()) "none" else if (l[i] > base[i] + 0.75 * sd[i]) "high" else if (l[i] < base[i] - 0.75 * sd[i]) "low" else "in" }
                            fun pick(s: String) = ix.indices.filter { st[it] == s }
                            val layers = buildList<Layer> {
                                add(Ribbon(x, DoubleArray(ix.size) { exp(base[ix[it]] - 0.75 * sd[ix[it]]) }, DoubleArray(ix.size) { exp(base[ix[it]] + 0.75 * sd[ix[it]]) }, Color(0x389CA3AF), "usual range"))
                                add(Lines(x, DoubleArray(ix.size) { exp(roll[ix[it]]) }, pal.pal[1], 2.4f, false, "7-night mean"))
                                fun dots(k: List<Int>, c: Color, n: String?) { if (k.isNotEmpty()) add(Dots(DoubleArray(k.size) { x[k[it]] }, DoubleArray(k.size) { y[k[it]] }, c, 4f, n)) }
                                dots(pick("in") + pick("none"), NEUTRAL, null); dots(pick("high"), GOOD, "higher than usual"); dots(pick("low"), BAD, "lower than usual")
                            }
                            XYChart("HRV during sleep (ms)", layers, x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0,
                                note = "Nightly mean. Higher than your own usual range generally means well recovered; a drop for several nights is worth noticing. Compare only with yourself.")
                        }
                    }
                }
            }
            // ---- HRV variability
            if (hrv != null) item {
                PlotCard {
                    if (hrv == null) Empty("No HRV samples in this export.") else {
                        val cv = rollFun(hrv.v, 7, 5) { a -> 100.0 * sdev(a) / mn(a) }
                        val ix = hrv.days.indices.filter { hrv.days[it] >= ctx.firstDay && !cv[it].isNaN() }
                        if (ix.size < 3) Empty("Not enough nights for a variability trend.") else
                            XYChart("HRV variability over 7 nights (CV %)", listOf(Lines(DoubleArray(ix.size) { hrv.days[ix[it]].toDouble() }, DoubleArray(ix.size) { cv[ix[it]] }, pal.pal[4], 2.4f)),
                                x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 1, note = "A rising coefficient of variation can accompany a body under load; interpret with other signs.")
                    }
                }
            }
            // ---- skin temperature deviation
            if (tmp != null) item {
                PlotCard {
                    if (tmp == null) Empty("No skin-temperature samples in this export.") else {
                        val t = overDays(tmp.asMap(), tmp.days.first(), tmp.days.last())
                        val dev = DoubleArray(t.size) { Double.NaN }
                        for (i in 1 until t.size) { val w = t.copyOfRange(max(0, i - 28), i).filter { !it.isNaN() }; if (w.size >= 7 && !t[i].isNaN()) dev[i] = t[i] - md(w.toDoubleArray()) }
                        val ix = t.indices.filter { tmp.days.first() + it >= ctx.firstDay && !dev[it].isNaN() }
                        if (ix.size < 3) Empty("Not enough nights for a deviation.") else {
                            val x = DoubleArray(ix.size) { (tmp.days.first() + ix[it]).toDouble() }
                            XYChart("Skin temperature vs your usual (degrees C)", listOf(
                                Bars(x, DoubleArray(ix.size) { if (dev[ix[it]] >= 0) dev[ix[it]] else Double.NaN }, pal.pal[1], null, 0.75, "warmer"),
                                Bars(x, DoubleArray(ix.size) { if (dev[ix[it]] < 0) dev[ix[it]] else Double.NaN }, pal.pal[0], null, 0.75, "cooler"),
                            ), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 1,
                                note = "Nightly mean against the median of the previous 28 nights. A sustained rise of 0.5 degrees or more can come with illness, alcohol or a cycle phase.")
                        }
                    }
                }
            }
        }
        Note("Not a medical device. Wrist measurements are estimates.")
    }
}

// ------------------------------------------------------------------------------------------------ night breathing, ECG, emotions
@Composable
fun HeartExtras(ctx: Ctx) {
    val ds = ctx.ds; val pal = LocalPal.current
    val ss = remember(ds) { sleepStats(ds).filter { it.day >= ctx.firstDay } }
    var ecgSel by rememberSaveable { mutableStateOf("") }
    var deriv by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val hasSs = ss.any { !it.score.isNaN() || !it.breath.isNaN() || !it.rdi.isNaN() || !it.spoMin.isNaN() }
        if (hasSs) Heading("Sleep quality and breathing (from the watch)")
        if (hasSs) Grid(ctx.wide) {
            if (ss.any { !it.score.isNaN() }) item { PlotCard {
                val d = ss.filter { !it.score.isNaN() }
                if (d.isEmpty()) Empty("No sleep score.") else XYChart("Sleep score", listOf(Lines(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].score }, pal.pal[0], 2.2f), Dots(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].score }, pal.pal[0], 4f)),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 230.dp, yDecimals = 0)
            } }
            if (ss.any { !it.breath.isNaN() }) item { PlotCard {
                val d = ss.filter { !it.breath.isNaN() }
                if (d.isEmpty()) Empty("No breathing rate.") else XYChart("Breathing rate (per minute)", listOf(Lines(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].breath }, pal.pal[2], 2.2f), Dots(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].breath }, pal.pal[2], 4f)),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 230.dp, yDecimals = 1, note = "Typical resting range for adults is about 12 to 20.")
            } }
            if (ss.any { !it.rdi.isNaN() }) item { PlotCard {
                val d = ss.filter { !it.rdi.isNaN() }
                if (d.isEmpty()) Empty("No breathing-disturbance index.") else XYChart("Breathing disturbance index (RDI)", listOf(Bars(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].rdi }, pal.pal[4], null, 0.7), HRule(5.0, pal.pal[1]), HRule(15.0, pal.pal[3])),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 230.dp, yDecimals = 1, note = "Dashed lines at 5 and 15 events/hour are the usual mild and moderate thresholds for sleep studies; a watch cannot diagnose apnea.")
            } }
            if (ss.any { !it.spoMin.isNaN() }) item { PlotCard {
                val d = ss.filter { !it.spoMin.isNaN() }
                if (d.isEmpty()) Empty("No lowest-SpO2 values.") else XYChart("Lowest blood oxygen at night (%)", listOf(Lines(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].spoMin }, pal.pal[3], 2.2f), Dots(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].spoMin }, pal.pal[3], 4f), HRule(90.0, pal.pal[1])),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 230.dp, yDecimals = 0, note = "Wrist oximetry is noisy; single low values are common.")
            } }
        }

        // ---- apnea events
        if (ds.parts.apnea.isNotEmpty()) PlotCard {
            val ap = ds.parts.apnea
            if (ap.isEmpty()) Empty("No apnea events recorded in this export.") else {
                val byDay = ap.groupBy { ds.clock.day((tsec2(it.dbl("ts")) + 12 * 3600).toLong()) }.toSortedMap().filterKeys { it >= ctx.firstDay }
                if (byDay.isEmpty()) Empty("No apnea events in range.") else {
                    val x = DoubleArray(byDay.size) { byDay.keys.elementAt(it).toDouble() }
                    XYChart("Breathing-pause events per night", listOf(
                        Bars(x, DoubleArray(byDay.size) { byDay.values.elementAt(it).size.toDouble() }, pal.pal[4], null, 0.7, "events"),
                        Lines(x, DoubleArray(byDay.size) { byDay.values.elementAt(it).maxOf { r -> r.dbl("lv") } }, pal.pal[3], 2f, false, "worst level", 1),
                    ), x = Axis(fmt = { dayLabel(it.toInt()) }), y2 = Axis(min = 0.0, max = 3.2), height = 240.dp, yDecimals = 0, note = "Events detected by the watch; levels 1 to 3 from mild to severe.")
                }
            }
        }

        // ---- stress during sleep
        val st = ds.parts.stress
        val perDay = remember(ds, ctx.firstDay) {
            st.mapNotNull { s -> val i = inSleep(s.ts, ds.sleep.ses); if (i >= 0 && ds.sleep.ses[i].wakeDay >= ctx.firstDay) ds.sleep.ses[i].wakeDay to s.stress else null }
                .groupBy({ it.first }, { it.second }).toSortedMap().mapValues { it.value.average() }
        }
        if (perDay.isNotEmpty()) PlotCard {
            XYChart("Stress during sleep (mean score)", listOf(
                Lines(DoubleArray(perDay.size) { perDay.keys.elementAt(it).toDouble() }, perDay.values.toDoubleArray(), pal.pal[1], 2.2f),
                Dots(DoubleArray(perDay.size) { perDay.keys.elementAt(it).toDouble() }, perDay.values.toDoubleArray(), pal.pal[1], 4f)),
                x = Axis(fmt = { dayLabel(it.toInt()) }), height = 230.dp, yDecimals = 0, note = "Lower is calmer. Alcohol, late meals and illness often raise it.")
        }

        // ---- emotions
        val em = ds.parts.emo.filter { tsec2(it.dbl("ts")) >= ctx.firstDay * 86400.0 - 86400 }
        if (em.isNotEmpty()) PlotCard {
            run {
                val t = DoubleArray(em.size) { tsec2(em[it].dbl("ts")) }
                XYChart("Emotion estimate (valence and arousal)", listOf(
                    Dots(t, DoubleArray(em.size) { em[it].dbl("val") }, pal.pal[2], 3.5f, "valence (pleasant)"),
                    Dots(t, DoubleArray(em.size) { em[it].dbl("aro") }, pal.pal[3], 3.5f, "arousal (activation)"),
                ), x = timeAxis(t.min(), t.max(), ds.clock, ctx.zone), height = 250.dp, yDecimals = 0, note = "The watch's own estimate from heart rate and movement; entertainment value only.")
            }
        }

        // ---- ECG
        val recs = remember(ds) { ecgList(ds) }
        if (recs.isNotEmpty()) {
            Heading("ECG")
            val fmt = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.getDefault())
            val sel = recs.firstOrNull { it.id.toString() == ecgSel } ?: recs.first()
            Picker(recs.map { (java.time.Instant.ofEpochMilli(it.ts.toLong().let { v -> if (v > 100_000_000_000L) v else v * 1000 }).atZone(ctx.zone).format(fmt) + "   " + fmtNum(it.hr, 0) + " bpm   " + ecgLabel(it.type)) to it.id.toString() }, sel.id.toString()) { ecgSel = it }
            val cur = remember(ds, sel.id) { ecgCurrent(ds, sel) }
            if (cur == null) Empty("This recording has too few samples.") else {
                Text(ecgStats(cur), style = MaterialTheme.typography.bodySmall)
                Chips(listOf("Waveform", "With derivatives"), if (deriv) "With derivatives" else "Waveform") { deriv = it != "Waveform" }
                PlotCard {
                    XYChart("ECG (baseline corrected, scaled)", listOf(Lines(cur.t, cur.v, pal.pal[3], 1.1f, false, "ECG"), Dots(DoubleArray(cur.peaks.size) { cur.t[cur.peaks[it]] }, DoubleArray(cur.peaks.size) { cur.v[cur.peaks[it]] }, pal.fg, 3.5f, "beats")),
                        x = Axis(title = "seconds"), height = 240.dp, yDecimals = 1)
                }
                if (deriv) {
                    val dd = remember(cur) { ecgDerivatives(cur.v, cur.fs) }
                    listOf("1st derivative (slope)", "2nd derivative", "3rd derivative").forEachIndexed { i, nm ->
                        PlotCard { XYChart(nm, listOf(Lines(cur.t, dd[i], pal.pal[i % 5], 1f)), x = Axis(title = "seconds"), height = 180.dp, yDecimals = 1) }
                    }
                }
            }
        }
        Note("ECG and breathing values are informational and not a diagnosis.")
    }
}

// ------------------------------------------------------------------------------------------------ sleep: skin temperature, blood oxygen, latency
@Composable
fun SleepBreathing(ctx: Ctx) {
    val ds = ctx.ds; val pal = LocalPal.current
    val tr = remember(ds) { tempRhythm(ds) }.filter { it.day >= ctx.firstDay }
    val (spo, stage) = remember(ds) { spoNights(ds) }
    val ss = remember(ds) { sleepStats(ds).filter { it.day >= ctx.firstDay } }
    val spoR = spo.filter { it.day >= ctx.firstDay }

    Grid(ctx.wide) {
        if (tr.isNotEmpty()) item { PlotCard {
            if (tr.isEmpty()) Empty("Skin-temperature rhythm needs temperature samples during sleep (watch dependent).") else {
                val x = DoubleArray(tr.size) { tr[it].day.toDouble() }
                XYChart("Skin temperature during the night (degrees C)", listOf(
                    Ribbon(x, DoubleArray(tr.size) { tr[it].lo }, DoubleArray(tr.size) { tr[it].hi }, pal.pal[1].copy(alpha = .22f), "5th-95th percentile"),
                    Lines(x, DoubleArray(tr.size) { tr[it].mean }, pal.pal[1], 2.4f, false, "night mean"), Dots(x, DoubleArray(tr.size) { tr[it].mean }, pal.pal[1], 4f)),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 1, note = "Absolute readings drift with room and bedding; the pattern within a night and the trend matter.")
            }
        } }
        if (tr.any { !it.rise.isNaN() }) item { PlotCard {
            if (tr.none { !it.rise.isNaN() }) Empty("Needs temperature readings in the hour before and after falling asleep.") else {
                val x = DoubleArray(tr.size) { tr[it].day.toDouble() }
                XYChart("Temperature change at sleep onset and time of lowest point", listOf(
                    Bars(x, DoubleArray(tr.size) { tr[it].rise }, pal.pal[0], null, 0.7, "change after falling asleep (degrees C)"),
                    Lines(x, DoubleArray(tr.size) { tr[it].nadirH }, pal.pal[2], 2f, false, "lowest after (h)", 1)),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), y2 = Axis(), height = 250.dp, yDecimals = 1)
            }
        } }
        if (spoR.isNotEmpty()) item { PlotCard {
            if (spoR.isEmpty()) Empty("No blood-oxygen readings during sleep.") else {
                val x = DoubleArray(spoR.size) { spoR[it].day.toDouble() }
                XYChart("Blood oxygen during sleep (%)", listOf(
                    Lines(x, DoubleArray(spoR.size) { spoR[it].mean }, pal.pal[0], 2.2f, false, "mean"), Dots(x, DoubleArray(spoR.size) { spoR[it].min }, pal.pal[3], 4f, "lowest"),
                    HRule(94.0, pal.pal[1])), x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0, note = "Dashed line at 94 %.")
            }
        } }
        if (spoR.isNotEmpty()) item { PlotCard {
            if (spoR.isEmpty()) Empty("No blood-oxygen readings during sleep.") else {
                val x = DoubleArray(spoR.size) { spoR[it].day.toDouble() }
                XYChart("Share of the night below 94 % and below 90 % SpO2", listOf(
                    Bars(x, DoubleArray(spoR.size) { spoR[it].p94 }, pal.pal[1], null, 0.7, "below 94 %"), Bars(x, DoubleArray(spoR.size) { spoR[it].p90 }, pal.pal[3], null, 0.4, "below 90 %")),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 250.dp, yDecimals = 0)
            }
        } }
        if (stage.isNotEmpty()) item { PlotCard {
            val order = listOf("Awake", "Light", "Deep", "REM", "Unstaged").mapNotNull { n -> stage.firstOrNull { it.first == n } }
            if (order.isEmpty()) Empty("No blood-oxygen readings by sleep stage.") else
                XYChart("Mean blood oxygen by sleep stage (%)", order.mapIndexed { i, o -> Bars(doubleArrayOf(i.toDouble()), doubleArrayOf(o.second), app.gblab.ui.charts.STAGE_COL[o.first] ?: pal.pal[0], null, 0.6) },
                    x = categoryAxis(order.map { it.first }), y = Axis(min = 85.0, max = 100.0), height = 240.dp, yDecimals = 1)
        } }
        if (ss.any { !it.latency.isNaN() }) item { PlotCard {
            val d = ss.filter { !it.latency.isNaN() }
            if (d.isEmpty()) Empty("Time to fall asleep is only reported by some watches.") else
                XYChart("Time to fall asleep (minutes)", listOf(Bars(DoubleArray(d.size) { d[it].day.toDouble() }, DoubleArray(d.size) { d[it].latency }, pal.pal[4], null, 0.7), HRule(20.0, pal.pal[1])),
                    x = Axis(fmt = { dayLabel(it.toInt()) }), height = 240.dp, yDecimals = 0, note = "Dashed line at 20 minutes, a common upper end of normal.")
        } }
    }
}
