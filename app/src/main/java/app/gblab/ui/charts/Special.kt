package app.gblab.ui.charts

import kotlin.math.abs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// ------------------------------------------------------------------------------------------------ heat map
/** Rows = y, columns = x. NaN cells stay empty. */
@Composable
fun Heatmap(
    title: String, xLabels: List<String>, yLabels: List<String>, z: List<DoubleArray>, color: Color,
    modifier: Modifier = Modifier, cellDp: Float = 14f, note: String? = null, unit: String = "",
) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    var sel by remember(z) { mutableStateOf(-1 to -1) }
    val top = z.maxOfOrNull { r -> r.filter { !it.isNaN() }.maxOrNull() ?: 0.0 } ?: 0.0
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        val (sr, sc) = sel
        val tip = if (sr in z.indices && sc in z[sr].indices && !z[sr][sc].isNaN())
            "${yLabels[sr]}  ${xLabels.getOrElse(sc) { "" }}: ${defFmt(z[sr][sc])} $unit" else " "
        Text(tip, style = MaterialTheme.typography.labelSmall, color = pal.fg)
        Canvas(
            Modifier.fillMaxWidth().height((cellDp * z.size + 22).dp).pointerInput(z) {
                detectTapGestures { o ->
                    val left = 52.dp.toPx(); val cw = (size.width - left) / max(1, xLabels.size)
                    val r = (o.y / cellDp.dp.toPx()).toInt(); val c = ((o.x - left) / cw).toInt()
                    sel = if (r in z.indices && c in xLabels.indices) r to c else -1 to -1
                }
            },
        ) {
            val left = 52.dp.toPx(); val ch = cellDp.dp.toPx(); val cw = (size.width - left) / max(1, xLabels.size)
            val st = TextStyle(color = pal.fg.copy(alpha = .7f), fontSize = 10.sp)
            val every = max(1, z.size / 14)
            for (r in z.indices) {
                if (r % every == 0) drawText(tm, yLabels[r], Offset(0f, r * ch), st)
                for (c in xLabels.indices) {
                    val v = z[r].getOrElse(c) { Double.NaN }
                    if (v.isNaN()) continue
                    val f = if (top > 0) (v / top).coerceIn(0.0, 1.0).pow(0.7).toFloat() else 0f
                    drawRect(lerp(pal.surface, color, f), Offset(left + c * cw, r * ch), Size(cw + 0.5f, ch + 0.5f))
                }
            }
            val ex = max(1, xLabels.size / 8)
            for (c in xLabels.indices) if (c % ex == 0) drawText(tm, xLabels[c], Offset(left + c * cw, z.size * ch + 3.dp.toPx()), st)
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}

// ------------------------------------------------------------------------------------------------ donut
class Slice(val name: String, val value: Double, val color: Color)

@Composable
fun Donut(title: String, slices: List<Slice>, center: String, modifier: Modifier = Modifier, note: String? = null) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    val total = slices.sumOf { it.value }.takeIf { it > 0 } ?: 1.0
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            val d = min(size.width, size.height) * 0.9f; val w = d * 0.16f
            val tl = Offset((size.width - d) / 2f + w / 2, (size.height - d) / 2f + w / 2); val sz = Size(d - w, d - w)
            var a = -90f
            for (s in slices) {
                val sw = (s.value / total * 360.0).toFloat()
                if (sw > 0f) drawArc(s.color, a, max(sw - 1.2f, 0.5f), false, tl, sz, style = Stroke(w))
                a += sw
            }
            val st = TextStyle(color = pal.fg, fontSize = 20.sp)
            val r = tm.measure(center, st)
            drawText(tm, center, Offset((size.width - r.size.width) / 2f, (size.height - r.size.height) / 2f), st)
        }
        for (s in slices) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(10.dp)) { drawCircle(s.color) }
            Text("${s.name}  ${hm(s.value / 60.0)}  (${String.format(Locale.US, "%.0f", 100 * s.value / total)} %)", style = MaterialTheme.typography.bodySmall, color = pal.fg)
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}

