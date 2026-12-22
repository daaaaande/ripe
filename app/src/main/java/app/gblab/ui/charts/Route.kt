package app.gblab.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.gblab.core.fillGaps
import app.gblab.core.qq
import app.gblab.data.Tiles
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun worldX(lon: Double) = (lon + 180.0) / 360.0
private fun worldY(lat: Double): Double {
    val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    return (1 - ln(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2
}

/**
 * GPS track coloured by a value along the route, in Web Mercator so it lines up with map tiles. Pinch to zoom, drag when zoomed
 * (or use the buttons). Without [tiles] the route is drawn alone (offline); with [tiles] the OpenStreetMap tiles are downloaded once and cached.
 */
@Composable
fun RouteMap(
    title: String, lat: DoubleArray, lon: DoubleArray, values: DoubleArray, valueLabel: String,
    reverse: Boolean = false, tiles: Boolean = false, modifier: Modifier = Modifier, unit: String = "", decimals: Int = 0,
) {
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val stops = listOf(Color(0xFF2563EB), Color(0xFF06B6D4), Color(0xFF22C55E), Color(0xFFFACC15), Color(0xFFEF4444))   // low -> high
    fun ramp(f: Float): Color { val p = f.coerceIn(0f, 1f) * (stops.size - 1); val i = min(p.toInt(), stops.size - 2); return lerp(stops[i], stops[i + 1], p - i) }
    val ok = lat.indices.filter { !lat[it].isNaN() && !lon[it].isNaN() }
    val filled = fillGaps(values)
    val lo = qq(values, .05); val hi = qq(values, .95)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val loaded = remember(lat) { mutableStateMapOf<String, ImageBitmap>() }
    var failed by remember(lat) { mutableStateOf(false) }
    var zoom by remember(lat) { mutableFloatStateOf(1f) }
    var cxW by remember(lat) { mutableStateOf(Double.NaN) }
    var cyW by remember(lat) { mutableStateOf(Double.NaN) }

    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = pal.fg)
        if (ok.size < 2) { Text("No GPS track for this workout.", style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .7f)); return@Column }
        val wx = DoubleArray(lat.size) { if (lat[it].isNaN() || lon[it].isNaN()) Double.NaN else worldX(lon[it]) }
        val wy = DoubleArray(lat.size) { if (lat[it].isNaN() || lon[it].isNaN()) Double.NaN else worldY(lat[it]) }
        val x0 = ok.minOf { wx[it] }; val x1 = ok.maxOf { wx[it] }; val y0 = ok.minOf { wy[it] }; val y1 = ok.maxOf { wy[it] }
        val cx0 = (x0 + x1) / 2; val cy0 = (y0 + y1) / 2
        val pad = with(density) { 14.dp.toPx() }
        val w = size.width.toFloat(); val h = size.height.toFloat()
        val s = if (w > 0f) min((w - 2 * pad) / max(x1 - x0, 1e-9), (h - 2 * pad) / max(y1 - y0, 1e-9)) else 1.0   // pixels per world unit when fitted
        val s2 = s * zoom                                                                                          // ... at the current zoom
        val cx = if (cxW.isNaN()) cx0 else cxW; val cy = if (cyW.isNaN()) cy0 else cyW
        val left = cx - (w / 2.0) / s2; val right = cx + (w / 2.0) / s2; val top = cy - (h / 2.0) / s2; val bottom = cy + (h / 2.0) / s2
        var z = if (s2 > 256) (ln(s2 / 256.0) / ln(2.0)).roundToInt() + 1 else 1
        z = z.coerceIn(1, 18)
        fun range(zz: Int): List<IntArray> {
            val n = 1 shl zz
            val out = ArrayList<IntArray>()
            for (ty in floor(top * n).toInt()..floor(bottom * n).toInt()) for (tx in floor(left * n).toInt()..floor(right * n).toInt()) out.add(intArrayOf(zz, tx, ty))
            return out
        }
        var need = if (tiles && w > 0f) range(z) else emptyList()
        while (need.size > 30 && z > 1) { z--; need = range(z) }
        val key = need.joinToString(";") { it.joinToString("/") }
        LaunchedEffect(tiles, key) {
            if (tiles && need.isNotEmpty()) withContext(Dispatchers.IO) {
                for (t in need) {
                    val k = t.joinToString("/")
                    if (k in loaded) continue
                    val b = Tiles.get(ctx, t[0], t[1], t[2])
                    if (b != null) loaded[k] = b else failed = true
                }
            }
        }

        Canvas(
            Modifier.fillMaxWidth().height(380.dp).clipToBounds().onSizeChanged { size = it }
                .pointerInput(s) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val ev = awaitPointerEvent()
                            // two fingers always zoom; one finger drags the map only when zoomed in, otherwise the page scrolls
                            if (ev.changes.size >= 2 || zoom > 1.02f) {
                                val zc = ev.calculateZoom(); val p = ev.calculatePan(); val c = ev.calculateCentroid()
                                if (c.isSpecified && (zc != 1f || p != Offset.Zero)) {
                                    val sOld = s * zoom
                                    val ccx = if (cxW.isNaN()) cx0 else cxW; val ccy = if (cyW.isNaN()) cy0 else cyW
                                    val wxp = ccx + (c.x - size.width / 2f) / sOld; val wyp = ccy + (c.y - size.height / 2f) / sOld
                                    val nz = (zoom * zc).coerceIn(1f, 24f); val sNew = s * nz
                                    cxW = wxp - (c.x - size.width / 2f) / sNew - p.x / sNew
                                    cyW = wyp - (c.y - size.height / 2f) / sNew - p.y / sNew
                                    zoom = nz
                                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                },
        ) {
            fun at(i: Int) = Offset((w / 2.0 + (wx[i] - cx) * s2).toFloat(), (h / 2.0 + (wy[i] - cy) * s2).toFloat())
            if (tiles) {
                for (t in need) {
                    val img = loaded[t.joinToString("/")] ?: continue
                    val n = (1 shl t[0]).toDouble()
                    val px = (w / 2.0 + (t[1] / n - cx) * s2).toFloat(); val py = (h / 2.0 + (t[2] / n - cy) * s2).toFloat(); val sz = (s2 / n).toFloat()
                    drawImage(img, dstOffset = IntOffset(px.roundToInt(), py.roundToInt()), dstSize = IntSize((sz + 1f).roundToInt(), (sz + 1f).roundToInt()))
                }
            }
            // an outline underneath everything first, so the colours are never darkened by neighbouring segments
            if (tiles) for (k in 1 until ok.size) drawLine(Color.Black.copy(alpha = .55f), at(ok[k - 1]), at(ok[k]), 7.dp.toPx(), StrokeCap.Round)
            for (k in 1 until ok.size) {
                val a = ok[k - 1]; val b = ok[k]
                val v = filled.getOrElse(b) { Double.NaN }
                var f = if (v.isNaN() || !(hi > lo)) 0.5f else ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat()
                if (reverse) f = 1f - f
                drawLine(ramp(f), at(a), at(b), 4.5.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(Color(0xFF22C55E), 6.dp.toPx(), at(ok.first())); drawCircle(Color(0xFFF8FAFC), 6.dp.toPx(), at(ok.last()), style = Stroke(3.dp.toPx()))
        }
        // colour bar with the real values
        if (hi > lo) {
            Text(valueLabel + (if (unit.isNotEmpty()) " ($unit)" else ""), style = MaterialTheme.typography.labelMedium, color = pal.fg)
            val barColors = if (reverse) stops.reversed() else stops
            Canvas(Modifier.fillMaxWidth().height(12.dp)) { drawRoundRect(Brush.horizontalGradient(barColors), cornerRadius = CornerRadius(6.dp.toPx())) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (f in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) Text(String.format(java.util.Locale.US, "%.${decimals}f", lo + f * (hi - lo)), style = MaterialTheme.typography.labelSmall, color = pal.fg.copy(alpha = .8f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { zoom = min(24f, zoom * 1.7f) }) { Text("+") }
            OutlinedButton(onClick = { zoom = max(1f, zoom / 1.7f); if (zoom <= 1.01f) { zoom = 1f; cxW = Double.NaN; cyW = Double.NaN } }) { Text("\u2212") }
            TextButton(onClick = { zoom = 1f; cxW = Double.NaN; cyW = Double.NaN }) { Text("Fit route") }
        }
        val tileNote = if (!tiles) "Map tiles are off (Data > Maps). " else if (failed && loaded.isEmpty()) "Map tiles could not be loaded (offline?). " else "Map data \u00A9 OpenStreetMap contributors. "
        Text("Colours span the 5th to 95th percentile of the values. Green dot = start, white ring = finish. Pinch to zoom, drag when zoomed in. $tileNote",
            style = MaterialTheme.typography.bodySmall, color = pal.fg.copy(alpha = .6f))
    }
}
