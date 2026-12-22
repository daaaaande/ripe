package app.gblab.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

fun fmtNum(v: Double, decimals: Int): String =
    if (v.isNaN()) "-" else String.format(Locale.US, "%,.${decimals}f", v)

/** Simple tappable bar chart drawn on a Canvas; NaN values leave a gap. Tap a bar to read its value. */
@Composable
fun BarChart(
    title: String,
    values: List<Double>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    goal: Double? = null,
    decimals: Int = 0,
    unit: String = "",
) {
    var sel by remember(values) { mutableIntStateOf(-1) }
    val tm = rememberTextMeasurer()
    val fg = MaterialTheme.colorScheme.onSurface
    val goalColor = MaterialTheme.colorScheme.secondary
    Column(modifier) {
        val head = if (sel in values.indices && !values[sel].isNaN()) "$title  -  ${labels[sel]}: ${fmtNum(values[sel], decimals)} $unit" else title
        Text(head, style = MaterialTheme.typography.titleSmall, color = fg)
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).pointerInput(values) {
                detectTapGestures { off ->
                    if (values.isNotEmpty()) sel = (off.x / (size.width / values.size.toFloat())).toInt().coerceIn(0, values.size - 1)
                }
            },
        ) {
            val n = values.size
            if (n == 0) return@Canvas
            val axis = 16.dp.toPx()
            val h = size.height - axis
            val top = maxOf(values.filter { !it.isNaN() }.maxOrNull() ?: 0.0, goal ?: 0.0, 1e-9) * 1.1
            val slot = size.width / n
            val bw = slot * 0.68f
            drawLine(fg.copy(alpha = .25f), Offset(0f, h), Offset(size.width, h), 1.dp.toPx())
            for (i in 0 until n) {
                val v = values[i]
                if (!v.isNaN()) {
                    val bh = (v / top * h).toFloat()
                    drawRoundRect(
                        color = if (i == sel) color else color.copy(alpha = .75f),
                        topLeft = Offset(i * slot + (slot - bw) / 2f, h - bh),
                        size = Size(bw, bh), cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
                val every = if (n > 16) 3 else if (n > 9) 2 else 1
                if (i % every == 0) drawText(tm, labels[i], Offset(i * slot, h + 2.dp.toPx()), TextStyle(color = fg.copy(alpha = .7f), fontSize = 10.sp))
            }
            if (goal != null) {
                val y = (h - goal / top * h).toFloat()
                drawLine(goalColor, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
            }
        }
    }
}
