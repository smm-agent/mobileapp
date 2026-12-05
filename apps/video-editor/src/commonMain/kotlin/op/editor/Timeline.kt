package op.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import op.mark
import op.ui.kit.LocalPictures
import openpost.data.VideoNote
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun noteColor(status: String): Color = when (status) {
    "done" -> Color(0xFF34C77B)
    "declined" -> Color(0xFFE5484D)
    else -> Color(0xFFF5A524)
}

private const val FRAMES_TOP = 30
private const val FRAMES_HEIGHT = 56
private const val NOTES_TOP = 2
private const val WAVE_TOP = FRAMES_TOP + FRAMES_HEIGHT + 4
private const val WAVE_HEIGHT = 36

/**
 * The tracks under a fixed white playhead in the middle: the edits above, the frames, the sound below. A drag
 * moves the video; with «Сдвинуть» it moves the chosen edit, and its ends can be dragged to stretch it.
 */
@Composable
internal fun Timeline(s: EditorState, modifier: Modifier = Modifier) {
    val position by s.player.positionMs.collectAsState()
    val pictures = LocalPictures.current
    val media = s.media
    val conn = s.conn
    val duration = s.duration
    BoxWithConstraints(modifier.fillMaxWidth().height((WAVE_TOP + WAVE_HEIGHT + 4).dp).clipToBounds().mark("editor:timeline")) {
        val density = LocalDensity.current
        val pps = with(density) { 44.dp.toPx() }
        val center = with(density) { maxWidth.toPx() } / 2f
        val now = position / 1000.0
        val origin = center - (now * pps).toFloat()

        // Frames of the storyboard sprite, one tile every interval.
        val board = media?.av?.storyboard
        if (board != null && pictures != null && conn != null && board.count > 0) {
            val painter = rememberAsyncImagePainter(pictures.absolute(conn, board.url), pictures.loader)
            val step = board.intervalSec
            val tileWidth = (step * pps).toFloat()
            val first = (((-origin) / tileWidth).toInt() - 1).coerceAtLeast(0)
            val last = (((center * 2 - origin) / tileWidth).toInt() + 1).coerceAtMost(board.count - 1)
            for (i in first..last) {
                val h = FRAMES_HEIGHT.dp
                val w = with(density) { tileWidth.toDp() }
                // The tile is scaled to cover its slot; the sprite is shifted so that this tile shows.
                val scale = maxOf(w / board.tileW.dp, h / board.tileH.dp)
                val tw = board.tileW.dp * scale
                val th = board.tileH.dp * scale
                Box(Modifier.offset { IntOffset((origin + i * tileWidth).roundToInt(), with(density) { FRAMES_TOP.dp.roundToPx() }) }.size(w, h).clipToBounds()) {
                    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
                        Image(
                            painter, null,
                            Modifier.offset(x = -(tw * (i % board.cols)) - (tw - w) / 2, y = -(th * (i / board.cols)) - (th - h) / 2).requiredSize(tw * board.cols, th * board.rows),
                            contentScale = ContentScale.FillBounds,
                        )
                    }
                }
            }
        }

        val current by rememberUpdatedState(s.shown)
        val selected by rememberUpdatedState(s.note)
        val moving by rememberUpdatedState(s.view == "move" || s.view == "range")
        var shift by remember { mutableStateOf(0.0 to 0.0) }
        var dragging by remember { mutableStateOf<String?>(null) }

        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(pps, center) {
                    detectTapGestures { at ->
                        val time = (at.x - (center - (s.now * pps).toFloat())) / pps
                        val onNotes = at.y < FRAMES_TOP.dp.toPx() + 6.dp.toPx()
                        val hit = current.filter { time >= it.startSec - 0.35 && time <= (it.endSec ?: it.startSec) + 0.35 }.minByOrNull { abs(it.startSec - time) }
                        if (onNotes && hit != null) s.select(hit.id)
                        else s.player.seekTo((time.toDouble().coerceIn(0.0, duration) * 1000).toLong())
                    }
                }
                .pointerInput(pps, center) {
                    var edge: String? = null
                    detectHorizontalDragGestures(
                        onDragStart = { at ->
                            s.player.pause()
                            val n = selected
                            val x0 = center - (s.now * pps).toFloat()
                            edge = null
                            if (n != null && s.editable) {
                                val from = x0 + (n.startSec * pps).toFloat()
                                val to = x0 + ((n.endSec ?: n.startSec) * pps).toFloat()
                                val grab = 22.dp.toPx()
                                edge = when {
                                    n.endSec != null && abs(at.x - from) < grab && at.y < FRAMES_TOP.dp.toPx() -> "start"
                                    n.endSec != null && abs(at.x - to) < grab && at.y < FRAMES_TOP.dp.toPx() -> "end"
                                    moving -> "move"
                                    else -> null
                                }
                            }
                            dragging = edge
                            shift = 0.0 to 0.0
                        },
                        onHorizontalDrag = { _, dx ->
                            val sec = (dx / pps).toDouble()
                            when (edge) {
                                "start" -> shift = (shift.first + sec) to shift.second
                                "end" -> shift = shift.first to (shift.second + sec)
                                "move" -> shift = (shift.first + sec) to (shift.second + sec)
                                else -> s.player.seekTo(((s.now - sec).coerceIn(0.0, duration) * 1000).toLong())
                            }
                        },
                        onDragEnd = {
                            val n = selected
                            if (n != null && edge != null) s.retime(n, n.startSec + shift.first, n.endSec?.let { it + shift.second })
                            dragging = null
                            shift = 0.0 to 0.0
                        },
                    )
                },
        ) {
            val x0 = center - (now * pps).toFloat()
            // Seconds.
            for (sec in 0..duration.toInt()) {
                val x = x0 + sec * pps
                drawCircle(Color(0xFF5A5A62), 1.5.dp.toPx(), Offset(x, (FRAMES_TOP - 5).dp.toPx()))
            }
            // The edits: a dot for a moment, a bar for a span.
            fun place(n: VideoNote): Pair<Double, Double?> =
                if (dragging != null && n.id == s.selected) (n.startSec + shift.first) to n.endSec?.let { it + shift.second } else n.startSec to n.endSec
            val chosen = s.selected
            current.forEach { n ->
                val (from, to) = place(n)
                val x = x0 + (from * pps).toFloat()
                val color = noteColor(n.status)
                val top = NOTES_TOP.dp.toPx()
                val h = 16.dp.toPx()
                if (to == null) {
                    drawCircle(color, 7.dp.toPx(), Offset(x, top + h / 2))
                    if (n.id == chosen) drawCircle(Color.White, 9.dp.toPx(), Offset(x, top + h / 2), style = Stroke(2.dp.toPx()))
                } else {
                    val w = ((to - from) * pps).toFloat()
                    drawRoundRect(color.copy(alpha = 0.9f), Offset(x, top), Size(w, h), CornerRadius(5.dp.toPx()))
                    if (n.id == chosen) {
                        drawRoundRect(Color.White, Offset(x, top), Size(w, h), CornerRadius(5.dp.toPx()), style = Stroke(2.dp.toPx()))
                        drawRect(Color.White, Offset(x - 3.dp.toPx(), top - 1.dp.toPx()), Size(6.dp.toPx(), h + 2.dp.toPx()))
                        drawRect(Color.White, Offset(x + w - 3.dp.toPx(), top - 1.dp.toPx()), Size(6.dp.toPx(), h + 2.dp.toPx()))
                    }
                }
            }
            s.rangeFrom?.let { from ->
                val x = x0 + (from * pps).toFloat()
                drawRect(Color.White.copy(alpha = 0.3f), Offset(minOf(x, center), NOTES_TOP.dp.toPx()), Size(abs(center - x), 16.dp.toPx()))
            }
            // The sound.
            media?.waveform?.let { wave ->
                val mid = (WAVE_TOP + WAVE_HEIGHT / 2).dp.toPx()
                val bar = (wave.bucketSec * pps).toFloat()
                val top = wave.peaks.maxOrNull()?.takeIf { it > 0f } ?: 1f
                val first = ((-x0) / bar).toInt().coerceAtLeast(0)
                val last = ((size.width - x0) / bar).toInt().coerceAtMost(wave.peaks.size - 1)
                for (i in first..last) {
                    val h = (wave.peaks[i] / top) * WAVE_HEIGHT.dp.toPx()
                    drawRect(Color(0xFF6E6E78), Offset(x0 + i * bar, mid - h / 2), Size((bar * 0.7f).coerceAtLeast(1f), h.coerceAtLeast(1f)))
                }
            }
            drawRect(Color.White, Offset(center - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
        Box(Modifier.offset(x = maxWidth / 2).width(1.dp).background(Color.Transparent))
    }
}
