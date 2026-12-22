package app.gblab.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas as Cv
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gblab.core.BoxStat
import app.gblab.core.boxStat
import app.gblab.core.kde
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// ------------------------------------------------------------------------------------------------ layers
sealed class Layer {
    abstract val name: String?
    abstract val axis: Int
    abstract val color: Color
}

class Bars(
    val x: DoubleArray, val y: DoubleArray, override val color: Color, val base: DoubleArray? = null, val width: Double = 0.7,
    override val name: String? = null, override val axis: Int = 0,
) : Layer()

class Lines(
    val x: DoubleArray, val y: DoubleArray, override val color: Color, val widthDp: Float = 2f, val dash: Boolean = false,
    override val name: String? = null, override val axis: Int = 0, val step: Boolean = false,
) : Layer()

class Dots(
    val x: DoubleArray, val y: DoubleArray, override val color: Color, val radiusDp: Float = 3.5f,
    override val name: String? = null, override val axis: Int = 0,
) : Layer()

class Ribbon(
    val x: DoubleArray, val lo: DoubleArray, val hi: DoubleArray, override val color: Color,
    override val name: String? = null, override val axis: Int = 0,
) : Layer()

class Spans(val x0: DoubleArray, val x1: DoubleArray, override val color: Color, override val name: String? = null) : Layer() {
    override val axis: Int = 0
}

class Segs(
    val x0: DoubleArray, val x1: DoubleArray, val y: DoubleArray, override val color: Color, val thickDp: Float = 14f,
    override val name: String? = null, override val axis: Int = 0,
) : Layer()

class HRule(val y: Double, override val color: Color, val dash: Boolean = true, override val axis: Int = 0) : Layer() {
    override val name: String? = null
}

class Boxes(
    val x: DoubleArray, val stats: List<BoxStat?>, override val color: Color, val width: Double = 0.6,
    override val name: String? = null, override val axis: Int = 0,
) : Layer()

class Violins(
    val x: DoubleArray, val groups: List<DoubleArray>, override val color: Color, val width: Double = 0.85,
    override val name: String? = null, override val axis: Int = 0,
) : Layer() {
    class Shape(val ys: DoubleArray, val half: DoubleArray, val box: BoxStat?, val mean: Double)
    val shapes: List<Shape?> by lazy {
        groups.map { g ->
            val k = kde(g)
            if (k == null) null else {
                val m = k.second.maxOrNull() ?: 1.0
                Shape(k.first, DoubleArray(k.second.size) { k.second[it] / m * width / 2.0 }, boxStat(g), g.filter { !it.isNaN() }.average())
            }
        }
    }
}

class Axis(
    val title: String? = null, val min: Double? = null, val max: Double? = null,
    val ticks: List<Double>? = null, val fmt: (Double) -> String = ::defFmt,
)

fun defFmt(v: Double): String =
    if (abs(v - Math.round(v)) < 1e-9) String.format(Locale.US, "%,.0f", v) else String.format(Locale.US, "%.1f", v)

fun niceTicks(lo: Double, hi: Double, target: Int = 5): List<Double> {
    if (!(hi > lo)) return listOf(lo)
    val raw = (hi - lo) / target
    val mag = 10.0.pow(floor(log10(raw)))
    val r = raw / mag
    val step = mag * when { r < 1.5 -> 1.0; r < 3.5 -> 2.0; r < 7.5 -> 5.0; else -> 10.0 }
    val out = ArrayList<Double>()
    var v = ceil(lo / step) * step
    while (v <= hi + step * 1e-9) { out.add(v); v += step }
    return out
}

/** Category axis: tick k shows labels[k]. Labels are thinned when there are many. */
fun categoryAxis(labels: List<String>, title: String? = null): Axis {
    val every = max(1, ceil(labels.size / 8.0).toInt())
    return Axis(title, min = -0.5, max = labels.size - 0.5, ticks = labels.indices.filter { it % every == 0 }.map { it.toDouble() }, fmt = { labels.getOrElse(it.roundToInt()) { "" } })
}

// ------------------------------------------------------------------------------------------------ scales
private class Scale(val lo: Double, val hi: Double, val p0: Float, val p1: Float) {
    fun map(v: Double): Float = (p0 + (v - lo) / (hi - lo) * (p1 - p0)).toFloat()
    fun inv(px: Float): Double = lo + (px - p0) / (p1 - p0) * (hi - lo)
}