// ------------------------------------------------------------------------------------------------ progress rings (a day's goals)
@Composable
fun Rings(fracs: List<Double>, colors: List<Color>, size: Dp, perfect: Boolean, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    Canvas(modifier.size(size)) {
        val w = this.size.minDimension * 0.11f
        for (i in fracs.indices) {
            val inset = w * (0.5f + i * 1.25f)
            val tl = Offset(inset, inset); val sz = Size(this.size.minDimension - 2 * inset, this.size.minDimension - 2 * inset)
            drawArc(colors[i].copy(alpha = .18f), 0f, 360f, false, tl, sz, style = Stroke(w))
            val f = fracs[i]
            if (!f.isNaN() && f > 0) drawArc(colors[i], -90f, (min(f, 1.0) * 359.5).toFloat(), false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        if (perfect) drawCircle(pal.pal[5], this.size.minDimension * 0.07f, center)
    }
}

// ------------------------------------------------------------------------------------------------ radar
class RadarSeries(val name: String, val values: DoubleArray, val color: Color, val fill: Boolean = false, val dash: Boolean = false)

/** Spider web: every axis is scaled so that the reference period is the ring at 100 %. */
@Composable
fun Radar(title: String, axes: List<String>, series: List<RadarSeries>, modifier: Modifier = Modifier, maxV: Double = (series.maxOf { s -> s.values.maxOrNull() ?: 1.0 } + 0.05).coerceIn(1.2, 1.6), ringLabel: String = "reference", note: String? = null) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    Column(modifier) {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (s in series) { Canvas(Modifier.size(9.dp)) { drawCircle(s.color) }; Text(s.name, style = MaterialTheme.typography.labelSmall, color = pal.fg.copy(alpha = .8f)) }
        }
        Canvas(Modifier.fillMaxWidth().height(360.dp)) {
            val n = axes.size
            if (n < 3) { drawText(tm, "needs 3+ axes with data", Offset(10f, 10f), TextStyle(color = pal.fg, fontSize = 12.sp)); return@Canvas }
            val c = Offset(size.width / 2f, size.height / 2f)
            val st = TextStyle(color = pal.fg.copy(alpha = .9f), fontSize = 11.sp)
            // largest radius at which every label still fits
            val rad = (0 until n).minOf { i ->
                val co = abs(cos(-PI / 2 + 2 * PI * i / n)).toFloat(); val t = tm.measure(axes[i], st).size
                val across = if (co > 0.3f) (size.width / 2f - t.width) / (1.08f * co) else size.width / 2f
                min(across, (size.height / 2f - t.height) / 1.08f)
            }
            fun pt(i: Int, v: Double): Offset { val a = -PI / 2 + 2 * PI * i / n; val r = rad * (v / maxV).toFloat(); return Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat()) }
            for (ring in listOf(0.5, 1.0, 1.5)) {
                val p = Path(); for (i in 0 until n) { val o = pt(i, ring); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; p.close()
                drawPath(p, if (ring == 1.0) pal.fg.copy(alpha = .5f) else pal.grid, style = Stroke(if (ring == 1.0) 2f else 1f))
            }
            val small = TextStyle(color = pal.fg.copy(alpha = .55f), fontSize = 9.sp)
            for ((v, lab) in listOf(0.5 to "50 %", 1.0 to ringLabel, 1.5 to "150 %").filter { it.first <= maxV }) { val o = pt(0, v); drawText(tm, lab, Offset(o.x + 3.dp.toPx(), o.y - 11.dp.toPx()), small) }
            for (i in 0 until n) {
                drawLine(pal.grid, c, pt(i, maxV), 1f)
                val a = -PI / 2 + 2 * PI * i / n
                val o = pt(i, maxV * 1.08); val r = tm.measure(axes[i], st)
                val dx = if (cos(a) > 0.3) 0f else if (cos(a) < -0.3) -r.size.width.toFloat() else -r.size.width / 2f
                drawText(tm, axes[i], Offset(o.x + dx, o.y - r.size.height / 2f), st)
            }
            for (s in series) {
                val p = Path(); for (i in 0 until n) { val o = pt(i, s.values[i].coerceIn(0.0, maxV)); if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; p.close()
                if (s.fill) drawPath(p, s.color.copy(alpha = .30f))
                drawPath(p, s.color, style = Stroke(2.5f, pathEffect = if (s.dash) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null))
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}

// ------------------------------------------------------------------------------------------------ days at a glance
/** One column: [cats] has 1440 entries (minute of local day) with category codes; [hr] the heart rate per minute. */
class StripDay(val day: Int, val cats: ByteArray, val hr: DoubleArray)

/** One column per day, midnight at the top; scroll sideways through the weeks. */
@Composable
fun DayStrips(
    title: String, days: List<StripDay>, colors: Map<Int, Color>, showHr: Boolean, legend: List<Pair<String, Color>>,
    modifier: Modifier = Modifier, onDay: (Int) -> Unit = {},
) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    val colW = 40.dp
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((n, c) in legend) { Canvas(Modifier.size(9.dp)) { drawCircle(c) }; Text(n, style = MaterialTheme.typography.labelSmall, color = pal.fg.copy(alpha = .8f)) }
        }
        Row(Modifier.fillMaxWidth()) {
            Canvas(Modifier.width(34.dp).height(400.dp)) {
                val st = TextStyle(color = pal.fg.copy(alpha = .7f), fontSize = 10.sp)
                for (h in 0..24 step 3) drawText(tm, String.format(Locale.US, "%02d", h % 24), Offset(2f, (size.height - 20.dp.toPx()) * h / 24f + 14.dp.toPx() - 6.dp.toPx()), st)
            }
            Box(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE))) {
                Canvas(
                    Modifier.width(colW * max(days.size, 1)).height(400.dp).pointerInput(days) {
                        detectTapGestures { o -> val i = (o.x / colW.toPx()).toInt(); if (i in days.indices) onDay(days[i].day) }
                    },
                ) {
                    val cw = colW.toPx(); val top = 14.dp.toPx(); val h = size.height - 20.dp.toPx() - 0f
                    val st = TextStyle(color = pal.fg.copy(alpha = .7f), fontSize = 10.sp)
                    for ((i, d) in days.withIndex()) {
                        val x0 = i * cw + cw * 0.1f; val w = cw * 0.8f
                        drawRoundRect(pal.idle, Offset(x0, top), Size(w, h), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                        var s = 0
                        while (s < 1440) {
                            val cat = d.cats[s].toInt(); var e = s + 1
                            while (e < 1440 && d.cats[e].toInt() == cat) e++
                            val col = colors[cat]
                            if (col != null) drawRect(col, Offset(x0, top + h * s / 1440f), Size(w, max(h * (e - s) / 1440f, 1f)))
                            s = e
                        }
                        if (showHr) {
                            val p = Path(); var pen = false
                            for (m in 0 until 1440) {
                                val v = d.hr[m]; if (v.isNaN()) { pen = false; continue }
                                val o = Offset(x0 + w * ((v - 40) / 130.0).coerceIn(0.0, 1.0).toFloat(), top + h * m / 1440f)
                                if (pen) p.lineTo(o.x, o.y) else { p.moveTo(o.x, o.y); pen = true }
                            }
                            drawPath(p, pal.fg.copy(alpha = .85f), style = Stroke(1.2f))
                        }
                        drawText(tm, dowLabel(d.day).take(2) + " " + (dayLabel(d.day).substringBefore(' ')), Offset(i * cw + 2f, 0f), st)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ horizontal bars
/** One horizontal bar per label (e.g. change in SD per measure). Reference lines are drawn dotted; tap a bar for its detail text. */
@Composable
fun HBars(
    title: String, labels: List<String>, values: List<Double>, colors: List<Color>, details: List<String>,
    modifier: Modifier = Modifier, refs: List<Double> = emptyList(), xTitle: String? = null, note: String? = null,
) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    var sel by remember(values) { mutableStateOf(-1) }
    val rowDp = 26f
    Column(modifier) {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        Text(if (sel in details.indices) details[sel] else " ", style = MaterialTheme.typography.labelSmall, color = pal.fg, maxLines = 2)
        Canvas(
            Modifier.fillMaxWidth().height((rowDp * labels.size + 26).dp).pointerInput(values) {
                detectTapGestures { o -> val i = (o.y / rowDp.dp.toPx()).toInt(); sel = if (i in labels.indices) i else -1 }
            },
        ) {
            val left = size.width * 0.42f; val right = size.width - 8.dp.toPx(); val rh = rowDp.dp.toPx()
            val vmax = max(values.filter { !it.isNaN() }.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0, (refs.maxOfOrNull { kotlin.math.abs(it) } ?: 0.0) * 1.2).coerceAtLeast(1e-6)
            val zero = (left + right) / 2f; val half = (right - left) / 2f
            fun px(v: Double) = zero + (v / vmax).toFloat() * half
            val st = TextStyle(color = pal.fg.copy(alpha = .85f), fontSize = 11.sp)
            drawLine(pal.fg.copy(alpha = .4f), Offset(zero, 0f), Offset(zero, rh * labels.size), 1.5f)
            for (r in refs) drawLine(pal.fg.copy(alpha = .5f), Offset(px(r), 0f), Offset(px(r), rh * labels.size), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            for (i in labels.indices) {
                val y = i * rh
                val t = tm.measure(labels[i], st, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (left - 6.dp.toPx()).toInt()))
                drawText(t, color = pal.fg.copy(alpha = .85f), topLeft = Offset(2f, y + (rh - t.size.height) / 2f))
                val v = values[i]
                if (!v.isNaN()) {
                    val a = px(min(0.0, v)); val b = px(max(0.0, v))
                    drawRect(if (i == sel) colors[i] else colors[i].copy(alpha = .85f), Offset(a, y + rh * 0.18f), Size(max(b - a, 2f), rh * 0.64f))
                }
            }
            if (xTitle != null) drawText(tm, xTitle, Offset(left, rh * labels.size + 4.dp.toPx()), TextStyle(color = pal.fg.copy(alpha = .6f), fontSize = 10.sp))
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}

// ------------------------------------------------------------------------------------------------ diverging heat map
/** Rows = measures, columns = days; values are z-scores clamped to -3..3 (green better than usual, red worse). */
@Composable
fun DivHeatmap(title: String, xLabels: List<String>, yLabels: List<String>, z: List<DoubleArray>, modifier: Modifier = Modifier, cellDp: Float = 22f, note: String? = null) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    var sel by remember(z) { mutableStateOf(-1 to -1) }
    val good = Color(0xFF34D399); val bad = Color(0xFFEF4444)
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        val (sr, sc) = sel
        Text(if (sr in z.indices && sc in z[sr].indices && !z[sr][sc].isNaN()) "${yLabels[sr]}  ${xLabels.getOrElse(sc) { "" }}: ${String.format(Locale.US, "%+.1f", z[sr][sc])} SD" else " ", style = MaterialTheme.typography.labelSmall, color = pal.fg)
        Canvas(
            Modifier.fillMaxWidth().height((cellDp * z.size + 24).dp).pointerInput(z) {
                detectTapGestures { o ->
                    val left = size.width * 0.34f; val cw = (size.width - left) / max(1, xLabels.size)
                    val r = (o.y / cellDp.dp.toPx()).toInt(); val c = ((o.x - left) / cw).toInt()
                    sel = if (r in z.indices && c in xLabels.indices) r to c else -1 to -1
                }
            },
        ) {
            val left = size.width * 0.34f; val ch = cellDp.dp.toPx(); val cw = (size.width - left) / max(1, xLabels.size)
            val st = TextStyle(color = pal.fg.copy(alpha = .85f), fontSize = 11.sp)
            for (r in z.indices) {
                val t = tm.measure(yLabels[r], st, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (left - 6.dp.toPx()).toInt()))
                drawText(t, color = pal.fg.copy(alpha = .85f), topLeft = Offset(2f, r * ch + (ch - t.size.height) / 2f))
                for (c in xLabels.indices) {
                    val v = z[r].getOrElse(c) { Double.NaN }
                    val col = if (v.isNaN()) pal.grid else { val f = (kotlin.math.abs(v) / 3.0).coerceIn(0.0, 1.0).toFloat(); lerp(pal.surface, if (v >= 0) good else bad, 0.12f + 0.88f * f) }
                    drawRect(col, Offset(left + c * cw, r * ch + 1f), Size(cw + 0.5f, ch - 2f))
                }
            }
            val small = TextStyle(color = pal.fg.copy(alpha = .7f), fontSize = 10.sp)
            val ex = max(1, xLabels.size / 6)
            for (c in xLabels.indices) if (c % ex == 0) drawText(tm, xLabels[c], Offset(left + c * cw, z.size * ch + 3.dp.toPx()), small)
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}
