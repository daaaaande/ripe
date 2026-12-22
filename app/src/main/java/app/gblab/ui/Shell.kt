package app.gblab.ui

import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import app.gblab.Jump
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gblab.AppViewModel
import app.gblab.UiState

private class Dest(val id: String, val name: String, val icon: ImageVector)

/** The four plot tabs plus the data page. */
private val DESTS = listOf(
    Dest("today", "Today", Icons.Rounded.WbSunny), Dest("sleep", "Sleep", Icons.Rounded.Bedtime), Dest("heart", "Heart", Icons.Rounded.Favorite),
    Dest("activity", "Activity", Icons.AutoMirrored.Rounded.DirectionsRun), Dest("settings", "Data", Icons.Rounded.Settings),
)

private val RANGES = listOf("7 d" to 7, "30 d" to 30, "90 d" to 90, "All" to 0)

/** One block of a flat tab: a heading and its plots. */
private class Block(val title: String, val content: @Composable () -> Unit)

/** Bottom navigation on phones, navigation rail on tablets and landscape. */
@Composable
fun AdaptiveShell(vm: AppViewModel, wide: Boolean) {
    var dest by rememberSaveable { mutableStateOf("today") }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.importFiles(uris) }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) vm.importFolder(uri) }
    val pickFiles = { filesPicker.launch(arrayOf("*/*")) }
    val pickFolder = { treePicker.launch(null) }
    val st = vm.state
    LaunchedEffect(vm.jump) { vm.jump?.let { dest = it.dest } }
    if (!vm.onboarded) { WelcomeScreen(onChooseFolder = { pickFolder() }, onDone = { vm.finishWelcome() }); return }

    Scaffold(
        bottomBar = {
            if (!wide) NavigationBar {
                for (t in DESTS) NavigationBarItem(selected = dest == t.id, onClick = { dest = t.id }, icon = { Icon(t.icon, contentDescription = null) }, label = { Text(t.name) })
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            if (wide) NavigationRail {
                for (t in DESTS) NavigationRailItem(selected = dest == t.id, onClick = { dest = t.id }, icon = { Icon(t.icon, contentDescription = null) }, label = { Text(t.name) })
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                when {
                    dest == "settings" -> Page {
                        SettingsScreen((st as? UiState.Ready)?.ds, vm.settings, vm.note, vm.fitFiles, vm.dbInfos, vm.folder, vm.refreshing, vm.lastImport, vm::update, pickFiles, pickFolder, vm::refresh, vm::forgetFolder, vm::clearFits, vm::removeDb, vm::showWelcome)
                    }
                    st is UiState.Ready -> {
                        val ctx = remember(st.ds, wide, vm.rangeDays) { Ctx(st.ds, wide, vm.rangeDays) }
                        var picked by rememberSaveable { mutableIntStateOf(-1) }
                        val rangeChips: @Composable () -> Unit = {
                            Chips(RANGES.map { it.first }, RANGES.first { it.second == vm.rangeDays }.first) { l -> vm.setRange(RANGES.first { it.first == l }.second) }
                        }
                        val onJump: (Jump) -> Unit = { vm.goTo(it) }
                        val blocks: List<Block> = when (dest) {
                            "today" -> listOf(
                                Block("Overview") { TodayTab(ctx, "overview", picked, { picked = it }, onJump) },
                                Block("Day") { TodayTab(ctx, "day", picked, { picked = it }, onJump) },
                                Block("Insights") { InsightsTab(ctx, "insights") },
                                Block("Report") { ReportsTab(ctx) },
                                Block("Explore") { rangeChips(); InsightsTab(ctx, "patterns"); TrendsTab(ctx) },
                            )
                            "sleep" -> listOf(
                                Block("Nights") { rangeChips(); SleepTab(ctx, "nights", vm.focusNight) },
                                Block("Stages and pulse") { SleepTab(ctx, "stages", vm.focusNight) },
                                Block("Rhythm and breathing") { SleepTab(ctx, "breathing", vm.focusNight) },
                            )
                            "heart" -> listOf(
                                Block("Heart rate") { rangeChips(); HeartTab(ctx, "rate") },
                                Block("Recovery") { HeartTab(ctx, "recovery") },
                                Block("Night and ECG") { HeartTab(ctx, "extras") },
                            )
                            else -> listOf(
                                Block("Daily activity") { rangeChips(); ActivityTab(ctx) },
                                Block("Workouts") { WorkoutsTab(ctx, "workouts") },
                                Block("Training") { WorkoutsTab(ctx, "training") },
                            )
                        }
                        // flat tab: every block one after the other; blocks far off screen are not built until you scroll to them
                        key(dest) {
                            val listState = rememberLazyListState()
                            LaunchedEffect(vm.jump, dest) {
                                val j = vm.jump
                                if (j != null && j.dest == dest) {
                                    val idx = blocks.indexOfFirst { it.title == j.block }
                                    if (idx >= 0) listState.scrollToItem(idx)
                                    vm.jumpDone()
                                }
                            }
                            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state = listState, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                                items(blocks.size, key = { dest + blocks[it].title }) { i ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(blocks[i].title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                                        blocks[i].content()
                                    }
                                }
                            }
                        }
                    }
                    st is UiState.Loading -> Centered { CircularProgressIndicator(); Text(st.msg) }
                    st is UiState.Failed -> Centered { Text(st.msg); Button(onClick = { pickFolder() }) { Text("Choose a folder") } }
                    else -> Centered {
                        Text("Gadgetbridge Lab")
                        Text("Export your database in Gadgetbridge (Settings > Data management > Export), then pick the folder where the export lives.")
                        Button(onClick = { pickFolder() }) { Text("Choose folder") }
                        Button(onClick = { pickFiles() }) { Text("Choose files") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}