private class Geo(w: Float, h: Float, d: Density, val left: Float, rightPad: Float) {
    val right = w - rightPad
    val top = with(d) { 6.dp.toPx() }
    val bottom = h - with(d) { 20.dp.toPx() }
}

private class Ext { var lo = Double.POSITIVE_INFINITY; var hi = Double.NEGATIVE_INFINITY
    fun add(v: Double) { if (!v.isNaN() && !v.isInfinite()) { lo = min(lo, v); hi = max(hi, v) } }
    fun add(a: DoubleArray) { for (v in a) add(v) }
    val ok get() = lo <= hi
}

private fun xExtent(layers: List<Layer>): Ext {
    val e = Ext()
    for (l in layers) when (l) {
        is Bars -> { for (v in l.x) { e.add(v - l.width / 2); e.add(v + l.width / 2) } }
        is Lines -> e.add(l.x)
        is Dots -> e.add(l.x)
        is Ribbon -> e.add(l.x)
        is Spans -> { e.add(l.x0); e.add(l.x1) }
        is Segs -> { e.add(l.x0); e.add(l.x1) }
        is Boxes -> for (v in l.x) { e.add(v - .5); e.add(v + .5) }
        is Violins -> for (v in l.x) { e.add(v - .5); e.add(v + .5) }
        is HRule -> {}
    }
    return e
}

private fun yExtent(layers: List<Layer>, axis: Int): Ext {
    val e = Ext()
    for (l in layers) if (l.axis == axis) when (l) {
        is Bars -> for (i in l.y.indices) if (!l.y[i].isNaN()) { val b = l.base?.get(i) ?: 0.0; e.add(b); e.add(b + l.y[i]) }
        is Lines -> e.add(l.y)
        is Dots -> e.add(l.y)
        is Ribbon -> { e.add(l.lo); e.add(l.hi) }
        is Segs -> e.add(l.y)
        is HRule -> e.add(l.y)
        is Boxes -> for (s in l.stats) if (s != null) { e.add(s.lo); e.add(s.hi) }
        is Violins -> for (s in l.shapes) if (s != null) { e.add(s.ys.first()); e.add(s.ys.last()) }
        is Spans -> {}
    }
    return e
}

private fun scaleOf(e: Ext, a: Axis, hasBars: Boolean, p0: Float, p1: Float, padFrac: Boolean): Scale {
    var lo = a.min ?: (if (e.ok) e.lo else 0.0)
    var hi = a.max ?: (if (e.ok) e.hi else 1.0)
    if (a.min == null && hasBars && lo > 0) lo = 0.0
    if (!(hi > lo)) { hi = lo + 1.0; lo -= 1.0 }
    val span = hi - lo
    if (a.max == null && padFrac) hi += span * 0.06
    if (a.min == null && padFrac && !(hasBars && lo == 0.0)) lo -= span * 0.04
    return Scale(lo, hi, p0, p1)
}

