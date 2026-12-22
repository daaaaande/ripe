package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.gblab.core.monthFirstDay
import app.gblab.core.monthLastDay
import app.gblab.core.monthOf
import app.gblab.core.weekStart
import app.gblab.ui.charts.dayLabel
import app.gblab.ui.charts.fmtNum
import app.gblab.ui.charts.monthLabel
import app.gblab.core.mn

/** Weekly and monthly report: the period against the previous one as a spider web, with the main numbers. */
@Composable
fun ReportsTab(ctx: Ctx) {
    val ds = ctx.ds
    var kind by rememberSaveable { mutableStateOf("Week") }
    var pick by rememberSaveable { mutableStateOf("0") }
    val last = ds.daily.last().day; val first = ds.daily.first().day
    // (label, first day, last day of the period) newest first
    val periods: List<Triple<String, Int, Int>> =
        if (kind == "Week") generateSequence(weekStart(last)) { it - 7 }.takeWhile { it + 6 >= first }.take(26).map { Triple("${dayLabel(it)} - ${dayLabel(minOf(it + 6, last))}", it, minOf(it + 6, last)) }.toList()
        else generateSequence(monthOf(last)) { it - 1 }.takeWhile { monthLastDay(it) >= first }.take(24).map { Triple(monthLabel(monthFirstDay(it)), monthFirstDay(it), minOf(monthLastDay(it), last)) }.toList()
    val idx = pick.toIntOrNull()?.coerceIn(0, maxOf(periods.size - 1, 0)) ?: 0
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Chips(listOf("Week", "Month"), kind) { kind = it; pick = "0" }
        Picker(periods.mapIndexed { i, p -> p.first to i.toString() }, idx.toString()) { pick = it }
        if (periods.isEmpty()) { Empty("No data."); return@Column }
        val (name, f1, l1) = periods[idx]
        val prev = if (kind == "Week") Triple("previous week", f1 - 7, f1 - 1) else Triple("previous month", monthFirstDay(monthOf(f1) - 1), monthLastDay(monthOf(f1) - 1))
        val cur = ds.daily.filter { it.day in f1..l1 }
        PlotCard {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text("${cur.size} days with data   steps/day ${fmtNum(mn(DoubleArray(cur.size) { cur[it].steps.toDouble() }), 0)}   sleep ${fmtNum(mn(DoubleArray(cur.size) { cur[it].asleepH }), 1)} h   " +
                "resting HR ${fmtNum(mn(DoubleArray(cur.size) { cur[it].rhrDay }), 0)}   active min ${fmtNum(mn(DoubleArray(cur.size) { cur[it].mem.toDouble() }), 0)}", style = MaterialTheme.typography.bodySmall)
            RadarCard(ctx, f1, l1, prev.second, prev.third, if (kind == "Week") "this week" else name, prev.first)
        }
        Note("The written insights and the action plan come with the insights engine; the spider web and numbers above are the same measures as in the R reports.")
    }
}
