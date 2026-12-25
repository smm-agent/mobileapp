package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Text
import op.i18n.tr
import op.mark
import op.safeArea
import op.theme.Type
import op.ui.kit.RemoteImage
import op.ui.kit.compact
import op.ui.kit.tap
import openpost.data.Media
import openpost.data.VideoNote

/*
 * A picture of a post or of the library on the whole screen: pinch or double-tap to look closer, a swipe to the next
 * picture, and — while the post can still be changed — its edits and the way to their editor.
 */

private const val MAX_ZOOM = 8f
private const val TAP_ZOOM = 2.5f
private const val WHEEL_STEP = 1.2f
private val Soft = Color.White.copy(alpha = 0.7f)
private val Panel = Color(0xFF15171C)

/** How a picture is looked at: [scale] 1 is the whole of it on the screen, [offset] is how far its centre was dragged. */
internal data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    /**
     * Scaled by [factor] around [at] (measured from the screen's centre) and dragged by [pan]. The point under the
     * fingers stays under them, and the picture ([picture] is its fitted size) is never dragged past its own edge.
     */
    fun moved(at: Offset, pan: Offset, factor: Float, screen: Size, picture: Size): Zoom {
        val next = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val to = at - (at - offset) * (next / scale) + pan
        val x = ((picture.width * next - screen.width) / 2f).coerceAtLeast(0f)
        val y = ((picture.height * next - screen.height) / 2f).coerceAtLeast(0f)
        // «+ 0f»: a negative zero is another Offset to «equals».
        return Zoom(next, Offset(to.x.coerceIn(-x, x) + 0f, to.y.coerceIn(-y, y) + 0f))
    }
}

/** The size a picture of [pixels] takes when the whole of it is shown on [screen]; the screen's own while unknown. */
internal fun fitted(pixels: Size?, screen: Size): Size {
    if (pixels == null || !pixels.isSpecified || pixels.width <= 0f || pixels.height <= 0f) return screen
    val k = minOf(screen.width / pixels.width, screen.height / pixels.height)
    return Size(pixels.width * k, pixels.height * k)
}

/** The edits still open on [picture], the oldest first — the numbers the marks' editor gives them. */
internal fun openMarks(notes: List<VideoNote>, picture: String): List<VideoNote> =
    notes.filter { it.mediaKind == "image" && (it.mediaId == null || it.mediaId == picture) }.sortedBy { it.createdAt }.filter { it.status == "open" }

/**
 * [pictures] one at a time, [media] — the one on the screen. [notes] are the variant's edits, or null where there are
 * none to make (a published post, a library file): then neither the list nor [onEditor] is offered.
 */
@Composable
internal fun PictureViewer(
    conn: String,
    pictures: List<Media>,
    media: String?,
    onPage: (Media) -> Unit,
    onClose: () -> Unit,
    onShare: (Media) -> Unit,
    notes: List<VideoNote>? = null,
    onEditor: ((Media) -> Unit)? = null,
) {
    if (pictures.isEmpty()) return
    val start = pictures.indexOfFirst { it.id == media }.coerceAtLeast(0)
    val pager = rememberPagerState(start) { pictures.size }
    var zoomed by remember { mutableStateOf(false) }
    val tell by rememberUpdatedState(onPage)
    LaunchedEffect(pager.currentPage) {
        zoomed = false
        pictures.getOrNull(pager.currentPage)?.let { if (it.id != media) tell(it) }
    }
    val current = pictures.getOrNull(pager.currentPage) ?: pictures.first()
    val marks = notes?.let { openMarks(it, current.id) }
    val safe = safeArea()
    val wide = !compact

    Column(Modifier.fillMaxSize().background(Color.Black).mark("viewer").padding(top = safe.top, bottom = safe.bottom)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            DarkKey(Lucide.X, tr("Закрыть"), "viewer:close", onClose)
            Text(
                if (pictures.size > 1) tr("{0} из {1}", pager.currentPage + 1, pictures.size) else "",
                Modifier.weight(1f).mark("viewer:count"), style = Type.bodyMedium.copy(textAlign = TextAlign.Center), color = Soft,
            )
            DarkKey(Lucide.Share2, tr("Поделиться"), "viewer:share") { onShare(current) }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxHeight(), userScrollEnabled = !zoomed, key = { pictures[it].id }) { i ->
                ZoomablePicture(conn, pictures[i], onTop = i == pager.currentPage) { zoomed = it }
            }
            if (wide && marks != null) Column(Modifier.width(340.dp).fillMaxHeight().background(Panel).padding(16.dp).mark("viewer:panel"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Правки"), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (marks.isEmpty()) Text(tr("Открытых правок нет"), style = Type.caption, color = Soft)
                    marks.forEachIndexed { n, note ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                Text("${n + 1}", style = Type.caption, color = Color.White)
                            }
                            Text(note.text?.takeIf { it.isNotBlank() } ?: note.chunk?.name ?: tr("Без текста"), Modifier.weight(1f), style = Type.caption, color = Color.White)
                        }
                    }
                }
                if (onEditor != null) Button(tr("Перейти в редактор"), onClick = { onEditor(current) }, variant = ButtonVariant.Secondary, modifier = Modifier.fillMaxWidth().mark("viewer:editor"), leadingIcon = Lucide.MapPin)
            }
        }
        if (!wide && marks != null && onEditor != null) Button(
            if (marks.isEmpty()) tr("Метки на картинке") else tr("Метки на картинке · {0}", marks.size),
            onClick = { onEditor(current) },
            variant = ButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).mark("viewer:editor"),
            leadingIcon = Lucide.MapPin,
        )
    }
}

