package app.gblab.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gblab.core.Daily
import app.gblab.core.Dataset
import app.gblab.core.Minute
import java.time.ZoneId
import kotlin.math.max

/** What every tab needs: the dataset, the layout class and the chosen date range (days = 0 means everything). */
class Ctx(val ds: Dataset, val wide: Boolean, val days: Int) {
    val lastDay: Int = ds.daily.last().day
    val firstDay: Int = if (days <= 0) ds.daily.first().day else max(ds.daily.first().day, lastDay - days + 1)
    val daily: List<Daily> = ds.daily.filter { it.day >= firstDay }
    val full: List<Daily> = daily.filter { !it.partial }.ifEmpty { daily }
    val minutes: List<Minute> by lazy { ds.minutes.filter { it.day >= firstDay } }
    val zone: ZoneId = ZoneId.of(ds.settings.tz)
}

fun List<Daily>.xs(): DoubleArray = DoubleArray(size) { this[it].day.toDouble() }
fun List<Daily>.ys(sel: (Daily) -> Double): DoubleArray = DoubleArray(size) { sel(this[it]) }

class GridScope { val items = ArrayList<@Composable () -> Unit>(); fun item(c: @Composable () -> Unit) { items.add(c) } }

/** Two cards per row on tablets, one on phones. */
@Composable
fun Grid(wide: Boolean, cols: Int = 2, content: GridScope.() -> Unit) {
    val items = GridScope().apply(content).items
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (wide) {
            items.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { c -> Box(Modifier.weight(1f)) { c() } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else items.forEach { c -> c() }
    }
}

@Composable
fun PlotCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
fun Chips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(o) }) }
    }
}

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)

@Composable
fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .65f))

@Composable
fun Empty(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground.copy(alpha = .6f), modifier = Modifier.padding(12.dp))

/** Drop-down list: shows the selected label, opens a menu of [options] (label to id). */
@Composable
fun Picker(options: List<Pair<String, String>>, selectedId: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(options.firstOrNull { it.second == selectedId }?.first ?: "choose", maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, id) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onSelect(id) }) }
        }
    }
}

/** Horizontally scrollable table with fixed column widths (dp). */
@Composable
fun SimpleTable(headers: List<String>, rows: List<List<String>>, widths: List<Int>) {
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Row { headers.forEachIndexed { i, h -> Text(h, Modifier.width(widths[i].dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1) } }
        rows.forEach { r -> Row { r.forEachIndexed { i, cell -> Text(cell, Modifier.width(widths[i].dp), style = MaterialTheme.typography.bodySmall, maxLines = 1) } } }
    }
}

/** Several chips that can be switched on and off independently. */
@Composable
fun MultiChips(options: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o in selected, onClick = { onToggle(o) }, label = { Text(o) }) }
    }
}
