package app.gblab.ui.charts

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Chart colours per theme (R: TH(), pal / fg / grid). */
class Pal(val pal: List<Color>, val fg: Color, val grid: Color, val bg: Color, val surface: Color, val idle: Color)

fun palFor(theme: String): Pal = when (theme) {
    "Neon" -> Pal(
        listOf(Color(0xFF00F5D4), Color(0xFFFF2A6D), Color(0xFFFEE440), Color(0xFF9B5DE5), Color(0xFF00BBF9), Color(0xFFF15BB5)),
        Color(0xFFEDEBFF), Color(0x22EDEBFF), Color(0xFF07070F), Color(0xFF12122A), Color(0xFF251F47),
    )
    "Light" -> Pal(
        listOf(Color(0xFF3B6FD4), Color(0xFFE8833A), Color(0xFF2FA37A), Color(0xFFD9534F), Color(0xFF8A63C7), Color(0xFFC9A227)),
        Color(0xFF222831), Color(0x22000000), Color(0xFFF6F7F9), Color(0xFFFFFFFF), Color(0xFFE4E9F1),
    )
    else -> Pal(
        listOf(Color(0xFF7AA2F7), Color(0xFFF0A35E), Color(0xFF6EE7B7), Color(0xFFF87171), Color(0xFFC4A7E7), Color(0xFFF6D28B)),
        Color(0xFFE6E8EB), Color(0x22E6E8EB), Color(0xFF111418), Color(0xFF1A1F26), Color(0xFF283041),
    )
}

val LocalPal = staticCompositionLocalOf { palFor("Dark") }

val STAGE_COL = mapOf(
    "Awake" to Color(0xFFF0A35E), "REM" to Color(0xFFC792EA), "Light" to Color(0xFF6CB6FF),
    "Deep" to Color(0xFF2F5FD0), "Unstaged" to Color(0xFF8B95A5),
)

val ZCOL = listOf(Color(0xFF6B7280), Color(0xFF60A5FA), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFF97316), Color(0xFFEF4444))
