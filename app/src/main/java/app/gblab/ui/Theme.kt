package app.gblab.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.gblab.ui.charts.LocalPal
import app.gblab.ui.charts.palFor
import androidx.compose.ui.graphics.Color

val THEMES = listOf("Dark", "Neon", "Light")

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4FC3F7), secondary = Color(0xFFFFB74D), tertiary = Color(0xFF81C784),
    background = Color(0xFF111418), surface = Color(0xFF1A1F26), surfaceVariant = Color(0xFF232A33),
    onBackground = Color(0xFFE6E8EB), onSurface = Color(0xFFE6E8EB),
)
private val NeonScheme = darkColorScheme(
    primary = Color(0xFF00FFC6), secondary = Color(0xFFFF2BD6), tertiary = Color(0xFFFFE600),
    background = Color(0xFF07070F), surface = Color(0xFF12122A), surfaceVariant = Color(0xFF1B1B3A),
    onBackground = Color(0xFFEDEBFF), onSurface = Color(0xFFEDEBFF), onPrimary = Color(0xFF00110C),
)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0277BD), secondary = Color(0xFFEF6C00), tertiary = Color(0xFF2E7D32),
    background = Color(0xFFF6F7F9), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE9ECF0),
)

@Composable
fun AppTheme(name: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPal provides palFor(name)) {
        MaterialTheme(
            colorScheme = when (name) { "Neon" -> NeonScheme; "Light" -> LightScheme; else -> DarkScheme },
            content = content,
        )
    }
}
