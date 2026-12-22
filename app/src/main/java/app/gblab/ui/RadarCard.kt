package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gblab.core.radarCalc
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.Radar
import app.gblab.ui.charts.RadarSeries
import app.gblab.ui.charts.fmtNum
import kotlin.math.abs

private val GREY = Color(0xFF9CA3AF); private val ORANGE = Color(0xFFF97316); private val GREEN = Color(0xFF22C55E)

/** Spider web of one period against the one before, plus a plain list of what moved most. */
@Composable
fun RadarCard(ctx: Ctx, f1: Int, l1: Int, f0: Int, l0: Int, curName: String, baseName: String) {
    val pal = LocalPal.current; val ds = ctx.ds
    val ax = remember(ds, f1, l1, f0, l0) { radarCalc(ds.daily, f1, l1, f0, l0) }
    if (ax.size < 3) { Empty("Needs data in both periods for at least three measures."); return }
    Grid(ctx.wide) {
        item {
            Radar("", ax.map { mapOf("Sleep duration" to "Sleep", "Sleep efficiency" to "Effi-\nciency", "Sleep regularity" to "Regu-\nlarity", "Active minutes" to "Active\nmin", "Resting heart rate" to "Rest\nHR")[it.label] ?: it.label }, listOf(
                RadarSeries(baseName, DoubleArray(ax.size) { 1.0 }, GREY, fill = true),
                RadarSeries("all data", DoubleArray(ax.size) { ax[it].allScore }, GREEN, dash = true),
                RadarSeries(curName, DoubleArray(ax.size) { ax[it].score }, ORANGE, fill = true),
            ), ringLabel = baseName, note = "Every axis is scaled so that $baseName is the grey ring; outside the ring is better, inside is worse. Dotted = your all-data average.")
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("What moved most", style = MaterialTheme.typography.titleSmall, color = pal.fg)
                ax.sortedByDescending { abs(it.score - 1) }.forEach { a ->
                    val better = a.score > 1.02; val worse = a.score < 0.98
                    Text("${a.label}: ${fmtNum(a.cur, a.dig)} vs ${fmtNum(a.base, a.dig)} ${a.unit}  -  " + (if (better) "better" else if (worse) "worse" else "about the same"),
                        style = MaterialTheme.typography.bodySmall, color = if (better) pal.pal[2] else if (worse) pal.pal[3] else pal.fg)
                }
            }
        }
    }
}
