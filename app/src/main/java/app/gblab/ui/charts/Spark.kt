package app.gblab.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Tiny trend line without axes (NaN leaves a gap). The last valid point is marked. */
@Composable
fun Spark(values: DoubleArray, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val ok = values.indices.filter { !values[it].isNaN() }
        if (ok.size < 2) return@Canvas
        val lo = ok.minOf { values[it] }; val hi = ok.maxOf { values[it] }
        val pad = 4.dp.toPx(); val w = size.width - 2 * pad; val h = size.height - 2 * pad
        fun pt(i: Int): Offset {
            val fx = if (values.size > 1) i / (values.size - 1f) else 0f
            val fy = if (hi > lo) ((values[i] - lo) / (hi - lo)).toFloat() else 0.5f
            return Offset(pad + fx * w, pad + (1f - fy) * h)
        }
        val path = Path(); var pen = false
        for (i in values.indices) {
            if (values[i].isNaN()) { pen = false; continue }
            val p = pt(i)
            if (pen) path.lineTo(p.x, p.y) else { path.moveTo(p.x, p.y); pen = true }
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 3.dp.toPx(), pt(ok.last()))
    }
}
