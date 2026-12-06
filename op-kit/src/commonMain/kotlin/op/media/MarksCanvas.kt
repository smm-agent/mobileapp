package op.media

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * The marks over a native video view, where Compose can draw on top (Android, iOS). The picture of [ratio]
 * (width / height) is fitted inside the box, as the players place it.
 */
@Composable
internal fun MarksCanvas(marks: List<FrameMark>, ratio: Float, modifier: Modifier) {
    Canvas(modifier) {
        val wide = size.width / size.height > ratio
        val w = if (wide) size.height * ratio else size.width
        val h = if (wide) size.height else size.width / ratio
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        marks.forEach { m ->
            val color = Color(m.argb)
            val cx = left + m.x / 100f * w
            val cy = top + m.y / 100f * h
            if (m.w >= 1f && m.h >= 1f) {
                val mw = m.w / 100f * w
                val mh = m.h / 100f * h
                drawRect(color.copy(alpha = 0.18f), Offset(cx - mw / 2, cy - mh / 2), Size(mw, mh))
                drawRect(color, Offset(cx - mw / 2, cy - mh / 2), Size(mw, mh), style = Stroke(2.dp.toPx()))
            } else {
                drawCircle(color, 7.dp.toPx(), Offset(cx, cy))
                drawCircle(Color.White, 9.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx()))
            }
        }
    }
}
