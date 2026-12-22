package app.gblab.ui.charts

import app.gblab.core.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

private val D_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val DOW_FMT = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
private val M_FMT = DateTimeFormatter.ofPattern("MMM yy", Locale.getDefault())
val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

fun dayLabel(day: Int): String = LocalDate.ofEpochDay(day.toLong()).format(D_FMT)
fun dowLabel(day: Int): String = LocalDate.ofEpochDay(day.toLong()).format(DOW_FMT)
fun monthLabel(day: Int): String = LocalDate.ofEpochDay(day.toLong()).format(M_FMT)

/** Hours as h:mm, e.g. 7.5 -> 7:30. */
fun hm(h: Double): String {
    if (h.isNaN()) return "-"
    val m = Math.round(h * 60).toInt()
    return "${m / 60}:${String.format(Locale.US, "%02d", m % 60)}"
}

fun clockLabel(h: Double): String = String.format(Locale.US, "%02d:00", Math.floorMod(h.toInt(), 24))

/** x = epoch days. */
fun dayAxis(title: String? = null) = Axis(title, fmt = { dayLabel(it.toInt()) })

/** Axis for a series in epoch seconds with ticks on local clock hours or midnights. */
fun timeAxis(t0: Double, t1: Double, clock: Clock, zone: ZoneId): Axis {
    val hours = (t1 - t0) / 3600.0
    val step = listOf(1, 2, 3, 6, 12, 24, 48, 168).firstOrNull { hours / it <= 7 } ?: 168
    val off = clock.offset(t0.toLong())
    val st = step * 3600.0
    val ticks = ArrayList<Double>()
    var t = ceil((t0 + off) / st) * st - off
    while (t <= t1) { ticks.add(t); t += st }
    return Axis(ticks = ticks, fmt = { v ->
        val z = Instant.ofEpochSecond(v.toLong()).atZone(zone)
        if (step >= 24 || z.hour == 0) z.format(D_FMT) else String.format(Locale.US, "%02d:00", z.hour)
    })
}