@Composable
private fun DarkKey(icon: ImageVector, label: String, key: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).mark(key).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).tap(RoundedCornerShape(20.dp), hover = false, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, size = 20.dp, tint = Color.White)
    }
}

/** One picture under the fingers: two of them zoom, one drags it once it is zoomed, a double tap goes in and out. */
@Composable
private fun ZoomablePicture(conn: String, m: Media, onTop: Boolean, onZoomed: (Boolean) -> Unit) {
    var zoom by remember(m.id) { mutableStateOf(Zoom()) }
    var pixels by remember(m.id) { mutableStateOf<Size?>(null) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val tell by rememberUpdatedState(onZoomed)
    // A picture leafed away from is whole again when it comes back.
    LaunchedEffect(onTop) { if (!onTop) zoom = Zoom() }
    LaunchedEffect(onTop, zoom.scale > 1f) { if (onTop) tell(zoom.scale > 1f) }

    fun step(at: Offset, pan: Offset, factor: Float) {
        val screen = box.toSize()
        zoom = zoom.moved(at - Offset(screen.width / 2f, screen.height / 2f), pan, factor, screen, fitted(pixels, screen))
    }

    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { box = it }.mark(if (zoom.scale > 1f) "viewer:zoomed" else "viewer:whole")
            .pointerInput(m.id) {
                detectTapGestures(onDoubleTap = { at -> if (zoom.scale > 1f) zoom = Zoom() else step(at, Offset.Zero, TAP_ZOOM) })
            }
            .pointerInput(m.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dragged = Offset.Zero
                    var moving = false
                    do {
                        val event = awaitPointerEvent()
                        val pinch = event.changes.count { it.pressed } > 1
                        // A finger that only trembles is still a tap: the double tap has to get through when zoomed in.
                        if (!moving) {
                            event.changes.firstOrNull()?.let { dragged += it.positionChange() }
                            moving = pinch || (zoom.scale > 1f && dragged.getDistance() > viewConfiguration.touchSlop)
                        }
                        // Whole on the screen, one finger is the pager's.
                        if (moving && (pinch || zoom.scale > 1f)) {
                            val at = event.calculateCentroid(useCurrent = false)
                            if (at != Offset.Unspecified) step(at, event.calculatePan(), event.calculateZoom())
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            // A mouse wheel, in the browser.
            .pointerInput(m.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.scrollDelta.y == 0f) continue
                        step(change.position, Offset.Zero, if (change.scrollDelta.y < 0f) WHEEL_STEP else 1f / WHEEL_STEP)
                        change.consume()
                    }
                }
            },
    ) {
        RemoteImage(
            conn, m.url,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
            ContentScale.Fit, description = m.name, original = true, onSize = { pixels = it },
        )
    }
}
