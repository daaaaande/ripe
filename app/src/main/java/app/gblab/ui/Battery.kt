package app.gblab.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.gblab.core.Dataset
import app.gblab.core.battDrainPerDay
import app.gblab.core.battSeries
import app.gblab.core.energySim
import app.gblab.ui.charts.Axis
import app.gblab.ui.charts.Layer
import app.gblab.ui.charts.Lines
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Ribbon
import app.gblab.ui.charts.Spans
import app.gblab.ui.charts.XYChart
import app.gblab.ui.charts.timeAxis
import java.time.ZoneId
import java.util.Locale

/** R: p_batt + batt_txt. Charge level of the watch over time, one line per database file, plus an estimate of days per charge. */
@Composable
fun BatteryCard(ds: Dataset) {
    val pal = LocalPal.current
    val series = remember(ds) { battSeries(ds.parts) }
    PlotCard {
        if (series.isEmpty()) Empty("No battery readings in this export (the BATTERY_LEVEL table is empty).") else {
            val t0 = series.minOf { it.ts.first() }; val t1 = series.maxOf { it.ts.last() }
            val layers = series.mapIndexed { i, b ->
                val stride = maxOf(1, b.ts.size / 6000)
                val idx = b.ts.indices.filter { it % stride == 0 }
                Lines(DoubleArray(idx.size) { b.ts[idx[it]] }, DoubleArray(idx.size) { b.lvl[idx[it]] }, pal.pal[i % pal.pal.size], 1.8f, false, b.name, 0, true)
            }
            XYChart("Watch battery (%)", layers, x = timeAxis(t0, t1, ds.clock, ZoneId.of(ds.settings.tz)), y = Axis(min = 0.0, max = 100.0), height = 240.dp, yDecimals = 0,
                note = "Steps drop on discharge and jump at charging.")
            for (b in series) {
                val d = battDrainPerDay(b)
                Text(
                    if (d == null) "${b.name}: not enough discharge data for an estimate."
                    else String.format(Locale.US, "%s: about %.1f %% per day, so roughly %.1f days per charge.", b.name, d, 100.0 / d),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** R: p_home_energy. Orientation model of an "energy reserve" (not a validated measure). */
@Composable
fun EnergyCard(ctx: Ctx, day: Int) {
    val pal = LocalPal.current; val ds = ctx.ds
    var win by rememberSaveable { mutableStateOf("3 days") }
    val n = if (win == "1 day") 1 else 3
    val sim = remember(ds, day, n) { energySim(ds, day - n + 1, day) }
    Chips(listOf("1 day", "3 days"), win) { win = it }
    if (sim == null) { Empty("Not enough minute data for this day."); return }
    val t0 = sim.t.first(); val t1 = sim.t.last()
    val sess = ds.sleep.ses.filter { it.end >= t0 && it.start <= t1 }
    val layers = buildList<Layer> {
        if (sess.isNotEmpty()) add(Spans(DoubleArray(sess.size) { sess[it].start }, DoubleArray(sess.size) { sess[it].end }, pal.pal[0].copy(alpha = .15f), "Sleep"))
        add(Ribbon(sim.t, DoubleArray(sim.t.size), sim.level, pal.pal[2].copy(alpha = .22f)))
        add(Lines(sim.t, sim.level, pal.pal[2], 2.2f, false, "Energy reserve"))
    }
    XYChart("Energy reserve (0-100)", layers, x = timeAxis(t0, t1, ds.clock, ctx.zone), y = Axis(min = 0.0, max = 100.0), height = 250.dp, yDecimals = 0,
        note = String.format(Locale.US, "Now %.0f.  Charged +%.0f (sleep), drained -%.0f (baseline, effort, stress). The model warms up over the previous days; it is an orientation tool of my own, not a validated measure.", sim.level.last(), sim.charged, sim.drained))
}
