@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package op.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLVideoElement

/**
 * A `<video>` element laid over the canvas where this composable sits. The browser plays it — Range requests,
 * seeking, decoding — and the screen drives it through [PlayerController]. A signed URL, because the element
 * cannot send an Authorization header.
 */
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean, marks: List<FrameMark>, story: Boolean) {
    val video = remember {
        (document.createElement("video") as HTMLVideoElement).apply {
            setAttribute("playsinline", "")
            setAttribute("preload", "auto")
            setAttribute("crossorigin", "anonymous")
            style.width = "100%"
            style.height = "100%"
            style.setProperty("object-fit", "contain")
            style.background = "black"
            loop = story
        }
    }

    DisposableEffect(video) {
        fun sync() {
            controller._position.value = (video.currentTime * 1000).toLong()
            val d = video.duration
            if (!d.isNaN() && d > 0) controller._duration.value = (d * 1000).toLong()
            controller._playing.value = !video.paused && !video.ended
        }
        video.addEventListener("timeupdate", { sync() })
        // A story lies under its poster until there is a frame to show; the rest are ready to be sought sooner.
        video.addEventListener(if (story) "loadeddata" else "loadedmetadata", { controller._ready.value = true; sync() })
        // The browser refused to start with sound (no tap on the page yet) and startPlaying went on without it.
        video.addEventListener("volumechange", { controller._muted.value = video.muted })
        video.addEventListener("play", { sync() })
        video.addEventListener("pause", { sync() })
        video.addEventListener("ended", { sync() })
        video.addEventListener("seeked", { sync() })
        video.addEventListener("error", { controller._error.value = "media error " + (video.error?.code ?: 0) })
        controller.engine = object : PlayerEngine {
            override fun play() = startPlaying(video)
            override fun pause() = video.pause()
            override fun seekTo(ms: Long) { video.currentTime = ms / 1000.0 }
            override fun setMuted(muted: Boolean) { if (video.muted != muted) video.muted = muted }
        }
        onDispose {
            controller.engine = null
            video.pause()
            video.removeAttribute("src")
            video.load()
        }
    }

    DisposableEffect(url) {
        controller._ready.value = false
        controller._error.value = null
        if (url != null && video.src != url) {
            val at = controller.positionMs.value
            video.src = url
            if (at > 0) video.currentTime = at / 1000.0
        }
        onDispose { }
    }

    // The HTML element lies over the canvas: what is drawn over the picture is HTML too, an SVG in the video's own
    // coordinates (it fits as `object-fit: contain` does). Touches pass through to the app underneath.
    val frame = remember(video) { createFrame(video) }
    val drawn = marks.joinToString(";") { m -> "${m.x},${m.y},${m.w},${m.h},${cssColor(m.argb)}" }
    val size by controller.ready.collectAsState()
    LaunchedEffect(drawn, size) { drawMarks(frame, video, drawn) }
    // The element is kept (and its place in the video) while it is off the page.
    if (covered) {
        LaunchedEffect(Unit) { if (!story) video.pause() }
        Box(modifier.background(Color.Black))
    } else WebElementView(factory = { frame }, modifier = modifier, update = { passTouches(it) })
}

actual val drawsOverVideo: Boolean = false

private fun startPlaying(video: HTMLVideoElement): Unit = js(
    """{
        const started = video.play();
        if (started) started.catch((e) => {
            if (e.name !== 'NotAllowedError' || video.muted) return;
            video.muted = true;
            video.play().catch(() => {});
        });
    }""",
)

private fun cssColor(argb: Long): String = "#" + (argb and 0xffffff).toString(16).padStart(6, '0')

private fun createFrame(video: HTMLVideoElement): HTMLElement = js(
    """{
        const frame = document.createElement('div');
        frame.style.cssText = 'position:relative;width:100%;height:100%;pointer-events:none';
        video.style.pointerEvents = 'none';
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.style.cssText = 'position:absolute;left:0;top:0;width:100%;height:100%;pointer-events:none';
        frame.appendChild(video);
        frame.appendChild(svg);
        return frame;
    }""",
)

/** The wrapper Compose puts around the element would take the touches too. */
private fun passTouches(frame: HTMLElement): Unit = js("{ if (frame.parentElement) frame.parentElement.style.pointerEvents = 'none'; }")

private fun drawMarks(frame: HTMLElement, video: HTMLVideoElement, marks: String): Unit = js(
    """{
        const svg = frame.querySelector('svg');
        const w = video.videoWidth || 9, h = video.videoHeight || 16;
        svg.setAttribute('viewBox', '0 0 ' + w + ' ' + h);
        svg.setAttribute('data-marks', marks);
        const ns = 'http://www.w3.org/2000/svg';
        const unit = Math.max(w, h) / 100;
        svg.replaceChildren(...(marks ? marks.split(';') : []).map((m) => {
            const [x, y, mw, mh, color] = m.split(',');
            const cx = x / 100 * w, cy = y / 100 * h;
            let el;
            if (mw >= 1 && mh >= 1) {
                el = document.createElementNS(ns, 'rect');
                const rw = mw / 100 * w, rh = mh / 100 * h;
                el.setAttribute('x', cx - rw / 2); el.setAttribute('y', cy - rh / 2);
                el.setAttribute('width', rw); el.setAttribute('height', rh);
                el.setAttribute('fill', color); el.setAttribute('fill-opacity', '0.18');
                el.setAttribute('stroke', color); el.setAttribute('stroke-width', unit * 0.5);
            } else {
                el = document.createElementNS(ns, 'circle');
                el.setAttribute('cx', cx); el.setAttribute('cy', cy); el.setAttribute('r', unit * 1.6);
                el.setAttribute('fill', color); el.setAttribute('stroke', '#ffffff'); el.setAttribute('stroke-width', unit * 0.5);
            }
            return el;
        }));
    }""",
)