// ------------------------------------------------------------------------------------------------ drawing
private fun DrawScope.drawLayer(l: Layer, sx: Scale, sy: Scale, g: Geo) {
    fun px(dp: Float) = dp.dp.toPx()
    when (l) {
        is Bars -> for (i in l.x.indices) {
            if (l.y[i].isNaN()) continue
            val b = l.base?.get(i) ?: 0.0
            val pa = sy.map(b + l.y[i]); val pb = sy.map(b)
            val top = min(pa, pb); val h = max(abs(pa - pb), 1f)
            val left = sx.map(l.x[i] - l.width / 2); val right = sx.map(l.x[i] + l.width / 2)
            drawRect(l.color, Offset(left, top), Size(max(right - left, 1f), h))
        }
        is Lines -> {
            val path = Path(); var pen = false
            for (i in l.x.indices) {
                if (l.y[i].isNaN() || l.x[i].isNaN()) { pen = false; continue }
                val p = Offset(sx.map(l.x[i]), sy.map(l.y[i]))
                if (pen && l.step) path.lineTo(p.x, sy.map(l.y[i - 1]))
                if (pen) path.lineTo(p.x, p.y) else { path.moveTo(p.x, p.y); pen = true }
            }
            drawPath(path, l.color, style = Stroke(px(l.widthDp), cap = StrokeCap.Round,
                pathEffect = if (l.dash) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null))
        }
        is Dots -> for (i in l.x.indices) if (!l.y[i].isNaN()) drawCircle(l.color, px(l.radiusDp), Offset(sx.map(l.x[i]), sy.map(l.y[i])))
        is Ribbon -> {
            var i = 0
            while (i < l.x.size) {
                if (l.lo[i].isNaN() || l.hi[i].isNaN()) { i++; continue }
                var j = i
                while (j < l.x.size && !l.lo[j].isNaN() && !l.hi[j].isNaN()) j++
                val path = Path()
                path.moveTo(sx.map(l.x[i]), sy.map(l.hi[i]))
                for (k in i + 1 until j) path.lineTo(sx.map(l.x[k]), sy.map(l.hi[k]))
                for (k in j - 1 downTo i) path.lineTo(sx.map(l.x[k]), sy.map(l.lo[k]))
                path.close(); drawPath(path, l.color)
                i = j
            }
        }
        is Spans -> for (i in l.x0.indices) drawRect(l.color, Offset(sx.map(l.x0[i]), g.top), Size(max(sx.map(l.x1[i]) - sx.map(l.x0[i]), 1f), g.bottom - g.top))
        is Segs -> for (i in l.x0.indices) {
            val y = sy.map(l.y[i])
            drawLine(l.color, Offset(sx.map(l.x0[i]), y), Offset(max(sx.map(l.x1[i]), sx.map(l.x0[i]) + 1f), y), px(l.thickDp), StrokeCap.Butt)
        }
        is HRule -> { val y = sy.map(l.y)
            drawLine(l.color, Offset(g.left, y), Offset(g.right, y), px(1.4f), pathEffect = if (l.dash) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null) }
        is Boxes -> for (i in l.x.indices) {
            val s = l.stats[i] ?: continue
            val cx = sx.map(l.x[i]); val hw = (sx.map(l.x[i] + l.width / 2) - sx.map(l.x[i] - l.width / 2)) / 2f
            drawLine(l.color, Offset(cx, sy.map(s.lo)), Offset(cx, sy.map(s.hi)), px(1.2f))
            val a = sy.map(s.q3); val b = sy.map(s.q1)
            drawRect(l.color.copy(alpha = .35f), Offset(cx - hw, min(a, b)), Size(2 * hw, max(abs(a - b), 1f)))
            drawRect(l.color, Offset(cx - hw, min(a, b)), Size(2 * hw, max(abs(a - b), 1f)), style = Stroke(px(1.2f)))
            val m = sy.map(s.med); drawLine(l.color, Offset(cx - hw, m), Offset(cx + hw, m), px(2.2f))
        }
        is Violins -> for (i in l.x.indices) {
            val s = l.shapes[i] ?: continue
            val cx = l.x[i]
            val path = Path()
            for (k in s.ys.indices) { val p = Offset(sx.map(cx + s.half[k]), sy.map(s.ys[k])); if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            for (k in s.ys.indices.reversed()) path.lineTo(sx.map(cx - s.half[k]), sy.map(s.ys[k]))
            path.close()
            drawPath(path, l.color.copy(alpha = .25f)); drawPath(path, l.color, style = Stroke(px(1f)))
            val b = s.box
            if (b != null) {
                val x0 = sx.map(cx)
                drawLine(l.color, Offset(x0, sy.map(b.lo)), Offset(x0, sy.map(b.hi)), px(1f))
                drawRect(l.color, Offset(x0 - px(2f), sy.map(b.q3)), Size(px(4f), max(abs(sy.map(b.q1) - sy.map(b.q3)), 1f)))
                drawLine(Color.White, Offset(x0 - px(4f), sy.map(b.med)), Offset(x0 + px(4f), sy.map(b.med)), px(1.6f))
            }
            if (!s.mean.isNaN()) drawLine(l.color, Offset(sx.map(cx - .22), sy.map(s.mean)), Offset(sx.map(cx + .22), sy.map(s.mean)), px(1.2f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
    }
}

private fun tipFor(l: Layer, xv: Double, f: (Double) -> String): String? {
    fun at(x: DoubleArray): Int = x.indices.firstOrNull { abs(x[it] - xv) < 1e-6 } ?: -1
    val n = l.name ?: return null
    return when (l) {
        is Bars -> at(l.x).let { i -> if (i < 0 || l.y[i].isNaN()) null else "$n ${f(l.y[i])}" }
        is Lines -> at(l.x).let { i -> if (i < 0 || l.y[i].isNaN()) null else "$n ${f(l.y[i])}" }
        is Dots -> at(l.x).let { i -> if (i < 0 || l.y[i].isNaN()) null else "$n ${f(l.y[i])}" }
        is Boxes -> at(l.x).let { i -> l.stats.getOrNull(i)?.let { "$n median ${f(it.med)} (n=${it.n})" } }
        is Violins -> at(l.x).let { i -> l.shapes.getOrNull(i)?.let { "$n mean ${f(it.mean)}" } }
        else -> null
    }
}

private fun anchors(layers: List<Layer>): DoubleArray {
    val s = java.util.TreeSet<Double>()
    for (l in layers) when (l) {
        is Bars -> l.x.forEach { s.add(it) }
        is Lines -> l.x.forEach { s.add(it) }
        is Dots -> l.x.forEach { s.add(it) }
        is Boxes -> l.x.forEach { s.add(it) }
        is Violins -> l.x.forEach { s.add(it) }
        else -> {}
    }
    return s.filter { !it.isNaN() }.toDoubleArray()
}

// ------------------------------------------------------------------------------------------------ composable
/** General chart: any mix of layers, optional right axis, tap or drag to read values. */
@Composable
fun XYChart(
    title: String, layers: List<Layer>, modifier: Modifier = Modifier, x: Axis = Axis(), y: Axis = Axis(), y2: Axis? = null,
    height: Dp = 230.dp, note: String? = null, yDecimals: Int = 1,
) {
    val pal = LocalPal.current
    val tm = rememberTextMeasurer()
    val density = LocalDensity.current
    val anch = remember(layers) { anchors(layers) }
    var sel by remember(layers) { mutableStateOf(Double.NaN) }
    val tipFmt = { v: Double -> if (yDecimals == 0) String.format(Locale.US, "%,.0f", v) else defFmt(v) }

    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        val named = layers.filter { it.name != null }.distinctBy { it.name }
        if (named.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (l in named) {
                Cv(Modifier.size(9.dp)) { drawCircle(l.color) }
                Text(l.name ?: "", style = MaterialTheme.typography.labelSmall, color = pal.fg.copy(alpha = .8f))
            }
        }
        val tip = if (sel.isNaN()) null else (listOf(x.fmt(sel)) + layers.mapNotNull { tipFor(it, sel, tipFmt) }).joinToString("   ")
        Text(tip ?: " ", style = MaterialTheme.typography.labelSmall, color = pal.fg, maxLines = 2)

        val hasY2 = y2 != null
        val hasBars0 = layers.any { it is Bars && it.axis == 0 }; val hasBars1 = layers.any { it is Bars && it.axis == 1 }
        // the left margin is just as wide as the widest y label, so the plot area keeps every spare pixel
        val axStyle = TextStyle(fontSize = 10.sp)
        val leftPx = remember(layers, y) {
            val sc = scaleOf(yExtent(layers, 0), y, hasBars0, 0f, 1f, true)
            val w = (y.ticks ?: niceTicks(sc.lo, sc.hi)).filter { it >= sc.lo && it <= sc.hi }.maxOfOrNull { tm.measure(y.fmt(it), axStyle).size.width } ?: 0
            w + with(density) { 8.dp.toPx() }
        }
        val rightPx = remember(layers, y2) {
            if (y2 == null) with(density) { 8.dp.toPx() } else {
                val sc = scaleOf(yExtent(layers, 1), y2, hasBars1, 0f, 1f, true)
                val w = (y2.ticks ?: niceTicks(sc.lo, sc.hi)).filter { it >= sc.lo && it <= sc.hi }.maxOfOrNull { tm.measure(y2.fmt(it), axStyle).size.width } ?: 0
                w + with(density) { 10.dp.toPx() }
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(height * 1.15f)
                .pointerInput(layers) {
                    detectTapGestures { o ->
                        val g = Geo(size.width.toFloat(), size.height.toFloat(), this, leftPx, rightPx)
                        val e = xExtent(layers); if (!e.ok || anch.isEmpty()) return@detectTapGestures
                        val sc = Scale(x.min ?: (e.lo - (if (e.hi > e.lo) 0.0 else 1.0)), x.max ?: (e.hi + (if (e.hi > e.lo) 0.0 else 1.0)), g.left, g.right)
                        val xv = sc.inv(o.x); sel = anch.minByOrNull { abs(it - xv) } ?: Double.NaN
                    }
                }
                .pointerInput(layers) {
                    detectHorizontalDragGestures { ch, _ ->
                        val g = Geo(size.width.toFloat(), size.height.toFloat(), this, leftPx, rightPx)
                        val e = xExtent(layers); if (!e.ok || anch.isEmpty()) return@detectHorizontalDragGestures
                        val sc = Scale(x.min ?: (e.lo - (if (e.hi > e.lo) 0.0 else 1.0)), x.max ?: (e.hi + (if (e.hi > e.lo) 0.0 else 1.0)), g.left, g.right)
                        val xv = sc.inv(ch.position.x); sel = anch.minByOrNull { abs(it - xv) } ?: Double.NaN
                    }
                },
        ) {
            val g = Geo(size.width, size.height, Density(density.density, density.fontScale), leftPx, rightPx)
            val ex = xExtent(layers)
            if (!ex.ok) { drawText(tm, "no data", Offset(g.left, g.top + 20f), TextStyle(color = pal.fg.copy(alpha = .6f), fontSize = 12.sp)); return@Canvas }
            val padX = if (layers.any { it is Dots } && x.min == null && x.max == null) (ex.hi - ex.lo) * 0.03 else 0.0
            val xlo = (x.min ?: ex.lo) - padX; val xhi = (x.max ?: ex.hi) + padX
            val xs = if (xhi > xlo) Scale(xlo, xhi, g.left, g.right) else Scale(xlo - 1, xhi + 1, g.left, g.right)
            val ys0 = scaleOf(yExtent(layers, 0), y, hasBars0, g.bottom, g.top, true)
            val ys1 = if (y2 != null) scaleOf(yExtent(layers, 1), y2, hasBars1, g.bottom, g.top, true) else ys0
            val style = TextStyle(color = pal.fg.copy(alpha = .7f), fontSize = 10.sp)

            for (t in y.ticks ?: niceTicks(ys0.lo, ys0.hi)) {
                if (t < ys0.lo || t > ys0.hi) continue
                val py = ys0.map(t)
                drawLine(pal.grid, Offset(g.left, py), Offset(g.right, py), 1f)
                val s = y.fmt(t); val r = tm.measure(s, style)
                drawText(tm, s, Offset(g.left - r.size.width - 4.dp.toPx(), py - r.size.height / 2f), style)
            }
            if (y2 != null) for (t in y2.ticks ?: niceTicks(ys1.lo, ys1.hi)) {
                if (t < ys1.lo || t > ys1.hi) continue
                drawText(tm, y2.fmt(t), Offset(g.right + 4.dp.toPx(), ys1.map(t) - 6.dp.toPx()), style)
            }
            val sample = tm.measure(x.fmt((xs.lo + xs.hi) / 2), style).size.width.coerceAtLeast(1)
            val nTicks = ((g.right - g.left) / (sample * 1.5f)).toInt().coerceIn(2, 8)
            for (t in x.ticks ?: niceTicks(xs.lo, xs.hi, nTicks)) {
                if (t < xs.lo || t > xs.hi) continue
                val px = xs.map(t); val s = x.fmt(t); val r = tm.measure(s, style)
                drawLine(pal.grid, Offset(px, g.top), Offset(px, g.bottom), 1f)
                drawText(tm, s, Offset(min(max(px - r.size.width / 2f, 0f), size.width - r.size.width), g.bottom + 3.dp.toPx()), style)
            }
            clipRect(g.left, g.top, g.right, g.bottom) {
                for (l in layers) drawLayer(l, xs, if (l.axis == 1) ys1 else ys0, g)
                if (!sel.isNaN()) drawLine(pal.fg.copy(alpha = .5f), Offset(xs.map(sel), g.top), Offset(xs.map(sel), g.bottom), 1.2f)
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}
