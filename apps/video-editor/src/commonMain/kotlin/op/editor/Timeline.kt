package op.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.rememberAsyncImagePainter
import com.composables.icons.lucide.Image as ImageIcon
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.Music
import com.composables.icons.lucide.Puzzle
import com.composables.icons.lucide.Type as TypeIcon
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Text
import op.i18n.tr
import op.mark
import op.ui.kit.LocalPictures
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun noteColor(status: String): Color = when (status) {
    "done" -> Color(0xFF34C77B)
    "declined" -> Color(0xFFE5484D)
    else -> Color(0xFFF5A524)
}

/** The colour of an edit's kind, as the site's timeline: violet, sky, emerald, orange, pink (Tailwind 500). */
internal fun kindArgb(kind: String): Long = when (kind) {
    "text" -> 0xFF0EA5E9
    "image" -> 0xFF10B981
    "audio" -> 0xFFF97316
    "chunk" -> 0xFFEC4899
    else -> 0xFF8B5CF6
}

internal fun kindColor(kind: String): Color = Color(kindArgb(kind))

private fun kindIcon(kind: String): ImageVector = when (kind) {
    "text" -> Lucide.TypeIcon
    "image" -> Lucide.ImageIcon
    "audio" -> Lucide.Music
    "chunk" -> Lucide.Puzzle
    else -> Lucide.MessageSquare
}

// Heights of the tracks, dp, top to bottom — the site's order: ruler, frames, scenes, subtitles, sound, edits.
private const val RULER_H = 10
private const val FRAMES_H = 44
private const val SCENES_H = 22
private const val SUBS_H = 20
private const val WAVE_H = 30
private const val LANE_H = 20
private const val MAX_LANES = 4
private const val GAP = 2

/** A point edit still takes this much room, as on the site. */
private const val MIN_BAR = 14

/** Where each track is, dp from the top; -1 — there is no such track. */
private data class Tracks(val frames: Int, val scenes: Int, val subs: Int, val wave: Int, val notes: Int, val lanes: Int) {
    val height: Int get() = notes + lanes * LANE_H + 4
}

/** One bar of the edits' track: an edit or the draft being written. */
private data class Bar(
    val id: String,
    val kind: String,
    /** open | done | declined | draft */
    val status: String,
    val start: Double,
    /** Where the bar ends: its end, a sound's length; null — a point. */
    val end: Double?,
    val ghost: Boolean,
    val label: String,
)

/** Greedy lanes, so overlapping edits don't cover each other (the site's `lanesOf`). */
private fun lanesOf(bars: List<Bar>, minSec: Double): Map<String, Int> {
    val ends = mutableListOf<Double>()
    val out = HashMap<String, Int>()
    for (b in bars.sortedBy { it.start }) {
        val end = maxOf(b.end ?: b.start, b.start + minSec)
        var lane = ends.indexOfFirst { it <= b.start }
        if (lane < 0) {
            lane = ends.size
            ends += end
        } else ends[lane] = end
        out[b.id] = lane.coerceAtMost(MAX_LANES - 1)
    }
    return out
}

private val SceneA = Color(0xFF475569)
private val SceneB = Color(0xFF334155)
private val SubBg = Color(0xFF78350F)
private val SubText = Color(0xFFFEF3C7)
private val Wave = Color(0xFF22D3EE)
private val Label = Color(0xFF9A9AA3)
private val small = TextStyle(fontSize = 10.sp, lineHeight = 12.sp)

/**
 * The tracks of the site's timeline under a fixed white playhead in the middle: frames, the agent's scenes and
 * subtitles, the sound, and the edits in lanes coloured by their kind (those of another cut faded). A drag moves
 * the video; with «Сдвинуть» it moves the chosen edit, and its ends can be dragged to stretch it.
 */
