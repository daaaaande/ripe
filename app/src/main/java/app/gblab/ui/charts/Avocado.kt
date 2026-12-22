package app.gblab.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

private val SKIN = Color(0xFF3F6212)
private val FLESH = Color(0xFF9CCC3C)
private val CREAM = Color(0xFFF1E58A)
private val PIT = Color(0xFF92400E)

/** The avocado outline from the R app's SVG (viewBox 64 x 80), scaled by [u] units per SVG unit. */
private fun avocadoPath(u: Float): Path = Path().apply {
    moveTo(32 * u, 3 * u)
    cubicTo(24 * u, 3 * u, 20 * u, 12 * u, 19 * u, 22 * u)
    cubicTo(18 * u, 28 * u, 10 * u, 33 * u, 10 * u, 49 * u)
    cubicTo(10 * u, 66 * u, 20 * u, 77 * u, 32 * u, 77 * u)
    cubicTo(44 * u, 77 * u, 54 * u, 66 * u, 54 * u, 49 * u)
    cubicTo(54 * u, 33 * u, 46 * u, 28 * u, 45 * u, 22 * u)
    cubicTo(44 * u, 12 * u, 40 * u, 3 * u, 32 * u, 3 * u)
    close()
}

/**
 * R: avocado_svg. The day's three goals (steps, active minutes, sleep) average into one fill level p; the avocado ripens from the
 * pit outwards: pit, cream, flesh, skin, one quarter of p each. Dashed ghost outlines show what is still missing.
 */
@Composable
fun Avocado(p: Double, perfect: Boolean = false, modifier: Modifier = Modifier) {
    val pal = LocalPal.current
    Canvas(modifier) {
        val u = min(this.size.width / 64f, this.size.height / 80f)
        translate((this.size.width - 64f * u) / 2f, (this.size.height - 80f * u) / 2f) {
            fun st(k: Int): Float = (p * 4 - k).coerceIn(0.0, 1.0).toFloat()
            val outline = avocadoPath(u)
            drawPath(outline, pal.fg.copy(alpha = .10f))
            drawPath(outline, pal.fg.copy(alpha = .45f), style = Stroke(1.4f * u))
            // the outline's centre (32, 40) is moved to (cx, cy) and scaled by k
            fun shape(cx: Float, cy: Float, k: Float, paint: DrawScope.() -> Unit) =
                translate(cx * u - k * 32 * u, cy * u - k * 40 * u) { scale(k, Offset.Zero) { paint() } }
            fun layer(cx: Float, cy: Float, s: Float, k: Int, col: Color) {
                val f = st(k)
                val dash = Stroke(0.9f * u / s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * u, 2f * u)))
                if (k > 0 && f < 1f) shape(cx, cy, s) { drawPath(outline, pal.fg.copy(alpha = .28f), style = dash) }
                if (f > 0f) shape(cx, cy, s * f) { drawPath(outline, col) }
            }
            layer(32f, 40f, 1.0f, 3, SKIN)
            layer(32f, 42f, 0.9f, 2, FLESH)
            layer(32f, 50f, 0.62f, 1, CREAM)
            drawCircle(pal.fg.copy(alpha = .18f), 9.5f * u, Offset(32 * u, 52 * u))
            if (st(0) > 0f) drawCircle(PIT, 9.5f * u * st(0), Offset(32 * u, 52 * u))
            if (perfect) drawCircle(pal.pal[5], 3.2f * u, Offset(52 * u, 10 * u))
        }
    }
}

/** R: toast_svg. Avocado toast for a streak of perfect days (viewBox 80 x 74). */
@Composable
fun Toast(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size, size * 0.925f)) {
        val u = this.size.width / 80f
        val outer = Path().apply {
            moveTo(12 * u, 66 * u); lineTo(12 * u, 32 * u)
            cubicTo(3 * u, 29 * u, 4 * u, 8 * u, 24 * u, 9 * u)
            cubicTo(31 * u, 2 * u, 49 * u, 2 * u, 56 * u, 9 * u)
            cubicTo(76 * u, 8 * u, 77 * u, 29 * u, 68 * u, 32 * u)
            lineTo(68 * u, 66 * u); close()
        }
        val inner = Path().apply {
            moveTo(19 * u, 61 * u); lineTo(19 * u, 30 * u)
            cubicTo(13 * u, 28 * u, 14 * u, 16 * u, 26 * u, 16 * u)
            cubicTo(32 * u, 11 * u, 48 * u, 11 * u, 54 * u, 16 * u)
            cubicTo(66 * u, 16 * u, 67 * u, 28 * u, 61 * u, 30 * u)
            lineTo(61 * u, 61 * u); close()
        }
        drawPath(outer, Color(0xFFE9C17A)); drawPath(outer, Color(0xFFB9823F), style = Stroke(2.5f * u))
        drawPath(inner, Color(0xFFF4D79B))
        fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, c: Color) = drawOval(c, Offset((cx - rx) * u, (cy - ry) * u), Size(2 * rx * u, 2 * ry * u))
        ellipse(40f, 42f, 16f, 21f, SKIN); ellipse(40f, 43f, 13f, 18f, Color(0xFFD9F99D))
        drawCircle(PIT, 7f * u, Offset(40 * u, 48 * u))
    }
}
