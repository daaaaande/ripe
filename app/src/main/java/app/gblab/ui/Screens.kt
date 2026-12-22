package app.gblab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.gblab.DbInfo
import app.gblab.core.Daily
import app.gblab.core.Dataset
import app.gblab.core.Settings
import app.gblab.ui.charts.BarChart
import app.gblab.ui.charts.fmtNum
import android.net.Uri
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(
    ds: Dataset?, s: Settings, note: String, fitFiles: Int, dbs: List<DbInfo>, folder: String?, refreshing: Boolean, lastImport: Long,
    onChange: (Settings) -> Unit, onFiles: () -> Unit, onFolder: () -> Unit, onRefresh: () -> Unit, onForget: () -> Unit, onClearFits: () -> Unit, onRemoveDb: (String) -> Unit, onWelcome: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Data", style = MaterialTheme.typography.titleLarge)
        Text("Pick the folder where your Gadgetbridge exports and workout (.fit) files are. Databases, zip archives and .fit files are found automatically, " +
            "subfolders included. Importing only adds: the same file twice is stored once, and a database whose period is covered by newer ones is skipped.", style = MaterialTheme.typography.bodySmall)
        androidx.compose.material3.Button(onClick = onFolder, modifier = Modifier.fillMaxWidth()) { Text("Choose folder") }
        androidx.compose.material3.OutlinedButton(onClick = onFiles, modifier = Modifier.fillMaxWidth()) { Text("Choose single files") }
        if (folder != null) {
            Text("Remembered folder: " + (Uri.parse(folder).lastPathSegment ?: folder) + "\nThe app looks for new exports there every time it opens or comes back to the front." +
                (if (lastImport > 0) "\nLast check: " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastImport)) else ""), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onRefresh, enabled = !refreshing) { Text(if (refreshing) "Checking..." else "Check now") }
                androidx.compose.material3.TextButton(onClick = onForget) { Text("Forget folder") }
            }
        }
        if (note.isNotEmpty()) Text("Imported: $note", style = MaterialTheme.typography.bodySmall)
        if (ds != null) {
            val first = ds.daily.firstOrNull(); val last = ds.daily.lastOrNull()
            Text(
                "Device family: ${ds.parts.family}\nMinutes: ${ds.minutes.size}   Days: ${ds.daily.size}\n" +
                    (if (first != null && last != null) "From ${LocalDate.ofEpochDay(first.day.toLong())} to ${LocalDate.ofEpochDay(last.day.toLong())}\n" else "") +
                    "Sleep sessions: ${ds.sleep.ses.size}   HRmax ${fmtNum(ds.hrMax, 0)}   resting HR ${fmtNum(ds.hrRest, 0)}   sedentary HR ${fmtNum(ds.sedHr, 0)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text("Databases (${dbs.count { it.used }} in use of ${dbs.size})", style = MaterialTheme.typography.titleMedium)
        if (dbs.isEmpty()) Text("None yet.", style = MaterialTheme.typography.bodySmall)
        dbs.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(d.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    val period = if (d.to > 0) "${LocalDate.ofEpochDay(d.from / 86400)} to ${LocalDate.ofEpochDay(d.to / 86400)}" else "no activity data"
                    Text("$period   ${fmtNum(d.mb, 1)} MB   " + (if (d.used) "in use" else "skipped (covered by newer data)"), style = MaterialTheme.typography.bodySmall)
                }
                androidx.compose.material3.TextButton(onClick = { onRemoveDb(d.file) }) { Text("Remove") }
            }
        }
        Text("Workout files (.fit)", style = MaterialTheme.typography.titleMedium)
        Text("$fitFiles file(s) stored. A .fit file is matched to a workout in the database by start time (3 minutes); files without a match appear as extra workouts.", style = MaterialTheme.typography.bodySmall)
        androidx.compose.material3.TextButton(onClick = onClearFits) { Text("Remove all workout files") }
        Text("Maps", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = s.mapTiles, onCheckedChange = { onChange(s.copy(mapTiles = it)) })
            Text("Show OpenStreetMap under workout routes")
        }
        Text("Off by default so the app never goes online by itself. When on, the app downloads the few map tiles around a route from tile.openstreetmap.org and keeps them on the phone.", style = MaterialTheme.typography.bodySmall)
        if (ds != null) { Text("Watch battery", style = MaterialTheme.typography.titleMedium); BatteryCard(ds) }
        Text("Theme", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            THEMES.forEach { t -> FilterChip(selected = s.theme == t, onClick = { onChange(s.copy(theme = t)) }, label = { Text(t) }) }
        }
        Text("Age: ${s.age}", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.age.toFloat(), onValueChange = { onChange(s.copy(age = it.toInt())) }, valueRange = 10f..100f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sex (TRIMP weighting)")
            FilterChip(selected = s.male, onClick = { onChange(s.copy(male = true)) }, label = { Text("Male") })
            FilterChip(selected = !s.male, onClick = { onChange(s.copy(male = false)) }, label = { Text("Female") })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = s.realSteps, onCheckedChange = { onChange(s.copy(realSteps = it)) })
            Text("Real steps (typing and arm movement removed)")
        }
        Text("Sleep need: ${String.format(Locale.US, "%.1f", s.need)} h", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.need.toFloat(), onValueChange = { onChange(s.copy(need = Math.round(it * 4) / 4.0)) }, valueRange = 5f..10f)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Switch(checked = s.napsCount, onCheckedChange = { onChange(s.copy(napsCount = it)) })
            Text("Naps count towards sleep need")
        }
        Text("Active-minutes goal: ${s.actGoal} per day", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.actGoal.toFloat(), onValueChange = { onChange(s.copy(actGoal = (it / 5).toInt() * 5)) }, valueRange = 10f..90f)
        Text("Daily steps reference: ${s.stepsGoal}", style = MaterialTheme.typography.titleMedium)
        Slider(value = s.stepsGoal.toFloat(), onValueChange = { onChange(s.copy(stepsGoal = (it / 500).toInt() * 500)) }, valueRange = 2000f..20000f)
        val version = androidx.compose.ui.platform.LocalContext.current.let { c -> try { c.packageManager.getPackageInfo(c.packageName, 0).versionName } catch (e: Exception) { "" } }
        Text("About Ripe $version", style = MaterialTheme.typography.titleMedium)
        Text("Open source under the MIT licence. Vibe-coded together with Claude (Anthropic), as a port of a personal R Shiny dashboard.\n\n" +
            "Ripe builds on the data written by Gadgetbridge (an independent open-source project, AGPL-3.0); it only reads the exported database and is not affiliated with Gadgetbridge.\n\n" +
            "Tested only with a Huawei watch so far: other brands are supported in the code (Amazfit and Zepp OS style tables) but untested.\n\n" +
            "Map data (when switched on) \u00A9 OpenStreetMap contributors.", style = MaterialTheme.typography.bodySmall)
        androidx.compose.material3.TextButton(onClick = onWelcome) { Text("Show the welcome screens again") }
    }
}