@Composable
internal fun Timeline(s: EditorState, modifier: Modifier = Modifier) {
    val position by s.player.positionMs.collectAsState()
    val pictures = LocalPictures.current
    val media = s.media
    val conn = s.conn
    val duration = s.duration
    val board = media?.av?.storyboard?.takeIf { it.count > 0 }
    val edit = s.edit
    val wave = media?.waveform?.takeIf { it.peaks.isNotEmpty() }

    var shift by remember { mutableStateOf(0.0 to 0.0) }
    var dragging by remember { mutableStateOf<String?>(null) }
    val chosen = s.selected

    val bars = buildList {
        val draftId = s.draft?.id
        s.timeline.filter { it.id != draftId }.forEach { n ->
            val (start, end) = s.timeOf(n)
            val label = listOfNotNull(n.chunk?.name?.takeIf { it.isNotBlank() }, n.text?.takeIf { it.isNotBlank() }, n.asset?.name?.takeIf { it.isNotBlank() })
                .firstOrNull() ?: kindName(n.kind)
            val bar = Bar(n.id, n.kind, n.status, start, s.drawEnd(n), s.ghost(n), label)
            // While it is dragged, the chosen edit is where the finger has it.
            add(
                if (dragging != null && n.id == chosen) bar.copy(start = start + shift.first, end = if (n.kind == "audio") bar.end?.let { it + shift.first } else end?.let { it + shift.second })
                else bar,
            )
        }
        s.draft?.let { d ->
            val end = if (d.kind == "audio") d.end ?: (d.start + 5.0) else d.end
            add(Bar("draft", d.kind, "draft", d.start, end, false, d.text.ifBlank { tr("новая правка") }))
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val pps = with(density) { 44.dp.toPx() }
        val lanes = lanesOf(bars, with(density) { MIN_BAR.dp.toPx() } / pps.toDouble())
        val tracks = run {
            var y = RULER_H
            fun take(present: Boolean, h: Int): Int = if (!present) -1 else y.also { y += h + GAP }
            val frames = take(board != null, FRAMES_H)
            val scenes = take(edit.scenes.isNotEmpty(), SCENES_H)
            val subs = take(edit.subtitles.isNotEmpty(), SUBS_H)
            val waveTop = take(wave != null, WAVE_H)
            Tracks(frames, scenes, subs, waveTop, y, (lanes.values.maxOrNull() ?: 0) + 1)
        }
        val center = with(density) { maxWidth.toPx() } / 2f
        val now = position / 1000.0
        val origin = center - (now * pps).toFloat()
        // What of the video is in view, seconds.
        val from = (-origin / pps).toDouble()
        val to = ((center * 2 - origin) / pps).toDouble()
        fun xDp(sec: Double): Dp = with(density) { (origin + sec * pps).toFloat().toDp() }

        Box(Modifier.fillMaxWidth().height(tracks.height.dp).clipToBounds().mark("editor:timeline")) {
            // Frames of the storyboard sprite, one tile every interval.
            if (board != null && pictures != null && conn != null) {
                val painter = rememberAsyncImagePainter(pictures.absolute(conn, board.url), pictures.loader)
                val tileWidth = (board.intervalSec * pps).toFloat()
                val first = (((-origin) / tileWidth).toInt() - 1).coerceAtLeast(0)
                val last = (((center * 2 - origin) / tileWidth).toInt() + 1).coerceAtMost(board.count - 1)
                for (i in first..last) {
                    val h = FRAMES_H.dp
                    val w = with(density) { tileWidth.toDp() }
                    // The tile is scaled to cover its slot; the sprite is shifted so that this tile shows.
                    val scale = maxOf(w / board.tileW.dp, h / board.tileH.dp)
                    val tw = board.tileW.dp * scale
                    val th = board.tileH.dp * scale
                    Box(Modifier.offset { IntOffset((origin + i * tileWidth).roundToInt(), tracks.frames.dp.roundToPx()) }.size(w, h).clipToBounds()) {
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

            val current by rememberUpdatedState(bars)
            val laneOf by rememberUpdatedState(lanes)
            val layout by rememberUpdatedState(tracks)
            val selected by rememberUpdatedState(s.note)
            val moving by rememberUpdatedState(s.view == "move" || s.view == "range")

            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(pps, center) {
                        detectTapGestures { at ->
                            val time = ((at.x - (center - (s.now * pps).toFloat())) / pps).toDouble()
                            val t = layout
                            val y = at.y.toDp().value
                            val minSec = MIN_BAR.dp.toPx() / pps
                            val hit = if (y >= t.notes - GAP) {
                                val lane = ((y - t.notes) / LANE_H).toInt().coerceIn(0, t.lanes - 1)
                                current.filter { it.id != "draft" && laneOf[it.id] == lane && time >= it.start - 0.2 && time <= maxOf(it.end ?: it.start, it.start + minSec) + 0.2 }
                                    .minByOrNull { abs(it.start - time) }
                            } else null
                            val scene = if (t.scenes >= 0 && y >= t.scenes && y < t.scenes + SCENES_H) edit.scenes.firstOrNull { time >= it.start && time < it.end } else null
                            when {
                                hit != null -> s.select(hit.id)
                                scene != null -> s.player.seekTo((scene.start * 1000).toLong())
                                else -> s.player.seekTo((time.coerceIn(0.0, duration) * 1000).toLong())
                            }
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
                                if (n != null && s.editable && n.status == "open" && !s.ghost(n)) {
                                    val (start, end) = s.timeOf(n)
                                    val a = x0 + (start * pps).toFloat()
                                    val b = x0 + ((end ?: start) * pps).toFloat()
                                    val grab = 22.dp.toPx()
                                    val onNotes = at.y >= layout.notes.dp.toPx() - 6.dp.toPx()
                                    val stretchable = end != null && n.kind != "audio"
                                    edge = when {
                                        stretchable && onNotes && abs(at.x - a) < grab -> "start"
                                        stretchable && onNotes && abs(at.x - b) < grab -> "end"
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
                val x0 = origin
                fun x(sec: Double) = x0 + (sec * pps).toFloat()
                fun top(dp: Int) = dp.dp.toPx()
                // Seconds.
                for (sec in from.toInt().coerceAtLeast(0)..minOf(duration, to).toInt()) {
                    drawCircle(Color(0xFF5A5A62), 1.5.dp.toPx(), Offset(x(sec.toDouble()), top(RULER_H / 2)))
                }
                // The agent's scenes, alternating, and its subtitles.
                if (tracks.scenes >= 0) edit.scenes.forEachIndexed { i, sc ->
                    if (sc.end < from || sc.start > to) return@forEachIndexed
                    val w = (x(sc.end) - x(sc.start) - 1.dp.toPx()).coerceAtLeast(4.dp.toPx())
                    drawRoundRect(if (i % 2 == 0) SceneA else SceneB, Offset(x(sc.start), top(tracks.scenes + 1)), Size(w, top(SCENES_H - 2)), CornerRadius(4.dp.toPx()))
                }
                if (tracks.subs >= 0) edit.subtitles.forEach { sb ->
                    if (sb.end < from || sb.start > to) return@forEach
                    val w = (x(sb.end) - x(sb.start) - 1.dp.toPx()).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(SubBg, Offset(x(sb.start), top(tracks.subs + 1)), Size(w, top(SUBS_H - 2)), CornerRadius(4.dp.toPx()))
                }
                // The sound.
                if (wave != null && tracks.wave >= 0) {
                    val mid = top(tracks.wave + WAVE_H / 2)
                    val bar = (wave.bucketSec * pps).toFloat()
                    val peak = wave.peaks.maxOrNull()?.takeIf { it > 0f } ?: 1f
                    val first = ((-x0) / bar).toInt().coerceAtLeast(0)
                    val last = ((size.width - x0) / bar).toInt().coerceAtMost(wave.peaks.size - 1)
                    for (i in first..last) {
                        val h = maxOf(0.02f, wave.peaks[i] / peak) * top(WAVE_H)
                        drawRect(Wave, Offset(x0 + i * bar, mid - h / 2), Size((bar * 0.85f).coerceAtLeast(1f), h.coerceAtLeast(1f)))
                    }
                }
                // The edits, in lanes, by kind; done / declined / draft / another cut told apart as on the site.
                bars.forEach { b -> drawBar(b, x(b.start), top(tracks.notes + 2 + (lanes[b.id] ?: 0) * LANE_H), b.end?.let { x(it) }, b.id == chosen) }
                s.rangeFrom?.let { f ->
                    val fx = x(f)
                    drawRect(Color.White.copy(alpha = 0.18f), Offset(minOf(fx, center), 0f), Size(abs(center - fx), size.height))
                }
                drawRect(Color.White, Offset(center - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            }

            // Words over the bars: scene labels, subtitles, the edits' icons and names (only what is in view).
            if (tracks.scenes >= 0) edit.scenes.filter { it.end >= from && it.start <= to }.forEach { sc ->
                Words(sc.text, xDp(sc.start), tracks.scenes + 1, SCENES_H - 2, xDp(sc.end) - xDp(sc.start), Color.White)
            }
            if (tracks.subs >= 0) edit.subtitles.filter { it.end >= from && it.start <= to }.forEach { sb ->
                Words(sb.text, xDp(sb.start), tracks.subs + 1, SUBS_H - 2, xDp(sb.end) - xDp(sb.start), SubText)
            }
            bars.filter { (it.end ?: it.start) >= from - 1 && it.start <= to }.forEach { b ->
                val w = maxOf(MIN_BAR.dp, (b.end?.let { xDp(it) - xDp(b.start) }) ?: MIN_BAR.dp)
                val y = tracks.notes + 2 + (lanes[b.id] ?: 0) * LANE_H
                Row(
                    Modifier.offset(x = xDp(b.start), y = y.dp).size(w, (LANE_H - 4).dp).clipToBounds().alpha(barAlpha(b)).padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(kindIcon(b.kind), null, size = 10.dp, tint = Color.White)
                    if (b.status == "done") Text("✓", style = small, color = Color.White)
                    if (b.status == "declined") Text("✗", style = small, color = Color.White)
                    Text(b.label, style = small, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The names of the tracks, small, at the left edge.
            listOf(tracks.frames to tr("Кадры"), tracks.scenes to tr("Сцены"), tracks.subs to tr("Субтитры"), tracks.wave to tr("Звук"), tracks.notes to tr("Правки"))
                .filter { it.first >= 0 }
                .forEach { (y, name) -> Text(name, Modifier.offset(x = 4.dp, y = y.dp).alpha(0.75f), style = TextStyle(fontSize = 9.sp, lineHeight = 10.sp), color = Label) }
        }
    }
}

/** A word strip clipped to its piece of the track. */
@Composable
private fun Words(text: String, x: Dp, top: Int, height: Int, width: Dp, color: Color) {
    if (width < 12.dp || text.isBlank()) return
    Box(Modifier.offset(x = x, y = top.dp).size(width - 1.dp, height.dp).clipToBounds().padding(horizontal = 3.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = small, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun barAlpha(b: Bar): Float = when {
    b.ghost -> 0.35f
    b.status == "done" || b.status == "declined" -> 0.7f
    else -> 1f
}

private fun DrawScope.drawBar(b: Bar, x: Float, y: Float, endX: Float?, chosen: Boolean) {
    val minW = MIN_BAR.dp.toPx()
    val w = if (endX != null) maxOf(minW, endX - x) else minW
    val h = (LANE_H - 4).dp.toPx()
    val r = CornerRadius(4.dp.toPx())
    val a = barAlpha(b)
    drawRoundRect(kindColor(b.kind).copy(alpha = a), Offset(x, y), Size(w, h), r)
    val stroke = 1.dp.toPx()
    when (b.status) {
        "done" -> drawRoundRect(Color(0xFF6EE7B7).copy(alpha = a), Offset(x, y), Size(w, h), r, style = Stroke(stroke))
        "declined" -> drawRoundRect(Color(0xFFFCA5A5).copy(alpha = a), Offset(x, y), Size(w, h), r, style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
        "draft" -> drawRoundRect(Color.White, Offset(x, y), Size(w, h), r, style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
    }
    if (chosen) {
        drawRoundRect(Color.White, Offset(x, y), Size(w, h), r, style = Stroke(2.dp.toPx()))
        if (endX != null && b.kind != "audio" && !b.ghost) {
            drawRect(Color.White, Offset(x - 3.dp.toPx(), y - 1.dp.toPx()), Size(6.dp.toPx(), h + 2.dp.toPx()))
            drawRect(Color.White, Offset(x + w - 3.dp.toPx(), y - 1.dp.toPx()), Size(6.dp.toPx(), h + 2.dp.toPx()))
        }
    }
}
