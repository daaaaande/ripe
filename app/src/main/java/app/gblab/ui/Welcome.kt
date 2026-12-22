package app.gblab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gblab.ui.charts.Avocado
import kotlinx.coroutines.launch

/** Three welcome pages shown on the first start (and again from Data > About). */
@Composable
fun WelcomeScreen(onChooseFolder: () -> Unit, onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                when (page) {
                    0 -> {
                        Avocado(1.0, true, Modifier.width(150.dp).aspectRatio(64f / 80f))
                        Text("Welcome to Ripe", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Text("Your watch data, ripened into a calm daily picture: sleep, heart, activity and workouts, all on your phone. Nothing is uploaded anywhere.",
                            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Text("Ripe reads the data that Gadgetbridge collects from your watch. It is an independent hobby project and has so far only been tested with Huawei watches.",
                            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = cs.onBackground.copy(alpha = .7f))
                    }
                    1 -> {
                        Text("Bring your data", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Text("1. In Gadgetbridge, open Settings > Data management and switch on automatic export to a folder (or export once).\n\n" +
                            "2. Pick that folder here. Ripe finds databases, zip files and workout (.fit) files, remembers the folder, and looks for new exports each time you open it.",
                            style = MaterialTheme.typography.bodyLarge)
                        Button(onClick = onChooseFolder) { Text("Choose folder now") }
                        Text("You can also do this later under Data.", style = MaterialTheme.typography.bodySmall, color = cs.onBackground.copy(alpha = .7f))
                    }
                    else -> {
                        Text("How to read it", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(0.1, 0.4, 0.75, 1.0).forEach { Avocado(it, it >= 1.0, Modifier.weight(1f).aspectRatio(64f / 80f)) }
                        }
                        Text("An avocado ripens as your three daily goals fill: steps, active minutes and sleep.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Text("Today, Sleep, Heart and Activity are one long page each: scroll for more plots, tap a tile to jump to its plot.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Text("Maps under workout routes are off by default; you can switch them on under Data.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = cs.onBackground.copy(alpha = .7f))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(3) { i ->
                Box(Modifier.padding(4.dp).size(9.dp).clip(CircleShape).background(if (pager.currentPage == i) cs.primary else cs.onBackground.copy(alpha = .25f)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDone) { Text("Skip") }
            if (pager.currentPage < 2) Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text("Next") }
            else Button(onClick = onDone) { Text("Get started") }
        }
    }
}
